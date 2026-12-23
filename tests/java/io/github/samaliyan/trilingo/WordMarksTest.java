package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The Reader's marks are seen in all six looks, and a dotted line is one. */
public final class WordMarksTest {
    private static int checks, failures;

    private static void ok(boolean good, String what) {
        checks++;
        if (good) return;
        failures++;
        System.out.println("FAIL " + what);
    }

    public static void main(String[] args) throws Exception {
        ok(Math.abs(WordMarks.contrast(0xFFFFFFFF, 0xFF000000) - 21) < 0.01, "black on white");
        ok(Math.abs(WordMarks.contrast(0xFF777777, 0xFFFFFFFF) - 4.48) < 0.01, "grey on white");

        // the colours of the six looks, as Ui has them (its order: Notebook, Three colours, Classic, each dark first)
        String ui = new String(Files.readAllBytes(Paths.get("app/src/main/java/io/github/samaliyan/trilingo/Ui.java")), StandardCharsets.UTF_8);
        List<Integer> bg = all(ui, "bg"), surface = all(ui, "surface"), accent = all(ui, "accent"), soft = all(ui, "accentSoft"), highlight = all(ui, "highlight");
        ok(bg.size() == 6 && surface.size() == 6 && accent.size() == 6 && soft.size() == 6 && highlight.size() == 6, "six looks");
        for (int i = 0; i < bg.size(); i++) {
            boolean dark = i % 2 == 0;
            ok(WordMarks.contrast(bg.get(i), 0xFF000000) < 2 == dark, "look " + i + " is " + (dark ? "dark" : "light"));
            int orange = dark ? 0xFFFB923C : 0xFFC2410C, learningSoft = dark ? 0xFF4A3B12 : 0xFFFCEFC0;
            seen("new, look " + i, accent.get(i), bg.get(i), surface.get(i), soft.get(i), highlight.get(i));
            seen("learning, look " + i, orange, bg.get(i), surface.get(i), learningSoft, highlight.get(i));
        }

        for (float w = 6; w < 200; w += 0.7f) {
            float[] d = WordMarks.dots(10, 10 + w, 2, 2.5f);
            boolean apart = d.length >= 4 && Math.abs(d[0] - 10) < 0.01 && Math.abs(d[d.length - 1] - 10 - w) < 0.01;
            for (int i = 1; i + 1 < d.length; i += 2) apart &= d[i + 1] - d[i] > 1.4;
            ok(apart, "dots under " + w);
        }
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static void seen(String what, int colour, int... grounds) {
        int c = WordMarks.quiet(colour, grounds);
        for (int g : grounds) ok(WordMarks.contrast(c, g) >= 3, what + ": " + Integer.toHexString(c) + " on " + Integer.toHexString(g));
    }

    private static List<Integer> all(String source, String name) {
        List<Integer> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\b" + name + " = 0x([0-9A-F]{8});").matcher(source);
        while (m.find()) out.add((int) Long.parseLong(m.group(1), 16));
        return out;
    }
}
