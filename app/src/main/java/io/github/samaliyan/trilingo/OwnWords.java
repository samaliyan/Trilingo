package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

/**
 * Practice sentences with the learner's own words: which sentences of a pool contain one of the words the
 * learner saved (or has due), and a round that takes about half its sentences from those, so that a saved word
 * is met again in a whole sentence. A word of the sentence counts as the saved word in any of its forms: the
 * same word, one of its base forms (given by the caller, e.g. {@link Resolver#bases}), or the word without a
 * common ending (gehst → geh(en), Kinder → Kind). Pure Java: the words are copied on the screen's thread and
 * matched on another.
 */
final class OwnWords {
    private OwnWords() {
    }

    /** Articles and the like a saved word may start with ("der Tisch", "to go", "sich freuen"). */
    private static final Set<String> LEADING = new HashSet<>(java.util.Arrays.asList(
            "der", "die", "das", "ein", "eine", "sich", "the", "a", "an", "to"));

    /** Words too short or too common to make a sentence "one with your word". */
    private static final int MIN_LENGTH = 3;

    /**
     * The learner's words as lower-case single words, ready to match: "der Tisch" → tisch, "sich freuen" →
     * freuen, "to go" → go. Longer phrases (more than one word after the article) and short words are left out.
     */
    static Set<String> of(Collection<String> words) {
        Set<String> out = new HashSet<>();
        if (words == null) return out;
        for (String w : words) {
            if (w == null) continue;
            String[] p = Text.clean(w).toLowerCase(Locale.ROOT).replaceAll("[.,!?;:]", "").split(" ");
            int i = 0;
            while (i < p.length - 1 && LEADING.contains(p[i])) i++;
            if (p.length - i != 1) continue;
            String one = p[i];
            if (one.length() >= MIN_LENGTH) out.add(one);
        }
        return out;
    }

    /** Endings a word of the sentence may have that its saved form lacks. */
    private static final String[] ENDINGS = {"est", "ern", "en", "er", "es", "st", "et", "e", "n", "s", "t"};

    /**
     * Whether a word of the sentence is one of {@code own}: the same word, a base form {@code bases} gives
     * (may be null), or the word without a common ending matching a saved word or a saved verb's stem
     * (gehst → gehen).
     */
    static boolean isOwn(String word, Set<String> own, Function<String, List<String>> bases) {
        if (word == null || own == null || own.isEmpty()) return false;
        String w = word.toLowerCase(Locale.ROOT);
        if (w.length() < MIN_LENGTH) return false;
        if (own.contains(w)) return true;
        for (String e : ENDINGS) {
            if (!w.endsWith(e) || w.length() - e.length() < MIN_LENGTH) continue;
            String stem = w.substring(0, w.length() - e.length());
            if (own.contains(stem) || own.contains(stem + "en") || own.contains(stem + "n")) return true;
        }
        if (bases != null) {
            List<String> b;
            try {
                b = bases.apply(word);
            } catch (RuntimeException ex) {
                b = null;                                // a word the lists cannot take: only the forms above
            }
            if (b != null) for (String x : b) if (x != null && own.contains(x.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    /** Whether the sentence has one of the learner's words. */
    static boolean contains(String sentence, Set<String> own, Function<String, List<String>> bases) {
        if (sentence == null || own == null || own.isEmpty()) return false;
        for (String w : Stories.words(sentence)) if (isOwn(w, own, bases)) return true;
        return false;
    }

    /** The places of the sentences that have one of the learner's words. */
    static Set<Integer> matching(List<String> sentences, Set<String> own, Function<String, List<String>> bases) {
        Set<Integer> out = new HashSet<>();
        if (sentences == null || own == null || own.isEmpty()) return out;
        for (int i = 0; i < sentences.size(); i++) if (contains(sentences.get(i), own, bases)) out.add(i);
        return out;
    }

    /**
     * {@code n} different places of a pool of {@code poolSize}, in a random order (the same {@code seed} gives
     * the same round): about half (rounded up) of them from {@code preferred} when it has enough, the rest from
     * the other sentences; when one kind runs short, the other fills up. With nothing preferred it is any
     * {@code n} places, as {@link SentenceDrills#round} gives.
     */
    static List<Integer> round(int poolSize, int n, long seed, Set<Integer> preferred) {
        if (preferred == null || preferred.isEmpty()) return SentenceDrills.round(poolSize, n, seed);
        Random r = new Random(seed);
        List<Integer> mine = new ArrayList<>(), rest = new ArrayList<>();
        for (int i = 0; i < poolSize; i++) (preferred.contains(i) ? mine : rest).add(i);
        Collections.shuffle(mine, r);
        Collections.shuffle(rest, r);
        int want = Math.min(n, poolSize);
        int fromMine = Math.min(mine.size(), (want + 1) / 2);
        int fromRest = Math.min(rest.size(), want - fromMine);
        fromMine = Math.min(mine.size(), want - fromRest);          // too few others: more of the learner's own
        List<Integer> out = new ArrayList<>(mine.subList(0, fromMine));
        out.addAll(rest.subList(0, fromRest));
        Collections.shuffle(out, r);
        return out;
    }
}
