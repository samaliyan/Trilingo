package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.List;

/**
 * A word saved from a scanned photo keeps the sentence it stood in: the recognised lines flow on as paragraphs
 * (a word broken with a hyphen joined again), and only a clean, real sentence is kept.
 */
public final class ScanSentenceTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    public static void main(String[] args) {
        flow();
        sentence();
        clean();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void flow() {
        ScanSentence.Flow f = ScanSentence.flow(Arrays.asList("Die neue Woh-", "nung ist groß.", "Ausgang"), Arrays.asList(0, 0, 1));
        eq("Die neue Wohnung ist groß.\nAusgang", f.text, "broken word joined, block on its own line");
        eq(12, f.starts[1], "second line starts after the joined part");
        eq(27, f.starts[2], "third line after the line break");
        eq("Bitte die E-Mail-Adresse angeben.",
                ScanSentence.flow(Arrays.asList("Bitte die E-Mail-", "Adresse angeben."), Arrays.asList(0, 0)).text,
                "hyphen before a capital kept");
        eq("Der Ein- und Ausgang ist hier.",
                ScanSentence.flow(Arrays.asList("Der Ein-", "und Ausgang ist hier."), Arrays.asList(0, 0)).text,
                "Ein- und: the hyphen stays");
        eq("Wir sehen uns morgen.", ScanSentence.flow(Arrays.asList("Wir ", " sehen uns morgen."), Arrays.asList(3, 3)).text,
                "lines of one block joined with a space");
        eq("", ScanSentence.flow(null, null).text, "no lines");
    }

    static void sentence() {
        List<String> lines = Arrays.asList("Sehr geehrte Frau Meier,", "Ihr Termin ist am 3. Mai um", "10 Uhr. Bitte bringen Sie",
                "Ihren Ausweis mit.", "Praxis Dr. Klein");
        List<Integer> blocks = Arrays.asList(0, 1, 1, 1, 2);
        eq("Ihr Termin ist am 3. Mai um 10 Uhr.", ScanSentence.sentence(lines, blocks, 1, "Termin", 0, Lang.DE),
                "sentence over two lines, an ordinal inside");
        eq("Bitte bringen Sie Ihren Ausweis mit.", ScanSentence.sentence(lines, blocks, 3, "Ausweis", 0, Lang.DE),
                "the second sentence of the block");
        eq("Bitte bringen Sie Ihren Ausweis mit.", ScanSentence.sentence(lines, blocks, 2, "Bitte", 0, null),
                "a word on the line where the sentence begins");
        eq("", ScanSentence.sentence(lines, blocks, 0, "Frau", 0, Lang.DE), "a greeting is no sentence");
        eq("", ScanSentence.sentence(lines, blocks, 4, "Klein", 0, Lang.DE), "a sign's name is no sentence");
        eq("", ScanSentence.sentence(lines, blocks, 9, "Klein", 0, Lang.DE), "no such line");
        eq("", ScanSentence.sentence(lines, blocks, 1, "Haus", 0, Lang.DE), "word not on the line");

        List<String> two = Arrays.asList("Das Haus ist alt. Das Haus", "ist schön.");
        List<Integer> one = Arrays.asList(0, 0);
        eq("Das Haus ist alt.", ScanSentence.sentence(two, one, 0, "Haus", 0, Lang.DE), "first of the same word");
        eq("Das Haus ist schön.", ScanSentence.sentence(two, one, 0, "Haus", 1, Lang.DE), "second of the same word");

        eq("The new flat is very big.", ScanSentence.sentence(Arrays.asList("The new flat is very", "big."), one, 1, "big", 0, Lang.EN),
                "an English sentence");
        eq("Mr. Brown lives in this house.",
                ScanSentence.sentence(Arrays.asList("Mr. Brown lives in this house."), Arrays.asList(0), 0, "house", 0, Lang.EN),
                "English title does not cut");
        // the broken word's first part tapped: it is not a word of the sentence, so nothing is kept
        eq("", ScanSentence.sentence(Arrays.asList("Die neue Woh-", "nung ist groß."), one, 0, "Woh", 0, Lang.DE),
                "a broken word's part keeps no sentence");
        eq("Die neue Wohnung ist groß.", ScanSentence.sentence(Arrays.asList("Die neue Woh-", "nung ist groß."), one, 1, "groß", 0, Lang.DE),
                "the sentence with the broken word joined");
        // words joined with a hyphen are one word, as on the photo (the scan screen counts "Haus" items only)
        List<String> door = Arrays.asList("Die Haus-Tür ist zu. Das Haus ist alt.");
        List<Integer> z = Arrays.asList(0);
        eq("Das Haus ist alt.", ScanSentence.sentence(door, z, 0, "Haus", 0, Lang.DE), "Haus-Tür is not Haus");
        eq("Die Haus-Tür ist zu.", ScanSentence.sentence(door, z, 0, "Haus-Tür", 0, Lang.DE), "the joined word itself");
        List<String> glued = Arrays.asList("Wir haben 3Kinder und einen Hund.");
        eq("Wir haben 3Kinder und einen Hund.", ScanSentence.sentence(glued, z, 0, "Kinder", 0, Lang.DE), "a digit glued to the word by the photo");
        eq("Das Haus, das alt ist, steht hier.", ScanSentence.sentence(Arrays.asList("Der Haus-Schlüssel liegt hier. Das Haus, das alt ist, steht hier."),
                z, 0, "Haus", 0, Lang.DE), "a sign after the word: the word as the photo has it");
        eq("Das (Haus) ist alt.", ScanSentence.sentence(Arrays.asList("Die Haus-Tür ist zu. Das (Haus) ist alt."), z, 0, "Haus", 0, Lang.DE),
                "brackets round the word");
        eq("Haus", ScanSentence.token("(Haus),"), "token: signs at the ends dropped");
        eq("Haus-Tür", ScanSentence.token("Haus-Tür."), "token: a hyphen inside kept");
        eq("", ScanSentence.token("3,99"), "token: no letters");
    }

    static void clean() {
        eq("Ich wohne in Berlin.", ScanSentence.clean("  Ich   wohne\tin\nBerlin. "), "spaces run together");
        eq("Ich wohne in Berlin.", ScanSentence.clean("• Ich wohne in Berlin."), "bullet dropped");
        eq("„Komm bitte mit!“", ScanSentence.clean("„Komm bitte mit!“"), "quotes kept");
        eq("", ScanSentence.clean("Ausgang Exit Sortie"), "no end sign");
        eq("", ScanSentence.clean("Komm mit."), "too few words");
        eq("", ScanSentence.clean("ich wohne in Berlin."), "begins in lower case");
        eq("", ScanSentence.clean("Preis: 3,99 € | 2 x 1 l Milch."), "a price line");
        eq("", ScanSentence.clean("Milch 1,29 € 2,58 € 3,99 € Brot."), "mostly numbers");
        StringBuilder lng = new StringBuilder("Das");
        while (lng.length() < ScanSentence.MAX + 5) lng.append(" ist sehr lang");
        eq("", ScanSentence.clean(lng.append('.').toString()), "too long");
        eq("", ScanSentence.clean(null), "null");
        eq("", ScanSentence.clean(""), "empty");
    }
}
