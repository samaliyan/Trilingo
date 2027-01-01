package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Translate screen's order and lines (1.94): which translation comes first, a German verb's main forms, long
 * texts and their way to the reader. Practice (1.95): when the next reviews come, the review step of Learn's plan,
 * and the level's words a drill borrows.
 */
public final class UxTest {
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

    public static void main(String[] args) {
        cardOrder();
        verbForms();
        longText();
        forReader();
        readerKeepsOneCopy();
        latinWords();
        forecastByScope();
        reviewLesson();
        drillBorrowsLevelWords();
        drillAsksSavedWordsFirst();
        try {
            classWordsAreA1();
            savedWordsTogether();
            whenItComesBack();
        } catch (java.io.IOException e) {
            ok(false, "files: " + e);
        }
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The cards of a lookup, sorted as the screen sorts them. */
    static List<Lang> order(Lang source, Lang learning, Lang own) {
        List<Lang> out = new ArrayList<>();
        for (Lang l : Lang.values()) if (l != source) out.add(l);
        out.sort((a, b) -> Integer.compare(Lang.rank(a, source, learning, own), Lang.rank(b, source, learning, own)));
        return out;
    }

    static void cardOrder() {
        // a Persian speaker learning German: an English word shows German first, then Persian
        eq(Arrays.asList(Lang.DE, Lang.FA), order(Lang.EN, Lang.DE, Lang.FA), "EN word, learning DE, own FA");
        // a Persian word: German (learned) before English
        eq(Arrays.asList(Lang.DE, Lang.EN), order(Lang.FA, Lang.DE, Lang.FA), "FA word, learning DE");
        // learning English: English first
        eq(Arrays.asList(Lang.EN, Lang.DE), order(Lang.FA, Lang.EN, Lang.FA), "FA word, learning EN");
        // a German word: the learner's own language first when German itself is learned
        eq(Arrays.asList(Lang.FA, Lang.EN), order(Lang.DE, Lang.DE, Lang.FA), "DE word, learning DE, own FA");
        // explanations in English: English before Persian
        eq(Arrays.asList(Lang.EN, Lang.FA), order(Lang.DE, Lang.DE, Lang.EN), "DE word, own EN");
        // the source itself is never ranked before a translation
        ok(Lang.rank(Lang.DE, Lang.DE, Lang.DE, Lang.FA) > Lang.rank(Lang.EN, Lang.DE, Lang.DE, Lang.FA), "source last");
    }

    static void verbForms() {
        eq("sieht · sah · hat gesehen", GermanVerbs.principalParts("sehen"), "sehen");
        eq("sieht fern · sah fern · hat ferngesehen", GermanVerbs.principalParts("fernsehen"), "fernsehen (separable)");
        eq("geht · ging · ist gegangen", GermanVerbs.principalParts("gehen"), "gehen (sein)");
        eq("macht · machte · hat gemacht", GermanVerbs.principalParts("machen"), "machen (regular)");
        eq("ist · war · ist gewesen", GermanVerbs.principalParts("sein"), "sein");
        ok(GermanVerbs.principalParts("Haus") == null, "a noun has no verb forms");
        ok(GermanVerbs.principalParts("geht") == null, "only an infinitive");
        ok(GermanVerbs.principalParts(null) == null, "null");
        ok(GermanVerbs.principalParts("") == null, "empty");
        ok(GermanVerbs.principalParts("gehen sie") == null, "not a phrase");
    }

    static void longText() {
        StringBuilder b = new StringBuilder();
        while (Text.collapse(b.toString()).length() <= Text.MAX_LEN) b.append("Das ist ein Satz.\n\n ");
        String t = b.toString();
        ok(Text.tooLong(t), "a long text is cut by a lookup");
        eq(Text.MAX_LEN, Text.clean(t).length() <= Text.MAX_LEN ? Text.MAX_LEN : -1, "clean cuts it");
        ok(Text.collapse(t).length() > Text.MAX_LEN, "collapse keeps it whole");
        ok(!Text.collapse(t).contains("\n") && !Text.collapse(t).contains("  "), "collapse joins the spaces");
        eq(Text.clean(t), Text.clean(Text.collapse(t)), "clean of the whole text is the field's text");
        ok(!Text.tooLong("Haus"), "a word is not too long");
        // spaces alone do not make a text too long
        StringBuilder sp = new StringBuilder("Haus");
        for (int i = 0; i < 600; i++) sp.append(' ');
        ok(!Text.tooLong(sp.toString()), "trailing spaces are not counted");
    }

    static void forReader() {
        // the reader gets the text with its lines (paragraphs), not the one line a lookup takes
        eq("Erster Absatz.\n\nZweiter Absatz.", Text.forReader("  Erster Absatz.\r\n\r\nZweiter Absatz.\n "), "lines kept");
        eq("a\nb", Text.forReader("a\rb"), "an old Mac line break");
        eq("", Text.forReader(null), "null");
        // at most READER_MAX characters (an intent past about half a megabyte is refused)
        StringBuilder b = new StringBuilder();
        while (b.length() < Text.READER_MAX + 50) b.append("Wort ");
        eq(Text.READER_MAX, Text.forReader(b.toString()).length(), "cut to READER_MAX");
        // a surrogate pair at the cut is not split
        StringBuilder e = new StringBuilder();
        for (int i = 0; i < Text.READER_MAX - 1; i++) e.append('a');
        e.append("\uD83D\uDE00 und mehr");
        String cut = Text.forReader(e.toString());
        ok(!Character.isHighSurrogate(cut.charAt(cut.length() - 1)), "no half emoji at the end");
        eq(Text.READER_MAX - 1, cut.length(), "cut before the pair");
    }

    /** The same text sent to the reader twice is kept once, and comes to the top with the page it was read to. */
    static void readerKeepsOneCopy() {
        java.io.File dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("ux-lib").toFile();
            Library lib = new Library(dir);
            String text = "Das ist ein Text.\n\nEr hat zwei Absätze und ist lang genug.";
            Library.Item a = lib.add(null, "", Lang.DE, text, 1000);
            ok(a != null, "kept");
            if (a == null) return;
            lib.update(a, 3, 5, 40, 2000);
            Library.Item other = lib.add(null, "", Lang.DE, "Ein anderer Text, ganz anders.", 3000);
            ok(other != null && other.id.equals(lib.items().get(0).id), "the newer text on top");
            int files = textFiles(dir);
            Library.Item again = lib.add(null, "", Lang.DE, text, 4000);
            ok(again != null && a.id.equals(again.id), "the same entry again");
            eq(2, lib.items().size(), "no second copy");
            eq(files, textFiles(dir), "no second file");
            eq(a.id, lib.items().get(0).id, "it comes to the top");
            // read again from the files: the place and the move to the top were saved
            Library back = new Library(dir);
            eq(a.id, back.items().get(0).id, "on top after a restart");
            eq(3, back.items().get(0).page, "with the page it was read to");
            // the same words in another language's list, or another source, are another text
            Library.Item en = lib.add(null, "", Lang.EN, text, 5000);
            ok(en != null && !en.id.equals(a.id), "another language: another entry");
            Library.Item src = lib.add(null, "https://example.org", Lang.DE, text, 6000);
            ok(src != null && !src.id.equals(a.id), "another source: another entry");
            eq(4, new Library(dir).items().size(), "saved");
        } catch (java.io.IOException x) {
            ok(false, "temp dir: " + x);
        } finally {
            delete(dir);
        }
    }

    /**
     * The words of a grammar note (CommonMistake): letter ranges now, as Android 8 refuses the IsLatin class; the
     * same words as Java's IsLatin class finds in German, English, French and mixed Persian text.
     */
    static void latinWords() {
        java.util.regex.Pattern old = java.util.regex.Pattern.compile("[\\p{IsLatin}]+(?:['’][\\p{IsLatin}]+)?");
        String[] texts = {"Er sprecht! Grüß dich, Straße.", "I don’t know; l'été est là.", "اشتباه رایج: ich habe gegangen → ich bin gegangen",
                "Ærø, Œuvre, ŁÓDŹ, Ştefan, Nguyễn", "x × y ÷ z", ""};
        for (String t : texts) {
            List<String> want = new ArrayList<>();
            java.util.regex.Matcher m = old.matcher(t);
            while (m.find()) want.add(m.group().toLowerCase(java.util.Locale.GERMAN).replace('’', '\''));
            eq(want, CommonMistake.words(t), "words of: " + t);
        }
        eq(Arrays.asList("er", "sprecht"), CommonMistake.words("Er sprecht!"), "the example of the method");
    }

    /** The text files a library keeps (one per text), in its folder and below. */
    static int textFiles(java.io.File dir) {
        int n = 0;
        java.io.File[] all = dir.listFiles();
        if (all != null) for (java.io.File f : all) {
            if (f.isDirectory()) n += textFiles(f);
            else if (!f.getName().endsWith(".json")) n++;
        }
        return n;
    }

    static void delete(java.io.File f) {
        if (f == null) return;
        java.io.File[] in = f.listFiles();
        if (in != null) for (java.io.File g : in) delete(g);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
    /** "Next: … tomorrow" counts only the words the review would show: of its folder and its language. */
    static void forecastByScope() {
        try {
            java.io.File dir = java.nio.file.Files.createTempDirectory("trilingo-fc").toFile();
            Notebook nb = new Notebook(new java.io.File(dir, "notebook.json"));
            long now = Progress.dayStart(1_760_000_000_000L) + 10 * 3_600_000L;      // 10:00 of a day
            nb.save(Lang.DE, "Hund", "dog\nسگ", "", now).due = now + 3 * 3_600_000L;               // later today
            nb.save(Lang.EN, "house", "Haus\nخانه", "", now).due = now + Progress.DAY;             // tomorrow
            nb.save(Lang.DE, "Tisch", "table\nمیز", "Class", now).due = now + 3 * Progress.DAY;   // in 3 days
            eq("[1, 1, 0, 1, 0, 0, 0]", Arrays.toString(nb.forecast(now, 7)), "all words");
            eq("[1, 0, 0, 1, 0, 0, 0]", Arrays.toString(nb.forecast(null, Lang.DE, now, 7)), "German only");
            eq("[0, 1, 0, 0, 0, 0, 0]", Arrays.toString(nb.forecast(null, Lang.EN, now, 7)), "English only");
            eq("[0, 0, 0, 1, 0, 0, 0]", Arrays.toString(nb.forecast("Class", null, now, 7)), "one folder");
            eq("[1, 3]", Arrays.toString(Notebook.nextUp(nb.forecast("Class", null, now, 7))), "next: 1 in 3 days");
            eq("[1, 0]", Arrays.toString(Notebook.nextUp(nb.forecast(now, 7))), "next: later today");
            eq("[0, -1]", Arrays.toString(Notebook.nextUp(new int[7])), "nothing in a week");
            eq(0, nb.due(null, null, null, now, 100).size(), "nothing due now: the review is caught up");
            for (java.io.File f : dir.listFiles()) f.delete();
            dir.delete();
        } catch (java.io.IOException e) {
            ok(false, "temp dir: " + e);
        }
    }

    static Course.WordState word(Course c, String w, boolean noun) {
        return c.candidate(Lang.DE, w, noun ? "der " + w : w, "meaning of " + w, noun, false);
    }

    /** Learn's review step: the words due only (no new words), each once, at most the step's size. */
    static void reviewLesson() {
        Course c = new Course(null);
        List<Course.Entry> pool = new ArrayList<>();
        for (String w : new String[]{"Hund", "Tisch", "Stuhl", "Lampe", "Haus"}) pool.add(new Course.Entry(w, w, "x " + w, false, false));
        List<Course.WordState> due = new ArrayList<>();
        for (int i = 0; i < 20; i++) due.add(word(c, "Wort" + i, false));
        due.add(due.get(0));                                                // twice in the list: once in the lesson
        List<Course.Exercise> ex = c.review(due, pool, new java.util.Random(1), 15);
        eq(15, ex.size(), "at most 15 words");
        java.util.Set<String> seen = new java.util.HashSet<>();
        boolean intro = false;
        for (Course.Exercise e : ex) {
            seen.add(e.word.key());
            intro |= e.kind == Course.INTRO;
        }
        eq(15, seen.size(), "each word once");
        ok(!intro, "no new word in a review");
        eq("Wort0", ex.get(0).word.word, "the most overdue first");
        eq(3, c.review(due.subList(0, 3), pool, new java.util.Random(1), 15).size(), "a short list: all of it");
    }

    /**
     * der·die·das from Practice with nothing met in Learn and nothing saved: the level's nouns are borrowed, so the
     * drill starts; a borrowed word stays out of the course (Learn still introduces it).
     */
    static void drillBorrowsLevelWords() {
        Course c = new Course(null);
        List<Course.Entry> level = new ArrayList<>();
        for (String w : new String[]{"Hund", "Tisch", "Lampe"}) level.add(new Course.Entry(w, "der " + w, "x", true, false));
        level.add(new Course.Entry("gehen", "gehen", "go", false, true));
        eq(0, c.drill(Lang.DE, Course.ARTICLE, new ArrayList<>(), level, new java.util.Random(2), 10).size(),
                "before: nothing to drill (the old \"save nouns first\")");
        List<Course.WordState> borrowed = new ArrayList<>();
        for (Course.Entry e : level) borrowed.add(c.visitor(Lang.DE, e));
        ok(borrowed.get(0).visitor, "a level word not met is borrowed");
        eq(null, c.state(Lang.DE, "Hund"), "and is not in the course");
        List<Course.Exercise> ex = c.drill(Lang.DE, Course.ARTICLE, borrowed, level, new java.util.Random(2), 10);
        eq(3, ex.size(), "the level's nouns are drilled (not the verb)");
        for (Course.Exercise e : ex) eq(Course.ARTICLE_Q, e.kind, "an article question: " + e.word.word);
        c.answer(ex.get(0), WordQuiz.RIGHT, true, 1_000L);
        eq(null, c.state(Lang.DE, ex.get(0).word.word), "answered, still not in the course");
        // a word met in Learn is the course's own, not a borrowed copy
        Course.WordState met = c.adopt(c.candidate(Lang.DE, "Stuhl", "der Stuhl", "chair", true, false));
        Course.WordState again = c.visitor(Lang.DE, new Course.Entry("Stuhl", "der Stuhl", "chair", true, false));
        ok(again == met && !again.visitor, "a met word: the course's own");
    }

    /** 2.19: a drill asks the mistakes, then the saved words, and the level's only when those are not enough. */
    static void drillAsksSavedWordsFirst() {
        for (int skill : new int[]{Course.ARTICLE, Course.FORM, Course.SPEAKING}) for (int own : new int[]{0, 3, 30}) for (int seed = 0; seed < 20; seed++) {
            String what = "skill " + skill + ", " + own + " saved, order " + seed;
            boolean noun = skill != Course.FORM;
            String[] verbs = {"gehen", "kommen", "machen", "sagen", "lernen", "kaufen", "spielen", "wohnen", "arbeiten", "fragen", "suchen", "holen"};
            Course c = new Course(null);
            List<Course.WordState> saved = new ArrayList<>(), level = new ArrayList<>();
            java.util.Set<String> mine = new java.util.HashSet<>();
            for (int k = 0; k < (noun ? own : Math.min(own, 6)); k++) {
                String w = noun ? "Eigen" + (char) ('a' + k % 26) + k : verbs[k];
                mine.add(w);
                saved.add(c.candidate(Lang.DE, w, noun ? "der " + w : w, "x", noun, !noun));
                // a saved word of the level is there twice: asked once
                if (k == 0) level.add(c.visitor(Lang.DE, new Course.Entry(w, noun ? "der " + w : w, "x", noun, !noun)));
            }
            // a saved word of the other kind is not asked for an article or a verb form
            saved.add(c.candidate(Lang.DE, "Anders", "Anders", "x", !noun, noun));
            for (int k = 0; k < (noun ? 40 : 6); k++) {
                String w = noun ? "Stufe" + k : verbs[6 + k];
                level.add(c.visitor(Lang.DE, new Course.Entry(w, noun ? "der " + w : w, "x", noun, !noun)));
            }
            Course.WordState wrong = c.adopt(c.candidate(Lang.DE, noun ? "Fehler" : "geben", noun ? "der Fehler" : "geben", "x", noun, !noun));
            wrong.mistakes[skill] = 1;
            if (skill == Course.SPEAKING) mine.add("Anders");
            List<Course.Exercise> ex = c.drill(Lang.DE, skill, saved, level, new ArrayList<>(), new java.util.Random(seed), 10);
            ok(!ex.isEmpty() && ex.get(0).word == wrong, what + ": the mistake first");
            java.util.Set<String> asked = new java.util.HashSet<>();
            for (Course.Exercise e : ex) ok(asked.add(e.word.word), what + ": asked once: " + e.word.word);
            int first = Math.min(9, mine.size());
            for (int k = 1; k < ex.size(); k++) eq(k <= first, mine.contains(ex.get(k).word.word), what + ": saved before the level's, at " + k);
            if (noun) eq(10, ex.size(), what + ": a whole round");
        }
    }

    /**
     * 1.97: the German levels put basic A1 words at B1 to C1 (Banane B2, Februar B2, dreizehn C1, Fahrkarte C1),
     * which coloured them "above your level" in the Reader and in Words from a text. The class plan's words and
     * a few everyday ones are A1 now.
     */
    static void classWordsAreA1() throws java.io.IOException {
        Levels de = Levels.read(new java.io.FileInputStream("app/src/main/assets/levels_de.txt"));
        for (String w : new String[]{"Bahnhof", "Banane", "Februar", "dreizehn", "Brötchen", "Fahrkarte", "Apotheke",
                "Ausgang", "Eingang", "Haltestelle", "Supermarkt", "Flughafen", "braun", "Freizeit"})
            eq("A1", de.of(w, Lang.DE, null), "A1: " + w);
        eq("C1", de.of("abbekommen", Lang.DE, null), "other words keep their level");
    }

    /** 1.97: Saved words moves and removes selected words at once (one Undo for all), and a meaning is edited. */
    static void savedWordsTogether() throws java.io.IOException {
        java.io.File dir = java.nio.file.Files.createTempDirectory("trilingo-sel").toFile();
        java.io.File file = new java.io.File(dir, "notebook.json");
        Notebook nb = new Notebook(file);
        for (String w : new String[]{"Hund", "Katze", "Maus"}) nb.save(Lang.DE, w, w.toLowerCase(), "", 1_000);
        List<Notebook.Card> two = Arrays.asList(nb.get(Lang.DE, "Hund"), nb.get(Lang.DE, "Katze"));
        eq(2, nb.moveAll(two, "Tiere"), "two moved");
        eq(2, nb.count("Tiere"), "in the folder");
        ok(nb.folders().contains("Tiere"), "the folder is made");
        eq(2, new Notebook(file).count("Tiere"), "and written");
        List<Notebook.Removed> gone = nb.removeAll(two, 2_000);
        eq(2, gone.size(), "two removed");
        eq(1, nb.count(null), "one left");
        eq(1, new Notebook(file).count(null), "written once for all");
        nb.undoRemoveAll(gone);
        eq(3, nb.count(null), "Undo puts both back");
        eq("Tiere", nb.get(Lang.DE, "Hund").folder, "in their folder");
        eq(2, new Notebook(file).count("Tiere"), "and written");
        ok(nb.editBack(Lang.DE, "Maus", "mouse · موش"), "a meaning edited");
        eq("mouse · موش", new Notebook(file).get(Lang.DE, "Maus").back, "kept");
        ok(!nb.editBack(Lang.DE, "Maus", "  "), "an empty meaning is not taken");
        // a card not saved (a recent word in a review) is not "removed": nothing to undo for it
        Notebook.Card loose = new Notebook.Card();
        loose.lang = Lang.DE;
        loose.word = "Maus";
        loose.back = "x";
        eq(0, nb.removeAll(Arrays.asList(loose), 4_000).size(), "only saved cards are removed");
        ok(nb.isSaved(Lang.DE, "Maus"), "the saved word of that name stays");
    }

    /** The line under a saved word: minutes, then hours, then days and months. */
    static void whenItComesBack() {
        long min = 60_000L, hour = 60 * min, day = 24 * hour;
        eq("40 min", Notebook.whenText(40 * min), "minutes");
        eq("5 h", Notebook.whenText(5 * hour), "hours, not 300 min");
        eq("1 h", Notebook.whenText(61 * min), "an hour");
        eq("1 day", Notebook.whenText(day - min), "almost a day");
        eq("3 days", Notebook.whenText(3 * day), "days");
        eq("2 months", Notebook.whenText(60 * day), "months");
    }
}
