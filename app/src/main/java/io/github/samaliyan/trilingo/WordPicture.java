package io.github.samaliyan.trilingo;

import android.graphics.Bitmap;

import java.io.IOException;

/**
 * The picture of a word as the word of the day's card gets it (the meaning page's picture: its own page's
 * picture, a drawing for an adverb, a verb or a quality, a photo tagged with exactly that word), for that card
 * and for the back of a review card. The searches run off the main thread (in {@link Net#run}); what was found
 * for a word is kept on the main thread and in a small file between app runs ({@link PictureMemory}, {@link #FILE}),
 * so a word seen before needs no new searches, only its picture file. What the meaning page found is kept there too
 * ({@link #page}, {@link #rememberPage}).
 */
final class WordPicture {
    private WordPicture() {
    }

    /**
     * The picture for {@code l}: {bitmap or null, address or {@link WordOfDay#NONE} or null, source}, and when
     * the picture's address was found but its download failed, a fourth item ({@link #brief}). A null address: a
     * source did not answer (asked again later); NONE: every source answered and none had one, or the address
     * does not give a picture. Off the main thread. Throws when there is no internet.
     */
    static Object[] find(Lookup l) throws IOException {
        Meaning text = MeaningSource.loadText(l, Net::get, Lexicon.resolver());
        Meaning p = text == null ? null : MeaningSource.loadPicture(text, l, Net::get, Lexicon.resolver(), MeaningSource.PICTURE_TIME);
        if (p == null || p.image.isEmpty()) {
            // every source answered and none had a picture: not asked again; else (a source did not answer)
            // asked again later
            boolean sure = text != null && !text.incomplete && p != null && !p.incomplete;
            return new Object[]{null, sure ? WordOfDay.NONE : null, "partial"};
        }
        String url = Meaning.fileUrl(p.image, 400);
        if (url.startsWith("http://")) url = "https://" + url.substring(7);
        return download(url, p.imageSource);
    }

    /**
     * The picture at {@code url} (by {@code source}), as {@link #find} gives it: when the address answers but not
     * with a picture, {null, NONE, "", true} ({@link #brief}). Off the main thread.
     */
    static Object[] download(String url, String source) throws IOException {
        try {
            return new Object[]{Net.bitmap(url, 700), url, source};
        } catch (IOException e) {
            // the address answers, but not with a picture: none (for this app run); no internet: tried again later
            if (PictureMemory.noPictureThere(e.getMessage())) return new Object[]{null, WordOfDay.NONE, "", Boolean.TRUE};
            throw e;
        }
    }

    /**
     * Whether {@code r} ({@link #find}, {@link #download}) is a "none" from a failed download, not from a search
     * that found nothing: believed in this app run only ({@link PictureMemory#noPictureThere}).
     */
    static boolean brief(Object[] r) {
        return r != null && r.length > 3 && Boolean.TRUE.equals(r[3]);
    }

    // ------------------------------------------------------------------ remembered across app runs

    /**
     * The file that keeps {@link #KEPT} between app runs. In the cache folder, not the files folder: it only
     * saves searches (all of it can be found again), so Android may delete it when space runs low, it is not part
     * of a backup, and Clear history deletes it ({@link #forget}).
     */
    static final String FILE = "word_pictures.txt";
    /** Unsaved words are written this long after the last one found: many words, one write. */
    private static final long SAVE_DELAY = 4_000;
    /** Only the order of use changed (a kept word was shown): written this long after, many cards, one write. */
    private static final long ORDER_DELAY = 60_000;

    /** The picture per "lang|word" ({@link PictureMemory}): this run's finds and the file's. Main thread only. */
    private static final PictureMemory KEPT = new PictureMemory();
    /**
     * The words whose picture address did not give a picture in this app run ({@link #brief}): not asked again
     * until the app runs again, and not written into the file. Main thread only.
     */
    private static final java.util.Set<String> NONE_THIS_RUN = new java.util.HashSet<>();
    /**
     * Kept addresses that gave no picture in this app run (a refusal, not a picture): not downloaded again each
     * time the card is shown, the word is looked for instead. Main thread only.
     */
    private static final java.util.Set<String> DEAD_THIS_RUN = new java.util.HashSet<>();
    /** Whether the file was read into {@link #KEPT} (or could not be); what waits for that. Main thread only. */
    private static boolean loaded;
    private static final java.util.List<Runnable> WAITING = new java.util.ArrayList<>();
    /** Whether {@link #KEPT} differs from the file; whether a write is planned, and when. Main thread only. */
    private static boolean dirty, savePending;
    private static long saveAt;
    private static final java.util.concurrent.atomic.AtomicBoolean LOAD_STARTED = new java.util.concurrent.atomic.AtomicBoolean();
    /**
     * Raised by {@link #forget}: a read or write started before it is dropped, so a write that comes after
     * Clear history never brings the forgotten words back. Read on any thread.
     */
    private static final java.util.concurrent.atomic.AtomicInteger GEN = new java.util.concurrent.atomic.AtomicInteger();
    /**
     * The one thread that reads, writes and deletes the file, in the order asked: a read asked after Clear
     * history runs after its delete, and a later write after an earlier one.
     */
    private static final java.util.concurrent.ExecutorService DISK = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "word-pictures");
        t.setDaemon(true);
        return t;
    });
    /**
     * Held while a disk job is queued with the generation it was asked in: so a job's generation and its place
     * in {@link #DISK} agree (a read queued before a delete has the older generation, and its words are dropped).
     */
    private static final Object QUEUE = new Object();
    private static final Runnable SAVE = WordPicture::save;

    /** Starts reading the file, once per process; any thread (the reading is in the background). */
    static void preload(android.content.Context c) {
        if (c == null || !LOAD_STARTED.compareAndSet(false, true)) return;
        android.content.Context app = c.getApplicationContext();
        synchronized (QUEUE) {
            int gen = GEN.get();
            DISK.execute(() -> {
                PictureMemory got = null;
                try {
                    got = readFile(app);
                } catch (Throwable ignored) {
                    // none kept (a damaged file, too little memory): the words are looked for again
                }
                PictureMemory read = got;
                Net.MAIN.post(() -> loaded(read, gen));
            });
        }
    }

    /** The file was read ({@code read}: its words, or null) in generation {@code gen}. Main thread. */
    private static void loaded(PictureMemory read, int gen) {
        try {
            if (read != null && gen == GEN.get()) KEPT.addOlder(read);    // not after Clear history
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // the file's words are left out: they are looked for again
        }
        // also when reading or taking the words in failed: what waits is never left waiting
        loaded = true;
        if (dirty) scheduleSave(SAVE_DELAY);
        java.util.List<Runnable> run = new java.util.ArrayList<>(WAITING);
        WAITING.clear();
        for (Runnable r : run) r.run();
    }

    private static PictureMemory readFile(android.content.Context app) throws IOException {
        java.io.File f = new java.io.File(app.getCacheDir(), FILE);
        if (!f.isFile()) return null;
        // more than the most it is written with: not one of ours, not read
        if (f.length() > 2L * PictureMemory.MAX_BYTES) return null;
        byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
        return PictureMemory.read(new String(b, java.nio.charset.StandardCharsets.UTF_8), System.currentTimeMillis());
    }

    /** Whether the kept pictures were read (then {@link #remembered} answers). Main thread only. */
    static boolean ready() {
        return loaded;
    }

    /** Runs {@code r} once the kept pictures are read: now if they are. Main thread only. */
    static void whenReady(Runnable r) {
        if (loaded) {
            r.run();
            return;
        }
        WAITING.add(r);
        preload(TrilingoApp.context());
    }

    private static String key(Lang lang, String word) {
        return lang.code + "|" + word;
    }

    /**
     * What is kept for {@code key}, or null; a word shown is the most recently used, and that order is written
     * too, a while later (the least recently used words are the first left out of the file). Main thread only.
     */
    private static PictureMemory.Entry kept(String key) {
        PictureMemory.Entry e = KEPT.get(key, System.currentTimeMillis());
        if (e != null && !dirty) {
            dirty = true;
            scheduleSave(ORDER_DELAY);
        }
        return e;
    }

    /**
     * The picture kept for {@code word} in {@code lang}: {address, source}, {{@link WordOfDay#NONE}, ""} when it
     * has none (also when its address gave no picture in this app run), null when nothing (still) fresh is kept
     * or the file was not read yet. Main thread only.
     */
    static String[] remembered(Lang lang, String word) {
        if (!loaded) return null;
        String key = key(lang, word);
        if (NONE_THIS_RUN.contains(key)) return new String[]{WordOfDay.NONE, ""};
        PictureMemory.Entry e = kept(key);
        if (e == null) return null;
        return e.none() ? new String[]{WordOfDay.NONE, ""} : new String[]{e.address, e.source};
    }

    /** The count {@link #forget} raises: taken before a search, given to {@link #remember} after it. Any thread. */
    static int generation() {
        return GEN.get();
    }

    /**
     * Keeps what a search found for {@code word} ({@code r} as {@link #find} gives it): an https address, or
     * {@link WordOfDay#NONE} (for this app run only when it came from a failed download, {@link #brief}); not when
     * Clear history came since {@code gen} ({@link #generation}) was taken. Main thread only.
     */
    static void remember(Lang lang, String word, Object[] r, int gen) {
        if (gen == GEN.get()) rememberKey(key(lang, word), r);
    }

    private static void rememberKey(String key, Object[] r) {
        if (r == null || !(r[1] instanceof String)) return;
        String url = (String) r[1];
        String source = r[2] instanceof String ? (String) r[2] : "";
        boolean none = WordOfDay.NONE.equals(url);
        if (none && brief(r)) {
            NONE_THIS_RUN.add(key);                   // the kept address (if any) stays for the next app run
            return;
        }
        if (!none && !url.startsWith("https://")) return;
        NONE_THIS_RUN.remove(key);
        if (!KEPT.put(key, none ? "" : url, none ? "" : source, System.currentTimeMillis())) return;
        dirty = true;
        scheduleSave(SAVE_DELAY);
    }

    /**
     * What is kept for the meaning page's {@code key} ({@link PictureMemory#pageKey}); an empty address: the word has
     * no picture; null when nothing (still) fresh is kept or the file was not read yet. Main thread only.
     */
    static PictureMemory.Entry page(String key) {
        return loaded ? kept(key) : null;
    }

    /**
     * Keeps the picture the meaning page found ({@code address} "": none), for a short time only when a source did not
     * answer ({@code partial}); not when Clear history came since {@code gen} was taken. Main thread only.
     */
    static void rememberPage(String key, String address, String source, String caption, boolean partial, int gen) {
        if (gen != GEN.get() || !address.isEmpty() && !address.startsWith("https://")) return;
        long now = System.currentTimeMillis();
        if (!(partial ? KEPT.putPartial(key, address, source, caption, now) : KEPT.put(key, address, source, caption, now))) return;
        dirty = true;
        scheduleSave(SAVE_DELAY);
    }

    /** The meaning page's kept address gives no picture any more: the word is looked for again. Main thread only. */
    static void forgetPage(String key) {
        KEPT.remove(key);
        dirty = true;
        scheduleSave(SAVE_DELAY);
    }

    /** Plans a write {@code delay} ms from now, unless one is planned as soon. Main thread only. */
    private static void scheduleSave(long delay) {
        if (!loaded) return;                          // before the file is read it would be written over
        long at = android.os.SystemClock.uptimeMillis() + delay;
        if (savePending && saveAt <= at) return;
        Net.MAIN.removeCallbacks(SAVE);
        savePending = true;
        saveAt = at;
        Net.MAIN.postAtTime(SAVE, at);
    }

    /** Writes the kept pictures in the background: a temporary file, then renamed over the old one. */
    private static void save() {
        savePending = false;
        if (!dirty) return;
        dirty = false;
        android.content.Context app = TrilingoApp.context();
        if (app == null) return;
        // "Save looked-up words" is off: only the words saved anyway are written, no list of what was looked up
        PictureMemory copy = new Store(app).saveHistory() ? KEPT.copy() : KEPT.copy(k -> {
            int bar = k.indexOf('|');
            Lang l = bar < 0 ? null : Lang.of(k.substring(0, bar));
            return l != null && (Store.notebook(app).isSaved(l, PictureMemory.wordOf(k)) || Store.classWords(app).isSaved(l, PictureMemory.wordOf(k)));
        });
        synchronized (QUEUE) {
            int gen = GEN.get();
            DISK.execute(() -> {
                if (gen != GEN.get()) return;              // Clear history came meanwhile (its delete is queued)
                java.io.File dir = app.getCacheDir();
                java.io.File tmp = new java.io.File(dir, FILE + ".tmp");
                try {
                    String text = copy.write(System.currentTimeMillis());
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                        out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        out.getFD().sync();
                    }
                    if (gen != GEN.get() || !tmp.renameTo(new java.io.File(dir, FILE))) {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                    }
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
            });
        }
    }

    /**
     * Forgets every kept picture, in memory and on disk (Clear history): a read or write under way is dropped,
     * the file is deleted in the background, before any read or write asked after this. Main thread only.
     */
    static void forget() {
        KEPT.clear();
        NONE_THIS_RUN.clear();
        DEAD_THIS_RUN.clear();
        dirty = false;
        savePending = false;
        Net.MAIN.removeCallbacks(SAVE);
        android.content.Context app = TrilingoApp.context();
        synchronized (QUEUE) {
            GEN.incrementAndGet();
            if (app == null) return;
            DISK.execute(() -> {
                java.io.File dir = app.getCacheDir();
                //noinspection ResultOfMethodCallIgnored
                new java.io.File(dir, FILE).delete();
                //noinspection ResultOfMethodCallIgnored
                new java.io.File(dir, FILE + ".tmp").delete();
            });
        }
    }

    // ------------------------------------------------------------------ review cards

    /** The words whose picture is being looked for now. Main thread only. */
    private static final java.util.Set<String> LOADING = new java.util.HashSet<>();

    /** Gives a word's picture on the main thread: the bitmap, its address and its source. */
    interface Shown {
        void shown(Bitmap b, String url, String source);
    }

    /**
     * The picture of {@code word} in {@code lang} for a review card, when it has one: at once from memory (then
     * {@code shown} is called before this returns), else in the background: a picture kept from an earlier
     * search (also from an earlier app run) is only downloaded (or read from the pictures kept on the phone),
     * else it is looked for as the day card does. A word found to have none is not asked again for a while
     * ({@link PictureMemory#NONE_AGE}); one whose picture did not download, not in this app run. Nothing is called
     * when there is none or the search failed. {@code online}: whether to search at all; offline only a word with
     * a kept address is tried, and its failure teaches nothing. Main thread only.
     */
    static void forWord(Lang lang, String word, boolean online, Shown shown) {
        if (!loaded) {                                 // the kept pictures are read first (a moment)
            whenReady(() -> forWord(lang, word, online, shown));
            return;
        }
        String key = key(lang, word);
        if (NONE_THIS_RUN.contains(key)) return;
        PictureMemory.Entry seen = kept(key);
        if (seen != null) {
            if (seen.none()) return;
            Bitmap b = Net.cachedBitmap(seen.address);
            if (b != null) {
                shown.shown(b, seen.address, seen.source);
                return;
            }
        }
        // offline: only a kept address is tried (its picture may be kept on the phone); no search
        // a kept address that gave no picture a moment ago: not tried again in this app run
        boolean dead = seen != null && DEAD_THIS_RUN.contains(seen.address);
        if (!online && (seen == null || dead) || !LOADING.add(key)) return;
        String keptUrl = seen == null || dead ? null : seen.address, keptSource = keptUrl == null ? null : seen.source;
        int gen = GEN.get();
        java.util.concurrent.atomic.AtomicBoolean keptFailed = new java.util.concurrent.atomic.AtomicBoolean();
        Net.run(() -> {
            if (keptUrl != null) {
                Object[] r = download(keptUrl, keptSource);
                if (!WordOfDay.NONE.equals(r[1])) return r;
                keptFailed.set(true);
                // offline: nothing learned (not "none"), no search
                if (!online) return new Object[]{null, null, ""};
                // the kept address gives no picture now: looked for again
            }
            String w = lang == Lang.DE ? Lexicon.germanCase(word) : word;
            Dict dict = Lexicon.dict(lang);
            Lookup l = dict == null ? null : dict.lookup(w, System.currentTimeMillis());
            // no picture of a small word (a pronoun's photo is of its letters on a sign): the day card's rules
            if (l == null || !WordOfDay.picturable(WordOfDay.kind(l))) return new Object[]{null, WordOfDay.NONE, ""};
            return find(l);
        }, (r, err) -> {
            LOADING.remove(key);
            // the kept address gave no picture: not tried again in this run, unless the search found it working
            boolean works = r != null && r[0] != null && r[1] != null;
            if (keptFailed.get() && gen == GEN.get() && !(works && keptUrl.equals(r[1]))) DEAD_THIS_RUN.add(keptUrl);
            if (works) DEAD_THIS_RUN.remove((String) r[1]);
            // no internet (also offline without the picture kept), or a source did not answer: later
            if (r == null || r[1] == null) return;
            // kept (a new search's answer; the kept address downloaded again keeps its time), unless Clear history
            // came while looking
            if (gen == GEN.get() && !r[1].equals(keptUrl)) rememberKey(key, r);
            if (r[0] != null) shown.shown((Bitmap) r[0], (String) r[1], (String) r[2]);
        });
    }
}
