# KuberLekh: progress log

**Read this first when resuming in a new chat.** It says what is done, what is in progress and exactly where to start.
Update it at the end of every working session (newest entry on top of the log).

- App: **KuberLekh: Auto Expense Tracker**, tagline *Apna hisaab, apne paas*
- Repo: `~/Personal/Git/kuberlekh` → GitHub `Chaman-Sahu-iOS/kuberlekh` (keep **private**)
- Bundle / application id: `com.chamansahu.kuberlekh`
- Plan doc (product + technical plan): https://claude.ai/artifact/XE87GbJaZ7rNeK9ruy6GnQ
- Visual blueprint (screens, flows, data flow, security): https://claude.ai/artifact/PhTDtfkLN62K6aKwxKiicN
- Security rules: `docs/SECURITY.md` · Decisions: `docs/DECISIONS.md`

## Where we are

**Phase 0 (foundations), week 1.** Core engine, templates, tools and the Android shell exist. Templates now checked against Chaman's real SMS: **94.7%** of bank/card/wallet transaction messages parsed, 0 wrong (Gate 1 target 95%).

| Area | Status |
| --- | --- |
| Shared KMP core (filter, parser, matcher, categorizer, modes, masking, insights, demo data, ignore rules) | Done, 54 tests passing |
| Parser templates (`parser-templates/v1/templates.json`) | 46 templates (39 verified on real SMS) + 13 ignore rules for non-transactions |
| Corpus tools (`tools/mask_corpus.py`, `validate_templates.py`, `gen_bundled_templates.py`) | Done; mask reads `.xml`, `.adb.txt`, `.txt` |
| Android app shell (tabs, Home, Activity + To review, Insights v1, Split + Add placeholders) | Built on Chaman's Mac, running on emulator |
| iOS app | Starter only (`iosApp/project.yml` + SwiftUI demo screen); not built yet |
| Encrypted storage (SQLDelight + SQLCipher) | Not started (week-1 spike) |
| Real capture (SMS receiver, notification listener, Shortcuts) | Not started (Phase 1) |
| Backend / sync / split | Not started (Phase 2) |

## Next steps (in order)

1. **Chaman:** commit the `.gitignore` tightening (staged), open a PR from `setup/core-scaffold` to `main`.
2. **Chaman:** commit the template work (staged). Export SMS from other family phones the same way when possible; send the bank / card / UPI app list per family member.
3. **Claude:** close the last ~5% to pass Gate 1: self-transfer detection (own name / own accounts → TRANSFER), merchant aliases (BUNDL TECHNOLOGIES → Swiggy, DREAMPLUG → CRED, etc.), remaining small formats.
4. **Claude:** Add screen: keypad quick add + voice capture (blueprint S7, S8).
5. **Claude:** 2-day storage spike: SQLDelight + SQLCipher on Android and iOS (fallback: iOS Data Protection).
6. Then Phase 1 capture: Android SMS receiver + 6-month backfill, NotificationListenerService, access-mode onboarding (S2).

## Open items / blockers

- **Chaman (reminder set for 19 Dec):** buy kuberlekh.com + kuberlekh.in; run IP India trademark search for classes 9 and 36 (Kuber Accounting exists).
- Git identity is not configured in Claude's sandbox, so Claude stages but Chaman commits from his Mac.
- Masked corpus (`corpus/masked/messages.jsonl`) stays only on the Mac (git-ignored); it still contains counterparty names and amounts.
- AGP/Kotlin versions pinned to mid-2025 (`gradle/libs.versions.toml`); Android Studio may suggest upgrades. Upgrade together, then re-run tests.
- App Store name reservation needs the paid Apple Developer Program (₹8,700/yr); deferred to iOS phase (~week 9). Domains kuberlekh.in / .app / .com were free on 15 Dec 2026; consider buying. IP India trademark search still to do (needs OTP login).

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
```

Working rules: security at every step (`docs/SECURITY.md`); no permission before its feature; all money logic in `shared/` (never in UI code); amounts are integer paise; templates are JSON data, regenerate the Kotlin copy with `tools/gen_bundled_templates.py` after edits.

## Log (newest first)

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
