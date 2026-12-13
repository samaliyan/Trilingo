package io.github.samaliyan.trilingo;

import java.util.List;
import java.util.function.Predicate;

/**
 * One word a day in the language being learned, of the learner's level: the same all day, another tomorrow,
 * never a word already saved. Pure Java.
 */
final class WordOfDay {
    private WordOfDay() {
    }

    /**
     * The word for {@code day} (days since 1970) from {@code words} (one level's list, in a fixed order),
     * skipping words for which {@code skip} is true; null when there are none.
     */
    static String pick(List<String> words, long day, Predicate<String> skip) {
        if (words == null || words.isEmpty()) return null;
        int n = words.size();
        // a fixed jump through the list (a prime step), so neighbours in the alphabet do not follow each other
        long start = Math.floorMod(day * 7919L + 13, n);
        long step = n % 101 == 0 ? 1 : 101;  // a step that reaches every word
        for (int i = 0; i < n; i++) {
            String w = words.get((int) Math.floorMod(start + i * step, (long) n));
            if (w == null || w.trim().isEmpty() || w.contains(" ") && w.split(" ").length > 3) continue;
            if (skip == null || !skip.test(w)) return w;
        }
        return null;
    }

    /** Today's word for the learner: from their language's level lists ({@code Lexicon.levels}) and level ({@code level} "A2"), from the built-in lists. */
    static String today(Levels lv, String level, long now, Predicate<String> skip) {
        if (lv == null) return null;
        List<String> words = lv.words(level);
        if (words.isEmpty()) words = lv.words("A2");
        return pick(words, Progress.day(now), skip);
    }
}
