package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeSet;

/**
 * How far the learner is in each grammar lesson: the card to continue at, done, the best result, when it was
 * finished and when it comes back for review (after 1, 3, 7 and 21 days; a review is the lesson's questions
 * again, passed with two thirds right). Also the lesson that "Check a sentence" suggests after a mistake, the
 * grammar day streak (days with a grammar question answered or a lesson finished), the daily grammar review (two
 * questions from each of the lessons due longest, a few lessons at a time),
 * the "My mistakes" notebook (wrong answers, until answered right twice) and the data of a level's certificate.
 * Kept in a file (grammar.json), included in the backup. Pure Java.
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
        /** Reviews passed (index into {@link #REVIEW_DAYS}; one back after a review not passed). */
        int stage;
        /** The last review was not passed: the lesson is not "mastered" until one is. */
        boolean weak;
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
    /** The certificates earned, by language and level ("de A1"): one earned stays when a later version adds lessons to the level. */
    private final Map<String, Certificate> earned = new java.util.TreeMap<>();
    /** The levels already looked at for a certificate earned before lessons were added to them ({@link Grammar.Lesson#since}). */
    private final java.util.Set<String> looked = new java.util.TreeSet<>();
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
        // a card after an answer: a grammar day (turning over the first cards alone is none)
        if (pos > s.pos && answers != null && (answers.indexOf('1') >= 0 || answers.indexOf('0') >= 0)) addDay(now());
        s.pos = pos;
        s.cards = cards;
        s.answers = answers == null ? "" : answers;
        s.seed = seed;
        save();
    }

    /**
     * The lesson's last card was reached with {@code right} of {@code of} answers right. The first time it
     * becomes done and comes back tomorrow; a review (or the lesson again once due) moves the next review
     * further when it was passed ({@link #passed}), else one step back and soon again. Without questions
     * ({@code of} 0) nothing is scored: the review stage stays and the best result is kept. The best result is
     * one of a whole set: the three questions of a review do not replace the eight of the lesson.
     */
    void finish(String id, int right, int of, long now) {
        State s = state(id);
        boolean review = s.done && s.next > 0 && now >= s.next;
        if (!s.done) {
            s.done = true;
            s.completed = now;
            s.stage = 0;
            s.next = Progress.dueFrom(now, now + REVIEW_DAYS[0] * DAY);
        } else if (review) {
            s.reviewed = now;
            if (of > 0) moveOn(s, passed(right, of), now);
            else s.next = Progress.dueFrom(now, now + REVIEW_DAYS[s.stage] * DAY);
        } else if (s.next == 0 && s.stage < REVIEW_DAYS.length) {
            s.next = Progress.dueFrom(now, now + REVIEW_DAYS[s.stage] * DAY);     // read in an earlier version, now done here: reviews start
        }
        if (of > 0 && (s.best < 0 || s.of <= 0 || of * 4 >= s.of * 3 && right * s.of > s.best * of)) {
            s.best = right;
            s.of = of;
        }
        s.pos = 0;
        s.answers = "";
        s.seed = 0;
        addDay(now);
        save();
    }

    /** A review is passed with two thirds right (2 of 2, 2 of 3, 6 of 8): half may be luck. */
    static boolean passed(int right, int of) {
        return of > 0 && right * 3 >= of * 2;
    }

    /** Days until a lesson comes back after a review not passed, at most. */
    static final int AGAIN_DAYS = 3;

    /** After a review: passed, the next one is further; not passed, one step back and asked again within three days. */
    private static void moveOn(State s, boolean pass, long now) {
        s.weak = !pass;
        s.stage = pass ? s.stage + 1 : Math.max(0, s.stage - 1);
        s.next = s.stage >= REVIEW_DAYS.length ? 0
                : Progress.dueFrom(now, now + (pass ? REVIEW_DAYS[s.stage] : Math.min(AGAIN_DAYS, REVIEW_DAYS[s.stage])) * DAY);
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

    // ------------------------------------------------------------------ the state of a lesson on the path

    /** How a lesson's circle on the path looks. */
    enum Node { TODO, CURRENT, READ, MASTERED, DUE }

    /**
     * Done with all answers right (three stars) or at least 90 % right (a lesson marked as known, without a
     * result, is not mastered), and the last review passed.
     */
    boolean mastered(String id) {
        State s = lessons.get(id);
        if (s == null || !s.done || s.best < 0 || s.of <= 0 || s.weak) return false;
        return LessonCards.stars(s.best, s.of) == 3 || s.best * 10 >= s.of * 9;
    }

    /** Review due first, then mastered, done (read), the lesson to continue (current), else not started. */
    Node node(String id, String current, long now) {
        if (due(id, now)) return Node.DUE;
        if (mastered(id)) return Node.MASTERED;
        if (done(id)) return Node.READ;
        return id.equals(current) ? Node.CURRENT : Node.TODO;
    }

    // ------------------------------------------------------------------ the grammar day streak

    /** Days kept for the streak (older ones are dropped). */
    static final int KEEP_DAYS = 800;
    /** The days with grammar (day numbers in the phone's time zone of that moment), oldest first. */
    private final TreeSet<Long> days = new TreeSet<>();
    private int bestStreak;
    /** The time zone for day numbers (null: the phone's); tests set one. */
    TimeZone zone;
    /** The clock for the cards finished ({@link #at}); tests set one. */
    java.util.function.LongSupplier clock = System::currentTimeMillis;

    long now() {
        return clock.getAsLong();
    }

    /**
     * The day number of a moment: days since 1970-01-01 in the time zone {@code tz}, so a day starts at local
     * midnight (summer time included). Kept as a number, never as a moment, so a later change of time zone
     * does not move days already counted.
     */
    static long dayKey(long time, TimeZone tz) {
        return Math.floorDiv(time + tz.getOffset(time), DAY);
    }

    long dayKey(long time) {
        return dayKey(time, zone == null ? TimeZone.getDefault() : zone);
    }

    /** Grammar was learned at {@code now} (a lesson card finished, a grammar question answered). */
    void active(long now) {
        addDay(now);
        save();
    }

    private void addDay(long now) {
        long d = dayKey(now);
        if (!days.add(d)) return;
        while (days.size() > KEEP_DAYS) days.pollFirst();
        bestStreak = Math.max(bestStreak, run(d));
    }

    /** Days in a row with grammar that end on day {@code d}. */
    /** The longest run of days in a row (counted from each run's last day only: linear, not quadratic). */
    private int longestRun() {
        int best = 0;
        for (long d : days) if (!days.contains(d + 1)) best = Math.max(best, run(d));
        return best;
    }

    private int run(long d) {
        int n = 0;
        while (days.contains(d - n)) n++;
        return n;
    }

    /** Days in a row with grammar up to today, or up to yesterday while today has nothing yet. */
    int streak(long now) {
        long d = dayKey(now);
        return days.contains(d) ? run(d) : run(d - 1);
    }

    /** True when grammar was learned today. */
    boolean activeToday(long now) {
        return days.contains(dayKey(now));
    }

    int bestStreak() {
        return bestStreak;
    }

    /** True when grammar was learned on day {@code day} (a day number, see {@link #dayKey}). Read only. */
    boolean activeOn(long day) {
        return days.contains(day);
    }

    // ------------------------------------------------------------------ the daily grammar review

    /** Questions about each lesson in the daily review: one lucky tap is not enough to put it off. */
    static final int PER_LESSON = 2;
    /** The day the daily review was last finished (a day number, {@link Long#MIN_VALUE}: never). */
    long dailyDay = Long.MIN_VALUE;

    /** The lessons due for review, the one due longest first; each once. */
    List<String> dueLessons(List<Grammar.Lesson> all, long now) {
        List<String> ids = new ArrayList<>();
        for (Grammar.Lesson l : all) if (due(l.id, now) && !ids.contains(l.id)) ids.add(l.id);
        ids.sort((a, b) -> Long.compare(lessons.get(a).next, lessons.get(b).next));
        return ids;
    }

    /** Lessons in one round of the review when {@code due} are due: three, up to five when many wait. */
    static int round(int due) {
        return Math.min(due, due > 9 ? 5 : due > 3 ? 4 : 3);
    }

    /** Today's grammar review ({@link #plan}), empty when it was done today. */
    List<String> dailyPlan(List<Grammar.Lesson> all, long now) {
        return dailyDone(now) ? new ArrayList<>() : plan(all, now);
    }

    /**
     * A round of the grammar review: the lesson of each question. The lessons due longest, each twice, its two
     * questions apart (a b c a b c). Empty when nothing is due.
     */
    List<String> plan(List<Grammar.Lesson> all, long now) {
        List<String> ids = dueLessons(all, now), out = new ArrayList<>();
        ids = ids.subList(0, round(ids.size()));
        for (int i = 0; i < PER_LESSON; i++) out.addAll(ids);
        return out;
    }

    boolean dailyDone(long now) {
        return dailyDay == dayKey(now);
    }

    /** Today's review was gone through. */
    void dailyFinished(long now) {
        dailyDay = dayKey(now);
        addDay(now);
        save();
    }

    /**
     * Questions of a due lesson were answered in a short review ({@code right} of {@code of}): like a lesson
     * review, the next review moves further when it was passed ({@link #passed}), else it is soon asked again. The lesson's best result (its stars) stays: a few questions are not the lesson. A lesson not due
     * is left as it is.
     */
    void reviewed(String id, int right, int of, long now) {
        State s = lessons.get(id);
        addDay(now);
        if (s != null && s.done && s.next > 0 && now >= s.next && of > 0) {
            before = new long[]{s.reviewed, s.next, s.stage, s.weak ? 1 : 0};
            beforeId = id;
            s.reviewed = now;
            moveOn(s, passed(right, of), now);
        }
        save();
    }

    /** The lesson reviewed last ({@link #reviewed}) and its review dates before that. */
    private String beforeId;
    private long[] before;

    /** The review of a lesson just counted had one more right answer: counted again from where it was. */
    void reviewedAfterAll(String id, int right, int of, long now) {
        State s = lessons.get(id);
        if (s == null || before == null || !id.equals(beforeId)) return;
        s.reviewed = before[0];
        s.next = before[1];
        s.stage = (int) before[2];
        s.weak = before[3] == 1;
        before = null;
        reviewed(id, right, of, now);
    }

    // ------------------------------------------------------------------ "My mistakes"

    /** A wrong answer to a grammar question. */
    static final class Mistake {
        final String lesson, question;
        String given, correct;
        long time;
        /** Right answers since (it leaves the list at {@link #MISTAKE_RIGHT}). */
        int right;

        Mistake(String lesson, String question, String given, String correct, long time) {
            this.lesson = lesson == null ? "" : lesson;
            this.question = question;
            this.given = given == null ? "" : given;
            this.correct = correct == null ? "" : correct;
            this.time = time;
        }
    }

    /** Mistakes kept at most (the oldest go). */
    static final int MISTAKES = 200;
    /** Right answers in "Practice these" that take a mistake off the list. */
    static final int MISTAKE_RIGHT = 2;
    /** Newest first; one per question. */
    private final List<Mistake> mistakes = new ArrayList<>();

    private static String mistakeKey(String question) {
        return question == null ? "" : question.trim();
    }

    /**
     * A grammar question was answered wrong: kept in "My mistakes", newest first, one per question (the same
     * question again moves to the top with the new answer, and needs two right answers again). For a "put the
     * words in order" question pass the words in the question, in alphabetical order ("Put the words in order:
     * er / geht / heute"; {@code GrammarQuiz.questionText} makes it), so two such questions stay apart and the
     * same one is the same however it was shuffled. Nothing is kept without a question or a right answer.
     *
     * @param lessonId the lesson the question is from (may be null)
     * @param question the question as shown (prompt, and its hint on a second line)
     * @param given    the learner's answer
     * @param correct  the right answer
     * @param time     when (System.currentTimeMillis())
     */
    void recordMistake(String lessonId, String question, String given, String correct, long time) {
        String q = mistakeKey(question);
        if (q.isEmpty() || correct == null || correct.trim().isEmpty()) return;
        Mistake old = mistake(q);
        if (old != null) mistakes.remove(old);
        Mistake m = new Mistake(lessonId, q, given == null ? "" : given.trim(), correct.trim(), time);
        mistakes.add(0, m);
        kept.put(q, new Mistake[]{m, old});
        while (mistakes.size() > MISTAKES) mistakes.remove(mistakes.size() - 1);
        save();
    }

    /** The mistakes just kept, by question (a page has several), each with the older one it took the place of (null: none). */
    private final Map<String, Mistake[]> kept = new java.util.LinkedHashMap<String, Mistake[]>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Mistake[]> e) {
            return size() > 100;
        }
    };

    /**
     * "My order is right too": the mistake just kept for {@code question} was none. It leaves the list, and an
     * older one of the same question is back at its place.
     */
    void rightAfterAll(String question) {
        Mistake[] k = kept.remove(mistakeKey(question));
        if (k == null || !mistakes.remove(k[0])) return;
        if (k[1] != null) {
            int at = 0;
            while (at < mistakes.size() && mistakes.get(at).time > k[1].time) at++;
            mistakes.add(at, k[1]);
        }
        save();
    }

    /** The mistakes, newest first (a copy). */
    List<Mistake> mistakes() {
        return new ArrayList<>(mistakes);
    }

    int mistakeCount() {
        return mistakes.size();
    }

    /** The mistake of a question, or null. */
    Mistake mistake(String question) {
        String q = mistakeKey(question);
        for (Mistake m : mistakes) if (m.question.equals(q)) return m;
        return null;
    }

    /**
     * A mistake was asked again in "Practice these": right counts towards taking it off the list (true: it
     * left now); wrong keeps it with this answer, and the count starts again.
     */
    boolean practiced(String question, boolean right, String given, long now) {
        Mistake m = mistake(question);
        addDay(now);
        boolean gone = false;
        if (m != null && right) {
            m.right++;
            if (m.right >= MISTAKE_RIGHT) {
                mistakes.remove(m);
                gone = true;
            }
        } else if (m != null) {
            m.right = 0;
            if (given != null && !given.trim().isEmpty()) m.given = given.trim();
        }
        save();
        return gone;
    }

    /** Takes a mistake off the list (swiped away); its place, for Undo (-1: not there). */
    int removeMistake(String question) {
        Mistake m = mistake(question);
        int at = mistakes.indexOf(m);
        if (m != null) {
            mistakes.remove(m);
            save();
        }
        return at;
    }

    /** Puts a removed mistake back at its place (Undo). */
    void restoreMistake(Mistake m, int at) {
        if (m == null || mistake(m.question) != null) return;
        mistakes.add(Math.max(0, Math.min(at, mistakes.size())), m);
        save();
    }

    // ------------------------------------------------------------------ a level's certificate

    /** What a level's certificate shows. */
    static final class Certificate {
        final String level;
        final Lang lang;
        /** When its last lesson was finished. */
        final long date;
        /** All its lessons; {@code known} of them were only marked as known ("Find my level"), not done here. */
        final int lessons, known, stars, maxStars;

        Certificate(String level, Lang lang, long date, int lessons, int known, int stars) {
            this.level = level;
            this.lang = lang;
            this.date = date;
            this.lessons = lessons;
            this.known = known;
            this.stars = stars;
            this.maxStars = lessons * 3;
        }
    }

    /** True when every lesson of the list is done (and there is one). */
    boolean allDone(List<Grammar.Lesson> ls) {
        if (ls.isEmpty()) return false;
        for (Grammar.Lesson l : ls) if (!done(l.id)) return false;
        return true;
    }

    /**
     * The certificate of a level ({@code level}, e.g. "A1" or "B2 / C1") with its lessons {@code ls}, or null
     * while a lesson of it is not done. One earned is kept: lessons that a later version adds do not take it away; a level
     * finished before this was kept is recognised once, by its lessons without the added ones.
     */
    Certificate certificate(String level, Lang lang, List<Grammar.Lesson> ls) {
        if (ls.isEmpty()) return null;
        String key = lang.code + " " + level;
        Certificate now = finished(level, lang, ls), kept = earned.get(key);
        boolean change = looked.add(key);
        if (now == null && kept == null && change) {
            List<Grammar.Lesson> before = new ArrayList<>();
            for (Grammar.Lesson l : ls) if (l.since.isEmpty()) before.add(l);
            now = finished(level, lang, before);
        }
        if (now != null && (kept == null || now.date != kept.date || now.lessons != kept.lessons || now.known != kept.known || now.stars != kept.stars)) {
            earned.put(key, now);
            change = true;
        }
        if (change) save();
        return now != null ? now : kept;
    }

    private Certificate finished(String level, Lang lang, List<Grammar.Lesson> ls) {
        if (!allDone(ls)) return null;
        long date = 0;
        int stars = 0, known = 0;
        for (Grammar.Lesson l : ls) {
            State s = lessons.get(l.id);
            date = Math.max(date, s.completed);
            stars += stars(l.id);
            if (s.best < 0) known++;
        }
        return new Certificate(level, lang, date, ls.size(), known, stars);
    }

    // ------------------------------------------------------------------ totals (the Progress screen)

    /** The levels as the Grammar screen groups them (B2 and C1 together); one certificate each. */
    static final String[][] LEVEL_PARTS = {{"A1"}, {"A2"}, {"B1"}, {"B2", "C1"}};

    /** How far a list of lessons is: done, stars (of 3 each), mastered. */
    static final class Totals {
        int lessons, done, stars, maxStars, mastered;
    }

    /** Lessons done, their stars and the lessons mastered, of the lessons {@code ls}. Read only. */
    Totals totals(List<Grammar.Lesson> ls) {
        Totals t = new Totals();
        for (Grammar.Lesson l : ls) {
            t.lessons++;
            if (done(l.id)) t.done++;
            t.stars += stars(l.id);
            if (mastered(l.id)) t.mastered++;
        }
        t.maxStars = t.lessons * 3;
        return t;
    }

    /**
     * The certificates earned in one language, by level ({@link #LEVEL_PARTS}) with the lessons {@code all} of
     * that language: a level whose lessons are all done, with at least one star (a level only marked as known
     * by "Find my level" earned none, as on the Grammar screen).
     */
    List<Certificate> certificates(Lang lang, List<Grammar.Lesson> all) {
        List<Certificate> out = new ArrayList<>();
        for (String[] part : LEVEL_PARTS) {
            List<Grammar.Lesson> ls = new ArrayList<>();
            for (Grammar.Lesson l : all) if (java.util.Arrays.asList(part).contains(l.level)) ls.add(l);
            Certificate c = certificate(String.join(" / ", part), lang, ls);
            if (c != null && c.stars > 0) out.add(c);
        }
        return out;
    }

    // ------------------------------------------------------------------ the placement test

    /** Lessons the placement test found known: done, without a result and without reviews. */
    void markKnown(java.util.Collection<String> ids, long now) {
        markRead(ids, now);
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
        b.append(",\"days\":[");
        boolean firstDay = true;
        for (long d : days) {
            if (!firstDay) b.append(',');
            firstDay = false;
            b.append(d);
        }
        b.append("],\"bestStreak\":").append(bestStreak);
        if (dailyDay != Long.MIN_VALUE) b.append(",\"daily\":").append(dailyDay);
        b.append(",\"mistakes\":[");
        for (int i = 0; i < mistakes.size(); i++) {
            Mistake x = mistakes.get(i);
            if (i > 0) b.append(',');
            b.append("{\"l\":").append(Json.quote(x.lesson)).append(",\"q\":").append(Json.quote(x.question))
                    .append(",\"g\":").append(Json.quote(x.given)).append(",\"c\":").append(Json.quote(x.correct))
                    .append(",\"t\":").append(x.time).append(",\"r\":").append(x.right).append('}');
        }
        b.append(']');
        if (!looked.isEmpty()) b.append(",\"looked\":").append(Json.quote(String.join("\n", looked)));
        if (!earned.isEmpty()) {
            b.append(",\"certs\":[");
            boolean firstCert = true;
            for (Certificate c : earned.values()) {
                if (!firstCert) b.append(',');
                firstCert = false;
                b.append("{\"l\":").append(Json.quote(c.lang.code)).append(",\"lv\":").append(Json.quote(c.level))
                        .append(",\"t\":").append(c.date).append(",\"n\":").append(c.lessons)
                        .append(",\"k\":").append(c.known).append(",\"s\":").append(c.stars).append('}');
            }
            b.append(']');
        }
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
                    .append(",\"st\":").append(s.stage).append(s.weak ? ",\"w\":1" : "").append(",\"seed\":").append(Json.quote(Long.toString(s.seed))).append('}');
        }
        return b.append("}}").toString();
    }

    private void read(String json) {
        Map<String, Object> m = Json.obj(Json.parse(json));
        if (m == null) throw new IllegalArgumentException("not grammar progress");     // kept aside as a damaged file
        migrated = Boolean.TRUE.equals(m.get("migrated"));
        Map<String, Object> sg = Json.obj(m.get("suggest"));
        if (sg != null && Json.str(sg, "id") != null) {
            suggestId = Json.str(sg, "id");
            suggestCount = (int) Json.num(sg, "n", 1);
            suggestAt = (long) Json.num(sg, "t", 0);
            String k = Json.str(sg, "k");
            if (k != null) for (String x : k.split("\n")) if (!x.isEmpty()) suggestKeys.add(x);
        }
        List<Object> ds = Json.arr(m, "days");
        if (ds != null) for (Object o : ds) if (o instanceof Double) days.add(((Double) o).longValue());
        while (days.size() > KEEP_DAYS) days.pollFirst();
        bestStreak = Math.max(0, (int) Json.num(m, "bestStreak", 0));
        bestStreak = Math.max(bestStreak, longestRun());
        if (m.get("daily") instanceof Double) dailyDay = ((Double) m.get("daily")).longValue();
        List<Object> ms = Json.arr(m, "mistakes");
        if (ms != null) for (Object o : ms) {
            Map<String, Object> x = Json.obj(o);
            String q = x == null ? null : mistakeKey(Json.str(x, "q"));
            if (q == null || q.isEmpty() || Json.str(x, "c") == null || mistake(q) != null) continue;
            Mistake mk = new Mistake(Json.str(x, "l"), q, Json.str(x, "g"), Json.str(x, "c"), (long) Json.num(x, "t", 0));
            mk.right = Math.max(0, (int) Json.num(x, "r", 0));
            if (mistakes.size() < MISTAKES) mistakes.add(mk);
        }
        String seen = Json.str(m, "looked");
        if (seen != null) for (String x : seen.split("\n")) if (!x.isEmpty()) looked.add(x);
        List<Object> cs = Json.arr(m, "certs");
        if (cs != null) for (Object o : cs) {
            Map<String, Object> x = Json.obj(o);
            Lang l = x == null ? null : Lang.of(Json.str(x, "l"));
            String lv = x == null ? null : Json.str(x, "lv");
            int n = x == null ? 0 : (int) Json.num(x, "n", 0);
            if (l == null || lv == null || n <= 0) continue;
            earned.put(l.code + " " + lv, new Certificate(lv, l, (long) Json.num(x, "t", 0), n, (int) Json.num(x, "k", 0), (int) Json.num(x, "s", 0)));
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
            s.weak = Json.num(x, "w", 0) == 1;
            try {
                s.seed = Json.str(x, "seed") == null ? 0 : Long.parseLong(Json.str(x, "seed"));
            } catch (NumberFormatException bad) {
                s.seed = 0;                                // other questions then; the answers are not restored
            }
            lessons.put(e.getKey(), s);
        }
    }

    /**
     * Adds a backup's progress: a lesson missing here is added, a lesson both have keeps the state that was
     * reviewed last, or else the one that got further (done before not done, then more reviews, a better result,
     * a later card). Nothing is removed.
     * The grammar days of both count for the streak (the best streak is the higher one), and the mistakes of
     * both are kept (one per question, the newer).
     */
    void merge(String json) {
        GrammarProgress other = new GrammarProgress(null);
        try {
            other.read(json);
        } catch (RuntimeException e) {
            return;         // damaged progress in the backup: this phone's progress stays as it is
        }
        for (Map.Entry<String, State> e : other.lessons.entrySet()) {
            State mine = lessons.get(e.getKey()), theirs = e.getValue();
            if (mine == null) {
                lessons.put(e.getKey(), theirs);
                continue;
            }
            boolean later = mine.done && theirs.done && mine.reviewed != theirs.reviewed
                    ? theirs.reviewed > mine.reviewed : theirs.rank() > mine.rank();
            State win = later ? theirs : mine, lose = later ? mine : theirs;
            // the better result and the first finish are kept, whichever copy got further (stars never go down)
            // as in finish(): the three questions of a review do not replace the eight of the lesson
            if (lose.best >= 0 && (win.best < 0 || lose.of * 4 >= win.of * 3
                    && (long) lose.best * Math.max(1, win.of) > (long) win.best * Math.max(1, lose.of))) {
                win.best = lose.best;
                win.of = lose.of;
            }
            if (lose.completed > 0 && (win.completed == 0 || lose.completed < win.completed)) win.completed = lose.completed;
            if (lose.opened > win.opened) win.opened = lose.opened;
            lessons.put(e.getKey(), win);
        }
        // a certificate both have: the one with more stars; a backup from before they were kept is looked at once more
        for (Map.Entry<String, Certificate> e : other.earned.entrySet()) {
            Certificate mine = earned.get(e.getKey());
            if (mine == null || e.getValue().stars > mine.stars) earned.put(e.getKey(), e.getValue());
        }
        if (other.looked.isEmpty()) looked.clear();
        if (other.migrated) migrated = true;
        if (suggestId == null && other.suggestId != null) {
            suggestId = other.suggestId;
            suggestCount = other.suggestCount;
            suggestAt = other.suggestAt;
        }
        // the streak: the days of both (so it is at least the longer of the two), the best of both
        days.addAll(other.days);
        while (days.size() > KEEP_DAYS) days.pollFirst();
        bestStreak = Math.max(bestStreak, other.bestStreak);
        bestStreak = Math.max(bestStreak, longestRun());
        dailyDay = Math.max(dailyDay, other.dailyDay);
        // the mistakes of both, one per question (the newer one), newest first
        for (Mistake x : other.mistakes) {
            Mistake mine = mistake(x.question);
            if (mine == null) mistakes.add(x);
            else if (x.time > mine.time) mistakes.set(mistakes.indexOf(mine), x);
        }
        mistakes.sort((a, b) -> Long.compare(b.time, a.time));
        while (mistakes.size() > MISTAKES) mistakes.remove(mistakes.size() - 1);
        save();
    }
}
