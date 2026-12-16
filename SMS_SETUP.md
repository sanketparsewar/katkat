# Katkat phone sign-in with MSG91

The default Android build calls two Firebase Functions in asia-south1. MSG91 verifies the Indian phone number and Firebase Auth retains the account UID. The app reports that an SMS was requested. Delivery must be checked on a handset.

## Before deployment

1. Rotate the MSG91 credentials shared in chat. Keep the dedicated SMS widget configured for four digits to match Android and set its lifetime to at most ten minutes. Confirm sender, template, credits, Indian mobile routing and spending alerts. Follow the [MSG91 widget API guide](https://docs.msg91.com/otp-widget) and disable invisible OTP and CAPTCHA for this server API widget.
2. Use an approved staging Firebase project with its own Android registration, matching google-services.json and signing certificates. The current workspace points to production. Register Play Integrity in App Check and use an eligible signed build on a physical device. The server requires the exact Android App ID and a valid App Check token.
   For private debug builds, register the device's locally generated [App Check debug token](https://firebase.google.com/docs/app-check/android/debug-provider) in the Firebase console before testing. Keep the token private and revoke it after testing. Only the debug variant uses this provider. Release builds use Play Integrity.
3. Enable Firebase Auth, Functions, Firestore and the IAM Service Account Credentials API. Create a service account named katkat-login-signer in the target project, with no project roles or downloaded keys. Grant the verification runtime iam.serviceAccounts.signBlob on that signer only, using a custom role. The verifier selects the signer using GCLOUD_PROJECT and FUNCTION_TARGET. See [Firebase custom token signing](https://firebase.google.com/docs/auth/admin/create-custom-tokens). Restrict runtime access to the necessary Firebase Auth user operations, secrets, signing and Firestore operations. Deny clients all access to _katkatSmsLimits, including via overlapping wildcard grants. Configure Firestore TTL on expiresAt. Test Firestore and Storage rules with custom sign-in and the phone-linked UID.
4. Use Node 22 and the Firebase CLI. The ignored functions/.secret.local and functions/.env.local files are for local use only. Keep secrets out of Android, shell arguments and Git. Set $project to the approved target. Run these commands from the repository root, entering the rotated credentials and a separate random 32-byte signing key at the secret prompts.

~~~powershell
npm --prefix functions ci
npm --prefix functions test
firebase login
firebase projects:list
firebase functions:secrets:set MSG91_WIDGET_TOKEN --project $project
firebase functions:secrets:set MSG91_AUTH_KEY --project $project
firebase functions:secrets:set KATKAT_LIMIT_KEY --project $project
firebase deploy --only functions:requestKatkatSms,functions:verifyKatkatSms --project $project
~~~

5. At the deployment prompts set MSG91_WIDGET_ID and KATKAT_ANDROID_APP_ID for the chosen environment. The Android App ID is the Firebase mobilesdk_app_id, distinct from the package name. Redeploy both functions after secret changes. Rotating KATKAT_LIMIT_KEY invalidates pending challenges and resets rate counters.

## Acceptance checks

- Request one SMS on a consenting Indian handset. Compare the request time with MSG91 widget and delivery logs. Check the sender and actual arrival. Do not record phone numbers, codes, keys or tokens in logs.
- Verify the code and confirm the returned access token resolves to the exact submitted number. Confirm new registration, returning UID, profile access, logout and sign-in again. Verify disabled users and MFA accounts cannot use this path.
- Check wrong, expired and reused codes, number changes, offline recovery, App Check rejection and resend. Resend requests a fresh challenge after 60 seconds. Limits allow four sends per phone, 20 per IP and 100 overall per rolling hour. Each challenge allows five verification attempts.
- Repeat with the release certificate and approved production settings before distribution. No automatic fallback sends a second SMS. To rebuild with Firebase SMS run `.\gradlew.bat -PkatkatMsg91=false assembleDebug`. For the previous Firebase delivery issue check test-number configuration, regional policy and quotas. The original cause remains unknown.
