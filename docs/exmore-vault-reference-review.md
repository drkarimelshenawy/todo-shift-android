# Vault reference review · ExMore 4.4.12 (91)

This review branch builds on the approved premium Compose implementation at
`ff65e2661990c6c54189bc2a98faf9125939620f`. It does not replace that work with a parallel
Vault, change the release identity, or publish an APK.

## Reference pass

- Security & Privacy: sculpted shield, light/dark sweep background, denser actionable rows.
- Vault Security Center: the same authenticated settings and controls, with tighter spacing
  and updated navy/gold artwork. Status remains derived from the authenticated record read.
- Setup: the same actual four-step flow with a branded header, prominent PIN lengths and
  an honest recovery-key preview. The key is generated only after credential confirmation.
  Import remains available but no longer interrupts the first-time credential layout.
- Immediate exit lock, screen-capture protection, recovery-key validation and all backup,
  restore and sync paths retain the upstream behavior. No sample recovery key is displayed.

## Acceptance

- JVM checks: `VaultCryptoTest` and `VaultSetupFlowTest`.
- Device: `VaultGateSetupDeviceTest` on a fresh install. Cover a four-point pattern, PIN
  confirmation, copy/paste and a working Security Center control.
- Visual: use the explicitly opted-in `exmoreVisualFixture=true` tests on a fresh emulator
  with synthetic data only. They render the real layout into test-only images; they do not
  remove `FLAG_SECURE` from the production activity. Compare all three viewport images with
  the accepted references; review RTL, increased text size and small screens.
- Source review or a successful build alone does not establish visual parity.
