package io.github.samaliyan.trilingo;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * The daily reminder of Learn: at the chosen time, a notification "Your lesson for today" — only when
 * today's lesson is not done yet. Set again after a restart and after an update ({@link BootReceiver}).
 */
public final class Reminder extends BroadcastReceiver {
    private static final String CHANNEL = "lesson";

    /** Sets (or cancels) the daily alarm from the setting. */
    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, Reminder.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        int minutes = new Store(c).reminder();
        if (minutes < 0) return;
        Calendar at = Calendar.getInstance();
        at.set(Calendar.HOUR_OF_DAY, minutes / 60);
        at.set(Calendar.MINUTE, minutes % 60);
        at.set(Calendar.SECOND, 0);
        if (at.getTimeInMillis() <= System.currentTimeMillis()) at.add(Calendar.DAY_OF_YEAR, 1);
        // not exact to the minute (no special permission, kind to the battery)
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
    }

    /** Whether the daily alarm is there. */
    static boolean isSet(Context c) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, Reminder.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE) != null;
    }

    @Override public void onReceive(Context c, Intent intent) {
        // the course and the saved words are read in the background first (no file read on the main thread)
        final PendingResult done = goAsync();
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            // the word lists too, for today's word: waited for here, never on the main thread
            try {
                Lexicon.load(app, null);
                Lexicon.await(4_000);
            } catch (RuntimeException ignored) {
                // no word of the day then
            }
            Store.afterLoad(done, app, () -> remind(app));
        }, "reminder-load").start();
    }

    private static void remind(Context c) {
        Store store = new Store(c);
        if (store.reminder() < 0) return;
        Course course = Store.course(c);
        long now = System.currentTimeMillis();
        Lang learning = store.learning();
        Course.Track t = course.track(learning);
        if (t.day == Progress.day(now) && t.lessonsToday > 0) return;          // done today
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !nm.areNotificationsEnabled()) return;     // not shown: the week's report waits too
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.learn_reminder),
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        int due = 0;
        for (Notebook.Card card : Store.notebook(c).due(null, null, now, 500)) if (card.lang == learning) due++;
        int streak = Streak.combined(Store.notebook(c).progress, Store.grammarProgress(c), now);
        Intent open = new Intent(c, LearnActivity.class).putExtra(TabBar.EXTRA_TAB, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = streak > 0 ? c.getResources().getQuantityString(R.plurals.learn_reminder_streak, streak, streak)
                : c.getString(R.string.learn_reminder_text, due);
        // and today's word, as on the home page
        Notebook nb = Store.notebook(c);
        // the same word as the home page's card (kept for the day), not another once that one is saved
        String[] day = WordOfDay.forToday(store.dailyWord(), Lexicon.levels(learning), Lexicon.dict(learning), learning,
                store.myLevel(learning), now, x -> nb.isSaved(learning, x) || learning == Lang.DE && nb.isSaved(learning, Lexicon.germanCase(x)));
        String w = day == null ? null : day[0];
        if (day != null && day[1] != null) store.setDailyWord(day[1]);
        if (w != null) text = text + " · " + c.getString(R.string.word_of_day_short, learning == Lang.DE ? Lexicon.germanCase(w) : w);
        // last week's report (once a week): words saved, answers, days, the goal
        long today = Progress.day(now);
        // (on the week's first reminder: Monday, or the first day the reminder comes when Monday was done early)
        long monday = WeekGoal.monday(today);
        boolean report = false;
        if (store.weekReported() < monday) {
            WeekGoal.Report last = WeekGoal.report(nb.progress, now, 1, store.weekGoalFor(monday - 7));
            if (!last.isEmpty()) {
                text = ProgressActivity.lastWeek(c, last) + "\n" + text;
                report = true;
            }
        }
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(c.getString(R.string.learn_reminder_title, learning.label))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(41, n);
            if (report) store.setWeekReported(monday);
        } catch (SecurityException e) {
            // notifications not allowed
        }
    }
}
