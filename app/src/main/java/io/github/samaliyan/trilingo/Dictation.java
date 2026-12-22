package io.github.samaliyan.trilingo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * "Listen and write": checks what was typed against the spoken word or sentence. Punctuation does not
 * count; letter case does in German (nouns start with a capital), ä/ö/ü/ß written as ae/oe/ue/ss is
 * "almost". Also marks which letters of the answer were missed. Pure Java.
 */
final class Dictation {
    enum Grade { RIGHT, ALMOST, WRONG }

    static final class Result {
        final Grade grade;
        /** Why it is only almost right; "" otherwise. */
        final String note;
        /** For each letter of the expected text: true when the typed text missed or changed it. */
        final boolean[] missed;

        Result(Grade grade, String note, boolean[] missed) {
            this.grade = grade;
            this.note = note;
            this.missed = missed;
        }
    }

    static final String NOTE_CAPITAL = "Mind the capital letters";
    static final String NOTE_UMLAUT = "Write ä, ö, ü and ß";
    static final String NOTE_TYPO = "One letter is wrong";
    static final String NOTE_NUMBER = "Write the number in letters";

    private Dictation() { }

    static Result check(String expected, String typed, Lang lang) {
        String e = plain(expected), t = plain(typed);
        boolean[] missed = missed(expected, typed);
        if (t.isEmpty()) return new Result(Grade.WRONG, "", missed);
        if (e.equals(t)) return new Result(Grade.RIGHT, "", new boolean[expected.length()]);
        if (e.equalsIgnoreCase(t)) {
            // English: only the first letter's case differs → right; German: capitals carry meaning
            if (lang == Lang.EN && e.substring(1).equals(t.substring(1))) return new Result(Grade.RIGHT, "", new boolean[expected.length()]);
            return new Result(Grade.ALMOST, NOTE_CAPITAL, missed);
        }
        if (lang == Lang.DE && umlautsWritten(e).equalsIgnoreCase(umlautsWritten(t))) return new Result(Grade.ALMOST, NOTE_UMLAUT, missed);
        // one small typo in a longer word or sentence
        if (slip(e, t, lang)) return new Result(Grade.ALMOST, NOTE_TYPO, missed);
        return new Result(Grade.WRONG, "", missed);
    }

    /** As {@link #check} for a word that was heard: written in digits (20 for zwanzig) it was heard right. */
    static Result heard(String expected, String typed, Lang lang) {
        Result r = check(expected, typed, lang);
        String t = plain(typed);
        return r.grade == Grade.WRONG && t.matches("[0-9]{1,9}") && plain(expected).equalsIgnoreCase(Numbers.words(Long.parseLong(t), lang))
                ? new Result(Grade.ALMOST, NOTE_NUMBER, r.missed) : r;
    }

    /**
     * One wrong letter in a word of six letters or more, or in a sentence. A German noun's article is not counted
     * in the length and must be right (der Fisch for der Tisch, den Tisch for der Tisch are wrong), and another
     * word is no slip (Kirsche for Kirche: {@link OtherWord}).
     */
    private static boolean slip(String e, String t, Lang lang) {
        String a = e.toLowerCase(Locale.ROOT), b = t.toLowerCase(Locale.ROOT);
        if (distance(a, b) != 1) return false;
        if (lang == Lang.DE && a.matches("(der|die|das) \\S+")) {
            if (!b.startsWith(a.substring(0, 4))) return false;
            a = a.substring(4);
            b = b.substring(4);
        }
        if (a.length() < 6) return false;
        return a.indexOf(' ') >= 0 || !OtherWord.is(lang, a, b);
    }

    /** Without punctuation and extra spaces, apostrophes unified. */
    static String plain(String s) {
        String x = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFC).replace('’', '\'').replace('‘', '\'');
        // Persian typed on an Arabic keyboard (ي ك) or without the half-space is the same text
        x = Text.unifyPersian(x).replace("\u200C", "");
        x = x.replaceAll("[\\p{Punct}&&[^'-]]|[„“”«»…–—،؛؟]", " ");
        return x.replaceAll("\\s+", " ").trim();
    }

    private static String umlautsWritten(String s) {
        return s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("Ä", "Ae").replace("Ö", "Oe")
                .replace("Ü", "Ue").replace("ß", "ss");
    }

    /** Edit distance (insert, delete, change one letter). */
    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
            }
            int[] x = prev;
            prev = cur;
            cur = x;
        }
        return prev[b.length()];
    }

    private static String lowerEach(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) c[i] = Character.toLowerCase(c[i]);
        return new String(c);
    }

    /**
     * Letters of {@code expected} that {@code typed} does not have in the same place (by the longest common
     * subsequence, ignoring case). Punctuation and spaces are never marked.
     */
    static boolean[] missed(String expected, String typed) {
        String a = expected == null ? "" : expected, b = typed == null ? "" : typed;
        // letter by letter: lower-casing the whole text can change its length (İ), and the places are the text's own
        String la = lowerEach(a), lb = lowerEach(b);
        int n = la.length(), m = lb.length();
        int[][] l = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--)
            for (int j = m - 1; j >= 0; j--)
                l[i][j] = la.charAt(i) == lb.charAt(j) ? l[i + 1][j + 1] + 1 : Math.max(l[i + 1][j], l[i][j + 1]);
        boolean[] out = new boolean[n];
        int i = 0, j = 0;
        while (i < n) {
            if (j < m && la.charAt(i) == lb.charAt(j)) {
                i++;
                j++;
            } else if (j < m && l[i][j + 1] >= l[i + 1][j]) {
                j++;
            } else {
                out[i] = Character.isLetterOrDigit(a.charAt(i));
                i++;
            }
        }
        return out;
    }

    /** {@code n} items from the pool, not ones shown recently when there are enough others. */
    static List<String> pick(List<String> pool, int n, Random random, Set<String> recent) {
        List<String> fresh = new ArrayList<>(), old = new ArrayList<>();
        for (String p : pool) (recent != null && recent.contains(p) ? old : fresh).add(p);
        Collections.shuffle(fresh, random);
        Collections.shuffle(old, random);
        List<String> out = new ArrayList<>();
        for (String s : fresh) if (out.size() < n && !out.contains(s)) out.add(s);
        for (String s : old) if (out.size() < n && !out.contains(s)) out.add(s);
        return out;
    }
}
