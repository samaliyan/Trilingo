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
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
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
}
