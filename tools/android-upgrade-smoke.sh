#!/usr/bin/env bash
# Disposable emulator only. Verifies OS upgrade and launch; not Google account acceptance or content-fixture validation.
set -euo pipefail
mkdir -p emulator-evidence
# Retain partial screenshots and hierarchy even when an assertion stops the test.
trap 'adb pull /sdcard/Download/exmore-visual-qa/. emulator-evidence/ >/dev/null 2>&1 || true' EXIT
BASELINE_CODE="${BASELINE_CODE:-81}"
BASELINE_APK="${BASELINE_APK:-baseline/app-release.apk}"
case "$BASELINE_CODE" in 81|84|85) ;; *) exit 2;; esac
test -s "$BASELINE_APK"
test -s candidate/ExMore-4.4.7-vc86-CANDIDATE.apk
adb logcat -c
adb install "$BASELINE_APK"
adb shell dumpsys package com.exmore.app > emulator-evidence/baseline-package.txt
grep -q "versionCode=$BASELINE_CODE " emulator-evidence/baseline-package.txt
adb shell monkey -p com.exmore.app -c android.intent.category.LAUNCHER 1
sleep 3
adb shell pidof com.exmore.app
adb shell am force-stop com.exmore.app
adb install -r candidate/ExMore-4.4.7-vc86-CANDIDATE.apk
adb shell dumpsys package com.exmore.app > emulator-evidence/candidate-package.txt
grep -q 'versionCode=86' emulator-evidence/candidate-package.txt
task_before=$(sed -n 's/.*userId=\([0-9]*\).*/\1/p' emulator-evidence/baseline-package.txt | head -1)
task_after=$(sed -n 's/.*userId=\([0-9]*\).*/\1/p' emulator-evidence/candidate-package.txt | head -1)
test -n "$task_before" && test "$task_before" = "$task_after"
adb shell monkey -p com.exmore.app -c android.intent.category.LAUNCHER 1
sleep 3
adb shell pidof com.exmore.app
adb shell screencap -p /sdcard/exmore-upgrade.png
adb pull /sdcard/exmore-upgrade.png emulator-evidence/exmore-upgrade.png
adb logcat -d -b crash > emulator-evidence/crash-log.txt
if grep -q 'Process: com.exmore.app' emulator-evidence/crash-log.txt; then exit 1; fi
echo "PASS: original-key v$BASELINE_CODE -> v86 Android package upgrade, UID retained, launch alive. Google, downloader installer UI and content fixtures NOT verified." > emulator-evidence/RESULT.txt
adb install -r candidate/ExMore-visual-androidTest.apk
adb shell am instrument -w -r -e class com.exmore.app.appcore.ExMoreVisualDeviceTest com.exmore.app.test/androidx.test.runner.AndroidJUnitRunner | tee emulator-evidence/visual-instrumentation.txt
grep -q 'OK (2 tests)' emulator-evidence/visual-instrumentation.txt
adb pull /sdcard/Download/exmore-visual-qa/. emulator-evidence/
