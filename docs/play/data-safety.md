# Play Console answers: Data safety, permissions and app content

Answers for **KuberLekh** as built on 31 Dec 2026. Re-check them whenever a permission or library changes.

## Before filling anything: confirm nothing can go online

Build the release bundle, then check the merged manifest has **no** `android.permission.INTERNET`:

```bash
./gradlew :androidApp:processReleaseMainManifest
grep -n "INTERNET" androidApp/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml || echo "no INTERNET: good"
```

(`AndroidManifest.xml` removes INTERNET even if a library asks for it.) Libraries in the app: SQLDelight,
SQLCipher, AndroidX (Compose, biometric, CameraX), ZXing. None of them sends data. Google's ML Kit / code
scanner is deliberately **not** used, because it sends usage data to Google.

## Data safety form

| Question | Answer | Why |
| --- | --- | --- |
| Does your app collect or share any of the required user data types? | **No** | Google counts data as "collected" only when it is sent off the device by the app. The app has no internet access; SMS, notifications, statements, names and entries are processed and stored only on the phone (encrypted). Files the user chooses to send (backup, CSV, split update, summary text) are user-initiated transfers to an app the user picks |
| Is all of the user data collected by your app encrypted in transit? | Not asked once you answer No | — |
| Do you provide a way for users to request that their data is deleted? | Not asked once you answer No (in-app **Delete all data** exists anyway) | — |

Resulting store label: **"No data collected · No data shared with third parties"**.

**Send report / Report a problem / Ask a question (in every build, 2 Jan 2027).** The app never transmits
these: it shows the report, then the user sends it from their own email app. That is why the answer above
stays **No**. If a reviewer asks, or Google's guidance changes, switch to declaring **App info and performance
→ Diagnostics** (and Other app performance data): collected, optional, not shared, purpose *App functionality*
and *Analytics*, not encrypted in transit (email), deletable on request by email. Nothing else changes.

If you ever add Firebase, Crashlytics, ads or any sync, this changes completely: update this file, the
privacy policy and the form first.

## Privacy policy URL

Host `docs/play/privacy-policy.html` at a public address and paste the URL in **App content → Privacy
policy** and in the store listing. The repo is private, so use one of:

- a small **public** GitHub repo (e.g. `kuberlekh-site`) with the file as `index.html` → Settings → Pages;
- Google Sites (paste the text);
- your own domain later (kuberlekh.com / .in).

The policy lists **chamansahu.dev@gmail.com** as the contact.

## Sensitive permissions

| Permission | Declaration in Play Console | Note |
| --- | --- | --- |
| `READ_SMS`, `RECEIVE_SMS` | **Yes: SMS and Call Log permissions declaration** (see `sms-declaration.md`) | Extended review, can take several weeks; needed even for testing tracks |
| `CAMERA` | No form | Only for the split pairing QR; asked when the user taps Scan |
| Notification access (listener service) | No form | User turns it on in Android settings; disclosed in the privacy policy |
| `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED` | No form | Daily reminder |
| `USE_BIOMETRIC` (from androidx.biometric) | No form | App lock |

## Other App content answers

| Section | Answer |
| --- | --- |
| App access | All functionality is available without special access (no login). Note for reviewers: "Bank SMS capture needs bank alert SMS on the device. Everything else works without them: tap + to add a spend." |
| Ads | No, the app has no ads |
| Content rating (IARC) | Utility / productivity; no violence, gambling, user-generated content shared publicly, or location sharing. Expect "Everyone"/3+ |
| Target audience | 18 and over |
| News app | No |
| Government app | No |
| Financial features | Declare it as a **personal finance / budgeting and expense tracking** app; it does not offer loans, payments, trading, banking or crypto |
| Health | No |
| Data safety | As above |
