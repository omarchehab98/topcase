# Scenarios

What a person does with Topcase, told from the fingers: the eyes are on the monitor, and the hand finds its way alone.
A change to how Topcase feels starts from one of these, or adds one. Where an answer is only reasoned from the code and not yet
seen on a phone, it says so.

The hand rests in the middle of the trackpad. The Dock is 5 cm below it, the row of three just above the Dock. Every trip down
costs a glance, and every wrong guess costs two trips. Most work is in two or three apps at once, so moving between them weighs the most.

**Critical: know what is under the finger.** A list in the trackpad's place once had its color, and the light followed the finger there too, so strokes
went to a list when they were meant for the pointer. The trackpad is now a plate with an edge and dots, and nothing else looks like it.
Check this first for anything new that covers it.

## Several apps at once

**Set the desk.** Chat on the left, code review on the right. Icon, window button, icon, window button, without waiting.
- A window button pressed right after an icon is for that app, even while it is still opening.
- The second window takes the room the first one leaves: a third beside two thirds. That holds when it opened over the whole screen, too.
- A third app opens over both. Center again, and it fills the room between them, edge to edge.
- A window moves once for each edge that has to move, and never has to correct itself. *To confirm on a phone.*
- Every press counts. Three quick ones go straight to the third width. A person who pressed twice and saw it pass a third took that for a
  mistake, and pressed slower from then on: going too far costs more than waiting.

**Move the line between.** Two windows side by side, and one needs a little more. Take the edge with the pointer and pull.
- Two windows placed next to each other are a pair to Android too, so its resize bar is between them at any width, and moving it
  sizes both. *To confirm on a phone.*
- Nobody tells the two kinds of "side by side" apart. Without the bar a person drags the edge, the pane inside the app and the other
  window, and only then tries halves.
- The line follows the finger and rests when it rests, also at the edge of the trackpad. *To confirm on a phone.*

**Build beside an assistant.** Ask, copy the command, click the terminal, paste, read, copy the error, go back. All day.
- The clipboard opens on what was just copied, with whichever button. *To confirm on a phone.*
- It leaves the trackpad there, to click the field it should go to. Older ones are an arrow key away, and typing searches.
- Control+V pastes in Termux too. The plain key is there with Alt.
- Keys go to the window in use. An app beside it never gets them, nor does Enter press its "Send".

**Review with the ticket open.** Scroll one, then the other, click nothing, then write a comment.
- In reader mode the window under the pointer scrolls, also when the pointer rests on its header.
- The pointer takes the color of scrolling in reader mode, since that is where the eyes are.
- The mode stays until the person ends it, whatever they open, close or unplug.

**The interruption.** A message comes in over the work; answer it and get back.
- Control and Alt let go when the work moves on: a click, an app, another panel. A W typed later is a letter, not a closed tab.
- What was said before leaving Topcase isn't still there on return.

**Carry things across.** A link, a branch name and an error, from three apps into one message.
- Control+C copies what is selected now, not what was clicked earlier.
- With nothing selected it is refused, which is felt. The eyes needn't come down to find out.

## One app

**Answer in a chat.** Click the box, speak or type, fix a word, send.
- Shift+Enter starts a line. Enter sends.
- Mention someone: @, the first letters, Enter, go on writing. Then go back a word, select one, delete it, undo the lot with Control+A. The same in
  the app and on its web page, since a person uses both and expects one behavior.
- A message sent by mistake is the worst outcome here: others see it. Whatever Enter does, it must not send what isn't finished.
- On a web page Enter is the key itself: with a list of names open, it takes the lit one. *To confirm on a phone.*

**Edit a page.** Put a sentence into a document full of mentions and lists.
- Speaking goes on through a click, a key, Enter and a search. Only Stop, a minute of silence, leaving Topcase or a fault ends it. What was said stays, and the rest goes to the field now clicked, or over what is now selected.
- What is said while typing comes after the typed word, never inside it.
- Dictation writes at the caret and leaves the rest of the page alone. *To confirm on a phone.*

**Speak a long prompt.** Stop to think, go on, read it over.
- When listening ends by itself, that is felt.
- There is no X while listening: it is a finger's width from the button that stops, and what it clears is gone.

**Work in a terminal.** Control, Alt, Tab, arrows.
- Alt with a letter arrives as from a real keyboard.

**Bring a keyboard.** A real one on Bluetooth, the phone as trackpad, and sometimes a mouse.
- The phone keeps the Dock, with no switch to Topcase's keyboard. Applications searches with the real keys.
- Its keys reach the field that was clicked, by the trackpad or by a mouse, Escape included. They once got only Escape there.
- Typed before any click, letters go to the draft, and Escape stays on the monitor rather than leaving Topcase.
- Android's own keyboard stays down. Its small button for a real keyboard may show, on the phone or the monitor. *Where, to confirm on a phone.*
- A key in the half second after the click that takes the draft may land before it.
- `tools/e2e/desk.py check` plays all of this on an emulator.

**Bring a mouse.** It points on the monitor; the phone is for the rest.
- The trackpad goes, and reader mode with it. The window buttons take its place, large, and leave the Dock.
- With a keyboard too, the phone is the Dock and the window buttons. Unplug either and what it took comes back.
- Pressing a window button moves the window. *Not on the emulator, whose monitor has no title bars to drag: to confirm on a phone.*

**Watch, then go on.** Scroll a feed, open something, come back.
- Nothing the hand does on the trackpad leads out of the app by itself. One did, in a web feed; it hasn't happened again and its cause isn't known.

**Browse.** New tab, address, back, find.
- A shortcut with no field to take it is refused and says what to do. It used to do nothing.

**Select and move.** Tap, then land again and drag.
- A drag starts only near the tap, and is felt. A stroke that begins elsewhere moves the pointer.
- Landed and at rest, the finger holds on, as a finger on glass would: that picks up a word. *To confirm on a phone.*
- At the side of the phone, another finger lands and pulls on. The last one to lift lets go.

## How people try things out

Seen in five narrated recordings of 1.21. A paper cut hunt starts here.
- They open, place, look, and say what they expected before they say what is wrong. The expectation is the finding.
- They try the same thing in another app, then in the web version, then slower, then in halves. What works only in one of these is broken.
- They go on after two or three tries. A fault that is worked around is never reported again, so a trace without complaints proves little.
