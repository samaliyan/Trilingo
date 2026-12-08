package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tidies the translation service's answer for one word with the built-in dictionaries and word lists:
 * <ul>
 * <li>a Persian verb as its infinitive (gehen → رفتن, not the order برو; drive → رانندگی کردن, not
 * رانندگی کنید), when the answer's own word list has the infinitive;</li>
 * <li>the meaning the dictionary gives first when the service's first word is another one it also lists
 * (Tisch → میز, not جدول, the table of a spreadsheet; Apfel → سیب, not اپل, the company);</li>
 * <li>small letters where the language writes them (Haus → house, not House; also → auch, not Auch), a
 * capital only for a German noun.</li>
 * </ul>
 * Pure Java (tested).
 */
final class Polish {
    private final Dict enDict, deDict;
    private final Words en, de;
    private final Nouns nouns;

    Polish(Dict enDict, Dict deDict, Words en, Words de, Nouns nouns) {
        this.enDict = enDict;
        this.deDict = deDict;
        this.en = en;
        this.de = de;
        this.nouns = nouns;
    }

    Lookup apply(Lookup l) {
        if (l == null || l.results.isEmpty()) return l;
        String q = Text.clean(l.query);
        boolean word = !q.isEmpty() && q.split(" ").length <= 3;
        if (!word) return l;
        List<Lookup.Result> rs = new ArrayList<>();
        boolean changed = false;
        for (Lookup.Result r : l.results) {
            String main = r.text;
            if (r.lang == Lang.FA) main = persian(l, r, main);
            else main = cased(l, r, main);
            if (!main.equals(r.text)) {
                changed = true;
                rs.add(new Lookup.Result(r.lang, main, r.senses));
            } else rs.add(r);
        }
        return changed ? new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense) : l;
    }

    private String persian(Lookup l, Lookup.Result r, String main) {
        // the dictionary's first meaning, when the service lists it too but put another one first
        Dict d = l.source == Lang.DE ? deDict : l.source == Lang.EN ? enDict : null;
        Dict.Entry e = d == null ? null : d.find(Text.clean(l.query));
        if (e != null && e.word.equalsIgnoreCase(Text.clean(l.query))) {
            List<Lookup.Sense> fa = e.targets.get(Lang.FA);
            String first = fa == null || fa.isEmpty() || fa.get(0).terms.isEmpty() ? null : fa.get(0).terms.get(0);
            if (first != null && !same(first, main) && !listed(fa, main)
                    // the service lists the dictionary's word too; or it gave no list at all and its word is an
                    // order (go → برو), or German went through English and lost its meaning: a verb (anziehen →
                    // put on → قرار دادن), or a word whose English is the dictionary's too (Tisch → table → جدول).
                    // Otherwise the service's word stays: the dictionary's first word may be another meaning
                    // (Termin → appointment → قرار ملاقات, not the date خرما; Strom → electricity → برق, not جریان).
                    && (listed(r.senses, first) || r.senses.isEmpty() && (infinitive(fa.get(0), first) && !main.endsWith("ن")
                    || l.source == Lang.DE && (germanVerb(l.query, fa) || sameEnglish(l, e))))) main = first;
        }
        // a German noun the service gave a verb for, through English (Übung → exercise → ورزش کردن, "to do
        // sports"): the dictionary's first noun (تمرین)
        if (e != null && l.source == Lang.DE && e.word.equalsIgnoreCase(Text.clean(l.query)) && germanNoun(l.query, e)
                && PersianVerbs.isVerbInfinitive(main)) {
            List<Lookup.Sense> fa = e.targets.get(Lang.FA);
            if (fa != null && !listedAs(fa, main, "noun")) for (Lookup.Sense s : fa) {
                if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith("noun")) continue;
                for (String t : s.terms) if (!PersianVerbs.isVerbInfinitive(t)) return t;
            }
        }
        // a German verb the service gave a noun for (einsteigen → board → تخته): the dictionary's verb
        if (e != null && l.source == Lang.DE && !main.endsWith("ن") && e.word.equalsIgnoreCase(Text.clean(l.query))
                && Text.clean(l.query).toLowerCase(Locale.ROOT).endsWith("n")) {
            List<Lookup.Sense> fa = e.targets.get(Lang.FA);
            if (fa != null) for (Lookup.Sense s : fa) {
                if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith("verb")) continue;
                for (String t : s.terms) if (t.endsWith("ن")) return t;
            }
        }
        // a verb (its first kind is verb): the infinitive (…ن), not an order (برو، رانندگی کنید)
        boolean verb = !r.senses.isEmpty() && r.senses.get(0).pos != null && r.senses.get(0).pos.toLowerCase(Locale.ROOT).startsWith("verb");
        if (verb && !main.endsWith("ن")) {
            for (Lookup.Sense s : r.senses) {
                if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith("verb")) continue;
                for (String t : s.terms) {
                    if (t.endsWith("ن") && (t.endsWith("تن") || t.endsWith("دن") || t.endsWith("یدن") || t.endsWith("ستن"))) {
                        return t;
                    }
                }
            }
        }
        // without word kinds (a phrase): "روشن کنید" → "روشن کردن"
        if (!main.endsWith("ن")) {
            String inf = infinitive(main);
            if (inf != null && (verb || r.senses.isEmpty())) return inf;
        }
        return main;
    }

    /** "رانندگی کنید" → "رانندگی کردن", "برو" stays (no general rule for the stem). */
    static String infinitive(String fa) {
        String t = Text.clean(fa);
        String[][] endings = {{" کنید", " کردن"}, {" کن", " کردن"}, {" شوید", " شدن"}, {" شو", " شدن"}, {" دهید", " دادن"},
                {" بدهید", " دادن"}, {" بزنید", " زدن"}, {" بگیرید", " گرفتن"}};
        for (String[] e : endings) if (t.endsWith(e[0])) return t.substring(0, t.length() - e[0].length()) + e[1];
        return null;
    }

    private String cased(Lookup l, Lookup.Result r, String main) {
        String t = Text.clean(main);
        if (t.isEmpty() || t.contains(" ") || !Character.isUpperCase(t.charAt(0))) return main;
        // the word typed with a capital in English is a name or the start of a sentence: kept
        if (l.source == Lang.EN && Character.isUpperCase(Text.clean(l.query).charAt(0))) return main;
        String low = t.toLowerCase(Locale.ROOT);
        String q = Text.clean(l.query);
        if (r.lang == Lang.EN) {
            // from a German common noun (Haus, Tisch) or a German word in small letters: not a name
            boolean common = l.source == Lang.DE && (Character.isLowerCase(q.charAt(0)) || nouns != null && nouns.exact(q) != null);
            return common && en != null && en.known(low) ? low : main;
        }
        if (r.lang == Lang.DE) {
            // a German word keeps its capital only as a noun (or a name: then the list does not have it small)
            boolean noun = nouns != null && nouns.exact(t) != null;
            boolean small = l.source == Lang.FA || l.source == Lang.EN && Character.isLowerCase(q.charAt(0));
            return !noun && small && de != null && de.known(low) ? low : main;
        }
        return main;
    }

    /** A Persian infinitive (رفتن، خوردن), not a noun that only ends in ن (جریان، نردبان). */
    private static boolean infinitive(Lookup.Sense s, String t) {
        return (t.endsWith("دن") || t.endsWith("تن")) && (s.pos == null || s.pos.toLowerCase(Locale.ROOT).startsWith("verb"));
    }

    /** Whether the service's English answer is the dictionary entry's first English word (the same meaning). */
    private static boolean sameEnglish(Lookup l, Dict.Entry e) {
        Lookup.Result en = l.result(Lang.EN);
        List<Lookup.Sense> s = e.targets.get(Lang.EN);
        return en != null && s != null && !s.isEmpty() && !s.get(0).terms.isEmpty()
                && Text.clean(en.text).equalsIgnoreCase(Text.clean(s.get(0).terms.get(0)));
    }

    /** A German verb (small letters, …n) whose dictionary meanings start with a verb. */
    private static boolean germanVerb(String query, List<Lookup.Sense> fa) {
        String q = Text.clean(query);
        return !q.isEmpty() && Character.isLowerCase(q.charAt(0)) && q.endsWith("n")
                && fa.get(0).pos != null && fa.get(0).pos.toLowerCase(Locale.ROOT).startsWith("verb");
    }

    /** A German noun: written with a capital, known as a noun, or the dictionary's first meaning is a noun. */
    private boolean germanNoun(String query, Dict.Entry e) {
        String q = Text.clean(query);
        if (q.isEmpty() || q.contains(" ")) return false;
        if (Character.isUpperCase(q.charAt(0)) || nouns != null && nouns.exact(q) != null) return true;
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        return fa != null && !fa.isEmpty() && fa.get(0).pos != null && fa.get(0).pos.toLowerCase(Locale.ROOT).startsWith("noun");
    }

    private static boolean listedAs(List<Lookup.Sense> senses, String term, String kind) {
        for (Lookup.Sense s : senses) {
            if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith(kind)) continue;
            for (String t : s.terms) if (same(t, term)) return true;
        }
        return false;
    }

    private static boolean listed(List<Lookup.Sense> senses, String term) {
        if (senses == null) return false;
        for (Lookup.Sense s : senses) for (String t : s.terms) if (same(t, term)) return true;
        return false;
    }

    private static boolean same(String a, String b) {
        return Text.unifyPersian(Text.clean(a)).equals(Text.unifyPersian(Text.clean(b)));
    }
}
