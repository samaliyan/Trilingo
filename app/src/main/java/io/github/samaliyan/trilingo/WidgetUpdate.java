package io.github.samaliyan.trilingo;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/**
 * The widgets' own updates (Android wakes the app for them, often in a new process with nothing in memory): drawn at
 * once from the data files; when something on them needs the word lists (today's word, a noun's article), the lists are
 * read in the background and the widgets drawn once more. Nothing is read on the main thread, and the update tells
 * Android it is done within the time Android gives a receiver.
 */
final class WidgetUpdate {
    private WidgetUpdate() {
    }

    /** The longest wait for the word lists: a receiver has ten seconds in all. */
    private static final long WAIT = 4_000;
    /** The widgets are being drawn, or the word lists read for them (main thread). */
    private static boolean busy;

    /** For a receiver: {@code draw} on the main thread once the data files are read, then what needs the word lists. */
    static void run(BroadcastReceiver.PendingResult done, Context c, Runnable draw) {
        final Context app = c.getApplicationContext();
        Store.afterLoad(null, app, () -> {
            boolean more = false;
            busy = true;                    // (updateAll in draw: what is missing is seen to here, not in later())
            try {
                draw.run();
                more = wanted(app);
            } finally {
                busy = false;
                // (afterLoad again: it waits until what was drawn and worked out is on the disk, then ends the update)
                if (more) lists(app, () -> Store.afterLoad(done, app, () -> late(app)));
                else Store.afterLoad(done, app, () -> { });
            }
        });
    }

    /** After the widgets were drawn from a screen of the app: the same, if something is missing on them. */
    static void later(Context c) {
        final Context app = c.getApplicationContext();
        if (busy || !wanted(app)) return;
        busy = true;
        lists(app, () -> new Handler(Looper.getMainLooper()).post(() -> {
            busy = false;
            late(app);
        }));
    }

    private static boolean wanted(Context app) {
        return WidgetProvider.dayWanted(app) || WordWidget.articleWanted();
    }

    /** Reads the word lists and makes the list the word of the day is taken from, then runs {@code then} (not on the main thread). */
    private static void lists(Context app, Runnable then) {
        new Thread(() -> {
            boolean there = false;
            try {
                there = warm(app);
            } catch (RuntimeException ignored) {
                // drawn without them
            }
            then.run();
            // a slow phone: drawn once more when they are there, if the app is still in memory then
            if (!there) Lexicon.load(app, () -> new Handler(Looper.getMainLooper()).post(() -> late(app)));
        }, "widget-lists").start();
    }

    /** The word lists in memory (waited for: not on the main thread), with the list the word of the day is taken from; false: not yet. */
    static boolean warm(Context app) {
        Lexicon.load(app, null);
        Lexicon.await(WAIT);
        if (!Lexicon.loaded()) return false;
        Store store = new Store(app);
        Lang learning = store.learning();
        Levels levels = Lexicon.levels(learning);
        if (levels != null) WordOfDay.words(levels, Lexicon.dict(learning), store.myLevel(learning));
        return true;
    }

    private static void late(Context app) {
        if (!Lexicon.loaded()) return;
        WidgetProvider.dayWord(app);
        WordWidget.updateAll(app);
    }
}
