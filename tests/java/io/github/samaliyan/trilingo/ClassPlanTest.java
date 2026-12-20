package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** "My class" screens' logic ({@link ClassPlan}): word states, progress, themes, before / after class, the quiz. */
public final class ClassPlanTest {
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

    public static void main(String[] args) throws IOException {
        status();
        words();
        progress();
        beforeAfter();
        quiz();
        settings();
        realPlan();
        forms();
        saving();
        articles();
        reviewWhere();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static ClassBook.Lektion lektion(List<String> extra) {
        List<String> l = new ArrayList<>(Arrays.asList(
                "== 1 | Super! | معرفی | Introductions",
                "grammar: de-questions, de-numbers, de-present-regular",
                "write: خودت را معرفی کن. | Introduce yourself.",
                "write: شماره‌ات را بنویس. | Write your number."));
        l.addAll(extra);
        ClassBook.Result r = ClassBook.parse(l);
        eq(0, r.errors.size(), "sample parses " + r.errors);
        return r.lektionen.get(0);
    }

    static ClassBook.Lektion sample() {
        return lektion(Arrays.asList(
                "word: die Mutter | مادر | mother | Mütter | Familie",
                "word: der Vater | پدر | father | Väter | Familie",
                "word: hallo | سلام | hello",
                "word: das Obst | میوه | fruit | - | Essen",
                "word: der Apfel | سیب | apple | Äpfel | essen ",
                "word: kochen | آشپزی کردن | to cook | | Essen",
                "word: die Familie | خانواده | family | Familien | Familie",
                "word: tschüss | خداحافظ | bye"));
    }

    static void status() {
        eq(ClassPlan.NEW, ClassPlan.status(-1, false, 0, 0), "not met");
        eq(ClassPlan.SAVED, ClassPlan.status(-1, true, 0, 0), "saved, not reviewed");
        eq(ClassPlan.LEARNING, ClassPlan.status(-1, true, 2, 3), "reviewed, short interval");
        eq(ClassPlan.KNOWN, ClassPlan.status(-1, true, 3, ClassPlan.KNOWN_DAYS), "reviewed, a week away");
        eq(ClassPlan.LEARNING, ClassPlan.status(0, false, 0, 0), "in the course, stage 0");
        eq(ClassPlan.KNOWN, ClassPlan.status(Course.LEARNED_STAGE, false, 0, 0), "written right in Learn");
        eq(ClassPlan.KNOWN, ClassPlan.status(Course.LEARNED_STAGE, true, 0, 0), "known beats saved");
        eq(ClassPlan.LEARNING, ClassPlan.status(-1, false, 1, 1), "a recent word reviewed, not saved");
    }

    static void words() {
        ClassBook.Lektion k = sample();
        ClassBook.Word mutter = k.words.get(0), hallo = k.words.get(2);
        eq("Mutter", ClassPlan.key(mutter), "key: noun without article");
        eq("hallo", ClassPlan.key(hallo), "key: other word");
        eq("mother\nمادر", ClassPlan.back(mutter), "back: English then Persian");
        eq("مادر", ClassPlan.meaning(mutter, Lang.FA), "meaning in Persian");
        eq("mother", ClassPlan.meaning(mutter, Lang.EN), "meaning in English");
        eq("mother", ClassPlan.meaning(mutter, Lang.DE), "German explanations: English meaning");
        eq("Starten wir! A1 · Lektion 1", ClassPlan.folder(k), "folder");
        eq("class-starten-a1-1-2", ClassPlan.writingId(k, 1), "writing id");

        List<ClassPlan.Group> g = ClassPlan.byTheme(k.words);
        eq(3, g.size(), "themes: Familie, Essen (any case, spaces), none");
        eq("Familie", g.get(0).theme, "first theme first");
        eq(3, g.get(0).words.size(), "Familie's words");
        eq("die Familie", g.get(0).words.get(2).de, "words in the plan's order");
        eq("Essen", g.get(1).theme, "the first spelling of a theme is kept");
        eq(3, g.get(1).words.size(), "Essen, essen: one theme");
        eq("", g.get(2).theme, "the words without a theme last");
        eq(2, g.get(2).words.size(), "two without a theme");
        List<ClassPlan.Group> none = ClassPlan.byTheme(lektion(Arrays.asList("word: ja | بله | yes", "word: nein | نه | no")).words);
        eq(1, none.size(), "no themes: one group");
        eq("", none.get(0).theme, "named \"\"");
        eq(0, ClassPlan.byTheme(new ArrayList<>()).size(), "no words: no group");

        Map<String, Integer> st = new HashMap<>();
        st.put("die Mutter", ClassPlan.KNOWN);
        st.put("hallo", ClassPlan.SAVED);
        List<ClassBook.Word> fresh = ClassPlan.newWords(k.words, w -> st.getOrDefault(w.de, ClassPlan.NEW));
        eq(6, fresh.size(), "new words: all but the known and the saved one");
        ok(!fresh.contains(mutter) && !fresh.contains(hallo), "the known and saved words are not added again");
        List<ClassBook.Word> twice = new ArrayList<>(k.words);
        twice.add(k.words.get(1));
        eq(8, ClassPlan.newWords(twice, w -> ClassPlan.NEW).size(), "a word twice is added once");
    }

    static void progress() {
        ClassBook.Lektion k = sample();
        Map<String, Integer> st = new HashMap<>();
        st.put("die Mutter", ClassPlan.KNOWN);
        st.put("der Vater", ClassPlan.KNOWN);
        st.put("hallo", ClassPlan.LEARNING);
        st.put("kochen", ClassPlan.SAVED);
        Set<String> done = new HashSet<>(Arrays.asList("de-questions"));
        ClassPlan.Progress p = ClassPlan.progress(k, w -> st.getOrDefault(w.de, ClassPlan.NEW), done::contains, i -> i == 0);
        eq(8, p.words, "words");
        eq(2, p.known, "known");
        eq(4, p.started, "started: saved or more");
        eq(3, p.lessons, "lessons");
        eq(1, p.lessonsDone, "lessons done");
        eq(2, p.writing, "writing tasks");
        eq(1, p.writingDone, "writing done");
        eq(36, p.percent(), "percent: (2/8 + 1/3 + 1/2) / 3, writing counted too");
        ok(!p.complete(), "not complete");
        ClassPlan.Progress all = ClassPlan.progress(k, w -> ClassPlan.KNOWN, id -> true, i -> true);
        eq(100, all.percent(), "all done: 100");
        ok(all.complete(), "complete");
        ClassPlan.Progress empty = new ClassPlan.Progress();
        eq(0, empty.percent(), "nothing: 0, no division by zero");
        ClassPlan.Progress noWriting = ClassPlan.progress(k, w -> ClassPlan.KNOWN, id -> true, i -> false);
        ok(noWriting.percent() < 100 && !noWriting.complete(), "words and grammar done, writing not: below 100, not complete");
        ClassPlan.Progress bareDone = ClassPlan.progress(ClassBook.parse(Arrays.asList("== 1 | A | a | a",
                "word: ja | بله | yes")).lektionen.get(0), w -> ClassPlan.KNOWN, id -> true, i -> true);
        ok(bareDone.percent() == 100 && bareDone.complete(), "no lessons, no writing: the words alone make 100");

        List<ClassBook.Lektion> book = ClassBook.parse(Arrays.asList(
                "== 1 | A | a | a", "word: ja | بله | yes", "write: x | y",
                "== 2 | B | b | b", "word: nein | نه | no", "write: x | y")).lektionen;
        eq(2, book.size(), "two Lektionen");
        eq(2, ClassPlan.continueAt(book, 2), "continue: the last one opened");
        eq(1, ClassPlan.continueAt(book, 7), "continue: a number the plan lacks gives the first");
        eq(1, ClassPlan.continueAt(book, 0), "continue: none opened yet");
        eq(0, ClassPlan.continueAt(new ArrayList<>(), 3), "continue: no plan");
    }

    static void beforeAfter() {
        ClassBook.Lektion k = sample();
        ClassPlan.Before b = ClassPlan.before(k, w -> w.de.equals("hallo") ? ClassPlan.SAVED : ClassPlan.NEW,
                id -> id.equals("de-questions"));
        eq(7, b.newWords, "before: new words");
        eq("de-numbers", b.lesson, "before: the first lesson not done");
        ok(!b.lessonsDone, "before: not all done");
        ClassPlan.Before allDone = ClassPlan.before(k, w -> ClassPlan.KNOWN, id -> true);
        eq(0, allDone.newWords, "before: no new words");
        eq("de-questions", allDone.lesson, "before: all done, the first lesson");
        ok(allDone.lessonsDone, "before: all done");
        ClassBook.Lektion bare = ClassBook.parse(Arrays.asList("== 1 | A | a | a", "word: ja | بله | yes")).lektionen.get(0);
        eq(null, ClassPlan.before(bare, w -> ClassPlan.NEW, id -> false).lesson, "before: no grammar, no lesson");

        Set<String> done = new HashSet<>(Arrays.asList("de-numbers", "de-present-regular"));
        Map<String, Integer> stars = new HashMap<>();
        stars.put("de-numbers", 3);
        stars.put("de-present-regular", 1);
        ClassPlan.After a = ClassPlan.after(k, 5, 2, 0, done::contains, id -> false, id -> stars.getOrDefault(id, 0), i -> i == 0);
        eq(5, a.saved, "after: saved");
        eq(2, a.due, "after: due");
        eq("de-present-regular", a.quizLesson, "after: the done lesson with the fewest stars");
        eq(1, a.writing, "after: the first writing task not done");
        ok(!a.writingDone, "after: not all written");
        ClassPlan.After due = ClassPlan.after(k, 0, 0, 0, done::contains, id -> id.equals("de-numbers"), id -> 3, i -> true);
        eq("de-numbers", due.quizLesson, "after: a lesson due for review first");
        eq(0, due.writing, "after: all written, the first task");
        ok(due.writingDone, "after: all written");
        ClassPlan.After none = ClassPlan.after(k, -1, -4, 0, id -> false, id -> false, id -> 0, i -> false);
        eq("de-questions", none.quizLesson, "after: nothing done, the first lesson");
        eq(0, none.saved, "after: never below 0");
        eq(-1, ClassPlan.after(bare, 0, 0, 0, id -> false, id -> false, id -> 0, i -> false).writing, "after: no writing task");
        eq(null, ClassPlan.after(bare, 0, 0, 0, id -> false, id -> false, id -> 0, i -> false).quizLesson, "after: no grammar");
    }

    static void quiz() {
        ClassBook.Lektion k = sample();
        List<ClassPlan.Question> q = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, 42, ClassPlan.QUIZ);
        eq(8, q.size(), "one question a word, at most QUIZ");
        Set<String> asked = new HashSet<>();
        for (ClassPlan.Question x : q) {
            ok(asked.add(x.word.de), "each word once: " + x.word.de);
            ok(x.answer >= 0 && x.answer < x.choices.size(), "the answer is a choice");
            ok(x.right(x.answer) && !x.right(x.answer == 0 ? 1 : 0), "right()");
            if (x.kind == ClassPlan.Question.ARTICLE) {
                eq(Arrays.asList("der", "die", "das"), x.choices, "article choices");
                eq(x.word.article(), x.choices.get(x.answer), "the right article");
            } else {
                eq(4, x.choices.size(), "four meanings");
                eq(x.word.fa, x.choices.get(x.answer), "the meaning in Persian");
                eq(4, new HashSet<>(x.choices).size(), "no meaning twice");
            }
        }
        List<ClassPlan.Question> again = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, 42, ClassPlan.QUIZ);
        for (int i = 0; i < q.size(); i++) {
            eq(q.get(i).word, again.get(i).word, "the same seed, the same words");
            eq(q.get(i).choices, again.get(i).choices, "the same seed, the same choices");
        }
        eq(3, ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.EN, 1, 3).size(), "max");
        // the words not known first
        List<ClassPlan.Question> fresh = ClassPlan.quiz(k.words, w -> w.de.equals("hallo") ? ClassPlan.NEW : ClassPlan.KNOWN,
                Lang.EN, 7, 1);
        eq("hallo", fresh.get(0).word.de, "a word not known is asked first");
        eq("hello", fresh.get(0).choices.get(fresh.get(0).answer), "English meaning");
        // nouns are asked for their article now and then, over many seeds
        boolean art = false, mean = false;
        for (long s = 0; s < 40; s++) {
            for (ClassPlan.Question x : ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, s, 10)) {
                if (!x.word.article().isEmpty() && x.kind == ClassPlan.Question.ARTICLE) art = true;
                if (!x.word.article().isEmpty() && x.kind == ClassPlan.Question.MEANING) mean = true;
                ok(x.kind == ClassPlan.Question.MEANING || !x.word.article().isEmpty(), "only nouns get article questions");
            }
        }
        ok(art && mean, "a noun is asked for its article or its meaning");
        // too few meanings: fewer choices, and a lone word with nothing to choose from is left out
        ClassBook.Lektion two = lektion(Arrays.asList("word: ja | بله | yes", "word: nein | نه | no"));
        List<ClassPlan.Question> small = ClassPlan.quiz(two.words, w -> ClassPlan.NEW, Lang.FA, 3, 10);
        eq(2, small.size(), "two words: two questions");
        eq(2, small.get(0).choices.size(), "two choices");
        ClassBook.Lektion one = lektion(Arrays.asList("word: ja | بله | yes"));
        eq(0, ClassPlan.quiz(one.words, w -> ClassPlan.NEW, Lang.FA, 3, 10).size(), "one word: no question");
        ClassBook.Lektion same = lektion(Arrays.asList("word: ja | بله | yes", "word: jawohl | بله | yes"));
        eq(0, ClassPlan.quiz(same.words, w -> ClassPlan.NEW, Lang.FA, 3, 10).size(), "one meaning: nothing to choose");
        eq(0, ClassPlan.quiz(new ArrayList<>(), w -> ClassPlan.NEW, Lang.FA, 3, 10).size(), "no words");
    }

    static void settings() {
        ok(Backup.settingOk("classLektion", 0) && Backup.settingOk("classLektion", 12)
                && Backup.settingOk("classLektion", ClassPlan.MAX_LEKTION), "the last Lektion: 0 to MAX");
        ok(!Backup.settingOk("classLektion", -1) && !Backup.settingOk("classLektion", ClassPlan.MAX_LEKTION + 1),
                "the last Lektion: a damaged value is not taken");
        eq(12, ClassPlan.MAX_LEKTION, "the book's 12 Lektionen: Home's card offers no Lektion the plan lacks");
        ok(!Backup.settingOk("classLektion", 13) && !Backup.settingOk("classLektion", 99), "Lektion 13 or 99: not taken");
        List<ClassBook.Lektion> thirteen = new ArrayList<>();
        for (int n = 1; n <= 13; n++) thirteen.add(ClassBook.parse(Arrays.asList("== " + n + " | A | a | a")).lektionen.get(0));
        boolean flagged = false;
        for (String x : ClassBook.problems(thirteen, null, null, null, null, null)) if (x.contains("the book has 12")) flagged = true;
        ok(flagged, "a plan with a 13th Lektion is flagged");
    }

    /** The real plan: every Lektion works on the screens (words grouped, a quiz, before / after class). */
    static void realPlan() throws IOException {
        List<ClassBook.Lektion> book;
        try (InputStream in = new FileInputStream("app/src/main/assets/" + ClassBook.FILE)) {
            book = ClassBook.read(in).lektionen;
        }
        ok(!book.isEmpty(), "the plan is read");
        ok(book.size() <= ClassPlan.MAX_LEKTION, "a saved Lektion number fits the plan");
        for (ClassBook.Lektion k : book) ok(k.number >= 1 && k.number <= ClassPlan.MAX_LEKTION, "Lektion " + k.number + " is 1 to MAX");
        for (ClassBook.Lektion k : book) {
            String at = "Lektion " + k.number + ": ";
            int n = 0;
            for (ClassPlan.Group g : ClassPlan.byTheme(k.words)) n += g.words.size();
            eq(k.words.size(), n, at + "every word in one theme group");
            List<ClassPlan.Question> q = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, k.number, ClassPlan.QUIZ);
            eq(Math.min(ClassPlan.QUIZ, k.words.size()), q.size(), at + "a full quiz");
            for (ClassPlan.Question x : q) ok(x.choices.size() >= 2, at + "a choice to make: " + x.word.de);
            ClassPlan.Before b = ClassPlan.before(k, w -> ClassPlan.NEW, id -> false);
            eq(k.grammar.isEmpty() ? null : k.grammar.get(0), b.lesson, at + "before class: the first lesson");
            Set<String> keys = new HashSet<>();
            for (ClassBook.Word w : ClassPlan.newWords(k.words, x -> ClassPlan.NEW)) ok(keys.add(ClassPlan.key(w).toLowerCase(java.util.Locale.GERMAN)), at + "each word added once");
            ok(ClassPlan.writingId(k, 0).matches("[a-z0-9-]+"), at + "a writing id");
        }
    }

    static Notebook.Card card(String word, boolean saved, int reps, String back, String folder) {
        Notebook.Card c = new Notebook.Card();
        c.lang = Lang.DE;
        c.word = word;
        c.saved = saved;
        c.reps = reps;
        c.back = back;
        c.folder = folder;
        return c;
    }

    /** A word is found under the spelling the learner saved it with: "Name", "der Name", "freuen". */
    static void forms() {
        ClassBook.Lektion k = lektion(Arrays.asList("word: der Name | اسم | name | Namen", "word: sich freuen | خوشحال شدن | to be glad",
                "word: hallo | سلام | hello", "word: das  Leben | زندگی | life | -"));
        ClassBook.Word name = k.words.get(0), freuen = k.words.get(1), hallo = k.words.get(2), leben = k.words.get(3);
        eq(Arrays.asList("Name", "der Name"), ClassPlan.forms(name), "noun: bare first, then with its article");
        eq(Arrays.asList("sich freuen", "freuen"), ClassPlan.forms(freuen), "reflexive verb: also without sich");
        eq(Arrays.asList("hallo"), ClassPlan.forms(hallo), "other word: one form");
        eq("das Leben", ClassPlan.forms(leben).get(1), "spaces made one");

        Map<String, Notebook.Card> nb = new HashMap<>();
        eq(null, ClassPlan.card(name, f -> nb.get(f.toLowerCase())), "no card");
        nb.put("der name", card("der Name", true, 0, "name", "Imported"));
        eq("der Name", ClassPlan.card(name, f -> nb.get(f.toLowerCase())).word, "a card saved as \"der Name\" is found");
        nb.put("name", card("Name", false, 3, "old", ""));
        eq("der Name", ClassPlan.card(name, f -> nb.get(f.toLowerCase())).word, "the saved card before one not saved");
        nb.put("freuen", card("freuen", false, 2, "to be glad", ""));
        nb.put("sich freuen", card("sich freuen", false, 1, "x", ""));
        eq("freuen", ClassPlan.card(freuen, f -> nb.get(f.toLowerCase())).word, "none saved: the one reviewed most");

        // the words saved anywhere count once each
        List<ClassBook.Word> twice = new ArrayList<>(k.words);
        twice.add(name);
        eq(1, ClassPlan.savedCount(twice, w -> {
            Notebook.Card c = ClassPlan.card(w, f -> nb.get(f.toLowerCase()));
            return c != null && c.saved;
        }), "saved in any folder, a word twice counted once");
        eq(0, ClassPlan.savedCount(new ArrayList<>(), w -> true), "no words");
    }

    /** Saving never takes the learner's own translation or folder. */
    static void saving() {
        ClassBook.Word w = sample().words.get(0);                       // die Mutter
        String folder = "Starten wir! A1 · Lektion 1";
        ClassPlan.Save fresh = ClassPlan.saveAs(w, null, folder);
        eq("Mutter", fresh.word, "a new word: saved without its article");
        eq("mother\nمادر", fresh.back, "a new word: the plan's meaning");
        eq(folder, fresh.folder, "a new word: the Lektion's folder");
        eq(null, ClassPlan.saveAs(w, card("Mutter", true, 0, "my mum", "Family"), folder), "saved already: nothing to do");
        ClassPlan.Save back = ClassPlan.saveAs(w, card("Mutter", false, 4, "mum; my own note", "Family"), folder);
        eq("mum; my own note", back.back, "a card taken off before: its own translation");
        eq("Family", back.folder, "a card taken off before: its own folder");
        ClassPlan.Save recent = ClassPlan.saveAs(w, card("mutter", false, 1, "", ""), folder);
        eq("mutter", recent.word, "a card reviewed from Recent: its own spelling, no second card");
        eq("mother\nمادر", recent.back, "a card without a translation: the plan's");
        eq(folder, recent.folder, "a card without a folder: the Lektion's");
    }

    /** "der, die or das?" is not asked for a noun with two articles. */
    static void articles() {
        Nouns nouns = new Nouns(Arrays.asList("See\tm:Seen;f:Seen", "Joghurt\tm:Joghurts;n:Joghurts", "Angestellte\tm:Angestellten;f:Angestellten",
                "Mutter\tf:Mütter", "Vater\tm:Väter", "Apfel\tm:Äpfel", "Obst\tn:", "Familie\tf:Familien"));
        ClassBook.Lektion k = lektion(Arrays.asList(
                "word: der See | دریاچه | lake | Seen",
                "word: der Joghurt | ماست | yoghurt | Joghurts",
                "word: der Angestellte | کارمند | employee | Angestellten",
                "word: die Mutter | مادر | mother | Mütter",
                "word: der Vater | پدر | father | Väter",
                "word: das Obst | میوه | fruit | -",
                "word: hallo | سلام | hello",
                "word: tschüss | خداحافظ | bye"));
        ok(ClassPlan.severalArticles(nouns, k.words.get(0)), "der / die See: two articles");
        ok(ClassPlan.severalArticles(nouns, k.words.get(1)), "der / das Joghurt");
        ok(ClassPlan.severalArticles(nouns, k.words.get(2)), "der / die Angestellte");
        ok(!ClassPlan.severalArticles(nouns, k.words.get(3)), "die Mutter: one");
        ok(!ClassPlan.severalArticles(nouns, k.words.get(6)), "hallo: no noun");
        ok(!ClassPlan.severalArticles(null, k.words.get(0)), "no noun data: asked as before");
        Set<String> several = new HashSet<>(Arrays.asList("der See", "der Joghurt", "der Angestellte"));
        boolean asked = false;
        for (long seed = 0; seed < 60; seed++) {
            List<ClassPlan.Question> q = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, seed, 10,
                    w -> ClassPlan.severalArticles(nouns, w));
            eq(8, q.size(), "every word still asked");
            for (ClassPlan.Question x : q) {
                if (x.kind != ClassPlan.Question.ARTICLE) continue;
                ok(!several.contains(x.word.de), "no article question for " + x.word.de);
                asked = true;
            }
            // the same seed without the noun data: the same words in the same order
            List<ClassPlan.Question> plain = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, seed, 10);
            for (int i = 0; i < q.size(); i++) eq(plain.get(i).word, q.get(i).word, "the same words, seed " + seed);
        }
        ok(asked, "nouns with one article are still asked for it");
    }

    /** "After class" reviews the folder; empty with words saved elsewhere: all saved words; else Learn first. */
    static void reviewWhere() {
        ClassBook.Lektion k = sample();
        eq(ClassPlan.REVIEW_FOLDER, ClassPlan.after(k, 3, 1, 5, id -> false, id -> false, id -> 0, i -> false).review, "folder has words");
        eq(ClassPlan.REVIEW_ALL, ClassPlan.after(k, 0, 0, 4, id -> false, id -> false, id -> 0, i -> false).review,
                "folder empty, words saved in other folders");
        eq(ClassPlan.REVIEW_NONE, ClassPlan.after(k, 0, 0, 0, id -> false, id -> false, id -> 0, i -> false).review, "none saved");
    }
}
