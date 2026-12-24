package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Words with several quite different meanings (در: in · door; شانه: shoulder · comb; Band: band · tape), from
 * assets/meanings.txt: what "Which meaning?" offers for them. The dictionaries alone do not say it: a small word (in) is no
 * meaning among others there, a comb is listed as شانه‌ی مو, and a German word's meanings are not always linked. Pure Java
 * (tested).
 */
final class Homographs {
    private static volatile Homographs loaded;

    private final Map<String, List<Senses.Option>> words = new HashMap<>();

    static Homographs get() {
        return loaded;
    }

    static void set(Homographs h) {
        loaded = h;
    }

    static Homographs read(InputStream in) throws IOException {
        Homographs h = new Homographs();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] f = line.split("\t");
                Lang l = line.startsWith("#") || f.length < 4 ? null : Lang.of(f[0]);
                if (l == null) continue;
                // the languages of the two sides, and the one the choices are in
                Lang left = l == Lang.EN ? Lang.DE : Lang.EN, right = l == Lang.FA ? Lang.DE : Lang.FA;
                List<Senses.Option> all = new ArrayList<>();
                for (int i = 2; i < f.length; i++) {
                    int eq = f[i].indexOf('='), k = f[i].lastIndexOf(':');
                    if (eq < 1 || k < eq) continue;
                    String[] a = f[i].substring(0, eq).split("/"), b = f[i].substring(eq + 1, k).split("/");
                    int h0 = f[i].indexOf('~', k);
                    String kind = f[i].substring(k + 1, h0 < 0 ? f[i].length() : h0);
                    Senses.Option o = l == Lang.FA ? Senses.Option.listed(left, a[0], right, b[0], kind) : Senses.Option.listed(right, b[0], left, a[0], kind);
                    if (h0 > 0) o.hint = f[i].substring(h0 + 1);
                    o.also.put(left, java.util.Arrays.asList(a).subList(1, a.length));
                    o.also.put(right, java.util.Arrays.asList(b).subList(1, b.length));
                    all.add(o);
                }
                h.words.put(key(l, f[1]), Collections.unmodifiableList(all));
            }
        }
        return h;
    }

    private static String key(Lang l, String word) {
        return l.code + "|" + (l == Lang.FA ? Dict.persianKey(Text.clean(word)) : SameLetters.key(l, Text.clean(word)));
    }

    /** The meanings of a word, the most usual first; empty when it is not one of these words. */
    static List<Senses.Option> of(Lang lang, String word) {
        Homographs h = loaded;
        List<Senses.Option> out = h == null || lang == null || word == null ? null : h.words.get(key(lang, word));
        return out == null ? Collections.emptyList() : out;
    }

    /** As above, of a lookup. */
    static List<Senses.Option> of(Lookup l) {
        return l == null ? Collections.emptyList() : of(l.source, l.query);
    }

    /** All the words, "fa|در" (for tests). */
    java.util.Set<String> all() {
        return words.keySet();
    }

    /**
     * The answer with both its translations of one meaning: the two are translated apart, and one may take one meaning, the
     * other another (ساعت: hour · Uhr). The more usual one of the two is shown.
     */
    static Lookup agree(Lookup l) {
        List<Senses.Option> all = l == null || !l.sense.isEmpty() ? Collections.emptyList() : of(l);
        int first = -1;
        for (int i = all.size() - 1; i >= 0; i--) {
            int n = 0, said = 0;
            for (Lookup.Result r : l.results) if (r.lang != l.source) {
                n++;
                if (all.get(i).names(r.lang, r.text)) said++;
            }
            if (n < 2 || said == n) return l;
            if (said > 0) first = i;
        }
        if (first < 0) return l;
        // one of the two words is of no meaning here: another name for the same one, not another meaning
        for (Lookup.Result r : l.results) {
            boolean known = r.lang == l.source;
            for (Senses.Option o : all) known |= o.names(r.lang, r.text);
            if (!known) return l;
        }
        return Senses.choose(l, all.get(first), all.get(first).known, "");
    }

    /** The built-in dictionary's answer for a Persian word, which has no order of its own there: with the most usual meaning. */
    static Lookup usual(Lookup l) {
        List<Senses.Option> all = of(l);
        return all.isEmpty() || Senses.shown(l, all.get(0)) ? l : Senses.choose(l, all.get(0), all.get(0).known, "");
    }

    static boolean same(String a, String b) {
        return a != null && b != null && bare(a).equalsIgnoreCase(bare(b));
    }

    private static String bare(String s) {
        return Text.clean(s).replaceFirst("^(?i)(to|the|a|an|der|die|das) (?=.)", "");
    }
}
