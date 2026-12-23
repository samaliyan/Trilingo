package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * Learn's one course: per language and level, one path of the level's word units ({@link Course#units}) and its
 * grammar lessons (in the order of the Grammar reference), and the plan for today drawn from it. Pure Java.
 *
 * <p>The interleave rule: with U word units and G grammar lessons, grammar lesson j (0-based) comes right before
 * word unit floor(j·U/G). So the first grammar lesson opens the level, the others follow evenly, one every U/G
 * units (several in a row when the level has more lessons than units), and the last one comes before the last
 * unit. Without units the path is the grammar lessons alone; without lessons, the units alone.
 */
final class LearnPath {
    private LearnPath() { }

    static final int UNIT = 0, GRAMMAR = 1;

    /** One step of the path: a word unit (index into the units) or a grammar lesson (index into the lessons). */
    static final class Item {
        final int kind, index;

        Item(int kind, int index) {
            this.kind = kind;
            this.index = index;
        }

        boolean unit() {
            return kind == UNIT;
        }

        @Override public boolean equals(Object o) {
            return o instanceof Item && ((Item) o).kind == kind && ((Item) o).index == index;
        }

        @Override public int hashCode() {
            return kind * 100003 + index;
        }

        @Override public String toString() {
            return (kind == UNIT ? "U" : "G") + index;
        }
    }

    /** The word unit that grammar lesson {@code j} comes before: floor(j·U/G). */
    static int slot(int j, int units, int lessons) {
        return lessons <= 0 ? 0 : (int) ((long) j * units / lessons);
    }

    /** The path of a level with {@code units} word units and {@code lessons} grammar lessons. */
    static List<Item> of(int units, int lessons) {
        return of(units, lessons, units);
    }

    /** As above with the lessons spread over the first {@code over} units only: at A1 the lessons go with the units by theme. */
    static List<Item> of(int units, int lessons, int over) {
        List<Item> out = new ArrayList<>(units + lessons);
        int j = 0;
        for (int u = 0; u < units; u++) {
            while (j < lessons && slot(j, Math.min(over, units), lessons) <= u) out.add(new Item(GRAMMAR, j++));
            out.add(new Item(UNIT, u));
        }
        while (j < lessons) out.add(new Item(GRAMMAR, j++));
        return out;
    }

    /** The grammar lessons of one level, in the order given (the Grammar reference's order of the language). */
    static List<Grammar.Lesson> lessons(List<Grammar.Lesson> ofLang, String level) {
        List<Grammar.Lesson> out = new ArrayList<>();
        for (Grammar.Lesson l : ofLang) if (l.level.equals(level)) out.add(l);
        return out;
    }

    /** Where an item is on the path, or -1. */
    static int position(List<Item> path, int kind, int index) {
        for (int i = 0; i < path.size(); i++) if (path.get(i).kind == kind && path.get(i).index == index) return i;
        return -1;
    }

    /**
     * The learner's place on the path: the current word unit's place; when the level has no units, the end
     * (every grammar lesson is "at or before" it).
     */
    static int current(List<Item> path, int currentUnit) {
        int p = position(path, UNIT, currentUnit);
        return p >= 0 ? p : path.size() - 1;
    }

    /**
     * The grammar lesson of today's plan: the first grammar item not done at or before the place {@code upTo}
     * (its place on the path), or -1.
     */
    static int nextGrammar(List<Item> path, int upTo, IntPredicate lessonDone) {
        for (int i = 0; i <= upTo && i < path.size(); i++) {
            Item it = path.get(i);
            if (!it.unit() && !lessonDone.test(it.index)) return i;
        }
        return -1;
    }

    /**
     * The part of the path shown around the learner's place (as the units before: two before, four after):
     * {from, to} (to exclusive). The rest is a note ("12 earlier steps", "30 more steps").
     */
    static int[] window(int size, int current) {
        int from = Math.max(0, current - 2), to = Math.min(size, current + 5);
        return new int[]{from, Math.max(from, to)};
    }

    // ------------------------------------------------------------------ one level

    /**
     * The level of a language: the learner's level ({@code myLevel}, set in Me, by Find my level or in Words from
     * a text). Once, the first time the two are joined ({@code joined} false), a plan already started keeps the
     * level it shows ({@code trackLevel}), and that becomes the learner's level.
     */
    static String oneLevel(String trackLevel, boolean started, String myLevel, boolean joined) {
        List<String> valid = Arrays.asList(Grammar.LEVELS);
        if (!joined && started && valid.contains(trackLevel)) return trackLevel;
        return valid.contains(myLevel) ? myLevel : valid.contains(trackLevel) ? trackLevel : "A1";
    }

    // ------------------------------------------------------------------ the plan for today

    /** The steps of today, in order: new words, a text to read with them, the next grammar lesson, reviews, weak spots. */
    static final int WORDS = 0, LESSON = 1, REVIEW = 2, WEAK = 3, READ = 4;

    static final class Step {
        final int kind;
        final boolean done;

        Step(int kind, boolean done) {
            this.kind = kind;
            this.done = done;
        }

        @Override public String toString() {
            return "WLRKT".charAt(kind) + (done ? "✓" : "");
        }
    }

    /**
     * Today's steps. New words: while some of the current unit are left for today ({@code newLeft}), done once
     * today's are met. The grammar lesson: when one is waiting at or before the learner's place
     * ({@code grammarWaiting}), done when one of the path was finished today. Reviews: words due and today's
     * grammar questions, done when none is left and something was reviewed today. Weak spots: done once drilled today.
     */
    static List<Step> today(int newLeft, int newToday, boolean grammarWaiting, boolean grammarDoneToday,
                            int dueWords, int grammarQuestions, boolean reviewedToday, int weak, boolean weakDoneToday) {
        return today(newLeft, newToday, grammarWaiting, grammarDoneToday, dueWords, grammarQuestions, reviewedToday, weak,
                weakDoneToday, false, false);
    }

    /**
     * As above, with a text to read right after the new words: when one has today's new words in it
     * ({@code readFound}, looked for once some were met), done once one was read to its end today ({@code readDone}).
     */
    static List<Step> today(int newLeft, int newToday, boolean grammarWaiting, boolean grammarDoneToday,
                            int dueWords, int grammarQuestions, boolean reviewedToday, int weak, boolean weakDoneToday,
                            boolean readFound, boolean readDone) {
        List<Step> out = new ArrayList<>();
        if (newLeft > 0 || newToday > 0) out.add(new Step(WORDS, newLeft <= 0));
        if (newToday > 0 && (readFound || readDone)) out.add(new Step(READ, readDone));
        if (grammarWaiting || grammarDoneToday) out.add(new Step(LESSON, !grammarWaiting));
        if (dueWords > 0 || grammarQuestions > 0 || reviewedToday) out.add(new Step(REVIEW, dueWords <= 0 && grammarQuestions <= 0));
        if (weak > 0 || weakDoneToday) out.add(new Step(WEAK, weakDoneToday));
        return out;
    }

    /** The first step not done (what Continue opens), or -1 when all are done. */
    static int firstOpen(List<Step> steps) {
        for (int i = 0; i < steps.size(); i++) if (!steps.get(i).done) return i;
        return -1;
    }

    /**
     * The text to read with today's new words: of {@code texts} (each as its sentences in the language learned) one in
     * which many of {@code words} stand (each word with its forms, the base form first; counted once a word); -1 when
     * none has any. Of two with as many the shorter one (a story of 750 words has a word of the day by chance, and takes
     * eight minutes), and one not read yet ({@code read}, may be null) before one that is: a text read comes again only
     * for three times as many of the words. The easier texts are the shorter ones: each level a text is under the learner's
     * ({@code below}, may be null) makes it worth a third less, or somebody at B1 would mostly read A1.
     */
    static int bestText(List<String> texts, List<List<String>> words, boolean[] read, int[] below) {
        int best = -1;
        double most = 0;
        if (texts == null || words == null) return -1;
        for (int i = 0; i < texts.size(); i++) {
            String t = texts.get(i);
            if (t == null || t.isEmpty()) continue;
            int n = 0;
            for (List<String> forms : words) if (forms != null && !forms.isEmpty() && WordOfDay.place(t, forms) != null) n++;
            double worth = n / (300.0 + Stories.words(t).size()) / (read != null && i < read.length && read[i] ? 3 : 1);
            if (below != null && i < below.length) worth *= Math.pow(0.7, Math.max(0, below[i]));
            if (worth > most) {
                most = worth;
                best = i;
            }
        }
        return best;
    }

    /** How many levels {@code text} is under {@code mine} ("A1" for a learner at B1: 2), 0 when it is not or one is not known. */
    static int below(String text, String mine) {
        List<String> levels = java.util.Arrays.asList("A1", "A2", "B1", "B2", "C1", "C2");
        int t = levels.indexOf(text), m = levels.indexOf(mine);
        return t < 0 || m < 0 ? 0 : Math.max(0, m - t);
    }

    /** Whether any step is done (the button then says Continue instead of Start). */
    static boolean anyDone(List<Step> steps) {
        for (Step s : steps) if (s.done) return true;
        return false;
    }
}
