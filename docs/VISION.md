# Topcase: charter and vision

## Charter

Topcase turns an Android phone into everything needed to run a desktop on an external monitor from the
same seat: pointing, typing and speaking, without getting up and without fighting the phone's own
interface.

It began as a fork of DeskPad and is built for one person's daily use. When a choice would suit a general audience but not
that person, the person wins.

## Principles

1. **The trackpad comes first.** It should feel native. Everything else stays out of its way.
2. **Nothing appears unless asked for.** That covers keyboards, messages and controls. Each element on screen
   has to earn its place, and a color always means the same thing: red is recording, and nothing else is red.
3. **The user always wins.** Any movement against what Topcase is doing cancels it at once. The pointer never
   moves without a finger on the pad.
4. **Felt before seen.** Prefer help that needs no interface. Add something visible only when the user has to
   know what is about to happen.
5. **Private by default.** Topcase has no internet permission. What it records is opt-in, visible while on,
   free of text, and leaves the phone only when the user shares it.
6. **Proven, then shipped.** Changes to how the pointer or scrolling feels are judged on recorded use, not
   on taste alone. See [USAGE_DATA.md](USAGE_DATA.md).

## Design system: one living surface

The phone is still until touched. Light is how it answers: light on dark at night, ink on paper by day. It follows the
phone's theme and has no setting of its own; only the lock screen is always dark. `LivingSurface` gives every control this
behavior, so nothing needs its own.

**Light.** Every finger glows, wherever it is. On the pad the light is wide and lies under the controls. On a control
it gathers, shines over it and bursts on release.

| Color | Means |
|---|---|
| Gray | Moving, or a press let go |
| Blue | Click or press |
| Purple | Right click |
| Teal | Scrolling |
| Amber | Dragging |
| Red | Recording, and nothing else |

**Touch.** Most of the time the user isn't looking at the phone. What the first finger lands on owns the touch:

- Started on the pad: it is a trackpad until the last finger lifts. Controls it crosses don't react or light up.
- Started on a control: the control gives a little and presses on release. Sliding off lets it go for good.

**Haptics.** A click on the monitor is one tap, a right click two quick ones. The rest of the trackpad is silent, and so is scrolling a list; an icon buzzes as it lifts to be dragged. Reaching a control from the pad is one soft tick, a warning not to expect the
pad there. A press is a key tap.

**Parts.** Colors live in `Look.kt`. Words on the pad are printed on it and don't take touches. A new control is an
icon or a word, muted until it is on.

**Reach.** The controls at the top are far from a thumb, so they come to it. Rest a finger on the trackpad for 0.45 s and the
Dock, the keyboard and the microphone fan out around it, always in that order. Lift and tap one, or move on and they
are gone. They wait for a rest, not for every lift, because a lift is usually followed by a click in the same spot or by
the next stroke (see [USAGE_DATA.md](USAGE_DATA.md)).

**Words.** Say only what the place doesn't already: a Dock icon's menu has "Quit", not "Quit application". Never
shorten a word: "Applications", "Control".

## The Dock

One of the three things the bottom of the phone can offer, next to Gboard and Topcase's keyboard. It does what
Rectangle and the Dock do on a Mac, with no more than is needed: six pinned apps, the ones opened last, and three
places for the front window. It starts empty, with outlines that invite the first three apps. Icons are centered and grow by up to a fifth when there are few. The user arranges them by
dragging; only recent apps move by themselves. All apps open over the whole screen, with the Dock still there to drop
onto. Holding an icon opens its actions, and moving on
drags it instead, so one gesture serves both. Tiling and window lists stay out until daily use asks for them.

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

## Ideas not yet agreed

**Spoken requests.** Hold the mic and ask for something ("open my last email from Sam"), and a small model
such as Claude Haiku 5.5 does it using the elements on screen, showing each step and asking before it sends,
buys or deletes anything. It would need internet access and would send what is on the monitor to Anthropic
while a request runs, which changes principle 5. It needs the user's explicit yes before any of it is built.
