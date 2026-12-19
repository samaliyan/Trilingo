package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scores a sentence said aloud (shadowing): what the phone's speech recognition wrote, against the sentence,
 * word by word. The recogniser writes real words, so a word it got is a word that was understood; a word
 * written a sound or two differently ("Strasse" for "Straße", "then" for "than") is close; a word it did
 * not write was not understood. Of its guesses the one that fits best counts.
 *
 * <p>Some things are written one way and said another: "z. B." is said "zum Beispiel", "7:30 Uhr" "halb acht"
 * or "sieben Uhr dreißig", "3,50 €" "drei Euro fünfzig", "1999" "nineteen ninety-nine". So the sentence is
 * first cut into {@link Reading}s, each a word or a few words with every way they may be said; a recogniser
 * result that matches any of the ways counts as right. The recogniser does the same in reverse (it may write
 * "7:30" for "halb acht"), so what it wrote is read the same way. Where the app cannot be sure how something
 * is said ("B2", "3a", "2:1", a phone number) the words are left out of the score unless heard as written:
 * never counted wrong for a reading the app does not know. Pure Java.
 */
final class Shadowing {
    private Shadowing() {}

    /** How a written word was heard. SKIPPED: the app is not sure how it is said, so it is not scored. */
    static final int MISSED = 0, CLOSE = 1, RIGHT = 2, SKIPPED = -1;

    static final class Result {
        /** The words of the sentence as they stand ({@link Stories#words}), and how each was heard. */
        final List<String> words;
        final int[] marks;
        /** The recogniser's guess that fitted best. */
        final String heard;
        /** 0 to 100: a right word counts whole, a close one half; a skipped word does not count at all. */
        final int percent;

        Result(List<String> words, int[] marks, String heard) {
            this.words = words;
            this.marks = marks;
            this.heard = heard;
            int points = 0, counted = 0;
            for (int m : marks)
                if (m != SKIPPED) {
                    points += m;
                    counted++;
                }
            this.percent = counted == 0 ? 0 : Math.round(points * 50f / counted);
        }

        int count(int mark) {
            int n = 0;
            for (int m : marks) if (m == mark) n++;
            return n;
        }
    }

    /** The best score of the guesses (nothing heard, 0 %, when there are none). */
    static Result score(String sentence, List<String> guesses, Lang lang) {
        Result best = null;
        if (guesses != null)
            for (String g : guesses) {
                if (g == null) continue;
                Result r = scoreOne(sentence, g, lang);
                if (best == null || r.percent > best.percent) best = r;
                if (best.percent == 100) break;      // none can do better
            }
        // scored against nothing, so that what cannot be read is still left out rather than missed
        return best != null ? best : scoreOne(sentence, "", lang);
    }

    /** Above this a sentence counts as said right (for the progress page and the round's summary). */
    static final int GOOD = 70;

    /** The verdict on a score: 3 excellent (90 and up), 2 good (70), 1 almost (40), 0 try again. */
    static int band(int percent) {
        return percent >= 90 ? 3 : percent >= GOOD ? 2 : percent >= 40 ? 1 : 0;
    }

    /** At most this many ways to read what was heard are tried (each choice of its readings is one way). */
    private static final int HEARD_WAYS = 64;

    static Result scoreOne(String sentence, String heard, Lang lang) {
        List<String> words = Stories.words(sentence);
        List<Reading> want = readings(sentence, lang);
        String h = heard == null ? "" : heard.trim();
        int[] bestMarks = null;
        int bestPercent = -1;
        // the same pair of tokens comes up again and again across the ways; comparing them is the slow part
        java.util.Map<String, Integer> memo = new java.util.HashMap<>();
        for (List<String> got : ways(readings(h, lang))) {
            int[] marks = align(want, words.size(), got, lang, memo);
            int p = new Result(words, marks, h).percent;
            if (p > bestPercent) {
                bestPercent = p;
                bestMarks = marks;
            }
            if (bestPercent == 100) break;
        }
        return new Result(words, bestMarks, h);
    }

    /** The token rows of what was heard: each reading said one of its ways (the first way once there are too many). */
    private static List<List<String>> ways(List<Reading> heard) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(new ArrayList<>());
        for (Reading r : heard) {
            boolean all = rows.size() * r.ways.size() <= HEARD_WAYS;
            List<List<String>> next = new ArrayList<>();
            for (List<String> row : rows)
                for (List<String> way : all ? r.ways : r.ways.subList(0, 1)) {
                    List<String> n = new ArrayList<>(row);
                    n.addAll(way);
                    next.add(n);
                }
            rows = next;
        }
        return new ArrayList<>(new java.util.LinkedHashSet<>(rows));
    }

    /** Points of a right and of a close token; a written token not heard costs 1, so the shorter fitting way wins. */
    private static final int POINT = 1000;

    private static int value(int mark) {
        return mark * POINT;
    }

    /**
     * The marks of the written words: the best alignment of the sentence's readings, each said one of its
     * ways, with the heard tokens. A token right gets 2, close 1; a compound may be heard as two words
     * (Bahnhofstraße → Bahnhof Strasse) and two written tokens as one (twenty five → twenty-five).
     */
    private static int[] align(List<Reading> want, int wordCount, List<String> got, Lang lang, java.util.Map<String, Integer> memo) {
        int k = want.size(), m = got.size();
        int[][] best = new int[k + 1][m + 1];
        // table[u][a][p][j]: the most points from token p of way a of reading u, at heard token j, to the end
        int[][][][] table = new int[k][][][];
        for (int u = k - 1; u >= 0; u--) {
            Reading r = want.get(u);
            table[u] = new int[r.ways.size()][][];
            Arrays.fill(best[u], Integer.MIN_VALUE);
            for (int a = 0; a < r.ways.size(); a++) {
                List<String> t = r.ways.get(a);
                int len = t.size();
                int[][] f = new int[len + 1][];
                f[len] = best[u + 1];
                for (int p = len - 1; p >= 0; p--) {
                    f[p] = new int[m + 1];
                    for (int j = m; j >= 0; j--) {
                        int v = f[p + 1][j] - 1;
                        if (j < m) {
                            v = Math.max(v, f[p][j + 1]);
                            int s = same(t.get(p), got.get(j), lang, memo);
                            if (s > 0) v = Math.max(v, value(s) + f[p + 1][j + 1]);
                            if (j + 1 < m && t.get(p).equals(got.get(j) + got.get(j + 1))) v = Math.max(v, value(RIGHT) + f[p + 1][j + 2]);
                            if (p + 1 < len && got.get(j).equals(t.get(p) + t.get(p + 1))) v = Math.max(v, 2 * value(RIGHT) + f[p + 2][j + 1]);
                        }
                        f[p][j] = v;
                    }
                }
                table[u][a] = f;
                for (int j = 0; j <= m; j++) best[u][j] = Math.max(best[u][j], f[0][j]);
            }
        }
        // follow the best path; a word is as good as the worst token of the way its reading was said
        int[] marks = new int[wordCount];
        int j = 0;
        for (int u = 0; u < k; u++) {
            Reading r = want.get(u);
            int a = 0;
            while (table[u][a][0][j] != best[u][j]) a++;
            List<String> t = r.ways.get(a);
            int[][] f = table[u][a];
            int len = t.size(), mark = RIGHT, p = 0;
            while (p < len) {
                int s = j < m ? same(t.get(p), got.get(j), lang, memo) : MISSED;
                if (j + 1 < m && t.get(p).equals(got.get(j) + got.get(j + 1)) && f[p][j] == value(RIGHT) + f[p + 1][j + 2]) {
                    p++;
                    j += 2;
                } else if (p + 1 < len && j < m && got.get(j).equals(t.get(p) + t.get(p + 1)) && f[p][j] == 2 * value(RIGHT) + f[p + 2][j + 1]) {
                    p += 2;
                    j++;
                } else if (s > 0 && f[p][j] == value(s) + f[p + 1][j + 1]) {
                    mark = Math.min(mark, s);
                    p++;
                    j++;
                } else if (f[p][j] == f[p + 1][j] - 1) {
                    mark = MISSED;
                    p++;
                } else {
                    j++;
                }
            }
            if (r.unsure && mark == MISSED) mark = SKIPPED;
            for (int w = r.from; w < r.to && w < wordCount; w++) marks[w] = mark;
        }
        return marks;
    }

    private static int same(String want, String got, Lang lang, java.util.Map<String, Integer> memo) {
        if (want.equals(got)) return RIGHT;
        String key = want + '\n' + got;
        Integer s = memo.get(key);
        if (s == null) memo.put(key, s = same(want, got, lang));
        return s;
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
            if (said != null && !said.isEmpty()) return said(said);
        }
        String f = fold(w.replaceAll("['\\-]", ""));
        if (!f.isEmpty()) out.add(f);
        return out;
    }

    private static String fold(String s) {
        return s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
    }

    /** Words as said ("twenty-five", "o'clock", "zum Beispiel") → tokens: twenty five, oclock, zum beispiel. */
    private static List<String> said(String phrase) {
        List<String> out = new ArrayList<>();
        for (String s : phrase.toLowerCase(Locale.ROOT).replace('’', '\'').split("[\\s-]+")) {
            String f = fold(s.replace("'", ""));
            if (!f.isEmpty()) out.add(f);
        }
        return out;
    }

    /**
     * One or a few written words (from, to: their places in {@link Stories#words}) and the ways they may be
     * said, each a row of tokens; the first is the usual one. Unsure: the app does not know how they are said,
     * so its one way is the words as written, and not hearing them is not counted.
     */
    static final class Reading {
        final int from, to;
        final List<List<String>> ways;
        final boolean unsure;

        Reading(int from, int to, List<List<String>> ways, boolean unsure) {
            this.from = from;
            this.to = to;
            this.ways = ways;
            this.unsure = unsure;
        }
    }

    /** The text cut into readings, covering each of its words once, in order. */
    static List<Reading> readings(String text, Lang lang) {
        return new Reader(text == null ? "" : text, lang).read();
    }

    // the same words as Stories.words, with where they stand, to see the marks between them (". : , % €")
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /** Abbreviations: the letters between the dots, then the ways they are said. */
    private static final String[][] ABBREVIATIONS_DE = {
            {"z b", "zum beispiel"}, {"d h", "das heißt"}, {"usw", "und so weiter"}, {"ca", "circa|zirka"},
            {"dr", "doktor"}, {"nr", "nummer"}, {"bzw", "beziehungsweise"}, {"etc", "et cetera|etcetera"}};
    private static final String[][] ABBREVIATIONS_EN = {
            {"mr", "mister"}, {"mrs", "missus|misses|missis"}, {"dr", "doctor"}, {"e g", "for example|e g"},
            {"i e", "that is|i e"}, {"etc", "et cetera|etcetera"}, {"vs", "versus"}, {"a m", "a m|am"}, {"p m", "p m|pm"}};
    /** English titles are often written without the dot (British usage); they are no other word. */
    private static final Set<String> NO_DOT_EN = new HashSet<>(Arrays.asList("mr", "mrs", "dr"));

    private static final List<String> MONTHS_DE = Arrays.asList("januar", "februar", "maerz", "april", "mai", "juni", "juli",
            "august", "september", "oktober", "november", "dezember");
    private static final List<String> MONTHS_EN = Arrays.asList("january", "february", "march", "april", "may", "june", "july",
            "august", "september", "october", "november", "december");
    /** Words after which a German "3." is the ordinal (am 3., der 3., im 2. Stock). */
    private static final Set<String> BEFORE_ORDINAL = new HashSet<>(Arrays.asList("am", "im", "vom", "zum", "beim", "zur", "der",
            "die", "das", "den", "dem", "des", "ab", "seit", "bis", "jeden", "jede", "jedes"));
    /** Words after which "7.30" is a time, not a decimal. */
    private static final Set<String> BEFORE_TIME = new HashSet<>(Arrays.asList("um", "gegen", "ab", "bis", "at", "until",
            "till", "from", "by", "before", "after", "around"));

    /** Cuts a text into readings, left to right, trying the patterns that span several words first. */
    private static final class Reader {
        final String text;
        final Lang lang;
        final List<String> words = new ArrayList<>();
        final List<Integer> starts = new ArrayList<>(), ends = new ArrayList<>();
        final List<Reading> out = new ArrayList<>();

        Reader(String text, Lang lang) {
            this.text = text;
            this.lang = lang;
            Matcher m = WORD.matcher(text);
            while (m.find()) {
                words.add(m.group());
                starts.add(m.start());
                ends.add(m.end());
            }
        }

        List<Reading> read() {
            int i = 0;
            while (i < words.size()) {
                int n = abbreviation(i);
                if (n == 0 && digits(i)) n = number(i);
                if (n == 0) n = englishOrdinal(i);
                if (n == 0) {
                    if (word(i).matches(".*\\p{N}.*")) unsure(i, i + 1);
                    else add(i, i + 1, one(tokens(words.get(i), lang)));
                    n = 1;
                }
                i += n;
            }
            return out;
        }

        // ---- the text around the words

        int size() {
            return words.size();
        }

        String word(int i) {
            return i >= 0 && i < size() ? words.get(i).toLowerCase(Locale.ROOT) : "";
        }

        boolean digits(int i) {
            return i >= 0 && i < size() && words.get(i).matches("[0-9]+");
        }

        int num(int i) {
            String w = words.get(i);
            return w.length() > 9 ? -1 : Integer.parseInt(w);
        }

        /** What stands between word i and the next (to the end of the text after the last word). */
        String after(int i) {
            return text.substring(ends.get(i), i + 1 < size() ? starts.get(i + 1) : text.length());
        }

        String before(int i) {
            return text.substring(i > 0 ? ends.get(i - 1) : 0, starts.get(i));
        }

        boolean spaceAfter(int i) {
            return i + 1 < size() && after(i).trim().isEmpty() && !after(i).isEmpty();
        }

        void add(int from, int to, List<List<String>> ways, boolean unsure) {
            List<List<String>> clean = new ArrayList<>();
            for (List<String> w : ways) if (!w.isEmpty() && !clean.contains(w)) clean.add(w);
            if (clean.isEmpty()) {
                unsure(from, to);
                return;
            }
            out.add(new Reading(from, to, clean, unsure));
        }

        void add(int from, int to, List<List<String>> ways) {
            add(from, to, ways, false);
        }

        /** The words as written, scored only if heard so. */
        void unsure(int from, int to) {
            List<String> literal = new ArrayList<>();
            for (int i = from; i < to; i++) literal.add(fold(word(i).replaceAll("['’\\-]", "")));
            out.add(new Reading(from, to, one(literal), true));
        }

        // ---- abbreviations

        int abbreviation(int i) {
            for (String[] a : lang == Lang.DE ? ABBREVIATIONS_DE : lang == Lang.EN ? ABBREVIATIONS_EN : new String[0][]) {
                String[] parts = a[0].split(" ");
                int last = i + parts.length - 1;
                if (last >= size()) continue;
                boolean fits = true;
                for (int q = 0; q < parts.length && fits; q++) {
                    fits = word(i + q).equals(parts[q]);
                    // between the letters only a dot and a space: "z. B." and "z.B." but not "z B"
                    if (fits && q < parts.length - 1) fits = after(i + q).matches("\\.\\s?");
                }
                if (!fits) continue;
                boolean dot = after(last).startsWith(".");
                if (!dot && !(lang == Lang.EN && parts.length == 1 && NO_DOT_EN.contains(a[0]))) continue;
                List<List<String>> ways = new ArrayList<>();
                for (String s : a[1].split("\\|")) ways.add(said(s));
                add(i, last + 1, ways);
                return parts.length;
            }
            return 0;
        }

        // ---- numbers

        /** Readings that start at a word of digits: date, time, money, percent, decimal, ordinal, year, number. */
        int number(int i) {
            int n = date(i);
            if (n > 0) return n;
            // "7:30": a time when two digits follow; "2:1" (a score, a ratio) is not
            if (words.get(i).length() <= 2 && after(i).equals(":") && digits(i + 1) && words.get(i + 1).length() == 2
                    && num(i) <= 24 && num(i + 1) <= 59)
                return time(i, num(i), num(i + 1), null);

            char group = lang == Lang.DE ? '.' : ',';
            String whole = words.get(i);
            int last = i;
            boolean grouped = false;
            if (whole.length() <= 3 && !leadingZero(whole))
                while (after(last).equals(String.valueOf(group)) && digits(last + 1) && words.get(last + 1).length() == 3) {
                    whole += words.get(last + 1);
                    last++;
                    grouped = true;
                }
            String frac = null;
            char sep = 0;
            String g = after(last);
            if ((g.equals(",") || g.equals(".")) && digits(last + 1) && words.get(last + 1).length() <= 3
                    && !(after(last + 1).matches("[.,:]") && digits(last + 2))) {
                frac = words.get(last + 1);
                sep = g.charAt(0);
                last++;
            }
            if (whole.length() > 9 || (leadingZero(whole) && frac == null)) return glued(i, last);
            long w = Long.parseLong(whole);

            String currency = currencyBefore(i);
            int to = last + 1;
            if (currency == null) currency = currencyAfter(last);
            if (currency == null && frac != null && spaceAfter(last) && CURRENCY_WORDS.containsKey(word(last + 1))) {
                currency = CURRENCY_WORDS.get(word(last + 1));
                to = last + 2;
            }
            if (currency != null) {
                add(i, to, money(currency, w, frac));
                return to - i;
            }
            if (after(last).trim().startsWith("%")) {
                List<List<String>> ways = new ArrayList<>();
                for (List<String> r : frac == null ? numbers(w, false) : decimal(w, frac, sep))
                    for (String p : lang == Lang.DE ? new String[]{"prozent"} : new String[]{"percent", "per cent"}) ways.add(join(r, said(p)));
                add(i, last + 1, ways);
                return last + 1 - i;
            }
            if (frac != null) {
                // "7.30": a time after "um" / "at" or before "Uhr" / "a.m."; else a decimal or a time
                if (sep == '.' && frac.length() == 2 && w <= 24 && Integer.parseInt(frac) <= 59) {
                    String next = word(last + 1);
                    boolean sure = BEFORE_TIME.contains(word(i - 1)) || next.equals("uhr") || next.equals("am") || next.equals("pm")
                            || ((next.equals("a") || next.equals("p")) && after(last + 1).startsWith("."));
                    return time(i, (int) w, Integer.parseInt(frac), sure ? null : decimal(w, frac, sep));
                }
                // a comma in English is not a decimal point: "3,5" is not sure
                if (lang == Lang.EN && sep == ',') return glued(i, last);
                add(i, last + 1, decimal(w, frac, sep));
                return last + 1 - i;
            }
            if (grouped) {
                add(i, last + 1, numbers(w, false));
                return last + 1 - i;
            }
            int glued = glued(i, i);
            if (glued > 0) return glued;
            if (lang == Lang.DE && after(i).matches("\\.\\s*") && !after(i).isEmpty()) return germanOrdinal(i, w);
            List<List<String>> ways = numbers(w, true);
            // "May 3" is said "May third" as often as "May three"
            if (lang == Lang.EN && MONTHS_EN.contains(word(i - 1)) && w >= 1 && w <= 31 && before(i).trim().isEmpty())
                ways.add(said(Numbers.ordinal(w, Lang.EN)));
            add(i, i + 1, ways);
            return 1;
        }

        boolean leadingZero(String digits) {
            return digits.length() > 1 && digits.charAt(0) == '0';
        }

        /**
         * Numbers written together in a way the app cannot read for sure: a phone number (030 1234), a score
         * or fraction (2:1, 1/2), a sign (+49, -5). From word i on (at least to {@code last}); 0 if none.
         */
        int glued(int i, int last) {
            int k = last;
            while (digits(k + 1) && (spaceAfter(k) || after(k).matches("[^\\p{L}\\p{N}\\s]"))) k++;
            String b = before(i);
            boolean sign = b.endsWith("+") || b.endsWith("-") || b.endsWith("−") || b.endsWith("/") || b.endsWith("#");
            if (k == i && !sign && !leadingZero(words.get(i)) && words.get(i).length() <= 9 && k == last) return 0;
            unsure(i, k + 1);
            return k + 1 - i;
        }

        /** German "3." is "dritte(n)": sure after "am", "der", before a month or a small word; at the end "3" itself. */
        int germanOrdinal(int i, long n) {
            List<List<String>> ways = germanOrdinals(n);
            boolean end = i + 1 >= size();
            String next = words.get(Math.min(i + 1, size() - 1));
            boolean sure = BEFORE_ORDINAL.contains(word(i - 1))
                    || (!end && (MONTHS_DE.contains(fold(word(i + 1))) || Character.isLowerCase(next.charAt(0))));
            if (end && !BEFORE_ORDINAL.contains(word(i - 1))) ways = numbers(n, true);   // "Er ist 3." — the sentence ends
            else if (!sure) ways.addAll(numbers(n, true));                                // either reading is right
            add(i, i + 1, ways);
            return 1;
        }

        List<List<String>> germanOrdinals(long n) {
            List<List<String>> ways = new ArrayList<>();
            String base = Numbers.ordinal(n, Lang.DE);
            // der dritte, am dritten, ein dritter, ein drittes, im dritten
            for (String end : new String[]{"", "n", "r", "s", "m"}) ways.add(said(base + end));
            return ways;
        }

        /** German date "3.5." or "3.5.2024": am dritten fünften / dritten Mai (zweitausendvierundzwanzig). */
        int date(int i) {
            if (lang != Lang.DE || words.get(i).length() > 2 || !after(i).equals(".") || !digits(i + 1)
                    || words.get(i + 1).length() > 2 || !after(i + 1).startsWith(".")) return 0;
            int d = num(i), mo = num(i + 1);
            if (d < 1 || d > 31 || mo < 1 || mo > 12) return 0;
            List<List<String>> months = germanOrdinals(mo);
            months.add(said(MONTHS_DE.get(mo - 1)));
            List<List<String>> ways = cross(germanOrdinals(d), months);
            int to = i + 2;
            if (digits(i + 2) && after(i + 1).matches("\\.\\s?") && (words.get(i + 2).length() == 4 || words.get(i + 2).length() == 2)) {
                long y = num(i + 2);
                List<List<String>> years = numbers(y, true);
                if (y < 100) years.add(said(Numbers.words(2000 + y, Lang.DE)));
                ways = cross(ways, years);
                to = i + 3;
            }
            add(i, to, ways);
            return to - i;
        }

        /** The ways of hour:minute, with the word "Uhr" after it; {@code others}: other readings that are also right. */
        int time(int i, int h, int m, List<List<String>> others) {
            int to = i + 2;
            boolean uhr = lang == Lang.DE && word(i + 2).equals("uhr") && spaceAfter(i + 1);
            if (uhr) to++;
            List<List<String>> ways = new ArrayList<>();
            int h12 = h % 12 == 0 ? 12 : h % 12, next = (h + 1) % 12 == 0 ? 12 : (h + 1) % 12;
            List<Integer> hours = new ArrayList<>(Arrays.asList(h));
            if (h12 != h) hours.add(h12);
            if (lang == Lang.DE) {
                for (int hh : hours) {
                    if (m == 0) {
                        ways.add(said(Numbers.words(hh, lang) + " uhr"));
                        if (!uhr) ways.add(said(Numbers.words(hh, lang)));
                    } else {
                        ways.add(said(Numbers.words(hh, lang) + " uhr " + Numbers.words(m, lang)));
                        ways.add(said(Numbers.words(hh, lang) + " " + Numbers.words(m, lang)));
                    }
                }
                String n = Numbers.words(next, lang), c = Numbers.words(h12, lang);
                switch (m) {
                    case 0: break;
                    case 15: ways.add(said("viertel nach " + c)); ways.add(said("viertel " + n)); break;
                    case 25: ways.add(said("fünf vor halb " + n)); break;
                    case 30: ways.add(said("halb " + n)); break;
                    case 35: ways.add(said("fünf nach halb " + n)); break;
                    case 45: ways.add(said("viertel vor " + n)); ways.add(said("dreiviertel " + n)); break;
                    default:
                        if (m < 30) ways.add(said(Numbers.words(m, lang) + " nach " + c));
                        else ways.add(said(Numbers.words(60 - m, lang) + " vor " + n));
                }
            } else {
                for (int hh : hours) {
                    String c = Numbers.words(hh, lang);
                    if (m == 0) {
                        ways.add(said(c + " o'clock"));
                        ways.add(said(c));
                    } else if (m < 10) {
                        ways.add(said(c + " oh " + Numbers.words(m, lang)));
                        ways.add(said(c + " zero " + Numbers.words(m, lang)));
                    } else ways.add(said(c + " " + Numbers.words(m, lang)));
                }
                String n = Numbers.words(next, lang), c = Numbers.words(h12, lang);
                switch (m) {
                    case 0: break;
                    case 15: ways.add(said("quarter past " + c)); ways.add(said("a quarter past " + c)); break;
                    case 30: ways.add(said("half past " + c)); ways.add(said("half " + c)); break;
                    case 45: ways.add(said("quarter to " + n)); ways.add(said("a quarter to " + n)); break;
                    default:
                        if (m < 30) ways.add(said(Numbers.words(m, lang) + " past " + c));
                        else ways.add(said(Numbers.words(60 - m, lang) + " to " + n));
                }
            }
            if (others != null) ways.addAll(others);
            add(i, to, ways);
            return to - i;
        }

        /** A whole number: its words; a year also as a year (1999 → nineteen ninety-nine); German 1 also "ein". */
        List<List<String>> numbers(long n, boolean year) {
            List<List<String>> ways = new ArrayList<>();
            ways.add(said(Numbers.words(n, lang)));
            if (year && n >= 1000 && n <= 9999) for (String y : Numbers.yearWords(n, lang)) ways.add(said(y));
            // "1 Buch" is said "ein Buch"
            if (lang == Lang.DE && n == 1) for (String e : new String[]{"ein", "eine", "einen", "einem", "einer"}) ways.add(said(e));
            return ways;
        }

        /** 3,5 → drei Komma fünf; 3.5 → three point five (a German "3.5" also "drei Punkt fünf"). */
        List<List<String>> decimal(long w, String frac, char sep) {
            List<List<String>> ways = new ArrayList<>();
            List<String> whole = said(Numbers.words(w, lang));
            List<String> digits = new ArrayList<>();
            for (char c : frac.toCharArray()) digits.addAll(said(Numbers.words(c - '0', lang)));
            if (lang == Lang.DE) {
                ways.add(join(whole, join(said("komma"), digits)));
                if (sep == '.') ways.add(join(whole, join(said("punkt"), digits)));
                // "3,25" is also said "drei Komma fünfundzwanzig"
                if (frac.length() == 2 && frac.charAt(0) != '0') ways.add(join(whole, join(said("komma"), said(Numbers.words(Integer.parseInt(frac), lang)))));
            } else {
                ways.add(join(whole, join(said("point"), digits)));
                if (w == 0) ways.add(join(said("point"), digits));
            }
            return ways;
        }

        /** The ways a sum is said: 5 € → fünf Euro; 3,50 € → drei Euro fünfzig, drei fünfzig; $3.50 → three dollars and fifty cents. */
        List<List<String>> money(String currency, long w, String frac) {
            String[] names, cents;
            if (lang == Lang.DE) {
                names = new String[]{currency.equals("€") ? "euro" : currency.equals("$") ? "dollar" : "pfund"};
                cents = new String[]{currency.equals("£") ? "pence" : "cent"};
            } else {
                names = currency.equals("€") ? new String[]{"euros", "euro"} : currency.equals("$") ? new String[]{"dollars", "dollar"}
                        : new String[]{"pounds", "pound"};
                cents = currency.equals("£") ? new String[]{"pence", "p"} : new String[]{"cents", "cent"};
            }
            List<List<String>> ways = new ArrayList<>();
            List<String> whole = said(Numbers.words(w, lang));
            if (frac == null) {
                for (List<String> r : numbers(w, false)) for (String n : names) ways.add(join(r, said(n)));
                return ways;
            }
            String and = lang == Lang.DE ? "und" : "and";
            if (frac.length() == 2) {
                int c = Integer.parseInt(frac);
                List<String> cw = said(Numbers.words(c, lang));
                for (String n : names) {
                    if (c == 0) ways.add(join(whole, said(n)));
                    else {
                        ways.add(join(whole, join(said(n), cw)));
                        for (String ct : cents) ways.add(join(whole, join(said(n + " " + and), join(cw, said(ct)))));
                    }
                }
                if (c > 0) ways.add(join(whole, cw));
                if (w == 0 && c > 0) for (String ct : cents) ways.add(join(cw, said(ct)));
            }
            for (List<String> d : decimal(w, frac, lang == Lang.DE ? ',' : '.')) for (String n : names) ways.add(join(d, said(n)));
            return ways;
        }

        String currencyBefore(int i) {
            String b = before(i).trim();
            return b.isEmpty() ? null : symbol(b.charAt(b.length() - 1));
        }

        String currencyAfter(int i) {
            String a = after(i).trim();
            return a.isEmpty() ? null : symbol(a.charAt(0));
        }

        String symbol(char c) {
            return c == '€' ? "€" : c == '$' ? "$" : c == '£' ? "£" : null;
        }

        /** English "3rd", "21st": the ordinal's words. */
        int englishOrdinal(int i) {
            Matcher m = Pattern.compile("([0-9]{1,9})(st|nd|rd|th)").matcher(word(i));
            if (lang != Lang.EN || !m.matches()) return 0;
            add(i, i + 1, one(said(Numbers.ordinal(Long.parseLong(m.group(1)), Lang.EN))));
            return 1;
        }
    }

    private static final java.util.Map<String, String> CURRENCY_WORDS = new java.util.HashMap<>();

    static {
        for (String w : new String[]{"euro", "euros", "eur"}) CURRENCY_WORDS.put(w, "€");
        for (String w : new String[]{"dollar", "dollars", "usd"}) CURRENCY_WORDS.put(w, "$");
        for (String w : new String[]{"pfund", "pound", "pounds", "gbp"}) CURRENCY_WORDS.put(w, "£");
    }

    private static List<List<String>> one(List<String> way) {
        List<List<String>> ways = new ArrayList<>();
        ways.add(way);
        return ways;
    }

    private static List<String> join(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static List<List<String>> cross(List<List<String>> a, List<List<String>> b) {
        List<List<String>> out = new ArrayList<>();
        for (List<String> x : a) for (List<String> y : b) out.add(join(x, y));
        return out;
    }
}
