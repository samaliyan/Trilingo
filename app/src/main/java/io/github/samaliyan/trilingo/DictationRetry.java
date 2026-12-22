package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * "Listen and write" asks the items written wrong once more at the end of the same round (as the sound pairs
 * do), with a hint: the right spelling with the letters missed the first time left as gaps, so the learner
 * listens for exactly those sounds. Pure Java.
 */
final class DictationRetry {
    private DictationRetry() {
    }

    /** The gap shown for a missed letter. */
    static final char GAP = '_';

    /**
     * The hint of an item asked again: {@code text} with each letter {@code missed} marks (see
     * {@link Dictation#missed}) as a gap; the other letters, spaces and punctuation as they are. All letters
     * missed (nothing was right), or none (a letter too many, a small letter for a capital): every second letter is
     * shown, so it is a hint and never the whole answer.
     */
    static String hint(String text, boolean[] missed) {
        if (text == null) return "";
        StringBuilder b = new StringBuilder(text.length());
        int letters = 0, gaps = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean m = missed != null && i < missed.length && missed[i] && Character.isLetterOrDigit(c);
            if (Character.isLetterOrDigit(c)) letters++;
            if (m) gaps++;
            b.append(m ? GAP : c);
        }
        if (letters > 0 && (gaps >= letters || gaps == 0)) {
            b.setLength(0);
            int k = 0;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (!Character.isLetterOrDigit(c)) {
                    b.append(c);
                    continue;
                }
                b.append(k++ % 2 == 0 ? c : GAP);
            }
        }
        return b.toString();
    }

    /**
     * The places of the items to ask again: those of the first pass ({@code again} false) checked and not right.
     * Each once: none when the round has items asked again already.
     */
    static List<Integer> toAsk(boolean[] wrong, boolean[] again) {
        List<Integer> out = new ArrayList<>();
        if (wrong == null || again == null) return out;
        for (boolean a : again) if (a) return out;
        for (int i = 0; i < wrong.length && i < again.length; i++) if (wrong[i]) out.add(i);
        return out;
    }
}
