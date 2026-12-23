package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;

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

    /**
     * The language stories, phrases, conversations, examples and tasks in {@code l} are translated into for this learner
     * ({@link Lang#translation}): the one rule every screen asks.
     */
    static Lang translationLang(Store store, Lang l) {
        return Lang.translation(store.explainLang(), l);
    }

    /**
     * The learner's level in {@code l}: one level for Learn's path (its words and its grammar), Find my level and
     * Words from a text ({@link Store#myLevel}). Learn's track follows it. The first time (after the update that
     * joined the two), a plan already started keeps the level it shows, and that becomes the learner's level.
     */
    static String level(Context c, Lang l) {
        Store store = new Store(c);
        Course course = Store.course(c);
        Course.Track t = course.track(l);
        boolean joined = store.levelJoined(l);
        String level = LearnPath.oneLevel(t.level, t.day >= 0, store.myLevel(l), joined);
        if (!joined) {
            if (!level.equals(store.myLevel(l))) store.setMyLevel(l, level);
            store.setLevelJoined(l);
        }
        if (!level.equals(t.level)) {
            course.setLevel(l, level);
            course.save();
        }
        return level;
    }

    /** Sets the learner's level in {@code l} (Me, Learn, Find my level, Words from a text): Learn's path follows. */
    static void setLevel(Context c, Lang l, String level) {
        Store store = new Store(c);
        Course course = Store.course(c);
        boolean other = !level.equals(store.myLevel(l));
        course.setLevel(l, level);
        store.setMyLevel(l, level);
        store.setLevelJoined(l);
        course.save();
        if (other) WidgetProvider.profileChanged(c);
    }

    /** Sets the language being learned (Me, the introduction): what Learn teaches, and the word of the day on the widget. */
    static void setLearning(Context c, Lang l) {
        Store store = new Store(c);
        boolean other = l != store.learning();
        store.setLearning(l);
        if (other) WidgetProvider.profileChanged(c);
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
                    setLearning(a, LEARNABLE[i]);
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
        Lang l = new Store(a).learning();
        String[] names = new String[LEVELS.length];
        for (int i = 0; i < LEVELS.length; i++) names[i] = LEVELS[i] + " · " + Levels.name(LEVELS[i]);
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.learn_change_level)
                .setItems(names, (d, w) -> {
                    setLevel(a, l, LEVELS[w]);
                    done.run();
                })
                // not sure: a short test sets it (and can mark the grammar lessons below it as known)
                .setNeutralButton(R.string.gx_find_level, (d, w) -> findLevel(a))
                .show();
    }

    /** Opens "Find my level" for the language being learned. */
    static void findLevel(Activity a) {
        a.startActivity(new android.content.Intent(a, PlacementActivity.class)
                .putExtra(PlacementActivity.EXTRA_LANG, new Store(a).learning().code));
    }

    /** New words a day in the plan: the most a day (after hard lessons, or with many reviews, Learn brings fewer). */
    static void chooseDailyNew(Activity a, Ui ui, Runnable done) {
        Course course = Store.course(a);
        Lang l = new Store(a).learning();
        Course.Track t = course.track(l);
        // (a number set by itself before 2.04, such as 6, is in the list too)
        java.util.TreeSet<Integer> all = new java.util.TreeSet<>(java.util.Arrays.asList(3, 5, 7, 10, t.most));
        List<Integer> counts = new ArrayList<>(all);
        String[] names = new String[counts.size()];
        for (int i = 0; i < names.length; i++) names[i] = a.getString(R.string.learn_new_per_day, counts.get(i));
        int cur = counts.indexOf(t.most);
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.profile_daily)
                .setSingleChoiceItems(names, cur, (d, i) -> {
                    d.dismiss();
                    course.chooseDaily(l, counts.get(i));
                    course.save();
                    done.run();
                }).show();
    }

    /** "Off. Tap to choose a time." / "Every day at 20:00 …" / that it cannot appear, as notifications are off */
    static String reminderText(Context c) {
        int rem = new Store(c).reminder();
        return rem < 0 ? c.getString(R.string.learn_reminder_off)
                : c.getString(Reminder.canShow(c) ? R.string.learn_reminder_at : R.string.learn_reminder_blocked, rem / 60, rem % 60);
    }

    /**
     * The daily reminder: choose a time, or turn it off. Android 13+ asks for notifications
     * ({@link #NOTIFICATIONS}: the screen's onRequestPermissionsResult says when they were refused).
     */
    static void reminder(Activity a, Ui ui, Runnable done) {
        Store store = new Store(a);
        int rem = store.reminder();
        final boolean blocked = rem >= 0 && !Reminder.canShow(a);
        java.util.List<String> items = new java.util.ArrayList<>();
        if (blocked) items.add(a.getString(R.string.learn_reminder_allow));
        items.add(a.getString(R.string.learn_reminder_pick));
        if (rem >= 0) items.add(a.getString(R.string.learn_reminder_turn_off));
        new AlertDialog.Builder(a, ui.dialogTheme()).setTitle(R.string.learn_reminder).setItems(items.toArray(new String[0]), (d, at) -> {
            int w = blocked ? at - 1 : at;
            if (w < 0) {
                Reminder.openSettings(a);           // back from there the row is drawn anew
                return;
            }
            if (w == 1) {
                store.setReminder(-1);
                Reminder.schedule(a);
                done.run();
                return;
            }
            int start = rem < 0 ? 20 * 60 : rem;
            new TimePickerDialog(a, ui.dialogTheme(), (tp, h, m) -> {
                store.setReminder(h * 60 + m);
                Reminder.chosen(a);
                if (android.os.Build.VERSION.SDK_INT >= 33
                        && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS);
                done.run();
            }, start / 60, start % 60, android.text.format.DateFormat.is24HourFormat(a)).show();
        }).show();
    }
}
