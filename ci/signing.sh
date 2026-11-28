#!/usr/bin/env bash
# The owner's signing keys, from the repository's Actions secrets (never in this public repo):
#   CONSOLE_KEYSTORE / CONSOLE_KEY_PASSWORD          the personal APK's key (console.jks)
#   CONSOLE_UPLOAD_KEYSTORE / CONSOLE_UPLOAD_PASSWORD the Play upload key (upload.jks)
# Each .jks is stored base64. Writes the files to $RUNNER_TEMP and their paths and passwords
# to $GITHUB_ENV for app/build.gradle.kts. NEED=all fails without both keys (a release);
# NEED=console needs only the first (test builds).
set -euo pipefail
need=${NEED:-all}
if [ -n "${CONSOLE_KEYSTORE:-}" ] && [ -n "${CONSOLE_KEY_PASSWORD:-}" ]; then
  echo "$CONSOLE_KEYSTORE" | base64 -d > "$RUNNER_TEMP/console.jks"
  { echo "CONSOLE_KEYSTORE_FILE=$RUNNER_TEMP/console.jks"; echo "CONSOLE_KEY_PASSWORD=$CONSOLE_KEY_PASSWORD"; } >> "$GITHUB_ENV"
else
  echo "::error title=Signing::the secrets CONSOLE_KEYSTORE and CONSOLE_KEY_PASSWORD are not set"; exit 1
fi
if [ -n "${CONSOLE_UPLOAD_KEYSTORE:-}" ] && [ -n "${CONSOLE_UPLOAD_PASSWORD:-}" ]; then
  echo "$CONSOLE_UPLOAD_KEYSTORE" | base64 -d > "$RUNNER_TEMP/upload.jks"
  { echo "CONSOLE_UPLOAD_FILE=$RUNNER_TEMP/upload.jks"; echo "CONSOLE_UPLOAD_PASSWORD=$CONSOLE_UPLOAD_PASSWORD"; } >> "$GITHUB_ENV"
elif [ "$need" = "all" ]; then
  echo "::error title=Signing::the secrets CONSOLE_UPLOAD_KEYSTORE and CONSOLE_UPLOAD_PASSWORD are not set"; exit 1
fi
echo "::notice title=Signing::the keys from the repository's secrets"
