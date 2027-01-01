package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** My class apart from the saved words: its own cards, the old ones moved, a word in both, and the three drills. */
public final class ClassWordsTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static List<ClassBook.Lektion> book;
    static Nouns nouns;
    static final long NOW = 1_800_000_000_000L;

    public static void main(String[] args) throws IOException {
        try (InputStream in = new FileInputStream("app/src/main/assets/" + ClassBook.FILE)) {
            book = ClassBook.read(in).lektionen;
        }
        try (InputStream in = new FileInputStream("app/src/main/assets/de_nouns.txt")) {
            nouns = Nouns.read(in);
        }
        eq(12, book.size(), "the plan");
        folders();
        split();
        adopt();
        sharedDays();
        backup();
        drills();
        course();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static ClassBook.Word word(int lektion, String de) {
        for (ClassBook.Word w : book.get(lektion - 1).words) if (w.de.equals(de)) return w;
        throw new AssertionError(de + " is not in Lektion " + lektion);
    }

    static ClassBook.Word noun(int lektion, int n) {
        for (ClassBook.Word w : book.get(lektion - 1).words) if (!w.article().isEmpty() && !w.shared && n-- == 0) return w;
        throw new AssertionError();
    }

    static void folders() {
        for (ClassBook.Lektion k : book) eq(k.number, ClassWords.lektionOf(ClassPlan.folder(k)), "the folder of Lektion " + k.number);
        for (String f : new String[]{"", null, "Class", "Starten wir! A1", "Starten wir! A1 · Lektion x", "Starten wir! A1 · Lektion 3 old"})
            eq(0, ClassWords.lektionOf(f), "no Lektion's folder: " + f);
    }

    static void split() throws IOException {
        File dir = Files.createTempDirectory("classwords").toFile();
        File a = new File(dir, "notebook.json"), b = new File(dir, "class_words.json");
        Notebook own = new Notebook(a);
        ClassBook.Word n1 = noun(1, 0), n2 = noun(2, 1);
        String f1 = ClassPlan.folder(book.get(0)), f2 = ClassPlan.folder(book.get(1));
        own.save(Lang.DE, n1.bare(), "meins", f1, NOW);
        own.answer(own.get(Lang.DE, n1.bare()), Notebook.GOOD, NOW);
        long due = own.get(Lang.DE, n1.bare()).due;
        own.save(Lang.DE, n2.bare(), "zwei", f2, NOW);
        own.save(Lang.DE, "Quantenphysik", "quantum physics", f1, NOW);      // put there from a word group: not of the book
        own.save(Lang.DE, noun(3, 0).bare(), "three", "Class", NOW);         // the learner's own folder: stays
        own.save(Lang.EN, "house", "خانه", "", NOW);
        ok(ClassWords.toSplit(own), "there is something to move");
        Notebook cls = new Notebook(b, own);
        List<Notebook.Card> moved = ClassWords.split(own, cls, book);
        eq(2, moved.size(), "two words of the book moved");
        eq(null, own.get(Lang.DE, n1.bare()), "no longer among the saved words");
        ok(own.isSaved(Lang.DE, "Quantenphysik"), "a word the book does not have stays");
        ok(own.isSaved(Lang.DE, noun(3, 0).bare()), "a word in the learner's own folder stays");
        ok(own.folders().contains(f1) && !own.folders().contains(f2), "only an empty Lektion's folder goes: " + own.folders());
        Notebook.Card c = cls.get(Lang.DE, n1.bare());
        ok(c != null && c.saved && c.reps == 1 && c.due == due && c.back.equals("meins") && c.folder.equals(f1), "moved with its reviews, meaning, folder");
        // both files written: nothing lost, nothing twice
        Notebook own2 = new Notebook(a), cls2 = new Notebook(b, own2);
        eq(3, own2.count(null), "the saved words read again");
        eq(2, cls2.count(null), "the cards of My class read again");
        eq(0, ClassWords.split(own2, cls2, book).size(), "a second time: only what is not of the book is left");
        // reviews: each only its own
        eq(0L, own2.due(null, Lang.DE, null, NOW + 400L * Notebook.DAY, 100).stream().filter(x -> x.word.equals(n1.bare())).count(), "Review does not ask the book's word");
        eq(2, cls2.due(null, Lang.DE, null, NOW + 400L * Notebook.DAY, 100).size(), "My class asks its own two");
        // an older backup's card of a word that is there already: one card, the one reviewed more
        own2.save(Lang.DE, n1.bare(), "meins", f1, NOW);
        ClassWords.split(own2, cls2, book);
        eq(2, cls2.count(null), "united, not twice");
        eq(1, cls2.get(Lang.DE, n1.bare()).reps, "its reviews kept");
        eq(0, ClassWords.split(own2, cls2, null).size(), "no plan: nothing moved");
    }

    static void adopt() {
        Notebook own = new Notebook(null), cls = new Notebook(null, own);
        ClassBook.Word w = noun(4, 2);
        own.save(Lang.DE, w.bare(), ClassPlan.back(w), "Class", NOW);
        own.save(Lang.DE, "Quantenphysik", "quantum physics", "", NOW);
        Set<String> came = ClassWords.adopt(own, cls, book, Collections.emptySet());
        eq(1, came.size(), "one saved word is of the book");
        ok(own.isSaved(Lang.DE, w.bare()) && cls.isSaved(Lang.DE, w.bare()), "the word is in both");
        ok(ClassWords.lektionOf(cls.get(Lang.DE, w.bare()).folder) > 0, "there in its Lektion's folder");
        ok(own.get(Lang.DE, w.bare()) != cls.get(Lang.DE, w.bare()), "a card of its own in each");
        cls.answer(cls.get(Lang.DE, w.bare()), Notebook.EASY, NOW);
        eq(0, own.get(Lang.DE, w.bare()).reps, "reviewed in My class only");
        eq(2, ClassWords.both(own, cls).size(), "counted once");
        eq(2, ClassWords.saved(own, cls), "saved, each once");
        // taken off in My class: it does not come back, and stays among the saved words
        cls.remove(Lang.DE, w.bare(), NOW);
        eq(0, ClassWords.adopt(own, cls, book, came).size(), "not a second time");
        ok(!cls.isSaved(Lang.DE, w.bare()) && own.isSaved(Lang.DE, w.bare()), "taken off there only");
    }

    static void sharedDays() throws IOException {
        File dir = Files.createTempDirectory("classdays").toFile();
        File a = new File(dir, "notebook.json"), b = new File(dir, "class_words.json");
        Notebook own = new Notebook(a), cls = new Notebook(b, own);
        long now = System.currentTimeMillis();
        cls.practiced(true, now);
        cls.save(Lang.DE, "Haus", "house", "x", now);
        ok(own.progress == cls.progress, "one streak");
        eq(1, new Notebook(a).progress.week(now, Progress.PRACTICE, 0), "written with the saved words");
        ok(!new String(Files.readAllBytes(b.toPath()), "UTF-8").contains("\"log\""), "not in the class's file");
    }

    static void backup() {
        Notebook own = new Notebook(null), cls = new Notebook(null, own);
        own.save(Lang.DE, "Haus", "house", "", NOW);
        cls.save(Lang.DE, "Haus", "house", "f", NOW);
        cls.save(Lang.DE, "Baum", "tree", "f", NOW);
        String json = Backup.create(new HashMap<>(), own.toJson(), null, null, null, null, null, cls.toJson(), NOW, "2.20");
        Backup.Contents c = Backup.read(json);
        eq(2, c.savedWords, "saved words in the backup, each once");
        Notebook back = new Notebook(null, new Notebook(null));
        eq(2, back.merge(c.classJson), "the class's words restored");
        ok(back.isSaved(Lang.DE, "Baum"), "as they were");
        eq(null, Backup.read(Backup.create(new HashMap<>(), own.toJson(), null, null, null, null, null, NOW, "2.19")).classJson, "an older backup has none");
    }

    static void drills() {
        List<ClassBook.Word> words = book.get(2).words;
        java.util.function.Predicate<ClassBook.Word> several = w -> ClassPlan.severalArticles(nouns, w);
        for (Lang explain : new Lang[]{Lang.FA, Lang.EN}) for (int kind : ClassWords.DRILLS) {
            List<ClassBook.Word> can = ClassPlan.drillable(words, explain, several, nouns, kind);
            ok(can.size() >= 10, "Lektion 3 has words for drill " + kind + ": " + can.size());
            Set<String> right = new HashSet<>(), wrong = new HashSet<>(), asked = new HashSet<>();
            String missed = null;
            int rounds = 0;
            // round after round: only this kind, every word once before one answered right comes again, the missed one first
            while (asked.size() < can.size() && rounds < 20) {
                List<ClassPlan.Question> qs = ClassPlan.drill(can, w -> ClassWords.rank(kind, w, right, wrong), explain, 7 + rounds,
                        ClassWords.ROUND, several, nouns, kind);
                eq(Math.min(ClassWords.ROUND, can.size()), qs.size(), "a full round");
                if (missed != null) eq(missed, qs.get(0).word.de, "the missed word first");
                for (ClassPlan.Question q : qs) {
                    eq(kind, q.kind, "one kind only");
                    ok(words.contains(q.word), "a word of the Lektion: " + q.word.de);
                    ok(q.answer >= 0 && q.answer < q.choices.size(), "an answer to choose");
                    String a = ClassWords.answer(kind, q.word);
                    asked.add(a);
                    right.add(a);
                    wrong.remove(a);
                }
                missed = qs.get(3).word.de;
                right.remove(ClassWords.answer(kind, qs.get(3).word));
                wrong.add(ClassWords.answer(kind, qs.get(3).word));
                rounds++;
            }
            eq(can.size(), asked.size(), "every word asked in " + rounds + " rounds");
            ok(rounds <= can.size() / (ClassWords.ROUND - 1) + 1, "none twice before all were asked: " + rounds);
        }
        // the whole book, each word once, fast enough for a tap
        List<ClassBook.Word> all = new java.util.ArrayList<>();
        for (ClassBook.Lektion k : book) all.addAll(k.words);
        List<ClassBook.Word> art = ClassPlan.drillable(all, Lang.FA, several, nouns, ClassPlan.Question.ARTICLE);
        Set<String> seen = new HashSet<>();
        for (ClassBook.Word w : art) ok(seen.add(w.de) && !w.article().isEmpty(), "a noun, once: " + w.de);
        ok(art.size() > 300, "the nouns of the book: " + art.size());
        ok(ClassWords.is(art.get(0), art.get(0).bare()) && !ClassWords.is(art.get(0), art.get(1).bare()), "a card of this word, not of another");
        eq(ClassPlan.NEW, ClassWords.rank(1, art.get(0), Collections.emptySet(), Collections.emptySet()), "never asked");
        ok(!ClassWords.answer(1, art.get(0)).equals(ClassWords.answer(2, art.get(0))), "each kind for itself");
    }

    /** A word met and missed in a lesson of My class is not in My mistakes, until it is asked outside it. */
    static void course() {
        Course c = new Course(null);
        c.learning = Lang.DE;
        Course.Entry e = new Course.Entry("Tisch", "der Tisch", "table", true, false);
        List<Course.Exercise> ex = c.newWordsLesson(Lang.DE, Arrays.asList(e), Arrays.asList(e, new Course.Entry("Haus", "das Haus", "house", true, false)), NOW, new java.util.Random(1));
        Course.WordState s = ex.get(0).word;
        c.met(s, NOW, false);
        s.mistakes[Course.MEANING] = 1;
        eq(0, c.weak(Lang.DE).size(), "a mistake of My class stays there");
        eq(0, c.drill(Lang.DE, Course.ARTICLE, null, Collections.emptyList(), new java.util.Random(1), 10).size(), "nor in Practice's drills");
        Course again = new Course(null);
        again.merge(c.toJson());
        ok(again.state(Lang.DE, "Tisch").book, "kept in the file");
        c.answer(ex.get(1), WordQuiz.RIGHT, true, NOW);
        ok(!s.book, "asked outside My class: the learner's own from then on");
    }
}
