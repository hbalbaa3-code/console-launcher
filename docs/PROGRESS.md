# Console Launcher: progress log

Status labels, from weakest to strongest:

- **Implemented**: the code is written.
- **Compiled (CI)**: the GitHub Actions build passed.
- **Unit-tested (CI)**: JVM tests cover it and pass in CI.
- **Device-verified**: someone has checked it on a phone.

The owner runs the app daily, but the phone checks in [RELEASE.md](RELEASE.md) aren't recorded here
as done, so nothing below is marked device-verified.

## Audit fixes and clock commands (13 Dec 2026)

All 24 findings of the 13 Dec audit, plus two prompt commands. Implemented; compiled,
unit-tested and linted in CI; not device-verified.

- **INK look survives a restart** (critical): the layout file now keeps every look the app offers;
  a test checks the two lists match.
- **Athan after a restart**: re-armed at `LOCKED_BOOT_COMPLETED` from a device-protected copy of
  the prayer settings, before the first unlock; personal build declares `USE_EXACT_ALARM`.
- **App list**: one conflated worker applies package changes in order; work-profile
  pause/resume refreshes the list, and opening a paused work app asks to resume it.
- **CI**: actions pinned to SHAs, read-only token by default with a separate publish job, keys
  decoded only inside the build step, fonts from a pinned commit and fatal if missing, lint
  blocking, release numbers never go backwards, old releases pruned to 20.
- **Backup**: export and import now carry prayer, weather place and custom athan recordings.
- **Reach and legibility**: the search prompt sits at the bottom above the keyboard; settings
  has a CLOSE at the bottom; the faint text colour meets 4.5:1 in every look.
- **Smaller fixes**: athan audio focus and async prepare, unlocated warning names Cairo,
  cancelled widget picks are quiet and orphaned widget IDs are released, usage history is
  capped at 300 apps, a failed pull-down of the notification shade says so, the home cursor
  stops blinking after a few seconds.
- **`timer 10` / `alarm 7:30 am`** (also `مؤقت`, `منبه`): handed to the phone's Clock app with
  `AlarmClock.ACTION_SET_TIMER` / `ACTION_SET_ALARM`; bad input shows how to type it.

## Testing layers (13 Nov 2026)

| Layer | Status |
|---|---|
| CI robot: emulator journeys + screenshots, cold starts, kill/restart, monkey, logcat scan → `device-report` pre-release | Added (`device-test.yml`, `ci/device-test.sh`, `JourneyTest`) |
| In-app action trail (last 150, kept across restarts, attached to crash logs) + SEND REPORT | Added (`Trail.kt`, `Report.kt`) |
| Firebase Robo on real Samsung phones | Ready, dormant until `GCP_SA_KEY` / `GCP_PROJECT` secrets exist (`firebase-robo.yml`) |

## Reliability round after the three audits (13 Nov 2026)

Three independent reviews (Claude, ChatGPT, Gemini) of the 0.1.50 source, cross-checked
against the code. Decision: no Play Store release planned; no new features this round.

| Finding (source) | Verdict | Done in 0.1.51 |
|---|---|---|
| Weather cache had no location: a fresh reading for place A could show under place B (ChatGPT) | Real | Cache stores its coordinates; a reading 3 km+ away (or of unknown origin) is refetched; any location change triggers a check. Unit-tested |
| `currentFix()` fell back to a last-known fix of any age (ChatGPT) | Real | Fallback only if under 6 h old and accurate to 10 km. Unit-tested |
| Location request not cancelled on timeout; helper thread left running (ChatGPT) | Real | `CancellationSignal` + `invokeOnCancellation` stop both |
| Athan reliability unproven on One UI (all three) | Real risk | Battery check with [FIX] (Unrestricted), local ATHAN LOG (armed / arrived + lateness / played / skipped + why / failed), in [SYS] → ATHAN |
| Lint never fails the build (ChatGPT) | Real | `abortOnError = true` (errors only; 0 today) |
| Calculator edges untested (ChatGPT) | Gap | Tests: huge/tiny numbers, overflow, nesting, negatives, temperature boundaries, 0.1+0.2 |
| ViewModel too big (all three) | Real | Weather + AUTO location moved to `AtmosCoordinator` |
| Media-playback service type "crashes" / is a policy violation (Gemini) | Rejected | Exact alarms are exempt from background-start limits; refusal already falls back to a notice |
| SCHEDULE_EXACT_ALARM "rejected by Play" (Gemini) | Rejected | The Play-restricted one is USE_EXACT_ALARM (not used) |
| Export race, geocoder ANR (Gemini) | Rejected | Immutable snapshot; geocoder runs off the main thread with a timeout |
| Separate prayer and weather locations (ChatGPT) | Declined | Both are meant to follow you together |

Still open: device test pass (RELEASE.md), screenshot tests (need a test library: ask first),
signing keys in the repo (since moved to Actions secrets), Hijri sighting offset.

## Builds in this round (26 Oct 2026)

| Build | Commit | Result |
|---|---|---|
| 24 | 0bac540 | **Failed on purpose**: a new test caught "reel" also matching Microsoft Excel. Nothing was published |
| 25 | b6573ae | Green: 42 tests |
| 26 | 69d5d54 | Green: 48 tests (command layer) |
| 27 | 123d330 | Green: 50 tests (accessibility, sections, presets) |
| 28 | 0edbf2a | Green: 52 tests, debug build and lint added (built-in athans) |
| 29 | 2a30d21 | Green: 52 tests, lint 0 errors / 31 warnings (privacy rules, docs) |

## What's done, and how far each item is verified

| Item | Status |
|---|---|
| CI test gate: unit tests run before anything is published | Compiled · working (build 24 was blocked) |
| CI: debug build, full lint (non-blocking), queued runs | Compiled · lint reports 0 errors |
| Search ranking suite (exact / prefix / word / initials / camel-case / substring / fuzzy / typo / Arabic / Eastern digits / empty) | Unit-tested |
| Exact beats prefix; fuzzy only as a fallback; typo tier last; initials ignore spaces | Unit-tested |
| Auto-launch: once per opening, strong match only, not when a settings action also matches, 180 ms cancel | Rule unit-tested · UI compiled · **not on a phone** |
| Settings actions by name, English and Arabic (25 screens) | Matching unit-tested · intents compiled · **One UI targets not checked** |
| Maths and conversions without a prefix; unknown-command message; web fallback row; recent apps on an empty prompt | Parsing unit-tested · UI compiled |
| 48 dp touch areas, roles and spoken labels (buttons, HUD cells, accent swatches, athan modes, prompt) | Compiled · **TalkBack not checked** |
| Clock 12/24h; haptics on/off | Saving unit-tested · UI compiled |
| Hideable home sections; MINIMAL / CONSOLE / POWER presets (bundles of the toggles only) | Unit-tested · UI compiled |
| Prayer times vs published Cairo and Makkah tables (±2 min) | Unit-tested |
| Next-alert choice; recording choice (Fajr never uses the regular athan) | Unit-tested |
| Built-in athans (Fajr + regular, Opus 80 kb/s, 6 MB) as defaults; own files override; × restores | Choice unit-tested · in the APK (checked) · **playback not on a phone** |
| Athan re-armed on every return home; "ALERTS MAY BE LATE" warning; tagged previews | Compiled · **not on a phone** |
| Onboarding: OFF / NOTIFY / ATHAN for all prayers, with permission prompts | Compiled |
| Prayer details: "calculated on the phone" and minute adjustments | Compiled |
| Privacy: data-extraction rules exclude everything from cloud backup and device transfer | Compiled |
| Search time measured on the phone (DIAGNOSTICS) | Compiled · **no numbers yet** |
| Docs: ARCHITECTURE, SECURITY, RELEASE (+ phone checklist), USABILITY-TEST | Written |

## Corrections to the 0.1.23 audit

- **M6 was partly wrong.** `.gitignore` does **not** list the keystores; that line of the audit
  came from misreading command output. The exposure itself is real: the keystores and their
  passwords are tracked. See SECURITY.md §9.3.
- **The audit said `allowBackup=false` also stopped device-to-device transfer.** That's not true on
  Android 12+, and it's fixed in build 29.
