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
# TEMPORARY: pictures in the log, for review
sudo apt-get install -y -q imagemagick >/dev/null 2>&1
for f in screens/*.png; do convert "$f" -resize 420x -quality 60 /tmp/s.jpg; echo "IMG $(basename "$f" .png) $(base64 -w0 /tmp/s.jpg)"; done
if ! grep -q "^OK (" result.txt; then
  mkdir -p screens
  adb exec-out screencap -p > screens/99-at-failure.png
  convert screens/99-at-failure.png -resize 420x -quality 60 /tmp/s.jpg; echo "IMG 99 $(base64 -w0 /tmp/s.jpg)"
  adb logcat -d -t 400 '*:E' | tail -150
  exit 1
fi
