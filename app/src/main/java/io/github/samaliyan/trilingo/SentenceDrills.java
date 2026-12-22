package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Two drills on whole sentences (of the graded stories and the situation phrases): put the words of a sentence
 * in order (German puts the verb second or at the end, which Persian does not), and hear a sentence and choose
 * what it means. Pure Java.
 */
final class SentenceDrills {
    private SentenceDrills() {
    }

    /** The pieces of a sentence to put in order: its words, the end mark (. ! ?) and commas left out. */
    static List<String> pieces(String sentence) {
        return Stories.words(sentence);
    }

    /**
     * The pieces in a new order, never the sentence's own (when the words are not all the same); the same
     * {@code seed} gives the same order (a screen turned keeps its question).
     */
    static List<String> shuffled(String sentence, long seed) {
        return shuffled(sentence, seed, Collections.<List<String>>emptyList());
    }

    /** As {@link #shuffled(String, long)}, and none of the other right orders ({@link WordOrders}) either. */
    static List<String> shuffled(String sentence, long seed, List<List<String>> also) {
        List<String> p = new ArrayList<>(pieces(sentence));
        Random r = new Random(seed);
        // never an order that already counts as right (capitals do not count there either: "Das ist das")
        for (int i = 0; i < 20; i++) {
            Collections.shuffle(p, r);
            if (!inOrder(p, sentence) && !WordOrders.among(p, also)) return p;
        }
        Collections.reverse(p);
        return p;
    }

    /**
     * Whether the words were put in the sentence's order (other right orders: {@link WordOrders}). Capitals do not count (the first word of a sentence
     * is no clue to give away), nor punctuation.
     */
    static boolean inOrder(List<String> chosen, String sentence) {
        return key(String.join(" ", chosen)).equals(key(String.join(" ", pieces(sentence))));
    }

    private static String key(String s) {
        return s.toLowerCase(Locale.ROOT).trim();
    }

    /** A listening question: a sentence and four meanings to choose from. */
    static final class Choice {
        final Stories.Line line;
        final List<String> options;
        final int answer;

        Choice(Stories.Line line, List<String> options, int answer) {
            this.line = line;
            this.options = Collections.unmodifiableList(options);
            this.answer = answer;
        }
    }

    /**
     * A question on {@code pool.get(index)}: its meaning in {@code explain} and three other sentences' meanings
     * (of a length close to it, so the length gives nothing away; never the same meaning twice); null when the
     * pool has too few other meanings.
     */
    static Choice listening(List<Stories.Line> pool, int index, Lang explain, long seed) {
        if (index < 0 || index >= pool.size()) return null;
        Stories.Line line = pool.get(index);
        String right = line.meaning(explain);
        List<String> others = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Stories.Line l : pool) {
            String m = l.meaning(explain);
            if (l == line || key(m).equals(key(right)) || seen.contains(key(m))) continue;
            seen.add(key(m));
            others.add(m);
        }
        if (others.size() < 3) return null;
        Random r = new Random(seed);
        Collections.shuffle(others, r);
        // the three closest in length (after the shuffle, so equal ones come in any order)
        int len = right.length();
        others.sort((a, b) -> Integer.compare(Math.abs(a.length() - len), Math.abs(b.length() - len)));
        List<String> options = new ArrayList<>(others.subList(0, 3));
        int at = r.nextInt(4);
        options.add(at, right);
        return new Choice(line, options, at);
    }

    /** {@code n} different indices of the pool in a random order (all of them when it is smaller). */
    static List<Integer> round(int poolSize, int n, long seed) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < poolSize; i++) all.add(i);
        Collections.shuffle(all, new Random(seed));
        return new ArrayList<>(all.subList(0, Math.min(n, all.size())));
    }
}
