package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** The Persian of the app: every explanation runs right to left on the screen. */
public class PersianTextTest {
    private static int checks, failures;

    private static void ok(boolean c, String what) {
        checks++;
        if (!c) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    private static List<String> lines(String asset) throws Exception {
        return Files.readAllLines(Paths.get("app/src/main/assets/" + asset), StandardCharsets.UTF_8);
    }

    static boolean persian(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.UnicodeBlock.of(s.charAt(i)) == Character.UnicodeBlock.ARABIC && Character.isLetter(s.charAt(i))) return true;
        return false;
    }

    /** The direction Android gives a paragraph (first strong letter), after {@link Prose#persianStarts} has put its marks. */
    static boolean rightToLeft(String s) {
        String t = Prose.persianStarts(s).contains(0) ? Prose.RLM + s : s;
        for (int i = 0; i < t.length(); i++) {
            byte d = Character.getDirectionality(t.charAt(i));
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
        }
        return false;
    }

    /** The texts shown without a direction of their own (Ui.bidi): the direction follows from the text. */
    private static void direction() throws Exception {
        for (String t : new String[]{
                // a rule that starts with an ending, more German in its brackets than Persian around them
                "+n. بیشتر اسم‌های مؤنث این‌طورند (die Frau → die Frauen، die Lampe → die Lampen)، همین‌طور اسم‌های مذکر (der Junge → die Jungen).",
                "du را برای دوستان به کار می‌برند.",
                "gern بعد از فعل می‌آید: Ich trinke am Abend gern eine Tasse Tee.",
                "WLAN خانه از دیروز قطع است."})
            ok(rightToLeft(t), "right to left: " + t);
        for (String t : new String[]{"der Tisch میز", "Ich gehe nach Hause. (به خانه می‌روم.)", "die Mutter → مادر",
                "He is at work now: او الان سر کار است.", "A2 · وقت گرفتن تلفنی از مطب دکتر", "Not quite: او الان سر کار است"})
            ok(!rightToLeft(t), "left to right: " + t);
        int n = 0;
        for (String f : new String[]{"stories_de.txt", "stories_en.txt", "dialogues.txt", "phrases.txt", "writing.txt"})
            for (String l : lines(f)) {
                if (l.startsWith("//") || l.startsWith("#") || l.startsWith("@") || l.startsWith("= ") || l.startsWith("> ")) continue;
                String[] c = l.split("\t");
                // an address or a name spelled out ("sara نقطه weber اِت mail") is read like the German
                for (int i = 1; i < c.length; i++) if (persian(c[i]) && !c[i].contains(" نقطه ") && !c[i].matches("\\w، \\w، .*")) {
                    n++;
                    ok(rightToLeft(c[i]), f + ", right to left: " + c[i]);
                }
            }
        ok(n > 4000, "the translations are read: " + n);
        for (String l : lines("sounds.txt")) if (l.startsWith("## ")) {
            String how = l.split(" \\| ")[4];
            ok(persian(how), "how to make the sound, in Persian: " + how);
        }
    }

    /** The rule behind a plural, in Persian: whole sentences that start in Persian, so the paragraph runs right to left. */
    private static void plurals() {
        String[][] nouns = {{"Lehrer", "der", "Lehrer"}, {"Vater", "der", "Väter"}, {"Tag", "der", "Tage"}, {"Stuhl", "der", "Stühle"},
                {"Kind", "das", "Kinder"}, {"Haus", "das", "Häuser"}, {"Frau", "die", "Frauen"}, {"Lampe", "die", "Lampen"},
                {"Lehrerin", "die", "Lehrerinnen"}, {"Auto", "das", "Autos"}, {"Museum", "das", "Museen"}, {"Tankstelle", "die", "Tankstellen"}};
        for (String[] x : nouns) {
            String r = PluralDrill.rule(new PluralDrill.Item(x[0], x[1], x[2]), Lang.FA);
            ok(rightToLeft(r) && Prose.persianStarts(r).isEmpty(), "the plural rule starts in Persian: " + r);
            ok(r.endsWith("."), "a sentence: " + r);
        }
        String r = PluralDrill.rule(new PluralDrill.Item("Tankstelle", "die", "Tankstellen"), Lang.FA);
        ok(r.startsWith("جمع این اسم با پسوند \u200E-n ساخته می‌شود. "), "first what this noun does: " + r);
    }

    public static void main(String[] a) throws Exception {
        direction();
        plurals();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
