"use strict";

const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret, defineString } = require("firebase-functions/params");
const limit = require("./limit");
const { handle, msg91, unavailable } = require("./verify");

// Only the verifier needs a signer. Use a project-specific identity without
// downloading a private key or granting signing rights on the runtime itself.
const project = process.env.GCLOUD_PROJECT;
initializeApp(project && process.env.FUNCTION_TARGET === "verifyKatkatSms"
  ? { projectId: project, serviceAccountId: "katkat-login-signer@" + project + ".iam.gserviceaccount.com" }
  : undefined);
const widget = defineString("MSG91_WIDGET_ID");
const androidApp = defineString("KATKAT_ANDROID_APP_ID");
const widgetToken = defineSecret("MSG91_WIDGET_TOKEN");
const authKey = defineSecret("MSG91_AUTH_KEY");
const rateKey = defineSecret("KATKAT_LIMIT_KEY");

function endpoint(action) {
  return onCall({
    region: "asia-south1", enforceAppCheck: true, secrets: [widgetToken, authKey, rateKey],
    maxInstances: 3, timeoutSeconds: 30
  }, async request => {
    if (request.app?.appId !== androidApp.value()) {
      throw new HttpsError("permission-denied", "Unrecognized app.");
    }
    let stage = "validate";
    try {
      const result = await handle(action, request.data, {
        auth: getAuth(),
        onStage: name => { stage = name; },
        key: rateKey.value(),
        limit: (...args) => limit(getFirestore(), rateKey.value(), request.rawRequest.ip || "unknown", ...args),
        post: (path, fields) => msg91(path, fields, {
          widgetId: widget.value(), widgetToken: widgetToken.value(), authKey: authKey.value()
        })
      });
      return result;
    } catch (error) {
      // Keep request bodies, phone numbers, provider messages and tokens out of logs.
      const code = String(error?.code || "");
      console.warn("Katkat SMS failure", {
        stage, code: /^(auth\/)?[a-z-]{3,50}$/.test(code) ? code : "internal"
      });
      if (error instanceof HttpsError) throw error;
      throw unavailable();
    }
  });
}

exports.requestKatkatSms = endpoint("send");
exports.verifyKatkatSms = endpoint("check");
