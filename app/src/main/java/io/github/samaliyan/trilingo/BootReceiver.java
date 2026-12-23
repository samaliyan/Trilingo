package io.github.samaliyan.trilingo;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Brings the quick-translate bubble back after the phone restarts or the app is updated (when it was on). */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        // the clock or the time zone changed: the daily reminder is set for the new local time, nothing else
        if (Intent.ACTION_TIMEZONE_CHANGED.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a)) {
            final PendingResult done = goAsync();
            final Context app = c.getApplicationContext();
            new Thread(() -> {
                try {
                    Reminder.schedule(app);
                } finally {
                    done.finish();
                }
            }, "reminder-set").start();
            return;
        }
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (new Store(c).bubble()) BubbleService.start(c);
        // After an update the home screen still shows the widgets as the old version drew them, with the old
        // version's taps (the whole widget opening the app): draw them anew. The history and the saved words
        // they show are read in the background first (not on the main thread, at boot of all times).
        final PendingResult done = goAsync();
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Reminder.schedule(app);
            } finally {
                WidgetUpdate.run(done, app, () -> WidgetProvider.updateAll(app));
            }
        }, "reminder-set").start();
    }
}
