# KuberLekh: Auto Expense Tracker

*Apna hisaab, apne paas.* Every rupee logged for you: UPI, cards, shopping apps and cash. You only confirm.

Android (Kotlin, Jetpack Compose) and iOS (Swift, SwiftUI) apps on one shared **Kotlin Multiplatform core**.
Raw messages never leave the phone.

## Repository layout

| Path | What it is |
| --- | --- |
| `shared/` | KMP core, written once: filter, parser, duplicate matcher, categorizer, access modes, masking, engine |
| `androidApp/` | Native Android app (Compose). Capture code (SMS, notifications) lands here in Phase 1 |
| `iosApp/` | Native iOS app (SwiftUI). Project is generated from `project.yml` with XcodeGen |
| `parser-templates/v1/templates.json` | Bank / UPI / app message formats, as data. Source of truth for the parser |
| `corpus/` | Test messages. `raw/` and `masked/` are git-ignored; only synthetic samples are committed |
| `tools/` | Python helpers: mask SMS exports, validate templates, regenerate bundled templates |
| `docs/` | Security rules and decisions |
| `backend/` | Sync backend (Phase 2) |

## Getting started

Requirements: Android Studio (latest stable), JDK 17+, Xcode 16+ (for iOS), Python 3.10+.

```bash
# Core tests on the JVM (fast, no emulator needed)
./gradlew :shared:jvmTest

# Android app on a device or emulator
./gradlew :androidApp:installDebug

# iOS app
brew install xcodegen
cd iosApp && xcodegen && open KuberLekh.xcodeproj
```

On first sync Android Studio may offer to upgrade AGP, Kotlin or Compose versions in
`gradle/libs.versions.toml`. Upgrade them together, then re-run `./gradlew :shared:jvmTest`.

## Working with parser templates

1. Edit `parser-templates/v1/templates.json`.
2. `python3 tools/gen_bundled_templates.py` (regenerates the Kotlin copy the apps ship with).
3. `python3 tools/validate_templates.py` (synthetic samples) and
   `python3 tools/validate_templates.py corpus/masked/messages.jsonl` (your masked real messages).
4. `./gradlew :shared:jvmTest`.

A template becomes `"verified": true` only after it parses real (masked) messages correctly.

## Building the real-message test set (week 1)

1. On each family Android phone, export the last ~3 months of SMS with *SMS Backup & Restore* (XML).
2. Copy the XML files into `corpus/raw/` (git-ignored; never commit them).
3. `python3 tools/mask_corpus.py` writes `corpus/masked/messages.jsonl`.
4. Delete the raw XML files once masked.
5. `python3 tools/validate_templates.py corpus/masked/messages.jsonl` lists which senders still need templates.

Gate 1: at least 95% of 500+ real money messages parsed correctly.

## Security

Read [docs/SECURITY.md](docs/SECURITY.md) before adding a permission, a dependency, a network call or a log line.
Keep this repository **private**.
