package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Learn's helps to learn and remember: the gender tip ({@link GenderTip}), the letters of an almost right
 * spelling ({@link SpellDiff}), the sentence with a gap and the listening question ({@link Course}), what a
 * wrong choice means, the text to read with today's words ({@link LearnPath}) and the plurals answered wrong
 * that come first next time ({@link PluralDrill}).
 */
public class LearnExtrasTest {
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
        gender();
        diff();
        gaps();
        listening();
        choices();
        reading();
        plurals();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static final java.util.function.Predicate<String> VERBS =
            v -> Arrays.asList("lehren", "fahren", "essen", "leben", "spielen", "bitten").contains(v);

    static void gender() {
        String t = GenderTip.tip("Zeitung", "die", Lang.EN, VERBS, null, null);
        ok(t != null && t.contains("-ung") && t.contains("always die"), "-ung: always die: " + t);
        t = GenderTip.tip("Zeitung", "die", Lang.FA, VERBS, null, null);
        ok(t != null && t.contains("همیشه die") && t.contains("ung"), "Persian -ung: " + t);
        ok(GenderTip.tip("Mädchen", "das", Lang.EN, VERBS, null, null).contains("-chen"), "-chen das");
        eq(null, GenderTip.tip("Kuchen", "der", Lang.EN, VERBS, null, null), "der Kuchen: no -chen rule (it would be wrong)");
        ok(GenderTip.tip("Frühling", "der", Lang.EN, VERBS, null, null).contains("Days, months"), "a season: der");
        ok(GenderTip.tip("Lehrling", "der", Lang.EN, VERBS, null, null).contains("-ling"), "-ling usually der");
        ok(GenderTip.tip("Lehrer", "der", Lang.EN, VERBS, null, null).contains("made from a verb"), "Lehrer from lehren");
        // the endings that are usually die, their exceptions, and a compound: its last part says more than -e
        for (String[] w : new String[][]{{"Bäckerei", "-erei"}, {"Polizei", "-ei"}, {"Familie", "-ie"}, {"Musik", "-ik"}, {"Kultur", "-ur"},
                {"Konferenz", "-enz"}, {"Garage", "-age"}, {"Lampe", "-e"}}) {
            String tip = GenderTip.tip(w[0], "die", Lang.EN, VERBS, null, null);
            ok(tip != null && tip.contains(" " + w[1] + " "), w[0] + ": " + tip);
        }
        ok(GenderTip.tip("Friseur", "der", Lang.EN, VERBS, null, null).contains("-eur"), "der Friseur is -eur, not -ur");
        for (String[] w : new String[][]{{"Käse", "der"}, {"Ende", "das"}, {"Knie", "das"}, {"Abitur", "das"}})
            eq(null, GenderTip.tip(w[0], w[1], Lang.EN, VERBS, null, null), w[0] + ": an exception, no rule");
        ok(GenderTip.tip("Hausaufgabe", "die", Lang.EN, VERBS, "Aufgabe", "die").contains("die Aufgabe → die Hausaufgabe"), "the last part first");
        eq(null, GenderTip.tip("Computer", "der", Lang.EN, VERBS, null, null), "Computer: no verb, no rule");
        String bitter = GenderTip.tip("Bitter", "der", Lang.EN, VERBS, null, null);
        ok(bitter == null || !bitter.contains("made from a verb"), "der Bitter is not made from bitten: " + bitter);
        String sachen = GenderTip.tip("Badesachen", "die", Lang.EN, VERBS, null, null);
        ok(sachen == null || !sachen.contains("-chen"), "die Badesachen: no -chen rule: " + sachen);
        ok(GenderTip.tip("Zimmer", "das", Lang.EN, VERBS, null, null).contains("Not every noun in -er"), "das Zimmer: the -er note");
        ok(GenderTip.tip("Essen", "das", Lang.EN, VERBS, null, null).contains("infinitive"), "das Essen: an infinitive");
        ok(GenderTip.tip("Lehrerin", "die", Lang.EN, VERBS, null, null).contains("-in"), "die Lehrerin");
        eq(null, GenderTip.tip("Medizin", "die", Lang.EN, VERBS, null, null), "die Medizin is no female form");
        ok(GenderTip.tip("Museum", "das", Lang.EN, VERBS, null, null).contains("usually das"), "-um usually das");
        eq(null, GenderTip.tip("Baum", "der", Lang.EN, VERBS, null, null), "der Baum: the -um rule does not fit, none");
        t = GenderTip.tip("Haustür", "die", Lang.EN, VERBS, "Tür", "die");
        eq("In a compound noun the last part decides the gender: die Tür → die Haustür.", t, "compound");
        ok(GenderTip.tip("Haustür", "die", Lang.FA, VERBS, "Tür", "die").contains("die Tür → die Haustür"), "compound in Persian");
        eq(null, GenderTip.tip("Haustür", "die", Lang.EN, VERBS, "Haus", "das"), "a wrong split: no tip");
        ok(GenderTip.tip("Tageszeitung", "die", Lang.EN, VERBS, "Zeitung", "die").contains("-ung"), "the ending first");
        eq(null, GenderTip.tip("Tisch", "der", Lang.EN, VERBS, null, null), "no rule");
        eq(null, GenderTip.tip("Tisch", "ein", Lang.EN, VERBS, null, null), "not an article");
        // a female form that is its own ending word, and -in words that are no female forms
        ok(GenderTip.tip("Ärztin", "die", Lang.EN, VERBS, null, null).contains("for women"), "die Ärztin");
        ok(GenderTip.tip("Tierärztin", "die", Lang.EN, VERBS, null, null).contains("for women"), "die Tierärztin");
        eq("Nouns for women made with -in are always die: die Lehrerin, die Ärztin.",
                GenderTip.tip("Lehrerin", "die", Lang.EN, VERBS, null, null), "die Lehrerin: the text");
        eq("اسم‌هایی که با پسوند \u200E-in\u200E برای زن‌ها ساخته می‌شوند همیشه die می‌گیرند: die Lehrerin، die Ärztin.",
                GenderTip.tip("Lehrerin", "die", Lang.FA, VERBS, null, null), "die Lehrerin in Persian");
        ok(GenderTip.tip("Freundin", "die", Lang.EN, VERBS, null, null).contains("for women"), "die Freundin (-ndin)");
        ok(GenderTip.tip("Direktorin", "die", Lang.EN, VERBS, null, null).contains("for women"), "die Direktorin (-orin)");
        ok(GenderTip.tip("Autorin", "die", Lang.EN, VERBS, null, null).contains("for women"), "die Autorin");
        for (String[] n : new String[][]{{"Termin", "der"}, {"Benzin", "das"}, {"Kamin", "der"}}) {
            String x = GenderTip.tip(n[0], n[1], Lang.EN, VERBS, null, null);
            ok(x == null || !x.contains("for women"), n[1] + " " + n[0] + ": no female rule: " + x);
        }
        // -ion: always only for -tion and -sion
        eq("Nouns ending in -tion or -sion are always die: die Information, die Diskussion.",
                GenderTip.tip("Information", "die", Lang.EN, VERBS, null, null), "-tion");
        ok(GenderTip.tip("Diskussion", "die", Lang.EN, VERBS, null, null).contains("always die"), "-sion");
        ok(GenderTip.tip("Region", "die", Lang.EN, VERBS, null, null).contains("usually die"), "-ion alone: usually");
        eq(null, GenderTip.tip("Stadion", "das", Lang.EN, VERBS, null, null), "das Stadion: no -ion rule");
        eq(null, GenderTip.tip("Spion", "der", Lang.EN, VERBS, null, null), "der Spion: no -ion rule");
        ok(GenderTip.tip("Information", "die", Lang.FA, VERBS, null, null).contains("\u200E-tion\u200E یا \u200E-sion\u200E"), "Persian -tion/-sion");
        // the small forms
        eq("The small-form endings -chen and -lein always make a noun das: das Mädchen, das Brötchen.",
                GenderTip.tip("Mädchen", "das", Lang.EN, VERBS, null, null), "-chen: a small form");
        ok(GenderTip.tip("Büchlein", "das", Lang.EN, VERBS, null, null).contains("small-form"), "-lein: a small form");
        ok(GenderTip.tip("Mädchen", "das", Lang.FA, VERBS, null, null).contains("کوچک می‌کنند"), "small form in Persian");
        eq(null, GenderTip.tip("Knochen", "der", Lang.EN, VERBS, null, null), "der Knochen: none");
        eq(null, GenderTip.tip("Zeichen", "das", Lang.EN, VERBS, null, null), "das Zeichen is no small form");
        eq(null, GenderTip.tip("Kennzeichen", "das", Lang.EN, VERBS, null, null), "das Kennzeichen neither");
        java.util.function.Predicate<String> cook = v -> v.equals("kochen");
        ok(GenderTip.tip("Kochen", "das", Lang.EN, cook, null, null).contains("infinitive"), "das Kochen: an infinitive, no small form");
        ok(GenderTip.tip("Datum", "das", Lang.EN, VERBS, null, null).contains("-um"), "das Datum: -um");
        // the -er note in Persian says "not every -er noun is der"
        eq("هر اسمی که به \u200E-er\u200E ختم شود der نمی‌گیرد: das Zimmer، die Mutter. این اسم را با حرف تعریفش حفظ کنید.",
                GenderTip.tip("Zimmer", "das", Lang.FA, VERBS, null, null), "the -er note in Persian");
        // the one table of ending rules (for Review too)
        GenderTip.Rule r = GenderTip.rule("Zeitung", "die", null);
        ok(r != null && r.always && r.article.equals("die") && r.named[0].equals("ung"), "rule: -ung");
        r = GenderTip.rule("Moment", "der", null);
        ok(r != null && !r.always && r.article.equals("das"), "der Moment: an exception to a usually rule");
        eq(GenderTip.FEMALE, GenderTip.rule("Ärztin", "die", null).kind, "rule: a form for women");
        eq(GenderTip.INFINITIVE, GenderTip.rule("Essen", "das", VERBS).kind, "rule: an infinitive");
        eq(null, GenderTip.rule("Leben", "der", VERBS), "an infinitive only as das");
        eq(null, GenderTip.rule("Tisch", "der", VERBS), "rule: none");
        // compounds: only a believable split explains the gender
        String[][] fake = {{"Programm", "Pro", "Gramm"}, {"Transport", "Tran", "Sport"}, {"Minister", "Mini", "Ster"},
                {"Schriftsteller", "Schrift", "Teller"}, {"Teenager", "Tee", "Nager"}, {"Schokolade", "Schoko", "Lade"},
                {"Tabelle", "Tab", "Elle"}, {"Kommode", "Komm", "Ode"}, {"Verbreiten", "Verb", "Reiten"}, {"Verstand", "Vers", "Tand"}};
        for (String[] f : fake)
            eq(null, GenderTip.tip(f[0], "der", Lang.EN, VERBS, f[2], "der"), f[0] + ": no compound tip");
        ok(GenderTip.tip("Kühlschrank", "der", Lang.EN, VERBS, "Schrank", "der").contains("der Schrank → der Kühlschrank"), "Kühlschrank tip");
        eq(null, GenderTip.compoundHead("Haustür", "f", null, null, null, null), "no word parts, no data: no compound");
        // the one table: Review's -um exceptions, its wording with the card's noun, the small-form look-alikes
        eq(null, GenderTip.rule("Irrtum", "der", null), "-tum after a consonant is no -um");
        eq(null, GenderTip.rule("Raum", "der", null), "-aum is no -um");
        eq("Nouns ending in -ung are always die: die Zeitung.", GenderTip.rule("Zeitung", "die", null).text(false, "die Zeitung"), "with the noun");
        ok(GenderTip.isTime("Montag") && GenderTip.isTime("winter") && !GenderTip.isTime("Tisch"), "days and seasons");
        ok(GenderTip.smallLookalike("Kuchen", null) && GenderTip.smallLookalike("Zeichen", null), "-chen look-alikes");
        ok(GenderTip.smallLookalike("Lachen", v -> v.equals("lachen")) && !GenderTip.smallLookalike("Mädchen", VERBS), "an infinitive in -chen");
        eq(null, GenderTip.tip("Kinderlachen", "das", Lang.EN, v -> v.equals("lachen"), null, null), "ends in an infinitive: no small form");
        Nouns tor = new Nouns(Arrays.asList("Tor\tn:Tore;m:Toren", "Motor\tm:Motoren", "Haupttor\tn:Haupttore"));
        ok(GenderTip.endsInMixedNoun("Haupttor", "n", tor), "das Haupttor ends in das/der Tor");
        ok(!GenderTip.endsInMixedNoun("Motor", "m", tor) && !GenderTip.endsInMixedNoun("Haupttor", "f", tor), "no mixed end");
        ok(GenderTip.femaleForm("Köchin", GenderTip.masculine(new Nouns(Arrays.asList("Koch\tm:Köche")))), "Köchin by its stem");
        eq(0xFF1D5BE0, GenderTip.color("der", false), "der blue");
        eq(0xFFCF2222, GenderTip.color("die", false), "die red");
        eq(0xFF4ADE80, GenderTip.color("das", true), "das green (dark)");
        // small articles stand on the tinted cards of the style "Three colours" too (its English, German, Persian card)
        for (String a : Arrays.asList("der", "die", "das"))
            for (int card : new int[]{0xFFEAECF1, 0xFFEEECE6, 0xFFE8EDEB, 0xFFFFFFFF})
                ok(contrast(GenderTip.color(a, false), card) >= 4.5, a + " on " + Integer.toHexString(card));
    }

    private static double contrast(int a, int b) {
        double x = luminance(a) + 0.05, y = luminance(b) + 0.05;
        return Math.max(x, y) / Math.min(x, y);
    }

    private static double luminance(int c) {
        double l = 0;
        double[] weight = {0.0722, 0.7152, 0.2126};
        for (int i = 0; i < 3; i++) {
            double v = (c >> 8 * i & 255) / 255.0;
            l += weight[i] * (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return l;
    }

    static void diff() {
        eq("[H(a)us]", "[" + join(SpellDiff.parts("Hus", "Haus")) + "]", "a letter missing");
        eq("Ha[su]", join(SpellDiff.parts("Hasu", "Haus")), "two letters swapped: both marked");
        ok(!SpellDiff.differs(SpellDiff.parts("haus", "Haus")), "a capital: not marked (grading ignores it)");
        eq("h[u]us", join(SpellDiff.parts("huus", "Haus")), "a small letter and a slip: only the slip");
        ok(!SpellDiff.differs(SpellDiff.parts("Strasse", "Straße", true)), "ss for ß: not marked");
        ok(!SpellDiff.differs(SpellDiff.parts("Baecker", "Bäcker", true)), "ae for ä: not marked");
        ok(!SpellDiff.differs(SpellDiff.parts("die tuer", "die Tür", true)), "ue for ü and a small letter: not marked");
        eq("Bae(c)ker", join(SpellDiff.parts("Baeker", "Bäcker", true)), "ae accepted, the letter left out marked");
        ok(SpellDiff.differs(SpellDiff.parts("Baecker", "Bäcker", false)), "not German: ae is no ä");
        ok(!SpellDiff.differs(SpellDiff.parts("Bäcker", "Baecker", true)), "ä typed for ae");
        String extra = join(SpellDiff.parts("Hauss", "Haus"));
        ok(extra.equals("Haus[s]") || extra.equals("Hau[s]s"), "a letter too many: " + extra);
        eq("(der )Tisch", join(SpellDiff.parts("Tisch", "der Tisch")), "the article left out");
        ok(!SpellDiff.differs(SpellDiff.parts("Haus", "Haus")), "the same");
        eq(0, SpellDiff.parts("", "Haus").size(), "nothing typed");
    }

    static String join(List<SpellDiff.Part> parts) {
        StringBuilder b = new StringBuilder();
        for (SpellDiff.Part p : parts) b.append(p);
        return b.toString();
    }

    static Course.WordState word(Lang l, String w, String display, String back, boolean noun, boolean verb, int stage) {
        Course c = new Course(null);
        Course.WordState s = c.candidate(l, w, display, back, noun, verb);
        s.stage = stage;
        return s;
    }

    static List<Course.Entry> pool() {
        return Arrays.asList(
                new Course.Entry("gehen", "gehen", "to go\nرفتن", false, true),
                new Course.Entry("kommen", "kommen", "to come\nآمدن", false, true),
                new Course.Entry("machen", "machen", "to make\nانجام دادن", false, true),
                new Course.Entry("spielen", "spielen", "to play\nبازی کردن", false, true),
                new Course.Entry("Tisch", "der Tisch", "table\nمیز", true, false),
                new Course.Entry("Haus", "das Haus", "house\nخانه", true, false),
                new Course.Entry("Lampe", "die Lampe", "lamp\nچراغ", true, false),
                new Course.Entry("Stuhl", "der Stuhl", "chair\nصندلی", true, false));
    }

    static void gaps() {
        Course c = new Course(null);
        Course.WordState go = word(Lang.DE, "gehen", "gehen", "to go\nرفتن", false, true, 2);
        Stories.Line line = new Stories.Line("Ich gehe heute nach Hause.", "امروز به خانه می‌روم.", "I go home today.");
        List<String> forms = new ArrayList<>(Arrays.asList("gehen", "gehe", "geht", "ging"));
        c.examples = s -> s == go ? new SentenceFinder.Found(line, forms) : null;
        Course.Exercise g = c.gap(go, Course.GAP_CHOOSE, pool(), new Random(1));
        ok(g != null, "a gap with an example");
        eq("gehe", g.form, "the form the sentence uses");
        eq(line, g.line, "the sentence kept");
        eq(4, g.choices.size(), "four choices");
        ok(g.choices.contains("gehe"), "the right one among them");
        ok(g.choices.contains("komme") || g.choices.contains("mache") || g.choices.contains("spiele"),
                "other verbs in the same person: " + g.choices);
        eq("Ich ___ heute nach Hause.", Course.gapped(line.text, g.form), "the sentence with its gap");
        Course.Exercise w = c.gap(go, Course.GAP_WRITE, pool(), new Random(1));
        eq(0, w.choices.size(), "typed: no choices");
        eq(Course.SPELLING, Course.skill(Course.GAP_WRITE), "typed: a spelling question");
        eq(Course.MEANING, Course.skill(Course.GAP_CHOOSE), "chosen: a meaning question");
        Course.WordState table = word(Lang.DE, "Tisch", "der Tisch", "table\nمیز", true, false, 2);
        eq(null, c.gap(table, Course.GAP_CHOOSE, pool(), new Random(1)), "no example: no gap");
        c.examples = null;
        eq(null, c.gap(go, Course.GAP_CHOOSE, pool(), new Random(1)), "no examples at all");
        // a sentence's start: the choices with a capital
        Stories.Line start = new Stories.Line("Spielen macht Spaß mit Freunden.", "بازی با دوستان لذت دارد.", "");
        List<String> sf = Collections.singletonList("spielen");
        Course.WordState play = word(Lang.DE, "spielen", "spielen", "to play\nبازی کردن", false, true, 2);
        c.examples = s -> new SentenceFinder.Found(start, sf);
        Course.Exercise cap = c.gap(play, Course.GAP_CHOOSE, pool(), new Random(3));
        eq("Spielen", cap.form, "the form at the start");
        for (String x : cap.choices) ok(Character.isUpperCase(x.charAt(0)), "capital choice " + x);
        // stage 1 to 3 bring gaps sometimes (seeded), never for an article question
        c.examples = s -> new SentenceFinder.Found(line, forms);
        Random rnd = new Random(7);
        go.stage = 1;
        int gaps = 0;
        for (int i = 0; i < 40; i++) {
            int k = c.practise(go, pool(), rnd).kind;
            if (k == Course.GAP_CHOOSE) gaps++;
            else eq(Course.CHOOSE_WORD, k, "stage 1: else the word chosen");
        }
        ok(gaps > 5 && gaps < 35, "stage 1: about half the time a sentence to choose into: " + gaps);
        // stage 2 is "written right" once answered right: always typed, never chosen
        go.stage = 2;
        gaps = 0;
        for (int i = 0; i < 40; i++) {
            int k = c.practise(go, pool(), rnd).kind;
            ok(k == Course.GAP_WRITE || k == Course.WRITE, "stage 2: typed: " + k);
            eq(Course.SPELLING, Course.skill(k), "stage 2: a spelling question");
            if (k == Course.GAP_WRITE) gaps++;
        }
        ok(gaps > 5 && gaps < 35, "stage 2: about half the time typed into a sentence: " + gaps);
        Course.WordState lamp = word(Lang.DE, "Lampe", "die Lampe", "lamp\nچراغ", true, false, 2);
        c.examples = s -> null;
        for (int i = 0; i < 10; i++) eq(Course.WRITE, c.practise(lamp, pool(), rnd).kind, "stage 2, no sentence: written");
        c.examples = s -> new SentenceFinder.Found(line, forms);
        // a stage-2 word answered right by choosing never happens, so it is not counted as written right
        go.stage = 3;
        gaps = 0;
        for (int i = 0; i < 40; i++) if (c.practise(go, pool(), rnd).kind == Course.GAP_WRITE) gaps++;
        ok(gaps > 5, "stage 3: typed into a sentence: " + gaps);
        table.stage = 3;
        c.examples = s -> null;
        eq(Course.WRITE, c.practise(table, pool(), new Random(1)).kind, "a noun at stage 3: typed with its article");
        table.mistakes[Course.ARTICLE] = 1;
        eq(Course.ARTICLE_Q, c.practise(table, pool(), new Random(1)).kind, "its article wrong before: the article asked");
        c.examples = s -> new SentenceFinder.Found(line, forms);
        // repeated after a mistake: the sentence goes with it
        eq(line, g.repeat().line, "repeat keeps the sentence");
        // a choice with the same meaning (Oma for Großmutter) would be right too: never offered
        List<Course.Entry> same = new ArrayList<>(pool());
        same.add(new Course.Entry("laufen", "laufen", "to go\nرفتن", false, true));
        same.add(new Course.Entry("Oma", "die Oma", "grandmother\nمادربزرگ", true, false));
        Course.WordState granny = word(Lang.DE, "Großmutter", "die Großmutter", "grandmother\nمادربزرگ", true, false, 1);
        for (int i = 0; i < 20; i++) {
            List<String> gc = Course.gapChoices(go, "gehe", same, new Random(i));
            ok(!gc.contains("laufe") && !gc.contains("laufen"), "same meaning as gehen: not offered: " + gc);
            List<String> nc = Course.gapChoices(granny, "Großmutter", same, new Random(i));
            ok(!nc.contains("Oma"), "Oma for Großmutter: not offered: " + nc);
        }
        eq("komme", Course.formLike(Conjugation.of(Lang.DE, "gehen"), "gehe", Conjugation.of(Lang.DE, "kommen")), "form like");
    }

    static void listening() {
        Course c = new Course(null);
        Course.WordState s = word(Lang.DE, "Haus", "das Haus", "house\nخانه", true, false, 1);
        Random rnd = new Random(7);
        int heard = 0;
        for (int i = 0; i < 30; i++) if (c.practise(s, pool(), rnd).kind == Course.LISTEN) heard++;
        eq(0, heard, "no voice: never only heard");
        c.listening = true;
        for (int i = 0; i < 30; i++) {
            Course.Exercise e = c.practise(s, pool(), rnd);
            if (e.kind == Course.LISTEN) {
                heard++;
                ok(e.choices.contains(Course.meaning(s)), "the meaning among the choices");
            }
        }
        ok(heard > 2 && heard < 25, "with a voice now and then: " + heard);
        eq(Course.MEANING, Course.skill(Course.LISTEN), "a meaning question");
    }

    static void choices() {
        eq("der Tisch", Course.meaningOfChoice(Course.CHOOSE_MEANING, "میز", pool()), "a meaning chosen: whose it is");
        eq("میز", Course.meaningOfChoice(Course.CHOOSE_WORD, "der Tisch", pool()), "a word chosen: its meaning");
        eq("رفتن", Course.meaningOfChoice(Course.GAP_CHOOSE, "Gehen", pool()), "a gap word: its meaning");
        eq(null, Course.meaningOfChoice(Course.ARTICLE_Q, "der", pool()), "an article: none");
        eq(null, Course.meaningOfChoice(Course.CHOOSE_WORD, "das Auto", pool()), "unknown");
    }

    static void reading() {
        eq("[W✓, T, R]", LearnPath.today(0, 5, false, false, 4, 0, true, 0, false, true, false).toString(), "a text to read after the words");
        eq(1, LearnPath.firstOpen(LearnPath.today(0, 5, false, false, 4, 0, true, 0, false, true, false)), "Continue: read");
        eq("[W✓, T✓, R]", LearnPath.today(0, 5, false, false, 4, 0, true, 0, false, true, true).toString(), "read: ticked");
        eq("[W, R]", LearnPath.today(5, 0, false, false, 4, 0, false, 0, false, true, false).toString(), "no words met yet: no text");
        eq("[W✓, R]", LearnPath.today(0, 5, false, false, 4, 0, true, 0, false, false, false).toString(), "no text found");
        eq("[W, L, R, K]", LearnPath.today(5, 0, true, false, 4, 2, false, 3, false).toString(), "the old steps as before");
        List<String> texts = Arrays.asList("Der Hund spielt im Garten.", "Ich gehe mit dem Hund in den Park. Das Wetter ist schön.", "");
        List<List<String>> words = Arrays.asList(Arrays.asList("Hund", "Hunde"), Arrays.asList("Park"), Arrays.asList("Wetter"));
        eq(1, LearnPath.bestText(texts, words, null, null), "the text with most of the words");
        eq(-1, LearnPath.bestText(texts, Collections.singletonList(Arrays.asList("Katze")), null, null), "none");
        eq(0, LearnPath.bestText(texts, Collections.singletonList(Arrays.asList("Hund")), null, null), "a tie: the first (the shorter one)");
        // not the same text day after day, nor a long one for the sake of one word
        List<List<String>> dog = Collections.singletonList(Arrays.asList("Hund"));
        eq(1, LearnPath.bestText(texts, dog, new boolean[]{true, false, false}, null), "one not read yet comes first");
        eq(0, LearnPath.bestText(texts, dog, new boolean[]{true, true, false}, null), "all read: the best of them again");
        StringBuilder many = new StringBuilder("Der Hund geht in den Park.");
        for (int i = 0; i < 100; i++) many.append(" Das ist noch ein langer Satz.");
        List<String> longer = Arrays.asList(many.toString(), texts.get(0));
        eq(1, LearnPath.bestText(longer, words, null, null), "600 words for two of the words: the short one with one of them");
        eq(1, LearnPath.bestText(Arrays.asList(texts.get(0), texts.get(1)), words, new boolean[]{true, false}, null), "more of the words and new");
        // of two alike the one of the learner's own level, but not one with much fewer of the words
        String same = "Der Hund kommt.", other = "Ein Hund kommt.", three = "Der Hund ist im Park, das Wetter ist gut.";
        eq(1, LearnPath.bestText(Arrays.asList(same, other), words, null, new int[]{1, 0}), "a level below: the other one");
        eq(0, LearnPath.bestText(Arrays.asList(same, other), words, null, new int[]{0, 0}), "both at the level: the first");
        eq(0, LearnPath.bestText(Arrays.asList(three, other), words, null, new int[]{2, 0}), "three of the words for one: the easier one");
        eq(0, LearnPath.below("B1", "B1"), "the own level");
        eq(2, LearnPath.below("A1", "B1"), "two under it");
        eq(0, LearnPath.below("B1", "A2"), "a harder one");
        eq(0, LearnPath.below("A1", ""), "no level known");
    }

    static void plurals() {
        String r = PluralDrill.addMissed("", "Haus");
        r = PluralDrill.addMissed(r, "Tisch");
        eq(Arrays.asList("Tisch", "Haus"), PluralDrill.missed(r), "newest first");
        r = PluralDrill.addMissed(r, "Haus");
        eq(Arrays.asList("Haus", "Tisch"), PluralDrill.missed(r), "again: first, once");
        r = PluralDrill.removeMissed(r, "Haus");
        eq(Collections.singletonList("Tisch"), PluralDrill.missed(r), "right at once: forgotten");
        String many = "";
        for (int i = 0; i < 40; i++) many = PluralDrill.addMissed(many, "N" + i);
        eq(PluralDrill.MISSED_MAX, PluralDrill.missed(many).size(), "at most so many");
        eq(Arrays.asList("Tisch", "Auto", "Haus"), PluralDrill.missedFirst(Collections.singletonList("Tisch"),
                Arrays.asList("Auto", "Tisch", "Haus")), "the missed first, each once");
        eq(0, PluralDrill.missed(null).size(), "nothing kept");
        eq("Tisch", PluralDrill.addMissed("Tisch", "a\tb"), "a noun with a tab is not kept");
    }
}
