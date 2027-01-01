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
     * {@link ClassBook.Word#shared}), so that the noun is the noun in every list, export and spoken line.
     */
    static String key(ClassBook.Word w) {
        return w.shared && !w.article().isEmpty() ? w.de.trim().replaceAll("\\s+", " ") : w.bare();
    }

    /**
     * Whether a card or a word in Learn spelled {@code word} can be {@code w}: always, but for a word that shares
     * its spelling with another of the book ({@link ClassBook.Word#shared}): then a noun's has a capital letter
     * ("Leben", "das Leben") and the other's not ("leben"). Not one with another article: der Single, die Single.
     */
    static boolean fits(ClassBook.Word w, String word) {
        String t = word == null ? "" : word.trim(), bare = Notebook.bareNoun(Lang.DE, t);
        if (!w.article().isEmpty() && !bare.equals(Text.clean(t)) && Notebook.several(bare)
                && !w.article().contains(Text.clean(t).substring(0, 3).toLowerCase(Locale.ROOT))) return false;
        if (!w.shared) return true;
        if (t.toLowerCase(Locale.ROOT).matches("(der|die|das) \\S.*")) return !w.article().isEmpty();   // "das leben" too
        bare = t;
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

    // ------------------------------------------------------------------ the words by kind, and the search

    /** What a word of the plan is, for the filter of the Words part: a noun by its article, a verb, a phrase, other. */
    static final int KIND_DER = 0, KIND_DIE = 1, KIND_DAS = 2, KIND_VERB = 3, KIND_PHRASE = 4, KIND_OTHER = 5;
    /** The verbs whose English is not "to …" (möchten: would like). */
    private static final Set<String> VERBS_NOT_TO = new LinkedHashSet<>(java.util.Arrays.asList("möchten", "mögen"));

    static int kind(ClassBook.Word w) {
        switch (w.article()) {
            case "der": return KIND_DER;
            case "die": return KIND_DIE;
            case "das": return KIND_DAS;
            default: break;
        }
        // a verb: its English is "to …" (können: can, to be able to), its German in small letters (sich waschen) and
        // ending as an infinitive does, in -n (not gerne: "gladly; to like doing")
        if (!w.de.isEmpty() && Character.isLowerCase(w.de.charAt(0)) && w.de.endsWith("n")
                && (TO_VERB.matcher(w.en).matches() || VERBS_NOT_TO.contains(w.de))) return KIND_VERB;
        if (w.de.contains(" ") || w.de.endsWith("?") || w.de.endsWith("!") || w.de.endsWith(".")) return KIND_PHRASE;
        return KIND_OTHER;
    }

    /** An English meaning that is a verb: "to …", also after another meaning (can, to be able to). */
    private static final java.util.regex.Pattern TO_VERB = java.util.regex.Pattern.compile("(?s)(.*[,;(] ?)?to [a-z].*");

    /** The words of one kind ({@code kind} -1: all), in their order. */
    static List<ClassBook.Word> ofKind(List<ClassBook.Word> words, int kind) {
        if (kind < 0) return words;
        List<ClassBook.Word> out = new ArrayList<>();
        for (ClassBook.Word w : words) if (kind(w) == kind) out.add(w);
        return out;
    }

    /** What a search found: a Lektion's subject, a word group, a can-do line, a question, a word, a grammar lesson, a tip. */
    static final int HIT_LEKTION = 0, HIT_GROUP = 1, HIT_CAN = 2, HIT_QUESTION = 3, HIT_WORD = 4, HIT_GRAMMAR = 5, HIT_TIP = 6;

    static final class Hit {
        final int kind;
        final ClassBook.Lektion lektion;
        /** The word or question found (by kind), else null. */
        final ClassBook.Word word;
        final ClassBook.Question question;
        /** The can-do line, the tip (in English), the grammar lesson's id, the word group's German name (by kind); else "". */
        final String text;
        /**
         * 0: a field is the query, 1: it is a word of a field, 2: a word of a field starts with it, 3: it is inside a
         * field; {@link #IN_LESSON} more: only the text of a grammar lesson has it.
         */
        final int rank;
        /** The line of a grammar lesson the query is in, when its title does not have it; else "". */
        String line = "";

        Hit(int kind, ClassBook.Lektion lektion, ClassBook.Word word, ClassBook.Question question, String text, int rank) {
            this.kind = kind;
            this.lektion = lektion;
            this.word = word;
            this.question = question;
            this.text = text;
            this.rank = rank;
        }
    }

    /**
     * Text as a search compares it: small letters, ä ö ü as a o u and ß as ss (Madchen finds Mädchen), Persian
     * letters unified (ي ك as ی ک), a half space and punctuation as a space. The book's texts are folded once.
     */
    static String fold(String s) {
        if (s == null) return "";
        String done = FOLDED.get(s);
        if (done != null) return done;
        String t = Text.unifyPersian(java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC)).toLowerCase(Locale.GERMAN)
                .replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
                .replace('\u200c', ' ').replace('آ', 'ا');
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) {
            if (c >= 0x064B && c <= 0x065F || c == 0x0670) continue;          // short vowels
            boolean space = !Character.isLetterOrDigit(c);
            if (space && (b.length() == 0 || b.charAt(b.length() - 1) == ' ')) continue;
            b.append(space ? ' ' : c);
        }
        int end = b.length();
        while (end > 0 && b.charAt(end - 1) == ' ') end--;
        String out = b.substring(0, end);
        if (FOLDED.size() > 40000) FOLDED.clear();
        FOLDED.put(s, out);
        return out;
    }

    private static final Map<String, String> FOLDED = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * How well {@code q} (folded) matches the texts: 0 one is it, 1 it is a word of one (um in "um acht Uhr"), 2 a
     * word of one starts with it, 3 inside one, -1 none. Also found: the query with ae, oe, ue for ä, ö, ü
     * (Gruesse: Grüße), and the query without its spaces inside a text without them (a Persian word
     * typed without its half space, or with a space: میخواهم, روز های هفته), as good a match as the text when it
     * is all of it.
     */
    private static int match(String q, String... texts) {
        String umlauts = q.replace("ae", "a").replace("oe", "o").replace("ue", "u");
        String bare = q.replace(" ", "");
        int best = -1;
        for (String x : texts) {
            String f = fold(x);
            if (f.isEmpty()) continue;
            int r = rank(q, f);
            if (r < 0 && !umlauts.equals(q)) r = rank(umlauts, f);
            if (r < 0 && bare.length() >= 2) {
                String fb = f.replace(" ", "");
                r = fb.equals(bare) ? 0 : fb.contains(bare) ? 3 : -1;
            }
            if (r >= 0 && (best < 0 || r < best)) best = r;
        }
        return best;
    }

    private static int rank(String q, String f) {
        return f.equals(q) ? 0 : (" " + f + " ").contains(" " + q + " ") ? 1 : (" " + f).contains(" " + q) ? 2 : f.contains(q) ? 3 : -1;
    }

    /** Added to the rank of a grammar lesson that has the query only in its text. */
    static final int IN_LESSON = 4;
    /** Up to this many letters a query found as a word or its start is not also shown inside words (um: Datum). */
    private static final int SHORT_QUERY = 3;
    /** The kinds as a search shows them: the notes and the grammar before the questions and the can-do lines. */
    private static final int[] FOUND_ORDER = {HIT_LEKTION, HIT_GROUP, HIT_WORD, HIT_TIP, HIT_GRAMMAR, HIT_QUESTION, HIT_CAN};

    /** What a search shows of one kind (the Lektionen, the questions, the words …); one more says there are more. */
    static final int PER_KIND = 12;

    /** Whether a query is long enough to search: two letters or digits (one letter would find almost everything). */
    static boolean searchable(String query) {
        return fold(query).replace(" ", "").length() >= 2;
    }

    /**
     * What a query finds in the book: the Lektionen whose title or subject has it, the word groups (by their German,
     * Persian or English name: "Wetter", "آب و هوا", "weather"), the words (German, with or without the article,
     * Persian, English), the notes, the grammar lessons ({@code grammarTitle}: a lesson's title, null when unknown;
     * {@code grammarText}: its lines, searched when the title does not have the query, null for none), the
     * questions (and their answers) and the can-do lines. The kinds in that order, but a kind with the very word
     * typed comes first ("ich": the word ich before the notes with ich); in each kind the better matches first,
     * then the book's order; a grammar lesson once, at its first Lektion; at most {@code perKind} + 1 of a kind (the
     * one more: there are more). A query of one letter finds nothing ({@link #searchable}).
     */
    static List<Hit> search(List<ClassBook.Lektion> book, String query, Function<String, String> grammarTitle,
                            Function<String, List<String>> grammarText, int perKind) {
        List<Hit> out = new ArrayList<>();
        String q = fold(query);
        if (book == null || !searchable(query)) return out;
        Set<String> lessons = new java.util.HashSet<>();
        for (ClassBook.Lektion k : book) {
            int r = match(q, k.title, k.subjectFa, k.subjectEn);
            if (r >= 0) out.add(new Hit(HIT_LEKTION, k, null, null, "", r));
            for (Map.Entry<String, ClassBook.Prompt> g : k.groups.entrySet()) {
                r = match(q, g.getKey(), g.getValue().fa, g.getValue().en);
                if (r >= 0) out.add(new Hit(HIT_GROUP, k, null, null, g.getKey(), r));
            }
            for (ClassBook.Prompt c : k.can) {
                r = match(q, c.fa, c.en);
                if (r >= 0) out.add(new Hit(HIT_CAN, k, null, null, c.en, r));
            }
            for (ClassBook.Question x : k.ask) {
                r = match(q, x.de, x.answer, x.fa, x.en);
                if (r >= 0) out.add(new Hit(HIT_QUESTION, k, null, x, "", r));
            }
            for (ClassBook.Word w : k.words) {
                r = match(q, w.de, w.bare(), w.fa, w.en, w.plural);
                if (r >= 0) out.add(new Hit(HIT_WORD, k, w, null, "", r));
            }
            for (String id : k.grammar) {
                if (!lessons.add(id)) continue;
                String t = grammarTitle == null ? null : grammarTitle.apply(id);
                r = t == null ? -1 : match(q, t);
                String line = "";
                if (r < 0 && grammarText != null) {
                    for (String x : grammarText.apply(id)) {
                        int at = match(q, x);
                        if (at >= 0 && (r < 0 || at < r)) {
                            r = at;
                            line = x;
                        }
                    }
                    if (r >= 0) r += IN_LESSON;
                }
                if (r < 0) continue;
                Hit h = new Hit(HIT_GRAMMAR, k, null, null, id, r);
                h.line = line;
                out.add(h);
            }
            for (ClassBook.Prompt c : k.tips) {
                r = match(q, c.fa, c.en);
                if (r >= 0) out.add(new Hit(HIT_TIP, k, null, null, c.en, r));
            }
        }
        // "um" is a word of the notes on the clock, and three letters of Datum and zum: only the first is meant
        if (q.length() <= SHORT_QUERY) {
            boolean word = false;
            for (Hit h : out) word |= h.rank % IN_LESSON < 3;
            if (word) out.removeIf(h -> h.rank % IN_LESSON == 3);
        }
        // a kind with the word itself (rank 0) first, then the kinds in order; in a kind the better match, then the
        // book's order (a stable sort keeps it)
        int[] best = new int[HIT_TIP + 1], order = new int[HIT_TIP + 1];
        java.util.Arrays.fill(best, 3);
        for (Hit h : out) best[h.kind] = Math.min(best[h.kind], h.rank);
        for (int i = 0; i < FOUND_ORDER.length; i++) order[FOUND_ORDER[i]] = i;
        List<Hit> sorted = new ArrayList<>(out);
        sorted.sort((a, b) -> {
            int ea = best[a.kind] == 0 ? 0 : 1, eb = best[b.kind] == 0 ? 0 : 1;
            if (ea != eb) return Integer.compare(ea, eb);
            return a.kind != b.kind ? Integer.compare(order[a.kind], order[b.kind]) : Integer.compare(a.rank, b.rank);
        });
        List<Hit> shown = new ArrayList<>();
        int[] count = new int[HIT_TIP + 1];
        for (Hit h : sorted) if (count[h.kind]++ <= perKind) shown.add(h);
        return shown;
    }

    // ------------------------------------------------------------------ the whole book by kind

    /**
     * The book by kind ("Everything in one place"): all its questions, can-do lines, tips, grammar lessons, word
     * groups, the words of each article and kind, and the verbs with a prefix, from every Lektion.
     */
    static final int ALL_QUESTIONS = 0, ALL_CAN = 1, ALL_TIPS = 2, ALL_GRAMMAR = 3, ALL_GROUPS = 4, ALL_DER = 5,
            ALL_DIE = 6, ALL_DAS = 7, ALL_VERBS = 8, ALL_PREFIXES = 9, ALL_PHRASES = 10, ALL_OTHER = 11, ALL_PLURALS = 12,
            ALL_KINDS = 13;

    /** The grammar lesson with every "which word with what" of the course (um, am, im, bei, als, nach, zu, mit …). */
    static final String WHICH_WORD = "de-a1-which-word";

    /**
     * How a noun makes its plural ({@link #pluralPattern}), in the order "Plurals" shows them: -e (Tische), umlaut
     * and -e (Städte), -er (Kinder), umlaut and -er (Häuser), -n or -en (Lampen), -nen (Lehrerinnen), -s (Kinos),
     * no change (Zimmer), only an umlaut (Äpfel), another way (Museen), and no plural at all (Milch).
     */
    static final int PL_E = 0, PL_UML_E = 1, PL_ER = 2, PL_UML_ER = 3, PL_EN = 4, PL_NEN = 5, PL_S = 6, PL_SAME = 7,
            PL_UML = 8, PL_OTHER = 9, PL_NONE = 10;

    /** The word kind ({@link #kind}) of a kind of the book that is words, else -1. */
    static int wordKind(int what) {
        switch (what) {
            case ALL_DER: return KIND_DER;
            case ALL_DIE: return KIND_DIE;
            case ALL_DAS: return KIND_DAS;
            case ALL_VERBS: return KIND_VERB;
            case ALL_PHRASES: return KIND_PHRASE;
            case ALL_OTHER: return KIND_OTHER;
            default: return -1;
        }
    }

    /**
     * Everything of one kind in the book ({@code what}: {@link #ALL_QUESTIONS} …), as {@link Hit}s in the book's
     * order: a grammar lesson once, at its first Lektion; the verbs with a prefix ({@link #prefix}) each once,
     * ordered by their prefix, the separable ones (an-, auf-, zurück- …) first: {@link Hit#text} is the prefix and
     * {@link Hit#rank} 0 for a separable one, 1 for one that stays on the verb (be-, ver-, er- …).
     */
    static List<Hit> everything(List<ClassBook.Lektion> book, int what) {
        List<Hit> out = new ArrayList<>();
        if (book == null) return out;
        Set<String> seen = new java.util.HashSet<>();
        int words = wordKind(what);
        for (ClassBook.Lektion k : book) {
            switch (what) {
                case ALL_QUESTIONS:
                    for (ClassBook.Question q : k.ask) out.add(new Hit(HIT_QUESTION, k, null, q, "", 0));
                    break;
                case ALL_CAN:
                    for (ClassBook.Prompt c : k.can) out.add(new Hit(HIT_CAN, k, null, null, c.en, 0));
                    break;
                case ALL_TIPS:
                    for (ClassBook.Prompt c : k.tips) out.add(new Hit(HIT_TIP, k, null, null, c.en, 0));
                    break;
                case ALL_GRAMMAR:
                    for (String id : k.grammar) if (seen.add(id)) out.add(new Hit(HIT_GRAMMAR, k, null, null, id, 0));
                    break;
                case ALL_GROUPS:
                    for (String name : k.groups.keySet()) out.add(new Hit(HIT_GROUP, k, null, null, name, 0));
                    break;
                case ALL_PLURALS:
                    for (ClassBook.Word w : k.words) {
                        int pl = pluralPattern(w);
                        if (pl >= 0 && seen.add(w.de)) out.add(new Hit(HIT_WORD, k, w, null, "", pl));
                    }
                    break;
                case ALL_PREFIXES:
                    for (ClassBook.Word w : k.words) {
                        String[] pre = prefix(w);
                        if (pre != null && seen.add(w.de)) out.add(new Hit(HIT_WORD, k, w, null, pre[0], pre[1].isEmpty() ? 1 : 0));
                    }
                    break;
                default:
                    if (words >= 0) for (ClassBook.Word w : k.words) if (kind(w) == words) out.add(new Hit(HIT_WORD, k, w, null, "", 0));
            }
        }
        if (what == ALL_PREFIXES) {
            out.sort((a, b) -> a.rank != b.rank ? Integer.compare(a.rank, b.rank) : a.text.compareTo(b.text));
        }
        if (what == ALL_PLURALS) out.sort((a, b) -> Integer.compare(a.rank, b.rank));     // stable: book order in a group
        return out;
    }

    /**
     * How a noun of the book makes its plural ({@link #PL_E} …), from its singular and the plural the book gives;
     * {@link #PL_NONE} for a noun with none ("-"), -1 for a word that is no noun or whose plural is not given. Of
     * two plurals ("Balkone / Balkons") the first counts.
     */
    static int pluralPattern(ClassBook.Word w) {
        if (w.article().isEmpty() || w.plural.isEmpty()) return -1;
        if (w.plural.equals("-")) return PL_NONE;
        String s = w.bare(), p = w.plural.split("\\s*[/,]\\s*")[0].trim();
        if (p.isEmpty()) return -1;
        if (p.equals(s)) return PL_SAME;
        if (p.equals(s + "s")) return PL_S;
        if (s.endsWith("in") && p.equals(s + "nen")) return PL_NEN;
        if (p.equals(s + "n") || p.equals(s + "en")) return PL_EN;
        if (p.equals(s + "e")) return PL_E;
        if (p.equals(s + "er")) return PL_ER;
        String u = umlaut(s);
        if (!u.equals(s)) {
            if (p.equals(u)) return PL_UML;
            if (p.equals(u + "e")) return PL_UML_E;
            if (p.equals(u + "er")) return PL_UML_ER;
        }
        return PL_OTHER;
    }

    /**
     * The word with two dots on its last a, o, u or au (Haus → Häus, Mutter → Mütter, Apfelsaft → Apfelsäft); eu
     * takes none. The word as it is when it has no such vowel.
     */
    static String umlaut(String s) {
        for (int i = s.length() - 1; i >= 0; i--) {
            char c = s.charAt(i);
            int at = "aouAOU".indexOf(c);
            if (at < 0) continue;
            if ((c == 'u' || c == 'U') && i > 0) {
                char before = s.charAt(i - 1);
                if (before == 'a' || before == 'A') return s.substring(0, i - 1) + (before == 'a' ? 'ä' : 'Ä') + s.substring(i);
                if (before == 'e' || before == 'E') continue;
            }
            return s.substring(0, i) + "äöüÄÖÜ".charAt(at) + s.substring(i + 1);
        }
        return s;
    }

    /** A note's key among the ticked ones: its Lektion and its English (a note moved in the file keeps its tick). */
    static String noteKey(ClassBook.Lektion k, ClassBook.Prompt note) {
        return k.number + ":" + note.en;
    }

    /** The Lektion's notes of one kind ("" or null: all), without the ones in {@code known} (null: with them). */
    static List<ClassBook.Prompt> notes(ClassBook.Lektion k, String kind, Set<String> known) {
        List<ClassBook.Prompt> out = new ArrayList<>();
        for (ClassBook.Prompt t : k.tips) {
            if (kind != null && !kind.isEmpty() && !kind.equals(t.kind)) continue;
            if (known == null || !known.contains(noteKey(k, t))) out.add(t);
        }
        return out;
    }

    /**
     * A long line cut to about {@code max} letters around the first place that has the query (as a search compares
     * it), at spaces, with … where something is left out; the line as it is when it is short.
     */
    static String around(String line, String query, int max) {
        String s = line.trim();
        if (s.length() <= max) return s;
        String q = fold(query), umlauts = q.replace("ae", "a").replace("oe", "o").replace("ue", "u"), bare = q.replace(" ", "");
        int at = 0, best = NOWHERE;
        for (int i = 0; i < s.length() && best > 0; ) {
            int end = i;
            while (end < s.length() && !Character.isWhitespace(s.charAt(end))) end++;
            String w = fold(s.substring(i, Math.min(s.length(), Math.max(end, i + query.trim().length()))));
            // as match(): the word itself, then with ae, oe, ue for the umlauts, then without the (half) spaces
            int r = place(w, q, 0);
            if (r == NOWHERE) r = place(w, umlauts, 3);
            if (r == NOWHERE && bare.length() >= 2) {
                String wide = s.substring(i, Math.min(s.length(), Math.max(end, i + query.trim().length() + 2)));
                r = place(fold(wide).replace(" ", ""), bare, 6);
            }
            if (r < best) {
                best = r;
                at = i;
            }
            i = end + 1;
        }
        int from = Math.max(0, at - max / 3), to = Math.min(s.length(), from + max);
        if (to == s.length()) from = Math.max(0, to - max);
        if (from > 0) {
            int sp = s.indexOf(' ', from);
            from = sp < 0 || sp >= at ? from : sp + 1;
        }
        if (to < s.length()) {
            int sp = s.lastIndexOf(' ', to);
            to = sp <= at + q.length() ? to : sp;
        }
        return (from > 0 ? "… " : "") + s.substring(from, to).trim() + (to < s.length() ? " …" : "");
    }

    private static final int NOWHERE = 9;

    /** Where a word has the query, counted from {@code from}: it is the query, at its start, inside; or NOWHERE. */
    private static int place(String word, String q, int from) {
        return word.equals(q) ? from : word.startsWith(q) ? from + 1 : word.contains(q) ? from + 2 : NOWHERE;
    }

    /** In which Lektionen a grammar lesson is ("4, 5, 7"). */
    static List<Integer> lektionenOf(List<ClassBook.Lektion> book, String grammarId) {
        List<Integer> out = new ArrayList<>();
        if (book != null) for (ClassBook.Lektion k : book) if (k.grammar.contains(grammarId)) out.add(k.number);
        return out;
    }

    /**
     * The prefix of a verb of the book: {prefix, "|"} for a separable one, which comes off and goes to the end
     * (an|rufen: ich rufe an), {prefix, ""} for one that stays on (verstehen: ich verstehe); null for a verb with
     * none, or a word that is no verb.
     */
    static String[] prefix(ClassBook.Word w) {
        if (kind(w) != KIND_VERB) return null;
        GermanVerbs.Parts p = GermanVerbs.analyze(w.bare());
        if (p == null) return null;
        if (p.sep != null && !p.sep.isEmpty()) return new String[]{p.sep, "|"};
        if (p.insep != null && !p.insep.isEmpty()) return new String[]{p.insep, ""};
        return null;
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
        return quiz(words, status, explain, seed, max, noArticle, can, nouns, -1);
    }

    /**
     * A drill of one kind ({@link Question#MEANING}, {@link Question#ARTICLE} or {@link Question#PLURAL}) over
     * {@code words}, of one Lektion or of the whole book: the words answered wrong last, then those never asked, then
     * the ones answered right ({@link ClassWords#rank}).
     */
    static List<Question> drill(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> rank, Lang explain, long seed,
                                int max, Predicate<ClassBook.Word> noArticle, Nouns nouns, int kind) {
        return quiz(words, rank, explain, seed, max, noArticle, Can.NONE, nouns, kind);
    }

    /** The words a drill of this kind can ask, each once. */
    static List<ClassBook.Word> drillable(List<ClassBook.Word> words, Lang explain, Predicate<ClassBook.Word> noArticle,
                                          Nouns nouns, int kind) {
        List<ClassBook.Word> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        Random any = new Random(1);
        for (ClassBook.Word w : words) {
            boolean can = kind == Question.MEANING ? !namesItself(w, explain)
                    : !w.article().isEmpty() && !noArticle.test(w) && (kind == Question.ARTICLE || pluralChoices(w, any, nouns) != null);
            if (can && seen.add(w.de.toLowerCase(Locale.GERMAN))) out.add(w);
        }
        return out;
    }

    /** {@code only}: one kind of question, -1 for a mix. */
    private static List<Question> quiz(List<ClassBook.Word> words, ToIntFunction<ClassBook.Word> status, Lang explain, long seed,
                                       int max, Predicate<ClassBook.Word> noArticle, Can can, Nouns nouns, int only) {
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
        order.addAll(only < 0 ? known : unmet);
        order.addAll(only < 0 ? unmet : known);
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
            List<String> plurals = noun && one && (only < 0 || only == Question.PLURAL) ? pluralChoices(w, rnd, nouns) : null;
            List<Integer> kinds = new ArrayList<>();
            if (others) kinds.add(Question.MEANING);
            if (noun && one) kinds.add(Question.ARTICLE);
            if (plurals != null) kinds.add(Question.PLURAL);
            if (can.speak && others) kinds.add(Question.LISTEN);
            if (can.speak && typeable(w)) kinds.add(Question.TYPE);
            // said for its meaning only when no other word of the Lektion would be right for it
            if (can.hear && sayable(w) && !shown && sharing.get(right) == 1 && other.size() == meanings.size() - 1)
                kinds.add(Question.SAY);
            if (only >= 0) kinds.retainAll(Collections.singleton(only));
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
