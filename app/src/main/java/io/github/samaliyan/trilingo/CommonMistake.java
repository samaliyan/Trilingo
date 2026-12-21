package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The lesson's own "common mistake" note for a wrong answer: of the lesson's paragraphs that start with
 * "اشتباه رایج" / "Common mistake" / "Typischer Fehler" (in the explanation language), the one that best fits
 * the answer: it has the words of the right answer that the wrong one did not have (or the wrong words given),
 * e.g. "er sprecht → er spricht" for "spricht". When none fits, the lesson's first summary line is the reminder
 * instead (and without a summary the first mistake note). Pure Java.
 */
final class CommonMistake {
    private CommonMistake() { }

    /** What to show: the text, its language, and whether it is a summary line (shown under "In short"). */
    static final class Note {
        final String text;
        final Lang lang;
        final boolean summary;

        Note(String text, Lang lang, boolean summary) {
            this.text = text;
            this.lang = lang;
            this.summary = summary;
        }
    }

    /** How a mistake note starts in each explanation language. */
    static final String[] PREFIXES = {"اشتباه رایج", "Common mistake", "Typischer Fehler"};

    // Latin letters as ranges: Android 8's regular expressions refuse the IsLatin script class (the app closed)
    private static final String LETTER = "[A-Za-z\\u00C0-\\u00D6\\u00D8-\\u00F6\\u00F8-\\u024F\\u1E00-\\u1EFF]";
    private static final Pattern LATIN = Pattern.compile(LETTER + "+(?:['’]" + LETTER + "+)?");

    /** The language the lesson's body is shown in for {@code explain} (its own, else English). */
    static Lang bodyLang(Grammar.Lesson l, Lang explain) {
        return l.body.get(explain) != null ? explain : Lang.EN;
    }

    /** The lesson's mistake notes in the explanation language, in order. */
    static List<String> notes(Grammar.Lesson l, Lang explain) {
        List<String> out = new ArrayList<>();
        if (l == null) return out;
        List<String> body = l.body(explain);
        if (body == null) return out;
        for (String p : body) if (isNote(p)) out.add(p);
        return out;
    }

    static boolean isNote(String p) {
        String t = p == null ? "" : p.trim();
        if (t.startsWith("•")) t = t.substring(1).trim();
        for (String pre : PREFIXES) if (t.startsWith(pre)) return true;
        return false;
    }

    /** The Latin-letter words of a text, lower case ("Er sprecht!" → er, sprecht). */
    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        Matcher m = LATIN.matcher(s);
        while (m.find()) out.add(m.group().toLowerCase(Locale.GERMAN).replace('’', '\''));
        return out;
    }

    /**
     * The note for answering {@code given} where {@code right} was right (either may be empty), in the
     * explanation language; null when the lesson has neither mistake notes nor a summary.
     */
    static Note note(Grammar.Lesson l, Lang explain, String right, String given) {
        if (l == null) return null;
        List<String> notes = notes(l, explain);
        String best = best(notes, right, given);
        if (best != null) return new Note(best, bodyLang(l, explain), false);
        List<String> sum = l.summary(explain);
        if (!sum.isEmpty()) {
            String first = sum.get(0).trim();
            if (first.startsWith("•")) first = first.substring(1).trim();
            return new Note(first, summaryLang(l, explain), true);
        }
        return notes.isEmpty() ? null : new Note(notes.get(0), bodyLang(l, explain), false);
    }

    /** The language {@link Grammar.Lesson#summary} gives its lines in. */
    static Lang summaryLang(Grammar.Lesson l, Lang explain) {
        for (Lang x : new Lang[]{explain, Lang.EN, Lang.FA}) {
            List<String> s = l.summary.get(x);
            if (s != null && !s.isEmpty()) return x;
        }
        return explain;
    }

    /** The pairs of words one after another ("er geht" → "er geht"; "heute ich gehe" → "heute ich", "ich gehe"). */
    private static Set<String> pairs(List<String> w) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i + 1 < w.size(); i++) out.add(w.get(i) + " " + w.get(i + 1));
        return out;
    }

    /**
     * Of {@code notes}, the one with the most of the right answer's own words (those not in the wrong answer;
     * all its words when it differs only in order), a wrong word given counting half, and the pairs of words
     * one after another that only the right or only the wrong answer has; null when none has any.
     * Short words (one or two letters) count only when they are the whole difference.
     */
    static String best(List<String> notes, String right, String given) {
        List<String> r = words(right), g = words(given);
        Set<String> key = new HashSet<>(r), wrong = new HashSet<>(g);
        key.removeAll(g);
        wrong.removeAll(r);
        if (key.isEmpty() && wrong.isEmpty()) key.addAll(r);
        boolean onlyShort = true;
        for (String k : key) if (k.length() > 2) onlyShort = false;
        // word pairs: the same words in another order (word order) differ in their pairs
        Set<String> rightPairs = pairs(r), wrongPairs = pairs(g);
        Set<String> keyPairs = new HashSet<>(rightPairs), givenPairs = new HashSet<>(wrongPairs);
        keyPairs.removeAll(wrongPairs);
        givenPairs.removeAll(rightPairs);
        String best = null;
        int top = 0;
        for (String n : notes) {
            List<String> nw = words(n);
            Set<String> in = new HashSet<>(nw), inPairs = pairs(nw);
            int score = 0;
            for (String k : key) if ((onlyShort || k.length() > 2) && in.contains(k)) score += 2;
            for (String k : wrong) if (k.length() > 2 && in.contains(k)) score += 1;
            for (String k : keyPairs) if (inPairs.contains(k)) score += 2;
            for (String k : givenPairs) if (inPairs.contains(k)) score += 2;
            if (score > top) {
                top = score;
                best = n;
            }
        }
        return best;
    }
}
