package io.github.samaliyan.trilingo;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the backup file: the one made in Settings and the automatic one into a folder the user chose once
 * (rules in {@link AutoBackup}). No alarm and no service: when the app starts and when it is left, a background thread
 * checks whether one is due ({@link #checkSoon}, {@link #checkLeaving}); someone who does not open the app has nothing new to back up. The folder is
 * reached through the Storage Access Framework with the permission the user gave when choosing it (no storage
 * permission, no AndroidX). A failure is remembered ({@link Store#autoBackupFailed}) and said on the screens; it
 * never stops the app.
 */
final class AutoBackupWriter {
    private AutoBackupWriter() { }

    /**
     * Largest text of the reader kept in a backup (the reader's own limit: any book it opens), and of all of them together
     * (ten whole books): the file is read back whole, also on a phone that gives the app little memory and by an older version
     * of the app.
     */
    static final int READER_TEXT_MAX = Reading.MAX_CHARS, READER_TOTAL_MAX = 4_000_000;
    /** The check waits a little after the start, so the first screen is not slowed down. */
    private static final long START_DELAY_MS = 15_000;

    /** The name a backup is written under before it takes its own (never one of the names of {@link AutoBackup#own}). */
    private static String tempName(String id) {
        return AutoBackup.PREFIX + id + "-writing.tmp";
    }

    /**
     * The folder's work runs here, not on {@link Net#POOL}: a cloud folder that does not answer (offline) must
     * not hold up the lookups that share that pool, and (a thread each) not a backup to a file or a restore.
     */
    static final java.util.concurrent.ExecutorService POOL = java.util.concurrent.Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "backup-folder");
        t.setDaemon(true);
        return t;
    });

    /** The parts of a backup that live in objects of the main thread, taken there ({@link #parts}). */
    static final class Parts {
        final Map<String, String> settings;
        final String notebook, history, course, grammar, writing, classWords;
        final int savedWords;
        /** {@link FileStore#saves} when they were taken: what is saved later is not in them. */
        final long saves = FileStore.saves();

        Parts(Map<String, String> settings, String notebook, String history, String course, String grammar, String writing,
              String classWords, int savedWords) {
            this.settings = settings;
            this.notebook = notebook;
            this.history = history;
            this.course = course;
            this.grammar = grammar;
            this.writing = writing;
            this.classWords = classWords;
            this.savedWords = savedWords;
        }
    }

    /** The data in memory as text. On the main thread: the data's objects are used there only. */
    static Parts parts(Context c) {
        Notebook nb = Store.notebook(c), cls = Store.classWords(c);
        return new Parts(new Store(c).exportSettings(), nb.toJson(), Store.history(c).toJson(), Store.course(c).toJson(),
                Store.grammarProgress(c).toJson(), Store.writing(c).toJson(), cls.toJson(),
                ClassWords.saved(nb, cls));
    }

    /**
     * The whole backup's text: the parts and the reader's data (its texts are files: not on the main thread). The titles of
     * the reader's texts that did not fit are added to {@code left}. A phone with little memory leaves out more of them: the
     * learning data comes first.
     */
    static String text(Context c, Parts p, long now, List<String> left) {
        for (int max = READER_TOTAL_MAX; ; max = max > 250_000 ? max / 2 : 0) {
            left.clear();
            try {
                String reader = null;
                try {
                    reader = ReaderActivity.library(c).toJson(READER_TEXT_MAX, max, left);
                } catch (RuntimeException e) {
                    left.add(c.getString(R.string.data_reader_texts));   // the rest is backed up all the same
                }
                return Backup.create(p.settings, p.notebook, p.history, p.course, p.grammar, reader, p.writing, p.classWords, now, versionName(c));
            } catch (OutOfMemoryError e) {
                if (max == 0) throw e;
            }
        }
    }

    static String versionName(Context c) {
        try {
            String n = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return n != null ? n : "?";
        } catch (Exception e) {
            return "?";
        }
    }

    // ------------------------------------------------------------------ the automatic backup

    /** Called at the start of the app: checks in the background, after a short wait, whether a backup is due. */
    static void checkSoon(Context c) {
        check(c, START_DELAY_MS, false);
    }

    /**
     * Called when the app was left: the app may stay in memory for days (with the bubble always), so the start is not the
     * only moment to look, and what was just learned is there now.
     */
    static void checkLeaving(Context c) {
        check(c, 0, true);
    }

    private static void check(Context c, long wait, boolean leaving) {
        final Context app = c.getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(wait);
                new Store(app).keepAutoMode();
                if (!worthChecking(app, System.currentTimeMillis(), leaving)) return;
                // the data files are read here (in the background), then taken as text on the main thread
                Store.notebook(app);
                Store.classWords(app);
                Store.history(app);
                Store.course(app);
                Store.grammarProgress(app);
                Store.writing(app);
                new Handler(Looper.getMainLooper()).post(() -> {
                    final Parts p;
                    try {
                        p = parts(app);
                    } catch (RuntimeException e) {
                        return;                                  // tried again at the next start
                    }
                    new Thread(() -> run(app, p, false, leaving), "auto-backup").start();
                });
            } catch (InterruptedException | RuntimeException ignored) {
                // tried again at the next start
            }
        }, "auto-backup-check");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }

    /** {@link FileStore#saves} when the data was last taken for a backup (0: since the start of the app). */
    private static volatile long seen;

    /** Cheap first look (no data read): on, a folder, the time come, not checked lately. */
    private static boolean worthChecking(Context app, long now, boolean leaving) {
        Store s = new Store(app);
        int mode = s.autoBackup();
        if (mode == AutoBackup.OFF || s.autoBackupTree() == null) return false;
        // a data file was found damaged and started empty: until the user has answered, no automatic backup
        // (it would hold the empty data and push the good backups out of the folder)
        if (!FileStore.peekDamaged().isEmpty()) return false;
        return AutoBackup.worth(mode, s.autoBackupLast(), s.autoBackupAtEnd(), s.autoBackupChecked(), s.autoBackupFailed(), now,
                leaving, FileStore.saves() != seen);
    }

    /** One backup at a time in a folder; a folder that hangs does not hold up another one chosen in its place. */
    private static final Map<String, java.util.concurrent.locks.ReentrantLock> LOCKS = new java.util.concurrent.ConcurrentHashMap<>();
    /** So long a backup waits for the one before it in the same folder, then it gives up. */
    private static final long LOCK_WAIT_S = 20;

    /** Now, whatever the time: after the folder was chosen or the backup turned on. As {@link #run}. */
    static boolean run(Context app, Parts parts) {
        return run(app, parts, true, false);
    }

    /**
     * Writes an automatic backup when one is due ({@code force}: now, whatever the time). One at a time: a second start
     * meanwhile finds the new "last" and does nothing. Not on the main thread. True when a file was written.
     */
    private static boolean run(Context app, Parts parts, boolean force, boolean leaving) {
        Store s = new Store(app);
        String tree = s.autoBackupTree();
        if (tree == null) return false;
        java.util.concurrent.locks.ReentrantLock lock = LOCKS.computeIfAbsent(tree, k -> new java.util.concurrent.locks.ReentrantLock());
        try {
            if (!lock.tryLock(LOCK_WAIT_S, java.util.concurrent.TimeUnit.SECONDS)) return false;
        } catch (InterruptedException e) {
            return false;
        }
        try {
            return write(app, s, tree, parts, force, leaving);
        } finally {
            lock.unlock();
        }
    }

    private static boolean write(Context app, Store s, String tree, Parts parts, boolean force, boolean leaving) {
        long now = System.currentTimeMillis();
        if (!force && !worthChecking(app, now, leaving)) return false;
        try {
            FileStore.flush(8000);                      // what was saved just before is in the files
            List<String> left = new ArrayList<>();
            String text = text(app, parts, now, left);
            // found damaged (before, or while the text was made: the reader's files are read here first): its
            // emptied data is not written, not even when asked from Settings
            if (!FileStore.peekDamaged().isEmpty()) return false;
            String hash = AutoBackup.hash(text);
            boolean due = force || (leaving ? AutoBackup.dueLeaving(s.autoBackupLast(), s.autoBackupAtEnd(), now, s.autoBackup(), s.autoBackupHash(), hash)
                    : AutoBackup.due(s.autoBackupLast(), now, s.autoBackup(), s.autoBackupHash(), hash));
            if (!due) {
                seen = parts.saves;
                s.setAutoBackupChecked(now);            // nothing changed: looked at again in some hours
                return false;
            }
            String id = s.autoBackupId();
            List<String> kept = s.autoBackupKept();
            String name = write(app.getContentResolver(), Uri.parse(tree), id, now, text, kept, s.autoBackupOld());
            // another folder was chosen while this one took its time: what is said in Settings is about that one
            if (!tree.equals(s.autoBackupTree())) return false;
            seen = parts.saves;
            s.autoBackupWritten(now, hash, name, leaving, left);
            return true;
        } catch (Exception | OutOfMemoryError e) {
            // the folder deleted or not allowed any more, storage full, a slow cloud folder that gave up …
            if (!tree.equals(s.autoBackupTree())) return false;
            s.autoBackupFailed(now);
            if (force) s.takeAutoBackupFailure();       // said where it was asked for (Settings), not again on the tabs
            return false;
        }
    }

    /**
     * Writes {@code text} as a new file into the folder {@code tree}: first under {@link #tempName}, read back, and then
     * under a name of its own ({@link AutoBackup#freshName}). Only when it stands there does the backup of the same day go:
     * whenever the app is stopped, or whatever the folder refuses, one whole backup of that day is found by a restore.
     * Afterwards only the newest {@link AutoBackup#KEEP} days of the app's own files stay, the new one always among them. A
     * file that did not arrive whole is deleted.
     *
     * @return the name it was written under
     */
    private static String write(ContentResolver cr, Uri tree, String id, long at, String text, List<String> kept, List<String> old)
            throws IOException {
        String treeDoc = DocumentsContract.getTreeDocumentId(tree);
        Uri folder = DocumentsContract.buildDocumentUriUsingTree(tree, treeDoc);
        Map<String, String> kids = children(cr, tree, treeDoc);
        String name = AutoBackup.freshName(at, id, kept, kids.keySet());
        if (kept.contains(name) || kids.containsKey(name)) throw new IOException("no free name for " + name);
        String left = kids.get(tempName(id));                   // the app was stopped while writing last time
        if (left != null) delete(cr, DocumentsContract.buildDocumentUriUsingTree(tree, left));
        Uri tmp = DocumentsContract.createDocument(cr, folder, "application/octet-stream", tempName(id));
        if (tmp == null) throw new IOException("could not create a file in the folder");
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        boolean sure;
        try {
            sure = fill(cr, tmp, bytes);
        } catch (IOException | RuntimeException e) {
            delete(cr, tmp);                                  // half a backup is worse than none: it looks whole
            throw e;
        }
        Uri named = null;
        try {
            named = DocumentsContract.renameDocument(cr, tmp, name);
        } catch (Exception ignored) {
            // a folder that cannot rename: written under the name below
        }
        // a provider that renamed and then failed to answer (a cloud folder): the file has its name already
        if (named == null && children(cr, tree, treeDoc).containsKey(name)) named = tmp;
        if (named == null) {
            Uri doc = DocumentsContract.createDocument(cr, folder, "application/json", name);
            if (doc == null) throw new IOException("could not create " + name);
            try {
                sure = fill(cr, doc, bytes);
            } catch (IOException | RuntimeException e) {
                delete(cr, doc);
                throw e;
            }
            delete(cr, tmp);
        }
        // the ones of today it takes the place of go, then the oldest days; nothing else in the folder is touched
        try {
            Map<String, String> now = children(cr, tree, treeDoc);
            // (not found under its name: a folder that gave it another one; nothing goes)
            if (!now.containsKey(name)) return name;
            List<String> today = AutoBackup.replaced(now.keySet(), name, kept);
            // a cloud folder that did not give the new file back to look at: the one before it stays for now
            if (!sure && !today.isEmpty()) now.remove(today.remove(0));
            for (String gone : today) delete(cr, DocumentsContract.buildDocumentUriUsingTree(tree, now.remove(gone)));
            for (String gone : AutoBackup.toDelete(new ArrayList<>(now.keySet()), AutoBackup.KEEP, name, kept, id, old))
                delete(cr, DocumentsContract.buildDocumentUriUsingTree(tree, now.get(gone)));
        } catch (IOException | RuntimeException ignored) {
            // the new backup is written; the old ones go next time
        }
        return name;
    }

    /**
     * Writes {@code bytes} into {@code doc} and reads them back. True when they are there, false when the folder does not
     * say (some cloud folders give nothing back until they have synced).
     *
     * @throws IOException when it could not be written, or something else is there
     */
    private static boolean fill(ContentResolver cr, Uri doc, byte[] bytes) throws IOException {
        try (OutputStream o = NotebookActivity.openForWriting(cr, doc)) {
            if (o == null) throw new IOException("no stream");
            o.write(bytes);
        }
        // some cloud folders say 0 (or nothing) until they have synced: only a known shorter file is cut off
        long size = size(cr, doc);
        if (size > 0 && size < bytes.length) throw new IOException("incomplete: " + size + " of " + bytes.length);
        int same;
        try (java.io.InputStream in = cr.openInputStream(doc)) {
            if (in == null) return false;
            same = AutoBackup.same(in, bytes);
        } catch (IOException | RuntimeException e) {
            return false;
        }
        if (same == bytes.length) return true;
        if (same == 0) return false;                          // nothing yet
        throw new IOException("read back otherwise than written, from byte " + Math.abs(same));
    }

    /** False when it could not be deleted (gone already, or not allowed). */
    static boolean delete(ContentResolver cr, Uri doc) {
        try {
            return DocumentsContract.deleteDocument(cr, doc);
        } catch (Exception e) {
            return false;
        }
    }

    /** The files in the folder: name → document id. */
    private static Map<String, String> children(ContentResolver cr, Uri tree, String treeDoc) throws IOException {
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeDoc);
        Map<String, String> out = new LinkedHashMap<>();
        try (Cursor c = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (c == null) throw new IOException("folder cannot be listed");
            while (c.moveToNext()) {
                String id = c.getString(0), name = c.getString(1);
                if (id != null && name != null && !out.containsKey(name)) out.put(name, id);
            }
        }
        return out;
    }

    /** The size of a document, or -1 when the folder's app does not say. */
    static long size(ContentResolver cr, Uri doc) {
        try (Cursor c = cr.query(doc, new String[]{DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (RuntimeException ignored) {
            // unknown
        }
        return -1;
    }

    /**
     * The automatic backup to offer after a damage: the newest one kept from before a damage if it is still
     * there (the later ones hold the emptied data), else this phone's newest, else the newest of any; null when there is none or the folder cannot
     * be read. Not on the main thread.
     */
    static Uri newest(Context c) {
        Store store = new Store(c);
        List<String> kept = store.autoBackupKept();
        String tree = store.autoBackupTree();
        if (tree == null) return null;
        try {
            Uri t = Uri.parse(tree);
            String treeDoc = DocumentsContract.getTreeDocumentId(t);
            Map<String, String> kids = children(c.getContentResolver(), t, treeDoc);
            String n = AutoBackup.toOffer(kids.keySet(), kept, store.autoBackupId());
            return n == null ? null : DocumentsContract.buildDocumentUriUsingTree(t, kids.get(n));
        } catch (Exception e) {
            return null;
        }
    }

    /** The folder's name for Settings ("Download/Trilingo"), from its Uri; null when there is none. */
    static String folderLabel(String tree) {
        if (tree == null) return null;
        try {
            String id = DocumentsContract.getTreeDocumentId(Uri.parse(tree));
            int colon = id.indexOf(':');
            String path = colon >= 0 ? id.substring(colon + 1) : id;
            return path.isEmpty() ? id.substring(0, Math.max(0, colon)) : path;
        } catch (RuntimeException e) {
            return "?";
        }
    }
}
