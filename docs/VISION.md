# Topcase: charter and vision

## Charter

**Your phone was always a computer.** Topcase lets it act like one: plug it into a monitor and the phone is the trackpad,
keyboard, Dock and microphone. Nothing else to carry, and no fight with the phone's own interface.

It began as a fork of DeskPad and is built with Claude, in the open. It has opinions: what helps someone who uses it every day
beats what would look good in a list of features.

## Principles

The first two are limits. The rest are weighed against each other.

1. **The person is in charge.** Topcase acts only on what they start, and they can stop it at any moment by moving against it.
2. **Private.** Nothing leaves the phone unless the person sends it. Topcase has no way to the internet, so it may use whatever
   it can see there to help, the screen included. The line is drawn at what could get out: a log or a message holds the least
   that serves, and says so plainly. Trust comes from being checkable, so every access and its purpose is in the open.
3. **Intent first.** Start from what the person is trying to do, not from what a feature or its parts need. The intent outlives
   the state: when the usual way is missing, do the nearest thing that still serves it, instead of refusing or disappearing. Carry it all the way through;
   a step Topcase can take is never left to them. Offer only what can be served well; once offered, it never goes dead.
4. **Natural.** Behave as the hand already expects from the best of what it uses daily.
5. **Learned once.** What serves the same purpose looks, opens, answers and leaves the same, whatever it is for, so a thing learned in one
   place is known in all. A better way found for one is owed to all of them at once; a difference has to mean something.
6. **Minimal.** Everything on screen, every word and every setting has to earn its place. Start empty, and let the empty place
   show what goes there.
7. **Within reach, felt before seen.** The person is looking at the monitor. Bring help to the finger, and prefer touch and light to words. An answer
   belongs on the thing that was asked: a change shows itself, a refusal is felt, and what still needs words is said where the person already looks.
8. **Proven by use.** Taste proposes; recorded use and the person's hands decide.

## Design system: one living surface

The phone is still until touched. Light is how it answers: light on dark at night, ink on paper by day. It follows the
phone's theme and has no setting of its own. `LivingSurface` gives every control this
behavior, so nothing needs its own.

**The plate.** The trackpad is a plate set into the phone: an edge all round, dots on it, lit from above, as a laptop has shown everyone.
Where the plate is, the finger moves the pointer; where it isn't, it doesn't. So nothing else may look like it. What covers it is of the
keys' dark, plain material. The edges of the phone still work as trackpad: the plate says what it is, not where it ends.

**Light.** A finger on the pad or on a control glows, over everything, the Dock included. On the pad
it is wide; on a control it gathers, and bursts on release. In a list that scrolls, or beside a control, there is none: a light that follows
the finger is how a trackpad looks.

| Color | Means |
|---|---|
| Gray | Moving, or a press let go |
| Blue | Click or press |
| Purple | Right click |
| Teal | Scrolling |
| Amber | Dragging |
| Red | Recording, and nothing else |

**Touch.** Most of the time the user isn't looking at the phone. What the first finger lands on owns the touch:

- Started on the pad: it is a trackpad until the last finger lifts. Controls it crosses don't react, though the light passes over them.
- Started on a control: the control gives a little and presses on release. Sliding off lets it go for good.

**Haptics.** A buzz marks a moment that matters, and different actions feel different: one tap for a click, two for a
right click. What can't be done is refused the same way everywhere, so silence never has to be read as an answer. Anything continuous is silent.

**Parts.** Colors live in `Look.kt`. Words on the pad are printed on it and don't take touches. A new control is an
icon or a word, muted until it is on.

**One meaning each.** An icon does the same thing everywhere, and a thing looks the same everywhere:
- The X clears text, and nothing else. The arrow leads back to where one was. The bin deletes. Plus and minus pin and unpin.
- Text is always written in a `TextBox`: the icon of what it is for, the words or else its name, X. A search has the magnifier, the draft TT.
  It is a real text field: Control with A, C, X, V and Z, and a finger held on it, do there what they do anywhere.
- Everything of one kind, to take one from, is a `Finder`: over the whole screen, all of it in sight (the clipboard, when there is too much for a strip), and already searching, so
  the keys are up, Topcase's or a real keyboard's. What Enter takes is lit, and the arrow keys move it. Tap takes, hold offers more. The back arrow or Escape leads
  back to where it was opened. Backspace only ever erases: held a little too long, it must not take the view away.
- There is one keyboard. Whatever it types into, every key and button of it is there, in its place, and does there what it means everywhere.
  Nothing gets a row of its own.
- Text to type in is 16, a menu 15, small text 12. Cards have corners of 12 dp; icons are 24, in a menu or list 20, beside small text 16. What is at the side of the screen stands 14 dp from it.
- What lies over the rest, a menu or the preview of a key, is `Look.raised`, so it stands out from all of it. It doesn't cover what it is about.

**Hints.** One line at the top says what to do next, with the icon of what it is about. Nothing else explains itself: no captions on
cards, no headings over what is plain to see. The one exception is what the accessibility permission is for: that is asked in full before it is given.

**Reach.** What changes the whole phone shouldn't be a trip for the thumb, so it comes to it. Lift a finger after moving the
pointer, clicking, or scrolling in reader mode, and the choices fan out around it: tap one, or go on and they are gone. They never get in the way of what follows:
a tap or stroke that comes at once is the trackpad's, as if they weren't there (see [USAGE_DATA.md](USAGE_DATA.md)).

**Edges.** On the trackpad, the edges of the phone are trackpad too. Anywhere else Android's own gestures work, as a person
expects of any app: that is the default for a new view, not something to add to it.

**Modes.** A trackpad that behaves differently has to say so: in reader mode the line at the top reads "Scrolling" in place
of "Moving", and the pointer itself is teal. A mode lasts until the person ends it: never by itself, whatever else they open, close or unplug. A control stays where the hand found it: what turned a mode on turns it off, in the same spot.

**The clipboard** opens as a strip at the top with one clip, the one used last, and the trackpad goes on below: what was just copied is mostly
what is wanted, and pasting it shouldn't take the pointer away. The arrow keys go through the others, and "1 / 7" says how far there is to go.
Type, and the strip lists what is found, or says there is nothing, for as long as that leaves half of the room to the trackpad. Only more
than that takes its place, over the whole screen. Each keeps its number. Copy, cut and paste are Control with C, X and V, as anywhere.
Things and actions never look alike, so what was copied is small, plain type.

**Words.** Say only what the place doesn't already: a Dock icon's menu has "Quit", not "Quit application". Never
shorten a word: "Applications", "Control".

## The Dock

The bottom of the phone is always one of two things: the Dock or the keyboard. Both have the same row on top:
the clipboard on the left, the switch between them and the microphone on the right. The buttons around a
lifted finger are always these three, in this order. Reader mode is in the menu: it stays on for long, so it needn't be at hand. The Dock does what
Rectangle and the Dock do on a Mac, with no more than is needed: pinned apps, the ones opened last, and places
for the front window. It starts empty, with outlines that invite the first apps. A short bar under an icon says
that its app is open, as in Android's own taskbar. A dashed outline means
nothing else: while icons load, their places stay blank. As many can be pinned as leave each 48 dp to press, ten at most; the
rest of the Dock is filled with recent apps, smaller in a frame. An unpinned app becomes a recent one, and a recent one can be removed. The user arranges them by
dragging; only recent apps move by themselves. All apps open over the whole screen with the keys up to search. The switch there
puts the keys away for the Dock, or back, and the list stays. The Dock also comes back for an app that is held, to drop it onto. A search there finds an app by its name, however it is shortened or misspelled, or by what it is for. What gets opened rises; what was typed is never kept.
Holding an icon opens its actions, and moving on
drags it instead, so one gesture serves both. A window button puts the app just opened, or else the one in front, at that side, in the room
its neighbor leaves, or half. Pressing it again takes the next width: half, a third, two thirds at the sides; full screen, two thirds, a third in the center. Between two
windows the center goes to and fro between full screen and the room they leave. Neighbors count even while the window lies over them. Two side by side are joined the way Android joins
them, so its own resize bar is between them and one press sizes both. With a third one in the middle none are joined, and each keeps its own width.
A move waits for a finger on the trackpad, since Android carries out one touch at a time. Window lists stay out until daily use asks for them.

A real keyboard or a mouse beside the phone does its own job better, so while it is there the phone gives that job up and
keeps what only it does. Beside a keyboard Topcase's keys go, with the switch to them, and the Dock stays; a list searches with
the real keys. Beside a mouse the trackpad goes, with pointer and reader mode, and the window buttons take its place; the
monitor has one pointer. Unplugged, each comes back as it was. Where a choice is left the hand has the last word, nothing
moves under a finger, and what leaves takes nothing along, since such things doze off. All of it is one table, `core/Gear.kt`.

The two are one material. Pressing the switch sends a wave from the finger: icons and buttons come apart into keys, or
gather again, lit as it passes. It takes a third of a second, never makes anyone wait, and turns round when pressed again.

## The keyboard

It borrows what phone keyboards proved and stops where effort outgrows comfort: forgiving targets, no lost letters
when typing fast, automatic capitals, a space bar that moves the caret. The odds may move a border, never a key: the
middle of a key always types that key. Backspace gets more than its share, since fingers fall short of it when something just went wrong. Only typing lives on the keys; editing is Control with a letter, as on any computer. Swipe typing, autocorrect and suggestions are out; for anything long there is the
microphone.

What is typed or said before a field is chosen is a draft, right above the Dock or the keyboard: close to the fingers that write
it, and growing upwards, so the line being written stays where it is. It goes wherever the person goes next: into the field
they click, or into the search they open, selected there so that typing replaces it. It is never lost: where it finds nothing
or the search is closed, it is still the draft.
When the keyboard opens, an empty one shows for as long as the fan would, unless a field on the monitor is what gets the typing.

## On its side

Height is scarce and a thumb is at either end. So the Dock is one row, with the icons between what the thumbs press
most, and the keyboard parts into two halves with trackpad between them, from top to bottom. A draft is at the bottom of it.
In a `Finder` what was found is there instead.

## The pointer

Precise when slow, fast when quick, and a flick goes about as far as the hand expects. It is tuned on the finger alone.

**Where it is going,** once the basics are solid: aiming becomes shared work. The phone knows where the buttons are, so a slow
pointer can lean toward the one it is heading for, and glide in. It only helps a movement the person is making and gives way as soon as
they head elsewhere. Without one clear aim it does nothing, dragging gets no help, and a click lands where the pointer is, never on a guess.

## Brand

- **Line:** Your phone was always a computer. Then one plain sentence. Sell what the reader already has, not wordplay.
- **Pitch:** nothing extra to carry. The phone is the trackpad and keyboard, so a monitor is enough to work at. Dock, windows side by side,
  clipboard history and dictation say what one can do there. Quiet and practical, from real situations.
- **Voice:** name things by where the reader has met them, never by their specification. The cable is the usually thick one
  that connects a MacBook to a monitor. Be honest about what won't work.
- **Icon:** one bold flat shape, readable at any size.
- **Credit:** Claude in one plain line, beside what lets anyone check the code. Then DeskPad.
