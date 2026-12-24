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
    /**
     * Words already asked for since the app started: a word the service cannot translate (a name, a typo)
     * is not asked for again in every run, and does not keep newer words waiting behind it.
     */
    private static final java.util.Set<String> tried = new java.util.HashSet<>();
    /** Words a run asks the service for at most (many saved at once: the rest at the next run). */
    static final int MAX_WORDS = 60;

    /** Meanings handed to the notebook together (one save for all of them). */
    static final int BATCH = 8;

    private Backfill() { }

    /** Gives the notebook these meanings on the main thread, saved once. */
    private static void post(Handler main, Notebook nb, List<String[]> found) {
        if (found.isEmpty()) return;
        main.post(() -> {
            if (apply(nb, found)) nb.save();
        });
    }

    /**
     * Sets the meanings of words that still have none (a meaning given meanwhile, the word saved again with
     * one, is not replaced); true when one was set. As {@link Notebook#setBack}, without its save per word.
     */
    static boolean apply(Notebook nb, List<String[]> found) {
        boolean changed = false;
        for (String[] f : found) {
            Lang l = Lang.of(f[0]);
            Notebook.Card now = l == null ? null : nb.get(l, f[1]);
            if (now == null || !now.back.isEmpty() || f[2] == null || f[2].isEmpty()) continue;
            now.back = f[2];
            now.paged = true;                       // (the meaning its page shows)
            changed = true;
        }
        return changed;
    }

    /**
     * The learner's own sentences saved before 2.02 have their lesson's title in place of a meaning: it is taken
     * away and the translation asked for. On the main thread, once the lessons are read.
     */
    static void ownSentences(Context context) {
        Grammar g = Lexicon.grammar();
        if (g == null) return;
        java.util.Set<String> titles = new java.util.HashSet<>();
        for (Grammar.Lesson l : g.all()) for (Lang t : Lang.values()) if (l.title(t) != null) titles.add(l.title(t));
        if (Store.notebook(context.getApplicationContext()).dropTitles(titles) > 0) start(context);
    }

    /**
     * Cards saved before 2.09 with the app's own German under an English sentence get its Persian, for who has English
     * translated into Persian ({@link FormerGerman}). On the main thread, at every start and after a restore; the
     * stories are read, away from it, only when there are texts it has not compared yet.
     */
    static void formerGerman(Context context) {
        Context app = context.getApplicationContext();
        Store store = new Store(app);
        if (Profile.translationLang(store, Lang.EN) != Lang.FA) return;     // German was chosen: it stays
        int open = FormerGerman.open(Store.notebook(app));
        if (open == 0 || open == store.germanSeen()) return;
        Content.load(app, () -> new Thread(() -> {
            FormerGerman lines = new FormerGerman(Content.stories(Lang.EN), Content.phrases());
            if (lines.isEmpty()) return;
            Net.MAIN.post(() -> {
                Notebook nb = Store.notebook(app);
                lines.apply(nb);
                store.setGermanSeen(FormerGerman.open(nb));
            });
        }, "former-german").start());
    }

    /**
     * Cards saved before 2.12 with a meaning chosen on the page lose the words of the other meanings
     * ({@link CardMeanings}): looked through once, and again after a restore ({@code again}). On the main thread, once the
     * lists are read; the looking is done away from it.
     */
    static void cardMeanings(Context context, boolean again) {
        Context app = context.getApplicationContext();
        Store store = new Store(app);
        if (!again && store.cardsMeant() || Notebook.meanings == null) return;
        Notebook nb = Store.notebook(app);
        List<CardMeanings.Said> cards = CardMeanings.of(nb);
        List<Lookup> recent = new ArrayList<>(Store.history(app).items());
        new Thread(() -> {
            List<CardMeanings.Said> found = CardMeanings.find(cards, recent, Notebook.meanings,
                    c -> Lexicon.dictionary(c.word, c.lang, true, 0));
            Net.MAIN.post(() -> {
                CardMeanings.apply(nb, found);
                store.setCardsMeant();
            });
        }, "card-meanings").start();
    }

    /** Call on the main thread (the notebook lives there). */
    static synchronized void start(Context context) {
        // words saved while a run is going are taken by another run right after it
        if (running) {
            again = true;
            return;
        }
        Context app = context.getApplicationContext();
        Notebook nb = Store.notebook(app);
        List<Notebook.Card> todo = new ArrayList<>();
        for (Notebook.Card c : nb.withoutBack()) {
            if (todo.size() >= MAX_WORDS) break;
            if (tried.add(c.key())) todo.add(c);
        }
        if (todo.isEmpty()) return;
        running = true;
        again = false;
        int service = new Store(app).service();
        Handler main = new Handler(Looper.getMainLooper());
        // its own thread: the shared network threads stay free for what the user is looking at
        new Thread(() -> {
            Engine engine = new Engine(Engine.NET);
            boolean more = false;
            int i = 0;
            // words that failed for now (too many requests, no answer in time): asked for again in a later run
            List<String> retry = new ArrayList<>();
            // answers not yet handed to the notebook: language code, word, meaning
            List<String[]> found = new ArrayList<>();
            try {
                int failures = 0;
                for (; i < todo.size(); i++) {
                    Notebook.Card c = todo.get(i);
                    Lookup l;
                    Engine.How how = new Engine.How();
                    how.patient = true;
                    try {
                        l = engine.translate(c.word, c.lang, service, System.currentTimeMillis(), how);
                        failures = 0;
                    } catch (Engine.Failure e) {
                        if (e.stays) continue;          // a sentence translated on the phone: not sent by itself
                        // no internet, or the services refuse (too many requests): the next start tries again
                        if (e.offline || ++failures >= 3) break;
                        // a word the services have nothing for stays tried; one that failed for now does not
                        if (!e.emptyAnswer()) retry.add(c.key());
                        continue;
                    } catch (RuntimeException e) {
                        continue;       // an answer that could not be handled: this word stays as it is
                    }
                    if (how.open) retry.add(c.key());     // it may be a wrong meaning still, and would stay on the card
                    else if (!LookupFlow.noMeaning(l)) found.add(new String[]{c.lang.code, c.word, Notebook.summary(l)});
                    // a few at a time: each save writes out the whole notebook on the main thread
                    if (found.size() >= BATCH) {
                        post(main, nb, found);
                        found = new ArrayList<>();
                    }
                    try {
                        Thread.sleep(400);                   // gentle on the free service
                    } catch (InterruptedException e) {
                        break;
                    }
                }
            } finally {
                post(main, nb, found);
                engine.shutdown();
                synchronized (Backfill.class) {
                    // stopped early (no internet, refused): the words not answered are asked for again later
                    for (int k = i; k < todo.size(); k++) tried.remove(todo.get(k).key());
                    tried.removeAll(retry);
                    running = false;
                    more = again;
                    again = false;
                }
            }
            if (more) main.post(() -> start(app));
        }, "backfill").start();
    }
}
