#!/usr/bin/env bash
# Darb Widgets' robot, run inside the emulator by .github/workflows/widgets.yml: installs the
# debug build, binds the widgets to a stand-in home screen, and takes screenshots of every
# widget size and the app screen in English and Arabic, light and dark, normal and big text.
# Then scans logcat for crashes. Writes out/report.md and out/shots/.
set -u
PKG=dev.darb.widgets
OUT=out
APK=widgets/app/build/outputs/apk/debug/app-debug.apk
TEST_APK=widgets/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
mkdir -p "$OUT/shots"
FAILS=0
log() { echo "[shots] $*"; }

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
# A56-like screen: 1080 x 2340 at 450 dpi.
adb shell wm size 1080x2340
adb shell wm density 450
# Alexandria's time zone, so the times in the screenshots read as they would on the phone.
adb root >/dev/null 2>&1 || true
sleep 2
adb wait-for-device
adb shell settings put global auto_time_zone 0 >/dev/null 2>&1 || true
adb shell cmd alarm set-timezone Africa/Cairo >/dev/null 2>&1 || adb shell setprop persist.sys.timezone Africa/Cairo || true
# The stock launcher isn't needed (the stand-in home screen holds the widgets) and its
# "isn't responding" box would cover the screenshots.
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
for l in com.google.android.apps.nexuslauncher com.android.launcher3; do
  adb shell pm disable-user --user 0 "$l" >/dev/null 2>&1 || true
done
log "time zone: $(adb shell getprop persist.sys.timezone | tr -d '\r')"
adb logcat -c || true

adb install -r -g "$APK" >/dev/null
adb install -r -g "$TEST_APK" >/dev/null
adb shell appwidget grantbind --package "$PKG" --user 0 || log "grantbind failed"
adb shell appops set "$PKG" SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true

{
  echo "# Darb Widgets robot"
  echo
  echo "| set-up | result |"
  echo "|---|---|"
} > "$OUT/report.md"

run() { # tag lang night font
  local tag=$1 lang=$2 night=$3 font=$4
  adb shell cmd uimode night "$night" >/dev/null 2>&1 || true
  adb shell settings put system font_scale "$font"
  sleep 2
  adb logcat -d -b crash >> "$OUT/crash-runs.txt" 2>/dev/null || true
  adb logcat -c || true
  log "$tag"
  timeout 300 adb shell am instrument -w -r -e class dev.darb.widgets.ShotsTest -e lang "$lang" -e tag "$tag" \
    "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$tag.txt" 2>&1
  if grep -q '^OK (' "$OUT/$tag.txt"; then echo "| $tag | pass |" >> "$OUT/report.md"
  else adb logcat -d -b all 2>/dev/null | grep -iE "darb|AndroidRuntime|am_anr|am_kill|am_proc_died|ANR in|lowmemory|DEBUG" | tail -150 > "$OUT/$tag-log.txt"
    FAILS=$((FAILS+1)); echo "| $tag | FAIL: $(grep -m1 -E 'Error|Exception|FAIL' "$OUT/$tag.txt" | tr '|' '/' | cut -c1-160) |" >> "$OUT/report.md"; fi
  adb shell am force-stop "$PKG"
}

run en-light en no 1.0
run en-dark en yes 1.0
run ar-light ar no 1.0
run ar-dark ar yes 1.0
run en-big en no 1.3
run ar-big ar yes 1.3

adb pull "/sdcard/Android/data/$PKG/files/shots/." "$OUT/shots/" >/dev/null 2>&1 || log "no shots pulled"
{ cat "$OUT/crash-runs.txt" 2>/dev/null; adb logcat -d -b crash 2>/dev/null; } > "$OUT/crash.txt" || true
if grep -q "$PKG" "$OUT/crash.txt"; then
  FAILS=$((FAILS+1)); echo; echo "Crash in logcat:" >> "$OUT/report.md"; grep -A12 "$PKG" "$OUT/crash.txt" | head -40 >> "$OUT/report.md"
fi
echo >> "$OUT/report.md"; echo "Screenshots: $(ls "$OUT/shots" | wc -l)" >> "$OUT/report.md"
echo "$FAILS" > "$OUT/fails"
cat "$OUT/report.md"
