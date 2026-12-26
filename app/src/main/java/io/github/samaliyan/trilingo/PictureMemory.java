package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which picture a word gets, remembered across app runs: per key ("lang|word") the picture's address and who it
 * is by, or that the word has none, with when that was found. With it a word seen before needs no new picture
 * searches (the search answers are mostly not kept by the HTTP cache): only its picture file is fetched.
 * <p>
 * At most {@link #MAX} words, the least recently used going first; "none" is believed for {@link #NONE_AGE}
 * (a word may get a picture later), a found picture for {@link #FOUND_AGE}. Kept as text, one word per line
 * ({@link #write}, {@link #read}): key, address ("" for none), source, time and (when it has one) caption,
 * tab-separated, tabs, line breaks and backslashes escaped; at most {@link #MAX_BYTES} bytes; broken lines are left out. Not thread-safe: the app
 * uses one on the main thread, and copies ({@link #copy}) to write elsewhere.
 */
final class PictureMemory {
    static final int MAX = 2000;
    static final long DAY = 24L * 60 * 60 * 1000;
    /** How long "this word has no picture" is believed before the word is looked for again. */
    static final long NONE_AGE = 30 * DAY;
    /** How long a found picture's address is used before the word is looked for again. */
    static final long FOUND_AGE = 180 * DAY;
    /** As {@link #FOUND_AGE} for a picture found while some source did not answer: a better one may be found soon. */
    static final long PARTIAL_AGE = 3 * DAY;
    /** The most the text of {@link #write} takes (UTF-8); the least recently used words are left out first. */
    static final int MAX_BYTES = 512 * 1024;
    /** Longest key, address and source kept (characters); a longer one is not remembered. */
    static final int MAX_KEY = 200, MAX_ADDRESS = 2000, MAX_SOURCE = 200;
    /** A longer caption is cut (two lines of it are shown). */
    static final int MAX_CAPTION = 300;
    /** The first line of the text: another (a later format) is not read. */
    static final String HEADER = "trilingo-pictures\t1";

    /**
     * Whether a picture download that failed with {@code error} (an IOException's message) means its address
     * gives no picture (the server answered: a 4xx other than 429, not a picture, too big), rather than that
     * there was no internet or the server was busy. Such a "none" may still be the server's passing trouble (a
     * picture blocked for a while, a broken answer): the app believes it for the rest of its run only, and does
     * not write it into the kept words; only a search that found nothing is kept as none.
     */
    static boolean noPictureThere(String error) {
        String m = String.valueOf(error);
        boolean gone = m.startsWith("HTTP 4") && !m.startsWith("HTTP 429");   // 429: too many asks, later
        return gone || m.equals("not a picture") || m.equals("too big");
    }

    /** What is remembered of one word. */
    static final class Entry {
        /** The picture's address; "" when the word has none. */
        final String address;
        final String source;
        /** What the picture shows, "" when that is not said. */
        final String caption;
        /** When it was found (ms since 1970). */
        final long savedAt;

        Entry(String address, String source, String caption, long savedAt) {
            this.address = address;
            this.source = source;
            this.caption = caption;
            this.savedAt = savedAt;
        }

        boolean none() {
            return address.isEmpty();
        }
    }

    /**
     * The key of a word on the meaning page: its picture follows the meaning chosen ({@code sense}, "" for none) and
     * the {@code translation} shown (Bank as "bank", not as "bench"). Four parts; a review card's key has two.
     */
    static String pageKey(Lang lang, String word, String sense, String translation) {
        return lang.code + "|" + part(word) + "|" + part(sense) + "|" + part(translation);
    }

    private static String part(String s) {
        return s == null ? "" : s.replace('|', ' ');
    }

    /** The word of a key, a meaning page's ({@link #pageKey}) or a review card's ("de|Haus"). */
    static String wordOf(String key) {
        String[] p = key.split("\\|", -1);
        return p.length == 4 ? p[1] : key.substring(key.indexOf('|') + 1);
    }

    private final int max;
    private final LinkedHashMap<String, Entry> map;

    PictureMemory() {
        this(MAX);
    }

    PictureMemory(int max) {
        this.max = Math.max(1, max);
        int most = this.max;
        map = new LinkedHashMap<String, Entry>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override protected boolean removeEldestEntry(Map.Entry<String, PictureMemory.Entry> eldest) {
                return size() > most;
            }
        };
    }

    int size() {
        return map.size();
    }

    /** What is remembered for {@code key} at {@code now} (it becomes the most recently used); null: nothing or too old. */
    Entry get(String key, long now) {
        Entry e = map.get(key);
        if (e == null) return null;
        if (expired(e, now)) {
            map.remove(key);
            return null;
        }
        return e;
    }

    /**
     * Remembers {@code address} ("" or null: none) by {@code source} for {@code key}, found at {@code now}.
     * False (nothing changed) for an empty key or one, an address or a source too long to keep.
     */
    boolean put(String key, String address, String source, long now) {
        return put(key, address, source, "", now);
    }

    /** As above, with the picture's {@code caption} (cut to {@link #MAX_CAPTION}). */
    boolean put(String key, String address, String source, String caption, long now) {
        String c = caption == null ? "" : caption;
        if (c.length() > MAX_CAPTION) c = c.substring(0, c.offsetByCodePoints(0, c.codePointCount(0, MAX_CAPTION) - 1)) + "…";
        String a = address == null ? "" : address;
        String s = source == null ? "" : source;
        if (key == null || key.isEmpty() || key.length() > MAX_KEY || a.length() > MAX_ADDRESS || s.length() > MAX_SOURCE) return false;
        map.put(key, new Entry(a, s, c, now));
        return true;
    }

    /** As above, for a picture found while a source did not answer: it is believed for {@link #PARTIAL_AGE} only. */
    boolean putPartial(String key, String address, String source, String caption, long now) {
        return put(key, address, source, caption, now - FOUND_AGE + PARTIAL_AGE);
    }

    void remove(String key) {
        map.remove(key);
    }

    void clear() {
        map.clear();
    }

    /** A copy (the entries themselves do not change), in the same order. */
    PictureMemory copy() {
        PictureMemory c = new PictureMemory(max);
        c.map.putAll(map);
        return c;
    }

    /** As above, only the words {@code keep} says yes to (each as its key, "de|Haus"). */
    PictureMemory copy(java.util.function.Predicate<String> keep) {
        PictureMemory c = copy();
        c.map.keySet().removeIf(k -> !keep.test(k));
        return c;
    }

    /**
     * Takes in {@code older} (read from the file) as less recently used than everything here: what was found
     * in this app run already wins over the file.
     */
    void addOlder(PictureMemory older) {
        List<Map.Entry<String, Entry>> mine = new ArrayList<>(map.entrySet());
        map.clear();
        map.putAll(older.map);
        for (Map.Entry<String, Entry> e : mine) map.put(e.getKey(), e.getValue());
    }

    /** Whether {@code e} is too old at {@code now}; one from more than a day in the future (the clock was moved) too. */
    static boolean expired(Entry e, long now) {
        long age = now - e.savedAt;
        if (age < -DAY) return true;
        return age > (e.none() ? NONE_AGE : FOUND_AGE);
    }

    /**
     * The text to keep: the header, then one line per word still fresh at {@code now}, least recently used
     * first; when all would take more than {@link #MAX_BYTES} bytes, the least recently used are left out.
     */
    String write(long now) {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, Entry> me : map.entrySet()) {
            Entry e = me.getValue();
            if (expired(e, now)) continue;
            lines.add(escape(me.getKey()) + "\t" + escape(e.address) + "\t" + escape(e.source) + "\t" + e.savedAt
                    + (e.caption.isEmpty() ? "" : "\t" + escape(e.caption)));
        }
        int bytes = utf8Length(HEADER) + 1;
        int from = lines.size();
        while (from > 0) {
            int n = utf8Length(lines.get(from - 1)) + 1;
            if (bytes + n > MAX_BYTES) break;
            bytes += n;
            from--;
        }
        StringBuilder b = new StringBuilder(bytes);
        b.append(HEADER).append('\n');
        for (int i = from; i < lines.size(); i++) b.append(lines.get(i)).append('\n');
        return b.toString();
    }

    /**
     * The words in {@code text} (as {@link #write} gives it) still fresh at {@code now}, in the same order. A text
     * without the header gives none; a broken line (wrong number of fields, a bad time or escape, an empty key)
     * is left out.
     */
    static PictureMemory read(String text, long now) {
        PictureMemory m = new PictureMemory();
        if (text == null) return m;
        String[] lines = text.split("\n", -1);
        if (lines.length == 0 || !lines[0].replace("\r", "").equals(HEADER)) return m;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            if (line.isEmpty()) continue;
            String[] f = line.split("\t", -1);
            if (f.length != 4 && f.length != 5) continue;
            String key = unescape(f[0]), address = unescape(f[1]), source = unescape(f[2]);
            String caption = f.length == 5 ? unescape(f[4]) : "";
            if (key == null || address == null || source == null || caption == null) continue;
            long at;
            try {
                at = Long.parseLong(f[3]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (at <= 0 || expired(new Entry(address, source, caption, at), now)) continue;
            m.put(key, address, source, caption, at);
        }
        return m;
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': b.append("\\\\"); break;
                case '\t': b.append("\\t"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    /** The text {@link #escape} was given; null for a broken escape. */
    static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\') {
                b.append(c);
                continue;
            }
            if (++i >= s.length()) return null;
            switch (s.charAt(i)) {
                case '\\': b.append('\\'); break;
                case 't': b.append('\t'); break;
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                default: return null;
            }
        }
        return b.toString();
    }

    private static int utf8Length(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }
}
