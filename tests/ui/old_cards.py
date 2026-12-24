#!/usr/bin/env python3
"""Puts two cards into a backup file of the app: one as 2.11 saved a word with a meaning chosen, one the learner wrote."""
import json
import sys

CARDS = [
    {"l": "de", "w": "Schloss", "b": "lock, castle, palace\n\u0642\u0641\u0644\u060c \u0642\u0644\u0639\u0647\u060c \u0642\u0635\u0631", "p": 1},
    {"l": "de", "w": "Bank", "b": "bench, bank (my own)"},
]


def notebook(o):
    """The object that holds the cards, wherever it stands in the file."""
    if isinstance(o, dict):
        if isinstance(o.get("cards"), list) and "folders" in o:
            return o
        o = list(o.values())
    for x in o if isinstance(o, list) else []:
        found = notebook(x)
        if found:
            return found
    return None


with open(sys.argv[1], encoding="utf-8") as f:
    data = json.load(f)
nb = notebook(data)
if nb is None:
    sys.exit("no cards in the file")
for c in CARDS:
    nb["cards"].append({"f": "", "s": 1, "a": 1, "d": 1, "i": 0, "r": 0, "x": 0, **c})
with open(sys.argv[1], "w", encoding="utf-8") as f:
    json.dump(data, f, ensure_ascii=False)
