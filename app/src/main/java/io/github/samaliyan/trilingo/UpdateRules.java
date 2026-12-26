package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rules of the self-update (the Android side is {@link Updater}): which addresses it may load from, whether a new
 * version is offered by itself, what the question says of its changes, and how a broken download goes on. Pure Java.
 */
final class UpdateRules {
    private UpdateRules() { }

    /** Only GitHub's own hosts: the release, its API, and where GitHub keeps the files. */
    static boolean hostOk(String h) {
        if (h == null) return false;
        h = h.toLowerCase(Locale.ROOT);
        return h.equals("github.com") || h.equals("api.github.com") || h.endsWith(".githubusercontent.com");
    }

    // ------------------------------------------------------------------ asking

    /** After "Later" the version is not offered by itself for this long. */
    static final long LATER_MS = 3 * 86_400_000L;

    /**
     * Whether build {@code code} is offered by itself: not one the learner skipped, and not for some days after "Later"
     * ({@code later} said at {@code laterAt}). A newer one than those is.
     */
    static boolean offer(int code, int skipped, int later, long laterAt, long now) {
        if (code <= skipped) return false;
        return code > later || now < laterAt || now - laterAt >= LATER_MS;
    }

    /** At most so many changes in the question; the rest is behind the link. */
    static final int CHANGES = 8;
    private static final Pattern BOLD = Pattern.compile("^\\*\\*(.+?)\\*\\*");
    /** The end of a sentence, not the dot of "2.08" or "z.B.". */
    private static final Pattern SENTENCE = Pattern.compile("[.!?:;](?=\\s+\\p{Lu}|\\s*$)|:\\s");

    /**
     * What is new, as short lines: of the release notes ("- **The A1 lessons come in teaching order**, close to …") only
     * the bold beginning of each point, or its first sentence. Whole lines, never one cut in the middle; "…" when there
     * are more.
     */
    static String changes(String notes) {
        List<String> out = new ArrayList<>();
        int more = 0;
        for (String raw : (notes == null ? "" : notes).replace("\r", "").split("\n")) {
            if (!raw.startsWith("- ") && !raw.startsWith("* ")) continue;       // a point under a point is a detail
            String t = raw.substring(2).trim();
            Matcher bold = BOLD.matcher(t);
            if (bold.find()) {
                t = bold.group(1);
            } else {
                Matcher end = SENTENCE.matcher(t);
                if (end.find()) t = t.substring(0, end.start());
            }
            t = t.replace("**", "").replace("__", "").replace("`", "").trim();
            while (t.endsWith(":") || t.endsWith(".")) t = t.substring(0, t.length() - 1);
            if (t.isEmpty()) continue;
            if (out.size() < CHANGES) out.add("• " + t);
            else more++;
        }
        return String.join("\n", out) + (more > 0 ? "\n…" : "");
    }

    /** "24 MB", also of a part ("0.4 MB"). */
    static String megabytes(long bytes) {
        double mb = bytes / (1024.0 * 1024.0);
        return mb >= 9.95 ? Math.round(mb) + " MB" : String.format(Locale.ROOT, "%.1f MB", mb);
    }

    // ------------------------------------------------------------------ which file

    /** The release's files: the app for every phone, and the smaller one with the native code of 64-bit phones only. */
    static final String FILE = "Trilingo.apk", FILE_64 = "Trilingo-arm64.apk";

    /** The file for a phone that runs the code of {@code abis} (Android's list). */
    static String file(String[] abis) {
        if (abis != null) for (String a : abis) if ("arm64-v8a".equals(a)) return FILE_64;
        return FILE;
    }

    // ------------------------------------------------------------------ a download that goes on

    /** What is known of a file partly on the phone: the build it is of, and how the server names and measures it. */
    static final class Part {
        final int code;
        /** The server's mark of the file ("\"0x8DC…\""), or "" when it gives none. */
        final String etag;
        /** The whole size in bytes, or -1. */
        final long size;

        Part(int code, String etag, long size) {
            this.code = code;
            this.etag = etag == null || etag.contains("\n") ? "" : etag;
            this.size = size;
        }

        String write() {
            return code + "\n" + size + "\n" + etag;
        }

        /** Null when the text is not one of these. */
        static Part read(String text) {
            String[] x = text == null ? new String[0] : text.split("\n", -1);
            try {
                return x.length == 3 ? new Part(Integer.parseInt(x[0]), x[2], Long.parseLong(x[1])) : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** A strong mark ("…"): only that says the bytes are the same; a weak one (W/"…") does not. */
    static boolean strong(String etag) {
        return etag != null && etag.length() > 2 && etag.startsWith("\"") && etag.endsWith("\"");
    }

    /** From which byte the download of build {@code code} may go on: {@code have} bytes are there of {@code part}. 0: anew. */
    static long from(Part part, int code, long have) {
        if (part == null || part.code != code || !strong(part.etag) || have <= 0 || part.size <= 0 || have > part.size) return 0;
        return have;
    }

    /** What to do with the answer to a request for the rest of a file. */
    static final int APPEND = 0, WHOLE = 1, AGAIN = 2;

    /**
     * {@code status} and {@code contentRange} answer a request that began at {@code from}: {@link #APPEND} only when it is
     * the rest of the same file (the same mark and whole size); {@link #WHOLE} when the server sends the file from the start
     * (it changed, or the server knows no parts); {@link #AGAIN}: what is there is of no use, ask once more for all of it.
     */
    static int answer(int status, String contentRange, String etag, long from, Part part) {
        if (status == 200) return WHOLE;
        if (status != 206 || part == null) return AGAIN;
        long[] r = range(contentRange);
        boolean same = r != null && r[0] == from && r[2] == part.size && strong(etag) && etag.equals(part.etag);
        return same ? APPEND : AGAIN;
    }

    private static final Pattern RANGE = Pattern.compile("(?i)\\s*bytes\\s+(\\d{1,15})-(\\d{1,15})/(\\d{1,15})\\s*");

    /** "bytes 100-199/200" → {100, 199, 200}; null when it is not that. */
    static long[] range(String contentRange) {
        Matcher m = contentRange == null ? null : RANGE.matcher(contentRange);
        if (m == null || !m.matches()) return null;
        return new long[]{Long.parseLong(m.group(1)), Long.parseLong(m.group(2)), Long.parseLong(m.group(3))};
    }

    /** A part this old is thrown away: the learner went on without that version. */
    static final long PART_MAX_AGE_MS = 7 * 86_400_000L;

    /** Whether a part of build {@code code}, last written at {@code at}, is still worth its room. */
    static boolean keepPart(int code, long at, int installed, long now) {
        return code > installed && now - at < PART_MAX_AGE_MS;
    }

    /** Broken connections in a row, without a byte in between, before the learner is asked. */
    static final int TRIES = 5;
    /** And at most so many in all: a server that starts from the beginning each time must not use up the data of a phone. */
    static final int TRIES_IN_ALL = 40;
    /** The file begun from its start so often although a part of it was there (a server that knows no parts): given up. */
    static final int ANEW = 3;

    /**
     * Whether a file that Android does not read as an app is a whole APK all the same: then it is made for a newer Android,
     * and downloading it again would not help. Every entry is compared with its checksum.
     */
    static boolean wholeApk(java.io.File f) {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f)) {
            if (z.getEntry("AndroidManifest.xml") == null) return false;
            byte[] buf = new byte[65536];
            for (java.util.Enumeration<? extends java.util.zip.ZipEntry> all = z.entries(); all.hasMoreElements(); ) {
                java.util.zip.ZipEntry e = all.nextElement();
                java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                try (java.io.InputStream in = z.getInputStream(e)) {
                    for (int n; (n = in.read(buf)) > 0; ) crc.update(buf, 0, n);
                }
                if (crc.getValue() != e.getCrc()) return false;
            }
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }

    /** The wait before try {@code n} (1: the first one after a break): 1, 2, 4, 8 seconds. */
    static long waitBefore(int n) {
        return 1000L << Math.min(3, Math.max(0, n - 1));
    }

    // ------------------------------------------------------------------ reporting a problem

    /**
     * The address of a new entry in the repository's list of problems, with the version of the app and of Android filled in
     * and nothing else (no word, no name, no kind of phone); the learner writes the rest and sees all of it before sending.
     */
    static String problemUrl(String repoUrl, String version, int code, String android, int sdk) {
        String body = "What happened?\n\n\nWhat did you do before that?\n\n\n---\nTrilingo " + version + " (build " + code + "), Android "
                + android + " (API " + sdk + ")\n";
        try {
            return repoUrl + "/issues/new?body=" + java.net.URLEncoder.encode(body, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            return repoUrl + "/issues";                    // every Java has UTF-8
        }
    }
}
