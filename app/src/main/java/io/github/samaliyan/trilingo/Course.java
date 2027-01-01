package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * The learning plan: a course through the words of a level (German or English A1 … C1), at A1 by theme first
 * ({@link CourseThemes}), then most common first, in units of {@value #UNIT} words. Every day a lesson is built for the learner:
 * <ol>
 * <li>words due for review (the course's and the learner's own saved words);</li>
 * <li>weak words: the ones with mistakes, practised the way they went wrong (the article, the spelling, the
 * verb form, saying it);</li>
 * <li>a few new words of the current unit, introduced and practised.</li>
 * </ol>
 * Each word climbs stages (choose its meaning → choose the word → write it → write it with its article or
 * form → say it); a mistake takes it a stage back and the question comes again at the end of the lesson.
 * How many new words come each day follows how the last lessons went. Everything is kept in a file.
 * Pure Java (tested).
 */
final class Course {
    static final int UNIT = 8, MASTERED = 5;
    /** What a mistake was about. */
    static final int MEANING = 0, SPELLING = 1, ARTICLE = 2, FORM = 3, SPEAKING = 4;
    private static final int SKILLS = 5;

    /**
     * Exercise kinds. GAP_CHOOSE and GAP_WRITE: a sentence with the word left out (its {@link Exercise#line}), the
     * form the sentence uses ({@link Exercise#form}) chosen or typed; LISTEN: the word is only heard, its meaning chosen.
     */
    static final int INTRO = 0, CHOOSE_MEANING = 1, CHOOSE_WORD = 2, WRITE = 3, ARTICLE_Q = 4, FORM_Q = 5, SAY = 6,
            GAP_CHOOSE = 7, GAP_WRITE = 8, LISTEN = 9, SAY_MEANING = 10;

    /**
     * Whether a right answer shows that the word is known (its meaning recognised, or the word recalled): it moves the
     * word's stage and the date of its card. The others practise one side of a word that is on the screen (its article,
     * a verb form, reading it aloud: SAY): only the mistakes of that kind change. {@link #SAY_MEANING}: said from its
     * meaning, the word not shown.
     */
    static boolean recalls(int kind) {
        return kind != INTRO && kind != ARTICLE_Q && kind != FORM_Q && kind != SAY;
    }

    /** Whether the word is to be spoken: left out when the learner cannot speak now ({@link #speaking}). */
    static boolean spoken(int kind) {
        return kind == SAY || kind == SAY_MEANING;
    }

    /**
     * The example sentence of a word, when one is known now (kept from an earlier search, never searched here), or
     * null: then no sentence exercise is made. Set by the screen; not saved.
     */
    java.util.function.Function<WordState, SentenceFinder.Found> examples;
    /**
     * For a German verb: a sentence with it in two parts (Perfekt or split, see {@link VerbGap#example}), when
     * one is known now (kept from an earlier search), or null. Set by the screen; not saved.
     */
    java.util.function.Function<WordState, Stories.Line> twoParts;
    /** A voice can say words of the language being practised: listening questions may come. Set by the screen. */
    boolean listening;
    /** Words may be asked to be said: false with no speech recognition, and for the day after "I can't speak now". Set by the screen. */
    boolean speaking = true;

    /** Where the learner is with one word. */
    static final class WordState {
        Lang lang;
        /** As shown and saved: "Tisch", "gehen", "house". */
        String word;
        /** "der Tisch" for a German noun, else the word. */
        String display;
        /** Translations, one language a line (English, Persian for German words). */
        String back;
        int stage, right, wrong;
        final int[] mistakes = new int[SKILLS];
        long introduced, seen;
        boolean noun, verb;
        /**
         * A word of the learner's level borrowed by a drill from Practice ({@link #visitor}): practised there, but it
         * does not join the course, so that Learn still introduces it in its unit. Kept (in "My mistakes") only while it
         * has a mistake; {@link #state} does not know it.
         */
        boolean visitor;
        /**
         * Learned in My class and not asked outside it since: its mistakes are practised there, not in "My mistakes",
         * the daily lesson or the drills of Practice.
         */
        boolean book;

        String key() {
            return key(lang, word);
        }

        /** Case does not count, but for the German words that are two (essen, Essen: {@link SameLetters}). */
        static String key(Lang l, String word) {
            String k = word.toLowerCase(Locale.ROOT);
            return l.code + "|" + (l == Lang.DE && SameLetters.two(word) ? SameLetters.key(l, word) : k);
        }

        int mistakeCount() {
            int n = 0;
            for (int m : mistakes) n += m;
            return n;
        }

        /** The skill with most mistakes, or -1. */
        int weakest() {
            int best = -1, n = 0;
            for (int i = 0; i < SKILLS; i++) if (mistakes[i] > n) {
                n = mistakes[i];
                best = i;
            }
            return best;
        }
    }

    /** The new words a day of a learner who has not chosen a number. */
    static final int MOST = 5;

    /** A learner's settings and recent results in one language. */
    static final class Track {
        String level = "A1";
        /** New words a day now: {@link #most}, or fewer while the lessons go badly. */
        int dailyNew = 5;
        /** The new words a day the learner chose: never more than that comes by itself. */
        int most = MOST;
        long day = -1;
        int newToday, lessonsToday;
        /** The new words of today: the daily number, or fewer while many words are due (fixed by the day's first plan; -1: not yet). */
        int limit = -1;
        /** That number was fewer than the daily one when it was fixed. */
        boolean cut;
        /** The learner's own saved words never reviewed before that Learn asked today (see {@link #OWN}). */
        int ownToday;
        /** The day "Move up?" was offered last (-1: never). */
        long upAsked = -1;
        /** The learner chose {@link #most} on this phone or an earlier one (else it is the app's number). */
        boolean chosen;
        /** Right answers in percent of the last lessons, newest last (at most 5). */
        final List<Integer> recent = new ArrayList<>();
    }

    final Map<String, WordState> words = new LinkedHashMap<>();
    final Map<Lang, Track> tracks = new EnumMap<>(Lang.class);
    Lang learning = Lang.DE;
    private final File file;

    Course(File file) {
        this.file = file;
        try {
            String text = FileStore.read(file);
            if (text != null) read(text);
        } catch (IOException | RuntimeException e) {
            FileStore.keepDamaged(file);    // a broken file starts again, kept aside first
        }
    }

    Track track(Lang l) {
        return tracks.computeIfAbsent(l, k -> new Track());
    }

    /** The word as the course has it; null when it is not met yet, also when a mistake of a drill is kept of it. */
    WordState state(Lang l, String word) {
        WordState s = kept(l, word);
        return s == null || s.visitor ? null : s;
    }

    /** The state of a saved word: the course's Tisch for "der Tisch" too ({@link #courseWord}), or null. */
    WordState saved(Lang l, String word, Nouns nouns) {
        WordState s = state(l, word);
        if (s != null) return s;
        // (looked up only for a word saved with its article: there may be thousands of cards)
        String bare = Notebook.bareNoun(l, word);
        if (bare.equals(word)) return null;
        // (die Nachrichten: the course has the plural itself, without its article)
        return !courseWord(l, word, nouns).equals(word) || ReviewModes.plural(bare, nouns) ? state(l, bare) : null;
    }

    /**
     * A saved word as the course writes it: "der Tisch" is the course's word Tisch and "die Leute" its Leute (a second one
     * would leave that one's unit unfinished); der See and die See stay two, and "der Erste" is not die Erste.
     */
    static String courseWord(Lang l, String word, Nouns nouns) {
        String bare = Notebook.bareNoun(l, word);
        if (bare.equals(word)) return word;
        Nouns.Info n = nouns == null || l != Lang.DE ? null : nouns.exact(bare), man = n == null ? null : nouns.exact(bare + "r");
        if (n != null && n.pluralOnly && n.noun.equals(bare)) return bare;
        boolean other = man != null && man.weak.equals(bare) && !word.startsWith(n.articles() + " ");
        return other || oneGender(l, bare, nouns) == null ? word : bare;
    }

    /** The same with the dictionary: "die Nachrichten" is the course's Nachrichten, a plural with an entry of its own; die Kinder stays. */
    static String courseWord(Lang l, String word, Nouns nouns, Dict d) {
        String w = courseWord(l, word, nouns), bare = Notebook.bareNoun(l, w);
        return !bare.equals(w) && w.startsWith("die ") && d != null && d.exact(bare) != null && ReviewModes.plural(bare, nouns) ? bare : w;
    }

    /**
     * The course's word of a saved card. The course has a noun of two genders once, without an article: a card "der See" is
     * its See when it has the meaning taught there (دریاچه); die See (دریا) stays a word of its own.
     */
    static String courseWord(Notebook.Card c, Nouns nouns, Dict d) {
        String w = courseWord(c.lang, c.word, nouns, d), bare = Notebook.bareNoun(c.lang, w);
        Dict.Entry e = bare.equals(w) || d == null ? null : d.exact(bare);
        List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
        return fa != null && !fa.isEmpty() && Notebook.means(c, fa.get(0).terms.get(0)) ? bare : w;
    }

    /** The German noun written exactly so (not Kind for Kinder), when it has one gender; else null. */
    static Nouns.Info oneGender(Lang l, String word, Nouns nouns) {
        Nouns.Info n = l == Lang.DE && nouns != null && !word.isEmpty() && Character.isUpperCase(word.charAt(0)) ? nouns.exact(word) : null;
        return n != null && n.noun.equals(word) && n.genders.size() == 1 ? n : null;
    }

    /** As {@link #state}, or the borrowed word ({@link WordState#visitor}) whose mistake is kept. */
    WordState kept(Lang l, String word) {
        return words.get(WordState.key(l, word));
    }

    /** What was answered on a borrowed word goes with it when it joins the course (or is made anew). */
    private static WordState withPast(WordState s, WordState borrowed) {
        if (borrowed == null || borrowed == s || !borrowed.visitor) return s;
        s.right += borrowed.right;
        s.wrong += borrowed.wrong;
        for (int i = 0; i < SKILLS; i++) s.mistakes[i] = Math.max(s.mistakes[i], borrowed.mistakes[i]);
        return s;
    }

    /** Today's counters start again on a new day. */
    void newDay(Lang l, long now) {
        Track t = track(l);
        long d = Progress.day(now);
        if (t.day != d) {
            t.day = d;
            t.newToday = 0;
            t.lessonsToday = 0;
            t.ownToday = 0;
            t.limit = -1;
        }
    }

    /** Words due that still leave room for all the new ones; for one only; and from which on none come. */
    static final int FEW = 12, MANY = 35, PAUSE = 60;

    /**
     * The own saved words never reviewed before that Learn asks a day at most. They are all due from the start: hundreds
     * saved at once (a text's words, a list) come in a few a day, and are no backlog that stops the path.
     */
    static final int OWN = 5;

    /** How many of them were asked today. */
    int ownAskedOn(Lang l, long now) {
        newDay(l, now);
        return track(l).ownToday;
    }

    /** One of them was asked. */
    void ownAsked(Lang l, long now) {
        newDay(l, now);
        track(l).ownToday++;
    }

    /**
     * How many new words suit a day that begins with {@code due} words to review: the daily number while few are due, then
     * fewer the more there are, at least one, none from {@link #PAUSE} on (after a long break). So a learner with many
     * mistakes gets a few every day, instead of none for weeks (LearnPathTest runs half a year of it).
     */
    static int suits(int dailyNew, int due) {
        if (due <= FEW) return dailyNew;
        if (due >= PAUSE) return 0;
        return Math.max(1, (int) Math.ceil(dailyNew * (MANY - due) / (double) (MANY - FEW)));
    }

    /** Today's number of new words, fixed by the day's first plan, so that a plan done stays done. */
    void plan(Lang l, int due) {
        Track t = track(l);
        if (t.limit >= 0) return;
        t.limit = suits(t.dailyNew, due);
        t.cut = t.limit < t.dailyNew;
    }

    /** The learner's own choice of new words a day: it counts at once, and is the most that comes. */
    void chooseDaily(Lang l, int n) {
        Track t = track(l);
        t.most = Math.max(1, n);
        t.dailyNew = t.most;
        t.limit = -1;
        t.chosen = true;
    }

    /**
     * Another level: its own new words come today too, and how the old level's lessons went says nothing about it
     * (no "Move up?" from them). The same level again changes nothing.
     */
    void setLevel(Lang l, String level) {
        Track t = track(l);
        if (level.equals(t.level)) return;
        t.level = level;
        t.newToday = 0;
        t.limit = -1;
        t.recent.clear();
        t.upAsked = -1;
    }

    /** New words that may still come today: today's number, less the ones met. */
    int newLeft(Lang l) {
        Track t = track(l);
        return Math.max(0, (t.limit < 0 ? t.dailyNew : t.limit) - t.newToday);
    }

    // ------------------------------------------------------------------ the units of a level

    /** A word of the level list with what the course needs to teach it. */
    static final class Entry {
        final String word, display, back;
        final boolean noun, verb;
        /** The theme of its unit ({@link CourseThemes}), or "". */
        String theme = "";

        Entry(String word, String display, String back, boolean noun, boolean verb) {
            this.word = word;
            this.display = display;
            this.back = back;
            this.noun = noun;
            this.verb = verb;
        }
    }

    /**
     * The words of a level that can be taught (they have a Persian translation in the built-in dictionary),
     * most common first; nouns with their article. {@code verb} tells a verb (English "house" is not one).
     */
    static List<Entry> entries(Lang l, String level, Levels lv, Words w, Dict d, Nouns nouns,
                               java.util.function.BiPredicate<Lang, String> verb) {
        return entries(l, level, lv, w, d, nouns, verb, null);
    }

    /** As above, the words of the level's themes first (unit by unit), then the others, most common first. */
    static List<Entry> entries(Lang l, String level, Levels lv, Words w, Dict d, Nouns nouns,
                               java.util.function.BiPredicate<Lang, String> verb, CourseThemes themes) {
        List<Entry> out = new ArrayList<>();
        if (lv == null || d == null) return out;
        // the words of the themes, in their order; those the level's list does not have are added
        Map<String, Object[]> themed = new LinkedHashMap<>();
        if (themes != null) for (CourseThemes.Theme t : themes.of(l, level)) for (String x : t.words)
            themed.putIfAbsent(WordState.key(l, x), new Object[]{x, t.title, themed.size()});
        // the list's words, and those every beginner needs that it or the word kinds leave out (ja, yes, Monday)
        List<String> added = CourseWords.extra(l, level), list = new ArrayList<>(lv.words(level));
        list.addAll(added);
        java.util.Set<String> has = new java.util.HashSet<>();
        for (Object[] t : themed.values()) has.add((String) t[0]);
        has.removeAll(added);
        list.addAll(list.size() - added.size(), has);                     // (once more in the list does no harm: the first counts)
        int themedFrom = list.size() - added.size() - has.size();
        List<Object[]> ranked = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String x = list.get(i);
            boolean extra = i >= themedFrom, inTheme = extra && i < themedFrom + has.size();
            int r = w == null ? -1 : w.rank(x);
            if (extra) r = CourseWords.place(x, r);
            String own = inTheme ? themes.meaning(l, x) : extra ? CourseWords.meaning(l, x) : null;
            if (own != null) {
                ranked.add(new Object[]{x, own, r < 0 ? Integer.MAX_VALUE : r});
                continue;
            }
            Dict.Entry e = d.find(x);
            // the entry of this very word; the German list is in lower case (haus → Haus), but a verb form is
            // not a noun (habe is not die Habe, hast not die Hast)
            if (e == null || !(extra ? e.word.equals(x) : e.word.equalsIgnoreCase(x))) continue;
            if (l == Lang.DE && !e.word.equals(x) && GermanVerbs.isKnownForm(x)) continue;
            if (!extra && (!content(e) || STOP.contains(x.toLowerCase(Locale.ROOT)))) continue;
            String back = d.summary(e.word);
            if (WordQuiz.shown(back).isEmpty() || !Text.hasPersian(back)) continue;
            r = w == null ? -1 : w.rank(e.word);
            if (extra) r = CourseWords.place(x, r);
            // (without the word ranks nothing is known to be rare)
            if (!inTheme && !CourseWords.taught(l, level, e.word, w == null ? 0 : r)) continue;
            ranked.add(new Object[]{e.word, back, r < 0 ? Integer.MAX_VALUE : r});
        }
        ranked.sort((a, b) -> Integer.compare((Integer) a[2], (Integer) b[2]));
        // a set: a level has thousands of words, a list's contains() made this quadratic
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Object[] r : ranked) {
            String word = (String) r[0];
            if (!seen.add(WordState.key(l, word))) continue;         // morgen and der Morgen are two words
            Nouns.Info n = oneGender(l, word, nouns);
            boolean noun = n != null;
            String display = noun ? n.articles() + " " + n.afterArticle(n.noun) : word;
            String pos = firstPos(d.find(word));
            boolean v = !noun && "verb".equals(pos) && (l != Lang.DE || Character.isLowerCase(word.charAt(0)))
                    && (verb == null || verb.test(l, word)) && Conjugation.of(l, word.toLowerCase(Locale.ROOT)) != null;
            out.add(new Entry(word, display, (String) r[1], noun, v));
        }
        if (themed.isEmpty()) return out;
        List<Entry> first = new ArrayList<>(Collections.nCopies(themed.size(), (Entry) null)), rest = new ArrayList<>();
        for (Entry e : out) {
            Object[] t = themed.get(WordState.key(l, e.word));
            if (t == null) {
                rest.add(e);
                continue;
            }
            String own = themes.meaning(l, e.word);                       // what a beginner needs of it, not every meaning
            String article = themes.withArticle(l, e.word);
            // (dress is taught as das Kleid here: no question about its forms as a verb)
            boolean noun = e.noun || article != null, v = e.verb && !(l == Lang.EN && own != null && Character.isUpperCase(own.charAt(own.indexOf('\n') + 1)));
            Entry x = own == null ? e : new Entry(e.word, article == null ? e.display : article, own, noun, v);
            x.theme = (String) t[1];
            first.set((Integer) t[2], x);
        }
        first.removeIf(e -> e == null);
        first.addAll(rest);
        return first;
    }

    /** Forms of articles and pronouns the level lists keep as words; they are learned in sentences. */
    private static final List<String> STOP = java.util.Arrays.asList("einen", "einem", "einer", "eines", "dem", "den",
            "des", "ihm", "ihn", "ihnen", "dir", "mir", "mich", "dich", "uns", "euch", "sich", "dessen", "deren",
            // conjunctions the dictionary also has as names (die Oder, a river)
            "oder", "und", "aber", "denn", "sondern", "weil", "dass", "ob", "als");

    /** The first word kind of a dictionary entry ("noun", "verb" …), or "". */
    static String firstPos(Dict.Entry e) {
        if (e == null) return "";
        for (List<Lookup.Sense> senses : e.targets.values())
            if (!senses.isEmpty() && senses.get(0).pos != null) return senses.get(0).pos.toLowerCase(Locale.ROOT);
        return "";
    }

    /**
     * A word that means a thing, an action or a quality (noun, verb, adjective, adverb, a greeting) — not
     * an article, pronoun, preposition or conjunction, which have no meaning of their own to learn alone.
     */
    static boolean content(Dict.Entry e) {
        String p = firstPos(e);
        return p.equals("noun") || p.equals("verb") || p.equals("adjective") || p.equals("adverb")
                || p.equals("interjection") || p.equals("phrase") || p.equals("numeral") || p.equals("number");
    }

    /** The level's words in course order (most common first), split in units. */
    static List<List<Entry>> units(List<Entry> levelWords) {
        List<List<Entry>> out = new ArrayList<>();
        for (int i = 0; i < levelWords.size(); i += UNIT)
            out.add(new ArrayList<>(levelWords.subList(i, Math.min(levelWords.size(), i + UNIT))));
        return out;
    }

    /**
     * The level's words for this learner: those met already in the order they were met, then the others in course order.
     * So the units fill one after the other whatever else brought a word (a saved word, My class), a unit reached is
     * never lost, and a change of the word lists throws nobody back: {@code formerly} tells a word Learn taught at this
     * level before (it keeps its place among those met though it is not taught any more).
     */
    List<Entry> arranged(Lang l, List<Entry> levelWords, java.util.function.Predicate<String> formerly) {
        Map<String, Entry> byKey = new LinkedHashMap<>();
        for (Entry e : levelWords) byKey.putIfAbsent(WordState.key(l, e.word), e);
        List<Entry> out = new ArrayList<>(byKey.size());
        for (WordState s : words.values()) {
            if (s.lang != l || s.visitor) continue;
            Entry e = byKey.remove(s.key());
            if (e == null && s.introduced > 0 && formerly != null && formerly.test(s.word))
                e = new Entry(s.word, s.display, s.back, s.noun, s.verb);
            if (e != null) out.add(e);
        }
        out.addAll(byKey.values());
        return out;
    }

    /** How far a unit is: words that reached the "write it" stage, of all. */
    int unitDone(Lang l, List<Entry> unit) {
        return unitDone(l, unit, null);
    }

    /**
     * As above; a word met whose card the learner took out of the saved words ({@code saved} false for it) is never
     * asked again: it counts as done, or its unit would stay open for good.
     */
    int unitDone(Lang l, List<Entry> unit, java.util.function.Predicate<String> saved) {
        int n = 0;
        for (Entry e : unit) {
            WordState s = state(l, e.word);
            if (s != null && (s.stage >= LEARNED_STAGE || saved != null && !saved.test(e.word))) n++;
        }
        return n;
    }

    /**
     * The learner's unit: the first with a word not met yet, or the last. Meeting the words opens the next unit; writing
     * them comes with the reviews of the next days (waiting for it stopped the path for days, and a mistake in an old
     * word took it back).
     */
    int currentUnit(Lang l, List<List<Entry>> units) {
        for (int i = 0; i < units.size(); i++) if (introduced(l, units.get(i)) < units.get(i).size()) return i;
        return Math.max(0, units.size() - 1);
    }

    /** The first {@code max} words not met yet, in their order. */
    List<Entry> unmet(Lang l, List<Entry> levelWords, int max) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : levelWords) {
            if (out.size() >= max) break;
            if (state(l, e.word) == null) out.add(e);
        }
        return out;
    }

    /** Words of the level the learner has met. */
    int introduced(Lang l, List<Entry> levelWords) {
        int n = 0;
        for (Entry e : levelWords) if (state(l, e.word) != null) n++;
        return n;
    }

    // ------------------------------------------------------------------ a lesson

    static final class Exercise {
        final int kind;
        final WordState word;
        /** Buttons for a choice (meanings, words, articles); empty for writing and saying. */
        final List<String> choices;
        /** For a verb form: the person ("ich") and the tense, and the form asked for. */
        final String person, tense, form;
        /** Asked again after a mistake. */
        final boolean again;
        /** For a sentence with a gap: the sentence and its translations (null for the other kinds). */
        final Stories.Line line;

        Exercise(int kind, WordState word, List<String> choices, String person, String tense, String form, boolean again) {
            this(kind, word, choices, person, tense, form, again, null);
        }

        Exercise(int kind, WordState word, List<String> choices, String person, String tense, String form, boolean again,
                 Stories.Line line) {
            this.kind = kind;
            this.word = word;
            this.choices = choices;
            this.person = person;
            this.tense = tense;
            this.form = form;
            this.again = again;
            this.line = line;
        }

        Exercise repeat() {
            return new Exercise(kind, word, choices, person, tense, form, true, line);
        }
    }

    /**
     * Today's lesson: due words (up to 6), weak words (up to 3), and the new words still allowed today from
     * {@code unit} (introduced, then practised later in the lesson): a unit's words, or the next words not met. The
     * words due are the course's and the learner's own saved ones, as states. {@code pool} gives the wrong choices.
     */
    List<Exercise> lesson(Lang l, List<Entry> unit, List<WordState> due, List<Entry> pool, long now, Random rnd) {
        newDay(l, now);
        List<Exercise> first = new ArrayList<>(), later = new ArrayList<>();
        List<String> used = new ArrayList<>();
        // 1. due words
        List<Exercise> counted = new ArrayList<>();
        for (WordState s : due) {
            if (used.size() >= 6) break;
            if (used.contains(s.key())) continue;
            used.add(s.key());
            Exercise e = practise(s, pool, rnd);
            first.add(e);
            if (!recalls(e.kind)) counted.add(recall(s, pool, rnd));      // its article put right, and the word recalled
        }
        // 2. weak words
        List<WordState> weak = new ArrayList<>();
        for (WordState s : words.values())
            if (s.lang == l && !s.visitor && !s.book && s.mistakeCount() > 0 && s.stage < MASTERED && !used.contains(s.key())) weak.add(s);
        weak.sort((a, b) -> b.mistakeCount() - a.mistakeCount());
        for (WordState s : weak.subList(0, Math.min(3, weak.size()))) {
            used.add(s.key());
            first.add(practise(s, pool, rnd));
        }
        // 3. new words
        int allowed = newLeft(l);
        List<Exercise> intros = new ArrayList<>();
        for (Entry e : unit) {
            if (intros.size() >= allowed) break;
            // a saved word due today is asked above already, not introduced as well
            if (state(l, e.word) != null || used.contains(WordState.key(l, e.word))) continue;
            WordState s = fresh(l, e, now);
            intros.add(new Exercise(INTRO, s, Collections.emptyList(), "", "", "", false));
            later.add(new Exercise(CHOOSE_MEANING, s, meanings(s, pool, rnd), "", "", "", false));
            later.add(new Exercise(CHOOSE_WORD, s, wordChoices(s, pool, rnd), "", "", "", false));
        }
        // interleaved: a new word, something to recall, the next new word …; the new words' questions at the end
        List<Exercise> out = new ArrayList<>();
        int a = 0, b = 0;
        while (a < intros.size() || b < first.size()) {
            if (a < intros.size()) out.add(intros.get(a++));
            if (b < first.size()) out.add(first.get(b++));
        }
        // the meaning questions before the word questions, so a word is recognised before it is recalled
        for (Exercise e : later) if (e.kind == CHOOSE_MEANING) out.add(e);
        for (Exercise e : later) if (e.kind == CHOOSE_WORD) out.add(e);
        out.addAll(counted);
        return out;
    }

    /**
     * A lesson of new words only, chosen by the learner (My class's "Learn 8 words", "5 more new words"): no due or weak words and no
     * daily limit. The words come in groups of four: each introduced, then their meanings chosen; at the end each
     * word is chosen for its meaning (recalled once all are met). Words the course has met already are left out.
     */
    List<Exercise> newWordsLesson(Lang l, List<Entry> words, List<Entry> pool, long now, Random rnd) {
        newDay(l, now);
        List<Exercise> out = new ArrayList<>(), recall = new ArrayList<>();
        List<Exercise> intros = new ArrayList<>(), meanings = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (Entry e : words) {
            if (state(l, e.word) != null || !used.add(WordState.key(l, e.word))) continue;
            WordState s = fresh(l, e, now);
            intros.add(new Exercise(INTRO, s, Collections.emptyList(), "", "", "", false));
            meanings.add(new Exercise(CHOOSE_MEANING, s, meanings(s, pool, rnd), "", "", "", false));
            recall.add(new Exercise(CHOOSE_WORD, s, wordChoices(s, pool, rnd), "", "", "", false));
            if (intros.size() == 4) {
                out.addAll(intros);
                Collections.shuffle(meanings, rnd);
                out.addAll(meanings);
                intros.clear();
                meanings.clear();
            }
        }
        out.addAll(intros);
        Collections.shuffle(meanings, rnd);
        out.addAll(meanings);
        Collections.shuffle(recall, rnd);
        out.addAll(recall);
        return out;
    }

    /**
     * The review step of Learn's plan: the words due (in their order, the most overdue first), at most {@code max},
     * each practised by its kind of mistake or its stage, and asked so that a right answer shows the word is known (see
     * {@link #recalls}); now and then a verb known well is asked for a form too. No new words: a review only.
     */
    List<Exercise> review(List<WordState> due, List<Entry> pool, Random rnd, int max) {
        List<Exercise> out = new ArrayList<>(), after = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        int forms = 0;
        for (WordState s : due) {
            if (used.size() >= max) break;
            if (!used.add(s.key())) continue;
            Exercise e = practise(s, pool, rnd);
            out.add(e);
            if (!recalls(e.kind)) after.add(recall(s, pool, rnd));
            else if (forms < 3 && s.verb && s.stage >= LEARNED_STAGE && rnd.nextInt(3) == 0) {
                Exercise f = form(s, rnd);
                if (f != null) {
                    after.add(f);
                    forms++;
                }
            }
        }
        Collections.shuffle(after, rnd);
        out.addAll(after);
        return out;
    }

    /** As below, with no saved words told apart. */
    List<Exercise> drill(Lang l, int skill, List<WordState> extra, List<Entry> pool, Random rnd, int max) {
        return drill(l, skill, null, extra, pool, rnd, max);
    }

    /**
     * A lesson of one kind of practice: words with that kind of mistake first, then the learner's {@code saved} words
     * (those are the ones they want to learn; may be null), and only when these are not enough words already met and
     * the {@code extra} ones of the level.
     */
    List<Exercise> drill(Lang l, int skill, List<WordState> saved, List<WordState> extra, List<Entry> pool, Random rnd, int max) {
        List<WordState> list = new ArrayList<>();
        for (WordState s : words.values()) if (s.lang == l && !s.book && (skill < 0 ? s.mistakeCount() > 0 : s.mistakes[skill] > 0)) list.add(s);
        list.sort((a, b) -> b.mistakeCount() - a.mistakeCount());
        if (skill >= 0) {
            // each word once (a set, as the extra words can be thousands)
            java.util.Set<String> taken = new java.util.HashSet<>();
            for (WordState s : list) taken.add(s.key());
            List<WordState> own = new ArrayList<>(), rest = new ArrayList<>();
            if (saved != null) for (WordState s : saved) if (taken.add(s.key())) own.add(s);
            Collections.shuffle(own, rnd);
            list.addAll(own);
            for (WordState s : words.values()) if (s.lang == l && !s.book && taken.add(s.key())) rest.add(s);
            if (extra != null) for (WordState s : extra) if (taken.add(s.key())) rest.add(s);
            Collections.shuffle(rest, rnd);
            list.addAll(rest);
        }
        List<Exercise> out = new ArrayList<>();
        for (WordState s : list) {
            if (out.size() >= max) break;
            Exercise e;
            switch (skill) {
                case ARTICLE: e = s.noun ? new Exercise(ARTICLE_Q, s, ARTICLES, "", "", "", false) : null; break;
                case FORM: e = s.verb ? form(s, rnd) : null; break;
                case SPEAKING: e = new Exercise(SAY, s, Collections.emptyList(), "", "", "", false); break;
                case SPELLING: e = new Exercise(WRITE, s, Collections.emptyList(), "", "", "", false); break;
                default: e = practise(s, pool, rnd);
            }
            if (e != null) out.add(e);
        }
        return out;
    }

    static final List<String> ARTICLES = java.util.Arrays.asList("der", "die", "das");

    /** The exercise that moves this word on: by the kind of mistake made with it, else by its stage. */
    Exercise practise(WordState s, List<Entry> pool, Random rnd) {
        int weak = s.weakest();
        if (weak == ARTICLE && s.noun) return new Exercise(ARTICLE_Q, s, ARTICLES, "", "", "", false);
        if (weak == FORM && s.verb) {
            Exercise f = form(s, rnd);
            if (f != null) return f;
        }
        if (weak == SPEAKING && speaking) return new Exercise(SAY, s, Collections.emptyList(), "", "", "", false);
        return recall(s, pool, rnd);
    }

    /**
     * The same question for a learner who cannot speak now: the word typed instead. Others stay as they are.
     */
    Exercise silent(Exercise e) {
        return !spoken(e.kind) ? e : new Exercise(WRITE, e.word, Collections.emptyList(), "", "", "", e.again);
    }

    /**
     * A question whose right answer shows that the word is known: its meaning recognised (a new word), then the word
     * chosen, then typed. A word known well (stage 4 on) is recalled in turn from its meaning (said or typed), by ear,
     * and in a sentence, so that a review never only shows the word and its meaning.
     */
    Exercise recall(WordState s, List<Entry> pool, Random rnd) {
        int weak = s.weakest();
        if (weak == SPELLING) return new Exercise(WRITE, s, Collections.emptyList(), "", "", "", false);
        // the meaning was wrong: the meaning is asked, whatever the stage (else the word never leaves My mistakes)
        if (weak == MEANING) return new Exercise(CHOOSE_MEANING, s, meanings(s, pool, rnd), "", "", "", false);
        switch (Math.min(s.stage, 4)) {
            case 0: return new Exercise(CHOOSE_MEANING, s, meanings(s, pool, rnd), "", "", "", false);
            case 1:
                // now and then only heard: the meaning chosen by ear (the word is shown once answered)
                if (listening && rnd.nextInt(3) == 0) return new Exercise(LISTEN, s, meanings(s, pool, rnd, true), "", "", "", false);
                // the word chosen into a sentence half of the times there is one, else chosen for its meaning
                Exercise c = examples != null && rnd.nextBoolean() ? gap(s, GAP_CHOOSE, pool, rnd) : null;
                return c != null ? c : new Exercise(CHOOSE_WORD, s, wordChoices(s, pool, rnd), "", "", "", false);
            case 2: {
                // always typed (a right answer here makes the word "written right", see LEARNED_STAGE): into a
                // sentence half of the times there is one, else the word alone
                Exercise g = rnd.nextBoolean() ? gap(s, GAP_WRITE, pool, rnd) : null;
                return g != null ? g : new Exercise(WRITE, s, Collections.emptyList(), "", "", "", false);
            }
            case 3: {
                // the word typed into a sentence, in the form the sentence uses
                Exercise g = gap(s, GAP_WRITE, pool, rnd);
                return g != null ? g : new Exercise(WRITE, s, Collections.emptyList(), "", "", "", false);
            }
            default: {
                // in turn (each right answer moves it on), not at random: the same way does not come three times running
                int turn = s.right % 4;
                if (turn == 0 && speaking) return new Exercise(SAY_MEANING, s, Collections.emptyList(), "", "", "", false);
                if (turn == 1 && listening) return new Exercise(LISTEN, s, meanings(s, pool, rnd, true), "", "", "", false);
                Exercise g = turn == 2 ? gap(s, GAP_WRITE, pool, rnd) : null;
                return g != null ? g : new Exercise(WRITE, s, Collections.emptyList(), "", "", "", false);
            }
        }
    }

    /**
     * A sentence with the word left out ({@code kind} GAP_CHOOSE or GAP_WRITE), when {@link #examples} knows one
     * for it: the form asked for is the one the sentence uses (ging, Bücher, Manchmal at a sentence's start).
     * A German verb in two parts there (bin … gegangen, stehe … auf; see {@link VerbGap}) leaves two gaps and is
     * asked for whole. When the word's sentence has it in one word only, a sentence with it in two parts
     * ({@link #twoParts}) comes instead half of the times (always when the word's own sentence has no gap to
     * make). Null when there is none.
     */
    Exercise gap(WordState s, int kind, List<Entry> pool, Random rnd) {
        if (examples == null) return null;
        SentenceFinder.Found f;
        try {
            f = examples.apply(s);
        } catch (RuntimeException e) {
            return null;
        }
        Stories.Line line = f == null ? null : f.line;
        String form = line == null ? null : gapForm(line, f.forms);
        Conjugation verb = s.verb && s.lang == Lang.DE ? Conjugation.of(s.lang, s.word.toLowerCase(Locale.ROOT)) : null;
        String two = verb == null || line == null ? null : VerbGap.form(line.text, verb);
        if (two == null && verb != null && twoParts != null) {
            Stories.Line other;
            try {
                other = twoParts.apply(s);
            } catch (RuntimeException e) {
                other = null;
            }
            String otherForm = other == null ? null : VerbGap.form(other.text, verb);
            if (otherForm != null && (form == null || rnd.nextBoolean())) {
                line = other;
                two = otherForm;
            }
        }
        if (two != null) form = two;
        if (form == null) return null;
        List<String> choices = kind != GAP_CHOOSE ? Collections.<String>emptyList()
                : two != null ? VerbGap.choices(line.text, two, verb, rnd) : gapChoices(s, form, pool, rnd);
        if (kind == GAP_CHOOSE && choices.size() < 2) return null;
        return new Exercise(kind, s, choices, "", "", form, false, line);
    }

    /** The form of the word as the sentence has it (the first of {@code forms} found there), or null. */
    static String gapForm(Stories.Line line, List<String> forms) {
        if (line == null || forms == null || forms.isEmpty()) return null;
        int[] at = WordOfDay.place(line.text, forms);
        return at == null ? null : line.text.substring(at[0], at[1]);
    }

    /**
     * The sentence with its word left out: "Ich ___ nach Hause."; a verb in two parts with both left out:
     * "Gestern ___ ich ins Kino ___." (the sentence itself when the form is not in it).
     */
    static String gapped(String sentence, String form) {
        if (sentence == null) return "";
        if (VerbGap.twoPart(form)) return VerbGap.gapped(sentence, form);
        int[] at = WordOfDay.place(sentence, form);
        return at == null ? sentence : sentence.substring(0, at[0]) + "___" + sentence.substring(at[1]);
    }

    /**
     * Four words for a gap, one right ({@code form}): words of the same kind (nouns among nouns, verbs among verbs,
     * a verb in the same person and tense as the form when its table has it), written with a capital when the form
     * has one (a sentence's start), never one with the same meaning, in random order.
     */
    static List<String> gapChoices(WordState s, String form, List<Entry> pool, Random rnd) {
        List<String> out = new ArrayList<>();
        out.add(form);
        boolean capital = !form.isEmpty() && Character.isUpperCase(form.charAt(0));
        Conjugation mine = s.verb ? Conjugation.of(s.lang, s.word.toLowerCase(Locale.ROOT)) : null;
        List<Entry> p = new ArrayList<>(pool);
        Collections.shuffle(p, rnd);
        for (int pass = 0; pass < 2 && out.size() < 4; pass++) {
            for (Entry e : p) {
                if (out.size() >= 4) break;
                if (e.word.equalsIgnoreCase(s.word) || e.word.contains(" ")) continue;
                // a word with the same meaning (Oma for Großmutter) would fit the sentence too: not offered
                if (shares(e.back, s.back)) continue;
                if (pass == 0 && (e.noun != s.noun || e.verb != s.verb)) continue;
                String w = e.word;
                if (pass == 0 && mine != null && e.verb) {
                    String like = formLike(mine, form, Conjugation.of(s.lang, e.word.toLowerCase(Locale.ROOT)));
                    if (like != null) w = like;
                }
                if (capital && !w.isEmpty()) w = w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1);
                boolean dup = false;
                for (String o : out) dup |= o.equalsIgnoreCase(w);
                if (!dup) out.add(w);
            }
        }
        Collections.shuffle(out, rnd);
        return out;
    }

    /** {@code other}'s form in the tense and person where {@code mine} has {@code form} (one word each), or null. */
    static String formLike(Conjugation mine, String form, Conjugation other) {
        if (mine == null || other == null || form == null) return null;
        for (Conjugation.Tense t : mine.tenses) {
            for (int i = 0; i < t.forms.length; i++) {
                if (t.forms[i] == null || !t.forms[i].trim().equalsIgnoreCase(form)) continue;
                for (Conjugation.Tense o : other.tenses) {
                    if (!o.name.equals(t.name) || i >= o.forms.length || o.forms[i] == null) continue;
                    String f = o.forms[i].trim();
                    if (!f.isEmpty() && !f.contains(" ") && !f.equals("—")) return f;
                }
            }
        }
        return null;
    }

    /**
     * What a wrong choice means, to show the difference: for a meaning chosen (CHOOSE_MEANING, LISTEN) the word
     * of {@code pool} it belongs to; for a word chosen (CHOOSE_WORD, GAP_CHOOSE) its meaning. Null when not known.
     */
    static String meaningOfChoice(int kind, String choice, List<Entry> pool) {
        if (choice == null || pool == null) return null;
        boolean meaningChosen = kind == CHOOSE_MEANING || kind == LISTEN;
        if (!meaningChosen && kind != CHOOSE_WORD && kind != GAP_CHOOSE) return null;
        for (Entry e : pool) {
            if (meaningChosen) {
                if (WordQuiz.shown(e.back).equals(choice)) return e.display;
            } else if (e.display.equals(choice) || e.word.equalsIgnoreCase(choice)) {
                String m = WordQuiz.shown(e.back);
                return m.isEmpty() ? null : m;
            }
        }
        return null;
    }

    /** Verbs used of things and the weather, not of a person: asked with "es" (it), never "du regnest". */
    private static final java.util.Set<String> THIRD_PERSON = new java.util.HashSet<>(java.util.Arrays.asList(
            "regnen", "schneien", "hageln", "donnern", "blitzen", "geschehen", "passieren", "gelingen", "misslingen", "stattfinden",
            "vorkommen", "kosten", "schmecken", "gehören", "wehtun", "bedeuten", "stimmen", "fehlen", "dauern", "klappen", "gelten", "enthalten",
            "bestehen", "entstehen", "scheinen", "gefallen", "tauen", "dämmern",
            "rain", "snow", "happen", "cost", "matter", "seem", "occur", "belong", "contain", "consist", "exist"));

    /**
     * Whether a tense is asked at a level: German A1 and A2 the Präsens and the Perfekt, the Präteritum only of sein and
     * haben (at A2 of the modal verbs too: konnte, wollte), all three from B1; English A1 the present and was, were,
     * from A2 the past and the present perfect too.
     */
    static boolean tenseOf(Lang l, String level, String verb, String tense) {
        boolean a1 = "A1".equals(level), a2 = "A2".equals(level);
        if (tense.equals("Present")) return true;
        if (tense.equals("Perfect")) return l == Lang.DE ? !MODAL.contains(verb) || !a1 && !a2 : !a1;
        if (!tense.equals("Simple past")) return false;
        if (l != Lang.DE) return !a1 || verb.equals("be");
        return !a1 && !a2 || verb.equals("sein") || verb.equals("haben") || a2 && MODAL.contains(verb);
    }

    private static final List<String> MODAL = java.util.Arrays.asList("können", "müssen", "dürfen", "sollen", "wollen", "mögen");

    /** A form of the verb to type, in a tense of the learner's level ({@link #tenseOf}); null when there is none. */
    Exercise form(WordState s, Random rnd) {
        String verb = s.word.toLowerCase(Locale.ROOT);
        Conjugation c = Conjugation.of(s.lang, verb);
        if (c == null) return null;
        List<Conjugation.Tense> ok = new ArrayList<>();
        for (Conjugation.Tense t : c.tenses) if (tenseOf(s.lang, track(s.lang).level, verb, t.name)) ok.add(t);
        if (ok.isEmpty()) return null;
        Conjugation.Tense t = ok.get(rnd.nextInt(ok.size()));
        int p = THIRD_PERSON.contains(verb) && t.persons.length > 2 ? 2 : rnd.nextInt(t.persons.length);
        String f = t.form(p);
        if (f == null || f.isEmpty() || f.equals("—")) return null;
        // the tense as the lessons name it (Präsens, Perfekt), not in English
        String name = t.nativeName == null || t.nativeName.isEmpty() ? t.name : t.nativeName;
        return new Exercise(FORM_Q, s, Collections.emptyList(), t.persons[p], name, f, false);
    }

    /** The translation shown for a word: its Persian line when there is one. */
    static String meaning(WordState s) {
        return WordQuiz.shown(s.back);
    }

    /** Four meanings, one right, in random order. */
    static List<String> meanings(WordState s, List<Entry> pool, Random rnd) {
        return meanings(s, pool, rnd, false);
    }

    /** As above; of a word only {@code heard} none of a word that sounds the same (son, sun). */
    static List<String> meanings(WordState s, List<Entry> pool, Random rnd, boolean heard) {
        List<String> out = new ArrayList<>();
        String right = meaning(s);
        out.add(right);
        List<Entry> p = new ArrayList<>(pool);
        Collections.shuffle(p, rnd);
        // words of the same kind first: one verb among three nouns gives itself away by its Persian ending
        for (int pass = 0; pass < 2 && out.size() < 4; pass++) {
            for (Entry e : p) {
                if (out.size() >= 4) break;
                if (pass == 0 && (e.verb != s.verb || e.noun != s.noun)) continue;
                String m = WordQuiz.shown(e.back);
                if (m.isEmpty() || out.contains(m) || e.word.equalsIgnoreCase(s.word) || shares(e.back, s.back)) continue;
                if (heard && Homophones.alike(s.lang, s.word, e.word)) continue;
                out.add(m);
            }
        }
        Collections.shuffle(out, rnd);
        return out;
    }

    /** Four words, one right (nouns among nouns, with their articles), in random order. */
    static List<String> wordChoices(WordState s, List<Entry> pool, Random rnd) {
        List<String> out = new ArrayList<>();
        out.add(s.display);
        List<Entry> p = new ArrayList<>(pool);
        Collections.shuffle(p, rnd);
        for (int pass = 0; pass < 2 && out.size() < 4; pass++) {
            for (Entry e : p) {
                if (out.size() >= 4) break;
                if (pass == 0 && e.noun != s.noun) continue;                  // like with like first
                if (out.contains(e.display) || e.word.equalsIgnoreCase(s.word)) continue;
                // a word with the meaning shown (die Oma for die Großmutter) would be right too: not offered
                if (shares(e.back, s.back)) continue;
                out.add(e.display);
            }
        }
        Collections.shuffle(out, rnd);
        return out;
    }

    /** Words met, to practise again of one's own accord: the ones known least first, then those not seen for longest; at most {@code max}. */
    List<WordState> known(Lang l, int max) {
        List<WordState> out = new ArrayList<>();
        for (WordState s : words.values()) if (s.lang == l && !s.visitor) out.add(s);
        out.sort((a, b) -> a.stage != b.stage ? Integer.compare(a.stage, b.stage) : Long.compare(a.seen, b.seen));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** Whether two words, by their translations as saved, have a meaning in common: "ماشین، خودرو" and "خودرو". */
    static boolean shares(String back, String other) {
        java.util.Set<String> a = senses(back);
        a.retainAll(senses(other));
        return !a.isEmpty();
    }

    /** The single meanings of the translation shown, without what stands in brackets. */
    private static java.util.Set<String> senses(String back) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String p : WordQuiz.shown(back).replaceAll("\\([^)]*\\)", " ").split("[،,;؛/]")) {
            String x = Text.clean(p).toLowerCase(Locale.ROOT);
            if (!x.isEmpty()) out.add(x);
        }
        return out;
    }

    /**
     * Whether another word than the one asked was typed (or said) that has the meaning shown too: Wagen for Auto. It is
     * not wrong; the learner is told which word is wanted. The word is looked up in {@code pool}, else in the dictionary.
     * A form of the word asked (Häuser for Haus, went for go) is no other word.
     */
    static boolean alsoRight(WordState s, String typed, List<Entry> pool, Dict d, Nouns nouns) {
        String t = Text.clean(typed == null ? "" : typed).replaceFirst(s.lang == Lang.DE ? "(?i)^(der|die|das) " : "(?i)^(to|the|an?) ", "");
        String bare = Notebook.bareNoun(s.lang, s.word);
        if (t.isEmpty() || t.equalsIgnoreCase(s.word) || formOf(s, bare, t, nouns)) return false;
        // saved as "der Teil", typed "das Teil": right too; "die See" (the sea) is not for der See
        if (t.equalsIgnoreCase(bare)) return !CourseWords.twoNouns(bare);
        if (pool != null) for (Entry e : pool) if (e.word.equalsIgnoreCase(t) && shares(e.back, s.back)) return true;
        Dict.Entry e = d == null ? null : d.find(t);
        return e != null && e.word.equalsIgnoreCase(t) && shares(d.summary(e.word), s.back);
    }

    /** Whether {@code typed} (without article) is a form of the word ({@code bare}: without article): its plural, or a form of the verb. */
    private static boolean formOf(WordState s, String bare, String typed, Nouns nouns) {
        if (s.verb && WordQuiz.isForm(s.lang, s.word.toLowerCase(Locale.ROOT), WordQuiz.norm(s.lang, typed))) return true;
        if (s.lang == Lang.EN) return !s.word.contains(" ") && typed.equalsIgnoreCase(WordOfDay.englishPlural(s.word));
        Nouns.Info n = nouns == null || s.lang != Lang.DE ? null : nouns.exact(bare);
        if (n != null) for (String p : n.allPlurals()) if (p.equalsIgnoreCase(typed)) return true;
        return false;
    }

    /**
     * What may be typed for a word asked by its meaning: as it is shown; an English verb with "to" or without; a German noun
     * the course keeps without its article (two genders: der/das Teil; or no singular: die Leute) with each of its articles,
     * and one saved or shown with its article (der See, die Kinder, der Stift) without it.
     */
    static List<String> accepted(WordState s, Nouns nouns) {
        List<String> ok = new ArrayList<>();
        ok.add(s.display);
        if (s.lang == Lang.EN && s.verb && !s.display.startsWith("to ")) ok.add("to " + s.display);
        if (s.lang == Lang.EN && s.display.startsWith("to ") && s.display.length() > 3) ok.add(s.display.substring(3));
        String bare = Notebook.bareNoun(s.lang, s.word);
        if (!s.noun && !ok.contains(bare)) ok.add(bare);
        if (s.lang == Lang.DE && !s.noun && s.display.equals(s.word) && nouns != null && !s.word.isEmpty() && Character.isUpperCase(s.word.charAt(0))) {
            Nouns.Info n = nouns.exact(s.word);
            if (n != null && n.noun.equals(s.word)) for (String a : n.articles().split(" / ")) if (!a.isEmpty()) ok.add(a + " " + s.word);
        }
        return ok;
    }

    private WordState fresh(Lang l, Entry e, long now) {
        WordState s = new WordState();
        s.lang = l;
        s.word = e.word;
        s.display = e.display;
        s.back = e.back;
        s.noun = e.noun;
        s.verb = e.verb;
        s.introduced = now;
        return withPast(s, kept(l, e.word));
    }

    /** A word met for the first time (after its introduction): counted as one of today's new words. */
    void met(WordState s, long now) {
        met(s, now, true);
    }

    /**
     * As above; {@code count} false: a word the learner chose to learn outside the path (My class's "Learn 8 new
     * words"), not one of today's new words of the path (the path still has its own to learn today).
     */
    void met(WordState s, long now, boolean count) {
        WordState had = words.get(s.key());
        if (had != null && !had.visitor) return;
        s.visitor = false;
        words.remove(s.key());                    // (borrowed before: its place is the one it is met at)
        words.put(s.key(), s);
        newDay(s.lang, now);
        if (count) track(s.lang).newToday++;
        s.book = !count;
        s.seen = now;
    }

    /** An own saved word practised in a lesson becomes part of the course (its mistakes are kept). */
    WordState adopt(Lang l, String word, String display, String back, boolean noun, boolean verb) {
        return adopt(candidate(l, word, display, back, noun, verb));
    }

    /** Takes a word out again that joined by {@link #adopt} only, when nothing was answered on it since. */
    void unadopt(WordState s) {
        if (s.right == 0 && s.wrong == 0 && s.mistakeCount() == 0) words.remove(s.key(), s);
    }

    /**
     * An own saved word as a course word, without adding it to the course: the course's own state when it has
     * one, else a new one that joins only when it is answered ({@link #adopt(WordState)}), so that opening Learn
     * with words due does not change the course.
     */
    WordState candidate(Lang l, String word, String display, String back, boolean noun, boolean verb) {
        WordState s = state(l, word);
        return s != null ? s : withPast(loose(l, word, display, back, noun, verb), kept(l, word));
    }

    /** A word asked for itself, whatever the course has under its letters ({@link LearnDay#own}). */
    static WordState loose(Lang l, String word, String display, String back, boolean noun, boolean verb) {
        WordState s = new WordState();
        s.lang = l;
        s.word = word;
        s.display = display;
        s.back = back == null ? "" : back;
        s.noun = noun;
        s.verb = verb;
        s.stage = 1;
        return s;
    }

    /**
     * A word of the level for a drill: the course's own state when the learner has met it, else a borrowed one
     * ({@link WordState#visitor}) that never joins the course.
     */
    WordState visitor(Lang l, Entry e) {
        WordState s = kept(l, e.word);
        if (s != null) return s;
        s = candidate(l, e.word, e.display, e.back, e.noun, e.verb);
        s.visitor = true;
        return s;
    }

    /** A word practised joins the course; the state kept is returned (the course's own when it had one already). */
    WordState adopt(WordState s) {
        WordState had = words.get(s.key());
        if (had != null && !had.visitor) return had;
        s.visitor = false;
        words.put(s.key(), s);
        return s;
    }

    /** The skill an exercise tests. */
    static int skill(int kind) {
        switch (kind) {
            case WRITE:
            case GAP_WRITE: return SPELLING;
            case ARTICLE_Q: return ARTICLE;
            case FORM_Q: return FORM;
            case SAY: return SPEAKING;
            default: return MEANING;
        }
    }

    /**
     * An answer. Right: one stage up (once per lesson for each word, so a word is not "learned" in one
     * sitting), and an old mistake of that kind is forgiven; ALMOST counts right but keeps a spelling note;
     * wrong: a stage back and a mistake of that kind. The article, a verb form and reading aloud leave the stage as it
     * is ({@link #recalls}): one of three articles guessed is no word learned, and a wrong one no word forgotten.
     */
    void answer(Exercise e, int verdict, boolean firstThisLesson, long now) {
        answer(e, verdict, firstThisLesson, now, skill(e.kind));
    }

    /** As above, the mistake (or the slip) of another kind than the exercise's own: the wrong article of a word typed. */
    void answer(Exercise e, int verdict, boolean firstThisLesson, long now, int skill) {
        e.word.book = false;                      // (a lesson of My class marks it again)
        judge(e, verdict, firstThisLesson, now, skill);
        keep(e.word);
    }

    /**
     * What happened to the level's words outside Learn, taken over before the plan is drawn. A word reviewed in Practice,
     * the widget or the reminder until its next review is a week away is known here too (stage 3). A word begun only by an
     * answer given outside Learn and not saved is never due: it counts as borrowed again, so Learn introduces it.
     * {@code card} gives a word's card in the saved words (null: none).
     */
    void settle(Lang l, List<Entry> levelWords, java.util.function.Function<String, Notebook.Card> card) {
        for (Entry e : levelWords) {
            WordState s = state(l, e.word);
            if (s == null) continue;
            Notebook.Card c = card.apply(e.word);
            if (c != null && c.saved) raise(s, c);
            else if (s.introduced == 0 && s.stage < LEARNED_STAGE) {
                s.visitor = true;
                keep(s);
            }
        }
    }

    /** A word whose card is known ({@link ClassPlan#KNOWN_DAYS} to its next review) has at least the stage of a word written right. */
    static void raise(WordState s, Notebook.Card c) {
        if (c != null && c.reps > 0 && c.interval >= ClassPlan.KNOWN_DAYS) s.stage = Math.max(s.stage, LEARNED_STAGE);
    }

    /** A borrowed word is kept while it has a mistake (My mistakes), and gone once it is put right. */
    void keep(WordState s) {
        if (!s.visitor) return;
        if (s.mistakeCount() > 0) words.putIfAbsent(s.key(), s);
        else words.remove(s.key(), s);
    }

    private static void judge(Exercise e, int verdict, boolean firstThisLesson, long now, int skill) {
        WordState s = e.word;
        s.seen = now;
        if (verdict == WordQuiz.WRONG) {
            s.wrong++;
            s.mistakes[skill]++;
            // the word right with another article: the article is practised, the word is not forgotten
            if (recalls(e.kind) && skill != ARTICLE) s.stage = Math.max(0, s.stage - 1);
            return;
        }
        s.right++;
        // a kind of mistake that can no longer be asked about (no noun, no verb forms) does not keep the word for ever
        if (!s.noun) s.mistakes[ARTICLE] = 0;
        if (!s.verb) s.mistakes[FORM] = 0;
        if (verdict == WordQuiz.ALMOST && (skill == SPELLING || skill == ARTICLE)) s.mistakes[skill] = Math.max(1, s.mistakes[skill]);
        else if (s.mistakes[skill] > 0) s.mistakes[skill]--;
        if (firstThisLesson && !e.again && recalls(e.kind)) s.stage = Math.min(MASTERED, s.stage + 1);
    }

    /** "Move up?" is offered from this many words of the level met (five units) on, and once a week at most. */
    static final int UP_WORDS = 5 * UNIT, UP_DAYS = 7;

    /**
     * The end of a lesson: how it went decides tomorrow's new words — fewer after two hard lessons (not under 3), one
     * more after two easy ones, up to the number the learner chose. {@code met}: words of the level met so far. Returns
     * true when the level looks too easy: five lessons with 95 % right and {@link #UP_WORDS} words met; not again within
     * {@link #UP_DAYS} days.
     */
    boolean finished(Lang l, int rightPercent, int met, long now) {
        Track t = track(l);
        counted(l, now);
        t.recent.add(rightPercent);
        while (t.recent.size() > 5) t.recent.remove(0);
        int n = t.recent.size();
        if (n >= 2 && t.recent.get(n - 1) < 60 && t.recent.get(n - 2) < 60) t.dailyNew = Math.min(t.dailyNew, Math.max(3, t.dailyNew - 2));
        else if (n >= 2 && t.recent.get(n - 1) >= 90 && t.recent.get(n - 2) >= 90) t.dailyNew = Math.min(t.most, t.dailyNew + 1);
        boolean easy = n == 5 && met >= UP_WORDS && Collections.min(t.recent) >= 95;
        if (!easy || t.upAsked >= 0 && t.day - t.upAsked < UP_DAYS) return false;
        t.upAsked = t.day;
        return true;
    }

    /**
     * A lesson of today's plan done, counted only (the review step: how well known words went says nothing about
     * how many new words a day suit the learner, nor about the level).
     */
    void counted(Lang l, long now) {
        newDay(l, now);
        track(l).lessonsToday++;
    }

    /** The stage from which a word counts as learned: written right at least once (as for a unit's progress). */
    static final int LEARNED_STAGE = 3;

    /**
     * Words of {@code l} learned ({@link #LEARNED_STAGE} or further) by level, the levels in order (A1 first);
     * {@code levelOf} gives a word's level (null: not counted). Read only.
     */
    Map<String, Integer> learnedByLevel(Lang l, java.util.function.Function<String, String> levelOf) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        for (WordState s : words.values()) {
            if (s.lang != l || s.visitor || s.stage < LEARNED_STAGE) continue;
            String level = levelOf.apply(s.word);
            if (level != null && !level.isEmpty()) out.merge(level, 1, Integer::sum);
        }
        return out;
    }

    /** The words with mistakes, most first. */
    List<WordState> weak(Lang l) {
        List<WordState> out = new ArrayList<>();
        for (WordState s : words.values()) if (s.lang == l && !s.book && s.mistakeCount() > 0) out.add(s);
        out.sort((a, b) -> b.mistakeCount() - a.mistakeCount());
        return out;
    }

    // ------------------------------------------------------------------ the file

    void save() {
        if (file == null) return;
        FileStore.save(file, toJson());           // a failure is remembered and shown once
    }

    String toJson() {
        StringBuilder b = new StringBuilder("{\"learning\":").append(Json.quote(learning.code)).append(",\"tracks\":{");
        boolean first = true;
        for (Map.Entry<Lang, Track> e : tracks.entrySet()) {
            Track t = e.getValue();
            if (!first) b.append(',');
            first = false;
            b.append(Json.quote(e.getKey().code)).append(":{\"level\":").append(Json.quote(t.level))
                    .append(",\"new\":").append(t.dailyNew).append(",\"most\":").append(t.most).append(",\"day\":").append(t.day)
                    .append(",\"newToday\":").append(t.newToday).append(",\"limit\":").append(t.limit)
                    .append(",\"cut\":").append(t.cut ? 1 : 0).append(",\"own\":").append(t.ownToday)
                    .append(",\"lessons\":").append(t.lessonsToday).append(",\"up\":").append(t.upAsked).append(t.chosen ? ",\"chosen\":1" : "")
                    .append(",\"recent\":[");
            for (int i = 0; i < t.recent.size(); i++) b.append(i > 0 ? "," : "").append(t.recent.get(i));
            b.append("]}");
        }
        b.append("},\"words\":[");
        first = true;
        for (WordState s : words.values()) {
            if (s.visitor && s.mistakeCount() == 0) continue;
            if (!first) b.append(',');
            first = false;
            b.append("{\"l\":").append(Json.quote(s.lang.code)).append(",\"w\":").append(Json.quote(s.word))
                    .append(",\"d\":").append(Json.quote(s.display)).append(",\"b\":").append(Json.quote(s.back))
                    .append(",\"s\":").append(s.stage).append(",\"r\":").append(s.right).append(",\"x\":").append(s.wrong)
                    .append(",\"i\":").append(s.introduced).append(",\"t\":").append(s.seen)
                    .append(",\"n\":").append(s.noun ? 1 : 0).append(",\"v\":").append(s.verb ? 1 : 0).append(s.visitor ? ",\"o\":1" : "").append(s.book ? ",\"c\":1" : "").append(",\"m\":[");
            for (int i = 0; i < SKILLS; i++) b.append(i > 0 ? "," : "").append(s.mistakes[i]);
            b.append("]}");
        }
        return b.append("]}").toString();
    }

    /**
     * Adds a backup's learning plan: a word missing here is added, a word both have keeps the state that got
     * further; a language not learned here takes the backup's plan; of two levels the higher one stays; the new words a
     * day are the backup's unless a number was chosen on this phone. Nothing is removed.
     */
    void merge(String json) {
        merge(json, java.util.Collections.emptySet());
    }

    /** As above; {@code stays}: the languages whose level on this phone was chosen and stays, also below the backup's. */
    void merge(String json, java.util.Set<Lang> stays) {
        Course other = new Course(null);
        try {
            other.read(json);
        } catch (RuntimeException e) {
            return;         // a damaged plan in the backup: this phone's plan stays as it is
        }
        boolean fresh = words.isEmpty();
        java.util.Set<Lang> learned = java.util.EnumSet.noneOf(Lang.class);      // the languages with words met here
        for (WordState s : words.values()) if (!s.visitor) learned.add(s.lang);
        for (WordState o : other.words.values()) {
            WordState s = words.get(o.key());
            if (s != null && s.visitor != o.visitor) {          // the one that joined the course stands
                if (s.visitor) words.put(o.key(), withPast(o, s));
                continue;
            }
            // the state with more answers is the newer one (answers only add up; the stage also goes back)
            int mine = s == null ? -1 : s.right + s.wrong, theirs = o.right + o.wrong;
            if (s == null || theirs > mine || theirs == mine && o.stage > s.stage) words.put(o.key(), o);
        }
        for (Map.Entry<Lang, Track> e : other.tracks.entrySet()) {
            Track t = tracks.get(e.getKey()), o = e.getValue();
            if (t == null) {
                tracks.put(e.getKey(), o);
                continue;
            }
            // (a number other than the app's own was chosen, also in a plan from before "chosen" was kept)
            boolean number = t.chosen || t.most != MOST;
            if (!learned.contains(e.getKey())) {
                // no word met here yet: the backup's plan as it was, but never a lower level or another number than chosen here
                tracks.put(e.getKey(), o);
                if (t.level.compareTo(o.level) > 0) setLevel(e.getKey(), t.level);
                if (number) chooseDaily(e.getKey(), t.most);
                continue;
            }
            if (o.level.compareTo(t.level) > 0 && !stays.contains(e.getKey())) {
                setLevel(e.getKey(), o.level);
                t.recent.addAll(o.recent);                  // how the lessons of that level went
                t.upAsked = o.upAsked;
            }
            if (!number && (o.chosen || o.most != MOST)) {
                t.most = o.most;
                t.dailyNew = o.dailyNew;
                t.chosen = o.chosen;
                t.limit = -1;                               // today's number is counted anew
            }
        }
        if (fresh) learning = other.learning;
        save();
    }

    private void read(String json) {
        Map<String, Object> m = Json.obj(Json.parse(json));
        if (m == null) throw new IllegalArgumentException("not a course");     // kept aside as a damaged file
        Lang l = Lang.of(Json.str(m, "learning"));
        if (l != null && l != Lang.FA) learning = l;
        Map<String, Object> ts = Json.obj(m.get("tracks"));
        if (ts != null) {
            for (Map.Entry<String, Object> e : ts.entrySet()) {
                Lang tl = Lang.of(e.getKey());
                Map<String, Object> x = Json.obj(e.getValue());
                if (tl == null || x == null) continue;
                Track t = track(tl);
                String lv = Json.str(x, "level");
                if (lv != null) t.level = lv;
                t.dailyNew = (int) Json.num(x, "new", 5);
                // before 2.04 the number went up and down by itself: a low one was not the learner's wish
                t.most = (int) Json.num(x, "most", Math.max(5, t.dailyNew));
                t.chosen = Json.num(x, "chosen", 0) > 0;
                t.limit = (int) Json.num(x, "limit", -1);
                t.cut = Json.num(x, "cut", 0) > 0;
                t.ownToday = (int) Json.num(x, "own", 0);
                t.upAsked = (long) Json.num(x, "up", -1);
                t.day = (long) Json.num(x, "day", -1);
                t.newToday = (int) Json.num(x, "newToday", 0);
                t.lessonsToday = (int) Json.num(x, "lessons", 0);
                List<Object> r = Json.arr(x, "recent");
                if (r != null) for (Object o : r) if (o instanceof Number) t.recent.add(((Number) o).intValue());
            }
        }
        List<Object> ws = Json.arr(m, "words");
        if (ws == null) return;
        for (Object o : ws) {
            Map<String, Object> x = Json.obj(o);
            Lang wl = x == null ? null : Lang.of(Json.str(x, "l"));
            String w = x == null ? null : Json.str(x, "w");
            if (wl == null || w == null) continue;
            WordState s = new WordState();
            s.lang = wl;
            s.word = w;
            s.display = Json.str(x, "d") == null ? w : Json.str(x, "d");
            s.back = Json.str(x, "b") == null ? "" : Json.str(x, "b");
            s.stage = (int) Json.num(x, "s", 0);
            s.right = (int) Json.num(x, "r", 0);
            s.wrong = (int) Json.num(x, "x", 0);
            s.introduced = (long) Json.num(x, "i", 0);
            s.seen = (long) Json.num(x, "t", 0);
            s.noun = Json.num(x, "n", 0) == 1;
            s.verb = Json.num(x, "v", 0) == 1;
            s.visitor = Json.num(x, "o", 0) == 1;
            s.book = Json.num(x, "c", 0) == 1;
            List<Object> mm = Json.arr(x, "m");
            if (mm != null) for (int i = 0; i < Math.min(SKILLS, mm.size()); i++)
                if (mm.get(i) instanceof Number) s.mistakes[i] = ((Number) mm.get(i)).intValue();
            words.put(s.key(), s);
        }
    }
}
