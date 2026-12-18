#!/usr/bin/env bash
# The CI robot (run inside the emulator by .github/workflows/device-test-run.yml).
#
#  1. Debug build: install, make Console the home app, grant permissions, run the scripted
#     journeys (app/src/androidTest JourneyTest), pull their screenshots and bug report.
#  2. Release build (minified, as on the phone): cold starts, kill/restart, monkey stress.
#  3. Scan logcat for crashes and ANRs; write out/report.md and out/device-report.zip.
#
# Never prints secrets: nothing here reads the keystore or its passwords.
set -u
PKG=dev.console.launcher
OUT=out
SEED=${MONKEY_SEED:-$(( $(date +%s) % 100000 ))}
EVENTS=${MONKEY_EVENTS:-0}
# Which journeys: blank = all, or test names ("j09b_weather_place,j09_panels"). Only the new
# feature's journeys run day to day; the full walk and the monkey run when asked for.
JOURNEYS=${JOURNEYS:-}
DEBUG_APK=app/build/outputs/apk/personal/debug/app-personal-debug.apk
TEST_APK=app/build/outputs/apk/androidTest/personal/debug/app-personal-debug-androidTest.apk
RELEASE_APK=app/build/outputs/apk/personal/release/app-personal-release.apk
mkdir -p "$OUT/shots"
FAILS=0

log() { echo "[robot] $*"; }
prep() {
  adb shell cmd role add-role-holder android.app.role.HOME "$PKG" 0 >/dev/null 2>&1 || true
  for p in ACCESS_COARSE_LOCATION READ_CONTACTS POST_NOTIFICATIONS; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1 || true
  done
  adb shell appops set "$PKG" SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
}

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# The emulator's own launcher sometimes stops answering while Console is home, and the system's
# "isn't responding" box then covers the screen and blocks every tap. Hide those boxes (crashes
# are still caught from logcat) and switch the stock launcher off, so only Console is home.
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
for l in com.google.android.apps.nexuslauncher com.android.launcher3; do
  adb shell pm disable-user --user 0 "$l" >/dev/null 2>&1 || true
done
# Another phone's screen (the workflow's screen, font, cutout and nav inputs). Each value is
# checked against a plain pattern before it reaches the shell.
if [[ "${SCREEN:-}" =~ ^([0-9]{3,4})x([0-9]{3,4})(@([0-9]{2,3}))?$ ]]; then
  adb shell wm size "${BASH_REMATCH[1]}x${BASH_REMATCH[2]}"
  [ -n "${BASH_REMATCH[4]}" ] && adb shell wm density "${BASH_REMATCH[4]}"
fi
if [[ "${FONT_SCALE:-}" =~ ^[0-9](\.[0-9]{1,2})?$ ]]; then
  adb shell settings put system font_scale "$FONT_SCALE"
fi
if [[ "${CUTOUT:-}" =~ ^[a-z]{3,12}$ ]]; then
  adb shell cmd overlay enable --user 0 "com.android.internal.display.cutout.emulation.$CUTOUT" || log "no $CUTOUT cutout on this image"
fi
if [[ "${NAV:-}" =~ ^(threebutton|gestural|twobutton)$ ]]; then
  adb shell cmd overlay enable-exclusive --user 0 --category "com.android.internal.systemui.navbar.$NAV" || log "no $NAV nav bar on this image"
fi
sleep 3
adb shell wm size > "$OUT/screen.txt"; adb shell wm density >> "$OUT/screen.txt"
echo "font scale $(adb shell settings get system font_scale | tr -d '\r') · cutout ${CUTOUT:-none} · nav ${NAV:-default}" >> "$OUT/screen.txt"
adb logcat -c || true
adb logcat -b crash -c || true

# ---- 1. Journeys ---------------------------------------------------------------------
log "install debug + test APKs"
adb install -r -g "$DEBUG_APK" >/dev/null
adb install -r -g "$TEST_APK" >/dev/null
prep
log "journeys"
CLASS=dev.console.launcher.JourneyTest
if [ -n "$JOURNEYS" ]; then
  CLASS=$(echo "$JOURNEYS" | tr -d ' ' | tr ',' '\n' | sed "s/^/dev.console.launcher.JourneyTest#/" | paste -sd, -)
fi
log "journeys: ${JOURNEYS:-all}"
timeout 900 adb shell am instrument -w -r -e class "$CLASS" \
  "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/journeys-raw.txt" 2>&1
J_SUMMARY=$(grep -E '^OK \(|^Tests run:|FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$OUT/journeys-raw.txt" | tr '\n' ' ')
grep -q '^OK (' "$OUT/journeys-raw.txt" || FAILS=$((FAILS+1))

log "pull screenshots"
adb exec-out run-as "$PKG" tar -cf - -C files shots > "$OUT/shots.tar" 2>/dev/null || true
if tar -tf "$OUT/shots.tar" >/dev/null 2>&1; then
  tar -xf "$OUT/shots.tar" -C "$OUT"
else
  for f in $(adb shell run-as "$PKG" ls files/shots 2>/dev/null | tr -d '\r'); do
    adb exec-out run-as "$PKG" cat "files/shots/$f" > "$OUT/shots/$f"
  done
fi
rm -f "$OUT/shots.tar"
adb exec-out run-as "$PKG" cat files/last_crash.txt > "$OUT/app-crash-debug.txt" 2>/dev/null || true
[ -s "$OUT/app-crash-debug.txt" ] || rm -f "$OUT/app-crash-debug.txt"
adb logcat -d -v time > "$OUT/logcat-journeys.txt" || true

# ---- 2. Release build: starts and monkey (only when monkey events are asked for) -----
START_MS=(skipped)
M_DONE=0
M_CRASH=0
if [ "$EVENTS" -gt 0 ] && [ -f "$RELEASE_APK" ]; then
log "install release (minified) build"
adb uninstall "$PKG.test" >/dev/null 2>&1 || true
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -g "$RELEASE_APK" >/dev/null
prep
adb logcat -c || true

START_MS=()
# Console is the home app, so after a force-stop Android starts it again by itself
# and "am start -W" only brings that copy forward (it reported 0 ms). Read the
# system's own "Displayed ... +NNNms" line for the restart instead.
for i in 1 2 3 4 5; do
  adb logcat -c || true
  adb shell am force-stop "$PKG"
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1 || true
  sleep 4
  t=$(adb logcat -d -s ActivityTaskManager:I 2>/dev/null | tr -d '\r' \
      | grep "Displayed $PKG" | tail -1 | grep -oE '\+[0-9s]+ms' \
      | awk '{ v=$0; sub(/^\+/,"",v); sub(/ms$/,"",v); n=split(v,a,"s"); print (n==2 ? a[1]*1000+a[2] : a[1]) }')
  START_MS+=("${t:-?}")
done
adb exec-out screencap -p > "$OUT/shots/release-first-screen.png" || true

# Kill in the background (as Android does to save memory), then come back home.
adb shell input keyevent KEYCODE_HOME; sleep 1
adb shell am kill "$PKG" || true
adb shell input keyevent KEYCODE_HOME; sleep 3
adb exec-out screencap -p > "$OUT/shots/release-after-kill.png" || true

log "monkey: $EVENTS events, seed $SEED"
timeout 900 adb shell monkey -p "$PKG" -s "$SEED" --throttle 90 \
  --pct-syskeys 3 --pct-appswitch 2 --pct-anyevent 0 \
  --ignore-security-exceptions --monitor-native-crashes -v "$EVENTS" > "$OUT/monkey.txt" 2>&1
M_DONE=$(grep -oE 'Events injected: [0-9]+' "$OUT/monkey.txt" | grep -oE '[0-9]+' | tail -1)
M_CRASH=$(grep -cE '// CRASH|// NOT RESPONDING' "$OUT/monkey.txt" || true)
adb shell input keyevent KEYCODE_HOME; sleep 2
adb exec-out screencap -p > "$OUT/shots/release-after-monkey.png" || true

adb logcat -d -v time > "$OUT/logcat-release.txt" || true
adb logcat -d -b crash -v time > "$OUT/logcat-crash.txt" || true
else
  log "release build and monkey skipped (monkey events: $EVENTS)"
  : > "$OUT/logcat-release.txt"
  adb logcat -d -b crash -v time > "$OUT/logcat-crash.txt" || true
fi

# ---- 3. Scan and report --------------------------------------------------------------
# Only this app's crashes count (the emulator's own apps sometimes crash on their own).
PROBLEMS=$( { grep -hE "ANR in $PKG|Process: $PKG, PID" \
  "$OUT/logcat-journeys.txt" "$OUT/logcat-release.txt" "$OUT/logcat-crash.txt" 2>/dev/null; \
  grep -E '// CRASH|// NOT RESPONDING|// Long Msg' "$OUT/monkey.txt"; } | sort -u | head -60)
N_PROBLEMS=$(printf '%s' "$PROBLEMS" | grep -c . || true)
[ "$N_PROBLEMS" -gt 0 ] && FAILS=$((FAILS+1))
# Stack traces of this app's crashes and ANRs.
grep -hB2 -A30 -E "Process: $PKG, PID|ANR in $PKG" "$OUT/logcat-journeys.txt" "$OUT/logcat-release.txt" "$OUT/logcat-crash.txt" 2>/dev/null | head -400 > "$OUT/stacks.txt" || true
[ -s "$OUT/stacks.txt" ] || rm -f "$OUT/stacks.txt"

SHOTS=$(ls "$OUT/shots" | wc -l)
{
  echo "# Console device report"
  echo
  echo "- Commit: \`${GITHUB_SHA:-local}\` · run ${GITHUB_RUN_NUMBER:-?} · $(date -u '+%Y-%m-%d %H:%M UTC')"
  echo "- Emulator: Android $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r')) · $(tr '\n' ' ' < "$OUT/screen.txt" | tr -d '\r')"
  echo "- Verdict: $([ $FAILS -eq 0 ] && echo 'PASS' || echo "FAIL ($FAILS area(s))")"
  echo
  echo "## Journeys (debug build)"
  echo "$J_SUMMARY"
  echo
  echo '```'
  grep -E '^(==|   (PASS|FAIL)|  [^ ].* -> )' "$OUT/shots/journey.txt" 2>/dev/null
  echo '```'
  echo
  echo "## Release build"
  if [ "$EVENTS" -gt 0 ]; then
    echo "- Cold start (ms, 5 runs): ${START_MS[*]}"
    echo "- Monkey: ${M_DONE:-0}/$EVENTS events, seed $SEED, crashes/ANRs: $M_CRASH"
  else
    echo "- Skipped (journeys only: ${JOURNEYS:-all})"
  fi
  echo
  echo "## Crashes, ANRs and fatal lines in logcat"
  if [ "$N_PROBLEMS" -eq 0 ]; then echo "None."; else echo '```'; echo "$PROBLEMS"; echo '```'; echo "Full traces: stacks.txt"; fi
  echo
  echo "## Files"
  echo "- shots/ ($SHOTS screenshots, numbered in journey order; FAIL-*.png = screen at a failure)"
  echo "- shots/bug-report.txt (SEND REPORT built on the emulator) · shots/journey.txt"
  echo "- journeys-raw.txt · monkey.txt · logcat-*.txt$( [ -f "$OUT/stacks.txt" ] && echo ' · stacks.txt')"
} > "$OUT/report.md"

(cd "$OUT" && zip -qr device-report.zip . -x device-report.zip)
cat "$OUT/report.md"

NOTE="journeys (${JOURNEYS:-all}): ${J_SUMMARY:-no result} · cold start ${START_MS[*]} ms · monkey ${M_DONE:-0}/$EVENTS (seed $SEED) · problems $N_PROBLEMS · $SHOTS shots"
if [ $FAILS -eq 0 ]; then echo "::notice title=Device test PASS::$NOTE"; else echo "::error title=Device test FAIL::$NOTE"; fi
# Why each journey failed, as an annotation: readable from the run page and the API without
# downloading the report.
if ! grep -q '^OK (' "$OUT/journeys-raw.txt" 2>/dev/null; then
  python3 - "$OUT/journeys-raw.txt" "$OUT/stacks.txt" <<'PY'
import re, sys
raw = open(sys.argv[1], errors="replace").read()
parts = []
for m in re.finditer(r"INSTRUMENTATION_STATUS: test=(\S+).*?INSTRUMENTATION_STATUS: stack=(.*?)(?=INSTRUMENTATION_STATUS(?:_CODE)?:)", raw, re.S):
    stack = "\n".join(l for l in m.group(2).splitlines()[:14] if l.strip())
    parts.append(m.group(1) + ": " + stack)
if not parts:
    parts.append(raw[-3000:])
try:
    crash = open(sys.argv[2], errors="replace").read()[:3000]
    if crash.strip():
        parts.append("APP CRASH:\n" + crash)
except OSError:
    pass
text = "\n----\n".join(parts)[:12000]
print("::error title=Journey failures::" + text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A"))
PY
fi
echo "$FAILS" > "$OUT/fails"
exit 0
