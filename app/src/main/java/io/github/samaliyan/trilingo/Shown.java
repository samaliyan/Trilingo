package io.github.samaliyan.trilingo;

import java.util.EnumSet;
import java.util.Set;

/**
 * "Translations shown" (Settings, {@link Store#shownTranslations}) in one place: what is looked up is shown in the
 * languages chosen there on every screen (the result, Recent, the word of the day, a word tapped in a text, Words from
 * a text, Scan text, the bubble and the widgets). What is saved stays whole: a card is saved with every language, and
 * is asked with the meaning it has. Pure Java (tested).
 */
final class Shown {
    private Shown() { }

    /**
     * The languages {@code l}'s translations are shown in: those of {@code chosen} it has, or all it has when none of
     * them is wanted (house with only English chosen: never an empty screen, as {@link Lookup#shownIn}).
     */
    static Set<Lang> langs(Lookup l, Set<Lang> chosen) {
        Set<Lang> out = EnumSet.noneOf(Lang.class);
        if (l != null) for (Lookup.Result r : l.shownIn(chosen)) if (r != null) out.add(r.lang);
        return out;
    }

    /**
     * The languages a word or sentence in {@code of} is translated into on the screen, in the order they stand there: the
     * chosen ones, or both when neither is (as {@link #langs}, where there is no lookup: the word family, examples).
     */
    static java.util.List<Lang> of(Lang of, Set<Lang> chosen) {
        java.util.List<Lang> out = new java.util.ArrayList<>();
        for (Lang l : of.targets()) if (chosen == null || chosen.contains(l)) out.add(l);
        return out.isEmpty() ? java.util.Arrays.asList(of.targets()) : out;
    }

    /**
     * A meaning as {@link Notebook#summary} writes it (a line for each language: "house, building" and "خانه"), for a
     * word in {@code of}, with only the lines in a chosen language; all of it when none is left.
     */
    static String meaning(String summary, Lang of, Set<Lang> chosen) {
        if (summary == null || chosen == null || of == null || summary.indexOf('\n') < 0) return summary;
        String[] lines = summary.split("\n");
        int latin = 0;
        for (String line : lines) if (!line.trim().isEmpty() && !Text.hasPersian(line)) latin++;
        StringBuilder b = new StringBuilder();
        int at = 0;
        for (String line : lines) {
            if (line.trim().isEmpty()) continue;
            Lang l;
            if (Text.hasPersian(line)) l = Lang.FA;
            else if (of == Lang.FA) l = latin == 2 ? of.targets()[at++] : null;      // English, then German
            else l = of == Lang.DE ? Lang.EN : Lang.DE;
            if (l != null && !chosen.contains(l)) continue;
            if (b.length() > 0) b.append('\n');
            b.append(line);
        }
        return b.length() == 0 ? summary : b.toString();
    }
}
