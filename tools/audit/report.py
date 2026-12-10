#!/usr/bin/env python3
"""Lookup audit report: tools/audit/LookupAudit's JSON lines -> one Markdown page, grouped by flag.

Usage: report.py lookups.jsonl [status.json] > report.md
"""
import json
import sys
from collections import OrderedDict

ORDER = ["EMPTY", "ERROR", "UNTRANSLATED", "LATIN_IN_FA", "FA_SINGLE", "FA_NOT_IN_DICT", "PERSIAN_VERB_FORM",
         "FA_KIND", "KIND_MISMATCH", "BASE_FORM_ODD", "PICTURE_OFF", "NO_MEANING", "FALLBACK"]
MEANS = {
    "EMPTY": "no answer at all, or an empty translation",
    "ERROR": "a request failed or a step crashed",
    "UNTRANSLATED": "a translation only repeats the word",
    "LATIN_IN_FA": "the Persian main text has Latin letters",
    "FA_SINGLE": "Persian gives one word without word kinds (or one meaning) while the other language lists kinds",
    "FA_NOT_IN_DICT": "the built-in dictionary has the word and agrees with the other translation, "
                      "but the Persian main word is none of its Persian words",
    "PERSIAN_VERB_FORM": "a verb shown in Persian as an order or conjugated form, not the infinitive",
    "FA_KIND": "the Persian main word is of another word kind than the translation "
               "(a verb shown as no verb, a noun as a verb, an adjective as an infinitive)",
    "KIND_MISMATCH": "the meaning card is about another word or word kind than the translation",
    "BASE_FORM_ODD": "the service's dictionary form is unknown, unrelated or none of the app's own forms",
    "PICTURE_OFF": "the picture's file name / article / drawing keywords share no word with the word or its translations",
    "NO_MEANING": "no meaning card",
    "FALLBACK": "answered by the backup service (Google failed)",
}
# long lists of little interest: only the words, not each full answer
SHORT = {"NO_MEANING", "FALLBACK"}


def senses(ss):
    return "; ".join("%s: %s" % (s.get("kind") or "?", ", ".join(s.get("terms", []))) for s in ss or [])


def results(rs):
    out = []
    for lang, r in (rs or {}).items():
        line = "**%s** %s" % (lang, r.get("text", ""))
        if r.get("senses"):
            line += " (%s)" % senses(r["senses"])
        out.append(line)
    return out


def answer(r):
    """The word's full answer as Markdown list lines."""
    lines = []
    head = "source %s (%s)" % (r.get("source"), r.get("source_by"))
    if r.get("forced"):
        head += ", chosen " + r["forced"]
    if r.get("service"):
        head += ", " + r["service"]
    if r.get("base_form"):
        head += ", base form *%s*" % r["base_form"]
    if r.get("suggestion"):
        head += ", did you mean *%s*" % r["suggestion"]
    if r.get("chosen_sense"):
        head += ", meaning *%s*" % r["chosen_sense"]
    if r.get("prepared") and r.get("prepared") != r.get("query"):
        head += ", looked up as *%s*" % r["prepared"]
    lines.append(head)
    for x in results(r.get("results")):
        lines.append(x)
    inst = r.get("instant")
    if inst:
        lines.append("instant (%s, %s): %s" % (inst.get("service"),
                                               "replaced" if inst.get("replaced_by_service") else "kept",
                                               " · ".join(results(inst.get("results")))))
    d = r.get("dict")
    if d:
        lines.append("dictionary *%s*: %s" % (d.get("word"), " · ".join(
            "%s: %s" % (k, senses(v)) for k, v in d.items() if k != "word")))
    if r.get("kinds"):
        lines.append("kinds: %s%s" % (" · ".join(r["kinds"]), (" (shown: %s)" % r["shown_kind"]) if r.get("shown_kind") else ""))
    if r.get("sense_options"):
        lines.append("which meaning: " + " · ".join(r["sense_options"]))
    if r.get("app_base_forms"):
        lines.append("app's forms: " + ", ".join(r["app_base_forms"]))
    m = r.get("meaning")
    if m:
        note = (" (%s)" % m["note"]) if m.get("note") else ""
        lines.append("meaning card: *%s*%s, %s: %s" % (m.get("lemma"), note, m.get("kind") or "-",
                                                       (m.get("definition") or "(none)")[:200]))
    p = r.get("picture")
    if p:
        if p.get("image"):
            lines.append("picture: %s from %s (%s)" % (p.get("keyword"), p.get("source"), p.get("keyword_from")))
        elif p.get("source"):
            lines.append("picture: %s" % p.get("source"))
        elif p.get("searches"):
            lines.append("picture (%s): would search %s" % (p.get("mode"), ", ".join(p["searches"][:6])))
    if r.get("errors"):
        lines.append("errors: " + "; ".join(r["errors"]))
    if r.get("google_errors"):
        lines.append("why Google failed: " + "; ".join(r["google_errors"]))
    return lines


def main():
    rows = [json.loads(l) for l in open(sys.argv[1], encoding="utf-8") if l.strip()]
    status = {}
    if len(sys.argv) > 2:
        try:
            status = json.load(open(sys.argv[2], encoding="utf-8"))
        except (OSError, ValueError):
            status = {}
    by = OrderedDict((c, []) for c in ORDER)
    clean = []
    for r in rows:
        codes = []
        for f in r.get("flags", []):
            by.setdefault(f["code"], [])
            if f["code"] not in codes:
                by[f["code"]].append(r)
                codes.append(f["code"])
        if not codes:
            clean.append(r)
    o = []
    o.append("# Lookup audit")
    o.append("")
    if status:
        o.append("%s of %s words looked up (%s network, pictures %s, meaning cards %s), %s min."
                 % (status.get("words_done"), status.get("words_total"), status.get("network"), status.get("pictures"),
                    "on" if status.get("meanings") else "off", status.get("minutes")))
        if status.get("stopped_early"):
            o.append("")
            o.append("**Stopped early: %s.**" % status.get("stop_reason"))
        if status.get("blocks"):
            o.append("")
            o.append("Blocks: " + "; ".join(status.get("block_log", [])))
        o.append("")
        o.append("Requests: " + ", ".join("%s %s" % kv for kv in sorted(status.get("requests", {}).items())))
    else:
        o.append("%d words." % len(rows))
    o.append("")
    o.append("Flags are hints for a person to check, not proof of a bug. Without flags: %d of %d words." % (len(clean), len(rows)))
    o.append("")
    o.append("| Flag | Words | Meaning |")
    o.append("|---|---:|---|")
    for c, rs in by.items():
        if rs:
            o.append("| [%s](#%s) | %d | %s |" % (c, c.lower(), len(rs), MEANS.get(c, "")))
    for c, rs in by.items():
        if not rs:
            continue
        o.append("")
        o.append("## %s" % c)
        o.append("")
        o.append("%s. %d words." % (MEANS.get(c, ""), len(rs)))
        o.append("")
        if c in SHORT:
            o.append(", ".join("`%s`" % r["query"] for r in rs))
            continue
        for r in rs:
            why = [f["why"] for f in r.get("flags", []) if f["code"] == c]
            others = sorted({f["code"] for f in r.get("flags", []) if f["code"] != c})
            o.append("### `%s`%s" % (r["query"], ("  (also: %s)" % ", ".join(others)) if others else ""))
            o.append("")
            for w in why:
                o.append("> " + w)
            o.append("")
            for line in answer(r):
                o.append("- " + line)
            o.append("")
    o.append("")
    o.append("## Without flags")
    o.append("")
    o.append(", ".join("`%s`" % r["query"] for r in clean) or "(none)")
    print("\n".join(o))


if __name__ == "__main__":
    main()
