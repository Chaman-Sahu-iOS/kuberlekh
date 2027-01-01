#!/usr/bin/env bash
# Builds a signed release APK and sends it to testers with Firebase App Distribution.
# The app has no Firebase code and no INTERNET permission: uploading happens from this Mac only.
#
# One-time setup (see docs/DISTRIBUTION.md): keystore.properties, the Firebase CLI logged in,
# and tools/firebase-app-id (one line, the Android app ID from Firebase). All three are git-ignored.
# Optional: tools/firebase-account (one line, the personal Google account to upload with), so an office
# Firebase login on the same Mac is never used by mistake.
#
# Usage: tools/distribute.sh "What to test in this build"
#        VARIANT=release tools/distribute.sh "..."   (default is the QA build: release + tester tools)
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f keystore.properties ] || { echo "Missing keystore.properties (see docs/DISTRIBUTION.md)"; exit 1; }
[ -f tools/firebase-app-id ] || { echo "Missing tools/firebase-app-id (see docs/DISTRIBUTION.md)"; exit 1; }
command -v firebase >/dev/null || { echo "Install the Firebase CLI: npm install -g firebase-tools"; exit 1; }

APP_ID=$(tr -d '[:space:]' < tools/firebase-app-id)
NOTES="${1:-$(git log -1 --pretty=%s)}"
GROUP="${GROUP:-friends}"
# qa = the release app plus tester tools (notification samples + Share samples), same id and key, so it
# installs over a tester's release app and keeps their data. Never upload the QA build to Play.
VARIANT="${VARIANT:-qa}"
case "$VARIANT" in qa|release) ;; *) echo "VARIANT must be qa or release"; exit 1 ;; esac
TASK="assemble$(tr '[:lower:]' '[:upper:]' <<< "${VARIANT:0:1}")${VARIANT:1}"

./gradlew :shared:jvmTest ":androidApp:$TASK"
APK="androidApp/build/outputs/apk/$VARIANT/androidApp-$VARIANT.apk"
[ -f "$APK" ] || { echo "No signed APK at $APK (is keystore.properties correct?)"; exit 1; }

ACCOUNT_ARGS=()
if [ -f tools/firebase-account ]; then ACCOUNT_ARGS=(--account "$(tr -d '[:space:]' < tools/firebase-account)"); fi
firebase appdistribution:distribute "$APK" --app "$APP_ID" --groups "$GROUP" --release-notes "$NOTES" ${ACCOUNT_ARGS[@]+"${ACCOUNT_ARGS[@]}"}
echo "Sent the $VARIANT build to the '$GROUP' group."
