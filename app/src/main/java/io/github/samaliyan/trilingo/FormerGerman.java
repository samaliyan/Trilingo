package io.github.samaliyan.trilingo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Until 2.08 English was translated into German for who has the explanations in English, and a phrase or a word saved
 * from a story kept that German on its card. This finds the Persian the app has for the same sentence. Only where the
 * card has the app's own sentence with the app's own German, letter for letter: a text the learner wrote is never
 * touched. Pure Java (tested); used by {@link Backfill#formerGerman}.
 */
final class FormerGerman {
    private final Map<String, String> persian = new HashMap<>();

    FormerGerman(List<Stories.Story> english, List<Phrases.Situation> phrases) {
        for (Stories.Story s : english) for (Stories.Line l : s.lines) add(l);
        for (Stories.Line l : Phrases.lines(phrases, Lang.EN)) add(l);
    }

    private void add(Stories.Line l) {
        if (!l.other.isEmpty() && !l.fa.isEmpty()) persian.putIfAbsent(key(l.text, l.other), l.fa);
    }

    private static String key(String english, String german) {
        return Text.clean(english) + "\n" + Text.clean(german);
    }

    /** The app's Persian for its own sentence {@code english} with its own translation {@code german}; else null. */
    String of(String english, String german) {
        return persian.get(key(english, german));
    }

    /** Puts the Persian on the cards that still have the German, and saves; how many cards it was. */
    int apply(Notebook nb) {
        return nb.retranslate(Lang.EN, this::of);
    }

    /**
     * What there is to look at: 0 when no English card has a sentence translated into another language than Persian,
     * else a number for exactly these texts. The same as after the last look: nothing new, the stories need not be read.
     */
    static int open(Notebook nb) {
        int[] sum = {0, 0};
        nb.retranslate(Lang.EN, (text, now) -> {
            if (!Text.hasPersian(now)) {
                sum[0]++;
                sum[1] += text.hashCode() * 31 + now.hashCode();       // cheap: at every start, on the main thread
            }
            return null;
        });
        return sum[0] == 0 ? 0 : sum[1] == 0 ? 1 : sum[1];
    }

    /** Nothing to compare with (the files could not be read): nothing is known about the cards then. */
    boolean isEmpty() {
        return persian.isEmpty();
    }
}
