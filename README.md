# Topcase

**Your phone was always a computer.**

All it needs is a monitor and one cable. The tools are already in your pocket: Topcase is a Dock, a tiling window manager, a
searchable clipboard and dictation, in the phone you carry anyway.

<p align="center"><img src="docs/screenshot.png" width="280" alt="Topcase: a trackpad with two fingers glowing on it, above the Dock and its window buttons"></p>

Tap Slack in the Dock, press left. Tap GitHub, press right. Two windows side by side, and your hand never left the phone.

- **Dock.** Pin the applications you live in. The ones you opened last line up next to them.
- **Tiling.** Left, right or full screen in one press. Press again for a third or two thirds.
- **Clipboard history.** Up to 20 things you copied, the newest above the trackpad and the rest an arrow key away, with reverse search as in a terminal: type a bit of what you
  remember, and Enter pastes the latest match.
- **Dictation.** Say it instead of typing it. No field yet? The words wait in a draft for the next one you click.
- **Trackpad.** Tap to click, two fingers to right-click or scroll, tap, then hold or slide, to drag. Lift your finger, and the
  clipboard, reading mode, keyboard and microphone fan out around it.

## Why it has its own keyboard

A phone's usual keyboard is made for typing on the phone. With a monitor it gets in the way: it pops up over your windows or your
trackpad, the very things you are working with, and most have no Escape, Control or Tab.

Topcase's keyboard is part of the desk. It stays on the phone, under the trackpad, and types into whatever you clicked on the monitor.
It has the keys a computer needs, and one press turns it into the Dock and back. Leave Topcase and your usual
keyboard is back, untouched.

## The cable

You have probably used it already: it's the USB-C cable that connects a MacBook to a monitor, and most offices are full of
them. It's usually a thick one. The thin cable that came with your phone is most likely only for charging.

**Not sure? If it can put a laptop on the monitor, it's the right one.**

## Installation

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
decides what belongs, and the [scenarios](docs/SCENARIOS.md) it is tested on, then [architecture](ARCHITECTURE.md), [language](docs/LANGUAGE.md) and [usage data](docs/USAGE_DATA.md).
[AGENTS.md](AGENTS.md) is for coding agents, and not bad for people.

## Credits

**Vibecoded with [Claude](https://claude.com/claude-code).** Claude designed and wrote Topcase in conversation with
the person who uses it.

It began as a fork of [DeskPad](https://github.com/auxiliaryutils/deskpad-app) by auxiliaryutils. [MIT license](LICENSE).
Icons are Google's [Material Symbols](https://github.com/google/material-design-icons), Apache License 2.0.
