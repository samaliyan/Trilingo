package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Review's learning help: the der/die/das reason ({@link ReviewGender}), the article asked for in typed
 * answers, the plural and speaking modes and the wrong-word contrast ({@link ReviewModes}), the memory counts
 * on Progress ({@link MemoryStrength}), the Word card widget's meaning-first cards and short examples
 * ({@link WordCards}), yesterday's word of the day ({@link DayMemory}) and the reminder's question
 * ({@link ReminderQuestion}).
 */
public class ReviewLearnTest {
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

    static final Nouns N = new Nouns(Arrays.asList("Tisch\tm:Tische", "Lampe\tf:Lampen", "Haus\tn:Häuser", "Tür\tf:Türen",
            "Zeitung\tf:Zeitungen", "Mädchen\tn:Mädchen", "Moment\tm:Momente", "Leute\tp:", "See\tm:Seen;f:Seen",
            "Montag\tm:Montage", "Museum\tn:Museen", "Lehrerin\tf:Lehrerinnen", "Garten\tm:Gärten",
            "Kind\tn:Kinder", "Kopfschmerz\tm:Kopfschmerzen", "Lehrer\tm:Lehrer", "Koch\tm:Köche", "Arzt\tm:Ärzte",
            "Kollege\tm:Kollegen", "Türke\tm:Türken", "Nachbar\tm:Nachbarn", "Chef\tm:Chefs", "Medizin\tf:",
            "Kuchen\tm:Kuchen", "Essen\tn:Essen"));

    static final String A = "app/src/main/assets/";

    public static void main(String[] args) throws IOException {
        gender();
        singular();
        realData();
        oneTable();
        typed();
        plural();
        contrast();
        modes();
        memory();
        widget();
        day();
        reminder();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void gender() {
        eq("Nouns ending in -ung are always die: die Zeitung.", ReviewGender.rule("Zeitung", "f", null, false), "-ung");
        ok(ReviewGender.rule("Zeitung", "f", null, true).contains("همیشه die"), "-ung in Persian");
        eq("The small-form endings -chen and -lein always make a noun das: das Mädchen.",
                ReviewGender.rule("Mädchen", "n", null, false), "-chen");
        eq("Nouns ending in -um are usually das: das Museum.", ReviewGender.rule("Museum", "n", null, false), "-um");
        eq("der Moment is an exception: most nouns ending in -ment are das, but not this one.",
                ReviewGender.rule("Moment", "m", null, false), "exception");
        ok(ReviewGender.rule("Moment", "m", null, true).contains("استثنا"), "exception in Persian");
        eq("Days, months and seasons are der: der Montag.", ReviewGender.rule("Montag", "m", null, false), "a day");
        java.util.function.Predicate<String> m = GenderTip.masculine(N);
        String women = "Nouns for women made with -in are always die: die Lehrerin, die Ärztin.";
        for (String w : new String[]{"Lehrerin", "Nachbarin", "Kollegin", "Chefin", "Köchin", "Türkin", "Ärztin"})
            eq(women, ReviewGender.rule(w, "f", null, false, null, m), "-in for women: " + w);
        eq(women, ReviewGender.rule("Autorin", "f", null, false, null, null), "-orin");
        ok(ReviewGender.rule("Köchin", "f", null, true, null, m).contains("برای زن‌ها ساخته می‌شوند همیشه die"), "-in in Persian");
        for (String w : new String[]{"Medizin", "Disziplin"})
            ok(ReviewGender.rule(w, "f", null, false, null, m).startsWith("No ending rule"), w + " is no -in form");
        ok(ReviewGender.rule("Termin", "m", null, false, null, m).startsWith("No ending rule"), "der Termin");
        ok(ReviewGender.rule("Benzin", "n", null, false, null, m).startsWith("No ending rule"), "das Benzin");
        eq("Nouns ending in -tion or -sion are always die: die Information.", ReviewGender.rule("Information", "f", null, false), "-tion");
        eq("das Stadion is an exception: most nouns ending in -ion are die, but not this one.",
                ReviewGender.rule("Stadion", "n", null, false), "Stadion");
        ok(ReviewGender.rule("Spion", "m", null, false).contains("exception"), "Spion");
        eq("Nouns ending in -um are usually das: das Datum.", ReviewGender.rule("Datum", "n", null, false), "-um");
        eq("Nouns ending in -um are usually das: das Zentrum.", ReviewGender.rule("Zentrum", "n", null, false), "-rum");
        ok(ReviewGender.rule("Irrtum", "m", null, false).startsWith("No ending rule"), "-tum is no -um");
        ok(ReviewGender.rule("Baum", "m", null, false).startsWith("No ending rule"), "-aum is no -um");
        ok(ReviewGender.rule("Konsum", "m", null, false).contains("exception"), "der Konsum");
        eq("An infinitive used as a noun is always das: das Essen.",
                ReviewGender.rule("Essen", "n", null, false, v -> v.equals("essen") || v.equals("lernen"), null), "infinitive");
        ok(ReviewGender.rule("Lernen", "n", null, true, v -> v.equals("lernen"), null).contains("وقتی مصدر به اسم تبدیل می‌شود"), "infinitive in Persian");
        eq("der Kuchen is an exception: -chen here is not the small-form ending.",
                ReviewGender.rule("Kuchen", "m", null, false), "Kuchen");
        eq("der Sprung is an exception: -ung here is not the ending that makes a noun die.",
                ReviewGender.rule("Sprung", "m", null, false), "Sprung");
        eq("In a compound noun the last part decides the gender: die Tür → die Haustür.",
                ReviewGender.rule("Haustür", "f", "Tür", false), "compound");
        eq("حرف تعریف اسم مرکب همان حرف تعریف بخش آخر آن است: die Tür → die Haustür.", ReviewGender.rule("Haustür", "f", "Tür", true),
                "compound in Persian: one colon");
        eq("In a compound noun the last part decides the gender: der Kuchen → der Apfelkuchen.",
                ReviewGender.rule("Apfelkuchen", "m", "Kuchen", false), "the compound before the exception");
        eq("No ending rule for this one: learn it with its article: der Tisch.", ReviewGender.rule("Tisch", "m", null, false), "none");
    }

    /** A plural form saved as a card is asked no article and given no gender line (die Kinder is not das). */
    static void singular() {
        for (String w : new String[]{"Kinder", "Tische", "Kopfschmerzen", "Haustüren"}) {
            eq(null, ReviewModes.articleOf(w, N), "no article for the plural " + w);
            eq(null, ReviewModes.singular(w, N), "no singular " + w);
            eq(null, ReviewGender.forWord(w, N, null, null, null, null, false), "no gender line for " + w);
            eq(null, ReviewModes.pluralOf(w, N), "no plural asked of " + w);
            eq(Dictation.Grade.RIGHT, ReviewModes.check(w, null, "die " + w, Lang.DE, N, true).grade, "die " + w + " is right");
        }
        eq("das", ReviewModes.articleOf("Kind", N), "the singular keeps its article");
        eq("das", ReviewModes.articleOf("Mädchen", N), "Mädchen: the singular");
        eq("die", ReviewModes.articleOf("Haustür", N), "a compound singular");
        eq("No ending rule for this one: learn it with its article: das Kind.", ReviewGender.forWord("das Kind", N, null, null, null, null, false),
                "the line for the singular");
        eq("die Häuser", ReviewModes.retypeForm("Häuser", ReviewModes.PLURAL, null), "retype a plural");
        eq("der Tisch", ReviewModes.retypeForm("Tisch", ReviewModes.TYPE, "der"), "retype with the article");
        eq("Haus", ReviewModes.retypeForm("Haus", ReviewModes.SENTENCE, null), "retype the word");
    }

    /** With the app's data: no compound line made up from a piece of a word; real compounds have it. */
    static void realData() throws IOException {
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict dict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Compounds c = new Compounds(de, nouns, dict);
        for (String w : new String[]{"Arbeiter", "Adresse", "Schokolade", "Krawatte", "Finger", "Sandwich", "Internet",
                "Apparat", "Globus", "Abflug", "Schlampe", "Teenager", "Transport", "Tabelle", "Minirock", "Kommode", "Staubsauger",
                "Kapelle", "Darsteller", "Fotograf", "Kombination"}) {
            String line = ReviewGender.forWord(w, nouns, c.split(w, true), de, dict, null, false);
            ok(line != null && !line.contains("compound"), "no compound line for " + w + ": " + line);
        }
        for (String[] w : new String[][]{{"Haustür", "die Tür"}, {"Kühlschrank", "der Schrank"}, {"Wohnzimmer", "das Zimmer"},
                {"Kindergarten", "der Garten"}, {"Bahnhof", "der Hof"}, {"Geburtstag", "der Tag"}}) {
            String line = ReviewGender.forWord(w[0], nouns, c.split(w[0], true), de, dict, null, false);
            eq("In a compound noun the last part decides the gender: " + w[1] + " → " + Nouns.article(nouns.lookup(w[0]).genders.get(0))
                    + " " + w[0] + ".", line, "compound " + w[0]);
        }
        java.util.function.Predicate<String> m = GenderTip.masculine(nouns);
        for (String w : new String[]{"Nachbarin", "Kollegin", "Chefin", "Köchin", "Türkin", "Ärztin", "Lehrerin", "Freundin"})
            ok(GenderTip.femaleForm(w, m), "female form " + w);
        for (String w : new String[]{"Medizin", "Disziplin", "Kabine", "Benzin"})
            ok(!GenderTip.femaleForm(w, m), "no female form " + w);
    }

    /**
     * Learn's tip and Review's line from the one table, with the app's data: no small form for an infinitive or
     * the Zeichen family, no compound line from a piece of a word, the longest head (Angebot in Sonderangebot),
     * no -or exception for a compound of Tor, and a plural form typed with der or das is wrong.
     */
    static void oneTable() throws IOException {
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict dict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Compounds c = new Compounds(de, nouns, dict);
        java.util.function.Predicate<String> verb = GenderTip.infinitive(dict, de), m = GenderTip.masculine(nouns);
        for (String v : new String[]{"kochen", "lachen", "rauchen", "rauschen", "klatschen", "fischen", "buchen", "fluchen",
                "erreichen", "spielen", "lernen", "essen", "Kochen"})
            ok(verb.test(v), "an infinitive: " + v);
        for (String v : new String[]{"gestern", "eigen", "weihnachten", "gewissen", "zeichen", "kuchen", "tisch", ""})
            ok(!verb.test(v), "no infinitive: " + v);
        for (String w : new String[]{"Zeichen", "Fragezeichen", "Kennzeichen", "Anzeichen", "Abzeichen", "Lebenszeichen",
                "Sternzeichen", "Kochen", "Lachen", "Rauchen", "Rauschen", "Klatschen", "Fischen", "Buchen", "Fluchen", "Erreichen"}) {
            String g = nouns.exact(w).genders.get(0), last = GenderTip.compoundHead(w, g, c.split(w, true), nouns, de, dict);
            String review = ReviewGender.forWord(w, nouns, c.split(w, true), de, dict, verb, false);
            String learn = GenderTip.tip(w, Nouns.article(g), Lang.EN, verb, m, last, Nouns.article(g));
            ok(review != null && !review.contains("small-form"), "Review: " + w + " is no small form: " + review);
            ok(learn == null || !learn.contains("small-form"), "Learn: " + w + " is no small form: " + learn);
            if (!w.toLowerCase(java.util.Locale.GERMAN).endsWith("zeichen"))
                ok(review.startsWith("An infinitive") && learn != null && learn.startsWith("An infinitive"), "das " + w + ": an infinitive");
        }
        eq("No ending rule for this one: learn it with its article: das Zeichen.",
                ReviewGender.forWord("Zeichen", nouns, c.split("Zeichen", true), de, dict, verb, false), "das Zeichen");
        for (String w : new String[]{"Kinderlachen", "Kriegsverbrechen", "Gebrechen", "Kopfzerbrechen"}) {
            String review = ReviewGender.forWord(w, nouns, c.split(w, true), de, dict, verb, false);
            ok(review != null && !review.contains("small-form"), "ends in an infinitive, no small form: " + w + ": " + review);
        }
        for (String w : new String[]{"Mädchen", "Frauchen", "Brötchen", "Häuschen"})
            ok(ReviewGender.forWord(w, nouns, c.split(w, true), de, dict, verb, false).contains("small-form"), "das " + w + " is one");
        eq("der Kuchen is an exception: -chen here is not the small-form ending.",
                ReviewGender.forWord("Kuchen", nouns, null, de, dict, verb, false), "der Kuchen");
        for (String w : new String[]{"Dialekt", "Anstand", "Fotograf", "Gangster", "Gendarm", "Kapelle", "Magazin", "Marketing",
                "Marathon", "Passage", "Pastete", "Taliban", "Außenseiter", "Langweiler", "Hermann", "Ballast", "Gelaber",
                "Schriftsteller", "Verbreiten", "Verbleib", "Uniform", "Alleingang", "Parameter", "Diebstahl", "Maulwurf",
                "Programm", "Teenager", "Transport", "Minister"}) {
            Nouns.Info i = nouns.exact(w);
            if (i == null || i.genders.size() != 1) continue;
            String g = i.genders.get(0);
            eq(null, GenderTip.compoundHead(w, g, c.split(w, true), nouns, de, dict), "no compound: " + w);
            String line = ReviewGender.forWord(w, nouns, c.split(w, true), de, dict, verb, false);
            ok(line != null && !line.contains("compound"), "no compound line for " + w + ": " + line);
        }
        for (String[] w : new String[][]{{"Haustür", "Tür"}, {"Kühlschrank", "Schrank"}, {"Wohnzimmer", "Zimmer"},
                {"Kindergarten", "Garten"}, {"Bahnhof", "Hof"}, {"Geburtstag", "Tag"}, {"Apfelkuchen", "Kuchen"},
                {"Bushaltestelle", "Haltestelle"}, {"Schreibtisch", "Tisch"}, {"Hausaufgabe", "Aufgabe"},
                {"Sonderangebot", "Angebot"}}) {
            String g = nouns.exact(w[0]).genders.get(0), a = Nouns.article(g);
            eq(w[1], GenderTip.compoundHead(w[0], g, c.split(w[0], true), nouns, de, dict), "the head of " + w[0]);
            eq("In a compound noun the last part decides the gender: " + a + " " + w[1] + " → " + a + " " + w[0] + ".",
                    GenderTip.tip(w[0], a, Lang.EN, verb, m, w[1], a), "Learn's compound tip for " + w[0]);
        }
        eq(null, GenderTip.compoundHead("Haustür", "m", c.split("Haustür", true), nouns, de, dict), "another gender: none");
        for (String w : new String[]{"Haupttor", "Garagentor"}) {
            String line = ReviewGender.forWord(w, nouns, c.split(w, true), de, dict, verb, false);
            ok(line != null && !line.contains("exception"), "das " + w + ": no -or exception: " + line);
        }
        ok(ReviewGender.forWord("Moment", nouns, null, de, dict, verb, false).contains("exception"), "der Moment stays an exception");
        ok(GenderTip.tip("Köchin", "die", Lang.EN, verb, m, null, null).contains("for women"), "Learn: die Köchin by its stem");
        for (String w : new String[]{"Lehrer", "Fahrer", "Spieler", "Arbeiter"})
            ok(GenderTip.tip(w, "der", Lang.EN, verb, m, null, null).contains("made from a verb"), "der " + w + ": made from a verb");
        for (String w : new String[]{"Achter", "Einer", "Computer"}) {
            String t = GenderTip.tip(w, "der", Lang.EN, verb, m, null, null);
            ok(t == null || !t.contains("made from a verb"), "der " + w + " is not made from a verb: " + t);
        }
        eq(null, GenderTip.tip("Köchin", "die", Lang.EN, verb, null, null), "without nouns: no stem test, no tip");
        // a plural form typed with der or das: wrong, and told that the plural is die
        for (String t : new String[]{"das Kinder", "der Kinder"}) {
            Dictation.Result r = ReviewModes.check("Kinder", null, t, Lang.DE, N, false);
            eq(Dictation.Grade.WRONG, r.grade, t + " is wrong");
            eq(ReviewModes.NOTE_PLURAL + "die Kinder", r.note, t + ": the plural is die");
        }
        eq(ReviewModes.NOTE_PLURAL + "die Haustüren", ReviewModes.check("Haustüren", null, "der Haustüren", Lang.DE, N, true).note,
                "a compound's plural");
        eq(Dictation.Grade.RIGHT, ReviewModes.check("Kinder", null, "Kinder", Lang.DE, N, true).grade, "Kinder alone");
        eq(Dictation.Grade.RIGHT, ReviewModes.check("Mädchen", null, "das Mädchen", Lang.DE, N, true).grade, "das Mädchen: a singular");
        ok(ReviewModes.pluralForm("Kinder", N) && ReviewModes.pluralForm("Haustüren", N), "plural forms");
        ok(!ReviewModes.pluralForm("Kind", N) && !ReviewModes.pluralForm("Mädchen", N) && !ReviewModes.pluralForm("Stuhl", N), "no plural forms");
    }

    static void typed() {
        eq("der", ReviewModes.articleOf("Tisch", N), "article of Tisch");
        eq(null, ReviewModes.articleOf("Leute", N), "plural only");
        eq(null, ReviewModes.articleOf("See", N), "two genders");
        eq(null, ReviewModes.articleOf("der Tisch", N), "already with its article");
        eq("die", ReviewModes.articleOf("Haustür", N), "compound");
        Dictation.Result r = ReviewModes.check("Tisch", null, "der Tisch", Lang.DE, N, true);
        eq(Dictation.Grade.RIGHT, r.grade, "with the article");
        r = ReviewModes.check("Tisch", null, "Tisch", Lang.DE, N, true);
        eq(Dictation.Grade.ALMOST, r.grade, "article left out");
        eq(ReviewModes.NOTE_NO_ARTICLE + "der", r.note, "the missing article");
        eq(Notebook.AGAIN, ReviewModes.suggested(r), "Again for a missing article");
        r = ReviewModes.check("Tisch", null, "die Tisch", Lang.DE, N, true);
        eq(ReviewModes.NOTE_ARTICLE + "der", r.note, "wrong article");
        eq(Notebook.AGAIN, ReviewModes.suggested(r), "Again for a wrong article");
        r = ReviewModes.check("Tisch", null, "Tisch", Lang.DE, N, false);
        eq(Dictation.Grade.RIGHT, r.grade, "not asked for (a sentence)");
        eq(Notebook.GOOD, ReviewModes.suggested(r), "Good");
        r = ReviewModes.check("Tisch", null, "Stuhl", Lang.DE, N, true);
        eq(Dictation.Grade.WRONG, r.grade, "another word stays wrong");
        r = ReviewModes.check("house", null, "house", Lang.EN, N, true);
        eq(Dictation.Grade.RIGHT, r.grade, "English: no article");
    }

    static void plural() {
        eq("Häuser", ReviewModes.pluralOf("Haus", N), "plural");
        eq(null, ReviewModes.pluralOf("Mädchen", N), "the same in the plural");
        eq(null, ReviewModes.pluralOf("Leute", N), "plural only");
        eq(Dictation.Grade.RIGHT, ReviewModes.checkPlural("Haus", "Häuser", "die Häuser").grade, "die Häuser");
        eq(Dictation.Grade.RIGHT, ReviewModes.checkPlural("Haus", "Häuser", "Häuser").grade, "Häuser");
        eq(Dictation.Grade.WRONG, ReviewModes.checkPlural("Haus", "Häuser", "das Häuser").grade, "das Häuser");
        eq(Dictation.Grade.ALMOST, ReviewModes.checkPlural("Haus", "Häuser", "Hauser").grade, "umlaut left out");
        eq(Dictation.Grade.WRONG, ReviewModes.checkPlural("Haus", "Häuser", "Hause").grade, "wrong plural");
    }

    static void contrast() {
        eq("Hause = home · Haus = house", ReviewModes.contrast("Hause", "home", "Haus", "house"), "contrast");
        eq(null, ReviewModes.contrast("Haus", "house", "Haus", "house"), "the same word");
        eq(null, ReviewModes.contrast("Hxus", "", "Haus", "house"), "no word");
        eq(null, ReviewModes.contrast("Heim", "house", "Haus", "house"), "the same meaning");
        eq(Arrays.asList("Tisch", "der Tisch"), ReviewModes.sayable("Tisch", Lang.DE, N), "said with or without article");
        eq(Arrays.asList("to go", "go"), ReviewModes.sayable("to go", Lang.EN, N), "to go");
    }

    static Notebook.Card card(String word, Lang l, int reps) {
        Notebook.Card c = new Notebook.Card();
        c.word = word;
        c.lang = l;
        c.back = "house\nخانه";
        c.folder = "";
        c.reps = reps;
        return c;
    }

    static void modes() {
        Notebook.Card fresh = card("Haus", Lang.DE, 0);
        eq(ReviewModes.FLASH, ReviewModes.forCard(ReviewModes.MIXED, fresh, true, true, true, true), "new: flashcard");
        int plural = 0, say = 0;
        for (int reps = 3; reps < 63; reps++) {
            Notebook.Card c = card("Haus", Lang.DE, reps);
            int m = ReviewModes.forCard(ReviewModes.MIXED, c, true, true, true, true);
            if (m == ReviewModes.PLURAL) plural++;
            if (m == ReviewModes.SPEAK) say++;
            ok(ReviewModes.forCard(ReviewModes.MIXED, c, true, true, false, false) < ReviewModes.COUNT, "no plural/say without them");
            ok(ReviewModes.forCard(ReviewModes.TYPE, c, true, true, true, true) == ReviewModes.TYPE, "only in Mixed");
        }
        ok(plural > 5 && plural < 30, "plural sometimes: " + plural);
        ok(say > 3 && say < 30, "said sometimes: " + say);
        for (int reps = 1; reps < 3; reps++) {
            int m = ReviewModes.forCard(ReviewModes.MIXED, card("Haus", Lang.DE, reps), true, true, true, true);
            ok(m != ReviewModes.PLURAL && m != ReviewModes.SPEAK, "not before 3 reviews");
        }
        ok(ReviewModes.typed(ReviewModes.PLURAL), "the plural is typed");
        ok(!ReviewModes.typed(ReviewModes.SPEAK), "said, not typed");
        ok(!Backup.settingOk("reviewMode", ReviewModes.PLURAL), "PLURAL is no setting");
    }

    static void memory() {
        long now = 1_000L * Notebook.DAY;
        List<Notebook.Card> all = new ArrayList<>();
        Notebook.Card well = card("a", Lang.DE, 5);
        well.stability = 30;
        well.interval = 30;
        all.add(well);
        Notebook.Card fragile = card("b", Lang.DE, 2);
        fragile.stability = 2;
        fragile.interval = 2;
        all.add(fragile);
        Notebook.Card forgotten = card("c", Lang.DE, 4);
        forgotten.stability = 25;
        forgotten.interval = 0;
        all.add(forgotten);
        Notebook.Card rescued = card("d", Lang.DE, 9);
        rescued.stability = 10;
        rescued.interval = 10;
        rescued.lapses = 3;
        rescued.last = now - 2 * Notebook.DAY;
        all.add(rescued);
        Notebook.Card old = card("e", Lang.DE, 9);
        old.stability = 10;
        old.interval = 10;
        old.lapses = 3;
        old.last = now - 9 * Notebook.DAY;
        all.add(old);
        Notebook.Card legacy = card("f", Lang.DE, 3);
        legacy.interval = 40;                                 // reviewed before FSRS: no stability yet
        all.add(legacy);
        all.add(card("g", Lang.DE, 0));                       // never reviewed
        MemoryStrength m = MemoryStrength.of(all, now);
        eq(2, m.well, "remembered well");
        eq(2, m.fragile, "fragile");
        eq(1, m.rescued, "rescued this week");
    }

    static void widget() {
        int reversed = 0;
        for (int reps = 2; reps < 32; reps++) if (WordCards.reversed(card("Haus", Lang.DE, reps))) reversed++;
        ok(reversed > 3 && reversed < 25, "meaning first sometimes: " + reversed);
        ok(!WordCards.reversed(card("Haus", Lang.DE, 1)), "not before 2 reviews");
        Notebook.Card noBack = card("Haus", Lang.DE, 9);
        noBack.back = "";
        ok(!WordCards.reversed(noBack), "no meaning: never");
        Notebook.Card a = card("Haus", Lang.DE, 4);
        ok(WordCards.reversed(a) == WordCards.reversed(a), "the same until answered");
        eq("Das Haus ist groß.", WordCards.shortExample("Das Haus ist groß.", 70), "short enough");
        eq("", WordCards.shortExample(null, 70), "none");
        String cut = WordCards.shortExample("Wir wohnen seit vielen Jahren in einem kleinen, alten Haus am Rand der Stadt.", 40);
        ok(cut.endsWith("…") && cut.length() <= 41, "cut: " + cut);
        ok(!cut.contains(", …") && !cut.contains(" …"), "cut at a word: " + cut);
    }

    static void day() {
        String y = WordOfDay.dayRecord(99, Lang.DE, "A1", "Haus"), t = WordOfDay.dayRecord(100, Lang.DE, "A1", "Tisch");
        eq(y, DayMemory.previous(y, t), "yesterday kept");
        eq(null, DayMemory.previous(WordOfDay.dayRecord(97, Lang.DE, "A1", "Haus"), t), "an older day not");
        eq(null, DayMemory.previous(t, t), "the same day not");
        eq(null, DayMemory.previous("", t), "nothing before");
        eq("Haus", DayMemory.yesterday(y, 100, Lang.DE), "yesterday's word");
        eq(null, DayMemory.yesterday(y, 101, Lang.DE), "two days ago");
        eq(null, DayMemory.yesterday(y, 100, Lang.EN), "another language");
        eq(null, DayMemory.yesterday("junk", 100, Lang.DE), "damaged");
        ok(DayMemory.shown("100|de|Tisch", "100|de|Tisch"), "shown today");
        ok(!DayMemory.shown("99|de|Haus", "100|de|Tisch"), "shown yesterday is not today");
        ok(!DayMemory.shown("", "100|de|Tisch"), "not shown");
    }

    static void reminder() {
        Notebook.Card haus = card("Haus", Lang.DE, 3);
        haus.back = "house, home\nخانه\u060C منزل";
        Notebook.Card en = card("table", Lang.EN, 3);
        en.back = "Tisch\nمیز";
        Notebook.Card same = card("Taxi", Lang.DE, 3);
        same.back = "Taxi";
        ReminderQuestion q = ReminderQuestion.pick(Arrays.asList(en, same, haus), Lang.DE, 5);
        ok(q != null && q.card == haus, "a German card with a meaning");
        eq("خانه", q == null ? null : q.meaning, "the first Persian meaning");
        eq(null, ReminderQuestion.pick(Arrays.asList(same), Lang.DE, 5), "a meaning that gives it away");
        eq(null, ReminderQuestion.pick(new ArrayList<>(), Lang.DE, 5), "none due");
        ReminderQuestion e = ReminderQuestion.pick(Arrays.asList(en, haus), Lang.EN, 5);
        eq("میز", e == null ? null : e.meaning, "English");
    }
}
