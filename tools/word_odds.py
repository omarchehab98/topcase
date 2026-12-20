#!/usr/bin/env python3
"""Writes app/src/main/assets/words.txt for core/WordOdds.kt: how often words are used, in alphabetical order.

tools/everyday_words.txt, most used first, carries most of the weight. English text on stdin, such as this computer's
manuals, adds a faint rest: words the system dictionary knows."""
import collections, pathlib, re, sys
here = pathlib.Path(__file__).parent
weight = collections.Counter()
for rank, word in enumerate(dict.fromkeys((here / "everyday_words.txt").read_text().split())):
    weight[word] += 1e6 / (rank + 3)
text = collections.Counter(re.findall(r"(?<![^\s(\"'])[a-z]+(?=[\s.,;:!?)\"'])", sys.stdin.read()))
known = {w.strip() for w in open("/usr/share/dict/words")}
total = sum(text.values())
for word, n in text.items():
    if n >= 3 and len(word) > 2 and (word in known or word.endswith("s") and word[:-1] in known):
        weight[word] += n / total * 5e5
(here / "../app/src/main/assets").mkdir(exist_ok=True)
(here / "../app/src/main/assets/words.txt").write_text("".join(f"{w} {max(1, round(weight[w]))}\n" for w in sorted(weight)))
