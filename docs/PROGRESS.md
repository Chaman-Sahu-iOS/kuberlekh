# KuberLekh: progress log

**Read this first when resuming in a new chat.** It says what is done, what is in progress and exactly where to start.
Update it at the end of every working session (newest entry on top of the log).

- App: **KuberLekh: Auto Expense Tracker**, tagline *Apna hisaab, apne paas*
- Repo: `~/Personal/Git/kuberlekh` → GitHub `Chaman-Sahu-iOS/kuberlekh` (keep **private**)
- Bundle / application id: `com.chamansahu.kuberlekh`
- Plan doc (product + technical plan): https://claude.ai/artifact/XE87GbJaZ7rNeK9ruy6GnQ
- Visual blueprint (screens, flows, data flow, security): https://claude.ai/artifact/PhTDtfkLN62K6aKwxKiicN
- Security rules: `docs/SECURITY.md` · Decisions: `docs/DECISIONS.md`

## Where we are (updated 29 Dec 2026)

**All branches through PR #30 are merged into `main`.** **Android base phase is complete and on `main`** (PR #22 merged `feature/delete-any`, which carries custom-categories → backup → notif-templates → delete-any). Anyone can install it and track spends automatically from bank SMS, or manually. **Gate 1 passed:** 99.9% of bank/card/wallet SMS in Chaman's real data parse correctly, 0 wrong. Debit/credit audit on the full masked corpus: 0 contradictions.

| Area | Status |
| --- | --- |
<<<<<<< Updated upstream
| Shared KMP core (filter, parser, matcher, enricher, categorizer, learning, self-transfer, insights, search, backup, money roles) | Done, **184 core tests** passing |
| Parser templates (`parser-templates/v1/templates.json`) | 110 templates (103 verified on real SMS; 30 merchant `enrich`) + 48 ignore rules |
| Encrypted storage (SQLDelight + SQLCipher, Keystore-wrapped key) | Android done; schema **v8** (`1.sqm`–`7.sqm`): txn, category_rule, pending_alert, merchant_alias, custom_category, deleted_event |
| Capture | Android bank SMS (6-month import + live) = source of spends and credits. Payment-app notifications optional: only "money received" (PhonePe template); apps don't notify for outgoing payments |
| To review | Spends needing a category, possible duplicates, merchant-only payments, money received (Keep / Delete / money-in chips). Same-kind cards grouped ("N payments without a name", "N money received"), › opens details. Learning only, never guessing |
| Spending rules | Only spends count; only shop/app refunds and reversals reduce spending. Money from people, salary, interest, own transfers, investment money back, card bills never touch "spent". Lists: spends plain, money in green "+", not-counted grey with a tag |
| Categories | Spend categories + user's own; separate **Money in** group for credits (friends & family, salary, meal card, interest, cashback, investment returns, own account, card bill paid, other + user's own). Learned per payee/payer, separately for paying and receiving |
| Cash received + reminders | Add screen − Spent / + Received (money in, never spending, learned per name); daily reminder (Settings, off by default, generic text); last-backup date + Home/notification nudges. Branch `feature/cash-received-reminders` |
| Screens | Home, Activity (review, search + filters, keeps scroll/filters on Back), Add (keypad, voice, past dates), Detail (rename, category, note, type switch: Not a spend / Not a refund / Count as a spend, delete any with Undo), Insights (month, trend, groups, top payees, methods, Money in), Settings (names, app lock, notifications, your categories, backup & export, delete all), first-run setup |
| Refund on the way | A shop's "refund initiated" SMS (e.g. Zomato) shows on Home and on the original order as "on the way", never counted; when the bank/card credit arrives it becomes the refund named "Zomato · <restaurant>" in the shop's category; Dismiss = "Not coming"; stops waiting after 10 days. Branch `feature/refund-on-the-way` |
| Backup & export | Password-protected `.klbackup` (AES-256-GCM + PBKDF2 600k) save/restore via file picker; CSV export (warned, formula-safe) |
| Security | App lock (biometric / PIN, 30 s), FLAG_SECURE, no INTERNET permission, Android backup off, raw SMS never stored or committed |
| iOS app | Spike 1 passed on the test iPhone. Batch 1 of real screens on branch `ios/ui`: Home, Activity + review + search, Add, transaction page (shared `core/app/UiCore`). Batch 2 Insights + Split, batch 3 Settings/backup/Face ID/reminder/welcome/Shortcuts SMS action still to do |
| Backend / sync / split | Not started (Phase 2) |

## Next steps (in order)

1. **Chaman:** `feature/cash-received-reminders` is committed (838c942, on top of `fix/review-pass` 5b0c391). Test on the phone (Add → + Received; Settings → Daily reminder a few minutes ahead; Save backup → "Last backup" today), push both branches, open PRs and merge `fix/review-pass` first, then `feature/cash-received-reminders`.
2. **Keep collecting:** leave the notification sample collector on; if a Google Pay / Paytm "received" or a UPI Lite / wallet spend notification shows up, pull, mask and add a template.
3. **iPhone:** plan is in the Claude Doc "KuberLekh iPhone build plan" (https://claude.ai/artifact/Y4XJDjCV3yHTwGfx1KsH4T); first agree the capture flow with Chaman (Shortcuts "Message" automation for bank SMS as the backbone; notifications only for money received; what the user sets up; limits vs Android), then build SwiftUI screens on the shared core (iOS SQLCipher/Data Protection driver, CommonCrypto/CryptoKit for the same backup format).
4. **Phase 2 (Split):** a friend paying back their share should lower "your share" of that bill (user links it), not offset total spending.
=======
| Shared KMP core (filter, parser, matcher, enricher, categorizer, learning, self-transfer, insights, search, backup, money roles, balance gaps, statement import, display layer `core/app`, analytics `core/log`, split with friends `core/split`) | Done, **209 core tests** passing |
| Parser templates (`parser-templates/v1/templates.json`) | 110 templates (103 verified on real SMS; 30 merchant `enrich`) + 48 ignore rules |
| Encrypted storage (SQLDelight + SQLCipher) | Android (Keystore-wrapped key) and iPhone (Keychain key, this device only); schema **v10** (v9 split tables, v10 split sync). **Never deleted on an open error**: kept aside and recovered later |
| Capture | Android: bank SMS (6-month import + live), optional payment-app notifications and bank email alerts. iPhone: "Log bank message" Shortcuts action (Rs / INR / ₹ automations) with guided setup and "Did it work?" check. Both: bank statement import (CSV / .xlsx) |
| Review, categories, spending rules | As before: ask only when unsure, learn per payee/payer; only spends count, only shop refunds reduce them; Money in kept separate |
| Screens (both apps) | Home, Activity (review, search + filters), Add, transaction page, Insights (trend, pace, day by day, donut, payees, methods, Money in), Split (people, split a spend, settle-up, send summary), Settings, Analytics & logs, bubble tour on Home |
| Backup & export | `.klbackup` (AES-256-GCM + PBKDF2 600k), same file on both phones; CSV. Android: **automatic daily backup** to a chosen folder (never replaces a backup with a much smaller one) |
| Security | App lock (Android biometric/PIN, iPhone Face ID/passcode, 30 s), no INTERNET permission, OS backups off, raw SMS never stored, analytics on the phone only with no personal data |
| Builds | Android release (everyday) and "KuberLekh Dev" (`.debug`, testing) install side by side; Firebase App Distribution for friends (Play Protect blocks SMS apps sideloaded in India). iPhone via Xcode + XcodeGen (close Xcode before `xcodegen generate`; JDK 21) |
| App icon | Ledger + ₹ written by a pen; Android adaptive + themed, iPhone AppIcon |
| Split with friends | **Offline, built 31 Dec** (branch `feature/offline-split`, needs device testing): split any spend (equal or exact), your share counts in totals, "Someone paid for me", settle by hand or by a matching UPI payment (always asked), text summary via share sheet, Undo, in backups |
| Split sync between phones (no internet) | **Built 31 Dec** (branch `feature/split-sync`, needs two-phone testing): 20-character pairing code, encrypted `.klsplit` update sent via Quick Share / AirDrop / WhatsApp, merge by id, same payment on both phones kept once |
| Backend / Account Aggregator / email capture | Not started. Internet features (group sync, email, AA) only in a later opt-in version |

## Next steps (in order)

1. **Chaman:** run the iPhone bank SMS automations for a week on the personal iPhone (nothing missed or doubled); try a real statement import on iPhone.
2. **Android:** install the release build for everyday use, restore a backup / Import last 6 months, turn on Automatic daily backup.
3. Check Analytics & logs → Capture after a few days: any sender with "not recognised" needs a template.
4. iPhone automatic backup (same as Android), then polish (accessibility, Dynamic Type).
5. **Split:** test on both phones (split, settle from a UPI credit, summary, backup + restore), then sync between an Android and an iPhone: pair, send updates both ways, settle in cash on both, undo a split.
6. **Play Console** (account created 31 Dec, personal): internal test first; closed test with 12+ testers for 14 days before production; privacy policy URL, Data safety, SMS Permissions Declaration ("SMS-based money management").
>>>>>>> Stashed changes

## Open items / blockers

- **Chaman:** buy kuberlekh.com + kuberlekh.in (check availability first); IP India trademark search for "KuberLekh"/"Kuber", classes 9 and 36 (Kuber Accounting exists).
- 15 of ~27 recent review items are Central Bank UPI debits whose SMS has no payee at all ("debited … via UPI with Ref No."); they can only be categorised by the user (grouped card, "Leave all uncategorised").
- Play Store: SMS permissions need Google's "SMS-based money management" declaration before public release.
- Git identity is not configured in Claude's sandbox: Claude writes files into the repo and stages them; Chaman builds, commits and pushes from his Mac.
- Masked corpus (`corpus/masked/*.jsonl`) stays only on the Mac (git-ignored); it still has counterparty names and amounts. Audit tool: `build/claude-sim/audit.jar` (git-ignored; prints message shapes only).
- AGP/Kotlin versions pinned to mid-2025 (`gradle/libs.versions.toml`); upgrade together, then re-run tests. Gradle JDK must be temurin-21.
- App Store name reservation needs the paid Apple Developer Program (₹8,700/yr); deferred to the iOS phase.

## How to resume

```bash
cd ~/Personal/Git/kuberlekh
git status && git log --oneline -5
./gradlew :shared:jvmTest                 # core tests
./gradlew :androidApp:installDebug        # app on emulator / phone
python3 tools/validate_templates.py       # templates vs synthetic samples

# SMS export (USB debugging on, phone connected)
adb shell "content query --uri content://sms/inbox --projection address:date:body --where \"address LIKE '__-%'\"" > corpus/raw/<name>-android.adb.txt
python3 tools/mask_corpus.py && python3 tools/validate_templates.py corpus/masked/messages.jsonl

# Notification samples (debug build that has been collecting; zsh: no '#' comments when typing)
adb exec-out run-as com.chamansahu.kuberlekh cat files/notif-samples.txt > corpus/raw/phone.notif.txt
python3 tools/mask_corpus.py && rm corpus/raw/phone.notif.txt

# Debit/credit + review audit on the masked corpus (shapes only, no names/amounts)
cd build/claude-sim && java -cp audit.jar:kotlin-stdlib.jar:ser-core.jar:ser-json.jar AuditKt "Your Name" ../../corpus/masked/messages.jsonl ../../corpus/masked/notifications.jsonl

# Wireless adb (Android 11+): Developer options → Wireless debugging → pair, then
adb pair <ip>:<pair-port>   &&   adb connect <ip>:<connect-port>
```

Working rules: security at every step (`docs/SECURITY.md`); no permission before its feature; all money logic in `shared/` (never in UI code); amounts are integer paise; templates are JSON data, regenerate the Kotlin copy with `tools/gen_bundled_templates.py` after edits.

## Log (newest first)

### 31 Dec 2026 (QR pairing, one import button on iPhone, iPhone daily backup, Play Store kit)
- **QR pairing:** the code screen shows a QR (`KUBERLEKH-PAIR:<code>`); "Scan QR code" on the other phone. Android: ZXing draws and reads, CameraX shows the camera (CAMERA asked only on Scan); iPhone: Core Image + AVFoundation (`QRScanner.swift`, camera text in `project.yml`). Google's code scanner was rejected because ML Kit sends usage data to Google. Manifest now removes INTERNET even if a library adds it.
- **iPhone:** one split file picker (Split tab), the person page asks for it (`model.splitImportRequested`).
- **iPhone automatic daily backup** (`AutoBackup.swift`): Settings toggle → pick a folder → password (Keychain); runs when the app comes to the front, two files take turns, never replaces a much bigger backup, "Back up now".
- **Play Store kit** `docs/play/`: privacy policy (md + html to host), Data safety answers ("No data collected"), SMS declaration text + video plan, store listing (name must be ≤30 chars: "KuberLekh: Expense Tracker"). Fill in [APP EMAIL].

### 31 Dec 2026 (split sync between two phones, no internet)
- `split/SplitSync.kt`: pairing code (20 chars Crockford base32, 100 bits) → AES-256 key (PBKDF2 200k); `.klsplit` file `KLSP | v1 | sender id | IV | AES-GCM` with header as AAD; rows mirrored on import (their share = your "they paid for you"), merged by id, old/repeated files change nothing, same payment on both phones kept once (`twin_of`, same kind + amount within 3 days).
- Engine: `startPairing`, `enterPairCode`, `unpair`, `exportSplitFile`, `importSplitFile`; a friend's split adds your share as a manual spend ("Split by <name>"); a friend's rows are read-only here. Schema v10 (`9.sqm`: pair key, friend's phone, synced time, row origin, twin, `split_meta` device id); in backups.
- Screens: person page "Sync with <name>'s phone" (Show my code / Enter their code, Send update, Import update, Pair again, Stop syncing); Split tab "Import a friend's update". Android shares through a FileProvider (`cache/split/` only); iPhone through the share sheet.
- 209 core tests pass (7 new in `SplitSyncTest`), SQLite round trip covers the new columns.

### 31 Dec 2026 (split with friends, offline)
- `core/split`: people, add-only hisaab rows (`Due`: SHARE / OWE / SETTLE, `removedAt` instead of delete, so history is safe and two phones can merge later). Schema v9 (`Split.sq`, `8.sqm`), `SqlSplitStore`, in backups (optional fields).
- Engine: `splitTransaction` sets `myShare` (all totals already use it), `addPaidForMe`, `settle` (a linked payment becomes a not-counted settle-up), `settleSuggestions` (amount match, last 30 days, always asked), `shareText`, delete/undo keeps splits right, editing a manual amount keeps shares right.
- `core/app/UiSplit` (both apps): Split tab, person page (settle up, send summary, rows), split editor on the transaction page, badge for settle-up questions. Android: `ui/split/*`; iPhone: `SplitView.swift` (run `xcodegen generate` for the new file).
- Offline sync research: Nearby Connections is Android-only, Multipeer is Apple-only, local Wi-Fi needs the INTERNET permission; chosen: QR pairing + encrypted file through the share sheet.
- 202 core tests pass (11 new), plus a SQLite round trip in `jvmTest`.

### 30 Dec 2026 (app tour with bubbles on Home)
- Chaman found two walkthroughs in a row (first-run setup, then full-screen welcome pages) and asked for an in-app tutorial with bubble messages once Home is reached. The welcome pages are no longer shown. Instead, on first reaching Home (and from Settings → "Show the app tour again") the screen dims and a bubble points at each part in turn: month total, daily bars, To review (if shown), Activity / Add / Insights tabs, and "Me". Next, Skip, or tap anywhere. Same steps and words on Android (`ui/tour/CoachTour.kt`, targets marked with `Modifier.coachTarget`) and iPhone (`CoachTour.swift`; tab bar positions worked out from the screen size). The Home tip card is skipped after the tour (same message); other screens keep their one-time tips. First-run setup (SMS access, names) is unchanged.

### 30 Dec 2026 (analytics and logs, on the phone only)
- Chaman chose on-device analytics now, Firebase later behind an opt-in switch (needs INTERNET permission, privacy policy and Data safety changes).
- Shared `core/log/LogBook` (events: time, level, feature, name, non-personal detail; newest 5000 kept; saved as `events.log` in app-private storage) and `LogReport` (usage per feature, capture health per sender with "not recognised" warnings, log rows filtered by level / feature / period / text, plain-text export). `ExpenseEngine.log` records every capture result and every user action; the apps record app start, database opened / kept aside / recovered, backups (saved, restored, automatic, paused, failed), CSV export, settings changes and screens opened.
- Settings → Analytics & logs on both apps: Usage · Capture · Log, period chips, filters, search, export, clear. Privacy: no amounts, names, message text or account numbers; phone-number senders become "phone number"; email senders keep only the bank's domain. `LogBookTest` (3); 191 tests pass.

### 30 Dec 2026 (data loss on Android: fixed, and guarded)
- **What happened:** all of Chaman's Android entries disappeared. Cause found in code: `EncryptedDatabase.openStore` deleted the database and its key on *any* error while opening (meant only for a lost Keystore key, but it also fired on temporary Keystore/file errors or an upgrade problem), silently.
- **Fixes:** (1) the app never deletes the database: it tries twice, then moves an unreadable file aside with its key ("kuberlekh-unreadable-<time>.db"), starts empty so the app works, and on every later launch tries the kept file again and puts it back automatically if it opens and nothing new was added; Home shows a red card with what to do and the error's class name (no personal data). (2) `SecureSettings` only creates the Keystore key when it truly doesn't exist (a key that exists but can't be read fails instead of being replaced). (3) **Automatic daily backup** (Settings → Backup & export): pick a folder once (e.g. Google Drive) and a password; a locked `.klbackup` is written when the app opens, at most once a day, alternating two files; it never replaces a backup with a much smaller one (stops if entries drop below half) or while saved data couldn't be opened. Password kept on the phone, encrypted by the Keystore key. (4) Debug builds are a separate app, "KuberLekh Dev" (`com.chamansahu.kuberlekh.debug`), so installing a test build never forces uninstalling the everyday app. (5) iPhone: if opening fails (e.g. a Shortcuts action ran before first unlock), it retries when the app comes to the front; it never deletes.
- Recovery for Chaman: restore a `.klbackup` if one exists, then Settings → Bank SMS → Import last 6 months.

### 30 Dec 2026 (iOS warning fix: `AppModel` Sendable capture)
- `AppModel.swift` warned "Capture of 'self' with non-Sendable type 'AppModel' in a '@Sendable' closure" at the `queue.async` inside `read` and `change`. Those are `async` functions, so the compiler treats `self` as task-isolated and flags handing it to the engine queue; the sync `perform`/`withCore` paths never warned. Fix: `AppModel` is now `@unchecked Sendable`, with a comment pointing at the existing discipline (`core` only on `queue`, `@Published` only on main) that makes the claim true. No behaviour change.

### 30 Dec 2026 (iOS build fix: mangled Objective-C selectors on `NativeBackupCrypto`)
- `BackupCrypto.swift` failed with "different argument labels from those required by protocol ('deriveKey(password:salt:iterations_:)')", then the same for `seal(...aad_:)`. Cause: the iOS-only `NativeBackupCrypto` interface used the same method and parameter names as the common `BackupCrypto` interface with different types, so Kotlin/Native keeps the clean selector for the common one and appends `_` to the other. Fix: renamed the last parameters in `IosBackup.kt` (`iterations` → `rounds`, `aad` → `associatedData`) so the selectors are unique, and matched them in Swift. Rule of thumb: an iOS bridging interface must not reuse a common interface's method name with identical parameter names.

### 30 Dec 2026 (iOS build fix: stale Kotlin framework)
- `DetailView.swift` failed with "UiCategory has no member label": the Kotlin field had been renamed `short` → `label`, but Xcode's indexer was still reading the old `KuberLekhCore.framework` in `shared/build/bin/iosArm64/debugFramework`. Rebuilt it with `./gradlew :shared:linkDebugFrameworkIosArm64` (JDK 21); the app builds again. No Swift change. If this shows up again after editing `core/app/`, a normal Xcode build (whose pre-build script runs that Gradle task) or that command clears it.

### 29 Dec 2026 (iPhone app: real screens, batch 1 of 3)
- Spike 1 passed on the test iPhone: SQLCipher 4.x encrypted database, data kept after reopen and restart, the shared engine parses a bank SMS. Build fixes: Xcode script uses Gradle's link task + plain framework search paths (Xcode must be closed while running `xcodegen`), and picks JDK 21 (Android Studio now bundles Java 25, which Gradle 8.14 can't run on).
- New shared display layer `core/app/` (`UiCore`, `UiModels`, `UiFormat`): rows, Home, Activity + To review (cards, grouped cards, reasons), search and filters, Add, transaction page, categories, messages with Undo. Same words as Android AppState; plain strings/numbers for Swift. `UiCoreTest` (6); 184 tests pass. `IosCore` exposes it as `ui`.
- SwiftUI (native look, KuberLekh colours): tab bar Home · Activity · + · Split · Insights, Home (total, vs last month, daily bars, review banner, spent-with-no-SMS, refunds on the way, backup nudge, top categories, recent), Activity (search + month/category/paid-with/not-a-spend filters, review cards, money-received and no-name groups, older items, by day), Add (keypad, Spent/Received, Cash/UPI/Card, Today/Yesterday/date, category chips, "say or type it" box using keyboard dictation, so no mic permission), transaction page (rename for all payments, category, note, amount/date for own entries, Not a spend / Not a refund / Count as a spend, delete with Undo), new category sheet, one-time tips. Spike buttons moved to Settings → Developer tools. Insights is a placeholder until batch 2.
- Build fixes after the first Xcode build: `UiCategory.short` → `label` (`short` is a C keyword, Swift saw `short_`); big SwiftUI bodies split so the compiler can type-check them; `project.yml` keeps the signing team and iPad orientations; `AppModel` is `@unchecked Sendable` (engine confined to its queue). Batch 1 builds and runs.
- **Batch 2 (30 Dec): Insights** on iPhone, same numbers and words as Android: month switcher, summary with change chip, 6-month trend (tap a month), spending pace (Swift Charts, this vs last month, month-end guide), day by day (tap a day for its entries), where it went (donut + groups → categories → entries), biggest spends, top payees, how you paid, money in. Shared `UiCore.insights()` (`UiInsights`); 185 tests pass.
- **Batch 3a (30 Dec): Settings and safety** on iPhone: Face ID / passcode app lock (on open and after 30 s away; confirm before turning on/off), names on your bank accounts (Keychain, this device only), your categories (delete with count), daily reminder (local notification, generic text, tap opens Add; Home suggests it once), app tour replay + 5 welcome pages, backup & restore in the same `.klbackup` format as Android (file layout in the shared core; Swift does PBKDF2 via CommonCrypto and AES-256-GCM via CryptoKit through `NativeBackupCrypto`), CSV export (warned), delete all data. Developer tools and sample data in debug builds only. Not on iPhone: statement import (later), bank email alerts (Android-only). `UiCoreTest` backup round trip; 186 tests pass. Fix (same day): "+ New category" in Settings closed by itself: sheets/alerts were attached to a Form `Section`, which SwiftUI copies onto every row; they now sit on one row (same for backup and delete-all dialogs).
- **Batch 3b (30 Dec): bank SMS on iPhone.** Chaman confirmed the Shortcuts Messages automation gives the same sender and text as Android, so the shared templates work unchanged. `LogBankMessageIntent` (App Intent "Log bank message", Message + Sender, runs in the background without opening the app) → `AppModel.shared.logBankMessage` → `UiCore.logBankMessage` (same filter/templates/matching; OTPs, chats, promos dropped before storing). Three automations (Message Contains Rs / INR / ₹); a message caught twice is ignored for 10 minutes by a one-way hash. Settings → Bank SMS → setup guide (steps, status: last message time, counts; no content stored). Returns only a status word, never text or amount. 187 tests pass.
- **Statement import on iPhone (30 Dec):** Settings → Bank statement: pick the account (from bank SMS, or Not sure), choose a CSV or Excel (.xlsx) file from Files. `StatementFile.swift` reads .xlsx in memory (zip central directory + raw deflate via Apple's Compression + XMLParser; 60 MB unzip cap, 10 MB file cap); PDF/.xls refused with the same message as Android. Rows go to `UiCore.importStatementCsv/Rows` → the same duplicate-proof `engine.importStatement` as Android, same result line. Account Aggregator left for later (needs a regulated partner, a server and internet). 188 tests pass.
- **Easy, optional SMS setup (30 Dec):** Bank SMS screen rebuilt as an illustrated walkthrough (6 swipeable steps, each with a simple drawing of the Shortcuts screen and the part to tap outlined) and a live "Did it work?" card: saffron "waiting" until the first message arrives through the automation, then green "It works!" with time and counts (success haptic). Home shows a dismissible "Log bank SMS automatically · Show me how" card until set up; Settings says it's optional. Counts live in `AppModel` (refreshed when the app comes back). Debug: reset the status to test again.
- Next: set up the three automations on the personal iPhone and run it for a week (nothing missed or doubled); try a real statement import on iPhone; check the walkthrough wording against the real Shortcuts screens. Then polish (accessibility, Dynamic Type, real-data check). Branch `ios/ui`.

### 27 Dec 2026 (test builds for friends: Firebase App Distribution)
- No Firebase code in the app (no SDK, no `google-services.json`, still no INTERNET permission): the Mac uploads the APK with the Firebase CLI. `tools/distribute.sh "notes"` runs core tests, builds a signed shrunk release APK, sends it to the `friends` group.
- Release signing from git-ignored `keystore.properties` → keystore outside the repo (`~/.android-keys/`); release stays unsigned without it. R8 keep rules for SQLCipher (`proguard-rules.pro`) since release builds hadn't been tried. `tools/firebase-app-id` git-ignored.
- Setup steps for Chaman (keystore, Firebase project, group, CLI) in `docs/DISTRIBUTION.md`. **First signed release build still to be tried on a phone** (shrinker can break things only a release build shows).

### 26 Dec 2026 (small payments with no SMS: RBI 2027 rule)
- Real data (masked corpus, totals only): 73% of spends by count are ₹500 or less (4% by amount). HDFC stops UPI SMS ≤ ₹500 from 1 Jan 2027, ICICI from 7 Jan.
- **Balance-gap check** (`match/BalanceGaps.kt`): between two balance-bearing SMS on one account, money that left beyond the recorded entries → a "Spent with no SMS" card on Home (Add as spend / Ignore; added = draft named "Spent with no SMS"; ignored ids kept with tombstones as `gap:`). Entries now keep the SMS balance (`Transaction.balance`, column `balance_paise`, **schema v8**, `7.sqm`; backup carries it; re-import fills it). On real data the raw check found 122 false gaps: Pluxee, ICICI card and some SBI "balances" don't change after spends, and Central Bank's wobble ±. So it only reports for an account whose balances reconcile ≥95% over ≥20 steps: on Chaman's data it is silent (0 gaps), by design.
- **Statement import** (`statement/StatementReader.kt`, `Narration.kt`; Android `statement/StatementFile.kt`, Settings → Bank statement): CSV or .xlsx from net banking; header found by column words (Date / Narration / Withdrawal / Deposit / Balance, or Amount + Dr/Cr); rows matched to existing entries (same direction and amount, within 36 h, same account where known); missing ones added as drafts (UPI payee name from the narration, ATM cash and own-account transfers as transfers); same file twice adds nothing; deleted rows stay deleted. PDF and .xls refused with a message.
- **Bank email alerts** (`parse/BankEmail.kt`, `capture/BankEmailAlerts.kt`, listener): Settings switch (off by default) under payment-app notifications; Gmail/Outlook notifications whose sender name is a bank are ingested as EMAIL events (`alerts@<bank domain>`), others ignored unread. **No email templates yet**: need real masked samples (turn on the debug sample collector + Bank email alerts, let a few bank alert mails arrive, then pull and mask).
- No duplicates on statement upload (fix, same day): row ids normalised so the same statement as CSV or Excel (dropped leading zeros, spacing, day-number dates) is recognised; identical rows counted (#2) so two ₹20 chai both stay; matching window 3 days for bank posting delays, closest first; an entry already tied to another statement row is never matched twice; an SMS/notification/email arriving after import joins the statement entry (36 h); a "Spent with no SMS" entry that the statement itemises exactly is removed.
- Tests: `BalanceGapTest` (4), `StatementImportTest` (11), `BankEmailTest` (2); 178 tests pass. Branch `feature/small-payments` (on top of `feature/app-tour`).

### 25 Dec 2026 (app tour, user guide, explainer video)
- **In-app tour** (`ui/tour/AppTour.kt`): 5 welcome pages the first time the main app opens (Skip / Back / Next / Start), then a one-time tip card at the top of Home, Activity, Add, Insights and entry details ("Got it"). Settings → App tour → "Show the app tour again". Only "seen" flags in SharedPreferences `tour`; no personal data. Branch `feature/app-tour`.
- **User guide** (Claude Doc): https://claude.ai/artifact/PkKBqENTTgAHKrPV1745m6 — every screen, what counts as spending, Settings, tips (incl. the RBI ≤₹500 SMS change).
- **Explainer reel** (Motion, 9:16, 30 s, voiceover + captions): https://claude.ai/artifact/KdAGMFRAb4iGKsVHRgASkr — SMS → entry, Home, Review, Refund on the way, Add by voice, Insights, App lock, end card. Screens rebuilt from the Compose code with sample data.
- Also: this log said branches were waiting to merge; all are merged (main = PR #30).

### 25 Dec 2026 (Insights charts)
- Insights now also has: a donut of spending by group in "Where it went" (tap a slice to open the group; the list is the legend); "Spending pace" (running total this month vs last month as lines, with how far ahead/behind you are by today and a rough month-end figure from day 7); "Day by day" bars (busiest day, no-spend days; tap a day for its entries); "Biggest spends" (top 5 single spends and their share). Nothing removed.
- Core: `MonthReport.daily` (per-day totals + ids, up to today), `previousDaily`, `daysInMonth`, `biggestSpendIds`. New test in `MonthInsightsTest`; 161 tests pass.
- Android: new `ui/insights/InsightsCharts.kt` (Compose Canvas, no chart library). Branch `feature/insights-charts`.

### 25 Dec 2026 (refund on the way)
- Chaman's Zomato refund SMS ("Refund of Rs. 595.79 for your Zomato order from … has been initiated") was held correctly but invisible until the bank credit. Simulated UPI (Zomato VPA, payment gateway) and card reversal: each becomes one REFUND in food.delivery once the credit arrives.
- `zomato.refund` template now captures the restaurant; refund entries are named "Zomato · <restaurant>" and take the shop's spend category (never a money-in one).
- Engine: `refundsOnTheWay(now)` (held refund messages within 10 days, linked to the most likely order: same amount, up to 30 days earlier, same shop preferred) and `dismissRefundOnTheWay(id)`. Never counted.
- Android: Home card "Refund on the way" (shop · restaurant, +amount, waiting until date, Open order, Not coming); detail page of the order shows "Refund of ₹X on the way".
- Fix (same day): one Zomato SMS showed as two cards. It was read live (old build, no restaurant) and again by Import SMS (new build), with different ids and names. Copies of one merchant message (same shop, amount, kind; same detail within the window, or one without detail within 1 hour) are now kept once (the more detailed one), shown once, cleared together when the credit arrives, and dismissed together.
- New `RefundOnTheWayTest` (5 tests); 160 tests pass.

### 22 Dec 2026 (iPhone spike, part 1: shared engine + encrypted database)
- Branch `ios/spike-engine-db` (from `feature/insights-entries`). Not yet built: Chaman builds in Xcode on the test iPhone.
- Shared `iosMain`: `core/ios/IosCore.kt`, the Swift-facing door: opens the SQLDelight native driver with SQLCipher (`DatabaseConfiguration.Encryption(key)`), reports `PRAGMA cipher_version` (null = not encrypted, shown in red), builds the engine on the SQL stores, exposes formatted rows (`IosRow`), month spent, to-review count, sample data, cash spent/received, `logBankMessage()` (for the later Shortcuts action), reopen, delete all. Throwing calls are `@Throws` so Swift gets `try`.
- Gradle: `sqldelight { linkSqlite = false }` (no system SQLite on iPhone) + `co.touchlab:sqliter-driver` for the configuration type. Android unaffected.
- iosApp: `project.yml` adds the SQLCipher Swift package (github.com/sqlcipher/SQLCipher.swift, product SQLCipher). `DatabaseKey.swift`: 32 random bytes in the Keychain (AfterFirstUnlockThisDeviceOnly). `AppModel.swift`: serial engine queue like EngineHost; DB in Application Support/KuberLekh, file protection until first unlock, excluded from backups. `ContentView.swift`: spike screen (encryption status, entries, month spent, buttons to add sample data / cash / received / a test bank SMS, close-and-reopen, delete all; rows with green + and grey not-counted).
- Spike passes when: Encryption shows "SQLCipher 4.x" in green; entries survive "Close and reopen" and an app restart; test bank SMS adds ₹240 at Udupi Cafe.

### 22 Dec 2026 (Insights tap-through + iPhone plan)
- Branch `feature/insights-entries` (on top of `feature/cash-received-reminders`). Insights: tap a category inside a group, or a Money in line, to see its entries (count shown on each line) and open their details; updated hints ("Only spends count…"). `CategoryLine.transactionIds` added in the shared report. 155 core tests pass.
- iPhone build plan written (Claude Doc "KuberLekh iPhone build plan"): Shortcuts automation + "Log bank message" App Intent as the SMS backbone, same shared core and `.klbackup` format (Android backup restores on iPhone), 6 phases starting with a spike, and the checklist of what Chaman provides first (Xcode, XcodeGen, iPhone iOS 17+, Apple ID, sender screenshot, test automation, Developer Program decision).
- Visual progress board artifact: https://claude.ai/artifact/FTdWNzPk8vkeqCwJDg4SKm

### 21 Dec 2026 (cash received + reminders)
- Branch `feature/cash-received-reminders` (from `fix/review-pass`).
- Add screen: **− Spent / + Received** toggle. Received = green "+₹", "From whom / what for?", Money-in categories (and new money-in category); saved as CREDIT/INCOME, confirmed, never part of spending. `ExpenseEngine.addManualReceived()` learns the money-in category per name ("Papa" → From friends & family). Voice/typed "received 500 from papa", "5000 rent ke mile", "mila", "आया" switch to Received (`QuickEntry.received`).
- Daily reminder (`reminder/Reminders.kt`): Settings → Daily reminder switch + time (default 9:00 PM). Asks POST_NOTIFICATIONS only when turned on; inexact daily alarm; re-armed after reboot/update (`ReminderRescheduler`); tap opens Add. Text never has amounts/names: "Any cash spends today? Tap to add." + "N waiting in To review." + weekly backup nudge when overdue. Private lock-screen version.
- Backup reminders: Settings shows "Last backup: <date> / never" (red when over 30 days); Home card "Back up your data" when no backup in 30 days and 20+ transactions. Home suggests a reminder to people without SMS access ("No thanks" hides it).
- SECURITY.md: daily reminder section. 155 core tests pass.
- Build fix: Home's "show backup card / suggest reminder" checks used `remember` inside the LazyColumn body (not a composable context) → moved above the list.

### 21 Dec 2026 (full review + testing pass)
- Branch `fix/review-pass` (from `main` 0346ef5). Workspace and repo verified identical (107 source/template files) before review.
- Bugs found and fixed: (1) detail screen kept the old category after "Not a refund", and Save could teach a spend category as a money-in rule → category now re-read when the type changes, and the engine refuses spend categories on money in (and money-in categories on spends) in edit/keep; (2) older *confirmed* credits could still carry spend categories (e.g. "Food delivery" on money from a person) and showed in Insights → Money in under spend names → cleared at start, report treats them as "Not sorted yet"; (3) "older spends" wording now "older items" (credits are in that list too).
- New `ScenarioTest` (7 end-to-end cases): learning survives backup/restore, detail-screen money-in category is learned, deleting an own money-in category clears it everywhere, own-account credit is a transfer with category and no card, old credits lose spend categories, deleted money received stays deleted on re-import, spend and money-in categories never mix. **153 core tests pass**; template validation OK.
- Real-data audit (2,858 SMS + notifications): 2,036 parsed; 0 kind/direction contradictions; 0 mixed-direction merges; 0 spend categories on money in; 0 money-in categories on spends; money from people has 0 effect on spending; 0 "you" spends. Money in auto-categorised only when certain: 61 card bill paid, 54 own account, 30 meal card, 3 investment; 100 wait for the user. Review last 30 days: 27 (15 no-payee Central Bank, 8 new payees, 2 money received, 2 merchant-only).
- Known gaps (not bugs): no way to add *money received* by hand (Add screen is spends only); Central Bank UPI debit SMS carry no payee; daily reminder and "last backup" reminder not built; Android app compiled only on Chaman's Mac (cloud can't reach Google Maven).

### 21 Dec 2026 (keep scroll position)
- Grouped review rows ("payments without a name", "money received") get a › button that opens the details page; tapping the row still shows quick category chips.
- Opening a transaction (or Settings) and coming back keeps each tab's scroll position, open sections and Insights month: tab content wrapped in `rememberSaveableStateHolder().SaveableStateProvider(tab)` in `KuberLekhApp`. Activity search/filters kept in `AppState.activityFilter`.

### 21 Dec 2026 (money-in categories)
- New "Money in" category group (green), only for credits that aren't refunds: From friends & family, Salary, Meal card & allowances, Interest & dividends, Cashback & rewards, Investment returns, From your own account, Card bill paid, Other money in. Users can add their own money-in categories. Never shown in spend pickers, never in spending totals. Refunds keep the shop's spend category (they reduce that category).
- Set automatically only when certain: Pluxee meal-card loads → allowances, investment app credits → investment returns, own-account transfers → own account, card payment credits → card bill paid. Everything else waits for the user; their pick is learned per payer (`cr:<key>` rule, separate from spend rules) and applied to that payer's other unconfirmed credits.
- UI: money-received card/group rows have one-tap money-in chips (pick = keep + learn); detail screen shows "Money in category"; Insights has a "Money in" section (total excludes own accounts and card bill payments). 146 core tests pass.

### 21 Dec 2026 (what reduces spending)
- Rule (decided with Chaman): only money back from shops/apps reduces spending (refunds, failed-payment reversals). Money from people (friends paying back, gifts), salary/meal-card loads, interest, own transfers, investment redemptions, card bills never touch "spent". ₹3,000 spent + ₹2,500 from a friend stays ₹3,000 spent.
- Engine: a UPI/bank credit from a known brand (Zepto, Flipkart, Amazon, Swiggy…) becomes REFUND; from an investment brand (Zerodha, Groww…) TRANSFER; from a person stays INCOME. Applied to new credits and unconfirmed older ones; user corrections ("Not a refund") still win per payee.
- Real data check: all 81 template refunds are merchant refunds/reversals; 4 UPI credits from shops became refunds, 3 Zerodha credits transfers; 0 contradictions. 144 core tests pass.
- Later (Phase 2, Split): a friend paying back their share should lower "your share" of that bill, linked by the user, not offset total spending.

### 21 Dec 2026 (detail screen by type)
- Detail screen actions now depend on the type: spends "Not a spend"; refunds "Not a refund" (→ money received, stops reducing spending); debit transfers "Count as a spend"; money received and card bills have no switch (only Delete). No category section for money received / transfers / card bills. Amount colour + sign match the list; credits say "Received in".
- `ExpenseEngine.changeKind()` (refund↔income for credits, transfer→spend for debits only) is remembered per payee (`kind:<DIR>:<key>` rule), so their next one follows. 141 core tests pass (runner now also includes KeepReceivedTest and ChangeKindTest).

### 21 Dec 2026 (not-counted look, fewer review cards by learning)
- List rows: spends plain; money received / refunds green "+"; card bills, transfers, "Not a spend" grey with a tag (shared `insights/MoneyRole.kt`, same rules as the totals).
- "Sanjeet Kumar" check: his Central Bank credits parse as CREDIT/INCOME and HDFC "Sent … To" as DEBIT/SPEND (both correct); the list row just drew credits like spends. Fixed by the row change.
- Learning, never guessing: Keep on money received remembers the payer (`in:<key>` = `@keep` rule); their later money is kept with no card.
- Real data (last 30 days, 27 cards): 15 are Central Bank UPI debits whose SMS has no payee at all (only "via UPI with Ref No."), 8 first-time payees, 2 money received, 2 merchant-without-bank-SMS. Review now groups same-kind cards: one "N payments without a name" card (tap a row → category chips; "Leave all uncategorised") and one "N money received" card (Keep / Delete per row, Keep all). 138 core tests pass.

### 20 Dec 2026 (delete any transaction)
- Branch `feature/delete-any` (after `feature/notif-templates`). Delete now on every transaction's detail screen, not only own entries; snackbar Undo puts it back exactly.
- Deleted bank/app transactions stay deleted: their message ids go to a new `deleted_event` table (ids only, schema v6→v7 `6.sqm`), and ingest drops them (`DropReason.DELETED_BY_USER`) on "Import last 6 months" or a repeated alert. Undo removes the ids; Delete all data clears them; backups carry them (`deletedEventIds`, optional field). Clears "possible duplicate" marks pointing at a deleted item. 
- Money received (CREDIT/INCOME) now shows as a To review card ("Money received from X") with **Keep** / **Delete** (Undo); never counts as spending. Same 30-day window as spends.
- Repair: at start, the old wrong ₹X spend to "you" (PhonePe misread) becomes a money-received card; if the bank SMS credit for it exists, it's marked a possible duplicate (Merge). Notification + bank SMS for one credit merge into one entry with the sender's name.
- Debit/credit audit on the full masked corpus (`build/claude-sim/audit.jar`, prints shapes only): 2,036 parsed transactions, 0 kind/direction contradictions, 0 merged entries mixing debit and credit, amounts all match the text (one-decimal "12345.5" → ₹12,345.50 checked), 0 spends named "you". Mixed-word cases checked by hand (Central Bank "CR" balance, ICICI IMPS own-account, Kotak "transferred to your account") are right. Bank coverage 98.3% overall; the 37 unmatched are merchant SMS, not bank debits/credits. 135 core tests pass.
- Plan: bank SMS is the source of spends and credits; notification access stays optional, only adds names for money received (and later: UPI Lite / wallet spends without SMS if samples show them).

### 20 Dec 2026 (notification samples checked)
- Branch `feature/notif-templates`. 110 real notifications from Chaman's phone (2+ days): GPay/PhonePe/Paytm **do not notify for payments you make**; only money received ("<name>: <name> · sent ₹X to you."). Everything else was ads, loan offers, statements, delivery status. Decision: spends come from bank SMS; notifications are optional and only add the sender's name for money received.
- Bug fixed: `phonepe.paid.notification` matched "sent ₹X to you" (regex is case-insensitive) and logged money received as a spend. Paid templates now refuse "to you"; new `phonepe.received.notification` (CREDIT/INCOME, verified on the real sample). Ads with amounts confirmed not parsed. 128 core tests pass.
- Onboarding/Settings copy now says notifications don't log spends; skipping setup without SMS shows the "add manually" warning even if notifications are on.
- `mask_corpus.py`: keeps notifications with "successful/payment/UPI/₹amount", prints per-app counts, writes masked dropped ones to `corpus/masked/notifications-dropped.jsonl` (git-ignored). Sample collector now records post time (`package | time | text`).
- iPhone note: same finding applies; bank SMS (Shortcuts automation) is the backbone there too.

### 17 Dec 2026 (backup & export)
- Branch `feature/backup` (on top of `feature/custom-categories`). Settings → **Backup & export**: Save backup (password twice → file picker → `KuberLekh-YYYY-MM-DD.klbackup`), Restore from backup (pick file → password → replaces everything after a warning), Export spreadsheet (CSV, with "not locked" warning).
- Shared `backup/`: `BackupData`, `BackupJson` (format v1; unknown values skip one transaction, newer version refused), `BackupFile` (encrypted container, see SECURITY.md), `CsvExport` (UTF-8 BOM, formula-injection safe). Engine `backupData()` / `restoreBackup()`; stores got `replaceAll` (one DB transaction in SQL). Android `AndroidBackupCrypto` (PBKDF2 + AES-GCM). 125 core tests pass.
- Later: "last backup" date + gentle reminder; iOS uses the same file format (CommonCrypto/CryptoKit).

### 17 Dec 2026 (your own categories)
- Branch `feature/custom-categories`. Users can make categories ("Pet care", "Gym"): name + which group it belongs to (decides colour and where it shows in Insights). Ids are `custom.<uuid>`; names 1–30 letters, no duplicates of built-in or own names, max 50.
- Shared: `CategoryCatalog` = built-in + custom (`setCustom`, `customInfo`, `nameProblem`, `cleanName`; a deleted custom id reads as Uncategorised). `CategoryRuleStore` keeps them (`customCategories`, `putCustomCategory`, `deleteCustomCategory` also drops payee rules pointing at it). `ExpenseEngine.addCategory / deleteCategory / countIn`; engine start loads them into the catalogue; Delete all data wipes them.
- DB v5→6: `custom_category` table (`5.sqm`, `CustomCategory.sq`), encrypted like the rest.
- UI: "+ New category" chip in Add, review "More…" picker (creates and confirms) and detail "All categories"; Settings → "Your categories" lists them with Delete (says how many spends become Uncategorised). 119 core tests pass.

### 17 Dec 2026 (search + filters)
- Branch `feature/search`. Shared `Search.run(txns, TransactionFilter)`: words match payee, note, bank/app, reference, category and payment method; a number matches the amount (₹240 → "240") or account ··1234; filters for month, category group, payment method, and "Not a spend" (to find and bring something back). Results latest first with the spend total.
- Activity: search box + chips (Any month ▾, Any category ▾, Paid with ▾, Not a spend, Clear). While searching, the list shows only results ("N results · ₹X spent"); tap → detail.
- Base phase on Android is now complete except backup/export (agreed: later, important) and daily reminder (later). 113 core tests pass.

### 17 Dec 2026 (Insights v2)
- Branch `feature/insights`. Shared `MonthInsights.report()` (any month): total, vs last month (same days for the current month, whole month for past ones), spends count, average per day, category groups with change vs last month and the categories inside, 6-month trend, top 5 payees (with their spend ids), totals by payment method. Same counting rules as Home (refunds subtract; transfers, investments, card bills, income, "not a spend" excluded).
- Insights screen: month switcher (‹ ›, no future), summary with change chip, tappable 6-month bars, "Where it went" (tap for categories), "Top payees" (tap for each payment → detail), "How you paid".
- Undo now restores the previous status (a To review card returns to review). Notices show as an app-wide snackbar.
- 110 core tests pass.

### 17 Dec 2026 (transaction detail + past dates)
- Base-phase plan agreed with Chaman: (1) transaction detail/edit, (3) past date for cash, (2) Insights v2, (4) search/filter. Backup/export is important but moved later; daily reminder later.
- Branch `feature/txn-detail`. Tap any spend (Home recent, Activity list, review card header) → detail screen: payee, amount, date/time, paid with, type, reported by, reference; edit "Paid to" (with "use this name for all payments to this payee"), category (learned for the payee), note; amount and date for own entries; Not a spend (with Undo in Activity) / Count it again; Delete own entries (confirm).
- Engine: `edit()`, `deleteManual()`, `restore()`; `Transaction.note` and `merchantKey` (stable bank payee key, so renamed payees still match future SMS and learned categories); payee names in `merchant_alias`. Schema v4→v5 `4.sqm`.
- Add screen: Today / Yesterday / 📅 Pick date (no future dates).
- 106 core tests pass.

### 17 Dec 2026 (waiting merchant messages saved)
- Branch `feature/persist-pending`. Merchant messages waiting for their bank alert ("Swiggy order paid" before the bank SMS) are now stored in the encrypted DB (`pending_alert`, schema v3→v4 `3.sqm`; parsed fields only) via `PendingAlertStore`, so a restart doesn't lose them. Expired merchant payments become review drafts at app start and whenever the app is opened, not only when a new SMS arrives.
- 99 core tests pass (+ jvmTest for pending persistence, Mac only).

### 17 Dec 2026 (first-run setup)
- Crash fix: tapping "Allow SMS access" crashed ("Can only use lower 16 bits for requestCode"): androidx.biometric 1.1.0 brought androidx.fragment 1.2.x, whose FragmentActivity rejects modern permission request codes. Pinned `androidx.fragment:fragment-ktx` 1.8.6. (Affected any permission request since app lock, incl. Settings.)
- "Skip setup" with no SMS and no notification access now warns: "Spends won't be tracked automatically … add every spend yourself with +" → Set up now / Skip, I'll add manually.
- Branch `feature/onboarding`. Blueprint S2: Welcome → Bank SMS (allow → starts 6-month import) → Payment app notifications (opens Android's access screen; re-checks on return) → Your names (comma-separated, encrypted) → App lock → "You're set" with the resulting mode (Full auto / SMS / Notifications / Manual) explained. Every step can be skipped ("Skip setup" / "Not now"); everything stays changeable in Me. Shown once (`Onboarding.done_v1`), after the app lock if that is on.

### 17 Dec 2026 (app lock)
- Branch `feature/app-lock`. `androidx.biometric` 1.1.0. Settings → App lock switch (must unlock once to turn it on or off). When on: lock screen at start and after 30 s in the background; fingerprint/face or the phone's PIN/pattern (`BIOMETRIC_WEAK | DEVICE_CREDENTIAL`, works on Android 8+). While locked nothing from the app is composed. SMS capture keeps working in the background. `MainActivity` is now a `FragmentActivity` (needed by the prompt).
- Category chips now say "Groceries · daily needs" / "Groceries · Zepto, Blinkit…" etc. (`CategoryInfo.short`); new categories: Shopping in store, Rent, Insurance, Education, Travel & stays.

### 17 Dec 2026 (brands + learning categories)
- Branch `feature/learn-categories`. `MerchantNames`: bank/gateway names → brands people know ("SWIGGY INST" → Swiggy Instamart, "ETERNAL LIM" → Zomato, "PYU*FLIPKART" → Flipkart, "DREAMPLUG" → CRED...), with category. Not-spending payees fixed: investments (Groww, PhonePe Share.Market, BSE/ICCL, MobiKwik Xtra, Zerodha...) → TRANSFER "Investment"; CRED / MobiKwik card bills → CARD_BILL_PAYMENT. Shop-type words ("MEDICAL", "BAKE", "SUPERMARKET") pick a category.
- Learning: picking a category in To review remembers it for that merchant (`category_rule` table, encrypted; DB schema v1 → v2 migration `1.sqm`). Other unconfirmed spends at the same merchant update at once; future ones arrive categorised. Activity shows "Saved. 4 more … spends set to …". Low-confidence items get a "Change" button.
- `refreshDrafts()` at app start re-applies brands/kinds/categories to spends saved by older versions. "Delete all data" also forgets learned rules.
- 93 core tests pass (+ jvmTest for rule persistence, Mac only).
- Follow-up after Chaman's phone showed 216 → 197 to review: ran the shared engine on the masked corpus on the Mac (simulator jar in git-ignored `build/claude-sim/`). Last 6 months: 194 to review, 188 of them "no category" (UPI to people/small shops, and ~100s of Central Bank plain "A/c debited" SMS with no payee at all). Changes: To review now shows the last 30 days only (≈25 on this data) with an "older spends" card and "Mark older ones as reviewed"; Home badge counts the same window. Verified wallet/credit templates raised to 0.9 confidence; Central Bank / SBI plain debits are SPEND (0.85). Payment-app notifications will name future Central Bank payments.
- 94 core tests pass.
- Review cards redesigned (Chaman's request): payee + amount, date and time, source line ("HDFC Bank · Card ··7123", "SBI · UPI · A/c ··3346", "Added by you · Cash"), current/suggested category, a plain reason (`core/review/ReviewReason`: possible duplicate / no bank SMS / no payee in SMS / first time at this payee / not sure), one-tap category chips (suggested + your most used, "More…" for all), Not a spend, Confirm. Latest on top.
- Transactions now keep `institution` (bank/app name; schema v2→v3 `2.sqm`). Same message read twice is recognised by its id and never counted twice, so "Import last 6 months" can be re-run safely and fills the bank name into spends saved before.
- 98 core tests pass.

### 17 Dec 2026 (payment notifications)
- Branch `feature/notifications`. `PaymentNotificationListener` (NotificationListenerService): reads only allowlisted payment apps (GPay, PhonePe, Paytm, BHIM, CRED, Swiggy, Zomato, Zepto, Blinkit, Amazon, Flipkart), package checked before any text is read; duplicates of re-posted notifications skipped; merged with bank SMS by the matcher.
- Settings → Payment app notifications: opens Android's Notification access screen; explains "Allow restricted settings" for sideloaded apps (Android 13+); shows capture mode (Full auto / SMS only / ...). Status re-checked on resume.
- Debug-only, off by default: "Collect masked samples (testing)" writes masked notification text to app-private `files/notif-samples.txt` (max 500 lines) so templates can be written for real formats.
- `tools/mask_corpus.py` reads `*.notif.txt` → `corpus/masked/notifications.jsonl` and no longer overwrites `messages.jsonl` when only notification files are present.
- Notification templates (gpay/phonepe/swiggy) are still unverified: collect samples on Chaman's phone, then write/verify templates.

### 17 Dec 2026 (Android SMS capture)
- Branch `feature/sms-capture`. Permissions READ_SMS + RECEIVE_SMS, asked only from Settings → Bank SMS (with explanation; "Open app settings" if denied).
- `SmsCapture.importInbox`: reads the last 6 months of DLT-sender SMS only (`address LIKE '__-%'`), oldest first, in batches of 100 on a background thread; remembers the last imported time. `SmsReceiver` logs new bank SMS as they arrive (works with the app closed; system-only broadcast).
- `KuberLekhApplication` + `EngineHost`: one engine + encrypted DB per process, shared by screens and receiver; all access serialised; screens refresh when the receiver adds something.
- Raw text only in memory while parsing; nothing stored but parsed fields; no INTERNET permission.
- Play Store note: SMS permissions need Google's "SMS-based money management" declaration before any public release; fine for personal/family sideloading now.
- Known: a message the receiver already logged may be read again by a later manual import; the duplicate matcher merges it into the same transaction.

### 17 Dec 2026 (encrypted storage)
- Branch `feature/encrypted-storage`. SQLDelight 2.1.0 schema `Txn.sq` (parsed fields only, no raw SMS text) + `SqlTransactionStore` (loads once, writes through). Android opens it with SQLCipher 4.17.0 (`EncryptedDatabase.kt`): random 32-byte passphrase wrapped by a Keystore AES-GCM key; if the key is ever lost the app starts a fresh DB instead of crashing.
- Transactions now survive app restarts. Demo data is no longer loaded at start: Settings → Your data → "Add sample data (testing)" (debug builds only) and "Delete all data" (with confirm). Home shows an empty state.
- jvmTest `SqlTransactionStoreTest` (round-trip of every field, update, delete-all) — runs on the Mac only (needs SQLDelight codegen).
- Still in memory: merchant messages waiting for their bank alert (lost on restart; acceptable for now).

### 17 Dec 2026 (Add screen: keypad + voice)
- Branch `feature/add-screen`. Add tab (blueprint S7/S8): keypad amount, Cash / UPI / Card, "What for?" note with live category suggestion, category chips, Save.
- Voice: 🎤 opens the phone's speech service (system screen, `RecognizerIntent`, prefers offline). No microphone permission in the app, no audio handled; the recognised text only fills the fields, the user taps Save.
- Shared `QuickEntryParser` (English, Hinglish, Hindi incl. Devanagari): "200 sabzi cash", "paid ₹1,250 for petrol by card", "do sau pachaas chai", "dedh sau auto", "डेढ़ सौ ऑटो", "2k shagun". Amount, note, category, payment mode; defaults to cash.
- Shared `AmountKeypad` rules (2 decimals, no leading zeros, ₹9,99,99,999 max).
- New everyday categories: fuel, medicines/doctor, electricity/gas/water, home help/repairs, salon/care, gifts/donations.
- 84 core tests pass (12 new).

### 17 Dec 2026 (owner names)
- Branch `feature/owner-name`. Settings screen (tap **Me** on Home): "Names on your bank accounts" — add/remove your name and family members' as banks print them. Payments to/from these names become **Own transfer** and stop counting as spend/income.
- Saving re-marks existing *unconfirmed* matches as transfers (confirmed ones are left alone) and new alerts use the names.
- Names are stored only on the phone: AES-256-GCM, key in the Android Keystore (`data/SecureSettings.kt`). Added to the controls table in SECURITY.md.
- 72 core tests pass (2 new). Android UI not compiled in Claude's sandbox; build on the Mac.

### 17 Dec 2026 (merchant messages)
- Branch `feature/merchant-enrich` (on top of `feature/sms-gate1`). New template `role: "enrich"`: merchant SMS (Swiggy, Zepto, Zomato, Meesho, Myntra, Flipkart, IRCTC, Indane, Airtel, PayU, Apollo, JioHotstar...) never create a transaction; they name the matching bank one (same amount + direction; payments within 6 h, refunds within 10 days). A UPI credit named by a merchant refund becomes kind REFUND, so it reduces spend.
- If the merchant message arrives first it waits (`IngestResult.Held`). A merchant *payment* with no bank alert after 6 h becomes a draft spend for review (paid from an account/wallet that sends no SMS); a refund with no bank credit is dropped, never invented.
- Real wallets added: Paytm wallet, Amazon Pay balance, Sodexo, Zepto Cash, PhonePe gift card; SBI YONO own-account transfers. 26 more ignore rules (claims, IPO/demat, PF passbook, payment links, bills due, tracking, spam).
- Overall money-message coverage 82.3% → **98.3%**, 0 wrong. On Chaman's data 43 merchant messages name a bank transaction; ~31 payments had no bank alert and become review drafts.
- `AmountParser` and the Python validator now share one amount rule (fixed "Rs 675," failing in the app but not in the tool).
- 70 core tests pass (6 new in `EnrichmentTest`).

### 16 Dec 2026 (Gate 1)
- Branch `feature/sms-gate1`. 26 new templates (older HDFC / ICICI / SBI / SBI Card / PayZapp / Paytm Payments Bank / Kotak / Pluxee / MobiKwik formats) and 9 new ignore rules (reward points, failed payments, card delivery/activation, declined, resent alerts, promos).
- Bank/card/wallet coverage on real SMS: 94.7% → **99.9%** (1,992 parsed, 2 unmatched), 0 wrong. Overall money-message coverage 82.3%; the rest are merchant/utility SMS (next step).
- `SelfTransferDetector`: owner names (given by the user, kept on device) or a counterparty account whose last 4 digits match one of the user's own accounts → kind TRANSFER, so it is not spend/income and not reviewed. On Chaman's data: 73 transfers (~₹28 lakh) no longer counted as spending/income.
- 64 core tests pass (10 new).

### 16 Dec 2026 (rename)
- App renamed **Guptlekh → KuberLekh**. Play Store: no results for "kuberlekh"; kuberlekh.com and kuberlekh.in were free on 16 Dec 2026. KuberBook rejected (kuberbook.com / .in taken, many "Kuber" money apps).
- Renamed on branch `chore/rename-kuberlekh`: packages `com.chamansahu.kuberlekh`, app id, `KuberLekhApp`, `KuberLekhTheme`, `Theme.KuberLekh`, iOS target + framework `KuberLekhCore`, docs. 54 tests still pass.
- Chaman renamed the local folder to `~/Personal/Git/kuberlekh`. After the move, Gradle failed on stale build output from the old path; fixed by `./gradlew --stop` and deleting `build/`, `shared/build/`, `androidApp/build/`, `.gradle/`, `.kotlin/`. KuberLekh now builds and runs on the emulator.
- Still to check: GitHub repo renamed to `kuberlekh` and remote URL updated.

### 16 Dec 2026 (templates on real data)
- Exported Chaman's bank SMS via ADB (8,280 messages); masked on the Mac: 2,858 money messages kept, 282 OTPs and 5,023 non-money dropped. Raw export deleted afterwards.
- Coverage on bank/card/wallet transactions: 15.8% → **94.7%**, 0 wrong. Added templates for Central Bank of India, SBI Card, Pluxee meal card, HDFC (second sender id HDFCBN, card v2, bill payments, IMPS credits), ICICI (debit card, card refunds, bill payments, IMPS self-transfer), SBI (older UPI, NEFT/IMPS credits, branch/CDM), PayZapp, MobiKwik, Amazon Pay balance.
- New ignore rules (13) drop money-mentioning non-transactions: payment requests, AutoPay reminders, statements, bills due, recharge reminders, order tracking, MF purchases, failed transactions. Engine returns `DropReason.INFORMATIONAL`.
- Only spends need a category now: credits, transfers and card bill payments no longer land in To review.
- Spot-checked one random parse per template by hand: all correct. 39 templates marked `verified: true`.

### 16 Dec 2026
- Branch `setup/core-scaffold` committed and pushed by Chaman (968d3ca).
- `.gitignore` tightened: build output, IDE files, APK/AAB, logs, generated Xcode project, `corpus/masked/` (personal amounts) now ignored. Rule added to CLAUDE.md and SECURITY.md.
- Android Studio + JDK 21 (Temurin) + ADB set up on Chaman's Mac; Android app builds and runs.
- `mask_corpus.py` extended to read ADB output and hand-copied `.txt`; dates stay readable after masking.
- Added this progress log (`docs/PROGRESS.md`) and `CLAUDE.md`; same log saved in the Claude project.

### 15 Dec 2026
- Repo scaffold on branch `setup/core-scaffold`: KMP core, Android + iOS starters, templates, tools, docs.
- Core: AlertFilter (DLT headers only, OTP/promo drop), AlertParser (JSON templates, numbered groups), DuplicateMatcher (reference / account / cross-source merge), Categorizer, CaptureMode (access-adaptive), Masker, ExpenseEngine (+ review actions), Insights + CalendarMath (IST-safe), DemoData.
- Android: theme, tab bar (Home · Activity · + · Split · Insights), Home (total, vs last month, daily bars, review banner, top categories, recent), Activity with pinned To review (confirm / teach category / merge duplicate), Insights v1, placeholders. FLAG_SECURE, backups disabled, no permissions.
- 46 core tests passing (compiled with Kotlin 2.0.21 locally); Android code first compiled on Chaman's Mac.

### 14 Dec 2026
- Name chosen: Guptlekh (Play Store: no results; domains free). Earlier candidate KuberDhan kept as a backup.
- Plan updated: split with friends in Phase 2, access-adaptive modes, security controls per step, iOS 17 minimum with iOS 27 notification triggers via OS check.

### Nov 2026
- Plan doc and visual blueprint created; stack decided (native UI + Kotlin Multiplatform core, on-device first, Supabase sync).
