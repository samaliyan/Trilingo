package io.github.samaliyan.trilingo;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The sentence a word tapped on a scanned photo stood in, kept with the word when it is saved (its card's
 * example): the recognised lines of a block flow on as one paragraph ("Die Woh-" + "nung ist groß." is "Die
 * Wohnung ist groß."), and only a clean, real sentence of a sensible length is kept (a sign's "Ausgang Exit",
 * a price list or a cut-off line gives none). Pure Java, so it is tested without a phone.
 */
final class ScanSentence {
    private ScanSentence() {
    }

    /** Hyphens a word broken at a line's end may end with (soft hyphen and "¬" too). */
    private static final String HYPHENS = "-\u2010\u00AD¬";
    /** Short words after "Ein-" that keep it a word of its own ("Ein- und Ausgang"). */
    private static final java.util.Set<String> KEEP_HYPHEN = new java.util.HashSet<>(java.util.Arrays.asList(
            "und", "oder", "bis", "sowie", "als", "and", "or", "to", "nor"));
    /** The longest sentence kept, in characters (a longer one is likely two run together). */
    static final int MAX = 200;

    /** The lines joined into paragraphs, and where each line begins in them. */
    static final class Flow {
        final String text;
        final int[] starts;

        Flow(String text, int[] starts) {
            this.text = text;
            this.starts = starts;
        }
    }

    /**
     * The lines as paragraphs: lines of one block joined with a space, a word broken with a hyphen at a line's
     * end joined again when its rest begins in lower case ("Woh-" "nung"), a hyphen before a capital kept
     * ("E-Mail-" "Adresse"); each block on a line of its own. {@code blocks.get(i)}: line i's block.
     */
    static Flow flow(List<String> lines, List<Integer> blocks) {
        StringBuilder b = new StringBuilder();
        int n = lines == null ? 0 : lines.size();
        int[] starts = new int[n];
        Integer block = null;
        for (int i = 0; i < n; i++) {
            String ln = lines.get(i) == null ? "" : lines.get(i).trim();
            Integer bl = blocks != null && i < blocks.size() ? blocks.get(i) : null;
            if (b.length() > 0) {
                boolean same = bl != null && bl.equals(block);
                if (!same) b.append('\n');
                else if (broken(b) && !ln.isEmpty()) {
                    char c = ln.charAt(0);
                    if (Character.isLowerCase(c) && !KEEP_HYPHEN.contains(firstWord(ln))) b.setLength(b.length() - 1);
                    else if (!Character.isUpperCase(c)) b.append(' ');
                    // before a capital: the hyphen stays, without a space ("E-Mail-Adresse")
                } else b.append(' ');
            }
            starts[i] = b.length();
            b.append(ln);
            block = bl;
        }
        return new Flow(b.toString(), starts);
    }

    /** Whether the text so far ends with a letter and a hyphen (a word broken at the line's end). */
    private static boolean broken(StringBuilder b) {
        int n = b.length();
        return n >= 2 && HYPHENS.indexOf(b.charAt(n - 1)) >= 0 && Character.isLetter(b.charAt(n - 2));
    }

    private static String firstWord(String s) {
        int i = 0;
        while (i < s.length() && Character.isLetter(s.charAt(i))) i++;
        return s.substring(0, i).toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * The sentence the word tapped on line {@code line} stands in ({@code nth}: which of the same word on that
     * line, 0 the first, counted as {@link #token} reads the line's words), cleaned (see {@link #clean}); "" when
     * there is no real sentence around it. {@code lang}: the text's language (its short forms do not end a
     * sentence), null for German.
     */
    static String sentence(List<String> lines, List<Integer> blocks, int line, String word, int nth, Lang lang) {
        if (lines == null || line < 0 || line >= lines.size() || word == null || word.trim().isEmpty()) return "";
        Flow f = flow(lines, blocks);
        String ln = lines.get(line) == null ? "" : lines.get(line).trim();
        String want = word.trim();
        int at = -1, k = 0;
        // the line's words as the photo's words are: between spaces, so "Haus" is not found in "Haus-Tür"
        Matcher m = SPACED.matcher(ln);
        while (m.find()) {
            String t = token(m.group());
            if (t.isEmpty() || !t.equalsIgnoreCase(want)) continue;
            at = m.start() + m.group().indexOf(t);
            if (k++ >= nth) break;
        }
        if (at < 0) {
            // not one of the line's words as they stand (the word was given otherwise): anywhere a whole word
            m = whole(want).matcher(ln);
            k = 0;
            while (m.find()) {
                at = m.start();
                if (k++ >= nth) break;
            }
        }
        if (at < 0) return "";
        String s = Reading.sentenceAt(f.text, f.starts[line] + at, lang);
        s = clean(s);
        return s.isEmpty() || !whole(want).matcher(s).find() ? "" : s;
    }

    /** A recognised line's words: what stands between spaces. */
    private static final Pattern SPACED = Pattern.compile("\\S+");

    /**
     * A word of a recognised line as the scan screen keeps it: the text between spaces without the signs at its
     * ends ("Haus," is "Haus", "(Haus)" is "Haus"; "Haus-Tür" stays one word).
     */
    static String token(String spaced) {
        return spaced == null ? "" : spaced.replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "");
    }

    /** {@code w} as a whole word: no letter right before or after it (a digit may be: "3Kinder" from a photo). */
    private static Pattern whole(String w) {
        return Pattern.compile("(?<!\\p{L})" + Pattern.quote(w) + "(?!\\p{L})",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /**
     * A recognised sentence made clean, or "" when it is no real sentence: spaces run together, a list's
     * bullet in front dropped; kept only with three words or more, at most {@link #MAX} characters, a capital
     * (or a number) first, an end sign (. ! ? …) last and mostly letters (not "Preis: 3,99 € | 2 x 1 l.").
     */
    static String clean(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[\\s\\u00A0]+", " ").trim();
        int i = 0;
        while (i < t.length() && (t.charAt(i) == ' ' || "•·*–—-►▪■●○>|_~".indexOf(t.charAt(i)) >= 0)) i++;
        t = t.substring(i);
        if (t.length() > MAX || t.length() < 8) return "";
        int words = 0;
        Matcher m = Reading.WORD.matcher(t);
        while (m.find()) words++;
        if (words < 3) return "";
        int j = 0;
        while (j < t.length() && "„“\"'»«(‚‘".indexOf(t.charAt(j)) >= 0) j++;
        if (j >= t.length() || !(Character.isUpperCase(t.charAt(j)) || Character.isDigit(t.charAt(j)))) return "";
        int e = t.length();
        while (e > 0 && "\"“”»«')]’".indexOf(t.charAt(e - 1)) >= 0) e--;
        if (e == 0 || ".!?…".indexOf(t.charAt(e - 1)) < 0) return "";
        int letters = 0, signs = 0;
        for (int c = 0; c < t.length(); c++) {
            char ch = t.charAt(c);
            if (ch == ' ') continue;
            signs++;
            if (Character.isLetter(ch)) letters++;
        }
        if (letters * 10 < signs * 7) return "";
        if (t.indexOf('|') >= 0 || t.indexOf('_') >= 0) return "";
        return t;
    }
}
