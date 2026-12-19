#!/usr/bin/env python3
"""Prints the table in core/LetterOdds.kt: how likely each letter is after another, from English text on stdin.

One row per previous letter (first row: start of a word), one digit per next letter: 4 is even odds,
each step is a factor of two, 0 and 8 are the ends."""
import collections, math, re, sys
count = collections.Counter()
for word in re.findall(r"(?<![^\s(\"'])[a-z]+(?=[\s.,;:!?)\"'])", sys.stdin.read()):
    if len(word) > 1 or word in "ai":
        count.update(zip(" " + word, word))
abc = "abcdefghijklmnopqrstuvwxyz"
for prev in " " + abc:
    total = sum(count[prev, c] for c in abc)
    row = [(count[prev, c] + 5) / (total + 130) * 26 for c in abc]
    print("".join(str(max(0, min(8, round(4 + math.log2(p))))) for p in row))
