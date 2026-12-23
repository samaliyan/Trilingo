package io.github.samaliyan.trilingo;

import java.util.Calendar;

/** When the daily reminder ({@link Reminder}) comes next, in the phone's own time: at most once a day. Pure Java. */
final class ReminderTime {
    private ReminderTime() {
    }

    /** Android may bring the alarm this much after its time (the shortest it allows without a permission of its own). */
    static final long WINDOW = 10 * 60_000L;
    /** After midnight a reminder of the evening before is left out when it comes later than this. */
    private static final long LATE = 2 * 3600_000L;

    /**
     * The next time for a reminder at {@code minutes} after midnight. {@code fired}, {@code shown}: the days ({@link
     * Progress#day}) the alarm last came and a reminder was last shown. While today's alarm may still be on its way
     * (its window) and has not come, it is due now: setting it anew (the clock was corrected) must not lose it.
     * Only today's own number counts: one written while the clock was wrong (next year) stops nothing.
     */
    static long next(long now, int minutes, long fired, long shown) {
        long day = Progress.day(now), today = at(now, minutes, 0);
        if (shown != day) {
            if (today > now) return today;
            if (fired != day && now - today < WINDOW) return now;
        }
        return at(now, minutes, 1);
    }

    /** The time {@code minutes} after midnight on the day of {@code now}, or {@code days} later: by the clock, also when summer time begins. */
    static long at(long now, int minutes, int days) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DAY_OF_YEAR, days);
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Whether a reminder planned for {@code planned} is still shown {@code now}: a phone that lay still all evening does not remind at night. */
    static boolean stillDue(long planned, long now) {
        return Progress.day(now) == Progress.day(planned) || now - planned >= 0 && now - planned < LATE;
    }
}
