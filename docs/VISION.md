# DeskPad: charter and vision

## Charter

DeskPad turns an Android phone into everything needed to run a desktop on an external monitor from the
same seat: pointing, typing and speaking, without getting up and without fighting the phone's own
interface.

It is a personal fork, built for one person's daily use. When a choice would suit a general audience but not
that person, the person wins.

## Principles

1. **The trackpad comes first.** It should feel native. Everything else stays out of its way.
2. **Nothing appears unless asked for.** That covers keyboards, messages and controls. Each element on screen
   has to earn its place, and a color always means the same thing: red is recording, and nothing else is red.
3. **The user always wins.** Any movement against what DeskPad is doing cancels it at once. The pointer never
   moves without a finger on the pad.
4. **Felt before seen.** Prefer help that needs no interface. Add something visible only when the user has to
   know what is about to happen.
5. **Private by default.** DeskPad has no internet permission. What it records is opt-in, visible while on,
   free of text, and leaves the phone only when the user shares it.
6. **Proven, then shipped.** Changes to how the pointer or scrolling feels are judged on recorded use, not
   on taste alone. See [USAGE_DATA.md](USAGE_DATA.md).

## Predictive assist

Today's trackpad is primitive: the pointer moves 1.4 times the finger's distance at any speed, so a large
monitor is slow to cross and small buttons are fiddly to hit. Assist uses what DeskPad can already read, the
position of every button and field, to close that gap. In this order:

1. **Pointer and scroll tuned to the user.** Fast for long moves, precise for short ones. Flick strength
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
