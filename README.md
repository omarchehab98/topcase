# DeskPad

**Use your phone as a trackpad and keyboard for an external monitor.**

When you connect your Pixel to a monitor over USB-C and switch it to **Desktop mode**, you get a
real desktop — but no built-in way to point and click without carrying a mouse and keyboard. DeskPad
turns the phone's own screen into a **trackpad** (with a cursor drawn on the monitor) and an
**on-screen keyboard** that types into whatever field you click on the desktop.

Where it is heading: [docs/VISION.md](docs/VISION.md).

No mouse, no dongle, no PC, no developer setup. You enable it once and it just works.

> **Status:** tested and working on a Pixel 9 Pro Fold — trackpad, cursor, drag, two-finger scroll,
> keyboard typing, Enter-to-send, and lock/unlock are all confirmed on real hardware.

<p align="center">
  <img src="docs/screenshot.png" width="760"
       alt="DeskPad on a phone — left: connected and ready with the on-screen keyboard; right: locked so no input reaches the desktop">
</p>

<p align="center"><sub>Left: connected (“Ready · display 3”) with the Gboard-style keyboard. Right: locked — no input reaches the desktop until you hold to unlock.</sub></p>

---

## What you need

- An Android phone that supports **Desktop mode** on an external display (e.g. Pixel 9 Pro Fold on
  current Android; requires Android 11 / API 30 or newer).
- A USB-C **DisplayPort** cable and a monitor (or a USB-C hub with HDMI).
- The DeskPad app (`DeskPad-release.apk`).

That's it. **You do not need adb, a rooted phone, Shizuku, or a computer.**

---

## Install

1. Copy `DeskPad-release.apk` to your phone and tap it to install.
   (You may need to allow "Install unknown apps" for your file manager the first time.)
2. Open **DeskPad**.

---

## One-time setup (about 20 seconds)

DeskPad needs one permission: an **Accessibility** service. This is what lets it move a cursor and
tap on the external display.

1. Open DeskPad and **tap the status bar at the top** (it says "Tap here to enable DeskPad in
   Accessibility").
2. In the Accessibility list, choose **DeskPad** and turn it **On**. Confirm the prompt.
3. Return to DeskPad. The dot at the top turns green when it's ready.

You only do this once. The permission **survives reboots** — you never have to set it up again.

There is **no keyboard to enable** — DeskPad types through the same accessibility permission, so once
the service is on, both the trackpad and keyboard work.

---

## Everyday use

1. Connect your phone to the monitor over USB-C and choose **Desktop** when prompted.
2. Open DeskPad. The top bar should read **Ready**.
3. The whole phone screen is now your trackpad. A cursor appears on the monitor.

### Trackpad gestures

| Gesture on the phone | What happens on the desktop |
|----------------------|-----------------------------|
| Slide one finger | Move the cursor |
| Tap | Left click |
| Two-finger tap | Right click |
| Two-finger slide | Scroll |
| Two-finger flick | Fling; flick again to go faster |
| Two fingers down while it coasts | Stop it there, with the pointer over it |
| Tap, then press again and slide | **Grab and drag** (move a window, select text, drag a file) |

Swiping down from the top of the phone doesn't open its notifications while DeskPad is open.

A soft light under your fingers shows what DeskPad made of the touch: gray for moving, blue for a click, purple
for a right click, teal for scrolling, amber for dragging.

**Notifications** in the menu pulls down the monitor's notifications.

The drag follows your finger live — press, then keep sliding, and lift to drop.

### Dock

Tap the keyboard icon until the Dock shows.

- **Apps:** tap one to open it on the monitor, or to bring its window to the front. Up to six are pinned; to the
  right of the line are the others you opened last.
- **Actions:** hold an icon and let go for its menu: close the app, or keep it in the Dock or remove it.
- **Arrange:** hold an icon and keep moving to drag it. Move it along the Dock, drop a recent app among the pinned ones to pin it, or
  drag an icon off the Dock to remove it.
- **All apps:** **Apps** in the menu, or an empty place on the Dock. Tap an app to open it, or hold it and drag it down onto the Dock.
- **Windows:** the bottom row puts the monitor's front window on the left half, full screen or the right half.
  Full screen again restores its size.

### Keyboard

1. Tap the **keyboard icon** in the top bar until the DeskPad keyboard shows. Each tap moves to the next of
   three modes: system keyboard (Gboard), Dock, DeskPad keyboard. DeskPad remembers the last one.
2. **Click the text field you want on the desktop first** (with the trackpad) — that's where your
   typing goes.
3. Type. The layout is the familiar Gboard-style keyboard:
   - A number row and letters, with **Shift** and a **?123** symbols page (and a further **=\<** page).
     Hold a letter for the symbol in its corner.
   - Near misses count: a touch between keys goes to the nearest, and in messages the likelier letter gets a
     little more room. Slide to another key before lifting to correct a press.
   - **Shift** twice quickly for caps lock. New sentences start with a capital where the field asks for it.
   - **Backspace** (hold to keep deleting, then by whole words in messages), **Space**, and **Enter**.
   - Slide along **Space** to move the caret. Two quick spaces after a word end the sentence.
   - Termux-style extra keys: ESC, TAB, HOME, END, PGUP, PGDN and arrows. **CTRL** and **ALT** apply to
     the next key you press. These need Android 13 or newer and a focused field on the monitor.
   - Each key gives a little pop-up preview and a haptic tap as you press it.

In system keyboard mode, Gboard works normally on the monitor and using the trackpad doesn't dismiss it.
In the other two it stays hidden while DeskPad is open.

**Clipboard:** the clipboard button above the keys has **Copy**, **Cut**, **Paste** and **Select all**, and shows text
you copied or cut through DeskPad. Tap an
item to paste it, or hold it to remove it. Android doesn't let DeskPad see what other apps copy. The list
is kept in memory only.

**Dictation:** click a desktop text field, then tap the **mic** and speak. Tap it
again to stop; it also stops on silence, or when you click or type.
With no text field focused, your words collect in a preview under the top bar. Click a field to insert
them, or tap stop to clear them.

**Enter actually sends.** In a chat box it presses Send; in a browser address bar or a search box it
submits (Go / Search) — just like a real keyboard's Enter.

### Lock (so nothing happens by accident)

Tap the **menu** in the top bar, then **Lock trackpad**. The phone goes dark and nothing you touch reaches
the desktop, so you can set it down. To unlock, press and **hold** the padlock until its ring fills.

---

## Troubleshooting

- **Top bar says "connect a display (Desktop mode)"** — make sure the monitor is plugged in and you
  chose **Desktop** (not screen mirroring). When it's working the bar shows "Ready · display …".
- **Typing doesn't appear** — click the desktop text field with the trackpad *first*, then type.
  DeskPad types into the field you last clicked.
- **The status dot is orange / "Tap here to enable"** — the accessibility service was turned off
  (some battery optimizers do this). Tap the status bar and turn DeskPad back on.
- **Cursor feels too fast or too slow / scroll too coarse** — these are tunable; see the developer
  notes below.

---

### Usage recording (off by default)

**Menu → Record usage** logs how you use the trackpad, so it can be tuned: finger positions, cursor
movement, clicks and scrolls, the names of the apps on the monitor, and the position and type of their
buttons, fields and lists. A red dot blinks in the top bar and the menu while it is on. It never records typed or dictated text, the clipboard, on-screen words or window
titles. Logs stay in the app's private storage, up to about 200 MB, oldest removed first. **Share logs** hands
a zip to an app you pick; **Delete logs** removes them. The format is described in `UsageRecorder.kt`.

---

## Is it safe? (privacy & permissions)

DeskPad is deliberately minimal:

- **No internet permission** — DeskPad itself can't send anything anywhere.
- **Microphone** is used only while dictating. Speech goes to the phone's on-device recognizer, or to
  its default speech service (which may use the network) if on-device doesn't support your language.
- **No "Display over other apps," no background service, no notifications, no root.**
- Its main permission (Accessibility) is scoped to exactly what it needs: dispatching taps to
  the external display and reading/writing the text field you're typing into. It watches **no**
  accessibility events, except scrolling while you record usage.
- The cursor is drawn using an accessibility overlay, so it needs no extra "draw over apps"
  permission.

---

## For developers

Project layout: a framework-free `core/` package (pure Kotlin gesture/pipeline/cursor logic, covered
by **109 JUnit unit tests**) with a thin Android layer on top — an `AccessibilityService` that
dispatches gestures and draws the cursor, and an Activity hosting the trackpad + on-screen keyboard.
No third-party runtime dependencies.

```bash
export ANDROID_HOME=/path/to/android-sdk

./gradlew :app:testDebugUnitTest    # run the core unit tests
./gradlew :app:assembleDebug        # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # signed release (needs keystore.properties, see below)
```

**Signing:** release signing is loaded from a `keystore.properties` file at the repo root, which is
**gitignored** and not part of this repository. Copy `keystore.properties.example` to
`keystore.properties` and fill in your keystore path and passwords to produce signed release builds.
Without it, debug builds and an unsigned release still build fine.

**Tuning:** pointer curve, scroll gain, and drag/tap timings are constants in
`PointerCurve`, `InputPipeline`, `Fling` and `Gestures`. `tools/replay.py` shows their effect on a usage log.

**Design:** see [ARCHITECTURE.md](ARCHITECTURE.md) for how it all fits together — the pure `core/`
pipeline, the accessibility techniques (coordinate-based typing, send-on-Enter, live drag), and the
threading model.

---

## License

Released under the [MIT License](LICENSE) — free to use, modify, and distribute. Icons are Google's
[Material Symbols](https://github.com/google/material-design-icons), under the Apache License 2.0.

*DeskPad is a self-authored app (version 0.2). minSdk 30 · compileSdk 35 · Kotlin.*
