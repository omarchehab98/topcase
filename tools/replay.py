#!/usr/bin/env python3
"""Replays a usage log's one-finger moves and flicks through the current tuning.

  tools/replay.py usage-000001.csv

"before" is what the recorded version did. Constants are read from the Kotlin source.
"""
import csv, math, pathlib, re, sys
from datetime import datetime

core = pathlib.Path(__file__).parent.parent / "app/src/main/java/com/omarchehab/topcase/core"
def const(file, name):
    return float(re.search(rf"val {name} = ([\d.]+)", (core / file).read_text())[1])
C = {n: const("PointerCurve.kt", n) for n in ("SLOW", "FAST", "SLOW_SPEED", "FAST_SPEED", "SMOOTH_MS")}
F = {n: const("Flick.kt", n) for n in ("SHORT_PX", "LONG_PX", "SHORT_GAIN", "LONG_GAIN")}

def gain(v):
    t = min(1, max(0, (v - C["SLOW_SPEED"]) / (C["FAST_SPEED"] - C["SLOW_SPEED"])))
    return C["SLOW"] + (C["FAST"] - C["SLOW"]) * t * t * (3 - 2 * t)

rows = list(csv.reader(open(sys.argv[1])))
touches, offset = [], 0
for r in rows:
    if r[0] == "m": offset = int(r[2]) - int(r[1])
    elif r[0] == "f" and r[2] == "D" and r[3] == "1": touches.append((int(r[1]) + offset, []))
    elif r[0] == "a" and touches: touches[-1][1].append((int(r[1]), r[2], *map(float, r[3:7])))

trips, flicks = [], []
for start, acts in touches:
    moves = [a for a in acts if a[1] == "move"]
    if len(moves) > 1:
        v = last = None; x = y = 0
        for t, _, dx, dy, *_ in moves:
            d = math.hypot(dx, dy)
            if last is None or t - last > 100: v = 0
            elif t > last: v += (d / (t - last) - v) * (1 - math.exp(-(t - last) / C["SMOOTH_MS"]))
            if last is not None: x += dx * gain(v); y += dy * gain(v)
            last = t
        first = moves[0]
        # The log holds positions after each move, so the first step is left out of both.
        trips.append((math.hypot(moves[-1][4] - first[4], moves[-1][5] - first[5]), math.hypot(x, y)))
    travel = 0
    for _, kind, _, dy, *_ in acts:
        if kind == "scroll": travel = dy if dy * travel < 0 else travel + dy
        elif kind == "fling":
            reach = min(1, max(0, (abs(travel) - F["SHORT_PX"]) / (F["LONG_PX"] - F["SHORT_PX"])))
            flicks.append((start, travel, dy, F["SHORT_GAIN"] + (F["LONG_GAIN"] - F["SHORT_GAIN"]) * reach))

print(f"{len(touches)} touches")
print("\npointer travel, px on the monitor\n  before      moves   now/before")
for lo, hi in ((0, 150), (150, 500), (500, 1e9)):
    g = [(a, b) for a, b in trips if lo <= a < hi]
    if g: print(f"  {lo:>3}-{'' if hi > 1e8 else int(hi):<6} {len(g):>5}   {sum(b for _, b in g) / sum(a for a, _ in g):.2f}")
print("\nflicks (first of a streak): finger travel px, lift speed px/s, gain")
for start, travel, v, g in flicks:
    print(f"  {datetime.fromtimestamp(start / 1000):%H:%M:%S}  {travel:>6.0f}  {v:>7.0f}  {g:.2f}")
