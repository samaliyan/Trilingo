package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * Persian text with German or English in it, set out so it reads: the Persian right-to-left even when it
 * starts with a German word ("Frau و Herr …"), each example after a colon on lines of its own, left to right.
 * Android decides a paragraph's direction from its first letter; the marks put here tell it.
 */
final class Prose {
    static final char RLM = '\u200F', LRM = '\u200E';
    private static final char LRI = '\u2066', PDI = '\u2069';
    /** The indent of an example line. */
    private static final String INDENT = "\u00A0\u00A0\u00A0";
    /** A German phrase this short is not broken between two lines ("der Computer", "(Ich spreche Deutsch)"). */
    private static final int KEEP = 22;

    private Prose() {
    }

    /**
     * A Persian paragraph for one text view: its example lists and sentences on left-to-right lines of their
     * own (marked {@link #LRM}), the Persian on right-to-left lines ({@link #RLM}), Latin words in the Persian
     * isolated so their punctuation stays with them.
     */
    static String readable(String para) {
        StringBuilder b = new StringBuilder(para.length() + 32);
        for (Grammar.Piece piece : Grammar.latinPieces(para)) {
            if (piece.latin) {
                for (String row : rows(piece.text)) line(b, LRM + INDENT + row);
                continue;
            }
            String t = piece.text.trim();
            // the separator that followed the example belongs to the list, not to the next line
            while (!t.isEmpty() && "؛،./".indexOf(t.charAt(0)) >= 0) t = t.substring(1).trim();
            if (!t.isEmpty()) line(b, RLM + keepShort(Grammar.isolateLatin(t)));
        }
        return b.length() == 0 ? para : b.toString();
    }

    private static void line(StringBuilder b, String s) {
        if (b.length() > 0) b.append('\n');
        b.append(s);
    }

    /**
     * The lines of an example piece: one item each; a list cut into groups by "؛" ("du isst، er isst؛ du hast، …")
     * has one line per group.
     */
    static List<String> rows(String example) {
        boolean grouped = false;
        for (int k = 0, depth = 0; k < example.length(); k++) {
            char c = example.charAt(k);
            if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (c == '؛' && depth == 0) grouped = true;
        }
        List<String> out = new ArrayList<>();
        StringBuilder row = new StringBuilder();
        int pos = 0, n = example.length();
        while (pos < n) {
            int stop = Grammar.itemEnd(example, pos);
            String item = example.substring(pos, stop).trim();
            char sep = ' ';
            int next = stop;
            while (next < n && " ،؛/".indexOf(example.charAt(next)) >= 0) {
                if (example.charAt(next) != ' ') sep = example.charAt(next);
                next++;
            }
            if (!item.isEmpty()) {
                if (row.length() > 0) row.append(", ");
                row.append(item);
            }
            // items of a group share a line; everything else (and a whole sentence) ends it
            if (!(grouped && sep == '،') && row.length() > 0) {
                addRow(out, row.toString());
                row.setLength(0);
            }
            pos = next;
        }
        if (row.length() > 0) addRow(out, row.toString());
        return out;
    }

    /** A row; "nicht so: Die Küche ist richtig groß." gives the sentence after its colon a line of its own. */
    private static void addRow(List<String> out, String row) {
        for (int k = 0, depth = 0; k < row.length(); k++) {
            char c = row.charAt(k);
            if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (c == ':' && depth == 0 && row.startsWith(" ", k + 1) && row.substring(k + 2).trim().split(" ").length >= 3) {
                out.add(row.substring(0, k + 1));
                out.add(row.substring(k + 2).trim());
                return;
            }
        }
        out.add(row);
    }

    /** The spaces inside a short isolated German phrase made unbreakable. */
    static String keepShort(String s) {
        StringBuilder b = new StringBuilder(s);
        for (int i = s.indexOf(LRI); i >= 0; i = s.indexOf(LRI, i + 1)) {
            int end = s.indexOf(PDI, i);
            if (end < 0) break;
            if (end - i - 1 > KEEP) continue;
            for (int k = i + 1; k < end; k++) if (b.charAt(k) == ' ') b.setCharAt(k, ' ');
        }
        return b.toString();
    }

    /** {start, end} of the parts in Persian letters, with the spaces, digits and signs between two Persian words. */
    static List<int[]> persianRuns(CharSequence text) {
        List<int[]> out = new ArrayList<>();
        int start = -1, end = 0;
        for (int i = 0, n = text == null ? 0 : text.length(); i < n; i++) {
            char c = text.charAt(i);
            if (!Character.isLetter(c)) continue;
            if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC) {
                if (start < 0) start = i;
                end = i + 1;
            } else if (start >= 0) {
                out.add(new int[]{start, end});
                start = -1;
            }
        }
        if (start >= 0) out.add(new int[]{start, end});
        return out;
    }

    /**
     * Where a right-to-left mark is needed, for any text on screen: the start of each paragraph that is Persian
     * although its first letter is Latin ("du را برای دوستان … به کار می‌برند"). A word with its meaning, a
     * sentence with a short gloss, a German example or a label before the Persian ("Not quite: …",
     * "Lektion 3 · …") stays left to right. Empty: nothing to mark.
     */
    static List<Integer> persianStarts(CharSequence text) {
        List<Integer> out = new ArrayList<>();
        int n = text == null ? 0 : text.length(), from = 0;
        while (from < n) {
            int to = from;
            while (to < n && text.charAt(to) != '\n') to++;
            if (persianFromLatin(text, from, to)) out.add(from);
            from = to + 1;
        }
        return out;
    }

    /**
     * Decided by the sentence itself: what stands in brackets (its examples, "(die Frau → die Frauen)") does not count,
     * nor does the example after a colon that ends the paragraph.
     */
    private static boolean persianFromLatin(CharSequence s, int from, int to) {
        int persian = 0, latin = 0, sinceColon = 0, depth = 0;
        boolean first = true, firstLatin = false, inWord = false, label = false;
        for (int k = from; k < to; k++) {
            char c = s.charAt(k);
            // marked already, one way or the other
            if (first && (c == LRM || c == RLM || c == LRI || c == '\u2067' || c == '\u2068')) return false;
            if (c == '(' || c == '[') depth++;
            else if ((c == ')' || c == ']') && depth > 0) depth--;
            if (!Character.isLetter(c)) {
                // (and "der Tisch — میز": a word, a dash and its meaning)
                if (persian == 0 && depth == 0 && (c == ':' || c == '·' || c == '\u2014' || c == '\u2013')) label = true;
                if (c == ':' && depth == 0) sinceColon = 0;
                // a half space or an apostrophe stays inside its word
                if (c != '\u200C' && c != '\'' && c != '\u2019' && Character.getType(c) != Character.NON_SPACING_MARK) inWord = false;
                continue;
            }
            boolean isPersian = Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC;
            if (first) {
                firstLatin = !isPersian;
                first = false;
            }
            if (!inWord && depth == 0) {
                if (isPersian) {
                    persian++;
                    sinceColon = 0;
                } else {
                    latin++;
                    sinceColon++;
                }
            }
            inWord = true;
        }
        latin -= label ? 0 : sinceColon;
        return firstLatin && !label && persian >= 3 && persian > latin;
    }
}
