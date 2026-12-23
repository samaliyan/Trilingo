package io.github.samaliyan.trilingo;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A round's questions as a screen's saved state keeps them, so that the same round goes on after the app was closed in
 * the background. Only plain texts and lists inside. Pure Java.
 */
final class KeptQuestions {
    private KeptQuestions() { }

    static ArrayList<Serializable[]> pack(List<Exercises.Question> questions) {
        ArrayList<Serializable[]> out = new ArrayList<>();
        for (Exercises.Question q : questions) {
            ArrayList<String> why = new ArrayList<>();              // language code, text, language code, text …
            for (Map.Entry<Lang, String> e : q.why.entrySet()) {
                why.add(e.getKey().code);
                why.add(e.getValue());
            }
            out.add(new Serializable[]{q.type, q.prompt, q.hint, new ArrayList<>(q.options), q.answer, q.explain, q.lessonId,
                    q.sentence, q.target, new ArrayList<>(q.reasons), why, q.rule});
        }
        return out;
    }

    /** The questions of {@link #pack}, or null when {@code kept} is not that. */
    @SuppressWarnings("unchecked")
    static List<Exercises.Question> unpack(Object kept) {
        if (!(kept instanceof List)) return null;
        List<Exercises.Question> out = new ArrayList<>();
        try {
            for (Object o : (List<Object>) kept) {
                Object[] k = (Object[]) o;
                Exercises.Question q = new Exercises.Question((Integer) k[0], (String) k[1], (String) k[2], (List<String>) k[3],
                        (Integer) k[4], (String) k[5], (String) k[6], (String) k[7], (String) k[8]);
                q.reasons = (List<String>) k[9];
                List<String> why = (List<String>) k[10];
                Map<Lang, String> texts = new java.util.EnumMap<>(Lang.class);
                for (int i = 0; i + 1 < why.size(); i += 2) {
                    Lang l = Lang.of(why.get(i));
                    if (l != null) texts.put(l, why.get(i + 1));
                }
                q.why = texts;
                q.rule = (String) k[11];
                out.add(q);
            }
        } catch (ClassCastException | NullPointerException | IndexOutOfBoundsException e) {
            return null;
        }
        return out;
    }
}
