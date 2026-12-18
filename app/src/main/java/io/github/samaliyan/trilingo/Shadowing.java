package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Scores a sentence said aloud (shadowing): what the phone's speech recognition wrote, against the sentence,
 * word by word. The recogniser writes real words, so a word it got is a word that was understood; a word
 * written a sound or two differently ("Strasse" for "Straße", "then" for "than") is close; a word it did
 * not write was not understood. Of its guesses the one that fits best counts.
 */
final class Shadowing {
    private Shadowing() {}

    static final int MISSED = 0, CLOSE = 1, RIGHT = 2;

    static final class Result {
        /** The words of the sentence as they stand ({@link Stories#words}), and how each was heard. */
        final List<String> words;
        final int[] marks;
        /** The recogniser's guess that fitted best. */
        final String heard;
        /** 0 to 100: a right word counts whole, a close one half. */
        final int percent;

        Result(List<String> words, int[] marks, String heard) {
            this.words = words;
            this.marks = marks;
            this.heard = heard;
            int points = 0;
            for (int m : marks) points += m;
            this.percent = words.isEmpty() ? 0 : Math.round(points * 50f / words.size());
        }

        int count(int mark) {
            int n = 0;
            for (int m : marks) if (m == mark) n++;
            return n;
        }
    }

    /** The best score of the guesses (an empty result, 0 %, when there are none). */
    static Result score(String sentence, List<String> guesses, Lang lang) {
        Result best = null;
        if (guesses != null)
            for (String g : guesses) {
                if (g == null) continue;
                Result r = scoreOne(sentence, g, lang);
                if (best == null || r.percent > best.percent) best = r;
            }
        if (best == null) {
            List<String> w = Stories.words(sentence);
            best = new Result(w, new int[w.size()], "");
        }
        return best;
    }

    /** Above this a sentence counts as said right (for the progress page and the round's summary). */
    static final int GOOD = 70;

    /** The verdict on a score: 3 excellent (90 and up), 2 good (70), 1 almost (40), 0 try again. */
    static int band(int percent) {
        return percent >= 90 ? 3 : percent >= GOOD ? 2 : percent >= 40 ? 1 : 0;
    }

    static Result scoreOne(String sentence, String heard, Lang lang) {
        List<String> words = Stories.words(sentence);
        // each word of the sentence as the tokens it is said as ("7" → sieben, "E-Mail" → email)
        List<List<String>> want = new ArrayList<>();
        for (String w : words) want.add(tokens(w, lang));
        List<String> got = new ArrayList<>();
        for (String h : Stories.words(heard == null ? "" : heard)) got.addAll(tokens(h, lang));

        // the want tokens in a row, with the word each belongs to
        List<String> a = new ArrayList<>();
        List<Integer> owner = new ArrayList<>();
        for (int i = 0; i < want.size(); i++)
            for (String t : want.get(i)) {
                a.add(t);
                owner.add(i);
            }
        int n = a.size(), m = got.size();
        // alignment: the most points, a token right 2, close 1; a compound may be heard as two words
        int[][] best = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--)
            for (int j = m - 1; j >= 0; j--) {
                int v = Math.max(best[i + 1][j], best[i][j + 1]);
                int s = same(a.get(i), got.get(j), lang);
                if (s > 0) v = Math.max(v, s + best[i + 1][j + 1]);
                if (j + 1 < m && a.get(i).equals(got.get(j) + got.get(j + 1))) v = Math.max(v, RIGHT + best[i + 1][j + 2]);
                best[i][j] = v;
            }
        int[] tokenMark = new int[n];
        int i = 0, j = 0;
        while (i < n && j < m) {
            int s = same(a.get(i), got.get(j), lang);
            if (j + 1 < m && a.get(i).equals(got.get(j) + got.get(j + 1)) && best[i][j] == RIGHT + best[i + 1][j + 2]) {
                tokenMark[i] = RIGHT;
                i++;
                j += 2;
            } else if (s > 0 && best[i][j] == s + best[i + 1][j + 1]) {
                tokenMark[i] = s;
                i++;
                j++;
            } else if (best[i][j] == best[i + 1][j]) {
                i++;
            } else {
                j++;
            }
        }
        // a word is as good as its worst token
        int[] marks = new int[words.size()];
        java.util.Arrays.fill(marks, RIGHT);
        boolean[] seen = new boolean[words.size()];
        for (int k = 0; k < n; k++) {
            int w = owner.get(k);
            seen[w] = true;
            marks[w] = Math.min(marks[w], tokenMark[k]);
        }
        for (int k = 0; k < marks.length; k++) if (!seen[k]) marks[k] = MISSED;
        return new Result(words, marks, heard == null ? "" : heard.trim());
    }

    /** RIGHT, CLOSE or MISSED for two tokens. */
    private static int same(String want, String got, Lang lang) {
        if (want.equals(got)) return RIGHT;
        // only a longer word may be heard a sound off: short ones differ by a sound from other words (Haus, Hans)
        if (want.length() < 5 || got.length() < 4) return MISSED;
        double limit = want.length() <= 6 ? 1.0 : 1.6;
        return Spelling.distance(lang, got, want, limit) <= limit ? CLOSE : MISSED;
    }

    /** A word as the tokens it is said as: small letters, ä as ae, a number as its words. */
    static List<String> tokens(String word, Lang lang) {
        List<String> out = new ArrayList<>();
        String w = word.toLowerCase(Locale.ROOT).replace('’', '\'');
        if (w.matches("\\d{1,9}")) {
            String said = Numbers.words(Long.parseLong(w), lang);
            if (said != null && !said.isEmpty()) {
                for (String s : said.toLowerCase(Locale.ROOT).split("[\\s-]+")) if (!s.isEmpty()) out.add(fold(s));
                return out;
            }
        }
        String f = fold(w.replaceAll("['\\-]", ""));
        if (!f.isEmpty()) out.add(f);
        return out;
    }

    private static String fold(String s) {
        return s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
    }
}
