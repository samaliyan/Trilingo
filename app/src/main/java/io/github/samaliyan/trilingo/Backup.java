package io.github.samaliyan.trilingo;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The backup file: saved words with their review progress, recent words, settings, the learning plan, grammar
 * progress and the reader's data ({@link Library#toJson}), in one JSON file ("trilingo-backup-2026-11-25.json").
 * Restoring adds to what is on the phone; nothing is deleted. Parts added in later versions are optional keys
 * ("course", "grammar", "reader", "writing"): an older version skips a key it does not know, so {@link #FORMAT} stays 1 and
 * backups go both ways between versions. Pure Java.
 */
final class Backup {
    static final String KIND = "trilingo-backup";
    static final int FORMAT = 1;

    /** Text sizes inside the app ({@link Store#SCALES}); the setting "textScale" is an index into it. */
    static final float[] TEXT_SCALES = {0.9f, 1f, 1.15f, 1.3f};

    /** Text sizes of a story being read ({@link Store#storyTextSize} is an index into it). */
    static final float[] STORY_SIZES = {16, 18, 21, 24};

    private Backup() { }

    /**
     * True when {@code n} is a value the app can use for the number setting {@code key} (a backup that was
     * edited or made by another version could hold "theme" = 3, and Settings would then fail on every open).
     */
    static boolean settingOk(String key, int n) {
        if (key == null) return false;
        switch (key) {
            case "theme": case "widgetTheme": return n >= 0 && n <= 2;
            case "style": return n >= 0 && n <= 2;                              // Store.STYLE_: classic, notebook, three colours
            case "widgetOpens": return n == 0 || n == 1;                       // small window, the app          // phone setting, light, dark
            case "textScale": return n >= 0 && n < TEXT_SCALES.length;
            case "service": return n == Services.GOOGLE || n == Services.MYMEMORY;
            case "notebookSort": return n >= Notebook.SORT_NEWEST && n <= Notebook.SORT_DUE;
            case "reminder": return n >= -1 && n < 24 * 60;                     // minutes after midnight, -1 off
            case "reviewMode": return n >= 0 && n < ReviewModes.COUNT;
            case "storyTextSize": return n >= 0 && n < STORY_SIZES.length;
            case "weekGoal": for (int g : WeekGoal.GOALS) if (g == n) return true; return false;
            case "autoBackup": case "autoBackupMode": return n >= AutoBackup.OFF && n <= AutoBackup.DAILY;
            case "classLektion": return n >= 0 && n <= ClassPlan.MAX_LEKTION;   // My class: 0 none opened yet
            default: return false;
        }
    }

    /** The file's text. {@code notebookJson} and {@code historyJson} are the apps' own JSON. */
    static String create(Map<String, String> settings, String notebookJson, String historyJson, long now, String version) {
        return create(settings, notebookJson, historyJson, null, now, version);
    }

    /** As above, with the learning plan ({@code courseJson}, may be null). */
    static String create(Map<String, String> settings, String notebookJson, String historyJson, String courseJson, long now,
                         String version) {
        return create(settings, notebookJson, historyJson, courseJson, null, now, version);
    }

    /** As above, with the grammar lessons' progress ({@code grammarJson}, may be null). */
    static String create(Map<String, String> settings, String notebookJson, String historyJson, String courseJson,
                         String grammarJson, long now, String version) {
        return create(settings, notebookJson, historyJson, courseJson, grammarJson, null, now, version);
    }

    /** As above, with the reader's data ({@code readerJson}, may be null). */
    static String create(Map<String, String> settings, String notebookJson, String historyJson, String courseJson,
                         String grammarJson, String readerJson, long now, String version) {
        return create(settings, notebookJson, historyJson, courseJson, grammarJson, readerJson, null, now, version);
    }

    /** As above, with the writing practice's drafts ({@code writingJson}, {@link WritingLog}; may be null). */
    static String create(Map<String, String> settings, String notebookJson, String historyJson, String courseJson,
                         String grammarJson, String readerJson, String writingJson, long now, String version) {
        return create(settings, notebookJson, historyJson, courseJson, grammarJson, readerJson, writingJson, null, now, version);
    }

    /** As above, with the cards of My class ({@code classJson}, {@link ClassWords}; may be null). */
    static String create(Map<String, String> settings, String notebookJson, String historyJson, String courseJson,
                         String grammarJson, String readerJson, String writingJson, String classJson, long now, String version) {
        StringBuilder b = new StringBuilder();
        b.append("{\"kind\":").append(Json.quote(KIND))
                .append(",\"format\":").append(FORMAT)
                .append(",\"app\":").append(Json.quote(version == null ? "" : version))
                .append(",\"created\":").append(now)
                .append(",\"settings\":{");
        boolean first = true;
        for (Map.Entry<String, String> e : settings.entrySet()) {
            if (!first) b.append(',');
            first = false;
            b.append(Json.quote(e.getKey())).append(':').append(Json.quote(e.getValue()));
        }
        b.append("},\n\"notebook\":").append(notebookJson == null ? "{}" : notebookJson)
                .append(",\n\"history\":").append(historyJson == null ? "[]" : historyJson);
        if (courseJson != null) b.append(",\n\"course\":").append(courseJson);
        if (grammarJson != null) b.append(",\n\"grammar\":").append(grammarJson);
        if (readerJson != null) b.append(",\n\"reader\":").append(readerJson);
        if (writingJson != null) b.append(",\n\"writing\":").append(writingJson);
        if (classJson != null) b.append(",\n\"classWords\":").append(classJson);
        b.append("}\n");
        return b.toString();
    }

    /** A read backup. */
    static final class Contents {
        final long created;
        final Map<String, String> settings = new TreeMap<>();
        final String notebookJson;
        final List<Object> history;
        final int savedWords;
        /** The learning plan, or null (a backup of an older version has none). */
        String courseJson;
        /** The grammar lessons' progress, or null (a backup of an older version has none). */
        String grammarJson;
        /** The reader's known words and texts ({@link Library#merge}), or null (none in a backup before 1.75). */
        String readerJson;
        /** The writing practice's drafts ({@link WritingLog#merge}), or null (none in a backup before 1.78). */
        String writingJson;
        /** The cards of My class, or null (in a backup before 2.20 they are among the saved words). */
        String classJson;
        /** The version of the app that made it ("2.07"), or "". */
        String app = "";
        /** Read without the texts of the reader, as the phone had no memory for them ({@link #withoutTexts}). */
        boolean textsLeft;

        Contents(long created, String notebookJson, List<Object> history, int savedWords) {
            this.created = created;
            this.notebookJson = notebookJson;
            this.history = history;
            this.savedWords = savedWords;
        }
    }

    /** The grammar lessons read, from the settings of a backup ("readLessons"); empty when there are none. */
    static List<String> readLessons(Contents c) {
        List<String> out = new java.util.ArrayList<>();
        String v = c.settings.get("readLessons");
        if (v == null || !v.startsWith("S:")) return out;
        try {
            List<Object> a = Json.arr(Json.parse(v.substring(2)));
            if (a != null) for (Object o : a) if (o instanceof String) out.add((String) o);
        } catch (RuntimeException ignored) {
            // a damaged value: none
        }
        return out;
    }

    /** A backup made by a newer version of the app (a format this one does not know): not "not a backup". */
    static final class NewerVersion extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        NewerVersion() {
            super("made by a newer version");
        }
    }

    /** A Trilingo backup that is empty or cut off (a copy or a sync that broke off): not "not a backup". */
    static final class Damaged extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        Damaged(Throwable cause) {
            super("damaged or incomplete", cause);
        }
    }

    /** How the file begins ({@link #create}). */
    private static final String HEAD = "{\"kind\":\"" + KIND + "\"";

    /**
     * Whether a text that cannot be read was a backup of this app: it begins as one, or is so short that only the
     * beginning is left (nothing at all: the empty file a failed copy leaves; trim() takes a file of zeros too).
     */
    private static boolean begun(String t) {
        String s = t.length() > 200 ? t.substring(0, 200) : t;
        s = s.replaceAll("\\s+", "");                       // written anew by an editor, with spaces and lines
        return s.startsWith(HEAD) || HEAD.startsWith(s);
    }

    /** The largest backup file read (30 MB): a bigger file is not read into memory. */
    static final int MAX_BYTES = 30 * 1024 * 1024;

    /** A backup file larger than {@link #MAX_BYTES}, or one that did not fit in memory. */
    static final class TooBig extends java.io.IOException {
        private static final long serialVersionUID = 1L;
        final boolean memory;

        TooBig(boolean memory) {
            super(memory ? "too big for memory" : "too big");
            this.memory = memory;
        }
    }

    /** Why a backup could not be restored, to say so ({@link #problem}). */
    static final int NOT_BACKUP = 0, NEWER = 1, TOO_BIG = 2, NO_MEMORY = 3, UNREADABLE = 4, DAMAGED = 5;

    /**
     * What went wrong reading a backup, from the error: a newer version's backup, a file too big (or not fitting
     * in memory), a file that could not be opened or read (a cloud file while offline), a backup that is empty or cut
     * off (an older one may be whole), else not a backup.
     */
    static int problem(Throwable e) {
        if (e instanceof NewerVersion) return NEWER;
        if (e instanceof Damaged) return DAMAGED;
        if (e instanceof TooBig) return ((TooBig) e).memory ? NO_MEMORY : TOO_BIG;
        if (e instanceof OutOfMemoryError) return NO_MEMORY;
        if (e instanceof java.io.IOException || e instanceof SecurityException) return UNREADABLE;
        return NOT_BACKUP;
    }

    /**
     * Whether version {@code a} ("2.10") is newer than {@code b} ("2.09"), number by number; false when one of them is not
     * known. A backup of a newer version with the same format is read without the parts this version does not know: said
     * before it is restored.
     */
    static boolean newer(String a, String b) {
        if (a == null || b == null || !a.matches("\\d+(\\.\\d+)*") || !b.matches("\\d+(\\.\\d+)*")) return false;
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            java.math.BigInteger p = new java.math.BigInteger(i < x.length ? x[i] : "0"), q = new java.math.BigInteger(i < y.length ? y[i] : "0");
            if (!p.equals(q)) return p.compareTo(q) > 0;
        }
        return false;
    }

    /**
     * A backup's text without the bodies of the reader's texts (each is ""), read piece by piece, so that not even the text
     * as a whole has to fit in memory: on a phone with too little of it the words and the progress come back all the same.
     * The rest is copied as it is, also the reader's known words and the texts' titles.
     */
    static String withoutTexts(java.io.Reader in) throws java.io.IOException {
        StringBuilder out = new StringBuilder();
        StringBuilder last = new StringBuilder();           // the string being read, or the last one, up to 40 letters
        String top = "", key = "";                          // the key at the top, and the last key anywhere
        int depth = 0;
        boolean string = false, escaped = false, value = false, skip = false;
        char[] buf = new char[8192];
        for (int n; (n = in.read(buf)) > 0; ) for (int i = 0; i < n; i++) {
            char c = buf[i];
            if (string) {
                boolean end = c == '"' && !escaped;
                escaped = c == '\\' && !escaped;
                if (end) {
                    string = skip = false;
                } else {
                    if (last.length() < 40) last.append(c);
                    if (skip) continue;
                }
            } else if (c == '"') {
                string = true;
                last.setLength(0);
                skip = value && top.equals("reader") && key.equals("body");
            } else if (c == ':') {
                key = last.toString();
                if (depth == 1) top = key;
                value = true;
            } else if (c == '{' || c == '[') {
                depth++;
                value = false;
            } else if (c == '}' || c == ']') {
                depth--;
                value = false;
            } else if (c == ',') {
                value = false;
            }
            out.append(c);
        }
        return out.toString();
    }

    /**
     * Reads a backup file; throws IllegalArgumentException when it is not one, {@link Damaged} when it was one and is empty
     * or cut off, NewerVersion when newer.
     */
    static Contents read(String text) {
        String t = text == null ? "" : text.trim();
        if (t.startsWith("\uFEFF")) t = t.substring(1).trim();      // saved by an editor that adds a BOM
        Map<String, Object> m;
        try {
            m = Json.obj(Json.parse(t));
        } catch (RuntimeException e) {
            if (begun(t)) throw new Damaged(e);
            throw e;
        }
        if (m == null || !KIND.equals(Json.str(m, "kind"))) throw new IllegalArgumentException("not a Trilingo backup");
        if (Json.num(m, "format", 0) > FORMAT) throw new NewerVersion();
        Map<String, Object> nb = Json.obj(m.get("notebook"));
        Map<String, Object> cls = Json.obj(m.get("classWords"));
        java.util.Set<String> savedWords = new java.util.HashSet<>();        // a word that is in both counts once
        int saved = 0;
        for (Map<String, Object> x : java.util.Arrays.asList(nb, cls)) {
            List<Object> cards = x == null ? null : Json.arr(x, "cards");
            if (cards != null) for (Object o : cards) {
                Map<String, Object> y = Json.obj(o);
                if (Json.num(y, "s", 0) == 1 && savedWords.add(Json.str(y, "l") + "|" + Json.str(y, "w"))) saved++;
            }
        }
        List<Object> history = Json.arr(m, "history");
        Contents c = new Contents((long) Json.num(m, "created", 0), nb == null ? "{}" : Json.write(nb), history, saved);
        if (Json.str(m, "app") != null) c.app = Json.str(m, "app");
        Map<String, Object> course = Json.obj(m.get("course"));
        if (course != null) c.courseJson = Json.write(course);
        Map<String, Object> grammar = Json.obj(m.get("grammar"));
        if (grammar != null) c.grammarJson = Json.write(grammar);
        Map<String, Object> reader = Json.obj(m.get("reader"));
        if (reader != null) c.readerJson = Json.write(reader);
        Map<String, Object> writing = Json.obj(m.get("writing"));
        if (writing != null) c.writingJson = Json.write(writing);
        if (cls != null) c.classJson = Json.write(cls);
        Map<String, Object> s = Json.obj(m.get("settings"));
        if (s != null) for (Map.Entry<String, Object> e : s.entrySet()) if (e.getValue() instanceof String) c.settings.put(e.getKey(), (String) e.getValue());
        return c;
    }
}
