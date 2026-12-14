#!/usr/bin/env bash
# Pull launcher captures and a logcat snapshot from the head unit.
# Usage: ANDROID_SERIAL=<serial-or-ip:5555> bash scripts/truck-pull.sh
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
export MSYS_NO_PATHCONV=1

serial="$(adb get-serialno 2>/dev/null || true)"
if [[ "$serial" == emulator-* ]] || [ -z "$serial" ] || [ "$serial" = "unknown" ]; then
  echo "Refusing: target must be the head unit. ANDROID_SERIAL=$serial" >&2
  exit 1
fi

out="docs/captures/pull-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$out"
adb pull /sdcard/Android/data/com.phoenix.launcher/files/captures "$out/" || \
  adb shell run-as com.phoenix.launcher ls files >/dev/null 2>&1 || true
adb logcat -d > "$out/logcat.txt" || true
adb shell dumpsys activity services com.phoenix.launcher > "$out/launcher-services.txt" || true
echo "Pulled into $out"
find "$out" -type f | head -50
