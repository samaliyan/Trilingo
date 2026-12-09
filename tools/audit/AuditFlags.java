package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Automatic checks of one looked-up word's answer (see {@link LookupAudit}): each finding is a short code and
 * an explanation. Pure: it only looks at the facts it is given, so it is unit-tested with made-up answers
 * (tools/audit/AuditTest.java). A flag is a hint for a person to look at, not proof of a bug.
 */
final class AuditFlags {
    private AuditFlags() { }

    static final class Flag {
        final String code, why;

        Flag(String code, String why) {
            this.code = code;
            this.why = why;
        }

        @Override public String toString() {
            return code + ": " + why;
        }
    }

    /** What the app showed for one word. */
    static final class Facts {
        /** The text as typed (without a "de:" prefix). */
        String typed = "";
        /** The answer on screen (null: none). */
        Lookup shown;
        /** The built-in dictionary's entry for exactly this word in the shown source language, or null. */
        Dict.Entry dict;
        /** The source language's word list (may be null). */
        Words words;
        /** The app's own dictionary forms of the word (Resolver.bases). */
        List<String> bases = new ArrayList<>();
        /** Whether the meaning card was loaded at all, and what it said. */
        boolean meaningLoaded;
        boolean meaningEmpty = true;
        /** The word the card is about (its dictionary form when the card is the base form's), its first kind. */
        String meaningLemma = "", meaningKind = "";
        /** The picture shown: what it is of (file name, article title, drawing keywords) and where from. */
        String pictureKeyword = "", pictureSource = "";
        final List<String> errors = new ArrayList<>();
    }

    static final String EMPTY = "EMPTY", UNTRANSLATED = "UNTRANSLATED", LATIN_IN_FA = "LATIN_IN_FA",
            FA_SINGLE = "FA_SINGLE", FA_NOT_IN_DICT = "FA_NOT_IN_DICT", KIND_MISMATCH = "KIND_MISMATCH",
            PICTURE_OFF = "PICTURE_OFF", BASE_FORM_ODD = "BASE_FORM_ODD", PERSIAN_VERB_FORM = "PERSIAN_VERB_FORM",
            FALLBACK = "FALLBACK", NO_MEANING = "NO_MEANING", ERROR = "ERROR";

    /** Every code, in the order the report lists them. */
    static final List<String> ALL = Arrays.asList(EMPTY, ERROR, UNTRANSLATED, LATIN_IN_FA, FA_SINGLE, FA_NOT_IN_DICT,
            PERSIAN_VERB_FORM, KIND_MISMATCH, BASE_FORM_ODD, PICTURE_OFF, NO_MEANING, FALLBACK);

    static List<Flag> check(Facts f) {
        List<Flag> out = new ArrayList<>();
        if (!f.errors.isEmpty()) out.add(new Flag(ERROR, String.join("; ", f.errors)));
        Lookup l = f.shown;
        if (l == null) {
            out.add(new Flag(EMPTY, "no answer at all"));
            return out;
        }
        for (Lookup.Result r : l.results)
            if (Text.clean(r.text).isEmpty()) out.add(new Flag(EMPTY, r.lang.code + ": empty translation"));
        untranslated(f, l, out);
        latinInPersian(l, out);
        persianSingle(f, l, out);
        persianNotInDict(f, l, out);
        persianVerbForm(f, l, out);
        kindMismatch(f, l, out);
        baseFormOdd(f, l, out);
        pictureOff(f, l, out);
        if (f.meaningLoaded && f.meaningEmpty && MeaningSource.word(l) != null)
            out.add(new Flag(NO_MEANING, "no meaning card for \"" + Text.clean(l.query) + "\""));
        if (Services.NAMES[Services.MYMEMORY].equals(l.service))
            out.add(new Flag(FALLBACK, "answered by the backup service (MyMemory): Google failed"));
        return out;
    }

    // ------------------------------------------------------------------ the checks

    /** A translation that only repeats the word (not when the dictionary says the other language writes it so). */
    private static void untranslated(Facts f, Lookup l, List<Flag> out) {
        String q = Text.key(l.query);
        for (Lookup.Result r : l.results) {
            if (r.lang == Lang.FA || !Text.key(r.text).equals(q)) continue;
            if (f.dict != null && dictHas(f.dict, r.lang, l.query)) continue;      // fair → fair, Hotel → hotel
            out.add(new Flag(UNTRANSLATED, r.lang.code + " answer is the word itself: \"" + r.text + "\""));
        }
    }

    private static void latinInPersian(Lookup l, List<Flag> out) {
        Lookup.Result fa = l.result(Lang.FA);
        if (fa != null && hasLatin(fa.text)) out.add(new Flag(LATIN_IN_FA, "Persian main text has Latin letters: \"" + fa.text + "\""));
    }

    /**
     * Persian shows one word without word kinds while the other translation lists kinds (gleich → حتی, English
     * adjective + adverb), or one meaning only while the other has several kinds.
     */
    private static void persianSingle(Facts f, Lookup l, List<Flag> out) {
        if (l.source == Lang.FA || Text.clean(l.query).contains(" ")) return;
        Lookup.Result fa = l.result(Lang.FA), other = l.result(l.source == Lang.DE ? Lang.EN : Lang.DE);
        if (fa == null || other == null) return;
        Set<String> otherKinds = kinds(other.senses);
        if (fa.senses.isEmpty() && !other.senses.isEmpty()) {
            out.add(new Flag(FA_SINGLE, "Persian gives only \"" + fa.text + "\" with no word kinds, " + other.lang.code
                    + " lists " + String.join(", ", otherKinds)));
            return;
        }
        Set<String> faKinds = kinds(fa.senses);
        int terms = 0;
        for (Lookup.Sense s : fa.senses) terms += s.terms.size();
        if (terms <= 1 && otherKinds.size() >= 2)
            out.add(new Flag(FA_SINGLE, "Persian has one meaning (" + fa.text + ", " + String.join("/", faKinds) + ") while "
                    + other.lang.code + " lists " + String.join(", ", otherKinds)));
    }

    /**
     * The built-in dictionary has the word, the other translation agrees with the dictionary, yet the Persian
     * main word is none of the dictionary's Persian words.
     */
    private static void persianNotInDict(Facts f, Lookup l, List<Flag> out) {
        if (f.dict == null || l.source == Lang.FA || Dict.SERVICE.equals(l.service)) return;
        Lookup.Result fa = l.result(Lang.FA);
        Lang otherLang = l.source == Lang.DE ? Lang.EN : Lang.DE;
        Lookup.Result other = l.result(otherLang);
        List<String> dictFa = dictTerms(f.dict, Lang.FA), dictOther = dictTerms(f.dict, otherLang);
        if (fa == null || other == null || dictFa.isEmpty() || dictOther.isEmpty()) return;
        boolean agree = dictHas(f.dict, otherLang, other.text);
        if (!agree && !other.senses.isEmpty())
            for (String t : other.senses.get(0).terms) agree |= dictHas(f.dict, otherLang, t);
        if (!agree) return;
        if (dictHas(f.dict, Lang.FA, fa.text)) return;
        out.add(new Flag(FA_NOT_IN_DICT, "Persian \"" + fa.text + "\" is not in the built-in dictionary's "
                + String.join("، ", dictFa) + " (" + otherLang.code + " \"" + other.text + "\" agrees with the dictionary)"));
    }

    /** A verb shown in Persian as an order or a conjugated form (برو, رانندگی کنید), not the infinitive (رفتن). */
    private static void persianVerbForm(Facts f, Lookup l, List<Flag> out) {
        if (l.source == Lang.FA) return;
        Lookup.Result fa = l.result(Lang.FA);
        if (fa == null) return;
        String main = Text.clean(fa.text);
        if (main.isEmpty() || !Text.hasPersian(main)) return;
        String q = Text.clean(l.query);
        boolean verb = !fa.senses.isEmpty() && kind(fa.senses.get(0).pos).equals("verb");
        if (!verb && l.source == Lang.DE && !q.isEmpty() && Character.isLowerCase(q.charAt(0)) && q.endsWith("n") && f.dict != null) {
            List<Lookup.Sense> d = f.dict.targets.get(Lang.FA);
            verb = d != null && !d.isEmpty() && kind(d.get(0).pos).equals("verb");
        }
        if (!verb && l.source == Lang.EN && q.toLowerCase(Locale.ROOT).startsWith("to ")) verb = true;
        boolean infinitive = PersianVerbs.isVerbInfinitive(main) || PersianVerbs.isInfinitive(lastWord(main));
        boolean order = Polish.infinitive(main) != null;              // روشن کنید: a compound verb's order
        if (verb && !infinitive || order)
            out.add(new Flag(PERSIAN_VERB_FORM, "a verb, but Persian shows \"" + main + "\", not an infinitive (…تن/…دن)"
                    + (order ? "; infinitive would be " + Polish.infinitive(main) : "")));
    }

    /**
     * The meaning card is about another word or another kind than the translation (gleiche: card for the verb
     * gleichen, translation the adjective "same").
     */
    private static void kindMismatch(Facts f, Lookup l, List<Flag> out) {
        if (!f.meaningLoaded || f.meaningEmpty) return;
        Set<String> tk = new LinkedHashSet<>();
        for (Lookup.Result r : l.results) tk.addAll(kinds(r.senses));
        String mk = kind(f.meaningKind);
        if (!mk.isEmpty() && !tk.isEmpty() && !compatible(mk, tk))
            out.add(new Flag(KIND_MISMATCH, "meaning card is a " + mk + " (" + f.meaningLemma + ") but the translations are "
                    + String.join(", ", tk)));
        String lemma = Text.clean(f.meaningLemma), typed = Text.clean(l.query), base = Text.clean(l.baseForm);
        if (!lemma.isEmpty() && !base.isEmpty() && !Text.key(lemma).equals(Text.key(typed))
                && !Text.key(lemma).equals(Text.key(base)) && !Text.key(base).equals(Text.key(typed)))
            out.add(new Flag(KIND_MISMATCH, "meaning card is for \"" + lemma + "\", the service's base form is \"" + base + "\""));
    }

    /** The service's dictionary form is not a word, unrelated to the typed one, or not one the app would derive. */
    private static void baseFormOdd(Facts f, Lookup l, List<Flag> out) {
        String b = Text.clean(l.baseForm), q = Text.clean(l.query);
        if (b.isEmpty() || Text.key(b).equals(Text.key(q))) return;
        Lang src = l.source;
        boolean known = f.words != null && Spelling.known(f.words, b) || f.dict != null && Text.key(f.dict.word).equals(Text.key(b));
        if (f.words != null && !known && src != Lang.FA && !b.contains(" "))
            out.add(new Flag(BASE_FORM_ODD, "base form \"" + b + "\" is not in the " + src.code + " word list"));
        boolean inBases = false;
        for (String x : f.bases) inBases |= Text.key(x).equals(Text.key(b));
        if (!inBases && commonPrefix(b.toLowerCase(Locale.ROOT), q.toLowerCase(Locale.ROOT)) < 2)
            out.add(new Flag(BASE_FORM_ODD, "base form \"" + b + "\" looks unrelated to \"" + q + "\""));
        else if (!inBases && !f.bases.isEmpty())
            out.add(new Flag(BASE_FORM_ODD, "service's base form \"" + b + "\" is none of the app's forms " + f.bases));
    }

    /** The picture is of something none of the word's translations, forms or dictionary words name. */
    private static void pictureOff(Facts f, Lookup l, List<Flag> out) {
        Set<String> kw = tokens(f.pictureKeyword);
        if (kw.isEmpty()) return;
        Set<String> rel = new HashSet<>();
        rel.addAll(tokens(f.typed));
        rel.addAll(tokens(l.query));
        rel.addAll(tokens(l.baseForm));
        rel.addAll(tokens(f.meaningLemma));
        for (String b : f.bases) rel.addAll(tokens(b));
        for (Lookup.Result r : l.results) {
            rel.addAll(tokens(r.text));
            for (Lookup.Sense s : r.senses) for (String t : s.terms) rel.addAll(tokens(t));
        }
        if (f.dict != null)
            for (List<Lookup.Sense> ss : f.dict.targets.values()) for (Lookup.Sense s : ss) for (String t : s.terms) rel.addAll(tokens(t));
        for (String k : kw) for (String r : rel) if (related(k, r)) return;
        out.add(new Flag(PICTURE_OFF, "picture \"" + f.pictureKeyword + "\" (" + f.pictureSource
                + ") shares no word with the word, its forms or its translations"));
    }

    // ------------------------------------------------------------------ helpers

    /** A word kind as one plain word: "adjective", "verb", "noun" …; "" for none. */
    static String kind(String pos) {
        String p = pos == null ? "" : pos.trim().toLowerCase(Locale.ROOT);
        if (p.isEmpty() || p.equals("-") || p.equals("meaning")) return "";
        if (p.startsWith("adj")) return "adjective";
        if (p.startsWith("adv") || p.equals("particle")) return "adverb";
        if (p.contains("verb")) return "verb";                      // auxiliary verb, phrasal verb
        if (p.contains("noun") || p.startsWith("substantiv")) return "noun";
        if (p.startsWith("determiner") || p.startsWith("article")) return "article";
        if (p.startsWith("numeral") || p.equals("number")) return "number";
        return p;
    }

    private static boolean compatible(String k, Set<String> tk) {
        if (tk.contains(k)) return true;
        if (k.equals("article") || k.equals("pronoun")) return tk.contains("article") || tk.contains("pronoun");
        if (k.equals("preposition") || k.equals("conjunction") || k.equals("adverb"))
            return tk.contains("preposition") || tk.contains("conjunction") || tk.contains("adverb");
        return false;
    }

    private static Set<String> kinds(List<Lookup.Sense> senses) {
        Set<String> out = new LinkedHashSet<>();
        for (Lookup.Sense s : senses) {
            String k = kind(s.pos);
            if (!k.isEmpty() && !s.terms.isEmpty()) out.add(k);
        }
        return out;
    }

    static List<String> dictTerms(Dict.Entry e, Lang l) {
        List<String> out = new ArrayList<>();
        List<Lookup.Sense> ss = e == null ? null : e.targets.get(l);
        if (ss != null) for (Lookup.Sense s : ss) for (String t : s.terms) if (!out.contains(t)) out.add(t);
        return out;
    }

    private static boolean dictHas(Dict.Entry e, Lang l, String word) {
        String w = norm(word);
        if (w.isEmpty()) return false;
        for (String t : dictTerms(e, l)) if (norm(t).equals(w)) return true;
        return false;
    }

    /** Compared without case, "to", articles, Persian letter forms and half spaces. */
    private static String norm(String s) {
        String t = Text.unifyPersian(Text.clean(s)).replace("‌", "").toLowerCase(Locale.ROOT);
        return t.replaceFirst("^(to|the|a|an|der|die|das|ein|eine|sich) ", "");
    }

    static boolean hasLatin(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z') return true;
        }
        return false;
    }

    private static String lastWord(String s) {
        int sp = s.lastIndexOf(' ');
        return sp < 0 ? s : s.substring(sp + 1);
    }

    private static int commonPrefix(String a, String b) {
        int n = 0;
        while (n < a.length() && n < b.length() && a.charAt(n) == b.charAt(n)) n++;
        return n;
    }

    private static final Set<String> STOP = new HashSet<>(Arrays.asList("jpg", "jpeg", "png", "svg", "gif", "webp", "tif",
            "tiff", "the", "and", "with", "der", "die", "das", "ein", "eine", "und", "mit", "von", "for", "file", "datei",
            "image", "bild", "photo", "foto", "picture", "drawing", "dem", "den", "des", "auf", "aus", "zum", "zur"));

    /** The words of a text (letters only, 3 or more), small, without file endings and little words. */
    static Set<String> tokens(String s) {
        Set<String> out = new LinkedHashSet<>();
        if (s == null) return out;
        for (String t : Text.unifyPersian(s).replace("‌", "").toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) {
            if (t.length() < 3 || STOP.contains(t)) continue;
            out.add(t);
        }
        return out;
    }

    /** The same word, or the same stem (gleich ~ gleiche, house ~ houses): at least 4 letters in common at the start. */
    static boolean related(String a, String b) {
        if (a.equals(b)) return true;
        int min = Math.min(a.length(), b.length());
        return min >= 4 && commonPrefix(a, b) >= Math.min(5, min);
    }
}
