package io.github.samaliyan.trilingo;

import android.app.Application;
import android.content.Context;

/**
 * Starts reading the app's data files (recent words, saved words, the course, grammar progress) on a background
 * thread as soon as the process starts, before any screen, widget or reminder needs them: the main thread then
 * finds them in memory instead of reading and parsing a file (which on a slow phone can stall it). Also checks
 * whether an automatic backup is due ({@link AutoBackupWriter}).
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
        Store.preload(this);
        AutoBackupWriter.checkSoon(this);                // in the background, a little after the start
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
