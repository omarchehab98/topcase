# Usage data: what it is for and how it is used

The goal is a trackpad that does what the hand expects. What the finger did, what Topcase made of it and what the finger did next
say enough for that, so nothing else is recorded.

## What is recorded

Recording is off until the user turns it on in the menu. `UsageRecorder.kt` documents the line format.

| | |
|---|---|
| Finger | Position, time and number of fingers, including the points Android batches between frames |
| Action | What Topcase made of it: move, click, scroll, flick, drag, and where the pointer was |
| Effect | For a window button: the width asked for, and the width the window got after each step |
| Context | Monitor size, Topcase version |

Never recorded: anything on the screen, be it text, apps, windows or buttons. Versions before 1.4 also noted apps and the places of
buttons, so treat those logs with care.

## Signs that something went wrong

Nobody labels their own mistakes, so they are inferred from what happens next:

- **Missed click:** another click close by within about two seconds.
- **Overshoot:** the pointer passes the place it ends up clicking and comes back.
- **Slow aim:** many tiny movements just before a click.
- **Scroll trouble:** several flicks in a row, or scrolling back straight after one.
- **No effect:** a window button asked for one width and the window took another, or passed a third on the way.
- **Wrong surface:** a stroke on a list where the one before was on the trackpad.
- **Given up:** the same button or drag three times in a few seconds, each slower than the last.
- **Wrong gesture:** a tap that became a move, or a scroll that became a right click.

These are guesses. A double click also looks like a missed click, so check each rule against real recordings
before relying on its numbers.

## How a change is judged

1. **Measure the current version:** missed clicks per 100 clicks, time from first movement to click for a
   given distance, and flicks per long scroll.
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
- Waiting 400 ms lets 11 of the 16 taps and 30 of 57 strokes begin first. Three taps came later and in that ring, at 1.3, 1.5
  and 2.7 s, and two buttons cover a fifth of it. So the fan waits 400 ms and leaves after 4 s: 2 s
  was too short in use.
- 9 of 100 one-finger touches paused 400 ms or more, all of them moves.
