package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The rules of the folder of word pictures kept on the phone (the Android side is {@link PictureDisk}): the
 * file name of a picture's address (a hash, so the folder never shows which words were looked up by their
 * addresses), and which files go when the folder is too big (the least recently used, down to a lower size, so
 * it is not trimmed again after every new picture).
 */
final class PictureFiles {
    private PictureFiles() {
    }

    /** The folder may grow to this many bytes; then it is trimmed to {@link #TRIM_TO}. */
    static final long MAX_BYTES = 60L * 1024 * 1024;
    static final long TRIM_TO = 50L * 1024 * 1024;
    /** A picture's own bytes are kept as they came up to this size; a bigger one is kept as its scaled bitmap. */
    static final int KEEP_ORIGINAL = 300 * 1024;
    /** A file bigger than this is not kept at all. */
    static final int MAX_FILE = 3 * 1024 * 1024;
    /** The ending of a kept picture, and of one being written. */
    static final String END = ".img", TEMP = ".tmp";

    /**
     * The size to keep a picture of {@code w}×{@code h} at, its longer side at most about {@code maxPx}: {width,
     * height}, each at least 1, the shape kept; null when it is no bigger than that already (kept as it is).
     */
    static int[] fit(int w, int h, int maxPx) {
        int longer = Math.max(w, h);
        if (w <= 0 || h <= 0 || maxPx <= 0 || longer <= maxPx) return null;
        double f = (double) maxPx / longer;
        return new int[]{Math.max(1, (int) Math.round(w * f)), Math.max(1, (int) Math.round(h * f))};
    }

    /** The file name for the picture at {@code url}: the SHA-256 of the address, in hex, and {@link #END}. */
    static String name(String url) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder(h.length * 2 + END.length());
            for (byte x : h) {
                b.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
            }
            return b.append(END).toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // every Java and Android has SHA-256
        }
    }

    /** One file of the folder: its name, size and when it was last used. */
    static final class Info {
        final String name;
        final long size;
        final long used;

        Info(String name, long size, long used) {
            this.name = name;
            this.size = size;
            this.used = used;
        }
    }

    /**
     * The names of the files to delete: when all {@code files} take more than {@code max} bytes, the least
     * recently used (the oldest {@code used}; same time: by name, so the choice is always the same) until the
     * rest takes at most {@code target}; none otherwise.
     */
    static List<String> toDelete(List<Info> files, long max, long target) {
        long total = 0;
        for (Info f : files) total += Math.max(0, f.size);
        List<String> out = new ArrayList<>();
        if (total <= max) return out;
        List<Info> sorted = new ArrayList<>(files);
        Collections.sort(sorted, (a, b) -> a.used != b.used ? Long.compare(a.used, b.used) : a.name.compareTo(b.name));
        for (Info f : sorted) {
            if (total <= target) break;
            out.add(f.name);
            total -= Math.max(0, f.size);
        }
        return out;
    }
}
