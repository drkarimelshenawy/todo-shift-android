#!/usr/bin/env bash
set -uo pipefail
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell svc power stayon true
python3 tools/exmore_vc103_upgrade_smoke.py baseline/ExMore-vc100.apk delivery/ExMore-4.4.7-vc103.apk 100
rc100=$?
adb uninstall com.exmore.app || exit 1
python3 tools/exmore_vc103_upgrade_smoke.py baseline/ExMore-vc102.apk delivery/ExMore-4.4.7-vc103.apk 102
rc102=$?
test "$rc100" = 0 && test "$rc102" = 0
