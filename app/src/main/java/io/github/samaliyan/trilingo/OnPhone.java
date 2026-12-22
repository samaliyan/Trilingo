package io.github.samaliyan.trilingo;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Longer texts translated on the phone without internet ({@link OnDevice}). They stay on the phone: "Where your texts go"
 * tells learners to turn the internet off for a private letter, so with the internet on again such a text is not sent by
 * itself, only when they ask for it. A word or a short phrase is asked again at the service, whose answer is richer. Pure Java.
 */
final class OnPhone {
    private OnPhone() { }

    /** More words than this are a text ("Ich habe einen Termin"), not a word or a phrase looked up ("im Moment"). */
    static final int FEW_WORDS = 3;

    static boolean longer(String text) {
        String t = text == null ? "" : text.trim();
        return !t.isEmpty() && t.split("\\s+").length > FEW_WORDS;
    }

    /** The last such texts of this run of the app: with "Save looked-up words" off they are in no history. */
    private static final Map<String, Lookup> LAST = new LinkedHashMap<String, Lookup>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override protected boolean removeEldestEntry(Map.Entry<String, Lookup> e) {
            return size() > 20;
        }
    };

    static synchronized void keep(Lookup l) {
        if (longer(l.query)) LAST.put(Text.key(l.query), l);
    }

    /** The translation kept of {@code text}, or null; {@code from}: the language chosen for it, or null for any. */
    static synchronized Lookup find(String text, Lang from) {
        Lookup l = LAST.get(Text.key(text));
        return l != null && (from == null || l.source == from) ? l : null;
    }

    static synchronized void forget() {
        LAST.clear();
    }
}
