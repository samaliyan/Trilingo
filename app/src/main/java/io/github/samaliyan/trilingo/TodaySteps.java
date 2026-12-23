package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * "To do today" on the first page: what comes next today, in one order — the words due for review, today's lesson of
 * Learn, the Lektion of My class. The numbers are the ones Practice ({@link DueCount}), Learn ({@link LearnDay}) and My
 * class have worked out; here is only the order, what counts as done and what the card says. Pure Java.
 */
final class TodaySteps {
    static final int REVIEW = 0, LESSON = 1, LEKTION = 2;
    /** Learn's plan of today: not worked out yet, nothing of it done, begun, done. */
    static final int UNKNOWN = 0, OPEN = 1, BEGUN = 2, DONE = 3;

    /** What the card's line says. */
    enum Line {
        /** Nothing learned and nothing saved yet: an invitation. */
        INVITE,
        /** The next step is not known yet. */
        COUNTING,
        /** Words to review (and grammar questions); only grammar questions. */
        WORDS, WORDS_GRAMMAR, GRAMMAR,
        /** Today's lesson; the rest of it. */
        LESSON, LESSON_GO_ON,
        LEKTION,
        ALL_DONE
    }

    /** What the other screens know. */
    static final class Known {
        /** Words due as Practice offers them ({@link DueCount#total} without the grammar; -1: not counted), grammar questions due. */
        int words = -1, grammar;
        /** Words reviewed today; Learn's review lesson of today is done. */
        int reviewedToday;
        boolean reviewLesson;
        /** There are saved words; Learn was used in the language learned. */
        boolean saved, learned;
        /** Learn's plan of today: {@link #UNKNOWN} to {@link #DONE}. */
        int lesson = UNKNOWN;
        /** The Lektion of My class to go on with (0: My class is not used), and whether something of it was learned today. */
        int lektion;
        boolean lektionToday;
    }

    static final class Step {
        final int kind;
        final boolean done;

        Step(int kind, boolean done) {
            this.kind = kind;
            this.done = done;
        }

        @Override public String toString() {
            return "RLK".charAt(kind) + (done ? "✓" : "");
        }

        @Override public boolean equals(Object o) {
            return o instanceof Step && ((Step) o).kind == kind && ((Step) o).done == done;
        }

        @Override public int hashCode() {
            return kind * 2 + (done ? 1 : 0);
        }
    }

    final List<Step> steps = new ArrayList<>();
    final Line line;
    /** The step the button opens: the first one not done; -1: none (all done, or not known yet). */
    final int next;
    /** The words and grammar questions left for today, as the line names them; the Lektion. */
    final int words, grammar, lektion;

    TodaySteps(Known k) {
        lektion = k.lektion;
        boolean counted = k.words >= 0;
        // a backlog is worked off day by day, as in Learn's review step: enough of it reviewed is enough for today
        boolean enough = k.reviewLesson || k.reviewedToday >= (k.words > LearnDay.REVIEW_MORE ? LearnDay.REVIEW_MORE : LearnDay.REVIEW);
        words = !counted || enough ? 0 : k.words;
        grammar = counted ? Math.max(0, k.grammar) : 0;
        boolean review = words + grammar > 0;
        if (!k.saved && !k.learned && k.lektion == 0 && !review) {
            line = Line.INVITE;
            next = -1;
            return;
        }
        // (without a saved word and with nothing to review there is no such step)
        if (k.saved || review || k.reviewedToday > 0) steps.add(new Step(REVIEW, counted && !review));
        steps.add(new Step(LESSON, k.lesson == DONE));
        if (k.lektion > 0) steps.add(new Step(LEKTION, k.lektionToday));
        int first = -1;
        for (Step s : steps) if (!s.done && first < 0) first = s.kind;
        boolean known = first == REVIEW ? counted : first != LESSON || k.lesson != UNKNOWN;
        next = known ? first : -1;
        line = !known ? Line.COUNTING
                : first < 0 ? Line.ALL_DONE
                : first == LEKTION ? Line.LEKTION
                : first == LESSON ? k.lesson == BEGUN ? Line.LESSON_GO_ON : Line.LESSON
                : words == 0 ? Line.GRAMMAR : grammar > 0 ? Line.WORDS_GRAMMAR : Line.WORDS;
    }

    /** Whether the card would look the same. */
    boolean same(TodaySteps o) {
        return o != null && line == o.line && words == o.words && grammar == o.grammar && lektion == o.lektion && steps.equals(o.steps);
    }

    /**
     * The Lektion to go on with: the one opened last, or the first one after it with something new left ("Before
     * class": a word not met, a grammar lesson not done), unless something of it was learned today.
     * 0 when nothing is left up to the last one. {@code book} null: not read.
     */
    static int lektion(List<ClassBook.Lektion> book, int last, boolean today, ToIntFunction<ClassBook.Word> status,
                       Predicate<String> lessonDone, Predicate<ClassBook.Word> taken) {
        ClassBook.Lektion k = book == null || today ? null : ClassBook.byNumber(book, last);
        if (k == null) return last;
        for (int n = last; k != null; k = ClassBook.byNumber(book, ++n)) {
            ClassPlan.Before b = ClassPlan.before(k, status, lessonDone, taken);
            if (b.newWords > 0 || !b.lessonsDone) return n;
        }
        return 0;
    }
}
