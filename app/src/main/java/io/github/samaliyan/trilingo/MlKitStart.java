package io.github.samaliyan.trilingo;

import android.content.Context;

/**
 * Starts ML Kit once per process, the first time any part of the app needs it (offline translation, Scan text,
 * PDF pages). The app does not let ML Kit start itself when the process starts (the manifest removes its
 * provider, so the app opens faster); every ML Kit call must therefore come after {@link #ensure}.
 */
final class MlKitStart {
    private static boolean started;

    private MlKitStart() {}

    static synchronized void ensure(Context c) {
        if (started) return;
        try {
            com.google.mlkit.common.MlKit.initialize(c.getApplicationContext());
        } catch (IllegalStateException alreadyStarted) {
            // started before in this process
        }
        started = true;
    }
}
