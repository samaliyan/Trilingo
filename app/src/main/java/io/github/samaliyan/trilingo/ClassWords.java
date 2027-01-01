package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The cards of My class, apart from the learner's own saved words: what is learned or saved in My class is reviewed
 * there only, and what the learner saves elsewhere only in Review. Each has its own {@link Notebook}, so a word that is
 * in both has a card in each, with reviews of its own. Before 2.20 the book's words were in the saved words, in a folder
 * for each Lektion: {@link #split} moves them. Pure Java.
 */
final class ClassWords {
    private ClassWords() {
    }

    private static final Pattern FOLDER = Pattern.compile(Pattern.quote(ClassBook.BOOK) + " · Lektion (\\d+)");

    /** The Lektion whose folder this is ({@link ClassPlan#folder}), 0 for any other folder. */
    static int lektionOf(String folder) {
        Matcher m = FOLDER.matcher(folder == null ? "" : folder);
        return m.matches() && m.group(1).length() < 4 ? Integer.parseInt(m.group(1)) : 0;
    }

    /** Whether the saved words have cards in a Lektion's folder: there is something to {@link #split}. */
    static boolean toSplit(Notebook own) {
        for (Notebook.Card c : own.all()) if (c.lang == Lang.DE && lektionOf(c.folder) > 0) return true;
        return false;
    }

    /**
     * Moves the book's words out of the saved words {@code own} into {@code cls}: the cards in the folder of a Lektion
     * that are words of the book, with their reviews. A word put there that the book does not have (from one of the app's
     * word groups) stays the learner's own. Returns the cards moved. On the thread of the saved words.
     */
    static List<Notebook.Card> split(Notebook own, Notebook cls, List<ClassBook.Lektion> book) {
        List<Notebook.Card> moved = new ArrayList<>();
        if (book == null || book.isEmpty()) return moved;
        Map<String, List<ClassBook.Word>> words = new HashMap<>();
        for (ClassBook.Lektion k : book) for (ClassBook.Word w : k.words) for (String f : ClassPlan.forms(w))
            words.computeIfAbsent(Text.key(f), x -> new ArrayList<>()).add(w);
        Set<String> folders = new HashSet<>();
        for (Notebook.Card c : own.all()) {
            if (c.lang != Lang.DE || lektionOf(c.folder) == 0) continue;
            boolean ofBook = false;
            List<ClassBook.Word> like = words.get(Text.key(c.word));
            if (like != null) for (ClassBook.Word w : like) ofBook |= ClassPlan.fits(w, c.word);
            if (!ofBook) continue;
            folders.add(c.folder);
            own.drop(c);
            add(cls, c);
            moved.add(c);
        }
        for (String f : folders) own.dropFolder(f);
        if (!moved.isEmpty()) cls.save();                // (and the saved words with it)
        return moved;
    }

    /** Whether a card spelled {@code card} is the word {@code w}. */
    static boolean is(ClassBook.Word w, String card) {
        for (String f : ClassPlan.forms(w)) if (Text.key(f).equals(Text.key(card))) return ClassPlan.fits(w, card);
        return false;
    }

    private static void add(Notebook cls, Notebook.Card c) {
        Notebook.Card there = cls.at(c.key());
        if (there == null) cls.put(c);
        else Notebook.unite(there, c);
    }

    /**
     * The learner's own saved words that the book has too come in My class as well, with a card of their own that starts
     * where the other one is. Each only once ({@code before}: the keys that came already): one taken off in My class does
     * not come back. Returns the keys that came now.
     */
    static Set<String> adopt(Notebook own, Notebook cls, List<ClassBook.Lektion> book, Set<String> before) {
        Set<String> now = new HashSet<>();
        if (book == null) return now;
        boolean added = false;
        for (ClassBook.Lektion k : book) for (ClassBook.Word w : k.words) {
            String key = key(w);
            if (before.contains(key) || now.contains(key)) continue;
            Notebook.Card c = ClassPlan.card(w, f -> own.taught(Lang.DE, f, ClassPlan.back(w)));
            if (c == null || !c.saved || c.back == null || c.back.trim().isEmpty()) continue;
            now.add(key);
            if (ClassPlan.card(w, f -> cls.taught(Lang.DE, f, ClassPlan.back(w))) != null) continue;
            Notebook.Card x = copy(c);
            x.folder = ClassPlan.folder(k);
            cls.put(x);
            added = true;
        }
        if (added) cls.save();
        return now;
    }

    /** A word of the book in the settings: the same in every Lektion it is in. */
    static String key(ClassBook.Word w) {
        return ClassPlan.key(w).toLowerCase(Locale.GERMAN);
    }

    private static Notebook.Card copy(Notebook.Card c) {
        Notebook.Card x = new Notebook.Card();
        x.lang = c.lang;
        x.word = c.word;
        x.back = c.back;
        x.folder = c.folder;
        x.saved = c.saved;
        x.added = c.added;
        x.due = c.due;
        x.interval = c.interval;
        x.reps = c.reps;
        x.lapses = c.lapses;
        x.stability = c.stability;
        x.difficulty = c.difficulty;
        x.last = c.last;
        x.example = c.example;
        x.exampleTr = c.exampleTr;
        x.paged = c.paged;
        x.star = c.star;
        return x;
    }

    /** All the cards of both, a word that is in both once (the one reviewed more): for the numbers of Progress. */
    static List<Notebook.Card> both(Notebook own, Notebook cls) {
        Map<String, Notebook.Card> out = new java.util.LinkedHashMap<>();
        for (Notebook.Card c : own.all()) out.put(c.key(), c);
        for (Notebook.Card c : cls.all()) out.merge(c.key(), c, (a, b) -> b.reps > a.reps ? b : a);
        return new ArrayList<>(out.values());
    }

    /** How many words are saved, here or there, each once. */
    static int saved(Notebook own, Notebook cls) {
        Set<String> keys = new HashSet<>();
        for (Notebook.Card c : own.all()) if (c.saved) keys.add(c.key());
        for (Notebook.Card c : cls.all()) if (c.saved) keys.add(c.key());
        return keys.size();
    }

    // ------------------------------------------------------------------ the drills

    /** Questions in one round of a drill. */
    static final int ROUND = 20;
    /** The three drills: what a word means, its article, its plural. */
    static final int[] DRILLS = {ClassPlan.Question.MEANING, ClassPlan.Question.ARTICLE, ClassPlan.Question.PLURAL};

    /** How the learner answered a word in a drill last, as its key in the settings: "1:der tisch". */
    static String answer(int kind, ClassBook.Word w) {
        return kind + ":" + w.de.toLowerCase(Locale.GERMAN);
    }

    /**
     * Where a word is in a drill, as {@link ClassPlan#LEARNING} (answered wrong last: asked first), {@link ClassPlan#NEW}
     * (never asked: next) or {@link ClassPlan#KNOWN} (right last: asked again when all the others were).
     */
    static int rank(int kind, ClassBook.Word w, Set<String> right, Set<String> wrong) {
        String a = answer(kind, w);
        return wrong.contains(a) ? ClassPlan.LEARNING : right.contains(a) ? ClassPlan.KNOWN : ClassPlan.NEW;
    }
}
