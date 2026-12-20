package io.github.samaliyan.trilingo;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Small fixes of 1.76 whose logic is plain Java: a correction from an older check is not applied to changed
 * text, a web page is read in the character set its server names, and a translation answer that cannot be
 * read is not taken for "the service has nothing for this word". No network, no Android.
 */
public class SmallFixTest {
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
        checkFixes();
        pageCharset();
        unreadableAnswer();
        smallWordsNoPicture();
        adverbDrawing();
        dayExample();
        shadowingMarksInWords();
        pluralRoundKept();
        noInternetMessage();
        senseRequestCancelled();
        readerLanguage();
        speechChunks();
        allDayEvent();
        widgetTaps();
        offlineModelsWithoutMlKit();
        scanPhotoDeleted();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ "no internet" for a chosen meaning (1.86)

    /** A chosen meaning that fails says "no internet" when that is the reason, as a lookup does. */
    static void noInternetMessage() {
        Engine.Failure offline = new Engine.Failure(true, null);
        Engine.Failure unreachable = new Engine.Failure(false, true, false, null);
        Engine.Failure service = new Engine.Failure(false, false, false, null);
        ok(Engine.Failure.noInternet(offline, true, true), "could not connect: no internet");
        ok(Engine.Failure.noInternet(service, false, true), "no network: no internet");
        ok(Engine.Failure.noInternet(null, false, false), "no network, not a translation failure: no internet");
        ok(Engine.Failure.noInternet(unreachable, true, false), "nothing answered on a sign-in network: no internet");
        ok(!Engine.Failure.noInternet(unreachable, true, true), "nothing answered on working internet: a service error");
        ok(!Engine.Failure.noInternet(service, true, false), "a service answered with an error: a service error");
        ok(!Engine.Failure.noInternet(null, true, true), "another error while online: a service error");
    }

    /** A phrasal verb's first meaning is fetched with the lookup's "still wanted": typing on gives it up at once. */
    static void senseRequestCancelled() {
        CoreTest.Fake f = new CoreTest.Fake();
        boolean cancelled = false;
        try {
            new Engine(f).translate("wear", Lang.EN, Services.GOOGLE, 1, () -> false);
        } catch (Engine.Failure e) {
            cancelled = e.cancelled;
        }
        ok(cancelled, "no longer wanted: given up as cancelled, not shown as a failure");
    }

    // ------------------------------------------------------------------ reader and letter fixes of 1.86

    /** One Persian word in an English or German text no longer turns the text away as Persian. */
    static void readerLanguage() {
        java.util.Set<String> de = new java.util.HashSet<>(java.util.Arrays.asList("ich", "habe", "heute", "mit", "meinem", "freund", "gesprochen", "er", "heißt", "und", "kommt", "aus"));
        java.util.function.Predicate<String> isDe = de::contains;
        java.util.function.Predicate<String> isEn = w -> false;
        eq(Lang.DE, Reading.language("Ich habe heute mit meinem Freund gesprochen. Er heißt Reza (رضا) und kommt aus Teheran.", isDe, isEn),
                "German with one Persian word is German");
        eq(Lang.FA, Reading.language("امروز با دوستم صحبت کردم. او اهل تهران است و Reza نام دارد.", isDe, isEn), "mostly Persian is Persian");
    }

    /** A long page is read aloud in pieces the engine takes (it cut off after 3900 characters). */
    static void speechChunks() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 200; i++) sb.append("Das ist der Satz Nummer ").append(i).append(" auf dieser langen Seite. ");
        String page = sb.toString().trim();
        java.util.List<String> cs = Reading.speechChunks(page, 1500);
        ok(cs.size() > 3, "several pieces: " + cs.size());
        StringBuilder back = new StringBuilder();
        for (String c : cs) {
            ok(c.length() <= 1500, "a piece fits: " + c.length());
            ok(c.endsWith("."), "cut at a sentence end: …" + c.substring(Math.max(0, c.length() - 20)));
            back.append(back.length() == 0 ? "" : " ").append(c);
        }
        eq(page, back.toString(), "nothing lost");
        StringBuilder one = new StringBuilder();
        for (int i = 0; i < 600; i++) one.append("wort ");
        for (String c : Reading.speechChunks(one.toString(), 1000)) ok(c.length() <= 1000 && !c.isEmpty(), "one long sentence is cut at spaces");
        eq(java.util.Collections.singletonList("Kurz."), Reading.speechChunks("Kurz.", 1500), "a short page is one piece");
        ok(Reading.speechChunks("", 1500).isEmpty(), "an empty page has none");
    }

    /** A deadline goes into the calendar as a real all-day event: midnight UTC to the next midnight UTC. */
    static void allDayEvent() {
        java.util.TimeZone berlin = java.util.TimeZone.getTimeZone("Europe/Berlin");
        long[] d = Letters.eventTimes(new int[]{2027, 3, 5}, "", berlin);
        java.util.Calendar utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(2027, 2, 5, 0, 0, 0);
        eq(utc.getTimeInMillis(), d[0], "all day starts at midnight UTC");
        eq(utc.getTimeInMillis() + 86_400_000L, d[1], "and ends at the next midnight UTC");
        long[] a = Letters.eventTimes(new int[]{2027, 3, 5}, "14:30", berlin);
        java.util.Calendar loc = java.util.Calendar.getInstance(berlin);
        loc.clear();
        loc.set(2027, 2, 5, 14, 30, 0);
        eq(loc.getTimeInMillis(), a[0], "an appointment at its local time");
        eq(loc.getTimeInMillis() + 3_600_000L, a[1], "for an hour");
    }

    // ------------------------------------------------------------------ no picture for small words

    static Lookup kindOf(String word, String pos, String en) {
        java.util.List<Lookup.Result> rs = new java.util.ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, en, java.util.Collections.singletonList(new Lookup.Sense(pos, java.util.Collections.singletonList(en)))));
        return new Lookup(word, Lang.DE, rs, "test", 0);
    }

    static void smallWordsNoPicture() {
        Meaning m = new Meaning(Lang.DE, "x");
        ok(MeaningSource.unpicturable(m, kindOf("manchmal", "adverb", "sometimes")), "an adverb has no picture");
        ok(MeaningSource.unpicturable(m, kindOf("obwohl", "conjunction", "although")), "a conjunction has no picture");
        ok(MeaningSource.unpicturable(m, kindOf("unter", "preposition", "under")), "a preposition has no picture");
        ok(!MeaningSource.unpicturable(m, kindOf("Hund", "noun", "dog")), "a noun may have one");
        ok(!MeaningSource.unpicturable(m, kindOf("gehen", "verb", "go")), "a verb may have one");
        ok(!MeaningSource.unpicturable(m, kindOf("müde", "adjective", "tired")), "an adjective may have one");
        ok(MeaningSource.unpicturable(m, kindOf("wir", "personal pronoun", "we")), "a kind of several words: its last");
        ok(MeaningSource.unpicturable(m, kindOf("manchmal", "Adverb", "sometimes")), "a kind in capitals (a service's)");
        // schnell translated by a service as "quickly" (an adverb), also an adjective among the translations
        java.util.List<Lookup.Result> rs = new java.util.ArrayList<>();
        java.util.List<Lookup.Sense> ss = new java.util.ArrayList<>();
        ss.add(new Lookup.Sense("adverb", java.util.Collections.singletonList("quickly")));
        ss.add(new Lookup.Sense("adjective", java.util.Collections.singletonList("fast")));
        rs.add(new Lookup.Result(Lang.EN, "quickly", ss));
        ok(!MeaningSource.unpicturable(m, new Lookup("schnell", Lang.DE, rs, "test", 0)), "also an adjective: may have one");
        // no kind from the lookup: the explanation's first kind decides
        Meaning adv = new Meaning(Lang.DE, "manchmal");
        adv.senses.add(new Meaning.Sense("Adverb", "nicht immer", ""));
        ok(MeaningSource.unpicturable(adv, kindOf("manchmal", "", "sometimes")), "kind from the explanation");
    }

    // ------------------------------------------------------------------ an adverb's drawing

    static void adverbDrawing() {
        // ARASAAC's drawings of "manchmal" (boxes, some ticked), of the kind it gives adverbs (4)
        String drawing = "[{\"_id\":27387,\"categories\":[\"unit of time\"],\"tags\":[],\"keywords\":["
                + "{\"keyword\":\"%s\",\"type\":4},{\"keyword\":\"%s\",\"type\":4}]}]";
        java.util.List<String> asked = new java.util.ArrayList<>();
        MeaningSource.Fetch net = url -> {
            asked.add(url);
            if (url.contains("/pictograms/en/search/sometimes")) return String.format(drawing, "sometimes", "occasionally");
            if (url.contains("/pictograms/de/search/manchmal")) return String.format(drawing, "manchmal", "gelegentlich");
            if (url.contains("arasaac")) return "[]";
            throw new java.io.IOException("not asked for in this test: " + url);
        };
        Meaning m = new Meaning(Lang.DE, "manchmal");
        m.image = "Sometimes_sign.jpg";
        m.imageSource = "Wikipedia";
        MeaningSource.picture(m, kindOf("manchmal", "adverb", "sometimes"), net, null, null);
        eq(Pictograms.imageUrl(27387), m.image, "manchmal: its drawing, not the photo of a sign");
        eq(Pictograms.SOURCE, m.imageSource, "by ARASAAC");
        for (String u : asked) ok(u.contains("arasaac"), "an adverb: only drawings are looked for: " + u);
        // a drawing whose words are not the translation shown is not taken
        Meaning n = new Meaning(Lang.DE, "nie");
        MeaningSource.picture(n, kindOf("nie", "adverb", "never"), net, null, null);
        eq("", n.image, "nie with no drawing found: no picture");
        // a conjunction is still not looked for at all
        asked.clear();
        Meaning c = new Meaning(Lang.DE, "obwohl");
        MeaningSource.picture(c, kindOf("obwohl", "conjunction", "although"), net, null, null);
        eq("", c.image, "a conjunction has no picture");
        ok(asked.isEmpty(), "nothing looked for a conjunction: " + asked);
        // the dictionary page's own drawing of an adverb stays
        Meaning own = new Meaning(Lang.DE, "unten");
        own.image = "Unten.svg";
        own.imageSource = "Wiktionary";
        MeaningSource.picture(own, kindOf("unten", "adverb", "below"), net, null, null);
        eq("Unten.svg", own.image, "Wiktionary's own picture kept");
        ok(MeaningSource.adverb(new Meaning(Lang.DE, "x"), kindOf("wo", "interrogative adverb", "where")), "an adverb of several words");
        ok(!MeaningSource.adverb(new Meaning(Lang.DE, "x"), kindOf("und", "conjunction", "and")), "no adverb");
        // an adverb that is also an adjective (genau: exactly · exact): a drawing or a tagged photo, never an
        // article's picture
        asked.clear();
        java.util.List<Lookup.Result> rs = new java.util.ArrayList<>();
        java.util.List<Lookup.Sense> ss = new java.util.ArrayList<>();
        ss.add(new Lookup.Sense("adverb", java.util.Collections.singletonList("exactly")));
        ss.add(new Lookup.Sense("adjective", java.util.Collections.singletonList("exact")));
        rs.add(new Lookup.Result(Lang.EN, "exactly", ss));
        Meaning genau = new Meaning(Lang.DE, "genau");
        MeaningSource.picture(genau, new Lookup("genau", Lang.DE, rs, "test", 0), net, null, null);
        eq("", genau.image, "genau: no drawing here, no photo of a sign");
        for (String u : asked) ok(!u.contains("wikipedia"), "no article looked for: " + u);
    }

    // ------------------------------------------------------------------ the word of the day's example

    static Stories.Line line(String t) {
        return new Stories.Line(t, "fa", "other");
    }

    static void dayExample() {
        java.util.List<Stories.Line> a = java.util.Arrays.asList(line("Manchmal gehe ich am Abend ins Kino."),
                line("Ich esse manchmal gern Pizza mit Freunden."), line("Manchmal."));
        java.util.List<java.util.List<Stories.Line>> src = new java.util.ArrayList<>();
        src.add(a);
        Stories.Line e = WordOfDay.example("manchmal", src);
        ok(e != null && e.text.startsWith("Manchmal gehe"), "a sentence of about seven words: " + (e == null ? null : e.text));
        int[] at = WordOfDay.place("Manchmal gehe ich ins Kino.", "manchmal");
        ok(at != null && at[0] == 0 && at[1] == 8, "found at a sentence's start");
        ok(WordOfDay.place("Das Essen ist gut.", "essen") == null, "essen is not Essen in the middle of a sentence");
        ok(WordOfDay.place("Wir sind satt. Essen wir später?", "essen") != null, "a small word at a second sentence's start");
        ok(WordOfDay.place("Wir sehen den berg.", "Berg") == null, "a noun only with its capital");
        ok(WordOfDay.place("Wir sehen den Berg.", "Berg") != null, "a noun with its capital");
        ok(WordOfDay.place("Ich hole dich ab.", "ho") == null, "whole words only");
        int[] two = WordOfDay.place("Ich rufe dich gleich zurück, okay?", "gleich zurück");
        ok(two != null && "gleich zurück".equals("Ich rufe dich gleich zurück, okay?".substring(two[0], two[1])), "several words");
        ok(WordOfDay.place("Wir waren bei Dr. Berg in der Praxis.", "Berg") == null, "Dr. Berg is a name");
        ok(WordOfDay.place("Er sagt: Essen ist fertig.", "essen") == null, "a capital after a colon is a noun");
        ok(WordOfDay.place("Am 3. Morgen kam er.", "morgen") == null, "a number's dot starts no sentence");
        eq("cities", WordOfDay.englishPlural("city"), "city");
        eq("days", WordOfDay.englishPlural("day"), "day");
        eq("boxes", WordOfDay.englishPlural("box"), "box");
        eq("dogs", WordOfDay.englishPlural("dog"), "dog");
        // a verb's other forms: ging, gegangen; not "stehe" of "stehe auf"
        java.util.List<String> gehen = WordOfDay.verbForms(Conjugation.of(Lang.DE, "gehen"));
        ok(gehen.contains("ging") && gehen.contains("gegangen") && gehen.contains("geht") && !gehen.contains("gehen"), "forms of gehen: " + gehen);
        java.util.List<String> auf = WordOfDay.verbForms(Conjugation.of(Lang.DE, "aufstehen"));
        ok(auf.contains("aufgestanden") && !auf.contains("stehe") && !auf.contains("stand"), "forms of aufstehen: " + auf);
        java.util.List<String> go = WordOfDay.verbForms(Conjugation.of(Lang.EN, "go"));
        ok(go.contains("went") && go.contains("gone") && go.contains("going") && go.contains("goes"), "forms of go: " + go);
        ok(WordOfDay.verbForms(null).isEmpty(), "no table: no forms");
        java.util.List<String> f = new java.util.ArrayList<>(java.util.Arrays.asList("gehen"));
        f.addAll(gehen);
        java.util.List<java.util.List<Stories.Line>> s3 = new java.util.ArrayList<>();
        s3.add(java.util.Arrays.asList(line("Gestern ging ich mit Anna ins Kino."), line("Wir gehen morgen mit Anna ins Kino.")));
        Stories.Line g = WordOfDay.example(f, s3);
        ok(g != null && g.text.startsWith("Wir gehen"), "the word itself before another form when as good");
        s3.set(0, java.util.Arrays.asList(line("Gestern ging ich mit Anna ins Kino.")));
        g = WordOfDay.example(f, s3);
        ok(g != null && g.text.startsWith("Gestern ging"), "another form when the word itself is not there");
        int[] gp = WordOfDay.place("Gestern ging ich mit Anna ins Kino.", f);
        ok(gp != null && gp[0] == 8 && gp[1] == 12, "the form found is the one in bold");
        // too short, too long, no translation: not taken; then the next source
        java.util.List<java.util.List<Stories.Line>> s2 = new java.util.ArrayList<>();
        s2.add(java.util.Arrays.asList(line("Manchmal."), new Stories.Line("Manchmal regnet es hier sehr lange.", "", "")));
        s2.add(java.util.Arrays.asList(line("Manchmal regnet es den ganzen Tag.")));
        Stories.Line e2 = WordOfDay.example("manchmal", s2);
        ok(e2 != null && e2.text.contains("ganzen Tag"), "the next source when the first has none fit");
        eq(null, WordOfDay.example("Fernweh", s2), "none: null");
        eq(null, WordOfDay.example("", s2), "no word: null");
        // the app's own sentences have one for manchmal and for immer
        try {
            java.util.List<java.util.List<Stories.Line>> real = new java.util.ArrayList<>();
            String dir = "app/src/main/assets/";
            try (java.io.InputStream in = new java.io.FileInputStream(dir + "phrases.txt")) {
                real.add(Phrases.lines(Phrases.read(in), Lang.DE));
            }
            try (java.io.InputStream in = new java.io.FileInputStream(dir + "dialogues.txt")) {
                real.add(Dialogues.lines(Dialogues.read(in).dialogues, Lang.DE));
            }
            try (java.io.InputStream in = new java.io.FileInputStream(dir + "stories_de.txt")) {
                real.add(Stories.sentences(Stories.read(in), "C2", 0, 99));
            }
            for (String w : new String[]{"manchmal", "immer", "heute"}) {
                Stories.Line x = WordOfDay.example(w, real);
                ok(x != null && WordOfDay.place(x.text, w) != null && !x.fa.isEmpty(), w + ": an example with a translation: " + (x == null ? null : x.text));
            }
        } catch (java.io.IOException ex) {
            ok(false, "the app's sentences: " + ex);
        }
    }

    // ------------------------------------------------------------------ Check a sentence

    static void checkFixes() {
        String s = "Ich gehe gestern nach Hause";
        eq("Ich ging gestern nach Hause", Exercises.applyFix(s, s, 4, 4, "ging"), "fix applied in place");
        // the field keeps the spaces around the sentence; the fix goes into the sentence itself
        eq("  Ich ging gestern nach Hause\n", Exercises.applyFix("  " + s + "\n", s, 4, 4, "ging"), "spaces around kept");
        // the text was changed after the check: the old correction's place is no longer the mistake's
        eq(null, Exercises.applyFix("Ich gehe morgen nach Hause", s, 4, 4, "ging"), "changed text: not applied");
        eq(null, Exercises.applyFix("Wir gehe gestern nach Hause", s, 4, 4, "ging"), "changed before the place: not applied");
        eq(null, Exercises.applyFix("", s, 4, 4, "ging"), "emptied: not applied");
        // numbers from the service out of range never end the app
        eq(s + "!", Exercises.applyFix(s, s, 999, 3, "!"), "offset past the end");
        eq("X" + s.substring(0), Exercises.applyFix(s, s, -5, 0, "X"), "negative offset");
        eq("Ich ", Exercises.applyFix(s, s, 4, Integer.MAX_VALUE, ""), "huge length");

        ok(!Exercises.stale(" " + s + " ", s), "only spaces added: still the checked sentence");
        ok(Exercises.stale(s + " heute", s), "a word added: stale");
        ok(Exercises.stale("", s), "emptied: stale");
        ok(!Exercises.stale("anything", null), "nothing checked: nothing stale");
    }

    // ------------------------------------------------------------------ Reader: a page's character set

    static void pageCharset() {
        Charset cp1252 = Charset.forName("windows-1252");
        String text = "<html><body><p>Grüße aus Köln – schön!</p></body></html>";
        byte[] latin = text.getBytes(cp1252);
        // the server names the character set only in its header (no <meta charset> in the page)
        eq(text, Reading.decode(latin, "text/html; charset=windows-1252"), "header charset used");
        eq(text, Reading.decode(latin, "text/html;charset=\"Windows-1252\""), "quoted, no space, any case");
        String plain = "<p>Grüße aus Köln</p>";
        eq(plain, Reading.decode(plain.getBytes(StandardCharsets.ISO_8859_1), "text/html; charset=ISO-8859-1"), "latin-1 header");
        ok(!plain.equals(Reading.decode(plain.getBytes(StandardCharsets.ISO_8859_1), null)), "without the header it is broken");
        // UTF-8 pages are unchanged, with or without a header
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        eq(text, Reading.decode(utf8, "text/html; charset=utf-8"), "utf-8 header");
        eq(text, Reading.decode(utf8, null), "no header: utf-8");
        eq(text, Reading.decode(utf8, "text/html"), "header without charset: utf-8");
        // a byte order mark wins over the header (it cannot be wrong; a server's setting can)
        byte[] bom = new byte[utf8.length + 3];
        bom[0] = (byte) 0xEF;
        bom[1] = (byte) 0xBB;
        bom[2] = (byte) 0xBF;
        System.arraycopy(utf8, 0, bom, 3, utf8.length);
        eq(text, Reading.decode(bom, "text/html; charset=windows-1252"), "BOM before header");
        // a name Java does not know: the page's own <meta>, else UTF-8
        String meta = "<html><head><meta charset=\"windows-1252\"></head><body>Grüße</body></html>";
        eq(meta, Reading.decode(meta.getBytes(cp1252), "text/html; charset=x-made-up"), "unknown header name: meta");
        eq(text, Reading.decode(utf8, "text/html; charset=%%%"), "bad header name: utf-8");
        // the header goes before the page's <meta> (the HTML rule)
        String wrongMeta = "<html><head><meta charset=\"iso-8859-2\"></head><body>Grüße – schön</body></html>";
        eq(wrongMeta, Reading.decode(wrongMeta.getBytes(cp1252), "text/html; charset=windows-1252"), "header before meta");
        // the old single-argument form still reads the <meta>
        eq(meta, Reading.decode(meta.getBytes(cp1252)), "meta only");

        eq("windows-1252", Reading.charset("text/html; charset=windows-1252"), "charset from header");
        eq("utf-8", Reading.charset("text/html; Charset='UTF-8'"), "quoted single, case");
        eq("iso-8859-1", Reading.charset("text/html; foo=bar; charset=ISO-8859-1; x=y"), "among parameters");
        eq(null, Reading.charset("text/html"), "none");
        eq(null, Reading.charset(null), "no header");
        eq(null, Reading.charset("text/html; charset="), "empty");
    }

    // ------------------------------------------------------------------ Translation: unreadable answer

    static String failure(String body) {
        try {
            Services.parseGoogle(body, Lang.EN);
            return "no failure";
        } catch (IOException e) {
            return new Engine.Failure(false, e).emptyAnswer() ? "nothing for the word" : "failed for now";
        }
    }

    static void unreadableAnswer() {
        // answered with 200 but not a translation: an error object, an empty list, a page, cut off
        eq("failed for now", failure("{}"), "empty object");
        eq("failed for now", failure("{\"error\":{\"code\":429,\"message\":\"Too many requests\"}}"), "error object");
        eq("failed for now", failure("[]"), "empty list");
        eq("failed for now", failure("[[],[]]"), "list without language");
        eq("failed for now", failure("<html>Please sign in</html>"), "a page");
        eq("failed for now", failure("{\"sentences\":[{\"trans\":\"Hal"), "cut off");
        eq("failed for now", failure(""), "nothing at all");
        // a real answer with nothing in it (a name, a typo): the service read the text and had nothing
        eq("nothing for the word", failure("{\"sentences\":[{\"trans\":\"\",\"orig\":\"xq\"}],\"src\":\"de\"}"), "object, nothing");
        eq("nothing for the word", failure("{\"sentences\":[],\"src\":\"de\"}"), "object, no sentences");
        eq("nothing for the word", failure("[[[\"\",\"xq\"]],null,\"de\"]"), "list form, nothing");
        eq("no failure", failure("{\"sentences\":[{\"trans\":\"house\",\"orig\":\"Haus\"}],\"src\":\"de\"}"), "a translation");
    }

    // ------------------------------------------------------------------ voice screens (fix-r6)

    /** The words the shadowing screen colours, said in words for TalkBack: the same words, in order. */
    static void shadowingMarksInWords() {
        String text = "Ich hab's heute nicht gewusst, oder?";
        int[] marks = {Shadowing.RIGHT, Shadowing.MISSED, Shadowing.CLOSE, Shadowing.SKIPPED, Shadowing.MISSED, Shadowing.RIGHT};
        eq(java.util.Arrays.asList("hab's", "gewusst"), Shadowing.wordsMarked(text, marks, Shadowing.MISSED), "missed words");
        eq(java.util.Arrays.asList("heute"), Shadowing.wordsMarked(text, marks, Shadowing.CLOSE), "nearly");
        eq(java.util.Arrays.asList("Ich", "oder"), Shadowing.wordsMarked(text, marks, Shadowing.RIGHT), "understood");
        // fewer marks than words: the rest is not marked at all
        eq(java.util.Arrays.asList("hab's"), Shadowing.wordsMarked(text, new int[]{2, 0}, Shadowing.MISSED), "short marks");
        ok(Shadowing.wordsMarked(null, marks, 0).isEmpty() && Shadowing.wordsMarked(text, null, 0).isEmpty(), "nothing");
        // the screen's marks come from the score of the same words
        Shadowing.Result r = Shadowing.score("Das Haus ist alt.", java.util.Arrays.asList("das haus ist kalt"), Lang.DE);
        eq(r.words.size(), Shadowing.wordsMarked("Das Haus ist alt.", r.marks, Shadowing.RIGHT).size()
                + Shadowing.wordsMarked("Das Haus ist alt.", r.marks, Shadowing.CLOSE).size()
                + Shadowing.wordsMarked("Das Haus ist alt.", r.marks, Shadowing.MISSED).size()
                + Shadowing.wordsMarked("Das Haus ist alt.", r.marks, Shadowing.SKIPPED).size(), "a mark for every word");
    }

    /** A plural round survives the screen being made anew: the nouns, and the one answered wrong asked again. */
    static void pluralRoundKept() {
        java.util.List<PluralDrill.Item> q = new java.util.ArrayList<>();
        java.util.Set<PluralDrill.Item> again = new java.util.HashSet<>();
        PluralDrill.Item haus = new PluralDrill.Item("Haus", "das", "Häuser"), tisch = new PluralDrill.Item("Tisch", "der", "Tische");
        q.add(haus);
        q.add(tisch);
        q.add(haus);            // answered wrong: asked again at the end
        again.add(haus);
        String saved = PluralDrill.save(q, again);
        java.util.List<PluralDrill.Item> q2 = new java.util.ArrayList<>();
        java.util.Set<PluralDrill.Item> again2 = new java.util.HashSet<>();
        ok(PluralDrill.restore(saved, q2, again2), "restored");
        eq(3, q2.size(), "three questions");
        eq("Häuser", q2.get(0).plural, "plural kept");
        eq("der", q2.get(1).article, "article kept");
        ok(q2.get(0) == q2.get(2), "the noun asked again is the same item");
        eq(1, again2.size(), "one asked again");
        ok(again2.contains(q2.get(0)), "the right one asked again");
        // a round without one answered wrong
        q.remove(2);
        again.clear();
        ok(PluralDrill.restore(PluralDrill.save(q, again), q2, again2) && q2.size() == 2 && again2.isEmpty(), "no repeat");
        // what does not fit is not taken: a new round is made
        ok(!PluralDrill.restore("", q2, again2) && q2.isEmpty(), "empty");
        ok(!PluralDrill.restore("Haus\tdas", q2, again2) && q2.isEmpty(), "a field missing");
        ok(!PluralDrill.restore("Haus\tdas\tHäuser\t+\n", q2, again2) && q2.isEmpty(), "a repeat before the noun");
        ok(!PluralDrill.restore("Haus\tdas\tHäuser\nHaus\tdas\tHäuser\n", q2, again2) && q2.isEmpty(), "a noun twice");
    }

    // ------------------------------------------------------------------ Word card taps, ML Kit, scan photo

    static void widgetTaps() {
        // a double tap on Got it: the second tap was made on the card just answered, the next one is stored now
        ok(!WidgetTaps.forCardOnView("de:Hund", "de:Katze", true), "a tap on the card before does not answer the next");
        ok(WidgetTaps.forCardOnView("de:Hund", "de:Hund", true), "a tap on the card on view counts");
        ok(WidgetTaps.forCardOnView(null, "de:Hund", false), "a tap drawn by the version before counts as before");
        ok(!WidgetTaps.forCardOnView(null, "de:Hund", true), "a tap for no card does not answer a card");
        // two widgets whose ids differ by 100 shared one PendingIntent (request codes 200 + id and 300 + id)
        java.util.Set<String> all = new java.util.HashSet<>();
        for (int id : new int[]{5, 105, 205}) for (String purpose : new String[]{"open", "word", "quick", "io.github.samaliyan.trilingo.CARD_GOOD"})
            ok(all.add(WidgetTaps.address(id, purpose, null)), "one address per widget and purpose: " + id + " " + purpose);
        ok(!WidgetTaps.address(5, "io.github.samaliyan.trilingo.CARD_GOOD", "de:Hund").equals(WidgetTaps.address(5, "io.github.samaliyan.trilingo.CARD_GOOD", "de:Katze")),
                "each card's buttons have their own address");
        ok(!WidgetTaps.address(1, "x", "a&k=b").equals(WidgetTaps.address(1, "x", "a")), "a key with URL marks stays apart");
        ok(WidgetTaps.address(7, "x", "fa:کتاب").startsWith("trilingo-card://7/x?k="), "a Persian key, encoded");
    }

    static void offlineModelsWithoutMlKit() {
        ok(!ModelState.mustAsk(ModelState.NONE), "none downloaded: ML Kit is not started");
        ok(ModelState.mustAsk(ModelState.SOME), "a download was started: asked");
        ok(ModelState.mustAsk(ModelState.UNKNOWN), "not known yet: asked once, so earlier models are not missed");
        eq(ModelState.NONE, ModelState.after(0), "no models found: none remembered");
        eq(ModelState.SOME, ModelState.after(2), "models found: some remembered");
    }

    static void scanPhotoDeleted() {
        ok(ScanText.scanPhotoMayGo(0, 0), "no camera opened in this process: the old photo goes");
        ok(ScanText.scanPhotoMayGo(1000, 1000), "this screen took the last photo: it goes when the screen closes");
        ok(!ScanText.scanPhotoMayGo(2000, 1000), "another screen opened the camera since: its photo stays");
        ok(!ScanText.scanPhotoMayGo(2000, 0), "a screen without a photo does not delete another's");
    }
}
