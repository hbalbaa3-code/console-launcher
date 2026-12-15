# Console Launcher: final report for the master brief

Build **0.1.29** (`build-29`, commit `2a30d21`) · 26 Oct 2026. I had no access to a phone, so every
claim here comes from source code, CI runs or published timetables.

## 1. Repository assessment

**Starting point (0.1.23, commit `9f76722`).** It built in CI and the working tree was clean.
There were **no tests**, and lint ran only for fatal issues. I couldn't build locally: the network
proxy blocks the Android SDK, Maven and the Gradle servers.

**Most important defects and risks found:**

1. **No tests.** Ranking, prayer maths, alarm selection and the layout file format could break
   silently.
2. **Auto-launch could fire twice, or open a weak (fuzzy) match.**
3. **Alerts could go inexact without the user knowing.** A revoked exact-alarm permission or
   One UI battery management could drop them, and they were only re-armed at narrow moments.
4. **Signing material is in the repository.** Both keystores and their passwords are in the
   working tree and every commit (SECURITY.md §9.3).
5. **Accessibility:** touch targets were about 30 dp, and most controls had no semantic labels.
6. **Privacy gap:** on Android 12+, device-to-device transfer wasn't excluded.

**Architecture.**
- A single module with process-wide singletons, one ViewModel, and SharedPreferences JSON with
  a versioned format.
- Proportionate to the product. **No rewrite needed or done.**
- **No INTERNET permission**, so the app can't make network requests itself.

**Assumptions still unverified:** alarm delivery under One UI battery management, every One UI
settings intent, TalkBack output, the largest font scale, the Arabic layout of the new rows, and
search latency on the A56.

## 2. Change summary

| Problem | Change | Files | Trade-off |
|---|---|---|---|
| No tests | 52 JVM unit tests; CI runs them first, and a failure blocks the release | `app/src/test/**`, `build.gradle.kts`, `build.yml` | Test-only dependencies (JUnit 4, org.json) are not shipped |
| Ranking noise; no typo tolerance | Tiers: exact > prefix > word > initials > substring > fuzzy (fallback only) > typo (last resort) | `data/Search.kt` | Fuzzy hits disappear when real matches exist (deliberate) |
| Auto-launch race and weak matches | Once per opening; strong match only; never alongside a settings action; 180 ms cancel | `ui/SearchDrawer.kt`, `Search.uniqueStrongMatch` | Slightly fewer auto-launches, by design |
| No settings or tools in search | 25 settings actions (EN/AR), maths without `=`, a web fallback row, unknown-command help, recents on an empty prompt; Enter: app > action > web | `data/SystemActions.kt`, `data/Commands.kt`, `ui/SystemShortcuts.kt`, `ui/SearchDrawer.kt` | — |
| Alerts silently inexact | Re-armed on every return home; prayer bar shows "ALERTS MAY BE LATE" | `MainActivity.kt`, `ui/TelemetryHud.kt` | One cheap alarm call per return home |
| No default athan | Your two recordings built in (Fajr / regular, Opus 80 kb/s); own files override; Fajr never uses the regular athan | `res/raw/*.ogg`, `athan/Athan.kt`, `AthanService.kt`, settings, onboarding | APK grew from 2.7 MB to 8.8 MB |
| Accessibility | 48 dp touch areas, roles and labels on controls; accent swatches as radio buttons | `ui/Components.kt`, `ui/TelemetryHud.kt`, `ui/SettingsPanel.kt`, `ui/CommandLine.kt` | Settings rows about 4 dp taller |
| Hierarchy and control | Prompt framed in the accent; sections can be hidden; MINIMAL / CONSOLE / POWER presets; clock 12/24h; haptics switch | `data/LayoutStore.kt` (`HomeSection`, `HomePreset`), HUD, HomeScreen, settings | Presets only bundle the toggles: tabs, pins, notes and prayer settings never change |
| Device-transfer gap | `data_extraction_rules.xml` excludes everything | manifest, `res/xml` | A new phone needs a layout export |
| Release robustness | Debug build plus lint summary in CI; runs queue instead of cancelling | `build.yml`, `build.gradle.kts` | CI takes about 1 min longer |
| Undocumented | ARCHITECTURE, SECURITY, RELEASE (+ phone checklist), USABILITY-TEST, PROGRESS | `docs/` | — |

## 3. Verification

| Check | Result | Evidence or limitation |
|---|---|---|
| Debug build | **Pass** | `assemblePersonalDebug` in CI runs 28 and 29 |
| Release build | **Pass** | `assemblePersonalRelease` + `bundlePlayRelease`; APK 8.8 MB, both athans inside (checked in the zip) |
| Unit tests | **Pass: 52/52** | CI "Unit tests" notice, run 29. Build 24 *failed* on a real ranking bug, which was then fixed |
| UI / instrumentation tests | **Not run** | No emulator in CI and none set up; no device access |
| Lint | 0 errors, 31 warnings | Mostly style and versions; `DataExtractionRules` remains as a warning for Android 10–11, which `allowBackup=false` already covers |
| Search behaviour | **Partially verified** | Ranking suite with top-1 expectations (EN/AR, typos, acronyms, ambiguity); not checked on a phone |
| Prayer notifications | **Partially verified** | Times match the Cairo and Makkah tables (±2 min); alarm selection and recording choice are tested; **delivery and playback not checked on a phone** |
| Permissions and security | **Issues found** | Signing material in the repo (not changed, needs your decision); device-transfer gap (fixed); permissions justified (SECURITY.md) |
| Performance | **Not measured** | Search timing is now recorded in DIAGNOSTICS on the phone; no numbers yet |

## 4. Remaining risks

- **Confirmed defects:** none open that I know of.
- **Possible defects needing investigation:**
  - `Settings.Panel` and hidden intents (hotspot) on One UI;
  - whether the decimal keypad offers `,` and `-` on Samsung Keyboard;
  - the HUD at the largest font scale.
- **Device behaviour not yet tested:**
  - alarms under deep-sleeping-apps;
  - lock layer behaviour after reboot, force-stop and a revoked overlay permission;
  - audio focus during calls;
  - TalkBack;
  - RTL layout of the new rows.
- **Product assumptions that need real users:**
  - whether people understand the prompt as the main control;
  - whether the presets help;
  - whether the athan modes are clear.

  All of this is set out in USABILITY-TEST.md.

## 5. Next three actions

1. **Run the RELEASE.md phone checklist on your A56**, especially athan delivery (items 5–8) and
   send me the DIAGNOSTICS search times. It turns the biggest "partially verified" rows into real
   results.
2. **Decide on signing remediation step A** (keystores and passwords into Actions secrets, same
   key, updates keep working). Also generate a fresh Play upload key before any Play upload. Both
   need your authorization.
3. **Fix what the phone check finds**, then run 3–5 sessions of the usability plan before any
   wider release.
