package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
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
        Polish before = Engine.polish;
        Engine.polish = new Polish(enDict, deDict, en, de, nouns);
        f = new CoreTest.Fake();
        eng = new Engine(f);
        try {
            german();
            english();
        } finally {
            eng.shutdown();
            Engine.polish = before;
        }
        card();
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
        eq("این", l.result(Lang.FA).text, "dem → این, not دم");
        ok(kinds(l.result(Lang.EN)).contains("pronoun"), "dem: the service's pronoun kept as another kind");
        l = de("des", g("des", null), g("des", null));
        eq("the", l.result(Lang.EN).text, "des → the");
        eq("این", l.result(Lang.FA).text, "des → این");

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

    static void english() throws IOException {
        // please → لطفا, though Google lists it under verbs (to please = خوشحال کردن)
        Lookup l = en("please", CoreTest.gObj("لطفا", "en",
                "[{\"pos\":\"verb\",\"terms\":[\"لطفا\",\"خوشحال کردن\",\"دلپذیر کردن\"],\"base_form\":\"please\"}]", "\"en\""),
                CoreTest.gObj("Bitte", "en", null, "\"en\""));
        eq("لطفا", l.result(Lang.FA).text, "please → لطفا");
        // turn on → روشن کن (an order): روشن کردن
        l = en("turn on", CoreTest.gObj("روشن کن", "en", null, "\"en\""), CoreTest.gObj("einschalten", "en", null, "\"en\""));
        eq("روشن کردن", l.result(Lang.FA).text, "turn on → روشن کردن");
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
