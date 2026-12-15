# Build, test and release

## How a build happens

There's no local Android SDK. Builds happen on GitHub Actions (`.github/workflows/build.yml`), on
every push to `main` (and to `fix/**` branches, which build and test but publish nothing), one at a
time. Pushes queue rather than cancel each other.

| Step | What it does | Blocks the release? |
|---|---|---|
| Fetch fonts | JetBrains Mono, Space Grotesk and IBM Plex Sans Arabic (OFL) from a pinned google/fonts commit, cut to static weights | **Yes** (a release never ships with system fonts) |
| `testPersonalDebugUnitTest` | JVM unit tests | **Yes** |
| `assemblePersonalRelease`, `bundlePlayRelease` | Signed APK and AAB (R8 + resource shrinking; `lintVital` fatal checks) | **Yes** |
| `lintPersonalRelease` | Full lint (`abortOnError`); counts and the top issues appear as a "Lint" notice | **Yes** |
| Report build errors | Compiler errors and failing tests go into an `::error` annotation | — |
| Test summary | A "Unit tests" notice with run, failed, error and skipped counts | — |
| Publish release | A separate job, `main` only, the only one allowed to write: release `build-N`, titled "Console 0.1.N", with `console.apk` and `console-play.aab`; keeps the newest 20 releases | — |

**Versions:**
- `versionCode` is the Actions run number plus 100, and never below the newest `build-N` release plus 1.
- `versionName` is `0.1.N` for the personal build and `1.0.N` for the Play build.
- A failed run publishes nothing. Its number is skipped, so the release numbers can jump.

**Checking from a cloud session:** use the API (see `CLAUDE.md`). The annotations hold the errors
and the notices hold the counts.

## Release checklist

Before calling a build good for daily use:

- [ ] CI is green, with unit tests 100% passing (see the notice).
- [ ] The lint notice shows no new `Error` items compared with the previous build.
- [ ] It installs over the previous version, and tabs, pins, scratchpad and settings survive.
- [ ] The phone checks below pass on the A56.

## Phone checks (manual, A56 / One UI)

Record each result in `CHANGELOG.md` under the build it went into.

**Home and search**
1. Press Home from the drawer, from settings and from an open app: it always lands on the dock.
   Back never leaves the launcher.
2. Search:
   - `chrome`, `wa`, `gm`, `crhome`, `اذكار` give the expected top results;
   - `bluetooth` shows the settings action, and Enter opens Bluetooth settings;
   - `245*18` shows 4410;
   - `weather alexandria` + Enter opens a web search.
3. With auto-launch on, `spot` opens Spotify (or another unique app) **once**. Typing on
   quickly doesn't open it twice.
4. `[SYS] → DIAGNOSTICS → SEARCH TIME` after about 20 searches: write down last, average and max.
   The target is under 16 ms max (one frame).

**Athan**

5. Set one prayer to BEEP a few minutes ahead (adjust its minutes), lock the phone, and wait. It
   should sound on the minute. STOP works from the notification and from the prayer bar.
6. Revoke *Alarms & reminders*: the prayer bar shows "ALERTS MAY BE LATE". Re-grant it, return
   home, and the warning goes.
7. Revoke notifications, then preview ATHAN: it should play with no notification. Re-grant it.
8. Reboot: NEXT ALERT in `[SYS] → ATHAN` is still set.
9. Built-in Fajr preview plays the Fajr athan; the regular preview plays the other one.

**Search, HUD, accessibility, look**

10. Drawer: type `5x5`, `2500 + 14%` and `0100-123-4567`. The first two show a large answer; the
    phone number shows CONTACTS and a `DIAL` row with the `↵` key cap. Enter opens the dialer.
    Drag the dock sideways slowly: it follows the finger and springs back if let go early.
    FREE SPACE matches Settings → Storage. Within 20 minutes of a prayer, the bar says
    `… MIN AGO`. Arabic text uses Plex (compare the weight with the Latin next to it).
11. TalkBack: HUD cells, `[ ]` buttons and athan mode buttons read meaningful labels.
12. Largest system font plus TEXT SIZE ×1.5: nothing in the HUD or dock is cut off.
13. Arabic: drawer groups, action rows, the presets section and the athan rows read right to left.
14. Presets: MINIMAL, then CONSOLE, then POWER. Tabs, pins and the scratchpad text stay unchanged.

## Signing

See [SECURITY.md](SECURITY.md) §9.3. Never change the personal key (`console.jks`, kept by the
owner and in the Actions secrets), its password or the personal `applicationId`. Doing so stops updates installing over the current app.
