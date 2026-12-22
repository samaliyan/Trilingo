package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** "Find my level" (2.07): its own questions, and how the test picks them. */
public final class PlacementTest {
    private static final String ASSETS = "app/src/main/assets/";
    private static int checks, failures;

    private static void ok(boolean b, String what) {
        checks++;
        if (!b) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    public static void main(String[] args) throws IOException {
        List<Grammar.Lesson> lessons = new ArrayList<>();
        File[] files = new File(ASSETS + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        for (int i = 0; i < files.length; i++) lessons.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(lessons);
        PlacementQuestions all = PlacementQuestions.read(new FileInputStream(ASSETS + "placement.txt"));
        questions(all, g);
        test(all);
        System.out.println(all.all().size() + " questions, " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void questions(PlacementQuestions all, Grammar g) {
        Set<String> prompts = new HashSet<>();
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) for (String level : Placement.LEVELS) {
            List<PlacementQuestions.Item> of = all.of(l, level);
            int words = 0;
            Map<String, Integer> byLesson = new HashMap<>();
            for (PlacementQuestions.Item i : of) {
                String at = i.key();
                ok(prompts.add(i.prompt), at + ": asked twice");
                ok(i.prompt.split("___", -1).length == 2, at + ": one gap");
                ok(i.answers.size() == 4 && new HashSet<>(i.answers).size() == 4, at + ": four different answers");
                for (String a : i.answers) ok(!a.isEmpty() && !a.contains("___"), at + ": an answer: " + a);
                // the longest answer does not stand out: a guess by the look is no knowledge
                int right = i.answers.get(0).length(), most = 0;
                for (int k = 1; k < 4; k++) most = Math.max(most, i.answers.get(k).length());
                ok(right <= most * 2, at + ": the right answer is much longer than the others");
                if (i.word()) {
                    words++;
                    continue;
                }
                Grammar.Lesson lesson = g.get(i.lessonId);
                ok(lesson != null, at + ": no lesson " + i.lessonId);
                if (lesson == null) continue;
                ok(lesson.lang == l && lesson.level.equals(level), at + ": " + i.lessonId + " is " + lesson.level);
                byLesson.merge(i.lessonId, 1, Integer::sum);
            }
            ok(of.size() >= 10 && words >= 3, l + " " + level + ": " + of.size() + " questions, " + words + " about words");
            for (Map.Entry<String, Integer> e : byLesson.entrySet()) ok(e.getValue() <= 2, level + ": " + e.getValue() + " questions of " + e.getKey());
        }
        for (PlacementQuestions.Item i : all.all()) {
            Exercises.Question a = i.question(7), b = i.question(7);
            ok(a.options.equals(b.options), i.key() + ": the same order again");
            ok(a.right().equals(i.answers.get(0)), i.key() + ": the right answer");
            ok(all.get(i.key()) == i, i.key() + ": found by its key");
        }
    }

    /** A whole test: no question twice, the second of a level about a word, and the next test asks others. */
    static void test(PlacementQuestions all) {
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) for (int seed = 0; seed < 50; seed++) {
            Random rnd = new Random(seed);
            Set<String> before = new HashSet<>();
            for (int round = 0; round < 2; round++) {
                Placement p = new Placement();
                Set<String> asked = new HashSet<>();
                int wrong = 0;
                while (!p.over()) {
                    String level = p.level();
                    int at = Placement.index(level), nth = p.right(at) + p.wrong(at);
                    PlacementQuestions.Item i = all.next(l, level, nth, asked, before, rnd);
                    ok(i != null && i.level.equals(level) && i.lang == l, "a question of " + level);
                    if (i == null) return;
                    ok(asked.add(i.key()), "asked twice in one test: " + i.key());
                    ok(i.word() == (nth == 1), level + " question " + (nth + 1) + (nth == 1 ? " is about a word" : " is about grammar"));
                    ok(!before.contains(i.key()), "asked in the last test: " + i.key());
                    p.answer(nth != 0);           // one wrong in each level: four questions a level
                    if (nth == 0) wrong++;
                }
                ok(asked.size() == 16 && wrong == 4, "sixteen questions at most: " + asked.size());
                before = asked;
            }
        }
        // everything asked before: still a question
        Set<String> every = new HashSet<>();
        for (PlacementQuestions.Item i : all.all()) every.add(i.key());
        ok(all.next(Lang.DE, "A1", 0, Collections.emptySet(), every, new Random(1)) != null, "asked before: again when no other is left");
        ok(all.next(Lang.DE, "A1", 0, every, Collections.emptySet(), new Random(1)) == null, "all asked in this test: none");
        ok(all.next(Lang.DE, "C1", 0, Collections.emptySet(), Collections.emptySet(), new Random(1)) == null, "no questions for C1");
    }
}
