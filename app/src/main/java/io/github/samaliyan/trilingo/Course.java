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
 * The learning plan: a course through the words of a level (German or English A1 … C1), most common first,
 * in units of {@value #UNIT} words. Every day a lesson is built for the learner:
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
            GAP_CHOOSE = 7, GAP_WRITE = 8, LISTEN = 9;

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

    /** A learner's settings and recent results in one language. */
    static final class Track {
        String level = "A1";
        int dailyNew = 5;
        long day = -1;
        int newToday, lessonsToday;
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
        }
    }

    // ------------------------------------------------------------------ the units of a level

    /** A word of the level list with what the course needs to teach it. */
    static final class Entry {
        final String word, display, back;
        final boolean noun, verb;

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
        List<Entry> out = new ArrayList<>();
        if (lv == null || d == null) return out;
        List<String> list = lv.words(level);
        List<Object[]> ranked = new ArrayList<>();
        for (String x : list) {
            Dict.Entry e = d.find(x);
            // the entry of this very word; the German list is in lower case (haus → Haus), but a verb form is
            // not a noun (habe is not die Habe, hast not die Hast)
            if (e == null || !e.word.equalsIgnoreCase(x)) continue;
            if (l == Lang.DE && !e.word.equals(x) && GermanVerbs.isKnownForm(x)) continue;
            if (!content(e) || STOP.contains(x.toLowerCase(Locale.ROOT))) continue;
            String back = d.summary(e.word);
            if (WordQuiz.shown(back).isEmpty() || !Text.hasPersian(back)) continue;
            int r = w == null ? -1 : w.rank(e.word);
            ranked.add(new Object[]{e.word, back, r < 0 ? Integer.MAX_VALUE : r});
        }
        ranked.sort((a, b) -> Integer.compare((Integer) a[2], (Integer) b[2]));
        // a set: a level has thousands of words, a list's contains() made this quadratic
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Object[] r : ranked) {
            String word = (String) r[0];
            if (!seen.add(word.toLowerCase(Locale.ROOT))) continue;
            Nouns.Info n = l == Lang.DE && nouns != null && Character.isUpperCase(word.charAt(0)) ? nouns.exact(word) : null;
            boolean noun = n != null && n.genders.size() == 1;
            String display = noun ? n.articles() + " " + n.noun : word;
            String pos = firstPos(d.find(word));
            boolean v = !noun && "verb".equals(pos) && (l != Lang.DE || Character.isLowerCase(word.charAt(0)))
                    && (verb == null || verb.test(l, word)) && Conjugation.of(l, word.toLowerCase(Locale.ROOT)) != null;
            out.add(new Entry(word, display, (String) r[1], noun, v));
        }
        return out;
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

    /** How far a unit is: words that reached the "write it" stage, of all. */
    int unitDone(Lang l, List<Entry> unit) {
        int n = 0;
        for (Entry e : unit) {
            WordState s = state(l, e.word);
            if (s != null && s.stage >= LEARNED_STAGE) n++;
        }
        return n;
    }

    /** The first unit not finished (all its words written right at least once), or the last. */
    int currentUnit(Lang l, List<List<Entry>> units) {
        for (int i = 0; i < units.size(); i++) if (unitDone(l, units.get(i)) < units.get(i).size()) return i;
        return Math.max(0, units.size() - 1);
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
     * {@code unit} (introduced, then practised later in the lesson). {@code own} are the learner's own saved
     * words due in this language, as states (they are practised too). {@code pool} gives the wrong choices.
     */
    List<Exercise> lesson(Lang l, List<Entry> unit, List<WordState> due, List<Entry> pool, long now, Random rnd) {
        newDay(l, now);
        Track t = track(l);
        List<Exercise> first = new ArrayList<>(), later = new ArrayList<>();
        List<String> used = new ArrayList<>();
        // 1. due words
        for (WordState s : due) {
            if (used.size() >= 6) break;
            if (used.contains(s.key())) continue;
            used.add(s.key());
            first.add(practise(s, pool, rnd));
        }
        // 2. weak words
        List<WordState> weak = new ArrayList<>();
        for (WordState s : words.values())
            if (s.lang == l && !s.visitor && s.mistakeCount() > 0 && s.stage < MASTERED && !used.contains(s.key())) weak.add(s);
        weak.sort((a, b) -> b.mistakeCount() - a.mistakeCount());
        for (WordState s : weak.subList(0, Math.min(3, weak.size()))) {
            used.add(s.key());
            first.add(practise(s, pool, rnd));
        }
        // 3. new words
        int allowed = Math.max(0, t.dailyNew - t.newToday);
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
        return out;
    }

    /**
     * A lesson of new words only, chosen by the learner (My class's "Learn 8 words"): no due or weak words and no
     * daily limit. The words come in groups of four: each introduced, then their meanings chosen; at the end each
     * word is chosen for its meaning (recalled once all are met). Words the course has met already are left out.
     */
    List<Exercise> newWordsLesson(Lang l, List<Entry> words, List<Entry> pool, long now, Random rnd) {
        newDay(l, now);
        List<Exercise> out = new ArrayList<>(), recall = new ArrayList<>();
        List<Exercise> intros = new ArrayList<>(), meanings = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (Entry e : words) {
            if (state(l, e.word) != null || !used.add(e.word.toLowerCase(Locale.ROOT))) continue;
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
     * each practised once by its stage or its kind of mistake. No new words: a review only.
     */
    List<Exercise> review(List<WordState> due, List<Entry> pool, Random rnd, int max) {
        List<Exercise> out = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (WordState s : due) {
            if (out.size() >= max) break;
            if (!used.add(s.key())) continue;
            Exercise e = practise(s, pool, rnd);
            if (e != null) out.add(e);
        }
        return out;
    }

    /** A lesson of one kind of practice: words with that kind of mistake first, then words already met. */
    List<Exercise> drill(Lang l, int skill, List<WordState> extra, List<Entry> pool, Random rnd, int max) {
        List<WordState> list = new ArrayList<>();
        for (WordState s : words.values()) if (s.lang == l && (skill < 0 ? s.mistakeCount() > 0 : s.mistakes[skill] > 0)) list.add(s);
        list.sort((a, b) -> b.mistakeCount() - a.mistakeCount());
        if (skill >= 0) {
            // each word once (a set, as the extra words can be thousands)
            java.util.Set<String> taken = new java.util.HashSet<>();
            for (WordState s : list) taken.add(s.key());
            List<WordState> rest = new ArrayList<>();
            for (WordState s : words.values()) if (s.lang == l && taken.add(s.key())) rest.add(s);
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

    /** The exercise that moves this word on: by its stage, or by the kind of mistake made with it. */
    Exercise practise(WordState s, List<Entry> pool, Random rnd) {
        int weak = s.weakest();
        if (weak == ARTICLE && s.noun) return new Exercise(ARTICLE_Q, s, ARTICLES, "", "", "", false);
        if (weak == FORM && s.verb) {
            Exercise f = form(s, rnd);
            if (f != null) return f;
        }
        if (weak == SPELLING) return new Exercise(WRITE, s, Collections.emptyList(), "", "", "", false);
        if (weak == SPEAKING) return new Exercise(SAY, s, Collections.emptyList(), "", "", "", false);
        // the meaning was wrong: the meaning is asked, whatever the stage (else the word never leaves My mistakes)
        if (weak == MEANING) return new Exercise(CHOOSE_MEANING, s, meanings(s, pool, rnd), "", "", "", false);
        switch (Math.min(s.stage, 4)) {
            case 0: return new Exercise(CHOOSE_MEANING, s, meanings(s, pool, rnd), "", "", "", false);
            case 1:
                // now and then only heard: the meaning chosen by ear (the word is shown once answered)
                if (listening && rnd.nextInt(3) == 0) return new Exercise(LISTEN, s, meanings(s, pool, rnd), "", "", "", false);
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
                if (s.noun) return new Exercise(ARTICLE_Q, s, ARTICLES, "", "", "", false);
                // the word typed into a sentence, in the form the sentence uses
                Exercise g = !s.verb || rnd.nextBoolean() ? gap(s, GAP_WRITE, pool, rnd) : null;
                if (g != null) return g;
                if (s.verb) {
                    Exercise f = form(s, rnd);
                    if (f != null) return f;
                }
                return new Exercise(WRITE, s, Collections.emptyList(), "", "", "", false);
            }
            default: return new Exercise(SAY, s, Collections.emptyList(), "", "", "", false);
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
                // a word with the very meaning (Oma for Großmutter) would fit the sentence too: not offered
                if (WordQuiz.shown(e.back).equals(meaning(s))) continue;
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

    private static Exercise form(WordState s, Random rnd) {
        Conjugation c = Conjugation.of(s.lang, s.word.toLowerCase(Locale.ROOT));
        if (c == null) return null;
        List<Conjugation.Tense> ok = new ArrayList<>();
        for (Conjugation.Tense t : c.tenses)
            if (t.name.equals("Present") || t.name.equals("Simple past") || t.name.equals("Perfect")) ok.add(t);
        if (ok.isEmpty()) return null;
        Conjugation.Tense t = ok.get(rnd.nextInt(ok.size()));
        int p = rnd.nextInt(t.persons.length);
        String f = t.form(p);
        if (f == null || f.isEmpty() || f.equals("—")) return null;
        return new Exercise(FORM_Q, s, Collections.emptyList(), t.persons[p], t.name, f, false);
    }

    /** The translation shown for a word: its Persian line when there is one. */
    static String meaning(WordState s) {
        return WordQuiz.shown(s.back);
    }

    /** Four meanings, one right, in random order. */
    static List<String> meanings(WordState s, List<Entry> pool, Random rnd) {
        List<String> out = new ArrayList<>();
        String right = meaning(s);
        out.add(right);
        List<Entry> p = new ArrayList<>(pool);
        Collections.shuffle(p, rnd);
        for (Entry e : p) {
            if (out.size() >= 4) break;
            String m = WordQuiz.shown(e.back);
            if (m.isEmpty() || out.contains(m) || e.word.equalsIgnoreCase(s.word)) continue;
            out.add(m);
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
                // a word with the very meaning shown (die Oma for die Großmutter) would be right too: not offered
                if (WordQuiz.shown(e.back).equals(meaning(s))) continue;
                out.add(e.display);
            }
        }
        Collections.shuffle(out, rnd);
        return out;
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
        words.put(s.key(), s);
        newDay(s.lang, now);
        if (count) track(s.lang).newToday++;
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
        if (s != null) return s;
        s = new WordState();
        s.lang = l;
        s.word = word;
        s.display = display;
        s.back = back == null ? "" : back;
        s.noun = noun;
        s.verb = verb;
        s.stage = 1;
        return withPast(s, kept(l, word));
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
     * wrong: a stage back and a mistake of that kind.
     */
    void answer(Exercise e, int verdict, boolean firstThisLesson, long now) {
        judge(e, verdict, firstThisLesson, now);
        keep(e.word);
    }

    /**
     * The unit's words begun but not saved ({@code saved}): known only by an answer given outside Learn, or their card
     * was deleted. Never due, they would keep the unit unfinished for good. They count as borrowed again, so Learn
     * introduces them (once more).
     */
    void release(Lang l, List<Entry> unit, java.util.function.Predicate<String> saved) {
        for (Entry e : unit) {
            WordState s = state(l, e.word);
            if (s == null || s.stage >= LEARNED_STAGE || saved.test(e.word)) continue;
            s.visitor = true;
            keep(s);
        }
    }

    /** A borrowed word is kept while it has a mistake (My mistakes), and gone once it is put right. */
    void keep(WordState s) {
        if (!s.visitor) return;
        if (s.mistakeCount() > 0) words.putIfAbsent(s.key(), s);
        else words.remove(s.key(), s);
    }

    private static void judge(Exercise e, int verdict, boolean firstThisLesson, long now) {
        WordState s = e.word;
        s.seen = now;
        int skill = skill(e.kind);
        if (verdict == WordQuiz.WRONG) {
            s.wrong++;
            s.mistakes[skill]++;
            s.stage = Math.max(0, s.stage - 1);
            return;
        }
        s.right++;
        // a kind of mistake that can no longer be asked about (no noun, no verb forms) does not keep the word for ever
        if (!s.noun) s.mistakes[ARTICLE] = 0;
        if (!s.verb) s.mistakes[FORM] = 0;
        if (verdict == WordQuiz.ALMOST && skill == SPELLING) s.mistakes[SPELLING] = Math.max(1, s.mistakes[SPELLING]);
        else if (s.mistakes[skill] > 0) s.mistakes[skill]--;
        if (firstThisLesson && !e.again) s.stage = Math.min(MASTERED, s.stage + 1);
    }

    /**
     * The end of a lesson: how it went decides tomorrow's new words — fewer after two hard lessons, one more
     * after two easy ones (3 to 10). Returns true when the level looks too easy (time to move up).
     */
    boolean finished(Lang l, int rightPercent, long now) {
        Track t = track(l);
        counted(l, now);
        t.recent.add(rightPercent);
        while (t.recent.size() > 5) t.recent.remove(0);
        int n = t.recent.size();
        if (n >= 2 && t.recent.get(n - 1) < 60 && t.recent.get(n - 2) < 60) t.dailyNew = Math.max(3, t.dailyNew - 2);
        else if (n >= 2 && t.recent.get(n - 1) >= 90 && t.recent.get(n - 2) >= 90) t.dailyNew = Math.min(10, t.dailyNew + 1);
        return n >= 3 && t.recent.get(n - 1) >= 95 && t.recent.get(n - 2) >= 95 && t.recent.get(n - 3) >= 95;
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
        for (WordState s : words.values()) if (s.lang == l && s.mistakeCount() > 0) out.add(s);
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
                    .append(",\"new\":").append(t.dailyNew).append(",\"day\":").append(t.day)
                    .append(",\"newToday\":").append(t.newToday).append(",\"lessons\":").append(t.lessonsToday)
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
                    .append(",\"n\":").append(s.noun ? 1 : 0).append(",\"v\":").append(s.verb ? 1 : 0).append(s.visitor ? ",\"o\":1" : "").append(",\"m\":[");
            for (int i = 0; i < SKILLS; i++) b.append(i > 0 ? "," : "").append(s.mistakes[i]);
            b.append("]}");
        }
        return b.append("]}").toString();
    }

    /**
     * Adds a backup's learning plan: a word missing here is added, a word both have keeps the state that got
     * further; a language not learned here takes the backup's settings. Nothing is removed.
     */
    void merge(String json) {
        Course other = new Course(null);
        try {
            other.read(json);
        } catch (RuntimeException e) {
            return;         // a damaged plan in the backup: this phone's plan stays as it is
        }
        boolean fresh = words.isEmpty();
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
            Track t = tracks.get(e.getKey());
            if (t == null || fresh) tracks.put(e.getKey(), e.getValue());
            else if (e.getValue().level.compareTo(t.level) > 0) t.level = e.getValue().level;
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
            List<Object> mm = Json.arr(x, "m");
            if (mm != null) for (int i = 0; i < Math.min(SKILLS, mm.size()); i++)
                if (mm.get(i) instanceof Number) s.mistakes[i] = ((Number) mm.get(i)).intValue();
            words.put(s.key(), s);
        }
    }
}
