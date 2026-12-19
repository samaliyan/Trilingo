package io.github.samaliyan.trilingo;

import java.util.Map;
import java.util.TreeMap;

/**
 * The best score of each conversation, role and language a learner played (0 to 100), kept as one short text
 * setting so that it goes into the backup with the other settings: {@code id/A/de=87;id/B/en=62}. A restore
 * keeps the better score of each. Pure Java.
 */
final class DialogueBest {
    /** Scores remembered at most: a damaged or made-up setting cannot grow without end. */
    static final int MAX = 500;
    private final Map<String, Integer> best = new TreeMap<>();

    private DialogueBest() {
    }

    static String key(String id, String role, Lang l) {
        return id + "/" + role + "/" + l.code;
    }

    /** The scores in {@code text}; a damaged entry is skipped. */
    static DialogueBest read(String text) {
        DialogueBest d = new DialogueBest();
        if (text == null) return d;
        for (String e : text.split(";")) {
            int eq = e.lastIndexOf('=');
            if (eq <= 0 || d.best.size() >= MAX) continue;
            String k = e.substring(0, eq);
            if (!k.matches("[a-z0-9_-]+/[AB]/[a-z]{2}")) continue;
            try {
                int v = Integer.parseInt(e.substring(eq + 1));
                if (v >= 0 && v <= 100) d.best.merge(k, v, Math::max);
            } catch (NumberFormatException ignored) {
                // skipped
            }
        }
        return d;
    }

    String write() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : best.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return b.toString();
    }

    /** The best score, or -1 when not played (or never judged). */
    int get(String id, String role, Lang l) {
        Integer v = best.get(key(id, role, l));
        return v == null ? -1 : v;
    }

    /** Keeps {@code score} when it is better; true when it is a new best. */
    boolean offer(String id, String role, Lang l, int score) {
        if (score < 0 || score > 100) return false;
        String k = key(id, role, l);
        Integer v = best.get(k);
        if (v != null && v >= score) return false;
        if (v == null && best.size() >= MAX) return false;
        best.put(k, score);
        return true;
    }

    /** These scores with {@code other}'s: the better of each. */
    DialogueBest merge(DialogueBest other) {
        DialogueBest d = new DialogueBest();
        d.best.putAll(best);
        for (Map.Entry<String, Integer> e : other.best.entrySet()) {
            if (d.best.size() >= MAX && !d.best.containsKey(e.getKey())) continue;
            d.best.merge(e.getKey(), e.getValue(), Math::max);
        }
        return d;
    }
}
