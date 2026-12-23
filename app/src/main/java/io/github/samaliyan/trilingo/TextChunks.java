package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * A long text cut into parts no longer than a service takes in one request, at paragraph or sentence ends where
 * it can be (a sentence cut in two would be checked as two broken ones), with each part's place in the text so
 * the mistakes found in it can be put back where they are. Pure Java.
 */
final class TextChunks {
    private TextChunks() {
    }

    /** Where each part starts in the text, in order; the parts are the text between these. */
    static List<Integer> starts(String text, int max) {
        List<Integer> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        int at = 0, n = text.length();
        while (at < n) {
            out.add(at);
            if (n - at <= max) break;
            int end = at + max;
            int cut = lastEnd(text, at, end, "\n");
            if (cut < 0) cut = lastEnd(text, at, end, ".!?؟");
            if (cut < 0) cut = text.lastIndexOf(' ', end - 1) + 1;
            if (cut <= at) cut = end;
            // a surrogate pair stays whole
            if (cut < n && Character.isLowSurrogate(text.charAt(cut))) cut--;
            at = cut;
        }
        return out;
    }

    /**
     * The place just after the last of {@code chars} in the second half of [from, to) (a part not much shorter
     * than it can be), a sentence end only before a space; -1 when there is none.
     */
    private static int lastEnd(String t, int from, int to, String chars) {
        boolean lines = chars.equals("\n");
        for (int i = to - 1; i > from + (to - from) / 2; i--) {
            if (chars.indexOf(t.charAt(i)) < 0) continue;
            if (lines) return i + 1;
            // a sentence end before a space, not after a short word: "z. B." or "Dr. Müller" go on (a Persian sentence
            // ends with one: است.)
            if ((i + 1 >= t.length() || Character.isWhitespace(t.charAt(i + 1))) && i > 0
                    && (wordBefore(t, i) >= 4 || Character.isDigit(t.charAt(i - 1)) || wordBefore(t, i) > 1 && Text.hasPersian(t.substring(i - 1, i)))) return i + 1;
        }
        return -1;
    }

    /** How many letters stand just before {@code i}. */
    private static int wordBefore(String t, int i) {
        int k = i;
        while (k > 0 && Character.isLetter(t.charAt(k - 1))) k--;
        return i - k;
    }

    /** The part from {@code starts.get(k)} to the next start (or the end). */
    static String part(String text, List<Integer> starts, int k) {
        int a = starts.get(k), b = k + 1 < starts.size() ? starts.get(k + 1) : text.length();
        return text.substring(a, b);
    }
}
