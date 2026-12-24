package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * The few other words under a translation in the small window, which has no room for word kinds: only of the kind of the
 * translation itself, and as the built-in dictionary has them when it knows the word. (A translation service adds rare
 * ones: آب · urine, Wasser · to irrigate.) Pure Java.
 */
final class MoreWords {
    static final int MAX = 3;

    private MoreWords() {
    }

    /** {@code own}: the built-in dictionary's answer for the same word, or null. */
    static List<String> of(Lookup.Result r, Lookup own) {
        return of(r, own, new ArrayList<>());
    }

    /** As above, without the words of the meanings not chosen ({@link Senses.Split#others}: no shoulder under comb). */
    static List<String> of(Lookup.Result r, Lookup own, List<Lookup.Sense> others) {
        Lookup.Result o = own == null ? null : own.result(r.lang);
        List<Lookup.Sense> dict = o == null ? new ArrayList<>() : o.senses;
        Lookup.Sense s = with(dict, r);
        if (s == null) s = with(r.senses, r);
        if (s == null) s = !dict.isEmpty() ? dict.get(0) : r.senses.isEmpty() ? null : r.senses.get(0);
        List<String> out = new ArrayList<>();
        if (s != null) for (String t : s.terms)
            if (out.size() < MAX && !same(t, r) && !out.contains(t) && !has(others, t)) out.add(t);
        return out;
    }

    private static Lookup.Sense with(List<Lookup.Sense> senses, Lookup.Result r) {
        for (Lookup.Sense s : senses) for (String t : s.terms) if (same(t, r)) return s;
        return null;
    }

    private static boolean has(List<Lookup.Sense> senses, String term) {
        for (Lookup.Sense s : senses) for (String t : s.terms) if (bare(t).equalsIgnoreCase(bare(term))) return true;
        return false;
    }

    private static boolean same(String term, Lookup.Result r) {
        return r.lang == Lang.FA ? Dict.persianKey(term).equals(Dict.persianKey(r.text)) : bare(term).equalsIgnoreCase(bare(r.text));
    }

    private static String bare(String s) {
        return Text.clean(s).replaceFirst("^(?i)(to|the|a|an|der|die|das) (?=.)", "");
    }
}
