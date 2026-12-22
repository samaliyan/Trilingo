package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The questions of "Find my level" (assets/placement.txt), written for the test: each level asks its own grammar and
 * words, with four answers of which one is right. (Questions made from the lessons were guessed by their form, and those
 * of English B1 and B2 asked for mistakes of A1.) Pure Java.
 */
final class PlacementQuestions {
    /** Written instead of a lesson's id: a question about a word. */
    static final String WORD = "word";
    /** The question of a level that is about a word: the second one, so every level asks for one. */
    private static final int WORD_AT = 1;

    static final class Item {
        final Lang lang;
        final String level, prompt, lessonId;
        /** The answers, the right one first. */
        final List<String> answers;

        Item(Lang lang, String level, String prompt, List<String> answers, String lessonId) {
            this.lang = lang;
            this.level = level;
            this.prompt = prompt;
            this.answers = Collections.unmodifiableList(answers);
            this.lessonId = lessonId;
        }

        boolean word() {
            return lessonId == null;
        }

        /** Which question it is (kept with a test that goes on later). */
        String key() {
            return lang.code + " " + level + " " + prompt;
        }

        /** The question with its answers in an order of their own ({@code seed}: the same order again). */
        Exercises.Question question(long seed) {
            List<String> options = new ArrayList<>(answers);
            Collections.shuffle(options, new Random(seed));
            return new Exercises.Question(prompt, "", options, options.indexOf(answers.get(0)), "", lessonId);
        }
    }

    private final List<Item> items;

    PlacementQuestions(List<Item> items) {
        this.items = items;
    }

    /** Reads the file; a line it does not know is an error (the test reads it). */
    static PlacementQuestions read(InputStream in) throws IOException {
        List<Item> out = new ArrayList<>();
        Lang lang = null;
        String level = "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                String s = line.trim();
                if (s.isEmpty() || s.startsWith("#")) continue;
                if (s.startsWith("== ")) {
                    String[] h = s.substring(3).trim().split("\\s+");
                    lang = h.length == 2 ? Lang.of(h[0]) : null;
                    if (lang == null) throw new IOException("placement: " + s);
                    level = h[1];
                    continue;
                }
                String[] c = s.split("\\s*\\|\\s*", -1);
                if (lang == null || c.length != 6) throw new IOException("placement: " + s);
                List<String> answers = new ArrayList<>();
                for (int i = 1; i <= 4; i++) answers.add(c[i]);
                out.add(new Item(lang, level, c[0], answers, c[5].equals(WORD) ? null : c[5]));
            }
        }
        return new PlacementQuestions(out);
    }

    List<Item> all() {
        return Collections.unmodifiableList(items);
    }

    List<Item> of(Lang lang, String level) {
        List<Item> out = new ArrayList<>();
        for (Item i : items) if (i.lang == lang && i.level.equals(level)) out.add(i);
        return out;
    }

    /** The question with this {@link Item#key}, or null. */
    Item get(String key) {
        for (Item i : items) if (i.key().equals(key)) return i;
        return null;
    }

    /**
     * The next question of a level: one not asked in this test ({@code asked}, keys), about a word when {@code nth} (how
     * many the level has asked) says so; those of the last test ({@code before}) come only when no other is left.
     */
    Item next(Lang lang, String level, int nth, Collection<String> asked, Collection<String> before, Random rnd) {
        List<Item> left = of(lang, level);
        left.removeIf(i -> asked.contains(i.key()));
        Collections.shuffle(left, rnd);
        Item best = null;
        int score = -1;
        for (Item i : left) {
            int s = (i.word() == (nth == WORD_AT) ? 2 : 0) + (before.contains(i.key()) ? 0 : 1);
            if (s > score) {
                best = i;
                score = s;
            }
        }
        return best;
    }
}
