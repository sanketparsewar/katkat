# Katkat Android release checklist

**Hold public release.** Checked boxes describe completed work in this checkout. Open boxes are required checks or unresolved work. Use a separate staging project, synthetic adult test profiles and two devices. Record the build, device, tester, date and evidence on each run. Stop rollout on any account mix-up, data exposure, failed safety control or payment discrepancy.

## Release candidate on 16 December 2026

- [x] Built signed version 1.0 (1) for Android API 24 and later, targeting API 36. Verified the APK and bundle signatures. All 16 Android unit tests and 11 backend tests passed. Release lint reported 0 errors and 57 warnings. Scans of both artifacts found Play Integrity and the new discovery index, with no debug App Check provider or configured backend credentials.
- [x] APK SHA-256 `a7a27776819dae815d4561ac82cde778a78509564a5323c513f505d76372a41c`. Bundle SHA-256 `492e4ccd2169eab458ebd20d3411248cedea6324253912aa87c265edb53eb653`.

- [x] Created a new upload identity outside the checkout. The Windows user owns the key directory and Windows DPAPI protects the password. Use [build-candidate.ps1](build-candidate.ps1) on the same PC or inject KEYSTORE_PATH, STORE_PASSWORD and KEY_PASSWORD through the build environment. Back up the private key and password securely before changing PCs.
- [x] Detected unrestricted production Firestore access and public Storage reads. Replaced the open rules in mobile-app-be8a4 and compared the two deployed sources with the tested files. Both matched. This check did not inspect user records or determine prior exposure.
- [x] All five [Firebase emulator test groups](rules-tests/access.test.cjs) passed, including private profile isolation, bounded discovery, two-way blocks, mutual likes, chat membership, report privacy and photo ownership. To repeat, run `npm ci --prefix rules-tests` then `firebase emulators:exec --project demo-katkat --only firestore,storage "node --test rules-tests/access.test.cjs"` from the project root using Node 22 and Java 21.
- [x] Removed interpolated values from app log statements and removed third-party IP and coordinate fallback lookups. Denied location access now produces an unavailable result.
- [x] Restricted the notification receiver to boot, update and scheduled sync actions. Corrected the incoming like query to use toUserId. System notifications now use generic text, check the active account and request secret lock-screen visibility.
- [ ] Test notification delivery and deduplication with two signed-in devices, including locked screen, denied notification permission, user change, block and reboot.
- [ ] Review the earlier open-access period with the project owner. Check available access logs, backup integrity, existing matches, user privileges, archived records and outstanding photo download links. Replace compromised credentials and revoke exposed download links. The rules do not invalidate previously shared download URLs.
- [ ] Run a test-track upgrade. Older discovery clients cannot list the protected collection. The updated app publishes an index entry when an eligible owner saves a profile. Ask returning beta members to review and save their profiles. Do not bulk-publish historical data without review. A maximum of 120 index references is queried and each visible profile incurs a separate server read.
- [ ] Verify release sign-in using the Play app-signing certificate and Play Integrity. The upload key differs from the debug key. Preserve existing test data and avoid installing over an incompatible signature.
- [ ] Keep paid checkout disabled until billing is verified. Client writes to subscriptions, payments and other users' notifications are denied. Add trusted notification fan-out and verified billing before enabling these features. The three policy routes returned HTTP 200 with the same app shell. Review the rendered text and contact links before publishing.

## SMS follow-up on 16 December 2026

- [x] Closed the emulator. Replaced delivery claims with SMS request status, added Firebase’s resend token and limited input to India.
- [x] Switched Android sign-in to [MSG91 via Firebase Functions](SMS_SETUP.md). All 11 backend tests passed. Three direct MSG91 tests across two consenting numbers verified the OTP and phone match without creating Firebase users.
- [x] Built and launched the debug APK on an authorized physical phone. All 16 Android unit tests passed. Release Kotlin compiled with Play Integrity. The debug provider is limited to debug builds.
- [x] Configured three Secret Manager secrets and deployed requestKatkatSms and verifyKatkatSms to mobile-app-be8a4 in asia-south1. Both returned HTTP 401 UNAUTHENTICATED for empty requests without App Check.
- [x] Installed the four-digit MSG91 field on the test phone. The first verification attempt returned HTTP 503. Configured a dedicated login signer and granted the function runtime signBlob on that account alone. After redeployment the app's SMS request and verification each returned HTTP 200. Revoked the temporary App Check registration and confirmed its removal.
- [x] After the successful verification, confirmed the physical test phone displayed Katkat's main navigation with Discover, Likes, Chats and Profile.
- [ ] Repeat login and verify the correct returning profile using a Play-recognized build. Review the existing Editor role on the default compute service account and migrate functions to a least-privilege runtime.
- [ ] Diagnose the reported missing Firebase SMS on a consenting handset. Check whether the number is configured as a Firebase fictional test number.
- [ ] Rotate credentials shared in chat and redeploy the functions. Verify database controls, account continuity and a complete release-device login. Configure an Artifact Registry cleanup policy for asia-south1 after reviewing retention needs.

## Verified on 15 December 2026

- [x] Gradle 9.3.1 with JDK 21 and Android SDK 36.1 built [the debug APK](app/build/outputs/apk/debug/app-debug.apk). The supplied Android configuration matches com.aistudio.katkat.dating. Gradle generated the expected Firebase app ID, project ID, storage bucket and API key. The file is ignored by Git.
- [x] All 14 [local tests](app/build/reports/tests/testDebugUnitTest/index.html) passed with no skipped tests. These include two date tests, eleven Robolectric tests and one top-bar screenshot test. The screenshot test does not cover the whole app.
- [x] Installed on the dedicated Android 15 emulator, launched [Welcome](build/preview/welcome.png), tapped Get Started and reached [Phone verification](build/preview/phone.png). The empty phone field kept Send OTP disabled. No SMS was requested. Run `./preview.ps1` from PowerShell to rebuild and reopen this emulator.
- [x] Return errors on failed profile sync, report submission and blocking. Preserve report and block history on account closure. Verify against staging in steps 3 and 4.
- [x] All three [Android instrumentation tests](build/preview/firebase-instrumentation.log) passed on the Android 15 emulator. They checked package identity, Firebase configuration, Auth and Storage initialization, the signed-out database guard and phone input. Send OTP was disabled with nine digits and enabled with ten. No SMS was sent and no account was created.
- [ ] Verify failed requests, back navigation and sign-in with a Firebase test phone number. The emulator checks do not prove remote service access or rule enforcement.
- [ ] Test the legacy launcher icons on API 24 and 25. The original binary files were text-encoded. Verify decoding and brand appearance on a device.

## 1. Build a repeatable candidate

- [x] Inspect Gradle modules, manifest, Room, Firebase managers, repository, screens, payment callbacks, background services and tests.
- [x] Use standard debug signing. Ignore local signing material and Firebase configuration. Exclude the gateway secret from build configuration.
- [x] Install the supplied app/google-services.json locally. Restrict signed-out database access and remove automatic plan creation from the Android client.
- [x] Confirmed that Firebase project mobile-app-be8a4 is labelled Prod and Phone sign-in is enabled. The SMS region policy allows India (IN) only. No production changes or SMS requests were made.
- [x] Verified the debug APK signature with apksigner. Both SHA-1 and SHA-256 match the updated Firebase screenshot for the configured Katkat package and app ID.
- [ ] Identify the previously listed SHA-1 beginning 68:CE and SHA-256 beginning 02:39. They are absent from the updated screenshot. If they belong to a supported build, verify and restore those registrations before rollout.
- [ ] Verify the actual distributed app signing certificate separately. Check Storage rules and test real SMS delivery with consent on an Indian number.

The installed debug signing certificate can be compared with Firebase using these fingerprints. They apply only to this machine's debug key.

| Algorithm | Fingerprint |
| --- | --- |
| SHA-1 | `DC:C3:E8:DD:36:56:03:71:67:93:BA:1F:9F:EB:44:FD:0E:8E:0B:E8` |
| SHA-256 | `75:34:2B:83:86:D7:49:44:70:3E:81:27:F9:22:FA:95:65:F4:03:98:33:45:38:3E:DA:F6:12:07:66:77:9E:9E` |


- [ ] Run gradlew.bat clean assembleDebug testDebugUnitTest lintDebug connectedDebugAndroidTest. Review lint, failed tests, screenshots and startup logs. Test API 24, 35 and 36, a physical device, low memory, large text and rotation.
- [ ] Build and verify the signed release bundle with KEYSTORE_PATH, STORE_PASSWORD and KEY_PASSWORD from a secret store. Confirm signing continuity and install an upgrade over the previous build. Replace destructive Room migration with tested migrations.

## 2. Protect accounts and data before connecting users

- [x] Remove local OTP success, anonymous sign-in and startup collection purge. Require a phone-authenticated UID for profile access and uploads. Disable cleartext traffic, automatic backup and external sync broadcasts. Restrict camera sharing to a dedicated folder.
- [x] Separate discovery reads from private users and deleted_accounts. Publish coarse coordinates and filter ineligible ages. Use deleted_ids for deletion signals.
- [ ] Back up staging data. Reconcile old phone-derived IDs to verified UIDs with owner review. Rebuild discovery_profiles without precise coordinates, add isOnboardingCompleted, migrate deleted_ids and retire legacy duplicates. Ensure unverified profiles stay hidden. Test rollback before production migration.
- [x] Deploy and test deny-by-default database and storage rules. Restrict private documents and archives to their owner. Check declared age, public field names, UID, image metadata and size. Restrict chats to active, unblocked matches.
- [ ] Validate actual image bytes and moderation status on a trusted server. Enforce age assurance, quotas, moderation, billing and notification fan-out on the backend.
- [ ] Redact phone numbers, tokens, location, chat content and photo URLs from logs. Review local caches, device transfer, image access expiry and session revocation. Replace ID-derived message keys with a reviewed protocol before claiming end-to-end encryption.

## 3. Sign in and create a profile

- [x] Reject invalid calendar dates, check the 18–80 range, preserve ten-digit numbers starting with a calling code and reject photo upload failures.
- [ ] Test fresh install, valid SMS, automatic verification, wrong/expired codes, resend, throttling, offline errors, changing numbers, process restart, logout and account switching. Verify all cached data resets.
- [ ] Confirm supported countries and validate numbers for each. Test birthday boundaries on the server. Review age assurance, age changes and underage reporting.
- [ ] Check camera, gallery, rotation, large files, denied access, upload retry, photo removal and moderation. Verify only approved images are visible to other accounts.
- [ ] Exercise every onboarding step, back navigation, interrupted save, duplicate submit and profile edit. Verify saved fields on a second device. Test location refusal, approximate location, filters, empty results and changed preferences.

## 4. Verify discovery, matches and safety

- [ ] Use accounts A and B plus unrelated C. Check pass, like, super-like, rewind, daily limits and renewal. Confirm a single mutual match on both devices and no access for C.
- [ ] Test messages, photo attachments, read state, retries, offline reconnect, duplicate prevention, timestamps and notification privacy. Test background delivery after reboot, denied notifications and battery restrictions.
- [ ] Block in both directions, unmatch, pause and close an account. Check discovery, likes, history, media and notifications immediately and after restart. Confirm stale cached profiles disappear.
- [ ] Submit a report from profile and chat. Confirm restricted evidence access, moderator queue, response owner, escalation and appeal. Provide working support and safety contacts.
- [ ] Implement permanent deletion including Auth, photos, archives, nested documents and cache cleanup under a reviewed retention policy. Current closure archives the profile for restoration. Test recovery and irreversible deletion separately.

## 5. Payments, policies and rollout

- [x] Stop the app from opening checkout or granting paid access from a client payment callback.
- [ ] For a free launch remove remaining premium promises and upsell controls. For a paid launch verify distribution-channel billing requirements, implement backend verification, then test cancellation, refunds, expiry, duplicate receipts, restore and renewal in a sandbox.
- [ ] Publish accessible terms, privacy policy, community standards, adult eligibility and account-deletion instructions. Review consent, data disclosures, store rating and permissions with the responsible owners.
- [ ] Test TalkBack, contrast, keyboard focus, slow networks, cold start, scrolling, battery and crash recovery. Verify crash reporting contains no sensitive data.
- [ ] Run a closed adult beta. Assign on-call and moderation coverage, validate backup restore, monitoring and rollback. Record sign-off before staged rollout and monitor crashes, login failures, delivery, abuse reports and unexpected charges.
