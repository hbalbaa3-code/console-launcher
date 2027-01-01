# Qasd Launcher · قصد

A home-screen launcher for Android, built natively in Kotlin + Jetpack Compose and tuned for
the Samsung Galaxy A56 (One UI, Android 15+). The look is an "Industrial Telemetry Console":
OLED black, 1dp hairline panels, an amber accent, phosphor-green readouts, monochrome app
glyphs and JetBrains Mono / Space Grotesk type. No feed, no ads, no account.

Qasd (قَصْد: purpose, and measure in how you use a thing) is a Retrofit Labs app. It was called
Console until build-197 and Darb (درب) until build-209. The package id, signing key and layout
files are unchanged, so a new build installs over Console or Darb and keeps everything.

This file is the manual for the current build. What changed in each build is in
[CHANGELOG.md](CHANGELOG.md).

## Install

1. Download `qasd.apk` (sent in chat, or the latest GitHub Release `build-N`).
2. Open it on the phone and allow installing from that source if asked.
3. Make Qasd the home app: press Home and choose **Qasd → Always**, or tap `[SET]` on
   the amber banner, or **Settings → Apps → Choose default apps → Home app → Qasd**.

Every build is signed with the same key, so a new APK installs over the old one and keeps your
tabs, pins, scratchpad and settings.

## What's on the home screen

From top to bottom:

| Zone | What it shows | Tap / gesture |
|---|---|---|
| **HUD** | Clock with seconds, date, Hijri date | Tap the clock → your alarms |
| | Next alarm, when one is set | |
| | `PWR` battery % + 12-tick gauge, shown when it needs you (15% or less and not charging) | Tap → battery usage |
| | `FREE SPACE` free internal storage + used-space gauge, shown when space runs low (under 10% or 2 GB) | Tap → storage settings |
| | `NET`, shown when there is no connection or no internet | Tap → internet panel |
| | Prayer bar: five times, next one in amber, `ASR −00:42` countdown and gauge, `IMMINENT` under 15 min, `ASR · 07 MIN AGO` for 20 min after a prayer, a small speaker mark on prayers with a sound alert (two waves: athan, one: beep) | Tap → sunrise, start of the last third of the night, qibla direction and distance, location and method; `[STOP]` while an athan plays |
| **Widget** (optional) | Any Android widget you add | `[ADJ]` resizes / replaces |
| **ATMOS** (optional) | Temperature, sky, high/low, humidity, wind, 12-hour trace, warnings | Tap → full weather; `[UPD]` → update now |
| **Scratchpad** | One line: your last note (and its result). Notes do maths as you type (below) | Tap → opens over home; `CLR`, `UNDO` |
| **Frequent row** (optional) | 4 apps you use most lately | Tap launches, long-press menu |
| **Tabs** | Your dock tabs (HOME, WORK…) | Tap, or drag the dock sideways (it follows your finger); long-press to edit |
| **Dock** | 4 slots per row, 1–5 rows per tab | Tap launches; empty slot → pick an app |
| **Prompt** | `> ` command line | Tap → app drawer; `[SYS]` → settings |

To keep battery, space and the network on home all the time: `[SYS] → HOME → BATTERY, SPACE,
NETWORK → [ALWAYS]`. The phone's status bar shows them anyway.

Home-screen gestures: swipe **up** for the app drawer, swipe **down** for the notification
shade. Home always returns to the dock; Back only closes overlays.

## App drawer and search

Type to filter. Matching order: name starts with it → a word starts with it → initials
(`gm` → Google Maps, `wb` or `wab` → WhatsApp Business, `yt` → YouTube) → contains → fuzzy. Arabic is forgiving: أ إ آ ٱ match ا,
ة matches ه, ى matches ي, harakat are ignored, and ٠-٩ count as 0-9.

Results come in labelled groups (`APPS 12`, `CONTACTS 2`, `ACTIONS`). Exactly one row carries
the amber `↵` key cap: that's what **Enter** runs.

- **Enter** runs the `↵` row: a strong app match first, then a typed number (dialer), a settings
  screen, or a web search.
- **A number** (`0100 123`, 3+ digits): contacts whose number contains it, however either is
  written (`+20 100…`, `0020 100…`, `0100…`). Tap one to call; the `DIAL` row (Enter) opens the
  dialer with the number filled in.
- **A–Z rail** scrubs the list (light tick per letter). It sits on the side of the hand you
  set in `[SYS] → GENERAL → HAND`, and app names sit next to your thumb (`APP LIST: [THUMB]`)
  or start where the language reads from (`[READING]`).
- **Hidden apps** stay out of the list, the recents and the frequent row. Type an app's full
  name and it still shows. Hide or show one from its long-press menu, or bring it back in
  `[SYS] → HOME → HIDDEN APPS`.
- **Settings by name**: `wifi`, `bluetooth`, `text size`, `hand`, `hidden apps`… open that
  setting, Android's or Qasd's own. `qibla` or `قبلة` opens the qibla compass.
- **Auto-launch** (`[SYS] → HOME`, off by default): once you've typed 2+ letters and exactly one
  app matches *by name, word or initials*, it opens by itself, at most once per drawer opening.
  A substring- or fuzzy-only match never auto-launches; keep typing within 0.18 s to cancel.

### Commands

With the search box empty, three pills sit at its right edge: `[=]` `[:w]` `[:t]`. Tap one to
start that command (or type it).

| Type | Does |
|---|---|
| `= 2*(3+4)` or `:c 2*(3+4)` | Live calculator in the top slot, answer in large type. Tap or Enter copies the result. `+ − * / ^ ( )`; `%` is remainder; commas, × ÷ x and Arabic digits are accepted |
| `245*18`, `5x5`, `300/4`, `2500 + 14%`, `2500 - 10%`, `15% of 2000`, `2000 x 15%` | Maths without `=`. Phone numbers (`0100-123-4567`) and dates (`26/10/2026`) stay searches; `12000 - 3500` with spaces is a sum |
| `257k mi to km`, `100 km/h to mph`, `400 Nm to lb ft`, `1 feddan to m2`, `60 m3/h to l/min`, `5000 م إلى كم` | Unit conversion, no `=` needed (`to`, `in`, `→` or `إلى`). Numbers take k / M / B (257k = 257,000). 15 kinds: length (mm cm m km in ft yd mi nmi mil µm), area (m² ft² ha acre feddan qirat…), volume (mL L m³ gal imp gal qt pt cup fl oz bbl…), weight (mg g kg ton lb oz stone ct…), temperature (C F K), pressure (Pa kPa MPa bar mbar psi atm mmHg kgf/cm²…), speed (m/s km/h mph knots m/min ft/min), flow (L/s L/min m³/h gpm cfm), time (ms s min h day week month year), energy (J kJ MJ cal kcal Wh kWh BTU), power (W kW hp PS BTU/h TR), force (N kN kgf lbf), torque (N·m kgf·m lb·ft lb·in), angle (° rad grad turn), data (bit B KB MB GB TB KiB…). Plurals and any case work (`miles`, `KG`); `kN` is force and `kn` knots. The number alone is copied |
| `:w search words` | Web search in your default browser |
| `:t a thought` | Adds `[14:05] a thought` to the scratchpad; the drawer stays open for the next one |
| `call ahmed` · `اتصل احمد` · `call 0100 123 4567` | Matching contacts (ranked like apps, Arabic-aware) with their numbers; tap or Enter calls. Contacts and phone permissions are asked for on first use. If you refuse the phone permission, the dialer opens with the number filled in |
| `:` | Lists the commands |

## Scratchpad maths

The scratchpad works out maths lines as you type, like Apple Notes. The result appears in green
after the line. It's display-only and never saved into your text.

| You write | You see |
|---|---|
| `245*18` | `245*18 = 4410` |
| `12+30=` | `12+30= 42` |
| `Paper: 12*450` | `= 5400` (the label before `:` is ignored) |
| `rate = 450`, then `rolls = 12`, then `rate*rolls` | `= 5400` |
| `ans*2` | twice the previous result |
| `15% of 2000` | `= 300` |
| `0.5 in to mm` | `= 12.7 mm` |
| `sum` / `total` / `المجموع` | everything since the last blank line or total |
| `avg` / `average` / `المتوسط` | the average of the same |

- **When results appear:** lines with `+ * × ÷ ^ x`, `% of` or a single `/` work out on their
  own. Dates (`2026-10-26`, `26/10/2026`), times (`10:30`) and phone numbers stay plain text
  unless you end the line with `=`.
- **What totals count:** results plus bare numbers (`500`, `Rent: 5000`), never ignored lines.
- **Turning it off:** `[SYS] → HOME → SCRATCHPAD MATHS`.

## Long-press an app

From the dock, the drawer or the Frequent row:

- **App shortcuts**: the app's own quick actions (e.g. *New chat*, *Scan QR*), up to 4, as
  green `> …` rows at the top. Android only shows these to the default home app.
- **Pin → tab / Unpin**, or **Move** / **Unpin** on a dock tile (Move arms the slot with a firm
  buzz; tap the destination).
- **Hide from list / Show in list** (drawer and frequent row).
- **App info**, **Uninstall**.

## Tabs and dock

Tap `+` beside the tabs to add one (up to 8). Long-press a tab to rename it, add/remove a row
of 4 slots, move it left/right or delete it. Every layout change is backed up (see *Layout
safety*), so a deleted tab can be restored.

## Settings — `[SYS]`

Six groups, each opened or closed with one tap (Home starts open; Prayer instead until a
location is set):

| Group | Sections and options |
|---|---|
| **GENERAL** | Language (Auto / English / العربية) · haptics · hand (left or right; app list on the thumb's side or the reading side) · gestures |
| **HOME** | Default launcher / `[SET]` · Auto-launch · Frequent row · scratchpad maths · battery, space and network (when needed or always) · home layout presets and sections · hidden apps · widget |
| **LOOK** | Look (Telemetry, Paper, Night, Ink) · accent (6 colours) · **Icons: MONO / COLOR / HIDDEN** · clock · text size · motion |
| **WEATHER** | Updates · place (the same one prayer times use: follows you, or fixed) · privacy |
| **PRAYER & ATHAN** | Show in HUD · location (`[LOCATE]` one city-level fix, or enter coordinates) · method (Auto by time zone, Egyptian, Umm al-Qura, MWL, ISNA, Karachi, Dubai, Kuwait, Qatar, Singapore, Turkey, Algeria, Morocco, Jordan) · Asr · high-latitude rule · 12h/24h · ± minutes per prayer · Hijri ±2 days · per-prayer alert · recordings · silent-mode rule · exact timing · notifications · next alert |
| **SYSTEM** | Export / import JSON · restore one of the last 10 backups · icon cache `[REBUILD]` · controls · diagnostics (search time, last crash) |

## Athan

For each of the five prayers choose:

- **OFF**
- **NOTIFY**: a notification with the phone's notification sound
- **BEEP**: the built-in "pip pip peep"
- **ATHAN**: a full recording

**Recordings.** Two athans are built in (Opus, about 6 MB together; the originals were
supplied by the owner):

- **Fajr** has its own recording with «الصلاة خير من النوم», and Fajr never falls back to the
  regular one.
- **Dhuhr, Asr, Maghrib and Isha** use the regular one.

`[OWN FILE]` replaces either one with any MP3/M4A/OGG from the phone (max 40 MB, copied into the
app). `×` goes back to the built-in recording, and `▶` previews. If a recording can't be played,
the beep plays instead. The first-run setup offers OFF / NOTIFY / ATHAN for all five prayers at
once.

**How it plays.**

- It plays at the **alarm volume**. Stop it from the notification's STOP button or `[STOP]` on
  the prayer bar.
- It stops by itself for an incoming call, and after 10 minutes at most.
- **Silent / vibrate:** by default you get a notification only. Switch to *IGNORE* to play anyway.

**Setup once.** In `[SYS] → ATHAN`, tap `[ALLOW]` on **Exact timing** (otherwise Android may play
it several minutes late) and on **Notifications** (otherwise no STOP button or NOTIFY alerts).
*Next alert* shows what's armed. It re-arms itself after each prayer, after a reboot or app
update, and when the clock or time zone changes.

## Qibla

Tap the prayer bar: the details show the qibla's direction (degrees from north) and distance
to Makkah, worked out on the phone from the prayer location, with a small live compass: its
arrow points to the qibla as you turn, measured from true north (the phone's compass reading
corrected for your place's magnetic declination). The compass runs only while the details are
open. When it is unsure, a short line asks for a figure of eight; a phone with no compass says
so and keeps the degrees.

Search `qibla`, `قبلة` or `اتجاه القبلة` for the compass screen. Hold the phone flat: an arrow
points to the qibla, the line under it says how far to turn left or right, and the phone gives
one short buzz when you face it (within 5°). The compass sensor runs only while this screen is
open, and no permission is needed. If the compass is unsure, the screen asks you to move the
phone in a figure of eight, away from metal and magnets. Without a location set, the direction
is worked out for Cairo and the screen says so.

## Lock screen

Qasd uses Samsung's own lock screen. The separate lock layer of earlier builds was removed
in 0.1.33: it duplicated the home HUD, needed *Display over other apps* and a permanent service,
and couldn't replace the secure lock screen anyway.

## Look

- **Icons: MONO** (default) is grayscale with a hint of your accent, using the app's own
  monochrome icon where it has one. Dark parts are lifted to a dark grey so they stay visible on
  OLED black. Until an icon is drawn, its first letter holds the place. **COLOR** shows the apps' own artwork. **HIDDEN**
  shows labels only.
- Six accents: Amber, Phosphor, Cyan, Signal, Violet, Ice.
- Glow is used only on the active tab, the `>` prompt and `IMMINENT`. Everything else is flat.
- Text size scales everything (default ×1.15). Dock labels shrink (to about 70%) before
  they're cut off.
- Motion: one spec for every transition (`MotionSpec`: enter 170 ms, exit 120 ms, a short
  spring for things you let go of). The boot readout (cold start only, about 0.8 s, tap to
  skip) lists apps found, icons cached, layout, battery, network and the next prayer. Motion can
  be turned off; dragging the dock still follows your finger.
- Arabic text uses IBM Plex Sans Arabic (bundled, matched to each weight).
- Menus (long-press, tab, widget) are Qasd panels: card black, square corners, a thin accent
  line, no shadow.
- Haptics: light tick on the A–Z rail, a click when switching tabs, a firm buzz when arming a
  move, a confirm on launch.

## Layout safety

The layout is saved immediately on every change. Backups are timestamped files, last 10 kept;
a burst of edits within 5 seconds becomes one backup. Export/import the whole layout as JSON.
Pins match by app component, so an exported layout works after a reset or on another phone.

**Moving to a new phone.** A phone-to-phone transfer (a cable, or the maker's transfer app such
as Smart Switch) brings Qasd's layout, hidden apps, scratchpad, prayer and weather settings
and athan recordings. It leaves the home widget behind (add it again), and permissions and the
default home app are asked for again on the new phone. Cloud backup takes nothing of Qasd's.

## Privacy and permissions

No analytics, no accounts. The only network use is the weather: every 30 minutes while home is
on screen (or when you tap `[UPD]`), Qasd asks Open-Meteo for the forecast at your location (the
one prayer times use) rounded to about 1 km. No key, no account, nothing else sent. Hide WEATHER in
`[SYS] → HOME LAYOUT` and nothing is fetched. Web search still hands off to your browser.
Permissions and why:

| Permission | Why |
|---|---|
| Compass sensor (no permission) | The qibla screen and the open prayer details, only while they are open |
| Location (approximate, optional) | AUTO: checked while home is on screen, for prayer times and the weather (one place for both); Cairo is used without it |
| Internet | The weather only (Open-Meteo) |
| Foreground service, boot | Play the athan, re-arm it after a reboot |
| Contacts, phone (asked on first use) | "call X" and a typed number finding whose it is; calling directly |
| Exact alarms, notifications, media playback, wake lock | Athan at the right minute, with a STOP button |
| Delete packages | Uninstall from the long-press menu |
| Expand status bar | Swipe-down for notifications |

Bug reports: `[SYS] → DIAGNOSTICS → [SEND REPORT]` shares a plain-text report (device,
settings, permission states, last crash, athan log, last 150 actions) through the share sheet,
only when you tap it. No typed text, contacts, app names or exact location in it.

Deliberately **not** used: notification access, accessibility service, SMS. Play Protect blocks
apps installed from the phone that declare those.

## For developers

### Build

No local Android SDK is needed. Every push to `main` runs `.github/workflows/build.yml` on
GitHub Actions:

1. Fetches JetBrains Mono, Space Grotesk and IBM Plex Sans Arabic (all SIL OFL) from a pinned
   google/fonts commit into `app/src/main/res/font/`, cutting static weights from the variable fonts.
2. Runs unit tests and lint, then builds `assemblePersonalRelease` with `versionCode` = run
   number + 100. Run the workflow by hand with **play** ticked to build the Play bundle too.
3. Publishes Release `build-N` with `qasd.apk` and the R8 mapping (and `qasd-play.aab`
   when it was built). Pushes to `fix/**` branches build and test without publishing.

Build errors are copied into a check-run annotation, so they're readable via the API.

Testing: unit tests run in this build; a separate "Device test" workflow (on demand, for each new
feature) runs the app on an
Android 15 emulator (scripted journeys with screenshots, cold starts, monkey stress, logcat
scan) and puts its report on the `device-report` pre-release; `[SYS] → DIAGNOSTICS →
[SEND REPORT]` shares a plain-text report from any phone; Firebase Robo on real Samsung phones
is ready once two secrets are added. See [docs/TESTING.md](docs/TESTING.md).

Flavors:

- `personal`: `dev.console.launcher`, signed with the owner's key from the Actions secrets (`ci/signing.sh`).
  This is the phone build.
- `play`: placeholder package `com.consolelauncher.app`, upload key, AAB. The studio is
  Retrofit Labs; the store title is in [docs/STORE-LISTING.md](docs/STORE-LISTING.md).

Stack: Kotlin 2.5, Compose BOM 2026.12, AGP 9.5 (built-in Kotlin), Gradle 9.9.4 with a checked
download, compileSdk 37.1, targetSdk 36, minSdk 29. No third-party runtime libraries beyond
AndroidX/Compose (profileinstaller writes the startup profile in `src/main/baseline-prof.txt`).

Never change the signing key, its passwords or `applicationId`. Updates would stop installing
over the old app and the layout would be lost.

### Project map

```
app/src/main/java/dev/console/launcher/
  ConsoleApp.kt            Process singletons (apps, icons, layout, telemetry, prayer); crash log; athan re-arm
  MainActivity.kt          Home activity: default-home request, widget binding, Home-press reset
  CrashLog.kt              Last uncaught crash → file, shareable from settings
  athan/Athan.kt           Alarm scheduling, recordings, notifications, beep synthesis
  athan/AthanService.kt    Media foreground service: plays athan/beep on the alarm stream, STOP
  athan/AthanReceiver.kt   Alarm firing + re-arm on boot / update / clock / time-zone change
  data/AppRepository.kt    LauncherApps across profiles, per-package diffs, launch, app shortcuts
  data/AppEntry.kt         App model and lookup index
  data/IconCache.kt        48dp renders (monochrome layer or colour), memory LRU + PNG disk cache
  data/LayoutStore.kt      Tabs, pins, scratchpad, settings, time-decayed launch scores, backups, JSON
  data/Search.kt           Normaliser (Arabic-aware) and ranking
  data/Commands.kt         = / :c calculator, implicit maths, % / VAT, :w, :t, call parsing
  data/Qibla.kt            Qibla bearing and distance, turn and facing
  data/Oem.kt              Phone maker checks (which makers need autostart allowed)
  data/Prayer.kt           Prayer maths (praytimes.org method), methods, Hijri, prayer + alert settings
  data/Telemetry.kt        Battery / network callbacks, free-space reads while visible
  data/Weather.kt          ATMOS: Open-Meteo request, parsing, sky words, warnings, cache
  data/WeatherExplain.kt   ATMOS: what each reading means, its scale, causes now, next hours, advice
  data/EnterTarget.kt      The one rule for what Enter runs in the search box
  ui/Atmos.kt              Weather panel, full sheet, glyphs, temperature trace
  data/Calls.kt            Contacts: "call X" name matching, typed-number matching, calling codes
  data/WidgetSlot.kt       AppWidgetHost
  i18n/I18n.kt, Strings.kt tr(), the prayer widget's language, counts; reads res/values*
  res/values/strings.xml   English interface text; res/values-ar/strings.xml the Arabic
  ui/HomeScreen.kt         Layout of the home zones and gestures
  ui/TelemetryHud.kt       Clock, readouts, gauges, tappable cells
  ui/PrayerStrip.kt        The prayer strip on home
  ui/SystemShortcuts.kt    Battery / internet / alarm intents with fallbacks
  ui/SearchDrawer.kt       Drawer, search, auto-launch
  ui/DrawerRows.kt         App, command and action rows, prefix pills, A–Z rail
  ui/TacticalDock.kt       Tabs and dock grid, move mode
  ui/FrequentRow.kt        Time-decayed 4-slot row
  ui/AppMenu.kt            Long-press menu with app shortcuts; ConsoleMenu panel for every menu
  ui/SettingsPanel.kt      [SYS]
  ui/SettingsRows.kt       Settings groups, sections and lines
  ui/QiblaPanel.kt         Qibla compass screen (rotation sensor while open)
  ui/QiblaCard.kt          Small live compass in the open prayer details
  ui/CompassHeading.kt     Compass heading from the phone's sensors (true north, upright or flat)
  ui/Components.kt         AppIcon + icon modes, bracket buttons, panels, launch animation helpers
  ui/Haptics.kt            Haptic vocabulary
  ui/Motion.kt             MotionSpec, entrance, light sweep, boot readout
  ui/Onboarding.kt, Scratchpad.kt, CommandLine.kt, WidgetPanel.kt, TabNameDialog.kt
  ui/theme/Theme.kt        Palette (accent as state), hairlines, glow, type scale, fonts
```

### Conventions

- Every UI line lives in `res/values/strings.xml` (English) and `res/values-ar/strings.xml`
  (Arabic, written in Arabic, not translated from the English) under one name, with the same
  `{0}` placeholders; the code shows it with `tr(R.string.name, …)`. Counts are `<plurals>`
  (Arabic has its own forms for one, two, 3–10 and 11–99). A label kept in data as its English
  (a menu or setting name, a stored phrase) is found by that English: list its name in
  `i18n/StringIds.kt`. `StringsTest` fails on a line missing in either file or left unused.
- Only the clock recomposes every second; telemetry is pushed; icons come from `IconCache`.
- Name setters `updateX` when a `var x` with a private setter exists (JVM signature clash).
