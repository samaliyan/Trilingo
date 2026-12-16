package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the learner is in each story: the sentence reached, the questions answered right, whether it was read
 * to the end, and when it was last read (for "Continue reading" and the list's progress bars). Kept as text,
 * one story a line: {@code key<TAB>sentence<TAB>right<TAB>questions<TAB>done (1/0)<TAB>time}. Pure Java.
 */
final class StoryProgress {
    /** Stories remembered at most (the oldest are left out). */
    static final int MAX = 300;

    static final class Entry {
        final String key;
        /** The index of the sentence reached (0 first). */
        final int sentence;
        /** Questions answered right, of {@code questions}, the last time all were answered (0 of 0: not yet). */
        final int right, questions;
        final boolean done;
        final long time;

        Entry(String key, int sentence, int right, int questions, boolean done, long time) {
            this.key = key;
            this.sentence = Math.max(0, sentence);
            this.questions = Math.max(0, questions);
            this.right = Math.max(0, Math.min(right, this.questions));
            this.done = done;
            this.time = time;
        }

        /** How far into a story of {@code lines} sentences, 0 to 100 (100 once read to the end). */
        int percent(int lines) {
            if (done) return 100;
            if (lines <= 0) return 0;
            return Math.max(0, Math.min(99, Math.round(100f * sentence / lines)));
        }
    }

    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();

    StoryProgress() {
    }

    /** Read from the text {@link #write} made; damaged lines are left out. */
    static StoryProgress read(String text) {
        StoryProgress p = new StoryProgress();
        if (text == null) return p;
        for (String l : text.split("\n")) {
            String[] c = l.split("\t", -1);
            if (c.length < 6 || c[0].isEmpty()) continue;
            try {
                p.entries.put(c[0], new Entry(c[0], Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3]),
                        "1".equals(c[4]), Long.parseLong(c[5])));
            } catch (NumberFormatException ignored) {
                // a damaged line
            }
        }
        return p;
    }

    String write() {
        StringBuilder b = new StringBuilder();
        for (Entry e : entries.values()) {
            if (b.length() > 0) b.append('\n');
            b.append(e.key.replace('\t', ' ').replace('\n', ' ')).append('\t').append(e.sentence).append('\t').append(e.right)
                    .append('\t').append(e.questions).append('\t').append(e.done ? '1' : '0').append('\t').append(e.time);
        }
        return b.toString();
    }

    /** The story's progress, or null when it was never opened. */
    Entry get(String key) {
        return entries.get(key);
    }

    /** The learner reached sentence {@code sentence} of the story (it does not go back once read to the end). */
    void reached(String key, int sentence, long now) {
        Entry e = entries.get(key);
        put(e == null ? new Entry(key, sentence, 0, 0, false, now) : new Entry(key, sentence, e.right, e.questions, e.done, now));
    }

    /** Read to the end, with {@code right} of {@code questions} answered right (the latest round counts). */
    void finished(String key, int right, int questions, long now) {
        put(new Entry(key, 0, right, questions, true, now));
    }

    private void put(Entry e) {
        entries.remove(e.key);
        entries.put(e.key, e);
        while (entries.size() > MAX) {
            String oldest = null;
            long t = Long.MAX_VALUE;
            for (Entry x : entries.values()) if (x.time < t) {
                t = x.time;
                oldest = x.key;
            }
            entries.remove(oldest);
        }
    }

    /**
     * The story to continue: the one read last that is not finished and was read past its start, or null.
     * {@code known} says which keys are stories still in the app.
     */
    Entry toContinue(java.util.function.Predicate<String> known) {
        Entry best = null;
        for (Entry e : entries.values())
            if (!e.done && e.sentence > 0 && known.test(e.key) && (best == null || e.time >= best.time)) best = e;
        return best;
    }

    /** All entries, the most recent first. */
    List<Entry> recent() {
        List<Entry> out = new ArrayList<>(entries.values());
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    Map<String, Entry> all() {
        return Collections.unmodifiableMap(entries);
    }
}
