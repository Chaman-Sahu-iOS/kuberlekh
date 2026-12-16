# Instructions for Claude working in this repo

1. **Start every session by reading `docs/PROGRESS.md`.** It has the current status, next steps and open items.
2. **End every session by updating `docs/PROGRESS.md`:** move finished items, add a dated log entry (newest first), refresh "Next steps".
3. Follow `docs/SECURITY.md` at every step. No new permission, dependency, network call or log line without checking it.
4. All money logic lives in `shared/` (Kotlin Multiplatform) and gets a test in `shared/src/commonTest`. Native code only captures raw text and draws screens.
5. Amounts are integer paise (`Money`). Common code must not use JVM-only APIs (`Math.*`, `java.*`, `String.format`).
6. Parser templates are data in `parser-templates/v1/templates.json`; after editing run `python3 tools/gen_bundled_templates.py` and `python3 tools/validate_templates.py`.
7. Never commit anything from `corpus/raw/`. Real messages are masked with `tools/mask_corpus.py` first.
8. Commit on a feature branch, never directly on `main`.
9. Anything not needed in Git (build output, IDE files, generated projects, logs, personal data, secrets) goes in `.gitignore` before it can be committed.

Tests: `./gradlew :shared:jvmTest` · App: `./gradlew :androidApp:installDebug`
Plan: https://claude.ai/artifact/XE87GbJaZ7rNeK9ruy6GnQ · Blueprint: https://claude.ai/artifact/PhTDtfkLN62K6aKwxKiicN
