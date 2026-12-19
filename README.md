# Topcase

**Your phone was always a computer.**

All it needs is a monitor and one cable. Topcase turns the phone itself into the trackpad and keyboard, so there is no
mouse to find and no laptop to carry.

<p align="center"><img src="docs/screenshot.png" width="280" alt="Topcase: a trackpad above a keyboard"></p>

- **Trackpad.** Tap to click, two fingers to right-click or scroll, tap and slide to drag.
- **Keyboard.** Types into the field you clicked, with Escape, Control, arrows and a clipboard.
- **Dock.** Opens applications on the monitor and puts windows left, right or full screen.
- **Dictation.** Speak instead of typing.

Rest a finger on the trackpad and the Dock, keyboard and microphone fan out around it.

## The cable

You have probably used it already: it's the USB-C cable that connects a MacBook to a monitor, and most offices are full of
them. It's usually a thick one. The thin cable that came with your phone is most likely only for charging.

**Not sure? If it can put a laptop on the monitor, it's the right one.**

## Start

You need an Android phone with desktop mode, such as a recent Pixel.

1. Install Topcase, open it, tap **Tap to turn on** and turn it on under Accessibility. That is how it clicks and types.
2. Plug the phone into the monitor and choose **Desktop**.

## Private

No internet permission. What you type or say is not saved. Recording how you use the trackpad is off until you turn it
on, holds no text, and stays on the phone unless you share it. Dictation uses Android's speech service,
which may use the network.

## Build

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

[Vision](docs/VISION.md) · [Language](docs/LANGUAGE.md) · [Architecture](ARCHITECTURE.md) · [Usage data](docs/USAGE_DATA.md)

## Credits

**Vibecoded with [Claude](https://claude.com/claude-code).** Claude designed and wrote Topcase in conversation with
its owner.

It began as a fork of [DeskPad](https://github.com/auxiliaryutils/deskpad-app) by auxiliaryutils. [MIT license](LICENSE).
Icons are Google's [Material Symbols](https://github.com/google/material-design-icons), Apache License 2.0.
