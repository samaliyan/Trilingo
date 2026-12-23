package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the learner is in each story: the sentence reached, the questions answered right, whether it was read
 * to the end, and when it was last read (for "Continue reading" and the list's progress bars). Kept as text,
 * one story a line: {@code key<TAB>sentence<TAB>right<TAB>questions<TAB>done (1/0)<TAB>time<TAB>answers<TAB>rounds}, the
 * answers chosen so far (a story in parts is often read in more than one sitting) as {@code 0,-1,2} (-1 not answered),
 * and how often all its questions were answered (missing before 2.10: once, when there is a result). Pure Java.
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
        /** The answers chosen so far in this reading ("" none). */
        final String answers;
        /** How often all its questions were answered: the answers stand in another order each time ({@link Stories#order}). */
        final int rounds;

        Entry(String key, int sentence, int right, int questions, boolean done, long time) {
            this(key, sentence, right, questions, done, time, "");
        }

        Entry(String key, int sentence, int right, int questions, boolean done, long time, String answers) {
            this(key, sentence, right, questions, done, time, answers, questions > 0 ? 1 : 0);
        }

        Entry(String key, int sentence, int right, int questions, boolean done, long time, String answers, int rounds) {
            this.key = key;
            this.sentence = Math.max(0, sentence);
            this.questions = Math.max(0, questions);
            this.right = Math.max(0, Math.min(right, this.questions));
            this.done = done;
            this.time = time;
            this.answers = answers == null || !answers.matches("-?\\d+(,-?\\d+)*") ? "" : answers;
            this.rounds = Math.max(this.questions > 0 ? 1 : 0, rounds);
        }

        /** The answers chosen so far for a story of {@code questions} questions (-1 not answered), or null. */
        int[] answers(int questions) {
            if (answers.isEmpty()) return null;
            String[] c = answers.split(",");
            if (c.length != questions) return null;
            int[] out = new int[questions];
            try {
                for (int i = 0; i < questions; i++) out[i] = Integer.parseInt(c[i]);
            } catch (NumberFormatException e) {
                return null;
            }
            return out;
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
                        "1".equals(c[4]), Long.parseLong(c[5]), c.length > 6 ? c[6] : "", c.length > 7 && c[7].matches("\\d{1,6}") ? Integer.parseInt(c[7]) : 0));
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
                    .append('\t').append(e.questions).append('\t').append(e.done ? '1' : '0').append('\t').append(e.time).append('\t').append(e.answers)
                    .append('\t').append(e.rounds);
        }
        return b.toString();
    }

    /** The key a story is kept under: with its language, as the same title may be a German and an English story. */
    static String key(Lang l, Stories.Story s) {
        return l.code + ":" + s.key();
    }

    /** Whether the story was read to its end: here, or in the texts read ({@link Store#storiesRead}, older than this record). */
    boolean read(Lang l, Stories.Story s, java.util.Set<String> read) {
        Entry e = entries.get(key(l, s));
        return e != null && e.done || read.contains(key(l, s));
    }

    /** The story's progress, or null when it was never opened. */
    Entry get(String key) {
        return entries.get(key);
    }

    /** The sentence reached when it was noted after {@code time}, else -1: heard with the screen off, after the screen was saved. */
    int since(String key, long time) {
        Entry e = entries.get(key);
        return e == null || e.time <= time ? -1 : e.sentence;
    }

    /** The learner reached sentence {@code sentence} of the story (it does not go back once read to the end). */
    void reached(String key, int sentence, long now) {
        Entry e = entries.get(key);
        put(e == null ? new Entry(key, sentence, 0, 0, false, now)
                : new Entry(key, sentence, e.right, e.questions, e.done, now, e.answers, e.rounds));
    }

    /** The answers chosen so far in this reading of the story (kept until it is finished). */
    void answered(String key, int sentence, int[] answers, long now) {
        Entry e = entries.get(key);
        StringBuilder b = new StringBuilder();
        for (int a : answers) b.append(b.length() > 0 ? "," : "").append(a);
        put(e == null ? new Entry(key, sentence, 0, 0, false, now, b.toString())
                : new Entry(key, sentence, e.right, e.questions, e.done, now, b.toString(), e.rounds));
    }

    /**
     * These and {@code other}'s entries (a backup restored on a phone in use): the place in a story is the newer
     * one's, but a story finished on either stays finished, with the better result (read on one phone with 4 of 5
     * right, only opened again on the other a day later: finished, 4 of 5).
     */
    StoryProgress merge(StoryProgress other) {
        for (Entry e : other.entries.values()) {
            Entry mine = entries.get(e.key);
            if (mine == null) {
                put(e);
                continue;
            }
            Entry newer = e.time > mine.time ? e : mine, older = newer == e ? mine : e;
            Entry score = better(older, newer) ? older : newer;
            put(new Entry(e.key, newer.sentence, score.right, score.questions, newer.done || older.done, newer.time, newer.answers,
                    Math.max(e.rounds, mine.rounds)));
        }
        return this;
    }

    /** Whether the result of {@code a} is better than {@code b}'s: more of the questions right (no result is the worst). */
    private static boolean better(Entry a, Entry b) {
        if (a.questions == 0) return false;
        return b.questions == 0 || (long) a.right * b.questions > (long) b.right * a.questions;
    }

    /** All questions answered, {@code right} of {@code questions} right (the latest round counts): read to the end. */
    void finished(String key, int right, int questions, long now) {
        Entry e = entries.get(key);
        put(new Entry(key, 0, right, questions, true, now, "", (e == null ? 0 : e.rounds) + (questions > 0 ? 1 : 0)));
    }

    /** The last sentence was reached: the story is read. Its questions stay open, those answered stay answered. */
    void readToEnd(String key, long now) {
        Entry e = entries.get(key);
        put(e == null ? new Entry(key, 0, 0, 0, true, now) : new Entry(key, 0, e.right, e.questions, true, now, e.answers, e.rounds));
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
