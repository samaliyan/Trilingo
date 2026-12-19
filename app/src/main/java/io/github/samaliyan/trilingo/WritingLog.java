package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

/**
 * The writing practice's own data: each task's draft (kept as it is typed, so a turn of the screen or the app
 * closing loses nothing), when it was changed, whether it was checked once (the model text opens after that)
 * and whether it was done. Kept in {@code files/writing.json} and in the backup ("writing"). Pure Java.
 */
final class WritingLog {
    private static final class Entry {
        String draft = "";
        long changed;
        boolean checked, done;
    }

    /** By task id, sorted: the same data always gives the same JSON (a backup that did not change is not written again). */
    private final Map<String, Entry> entries = new TreeMap<>();
    /** Where it is kept; null: only in memory (tests, a backup being read). */
    private final File file;

    WritingLog() {
        this(null);
    }

    /** The log kept in {@code file}; a damaged file is kept aside and the log starts empty. */
    WritingLog(File file) {
        this.file = file;
        if (file == null) return;
        try {
            String text = FileStore.read(file);
            if (text != null && !read(text)) FileStore.keepDamaged(file);
        } catch (IOException | RuntimeException e) {
            FileStore.keepDamaged(file);
        }
    }

    /** Writes the log to its file (atomically; a failure is shown once by FileStore). */
    void save() {
        if (file == null) return;
        FileStore.save(file, toJson());
    }

    private Entry entry(String id) {
        return entries.computeIfAbsent(id, k -> new Entry());
    }

    String draft(String id) {
        Entry e = entries.get(id);
        return e == null ? "" : e.draft;
    }

    void setDraft(String id, String text, long now) {
        Entry e = entry(id);
        e.draft = text == null ? "" : text;
        e.changed = now;
    }

    boolean checked(String id) {
        Entry e = entries.get(id);
        return e != null && e.checked;
    }

    void markChecked(String id, long now) {
        entry(id).checked = true;
    }

    boolean done(String id) {
        Entry e = entries.get(id);
        return e != null && e.done;
    }

    void markDone(String id, long now) {
        entry(id).done = true;
    }

    String toJson() {
        StringBuilder b = new StringBuilder("{\"tasks\":{");
        boolean first = true;
        for (Map.Entry<String, Entry> x : entries.entrySet()) {
            Entry e = x.getValue();
            if (!first) b.append(',');
            first = false;
            b.append(Json.quote(x.getKey())).append(":{\"t\":").append(Json.quote(e.draft))
                    .append(",\"u\":").append(e.changed)
                    .append(",\"c\":").append(e.checked ? 1 : 0)
                    .append(",\"d\":").append(e.done ? 1 : 0).append('}');
        }
        return b.append("}}").toString();
    }

    /** Read from {@link #toJson}; a damaged text gives an empty log (never throws). */
    static WritingLog fromJson(String json) {
        WritingLog l = new WritingLog();
        l.merge(json);
        return l;
    }

    /**
     * Adds another log (a backup): for each task the newer draft stays, and checked / done stay once either has
     * them. Merging the same log twice changes nothing; a damaged one changes nothing.
     */
    void merge(String json) {
        read(json);
    }

    /** Merges {@code json}; false when it cannot be read as a log. */
    private boolean read(String json) {
        Map<String, Object> tasks;
        try {
            tasks = Json.obj(Json.obj(Json.parse(json == null ? "" : json)), "tasks");
        } catch (RuntimeException e) {
            return false;
        }
        if (tasks == null) return false;
        for (Map.Entry<String, Object> x : tasks.entrySet()) {
            Map<String, Object> o = Json.obj(x.getValue());
            if (o == null || x.getKey().isEmpty()) continue;
            String text = Json.str(o, "t");
            long changed = (long) Json.num(o, "u", 0);
            Entry e = entries.get(x.getKey());
            if (e == null) {
                e = new Entry();
                e.changed = Long.MIN_VALUE;
                entries.put(x.getKey(), e);
            }
            if (text != null && changed > e.changed) {
                e.draft = text;
                e.changed = changed;
            } else if (e.changed == Long.MIN_VALUE) {
                e.changed = 0;
            }
            if (Json.num(o, "c", 0) == 1) e.checked = true;
            if (Json.num(o, "d", 0) == 1) e.done = true;
        }
        return true;
    }
}
