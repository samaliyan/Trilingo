package io.github.samaliyan.trilingo;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/**
 * Saved words that have no translation yet (saved from a text, offline, or a word the built-in dictionary
 * does not have) get one from the translation service, one by one in the background. Runs again at the
 * next start for words it could not finish (no internet).
 */
final class Backfill {
    private static boolean running, again;
    /** Words a run asks the service for at most (many saved at once: the rest at the next run). */
    static final int MAX_WORDS = 60;

    private Backfill() { }

    /** Call on the main thread (the notebook lives there). */
    static synchronized void start(Context context) {
        // words saved while a run is going are taken by another run right after it
        if (running) {
            again = true;
            return;
        }
        Context app = context.getApplicationContext();
        Notebook nb = Store.notebook(app);
        List<Notebook.Card> all = nb.withoutBack();
        List<Notebook.Card> todo = new ArrayList<>(all.subList(0, Math.min(MAX_WORDS, all.size())));
        if (todo.isEmpty()) return;
        running = true;
        again = false;
        int service = new Store(app).service();
        Handler main = new Handler(Looper.getMainLooper());
        // its own thread: the shared network threads stay free for what the user is looking at
        new Thread(() -> {
            Engine engine = new Engine(Engine.NET);
            boolean more = false;
            try {
                int failures = 0;
                for (Notebook.Card c : todo) {
                    Lookup l;
                    try {
                        l = engine.translate(c.word, c.lang, service, System.currentTimeMillis());
                        failures = 0;
                    } catch (Engine.Failure e) {
                        // no internet, or the services refuse (too many requests): the next start tries again
                        if (e.offline || ++failures >= 3) break;
                        continue;
                    }
                    if (MainActivity.echoes(l)) continue;
                    String back = Notebook.summary(l);
                    main.post(() -> nb.setBack(c.lang, c.word, back));
                    try {
                        Thread.sleep(400);                   // gentle on the free service
                    } catch (InterruptedException e) {
                        break;
                    }
                }
            } finally {
                engine.shutdown();
                synchronized (Backfill.class) {
                    running = false;
                    more = again;
                    again = false;
                }
            }
            if (more) main.post(() -> start(app));
        }, "backfill").start();
    }
}
