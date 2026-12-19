package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * The app's own data files (saved words, recent words, the course): written so that a crash or a power cut
 * never leaves an empty or half file, and a file that cannot be read is kept aside, not overwritten.
 */
final class FileStore {
    private FileStore() { }

    /**
     * Writes {@code text} to a temporary file, makes sure it is on the disk, then puts it in place of
     * {@code file}. False when it could not be written (the old file is then untouched).
     */
    static boolean write(File file, String text) {
        File tmp = new File(file.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        if (tmp.renameTo(file)) return true;
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | RuntimeException e) {
            // last try: the old file out of the way. If even then the new one cannot take its place, the
            // main file is missing and read() takes the .tmp file, which holds the newest text
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            return tmp.renameTo(file);
        }
    }

    /** The file's text; when only the temporary file of an unfinished save is there, that one. Null: none. */
    static String read(File file) throws IOException {
        if (file == null) return null;
        synchronized (PENDING) {
            String waiting = PENDING.get(file.getPath());          // a save not yet written is the newest text
            if (waiting == null) waiting = WRITING.get(file.getPath());   // or one being written now
            if (waiting != null) return waiting;
        }
        File f = file.isFile() ? file : new File(file.getPath() + ".tmp");
        if (!f.isFile()) return null;
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** How many damaged copies of one file are kept ("name.bad-<time>"), the newest ones. */
    static final int KEEP_DAMAGED = 3;
    /** The folder (next to the data files) for damaged copies; left out of Android's backup (res/xml). */
    static final String DAMAGED_DIR = "damaged";

    /** The folder that holds the damaged copies of {@code file}. */
    static File damagedDir(File file) {
        File parent = file.getAbsoluteFile().getParentFile();
        return parent == null ? null : new File(parent, DAMAGED_DIR);
    }

    /**
     * A file that could not be read is copied to "damaged/name.bad-<time>" before the app starts again without
     * it, so the next save does not destroy what may still be recovered. The newest {@link #KEEP_DAMAGED} copies
     * are kept (a second damage must not be lost because an older copy exists).
     */
    static void keepDamaged(File file) {
        keepDamaged(file, System.currentTimeMillis());
    }

    static void keepDamaged(File file, long now) {
        if (file == null || !file.isFile()) return;
        File dir = damagedDir(file);
        if (dir == null || !dir.isDirectory() && !dir.mkdirs()) return;
        String prefix = file.getName() + ".bad-";
        try {
            File bad = new File(dir, prefix + now);
            for (long t = now + 1; bad.exists(); t++) bad = new File(dir, prefix + t);
            Files.copy(file.toPath(), bad.toPath());
        } catch (IOException | RuntimeException ignored) {
            // nothing more can be done
        }
        noteDamaged(file);
        java.util.function.Consumer<String> told = onDamaged;
        if (told != null) try {
            told.accept(file.getName());
        } catch (RuntimeException ignored) {
            // only a helper: the copy and the notice are there
        }
        // older copies beyond the newest few go
        File[] copies = dir.listFiles((d, n) -> n.startsWith(prefix) && stamp(n.substring(prefix.length())) >= 0);
        if (copies == null || copies.length <= KEEP_DAMAGED) return;
        java.util.Arrays.sort(copies, (a, b) -> Long.compare(stamp(b.getName().substring(prefix.length())),
                stamp(a.getName().substring(prefix.length()))));
        for (int i = KEEP_DAMAGED; i < copies.length; i++) {
            //noinspection ResultOfMethodCallIgnored
            copies[i].delete();
        }
    }

    /** The newest damaged copy of {@code file} ({@link #keepDamaged}), or null when there is none. */
    static File damagedCopy(File file) {
        File dir = file == null ? null : damagedDir(file);
        String prefix = file == null ? "" : file.getName() + ".bad-";
        File[] copies = dir == null ? null : dir.listFiles((d, n) -> n.startsWith(prefix) && stamp(n.substring(prefix.length())) >= 0);
        File best = null;
        if (copies != null) for (File c : copies)
            if (best == null || stamp(c.getName().substring(prefix.length())) > stamp(best.getName().substring(prefix.length()))) best = c;
        return best;
    }

    // ------------------------------------------------------------------ damaged files, to be told

    /**
     * The folder of the notice "these files were damaged" ({@link #takeDamaged}), set by the app at start (the
     * "damaged" folder next to the data files). A file there, not memory: a file found damaged while no screen
     * was open (a widget, the reminder) is still told when the app is opened, even after a restart.
     */
    private static volatile File noticeDir;
    private static final String NOTICE = "unseen.txt";
    private static final Object NOTICE_LOCK = new Object();

    /** Where the notice of damaged files is kept; null: none kept (the tests' default). */
    static void noticeIn(File dir) {
        noticeDir = dir;
    }

    /** Told (on the thread that read the file) when a damaged file is noted; set by the app, may be null. */
    static volatile java.util.function.Consumer<String> onDamaged;

    /** Adds {@code file} (as a path under the data folder: "notebook.json", "reader/known.json") to the notice. */
    private static void noteDamaged(File file) {
        File dir = noticeDir;
        if (dir == null) return;
        String name = relative(dir, file);
        synchronized (NOTICE_LOCK) {
            try {
                if (!dir.isDirectory() && !dir.mkdirs()) return;
                File n = new File(dir, NOTICE);
                java.util.List<String> have = n.isFile() ? Files.readAllLines(n.toPath(), StandardCharsets.UTF_8) : new java.util.ArrayList<>();
                if (have.contains(name)) return;
                have.add(name);
                write(n, String.join("\n", have) + "\n");
            } catch (IOException | RuntimeException ignored) {
                // not told then; the copy is kept all the same
            }
        }
    }

    private static String relative(File dir, File file) {
        File base = dir.getAbsoluteFile().getParentFile();
        String f = file.getAbsolutePath();
        if (base != null && f.startsWith(base.getAbsolutePath() + File.separator))
            return f.substring(base.getAbsolutePath().length() + 1).replace(File.separatorChar, '/');
        return file.getName();
    }

    /**
     * The data files found damaged since the last call (paths under the data folder, such as "notebook.json"),
     * each once: the notice is removed when taken. Empty when none.
     */
    static java.util.List<String> takeDamaged() {
        synchronized (NOTICE_LOCK) {
            java.util.List<String> out = peekDamaged();
            File dir = noticeDir;
            //noinspection ResultOfMethodCallIgnored
            if (dir != null) new File(dir, NOTICE).delete();
            return out;
        }
    }

    /**
     * The damaged files not yet answered, without taking them: the question stays until the user answers it
     * ({@link #forgetDamaged}), even if the app is stopped while it is on the screen.
     */
    static java.util.List<String> peekDamaged() {
        java.util.List<String> out = new java.util.ArrayList<>();
        File dir = noticeDir;
        if (dir == null) return out;
        synchronized (NOTICE_LOCK) {
            File n = new File(dir, NOTICE);
            if (!n.isFile()) return out;
            try {
                for (String l : Files.readAllLines(n.toPath(), StandardCharsets.UTF_8))
                    if (!l.trim().isEmpty() && !out.contains(l.trim())) out.add(l.trim());
            } catch (IOException | RuntimeException e) {
                //noinspection ResultOfMethodCallIgnored
                n.delete();                 // a notice that cannot be read: not asked about at every start
            }
        }
        return out;
    }

    /** {@code path} was answered: no longer in the notice. */
    static void forgetDamaged(String path) {
        File dir = noticeDir;
        if (dir == null) return;
        synchronized (NOTICE_LOCK) {
            java.util.List<String> have = peekDamaged();
            if (!have.remove(path)) return;
            File n = new File(dir, NOTICE);
            if (have.isEmpty()) {
                //noinspection ResultOfMethodCallIgnored
                n.delete();
            } else {
                write(n, String.join("\n", have) + "\n");
            }
        }
    }

    private static long stamp(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ failed saves

    /** Files whose last save failed (a full storage): their newest changes exist only in memory. */
    private static final java.util.Set<String> FAILED = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private static volatile boolean reported;

    /**
     * {@link #write}, remembering a failure until a later save of the same file works, so that the screen can
     * tell the user once ({@link #takeSaveFailure}) instead of the changes being lost without a word.
     */
    static boolean save(File file, String text) {
        if (!background) return saveNow(file, text);
        // in the app: written on one background thread, so a tap never waits for the disk (a write ends with
        // fsync, which can take long on slow storage: an ANR on the main thread). Saves of one file coalesce:
        // only the newest text is written, and always after the older ones (one thread, in order).
        final String path = file.getPath();
        synchronized (PENDING) {
            boolean queued = PENDING.containsKey(path);
            PENDING.put(path, text);
            if (queued) return true;
        }
        WRITER.execute(() -> {
            String t;
            synchronized (PENDING) {
                t = PENDING.remove(path);
                if (t != null) WRITING.put(path, t);
            }
            if (t == null) return;
            try {
                saveNow(file, t);
            } finally {
                synchronized (PENDING) {
                    if (WRITING.get(path) == t) WRITING.remove(path);
                }
            }
        });
        return true;
    }

    /** True in the app (see {@link #save}); the tests write at once. */
    private static volatile boolean background;
    private static final java.util.Map<String, String> PENDING = new java.util.HashMap<>();
    /** The text being written by the writer thread now (read as the newest until it is on disk). */
    private static final java.util.Map<String, String> WRITING = new java.util.HashMap<>();
    private static final java.util.concurrent.ExecutorService WRITER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "filestore");
        t.setDaemon(true);
        return t;
    });

    /** Saves from now on are written in the background (called once by the app). */
    static void writeInBackground() {
        background = true;
    }

    /** Waits until every save handed over so far is on the disk (at most {@code ms}); for tests and backups. */
    static void flush(long ms) {
        try {
            WRITER.submit(() -> { }).get(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            // the writes go on in the background
        }
    }

    private static boolean saveNow(File file, String text) {
        boolean ok = write(file, text);
        if (ok) {
            FAILED.remove(file.getPath());
        } else {
            if (FAILED.add(file.getPath())) reported = false;
            System.err.println("Trilingo: could not save " + file.getName());
        }
        return ok;
    }

    /** True when a data file could not be saved; for one message: true only once per failure. */
    static boolean takeSaveFailure() {
        if (FAILED.isEmpty() || reported) return false;
        reported = true;
        return true;
    }

    /** True while some data file could not be saved (the last try failed). */
    static boolean saveFailing() {
        return !FAILED.isEmpty();
    }
}
