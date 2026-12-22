package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Wrong options for a question from a lesson's table that are forms of the same word, as learners make them
 * (bleiben → blieb, bleibe, bleibte; child → childs), so that the first letters do not give the answer away.
 * Pure Java.
 */
final class WrongForms {
    private WrongForms() {
    }

    /**
     * The wrong forms of {@code base} (the row's first cell) in the column {@code head} whose right form is
     * {@code right}; {@code row} and {@code heads}: the whole row and the table's heads. Empty: the table has no
     * such column, and the other rows' forms are the options.
     */
    static List<String> of(Lang lang, String head, String base, String right, String[] row, String[] heads) {
        Set<String> out = new LinkedHashSet<>();
        if (lang == Lang.EN) english(out, head, base, right, row, heads);
        else if (lang == Lang.DE) german(out, head, base, right, row, heads);
        List<String> l = new ArrayList<>();
        for (String w : out) if (w != null && !w.isEmpty() && !Exercises.overlap(w, right) && !w.equalsIgnoreCase(right)) l.add(w);
        return l.size() < 2 ? new ArrayList<>() : l;
    }

    private static String cell(String[] row, String[] heads, String head) {
        for (int i = 0; i < heads.length && i < row.length; i++) if (heads[i].equals(head)) return row[i].equals("–") ? "" : row[i];
        return "";
    }

    // ------------------------------------------------------------------ English

    private static void english(Set<String> out, String head, String base, String right, String[] row, String[] heads) {
        switch (head) {
            case "plural": {
                String[] b = base.split(" / ");
                // persons is right too, in formal English
                out.add(base.equals("person") ? "peoples" : join(b, w -> w + "s"));
                if (!base.endsWith("fe")) out.add(join(b, w -> w + "es"));
                out.add(base);
                if (right.endsWith("ves")) out.add(right.substring(0, right.length() - 1));
                if (right.endsWith("ies")) out.add(right.replace("ies", "is"));
                break;
            }
            case "past":
            case "past participle": {
                if (!base.equals("be")) out.add(Exercises.regular(base));
                out.add(cell(row, heads, head.equals("past") ? "past participle" : "past"));
                out.add(EnglishVerbs.conjugate(base).tense("Present").forms[2]);
                if (base.equals("be")) out.add("be");
                break;
            }
            case "comparative":
            case "superlative": {
                boolean top = head.equals("superlative"), more = right.contains("more ") || right.contains("most ");
                String er = base.endsWith("e") ? base + "r" : base.endsWith("y") ? base.substring(0, base.length() - 1) + "ier" : base + "er";
                String est = er.substring(0, er.length() - 1) + "st";
                if (top) {
                    out.add(more ? "the " + est : "the most " + base);
                    out.add("the " + cell(row, heads, "comparative"));
                    out.add(more ? "the most " + est : "the most " + right.replace("the ", ""));
                } else {
                    out.add(more ? er : "more " + base);
                    out.add("more " + (more ? er : right.split(" / ")[0]));
                    out.add(cell(row, heads, "superlative").replace("the ", ""));
                    if (!more) out.add(er);
                }
                break;
            }
            case "adverb":
                out.add(right.equals(base) ? base + "ly" : base);
                out.add(base + (base.endsWith("l") ? "y" : "ly"));
                if (base.endsWith("y")) out.add(base.substring(0, base.length() - 1) + "ly");
                else if (!base.endsWith("l") && !base.endsWith("e")) out.add(base + "ily");
                break;
            default:
                break;
        }
    }

    private interface Change {
        String of(String w);
    }

    private static String join(String[] words, Change c) {
        List<String> out = new ArrayList<>();
        for (String w : words) out.add(c.of(w));
        return String.join(" / ", out);
    }

    // ------------------------------------------------------------------ German

    private static void german(Set<String> out, String head, String base, String right, String[] row, String[] heads) {
        String stem = base.endsWith("en") ? base.substring(0, base.length() - 2) : base.endsWith("n") ? base.substring(0, base.length() - 1) : base;
        boolean infinitive = heads[0].equals("Infinitiv") || heads[0].equals("Verb");
        switch (head) {
            case "Komparativ":
                out.add(base + "er");
                out.add("mehr " + base);
                out.add(right.equals("mehr") ? "mehrer" : umlaut(base).equals(base) ? right + "er" : umlaut(base) + "er");
                out.add(cell(row, heads, "Superlativ"));
                break;
            case "Superlativ": {
                String st = base.matches(".*(d|t|s|ß|z|sch)") ? "esten" : "sten";
                out.add("am " + base + st);
                out.add("am mehr " + base);
                out.add("am " + cell(row, heads, "Komparativ") + "sten");
                break;
            }
            case "Partizip II":
            case "Partizip I": {
                if (!infinitive) break;
                Conjugation c = GermanVerbs.conjugate(base);
                GermanVerbs.Parts p = GermanVerbs.analyze(base);
                if (head.equals("Partizip I")) {
                    out.add(cell(row, heads, "Partizip II"));
                    out.add("ge" + right);
                    out.add(stem + "t");
                    break;
                }
                String t = stem.matches(".*[dt]") ? "et" : "t";
                if (p != null && !p.sep.isEmpty()) {
                    String rest = stem.substring(p.sep.length()), rt = rest.matches(".*[dt]") ? "et" : "t";
                    out.add("ge" + p.sep + right.substring(p.sep.length()).replaceFirst("^ge", ""));
                    out.add(p.sep + "ge" + rest + rt);
                    out.add(p.sep + right.substring(p.sep.length()).replaceFirst("^ge", ""));
                } else {
                    out.add("ge" + stem + t);
                    out.add("ge" + stem + "en");
                    out.add(right.startsWith("ge") ? right.substring(2) : base);
                    if (c != null) out.add(c.tense("Simple past").forms[0]);
                }
                break;
            }
            case "Konjunktiv II":
            case "Präteritum": {
                if (!infinitive) break;
                Conjugation c = GermanVerbs.conjugate(base);
                if (c == null) break;
                boolean two = head.startsWith("Konj");
                String past = cell(row, heads, "Präteritum");
                if (two) {
                    // brauchte is right besides bräuchte
                    if (!past.isEmpty() && !base.equals("brauchen")) out.add(past);
                    out.add(c.tense("Present").forms[0]);
                    if (!past.isEmpty() && !past.endsWith("e") && !(past + "e").equals(right)) out.add(past + "e");
                    if (GermanVerbs.isIrregular(base) && !stem.endsWith("ss")) out.add(stem + "te");
                    out.add("würde " + c.tense("Perfect").forms[0].replaceFirst("^\\S+ ", ""));
                } else {
                    if (GermanVerbs.isIrregular(base)) out.add(stem + "te");
                    out.add(c.tense("Present").forms[2]);
                    out.add(c.tense("Perfect").forms[0].replaceFirst("^\\S+ ", ""));
                    out.add(c.tense("Present").forms[0]);
                }
                break;
            }
            case "würde-Form": {
                Conjugation c = GermanVerbs.conjugate(base);
                if (c == null) break;
                out.add("würde " + c.tense("Perfect").forms[0].replaceFirst("^\\S+ ", ""));
                out.add("wurde " + base);
                out.add("würde zu " + base);
                break;
            }
            case "mit zu": {
                GermanVerbs.Parts p = GermanVerbs.analyze(base);
                if (base.contains(" ") || p == null) break;
                out.add(base + " zu");
                if (!p.sep.isEmpty()) {
                    out.add("zu " + base);
                    out.add(p.sep + " zu " + base.substring(p.sep.length()));
                } else {
                    out.add("zu" + base);
                    out.add("zu " + GermanVerbs.conjugate(base).tense("Present").forms[2]);
                }
                break;
            }
            case "du":
            case "ihr":
            case "Sie": {
                if (!heads[0].equals("Infinitiv")) break;
                Conjugation c = GermanVerbs.conjugate(base);
                if (c == null) break;
                for (String h : new String[]{"du", "ihr", "Sie"}) if (!h.equals(head)) out.add(cell(row, heads, h));
                out.add(capital(c.tense("Present").forms[head.equals("Sie") ? 5 : 1]) + "!");
                break;
            }
            default:
                break;
        }
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.GERMAN) + s.substring(1);
    }

    /** The word with an umlaut on its last a, o or u (hoch → höch); itself when it has none. */
    static String umlaut(String w) {
        for (int i = w.length() - 1; i >= 0; i--) {
            char c = w.charAt(i);
            if (Arrays.asList('a', 'o', 'u').contains(c)) {
                if (i > 0 && c == 'u' && w.charAt(i - 1) == 'e') continue;                       // neu, teuer
                if (c == 'u' && i > 0 && w.charAt(i - 1) == 'a') return w.substring(0, i - 1) + "äu" + w.substring(i + 1);
                return w.substring(0, i) + (c == 'a' ? 'ä' : c == 'o' ? 'ö' : 'ü') + w.substring(i + 1);
            }
        }
        return w;
    }
}
