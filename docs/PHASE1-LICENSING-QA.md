# ExMore phase 1 development candidate
Base: 4.4.4 / 100, 1859a23887c27a41556b1394b12ef6b931f84f1a.
Candidate: 4.4.5 / 101, for development only. Same application ID and original signing configuration.
Ported CashTracker branch feat/1.1.0-auto-trial (28f5c22ede64a434be305ec5365ae5c701bdf647), adapting only app-scoped identity, storage, protocol and UI. Requires the matching AppCore development branch feat/exmore-phase1-licensing (base b5b841564cb3044ae64397f1a5f7699349cdd795).
License access requires verified Google Firebase identity, signed bound lease, persistent hardware-backed key, fresh attestation on activation/renewal, App Check and Play Integrity. Status cannot extend the offline lease. No data wipe or signing-key replacement. Existing user login must be verified once on upgrade. Post-update popup uses exact build's exmorePostUpdateNotices document; acknowledged once per installed build.
## Before release
- Android compilation/lint/instrumentation still required: this environment has no Android SDK, Gradle or javac, and no original private signing key. No APK was built.
- Use original signature (SHA256 aecf41e372d7204dacf6ebb93f02414b265c8d97fd5508023287aa2fc6da6ea9), verify installed upgrade and unchanged planner/Vault/Cash Book data.
- Provision only an isolated owner QA AppCore configuration, independent ExMore policy, ExMore Play Integrity package and verified Firebase app registration. Do not enable production or publish a release.
- Real device acceptance: explicit Google login, existing/new account, code and auto-trial, renew, suspend/revoke, wrong account/device/signature, expired lease, airplane mode, reboot, minimum version, direct shortcut and widget, foreground/background, backup preservation, post-update offline retry and acknowledgement, clean install vs upgrade. Verify active content cannot be accessed via any alternate activities or background paths. UI, widget cache and full storage boundary are not yet audited on device.
- Pure Java/Kotlin test sources transferred; not executed because JDK compiler and Android toolchain are unavailable.
