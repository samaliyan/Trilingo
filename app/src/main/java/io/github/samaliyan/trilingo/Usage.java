package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A word in real use, as Reverso Context shows it: sentences with the word in any of its forms, also when it
 * is split up — "Ich stehe um sieben Uhr auf" for aufstehen, "She gave it up" for give up, "Ich freue mich"
 * for sich freuen, "die Häuser" for Haus — not only the dictionary form written as it is. Pure Java.
 *
 * A form is a list of words that must come in this order in one clause (no comma or full stop between them);
 * auxiliaries (habe, will, am …) are left out, so any tense with the form matches.
 */
final class Usage {
    private Usage() {}

    /** Most words between the parts of a split form (the German particle at the clause's end). */
    static final int GAP = 10;

    private static final Set<String> AUX = new java.util.HashSet<>(java.util.Arrays.asList(
            "habe", "hast", "hat", "haben", "habt", "bin", "bist", "ist", "sind", "seid", "werde", "wirst", "wird",
            "werden", "werdet", "am", "is", "are", "was", "were", "have", "has", "had", "will", "shall", "be", "been"));
    /** Reflexive pronouns: any of them may stand in a form (freue mich, freust dich). */
    private static final Set<String> REFLEXIVE = new java.util.HashSet<>(java.util.Arrays.asList(
            "mich", "dich", "sich", "uns", "euch", "myself", "yourself", "himself", "herself", "itself", "ourselves", "themselves"));

    /**
     * The forms of a verb: from its conjugation table (each tense's forms without the auxiliaries and the
     * reflexive pronoun), and the infinitive (with "zu" inside a German separable verb: aufzustehen).
     */
    static List<List<String>> verbForms(Conjugation c) {
        Set<List<String>> out = new LinkedHashSet<>();
        String inf = c.verb.replaceFirst("^(sich|to) ", "");
        out.add(words(inf));
        GermanVerbs.Parts p = c.lang == Lang.DE ? GermanVerbs.analyze(c.verb) : null;
        if (p != null && p.sep != null && !p.sep.isEmpty()) out.add(java.util.Collections.singletonList(p.sep + "zu" + p.base));
        for (Conjugation.Tense t : c.tenses)
            for (String f : t.forms) {
                List<String> w = new ArrayList<>();
                for (String x : words(f)) {
                    String low = x.toLowerCase(Locale.ROOT);
                    if (!AUX.contains(low) && !REFLEXIVE.contains(low) && !low.equals("sie")) w.add(x);
                }
                if (!w.isEmpty()) out.add(w);
            }
        return new ArrayList<>(out);
    }

    /** The forms of a German noun: singular and plural, with the endings of the genitive and the dative plural. */
    static List<List<String>> germanNounForms(String noun, List<String> plurals) {
        Set<String> f = new LinkedHashSet<>();
        String n = noun.replaceFirst("^(der|die|das) ", "");
        f.add(n);
        if (n.matches(".*(s|ß|x|z)")) f.add(n + "es");
        else f.add(n + "s");
        for (String p : plurals) {
            if (p == null || p.isEmpty()) continue;
            f.add(p);
            if (!p.matches(".*[ns]")) f.add(p + "n");
        }
        List<List<String>> out = new ArrayList<>();
        for (String x : f) out.add(java.util.Collections.singletonList(x));
        return out;
    }

    /** The forms of an English noun: singular and plural (box → boxes, city → cities). */
    static List<List<String>> englishNounForms(String noun) {
        String n = noun.toLowerCase(Locale.ROOT).replaceFirst("^(a|an|the) ", "");
        String pl = n.matches(".*(s|x|z|ch|sh)") ? n + "es" : n.matches(".*[^aeiou]y") ? n.substring(0, n.length() - 1) + "ies" : n + "s";
        List<List<String>> out = new ArrayList<>();
        out.add(words(n));
        List<String> p = words(n);
        p.set(p.size() - 1, words(pl).get(words(pl).size() - 1));
        out.add(p);
        return out;
    }

    static List<String> words(String s) {
        List<String> w = new ArrayList<>();
        for (String x : s.trim().split("\\s+")) if (!x.isEmpty()) w.add(x);
        return w;
    }

    /**
     * A Tatoeba search for sentences with any of the forms: one word as "=form", a split form as all its
     * words; forms with the same other words are grouped ("((=stehe|=stehst|=stand) =auf)").
     */
    static String query(List<List<String>> forms) {
        Set<String> singles = new LinkedHashSet<>();
        Map<String, Set<String>> byRest = new java.util.LinkedHashMap<>();
        for (List<String> f : forms) {
            if (f.size() == 1) {
                singles.add("=" + f.get(0));
                continue;
            }
            StringBuilder rest = new StringBuilder();
            for (int i = 1; i < f.size(); i++) rest.append(" =").append(f.get(i));
            byRest.computeIfAbsent(rest.toString(), k -> new LinkedHashSet<>()).add("=" + f.get(0));
        }
        List<String> parts = new ArrayList<>(singles);
        for (Map.Entry<String, Set<String>> e : byRest.entrySet())
            parts.add("((" + String.join("|", e.getValue()) + ")" + e.getKey() + ")");
        return String.join(" | ", parts);
    }

    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]+(?:['’][\\p{L}]+)?|[,.;:!?…]");

    /**
     * Where a form stands in a sentence: the places of its words (as [start, end) pairs), the first form
     * found; empty when none is there. The words of a split form come in order, in one clause.
     */
    static List<int[]> find(String sentence, List<List<String>> forms) {
        List<String> toks = new ArrayList<>();
        List<int[]> at = new ArrayList<>();
        Matcher m = TOKEN.matcher(sentence);
        while (m.find()) {
            toks.add(m.group().toLowerCase(Locale.ROOT).replace('’', '\''));
            at.add(new int[]{m.start(), m.end()});
        }
        // the longest forms first: "stehe auf" before "stehe"
        List<List<String>> fs = new ArrayList<>(forms);
        fs.sort((a, b) -> b.size() - a.size());
        for (List<String> f : fs) {
            for (int i = 0; i < toks.size(); i++) {
                if (!toks.get(i).equals(low(f.get(0)))) continue;
                List<int[]> found = new ArrayList<>();
                found.add(at.get(i));
                int pos = i;
                boolean ok = true;
                for (int k = 1; k < f.size() && ok; k++) {
                    ok = false;
                    for (int j = pos + 1; j < toks.size() && j <= pos + GAP; j++) {
                        if (toks.get(j).matches("[,.;:!?…]")) break;
                        if (toks.get(j).equals(low(f.get(k)))) {
                            found.add(at.get(j));
                            pos = j;
                            ok = true;
                            break;
                        }
                    }
                }
                if (ok) return found;
            }
        }
        return new ArrayList<>();
    }

    private static String low(String s) {
        return s.toLowerCase(Locale.ROOT).replace('’', '\'');
    }

    /** All single words of the forms (to mark a translation's words: gave, given for give). */
    static List<String> flat(List<List<String>> forms) {
        Set<String> s = new LinkedHashSet<>();
        for (List<String> f : forms) s.addAll(f);
        return new ArrayList<>(s);
    }
}
