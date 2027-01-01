# Changelog

What changed in each build, newest first. The manual for the current build is the
[README](README.md).

## build-NEXT (1 Jan 2027)

Darb is now **Qasd** (قصد). Only the name changes: the look, the icon, the settings and your
layout stay as they are, and this build installs over Darb like any other update.

- **The name under the icon** is Qasd in English and قصد in Arabic. Android's home-app picker
  shows the same.
- **Every place the app named itself** now says Qasd / قصد: the welcome screen, the boot
  readout, the HUD header, settings (`QASD SETTINGS`, `QASD · LOOK`…, and in Arabic
  «إعدادات قصد»، «قصد · المظهر»…), the home-app banners and flashes, the version line, the bug
  report and crash note, the autostart hint and the import error. In Arabic sentences the name
  is written «قصد», so it reads as a name and not the plain word. Typing `qasd` or `قصد` in the
  drawer opens settings; `darb` and `console` still work.
- **Layout exports** are now saved as `qasd-layout-DATE.json`. Files exported from Darb or
  Console still import.
- **Releases** now carry `qasd.apk` (was `darb.apk`) and are titled "Qasd 0.1.N".
- **Store title** for later: "Qasd Launcher" / «قَصْد — شاشتك الرئيسية», in
  [docs/STORE-LISTING.md](docs/STORE-LISTING.md).
- **Not changed:** the icon (a new one waits on a mock-up), the package id, signing key and code
  names.

## build-208 (22 Dec 2026)

- **No empty band on home.** Home used to grow its clock and dock only once the weather card
  showed everything it had. On the A56 the card's 12-hour row never fits the room that's left,
  so that room stayed as a blank band between the prayer card and the weather. Now:
  - room the weather can't use goes to the bigger clock and the taller dock, as before when
    the weather was complete;
  - room still left inside the weather card shows its other heads-ups, one line at a time
    under the first one (the `+N` count moves to the last line shown), after the 12-hour row
    when that fits;
  - whatever is left after that makes the app tiles a little taller (never taller than about
    0.85 wide to 1 high), and only what they can't take is spread between the panels.
  The weather still comes first: a grown size is given back when that lets the card show its
  next line or its 12-hour row.
- **Home is laid out in one pass** (`HomeStack`): the panels, then the weather with what's
  left, then the dock with what the weather leaves. Nothing waits a frame for anything else,
  so the fill can't make home redraw on its own.
- Tests: the fit loop with a weather row that never fits, the dock's share, and a new robot
  walk (`j19_home_fill`) that measures the widest gap between home panels in English and
  Arabic at three text sizes, with and without the scratchpad; `j18_devices` checks it on
  every screen too. Passed on the Pixel 6 size, 1080×2340 at 420 and 450 dpi (A56), the A56
  at font 1.3, and 720×1280.

## build-200 (18 Dec 2026)

Console is now **Darb** (درب). Only the name changes: the look, the settings and your layout
stay as they are, and this build installs over Console like any other update.

- **The name under the icon** is Darb in English and درب in Arabic. Android's home-app picker
  shows the same.
- **Every place the app named itself** now says Darb / درب: the welcome screen, the boot
  readout, the HUD header, settings (`DARB SETTINGS`, `DARB · LOOK`…, and in Arabic
  «إعدادات درب»، «درب · المظهر»…), the home-app banners and flashes, the version line, the
  bug report and crash note, the autostart hint on Xiaomi/OPPO/vivo/Huawei/Honor, and the
  import error. Typing `darb` or `درب` in the drawer opens settings; `console` still works.
- **Layout exports** are now saved as `darb-layout-DATE.json`. Files exported from Console
  still import.
- **The fuller home preset is now FULL** in English (MINIMAL / FULL). Next to "YOUR HOME APP"
  the old CONSOLE read like the app's old name. Arabic already called it «قياسي». Your layout
  doesn't change.
- **Kept on purpose:** the "Industrial Telemetry Console" look keeps its name (it names a look,
  not the app). The package id, signing key and code names are unchanged, so updates and old
  layout files keep working.
- **Releases** now carry `darb.apk` (was `console.apk`) and are titled "Darb 0.1.N".
- **Store title** for later: "Darb Launcher" / «درب — شاشتك الرئيسية», in
  [docs/STORE-LISTING.md](docs/STORE-LISTING.md).

## build-197 (18 Dec 2026)

Console was shaped on one phone, the Galaxy A56. This round makes it fit other phones too,
with the A56 looking and behaving as before, and puts a live compass in the prayer details.

- **A live qibla compass in the prayer details.** Tap the prayer bar: next to the qibla line a
  small dial shows north (`N` / `ش`) and an arrow that points to the qibla as you turn, with
  how far to turn left or right. It reads true north (the compass corrected for your place's
  magnetic declination), runs only while the details are open, asks for a figure of eight
  when it is unsure, and stays steady when the phone is held upright. A phone with no compass
  says so and keeps the degrees. The full qibla screen marks north too.
- **Small and very tall screens, big text.** Tested on 7 set-ups (360 dp phones, a tall
  cutout phone, a hole-punch phone, three-button navigation, Android 10, a tablet) in English
  and Arabic, with Android's and Console's own text sizes turned up. Labels that were cut now
  get a little smaller or take a second line: the last third of the night (cut at text size
  1.3 even on the A56), the Cairo-times warning, prayer names and times, the one-line prayer
  header, the scratchpad hint, app names on dock tiles and the choice buttons in settings.
  Prayer times always keep a gap between them. When the open prayer details are taller than
  the room home has, they scroll into view.
- **Home on tall screens no longer redraws non-stop.** Home could flip between its two grown
  sizes about a hundred times a second when the weather card and the tall dock both wanted
  the room. It now settles on one.
- **Tablets and unfolded phones** get Console as a centred column up to 600 dp wide; phones
  keep their full width.
- **Other makers.** On Xiaomi, OPPO, vivo, Huawei and Honor, settings show an `AUTOSTART`
  line with `[OPEN]`, so the athan still comes after a restart. The clock shortcut knows more
  makers' clock apps.
- **Android 10:** AUTO location asks for one fix instead of waiting for a last known place.
- **Device tests** can now run on another screen size, density, font scale, Android version,
  cutout and navigation mode (`device-test.yml` inputs), and the robot checks every screen
  for cut text.

## build-184 (18 Dec 2026)

A polish round: calmer type, clearer buttons, a softer night.

- **Command tips have their own line.** In the command bar a tip now sits under `COMMAND`
  (two lines at most) instead of running into the label.
- **Sentences read as sentences.** Help paragraphs in settings, setup's explanations, the
  weather readings' "what it is" text and the qibla note are set in the sans face. Mono stays
  for labels, values and buttons.
- **Brackets are actions, boxes are choices.** Settings that pick a state are now segmented
  boxes: the athan choice in setup (`OFF | NOTIFY | ATHAN`), each home section
  (`SHOWN | HIDDEN`) and silent mode (`RESPECT | IGNORE`). `[BRACKETS]` only do something.
- **Empty dock slots stay out of sight** until you move an app, or tap an empty spot (they
  show for 8 seconds). An empty tab still shows its `+` slots.
- **Prayer NOW.** When a prayer's time comes, the prayer card says `MAGHRIB · NOW` in amber,
  with the countdown to the next prayer underneath. It holds 20 minutes, 10 for Maghrib
  (its time is short). The windows are kept together in `PrayerCalc.NOW_MINUTES`.
- **Night dimming.** From Isha to Fajr on the TELEMETRY look, the white text and the green
  readouts give off about half their light, grey labels a little less, no glow. Amber stays
  as it is, the page stays OLED black. Every line still reads at 4.5:1 or better.
  `[SYS] → LOOK → NIGHT DIMMING`, on by default.
- **One advice line on the home weather card**, the most important one, with `+2` for the
  others; all of them are in the weather sheet. Two red lines both stay. When an amber or red
  line doesn't fit under the full reading (large text), the card shows the one-line reading
  with the heads-up rather than drop it.
- **Grey icons on paper are darker** (their lightest part is #7A, 3.8:1 on the page), and at
  night their darkest part is lifted (#6B, 4:1 on black).
- Back, the home button or opening search now also clears `MOVING 01 · TAP A SLOT` from the
  bar when a dock move is cancelled (it used to stay up to a minute).
- The command card's first line keeps clear of the `↵` key at large text sizes.
- The build tools and libraries are frozen: no upgrades without a bug fix, a security fix or a
  Play requirement behind them (see CLAUDE.md).
- Tests: the NOW windows, the home weather lines, night and icon contrast; a new robot walk
  (`j17_polish`) through all of it in English and Arabic at three text sizes.

## build-176 (15 Dec 2026)

Nothing on screen changes in this build; it moves where Console's words are kept.

- **The words live in Android's language files.** English is in `res/values/strings.xml` and
  Arabic in `res/values-ar/strings.xml`, each written in its own language, under one name per
  line. The Arabic dictionary in the code (`Arabic.kt`, keyed by the English) is gone, and so are
  the Arabic counting words written into the code: counts ("دقيقتين", "٥ دقائق", "3 DAYS") are
  Android plurals with Arabic's own forms for one, two, 3–10 and 11–99.
- Console still picks its own language (and the prayer widget's), whatever the phone's language
  is: both files are read directly in the language asked for.
- The language names (العربية, ENGLISH), the hijri "هـ", the athan notification's AM/PM and the
  sky words moved out of the code into the same files.
- Nine lines no screen showed were removed (only parts of longer lines matched them).
- Tests: a new test checks that every line is in both files with the same `{0}` fill-ins, that
  the code asks for no line that isn't there, and that no line is left unused; JVM tests read
  the same files the app is built from.

## build-172 (15 Dec 2026)

From a review of Console as if it had just been bought.

- **Home is quieter.** Battery, free space and the network show on home only when they need
  you: battery at 15% or less and not charging, space running low, no connection or no
  internet. `[SYS] → HOME → BATTERY, SPACE, NETWORK`: `[WHEN NEEDED]` (new default) or
  `[ALWAYS]`. The next alarm still shows when one is set.
- **Hide apps from the list.** Long-press an app in the drawer → `HIDE FROM LIST`. A hidden app
  leaves the list, the recents and the frequent row, and still opens when you type its full
  name. Bring it back from the menu or `[SYS] → HOME → HIDDEN APPS`.
- **Hand.** `[SYS] → GENERAL → HAND`: left or right. The A–Z strip moves to that side, and app
  names in the list sit next to the thumb (`APP LIST: [THUMB]`) or start where the language
  reads from (`[READING]`).
- **Qibla.** The prayer details (tap the prayer bar) show the qibla's direction and distance.
  Search `qibla` or `قبلة` for a compass screen: an arrow to the qibla, the degrees to turn, a
  buzz when you face it. No permission; it uses the prayer location and the compass sensor, only
  while the screen is open.
- **Moving to a new phone.** A phone-to-phone transfer (cable or the maker's transfer app) now
  brings Console's layout, hidden apps, scratchpad, prayer and weather settings and athan
  recordings. Cloud backup still takes nothing.
- **One place for prayer times and the weather.** The weather no longer has a place of its own:
  `LOCATION` (AUTO, KEEP THIS PLACE, ENTER) sets both, and shows in both `[SYS] → PRAYER & ATHAN`
  and `[SYS] → WEATHER`. A weather place set on its own before is dropped.
- **Two home presets.** `MINIMAL` and `CONSOLE`. `POWER` was `CONSOLE` plus the frequent row,
  which keeps its own switch; a preset no longer changes it.
- **Weather hours in your time.** When your place is in another time zone (a fixed place while
  you travel), the weather's hours, sunrise and sunset show in the phone's time, like the clock.
- **Faster first start.** A startup profile is installed with the app.
- Toolchain: Gradle 9.9 (with a checked download), Android Gradle plugin 9.5, Kotlin 2.5,
  Compose BOM 2026.12, compiled against Android 17.1 (still targets Android 16). The Play bundle
  is built only when asked for. Arabic: 99 leftover lines removed; a test now catches leftover
  and doubled lines.
- Code: a status message redraws only the prompt line; alert modes and looks are named
  constants; the three biggest screens have their rows and the prayer strip in their own files;
  new tests keep hidden apps, hand and the quiet status line across a restart, and robot runs
  cover hide, hand, the quiet status line and the qibla screen. The Play store answers are
  written out in `docs/PLAY-DECLARATIONS.md` (not sent).

## build-156 (15 Dec 2026)

Final design review: 18 fixes. Home widgets grow to fill the space they have, with no word cut.

## build-142 (14 Dec 2026)

Second audit (6 high and 15 medium findings) fixed, and 17 interface improvements.

## build-120 (14 Dec 2026)

"Masjid" in English text; no empty band under the settings list.

## build-117 (14 Dec 2026)

Fixes a crash on open in build-115.

## build-115 (14 Dec 2026)

Design refresh in three stages.

## build-109 (13 Dec 2026)

24 fixes from a full audit; `timer` and `alarm` commands in the search box.

## Earlier builds (0.1.x)

- **Reliability round** (after three independent audits; see `docs/archive/PROGRESS.md`):
  - `[SYS] → ATHAN`: a BATTERY check (Optimized can delay the athan; `[FIX]` opens the page to set
    Unrestricted) and an ATHAN LOG of what actually happened: armed (exact or not), arrived (and how
    late), played, skipped and why, or failed.
  - Weather always belongs to the place in the header: a reading for another place is refetched,
    and changing the location (moving, typing coordinates, [LOCATE]) checks at once.
  - Location never takes a days-old or vague fix as where you are now.

**0.1.50**

- **Home reflows to fit**, like icons in a resized window. Add a dock row (or a widget, or a
  bigger text size) and panels step down in order instead of getting cut off: the HUD drops its
  status line and small bars, then goes compact (smaller clock, no prayer gauge), then the dock
  tiles get slimmer, and last the weather panel goes to two lines, then one. Remove the row and
  everything steps back up.
- The weather panel has FULL, COMPACT and one-line layouts.

**0.1.48**

- **INK turns over at night.** `[SYS] → LOOK → [INK]`: the PAPER page by day and the NIGHT
  page from Maghrib (sunset at your location) until sunrise, switching on its own. `[PAPER]`
  and `[NIGHT]` stay as fixed choices. A saved PAPER choice moves to INK once.

**0.1.45**

- **PRAYER WIDGET language.** `[SYS] → LOOK → PRAYER WIDGET`: `[AUTO]` / `[EN]` / `[ع]`,
  independent of the launcher's language. In Arabic the prayer bar has Arabic names, phrases
  (`الظهر بعد ٠٤:٤٨`, "min ago", the athan notification) and Arabic-Indic digits, and runs
  right to left (الفجر on the right). The Hijri date and weekday follow the launcher language.
- The prayer bar marks sound alerts with a small speaker, not a music note.

**0.1.44**

- **LOOK: Telemetry or E-Ink.** `[SYS] → LOOK → LOOK`: `[TELEMETRY]` is the console you know;
  `[PAPER]` and `[NIGHT]` turn the whole launcher into a clean E-Ink page (warm off-white with
  black ink, or black with light ink). On an INK look there is no colour anywhere: greys,
  pencil-rule hairlines, no glow, and alerts read by wording instead of red.
  - The ACCENT picker disappears on an INK look (there is nothing to pick) and comes back,
    with your accent remembered, when you return to TELEMETRY.
  - ICONS has its own choices per look: `MONO / COLOR / HIDDEN` on TELEMETRY,
    `GREY / GLYPH / HIDDEN` on INK (GREY is each app's own artwork in crisp greyscale). Each
    look remembers its own choice.
  - The widget is drawn in greyscale, the status-bar icons flip to dark on PAPER, and the
    light sweep is skipped (a page has no backlight). The first-run setup offers the look too.

**0.1.39**

- **Location follows you (AUTO).** While home is on screen, Console checks the phone's network
  location (no GPS) at most every 5 minutes.
  - **Prayer times and the weather each have their own location** (since 0.1.63): one never
    moves the other. Keep prayer times on home and let the weather follow you to work, or the
    reverse. `[SYS] → PRAYER & ATHAN → LOCATION` for prayer times and the athan,
    `[SYS] → HOME → WEATHER → LOCATION` for the weather (AUTO by default).
  - AUTO: move 3 km or more and that place switches to where you are
    (`LOCATION · ALEXANDRIA · PRAYER TIMES UPDATED`). `[KEEP THIS PLACE]` stops following
    (it says so: `WEATHER STAYS ON … · [AUTO] TO FOLLOW YOU AGAIN`), `[AUTO]` follows again,
    typed coordinates (`[ENTER]`) switch to FIXED.
  - `[UPDATE]` on the weather checks where you are first (a fresh fix; any move over ~1 km
    counts), for the weather only: `WEATHER LOCATION · <place>`, `UPDATED · <place>`,
    `NO LOCATION FIX · WEATHER FOR <place>`, or, on a fixed place, `WEATHER FOR <place> ·
    FIXED PLACE`. The full weather view says under its header whether it follows you and when
    that was last checked (`FOLLOWS YOU · CHECKED 12 MIN AGO`).
  - A wrong phone clock can't freeze a place (a fix "from the future" is ignored).

**0.1.38**

- **ATMOS weather.** A weather instrument in the launcher's own style:
  - temperature, sky (CLEAR, HAZE, DUST, RAIN…), high/low, humidity and wind with a direction arrow;
  - a 12-hour temperature trace with rain chance under it;
  - **a heads-up of what's coming**, in plain words, with what to do about it. Before 17:00 it
    covers the rest of today, and from 17:00 tonight and tomorrow (mornings show three lines).
    It reads the hours ahead, not just now: `RAIN 14:00–16:00 · 70% · UMBRELLA`,
    `RAIN NOW · CLEARS BY 13:00`, `DUST 12:00–14:00 · MASK, SHUT WINDOWS`,
    `AIR POOR 18:00–21:00 · GO EASY OUTDOORS`, `WINDY FROM 17:00 · GUSTS 40 KM/H`,
    `FOG 05:00–08:00 · DRIVE CAREFULLY`, `UV 4 AT 12 PM · SHADE AT MIDDAY`.
    **What to wear is there every day** (`FEELS 18–22° · LONG SLEEVES OR A LIGHT LAYER`, plus
    `DOWN TO 15° BY 19:00 · A LAYER FOR LATER` on a day that swings), by feels-like over the
    hours you're awake. Since 0.1.63 the heads-up and the panels' "what to do" use the same
    rules over the same hours, so they never disagree (a test checks 300 random days).
    Storms and severe heat, wind, dust or air are red; the rest amber or green;
  - tap it for the full readout: 24 hours, the week, sunrise and sunset, dust and PM10.
  - **In the full readout, tap any reading** (FEELS, HUMIDITY, WIND, UV, DUST, PM10) for what it
    means: where it sits on its scale (e.g. LIGHT on CALM…GALE), what the number is, why it is
    what it is right now (wind chill, dew point and the overnight humidity rise, wind off the
    Mediterranean or across the desert, low sun filtering UV, local pollution vs desert dust),
    the next hours (peaks and times, a wind turning, fog likely) and what to do. In Arabic too.
  - It updates every 30 minutes while home is on screen, or when you tap `[UPD]`. See *Privacy*.
- **Scratchpad** folds to one line showing your last line (and its result). Tap it and it opens
  over home with the keyboard up; Back or a tap outside folds it again.
- **Icons:** apps without a themed icon now show their logo as a glyph too, so the dock and
  drawer no longer mix bare glyphs with grey squares.
- **Athan** fades in over 4 seconds instead of starting at full volume.
- **Search:** the scratchpad and the search box share the same maths rules (`2500 + 14%`,
  `5x5`…). Enter follows one rule, and the `↵` cap always marks what it will run. An empty box
  runs nothing.
- Smaller things: drawer rows 48 dp, [SYS] remembers which groups you left open, VPN shows as a
  tag beside WIFI, no "MIN AGO" while an athan is playing, setup no longer jumps back to step 1.

**0.1.33**

- **Lock layer removed.** Samsung's own lock screen stays; two permissions fewer.
- **Search:** big calculator answer, `x`/VAT/percent, a typed number shows whose it is, grouped
  results with one `↵` key cap.
- **HUD:** `FREE SPACE` replaces `MEM FREE`; the prayer bar counts down and says `MIN AGO`.
- Console-styled menus, IBM Plex Sans Arabic, one motion spec, dock follows your finger,
  [SYS] in four groups, auto-fitting dock labels, lifted mono icons.

---

**0.1.22**

- `[=] [:w] [:t]` command pills
- Eastern Arabic digits and all alef forms in search
- Auto-launch on a single match
- Tappable PWR / NET / clock
- App shortcuts in the long-press menu
- Backups coalesced over 5 s
- Icon drawing moved off the file-I/O threads

**0.1.21**

- Athan: per-prayer OFF / NOTIFY / BEEP / ATHAN
- Separate Fajr recording
- Exact alarms
- STOP on the notification and the prayer bar

**0.1.20**

- Hairline instrument cells and segmented tick gauges
- IMMINENT prayer state
- Selective glow
- Icon modes
- Calculator / web / note commands
- Haptic hierarchy
- Frequent row
- Bundled fonts
- Event-driven telemetry (memory every 30 s only while visible)
- Per-app list updates
- Sturdier lock service
