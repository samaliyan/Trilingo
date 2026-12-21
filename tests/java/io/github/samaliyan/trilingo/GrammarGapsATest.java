package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The points of the class book that six A1 lessons now teach as well: Wohin? with in + Akkusativ (in den / ins /
 * in die) and über + Akkusativ (de-a1-dativ-prep), islands with auf and bei + town (de-place-prepositions), sollen
 * for what others want and "Soll ich …?" (de-modal-verbs), es gibt + plural without an article
 * (de-es-gibt-man), Wer? / Wen? / Was? (de-nominative-accusative) and the mixed participles gebracht, gedacht,
 * gekannt with geholfen, geschlossen, ist gereist (de-a1-perfekt). Each point is in the text in all three
 * explanation languages, in a table and in examples; the lessons stay well formed, their Persian is written
 * with half-spaces, and their practice questions have one right answer and fill back into an example.
 */
public final class GrammarGapsATest {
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
    static final List<String> IDS = Arrays.asList("de-a1-dativ-prep", "de-place-prepositions", "de-modal-verbs",
            "de-es-gibt-man", "de-nominative-accusative", "de-a1-perfekt");

    public static void main(String[] args) throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        for (String p : g.problems()) System.out.println("PROBLEM: " + p);
        eq(0, g.problems().size(), "all lessons sound");
        for (String id : IDS) wellFormed(g, id);
        points(g);
        questions(g);
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Three explanations, summaries, mistake notes with wrong → right, Persian with half-spaces, clean examples. */
    static void wellFormed(Grammar g, String id) {
        Grammar.Lesson l = g.get(id);
        ok(l != null, id + ": read");
        if (l == null) return;
        eq("A1", l.level, id + ": A1");
        for (Lang e : Grammar.EXPLAIN) {
            ok(!l.body(e).isEmpty(), id + ": explained in " + e);
            ok(l.summary(e).size() >= 2 && l.summary(e).size() <= 6, id + ": a summary in " + e);
            ok(!CommonMistake.notes(l, e).isEmpty(), id + ": mistake notes in " + e);
            for (String n : CommonMistake.notes(l, e)) ok(n.contains("→"), id + ": a mistake note shows wrong → right: " + n);
        }
        eq(CommonMistake.notes(l, Lang.FA).size(), CommonMistake.notes(l, Lang.EN).size(), id + ": as many notes in Persian as in English");
        eq(CommonMistake.notes(l, Lang.EN).size(), CommonMistake.notes(l, Lang.DE).size(), id + ": as many notes in German as in English");
        List<String> persian = new ArrayList<>(l.body(Lang.FA));
        persian.addAll(l.summary(Lang.FA));
        for (String[] x : l.examples) persian.add(x[1]);
        for (String p : persian) {
            ok(!p.contains("ي") && !p.contains("ك"), id + ": Persian letters: " + p);
            ok(!p.matches("(?s).*(^|[\\s«(])ن?می [\\u0600-\\u06FF].*"), id + ": می‌ with a half-space: " + p);
        }
        Set<String> seen = new HashSet<>();
        for (String[] x : l.examples) {
            ok(Text.hasPersian(x[1]) && !Text.hasPersian(x[0]) && !Text.hasPersian(x[2]), id + ": German | Persian | English: " + x[0]);
            ok(x[0].matches(".*[.!?]$"), id + ": an example ends a sentence: " + x[0]);
            ok(seen.add(x[0]), id + ": no example twice: " + x[0]);
        }
        ok(l.tables.size() <= 4, id + ": at most four tables");
    }

    /** Each point of the book: in the text (all three languages), a table and an example. */
    static void points(Grammar g) {
        Grammar.Lesson dat = g.get("de-a1-dativ-prep");
        // the first table still asks the dative forms; the new tables come after it
        eq("Kasus", dat.table.get(0)[0], "dativ: the questions still come from the case table");
        ok(table(dat, "der Park", "im Park", "in den Park") && table(dat, "das Kino", "im Kino", "ins Kino")
                && table(dat, "die Stadt", "in der Stadt", "in die Stadt"), "dativ: the Wo? / Wohin? pairs");
        ok(table(dat, "der Platz", "über den Platz") && table(dat, "das Feld", "übers Feld (über das)")
                && table(dat, "die Straße", "über die Straße"), "dativ: über + Akkusativ");
        for (Lang e : Grammar.EXPLAIN) {
            ok(text(dat, e, "in den Park") && text(dat, e, "in die Stadt") && text(dat, e, "über die Brücke"), "dativ: explained in " + e);
            ok(note(dat, e, "Ich gehe in den Park."), "dativ: the note on in der Park in " + e);
            ok(note(dat, e, "Wir gehen über die Straße."), "dativ: the note on über der Straße in " + e);
        }
        ok(example(dat, "Ich gehe jetzt in den Park.") && example(dat, "Heute Abend gehen wir ins Kino.")
                && example(dat, "Fährst du morgen in die Stadt?") && example(dat, "Im Sommer fahren wir in die Berge."), "dativ: Wohin examples");
        ok(example(dat, "Gehen Sie über die Brücke und dann links.") && example(dat, "Wir laufen über den Platz zum Bahnhof.")
                && example(dat, "Er fährt mit dem Rad über das Feld."), "dativ: über examples");

        Grammar.Lesson place = g.get("de-place-prepositions");
        ok(table(place, "Mallorca (Insel)", "aus/von Mallorca", "auf Mallorca", "nach Mallorca"), "place: the island row");
        for (Lang e : Grammar.EXPLAIN) {
            ok(text(place, e, "auf Mallorca") && text(place, e, "Potsdam liegt bei Berlin") && text(place, e, "nicht weit von"),
                    "place: islands and bei + town in " + e);
            ok(note(place, e, "Ich bin auf Mallorca."), "place: the note on in Mallorca in " + e);
        }
        ok(example(place, "Meine Tante wohnt auf Mallorca.") && example(place, "Potsdam liegt bei Berlin.")
                && example(place, "Unser Dorf ist nicht weit von München."), "place: examples");

        Grammar.Lesson modal = g.get("de-modal-verbs");
        for (Lang e : Grammar.EXPLAIN) {
            ok(text(modal, e, "Die Ärztin sagt, ich soll viel Wasser trinken.") && text(modal, e, "Soll ich das Licht anmachen? – Ja, mach es bitte an!"),
                    "sollen: reporting and offers in " + e);
            ok(note(modal, e, "Der Arzt sagt, ich soll viel schlafen."), "sollen: the note on the verb after sagt in " + e);
        }
        ok(example(modal, "Die Ärztin sagt, ich soll viel Wasser trinken.") && example(modal, "Soll ich das Licht anmachen? – Ja, mach es bitte an!"),
                "sollen: examples");

        Grammar.Lesson gibt = g.get("de-es-gibt-man");
        ok(table(gibt, "der Park", "Es gibt einen Park.") && table(gibt, "die Geschäfte (Plural)", "Es gibt Geschäfte. (ohne Artikel)"),
                "es gibt: the Akkusativ table with the plural");
        for (Lang e : Grammar.EXPLAIN) {
            ok(text(gibt, e, "Es gibt hier Geschäfte."), "es gibt: the plural without article in " + e);
            ok(note(gibt, e, "Es gibt hier Geschäfte.") && note(gibt, e, "Es gibt einen Supermarkt."), "es gibt: the notes in " + e);
        }
        ok(example(gibt, "Im Zentrum gibt es Geschäfte und Banken.") && example(gibt, "Gibt es hier Parkplätze?")
                && example(gibt, "Gibt es hier einen Supermarkt?"), "es gibt: examples");

        Grammar.Lesson akk = g.get("de-nominative-accusative");
        ok(table(akk, "Nominativ", "Wer?", "Was?") && table(akk, "Akkusativ", "Wen?", "Was?"), "Wer / Wen: the table");
        for (Lang e : Grammar.EXPLAIN) {
            ok(text(akk, e, "Wen fragst du? – Den Lehrer."), "Wen: explained in " + e);
            ok(note(akk, e, "Wen suchst du?"), "Wen: the note on Wer for the object in " + e);
        }
        ok(example(akk, "Wen rufst du an? – Meinen Bruder.") && example(akk, "Wer ist das? – Das ist mein Bruder."), "Wen: examples");

        Grammar.Lesson perf = g.get("de-a1-perfekt");
        eq("Person", perf.table.get(0)[0], "Perfekt: the questions still come from the person table");
        ok(table(perf, "bringen", "hat gebracht", "ge-…-t, anderer Vokal") && table(perf, "denken", "hat gedacht", "ge-…-t, anderer Vokal")
                && table(perf, "kennen", "hat gekannt", "ge-…-t, anderer Vokal"), "Perfekt: the mixed verbs");
        ok(table(perf, "helfen", "hat geholfen", "ge-…-en") && table(perf, "schließen", "hat geschlossen", "ge-…-en")
                && table(perf, "reisen", "ist gereist", "sein: A → B"), "Perfekt: geholfen, geschlossen, ist gereist");
        for (Lang e : Grammar.EXPLAIN)
            ok(text(perf, e, "bringen → gebracht") && text(perf, e, "Wir sind nach Italien gereist."), "Perfekt: explained in " + e);
        ok(example(perf, "Ich habe dir einen Kuchen gebracht.") && example(perf, "Letztes Jahr sind wir nach Italien gereist.")
                && example(perf, "Mein Nachbar hat mir beim Umzug geholfen."), "Perfekt: examples");
        ok(perf.words.contains("gebracht") && perf.words.contains("gereist"), "Perfekt: the new participles lead to the lesson");
    }

    /** Practice sets: full, no question twice, one right answer, gaps that fill back into an example. */
    static void questions(Grammar g) throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        for (int seed = 1; seed <= 6; seed++) {
            Exercises ex = new Exercises(g, nouns, deL, de, new Random(seed));
            for (String id : IDS) {
                Grammar.Lesson l = g.get(id);
                List<Exercises.Question> qs = ex.practice(l, 5);
                eq(5, qs.size(), id + ": a set of five");
                Set<String> keys = new HashSet<>();
                for (Exercises.Question q : qs) ok(keys.add(Exercises.key(q)), id + ": no question twice");
                for (Exercises.Question q : ex.practice(l, 40)) {
                    if (q.type == Exercises.Question.ORDER) continue;
                    ok(q.answer >= 0 && q.answer < q.options.size(), id + ": an answer: " + q.prompt);
                    String right = q.right();
                    if (q.type == Exercises.Question.CHOICE && q.explain.contains(" · ") && q.explain.endsWith(" = " + right)) {
                        for (int i = 0; i < q.options.size(); i++)
                            if (i != q.answer) ok(!Exercises.overlap(q.options.get(i), right), id + ": one right answer: " + q.prompt + " " + q.options);
                    } else if (q.type == Exercises.Question.TYPE) {
                        String filled = q.prompt.replaceAll("  \\(.*\\)$", "").replace("___", right);
                        ok(example(l, filled), id + ": the gap filled is an example: " + filled);
                    }
                    if (q.type == Exercises.Question.CHOICE && q.prompt.equals("Which sentence is correct?"))
                        for (int i = 0; i < q.options.size(); i++)
                            if (i != q.answer) ok(!q.options.get(i).equals(right), id + ": a wrong version differs: " + right);
                }
            }
        }
        // the new gaps are asked: in ___ Park (den) and an über sentence
        boolean den = false, ueber = false;
        for (int seed = 1; seed <= 20 && !(den && ueber); seed++) {
            Exercises ex = new Exercises(g, nouns, deL, de, new Random(seed));
            for (Exercises.Question q : ex.practice(g.get("de-a1-dativ-prep"), 40)) {
                den |= q.prompt.startsWith("Ich gehe jetzt in ___ Park.") && q.right().equals("den");
                ueber |= q.prompt.contains("___") && q.right().matches("über.*|übers");
            }
        }
        ok(den, "Ich gehe jetzt in ___ Park. → den is asked");
        ok(ueber, "an über gap is asked");
    }

    static boolean table(Grammar.Lesson l, String... row) {
        for (List<String[]> t : l.tables) for (String[] r : t) if (Arrays.equals(row, r)) return true;
        return false;
    }

    static boolean text(Grammar.Lesson l, Lang e, String s) {
        for (String p : l.body(e)) if (p.contains(s)) return true;
        return false;
    }

    static boolean note(Grammar.Lesson l, Lang e, String right) {
        for (String n : CommonMistake.notes(l, e)) if (n.contains("→ " + right)) return true;
        return false;
    }

    static boolean example(Grammar.Lesson l, String s) {
        for (String[] x : l.examples) if (x[0].equals(s)) return true;
        return false;
    }
}
