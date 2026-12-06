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
