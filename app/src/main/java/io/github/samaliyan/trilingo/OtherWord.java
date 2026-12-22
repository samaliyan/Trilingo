package io.github.samaliyan.trilingo;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Whether a typed answer that is one letter off is another real word (Kirsche for Kirche, zählen for zahlen, desert
 * for dessert) and so a wrong answer, or only a slip of the finger (Kirsch, zahlenn). Another spelling of the same
 * word (grey for gray) is no other word. Pure Java; without the dictionaries nothing is another word.
 */
final class OtherWord {
    private OtherWord() {
    }

    /** The built-in dictionaries and word lists (see Lexicon); null until they are read. */
    static volatile Dict english, german;
    static volatile Words englishWords, germanWords;

    /**
     * True when {@code typed} is a word of its own: one of the dictionary that shares no meaning with
     * {@code expected}, or one of the word list that is not just a form of it (Kirchen for Kirche).
     */
    static boolean is(Lang lang, String expected, String typed) {
        Dict d = lang == Lang.EN ? english : lang == Lang.DE ? german : null;
        String e = bare(lang, expected), t = bare(lang, typed);
        if (d == null || e.isEmpty() || t.isEmpty() || t.equalsIgnoreCase(e)) return false;
        if (lang == Lang.EN && american(e).equals(american(t))) return false;
        Dict.Entry other = d.find(t), own = d.find(e);
        if (other == null || !other.word.equalsIgnoreCase(t)) {
            Words w = lang == Lang.EN ? englishWords : germanWords;
            return w != null && w.known(t) && !form(lang, e, t);
        }
        if (own == null) return !form(lang, e, t);
        if (own == other) return false;
        for (Lang to : lang.targets()) {
            Set<String> mine = terms(own, to);
            for (String term : terms(other, to)) if (mine.contains(term)) return false;
        }
        return true;
    }

    private static Set<String> terms(Dict.Entry e, Lang to) {
        Set<String> out = new HashSet<>();
        List<Lookup.Sense> senses = e.targets.get(to);
        if (senses != null) for (Lookup.Sense s : senses) for (String t : s.terms) out.add(t.toLowerCase(Locale.ROOT));
        return out;
    }

    /** Whether the two differ only in their ending (Kirche, Kirchen; walk, walks) or in an umlaut (Mutter, Mütter). */
    private static boolean form(Lang lang, String a, String b) {
        String x = Words.fold(lang, a), y = Words.fold(lang, b);
        if (x.equals(y)) return true;
        int same = 0;
        while (same < Math.min(x.length(), y.length()) && x.charAt(same) == y.charAt(same)) same++;
        return same >= Math.min(x.length(), y.length()) - 1;
    }

    /** British and American spelling made one: colour and color, realise and realize, travelled and traveled. */
    private static String american(String w) {
        return w.toLowerCase(Locale.ROOT).replace("our", "or").replaceAll("is(e|ed|es|er|ing|ation)$", "iz$1").replace("ll", "l")
                .replaceAll("re$", "er").replaceAll("ence$", "ense").replaceAll("ogue$", "og").replace("grey", "gray");
    }

    /** The word without a German article or an English "to" in front. */
    private static String bare(Lang lang, String word) {
        String w = Text.clean(word == null ? "" : word).replaceAll("[.,!?;:]+$", "");
        if (lang == Lang.DE) return w.replaceFirst("(?i)^(der|die|das)\\s+", "");
        return lang == Lang.EN ? w.replaceFirst("(?i)^to\\s+", "") : w;
    }
}
