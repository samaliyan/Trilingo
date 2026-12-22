package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The first units of a level by theme (greetings, family, food, the days of the week …), in teaching order: a list of the
 * most common words of films begins with "how, so, here" and brings Monday and bread after hundreds of others. Read from
 * assets/course_themes.txt (its format is described there). Pure Java (tested).
 */
final class CourseThemes {
    /** One unit: its title, and its words as the dictionary has them. */
    static final class Theme {
        final String title;
        final List<String> words;

        Theme(String title, List<String> words) {
            this.title = title;
            this.words = Collections.unmodifiableList(words);
        }
    }

    private final Map<String, List<Theme>> themes = new HashMap<>();
    private final Map<String, String> meanings = new HashMap<>();
    private final Map<String, String> shown = new HashMap<>();

    static CourseThemes read(InputStream in) throws IOException {
        CourseThemes out = new CourseThemes();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            Lang l = null;
            List<Theme> now = null;
            for (String line; (line = r.readLine()) != null; ) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("=== ")) {
                    String[] p = line.substring(4).trim().split(" ");
                    l = p[0].equals("de") ? Lang.DE : Lang.EN;
                    out.themes.put(l.code + p[1], now = new ArrayList<>());
                } else if (now == null) {
                    throw new IOException("no level before: " + line);
                } else if (line.startsWith("+ ")) {
                    int eq = line.indexOf(" = "), bar = line.indexOf(" | ");
                    String w = line.substring(2, eq).trim();
                    if (l == Lang.DE && w.matches("(der|die|das) .+")) {
                        out.shown.put(w.substring(4), w);
                        w = w.substring(4);
                    }
                    String other = line.substring(eq + 3, bar).trim(), fa = line.substring(bar + 3).trim();
                    // the languages in the order of the dictionary: German: English, Persian; English: Persian, German
                    out.meanings.put(l.code + w, l == Lang.DE ? other + "\n" + fa : fa + "\n" + other);
                } else {
                    int colon = line.lastIndexOf(": ");
                    now.add(new Theme(line.substring(0, colon).trim(), Arrays.asList(line.substring(colon + 2).trim().split(" *, *"))));
                }
            }
        }
        return out;
    }

    /** The themes of a level in order; none for a level without. */
    List<Theme> of(Lang l, String level) {
        List<Theme> t = themes.get(l.code + level);
        return t == null ? Collections.emptyList() : Collections.unmodifiableList(t);
    }

    /** The meaning of a word the dictionary does not have, as a saved word keeps it (one language a line, as the dictionary has them), or null. */
    String meaning(Lang l, String word) {
        return meanings.get(l.code + word);
    }

    /** The first level whose themes have the word (Speisekarte is taught at A1, whatever its place in a word list), or null. */
    String level(Lang l, String word) {
        for (String level : Grammar.LEVELS) for (Theme t : of(l, level)) if (t.words.contains(word)) return level;
        return null;
    }

    /** A German noun with the article of its meaning here, where the noun list has two (der Stift; das Stift: a convent), or null. */
    String withArticle(Lang l, String word) {
        return l == Lang.DE ? shown.get(word) : null;
    }

    /** The title of a unit: the theme most of its words belong to; "" when no theme has half of them. */
    static String title(List<Course.Entry> unit) {
        Map<String, Integer> n = new HashMap<>();
        String best = "";
        for (Course.Entry e : unit) {
            if (e.theme.isEmpty()) continue;
            int c = n.merge(e.theme, 1, Integer::sum);
            if (c * 2 >= unit.size() && (best.isEmpty() || c > n.get(best))) best = e.theme;
        }
        return best;
    }
}
