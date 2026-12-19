# Topcase: charter and vision

## Charter

**Your phone was always a computer.** Topcase lets it act like one: plug it into a monitor and the phone is the trackpad,
keyboard, Dock and microphone. Nothing else to carry, and no fight with the phone's own interface.

It began as a fork of DeskPad and is built with Claude, in the open. It has opinions: what helps someone who uses it every day
beats what would look good in a list of features.

## Principles

The first two are limits. The rest are weighed against each other.

1. **The person is in charge.** Topcase acts only on what they start, and they can stop it at any moment by moving against it.
2. **Private.** What happens on the phone stays on the phone unless the person sends it. Trust comes from being checkable: take
   the least access, say plainly what it is for, and keep both in the open.
3. **Intent first.** Start from what the person is trying to do, not from what a feature or its parts need. The intent outlives
   the state: when the usual way is missing, do the nearest thing that still serves it, instead of refusing or disappearing. Carry it all the way through;
   a step Topcase can take is never left to them. Offer only what can be served well; once offered, it never goes dead.
4. **Natural.** Behave as the hand already expects from the best of what it uses daily.
5. **Minimal.** Everything on screen, every word and every setting has to earn its place. Start empty, and let the empty place
   show what goes there.
6. **Within reach, felt before seen.** The person is looking at the monitor. Bring help to the finger, and prefer touch and light to words.
7. **Proven by use.** Taste proposes; recorded use and the person's hands decide.

## Design system: one living surface

The phone is still until touched. Light is how it answers: light on dark at night, ink on paper by day. It follows the
phone's theme and has no setting of its own; only the paused screen is always dark. `LivingSurface` gives every control this
behavior, so nothing needs its own.

**Light.** Every finger glows, wherever it is. It shines over everything, the Dock included. On the pad
it is wide; on a control it gathers, and bursts on release.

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
right click. Anything continuous is silent.

**Parts.** Colors live in `Look.kt`. Words on the pad are printed on it and don't take touches. A new control is an
icon or a word, muted until it is on.

**Reach.** The controls at the top are far from a thumb, so they come to it. Rest a finger on the trackpad and they fan out
around it. Lift and tap one, or move on and they are gone. A rest was free to mean something; a lift wasn't (see
[USAGE_DATA.md](USAGE_DATA.md)).

**Words.** Say only what the place doesn't already: a Dock icon's menu has "Quit", not "Quit application". Never
shorten a word: "Applications", "Control".

## The Dock

One of the three things the bottom of the phone can offer, next to Gboard and Topcase's keyboard. It does what
Rectangle and the Dock do on a Mac, with no more than is needed: pinned apps, the ones opened last, and places
for the front window. It starts empty, with outlines that invite the first apps. The user arranges them by
dragging; only recent apps move by themselves. All apps open over the whole screen, with the Dock still there to drop
onto. Holding an icon opens its actions, and moving on
drags it instead, so one gesture serves both. Pressing a window button again takes the next width: half, a third, two
thirds at the sides; full screen, two thirds, a third in the center. Window lists stay out until daily use asks for them.

## The keyboard

It borrows what phone keyboards proved and stops where effort outgrows comfort: forgiving targets, no lost letters
when typing fast, automatic capitals, a space bar that moves the caret. The odds may move a border, never a key: the
middle of a key always types that key. Only typing lives on the keys; editing sits behind the clipboard button. Swipe typing, autocorrect and suggestions are out; Gboard has them, one tap away.

## Predictive assist

A plain trackpad leaves a large monitor slow to cross and small buttons fiddly to hit. Assist uses what Topcase can already read, the
position of every button and field, to close that gap. In this order:

1. **Pointer and scroll tuned to the user** (first version in 0.9). Fast for long moves, precise for short ones. Flick strength
   that matches how far the user usually wants to go.
2. **Gentle pull.** Near the button the user is heading for, the pointer slows and drifts slightly toward it,
   like a light magnet. No interface at all; there are just fewer misses.
3. **Scroll that lands.** A flick glides to a natural stop, such as the end of the page or the next section,
   when one is close to where it would have stopped anyway.
4. **Ghost target.** When a prediction is strong, a faint outline appears around the button and a tap clicks
   it, so a trip across the screen becomes a flick and a tap. This waits until predictions are right most of
   the time, because it is the only step that can click something the pointer isn't on.

Rules for all of them:

- What a tap will click is always visible before the tap: the pointer, or the outline.
- Pulling away, or pausing, drops the prediction at once.
- With no confident prediction, the trackpad behaves exactly as it does without assist.
- Dragging and text selection get no pull. Precision there is the user's.
- Prediction runs on the phone.

## Brand

- **Line:** Topcase. Your phone was always a computer. Sell what the reader already has, not features or wordplay.
- **Voice:** name things by where the reader has met them, never by their specification. The cable is the usually thick one
  that connects a MacBook to a monitor. Be honest about what won't work.
- **Icon:** one bold flat shape, readable at any size.
- **Credit:** Claude first, then DeskPad.

## Ideas not yet agreed

**Spoken requests.** Hold the mic and ask for something ("open my last email from Sam"), and a small model
such as Claude Haiku 5.5 does it using the elements on screen, showing each step and asking before it sends,
buys or deletes anything. It would need internet access and would send what is on the monitor to Anthropic
while a request runs, which changes what Private promises. It needs the user's explicit yes before any of it is built.
