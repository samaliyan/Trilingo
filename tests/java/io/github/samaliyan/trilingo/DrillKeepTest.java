package io.github.samaliyan.trilingo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** What the drills keep and say: a round's questions in a screen's saved state, a table's cells for a screen reader. */
public final class DrillKeepTest {
    private static int checks, failures;
    private static final String A = "app/src/main/assets/";

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    private static void same(String got, String want, String what) {
        check(want.equals(got), what + ": got '" + got + "', want '" + want + "'");
    }

    /** Through a real (de)serialization, as after the app was closed in the background. */
    private static Object again(java.io.Serializable x) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ObjectOutputStream o = new ObjectOutputStream(b)) {
            o.writeObject(x);
        }
        try (ObjectInputStream i = new ObjectInputStream(new ByteArrayInputStream(b.toByteArray()))) {
            return i.readObject();
        }
    }

    private static void questions() throws Exception {
        Grammar g = PracticeDataTest.grammar();
        Exercises ex = new Exercises(g, Nouns.read(new FileInputStream(A + "de_nouns.txt")), Levels.read(new FileInputStream(A + "levels_de.txt")),
                Words.read(Lang.DE, new FileInputStream(A + "words_de.txt")), new Random(5));
        int kinds = 0, reasons = 0, why = 0, rules = 0;
        for (Lang lang : new Lang[]{Lang.DE, Lang.EN}) for (Grammar.Lesson l : g.of(lang)) {
            List<Exercises.Question> qs = ex.practice(l, 6);
            List<Exercises.Question> back = KeptQuestions.unpack(again(KeptQuestions.pack(qs)));
            check(back != null && back.size() == qs.size(), l.id + ": as many questions");
            if (back == null) continue;
            for (int i = 0; i < qs.size(); i++) {
                Exercises.Question q = qs.get(i), b = back.get(i);
                kinds |= 1 << q.type;
                if (!q.reasons.isEmpty()) reasons++;
                if (!q.why.isEmpty()) why++;
                if (!q.rule.isEmpty()) rules++;
                check(q.type == b.type && q.answer == b.answer && q.prompt.equals(b.prompt) && q.hint.equals(b.hint)
                        && q.options.equals(b.options) && q.explain.equals(b.explain) && java.util.Objects.equals(q.lessonId, b.lessonId)
                        && q.sentence.equals(b.sentence) && q.target.equals(b.target) && q.reasons.equals(b.reasons)
                        && q.why.equals(b.why) && q.rule.equals(b.rule) && Exercises.key(q).equals(Exercises.key(b)),
                        l.id + ": the same question: " + q.text());
            }
        }
        check(kinds == 63, "every kind of question was kept once: " + Integer.toBinaryString(kinds));
        check(reasons > 0 && why > 0 && rules > 0, "with reasons, whys and rules: " + reasons + " " + why + " " + rules);
        check(KeptQuestions.unpack(null) == null && KeptQuestions.unpack("x") == null, "not a list");
        check(KeptQuestions.unpack(new ArrayList<>(Arrays.asList("x"))) == null, "a list of something else");
    }

    private static void table() {
        List<String[]> t = Arrays.asList(new String[]{"", "Präsens", "Präteritum"}, new String[]{"ich", "gehe", "ging"},
                new String[]{"du", "gehst", "–"}, new String[]{"", "x", "y"});
        same(TableQuiz.where(t, 1, 2, null, null), "Präteritum, ich", "column and row");
        same(TableQuiz.where(t, 1, 0, null, null), "", "a row's own name");
        same(TableQuiz.where(t, 0, 1, null, null), "", "the header");
        same(TableQuiz.where(t, 3, 1, null, null), "Präsens", "a row without a name");
        boolean[][] hidden = {{false, false, false}, {true, true, false}, {false, true, false}, {false, false, false}};
        int[][] states = new int[4][3];
        same(TableQuiz.where(t, 1, 1, hidden, states), "Präsens", "a covered row name is not given away");
        states[1][0] = TableQuiz.KNEW;
        same(TableQuiz.where(t, 1, 1, hidden, states), "Präsens, ich", "a row name shown is said");
        List<String[]> kasus = Arrays.asList(new String[]{"Kasus", "m"}, new String[]{"Dativ", "dem"});
        same(TableQuiz.where(kasus, 1, 0, new boolean[][]{{false, false}, {true, false}}, new int[2][2]), "Kasus", "the first column asked");
    }

    public static void main(String[] args) throws Exception {
        questions();
        table();
        System.out.println("DrillKeepTest: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
