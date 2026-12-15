package io.github.samaliyan.trilingo;

/**
 * A weekly goal of new words and the week's report (Monday to Sunday): words saved, words learned, answers
 * and how many were right, days learned on. Pure Java.
 */
final class WeekGoal {
    /** The goals to choose from (new words a week); 0 = no goal. */
    static final int[] GOALS = {0, 10, 20, 35, 50};

    private WeekGoal() {
    }

    /** The Monday of the week of {@code day} (days since 1970-01-01, a Thursday). */
    static long monday(long day) {
        return day - Math.floorMod(day + 3, 7);
    }

    static final class Report {
        final int saved, learned, answers, right, days, goal;

        Report(int saved, int learned, int answers, int right, int days, int goal) {
            this.saved = saved;
            this.learned = learned;
            this.answers = answers;
            this.right = right;
            this.days = days;
            this.goal = goal;
        }

        /** Right answers in percent, or -1 without answers. */
        int accuracy() {
            return answers == 0 ? -1 : Math.round(100f * right / answers);
        }

        /** The goal's share reached, 0 … 100 (100 without a goal). */
        int percent() {
            return goal <= 0 ? 100 : Math.min(100, Math.round(100f * saved / goal));
        }

        boolean reached() {
            return goal > 0 && saved >= goal;
        }

        boolean isEmpty() {
            return saved == 0 && learned == 0 && answers == 0;
        }
    }

    /** The week {@code weeksAgo} weeks before this one (0 = this week, Monday to today). */
    static Report report(Progress p, long now, int weeksAgo, int goal) {
        long start = monday(Progress.day(now)) - 7L * weeksAgo;
        long end = weeksAgo == 0 ? Progress.day(now) : start + 6;
        int saved = 0, learned = 0, answers = 0, right = 0, days = 0;
        for (long d = start; d <= end; d++) {
            int s = p.on(d, Progress.SAVED), l = p.on(d, Progress.LEARNED);
            int a = p.on(d, Progress.REVIEWS) + p.on(d, Progress.PRACTICE);
            int r = p.on(d, Progress.REVIEWS_RIGHT) + p.on(d, Progress.PRACTICE_RIGHT);
            saved += s;
            learned += l;
            answers += a;
            right += r;
            if (s + l + a + p.on(d, Progress.SPOKEN) > 0) days++;
        }
        return new Report(saved, learned, answers, right, days, goal);
    }
}
