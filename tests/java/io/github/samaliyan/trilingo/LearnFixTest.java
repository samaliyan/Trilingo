package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Fixes of Learn, the grammar lessons and the practice screens whose logic is plain Java: an own saved word
 * joins the course only when practised, a level's words are each taken once, a wrong German article is no
 * typing slip, the result of a lesson is kept as it is shown, no question or answer twice in a set, the
 * placement test kept over a rotation, and the due counts not capped. No network, no Android.
 */
public class LearnFixTest {
    static final String A = "app/src/main/assets/";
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
        adoptWhenPractised();
        entriesOnce();
        articleNoSlip();
        resultKept();
        translationOptions();
        noQuestionTwice();
        placementKept();
        dueNotCapped();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ an own word joins when practised

    static void adoptWhenPractised() {
        Course c = new Course(null);
        Course.WordState s = c.candidate(Lang.DE, "Tisch", "der Tisch", "table", true, false);
        ok(c.state(Lang.DE, "Tisch") == null, "a due word shown in the plan is not in the course yet");
        eq(1, s.stage, "a candidate starts as an adopted word did");
        eq(0L, s.introduced, "a candidate is not introduced (so Learn tells it from a new course word)");
        Course.WordState kept = c.adopt(s);
        ok(kept == s && c.state(Lang.DE, "tisch") == s, "answered: it joins the course");
        Course.WordState again = c.candidate(Lang.DE, "Tisch", "der Tisch", "table", true, false);
        ok(again == s, "a word of the course is its own state");
        Course.WordState other = new Course(null).candidate(Lang.DE, "Tisch", "der Tisch", "table", true, false);
        ok(c.adopt(other) == s, "adopting a second copy keeps the course's state");
        ok(c.adopt(Lang.EN, "house", "house", "Haus", false, false) == c.state(Lang.EN, "house"), "adopt in one step still adds");
    }

    // ------------------------------------------------------------------ the level's words, each once

    static void entriesOnce() {
        Dict d = new Dict(Lang.EN, Arrays.asList(
                "house\tde=noun:Haus\tfa=noun:خانه",
                "tree\tde=noun:Baum\tfa=noun:درخت"));
        Map<String, String> lv = new HashMap<>();
        lv.put("house", "A1");
        lv.put("House", "A1");          // the same word twice in a list: taken once
        lv.put("tree", "A1");
        List<Course.Entry> e = Course.entries(Lang.EN, "A1", new Levels(lv), null, d, null, null);
        List<String> words = new ArrayList<>();
        for (Course.Entry x : e) words.add(x.word);
        ok(words.contains("Monday") && words.contains("yes"), "the days and yes come with it, though this dictionary lacks them");
        words.removeAll(CourseWords.extra(Lang.EN, "A1"));
        Collections.sort(words);
        eq(Arrays.asList("house", "tree"), words, "each word of the level once");
    }

    // ------------------------------------------------------------------ a wrong article is no typing slip

    static void articleNoSlip() {
        WordQuiz.Question q = new WordQuiz.Question(WordQuiz.WRITE, Lang.DE, "", "", "der Tisch",
                Collections.singletonList("der Tisch"), new ArrayList<>(), "Tisch");
        eq(WordQuiz.RIGHT, WordQuiz.check(q, "der Tisch"), "the right noun");
        eq(WordQuiz.WRONG, WordQuiz.check(q, "den Tisch"), "den for der is wrong, not almost");
        eq(WordQuiz.WRONG, WordQuiz.check(q, "des Tisch"), "des for der is wrong");
        eq(WordQuiz.ALMOST, WordQuiz.check(q, "der Tisck"), "a slip in the noun is still almost");
        eq(WordQuiz.ALMOST, WordQuiz.check(q, "Der Tisc"), "any case, a letter missing in the noun");
        WordQuiz.Question two = new WordQuiz.Question(WordQuiz.WRITE, Lang.DE, "", "", "der/die Angestellte",
                Collections.singletonList("der/die Angestellte"), new ArrayList<>(), "Angestellte");
        eq(WordQuiz.WRONG, WordQuiz.check(two, "der/den Angestellte"), "two articles: both as they are");
        WordQuiz.Question en = new WordQuiz.Question(WordQuiz.WRITE, Lang.EN, "", "", "house",
                Collections.singletonList("house"), new ArrayList<>(), "house");
        eq(WordQuiz.ALMOST, WordQuiz.check(en, "hous"), "English: a slip is almost");
        ok(WordQuiz.sameArticle(Lang.DE, "tisch", "tisc"), "no article: nothing to compare");
        ok(WordQuiz.sameArticle(Lang.EN, "die hard", "dye hard"), "English: no German article");
    }

    // ------------------------------------------------------------------ the result kept as shown

    static void resultKept() {
        ok(LessonCards.shouldRecord(false, null, "1-0", 3, false), "the first time the result card is reached: kept");
        ok(!LessonCards.shouldRecord(true, "1-0", "1-0", 3, false), "again, nothing answered since: not again");
        ok(LessonCards.shouldRecord(true, "1-0", "110", 3, false), "answered more after it: the result shown is kept");
        ok(!LessonCards.shouldRecord(false, null, "", 0, true), "a review without questions does not move the review");
        ok(LessonCards.shouldRecord(false, null, "", 0, false), "a lesson without questions becomes done");
        ok(!LessonCards.shouldRecord(true, null, "", 0, true), "nothing kept before: not now either");
        // GrammarProgress keeps the better result and does not move the review a second time
        GrammarProgress p = new GrammarProgress(null);
        long now = 1_700_000_000_000L;
        p.finish("x", 1, 3, now);
        long next = p.get("x").next;
        p.finish("x", 3, 3, now + 1000);
        eq(3, p.stars("x"), "the improved result is the one kept");
        eq(next, p.get("x").next, "the review date stays");
    }

    // ------------------------------------------------------------------ no answer twice

    static void translationOptions() {
        List<String> text = Arrays.asList(
                "=== de-test-tr", "level: A1", "cat: verbs", "title.en: Test", "--- en", "Text.", "--- examples",
                "Ich bin da. | من اینجا هستم. | I'm here.",
                "Du bist da. | تو اینجا هستی. | You're here.",
                "Er ist da. | او اینجاست. | He's here.",
                "Sie ist da. | او اینجاست. | She's here.");
        Grammar.Lesson l = Grammar.parse(text, 0).get(0);
        for (int seed = 0; seed < 40; seed++) {
            Exercises.Question q = LessonCards.translation(l, 0, new Random(seed));
            ok(q != null, "a translation question (seed " + seed + ")");
            if (q == null) continue;
            eq(3, new HashSet<>(q.options).size(), "three different answers (seed " + seed + ")");
            eq("من اینجا هستم.", q.options.get(q.answer), "the right answer is the right one");
        }
        // the other examples all mean the same: only one wrong answer to offer
        List<String> few = new ArrayList<>(text.subList(0, text.indexOf("--- examples") + 2));
        few.add("Er ist da. | او اینجاست. | He's here.");
        few.add("Sie ist da. | او اینجاست. | She's here.");
        few.add("Es ist da. | او اینجاست. | It's here.");
        Grammar.Lesson same = Grammar.parse(few, 0).get(0);
        ok(LessonCards.translation(same, 0, new Random(1)) == null, "only one other translation: no question");
    }

    static void noQuestionTwice() throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        int twice = 0;
        String example = "";
        for (int seed = 1; seed <= 3; seed++) {
            Exercises ex = new Exercises(g, nouns, deL, de, new Random(seed));
            for (Grammar.Lesson l : g.all()) {
                // a few sets in a row: the later ones run out of new questions and are filled up
                for (int set = 0; set < 3; set++) {
                    Set<String> keys = new HashSet<>();
                    for (Exercises.Question q : ex.practice(l, 5)) {
                        if (!keys.add(q.prompt + "|" + q.hint + (q.sentence.isEmpty() ? "" : "|" + q.sentence))) {
                            twice++;
                            example = l.id + ": " + q.prompt;
                        }
                    }
                }
            }
        }
        eq(0, twice, "no question twice in a set (" + example + ")");
    }

    // ------------------------------------------------------------------ the placement test kept

    static void placementKept() {
        Placement p = new Placement();
        p.answer(true);
        p.answer(true);
        p.answer(true);          // A1 passed
        p.answer(false);
        Placement r = Placement.restore(p.save());
        ok(r != null, "a kept test reads back");
        eq(p.level(), r.level(), "the same level");
        eq(p.answered(), r.answered(), "the same answers");
        eq(p.passedLevels(), r.passedLevels(), "the same levels passed");
        r.answer(false);
        ok(r.over(), "and goes on where it was (a second wrong ends it)");
        eq("A2", r.suggested(), "the level suggested");
        Placement done = Placement.restore(r.save());
        ok(done != null && done.over(), "an ended test stays ended");
        ok(Placement.restore(new int[]{1, 2}) == null, "numbers that are no test");
        ok(Placement.restore(null) == null, "nothing kept");
    }

    // ------------------------------------------------------------------ the due counts

    static void dueNotCapped() {
        Notebook nb = new Notebook(null);
        long now = 1_700_000_000_000L;
        // the German words due longer: the first 100 of all languages are all German
        for (int i = 0; i < 620; i++) nb.save(Lang.DE, "Wort" + i, "word " + i, "", now - 5000 - i);
        for (int i = 0; i < 150; i++) nb.save(Lang.EN, "word" + i, "Wort " + i, "", now - 1000 - i);
        WordCards.Pick pick = WordCards.pick(nb, null, now, null, false);
        eq(770, pick.due, "the widget counts all the due words, not 500 at most");
        int en = 0;
        for (Notebook.Card c : nb.due(null, null, now, 100)) if (c.lang == Lang.EN) en++;
        eq(0, en, "(the first 100 of all languages have no English word)");
        List<Notebook.Card> mine = nb.due(null, Lang.EN, null, now, 100);
        eq(100, mine.size(), "Learn: 100 words of its language");
        boolean allEn = true;
        for (Notebook.Card c : mine) allEn &= c.lang == Lang.EN;
        ok(allEn, "only English words for English");
        eq(620, nb.due(null, Lang.DE, null, now, Integer.MAX_VALUE).size(), "tomorrow's reviews of one language, all of them");
    }
}
