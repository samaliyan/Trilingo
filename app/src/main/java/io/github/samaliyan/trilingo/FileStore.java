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

    /**
     * A file that could not be read is copied to "name.bad" before the app starts again without it, so the
     * next save does not destroy what may still be recovered. An older copy is kept (the first damage).
     */
    static void keepDamaged(File file) {
        if (file == null || !file.isFile()) return;
        File bad = new File(file.getPath() + ".bad");
        if (bad.exists()) return;
        try {
            Files.copy(file.toPath(), bad.toPath());
        } catch (IOException | RuntimeException ignored) {
            // nothing more can be done
        }
    }
}
