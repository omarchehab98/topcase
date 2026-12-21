# Topcase — Architecture

This document explains how Topcase is built, for contributors and the curious. For install/usage,
see [README.md](README.md). For where it is heading and why, see [docs/VISION.md](docs/VISION.md).

## The core idea

Topcase runs as a normal foreground app on the phone while driving a **different display** — the
monitor's Desktop-mode session. It needs a way to move a pointer, tap, drag, scroll, and
edit text on that other display without root or a computer.

The answer is an **`AccessibilityService`**. Once the user enables it in Settings, it can:

- **dispatch touch gestures to a specific display** — `GestureDescription.Builder.setDisplayId()`
  (API 30+), the mechanism behind tap / drag / scroll;
- **draw an overlay** on that display — a `TYPE_ACCESSIBILITY_OVERLAY` window renders the pointer;
- **read and edit on-screen nodes** — `getWindowsOnAllDisplays()` plus `AccessibilityNodeInfo`
  actions handle the keyboard, finding the field you clicked and setting its text.

This permission persists across reboots and needs no per-boot setup.

## Layout: a pure core with a thin Android shell

The code splits along a hard boundary so the interesting logic is testable without a device.

```
com.omarchehab.topcase
├── core/                     ← pure Kotlin. NO android.* imports. JUnit tests.
│   ├── Screen.kt             what the phone shows and what each press makes of it: panel, reader mode, open list, the row
│   ├── Gear.kt               what a keyboard or a mouse beside the phone brings up and takes off it
│   ├── Gestures.kt           PadFrame, PadPhase, GestureAction, GestureConfig, GestureRecognizer
│   ├── GestureRecognizer     touch-frame stream → semantic GestureActions
│   ├── InputPipeline.kt      GestureAction → InputSink calls
│   ├── InputSink.kt          the interface the pipeline drives (implemented by the Android layer)
│   ├── PointerController.kt   pointer position per display, clamped to bounds
│   ├── PointerCurve.kt       pointer gain by finger speed: precise when slow, far when fast
│   ├── ScrollTouch.kt        plans a two-finger scroll as one held touch
│   ├── MonitorPicker.kt      which display is the monitor
│   ├── KeyMapper.kt          character/modifier mapping helpers
│   ├── KeyPicker.kt          which key a touch meant; WordOdds.kt and LetterOdds.kt have the odds
│   ├── KeyRoute.kt           what each key does: in a field, in the draft, or on the monitor without either
│   ├── RealKey.kt            a real keyboard's key, as the same key on Topcase's
│   ├── Draft.kt              text waiting on the phone for a field
│   ├── ShiftState.kt         shift, caps lock and automatic capitals
│   ├── WindowPicker.kt       which window on the monitor the Dock moves
│   ├── Tiling.kt             the next width for a window button, from where the window is
│   ├── OpenApps.kt           which apps have a window there, covered ones included
│   ├── FanLayout.kt          where the buttons of the fan go, for any number of them
│   ├── ScrollPicker.kt       where one finger scrolls in reader mode
│   ├── AppSearch.kt          finds apps by name and by what they are for, best first
│   ├── AppPurpose.kt         what apps are for, in the words people type
│   ├── AppUse.kt             which apps are opened most, and for what
│   ├── Typo.kt               how far a slipped finger is from a word
│   ├── Ripple.kt             springs that turn one after another, in a wave from the finger
│   ├── Pieces.kt             which part of the Dock each key is cut from
│   ├── DockApps.kt           which apps are on the Dock, and where the icons go
│   └── Geometry.kt           Point, Bounds
│
└── (Android layer)           ← the only place android.* lives
    ├── TopcaseService.kt      the hub: owns the pipeline, tracks the display, does the keyboard
    ├── AccessibilityInputSink actually dispatches gestures (tap/drag/scroll) to the display
    ├── PointerOverlay.kt       the overlay window on the monitor
    ├── PointerView.kt          draws the pointer
    ├── TrackpadView.kt        captures phone touches → PadFrames
    ├── LivingSurface.kt       the whole screen: who owns a touch, also at the sides where Android has "back", press feel, light
    ├── PadFrames.kt           turns a view's touches into the frames the gestures are read from
    ├── TouchGlow.kt           light under the fingers, colored by interaction
    ├── Fan.kt                the four buttons on top of the panels, brought to a finger as it lifts
    ├── TopEdgeGuard.kt        overlay over the phone's status bar, so a swipe there isn't the shade
    ├── TextBox.kt             where text is written: icon, a real text field, "Clear". The same for searches and the draft
    ├── SearchField.kt         a TextBox for a search
    ├── Finder.kt              everything of one kind, full screen or a strip, and ready to search: what AppList and ClipList share
    ├── ClipList.kt            what was copied, numbered
    ├── Popover.kt             a card that grows out of what was pressed
    ├── Look.kt                colors, dark or light with the phone
    ├── KeySurface.kt          touches on the keys: fast typing, sliding, the space bar
    ├── DraftCard.kt          the draft, as a text field only Topcase's keys write in
    ├── WindowInUse.kt        the window the keys belong to, and what has focus in it
    ├── MonitorKeys.kt        what keys do on the monitor without a field: scroll, go back, move focus
    ├── DockPanel.kt           the Dock: apps, dragging them, window places
    ├── WindowButtons.kt       left, center, right: on the Dock, or beside a mouse where the trackpad was
    ├── KeyboardPanel.kt       the ground under the keys, in two halves when the phone is on its side
    ├── Morph.kt               draws the Dock and the keyboard turning into each other
    ├── DockRow.kt             its icons, gliding into place
    ├── DockMenu.kt            what can be done with an icon, e.g. quit the app
    ├── AppList.kt             all apps
    ├── RowScroll.kt           scrolling that rests on whole rows
    ├── AppCatalog.kt          the phone's apps and icons
    ├── AppFacts.kt            what Android knows about what each app is for
    ├── DesktopPages.kt        what scrolls in the windows on the monitor
    ├── DesktopWindows.kt      moves a window through its title bar's accessibility actions, or by dragging it or its corners
    └── MainActivity.kt        UI: full-bleed trackpad, on-screen keyboard, menu
```

Everything in `core/` is framework-free, so `./gradlew testDebugUnitTest` exercises the gesture
recognition, pointer math and pipeline routing with plain JUnit — no emulator, no
Robolectric. `tools/uicheck/run.sh` draws and taps through the screens separately, and `tools/e2e` runs Topcase on an
emulator with a monitor, a Bluetooth keyboard and a mouse.

## Data flow

One finger stroke on the phone becomes an action on the desktop through a short pipeline:

```
TrackpadView          GestureRecognizer        InputPipeline           AccessibilityInputSink
(MotionEvent)   ─▶    (PadFrame stream)   ─▶   (GestureAction)   ─▶    (dispatchGesture to displayId)
                       recognizes tap/                                        pointer overlay +
                       drag/scroll/click                                      touch gestures
```

1. **`TrackpadView`** turns each `MotionEvent` into a framework-free `PadFrame`
   (phase, pointer count, x, y, time).
2. **`GestureRecognizer`** consumes the frame stream and emits semantic `GestureAction`s:
   `Move`, `LeftClick`, `RightClick`, `Scroll`, `DragStart/DragMove/DragEnd`. In reader mode one finger and two
   change places here, so everything after it, such as flicks and catching a coasting page, stays the same.
3. **`InputPipeline`** translates each action into `InputSink` calls, advancing the
   `PointerController`.
4. **`AccessibilityInputSink`** (the sink) performs the real work: it repositions the
   `PointerOverlay` and dispatches touch gestures to the monitor `displayId`.

The keyboard is a parallel path: `MainActivity`'s on-screen keys call methods on
`TopcaseService`, which edits the clicked desktop field directly (see below). Every key goes through
`MainActivity.type`, and `KeyRoute` (core) decides what it does.

## Threading

Everything runs on the **main thread**. Touch events and `DisplayManager` callbacks are delivered
there, and `AccessibilityService.dispatchGesture` expects to be called there, so `PointerController`
and the sink's gesture state are only ever touched from one thread — no locks. Gesture completion
callbacks (`GestureResultCallback`) also fire on the main thread, which is what lets the scroll and
drag state machines below stay lock-free.

## The load-bearing techniques

These are the non-obvious parts that make Topcase work on a second display.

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
  little higher than the touch, with borders between letters, in a row and between rows, moved by up to a quarter of a key towards the letter
  likelier to come next in the word (`WordOdds`, from `tools/word_odds.py`). Where few words begin that way, as in a
  name, the last letter decides (`LetterOdds`, from `tools/letter_odds.py`). The odds apply only in fields that ask for sentence capitals.
- On-screen keys are `Button`s (they never take input focus), so clicking them doesn't steal the
  desktop field's selection. The keyboard layout mirrors Gboard (letters / `?123` / `=\<` pages).

### Who has input focus, and the system keyboard

One window across all displays has input focus, and keys go to it. When a click moves focus
to the desktop, `MainActivity` sets `FLAG_NOT_FOCUSABLE` on itself so trackpad touches don't take focus
back. The flag is cleared when the activity pauses, the display goes away, or phone
system UI takes focus or a finger touches the draft, since key events sent to an app with no focusable window cause an ANR. While Topcase is
open, `SoftKeyboardController` is set to `SHOW_MODE_HIDDEN`; leaving sets it back to `AUTO`. Not beside a real keyboard
(`Gear`): its keys pass through the system keyboard on their way to a field, and one that may not show itself keeps all
but Escape. Android leaves it down beside a real keyboard anyway. Topcase's own text fields offer it no input connection,
so it puts none of its buttons over the trackpad.

A real keyboard's keys go to the window with input focus. While that is Topcase's, before a click on the monitor or over
a list, `MainActivity.dispatchKeyEvent` hands them to `RealKey`, and they do what Topcase's own keys do.

Topcase takes focus back for a while to see what was copied, over a whole-screen list (only a window with focus gets Android's
"back") and after it was away. Setting the flag again isn't enough to return it: the phone stays the display in use until something
touches the monitor. `returnFocus` makes a touch there that clicks nothing, and keys typed meanwhile wait for it.

### Real key events

ESC, TAB, arrows and CTRL/ALT combos can't be expressed as text edits. They go through the accessibility
input connection (`flagInputMethodEditor`, API 33+), which sends `KeyEvent`s to the focused editor.
Afterwards the text mirror is
marked stale and typing follows input focus instead of the last click, since TAB can move it.

### Keys without a field

With no field there is no connection to send key events through, so `MonitorKeys` does what each key would have done:
scroll actions on whatever scrolls under the pointer (or a touch there, if nothing offers them), `ACTION_FOCUS` on the
next node for Tab, a click on the focused node for Enter, and global actions for Back and the arrows. Global actions go
to the focused display, so when that is the phone, a small touch that clicks nothing gives the monitor focus first;
otherwise Back would leave Topcase. An arrow that finds nothing to focus scrolls.

### The draft

Text typed or spoken with no field to write to goes to `Draft`, in memory only. `DraftCard` shows it in a real `EditText`
and gives it Topcase's keys as key events, so carets, words and selection are Android's own. What was touched last has
the keys: typing into the draft or tapping it takes them, and a click on the monitor, Escape or Tab gives them back.
The caret shows only while the draft has them. Typing into it leaves input focus where it was; only a finger on the
card takes it, for the selection handles. After a click that focuses a field, the whole draft is put there the way
typing is.

### Dictation

`Dictation` wraps the `SpeechRecognizer` that works on the phone, and no other; `DictationSpan` (core) replaces each partial guess with the next,
written through the same `ACTION_SET_TEXT` path as the keys. Text changed by the app is re-read first so it
isn't overwritten. With no field to write to, words go to the draft. The last words arrive a moment after one stops: "Dictate" pressed meanwhile
goes on, and Enter, or a click that takes the draft to a field, waits for them, 1.5 s at most.

### Enter that actually submits

`ACTION_IME_ENTER` returns `true` even on an unfocused field while doing nothing — a false positive.
So Enter uses two paths:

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

When the fingers lift while still moving, `GestureRecognizer` emits a `Flick` with their speed. Queued scrolling is
dropped and the held touch leaves at that speed, so the app's own momentum takes over. `FlickBooster` makes short
flicks gentler, long ones stronger, and speeds up repeated flicks in the same direction.

A scroll lands at the pointer. In reader mode, where the pointer may lie anywhere, `ScrollPicker` sends it to the middle of
the page in front if nothing under the pointer scrolls. Looking for that takes too long at the start of a stroke, so it is
done as the pointer comes to rest or windows change.

Fingers that can scroll landing while content coasts (`coastMs`) catch it: a touch goes down under the pointer, which stops it.
If they lift without scrolling on, the touch first moves a little there and back, because an app that had already
stopped would take a still touch for a tap.

### Finding an app

`AppSearch` is built once in the background, from names first and from `AppFacts` a moment later, and ranks on every key.
`AppFacts` asks which apps handle mail, calls, maps, codes and so on, and reads their category and fixed shortcuts. That
takes no permission and no `<queries>` beyond the launcher one, because package visibility is per app: one that can be seen
shows everything it declares. `AppPurpose` ties this to the words people type, with a few world-known names where Android
has no notion, e.g. banks and taxis. `AppUse` keeps counts per app and purpose, never the typed text.

While a `Finder` is open, the keyboard is whole, and `onKey` and `onSpecial` hand what is typed to it. With Control or Alt a key goes to
the monitor as always, so what is copied there shows up in the clipboard; pasting closes the list first. What edits text stays in a search with
something in it: Control with C or X if some of it is selected, with A, V or Z if there is any. Dictation writes in the search.

### Usage recording

`UsageRecorder` is off until the user turns it on, with Record trace. It notes touches and what they became, and nothing from the screen. It formats on
the main thread and writes on its own. `core/UsageStore` splits and caps the files, and
`ShareProvider` serves only the exported zip.

### The pointer

There is no OS mouse pointer on the desktop, so Topcase draws its own. `PointerOverlay` attaches a
`TYPE_ACCESSIBILITY_OVERLAY` window to the monitor (via `createDisplayContext`) and
`PointerView` paints the pointer. This needs no "draw over other apps" permission. `PointerController`
keeps the position and must **preserve it across display changes** (don't re-center on every
`onDisplayChanged`).

## Permissions summary

- **AccessibilityService** — the only meaningful permission; scoped to `canPerformGestures`,
  `canRetrieveWindowContent`, and `flagRetrieveInteractiveWindows`, told only of windows coming and going, so the
  Dock knows what can quit. It looks at windows only while `onScreen`, and `MainActivity` uses it only after `Consent`.
- **RECORD_AUDIO** — requested the first time the microphone button is used.
- **No** internet, foreground service, notifications, `SYSTEM_ALERT_WINDOW` or root.
- What each is used for, and what is kept, is in [docs/PRIVACY.md](docs/PRIVACY.md).
- The service export is gated by the system-only `BIND_ACCESSIBILITY_SERVICE` permission.
