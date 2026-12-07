package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * A grammar lesson as a row of short cards: the explanation (one or two paragraphs per card), questions in
 * between, the table, all examples (two or three per card) and a last card with the result. Nothing of the
 * lesson is left out: every paragraph, every table row and every example is on a card (see the tests).
 * Pure Java.
 */
final class LessonCards {
    static final int EXPLAIN = 0, TABLE = 1, EXAMPLES = 2, QUESTION = 3, DONE = 4;
    /** About how much explanation text fits on one card without scrolling (characters). */
    static final int BUDGET = 340;
    /** Examples on one card. */
    static final int PER_CARD = 3;

    static final class Card {
        final int type;
        /** EXPLAIN: paragraph numbers; EXAMPLES: example numbers; QUESTION: the question's number. */
        final List<Integer> items;

        Card(int type, List<Integer> items) {
            this.type = type;
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
        }
    }

    private LessonCards() { }

    /**
     * The paragraphs grouped for the cards, in order: one or two paragraphs per card (more short bullets),
     * a paragraph that ends with ":" stays with what follows it. Every paragraph is in exactly one group.
     */
    static List<List<Integer>> group(List<String> paras) {
        List<List<Integer>> out = new ArrayList<>();
        List<Integer> cur = new ArrayList<>();
        int len = 0, plain = 0;
        for (int i = 0; i < paras.size(); i++) {
            String p = paras.get(i);
            boolean bullet = p.startsWith("•");
            boolean leadIn = !cur.isEmpty() && paras.get(cur.get(cur.size() - 1)).trim().endsWith(":");
            boolean fits = len + p.length() <= BUDGET && plain + (bullet ? 0 : 1) <= 2 && cur.size() < 4;
            if (!cur.isEmpty() && !leadIn && !fits) {
                out.add(cur);
                cur = new ArrayList<>();
                len = 0;
                plain = 0;
            }
            cur.add(i);
            len += p.length();
            if (!bullet) plain++;
        }
        if (!cur.isEmpty()) out.add(cur);
        return out;
    }

    /** Cards a lesson should have at most (more when its explanation is long: nothing is left out). */
    static final int MOST = 8;

    /** How many question cards a lesson gets: 1 to 3, so that it has about {@link #MOST} cards. */
    static int questionCount(Grammar.Lesson l, Lang explain) {
        return Math.max(1, Math.min(3, MOST - plan(l, explain, 0).size()));
    }

    /**
     * The cards of a lesson, with {@code questions} question cards: the explanation, the first question,
     * the table, the examples with the other questions between them, and the last card.
     */
    static List<Card> plan(Grammar.Lesson l, Lang explain, int questions) {
        List<Card> out = new ArrayList<>();
        for (List<Integer> g : group(l.body(explain))) out.add(new Card(EXPLAIN, g));
        int q = 0;
        if (q < questions) out.add(question(q++));
        if (!l.table.isEmpty()) out.add(new Card(TABLE, Collections.emptyList()));
        List<Integer> ex = new ArrayList<>();
        int n = l.examples.size();
        for (int i = 0; i < n; i++) {
            ex.add(i);
            // 5 examples: 3 + 2; 4: 2 + 2 (no card with a single example when it can be avoided)
            int left = n - i - 1;
            if (ex.size() == PER_CARD || left == 0 || ex.size() == 2 && left == 2) {
                out.add(new Card(EXAMPLES, ex));
                ex = new ArrayList<>();
                if (left > 0 && q < questions - 1) out.add(question(q++));
            }
        }
        while (q < questions) out.add(question(q++));
        out.add(new Card(DONE, Collections.emptyList()));
        return out;
    }

    /** The cards of a review: the questions again, then the last card. */
    static List<Card> review(int questions) {
        List<Card> out = new ArrayList<>();
        for (int q = 0; q < questions; q++) out.add(question(q));
        out.add(new Card(DONE, Collections.emptyList()));
        return out;
    }

    private static Card question(int n) {
        return new Card(QUESTION, Collections.singletonList(n));
    }

    /** Stars for a result: 3 all right, 2 at least half, 1 otherwise; 0 when there was nothing to answer. */
    static int stars(int right, int of) {
        if (of <= 0 || right < 0) return 0;
        if (right >= of) return 3;
        return right * 2 >= of ? 2 : 1;
    }

    /** "★★☆" */
    static String starText(int stars) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 3; i++) b.append(i < stars ? '★' : '☆');
        return b.toString();
    }

    /**
     * "Which is the translation?" for example {@code i}: the example sentence, and its Persian translation
     * among those of two other examples. Null when the lesson has fewer than three examples.
     */
    static Exercises.Question translation(Grammar.Lesson l, int i, Random rnd) {
        if (l.examples.size() < 3 || i < 0 || i >= l.examples.size()) return null;
        List<Integer> others = new ArrayList<>();
        for (int k = 0; k < l.examples.size(); k++)
            if (k != i && !l.examples.get(k)[1].equals(l.examples.get(i)[1])) others.add(k);
        if (others.size() < 2) return null;
        Collections.shuffle(others, rnd);
        List<String> options = new ArrayList<>();
        options.add(l.examples.get(i)[1]);
        options.add(l.examples.get(others.get(0))[1]);
        options.add(l.examples.get(others.get(1))[1]);
        Collections.shuffle(options, rnd);
        return new Exercises.Question(l.examples.get(i)[0], "", options, options.indexOf(l.examples.get(i)[1]),
                l.examples.get(i)[1], l.id);
    }
}
