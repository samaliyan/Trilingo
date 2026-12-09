package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;

import java.util.ArrayList;

/**
 * The learning profile and its choices, shared by Me, Learn and the introduction: the language being learned,
 * the language of the explanations, the level, the new words a day and the daily reminder.
 */
final class Profile {
    private Profile() { }

    static final String[] LEVELS = {"A1", "A2", "B1", "B2", "C1"};
    /** The languages that can be learned, in the order they are offered. */
    static final Lang[] LEARNABLE = {Lang.DE, Lang.EN};
    /** Request code of the notification permission asked for by the reminder (the screen says when it is refused). */
    static final int NOTIFICATIONS = 7;

    /** The level of the plan in {@code l}: until the plan has started, the level chosen elsewhere ("My level"). */
    static String level(Context c, Lang l) {
        Course course = Store.course(c);
        Course.Track t = course.track(l);
        if (t.day < 0 && course.introduced(l, new ArrayList<>()) == 0) t.level = new Store(c).myLevel(l);
        return t.level;
    }

    /** "German" / "English" chooser for the language being learned. */
    static void chooseLearning(Activity a, Ui ui, Runnable done) {
        Store store = new Store(a);
        String[] names = new String[LEARNABLE.length];
        int cur = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = LEARNABLE[i].label;
            if (LEARNABLE[i] == store.learning()) cur = i;
        }
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.profile_learning)
                .setSingleChoiceItems(names, cur, (d, i) -> {
                    d.dismiss();
                    store.setLearning(LEARNABLE[i]);
                    done.run();
                }).show();
    }

    /** Persian / English / German chooser for the explanations (grammar lessons, notes). */
    static void chooseExplain(Activity a, Ui ui, Runnable done) {
        Store store = new Store(a);
        Lang now = store.explainLang();
        int cur = now == Lang.FA ? 0 : now == Lang.EN ? 1 : 2;
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.profile_explain)
                .setSingleChoiceItems(GrammarViews.EXPLAIN_NAMES, cur, (d, i) -> {
                    d.dismiss();
                    store.setExplainLang(Grammar.EXPLAIN[i]);
                    done.run();
                }).show();
    }

    /** The level of the plan for the language being learned (as Learn's "Change level"). */
    static void chooseLevel(Activity a, Ui ui, Runnable done) {
        Store store = new Store(a);
        Course course = Store.course(a);
        Lang l = store.learning();
        String[] names = new String[LEVELS.length];
        for (int i = 0; i < LEVELS.length; i++) names[i] = LEVELS[i] + " · " + Levels.name(LEVELS[i]);
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.learn_change_level)
                .setItems(names, (d, w) -> {
                    course.track(l).level = LEVELS[w];
                    store.setMyLevel(l, LEVELS[w]);
                    course.save();
                    done.run();
                }).show();
    }

    /** New words a day in the plan (Learn also adjusts it a little to how the lessons go). */
    static void chooseDailyNew(Activity a, Ui ui, Runnable done) {
        Course course = Store.course(a);
        Course.Track t = course.track(new Store(a).learning());
        int[] counts = {3, 5, 7, 10};
        String[] names = new String[counts.length];
        int cur = -1;
        for (int i = 0; i < counts.length; i++) {
            names[i] = a.getString(R.string.learn_new_per_day, counts[i]);
            if (counts[i] == t.dailyNew) cur = i;
        }
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.profile_daily)
                .setSingleChoiceItems(names, cur, (d, i) -> {
                    d.dismiss();
                    t.dailyNew = counts[i];
                    course.save();
                    done.run();
                }).show();
    }

    /** "Off. Tap to choose a time." / "Every day at 20:00 …" */
    static String reminderText(Context c) {
        int rem = new Store(c).reminder();
        return rem < 0 ? c.getString(R.string.learn_reminder_off) : c.getString(R.string.learn_reminder_at, rem / 60, rem % 60);
    }

    /**
     * The daily reminder: choose a time, or turn it off. Android 13+ asks for notifications
     * ({@link #NOTIFICATIONS}: the screen's onRequestPermissionsResult says when they were refused).
     */
    static void reminder(Activity a, Ui ui, Runnable done) {
        Store store = new Store(a);
        int rem = store.reminder();
        String[] items = {a.getString(R.string.learn_reminder_pick), a.getString(R.string.learn_reminder_turn_off)};
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.learn_reminder).setItems(rem < 0 ? new String[]{items[0]} : items, (d, w) -> {
            if (w == 1) {
                store.setReminder(-1);
                Reminder.schedule(a);
                done.run();
                return;
            }
            int start = rem < 0 ? 20 * 60 : rem;
            new TimePickerDialog(a, (tp, h, m) -> {
                store.setReminder(h * 60 + m);
                Reminder.schedule(a);
                if (android.os.Build.VERSION.SDK_INT >= 33
                        && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS);
                done.run();
            }, start / 60, start % 60, android.text.format.DateFormat.is24HourFormat(a)).show();
        }).show();
    }
}
