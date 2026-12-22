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
 * "اشتباه رایج" / "Common mistake" / "Typischer Fehler" (in the explanation language), the one whose example
 * puts the same thing right, e.g. "er sprecht → er spricht" for "spricht" ({@link #best}). When none is about the
 * mistake, the lesson's first summary line is the reminder instead. Pure Java.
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
     * explanation language; else the line of the lesson's summary about it; null when none is.
     */
    static Note note(Grammar.Lesson l, Lang explain, String right, String given) {
        return note(l, explain, right, given, right);
    }

    /** {@link #note(Grammar.Lesson, Lang, String, String)} where the form asked for ({@code form}) is a part of {@code right}. */
    static Note note(Grammar.Lesson l, Lang explain, String right, String given, String form) {
        if (l == null) return null;
        List<String> notes = notes(l, explain);
        String best = best(notes, right, given);
        if (best != null) return new Note(best, bodyLang(l, explain), false);
        String line = summaryLine(l.summary(explain), form, given);
        return line == null ? null : new Note(line, summaryLang(l, explain), true);
    }

    private static final Pattern ORDER_LINE = Pattern.compile("جایگاه|آخر جمله|اول جمله|ترتیب|بخش دوم|second|position|word order|at the end|to the end|before the|after the"
            + "|Position|Stelle|Wortstellung|am Ende|ans Ende|vor dem|nach dem", Pattern.CASE_INSENSITIVE);

    /**
     * Of a summary's lines the one about this answer: it names the right form (and best the wrong one too), or, for words
     * in the wrong order, says where a word stands. The first line whatever it says was no help. null: none; a
     * summary of one line is the rule itself.
     */
    static String summaryLine(List<String> summary, String form, String given) {
        List<String> r = words(form), g = words(given);
        Set<String> key = new HashSet<>(r), wrong = new HashSet<>(g);
        key.removeAll(g);
        wrong.removeAll(r);
        boolean order = key.isEmpty() && wrong.isEmpty() && !g.isEmpty();
        String best = null;
        int top = 0;
        for (String s : summary) {
            String line = s.trim();
            if (line.startsWith("•")) line = line.substring(1).trim();
            int score = summary.size() == 1 && !order ? 1 : 0;
            if (order) {
                if (ORDER_LINE.matcher(line).find()) score += 2;
            } else {
                List<String> w = words(line);
                int k = 0, x = 0;
                for (String y : key) if (w.contains(y)) k += SMALL.contains(y) ? 2 : 3;
                for (String y : wrong) if (w.contains(y)) x++;
                if (k > 0) score += k + x;
            }
            if (score > top) {
                top = score;
                best = line;
            }
        }
        return best;
    }

    /** The language {@link Grammar.Lesson#summary} gives its lines in. */
    static Lang summaryLang(Grammar.Lesson l, Lang explain) {
        for (Lang x : new Lang[]{explain, Lang.EN, Lang.FA}) {
            List<String> s = l.summary.get(x);
            if (s != null && !s.isEmpty()) return x;
        }
        return explain;
    }

    /** Words that say nothing about what a mistake is about on their own: articles, pronouns, short verbs, prepositions. */
    private static final Set<String> SMALL = new HashSet<>(java.util.Arrays.asList(("der die das den dem des ein eine einen einem einer "
            + "eines kein keine keinen keinem keiner ich du er sie es wir ihr mich dich ihn uns euch mir dir ihm ihnen sich mein dein sein "
            + "ist sind bin bist war hat habe haben hast wird werden und oder aber nicht auch zu in im an am auf mit von für nach bei aus "
            + "the a an i you he she it we they me him her us them my your his our their is are am was were be been has have had do does did "
            + "will would and or but not to of in on at for with from by that this").split(" ")));

    /** The pairs of words one after another ("heute ich gehe" → "heute ich", "ich gehe"). */
    private static Set<String> pairs(List<String> w) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i + 1 < w.size(); i++) out.add(w.get(i) + " " + w.get(i + 1));
        return out;
    }

    private static final Set<String> SUBJECT = new HashSet<>(java.util.Arrays.asList("ich", "du", "er", "sie", "es", "wir", "ihr", "man"));

    /** What a word is for the order of a German sentence: a subject, a small word itself, a verb form; null: any other word. */
    private static String part(String w) {
        return SUBJECT.contains(w) ? "SUBJECT" : SMALL.contains(w) ? w : GermanVerbs.isKnownForm(w) ? "VERB" : null;
    }

    /** The parts that stand the other way round ("heute ich gehe" for "heute gehe ich": the subject before the verb). */
    private static Set<String> turned(List<String> wrong, List<String> right) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < wrong.size(); i++) for (int j = i + 1; j < wrong.size(); j++) {
            if (right.indexOf(wrong.get(i)) <= right.indexOf(wrong.get(j))) continue;
            String a = part(wrong.get(i)), b = part(wrong.get(j));
            if (a != null && b != null) out.add(a + " " + b);
        }
        return out;
    }

    /** One "wrong → right" of a note: the words only its wrong side has, those only its right side has, and whether only the order differs. */
    private static final class Fix {
        final Set<String> wrong, right, wrongPairs, rightPairs, turned;
        final boolean order;

        Fix(List<String> l, List<String> r) {
            wrong = new HashSet<>(l);
            right = new HashSet<>(r);
            wrongPairs = pairs(l);
            rightPairs = pairs(r);
            wrong.removeAll(r);
            right.removeAll(l);
            order = l.size() > 1 && l.size() == r.size() && wrong.isEmpty() && right.isEmpty() && !l.equals(r);
            turned = order ? turned(l, r) : new HashSet<>();
        }
    }

    /** The "wrong → right" examples of a note. */
    private static List<Fix> fixes(String note) {
        List<Fix> out = new ArrayList<>();
        String[] parts = note.split("→");
        for (int i = 0; i + 1 < parts.length; i++) {
            String l = parts[i].trim().replaceAll("[.!?؟]+$", ""), r = parts[i + 1].trim();
            l = l.substring(Math.max(0, lastEnd(l, "[.:;!?؛؟()/]")));
            r = r.split("[.:;!?؛؟()/]", 2)[0];
            // a list (er sprecht → er spricht, du fahrst → …) or a sentence with a comma: what differs least
            Fix best = null;
            for (String x : new String[]{l, l.substring(lastEnd(l, "[,،]"))}) for (String y : new String[]{r, r.split("[,،]", 2)[0]}) {
                Fix f = new Fix(words(x), words(y));
                if (words(x).isEmpty() || words(y).isEmpty()) continue;
                if (best == null || f.wrong.size() + f.right.size() < best.wrong.size() + best.right.size()) best = f;
            }
            if (best != null) out.add(best);
        }
        return out;
    }

    /** Where the text after the last of {@code marks} starts (0: none). */
    private static int lastEnd(String s, String marks) {
        Matcher m = Pattern.compile(marks).matcher(s);
        int at = 0;
        while (m.find()) at = m.end();
        return at;
    }

    /**
     * Of {@code notes}, the one about the mistake made: one of its "wrong → right" examples puts right what the
     * answer had wrong: the right word is on its right side, and the one given on its wrong side. Words
     * only in another order need an example with two of the same words side by side, or the same parts of a sentence the
     * other way round. null when none is about it, and for another sentence altogether (a sentence heard).
     */
    static String best(List<String> notes, String right, String given) {
        List<String> r = words(right), g = words(given);
        Set<String> key = new HashSet<>(r), wrong = new HashSet<>(g);
        key.removeAll(g);
        wrong.removeAll(r);
        boolean order = key.isEmpty() && wrong.isEmpty() && !g.isEmpty() && !r.equals(g);
        // more than half of a sentence's words are others: not a mistake, another sentence
        if (r.size() > 3 && !g.isEmpty() && key.size() * 2 > new HashSet<>(r).size()) return null;
        String best = null;
        int top = 0;
        for (String n : notes) {
            int score = 0;
            for (Fix f : fixes(n)) {
                if (order) {
                    if (!f.order) continue;
                    int same = 0;                              // the nearer the example, the better (Heute ich gehe)
                    for (String x : pairs(g)) if (!pairs(r).contains(x) && f.wrongPairs.contains(x)) same++;
                    for (String x : pairs(r)) if (!pairs(g).contains(x) && f.rightPairs.contains(x)) same++;
                    for (String x : turned(g, r)) if (f.turned.contains(x)) same++;
                    score = Math.max(score, same);
                    continue;
                }
                int k = 0, w = 0, small = 0;
                for (String x : key) if (f.right.contains(x)) {
                    if (SMALL.contains(x)) small++;
                    else k++;
                }
                for (String x : wrong) if (f.wrong.contains(x)) w++;
                if (k + small > 0 && w > 0 || k > 0 && g.isEmpty()) score = Math.max(score, 2 * k + small + 2 * w);
            }
            if (score > top) {
                top = score;
                best = n;
            }
        }
        return best;
    }
}
