"use strict";

const { createHmac, timingSafeEqual } = require("node:crypto");
const { HttpsError } = require("firebase-functions/v2/https");

const invalid = () => new HttpsError("invalid-argument", "Invalid or expired verification.");
const limited = () => new HttpsError("resource-exhausted", "Please wait before trying again.");
const unavailable = () => new HttpsError("unavailable", "Verification unavailable.");

async function msg91(path, fields, credentials, transport = fetch) {
  const { widgetId, widgetToken, authKey } = credentials;
  if (!widgetId || !widgetToken || !authKey ||
      !["sendOtp", "verifyOtp", "verifyAccessToken"].includes(path)) throw unavailable();
  const headers = { "Content-Type": "application/json", Accept: "application/json" };
  const body = path === "verifyAccessToken"
    ? { authkey: authKey, "access-token": fields.token }
    : { ...fields, widgetId, tokenAuth: widgetToken };
  try {
    const response = await transport("https://api.msg91.com/api/v5/widget/" + path, {
      method: "POST", redirect: "error", signal: AbortSignal.timeout(10000),
      headers, body: JSON.stringify(body)
    });
    if (response.status === 429) throw limited();
    if (!response.ok) throw unavailable();
    const result = await response.json();
    if (result?.type !== "success" || typeof result.message !== "string" || !result.message) {
      if (path === "verifyOtp" && result?.type === "error") throw invalid();
      throw unavailable();
    }
    return result.message;
  } catch (error) {
    if (error instanceof HttpsError) throw error;
    throw unavailable();
  }
}

// Bind each provider request to the number submitted by this app, without exposing
// the phone in the challenge or trusting a client-supplied identity.
function sign(key, phone, requestId, expiry) {
  if (!key || key.length < 32) throw unavailable();
  return createHmac("sha256", key).update(["msg91-v1", phone, requestId, expiry].join(":"))
    .digest("base64url");
}

async function phoneAccount(auth, phone) {
  try {
    return await auth.getUserByPhoneNumber(phone);
  } catch (error) {
    if (error.code !== "auth/user-not-found") throw error;
    try {
      return await auth.createUser({ phoneNumber: phone });
    } catch (race) {
      if (race.code !== "auth/phone-number-already-exists") throw race;
      return auth.getUserByPhoneNumber(phone);
    }
  }
}

async function handle(action, data, { limit, post, auth, key, now = Date.now, onStage = () => {} }) {
  const { phone, id, code } = data || {};
  if (typeof phone !== "string" || !/^\+91\d{10}$/.test(phone)) throw invalid();
  if (action === "send") {
    onStage("limit");
    await limit(action, phone);
    onStage("sendOtp");
    const requestId = await post("sendOtp", { identifier: phone.slice(1) });
    if (typeof requestId !== "string" || !/^[a-zA-Z0-9_-]{8,128}$/.test(requestId)) throw unavailable();
    const expiry = now() + 600000;
    return { id: [requestId, expiry, sign(key, phone, requestId, expiry)].join(".") };
  }
  if (action !== "check" || typeof id !== "string" ||
      typeof code !== "string" || !/^\d{4,6}$/.test(code)) throw invalid();
  const match = /^([a-zA-Z0-9_-]{8,128})\.(\d{13})\.([a-zA-Z0-9_-]{43})$/.exec(id);
  if (!match || Number(match[2]) <= now()) throw invalid();
  const [, reqId, expiry, mac] = match;
  if (!timingSafeEqual(Buffer.from(mac), Buffer.from(sign(key, phone, reqId, expiry)))) throw invalid();

  onStage("limit");
  await limit(action, phone, reqId);
  onStage("verifyOtp");
  const token = await post("verifyOtp", { reqId, otp: code });
  if (typeof token !== "string" || !/^[\w-]+\.[\w-]+\.[\w-]+$/.test(token)) throw invalid();
  onStage("verifyAccessToken");
  const verified = await post("verifyAccessToken", { token });
  if (verified !== phone.slice(1) && verified !== phone) throw invalid();

  onStage("account");
  const user = await phoneAccount(auth, phone);
  if (user.disabled || user.phoneNumber !== phone || user.multiFactor?.enrolledFactors?.length) {
    throw new HttpsError("permission-denied", "Cannot sign in with this method.");
  }
  onStage("sign");
  return { token: await auth.createCustomToken(user.uid) };
}

module.exports = { handle, msg91, limited, unavailable };
