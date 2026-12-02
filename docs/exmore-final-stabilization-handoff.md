# ExMore final stabilization batch — source handoff

Baseline / rollback reference: `6fd56dd0e43011e6c4cf15348d5a9bb6298180f0`. Existing branch `feat/exmore-privacy-4410-20261202`, no main merge, no version change, no APK or automatic release. Keep vault preview disabled in normal distribution until acceptance.

## Changes
1. Required re-entry of the independently saved vault recovery key during initial setup. Before first write, check the decoded key and authenticate the newly encrypted key wrap and payload. Preserve existing credentials and data. Recovery receipt is scoped to the vault.
2. Existing security center: verified storage inventory, warning when no confirmed backup/sync receipt is recorded for this vault, and sync history capacity status. A historical receipt does not prove a file still exists. Receipts from before vault-specific identity tracking may not appear.
3. Existing Data Health route, with Advanced shortcut: explicit read-only checks of current stores, attachment references/files, duplicate IDs, calendar/task/shift/workplace/obligation references, financial invariants, and existing health diagnostics. Take a read snapshot under the existing data gate; calculate potentially expensive overlap checks off the UI thread and outside the write gate. No auto-repair, delete or telemetry. Original manual maintenance controls are retained.
4. Vault language and layout direction follow ExMore's preferences. Source-level AppCore fix coalesces duplicate resume/tap lookups and avoids clearing pending update notices while MainActivity is paused. No new central configuration or schedule.
5. Record-level three-way merge for an authenticated single remote head descending from a known verified common ancestor. Unchanged or independently changed records are retained; delete/edit and divergent edit conflicts require choices for every conflicting ID. No timestamp winner, no automatic application. Older local ciphertext retained; old remote history retained. No common ancestor or multiple heads: previous whole-snapshot review remains. Scope: only the vault; ordinary planner sync schema unchanged. The review currently shows titles, source and available modification times, not a full rich-content diff.
6. History preflight: inspect listed revision count and bytes, warn at 80% of 200 entries or 64 MiB, reject an upload that would exceed the read budget based on the listed snapshot. Concurrent devices may still cross that bound. No cloud version deletion or compaction is enabled. Full safe long-term compaction requires a separately verified multi-device checkpoint protocol; it is not represented as complete.

## Executed independent tests
Kotlin/JVM assertion harness, no Android build. Source text was reconstructed from GitHub fetch and checked against exact Git blob SHA before compilation. Actual command output:
- VaultCrypto.kt `2f5144d476b7a5c6ce8e2a5933e531ede244f093` and NeoIntegrityRules.kt `452dd10630c6f79ca3043a6ed984b7f49cf87474`: 20/20 checks passed.
- VaultRecordMerge.kt `47f81551c1db947f7620cf81576ddbd9b8d2c750`: 10/10 checks passed.
- VaultSyncPolicy.kt `d5fe1b4fade392689db4dd9be8808b66419a8964` and VaultHistoryBudget.kt `0fd8378ea503eb7709fcdd5e6cbfd4511838057b`: 19/19 checks passed.
Total 49/49 standalone assertions. These are not a full JUnit/Gradle suite, device or network tests. Tests were also added to repository for subsequent CI.

## Acceptance blockers — must not declare release ready
Local environment has Kotlin but no Android SDK or Gradle; direct GitHub clone DNS is unavailable. Full Android compilation, lint, instrumentation, existing suite, physical phone UI across themes and AR/EN, startup profiling, lifecycle/Keystore, interruption-safe note moves, two-device Drive merge/restore, backup verification and end-to-end AppCore push remain unverified. Long-term history compaction is not implemented; the conservative bound remains. No change to existing storage schemas, signing key, production distribution or app version was intended. Existing app-wide performance/formatting/data integrity cannot be certified without the full Android acceptance suite. Source only, not a production sign-off.
