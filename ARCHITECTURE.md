# DeskPad — Architecture

This document explains how DeskPad is built, for contributors and the curious. For install/usage,
see [README.md](README.md). For where it is heading and why, see [docs/VISION.md](docs/VISION.md).

## The core idea

DeskPad runs as a normal foreground app on the phone while driving a **different display** — the
external monitor's Desktop-mode session. It needs a way to move a cursor, tap, drag, scroll, and
edit text on that other display without adb, root, or Shizuku.

The answer is an **`AccessibilityService`**. Once the user enables it in Settings, it can:

- **dispatch touch gestures to a specific display** — `GestureDescription.Builder.setDisplayId()`
  (API 30+), the mechanism behind tap / drag / scroll;
- **draw an overlay** on that display — a `TYPE_ACCESSIBILITY_OVERLAY` window renders the cursor;
- **read and edit on-screen nodes** — `getWindowsOnAllDisplays()` plus `AccessibilityNodeInfo`
  actions handle the keyboard, finding the field you clicked and setting its text.

This permission persists across reboots and needs no per-boot setup — the property that ruled out
the earlier Shizuku prototype.

## Layout: a pure core with a thin Android shell

The code splits along a hard boundary so the interesting logic is testable without a device.

```
com.example.deskpad
├── core/                     ← pure Kotlin. NO android.* imports. 109 JUnit tests.
│   ├── Gestures.kt           PadFrame, PadPhase, GestureAction, GestureConfig, GestureRecognizer
│   ├── GestureRecognizer     touch-frame stream → semantic GestureActions
│   ├── InputPipeline.kt      GestureAction → InputSink calls, gated by the lock
│   ├── InputSink.kt          the interface the pipeline drives (implemented by the Android layer)
│   ├── CursorController.kt   cursor position per display, clamped to bounds
│   ├── PointerCurve.kt       pointer gain by finger speed: precise when slow, far when fast
│   ├── ScrollTouch.kt        plans a two-finger scroll as one held touch
│   ├── LockController.kt     the freeze-all-input safety gate
│   ├── DisplayTargetResolver resolves which display is the external one
│   ├── KeyMapper.kt          character/modifier mapping helpers
│   ├── KeyPicker.kt          which key a touch meant; LetterOdds.kt has the odds
│   ├── ShiftState.kt         shift, caps lock and automatic capitals
│   ├── WindowPicker.kt       which window on the monitor the Dock moves
│   ├── DockApps.kt           which apps are on the Dock, and where the icons go
│   └── Geometry.kt           Point, Bounds
│
└── (Android layer)           ← the only place android.* lives
    ├── DeskPadA11yService.kt  the hub: owns the pipeline, tracks the display, does the keyboard
    ├── AccessibilityInputSink actually dispatches gestures (tap/drag/scroll) to the display
    ├── CursorOverlay.kt       the overlay window on the external display
    ├── CursorView.kt          draws the cursor
    ├── TouchpadView.kt        captures phone touches → PadFrames
    ├── LivingSurface.kt       the whole screen: who owns a touch, press feel, light
    ├── TouchGlow.kt           light under the fingers, colored by interaction
    ├── TopEdgeGuard.kt        overlay over the phone's status bar, so a swipe there isn't the shade
    ├── Look.kt                colors
    ├── KeySurface.kt          touches on the keys: fast typing, sliding, the space bar
    ├── DockPanel.kt           the Dock: apps, dragging them, window places
    ├── DockRow.kt             its icons, gliding into place
    ├── DockMenu.kt            what can be done with an icon, e.g. close the app
    ├── AppSelector.kt         all apps, full screen
    ├── AppCatalog.kt          the phone's apps and icons
    ├── DesktopWindows.kt      moves a window through its title bar's accessibility actions, or by dragging it
    ├── MainActivity.kt        UI: full-bleed trackpad, on-screen keyboard, lock button
    └── DeskPadIme.kt          a bundled IME (not on the main path; see "Keyboard")
```

Everything in `core/` is framework-free, so `./gradlew testDebugUnitTest` exercises the gesture
recognition, cursor math, lock gating, and pipeline routing with plain JUnit — no emulator, no
Robolectric. `tools/uicheck/run.sh` draws and taps through the screens separately.

## Data flow

One finger stroke on the phone becomes an action on the desktop through a short pipeline:

```
TouchpadView          GestureRecognizer        InputPipeline           AccessibilityInputSink
(MotionEvent)   ─▶    (PadFrame stream)   ─▶   (GestureAction)   ─▶    (dispatchGesture to displayId)
                       recognizes tap/                gated by                cursor overlay +
                       drag/scroll/click              LockController          touch gestures
```

1. **`TouchpadView`** turns each `MotionEvent` into a framework-free `PadFrame`
   (phase, pointer count, x, y, time).
2. **`GestureRecognizer`** consumes the frame stream and emits semantic `GestureAction`s:
   `Move`, `LeftClick`, `RightClick`, `Scroll`, `DragStart/DragMove/DragEnd`.
3. **`InputPipeline`** translates each action into `InputSink` calls, advancing the
   `CursorController` and **gating everything through `LockController`** (locked ⇒ no-op).
4. **`AccessibilityInputSink`** (the sink) performs the real work: it repositions the
   `CursorOverlay` and dispatches touch gestures to the external `displayId`.

The keyboard is a parallel path: `MainActivity`'s on-screen keys call methods on
`DeskPadA11yService`, which edits the clicked desktop field directly (see below).

## Threading

Everything runs on the **main thread**. Touch events and `DisplayManager` callbacks are delivered
there, and `AccessibilityService.dispatchGesture` expects to be called there, so `CursorController`
and the sink's gesture state are only ever touched from one thread — no locks. Gesture completion
callbacks (`GestureResultCallback`) also fire on the main thread, which is what lets the scroll and
drag state machines below stay lock-free.

## The load-bearing techniques

These are the non-obvious parts that make DeskPad work on a second display. Each was validated
against a logging test surface on a real secondary display.

### Keyboard: typing into the field

Typing goes through the accessibility input connection (Android 13+) once the clicked field has focus. It types at
the real caret and leaves mentions and formatting alone. The first time in each app, the service checks that the
text arrived, and otherwise rewrites it the older way and keeps to that for the app. The older way also covers the
moment after a click, dictation, and fields that never get focus:

- The field is located by the **coordinates of your last click**: `getWindowsOnAllDisplays()`
  (not `getWindows()`, which only sees the default display) → the deepest node whose
  `getBoundsInScreen()` contains the point and which `isEditable`.
- Text is written with `ACTION_SET_TEXT` + `ACTION_SET_SELECTION`. Because `SET_TEXT` is
  asynchronous, re-reading the node every keystroke drops characters, so the service keeps a local
  `StringBuilder` mirror of the field's text, synced when you click the field.
- `KeySurface` takes every touch on the keys and asks `KeyPicker` which key was meant: the nearest one, aiming a
  little higher than the touch, with borders between letters moved by up to a fifth of a key towards the likelier
  letter (`LetterOdds`, from `tools/letter_odds.py`). The odds apply only in fields that ask for sentence capitals.
- On-screen keys are `Button`s (they never take input focus), so clicking them doesn't steal the
  desktop field's selection. The keyboard layout mirrors Gboard (letters / `?123` / `=\<` pages).

### Who has input focus, and when Gboard shows

One window across all displays has input focus, and Gboard shows only for it. When a click moves focus
to the desktop, `MainActivity` sets `FLAG_NOT_FOCUSABLE` on itself so trackpad touches don't take focus
back and close Gboard. The flag is cleared when the activity pauses, the display goes away, or phone
system UI takes focus, since key events sent to an app with no focusable window cause an ANR. While the
in-app keyboard is showing, or the user has switched Gboard off, `SoftKeyboardController` is set to `SHOW_MODE_HIDDEN`, otherwise `AUTO`.

### Real key events

ESC, TAB, arrows and CTRL/ALT combos can't be expressed as text edits. They go through the accessibility
input connection (`flagInputMethodEditor`, API 33+), which sends `KeyEvent`s to the focused editor.
Plain arrows fall back to `GLOBAL_ACTION_DPAD_*` outside a text field. Afterwards the text mirror is
marked stale and typing follows input focus instead of the last click, since TAB can move it.

### Dictation

`Dictation` wraps `SpeechRecognizer`; `DictationSpan` (core) replaces each partial guess with the next,
written through the same `ACTION_SET_TEXT` path as the keys. Text typed in Gboard is re-read first so it
isn't overwritten. With no field to write to, words go to `DictationBuffer` and are flushed after the next
click that focuses one.

### Enter that actually submits

`ACTION_IME_ENTER` returns `true` even on an unfocused field while doing nothing — a false positive.
So Enter uses two paths (validated with an editor-action test field):

1. If a **Send/Search/Go button sits on the field's row** (chat, search), click it — reliable and
   needs no focus.
2. Otherwise (e.g. a browser address bar) **request `ACTION_FOCUS`, wait for the IME to bind, then
   fire the editor action.** Desktop mode's per-display focus lets the field focus and deliver its
   real Go/Search/Send action.

### Live drag via continued gestures

Dispatching a drag as a single stroke on release makes the dragged item lurch at the end. Instead
the sink uses a **continued gesture**: an initial `StrokeDescription(..., willContinue = true)`
presses down and stays down; each `continueStroke()` (which must start exactly where the previous
ended) moves toward the current finger position; exactly one segment is in flight at a time (the
next is dispatched from the previous one's completion callback); a held-still finger gets a
zero-drift hold segment to keep the touch alive; release dispatches a final `willContinue = false`
segment. The result is a touch that tracks the finger in real time.

### Scroll as one held touch

Like a drag, a scroll is a continued gesture, so content follows the fingers and stops when they do. `ScrollTouch`
plans it one piece at a time. A string of separate swipes doesn't work: the app coasts on after each one, and a slow
scroll went up to three times too far. The touch rests 110 ms before lifting for the same reason, and starts away
from a screen edge it couldn't move past, because a touch that doesn't move is a tap.

When the fingers lift while still moving, `GestureRecognizer` emits a `Fling` with their speed. Queued scrolling is
dropped and the held touch leaves at that speed, so the app's own momentum takes over. `FlingBooster` makes short
flicks gentler, long ones stronger, and speeds up repeated flicks in the same direction.

Two fingers landing while content coasts (`coastMs`) catch it: a touch goes down under the pointer, which stops it.
If they lift without scrolling on, the touch first moves a little there and back, because an app that had already
stopped would take a still touch for a tap.

### Usage recording

`UsageRecorder` is off until the user turns it on. It formats on the main thread and writes on its own thread.
As a gesture begins it notes the elements on the monitor (at most once a second, with limits on count and time),
so a later click can be matched to what was aimed at. `core/UsageStore` splits and caps the files, and
`ShareProvider` serves only the exported zip.

### The cursor

There is no OS mouse pointer on the desktop, so DeskPad draws its own. `CursorOverlay` attaches a
`TYPE_ACCESSIBILITY_OVERLAY` window to the external display (via `createDisplayContext`) and
`CursorView` paints the pointer. This needs no "draw over other apps" permission. `CursorController`
keeps the position and must **preserve it across display changes** (don't re-center on every
`onDisplayChanged`).

## Safety: the lock

`LockController` is a single boolean gate that `InputPipeline` checks before dispatching anything;
the keyboard methods check it too. When locked, no gesture or keystroke reaches the desktop, and
`MainActivity` covers the screen with a black lock screen. Unlock is a deliberate **press-and-hold** so an accidental
tap can't re-enable input.

## About `DeskPadIme`

The repo includes a small `InputMethodService`. It is **not** on the main typing path — typing goes
through the accessibility service as described above, so users don't enable a keyboard. The IME is
kept as a fallback/experiment for a future path (an IME bound to the desktop field could send real
key events); it is inert unless explicitly selected as the system keyboard.

## Permissions summary

- **AccessibilityService** — the only meaningful permission; scoped to `canPerformGestures`,
  `canRetrieveWindowContent`, and `flagRetrieveInteractiveWindows`, observing **no** accessibility
  events except scrolling while the user records usage.
- **RECORD_AUDIO** — requested the first time the mic button is used.
- **No** internet, foreground service, notifications, `SYSTEM_ALERT_WINDOW`, root, or Shizuku.
- The service and IME exports are gated by their system-only `BIND_*` signature permissions.
