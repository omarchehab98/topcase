# Topcase

Personal app, grown from DeskPad.

- Name things as in `docs/LANGUAGE.md`.
- Read `docs/VISION.md` before changing behavior or UI, and `docs/USAGE_DATA.md` before touching recording or pointer/scroll feel.
- UI/UX decisions are yours: the user delegated them. Decide, build, then say what you chose and why. Default to removing.
- Ask first for: the INTERNET permission, recording any text (crash logs included), or sending anything off the phone.

## Verify
- `ANDROID_HOME=/path/to/android-sdk ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
- After any UI change run `tools/uicheck/run.sh` and look at the PNGs of every screen you touched, portrait and landscape: unit tests passed while the lock screen was unreadable. Extend `UiCheck.kt` for new screens.

## Ship
- `upstream` is someone else's repo: never push or open PRs there unless asked.
