# Topcase

**Your phone was always a computer.**

All it needs is a monitor and one cable. Topcase turns the phone itself into the trackpad and keyboard, so there is no
mouse to find and no laptop to carry.

<p align="center"><img src="docs/screenshot.png" width="280" alt="Topcase: a trackpad with two fingers glowing on it, above the Dock and its window buttons"></p>

- **Trackpad.** Tap to click, two fingers to right-click or scroll, tap and slide to drag.
- **Keyboard.** Types into the field you clicked, with Escape, Control, arrows and a clipboard.
- **Dock.** Opens applications on the monitor and puts windows left, right or full screen.
- **Dictation.** Speak instead of typing.

Lift your finger after moving the pointer, and four buttons fan out around it: the clipboard, scrolling with one finger for
reading, the keyboard or the Dock, and the microphone.

## The cable

You have probably used it already: it's the USB-C cable that connects a MacBook to a monitor, and most offices are full of
them. It's usually a thick one. The thin cable that came with your phone is most likely only for charging.

**Not sure? If it can put a laptop on the monitor, it's the right one.**

## Start

You need an Android phone with desktop mode, such as a recent Pixel.

1. Install Topcase, open it, tap **Tap to turn on** and turn it on under Accessibility. That is how it clicks and types.
2. Plug the phone into the monitor and choose **Desktop**.

## Private

Topcase has no internet permission, so it can't send anything anywhere. What you type, say or copy is never stored.
Dictation happens on the phone, or not at all.
To click and type on the monitor it needs Android's accessibility permission, which is a lot of trust:
[here is exactly what it sees and keeps](docs/PRIVACY.md), and the code to check it.

## Build and contribute

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:assembleDebug   # JDK 17 or newer
tools/uicheck/run.sh                                  # draws every screen, no phone needed
```

[Feedback and ideas](https://github.com/omarchehab98/topcase/issues) are as welcome as code. Start with the [vision](docs/VISION.md), which
decides what belongs, then [architecture](ARCHITECTURE.md), [language](docs/LANGUAGE.md) and [usage data](docs/USAGE_DATA.md).
[AGENTS.md](AGENTS.md) is for coding agents, and not bad for people.

## Credits

**Vibecoded with [Claude](https://claude.com/claude-code).** Claude designed and wrote Topcase in conversation with
the person who uses it.

It began as a fork of [DeskPad](https://github.com/auxiliaryutils/deskpad-app) by auxiliaryutils. [MIT license](LICENSE).
Icons are Google's [Material Symbols](https://github.com/google/material-design-icons), Apache License 2.0.
