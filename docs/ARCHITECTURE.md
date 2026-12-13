# Architecture

This document describes the code as it stands now, not plans. It's one Gradle module,
`app/src/main/java/dev/console/launcher/`.

## Components

```
ConsoleApp (Application)            process singletons, built once: returning home never reloads
├─ AppRepository   data/            LauncherApps (all profiles), per-package diffs, launch, shortcuts
├─ IconCache       data/            48dp renders (monochrome layer or colour), LRU + PNG disk cache
├─ LayoutStore     data/            tabs, pins, scratchpad, settings, scores; JSON in SharedPreferences
│   └─ LayoutCodec                  the file format (v1/v2), used by prefs, backups and export
├─ TelemetrySource data/            battery and network callbacks; free space read only while visible
├─ PrayerStore     data/            prayer + alert settings (SharedPreferences "prayer")
├─ WeatherStore    data/            ATMOS: Open-Meteo fetch, last reading cached in filesDir
└─ WidgetSlot      data/            one AppWidgetHost slot

MainActivity → HomeScreen (ui/) ← LauncherViewModel (UI state + store flows)
AthanReceiver → Athan → AthanService         (athan/, optional)
```

**State:**
- The VM holds UI state as Compose `mutableStateOf` (drawer open, query, overlays, flash
  messages) and exposes store `StateFlow`s.
- Activities push the few deep-tree preferences into `IconLook` / `UiPrefs` with `LaunchedEffect`,
  never during composition.

**Threads:**
- One serial IO lane writes the layout.
- Icon drawing runs on `Dispatchers.Default`; PNG reads and writes on IO.
- Backups are debounced by 5 s.

## Search and commands

Everything goes through the drawer prompt, which interprets input in this order:

1. **Prefix commands** (`data/Commands.kt`): `=` / `:c` maths and unit conversion, `:w` web,
   `:t` scratchpad note. A bare `:` or an unknown `:x` shows help.
2. **Implicit commands:** plain arithmetic (`245*18`) or a conversion starting with a number
   (`0.5 in to mm`). A bare number stays an app search.
3. **App ranking** (`data/Search.kt`). `normalize()` folds case, separators, harakat, Arabic
   letter forms and Eastern digits. Each app gets a tier, lower is better:

   | Tier | Name | Example |
   |---|---|---|
   | 0 | exact | |
   | 1 | prefix | |
   | 2 | word prefix | |
   | 3 | initials | `gm`, `wb`/`wab`, `r&s` |
   | 4 | substring | |
   | 5 | fuzzy subsequence | only if nothing in tiers 0–4 matched |
   | 6 | typo (edit distance 1–2) | only if nothing matched at all |

   Ties go to launch count, then alphabetical order.
4. **Settings actions** (`data/SystemActions.kt`): keywords in English and Arabic; intents in
   `ui/SystemShortcuts.kt`. They're listed under ACTIONS after the apps.
5. **Web fallback row** for any query of 2+ characters.

**Enter** picks a strong app match (tier ≤ 3) first, then the first action, then the web.

**Auto-launch** fires only when all of these hold:
- the setting is on;
- the query has 2+ characters;
- exactly one app matches, at tier ≤ 3;
- no settings action matches;
- it hasn't already fired since the drawer opened;
- 180 ms have passed with no further typing.

## Prayer times and athan

- **Times:** `PrayerCalc.day()` follows the praytimes.org method: methods, Asr factor,
  high-latitude rules, per-prayer offsets. It runs in the device's time zone; the offset is taken
  at noon of that date, which handles DST days.
- **Hijri:** `java.time.HijrahDate` (Umm al-Qura).
- **Scheduling** (`athan/Athan.kt`):
  - Exactly **one** alarm is armed: the next prayer with an alert. It uses a single
    PendingIntent (request code 1, `FLAG_UPDATE_CURRENT`), so it can't duplicate.
  - Exact alarms are used when allowed; otherwise `setAndAllowWhileIdle`.
  - It's re-armed after each firing, on app start, every time home comes back, on settings
    changes, and from `AthanReceiver` (boot, package replaced, time set, time-zone change,
    exact-alarm permission change).
  - A firing more than 10 min late is skipped.
- **Playback** (`AthanService`):
  - A media foreground service on the alarm stream, with transient audio focus.
  - It stops when audio focus is lost (for example a call), after 10 min at most, or on STOP
    (notification action, notification tap or swipe, or `[STOP]` on the prayer bar).
  - On silent or vibrate (unless set to ignore) or during a call, it posts a notification
    instead of playing.
- **Recordings:**
  - A user file in `filesDir/athan`, else a built-in one from `res/raw`.
  - Fajr has its own and never uses the regular one (`Athan.choose`).
  - A recording that won't play falls back to the synthesised beep.

## System integration

- **Default home:** RoleManager `ROLE_HOME`, with a fallback to the default-apps settings screen.
- **Widgets:** `AppWidgetHost`, one slot; bind and configure flow in `MainActivity`.
- **Lock screen:** Samsung's. The lock layer (an overlay over the keyguard) was removed in
  0.1.33.
- **Fonts:** each weight is an Android `Typeface` built with `CustomFallbackBuilder`: the Latin
  face, then IBM Plex Sans Arabic, then the system chain. It's wrapped as a Compose
  `AndroidFont`, so Arabic gets a matching weight instead of Samsung's system font.
- **Motion:** `ui/Motion.kt` → `MotionSpec` holds every duration and easing. Panels, the drawer
  and settings groups use its enter/exit tweens; the dock's tab drag uses its spring.
- **Crash log:** the last uncaught exception goes to `filesDir`, and can be shared from
  `[SYS] → DIAGNOSTICS`.

## Build, test, release

See [RELEASE.md](RELEASE.md).

**Tests:** JVM unit tests (JUnit 4) in `app/src/test`. They cover:
- search;
- commands and units, implicit maths, percent/VAT, phone and date guards;
- contacts: name matching and typed-number matching;
- settings actions;
- prayer times against published tables, and the 20-minute "MIN AGO" window;
- next-alert and recording choice;
- the layout format and presets.

Instrumentation runs separately: the on-demand "Device test" workflow drives the app on an
Android 15 emulator (scripted journeys, cold starts, monkey stress). It is not part of every build;
see TESTING.md.

## Decisions and their reasons

| Decision | Why |
|---|---|
| Compose, single module, no DI or navigation libraries | One developer, about 9k lines; libraries would add more weight than they save |
| `INTERNET` for the weather only | Weather can't come from anywhere else. Open-Meteo needs no key or account; only the rounded prayer location is sent, every 30 min while home is visible |
| No notification listener, accessibility service or SMS | Play Protect blocks phone-sideloaded APKs that declare them (seen in practice) |
| No lock layer (removed in 0.1.33) | It duplicated the home HUD, needed an overlay permission and a permanent service, and could never replace the secure keyguard |
| One alarm for the next alert only | Can't duplicate; small to reason about; re-armed often |
| Presets are bundles of section toggles | One UI, no migration; existing layouts read as "Console" |
| Signing keys as Actions secrets, never in the repository | So CI builds install over each other without the keys being public; see SECURITY.md |

## Known limitations

- **Not checked on a phone yet:** alarm delivery under One UI battery management, every settings
  intent on One UI, TalkBack, the largest font scale, Arabic layout of the new rows.
- Search ranks on the main thread, memoised per keystroke. For a few hundred apps it is well under
  a frame; timing is shown in DIAGNOSTICS.
- One widget slot.
- Instrumentation tests run on demand only ("Device test" workflow), not on every push.
