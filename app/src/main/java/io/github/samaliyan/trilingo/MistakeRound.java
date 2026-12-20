package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * "My mistakes" practises a grammar mistake twice: the question that went wrong, then a new sentence of the
 * same lesson (the same rule), so the rule is learned and not only the one sentence remembered. A mistake
 * leaves the list only when a new sentence of its rule is also answered right: the kept question alone,
 * however often it is right, keeps it on the list (marked "right once"). Pure Java.
 */
final class MistakeRound {
    private MistakeRound() {
    }

    /** What an answer does to the mistake: nothing, one right answer towards leaving the list, or wrong. */
    static final int NOTHING = 0, RIGHT = 1, WRONG = 2;

    /**
     * What an answer counts for ({@link GrammarProgress#practiced}): {@code fresh} is a new sentence of the
     * mistake's rule; {@code rightSoFar} the mistake's right answers before; {@code needed} the right answers
     * that take it off the list. The kept question right counts until one short of leaving; a new sentence right
     * counts only once the kept question was right (so it is the answer that takes the mistake off). A mistake
     * with no new sentence to ask ({@code freshExists} false: its lesson has none) counts as before: each
     * right answer of the kept question.
     */
    static int effect(boolean fresh, boolean ok, int rightSoFar, int needed, boolean freshExists) {
        if (!ok) return WRONG;
        if (!freshExists) return RIGHT;
        boolean leaves = rightSoFar + 1 >= needed;
        if (!fresh) return leaves ? NOTHING : RIGHT;
        return leaves ? RIGHT : NOTHING;
    }

    /**
     * The questions of a practice, as {mistake, fresh (1) or kept (0)}: each mistake's kept question, then a new
     * sentence of its rule when it has one ({@code hasFresh}); until {@code max} questions (a mistake's two are
     * never cut apart, unless it is the first; a mistake whose two do not fit is passed over, and a later one with
     * a single question may still fit).
     */
    static List<int[]> plan(boolean[] hasFresh, int max) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < hasFresh.length; i++) {
            int size = hasFresh[i] ? 2 : 1;
            if (!out.isEmpty() && out.size() + size > max) continue;
            out.add(new int[]{i, 0});
            if (hasFresh[i] && out.size() < Math.max(max, 2)) out.add(new int[]{i, 1});
        }
        return out;
    }

    /**
     * A practice kept over a rotation, made again: {@code wanted} says which questions were a new sentence,
     * {@code made} which of those could be made again. A new sentence that could not be made is left out (the
     * kept question is not asked twice). Returns the places kept, in order, and as its last element where the
     * practice goes on ({@code at} moved back by the questions left out before it).
     */
    static int[] restored(boolean[] wanted, boolean[] made, int at) {
        int n = wanted.length, kept = 0, newAt = at;
        int[] tmp = new int[n];
        for (int i = 0; i < n; i++) {
            if (wanted[i] && (i >= made.length || !made[i])) {
                if (i < at) newAt--;
                continue;
            }
            tmp[kept++] = i;
        }
        int[] out = new int[kept + 1];
        System.arraycopy(tmp, 0, out, 0, kept);
        out[kept] = Math.max(0, newAt);
        return out;
    }

    /**
     * A new question of the lesson {@code l} (another sentence of the same rule) that is not {@code kept} (the
     * mistake's own question) and can be tapped (a choice, der / die / das or the words in order): the screen
     * has no typing for it. Null when the lesson has none.
     */
    static Exercises.Question fresh(Exercises ex, Grammar.Lesson l, String kept) {
        if (ex == null || l == null) return null;
        List<Exercises.Question> qs;
        try {
            qs = ex.practice(l, 4);
        } catch (RuntimeException e) {
            return null;                             // a lesson the questions cannot be made of: the kept one only
        }
        String k = kept == null ? "" : kept.trim();
        for (Exercises.Question q : qs) {
            if (q.typed() || q.audio() || q.options.isEmpty()) continue;
            if (q.text().trim().equals(k) || Text.clean(q.right()).isEmpty()) continue;
            return q;
        }
        return null;
    }
}
