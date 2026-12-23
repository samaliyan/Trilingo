package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.List;

/** "To do today" on the first page ({@link TodaySteps}): the order of the steps, what is done, what the card says. */
public final class TodayStepsTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    /** {@code words} due, {@code grammar} questions, words reviewed today, Learn's plan, the Lektion (negative: learned today). */
    static TodaySteps.Known known(int words, int grammar, int reviewed, int lesson, int lektion) {
        TodaySteps.Known k = new TodaySteps.Known();
        k.words = words;
        k.grammar = grammar;
        k.reviewedToday = reviewed;
        k.saved = true;
        k.lesson = lesson;
        k.lektion = Math.abs(lektion);
        k.lektionToday = lektion < 0;
        return k;
    }

    static void is(String steps, TodaySteps.Line line, int next, TodaySteps.Known k, String what) {
        TodaySteps t = new TodaySteps(k);
        eq(steps, t.steps.toString(), what + ": steps");
        eq(line, t.line, what + ": line");
        eq(next, t.next, what + ": next");
    }

    public static void main(String[] args) {
        order();
        newcomer();
        counting();
        backlog();
        same();
        lektion();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void order() {
        int open = TodaySteps.OPEN, begun = TodaySteps.BEGUN, done = TodaySteps.DONE;
        is("[R, L, K]", TodaySteps.Line.WORDS, TodaySteps.REVIEW, known(12, 0, 0, open, 3), "a day of a class student");
        is("[R✓, L, K]", TodaySteps.Line.LESSON, TodaySteps.LESSON, known(0, 0, 12, open, 3), "reviewed");
        is("[R✓, L, K]", TodaySteps.Line.LESSON_GO_ON, TodaySteps.LESSON, known(0, 0, 12, begun, 3), "the lesson begun");
        is("[R✓, L✓, K]", TodaySteps.Line.LEKTION, TodaySteps.LEKTION, known(0, 0, 12, done, 3), "the lesson done");
        is("[R✓, L✓, K✓]", TodaySteps.Line.ALL_DONE, -1, known(0, 0, 12, done, -3), "all done");
        is("[R, L✓]", TodaySteps.Line.WORDS, TodaySteps.REVIEW, known(2, 0, 0, done, 0), "the lesson first, words came since");
        is("[R✓, L✓]", TodaySteps.Line.ALL_DONE, -1, known(0, 0, 0, done, 0), "nothing due, no class (English)");
        is("[R, L]", TodaySteps.Line.WORDS_GRAMMAR, TodaySteps.REVIEW, known(16, 3, 0, open, 0), "words and grammar");
        is("[R, L]", TodaySteps.Line.GRAMMAR, TodaySteps.REVIEW, known(0, 3, 0, open, 0), "only grammar");
        TodaySteps t = new TodaySteps(known(16, 3, 2, open, 0));
        eq(16, t.words, "the words as Practice counts them");
        eq(3, t.grammar, "the questions too");
        TodaySteps.Known k = known(0, 0, 0, open, 0);
        k.saved = false;
        k.learned = true;
        is("[L]", TodaySteps.Line.LESSON, TodaySteps.LESSON, k, "Learn used, no word saved: nothing to review");
    }

    static void newcomer() {
        TodaySteps.Known k = new TodaySteps.Known();
        is("[]", TodaySteps.Line.INVITE, -1, k, "first start, before anything is counted");
        k.words = 0;
        k.lesson = TodaySteps.OPEN;
        is("[]", TodaySteps.Line.INVITE, -1, k, "first start");
        k.words = 4;
        is("[R, L]", TodaySteps.Line.WORDS, TodaySteps.REVIEW, k, "looked-up words are due: a review");
        k = new TodaySteps.Known();
        k.words = 0;
        k.lesson = TodaySteps.OPEN;
        k.lektion = 1;
        is("[L, K]", TodaySteps.Line.LESSON, TodaySteps.LESSON, k, "My class only");
    }

    static void counting() {
        is("[R, L, K]", TodaySteps.Line.COUNTING, -1, known(-1, 0, 0, TodaySteps.UNKNOWN, 2), "right after the start");
        is("[R, L]", TodaySteps.Line.WORDS, TodaySteps.REVIEW, known(5, 0, 0, TodaySteps.UNKNOWN, 0), "the review does not wait for the lesson");
        is("[R✓, L]", TodaySteps.Line.COUNTING, -1, known(0, 0, 5, TodaySteps.UNKNOWN, 0), "the lesson may be done already");
    }

    static void backlog() {
        is("[R, L]", TodaySteps.Line.WORDS, TodaySteps.REVIEW, known(80, 0, 24, TodaySteps.OPEN, 0), "80 due, 24 reviewed");
        is("[R✓, L]", TodaySteps.Line.LESSON, TodaySteps.LESSON, known(80, 0, 25, TodaySteps.OPEN, 0), "80 due, 25 reviewed: enough today");
        is("[R✓, L]", TodaySteps.Line.LESSON, TodaySteps.LESSON, known(3, 0, 15, TodaySteps.OPEN, 0), "three came back");
        is("[R, L]", TodaySteps.Line.GRAMMAR, TodaySteps.REVIEW, known(80, 2, 25, TodaySteps.OPEN, 0), "the grammar questions still");
        TodaySteps.Known k = known(40, 0, 0, TodaySteps.OPEN, 0);
        k.reviewLesson = true;
        is("[R✓, L]", TodaySteps.Line.LESSON, TodaySteps.LESSON, k, "Learn's review lesson");
    }

    static void same() {
        TodaySteps a = new TodaySteps(known(5, 0, 0, TodaySteps.OPEN, 2));
        eq(true, a.same(new TodaySteps(known(5, 0, 1, TodaySteps.OPEN, 2))), "looks the same");
        eq(false, a.same(new TodaySteps(known(4, 0, 1, TodaySteps.OPEN, 2))), "a word fewer");
        eq(false, a.same(new TodaySteps(known(5, 0, 0, TodaySteps.DONE, 2))), "a step ticked");
        eq(false, a.same(null), "nothing drawn yet");
    }

    static void lektion() {
        List<ClassBook.Lektion> book = ClassBook.parse(Arrays.asList(
                "== 1 | Eins | یک | One", "grammar: de-questions", "write: بنویس. | Write.", "word: der Tisch | میز | table",
                "== 2 | Zwei | دو | Two", "grammar: de-numbers", "write: بنویس. | Write.", "word: das Haus | خانه | house")).lektionen;
        eq(2, book.size(), "the sample is read");
        eq(1, TodaySteps.lektion(null, 1, false, w -> ClassPlan.KNOWN, x -> true, w -> false), "the book is not read yet");
        eq(1, TodaySteps.lektion(book, 1, false, w -> ClassPlan.NEW, x -> true, w -> false), "a new word left");
        eq(1, TodaySteps.lektion(book, 1, false, w -> ClassPlan.LEARNING, x -> false, w -> false), "a grammar lesson left");
        eq(1, TodaySteps.lektion(book, 1, true, w -> ClassPlan.LEARNING, x -> true, w -> false), "finished today: that one is ticked");
        eq(2, TodaySteps.lektion(book, 1, false, w -> w.de.contains("Haus") ? ClassPlan.NEW : ClassPlan.LEARNING, x -> true, w -> false), "the next with a new word");
        eq(0, TodaySteps.lektion(book, 1, false, w -> ClassPlan.LEARNING, x -> true, w -> false), "nothing left of any: not a finished one");
        eq(0, TodaySteps.lektion(book, 2, false, w -> ClassPlan.LEARNING, x -> true, w -> false), "nothing left of the last one");
        eq(2, TodaySteps.lektion(book, 2, true, w -> ClassPlan.LEARNING, x -> true, w -> false), "the last one, finished today");
        eq(9, TodaySteps.lektion(book, 9, false, w -> ClassPlan.LEARNING, x -> true, w -> false), "one the book does not have");
    }
}
