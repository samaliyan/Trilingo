package io.github.samaliyan.trilingo;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Cases found by the live lookup audit (tools/audit), replayed with Google's recorded dj=1 answers: the source
 * language for a German learner, Persian of the wrong word kind, articles answered with garbage, nouns that
 * share a spelling with a verb form, and the meaning card's order. No network.
 */
public class LiveAuditTest {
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
    static Resolver r;
    static Engine eng;
    static CoreTest.Fake f;

    public static void main(String[] args) throws IOException {
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict enDict = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        r = new Resolver(en, de, nouns, enDict, deDict);
        source();
        resolver();
        parsing();
        pluralLevelAndFamily(nouns);
        Polish before = Engine.polish;
        Polish.persianWords = Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt"));
        Engine.polish = new Polish(enDict, deDict, en, de, nouns);
        f = new CoreTest.Fake();
        eng = new Engine(f);
        try {
            german();
            verbForms();
            morgen();
            english();
            audit3();
            audit4();
            audit5();
            // the recorded answers are for words the dictionaries did not have then
            Polish now = Engine.polish;
            Engine.polish = new Polish(without(Lang.EN, "hire", "relieved"),
                    without(Lang.DE, "Personalausweis", "Radfahren", "Lineal", "Bahnsteig"), en, de, nouns);
            audit6();
            bigList1();
            Engine.polish = now;
            pluralForms();
            unknownWords(en, de, nouns);
        } finally {
            eng.shutdown();
            Engine.polish = before;
        }
        card();
        cards();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Words both lists know were taken as English (war, Bank); a German learner means the German word. */
    static void source() {
        Lang was = r.learning;
        try {
            r.learning = Lang.DE;
            for (String w : new String[]{"war", "Bank", "Tor", "bald", "fast", "Gift", "also"})
                eq(Lang.DE, r.prepare(w, null, null).source, w + ": German for a German learner");
            ok(r.prepare("kind", null, null).source != Lang.DE, "kind in small letters is not the noun Kind");
            ok(r.prepare("the war", null, null).source != Lang.DE, "an English phrase stays English");
            eq(Lang.EN, r.prepare("war", Lang.EN, null).source, "a forced language wins");
            r.learning = Lang.EN;
            ok(r.prepare("war", null, null).source != Lang.DE, "war: not German for an English learner");
            ok(r.prepare("Bank", null, null).source != Lang.DE, "Bank: not German for an English learner");
            r.learning = null;
            ok(r.prepare("war", null, null).source != Lang.DE, "war: the service decides with no learning language");
        } finally {
            r.learning = was;
        }
    }

    static void resolver() {
        // a capitalized noun keeps its capital, so its card is the noun's (not schälen, weisen)
        for (String w : new String[]{"Schale", "Weise", "Schloss", "Decke", "Steuer"}) eq(w, r.germanCase(w), w + " stays a noun");
        eq(Arrays.asList("be"), r.bases("is", Lang.EN), "is → be (not bee)");
        ok(!r.bases("has", Lang.EN).contains("ha") && r.bases("has", Lang.EN).contains("have"), "has → have (not ha)");
        eq("verb", MeaningSource.coarse("auxiliary verb"), "an auxiliary is a verb");
        eq("pronoun", MeaningSource.coarse("Possessivpronomen"), "Possessivpronomen is a pronoun");
        eq("article", MeaningSource.coarse("determiner"), "a determiner is an article");
        eq("adverb", MeaningSource.coarse("Pronominaladverb"), "Pronominaladverb is an adverb");
        eq("noun", MeaningSource.coarse("Noun"), "noun");
        // base forms: does → do (not doe, a female deer), anderen → anderer (the dictionary's pronoun)
        eq(Arrays.asList("do"), r.bases("does", Lang.EN), "does → do");
        eq(Arrays.asList("go"), r.bases("went", Lang.EN), "went → go");
        ok(r.bases("anderen", Lang.DE).contains("anderer"), "anderen → anderer " + r.bases("anderen", Lang.DE));
        ok(r.bases("andere", Lang.DE).contains("anderer"), "andere → anderer");
        ok(r.bases("jeden", Lang.DE).contains("jeder"), "jeden → jeder");
        eq("do", EnglishVerbs.knownLemma("does"), "does: a form of do");
        eq(null, EnglishVerbs.knownLemma("do"), "do: no form");
        // the typed word's own entry: habe is not die Habe, selbst not das Selbst; oder is the entry Oder ("or")
        eq(null, r.deDict.own("habe", r.de), "habe: not the noun Habe");
        eq("selbst", r.deDict.own("selbst", r.de).word, "selbst: its own entry, not the noun Selbst");
        eq("pronoun", r.deDict.own("selbst", r.de).targets.get(Lang.EN).get(0).pos, "selbst: a pronoun");
        ok(r.deDict.own("oder", r.de) != null, "oder: the conjunction Oder");
        eq("Morgen", r.deDict.own("Morgen", r.de).word, "Morgen: the noun");
        eq("morgen", r.deDict.own("morgen", r.de).word, "morgen: the adverb");
        eq("Morgen", r.prepare("Morgen", null, null).text, "Morgen typed alone keeps its capital");
        // Persian Wiktionary headings that name no word kind are no kind
        eq("Meaning", Meaning.persianPos("عارفر"), "an unknown heading: no word kind");
        eq("Pronoun", Meaning.persianPos("ضمیر"), "ضمیر: pronoun");
    }

    /** Google's groups for a combining form (Hunde-) are not the word's; "Danke!" is the base "Danke". */
    static void parsing() throws IOException {
        String dict = "[{\"pos\":\"noun\",\"terms\":[\"dogs\"],\"base_form\":\"Hund\"},"
                + "{\"pos\":\"prefix\",\"terms\":[\"dog\",\"canine\"],\"base_form\":\"Hunde-\"}]";
        Services.Answer a = Services.parseGoogle(CoreTest.gObj("dogs", "de", dict, "\"de\""), Lang.EN);
        eq(1, a.result.senses.size(), "Hunde: the group of the combining form Hunde- is left out");
        eq("Hund", a.baseForm, "Hunde: base Hund");
        dict = "[{\"pos\":\"interjection\",\"terms\":[\"Thank you!\",\"Thanks!\"],\"base_form\":\"Danke!\"}]";
        a = Services.parseGoogle(CoreTest.gObj("thanks", "de", dict, "\"de\""), Lang.EN);
        eq("Danke", a.baseForm, "danke: base Danke, without !");
    }

    /** The dictionary without these entries. */
    static Dict without(Lang lang, String... words) throws IOException {
        StringBuilder b = new StringBuilder();
        for (String line : Files.readAllLines(Paths.get(A + "dict_" + lang.code + ".txt"))) {
            if (!Arrays.asList(words).contains(line.split("\t")[0])) b.append(line).append('\n');
        }
        return Dict.read(lang, new ByteArrayInputStream(b.toString().getBytes(StandardCharsets.UTF_8)));
    }

    static Lookup de(String q, String enAnswer, String faAnswer) throws Engine.Failure {
        f.answers.clear();
        f.answers.put("sl=de&tl=en", enAnswer);
        f.answers.put("sl=de&tl=fa", faAnswer);
        return eng.translate(q, Lang.DE, Services.GOOGLE, 1);
    }

    static Lookup en(String q, String faAnswer, String deAnswer) throws Engine.Failure {
        f.answers.clear();
        f.answers.put("sl=en&tl=fa", faAnswer);
        f.answers.put("sl=en&tl=de", deAnswer);
        return eng.translate(q, Lang.EN, Services.GOOGLE, 1);
    }

    static String g(String trans, String dict) {
        return CoreTest.gObj(trans, "de", dict, "\"de\"");
    }

    static List<String> kinds(Lookup.Result x) {
        List<String> k = new ArrayList<>();
        for (Lookup.Sense s : x.senses) k.add(s.pos);
        return k;
    }

    static void german() throws IOException {
        // sondern → "rather" (conjunction: but) and Persian بلکه; not the rare verb sondern (جدا کردن)
        Lookup l = de("sondern", g("rather", "[{\"pos\":\"conjunction\",\"terms\":[\"but\"],\"base_form\":\"sondern\"}]"), g("بلکه", null));
        eq("بلکه", l.result(Lang.FA).text, "sondern → بلکه");
        eq("conjunction", l.result(Lang.FA).senses.get(0).pos, "sondern: the conjunction first");

        // dem → "dem" / دم (garbage): the dictionary's article
        l = de("dem", g("dem", "[{\"pos\":\"pronoun\",\"terms\":[\"to that\",\"to him\",\"to that one\"],\"base_form\":\"dem\"}]"), g("دم", null));
        eq("the", l.result(Lang.EN).text, "dem → the");
        ok(l.result(Lang.FA).text.startsWith("حرف تعریف"), "dem → حرف تعریف …, not دم");
        ok(kinds(l.result(Lang.EN)).contains("pronoun"), "dem: the service's pronoun kept as another kind");
        l = de("des", g("des", null), g("des", null));
        eq("the", l.result(Lang.EN).text, "des → the");
        ok(l.result(Lang.FA).text.startsWith("حرف تعریف"), "des → حرف تعریف …");

        // habe → have, but Google's groups are the noun Habe (possessions): not the noun's meanings
        l = de("habe", g("have", "[{\"pos\":\"noun\",\"terms\":[\"possessions\",\"belongings\",\"goods\"],\"base_form\":\"Habe\"}]"), g("دارند", null));
        eq("have", l.result(Lang.EN).text, "habe → have");
        ok(!kinds(l.result(Lang.EN)).contains("noun"), "habe: no noun meanings (Habe)");
        eq("haben", l.baseForm, "habe: base haben");
        ok(!"دارایی".equals(l.result(Lang.FA).text), "habe: not دارایی (possessions)");
        // macht → "might" (the noun Macht): make / کردن
        l = de("macht", g("might", "[{\"pos\":\"noun\",\"terms\":[\"power\",\"force\",\"might\",\"strength\"],\"base_form\":\"Macht\"}]"),
                g("ممکن است", null));
        eq("make", l.result(Lang.EN).text, "macht → make, not might");
        eq("machen", l.baseForm, "macht: base machen");
        ok(!"قدرت".equals(l.result(Lang.FA).text) && !"ممکن است".equals(l.result(Lang.FA).text), "macht: not قدرت / ممکن است");
        // gute → good, Google's groups are the noun Güte
        l = de("gute", g("good", "[{\"pos\":\"noun\",\"terms\":[\"quality\",\"kindness\",\"goodness\"],\"base_form\":\"Güte\"}]"), g("خوب", null));
        eq("good", l.result(Lang.EN).text, "gute → good");
        ok(!kinds(l.result(Lang.EN)).contains("noun"), "gute: no noun meanings (Güte)");
        eq("gut", l.baseForm, "gute: base gut");

        // weißt → know, while Google's groups are weißen (to whiten)
        l = de("weißt", g("know", "[{\"pos\":\"verb\",\"terms\":[\"whiten\",\"bleach\"],\"base_form\":\"weißen\"}]"), g("دانستن", null));
        ok(!l.result(Lang.EN).senses.toString().contains("whiten") && !String.valueOf(kinds(l.result(Lang.EN))).isEmpty(),
                "weißt: not the meanings of weißen");
        for (Lookup.Sense s : l.result(Lang.EN).senses) ok(!s.terms.contains("whiten"), "weißt: no whiten");
        eq("wissen", l.baseForm, "weißt: base wissen");

        // einen → "a", Persian متحد کردن (the verb einen, "unite"): the article یک
        l = de("einen", g("a", "[{\"pos\":\"verb\",\"terms\":[\"unite\",\"unify\"],\"base_form\":\"einen\"}]"),
                g("متحد کردن", "[{\"pos\":\"verb\",\"terms\":[\"متحد کردن\"],\"base_form\":\"einen\"}]"));
        eq("یک", l.result(Lang.FA).text, "einen → یک, not متحد کردن");

        // Schloss → lock → "قفل کن" (an order): the noun قلعه, not the verb قفل کردن
        String schloss = "[{\"pos\":\"noun\",\"terms\":[\"castle\",\"lock\",\"palace\"],\"base_form\":\"Schloss\"}]";
        l = de("Schloss", g("lock", schloss), g("قفل کن", null));
        ok(!PersianVerbs.isVerbInfinitive(l.result(Lang.FA).text), "Schloss: a Persian noun, not قفل کردن (" + l.result(Lang.FA).text + ")");
        l = de("Schloss", g("lock", schloss), g("قفل کردن", null));
        ok(!PersianVerbs.isVerbInfinitive(l.result(Lang.FA).text), "Schloss: not the verb قفل کردن");
    }

    /** A German verb form answered in Persian with a conjugated form: the infinitive, the word kinds a verb's. */
    static void verbForms() throws IOException {
        String habe = "[{\"pos\":\"noun\",\"terms\":[\"possessions\",\"belongings\",\"goods\"],\"base_form\":\"Habe\"}]";
        Lookup l = de("habe", g("have", habe), g("دارند", null));
        eq("داشتن", l.result(Lang.FA).text, "habe → داشتن, not دارند (they have)");
        eq("verb", l.result(Lang.FA).senses.get(0).pos, "habe: Persian as a verb");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("دارند"), "habe: the service's دارند kept in the list");
        eq(Arrays.asList("Verb"), Senses.kinds(l, new java.util.HashSet<>(), new ArrayList<>(), false), "habe: the word kind is Verb, not Noun");
        l = de("hast", g("have", "[{\"pos\":\"verb\",\"terms\":[\"have\"],\"base_form\":\"haben\"}]"), g("دارند", null));
        eq("داشتن", l.result(Lang.FA).text, "hast → داشتن");
        // konnte: Google's base form is könnte (another form of können), its Persian the past توانست
        l = de("konnte", g("could", "[{\"pos\":\"auxiliary verb\",\"terms\":[\"could\",\"might\"],\"base_form\":\"könnte\"}]"),
                g("توانست", null));
        eq("können", l.baseForm, "konnte: base können, not könnte");
        eq("توانستن", l.result(Lang.FA).text, "konnte → توانستن");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("توانست"), "konnte: توانست kept in the list");
        // an English form (goes, is, went, said, was): the Persian form stays the main word, the infinitive listed
        String goes = "[{\"pos\":\"verb\",\"terms\":[\"go\",\"walk\"],\"base_form\":\"gehen\"}]";
        l = de("geht", g("goes", goes), g("می‌رود", null));
        eq("می‌رود", l.result(Lang.FA).text, "geht → goes · می‌رود");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("رفتن"), "geht: رفتن in the list");
        eq(Arrays.asList("Verb"), Senses.kinds(l, new java.util.HashSet<>(), new ArrayList<>(), false), "geht: the word kind is Verb");
        l = de("ging", g("went", goes), g("رفت", null));
        eq("رفت", l.result(Lang.FA).text, "ging → went · رفت");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("رفتن"), "ging: رفتن in the list");
        // a du-imperative keeps the order (geh → go · برو); gehst (du gehst) → go · رفتن
        l = de("geh", g("go", goes), g("برو", null));
        eq("برو", l.result(Lang.FA).text, "geh → برو");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("رفتن"), "geh: رفتن in the list");
        l = de("gehst", g("go", goes), g("برو", null));
        eq("رفتن", l.result(Lang.FA).text, "gehst → رفتن");
        l = de("komm", g("come", "[{\"pos\":\"verb\",\"terms\":[\"come\",\"get\"],\"base_form\":\"kommen\"}]"), g("بیا", null));
        eq("بیا", l.result(Lang.FA).text, "komm → بیا");
        // the service sometimes gives a shortened word, or the word itself: the dictionary's of the verb it is a form of
        String come = "[{\"pos\":\"verb\",\"terms\":[\"come\",\"get\"],\"base_form\":\"kommen\"}]";
        for (String en : new String[]{"comm.", "komm"}) for (String dict : new String[]{null, come}) {
            l = de("komm", g(en, dict), g("بیا", null));
            eq("come", l.result(Lang.EN).text, "komm → come, not " + en);
            eq("verb", l.result(Lang.EN).senses.get(0).pos, "komm: a verb");
            eq("بیا", l.result(Lang.FA).text, "komm → بیا beside " + en);
        }
        l = de("geh", g("geh", null), g("برو", null));
        eq("go", l.result(Lang.EN).text, "geh → go, not geh");
        eq("etc.", de("usw", g("etc.", null), g("و غیره", null)).result(Lang.EN).text, "usw → etc. stays");
        eq("Hotel", Text.clean(de("Hotel", g("Hotel", null), g("هتل", null)).result(Lang.EN).text).replace('h', 'H'), "Hotel stays hotel");
        l = de("sag", g("say", "[{\"pos\":\"verb\",\"terms\":[\"say\",\"tell\"],\"base_form\":\"sagen\"}]"), g("بگو", null));
        eq("بگو", l.result(Lang.FA).text, "sag → بگو");
        String be = "[{\"pos\":\"verb\",\"terms\":[\"be\",\"be present\"],\"base_form\":\"sein\"}]";
        l = de("ist", g("is", be), g("است", null));
        eq("است", l.result(Lang.FA).text, "ist → is · است");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("بودن"), "ist: بودن in the list");
        eq(Arrays.asList("Verb"), Senses.kinds(l, new java.util.HashSet<>(), new ArrayList<>(), false), "ist: the word kind is Verb");
        l = de("war", g("was", be), g("بود", null));
        eq("بود", l.result(Lang.FA).text, "war → was · بود");
        l = de("sagte", g("said", "[{\"pos\":\"verb\",\"terms\":[\"say\",\"tell\"],\"base_form\":\"sagen\"}]"), g("گفت", null));
        eq("گفت", l.result(Lang.FA).text, "sagte → said · گفت");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("گفتن"), "sagte: گفتن in the list");
        // an adjective (a participle) keeps its Persian
        l = de("gesprochen", g("spoken", "[{\"pos\":\"adjective\",\"terms\":[\"spoken\"],\"base_form\":\"gesprochen\"}]"),
                g("صحبت کرد", null));
        eq("صحبت کرد", l.result(Lang.FA).text, "gesprochen: an adjective's Persian is left");
        // a Persian infinitive without kinds for a verb: listed as a verb (umfahren → دور زدن)
        l = de("umfahren", g("bypass", "[{\"pos\":\"verb\",\"terms\":[\"drive around\",\"bypass\"],\"base_form\":\"umfahren\"}]"),
                g("دور زدن", null));
        eq("verb", l.result(Lang.FA).senses.isEmpty() ? null : l.result(Lang.FA).senses.get(0).pos, "umfahren: Persian listed as a verb");
        // wurde: Google's groups are würde's (would): the verb werden's, base werden; تبدیل شد → تبدیل شدن
        l = de("wurde", g("became", "[{\"pos\":\"auxiliary verb\",\"terms\":[\"would\"],\"base_form\":\"würde\"}]"), g("تبدیل شد", null));
        eq("werden", l.baseForm, "wurde: base werden");
        ok(!l.result(Lang.EN).senses.isEmpty() && l.result(Lang.EN).senses.get(0).terms.contains("become"), "wurde: werden's meanings, not would");
        eq("تبدیل شد", l.result(Lang.FA).text, "wurde → became · تبدیل شد");
        ok(l.result(Lang.FA).senses.get(0).terms.contains("تبدیل شدن"), "wurde: تبدیل شدن in the list");
        // gleiche → same: base gleich (the adjective), not gleichen, though "gleich!" is also its order
        l = de("gleiche", g("same", "[{\"pos\":\"adjective\",\"terms\":[\"equal\",\"same\"],\"base_form\":\"gleich\"}]"), g("همان", null));
        eq("gleich", l.baseForm, "gleiche: base gleich");
        // wissen → "knowledge" (das Wissen), listed as the verb: know
        l = de("wissen", g("knowledge", "[{\"pos\":\"verb\",\"terms\":[\"realize\"],\"base_form\":\"wissen\"}]"), g("دانستن", null));
        eq("know", l.result(Lang.EN).text, "wissen → know, not knowledge");
        // the future and a form with است are left (würde → خواهد شد; gegeben → داده شده است)
        eq(null, Polish.persianInfinitive("خواهد شد"), "خواهد شد: no infinitive");
        eq("انجام دادن", Polish.persianInfinitive("انجام می دهد"), "انجام می دهد → انجام دادن");
        eq("توانستن", Polish.persianInfinitive("می تواند"), "می تواند → توانستن");
        // oder: the dictionary's entry is written Oder; Persian یا gets its kind
        l = de("oder", g("or", "[{\"pos\":\"conjunction\",\"terms\":[\"or\"],\"base_form\":\"oder\"}]"), g("یا", null));
        eq("conjunction", l.result(Lang.FA).senses.isEmpty() ? null : l.result(Lang.FA).senses.get(0).pos, "oder: Persian یا as a conjunction");
    }

    /** der Morgen (morning) and morgen (tomorrow): each spelling its own meaning. */
    static void morgen() throws IOException {
        Lookup l = de("Morgen", g("tomorrow", "[{\"pos\":\"adverb\",\"terms\":[\"tomorrow\"],\"base_form\":\"morgen\"}]"), g("فردا", null));
        eq("morning", l.result(Lang.EN).text, "Morgen → morning");
        eq("صبح", l.result(Lang.FA).text, "Morgen → صبح");
        l = de("Morgen", g("tomorrow", "[{\"pos\":\"adverb\",\"terms\":[\"tomorrow\"]},{\"pos\":\"noun\",\"terms\":[\"morning\",\"morn\"]}]"),
                g("فردا", null));
        eq("morning", l.result(Lang.EN).text, "Morgen → morning, from the service's nouns");
        eq("noun", l.result(Lang.EN).senses.get(0).pos, "Morgen: the nouns first");
        l = de("morgen", g("morning", "[{\"pos\":\"adverb\",\"terms\":[\"tomorrow\"],\"base_form\":\"morgen\"}]"), g("فردا", null));
        eq("tomorrow", l.result(Lang.EN).text, "morgen → tomorrow, not morning");
        eq("فردا", l.result(Lang.FA).text, "morgen → فردا");
        // a capital at the start of a sentence is the small word: Unter → under
        l = de("Unter", g("under", "[{\"pos\":\"preposition\",\"terms\":[\"under\",\"below\"]}]"), g("زیر", null));
        eq("under", l.result(Lang.EN).text, "Unter → under (not the card)");
    }

    static void english() throws IOException {
        // is → Ist (the rare noun das Ist): ist
        Lookup l0 = en("is", CoreTest.gObj("است", "en", "[{\"pos\":\"verb\",\"terms\":[\"است، هست\"],\"base_form\":\"be\"}]", "\"en\""),
                CoreTest.gObj("Ist", "en", null, "\"en\""));
        eq("ist", l0.result(Lang.DE).text, "is → ist, in small letters");
        eq("است", l0.result(Lang.FA).text, "is → است (a form stays a form)");
        // be → sei (subjunctive): the infinitive sein
        l0 = en("be", CoreTest.gObj("بودن", "en", "[{\"pos\":\"verb\",\"terms\":[\"بودن\",\"شدن\"],\"base_form\":\"be\"}]", "\"en\""),
                CoreTest.gObj("sei", "en", "[{\"pos\":\"verb\",\"terms\":[\"sein\",\"liegen\",\"betragen\"],\"base_form\":\"be\"}]", "\"en\""));
        eq("sein", l0.result(Lang.DE).text, "be → sein, not sei");
        // can → dürfen · می تواند: können · توانستن
        l0 = en("can", CoreTest.gObj("می تواند", "en", "[{\"pos\":\"noun\",\"terms\":[\"قوطی\",\"حلبی\"],\"base_form\":\"can\"},"
                        + "{\"pos\":\"verb\",\"terms\":[\"قادر بودن\",\"توانایی داشتن\"],\"base_form\":\"can\"}]", "\"en\""),
                CoreTest.gObj("dürfen", "en", "[{\"pos\":\"verb\",\"terms\":[\"können\",\"dürfen\"],\"base_form\":\"can\"}]", "\"en\""));
        eq("können", l0.result(Lang.DE).text, "can → können, not dürfen");
        eq("توانستن", l0.result(Lang.FA).text, "can → توانستن, not می تواند");
        // does: Google's base form doe (a female deer): do
        l0 = en("does", CoreTest.gObj("می کند", "en", "[{\"pos\":\"noun\",\"terms\":[\"آهوی ماده\"],\"base_form\":\"doe\"}]", "\"en\""),
                CoreTest.gObj("tut", "en", null, "\"en\""));
        eq("do", l0.baseForm, "does: base do, not doe");
        // lie → Lüge, tear → Träne: the service chose the noun, kept (not liegen, reißen)
        l0 = en("lie", CoreTest.gObj("دروغ", "en", "[{\"pos\":\"noun\",\"terms\":[\"دروغ\"]},{\"pos\":\"verb\",\"terms\":[\"دروغ گفتن\",\"دراز کشیدن\"]}]", "\"en\""),
                CoreTest.gObj("Lüge", "en", "[{\"pos\":\"verb\",\"terms\":[\"liegen\",\"lügen\"]},{\"pos\":\"noun\",\"terms\":[\"Lüge\",\"Lage\"]}]", "\"en\""));
        eq("Lüge", l0.result(Lang.DE).text, "lie → Lüge stays");
        eq("دروغ", l0.result(Lang.FA).text, "lie → دروغ stays");
        // stand → Stand (the noun) keeps its capital, though "stand" is also a form of stehen
        l0 = en("stand", CoreTest.gObj("ایستادن", "en", null, "\"en\""),
                CoreTest.gObj("Stand", "en", "[{\"pos\":\"noun\",\"terms\":[\"Stand\",\"Ständer\"]},{\"pos\":\"verb\",\"terms\":[\"stehen\"]}]", "\"en\""));
        eq("stehen", l0.result(Lang.DE).text, "stand → stehen, a verb as ایستادن is");
        l0 = en("stand", CoreTest.gObj("جایگاه", "en", "[{\"pos\":\"noun\",\"terms\":[\"جایگاه\"]}]", "\"en\""),
                CoreTest.gObj("Stand", "en", "[{\"pos\":\"noun\",\"terms\":[\"Stand\",\"Ständer\"]},{\"pos\":\"verb\",\"terms\":[\"stehen\"]}]", "\"en\""));
        eq("Stand", l0.result(Lang.DE).text, "stand → Stand (both nouns) keeps its capital");
        // food → Essen keeps its capital (no verb)
        l0 = en("food", CoreTest.gObj("غذا", "en", null, "\"en\""), CoreTest.gObj("Essen", "en", null, "\"en\""));
        eq("Essen", l0.result(Lang.DE).text, "food → Essen");

        // please → لطفا, though Google lists it under verbs (to please = خوشحال کردن)
        Lookup l = en("please", CoreTest.gObj("لطفا", "en",
                "[{\"pos\":\"verb\",\"terms\":[\"لطفا\",\"خوشحال کردن\",\"دلپذیر کردن\"],\"base_form\":\"please\"}]", "\"en\""),
                CoreTest.gObj("Bitte", "en", null, "\"en\""));
        eq("لطفاً", l.result(Lang.FA).text, "please → لطفاً (as the dictionary writes it)");
        // turn on → روشن کن (an order): روشن کردن
        l = en("turn on", CoreTest.gObj("روشن کن", "en", null, "\"en\""), CoreTest.gObj("einschalten", "en", null, "\"en\""));
        eq("روشن کردن", l.result(Lang.FA).text, "turn on → روشن کردن");
    }

    /** A German Wiktionary page (API answer) with sections of the given kinds (Wortart), one meaning each. */
    /** Google's word list: kind, then its terms joined by "|", repeated; every group with the base form. */
    static String dj(String base, String... kindAndTerms) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i + 1 < kindAndTerms.length; i += 2) {
            if (i > 0) b.append(',');
            b.append("{\"pos\":").append(Json.quote(kindAndTerms[i])).append(",\"terms\":[");
            String[] t = kindAndTerms[i + 1].split("\\|");
            for (int j = 0; j < t.length; j++) b.append(j > 0 ? "," : "").append(Json.quote(t[j]));
            b.append("],\"base_form\":").append(Json.quote(base)).append('}');
        }
        return b.append(']').toString();
    }

    static String ge(String trans, String dict) {
        return CoreTest.gObj(trans, "en", dict, "\"en\"");
    }

    /** Stifte: the level and the word family of the noun Stift, not of the verb stiften (stifte C1). */
    static void pluralLevelAndFamily(Nouns nouns) throws IOException {
        Levels lv = Levels.read(new FileInputStream(A + "levels_de.txt"));
        eq(lv.of("Stift", Lang.DE, nouns), lv.of("Stifte", Lang.DE, nouns), "Stifte: the level of der Stift");
        ok(!"C1".equals(lv.of("Stifte", Lang.DE, nouns)), "Stifte: not C1 (the verb stiften)");
        eq("C1", lv.of("stifte", Lang.DE, nouns), "stifte (the verb form): its own level");
        eq(lv.of("fallen", Lang.DE, nouns), lv.of("Fallen", Lang.DE, nouns), "Fallen (also the infinitive): the verb's level");
        ok(WordFamily.roots("Heute", "heute", Arrays.asList("heute"), Lang.DE, nouns).contains("heute"),
                "Heute: a noun as it is, not a form: heute's family kept");
        List<String> roots = WordFamily.roots("Stifte", "Stift", Arrays.asList("stiften", "Stift"), Lang.DE, nouns);
        ok(roots.contains("Stift") && !roots.contains("stiften"), "Stifte: family of Stift, not stiften " + roots);
        roots = WordFamily.roots("stifte", "stiften", Arrays.asList("stiften"), Lang.DE, nouns);
        ok(roots.contains("stiften"), "stifte: family of stiften " + roots);
        roots = WordFamily.roots("Essen", "Essen", Arrays.asList("essen"), Lang.DE, nouns);
        ok(roots.contains("essen"), "Essen (also the infinitive essen): its verb stays " + roots);
    }

    /**
     * The screenshot: kumm came back as "cum" and تقدیر. A word nothing knows is not translated at all; the
     * words it may be are offered, and only a nearly certain typo is replaced.
     */
    static void unknownWords(Words en, Words de, Nouns nouns) throws IOException {
        WordCheck.Lists lists = new WordCheck.Lists() {
            public Words words(Lang l) { return l == Lang.EN ? en : l == Lang.DE ? de : null; }
            public Nouns nouns() { return nouns; }
            public Dict dict(Lang l) { return null; }
            public Resolver resolver() { return null; }
        };
        // whatever the service makes of them: a sound written in Persian letters, another word
        for (String[] c : new String[][]{{"kumm", "cum"}, {"Kumm", "Kumm"}, {"nain", "nain"}, {"hallu", "hallu"},
                {"dange", "danger"}, {"nich", "not"}, {"scheen", "shee"}, {"gehn", "go"}, {"vrim", "vrim"}})
            ok(WordCheck.notAWord(de(c[0], g(c[1], null), g("واژه", null)), null, lists), c[0] + ": not a word");
        ok(WordCheck.notAWord(de("isch", g("Ish", null), g("ایش", null)), null, lists), "isch: rare in the list and only sounded out");
        // the app looks up the noun with its capital (Isch): the word typed small counts
        Resolver.Prepared typed = r.prepare("isch", null, null);
        eq("Isch", typed.text, "isch: looked up as the noun");
        ok(WordCheck.notAWord(de(typed.text, g("Ish", null), g("ایش", null)), typed, lists), "isch typed small: not a word");
        // real words: known, a dictionary entry, a German noun the word list lacks, a made verb, a phrase, Persian
        for (String w : new String[]{"komm", "gut", "Haus", "because", "Kondor", "Kobalt", "Sandale", "anräumen"})
            ok(!WordCheck.notAWord(de(w, g("x", null), g("واژه", null)), null, lists), w + ": a word");
        // names are written as they sound, and are no guesses
        for (String w : new String[]{"Iran", "iran", "London", "Berlin", "Monday", "Mehdi", "Österreich"})
            ok(!WordCheck.notAWord(de(w, g(w, null), g("نام", null)), null, lists), w + ": a name");
        ok(!WordCheck.notAWord(de("kumm", g("come", dj("kumm", "verb", "come")), g("بیا", null)), null, lists),
                "a dictionary entry of the service: it knows the word");
        ok(!WordCheck.notAWord(de("ich kumm", g("I come", null), g("می‌آیم", null)), null, lists), "a phrase is translated as before");

        // a rare real word no list holds: the service explains it in its dictionary (dt=md)
        String explained = g("quoll", null).replaceFirst("\\{", "{\"definitions\":[{\"pos\":\"noun\",\"entry\":[{\"gloss\":\"x\"}]}],");
        Lookup quoll = de("quoll", explained, g("واژه", null));
        ok(quoll.defined(), "definitions: the word is explained");
        ok(!WordCheck.notAWord(quoll, null, lists), "an explained word is a word");
        ok(Lookup.fromJson(Json.parse(quoll.toJson())).defined(), "the mark is saved with the lookup");
        ok(!de("blorp", g("blorp", null), g("واژه", null)).defined(), "no definitions: not marked");
        // ... but not a vulgar guess (Google explains German "kumm" and translates it "cum")
        String junk = g("cum", null).replaceFirst("\\{", "{\"definitions\":[{\"pos\":\"noun\",\"entry\":[{\"gloss\":\"x\"}]}],");
        ok(WordCheck.notAWord(de("kumm", junk, g("تقدیر", null)), null, lists), "kumm explained but translated vulgar");
        // a rare noun the list holds, translated as itself: the explanation shows it is a word
        String rare = g("Quokka", null).replaceFirst("\\{", "{\"definitions\":[{\"pos\":\"noun\",\"entry\":[{\"gloss\":\"x\"}]}],");
        ok(!WordCheck.notAWord(de("quokka", rare, g("واژه", null)), null, lists), "quokka: a rare word, explained");
        for (String w : new String[]{"festivals", "leggings", "classrooms"})
            ok(!WordCheck.notAWord(de(w, g(w, null), g("واژه", null)), null, lists), w + ": a rare English word, echoed");

        eq("komm", WordCheck.near("kumm", null, "", lists).get(0).word, "kumm: komm offered first");
        boolean ich = false;
        for (Spelling.Candidate c : WordCheck.near("isch", null, "", lists)) ich |= c.word.equals("ich");
        ok(ich, "isch: ich offered, though Isch is listed");
        eq("danke", WordCheck.near("dange", null, "", lists).get(0).word, "dange: danke first (d/t, g/k)");
        ok(WordCheck.sure("kumm", WordCheck.near("kumm", null, "", lists), "") == null, "kumm: offered, not replaced");
        for (Spelling.Candidate c : WordCheck.near("kumm", null, "cum", lists))
            ok(!Spelling.rude(c.word), "no vulgar word offered: " + c.word);
        for (String[] c : new String[][]{{"Schmeterling", "Schmetterling"}, {"gutt", "gut"}, {"nain", "nein"}, {"shule", "schule"},
                {"arbait", "Arbeit"}, {"doitsch", "deutsch"}, {"fraitag", "Freitag"}, {"vasser", "Wasser"}, {"anzeihen", "anziehen"},
                {"tommorow", "tomorrow"}, {"becuase", "because"}, {"Wohnug", "Wohnung"}}) {
            String s = WordCheck.sure(c[0], WordCheck.near(c[0], null, "", lists), "");
            ok(s != null && s.equalsIgnoreCase(c[1]), c[0] + ": a clear typo, " + c[1] + " (" + s + ")");
        }
        for (String w : new String[]{"kumm", "nich", "buk", "hallu", "dange", "frow", "Mehdi"}) {
            String s = WordCheck.sure(w, WordCheck.near(w, null, "", lists), "");
            ok(s == null, w + ": more than one reading, nothing replaced (" + s + ")");
        }
        ok(WordCheck.sure("nich", WordCheck.near("nich", null, "nich", lists), "nich") == null,
                "the service repeating the word is no suggestion");
    }

    /** A noun's plural that is also a verb form (Stifte: die Stifte, ich stifte): typed with a capital, the noun. */
    static void pluralForms() throws IOException {
        // the screenshot: Persian came back as the verb stiften (باعث شدن), English as the plural pens
        String faDict = "[{\"pos\":\"verb\",\"terms\":[\"باعث شدن\",\"اهدا کردن\"],\"base_form\":\"stiften\"},"
                + "{\"pos\":\"noun\",\"terms\":[\"قلم ها\"],\"base_form\":\"stiften\"}]";
        Lookup l = de("Stifte", g("Pens", dj("stiften", "verb", "cause|donate|establish|found")), g("باعث شدن", faDict));
        Lookup.Result fa = l.result(Lang.FA);
        eq("قلم\u200cها", fa.text, "Stifte: the noun's plural (der Stift: قلم), not the verb باعث شدن");
        eq("noun", fa.senses.get(0).pos, "Stifte: the noun's meanings first " + kinds(fa));
        ok(fa.senses.get(0).terms.contains("قلم\u200cها"), "Stifte: Google's noun قلم‌ها kept, with a half space " + fa.senses.get(0).terms);
        eq("Stift", l.baseForm, "Stifte: base form Stift, not stiften");
        Lookup.Result en = l.result(Lang.EN);
        eq("noun", en.senses.get(0).pos, "Stifte: English pens is a noun " + kinds(en));
        eq("Noun", Senses.shownKind(l), "Stifte: the headline is a noun");
        // the other answer Google gives: خودکار (singular) → خودکار‌ها
        l = de("Stifte", g("Pens", dj("stiften", "verb", "cause|donate|establish|found")), g("خودکار", null));
        eq("خودکار\u200cها", l.result(Lang.FA).text, "Stifte: خودکار in the plural");
        eq("Noun", Senses.shownKind(l), "Stifte: Persian with no word groups takes the English word's kind");
        // in small letters it is the verb (ich stifte), left alone
        l = de("stifte", g("Pens", dj("stiften", "verb", "cause|donate|establish|found")), g("باعث شدن", faDict));
        eq("باعث شدن", l.result(Lang.FA).text, "stifte: the verb stays");
        // a plural whose Persian is another word (جداول, tables of data): the dictionary's میز, in the plural
        l = de("Tische", g("tables", dj("Tisch", "noun", "table|desk|bench")), g("جداول", null));
        eq("میز\u200cها", l.result(Lang.FA).text, "Tische → میز‌ها, not جداول");
        // a plural said as a verb (Rufe → فریاد می زند, "shouts"): the noun inside it
        l = de("Rufe", g("shouts", dj("Ruf", "noun", "call|reputation|shout|cry")), g("فریاد می زند", null));
        eq("فریاد\u200cها", l.result(Lang.FA).text, "Rufe → فریاد‌ها, not شهرت‌ها");
        // an English plural that is not the entry's first meaning keeps Google's Persian
        l = de("Frauen", g("women", dj("Frau", "noun", "woman|wife|Mrs.")), g("زنان", null));
        eq("زنان", l.result(Lang.FA).text, "Frauen: زنان stays");
        // a Persian plural of the entry's word, in any form, stays (افراد of فرد, کلمات of کلمه, اهداف of هدف)
        l = de("Personen", g("persons", dj("Person", "noun", "person|individual")), g("افراد", null));
        eq("افراد", l.result(Lang.FA).text, "Personen: افراد stays (not شخص‌ها)");
        l = de("Ziele", g("goals", dj("Ziel", "noun", "goal|aim")), g("اهداف", null));
        eq("اهداف", l.result(Lang.FA).text, "Ziele: اهداف stays");
        // the English plural of a word's other meaning (springs: water springs) → the entry's word
        l = de("Frühlinge", g("springs", dj("Frühling", "noun", "spring|springtime")), g("چشمه ها", null));
        eq("بهار\u200cها", l.result(Lang.FA).text, "Frühlinge → بهار‌ها, not چشمه‌ها (water springs)");
        for (String[] c : new String[][]{{"اهداف", "هدف"}, {"دفاتر", "دفتر"}, {"حقایق", "حقیقت"}, {"کلمات", "کلمه"},
                {"برادران", "برادر"}, {"پرندگان", "پرنده"}, {"مزارع", "مزرعه"}, {"مشاغل", "شغل"}, {"رویاها", "رؤیا"},
                {"امضاها", "امضاء"}, {"قلم‌ها", "قلم"}, {"افراد", "فرد"}})
            ok(Polish.pluralOfListed(c[0], Arrays.asList(c[1])), c[0] + " is a plural of " + c[1]);
        for (String[] c : new String[][]{{"جداول", "میز"}, {"چشمه ها", "بهار"}, {"افراد", "شخص"}, {"عوامل", "مأمور"}})
            ok(!Polish.pluralOfListed(c[0], Arrays.asList(c[1])), c[0] + " is not a plural of " + c[1]);
        // a Persian word that is a plural already stays as it is (not اطلاعات‌ها)
        for (String[] c : new String[][]{{"Informationen", "information", "اطلاعات"}, {"Bedingungen", "conditions", "شرایط"},
                {"Vorschriften", "regulations", "مقررات"}, {"Zeiten", "times", "اوقات"}}) {
            l = de(c[0], g(c[1], null), g(c[2], null));
            eq(c[2], l.result(Lang.FA).text, c[0] + ": " + c[2] + " is a plural already");
        }
        ok(Polish.pluralOfListed("اوقات", Arrays.asList("وقت")), "اوقات is a plural of وقت");
        ok(Polish.pluralWord("اطلاعات") && Polish.pluralWord("قلم\u200cها") && !Polish.pluralWord("ساعت"), "plurals as they are");
        // a noun itself, not a form of one: its Persian infinitive names the act (der Lauf: دویدن), its base form stays
        l = de("Lauf", g("Run", dj("Lauf", "noun", "run|course")), g("دویدن", null));
        eq("دویدن", l.result(Lang.FA).text, "Lauf: دویدن stays");
        l = de("Gang", g("Gait", dj("Gang", "noun", "gait|corridor")), g("راه رفتن", null));
        eq("راه رفتن", l.result(Lang.FA).text, "Gang: راه رفتن stays");
        l = de("Heute", g("Today", dj("heute", "adverb", "today")), g("امروز", null));
        eq("heute", l.baseForm, "Heute (at the start of a sentence): base form heute, not the noun das Heute");
        // a noun's form whose Persian stays a verb (no Persian noun for it): the answer stays the verb's, all of it
        l = de("Küsse", g("kiss", dj("küssen", "verb", "kiss")), g("می بوسم", null));
        ok(!"Kuss".equals(l.baseForm), "Küsse with a Persian verb: no noun base form over it, " + l.baseForm);
        eq(Senses.shownKind(l), "Verb", "Küsse with a Persian verb: the headline is the verb's");
        // the half space of plurals
        eq("قلم\u200cها", Polish.halfSpace("قلم ها"), "قلم ها → half space");
        eq("سلام، ها", Polish.halfSpace("سلام، ها"), "no half space after a comma");
        eq("۲ ها", Polish.halfSpace("۲ ها"), "no half space after a digit");
        eq("کتاب\u200cهای من", Polish.halfSpace("کتاب های من"), "کتاب های → half space");
        eq("بچه\u200cها", Polish.halfSpace("بچه\u200cها"), "a half space stays");
        eq("هاله", Polish.halfSpace("هاله"), "a word starting with ها is not a plural ending");
        eq("آب هاله", Polish.halfSpace("آب هاله"), "a word after a space starting with ها stays a word");
    }

    /** Answers recorded by the second live audit (718 new words), replayed. */
    static void audit3() throws IOException {
        // a German verb form whose Persian went through a wrong English sense: the dictionary's verb, in the same form
        Lookup l = de("liegt", g("lies", dj("liegen", "verb", "lie|be|be located|stand")), g("دروغ می گوید", null));
        eq("قرار دارد", l.result(Lang.FA).text, "liegt: lies → قرار دارد, not دروغ می گوید (tells a lie)");
        // a weather verb whose Persian came back as the noun (schneien → برف "snow"): the dictionary's verb
        l = de("schneien", g("snow", dj("schneien", "verb", "snow")), g("برف", null));
        eq("برف آمدن", l.result(Lang.FA).text, "schneien → برف آمدن, not برف (the noun)");
        l = de("schneit", g("snows", dj("schneien", "verb", "snow")), g("برف می بارد", null));
        eq("برف می‌بارد", l.result(Lang.FA).text, "schneit: a fitting verb form stays");
        l = de("regnen", g("rain", dj("regnen", "verb", "rain")), g("باران", null));
        eq("باران آمدن", l.result(Lang.FA).text, "regnen → باران آمدن, not باران");
        // the same for any verb the built-in dictionary lacks: the English dictionary's Persian verb (smell → بو کردن)
        l = de("riechen", g("smell", dj("riechen", "verb", "smell|stink")), g("بو", null));
        eq("بو کردن", l.result(Lang.FA).text, "riechen → بو کردن, not بو (the noun)");
        eq("verb", kinds(l.result(Lang.FA)).get(0), "riechen: listed as a verb");
        // the service's own Persian verb first when it lists one
        l = de("riechen", g("smell", dj("riechen", "verb", "smell")), g("بو", dj("riechen", "verb", "بو کردن|بوییدن", "noun", "بو")));
        eq("بو کردن", l.result(Lang.FA).text, "riechen → the service's verb بو کردن");
        // a Persian verb stays (warnen → هشدار دادن); a noun typed with a small letter that is a noun too stays
        l = de("warnen", g("warn", dj("warnen", "verb", "warn")), g("هشدار دادن", null));
        eq("هشدار دادن", l.result(Lang.FA).text, "warnen: a Persian verb stays");
        // a conjugated Persian answer for a German infinitive: the infinitive (warnen → هشدار دهد: هشدار دادن)
        l = de("warnen", g("warn", dj("warnen", "verb", "warn")), g("هشدار دهد", null));
        eq("هشدار دادن", l.result(Lang.FA).text, "warnen: هشدار دهد → هشدار دادن");
        l = de("stammen", g("originate", dj("stammen", "verb", "originate|come from")), g("سرچشمه می گیرند", null));
        eq("سرچشمه گرفتن", l.result(Lang.FA).text, "stammen: سرچشمه می گیرند → سرچشمه گرفتن");
        // English: a verb answered in Persian with the noun (sneeze → "niesen" · عطسه): the verb
        l = en("sneeze", ge("عطسه", null), ge("niesen", dj("niesen", "verb", "sneeze")));
        eq("عطسه کردن", l.result(Lang.FA).text, "sneeze → عطسه کردن, not عطسه");
        // a noun and a verb answered as one kind in Persian, the other in German: both of the dictionary's kind
        l = en("hop", ge("رازک", dj("hop", "noun", "رازک|آبجو", "verb", "لی لی کردن|جست وخیز کوچک کردن")),
                ge("hüpfen", dj("hop", "verb", "hüpfen", "noun", "Hopfen")));
        eq("لی لی کردن", l.result(Lang.FA).text, "hop → لی لی کردن as hüpfen, not رازک, the plant");
        eq("hüpfen", l.result(Lang.DE).text, "hop → hüpfen stays");
        l = en("climb", ge("بالا رفتن", dj("climb", "verb", "بالا رفتن|صعود کردن")),
                ge("Aufstieg", dj("climb", "noun", "Aufstieg|Anstieg", "verb", "klettern|steigen")));
        eq("steigen", l.result(Lang.DE).text, "climb → steigen as بالا رفتن, not Aufstieg");
        eq("verb", kinds(l.result(Lang.DE)).get(0), "climb: German verb first");
        // the Persian to the dictionary's word of that kind, not the service's first (skate: ادم پست, a bad man)
        l = en("skate", ge("اسکیت بازی کردن", dj("skate", "verb", "اسکیت بازی کردن", "noun", "ادم پست|کفش یخ بازی")),
                ge("Schlittschuh", dj("skate", "noun", "Rochen|Schlittschuh", "verb", "Schlittschuh laufen")));
        eq("کفش اسکیت", l.result(Lang.FA).text, "skate → the dictionary's noun, not ادم پست");
        // the same kind already: nothing changes
        l = en("snow", ge("برف", dj("snow", "noun", "برف", "verb", "برف آمدن")), ge("Schnee", dj("snow", "noun", "Schnee", "verb", "schneien")));
        eq("Schnee", l.result(Lang.DE).text, "snow → Schnee stays");
        eq("برف", l.result(Lang.FA).text, "snow → برف stays (both nouns)");
        // a word whose dictionary meaning is a noun first keeps the noun (snow → "Schnee" · برف)
        l = en("snow", ge("برف", null), ge("Schnee", dj("Schnee", "noun", "snow")));
        eq("برف", l.result(Lang.FA).text, "snow → برف stays");
        // neither dictionary has the verb: one more request, "to hiss" into Persian, gives it (zischen → هیس کردن)
        f.answers.clear();
        f.answers.put("sl=de&tl=en", g("hiss", dj("zischen", "verb", "hiss|sizzle")));
        f.answers.put("sl=de&tl=fa", g("هیس", null));
        f.answers.put("sl=en&tl=fa", ge("هیس کردن", null));
        l = eng.translate("zischen", Lang.DE, Services.GOOGLE, 1);
        eq("هیس کردن", l.result(Lang.FA).text, "zischen → هیس کردن (asked again with to hiss)");
        eq("verb", kinds(l.result(Lang.FA)).get(0), "zischen: a verb");
        // "to hiss" read word for word: به هیس کردن, the به of "to" left out
        f.answers.put("sl=en&tl=fa", ge("به هیس کردن", null));
        l = eng.translate("zischen", Lang.DE, Services.GOOGLE, 1);
        eq("هیس کردن", l.result(Lang.FA).text, "zischen → هیس کردن, not به هیس کردن");
        // the verb from the answer's verb list when its main word is no verb
        f.answers.put("sl=en&tl=fa", ge("اتلاف", dj("waste", "noun", "اتلاف|زباله", "verb", "هدر دادن|تلف کردن")));
        f.answers.put("sl=de&tl=en", g("waste", dj("vergeuden", "verb", "waste|squander")));
        f.answers.put("sl=de&tl=fa", g("زباله", null));
        l = eng.translate("vergeuden", Lang.DE, Services.GOOGLE, 1);
        eq("هدر دادن", l.result(Lang.FA).text, "vergeuden → هدر دادن, not زباله");
        // no verb in the second answer either: the lookup stays
        f.answers.put("sl=en&tl=fa", ge("همسایه", null));
        f.answers.put("sl=de&tl=en", g("neigh", dj("wiehern", "verb", "neigh|whinny")));
        f.answers.put("sl=de&tl=fa", g("همسایه", null));
        l = eng.translate("wiehern", Lang.DE, Services.GOOGLE, 1);
        eq("همسایه", l.result(Lang.FA).text, "wiehern: no verb found, unchanged");
        // an adjective given a Persian verb (dicht → "close" · بستن): the dictionary's adjective
        l = de("dicht", g("close", dj("dicht", "adjective", "close|tight|dense")), g("بستن", dj("dicht", "adjective", "متراکم|انبوه")));
        eq("متراکم", l.result(Lang.FA).text, "dicht → متراکم, not بستن (to close)");
        l = de("Ritt", g("ride", dj("Ritt", "noun", "ride")), g("راندن", null));
        eq("سواری", l.result(Lang.FA).text, "Ritt → سواری, not راندن");
        l = de("nennt", g("calls", dj("nennen", "verb", "call|name|mention")), g("تماس می گیرد", null));
        eq("می‌نامد", l.result(Lang.FA).text, "nennt → می‌نامد, not تماس می گیرد (phones)");
        l = de("funktioniert", g("functions", dj("funktionieren", "verb", "function|work|operate")), g("توابع", null));
        eq("کار می‌کند", l.result(Lang.FA).text, "funktioniert → کار می‌کند, not توابع (functions, the noun)");
        // English of the wrong tense or kind: the dictionary's verb (sage → say, not saw; fragen → ask)
        l = de("sage", g("saw", dj("sagen", "verb", "say|tell")), g("دید", null));
        eq("say", l.result(Lang.EN).text, "sage → say, not saw");
        eq("گفتن", l.result(Lang.FA).text, "sage → گفتن, not دید");
        l = de("fragen", g("questions", dj("fragen", "verb", "ask|question")), g("پرسیدن", dj("fragen", "verb", "پرسیدن|سؤال کردن")));
        eq("ask", l.result(Lang.EN).text, "fragen → ask, not questions");
        // a Persian form of the wrong person: the infinitive (درک کنند "they understand" → درک کردن)
        l = de("verstehe", g("understand", dj("verstehen", "verb", "understand|know|see")), g("درک کنند", null));
        eq("درک کردن", l.result(Lang.FA).text, "verstehe → درک کردن");
        // the half word می (darfst): the dictionary's verb
        l = de("darfst", g("may", null), g("می", null));
        eq("اجازه داشتن", l.result(Lang.FA).text, "darfst → اجازه داشتن, not می");
        // gestanden "confessed" (from gestehen) keeps its Persian; sollte keeps باید; danke keeps ممنون
        l = de("gestanden", g("confessed", dj("stehen", "verb", "stand|suit")), g("اعتراف کرد", null));
        eq("اعتراف کرد", l.result(Lang.FA).text, "gestanden: confessed → اعتراف کرد stays");
        l = de("sollte", g("should", dj("sollte", "auxiliary verb", "should")), g("باید", null));
        eq("باید", l.result(Lang.FA).text, "sollte → باید stays");
        l = de("danke", g("thanks", dj("Danke!", "interjection", "Thank you!|Thanks!")), g("ممنون", dj("Danke!", "particle", "ممنون|مرسی")));
        eq("ممنون", l.result(Lang.FA).text, "danke → ممنون stays");
        // the dictionary's spelling of the same word
        l = de("wirklich", g("really", dj("wirklich", "adverb", "really|truly", "adjective", "real|true")),
                g("واقعا", dj("wirklich", "adverb", "واقعاً", "adjective", "واقعی")));
        eq("واقعاً", l.result(Lang.FA).text, "wirklich → واقعاً");

        // English: may → Mai (the month): the verb können
        l = en("may", ge("امکان داشتن", dj("may", "verb", "میتوان|امکان داشتن|توانایی داشتن")),
                ge("Mai", dj("may", "auxiliary verb", "können|dürfen|mögen")));
        eq("können", l.result(Lang.DE).text, "may → können, not Mai");
        // today → Heute (the noun): heute
        l = en("today", ge("امروز", dj("today", "noun", "امروز")), ge("Heute", dj("today", "adverb", "heute|heutzutage", "noun", "Heute|Gegenwart")));
        eq("heute", l.result(Lang.DE).text, "today → heute");
        // please stays bitte (its German verbs are "to please"), written as the dictionary has it
        l = en("please", ge("لطفا", dj("please", "verb", "لطفا|خوشحال کردن", "adverb", "خواهشمند است")),
                ge("Bitte", dj("please", "verb", "gefallen|erfreuen")));
        eq("bitte", l.result(Lang.DE).text, "please → bitte stays");
        // a gloss ("past of to come") is no translation
        l = en("came", ge("گذشته فعل امدن", dj("come", "verb", "امد|گذشته فعل امدن", "noun", "بتونه سربی")),
                ge("kam", dj("come", "verb", "kommen|stammen")));
        eq("آمد", l.result(Lang.FA).text, "came → آمد (the madda put back), not the gloss گذشته فعل امدن");
        eq("آمد", Polish.madda("امد"), "امد → آمد");
        eq("اسب", Polish.madda("اسب"), "a word known with ا keeps it");
        eq("آخر هفته", Polish.madda("اخر هفته"), "each word of a phrase");
        // a word of another kind than the dictionary's: miss → خانم (Miss), must → باده (wine)
        l = en("miss", ge("خانم", dj("miss", "noun", "دوشیزه|خطا", "verb", "از دست دادن|گم کردن")),
                ge("vermissen", dj("miss", "noun", "Fräulein", "verb", "verpassen|vermissen")));
        eq("دلتنگ شدن", l.result(Lang.FA).text, "miss → vermissen · دلتنگ شدن, one sense, not خانم");
        l = en("must", ge("باده", dj("must", "verb", "باید|بایست|لابد شدن", "adjective", "فرض", "noun", "باده|پوراب")),
                ge("muss", dj("must", "noun", "Muss|Most", "auxiliary verb", "müssen|sollen")));
        eq("باید", l.result(Lang.FA).text, "must → باید, not باده (wine) nor لابد شدن");
        l = en("already", ge("در حال حاضر", dj("already", "adverb", "قبلا|پیش از این")), ge("bereits", dj("already", "adverb", "bereits|schon")));
        ok(l.result(Lang.FA).text.startsWith("قبل"), "already → قبلاً, not در حال حاضر (at present): " + l.result(Lang.FA).text);
    }

    static Lookup fa(String q, String enAnswer, String deAnswer) throws Engine.Failure {
        f.answers.clear();
        f.answers.put("sl=fa&tl=en", enAnswer);
        f.answers.put("sl=fa&tl=de", deAnswer);
        return eng.translate(q, Lang.FA, Services.GOOGLE, 1);
    }

    static String gf(String trans, String dict) {
        return CoreTest.gObj(trans, "fa", dict, "\"fa\"");
    }

    /** Answers recorded by the v1.38 live audit (live4), replayed. */
    /** Words of the fourth audit list (tools/audit/words4.txt). */
    static void audit5() throws IOException {
        // a noun and a verb, the dictionary's Persian only the noun: the service's verb of that noun (peel → پوست کندن)
        Lookup l = en("peel", ge("پوست", dj("peel", "noun", "پوست|محجر", "verb", "پوست کندن|کندن|مقشر کردن")),
                ge("schälen", dj("peel", "verb", "schälen|pellen", "noun", "Schale|Haut")));
        eq("پوست کندن", l.result(Lang.FA).text, "peel → پوست کندن as schälen, not پوست");
        eq("schälen", l.result(Lang.DE).text, "peel → schälen stays");
        // a noun and a verb answered with an order in Persian (notice → اطلاع دهید, "notify!") and a verb in German
        l = en("notice", ge("اطلاع دهید", dj("notice", "noun", "اطلاع|توجه|اخطار", "verb", "ملاحظه کردن|ملتفت شدن|دیدن")),
                ge("beachten", dj("notice", "verb", "bemerken|beachten|merken", "noun", "Bekanntmachung|Mitteilung")));
        String n = l.result(Lang.FA).text;
        ok(PersianVerbs.isVerbInfinitive(n) || PersianVerbs.isInfinitive(n), "notice: a Persian infinitive, not اطلاع دهید (" + n + ")");
        // an English phrasal verb answered in Persian with a noun phrase: asked again with "to" (look forward to)
        f.answers.clear();
        f.answers.put("tl=de&dt=t&dt=bd&dt=qc&q=look", ge("sich freuen auf", dj("look forward to", "verb", "sich freuen auf|entgegensehen")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=look", ge("مشتاقانه منتظر", null));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=to", ge("مشتاقانه منتظر بودن", null));
        l = eng.translate("look forward to", Lang.EN, Services.GOOGLE, 1);
        eq("مشتاقانه منتظر بودن", l.result(Lang.FA).text, "look forward to → مشتاقانه منتظر بودن (asked again with to)");
        // no verb in the second answer: unchanged
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=to", ge("مشتاقانه منتظر", null));
        l = eng.translate("look forward to", Lang.EN, Services.GOOGLE, 1);
        eq("مشتاقانه منتظر", l.result(Lang.FA).text, "look forward to: no verb found, unchanged");
        // fifth list: a German noun answered in Persian with a verb: the English noun asked into Persian
        f.answers.clear();
        f.answers.put("sl=de&tl=en", g("hiccups", dj("Schluckauf", "noun", "hiccups|hiccough")));
        f.answers.put("sl=de&tl=fa", g("سکسکه می کند", null));
        f.answers.put("sl=en&tl=fa", ge("سکسکه", dj("hiccups", "noun", "سکسکه")));
        l = eng.translate("Schluckauf", Lang.DE, Services.GOOGLE, 1);
        eq("سکسکه", l.result(Lang.FA).text, "Schluckauf → سکسکه, not سکسکه می کند (he hiccups)");
        eq("noun", kinds(l.result(Lang.FA)).get(0), "Schluckauf: a noun");
        // the answer a verb too: unchanged (a word the dictionary does not have)
        f.answers.put("sl=de&tl=en", g("teeth chattering", dj("Zähneklappern", "noun", "teeth chattering")));
        f.answers.put("sl=en&tl=fa", ge("سکسکه کردن", null));
        l = eng.translate("Zähneklappern", Lang.DE, Services.GOOGLE, 1);
        eq("سکسکه می‌کند", l.result(Lang.FA).text, "Zähneklappern: no noun found, unchanged");
        // a word answered with the meaning of its umlaut twin (drucken → "press", drücken's): the dictionary's
        l = de("drucken", g("press", dj("drucken", "verb", "print")),
                g("را فشار دادن", dj("drucken", "verb", "را فشار دادن|پرینت گرفتن|چاپ کردن")));
        eq("print", l.result(Lang.EN).text, "drucken → print, not press");
        eq("چاپ کردن", l.result(Lang.FA).text, "drucken → چاپ کردن, not را فشار دادن");
        // the service's own meaning stays (its choice among its meanings)
        l = de("drucken", g("print", dj("drucken", "verb", "print|type")), g("چاپ کردن", null));
        eq("print", l.result(Lang.EN).text, "drucken → print stays");
        // a German noun with its capital that English writes small: German (Band, Fuss for Fuß)
        Lang was = r.learning;
        r.learning = Lang.DE;
        try {
            Resolver.Prepared p = r.prepare("Band", null, null);
            eq(Lang.DE, p.source, "Band → German");
            p = r.prepare("Fuss", null, null);
            eq(Lang.DE, p.source, "Fuss → German");
            eq("Fuß", p.text, "Fuss → Fuß");
            p = r.prepare("band", null, null);
            ok(p.source != Lang.DE, "band (small) → not decided as German");
            // big list 1: a noun typed small that the service reads as a rare verb (stunden → مهلت دادن, dinge →
            // استخدام کردن, herzen → در آغوش گرفتن): with its capital
            for (String[] c : new String[][]{{"stunden", "Stunden"}, {"dinge", "Dinge"}, {"herzen", "Herzen"}}) {
                p = r.prepare(c[0], null, null);
                eq(c[1], p.text, c[0] + " → " + c[1]);
                eq(Lang.DE, p.source, c[0] + " → German");
            }
            // die Liebe is meant rather than "ich liebe" (whoever wants the verb types lieben)
            eq("Liebe", r.prepare("liebe", null, null).text, "liebe → Liebe");
            // a word of its own stays (essen, gehen, war; English words: hand, kind)
            for (String w : new String[]{"essen", "gehen", "war", "hand", "kind", "leben", "schon", "toten", "nahe"})
                eq(w, r.prepare(w, null, null).text, w + " stays");
        } finally {
            r.learning = was;
        }
    }

    static void bigList1() throws IOException {
        Lookup l0;
        // an adjective with its ending taken for its umlaut twin (toten → töten · kill · کشتن; junger → jünger ·
        // younger; schwarzen → schwärzen · سیاه شدن): the adjective asked again
        String[][] cases = {{"toten", "töten", "kill", "کشتن", "tot", "dead", "مرده"},
                {"junger", "jünger", "younger", "جوان تر", "jung", "young", "جوان"},
                {"schwarzen", "schwärzen", "blacken", "سیاه شدن", "schwarz", "black", "سیاه"},
                {"dummer", "dümmer", "dumber", "احمق تر", "dumm", "stupid", "احمق"}};
        for (String[] c : cases) {
            f.answers.clear();
            f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=" + c[0], g(c[2], dj(c[1], "verb", c[2])));
            f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=" + c[0], g(c[3], dj(c[1], "verb", c[3])));
            f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=" + c[4], g(c[5], dj(c[4], "adjective", c[5])));
            f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=" + c[4], g(c[6], dj(c[4], "adjective", c[6])));
            Lookup l = eng.translate(c[0], Lang.DE, Services.GOOGLE, 1);
            eq(c[5], l.result(Lang.EN).text, c[0] + " → " + c[5] + ", not " + c[2]);
            eq(c[6], l.result(Lang.FA).text, c[0] + " → " + c[6] + ", not " + c[3]);
            eq(c[4], l.baseForm, c[0] + ": dictionary form " + c[4]);
        }
        // a German noun shown in Persian as a verb said or ordered: the dictionary's noun, else the service's first
        // noun that is no verb (Glückwunsch → تبریک می گویم; Bescheid → اطلاع دهید; Aussehen → نگاه کن)
        String[][] nv = {{"Glückwunsch", "congratulations", "تبریک می گویم", null, "تبریک"},
                {"Bescheid", "notice", "اطلاع دهید", "اطلاع دهید|اطلاع|توجه|اخطار", "اطلاع"},
                {"Aussehen", "look", "نگاه کن", "نگاه کن|نگاه|ظاهر|قیافه", "قیافه"},
                {"Essen", "food", "غذا", "غذا|خوراک", "غذا"},
                // big list 8: a verb used as a noun (Empfinden → احساس کنید): the compound's noun, else the infinitive
                {"Empfinden", "feel", "احساس کنید", "احساس کنید", "احساس"},
                {"Schwimmen", "swim", "شنا کنید", null, "شنا"},
                {"Laufen", "run", "بدوید", null, "دویدن"}};
        for (String[] c : nv) {
            Lookup l = de(c[0], g(c[1], dj(c[0], "noun", c[1])), g(c[2], c[3] == null ? null : dj(c[0], "noun", c[3])));
            eq(c[4], l.result(Lang.FA).text, c[0] + " → " + c[4] + (c[2].equals(c[4]) ? "" : ", not " + c[2]));
        }
        // big list 8: a German infinitive shown with a Persian past form (begeben → سوار شد; Google's answers)
        f.answers.clear();
        f.answers.put("sl=de&tl=en", new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tests/fixtures/google_begeben_en.json")), "UTF-8"));
        f.answers.put("sl=de&tl=fa", new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tests/fixtures/google_begeben_fa.json")), "UTF-8"));
        l0 = eng.translate("begeben", Lang.DE, Services.GOOGLE, 1);
        ok(PersianVerbs.isVerbInfinitive(l0.result(Lang.FA).text) || PersianVerbs.isInfinitive(l0.result(Lang.FA).text), "begeben: a Persian infinitive, not سوار شد (" + l0.result(Lang.FA).text + ")");
        // big list 2: کندن ("to dig") for کردن when the service lists the کردن form too (solve → حل کندن)
        l0 = en("solve", ge("حل کندن", dj("solve", "verb", "حل کندن|حل کردن|فیصل دادن")), ge("lösen", dj("solve", "verb", "lösen")));
        eq("حل کردن", l0.result(Lang.FA).text, "solve → حل کردن, not حل کندن");
        ok(!l0.result(Lang.FA).senses.get(0).terms.contains("حل کندن"), "solve: the slip dropped from the list");
        Lookup.Result peel = new Lookup.Result(Lang.FA, "پوست کندن", new java.util.ArrayList<>(java.util.List.of(
                new Lookup.Sense("verb", new java.util.ArrayList<>(java.util.List.of("پوست کندن", "پوست گرفتن"))))));
        eq("پوست کندن", Polish.dugSlip(peel).text, "پوست کندن (a real verb, no کردن listed) stays");
        // big list 3: an -ing participle or a comparative the German gives as an adjective, shown in Persian as a
        // verb (upsetting → verstörend · واژگون کردن; hotter → heißer · بالکنت گفتن): the German adjective asked
        String[][] pa = {{"upsetting", "verstörend", "واژگون کردن", "ناراحت کننده", "verstörend"},
                {"hotter", "heißer", "بالکنت گفتن", "داغ تر", "heißer"},
                // big list 5: the German itself not in its group (entmutigt, listed as mutlos, verzagt)
                {"disheartened", "entmutigt", "دلسرد کردن", "دلسرد", "mutlos|verzagt"}};
        for (String[] c : pa) {
            f.answers.clear();
            f.answers.put("sl=en&tl=fa", g(c[2], dj(c[0], "verb", c[2])));
            f.answers.put("sl=en&tl=de", g(c[1], dj(c[0], "adjective", c[4])));
            f.answers.put("sl=de&tl=fa", g(c[3], dj(c[1], "adjective", c[3])));
            l0 = eng.translate(c[0], Lang.EN, Services.GOOGLE, 1);
            eq(c[3], l0.result(Lang.FA).text, c[0] + " → " + c[3] + ", not " + c[2]);
        }
        // a verb's dictionary form answered with an order while the infinitive is listed (konzentrieren → تمرکز کنید)
        l0 = de("konzentrieren", g("focus", dj("konzentrieren", "verb", "focus|concentrate")),
                g("تمرکز کنید", dj("konzentrieren", "verb", "تمرکز کنید|تمرکز کردن|متمرکز کردن")));
        eq("تمرکز کردن", l0.result(Lang.FA).text, "konzentrieren → تمرکز کردن, not تمرکز کنید");
        // a form typed (konzentriert): its own Persian form stays when the infinitive is not listed
        l0 = de("konzentriert", g("focused", dj("konzentriert", "adjective", "focused")), g("متمرکز", dj("konzentriert", "adjective", "متمرکز")));
        eq("متمرکز", l0.result(Lang.FA).text, "konzentriert → متمرکز unchanged");
        // big list 4: an English word the German gives as a noun, shown in Persian as a verb (doings → Taten ·
        // انجام می دهد; usefulness → Nützlichkeit · مفید بودن): the German noun asked into Persian
        String[][] nn = {{"doings", "Taten", "انجام می دهد", "کارها"}, {"usefulness", "Nützlichkeit", "مفید بودن", "سودمندی"}};
        for (String[] c : nn) {
            f.answers.clear();
            f.answers.put("sl=en&tl=fa", g(c[2], dj(c[0], "verb", c[2])));
            f.answers.put("sl=en&tl=de", g(c[1], dj(c[0], "noun", c[1])));
            f.answers.put("sl=de&tl=fa", g(c[3], dj(c[1], "noun", c[3])));
            l0 = eng.translate(c[0], Lang.EN, Services.GOOGLE, 1);
            eq(c[3], l0.result(Lang.FA).text, c[0] + " → " + c[3] + ", not " + c[2]);
        }
        // big list 7: the German noun answered with a verb too (hits → Treffer · ضربه بزنید): the service's own
        // Persian noun group for the English word (اصابت)
        f.answers.clear();
        f.answers.put("sl=en&tl=fa", g("بازدید می کند", dj("hit", "noun", "اصابت|موفقیت|ضربت", "verb", "زدن|اصابت کردن")));
        f.answers.put("sl=en&tl=de", g("Treffer", dj("hit", "noun", "Hit|Treffer|Erfolg")));
        f.answers.put("sl=de&tl=fa", g("ضربه بزنید", null));
        l0 = eng.translate("hits", Lang.EN, Services.GOOGLE, 1);
        eq("اصابت", l0.result(Lang.FA).text, "hits → اصابت, not بازدید می کند");
        // big list 8: strikes → اعتصاب می کند, and Streiks → اعتصاب می کند too (Google's answers): the noun group
        f.answers.clear();
        f.answers.put("sl=en&tl=fa", g("اعتصاب می کند", dj("strike", "noun", "اعتصاب|ضربه|ضربت", "verb", "ضربه زدن|زدن|اعتصاب کردن")));
        f.answers.put("sl=en&tl=de", g("Streiks", dj("strike", "noun", "Streik|Schlag|Angriff", "verb", "schlagen|streiken")));
        f.answers.put("sl=de&tl=fa", g("اعتصاب می کند", null));
        l0 = eng.translate("strikes", Lang.EN, Services.GOOGLE, 1);
        eq("اعتصاب", l0.result(Lang.FA).text, "strikes → اعتصاب, not اعتصاب می کند");
        // the answer a verb too, and no Persian noun group: unchanged
        f.answers.clear();
        f.answers.put("sl=en&tl=fa", g("سفر می کند", dj("travels", "verb", "سفر می کند")));
        f.answers.put("sl=en&tl=de", g("Reisen", dj("travels", "noun", "Reisen")));
        f.answers.put("sl=de&tl=fa", g("سفر کردن", null));
        l0 = eng.translate("travels", Lang.EN, Services.GOOGLE, 1);
        ok(!l0.result(Lang.FA).text.equals("سفر کردن"), "travels: a verb answer for Reisen not taken");
        // the German a verb too (flying → fliegen · پرواز کردن): unchanged
        f.answers.clear();
        f.answers.put("sl=en&tl=fa", g("پرواز کردن", dj("flying", "verb", "پرواز کردن")));
        f.answers.put("sl=en&tl=de", g("fliegen", dj("flying", "verb", "fliegen")));
        f.answers.put("sl=de&tl=fa", g("WRONG", null));
        l0 = eng.translate("flying", Lang.EN, Services.GOOGLE, 1);
        eq("پرواز کردن", l0.result(Lang.FA).text, "flying → پرواز کردن unchanged");
        f.answers.clear();
        // big list 6: an adjective with its ending answered in Persian with a verb (offene → باز کردن; doppelte →
        // دو برابر کردن): the adjective of the dictionary asked
        String[][] av = {{"offene", "open", "باز کردن", "offen", "open", "باز"}, {"doppelte", "double", "دو برابر کردن", "doppelt", "double", "دو برابر"}};
        for (String[] c : av) {
            f.answers.clear();
            f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=" + c[0], g(c[1], dj(c[0], "verb", c[1])));
            f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=" + c[0], g(c[2], dj(c[0], "verb", c[2])));
            f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=" + c[3], g(c[4], dj(c[3], "adjective", c[4])));
            f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=" + c[3], g(c[5], dj(c[3], "adjective", c[5])));
            l0 = eng.translate(c[0], Lang.DE, Services.GOOGLE, 1);
            eq(c[5], l0.result(Lang.FA).text, c[0] + " → " + c[5] + ", not " + c[2]);
        }
        // big list 9: the adjective answered with a verb too (saubere → تمیز کردن; sauber → تمیز کردن): the
        // dictionary's Persian adjective (تمیز)
        f.answers.clear();
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=saubere", g("clean", dj("saubere", "verb", "clean")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=saubere", g("تمیز کردن", dj("saubere", "verb", "تمیز کردن")));
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=sauber", g("clean", dj("sauber", "adjective", "clean")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=sauber", g("تمیز کردن", null));
        l0 = eng.translate("saubere", Lang.DE, Services.GOOGLE, 1);
        eq("تمیز", l0.result(Lang.FA).text, "saubere → تمیز, not تمیز کردن");
        // big list 9: an English participle whose German adjective is answered with a verb too (resigned →
        // resigniert · استعفا داد): the participle of the Persian compound (مستعفی شده; admiring → تحسین کننده)
        String[][] pp = {{"resigned", "resigniert", "مستعفی شدن", "استعفا داد", "مستعفی شده"},
                {"pronounced", "ausgesprochen", "تلفظ کردن", "تلفظ می شود", "تلفظ شده"},
                {"admiring", "bewundernd", "تحسین کردن", "تحسین کردن", "تحسین کننده"},
                {"relieved", "erleichtert", "تخفیف دادن", "راحت شدن", "تخفیف دادن"}};
        for (String[] c : pp) {
            f.answers.clear();
            f.answers.put("sl=en&tl=de", ge(c[1], dj(c[0], "adjective", c[1])));
            f.answers.put("sl=en&tl=fa", ge(c[2], dj(c[0], "verb", c[2])));
            f.answers.put("sl=de&tl=fa", g(c[3], null));
            l0 = eng.translate(c[0], Lang.EN, Services.GOOGLE, 1);
            eq(c[4], l0.result(Lang.FA).text, c[0] + " → " + c[4]);
        }
        eq(null, Polish.persianParticiple("tried", "سعی"), "one word: no participle");
        // a verb form typed (warte → صبر کن): no adjective asked
        f.answers.clear();
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=warte", g("wait", dj("warten", "verb", "wait")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=warte", g("صبر کن", dj("warten", "verb", "صبر کن|صبر کردن")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=wart", g("WRONG", null));
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=wart", g("WRONG", null));
        l0 = eng.translate("warte", Lang.DE, Services.GOOGLE, 1);
        ok(!l0.result(Lang.FA).text.equals("WRONG"), "warte: no adjective asked (" + l0.result(Lang.FA).text + ")");
        // the service read it right (its base form is the adjective): unchanged
        f.answers.clear();
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=nahe", g("near", dj("nahe", "adjective", "near")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=nahe", g("نزدیک", dj("nahe", "adjective", "نزدیک")));
        Lookup l = eng.translate("nahe", Lang.DE, Services.GOOGLE, 1);
        eq("نزدیک", l.result(Lang.FA).text, "nahe → نزدیک unchanged");
        f.answers.clear();
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=kalten", g("cold", dj("kalt", "adjective", "cold")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=kalten", g("سرد", dj("kalt", "adjective", "سرد")));
        l = eng.translate("kalten", Lang.DE, Services.GOOGLE, 1);
        eq("سرد", l.result(Lang.FA).text, "kalten → سرد unchanged");
        f.answers.clear();
    }

    static void audit6() throws IOException {
        // sixth list: a verb the dictionary lacks answered with an order (hire → استخدام کنید): the infinitive it lists
        Lookup l = en("hire", ge("استخدام کنید", dj("hire", "noun", "کرایه|اجاره", "verb", "کرایه دادن|استخدام کردن|اجیر کردن")),
                ge("mieten", dj("hire", "verb", "mieten|einstellen", "noun", "Verleih")));
        eq("استخدام کردن", l.result(Lang.FA).text, "hire → استخدام کردن, not استخدام کنید");
        // the infinitive not listed: unchanged
        l = en("hire", ge("استخدام کنید", dj("hire", "noun", "کرایه|اجاره")), ge("mieten", dj("hire", "verb", "mieten")));
        eq("استخدام کنید", l.result(Lang.FA).text, "hire: no listed infinitive, unchanged");
        // a German singular answered in the plural (Arbeitnehmer → employees · کارمندان): the singular
        f.answers.clear();
        f.answers.put("sl=de&tl=en", g("employees", dj("Arbeitnehmer", "noun", "employee|worker")));
        f.answers.put("sl=de&tl=fa", g("کارمندان", null));
        f.answers.put("sl=en&tl=fa", ge("کارمند", dj("employee", "noun", "کارمند|مستخدم")));
        l = eng.translate("Arbeitnehmer", Lang.DE, Services.GOOGLE, 1);
        eq("employee", l.result(Lang.EN).text, "Arbeitnehmer → employee, not employees");
        eq("کارمند", l.result(Lang.FA).text, "Arbeitnehmer → کارمند, not کارمندان");
        // a Persian word of its own ending in ان: unchanged (the answer is no shorter form of it)
        f.answers.put("sl=de&tl=en", g("street", dj("Straße", "noun", "street|road")));
        f.answers.put("sl=de&tl=fa", g("خیابان", null));
        f.answers.put("sl=en&tl=fa", ge("خیابان", null));
        l = eng.translate("Straße", Lang.DE, Services.GOOGLE, 1);
        eq("خیابان", l.result(Lang.FA).text, "Straße → خیابان unchanged");
        // the singular not listed by the service: the dictionary's own
        f.answers.put("sl=de&tl=en", g("employees", dj("Arbeitnehmer", "noun", "staff|workforce")));
        f.answers.put("sl=de&tl=fa", g("کارمندان", null));
        l = eng.translate("Arbeitnehmer", Lang.DE, Services.GOOGLE, 1);
        eq("employee", l.result(Lang.EN).text, "Arbeitnehmer: no singular listed, the dictionary's");
        // a Persian in Latin letters (Personalausweis → ID · ID): the English written out asked into Persian
        f.answers.clear();
        f.answers.put("sl=de&tl=en", g("ID", dj("Personalausweis", "noun", "identity card|ID card")));
        f.answers.put("sl=de&tl=fa", g("ID", null));
        f.answers.put("sl=en&tl=fa", ge("کارت شناسایی", null));
        l = eng.translate("Personalausweis", Lang.DE, Services.GOOGLE, 1);
        eq("کارت شناسایی", l.result(Lang.FA).text, "Personalausweis → کارت شناسایی, not ID");
        // the answer in Latin letters too: unchanged
        f.answers.put("sl=en&tl=fa", ge("ID", null));
        l = eng.translate("Personalausweis", Lang.DE, Services.GOOGLE, 1);
        eq("ID", l.result(Lang.FA).text, "Personalausweis: no Persian found, unchanged");
        // a German verb answered with only the object of its phrase (radfahren → "bike", listed as ride a bike · دوچرخه)
        f.answers.clear();
        l = de("radfahren", g("bike", dj("radfahren", "verb", "ride a bike|cycle")), g("دوچرخه", null));
        eq("ride a bike", l.result(Lang.EN).text, "radfahren → ride a bike, not bike");
        eq("دوچرخه سوار شدن", l.result(Lang.FA).text, "radfahren → دوچرخه سوار شدن, not دوچرخه");
        // the English a noun the service lists as one: unchanged
        l = de("radfahren", g("bike", dj("radfahren", "noun", "bike|bicycle", "verb", "ride a bike")), g("دوچرخه", null));
        eq("bike", l.result(Lang.EN).text, "radfahren: bike listed as a noun, unchanged");
        // a noun and a verb, the dictionary's Persian no verb at all (suspect: مظنون, مشکوک), the German the verb:
        // a Persian verb that the dictionary and the service both list
        l = en("suspect", ge("مشکوک", dj("suspect", "adjective", "مورد شک", "verb", "سوء ظن داشتن|گمان کردن|شک داشتن", "noun", "مظنون")),
                ge("vermuten", dj("suspect", "verb", "vermuten|verdächtigen", "noun", "Verdächtige")));
        eq("گمان کردن", l.result(Lang.FA).text, "suspect → گمان کردن as vermuten, not مشکوک");
        // a German idiom answered word for word (Schwein haben → "have pig" · خوک داشته باشید): its meaning
        f.answers.put("sl=de&tl=en", g("have pig", dj("Schwein haben", "verb", "luck out")));
        f.answers.put("sl=de&tl=fa", g("خوک داشته باشید", null));
        f.answers.put("sl=en&tl=fa", ge("شانس آوردن", null));
        l = eng.translate("Schwein haben", Lang.DE, Services.GOOGLE, 1);
        eq("luck out", l.result(Lang.EN).text, "Schwein haben → luck out, not have pig");
        eq("شانس آوردن", l.result(Lang.FA).text, "Schwein haben → شانس آوردن, not خوک داشته باشید");
        // the answer word for word too: the Persian unchanged
        f.answers.put("sl=en&tl=fa", ge("خوک داشتن", null));
        l = eng.translate("Schwein haben", Lang.DE, Services.GOOGLE, 1);
        eq("خوک داشته باشید", l.result(Lang.FA).text, "Schwein haben: the answer word for word too, unchanged");
        // the service gives the word-for-word meaning itself (Kein Problem → no problem): unchanged
        f.answers.put("sl=de&tl=en", g("no problem", dj("Kein Problem", "phrase", "no problem|no worries")));
        f.answers.put("sl=de&tl=fa", g("مشکلی نیست", null));
        l = eng.translate("Kein Problem", Lang.DE, Services.GOOGLE, 1);
        eq("no problem", l.result(Lang.EN).text, "Kein Problem → no problem unchanged");
        // an English participle the German gives as an adjective, shown in Persian as the verb (relieved → erleichtert
        // · تخفیف دادن): the German adjective asked into Persian
        f.answers.clear();
        f.answers.put("sl=en&tl=de", ge("erleichtert", dj("relieve", "adjective", "erleichtert")));
        f.answers.put("sl=en&tl=fa", ge("تخفیف دادن", dj("relieve", "verb", "تخفیف دادن|خلاص کردن")));
        f.answers.put("sl=de&tl=fa", g("آسوده", dj("erleichtert", "adjective", "آسوده|راحت")));
        l = eng.translate("relieved", Lang.EN, Services.GOOGLE, 1);
        eq("آسوده", l.result(Lang.FA).text, "relieved → آسوده, not تخفیف دادن");
        // the answer a verb too: unchanged
        f.answers.put("sl=de&tl=fa", g("راحت شدن", null));
        l = eng.translate("relieved", Lang.EN, Services.GOOGLE, 1);
        eq("تخفیف دادن", l.result(Lang.FA).text, "relieved: no adjective found, unchanged");
        // the answer "became relieved" (راحت شد): the adjective
        f.answers.put("sl=de&tl=fa", g("راحت شد", null));
        l = eng.translate("relieved", Lang.EN, Services.GOOGLE, 1);
        eq("راحت", l.result(Lang.FA).text, "relieved → راحت (of راحت شد)");
        f.answers.clear();
        // an adjective with "is" (interested → علاقه مند است · interessiert): the adjective
        l = en("interested", ge("علاقه مند است", dj("interested", "adjective", "علاقمند|ذینفع")),
                ge("interessiert", dj("interested", "adjective", "interessiert|beteiligt")));
        eq("علاقه مند", l.result(Lang.FA).text, "interested → علاقه مند, not علاقه مند است");
        // the answer alone in its group, the dictionary's word in the next (excited → ناراحت · هیجان‌زده)
        l = en("excited", ge("ناراحت", dj("excited", "adjective", "ناراحت", "adjective", "هیجان زده|برانگیخته|پر هیجان")),
                ge("aufgeregt", dj("excited", "adjective", "erregt|aufgeregt")));
        eq("هیجان‌زده", l.result(Lang.FA).text, "excited → هیجان‌زده, not ناراحت");
        // a synonym in the same group stays (disappointed → ناامید)
        l = en("disappointed", ge("ناامید", dj("disappointed", "adjective", "ناامید|مایوس|ناکام")),
                ge("enttäuscht", dj("disappointed", "adjective", "enttäuscht")));
        eq("ناامید", l.result(Lang.FA).text, "disappointed → ناامید unchanged");
        // a slip of one letter (deny → انکار کندن for انکار کردن)
        l = en("deny", ge("انکار کندن", dj("deny", "verb", "انکار کندن|انکار کردن|رد کردن")),
                ge("leugnen", dj("deny", "verb", "leugnen|bestreiten")));
        eq("انکار کردن", l.result(Lang.FA).text, "deny → انکار کردن, not انکار کندن");
        // eighth list: a German noun answered through another meaning of its English word (Lineal → ruler · حاکم):
        // asked again with its article
        f.answers.clear();
        f.answers.put("sl=de&tl=en", g("ruler", dj("Lineal", "noun", "ruler")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=das", g("خط کش", null));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=Lineal", g("حاکم", null));
        l = eng.translate("Lineal", Lang.DE, Services.GOOGLE, 1);
        eq("خط کش", l.result(Lang.FA).text, "Lineal → خط کش, not حاکم");
        // the article did not help (das Lineal → the ruler → حاکم again; Google's answers of the live run): the
        // Persian noun of "ruler" that shares no other English word with the other German nouns (Herrscher: sovereign)
        String rulerFa = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tests/fixtures/google_ruler_fa.json")), "UTF-8");
        String rulerDe = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tests/fixtures/google_ruler_de.json")), "UTF-8");
        Services.Answer fx = Services.parseGoogle(rulerFa, Lang.FA);
        ok(fx.entries.size() >= 8 && fx.entries.get(0).back.contains("ferule"), "ruler into Persian: dictionary words with their English");
        String[][] cases = {{"Lineal", "das", rulerFa, "خط کش"}, {"Herrscher", "der", rulerFa, "حاکم"},
                {"Lineal", "das", rulerFa.replace("\"score\":0.20001258", "\"score\":0.01"), "حاکم"}};
        for (String[] c : cases) {
            f.answers.clear();
            f.answers.put("sl=de&tl=en", g("ruler", dj(c[0], "noun", "ruler")));
            f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=" + c[1], g("حاکم", null));
            f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=" + c[0], g("حاکم", null));
            f.answers.put("sl=en&tl=fa", c[2]);
            f.answers.put("sl=en&tl=de", rulerDe);
            l = eng.translate(c[0], Lang.DE, Services.GOOGLE, 1);
            if (c[0].equals("Herrscher")) ok(!"خط کش".equals(l.result(Lang.FA).text), "Herrscher: not خط کش (" + l.result(Lang.FA).text + ")");
            else eq(c[3], l.result(Lang.FA).text, c[0] + " → " + c[3] + (c[2] == rulerFa ? "" : " (خط کش not well ahead)"));
        }
        // asked with its article, the service went through another English word (das Wahrzeichen → the sign →
        // علامت; Wahrzeichen → landmark → بنای شاخص): the first answer stays
        f.answers.clear();
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=Wahrzeichen", g("Landmark", dj("Wahrzeichen", "noun", "landmark|emblem|symbol")));
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=das", g("the sign", null));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=Wahrzeichen", g("بنای شاخص", null));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=das", g("علامت", null));
        l = eng.translate("Wahrzeichen", Lang.DE, Services.GOOGLE, 1);
        eq("بنای شاخص", l.result(Lang.FA).text, "Wahrzeichen → بنای شاخص, not علامت");
        // the same English word with its article (der Bahnsteig → the platform · سکو): taken
        f.answers.clear();
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=Bahnsteig", g("platform", dj("Bahnsteig", "noun", "platform|track")));
        f.answers.put("tl=en&dt=t&dt=bd&dt=qc&q=der", g("the platform", null));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=Bahnsteig", g("پلتفرم", null));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=der", g("سکو", null));
        l = eng.translate("Bahnsteig", Lang.DE, Services.GOOGLE, 1);
        eq("سکو", l.result(Lang.FA).text, "Bahnsteig → سکو, not پلتفرم");
        // an English word of one German noun (vinegar: Essig): not asked again
        f.answers.clear();
        f.answers.put("sl=de&tl=en", g("vinegar", dj("Essig", "noun", "vinegar")));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=der", g("WRONG", null));
        f.answers.put("tl=fa&dt=t&dt=bd&dt=qc&q=Essig", g("سرکه", null));
        l = eng.translate("Essig", Lang.DE, Services.GOOGLE, 1);
        eq("سرکه", l.result(Lang.FA).text, "Essig → سرکه, not asked again");
        f.answers.clear();
    }

    static void audit4() throws IOException {
        // a Persian verb form: never a name (کنی → Kenny), the infinitive as its dictionary form (دارم: داشتن, not دار)
        String kardan = dj("کردن", "verb", "relocate|char|do|gig|kick in|perform");
        Lookup l = fa("کنی", gf("Kenny", kardan), gf("Kenny", null));
        eq("do", l.result(Lang.EN).text, "کنی → do, not Kenny");
        ok(!"Kenny".equals(l.result(Lang.DE).text) && !l.result(Lang.DE).text.isEmpty(), "کنی: German not Kenny (" + l.result(Lang.DE).text + ")");
        eq("کردن", l.baseForm, "کنی: base کردن");
        l = fa("کنم", gf("do", kardan), gf("tun", null));
        eq("do", l.result(Lang.EN).text, "کنم → do stays");
        eq("tun", l.result(Lang.DE).text, "کنم → tun stays");
        l = fa("دارم", gf("i have", dj("دار", "noun", "gallows|scaffold")), gf("Ich habe", null));
        eq("داشتن", l.baseForm, "دارم: base داشتن, not دار (gallows)");
        ok(!l.result(Lang.EN).senses.toString().contains("gallows"), "دارم: not the meanings of دار (gallows)");
        for (Lookup.Sense s : l.result(Lang.EN).senses) ok(!s.terms.contains("gallows"), "دارم: no gallows");
        l = fa("داری", gf("you have", dj("دار", "noun", "gallows|scaffold")), gf("du hast", null));
        eq("داشتن", l.baseForm, "داری: base داشتن");
        eq("you have", l.result(Lang.EN).text, "داری → you have stays");
        // a Persian word of its own that looks like a verb form (بینی, the nose; not "you see"): left
        l = fa("بینی", gf("nose", dj("بینی", "noun", "nose")), gf("Nase", null));
        eq("nose", l.result(Lang.EN).text, "بینی → nose");
        eq("بینی", l.baseForm, "بینی: its own base");

        // bit → bisschen (the dictionary's), Persian بیت (a computer bit): کمی
        l = en("bit", ge("بیت", dj("bit", "noun", "ذره|تکه|مته|قطعه|لقمه")), ge("bisschen", dj("bit", "noun", "Bit|Stück|Teil|Bisschen|Gebiss")));
        eq("کمی", l.result(Lang.FA).text, "bit → کمی, not بیت");
        eq("bisschen", l.result(Lang.DE).text, "bit → bisschen stays");
        // used: the past of use, استفاده‌شده; دست دوم (second-hand) in the list
        l = en("used", ge("دست دوم", dj("use", "verb", "استفاده کردن|بکار بردن|مصرف کردن", "adjective", "دست دوم|استفاده‌شده")),
                ge("gebraucht", dj("use", "adjective", "gebraucht|benutzt|gewöhnt")));
        eq("استفاده شده", Polish.faKey(l.result(Lang.FA).text), "used → استفاده‌شده, not دست دوم");
        boolean kept = false;
        for (Lookup.Sense s : l.result(Lang.FA).senses) kept |= s.terms.contains("دست دوم");
        ok(kept, "used: دست دوم kept in the list");
        eq("use", l.baseForm, "used: base use");
        // tired → خسته: a word of the verb's own (خسته کردن) stays
        l = en("tired", ge("خسته", dj("tire", "verb", "خسته کردن|خسته شدن", "adjective", "خسته|خسته شده")),
                ge("müde", dj("tire", "adjective", "müde")));
        eq("خسته", l.result(Lang.FA).text, "tired → خسته stays");

        // welche → which → که ("that"): کدام; jeder → everyone → همه: هر کس
        l = de("welche", g("which", dj("welche", "pronoun", "which|that|what|who")), g("که", null));
        eq("کدام", l.result(Lang.FA).text, "welche → کدام, not که");
        l = de("jeder", g("everyone", dj("jeder", "adjective", "each|any", "pronoun", "each|any|every|everyone|everybody")), g("همه", null));
        eq("هر کس", l.result(Lang.FA).text, "jeder → هر کس, not همه");

        // a form in small letters read as a noun or an adjective's form: the verb's
        l = de("heiße", g("hot", dj("heißen", "verb", "mean|be called|be named|bid|tell")), g("داغ", null));
        eq("be called", l.result(Lang.EN).text, "heiße → be called, not hot");
        eq("نام داشتن", l.result(Lang.FA).text, "heiße → نام داشتن, not داغ");
        eq("heißen", l.baseForm, "heiße: base heißen");
        l = de("beweise", g("proofs", dj("beweisen", "verb", "prove|demonstrate|establish|verify")), g("شواهد", null));
        eq("prove", l.result(Lang.EN).text, "beweise → prove, not proofs");
        eq("ثابت کردن", l.result(Lang.FA).text, "beweise → ثابت کردن, not شواهد");
        l = de("sorge", g("worries", dj("sorgen", "verb", "care|worry|cause")), g("نگرانی", null));
        eq("care", l.result(Lang.EN).text, "sorge → care, not worries (die Sorgen)");
        ok(PersianVerbs.isVerbInfinitive(l.result(Lang.FA).text), "sorge: a Persian verb, not نگرانی (" + l.result(Lang.FA).text + ")");
        l = de("tage", g("days", dj("tagen", "verb", "dawn|meet")), g("روز", null));
        // tage: the noun Tag is far more common than tagen (to meet): the service's days · روز stay
        eq("days", l.result(Lang.EN).text, "tage → days (Tag more common than tagen)");
        eq("روز", l.result(Lang.FA).text, "tage → روز, not جلسه داشتن");
        l = de("tage", g("days", dj("tagen", "verb", "dawn|meet")), g("روزها", null));
        eq("روزها", l.result(Lang.FA).text, "tage → روزها stays");
        // with a capital the noun stays; sorgt (er sorgt) → "worries" is the verb's own form
        l = de("Tage", g("days", dj("Tag", "noun", "days")), g("روزها", null));
        eq("days", l.result(Lang.EN).text, "Tage → days stays");
        l = de("sorgt", g("worries", dj("sorgen", "verb", "care|worry|cause")), g("نگران است", null));
        eq("worries", l.result(Lang.EN).text, "sorgt → worries stays");
    }

    static String page(String word, String... kindAndMeaning) {
        StringBuilder t = new StringBuilder("== " + word + " ({{Sprache|Deutsch}}) ==\n");
        for (int i = 0; i < kindAndMeaning.length; i += 2)
            t.append("=== {{Wortart|").append(kindAndMeaning[i]).append("|Deutsch}} ===\n\n{{Bedeutungen}}\n:[1] ")
                    .append(kindAndMeaning[i + 1]).append("\n\n");
        return "{\"parse\":{\"title\":" + Json.quote(word) + ",\"wikitext\":" + Json.quote(t.toString()) + "}}";
    }

    /** The word a card explains (its base form, when it is one). */
    static String lemma(Meaning m) {
        return Meaning.NOTE_BASE.equals(m.note) && !m.noteWord.isEmpty() ? m.noteWord : m.word;
    }

    /** einen translated as the article "a": the card of the article ein, not of the verb einen (unite). */
    static void cards() throws IOException {
        java.util.Map<String, String> pages = new java.util.HashMap<>();
        pages.put(Meaning.wiktionaryUrl("de", "einen"), page("einen", "Verb", "zur Gemeinsamkeit führen"));
        pages.put(Meaning.wiktionaryUrl("de", "ein"), page("ein", "Numerale", "gibt den Zahlenwert 1 an", "Indefinitpronomen", "irgendeine Person"));
        MeaningSource.Fetch net = url -> {
            String p = pages.get(url);
            return p == null ? "" : p;
        };
        Lookup l = new Lookup("einen", Lang.DE, Arrays.asList(
                new Lookup.Result(Lang.EN, "a", Arrays.asList(new Lookup.Sense("verb", Arrays.asList("unite")))),
                new Lookup.Result(Lang.FA, "یک", Arrays.asList(new Lookup.Sense("determiner", Arrays.asList("یک"))))), "Google", 1, "", "einen");
        Meaning m = MeaningSource.loadText(l, net, r);
        eq("ein", lemma(m), "einen (the article a): the card of ein");
        eq("Numeral", m.senses.isEmpty() ? null : m.senses.get(0).pos, "einen: the numeral (nearest the article) first");
        // the verb einen stays the verb's card
        l = new Lookup("einen", Lang.DE, Arrays.asList(
                new Lookup.Result(Lang.EN, "unite", Arrays.asList(new Lookup.Sense("verb", Arrays.asList("unite")))),
                new Lookup.Result(Lang.FA, "متحد کردن", Arrays.asList(new Lookup.Sense("verb", Arrays.asList("متحد کردن"))))), "Google", 1, "", "einen");
        m = MeaningSource.loadText(l, net, r);
        eq("einen", lemma(m), "einen (unite): the verb's card");
        // kleines, base klein: the adjective's card, not the noun Klein's (the app's forms list both)
        pages.put(Meaning.wiktionaryUrl("de", "klein"), page("klein", "Adjektiv", "von geringer Größe"));
        pages.put(Meaning.wiktionaryUrl("de", "Klein"), page("Klein", "Substantiv", "Gericht aus Innereien"));
        l = new Lookup("kleines", Lang.DE, Arrays.asList(
                new Lookup.Result(Lang.EN, "small", Arrays.asList(new Lookup.Sense("adjective", Arrays.asList("small", "little")))),
                new Lookup.Result(Lang.FA, "کوچک", new ArrayList<>())), "Google", 1, "", "klein");
        m = MeaningSource.loadText(l, net, r);
        eq("klein", lemma(m), "kleines: the card of klein, not of the noun Klein");
        // denen: the card of the article der, not of den (an abbreviation)
        pages.put(Meaning.wiktionaryUrl("de", "der"), page("der", "Artikel", "bestimmter Artikel"));
        pages.put(Meaning.wiktionaryUrl("de", "den"), page("den", "Abkürzung", "Denier"));
        l = new Lookup("denen", Lang.DE, Arrays.asList(
                new Lookup.Result(Lang.EN, "those", Arrays.asList(new Lookup.Sense("pronoun", Arrays.asList("to those", "to them")))),
                new Lookup.Result(Lang.FA, "آن ها", new ArrayList<>())), "Google", 1, "", "denen");
        m = MeaningSource.loadText(l, net, r);
        eq("der", lemma(m), "denen: the card of der");
        // a particle's card: the adverb first (not a noun)
        m = new Meaning(Lang.EN, "not");
        m.senses.add(new Meaning.Sense("Noun", "a logical operation", null));
        m.senses.add(new Meaning.Sense("Adverb", "negates", null));
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.FA, "نه", Arrays.asList(new Lookup.Sense("particle", Arrays.asList("نه")))));
        MeaningSource.mainKindFirst(m, new Lookup("not", Lang.EN, rs, "Google", 1));
        eq("Adverb", m.senses.get(0).pos, "not: the adverb first");
    }

    /** The meaning card puts the kind of the translation first (sondern: the conjunction, not "trennen"). */
    static void card() {
        Meaning m = new Meaning(Lang.DE, "sondern");
        m.senses.add(new Meaning.Sense("Verb", "gehoben: trennen, aussondern", null));
        m.senses.add(new Meaning.Sense("Conjunction", "drückt einen Gegensatz aus", null));
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "rather", Arrays.asList(new Lookup.Sense("conjunction", Arrays.asList("but")))));
        rs.add(new Lookup.Result(Lang.FA, "بلکه", Arrays.asList(new Lookup.Sense("conjunction", Arrays.asList("بلکه")))));
        MeaningSource.mainKindFirst(m, new Lookup("sondern", Lang.DE, rs, "Google", 1));
        eq("Conjunction", m.senses.get(0).pos, "sondern: the conjunction's explanation first");
        // würde: an auxiliary verb counts as the verb
        m = new Meaning(Lang.DE, "würde");
        m.senses.add(new Meaning.Sense("Noun", "x", null));
        m.senses.add(new Meaning.Sense("auxiliary verb", "y", null));
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "would", Arrays.asList(new Lookup.Sense("verb", Arrays.asList("would")))));
        MeaningSource.mainKindFirst(m, new Lookup("würde", Lang.DE, rs, "Google", 1));
        eq("auxiliary verb", m.senses.get(0).pos, "würde: the auxiliary verb first");
    }
}
