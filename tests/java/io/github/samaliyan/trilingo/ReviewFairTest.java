package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Saved words keep apart what is two words (essen, Essen), and Review's grades are fair: another word is no typing
 * slip, a plural is judged as in the plural drill, extra practice and Undo leave the schedule as it was, a night
 * between two answers counts as a day, a sentence is not typed from its meaning.
 */
public class ReviewFairTest {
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
    static Dict de, en;

    public static void main(String[] args) throws IOException {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        try (FileInputStream in = new FileInputStream(A + "dict_de.txt")) {
            de = Dict.read(Lang.DE, in);
        }
        try (FileInputStream in = new FileInputStream(A + "dict_en.txt")) {
            en = Dict.read(Lang.EN, in);
        }
        pairs();
        cards();
        oldFile();
        learn();
        noDictionary();
        OtherWord.german = de;
        OtherWord.english = en;
        try (FileInputStream in = new FileInputStream(A + "words_de.txt")) {
            OtherWord.germanWords = Words.read(Lang.DE, in);
        }
        try (FileInputStream in = new FileInputStream(A + "words_en.txt")) {
            OtherWord.englishWords = Words.read(Lang.EN, in);
        }
        otherWord();
        typed();
        plural();
        heard();
        days();
        undo();
        sentences();
        ways();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static File file() throws IOException {
        File f = File.createTempFile("notebook", ".json");
        if (!f.delete()) throw new IOException("temp file");
        f.deleteOnExit();
        return f;
    }

    // ------------------------------------------------------------------ two words, one spelling

    static void pairs() throws IOException {
        for (String w : new String[]{"essen", "morgen", "sie", "weg", "leben", "ihr", "arm", "fest", "klasse", "laden"})
            ok(!SameLetters.key(Lang.DE, w).equals(SameLetters.key(Lang.DE, cap(w))), w + " and " + cap(w));
        ok(SameLetters.two("Essen") && SameLetters.two("essen"), "either spelling asks");
        for (String w : new String[]{"tisch", "haus", "gehen", "schön", "deutsch", "englisch", "preis", "wein", "koch", "platz",
                "park", "regen", "spiel", "licht", "bitte", "gut", "ihnen", "arbeiten", "lernen"}) {
            ok(!SameLetters.two(w), w + " is one word");
            eq(SameLetters.key(Lang.DE, w), SameLetters.key(Lang.DE, cap(w)), w + ": one key");
        }
        eq(SameLetters.key(Lang.EN, "may"), SameLetters.key(Lang.EN, "May"), "English: as before");
        // each pair is in the dictionary twice, with two meanings, or its small word is a form of a verb or an adjective
        // there (stand: stehen); what a lookup is saved as keeps it apart
        Dict dict = Dict.read(Lang.DE, new java.io.FileInputStream(A + "dict_de.txt"));
        Resolver r = new Resolver(Words.read(Lang.EN, new java.io.FileInputStream(A + "words_en.txt")),
                Words.read(Lang.DE, new java.io.FileInputStream(A + "words_de.txt")), Nouns.read(new java.io.FileInputStream(A + "de_nouns.txt")),
                null, dict);
        for (String w : SameLetters.all()) for (String x : new String[]{w, cap(w)}) {
            ok(dict.find(x) != null && dict.find(x).word.equals(x) || x.equals(w) && (r.verbReading(x) != null || r.adjectiveBase(x) != null),
                    x + " has its own entry");
            eq(x, r.germanCase(x), x + " is saved as it is typed");
        }
        eq("ازدواج", dict.find("Ehe").targets.get(Lang.FA).get(0).terms.get(0), "Ehe is the marriage, not \"before\"");
        for (String x : new String[]{"Dank", "Ehe", "Gen", "Kraft", "Ober", "Paar"}) eq(x, dict.find(x).word, x + " is the noun");
        eq("unter", dict.find("Unter").word, "Unter is unter at the start of a sentence");
        // the words of the class plan: typed small or as they are, a lookup is saved as the word the plan looks for
        List<String> lost = new ArrayList<>();
        for (ClassBook.Lektion k : ClassBook.read(new java.io.FileInputStream(A + ClassBook.FILE)).lektionen)
            for (ClassBook.Word w : k.words) {
                String b = w.bare();
                if (b.contains(" ") || SameLetters.two(b)) continue;
                for (String x : new String[]{b, b.toLowerCase(Locale.GERMAN)})
                    if (!SameLetters.key(Lang.DE, r.germanCase(x)).equals(SameLetters.key(Lang.DE, b))) lost.add(x + " for " + b);
            }
        eq(Collections.emptyList(), lost, "words of the plan saved under another key");
    }

    private static String cap(String w) {
        return w.substring(0, 1).toUpperCase(Locale.GERMAN) + w.substring(1);
    }

    static void cards() throws IOException {
        Notebook nb = new Notebook(file());
        long now = 1_700_000_000_000L;
        nb.save(Lang.DE, "essen", "خوردن", "Verben", now);
        ok(!nb.isSaved(Lang.DE, "Essen"), "the noun is not saved by the verb");
        nb.answer(nb.get(Lang.DE, "essen"), Notebook.GOOD, now);
        nb.save(Lang.DE, "Essen", "غذا", "", now);
        eq("خوردن", nb.get(Lang.DE, "essen").back, "the verb keeps its meaning");
        eq("Verben", nb.get(Lang.DE, "essen").folder, "and its folder");
        eq("غذا", nb.get(Lang.DE, "Essen").back, "the noun has its own");
        eq(0, nb.get(Lang.DE, "Essen").reps, "and its own progress");
        nb.unsave(Lang.DE, "Essen");
        ok(nb.isSaved(Lang.DE, "essen"), "removing the noun leaves the verb");
        nb.save(Lang.DE, "tisch", "میز", "", now);
        ok(nb.isSaved(Lang.DE, "Tisch"), "tisch is Tisch");
        nb.save(Lang.DE, "Tisch", "میز", "", now);
        eq(2, nb.saved(null).size(), "one card for Tisch");
    }

    /** A file written before: its cards are found under the spelling they were saved with. */
    static void oldFile() throws IOException {
        File f = file();
        Notebook nb = new Notebook(f);
        nb.save(Lang.DE, "Essen", "غذا", "Food", 1_700_000_000_000L);
        nb.save(Lang.DE, "Haus", "خانه", "", 1_700_000_000_000L);
        Notebook again = new Notebook(f);
        ok(again.isSaved(Lang.DE, "Essen") && !again.isSaved(Lang.DE, "essen"), "Essen read again is the noun");
        ok(again.isSaved(Lang.DE, "haus"), "haus is Haus after reading");
    }

    static void learn() {
        ok(!Course.WordState.key(Lang.DE, "Essen").equals(Course.WordState.key(Lang.DE, "essen")), "Learn: two words");
        eq(Course.WordState.key(Lang.DE, "Tisch"), Course.WordState.key(Lang.DE, "tisch"), "Learn: one word");
    }

    // ------------------------------------------------------------------ typed answers

    static void noDictionary() {
        eq(Dictation.Grade.ALMOST, Dictation.check("Kirche", "Kirsche", Lang.DE).grade, "before the dictionary is read: a slip");
    }

    static void otherWord() {
        String[][] two = {{"Kirche", "Kirsche"}, {"zahlen", "zählen"}, {"bitten", "bieten"}, {"der Tisch", "der Fisch"}, {"Haus", "Maus"}, {"Kinder", "Rinder"}, {"Mutter", "Butter"}};
        for (String[] t : two) {
            ok(OtherWord.is(Lang.DE, t[0], t[1]), t[1] + " is another word than " + t[0]);
            ok(OtherWord.is(Lang.DE, t[1], t[0]), t[0] + " is another word than " + t[1]);
        }
        ok(OtherWord.is(Lang.EN, "dessert", "desert"), "desert");
        for (String[] t : new String[][]{{"Kirche", "Kirch"}, {"Kirche", "kirche"}, {"Wohnung", "Wohnnung"}, {"der Tisch", "Tisch"}})
            ok(!OtherWord.is(Lang.DE, t[0], t[1]), t[1] + " is no other word");
        ok(!OtherWord.is(Lang.EN, "gray", "grey"), "another spelling of the same word");
        for (String[] t : new String[][]{{"colour", "color"}, {"realise", "realize"}, {"travelled", "traveled"}, {"organisation", "organization"}})
            ok(!OtherWord.is(Lang.EN, t[0], t[1]) && !OtherWord.is(Lang.EN, t[1], t[0]), t[0] + ", " + t[1]);
        for (String[] t : new String[][]{{"Kirche", "Kirchen"}, {"Mutter", "Mütter"}, {"Lehrer", "Lehrern"}})
            ok(!OtherWord.is(Lang.DE, t[0], t[1]), t[1] + " is a form of " + t[0]);
        ok(!OtherWord.is(Lang.FA, "کتاب", "کباب"), "no Persian dictionary: nothing said");
    }

    private static Dictation.Grade d(String expected, String typed) {
        return Dictation.check(expected, typed, Lang.DE).grade;
    }

    static void typed() {
        eq(Dictation.Grade.WRONG, d("Kirche", "Kirsche"), "Kirsche for Kirche");
        eq(Dictation.Grade.WRONG, d("zahlen", "zählen"), "zählen for zahlen");
        eq(Dictation.Grade.WRONG, d("der Tisch", "der Fisch"), "der Fisch for der Tisch");
        eq(Dictation.Grade.WRONG, d("der Tisch", "den Tisch"), "den Tisch for der Tisch");
        eq(Dictation.Grade.WRONG, d("der Tisch", "der Tisc"), "five letters: the article does not make it longer");
        eq(Dictation.Grade.ALMOST, d("die Wohnung", "die Wohnnung"), "a slip in a longer noun");
        eq(Dictation.Grade.ALMOST, d("Wohnung", "Wohnug"), "a letter left out");
        eq(Dictation.Grade.WRONG, d("Ich gehe in die Kirche.", "Ich gehe in die Kirsche"), "in a sentence another word is wrong too");
        eq(Dictation.Grade.ALMOST, d("Ich gehe in die Wohnung.", "Ich gehe in die Wohnnung"), "in a sentence: one letter is wrong");
        eq(Dictation.Grade.ALMOST, d("schön", "schoen"), "oe for ö");
        eq(Dictation.Grade.WRONG, ReviewModes.check("dessert", null, "desert", Lang.EN, null).grade, "desert for dessert");
        WordQuiz.Question q = write("Haus", "das Haus");
        eq(WordQuiz.WRONG, WordQuiz.check(q, "Maus"), "Learn: Maus for Haus");
        eq(WordQuiz.WRONG, WordQuiz.check(q, "das Maus"), "Learn: das Maus for das Haus");
        eq(WordQuiz.ALMOST, WordQuiz.check(q, "das Hauss"), "Learn: a slip");
        eq(WordQuiz.RIGHT, WordQuiz.check(q, "haus"), "Learn: right");
    }

    private static WordQuiz.Question write(String... ok) {
        return new WordQuiz.Question(WordQuiz.WRITE, Lang.DE, "", "", ok[0], Arrays.asList(ok), Collections.emptyList(), ok[0]);
    }

    static void plural() {
        String[][] right = {{"Lampe", "Lampen", "Lampen"}, {"Lampe", "Lampen", "die Lampen"}, {"das Haus", "Häuser", "die Häuser."},
                {"Konto", "Konten", "Kontos"}, {"Pizza", "Pizzen", "die Pizzas"}};
        for (String[] t : right) eq(Dictation.Grade.RIGHT, ReviewModes.checkPlural(t[0], t[1], t[2]).grade, t[2] + " for " + t[0]);
        String[][] almost = {{"Haus", "Häuser", "Hauser"}, {"Haus", "Häuser", "häuser"}, {"Wohnung", "Wohnungen", "Wohnugen"}};
        for (String[] t : almost) eq(Dictation.Grade.ALMOST, ReviewModes.checkPlural(t[0], t[1], t[2]).grade, t[2] + " for " + t[0]);
        String[][] wrong = {{"Lampe", "Lampen", "Lampe"}, {"Katze", "Katzen", "die Katze"}, {"Schule", "Schulen", "Schule"},
                {"Tisch", "Tische", "Tischen"}, {"Haus", "Häuser", "das Häuser"}, {"Vater", "Väter", "Vater"}, {"Auto", "Autos", "Auton"}};
        for (String[] t : wrong) eq(Dictation.Grade.WRONG, ReviewModes.checkPlural(t[0], t[1], t[2]).grade, t[2] + " for " + t[0]);
        eq(Dictation.NOTE_CAPITAL, ReviewModes.checkPlural("Haus", "Häuser", "häuser").note, "told: the capital");
        eq(Dictation.NOTE_UMLAUT, ReviewModes.checkPlural("Haus", "Häuser", "Hauser").note, "told: the umlaut");
    }

    static void heard() {
        WordQuiz.Question q = new WordQuiz.Question(WordQuiz.SAY, Lang.DE, "", "", "Tisch", Arrays.asList("Tisch", "der Tisch"),
                Collections.emptyList(), "Tisch");
        eq(WordQuiz.WRONG, WordQuiz.heard(q, Arrays.asList("die Tisch")), "die Tisch is not der Tisch");
        eq(WordQuiz.WRONG, WordQuiz.heard(q, Arrays.asList("das ist die Tisch")), "nor in a sentence");
        eq(WordQuiz.RIGHT, WordQuiz.heard(q, Arrays.asList("die Tisch", "der Tisch")), "one of the guesses is right");
        eq(WordQuiz.RIGHT, WordQuiz.heard(q, Arrays.asList("das ist Tisch")), "das is not its article here");
        eq(WordQuiz.RIGHT, WordQuiz.heard(q, Arrays.asList("ein Tisch")), "ein Tisch");
        eq(WordQuiz.RIGHT, WordQuiz.heard(q, Arrays.asList("Tisch")), "without an article");
        WordQuiz.Question both = new WordQuiz.Question(WordQuiz.SAY, Lang.DE, "", "", "Angestellte",
                Arrays.asList("Angestellte", "der/die Angestellte"), Collections.emptyList(), "Angestellte");
        eq(WordQuiz.RIGHT, WordQuiz.heard(both, Arrays.asList("die Angestellte")), "a noun with two articles");
        eq(WordQuiz.WRONG, WordQuiz.heard(both, Arrays.asList("das Angestellte")), "but not the third");
    }

    // ------------------------------------------------------------------ the schedule

    private static Notebook.Card known(long last) {
        Notebook.Card c = new Notebook.Card();
        c.lang = Lang.DE;
        c.word = "Tisch";
        c.back = "میز";
        c.folder = "";
        c.reps = 3;
        c.stability = 4;
        c.difficulty = 5;
        c.interval = 4;
        c.last = last;
        return c;
    }

    static void days() {
        java.util.TimeZone was = java.util.TimeZone.getDefault();
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"));
        try {
            long evening = 1_700_000_000_000L / 86_400_000L * 86_400_000L + 19 * 3_600_000L;     // 20:00 in Berlin
            Notebook.Card early = known(evening), late = known(evening), same = known(evening);
            Notebook.grade(early, Notebook.GOOD, evening + 23 * 3_600_000L + 59 * 60_000L);
            Notebook.grade(late, Notebook.GOOD, evening + 24 * 3_600_000L + 60_000L);
            eq(Math.round(late.interval), Math.round(early.interval), "19:59 and 20:01 the next day");
            Notebook.grade(same, Notebook.GOOD, evening + 2 * 3_600_000L);
            ok(same.stability < early.stability, "the same evening counts less than after a night");
            // a session over midnight is one session: the same as one an hour earlier
            for (int second : new int[]{Notebook.GOOD, Notebook.EASY}) {
                long before = evening + 3 * 3_600_000L, over = evening + 3 * 3_600_000L + 55 * 60_000L;     // 23:00, 23:55
                Notebook.Card a = known(evening - 30 * 86_400_000L), b = known(evening - 30 * 86_400_000L);
                Notebook.grade(a, Notebook.AGAIN, before);
                Notebook.grade(a, second, before + 10 * 60_000L);
                Notebook.grade(b, Notebook.AGAIN, over);
                Notebook.grade(b, second, over + 10 * 60_000L);
                eq(Math.round(a.interval), Math.round(b.interval), "Again and " + second + " over midnight");
            }
        } finally {
            java.util.TimeZone.setDefault(was);
        }
    }

    static void undo() throws IOException {
        // a word that joined the course only by a mistake that was taken back leaves it; one answered since stays
        Course course = new Course(null);
        Course.WordState w = course.adopt(Lang.DE, "Tisch", "der Tisch", "میز", true, false);
        course.unadopt(w);
        eq(null, course.state(Lang.DE, "Tisch"), "taken out again");
        w = course.adopt(Lang.DE, "Tisch", "der Tisch", "میز", true, false);
        w.right++;
        course.unadopt(w);
        eq(w, course.state(Lang.DE, "Tisch"), "answered since: it stays");
        Notebook nb = new Notebook(file());
        long now = 1_700_000_000_000L, day = Progress.day(now);
        Notebook.Card c = nb.save(Lang.DE, "Tisch", "میز", "Haus", now);
        Notebook.Answered a = nb.answer(c, Notebook.EASY, now);
        ok(c.reps == 1 && c.due > now, "answered");
        ok(nb.undoAnswer(a), "undone");
        ok(c.isNew() && c.stability == 0 && c.interval == 0 && c.lapses == 0, "as before the answer");
        eq(0, nb.progress.on(day, Progress.REVIEWS), "no review counted");
        eq(0, nb.progress.on(day, Progress.REVIEWS_RIGHT), "nor a right one");
        ok(nb.isSaved(Lang.DE, "Tisch"), "still saved");
        // answered again meanwhile: that answer stands
        Notebook.Answered first = nb.answer(c, Notebook.GOOD, now);
        nb.answer(c, Notebook.GOOD, now + 1000);
        ok(!nb.undoAnswer(first), "not undone under a later answer");
        eq(2, c.reps, "both stand");
        // a recent word gets its card with the first answer, and loses it with Undo
        Lookup l = new Lookup("Stuhl", Lang.DE, Collections.singletonList(
                new Lookup.Result(Lang.FA, "صندلی", Collections.emptyList())), "", now);
        Notebook.Card r = nb.due(null, Collections.singletonList(l), now, 50).stream().filter(x -> x.word.equals("Stuhl")).findFirst().get();
        Notebook.Answered ra = nb.answer(r, Notebook.AGAIN, now);
        ok(nb.get(Lang.DE, "Stuhl") != null, "a card with the first answer");
        ok(nb.undoAnswer(ra) && nb.get(Lang.DE, "Stuhl") == null, "none after Undo");
        // extra practice counts as practice only
        nb.practiced(true, now);
        eq(1, nb.progress.on(day, Progress.PRACTICE), "practice counted");
        nb.undoPracticed(true, now);
        eq(0, nb.progress.on(day, Progress.PRACTICE) + nb.progress.on(day, Progress.PRACTICE_RIGHT), "practice undone");
    }

    // ------------------------------------------------------------------ the ways to ask

    static void sentences() throws IOException {
        for (String s : new String[]{"Ich gehe heute ins Kino.", "Wie geht's dir?", "Komm!  Bitte!", "Das ist ein Tisch und ein Stuhl"})
            ok(ReviewModes.sentence(s), "a sentence: " + s);
        for (String s : new String[]{"Tisch", "der Tisch", "sich die Zähne putzen", "give up", "Dr."})
            ok(!ReviewModes.sentence(s), "a word or phrase: " + s);
        Notebook.Card c = known(0);
        c.word = "Ich gehe heute ins Kino.";
        for (int i = 0; i < 40; i++) {
            c.reps = i;
            for (int chosen = 0; chosen < ReviewModes.COUNT; chosen++) {
                int m = ReviewModes.forCard(chosen, c, true, true, true, true);
                ok(m == ReviewModes.FLASH || m == ReviewModes.REVERSE || m == ReviewModes.LISTEN, "a sentence is not asked as " + m);
                if (i == 0 && chosen == ReviewModes.MIXED) eq(ReviewModes.FLASH, m, "new: a flashcard first");
            }
            eq(ReviewModes.FLASH, ReviewModes.forCard(ReviewModes.LISTEN, c, false, true, true, true), "no voice: a flashcard");
        }
        Notebook nb = new Notebook(file());
        nb.save(Lang.DE, "Ich gehe heute ins Kino.", "Ort: in, an, auf", "", 1);
        nb.save(Lang.DE, "Ort", "Ort: in, an, auf", "", 1);
        nb.save(Lang.DE, "Er kommt morgen.", "او فردا می‌آید.", "", 1);
        eq(1, nb.dropTitles(Collections.singleton("Ort: in, an, auf")), "the lesson's title is no meaning of the sentence");
        eq("", nb.get(Lang.DE, "Ich gehe heute ins Kino.").back, "taken away (its translation is asked for)");
        eq("او فردا می‌آید.", nb.get(Lang.DE, "Er kommt morgen.").back, "a real meaning stays");
        eq(1, nb.withoutBack().size(), "asked for by Backfill");
    }

    static void ways() {
        // a well-known word is still typed, as often as it is heard or read
        int[] seen = new int[8];
        for (int w = 0; w < 40; w++) {
            Notebook.Card c = known(0);
            c.word = "Wort" + w;
            for (int r = 3; r < 73; r++) {
                c.reps = r;
                seen[ReviewModes.forCard(ReviewModes.MIXED, c, true, true, false, true)]++;
            }
        }
        ok(seen[ReviewModes.SPEAK] > 0, "said sometimes");
        ok(seen[ReviewModes.TYPE] > 0.9 * seen[ReviewModes.LISTEN], "typed as often as heard: " + Arrays.toString(seen));
        ok(seen[ReviewModes.SPEAK] < seen[ReviewModes.TYPE] * 1.2, "said no more often than typed: " + Arrays.toString(seen));
        Notebook.Card c = known(0);
        for (int r = 3; r < 73; r++) {
            c.reps = r;
            ok(ReviewModes.forCard(ReviewModes.MIXED, c, true, true, false, false) != ReviewModes.SPEAK, "not said when the learner cannot speak now");
        }
    }
}
