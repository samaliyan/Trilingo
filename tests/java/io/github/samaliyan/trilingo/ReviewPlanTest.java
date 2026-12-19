package io.github.samaliyan.trilingo;

import java.util.List;
import java.util.TimeZone;

/** Hard words (leeches) and the review forecast (1.76). No network, no Android. */
public class ReviewPlanTest {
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

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        hardWords();
        hardDue();
        lapsesCountForgetting();
        forecast();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static final long HOUR = 3_600_000L, DAY = 86_400_000L;
    /** Noon of a summer day in Berlin. */
    static final long NOON = Progress.dayStart(1_752_000_000_000L) + 12 * HOUR;

    /** The review of hard words only: the due ones by due time; none due, all of them anyway. */
    static void hardDue() {
        Notebook nb = new Notebook(null);
        Notebook.Card a = nb.save(Lang.DE, "Haus", "house", "", NOON);
        Notebook.Card b = nb.save(Lang.DE, "Baum", "tree", "Natur", NOON);
        Notebook.Card c = nb.save(Lang.DE, "Hund", "dog", "", NOON);
        Notebook.Card d = nb.save(Lang.DE, "Katze", "", "", NOON);
        a.lapses = b.lapses = d.lapses = 5;
        c.lapses = 1;
        a.due = NOON + DAY;
        b.due = NOON - HOUR;
        d.due = NOON - HOUR;
        List<Notebook.Card> q = nb.hardDue(null, NOON, 10);
        eq(1, q.size(), "only hard words due now with a translation");
        eq("Baum", q.get(0).word, "the due hard word");
        eq(0, nb.hardDue("", NOON, 10).size(), "none due in no folder");
        q = nb.hardDue(null, Long.MAX_VALUE, 10);
        eq(2, q.size(), "anyway: all hard words with a translation");
        eq("Baum", q.get(0).word, "by due time");
        eq(1, nb.hardDue(null, Long.MAX_VALUE, 1).size(), "at most max");
        c.lapses = 4;
        c.due = NOON - 2 * HOUR;
        eq("Hund", nb.hardDue(null, NOON, 10).get(0).word, "a new hard word, the oldest due first");
    }

    /** A lapse is a learned word forgotten, not every "Again" (a new word, or the same word twice in a session). */
    static void lapsesCountForgetting() {
        Notebook nb = new Notebook(null);
        Notebook.Card w = nb.save(Lang.DE, "neu", "new", "", NOON);
        long t = NOON;
        for (int i = 0; i < 5; i++) {
            nb.answer(w, Notebook.AGAIN, t);
            t = w.due + 1;
        }
        eq(0, w.lapses, "a new word answered Again five times: no lapse");
        ok(!Notebook.hard(w), "and not hard on its first day");
        nb.answer(w, Notebook.GOOD, t);
        t = w.due + 1;
        nb.answer(w, Notebook.AGAIN, t);
        eq(1, w.lapses, "learned, then forgotten: one lapse");
        long due = w.due;
        t = w.due + 1;
        nb.answer(w, Notebook.AGAIN, t);
        eq(1, w.lapses, "Again once more in the same session: still one");
        ok(w.due > due, "the schedule itself still moves on");
    }

    static void hardWords() {
        Notebook nb = new Notebook(null);
        Notebook.Card a = nb.save(Lang.DE, "Haus", "house", "", NOON);
        Notebook.Card b = nb.save(Lang.DE, "Baum", "tree", "Natur", NOON);
        Notebook.Card c = nb.save(Lang.EN, "tree", "Baum", "Natur", NOON);
        a.lapses = 3;
        b.lapses = 4;
        c.lapses = 9;
        ok(!Notebook.hard(a), "3 lapses: not hard yet");
        ok(Notebook.hard(b), "4 lapses: hard");
        eq(4, Notebook.HARD_LAPSES, "the line is 4");
        eq(2, nb.hardWords(null).size(), "hard words of all folders");
        eq(2, nb.hardWords("Natur").size(), "hard words of a folder");
        eq(0, nb.hardWords("").size(), "hard words without a folder");
        a.lapses = 4;
        eq(1, nb.hardWords("").size(), "a word gets hard");
        // a card that is not saved (a recent word reviewed) is not counted
        Notebook.Card r = nb.save(Lang.EN, "house", "Haus", "", NOON);
        r.lapses = 7;
        r.saved = false;
        ok(!Notebook.hard(r), "an unsaved card is not hard");
        eq(3, nb.hardWords(null).size(), "unsaved not listed");
        // the hardest first
        List<Notebook.Card> h = nb.hardWords(null);
        eq("tree", h.get(0).word, "the hardest first");
        // lapses grow with "Again": after four, the word is hard; the schedule itself does not change
        Notebook nb2 = new Notebook(null);
        Notebook.Card w = nb2.save(Lang.DE, "gehen", "go", "", NOON);
        long t = NOON;
        for (int i = 0; i < 4; i++) {
            nb2.answer(w, Notebook.GOOD, t);
            t = w.due + 1;
            nb2.answer(w, Notebook.AGAIN, t);
            t = w.due + 1;
        }
        ok(Notebook.hard(w), "four times again: hard");
        Notebook.Card copy = new Notebook(null).save(Lang.DE, "gehen", "go", "", NOON);
        copy.lapses = w.lapses;
        copy.stability = w.stability;
        copy.difficulty = w.difficulty;
        copy.reps = w.reps;
        copy.last = t;
        Notebook.grade(copy, Notebook.GOOD, t);
        Notebook.Card again = new Notebook(null).save(Lang.DE, "gehen", "go", "", NOON);
        again.lapses = 0;
        again.stability = w.stability;
        again.difficulty = w.difficulty;
        again.reps = w.reps;
        again.last = t;
        Notebook.grade(again, Notebook.GOOD, t);
        eq(again.due, copy.due, "being hard does not change the schedule");
    }

    static void forecast() {
        Notebook nb = new Notebook(null);
        String[] words = {"eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben"};
        Notebook.Card[] c = new Notebook.Card[words.length];
        for (int i = 0; i < words.length; i++) {
            c[i] = nb.save(Lang.DE, words[i], "x" + i, "", NOON - DAY);
            c[i].reps = 2;
        }
        long midnight = Progress.dayStart(NOON) + DAY;     // the start of tomorrow
        c[0].due = NOON - 5 * DAY;                          // overdue: today
        c[1].due = NOON + 3 * HOUR;                         // later today
        c[2].due = midnight - 1;                            // the last moment of today
        c[3].due = midnight;                                // exactly at midnight: tomorrow
        c[4].due = midnight + 2 * DAY + HOUR;               // the day after the day after tomorrow
        c[5].due = midnight + 30 * DAY;                     // far later: not in the week
        c[6].due = NOON + HOUR;
        c[6].saved = false;                                 // not a saved word: not counted
        int[] f = nb.forecast(NOON, 8);
        eq(8, f.length, "eight days");
        eq(3, f[0], "today, with the overdue ones");
        eq(1, f[1], "tomorrow from midnight");
        eq(0, f[2], "nothing the day after");
        eq(1, f[3], "in three days");
        int week = 0;
        for (int i = 1; i < 8; i++) week += f[i];
        eq(2, week, "tomorrow and the six days after it");
        // "Next 7 days" on Progress: today (overdue included) and the six days after it, the chart's seven bars
        int[] f7 = nb.forecast(NOON, 7);
        eq(f[0] + f[1] + f[2] + f[3] + f[4] + f[5] + f[6], Notebook.total(f7), "Next 7 days counts today and six more");
        eq(0, Notebook.total(new int[0]), "no days: none");
        // a card without a translation is not reviewed, so not forecast either
        c[1].back = "";
        eq(2, nb.forecast(NOON, 8)[0], "no translation: not due");
        eq(0, nb.forecast(NOON, 0).length, "no days");

        // the clocks change (Berlin, last Sunday of October 2025: 26 Oct, 3:00 → 2:00): the days still split at
        // local midnight
        long beforeChange = Progress.dayStart(1_761_400_000_000L) + 12 * HOUR;      // 25 Oct 2025, noon
        Notebook n2 = new Notebook(null);
        Notebook.Card x = n2.save(Lang.EN, "clock", "Uhr", "", beforeChange - DAY);
        x.reps = 1;
        long sundayStart = Progress.dayStart(beforeChange) + DAY;          // 26 Oct 00:00 (still summer time)
        long mondayStart = Progress.dayStart(sundayStart + 25 * HOUR);     // 27 Oct 00:00 (winter time)
        ok(mondayStart - sundayStart == 25 * HOUR, "the day of the change has 25 hours");
        x.due = mondayStart - 1;
        eq(1, n2.forecast(beforeChange, 3)[1], "the last moment of the long day is still that day");
        x.due = mondayStart;
        eq(1, n2.forecast(beforeChange, 3)[2], "local midnight after the change is the next day");
    }
}
