# Testing Console

Four layers, cheapest first. Each one catches what the one before can't.

| Layer | Where | When | What it catches |
|---|---|---|---|
| Unit tests (`app/src/test`) | JVM, in "Build APK" | Every push; a failure blocks the release | Logic: search ranking, calculator, prayer times, athan choice, weather, layout file, fitting |
| CI robot (`app/src/androidTest` + `ci/device-test.sh`) | Android 15 emulator, "Device test" workflow | On demand: the new feature's journeys when it lands (saves Actions minutes) | Crashes and broken screens on a real Android: journeys, looks, Arabic, text sizes, dock rows, cold starts, kill/restart, 4,000 monkey taps on the minified release build |
| SEND REPORT (`Trail.kt`, `Report.kt`) | Anyone's phone | When something looks wrong | What actually happened on that phone: device, settings, permission states, last crash, athan log, last 150 actions |
| Firebase Robo (`firebase-robo.yml`) | Real Samsung phones in Google's lab | Mondays and on demand, once set up | One UI quirks the emulator doesn't have |

## CI robot

`.github/workflows/device-test.yml` builds the debug app, the journeys and the release app,
boots an API 35 emulator and runs `ci/device-test.sh`:

1. Debug build: Console becomes the home app, permissions are granted (not CALL_PHONE: the
   robot never dials), then `JourneyTest` walks through setup, home, search (maths checked
   against the calculator), every settings group, all four looks, Arabic, text sizes, dock rows
   1–3 extra, the ATMOS and scratchpad panels, and quick open/close churn. Screenshot at every
   stop (`FAIL-<test>.png` when a step fails), plus `bug-report.txt` built on the device.
2. Release build (minified, like the phone's): 5 cold starts with timings, a background kill
   and return, then monkey (random taps, swipes and keys; the seed is in the report so a crash
   can be replayed with the same seed).
3. Logcat is scanned for this app's crashes and ANRs only.

The report (`report.md` + `device-report.zip` with screenshots and logs) replaces the assets
of the **device-report** pre-release on every run; a summary is posted as a check annotation.
It is separate from "Build APK": a slow emulator never holds up a release, and a robot failure
doesn't block one either (it shows red instead).

It does not run on every push (about 12 Actions minutes a run). When a feature lands, it is
started for that feature's journeys only (input `journeys`, e.g. `j09b_weather_place`), with no
release build or monkey. Blank `journeys` runs the full walk; `events` > 0 adds the release
build, cold starts, kill/restart and the monkey. Run by hand: Actions → Device test → Run
workflow. From a session:

```
curl -X POST -H "Authorization: Bearer $GH_TOKEN" \
  https://api.github.com/repos/hbalbaa3-code/console-launcher/actions/workflows/device-test.yml/dispatches \
  -d '{"ref":"main","inputs":{"journeys":"j09b_weather_place","events":"0"}}'
```

## SEND REPORT

`[SYS] → SYSTEM → DIAGNOSTICS → [SEND REPORT]` opens the share sheet with a plain-text report.
The person chooses where it goes (WhatsApp, email…); nothing is sent by itself.

In it: app version, phone model, Android version, screen and font scale, default-home state,
permission states, settings summary (look, language, rows per tab, hidden sections, prayer
method and alert types), weather age and last error, last crash, athan log, and the last 150
actions (`Trail`: "search opened", "look → ink", "weather update: ok"…).

Left out on purpose: scratchpad text, anything typed in search, contact names and numbers,
app names, and exact location (the report gives it to one decimal, about 10 km).

## Firebase Robo: one-time setup

1. Go to console.firebase.google.com, add a project (any name; Analytics off). The free Spark
   plan is enough: 5 real-device runs a day, the workflow uses 2.
2. Open console.cloud.google.com for that project → IAM & Admin → Service accounts → Create:
   name `console-robo`, roles **Firebase Test Lab Admin** and **Storage Object Viewer**
   (plus **Service Usage Consumer** if the run complains about APIs).
3. On the account: Keys → Add key → JSON. A file downloads.
4. In APIs & Services, enable **Cloud Testing API** and **Cloud Tool Results API**.
5. GitHub repo → Settings → Secrets and variables → Actions → New repository secret:
   `GCP_SA_KEY` = the whole JSON file's text, `GCP_PROJECT` = the project id.
6. Actions → "Real Samsung test (Firebase Robo)" → Run workflow.

Until both secrets exist the workflow does nothing but print "Not set up yet". The key is
written to a temp file only to sign in and is deleted straight after; it is never printed.
Results: `robo-report.zip` on the **device-report** pre-release, and a Firebase console link
(with videos) inside `report.md`.
