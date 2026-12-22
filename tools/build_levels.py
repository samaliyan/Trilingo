#!/usr/bin/env python3
"""Builds app/src/main/assets/levels_en.txt and levels_de.txt ("word<TAB>A1".."C2", lower case).

Sources (both MIT):
  English: https://github.com/Maximax67/Words-CEFR-Dataset (CEFR-J levels, extended with frequency data)
  German:  https://github.com/ph98/german-cefr-wordlist (levels anchored on FrequencyWords frequencies)
and by hand: tools/levels_fixes.tsv. No source is needed for the rule that a rare English word is no beginner's word.
Usage: python3 tools/build_levels.py <Words-CEFR-Dataset dir> <german-cefr-wordlist dir>
"""
import csv, json, os, re, sys

LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
ASSETS = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets")


def our_words(lang):
    with open(os.path.join(ASSETS, f"words_{lang}.txt"), encoding="utf-8") as f:
        return {line.split("\t")[0].strip().lower() for line in f if line.strip()}


def english(src):
    words = {r["word_id"]: r["word"].lower() for r in csv.DictReader(open(os.path.join(src, "csv", "words.csv"), encoding="utf-8"))}
    best = {}
    for r in csv.DictReader(open(os.path.join(src, "csv", "word_pos.csv"), encoding="utf-8")):
        w = words.get(r["word_id"])
        if not w or not r["level"]:
            continue
        lv = int(float(r["level"]))
        if lv >= 6:            # 6 is also used for "unknown": not shown
            continue
        best[w] = min(best.get(w, 9), lv)
    # the hand-made CEFR-J list adds its words; where both lists have a word, the lower (easier) level is kept
    for r in csv.DictReader(open(os.path.join(src, "datasets", "word_list_cefr.csv"), encoding="utf-8"), delimiter=";"):
        w = r["headword"].lower()
        if r["CEFR"] in LEVELS:
            lv = LEVELS.index(r["CEFR"]) + 1
            best[w] = min(best.get(w, lv), lv) if w in best and best[w] < lv else lv
    return best


def german(src):
    best = {}
    for x in json.load(open(os.path.join(src, "data", "german_cefr_wordlist.json"), encoding="utf-8")):
        if x["level"] in LEVELS:
            w = x["word"].lower()
            best[w] = min(best.get(w, 9), LEVELS.index(x["level"]) + 1)
    return best


# Everyday A1 words the word list puts far too high (Fahrkarte at C1, Apotheke at B2), not in the class plan.
EXTRA_A1 = {"fahrkarte", "apotheke", "ausgang", "eingang", "haltestelle", "post", "kasse"}


def class_words():
    """The German words of the A1 class plan (assets/class_starten_a1.txt), lower case, without der/die/das:
    an A1 course book teaches them, so they are A1 whatever the word list says (it had Banane at B2, Februar
    at B2, dreizehn at C1)."""
    out = set()
    with open(os.path.join(ASSETS, "class_starten_a1.txt"), encoding="utf-8") as f:
        for line in f:
            if not line.startswith("word:"):
                continue
            w = re.sub(r"^(der|die|das)\s+", "", line[5:].split("|")[0].strip())
            if w and " " not in w:
                out.add(w.lower())
    return out | EXTRA_A1


# English: an A1 or A2 word further down the word list than this is at least of the level (the source has jurisdiction,
# psi and satanist at A1). A1 and A2 end where the course ends them (CourseWords.RARE_A1, RARE_A2).
RARE = ((16000, 5), (10000, 4), (6000, 3), (3000, 2))


COMPARED = ("adjective", "adverb", "determiner")


def bases(w):
    """(word, kinds) pairs the ending of w can stand for: umbrellas → umbrella as a noun, bigger → big as an adjective.
    A part that only looks like the word (cower and cow, muster and must, runes and run) does not count."""
    out = []
    if w.endswith("s"):
        out.append((w[:-1], ("noun", "verb")))
        if re.search(r"(s|x|z|ch|sh|o)es$", w):
            out.append((w[:-2], ("noun", "verb")))
        if w.endswith("ies"):
            out.append((w[:-3] + "y", ("noun", "verb")))
    for end, kinds in (("ed", ("verb",)), ("ing", ("verb",)), ("er", COMPARED), ("est", COMPARED)):
        if not w.endswith(end):
            continue
        t = w[:-len(end)]
        out += [(t, kinds), (t + "e", kinds)]
        if t.endswith("i"):
            out.append((t[:-1] + "y", kinds))
        if len(t) > 3 and t[-1] == t[-2]:
            out.append((t[:-1], kinds))
    return [(b, k) for b, k in out if len(b) > 2]


def no_rare(best):
    """The English levels with the rule RARE; a form without its own entry (umbrellas) may stay as low as its word."""
    rank, entries = {}, {}
    with open(os.path.join(ASSETS, "words_en.txt"), encoding="utf-8") as f:
        for i, line in enumerate(f):
            rank.setdefault(line.strip().lower(), i)
    with open(os.path.join(ASSETS, "dict_en.txt"), encoding="utf-8") as f:
        for line in f:
            c = line.rstrip("\n").split("\t")
            entries.setdefault(c[0].lower(), set()).update(x.split(":")[0].split("=")[-1] for x in c[1].split(";"))
    out = {w: lv if lv > 2 else max(lv, next((l for r, l in RARE if rank.get(w, 0) >= r), 1)) for w, lv in best.items()}
    out.update({w: LEVELS.index(lv) + 1 for w, lv in fixes("en").items() if lv in LEVELS})
    for w, lv in best.items():
        if w in entries or out[w] <= lv:
            continue
        low = min((out[b] for b, k in bases(w) if b in out and entries.get(b, set()).intersection(k)), default=9)
        out[w] = max(lv, min(out[w], low))
    return out


def fixes(lang):
    """tools/levels_fixes.tsv: word -> level by hand, "-" for none."""
    out = {}
    with open(os.path.join(os.path.dirname(__file__), "levels_fixes.tsv"), encoding="utf-8") as f:
        for line in f:
            c = line.rstrip("\n").split("\t")
            if not line.startswith("#") and len(c) == 3 and c[0] == lang:
                out[c[1]] = c[2]
    return out


def write(lang, best, a1=()):
    keep = our_words(lang)
    for w in a1:
        best[w] = 1
    keep |= set(a1)
    if lang == "en":
        best = no_rare(best)
    for w, lv in fixes(lang).items():
        best[w] = LEVELS.index(lv) + 1 if lv in LEVELS else 0
    rows = sorted((w, l) for w, l in best.items() if w in keep and 1 <= l <= 6)
    with open(os.path.join(ASSETS, f"levels_{lang}.txt"), "w", encoding="utf-8") as f:
        for w, l in rows:
            f.write(f"{w}\t{LEVELS[l - 1]}\n")
    print(lang, len(rows))


if __name__ == "__main__":
    write("en", english(sys.argv[1]))
    write("de", german(sys.argv[2]), class_words())
