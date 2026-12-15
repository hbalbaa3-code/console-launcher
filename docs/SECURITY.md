# Security, privacy and permissions (Phase 9)

Reviewed against commit `0edbf2a`, 26 Oct 2026, and brought up to date with the second audit
(14 Dec 2026). This review is from source and CI only. Nothing in it has been checked on a
phone unless it says so.

## 9.1 Permissions

| Permission | Feature | When it's asked for | If denied or revoked |
|---|---|---|---|
| `ACCESS_NETWORK_STATE` (normal) | NET readout | Never asked; granted at install | — |
| `REQUEST_DELETE_PACKAGES` (normal) | Long-press → Uninstall | Never asked; the system shows its own uninstall confirmation | — |
| `ACCESS_COARSE_LOCATION` (runtime) | AUTO location (since 0.1.39): a coarse fix from Android's fused or network provider (GPS only when neither is on), at most every 5 min and only while home is on screen, and only while prayer or the weather uses it | `[ALLOW]` / `[AUTO]` in `[SYS] → PRAYER`, or `USE MINE` in setup | AUTO does nothing; times use the last place, Cairo, or typed coordinates. No background location |
| `EXPAND_STATUS_BAR` (normal) | Swipe down on home → notification shade | Never asked | — |
| `FOREGROUND_SERVICE` | Required by the athan's media service below | — | — |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Athan/beep playback with a STOP notification | Only while sounding | A refused start falls back to a notification (`Athan.alert`) |
| `RECEIVE_BOOT_COMPLETED` (normal) | Re-arm the next athan after a reboot | — | — |
| `SCHEDULE_EXACT_ALARM` (special) | Athan on the minute | Only from `[ALLOW]` in `[SYS] → ATHAN` or onboarding | Inexact alarm instead; the prayer bar shows "ALERTS MAY BE LATE"; `SecurityException` is caught |
| `POST_NOTIFICATIONS` (runtime, 13+) | STOP button, NOTIFY alerts | `[ALLOW]` in settings, or when choosing NOTIFY/ATHAN in onboarding | Sound still plays; notices are skipped (`Athan.canNotify`) |
| `READ_CONTACTS` (runtime) | "call ahmed": find the contact's numbers; a typed number: whose it is | Only from an ALLOW row in the drawer (or Enter on "call <name>") | Numbers still call or dial; names and matches show an ALLOW row |
| `CALL_PHONE` (runtime) | Place the call directly | On the first call | Every call opens the dialer with the number filled in instead |
| `WAKE_LOCK` (normal) | `MediaPlayer.setWakeMode` so the athan finishes with the screen off | — | — |

Nothing in this list is unused.

**Removed in 0.1.33** with the lock layer: `SYSTEM_ALERT_WINDOW` and
`FOREGROUND_SERVICE_SPECIAL_USE`, the `specialUse` service and the lock layer's boot receiver.
On first start after the update, its old `lock` preferences file is deleted.

**`INTERNET`: for the weather only (since 0.1.36).** Until then Console had no network access at
all. The owner approved adding it for ATMOS, with these limits:

- One HTTPS request to `api.open-meteo.com` (forecast) and one to `air-quality-api.open-meteo.com`
  (dust), every 30 minutes while home is on screen, or when `[UPDATE]` is tapped.
- The only data sent is the location prayer times use (one place for prayer times and the weather since Dec 2026, AUTO by default), rounded to two decimals (about 1 km). No account,
  no API key, no identifiers; the User-Agent is just "ConsoleLauncher".
- Hiding WEATHER in Home Layout stops all requests.
- Cleartext HTTP is not allowed (target SDK default).
- Nothing else uses the network: web search still hands the query to the browser, and fonts
  are bundled at build time.

Also deliberately absent: a notification listener, an accessibility service, SMS,
`QUERY_ALL_PACKAGES` (a `<queries>` element covers launcher activities instead) and
`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (removed in an earlier build).

**Revocation:** every path above checks the permission before use or catches the failure. **Not yet
tested on a phone:** revoke each permission while Console runs. See the release checklist.

## 9.2 Data

| Data | Where | Leaves the phone? |
|---|---|---|
| Prayer location (latitude, longitude, from a coarse fix or typed in) and its place name | `SharedPreferences "prayer"` | The point, rounded to ~1 km, goes to Open-Meteo for the weather; prayer times are worked out on the phone. The place name comes from Android's own geocoder (a system service; on Samsung/Google phones it asks Google), given the point rounded to ~1 km, only when the location moves 3 km+ |
| Weather location | None of its own since Dec 2026: the weather uses the prayer place (`SharedPreferences "prayer"`). The old `"weather_place"` file is deleted on start | — |
| Last weather reading (raw forecast JSON) | `filesDir/weather.json` | No |
| Installed-app list, icons | Memory, `cacheDir/icons` PNGs | No |
| Launch counts, time-decayed scores (FREQUENT, ranking) | Layout JSON | No |
| Tabs, pins, scratchpad text, settings | Layout JSON + `filesDir/backups` (last 10) | Only if the user exports a layout file |
| Battery, network, free-space readings | Memory only; never stored | No |
| Imported athan recordings | `filesDir/athan` | No |
| Contacts (names, numbers) for "call X" and number search | Read on demand into memory while the drawer is open; never stored or logged | No |
| SIM / network country (for +20 ↔ 0 number matching) | Read on demand, memory only | No |
| Last crash (stack trace, device model, Android version) | `filesDir/last_crash.txt` | Only if the user taps SHARE |
| Action trail: last 150 actions ("search opened", "look → ink"), no typed text, contacts, calls, app names | `filesDir/trail.txt` | Only inside SEND REPORT or a shared crash log, when the user taps it |
| Calculator result | Clipboard, on tap | Into the system clipboard only |

- `android:allowBackup="false"` stops Google cloud backup.
- **Finding:** on Android 12+ that alone does *not* stop device-to-device transfer. Lint flagged
  this as `DataExtractionRules`.
- **Fixed:** `res/xml/data_extraction_rules.xml` excludes everything from cloud backup,
  including the device-protected copies the athan reads before the first unlock.
- **Changed (buyer's review, Dec 2026):** a phone-to-phone transfer, which the owner starts with
  a cable or the maker's transfer app, now carries the layout, prayer and weather settings and
  the athan recordings, so a new phone starts where the old one left off. It leaves out the
  widget binding, the weather cache, the diagnostic trail, the crash note and the athan log.
  Nothing goes to a cloud.
- No analytics, tracking or crash upload.
- Logcat lines (11 `Log.*` calls) contain counts and exception types. They contain no locations,
  labels or text the user typed.

## 9.3 Secrets and signing

This repository is public. Its history began clean on 28 Nov 2026; the earlier history, which
carried both keys, stays in the private `console-launcher-private`.

- **Neither key is in the repository.** The personal key (`console.jks`) and the Play upload key
  (`upload.jks`) are Actions secrets (`CONSOLE_KEYSTORE`, `CONSOLE_KEY_PASSWORD`,
  `CONSOLE_UPLOAD_KEYSTORE`, `CONSOLE_UPLOAD_PASSWORD`), decoded by `ci/signing.sh` for each
  build. The owner keeps the files. `*.jks` is in `.gitignore`.
- **Release assets** (`console.apk`, `console-play.aab`) contain only the public certificates.
- **Never commit** a key, a password, a service-account file or a token here.

## 9.4 Android security boundaries

**Exported components:** only `MainActivity` (it has to be: the HOME and LAUNCHER entry point).
`AthanService` and `AthanReceiver` are `exported="false"`.

**Intent handling and malformed input:**
- `MainActivity.onNewIntent` only checks for ACTION_MAIN + CATEGORY_HOME and reads no extras.
- `AthanReceiver` and `AthanService` read an ordinal and a mode from immutable PendingIntents.
  Out-of-range values are rejected with `getOrNull` and a default mode.
- An imported layout must say `format = console-layout`. Rows and text size are clamped, and
  unknown section keys and duplicate tab ids are dropped. The layout file tests cover this.
- An imported audio file is capped at 40 MB. Anything that won't play falls back to the beep.

**PendingIntents:** all of them use `FLAG_IMMUTABLE`.

**Lock screen:** Console no longer draws anything over the keyguard (lock layer removed in 0.1.33).

**Accessibility services:** none. `SystemActions` only *opens* the accessibility settings screen.
