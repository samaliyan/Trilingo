package io.github.samaliyan.trilingo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * "Listen and write": checks what was typed against the spoken word or sentence, word by word. Punctuation does
 * not count; letter case does in German (nouns start with a capital), ä/ö/ü/ß written as ae/oe/ue/ss is
 * "almost", and so is one slip in a longer word; another word, another ending or a word too many is wrong (ein
 * for kein, dem for den). Also marks which letters of the answer were missed. Pure Java.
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
    static final String NOTE_OLD = "that is the old spelling";
    static final String NOTE_APOSTROPHE = "mind the apostrophe";
    static final String NOTE_SHORT = "the other form, short or full, was asked for";
    static final String NOTE_SPACES = "mind the spaces and hyphens";

    /** The notes, the one that is told first; more than one can be true of a sentence. */
    private static final String[] NOTES = {NOTE_TYPO, NOTE_UMLAUT, NOTE_OLD, NOTE_NUMBER, NOTE_APOSTROPHE, NOTE_SHORT, NOTE_SPACES, NOTE_CAPITAL};
    private static final int TYPO = 1, UMLAUT = 2, OLD = 4, NUMBER = 8, APOSTROPHE = 16, SHORT = 32, SPACES = 64, CAPITAL = 128;
    /** Another word: no way to take the one for the other. */
    private static final int WRONG = -1;

    private Dictation() { }

    static Result check(String expected, String typed, Lang lang) {
        return check(expected, typed, lang, false);
    }

    /** As {@link #check} for what was heard: a number written in digits (20 for zwanzig, 5 Eier) was heard right. */
    static Result heard(String expected, String typed, Lang lang) {
        return check(expected, typed, lang, true);
    }

    private static Result check(String expected, String typed, Lang lang, boolean heard) {
        String e = plain(heard ? units(expected, lang) : expected), t = plain(heard ? units(typed, lang) : typed);
        boolean[] missed = missed(expected, typed);
        if (t.isEmpty()) return new Result(Grade.WRONG, "", missed);
        if (e.equals(t)) return new Result(Grade.RIGHT, "", new boolean[expected.length()]);
        int notes = new Compare(e, t, lang, heard).notes();
        if (notes == WRONG && heard) {
            // 8:30 for halb neun, 2,20 Euro for zwei Euro zwanzig: the rest is compared with it as written
            String said = withTime(expected, typed, lang);
            if (said != null) {
                notes = new Compare(e, plain(said), lang, true).notes();
                if (notes != WRONG && !expected.matches(".*[0-9].*")) notes |= NUMBER;
            }
        }
        if (notes == 0) return new Result(Grade.RIGHT, "", new boolean[expected.length()]);
        if (notes == WRONG) return new Result(Grade.WRONG, "", missed);
        String note = "";
        for (int i = 0; i < NOTES.length && note.isEmpty(); i++) if ((notes & 1 << i) != 0) note = NOTES[i];
        // only the capitals: these are the letters to look at
        return new Result(Grade.ALMOST, note, notes == CAPITAL ? missedCapitals(expected, typed, lang) : missed);
    }

    /** Words of a time or a sum of money beside its numbers. */
    private static final Set<String> OF_NUMBERS = new java.util.HashSet<>(java.util.Arrays.asList(("halb viertel dreiviertel nach vor uhr minuten euro cent komma "
            + "€ $ £ half quarter past to o'clock euros cents pound pounds pence dollar dollars").split(" ")));

    /**
     * The typed text with its time or sum in digits (or in words) changed for the one of {@code expected}, when both are
     * said the same way; null when there are not one such in each, or they are not the same.
     */
    private static String withTime(String expected, String typed, Lang lang) {
        if (lang == Lang.FA || !(expected + typed).matches("(?s).*[0-9].*")) return null;
        String[] e = expected.trim().split("\\s+"), t = typed.trim().split("\\s+");
        int[] a = numbers(e, lang), b = numbers(t, lang);
        if (a == null || b == null) return null;
        String want = part(e, a[0], a[1]), got = part(t, b[0], b[1]);
        Shadowing.Result r = Shadowing.scoreOne(want.replaceAll("[.,!?;:]+$", ""), got.replaceAll("[.,!?;:]+$", ""), lang);
        return r.judged && r.percent == 100 && r.extra.isEmpty() ? part(t, 0, b[0]) + " " + want + " " + part(t, b[1], t.length) : null;
    }

    private static String part(String[] w, int from, int to) {
        return String.join(" ", java.util.Arrays.asList(w).subList(from, to));
    }

    /** The one place of the text with numbers (halb neun, 8:30 Uhr, zwei Euro zwanzig), {from, to}; null when there are none or more. */
    private static int[] numbers(String[] w, Lang lang) {
        int from = -1, to = -1;
        for (int i = 0; i < w.length; i++) {
            String x = plain(w[i]).toLowerCase(Locale.ROOT);
            boolean number = w[i].matches(".*[0-9].*") || Shadowing.numberWord(umlautsWritten(x), lang) || x.matches("halb|(drei)?viertel|half|quarter");
            if (!number && !(OF_NUMBERS.contains(x) && from >= 0 && to == i) || w[i].matches("(?i)eine?[nmrs]?")) continue;
            if (from >= 0 && to < i) return null;
            if (from < 0) from = i;
            to = i + 1;
        }
        // … 5 nach, … acht vor: that word belongs to what follows
        while (to > from && from >= 0 && plain(w[to - 1]).toLowerCase(Locale.ROOT).matches("nach|vor|to|past")) to--;
        return from < 0 ? null : new int[]{from, to};
    }

    /**
     * The typed words beside the expected ones: each word the same, or the same but for its spelling (see the notes),
     * a few words written as another few (I'm and I am, E-Mail-Adresse and Email Adresse, 21 and twenty-one).
     */
    private static final class Compare {
        final List<String> e, t;
        final Lang lang;
        final boolean heard, sentence;
        /** The notes of the rest from each pair of places; null when not looked at yet. */
        final Integer[][] seen;

        Compare(String e, String t, Lang lang, boolean heard) {
            this.e = words(e);
            this.t = words(t);
            this.lang = lang;
            this.heard = heard;
            boolean article = lang == Lang.DE && e.matches("(?i)(der|die|das) \\S+") || lang == Lang.EN && e.matches("to \\S+");
            sentence = this.e.size() > 1 && !article;
            seen = new Integer[this.e.size() + 1][this.t.size() + 1];
        }

        private static List<String> words(String s) {
            List<String> out = new ArrayList<>();
            // a dash alone is punctuation
            for (String w : s.split(" ")) if (!w.replace("-", "").isEmpty()) out.add(w);
            return out;
        }

        int notes() {
            if (t.isEmpty() || Math.abs(e.size() - t.size()) > 12) return WRONG;
            return rest(0, 0);
        }

        private int rest(int i, int j) {
            if (i == e.size() && j == t.size()) return 0;
            if (i == e.size() || j == t.size()) return WRONG;
            if (seen[i][j] != null) return seen[i][j];
            int best = WRONG;
            for (int m = 1; m <= 6 && i + m <= e.size() && best != 0; m++)
                for (int n = 1; n <= 6 && j + n <= t.size() && best != 0; n++) {
                    int here = m == 1 && n == 1 ? pair(e.get(i), t.get(j), i == 0) : some(join(e, i, m), join(t, j, n), m, n, join(e, i + m, e.size() - i - m));
                    if (here == WRONG) continue;
                    int rest = rest(i + m, j + n);
                    // one slip in the whole text
                    if (rest == WRONG || (here & rest & TYPO) != 0) continue;
                    if (better(here | rest, best)) best = here | rest;
                }
            seen[i][j] = best;
            return best;
        }

        private static boolean better(int a, int b) {
            return b == WRONG || (a & TYPO) < (b & TYPO) || (a & TYPO) == (b & TYPO) && Integer.bitCount(a) < Integer.bitCount(b);
        }

        private static String join(List<String> w, int from, int n) {
            return String.join(" ", w.subList(from, from + n));
        }

        /** Whether capitals differ where they count: in English not at the first letter of all. */
        private int capital(String x, String y, boolean first) {
            if (lang == Lang.FA || x.isEmpty() || y.isEmpty() || first && lang == Lang.EN) return 0;
            return Character.isUpperCase(x.charAt(0)) == Character.isUpperCase(y.charAt(0)) ? 0 : CAPITAL;
        }

        /** One word for one. */
        private int pair(String x, String y, boolean first) {
            if (x.equals(y)) return 0;
            if (x.equalsIgnoreCase(y)) return lang == Lang.EN && first && x.substring(1).equals(y.substring(1)) ? 0 : lang == Lang.FA ? 0 : CAPITAL;
            int cap = capital(x, y, first);
            String a = x.toLowerCase(Locale.ROOT), b = y.toLowerCase(Locale.ROOT);
            if (Written.same(lang, a, b)) return x.length() > 1 && x.equals(x.toUpperCase(Locale.ROOT)) ? 0 : cap;       // OK, okay
            if (lang == Lang.DE) {
                if (Written.old(x, y)) return OLD | cap;
                if (umlautsWritten(a).equals(umlautsWritten(b))) return UMLAUT | cap;
                // Madchen for Mädchen: no word of its own (mochte for möchte is one)
                if (Words.fold(lang, a).equals(Words.fold(lang, b)) && b.equals(dotless(b)) && !common(y)) return UMLAUT | cap;
            }
            String p = a.replace("'", ""), q = b.replace("'", "");
            // Wie gehts? is right too
            if (p.equals(q)) return lang == Lang.DE && a.endsWith("'s") && b.equals(p) ? cap : APOSTROPHE | cap;
            if (p.replace("-", "").equals(q.replace("-", ""))) return SPACES | cap;
            if (Written.shortForm(lang, a, b)) return shortForm(a, b);
            int number = number(a, b);
            if (number != WRONG) return number;
            return slip(a, b, x) ? TYPO | cap : WRONG;
        }

        /** I am for I'm: to be written as it was heard; from the meaning both are right (but in dem is not im everywhere). */
        private int shortForm(String a, String b) {
            return !heard && (lang == Lang.EN || Written.withEs(a) != null || Written.withEs(b) != null) ? 0 : SHORT;
        }

        /** A few words for a few others, {@code m} for {@code n}; {@code next}: what is expected after them. */
        private int some(String x, String y, int m, int n, String next) {
            int cap = capital(x, y, false) & ~(e.get(0).length() > 0 && x.startsWith(e.get(0)) && lang == Lang.EN ? CAPITAL : 0);
            String a = x.toLowerCase(Locale.ROOT), b = y.toLowerCase(Locale.ROOT);
            if (Math.min(m, n) == 1 && Math.max(m, n) <= 3) {
                if (Written.same(lang, a, b)) return 0;
                if (Written.shortForm(lang, a, b)) return n > 1 && lang == Lang.EN && !Written.stands(b, next) ? WRONG : shortForm(a, b);
            }
            if (m <= 3 && n <= 3 && join(a).equals(join(b))) return SPACES | cap;
            return number(a, b);
        }

        private static String join(String s) {
            return s.replaceAll("[ '-]", "");
        }

        /** Digits for words (almost: the words were asked), or words for digits. */
        private int number(String a, String b) {
            if (!heard) return WRONG;
            if (says(b, a)) return NUMBER;
            return says(a, b) ? 0 : WRONG;
        }

        /** Whether the digits are read as the words: 20, 3 (dritten), 3rd, 1 (einen), 1999. */
        private boolean says(String digits, String words) {
            java.util.regex.Matcher d = DIGITS.matcher(digits);
            if (!d.matches() || !words.matches("[^0-9]+")) return false;
            long n = Long.parseLong(d.group(1));
            String w = words.replace('-', ' ');
            boolean ordinal = !d.group(2).isEmpty();
            if (!ordinal) {
                List<String> said = new ArrayList<>(Numbers.yearWords(n, lang));
                said.add(Numbers.words(n, lang));
                for (String s : said) if (w.equals(s.replace('-', ' ').toLowerCase(Locale.ROOT)) || w.equals(s.replace('-', ' ').replace(" and ", " "))) return true;
                if (lang == Lang.DE && (n == 1 && w.matches("ein(e|en|em|er|es)?") || n == 100 && w.equals("hundert") || n == 1000 && w.equals("tausend"))) return true;
                if (lang == Lang.EN && (n == 100 && w.equals("a hundred") || n == 1000 && w.equals("a thousand"))) return true;
            }
            if (lang == Lang.EN) return ordinal && w.equals(Numbers.ordinal(n, lang).replace('-', ' '));
            return lang == Lang.DE && w.matches(java.util.regex.Pattern.quote(Numbers.ordinal(n, lang)) + "[nrsm]?");
        }

        /**
         * One wrong letter, or two that changed places. A single word (its article is right, and does not count) has
         * six letters or more, and what was typed is no other word (Kirsche for Kirche: {@link OtherWord}). In a sentence
         * the word is of five letters or more, and what was typed is no word at all: another form of the word is a mistake
         * there (lives and live, eine and einen). A name cannot be known from hearing it.
         */
        private boolean slip(String a, String b, String word) {
            if (distance(a, b) != 1) return sentence && Names.person(word) && sound(a).equals(sound(b));
            if (otherShort(a, b)) return false;
            if (!sentence) return a.length() >= 6 && !OtherWord.is(lang, a, b) && !twoWords(a, b);
            if (words() == null) return join(e, 0, e.size()).length() >= 6 && !SMALL.contains(a) && !SMALL.contains(b);
            if (Names.person(word)) return sound(a).equals(sound(b)) || !known(b) && a.length() >= 4;
            // bite for bitte, hattte: a letter doubled or not, when that is no word (denn for den is one)
            if (a.replaceAll("(.)\\1+", "$1").equals(b.replaceAll("(.)\\1+", "$1"))) return a.length() >= 3 && !common(b) && !listed(b);
            return a.length() >= 5 && !known(b) && !ending(a, b);
        }

        /** Whether the dictionary has the word or one it is a form of (hopping, deserts): the word lists have foreign ones too (must in German). */
        private boolean listed(String w) {
            Dict d = lang == Lang.EN ? OtherWord.english : lang == Lang.DE ? OtherWord.german : null;
            return d != null && d.find(w) != null;
        }

        /** Whether one short form was written for another: you've for you're, what's for that's, won't for don't. */
        private boolean otherShort(String a, String b) {
            int i = a.indexOf('\''), j = b.indexOf('\'');
            if (lang != Lang.EN || i <= 0 || j <= 0) return false;
            String x = b.substring(0, j);
            boolean not = b.endsWith("n't");
            return !a.substring(i).equals(b.substring(j)) || !a.startsWith(x) && (not ? x.matches("can|won|shan") || Written.CONTRACTED_NOT.contains(x.substring(0, x.length() - 1)) : known(x));
        }

        /** Whether both are everyday words of the dictionary that are not forms of each other: kennen and können, reserve and preserve. */
        private boolean twoWords(String a, String b) {
            Dict d = lang == Lang.EN ? OtherWord.english : lang == Lang.DE ? OtherWord.german : null;
            Dict.Entry x = d == null ? null : d.find(a), y = d == null ? null : d.find(b);
            if (x == null || y == null || x == y || !x.word.equalsIgnoreCase(a) || !y.word.equalsIgnoreCase(b) || !common(b)) return false;
            int same = 0;
            while (same < Math.min(a.length(), b.length()) && a.charAt(same) == b.charAt(same)) same++;
            // Dusche and duschen, allein and alleine differ in their ending; Aktion and Action, darauf and drauf are close
            return (same < Math.min(a.length(), b.length()) - 1 || a.length() == b.length()) && !sound(a).equals(sound(b))
                    && !a.replaceFirst("^dar", "dr").equals(b.replaceFirst("^dar", "dr"));
        }

        private Words words() {
            return lang == Lang.EN ? OtherWord.englishWords : lang == Lang.DE ? OtherWord.germanWords : null;
        }

        private boolean known(String w) {
            Words l = words();
            Dict d = lang == Lang.EN ? OtherWord.english : lang == Lang.DE ? OtherWord.german : null;
            Dict.Entry x = d == null ? null : d.find(w);
            return l != null && (Spelling.known(l, w) || l.known(w)) || x != null && x.word.equalsIgnoreCase(w);
        }

        /** A word that a learner may well mean (schon for schön); not one the list has from a name or an old book (horen). */
        private boolean common(String w) {
            Words l = words();
            int rank = l == null ? -1 : l.rank(w);
            return rank >= 0 && rank < 9000 || known(w) && (l == null || rank < 0);
        }

        /** Whether the two are forms of one word, with another ending each (freundlichen, freundlicher; walks, walk). */
        private boolean ending(String a, String b) {
            int same = 0;
            while (same < Math.min(a.length(), b.length()) && a.charAt(same) == b.charAt(same)) same++;
            if (lang == Lang.EN) return !a.endsWith("ss") && !b.endsWith("ss") && (a.equals(b + "s") || b.equals(a + "s"));
            for (int k = Math.max(3, same - 3); k <= same; k++) {
                String x = a.substring(k), y = b.substring(k);
                if (!x.equals(y) && ENDINGS.contains(x) && ENDINGS.contains(y)
                        && !(y.equals("n") && !"elr".contains(b.substring(k - 1, k)))) return true;
            }
            return false;
        }
    }

    private static final Set<String> ENDINGS = new java.util.HashSet<>(java.util.Arrays.asList("e", "en", "em", "er", "es", "n", "st", "t", "te", "ten", "test", "tet"));
    /** The small words that are never a slip of each other, also before the word lists are read. */
    private static final Set<String> SMALL = new java.util.HashSet<>(java.util.Arrays.asList(("ein eine einen einem einer eines kein keine keinen keinem "
            + "keiner mein dein sein der die das dem den des dass nicht ist isst seit seid not now no a an he she the to two").split(" ")));
    private static final java.util.regex.Pattern DIGITS = java.util.regex.Pattern.compile("([0-9]{1,9})(st|nd|rd|th|)");

    /** A name as it sounds: Sara and Sarah, Mina and Minna. */
    private static String sound(String name) {
        return name.replaceAll("(?<=[aeiouäöü])h", "").replace("ph", "f").replace("ck", "k").replace('c', 'k').replace('y', 'i').replaceAll("(.)\\1", "$1");
    }

    private static String dotless(String s) {
        return s.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u').replace('ß', 's');
    }

    /** Signs beside a number in words, and no dots in long numbers: 5 € → 5 Euro, £5 → 5 pounds, 20.000 → 20000. */
    private static String units(String s, Lang lang) {
        if (s == null || lang == Lang.FA || !s.matches("(?s).*[0-9].*")) return s;
        boolean de = lang == Lang.DE;
        return s.replaceAll("(?<=[0-9])[.,](?=[0-9]{3}([^0-9]|$))", "")
                .replaceAll("([£$€]) ?([0-9]+)", "$2$1")
                .replaceAll("([0-9]) ?€", "$1 " + (de ? "Euro" : "euros")).replaceAll("([0-9]) ?\\$", "$1 " + (de ? "Dollar" : "dollars"))
                .replaceAll("([0-9]) ?£", "$1 " + (de ? "Pfund" : "pounds")).replaceAll("([0-9]) ?%", "$1 " + (de ? "Prozent" : "percent"));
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

    /** Edit distance (insert, delete or change one letter, or change the places of two: recieve). */
    static int distance(String a, String b) {
        int[] before = new int[b.length() + 1], prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) cur[j] = Math.min(cur[j], before[j - 2] + 1);
            }
            int[] x = before;
            before = prev;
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

    /** Letters of {@code expected} written small for a capital, or the other way round. */
    private static boolean[] missedCapitals(String expected, String typed, Lang lang) {
        boolean[] out = new boolean[expected.length()];
        int j = 0;
        boolean first = true;
        for (int i = 0; i < out.length; i++) {
            char c = expected.charAt(i);
            if (!Character.isLetter(c)) continue;
            while (j < typed.length() && Character.toLowerCase(typed.charAt(j)) != Character.toLowerCase(c)) j++;
            if (j == typed.length()) break;
            // the first letter of an English sentence does not count
            out[i] = typed.charAt(j++) != c && !(first && lang == Lang.EN);
            first = false;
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
