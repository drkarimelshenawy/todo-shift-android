#!/usr/bin/env bash
# Run in the checked-out final branch. Never prints passwords or creates a replacement key.
set -euo pipefail
task_repo=$(cd -- "$(dirname -- "$0")/.." && pwd)
cd "$task_repo"
command -v gradle >/dev/null || { echo 'Gradle 8.9 + JDK 17 and Android SDK 35 are required in this environment.'; exit 1; }
command -v keytool >/dev/null || { echo 'JDK keytool is required.'; exit 1; }
test "$(git branch --show-current)" = feat/exmore-final-user-owned-data-20261130 || { echo 'Wrong branch; build stopped.'; exit 1; }
if [ -z "${EXMORE_SIGNING_FILE:-}" ]; then read -r -p 'Original keystore absolute path: ' EXMORE_SIGNING_FILE; export EXMORE_SIGNING_FILE; fi
test -f "$EXMORE_SIGNING_FILE" || { echo 'Original signing key is unavailable. No replacement key will be generated.'; exit 1; }
if [ -z "${EXMORE_SIGNING_PASSWORD:-}" ]; then read -r -s -p 'Original keystore password: ' EXMORE_SIGNING_PASSWORD; echo; export EXMORE_SIGNING_PASSWORD; fi
if [ -z "${EXMORE_SIGNING_ALIAS:-}" ]; then read -r -p 'Original key alias [todoshift]: ' EXMORE_SIGNING_ALIAS; export EXMORE_SIGNING_ALIAS=${EXMORE_SIGNING_ALIAS:-todoshift}; fi
task_expected=aecf41e372d7204dacf6ebb93f02414b265c8d97fd5508023287aa2fc6da6ea9
task_cert=$(keytool -list -v -keystore "$EXMORE_SIGNING_FILE" -alias "$EXMORE_SIGNING_ALIAS" -storepass:env EXMORE_SIGNING_PASSWORD -J-Duser.language=en)
task_hash=$(printf '%s\n' "$task_cert" | sed -n 's/.*SHA256: //p' | tr -d ':' | tr 'A-F' 'a-f')
test "$task_hash" = "$task_expected" || { echo 'Original certificate SHA-256 mismatch; stopped before building.'; exit 1; }
mkdir -p delivery
printf '%s\n' "$task_cert" > delivery/ORIGINAL-CERTIFICATE.txt
git rev-parse HEAD > delivery/SOURCE-COMMIT.txt
task_extra=()
if command -v aapt2 >/dev/null; then task_extra+=("-Pandroid.aapt2FromMavenOverride=$(command -v aapt2)"); fi
gradle --no-daemon "${task_extra[@]}" -I tools/premium_qa.init.gradle :app:testDebugUnitTest --tests 'com.exmore.app.appcore.AppCorePolicyV2Test' --tests 'com.exmore.app.backup.EncryptedBackupTest' :app:lintRelease :app:assembleRelease
task_apk=app/build/outputs/apk/release/app-release.apk
test -s "$task_apk"
task_sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
task_signer="$task_sdk/build-tools/35.0.0/apksigner"
test -x "$task_signer" || { echo 'SDK 35 apksigner is required.'; exit 1; }
"$task_signer" verify --verbose --print-certs "$task_apk" > delivery/APK-SIGNATURE.txt
task_actual=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' delivery/APK-SIGNATURE.txt | tr 'A-F' 'a-f')
test "$task_actual" = "$task_expected" || { echo 'Built APK certificate mismatch.'; exit 1; }
"$task_sdk/build-tools/35.0.0/aapt" dump badging "$task_apk" > delivery/APK-BADGING.txt
grep -q "package: name='com.exmore.app'" delivery/APK-BADGING.txt
cp "$task_apk" delivery/ExMore-4.4.4-vc83-CANDIDATE.apk
sha256sum delivery/ExMore-4.4.4-vc83-CANDIDATE.apk > delivery/APK-SHA256.txt
unset EXMORE_SIGNING_PASSWORD
echo 'Signed CANDIDATE built and verified. OAuth/Drive device validation and multi-device sync remain separate gates; see docs/FINAL-DEVELOPMENT-HANDOVER.md.'
echo "$task_repo/delivery/ExMore-4.4.4-vc83-CANDIDATE.apk"
