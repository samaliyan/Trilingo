package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * Fixes of 1.86 in the word data: the Persian index's key is made without regular expressions and gives the
 * same key as before for every Persian term of both dictionaries; a very long "word" is not checked for
 * typos (the checks grow with the cube of its length); completions for no room give nothing. Pure Java.
 */
public class DataLoadFixTest {
    static int checks, failures;
    static final String A = "app/src/main/assets/";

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
        persianKey();
        longWords();
        completeNoRoom();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ Persian key and index

    static void persianKey() throws IOException {
        // every Persian term of both dictionaries: the fast key is the plain one
        Set<String> terms = new TreeSet<>();
        for (String f : new String[]{"dict_en.txt", "dict_de.txt"}) {
            for (String l : Files.readAllLines(Paths.get(A + f), StandardCharsets.UTF_8)) {
                int i = l.indexOf("fa=");
                if (i < 0) continue;
                String s = l.substring(i + 3);
                int j = s.indexOf('\t');
                if (j >= 0) s = s.substring(0, j);
                terms.add(s);
                for (String sense : s.split(";")) for (String t : sense.substring(sense.indexOf(':') + 1).split(",")) terms.add(t);
            }
        }
        ok(terms.size() > 5000, "many Persian terms: " + terms.size());
        int differ = 0;
        for (String t : terms) if (!Dict.persianKeySlow(t).equals(Dict.persianKey(t))) differ++;
        eq(0, differ, "fast Persian key = plain key for every dictionary term");
        // and for odd text: spaces of all kinds, half-spaces, vowel marks, Arabic letters, control characters
        char[] parts = {' ', ' ', '\t', '\n', '\r', 0x0B, '\f', 0x00A0, 0x200C, 0x064B, 0x0650, 0x0670, 0x0640,
                0x064A, 0x0649, 0x0643, 0x06CC, 0x06A9, 'ب', 'ا', 'آ', 'a', 0x01, 0x1F, 0x2028, 0x200D};
        Random rnd = new Random(7);
        differ = 0;
        String first = null;
        for (int n = 0; n < 20000; n++) {
            StringBuilder b = new StringBuilder();
            int len = rnd.nextInt(12);
            for (int k = 0; k < len; k++) b.append(parts[rnd.nextInt(parts.length)]);
            String s = b.toString();
            if (!Dict.persianKeySlow(s).equals(Dict.persianKey(s))) {
                differ++;
                if (first == null) first = s;
            }
        }
        eq(0, differ, "fast Persian key = plain key for odd text (first: " + first + ")");
        StringBuilder longText = new StringBuilder();
        for (int k = 0; k < 500; k++) longText.append("خانه ");
        eq(Dict.persianKeySlow(longText.toString()), Dict.persianKey(longText.toString()), "longer than the limit: same key");
        eq("", Dict.persianKey(null), "no text: empty key");

        Dict en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        en.warmPersian();
        de.warmPersian();
        long t = System.nanoTime();
        List<Dict.Entry> house = en.fromPersian("خانه");
        double ms = (System.nanoTime() - t) / 1e6;
        boolean hasHouse = false;
        for (Dict.Entry e : house) hasHouse |= e.word.equals("house");
        ok(hasHouse, "خانه → house");
        ok(ms < 50, "warmed index: the first Persian word is answered at once (" + ms + " ms)");
        ok(!de.fromPersian("پنجشنبه").isEmpty() && !de.fromPersian("پنج‌شنبه").isEmpty(), "with or without a half-space");
        List<Dict.Entry> once = en.fromPersian("خوب");
        Set<Dict.Entry> unique = new java.util.HashSet<>(once);
        eq(unique.size(), once.size(), "an entry once in a term's list");
    }

    // ------------------------------------------------------------------ very long words

    static void longWords() throws IOException {
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Compounds c = new Compounds(de, nouns, deDict);
        StringBuilder b = new StringBuilder();
        Random rnd = new Random(3);
        while (b.length() < Text.MAX_LEN) b.append("abcdefghijklmnopqrstuvwxyzäöü".charAt(rnd.nextInt(29)));
        String huge = b.toString();
        long t = System.nanoTime();
        eq(null, de.closest(huge), "no one-letter fix for 450 letters");
        double ms = (System.nanoTime() - t) / 1e6;
        ok(ms < 20, "450 letters: closest returns at once (" + ms + " ms)");
        c.split(huge);
        t = System.nanoTime();
        c.split(huge);
        c.split(huge, true);
        ms = (System.nanoTime() - t) / 1e6;
        ok(ms < 150, "450 letters: compound split does not look for typos (" + ms + " ms)");
        // normal words are as before
        eq("Schmetterling", de.closest("Schmeterling"), "a one-letter typo is still fixed");
        Compounds.Split s = c.split("marketingassitentin");
        ok(s != null && s.corrected && "Marketingassistentin".equals(s.word), "a compound with a typo is still fixed");
        s = c.split("Kraftfahrzeughaftpflichtversicherung", true);
        ok(s != null && s.parts.size() == 2 && s.parts.get(0).base.equals("Kraftfahrzeug"), "a long real compound is still split");
    }

    // ------------------------------------------------------------------ completions

    static void completeNoRoom() throws IOException {
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        ok(en.complete("hou", 0).isEmpty(), "no room: no completions (no exception)");
        ok(en.complete("hou", -3).isEmpty(), "negative room: no completions");
        ok(en.complete("hou", 3).size() == 3, "three completions");
    }
}
