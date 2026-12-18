package io.github.samaliyan.trilingo;

import android.app.Application;
import android.content.Context;

/**
 * Starts reading the app's data files (recent words, saved words, the course, grammar progress) on a background
 * thread as soon as the process starts, before any screen, widget or reminder needs them: the main thread then
 * finds them in memory instead of reading and parsing a file (which on a slow phone can stall it).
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
        Store.preload(this);
    }
}
