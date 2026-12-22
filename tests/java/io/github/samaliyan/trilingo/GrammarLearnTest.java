package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The grammar features that help a learner remember: the why of a wrong answer in the explanation language
 * (GrammarWhy), the lesson's "common mistake" note for it (CommonMistake, over the real lessons), the guess card
 * before a lesson (LessonCards), the cheat sheets' "Test me" (TableQuiz, over the real sheets), the placement
 * test's lessons to brush up (Placement) and the useful phrases a text uses (WritingCheck, over the real tasks).
 */
public class GrammarLearnTest {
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

    static final String A = "app/src/main/assets/";

    public static void main(String[] args) throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        why();
        whyOfRealQuestions(g);
        commonMistake(g);
        guess(g);
        fix187(g);
        tableQuiz();
        placement(g);
        phrases();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Every reason Exercises gives, in Persian, English and German. */
    static void why() {
        String[] reasons = {"Article: der Hund", "Article: die Hunde is plural", "Article: das Kind",
                "Word order: in a main clause the verb is in second position", "Verb form: ich bin",
                "Word order: after \"weil\" the verb goes to the end", "a before a consonant sound, an before a vowel sound",
                "he / she / it: the verb needs -s", "to be: I am, you/we/they are, he/she/it is", "to be: he / she / it is",
                "Irregular verb: go – went"};
        for (String r : reasons)
            for (Lang l : Grammar.EXPLAIN) {
                String w = GrammarWhy.reason(r, l);
                ok(w != null && !w.isEmpty(), "a why for <" + r + "> in " + l);
                if (l == Lang.FA && w != null) ok(Text.hasPersian(w), "the why in Persian: " + w);
            }
        eq("بعد از «weil» فعل صرف‌شده به آخر جمله‌ی وابسته می‌رود.",
                GrammarWhy.reason("Word order: after \"weil\" the verb goes to the end", Lang.FA), "the end of the subordinate clause");
        eq("با «ich» شکل درست فعل «bin» است.", GrammarWhy.reason("Verb form: ich bin", Lang.FA), "the verb form, as the sentence check says it");
        ok(GrammarWhy.reason("Article: der Hund", Lang.FA).contains("مذکر"), "der: masculine in Persian");
        ok(GrammarWhy.reason("Article: das Kind", Lang.EN).contains("neuter"), "das: neuter");
        ok(GrammarWhy.reason("Article: die Hunde is plural", Lang.EN).contains("plural"), "plural, not feminine");
        ok(GrammarWhy.reason("Irregular verb: go – went", Lang.FA).contains("went"), "the irregular past is named");
        eq(null, GrammarWhy.reason("something new", Lang.FA), "an unknown reason: nothing in Persian");
        eq("something new", GrammarWhy.reason("something new", Lang.EN), "an unknown reason: as it is in English");
        eq(null, GrammarWhy.reason("", Lang.EN), "no reason");

        Exercises.Question mistake = new Exercises.Question(GrammarWhy.MISTAKE_PROMPT, "", Arrays.asList("a", "b"), 0,
                "Verb form: du bist", "x");
        eq("With “du” the verb is “bist”.", GrammarWhy.of(mistake, Lang.EN), "a find-the-mistake question has its why");
        Exercises.Question table = new Exercises.Question("ich ___  (Präsens)", "", Arrays.asList("bin", "bist"), 0,
                "ich · Präsens = bin", "x");
        eq("در جدول درس آمده است: ich · Präsens = bin", GrammarWhy.of(table, Lang.FA), "a table question: its row of the table");
        Exercises.Question cloze = new Exercises.Question("Ich ___ müde.", "", Arrays.asList("bin", "bist"), 0, "Ich bin müde.", "x");
        eq(null, GrammarWhy.of(cloze, Lang.FA), "a gap whose explain is the sentence: no why");
        Exercises.Question order = new Exercises.Question(Exercises.Question.ORDER, "Put the words in order", "",
                Arrays.asList("bin", "Ich"), -1, "Ich bin", "x");
        eq(null, GrammarWhy.of(order, Lang.FA), "word order: no why");
    }

    /** The find-the-mistake questions of the real lessons all have a why in Persian. */
    static void whyOfRealQuestions(Grammar g) throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Exercises ex = new Exercises(g, nouns, deL, de, new Random(5));
        int n = 0;
        for (Lang lang : new Lang[]{Lang.DE, Lang.EN})
            for (Exercises.Question q : ex.mistakes(lang, null, 200)) {
                n++;
                String w = GrammarWhy.of(q, Lang.FA);
                ok(w != null && Text.hasPersian(w), "a Persian why for <" + q.explain + ">");
                eq(q.options.size(), q.reasons.size(), "a reason per option");
                eq(null, q.reason(q.answer), "the right sentence has nothing wrong");
                for (int i = 0; i < q.options.size(); i++) {
                    if (i == q.answer) continue;
                    ok(q.reason(i) != null, "each wrong sentence has its reason: " + q.options.get(i));
                    String own = GrammarWhy.of(q, q.options.get(i), Lang.EN);
                    eq(GrammarWhy.reason(q.reason(i), Lang.EN), own, "the why of the sentence tapped");
                }
            }
        ok(n > 50, "many find-the-mistake questions checked (" + n + ")");
    }

    static void commonMistake(Grammar g) throws IOException {
        Grammar.Lesson pron = g.get("de-pronouns-sein-haben");
        ok(pron != null, "the lesson is there");
        List<String> fa = CommonMistake.notes(pron, Lang.FA), en = CommonMistake.notes(pron, Lang.EN);
        eq(2, fa.size(), "two mistake notes in Persian");
        eq(2, en.size(), "two in English");
        eq(2, CommonMistake.notes(pron, Lang.DE).size(), "and in German (Typischer Fehler)");
        // "Hunger": the first note (Ich bin Hunger → Ich habe Hunger); "Sie ist": the second (er / sie)
        CommonMistake.Note n = CommonMistake.note(pron, Lang.FA, "Ich habe Hunger.", "Ich bin Hunger.");
        eq(fa.get(0), n.text, "habe Hunger: the note about Hunger haben");
        eq(Lang.FA, n.lang, "in Persian");
        ok(!n.summary, "a mistake note, not the summary");
        n = CommonMistake.note(pron, Lang.EN, "Sie ist Ärztin.", "Er ist Ärztin.");
        eq(en.get(1), n.text, "sie for a woman: the note about er and sie");
        // nothing fits: no line of the summary that is about something else (it used to be the first one, whatever it said)
        eq(null, CommonMistake.note(pron, Lang.EN, "Wir gehen.", "Wir geht."), "nothing fits: nothing");
        List<String> sum = Arrays.asList("• Wohin? → Akkusativ: in die Stadt.", "• Wo? → Dativ: in der Stadt.", "• Das Verb steht an Position 2.");
        eq("Wo? → Dativ: in der Stadt.", CommonMistake.summaryLine(sum, "der", "den"), "the line with the form asked for");
        eq("Wohin? → Akkusativ: in die Stadt.", CommonMistake.summaryLine(sum, "die", "der"), "the other one");
        eq("Das Verb steht an Position 2.", CommonMistake.summaryLine(sum, "Heute gehe ich", "Heute ich gehe"), "words in the wrong order: the line about places");
        eq(null, CommonMistake.summaryLine(sum, "gegangen", "geht"), "no line about it");
        eq(null, CommonMistake.note(null, Lang.FA, "a", "b"), "no lesson: no note");

        // the word-order lesson: the verb second
        Grammar.Lesson v2 = null;
        for (Grammar.Lesson l : g.of(Lang.DE)) for (String p : CommonMistake.notes(l, Lang.EN)) if (p.contains("Heute ich gehe")) v2 = l;
        ok(v2 != null, "the lesson with \"Heute ich gehe\"");
        if (v2 != null) {
            n = CommonMistake.note(v2, Lang.EN, "Heute gehe ich ins Kino.", "Heute ich gehe ins Kino.");
            ok(n.text.contains("Heute ich gehe"), "same words in another order: the note with the sentence: " + n.text);
        }

        // every lesson: a note in each explanation language is in that language, a mistake note starts as one
        int lessons = 0;
        for (Grammar.Lesson l : g.all()) {
            for (Lang x : Grammar.EXPLAIN) {
                CommonMistake.Note m = CommonMistake.note(l, x, l.examples.isEmpty() ? "" : l.examples.get(0)[0], "");
                if (m == null) continue;
                lessons++;
                if (!m.summary) ok(CommonMistake.isNote(m.text), l.id + ": a note starts as one");
                if (m.lang == Lang.FA && !m.summary) ok(Text.hasPersian(m.text), l.id + ": a Persian note is Persian");
            }
        }
        ok(lessons > 100, "notes for the lessons (" + lessons + ")");
        questions(g);
        // matching words
        eq(Arrays.asList("er", "sprecht"), CommonMistake.words("Er sprecht!"), "Latin words, lower case");
        String speak = "er sprecht → er spricht, du fahrst → du fährst", the = "Ich sehe der Mann. → Ich sehe den Mann.",
                order = "Heute ich gehe. → Heute gehe ich.";
        List<String> notes = Arrays.asList(the, order, speak);
        eq(speak, CommonMistake.best(notes, "er spricht", "er sprecht"), "the example puts the same verb right");
        eq(speak, CommonMistake.best(notes, "du fährst", "du fahrst"), "the second of a list");
        eq(null, CommonMistake.best(notes, "er sprecht", "er spricht"), "not the other way round");
        eq(null, CommonMistake.best(notes, "ich fahre", "ich fahrst"), "a verb that is only on the wrong side");
        eq(the, CommonMistake.best(notes, "den", "der"), "a small word: right and wrong as in the example");
        eq(null, CommonMistake.best(notes, "den", "dem"), "a small word given for another one: not this mistake");
        eq(null, CommonMistake.best(notes, "der", "die"), "der instead of die is not der instead of den");
        eq(order, CommonMistake.best(notes, "Morgen komme ich nach Hause.", "Morgen ich komme nach Hause."), "words in another order");
        eq(null, CommonMistake.best(Arrays.asList(the, speak), "Morgen komme ich nach Hause.", "Morgen ich komme nach Hause."),
                "no note on word order");
        eq(null, CommonMistake.best(notes, "Er hilft mir nicht.", "Er mir nicht hilft."), "another word order than the example's");
        eq(null, CommonMistake.best(Arrays.asList("Learners say jung for things: Das Auto ist jung → Das Auto ist neu."), "neu", "dunkel"),
                "the right word is there, but the one given is another word");
        eq(null, CommonMistake.best(notes, "er spricht", "er sprichst"), "another wrong form: another mistake");
        eq(null, CommonMistake.best(notes, "Er spricht sehr gut Deutsch.", "Wir wohnen in Köln."), "another sentence (heard) is no such mistake");
        eq(null, CommonMistake.best(Arrays.asList("x y z"), "er spricht", "er sprecht"), "nothing fits");
    }

    static void guess(Grammar g) {
        Grammar.Lesson l = g.get("de-pronouns-sein-haben");
        List<LessonCards.Card> plain = LessonCards.plan(l, Lang.FA, 2), with = LessonCards.plan(l, Lang.FA, 2, true);
        eq(plain.size() + 1, with.size(), "the guess card is one card more");
        eq(LessonCards.GUESS, with.get(0).type, "first");
        eq(0, LessonCards.firstExplain(plain), "the explanation first without it");
        eq(1, LessonCards.firstExplain(with), "after the guess with it");
        for (int i = 0; i < plain.size(); i++) eq(plain.get(i).type, with.get(i + 1).type, "the other cards as before " + i);
        eq(0, LessonCards.map(with, 0, LessonCards.plan(l, Lang.EN, 2, true)), "another explanation language: the guess card");
        ok(LessonCards.guessFirst(false, false, null), "a new lesson: guess first");
        ok(!LessonCards.guessFirst(true, false, null), "a lesson done: no guess");
        ok(LessonCards.guessFirst(false, true, LessonCards.savedPlan(l, Lang.FA, 2, with.size())),
                "continued, started with the guess: it stays");
        ok(!LessonCards.guessFirst(false, true, LessonCards.savedPlan(l, Lang.FA, 2, plain.size())),
                "continued from progress kept before: no guess (the same cards)");
        ok(!LessonCards.guessFirst(false, true, null), "continued, cards not known: no guess");
        eq(plain.size(), LessonCards.plan(l, Lang.FA, 2, false).size(), "the plan without a guess is unchanged");
    }

    /** The review fixes: quote marks and wording of the why, the why of an unknown answer, the guess card. */
    static void fix187(Grammar g) throws IOException {
        String[] reasons = {"Article: der Hund", "Article: die Hunde is plural", "Verb form: ich bin",
                "Word order: after \"weil\" the verb goes to the end", "a before a consonant sound, an before a vowel sound",
                "to be: he / she / it is", "Irregular verb: go – went", "Word order: in a main clause the verb is in second position"};
        for (String r : reasons) {
            String fa = GrammarWhy.reason(r, Lang.FA), en = GrammarWhy.reason(r, Lang.EN), de = GrammarWhy.reason(r, Lang.DE);
            ok(!fa.contains("„") && !fa.contains("“") && !fa.contains("”"), "Persian: «» only: " + fa);
            ok(!en.contains("„"), "English: no German quote marks: " + en);
            ok(!de.contains("«") && !de.contains("”"), "German: „“ only: " + de);
        }
        ok(GrammarWhy.reason("Article: der Hund", Lang.FA).startsWith("«Hund»"), "a Persian quote of a noun");
        ok(GrammarWhy.reason("Article: der Hund", Lang.EN).startsWith("“Hund”"), "an English quote of a noun");
        ok(GrammarWhy.reason("Article: der Hund", Lang.FA).contains("حفظ کنید"), "the learner is addressed as شما");
        ok(!GrammarWhy.reason("Article: der Hund", Lang.FA).contains("یاد بگیرید"), "not یاد بگیرید");
        String v2 = "Word order: in a main clause the verb is in second position";
        ok(GrammarWhy.reason(v2, Lang.FA).contains("نه همیشه کلمه‌ی دوم"), "second part, not always the second word (FA)");
        ok(GrammarWhy.reason(v2, Lang.EN).contains("not always the second word") && GrammarWhy.reason(v2, Lang.EN).contains("Heute gehe ich"),
                "second part, with examples (EN)");
        ok(GrammarWhy.reason(v2, Lang.DE).contains("nicht immer das zweite Wort"), "second part (DE)");

        // the why of a find-the-mistake question when the sentence tapped is not known (a lesson continued later)
        Exercises.Question two = new Exercises.Question(GrammarWhy.MISTAKE_PROMPT, "", Arrays.asList("a", "b", "c"), 0,
                "Verb form: du bist", "x");
        two.reasons = Arrays.asList("", "Verb form: du bist", "Article: der Hund");
        eq(null, GrammarWhy.ofAnswer(two, null, Lang.EN), "unknown answer, different reasons: no why");
        eq(GrammarWhy.reason("Article: der Hund", Lang.EN), GrammarWhy.ofAnswer(two, "c", Lang.EN), "known answer: its own why");
        Exercises.Question same = new Exercises.Question(GrammarWhy.MISTAKE_PROMPT, "", Arrays.asList("a", "b", "c"), 0,
                "Verb form: du bist", "x");
        same.reasons = Arrays.asList("", "Verb form: du bist", "Verb form: du bist");
        eq(GrammarWhy.reason("Verb form: du bist", Lang.EN), GrammarWhy.ofAnswer(same, null, Lang.EN), "the same reason for all: shown");
        Exercises.Question table = new Exercises.Question("ich ___  (Präsens)", "", Arrays.asList("bin", "bist"), 0,
                "ich · Präsens = bin", "x");
        eq(GrammarWhy.of(table, Lang.FA), GrammarWhy.ofAnswer(table, null, Lang.FA), "a table question: as before");

        // the guess card is never one of the scored questions
        Grammar.Lesson l = g.get("de-pronouns-sein-haben");
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Exercises ex = new Exercises(g, nouns, deL, de, new Random(3));
        List<Exercises.Question> scored = ex.practice(l, 3);
        ok(!scored.isEmpty(), "questions made");
        for (Exercises.Question q : scored) ok(!LessonCards.guessable(q, scored), "a scored question is no guess: " + q.prompt);
        Exercises.Question copy = new Exercises.Question(scored.get(0).type, scored.get(0).prompt, scored.get(0).hint,
                scored.get(0).options, scored.get(0).answer, scored.get(0).explain, "x", scored.get(0).sentence, scored.get(0).target);
        ok(!LessonCards.guessable(copy, scored), "the same question made again is no guess");
        Exercises.Question other = new Exercises.Question("Something else ___", "", Arrays.asList("a", "b"), 1, "", "x");
        ok(LessonCards.guessable(other, scored), "another question may be the guess");
        ok(!LessonCards.guessable(new Exercises.Question("x", "", Arrays.asList("a"), 3, "", "x"), scored), "no right answer: no guess");
        ex.allow(Exercises.Question.CHOICE, Exercises.Question.ARTICLE);
        int found = 0;
        for (int t = 0; t < 4; t++) {
            List<Exercises.Question> gq = ex.practice(l, 1);
            if (!gq.isEmpty() && LessonCards.guessable(gq.get(0), scored)) found++;
        }
        ok(found > 0, "a guess that is not scored is found in a few tries");

        // continued after the explanation language changed: the same card, the guess card counted right
        int checked = 0;
        for (Grammar.Lesson x : g.all()) {
            List<LessonCards.Card> fa = LessonCards.plan(x, Lang.FA, 2, true), en = LessonCards.plan(x, Lang.EN, 2, true);
            List<LessonCards.Card> enPlain = LessonCards.plan(x, Lang.EN, 2, false);
            if (fa.size() == en.size() || fa.size() == enPlain.size()) continue;
            checked++;
            List<LessonCards.Card> was = LessonCards.savedPlan(x, Lang.EN, 2, fa.size());
            ok(was != null && was.get(0).type == LessonCards.GUESS, "the saved run had the guess card: " + x.id);
            ok(LessonCards.guessFirst(false, true, was), "so the run keeps it: " + x.id);
            for (int p = 1; p < fa.size(); p++) {
                if (fa.get(p).type != LessonCards.QUESTION) continue;
                int to = LessonCards.map(was, p, en);
                eq(fa.get(p).type, en.get(to).type, "a question card stays a question card: " + x.id);
                eq(fa.get(p).items, en.get(to).items, "the same question, not the next card: " + x.id);
                int toPlain = LessonCards.map(was, p, enPlain);
                eq(fa.get(p).items, enPlain.get(toPlain).items, "the same question without the guess card now: " + x.id);
            }
            if (checked >= 20) break;
        }
        ok(checked > 0, "lessons whose cards differ by explanation language checked (" + checked + ")");
    }

    static void tableQuiz() throws IOException {
        List<CheatSheets.Sheet> sheets = CheatSheets.parse(new FileInputStream(A + "cheatsheets.txt"));
        ok(!sheets.isEmpty(), "sheets read");
        int tables = 0;
        for (CheatSheets.Sheet s : sheets)
            for (CheatSheets.Block b : s.blocks) {
                if (!b.table) continue;
                tables++;
                boolean[][] h = TableQuiz.hidden(b.rows, b.marked);
                eq(b.rows.size(), h.length, s.id + ": a row of the mask per row");
                ok(TableQuiz.count(h) > 0, s.id + ": something to remember in every table");
                for (boolean x : h[0]) ok(!x, s.id + ": the header stays");
                for (int r = 0; r < h.length; r++)
                    for (int c = 0; c < h[r].length; c++)
                        if (h[r][c]) ok(TableQuiz.filled(b.rows.get(r)[c]), s.id + ": only filled cells are covered");
            }
        ok(tables > 20, "many tables (" + tables + ")");
        CheatSheets.Block art = sheets.get(0).blocks.get(0);
        boolean[][] h = TableQuiz.hidden(art.rows, art.marked);
        ok(!h[1][1] && h[2][1] && h[3][2], "the articles: only the marked forms (den, der …), not der in the nominative");
        List<String[]> plain = Arrays.asList(new String[]{"a", "b"}, new String[]{"x", "y"}, new String[]{"z", "–"});
        boolean[][] p = TableQuiz.hidden(plain, plain);
        ok(!p[1][0] && p[1][1] && !p[2][1], "no marks: every filled cell after the first column");
        eq(TableQuiz.KNEW, TableQuiz.tap(TableQuiz.HIDDEN), "a tap shows it");
        eq(TableQuiz.MISSED, TableQuiz.tap(TableQuiz.KNEW), "again: not known");
        eq(TableQuiz.KNEW, TableQuiz.tap(TableQuiz.MISSED), "and back");
    }

    static void placement(Grammar g) throws IOException {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("brush");
        GrammarProgress p = new GrammarProgress(new File(dir.toFile(), "grammar.json"));
        List<Grammar.Lesson> de = g.of(Lang.DE);
        List<String> passed = Arrays.asList("A1");
        List<Grammar.Lesson> a1 = Placement.of(de, "A1");
        Set<String> missed = new HashSet<>(Arrays.asList(a1.get(1).id, "de-unknown"));
        List<Grammar.Lesson> below = Placement.below(de, passed, p, missed);
        eq(a1.size() - 1, below.size(), "a lesson answered wrong is not marked as known");
        ok(!below.contains(a1.get(1)), "that one");
        eq(a1.size(), Placement.below(de, passed, p).size(), "without mistakes: all of the level");
        List<Grammar.Lesson> brush = Placement.brushUp(de, missed);
        eq(1, brush.size(), "to brush up: the lessons there are");
        eq(a1.get(1).id, brush.get(0).id, "the lesson answered wrong");
        eq(0, Placement.brushUp(de, new HashSet<>()).size(), "nothing wrong: nothing to brush up");
    }

    static void phrases() throws IOException {
        List<WritingTasks.Task> tasks = WritingTasks.read(new FileInputStream(A + "writing.txt")).tasks;
        ok(!tasks.isEmpty(), "tasks read");
        WritingTasks.Task t = null;
        for (WritingTasks.Task x : tasks) for (WritingTasks.Phrase ph : x.phrases) if (ph.text.equals("Wir treffen uns um … Uhr.")) t = x;
        ok(t != null, "the task with \"Wir treffen uns um … Uhr.\"");
        if (t != null) {
            int at = -1;
            for (int i = 0; i < t.phrases.size(); i++) if (t.phrases.get(i).text.startsWith("Wir treffen uns")) at = i;
            boolean[] u = WritingCheck.phrasesUsed(t, "Hallo Anna, wir treffen uns um 8 Uhr am Bahnhof.");
            ok(u[at], "the phrase with its gap filled in");
            eq(1, WritingCheck.phrasesUsedCount(t, "Hallo Anna, wir treffen uns um 8 Uhr am Bahnhof."), "one phrase used");
            ok(!WritingCheck.phrasesUsed(t, "Wir treffen uns morgen.")[at], "part of a phrase only: not used");
            eq(0, WritingCheck.phrasesUsedCount(t, ""), "an empty text uses none");
        }
        // every task: its model text uses some of its phrases, a text of all the phrases uses them all
        for (WritingTasks.Task x : tasks) {
            StringBuilder b = new StringBuilder();
            for (WritingTasks.Phrase ph : x.phrases) b.append(ph.text.replace("…", "Berlin")).append(' ');
            eq(x.phrases.size(), WritingCheck.phrasesUsedCount(x, b.toString()), x.id + ": all phrases written: all used");
        }
    }

    /** 2.06: the questions of a set: about the lesson, each sentence once, forms of the same word, a reason after a mistake. */
    static void questions(Grammar plain) throws IOException {
        Grammar g = PracticeDataTest.grammar();
        String a = "app/src/main/assets/";
        Nouns nouns = Nouns.read(new FileInputStream(a + "de_nouns.txt"));
        Levels levels = Levels.read(new FileInputStream(a + "levels_de.txt"));
        Words words = Words.read(Lang.DE, new FileInputStream(a + "words_de.txt"));
        // the right-answer line of a pronoun is the pronoun, not "ich mir"
        for (String id : new String[]{"de-a1-pronouns-akk-dat", "de-pronouns-cases", "de-reflexive-verbs", "de-possessive", "en-pronouns-possessive", "en-reflexive"})
            for (Exercises.Question q : new Exercises(g, nouns, levels, words, new Random(3)).tableQuestions(g.get(id)))
                eq(q.right(), Exercises.spoken(q), id + ": the answer alone: " + q.prompt);
        for (Exercises.Question q : new Exercises(g, nouns, levels, words, new Random(3)).tableQuestions(g.get("en-be")))
            ok(!Exercises.spoken(q).startsWith("I I"), "I'm not, not I I'm not: " + Exercises.spoken(q));
        // forms of the same word as wrong options
        int same = 0;
        for (Exercises.Question q : new Exercises(g, nouns, levels, words, new Random(3)).tableQuestions(g.get("de-konjunktiv2-forms"))) {
            ok(!(q.options.contains("bliebe") && q.options.contains("käme")), "not solved by the first letter: " + q.options);
            if (q.right().equals("bliebe")) same += q.options.contains("blieb") || q.options.contains("bleibte") || q.options.contains("bleibe") ? 1 : 0;
            ok(!q.right().equals("bräuchte") || !q.options.contains("brauchte"), "brauchte is right as well");
        }
        ok(same > 0, "bliebe among forms of bleiben");
        eq(Arrays.asList("peoples", "persones", "person"), WrongForms.of(Lang.EN, "plural", "person", "people", new String[]{"person", "people"}, new String[]{"singular", "plural"}), "persons is no mistake");
        // sets
        Set<String> rare = new HashSet<>(Arrays.asList("Arsch", "Arschloch", "Tod", "Luft", "Geld"));
        int own = 0, all = 0, twice = 0, sets = 0;
        for (Grammar.Lesson l : g.all()) for (int seed = 0; seed < 4; seed++) {
            List<Exercises.Question> qs = new Exercises(g, nouns, levels, words, new Random(seed)).practice(l, 6);
            Set<String> had = new HashSet<>();
            int listen = 0, order = 0;
            boolean again = false;
            for (Exercises.Question q : qs) {
                Set<String> s = Exercises.sentences(q);
                again |= !java.util.Collections.disjoint(had, s);
                had.addAll(s);
                if (q.type == Exercises.Question.LISTEN) listen++;
                else if (q.type == Exercises.Question.ORDER) order++;
                else own++;
                all++;
                for (String r : rare) ok(!q.prompt.matches(".*\\b" + r + "\\b → .*"), "not asked: " + q.prompt);
                ok(!q.prompt.contains("It ___ every day"), "a sentence that makes sense: " + q.prompt);
                if (!q.rule.isEmpty()) for (Lang x : Grammar.EXPLAIN) {
                    String why = GrammarWhy.reason(q.rule, x);
                    ok(why != null && !why.isEmpty() && (x == Lang.EN) == (why.matches(".*\\b(is|the)\\b.*") && !Text.hasPersian(why)), l.id + ": its reason in " + x + ": " + q.rule + " → " + why);
                }
            }
            sets++;
            if (again) twice++;
            if (l.examples.size() >= 6 && !l.practice.choices.isEmpty() && !l.id.contains("sound")) {
                ok(!again, l.id + ": each sentence once in a set");
                ok(listen <= 1 && order <= 1, l.id + ": one to hear, one to put in order at most: " + listen + ", " + order);
            }
        }
        ok(own > all * 0.65, "most questions are about the lesson: " + own + " of " + all);
        ok(twice < sets / 40, "sets with a sentence twice: " + twice + " of " + sets);
        // reasons
        eq("«gearbeitet» Partizip II (اسم مفعول) فعل «arbeiten» است.", GrammarWhy.reason("Form: gearbeitet = arbeiten, Partizip II", Lang.FA), "a participle");
        eq("“arbeitest” is the Präsens of “arbeiten”, with “du”.", GrammarWhy.reason("Form: arbeitest = arbeiten, Präsens, du", Lang.EN), "a person");
        eq("«Bruder» مذکر است (der Bruder). بعد از «für» حالت Akkusativ لازم است و شکل درست meinen است: für meinen Bruder.",
                GrammarWhy.reason(Exercises.formReason("meinen", "Bruder", nouns.exact("Bruder"), false, "für"), Lang.FA), "mein with a preposition");
        eq("«Tag» مذکر است (der Tag). در این جمله در حالت Genitiv قرار دارد و حرف تعریفش des می‌شود: des Tages.",
                GrammarWhy.reason(Exercises.articleReason("des", "Tages", nouns.exact("Tag"), false, ""), Lang.FA), "the genitive: der Tag, not der Tages");
        eq("", Exercises.formReason("meine", "Lampe", nouns.exact("Lampe"), false, "suche"), "Nominativ or Akkusativ: nothing said");
        // hints
        java.util.Map<String, String> hint = new java.util.HashMap<>();
        for (Grammar.Lesson l : g.all()) for (int seed = 0; seed < 3; seed++)
            for (Exercises.Question q : new Exercises(g, nouns, levels, words, new Random(seed)).typeQuestions(l)) {
                hint.put(q.right(), q.target);
                ok(!q.target.matches("gekochen|bekennen|gekommen|gesehen|gelassen"), l.id + ": the base form: " + q.prompt);
            }
        for (String[] h : new String[][]{{"gestört zu haben", "stören"}, {"geparkt werden", "parken"}, {"does look", "do, look"}, {"used to live", "live"}, {"had read", "read"}})
            if (hint.containsKey(h[0])) ok(Arrays.asList(hint.get(h[0]).split(", ")).containsAll(Arrays.asList(h[1].split(", "))),
                    "the verb, not only its helper: " + h[0] + ": " + hint.get(h[0]));
        // the cards of a long lesson: never more than STRETCH + 1 explanation cards in a row before the last ones
        for (Grammar.Lesson l : g.all()) for (Lang x : Grammar.EXPLAIN) {
            List<LessonCards.Card> cards = LessonCards.plan(l, x, 6, true);
            int run = 0, longest = 0;
            for (LessonCards.Card c : cards) {
                run = c.type == LessonCards.EXPLAIN ? run + 1 : 0;
                longest = Math.max(longest, run);
            }
            int shown = 0, asked = 0;
            for (LessonCards.Card c : cards) {
                if (c.type == LessonCards.EXAMPLES) shown += c.items.size();
                if (c.type == LessonCards.QUESTION) eq(asked++, c.items.get(0), "the questions in their order");
            }
            eq(l.examples.size(), shown, l.id + ": every example");
            eq(6, asked, l.id + ": every question");
            if (l.examples.size() > 9) ok(longest <= LessonCards.STRETCH + 1, l.id + " " + x + ": " + longest + " explanation cards in a row");
        }
        long seed = LessonCards.seed(new Random(1), 412);
        ok(LessonCards.sameQuestions(seed, 412) && !LessonCards.sameQuestions(seed, 413) && !LessonCards.sameQuestions(0, 1024), "an update makes other questions");
    }
}
