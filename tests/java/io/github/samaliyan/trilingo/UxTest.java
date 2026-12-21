package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Translate screen's order and lines (1.94): which translation comes first, a German verb's main forms, long
 * texts and their way to the reader.
 */
public final class UxTest {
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
        cardOrder();
        verbForms();
        longText();
        forReader();
        readerKeepsOneCopy();
        latinWords();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The cards of a lookup, sorted as the screen sorts them. */
    static List<Lang> order(Lang source, Lang learning, Lang own) {
        List<Lang> out = new ArrayList<>();
        for (Lang l : Lang.values()) if (l != source) out.add(l);
        out.sort((a, b) -> Integer.compare(Lang.rank(a, source, learning, own), Lang.rank(b, source, learning, own)));
        return out;
    }

    static void cardOrder() {
        // a Persian speaker learning German: an English word shows German first, then Persian
        eq(Arrays.asList(Lang.DE, Lang.FA), order(Lang.EN, Lang.DE, Lang.FA), "EN word, learning DE, own FA");
        // a Persian word: German (learned) before English
        eq(Arrays.asList(Lang.DE, Lang.EN), order(Lang.FA, Lang.DE, Lang.FA), "FA word, learning DE");
        // learning English: English first
        eq(Arrays.asList(Lang.EN, Lang.DE), order(Lang.FA, Lang.EN, Lang.FA), "FA word, learning EN");
        // a German word: the learner's own language first when German itself is learned
        eq(Arrays.asList(Lang.FA, Lang.EN), order(Lang.DE, Lang.DE, Lang.FA), "DE word, learning DE, own FA");
        // explanations in English: English before Persian
        eq(Arrays.asList(Lang.EN, Lang.FA), order(Lang.DE, Lang.DE, Lang.EN), "DE word, own EN");
        // the source itself is never ranked before a translation
        ok(Lang.rank(Lang.DE, Lang.DE, Lang.DE, Lang.FA) > Lang.rank(Lang.EN, Lang.DE, Lang.DE, Lang.FA), "source last");
    }

    static void verbForms() {
        eq("sieht · sah · hat gesehen", GermanVerbs.principalParts("sehen"), "sehen");
        eq("sieht fern · sah fern · hat ferngesehen", GermanVerbs.principalParts("fernsehen"), "fernsehen (separable)");
        eq("geht · ging · ist gegangen", GermanVerbs.principalParts("gehen"), "gehen (sein)");
        eq("macht · machte · hat gemacht", GermanVerbs.principalParts("machen"), "machen (regular)");
        eq("ist · war · ist gewesen", GermanVerbs.principalParts("sein"), "sein");
        ok(GermanVerbs.principalParts("Haus") == null, "a noun has no verb forms");
        ok(GermanVerbs.principalParts("geht") == null, "only an infinitive");
        ok(GermanVerbs.principalParts(null) == null, "null");
        ok(GermanVerbs.principalParts("") == null, "empty");
        ok(GermanVerbs.principalParts("gehen sie") == null, "not a phrase");
    }

    static void longText() {
        StringBuilder b = new StringBuilder();
        while (Text.collapse(b.toString()).length() <= Text.MAX_LEN) b.append("Das ist ein Satz.\n\n ");
        String t = b.toString();
        ok(Text.tooLong(t), "a long text is cut by a lookup");
        eq(Text.MAX_LEN, Text.clean(t).length() <= Text.MAX_LEN ? Text.MAX_LEN : -1, "clean cuts it");
        ok(Text.collapse(t).length() > Text.MAX_LEN, "collapse keeps it whole");
        ok(!Text.collapse(t).contains("\n") && !Text.collapse(t).contains("  "), "collapse joins the spaces");
        eq(Text.clean(t), Text.clean(Text.collapse(t)), "clean of the whole text is the field's text");
        ok(!Text.tooLong("Haus"), "a word is not too long");
        // spaces alone do not make a text too long
        StringBuilder sp = new StringBuilder("Haus");
        for (int i = 0; i < 600; i++) sp.append(' ');
        ok(!Text.tooLong(sp.toString()), "trailing spaces are not counted");
    }

    static void forReader() {
        // the reader gets the text with its lines (paragraphs), not the one line a lookup takes
        eq("Erster Absatz.\n\nZweiter Absatz.", Text.forReader("  Erster Absatz.\r\n\r\nZweiter Absatz.\n "), "lines kept");
        eq("a\nb", Text.forReader("a\rb"), "an old Mac line break");
        eq("", Text.forReader(null), "null");
        // at most READER_MAX characters (an intent past about half a megabyte is refused)
        StringBuilder b = new StringBuilder();
        while (b.length() < Text.READER_MAX + 50) b.append("Wort ");
        eq(Text.READER_MAX, Text.forReader(b.toString()).length(), "cut to READER_MAX");
        // a surrogate pair at the cut is not split
        StringBuilder e = new StringBuilder();
        for (int i = 0; i < Text.READER_MAX - 1; i++) e.append('a');
        e.append("\uD83D\uDE00 und mehr");
        String cut = Text.forReader(e.toString());
        ok(!Character.isHighSurrogate(cut.charAt(cut.length() - 1)), "no half emoji at the end");
        eq(Text.READER_MAX - 1, cut.length(), "cut before the pair");
    }

    /** The same text sent to the reader twice is kept once, and comes to the top with the page it was read to. */
    static void readerKeepsOneCopy() {
        java.io.File dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("ux-lib").toFile();
            Library lib = new Library(dir);
            String text = "Das ist ein Text.\n\nEr hat zwei Absätze und ist lang genug.";
            Library.Item a = lib.add(null, "", Lang.DE, text, 1000);
            ok(a != null, "kept");
            if (a == null) return;
            lib.update(a, 3, 5, 40, 2000);
            Library.Item other = lib.add(null, "", Lang.DE, "Ein anderer Text, ganz anders.", 3000);
            ok(other != null && other.id.equals(lib.items().get(0).id), "the newer text on top");
            int files = textFiles(dir);
            Library.Item again = lib.add(null, "", Lang.DE, text, 4000);
            ok(again != null && a.id.equals(again.id), "the same entry again");
            eq(2, lib.items().size(), "no second copy");
            eq(files, textFiles(dir), "no second file");
            eq(a.id, lib.items().get(0).id, "it comes to the top");
            // read again from the files: the place and the move to the top were saved
            Library back = new Library(dir);
            eq(a.id, back.items().get(0).id, "on top after a restart");
            eq(3, back.items().get(0).page, "with the page it was read to");
            // the same words in another language's list, or another source, are another text
            Library.Item en = lib.add(null, "", Lang.EN, text, 5000);
            ok(en != null && !en.id.equals(a.id), "another language: another entry");
            Library.Item src = lib.add(null, "https://example.org", Lang.DE, text, 6000);
            ok(src != null && !src.id.equals(a.id), "another source: another entry");
            eq(4, new Library(dir).items().size(), "saved");
        } catch (java.io.IOException x) {
            ok(false, "temp dir: " + x);
        } finally {
            delete(dir);
        }
    }

    /**
     * The words of a grammar note (CommonMistake): letter ranges now, as Android 8 refuses the IsLatin class; the
     * same words as Java's IsLatin class finds in German, English, French and mixed Persian text.
     */
    static void latinWords() {
        java.util.regex.Pattern old = java.util.regex.Pattern.compile("[\\p{IsLatin}]+(?:['’][\\p{IsLatin}]+)?");
        String[] texts = {"Er sprecht! Grüß dich, Straße.", "I don’t know; l'été est là.", "اشتباه رایج: ich habe gegangen → ich bin gegangen",
                "Ærø, Œuvre, ŁÓDŹ, Ştefan, Nguyễn", "x × y ÷ z", ""};
        for (String t : texts) {
            List<String> want = new ArrayList<>();
            java.util.regex.Matcher m = old.matcher(t);
            while (m.find()) want.add(m.group().toLowerCase(java.util.Locale.GERMAN).replace('’', '\''));
            eq(want, CommonMistake.words(t), "words of: " + t);
        }
        eq(Arrays.asList("er", "sprecht"), CommonMistake.words("Er sprecht!"), "the example of the method");
    }

    /** The text files a library keeps (one per text), in its folder and below. */
    static int textFiles(java.io.File dir) {
        int n = 0;
        java.io.File[] all = dir.listFiles();
        if (all != null) for (java.io.File f : all) {
            if (f.isDirectory()) n += textFiles(f);
            else if (!f.getName().endsWith(".json")) n++;
        }
        return n;
    }

    static void delete(java.io.File f) {
        if (f == null) return;
        java.io.File[] in = f.listFiles();
        if (in != null) for (java.io.File g : in) delete(g);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
