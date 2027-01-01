# Sharing test builds (Firebase App Distribution)

KuberLekh has **no Firebase code and no INTERNET permission**. Firebase is only used from the Mac to
send the APK to testers by email. No `google-services.json`, no SDK, nothing about testers in the app.

## One-time setup

### 1. Release key (outside the repo)
```bash
mkdir -p ~/.android-keys
keytool -genkeypair -v -keystore ~/.android-keys/kuberlekh-release.jks \
  -alias kuberlekh -keyalg RSA -keysize 4096 -validity 10000
```
Type the passwords yourself. **Back up the .jks file and both passwords** (password manager): every
future update, and the Play Store later, must be signed with this same key.
If `keytool` isn't found: `"/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"`.

### 2. `keystore.properties` in the repo root (git-ignored)
```properties
storeFile=/Users/<you>/.android-keys/kuberlekh-release.jks
storePassword=...
keyAlias=kuberlekh
keyPassword=...
```

### 3. Firebase project
1. https://console.firebase.google.com → **Add project** → "KuberLekh" → Google Analytics **off**.
2. **Add app → Android**, package `com.chamansahu.kuberlekh`, nickname "KuberLekh Android".
   Skip downloading `google-services.json` and skip "Add Firebase SDK": not needed.
3. Project settings → Your apps → copy the **App ID** (`1:…:android:…`) into `tools/firebase-app-id`
   (one line; git-ignored).
4. **Release & Monitor → App Distribution → Get started.** Testers & Groups → new group **friends**
   (alias `friends`) → add your friends' emails.

### 4. Firebase CLI
```bash
npm install -g firebase-tools
firebase login            # or, if an office account is already logged in:
firebase login:add        # sign in with the personal Google account
```
With two accounts, put the personal one in `tools/firebase-account` (one line, git-ignored):
the script then always uploads with it.

## Send a build
```bash
tools/distribute.sh "What to test: statement import, app tour"
```
Runs the core tests, builds a signed, shrunk release APK and emails it to the `friends` group.
Another group: `GROUP=family tools/distribute.sh "…"`. Before a new build, raise `versionCode` in
`androidApp/build.gradle.kts` so phones see it as an update.

## What testers do
1. Open the Firebase invite email on the Android phone → **Accept**.
2. Download the build; allow "Install unknown apps" for the browser/App Tester when Android asks.
3. Open KuberLekh → setup → allow SMS (optional) → import.

Tell them: all data stays on their phone; nothing is sent to you. Feedback by WhatsApp / email.
From 2027 Google adds developer verification for sideloaded apps (rolling out globally from
January, full enforcement ~March 2027): verify the developer identity in Play Console / Android
Developer Console before then, or testers face a 24-hour "advanced" install.

## QA build for testers (1 Jan 2027)

`tools/distribute.sh "notes"` now sends the **QA** build by default: the release app plus tester tools
(Settings shows "Thanks for testing" with notification access, Collect samples, Share samples, Send report).
It has the same application id and signing key as release, so it installs over a tester's release app and
keeps their data; it shows as "KuberLekh QA" with "-qa" in the version. Bump `versionCode` for each build.

- Send the plain release build instead: `VARIANT=release tools/distribute.sh "notes"`.
- **Never upload the QA build to Play.** Play gets `./gradlew :androidApp:bundleRelease` only.
- Later idea (not built): a hidden "Tester tools" switch in the release build instead of a QA build.
