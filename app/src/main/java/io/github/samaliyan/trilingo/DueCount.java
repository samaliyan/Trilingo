package io.github.samaliyan.trilingo;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * What is due for review now, counted as the Review screen opened from Practice counts it: the saved words of
 * the chosen scope (with the recent lookups when Review takes them), and today's grammar questions. Shown on
 * the Practice tab's Today card and as the number on the tab bar's Practice tab. Counted in the background
 * (telling recent words from typos needs the word lists); the numbers themselves on the main thread, where
 * the notebook is changed.
 */
final class DueCount {
    private DueCount() { }

    /** Told when a count has come in (on the main thread). */
    interface Listener {
        void dueCounted();
    }

    /**
     * The last count; -1 while nothing has been counted yet in this process. {@code wordsAll}: the words due in
     * all of the saved words (the scope "All"), for when the chosen scope has none left.
     */
    private static int words = -1, grammar = -1, wordsAll = -1;
    /** The recent lookups Review takes (already {@link Notebook#reviewable}) as last counted; null: none. */
    private static List<Lookup> recent;
    private static boolean running, again, waitingForLists;
    private static final Set<Listener> LISTENERS = Collections.newSetFromMap(new WeakHashMap<>());

    static int words() {
        return words;
    }

    static int grammar() {
        return grammar;
    }

    static int wordsAll() {
        return wordsAll;
    }

    /** The recent lookups that Review takes, as last counted (null: none, or Review does not take them). */
    static List<Lookup> recent() {
        return recent;
    }

    private static final String PREFS = "due_count", K_RECENT = "recent";

    /** A recent lookup as it is kept: its language and its text. */
    static String recentKey(Lookup l) {
        return (l.source == null ? "" : l.source.code) + "\t" + Text.clean(l.query);
    }

    /**
     * The recent lookups Review takes, for the Word card: as last counted in this process, or (counted in an
     * earlier one, which Android may have closed since) as kept on the phone; only those still in Recent (a
     * history cleared in Settings takes them away at once). Null before any count. On the main thread.
     */
    static List<Lookup> recent(Context c) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        if (words >= 0) {
            if (recent == null) return null;
            for (Lookup l : recent) keys.add(recentKey(l));
        } else {
            String kept = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_RECENT, null);
            if (kept == null) return null;
            for (String k : kept.split("\n")) if (!k.isEmpty()) keys.add(k);
        }
        List<Lookup> out = new ArrayList<>();
        if (keys.isEmpty()) return out;
        for (Lookup l : Store.history(c).items()) if (keys.remove(recentKey(l))) out.add(l);
        return out;
    }

    /** Keeps the recent words counted, for {@link #recent(Context)} in a later process (written when they change). */
    private static void keepRecent(Context c, List<Lookup> r) {
        StringBuilder b = new StringBuilder();
        if (r != null) for (Lookup l : r) b.append(recentKey(l)).append('\n');
        android.content.SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!b.toString().equals(p.getString(K_RECENT, null))) p.edit().putString(K_RECENT, b.toString()).apply();
    }

    /**
     * The tab's number, what the Practice tab offers to start: the words due in the chosen scope (in all words
     * when that scope has none left), and the grammar questions; -1 while not counted.
     */
    static int total() {
        return words < 0 ? -1 : (words > 0 ? words : Math.max(0, wordsAll)) + Math.max(0, grammar);
    }

    /**
     * The saved words changed somewhere (a word saved or removed, a review or a lesson answered: the places that
     * also update the widgets): counted again when a screen shows the numbers. From any thread.
     */
    static void changed(Context context) {
        Context app = context.getApplicationContext();
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        main.post(() -> {
            // only for a screen in view: one behind comes back through TabBar's window shown again; several
            // changes close together (a word saved, the screen left) give one count
            if (pending || !inView()) return;
            pending = true;
            main.postDelayed(() -> {
                pending = false;
                if (inView()) refresh(app);
            }, 400);
        });
    }

    private static boolean pending;

    /** True when a screen showing the numbers is in view (its tab bar's window is shown). */
    private static boolean inView() {
        for (Listener l : LISTENERS) {
            if (l instanceof android.view.View) {
                android.view.View v = (android.view.View) l;
                if (v.isAttachedToWindow() && v.getWindowVisibility() == android.view.View.VISIBLE) return true;
            }
        }
        return false;
    }

    /** {@code l} is told of each new count while it is alive (kept weakly: a closed screen is let go). */
    static void listen(Listener l) {
        LISTENERS.add(l);
    }

    /**
     * Counts again (a review answered, a word saved, the scope changed). One count at a time: asked again while
     * one runs, one more follows it. Call on the main thread.
     */
    static void refresh(Context context) {
        Context app = context.getApplicationContext();
        if (!Lexicon.loaded()) {
            // the word lists first (the recent words, the grammar questions): counted once they are there
            if (!waitingForLists) {
                waitingForLists = true;
                Lexicon.load(app, () -> new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    waitingForLists = false;
                    refresh(app);
                }));
            }
            return;
        }
        if (running) {
            again = true;
            return;
        }
        running = true;
        again = false;
        Store store = new Store(app);
        boolean withRecent = store.recentInReview() && Lexicon.dict(Lang.DE) != null;
        List<Lookup> history = withRecent ? new ArrayList<>(Store.history(app).items()) : null;
        Net.run(() -> {
            try {
                return history == null ? null : Notebook.reviewable(history, Lexicon.resolver()::isWord);
            } catch (Throwable t) {           // (an Error too) the count goes on without the recent words
                return null;
            }
        }, (found, err) -> {
            running = false;
            long now = System.currentTimeMillis();
            List<Lookup> before = recent;
            boolean first = words < 0;
            recent = err != null ? null : found;
            keepRecent(app, recent);
            Notebook nb = Store.notebook(app);
            words = ReviewActivity.dueFromHome(store, nb, recent, now);
            wordsAll = ReviewActivity.savedScope(store, nb).isEmpty() ? words
                    : nb.due(null, null, recent, now, Integer.MAX_VALUE).size();
            grammar = GrammarReviewActivity.plan(app).size();
            // the Word card takes the same recent words: drawn again when they changed (or were kept from before)
            if (first || !sameWords(before, recent)) WordWidget.updateAll(app);
            for (Listener l : new ArrayList<>(LISTENERS)) l.dueCounted();
            if (again) refresh(app);
        });
    }

    /** The same recent words (by language and word) in both lists; null is no words. */
    static boolean sameWords(List<Lookup> a, List<Lookup> b) {
        int na = a == null ? 0 : a.size(), nb = b == null ? 0 : b.size();
        if (na != nb) return false;
        for (int i = 0; i < na; i++) {
            Lookup x = a.get(i), y = b.get(i);
            if (x.source != y.source || !Text.clean(x.query).equals(Text.clean(y.query))) return false;
        }
        return true;
    }
}
