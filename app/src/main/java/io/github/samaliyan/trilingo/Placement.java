package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * "Find my level": a short test from A1 up to B2. Each level asks two to four questions: two wrong answers end
 * the test at that level, three right answers (or four questions with one wrong) pass it and the next level
 * starts. The suggested level is the first one not passed (C1 when all four were passed). Pure Java.
 */
final class Placement {
    static final String[] LEVELS = {"A1", "A2", "B1", "B2"};
    /** Wrong answers that end the test at a level. */
    static final int FAIL = 2;
    /** Right answers that pass a level. */
    static final int PASS = 3;
    /** Questions of a level at most. */
    static final int MAX = 4;

    private final int[] right = new int[LEVELS.length], wrong = new int[LEVELS.length];
    private int level;
    private boolean over;

    /** The level being asked, or null when the test is over. */
    String level() {
        return over ? null : LEVELS[level];
    }

    /** The place of a level in {@link #LEVELS}, or -1. */
    static int index(String level) {
        return Arrays.asList(LEVELS).indexOf(level);
    }

    boolean over() {
        return over;
    }

    /** Questions answered so far (all levels). */
    int answered() {
        int n = 0;
        for (int i = 0; i < LEVELS.length; i++) n += right[i] + wrong[i];
        return n;
    }

    int right(int levelIndex) {
        return right[levelIndex];
    }

    int wrong(int levelIndex) {
        return wrong[levelIndex];
    }

    /** The answer to a question of the current level. */
    void answer(boolean ok) {
        if (over) return;
        if (ok) right[level]++;
        else wrong[level]++;
        if (wrong[level] >= FAIL) over = true;
        else if (right[level] >= PASS || right[level] + wrong[level] >= MAX) next();
    }

    /** The level has no questions to ask: the test ends there (it cannot say more). */
    void noQuestions() {
        over = true;
    }

    private void next() {
        level++;
        if (level >= LEVELS.length) {
            level = LEVELS.length;
            over = true;
        }
    }

    /** The test so far as numbers (kept over a rotation): see {@link #restore}. */
    int[] save() {
        int n = LEVELS.length;
        int[] out = new int[2 * n + 2];
        System.arraycopy(right, 0, out, 0, n);
        System.arraycopy(wrong, 0, out, n, n);
        out[2 * n] = level;
        out[2 * n + 1] = over ? 1 : 0;
        return out;
    }

    /** A test as {@link #save} kept it, or null when the numbers are not one. */
    static Placement restore(int[] s) {
        int n = LEVELS.length;
        if (s == null || s.length != 2 * n + 2 || s[2 * n] < 0 || s[2 * n] > n) return null;
        Placement p = new Placement();
        for (int i = 0; i < 2 * n; i++) if (s[i] < 0) return null;
        System.arraycopy(s, 0, p.right, 0, n);
        System.arraycopy(s, n, p.wrong, 0, n);
        p.level = s[2 * n];
        p.over = s[2 * n + 1] == 1 || p.level >= n;
        return p;
    }

    /** Levels passed, from A1 on. */
    int passed() {
        return level;
    }

    /** The names of the levels passed ("A1", "A2" …). */
    List<String> passedLevels() {
        return new ArrayList<>(Arrays.asList(LEVELS).subList(0, Math.min(level, LEVELS.length)));
    }

    /** The level to start at: the first one not passed; C1 when all were passed. */
    String suggested() {
        return level >= LEVELS.length ? "C1" : LEVELS[level];
    }

    /** The lessons of the levels passed that are not done yet (those "Mark as known" marks). */
    static List<Grammar.Lesson> below(List<Grammar.Lesson> all, List<String> passed, GrammarProgress p) {
        return below(all, passed, p, java.util.Collections.emptySet());
    }

    /**
     * {@link #below} without the lessons answered wrong in the test ({@code missed}, lesson ids): those are not
     * known yet, they are to brush up ({@link #brushUp}).
     */
    static List<Grammar.Lesson> below(List<Grammar.Lesson> all, List<String> passed, GrammarProgress p,
                                      java.util.Collection<String> missed) {
        List<Grammar.Lesson> out = new ArrayList<>();
        for (Grammar.Lesson l : all) if (passed.contains(l.level) && !p.done(l.id) && !missed.contains(l.id)) out.add(l);
        return out;
    }

    /** The lessons answered wrong in the test ({@code missed}, lesson ids), in the order of the lessons. */
    static List<Grammar.Lesson> brushUp(List<Grammar.Lesson> all, java.util.Collection<String> missed) {
        List<Grammar.Lesson> out = new ArrayList<>();
        for (Grammar.Lesson l : all) if (missed.contains(l.id)) out.add(l);
        return out;
    }

    /** The first lesson not done of the level (or the level's first lesson), or null when it has none. */
    static Grammar.Lesson start(List<Grammar.Lesson> all, String level, GrammarProgress p) {
        Grammar.Lesson first = null;
        for (Grammar.Lesson l : all) {
            if (!l.level.equals(level)) continue;
            if (first == null) first = l;
            if (!p.done(l.id)) return l;
        }
        return first;
    }

    /** The lessons of a level, in order (the test picks its questions from them). */
    static List<Grammar.Lesson> of(List<Grammar.Lesson> all, String level) {
        List<Grammar.Lesson> out = new ArrayList<>();
        for (Grammar.Lesson l : all) if (l.level.equals(level)) out.add(l);
        return out;
    }
}
