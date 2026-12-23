package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Today's plan of Learn, worked out from the course, the saved words and the grammar done: the learner's unit, the new
 * words of today, the grammar lesson, the reviews, and which steps are done. Learn draws it; the test of the path runs
 * it day by day for months. Pure Java.
 *
 * <p>The path keeps moving: new words come every day from the first unit with words not met yet, whether the words of
 * the unit before are written right already or not. With many words due fewer new ones come, and none for a day that
 * begins with too many ({@link Course#plan}), until the reviews have caught up.
 */
final class LearnDay {
    /** Words in the review step at most, and with a backlog: it is worked off day by day, and the step can be done. */
    static final int REVIEW = 15, REVIEW_MORE = 25;
    /** Words in the weak words' drill at most. */
    static final int WEAK = 10;
    /** The words of "5 more new words", once today's plan is done. */
    static final int MORE = 5;

    /** What the screen knows besides the course: the reviews and the drills of today, a text to read. */
    static final class Today {
        /** Words to review now, own saved words never reviewed that come today, grammar questions of today's review. */
        int due, own, grammarQuestions;
        /** The review step's words done today, the weak words drilled today. */
        boolean wordsReviewed, weakDone;
        /** A text with today's new words is known; it was opened today. */
        boolean readFound, readDone;
        /** The card of a word of the language learned, null when there is none. */
        Function<String, Notebook.Card> card = w -> null;
        /** Whether Learn taught a word at this level that is not in its list any more ({@link Course#arranged}). */
        Predicate<String> formerly = w -> false;
    }

    /**
     * The saved words of a language due for Learn, the most overdue first. A saved sentence is reviewed in Practice (typed
     * word by word, only one of many right ones would count). Words saved and never reviewed are all due at once: a few of
     * them come a day ({@link Course#OWN}), and they are no backlog.
     */
    static final class Due {
        /** The words shown as due at most (the screen makes a course word of each). */
        static final int MOST = 100;
        final List<Notebook.Card> reviews = new ArrayList<>(), own = new ArrayList<>();
        /** All the words to review, also those beyond {@link #MOST}. */
        int all;

        /** {@code asked}: how many never reviewed came today already. */
        Due(Notebook nb, Lang l, long now, int asked, Course course, Nouns nouns) {
            for (Notebook.Card c : nb.due(null, l, null, now, Integer.MAX_VALUE)) {
                if (ReviewModes.sentence(c.word)) continue;
                // (one a drill asked for its article or a form is in the course, but not reviewed yet either)
                Course.WordState s = c.reps > 0 ? null : course.saved(l, c.word, nouns);
                if (c.reps == 0 && (s == null || s.introduced == 0)) {
                    if (own.size() < Course.OWN) own.add(c);
                } else {
                    all++;
                    if (reviews.size() < MOST) reviews.add(c);
                }
            }
            // as the course's new words: fewer the more there is to review
            int come = Math.max(0, Course.suits(Course.OWN, all) - asked);
            if (own.size() > come) own.subList(come, own.size()).clear();
        }

        /** The words to review; the own ones of today within the first {@link LearnDay#REVIEW}, so that they come every day. */
        List<Notebook.Card> cards() {
            List<Notebook.Card> out = new ArrayList<>(reviews);
            out.addAll(Math.min(REVIEW - own.size(), out.size()), own);
            return out;
        }
    }

    /**
     * A saved word as a course word, to ask it and to grade this very card ({@link Notebook#taught} finds it again): the
     * course's own state, else one that joins once it is answered. Where that state is reviewed by another card (Fragen beside
     * fragen, Tisch beside der Tisch) the card is a word of its own. {@code verb}: whether a word is mainly a verb.
     */
    static Course.WordState own(Notebook nb, Course course, Notebook.Card card, Nouns nouns, Dict d, Predicate<String> verb) {
        String word = Course.courseWord(card, nouns, d);
        Course.WordState s = course.state(card.lang, word);
        if (s == null) s = course.saved(card.lang, card.word, nouns);
        if (s != null && nb.taught(card.lang, s.word, s.back) == card) return s;
        boolean apart = s != null || nb.taught(card.lang, word, card.back) != card;
        if (apart) word = card.word;
        Nouns.Info n = Course.oneGender(card.lang, word, nouns);
        Dict.Entry e = d == null ? null : d.find(word);
        boolean isVerb = n == null && "verb".equals(Course.firstPos(e)) && verb.test(word);
        String display = n != null ? n.articles() + " " + n.afterArticle(n.noun) : word;
        if (!apart) return course.candidate(card.lang, word, display, card.back, n != null, isVerb);
        s = Course.loose(card.lang, word, display, card.back, n != null, isVerb);
        Course.raise(s, card);
        return s;
    }

    /** The level's words for this learner, in units; the learner's unit (index), its place on the path. */
    final List<Course.Entry> words;
    final List<List<Course.Entry>> units;
    final int cur, here;
    final List<LearnPath.Item> path;
    /** Words of the level met. */
    final int met;
    /** The new words that come next today, in order (empty: none left for today, or a pause). */
    final List<Course.Entry> fresh;
    /** No new words today, or fewer than usual, as many are due. */
    final boolean paused, fewer;
    /** Every word of the level is met; every grammar lesson too: the level is finished. */
    final boolean allMet, finished;
    /** The next grammar lesson: its place on the path (-1: none waiting), and the lesson; the one done today. */
    final int grammarAt;
    final Grammar.Lesson nextGrammar, grammarToday;
    final int reviewWords, weak;
    final List<LearnPath.Step> steps;
    /** The first step not done, or -1. */
    final int open;

    /** The units the grammar lessons are spread over: those by theme (A1) and half of the others; all where no unit has a theme. */
    static int over(List<Course.Entry> words, int units) {
        int themed = 0;
        for (Course.Entry e : words) if (!e.theme.isEmpty()) themed++;
        int first = themed / Course.UNIT;
        return first == 0 ? units : first + (units - first) / 2;
    }

    LearnDay(Course course, Lang l, List<Course.Entry> level, List<Grammar.Lesson> lessons, GrammarProgress gp, Today t, long now) {
        course.newDay(l, now);
        course.settle(l, level, t.card);
        words = course.arranged(l, level, t.formerly);
        units = Course.units(words);
        cur = course.currentUnit(l, units);
        path = LearnPath.of(units.size(), lessons.size(), over(words, units.size()));
        here = LearnPath.current(path, cur);
        met = course.introduced(l, words);
        allMet = met >= words.size();

        Course.Track track = course.track(l);
        course.plan(l, t.due);
        paused = !allMet && track.limit == 0 && track.newToday == 0;
        fewer = !allMet && !paused && track.cut;
        fresh = course.unmet(l, words, course.newLeft(l));

        long today = gp.dayKey(now);
        Grammar.Lesson doneToday = null;
        boolean grammarLeft = false;
        for (Grammar.Lesson g : lessons) {
            GrammarProgress.State s = gp.get(g.id);
            if (s != null && s.done && s.completed > 0 && gp.dayKey(s.completed) == today) doneToday = g;
            grammarLeft |= !gp.done(g.id);
        }
        grammarToday = doneToday;
        // with every word met the rest of the lessons is what is left of the level
        grammarAt = LearnPath.nextGrammar(path, allMet ? path.size() - 1 : here, j -> gp.done(lessons.get(j).id));
        nextGrammar = grammarAt < 0 ? null : lessons.get(path.get(grammarAt).index);
        finished = allMet && !grammarLeft && !words.isEmpty();

        reviewWords = t.wordsReviewed ? 0 : Math.min(t.due > REVIEW_MORE ? REVIEW_MORE : REVIEW, t.due + t.own);
        // the drill takes every word with a mistake, but only those met (not one borrowed by another drill) make a step of it
        List<Course.WordState> mistakes = course.weak(l);
        boolean ownWeak = false;
        for (Course.WordState s : mistakes) ownWeak |= !s.visitor;
        weak = ownWeak ? Math.min(WEAK, mistakes.size()) : 0;
        boolean reviewedToday = track.lessonsToday > 0 || gp.dailyDone(now) || t.wordsReviewed;
        // one grammar lesson a day: the next one waits for tomorrow (or is opened from the path)
        steps = LearnPath.today(fresh.size(), track.newToday, nextGrammar != null && doneToday == null, doneToday != null,
                reviewWords, t.grammarQuestions, reviewedToday, weak, t.weakDone, t.readFound, t.readDone);
        open = LearnPath.firstOpen(steps);
    }

    /** Everything of today is done (without the level's words, not read, there is no plan to be done). */
    boolean done() {
        return open < 0 && !words.isEmpty();
    }

    /**
     * The words the wrong choices of a question are taken from: those of the units reached and of the next few, so that a
     * beginner chooses among words of the level's start, not among all of them.
     */
    List<Course.Entry> near() {
        int to = Math.min(words.size(), (cur + 1 + AHEAD) * Course.UNIT);
        List<Course.Entry> out = new ArrayList<>(words.subList(0, to));
        out.removeIf(e -> CourseWords.rude(e.word));       // one met before 2.04 comes in its own reviews only
        return out;
    }

    private static final int AHEAD = 12;
}
