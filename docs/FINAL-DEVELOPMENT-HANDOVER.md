# ExMore development handover — 30 November 2026

## Operational continuation — 4.4.4 / 83 (supersedes the historical candidate-82 status below)

Work continues on the same official development branch. Added since 7a01baf:

- Process-scoped StateFlow download state; explicit connection/download/hash/signature/ready/installer/wait states; real byte progress; strong-ETag/Range resume; immediate connection cancellation; safe restart when Range is ignored; fresh policy validation before installation; official permission UI; existing ExMore theme/AMOLED/language/logo.
- Recovered the actual original signing route from run 45530786388: `TODOSHIFT_KEYSTORE_B64`, `TODOSHIFT_KEYSTORE_PASSWORD`, alias `todoshift`. The newer EXMORE secret contains a DIFFERENT certificate: SHA-256 812b9ee20bddd6831d9d88d4fda2819f1e8a9f8a111dcfc6095659e81756ec7d. It is not permitted for the final APK. The original SHA-1 is b22507fbf2898f42b6cde38e186163bcdd0acd05 and original SHA-256 remains aecf41e372d7204dacf6ebb93f02414b265c8d97fd5508023287aa2fc6da6ea9. Original-secret verification succeeded in run 46360949840.
- That run compiled Debug/Release source and passed 51 tests across 11 suites, then Lint rejected two new findings (notification permission check and photo state producer). Both are corrected in the continuation; no rules were disabled. Final updated-source pipeline acceptance remains pending until its run completes.
- Encrypted immutable Drive sync revisions, vector clocks, stable record keys, tombstones, explicit conflict review, atomic financial bundle, guarded transactional restore and verified successor compaction. Automatic sync is optional, roughly eight-hour WorkManager intervals, deferred while any application activity is visible. Existing foreground reload/draft preservation behavior is retained. No newest-snapshot replacement.
- Manual/automatic Drive backup still uses the original encrypted backup/restore engines. Drive upload/download now stream ciphertext instead of building multiple in-memory multipart copies. Google-selected account stays pinned. Automatic scheduling passphrases are wrapped by Keystore and excluded from exports; the user's recovery passphrase remains usable on a new device.
- Consented general/exact-version V2 topics, native message service, branded notification icons, observed deduplicated event counters, safe optional operational analytics, and local privacy controls. Topics match the official AppCore contract. No production capability was approved, broadcast sent or update policy published. FCM notification-payload messages shown by Android in the background bypass the foreground service; globally strict background deduplication/receipt tracking requires upstream data-only delivery and separate acceptance. Counters remain observed samples, not total delivery/account counts.
- Public config continues the existing V1 endpoint as explicitly required by the V2 integration contract; maintenance and `disable_cloud_services` gate cloud functions only. Local planner/backup data remain accessible. Original owner/pilot paths are retained separately from normal UI.
- Added disposable Android emulator upgrade/launch check for original-signed v81 to v83. This is explicitly not Google login/Drive/two-physical-device acceptance or a full downloader installer UI test.

Automatic document-provider backup has also been implemented: user-selected persistable tree permission, account-free local/external/provider destinations, encrypted export, streamed read-back checksum, calendar-based scheduling, retention and retry/status UI. It reuses the existing backup engine and Keystore-wrapped recovery passphrase. Providers may defer remote synchronization; acknowledgement/read-back is not proof of a provider's remote replication. Actual SAF provider acceptance is pending.

External operational gates remain: Cloud Browser again returned “Site Unavailable” for Google Cloud Console; OAuth Branding/Audience/Drive API/public policy/production verification cannot be completed from that page. Current config SHA-1 20800a... is not the original b22507... signer; Google clients must be independently checked/updated before calling original-signed login operational. Real Google account consent, cloud restore, two-device sync, AppCore anonymous/App Check/notification acceptance, provider-specific SAF background behavior and exhaustive physical-device UI/accessibility testing are not proven. No connected Android device was present locally. All output remains a development candidate until these gates are satisfied. The previous section below is retained as historical evidence, not current implementation status.

Status: INCOMPLETE DEVELOPMENT CANDIDATE. This is not an operationally complete final release.

Repository: drkarimelshenawy/todo-shift-android. Verified visibility: public.
Base branch: feat/exmore-official-identity-migration, HEAD 0dc7d3f at checkout.
Development branch: feat/exmore-final-user-owned-data-20261130.
Candidate identity: com.exmore.app, namespace com.exmore.app, AppCore exmore, 4.4.3 / 82.
Authoritative AppCore V2 reference was inspected at commit 690dfd16690d96b7b22af671f1377743d958d70e and current branch checkout 7f19451130504e2cbca6987275f076568434eddd.

## Implemented changes, with verification limits

| Requirements | Implementation | Remaining acceptance |
|---|---|---|
| 1–3, 15–16 | Native V2 resolver reads simpleReleases/exmore_android_production, validates target/channel/schema/asset, evaluates optional/required/deadline/scheduled/stopped policies. V1 fallback only after HTTP 404. No offline cached enforcement. | Real published policy and signed-device end-to-end test. Required policy currently informs the user; connected-service enforcement remains incomplete. |
| 4–5 | Bounded HTTPS APK download, byte progress, average speed/estimated time, cancellation/retry, SHA-256, package/version/size, independently installed-signer match; FileProvider opens Android installer; subsequent startup confirms matching version receipt. Native Compose dialog supports system light/dark. | Build/device test, source-permission flow, branded theme/RTL/accessibility review, independent stage transitions and resumable downloads. UI does not yet inherit every ExMore theme. |
| 6 | Not applicable: ExMore is Android Native only. | No Web implementation introduced. |
| 7, 9–11 | Existing notification, config, diagnostics and local recovery implementations preserved. | Unified V2 broadcasts/receipts, token lifecycle and real analytics/crash/performance acceptance still incomplete. No account-analytics protocol invented. |
| 8, 12 | Isolated existing anonymous identity reports V2 installation contract in addition to V1; optional registration privacy control independent of Google sign-in and push permission. Owner pilot tools removed from normal Advanced entry. | Production rules/anonymous authentication/App Check acceptance. Registration remains consent-based, not enabled silently for all users. V2 failures preserve V1 reporting. Notification capability/metrics are not claimed; metrics=null. |
| 13, 18 | Isolated development branch, original application identifiers and signing identity retained. | No production change, merge, release publication or update policy publication performed. |
| 19 | External label ExMore - Life Planner, with ASCII hyphen and spaces. Internal label ExMore retained. | Launcher/device acceptance. |
| 20–21 | Increased date corner inset and adjusted available measured width without increasing grid height. Replaced CIRCLE with open tapered Canvas brush ring, transparent centre. Other configured decoration styles retained. | Calendar screenshots across small/large devices, AR/EN, dark/AMOLED/themes and selection overlap acceptance. |
| 22–23 | Credential Manager / Google ID local profile with optional sign-in, switch and sign-out. Separate Drive AuthorizationClient pinned to selected Google account. Reuses real default Web client ID already in google-services.json; optional Gradle override. Tokens remain in memory. | OAuth branding/audience/API activation and real sign-in validation unavailable. Profile photo URL is retained locally but photo rendering remains incomplete. |
| 24 | Manual Drive upload/list/download/delete in appDataFolder; existing encrypted export and existing inspect/password/restore UI reused. Successful upload requires re-downloading ciphertext and comparing SHA-256. Local SAF path preserved. | Real Drive upload/restore, cancellation and storage/error tests. Large archives currently buffered in memory, limited to 100 MiB cloud transport; streaming/resumable upload remains incomplete. Remote content summary beyond size/time is not yet shown. |
| 25 | WorkManager one-time chained daily/weekly/calendar-month jobs, network constraints plus Wi-Fi transport check, retries, selectable retention, last-success/estimated-next fields. User recovery passphrase device-wrapped with Android Keystore; account switching/sign-out disables schedule. Background authorization never launches a consent UI. | Actual worker execution after process death/reboot/permission revocation; reliable UI for retries/authorization-required and retry action. Retention cleanup is best effort. Provider-generic automatic SAF backup not implemented. |
| 26 | Not implemented. Snapshot restore is never used as synchronization. | Stable per-record revisions, tombstones, safe financial relationship merging and two-device conflict/deletion testing. This is outstanding development, not merely a Google setting. |
| 27 | Reuses password-based AES-GCM/PBKDF2 backup envelope. Recovery uses user passphrase on a new device; no device-only dependency for archives. Tokens/profile/Keystore secrets excluded from existing export whitelist. New AR/EN disclosure accessible in legal hub. | Public policy hosting/operator/support details, security/device review, final policy reconciliation. Older drafts remain explicitly labelled. |
| 17, 28 | No Google profile, email, subject, token or planner content is sent to AppCore. No unique account totals claimed. | Account Analytics contract adoption and consented aggregate reporting not implemented. |
| 29 | Account, manual Drive backup/restore and automatic schedule controls integrated into existing protected backup page; privacy/update controls in settings. | Fully unified statuses, image rendering, advanced secure developer access and sync settings remain incomplete. |
| 14, 30–31 | Necessary policy tests and local checks performed; Termux signed build/check script provided. Existing OAuth IDs discovered. | Google external setup, signed APK build, full native compilation and operational/device acceptance blocked or outstanding below. |

## Actual verification

- Six JUnit V2 policy tests passed using a cached Kotlin compiler and JSON-java compiled locally: optional/required, deadline/scheduled, stopped/future without fallback, old versions, wrong project/silent Android, untrusted URL/checksum.
- DriveFiles.kt also compiled in that focused JVM pass. This does not verify Google access or Android UI code.
- Gradle compile attempted both offline and online. Both failed before app compilation: Google Services Gradle plugin 4.4.2 could not be resolved from configured repositories. This is not a successful Android build.
- Shell syntax and git whitespace checks passed.
- No emulator/device tests, two-device sync tests, live notification sends, real Drive operations, installer round-trip or APK signature extraction were completed here.

## Consolidated external setup / blockers

1. Cloud Browser https://console.cloud.google.com/ displayed “Site Unavailable — Unable to access this site”, including after one reload. No project/consent/API settings were changed. This was not a sign-in prompt or evidence of a specific bot block.
2. Existing config identifies Google project appcore-2026; Android OAuth client for com.exmore.app and a Web OAuth client already exist in source. Their current active/production status and Drive API enablement are unverified. Reuse is possible subject to owner-project access and Google requirements; no new project/database/server was created.
3. Configured Android certificate SHA-1: 20800a20913c168e08408020fca373dbf84dcba2. This is config evidence, NOT independently extracted certificate evidence.
4. Expected original certificate SHA-256 from existing release workflow: aecf41e372d7204dacf6ebb93f02414b265c8d97fd5508023287aa2fc6da6ea9. Original private signing key/password were not available here; no replacement key generated. Termux script independently checks the provided original key before building and the resulting APK after building.
5. In the existing Google project, verify Drive API; OAuth Branding/Audience/Data Access; support identity and HTTPS policy links; testing vs production and any required Google verification; selected Web client and Android package/SHA-1; revoke/deny/expiry behavior on real devices. A source client ID alone does not establish operational OAuth.
6. Build environment needs Gradle 8.9/JDK17/Android SDK35 and reachable dependency repositories. Termux additionally needs an ARM-compatible aapt2 (script uses it when available). This script cannot recover GitHub signing secrets.
7. AppCore production universalInstallations rules, anonymous auth/App Check and V2 release access must be accepted on the actual signed app. No central production changes were made.

## Termux build

Run `bash tools/termux-final-build.sh` from this branch. It prompts for the original keystore path/password/alias if absent, validates original certificate, runs focused tests/lint/release build, verifies APK signer, records SHA-1/SHA-256/source/package evidence and saves `delivery/ExMore-4.4.3-vc82-CANDIDATE.apk`.
It never uninstalls an app, clears data, changes production or publishes an update. Build output remains a candidate until operational acceptance. Use `delivery/SOURCE-COMMIT.txt` and Git log for the exact source commit.

Changed files are listed in this commit's Git diff. Main additions: AppCorePolicyV2, AppCoreApkDownload, AppCoreUpdateDialog, AppCorePrivacySettings, GoogleAccountStore/Settings, GoogleDriveSettings, DriveFiles, AutomaticDriveBackup, policy tests, disclosure assets and Termux verification scripts. Existing restore/finance/notes/schema engines were not replaced.
