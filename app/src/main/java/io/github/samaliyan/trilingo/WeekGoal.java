package io.github.samaliyan.trilingo;

/**
 * A weekly goal of new words and the week's report (Monday to Sunday): words saved, words learned, answers
 * and how many were right, days learned on. Pure Java.
 */
final class WeekGoal {
    /** The goals to choose from (new words a week); 0 = no goal. */
    static final int[] GOALS = {0, 10, 20, 35, 50};

    /**
     * The settings' names: the goal chosen, and the mark of a learner who began without one (2.09). Before that everybody
     * had {@link #FORMER} without having been asked; who worked with it keeps it.
     */
    static final String KEY = "weekGoal", NONE = "weekGoalNone";
    static final int FORMER = 20;

    private WeekGoal() {
    }

    /** The goal in effect: the one {@code chosen} (null: none was), else none for who began without one. */
    static int inEffect(Integer chosen, boolean none) {
        return chosen != null && Backup.settingOk(KEY, chosen) ? chosen : none ? 0 : FORMER;
    }

    /** No goal from now on: none was chosen, and nothing was ever saved or practised with the former one. */
    static boolean beginsWithout(boolean chosen, boolean notebookKept) {
        return !chosen && !notebookKept;
    }

    /** A backup of a learner who had the former goal without choosing it (a version before 2.09 does not say so): it comes along. */
    static void fromBackup(java.util.Map<String, String> settings) {
        if (!settings.isEmpty() && !settings.containsKey(KEY) && !settings.containsKey(NONE)) settings.put(KEY, "i:" + FORMER);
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
