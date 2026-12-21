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
 * The A1 first-step lessons for the class book (assets/grammar/de_A1_class.txt): read with the other lesson
 * files, all A1 and German, every part in three languages, mistake notes, sound tables, right answers in the
 * questions made from them, and the A2/B1 lessons they lead to still found first where they were.
 */
public final class GrammarClassTest {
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
    static final List<String> IDS = Arrays.asList("de-a1-perfekt", "de-a1-war-hatte", "de-a1-moechte-wuerde",
            "de-a1-dativ-prep", "de-a1-pronouns-akk-dat", "de-a1-conjunctions", "de-a1-which-word");

    public static void main(String[] args) throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        file();
        lessons(g);
        questions(g);
        links(g);
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The file itself: its lessons, in order, and nothing else. */
    static void file() throws IOException {
        List<Grammar.Lesson> own = Grammar.parse(new FileInputStream(A + "grammar/de_A1_class.txt"), 0);
        List<String> ids = new ArrayList<>();
        for (Grammar.Lesson l : own) ids.add(l.id);
        eq(IDS, ids, "the lessons of de_A1_class.txt, in order");
    }

    /** Each lesson: well formed, A1, German, explained in three languages with mistake notes. */
    static void lessons(Grammar g) {
        for (String p : g.problems()) System.out.println("PROBLEM: " + p);
        eq(0, g.problems().size(), "all lessons together have no problems (ids unique, links known)");
        List<Grammar.Lesson> path = LearnPath.lessons(g.of(Lang.DE), "A1");
        for (String id : IDS) {
            Grammar.Lesson l = g.get(id);
            ok(l != null, id + ": read");
            if (l == null) continue;
            eq("A1", l.level, id + ": level");
            eq(Lang.DE, l.lang, id + ": teaches German");
            ok(path.contains(l), id + ": on the German A1 path");
            ok(l.examples.size() >= 10, id + ": at least 10 examples (" + l.examples.size() + ")");
            ok(!l.see.isEmpty(), id + ": links to the fuller lessons");
            for (String s : l.see) ok(g.get(s) != null && g.get(s).levelIndex() >= 0, id + ": see " + s);
            for (Lang e : Grammar.EXPLAIN) {
                ok(!l.title(e).isEmpty(), id + ": title " + e);
                ok(CommonMistake.notes(l, e).size() >= 2, id + ": two or more mistake notes in " + e);
                ok(l.summary(e).size() >= 2, id + ": summary in " + e);
                for (String n : CommonMistake.notes(l, e)) ok(n.contains("→"), id + ": a mistake note shows wrong → right: " + n);
            }
            // Persian: no Arabic letter forms, and the present-tense prefix joined with a half-space (می‌خواهم)
            List<String> persian = new ArrayList<>(l.body(Lang.FA));
            persian.addAll(l.summary(Lang.FA));
            persian.add(l.title(Lang.FA));
            for (String[] x : l.examples) persian.add(x[1]);
            for (String p : persian) {
                ok(!p.contains("ي") && !p.contains("ك"), id + ": Persian letters: " + p);
                ok(!p.matches("(?s).*(^|[\\s«(])ن?می [\\u0600-\\u06FF].*"), id + ": می‌ with a half-space: " + p);
                ok(Text.hasPersian(p), id + ": Persian text: " + p);
            }
            for (String[] x : l.examples) {
                ok(!Text.hasPersian(x[0]) && !Text.hasPersian(x[2]), id + ": German and English columns: " + x[0]);
                ok(x[0].matches(".*[.!?]$"), id + ": an example ends a sentence: " + x[0]);
            }
            Set<String> seen = new HashSet<>();
            for (String[] x : l.examples) ok(seen.add(x[0]), id + ": no example twice: " + x[0]);
        }
        // the class book's genitive with names is taught at A1 too
        eq("A1", g.get("de-genitive-names").level, "de-genitive-names: A1, as in the class book");
        ok(path.contains(g.get("de-genitive-names")), "de-genitive-names: on the A1 path");
    }

    /** The questions made from the lessons: right answers, the table's own forms. */
    static void questions(Grammar g) throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        for (int seed = 1; seed <= 3; seed++) {
            Exercises ex = new Exercises(g, nouns, deL, de, new Random(seed));
            for (String id : IDS) {
                Grammar.Lesson l = g.get(id);
                ok(ex.hasPractice(l), id + ": questions of its own (table or gaps)");
                List<Exercises.Question> qs = ex.practice(l, 5);
                eq(5, qs.size(), id + ": a set of five questions");
                for (Exercises.Question q : qs) {
                    eq(id, q.lessonId, id + ": the question belongs to the lesson");
                    if (q.type == Exercises.Question.ORDER) {
                        ok(isExample(l, q.explain), id + ": order: an example sentence: " + q.explain);
                        continue;
                    }
                    ok(q.answer >= 0 && q.answer < q.options.size(), id + ": an answer: " + q.prompt);
                    String right = q.right();
                    if (q.prompt.contains("___") && q.explain.contains(" · ") && q.explain.contains(" = ")) {
                        // a table question: "row · column = form", and the form is in that table cell
                        ok(q.explain.endsWith(" = " + right), id + ": the table's form is the answer: " + q.explain);
                        ok(inTable(l, right), id + ": the answer is a cell of the table: " + right);
                    } else if (q.prompt.contains("___")) {
                        // a gap in an example: filled with the answer it is the example
                        String filled = q.prompt.replaceAll("  \\(.*\\)$", "").replace("___", right);
                        if (filled.startsWith(right) && !right.isEmpty() && Character.isLowerCase(right.charAt(0)))
                            filled = Character.toUpperCase(filled.charAt(0)) + filled.substring(1);
                        ok(isExample(l, filled) || isExample(l, q.explain), id + ": the gap filled is an example: " + filled);
                    }
                }
            }
        }
        // the table questions ask real forms: du + fahren = bist gefahren, ihr + sein = wart, ihr + würde = würdet
        Exercises ex = new Exercises(g, nouns, deL, de, new Random(9));
        Set<String> asked = new HashSet<>();
        for (int i = 0; i < 12; i++)
            for (String id : IDS) for (Exercises.Question q : ex.practice(g.get(id), 5)) asked.add(q.explain);
        ok(asked.contains("du · fahren = bist gefahren") || asked.contains("ihr · fahren = seid gefahren")
                || asked.contains("du · essen = hast gegessen"), "Perfekt: haben or sein in the right person");
        ok(asked.contains("ihr · sein = wart") || asked.contains("du · sein = warst") || asked.contains("du · haben = hattest"),
                "war / hatte in the right person");
    }

    /** The A2/B1 lessons the A1 steps point to stay the first answers where tests expect them. */
    static void links(Grammar g) throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        eq("de-perfekt", first(g.search("perfekt", nouns, de, en)), "search perfekt: the full lesson first");
        eq("de-dative", first(g.search("Dativ", nouns, de, en)), "search Dativ: the full lesson first");
        eq("de-weil-dass", first(g.about("weil", Lang.DE, Grammar.tagsFor("weil", Lang.DE, nouns, de), 6)), "weil: subordinate clauses");
        // an A1 word: the A1 step first, then the fuller lesson
        List<Grammar.Lesson> zum = g.about("zum", Lang.DE, Grammar.tagsFor("zum", Lang.DE, nouns, de), 6);
        eq("de-a1-dativ-prep", first(zum), "zum: the A1 step first");
        ok(ids(zum).contains("de-prep-dative"), "zum: then the A2 lesson");
        eq("de-a1-perfekt", first(g.about("gegangen", Lang.DE, Grammar.tagsFor("gegangen", Lang.DE, nouns, de), 6)), "gegangen: the A1 Perfekt");
        eq("de-a1-moechte-wuerde", first(g.about("würde", Lang.DE, Grammar.tagsFor("würde", Lang.DE, nouns, de), 6)), "würde: wishes at A1");
        eq("de-a1-pronouns-akk-dat", first(g.about("mir", Lang.DE, Grammar.tagsFor("mir", Lang.DE, nouns, de), 6)), "mir: the A1 pronouns");
        eq("de-a1-conjunctions", first(g.about("denn", Lang.DE, Grammar.tagsFor("denn", Lang.DE, nouns, de), 6)), "denn: the A1 connectors");
        eq("de-a1-war-hatte", first(g.about("hatte", Lang.DE, Grammar.tagsFor("hatte", Lang.DE, nouns, de), 6)), "hatte: the A1 past of haben");
        // each A1 step links to the lesson that goes further
        ok(g.get("de-a1-perfekt").see.contains("de-perfekt"), "Perfekt → de-perfekt");
        ok(g.get("de-a1-war-hatte").see.contains("de-praeteritum-basic"), "war/hatte → de-praeteritum-basic");
        ok(g.get("de-a1-moechte-wuerde").see.contains("de-konjunktiv-polite"), "würde → de-konjunktiv-polite");
        ok(g.get("de-a1-dativ-prep").see.contains("de-prep-dative"), "Dativ → de-prep-dative");
        ok(g.get("de-a1-pronouns-akk-dat").see.contains("de-pronouns-cases"), "pronouns → de-pronouns-cases");
        ok(g.get("de-a1-conjunctions").see.contains("de-weil-dass") && g.get("de-a1-conjunctions").see.contains("de-conjunctions"),
                "connectors → weil/dass and the A2 conjunctions");
    }

    static boolean isExample(Grammar.Lesson l, String s) {
        for (String[] x : l.examples) if (x[0].equals(s)) return true;
        return false;
    }

    static boolean inTable(Grammar.Lesson l, String cell) {
        for (String[] row : l.table) for (String c : row) if (c.equals(cell)) return true;
        return false;
    }

    static String first(List<Grammar.Lesson> ls) {
        return ls.isEmpty() ? null : ls.get(0).id;
    }

    static List<String> ids(List<Grammar.Lesson> ls) {
        List<String> out = new ArrayList<>();
        for (Grammar.Lesson l : ls) out.add(l.id);
        return out;
    }
}
