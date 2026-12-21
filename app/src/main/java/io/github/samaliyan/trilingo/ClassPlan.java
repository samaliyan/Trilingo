package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * The logic of the "My class" screens ({@link ClassBook}): where the learner is with each word of a Lektion, the
 * Lektion's progress, its words grouped by theme, what "Before class" and "After class" offer, and the short
 * "Quiz me" over its words. The screen gives what it knows (the course, the saved words, the grammar progress)
 * as functions, so this works for any content of the plan. Pure Java.
 */
final class ClassPlan {
    /** Where the learner is with a word: not met, saved to review, being learned, known. */
    static final int NEW = 0, SAVED = 1, LEARNING = 2, KNOWN = 3;
    /** A reviewed word counts as known once its next review is this many days away. */
    static final double KNOWN_DAYS = 7;
    /** Questions in one "Quiz me". */
    static final int QUIZ = 10;
    /** New words in one "Learn 8 words" lesson (Learn's lesson, run on the Lektion's words). */
    static final int LEARN_AT_ONCE = 8;
    /** Words a theme shows before "Show all" (a Lektion can have 200 words). */
    static final int SHOWN_PER_THEME = 12;
    /**
     * The book's Lektionen: the highest number the plan and a saved "last Lektion" may have (Home's card never
     * offers a Lektion the plan lacks; a backup's damaged value is not taken).
     */
    static final int MAX_LEKTION = 12;

    private ClassPlan() {
    }

    /**
     * A word's state from the course ({@code courseStage}: its stage in Learn, -1 when not there) and the saved
     * words ({@code saved}; {@code reps} reviews so far, the next one {@code intervalDays} away).
     */
    static int status(int courseStage, boolean saved, int reps, double intervalDays) {
        if (courseStage >= Course.LEARNED_STAGE || reps > 0 && intervalDays >= KNOWN_DAYS) return KNOWN;
        if (courseStage >= 0 || reps > 0) return LEARNING;
        return saved ? SAVED : NEW;
    }

    /**
     * The word as it is saved and looked up: a noun without its article ("der Name" → "Name"), but with it when
     * another word of the book is spelled the same but for capitals ("das Leben", beside "leben"; see
     * {@link ClassBook.Word#shared}): the saved words tell words apart without regard to case.
     */
    static String key(ClassBook.Word w) {
        return w.shared && !w.article().isEmpty() ? w.de.trim().replaceAll("\\s+", " ") : w.bare();
    }

    /**
     * Whether a card or a word in Learn spelled {@code word} can be {@code w}: always, but for a word that shares
     * its spelling with another of the book ({@link ClassBook.Word#shared}): then a noun's has a capital letter
     * ("Leben", "das Leben") and the other's not ("leben").
     */
    static boolean fits(ClassBook.Word w, String word) {
        if (!w.shared) return true;
        String t = word == null ? "" : word.trim();
        if (t.toLowerCase(Locale.ROOT).matches("(der|die|das) \\S.*")) return !w.article().isEmpty();   // "das leben" too
        String bare = t;
        if (bare.isEmpty()) return false;
        return Character.isUpperCase(bare.charAt(0)) == !w.article().isEmpty();
    }

    /**
     * The spellings the word may already be saved or learned under, the one it is saved under first: the word
     * without its article ("Name"), with it ("der Name", as Import keeps a pasted list), and a reflexive verb
     * without "sich" ("sich freuen" → "freuen", as the dictionary has it). A noun that shares its spelling with
     * another word of the book is saved with its article ("das Leben" first, then "Leben"; see {@link #key}).
     */
    static List<String> forms(ClassBook.Word w) {
        Set<String> out = new LinkedHashSet<>();
        String bare = key(w);
        out.add(bare);
        if (!w.article().isEmpty()) {
            out.add(w.de.trim().replaceAll("\\s+", " "));
            out.add(w.bare());
        }
        if (bare.startsWith("sich ") && bare.length() > 5) out.add(bare.substring(5).trim());
        return new ArrayList<>(out);
    }

    /**
     * The learner's card of the word under any of its {@link #forms} ({@code get}: the saved words' card of a
     * spelling, null when none): a saved one first, else the one reviewed most; null when there is none.
     */
    static Notebook.Card card(ClassBook.Word w, Function<String, Notebook.Card> get) {
        Notebook.Card best = null;
        for (String f : forms(w)) {
            Notebook.Card c = get.apply(f);
            if (c == null || !fits(w, c.word)) continue;
            if (c.saved) return c;
            if (best == null || c.reps > best.reps) best = c;
        }
        return best;
    }

    /**
     * A noun that shares its spelling with another word of the book (das Leben, leben) is saved with its article:
     * a card it has without one ("Leben", saved in the dictionary or before 1.89) is made one with its card under
     * the article ({@link Notebook#merge}), so that the other word ("leben") gets a card of its own; a card that is
     * not saved waits for {@link #makeRoom}. Writes the file once when anything moved. On the thread of the saved
     * words.
     */
    static void tidyShared(Notebook nb, List<ClassBook.Lektion> book) {
        boolean moved = false;
        for (ClassBook.Lektion k : book)
            for (ClassBook.Word w : k.words) if (w.shared && !w.article().isEmpty()) moved |= moveNoun(nb, w, true, false);
        if (moved) nb.save();
    }

    /**
     * Before {@code w} is saved: moves the shared noun's card off the letters the two words share (see
     * {@link #tidyShared}); returns whether {@code w}'s own spelling is then free of the other word's card.
     */
    static boolean makeRoom(Notebook nb, List<ClassBook.Lektion> book, ClassBook.Word w) {
        if (!w.shared) return true;
        ClassBook.Word noun = w.article().isEmpty() ? ClassBook.twin(book, w) : w;
        if (noun != null && !noun.article().isEmpty()) moveNoun(nb, noun, false, true);
        Notebook.Card there = nb.get(Lang.DE, key(w));
        return there == null || fits(w, there.word);
    }

    /**
     * Merges the noun's card without its article into the one with it; {@code savedOnly}: only a saved card (a word
     * only looked up and answered in Review keeps its own card there); {@code write}: the file is written now.
     */
    private static boolean moveNoun(Notebook nb, ClassBook.Word noun, boolean savedOnly, boolean write) {
        Notebook.Card c = nb.get(Lang.DE, noun.bare());
        return c != null && (c.saved || !savedOnly) && fits(noun, c.word) && nb.merge(Lang.DE, c.word, key(noun), write);
    }

    /** How a word is saved: under which spelling, with which back, in which folder. */
    static final class Save {
        final String word, back, folder;

        Save(String word, String back, String folder) {
            this.word = word;
            this.back = back;
            this.folder = folder;
        }
    }

    /**
     * How to save the word to review ({@code existing}: its {@link #card}, or null): nothing (null) when it is
     * saved already; a card the learner had before (taken off, or reviewed from Recent) comes back as it was,
     * with its own translation and folder (the plan's meaning and {@code folder} only where it had none); a word
     * without a card gets the plan's meaning, in {@code folder}.
     */
    static Save saveAs(ClassBook.Word w, Notebook.Card existing, String folder) {
        if (existing == null) return new Save(key(w), back(w), folder);
        if (existing.saved) return null;
        String b = existing.back == null || existing.back.trim().isEmpty() ? back(w) : existing.back;
        String f = existing.folder == null || existing.folder.isEmpty() ? folder : existing.folder;
        return new Save(existing.word, b, f);
    }

    /** How many of the words are in the saved words ({@code saved}), in any folder; a word twice counts once. */
    static int savedCount(List<ClassBook.Word> words, Predicate<ClassBook.Word> saved) {
        Set<String> seen = new LinkedHashSet<>();
        int n = 0;
        for (ClassBook.Word w : words) if (seen.add(key(w).toLowerCase(Locale.GERMAN)) && saved.test(w)) n++;
        return n;
    }

    /**
     * Whether the noun data ({@code nouns}, null: not there) gives the noun more than one article: der / die
     * Angestellte, der / das Joghurt, der See / die See. "der, die or das?" does not ask for it (another
     * answer would be right too).
     */
    static boolean severalArticles(Nouns nouns, ClassBook.Word w) {
        if (nouns == null || w.article().isEmpty()) return false;
        Nouns.Info i = nouns.lookup(w.bare());
        return i != null && i.articles().contains("/");
    }

    /** The back of the word's card: English, then Persian (one language a line, as the saved words have it). */
    static String back(ClassBook.Word w) {
        return w.en + "\n" + w.fa;
    }

    /** The meaning in the explanation language: Persian, else English. */
    static String meaning(ClassBook.Word w, Lang explain) {
        return explain == Lang.FA ? w.fa : w.en;
    }

    /**
     * The word as Learn teaches it ({@link Course#newWordsLesson}): under the spelling it is saved under
     * ({@link #key}), shown with its article, with the plan's meaning; {@code noun}: asked for its article later
     * (a noun with one article), {@code verb}: for its forms (a verb Learn can conjugate).
     */
    static Course.Entry entry(ClassBook.Word w, boolean noun, boolean verb) {
        return new Course.Entry(key(w), w.de.trim().replaceAll("\\s+", " "), back(w), noun && !w.article().isEmpty(), verb);
    }

    /** The folder of the saved words the Lektion's words go to. */
    static String folder(ClassBook.Lektion k) {
        return ClassBook.BOOK + " · Lektion " + k.number;
    }

    /** The id of a writing task's draft in the writing log (apart from the writing practice's own tasks). */
    static String writingId(ClassBook.Lektion k, int task) {
        return "class-starten-a1-" + k.number + "-" + (task + 1);
    }

    // ------------------------------------------------------------------ progress

    /** How far the learner is with a Lektion. */
    static final class Progress {
        int words, known, started, lessons, lessonsDone, writing, writingDone;

        /**
         * Words known, lessons done and writing tasks done, as one share of 0 to 100 (each part counts as much
         * as the others; a part the Lektion lacks is left out), so 100 is {@link #complete}.
         */
        int percent() {
            double sum = 0;
            int parts = 0;
            if (words > 0) {
                sum += (double) known / words;
                parts++;
            }
            if (lessons > 0) {
                sum += (double) lessonsDone / lessons;
                parts++;
            }
            if (writing > 0) {
                sum += (double) writingDone / writing;
                parts++;
            }
            return parts == 0 ? 0 : (int) Math.floor(100 * sum / parts);
        }

        boolean complete() {
            return known == words && lessonsDone == lessons && writingDone == writing;
        }
    }

    /**
     * The Lektion's progress: its words known ({@link #KNOWN}) and started (saved or more), its grammar lessons
     * done, its writing tasks done ({@code writingDone} of the task's index).
     */
    static Progress progress(ClassBook.Lektion k, ToIntFunction<ClassBook.Word> status, Predicate<String> lessonDone,
                             IntPredicate writingDone) {
        Progress p = new Progress();
        for (ClassBook.Word w : k.words) {
            int s = status.applyAsInt(w);
            p.words++;
            if (s == KNOWN) p.known++;
            if (s != NEW) p.started++;
        }
        for (String id : k.grammar) {
            p.lessons++;
            if (lessonDone.test(id)) p.lessonsDone++;
        }
        for (int i = 0; i < k.writing.size(); i++) {
            p.writing++;
            if (writingDone.test(i)) p.writingDone++;
        }
        return p;
    }

    /** The Lektion to continue: the last one opened when the plan has it, else the first; 0 when there is none. */
    static int continueAt(List<ClassBook.Lektion> book, int last) {
        if (book.isEmpty()) return 0;
        return ClassBook.byNumber(book, last) != null ? last : book.get(0).number;
    }

    // ------------------------------------------------------------------ words by theme

    /** The words of one theme ("" for the words without one). */
    static final class Group {
        final String theme;
        final List<ClassBook.Word> words;

        Group(String theme, List<ClassBook.Word> words) {
            this.theme = theme;
            this.words = Collections.unmodifiableList(words);
        }
    }

    /**
     * The words by theme, the themes in the order they first come in the plan and the words in theirs; the words
     * without a theme last, in one group named "". Themes are told apart without regard to case or spaces.
     */
    static List<Group> byTheme(List<ClassBook.Word> words) {
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, List<ClassBook.Word>> groups = new LinkedHashMap<>();
        List<ClassBook.Word> none = new ArrayList<>();
        for (ClassBook.Word w : words) {
            String t = w.theme.trim().replaceAll("\\s+", " ");
            if (t.isEmpty()) {
                none.add(w);
                continue;
            }
            String k = t.toLowerCase(Locale.ROOT);
            names.putIfAbsent(k, t);
            groups.computeIfAbsent(k, x -> new ArrayList<>()).add(w);
        }
        List<Group> out = new ArrayList<>();
        for (Map.Entry<String, List<ClassBook.Word>> e : groups.entrySet()) out.add(new Group(names.get(e.getKey()), e.getValue()));
        if (!none.isEmpty()) out.add(new Group("", none));
        return out;
    }

    /**
     * The words Learn can still teach: not met in Learn and not reviewed yet ({@link #NEW}, or {@link #SAVED}
     * only: a word saved and never practised is still new to the learner), each once, and not one whose letters
     * Learn already holds for another word ({@code taken}: "Leben" learned, "leben" cannot be met under them).
     * What "Learn N new words" teaches and "Before class" counts.
     */
    static List<ClassBook.Word> toLearn(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status,
                                        Predicate<ClassBook.Word> taken) {
        List<ClassBook.Word> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ClassBook.Word w : words) {
            int st = status.applyAsInt(w);
            if ((st == NEW || st == SAVED) && !taken.test(w) && seen.add(key(w).toLowerCase(Locale.GERMAN))) out.add(w);
        }
        return out;
    }

    /**
     * Whether Learn holds the word's letters (its course key, without regard to case) for another word spelled the
     * same but for capitals ("Leben" met from the dictionary: the verb "leben" cannot be met under them).
     */
    static boolean taken(Course course, ClassBook.Word w) {
        Course.WordState s = course.state(Lang.DE, key(w));
        return s != null && !fits(w, s.word);
    }

    /** The words not met yet ({@link #NEW}), each once. */
    static List<ClassBook.Word> newWords(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status) {
        List<ClassBook.Word> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ClassBook.Word w : words) {
            if (status.applyAsInt(w) == NEW && seen.add(key(w).toLowerCase(Locale.GERMAN))) out.add(w);
        }
        return out;
    }

    // ------------------------------------------------------------------ before and after class

    /** "Before class": the new words to look at, and the grammar lesson to read first. */
    static final class Before {
        /** Words of the Lektion Learn can still teach ({@link #toLearn}). */
        final int newWords;
        /** The first grammar lesson not done (the first lesson when all are done; null when there is none). */
        final String lesson;
        /** All the Lektion's grammar lessons are done. */
        final boolean lessonsDone;

        Before(int newWords, String lesson, boolean lessonsDone) {
            this.newWords = newWords;
            this.lesson = lesson;
            this.lessonsDone = lessonsDone;
        }
    }

    static Before before(ClassBook.Lektion k, ToIntFunction<ClassBook.Word> status, Predicate<String> lessonDone) {
        return before(k, status, lessonDone, w -> false);
    }

    /** As above; the words to learn as {@link #toLearn} has them ({@code taken}: see there). */
    static Before before(ClassBook.Lektion k, ToIntFunction<ClassBook.Word> status, Predicate<String> lessonDone,
                         Predicate<ClassBook.Word> taken) {
        String first = null;
        for (String id : k.grammar) {
            if (!lessonDone.test(id)) {
                first = id;
                break;
            }
        }
        boolean all = first == null;
        if (all && !k.grammar.isEmpty()) first = k.grammar.get(0);
        return new Before(toLearn(k.words, status, taken).size(), first, all);
    }

    /** Where "After class" reviews the words. */
    static final int REVIEW_FOLDER = 0, REVIEW_ALL = 1, REVIEW_NONE = 2;

    /** "After class": review the Lektion's words, a grammar quiz, the writing task. */
    static final class After {
        /** The saved words of the Lektion's folder (what its review shows), and those due now. */
        final int saved, due;
        /**
         * {@link #REVIEW_FOLDER}: the folder has words; {@link #REVIEW_ALL}: it has none, but words of the
         * Lektion are saved in other folders (Review brings them up with the other words); {@link #REVIEW_NONE}:
         * none saved yet (learn some first).
         */
        final int review;
        /** The grammar lesson to practise (null when the Lektion has none). */
        final String quizLesson;
        /** The writing task to do (its index), -1 when the Lektion has none; and whether all are done. */
        final int writing;
        final boolean writingDone;

        After(int saved, int due, int review, String quizLesson, int writing, boolean writingDone) {
            this.saved = saved;
            this.due = due;
            this.review = review;
            this.quizLesson = quizLesson;
            this.writing = writing;
            this.writingDone = writingDone;
        }
    }

    /**
     * What "After class" offers: {@code saved} and {@code due} words of the Lektion's folder (and, when it has
     * none, whether {@code savedElsewhere} words of the Lektion are saved in other folders); for the grammar quiz
     * a lesson whose review is due, else the done lesson with the fewest stars, else the first lesson; the first
     * writing task not done (the first when all are).
     */
    static After after(ClassBook.Lektion k, int saved, int due, int savedElsewhere, Predicate<String> lessonDone,
                       Predicate<String> lessonDue, ToIntFunction<String> stars, IntPredicate writingDone) {
        String quiz = null;
        for (String id : k.grammar) {
            if (lessonDone.test(id) && lessonDue.test(id)) {
                quiz = id;
                break;
            }
        }
        if (quiz == null) {
            int best = Integer.MAX_VALUE;
            for (String id : k.grammar) {
                if (!lessonDone.test(id)) continue;
                int s = stars.applyAsInt(id);
                if (s < best) {
                    best = s;
                    quiz = id;
                }
            }
        }
        if (quiz == null && !k.grammar.isEmpty()) quiz = k.grammar.get(0);
        int task = -1;
        for (int i = 0; i < k.writing.size() && task < 0; i++) if (!writingDone.test(i)) task = i;
        boolean allWritten = task < 0;
        if (allWritten && !k.writing.isEmpty()) task = 0;
        int review = saved > 0 ? REVIEW_FOLDER : savedElsewhere > 0 ? REVIEW_ALL : REVIEW_NONE;
        return new After(Math.max(0, saved), Math.max(0, due), review, quiz, task, allWritten && !k.writing.isEmpty());
    }

    // ------------------------------------------------------------------ Quiz me

    /**
     * A question of "Quiz me". With buttons: the meaning of a word ({@link #MEANING}), the article of a noun
     * ({@link #ARTICLE}), its plural ({@link #PLURAL}), the meaning of a word only heard ({@link #LISTEN}).
     * Without buttons: the word heard and typed ({@link #TYPE}), the word said for its meaning ({@link #SAY}).
     */
    static final class Question {
        static final int MEANING = 0, ARTICLE = 1, PLURAL = 2, LISTEN = 3, TYPE = 4, SAY = 5;
        final int kind;
        final ClassBook.Word word;
        /** The buttons, and the index of the right one; TYPE and SAY: none, and 0. */
        final List<String> choices;
        final int answer;
        /** PLURAL: the noun, its article and its plural (for the rule shown after the answer); else null. */
        final PluralDrill.Item plural;

        Question(int kind, ClassBook.Word word, List<String> choices, int answer) {
            this(kind, word, choices, answer, null);
        }

        Question(int kind, ClassBook.Word word, List<String> choices, int answer, PluralDrill.Item plural) {
            this.kind = kind;
            this.word = word;
            this.choices = Collections.unmodifiableList(choices);
            this.answer = answer;
            this.plural = plural;
        }

        /** Whether the question has buttons to choose from (TYPE and SAY have none). */
        boolean choose() {
            return kind != TYPE && kind != SAY;
        }

        /**
         * Whether {@code choice} is right: the index of a button; TYPE: the grade of the typed word
         * ({@link Dictation.Grade#ordinal()}, only RIGHT is right); SAY: {@link WordQuiz#RIGHT} or WRONG.
         */
        boolean right(int choice) {
            return choice == answer;
        }
    }

    /** What the phone can do for the quiz: say German words aloud (LISTEN, TYPE), hear the learner (SAY). */
    static final class Can {
        static final Can NONE = new Can(false, false);
        final boolean speak, hear;

        Can(boolean speak, boolean hear) {
            this.speak = speak;
            this.hear = hear;
        }
    }

    /**
     * How often each kind is asked, against the others: the next question is of the kind its word allows that
     * has been asked least for its weight (so a quiz has a mix of kinds). By {@link Question} kind.
     */
    private static final int[] WEIGHT = {3, 2, 2, 2, 2, 1};

    /**
     * Up to {@code max} questions over the Lektion's words, the words being learned first (in random order, then
     * the known ones, then those not met yet), one a word: its meaning in the explanation language among three others of the Lektion
     * (fewer when the Lektion has fewer meanings), and for a noun also its article or its plural. The same
     * {@code seed} gives the same questions (a turned screen goes on with the same quiz).
     */
    static List<Question> quiz(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status, Lang explain, long seed,
                               int max) {
        return quiz(words, status, explain, seed, max, w -> false, Can.NONE);
    }

    /**
     * As above; a noun that {@code noArticle} names (one with more than one article, {@link #severalArticles}) is
     * never asked "der, die or das?" (where another article would be right too) nor for its plural.
     */
    static List<Question> quiz(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status, Lang explain, long seed,
                               int max, Predicate<ClassBook.Word> noArticle) {
        return quiz(words, status, explain, seed, max, noArticle, Can.NONE);
    }

    /**
     * As above, with the questions the phone allows ({@code can}): a word heard to choose its meaning or to type
     * it (one word, with its article), a word said for its meaning (when no other word of the Lektion has it).
     */
    static List<Question> quiz(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status, Lang explain, long seed,
                               int max, Predicate<ClassBook.Word> noArticle, Can can) {
        return quiz(words, status, explain, seed, max, noArticle, can, null);
    }

    /**
     * As above; a plural that the noun data ({@code nouns}, null for none) also gives for a noun (die Couchs beside
     * die Couches, die Regenbogen beside die Regenbögen) is never offered as a wrong one.
     */
    static List<Question> quiz(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status, Lang explain, long seed,
                               int max, Predicate<ClassBook.Word> noArticle, Can can, Nouns nouns) {
        Random rnd = new Random(seed);
        // the words being learned first (saved, or met in Learn), then the known ones, then the words not met
        // yet: a quiz checks what was learned, and a fresh Lektion is still quizzed over its new words
        List<ClassBook.Word> learning = new ArrayList<>(), known = new ArrayList<>(), unmet = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ClassBook.Word w : words) {
            if (!seen.add(w.de.toLowerCase(Locale.GERMAN))) continue;
            int st = status.applyAsInt(w);
            (st == KNOWN ? known : st == NEW ? unmet : learning).add(w);
        }
        Collections.shuffle(learning, rnd);
        Collections.shuffle(known, rnd);
        Collections.shuffle(unmet, rnd);
        List<ClassBook.Word> order = new ArrayList<>(learning);
        order.addAll(known);
        order.addAll(unmet);
        // the meanings to choose from, each once, with their parts ("hello" is in "hello, good day")
        List<String> meanings = new ArrayList<>();
        Map<String, Set<String>> parts = new LinkedHashMap<>();
        for (ClassBook.Word w : words) {
            String m = meaning(w, explain);
            if (!parts.containsKey(m)) {
                meanings.add(m);
                parts.put(m, parts(m));
            }
        }
        // how many of the words (each once) have each meaning
        Map<String, Integer> sharing = new LinkedHashMap<>();
        for (ClassBook.Word w : order) sharing.merge(meaning(w, explain), 1, Integer::sum);
        int[] asked = new int[WEIGHT.length];
        List<Question> out = new ArrayList<>();
        for (ClassBook.Word w : order) {
            if (out.size() >= max) break;
            boolean noun = !w.article().isEmpty(), one = !noArticle.test(w);
            String right = meaning(w, explain);
            // the other meanings: none with a part of this one (for "hello", not "hello, good day": both are right)
            List<String> other = new ArrayList<>();
            for (String m : meanings) if (!m.equals(right) && !overlap(parts.get(m), parts.get(right))) other.add(m);
            // a meaning with the word itself in it (wohnen: "… (wohnen in: …)") would show the answer
            boolean shown = namesItself(w, explain);
            boolean others = !other.isEmpty() && !shown;
            List<String> plurals = noun && one ? pluralChoices(w, rnd, nouns) : null;
            List<Integer> kinds = new ArrayList<>();
            if (others) kinds.add(Question.MEANING);
            if (noun && one) kinds.add(Question.ARTICLE);
            if (plurals != null) kinds.add(Question.PLURAL);
            if (can.speak && others) kinds.add(Question.LISTEN);
            if (can.speak && typeable(w)) kinds.add(Question.TYPE);
            // said for its meaning only when no other word of the Lektion would be right for it
            if (can.hear && sayable(w) && !shown && sharing.get(right) == 1 && other.size() == meanings.size() - 1)
                kinds.add(Question.SAY);
            if (kinds.isEmpty()) continue;                    // a single meaning: nothing to choose from
            int kind = kinds.get(0);
            double least = Double.MAX_VALUE;
            int ties = 0;
            for (int k : kinds) {
                double v = (double) asked[k] / WEIGHT[k];
                if (v < least) {
                    least = v;
                    kind = k;
                    ties = 1;
                } else if (v == least && rnd.nextInt(++ties) == 0) {
                    kind = k;                                 // a tie: each kind as likely
                }
            }
            asked[kind]++;
            switch (kind) {
                case Question.ARTICLE: {
                    List<String> arts = new ArrayList<>(java.util.Arrays.asList("der", "die", "das"));
                    out.add(new Question(Question.ARTICLE, w, arts, arts.indexOf(w.article())));
                    break;
                }
                case Question.PLURAL: {
                    String plural = plurals.get(0);
                    List<String> choices = new ArrayList<>(plurals);
                    Collections.shuffle(choices, rnd);
                    out.add(new Question(Question.PLURAL, w, choices, choices.indexOf(plural), pluralItem(w)));
                    break;
                }
                case Question.TYPE:
                case Question.SAY:
                    out.add(new Question(kind, w, new ArrayList<>(), 0));
                    break;
                default: {                                    // MEANING, LISTEN
                    Collections.shuffle(other, rnd);
                    List<String> choices = new ArrayList<>(other.subList(0, Math.min(3, other.size())));
                    choices.add(rnd.nextInt(choices.size() + 1), right);
                    out.add(new Question(kind, w, choices, choices.indexOf(right)));
                }
            }
        }
        return out;
    }

    /**
     * The parts of a meaning, each a meaning by itself, in lower case: "there; here, in" → there, here, in;
     * "Sorry? Pardon?" → sorry, pardon. What is
     * in brackets is left out: a label or an example ("(language) German", "(informal)"), not a meaning. Two words
     * whose meanings share a part can both be right for either.
     */
    static Set<String> parts(String meaning) {
        Set<String> out = new LinkedHashSet<>();
        String plain = meaning.toLowerCase(Locale.ROOT).replaceAll("\\([^()]*\\)|\\[[^\\[\\]]*\\]", " ");
        for (String x : plain.split("[,;/،؛?!؟.]")) {
            String t = x.replace("…", " ").replace("...", " ").replace('\u200C', ' ').replaceAll("\\s+", " ").trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    static boolean overlap(Set<String> a, Set<String> b) {
        for (String x : a) if (b.contains(x)) return true;
        return false;
    }

    /**
     * Whether the word's meaning has the word itself in it, as a word of its own: a noun with its capital (the
     * English "hotel" is not das Hotel), another word in any capitals (sie: "she; Sie with a capital S: you").
     */
    static boolean namesItself(ClassBook.Word w, Lang explain) {
        String m = meaning(w, explain), b = w.bare();
        if (w.article().isEmpty()) {
            m = m.toLowerCase(Locale.GERMAN);
            b = b.toLowerCase(Locale.GERMAN);
        }
        if (b.isEmpty()) return false;
        for (int i = m.indexOf(b); i >= 0; i = m.indexOf(b, i + 1)) {
            int e = i + b.length();
            if ((i == 0 || !Character.isLetter(m.charAt(i - 1))) && (e == m.length() || !Character.isLetter(m.charAt(e))))
                return true;
        }
        return false;
    }

    /** A noun with its plural for {@link PluralDrill}: Item("Tomate", "die", "Tomaten"). */
    static PluralDrill.Item pluralItem(ClassBook.Word w) {
        return new PluralDrill.Item(w.bare(), w.article(), w.plural);
    }

    /**
     * Wrong plurals that would look like a mistake but are words of their own, by the noun (or the last part of a
     * compound): die Mutter → Muttern are nuts, das Buch → Buchen are beech trees, der Besuch → Besucher are
     * visitors, and "zehn Euro", "zwei Glas": never offered.
     */
    private static final Map<String, String> OTHER_WORDS = new LinkedHashMap<>();

    static {
        String[][] p = {{"Mutter", "Muttern"}, {"Leiter", "Leitern"}, {"Kiefer", "Kiefern"}, {"Steuer", "Steuern"},
                {"Band", "Bände Bänder Bands"}, {"Strauß", "Strauße Sträuße"}, {"Schild", "Schilde Schilder"},
                {"Mann", "Mannen"}, {"Bus", "Busen"}, {"Gesicht", "Gesichte"}, {"Licht", "Lichte"},
                {"Bau", "Baue Bauten"}, {"Stadt", "Städter"}, {"Land", "Lande"}, {"Rat", "Räte"},
                {"Druck", "Drucke Drücke"}, {"Junge", "Jungs"}, {"Kerl", "Kerls"}, {"Cent", "Cent Center"},
                {"Euro", "Euro"}, {"Prozent", "Prozent"}, {"Stück", "Stück"}, {"Glas", "Glas"}, {"Gramm", "Gramme"},
                {"Kilo", "Kilo"}, {"Interview", "Interviewer"}, {"Kamm", "Kammer"}, {"Fisch", "Fischer"},
                {"Koch", "Kocher Köcher"}, {"Arbeit", "Arbeiter"}, {"Fußball", "Fußballer"}, {"Herd", "Herden"},
                {"Buch", "Buche Buchen"}, {"Besuch", "Besucher"}, {"Urlaub", "Urlauber"}, {"Plan", "Planer"},
                {"Ball", "Ballen"}, {"Farm", "Farmer"}, {"Bad", "Baden"}, {"Arm", "Armen Armer Ärmer"}, {"Typ", "Type"},
                {"Skript", "Skripts Skripten"}, {"Knie", "Knien"}, {"Park", "Parke Pärke"},
                {"Werkstatt", "Werkstätte"}, {"Sauna", "Saunen"}, {"Firma", "Firmas"}, {"Drucker", "Drücker Drückern"},
                {"Couch", "Couchen"}, {"Ei", "Ein"}, {"Toast", "Toaste Toaster"}, {"Ort", "Örter"},
                {"Mund", "Munde Münde"}, {"Kaffee", "Kaffee"}, {"Tee", "Tee"}, {"Bier", "Bier"}, {"Grill", "Grille Grillen"},
                {"Topf", "Töpfer Topfen"}, {"Podcast", "Podcaster"}, {"Ohr", "Öhre"},
                {"Schrank", "Schranken"}, {"Tag", "Tags"}};
        for (String[] x : p) OTHER_WORDS.put(x[0], x[1]);
    }

    /** Whether {@code x} is a word of its own for noun {@code n}, or for the last part of it ({@link #OTHER_WORDS}). */
    private static boolean otherWord(String n, String x) {
        String low = n.toLowerCase(Locale.GERMAN);
        for (Map.Entry<String, String> e : OTHER_WORDS.entrySet()) {
            String key = e.getKey();
            if (!low.endsWith(key.toLowerCase(Locale.GERMAN))) continue;
            // a short one only as the whole noun: Ei, not the end of die Bäckerei
            if (key.length() <= 2 && low.length() != key.length()) continue;
            String head = n.substring(0, n.length() - key.length());
            for (String f : e.getValue().split(" ")) if (x.equalsIgnoreCase(head + f)) return true;
        }
        return false;
    }

    /**
     * "What is the plural?" for a noun: the right plural first ("die Tomaten"), then two or three wrong ones made
     * as a learner would (no ending, another ending, an umlaut: "die Tomate", "die Tomates", "die Hünde"), none
     * of them taken as right or "almost" by {@link PluralDrill#check} nor a word of its own. Null for a noun
     * without a plural, with a second plural in use ({@link PluralDrill#ALSO}), of more than one word, written
     * in capitals (WC, ICE), or with too few wrong ones.
     */
    static List<String> pluralChoices(ClassBook.Word w, Random rnd) {
        return pluralChoices(w, rnd, null);
    }

    /**
     * As above; a plural the noun data ({@code nouns}, null for none) also has is not a wrong one, nor is a noun of
     * the data or another noun's plural.
     */
    static List<String> pluralChoices(ClassBook.Word w, Random rnd, Nouns nouns) {
        String n = w.bare(), p = w.plural;
        if (w.article().isEmpty() || !w.hasPlural() || n.length() < 2 || !Character.isUpperCase(n.charAt(0))
                || Character.isUpperCase(n.charAt(1)) || n.contains(" ") || p.contains(" ")
                || PluralDrill.ALSO.containsKey(n)) return null;
        PluralDrill.Item item = pluralItem(w);
        if (PluralDrill.check(p, item) != PluralDrill.RIGHT) return null;
        String low = n.toLowerCase(Locale.GERMAN);
        // the wrong endings a learner would try, by how the noun ends, and with an umlaut where one could go
        String[] endings, umlautEndings;
        if (low.endsWith("e")) {
            endings = new String[]{"", "n", "s"};
            umlautEndings = new String[]{"", "n"};
        } else if (low.endsWith("in")) {
            endings = new String[]{"", "en", "s", "e"};
            umlautEndings = new String[0];
        } else if (low.endsWith("chen") || low.endsWith("lein")) {
            endings = new String[]{"s"};
            umlautEndings = new String[0];
        } else if (low.endsWith("en")) {
            endings = new String[]{"", "s"};
            umlautEndings = new String[]{""};
        } else if (low.endsWith("el") || low.endsWith("er")) {
            endings = new String[]{"", "n", "s"};
            umlautEndings = new String[]{"", "n"};
        } else if (low.matches(".*[^aeiou]y")) {
            endings = new String[]{"", "ies"};                // English: die Hobbies (for Hobbys)
            umlautEndings = new String[0];
        } else if (low.matches(".*[aiouyé]")) {
            endings = new String[]{"", "n", "en"};
            umlautEndings = new String[0];
        } else {
            endings = low.matches(".*(s|ß|x|z)") ? new String[]{"", "e", "en", "er"} : new String[]{"", "e", "en", "er", "s"};
            umlautEndings = new String[]{"e", "er"};
        }
        List<String> c = new ArrayList<>();
        for (String e : endings) c.add(e.equals("ies") ? n.substring(0, n.length() - 1) + e : n + e);
        String u = umlauted(n, w.article());
        if (u != null) for (String e : umlautEndings) c.add(u + e);
        Nouns.Info known = nouns == null ? null : nouns.lookup(n);
        Set<String> wrong = new LinkedHashSet<>();
        for (String x : c) {
            if (x.equals(p) || otherWord(n, x) || (known != null && known.isPlural(x))) continue;
            // a noun of its own or another noun's plural in the data (die Schranken, die Grillen, die Toaster)
            if (nouns != null && !x.equals(n) && nouns.exact(x) != null) continue;
            if (PluralDrill.check(x, item) == PluralDrill.WRONG) wrong.add(x);
        }
        if (wrong.size() < 2) return null;
        List<String> pick = new ArrayList<>(wrong);
        Collections.shuffle(pick, rnd);
        List<String> out = new ArrayList<>();
        out.add("die " + p);
        for (String x : pick.subList(0, Math.min(3, pick.size()))) out.add("die " + x);
        return out;
    }

    /** Last syllables that never take an umlaut (das Datum, der Doktor, die Zeitung, der Tourist). */
    private static final Set<String> NO_UMLAUT = new LinkedHashSet<>(java.util.Arrays.asList(
            "um", "ur", "or", "on", "at", "ant", "ent", "ist", "ot", "ung", "og", "op", "ik"));

    /**
     * The noun with an umlaut on the a, o, u or au of its last syllable, where a learner might put one: in a
     * short noun (at most two syllables; one for a feminine noun) that does not look borrowed ("Hund" → "Hünd",
     * "Name" → "Näme", "Auge" → "Äuge"). Else null (Tomate, Architekt, Show, Couch).
     */
    static String umlauted(String n, String article) {
        String low = n.toLowerCase(Locale.GERMAN);
        if (low.matches(".*(c(?![hk])|y|[aeiouäöü]w|qu).*")) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[aeiouäöü]+").matcher(low);
        int groups = 0, start = -1, end = -1;
        String base = low.endsWith("e") ? low.substring(0, low.length() - 1)
                : low.matches(".*(el|er|en)") ? low.substring(0, low.length() - 2) : low;
        while (m.find()) {
            groups++;
            if (m.start() < base.length()) {
                start = m.start();
                end = Math.min(m.end(), base.length());
            }
        }
        if (start < 0 || groups > 2 || groups == 2 && article.equals("die")) return null;
        String vowel = low.substring(start, end);
        if (!vowel.equals("a") && !vowel.equals("o") && !vowel.equals("u") && !vowel.equals("au")) return null;
        if (NO_UMLAUT.contains(base.substring(start))) return null;
        char c = n.charAt(start);
        char to = c == 'a' ? 'ä' : c == 'o' ? 'ö' : c == 'u' ? 'ü' : c == 'A' ? 'Ä' : c == 'O' ? 'Ö' : 'Ü';
        return n.substring(0, start) + to + n.substring(start + 1);
    }

    /** Whether a word is heard and typed in the quiz: one word, a noun with its article ("die Kartoffel"). */
    static boolean typeable(ClassBook.Word w) {
        return w.de.matches("((der|die|das) )?[\\p{L}][\\p{L}-]*") && w.de.length() <= 30;
    }

    /** Whether a word is said in the quiz: words and short phrases (no "der / die", no brackets). */
    static boolean sayable(ClassBook.Word w) {
        return w.de.matches("[\\p{L}][\\p{L} ,.!?'’-]*") && w.de.split(" ").length <= 4;
    }

    /** Why a typed noun is only almost right (TYPE): its article left out, or another one written. */
    static final String NOTE_ARTICLE = "article", NOTE_OTHER_ARTICLE = "other article";

    /**
     * A word typed after hearing it (TYPE). A capital first letter, as at the start of a sentence, is no mistake
     * (Hallo, Die Kartoffel). A noun's article and the noun are graded apart: one slip (the article left out
     * ({@link #NOTE_ARTICLE}) or another one ({@link #NOTE_OTHER_ARTICLE}), or the noun almost right) is almost
     * right; two are wrong. A one-letter slip counts only in a noun of six letters or more (Juni is not Juli).
     */
    static Dictation.Result typed(ClassBook.Word w, String typed) {
        String t = typed == null ? "" : typed.trim();
        String de = w.de;
        if (!t.isEmpty() && !de.isEmpty() && Character.isUpperCase(t.charAt(0)) && Character.isLowerCase(de.charAt(0))
                && Character.toLowerCase(t.charAt(0)) == de.charAt(0))
            t = de.charAt(0) + t.substring(1);
        String bareWord = w.bare(), art = w.article();
        if (art.isEmpty() || !de.endsWith(bareWord) || de.length() == bareWord.length()) return word(de, t);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^(der|die|das)\\s+(.+)$").matcher(t);
        String typedArt = m.matches() ? m.group(1).toLowerCase(Locale.GERMAN) : "";
        Dictation.Result noun = word(bareWord, m.matches() ? m.group(2) : t);
        boolean artRight = typedArt.equals(art);
        // the letters missed, in the word with its article
        boolean[] missed = new boolean[de.length()];
        int at = de.length() - bareWord.length();
        System.arraycopy(noun.missed, 0, missed, at, Math.min(noun.missed.length, bareWord.length()));
        if (!artRight) for (int i = 0; i < art.length(); i++) missed[i] = true;
        if (noun.grade == Dictation.Grade.RIGHT && artRight) return new Dictation.Result(Dictation.Grade.RIGHT, "", new boolean[de.length()]);
        if (noun.grade == Dictation.Grade.RIGHT)
            return new Dictation.Result(Dictation.Grade.ALMOST, typedArt.isEmpty() ? NOTE_ARTICLE : NOTE_OTHER_ARTICLE, missed);
        if (noun.grade == Dictation.Grade.ALMOST && artRight) return new Dictation.Result(Dictation.Grade.ALMOST, noun.note, missed);
        return new Dictation.Result(Dictation.Grade.WRONG, "", missed);
    }

    /**
     * {@link Dictation#check} for one word: an accent that cannot be heard is no mistake (Cafe for Café); a
     * one-letter slip counts only in a word of six letters or more, and not beside another capital.
     */
    private static Dictation.Result word(String expected, String typed) {
        String e = noAccents(expected), t = noAccents(typed);
        Dictation.Result r = Dictation.check(e, t, Lang.DE);
        if (r.grade == Dictation.Grade.ALMOST && Dictation.NOTE_TYPO.equals(r.note)
                && (letters(expected) < 6 || Dictation.distance(Dictation.plain(e), Dictation.plain(t)) != 1))
            return new Dictation.Result(Dictation.Grade.WRONG, "", r.missed);
        return r;
    }

    /** é, è, ê, à, ç … without their marks (the same length); ä, ö, ü and ß are letters of their own. */
    private static String noAccents(String s) {
        String from = "éèêëáàâíìîïóòôúùûçÉÈÊÁÀÂÍÓÔÚÇ", to = "eeeeaaaiiiiooouuucEEEAAAIOOUC";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            int k = from.indexOf(s.charAt(i));
            b.append(k >= 0 ? to.charAt(k) : s.charAt(i));
        }
        return b.toString();
    }

    private static int letters(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) n++;
        return n;
    }

    /**
     * What the speech recogniser heard for a word said (SAY): {@link WordQuiz#RIGHT} when one of its guesses is the
     * word (a noun with or without its article), WRONG otherwise. A near miss is not taken: it is often another
     * word (neun for nein, Sonntag for Montag).
     */
    static int heard(ClassBook.Word w, List<String> guesses) {
        return heardAs(w, guesses) != null ? WordQuiz.RIGHT : WordQuiz.WRONG;
    }

    /** The recogniser's guess that is the word (see {@link #heard}); null when none is. */
    static String heardAs(ClassBook.Word w, List<String> guesses) {
        List<String> ok = new ArrayList<>();
        ok.add(w.de);
        if (!w.article().isEmpty()) ok.add(w.bare());
        WordQuiz.Question q = new WordQuiz.Question(WordQuiz.SAY, Lang.DE, "", "", w.de, ok, new ArrayList<>(), w.de);
        for (String g : guesses)
            if (WordQuiz.heard(q, java.util.Collections.singletonList(g)) == WordQuiz.RIGHT) return g;
        return null;
    }
}
