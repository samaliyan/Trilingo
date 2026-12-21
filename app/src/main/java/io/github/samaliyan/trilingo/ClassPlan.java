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

    /** The words not met yet ({@link #NEW}): what "Learn these words" adds. */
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
        /** Words of the Lektion not met yet. */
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
        String first = null;
        for (String id : k.grammar) {
            if (!lessonDone.test(id)) {
                first = id;
                break;
            }
        }
        boolean all = first == null;
        if (all && !k.grammar.isEmpty()) first = k.grammar.get(0);
        return new Before(newWords(k.words, status).size(), first, all);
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
         * none saved yet ("Learn these words" first).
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

    /** A question of "Quiz me": the meaning of a word, or the article of a noun. */
    static final class Question {
        static final int MEANING = 0, ARTICLE = 1;
        final int kind;
        final ClassBook.Word word;
        /** The buttons, and the index of the right one. */
        final List<String> choices;
        final int answer;

        Question(int kind, ClassBook.Word word, List<String> choices, int answer) {
            this.kind = kind;
            this.word = word;
            this.choices = Collections.unmodifiableList(choices);
            this.answer = answer;
        }

        boolean right(int choice) {
            return choice == answer;
        }
    }

    /**
     * Up to {@code max} questions over the Lektion's words, the words not known yet first (in random order, then
     * the known ones): a noun is asked for its article about every second time, any other word for its meaning
     * in the explanation language among three others of the Lektion (fewer when the Lektion has fewer meanings).
     * The same {@code seed} gives the same questions (a turned screen goes on with the same quiz).
     */
    static List<Question> quiz(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status, Lang explain, long seed,
                               int max) {
        return quiz(words, status, explain, seed, max, w -> false);
    }

    /**
     * As above; a noun that {@code noArticle} names (one with more than one article, {@link #severalArticles}) is
     * asked for its meaning only, never "der, die or das?" (where another article would be right too).
     */
    static List<Question> quiz(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status, Lang explain, long seed,
                               int max, Predicate<ClassBook.Word> noArticle) {
        Random rnd = new Random(seed);
        List<ClassBook.Word> fresh = new ArrayList<>(), known = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ClassBook.Word w : words) {
            if (!seen.add(w.de.toLowerCase(Locale.GERMAN))) continue;
            (status.applyAsInt(w) == KNOWN ? known : fresh).add(w);
        }
        Collections.shuffle(fresh, rnd);
        Collections.shuffle(known, rnd);
        List<ClassBook.Word> order = new ArrayList<>(fresh);
        order.addAll(known);
        // the meanings to choose from, each once
        List<String> meanings = new ArrayList<>();
        Set<String> mseen = new LinkedHashSet<>();
        for (ClassBook.Word w : words) {
            String m = meaning(w, explain);
            if (mseen.add(m)) meanings.add(m);
        }
        List<Question> out = new ArrayList<>();
        for (ClassBook.Word w : order) {
            if (out.size() >= max) break;
            if (!w.article().isEmpty() && rnd.nextBoolean() && !noArticle.test(w)) {
                List<String> arts = new ArrayList<>(java.util.Arrays.asList("der", "die", "das"));
                out.add(new Question(Question.ARTICLE, w, arts, arts.indexOf(w.article())));
                continue;
            }
            String right = meaning(w, explain);
            List<String> others = new ArrayList<>();
            for (String m : meanings) if (!m.equals(right)) others.add(m);
            Collections.shuffle(others, rnd);
            List<String> choices = new ArrayList<>(others.subList(0, Math.min(3, others.size())));
            if (choices.isEmpty()) continue;                  // a single meaning: nothing to choose from
            choices.add(rnd.nextInt(choices.size() + 1), right);
            out.add(new Question(Question.MEANING, w, choices, choices.indexOf(right)));
        }
        return out;
    }
}
