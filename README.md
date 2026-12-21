# Topcase

**Your phone was always a computer.**

Connect it to a monitor with a USB-C cable, and Topcase turns the phone into the trackpad and keyboard. I use it at the office, at home and when I travel, so my laptop can stay in a drawer.

Most of my work now is telling Claude what to do and checking what comes back. I dictate a prompt, put the pull request next to Slack, and answer messages while it runs. That takes a big screen and a microphone more than it takes a laptop.

## What you can do

- **Point and click.** The phone's screen is a trackpad: tap to click, two fingers to scroll or right-click.
- **Type.** The keyboard stays on the phone and has Escape, Control, Tab and arrows. It types into whatever you clicked on the monitor.
- **Talk.** Dictate into any text field. If you haven't picked one yet, the words wait in a draft.
- **Put windows side by side.** Tap Slack in the Dock and press left, then GitHub and press right.
- **Paste something from earlier.** Topcase keeps the last 20 things you copied, and you can search them.

## What you need

- **A phone with Android desktop mode.** I use a Pixel. Google's desktop mode starts with the Pixel 8. Other brands are untested, so [tell me](https://github.com/omarchehab98/topcase/issues) if yours works.
- **A cable that carries video.** The thin one that came with your phone is probably only for charging. If a cable can put a laptop on the monitor, it's the right one.

## Install

1. Download the APK from [Releases](https://github.com/omarchehab98/topcase/releases) and open it. The first release is still being tested; until it is there, [build it yourself](#build-and-contribute).
2. Open Topcase and tap **Tap to turn on**. It tells you what the accessibility permission is for, then takes you to Android's settings to turn it on.
3. Connect the monitor and choose **Desktop** on the phone.

## Can you trust it?

Topcase clicks and types through Android's accessibility permission, which also lets it see what is on your screens. You should be careful with any app that asks for that.

- It clicks and types only when you use the phone, and looks at the screen only while Topcase is open.
- It has no internet permission, so Android won't let it send anything.
- Dictation uses Android's on-device recognizer. If your phone doesn't have one, there is no dictation.
- What you type, say or copy is kept in memory and never saved.
- The code was written with [Claude](https://claude.com/claude-code). It is all here, with its tests, and [PRIVACY.md](docs/PRIVACY.md) lists everything Topcase can see and why.

## Build and contribute

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:assembleDebug   # JDK 17 or newer
tools/uicheck/run.sh                                  # draws every screen, no phone needed
tools/e2e/up.sh && tools/e2e/desk.py check            # an emulator with a monitor, a Bluetooth keyboard and a mouse
```

[Bug reports and ideas](https://github.com/omarchehab98/topcase/issues) help as much as code. To change something, start with the [vision](docs/VISION.md) and the [architecture](ARCHITECTURE.md).

## Credits

Topcase began as a fork of [DeskPad](https://github.com/auxiliaryutils/deskpad-app) by auxiliaryutils. [MIT license](LICENSE). Icons are Google's [Material Symbols](https://github.com/google/material-design-icons), Apache License 2.0.
