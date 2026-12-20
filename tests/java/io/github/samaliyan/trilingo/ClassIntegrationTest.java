package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * The fixes that came with "My class" (1.88): word groups of words with two meanings (Polish and polish, tip,
 * glasses, Persian کابل: Kabul and cable), article questions only for nouns in the data (no "der T-Shirt" guessed
 * from Hirt), and an English tip for every sound group.
 */
public final class ClassIntegrationTest {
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

    public static void main(String[] args) throws IOException {
        topics();
        articles();
        soundTips();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Lookup look(String q, Lang l, Object... results) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (int i = 0; i + 1 < results.length; i += 2) rs.add(new Lookup.Result((Lang) results[i], (String) results[i + 1], new ArrayList<>()));
        return new Lookup(q, l, rs, "Google", 0);
    }

    static String group(Topics t, Lookup l) {
        List<Topics.Hit> h = t.find(l);
        return h.isEmpty() ? null : h.get(0).topic.id;
    }

    static void topics() throws IOException {
        Topics t;
        try (InputStream in = new FileInputStream(A + "topics.txt")) {
            t = Topics.read(in);
        }
        // Polish the language, polish the verb
        eq("languages", t.find("Polish", Lang.EN).isEmpty() ? null : t.find("Polish", Lang.EN).get(0).topic.id, "Polish");
        eq(0, t.find("polish", Lang.EN).size(), "polish (the verb) is no language");
        eq("languages", t.find("Polnisch", Lang.DE).get(0).topic.id, "Polnisch still is");
        // English words with another common meaning: the group only through the group's word
        eq(null, group(t, look("tip", Lang.EN, Lang.DE, "der Tipp", Lang.FA, "نکته")), "tip (Tipp) is no restaurant word");
        eq("restaurant", group(t, look("tip", Lang.EN, Lang.DE, "das Trinkgeld")), "tip (Trinkgeld) is");
        eq(null, group(t, look("glasses", Lang.EN, Lang.DE, "die Gläser")), "glasses (Gläser)");
        eq("things", group(t, look("glasses", Lang.EN, Lang.DE, "die Brille")), "glasses (Brille)");
        eq(null, group(t, look("tablet", Lang.EN, Lang.DE, "das Tablet")), "tablet (the computer)");
        eq("health", group(t, look("tablet", Lang.EN, Lang.DE, "die Tablette")), "tablet (Tablette)");
        eq(null, group(t, look("form", Lang.EN, Lang.DE, "die Form")), "form (shape) is no personal detail");
        eq("personal", group(t, look("form", Lang.EN, Lang.DE, "das Formular")), "form (Formular)");
        eq(null, group(t, look("single", Lang.EN, Lang.DE, "einzeln")), "single (einzeln)");
        eq(null, group(t, look("plaster", Lang.EN, Lang.DE, "der Gips")), "plaster (Gips)");
        eq(2, t.find(look("patient", Lang.EN)).size(), "patient: both meanings have a group (geduldig, der Patient)");
        // Persian کابل: Kabul, and a cable
        eq("capitals", t.find("کابل", Lang.FA).get(0).topic.id, "the group's own word");
        eq(null, group(t, look("کابل", Lang.FA, Lang.EN, "cable", Lang.DE, "das Kabel")), "کابل (cable) is no capital");
        eq("capitals", group(t, look("کابل", Lang.FA, Lang.EN, "Kabul")), "کابل (Kabul) is");
        eq(null, group(t, look("Kabel", Lang.DE, Lang.FA, "کابل", Lang.EN, "cable")), "Kabel → کابل is not Kabul");
        eq(null, group(t, look("cable", Lang.EN, Lang.FA, "کابل")), "cable → کابل is not Kabul");
        eq("capitals", group(t, look("Kabul", Lang.DE, Lang.FA, "کابل")), "Kabul itself");
        // an English translation with two meanings does not carry its group to a German word either
        eq(null, group(t, look("Datum", Lang.DE, Lang.EN, "date")), "Datum → date is not the fruit");
        eq("fruits", group(t, look("Dattel", Lang.DE, Lang.EN, "date")), "Dattel is, by its own word");
        eq("fruits", group(t, look("xorma", Lang.FA, Lang.EN, "date", Lang.DE, "die Dattel")), "through the German word");
        eq("weekdays", group(t, look("Mittwoch", Lang.DE, Lang.EN, "Wednesday")), "a plain translation still finds it");
        eq("colors", group(t, look("purpel", Lang.EN, Lang.DE, "lila")), "a typo still found through the translation");
    }

    static boolean articleReason(List<String[]> mistakes) {
        for (String[] m : mistakes) if (m[1].startsWith("Article:")) return true;
        return false;
    }

    static String reason(List<String[]> mistakes) {
        for (String[] m : mistakes) if (m[1].startsWith("Article:")) return m[1];
        return null;
    }

    static void articles() throws IOException {
        // T-Shirt is not in this data; its last letters are Hirt (der): no guessed article, no wrong reason
        Nouns small = new Nouns(Arrays.asList("Hirt\tm:Hirten", "Tisch\tm:Tische", "Tür\tf:Türen"));
        Exercises ex = new Exercises(null, small, null, null, new Random(1));
        ok(!articleReason(ex.germanMistakes("Das T-Shirt ist neu.")), "T-Shirt not in the data: no article mistake");
        ok(!articleReason(ex.germanMistakes("Die Haustür ist offen.")), "a compound not in the data: no guess");
        eq("Article: der Tisch", reason(ex.germanMistakes("Der Tisch ist neu.")), "a noun in the data");
        ok(!articleReason(ex.germanMistakes("Das Tisch ist neu.")), "the sentence and the data disagree: none");
        eq("Article: die Tische is plural", reason(ex.germanMistakes("Die Tische sind neu.")), "a plural in the data");
        // the real data: T-Shirt is das
        Nouns nouns;
        try (InputStream in = new FileInputStream(A + "de_nouns.txt")) {
            nouns = Nouns.read(in);
        }
        Exercises real = new Exercises(null, nouns, null, null, new Random(1));
        String r = reason(real.germanMistakes("Das T-Shirt ist neu."));
        ok(r == null || r.equals("Article: das T-Shirt"), "T-Shirt with the data's article: " + r);
        for (String[] m : real.germanMistakes("Das T-Shirt ist neu.")) ok(!m[1].contains("der T-Shirt"), "never der T-Shirt");
    }

    static void soundTips() throws IOException {
        SoundPairs.Result r;
        try (InputStream in = new FileInputStream(A + "sounds.txt")) {
            r = SoundPairs.read(in);
        }
        eq(0, r.errors.size(), "sounds.txt reads: " + r.errors);
        List<String> ids = new ArrayList<>();
        for (SoundPairs.Group g : r.groups) {
            ids.add(g.id);
            String tip = SoundTips.english(g.id);
            ok(!tip.isEmpty(), "an English tip for " + g.id);
            ok(!tip.contains("«") && !tip.matches(".*[\\u0600-\\u06FF].*"), "the tip of " + g.id + " is English");
        }
        ok(ids.containsAll(Arrays.asList("ei-ie", "ei-eu", "p-b", "t-d", "g-k")), "the five new groups: " + ids);
        ok(SoundTips.english("p-b").contains("gelb") && SoundTips.english("g-k").contains("zwanzig"),
                "the end of a word in the tips");
    }
}
