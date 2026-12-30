#!/usr/bin/env bash
# Installs the app and its walk-through test, runs it, and copies the pictures out before uninstalling.
set -uo pipefail
./gradlew --no-daemon installDebug installDebugAndroidTest || exit 1
APP=io.github.kkrampis.mailharbor
adb logcat -c
# A slow emulator can cover the app with "Launcher is not responding".
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
adb shell am instrument -w "$APP.test/androidx.test.runner.AndroidJUnitRunner" | tee result.txt
adb pull "/sdcard/Android/data/$APP/files/pictures" screens || true
if ! grep -q "^OK (" result.txt; then
  mkdir -p screens
  adb exec-out screencap -p > screens/99-at-failure.png
  adb logcat -d -t 400 '*:E' | tail -150
  exit 1
fi
