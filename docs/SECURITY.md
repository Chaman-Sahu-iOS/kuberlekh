# Security rules for KuberLekh

Security is a design rule, not a phase. Every step that touches money data has a named control,
and every phase ends with a security gate. If a change can't meet a rule here, stop and discuss it.

## Golden rules

1. **Raw message text never leaves the phone.** Only structured transactions sync, encrypted on the device first.
2. **Filter before storing.** OTPs, chats, promotions and unknown senders are dropped before anything is written (`AlertFilter`).
3. **No permission before its feature.** SMS / notification / internet permissions are added only in the commit that uses them.
4. **Mask before anything goes out.** Any text sent to the LLM fallback or a bug report goes through `Masker` first, and only with the user's opt-in.
5. **LLM output fills fields, never triggers actions.** Message text is data inside a fixed prompt; the reply must pass a strict schema.
6. **No secrets in the app or in Git.** API keys (including the Claude API key) live only on the backend proxy. `.gitignore` blocks keystores, `.env`, service files.
7. **No personal data in logs.** No message text, amounts, UPI IDs, names or account digits in logs or crash reports.
8. **Pinned dependencies.** Exact versions in `gradle/libs.versions.toml`; upgrades are reviewed, never `+`.
9. **Real messages stay out of Git.** `corpus/raw/` and `corpus/masked/` are both git-ignored; only synthetic samples are committed. Repo stays private.
10. **Anything not needed in Git goes in `.gitignore`:** build output, IDE files, generated Xcode project, logs, APKs, secrets.

## Controls by pipeline step

| Step | Threat | Control | Where |
| --- | --- | --- | --- |
| Capture | OTPs, chats, unrelated apps collected | SMS permission asked only from Settings with an explanation; inbox query asks the system for DLT business senders only (`address LIKE '__-%'`), so personal chats are never loaded; receiver also skips phone-number senders; OTP + promo drop before storage; message text kept only in memory while parsing; receiver protected by `BROADCAST_SMS`. Notifications: user grants access in Android settings; package checked against a fixed allowlist before any text is read; service bindable only by the system. Debug-only, off-by-default masked notification samples stay in app-private storage | `androidApp/.../capture/SmsCapture.kt`, `shared/.../parse/AlertFilter.kt` |
| Storage | Stolen phone, backups, copied DB file | Android: SQLCipher (AES-256) database; random 32-byte passphrase wrapped by a non-exportable Keystore key; backups disabled; no raw message text stored (parsed fields only). iOS: Keychain + Data Protection (to do) | `androidApp/.../data/EncryptedDatabase.kt`, `shared/.../storage/SqlTransactionStore.kt` |
| Parsing / LLM | Data leak, prompt injection via crafted SMS | Templates first; LLM only for unmatched, masked, opt-in; strict JSON schema | `Masker.kt`, Phase 1 proxy |
| Templates | Malicious remote template update | Loader validates shape; remote updates must be signature-checked before `TemplateLoader.parse` | `ParserTemplate.kt`, Phase 1 |
| Settings (your names) | Names reveal identity if the phone is read | AES-256-GCM with a non-exportable Android Keystore key; app-private prefs; backups off; never logged or uploaded | `androidApp/.../data/SecureSettings.kt` |
| App screens | Shoulder surfing, screenshots, someone else picking up the phone | App lock (Settings, off by default): fingerprint/face or phone PIN via Android's BiometricPrompt, asked at start and after 30 s in background; nothing is drawn while locked; the app never sees the biometric or PIN. `FLAG_SECURE` on Android release builds (the debuggable "KuberLekh Dev" build allows screenshots for testing); blur in iOS app switcher | `security/AppLock.kt`, `MainActivity.kt`, `ContentView.swift` |
| Email | Over-broad Gmail access | Read-only scope, sender-filtered queries, tokens in Keystore/Keychain, disconnect revokes | Phase 1 |
| Sync / backend | Server breach, cross-user reads | Client-side encryption, ciphertext-only server, Supabase row-level security | Phase 2 |
| Family / split | Over-sharing with friends | Separate keys per household and group; groups see only split items; signed, expiring invites | Phase 2 |
| Settle up | Phishing payment links | App only creates its own UPI links; never opens links from incoming messages | Phase 2 |
| Build | Malicious dependency, leaked secrets | Pinned versions, CI secret store only, signed releases, R8 on Android | ongoing |

## Backup & export

- **Backup file (`.klbackup`)**: AES-256-GCM, key from the user's password with PBKDF2-HMAC-SHA256 (600,000 iterations, 16-byte random salt, 12-byte random IV). Layout `"KLBK" | version | iterations | salt | IV | ciphertext+tag`; the header is authenticated (AAD). Format in `shared/.../backup/BackupFile.kt`; platform crypto behind `BackupCrypto`.
- Password: min 8 characters, typed twice, never stored or logged; a forgotten password means the backup can't be opened (said in the UI). Password char arrays are wiped after use.
- Opening: size cap 64 MB, iteration count must be 100k–5M (a crafted file can't stall the phone), file is decrypted and fully parsed **before** anything on the phone is replaced; restore asks first and says it can't be undone.
- Contents: parsed transactions, learned payee categories/names, own categories, owner names. Never raw SMS/notification text; held merchant messages are not included.
- Files are written/read only through Android's file picker (Storage Access Framework): no storage permission, no INTERNET permission. Android auto-backup stays disabled.
- **CSV export is not encrypted**; the app warns before saving. Cells starting with `= + - @` get a leading `'` (spreadsheet formula injection).

## Daily reminder

- Off by default; POST_NOTIFICATIONS is asked only when the user turns it on (Android 13+).
- Inexact daily alarm (no exact-alarm permission); receivers are not exported; boot/update re-arms it only if the user turned it on.
- Notification text is generic ("Any cash spends today?", "N waiting in To review", backup nudge) with a private lock-screen version: never amounts, names or categories.
- Last-backup time stored in plain app-private preferences (not sensitive).

## Bank email alerts (Dec 2026)

- Off by default; a separate switch in Settings, and it needs notification access, which the user grants in Android's own screen.
- Only Gmail and Outlook notifications are looked at, and only their sender name first. Unless the sender is a known bank (HDFC, ICICI, SBI, Axis, Kotak, Central Bank of India), nothing else in the notification is read.
- The mailbox is never opened; no account sign-in, no INTERNET permission. Text stays in memory while parsed; only parsed fields are stored.
- A display name can be faked by a phishing mail, so an email-only entry is a draft (to review), never confirmed by itself.

## Bank statement import (Dec 2026)

- The user picks the file (Android's file picker; no storage permission). CSV and .xlsx only; PDF and old .xls are refused with a message.
- The file is read in memory (10 MB cap) and not copied or kept. Header lines (name, address, account details) are skipped and never stored.
- Only parsed fields of each transaction row are stored, like SMS. Rows the app already had are matched, not duplicated; missing ones are added as drafts to review.

## Balance-gap check (Dec 2026)

- Uses only the balance figure already parsed from bank SMS (new column `balance_paise`, schema v8). It never adds a spend by itself: the user taps Add or Ignore.
- It stays silent for any account whose balance figures don't reconcile at least 95% of the time (on real data, several banks' "balance" is stale), so it can't invent spends.

## Security gates

- [ ] **Phase 0:** threat model reviewed; `tools/mask_corpus.py` checked on a real export; secrets policy agreed (this file).
- [ ] **Phase 1:** DB file unreadable without the key on a real phone; logs checked for personal data; every access mode tested including all permissions denied.
- [ ] **Phase 2:** a server DB dump shows only ciphertext; row-level security tests pass; invite links expire and can't be reused.
- [ ] **Before going public:** OWASP MASVS self-review; dependency audit; DPDP Act consent and deletion flows.


## Never lose the user's data (30 Dec 2026)
- No code path deletes the database because it can't be opened. Unreadable files are kept aside with their key and retried on later launches; only the user's own "Delete all data" (confirmed) removes entries.
- The Keystore key is created only when it doesn't exist; an existing key that can't be read is never replaced.
- Automatic daily backup (optional, recommended): AES-256-GCM `.klbackup` to a folder the user picks. Its password is stored on the phone encrypted by the Keystore key so backups can run unattended; it's still needed to restore elsewhere. A backup is never replaced by a much smaller one.
- Test builds use a separate application id (`.debug`), so testing never wipes the everyday app.

## Analytics and logs (30 Dec 2026)
- On the phone only (`events.log`, app-private). Events hold what happened, the feature, counts, bank sender codes and error class names. Never amounts, payee or person names, message text, notes, account numbers or passwords; a phone-number sender is logged as "phone number". The user can view, filter, export (as text they choose to share) and clear it.
- No analytics leaves the phone. Any future online analytics (e.g. Firebase) must be opt-in, off by default, and send only these same non-personal events.

## Split with friends (31 Dec 2026)
- Fully offline: no INTERNET permission, no server, no account. Friends don't need the app.
- Stored in the same encrypted database (schema v9: `split_person`, `split_due`, `split_dismissed`). Only the
  name the user types is kept: no phone number, no contacts permission, no UPI id.
- The ledger is add-only: a changed or undone row gets `removed_at` and is kept, so no hisaab is lost and two
  phones can merge later without conflicts. A person with any history can't be removed.
- "Send summary" builds plain text (payee names, dates, amounts) and hands it to the share sheet; the user
  picks the app. No account numbers, references or bank names are included.
- Settle-up suggestions compare amounts only and always ask; nothing is settled automatically.
- Split is never a reason to read SMS (Play policy): it only uses transactions already captured.
- In backups (optional new fields, older versions ignore them) and removed by "Delete all data".
- Analytics log only events (`split_saved people=2`, `settled by=payment`); never names or amounts.

## Split sync between two phones, no internet (31 Dec 2026)
- Still no INTERNET permission. Pairing: one phone shows a 20-character code (100 random bits, Crockford
  base32), the friend types it; both derive the same AES-256 key (PBKDF2-HMAC-SHA256, 200k rounds). The key
  is stored only in the encrypted database (and the password-locked backup). Show the code in person.
- Update file `.klsplit` = `"KLSP" | version | sender id | IV | AES-256-GCM`; the header is the AAD. Contents:
  your rows for that friend (id, amount, kind, payee name, date, removed). No account numbers, references,
  bank names, notes or other people's rows.
- The app hands the file to an app the user picks (FileProvider, `cache/split/` only, read-only grant per
  share; iPhone share sheet from a temporary file with complete file protection).
- Import is all-or-nothing on errors (wrong file, own file, unpaired sender, changed file: nothing changes).
  Rows merge by id, so a repeated or old file changes nothing; a friend's rows can only be removed by their
  own update, never edited here; a friend can't overwrite rows written on this phone (id clash is ignored).
- Same payment written on both phones (same kind, amount, within 3 days) is kept once (`twin_of`).
- A friend's split of a spend they paid adds your share to your expenses as a manual spend with the note
  "Split by <name>"; you can delete it.

## QR pairing and iPhone daily backup (31 Dec 2026)
- Pairing QR holds `KUBERLEKH-PAIR:<code>` only; any other QR (UPI, links) is refused. Drawn on the phone
  (ZXing on Android, Core Image on iPhone).
- Scanning: CameraX + ZXing on Android, AVFoundation on iPhone; frames are decoded in memory and never kept.
  CAMERA is asked for only when the user taps Scan. Google's code scanner / ML Kit is not used: it sends
  usage data to Google. The manifest removes `INTERNET` even if a library adds it (`tools:node="remove"`).
- iPhone automatic daily backup: same `.klbackup` format; password in the Keychain (this device only),
  folder as a security-scoped bookmark; two files take turns; never replaces a backup with far fewer
  entries; never runs while the data couldn't be opened.
- Android also accepts a split update via "Open with" / "Share → KuberLekh" (`application/octet-stream`
  VIEW/SEND on MainActivity). It is read only after unlock and setup, up to 5 MB, through the same import:
  anything that isn't a paired friend's encrypted update is refused and nothing changes.

## Reports, tester samples, open-in (1 Jan 2027)
- The on-device log is kept 90 days (and at most 20,000 events, about 2 MB), then old events are dropped.
  Busy actions (search, Insights) are counted at most once a minute.
- "Send report" (Settings and Analytics, both apps) builds a text file (app version, OS and model, usage
  counts, capture health per bank sender, the log) and hands it to the share sheet with the support email
  filled in. Same rule as the log: no amounts, names, message text or account numbers. Nothing is sent by itself.
- Notification samples exist only in debug and **QA** builds (`R.bool.qa_tools`; QA = release + tester tools,
  same id/key, for Firebase testers, never Play). Samples are masked when saved; "Share samples" also turns
  every digit into 9. Payee names may remain, and testers are told so.
- iPhone opens `.klsplit` from WhatsApp / Files / AirDrop (exported UTI `com.chamansahu.kuberlekh.split`);
  imported only after the data is open and the app is unlocked, through the same checks.
