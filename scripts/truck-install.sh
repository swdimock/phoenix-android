#!/usr/bin/env bash
# Install launcher, HVAC bar and the AA receiver on the REAL head unit.
# Never installs mock-syu-ms (that package id is com.syu.ms and would replace the vendor service).
# Never sets HOME, so the stock launcher stays in charge.
# Usage: ANDROID_SERIAL=<serial-or-ip:5555> bash scripts/truck-install.sh
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
export MSYS_NO_PATHCONV=1

serial="$(adb get-serialno 2>/dev/null || true)"
if [[ "$serial" == emulator-* ]] || [ -z "$serial" ] || [ "$serial" = "unknown" ]; then
  echo "Refusing: target must be the head unit, not an emulator. ANDROID_SERIAL=$serial" >&2
  adb devices -l
  exit 1
fi

./gradlew --no-daemon :hvac-bar:assembleDebug :launcher:assembleDebug

adb install -r -g hvac-bar/build/outputs/apk/debug/hvac-bar-debug.apk
adb install -r -g launcher/build/outputs/apk/debug/launcher-debug.apk
adb shell appops set com.phoenix.hvacbar SYSTEM_ALERT_WINDOW allow || true

RECEIVER_APK=build/receiver/aa-receiver-debug.apk
if [ -f "$RECEIVER_APK" ]; then
  adb install -r -g "$RECEIVER_APK"
  adb shell appops set com.andrerinas.headunitrevived SYSTEM_ALERT_WINDOW allow || true
  echo "Installed AA receiver"
else
  echo "No $RECEIVER_APK — run scripts/build-receiver.sh first if you want the AA test today"
fi

echo "Installed on $serial. Stock launcher is still HOME."
echo "Open Phoenix Launcher from the app drawer (do not set it as the default HOME yet)."
echo "Do not tap the HVAC bar until the capture has been reviewed: write indices are still unverified."
