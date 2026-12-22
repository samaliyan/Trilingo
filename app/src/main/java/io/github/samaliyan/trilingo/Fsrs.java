package io.github.samaliyan.trilingo;

/**
 * FSRS-5 (Free Spaced Repetition Scheduler, the scheduler Anki uses since 23.10) with its published default
 * weights. Each card has a stability (days until recall falls to 90%) and a difficulty (1 easy … 10 hard); an
 * answer updates both from how much the card was still remembered, and the next review is set at 90% recall.
 * Compared with "×2.5 each time" a hard word comes back sooner, an easy one later, and a word reviewed late
 * (remembered after a long time) is pushed out further.
 *
 * Grades: 1 again, 3 good, 4 easy (2 "hard" is supported, not used by the app's buttons). Pure Java.
 */
final class Fsrs {
    private Fsrs() {}

    static final double[] W = {0.40255, 1.18385, 3.173, 15.69105, 7.1949, 0.5345, 1.4604, 0.0046, 1.54575,
            0.1192, 1.01925, 1.9395, 0.11, 0.29605, 2.2698, 0.2315, 2.9898, 0.51655, 0.6621};
    static final double DECAY = -0.5, FACTOR = 19.0 / 81;
    /** Wanted chance of still knowing a word when it comes back. */
    static final double RETENTION = 0.9;
    static final double MAX_DAYS = 3650;

    static final int AGAIN = 1, HARD = 2, GOOD = 3, EASY = 4;

    /** Chance of recall after {@code days} for a stability of {@code s} days. */
    static double recall(double days, double s) {
        if (s <= 0) return 0;
        return Math.pow(1 + FACTOR * Math.max(0, days) / s, DECAY);
    }

    /** Days until recall falls to {@link #RETENTION}. */
    static double interval(double s) {
        double d = s / FACTOR * (Math.pow(RETENTION, 1 / DECAY) - 1);
        return Math.min(MAX_DAYS, Math.max(1, Math.round(d)));
    }

    static double initStability(int g) {
        return Math.max(0.1, W[g - 1]);
    }

    static double initDifficulty(int g) {
        return clampD(W[4] - Math.exp(W[5] * (g - 1)) + 1);
    }

    static double nextDifficulty(double d, int g) {
        double delta = -W[6] * (g - 3);
        double next = d + delta * (10 - d) / 9;                       // linear damping
        return clampD(W[7] * initDifficulty(EASY) + (1 - W[7]) * next);   // mean reversion
    }

    /** Stability after a review {@code days} after the last one (not the same day). */
    static double nextStability(double d, double s, double days, int g) {
        double r = recall(days, s);
        if (g == AGAIN) {
            double f = W[11] * Math.pow(d, -W[12]) * (Math.pow(s + 1, W[13]) - 1) * Math.exp(W[14] * (1 - r));
            // (never more than a miss on the same day would leave, as in the reference implementation)
            return Math.max(0.1, Math.min(f, s / Math.exp(W[17] * W[18])));
        }
        double hard = g == HARD ? W[15] : 1, easy = g == EASY ? W[16] : 1;
        return s * (Math.exp(W[8]) * (11 - d) * Math.pow(s, -W[9]) * (Math.exp(W[10] * (1 - r)) - 1) * hard * easy + 1);
    }

    /** Stability after a second review on the same day (a word answered "again" earlier in the session). */
    static double sameDayStability(double s, int g) {
        return Math.max(0.1, s * Math.exp(W[17] * (g - 3 + W[18])));
    }

    private static double clampD(double d) {
        return Math.min(10, Math.max(1, d));
    }
}
