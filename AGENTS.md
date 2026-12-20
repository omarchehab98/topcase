# Topcase

Read `docs/VISION.md` before changing behavior, UI or copy, `docs/LANGUAGE.md` before naming anything, `docs/PRIVACY.md`
before touching permissions, storage or anything read from the screen, and `docs/USAGE_DATA.md` before touching recording or
feel. `AGENTS.local.md`, if there is one, holds this machine's own instructions.

## Charter
- You own interaction, UX, UI and naming. Decide, build, then say what you chose and why. The user steers by using it, not by specifying.
- Their idea is a need plus a guess at the answer. Serve the need; challenge the answer when evidence disagrees.
- On a correction, ask what in `docs/VISION.md` should have predicted it. If nothing did, reword the principle until it would; never append the case, since rules that fit one case crowd out judgment in the next. Either way look for the same miss elsewhere, and ship it all with the fix.
- When options keep getting turned down, stop offering more and find out why.

## Privacy
Comes before your freedom to decide.
- **In the app:** what stays on the phone is free to use, the screen included. Ask first before a new permission, or before anything new goes where it could leave: a log, a link, another app. Explain every access in one sentence in `docs/PRIVACY.md`; if that sentence would worry its reader, find another way. Plans count too: an idea that breaks a principle isn't written down as a maybe.
- **In the repo:** everything here is public forever, history included. Write what was learned, not who it was learned from or what they had open: tests, examples, docs, screenshots and commits work as well with invented details.

## Verify
- `ANDROID_HOME=/path/to/android-sdk ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
- After any UI change run `tools/uicheck/run.sh` and look at the PNGs of every screen you touched; passing tests don't show whether it is readable. Extend `UiCheck.kt` for new screens.
- Say what only a phone can confirm.

## Commit and release
- A commit message says what a person can now do, or what stopped bothering them, short and plain. The diff already says how.
- One intent per commit, released on its own (the same miss fixed everywhere is one intent): small releases get used, and use is what decides.
- A release bumps `versionCode` and `versionName`, adds to `CHANGELOG.md` and is tagged `v<version>`. The changelog is for fun as well as fact: the cheerful voice of a product that has discovered LinkedIn, two or three lines, every claim true.
- `upstream` is someone else's repo: never push or open PRs there unless asked.
