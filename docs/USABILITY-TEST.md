# Usability test plan (Phase 11)

**Status:** plan only. No sessions have been run, so no results exist yet.

## Who and how

- **10–15 people:** about half heavy Android users (they've used custom launchers or developer
  options), half everyday users, and at least 4 who use Arabic as their phone language.
- **Setup:** each person uses their own phone if possible (Android 10+), with Console installed
  and set as the home app at the start. Otherwise a prepared A56 with about 60 common apps
  installed.
- **Format:** a 25-minute session, think-aloud. The observer only reads out the tasks and doesn't
  help unless the person is stuck for 60 s (counted as a failure).
- **Recording:** the observer writes everything down by hand. The phone collects no analytics.
  At the end, note the search timings from DIAGNOSTICS and any crash log.

## Tasks and success criteria

| # | Task (as read to the participant) | Success = | Record |
|---|---|---|---|
| 1 | "Without opening anything, tell me what this home screen is for." | Mentions searching or opening apps, or a command line | Words used |
| 2 | "Open WhatsApp." (or a common app on their phone) | Opened within 10 s | Time, route (dock / search / scrolling) |
| 3 | "Open Google Maps by typing as little as you can." | Opened, ≤ 3 characters typed | Characters, wrong launches |
| 4 | "Open Instagram, but type it with a mistake, like *instagarm*." | Finds it without retyping | Did the typo row appear? |
| 5 | "What is 245 times 18?" | Answer read from the drawer | Did they find it without `=`? |
| 6 | "Turn on Bluetooth settings from here." | Bluetooth settings opened from the drawer | Typed what? |
| 7 | "Pin an app to the dock, then move it to another slot." | Both done | Time, errors |
| 8 | "Make the home screen as simple as possible." | MINIMAL preset or sections hidden | Path through [SYS] |
| 9 | "Have the athan play only for Fajr and Maghrib." | Exactly those two set to ATHAN | Time; did they understand the modes? |
| 10 | "It's playing now; stop it." (start a preview) | Stopped within 5 s | Route (notification / prayer bar) |
| 11 | (Arabic participants) "Find القرآن." | Found by typing القران or قران | Matching issues |
| 12 | "Go back to your old home screen." | Default launcher changed, or knows where to change it | Time, confusion |

## What to note during sessions

Write down what happened, not what people say they like:

- searches that failed (no result, or the wrong top result);
- apps opened by accident (especially by auto-launch);
- the time to find an app;
- features nobody found;
- permission prompts that confused someone;
- missed or doubled alerts (in a one-day diary for volunteers);
- crashes, freezes or unexpected exits.

## Quality gates before a wider release

These are hypotheses until the sessions are done:

| Gate | Target |
|---|---|
| Task 2–3 success | ≥ 90 % |
| Accidental launches | 0 across all sessions |
| Median time to open an app via search | ≤ 5 s |
| Athan tasks 9–10 | ≥ 80 % without help |
| Can return to the previous launcher | 100 % (with the hint in Settings) |
| Crashes | 0 in sessions; 0 in a 1-week daily-use diary on the A56 |
| Battery | No Console entry in the top 5 of One UI battery usage over a normal day |
