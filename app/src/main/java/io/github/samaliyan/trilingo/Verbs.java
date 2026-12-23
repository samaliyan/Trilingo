package io.github.samaliyan.trilingo;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Finds the verb to conjugate in each language of a lookup: the typed word (as its infinitive) and the
 * verb translations. Empty when the word is not a verb. Pure Java.
 */
final class Verbs {
    private Verbs() { }

    static boolean isVerbPos(String pos) {
        return pos != null && pos.trim().toLowerCase(Locale.ROOT).startsWith("verb");
    }

    /**
     * True when the word's main meaning is a verb: the first dictionary group of a translation is "verb".
     * ("house" also has a rare verb meaning, but its first group is "noun", so it gets no conjugation.)
     */
    private static boolean hasVerbSense(Lookup l) {
        for (Lookup.Result r : l.results) if (!r.senses.isEmpty() && isVerbPos(r.senses.get(0).pos)) return true;
        return false;
    }

    /** Infinitive in this language for a dictionary term or translation, or null if it is not one. */
    static String infinitive(Lang lang, String text) {
        if (text == null) return null;
        String t = Text.clean(text);
        if (t.isEmpty() || t.length() > 40) return null;
        switch (lang) {
            case DE: {
                String w = t.toLowerCase(Locale.GERMAN);
                return GermanVerbs.analyze(w) != null ? w : null;
            }
            case EN: {
                String w = EnglishVerbs.clean(t);
                return w != null && w.split(" ").length <= 3 ? w : null;
            }
            default: {
                // a half-space typed after the word is not part of it ("آمدن" + ZWNJ)
                String w = Text.unifyPersian(t).replaceAll("^[\\u200c ]+|[\\u200c ]+$", "");
                if (w.isEmpty() || w.split(" ").length > 3) return null;
                return PersianVerbs.analyze(w) != null ? w : null;
            }
        }
    }

    /** The service named a dictionary form of the German word that is not a verb (gleiche → gleich). */
    private static boolean formOfOtherWord(Lookup l, String q) {
        String b = Text.clean(l.baseForm);
        return !b.isEmpty() && !b.equalsIgnoreCase(q) && !b.contains(" ") && infinitive(Lang.DE, b) == null;
    }

    /** A German word with its capital and the meanings of a noun. */
    private static boolean noun(Lookup l, String q) {
        if (!Character.isUpperCase(q.charAt(0))) return false;
        for (Lookup.Result r : l.results) if (!r.senses.isEmpty() && r.senses.get(0).pos.toLowerCase(Locale.ROOT).startsWith("noun")) return true;
        return false;
    }

    /** Language → infinitive, the typed word's language first. Only verbs that can be conjugated are included. */
    static Map<Lang, String> of(Lookup l) {
        Map<Lang, String> out = new LinkedHashMap<>();
        boolean verbSense = hasVerbSense(l);
        String q = Text.clean(l.query);
        int words = q.isEmpty() ? 0 : q.split(" ").length;

        // 1. the typed word
        if (words <= 3) {
            String src = null;
            switch (l.source) {
                case DE:
                    // a form of a built-in verb ("ich gleiche") that the service took as a form of another
                    // word (gleiche → the adjective gleich, translated "same"): no conjugation of gleichen
                    // nor for a noun with the letters of a verb form (die Wand, of winden)
                    if (verbSense || GermanVerbs.isKnownForm(q) && !formOfOtherWord(l, q) && !noun(l, q)) {
                        String base = l.baseForm.isEmpty() ? null : infinitive(Lang.DE, l.baseForm);
                        src = base != null ? base : GermanVerbs.lemma(q);
                    }
                    break;
                case EN:
                    if (verbSense) {
                        String base = l.baseForm.isEmpty() ? null : infinitive(Lang.EN, l.baseForm);
                        src = base != null ? base : EnglishVerbs.lemma(q);
                    }
                    break;
                default:
                    src = infinitive(Lang.FA, q);       // Persian: only infinitives (رفتن, کار کردن)
            }
            if (src != null && Conjugation.of(l.source, src) != null) out.put(l.source, src);
        }

        // 2. the translations: the first verb meaning, else the main translation if it is an infinitive
        boolean isVerb = !out.isEmpty() || verbSense;
        if (!isVerb) return out;
        for (Lookup.Result r : l.results) {
            String v = null;
            for (Lookup.Sense s : r.senses) {
                if (!isVerbPos(s.pos)) continue;
                for (String term : s.terms) {
                    v = infinitive(r.lang, term);
                    if (v != null) break;
                }
                if (v != null) break;
            }
            if (v == null) v = infinitive(r.lang, r.text);
            if (v != null && Conjugation.of(r.lang, v) != null) out.put(r.lang, v);
        }
        return out;
    }
}
