package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * assets/practice: every row belongs to its lesson, has all three languages and is no trap. An argument (de_A1)
 * looks at one file only.
 */
public final class PracticeDataTest {
    static int checks, failures;

    static void ok(boolean c, String what) {
        checks++;
        if (!c) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    static final String ASSETS = "app/src/main/assets/";

    static Grammar grammar() throws IOException {
        List<Grammar.Lesson> all = new ArrayList<>();
        File[] files = new File(ASSETS + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all).order(Grammar.orderIds(new FileInputStream(ASSETS + "grammar_order.txt")));
        for (String f : Lists.FILES) if (new File(ASSETS + "practice/" + f + ".txt").exists())
            g.practice(PracticeData.parse(new FileInputStream(ASSETS + "practice/" + f + ".txt")));
        return g;
    }

    /** The files the app reads (Lexicon.PRACTICE; that class needs Android). */
    static final class Lists {
        static final String[] FILES = {"de_A1", "de_A2", "de_B1", "de_B2_C1", "en_A1", "en_A2", "en_B1", "en_B2_C1",
                "de_A1_next", "de_more", "en_more_A2_B1", "en_more_B2_C1"};
    }

    /** A gap of one of the lesson's examples. */
    static boolean gapOf(Grammar.Lesson l, String gap) {
        int at = gap.indexOf("___");
        if (at < 0) return false;
        String a = gap.substring(0, at), b = gap.substring(at + 3);
        for (String[] ex : l.examples) if (ex[0].length() > a.length() + b.length() && ex[0].startsWith(a) && ex[0].endsWith(b)) return true;
        return false;
    }

    static boolean cellOf(Grammar.Lesson l, String cell) {
        if (l.table.isEmpty()) return false;
        String[] head = l.table.get(0);
        for (String[] row : l.table) for (int c = 1; c < head.length; c++) if (cell.equals(PracticeData.cell(row[0], head[c]))) return true;
        return false;
    }

    static String fold(String s) {
        return s.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    public static void main(String[] args) throws IOException {
        Grammar g = grammar();
        Set<String> ids = new HashSet<>();
        int choices = 0;
        for (String f : args.length > 0 ? args : Lists.FILES) {
            File file = new File(ASSETS + "practice/" + f + ".txt");
            ok(file.exists(), f + ": the file");
            if (!file.exists()) continue;
            Map<String, PracticeData.Extra> data = PracticeData.parse(new FileInputStream(file));
            for (Map.Entry<String, PracticeData.Extra> e : data.entrySet()) {
                String id = e.getKey();
                Grammar.Lesson l = g.get(id);
                ok(l != null, f + ": no lesson " + id);
                ok(ids.add(id), id + ": in two files");
                if (l == null) continue;
                PracticeData.Extra x = e.getValue();
                Set<String> rights = new HashSet<>();
                for (PracticeData.Choice c : x.choices) {
                    choices++;
                    ok(rights.add(c.right), id + ": twice " + c.right);
                    ok(!c.wrong.isEmpty() && c.wrong.size() <= 3, id + ": one to three wrong sentences: " + c.right);
                    Set<String> all = new HashSet<>();
                    all.add(c.right);
                    for (String w : c.wrong) {
                        ok(all.add(w), id + ": the same sentence again: " + w);
                        ok(!w.contains("*") && !w.contains("|"), id + ": plain text only: " + w);
                        // (a difference of capitals or commas alone is too small to see, but in lessons about them)
                        ok(id.equals("de-comma") || !fold(w).equals(fold(c.right)), id + ": the same words in the same order: " + w);
                        for (String[] ex : l.examples) ok(!ex[0].equals(w), id + ": wrong here, an example there: " + w);
                    }
                    ok(!c.right.contains("*"), id + ": plain text only: " + c.right);
                    ok(Text.hasPersian(c.meaning), id + ": the Persian translation: " + c.right);
                    for (Lang in : Grammar.EXPLAIN) ok(c.why.get(in) != null && c.why.get(in).length() >= 10, id + ": why in " + in.label + ": " + c.right);
                    ok(c.why.get(Lang.FA) == null || Text.hasPersian(c.why.get(Lang.FA)), id + ": why in Persian: " + c.right);
                }
                for (Map.Entry<String, List<String>> a : x.also.entrySet()) {
                    ok(gapOf(l, a.getKey()), id + ": no such gap: " + a.getKey());
                    int at = a.getKey().indexOf("___");
                    for (String v : a.getValue()) if (at >= 0) for (String[] ex : l.examples)
                        ok(!ex[0].equalsIgnoreCase(a.getKey().replace("___", v)), id + ": the answer itself: " + v);
                }
                for (String h : x.hints.keySet()) ok(gapOf(l, h), id + ": no such gap: " + h);
                for (String s : x.skip) ok(gapOf(l, s) || cellOf(l, s), id + ": no such gap or cell: " + s);
            }
        }
        if (args.length == 0) {
            exercises(g);
        }
        System.out.println(choices + " written questions");
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The exercises use the data: the lesson's own wrong sentences with their reason, other answers, hints. */
    static void exercises(Grammar g) {
        Exercises x = new Exercises(g, null, null, null, new Random(5));
        for (Grammar.Lesson l : g.all()) {
            PracticeData.Extra p = l.practice;
            if (!p.choices.isEmpty()) for (Exercises.Question q : x.mistakes(l.lang, l, 3)) {
                PracticeData.Choice c = null;
                for (PracticeData.Choice y : p.choices) if (y.right.equals(q.right())) c = y;
                ok(c != null, l.id + ": its own sentence, not " + q.right());
                if (c != null) ok(c.why.get(Lang.FA).equals(GrammarWhy.of(q, c.wrong.get(0), Lang.FA)), l.id + ": the reason");
            }
            for (Exercises.Question q : x.typeQuestions(l)) {
                String gap = q.prompt.replaceAll("  \\(.*\\)$", "");
                ok(!p.skip.contains(gap), l.id + ": not asked: " + gap);
                for (String a : p.also(gap)) ok(Exercises.accepts(q, a), l.id + ": also right: " + a + " in " + gap);
                if (p.hints.get(gap) != null) ok(q.target.equals(p.hints.get(gap)), l.id + ": the hint of " + gap);
            }
        }
    }
}
