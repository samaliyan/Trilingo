package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * German nouns with their article (der / die / das) and plural, from German Wiktionary
 * (see tools/build_data.py). Plural forms are found too (Häuser → das Haus), and compound nouns take
 * the article of their last part (Haustür → die Tür → die Haustür). Pure Java.
 * <p>
 * Format of {@code de_nouns.txt}: {@code Lemma<TAB>gender:Plural;gender:Plural}, gender m, f or n. A noun used
 * only in the plural (die Leute, die Eltern) is written {@code Leute<TAB>p:}: it has no gender (so no article
 * quiz asks for one), and its article is the plural "die".
 */
final class Nouns {
    /** A noun's article(s) and plural. Some nouns have several genders (der See / die See). */
    static final class Info {
        final String noun;
        final List<String> genders;     // "m", "f", "n"; empty for a plural-only noun
        final List<String> plurals;     // same order; "" when there is none
        /** Used only in the plural (die Leute, die Eltern, die Ferien): no gender, no other form. */
        final boolean pluralOnly;
        /**
         * Other plurals of a gender listed already, for a noun with two meanings (die Bank: Banken for banks,
         * Bänke for benches); usually empty. A quiz does not ask such a noun's plural (two answers are right).
         */
        final List<String> also;

        Info(String noun, List<String> genders, List<String> plurals) {
            this(noun, genders, plurals, false);
        }

        Info(String noun, List<String> genders, List<String> plurals, boolean pluralOnly) {
            this(noun, genders, plurals, pluralOnly, new ArrayList<>());
        }

        Info(String noun, List<String> genders, List<String> plurals, boolean pluralOnly, List<String> also) {
            this.noun = noun;
            this.genders = genders;
            this.plurals = plurals;
            this.pluralOnly = pluralOnly;
            this.also = also;
        }

        /** Whether {@code form} is one of the noun's plurals (Bänke and Banken both for Bank). */
        boolean isPlural(String form) {
            return plurals.contains(form) || also.contains(form);
        }

        /** All the noun's plurals, each once, the first one first; empty for an uncountable noun. */
        List<String> allPlurals() {
            List<String> all = new ArrayList<>();
            for (String p : plurals) if (!p.isEmpty() && !all.contains(p)) all.add(p);
            for (String p : also) if (!all.contains(p)) all.add(p);
            return all;
        }

        /** The plurals to show: "Banken / Bänke"; the one plural; or "" (uncountable nouns). */
        String pluralsShown() {
            return String.join(" / ", allPlurals());
        }

        /** "der", "die", "das" or e.g. "der / die"; "die" for a plural-only noun (die Leute) */
        String articles() {
            if (pluralOnly) return "die";
            List<String> a = new ArrayList<>();
            for (String g : genders) {
                String x = article(g);
                if (!a.contains(x)) a.add(x);
            }
            return String.join(" / ", a);
        }

        /** First plural, or "" (uncountable nouns). */
        String plural() {
            for (String p : plurals) if (!p.isEmpty()) return p;
            return "";
        }
    }

    /** The gender code of a noun used only in the plural (die Leute). */
    static final String PLURAL_ONLY = "p";

    static String article(String gender) {
        switch (gender) {
            case "m": return "der";
            case "f": return "die";
            case PLURAL_ONLY: return "die";
            default: return "das";
        }
    }

    private final String[] lemmas;      // sorted
    private final String[] data;        // "m:Plural;f:Plural" per lemma
    private final String[] plurals;     // sorted plural forms
    private final int[] pluralOf;       // index of the lemma for each plural

    Nouns(List<String> lines) {
        List<String[]> rows = new ArrayList<>();
        for (String l : lines) {
            int tab = l.indexOf('\t');
            if (tab > 0) rows.add(new String[]{l.substring(0, tab), l.substring(tab + 1)});
        }
        rows.sort((a, b) -> a[0].compareTo(b[0]));
        lemmas = new String[rows.size()];
        data = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            lemmas[i] = rows.get(i)[0];
            data[i] = rows.get(i)[1];
        }
        List<long[]> pl = new ArrayList<>();
        List<String> plWords = new ArrayList<>();
        for (int i = 0; i < data.length; i++) {
            for (String part : data[i].split(";")) {
                int c = part.indexOf(':');
                if (c < 0) continue;
                String p = part.substring(c + 1);
                if (!p.isEmpty() && !p.equals(lemmas[i])) {
                    plWords.add(p);
                    pl.add(new long[]{plWords.size() - 1, i});
                }
            }
        }
        Integer[] order = new Integer[plWords.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> plWords.get(a).compareTo(plWords.get(b)));
        plurals = new String[order.length];
        pluralOf = new int[order.length];
        for (int i = 0; i < order.length; i++) {
            plurals[i] = plWords.get(order[i]);
            pluralOf[i] = (int) pl.get(order[i])[1];
        }
    }

    static Nouns read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) if (!line.isEmpty()) lines.add(line);
        }
        return new Nouns(lines);
    }

    int size() {
        return lemmas.length;
    }

    private Info info(int i, String shownAs) {
        List<String> g = new ArrayList<>(), p = new ArrayList<>(), also = new ArrayList<>();
        boolean pluralOnly = false;
        for (String part : data[i].split(";")) {
            int c = part.indexOf(':');
            if (c <= 0) continue;
            String gender = part.substring(0, c);
            if (gender.equals(PLURAL_ONLY)) {
                pluralOnly = true;
                continue;
            }
            String plural = part.substring(c + 1);
            int at = g.indexOf(gender);
            if (at < 0) {
                g.add(gender);
                p.add(plural);
            } else if (p.get(at).isEmpty()) {
                p.set(at, plural);
            } else if (!plural.isEmpty() && !plural.equals(p.get(at)) && !also.contains(plural)) {
                also.add(plural);       // a second plural of the same gender (die Bank: Banken, Bänke)
            }
        }
        // a noun with a singular too keeps its genders (the plural-only mark then says nothing more)
        if (!g.isEmpty()) return new Info(shownAs, g, p, false, also);
        return pluralOnly ? new Info(shownAs, g, p, true) : null;
    }

    /** The noun whose plural is spelled {@code form} (die Bremsen → Bremse), or null when it is no plural. */
    Info pluralOf(String form) {
        int j = Arrays.binarySearch(plurals, form);
        return j >= 0 ? info(pluralOf[j], lemmas[pluralOf[j]]) : null;
    }

    /**
     * The noun whose form (not the noun itself) a word typed with its capital is, when that word is no German
     * infinitive (Stifte: Stift; not Heute, a noun as it is, nor Essen or Fallen, verbs used as nouns); else null.
     * Such a word is read as the noun, though a verb form has the same letters (ich stifte).
     */
    String formOf(String typed) {
        String w = Text.clean(typed);
        if (w.length() < 3 || w.contains(" ") || !Character.isUpperCase(w.charAt(0))) return null;
        Info n = exact(w);
        if (n == null || n.noun.equals(w) || GermanVerbs.isInfinitive(w.toLowerCase(java.util.Locale.GERMAN))) return null;
        return n.noun;
    }

    /** The noun exactly as written (singular or plural form), without guessing compounds; null if unknown. */
    Info exact(String noun) {
        int i = Arrays.binarySearch(lemmas, noun);
        if (i >= 0) return info(i, lemmas[i]);
        int j = Arrays.binarySearch(plurals, noun);
        if (j >= 0) return info(pluralOf[j], lemmas[pluralOf[j]]);
        return null;
    }

    /**
     * Article and plural for a German noun (any capitalisation; singular or plural form; compounds).
     * Null when it is not a known noun.
     */
    Info lookup(String word) {
        String w = Text.clean(word);
        if (w.length() < 2 || w.contains(" ") || !w.matches("[A-Za-zÄÖÜäöüß-]+")) return null;
        String cap = Character.toUpperCase(w.charAt(0)) + w.substring(1);
        Info i = exact(cap);
        if (i != null) return i;
        // compound: the longest known last part decides (Haustür → Tür); both parts at least 3 letters
        for (int k = 3; k <= cap.length() - 3; k++) {
            String tail = Character.toUpperCase(cap.charAt(k)) + cap.substring(k + 1);
            String head = cap.substring(0, k);
            int li = Arrays.binarySearch(lemmas, tail);
            if (li >= 0) {
                Info t = info(li, lemmas[li]);
                if (t == null) return null;
                return new Info(cap, t.genders, joined(head, t.plurals), t.pluralOnly, joined(head, t.also));
            }
            int pi = Arrays.binarySearch(plurals, tail);
            if (pi >= 0) {
                Info t = info(pluralOf[pi], lemmas[pluralOf[pi]]);
                if (t == null) return null;
                return new Info(head + lemmas[pluralOf[pi]].toLowerCase(Locale.GERMAN), t.genders, joined(head, t.plurals),
                        t.pluralOnly, joined(head, t.also));
            }
        }
        return null;
    }

    /** A compound's plurals: its first part before each plural of its last part (Garten + Bänke → Gartenbänke). */
    private static List<String> joined(String head, List<String> plurals) {
        List<String> out = new ArrayList<>();
        for (String p : plurals) out.add(p.isEmpty() ? "" : head + p.toLowerCase(Locale.GERMAN));
        return out;
    }
}
