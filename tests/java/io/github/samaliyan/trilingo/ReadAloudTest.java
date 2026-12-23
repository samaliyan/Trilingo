package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The Reader's sentence-by-sentence reading aloud (each sentence's place on the page, to mark it while it is
 * said) and the sentence a word is saved with (from a text of "Words from a text" or an official letter).
 */
public class ReadAloudTest {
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

    public static void main(String[] args) throws IOException {
        ranges();
        sentences();
        shortForms();
        review187();
        recall();
        System.out.println("ReadAloudTest: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static String said(String text, int[] r) {
        return text.substring(r[0], r[1]);
    }

    static void ranges() {
        String t = "Ich gehe heute ins Kino. Kommst du mit?\n\nJa, gern!  Um acht Uhr…";
        List<int[]> r = Reading.sentenceRanges(t, 1500);
        eq(4, r.size(), "four sentences");
        eq("Ich gehe heute ins Kino.", said(t, r.get(0)), "first sentence");
        eq("Kommst du mit?", said(t, r.get(1)), "second, without the space before it");
        eq("Ja, gern!", said(t, r.get(2)), "after a paragraph break");
        eq("Um acht Uhr…", said(t, r.get(3)), "the last, with its ellipsis");
        String q = "Er sagt: „Komm.“ Dann geht er.";
        List<int[]> rq = Reading.sentenceRanges(q, 1500);
        eq("Er sagt: „Komm.“", said(q, rq.get(0)), "closing quote kept with its sentence");
        // a sentence longer than a piece is cut at a space, nothing lost
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 60; i++) b.append("Wort ");
        String longOne = b.toString().trim() + ".";
        List<int[]> rl = Reading.sentenceRanges(longOne, 100);
        ok(rl.size() >= 3, "long sentence in pieces");
        int letters = 0;
        for (int[] x : rl) {
            ok(x[1] - x[0] <= 100, "piece not longer than the most");
            letters += said(longOne, x).replace(" ", "").length();
        }
        eq(longOne.replace(" ", "").length(), letters, "every word said");
        eq(0, Reading.sentenceRanges("…\n\n", 100).size(), "no letters: nothing said");
        eq(0, Reading.sentenceRanges(null, 100).size(), "no text");
        eq(Reading.speechChunks(t, 1500).size(), 1, "the old chunks still join sentences");
    }

    private static List<String> said(String text) {
        List<String> out = new ArrayList<>();
        for (int[] r : Reading.sentenceRanges(text, 1500)) out.add(said(text, r));
        return out;
    }

    /** A full stop of a short form, a date or a number does not end a sentence read aloud (it was said cut off). */
    static void shortForms() {
        // before a number, and "GmbH & Co. KG" (each piece is said and saved alone)
        for (String x : new String[]{"Er wohnt in der Hauptstr. 5 im Hof.", "Lesen Sie S. 12 bis 14.", "Frau Berg sitzt in Zi. 204.", "Das dauert min. 5 Tage.",
                "Die Firma Kern & Co. KG baut Türen.", "Der Kurs beginnt am 15. 12. 2026 um neun Uhr.", "Bitte bis Freitag, den 15. Jan. 2027.", "1. Öffnen Sie die Tür.", "- 12. Schalten Sie das Licht aus."})
            eq(List.of(x), said(x), "one sentence: " + x);
        eq(List.of("Er wohnt in der Schulstr.", "Dort ist es laut."), said("Er wohnt in der Schulstr. Dort ist es laut."), "Schulstr. at the end");
        eq(List.of("Ich heiße Jan.", "Ich komme aus Ulm."), said("Ich heiße Jan. Ich komme aus Ulm."), "Jan is a name too");
        eq(List.of("Warte 20 min.", "5 Tropfen reichen."), said("Warte 20 min. 5 Tropfen reichen."), "20 min. ends one");
        for (String x : new String[]{"She lives at No. 10 now.", "We met Gen. Miller and Sen. Ortiz.", "See p. 12 for more.", "It starts on Jan. 5 at nine.", "2. Turn off the light."})
            eq(1, Reading.sentenceRanges(x, 1500, Lang.EN).size(), "one English sentence: " + x);
        eq(2, Reading.sentenceRanges("He said no. 10 minutes later he came back.", 1500, Lang.EN).size(), "no. is the word no");
        eq(List.of("Ich esse gern Obst, z. B. Äpfel und Birnen.", "Dann gehe ich."),
                said("Ich esse gern Obst, z. B. Äpfel und Birnen. Dann gehe ich."), "z. B.");
        eq(List.of("Das heißt, d. h. wir kommen.", "Gut."), said("Das heißt, d. h. wir kommen. Gut."), "d. h.");
        eq(List.of("Ich nehme Vitamin C.", "Später gehe ich."), said("Ich nehme Vitamin C. Später gehe ich."), "a capital letter, then Später");
        eq(List.of("Dr. Meier wohnt in der Hauptstraße Nr. 5.", "Er ist Arzt."),
                said("Dr. Meier wohnt in der Hauptstraße Nr. 5. Er ist Arzt."), "Dr. and Nr. 5");
        eq(List.of("Wir fahren am 3. Mai nach Berlin."), said("Wir fahren am 3. Mai nach Berlin."), "am 3. Mai");
        eq(List.of("Der 2. Platz ist gut.", "Toll!"), said("Der 2. Platz ist gut. Toll!"), "an ordinal before a noun");
        eq(List.of("Das Auto kostet 10.000 Euro.", "Das ist viel."), said("Das Auto kostet 10.000 Euro. Das ist viel."), "10.000");
        eq(List.of("Heute ist der 20.12.2026.", "Es schneit."), said("Heute ist der 20.12.2026. Es schneit."), "a date, then its end");
        eq(List.of("Der Kurs beginnt am 20.12. Bitte kommen Sie pünktlich."),
                said("Der Kurs beginnt am 20.12. Bitte kommen Sie pünktlich."), "a date without its year");
        eq(List.of("Es dauert ca. zwei Stunden."), said("Es dauert ca. zwei Stunden."), "ca.");
        eq(List.of("Wir kaufen Brot, Milch usw. und gehen.", "Dann essen wir."),
                said("Wir kaufen Brot, Milch usw. und gehen. Dann essen wir."), "usw. in the sentence");
        eq(List.of("Wir kaufen Brot, Milch usw.", "Dann essen wir."),
                said("Wir kaufen Brot, Milch usw. Dann essen wir."), "usw. at the end");
        // normal sentences are still cut as before
        eq(List.of("Ich bin 25.", "Ich komme aus dem Iran."), said("Ich bin 25. Ich komme aus dem Iran."), "a number at the end");
        eq(List.of("Ich heiße Jan.", "Ich wohne in Köln."), said("Ich heiße Jan. Ich wohne in Köln."), "a name, not a short form");
        eq(List.of("Wir leben im Jahr 2026.", "Alles ist neu."), said("Wir leben im Jahr 2026. Alles ist neu."), "a year");
        eq(List.of("Wo ist er?", "Er ist da!", "Gut…"), said("Wo ist er? Er ist da! Gut…"), "question, exclamation, ellipsis");
        eq(List.of("Er sagt: „Komm.“, und geht."), said("Er sagt: „Komm.“, und geht."), "a quote in the sentence");
        eq(List.of("Mr. Smith is here.", "He waits."), said("Mr. Smith is here. He waits."), "an English short form");
        eq(List.of("Erste Zeile", "Zweite Zeile."), said("Erste Zeile\nZweite Zeile."), "a line's end ends one");
        eq(List.of("Ende."), said("Ende."), "one sentence");
    }

    /** The reader's "Do you remember it?" only for a word reviewed before; "Not yet" saves it or brings it back. */
    static void recall() throws IOException {
        File f = File.createTempFile("recall", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        long now = 1_000_000_000L;
        Notebook.Card c = nb.save(Lang.DE, "Termin", "appointment", "", now);
        ok(!Reading.recallDue(c, now + 5000), "saved seconds ago: not asked (its first answer is no review)");
        nb.answer(c, Notebook.GOOD, now);
        ok(!Reading.recallDue(c, now + 5000), "reviewed, not due yet");
        ok(Reading.recallDue(c, c.due), "reviewed and due: asked");
        ok(!Reading.recallDue(null, now), "no card");
        Notebook.Card nb2 = nb.save(Lang.DE, "Tisch", "", "", now);
        nb2.reps = 1;
        ok(!Reading.recallDue(nb2, nb2.due), "no meaning: not asked");

        // "Not yet": a new word saved with its sentence
        ok(Reading.notYet(nb, Lang.DE, "Unterlagen", "documents", "Reader", "Bitte bringen Sie die Unterlagen.", "", now),
                "a new word: saved");
        Notebook.Card u = nb.get(Lang.DE, "Unterlagen");
        ok(u != null && u.saved, "saved to review");
        eq("Bitte bringen Sie die Unterlagen.", u.example, "with its sentence");
        eq(0, u.reps, "no review counted");
        // saved a moment ago (new): nothing more to do, it is in the next review
        ok(!Reading.notYet(nb, Lang.DE, "Unterlagen", "documents", "Reader", "", "", now + 1000), "a new card: unchanged");
        eq(0, u.reps, "still new");
        // saved and reviewed before: answered Again once, it comes back soon
        long later = c.due + 1000;
        ok(Reading.notYet(nb, Lang.DE, "Termin", "appointment", "Reader", "", "", later), "a reviewed word: answered");
        eq(2, c.reps, "one more review");
        ok(c.due <= later + 10 * 60_000L, "due again soon");
        eq(0.0, c.interval, "its interval starts again");
        ok(!Reading.notYet(nb, Lang.DE, "nichts", "", "Reader", "", "", now), "no meaning: nothing saved");
        ok(!nb.isSaved(Lang.DE, "nichts"), "not saved");
        f.delete();
    }

    private static List<String> said(String text, Lang lang) {
        List<String> out = new ArrayList<>();
        for (int[] r : Reading.sentenceRanges(text, 1500, lang)) out.add(said(text, r));
        return out;
    }

    /** Review 187: apostrophes, each language's short forms, single letters, ordinals, the sentence a word is saved with. */
    static void review187() {
        // a word with an apostrophe ends a sentence (the scan stopped at it: "t." was taken for an initial)
        eq(List.of("I don't.", "She does."), said("I don't. She does.", Lang.EN), "don't.");
        eq(List.of("It's Tom's.", "He left it here."), said("It's Tom's. He left it here.", Lang.EN), "Tom's.");
        eq(List.of("But Nasrin can’t.", "As a child in Tehran, she had no bike."),
                said("But Nasrin can’t. As a child in Tehran, she had no bike.", Lang.EN), "can’t.");
        eq(List.of("Na, das gibt’s.", "Das ist toll."), said("Na, das gibt’s. Das ist toll.", Lang.DE), "gibt’s.");
        // German short forms are not English ones
        eq(List.of("On the train she changed her mind.", "Her heart was beating fast."),
                said("On the train she changed her mind. Her heart was beating fast.", Lang.EN), "English mind.");
        eq(List.of("A man called James from HR.", "They were friendly."),
                said("A man called James from HR. They were friendly.", Lang.EN), "English HR.");
        eq(List.of("Er hat mind. drei Kinder."), said("Er hat mind. drei Kinder.", Lang.DE), "German mind.");
        eq(List.of("Er hat mind. 3 Kinder.", "Gut."), said("Er hat mind. 3 Kinder. Gut.", Lang.DE), "German mind. before a number");
        eq(List.of("Mrs. Smith is here.", "Mr. Brown is not."), said("Mrs. Smith is here. Mr. Brown is not.", Lang.EN), "Mrs. Mr.");
        eq(List.of("I work at St. Mary's hospital.", "It is big."), said("I work at St. Mary's hospital. It is big.", Lang.EN), "St.");
        eq(List.of("The meeting is at 3 p.m.", "Please come."), said("The meeting is at 3 p.m. Please come.", Lang.EN), "p.m.");
        eq(List.of("We need fruit, e.g. Apples and pears."), said("We need fruit, e.g. Apples and pears.", Lang.EN), "e.g.");
        eq(List.of("Chapter 3.", "Then the end."), said("Chapter 3. Then the end.", Lang.EN), "no English ordinal");
        // a single letter: an initial only before a name, at the start or after a capitalised word
        eq(List.of("Sie findet die letzte Jacke in Größe M.", "Die Jacke passt perfekt."),
                said("Sie findet die letzte Jacke in Größe M. Die Jacke passt perfekt.", Lang.DE), "Größe M.");
        eq(List.of("Die Größe ist M.", "Die Farbe ist blau."), said("Die Größe ist M. Die Farbe ist blau.", Lang.DE), "after a small word");
        eq(List.of("Ich nehme Vitamin C.", "Das hilft."), said("Ich nehme Vitamin C. Das hilft.", Lang.DE), "Vitamin C.");
        eq(List.of("So do I.", "Then we went home."), said("So do I. Then we went home.", Lang.EN), "English I.");
        eq(List.of("Bitte leise sein.", "W. Lindner, 2. Stock."), said("Bitte leise sein. W. Lindner, 2. Stock.", Lang.DE), "an initial, a floor");
        eq(List.of("Herr J. Meier kommt.", "Er ist nett."), said("Herr J. Meier kommt. Er ist nett.", Lang.DE), "J. Meier");
        eq(List.of("J. R. Smith wrote it.", "He is old."), said("J. R. Smith wrote it. He is old.", Lang.EN), "J. R. Smith");
        eq(List.of("Ich esse Obst, z.B. Äpfel.", "Gut."), said("Ich esse Obst, z.B. Äpfel. Gut.", Lang.DE), "z.B.");
        eq(List.of("P.S. I’m still studying."), said("P.S. I’m still studying.", Lang.EN), "P.S.");
        // ordinals: by the noun after the number; "bis 17." is a time
        eq(List.of("Wohnung: 3. OG, links.", "Bitte klingeln."), said("Wohnung: 3. OG, links. Bitte klingeln.", Lang.DE), "3. OG");
        eq(List.of("Das war das 3. Mal.", "Toll!"), said("Das war das 3. Mal. Toll!", Lang.DE), "das 3. Mal");
        eq(List.of("Ich arbeite von 9 bis 17.", "Dann gehe ich nach Hause."),
                said("Ich arbeite von 9 bis 17. Dann gehe ich nach Hause.", Lang.DE), "bis 17.");
        eq(List.of("Der Kurs dauert bis 12.", "Danach essen wir."), said("Der Kurs dauert bis 12. Danach essen wir.", Lang.DE), "bis 12.");
        eq(List.of("Zahlen Sie bis zum 15. Januar.", "Danke."), said("Zahlen Sie bis zum 15. Januar. Danke.", Lang.DE), "bis zum 15. Januar");
        // the sentence a word is saved with ends where the sentence said ends
        String obst = "Ich esse gern Obst, z. B. Äpfel und Birnen. Dann gehe ich.";
        eq("Ich esse gern Obst, z. B. Äpfel und Birnen.", Reading.sentenceAt(obst, obst.indexOf("Äpfel"), Lang.DE), "not after z. B.");
        eq("Dann gehe ich.", Reading.sentenceAt(obst, obst.indexOf("gehe"), Lang.DE), "the next sentence");
        String en = "She changed her mind. Her heart was beating fast.";
        eq("Her heart was beating fast.", Reading.sentenceAt(en, en.indexOf("heart"), Lang.EN), "English: cut at mind.");
        eq("Er sagt: „Komm.“", Reading.sentenceAt("Er sagt: „Komm.“ Dann geht er.", 3, Lang.DE), "with its closing quote");
        eq("Zweite Zeile.", Reading.sentenceAt("Erste Zeile\nZweite Zeile.", 14, Lang.DE), "only its line");
        eq("", Reading.sentenceAt("Hallo. Tschüss.", 6, Lang.DE), "between two sentences");
        eq("", Reading.sentenceAt(null, 0, Lang.DE), "no text");
        StringBuilder lng = new StringBuilder("Kurz. ");
        for (int i = 0; i < 400; i++) lng.append("Wort ");
        lng.append("Ende.");
        eq("", Reading.sentenceAt(lng.toString(), 3000, Lang.DE), "a very long sentence is not kept");
        eq("Kurz.", Reading.sentenceAt(lng.toString(), 1, Lang.DE), "the short one before it is");
        eq("Ich esse gern Obst, z. B. Äpfel und Birnen.", Reading.sentenceWith(obst, "Äpfel", Lang.DE), "sentenceWith alike");
    }

    static void sentences() {
        String letter = "Sehr geehrte Frau Ahmadi,\nbitte reichen Sie die Unterlagen ein. Ihr Termin ist am 3. März. Der Termin kann verschoben werden.";
        eq("Ihr Termin ist am 3. März.", Reading.sentenceWith(letter, "Termin"), "the first sentence with the word (not cut at the date's dot)");
        eq("bitte reichen Sie die Unterlagen ein.", Reading.sentenceWith(letter, "unterlagen"), "any letter case");
        eq("", Reading.sentenceWith(letter, "Term"), "only the whole word");
        eq("", Reading.sentenceWith(letter, "Bescheid"), "not in the text");
        eq("", Reading.sentenceWith(null, "Termin"), "no text");
        eq("Sie geht (schnell) nach Hause.", Reading.sentenceWith("Sie geht (schnell) nach Hause.", "(schnell)"), "a word with signs is quoted");
    }
}
