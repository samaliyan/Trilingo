package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * A grammar lesson as a row of short cards: the explanation (one or two paragraphs per card), questions in
 * between, the table, all examples (two or three per card), the lesson in short (when it has a summary) and a
 * last card with the result. Nothing of the lesson is left out: every paragraph, every table row and every
 * example is on a card (see the tests).
 * Pure Java.
 */
final class LessonCards {
    static final int EXPLAIN = 0, TABLE = 1, EXAMPLES = 2, QUESTION = 3, DONE = 4, SUMMARY = 5;
    /** "Guess, then see why": one question before the explanation, not scored (a lesson not done yet). */
    static final int GUESS = 6;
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
     * Whether the result card, shown with {@code answers} ('1', '0', '-' per question), keeps the result
     * ({@link GrammarProgress#finish}): the first time it is reached in a run, and again when questions were
     * answered after that (so the stars shown are the stars kept). A lesson done before that has no questions has
     * nothing to score: its review is not moved ({@code doneBefore}: done already, or a review).
     */
    static boolean shouldRecord(boolean finished, String finishedWith, String answers, int questions, boolean doneBefore) {
        if (questions == 0 && doneBefore) return false;
        if (!finished) return true;
        return finishedWith != null && !finishedWith.equals(answers);
    }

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

    /**
     * How many question cards a lesson gets: one for about every two cards of it, 4 to 8 (1.96: a long lesson had
     * one question, and one lucky tap was "3 stars"). Fewer when the lesson cannot make that many.
     */
    static int questionCount(Grammar.Lesson l, Lang explain) {
        int cards = plan(l, explain, 0).size() - (l.summary(explain).isEmpty() ? 0 : 1);   // the summary is extra
        return Math.max(4, Math.min(8, (cards + 1) / 2));
    }

    /** True when {@code right} of {@code of} questions finish a lesson: at least half (a lesson without any: yes). */
    static boolean passed(int right, int of) {
        return of <= 0 || right * 2 >= of;
    }

    /** Where the first question card is in {@code cards}, or -1. */
    static int firstQuestion(List<Card> cards) {
        for (int i = 0; cards != null && i < cards.size(); i++) if (cards.get(i).type == QUESTION) return i;
        return -1;
    }

    /**
     * The cards of a lesson, with {@code questions} question cards: the explanation, the first question,
     * the table, the examples with the other questions between them, the summary (when the lesson has one,
     * in any language) and the last card.
     */
    static List<Card> plan(Grammar.Lesson l, Lang explain, int questions) {
        return plan(l, explain, questions, false);
    }

    /** {@link #plan}, with a {@link #GUESS} card first when {@code guess}. */
    static List<Card> plan(Grammar.Lesson l, Lang explain, int questions, boolean guess) {
        List<Card> out = new ArrayList<>();
        if (guess) out.add(new Card(GUESS, Collections.emptyList()));
        java.util.ArrayDeque<List<Integer>> examples = new java.util.ArrayDeque<>(examples(l.examples.size()));
        List<List<Integer>> body = group(l.body(explain));
        int q = 0;
        for (int i = 0; i < body.size(); i++) {
            out.add(new Card(EXPLAIN, body.get(i)));
            // a long explanation (17 cards before the first question): examples and a question after every few cards of it
            if ((i + 1) % STRETCH != 0 || body.size() - i - 1 < 2) continue;
            if (examples.size() > 1) out.add(new Card(EXAMPLES, examples.poll()));
            if (q < questions - 1) out.add(question(q++));
        }
        if (q < questions) out.add(question(q++));
        if (!l.table.isEmpty()) out.add(new Card(TABLE, Collections.emptyList()));
        while (!examples.isEmpty()) {
            out.add(new Card(EXAMPLES, examples.poll()));
            if (!examples.isEmpty() && q < questions - 1) out.add(question(q++));
        }
        while (q < questions) out.add(question(q++));
        if (!l.summary(explain).isEmpty()) out.add(new Card(SUMMARY, Collections.emptyList()));
        out.add(new Card(DONE, Collections.emptyList()));
        return out;
    }

    /** Explanation cards one after another at most, when more follow. */
    static final int STRETCH = 3;

    /** The numbers of {@code n} examples by card: 5 are 3 + 2, 4 are 2 + 2 (no card with a single one when it can be avoided). */
    static List<List<Integer>> examples(int n) {
        List<List<Integer>> out = new ArrayList<>();
        List<Integer> ex = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ex.add(i);
            int left = n - i - 1;
            if (ex.size() == PER_CARD || left == 0 || ex.size() == 2 && left == 2) {
                out.add(ex);
                ex = new ArrayList<>();
            }
        }
        return out;
    }

    /**
     * A question between the cards of a long explanation is about an example seen by then, when there is one: the first
     * {@code own} of {@code questions} (the lesson's; the ones after them are left where they are) change places for it.
     * The cards of the English explanation decide, so that the order is the same in every explanation language.
     */
    static void seenFirst(List<Exercises.Question> questions, int own, Grammar.Lesson l) {
        List<Card> cards = plan(l, Lang.EN, questions.size());
        int lastExplain = -1;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).type == EXPLAIN) lastExplain = i;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < lastExplain; i++) {
            Card c = cards.get(i);
            if (c.type == EXAMPLES) for (int e : c.items) seen.add(Exercises.foldAnswer(l.examples.get(e)[0], true));
            if (c.type != QUESTION) continue;
            for (int k = c.items.get(0); k < own; k++) {
                if (Collections.disjoint(seen, Exercises.sentences(questions.get(k)))) continue;
                if (c.items.get(0) == 0 && questions.get(k).typed()) continue;        // the first one is one to tap
                Collections.swap(questions, c.items.get(0), k);
                break;
            }
        }
    }

    // ------------------------------------------------------------------ the seed of a run's questions

    /** A new seed for a run's questions, marked with the app's version: another version makes other questions of it. */
    static long seed(java.util.Random rnd, int version) {
        long s = rnd.nextLong() & ~1023L | version & 1023;
        return s == 0 ? 1024 : s;
    }

    /** Whether the questions of {@code seed} are the same now (made by this version of the app). */
    static boolean sameQuestions(long seed, int version) {
        return seed != 0 && (seed & 1023) == (version & 1023);
    }

    /**
     * Whether a run of a lesson gets the guess card: a lesson not done yet, started anew; a run continued from
     * where it was left only when it was planned with the guess card ({@code savedPlan}, see {@link #savedPlan};
     * null when no plan has as many cards as the progress kept, e.g. progress kept before the guess card existed
     * in another explanation language).
     */
    static boolean guessFirst(boolean done, boolean resume, List<Card> savedPlan) {
        if (done) return false;
        return !resume || savedPlan != null && !savedPlan.isEmpty() && savedPlan.get(0).type == GUESS;
    }

    /**
     * The cards a run continued later was planned with: {@code savedCards} cards ({@link GrammarProgress.State#cards})
     * with {@code questions} questions, in the explanation language {@code now} or, when it was changed since, in
     * another one; with the guess card or without it (progress kept before the guess card existed). In that order:
     * the language now first, with the guess before without. Null when no plan has that many cards. Its card
     * {@code pos} is the card the run was left at, so {@link #map} finds it in the cards planned now (one card
     * fewer when the guess card is not there now: no question is skipped).
     */
    static List<Card> savedPlan(Grammar.Lesson l, Lang now, int questions, int savedCards) {
        List<Lang> langs = new ArrayList<>();
        langs.add(now);
        for (Lang x : Grammar.EXPLAIN) if (x != now) langs.add(x);
        for (Lang x : langs)
            for (boolean guess : new boolean[]{true, false}) {
                List<Card> p = plan(l, x, questions, guess);
                if (p.size() == savedCards) return p;
            }
        return null;
    }

    /**
     * Whether {@code g} may be the guess card of a run whose scored questions are {@code scored}: a question to tap
     * with a right answer, and not one of those questions (the same {@link Exercises#key} or text): its answer
     * would be shown before it is scored.
     */
    static boolean guessable(Exercises.Question g, List<Exercises.Question> scored) {
        if (g == null || g.answer < 0 || g.answer >= g.options.size()) return false;
        if (scored != null) for (Exercises.Question q : scored)
            if (q != null && (Exercises.key(q).equals(Exercises.key(g)) || q.text().equals(g.text()))) return false;
        return true;
    }

    /** Where the first explanation card is in {@code cards} (it shows the lesson's title), or -1. */
    static int firstExplain(List<Card> cards) {
        for (int i = 0; cards != null && i < cards.size(); i++) if (cards.get(i).type == EXPLAIN) return i;
        return -1;
    }

    /** Where the summary card is in {@code cards}, or -1. */
    static int summaryAt(List<Card> cards) {
        for (int i = 0; cards != null && i < cards.size(); i++) if (cards.get(i).type == SUMMARY) return i;
        return -1;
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

    /**
     * The card in {@code to} that matches card {@code pos} of {@code from} (the cards planned again for another
     * explanation language): the same question, the table, the examples card with the same first example, the
     * last card; an explanation card goes to the explanation card at about the same place.
     */
    static int map(List<Card> from, int pos, List<Card> to) {
        if (to.isEmpty()) return 0;
        if (from == null || pos < 0 || pos >= from.size()) return Math.max(0, Math.min(pos, to.size() - 1));
        Card c = from.get(pos);
        if (c.type == EXPLAIN) {
            int at = 0, n = 0;
            for (int i = 0; i < from.size(); i++) if (from.get(i).type == EXPLAIN) {
                if (i < pos) at++;
                n++;
            }
            List<Integer> explain = new ArrayList<>();
            for (int i = 0; i < to.size(); i++) if (to.get(i).type == EXPLAIN) explain.add(i);
            if (explain.isEmpty()) return 0;
            return explain.get(Math.min(explain.size() - 1, at * explain.size() / Math.max(1, n)));
        }
        for (int i = 0; i < to.size(); i++) {
            Card d = to.get(i);
            if (d.type != c.type) continue;
            if (c.type == EXAMPLES ? !c.items.isEmpty() && d.items.contains(c.items.get(0)) : d.items.equals(c.items)) return i;
        }
        return Math.max(0, Math.min(pos, to.size() - 1));
    }

    /**
     * Column widths of a table that is wider than {@code room}: {@code natural} is each column's width on one
     * line, {@code word} its longest word. When all fit they share the room; otherwise the first column (which
     * stays in place while the others scroll sideways) takes at most about 45% of the room, its cells wrapping
     * (never narrower than its longest word, up to 60% of the room), and every other column keeps its natural
     * width. So there is always room left for the scrolling columns.
     */
    static int[] tableWidths(int[] natural, int[] word, int room) {
        int n = natural.length;
        int[] w = natural.clone();
        int total = 0;
        for (int x : natural) total += x;
        if (total <= room) {
            if (n > 0) for (int c = 0; c < n; c++) w[c] += (room - total) / n;     // fill the card
            return w;
        }
        if (n > 1) {
            int cap = room * 45 / 100;
            if (natural[0] > cap) w[0] = Math.min(natural[0], Math.max(cap, Math.min(word[0], room * 60 / 100)));
        }
        return w;
    }

    // ------------------------------------------------------------------ wrong answers

    /** A wrong answer to a lesson's question: the lesson, what was asked, what was given, what is right. */
    static final class Mistake {
        final String lessonId, question, given, correct;

        Mistake(String lessonId, String question, String given, String correct) {
            this.lessonId = lessonId;
            this.question = question == null ? "" : question;
            this.given = given == null ? "" : given;
            this.correct = correct == null ? "" : correct;
        }
    }

    /**
     * Told about every wrong answer on a lesson's question cards and in lesson practice (to be set by whoever
     * keeps the mistakes, e.g. GrammarProgress); null: nobody listens.
     */
    static volatile java.util.function.Consumer<Mistake> onMistake;

    /**
     * The mistake of answering {@code given} to {@code q}: the question as one text ({@link Exercises.Question#text},
     * the same as in the daily review) and the right answer (the right sentence for word order).
     */
    static Mistake mistakeOf(Exercises.Question q, String lessonId, String given) {
        String asked = q.text();
        return new Mistake(q.lessonId != null ? q.lessonId : lessonId, asked, given, q.right());
    }

    /** Tells {@link #onMistake} (when set) about a wrong answer; a listener that fails does not stop the lesson. */
    static void mistake(Exercises.Question q, String lessonId, String given) {
        java.util.function.Consumer<Mistake> c = onMistake;
        if (c == null || q == null) return;
        try {
            c.accept(mistakeOf(q, lessonId, given));
        } catch (RuntimeException ignored) {
            // the lesson goes on
        }
    }

    // ------------------------------------------------------------------ the moving prefix (separable verbs)

    /** True for a German lesson about separable verbs ("separable" / "trennbar" in its id or tags, not "inseparable"). */
    static boolean separable(Grammar.Lesson l) {
        if (l == null || l.lang != Lang.DE) return false;
        List<String> names = new ArrayList<>(l.tags);
        names.add(l.id);
        for (String n : names) {
            String s = n == null ? "" : n.toLowerCase(java.util.Locale.ROOT);
            if (s.contains("insep") || s.contains("untrennbar")) continue;
            if (s.contains("separable") || s.contains("trennbar") || s.contains("sep-verb")) return true;
        }
        return false;
    }

    /**
     * In a marked sentence like "Ich *sehe* jeden Abend *fern*.": {verb start, verb end, prefix start, prefix end}
     * in the sentence without the marks, when it has at least two marked parts, the last is one word that ends
     * right before the closing punctuation, and other words stand between the first and the last. Else null.
     */
    static int[] movingSpan(String marked) {
        if (marked == null) return null;
        List<int[]> m = Grammar.marks(marked);
        if (m.size() < 2) return null;
        String plain = Grammar.stripMarks(marked);
        int[] verb = m.get(0), pre = m.get(m.size() - 1);
        String tail = plain.substring(pre[1]);
        if (tail.isEmpty() || !tail.matches("[.!?…]+")) return null;
        String word = plain.substring(pre[0], pre[1]);
        if (!word.matches("\\p{L}+")) return null;
        if (pre[0] == 0 || plain.charAt(pre[0] - 1) != ' ') return null;
        if (verb[1] >= pre[0] || plain.substring(verb[1], pre[0]).trim().isEmpty()) return null;
        return new int[]{verb[0], verb[1], pre[0], pre[1]};
    }

    /** {@link #movingSpan} of the lesson's first example (the one on its first card), for a separable-verb lesson only. */
    static int[] keyMovingSpan(Grammar.Lesson l) {
        if (!separable(l) || l.marked.isEmpty()) return null;
        return movingSpan(l.marked.get(0));
    }

    /**
     * The still picture of the move, its first line: the sentence with the prefix right after the verb, where it
     * "belongs" before it moves ("Ich sehe fern jeden Abend." for "Ich *sehe* jeden Abend *fern*."). Null when
     * nothing moves ({@link #movingSpan}).
     */
    static String prefixAfterVerb(String marked) {
        int[] sp = movingSpan(marked);
        if (sp == null) return null;
        String plain = Grammar.stripMarks(marked);
        return plain.substring(0, sp[1]) + " " + plain.substring(sp[2], sp[3])
                + plain.substring(sp[1], sp[2] - 1) + plain.substring(sp[3]);
    }

    /** In {@link #prefixAfterVerb}: {verb start, verb end, prefix start, prefix end}. Null when nothing moves. */
    static int[] prefixAfterVerbSpan(String marked) {
        int[] sp = movingSpan(marked);
        if (sp == null) return null;
        int at = sp[1] + 1;
        return new int[]{sp[0], sp[1], at, at + sp[3] - sp[2]};
    }

    /**
     * The still picture in words, for a screen reader and when nothing can move:
     * "Ich sehe fern jeden Abend. → Ich sehe jeden Abend fern." Null when nothing moves.
     */
    static String stillPicture(String marked) {
        String before = prefixAfterVerb(marked);
        return before == null ? null : before + " → " + Grammar.stripMarks(marked);
    }

    /**
     * The infinitive of the separable verb in a marked sentence, split in prefix and verb ("fern", "sehen"):
     * the lesson's table (first column) or "words" entry that is the prefix and the verb of the sentence's
     * first marked part (sehe → sehen). Null when there is none.
     */
    static String[] splitInfinitive(Grammar.Lesson l, String marked) {
        int[] sp = movingSpan(marked);
        if (l == null || sp == null) return null;
        String plain = Grammar.stripMarks(marked);
        java.util.Locale de = java.util.Locale.GERMAN;
        String pre = plain.substring(sp[2], sp[3]).toLowerCase(de);
        String lemma = GermanVerbs.lemma(plain.substring(sp[0], sp[1]));
        List<String> candidates = new ArrayList<>();
        for (String[] row : l.table) if (row.length > 0) candidates.add(row[0]);
        candidates.addAll(l.words);
        for (String c : candidates) {
            String w = c == null ? "" : c.trim().toLowerCase(de);
            if (!w.startsWith(pre) || w.length() < pre.length() + 3) continue;
            String rest = w.substring(pre.length());
            if (GermanVerbs.isInfinitive(w) && rest.equals(lemma)) return new String[]{pre, rest};
        }
        return null;
    }

    /** Stars for a result: 3 all right, 2 at least half, 1 otherwise; 0 when there was nothing to answer. */
    static int stars(int right, int of) {
        if (of <= 0 || right <= 0) return 0;        // none right: no star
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
     * Fills a lesson's questions up to {@code n} with "which is the translation?": first of examples no question has yet,
     * then of any.
     */
    static void fill(List<Exercises.Question> questions, Grammar.Lesson l, int n, Random rnd) {
        java.util.Set<String> asked = new java.util.HashSet<>();
        for (Exercises.Question q : questions) asked.addAll(Exercises.sentences(q));
        List<Integer> order = new ArrayList<>(), again = new ArrayList<>();
        for (int i = 0; i < l.examples.size(); i++) order.add(i);
        Collections.shuffle(order, rnd);
        for (int i : order) if (asked.contains(Exercises.foldAnswer(l.examples.get(i)[0], true))) again.add(i);
        order.removeAll(again);
        order.addAll(again);
        for (int i : order) {
            if (questions.size() >= n) return;
            Exercises.Question q = translation(l, i, rnd);
            if (q != null) questions.add(q);
        }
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
        Collections.shuffle(others, rnd);
        List<String> options = new ArrayList<>();
        options.add(l.examples.get(i)[1]);
        // two other examples may share a translation: each wrong answer once (two equal buttons look like a bug)
        for (int k : others) {
            if (options.size() >= 3) break;
            if (!options.contains(l.examples.get(k)[1])) options.add(l.examples.get(k)[1]);
        }
        if (options.size() < 3) return null;
        Collections.shuffle(options, rnd);
        return new Exercises.Question(l.examples.get(i)[0], "", options, options.indexOf(l.examples.get(i)[1]),
                l.examples.get(i)[1], l.id);
    }
}
