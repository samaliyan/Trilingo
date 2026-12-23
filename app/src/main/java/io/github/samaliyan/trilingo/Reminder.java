package io.github.samaliyan.trilingo;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;


/**
 * The daily reminder of Learn: at the chosen time, a notification "Your lesson for today" — only when
 * nothing was learned today yet. Set again after a restart and after an update ({@link BootReceiver}).
 */
public final class Reminder extends BroadcastReceiver {
    private static final String CHANNEL = "lesson";
    /** "Show" on the reminder's question: the notification again, with the answer. */
    static final String ACTION_SHOW = "io.github.samaliyan.trilingo.REMINDER_SHOW";
    private static final String EXTRA_TITLE = "title", EXTRA_TEXT = "text", EXTRA_QUESTION = "question", EXTRA_ANSWER = "answer";
    private static final int ID = 41;
    /** On the review opened by "Review now": the review takes the notification away ({@link #cancel}). */
    static final String EXTRA_FROM_REMINDER = "fromReminder";

    /** Sets (or cancels) the daily alarm from the setting. */
    static synchronized void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        int minutes = new Store(c).reminder();
        SharedPreferences p = prefs(c);
        long at = minutes < 0 ? 0 : ReminderTime.next(System.currentTimeMillis(), minutes, p.getLong(K_FIRED, 0), p.getLong(K_SHOWN, 0));
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, Reminder.class).putExtra(EXTRA_AT, at),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (minutes < 0) return;
        // within ten minutes (no special permission). Not a repeating one: that may come at any time of the day,
        // up to 18 hours late; each reminder sets the next
        am.setWindow(AlarmManager.RTC_WAKEUP, at, ReminderTime.WINDOW, pi);
    }

    /** The time was chosen by hand: one that is over today is for tomorrow, also when it was a minute ago. */
    static void chosen(Context c) {
        int minutes = new Store(c).reminder();
        long now = System.currentTimeMillis();
        if (minutes >= 0 && ReminderTime.at(now, minutes, 0) <= now) prefs(c).edit().putLong(K_FIRED, Progress.day(now)).apply();
        schedule(c);
    }

    /** The time the alarm was set for; the days it last came, and a reminder was last shown. */
    private static final String EXTRA_AT = "at", PREFS = "reminder", K_FIRED = "fired", K_SHOWN = "shown";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Whether a reminder can be seen: notifications are on for the app, and the reminder's own were not switched off. */
    static boolean canShow(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !nm.areNotificationsEnabled()) return false;
        NotificationChannel ch = nm.getNotificationChannel(CHANNEL);
        return ch == null || ch.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    /** The phone's page where the app's notifications are switched on. */
    static void openSettings(android.app.Activity a) {
        NotificationManager nm = (NotificationManager) a.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean app = nm == null || !nm.areNotificationsEnabled();
        Intent it = new Intent(app ? android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS : android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.getPackageName());
        if (!app) it.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL);
        try {
            a.startActivity(it);
        } catch (RuntimeException e) {
            // a phone without that page: said where it is
            android.widget.Toast.makeText(a, R.string.learn_reminder_no_notifications, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** Whether the daily alarm is there. */
    static boolean isSet(Context c) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, Reminder.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE) != null;
    }

    @Override public void onReceive(Context c, Intent intent) {
        if (intent != null && ACTION_SHOW.equals(intent.getAction())) {
            showAnswer(c.getApplicationContext(), intent);
            return;
        }
        // (0: an alarm of a version before 2.09)
        final long at = intent == null ? 0 : intent.getLongExtra(EXTRA_AT, 0), planned = at > 0 ? at : System.currentTimeMillis();
        // the course and the saved words are read in the background first (no file read on the main thread)
        final PendingResult done = goAsync();
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                // set anew for tomorrow by the clock: a fixed 24 hours would move by one when summer time begins or ends
                prefs(app).edit().putLong(K_FIRED, Progress.day(planned)).apply();
                schedule(app);
                // the word lists too, for today's word: waited for here, never on the main thread
                WidgetUpdate.warm(app);
            } catch (RuntimeException ignored) {
                // no word of the day then
            }
            Store.afterLoad(done, app, () -> remind(app, planned));
        }, "reminder-load").start();
    }

    private static void remind(Context c, long planned) {
        Store store = new Store(c);
        if (store.reminder() < 0) return;
        long now = System.currentTimeMillis(), day = Progress.day(planned);
        if (!ReminderTime.stillDue(planned, now) || prefs(c).getLong(K_SHOWN, 0) == day) return;
        Lang learning = store.learning();
        // something was practised today (words or grammar, in Learn or in Practice): nothing to remind of; a word looked up
        // and saved is not yet practice
        for (long d = day; d <= Progress.day(now); d++)
            if (Store.notebook(c).progress.practised(d) || Store.grammarProgress(c).activeOn(d)) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !canShow(c)) return;     // not shown: the week's report waits too
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.learn_reminder),
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        int due = WordWidget.queue(c, Store.notebook(c), now).size();      // the number the Practice tab and the widget show
        int streak = Streak.combined(Store.notebook(c).progress, Store.grammarProgress(c), now);
        PendingIntent pi = learn(c);
        String text = streak > 0 ? c.getResources().getQuantityString(R.plurals.learn_reminder_streak, streak, streak)
                : due == 0 ? c.getString(R.string.learn_reminder_new)
                : c.getResources().getQuantityString(R.plurals.learn_reminder_due, due, due);
        // and today's word, as on the home page
        Notebook nb = Store.notebook(c);
        // the same word as the home page's card (kept for the day), not another once that one is saved; on the widget too
        String w = WidgetProvider.dayWord(c);
        if (w != null) text = text + " · " + c.getString(R.string.word_of_day_short, w);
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
        // a question from a word due for review: recalled before the answer is shown
        ReminderQuestion q = ReminderQuestion.pick(nb.due(null, null, now, 500), learning, today);
        String title = c.getString(R.string.learn_reminder_title, learning.label);
        Notification n;
        if (q != null && (learning == Lang.DE || learning == Lang.EN)) {
            String question = c.getString(learning == Lang.DE ? R.string.reminder_ask_de : R.string.reminder_ask_en, q.meaning);
            String word = q.card.word;
            String article = learning == Lang.DE ? ReviewModes.articleOf(word, Lexicon.nouns()) : null;
            String answer = c.getString(R.string.reminder_answer, q.meaning, article != null ? article + " " + word : word);
            n = build(c, title, question + "\n" + text, pi, question, answer, text, false);
        } else {
            n = build(c, title, text, pi, null, null, text, false);
        }
        try {
            nm.notify(ID, n);
            prefs(c).edit().putLong(K_SHOWN, day).apply();
            if (report) store.setWeekReported(monday);
        } catch (SecurityException e) {
            // notifications not allowed
        }
    }

    /**
     * The reminder's notification. With a {@code question}: "Show" (the answer in the notification, once
     * {@code answered}) and "Review now" (the review of due words).
     */
    private static Notification build(Context c, String title, String text, PendingIntent open, String question,
                                      String answer, String rest, boolean answered) {
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true);
        if (question != null) {
            android.graphics.drawable.Icon icon = android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_tile);
            if (!answered) {
                Intent show = new Intent(c, Reminder.class).setAction(ACTION_SHOW).putExtra(EXTRA_TITLE, title)
                        .putExtra(EXTRA_TEXT, rest).putExtra(EXTRA_QUESTION, question).putExtra(EXTRA_ANSWER, answer);
                PendingIntent sp = PendingIntent.getBroadcast(c, 2, show, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                b.addAction(new Notification.Action.Builder(icon, c.getString(R.string.reminder_show), sp).build());
            }
            // an action's tap does not take the notification away by itself: the review it opens does
            Intent review = DoorActivity.intent(c, WayIn.REVIEW).putExtra(EXTRA_FROM_REMINDER, true);
            PendingIntent rp = PendingIntent.getActivity(c, 3, review, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(icon, c.getString(R.string.reminder_review_now), rp).build());
            // shown again with the answer: quietly, no second sound
            if (answered) b.setOnlyAlertOnce(true);
        }
        return b.build();
    }

    /** A tap on the reminder: the Learn tab, over whatever is open in the app ({@link DoorActivity}). */
    private static PendingIntent learn(Context c) {
        return PendingIntent.getActivity(c, 1, DoorActivity.intent(c, WayIn.LEARN), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** The reminder's notification taken away (its "Review now" was used). */
    static void cancel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(ID);
    }

    /** "Show" tapped: the same notification with the answer under the question (nothing is read from files). */
    private static void showAnswer(Context c, Intent it) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        String question = it.getStringExtra(EXTRA_QUESTION), answer = it.getStringExtra(EXTRA_ANSWER);
        if (nm == null || question == null || answer == null) return;
        String title = it.getStringExtra(EXTRA_TITLE), rest = it.getStringExtra(EXTRA_TEXT);
        PendingIntent pi = learn(c);
        String text = question + "\n" + answer + (rest == null || rest.isEmpty() ? "" : "\n" + rest);
        try {
            nm.notify(ID, build(c, title == null ? c.getString(R.string.app_name) : title, text, pi, question, answer, rest, true));
        } catch (SecurityException e) {
            // notifications not allowed
        }
    }
}
