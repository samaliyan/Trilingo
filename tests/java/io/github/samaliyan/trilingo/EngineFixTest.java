package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Small engine fixes of 1.76 (left over from the 1.74 review): the sentence check (sein in the perfect after a
 * wrong participle, weak masculine nouns), German verbs (imperative of -igen verbs, of genesen and gebären,
 * missing strong verbs, anerkannt back to anerkennen), English number words, Persian formal compound verbs. The
 * third review holds them to the checker before these fixes: nothing it found may be missed now.
 */
public class EngineFixTest {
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
        learnerCheck();
        germanVerbs();
        englishNumbers();
        persianCompounds();
        reviewOfFixes();
        secondReview();
        thirdReview();
        fourthReview();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ sentence check

    /** The sentence with every finding's first suggestion applied. */
    static String fixed(String s, LearnerCheck.Words w) {
        List<Exercises.Issue> is = new ArrayList<>(LearnerCheck.check(s, Lang.DE, w));
        is.sort((x, y) -> Integer.compare(y.offset, x.offset));
        String out = s;
        for (Exercises.Issue i : is) out = out.substring(0, i.offset) + i.replacements.get(0) + out.substring(i.offset + i.length);
        return out;
    }

    static void learnerCheck() throws IOException {
        LearnerCheck.Words w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        // a wrong participle of a verb with sein: the helping verb is fixed too (not "hat gekommen")
        String[][] fix = {
                {"Er hat gekommt.", "Er ist gekommen."},
                {"Ich habe nach Hause gegeht.", "Ich bin nach Hause gegangen."},
                {"Wir haben gestern gebleibt.", "Wir sind gestern geblieben."},
                {"Er ist gekommt.", "Er ist gekommen."},
                {"Ich habe ein Buch gelest.", "Ich habe ein Buch gelesen."},
                // weak masculine nouns (n-declension) take -(e)n outside the nominative singular
                {"Ich helfe dem Tourist.", "Ich helfe dem Touristen."},
                {"Ich spreche mit dem Tourist.", "Ich spreche mit dem Touristen."},
                {"Ich sehe den Tourist.", "Ich sehe den Touristen."},
                {"Ich gebe dem Student das Buch.", "Ich gebe dem Studenten das Buch."},
                {"Ich kenne der Kollege.", "Ich kenne den Kollegen."},
                {"Das Geschenk ist für den Junge.", "Das Geschenk ist für den Jungen."},
                {"Ich spreche mit die Touristen.", "Ich spreche mit den Touristen."},
        };
        for (String[] f : fix) eq(f[1], fixed(f[0], w), "fixed: " + f[0]);
        String[] right = {"Ich helfe dem Touristen.", "Ich helfe den Touristen.", "Der Tourist ist hier.",
                "Die Touristen sind hier.", "Ich spreche mit den Touristen.", "Ich sehe den Touristen.",
                "Ich sehe die Touristen.", "Der Kollege kommt.", "Ich helfe dem Mann.", "Ich wohne in dem Staat.",
                "Er ist gekommen.", "Er hat das Auto gefahren."};
        for (String r : right) eq(0, LearnerCheck.check(r, Lang.DE, w).size(), "right: " + r);
        List<Exercises.Issue> is = LearnerCheck.check("Ich helfe dem Tourist.", Lang.DE, w);
        eq(1, is.size(), "one finding for dem Tourist");
        ok(!is.isEmpty() && is.get(0).message.contains("Touristen") && is.get(0).persian.contains("Touristen"),
                "explained in English and Persian");
        eq("de-dative", is.isEmpty() ? null : LearnerCheck.lesson(is.get(0).rule), "weak nouns are in the dative lesson");
        is = LearnerCheck.check("Er hat gekommt.", Lang.DE, w);
        eq(2, is.size(), "helping verb and participle both marked");
    }

    // ------------------------------------------------------------------ German verbs

    static String tense(String inf, String tense, int person) {
        Conjugation c = Conjugation.of(Lang.DE, inf);
        if (c == null || c.tense(tense) == null) return null;
        return c.tense(tense).form(person);
    }

    static String info(String inf, String label) {
        Conjugation c = Conjugation.of(Lang.DE, inf);
        if (c == null) return null;
        for (Conjugation.Info i : c.info) if (i.label.equals(label)) return i.value;
        return null;
    }

    static void germanVerbs() {
        // the du-imperative of verbs in -igen and -ern keeps its e (Duden): entschuldige!, ändere!
        eq("entschuldige", tense("entschuldigen", "Imperative", 0), "entschuldigen imperative");
        eq("erledige", tense("erledigen", "Imperative", 0), "erledigen imperative");
        eq("beruhige dich", tense("sich beruhigen", "Imperative", 0), "sich beruhigen imperative");
        eq("wandere", tense("wandern", "Imperative", 0), "wandern imperative");
        eq("erinnere dich", tense("sich erinnern", "Imperative", 0), "sich erinnern imperative");
        // unchanged: -eigen verbs and plain stems
        eq("zeig", tense("zeigen", "Imperative", 0), "zeigen imperative unchanged");
        eq("steig", tense("steigen", "Imperative", 0), "steigen imperative unchanged");
        eq("sammle", tense("sammeln", "Imperative", 0), "sammeln imperative unchanged");

        // erschrecken (intransitive, the common use): erschrak, ist erschrocken, erschrick!
        eq("erschrickt", tense("erschrecken", "Present", 2), "er erschrickt");
        eq("erschrak", tense("erschrecken", "Simple past", 2), "er erschrak");
        eq("bin erschrocken", tense("erschrecken", "Perfect", 0), "ich bin erschrocken");
        eq("erschrick", tense("erschrecken", "Imperative", 0), "erschrick!");
        // other strong verbs that were conjugated as weak
        eq("schwang", tense("schwingen", "Simple past", 0), "schwingen past");
        eq("geschwungen", info("schwingen", "Participle"), "schwingen participle");
        eq("schwand", tense("schwinden", "Simple past", 0), "schwinden past");
        eq("verschlang", tense("verschlingen", "Simple past", 0), "verschlingen past");
        eq("schwillt an", tense("anschwellen", "Present", 2), "anschwellen present");
        eq("ist angeschwollen", tense("anschwellen", "Perfect", 2), "anschwellen perfect");
        eq("erlischt", tense("erlöschen", "Present", 2), "erlöschen present");
        eq("kniff", tense("kneifen", "Simple past", 0), "kneifen past");
        eq("drosch", tense("dreschen", "Simple past", 0), "dreschen past");
        eq("flicht", tense("flechten", "Present", 2), "flechten present");
        eq("focht an", tense("anfechten", "Simple past", 0), "anfechten past");
        // left weak where a strong past would take over another word: schalten is not of schelten
        eq("schalten", GermanVerbs.lemma("schaltet"), "schaltet → schalten");
        eq("entspannen", GermanVerbs.lemma("entspannt"), "entspannt → entspannen");
        // genesen and gebären: strong, with their own imperative (genese!, gebäre!)
        eq("genas", tense("genesen", "Simple past", 0), "genesen past");
        eq("bin genesen", tense("genesen", "Perfect", 0), "genesen with sein");
        eq("genese", tense("genesen", "Imperative", 0), "genese!");
        eq("gebar", tense("gebären", "Simple past", 2), "gebären past");
        eq("hat geboren", tense("gebären", "Perfect", 2), "gebären perfect");
        eq("gebärt", tense("gebären", "Present", 2), "sie gebärt");
        eq("gebäre", tense("gebären", "Imperative", 0), "gebäre!");

        // a separable and an inseparable prefix: anerkennen → erkennt an, anerkannt
        eq("anerkannt", info("anerkennen", "Participle"), "anerkennen participle");
        eq("erkennt an", tense("anerkennen", "Present", 2), "anerkennen present");
        eq("erkannte an", tense("anerkennen", "Simple past", 0), "anerkennen past");
        eq("haben", info("anerkennen", "Perfect with"), "anerkennen with haben");
        eq("anerkennen", GermanVerbs.lemma("anerkannt"), "anerkannt → anerkennen");
        eq("anerkennen", GermanVerbs.knownLemma("anerkannt"), "anerkannt is known");
        eq("zurückbekommen", GermanVerbs.lemma("zurückbekommen"), "zurückbekommen infinitive");
        eq("zurückbekommen", info("zurückbekommen", "Participle"), "zurückbekommen participle");
        eq("bekam zurück", tense("zurückbekommen", "Simple past", 0), "zurückbekommen past");
        eq("wiedererkannt", info("wiedererkennen", "Participle"), "wiedererkennen participle");
        eq("bin auferstanden", tense("auferstehen", "Perfect", 0), "auferstehen with sein");
        eq(null, GermanVerbs.knownLemma("einverstanden"), "einverstanden is no participle of a verb");
        // unchanged: single prefixes
        eq("angekommen", info("ankommen", "Participle"), "ankommen participle unchanged");
        eq("verstanden", info("verstehen", "Participle"), "verstehen participle unchanged");
        eq("annehmen", GermanVerbs.lemma("angenommen"), "angenommen unchanged");
    }

    // ------------------------------------------------------------------ English numbers

    static void englishNumbers() {
        // nonsense is no number
        String[] no = {"one two", "hundred hundred", "one one one", "five a", "million thousand", "twenty twenty",
                "ten one", "twenty ten", "zero one", "one zero", "and five", "five and", "a and a", "a five",
                "one hundred two hundred", "two thousand one thousand", "a", "and", "nineteen ninety", "thousand thousand"};
        for (String s : no) eq(-1L, Numbers.ofEnglish(s), "not a number: " + s);
        eq(-1L, Numbers.valueOf("one two"), "valueOf: not a number");
        // still read: every number as the app writes it, and the usual other ways
        for (long n = 0; n <= 2000; n++) eq(n, Numbers.ofEnglish(Numbers.words(n, Lang.EN)), "round trip " + n);
        for (long n : new long[]{10_000, 99_999, 100_001, 123_456, 1_000_000, 1_000_001, 12_345_678, 999_999_999})
            eq(n, Numbers.ofEnglish(Numbers.words(n, Lang.EN)), "round trip " + n);
        eq(100L, Numbers.ofEnglish("hundred"), "hundred");
        eq(1000L, Numbers.ofEnglish("thousand"), "thousand");
        eq(100L, Numbers.ofEnglish("a hundred"), "a hundred");
        eq(1000L, Numbers.ofEnglish("a thousand"), "a thousand");
        eq(105L, Numbers.ofEnglish("one hundred and five"), "with and");
        eq(1005L, Numbers.ofEnglish("one thousand and five"), "thousand and five");
        eq(21L, Numbers.ofEnglish("twenty one"), "twenty one");
        eq(1900L, Numbers.ofEnglish("nineteen hundred"), "nineteen hundred");
        eq(2_300_000L, Numbers.ofEnglish("two million three hundred thousand"), "millions");
        eq(100_000L, Numbers.ofEnglish("a hundred thousand"), "a hundred thousand");
    }

    // ------------------------------------------------------------------ Persian

    static void persianCompounds() {
        // گشتن and ساختن as the verb of a formal compound take no ب (تبدیل گردد, آزاد سازد); alone they do
        Conjugation c = Conjugation.of(Lang.FA, "تبدیل گشتن");
        eq("تبدیل گردد", c.tense("Subjunctive").form(2), "تبدیل گردد");
        eq("تبدیل گرد", c.tense("Imperative").form(0), "تبدیل گرد");
        c = Conjugation.of(Lang.FA, "آزاد ساختن");
        eq("آزاد سازد", c.tense("Subjunctive").form(2), "آزاد سازد");
        eq("آزاد سازید", c.tense("Imperative").form(1), "آزاد سازید");
        eq("بگردد", Conjugation.of(Lang.FA, "گشتن").tense("Subjunctive").form(2), "گشتن alone: بگردد");
        eq("بسازد", Conjugation.of(Lang.FA, "ساختن").tense("Subjunctive").form(2), "ساختن alone: بسازد");
        // as full verbs (search, wander, build) they keep ب
        eq("دنبال چیزی بگردد", Conjugation.of(Lang.FA, "دنبال چیزی گشتن").tense("Subjunctive").form(2), "دنبال چیزی بگردد");
        eq("ول بگردد", Conjugation.of(Lang.FA, "ول گشتن").tense("Subjunctive").form(2), "ول بگردد");
        eq("خانه بسازد", Conjugation.of(Lang.FA, "خانه ساختن").tense("Subjunctive").form(2), "خانه بسازد");
        eq("کار کند", Conjugation.of(Lang.FA, "کار کردن").tense("Subjunctive").form(2), "کار کند unchanged");
        eq("حرف بزند", Conjugation.of(Lang.FA, "حرف زدن").tense("Subjunctive").form(2), "حرف بزند unchanged");
        // the light forms through the conjugation itself, with words before the compound (به بخار, او را)
        c = Conjugation.of(Lang.FA, "به بخار تبدیل گشتن");
        eq("به بخار تبدیل گردد", c.tense("Subjunctive").form(2), "به بخار تبدیل گردد");
        eq("به بخار تبدیل گردم", c.tense("Subjunctive").form(0), "به بخار تبدیل گردم");
        c = Conjugation.of(Lang.FA, "او را آزاد ساختن");
        eq("او را آزاد سازد", c.tense("Subjunctive").form(2), "او را آزاد سازد");
        eq("او را آزاد ساز", c.tense("Imperative").form(0), "او را آزاد ساز");
    }

    // ------------------------------------------------------------------ review of these fixes

    /** Subjunctive (3rd person singular) and du-imperative of a Persian verb phrase. */
    static String fa(String inf) {
        Conjugation c = Conjugation.of(Lang.FA, inf);
        return c == null ? null : c.tense("Subjunctive").form(2) + " / " + c.tense("Imperative").form(0);
    }

    static void reviewOfFixes() throws IOException {
        LearnerCheck.Words w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        // der + the -(e)n form of a weak noun is the genitive plural (or a relative pronoun before a plural): right
        String[] right = {"Die Zahl der Studenten steigt.", "Die Koffer der Touristen sind schwer.",
                "Die Wünsche der Kunden sind wichtig.", "Einer der Studenten ist krank.", "Keiner der Kollegen kommt.",
                "Die Rechte der Menschen sind wichtig.", "Die Kinder der Nachbarn spielen.",
                "Ich kenne die Namen der Kollegen.", "Die Hälfte der Patienten ist geheilt.",
                "Die Rechte der jungen Studenten sind wichtig.", "Das ist der Lehrer, der Studenten unterrichtet.",
                "Das ist der Lehrer, der Kinder unterrichtet.",
                "Die Meinung unserer Kollegen ist wichtig.", "Die Arbeit der Polizisten ist schwer.",
                // compounds of der See are not weak nouns
                "Wir schwimmen in dem Stausee.", "Wir schwimmen im Baggersee.", "Ich wohne an dem Bergsee.",
                "Wir baden in dem Badesee.", "Ich sehe den Salzsee.", "Wir wohnen an dem Binnensee."};
        for (String r : right) eq("[]", String.valueOf(LearnerCheck.check(r, Lang.DE, w)), "right: " + r);
        eq("Die Kinder spielen.", fixed("Die Kinder spielt.", w), "plural subject agreement still checked");
        // still found: the weak noun's ending where the case is sure
        eq("Ich helfe dem Studenten.", fixed("Ich helfe dem Student.", w), "dem Student still fixed");
        eq("Ich sehe den Kollegen.", fixed("Ich sehe den Kollege.", w), "den Kollege still fixed");
        // weak-noun detection: no -see compound, no word of the noun list that is not one
        for (String n : new String[]{"Stausee", "Baggersee", "Bergsee", "Badesee", "Salzsee", "Binnensee", "Live",
                "Elbe", "Pinotage", "Spassbremse", "Spant", "Staat", "Professor"}) {
            Nouns.Info i = w.noun(n);
            eq(null, i == null ? null : GermanCase.weakForm(i), "not weak: " + n);
        }
        for (String n : new String[]{"Tourist", "Kollege", "Student", "Name", "Junge", "Biologe", "Kunde", "Nachbar"}) {
            Nouns.Info i = w.noun(n);
            ok(i != null && GermanCase.weakForm(i) != null, "weak: " + n);
        }

        // adjectives that look like a participle of a prefixed wissen: there is no bewissen or unterbewissen
        for (String a : new String[]{"bewusst", "unterbewusst", "unbewusst", "selbstbewusst"}) {
            eq(null, GermanVerbs.knownLemma(a), "no verb: " + a);
            eq(null, GermanVerbs.strongParticiple(a), "no participle: " + a);
        }
        eq("wissen", GermanVerbs.lemma("gewusst"), "gewusst → wissen");
        eq("bekennen", GermanVerbs.knownLemma("bekannt"), "bekannt: participle of bekennen");
        eq("verschwinden", GermanVerbs.knownLemma("verschwunden"), "verschwunden → verschwinden");
        eq("einschlafen", GermanVerbs.lemma("eingeschlafen"), "eingeschlafen unchanged");
        eq("[]", String.valueOf(LearnerCheck.check("Das ist mir bewusst.", Lang.DE, w)), "right: Das ist mir bewusst.");
        // ent- verbs of motion take sein
        eq("ist entschwunden", tense("entschwinden", "Perfect", 2), "entschwinden with sein");
        eq("ist verschwunden", tense("verschwinden", "Perfect", 2), "verschwinden with sein");
        eq("ist entsprungen", tense("entspringen", "Perfect", 2), "entspringen with sein");
        eq("ist entglitten", tense("entgleiten", "Perfect", 2), "entgleiten with sein");
        // umschlingen is inseparable: umschlang, umschlungen
        eq("umschlang", tense("umschlingen", "Simple past", 2), "umschlingen past");
        eq("umschlungen", info("umschlingen", "Participle"), "umschlingen participle");
        eq("umwarb", tense("umwerben", "Simple past", 2), "umwerben past");
        eq("umgezogen", info("umziehen", "Participle"), "umziehen still separable");

        // Persian گشتن / ساختن: the full verb (with ب) unless the word before forms a formal compound with it
        String[][] full = {
                {"اتاق را گشتن", "اتاق را بگردد / اتاق را بگرد"}, {"دنیا را گشتن", "دنیا را بگردد / دنیا را بگرد"},
                {"دنبالش گشتن", "دنبالش بگردد / دنبالش بگرد"}, {"خوب گشتن", "خوب بگردد / خوب بگرد"},
                {"بیشتر گشتن", "بیشتر بگردد / بیشتر بگرد"}, {"همه جا گشتن", "همه جا بگردد / همه جا بگرد"},
                {"در شهر گشتن", "در شهر بگردد / در شهر بگرد"}, {"جیب‌هایش را گشتن", "جیب‌هایش را بگردد / جیب‌هایش را بگرد"},
                {"با هم ساختن", "با هم بسازد / با هم بساز"}, {"با او ساختن", "با او بسازد / با او بساز"},
                {"سد ساختن", "سد بسازد / سد بساز"}, {"مدرسه ساختن", "مدرسه بسازد / مدرسه بساز"},
                {"کیک ساختن", "کیک بسازد / کیک بساز"}, {"ویدیو ساختن", "ویدیو بسازد / ویدیو بساز"},
                {"برنامه ساختن", "برنامه بسازد / برنامه بساز"}, {"آینده را ساختن", "آینده را بسازد / آینده را بساز"},
                {"یک خانه ساختن", "یک خانه بسازد / یک خانه بساز"}, {"گشتن", "بگردد / بگرد"}, {"ساختن", "بسازد / بساز"}};
        for (String[] f : full) eq(f[1], fa(f[0]), "full verb: " + f[0]);
        String[][] light = {
                {"تبدیل گشتن", "تبدیل گردد / تبدیل گرد"}, {"ناامید گشتن", "ناامید گردد / ناامید گرد"},
                {"پدیدار گشتن", "پدیدار گردد / پدیدار گرد"}, {"منحرف ساختن", "منحرف سازد / منحرف ساز"},
                {"آزاد ساختن", "آزاد سازد / آزاد ساز"}, {"روشن ساختن", "روشن سازد / روشن ساز"},
                {"ناپدید گشتن", "ناپدید گردد / ناپدید گرد"}, {"فراهم ساختن", "فراهم سازد / فراهم ساز"},
                {"مکشوف ساختن", "مکشوف سازد / مکشوف ساز"}, {"پیدا گشتن", "پیدا گردد / پیدا گرد"}};
        for (String[] f : light) eq(f[1], fa(f[0]), "formal compound: " + f[0]);
    }

    // ------------------------------------------------------------------ second review of these fixes

    static void secondReview() throws IOException {
        LearnerCheck.Words w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        // der / einer / meiner + the -(e)n form of a weak noun where something governs it: not a genitive plural
        String[][] fix = {
                {"Ich gehe mit der Kollegen.", "Ich gehe mit dem Kollegen."},
                {"Ich helfe der Studenten.", "Ich helfe dem Studenten."},
                {"Ich sehe der Studenten.", "Ich sehe den Studenten."},
                {"Ich gebe der Kunden das Buch.", "Ich gebe dem Kunden das Buch."},
                {"Ich kaufe das für der Kunden.", "Ich kaufe das für den Kunden."},
                {"Ich wohne bei der Nachbarn.", "Ich wohne bei dem Nachbarn."},
                {"Er spricht mit der Präsidenten.", "Er spricht mit dem Präsidenten."},
                {"Ich gehe mit einer Kollegen.", "Ich gehe mit einem Kollegen."},
                {"Ich spreche mit meiner Kollegen.", "Ich spreche mit meinem Kollegen."},
                {"Der Studenten ist krank.", "Der Student ist krank."},
                {"Der Kollegen kommt heute.", "Der Kollege kommt heute."},
                {"Ich glaube, die Kinder spielt.", "Ich glaube, die Kinder spielen."},
                {"Ich habe nach Hause gegangen.", "Ich bin nach Hause gegangen."},
                {"Ich habe nach Hause zurückgefahren.", "Ich bin nach Hause zurückgefahren."},
        };
        for (String[] f : fix) eq(f[1], fixed(f[0], w), "fixed: " + f[0]);
        String[] right = {"Die Zahl der Studenten steigt.", "Einer der Studenten ist krank.",
                "Wegen der Studenten bleiben wir zu Hause.", "Die Rechte der jungen Studenten sind wichtig.",
                "Das ist der Lehrer, der Studenten unterrichtet.", "Ich gebe die Bücher der Studenten zurück.",
                "Die Hilfe meiner Kollegen ist wichtig.", "Das Auto der Nachbarn ist neu.",
                "Ich spreche mit den Eltern der Studenten.", "Die Meinung der Kunden zählt.",
                // a feminine or plural relative pronoun after a comma
                "Ich kenne die Frau, die Kinder hat.", "Das ist die Lehrerin, die Studenten unterrichtet.",
                "Das ist die Frau, die Bücher schreibt.",
                // umfahren, umlaufen: separable (knock over) and inseparable (go round), both with haben
                "Der Fahrer hat ein Verkehrsschild umgefahren.", "Er hat das Schild umgefahren.",
                "Wir haben den Stau umfahren.", "Er hat die Vase umgelaufen.", "Wir haben den See umlaufen.",
                "Er hat das Auto zurückgefahren."};
        for (String r : right) eq("[]", String.valueOf(LearnerCheck.check(r, Lang.DE, w)), "right: " + r);

        // entwischen and entrinnen take sein; entrinnen is strong
        eq("ist entwischt", tense("entwischen", "Perfect", 2), "entwischen with sein");
        eq("entrann", tense("entrinnen", "Simple past", 2), "entrinnen past");
        eq("ist entronnen", tense("entrinnen", "Perfect", 2), "entrinnen perfect");
        // bewusst is an adjective: no verb guessed
        for (String a : new String[]{"bewusst", "unbewusst", "selbstbewusst", "unterbewusst"})
            eq(null, GermanVerbs.lemma(a), "lemma: " + a);
        eq("wissen", GermanVerbs.lemma("gewusst"), "gewusst still wissen");

        // Persian ساختن / گشتن after an adjective, participle or verbal noun: the formal compound, no ب
        String[] sakhtan = {"خارج", "وارد", "نابود", "ویران", "مطرح", "متحول", "آشنا", "محدود", "پنهان", "جدا", "همراه",
                "بیدار", "زنده", "غافل", "عملی", "آلوده", "مسدود", "ممنوع", "بی\u200cنیاز", "آزاد", "روشن", "آماده",
                "منتشر", "مکشوف", "بیجرات", "مجبور", "خوار", "برآورده", "مأیوس"};
        for (String x : sakhtan) {
            eq(x + " سازد / " + x + " ساز", fa(x + " ساختن"), "formal compound: " + x + " ساختن");
            eq("او را " + x + " سازد / او را " + x + " ساز", fa("او را " + x + " ساختن"), "with an object: " + x + " ساختن");
            eq(x + " می\u200cسازد", Conjugation.of(Lang.FA, x + " ساختن").tense("Present").form(2), "present: " + x + " ساختن");
        }
        String[] gashtan = {"نزدیک", "بیمار", "خسته", "کشته", "زنده", "غرق", "آغاز", "تمام", "ثبت", "اجرا", "تکرار",
                "منتشر", "مبتلا", "گرفتار", "روشن", "آماده", "عاشق", "ویران", "نابود", "پیروز", "مشغول", "وارد", "خارج",
                "جاری", "موفق", "پدید", "دور", "تبدیل", "ناامید", "پیدا"};
        for (String x : gashtan) {
            eq(x + " گردد / " + x + " گرد", fa(x + " گشتن"), "formal compound: " + x + " گشتن");
            eq(x + " می\u200cگردد", Conjugation.of(Lang.FA, x + " گشتن").tense("Present").form(2), "present: " + x + " گشتن");
        }
        eq("به خانه آماده گردد / به خانه آماده گرد", fa("به خانه آماده گشتن"), "a phrase with به before the compound");
        eq("خانه را آماده سازد / خانه را آماده ساز", fa("خانه را آماده ساختن"), "خانه را آماده سازد");
        // the full verb (build, make, get along; search, wander) keeps ب
        String[] full = {"ساختن", "گشتن", "اتاق را گشتن", "آینده را ساختن", "خانه را ساختن", "دنبال گشتن",
                "دنبالش گشتن", "دنبالم گشتن", "دنبال کسی گشتن", "دنبال چیزی گشتن", "به دنبال کار گشتن", "پی کار گشتن",
                "با هم ساختن", "با او ساختن", "با زندگی ساختن", "با دوستانش گشتن", "دور دنیا گشتن", "در بازار گشتن",
                "در شهر گشتن", "توی خیابان گشتن", "سد ساختن", "مدرسه ساختن", "خانه ساختن", "کیک ساختن", "ویدیو ساختن",
                "برنامه ساختن", "فیلم ساختن", "آهنگ ساختن", "پل ساختن", "یک خانه ساختن", "یک خانه\u200cی بزرگ ساختن",
                "خانه\u200cای ساختن", "چیزی ساختن", "خوب گشتن", "خوب ساختن", "بیشتر گشتن", "کمتر ساختن", "همه جا گشتن",
                "ول گشتن", "دوباره ساختن", "از نو ساختن", "خیلی گشتن", "حسابی گشتن"};
        for (String f : full) {
            Conjugation c = Conjugation.of(Lang.FA, f);
            String subj = c == null ? "" : c.tense("Subjunctive").form(2), imp = c == null ? "" : c.tense("Imperative").form(0);
            String verb = f.endsWith("ساختن") ? "بساز" : "بگرد";
            ok(subj.endsWith(" " + verb + "د") || subj.equals(verb + "د"), "full verb with ب: " + f + " → " + subj);
            ok(imp.endsWith(" " + verb) || imp.equals(verb), "full verb imperative with ب: " + f + " → " + imp);
        }
        // a preverb written apart is the last word before the verb: به خانه باز گردد
        eq("به خانه باز گردد / به خانه باز گرد", fa("به خانه باز گشتن"), "به خانه باز گردد");
        eq("باز گردد / باز گرد", fa("باز گشتن"), "باز گردد");
        eq("در بر دارد", Conjugation.of(Lang.FA, "در بر داشتن").tense("Present").form(2), "در بر داشتن unchanged");
        eq("به خانه باز گرداند / به خانه باز گردان", fa("به خانه باز گرداندن"), "به خانه باز گرداند");
        eq("در را باز بگذارد / در را باز بگذار", fa("در را باز گذاشتن"), "باز گذاشتن keeps ب");
    }

    // ------------------------------------------------------------------ third review: nothing lost against 1.75

    static void thirdReview() throws IOException {
        LearnerCheck.Words w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        // haben + the infinitive of a separable verb: still the participle, even where um, durch, über … can be
        // inseparable with another base (only the verbs that really are inseparable keep their infinitive); a verb
        // with sein gets its helping verb fixed too
        String[][] fix = {
                {"Ich habe das Buch durchlesen.", "Ich habe das Buch durchgelesen."},
                {"Ich habe es durchlesen.", "Ich habe es durchgelesen."},
                {"Ich habe umfallen.", "Ich bin umgefallen."},
                {"Ich habe die Prüfung durchfallen.", "Ich bin die Prüfung durchgefallen."},
                {"Ich habe unterkommen.", "Ich bin untergekommen."},
                {"Er hat sich umsehen.", "Er hat sich umgesehen."},
                {"Er hat das Glas umstoßen.", "Er hat das Glas umgestoßen."},
                {"Er hat die Seite umschlagen.", "Er hat die Seite umgeschlagen."},
                {"Ich habe die Koffer umladen.", "Ich habe die Koffer umgeladen."},
                {"Ich habe es umgraben.", "Ich habe es umgegraben."},
                {"Er hat die Nacht durchschlafen.", "Er hat die Nacht durchgeschlafen."},
                {"Er hat den Wagen durchwaschen.", "Er hat den Wagen durchgewaschen."},
                {"Er hat durchfahren.", "Er ist durchgefahren."},
                // sein: no accusative object right after the helping verb (a phrase with a preposition, a way or a
                // time, a dative pronoun, or a verb that takes no object)
                {"Ich habe in die Stadt zurückgefahren.", "Ich bin in die Stadt zurückgefahren."},
                {"Wir haben über die Brücke weitergefahren.", "Wir sind über die Brücke weitergefahren."},
                {"Er hat durch das Tor zurückgelaufen.", "Er ist durch das Tor zurückgelaufen."},
                {"Ich habe für die Prüfung weggefahren.", "Ich bin für die Prüfung weggefahren."},
                {"Wir haben den Weg zurückgelaufen.", "Wir sind den Weg zurückgelaufen."},
                {"Er hat den ganzen Weg zurückgefahren.", "Er ist den ganzen Weg zurückgefahren."},
                {"Er hat die Treppe hinuntergelaufen.", "Er ist die Treppe hinuntergelaufen."},
                {"Er hat den Weg weitergefahren.", "Er ist den Weg weitergefahren."},
                {"Wir haben das Wochenende weggefahren.", "Wir sind das Wochenende weggefahren."},
                {"Ich habe die ganze Nacht durchgefahren.", "Ich bin die ganze Nacht durchgefahren."},
                {"Ich habe die Stadt durchgefahren.", "Ich bin die Stadt durchgefahren."},
                {"Er hat uns entgegengefahren.", "Er ist uns entgegengefahren."},
                {"Sie hat euch nachgelaufen.", "Sie ist euch nachgelaufen."},
                {"Er hat mich davongelaufen.", "Er ist mich davongelaufen."},
                // a main clause after a comma: die … is its subject, not a relative pronoun
                {"Er kommt aus Berlin, die Kinder spielt im Park.", "Er kommt aus Berlin, die Kinder spielen im Park."},
                {"Ich habe Hunger, die Kinder hat auch Hunger.", "Ich habe Hunger, die Kinder haben auch Hunger."},
                {"Ich habe Zeit, die Kinder ist krank.", "Ich habe Zeit, die Kinder sind krank."},
                // der + a weak noun's -en form after a preposition or as an object: no genitive before a noun
                {"Ich habe mit der Kollegen Kaffee getrunken.", "Ich habe mit dem Kollegen Kaffee getrunken."},
                {"Ich danke unserer Kunden.", "Ich danke unserem Kunden."},
                {"Ich danke der Kollegen.", "Ich danke dem Kollegen."},
                {"Ich gebe der Kollegen Bücher.", "Ich gebe dem Kollegen Bücher."},
                // der with a plural before a verb in the singular: one or more, both offered (up to 2.07 only the verb
                // was changed, to "Der Kinder spielen", which is wrong too); Der + a weak noun's -en form is the
                // singular (Der Student), also after a quote or a comma
                {"Der Kinder spielt.", "Das Kind spielt."},
                {"Er sagt, der Kinder ist krank.", "Er sagt, das Kind ist krank."},
                {"Er sagt, der Studenten ist krank.", "Er sagt, der Student ist krank."},
                {"\"Der Studenten ist krank\", sagt er.", "\"Der Student ist krank\", sagt er."},
                {"Er kommt aus Berlin, die Kinder spielt und lacht.", "Er kommt aus Berlin, die Kinder spielen und lacht."},
        };
        for (String[] f : fix) eq(f[1], fixed(f[0], w), "fixed: " + f[0]);
        String[] right = {
                // inseparable verbs whose participle is the infinitive
                "Wir haben den Stau umfahren.", "Wir haben die Stadt umfahren.", "Er hat mir den Brief übergeben.",
                "Er hat den Fußgänger überfahren.", "Ich habe das Schild übersehen.", "Wir haben uns lange unterhalten.",
                "Er hat eine Nachricht hinterlassen.", "Ich habe ihm die Entscheidung überlassen.",
                "Die Bank wurde überfallen.", "Sie haben die Bank überfallen.", "Er hat die Aussage widerrufen.",
                "Er hat das Spiel übertragen.", "Wir haben den See umlaufen.", "Er hat die Ausbildung durchlaufen.",
                // compounds of fahren, laufen with an accusative object: haben
                "Er hat das Schild umgefahren.", "Er hat das Auto zurückgefahren.", "Ich habe dich heimgefahren.",
                "Er hat den Baum umgefahren.", "Er hat einen Radfahrer umgefahren.", "Er hat die Vase umgelaufen.",
                "Er hat den Wagen in die Garage zurückgefahren.", "Gestern hat er das Auto zurückgefahren.",
                "Er hat einen Fußgänger angefahren.", "Er hat das Auto weggefahren.",
                // relative clauses with the verb last
                "Ich kenne die Frau, die Kinder hat.", "Das ist die Lehrerin, die Studenten unterrichtet.",
                "Das ist die Frau, die Bücher schreibt.", "Das ist der Mann, der Kinder hat.",
                // a genitive before its noun at the start; gedenken takes the genitive
                "Mit der Studenten Hilfe schaffen wir das.", "Der Helden gedenkt das Volk.",
                "Ich danke unseren Kunden.", "Ich danke dir.", "Danke der Nachfrage.",
                // ablaufen: the way or the shoes are its object
                "Ich habe die Strecke abgelaufen.", "Ich habe die Schuhe abgelaufen.",
                // a relative clause going on after und
                "Ich kenne die Frau, die Kinder hat und in Berlin wohnt."};
        for (String r : right) eq("[]", String.valueOf(LearnerCheck.check(r, Lang.DE, w)), "right: " + r);

        // Persian ساختن / گشتن: the formal compound (no ب) only after a word of the list of compound words
        String[] compound = {"تبدیل", "آزاد", "منحرف", "ناامید", "پدیدار", "ناپدید", "پیدا", "باعث", "روشن", "فراهم",
                "وادار", "مکشوف", "بیجرات", "خارج", "وارد", "نابود", "ویران", "مطرح", "متحول", "آشنا", "محدود", "پنهان",
                "جدا", "همراه", "بیدار", "زنده", "غافل", "عملی", "آلوده", "مسدود", "ممنوع", "بی\u200cنیاز", "نزدیک",
                "بیمار", "خسته", "کشته", "غرق", "آغاز", "تمام", "ثبت", "اجرا", "تکرار", "منتشر", "مبتلا", "گرفتار",
                "آماده", "عاشق", "پیروز", "مشغول", "جاری", "موفق", "پدید", "مجبور", "خوار", "برآورده", "مأیوس", "مایوس",
                "بی\u200cجرات", "بی\u200cجرأت", "دور"};
        for (String x : compound) {
            eq(x + " سازد / " + x + " ساز", fa(x + " ساختن"), "formal compound: " + x + " ساختن");
            eq(x + " گردد / " + x + " گرد", fa(x + " گشتن"), "formal compound: " + x + " گشتن");
        }
        String[][] keep = {
                {"تبدیل گشتن", "تبدیل گردد / تبدیل گرد"}, {"آزاد ساختن", "آزاد سازد / آزاد ساز"},
                {"او را آزاد ساختن", "او را آزاد سازد / او را آزاد ساز"}, {"اتاق را گشتن", "اتاق را بگردد / اتاق را بگرد"},
                {"با هم ساختن", "با هم بسازد / با هم بساز"}, {"سد ساختن", "سد بسازد / سد بساز"},
                {"دنبالش گشتن", "دنبالش بگردد / دنبالش بگرد"}, {"به خانه باز گشتن", "به خانه باز گردد / به خانه باز گرد"},
                {"ول گشتن", "ول بگردد / ول بگرد"}, {"به بخار تبدیل گشتن", "به بخار تبدیل گردد / به بخار تبدیل گرد"}};
        for (String[] f : keep) eq(f[1], fa(f[0]), "kept: " + f[0]);
        // the full verb, with ب, everywhere else: things made, places searched, adverbs, phrases
        String[] full = {"لباس ساختن", "کفش ساختن", "دارو ساختن", "بمب ساختن", "ماکت ساختن", "جعبه ساختن",
                "قایق ساختن", "ظرف ساختن", "اسباب\u200cبازی ساختن", "وسایل ساختن", "مستند ساختن", "عکس ساختن",
                "چیزهای جدید ساختن", "برای بچه\u200cها اسباب\u200cبازی ساختن", "بازار گشتن", "پارک گشتن",
                "یک خانه بزرگ ساختن", "یه کیک خوشمزه ساختن", "چند خانه کوچک ساختن", "یک چیز جدید ساختن",
                "یک خندق عمیق ساختن", "در به در گشتن", "کوچه به کوچه گشتن", "هر روز گشتن", "با این وضع ساختن",
                "با وضع موجود ساختن", "زیر تخت گشتن", "پشت در گشتن", "کنار دریا گشتن", "اتاق را دقیق گشتن",
                "خانه را کامل گشتن", "کیفش را آرام گشتن", "یک\u200cجا ساختن", "یکجا ساختن", "در خارج گشتن",
                "دنبال کار آماده گشتن", "یک\u200cجا گشتن", "خانه\u200cها ساختن", "شهر را تنهایی گشتن"};
        for (String f : full) {
            String got = fa(f), verb = f.endsWith("ساختن") ? "بساز" : "بگرد";
            ok(got != null && got.contains(verb + "د / ") && got.endsWith(verb), "full verb with ب: " + f + " → " + got);
        }
    }

    /** The rules of the findings for the sentence, as a string ("[]" when it is right). */
    static String rules(String s, LearnerCheck.Words w) {
        List<String> out = new ArrayList<>();
        for (Exercises.Issue i : LearnerCheck.check(s, Lang.DE, w)) out.add(i.rule);
        return out.toString();
    }

    /**
     * The fourth review: the round-3 fixes went too far in places. Each finding here is held to the checker of
     * 1.75 (nothing it caught may be missed, nothing it let pass newly flagged), except the intended fixes.
     */
    static void fourthReview() throws IOException {
        LearnerCheck.Words w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        String[] wrong = {
                // two objects: der + a weak noun's -en form and a bare noun with nothing after it is the person
                "Ich gebe der Kollegen Bücher.",
                // after a preposition, before an object and a participle: dem Kollegen
                "Ich habe mit der Kollegen Kaffee getrunken.",
                // a main clause after the comma: the pronoun does not agree with the noun before it, or no clause
                // with a verb stands before the comma
                "Er kommt aus Berlin, die Kinder spielt.", "Es ist Sommer, die Kinder spielt.",
                "Heute ist Montag, die Kinder schläft.", "Wir sind im Park, die Kinder lacht.",
                "Er arbeitet im Büro, die Kollegen arbeitet.", "Am Montag, der Kinder kommt.",
                "Im Sommer, die Kinder spielt.", "Mama kocht Essen, die Kinder spielt.",
                "Nach der Schule, die Kinder spielt.",
                // the subject at the start of a sentence after a colon, a semicolon or an opening quote
                "Er sagt: Der Studenten ist krank.", "Er sagt: \"Der Studenten ist krank.\"",
                "Hinweis: Der Studenten kommt morgen.", "Er fragt; Der Studenten kommt.",
                "Er rief \"Der Studenten ist krank\".", "Und Der Studenten kommt.", "Der Studenten ist krank.",
                // an inseparable participle without an object: the separable verb's participle
                "Ich habe umlaufen.", "Er hat durchlaufen.",
                // a time in the accusative: the verb of motion keeps sein
                "Wir haben den Sommer weggefahren.", "Wir haben den Winter weggefahren.",
                "Wir haben den Urlaub weggefahren.", "Wir haben die Ferien weggefahren.",
                "Wir haben den Montag weggefahren.", "Wir haben den Herbst weggefahren.",
                "Wir haben den Frühling weggefahren.", "Wir haben den Abend weggefahren.",
                "Wir haben den Moment weggefahren."};
        for (String s : wrong) ok(!rules(s, w).equals("[]"), "flagged: " + s);
        eq("[TRILINGO_WEAK_NOUN]", rules("Er sagt: Der Studenten ist krank.", w), "subject after a colon");
        eq("[TRILINGO_WEAK_NOUN]", rules("Er rief \"Der Studenten ist krank\".", w), "subject after an opening quote");
        // umlaufen without object: the separable verb, with sein as for umfallen (Ich bin umgelaufen)
        eq("Ich bin umgelaufen.", fixed("Ich habe umlaufen.", w), "umlaufen without object");
        ok(rules("Er hat durchlaufen.", w).contains("TRILINGO_PERFECT_PARTICIPLE"), "durchlaufen without object");
        eq("[TRILINGO_PERFECT_SEIN]", rules("Wir haben den Sommer weggefahren.", w), "den Sommer: a time");
        String[] right = {
                // a genitive before its noun in the middle of the sentence
                "Ich sehe der Kollegen Auto.", "Er nimmt der Studenten Bücher.", "Ich lese der Studenten Arbeiten.",
                "Ich gebe der Studenten Eltern das Buch.", "Ich zeige der Kollegen Kinder den Park.",
                "Mit der Studenten Hilfe schaffen wir das.",
                // relative clauses: the pronoun agrees with the noun before the comma
                "Ich kenne die Frau, die Kinder hat.", "Das ist die Lehrerin, die Studenten unterrichtet.",
                "Das ist die Frau, die Bücher schreibt.", "Kennst du die Frau, die Kinder hat?",
                "Ich kenne die Frau, die Kinder hat und oft in Berlin wohnt.",
                "Das ist der Lehrer, der Studenten unterrichtet.", "Ich kenne die Frau, die Kinder liebt und kocht.",
                "Ich kenne die Frau, die Kinder hat und arbeitet.",
                // a genitive first in the sentence
                "Der Studenten Zahl wächst.", "Der Menschen Würde ist unantastbar.", "Der Kollegen Auto ist rot.",
                "Der Helden gedenkt das Volk.",
                // inseparable participles with an object
                "Ich habe das Haus umlaufen.", "Er hat die Stadt durchlaufen.", "Wir haben den Stau umfahren.",
                "Er hat das Kind übergeben.", "Wir sind den Sommer weggefahren.", "Wir haben das Auto weggefahren."};
        for (String r : right) eq("[]", rules(r, w), "right: " + r);

        // Persian: a listed adjective after a noun with the ezafe describes that noun: the full verb, with ب
        String[][] fa = {
                {"یک خانه\u200cی روشن ساختن", "یک خانه\u200cی روشن بسازد / یک خانه\u200cی روشن بساز"},
                {"خانه\u200cی روشن ساختن", "خانه\u200cی روشن بسازد / خانه\u200cی روشن بساز"},
                {"او را مجبور ساختن", "او را مجبور سازد / او را مجبور ساز"},
                {"کشتی را آماده ساختن", "کشتی را آماده سازد / کشتی را آماده ساز"}};
        for (String[] f : fa) eq(f[1], fa(f[0]), "Persian: " + f[0]);
    }
}
