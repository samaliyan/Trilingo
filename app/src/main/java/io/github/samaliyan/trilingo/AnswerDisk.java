package io.github.samaliyan.trilingo;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The phone's memory of looked-up words ({@link AnswerMemory}): their answers and the texts of their meaning pages, in one
 * database that belongs to this phone (never in a backup). One answer is read on the screen's thread (by its index);
 * everything is written on a thread of its own, one after the other. Whatever goes wrong here only means that a word is
 * asked for again.
 */
final class AnswerDisk extends SQLiteOpenHelper implements AnswerMemory.Shelf {
    private static final String FILE = "answers.db", ANSWERS = "answers", MEANINGS = "meanings";
    /** A meaning's text is asked for again after so long (the kept one stays when no dictionary answers). */
    private static final long MEANING_AGE = 180L * 24 * 60 * 60 * 1000;
    /** A longer text is not kept. */
    private static final int MAX_CHARS = 200_000;
    /** After so many new words the oldest above the limit are deleted. */
    private static final int TRIM_EVERY = 50;

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "answers");
        t.setDaemon(true);
        return t;
    });

    private static AnswerDisk disk;
    /** Raised when all is cleared: a meaning on its way then is not kept. */
    private static volatile int generation;

    private final Context app;
    private final AnswerMemory memory;
    private final long version;
    private boolean created;
    private int puts;

    private AnswerDisk(Context app) {
        super(app, new File(app.getNoBackupFilesDir(), FILE).getPath(), null, 1);
        this.app = app;
        version = Updater.versionCode(app);
        memory = new AnswerMemory(this, version);
    }

    private static synchronized AnswerDisk get(Context c) {
        if (disk == null) disk = new AnswerDisk(c.getApplicationContext());
        return disk;
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE answers (k TEXT PRIMARY KEY, q TEXT NOT NULL, json TEXT NOT NULL, ver INTEGER NOT NULL, used INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX answers_q ON answers (q)");
        db.execSQL("CREATE INDEX answers_used ON answers (used)");
        db.execSQL("CREATE TABLE meanings (k TEXT PRIMARY KEY, json TEXT NOT NULL, ver INTEGER NOT NULL, at INTEGER NOT NULL, used INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX meanings_used ON meanings (used)");
        created = true;
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    // ------------------------------------------------------------------ the app's side

    /** Opens it before the first word is typed; the first time, what Recent has is taken over. */
    static void start(Context c) {
        Context app = c.getApplicationContext();
        write(app, d -> {
            d.getWritableDatabase();
            if (!d.created) return;
            d.created = false;
            History h = Store.history(app);
            Net.MAIN.post(() -> {
                List<Lookup> all = new ArrayList<>(h.items());
                if (all.isEmpty() || !new Store(app).keepAnswers()) return;
                write(app, x -> {
                    for (int k = all.size() - 1; k >= 0; k--) {
                        Lookup l = all.get(k);
                        // (one looked up in the meantime is newer)
                        if (AnswerMemory.worth(l) && x.find(Text.key(l.query)).isEmpty()) x.memory.keep(l, false, true);
                    }
                });
            });
        });
    }

    private interface Job {
        void run(AnswerDisk d);
    }

    private static void write(Context c, Job job) {
        Context app = c.getApplicationContext();
        WORK.execute(() -> {
            try {
                job.run(get(app));
            } catch (RuntimeException ignored) {
                // no room, or a damaged file: the word is asked for again
            }
        });
    }

    static AnswerMemory.Kept find(Context c, String word, String typed, Lang known) {
        try {
            return get(c).memory.find(word, typed, known, Lexicon::germanCase);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static void keep(Context c, Lookup l, boolean again, boolean open) {
        write(c, d -> d.memory.keep(l, again, open));
    }

    static void fresh(Context c, String query) {
        write(c, d -> d.memory.fresh(query));
    }

    static void open(Context c, String query) {
        write(c, d -> d.memory.open(query));
    }

    static void forget(Context c, Lookup l) {
        write(c, d -> d.memory.forget(l));
    }

    static int generation() {
        return generation;
    }

    /** Deletes all of it; {@code done} is run on the screen's thread. */
    static void clear(Context c, Runnable done) {
        generation++;
        write(c, d -> {
            try {
                SQLiteDatabase db = d.getWritableDatabase();
                db.delete(ANSWERS, null, null);
                db.delete(MEANINGS, null, null);
                db.execSQL("VACUUM");                   // nothing of the words is left in the file
            } finally {
                Net.MAIN.post(done);
            }
        });
    }

    /** How many words are kept, and the bytes they take; {0, 0} when it cannot be told. */
    static long[] size(Context c) {
        try {
            AnswerDisk d = get(c);
            long n = android.database.DatabaseUtils.queryNumEntries(d.getReadableDatabase(), ANSWERS);
            return new long[]{n, new File(d.app.getNoBackupFilesDir(), FILE).length()};
        } catch (RuntimeException e) {
            return new long[]{0, 0};
        }
    }

    // ------------------------------------------------------------------ the meaning pages

    /** A kept meaning; {@code old}: a newer one is wanted when there is internet. */
    static final class KeptMeaning {
        final Meaning meaning;
        final boolean old;

        KeptMeaning(Meaning meaning, boolean old) {
            this.meaning = meaning;
            this.old = old;
        }
    }

    /** The kept text of the meaning page {@code key}, or null. Off the screen's thread. */
    static KeptMeaning meaning(Context c, String key) {
        try {
            AnswerDisk d = get(c);
            try (Cursor r = d.getReadableDatabase().rawQuery("SELECT json, ver, at FROM meanings WHERE k = ?", new String[]{key})) {
                if (!r.moveToFirst()) return null;
                Meaning m = MeaningJson.read(r.getString(0));
                if (m == null) return null;
                boolean old = r.getLong(1) != d.version || System.currentTimeMillis() - r.getLong(2) > MEANING_AGE;
                write(c, x -> x.used(MEANINGS, key));
                return new KeptMeaning(m, old);
            }
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** {@code gen}: the {@link #generation} when it was asked for. */
    static void keepMeaning(Context c, String key, Meaning m, int gen) {
        String json = MeaningJson.write(m);
        if (json.length() > MAX_CHARS) return;
        write(c, d -> {
            if (gen != generation) return;
            long now = System.currentTimeMillis();
            ContentValues v = new ContentValues();
            v.put("k", key);
            v.put("json", json);
            v.put("ver", d.version);
            v.put("at", now);
            v.put("used", now);
            d.getWritableDatabase().replaceOrThrow(MEANINGS, null, v);
            d.trim();
        });
    }

    // ------------------------------------------------------------------ the shelf

    @Override public List<AnswerMemory.Row> find(String letters) {
        List<AnswerMemory.Row> out = new ArrayList<>();
        try (Cursor r = getReadableDatabase().rawQuery("SELECT json, ver FROM answers WHERE q = ? ORDER BY used DESC", new String[]{letters})) {
            while (r.moveToNext()) out.add(new AnswerMemory.Row(r.getString(0), r.getLong(1)));
        }
        return out.isEmpty() ? Collections.emptyList() : out;
    }

    @Override public void put(String key, String letters, AnswerMemory.Row row) {
        if (row.json.length() > MAX_CHARS) return;
        ContentValues v = new ContentValues();
        v.put("k", key);
        v.put("q", letters);
        v.put("json", row.json);
        v.put("ver", row.version);
        v.put("used", System.currentTimeMillis());
        getWritableDatabase().replaceOrThrow(ANSWERS, null, v);
        trim();
    }

    @Override public void touch(String key) {
        used(ANSWERS, key);
    }

    private void used(String table, String key) {
        ContentValues v = new ContentValues();
        v.put("used", System.currentTimeMillis());
        getWritableDatabase().update(table, v, "k = ?", new String[]{key});
    }

    @Override public void version(String letters, long ver) {
        ContentValues v = new ContentValues();
        v.put("ver", ver);
        getWritableDatabase().update(ANSWERS, v, "q = ?", new String[]{letters});
    }

    @Override public void remove(String key) {
        getWritableDatabase().delete(ANSWERS, "k = ?", new String[]{key});
    }

    private void trim() {
        if (++puts % TRIM_EVERY != 0) return;
        for (String t : new String[]{ANSWERS, MEANINGS})
            getWritableDatabase().execSQL("DELETE FROM " + t + " WHERE k IN (SELECT k FROM " + t + " ORDER BY used DESC LIMIT -1 OFFSET " + AnswerMemory.MAX + ")");
    }

    // ------------------------------------------------------------------ one screen's use of it

    /** What a screen with a search field does with it, by the learner's setting ({@link Store#keepAnswers}). Screen's thread. */
    static final class Use {
        private final Context context;
        private final Store store;
        /** The answers found here, and whether they are old: saved again they are only looked at once more, not new ones. */
        private final java.util.Map<Lookup, Boolean> found = new java.util.WeakHashMap<>();

        Use(Context context, Store store) {
            this.context = context.getApplicationContext();
            this.store = store;
        }

        Lookup find(String word, String typed, Lang known) {
            AnswerMemory.Kept k = store.keepAnswers() ? AnswerDisk.find(context, word, typed, known) : null;
            if (k == null) return null;
            found.put(k.lookup, k.old);
            // shown without internet it goes into Recent, and is to be asked for again from there too
            if (k.old) store.open(k.lookup.query);
            return k.lookup;
        }

        /** Whether there is an answer for the word (only asked: nothing changes). */
        boolean has(String word, Lang known) {
            return store.keepAnswers() && AnswerDisk.find(context, word, word, known) != null;
        }

        boolean old(Lookup l) {
            return Boolean.TRUE.equals(found.get(l));
        }

        void keep(Lookup l) {
            if (l == null || !store.keepAnswers()) return;
            AnswerDisk.keep(context, l, found.containsKey(l), store.stale(l.query));
        }

        void fresh(String query) {
            AnswerDisk.fresh(context, query);
        }

        void open(String query) {
            AnswerDisk.open(context, query);
        }

        void forget(Lookup l) {
            AnswerDisk.forget(context, l);
        }
    }
}
