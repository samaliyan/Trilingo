package io.github.samaliyan.trilingo;

import android.content.Context;
import android.content.res.AssetManager;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The reading material: the graded stories (German, English), the situation phrases, the conversations and
 * the official-letter word lists. Read from the app's files once per process, in the background; {@link #load} runs its callback
 * on the main thread once they are there (soon when they already are); null just starts the reading.
 */
final class Content {
    private static List<Stories.Story> storiesDe = Collections.emptyList(), storiesEn = Collections.emptyList();
    private static List<Phrases.Situation> phrases = Collections.emptyList();
    private static List<Dialogues.Dialogue> dialogues = Collections.emptyList();
    private static Letters letters = new Letters();
    private static boolean loaded, loading;
    private static final List<Runnable> waiting = new ArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Content() {
    }

    static void load(Context c, Runnable done) {
        synchronized (Content.class) {
            if (!loaded) {
                if (done != null) waiting.add(done);
                if (loading) return;
                loading = true;
                AssetManager am = c.getApplicationContext().getAssets();
                new Thread(() -> read(am), "content").start();
                return;
            }
        }
        if (done != null) MAIN.post(done);
    }

    private static void read(AssetManager am) {
        List<Stories.Story> de = Collections.emptyList(), en = Collections.emptyList();
        List<Phrases.Situation> ph = Collections.emptyList();
        List<Dialogues.Dialogue> di = Collections.emptyList();
        Letters le = new Letters();
        try {
            try (InputStream in = am.open("stories_de.txt")) {
                de = Stories.read(in);
            } catch (IOException | RuntimeException ignored) {
                // none: the screen says there are no stories
            }
            try (InputStream in = am.open("stories_en.txt")) {
                en = Stories.read(in);
            } catch (IOException | RuntimeException ignored) {
                // none
            }
            try (InputStream in = am.open("phrases.txt")) {
                ph = Phrases.read(in);
            } catch (IOException | RuntimeException ignored) {
                // none
            }
            try (InputStream in = am.open("dialogues.txt")) {
                di = Dialogues.read(in).dialogues;
            } catch (IOException | RuntimeException ignored) {
                // none: the word of the day has fewer example sentences
            }
            try (InputStream in = am.open("letters.txt")) {
                le = Letters.read(in);
            } catch (IOException | RuntimeException ignored) {
                // none: a letter is explained without office words
            }
        } finally {
            // whatever happened (even running out of memory), the screens stop waiting
            publish(de, en, ph, di, le);
        }
    }

    private static void publish(List<Stories.Story> de, List<Stories.Story> en, List<Phrases.Situation> ph,
                                List<Dialogues.Dialogue> di, Letters le) {
        List<Runnable> run;
        synchronized (Content.class) {
            storiesDe = de;
            storiesEn = en;
            phrases = ph;
            dialogues = di;
            letters = le;
            loaded = true;
            loading = false;
            run = new ArrayList<>(waiting);
            waiting.clear();
        }
        for (Runnable r : run) MAIN.post(r);
    }

    static synchronized boolean loaded() {
        return loaded;
    }

    static synchronized List<Stories.Story> stories(Lang l) {
        return l == Lang.EN ? storiesEn : storiesDe;
    }

    static synchronized List<Phrases.Situation> phrases() {
        return phrases;
    }

    /** The conversations (the conversations screen reads its own copy). */
    static synchronized List<Dialogues.Dialogue> dialogues() {
        return dialogues;
    }

    static synchronized Letters letters() {
        return letters;
    }
}
