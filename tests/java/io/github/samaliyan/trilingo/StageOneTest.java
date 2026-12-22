package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Fixes of 2.03 (the audit of the review, the saved words and the drills): one card and one folder whatever the
 * article or the case, an answer that is never lost, typed answers judged fairly (to go, Leben, 20), the gap on the
 * right word, a hint that is never the whole answer, words that sound the same, sentences up to the learner's level,
 * made-up mistakes inside one sentence, plurals people use, and the scheduler as its reference.
 */
public final class StageOneTest {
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
    static final long T0 = 1_760_000_000_000L;

    public static void main(String[] args) throws IOException {
        oneCard();
        folders();
        keptAnswer();
        typed();
        gap();
        hint();
        sameSound();
        level();
        plurals();
        scheduler();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Notebook notebook() throws IOException {
        File f = File.createTempFile("stage1", ".json");
        Files.delete(f.toPath());
        f.deleteOnExit();
        return new Notebook(f);
    }

    // ------------------------------------------------------------------ the notebook

    static void oneCard() throws IOException {
        Notebook nb = notebook();
        nb.save(Lang.DE, "der Tisch", "میز", "", T0);
        ok(nb.isSaved(Lang.DE, "Tisch"), "der Tisch saved: Tisch is saved");
        eq("der Tisch", nb.get(Lang.DE, "Tisch").word, "found without its article");
        nb.save(Lang.DE, "Tisch", "میز", "", T0 + 1);
        eq(1, nb.saved(null).size(), "saved again without the article: still one card");
        nb.save(Lang.DE, "Leben", "زندگی", "", T0 + 2);
        ok(nb.isSaved(Lang.DE, "das Leben"), "Leben saved: das Leben is saved");
        ok(!nb.isSaved(Lang.EN, "Leben"), "in its own language only");
    }

    static void folders() throws IOException {
        Notebook nb = notebook();
        nb.save(Lang.DE, "Haus", "خانه", "Reise", T0);
        nb.save(Lang.DE, "Baum", "درخت", "reise", T0);
        nb.saveAll(Lang.DE, Arrays.asList("Auto", "Rad"), w -> "x", "REISE", T0);
        eq(Collections.singletonList("Reise"), new ArrayList<>(nb.folders()), "one folder, whatever the case");
        eq(4, nb.count("Reise"), "all four words in it");
        nb.save(Lang.DE, "Hund", "سگ", "Tiere", T0);
        nb.moveAll(Collections.singletonList(nb.get(Lang.DE, "Hund")), "reise");
        eq("Reise", nb.get(Lang.DE, "Hund").folder, "moved into the folder that is there");
    }

    /** A recent word on the card is saved elsewhere before it is answered: the answer is in the notebook. */
    static void keptAnswer() throws IOException {
        Notebook nb = notebook();
        Notebook.Card shown = new Notebook.Card();
        shown.lang = Lang.DE;
        shown.word = "Brücke";
        shown.back = "پل";
        nb.save(Lang.DE, "Brücke", "پل", "", T0);
        Notebook.Card kept = nb.get(Lang.DE, "Brücke");
        ok(kept != shown, "two objects");
        Notebook.Answered a = nb.answer(shown, Notebook.GOOD, T0 + 1000);
        eq(1, kept.reps, "the saved card has the answer");
        eq(kept.due, shown.due, "the card on screen shows the same");
        ok(nb.undoAnswer(a), "and it can be taken back");
        eq(0, kept.reps, "taken back");
    }

    // ------------------------------------------------------------------ typed answers

    static void typed() throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        eq(Dictation.Grade.RIGHT, ReviewModes.check("go", null, "to go", Lang.EN, nouns).grade, "to go for go");
        eq(Dictation.Grade.WRONG, ReviewModes.check("go", null, "to come", Lang.EN, nouns).grade, "another verb");
        Dictation.Result r = ReviewModes.check("das Leben", null, "Leben", Lang.DE, nouns);
        eq(Dictation.Grade.ALMOST, r.grade, "Leben for das Leben");
        ok(ReviewModes.articleMiss(r), "its article is missed");
        eq(ReviewModes.NOTE_NO_ARTICLE + "das", r.note, "and named");
        r = ReviewModes.check("das Leben", null, "die Leben", Lang.DE, nouns);
        eq(ReviewModes.NOTE_ARTICLE + "das", r.note, "another article");
        eq(Dictation.Grade.RIGHT, ReviewModes.check("das Leben", null, "das Leben", Lang.DE, nouns).grade, "both");
        eq(Dictation.Grade.WRONG, ReviewModes.check("das Leben", null, "das Haus", Lang.DE, nouns).grade, "another noun");
        r = Dictation.check("zwanzig", "20", Lang.DE);
        eq(Dictation.Grade.ALMOST, r.grade, "20 for zwanzig");
        eq(Dictation.NOTE_NUMBER, r.note, "to be written in letters");
        eq(Dictation.Grade.WRONG, Dictation.check("zwanzig", "12", Lang.DE).grade, "another number");
        eq(Dictation.Grade.ALMOST, Dictation.check("twenty", "20", Lang.EN).grade, "20 for twenty");
    }

    static void gap() {
        eq(null, ReviewModes.cloze("Seit gestern regnet es.", "die Seite", Lang.DE), "Seit is no form of Seite");
        eq("Seiten", ReviewModes.cloze("Das Buch hat 200 Seiten.", "die Seite", Lang.DE).answer, "Seiten is");
        eq(null, ReviewModes.cloze("Das Leben ist schön.", "lebend", Lang.DE), "a noun is no form of a small word");
        eq("Gehst", ReviewModes.cloze("Gehst du mit?", "gehen", Lang.DE).answer, "a verb at the start has a capital");
        eq("houses", ReviewModes.cloze("Two houses are new.", "house", Lang.EN).answer, "English as before");
        ok(ReviewModes.gapWord("der Tisch", Lang.DE) && ReviewModes.gapWord("sich freuen", Lang.DE), "one word");
        ok(!ReviewModes.gapWord("zu Fuß gehen", Lang.DE), "a phrase has no gap");
    }

    static void hint() {
        ok(!DictationRetry.hint("Haus", new boolean[4]).equals("Haus"), "nothing missed: still not the whole answer");
        eq("H_u_", DictationRetry.hint("Haus", new boolean[4]), "every second letter");
        eq("Ha_s", DictationRetry.hint("Haus", new boolean[]{false, false, true, false}), "one missed letter");
    }

    static void sameSound() {
        eq("meet", Homophones.of(Lang.EN, "meat"), "meat, meet");
        eq("Saite", Homophones.of(Lang.DE, "die Seite"), "die Seite, die Saite");
        eq("Meer", Homophones.of(Lang.DE, "mehr"), "mehr, das Meer");
        eq(null, Homophones.of(Lang.DE, "der Mann"), "der Mann is not heard as man");
        eq(null, Homophones.of(Lang.DE, "der Tisch"), "no other word");
        eq(null, Homophones.of(Lang.EN, "Seite"), "in its own language");
        ok(Homophones.of(Lang.EN, "read").contains("reed") && Homophones.of(Lang.EN, "read").contains("red"), "read: two sounds");
    }

    // ------------------------------------------------------------------ the drills

    static void level() throws IOException {
        Grammar g = grammar();
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Exercises ex = new Exercises(g, nouns, deL, de, new Random(3));
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            List<Exercises.Question> qs = ex.mistakesUpTo(l, "A1", 60);
            ok(qs.size() >= 40, l + ": enough questions at A1: " + qs.size());
            for (Exercises.Question q : qs) eq(0, g.get(q.lessonId).levelIndex(), l + ": an A1 lesson: " + q.options.get(q.answer));
        }
        ok(ex.mistakesUpTo(Lang.DE, null, 5).size() == 5, "no level: from all");
        String two = "Ich bin müde. Ich gehe nach Hause.";
        List<String[]> wrong = ex.germanMistakes(two);
        ok(!wrong.isEmpty(), "two sentences have mistakes too");
        for (String[] w : wrong) {
            ok(w[0].startsWith("Ich bin müde. ") || w[0].endsWith(" Ich gehe nach Hause."), "inside one sentence: " + w[0]);
            ok(!w[0].equals(two), "wrong");
        }
        for (String[] w : ex.germanMistakes("Wir treffen Dr. Weiß am 3. Mai.")) ok(w[0].contains("Dr. ") || w[0].contains("3. "), "an abbreviation ends no sentence: " + w[0]);
    }

    static Grammar grammar() throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        return new Grammar(all);
    }

    static void plurals() throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Words used = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        List<String> got = new ArrayList<>();
        for (PluralDrill.Item i : PluralDrill.items(Arrays.asList("Sicherheit", "das Arschloch", "Frieden", "Haus", "Tisch"), nouns, used, 9)) got.add(i.noun);
        eq(Arrays.asList("Haus", "Tisch"), got, "plurals people use, no rude words");
    }

    static void scheduler() {
        // py-fsrs 4: min(long term, stability / e^(w17·w18))
        double s = 10, floor = s / Math.exp(Fsrs.W[17] * Fsrs.W[18]);
        ok(Fsrs.nextStability(1, s, 4000, Fsrs.AGAIN) <= floor + 1e-9, "forgotten after years: not above the same-day miss");
        ok(Fsrs.nextStability(5, 100, 100, Fsrs.AGAIN) < 100 / Math.exp(Fsrs.W[17] * Fsrs.W[18]), "a normal lapse is lower");
        ok(Fsrs.nextStability(5, s, 10, Fsrs.GOOD) > s, "a right answer grows it");
    }
}
