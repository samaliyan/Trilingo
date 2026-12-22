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
 * never counted wrong for a reading the app does not know. But with nothing heard where they stand they were
 * not said, and are missed; and digits heard there must be the digits written ("555-1243" for "555-1234").
 *
 * <p>A number heard must be heard whole: "22", "twenty two", "zwei und zwanzig" said for "2" is another number,
 * not the right one with a word more; so is "halb sieben", "minus drei", "three and a half" for 7 or 3, and
 * "drei Euro fünfzig" for "3 €". So are numbers side by side ("seven thirty" for 7, "2 5" for 25), a decimal
 * ("two point five" for 2) and tens and ones joined by "and" ("twenty and five"), unless each number is written
 * ("1 2 3" for "eins, zwei, drei"); a number said twice ("zwei zwei") costs nothing. Words such as "nach", "to",
 * "and" between two numbers do not make them one ("zwei nach drei" said for "2 oder 3" has both numbers right),
 * unless a time, sum or decimal written there is said with them: then the numbers and those words around it must
 * all be its own ("fünf nach halb acht" is not "7:30" with words more). A number word heard as another number
 * (21 for 29) is wrong, never close; the same number with another ending ("dritte" for "dritten") is close, as
 * any word a sound off. English contractions ("it's", "don't") are the words they stand for, "geht's" is "geht es".
 *
 * <p>How a word is spelled is the recogniser's choice, not the learner's: "seit" for "seid", "to" for "two", "color"
 * for "colour" is right, and another spelling of a name ("Minna") is left out. Words heard besides the
 * sentence's own cost half a word each ("ja", "äh", "so" and a word of the sentence said again are free), and
 * "nicht", "kein", "not" a whole one: the sentence says the opposite then. Pure Java.
 */
final class Shadowing {
    private Shadowing() {}

    /** How a written word was heard. SKIPPED: the app is not sure how it is said, so it is not scored. */
    static final int MISSED = 0, CLOSE = 1, RIGHT = 2, SKIPPED = -1;

    /** A word of a sentence as the shadowing screen marks it: one mark of {@link Result#marks} each, in order. */
    static final Pattern MARKED_WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /**
     * The words of {@code text} marked {@code mark} in {@code marks} (as the screen colours them), in order: said
     * in words for TalkBack, which does not see the colours.
     */
    static List<String> wordsMarked(String text, int[] marks, int mark) {
        List<String> out = new ArrayList<>();
        if (text == null || marks == null) return out;
        Matcher m = MARKED_WORD.matcher(text);
        int i = 0;
        while (m.find() && i < marks.length) if (marks[i++] == mark) out.add(m.group());
        return out;
    }

    static final class Result {
        /** The words of the sentence as they stand ({@link Stories#words}), and how each was heard. */
        final List<String> words;
        final int[] marks;
        /** The recogniser's guess that fitted best. */
        final String heard;
        /**
         * 0 to 100: a right word counts whole, a close one half; a skipped word does not count at all. With no
         * word to count (all skipped) 0, and the try is not {@link #judged}. Below {@link #GOOD} when a nicht, kein
         * or not is missed or too many: the sentence said the opposite, however long it is.
         */
        final int percent;
        /**
         * Whether any word was scored. A sentence the app cannot judge ("B2 C1 3a." heard another way) neither
         * passes nor fails: "xyz" heard must not be 100 %, "be zwei ce eins" (said right) must not be 0 %.
         */
        final boolean judged;
        /** The words heard that are not in the sentence, as the recogniser wrote them. */
        final List<String> extra;
        /** Whether a nicht, kein or not is missed or too many. */
        final boolean opposite;

        Result(List<String> words, int[] marks, String heard) {
            this(words, marks, heard, new ArrayList<>(), false);
        }

        /** {@code opposite}: a nicht, kein or not was heard in the place of another word (keinen for einen). */
        Result(List<String> words, int[] marks, String heard, List<String> extra, boolean opposite) {
            this.words = words;
            this.marks = marks;
            this.heard = heard;
            this.extra = extra;
            int points = 0, counted = 0;
            for (int m : marks)
                if (m != SKIPPED) {
                    points += m;
                    counted++;
                }
            this.judged = counted > 0;
            // a whole word for "not"; the others, however many are heard, never take more than half of what was right
            int others = 0;
            for (String x : extra)
                if (negates(x)) {
                    points -= RIGHT;
                    opposite = true;
                } else others++;
            for (int i = 0; i < marks.length && i < words.size(); i++) opposite |= marks[i] == MISSED && negates(words.get(i));
            this.opposite = opposite;
            points = Math.max(0, points - Math.min(others, points / 2));
            int p = counted == 0 ? 0 : Math.round(points * 50f / counted);
            this.percent = Math.min(opposite ? GOOD - 1 : extra.isEmpty() ? 100 : 99, p);
        }

        /** A guess judged beats one not judged; then the higher score. */
        boolean beats(Result o) {
            return judged != o.judged ? judged : percent > o.percent;
        }

        int count(int mark) {
            int n = 0;
            for (int m : marks) if (m == mark) n++;
            return n;
        }
    }

    /** Whether a word heard makes the sentence say the opposite: nicht, keinen, not, don't. */
    static boolean negates(String word) {
        String w = word.toLowerCase(Locale.ROOT).replace('’', '\'');
        return w.endsWith("n't") || w.matches("kein(e|en|em|er|es)?") || NEGATIONS.contains(w);
    }

    private static final Set<String> NEGATIONS = new HashSet<>(Arrays.asList("nicht", "nichts", "nie", "niemals", "not", "never", "cannot", "dont"));
    /** Heard besides the sentence, these cost nothing: what one says while thinking. */
    private static final Set<String> FILLERS = new HashSet<>(Arrays.asList("aeh", "aehm", "eh", "ehm", "hm", "hmm", "mhm", "ah", "ach", "oh", "ja", "na",
            "so", "also", "tja", "und", "uh", "um", "uhm", "er", "erm", "mm", "well", "yeah", "and", "ok", "okay",
            // with an hour: "at seven o'clock" for "at 7"
            "uhr", "oclock"));

    /** The best score of the guesses (nothing heard, 0 %, when there are none). */
    static Result score(String sentence, List<String> guesses, Lang lang) {
        List<String> words = Stories.words(sentence);
        List<Reading> want = readings(sentence, lang);
        timeWords(want, lang);
        Set<String> joiners = joiners(want, lang);
        Tokens ids = new Tokens();
        Lattice a = new Lattice(want, false, ids, lang, false, null, false);
        boolean noCents = false;
        for (Reading r : want) noCents |= r.noCents;
        // only the sentence's own tokens are ever compared with heard ones: they get the first ids
        int wantIds = ids.size();
        List<String> heard = new ArrayList<>();
        List<Lattice> rows = new ArrayList<>();
        List<List<String>> heardWords = new ArrayList<>();
        if (guesses != null)
            for (String g : guesses) {
                if (g == null) continue;
                String h = g.trim();
                Reader reader = new Reader(h, lang, true);
                List<Reading> got = reader.read();
                // a long text full of numbers: each reading said its usual way only, to bound the work (not even
                // built every way when its usual ways alone are too many)
                long usual = 1;
                for (Reading r : got) usual += r.ways.get(0).size();
                Lattice b = (long) a.nodes * usual > MAX_CELLS ? null : new Lattice(got, false, ids, lang, true, joiners, noCents);
                if (b == null || (long) a.nodes * b.nodes > MAX_CELLS) b = new Lattice(got, true, ids, lang, true, joiners, noCents);
                heard.add(h);
                rows.add(b);
                heardWords.add(reader.words);
            }
        // scored against nothing, so that what cannot be read is still left out rather than missed
        if (heard.isEmpty()) {
            heard.add("");
            rows.add(new Lattice(new ArrayList<>(), false, ids, lang, true, joiners, noCents));
            heardWords.add(new ArrayList<>());
        }
        a.pairs(ids, ids.size());
        Aligner al = new Aligner(a, want, words.size(), ids, wantIds, lang);
        Result best = null;
        for (int k = 0; k < rows.size(); k++) {
            Lattice b = rows.get(k);
            b.pairs(ids, wantIds);
            int[] marks = al.align(b);
            List<String> extra = al.extra(b, heardWords.get(k));
            Result r = new Result(words, marks, heard.get(k), extra, al.denied);
            if (best == null || r.beats(best)) best = r;
            if (best.judged && best.percent == 100) break;      // none can do better
        }
        return best;
    }

    /**
     * Times written in words or with a word after the number ("7 Uhr", "7 o'clock", "halb acht", "Viertel nach
     * 8", "quarter to seven"): readings that a run of numbers heard around them must be all their own, as a
     * time written in digits ("fünf nach halb acht" is not "halb acht", "sieben Uhr dreißig" not "7 Uhr").
     */
    static void timeWords(List<Reading> rs, Lang lang) {
        String hour = lang == Lang.DE ? "uhr" : "oclock";
        for (int k = 0; k < rs.size(); k++) {
            Reading r = rs.get(k);
            String t = single(r);
            if (isNumber(r, lang) && k + 1 < rs.size() && hour.equals(single(rs.get(k + 1)))) {
                r.compound = true;
                rs.get(k + 1).compound = true;
            }
            if (t == null || !(lang == Lang.DE ? t.equals("halb") || t.equals("viertel") || t.equals("dreiviertel")
                    : lang == Lang.EN && (t.equals("half") || t.equals("quarter")))) continue;
            int j = k + 1;
            if (j < rs.size() && !t.equals("halb") && !t.equals("dreiviertel") && single(rs.get(j)) != null
                    && BEFORE_NUMBER_LINK.contains(single(rs.get(j)))) j++;
            if (j < rs.size() && isNumber(rs.get(j), lang)) for (int q = k; q <= j; q++) rs.get(q).compound = true;
        }
    }

    /** The one token of a reading of one word said one way (null if it is not such). */
    private static String single(Reading r) {
        return r.unsure || r.ways.size() != 1 || r.ways.get(0).size() != 1 ? null : r.ways.get(0).get(0);
    }

    private static boolean isNumber(Reading r, Lang lang) {
        String t = single(r);
        return !r.unsure && (r.value >= 0 || t != null && numberWord(t, lang));
    }

    /**
     * Whether a written reading says a number: digits (a number, time, date, sum, percent, "3rd"), a time in
     * words, or number words ("seven", "twenty-five"). Not a word the app is not sure how to say ("B2").
     */
    static boolean writtenNumber(Reading r, Lang lang) {
        if (r.unsure) return false;
        if (r.compound || r.number) return true;
        for (String t : r.ways.get(0)) if (!numberWord(t, lang)) return false;
        return true;
    }

    /**
     * The words the sentence's times, sums, decimals are said with, besides numbers ("halb", "Uhr", "Euro",
     * "Komma"; with "halb" also "nach", "vor": "fünf nach halb acht"); null when it has none of them.
     */
    static Set<String> joiners(List<Reading> rs, Lang lang) {
        Set<String> j = null;
        for (Reading r : rs) {
            if (!r.compound) continue;
            if (j == null) j = new HashSet<>();
            for (List<String> way : r.ways) for (String t : way) if (!numberWord(t, lang)) j.add(t);
        }
        if (j != null && j.contains("halb")) j.addAll(Arrays.asList("nach", "vor"));
        return j;
    }

    static Result scoreOne(String sentence, String heard, Lang lang) {
        return score(sentence, java.util.Collections.singletonList(heard == null ? "" : heard), lang);
    }

    /**
     * Each written word right when a guess has it as written, else missed: what the screen shows should
     * {@link #score} ever fail (it should not), so that a try is never lost to a crash.
     */
    static Result plain(String sentence, List<String> guesses, Lang lang) {
        List<String> words = Stories.words(sentence == null ? "" : sentence);
        Result best = null;
        if (guesses != null)
            for (String g : guesses) {
                if (g == null) continue;
                Set<String> got = new HashSet<>();
                for (String w : Stories.words(g)) got.add(fold(w.toLowerCase(Locale.ROOT)));
                int[] marks = new int[words.size()];
                for (int i = 0; i < marks.length; i++) marks[i] = got.contains(fold(words.get(i).toLowerCase(Locale.ROOT))) ? RIGHT : MISSED;
                Result r = new Result(words, marks, g.trim());
                if (best == null || r.beats(best)) best = r;
            }
        return best != null ? best : new Result(words, new int[words.size()], "");
    }

    /** Above this a sentence counts as said right (for the progress page and the round's summary). */
    static final int GOOD = 70;

    /** The verdict on a score: 3 excellent (90 and up), 2 good (70), 1 almost (40), 0 try again. */
    static int band(int percent) {
        return percent >= 90 ? 3 : percent >= GOOD ? 2 : percent >= 40 ? 1 : 0;
    }

    /**
     * Above this many cells (sentence nodes times heard nodes) a heard text is read its usual way only. A
     * sentence of twelve words with a date, a time and a sum has some 200 nodes; a heard text as long has as
     * many: 40 000. Only a heard text far longer than anything said in one breath comes near the limit.
     */
    private static final int MAX_CELLS = 400_000;

    /** Points of a right and of a close token; a written token not heard costs 1, so the shorter fitting way wins. */
    private static final int POINT = 1000;

    private static int value(int mark) {
        return mark * POINT;
    }

    /** Each different token as a number, so that comparing two is comparing numbers (and their likeness is looked up once). */
    private static final class Tokens {
        final java.util.Map<String, Integer> ids = new java.util.HashMap<>();
        final List<String> all = new ArrayList<>();

        int id(String t) {
            Integer i = ids.get(t);
            if (i == null) {
                ids.put(t, i = all.size());
                all.add(t);
            }
            return i;
        }

        int find(String t) {
            Integer i = ids.get(t);
            return i == null ? -1 : i;
        }

        int size() {
            return all.size();
        }

        /** 1: the token is a number word or digits, 2: it is not; 0: not yet known. */
        private byte[] number = new byte[16];

        boolean number(int id, Lang lang) {
            if (id >= number.length) number = Arrays.copyOf(number, Math.max(id + 1, number.length * 2));
            if (number[id] == 0) number[id] = (byte) (numberWord(all.get(id), lang) ? 1 : 2);
            return number[id] == 1;
        }

        /** The value of each token said as a number (-1: unknown), looked up once. */
        private long[] values = new long[0];
        private boolean[] valued = new boolean[0];

        long value(int id, Lang lang) {
            if (id >= values.length) {
                int c = Math.max(id + 1, values.length * 2);
                values = Arrays.copyOf(values, c);
                valued = Arrays.copyOf(valued, c);
            }
            if (!valued[id]) {
                values[id] = tokenValue(all.get(id), lang);
                valued[id] = true;
            }
            return values[id];
        }
    }

    /** The number words of a language as tokens, with their values: built once. */
    private static final class NumberWords {
        /** Cardinals and ordinals of 0 … 999 as one token each (twentyfive, dritten), and hundred, tausend … */
        final java.util.Map<String, Long> all = new java.util.HashMap<>();
        /** The cardinals below 100 as one token each: what German compounds are made of. */
        final java.util.Map<String, Long> small = new java.util.HashMap<>();
        /** English numbers of two words heard as one token (twentyfive, twentyfirst) → the words. */
        final java.util.Map<String, List<String>> split = new java.util.HashMap<>();
        /** English ordinal words → the cardinal word they end in (first → one, twentieth → twenty). */
        final java.util.Map<String, String> cardinalOf = new java.util.HashMap<>();

        NumberWords(Lang lang) {
            for (long n = 0; n < 1000; n++) {
                List<String> c = said(Numbers.words(n, lang)), o = n > 0 ? said(Numbers.ordinal(n, lang)) : new ArrayList<>();
                String cj = String.join("", c), oj = String.join("", o);
                all.putIfAbsent(cj, n);
                if (!o.isEmpty()) all.putIfAbsent(oj, n);
                if (lang == Lang.DE && !o.isEmpty()) for (String end : new String[]{"n", "r", "s", "m"}) all.putIfAbsent(oj + end, n);
                if (n < 100) {
                    small.put(cj, n);
                    if (c.size() > 1) split.put(cj, c);
                    if (o.size() > 1) split.put(oj, o);
                    if (!o.isEmpty()) cardinalOf.put(o.get(o.size() - 1), c.get(c.size() - 1));
                }
            }
            long[] big = {100, 1000, 1_000_000};
            String[][] words = {{"hundred", "hundert", "hundredth"}, {"thousand", "tausend", "thousandth"}, {"million", "millionen", "millionth"}};
            for (int k = 0; k < big.length; k++) for (String w : words[k]) all.putIfAbsent(w, big[k]);
            cardinalOf.put("hundredth", "hundred");
            cardinalOf.put("thousandth", "thousand");
            cardinalOf.put("millionth", "million");
        }
    }

    private static final java.util.Map<Lang, NumberWords> NUMBER_VALUES = new java.util.concurrent.ConcurrentHashMap<>();

    private static NumberWords numberWords(Lang lang) {
        NumberWords w = NUMBER_VALUES.get(lang);
        if (w == null) NUMBER_VALUES.put(lang, w = new NumberWords(lang));
        return w;
    }

    /**
     * The value of a token said as a number: digits, a number word or an ordinal ("dritten" 3,
     * "zweitausendvierundzwanzig" 2024, "twentyfirst" 21); -1 when it is none the app knows.
     */
    static long tokenValue(String t, Lang lang) {
        if (t.isEmpty()) return -1;
        if (t.chars().allMatch(c -> c >= '0' && c <= '9')) return t.length() > 18 ? -1 : Long.parseLong(t);
        NumberWords w = numberWords(lang);
        Long v = w.all.get(t);
        if (v != null) return v;
        if (lang != Lang.DE) return -1;
        long g = germanValue(t, w.small);
        if (g >= 0) return g;
        for (String end : new String[]{"stem", "sten", "ster", "stes", "ste"})
            if (t.endsWith(end) && (g = germanValue(t.substring(0, t.length() - end.length()), w.small)) >= 0) return g;
        return -1;
    }

    /** [x]tausend[y] with x and y below 1000, or [x]hundert[y] (neunzehnhundert): the value, or -1. */
    private static long germanValue(String t, java.util.Map<String, Long> small) {
        int k = t.indexOf("tausend");
        if (k < 0) return germanHundredsValue(t, small);
        String head = t.substring(0, k), tail = t.substring(k + "tausend".length());
        long h = head.isEmpty() || head.equals("ein") ? 1 : germanHundredsValue(head, small);
        long r = tail.isEmpty() ? 0 : germanHundredsValue(tail, small);
        return h < 1 || h > 999 || r < 0 || r > 999 ? -1 : h * 1000 + r;
    }

    private static long germanHundredsValue(String t, java.util.Map<String, Long> small) {
        Long v = small.get(t);
        if (v != null) return v;
        int k = t.indexOf("hundert");
        if (k < 0) return -1;
        String head = t.substring(0, k), tail = t.substring(k + "hundert".length());
        Long h = head.isEmpty() || head.equals("ein") ? Long.valueOf(1) : small.get(head);
        Long r = tail.isEmpty() ? Long.valueOf(0) : small.get(tail);
        return h == null || h < 1 || r == null ? -1 : h * 100 + r;
    }

    /**
     * The value of number words heard in a row as one number ("zwei und zwanzig" 22, "a hundred and two" 102,
     * "twenty first" 21), or -1 when they are not one number ("zwei zwei", "two and three", "nineteen ninety").
     */
    static long numberValue(List<String> tokens, Lang lang) {
        if (tokens.size() == 1) return tokenValue(tokens.get(0), lang);
        if (lang == Lang.DE) return tokenValue(String.join("", tokens), lang);
        if (lang != Lang.EN) return -1;
        NumberWords w = numberWords(lang);
        List<String> words = new ArrayList<>();
        for (String t : tokens) {
            List<String> parts = w.split.get(t);
            if (parts != null) words.addAll(parts);
            else words.add(t);
        }
        // an ordinal at the end is the number it ends: twenty first → twenty one
        String last = words.get(words.size() - 1), card = w.cardinalOf.get(last);
        if (card != null) words.set(words.size() - 1, card);
        return Numbers.ofEnglish(String.join(" ", words));
    }

    /** Number words of 0 … 99 (and their ordinals) as tokens, per language: built once (larger ones are made of them). */
    private static final java.util.Map<Lang, Set<String>> NUMBER_WORDS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Whether a token is a number: digits, a number word ("acht", "twenty", "hundred", "zweitausendvier") or an
     * ordinal ("dritten", "twenty-first" → first). Such a token said a sound off is another number, and one
     * heard next to a number is part of it.
     */
    static boolean numberWord(String t, Lang lang) {
        if (t.isEmpty()) return false;
        if (t.chars().allMatch(Character::isDigit)) return true;
        Set<String> known = NUMBER_WORDS.get(lang);
        if (known == null) {
            known = new HashSet<>();
            for (long n = 0; n < 100; n++) {
                List<String> c = said(Numbers.words(n, lang)), o = n > 0 ? said(Numbers.ordinal(n, lang)) : new ArrayList<>();
                known.addAll(c);
                known.addAll(o);
                // "twenty-one" heard as one word is one token: twentyone, twentyfirst
                known.add(String.join("", c));
                if (!o.isEmpty()) known.add(String.join("", o));
                if (lang == Lang.DE) for (String x : o) for (String end : new String[]{"n", "r", "s", "m"}) known.add(x + end);
            }
            known.addAll(Arrays.asList("hundred", "thousand", "million", "hundredth", "thousandth", "millionth", "hundert", "tausend",
                    "millionen"));
            NUMBER_WORDS.put(lang, known);
        }
        if (known.contains(t)) return true;
        if (lang != Lang.DE || t.length() < 6) return false;
        // longer German words, one token: dreihundert, zweitausendvierundzwanzig, zweitausendvierundzwanzigsten
        if (germanThousands(t, known)) return true;
        for (String end : new String[]{"stem", "sten", "ster", "stes", "ste"})
            if (t.endsWith(end) && germanThousands(t.substring(0, t.length() - end.length()), known)) return true;
        return false;
    }

    /** [x]tausend[y], x and y each a German number below 1000 (or ein / nothing). Built from the words below 100. */
    private static boolean germanThousands(String t, Set<String> small) {
        int k = t.indexOf("tausend");
        if (k < 0) return germanHundreds(t, small);
        String head = t.substring(0, k), tail = t.substring(k + "tausend".length());
        return (head.isEmpty() || head.equals("ein") || germanHundreds(head, small)) && (tail.isEmpty() || germanHundreds(tail, small));
    }

    /** [x]hundert[y] (neunzehnhundert, hundertdritten) or a word below 100. */
    private static boolean germanHundreds(String t, Set<String> small) {
        if (small.contains(t)) return true;
        int k = t.indexOf("hundert");
        if (k < 0) return false;
        String head = t.substring(0, k), tail = t.substring(k + "hundert".length());
        return (head.isEmpty() || head.equals("ein") || small.contains(head)) && (tail.isEmpty() || small.contains(tail));
    }

    /**
     * Words before a number that make it another time or number: "halb acht" is 7:30, "Viertel nach acht"
     * 8:15, "quarter to seven" 6:45, "minus drei" not 3. Heard so, they are part of the number heard.
     */
    private static final Set<String> BEFORE_NUMBER = new HashSet<>(Arrays.asList("halb", "viertel", "dreiviertel", "minus", "half",
            "quarter", "negative"));
    /**
     * After "Viertel", "half", "quarter" these may stand before the number: "Viertel nach acht", "half past seven",
     * and in American English "a quarter after eight", "a quarter of nine", "quarter till nine".
     */
    private static final Set<String> BEFORE_NUMBER_LINK = new HashSet<>(Arrays.asList("nach", "vor", "past", "to", "after", "of", "till"));
    /** A sign said before digits ("plus 49", "minus 5"): no other way of saying the digits. */
    private static final Set<String> SIGN_WORDS = new HashSet<>(Arrays.asList("plus", "minus", "negative"));
    private static final Set<String> CENT_WORDS = new HashSet<>(Arrays.asList("cent", "cents", "pence", "p"));
    /** Decimal points said: after one, single digits side by side are one number ("zwei Komma fünf fünf"). */
    private static final Set<String> POINTS = new HashSet<>(Arrays.asList("komma", "punkt", "point"));

    /**
     * The readings of a text as one graph: from a node a token leads to the next; each way of a reading is a
     * path from the node before it to the node after it (ways that start alike share their start). So every
     * choice of ways of all readings is a path, and no choice needs to be listed: 1 Brot, 1 Ei, 1 Apfel heard
     * (six ways each) is 18 paths side by side, not 216 texts. Nodes are numbered so that a token always leads
     * to a higher one; node 0 is the start, the last node the end.
     */
    private static final class Lattice {
        int nodes = 1, edges, start;
        int[] to = new int[16], tok = new int[16], owner = new int[16], reading = new int[16];
        int[][] out;
        /**
         * Heard: a number is heard whole or not at all; its tokens are not skipped one by one (22 is not 2 with an
         * extra "twenty", "halb acht" not 8 with an extra "halb"); {@link #jump} skips it all at once. Per edge:
         * whether it is in such a number.
         */
        boolean[] whole;
        /** Heard, per node: where a number heard that starts here ends (-1: none starts here). */
        int[] jump;
        /**
         * Written, per edge: whether it says a number: a time, sum, decimal, length, a time in words ("7 Uhr"), or
         * a plain number in digits or words. A number written must have a run of heard numbers it says part of all
         * to itself ({@link #soft}): "seven thirty" is not "7" with a word more.
         */
        boolean[] numeric;
        boolean anyNumeric;
        /**
         * Heard, per edge: whether it is in a run of numbers side by side ("sieben dreißig", "twenty five", "2
         * 5"), or joined by a decimal point ("two point five"), "oh" ("twelve oh five"), "and" between tens and
         * ones ("twenty and five"), or words the sentence's times, sums and decimals are said with ("fünf nach halb
         * acht"). A token of a run may be skipped only if no written number says any of it; tokens other written
         * words say are free ("seven to half past seven" for "7 to 7:30").
         */
        boolean[] soft;
        /** Heard, per node: whether it lies inside a run (not at its start or end). */
        boolean[] inside;
        /** Heard: whether there is any run. */
        boolean anyInside;
        /** Heard, per node: whether the number that starts here (its {@link #jump}) is part of a run. */
        boolean[] softJump;
        /** Node numbers before merging → after. */
        private int[] renumber;
        /** Per reading: the node it starts at and the node it ends at (after merging). */
        int[] readingFrom, readingTo;
        /** Written, per node: whether a word the app is not sure how to say starts or goes on from it. */
        boolean[] unsureFrom;
        /** The readings the graph was made of. */
        final List<Reading> readings;
        /** For each node, the two tokens in a row whose joined form is a known token: that token, the end node, the two edges. */
        int[][] pairTok, pairEnd, pairFirst, pairSecond;

        /**
         * A text's graph. Heard ({@code heard}): its numbers are found, and the runs joined by {@code joiners}
         * (the words the sentence's times, sums and decimals are said with; null when it has none). With
         * {@code noCents} (a sum without cents written) a number heard after a currency is part of the sum.
         */
        Lattice(List<Reading> readings, boolean firstOnly, Tokens ids, Lang lang, boolean heard, Set<String> joiners, boolean noCents) {
            int[] from = new int[16];
            int[] starts = new int[readings.size()], ends = new int[readings.size()];
            for (int u = 0; u < readings.size(); u++) {
                Reading r = readings.get(u);
                int s = nodes - 1, firstEdge = edges;
                starts[u] = s;
                java.util.Map<Long, Integer> next = new java.util.HashMap<>();
                Set<Long> last = new HashSet<>();
                for (int w = 0; w < (firstOnly ? 1 : r.ways.size()); w++) {
                    List<String> t = r.ways.get(w);
                    int[] o = r.owners.get(w);
                    int at = s;
                    for (int p = 0; p < t.size(); p++) {
                        int id = ids.id(t.get(p)), own = o == null ? -1 : o[p];
                        long key = ((long) at << 42) | ((long) id << 21) | (own + 1);
                        boolean end = p == t.size() - 1;
                        Integer n = end ? null : next.get(key);
                        if (end && !last.add(key)) break;                     // the same way twice
                        if (n == null) {
                            if (edges == to.length) {
                                int c = edges * 2;
                                from = Arrays.copyOf(from, c);
                                to = Arrays.copyOf(to, c);
                                tok = Arrays.copyOf(tok, c);
                                owner = Arrays.copyOf(owner, c);
                                reading = Arrays.copyOf(reading, c);
                            }
                            from[edges] = at;
                            to[edges] = end ? -1 : nodes;            // -1: the reading's end, numbered once all its ways are in
                            tok[edges] = id;
                            owner[edges] = own;
                            reading[edges] = u;
                            edges++;
                            if (!end) next.put(key, n = nodes++);
                        }
                        if (!end) at = n;
                    }
                }
                int e = nodes++;
                ends[u] = e;
                for (int d = firstEdge; d < edges; d++) if (to[d] == -1) to[d] = e;
            }
            outEdges(from);
            merge();
            this.readings = readings;
            readingFrom = new int[readings.size()];
            readingTo = new int[readings.size()];
            for (int u = 0; u < readings.size(); u++) {
                readingFrom[u] = renumber[starts[u]];
                readingTo[u] = renumber[ends[u]];
            }
            numeric = new boolean[edges];
            unsureFrom = new boolean[nodes];
            for (int x = 0; x < nodes; x++) for (int d : out[x]) unsureFrom[x] |= readings.get(reading[d]).unsure;
            for (int d = 0; d < edges; d++) anyNumeric |= numeric[d] = !heard && writtenNumber(readings.get(reading[d]), lang);
            whole = new boolean[edges];
            jump = new int[nodes];
            Arrays.fill(jump, -1);
            if (heard) numbers(readings, starts, ends, ids, lang, joiners, noCents);
        }

        /**
         * Finds the numbers heard and marks their edges {@link #whole}: digits ("22", "7:35", "3,55 €"), or
         * number words in a row that make one number ("zwei und zwanzig", "a hundred and two"), with the words
         * that make them another ("halb", "Viertel nach", "quarter to", "minus" before; "and a half", "einhalb"
         * after; when a sum without cents is written, a number after a currency: "drei Euro fünfzig"). Then,
         * with {@code joiners}, the runs.
         */
        private void numbers(List<Reading> readings, int[] starts, int[] ends, Tokens ids, Lang lang, Set<String> joiners,
                             boolean noCents) {
            int n = readings.size();
            String[] one = new String[n];
            boolean[] digits = new boolean[n], word = new boolean[n];
            for (int u = 0; u < n; u++) {
                Reading r = readings.get(u);
                digits[u] = r.number && !r.unsure;
                if (!r.unsure && r.ways.size() == 1 && r.ways.get(0).size() == 1) one[u] = r.ways.get(0).get(0);
                word[u] = !digits[u] && one[u] != null && ids.number(ids.id(one[u]), lang);
            }
            // the numbers: digits, or the longest row of number words (with und / and / a) that is one number
            int[] numberEnd = new int[n];
            long[] numberValue = new long[n];
            Arrays.fill(numberEnd, -1);
            for (int u = 0; u < n; ) {
                int end = -1;
                long v = -1;
                if (digits[u]) {
                    end = u;
                    v = readings.get(u).value;
                } else if (word[u] || opener(one[u], lang)) {
                    List<String> t = new ArrayList<>();
                    for (int k = u; k < n && k - u < 12; k++) {
                        boolean link = k == u ? opener(one[k], lang) : "und".equals(one[k]) && lang == Lang.DE || "and".equals(one[k]) && lang == Lang.EN;
                        if (!word[k] && !link) break;
                        t.add(one[k]);
                        long p;
                        if (word[k] && (p = numberValue(t, lang)) >= 0) {
                            end = k;
                            v = p;
                        }
                    }
                    if (end < 0 && word[u]) {
                        end = u;
                        v = tokenValue(one[u], lang);
                    }
                }
                if (end < 0) {
                    u++;
                    continue;
                }
                numberEnd[u] = end;
                numberValue[u] = v;
                u = end + 1;
            }
            // each number with the words that make it another: from, to, value (-1: not a plain number)
            List<long[]> heard = new ArrayList<>();
            int done = -1;
            for (int u = 0; u < n; u++) {
                if (numberEnd[u] < 0) continue;
                int s = u, e = numberEnd[u];
                long v = numberValue[u];
                int p = s - 1;
                if (p > done && one[p] != null) {
                    if (BEFORE_NUMBER.contains(one[p])) s = p;
                    else if (BEFORE_NUMBER_LINK.contains(one[p]) && p - 1 > done && one[p - 1] != null
                            && (one[p - 1].equals("viertel") || one[p - 1].equals("half") || one[p - 1].equals("quarter")))
                        s = p - 1;
                }
                int after = half(one, e, lang);
                // a sum heard with a number after its currency (and, und; Cent, cents): more than the sum without cents
                int c = !noCents ? -1 : after == e && e + 1 < n && one[e + 1] != null && CURRENCY_WORDS.containsKey(one[e + 1]) ? e + 1
                        : after == e && digits[e] && endsInCurrency(readings.get(e)) ? e : -1;
                if (c >= 0) {
                    int k = c + 1;
                    if (k < n && ("und".equals(one[k]) || "and".equals(one[k]))) k++;
                    if (k < n && numberEnd[k] >= 0) {
                        after = numberEnd[k];
                        if (after + 1 < n && one[after + 1] != null && CENT_WORDS.contains(one[after + 1])) after++;
                    }
                }
                if (s != u || after != e) v = -1;
                heard.add(new long[]{s, after, v});
                done = after;
                u = after;
            }
            boolean[] in = new boolean[n];
            for (long[] h : heard) {
                for (int k = (int) h[0]; k <= h[1]; k++) in[k] = true;
                jump[renumber[starts[(int) h[0]]]] = renumber[ends[(int) h[1]]];
            }
            for (int d = 0; d < edges; d++) whole[d] = in[reading[d]];
            runs(readings, starts, ends, heard, one, joiners, lang);
        }

        /** "a hundred", "ein tausend": a word that may open a number of several words. */
        private static boolean opener(String t, Lang lang) {
            return t != null && (lang == Lang.EN ? t.equals("a") : lang == Lang.DE && (t.equals("ein") || t.equals("eine")));
        }

        /** The end of a number heard at {@code e} with a half after it: "three and a half", "drei einhalb". */
        private static int half(String[] one, int e, Lang lang) {
            String[] after = new String[3];
            for (int k = 0; k < 3; k++) after[k] = e + 1 + k < one.length ? one[e + 1 + k] : null;
            if (lang == Lang.EN) return "and".equals(after[0]) && "a".equals(after[1]) && "half".equals(after[2]) ? e + 3 : e;
            if (lang != Lang.DE) return e;
            if ("einhalb".equals(after[0])) return e + 1;
            if ("und".equals(after[0]) && "einhalb".equals(after[1])) return e + 2;
            return "und".equals(after[0]) && "ein".equals(after[1]) && "halb".equals(after[2]) ? e + 3 : e;
        }

        private static boolean endsInCurrency(Reading r) {
            List<String> w = r.ways.get(0);
            return CURRENCY_WORDS.containsKey(w.get(w.size() - 1));
        }

        /**
         * The runs of numbers heard: side by side ("sieben dreißig", "zwanzig fünf", "7 30", "2 5"; after a point
         * only digits, "zwei Komma fünf fünf"), or joined by a decimal point, by "oh" before a digit, by "and" /
         * "und" between tens and ones ("twenty and five"), or by {@code joiners} (null: none), the words the
         * sentence's times, sums and decimals are said with ("fünf nach halb acht"). A number said twice side by
         * side ("zwei zwei") is no run: saying a number again costs nothing.
         */
        private void runs(List<Reading> readings, int[] starts, int[] ends, List<long[]> heard, String[] one, Set<String> joiners,
                          Lang lang) {
            int n = readings.size();
            int[] runEnd = new int[n];
            Arrays.fill(runEnd, -1);
            for (int i = 0; i < heard.size(); ) {
                int last = i;
                boolean point = false;
                for (int j = i + 1; j < heard.size(); j++) {
                    long[] p = heard.get(j - 1), q = heard.get(j);
                    boolean joined = true, pt = point;
                    for (int k = (int) p[1] + 1; k < q[0] && joined; k++) {
                        String t = one[k];
                        boolean gap1 = q[0] - p[1] == 2;
                        joined = t != null && !readings.get(k).unsure && (joiners != null && joiners.contains(t) || POINTS.contains(t)
                                || gap1 && lang == Lang.EN && t.equals("oh") && q[2] >= 1 && q[2] <= 9
                                || gap1 && (t.equals("and") || t.equals("und")) && p[2] >= 20 && p[2] <= 90 && p[2] % 10 == 0 && q[2] >= 1 && q[2] <= 9);
                        if (joined && POINTS.contains(t)) pt = true;
                    }
                    if (!joined) break;
                    // side by side: after the point only digits; else a plain number after a plain number, or minutes or
                    // cents after a time or sum ("halb acht zwanzig"). One said twice is no run; "1 3,50 €" is a number
                    // and a sum, and "3,50 € 1" a sum and a number: neither is more of the other
                    if (p[1] + 1 == q[0] && (pt ? !(q[2] >= 0 && q[2] <= 9)
                            : q[2] < 0 || p[2] < 0 && !(q[2] >= 10 && q[2] <= 99) || same(readings, p, q))) break;
                    point = pt;
                    last = j;
                }
                if (last > i) {
                    int e = (int) heard.get(last)[1];
                    for (int k = (int) heard.get(i)[0]; k <= e; k++) runEnd[k] = renumber[ends[e]];
                }
                i = last + 1;
            }
            soft = new boolean[edges];
            inside = new boolean[nodes];
            softJump = new boolean[nodes];
            for (int d = 0; d < edges; d++) {
                int r = runEnd[reading[d]];
                if (r < 0) continue;
                soft[d] = true;
                if (to[d] != r) anyInside = inside[to[d]] = true;
            }
            for (long[] h : heard) if (runEnd[(int) h[0]] >= 0) softJump[renumber[starts[(int) h[0]]]] = true;
        }

        /** Whether two numbers heard are said alike (a number said twice). */
        private static boolean same(List<Reading> readings, long[] p, long[] q) {
            if (p[1] - p[0] != q[1] - q[0]) return false;
            for (int k = 0; k <= p[1] - p[0]; k++)
                if (!readings.get((int) p[0] + k).ways.get(0).equals(readings.get((int) q[0] + k).ways.get(0))) return false;
            return true;
        }

        private void outEdges(int[] from) {
            int[] count = new int[nodes];
            for (int d = 0; d < edges; d++) count[from[d]]++;
            out = new int[nodes][];
            for (int x = 0; x < nodes; x++) out[x] = new int[count[x]];
            Arrays.fill(count, 0);
            for (int d = 0; d < edges; d++) out[from[d]][count[from[d]]++] = d;
        }

        /**
         * Nodes from which the same tokens lead on alike become one: a date's 5 ways of the day times 6 of the
         * month times 4 of the year are 15 tokens side by side, not 120 paths. Each node is merged into the
         * highest of its kind, so a token still leads to a higher node.
         */
        private void merge() {
            int[] same = new int[nodes];
            java.util.Map<String, Integer> kinds = new java.util.HashMap<>();
            StringBuilder b = new StringBuilder();
            for (int x = nodes - 1; x >= 0; x--) {
                long[] keys = new long[out[x].length];
                for (int q = 0; q < keys.length; q++) {
                    int d = out[x][q];
                    keys[q] = ((long) same[to[d]] << 42) | ((long) tok[d] << 21) | (owner[d] + 1);
                }
                Arrays.sort(keys);
                b.setLength(0);
                for (long k : keys) b.append(k).append(' ');
                // the reading too: its tokens' marks go to its words
                if (keys.length > 0) b.append('r').append(reading[out[x][0]]);
                Integer n = kinds.get(b.toString());
                if (n == null) kinds.put(b.toString(), n = x);
                same[x] = n;
            }
            int[] number = new int[nodes];
            int kept = 0;
            for (int x = 0; x < nodes; x++) if (same[x] == x) number[x] = kept++;
            int[] from = new int[edges], oldTo = to.clone(), oldTok = tok.clone(), oldOwner = owner.clone(), oldReading = reading.clone();
            int e = 0;
            for (int x = 0; x < nodes; x++) {
                if (same[x] != x) continue;
                // two tokens alike from here that now lead to the same node are one
                Set<Long> seen = new HashSet<>();
                for (int d : out[x]) {
                    if (!seen.add(((long) same[oldTo[d]] << 42) | ((long) oldTok[d] << 21) | (oldOwner[d] + 1))) continue;
                    from[e] = number[x];
                    to[e] = number[same[oldTo[d]]];
                    tok[e] = oldTok[d];
                    owner[e] = oldOwner[d];
                    reading[e] = oldReading[d];
                    e++;
                }
            }
            start = number[same[0]];
            renumber = new int[nodes];
            for (int x = 0; x < nodes; x++) renumber[x] = number[same[x]];
            nodes = kept;
            edges = e;
            outEdges(from);
        }

        /** Finds the pairs of tokens in a row whose joined form is a token with an id below {@code limit}. */
        void pairs(Tokens ids, int limit) {
            pairTok = new int[nodes][];
            pairEnd = new int[nodes][];
            pairFirst = new int[nodes][];
            pairSecond = new int[nodes][];
            int[] t = new int[8], e = new int[8], f = new int[8], g = new int[8];
            for (int x = 0; x < nodes; x++) {
                int n = 0;
                for (int d1 : out[x])
                    for (int d2 : out[to[d1]]) {
                        String t1 = ids.all.get(tok[d1]), t2 = ids.all.get(tok[d2]);
                        // two numbers in digits are two numbers: "2 5" is not 25, "2:1" not 21
                        if (asciiDigits(t1, Integer.MAX_VALUE) && asciiDigits(t2, Integer.MAX_VALUE)) continue;
                        int id = ids.find(t1 + t2);
                        if (id < 0 || id >= limit) continue;
                        if (n == t.length) {
                            t = Arrays.copyOf(t, n * 2);
                            e = Arrays.copyOf(e, n * 2);
                            f = Arrays.copyOf(f, n * 2);
                            g = Arrays.copyOf(g, n * 2);
                        }
                        t[n] = id;
                        e[n] = to[d2];
                        f[n] = d1;
                        g[n] = d2;
                        n++;
                    }
                pairTok[x] = Arrays.copyOf(t, n);
                pairEnd[x] = Arrays.copyOf(e, n);
                pairFirst[x] = Arrays.copyOf(f, n);
                pairSecond[x] = Arrays.copyOf(g, n);
            }
        }
    }

    /**
     * The marks of the written words: the best path through the sentence's graph alongside a path through
     * what was heard. A token right gets 2, close 1, a written token not heard costs a little, a heard one not
     * written nothing here (see {@link #extra}); a compound may be heard as two words (Bahnhofstraße → Bahnhof Strasse) and two written
     * tokens as one (twenty five → twenty-five, z B → zB).
     */
    private static final class Aligner {
        final Lattice a;
        final List<Reading> want;
        final int wordCount, wantIds;
        final Tokens ids;
        final Lang lang;
        /** How alike a sentence token and a heard one are (MISSED, CLOSE, RIGHT), plus 1; 0 not yet known. */
        final byte[] alike;
        int[] f = new int[0];

        Aligner(Lattice a, List<Reading> want, int wordCount, Tokens ids, int wantIds, Lang lang) {
            this.a = a;
            this.want = want;
            this.wordCount = wordCount;
            this.ids = ids;
            this.wantIds = wantIds;
            this.lang = lang;
            alike = new byte[wantIds * ids.size()];
        }

        int same(int w, int g) {
            if (w == g) return RIGHT;
            int k = w * ids.size() + g;
            if (alike[k] == 0) {
                int s = Shadowing.same(ids.all.get(w), ids.all.get(g), lang);
                // a number heard as another number is wrong (21 is not nearly 29, eight not nearly eighty); the same
                // number with another ending ("dritte", "dritten") is close, as is a word that is no number
                if (s == CLOSE && ids.number(w, lang) && ids.number(g, lang)) {
                    long v = ids.value(w, lang);
                    if (v < 0 || v != ids.value(g, lang)) s = MISSED;
                }
                alike[k] = (byte) (s + 1);
            }
            return alike[k] - 1;
        }

        // ---- the runs (see Lattice.soft): per place in a run, whether a token of it was skipped or said by a
        // written time, sum or decimal. Both may not happen in one run.
        static final int CLEAN = 0, SKIPPED_ONE = 1, SAID_BY_READING = 2, NO_WAY = -1;

        /** Whether the heard text has runs and the sentence a reading they matter for (else one state, CLEAN). */
        private boolean runs;

        /**
         * The state after a heard token of edge e is skipped at written node x. Where a word the app is not sure
         * how to say stands (x), what is heard may be it said another way ("twenty first" for the 21 of "21 1999"):
         * skipped there, it is no number more.
         */
        private int skip(Lattice b, int e, int st, int x) {
            if (!runs || !b.soft[e] || a.unsureFrom[x]) return st;
            return st == SAID_BY_READING ? NO_WAY : SKIPPED_ONE;
        }

        /** The state after written edge d says heard edge e. */
        private int say(Lattice b, int d, int e, int st) {
            if (st < 0 || !runs || !b.soft[e] || !a.numeric[d]) return st;
            return st == SKIPPED_ONE ? NO_WAY : SAID_BY_READING;
        }

        private int say2(Lattice b, int d1, int d2, int e, int st) {
            return say(b, a.numeric[d1] ? d1 : d2, e, st);
        }

        /** The state kept at heard node y: none outside a run. */
        private int at(Lattice b, int y, int st) {
            return st < 0 || !runs || b.inside[y] ? st : CLEAN;
        }

        /** What the path of the last {@link #align} did, in order: MATCH (sentence edge, heard reading), MISS (sentence edge) or SKIP (heard reading). */
        private final List<int[]> path = new ArrayList<>();
        private static final int MATCH = 0, MISS = 1, SKIP = 2;
        /** Told by {@link #extra}: a nicht, kein or not was heard for a word missed. */
        private boolean denied;

        /**
         * The words heard that the sentence does not have, after {@link #align}. Not: a word heard in the place of
         * a written one (that one is missed already), a word of the sentence said again or in another place, what
         * one says while thinking, and what stands where the app is not sure how a word is said.
         */
        List<String> extra(Lattice b, List<String> heardWords) {
            denied = false;
            Set<Integer> written = new HashSet<>(), said = new HashSet<>();
            for (int d = 0; d < a.edges; d++) written.add(a.tok[d]);
            for (int[] p : path) if (p[0] == MATCH) said.add(p[2]);
            List<Integer> found = new ArrayList<>(), here = new ArrayList<>();
            int missed = 0;
            path.add(new int[]{MATCH, -1, -1});
            for (int[] p : path) {
                // beside "2:1" or "B2" it may be that said another way ("zwei zu eins")
                if (p[0] == MATCH && p[1] >= 0 && anyWay(p[1])) missed = 1000;
                if (p[0] == MISS) missed = anyWay(p[1]) ? 1000 : missed + 1;
                else if (p[0] == SKIP) {
                    if (!here.contains(p[1]) && !free(b, p[1], written, said)) here.add(p[1]);
                } else {
                    // a word for a missed one; of several, "nicht" is the one that is told
                    for (int k = 0; k < here.size() && missed > 0; )
                        if (!negates(heardWords, b.readings.get(here.get(k)))) {
                            here.remove(k);
                            missed--;
                        } else k++;
                    while (missed-- > 0 && !here.isEmpty()) denied |= negates(heardWords, b.readings.get(here.remove(0)));
                    found.addAll(here);
                    here.clear();
                    missed = p[1] >= 0 && anyWay(p[1]) ? 1000 : 0;
                }
            }
            path.remove(path.size() - 1);
            List<String> out = new ArrayList<>();
            for (int u : found) {
                Reading r = b.readings.get(u);
                if (r.to <= heardWords.size()) out.add(String.join(" ", heardWords.subList(r.from, r.to)));
            }
            return out;
        }

        /** Whether the sentence edge belongs to digits or a code the app is not sure how to say (not a name). */
        private boolean anyWay(int d) {
            Reading r = want.get(a.reading[d]);
            return r.unsure && !r.name;
        }

        private boolean negates(List<String> heardWords, Reading r) {
            return r.from < heardWords.size() && Shadowing.negates(heardWords.get(r.from));
        }

        /** Whether heard reading u costs nothing: a filler, or a word of the sentence (or "don't" for "do", then not). */
        private boolean free(Lattice b, int u, Set<Integer> written, Set<Integer> said) {
            for (List<String> way : b.readings.get(u).ways) {
                boolean all = true;
                for (String t : way) all &= written.contains(ids.find(t)) || way.size() == 1 && FILLERS.contains(t) && !(lang == Lang.DE && t.equals("er"));
                if (all) return true;
            }
            // heard in part ("it's" where only "it" is written): only the "not" of "don't" and "can't" is told
            return said.contains(u) && b.readings.get(u).ways.stream().noneMatch(w -> w.contains("not") || w.contains("cannot"));
        }

        int[] align(Lattice b) {
            path.clear();
            int na = a.nodes, nb = b.nodes, cells = na * nb;
            runs = b.anyInside && a.anyNumeric;
            int planes = runs ? 3 : 1;
            if (f.length < planes * cells) f = new int[planes * cells];
            int[] f = this.f;
            for (int x = na - 1; x >= 0; x--)
                for (int y = nb - 1; y >= 0; y--) {
                    int top = runs && b.inside[y] ? SAID_BY_READING : CLEAN;
                    for (int st = CLEAN; st <= top; st++) f[st * cells + x * nb + y] = best(b, x, y, st, cells, null);
                }
            // follow the best path, noting how each sentence token on it was heard
            int[] ownMin = new int[wordCount], sharedMin = new int[want.size()], allMin = new int[want.size()];
            Arrays.fill(ownMin, NONE);
            Arrays.fill(sharedMin, NONE);
            Arrays.fill(allMin, NONE);
            int[] pos = {a.start, b.start, CLEAN};
            Step step = new Step(ownMin, sharedMin, allMin, pos, want.size());
            while (pos[0] != na - 1 || pos[1] != nb - 1) {
                step.fromY = pos[1];
                best(b, pos[0], pos[1], pos[2], cells, step);
            }
            // a word is as good as the worst token said for it (its own, or the reading's as a whole)
            int[] marks = new int[wordCount];
            for (int u = 0; u < want.size(); u++) {
                Reading r = want.get(u);
                for (int w = r.from; w < r.to && w < wordCount; w++) {
                    int m = Math.min(ownMin[w], sharedMin[u]);
                    if (m == NONE) m = allMin[u] == NONE ? MISSED : allMin[u];
                    // the app is not sure how it is said: right if heard as written, else left out (see unsure())
                    if (r.unsure && m != RIGHT) m = SKIPPED;
                    marks[w] = m;
                }
            }
            if (b.edges > 0) unsure(b, step, marks);
            return marks;
        }

        /**
         * Words the app is not sure how to say, not heard as written: left out only if something was heard where
         * they stand (it may be they said another way: "be zwei" for B2); with nothing heard there they were not
         * said, and are missed ("Call 555-1234." heard "call"). Digits written and digits heard there must be the
         * same digits ("555-1243" heard for "555-1234" is another number; "555 1234" the same one). Nothing heard
         * at all (no guess) leaves them out, as before: that is no try.
         */
        private void unsure(Lattice b, Step step, int[] marks) {
            int n = want.size();
            // such a word, heard in part ("forty two" said by "forty three"), is judged by what was heard where it
            // stands as one heard not at all
            boolean[] left = new boolean[n];
            for (int u = 0; u < n; u++) left[u] = want.get(u).unsure && want.get(u).from < marks.length && marks[want.get(u).from] == SKIPPED;
            // where the path stood in the heard text before and after each written reading: the last heard node
            // used by a reading before it, the first used by one after it
            int[] before = new int[n], after = new int[n];
            int y = b.start;
            for (int u = 0; u < n; u++) {
                before[u] = y;
                if (step.matchTo[u] >= 0 && !left[u]) y = Math.max(y, step.matchTo[u]);
            }
            y = b.nodes - 1;
            for (int u = n - 1; u >= 0; u--) {
                after[u] = y;
                if (step.matchTo[u] >= 0 && !left[u]) y = Math.min(y, step.matchFrom[u]);
            }
            for (int u = 0; u < n; ) {
                if (!left[u]) {
                    u++;
                    continue;
                }
                // a group of such words side by side ("555 1234", "2:1"): what was heard between its neighbours
                int v = u;
                StringBuilder written = new StringBuilder();
                boolean signed = false;
                for (; v < n && left[v]; v++) {
                    if (written != null && want.get(v).digits != null) written.append(want.get(v).digits);
                    else written = null;
                    signed |= want.get(v).signed;
                }
                int from = before[u], to = after[v - 1], mark;
                if (to <= from) mark = MISSED;
                else {
                    // only digits heard there (a sign word aside): words may be the digits said another way
                    StringBuilder heard = new StringBuilder();
                    boolean words = false, sign = false;
                    for (int k = 0; k < b.readings.size(); k++) {
                        if (b.readingFrom[k] < from || b.readingTo[k] > to) continue;
                        Reading h = b.readings.get(k);
                        boolean signWord = SIGN_WORDS.contains(String.join(" ", h.ways.get(0)));
                        sign |= signWord || h.signed;
                        if (h.digits != null) heard.append(h.digits);
                        else words |= !signWord;
                    }
                    // the same digits are heard as written ("555 1234" for "555-1234"), but "5" is not "-5"
                    if (written == null || heard.length() == 0 || words) mark = SKIPPED;
                    else mark = heard.toString().equals(written.toString()) && sign == signed ? RIGHT : MISSED;
                }
                for (int k = u; k < v; k++) for (int w = want.get(k).from; w < want.get(k).to && w < marks.length; w++) marks[w] = mark;
                u = v;
            }
        }

        /**
         * Where the path goes on from (x, y, state) when it is followed back: the marks noted, the new place, and
         * for each written reading the heard nodes its tokens said were between (matchFrom … matchTo; -1: none).
         */
        private final class Step {
            final int[] ownMin, sharedMin, allMin, pos, matchFrom, matchTo;
            int target, fromY;

            Step(int[] ownMin, int[] sharedMin, int[] allMin, int[] pos, int readings) {
                this.ownMin = ownMin;
                this.sharedMin = sharedMin;
                this.allMin = allMin;
                this.pos = pos;
                matchFrom = new int[readings];
                matchTo = new int[readings];
                Arrays.fill(matchFrom, Integer.MAX_VALUE);
                Arrays.fill(matchTo, -1);
            }

            /** Whether a step of value v to (x, y, st) is the one taken: then it is taken. */
            boolean take(int v, int x, int y, int st) {
                if (v != target) return false;
                pos[0] = x;
                pos[1] = y;
                pos[2] = st;
                return true;
            }
        }

        /**
         * The best score from (x, y) in state st to the end; or, with {@code step}, the step that gives it is
         * taken (the marks noted). One method for both, so that the path followed back is the one scored.
         */
        private int best(Lattice b, int x, int y, int st, int cells, Step step) {
            int[] f = this.f;
            int na = a.nodes, nb = b.nodes;
            int v = x == na - 1 && y == nb - 1 ? 0 : NEG;
            if (step != null) step.target = f[(runs && b.inside[y] ? st : 0) * cells + x * nb + y];
            int[] bo = b.out[y];
            int[] pt = a.pairTok[x];
            // two written tokens said as one ("twenty five" heard "twenty-five")
            for (int q = 0; q < pt.length; q++)
                for (int e : bo)
                    if (b.tok[e] == pt[q]) {
                        int s2 = at(b, b.to[e], say2(b, a.pairFirst[x][q], a.pairSecond[x][q], e, st));
                        if (s2 < 0) continue;
                        int w = 2 * value(RIGHT) + f[s2 * cells + a.pairEnd[x][q] * nb + b.to[e]];
                        if (step != null && step.take(w, a.pairEnd[x][q], b.to[e], s2)) {
                            note(a.pairFirst[x][q], RIGHT, step);
                            note(a.pairSecond[x][q], RIGHT, step);
                            path.add(new int[]{MATCH, a.pairFirst[x][q], b.reading[e]});
                            return w;
                        }
                        v = Math.max(v, w);
                    }
            for (int d : a.out[x]) {
                int xd = a.to[d] * nb, ta = a.tok[d];
                // a written token heard as two ("Bahnhofstraße" heard "Bahnhof Strasse")
                int[] bp = b.pairTok[y];
                for (int q = 0; q < bp.length; q++)
                    if (bp[q] == ta) {
                        int e1 = b.pairFirst[y][q], e2 = b.pairSecond[y][q];
                        int s2 = at(b, b.to[e2], say(b, d, e2, at(b, b.to[e1], say(b, d, e1, st))));
                        if (s2 < 0) continue;
                        int w = value(RIGHT) + f[s2 * cells + xd + b.pairEnd[y][q]];
                        if (step != null && step.take(w, a.to[d], b.pairEnd[y][q], s2)) {
                            note(d, RIGHT, step);
                            path.add(new int[]{MATCH, d, b.reading[e1]});
                            path.add(new int[]{MATCH, d, b.reading[e2]});
                            return w;
                        }
                        v = Math.max(v, w);
                    }
                for (int e : bo) {
                    int s = same(ta, b.tok[e]);
                    if (s <= 0) continue;
                    int s2 = at(b, b.to[e], say(b, d, e, st));
                    if (s2 < 0) continue;
                    int w = value(s) + f[s2 * cells + xd + b.to[e]];
                    if (step != null && step.take(w, a.to[d], b.to[e], s2)) {
                        note(d, s, step);
                        path.add(new int[]{MATCH, d, b.reading[e]});
                        return w;
                    }
                    v = Math.max(v, w);
                }
            }
            // a written token not heard costs a little
            for (int d : a.out[x]) {
                int w = f[st * cells + a.to[d] * nb + y] - 1;
                if (step != null && step.take(w, a.to[d], y, st)) {
                    note(d, MISSED, step);
                    path.add(new int[]{MISS, d});
                    return w;
                }
                v = Math.max(v, w);
            }
            // a heard token not written costs nothing, but a heard number is skipped only whole
            for (int e : bo) {
                if (b.whole[e]) continue;
                int s2 = at(b, b.to[e], skip(b, e, st, x));
                if (s2 < 0) continue;
                int w = f[s2 * cells + x * nb + b.to[e]];
                if (step != null && step.take(w, x, b.to[e], s2)) {
                    path.add(new int[]{SKIP, b.reading[e]});
                    return w;
                }
                v = Math.max(v, w);
            }
            if (b.jump[y] >= 0) {
                int s2 = runs && b.softJump[y] && !a.unsureFrom[x] ? (st == SAID_BY_READING ? NO_WAY : SKIPPED_ONE) : st;
                s2 = at(b, b.jump[y], s2);
                if (s2 >= 0) {
                    int w = f[s2 * cells + x * nb + b.jump[y]];
                    if (step != null && step.take(w, x, b.jump[y], s2)) {
                        for (int u = 0; u < b.readings.size(); u++)
                            if (b.readingFrom[u] >= y && b.readingTo[u] <= b.jump[y]) path.add(new int[]{SKIP, u});
                        return w;
                    }
                    v = Math.max(v, w);
                }
            }
            if (step != null) throw new IllegalStateException("no step");
            // inside a heard number with nothing left to match it: no way on from here
            return v < NEG / 2 ? NEG : v;
        }

        private void note(int d, int mark, Step s) {
            note(d, mark, s.ownMin, s.sharedMin, s.allMin);
            if (mark == MISSED) return;
            int u = a.reading[d];
            s.matchFrom[u] = Math.min(s.matchFrom[u], s.fromY);
            s.matchTo[u] = Math.max(s.matchTo[u], s.pos[1]);
        }

        private void note(int d, int mark, int[] ownMin, int[] sharedMin, int[] allMin) {
            int u = a.reading[d], o = a.owner[d];
            allMin[u] = Math.min(allMin[u], mark);
            if (o < 0) sharedMin[u] = Math.min(sharedMin[u], mark);
            else if (o < ownMin.length) ownMin[o] = Math.min(ownMin[o], mark);
        }
    }

    /** No token said for a word yet (above every mark). */
    private static final int NONE = 9;
    /** The score of a place in the alignment from which the end cannot be reached (far below any real one). */
    private static final int NEG = -(1 << 29);

    /** RIGHT, CLOSE or MISSED for two tokens. */
    private static int same(String want, String got, Lang lang) {
        if (want.equals(got) || soundsAlike(want, got, lang)) return RIGHT;
        // keinen is not einen, nor meinen deinen
        if (EIN.matcher(want).matches() && EIN.matcher(got).matches() && want.charAt(0) != got.charAt(0)) return MISSED;
        // only a longer word may be heard a sound off: short ones differ by a sound from other words (Haus, Hans)
        if (want.length() < 5 || got.length() < 4) return MISSED;
        // a number (or a code like XR250) a digit off is another number, not nearly the same
        if (hasDigit(want) || hasDigit(got)) return MISSED;
        double limit = want.length() <= 6 ? 1.0 : 1.6;
        if (!nearEnough(want, got, limit)) return MISSED;
        return Spelling.distance(lang, got, want, limit) <= limit ? CLOSE : MISSED;
    }

    private static final Pattern EIN = Pattern.compile("[kmds]?ein(e|en|em|er|es)?");

    /** Words that sound the same besides those of {@link Homophones} (there only pairs worth telling a learner), as tokens. */
    private static final String[] ALIKE_EN = {"your youre", "their there theyre", "whose whos", "our are",
            // of the sound pairs
            "tie thai", "dough doe", "wail whale", "veil vale", "vile vial", "wheel weal", "vain vein vane", "wane wayne", "fill phil",
            "feet feat", "cheap cheep", "taught taut", "seem seam", "team teem", "slow sloe", "tick tic", "wet whet", "mat matt", "visor vizor"},
            ALIKE_DE = {"fast fasst", "hast hasst", "bis biss", "namen nahmen", "mal mahl", "kante kannte", "grad grat", "lehrer leerer", "wald wallt",
                    "hemd hemmt", "moor mohr", "gewand gewandt", "bald ballt",
                    "halt hallt", "hohle hole", "läuten leuten", "für führ", "tick tic",
                    // the -e that nobody says: ich hab, ich geh
                    "habe hab", "gehe geh", "mache mach", "komme komm", "sage sag", "glaube glaub", "brauche brauch", "denke denk"};
    private static final java.util.Map<String, Set<String>> SOUND = new java.util.HashMap<>();

    static {
        alike(ALIKE_EN, Lang.EN);
        alike(ALIKE_DE, Lang.DE);
        alike(Homophones.groups(Lang.EN), Lang.EN);
        alike(Homophones.groups(Lang.DE), Lang.DE);
    }

    private static void alike(String[] groups, Lang lang) {
        for (String g : groups) {
            // the stress tells these two apart
            if (g.equals("dessert desert")) continue;
            List<String> w = new ArrayList<>();
            for (String x : g.split(" ")) w.add(fold(x.toLowerCase(Locale.ROOT)));
            for (String x : w) SOUND.computeIfAbsent(lang.name() + " " + x, k -> new HashSet<>()).addAll(w);
        }
    }

    /** Whether two words as written are said the same (seid and seit, some and sum). */
    static boolean sameSound(String a, String b, Lang lang) {
        String x = fold(a.toLowerCase(Locale.ROOT)), y = fold(b.toLowerCase(Locale.ROOT));
        return x.equals(y) || soundsAlike(x, y, lang);
    }

    /** Whether two tokens are said the same: which of them is written is the recogniser's choice. */
    private static boolean soundsAlike(String want, String got, Lang lang) {
        Set<String> s = SOUND.get(lang.name() + " " + want);
        if (s != null && s.contains(got)) return true;
        return want.length() > 1 && got.length() > 1 && want.charAt(0) == got.charAt(0) && Math.abs(want.length() - got.length()) <= 3
                && Written.same(lang, want, got);
    }

    /**
     * A quick test that rules out most pairs before the spelling distance (the slow part of scoring): in
     * {@link Spelling#distance} a letter left out or added costs at least 0.4 and a letter changed at least
     * 0.3; a change settles one letter that one word has more of than the other on each side, a letter left
     * out or added one on one side, a swap none. So those counts give a cost the distance cannot be below.
     */
    private static boolean nearEnough(String a, String b, double limit) {
        if (Math.abs(a.length() - b.length()) * 0.4 > limit) return false;
        int[] count = new int[128];
        int other = 0;
        for (int i = 0; i < a.length(); i++) {
            char c = a.charAt(i);
            if (c < 128) count[c]++;
            else other++;
        }
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (c < 128) count[c]--;
            else other--;
        }
        int more = 0, fewer = 0;
        for (int k : count)
            if (k > 0) more += k;
            else fewer -= k;
        // letters past ASCII are only counted together: a bound that is never too high
        if (other > 0) more += other;
        else fewer -= other;
        // a changed letter settles one on each side (0.3 at least), one left out or added one side (0.4)
        return Math.min(more, fewer) * 0.3 + Math.abs(more - fewer) * 0.4 <= limit;
    }

    private static boolean hasDigit(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isDigit(s.charAt(i))) return true;
        return false;
    }

    /** A word as the tokens it is said as: small letters, ä as ae, a number as its words. */
    static List<String> tokens(String word, Lang lang) {
        List<String> out = new ArrayList<>();
        String w = word.toLowerCase(Locale.ROOT).replace('’', '\'');
        if (asciiDigits(w, 9)) {
            String said = Numbers.words(Long.parseLong(w), lang);
            if (said != null && !said.isEmpty()) return said(said);
        }
        String f = fold(APOSTROPHE_DASH.matcher(w).replaceAll(""));
        if (!f.isEmpty()) out.add(f);
        return out;
    }

    private static String fold(String s) {
        return s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
    }

    /** Words as said ("twenty-five", "o'clock", "zum Beispiel") → tokens: twenty five, oclock, zum beispiel. */
    private static List<String> said(String phrase) {
        List<String> out = new ArrayList<>();
        for (String s : SPACE_DASH.split(phrase.toLowerCase(Locale.ROOT).replace('’', '\''))) {
            String f = fold(s.replace("'", ""));
            if (!f.isEmpty()) out.add(f);
        }
        return out;
    }

    /**
     * One or a few written words (from, to: their places in {@link Stories#words}) and the ways they may be
     * said, each a row of tokens; the first is the usual one. Owners: for each way, the written word each token
     * says ("sieben Uhr dreißig": 7, Uhr, 30), so that a time said in part is marked in part; null, or -1 for
     * a token, where the tokens say the words together ("halb acht"). Unsure: the app does not know how they
     * are said, so its one way is the words as written, and not hearing them is not counted.
     */
    static final class Reading {
        final int from, to;
        final List<List<String>> ways;
        final List<int[]> owners;
        final boolean unsure;
        /** Read from digits (a number, time, date, sum, percent): set by the reader once it is cut. */
        boolean number;
        /**
         * A time, a sum with cents, a decimal, a length, or a time in words ("7 Uhr", "halb acht"): a run of
         * numbers heard that it says part of must be all its own (see {@link Lattice#soft}).
         */
        boolean compound;
        /** A whole number written in digits: its value (-1: none). */
        long value = -1;
        /** A sum written without cents ("3 €"): heard with a number after the currency it is another sum. */
        boolean noCents;
        /**
         * Its words are digits only (a dash between allowed: "555-1234"): those digits ("5551234"), else null. A
         * phone number or code heard in other digits is another one, however unsure the app is how it is said.
         */
        String digits;
        /** A person's name. */
        boolean name;
        /** Written with a sign before it ("-5", "+49"): the same digits heard without the sign are not the same. */
        boolean signed;

        Reading(int from, int to, Ways ways, boolean unsure) {
            this.from = from;
            this.to = to;
            this.ways = ways.tokens;
            this.owners = ways.owners;
            this.unsure = unsure;
        }
    }

    /** Ways to say something, each with the written word of each token (null: the words together). */
    static final class Ways {
        final List<List<String>> tokens = new ArrayList<>();
        final List<int[]> owners = new ArrayList<>();

        Ways() {}

        Ways(List<List<String>> plain) {
            for (List<String> t : plain) add(t, null);
        }

        Ways add(List<String> t, int[] o) {
            tokens.add(t);
            owners.add(o);
            return this;
        }

        Ways add(List<String> t) {
            return add(t, null);
        }

        /** Tokens all said for one written word. */
        Ways add(List<String> t, int word) {
            int[] o = new int[t.size()];
            Arrays.fill(o, word);
            return add(t, o);
        }

        Ways addAll(Ways w) {
            for (int i = 0; i < w.tokens.size(); i++) add(w.tokens.get(i), w.owners.get(i));
            return this;
        }

        Ways addAll(List<List<String>> plain) {
            for (List<String> t : plain) add(t, null);
            return this;
        }

        /** Each way of this followed by each way of {@code b}. */
        Ways then(Ways b) {
            Ways out = new Ways();
            for (int i = 0; i < tokens.size(); i++)
                for (int j = 0; j < b.tokens.size(); j++) {
                    int[] x = owners.get(i), y = b.owners.get(j);
                    int[] o = null;
                    if (x != null || y != null) {
                        o = new int[tokens.get(i).size() + b.tokens.get(j).size()];
                        Arrays.fill(o, -1);
                        if (x != null) System.arraycopy(x, 0, o, 0, x.length);
                        if (y != null) System.arraycopy(y, 0, o, tokens.get(i).size(), y.length);
                    }
                    out.add(join(tokens.get(i), b.tokens.get(j)), o);
                }
            return out;
        }
    }

    /** Tokens of a way put together part by part, each part said for one written word (-1: for the words together). */
    private static final class Said {
        final List<String> tokens = new ArrayList<>();
        final List<Integer> owners = new ArrayList<>();

        Said put(List<String> t, int word) {
            for (String x : t) {
                tokens.add(x);
                owners.add(word);
            }
            return this;
        }

        Said put(String phrase, int word) {
            return put(said(phrase), word);
        }

        void into(Ways w) {
            int[] o = new int[owners.size()];
            for (int i = 0; i < o.length; i++) o[i] = owners.get(i);
            w.add(tokens, o);
        }
    }

    /** The text cut into readings, covering each of its words once, in order. */
    static List<Reading> readings(String text, Lang lang) {
        return new Reader(text == null ? "" : text, lang, false).read();
    }

    // the same words as Stories.words, with where they stand, to see the marks between them (". : , % €")
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");
    // compiled once: a text heard full of numbers is read word by word, and each match would compile its pattern again
    private static final Pattern APOSTROPHE_DASH = Pattern.compile("['\\-]"), APOSTROPHES_DASH = Pattern.compile("['’\\-]"),
            SPACE_DASH = Pattern.compile("[\\s-]+"), NUMERAL = Pattern.compile("\\p{N}"), DOT_SPACE = Pattern.compile("\\.\\s?"),
            DOT_SPACES = Pattern.compile("\\.\\s*"), SEPARATOR = Pattern.compile("[.,:]"), SIGN = Pattern.compile("[^\\p{L}\\p{N}\\s]"),
            ENGLISH_ORDINAL = Pattern.compile("([0-9]{1,9})(st|nd|rd|th)"), DIGITS_DASHES = Pattern.compile("[0-9]+(?:-[0-9]+)*");

    /** Whether s is 1 to {@code max} digits 0-9. */
    private static boolean asciiDigits(String s, int max) {
        if (s.isEmpty() || s.length() > max) return false;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return true;
    }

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
    /** Of them the ones that a plain number does not follow. */
    private static final Set<String> BEFORE_ORDINAL_SURE = new HashSet<>(Arrays.asList("am", "im", "vom", "zum", "beim"));
    /** Before a family name. */
    private static final Set<String> TITLES = new HashSet<>(Arrays.asList("herr", "herrn", "frau", "mr", "mrs", "ms", "miss"));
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
        /**
         * Reading what was heard: numbers apart are each one ("1 2 3", "2 2"); in a sentence numbers written
         * apart in a row are a phone number or a code the app cannot be sure how to say.
         */
        final boolean heard;

        Reader(String text, Lang lang, boolean heard) {
            this.text = text;
            this.lang = lang;
            this.heard = heard;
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
                int n = abbreviation(i), before = out.size();
                if (n == 0) n = contraction(i);
                if (n == 0 && digits(i)) n = number(i);
                if (n == 0) n = englishOrdinal(i);
                if (n > 0 && out.size() > before && !out.get(before).unsure && Character.isDigit(words.get(i).charAt(0)))
                    for (int k = before; k < out.size(); k++) out.get(k).number = true;
                if (n == 0) {
                    if (NUMERAL.matcher(word(i)).find()) unsure(i, i + 1);
                    // how a name is spelled cannot be heard: right when it is written alike, else left out
                    else if (!heard && (Names.person(words.get(i)) || TITLES.contains(word(i - 1)) && Character.isUpperCase(words.get(i).charAt(0)))) {
                        add(i, i + 1, new Ways(one(tokens(words.get(i), lang))), true);
                        out.get(out.size() - 1).name = true;
                    } else add(i, i + 1, one(tokens(words.get(i), lang)));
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
            return i >= 0 && i < size() && asciiDigits(words.get(i), Integer.MAX_VALUE);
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

        void add(int from, int to, Ways ways, boolean unsure) {
            Ways clean = new Ways();
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < ways.tokens.size(); i++) {
                List<String> w = ways.tokens.get(i);
                int[] o = ways.owners.get(i);
                if (!w.isEmpty() && seen.add(w + Arrays.toString(o))) clean.add(w, o);
            }
            if (clean.tokens.isEmpty()) {
                unsure(from, to);
                return;
            }
            Reading r = new Reading(from, to, clean, unsure);
            r.digits = digitsOf(from, to);
            out.add(r);
        }

        void add(int from, int to, Ways ways) {
            add(from, to, ways, false);
        }

        /** The digits of words from … to if they are digits only, a dash between allowed ("555-1234"); else null. */
        String digitsOf(int from, int to) {
            StringBuilder b = new StringBuilder();
            for (int i = from; i < to; i++) {
                String w = words.get(i);
                if (!DIGITS_DASHES.matcher(w).matches()) return null;
                b.append(w.replace("-", ""));
            }
            return b.toString();
        }

        void add(int from, int to, List<List<String>> ways) {
            add(from, to, new Ways(ways), false);
        }

        /** The reading just added is a time, sum with cents, decimal or length (see {@link Reading#compound}). */
        void compound() {
            Reading r = out.get(out.size() - 1);
            if (!r.unsure) r.compound = true;
        }

        /** The reading just added is the whole number n. */
        void value(long n) {
            Reading r = out.get(out.size() - 1);
            if (!r.unsure) r.value = n;
        }

        /**
         * The words as written, scored only if heard so; each its own reading, so that one heard is right. A
         * number among them may also be heard by itself in words, any way a number is said ("2002 2014" heard
         * "twenty oh two two thousand fourteen", "2:1" heard "two one").
         */
        void unsure(int from, int to) {
            for (int i = from; i < to; i++) {
                Ways w = new Ways();
                w.add(Arrays.asList(fold(APOSTROPHES_DASH.matcher(word(i)).replaceAll(""))), i);
                String d = words.get(i);
                // digits with a leading zero ("0176", "007") are said digit by digit: "176" is another number
                if (asciiDigits(d, 9) && !leadingZero(d)) {
                    w.add(tokens(d, lang), i);
                    for (List<String> t : numbers(Long.parseLong(d), true)) w.add(t, i);
                }
                Ways clean = new Ways();
                Set<String> seen = new HashSet<>();
                for (List<String> t : w.tokens) if (seen.add(t.toString())) clean.add(t, i);
                Reading r = new Reading(i, i + 1, clean, true);
                r.digits = digitsOf(i, i + 1);
                String b = before(i);
                r.signed = b.endsWith("-") || b.endsWith("+") || b.endsWith("−");
                out.add(r);
            }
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
                    if (fits && q < parts.length - 1) fits = DOT_SPACE.matcher(after(i + q)).matches();
                }
                if (!fits) continue;
                boolean dot = after(last).startsWith(".");
                if (!dot && !(lang == Lang.EN && parts.length == 1 && NO_DOT_EN.contains(a[0]))) continue;
                List<List<String>> ways = new ArrayList<>();
                for (String s : a[1].split("\\|")) ways.add(said(s));
                // the recogniser may write the letters without their dots: "usw", "vs", "z B" (or "zB", one token)
                ways.add(Arrays.asList(parts));
                add(i, last + 1, ways);
                return parts.length;
            }
            return 0;
        }

        /**
         * English contractions: "it's" is "it is" (or "it has"), "don't" "do not". The en-US recogniser writes
         * them where the words were said, and the words where a contraction was: either is right for the other.
         * "'s" only after the pronouns it stands for "is" after (not a possessive: "John's").
         */
        int contraction(int i) {
            if (lang == Lang.DE) {
                // wie geht's (gehts) is wie geht es
                String es = Written.withEs(word(i));
                if (es == null) return 0;
                add(i, i + 1, Arrays.asList(said(word(i)), said(es)));
                return 1;
            }
            if (lang != Lang.EN) return 0;
            String w = word(i).replace('’', '\'');
            int k = w.indexOf('\'');
            if (w.equals("gonna") || w.equals("wanna")) {
                add(i, i + 1, Arrays.asList(said(w), said(Written.full(lang, w).get(0))));
                return 1;
            }
            if (k <= 0 || k == w.length() - 1) return 0;
            String head = w.substring(0, k), tail = w.substring(k + 1);
            List<List<String>> ways = new ArrayList<>();
            ways.add(said(w));
            switch (tail) {
                case "t":
                    if (!head.endsWith("n")) return 0;
                    String verb = head.substring(0, head.length() - 1);
                    if (verb.equals("ca")) {
                        ways.add(said("can not"));
                        ways.add(said("cannot"));
                    } else if (verb.equals("wo")) ways.add(said("will not"));
                    else if (verb.equals("sha")) ways.add(said("shall not"));
                    else if (Written.CONTRACTED_NOT.contains(verb)) ways.add(said(verb + " not"));
                    else return 0;
                    break;
                case "s":
                    if (head.equals("let")) ways.add(said("let us"));
                    else if (Written.CONTRACTED_IS.contains(head)) {
                        ways.add(said(head + " is"));
                        ways.add(said(head + " has"));
                    } else return 0;
                    break;
                case "m": if (!head.equals("i")) return 0; ways.add(said("i am")); break;
                case "re": ways.add(said(head + " are")); break;
                case "ve": ways.add(said(head + " have")); break;
                case "ll": ways.add(said(head + " will")); break;
                case "d": ways.add(said(head + " would")); ways.add(said(head + " had")); break;
                default: return 0;
            }
            add(i, i + 1, ways);
            return 1;
        }

        // ---- numbers

        /** Readings that start at a word of digits: date, time, money, percent, decimal, ordinal, year, number. */
        int number(int i) {
            int n = heard ? withHalf(i) : 0;
            if (n > 0) return n;
            n = date(i);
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
                    && !(SEPARATOR.matcher(after(last + 1)).matches() && digits(last + 2))) {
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
                if (frac != null) compound();
                else out.get(out.size() - 1).noCents = true;
                return to - i;
            }
            if (after(last).trim().startsWith("%")) {
                List<List<String>> ways = new ArrayList<>();
                for (List<String> r : frac == null ? numbers(w, false) : decimal(w, frac, sep))
                    for (String p : lang == Lang.DE ? new String[]{"prozent"} : new String[]{"percent", "per cent"}) ways.add(join(r, said(p)));
                add(i, last + 1, ways);
                if (frac != null) compound();
                return last + 1 - i;
            }
            // "1,80 m": "ein Meter achtzig", "eins achtzig", "one eighty"
            if (frac != null && spaceAfter(last) && word(last + 1).equals("m") && !(lang == Lang.EN && sep == ',')) {
                add(i, last + 2, length(w, frac, sep));
                compound();
                return last + 2 - i;
            }
            if (frac != null) {
                // "7.30": a time after "um" / "at" or before "Uhr" / "a.m."; else a decimal or a time
                if (sep == '.' && frac.length() == 2 && w <= 24 && Integer.parseInt(frac) <= 59) {
                    String next = word(last + 1);
                    boolean sure = BEFORE_TIME.contains(word(i - 1)) || next.equals("uhr") || next.equals("am") || next.equals("pm")
                            || ((next.equals("a") || next.equals("p")) && after(last + 1).startsWith("."));
                    return time(i, (int) w, Integer.parseInt(frac), sure ? null : new Ways(decimal(w, frac, sep)));
                }
                // a comma in English is not a decimal point: "3,5" is not sure
                if (lang == Lang.EN && sep == ',') return glued(i, last);
                if (!heard && lang == Lang.EN && w == 1 && frac.equals("5") && spaceAfter(last) && word(last + 1).length() > 3
                        && word(last + 1).endsWith("s") && Character.isLetter(word(last + 1).charAt(0))) return andAHalf(i, last);
                add(i, last + 1, decimal(w, frac, sep));
                compound();
                return last + 1 - i;
            }
            if (grouped) {
                add(i, last + 1, numbers(w, false));
                value(w);
                return last + 1 - i;
            }
            int glued = glued(i, i);
            if (glued > 0) return glued;
            if (lang == Lang.DE && DOT_SPACES.matcher(after(i)).matches()) return germanOrdinal(i, w);
            List<List<String>> ways = numbers(w, true);
            // "May 3" is said "May third" as often as "May three"
            if (lang == Lang.EN && MONTHS_EN.contains(word(i - 1)) && w >= 1 && w <= 31 && before(i).trim().isEmpty())
                ways.add(said(Numbers.ordinal(w, Lang.EN)));
            // "am 3 Mai", "im 2 Stock": the recogniser left out the dot of the third, the second
            if (lang == Lang.DE && heard && w >= 1 && w <= 31 && (BEFORE_ORDINAL_SURE.contains(word(i - 1)) || MONTHS_DE.contains(fold(word(i + 1)))))
                ways.addAll(germanOrdinals(w, endings(word(i - 1))));
            ways.add(digitsAsWritten(i));
            if (heard && counting(words.get(i))) {
                // "One, two, three, go!" said quickly is written "123 go": the digits one by one
                List<String> each = new ArrayList<>();
                for (char c : words.get(i).toCharArray()) each.addAll(said(Numbers.words(c - '0', lang)));
                ways.add(each);
            }
            add(i, i + 1, ways);
            value(w);
            return 1;
        }

        /**
         * Heard "2 1/2", "2 and 1/2" (the recogniser writes a half so): two and a half, one number, as "2.5" is.
         * Read as a fraction apart, the "2" would be a number by itself and the half free words beside it.
         */
        int withHalf(int i) {
            String d = words.get(i);
            if (d.length() > 9 || leadingZero(d) || !spaceAfter(i) || before(i).endsWith("-")) return 0;
            int j = i + 1;
            if ((word(j).equals("and") || word(j).equals("und")) && spaceAfter(j)) j++;
            if (!words.get(Math.min(j, size() - 1)).equals("1") || !after(j).equals("/") || !"2".equals(j + 1 < size() ? words.get(j + 1) : null)
                    || SIGN.matcher(after(j + 1)).matches() && digits(j + 2)) return 0;
            long w = Long.parseLong(d);
            List<List<String>> ways = new ArrayList<>();
            if (lang == Lang.DE) {
                String wh = w == 1 ? "ein" : Numbers.words(w, lang);
                ways.add(said(wh + "einhalb"));
                ways.add(join(said(wh), said("einhalb")));
            } else for (List<String> t : numbers(w, false)) ways.add(join(t, said("and a half")));
            add(i, j + 2, ways);
            return j + 2 - i;
        }

        /** Three digits or more counting up by one (123, 2345): someone counting, heard as one number. */
        boolean counting(String digits) {
            if (digits.length() < 3) return false;
            for (int k = 1; k < digits.length(); k++) if (digits.charAt(k) != digits.charAt(k - 1) + 1) return false;
            return true;
        }

        boolean leadingZero(String digits) {
            return digits.length() > 1 && digits.charAt(0) == '0';
        }

        /**
         * Whether the number at word j stands alone: no sum, decimal, time or date begins with it ("65 18,76 €" is
         * 65 and a sum, not a phone number 65 18 76).
         */
        boolean plain(int j) {
            return currencyAfter(j) == null && !(SEPARATOR.matcher(after(j)).matches() && digits(j + 1));
        }

        /**
         * Numbers written together in a way the app cannot read for sure: a phone number (030 1234), a score
         * or fraction (2:1, 1/2), a sign (+49, -5). From word i on (at least to {@code last}); 0 if none.
         */
        int glued(int i, int last) {
            int k = last;
            while (digits(k + 1) && (!heard && spaceAfter(k) && plain(k + 1) || SIGN.matcher(after(k)).matches())) k++;
            String b = before(i);
            boolean sign = b.endsWith("+") || b.endsWith("-") || b.endsWith("−") || b.endsWith("/") || b.endsWith("#");
            if (k == i && !sign && !leadingZero(words.get(i)) && words.get(i).length() <= 9 && k == last) return 0;
            unsure(i, k + 1);
            return k + 1 - i;
        }

        /**
         * German "3." is "dritte(n)": sure after "am", "der", before a month or a small word. At the end of the
         * sentence the dot may only end it: "Er ist 3.", "seit 2010.", "bis 3." are the number; after "am", "der"
         * the ordinal too ("ab dem 3."). The digits as written also count: the recogniser may leave out the dot.
         */
        int germanOrdinal(int i, long n) {
            List<List<String>> ways = germanOrdinals(n, endings(word(i - 1)));
            boolean end = i + 1 >= size();
            String next = words.get(Math.min(i + 1, size() - 1));
            boolean sure = BEFORE_ORDINAL.contains(word(i - 1))
                    || (!end && (MONTHS_DE.contains(fold(word(i + 1))) || Character.isLowerCase(next.charAt(0))));
            if (end) {
                List<List<String>> ordinals = ways;
                ways = numbers(n, true);
                if (BEFORE_ORDINAL.contains(word(i - 1))) ways.addAll(ordinals);
            } else if (!sure) ways.addAll(numbers(n, true));                                // either reading is right
            ways.add(digitsAsWritten(i));
            add(i, i + 1, ways);
            return 1;
        }

        /** Digits as one token as written ("3"): heard so, they are the same number however it is said. */
        List<String> digitsAsWritten(int i) {
            return Arrays.asList(words.get(i));
        }

        List<List<String>> germanOrdinals(long n, String[] endings) {
            List<List<String>> ways = new ArrayList<>();
            String base = Numbers.ordinal(n, Lang.DE);
            // der dritte, am dritten, ein dritter, ein drittes, im dritten
            for (String end : endings) ways.add(said(base + end));
            return ways;
        }

        /**
         * The endings of a German ordinal after the word before it: "am 3." is "am dritten", "die 3." "die
         * dritte"; another ending heard is the same day said with another ending, close (as "dritte" heard for
         * the word "dritten"). Where the word before does not tell (ab, seit, none), every ending is right.
         */
        String[] endings(String before) {
            switch (before) {
                case "am": case "im": case "vom": case "zum": case "beim": case "zur": case "den": case "dem": case "des": case "jeden":
                    return new String[]{"n"};
                case "die": case "das": case "jede": case "jedes":
                    return new String[]{""};
                case "der":
                    return new String[]{"", "n"};
                default:
                    return new String[]{"", "n", "r", "s", "m"};
            }
        }

        /** German date "3.5." or "3.5.2024": am dritten fünften / dritten Mai (zweitausendvierundzwanzig). */
        int date(int i) {
            if (lang != Lang.DE || words.get(i).length() > 2 || !after(i).equals(".") || !digits(i + 1)
                    || words.get(i + 1).length() > 2 || !after(i + 1).startsWith(".")) return 0;
            int d = num(i), mo = num(i + 1);
            if (d < 1 || d > 31 || mo < 1 || mo > 12) return 0;
            Ways days = new Ways(), months = new Ways();
            for (List<String> t : germanOrdinals(d, endings(word(i - 1)))) days.add(t, i);
            for (List<String> t : germanOrdinals(mo, endings(""))) months.add(t, i + 1);
            months.add(said(MONTHS_DE.get(mo - 1)), i + 1);
            Ways ways = days.then(months);
            int to = i + 2;
            if (digits(i + 2) && DOT_SPACE.matcher(after(i + 1)).matches() && (words.get(i + 2).length() == 4 || words.get(i + 2).length() == 2)) {
                long y = num(i + 2);
                Ways years = new Ways();
                for (List<String> t : numbers(y, true)) years.add(t, i + 2);
                if (y < 100) years.add(said(Numbers.words(2000 + y, Lang.DE)), i + 2);
                ways = ways.then(years);
                to = i + 3;
            } else if (words.get(i + 1).length() == 2 && d <= 24 && BEFORE_TIME.contains(word(i - 1)))
                // "um 8.10." at the end of a sentence: the dot ends it, and 8.10 is a time (after "ab", "bis" either)
                return time(i, d, mo, ways);
            add(i, to, ways);
            return to - i;
        }

        /**
         * The ways of hour:minute, with the word "Uhr" after it; {@code others}: other readings that are also
         * right. Hour, minute and "Uhr" said one by one are each the token of its written word, so "sieben Uhr"
         * for "7:30 Uhr" is 7 and Uhr right, 30 missed; "halb acht" says them together.
         */
        int time(int i, int h, int m, Ways others) {
            int to = i + 2;
            boolean uhr = lang == Lang.DE && word(i + 2).equals("uhr") && spaceAfter(i + 1);
            if (uhr) to++;
            // with no word "Uhr" written, "Uhr" (or "o'clock") said goes with the hour: alone it says no minute
            int hw = i, mw = i + 1, uw = uhr ? i + 2 : hw;
            Ways ways = new Ways();
            int h12 = h % 12 == 0 ? 12 : h % 12, next = (h + 1) % 12 == 0 ? 12 : (h + 1) % 12;
            List<Integer> hours = new ArrayList<>(Arrays.asList(h));
            if (h12 != h) hours.add(h12);
            if (lang == Lang.DE) {
                for (int hh : hours)
                    for (String c : hourWords(hh)) {
                        if (m == 0) {
                            new Said().put(c, hw).put("uhr", uw).into(ways);
                            if (!uhr) new Said().put(c, hw).into(ways);
                        } else {
                            new Said().put(c, hw).put("uhr", uw).put(Numbers.words(m, lang), mw).into(ways);
                            new Said().put(c, hw).put(Numbers.words(m, lang), mw).into(ways);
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
                        new Said().put(c, hw).put("o'clock", hw).into(ways);
                        new Said().put(c, hw).into(ways);
                    } else if (m < 10) {
                        new Said().put(c, hw).put("oh " + Numbers.words(m, lang), mw).into(ways);
                        new Said().put(c, hw).put("zero " + Numbers.words(m, lang), mw).into(ways);
                    } else new Said().put(c, hw).put(Numbers.words(m, lang), mw).into(ways);
                }
                String n = Numbers.words(next, lang), c = Numbers.words(h12, lang);
                // American English (the recogniser's): "a quarter after eight", "ten of eight", "ten till eight"
                String[] past = {"past", "after"}, before = {"to", "of", "till"};
                switch (m) {
                    case 0: break;
                    case 15: for (String p : past) for (String a : new String[]{"", "a "}) ways.add(said(a + "quarter " + p + " " + c)); break;
                    case 30: ways.add(said("half past " + c)); ways.add(said("half " + c)); break;
                    case 45: for (String t : before) for (String a : new String[]{"", "a "}) ways.add(said(a + "quarter " + t + " " + n)); break;
                    default:
                        if (m < 30) for (String p : past) ways.add(said(Numbers.words(m, lang) + " " + p + " " + c));
                        else for (String t : before) ways.add(said(Numbers.words(60 - m, lang) + " " + t + " " + n));
                }
            }
            if (others != null) ways.addAll(others);
            add(i, to, ways);
            compound();
            return to - i;
        }

        /** An hour as said before "Uhr": "ein Uhr", not "eins Uhr" (both are heard). */
        List<String> hourWords(int h) {
            List<String> out = new ArrayList<>();
            out.add(Numbers.words(h, lang));
            if (lang == Lang.DE && h == 1) out.add("ein");
            return out;
        }

        /** A whole number before a unit ("Euro", "Komma"): German 1 also "ein", "eine", "einen". */
        List<List<String>> cardinals(long n) {
            List<List<String>> out = new ArrayList<>();
            out.add(said(Numbers.words(n, lang)));
            List<String> and = englishAnd(n);
            if (and != null) out.add(and);
            out.addAll(withoutOne(n));
            if (lang == Lang.DE && n == 1) for (String e : new String[]{"ein", "eine", "einen"}) out.add(said(e));
            // "a dollar fifty", "a meter eighty"
            if (lang == Lang.EN && n == 1) out.add(said("a"));
            return out;
        }

        /**
         * A hundred or a thousand said without its one: "hundertfünf", "tausend" (German), "a hundred and two",
         * "a thousand" (English).
         */
        List<List<String>> withoutOne(long n) {
            List<List<String>> out = new ArrayList<>();
            String plain = Numbers.words(n, lang);
            if (lang == Lang.DE && (plain.startsWith("einhundert") || plain.startsWith("eintausend"))) out.add(said(plain.substring(3)));
            if (lang == Lang.EN && (plain.startsWith("one hundred") || plain.startsWith("one thousand") || plain.startsWith("one million"))) {
                out.add(said("a" + plain.substring(3)));
                List<String> and = englishAnd(n);
                if (and != null) {
                    List<String> a = new ArrayList<>(and);
                    a.set(0, "a");
                    out.add(a);
                }
            }
            return out;
        }

        /** A whole number: its words; a year also as a year (1999 → nineteen ninety-nine); German 1 also "ein". */
        List<List<String>> numbers(long n, boolean year) {
            List<List<String>> ways = new ArrayList<>();
            ways.add(said(Numbers.words(n, lang)));
            List<String> and = englishAnd(n);
            if (and != null) ways.add(and);
            ways.addAll(withoutOne(n));
            if (year && n >= 1000 && n <= 9999) for (String y : Numbers.yearWords(n, lang)) ways.add(said(y));
            if (lang == Lang.EN) {
                // $1,500: "one thousand and five hundred", "fifteen hundred" (said so of sums and counts, not only years)
                String plain = Numbers.words(n, lang);
                int k = plain.indexOf("thousand ");
                if (n % 1000 >= 100 && k > 0) ways.add(said(plain.substring(0, k) + "thousand and " + plain.substring(k + "thousand ".length())));
                if (n >= 1100 && n <= 9999 && n % 100 == 0 && n % 1000 != 0) ways.add(said(Numbers.words(n / 100, lang) + " hundred"));
            }
            // "1 Buch" is said "ein Buch"
            if (lang == Lang.DE && n == 1) for (String e : new String[]{"ein", "eine", "einen", "einem", "einer"}) ways.add(said(e));
            return ways;
        }

        /**
         * The British "and" before the last part: 102 → one hundred and two, 1005 → one thousand and five (a
         * heard number must be heard whole, so the "and" is part of it); null when there is none.
         */
        List<String> englishAnd(long n) {
            if (lang != Lang.EN || n < 100 || n % 100 == 0) return null;
            String plain = Numbers.words(n, lang), tail = Numbers.words(n % 100, lang);
            if (!plain.endsWith(" " + tail)) return null;
            return said(plain.substring(0, plain.length() - tail.length()) + "and " + tail);
        }

        /**
         * 3,5 → drei Komma fünf; 3.5 → three point five (a German "3.5" also "drei Punkt fünf"). A half is said
         * as one far more often than as a decimal: "two and a half", "zweieinhalb", "anderthalb"; and a zero
         * after the point is "oh" in English ("version two point oh").
         */
        List<List<String>> decimal(long w, String frac, char sep) {
            List<List<String>> ways = new ArrayList<>();
            List<String> whole = said(Numbers.words(w, lang));
            List<String> digits = new ArrayList<>(), ohs = new ArrayList<>();
            for (char c : frac.toCharArray()) {
                digits.addAll(said(Numbers.words(c - '0', lang)));
                ohs.addAll(c == '0' ? said("oh") : said(Numbers.words(c - '0', lang)));
            }
            boolean half = frac.equals("5");
            if (lang == Lang.DE) {
                for (List<String> wh : cardinals(w)) {
                    ways.add(join(wh, join(said("komma"), digits)));
                    if (sep == '.') ways.add(join(wh, join(said("punkt"), digits)));
                    // "3,25" is also said "drei Komma fünfundzwanzig"
                    if (frac.length() == 2 && frac.charAt(0) != '0') ways.add(join(wh, join(said("komma"), said(Numbers.words(Integer.parseInt(frac), lang)))));
                }
                if (half) {
                    // zweieinhalb (one word, or two), zwei und einhalb ("ein halb" heard is that word in two); 1,5:
                    // eineinhalb, anderthalb. Not "und ein halb" as a way: "ein halb" would be said as one token for two
                    String wh = w == 1 ? "ein" : Numbers.words(w, lang);
                    ways.add(said(wh + "einhalb"));
                    ways.add(join(said(wh), said("einhalb")));
                    ways.add(join(said(wh), said("und einhalb")));
                    if (w == 1) ways.add(said("anderthalb"));
                }
            } else {
                ways.add(join(whole, join(said("point"), digits)));
                if (!ohs.equals(digits)) ways.add(join(whole, join(said("point"), ohs)));
                // "3.14" is also said "three point fourteen"
                if (frac.length() == 2 && frac.charAt(0) != '0') ways.add(join(whole, join(said("point"), said(Numbers.words(Integer.parseInt(frac), lang)))));
                if (w == 0) ways.add(join(said("point"), digits));
                if (half && w > 0) ways.add(join(whole, said("and a half")));
            }
            return ways;
        }

        /**
         * "1.5 hours": also "an hour and a half", "one hour and a half". Each token says its own written word (the
         * one, the half, the hours), so that "1.5 days" heard has the number right and only the unit wrong.
         */
        int andAHalf(int i, int last) {
            int unit = last + 1;
            String plural = word(unit), one = plural.substring(0, plural.length() - 1);
            String article = "aeiou".indexOf(one.charAt(0)) >= 0 || one.startsWith("hour") ? "an" : "a";
            Ways ways = new Ways();
            for (String said : new String[]{"point five", "and a half"})
                new Said().put("one", i).put(said, last).put(plural, unit).into(ways);
            for (String a : new String[]{article, "one"}) new Said().put(a, i).put(one, unit).put("and a half", last).into(ways);
            add(i, unit + 1, ways);
            compound();
            return unit + 1 - i;
        }

        /** "1,80 m": ein Meter achtzig, eins achtzig, eins Komma acht null Meter; one eighty, one meter eighty. */
        List<List<String>> length(long w, String frac, char sep) {
            List<List<String>> ways = new ArrayList<>();
            String[] meters = lang == Lang.DE ? new String[]{"meter"} : new String[]{"meter", "metre", "meters", "metres"};
            if (frac.length() == 2) {
                int c = Integer.parseInt(frac);
                List<String> cw = c == 0 ? new ArrayList<>() : said(Numbers.words(c, lang));
                for (List<String> wh : cardinals(w)) for (String m : meters) ways.add(join(wh, join(said(m), cw)));
                if (c > 0) ways.add(join(said(Numbers.words(w, lang)), cw));
            }
            for (List<String> d : decimal(w, frac, sep)) for (String m : meters) ways.add(join(d, said(m)));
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
            if (frac != null && frac.length() == 1) {
                // "12,5 €" is 12,50 €: said as cents too ("zwölf Euro fünfzig"), as well as the decimal it is written as
                ways.addAll(money(currency, w, frac + "0"));
                for (List<String> d : decimal(w, frac, lang == Lang.DE ? ',' : '.')) for (String n : names) ways.add(join(d, said(n)));
                return ways;
            }
            List<String> whole = said(Numbers.words(w, lang));
            if (frac == null) {
                List<List<String>> said = numbers(w, false);
                if (lang == Lang.EN && w == 1) said.add(said("a"));                  // "a dollar"
                for (List<String> r : said) for (String n : names) ways.add(join(r, said(n)));
                return ways;
            }
            String and = lang == Lang.DE ? "und" : "and";
            if (frac.length() == 2) {
                int c = Integer.parseInt(frac);
                List<String> cw = said(Numbers.words(c, lang));
                // "1,50 €": "einen Euro fünfzig", "ein Euro fünfzig", "eins fünfzig"
                // drei Euro fünfzig, drei Euro und fünfzig (Cent), three dollars (and) fifty (cents)
                for (List<String> wh : cardinals(w))
                    for (String n : names) {
                        if (c == 0) ways.add(join(wh, said(n)));
                        else
                            for (String unit : new String[]{n, n + " " + and}) {
                                List<String> head = join(wh, said(unit));
                                ways.add(join(head, cw));
                                for (String ct : cents) ways.add(join(head, join(cw, said(ct))));
                            }
                    }
                if (c > 0) ways.add(join(whole, cw));
                // $1.05: "one oh five"
                if (lang == Lang.EN && c > 0 && c < 10) ways.add(join(whole, join(said("oh"), cw)));
                if (w == 0 && c > 0) for (String ct : cents) ways.add(join(cw, said(ct)));
            }
            for (List<String> d : decimal(w, frac, lang == Lang.DE ? ',' : '.')) for (String n : names) ways.add(join(d, said(n)));
            return ways;
        }

        String currencyBefore(int i) {
            // "3 € 50": the sign goes with the number before it
            if (digits(i - 1) && currencyAfter(i - 1) != null) return null;
            String b = before(i).trim();
            return b.isEmpty() ? null : symbol(b.charAt(b.length() - 1));
        }

        String currencyAfter(int i) {
            String raw = after(i), a = raw.trim();
            // "11 $5.75": a sign right before the next number is that number's
            if (a.length() == 1 && digits(i + 1) && raw.endsWith(a) && raw.length() > 1) return null;
            return a.isEmpty() ? null : symbol(a.charAt(0));
        }

        String symbol(char c) {
            return c == '€' ? "€" : c == '$' ? "$" : c == '£' ? "£" : null;
        }

        /** English "3rd", "21st": the ordinal's words. */
        int englishOrdinal(int i) {
            Matcher m = ENGLISH_ORDINAL.matcher(word(i));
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
}
