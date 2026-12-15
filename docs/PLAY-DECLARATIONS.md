# Play Console declarations (prepared, not submitted)

Console is not on the Play Store. If the `play` flavor is ever uploaded, these are the answers
the Play Console will ask for, written from what the code does today. Uploading and answering
the forms is the owner's step; nothing here has been sent anywhere.

## In-app disclosures (already in the app)

| Data | Where the app says it, before Android asks | What it says |
|---|---|---|
| Approximate location | First-run setup, under PRAYER → LOCATION; `[SYS] → PRAYER` and `[SYS] → WEATHER` beside `[ALLOW]` | Checked while home is on screen, no GPS, for prayer times and the weather; stays on the phone except the weather request, rounded to about 1 km |
| Contacts | The `ALLOW` row in search (`call …` or a typed number) | Used to call people by name or put names to numbers; stays on the phone |
| Phone (calling) | Asked on the first call only | A refusal opens the dialer instead |

## Data safety form

- **Location (approximate):** collected, yes, only in the sense that the weather request sends
  coordinates rounded to two decimals (about 1 km) to Open-Meteo. Not shared for advertising,
  not linked to an identity, not stored by Console off the phone. Optional: the app works on
  Cairo times without it. Purpose: app functionality.
- **Contacts:** accessed on the phone only, never sent. Not collected.
- **App activity, app info, device IDs, crash logs:** none sent. The diagnostic report is shared
  by the owner from the share sheet, only when they tap it.
- **Data encrypted in transit:** yes (HTTPS to Open-Meteo).
- **Data deletion:** nothing is held off the phone; uninstalling removes everything.

## Sensitive permissions

- **SCHEDULE_EXACT_ALARM:** the athan must sound at the prayer minute; the user turns it on in
  `[SYS] → PRAYER`. (USE_EXACT_ALARM is not declared.)
- **FOREGROUND_SERVICE_MEDIA_PLAYBACK:** plays the athan or beep, with a STOP button, for at most
  10 minutes.
- **REQUEST_DELETE_PACKAGES:** Uninstall in the long-press menu; Android confirms each one.
- **CALL_PHONE:** "call X" places the call directly; asked on first use.
- **READ_CONTACTS:** "call X" and names for typed numbers.
- **Package visibility:** a launcher must list every launchable app. Declare Console as a
  launcher (home app) in the package visibility section if the console asks.
- Not used: notification access, accessibility service, SMS, call log, background location.
