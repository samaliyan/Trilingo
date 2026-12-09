package io.github.samaliyan.trilingo;

import java.util.function.LongPredicate;

/**
 * The one day streak of the app: days in a row on which the learner did anything — a word reviewed, practised,
 * saved or spoken (the notebook's {@link Progress}) or grammar learned (a lesson card, a grammar review or
 * mistake answered: {@link GrammarProgress}). Both keep their own days as they always did; this only reads
 * them. Day numbers are days since 1970 in the phone's time zone ({@link Progress#day}), the same numbers
 * GrammarProgress keeps. Pure Java (tested).
 */
final class Streak {
    /** Days looked back for the best streak (both logs keep about two years). */
    static final int WINDOW = 1000;

    private Streak() {
    }

    /** Days in a row with {@code active} that end on day {@code day}. */
    static int run(LongPredicate active, long day) {
        int n = 0;
        while (n <= WINDOW && active.test(day - n)) n++;
        return n;
    }

    /** Days in a row up to today, or up to yesterday while today has nothing yet. */
    static int current(LongPredicate active, long today) {
        return active.test(today) ? run(active, today) : run(active, today - 1);
    }

    /** The longest run of days in a row within the {@link #WINDOW} days up to today. */
    static int best(LongPredicate active, long today) {
        int best = 0, run = 0;
        for (long d = today - WINDOW; d <= today; d++) {
            run = active.test(d) ? run + 1 : 0;
            best = Math.max(best, run);
        }
        return best;
    }

    /** A day with words or grammar. */
    static LongPredicate either(Progress words, GrammarProgress grammar) {
        return d -> words.active(d) || grammar != null && grammar.activeOn(d);
    }

    /** The streak: days in a row with words or grammar, up to today (or yesterday while today has nothing yet). */
    static int combined(Progress words, GrammarProgress grammar, long now) {
        return current(either(words, grammar), Progress.day(now));
    }

    /** The best streak of words or grammar: at least the best of each alone (their days may be older). */
    static int bestCombined(Progress words, GrammarProgress grammar, long now) {
        int best = Math.max(best(either(words, grammar), Progress.day(now)), words.bestStreak());
        return grammar == null ? best : Math.max(best, grammar.bestStreak());
    }

    /** True when something was learned today. */
    static boolean activeToday(Progress words, GrammarProgress grammar, long now) {
        return either(words, grammar).test(Progress.day(now));
    }
}
