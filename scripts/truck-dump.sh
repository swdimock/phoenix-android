#!/usr/bin/env bash
# Read-only identity dump of the real head unit. Writes under docs/captures/unit-<timestamp>/.
# Usage: ANDROID_SERIAL=<serial-or-ip:5555> bash scripts/truck-dump.sh
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
# Git Bash rewrites /odm/... into C:/Program Files/Git/odm/... unless this is set.
export MSYS_NO_PATHCONV=1

serial="$(adb get-serialno 2>/dev/null | tr -d '\r' || true)"
if [ -z "${ANDROID_SERIAL:-}" ]; then
  # Prefer the wireless head unit when more than one adb target is listed.
  unit="$(adb devices | awk '/:.*device$/{print $1; exit}')"
  if [ -n "$unit" ]; then
    export ANDROID_SERIAL="$unit"
    serial="$unit"
  fi
fi
if [ -z "$serial" ] || [ "$serial" = "unknown" ]; then
  echo "No device. Connect with adb connect <unit-ip>:5555 or USB, then set ANDROID_SERIAL." >&2
  adb devices -l
  exit 1
fi
if [[ "$serial" == emulator-* ]]; then
  echo "Refusing to dump an emulator ($serial). Set ANDROID_SERIAL to the head unit." >&2
  exit 1
fi

out="docs/captures/unit-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$out"
echo "Dumping $serial -> $out"

adb shell getprop > "$out/getprop.txt"
adb shell wm size > "$out/wm-size.txt"
adb shell wm density > "$out/wm-density.txt"
adb shell pm list packages -f > "$out/packages.txt"
adb shell pm list packages -3 > "$out/packages-3rd.txt"
adb shell dumpsys package com.syu.ms > "$out/pkg-syu-ms.txt" || true
adb shell settings list system > "$out/settings-system.txt" || true
adb shell settings list global > "$out/settings-global.txt" || true
adb shell settings list secure > "$out/settings-secure.txt" || true

pull_one() {
  local remote="$1" dest="$2"
  adb pull "$remote" "$out/$dest" >/dev/null 2>&1 && echo "pulled $remote" || echo "missing $remote"
}
pull_one /oem/app/config.txt config.txt
pull_one /oem/app/fyt.prop fyt.prop
pull_one /system/build.prop build.prop

for pkg in com.syu.ms com.syu.canbus com.syu.air com.syu.radio com.syu.bt; do
  path="$(adb shell pm path "$pkg" 2>/dev/null | tr -d '\r' | sed 's/^package://' | head -1)"
  if [ -n "$path" ]; then
    adb pull "$path" "$out/${pkg}.apk" && echo "pulled $pkg from $path"
  else
    echo "package $pkg not found"
  fi
done

adb shell screencap -p /sdcard/phoenix-dump.png >/dev/null 2>&1 || true
adb pull /sdcard/phoenix-dump.png "$out/screen.png" >/dev/null 2>&1 || true
adb shell rm /sdcard/phoenix-dump.png >/dev/null 2>&1 || true

echo "Done. Review $out before installing anything."
ls -la "$out"
