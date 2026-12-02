# Vault implementation handoff — 2026-12-02

Source continuation after security center e6669b4; no APK, version change, distribution or GitHub Actions run in this batch.

Implemented in source:
- Verified two-phase move of ordinary notes/A4 records, preserving original rich content, revision history and bounded attachments. Existing linked tasks, hidden/locked notes and pending drafts block the move; detach/unlock/save first. A failed source commit retains the original. Prior external backups cannot be retroactively erased. Cleanup errors are explicitly surfaced.
- Separate opt-in Drive revision namespace, uses existing manual and automatic sync transport/schedule and existing outer backup passphrase. Inner vault ciphertext persists; no AppCore payload. No silent conflict merge or replacement: review complete snapshots inside the vault, then sync again to publish a successor. A different vault cannot overwrite an existing one. Empty device stages import with independent recovery key. Previous remote revisions are retained. Local safety copies can be reviewed and restored.
- Local reset after explicit RESET confirmation and Android device credential confirmation; retains the old encrypted portable data, disables outbound backup/sync and removes local vault wraps. This is not recovery.
- PDF preview uses a seekable memory-backed Android proxy file descriptor with bounded page rendering. Unsupported types stay encrypted.
- Sync history is deliberately bounded (200 revisions, aggregate download 64 MiB, max 4 conflicting heads); no remote history pruning yet. A limit error stops the operation rather than deleting data. Attachments currently limited to 2 MiB/file, four per record, within total encrypted payload cap. Record-level cross-device merge is not implemented; conflict review selects full snapshots.

Release gates: preview remains opt-in until Android compilation, device QA, credential and lifecycle validation, actual local/Drive backup-restore, sync from two devices, note move including interruption/cleanup, PDF preview, reset and regression tests pass. No claim of production readiness.
