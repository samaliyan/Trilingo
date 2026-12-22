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
        quizKinds();
        meanings();
        plurals();
        typedAndSaid();
        settings();
        realPlan();
        forms();
        saving();
        articles();
        reviewWhere();
        learnLesson();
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
        ClassPlan.Before b = ClassPlan.before(k, w -> w.de.equals("hallo") ? ClassPlan.LEARNING : ClassPlan.NEW,
                id -> id.equals("de-questions"));
        eq(7, b.newWords, "before: the words to learn, not the one being learned");
        eq(8, ClassPlan.before(k, w -> w.de.equals("hallo") ? ClassPlan.SAVED : ClassPlan.NEW, id -> false).newWords,
                "before: a word only saved is still to learn");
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
            ok(x.kind == ClassPlan.Question.MEANING || x.kind == ClassPlan.Question.ARTICLE
                    || x.kind == ClassPlan.Question.PLURAL, "nothing heard or said without the phone's voice");
            if (x.kind == ClassPlan.Question.ARTICLE) {
                eq(Arrays.asList("der", "die", "das"), x.choices, "article choices");
                eq(x.word.article(), x.choices.get(x.answer), "the right article");
            } else if (x.kind == ClassPlan.Question.PLURAL) {
                eq("die " + x.word.plural, x.choices.get(x.answer), "the right plural");
                ok(x.plural != null && x.plural.plural.equals(x.word.plural), "the plural's rule can be shown");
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
        // the words being learned first, then the known ones, then those not met yet
        List<ClassPlan.Question> fresh = ClassPlan.quiz(k.words, w -> w.de.equals("hallo") ? ClassPlan.LEARNING : ClassPlan.KNOWN,
                Lang.EN, 7, 1);
        eq("hallo", fresh.get(0).word.de, "a word being learned is asked first");
        eq("hello", fresh.get(0).choices.get(fresh.get(0).answer), "English meaning");
        eq("hallo", ClassPlan.quiz(k.words, w -> w.de.equals("hallo") ? ClassPlan.SAVED : ClassPlan.NEW, Lang.EN, 7, 1)
                .get(0).word.de, "a saved word before the words not met");
        for (long seed = 0; seed < 20; seed++) {
            List<ClassPlan.Question> order = ClassPlan.quiz(k.words,
                    w -> w.de.equals("tschüss") ? ClassPlan.KNOWN : w.de.equals("kochen") ? ClassPlan.LEARNING : ClassPlan.NEW,
                    Lang.EN, seed, ClassPlan.QUIZ);
            eq("kochen", order.get(0).word.de, "being learned, then known: seed " + seed);
            eq("tschüss", order.get(1).word.de, "known before the words not met: seed " + seed);
            eq(8, order.size(), "the words not met fill the quiz: seed " + seed);
        }
        // nouns are asked for their article now and then, over many seeds
        boolean art = false, mean = false;
        for (long s = 0; s < 40; s++) {
            for (ClassPlan.Question x : ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, s, 10)) {
                if (!x.word.article().isEmpty() && x.kind == ClassPlan.Question.ARTICLE) art = true;
                if (!x.word.article().isEmpty() && x.kind == ClassPlan.Question.MEANING) mean = true;
                ok(x.kind == ClassPlan.Question.MEANING || !x.word.article().isEmpty(), "only nouns get article and plural questions");
                ok(x.kind != ClassPlan.Question.PLURAL || x.word.hasPlural(), "a plural question only for a noun with one");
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

    /** With the phone's voice and speech recognition: words heard, typed and said too, in a mix. */
    static void quizKinds() {
        ClassBook.Lektion k = sample();
        ClassPlan.Can all = new ClassPlan.Can(true, true);
        Set<Integer> kinds = new HashSet<>();
        for (long s = 0; s < 40; s++) {
            List<ClassPlan.Question> q = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, s, 10, w -> false, all);
            eq(8, q.size(), "every word asked once, seed " + s);
            Set<Integer> here = new HashSet<>();
            for (ClassPlan.Question x : q) {
                kinds.add(x.kind);
                here.add(x.kind);
                if (x.choose()) {
                    ok(x.choices.size() >= 2 && x.answer >= 0 && x.answer < x.choices.size(), "a choice to make");
                } else {
                    ok(x.choices.isEmpty() && x.right(0) && !x.right(2), "typed or said: no buttons, 0 is right");
                }
                if (x.kind == ClassPlan.Question.LISTEN) eq(x.word.fa, x.choices.get(x.answer), "heard: its meaning");
                if (x.kind == ClassPlan.Question.TYPE) ok(ClassPlan.typeable(x.word), "typed: one word");
            }
            ok(here.size() >= 4, "a mix of kinds in one quiz, seed " + s + ": " + here);
            // the same seed: the same questions
            List<ClassPlan.Question> again = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, s, 10, w -> false, all);
            for (int i = 0; i < q.size(); i++) {
                eq(q.get(i).kind, again.get(i).kind, "the same seed, the same kind");
                eq(q.get(i).word.de, again.get(i).word.de, "the same seed, the same word");
                eq(q.get(i).choices, again.get(i).choices, "the same seed, the same choices");
            }
        }
        for (int kind = ClassPlan.Question.MEANING; kind <= ClassPlan.Question.SAY; kind++) ok(kinds.contains(kind), "kind " + kind + " asked");
        // heard only with a voice, said only with a recogniser
        for (ClassPlan.Question x : ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, 5, 10, w -> false, new ClassPlan.Can(true, false)))
            ok(x.kind != ClassPlan.Question.SAY, "no recogniser: nothing said");
        for (ClassPlan.Question x : ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, 5, 10, w -> false, new ClassPlan.Can(false, true)))
            ok(x.kind != ClassPlan.Question.LISTEN && x.kind != ClassPlan.Question.TYPE, "no voice: nothing heard");
        // a word said for its meaning only where no other word has that meaning
        ClassBook.Lektion same = lektion(Arrays.asList("word: ja | بله | yes", "word: jawohl | بله | yes", "word: nein | نه | no"));
        for (long s = 0; s < 20; s++) for (ClassPlan.Question x : ClassPlan.quiz(same.words, w -> ClassPlan.NEW, Lang.FA, s, 10, w -> false, all))
            ok(x.kind != ClassPlan.Question.SAY || x.word.de.equals("nein"), "said: one word for its meaning, not " + x.word.de);
        // a single word with one meaning: still typed or said
        ClassBook.Lektion one = lektion(Arrays.asList("word: ja | بله | yes"));
        eq(1, ClassPlan.quiz(one.words, w -> ClassPlan.NEW, Lang.FA, 3, 10, w -> false, all).size(), "one word: typed or said");
        ok(ClassPlan.typeable(new ClassBook.Word("die Kartoffel", "", "")) && ClassPlan.typeable(new ClassBook.Word("hallo", "", ""))
                && ClassPlan.typeable(new ClassBook.Word("das Fitness-Studio", "", "")), "typeable: one word, with its article");
        ok(!ClassPlan.typeable(new ClassBook.Word("Guten Morgen", "", "")) && !ClassPlan.typeable(new ClassBook.Word("Wie bitte?", "", ""))
                && !ClassPlan.typeable(new ClassBook.Word("sich freuen", "", "")), "not typeable: phrases");
        ok(ClassPlan.sayable(new ClassBook.Word("Wie geht's?", "", "")) && !ClassPlan.sayable(new ClassBook.Word("der / die Angestellte", "", "")),
                "sayable: words and short phrases");
    }

    /** "What is the plural?": the right one and wrong ones a learner would try, none of them right too. */
    static void plurals() {
        java.util.Random r = new java.util.Random(1);
        ClassBook.Word tomate = new ClassBook.Word("die Tomate", "گوجه", "tomato", "Tomaten", "");
        List<String> c = ClassPlan.pluralChoices(tomate, r);
        ok(c != null && c.get(0).equals("die Tomaten") && c.size() >= 3, "die Tomate: " + c);
        eq(c.size(), new HashSet<>(c).size(), "no plural twice");
        PluralDrill.Item item = ClassPlan.pluralItem(tomate);
        for (String x : c.subList(1, c.size())) eq(PluralDrill.WRONG, PluralDrill.check(x, item), "a wrong plural is wrong: " + x);
        ok(c.contains("die Tomate"), "the singular is a wrong plural");
        ClassBook.Word apfel = new ClassBook.Word("der Apfel", "سیب", "apple", "Äpfel", "");
        for (long s = 0; s < 10; s++) {
            List<String> a = ClassPlan.pluralChoices(apfel, new java.util.Random(s));
            for (String x : a.subList(1, a.size())) eq(PluralDrill.WRONG, PluralDrill.check(x, ClassPlan.pluralItem(apfel)), "der Apfel: " + x);
        }
        // never a word of its own (Muttern are nuts, Buchen beech trees), also in a compound
        for (long s = 0; s < 30; s++) {
            List<String> m = ClassPlan.pluralChoices(new ClassBook.Word("die Mutter", "مادر", "mother", "Mütter", ""), new java.util.Random(s));
            ok(m != null && !m.contains("die Muttern"), "die Mutter: no Muttern");
            List<String> b = ClassPlan.pluralChoices(new ClassBook.Word("das Wörterbuch", "", "", "Wörterbücher", ""), new java.util.Random(s));
            ok(b != null && !b.contains("die Wörterbuche") && !b.contains("die Wörterbuchen"), "das Wörterbuch: no beech trees " + b);
            List<String> e = ClassPlan.pluralChoices(new ClassBook.Word("der Euro", "", "", "Euros", ""), new java.util.Random(s));
            ok(e != null && !e.contains("die Euro"), "zehn Euro: no Euro " + e);
        }
        eq(null, ClassPlan.pluralChoices(new ClassBook.Word("das Obst", "", "", "-", ""), r), "no plural: not asked");
        eq(null, ClassPlan.pluralChoices(new ClassBook.Word("das Wort", "", "", "Wörter", ""), r), "two plurals in use: not asked");
        eq(null, ClassPlan.pluralChoices(new ClassBook.Word("das WC", "", "", "WCs", ""), r), "capitals: not asked");
        eq(null, ClassPlan.pluralChoices(new ClassBook.Word("hallo", "", "", "", ""), r), "no noun: not asked");
        eq(null, ClassPlan.pluralChoices(new ClassBook.Word("das Mädchen", "", "", "Mädchen", ""), r), "too few wrong ones: not asked");
        // an umlaut only where a learner might put one
        eq("Hünd", ClassPlan.umlauted("Hund", "der"), "der Hund");
        eq("Näme", ClassPlan.umlauted("Name", "der"), "der Name");
        eq("Äuge", ClassPlan.umlauted("Auge", "das"), "das Auge");
        eq("Häus", ClassPlan.umlauted("Haus", "das"), "das Haus");
        eq(null, ClassPlan.umlauted("Tomate", "die"), "die Tomate: three syllables");
        eq(null, ClassPlan.umlauted("Bluse", "die"), "die Bluse: feminine, two syllables");
        eq(null, ClassPlan.umlauted("Architekt", "der"), "der Architekt: no a, o, u at the end");
        eq(null, ClassPlan.umlauted("Datum", "das"), "das Datum: -um");
        eq(null, ClassPlan.umlauted("Show", "die"), "die Show: borrowed");
        eq(null, ClassPlan.umlauted("Freund", "der"), "der Freund: eu");
        // the real plan: every plural question has a right answer and only wrong others
        List<ClassBook.Lektion> book;
        try (InputStream in = new FileInputStream("app/src/main/assets/" + ClassBook.FILE)) {
            book = ClassBook.read(in).lektionen;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        Nouns nouns;
        try (InputStream in = new FileInputStream("app/src/main/assets/de_nouns.txt")) {
            nouns = Nouns.read(in);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        int asked = 0;
        for (ClassBook.Lektion k : book) for (ClassBook.Word w : k.words) {
            List<String> p = ClassPlan.pluralChoices(w, new java.util.Random(k.number), nouns);
            if (p == null) continue;
            asked++;
            // a plural the noun data has too is right, not wrong (die Lifte beside die Lifts)
            Nouns.Info info = nouns.lookup(w.bare());
            if (info != null) for (String x : p.subList(1, p.size()))
                ok(!info.isPlural(x.substring(4)), w.de + ": " + x + " is a plural in the noun data");
            eq("die " + w.plural, p.get(0), w.de + ": the right plural first");
            eq(p.size(), new HashSet<>(p).size(), w.de + ": no plural twice");
            for (String x : p.subList(1, p.size())) {
                eq(PluralDrill.WRONG, PluralDrill.check(x, ClassPlan.pluralItem(w)), w.de + ": " + x + " is wrong");
                ok(x.replaceAll("[^äöüÄÖÜ]", "").length() <= w.de.replaceAll("[^äöüÄÖÜ]", "").length() + 1,
                        w.de + ": one umlaut more at most: " + x);
            }
        }
        ok(asked > 400, "most nouns of the plan get plural questions: " + asked);
        // the data's other plural, numbers' plurals and words of their own: never offered
        Nouns lifts = new Nouns(Arrays.asList("Lift\tm:Lifte", "Paprika\tf:Paprika"));
        for (long s = 0; s < 30; s++) {
            List<String> cc = ClassPlan.pluralChoices(new ClassBook.Word("der Lift", "", "", "Lifts", ""), new java.util.Random(s), lifts);
            ok(cc != null && !cc.contains("die Lifte"), "der Lift: Lifte is right too " + cc);
            ok(ClassPlan.pluralChoices(new ClassBook.Word("die Couch", "", "", "Couches", ""), new java.util.Random(s)) == null, "die Couch: more than one plural, not asked");
            List<String> pp = ClassPlan.pluralChoices(new ClassBook.Word("die Paprika", "", "", "Paprikas", ""), new java.util.Random(s), lifts);
            ok(pp == null || !pp.contains("die Paprika"), "die Paprika: Paprika is right too " + pp);
            List<String> t = ClassPlan.pluralChoices(new ClassBook.Word("der Toast", "", "", "Toasts", ""), new java.util.Random(s));
            ok(t == null || !t.contains("die Toaster") && !t.contains("die Toaste"), "der Toast: no Toaster " + t);
            List<String> kf = ClassPlan.pluralChoices(new ClassBook.Word("der Kaffee", "", "", "Kaffees", ""), new java.util.Random(s));
            ok(kf == null || !kf.contains("die Kaffee"), "zwei Kaffee: no Kaffee " + kf);
        }
        // nouns of their own in the noun data: never a wrong plural
        Nouns data = new Nouns(Arrays.asList("Schrank\tm:Schränke", "Schranke\tf:Schranken", "Grill\tm:Grills", "Grille\tf:Grillen"));
        for (long s = 0; s < 30; s++) {
            List<String> sc = ClassPlan.pluralChoices(new ClassBook.Word("der Schrank", "", "", "Schränke", ""), new java.util.Random(s), data);
            ok(sc != null && !sc.contains("die Schranken") && !sc.contains("die Schranke"), "der Schrank: no barriers " + sc);
            List<String> g = ClassPlan.pluralChoices(new ClassBook.Word("der Grill", "", "", "Grills", ""), new java.util.Random(s), data);
            ok(g == null || (!g.contains("die Grillen") && !g.contains("die Grille")), "der Grill: no crickets " + g);
        }
        // Ei is a whole noun, not the end of die Bäckerei
        ok(ClassPlan.pluralChoices(new ClassBook.Word("die Bäckerei", "", "", "Bäckereien", ""), r) != null, "die Bäckerei: asked");
        List<String> ei = ClassPlan.pluralChoices(new ClassBook.Word("das Ei", "", "", "Eier", ""), r);
        ok(ei == null || !ei.contains("die Ein"), "das Ei: no Ein " + ei);
    }

    /** A word typed after hearing it, and a word said. */
    static void typedAndSaid() {
        ClassBook.Word k = new ClassBook.Word("die Kartoffel", "سیب‌زمینی", "potato", "Kartoffeln", "");
        eq(Dictation.Grade.RIGHT, ClassPlan.typed(k, "die Kartoffel").grade, "with its article");
        eq(Dictation.Grade.RIGHT, ClassPlan.typed(k, " die Kartoffel. ").grade, "spaces and a full stop");
        Dictation.Result no = ClassPlan.typed(k, "Kartoffel");
        eq(Dictation.Grade.ALMOST, no.grade, "without its article: almost");
        eq(ClassPlan.NOTE_ARTICLE, no.note, "the article left out");
        Dictation.Result other = ClassPlan.typed(k, "der Kartoffel");
        eq(Dictation.Grade.ALMOST, other.grade, "another article: almost");
        eq(ClassPlan.NOTE_OTHER_ARTICLE, other.note, "another article");
        eq(Dictation.Grade.ALMOST, ClassPlan.typed(k, "die Kartofel").grade, "one letter missing: almost");
        eq(Dictation.Grade.ALMOST, ClassPlan.typed(k, "die kartoffel").grade, "a small first letter: almost");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(k, "die Tomate").grade, "another word");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(k, "").grade, "nothing typed");
        ClassBook.Word h = new ClassBook.Word("hallo", "سلام", "hello");
        eq(Dictation.Grade.RIGHT, ClassPlan.typed(h, "hallo").grade, "no noun");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(h, "hello").grade, "no noun, another word");
        eq(WordQuiz.RIGHT, ClassPlan.heard(k, Arrays.asList("die Kartoffel")), "said with its article");
        eq(WordQuiz.RIGHT, ClassPlan.heard(k, Arrays.asList("Kartoffel")), "said without it");
        eq(WordQuiz.RIGHT, ClassPlan.heard(k, Arrays.asList("das ist eine Kartoffel")), "said in a sentence");
        eq(WordQuiz.RIGHT, ClassPlan.heard(k, Arrays.asList("Tomate", "Kartoffel")), "among the recogniser's guesses");
        eq(WordQuiz.WRONG, ClassPlan.heard(k, Arrays.asList("Tomate")), "another word");
        // a near miss is another word, not the word said well
        ClassBook.Word nein = new ClassBook.Word("nein", "نه", "no");
        eq(WordQuiz.WRONG, ClassPlan.heard(nein, Arrays.asList("neun")), "neun is not nein");
        eq(WordQuiz.WRONG, ClassPlan.heard(new ClassBook.Word("der Montag", "", "", "Montage", ""), Arrays.asList("Sonntag")), "Sonntag is not Montag");
        eq(WordQuiz.WRONG, ClassPlan.heard(k, Arrays.asList("Kartoffeln")), "the plural is not the word");
        eq("Nein", ClassPlan.heardAs(nein, Arrays.asList("neun", "Nein")), "the guess that was the word");
        eq(null, ClassPlan.heardAs(nein, Arrays.asList("neun")), "no guess was the word");
        // a capital first letter, as a sentence starts, is no mistake
        eq(Dictation.Grade.RIGHT, ClassPlan.typed(k, "Die Kartoffel").grade, "Die Kartoffel");
        eq(Dictation.Grade.RIGHT, ClassPlan.typed(h, "Hallo").grade, "Hallo");
        eq(Dictation.Grade.ALMOST, ClassPlan.typed(h, "HALLO").grade, "HALLO: the capitals");
        // two slips are wrong; a slip in the noun is told
        eq(Dictation.Grade.WRONG, ClassPlan.typed(k, "der kartoffel").grade, "another article and a small letter");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(k, "der Kartofel").grade, "another article and a letter missing");
        eq(Dictation.NOTE_TYPO, ClassPlan.typed(k, "die Kartofel").note, "a letter missing");
        eq(Dictation.NOTE_CAPITAL, ClassPlan.typed(k, "die kartoffel").note, "a small first letter");
        // another short word is not a slip (the article made the text long enough for one before)
        ClassBook.Word juli = new ClassBook.Word("der Juli", "تیر", "July", "Julis", "");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(juli, "der Juni").grade, "der Juni is not der Juli");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(new ClassBook.Word("der Tisch", "", "", "Tische", ""), "der Fisch").grade, "der Fisch");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(new ClassBook.Word("die S-Bahn", "", "", "S-Bahnen", ""), "die U-Bahn").grade, "die U-Bahn");
        Dictation.Result jr = ClassPlan.typed(juli, "der Juni");
        ok(jr.missed.length == juli.de.length() && jr.missed[6] && !jr.missed[0] && !jr.missed[4], "the l marked, not the rest");
        Dictation.Result ja = ClassPlan.typed(juli, "Juli");
        ok(ja.missed[0] && ja.missed[2] && !ja.missed[4], "the article marked when it is left out");
        eq(Dictation.Grade.WRONG, ClassPlan.typed(k, "die kartofel").grade, "a small letter and a letter missing: two slips");
        ClassBook.Word cafe = new ClassBook.Word("das Café", "کافه", "café", "Cafés", "");
        eq(Dictation.Grade.RIGHT, ClassPlan.typed(cafe, "das Cafe").grade, "an accent cannot be heard");
        eq(Dictation.Grade.RIGHT, ClassPlan.typed(cafe, "das Café").grade, "with the accent");
    }

    /** Meanings that share a part, and words whose meaning shows them: not asked where they would mislead. */
    static void meanings() {
        eq(new java.util.LinkedHashSet<>(Arrays.asList("there", "here", "in")), ClassPlan.parts("there; here, in"), "the parts");
        eq(new java.util.LinkedHashSet<>(Arrays.asList("german")), ClassPlan.parts("(language) German"), "a label in brackets is no part");
        ok(ClassPlan.overlap(ClassPlan.parts("hello"), ClassPlan.parts("hello, good day")), "hello in hello, good day");
        ok(!ClassPlan.overlap(ClassPlan.parts("(زبان) آلمانی"), ClassPlan.parts("(زبان) انگلیسی")), "German and English do not share");
        ClassBook.Word wohnen = new ClassBook.Word("wohnen", "زندگی کردن (wohnen in: در … زندگی کردن)", "to live (wohnen in: to live in)");
        ok(ClassPlan.namesItself(wohnen, Lang.FA) && ClassPlan.namesItself(wohnen, Lang.EN), "wohnen: its meaning shows it");
        ok(!ClassPlan.namesItself(new ClassBook.Word("das Hotel", "هتل", "hotel", "Hotels", ""), Lang.EN), "hotel is not Hotel");
        ok(ClassPlan.namesItself(new ClassBook.Word("sie", "او (مؤنث)", "she; Sie with a capital S: you (formal)"), Lang.EN), "sie: Sie in its meaning");
        ok(!ClassPlan.namesItself(new ClassBook.Word("sie", "او (مؤنث)", "she"), Lang.EN), "sie: she");
        eq(new java.util.LinkedHashSet<>(Arrays.asList("sorry", "pardon")), ClassPlan.parts("Sorry? Pardon?"), "? ends a part");
        ok(ClassPlan.overlap(ClassPlan.parts("ببخشید!؛ عذرخواهی"), ClassPlan.parts("ببخشید، چی فرمودید؟")), "ببخشید in both");
        ClassBook.Lektion k = lektion(Arrays.asList("word: hallo | سلام | hello", "word: Guten Tag | روز بخیر، سلام | hello, good day",
                "word: wohnen | زندگی کردن (wohnen in: در … زندگی کردن) | to live (wohnen in: to live in)",
                "word: nein | نه | no", "word: ja | بله | yes", "word: danke | ممنون | thank you"));
        ClassPlan.Can all = new ClassPlan.Can(true, true);
        for (long s = 0; s < 60; s++) for (ClassPlan.Question x : ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, s, 10, w -> false, all)) {
            if (x.word.de.equals("wohnen"))
                ok(x.kind == ClassPlan.Question.TYPE, "wohnen: only typed, its meaning would show it: " + x.kind);
            if (x.word.de.equals("hallo") || x.word.de.equals("Guten Tag")) {
                ok(x.kind != ClassPlan.Question.SAY, "hallo / Guten Tag: not said, the other is right too");
                if (x.choose()) ok(!(x.choices.contains("سلام") && x.choices.contains("روز بخیر، سلام")), "hallo / Guten Tag: not both offered " + x.choices);
            }
        }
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
        Nouns nouns;
        try (InputStream in = new FileInputStream("app/src/main/assets/de_nouns.txt")) {
            nouns = Nouns.read(in);
        }
        for (ClassBook.Lektion k : book) ok(k.number >= 1 && k.number <= ClassPlan.MAX_LEKTION, "Lektion " + k.number + " is 1 to MAX");
        for (ClassBook.Lektion k : book) {
            String at = "Lektion " + k.number + ": ";
            int n = 0;
            for (ClassPlan.Group g : ClassPlan.byTheme(k.words)) n += g.words.size();
            eq(k.words.size(), n, at + "every word in one theme group");
            List<ClassPlan.Question> q = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, k.number, ClassPlan.QUIZ);
            eq(Math.min(ClassPlan.QUIZ, k.words.size()), q.size(), at + "a full quiz");
            for (ClassPlan.Question x : q) ok(x.choices.size() >= 2, at + "a choice to make: " + x.word.de);
            List<ClassPlan.Question> all = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, Lang.FA, k.number, ClassPlan.QUIZ,
                    w -> false, new ClassPlan.Can(true, true));
            // as the screen makes it: the noun data, nouns with two articles, each language, each phone
            for (Lang ex : new Lang[]{Lang.FA, Lang.EN})
                for (ClassPlan.Can can : new ClassPlan.Can[]{ClassPlan.Can.NONE, new ClassPlan.Can(true, false), new ClassPlan.Can(false, true), new ClassPlan.Can(true, true)})
                    for (long seed = 0; seed < 25; seed++) {
                        List<ClassPlan.Question> app = ClassPlan.quiz(k.words, w -> ClassPlan.NEW, ex, seed, ClassPlan.QUIZ,
                                w -> ClassPlan.severalArticles(nouns, w), can, nouns);
                        eq(Math.min(ClassPlan.QUIZ, k.words.size()), app.size(), at + "a full quiz as the screen makes it, " + ex + " seed " + seed);
                        Set<String> words = new HashSet<>();
                        for (ClassPlan.Question x : app) {
                            ok(words.add(x.word.de), at + "each word once: " + x.word.de);
                            ok(!x.choose() || (x.choices.size() >= 2 && x.answer >= 0 && x.answer < x.choices.size()), at + "a choice to make: " + x.word.de);
                            boolean meaningShown = x.kind == ClassPlan.Question.MEANING || x.kind == ClassPlan.Question.LISTEN || x.kind == ClassPlan.Question.SAY;
                            ok(!meaningShown || !ClassPlan.namesItself(x.word, ex), at + "its meaning does not show it: " + x.word.de);
                            if (x.kind == ClassPlan.Question.SAY) ok(can.hear, at + "said only with a recogniser");
                            if (x.kind == ClassPlan.Question.LISTEN || x.kind == ClassPlan.Question.TYPE) ok(can.speak, at + "heard only with a voice");
                        }
                    }
            eq(Math.min(ClassPlan.QUIZ, k.words.size()), all.size(), at + "a full quiz, words heard and said too");
            Set<Integer> kinds = new HashSet<>();
            for (ClassPlan.Question x : all) {
                kinds.add(x.kind);
                ok(!x.choose() || x.choices.size() >= 2, at + "a choice to make: " + x.word.de);
            }
            ok(kinds.size() >= 5, at + "a mix of kinds: " + kinds);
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

    /** "Learn 8 words": the Lektion's next new words as Learn's entries, and the lesson Learn runs on them. */
    static void learnLesson() {
        ClassBook.Lektion k = sample();
        ClassBook.Word mutter = k.words.get(0), hallo = k.words.get(2), kochen = k.words.get(5);
        Course.Entry m = ClassPlan.entry(mutter, true, false);
        eq("Mutter", m.word, "entry: saved under the word without its article");
        eq("die Mutter", m.display, "entry: shown with its article");
        eq("mother\nمادر", m.back, "entry: the plan's meaning, English then Persian");
        ok(m.noun && !m.verb, "entry: a noun");
        Course.Entry h = ClassPlan.entry(hallo, true, false);
        ok(!h.noun, "entry: no article, no noun");
        eq("hallo", h.display, "entry: a word without an article as it is");
        ok(ClassPlan.entry(kochen, false, true).verb, "entry: a verb");
        eq(8, ClassPlan.LEARN_AT_ONCE, "eight words at once");

        List<Course.Entry> pool = new ArrayList<>();
        for (ClassBook.Word w : k.words) pool.add(ClassPlan.entry(w, true, false));
        Course c = new Course(null);
        java.util.Random rnd = new java.util.Random(3);
        List<Course.Exercise> ex = c.newWordsLesson(Lang.DE, pool.subList(0, 6), pool, 1000L, rnd);
        eq(18, ex.size(), "each new word: introduced, its meaning, the word");
        for (int i = 0; i < 4; i++) eq(Course.INTRO, ex.get(i).kind, "four introduced first: " + i);
        for (int i = 4; i < 8; i++) eq(Course.CHOOSE_MEANING, ex.get(i).kind, "then their meanings: " + i);
        for (int i = 8; i < 10; i++) eq(Course.INTRO, ex.get(i).kind, "then the next two: " + i);
        for (int i = 10; i < 12; i++) eq(Course.CHOOSE_MEANING, ex.get(i).kind, "and their meanings: " + i);
        for (int i = 12; i < 18; i++) eq(Course.CHOOSE_WORD, ex.get(i).kind, "each word recalled at the end: " + i);
        Set<String> firstFour = new HashSet<>();
        for (int i = 0; i < 4; i++) firstFour.add(ex.get(i).word.word);
        for (int i = 4; i < 8; i++) ok(firstFour.contains(ex.get(i).word.word), "a meaning asked only after its word was met");
        for (Course.Exercise e : ex) {
            if (e.kind == Course.INTRO) continue;
            ok(e.choices.size() >= 2, "choices to choose from: " + e.word.word);
            ok(e.choices.contains(e.kind == Course.CHOOSE_WORD ? e.word.display : Course.meaning(e.word)), "the right one offered");
        }
        eq(0, c.track(Lang.DE).newToday, "nothing counted before the words are met");
        // a Lektion's word met: in the course, not one of the path's new words of today
        Course quiet = new Course(null);
        quiet.met(ex.get(0).word, 1000L, false);
        ok(quiet.state(Lang.DE, ex.get(0).word.word) != null, "met quietly: the course has it");
        eq(0, quiet.track(Lang.DE).newToday, "met quietly: today's new words of the path unchanged");
        quiet.met(ex.get(1).word, 1000L);
        eq(1, quiet.track(Lang.DE).newToday, "met on the path: counted");
        // a word the course has met already is not introduced again
        c.met(ex.get(0).word, 1000L);
        List<Course.Exercise> again = c.newWordsLesson(Lang.DE, pool.subList(0, 6), pool, 1000L, rnd);
        eq(15, again.size(), "a word met already is left out");
        for (Course.Exercise e : again) ok(!e.word.word.equals(ex.get(0).word.word), "not the met word");
        eq(0, c.newWordsLesson(Lang.DE, new ArrayList<>(), pool, 1000L, rnd).size(), "no words, no lesson");

        // what "Learn N new words" counts: new words and words saved but never practised, each once
        Map<String, Integer> st = new HashMap<>();
        st.put("die Mutter", ClassPlan.KNOWN);
        st.put("der Vater", ClassPlan.LEARNING);
        st.put("hallo", ClassPlan.SAVED);
        List<ClassBook.Word> learn = ClassPlan.toLearn(k.words, w -> st.getOrDefault(w.de, ClassPlan.NEW), w -> false);
        eq(6, learn.size(), "to learn: the new words and the saved one, not the known or learning ones");
        ok(learn.contains(hallo) && !learn.contains(mutter), "a word only saved is still to learn");
        eq(6, ClassPlan.before(k, w -> st.getOrDefault(w.de, ClassPlan.NEW), id -> false, w -> false).newWords,
                "Before class counts the same words");
        List<ClassBook.Word> twice = new ArrayList<>(k.words);
        twice.add(k.words.get(7));
        eq(8, ClassPlan.toLearn(twice, w -> ClassPlan.NEW, w -> false).size(), "a word twice is to learn once");

        // a noun and a verb spelled alike: the noun met in Learn (from the dictionary, without its article) and the
        // verb have a place each (SameLetters), so the verb is still a word the lesson can teach
        ClassBook.Lektion two = ClassBook.parse(Arrays.asList("== 1 | A | a | a", "word: das Leben | زندگی | life | -",
                "word: leben | زندگی کردن | to live", "word: hallo | سلام | hello")).lektionen.get(0);
        ClassBook.Word noun = two.words.get(0), verb = two.words.get(1);
        ok(noun.shared && verb.shared, "both marked as sharing their spelling");
        Course c2 = new Course(null);
        c2.adopt(Lang.DE, "Leben", "das Leben", "life", true, false);
        java.util.function.Predicate<ClassBook.Word> taken = w -> ClassPlan.taken(c2, w);
        ok(!taken.test(verb) && !taken.test(noun), "neither takes the other's letters");
        // the noun is learning now (met as "Leben"), the other two not met
        List<ClassBook.Word> left = ClassPlan.toLearn(two.words, w -> w == noun ? ClassPlan.LEARNING : ClassPlan.NEW, taken);
        eq(2, left.size(), "to learn: hallo and the verb (the noun is being learned)");
        ok(left.contains(verb) && !left.contains(noun), "to learn: the verb, not the noun");
        ok(ClassPlan.toLearn(two.words, w -> ClassPlan.NEW, taken).contains(noun), "a noun not met yet is to learn");
        List<Course.Entry> entries = new ArrayList<>();
        for (ClassBook.Word w : left) entries.add(ClassPlan.entry(w, !w.article().isEmpty(), false));
        List<Course.Exercise> taught = c2.newWordsLesson(Lang.DE, entries, entries, 1000L, rnd);
        int intros = 0;
        for (Course.Exercise e : taught) if (e.kind == Course.INTRO) intros++;
        eq(left.size(), intros, "the lesson introduces every word counted, no fewer");
    }
}
