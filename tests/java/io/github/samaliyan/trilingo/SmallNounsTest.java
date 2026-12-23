package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;

/**
 * A German word typed in small letters: the noun where the noun is meant ("wand": die Wand, not the past of winden),
 * the small word where that is (stand, habe), the same online, with the backup service and without internet; the line
 * that names the other word; one card and one row in Recent. The service's answers are recorded ones. No network.
 */
public final class SmallNounsTest {
    private static int checks, failures;
    private static final String A = "app/src/main/assets/";
    private static Words en, de;
    private static Nouns nouns;
    private static Resolver r;

    private static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    private static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    public static void main(String[] args) throws IOException {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict enDict = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt")), deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        r = new Resolver(en, de, nouns, enDict, deDict);
        r.learning = Lang.DE;
        Polish before = Engine.polish;
        Polish.persianWords = Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt"));
        Engine.polish = new Polish(enDict, deDict, en, de, nouns);
        BiFunction<Lang, String, String> shown = Notebook.shown;
        try {
            typed();
            forEnglish();
            builtIn();
            online();
            backup();
            byTheService();
            rows();
            everyRow();
            asWritten();
            recentAndCards();
            written();
        } finally {
            Engine.polish = before;
            Notebook.shown = shown;
        }
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static String typed(String w, Lang chosen) {
        return r.prepare(w, chosen, null).text;
    }

    private static final String[] NOUN = ("wand frage reise suche miete decke stelle stimme rolle schlaf fahrt band vertrag schloss fall liebe rede "
            + "folge verbot träne taube bremse hupe riss strich stahl licht kraft regen rücken schmerzen mittel viertel mensch ei tage träume beweise "
            + "tränen ketten listen erwachsene verwandte abkommen anliegen maß schuld "
            // the everyday noun beside a verb or an adjective of a later level (to dare, to load, to owe …)
            + "klasse wagen laden husten unternehmen schulden vergnügen wiedersehen versehen tropfen rasen schrecken lokal ehe weise "
            + "bekannte verlobte").split(" ");
    private static final String[] SMALL = ("stand habe hast muss macht bleibe tat glaube sage führe trage melde schau fang lauf steig wiege buche bete "
            + "sucht fliege spiele essen leben morgen gut schön schnell mit für nach laut arm blas reich weiß alte arme deutsche süße blonde mitten "
            + "heulen laufen lachen haltbar leidtun wiederverwenden industriell").split(" ");

    private static void typed() {
        for (String w : NOUN) {
            String c = Compounds.capital(w);
            eq(c, typed(w, Lang.DE), w + " typed small is the noun");
            eq(c, typed(c, Lang.DE), c + " is the noun");
            eq(r.prepare(c, Lang.DE, null).source, r.prepare(w, Lang.DE, null).source, w + ": German");
        }
        for (String w : SMALL) eq(w, typed(w, Lang.DE), w + " stays the small word");
        // a capital always means the noun
        for (String w : "Stand Macht Tat Glaube Sage Essen Leben Sucht Fliege Buche Laut Fang".split(" ")) eq(w, typed(w, Lang.DE), w + " with its capital");
        // names, and words with a mark or more capitals, as the dictionary writes them
        for (String w : "Deutschland Iran Berlin Österreich USA Café E-Mail U-Bahn WC T-Shirt".split(" "))
            for (Lang chosen : new Lang[]{Lang.DE, null}) {
                if (chosen == null && (w.equals("Café") || w.equals("E-Mail") || w.equals("T-Shirt"))) continue;       // English words too
                eq(w, typed(w.toLowerCase(java.util.Locale.GERMAN), chosen), w + " typed small");
            }
        // the language is not chosen, for someone learning German
        for (String w : "wand frage reise schloss tag".split(" ")) {
            Resolver.Prepared p = r.prepare(w, null, null);
            eq(Compounds.capital(w), p.text, w + " with no language chosen");
            eq(Lang.DE, p.source, w + " is German");
        }
    }

    /** English words that are German nouns too: with no language chosen they stay English. */
    private static void forEnglish() {
        for (String w : "not link power senior medium terminal want made like rate star".split(" ")) {
            Resolver.Prepared p = r.prepare(w, null, null);
            eq(w, p.text, w + " as typed");
            ok(p.source != Lang.DE, w + " is not taken for German");
        }
        r.learning = Lang.EN;
        try {
            for (String w : "tag kinder art".split(" ")) {
                Resolver.Prepared p = r.prepare(w, null, null);
                eq(w, p.text, w + " stays for someone learning English");
                eq(null, p.source, w + ": the service says which language it is");
            }
        } finally {
            r.learning = Lang.DE;
        }
    }

    private static Lookup offline(String w, Lang chosen) {
        return r.offline(r.prepare(w, chosen, null), false, 0);
    }

    /** Without internet: the noun's own meanings first, no base form of a verb. */
    private static void builtIn() {
        String[][] all = {{"wand", "Wand", "wall", "دیوار"}, {"frage", "Frage", "question", "سؤال"}, {"reise", "Reise", "trip", null},
                {"schloss", "Schloss", "castle", null}, {"licht", "Licht", "light", null}, {"rücken", "Rücken", "back", null}};
        for (String[] x : all) for (Lang chosen : new Lang[]{Lang.DE, null}) {
            Lookup l = offline(x[0], chosen);
            eq(x[1], l == null ? null : l.query, x[0] + " offline");
            if (l == null) continue;
            eq(x[2], l.result(Lang.EN).text, x[0] + " offline in English");
            if (x[3] != null) eq(x[3], l.result(Lang.FA).text, x[0] + " offline in Persian");
            eq("", l.baseForm, x[0] + " offline is no form of another word");
            eq("noun", l.result(Lang.EN).senses.get(0).pos, x[0] + " offline is a noun");
            ok(!Verbs.of(l).containsKey(Lang.DE), x[0] + " offline has no verb forms");
        }
        // (fall is English too: only with German chosen)
        eq("Fall", offline("fall", Lang.DE).query, "fall offline");
        Lookup l = offline("stand", Lang.DE);
        eq("stand stehen", l == null ? null : l.query + " " + l.baseForm, "stand offline");
        l = offline("habe", Lang.DE);
        eq("habe haben", l == null ? null : l.query + " " + l.baseForm, "habe offline");
        l = offline("essen", Lang.DE);
        eq("essen eat", l == null ? null : l.query + " " + l.result(Lang.EN).text, "essen offline");
        l = offline("Essen", Lang.DE);
        eq("Essen food", l == null ? null : l.query + " " + l.result(Lang.EN).text, "das Essen offline");
    }

    private static Lookup asked(String w, Lang chosen, String english, String englishDict, String persian, String persianDict) throws IOException {
        CoreTest.Fake f = new CoreTest.Fake();
        for (String s : new String[]{"sl=de", "sl=auto"}) {
            f.answers.put(s + "&tl=en", CoreTest.gObj(english, "de", englishDict, "\"de\""));
            f.answers.put(s + "&tl=fa", CoreTest.gObj(persian, "de", persianDict, "\"de\""));
            f.answers.put(s + "&tl=de", CoreTest.gObj(w, "de", null, "\"de\""));
        }
        Engine e = new Engine(f);
        try {
            Resolver.Prepared p = r.prepare(w, chosen, null);
            return e.translate(p.text, p.source, Services.GOOGLE, 1);
        } finally {
            e.shutdown();
        }
    }

    private static String dict(String pos, String base, String... terms) {
        return "[{\"pos\":\"" + pos + "\",\"terms\":[\"" + String.join("\",\"", terms) + "\"],\"base_form\":\"" + base + "\"}]";
    }

    private static void noun(Lookup l, String word, String english, String how) {
        eq(word, l.query, how);
        eq(english, l.result(Lang.EN).text, how + ": its English");
        ok(how.contains("no group") || !l.result(Lang.EN).senses.isEmpty() && l.result(Lang.EN).senses.get(0).pos.equals("noun"), how + ": a noun's meanings first");
        ok(l.baseForm.isEmpty() || l.baseForm.equals(word), how + ": no form of a verb, got " + l.baseForm);
        ok(!Verbs.of(l).containsKey(Lang.DE), how + ": no verb forms");
        ok(r.nouns.lookup(l.query) != null, how + ": the noun list has its article");
        ok(!PersianVerbs.isVerbInfinitive(l.result(Lang.FA).text), how + ": no Persian verb, got " + l.result(Lang.FA).text);
    }

    private static void online() throws IOException {
        for (Lang chosen : new Lang[]{Lang.DE, null}) {
            String how = chosen == null ? " (automatic)" : " (German chosen)";
            // as the service answers "wand": the verb's group beside "wall"
            noun(asked("wand", chosen, "wall", dict("verb", "winden", "wind", "twist"), "دیوار", dict("verb", "winden", "پیچاندن")), "Wand", "wall", "wand" + how);
            noun(asked("wand", chosen, "wind", dict("verb", "winden", "wind", "twist"), "پیچاندن", dict("verb", "winden", "پیچاندن")), "Wand", "wall", "wand, all the verb" + how);
            noun(asked("wand", chosen, "wall", dict("noun", "Wand", "wall", "septum"), "دیوار", null), "Wand", "wall", "wand, the noun's group" + how);
            noun(asked("wand", chosen, "wall", null, "دیوار", null), "Wand", "wall", "wand, no group" + how);
            noun(asked("frage", chosen, "question", dict("noun", "Frage", "question", "issue"), "سوال", null), "Frage", "question", "frage" + how);
            noun(asked("reise", chosen, "journey", dict("noun", "Reise", "journey", "trip"), "سفر", null), "Reise", "journey", "reise" + how);
            noun(asked("schloss", chosen, "castle", dict("noun", "Schloss", "castle", "lock"), "قلعه", null), "Schloss", "castle", "schloss" + how);
            Lookup l = asked("stand", chosen, "stood", dict("noun", "Stand", "stand", "level"), "ایستاد", null);
            eq("stand stehen", l.query + " " + l.baseForm, "stand" + how);
            l = asked("habe", chosen, "have", dict("noun", "Habe", "possessions", "belongings"), "دارند", null);
            eq("habe haben", l.query + " " + l.baseForm, "habe" + how);
        }
        noun(asked("band", Lang.DE, "tape", dict("noun", "Band", "tape", "ribbon"), "نوار", null), "Band", "tape", "band (German chosen)");
        noun(asked("fall", Lang.DE, "case", dict("noun", "Fall", "case", "fall"), "مورد", null), "Fall", "case", "fall (German chosen)");
    }

    /** The backup service knows no word kinds and no base forms. */
    private static void backup() throws IOException {
        for (Lang chosen : new Lang[]{Lang.DE, null}) {
            CoreTest.Fake f = new CoreTest.Fake();
            f.googleDown = true;
            f.answers.put("langpair=de%7Cen", CoreTest.mm("wall", 200));
            f.answers.put("langpair=de%7Cfa", CoreTest.mm("دیوار", 200));
            Engine e = new Engine(f);
            try {
                Resolver.Prepared p = r.prepare("wand", chosen, null);
                Lookup l = e.translate(p.text, p.source, Services.GOOGLE, 1);
                eq("MyMemory", l.service, "the backup answered");
                eq("Wand wall دیوار", l.query + " " + l.result(Lang.EN).text + " " + l.result(Lang.FA).text, "wand from the backup");
                ok(!Verbs.of(l).containsKey(Lang.DE), "wand from the backup has no verb forms");
            } finally {
                e.shutdown();
            }
        }
    }

    /** A noun the lists do not decide: the service names it as the dictionary form. */
    private static void byTheService() {
        SmallNouns s = r.small;
        eq("Kante", s.read("kante", "Kante", true), "kante, whose dictionary form is Kante");
        eq(null, s.read("kante", "Kante", false), "not without a noun's meanings");
        eq(null, s.read("kante", "kanten", true), "nor for another word's form");
        eq(null, s.read("habe", "Habe", true), "habe stays, though the service says Habe");
        eq(null, s.read("stand", "Stand", true), "so does stand");
        eq(null, s.read("essen", "Essen", true), "and essen");
    }

    private static String row(String w, Lang explain) {
        SmallNouns.Other o = r.small.other(w, explain);
        return o == null ? "" : o.kind + " " + o.shown().replaceAll("[\u2068\u2069]", "");
    }

    /** The line that names the other word with the same letters. */
    private static void rows() {
        String[][] all = {{"Wand", "PAST winden (to wind)"}, {"Band", "PAST binden (to tie)"}, {"Schloss", "PAST schließen (to close)"},
                {"Frage", "FORM fragen (to ask)"}, {"Reise", "FORM reisen (to travel)"}, {"Fall", "FORM fallen (to fall)"},
                {"stand", "NOUN der Stand (stand)"}, {"macht", "NOUN die Macht (power)"}, {"essen", "NOUN das Essen (food)"},
                {"Essen", "VERB essen (to eat)"}, {"Laufen", "VERB laufen (to run)"}, {"Rücken", "VERB rücken (to move)"}, {"spiele", "PLURAL das Spiel (game)"}, {"fragen", "PLURAL die Frage (question)"},
                {"suchen", "PLURAL die Suche (search)"}, {"Wagen", "VERB wagen (to dare)"}, {"Klasse", "ADJECTIVE klasse (great)"},
                // nothing anybody needs: a word of its own beside a rare one, or no other word at all
                {"habe", ""}, {"hast", ""}, {"muss", ""}, {"Haus", ""}, {"winden", ""}, {"Licht", ""}, {"Kraft", ""}, {"Meister", ""}, {"laufen", ""},
                {"haus", ""}, {"wand", ""}, {"gut", ""}, {"scheiße", ""}, {"blas", ""}, {"weißer", ""}, {"der Stand", ""}, {"", ""}};
        for (String[] x : all) eq(x[1], row(x[0], Lang.EN), "the other word of \"" + x[0] + "\"");
        ok(row("Wand", Lang.FA).startsWith("PAST winden (پیچ"), "its meaning in Persian: " + row("Wand", Lang.FA));
        ok(r.small.other("Wand", Lang.EN).shown().endsWith("(\u2068to wind\u2069)"), "the meaning keeps its direction");
    }

    /** Both words of a line can be looked up, are not one card, and lead back to each other or to a verb. */
    private static void everyRow() {
        int n = 0;
        for (int i = 0; i < 20000 && i < de.size(); i++) {
            String small = de.word(i).toLowerCase(java.util.Locale.GERMAN);
            // as the pages have them: what is typed small, and with its capital
            for (String w : new String[]{typed(small, Lang.DE), Compounds.capital(small)}) {
                SmallNouns.Other o = r.small.other(w, Lang.EN);
                if (o == null) continue;
                n++;
                ok(!o.word.equals(w), w + " does not name itself");
                Dict.Entry e = r.deDict.exact(o.word);
                if (e == null || o.meaning.isEmpty()) eq("a meaning", o.shown(), w + ": the other word");
                // what the tap opens is that word, a noun where the line names one, also without internet
                Resolver.Prepared p = r.small.ownReading(o.word) ? asWritten(o.word) : r.prepare(o.word, Lang.DE, null);
                Lookup l = r.offline(p, false, 0);
                boolean noun = o.kind == SmallNouns.Kind.NOUN || o.kind == SmallNouns.Kind.PLURAL;
                eq(o.word + " " + noun, l == null ? null : l.query + " " + l.result(Lang.EN).senses.get(0).pos.equals("noun"), w + ": the page its line opens");
                if (o.word.equalsIgnoreCase(w) && o.kind == SmallNouns.Kind.NOUN && Answers.sameLetters(w, o.word))
                    eq("two cards", "one", w + " and " + o.word);
            }
        }
        ok(n > 500, "lines: " + n);
    }

    private static Resolver.Prepared asWritten(String w) {
        Resolver.Prepared p = new Resolver.Prepared();
        p.text = w;
        p.source = Lang.DE;
        return p;
    }

    /** Opened from its line, a card or a text a word is as it is written: rücken is the verb. */
    private static void asWritten() {
        for (String w : "rücken haken streifen schmerzen posten wagen laden husten schulden".split(" ")) {
            ok(r.small.ownReading(w), w + " can be opened as it is");
            Lookup l = r.offline(asWritten(w), false, 0);
            eq(w + " verb", l == null ? null : l.query + " " + l.result(Lang.EN).senses.get(0).pos, w + " as written");
            ok(!Answers.sameLetters(w, Compounds.capital(w)), w + " and " + Compounds.capital(w) + " are two words");
        }
        for (String w : "wand frage habe essen haus Rücken".split(" ")) ok(!r.small.ownReading(w), w + " is looked up as ever");
        ok(Answers.sameLetters("wand", "Wand"), "wand and Wand are one word");
    }

    private static File file() throws IOException {
        File f = File.createTempFile("small", ".json");
        f.delete();
        f.deleteOnExit();
        return f;
    }

    private static Lookup kept(String q, String english, String persian, String base) {
        return new Lookup(q, Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, english, new java.util.ArrayList<>()),
                new Lookup.Result(Lang.FA, persian, new java.util.ArrayList<>())), Services.NAMES[0], 1, "", base);
    }

    /** What an older version kept for "wand" is not shown for die Wand, and there is one card and one row for the two. */
    private static void recentAndCards() throws IOException {
        for (String w : "wand frage fall schloss".split(" ")) {
            String c = Compounds.capital(w);
            History h = new History(file());
            h.add(kept(w, "x", "y", "z"));
            Lookup old = Answers.kept(h, typed(w, Lang.DE), w, Lang.DE, r::germanCase);
            ok(old == null || r.small.keptAsForm(old.query), "the old answer for " + w + " is not shown again");
            ok(r.small.keptAsForm(w), w + " in Recent is read anew");
            h.add(kept(c, "a", "b", ""));
            List<Lookup> all = h.items();
            eq(1, all.size(), w + " and " + c + " are one row in Recent");
            eq(c, all.get(0).query, "the row is " + c);
            Lookup now = Answers.kept(h, typed(w, Lang.DE), w, Lang.DE, r::germanCase);
            eq(c, now == null ? null : now.query, c + " is found for " + w);
        }
        for (String w : "haus tisch stand habe rücken Wand".split(" ")) ok(!r.small.keptAsForm(w), w + " in Recent is shown as it was kept");
        // the dictionary's answer an older version showed for the rare small word (ei: "oh") is not the noun's; the
        // service's and one whose meaning was chosen stay without internet
        WordCheck.Lists lists = new WordCheck.Lists() {
            @Override public Words words(Lang l) {
                return l == Lang.EN ? en : l == Lang.DE ? de : null;
            }

            @Override public Nouns nouns() {
                return nouns;
            }

            @Override public Dict dict(Lang l) {
                return l == Lang.EN ? r.enDict : l == Lang.DE ? r.deDict : null;
            }

            @Override public Resolver resolver() {
                return r;
            }
        };
        for (String w : "ei not mensch power".split(" ")) {
            Lookup old = r.offline(asWritten(w), false, 0);
            eq(w, old == null ? null : old.query, w + " as an older version kept it");
            ok(LookupRun.keptAsForm(old, lists, false), w + ": the noun is shown instead");
            ok(!LookupRun.keptAsForm(kept(w, "x", "y", ""), lists, false), w + ": the service's answer stays");
        }
        ok(!LookupRun.keptAsForm(r.offline(r.prepare("Haus", Lang.DE, null), false, 0), lists, false), "Haus stays");
        // an older card "wand", saved with the verb's meaning, is the card of die Wand and keeps its reviews
        Notebook n = new Notebook(file());
        Notebook.grade(n.save(Lang.DE, "wand", "پیچاندن", "", 1000), Notebook.GOOD, 1000);
        ok(n.isSaved(Lang.DE, "Wand"), "the old card is found");
        n.save(Lang.DE, "Wand", "", "", 2000);
        eq(1, n.saved(null).size(), "no second card");
        eq(1, n.saved(null).get(0).reps, "its review is kept");
        // the two words of one line are two cards
        n.save(Lang.DE, "winden", "", "", 3000);
        n.save(Lang.DE, "stand", "", "", 3000);
        n.save(Lang.DE, "Stand", "", "", 3000);
        eq(4, n.saved(null).size(), "die Wand, winden, stand, der Stand");
    }

    /** Suggestions, and words written as German writes them: the noun list's compounds give no small word a capital. */
    private static void written() {
        for (String w : "leidtun haltbar industriell wiederverwenden habe stand essen".split(" ")) eq(w, r.germanCase(w), w + " stays small");
        eq("Ei", r.germanCase("ei"), "das Ei");
        eq("Mensch", r.germanCase("mensch"), "der Mensch");
        eq("Haus", r.germanCase("haus"), "das Haus");
        for (String w : "terrassentisch minibar handyvertrag handyverträge autoschlüsselanhänger balkonpflanzen handyhüllen".split(" ")) eq(Compounds.capital(w), r.germanCase(w), w + " is a compound noun");
        for (String w : "unhaltbar abwaschbar fettarm stundenweise".split(" ")) eq(w, r.germanCase(w), w + " only ends like a noun");
        eq("Wand", r.suggested("wand", false), "Wand is suggested");
        for (String w : "habe macht stand".split(" ")) eq(w, r.suggested(w, false), w + " is suggested small");
    }
}
