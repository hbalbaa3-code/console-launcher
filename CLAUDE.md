# Qasd launcher (formerly Darb, and Console before that) — working notes

Qasd (قصد) is the app's name since build-NEXT; it was Darb (درب) from build-200 and Console
before. Internal names (package
`dev.console.launcher`, `console_*` string ids, `console:*` settings ids, the `console-layout`
file format, CI secret names) keep "console" on purpose: renaming them would break updates or
old files. User-facing text says Qasd / قصد; the "Telemetry Console" look keeps its name, and the
`HomePreset.CONSOLE` preset shows as FULL / قياسي.

Personal Jetpack Compose home-screen launcher for the owner's Samsung Galaxy A56 (One UI,
Android 15+). "Industrial Telemetry Console" look: OLED black, hairline panels, amber
#FF9F1C accent, phosphor green #00E676 telemetry, monochrome app glyphs. See README.md for
the feature list, controls and project map.

## Looks

`ui/theme/Theme.kt` `Palette` is the whole look and follows `Palette.look` (the LOOK setting,
`LayoutState.look`): `telemetry` (above), or the two E-Ink pages `paper` (#F3F1EA, black ink)
and `night` (black, light ink). On the INK looks every colour is a grey: never add a hue
there, emphasis is ink strength and weight, `glow()` is a no-op, and anything colour-only
(ACCENT picker, COLOR icons) is hidden in settings and onboarding (`Palette.ink` /
`Look.of(layout.look).ink`). INK has its own icon setting (`inkIconMode`: grey/mono/hidden).
Any new UI must read colours from `Palette` so it works on all three looks.

## How changes ship

- No local Android SDK is needed. Every push to `main` runs `.github/workflows/build.yml`,
  which builds the release APK and publishes a GitHub Release (`build-N`) with `qasd.apk`.
  The owner installs from the Releases page on the phone.
- This repository is public (free Actions minutes). Its history began clean on 28 Nov 2026;
  builds up to 62 live in the private `console-launcher-private`. Never commit a key, a
  password or a token here.
- Releases are signed with the owner's keys, never in the repository: the Actions secrets
  `CONSOLE_KEYSTORE`/`CONSOLE_KEY_PASSWORD` (personal APK, `console.jks`) and
  `CONSOLE_UPLOAD_KEYSTORE`/`CONSOLE_UPLOAD_PASSWORD` (Play upload key), decoded by
  `ci/signing.sh`; a release fails without them. Updates install over the previous version
  and keep the user's layout. Never change the keys, `applicationId`, or their passwords.
- `versionCode` is the Actions run number plus 100 (above the private repo's builds), and never
  below the newest `build-N` release plus 1; don't hard-code it. Releases are `build-N` with
  that number. Branches named `fix/**` build and test without publishing.
- Every third-party action in `.github/workflows` is pinned to a commit SHA, and fonts come
  from a pinned google/fonts commit. Keep them pinned when updating.
- The signing secrets are only decoded inside the build step, never written to `GITHUB_ENV`.
- Prayer settings are mirrored to device-protected storage so the athan re-arms before the
  first unlock after a restart (`DirectBoot`, `PrayerStore.writeBootCopy`).

## Checking a build from a cloud session

Raw Actions logs are often not downloadable from the sandbox. Instead, the workflow's
"Report build errors" step puts compiler errors into a check-run annotation:

```
API=https://api.github.com/repos/hbalbaa3-code/console-launcher
curl -sS "$API/actions/runs?per_page=1"        # latest run id/status
curl -sS "$API/actions/runs/<RUN>/jobs"          # job id
curl -sS "$API/check-runs/<JOB>/annotations"     # errors
curl -sS "$API/releases/latest"                  # published APK
```

Push, wait for the run (~3 min), fix any `e:` errors, repeat until green. Only report a
change as done once a release with `qasd.apk` exists for it.

## Tests

JVM unit tests live in `app/src/test` (JUnit 4, test-only) and run in CI before anything is
published (`testPersonalDebugUnitTest`). A failing test fails the build: no release. The
"Test summary" step posts a notice annotation with counts. Covered: search ranking suite,
calculator/units, prayer times vs published timetables, athan next-alert choice, layout
file format. Add a test with any change to that logic.

## Device test (the emulator robot)

Every push runs a short smoke run first: `build.yml` calls `device-test-run.yml` with five
journeys (setup, home, search, looks, Arabic) and no random events, and a release waits for
it, so an app that crashes on open (build-115) can't be published. Don't add more journeys or
events to that push run. The full robot stays on demand: when a feature lands, add a journey
for it in `JourneyTest` and dispatch `device-test.yml` with `journeys` set to just that
journey (`events` 0). See docs/TESTING.md.

## Toolchain freeze (since build-176)

The owner wants Qasd steady. Don't upgrade any tool or library: Gradle (9.9.4, with its
checksum in `gradle/wrapper/gradle-wrapper.properties`), the Android Gradle Plugin (9.5.3),
Kotlin and the Compose compiler plugin (2.5.0), the Compose BOM (2026.12.00), compileSdk /
targetSdk (37), the androidx and test libraries in `app/build.gradle.kts`, or the GitHub
Actions (pinned to a commit). Only three reasons allow one: a bug fix Qasd needs, a
security fix, or something Google Play requires. Name the reason in the commit message and
in the changelog, and move one thing at a time. Keep every version written out in full:
no `+`, no ranges, no "latest", and actions stay pinned to a commit hash.

## Conventions

- Kotlin + Compose only; no Flutter, no extra third-party dependencies without asking.
- Avoid `fun setX(...)` next to a `var x` with a private setter in the same class (JVM
  signature clash) — name such methods `updateX`.
- Keep the home screen cheap: only the clock recomposes per second; telemetry is push-based;
  icons come from `IconCache`.
- Never add a NotificationListenerService, AccessibilityService or SMS permissions: Play
  Protect then blocks installing the APK from the phone (the owner's only install route).
