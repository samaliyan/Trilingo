package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * The points of the course book "Starten wir! A1" added to existing A1 lessons (prices with cents, age, reading
 * an e-mail address, etwas / nichts, einladen, unternehmen, du gefällst, tun, sports without article, mit …
 * Jahren, das as article and in "Das ist", Museum → Museen, consonants at the joint of a compound, -in / -innen,
 * Wie geht es dir / Ihnen): each is explained in every explanation language, agrees with the verb engine and
 * the noun data, has its example, and the questions made from the lessons stay sound (one right answer, the
 * typed answer accepted, no question twice in a set).
 */
public final class GrammarGapsBTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String A = "app/src/main/assets/";

    /** Lesson id, then text every explanation language must have (German forms, the same in fa, en and de). */
    static final String[][] TEXT = {
            {"de-numbers", "ein Euro zehn", "fünfundzwanzig Cent", "Was kostet der Kaffee?", "Wie alt bist du?", "Wie alt sind Sie?",
                    "Ich bin dreißig Jahre alt."},
            {"de-alphabet-spelling", "ät", "Punkt", "Bindestrich", "Unterstrich", "sara Punkt ahmadi ät beispiel Punkt de"},
            {"de-alle-viele-ich-auch", "Möchtest du etwas trinken?", "im Moment nichts", "Ich verstehe nichts."},
            {"de-present-stem-change", "du lädst ein", "er lädt ein", "ihr ladet ein"},
            {"de-separable-verbs", "unternehmen", "Wir unternehmen am Wochenende etwas"},
            {"de-dative-verbs", "du gefällst", "Du gefällst mir."},
            {"de-health", "ich tue", "du tust", "er/sie/es tut", "ihr tut"},
            {"de-gern-moegen", "Ich spiele Fußball.", "Jahren", "Mit sechs Jahren kommen die Kinder in die Schule."},
            {"de-gender-articles", "das Taxi", "Das ist Herr Weber.", "Das ist der Bus."},
            {"de-plural", "das Museum → die Museen", "das Zentrum → die Zentren"},
            {"de-compound-nouns", "Obstsalat", "Marktplatz", "Sportschuh"},
            {"de-gender-endings", "der Kollege → die Kollegin", "der Koch → die Köchin", "Kolleginnen"},
            {"de-pronouns-sein-haben", "Wie geht es dir? – Gut, danke. Und dir?", "Wie geht es Ihnen? – Gut, danke. Und Ihnen?"},
    };

    /** Lesson id, a new example (German), what is typed in its gap (or null when another part may be asked). */
    static final String[][] EXAMPLES = {
            {"de-numbers", "Wie alt sind Sie? – Ich bin zweiundvierzig.", "zweiundvierzig"},
            {"de-numbers", "Der Kaffee kostet zwei Euro zwanzig.", "zwei Euro zwanzig"},
            {"de-numbers", "Ein Brötchen kostet fünfundsechzig Cent.", "fünfundsechzig Cent"},
            {"de-alphabet-spelling", "Wie ist Ihre E-Mail-Adresse?", "E-Mail-Adresse"},
            {"de-alphabet-spelling", "Anna-Lena schreibt man mit Bindestrich.", "Bindestrich"},
            {"de-alle-viele-ich-auch", "Möchten Sie etwas trinken? – Nein, danke, im Moment nichts.", null},
            {"de-alle-viele-ich-auch", "Im Kühlschrank ist nichts mehr.", "nichts"},
            {"de-present-stem-change", "Sie lädt uns zum Abendessen ein.", "lädt"},
            {"de-separable-verbs", "Was unternehmt ihr am Wochenende?", "unternehmt"},
            {"de-dative-verbs", "Du gefällst mir.", null},
            {"de-health", "Was tust du gegen Husten? – Ich trinke Tee mit Honig.", "tust"},
            {"de-gern-moegen", "Mein Bruder spielt gern Basketball.", "spielt gern"},
            {"de-gern-moegen", "Mit sechs Jahren habe ich schwimmen gelernt.", "Jahren"},
            {"de-gender-articles", "Das Taxi kommt gleich.", "Das"},
            {"de-gender-articles", "Das ist der Bus zum Bahnhof.", "der"},
            {"de-plural", "In Berlin gibt es viele Museen.", "Museen"},
            {"de-compound-nouns", "Zum Nachtisch gibt es Obstsalat.", "Obstsalat"},
            {"de-gender-endings", "Meine Kolleginnen sind sehr nett.", "Kolleginnen"},
            {"de-pronouns-sein-haben", "Wie geht es Ihnen? – Gut, danke. Und Ihnen?", "Ihnen"},
    };

    public static void main(String[] args) throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        eq(0, g.problems().size(), "all lessons sound: " + g.problems());

        // ---- the new points, in Persian, English and German
        for (String[] t : TEXT) {
            Grammar.Lesson l = g.get(t[0]);
            ok(l != null, t[0] + " is loaded");
            if (l == null) continue;
            for (Lang e : Grammar.EXPLAIN) {
                String body = String.join("\n", l.body(e));
                for (int i = 1; i < t.length; i++) ok(body.contains(t[i]), t[0] + " " + e + ": explains «" + t[i] + "»");
            }
            boolean half = false;
            for (String p : l.body(Lang.FA)) half |= p.indexOf('\u200c') >= 0;
            ok(half, t[0] + ": Persian written with half-spaces");
            for (String[] x : l.examples) ok(Text.hasPersian(x[1]) && !Text.hasPersian(x[0]) && !Text.hasPersian(x[2]),
                    t[0] + ": example German | Persian | English: " + x[0]);
        }
        // the typical mistakes of Persian speakers are mistake notes in every language
        String[][] notes = {{"de-numbers", "Ich habe dreißig Jahre."}, {"de-alle-viele-ich-auch", "Ich verstehe nicht nichts."}};
        for (String[] n : notes)
            for (Lang e : Grammar.EXPLAIN) {
                boolean has = false;
                for (String note : CommonMistake.notes(g.get(n[0]), e)) has |= note.contains(n[1]);
                ok(has, n[0] + " " + e + ": a mistake note on «" + n[1] + "»");
            }
        // the summaries name prices and age
        for (Lang e : Grammar.EXPLAIN) {
            String sum = String.join("\n", g.get("de-numbers").summary(e));
            ok(sum.contains("ein Euro zehn") && sum.contains("Wie alt bist du?"), "de-numbers " + e + ": summary has prices and age");
            ok(g.get("de-numbers").summary(e).size() <= 6, "de-numbers " + e + ": summary not too long");
        }

        // ---- what the lessons say agrees with the verb engine and the noun data
        eq("[gefalle, gefällst, gefällt, gefallen, gefallt, gefallen]", present("gefallen"), "gefallen: du gefällst");
        eq("[tue, tust, tut, tun, tut, tun]", present("tun"), "tun: ich tue, du tust");
        eq("[lade ein, lädst ein, lädt ein, laden ein, ladet ein, laden ein]", present("einladen"), "einladen: er lädt ein, ihr ladet ein");
        eq("[unternehme, unternimmst, unternimmt, unternehmen, unternehmt, unternehmen]", present("unternehmen"), "unternehmen does not split");
        GermanVerbs.Parts un = GermanVerbs.analyze("unternehmen");
        ok(un != null && un.sep.isEmpty(), "unternehmen: no separable prefix");
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        eq("[Museen]", String.valueOf(nouns.exact("Museum").plurals), "das Museum → die Museen");
        eq("[Kolleginnen]", String.valueOf(nouns.exact("Kollegin").plurals), "die Kollegin → die Kolleginnen");
        eq("[Köchinnen]", String.valueOf(nouns.exact("Köchin").plurals), "die Köchin → die Köchinnen");

        // ---- the new examples and the questions made from them
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words words = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Exercises ex = new Exercises(g, nouns, deL, words, new Random(7));
        for (String[] e : EXAMPLES) {
            Grammar.Lesson l = g.get(e[0]);
            int at = -1;
            for (int i = 0; i < l.examples.size(); i++) if (l.examples.get(i)[0].equals(e[1])) at = i;
            ok(at >= 0, e[0] + ": has the example " + e[1]);
            if (at < 0 || e[2] == null) continue;
            boolean typed = false;
            for (Exercises.Question q : ex.typeQuestions(l)) {
                if (!q.explain.equals(e[1])) continue;
                typed = true;
                eq(e[2], q.right(), e[0] + ": the gap of " + e[1]);
                ok(Exercises.accepts(q, e[2]), e[0] + ": the right answer is accepted: " + e[2]);
                eq(e[1], Exercises.spoken(q), e[0] + ": the filled gap reads as the example");
            }
            ok(typed, e[0] + ": a typing question from " + e[1]);
        }
        // the typed verb forms are asked with their infinitive
        for (Exercises.Question q : ex.typeQuestions(g.get("de-dative-verbs")))
            if (q.explain.equals("Du gefällst mir.") && q.right().equals("gefällst")) eq("gefallen", q.target, "du ___ mir: (gefallen)");
        for (Exercises.Question q : ex.typeQuestions(g.get("de-health")))
            if (q.explain.startsWith("Was tust du")) eq("tun", q.target, "Was ___ du gegen Husten?: (tun)");

        // every question of these lessons: one right answer, never a question twice in a set
        Set<String> ids = new HashSet<>();
        for (String[] t : TEXT) ids.add(t[0]);
        for (String id : ids) {
            Grammar.Lesson l = g.get(id);
            for (int seed = 0; seed < 6; seed++) {
                Exercises x = new Exercises(g, nouns, deL, words, new Random(seed));
                List<Exercises.Question> qs = x.practice(l, 6);
                eq(6, qs.size(), id + ": a full set of questions");
                Set<String> keys = new HashSet<>();
                for (Exercises.Question q : qs) {
                    ok(keys.add(Exercises.key(q)), id + ": no question twice");
                    if (q.type == Exercises.Question.CHOICE || q.type == Exercises.Question.LISTEN) {
                        Set<String> low = new HashSet<>();
                        for (String o : q.options) ok(low.add(Exercises.foldAnswer(o, q.type == Exercises.Question.LISTEN)),
                                id + ": options differ: " + q.prompt + " " + q.options);
                        ok(q.answer >= 0 && q.answer < q.options.size(), id + ": the right option is there: " + q.prompt);
                    }
                    if (q.typed()) ok(Exercises.accepts(q, q.right()), id + ": the right answer is accepted: " + q.prompt);
                }
            }
            // "which sentence is correct": the right one is a lesson example, the wrong ones are not
            Set<String> sentences = new HashSet<>();
            for (String[] e : l.examples) sentences.add(e[0].toLowerCase(Locale.ROOT));
            for (Exercises.Question q : new Exercises(g, nouns, deL, words, new Random(3)).mistakes(Lang.DE, l, 30))
                for (int i = 0; i < q.options.size(); i++)
                    eq(i == q.answer, sentences.contains(q.options.get(i).toLowerCase(Locale.ROOT)),
                            id + ": only the right sentence is an example: " + q.options.get(i));
        }

        // ---- the search finds the new points
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        ok(has(g.search("Wie alt bist du", nouns, words, en), "de-numbers"), "search: Wie alt bist du → numbers");
        ok(has(g.search("E-Mail-Adresse", nouns, words, en), "de-alphabet-spelling"), "search: E-Mail-Adresse → alphabet");
        ok(has(g.search("Wie geht es Ihnen", nouns, words, en), "de-pronouns-sein-haben"), "search: Wie geht es Ihnen → pronouns");
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static String present(String verb) {
        Conjugation c = GermanVerbs.conjugate(verb);
        return c == null ? null : Arrays.toString(c.tenses.get(0).forms);
    }

    static boolean has(List<Grammar.Lesson> ls, String id) {
        for (int i = 0; i < ls.size() && i < 5; i++) if (ls.get(i).id.equals(id)) return true;
        return false;
    }
}
