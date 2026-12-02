# ExMore Vault — approved scope, amendment 12–17 (2026-12-02)

Baseline: 81f402bc5507a77711f1f4c7aec680d099e5be9f, current ExMore 4.4.10 / 89. Continue on the existing branch; no APK, CI run, distribution or version bump for individual amendments.

## Product
- Separate vault in Notes header between Search and More; no new bottom tab. Optional hiding of entry and optional pinned launcher shortcut with a navy/gold safe icon. Every entry route must authenticate, including shortcuts and warm starts.
- Standalone full-screen surface, same typography/layout conventions, dark by default, selectable light/follow-app mode independently, explicit lock and back.
- Templates: passwords, bank cards (no dedicated PIN/CVV), accounts, identities/documents, secure notes, recovery codes, custom records. Custom fields (text, secret, number, email, URL, date, phone, encrypted attachment); categories, colors/icons, edit, internal search, sorting, password generator, encrypted trash (30 days), encrypted import/export. No favorites, password-reuse detection, strength scoring, autofill, browser, sharing or central accounts.
- Move existing notes/documents only after verified encrypted copy; reconcile linked tasks/calendar/attachments and prevent ordinary search/preview leaks. Warn that earlier copies cannot be retroactively erased.

## Authentication and recovery (latest decisions supersede earlier password-only proposals)
- Choose exactly one primary local credential: hidden pattern (minimum six distinct points, no visible trace), numeric PIN (minimum six digits), or textual passphrase (minimum 12 chars). Confirm setup. Require current credential or an already authorized recovery mechanism to change it. Progressive persistent delay; no automatic wipe.
- Optional biometric and device credential, each separately OFF by default. Use platform prompts, not raw fingerprints or device PIN capture. Android cannot select a specific enrolled finger. Only offer device-credential-only key path on supported OS; no silent fallback when disabled. New biometric enrollment must invalidate biometric-only key.
- Generate independent random high-entropy recovery key, display once and confirm safe storage. No email, Firebase password-reset, server, AppCore or Google-account bypass. Existing enabled alternate unlock or recovery key can rewrap local credential; losing all valid methods makes encrypted content unrecoverable. Explicit confirmed reset to an empty vault is the only destructive fallback.
- Mandatory lock on leaving vault/app, screen off, background and process restart; configurable inactivity lock, default immediate on leaving; block screenshots/recents, sensitive clipboard with bounded expiry. No plaintext in logs, search, widgets, notifications, saved state, caches or analytics.

## Crypto/storage/backup
- Separate authenticated encryption for all records including names and attachments. Random data key, unique IVs, versioned format, Keystore-bound local credential wrap (especially low-entropy PIN/pattern), separate portable recovery wrap. Biometric/device credential must gate key use cryptographically, not just UI.
- Vault inclusion in general encrypted local/Drive manual/automatic backups and sync is optional and OFF by default. Preserve inner encryption; portable data must omit device key material/local low-entropy verifiers. Restore on another device requires ordinary backup password (if outer envelope used) and vault recovery key, then local credential enrollment. Never silently replace a vault or resolve conflicting records; preserve previous ciphertext and support rollback.
- Independent encrypted import/export. No vault payload, metadata, keys or account dependency in AppCore.

## Release gates
No production entry enabled until Android compilation, security review, tests for tampering, recovery, credential changes, authentication policies, lifecycle, clipboard, backup/import, cross-device sync and note move are passed. Existing failing CI is not proof of success. No production data migration or distribution during this batch.
