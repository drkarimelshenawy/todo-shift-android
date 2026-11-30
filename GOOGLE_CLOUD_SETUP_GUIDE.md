# ExMore — Google Cloud operational setup status

Updated 30 November 2026. Implementation and external acceptance are separate. The native adapters, encrypted backup, document-provider scheduling and record sync are implemented; real Google authorization and Drive/two-device acceptance remain unverified. See `docs/FINAL-DEVELOPMENT-HANDOVER.md` for tested source and artifacts.

## Verified identity and existing infrastructure

| Item | Actual value |
|---|---|
| External application label | ExMore - Life Planner |
| Package / namespace | com.exmore.app |
| Existing Google / Firebase project | appcore-2026 |
| AppCore project | exmore |
| Original signing alias | todoshift |
| Original certificate SHA-1 | b22507fbf2898f42b6cde38e186163bcdd0acd05 |
| Original certificate SHA-256 | aecf41e372d7204dacf6ebb93f02414b265c8d97fd5508023287aa2fc6da6ea9 |
| Existing Web client in source | 316863421809-fhjbra0e6d4vf10gnnc6bcj0rodvaegp.apps.googleusercontent.com |
| Existing Android client in source | 316863421809-1uu5nf9jk24fd2n4outae6kgu395k2aa.apps.googleusercontent.com |
| SHA-1 associated with that source Android client | 20800a20913c168e08408020fca373dbf84dcba2 — differs from the original signer |

The fingerprints were extracted independently from original-signed APKs and matched against the original signing configuration recovered from GitHub Actions run 45530786388. Current CI uses the existing TODOSHIFT signing secrets without exporting them. The newer EXMORE keystore secrets contain another certificate and are deliberately rejected. No replacement certificate was generated.

The existing Web ID is consumed through Google's generated `default_web_client_id`; a validated `EXMORE_GOOGLE_WEB_CLIENT_ID` Gradle property can override it when actual console configuration requires it. Client IDs are public identifiers, not client secrets. The source SHA-1 mismatch does not prove another correct Android OAuth client is absent in Google Console.

## Actual access blocker

Repeated Cloud Browser navigation to https://console.cloud.google.com/ returned “Site Unavailable — Unable to access this site”, including the final retry. No project, consent screen, API or OAuth settings were visible. This was not an observed login/2FA challenge. No Google settings were changed, and no project or paid service was created.

Required intervention is a working, authorized Google Cloud Console session in an accessible automation environment. If Google then requests account login, security verification or ownership confirmation, only that step needs owner interaction. Do not send passwords or OAuth access tokens in chat. The configuration operations below remain executable work once access is available; they are not represented as completed or delegated by default.

## One consolidated list of pending external work

1. Inspect the existing `appcore-2026` project; preserve all other applications and legacy Android registrations. Reuse it if appropriate. Do not create another project, database, server or billing plan.
2. Check/enable Google Drive API v3. Inspect Google Auth Platform Branding, support/operator identity, Audience and publication status. Use actual verified owner information; do not invent support contacts or accept declarations that cannot be verified.
3. Check Data Access: optional sign-in identity scopes; Drive authorization separately requests only `https://www.googleapis.com/auth/drive.appdata`. No account password, user content or Google identifiers go to AppCore. Follow Google's actual consent/verification requirements for the selected scopes and audience.
4. Verify an Android OAuth client for `com.exmore.app` and original SHA-1 `b22507...acd05`; add/correct only the ExMore client if needed. Retain unrelated and legacy clients. Record SHA-256 above wherever applicable. Verify the Web client audience used by Credential Manager. Never embed a Web client secret, administrative key or service-account key in Android.
5. Complete real operator/support information and publicly accessible HTTPS privacy/support pages, then configure actual URLs in Google. In-app AR/EN disclosure is updated; it does not establish public policy hosting or Google verification. Publication/verification must follow the real Google review, not a source-code flag.
6. Run real original-signed sign-in, account switch/sign-out, Drive authorization denied/revoked/expired, encrypted upload/read-back/list/restore/delete and automatic scheduling. Verify account pinning and unchanged local content on switch/sign-out.
7. On two independently installed Android devices using the same user-owned Drive account and recovery passphrase, verify concurrent edits, deletion tombstones, explicit conflicts, financial bundle integrity, offline changes, encrypted restore on a new device and work retry after process death/reboot. No claim of instantaneous or exactly timed background sync.

## Implemented adapters and boundaries

`GoogleAccountStore` uses Android Credential Manager / Google ID. `GoogleDriveSettings` and workers use Google's AuthorizationClient with an explicitly selected Android account. Tokens remain in memory. `DriveFiles` uses Drive API v3 appDataFolder and encrypted transport streams with downloaded-ciphertext checksum verification. Manual restore reuses the existing archive inspection, selective restore, safety copy and transaction recovery engine.

Automatic Drive and persistable document-tree backups use WorkManager with daily/weekly/calendar-month scheduling, optional Wi-Fi and retention. The archive uses the user's portable recovery passphrase; only the optional scheduling convenience copy is wrapped with Android Keystore. A document provider's local read-back is not proof of remote provider replication.

`RecordSync` / `PortableSync` use encrypted immutable revisions, stable keys, version vectors, retained tombstones and explicit conflicts. Related financial data forms one atomic conflict unit. Full state fingerprints reject changes during a merge; older manual restore requires review before further synchronization. Automatic sync is optional and defers foreground activity, conflicts and consent requests. No developer-owned user-data backend exists.

`CloudContracts.kt` remains a legacy compatibility seam, with a fail-closed disabled fallback. Its presence does not describe the native adapters as unimplemented and does not establish external readiness. `CloudReadinessStore` retains historical local backup preferences and identifiers; they were not arbitrarily migrated.
