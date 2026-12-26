package io.github.samaliyan.trilingo;

import android.app.Application;
import android.content.Context;

/**
 * Starts reading the app's data files (recent words, saved words, the course, grammar progress) on a background
 * thread as soon as the process starts, before any screen, widget or reminder needs them: the main thread then
 * finds them in memory instead of reading and parsing a file (which on a slow phone can stall it). Also checks
 * whether an automatic backup is due ({@link AutoBackupWriter}), and closes the bottom sheets of a screen that
 * closes ({@link Sheet#closeAll}).
 */
public final class TrilingoApp extends Application {
    private static volatile Context app;

    /** The application's context (set before any screen, service or receiver starts). */
    static Context context() {
        return app;
    }

    @Override public void onCreate() {
        super.onCreate();
        app = this;
        // a data file found damaged while reading is told on the next screen, even after a restart (DataNotice)
        FileStore.noticeIn(new java.io.File(getFilesDir(), FileStore.DAMAGED_DIR));
        // the last automatic backup from before the damage stays in the folder (the next ones hold emptied data)
        FileStore.onDamaged = name -> new Store(this).keepAutoBackupBeforeDamage();
        // (before the history is read: its texts translated on the phone are marked too)
        OnPhone.keptBy(() -> new Store(this).onPhone(), marks -> new Store(this).setOnPhone(marks));
        Store.preload(this);
        AnswerDisk.start(this);
        Store.whenNotebookLoaded(this, () -> Net.MAIN.post(() -> Backfill.formerGerman(this)));
        // a sheet still open when its screen closes or is turned (made anew) is closed with it, not leaked
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityDestroyed(android.app.Activity a) {
                Sheet.closeAll(a);
                Pages.destroyed(a);
            }

            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle saved) {
                Pages.created(a);
            }

            /** Screens of the app in view: at 0 the app went to the background. */
            private int started;
            private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());

            @Override public void onActivityStarted(android.app.Activity a) {
                started++;
                Pages.started(a);
            }

            @Override public void onActivityResumed(android.app.Activity a) {
                Pages.resumed(a);
            }

            @Override public void onActivityPaused(android.app.Activity a) { }

            @Override public void onActivityStopped(android.app.Activity a) {
                started = Math.max(0, started - 1);
                Pages.stopped(a);
                if (started == 0) Pages.remember(TrilingoApp.this);     // at once: the app may be ended any time from now
                // the app left: the widgets show what changed in it (a review, a lesson's words, a story's
                // saved words …), whichever screen changed it; a moment later, so a screen opened meanwhile
                // (a turn of the phone, the next screen) does not count as leaving
                if (started == 0) {
                    main.removeCallbacks(widgets);
                    main.postDelayed(widgets, 1500);
                }
            }

            private final Runnable widgets = () -> {
                if (started != 0) return;
                WidgetProvider.updateAll(TrilingoApp.this);
                AutoBackupWriter.checkLeaving(TrilingoApp.this);     // what was just learned, in the background
            };

            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle out) { }
        });
        AutoBackupWriter.checkSoon(this);                // in the background, a little after the start
        PhotoProvider.tidy(this);                        // the same: a photo the scan screen could not delete
        // the daily reminder is set at every start: after data was restored from another phone or the app was
        // stopped by hand there is no alarm, and a changed clock moves it
        new Thread(() -> {
            try {
                // only when there is none: an alarm still waiting (they are not exact) is not put off to tomorrow
                if (!Reminder.isSet(this)) Reminder.schedule(this);
            } catch (RuntimeException ignored) {
                // set at the next start
            }
        }, "reminder-set").start();
    }
}
