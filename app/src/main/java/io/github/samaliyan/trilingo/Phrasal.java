package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Verb families. English: phrasal verbs of a verb (give → give up, give in …) from a built-in list with
 * short meanings. German has no phrasal verbs, but its prefix verbs work the same way
 * (kommen → ankommen, mitkommen, bekommen …); they are found in the German word list. Pure Java.
 */
final class Phrasal {
    /** A phrasal / prefix verb and its meaning ("" when it still has to be looked up). */
    static final class Entry {
        final String verb, meaning;
        /** Its translations, "" when the list has none (prefix verbs). */
        final String german, persian;

        Entry(String verb, String meaning) {
            this(verb, meaning, "", "");
        }

        Entry(String verb, String meaning, String german, String persian) {
            this.verb = verb;
            this.meaning = meaning;
            this.german = german;
            this.persian = persian;
        }
    }

    private final Map<String, List<Entry>> english = new LinkedHashMap<>();

    Phrasal(List<String> lines) {
        for (String line : lines) {
            String l = line.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            String[] f = l.split("\\|");
            if (f.length < 2 || f[0].isEmpty()) continue;
            String verb = f[0].trim().toLowerCase(Locale.ROOT);
            String base = verb.split(" ")[0];
            english.computeIfAbsent(base, k -> new ArrayList<>())
                    .add(new Entry(verb, f[1].trim(), f.length > 3 ? f[2].trim() : "", f.length > 3 ? f[3].trim() : ""));
        }
    }

    static Phrasal read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) lines.add(line);
        }
        return new Phrasal(lines);
    }

    /** Phrasal verbs of an English verb ("give" or "give up" → all "give …"). */
    List<Entry> english(String verb) {
        String v = EnglishVerbs.clean(verb);
        if (v == null) return new ArrayList<>();
        List<Entry> l = english.get(v.split(" ")[0]);
        return l == null ? new ArrayList<>() : new ArrayList<>(l);
    }

    /** The words after the verb in the whole list: up, for, forward, to … */
    java.util.Set<String> small() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (List<Entry> l : english.values()) for (Entry e : l) {
            String[] w = e.verb.split(" ");
            out.addAll(java.util.Arrays.asList(w).subList(1, w.length));
        }
        return out;
    }

    /** Meaning of an English phrasal verb ("give up"), or null. */
    String meaning(String phrasal) {
        Entry e = entry(phrasal);
        return e == null ? null : e.meaning;
    }

    /** The phrasal verb of the list ("to look for" too, though "for" is no usual particle of a verb), or null. */
    private Entry entry(String phrasal) {
        String v = Text.clean(phrasal).toLowerCase(Locale.ROOT);
        if (v.startsWith("to ")) v = v.substring(3);
        if (!v.contains(" ")) return null;
        for (Entry e : english.getOrDefault(v.split(" ")[0], new ArrayList<>())) if (e.verb.equals(v)) return e;
        return null;
    }

    /** An answer without internet for a phrasal verb of the list as it is written (get up → aufstehen, بلند شدن), or null. */
    Lookup lookup(String typed, long now) {
        Entry e = entry(typed);
        if (e == null || e.german.isEmpty() || e.persian.isEmpty()) return null;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : Lang.EN.targets()) {
            List<String> terms = java.util.Arrays.asList((t == Lang.DE ? e.german : e.persian).split(", "));
            rs.add(new Lookup.Result(t, terms.get(0), java.util.Collections.singletonList(new Lookup.Sense("verb", terms))));
        }
        return new Lookup(Text.clean(typed), Lang.EN, rs, Dict.SERVICE, now);
    }

    /**
     * The service's answer for a phrasal verb of the list, opened with the list's first meaning in its own words: put
     * on as wear (anziehen · پوشیدن), not the service's word-for-word قرار دادن, nor its translation of the English
     * meaning (give up, "to stop trying": "aufhören, es zu versuchen"). The other meanings are a tap away under "Which
     * meaning?". Of a verb with one meaning a word that the list has stays. The service's words stay below.
     */
    Lookup ownWords(Lookup res) {
        Lookup own = res.source == Lang.EN && res.sense.isEmpty() ? lookup(res.query, res.time) : null;
        if (own == null) return res;
        Map<Lang, String> by = new java.util.EnumMap<>(Lang.class);
        for (Lookup.Result r : own.results) by.put(r.lang, r.text);
        List<Senses.Option> options = Senses.of(res, meaning(res.query));
        if (!options.isEmpty() && options.get(0).verb) return Senses.choose(res, options.get(0), by, Senses.gloss(options.get(0)));
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : res.results) {
            Lookup.Result o = own.result(r.lang);
            rs.add(o == null || Polish.has(o.senses, r.text) ? r : Polish.leading(r, o.text, o.senses));
        }
        return new Lookup(res.query, res.source, rs, res.service, res.time, res.suggestion, res.baseForm, res.sense);
    }

    static final String[] PREFIXES = {"ab", "an", "auf", "aus", "bei", "ein", "fest", "fort", "her", "herein",
            "heraus", "hin", "los", "mit", "nach", "vor", "vorbei", "weg", "weiter", "zu", "zurück", "zusammen",
            "be", "emp", "ent", "er", "ge", "miss", "ver", "zer", "über", "unter", "um", "durch", "wieder"};

    /**
     * German verbs made of a prefix and this verb that are in the word list (common ones), most frequent
     * first: kommen → ankommen, bekommen, mitkommen … The verb's own prefix is removed first (ankommen → kommen).
     */
    static List<Entry> german(String infinitive, Words de, int max) {
        List<Entry> out = new ArrayList<>();
        GermanVerbs.Parts p = GermanVerbs.analyze(infinitive);
        if (p == null || de == null) return out;
        String base = p.base;
        // "gekommen" is the participle of kommen, not a prefix verb
        Conjugation c = GermanVerbs.conjugate(base);
        String participle = "";
        if (c != null) for (Conjugation.Info i : c.info) if (i.label.equals("Participle")) participle = i.value;
        List<int[]> found = new ArrayList<>();
        List<String> verbs = new ArrayList<>();
        for (String pre : PREFIXES) {
            String v = pre + base;
            int r = de.rank(v);
            if (r >= 0 && !v.equals(base) && !v.equals(participle)) {
                found.add(new int[]{r, verbs.size()});
                verbs.add(v);
            }
        }
        found.sort((a, b) -> Integer.compare(a[0], b[0]));
        for (int[] f : found) {
            if (out.size() >= max) break;
            out.add(new Entry(verbs.get(f[1]), ""));
        }
        return out;
    }
}
