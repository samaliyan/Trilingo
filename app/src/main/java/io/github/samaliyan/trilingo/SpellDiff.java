package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a typed word differs from the right one, letter by letter, for an "almost right" answer: the typed word
 * in parts that are right, wrong (a letter typed in place of another, or one too many) or missing (a letter of
 * the right word that was not typed, put where it belongs). Found by the smallest number of changes
 * (Levenshtein). What grading accepts ({@link WordQuiz#norm}) is not marked: capitals do not count (haus for
 * Haus), and in German ae/oe/ue/ss are as good as ä/ö/ü/ß (Strasse for Straße). Pure Java.
 */
final class SpellDiff {
    private SpellDiff() {
    }

    static final int SAME = 0, WRONG = 1, MISSING = 2;

    /** A run of letters of one kind: as typed (SAME, WRONG) or as they should be (MISSING). */
    static final class Part {
        final String text;
        final int kind;

        Part(String text, int kind) {
            this.text = text;
            this.kind = kind;
        }

        @Override public String toString() {
            return kind == SAME ? text : kind == WRONG ? "[" + text + "]" : "(" + text + ")";
        }
    }

    /** Longer words are not compared letter by letter (the table grows with both lengths). */
    static final int MAX = 60;

    /** {@link #parts(String, String, boolean)} for a language other than German (no ae for ä). */
    static List<Part> parts(String typed, String right) {
        return parts(typed, right, false);
    }

    /**
     * The parts of {@code typed} against {@code right}; one SAME part when they are equal, empty for nothing typed.
     * {@code german}: ae/oe/ue/ss typed for ä/ö/ü/ß (or the other way round) are the same.
     */
    static List<Part> parts(String typed, String right, boolean german) {
        String a = typed == null ? "" : typed.trim(), b = right == null ? "" : right.trim();
        List<Part> out = new ArrayList<>();
        if (a.isEmpty()) return out;
        if (a.length() > MAX || b.length() > MAX) {
            add(out, a, a.equalsIgnoreCase(b) ? SAME : WRONG);
            return out;
        }
        int n = a.length(), m = b.length();
        int[][] d = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) d[i][0] = i;
        for (int j = 0; j <= m; j++) d[0][j] = j;
        for (int i = 1; i <= n; i++)
            for (int j = 1; j <= m; j++) {
                int c = same(a.charAt(i - 1), b.charAt(j - 1)) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c);
                if (german && i > 1 && spelled(a, i - 2, b.charAt(j - 1))) d[i][j] = Math.min(d[i][j], d[i - 2][j - 1]);
                if (german && j > 1 && spelled(b, j - 2, a.charAt(i - 1))) d[i][j] = Math.min(d[i][j], d[i - 1][j - 2]);
            }
        // back from the end: the steps in reverse order
        List<Part> rev = new ArrayList<>();
        int i = n, j = m;
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && same(a.charAt(i - 1), b.charAt(j - 1)) && d[i][j] == d[i - 1][j - 1]) {
                rev.add(new Part(String.valueOf(a.charAt(i - 1)), SAME));
                i--;
                j--;
            } else if (german && i > 1 && j > 0 && spelled(a, i - 2, b.charAt(j - 1)) && d[i][j] == d[i - 2][j - 1]) {
                rev.add(new Part(a.substring(i - 2, i), SAME));                 // "ae" typed for ä
                i -= 2;
                j--;
            } else if (german && i > 0 && j > 1 && spelled(b, j - 2, a.charAt(i - 1)) && d[i][j] == d[i - 1][j - 2]) {
                rev.add(new Part(String.valueOf(a.charAt(i - 1)), SAME));       // ä typed for "ae"
                i--;
                j -= 2;
            } else if (i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + 1) {
                rev.add(new Part(String.valueOf(a.charAt(i - 1)), WRONG));       // typed in place of another
                i--;
                j--;
            } else if (i > 0 && d[i][j] == d[i - 1][j] + 1) {
                rev.add(new Part(String.valueOf(a.charAt(i - 1)), WRONG));       // one too many
                i--;
            } else {
                rev.add(new Part(String.valueOf(b.charAt(j - 1)), MISSING));     // left out
                j--;
            }
        }
        for (int k = rev.size() - 1; k >= 0; k--) add(out, rev.get(k).text, rev.get(k).kind);
        return out;
    }

    /** The same letter, capital or not. */
    private static boolean same(char x, char y) {
        return x == y || Character.toLowerCase(x) == Character.toLowerCase(y);
    }

    /** Whether the two letters of {@code s} at {@code at} are the way to type {@code letter} without it (ae for ä, ss for ß). */
    private static boolean spelled(String s, int at, char letter) {
        String two;
        switch (Character.toLowerCase(letter)) {
            case 'ä': two = "ae"; break;
            case 'ö': two = "oe"; break;
            case 'ü': two = "ue"; break;
            case 'ß': two = "ss"; break;
            default: return false;
        }
        return s.regionMatches(true, at, two, 0, 2);
    }

    /** Joins a letter to the last part when it is of the same kind. */
    private static void add(List<Part> out, String text, int kind) {
        if (!out.isEmpty() && out.get(out.size() - 1).kind == kind) {
            Part last = out.remove(out.size() - 1);
            out.add(new Part(last.text + text, kind));
        } else out.add(new Part(text, kind));
    }

    /** Whether anything differs. */
    static boolean differs(List<Part> parts) {
        for (Part p : parts) if (p.kind != SAME) return true;
        return false;
    }
}
