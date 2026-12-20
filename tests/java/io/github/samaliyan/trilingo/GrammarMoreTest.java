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
 * The A1 usage lessons of grammar/de_A1_more.txt (alphabet, how often, times of day, amounts, jobs, adjectives,
 * weather, letters, alle/viele, suggestions, aches): they are read with the other lesson files, come after the
 * first A1 lessons, have a mistake note and a summary in every explanation language, Persian with half-spaces,
 * and enough practice questions.
 */
public final class GrammarMoreTest {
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
    static final List<String> IDS = Arrays.asList("de-alphabet-spelling", "de-frequency", "de-times-of-day", "de-quantities",
            "de-jobs", "de-adjectives-sein", "de-weather-regions-born", "de-letters-messages", "de-alle-viele-ich-auch",
            "de-suggestions", "de-health");

    public static void main(String[] args) throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        eq(0, g.problems().size(), "all lessons sound: " + g.problems());

        List<String> own = new ArrayList<>();
        for (Grammar.Lesson l : Grammar.parse(new FileInputStream(A + "grammar/de_A1_more.txt"), 0)) own.add(l.id);
        eq(IDS, own, "the lessons of de_A1_more.txt, in order");

        List<Grammar.Lesson> de = g.of(Lang.DE);
        eq("de-pronouns-sein-haben", de.get(0).id, "the German A1 path still opens with the first lesson");
        int lastOld = de.indexOf(g.get("de-compound-nouns"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words words = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Exercises ex = new Exercises(g, nouns, deL, words, new Random(4));
        for (String id : IDS) {
            Grammar.Lesson l = g.get(id);
            ok(l != null, id + " is loaded");
            if (l == null) continue;
            eq("A1", l.level, id + ": level");
            eq(Lang.DE, l.lang, id + ": teaches German");
            ok(de.indexOf(l) > lastOld, id + ": after the lessons of de_A1.txt");
            for (Lang e : Grammar.EXPLAIN) {
                ok(!CommonMistake.notes(l, e).isEmpty(), id + ": a mistake note in " + e);
                ok(!l.summary.getOrDefault(e, new ArrayList<>()).isEmpty(), id + ": a summary in " + e);
            }
            boolean half = false;
            for (String p : l.body(Lang.FA)) half |= p.indexOf('\u200c') >= 0;
            ok(half, id + ": Persian written with half-spaces");
            for (String[] x : l.examples) ok(Text.hasPersian(x[1]) && !Text.hasPersian(x[0]) && !Text.hasPersian(x[2]),
                    id + ": example German | Persian | English: " + x[0]);
            ok(l.examples.size() >= 10, id + ": at least 10 examples");
            ok(!l.see.isEmpty(), id + ": links to related lessons");
            Set<String> keys = new HashSet<>();
            List<Exercises.Question> qs = ex.practice(l, 5);
            eq(5, qs.size(), id + ": a full set of questions");
            for (Exercises.Question q : qs) ok(keys.add(Exercises.key(q)), id + ": no question twice");
        }
        // the opposites table asks for the opposite
        boolean opposite = false;
        for (int i = 0; i < 6 && !opposite; i++)
            for (Exercises.Question q : ex.practice(g.get("de-adjectives-sein"), 5))
                if (q.prompt.startsWith("Gegenteil: groß")) opposite = q.right().equals("klein");
        ok(opposite, "Gegenteil: groß → klein is asked");

        // search and the word's grammar button find them
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        eq("de-frequency", first(g.search("wie oft", nouns, words, en)), "search: wie oft");
        eq("de-times-of-day", first(g.search("morgens", nouns, words, en)), "search: morgens");
        eq("de-health", first(g.search("Kopfschmerzen", nouns, words, en)), "search: Kopfschmerzen");
        eq("de-letters-messages", first(g.search("Lieber", nouns, words, en)), "search: Lieber");
        eq("de-suggestions", first(g.about("Lust", Lang.DE, new HashSet<>(), 4)), "the word Lust → suggestions");
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static String first(List<Grammar.Lesson> ls) {
        return ls.isEmpty() ? null : ls.get(0).id;
    }
}
