# Usage data: what it is for and how it is used

The goal is to learn what the user meant to do, so the trackpad can help. That takes three things together:
what the finger did, what was there to aim at, and whether it worked.

## What is recorded

Recording is off until the user turns it on in the menu. `UsageRecorder.kt` documents the line format.

| | |
|---|---|
| Finger | Position, time and number of fingers, including the points Android batches between frames |
| Action | What Topcase made of it: move, click, scroll, flick, drag, and where the pointer was |
| Targets | Position, size and type of the buttons, fields and lists on the monitor, as a gesture begins |
| Result | How far the app scrolled, where it reports that |
| Context | App package names, monitor size, Topcase version |

Never recorded: typed or dictated text, the clipboard, on-screen words, window titles, view ids or
screenshots. Adding any of these needs the user's explicit yes. [PRIVACY.md](PRIVACY.md) says the same to the person recorded.

## Signs that something went wrong

Nobody labels their own mistakes, so they are inferred from what happens next:

- **Missed click:** another click close by within about two seconds, or a click on nothing clickable.
- **Overshoot:** the pointer passes the target and comes back.
- **Slow aim:** many tiny movements just before a click.
- **Scroll trouble:** several flicks in a row, or scrolling back straight after one.
- **Wrong gesture:** a tap that became a move, or a scroll that became a right click.

These are guesses. A double click also looks like a missed click, so check each rule against real recordings
before relying on its numbers.

## How a change is judged

1. **Measure the current version:** missed clicks per 100 clicks, time from first movement to click for a
   given distance and target size, and flicks per long scroll.
2. **Replay** recorded sessions through the change. Keep some sessions aside that it was not tuned on.
3. **Ship it only if it beats the current version** on those sessions.
4. **Confirm in use.** A replay can't show how the user would have reacted to a pointer that behaved
   differently, so compare the same measures before and after, using the version in each log.

`tools/replay.py <log.csv>` replays moves and flicks through the current tuning. It can't say whether a change
feels better, so a change to pointer or scroll feel is still a trial: say so and go by what the user reports.

### 0.8

- Scrolling overshot: a slow 237 px finger scroll in a browser moved the page 770 px, to its end. Each scroll was a
  string of swipes that each left the app coasting. 0.9 holds one touch down instead.
- Small aims overshot: to land 29 px of finger travel away in a chat app took 499 px and four reversals. 0.9 replaces
  the constant 1.4 gain with a curve from 0.6 to 1.8.

### 0.9

Too short to compare aiming. After a flick, two fingers rested on the pad for a second while the page coasted on
under them. 0.9.1 stops it as they land, not on a tap, which that second was too long to be.

### 0.12.1

- Clicks lasted 50 to 138 ms without moving, but one still touch of 312 ms was dropped as too slow. Taps now have 350 ms.
- A double tap with one empty move in it became a drag. A drag now starts after 6 px.
- No right click was recorded, so its wider limits (30 px, 350 ms) are a judgment. Scrolls went 260 px or more.

### After a move (all logs above, 74 moves followed by another touch)

- 16 were followed by a tap, half of them within 155 ms and 22 dp of the lift. 5 of the 16 landed 48 to 112 dp away, where
  buttons around the finger would be. 49 were followed by another move, half within 0.4 s. So buttons that appear on every lift
  would flicker and catch clicks.
- 9 of 100 one-finger touches paused 400 ms or more, all of them moves. So resting is free to mean something.

## Known limits

- Targets are read at most once a second, up to 800 elements or 200 ms, so a busy page can be incomplete and
  a click can land on something newer than the last reading.
- Some apps describe their elements badly or report no scroll distance.
