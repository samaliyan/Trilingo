package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** {@link PluralDrill} over the nouns of the levels: which are asked, which answers are right, and the rule told. */
public final class PluralDrillTest {
    static int checks, failures;

    static void ok(boolean c, String what) {
        checks++;
        if (c) return;
        failures++;
        System.out.println("FAIL " + what);
    }

    static final String A = "app/src/main/assets/";

    public static void main(String[] args) throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Words used = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Levels levels = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Map<String, PluralDrill.Item> all = new HashMap<>();
        for (String l : new String[]{"A1", "A2", "B1", "B2"})
            for (PluralDrill.Item i : PluralDrill.items(levels.words(l), nouns, used, 100000)) all.put(i.noun, i);
        ok(all.size() > 1400, "nouns of the levels: " + all.size());

        for (String n : "Muschi Penis Orgasmus Weib Höschen Junkie Kerle Papas Schenk Spaghetti".split(" ")) ok(!all.containsKey(n), n + " is not asked");
        for (String n : "Haus Hand Mann Auge Student Keks Kerl Papa Brust".split(" ")) ok(all.containsKey(n), n + " is asked");

        String[] right = {"Keks Kekse", "Seemann Seeleute", "Labor Labors", "Labor Labore", "Paprika Paprikas", "Monitor Monitoren", "Fleck Flecken",
                "Kumpel Kumpels", "Onkel Onkels", "Mädel Mädels", "Karton Kartone", "Lkw Lkws", "Haus Häuser"};
        for (String r : right) {
            String[] w = r.split(" ");
            PluralDrill.Item i = all.get(w[0]);
            ok(i != null && PluralDrill.check(w[1], i) == PluralDrill.RIGHT && PluralDrill.check("die " + w[1], i) == PluralDrill.RIGHT, r + " is right");
        }
        ok(PluralDrill.check("Haus", all.get("Haus")) == PluralDrill.WRONG && PluralDrill.check("Männers", all.get("Mann")) == PluralDrill.WRONG, "wrong ones");

        // a second plural is shown and explained when the learner wrote it; the shown one is no plural of another noun
        PluralDrill.Item wort = all.get("Wort"), fleck = all.get("Fleck");
        ok(PluralDrill.written("die Worte", wort).plural.equals("Worte") && PluralDrill.written("Wörter", wort) == wort && PluralDrill.written("Woter", wort) == wort, "Worte is shown");
        ok(PluralDrill.written("flecken", fleck).plural.equals("Flecken") && PluralDrill.rule(PluralDrill.written("Flecken", fleck), Lang.EN).startsWith("+en"), "Flecken and its rule");
        for (String s : new String[]{"Lieferwagen Lieferwägen", "Wohnwagen Wohnwägen", "Kragen Krägen", "Sandwich Sandwiches"})
            ok(PluralDrill.check(s.split(" ")[1], all.get(s.split(" ")[0])) == PluralDrill.RIGHT, s + " is right");
        ok(PluralDrill.check("Stories", all.get("Story")) == PluralDrill.WRONG, "Stories is English");
        ok(PluralDrill.check("Keks", new PluralDrill.Item("Keks", "der", "Kekse")) == PluralDrill.WRONG, "Keks is no plural");

        // the rule told is the one of the noun's gender: else it says that the noun is an exception
        String[][] exception = {{"Stadt", "Most feminine"}, {"Hand", "Most feminine"}, {"Nacht", "Most feminine"}, {"Wurst", "Most feminine"}, {"Maus", "Most feminine"},
                {"Auge", "Most neuter"}, {"Bett", "Most neuter"}, {"Ohr", "Most neuter"}, {"Hemd", "Most neuter"}, {"Mann", "Most masculine"}, {"Wald", "Most masculine"},
                {"Nachbar", "Most masculine"}, {"Mensch", "Most masculine"}, {"Herr", "Most masculine"}, {"Paprika", "Most feminine"}};
        for (String[] e : exception) {
            String t = PluralDrill.rule(all.get(e[0]), Lang.EN);
            ok(t.contains(e[1]) && t.contains("exception"), e[0] + ": " + t);
            ok(PluralDrill.rule(all.get(e[0]), Lang.FA).contains("استثنا"), e[0] + " in Persian");
        }
        for (String n : "Frau Lampe Tisch Jahr Kind Haus Junge Lehrer Mädchen Vater Mutter Tochter Auto Museum Ergebnis Kollegin".split(" ")) {
            PluralDrill.Item i = PluralDrill.items(Arrays.asList(n), nouns, null, 1).get(0);
            ok(!PluralDrill.rule(i, Lang.EN).contains("exception") && !PluralDrill.rule(i, Lang.FA).contains("استثنا"), n + " is no exception");
        }
        for (String n : "Student Polizist Professor Praktikant".split(" "))
            ok(PluralDrill.rule(all.get(n), Lang.EN).contains("-ent, -ant, -ist and -or") && PluralDrill.rule(all.get(n), Lang.FA).contains("der Student"), n);
        int exceptions = 0;
        for (PluralDrill.Item i : all.values()) {
            String t = PluralDrill.rule(i, Lang.EN), f = PluralDrill.rule(i, Lang.FA);
            int e = PluralDrill.ending(i);
            if (t.contains("exception")) exceptions++;
            boolean die = i.article.equals("die"), das = i.article.equals("das");
            ok(!(die && t.contains("Many masculine")) && !(das && t.contains("Most feminine")) && !(i.article.equals("der") && t.contains("one-syllable neuter")), i.noun + ": " + t);
            // what the UI test looks for
            ok(t.matches("(?s).*(Most|Many|Masculine|Loan words|no change|no ending|irregular).*") && f.matches("(?s).*(جمع این|در جمع).*"), i.noun + ": " + t);
            ok(e == PluralDrill.OTHER || e == PluralDrill.NONE || t.startsWith("+"), i.noun + ": the ending first");
        }
        ok(exceptions > 60 && exceptions < 200, "exceptions " + exceptions);
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
