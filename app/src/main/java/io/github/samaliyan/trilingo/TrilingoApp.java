package io.github.samaliyan.trilingo;

import android.app.Application;

/**
 * Starts reading the app's data files (recent words, saved words, the course, grammar progress) on a background
 * thread as soon as the process starts, before any screen, widget or reminder needs them: the main thread then
 * finds them in memory instead of reading and parsing a file (which on a slow phone can stall it).
 */
public final class TrilingoApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Store.preload(this);
    }
}
