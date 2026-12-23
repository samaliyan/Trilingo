package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.8: numbers (typed or spoken as digits), German compounds (with a typo), how a search is read, the
 * dictionary form of inflected words, and a meaning for every search (with fake network answers).
 */
public final class ResolveTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL: " + what + " — expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String A = "app/src/main/assets/";
    static Resolver r;

    public static void main(String[] args) throws IOException {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict enDict = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        r = new Resolver(en, de, nouns, enDict, deDict);
        numbers();
        compounds();
        prepare();
        bases();
        offlineBase();
        persianVerbs();
        meaningChain();
        namePicture();
        spelling(en, de, Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt")));
        scanText();
        wordCards();
        tenseExamples();
        quiz(nouns);
        progress();
        senses();
        course(nouns);
        polish(nouns);
        gleich(nouns);
        gleiche();
        audit(en, de);
        misdetected(en, de);
        typoPicture();
        stockPicture();
        topics();
        failedSources();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void numbers() {
        eq(8L, Numbers.parse("8"), "ascii digit");
        eq(8L, Numbers.parse("۸"), "Persian digit");
        eq(8L, Numbers.parse("٨"), "Arabic digit");
        eq(1500L, Numbers.parse("1,500"), "group separator");
        eq(-1L, Numbers.parse("acht"), "a word is not digits");
        eq(-1L, Numbers.parse(""), "empty");
        eq("eight", Numbers.words(8, Lang.EN), "8 in English");
        eq("acht", Numbers.words(8, Lang.DE), "8 in German");
        eq("هشت", Numbers.words(8, Lang.FA), "8 in Persian");
        eq("twenty-one", Numbers.words(21, Lang.EN), "21 in English");
        eq("einundzwanzig", Numbers.words(21, Lang.DE), "21 in German");
        eq("بیست و یک", Numbers.words(21, Lang.FA), "21 in Persian");
        eq("zero", Numbers.words(0, Lang.EN), "0");
        eq("eighth", Numbers.ordinal(8, Lang.EN), "ordinal");
        eq(8L, Numbers.valueOf("acht"), "number word back to its value");
        eq(8L, Numbers.parse("8."), "8. (German for 8th) is a number");
        eq(8L, Numbers.valueOf("هشت"), "Persian number word back");
        eq("drei Komma fünf", Numbers.decimalWords("3,5", Lang.DE), "decimal in German");
        eq("three point five", Numbers.decimalWords("3.5", Lang.EN), "decimal in English");
        eq("سه ممیز پنج", Numbers.decimalWords("۳٫۵", Lang.FA), "Persian decimal");
        eq(null, Numbers.decimalWords("1.000", Lang.EN), "1.000 is a thousand, not a decimal");
        eq(null, Numbers.decimalWords("abc", Lang.EN), "not a number");

        // "8" spoken in Persian: the words, the language known, a lookup with all three
        Resolver.Prepared p = r.prepare("8", null, Lang.FA);
        eq("هشت", p.text, "spoken 8 is read as هشت");
        eq(Lang.FA, p.source, "spoken 8 is Persian");
        eq(8L, p.number, "its value");
        Lookup l = r.offline(p, false, 1);
        ok(l != null, "a number never needs the network");
        eq(Resolver.NUMBER, l.service, "service of a number");
        eq("eight", result(l, Lang.EN), "8 → eight");
        eq("acht", result(l, Lang.DE), "8 → acht");
        // typed in the German field
        p = r.prepare("8", Lang.DE, null);
        eq("acht", p.text, "8 with German chosen");
        // no language at all: Persian (the user's own) is the default
        p = r.prepare("۸", null, null);
        eq("هشت", p.text, "Persian digits typed");
        // a number in words
        p = r.prepare("چهل و دو", null, null);
        eq(42L, p.number, "چهل و دو is the number 42");
        eq(Lang.FA, p.source, "in Persian");
        p = r.prepare("einundzwanzig", null, null);
        eq(21L, p.number, "einundzwanzig is 21");
        eq(Lang.DE, p.source, "in German");
        p = r.prepare("acht", null, null);
        eq(-1L, p.number, "a small number word stays a word (die Acht)");
        eq(1990L, Numbers.ofEnglish(Numbers.words(1990, Lang.EN)), "English words of any size back to digits");
        eq(1990L, Numbers.valueOfLookup(Resolver.number(1990, Lang.FA, 1)), "the value of a number lookup");
        eq(-1L, Numbers.ofEnglish("house"), "not a number");
        eq("سی‌ام", Numbers.ordinal(30, Lang.FA), "30th in Persian: سی‌ام, not سیم");
        eq("بیستم", Numbers.ordinal(20, Lang.FA), "20th in Persian");
        eq("سی و یکم", Numbers.ordinal(31, Lang.FA), "31st in Persian");
        eq("millionste", Numbers.ordinal(1_000_000, Lang.DE), "the millionth");
        eq("zweimillionste", Numbers.ordinal(2_000_000, Lang.DE), "the two millionth");
        eq("eine Million erste", Numbers.ordinal(1_000_001, Lang.DE), "1,000,001st");
        eq(100L, Numbers.ofEnglish("hundred"), "hundred alone");
        eq(1000L, Numbers.ofEnglish("thousand"), "thousand alone");
        eq(100L, Numbers.ofEnglish("a hundred"), "a hundred");
        eq(105L, Numbers.ofEnglish("one hundred and five"), "with and");
        eq(-1L, Numbers.ofEnglish("a"), "a alone is no number");
        eq(100L, Numbers.valueOf("hundert"), "hundert");
        eq(1000L, Numbers.valueOf("tausend"), "tausend");
        eq(2000L, Numbers.valueOf("zweitausend"), "zweitausend");
        eq(102L, Numbers.valueOf("hundertzwei"), "hundertzwei");
        eq(30L, Numbers.valueOf("dreissig"), "dreissig (ss for ß)");
        eq(30L, Numbers.valueOf("dreißig"), "dreißig");
        eq(105L, Numbers.valueOf("one hundred and five"), "one hundred and five");
        eq(Lang.DE, Numbers.languageOf("zweitausend", 2000), "zweitausend is German");
        eq(-1L, Numbers.valueOf("Jahrtausend"), "not a number");
        // a decimal
        p = r.prepare("3,5", Lang.DE, null);
        eq("drei Komma fünf", p.text, "3,5 with German chosen");
        l = r.offline(p, false, 1);
        eq("three point five", result(l, Lang.EN), "3,5 in English");
    }

    static void compounds() {
        eq(null, r.compounds.split("Couchsurfing", true), "Couchsurfing is not Couch + Sur + fing");
        ok(r.compounds.split("Lieblingsplatz", true) != null, "Lieblingsplatz still splits");
        List<Spelling.Candidate> far = Spelling.candidates(r.de, "liblingsplaz", 2);
        ok(!far.isEmpty() && far.get(0).word.equals("Lieblingsplatz") && far.get(0).cost < 0.85, "liblingsplaz: two typos, still found");
        Compounds c = r.compounds;
        Compounds.Split s = c.split("marketingassitentin");
        ok(s != null, "a compound with a typo is split");
        if (s != null) {
            eq("Marketingassistentin", s.word, "typo in a part is fixed, noun capital");
            ok(s.corrected, "marked as corrected");
            eq(2, s.parts.size(), "two parts");
            eq("Marketing", s.parts.get(0).base, "first part");
            eq("Assistentin", s.parts.get(1).base, "second part");
            eq("Marketingassistent", s.male, "the male form");
            Lookup l = c.lookup(s, 1);
            eq(Compounds.SERVICE, l.service, "offline translation from the parts");
            ok(result(l, Lang.EN).contains("marketing") && result(l, Lang.EN).contains("assistant"),
                    "English from the parts: " + result(l, Lang.EN));
            ok(!result(l, Lang.FA).isEmpty(), "Persian from the parts");
        }
        s = c.split("Haustür", true);
        ok(s != null && s.parts.size() == 2 && s.parts.get(0).base.equals("Haus"), "Haustür = Haus + Tür");
        s = c.split("Bundesregierung", true);
        ok(s != null && s.parts.get(0).base.equals("Bund"), "Bundes- is Bund with a link");
        eq(null, c.split("Freundschaft", true), "-schaft is a suffix, not a word");
        eq(null, c.split("Gesundheit"), "a known word is not changed");
        eq(null, c.split("Haus"), "a short known word");
        eq(null, c.split("xqzvbn"), "nonsense is not a compound");
        eq(null, c.split("Schmeterling"), "one typo in a known word is not a compound (Schmetterling)");
        // no confident correction of a short part or of ae/oe/ue typed for an umlaut
        s = c.split("Wlanpasswort");
        ok(s == null || !s.corrected, "Wlanpasswort is not Planpasswort");
        s = c.split("Duesseldorf");
        ok(s == null || !s.corrected, "Duesseldorf is not Dusseldorf");
        // a last part in -in that is a word of its own (der Termin) is no female form
        s = c.split("Arzttermin", true);
        ok(s != null && s.male.isEmpty(), "Arzttermin has no male form" + (s == null ? "" : ": " + s.male));
        // a typo that only looks like a compound of a word form and a rare noun is not that compound: bestalen
        // (meant bestellen) is not best + Alen, whose meaning (an old measure) was shown as the typed word's
        for (String[] t : new String[][]{{"bestalen", "bestellen"}, {"Bestalen", "bestellen"},
                {"dareber", "darüber"}, {"unsaren", "unseren"}}) {
            eq(null, c.split(t[0]), t[0] + " is no compound");
            eq(null, c.split(t[0], true), t[0] + " is no compound, also for its meaning");
            Resolver.Prepared p = r.prepare(t[0], Lang.DE, null);
            eq(null, p.split, t[0] + ": no parts");
            eq(t[0], p.text, t[0] + ": not silently replaced");
            ok(!p.corrected, t[0] + ": not shown as a sure correction");
            eq(t[1], p.hint, t[0] + ": Did you mean");
            eq(t[1], r.prepare(t[0], null, null).hint, t[0] + ": Did you mean, automatic");
        }
        ok(!r.bases("bestalen", Lang.DE).contains("Alen"), "bestalen is not explained as Alen: " + r.bases("bestalen", Lang.DE));
        // compounds of weak parts that are no typo still split; strong ones are not checked
        ok(c.split("Marketingassistentin") != null, "Marketingassistentin still splits");
        eq(null, c.typoOf("Marketingassistentin"), "a real compound is no typo");
        eq(null, c.typoOf("Bundesregierung"), "a known word is no typo");
        // a pronoun in front makes a split doubtful (uns + Aren), but words that really start so stay as they are
        for (String w : new String[]{"meinerseits", "unsererseits", "Wirgefühl", "Ichform", "Ihresgleichen",
                "unsrigen", "Undankbarkeit", "Dieselmotor", "Esszimmerstuhl", "Meinetwegen"}) {
            eq(null, c.typoOf(w), w + " is no typo");
        }
        // inflected forms of known words and of compounds of common words are no typos (1.79 review)
        for (String w : new String[]{"Zeitungsartikeln", "Quadratmetern", "Fahrgästen", "Fachleuten", "übersetzte",
                "eintrugen", "zurückkamen", "kennzeichnet", "vorkamen", "Sprachstunde", "Fahrgarten"}) {
            eq(null, c.typoOf(w), w + " is no typo");
        }
    }

    static void prepare() {
        Resolver.Prepared p = r.prepare("marketingassitentin", null, null);
        eq("marketingassitentin", p.text, "a compound with a typo is looked up as typed");
        eq("Marketingassistentin", p.hint, "the corrected compound is offered");
        ok(!p.corrected, "not replaced");
        p = r.prepare("Marketingassistentin", null, null);
        eq(Lang.DE, p.source, "a compound is German");
        ok(p.split != null, "with its parts");
        eq(Lang.DE, r.guess("Marketingassistentin"), "guessed as German, not English");
        p = r.prepare("house", null, null);
        eq("house", p.text, "an ordinary word is untouched");
        eq(-1L, p.number, "not a number");
        ok(r.isWord(Lang.DE, "Marketingassistentin"), "a compound is a real word for Review");
        p = r.prepare("z.B.", null, null);
        eq("zum Beispiel", p.text, "an abbreviation is written out");
        eq(Lang.DE, p.source, "z.B. is German");
        p = r.prepare("e.g.", null, null);
        eq("for example", p.text, "e.g.");
        p = r.prepare("Schmeterling", null, null);
        eq("Schmeterling", p.text, "a typo in a whole word is left for the spelling suggestion");
        ok(r.isWord(Lang.DE, "Haus"), "a word is a word");
        ok(!r.isWord(Lang.DE, "xqzvbn"), "nonsense is not");
    }

    /** 1.96: without internet an inflected form shows its base form's entry (habe → haben), said so. */
    static void offlineBase() {
        String[][] cases = {{"habe", "haben", "DE"}, {"ging", "gehen", "DE"}, {"Häuser", "Haus", "DE"}, {"Kindern", "Kind", "DE"},
                {"machst", "machen", "DE"}, {"went", "go", "EN"}, {"children", "child", "EN"},
                {"رفتم", "رفتن", "FA"}, {"کتاب‌ها", "کتاب", "FA"}};
        for (String[] c : cases) {
            Lookup l = r.offlineBase(c[0], null, 0);
            eq(c[1], l == null ? null : Text.clean(l.query), "offline base of " + c[0]);
            eq(c[2], l == null ? null : l.source.name(), "offline base language of " + c[0]);
        }
        // chosen language: an English form read as English, though German has a word like it
        Lookup kinder = r.offlineBase("Kinder", Lang.DE, 0);
        eq("Kind", kinder == null ? null : Text.clean(kinder.query), "offline base of Kinder as German");
        eq(null, r.offlineBase("quokka", null, 0), "no base for an unknown word");
        // a verb and its prefix are one verb; other words side by side are no form of one
        Lookup anrufen = r.offlineBase("rufe an", null, 0);
        eq("anrufen", anrufen == null ? null : anrufen.query, "offline base of rufe an");
        eq(null, r.offlineBase("Haus Garten", null, 0), "no base for two words");
        eq(null, r.offlineBase("", null, 0), "no base for nothing");
    }

    static void bases() {
        ok(r.bases("Häuser", Lang.DE).contains("Haus"), "plural → singular: " + r.bases("Häuser", Lang.DE));
        ok(r.bases("ging", Lang.DE).contains("gehen"), "past → infinitive: " + r.bases("ging", Lang.DE));
        ok(r.bases("gegangen", Lang.DE).contains("gehen"), "participle → infinitive");
        eq("fahren", r.bases("gefahren", Lang.DE).get(0), "gefahren → fahren first, not die Gefahr");
        eq("aufstehen", r.bases("aufgestanden", Lang.DE).get(0), "separable participle");
        eq("anfangen", r.bases("angefangen", Lang.DE).get(0), "angefangen → anfangen");
        eq("aufstehen", r.bases("aufzustehen", Lang.DE).get(0), "zu-form");
        ok(r.bases("Marketingassistentin", Lang.DE).contains("Assistentin")
                || r.bases("Marketingassistentin", Lang.DE).contains("Assistent"), "compound → its last part");
        ok(r.bases("went", Lang.EN).contains("go"), "went → go: " + r.bases("went", Lang.EN));
        ok(r.bases("houses", Lang.EN).contains("house"), "houses → house");
        ok(r.bases("کتاب‌ها", Lang.FA).contains("کتاب"), "Persian plural: " + r.bases("کتاب‌ها", Lang.FA));
        ok(r.bases("رفتم", Lang.FA).contains("رفتن"), "Persian past: " + r.bases("رفتم", Lang.FA));
        eq("verstehen", r.bases("verstanden", Lang.DE).get(0), "verstanden → verstehen, not der Verstand");
        eq("umziehen", r.bases("umgezogen", Lang.DE).get(0), "umgezogen → umziehen");
        String[][] en = {{"children", "child"}, {"mice", "mouse"}, {"men", "man"}, {"women", "woman"}, {"feet", "foot"},
                {"teeth", "tooth"}, {"better", "good"}, {"best", "good"}, {"worse", "bad"}, {"happiest", "happy"},
                {"bigger", "big"}, {"colour", "color"}};
        for (String[] x : en) ok(r.bases(x[0], Lang.EN).contains(x[1]), x[0] + " → " + x[1] + ": " + r.bases(x[0], Lang.EN));
        ok(!r.bases("running", Lang.EN).contains("rune"), "running → run, not rune: " + r.bases("running", Lang.EN));
        ok(r.bases("running", Lang.EN).contains("run"), "running → run");
        ok(r.bases("making", Lang.EN).contains("make"), "making → make still");
        ok(!r.bases("مرسی", Lang.FA).contains("مرس"), "مرسی is not مرس + ی: " + r.bases("مرسی", Lang.FA));
        ok(!r.bases("بیمارستان", Lang.FA).contains("بیمارست"), "بیمارستان is not بیمارست + ان");
        ok(!r.bases("ننه", Lang.FA).contains("نهادن"), "ننه is no verb: " + r.bases("ننه", Lang.FA));
        ok(!r.bases("بنام", Lang.FA).contains("نامیدن"), "بنام is no verb");
        ok(r.bases("نرفتم", Lang.FA).contains("رفتن"), "نرفتم → رفتن");
        ok(!r.bases("numbre", Lang.EN).contains("number"), "numbre is a typo, not British");
        ok(r.bases("centre", Lang.EN).contains("center"), "centre → center");
        List<String[]> g = r.glossary("Ich habe einen Hund", Lang.DE, 10);
        boolean dog = false;
        for (String[] x : g) dog |= x[0].equalsIgnoreCase("Hund");
        ok(dog, "the words of a sentence are explained");
    }

    static void persianVerbs() {
        eq("رفتن", PersianVerbs.infinitiveOf("رفتم"), "past form");
        eq("رفتن", PersianVerbs.infinitiveOf("می‌روم"), "present form");
        eq("خوردن", PersianVerbs.infinitiveOf("نمی‌خورد"), "negative present");
        eq(null, PersianVerbs.infinitiveOf("کتاب"), "not a verb");
    }

    /** Fake network: only the listed URL parts answer, everything else is "no such page". */
    static MeaningSource.Fetch fake(String... pairs) {
        return url -> {
            for (int i = 0; i < pairs.length; i += 2)
                if (pairs[i].startsWith("$") ? url.endsWith(pairs[i].substring(1)) : url.contains(pairs[i])) return pairs[i + 1];
            return "";
        };
    }

    /** Like {@link #fake}, but every address containing {@code part} fails with {@code msg} ("HTTP 503"). */
    static MeaningSource.Fetch failing(String part, String msg, MeaningSource.Fetch other) {
        return url -> {
            if (url.contains(part)) throw new IOException(msg);
            return other.get(url);
        };
    }

    /** True when loading throws (nothing to show and a source did not answer: the screen offers to try again). */
    static boolean loadFails(Lookup l, MeaningSource.Fetch net) {
        try {
            MeaningSource.load(l, net, r);
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * A source that did not answer (busy, offline, a Wiktionary error answer) is not "no entry": the empty
     * meaning is not kept. A source that refuses for good (a bad Pixabay key) is "no picture".
     */
    static void failedSources() throws IOException {
        // Wiktionary answers an error with HTTP 200: only a missing page means "no entry"
        eq("", Meaning.wikitext("{\"error\":{\"code\":\"missingtitle\",\"info\":\"The page you specified doesn't exist.\"}}"),
                "missing page: no entry");
        eq("", Meaning.wikitext("{\"error\":{\"code\":\"invalidtitle\"}}"), "invalid title: no entry");
        eq("x", Meaning.wikitext("{\"parse\":{\"title\":\"X\",\"wikitext\":\"x\"}}"), "a page's wikitext");
        eq("", Meaning.wikitext("not json"), "not an answer: empty");
        for (String code : new String[]{"maxlag", "ratelimited", "readonly", "internal_api_error_DBQueryError"}) {
            boolean thrown = false;
            try {
                Meaning.wikitext("{\"error\":{\"code\":\"" + code + "\"}}");
            } catch (IOException e) {
                thrown = true;
            }
            ok(thrown, "wiki error " + code + " is a failure");
        }
        String maxlag = "{\"error\":{\"code\":\"maxlag\",\"info\":\"Waiting for a database server\"}}";
        ok(loadFails(lookup("Hund", Lang.DE, "dog", "سگ"), fake("wiktionary", maxlag)),
                "German word, Wiktionary busy: a failure, not \"no meaning\"");
        ok(!loadFails(lookup("Xyzwort", Lang.DE, "go", "رفتن"),
                fake("wiktionary", "{\"error\":{\"code\":\"missingtitle\"}}")), "missing page: no meaning, no failure");

        // Wikipedia busy for a name: not "no explanation"
        ok(loadFails(lookup("Berlin", Lang.EN, "Berlin", "برلین"), failing("wikipedia.org", "HTTP 503", fake())),
                "Wikipedia busy: a failure");
        ok(!loadFails(lookup("Berlin", Lang.EN, "Berlin", "برلین"), fake()), "no article (404): no failure");

        // a sentence offline: not "No explanation found"
        ok(loadFails(lookup("Ich habe einen Hund", Lang.DE, "I have a dog", "من یک سگ دارم"),
                failing("https://", "timeout", fake())), "sentence offline: a failure");

        // what counts as "try again later"
        ok(MeaningSource.temporary(new IOException("HTTP 429")), "429 is for now");
        ok(MeaningSource.temporary(new IOException("HTTP 503")), "503 is for now");
        ok(MeaningSource.temporary(new java.net.SocketTimeoutException("timeout")), "a timeout is for now");
        ok(!MeaningSource.temporary(new IOException("HTTP 400")), "400 (bad key) is for good");
        ok(!MeaningSource.temporary(new IOException("HTTP 403")), "403 is for good");

        // Pixabay refusing the key: no picture, and the meaning is kept; too many requests: tried again
        Lookup fl = new Lookup("fleißig", Lang.DE, java.util.Arrays.asList(
                new Lookup.Result(Lang.EN, "diligent", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "سخت‌کوش", new ArrayList<>())), "Google", 0);
        StockPhotos.key = "k";
        StockPhotos.unsplashKey = "";
        Meaning m = new Meaning(Lang.DE, "fleißig");
        MeaningSource.stockPhoto(m, fl, null, failing("pixabay.com", "HTTP 400", fake()));
        ok(!m.incomplete && m.image.isEmpty(), "Pixabay 400: no picture, complete");
        m = new Meaning(Lang.DE, "fleißig");
        MeaningSource.stockPhoto(m, fl, null, failing("pixabay.com", "HTTP 429", fake()));
        ok(m.incomplete, "Pixabay 429: tried again");
        StockPhotos.key = "";

        // a compound's last part's picture only when the word is a kind of it (Einfluss · influence: no river)
        ok(MeaningSource.kindOfLastPart("table lamp", "Lampe", r), "Tischlampe · table lamp: a lamp");
        java.util.List<Lookup.Sense> noSenses = new java.util.ArrayList<>();
        ok(MeaningSource.sensitive(new Lookup("Selbstmord", Lang.DE, java.util.Arrays.asList(new Lookup.Result(Lang.EN, "suicide", noSenses)), "t", 0, "", "")),
                "Selbstmord · suicide: no picture");
        ok(MeaningSource.sensitive(new Lookup("corpses", Lang.EN, new java.util.ArrayList<>(), "t", 0, "", "")), "corpses: no picture");
        ok(!MeaningSource.sensitive(new Lookup("Hahn", Lang.DE, java.util.Arrays.asList(new Lookup.Result(Lang.EN, "rooster", noSenses)), "t", 0, "", "")),
                "Hahn · rooster: a picture");
        ok(!MeaningSource.sensitive(new Lookup("house", Lang.EN, new java.util.ArrayList<>(), "t", 0, "", "")), "house: a picture");
        ok(MeaningSource.kindOfLastPart("front doors", "Tür", r), "Haustüren · front doors: doors");
        ok(!MeaningSource.kindOfLastPart("influence", "Fluss", r), "Einfluss · influence: not a river");
        ok(!MeaningSource.kindOfLastPart(null, "Lampe", r), "no English: no last part's picture");
        // a thing: a photo tagged with the word comes before Wikipedia's first picture (Snow → a train in the snow)
        StockPhotos.key = "k";
        Lookup snow = new Lookup("snow", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.DE, "Schnee", new ArrayList<>(java.util.List.of(new Lookup.Sense("noun", new ArrayList<>(java.util.List.of("Schnee")))))),
                new Lookup.Result(Lang.FA, "برف", new ArrayList<>(java.util.List.of(new Lookup.Sense("noun", new ArrayList<>(java.util.List.of("برف"))))))), "Google", 0);
        MeaningSource.Fetch pix = url -> url.contains("pixabay.com")
                ? "{\"hits\":[{\"webformatURL\":\"https://cdn.pixabay.com/snow.jpg\",\"tags\":\"snow, winter, tree\"}]}" : "";
        m = new Meaning(Lang.EN, "snow");
        m.image = "https://upload.wikimedia.org/train.jpg";
        m.imageSource = "Wikipedia";
        MeaningSource.picture(m, snow, pix, null, r);
        eq("https://cdn.pixabay.com/snow.jpg", m.image, "snow: the tagged photo, not Wikipedia's train");
        // no photo tagged so: Wikipedia's picture stays
        m = new Meaning(Lang.EN, "snow");
        m.image = "https://upload.wikimedia.org/train.jpg";
        m.imageSource = "Wikipedia";
        MeaningSource.picture(m, snow, url -> url.contains("pixabay.com") ? "{\"hits\":[]}" : "", null, r);
        eq("https://upload.wikimedia.org/train.jpg", m.image, "snow: no photo found, Wikipedia's stays");
        StockPhotos.key = "";

        // a Pixabay picture's address lasts a day: a kept meaning with one expires after 20 hours
        m = new Meaning(Lang.DE, "fleißig");
        m.imageSource = StockPhotos.SOURCE;
        m.loadedAt = 1_000_000L;
        ok(!m.expired(1_000_000L + 19L * 3600 * 1000), "19 hours: still good");
        ok(m.expired(1_000_000L + 21L * 3600 * 1000), "21 hours: loaded again");
        m.imageSource = "Wikipedia";
        ok(!m.expired(1_000_000L + 100L * 3600 * 1000), "a Wikimedia picture does not expire");

        // the User-Agent names the app's version
        String ua = Meaning.UA;
        ok(ua.startsWith("Trilingo") && !ua.contains("1.6"), "default User-Agent without an old version: " + ua);
        Meaning.setVersion("2.3");
        eq("Trilingo/2.3 (https://github.com/samaliyan/Trilingo)", Meaning.UA, "User-Agent with the version");
        Meaning.setVersion("");
        eq("Trilingo/2.3 (https://github.com/samaliyan/Trilingo)", Meaning.UA, "no version: unchanged");
        Meaning.UA = ua;

        // the translation services: "nothing for this word" is for good, a refusal or timeout is not
        ok(new Engine.Failure(false, new IOException("empty answer")).emptyAnswer(), "empty answer: for good");
        Engine.Failure f = new Engine.Failure(false, new IOException("HTTP 429"));
        ok(!f.emptyAnswer(), "429: for now");
        f.addSuppressed(new IOException("empty answer"));
        ok(f.emptyAnswer(), "the second service had nothing");
        ok(!new Engine.Failure(true, new IOException("empty answer")).emptyAnswer(), "offline: for now");
    }

    static String drawing(int id, String keyword, String cats) {
        StringBuilder k = new StringBuilder();
        for (String w : keyword.split(",")) k.append(k.length() > 0 ? "," : "").append("{\"keyword\":\"").append(w).append("\",\"type\":3}");
        StringBuilder c = new StringBuilder();
        for (String w : cats.split(",")) c.append(c.length() > 0 ? "," : "").append('"').append(w).append('"');
        return "{\"_id\":" + id + ",\"sex\":false,\"violence\":false,\"keywords\":[" + k + "],\"categories\":[" + c + "],\"tags\":[]}";
    }

    /**
     * anzeihen, translated by the service with "Did you mean anziehen": the drawing of anziehen. One drawing
     * search that fails costs only its own word, and the meaning is marked to be tried again.
     */
    static void topics() throws IOException {
        Topics t = Topics.read(new java.io.FileInputStream(A + "topics.txt"));
        ok(t.all.size() >= 25, "many groups: " + t.all.size());
        for (Topics.Topic x : t.all) {
            ok(!x.words.isEmpty(), "group has words: " + x.id);
            for (Topics.Word w : x.words)
                for (Lang l : Lang.values()) ok(w.in(l) != null && !w.in(l).isEmpty(), x.id + " word in " + l);
            if (x.kind == Topics.Kind.COLOR) for (Topics.Word w : x.words) ok(w.extra.matches("#[0-9A-Fa-f]{6}"), "colour " + w.in(Lang.EN));
        }
        List<Topics.Hit> mi = t.find("Mittwoch", Lang.DE);
        eq(1, mi.size(), "Mittwoch: one group");
        eq("weekdays", mi.get(0).topic.id, "Mittwoch is a weekday");
        eq(7, mi.get(0).topic.words.size(), "seven days");
        eq("Wednesday", mi.get(0).word.in(Lang.EN), "its English");
        eq("weekdays", t.find("mittwoch", Lang.DE).get(0).topic.id, "lower case");
        eq("weekdays", t.find("der Mittwoch", Lang.DE).get(0).topic.id, "with article");
        eq("colors", t.find("بنفش", Lang.FA).get(0).topic.id, "بنفش is a colour");
        eq("weekdays", t.find("سه شنبه", Lang.FA).get(0).topic.id, "Persian with a space for the half space");
        eq("months", t.find("März", Lang.DE).get(0).topic.id, "März");
        eq(2, t.find("orange", Lang.EN).size(), "orange: colour and fruit");
        eq(0, t.find("Haustür", Lang.DE).size(), "no group");
        eq(0, t.find("may", Lang.EN).size(), "may (the verb) is not the month");
        eq("months", t.find("May", Lang.EN).get(0).topic.id, "May is");
        eq("weekdays", t.find("monday", Lang.EN).get(0).topic.id, "monday in small letters is still a day");
        // the lookup: typed word, else a translation shown
        Lookup wed = new Lookup("Mittwoch", Lang.DE, java.util.Arrays.asList(
                new Lookup.Result(Lang.EN, "Wednesday", new ArrayList<>())), "Google", 0);
        ok(t.drawn(wed) != null && t.drawn(wed).topic.kind == Topics.Kind.WEEK, "Mittwoch is drawn as a week");
        Lookup typo = new Lookup("purpel", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.DE, "lila", new ArrayList<>())), "Google", 0);
        eq("colors", t.find(typo).get(0).topic.id, "found through the translation");
        Lookup or = new Lookup("orange", Lang.EN, new ArrayList<>(), "Google", 0);
        eq(null, t.drawn(or), "orange is also a fruit: not drawn as a colour only");
        // each group once: پا is leg and foot (Body), Morgen is morning and (lower case) tomorrow
        eq(1, t.find("پا", Lang.FA).size(), "پا: Body once");
        eq(1, t.find(new Lookup("پا", Lang.FA, new ArrayList<>(), "Google", 0)).size(), "پا looked up: one pill");
        eq(1, t.find("Morgen", Lang.DE).size(), "Morgen: Times of day once");
        Lookup viaFa = new Lookup("paa", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.FA, "پا", new ArrayList<>())), "Google", 0);
        eq(1, t.find(viaFa).size(), "through a translation: one pill");
        // English words with other common meanings: the group only for the meaning shown
        Lookup dateDay = new Lookup("date", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.FA, "تاریخ", new ArrayList<>()),
                new Lookup.Result(Lang.DE, "das Datum", new ArrayList<>())), "Google", 0);
        eq(0, t.find(dateDay).size(), "date (Datum) is not Fruit");
        Lookup dateFruit = new Lookup("date", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.FA, "خرما", new ArrayList<>())), "Google", 0);
        eq("fruits", t.find(dateFruit).isEmpty() ? null : t.find(dateFruit).get(0).topic.id, "date (خرما) is");
        Lookup right = new Lookup("right", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.DE, "richtig", new ArrayList<>())), "Google", 0);
        eq(0, t.find(right).size(), "right (richtig) is not a direction");
        Lookup back = new Lookup("back", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.FA, "عقب", new ArrayList<>())), "Google", 0);
        eq(0, t.find(back).size(), "back (عقب) is not behind of Directions");
        Lookup spring = new Lookup("spring", Lang.EN, java.util.Arrays.asList(
                new Lookup.Result(Lang.DE, "der Frühling", new ArrayList<>())), "Google", 0);
        eq("seasons", t.find(spring).isEmpty() ? null : t.find(spring).get(0).topic.id, "spring (Frühling) is a season");
        eq("colors", t.find(new Lookup("light blue", Lang.EN, new ArrayList<>(), "Google", 0)).get(0).topic.id, "light blue is a colour");
        eq("opposites", t.find(new Lookup("hell", Lang.DE, new ArrayList<>(), "Google", 0)).get(0).topic.id, "German hell still is");
        eq("body", t.find(new Lookup("Rücken", Lang.DE, new ArrayList<>(), "Google", 0)).get(0).topic.id, "German Rücken still is");
        // two words for one: both find it; the first is looked up
        eq("family", t.find("دایی", Lang.FA).get(0).topic.id, "دایی is family");
        eq("uncle", t.find("عمو", Lang.FA).get(0).word.in(Lang.EN), "عمو is uncle");
        eq("عمو", t.find("دایی", Lang.FA).get(0).word.bare(Lang.FA), "looked up as عمو");
        eq("cousin", t.find("Cousine", Lang.DE).get(0).word.in(Lang.EN), "die Cousine is cousin");
        eq("Cousin", t.find("Cousine", Lang.DE).get(0).word.bare(Lang.DE), "looked up as Cousin");
        eq("kind", t.find("مهربان", Lang.FA).get(0).word.in(Lang.EN), "مهربان is kind");
        eq("weekdays", t.find("پنجشنبه", Lang.FA).get(0).topic.id, "پنج‌شنبه also without the half space");
        // every Persian word (each of two) is written in Persian letters
        for (Topics.Topic x : t.all)
            for (Topics.Word w : x.words)
                for (String f : Topics.forms(w.in(Lang.FA)))
                    ok(!f.isEmpty() && !f.matches(".*[A-Za-z].*"), "Persian of " + w.in(Lang.EN) + ": " + f);
        // a drawn word gets no photo, not even the dictionary's own
        Topics.set(t);
        Meaning m = new Meaning(Lang.DE, "Mittwoch");
        m.image = "https://upload.wikimedia.org/odin.jpg";
        MeaningSource.picture(m, wed, url -> { throw new IOException("no network needed"); }, r::germanCase, r);
        eq("", m.image, "Mittwoch: no photo, the app draws the week");
        Topics.set(null);
    }

    static String hit(String url, String tags) {
        return "{\"type\":\"photo\",\"webformatURL\":\"" + url + "\",\"tags\":\"" + tags + "\"}";
    }

    static void stockPicture() {
        java.util.Map<String, String> pages = new java.util.HashMap<>();
        Lookup fl = new Lookup("fleißig", Lang.DE, java.util.Arrays.asList(
                new Lookup.Result(Lang.EN, "diligent", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "سخت‌کوش", new ArrayList<>())), "Google", 0);
        MeaningSource.Fetch net = url -> {
            String p = pages.get(url);
            return p == null ? "" : p;
        };
        StockPhotos.key = "";
        Meaning m = new Meaning(Lang.DE, "fleißig");
        MeaningSource.picture(m, fl, net, r::germanCase, r);
        eq("", m.image, "no key: no Pixabay");
        StockPhotos.key = "k";
        pages.put(StockPhotos.searchUrl(Lang.DE, "fleißig"), "{\"hits\":[" + hit("https://cdn.pixabay.com/hands.jpg", "hände, arbeit")
                + "," + hit("https://cdn.pixabay.com/ai.jpg", "fleißig, fleißige frau, ai generiert")
                + "," + hit("https://cdn.pixabay.com/far.jpg", "frau, arbeit, fleißig, büro")
                + "," + hit("https://cdn.pixabay.com/bees.jpg", "bienen, fleißig, arbeit, frühling") + "]}");
        m = new Meaning(Lang.DE, "fleißig");
        MeaningSource.picture(m, fl, net, r::germanCase, r);
        eq("https://cdn.pixabay.com/bees.jpg", m.image, "fleißig: the photo tagged fleißig, not by an AI");
        eq(StockPhotos.SOURCE, m.imageSource, "credited to Pixabay");
        // demütig (humble): a woman jumping with an umbrella, tagged demütig as its third tag, is not taken; the
        // third tag is enough only when the photo is also tagged with the translation
        Lookup dm = new Lookup("demütig", Lang.DE, java.util.Arrays.asList(
                new Lookup.Result(Lang.EN, "humble", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "فروتن", new ArrayList<>())), "Google", 0);
        pages.put(StockPhotos.searchUrl(Lang.DE, "demütig"), "{\"hits\":[" + hit("https://cdn.pixabay.com/jump.jpg", "frau, regenschirm, demütig, springen") + "]}");
        m = new Meaning(Lang.DE, "demütig");
        MeaningSource.picture(m, dm, net, r::germanCase, r);
        eq("", m.image, "demütig: not a photo where the word is only the third tag");
        String jump = "{\"hits\":[" + hit("https://cdn.pixabay.com/pray.jpg", "gebet, hände, demütig, humble") + "]}";
        eq("https://cdn.pixabay.com/pray.jpg", StockPhotos.best(jump, "demütig", 2, "humble"), "third tag with the translation tagged too");
        eq("", StockPhotos.best(jump, "demütig", 2, null), "third tag alone: no");
        // a Persian word: its German and English translations are searched
        Lookup fa = new Lookup("خسته", Lang.FA, java.util.Arrays.asList(
                new Lookup.Result(Lang.EN, "tired", new ArrayList<>()),
                new Lookup.Result(Lang.DE, "müde", new ArrayList<>())), "Google", 0);
        pages.put(StockPhotos.searchUrl(Lang.EN, "tired"), "{\"hits\":[" + hit("https://cdn.pixabay.com/cat.jpg", "cat, tired, yawn") + "]}");
        m = new Meaning(Lang.FA, "خسته");
        MeaningSource.picture(m, fa, net, r::germanCase, r);
        eq("https://cdn.pixabay.com/cat.jpg", m.image, "Persian word: photo of its translation");
        eq("", StockPhotos.best("{\"hits\":[" + hit("https://cdn.pixabay.com/x.jpg", "hardworking woman") + "]}", "hardworking"),
                "only a tag that is the word itself");
        eq("", StockPhotos.best("not json", "x"), "bad answer");
        String falling = "{\"hits\":[" + hit("https://cdn.pixabay.com/fall.jpg", "man, falling, sky, jump, pants") + "]}";
        eq("", StockPhotos.best(falling, "pants", 3), "a thing: only a photo of it (first tags), not a man falling in pants");
        eq("https://cdn.pixabay.com/fall.jpg", StockPhotos.best(falling, "pants"), "without the limit any tag");
        // Pixabay has nothing: Unsplash, credited to its photographer
        StockPhotos.unsplashKey = "u";
        Lookup busy = new Lookup("emsig", Lang.DE, java.util.Arrays.asList(
                new Lookup.Result(Lang.EN, "busy", new ArrayList<>())), "Google", 0);
        pages.put(StockPhotos.unsplashUrl(Lang.EN, "busy"), "{\"results\":["
                + "{\"urls\":{\"small\":\"https://images.unsplash.com/street\"},\"alt_description\":\"a business street\",\"user\":{\"name\":\"A\"}},"
                + "{\"urls\":{\"small\":\"https://images.unsplash.com/bee\"},\"alt_description\":\"a busy bee on a flower\",\"user\":{\"name\":\"Kim Lee\"}}]}");
        m = new Meaning(Lang.DE, "emsig");
        MeaningSource.picture(m, busy, net, r::germanCase, r);
        eq("https://images.unsplash.com/bee", m.image, "Unsplash: described with the word itself (not business)");
        eq("Kim Lee · Unsplash", m.imageSource, "photographer named");
        m = new Meaning(Lang.DE, "fleißig");
        MeaningSource.picture(m, fl, net, r::germanCase, r);
        eq("https://cdn.pixabay.com/bees.jpg", m.image, "Pixabay first when it has one");
        String[] tagged = StockPhotos.bestUnsplash("{\"results\":[{\"urls\":{\"small\":\"https://x/y\"},\"tags\":[{\"title\":\"tired\"}]}]}", "tired");
        ok(tagged != null && tagged[0].equals("https://x/y") && tagged[1].isEmpty(), "Unsplash tag, no name");
        eq(null, StockPhotos.bestUnsplash("oops", "x"), "Unsplash bad answer");
        StockPhotos.unsplashKey = "";
        StockPhotos.key = "";
    }

    static void typoPicture() throws IOException {
        java.util.Map<String, String> pages = new java.util.HashMap<>();
        String dress = "[" + drawing(6627, "dress,get dressed,put on", "usual verbs,routine") + "]";
        pages.put(Pictograms.searchUrl(Lang.DE, "anziehen"), "[" + drawing(6627, "bekleiden,anziehen", "usual verbs,routine") + ","
                + drawing(23771, "anziehen,magnetisch anziehen", "verb,physics") + "]");
        pages.put(Pictograms.searchUrl(Lang.EN, "put on"), dress);
        pages.put(Pictograms.searchUrl(Lang.EN, "dress"), dress);
        pages.put(Pictograms.searchUrl(Lang.FA, "پوشیدن"), "[" + drawing(6627, "لباس پوشیدن,پوشیدن", "usual verbs") + "]");
        List<String> asked = new ArrayList<>();
        MeaningSource.Fetch net = url -> {
            asked.add(url);
            String p = pages.get(url);
            return p == null ? "" : p;
        };
        Lookup typo = new Lookup("anzeihen", Lang.DE, java.util.Arrays.asList(
                new Lookup.Result(Lang.EN, "put on", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "پوشیدن", new ArrayList<>())), "Google", 0, "anziehen");
        eq("anziehen", MeaningSource.spelled(typo, r).query, "the word meant");
        eq("anzeihen", MeaningSource.spelled(typo, null).query, "no word lists: as typed");
        eq("Haus", MeaningSource.spelled(new Lookup("Haus", Lang.DE, new ArrayList<>(), "Google", 0, "Hals"), r).query,
                "a known word stays, whatever the suggestion");
        Meaning m = new Meaning(Lang.DE, "anzeihen");
        MeaningSource.picture(m, typo, net, r::germanCase, r);
        eq(Pictograms.imageUrl(6627), m.image, "anzeihen → the drawing of anziehen");
        ok(!asked.contains(Pictograms.searchUrl(Lang.DE, "anzeihen")), "not searched as misspelt");
        ok(!m.incomplete, "nothing failed");
        // the search for "put on" fails: the others still confirm the drawing
        MeaningSource.Fetch flaky = url -> {
            if (url.equals(Pictograms.searchUrl(Lang.EN, "put on"))) throw new IOException("timeout");
            return net.get(url);
        };
        m = new Meaning(Lang.DE, "anziehen");
        MeaningSource.picture(m, new Lookup("anziehen", Lang.DE, typo.results, "Google", 0), flaky, r::germanCase, r);
        eq(Pictograms.imageUrl(6627), m.image, "one failed search does not lose the drawing");
        ok(m.incomplete, "marked to be tried again");
        // every search fails: no drawing, and not kept
        m = new Meaning(Lang.DE, "anziehen");
        MeaningSource.picture(m, new Lookup("anziehen", Lang.DE, typo.results, "Google", 0), url -> {
            throw new IOException("offline");
        }, r::germanCase, r);
        eq("", m.image, "offline: no drawing");
        ok(m.incomplete, "offline: tried again later");
        // the dictionary refuses (rate limit): Wikipedia still explains the word, and it is tried again later
        Lookup berlin = new Lookup("Berlin", Lang.DE, new ArrayList<>(), "Google", 0);
        m = MeaningSource.load(berlin, url -> {
            if (url.contains("wiktionary")) throw new IOException("http 429");
            return url.contains("wikipedia") ? "{\"type\":\"standard\",\"extract\":\"Berlin ist die Hauptstadt.\"}" : "";
        }, r);
        ok(!m.isEmpty(), "one refused dictionary does not lose the meaning");
        ok(m.incomplete, "and the meaning is fetched again next time");
        boolean threw = false;
        try {
            MeaningSource.load(berlin, url -> {
                throw new IOException("http 503");
            }, r);
        } catch (IOException e) {
            threw = true;
        }
        ok(threw, "nothing at all: the failure is shown (with Try again)");
    }

    /** "put on" kept as German by an older version is removed once the word lists know it is English. */
    static void misdetected(Words en, Words de) throws java.io.IOException {
        java.io.File f = java.io.File.createTempFile("history", ".json");
        f.deleteOnExit();
        History h = new History(f);
        h.add(lookup("put on", Lang.DE, "put on", "قرار دادن"));
        h.add(lookup("Gift", Lang.DE, "poison", "سم"));
        h.add(lookup("house", Lang.EN, "Haus", "خانه"));
        h.add(lookup("Haus", Lang.EN, "house", "خانه"));
        eq(2, h.dropMisdetected(en, de), "put on as German and Haus as English removed");
        eq(null, h.find("put on", null), "put on is gone");
        ok(h.find("Gift", Lang.DE) != null, "Gift chosen in German stays");
        ok(h.find("house", Lang.EN) != null, "house stays");
        eq(0, new History(f).dropMisdetected(en, de), "saved without them");
    }

    static Lookup lookup(String q, Lang src, String... translations) {
        List<Lookup.Result> rs = new ArrayList<>();
        int i = 0;
        for (Lang t : src.targets()) {
            List<Lookup.Sense> senses = new ArrayList<>();
            List<String> one = new ArrayList<>();
            one.add(translations[i]);
            senses.add(new Lookup.Sense("", one));
            rs.add(new Lookup.Result(t, translations[i++], senses));
        }
        return new Lookup(q, src, rs, "test", 1);
    }

    static final String DICT_GO = "[{\"word\":\"go\",\"meanings\":[{\"partOfSpeech\":\"verb\",\"definitions\":"
            + "[{\"definition\":\"To move from one place to another.\"}]}]}]";

    static void meaningChain() throws IOException {
        // nothing in its own language anywhere: no meaning from another language (not the translations)
        Lookup l = lookup("xyzzy", Lang.EN, "xyzzy", "ایکس");
        Meaning m = MeaningSource.load(l, fake(), r);
        ok(m.senses.isEmpty(), "no meaning taken from another language");

        // an inflected English word: the meaning of its base
        l = lookup("went", Lang.EN, "ging", "رفت");
        m = MeaningSource.load(l, fake("entries/en/go", DICT_GO), r);
        eq(Meaning.NOTE_BASE, m.note, "went → meaning of go");
        eq("go", m.noteWord, "the base is named");
        ok(!m.senses.isEmpty(), "go has senses");

        // a German word whose English translation has a meaning: never shown (German meanings only)
        l = lookup("Xyzwort", Lang.DE, "go", "رفتن");
        m = MeaningSource.load(l, fake("entries/en/go", DICT_GO), r);
        ok(m.senses.isEmpty(), "no English meaning for a German word");

        // a compound: the German meaning of its last part
        String assist = "== Assistentin ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Substantiv|Deutsch}}, {{f}} ===\n"
                + "{{Bedeutungen}}\n:[1] weibliche Hilfskraft\n";
        l = lookup("Marketingassistentin", Lang.DE, "marketing assistant", "دستیار بازاریابی");
        m = MeaningSource.load(l, fake("page=Assistentin", "{\"parse\":{\"wikitext\":" + jsonString(assist) + "}}"), r);
        ok(!m.senses.isEmpty() && m.senses.get(0).text.contains("Hilfskraft"), "compound: meaning of Assistentin " + m.senses.size());

        // a sentence: its words, explained in German
        String hund = "== Hund ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Substantiv|Deutsch}}, {{m}} ===\n"
                + "{{Bedeutungen}}\n:[1] ein Haustier\n";
        l = lookup("Ich habe einen Hund", Lang.DE, "I have a dog", "من یک سگ دارم");
        m = MeaningSource.load(l, fake("page=Hund", "{\"parse\":{\"wikitext\":" + jsonString(hund) + "}}"), r);
        eq(Meaning.NOTE_WORDS, m.note, "a sentence shows its words");
        ok(!m.senses.isEmpty() && m.senses.get(0).text.contains("Haustier"), "in German: " + (m.senses.isEmpty() ? "" : m.senses.get(0).text));

        // a number: never Wikipedia (۲۱ is not the card game), its value and ordinal
        l = Resolver.number(21, Lang.FA, 1);
        m = MeaningSource.load(l, fake("wikipedia", "{\"type\":\"standard\",\"extract\":\"A card game.\"}"), r);
        eq(Meaning.NOTE_NUMBER, m.note, "a number explains itself");
        ok(!m.senses.isEmpty() && m.senses.get(0).text.contains("21"), "with its digits");

        l = Resolver.number(1990, Lang.FA, 1);
        m = MeaningSource.load(l, fake(), r);
        eq(Meaning.NOTE_NUMBER, m.note, "a long number (several words) explains itself too");

        // a phrase is not looked up in Wikipedia
        l = lookup("how are you", Lang.EN, "چطوری", "wie geht es dir");
        m = MeaningSource.load(l, fake("wikipedia", "{\"type\":\"standard\",\"extract\":\"A health program.\"}"), r);
        ok(!Meaning.NOTE_WIKIPEDIA.equals(m.note), "no Wikipedia article for a phrase");
        l = lookup("how are you", Lang.EN, "چطوری", "wie geht es dir");
        m = MeaningSource.load(l, fake("$entries/en/how", "[{\"word\":\"how\",\"meanings\":[{\"partOfSpeech\":\"adverb\",\"definitions\":[{\"definition\":\"In what way.\"}]}]}]"), r);
        ok(!m.senses.isEmpty() && m.senses.get(0).text.startsWith("how: In what way"), "common words explained in English");

        // a name: Wikipedia's first sentences
        String wiki = "{\"type\":\"standard\",\"title\":\"Berlin\",\"extract\":\"Berlin is the capital of Germany. "
                + "It is the largest city.\"}";
        l = lookup("Berlin", Lang.EN, "Berlin", "برلین");
        m = MeaningSource.load(l, fake("wikipedia.org/api/rest_v1/page/summary/Berlin", wiki), r);
        eq(Meaning.NOTE_WIKIPEDIA, m.note, "a name is explained by Wikipedia");
        ok(!m.senses.isEmpty() && m.senses.get(0).text.contains("capital"), "the extract is the meaning");
    }

    static void namePicture() {
        String page = "== Essen ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Substantiv|Deutsch}}, {{n}} ===\n"
                + "{{Bedeutungen}}\n:[1] das, was man isst\n\n"
                + "=== {{Wortart|Substantiv|Deutsch}}, {{n}}, {{Wortart|Toponym|Deutsch}} ===\n{{Deutsch Toponym Übersicht\n|Bild=Lage der Stadt Essen.png|mini|Lage\n}}\n"
                + "{{Bedeutungen}}\n:[1] Stadt in Nordrhein-Westfalen\n";
        Meaning m = Meaning.parseGerman(page, "Essen");
        eq("", m.image, "the picture of the city Essen is not the picture of das Essen");
        ok(!m.senses.isEmpty(), "the meanings are kept");
        // two nouns of one spelling: das Stift (foundation) is another word than der Stift (pen)
        String stift = "== Stift ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Substantiv|Deutsch}}, {{m}} ===\n"
                + "{{Bedeutungen}}\n:[1] Gerät zum Schreiben\n:[2] kleiner Nagel\n{{Wortbildungen}}\n:[[Bleistift]]\n\n"
                + "=== {{Wortart|Substantiv|Deutsch}}, {{n}} ===\n{{Bedeutungen}}\n:[1] Stiftung\n:[2] Kloster\n:[3] Altersheim\n"
                + "{{Synonyme}}\n:[1] [[Stiftung]]\n{{Wortbildungen}}\n:[[Stiftskirche]]\n\n"
                + "=== {{Wortart|Nachname|Deutsch}} ===\n{{Bedeutungen}}\n:[1] ein Familienname\n";
        m = Meaning.parseGerman(stift, "Stift");
        eq(5, m.senses.size(), "der Stift's two meanings, the name, then two of das Stift");
        eq("das Stift", m.senses.get(4).label, "das Stift last");
        eq("Gerät zum Schreiben", m.senses.get(0).text, "der Stift first");
        eq("", m.senses.get(0).label, "der Stift: no label");
        eq("das Stift", m.senses.get(3).label, "das Stift named with its article");
        ok(m.family.contains("Bleistift") && !m.family.contains("Stiftskirche"), "the family of der Stift only: " + m.family);
        ok(!m.synonyms.contains("Stiftung"), "no synonyms of das Stift: " + m.synonyms);
        eq("mn", Meaning.nounGender("=== {{Wortart|Substantiv|Deutsch}}, {{m}}, {{n}} ===\n"), "der/das Liter: one word of two genders");
        eq("mn", Meaning.nounGender("=== {{Wortart|Substantiv|Deutsch}}, {{nm}} ===\n"), "{{nm}}: der/das Virus");
        eq("mf", Meaning.nounGender("=== {{Wortart|Substantiv|Deutsch}}, {{mf}} ===\n"), "{{mf}}");
        eq("mn", Meaning.nounGender("=== {{Wortart|Substantiv|Deutsch}}, {{mn.}} ===\n"), "{{mn.}}");
        eq("mfn", Meaning.nounGender("=== {{Wortart|Substantiv|Deutsch}}, {{m}}, {{f}}, {{n}} ===\n"), "der/die/das Joghurt");
        eq(null, Meaning.nounGender("=== {{Wortart|Adjektiv|Deutsch}} ===\n"), "no noun");
        eq("der/das", Meaning.article("mn"), "the articles of two genders");
        // der/das Keks (a biscuit) and der Keks (slang: the head) are two words: the second is named with its article
        String keks = "== Keks ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Substantiv|Deutsch}}, {{m}}, {{n}}, ''Gebäck'' ===\n"
                + "{{Bedeutungen}}\n:[1] ein kleines Gebäck\n\n"
                + "=== {{Wortart|Substantiv|Deutsch}}, {{m}}, ''Kopf'' ===\n{{Bedeutungen}}\n:[1] umgangssprachlich: Kopf\n";
        m = Meaning.parseGerman(keks, "Keks");
        eq(2, m.senses.size(), "Keks: both meanings");
        eq("", m.senses.get(0).label, "the biscuit first, no label");
        eq("der Keks", m.senses.get(1).label.replaceFirst(",.*", ""), "the head named der Keks");
        // a word of two genders throughout (der/das Virus in every section) stays one word
        String virus = "== Virus ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Substantiv|Deutsch}}, {{nm}} ===\n"
                + "{{Bedeutungen}}\n:[1] Krankheitserreger\n:[2] Computerprogramm\n";
        m = Meaning.parseGerman(virus, "Virus");
        eq(2, m.senses.size(), "Virus: two meanings");
        eq("", m.senses.get(1).label, "Virus: no other word");
        Compounds.Split s = r.compounds.split("Marketingassistent", true);
        ok(s != null && s.parts.size() == 2 && s.parts.get(1).base.equals("Assistent"), "Assistent, not Assi + Stent");
    }

    static void spelling(Words en, Words de, Words fa) throws IOException {
        // English short forms: their own entry, also with a curly apostrophe; never the answer to a Persian word
        Dict enD = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        for (String w : new String[]{"don't", "Don't", "don’t", "I’m", "can't"}) ok(enD.own(w, null) != null, w + ": its own entry");
        for (String p : new String[]{"بیا", "نکن", "هست", "نمی‌کند"})
            for (Dict.Entry e : enD.fromPersian(p)) ok(e.word.indexOf('\'') < 0, p + " is not " + e.word);
        String[][] cases = {
                // two mistakes, swapped letters, doubled letters, silent letters, sound-alikes
                {"en", "hous", "house"}, {"en", "beautifull", "beautiful"}, {"en", "definately", "definitely"},
                {"en", "recieve", "receive"}, {"en", "tommorow", "tomorrow"}, {"en", "freind", "friend"},
                {"en", "wich", "which"}, {"en", "wether", "whether"}, {"en", "teh", "the"}, {"en", "exersice", "exercise"},
                {"en", "goverment", "government"}, {"en", "enviroment", "environment"}, {"en", "untill", "until"},
                {"de", "Schmeterling", "Schmetterling"}, {"de", "Fruend", "Freund"}, {"de", "sher", "sehr"},
                {"de", "schoen", "schön"}, {"de", "Geburstag", "Geburtstag"}, {"de", "vielleict", "vielleicht"},
                {"de", "Kuehlschrank", "Kühlschrank"}, {"de", "Strasenbahn", "Straßenbahn"}, {"de", "Fräulien", "Fräulein"},
                {"de", "biette", "bitte"}, {"de", "Mitwoch", "Mittwoch"}, {"de", "eigendlich", "eigentlich"},
                {"de", "Arbiet", "Arbeit"}, {"de", "nähmlich", "nämlich"},
                // an adjective ending taken for another, and the first letter is seldom the wrong one
                {"de", "gemütig", "gemütlich"},
                {"fa", "صلام", "سلام"}, {"fa", "سلم", "سلام"}, {"fa", "تحران", "تهران"}, {"fa", "حیلی", "خیلی"},
                {"fa", "قذا", "غذا"}, {"fa", "خداحافز", "خداحافظ"}, {"fa", "حواپیما", "هواپیما"}, {"fa", "مهربون", "مهربان"},
                {"fa", "آسمون", "آسمان"}, {"fa", "کامپیتر", "کامپیوتر"}, {"fa", "بزرک", "بزرگ"},
        };
        for (String[] c : cases) {
            Words w = c[0].equals("en") ? en : c[0].equals("de") ? de : fa;
            eq(c[2], Spelling.best(w, c[1]), "spelling " + c[1]);
        }
        ok(Spelling.suggest(de, "Haus", 3).isEmpty(), "a known word has no suggestion");
        ok(Spelling.suggest(en, "xqzvbnwk", 3).isEmpty(), "nonsense has none");
        ok(Spelling.suggest(de, "Termien", 3).size() >= 2, "more than one suggestion");
        eq("how are you today", Spelling.phrase(en, "how ar you todya"), "a sentence with typos");
        eq("ich habe einen Hund gesehen", Spelling.phrase(de, "ich habe einen Hnud gesehn"), "German sentence");
        eq(null, Spelling.phrase(en, "how are you"), "a right sentence is left alone");
        ok(Spelling.neighbours(Lang.DE, 'z', 'u'), "QWERTZ: z next to u");
        ok(!Spelling.neighbours(Lang.EN, 'q', 'p'), "q is far from p");
    }

    static void wordCards() throws IOException {
        java.io.File f = java.io.File.createTempFile("notebook", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        long now = 1_000_000_000_000L;
        List<Lookup> recent = new ArrayList<>();
        recent.add(lookup("Haus", Lang.DE, "house", "خانه"));
        recent.add(lookup("I have a very long sentence here", Lang.EN, "Ich habe", "من"));
        recent.add(lookup("Baum", Lang.DE, "tree", "درخت"));

        // the text menu and Share: what one lookup takes to the small window (2.09; six words of one line before), a
        // link to the Reader, a longer text to the app
        eq(Text.MENU_SHORT, Text.menuKind("Wasser"), "a word");
        eq(Text.MENU_SHORT, Text.menuKind("  ich habe Hunger "), "a short phrase");
        eq(Text.MENU_SHORT, Text.menuKind("eins zwei drei vier fünf sechs sieben"), "seven words: a sentence");
        eq(Text.MENU_SHORT, Text.menuKind("Hallo\nWelt"), "two lines");
        eq(Text.MENU_LINK, Text.menuKind("https://example.org/a?b=c"), "a link alone");
        eq(Text.MENU_SHORT, Text.menuKind("see https://example.org now and then later today please"), "a link in a text");
        eq(Text.MENU_SHORT, Text.menuKind(null), "nothing (the caller checks for empty text)");
        eq(Text.MENU_LINK, Text.menuKind("Ein Artikel über Berlin\nhttps://example.org/berlin"), "a title and its link");
        eq("https://example.org/berlin", Text.menuLink("Ein Artikel über Berlin\r\nhttps://example.org/berlin"), "the link of a title and link");
        eq("https://example.org/x", Text.menuLink("https://example.org/x  read this"), "a link, then a few words");
        eq("https://example.org/x", Text.menuLink("see https://example.org/x"), "a few words, then a link");
        eq(null, Text.menuLink("read https://example.org/x and https://example.org/y"), "two links: a text");
        eq(null, Text.menuLink("the page https://example.org/x says so"), "a link inside a text");
        eq("https://ex.org/a", Text.menuLink("A page (https://ex.org/a)"), "a link in brackets: without the bracket");
        eq("https://ex.org/a", Text.menuLink("Read: https://ex.org/a."), "a link ending a sentence: without its full stop");
        eq("https://de.wikipedia.org/wiki/Bank_(Möbel)", Text.menuLink("Bank https://de.wikipedia.org/wiki/Bank_(Möbel)"),
                "a bracket of the link itself stays");
        eq("https://ex.org/a", Text.menuLink("«https://ex.org/a»"), "quotes around it go");
        eq(null, Text.menuLink("https://."), "no page left: no link");
        eq(null, Text.menuLink("Wasser"), "no link");
        eq(null, Text.menuLink(null), "nothing");
        StringBuilder para = new StringBuilder();
        for (int i = 0; i < 20; i++) para.append("Wort ");
        eq(null, Text.menuLink(para + "https://example.org/x"), "a long text ending in a link is a text");
        eq(Text.MENU_SHORT, Text.menuKind(para + "https://example.org/x"), "a text ending in a link: a text, not the page");
        StringBuilder most = new StringBuilder();
        while (most.length() < Text.MAX_LEN) most.append('a');
        eq(Text.MENU_SHORT, Text.menuKind(most.toString()), "as much as one lookup takes: the small window");
        eq(Text.MENU_LONG, Text.menuKind(most + "a"), "one letter more: the app, which offers the Reader");
        eq(Text.MENU_SHORT, Text.menuKind("Hallo\r\nWelt"), "two lines (Windows line ends)");
        // the search widget's row: the app's word of the day, only on its day
        long today = Progress.day(now);
        String rec = WordCards.dayRecord(today, Lang.DE, "krankenwagen", "der Krankenwagen", "ambulance\nmore");
        eq("der Krankenwagen", WordCards.dayRow(rec, today)[1], "the word as shown, with its article");
        eq("ambulance", WordCards.dayRow(rec, today)[2], "the first line of the meaning");
        eq("de", WordCards.dayRow(rec, today)[3], "its language");
        eq(null, WordCards.dayRow(rec, today + 1), "yesterday's word is not shown");
        eq("a b", WordCards.dayRow(WordCards.dayRecord(today, Lang.DE, "a\tb", "a", ""), today)[0], "a tab does not break the record");
        eq("", WordCards.dayRecord(today, Lang.DE, "", "x", "y"), "no word, no record");
        eq(null, WordCards.dayRow("garbage", today), "a damaged record");
        WordCards.Pick p = WordCards.pick(nb, new ArrayList<>(), now, null, false);
        eq(WordCards.EMPTY, p.mode, "nothing saved, nothing recent: the empty card");
        p = WordCards.pick(nb, recent, now, null, false);
        eq(WordCards.RECENT, p.mode, "no saved words: recent words");
        eq("Haus", p.card.word, "the newest first");
        p = WordCards.pick(nb, recent, now, p.card.key(), true);
        eq("Baum", p.card.word, "Next: a long sentence is skipped");
        p = WordCards.pick(nb, recent, now, p.card.key(), true);
        eq("Haus", p.card.word, "and round again");

        nb.save(Lang.DE, "Tisch", "table", "", now - 10);
        nb.save(Lang.DE, "Stuhl", "chair", "", now - 5);
        p = WordCards.pick(nb, recent, now, null, false);
        eq(WordCards.DUE, p.mode, "a new saved word is due");
        eq(2, p.due, "two due");
        String first = p.card.word;
        nb.answer(p.card, Notebook.GOOD, now);
        p = WordCards.pick(nb, recent, now, null, true);
        eq(1, p.due, "one left after Got it");
        ok(!p.card.word.equals(first), "the next word comes");
        nb.answer(p.card, Notebook.GOOD, now);
        p = WordCards.pick(nb, recent, now, null, false);
        eq(WordCards.PRACTICE, p.mode, "all done: practice the saved words");
        String a = p.card.word;
        p = WordCards.pick(nb, recent, now, p.card.key(), true);
        ok(!p.card.word.equals(a), "Next word goes on");
        p = WordCards.pick(nb, recent, now + 3 * Notebook.DAY, null, false);
        eq(WordCards.DUE, p.mode, "due again days later");
        // the card's queue as Review takes it: one folder, or one language
        nb.save(Lang.EN, "chair", "Stuhl", "Home", now - 5);
        eq(1, WordCards.queue(nb, "Home", null, null, now).size(), "a folder: its words only");
        eq(1, WordCards.queue(nb, null, Lang.EN, null, now).size(), "a language: its words only");
        ok(WordCards.queue(nb, null, null, recent, now).size() > WordCards.queue(nb, null, null, null, now).size(),
                "with the recent words Review takes");
        f.delete();
    }

    static void tenseExamples() {
        Conjugation g = Conjugation.of(Lang.DE, "gehen");
        String[] present = null, perfect = null, future = null, imperative = null;
        List<String[]> all = new ArrayList<>();
        for (Conjugation.Tense t : g.tenses) {
            all.add(t.forms);
            if (t.name.equals("Present")) present = t.forms;
            if (t.name.equals("Perfect")) perfect = t.forms;
            if (t.name.equals("Future")) future = t.forms;
            if (t.name.startsWith("Imperative")) imperative = t.forms;
        }
        eq("=gehe | =gehst | =geht | =gehen", Examples.tenseQuery(present), "present: any form");
        eq("=gegangen (=bin | =bist | =ist | =sind | =seid)", Examples.tenseQuery(perfect), "perfect: participle and an auxiliary");
        eq("=geh | =geht | (=gehen =Sie)", Examples.tenseQuery(imperative), "imperative: forms of different shape");
        List<String[]> others = new ArrayList<>(all);
        others.remove(present);
        ok(!Examples.showsTense("Ich weiß, dass ich gehen werde.", present, others, false), "future is not present");
        ok(Examples.showsTense("Wir gehen jetzt nach Hause.", present, others, false), "a present sentence");
        others = new ArrayList<>(all);
        others.remove(imperative);
        ok(Examples.showsTense("Geh nach Hause!", imperative, others, true), "an order");
        ok(!Examples.showsTense("Wohin gehen Sie?", imperative, others, true), "a question is no order");
        Conjugation r = Conjugation.of(Lang.FA, "رفتن");
        String[] past = null;
        List<String[]> fa = new ArrayList<>();
        for (Conjugation.Tense t : r.tenses) {
            if (t.name.equals("Simple past")) past = t.forms;
            else fa.add(t.forms);
        }
        ok(!Examples.showsTense("کی خواهید رفت؟", past, fa, false), "خواهید رفت is future, not past");
        ok(Examples.showsTense("دیروز کجا رفت؟", past, fa, false), "a past sentence");
        ok(Examples.tenseQuery(future).startsWith("=gehen ("), "future");
        Conjugation go = Conjugation.of(Lang.EN, "go");
        String[] goPresent = null, goImp = null;
        List<String[]> goOthers = new ArrayList<>();
        for (Conjugation.Tense t : go.tenses) {
            if (t.name.equals("Present")) goPresent = t.forms;
            else goOthers.add(t.forms);
            if (t.name.startsWith("Imperative")) goImp = t.forms;
        }
        if (goImp == null) goImp = new String[]{"go"};
        ok(!Examples.showsTense("Go there alone.", goPresent, goOthers, false, goImp), "an order is not the present");
        ok(Examples.showsTense("We all go to school.", goPresent, goOthers, false, goImp), "the present");
    }

    static void quiz(Nouns nouns) {
        List<WordQuiz.Item> items = new ArrayList<>();
        items.add(new WordQuiz.Item(Lang.DE, "Tisch", "table\nمیز"));
        items.add(new WordQuiz.Item(Lang.DE, "gehen", "go\nرفتن"));
        items.add(new WordQuiz.Item(Lang.EN, "house", "Haus\nخانه"));
        items.add(new WordQuiz.Item(Lang.FA, "کتاب", "book\nBuch"));
        WordQuiz q = new WordQuiz(nouns, new java.util.Random(1), (l, w) -> !w.equals("house"));

        List<WordQuiz.Question> write = q.make(WordQuiz.WRITE, items, 10);
        eq(3, write.size(), "write: the English and German words, not the Persian one");
        WordQuiz.Question tisch = null;
        for (WordQuiz.Question x : write) if (x.word.equals("Tisch")) tisch = x;
        eq("میز", tisch.prompt, "the Persian translation is shown");
        eq("der Tisch", tisch.answer, "a noun's answer with its article");
        eq(WordQuiz.RIGHT, WordQuiz.check(tisch, "tisch"), "case does not count");
        eq(WordQuiz.RIGHT, WordQuiz.check(tisch, "der Tisch"), "with the article");
        eq(WordQuiz.ALMOST, WordQuiz.check(tisch, "Tich"), "one letter off: almost");
        eq(WordQuiz.WRONG, WordQuiz.check(tisch, "Stuhl"), "another word");
        eq(WordQuiz.WRONG, WordQuiz.check(tisch, ""), "nothing typed");

        List<WordQuiz.Question> art = q.make(WordQuiz.ARTICLE, items, 10);
        eq(1, art.size(), "der/die/das only for German nouns");
        eq(WordQuiz.RIGHT, WordQuiz.check(art.get(0), "der"), "der Tisch");
        eq(WordQuiz.WRONG, WordQuiz.check(art.get(0), "die"), "not die");

        List<WordQuiz.Question> verb = q.make(WordQuiz.VERB, items, 10);
        eq(1, verb.size(), "verb forms only for verbs");
        WordQuiz.Question v = verb.get(0);
        eq(WordQuiz.RIGHT, WordQuiz.check(v, v.answer), "its own form is right: " + v.prompt + " " + v.hint + " = " + v.answer);
        ok(v.hint.startsWith("gehen · "), "the verb and the tense are shown");

        WordQuiz.Question perfect = new WordQuiz.Question(WordQuiz.VERB, Lang.DE, "ich ___", "gehen · Perfect", "bin gegangen",
                java.util.Collections.singletonList("bin gegangen"), java.util.Collections.emptyList(), "gehen");
        eq(WordQuiz.RIGHT, WordQuiz.check(perfect, "Bin  gegangen."), "spaces and a full stop do not count");
        eq(WordQuiz.ALMOST, WordQuiz.check(perfect, "bin gegagen"), "one letter missing");
        WordQuiz.Question uml = new WordQuiz.Question(WordQuiz.WRITE, Lang.DE, "", "", "schön",
                java.util.Collections.singletonList("schön"), java.util.Collections.emptyList(), "schön");
        eq(WordQuiz.RIGHT, WordQuiz.check(uml, "schoen"), "oe for ö");

        List<WordQuiz.Question> say = q.make(WordQuiz.SAY, items, 10);
        WordQuiz.Question sayTisch = null;
        for (WordQuiz.Question x : say) if (x.word.equals("Tisch")) sayTisch = x;
        eq(WordQuiz.RIGHT, WordQuiz.heard(sayTisch, java.util.Arrays.asList("Fisch", "Tisch")), "one of the guesses is the word");
        eq(WordQuiz.RIGHT, WordQuiz.heard(sayTisch, java.util.Arrays.asList("das ist ein Tisch")), "the word inside a sentence");
        eq(WordQuiz.ALMOST, WordQuiz.heard(sayTisch, java.util.Arrays.asList("Tasch")), "a sound off");
        eq(WordQuiz.WRONG, WordQuiz.heard(sayTisch, java.util.Arrays.asList("Kühlschrank")), "another word");
        eq(WordQuiz.WRONG, WordQuiz.heard(sayTisch, new ArrayList<>()), "nothing heard");
    }

    static void course(Nouns nouns) throws IOException {
        Levels lv = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Dict dd = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        List<Course.Entry> a1 = Course.entries(Lang.DE, "A1", lv, de, dd, nouns, null);
        ok(a1.size() > 250, "German A1 words to teach: " + a1.size());
        boolean article = false, verb = false;
        for (Course.Entry e : a1.subList(0, 40)) {
            article |= e.noun && e.display.matches("(der|die|das) .*");
            verb |= e.verb;
            ok(Text.hasPersian(e.back), "a Persian translation for " + e.word);
        }
        ok(article && verb, "nouns with their article and verbs among the first words");
        for (Course.Entry e : a1) {
            ok(!e.display.equals("die Habe") && !e.display.equals("das Oder"), "no verb form or conjunction as a noun: " + e.display);
        }
        List<List<Course.Entry>> units = Course.units(a1);
        eq(Course.UNIT, units.get(0).size(), "units of " + Course.UNIT);

        java.io.File f = java.io.File.createTempFile("course", ".json");
        f.delete();
        Course c = new Course(f);
        long now = 1_800_000_000_000L;
        java.util.Random rnd = new java.util.Random(3);
        eq(0, c.currentUnit(Lang.DE, units), "the first unit to start");
        List<Course.Exercise> lesson = c.lesson(Lang.DE, units.get(0), new ArrayList<>(), a1, now, rnd);
        int intros = 0, meanings = 0;
        for (Course.Exercise e : lesson) {
            if (e.kind == Course.INTRO) intros++;
            if (e.kind == Course.CHOOSE_MEANING) {
                meanings++;
                eq(4, e.choices.size(), "four meanings to choose from");
                ok(e.choices.contains(Course.meaning(e.word)), "the right one among them");
            }
        }
        eq(5, intros, "five new words on the first day");
        eq(5, meanings, "each practised");
        eq(Course.INTRO, lesson.get(0).kind, "a lesson starts with a new word");

        // go through it: all right
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Course.Exercise e : lesson) {
            if (e.kind == Course.INTRO) {
                c.met(e.word, now);
                continue;
            }
            c.answer(e, WordQuiz.RIGHT, seen.add(e.word.key()), now);
        }
        Course.WordState w0 = c.state(Lang.DE, units.get(0).get(0).word);
        eq(1, w0.stage, "one stage up per lesson, not two");
        eq(5, c.track(Lang.DE).newToday, "five new today");
        List<Course.Exercise> again = c.lesson(Lang.DE, units.get(0), new ArrayList<>(), a1, now, rnd);
        int more = 0;
        for (Course.Exercise e : again) if (e.kind == Course.INTRO) more++;
        eq(0, more, "no more new words the same day");
        again = c.lesson(Lang.DE, units.get(0), new ArrayList<>(), a1, now + Progress.DAY, rnd);
        more = 0;
        for (Course.Exercise e : again) if (e.kind == Course.INTRO) more++;
        eq(3, more, "the next day the rest of the unit (8 words)");

        // a noun answered with the wrong article: it comes back as an article question, the word is not forgotten
        Course.WordState noun = c.adopt(Lang.DE, "Tisch", "der Tisch", "table\nمیز", true, false);
        noun.stage = 3;
        Course.Exercise q = new Course.Exercise(Course.ARTICLE_Q, noun, Course.ARTICLES, "", "", "", false);
        c.answer(q, WordQuiz.WRONG, true, now);
        eq(3, noun.stage, "the stage stays");
        eq(1, noun.mistakes[Course.ARTICLE], "an article mistake");
        eq(Course.ARTICLE_Q, c.practise(noun, a1, rnd).kind, "practised as an article question");
        ok(c.weak(Lang.DE).contains(noun), "among the weak words");
        List<Course.Exercise> drill = c.drill(Lang.DE, Course.ARTICLE, null, a1, rnd, 10);
        eq(noun, drill.get(0).word, "the article drill starts with it");
        c.answer(drill.get(0), WordQuiz.RIGHT, true, now);
        eq(0, noun.mistakes[Course.ARTICLE], "a right answer forgives it");

        // tomorrow's new words follow how it went
        int before = c.track(Lang.DE).dailyNew;
        c.finished(Lang.DE, 50, 100, now);
        c.finished(Lang.DE, 40, 100, now);
        eq(before - 2, c.track(Lang.DE).dailyNew, "two hard lessons: fewer new words");
        c.finished(Lang.DE, 100, 100, now);
        ok(!c.finished(Lang.DE, 100, 100, now), "not yet too easy");
        eq(before - 1, c.track(Lang.DE).dailyNew, "two easy ones: one more");
        for (int i = 0; i < 2; i++) ok(!c.finished(Lang.DE, 100, 100, now), "a hard lesson among the last five");
        eq(before, c.track(Lang.DE).dailyNew, "never more than the learner chose");
        ok(c.finished(Lang.DE, 100, 100, now), "five perfect lessons: time to move up");

        c.save();
        Course back = new Course(f);
        eq(c.toJson(), back.toJson(), "saved and read back the same");
        eq(3, back.state(Lang.DE, noun.word).stage, "a word's stage is kept");
        f.delete();
    }

    static void senses() {
        Lookup putOn = lookup("put on", Lang.EN, "گذاشتن", "auflegen");
        List<Senses.Option> o = Senses.of(putOn, "wear; switch on; gain (weight)");
        eq(3, o.size(), "a phrasal verb's meanings");
        eq("wear", o.get(0).label, "first meaning");
        eq("to gain weight", Senses.query(o.get(2)), "brackets dropped, and as a verb (infinitive, not an order)");
        eq("gain weight", Senses.gloss(o.get(2)), "kept without to");
        java.util.Map<Lang, String> by = new java.util.EnumMap<>(Lang.class);
        by.put(Lang.FA, "پوشیدن");
        by.put(Lang.DE, "anziehen");
        Lookup chosen = Senses.choose(putOn, o.get(0), by, "wear");
        eq("پوشیدن", chosen.result(Lang.FA).text, "Persian follows the meaning");
        eq("anziehen", chosen.result(Lang.DE).text, "German follows the meaning");
        eq("wear", chosen.sense, "the meaning is kept");
        eq("put on", chosen.query, "the word stays");
        ok(chosen.result(Lang.FA).summary(5).contains("گذاشتن"), "the first translation is not lost");
        Lookup back = Lookup.fromJson(Json.parse(chosen.toJson()));
        eq("wear", back.sense, "kept in the history");
        ok(Senses.matches("To don (clothing); to wear.", "wear"), "a definition of the meaning");
        ok(!Senses.matches("To switch on a device.", "wear"), "not another meaning");
        ok(Senses.matches("To increase in weight.", "gain weight"), "weight");
        eq(0, Senses.of(lookup("house", Lang.EN, "خانه", "Haus"), null).size(), "one meaning: no choice");

        List<Lookup.Result> rs = new ArrayList<>();
        List<Lookup.Sense> fa = new ArrayList<>();
        fa.add(new Lookup.Sense("noun", java.util.Arrays.asList("نور", "روشنایی")));
        fa.add(new Lookup.Sense("adjective", java.util.Arrays.asList("سبک", "روشن")));
        fa.add(new Lookup.Sense("verb", java.util.Arrays.asList("روشن کردن")));
        rs.add(new Lookup.Result(Lang.FA, "نور", fa));
        rs.add(new Lookup.Result(Lang.DE, "Licht", new ArrayList<>()));
        List<Senses.Option> light = Senses.of(new Lookup("light", Lang.EN, rs, "t", 1), null);
        eq(3, light.size(), "one meaning per word kind");
        eq("نور", light.get(0).label, "the translation shown first");
        eq("سبک", light.get(1).label, "the adjective");
        java.util.Set<String> kinds = new java.util.HashSet<>(java.util.Arrays.asList("verb"));
        eq(0, Senses.of(new Lookup("light", Lang.EN, rs, "t", 1), null, kinds).size(),
                "a kind the dictionary does not know is not offered (give as a noun)");
        // the word kinds under the word, as a dictionary shows them; tapping one shows its meaning
        Lookup lightL = new Lookup("light", Lang.EN, rs, "t", 1);
        eq(java.util.Arrays.asList("Noun", "Adjective", "Verb"), Senses.kinds(lightL, null, null, false), "word kinds");
        eq(java.util.Arrays.asList("Verb"), Senses.kinds(lightL, kinds, null, false), "only the kinds the dictionary knows");
        eq("روشن کردن", Senses.ofKind(lightL, "Verb").label, "the verb's meaning");
        eq(null, Senses.ofKind(lightL, "Adverb"), "no adverb");
        eq("Noun", Senses.shownKind(lightL), "the translation shown is the noun");
        List<Lookup.Result> none = new ArrayList<>();
        none.add(new Lookup.Result(Lang.EN, "exercise", new ArrayList<>()));
        none.add(new Lookup.Result(Lang.FA, "تمرین", new ArrayList<>()));
        Lookup ub = new Lookup("Übung", Lang.DE, none, "t", 1);
        eq(java.util.Arrays.asList("Noun"), Senses.kinds(ub, null, java.util.Arrays.asList("noun"), false), "from the dictionary");
        eq(java.util.Arrays.asList("Noun"), Senses.kinds(ub, null, null, true), "a known German noun");
        eq(0, Senses.kinds(new Lookup("ich gehe nach Hause jetzt", Lang.DE, none, "t", 1), null, null, true).size(), "not for a sentence");
    }

    static void polish(Nouns nouns) throws IOException {
        Dict ed = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict dd = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Polish p = new Polish(ed, dd, r.en, r.de, nouns);
        // gehen → برو (an order) → رفتن
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "go", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "برو", java.util.Collections.singletonList(
                new Lookup.Sense("verb", java.util.Arrays.asList("رفتن", "شدن")))));
        Lookup g = p.apply(new Lookup("gehen", Lang.DE, rs, "Google", 1));
        eq("رفتن", g.result(Lang.FA).text, "a verb in the infinitive, not an order");
        eq("روشن کردن", Polish.infinitive("روشن کنید"), "روشن کنید → روشن کردن");
        // einsteigen → board → تخته (a plank): the dictionary's verb
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "get in", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "تخته", new ArrayList<>()));
        eq("سوار شدن", p.apply(new Lookup("einsteigen", Lang.DE, rs, "Google", 1)).result(Lang.FA).text,
                "a German verb gets a Persian verb, not a noun");
        // Übung → exercise → ورزش کردن ("to do sports", a verb): the dictionary's noun تمرین
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "exercise", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "ورزش کردن", new ArrayList<>()));
        eq("تمرین", p.apply(new Lookup("Übung", Lang.DE, rs, "Google", 1)).result(Lang.FA).text,
                "a German noun gets a Persian noun, not a verb");
        ok(PersianVerbs.isVerbInfinitive("ورزش کردن") && PersianVerbs.isVerbInfinitive("خریدن") && PersianVerbs.isVerbInfinitive("برگشتن"),
                "verbs in the infinitive");
        ok(!PersianVerbs.isVerbInfinitive("بدن") && !PersianVerbs.isVerbInfinitive("گردن") && !PersianVerbs.isVerbInfinitive("جریان"),
                "nouns ending in دن/ن are not verbs");
        // a German noun without a list keeps the service's word (the dictionary's first may be another meaning)
        String[][] kept = {{"Termin", "appointment", "قرار ملاقات"}, {"Brötchen", "roll", "نان"},
                {"Strom", "electricity", "برق"}, {"Leiter", "manager", "مدیر"}};
        for (String[] k : kept) {
            rs = new ArrayList<>();
            rs.add(new Lookup.Result(Lang.EN, k[1], new ArrayList<>()));
            rs.add(new Lookup.Result(Lang.FA, k[2], new ArrayList<>()));
            eq(k[2], p.apply(new Lookup(k[0], Lang.DE, rs, "Google", 1)).result(Lang.FA).text, k[0] + ": the service's word kept");
        }
        // Haus → House → house
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "House", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        eq("house", p.apply(new Lookup("Haus", Lang.DE, rs, "Google", 1)).result(Lang.EN).text, "small letters in English");
        // also → Auch → auch, but table → Tisch stays
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.FA, "همچنین", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.DE, "Auch", new ArrayList<>()));
        eq("auch", p.apply(new Lookup("also", Lang.EN, rs, "Google", 1)).result(Lang.DE).text, "not a noun: small");
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.FA, "جدول", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.DE, "Tisch", new ArrayList<>()));
        eq("Tisch", p.apply(new Lookup("table", Lang.EN, rs, "Google", 1)).result(Lang.DE).text, "a noun keeps its capital");
        // Tisch → جدول (a spreadsheet table) → میز, when the dictionary says میز and the service lists it too
        Dict.Entry tisch = dd.find("Tisch");
        String first = tisch.targets.get(Lang.FA).get(0).terms.get(0);
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "table", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "جدول", java.util.Collections.singletonList(
                new Lookup.Sense("noun", java.util.Arrays.asList("جدول", first)))));
        eq(first, p.apply(new Lookup("Tisch", Lang.DE, rs, "Google", 1)).result(Lang.FA).text, "the dictionary's meaning first: " + first);
        // light as نور stays (its first kind is a noun, not a verb)
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.FA, "نور", java.util.Arrays.asList(new Lookup.Sense("noun", java.util.Arrays.asList("نور")),
                new Lookup.Sense("verb", java.util.Arrays.asList("روشن کردن")))));
        rs.add(new Lookup.Result(Lang.DE, "Licht", new ArrayList<>()));
        eq("نور", p.apply(new Lookup("light", Lang.EN, rs, "Google", 1)).result(Lang.FA).text, "a noun is not made a verb");
        // German → Persian through English gives no list: Tisch → جدول is still the dictionary's میز
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "table", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "جدول", new ArrayList<>()));
        eq(first, p.apply(new Lookup("Tisch", Lang.DE, rs, "Google", 1)).result(Lang.FA).text, "no list: a noun takes the dictionary's meaning");
        // زیبا → Schön → schön
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "beautiful", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.DE, "Schön", new ArrayList<>()));
        eq("schön", p.apply(new Lookup("زیبا", Lang.FA, rs, "Google", 1)).result(Lang.DE).text, "from Persian: small letters in German");
        // the chosen meaning "to switch on" in Persian comes back as برای روشن کردن
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.FA, "پوشیدن", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.DE, "anziehen", new ArrayList<>()));
        java.util.Map<Lang, String> by = new java.util.HashMap<>();
        by.put(Lang.FA, "برای روشن کردن");
        by.put(Lang.DE, "zu einschalten");
        Lookup ch = Senses.choose(new Lookup("put on", Lang.EN, rs, "Google", 1), new Senses.Option("switch on", Lang.EN, true), by, "switch on");
        eq("روشن کردن", ch.result(Lang.FA).text, "برای is dropped");
        eq("einschalten", ch.result(Lang.DE).text, "zu is dropped");
        // "wear" comes back in German as a conjugated form: the infinitive
        by.put(Lang.DE, "tragt");
        eq("tragen", Senses.choose(new Lookup("put on", Lang.EN, rs, "Google", 1), new Senses.Option("wear", Lang.EN, true), by, "wear")
                .result(Lang.DE).text, "tragt → tragen");
        by.put(Lang.DE, "anhaben");
        eq("anhaben", Senses.choose(new Lookup("put on", Lang.EN, rs, "Google", 1), new Senses.Option("wear", Lang.EN, true), by, "wear")
                .result(Lang.DE).text, "an infinitive stays");
        // a phrasal verb is an action: no picture
        eq(true, MeaningSource.phrasalVerb(new Lookup("put on", Lang.EN, rs, "Google", 1)), "put on is a phrasal verb");
        eq(false, MeaningSource.phrasalVerb(new Lookup("apple pie", Lang.EN, rs, "Google", 1)), "apple pie is not");
    }

    /** Google's English answer for "gleich" (dj=1): adjective and adverb meanings. */
    static final String GLEICH_EN = "[{\"pos\":\"adjective\",\"terms\":[\"same\",\"equal\",\"identical\",\"like\",\"similar\"],"
            + "\"entry\":[{\"word\":\"same\",\"reverse_translation\":[\"gleich\",\"selbe\"],\"score\":0.4}],\"base_form\":\"gleich\",\"pos_enum\":3},"
            + "{\"pos\":\"adverb\",\"terms\":[\"immediately\",\"right away\",\"equally\",\"just\",\"soon\"],\"base_form\":\"gleich\",\"pos_enum\":4}]";

    /** gleich: the service's Persian is one wrong word (حتی, "even") with no word kinds; English is right. */
    static void gleich(Nouns nouns) throws IOException {
        Dict ed = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict dd = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Polish before = Engine.polish;
        Engine.polish = new Polish(ed, dd, r.en, r.de, nouns);
        try {
            CoreTest.Fake f = new CoreTest.Fake();
            f.answers.put("sl=de&tl=en", CoreTest.gObj("same", "de", GLEICH_EN, "\"de\""));
            f.answers.put("sl=de&tl=fa", CoreTest.gObj("حتی", "de", null, "\"de\""));
            Engine eng = new Engine(f);
            Lookup l = eng.translate("gleich", Lang.DE, Services.GOOGLE, 1);
            Lookup.Result fa = l.result(Lang.FA);
            eq("یکسان", fa.text, "gleich: the dictionary's adjective, not حتی (even)");
            eq(2, fa.senses.size(), "Persian meanings per word kind, as in English");
            eq("adjective", fa.senses.get(0).pos, "the adjective first, as in English");
            eq(java.util.Arrays.asList("یکسان", "برابر"), fa.senses.get(0).terms, "the adjective's words");
            eq("adverb", fa.senses.get(1).pos, "then the adverb");
            eq(java.util.Arrays.asList("الان", "فوراً"), fa.senses.get(1).terms, "the adverb's words");
            eq("same", l.result(Lang.EN).text, "English as the service gave it");
            eq(2, l.result(Lang.EN).senses.size(), "with its kinds");
            java.util.Set<String> dictKinds = new java.util.HashSet<>(java.util.Arrays.asList("adjective", "adverb"));
            eq(java.util.Arrays.asList("Adjective", "Adverb"), Senses.kinds(l, dictKinds, null, false), "the word kinds row");
            eq("Adjective", Senses.shownKind(l), "the translation shown is the adjective");
            eq("الان", Senses.ofKind(l, "Adverb").label, "tapping Adverb shows its Persian meaning");
            eq(2, Senses.of(l, null, dictKinds).size(), "a meaning to choose per kind");

            // translated as the adverb: the dictionary's adverb
            f.answers.put("sl=de&tl=en", CoreTest.gObj("immediately", "de", GLEICH_EN, "\"de\""));
            l = eng.translate("gleich", Lang.DE, Services.GOOGLE, 1);
            eq("الان", l.result(Lang.FA).text, "gleich as \"immediately\": the adverb الان");

            // a Persian list with one kind only: the other kind is added, the service's word stays, nothing twice
            f.answers.put("sl=de&tl=en", CoreTest.gObj("same", "de", GLEICH_EN, "\"de\""));
            f.answers.put("sl=de&tl=fa", CoreTest.gObj("همان", "de",
                    "[{\"pos\":\"adjective\",\"terms\":[\"همان\",\"مثل\"],\"base_form\":\"gleich\"}]", "\"de\""));
            l = eng.translate("gleich", Lang.DE, Services.GOOGLE, 1);
            fa = l.result(Lang.FA);
            eq("همان", fa.text, "a word of the service's own list stays");
            eq(2, fa.senses.size(), "the missing adverb added");
            eq(java.util.Arrays.asList("همان", "مثل"), fa.senses.get(0).terms, "the service's adjectives as they were");
            eq(java.util.Arrays.asList("الان", "فوراً"), fa.senses.get(1).terms, "the dictionary's adverbs");

            // two words of the service that the dictionary does not have: its own pair instead, theirs below
            f.answers.put("sl=de&tl=en", CoreTest.gObj("even", "de", null, "\"de\""));
            f.answers.put("sl=de&tl=fa", CoreTest.gObj("حتی", "de", null, "\"de\""));
            l = eng.translate("gleich", Lang.DE, Services.GOOGLE, 1);
            eq("same · یکسان", l.result(Lang.EN).text + " · " + l.result(Lang.FA).text, "gleich is not even · حتی");
            ok(l.result(Lang.EN).senses.get(0).terms.contains("even") && l.result(Lang.FA).senses.get(0).terms.contains("حتی"), "the service's words stay below");
            eng.shutdown();
        } finally {
            Engine.polish = before;
        }

        // nouns without a list keep the service's word, and get the dictionary's meanings
        Polish p = new Polish(ed, dd, r.en, r.de, nouns);
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "appointment", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "قرار ملاقات", new ArrayList<>()));
        Lookup t = p.apply(new Lookup("Termin", Lang.DE, rs, "Google", 1));
        eq("قرار ملاقات", t.result(Lang.FA).text, "Termin keeps the service's word");
        eq(java.util.Arrays.asList("قرار ملاقات", "وقت", "نوبت", "مهلت"), t.result(Lang.FA).senses.get(0).terms, "and lists the dictionary's");
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "roll", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "نان", new ArrayList<>()));
        eq("نان", p.apply(new Lookup("Brötchen", Lang.DE, rs, "Google", 1)).result(Lang.FA).text,
                "نان is part of the dictionary's نان کوچک: kept");
        // an English word: the same with German as the other answer (even → حتی is right, and kept)
        rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.FA, "حتی", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.DE, "sogar", new ArrayList<>()));
        Lookup ev = p.apply(new Lookup("even", Lang.EN, rs, "Google", 1));
        eq("حتی", ev.result(Lang.FA).text, "even → حتی stays");
        eq("adverb", ev.result(Lang.FA).senses.get(0).pos, "with the dictionary's kinds");
    }

    static String wiki(String wikitext) {
        return "{\"parse\":{\"wikitext\":" + jsonString(wikitext) + "}}";
    }

    /** German Wiktionary (shortened): gleiche is a form of the verb gleichen and of the adjective gleich. */
    static final String GLEICHE_PAGE = "== gleiche ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Konjugierte Form|Deutsch}} ===\n"
            + "{{Grammatische Merkmale}}\n*1. Person Singular Indikativ Präsens Aktiv des Verbs '''[[gleichen]]'''\n"
            + "{{Grundformverweis Konj|gleichen}}\n\n=== {{Wortart|Deklinierte Form|Deutsch}} ===\n"
            + "{{Grammatische Merkmale}}\n*Nominativ Singular Femininum Positiv der starken Flexion des Adjektivs '''[[gleich]]'''\n"
            + "{{Grundformverweis Dekl|gleich}}\n";
    static final String GLEICHEN_PAGE = "== gleichen ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Verb|Deutsch}} ===\n"
            + "{{Bedeutungen}}\n:[1] wenige oder keine Unterschiede zu einer anderen Sache aufweisen\n\n"
            + "{{Synonyme}}\n:[1] [[ähneln]], [[entsprechen]]\n\n{{Gegenwörter}}\n:[1] [[unterscheiden]]\n\n"
            + "{{Beispiele}}\n:[1] Zwillinge ''gleichen'' sich.\n";
    static final String GLEICH_PAGE = "== gleich ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Adjektiv|Deutsch}} ===\n"
            + "{{Bedeutungen}}\n:[1] in jeder [[Hinsicht]] [[einander]] [[ähnelnd]]; so [[geartet]], dass die [[Eigenschaft]]en "
            + "[[zwei]]er Dinge sich [[wenig]] [[beziehungsweise]] [[gar nicht]] [[unterscheiden]]\n:[2] sich nicht [[verändern]]d\n\n"
            + "{{Synonyme}}\n:[1] [[identisch]], sehr [[ähnlich]]\n\n"
            + "{{Gegenwörter}}\n:[1] [[unterschiedlich]], [[anders]], [[verschieden]], [[ungleich]]\n\n"
            + "{{Beispiele}}\n:[1] Wir haben ja die ''gleichen'' Schuhe an!\n";

    static String adjectiveDrawing(int id, String keyword) {
        return drawing(id, keyword, "qualifying adjective,core vocabulary-communication").replace("\"type\":3", "\"type\":4");
    }

    /**
     * gleiche (gleich + e, or "ich gleiche" of gleichen), translated "same": the base form, the meaning, the
     * picture and the conjugation all follow the adjective gleich, as the translation does.
     */
    static void gleiche() throws IOException {
        // the service names a base form for each group: the one of the group holding the translation
        String groups = "[{\"pos\":\"adjective\",\"terms\":[\"same\",\"equal\",\"identical\"],\"base_form\":\"gleich\",\"pos_enum\":3},"
                + "{\"pos\":\"verb\",\"terms\":[\"resemble\",\"be like\"],\"base_form\":\"gleichen\",\"pos_enum\":2}]";
        eq("gleich", Services.parseGoogle(CoreTest.gObj("same", "de", groups, "\"de\""), Lang.EN).baseForm,
                "translated \"same\": a form of the adjective gleich");
        eq("gleichen", Services.parseGoogle(CoreTest.gObj("resemble", "de", groups, "\"de\""), Lang.EN).baseForm,
                "translated \"resemble\": a form of the verb gleichen");
        eq("gleichen", Services.parseGoogle(CoreTest.gObj("alike", "de", groups, "\"de\""), Lang.EN).baseForm,
                "the translation in no group: the verb's, as before (habe → haben)");
        String arr = "[[[\"same\",\"gleiche\",null,null,10]],[[\"adjective\",[\"same\",\"equal\"],[],\"gleich\",3],"
                + "[\"verb\",[\"resemble\"],[],\"gleichen\",2]],\"de\"]";
        eq("gleich", Services.parseGoogle(arr, Lang.EN).baseForm, "the older array form too");

        // the whole lookup, as Google answers it
        CoreTest.Fake f = new CoreTest.Fake();
        f.answers.put("sl=de&tl=en", CoreTest.gObj("same", "de", groups, "\"de\""));
        f.answers.put("sl=de&tl=fa", CoreTest.gObj("همان", "de", "[{\"pos\":\"adjective\",\"terms\":[\"همان\",\"یکسان\",\"برابر\"],"
                + "\"base_form\":\"gleich\"},{\"pos\":\"verb\",\"terms\":[\"شبیه بودن\"],\"base_form\":\"gleichen\"}]", "\"de\""));
        Engine eng = new Engine(f);
        Lookup l = eng.translate("gleiche", Lang.DE, Services.GOOGLE, 1);
        eng.shutdown();
        eq("gleich", l.baseForm, "gleiche → gleich");

        // its meaning: gleich's, not the verb gleichen's
        java.util.Map<String, String> pages = new java.util.HashMap<>();
        pages.put(Meaning.wiktionaryUrl("de", "gleiche"), wiki(GLEICHE_PAGE));
        pages.put(Meaning.wiktionaryUrl("de", "gleichen"), wiki(GLEICHEN_PAGE));
        pages.put(Meaning.wiktionaryUrl("de", "gleich"), wiki(GLEICH_PAGE));
        List<String> asked = new ArrayList<>();
        MeaningSource.Fetch net = url -> {
            asked.add(url);
            String p = pages.get(url);
            return p == null ? "" : p;
        };
        Meaning m = MeaningSource.loadText(l, net, r);
        eq(Meaning.NOTE_BASE, m.note, "gleiche: the meaning of its dictionary form");
        eq("gleich", m.noteWord, "\"Meaning of gleich\", as translated");
        eq("Adjective", m.senses.isEmpty() ? "" : m.senses.get(0).pos, "an adjective's meaning");
        ok(!asked.contains(Meaning.wiktionaryUrl("de", "gleichen")), "the verb is not even looked up");

        // a service that named the verb's base form: the meaning still follows the translation's kind
        Lookup verbBase = new Lookup("gleiche", Lang.DE, l.results, "Google", 1, "", "gleichen");
        m = MeaningSource.loadText(verbBase, net, r);
        eq("gleich", m.noteWord, "translated as an adjective: gleich, not the verb gleichen");
        // no word kinds at all (the backup service): the dictionaries pair "same" with gleich
        Lookup plain = new Lookup("gleiche", Lang.DE, java.util.Arrays.asList(new Lookup.Result(Lang.EN, "same", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "همان", new ArrayList<>())), "MyMemory", 1);
        eq("gleich", MeaningSource.loadText(plain, net, r).noteWord, "no kinds: the form the dictionaries pair with \"same\"");
        // translated as the verb: the verb
        List<Lookup.Result> verbRs = java.util.Arrays.asList(new Lookup.Result(Lang.EN, "resemble",
                java.util.Arrays.asList(new Lookup.Sense("verb", java.util.Arrays.asList("resemble", "be like")))),
                new Lookup.Result(Lang.FA, "شبیه بودن", java.util.Arrays.asList(new Lookup.Sense("verb", java.util.Arrays.asList("شبیه بودن")))));
        Lookup asVerb = new Lookup("gleiche", Lang.DE, verbRs, "Google", 1, "", "gleichen");
        eq("gleichen", MeaningSource.loadText(asVerb, net, r).noteWord, "translated \"resemble\": the verb gleichen");

        // its picture: the drawing of gleich (equal · same), not a photo of something different
        StockPhotos.key = "k";
        pages.put(Pictograms.searchUrl(Lang.DE, "gleich"), "[" + adjectiveDrawing(4667, "gleich,egal,identisch") + "]");
        pages.put(Pictograms.searchUrl(Lang.EN, "same"), "[" + adjectiveDrawing(4667, "equal,same,the same") + "]");
        pages.put(StockPhotos.searchUrl(Lang.EN, "same"), "{\"hits\":[" + hit("https://cdn.pixabay.com/different.jpg", "different, same, apples")
                + "," + hit("https://cdn.pixabay.com/equal.jpg", "same, equal, twins") + "]}");
        m = MeaningSource.load(verbBase, net, r);
        eq(Pictograms.imageUrl(4667), m.image, "gleiche: the drawing of gleich (same)");
        // no drawing: a photo, but not one tagged with the meaning's opposite (different)
        pages.remove(Pictograms.searchUrl(Lang.DE, "gleich"));
        m = MeaningSource.load(verbBase, net, r);
        eq("https://cdn.pixabay.com/equal.jpg", m.image, "not the photo tagged \"different\"");
        ok(MeaningSource.opposites(m.antonyms.isEmpty() ? MeaningSource.loadText(l, net, r) : m, r).contains("different"),
                "verschieden is \"different\" in English");
        eq("", StockPhotos.best("{\"hits\":[" + hit("https://cdn.pixabay.com/d.jpg", "same, different") + "]}", "same", 2, null,
                new java.util.HashSet<>(java.util.Arrays.asList("different"))), "an opposite tag: not taken");
        String[] un = StockPhotos.bestUnsplash("{\"results\":[{\"urls\":{\"small\":\"https://x/d\"},"
                + "\"alt_description\":\"two different cups of the same size\"}]}", "same", new java.util.HashSet<>(java.util.Arrays.asList("different")));
        eq(null, un, "Unsplash: not a photo described as different");
        StockPhotos.key = "";

        // no conjugation of gleichen for gleiche translated as the adjective; still for "ich gleiche"
        ok(!Verbs.of(l).containsKey(Lang.DE), "gleiche as gleich: no German conjugation");
        Lookup noBase = new Lookup("gleiche", Lang.DE, plain.results, "MyMemory", 1);
        eq("gleichen", Verbs.of(noBase).get(Lang.DE), "without a base form: the verb gleichen, as before");
    }

    /** Base forms, the instant offline answer and missing words found by the audit of the frequency lists. */
    static void audit(Words en, Words de) {
        // German: a sure verb form, an adjective of the dictionary, then rule-guessed verbs that are words
        String[][] first = {{"wartet", "warten"}, {"kostet", "kosten"}, {"passt", "passen"}, {"vermisst", "vermissen"},
                {"verlässt", "verlassen"}, {"hätte", "haben"}, {"möchte", "mögen"}, {"wüsste", "wissen"},
                {"gewöhnt", "gewöhnen"}, {"gehörst", "gehören"}, {"kennengelernt", "kennenlernen"},
                {"echte", "echt"}, {"nette", "nett"}, {"schlechte", "schlecht"}, {"harte", "hart"}, {"perfekte", "perfekt"},
                {"monate", "Monat"}, {"worte", "Wort"}, {"gleiche", "gleich"}, {"schöne", "schön"}, {"bessere", "besser"},
                {"wahre", "wahr"}, {"jungen", "jung"}, {"roten", "rot"}, {"besten", "gut"}, {"nächsten", "nächste"}, {"höchsten", "hoch"}, {"näheren", "nah"},
                {"letzten", "letzte"}, {"schönste", "schön"}, {"wichtigste", "wichtig"}, {"größer", "groß"},
                {"größte", "groß"}, {"länger", "lang"}, {"älter", "alt"}, {"stärker", "stark"}, {"höher", "hoch"},
                {"öfter", "oft"}, {"machten", "machen"}, {"erwarte", "erwarten"}, {"heiße", "heißen"},
                {"Jungen", "Junge"}, {"gefahren", "fahren"}, {"Häuser", "Haus"}, {"letzter", "letzte"},
                {"mach", "machen"}, {"sag", "sagen"}, {"Kindern", "Kind"}, {"Lebens", "Leben"}, {"Vaters", "Vater"},
                {"kennenzulernen", "kennenlernen"}, {"gewarnt", "warnen"}};
        for (String[] x : first) {
            List<String> b = r.bases(x[0], Lang.DE);
            eq(x[1], b.isEmpty() ? null : b.get(0), x[0] + " → " + x[1] + ": " + b);
        }
        // no base forms that are no words, nor readings of other kinds first
        for (String[] x : new String[][]{{"wartet", "waren"}, {"echte", "echen"}, {"monate", "monaen"}, {"passt", "pasen"},
                {"hätte", "häten"}, {"gewöhnt", "wöhnen"}, {"machten", "machten"}})
            ok(!r.bases(x[0], Lang.DE).contains(x[1]), x[0] + " is not " + x[1] + ": " + r.bases(x[0], Lang.DE));
        for (String[] x : new String[][]{{"halte", "halt"}, {"liebst", "lieb"}, {"wege", "wegen"}})
            ok(!r.bases(x[0], Lang.DE).get(0).equals(x[1]), x[0] + " is not first " + x[1] + ": " + r.bases(x[0], Lang.DE));
        // genuinely both: kept, the service's base form decides the meaning (MeaningSource)
        ok(r.bases("heiße", Lang.DE).contains("heiß"), "heiße: also heiß");
        ok(r.bases("gleiche", Lang.DE).contains("gleichen"), "gleiche: also ich gleiche");
        List<Lookup.Result> hot = java.util.Arrays.asList(new Lookup.Result(Lang.EN, "hot", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "داغ", new ArrayList<>()));
        eq("heiß", MeaningSource.lemmas(new Lookup("heiße", Lang.DE, hot, "Google", 1, "", "heiß"), r, "heiße").get(0),
                "heiße translated \"hot\": heiß first");
        // English
        String[][] enFirst = {{"died", "die"}, {"lied", "lie"}, {"agreed", "agree"}, {"freed", "free"}, {"using", "use"},
                {"closer", "close"}, {"nicer", "nice"}, {"closest", "close"}, {"gotten", "get"}};
        for (String[] x : enFirst) {
            List<String> b = r.bases(x[0], Lang.EN);
            eq(x[1], b.isEmpty() ? null : b.get(0), x[0] + " → " + x[1] + ": " + b);
        }

        // automatic: a German word only the English dictionary has is not answered in English
        Dict ed = r.enDict, dd = r.deDict;
        for (String w : new String[]{"war", "will", "half", "bat", "bring", "lag"})
            eq(null, Dict.choose(w, null, false, 0, ed, dd, en, de), w + ": the service decides, not the English dictionary");
        Lookup war = Dict.choose("war", null, true, 0, ed, dd, en, de);
        eq(Lang.DE, war == null ? null : war.source, "war without a service: German (more common there)");
        eq("sein", war == null ? null : war.baseForm, "war: a form of sein");
        eq(Lang.EN, Dict.choose("house", null, false, 0, ed, dd, en, de).source, "an English word still is English");

        // a headword that is also a form of a common verb gets the verb's meaning
        Lookup weiss = Dict.choose("weiß", null, false, 0, ed, dd, en, de);
        eq("white", weiss.result(Lang.EN).text, "weiß: white first");
        ok(kinds(weiss.result(Lang.FA)).contains("verb") && terms(weiss.result(Lang.FA)).contains("دانستن"),
                "weiß: also wissen " + terms(weiss.result(Lang.FA)));
        Lookup saw = Dict.choose("saw", Lang.EN, true, 0, ed, dd, en, de);
        eq("sehen", saw.result(Lang.DE).text, "saw: past of see first");
        eq("see", saw.baseForm, "saw: base form see");
        ok(terms(saw.result(Lang.DE)).contains("Säge"), "saw: still the tool");
        for (String w : new String[]{"said", "felt", "won", "thought"})
            eq("verb", Dict.choose(w, Lang.EN, true, 0, ed, dd, en, de).result(Lang.DE).senses.get(0).pos, w + ": the verb first");
        Lookup left = Dict.choose("left", Lang.EN, true, 0, ed, dd, en, de);
        eq("links", left.result(Lang.DE).text, "left: the direction first");
        ok(kinds(left.result(Lang.DE)).contains("verb"), "left: also leave");
        Lookup heiss = Dict.choose("heiß", Lang.DE, true, 0, ed, dd, en, de);
        ok(!kinds(heiss.result(Lang.EN)).contains("verb"), "heiß is no form of heißen (only its imperative)");
        Lookup gefallen = Dict.choose("gefallen", Lang.DE, true, 0, ed, dd, en, de);
        ok(!terms(gefallen.result(Lang.EN)).contains("fall"), "gefallen is a verb of its own: " + terms(gefallen.result(Lang.EN)));

        // a capital at the start of a sentence
        eq("unter", dd.find("Unter").word, "Unter: the preposition, not the card");
        eq("Essen", dd.find("Essen").word, "Essen: the noun");
        eq("Sie", dd.find("Sie").word, "Sie stays");
        eq("sun", ed.find("Sun").word, "Sun: the sun");
        eq("man", ed.find("Man").word, "Man: man");
        eq("China", ed.find("China").word, "China: the country, not porcelain");

        // very common words added by hand (tools/dict_additions.txt)
        for (String w : new String[]{"das", "den", "dem", "dir", "sich", "eine", "genau", "gern", "sogar", "woher", "Eltern",
                "Ahnung", "Mama", "Papa", "super", "tschüss", "hoffentlich", "Beruf", "Politik", "im", "zum", "zur", "am",
                "ins", "vom", "beim"}) {
            Dict.Entry e = dd.find(w);
            ok(e != null && e.word.equals(w), "German dictionary has " + w);
        }
        for (String w : new String[]{"him", "them", "would", "could", "any", "anything", "else", "ago", "soon", "wake", "suit",
                "hero", "photo", "weekend", "favorite", "silly", "simply", "entire", "nobody", "myself", "upon", "whose"}) {
            Dict.Entry e = ed.find(w);
            ok(e != null && e.word.equals(w), "English dictionary has " + w);
        }
        eq("پدر و مادر", dd.lookup("Eltern", 0).result(Lang.FA).text, "Eltern in Persian");
        eq("in the", dd.lookup("im", 0).result(Lang.EN).text, "im = in dem");
        eq("آخر هفته", ed.lookup("weekend", 0).result(Lang.FA).text, "weekend in Persian");
        ok(ed.rank("him") < ed.rank("weekend") && dd.rank("das") < dd.rank("Politik"), "added at their frequency rank");
    }

    private static List<String> kinds(Lookup.Result x) {
        List<String> out = new ArrayList<>();
        for (Lookup.Sense s : x.senses) out.add(s.pos);
        return out;
    }

    private static List<String> terms(Lookup.Result x) {
        List<String> out = new ArrayList<>();
        for (Lookup.Sense s : x.senses) out.addAll(s.terms);
        return out;
    }

    static void progress() {
        Progress p = new Progress();
        long day = Progress.DAY, now = 1_800_000_000_000L;
        eq(0, p.streak(now), "no streak yet");
        eq(-1, p.accuracy(now), "no accuracy yet");
        p.add(now - 3 * day, Progress.REVIEWS, 4);
        p.add(now - 2 * day, Progress.SAVED, 1);
        p.add(now - day, Progress.PRACTICE, 5);
        p.add(now - day, Progress.PRACTICE_RIGHT, 4);
        eq(3, p.streak(now), "three days in a row up to yesterday (today not started)");
        p.add(now, Progress.REVIEWS, 2);
        p.add(now, Progress.REVIEWS_RIGHT, 2);
        eq(4, p.streak(now), "four with today");
        eq(0, p.streak(now + 2 * day), "a missed day ends it");
        eq(4, p.bestStreak(), "the best streak stays");
        p.add(now - 20 * day, Progress.LEARNED, 3);
        p.add(now, Progress.LEARNED, 2);
        eq(java.util.Arrays.asList(0, 3, 0, 2), p.weeks(now, Progress.LEARNED, 4), "learned per week, oldest first");
        eq(55, p.accuracy(now), "6 of 11 right (4 reviews unanswered right)");
        Progress back = new Progress();
        back.read(Json.obj(Json.parse(p.toJson(now))));
        eq(p.toJson(now), back.toJson(now), "saved and read back the same");
    }

    static void scanText() {
        List<ScanText.Item> w = new ArrayList<>();
        w.add(new ScanText.Item("Notausgang", 10, 10, 200, 40));
        w.add(new ScanText.Item("Bitte", 10, 60, 80, 90));
        w.add(new ScanText.Item("freihalten.", 90, 60, 220, 90));
        w.add(new ScanText.Item("Exit", 10, 200, 60, 230));
        eq("freihalten", ScanText.at(w, 150, 75, 30).text, "a tap on a word");
        eq("Exit", ScanText.at(w, 70, 215, 40).text, "a tap next to a word");
        eq("Notausgang", ScanText.at(w, 195, 45, 10).text, "a tap just under the end of a long word");
        eq(null, ScanText.at(w, 600, 600, 30), "a tap far from every word");
        ok(ScanText.aboveLevel("B2", "A2"), "B2 is above A2");
        ok(!ScanText.aboveLevel("A1", "A2"), "A1 is not");
        ok(!ScanText.aboveLevel(null, "A2"), "an unknown word is not marked");
    }

    static String jsonString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    static String result(Lookup l, Lang t) {
        for (Lookup.Result x : l.results) if (x.lang == t) return x.text;
        return "";
    }
}
