package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** Reading a word list from a file (1.77): separators, quotes, Anki headers, limits, encodings, round trip. */
public class WordImportTest {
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

    /** A wrong file taken back: its words and its folder go, what was saved before stays. */
    static void undone() {
        Notebook nb = new Notebook(null);
        nb.save(Lang.DE, "Tisch", "table", "Zuhause", 1000);
        List<WordImport.Row> rows = WordImport.parse("Tisch\tdesk\ttrilingo::de trilingo::folder::Neu\n"
                + "Hund\tdog\ttrilingo::de trilingo::folder::Neu\nHund\thound\tx\nKatze\tcat\tx").rows;
        WordImport.Done d = WordImport.importAll(nb, rows, Lang.DE, "Kurs", 2000);
        eq(2, d.cards.size(), "Hund (once) and Katze are new, Tisch was there");
        eq(Arrays.asList("Neu", "Kurs"), d.folders, "the folders made");
        eq(3, nb.size(), "three saved words");
        WordImport.undo(nb, d, 3000);
        eq(1, nb.size(), "only the word saved before");
        eq("table", nb.get(Lang.DE, "Tisch").back, "as it was");
        eq(Arrays.asList("Zuhause"), nb.folders(), "and the new folders are gone");
    }

    /** The export for Anki has the article of a noun and the sentence saved with a word; an import reads both back. */
    static void withArticles() {
        Notebook nb = new Notebook(null);
        nb.save(Lang.DE, "Tisch", "table", "", 1000);
        nb.save(Lang.DE, "die Eltern", "parents", "", 2000);
        Notebook.Card c = nb.save(Lang.DE, "laufen", "to run", "Kurs", 3000);
        c.example = "Wir laufen\tschnell.";
        c.exampleTr = "We run fast.";
        Notebook semi = new Notebook(null);
        semi.save(Lang.DE, "Es ist spät; gehen wir.", "It is late; let's go.\nدیر است؛ برویم.", "", 1);
        semi.save(Lang.DE, "der See", "lake\nدریاچه", "", 2);
        List<WordImport.Row> two = WordImport.parse(semi.ankiExport(null, w -> null)).rows;
        eq("It is late; let's go.\nدیر است؛ برویم.", two.get(1).meaning, "the sentence's own semicolon is no line break");
        eq("der See", two.get(0).word, "a word saved with its article comes back with it");
        String file = nb.ankiExport(null, w -> w.word.equals("Tisch") ? "der" : null);
        ok(file.contains("der Tisch\ttable"), "with its article: " + file);
        ok(file.contains("\tWir laufen schnell.\tWe run fast."), "with its sentence: " + file);
        ok(nb.printHtml(null, "x", w -> w.word.equals("Tisch") ? "der" : null).contains("<span class=\"der\">der</span> Tisch"), "printed too");
        Notebook back = new Notebook(null);
        eq(3, WordImport.importInto(back, WordImport.parse(file).rows, Lang.EN, "", 4000), "all three back");
        eq("Tisch", back.get(Lang.DE, "Tisch").word, "the article of the export is no part of the word");
        eq("die Eltern", back.get(Lang.DE, "die Eltern").word, "one the learner saved with it stays");
        eq("Wir laufen schnell.", back.get(Lang.DE, "laufen").example, "the sentence");
        eq("We run fast.", back.get(Lang.DE, "laufen").exampleTr, "and its translation");
    }

    public static void main(String[] args) {
        separators();
        quotes();
        ankiHeaders();
        headerRow();
        html();
        skipped();
        limits();
        duplicates();
        encodings();
        swap();
        columns();
        roundTrip();
        trilingoTags();
        fixture();
        reviewFixes();
        undone();
        withArticles();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static List<String> words(WordImport.Result r) {
        String[] w = new String[r.rows.size()];
        for (int i = 0; i < w.length; i++) w[i] = r.rows.get(i).word + "=" + r.rows.get(i).meaning;
        return Arrays.asList(w);
    }

    static void separators() {
        eq(Arrays.asList("Hund=dog", "Katze=cat"), words(WordImport.parse("Hund\tdog\nKatze\tcat\n")), "tab");
        eq(Arrays.asList("Hund=dog", "Katze=cat"), words(WordImport.parse("Hund;dog\nKatze;cat")), "semicolon");
        eq(Arrays.asList("Hund=dog", "Katze=cat"), words(WordImport.parse("Hund,dog\r\nKatze,cat\r\n")), "comma, CRLF");
        // a meaning with commas in a semicolon file: the semicolon is the separator
        eq(Arrays.asList("gehen=to go, to walk", "Haus=house"), words(WordImport.parse("gehen;to go, to walk\nHaus;house")),
                "semicolon wins over commas inside meanings");
        // a tab file whose meanings have commas and semicolons
        eq(Arrays.asList("gehen=to go; to walk, leave"), words(WordImport.parse("gehen\tto go; to walk, leave")),
                "tab wins");
        eq('\t', WordImport.parse("a\tb").separator, "separator reported: tab");
        eq(';', WordImport.parse("a;b").separator, "separator reported: semicolon");
        eq(',', WordImport.parse("a,b").separator, "separator reported: comma");
        // spaces around cells are trimmed
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("  Hund ;  dog  ")), "cells trimmed");
        // the third column is a tag
        WordImport.Result t = WordImport.parse("Hund\tdog\tTiere");
        eq("Tiere", t.rows.get(0).tag, "third column: tag");
        eq("", WordImport.parse("Hund\tdog").rows.get(0).tag, "no tag");
        // a German noun keeps its article as written
        eq(Arrays.asList("der Hund=dog"), words(WordImport.parse("der Hund\tdog")), "article kept");
    }

    static void quotes() {
        eq(Arrays.asList("gehen=to go, to walk", "Haus=house"),
                words(WordImport.parse("gehen,\"to go, to walk\"\nHaus,house")), "comma inside quotes");
        eq(Arrays.asList("sagen=to say \"hi\""), words(WordImport.parse("sagen,\"to say \"\"hi\"\"\"")), "doubled quotes");
        eq(Arrays.asList("Bank=bench\nbank", "Tür=door"), words(WordImport.parse("Bank,\"bench\nbank\"\nTür,door")),
                "line break inside quotes");
        eq(Arrays.asList("\"Hallo\" sagen=say hello"), words(WordImport.parse("\"\"\"Hallo\"\" sagen\";say hello")),
                "quoted word with quotes");
        // an unclosed quote does not swallow the rest of the file forever: up to the end of the text
        WordImport.Result r = WordImport.parse("a,\"b\nc,d");
        eq(Arrays.asList("a=\"b", "c=d"), words(r), "unclosed quote: text, the rest of the file still read");
    }

    static void ankiHeaders() {
        String anki = "#separator:tab\n#html:true\n#columns:Front\tBack\tTags\n#notetype:Basic\nHund\tdog\tanimals\n";
        WordImport.Result r = WordImport.parse(anki);
        eq(Arrays.asList("Hund=dog"), words(r), "Anki header lines skipped");
        eq(0, r.skipped.size(), "header lines are not counted as skipped");
        eq(Arrays.asList("a=b, c"), words(WordImport.parse("#separator:semicolon\na;b, c")), "#separator:semicolon");
        eq(Arrays.asList("a=b; c"), words(WordImport.parse("#separator:comma\na,\"b; c\"")), "#separator:comma");
        eq(Arrays.asList("a=b"), words(WordImport.parse("#separator:Pipe\na|b")), "#separator:Pipe");
        eq(Arrays.asList("a=b"), words(WordImport.parse("# a comment\na\tb")), "comment line skipped");
    }

    static void headerRow() {
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("Front\tBack\nHund\tdog")), "Front/Back header");
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("word;meaning\nHund;dog")), "word header");
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("Wort,Bedeutung\nHund,dog")), "Wort header");
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("واژه\tمعنی\nHund\tdog")), "Persian header");
        // only the first line is taken as a header
        eq(Arrays.asList("Hund=dog", "word=Wort"), words(WordImport.parse("Hund\tdog\nword\tWort")), "word later is a word");
    }

    static void html() {
        eq(Arrays.asList("Hund=dog\nthe dog"), words(WordImport.parse("Hund\tdog<br>the dog")), "<br> to a line break");
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("<b>Hund</b>\t<i>dog</i>")), "tags removed");
        eq(Arrays.asList("Hund=a dog & cat"), words(WordImport.parse("Hund\ta&nbsp;dog &amp; cat")), "entities");
        eq(Arrays.asList("Hund=<b>dog</b>"), words(WordImport.parse("#html:false\nHund\t<b>dog</b>")),
                "#html:false keeps the text as it is");
        eq(Arrays.asList("x=a < b"), words(WordImport.parse("x\ta < b")), "a lone < is text");
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("Hund\t<div>dog</div>")), "div removed");
    }

    static void skipped() {
        WordImport.Result r = WordImport.parse("Hund\tdog\nKatze\n\tcat\n\n\nMaus\t\nVogel\tbird");
        eq(Arrays.asList("Hund=dog", "Vogel=bird"), words(r), "good rows");
        eq(3, r.skipped.size(), "three skipped (blank lines are not)");
        eq(WordImport.NO_MEANING, r.skipped.get(0).reason, "word without meaning");
        eq(2, r.skipped.get(0).line, "its line number");
        eq(WordImport.EMPTY, r.skipped.get(1).reason, "meaning without word");
        eq(WordImport.NO_MEANING, r.skipped.get(2).reason, "empty meaning cell");
        eq(6, r.skipped.get(2).line, "line numbers count the blank lines");
        eq(0, WordImport.parse("").rows.size(), "empty text");
        eq(0, WordImport.parse("\n\n  \n").skipped.size(), "only blank lines");
    }

    static void limits() {
        StringBuilder w = new StringBuilder();
        for (int i = 0; i < WordImport.MAX_WORD + 1; i++) w.append('a');
        StringBuilder m = new StringBuilder();
        for (int i = 0; i < WordImport.MAX_MEANING + 1; i++) m.append('b');
        WordImport.Result r = WordImport.parse(w + "\tx\ny\t" + m + "\n" + w.substring(1) + "\t" + m.substring(1));
        eq(2, r.rows.size(), "at the limits: kept; a longer meaning too");
        eq(1, r.skipped.size(), "a longer word: skipped");
        eq(WordImport.TOO_LONG, r.skipped.get(0).reason, "word too long");
        eq(1, r.reasons[WordImport.TOO_LONG], "counted by its reason");
        eq(1, r.shortened, "the long meaning is cut, and counted");
        ok(r.rows.get(0).meaning.length() <= WordImport.MAX_MEANING && r.rows.get(0).meaning.endsWith(" …"), "cut at the limit");
        StringBuilder senses = new StringBuilder("to go");
        while (senses.length() < 400) senses.append("; to walk slowly");
        String cut = WordImport.parse("gehen\t" + senses).rows.get(0).meaning;
        ok(cut.length() <= 300 && cut.endsWith("; to walk slowly …"), "cut after a whole sense: " + cut);
        eq(80, WordImport.MAX_WORD, "word limit 80");
        eq(300, WordImport.MAX_MEANING, "meaning limit 300");
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < WordImport.MAX_ROWS + 10; i++) many.append("w").append(i).append("\tm\n");
        r = WordImport.parse(many.toString());
        eq(WordImport.MAX_ROWS, r.rows.size(), "at most 5000 rows");
        ok(r.truncated, "truncated");
        ok(!WordImport.parse("a\tb").truncated, "not truncated");
        eq(5000, WordImport.MAX_ROWS, "row limit 5000");
        // a file over 2 MB is refused before it is read as text
        byte[] big = new byte[WordImport.MAX_BYTES + 1];
        Arrays.fill(big, (byte) 'a');
        eq(WordImport.TOO_BIG, WordImport.parse(big).error, "too big");
        eq(2 * 1024 * 1024, WordImport.MAX_BYTES, "2 MB");
        // 5000 rows in reasonable time
        long t0 = System.nanoTime();
        WordImport.parse(many.toString());
        ok((System.nanoTime() - t0) / 1_000_000 < 2000, "5000 rows quickly");
    }

    static void duplicates() {
        WordImport.Result r = WordImport.parse("Hund\tdog\nhund\thound\nKatze\tcat\n HUND \tdog");
        eq(Arrays.asList("Hund=dog", "Katze=cat"), words(r), "the first of the same word is kept");
        eq(2, r.skipped.size(), "the others skipped");
        eq(WordImport.DUPLICATE, r.skipped.get(0).reason, "as duplicates");
        // already saved words: counted against the notebook with its own card key
        Notebook nb = new Notebook(null);
        nb.save(Lang.DE, "Katze", "cat", "", 1000);
        eq(1, WordImport.alreadySaved(r.rows, nb, Lang.DE), "one already saved in German");
        eq(0, WordImport.alreadySaved(r.rows, nb, Lang.EN), "none in English");
        // importing skips them, never overwrites
        int added = WordImport.importInto(nb, r.rows, Lang.DE, "Kurs", 2000);
        eq(1, added, "only the new one added");
        eq("cat", nb.get(Lang.DE, "Katze").back, "the saved word keeps its meaning");
        eq("", nb.get(Lang.DE, "Katze").folder, "and its folder");
        eq("dog", nb.get(Lang.DE, "Hund").back, "new word with its meaning");
        eq("Kurs", nb.get(Lang.DE, "Hund").folder, "in the folder chosen");
        ok(nb.get(Lang.DE, "Hund").isNew(), "imported words are new");
        ok(nb.folders().contains("Kurs"), "folder made");
        eq(0, WordImport.importInto(nb, r.rows, Lang.DE, "Kurs", 3000), "a second import adds nothing");
    }

    static void encodings() {
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse(bytes("\uFEFFHund\tdog", StandardCharsets.UTF_8))), "UTF-8 BOM");
        eq(Arrays.asList("Tür=door"), words(WordImport.parse(bytes("Tür\tdoor", StandardCharsets.UTF_8))), "UTF-8");
        eq(Arrays.asList("Tür=door"), words(WordImport.parse(bytes("\uFEFFTür\tdoor", StandardCharsets.UTF_16LE))), "UTF-16 LE BOM");
        eq(Arrays.asList("Tür=door"), words(WordImport.parse(bytes("\uFEFFTür\tdoor", StandardCharsets.UTF_16BE))), "UTF-16 BE BOM");
        eq(Arrays.asList("house=خانه"), words(WordImport.parse(bytes("خانه\thouse", StandardCharsets.UTF_8))), "Persian, the other way round");
        // windows-1252 "Tür": not UTF-8, refused with a clear reason (no broken letters saved)
        eq(WordImport.ENCODING, WordImport.parse(bytes("Tür\tdoor", java.nio.charset.Charset.forName("windows-1252"))).error,
                "other encodings refused");
        // a binary file (a picture): not text
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
        eq(WordImport.NOT_TEXT, WordImport.parse(png).error, "binary refused");
        eq(WordImport.NONE, WordImport.parse(bytes("a\tb", StandardCharsets.UTF_8)).error, "no error");
    }

    static byte[] bytes(String s, java.nio.charset.Charset cs) {
        return s.getBytes(cs);
    }

    static void swap() {
        WordImport.Result r = WordImport.parse("dog\tHund\tTiere\ncat\tKatze", true);
        eq("Hund", r.rows.get(0).word, "swapped word");
        eq("dog", r.rows.get(0).meaning, "swapped meaning");
        eq("Tiere", r.rows.get(0).tag, "tag stays");
        eq(2, r.rows.size(), "all rows");
        // the limits and duplicates follow the word column chosen
        StringBuilder longMeaning = new StringBuilder();
        for (int i = 0; i < 200; i++) longMeaning.append('m');
        WordImport.Result l = WordImport.parse("a\t" + longMeaning + "\nb\tsame\nc\tsame", true);
        eq(1, l.rows.size(), "swapped: a long word is skipped, a duplicate too");
        // our own tag names the language of the first column: swapped, the language is chosen instead
        WordImport.Result own = WordImport.parse("Hund\tdog\ttrilingo de", true);
        eq("dog", own.rows.get(0).word, "own file swapped");
        eq(null, own.rows.get(0).lang, "own file swapped: language chosen");
    }

    /** 2.03: an article in a column of its own, the meaning first, column titles in Persian and German. */
    static void columns() {
        eq(Arrays.asList("der Hund=سگ", "die Katze=گربه", "gehen=رفتن"),
                words(WordImport.parse("der;Hund;سگ\ndie;Katze;گربه\n;gehen;رفتن")), "article ; word ; meaning");
        eq(Arrays.asList("der Hund=dog", "die Katze=cat"),
                words(WordImport.parse("Artikel;Nomen;Bedeutung\nder;Hund;dog\ndie;Katze;cat")), "with column titles");
        eq(Arrays.asList("das Haus=house"), words(WordImport.parse("das,Haus,house")), "one row");
        eq(Arrays.asList("der Hund=dog", "die Katze=cat"), words(WordImport.parse("Hund;der;dog\nKatze;die;cat")), "word ; article ; meaning");
        eq(Arrays.asList("Angestellte=employee", "der Hund=dog"),
                words(WordImport.parse("der/die;Angestellte;employee\nder;Hund;dog")), "two articles: the word alone");
        WordImport.Result t = WordImport.parse("der;Hund;dog;Tiere\ndie;Katze;cat;Tiere");
        eq("Tiere", t.rows.get(0).tag, "the tag moves with the columns");
        eq(Arrays.asList("der Hund=dog"), words(WordImport.parse("der Hund;dog;der")), "an article only in the third column: a tag");
        eq(Arrays.asList("der=the", "Hund=dog"), words(WordImport.parse("der;the\nHund;dog")), "the word der itself");
        WordImport.Result fa = WordImport.parse("سگ;der Hund\nگربه;die Katze\nرفتن;gehen");
        eq(Arrays.asList("der Hund=سگ", "die Katze=گربه", "gehen=رفتن"), words(fa), "Persian first: turned round");
        ok(fa.swapped, "and said so");
        WordImport.Result back = WordImport.parse("سگ;der Hund\nگربه;die Katze", true);
        eq("سگ", back.rows.get(0).word, "Swap columns: the Persian word first, as in the file");
        eq(Arrays.asList("der Hund=سگ"), words(WordImport.parse("سگ;der;Hund")), "Persian ; article ; word");
        ok(!WordImport.parse("Hund;سگ\nKatze;گربه").swapped, "German first: as it is");
        ok(!WordImport.parse("سگ\tHund\ttrilingo::fa").swapped, "our own export: never turned round");
        eq(Arrays.asList("Hund=سگ"), words(WordImport.parse("آلمانی;فارسی\nHund;سگ")), "Persian names of the languages");
        eq(Arrays.asList("Hund=سگ"), words(WordImport.parse("فارسی;آلمانی\nسگ;Hund")), "the other way round");
        eq(Arrays.asList("Hund=سگ"), words(WordImport.parse("Deutsch;Persisch\nHund;سگ")), "Deutsch ; Persisch");
        eq(Arrays.asList("Deutsch=آلمانی", "Hund=سگ"), words(WordImport.parse("Deutsch;آلمانی\nHund;سگ")), "a word named like a column is a word");
        eq(Arrays.asList("Hund="), words(WordImport.parse("Hund\t\ttrilingo::de")), "our export: a word still without a meaning comes back");
    }

    static void reviewFixes() {
        // Anki "Notes in plain text" with id, note type and deck columns
        WordImport.Result a = WordImport.parse("#separator:tab\n#html:true\n#guid column:1\n#notetype column:2\n"
                + "#deck column:3\n#tags column:6\nAbc123xyz\tBasic\tDeutsch\tHund\tdog\tTiere");
        eq(Arrays.asList("Hund=dog"), words(a), "Anki columns: word and meaning found");
        eq("Tiere", a.rows.get(0).tag, "Anki columns: tags");
        // entities decoded before our ';' becomes a line break
        eq(Arrays.asList("Hund=a dog & cat"), words(WordImport.parse("Hund\ta&nbsp;dog &amp; cat\ttrilingo de")),
                "own file through Anki: entities");
        // a quote inside a cell does not throw off the separator
        eq(Arrays.asList("5\" Bildschirm=5-inch screen", "Hund=dog", "Katze=cat"),
                words(WordImport.parse("5\" Bildschirm;5-inch screen\nHund;dog\nKatze;cat")), "inch mark");
        // angle brackets that are not formatting stay
        eq(Arrays.asList("Mann=man <Pl. Männer>"), words(WordImport.parse("Mann\tman <Pl. Männer>")), "<Pl.> kept");
        eq(Arrays.asList("x=a<b and c>d"), words(WordImport.parse("x\ta<b and c>d")), "a<b kept");
        eq(Arrays.asList("x=bold"), words(WordImport.parse("x\t<B>bold</B>")), "upper-case tag removed");
        // Anki sound files
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("Hund[sound:hund.mp3]\tdog")), "sound removed");
        // more entities
        eq(Arrays.asList("Hörer=é Ä ß"), words(WordImport.parse("H&ouml;rer\t&eacute; &Auml; &szlig;")), "entities");
        // a word that starts with # after the first word is a word
        eq(Arrays.asList("a=b", "#hashtag=Hashtag"), words(WordImport.parse("a\tb\n#hashtag\tHashtag")), "#hashtag");
        // our tags among others and in any order (Anki sorts a note's tags and adds its own)
        WordImport.Row sorted = WordImport.parse("Hund\tdog\tleech trilingo::folder::Tiere_Haus trilingo::de").rows.get(0);
        eq(Lang.DE, sorted.lang, "tags in any order: language");
        eq("Tiere Haus", sorted.folder, "tags in any order: folder");
        // the old three-word form only as the whole cell: "trilingo de leech" would make a folder "leech"
        eq(null, WordImport.parse("Hund\tdog\tde leech trilingo").rows.get(0).lang, "sorted old tags: not ours");
        eq(null, WordImport.parse("Hund\tdog\ttrilingo de Tiere leech").rows.get(0).lang, "old tags with more: not ours");
        eq("", WordImport.parse("Hund\tdog\ttrilingo::en").rows.get(0).folder, "no folder tag: no folder");
        eq(null, WordImport.parse("Hund\tdog\ttrilingo::folder::X").rows.get(0).lang, "a folder without a language: not ours");
        // the file's folders in two cases: one folder
        Notebook twice = new Notebook(null);
        WordImport.importInto(twice, WordImport.parse("a\tb\ttrilingo::de trilingo::folder::tiere\nc\td\ttrilingo::de trilingo::folder::Tiere").rows,
                Lang.DE, "", 1000);
        eq(Arrays.asList("tiere"), twice.folders(), "tiere and Tiere: one folder");
        // a # line after the first word is no header: it does not change the separator
        eq(Arrays.asList("Hund=dog", "Katze=cat"), words(WordImport.parse("Hund;dog\n#separator:comma\nKatze;cat")),
                "late #separator ignored");
        // "<a lot>" is text; a tag with attributes goes whole
        eq(Arrays.asList("viel=<a lot> of", "x=y"), words(WordImport.parse("viel;<a lot> of\nx;y")), "<a lot> kept");
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("Hund;<b class=\"x\">dog</b>\nx;y")).subList(0, 1),
                "<b class=...> removed");
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("Hund\t<a href=\"x\">dog</a>")), "link removed");
        eq(Arrays.asList("Hund=dog\nthe dog"), words(WordImport.parse("Hund\tdog<br/>the dog")), "<br/>");
        // sound references go even without HTML
        eq(Arrays.asList("Hund=dog"), words(WordImport.parse("#html:false\nHund\tdog [sound:hund.mp3]")), "sound, no html");
        // a quote that never closes is text
        eq(Arrays.asList("\"Hallo=hello", "Hund=dog", "Katze=cat"), words(WordImport.parse("\"Hallo;hello\nHund;dog\nKatze;cat")),
                "unclosed quote is text");
        eq(Arrays.asList("\"Hund=dog", "Katze=cat", "Maus=mouse"), words(WordImport.parse("\"Hund\tdog\nKatze\tcat\nMaus\t\"mouse\"\n")),
                "a stray quote with quotes later: text");
        eq(Arrays.asList("\"Hund=dog", "Katze=cat", "gehen=to go, to walk"),
                words(WordImport.parse("\"Hund,dog\nKatze,cat\ngehen,\"to go, to walk\"\n")), "a typo before a quoted cell");
        eq(Arrays.asList("Bank=bench\nbank"), words(WordImport.parse("Bank,\"bench\nbank\"")), "a real quoted cell over two lines");
        // folder matched in any case
        Notebook nb = new Notebook(null);
        nb.addFolder("Kurs");
        WordImport.importInto(nb, WordImport.parse("Tisch\ttable\ttrilingo de kurs").rows, Lang.EN, "", 1000);
        eq(1, nb.folders().size(), "folder in other case: the same folder");
        eq("Kurs", nb.get(Lang.DE, "Tisch").folder, "into Kurs");
        // the preview counts what will not be added
        WordImport.Result d = WordImport.parse("Hund\tdog\ttrilingo de\nHund\thound");
        eq(2, d.rows.size(), "two rows (one tagged)");
        eq(1, WordImport.alreadySaved(d.rows, new Notebook(null), Lang.DE), "the second is the same German word");
        // a long saved word comes back
        StringBuilder w = new StringBuilder();
        for (int i = 0; i < 120; i++) w.append('w');
        StringBuilder m = new StringBuilder();
        for (int i = 0; i < 400; i++) m.append('m');
        Notebook src = new Notebook(null);
        src.save(Lang.EN, w.toString(), m.toString(), "", 1000);
        src.save(Lang.EN, "#tag", "Hashtag", "", 2000);
        eq(2, WordImport.parse(src.ankiExport(null)).rows.size(), "long and # words of our export come back");
    }

    static Notebook back0;

    static void roundTrip() {
        Notebook nb = new Notebook(null);
        nb.save(Lang.DE, "der Hund", "dog, hound\nthe dog", "Tiere und so", 1000);
        nb.save(Lang.EN, "house", "Haus, Gebäude", "", 2000);
        nb.save(Lang.FA, "خانه", "Haus\u060C Heim", "Kurs", 3000);
        nb.save(Lang.DE, "sagen", "to say \"hi\"", "", 4000);
        nb.save(Lang.EN, "\"quoted\" word", "\"so\" said; or not", "a_b", 4500);
        back0 = new Notebook(null);
        back0.addFolder("a_b");
        String file = nb.ankiExport(null);
        WordImport.Result r = WordImport.parse(file);
        eq(5, r.rows.size(), "every exported word read back");
        eq(0, r.skipped.size(), "none skipped");
        Notebook back = back0;
        eq(5, WordImport.importInto(back, r.rows, Lang.DE, "", 5000), "all imported");
        for (Notebook.Card c : nb.saved(null)) {
            Notebook.Card d = back.get(c.lang, c.word);
            ok(d != null, "round trip has " + c.word);
            if (d == null) continue;
            eq(c.word, d.word, "word of " + c.word);
            // (a ";" of the meaning itself has a space after it, the one of a line break has none)
            eq(c.back, d.back, "meaning of " + c.word);
            eq(c.lang, d.lang, "language of " + c.word);
            eq(c.folder, d.folder, "folder of " + c.word);
        }
        // and the same file read as bytes
        eq(5, WordImport.parse(file.getBytes(StandardCharsets.UTF_8)).rows.size(), "as bytes");
        ok(!back.folders().contains("a b"), "an existing folder with _ is found again, not made twice");
        eq(3, back.folders().size(), "three folders");
    }

    /** The file the UI test imports: what the preview must show. */
    static void fixture() {
        try {
            byte[] d = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tests/fixtures/import_words.csv"));
            WordImport.Result r = WordImport.parse(d);
            eq(5, r.rows.size(), "fixture: five words");
            eq(1, r.skippedCount, "fixture: one line skipped");
            eq("to run, to walk", r.rows.get(1).meaning, "fixture: quoted meaning");
            eq("der Apfel", r.rows.get(0).word, "fixture: article kept");
        } catch (java.io.IOException e) {
            eq("fixture", e.toString(), "fixture readable");
        }
    }

    static void trilingoTags() {
        WordImport.Result r = WordImport.parse("Hund\tdog\ttrilingo de Tiere_Haus\nhouse\tHaus\ttrilingo en\nx\ty\tother tag");
        eq(Lang.DE, r.rows.get(0).lang, "language from our tag");
        eq("Tiere Haus", r.rows.get(0).folder, "folder from our tag");
        eq(Lang.EN, r.rows.get(1).lang, "English");
        eq("", r.rows.get(1).folder, "no folder");
        eq(null, r.rows.get(2).lang, "another tag: the language chosen");
        eq(null, r.rows.get(2).folder, "and the folder chosen");
        Notebook nb = new Notebook(null);
        WordImport.importInto(nb, r.rows, Lang.FA, "Neu", 1000);
        ok(nb.get(Lang.DE, "Hund") != null, "tagged row in its own language");
        eq("Tiere Haus", nb.get(Lang.DE, "Hund").folder, "and folder");
        eq("Neu", nb.get(Lang.FA, "x").folder, "untagged row: the choice");
        // duplicates are by language: the same word in two languages is two words
        WordImport.Result two = WordImport.parse("Rat\tadvice\ttrilingo de\nRat\tRatte\ttrilingo en");
        eq(2, two.rows.size(), "same spelling, two languages");
    }
}
