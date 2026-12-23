package io.github.samaliyan.trilingo;

import java.util.Map;
import java.util.TreeMap;

/**
 * The best result of each part of each set of the exam practice, as one short text setting that goes into the backup with
 * the others: {@code 1/H=12/15;1/S=1/1;1/X=28/35}. The parts are {@link Exam#AREAS} and {@link #WHOLE}, the exam mode;
 * speaking has no points (1/1: gone through). A restore keeps the better one of each. Pure Java.
 */
final class ExamResults {
    /** All parts in one go: exam mode. */
    static final String WHOLE = "X";
    static final int MAX = 200;
    private final Map<String, int[]> best = new TreeMap<>();

    private ExamResults() {
    }

    /** The results in {@code text}; a damaged entry is skipped. */
    static ExamResults read(String text) {
        ExamResults r = new ExamResults();
        if (text == null) return r;
        for (String e : text.split(";")) {
            if (!e.matches("[1-9]\\d{0,2}/[HLWSX]=\\d{1,3}/[1-9]\\d{0,2}")) continue;
            int eq = e.indexOf('='), of = e.lastIndexOf('/');
            r.offer(e.substring(0, eq), Integer.parseInt(e.substring(eq + 1, of)), Integer.parseInt(e.substring(of + 1)));
        }
        return r;
    }

    String write() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, int[]> e : best.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey()).append('=').append(e.getValue()[0]).append('/').append(e.getValue()[1]);
        }
        return b.toString();
    }

    /** The best result {right, all}, or null when the part was never finished. */
    int[] get(int set, String part) {
        int[] v = best.get(set + "/" + part);
        return v == null ? null : v.clone();
    }

    /** Keeps a result when it is better (or the first); true when it was kept. */
    boolean offer(int set, String part, int right, int all) {
        return offer(set + "/" + part, right, all);
    }

    private boolean offer(String key, int right, int all) {
        if (all < 1 || right < 0 || right > all) return false;
        int[] v = best.get(key);
        // of two equal shares the one with more questions
        if (v == null ? best.size() >= MAX : (long) right * v[1] < (long) v[0] * all || (long) right * v[1] == (long) v[0] * all && all <= v[1]) return false;
        best.put(key, new int[]{right, all});
        return true;
    }

    /** These results with {@code other}'s: the better of each. */
    ExamResults merge(ExamResults other) {
        ExamResults r = new ExamResults();
        r.best.putAll(best);
        for (Map.Entry<String, int[]> e : other.best.entrySet()) r.offer(e.getKey(), e.getValue()[0], e.getValue()[1]);
        return r;
    }
}
