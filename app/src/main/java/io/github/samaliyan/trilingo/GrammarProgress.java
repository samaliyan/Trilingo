package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How far the learner is in each grammar lesson: the card to continue at, done, the best result, when it was
 * finished and when it comes back for review (after 1, 3, 7 and 21 days; a review is the lesson's questions
 * again). Also the lesson that "Check a sentence" suggests after a mistake. Kept in a file (grammar.json),
 * included in the backup. Pure Java.
 */
final class GrammarProgress {
    static final long DAY = 24L * 60 * 60 * 1000;
    /** Days until the next review, after the lesson (stage 0) and after each good review. */
    static final int[] REVIEW_DAYS = {1, 3, 7, 21};
    /** A suggestion from "Check a sentence" is shown for this long. */
    static final long SUGGEST_FOR = 14 * DAY;

    static final class State {
        /** The card to continue at, and how many cards the lesson had then. */
        int pos, cards;
        /** Answers of the current run, one character per question: '1' right, '0' wrong, '-' not yet. */
        String answers = "";
        boolean done;
        /** Best result: right answers of {@code of} questions (-1: done before results were kept). */
        int best = -1, of;
        /** When it was first finished, last opened, last reviewed; when it is due again (0: no review planned). */
        long completed, opened, reviewed, next;
        /** Reviews passed (index into {@link #REVIEW_DAYS}). */
        int stage;
        /** The seed the run's questions were made with, so the same questions come back with their answers. */
        long seed;

        int right() {
            int n = 0;
            for (int i = 0; i < answers.length(); i++) if (answers.charAt(i) == '1') n++;
            return n;
        }

        /** At a card after the first, before the last (a lesson done before may be gone through again). */
        boolean midway() {
            return pos > 0 && pos < cards - 1;
        }

        /** Started and not finished yet: not done, at a card after the first, before the last. */
        boolean inProgress() {
            return !done && midway();
        }

        /** How far it got: higher is further (for merging two copies). */
        long rank() {
            return (done ? 1L << 40 : 0) + ((long) stage << 32) + ((long) Math.max(0, best) << 16) + pos;
        }
    }

    private final Map<String, State> lessons = new LinkedHashMap<>();
    private final File file;
    private boolean migrated;
    String suggestId;
    int suggestCount;
    long suggestAt;

    GrammarProgress(File file) {
        this.file = file;
        if (file == null) return;
        try {
            String text = FileStore.read(file);
            if (text != null) read(text);
        } catch (IOException | RuntimeException e) {
            FileStore.keepDamaged(file);    // a broken file starts again, kept aside first
        }
    }

    State get(String id) {
        return lessons.get(id);
    }

    State state(String id) {
        return lessons.computeIfAbsent(id, k -> new State());
    }

    boolean done(String id) {
        State s = lessons.get(id);
        return s != null && s.done;
    }

    /** Done and its review day has come. */
    boolean due(String id, long now) {
        State s = lessons.get(id);
        return s != null && s.done && s.next > 0 && now >= s.next;
    }

    /** Stars of the best result (0: none yet). */
    int stars(String id) {
        State s = lessons.get(id);
        return s == null || !s.done ? 0 : LessonCards.stars(s.best, s.of);
    }

    /** The lessons read before this version count as done (once; they get no review date). */
    void migrate(Set<String> read, long now) {
        if (migrated) return;
        migrated = true;
        markRead(read, now);
    }

    /** Lessons read in an earlier version (from an older backup) count as done; without a review date. */
    void markRead(java.util.Collection<String> read, long now) {
        for (String id : read) {
            State s = state(id);
            if (!s.done) {
                s.done = true;
                s.completed = now;
            }
        }
        save();
    }

    /** The lesson was opened. Clears the suggestion for it. */
    void opened(String id, long now) {
        state(id).opened = now;
        if (id.equals(suggestId)) suggestId = null;
        save();
    }

    /** At card {@code pos} of {@code cards}, with the answers so far. */
    void at(String id, int pos, int cards, String answers) {
        State s = state(id);
        at(id, pos, cards, answers, s.seed);
    }

    /** At card {@code pos} of {@code cards}, with the answers so far to the questions made with {@code seed}. */
    void at(String id, int pos, int cards, String answers, long seed) {
        State s = state(id);
        s.pos = pos;
        s.cards = cards;
        s.answers = answers == null ? "" : answers;
        s.seed = seed;
        save();
    }

    /**
     * The lesson's last card was reached with {@code right} of {@code of} answers right. The first time it
     * becomes done and comes back tomorrow; a review (or the lesson again once due) moves the next review
     * further when at least half was right, else it comes back after the same time. Without questions
     * ({@code of} 0) nothing is scored: the review stage stays and the best result is kept.
     */
    void finish(String id, int right, int of, long now) {
        State s = state(id);
        boolean review = s.done && s.next > 0 && now >= s.next;
        if (!s.done) {
            s.done = true;
            s.completed = now;
            s.stage = 0;
            s.next = now + REVIEW_DAYS[0] * DAY;
        } else if (review) {
            s.reviewed = now;
            if (of > 0 && right * 2 >= of) s.stage++;
            s.next = s.stage >= REVIEW_DAYS.length ? 0 : now + REVIEW_DAYS[s.stage] * DAY;
        } else if (s.next == 0 && s.stage < REVIEW_DAYS.length) {
            s.next = now + REVIEW_DAYS[s.stage] * DAY;     // read in an earlier version, now done here: reviews start
        }
        if (of > 0 && (s.best < 0 || s.of <= 0 || right * s.of > s.best * of)) {
            s.best = right;
            s.of = of;
        }
        s.pos = 0;
        s.answers = "";
        s.seed = 0;
        save();
    }

    /**
     * The lesson to continue: the one opened last that is still in progress (not done), or else the first
     * lesson not done (in the order given). Null when all are done: a done lesson is never "continued", it
     * comes back as a review when it is due.
     */
    String continueId(List<Grammar.Lesson> ordered) {
        String best = null;
        long at = -1;
        for (Grammar.Lesson l : ordered) {
            State s = lessons.get(l.id);
            if (s != null && s.inProgress() && s.opened > at) {
                best = l.id;
                at = s.opened;
            }
        }
        if (best != null) return best;
        for (Grammar.Lesson l : ordered) if (!done(l.id)) return l.id;
        return null;
    }

    /** "Check a sentence" found a mistake that this lesson explains. */
    void suggest(String id, long now) {
        suggest(id, null, now);
    }

    /** Mistakes counted for the suggestion (so checking the same sentence again does not count them twice). */
    private final Set<String> suggestKeys = new java.util.LinkedHashSet<>();
    /** At most this many mistakes are remembered. */
    static final int KEYS = 50;

    /**
     * "Check a sentence" found a mistake that this lesson explains; {@code key} names the mistake (the sentence,
     * the rule and where it is): the same mistake found again is not counted again.
     */
    void suggest(String id, String key, long now) {
        if (id == null) return;
        boolean same = id.equals(suggestId);
        if (!same) suggestKeys.clear();
        if (same && key != null && suggestKeys.contains(key)) {
            suggestAt = now;
            save();
            return;
        }
        if (key != null) {
            suggestKeys.add(key);
            while (suggestKeys.size() > KEYS) {
                java.util.Iterator<String> it = suggestKeys.iterator();
                it.next();
                it.remove();
            }
        }
        suggestCount = same ? suggestCount + 1 : 1;
        suggestId = id;
        suggestAt = now;
        save();
    }

    /** The suggested lesson, or null (none, or older than two weeks). */
    String suggestion(long now) {
        return suggestId != null && now - suggestAt < SUGGEST_FOR ? suggestId : null;
    }

    void dropSuggestion() {
        suggestId = null;
        save();
    }

    // ------------------------------------------------------------------ the file

    void save() {
        if (file == null) return;
        FileStore.save(file, toJson());           // a failure is remembered and shown once
    }

    String toJson() {
        StringBuilder b = new StringBuilder("{\"v\":1,\"migrated\":").append(migrated);
        if (suggestId != null) b.append(",\"suggest\":{\"id\":").append(Json.quote(suggestId))
                .append(",\"n\":").append(suggestCount).append(",\"t\":").append(suggestAt)
                .append(",\"k\":").append(Json.quote(String.join("\n", suggestKeys))).append('}');
        b.append(",\"lessons\":{");
        boolean first = true;
        for (Map.Entry<String, State> e : lessons.entrySet()) {
            State s = e.getValue();
            if (!first) b.append(',');
            first = false;
            b.append(Json.quote(e.getKey())).append(":{\"p\":").append(s.pos).append(",\"c\":").append(s.cards)
                    .append(",\"a\":").append(Json.quote(s.answers)).append(",\"d\":").append(s.done ? 1 : 0)
                    .append(",\"b\":").append(s.best).append(",\"of\":").append(s.of)
                    .append(",\"done\":").append(s.completed).append(",\"open\":").append(s.opened)
                    .append(",\"rev\":").append(s.reviewed).append(",\"next\":").append(s.next)
                    .append(",\"st\":").append(s.stage).append(",\"seed\":").append(Json.quote(Long.toString(s.seed))).append('}');
        }
        return b.append("}}").toString();
    }

    private void read(String json) {
        Map<String, Object> m = Json.obj(Json.parse(json));
        if (m == null) return;
        migrated = Boolean.TRUE.equals(m.get("migrated"));
        Map<String, Object> sg = Json.obj(m.get("suggest"));
        if (sg != null && Json.str(sg, "id") != null) {
            suggestId = Json.str(sg, "id");
            suggestCount = (int) Json.num(sg, "n", 1);
            suggestAt = (long) Json.num(sg, "t", 0);
            String k = Json.str(sg, "k");
            if (k != null) for (String x : k.split("\n")) if (!x.isEmpty()) suggestKeys.add(x);
        }
        Map<String, Object> ls = Json.obj(m.get("lessons"));
        if (ls == null) return;
        for (Map.Entry<String, Object> e : ls.entrySet()) {
            Map<String, Object> x = Json.obj(e.getValue());
            if (x == null) continue;
            State s = new State();
            s.pos = Math.max(0, (int) Json.num(x, "p", 0));
            s.cards = Math.max(0, (int) Json.num(x, "c", 0));
            s.answers = Json.str(x, "a") == null ? "" : Json.str(x, "a");
            s.done = Json.num(x, "d", 0) == 1;
            s.best = (int) Json.num(x, "b", -1);
            s.of = (int) Json.num(x, "of", 0);
            s.completed = (long) Json.num(x, "done", 0);
            s.opened = (long) Json.num(x, "open", 0);
            s.reviewed = (long) Json.num(x, "rev", 0);
            s.next = (long) Json.num(x, "next", 0);
            s.stage = Math.max(0, Math.min(REVIEW_DAYS.length, (int) Json.num(x, "st", 0)));
            try {
                s.seed = Json.str(x, "seed") == null ? 0 : Long.parseLong(Json.str(x, "seed"));
            } catch (NumberFormatException bad) {
                s.seed = 0;                                // other questions then; the answers are not restored
            }
            lessons.put(e.getKey(), s);
        }
    }

    /**
     * Adds a backup's progress: a lesson missing here is added, a lesson both have keeps the state that got
     * further (done before not done, then more reviews, a better result, a later card). Nothing is removed.
     */
    void merge(String json) {
        GrammarProgress other = new GrammarProgress(null);
        other.read(json);
        for (Map.Entry<String, State> e : other.lessons.entrySet()) {
            State mine = lessons.get(e.getKey()), theirs = e.getValue();
            if (mine == null || theirs.rank() > mine.rank()) {
                if (mine != null && mine.opened > theirs.opened) theirs.opened = mine.opened;
                lessons.put(e.getKey(), theirs);
            }
        }
        if (other.migrated) migrated = true;
        if (suggestId == null && other.suggestId != null) {
            suggestId = other.suggestId;
            suggestCount = other.suggestCount;
            suggestAt = other.suggestAt;
        }
        save();
    }
}
