"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const { handle, msg91 } = require("./verify");

const phone = "+910000000000";
const reqId = "35686b674f75313534303531";
const jwt = "signed.jwt.token";
const account = { uid: "existing", phoneNumber: phone };
const deps = {
  key: "k".repeat(32), now: () => 1800000000000,
  limit: async () => {},
  post: async path => ({ sendOtp: reqId, verifyOtp: jwt, verifyAccessToken: phone.slice(1) })[path],
  auth: { getUserByPhoneNumber: async () => account, createCustomToken: async uid => "for-" + uid }
};
const send = (d = deps) => handle("send", { phone }, d);
const check = (id, d = deps, extra = {}) => handle("check", { phone, id, code: "012345", ...extra }, d);
const invalid = { code: "invalid-argument" };

test("callables load", () => {
  assert.deepEqual(Object.keys(require("./index")).sort(), ["requestKatkatSms", "verifyKatkatSms"]);
});
test("MSG91 sequence preserves leading zeros and existing Firebase UID", async () => {
  const calls = [];
  const d = { ...deps, post: async (path, fields) => {
    calls.push([path, fields]);
    return deps.post(path);
  }};
  const { id } = await send(d);
  assert.ok(!id.includes(phone.slice(1)));
  assert.deepEqual(await check(id, d), { token: "for-existing" });
  assert.deepEqual(calls, [["sendOtp", { identifier: phone.slice(1) }],
    ["verifyOtp", { reqId, otp: "012345" }], ["verifyAccessToken", { token: jwt }]]);
});
test("reject invalid phone, swapped number, altered and expired challenge before provider", async () => {
  const { id } = await send();
  const d = { ...deps, post: () => assert.fail() };
  await assert.rejects(handle("send", {phone: "+10000000000"}, d), invalid);
  await assert.rejects(check(id, d, { phone: "+910000000001" }), invalid);
  await assert.rejects(check(id + "x", d), invalid);
  await assert.rejects(check(id.replace(reqId, "different"), d), invalid);
  await assert.rejects(check(id, { ...d, now: () => deps.now() + 600000 }), invalid);
  for (const code of ["123", "1234567", "abcd", 1234]) await assert.rejects(check(id, d, {code}), invalid);
});
test("invalid provider response never grants access", async () => {
  const { id } = await send();
  for (const answer of ["ok", "+910000000001", undefined]) {
    await assert.rejects(check(id, { ...deps, post: async p => p === "verifyOtp" ? jwt : answer }), invalid);
  }
  await assert.rejects(check(id, { ...deps, post: async () => "not-a-token" }), invalid);
  await assert.rejects(send({ ...deps, post: async () => "" }), {code: "unavailable"});
});
test("blocked, MFA and mismatched accounts cannot sign in", async () => {
  const { id } = await send();
  for (const change of [{disabled:true}, {multiFactor:{enrolledFactors:[{}]}}, {phoneNumber:null}]) {
    const auth = { getUserByPhoneNumber: async () => ({ ...account, ...change }) };
    await assert.rejects(check(id, {...deps, auth}), { code: "permission-denied" });
  }
});
test("create only on missing Firebase account", async () => {
  const { id } = await send();
  const auth = { ...deps.auth, getUserByPhoneNumber: async () => { throw {code:"auth/user-not-found"}; },
    createUser: async data => ({ ...data, uid:"new" }) };
  assert.deepEqual(await check(id, {...deps, auth}, {code:"0123"}), {token:"for-new"});
  auth.getUserByPhoneNumber = async () => { throw new Error("outage"); };
  await assert.rejects(check(id, {...deps, auth}), /outage/);
});
const credentials = { widgetId:"widget", widgetToken:"widget-token", authKey:"private" };
test("widget and access token requests separate credentials", async () => {
  for (const path of ["sendOtp", "verifyOtp", "verifyAccessToken"]) {
    const last = path === "verifyAccessToken";
    const fields = last ? {token:jwt} : path === "sendOtp" ? {identifier:phone.slice(1)} : {reqId, otp:"0123"};
    let request;
    await msg91(path, fields, credentials, async (url, options) => {
      request = {url,...options};
      return {ok:true, json:async () => ({type:"success",message:"ok"})};
    });
    assert.equal(request.url, "https://api.msg91.com/api/v5/widget/" + path);
    assert.equal(request.redirect, "error");
    assert.deepEqual(JSON.parse(request.body), last ? {authkey:"private","access-token":jwt} :
      {...fields, widgetId:"widget", tokenAuth:"widget-token"});
  }
});
test("sanitize failures and map throttling", async () => {
  for (const [response, code] of [[{status:429},"resource-exhausted"], [{ok:false},"unavailable"],
    [{ok:true,json:async()=>({type:"error",message:"sensitive"})},"invalid-argument"]]) {
    await assert.rejects(msg91("verifyOtp", {}, credentials, async () => response),
      e => e.code === code && !e.message.includes("sensitive"));
  }
});
