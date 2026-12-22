package io.github.samaliyan.trilingo;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Numbers in English, German and Persian: "8" (also "۸" or "٨") ↔ eight / acht / هشت, with the ordinal
 * (eighth / achte / هشتم). Voice search in Persian writes digits, and a number has no translation of its
 * own, so the app turns it into the number word. Pure Java; 0 to 999,999,999.
 */
final class Numbers {
    static final long MAX = 999_999_999L;

    private Numbers() { }

    /** The value of text made only of digits (any script, with , . or spaces between groups), or -1. */
    static long parse(String text) {
        if (text == null) return -1;
        String s = text.trim();
        // "8." is the German way to write "8th": the number is the same
        if (s.length() > 1 && s.endsWith(".") && isDigit(s.charAt(s.length() - 2))) s = s.substring(0, s.length() - 1);
        if (s.isEmpty() || s.length() > 15) return -1;
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') d.append(c);
            else if (c >= '۰' && c <= '۹') d.append((char) ('0' + c - '۰'));   // Persian digits
            else if (c >= '٠' && c <= '٩') d.append((char) ('0' + c - '٠'));   // Arabic digits
            else if (c == ',' || c == '.' || c == ' ' || c == '٬' || c == ' ') {
                // group separator only: "1,000", "1.000", "1 000" (never a decimal point)
                if (d.length() == 0 || !groupFollows(s, i)) return -1;
                // nothing before the thousands but a nought: 0.125 and 0,500 are decimals
                if (d.toString().matches("0+")) return -1;
            } else return -1;
        }
        if (d.length() == 0 || d.length() > 9) return -1;
        return Long.parseLong(d.toString());
    }

    /** After a separator come exactly three digits, then the end or another separator. */
    private static boolean groupFollows(String s, int i) {
        int n = 0, j = i + 1;
        while (j < s.length() && isDigit(s.charAt(j))) {
            n++;
            j++;
        }
        return n == 3 && (j == s.length() || !isDigit(s.charAt(j)));
    }

    private static boolean isDigit(char c) {
        return (c >= '0' && c <= '9') || (c >= '۰' && c <= '۹') || (c >= '٠' && c <= '٩');
    }

    /**
     * A decimal number in words ("3,5" / "3.5" → three point five / drei Komma fünf / سه ممیز پنج), or null.
     * Only a whole part and 1–3 digits after the point (a group of three after "." or "," is a thousands
     * separator only when the whole part is 1–3 digits and there are more groups: 1.000 stays one thousand).
     */
    static String decimalWords(String text, Lang l) {
        String s = text == null ? "" : text.trim();
        StringBuilder d = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '۰' && c <= '۹') d.append((char) ('0' + c - '۰'));
            else if (c >= '٠' && c <= '٩') d.append((char) ('0' + c - '٠'));
            else if (c == '٫') d.append('.');
            else d.append(c);
        }
        String t = d.toString();
        if (!t.matches("[0-9]{1,9}[.,][0-9]{1,3}") || parse(s) >= 0) return null;
        int i = Math.max(t.indexOf('.'), t.indexOf(','));
        long whole = Long.parseLong(t.substring(0, i));
        String frac = t.substring(i + 1);
        switch (l) {
            case DE: {
                StringBuilder b = new StringBuilder(german(whole)).append(" Komma");
                for (char c : frac.toCharArray()) b.append(' ').append(german(c - '0'));
                return b.toString();
            }
            case FA:
            {
                // the zeros after the point are said (3.05 is not 3.5): سه ممیز صفر پنج
                StringBuilder b = new StringBuilder(persian(whole)).append(" ممیز");
                int z = 0;
                while (z < frac.length() - 1 && frac.charAt(z) == '0') {
                    b.append(" صفر");
                    z++;
                }
                return b.append(' ').append(persian(Long.parseLong(frac.substring(z)))).toString();
            }
            default: {
                StringBuilder b = new StringBuilder(english(whole)).append(" point");
                for (char c : frac.toCharArray()) b.append(' ').append(english(c - '0'));
                return b.toString();
            }
        }
    }

    /** The number written as a word in the language ("8" → eight / acht / هشت). */
    static String words(long n, Lang l) {
        if (n < 0 || n > MAX) return "";
        switch (l) {
            case DE: return german(n);
            case FA: return persian(n);
            default: return english(n);
        }
    }

    /**
     * The other ways a year is said, besides the number itself: 1999 → nineteen ninety-nine /
     * neunzehnhundertneunundneunzig, 2024 → twenty twenty-four, two thousand and twenty-four / zwanzig
     * vierundzwanzig, 1905 → nineteen oh five. Only for 1100 to 2099 (and only English and German); else none.
     */
    static java.util.List<String> yearWords(long n, Lang l) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (n < 1100 || n > 2099 || l == Lang.FA) return out;
        long hi = n / 100, lo = n % 100;
        if (l == Lang.DE) {
            if (n < 2000) out.add(german(hi) + "hundert" + (lo == 0 ? "" : german(lo)));
            else if (lo >= 10) out.add("zwanzig " + german(lo));
            return out;
        }
        if (n >= 2000 && n < 2010) {
            if (lo > 0) {
                out.add("two thousand and " + english(lo));
                out.add("twenty oh " + english(lo));
            }
            return out;
        }
        if (lo == 0) out.add(english(hi) + " hundred");
        else if (lo < 10) out.add(english(hi) + " oh " + english(lo));
        else out.add(english(hi) + " " + english(lo));
        // "two thousand and twenty-four", "one thousand nine hundred and ninety-nine": the British "and"
        if (lo > 0) {
            String plain = english(n), tail = english(lo);
            out.add(plain.substring(0, plain.length() - tail.length()) + "and " + tail);
        }
        return out;
    }

    /** The ordinal: eighth / achte / هشتم. */
    static String ordinal(long n, Lang l) {
        if (n < 0 || n > MAX) return "";
        switch (l) {
            case DE: {
                if (n >= 1_000_000) {
                    long rest = n % 1_000_000, m = n / 1_000_000;
                    // millionste, zweimillionste; eine Million erste
                    if (rest == 0) return (m == 1 ? "" : german(m)) + "millionste";
                    return german(n - rest) + " " + ordinal(rest, l);
                }
                long small = n % 100;
                String head = n >= 100 && small > 0 && small < 20 ? german(n - small) : "";
                if (!head.isEmpty() || n < 20) {
                    switch ((int) small) {
                        case 1: return head + "erste";
                        case 3: return head + "dritte";
                        case 7: return head + "siebte";
                        case 8: return head + "achte";
                        default: return head + german(small) + "te";
                    }
                }
                return german(n) + "ste";
            }
            case FA: {
                if (n == 1) return "یکم";
                if (n == 3) return "سوم";
                String w = persian(n);
                if (w.endsWith("سه")) return w.substring(0, w.length() - 2) + "سوم";
                // سی → سی‌ام (a word ending in the vowel ی takes ‌ام)
                return w.endsWith("سی") ? w + "‌ام" : w + "م";
            }
            default: {
                String w = english(n);
                int sp = Math.max(w.lastIndexOf(' '), w.lastIndexOf('-'));
                String head = w.substring(0, sp + 1), last = w.substring(sp + 1);
                return head + englishOrdinal(last);
            }
        }
    }

    private static final String[] EN_ONES = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"};
    private static final String[] EN_TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};

    private static String english(long n) {
        if (n < 20) return EN_ONES[(int) n];
        if (n < 100) return EN_TENS[(int) (n / 10)] + (n % 10 == 0 ? "" : "-" + EN_ONES[(int) (n % 10)]);
        if (n < 1000) return EN_ONES[(int) (n / 100)] + " hundred" + (n % 100 == 0 ? "" : " " + english(n % 100));
        if (n < 1_000_000) return english(n / 1000) + " thousand" + (n % 1000 == 0 ? "" : " " + english(n % 1000));
        return english(n / 1_000_000) + " million" + (n % 1_000_000 == 0 ? "" : " " + english(n % 1_000_000));
    }

    private static String englishOrdinal(String w) {
        switch (w) {
            case "one": return "first";
            case "two": return "second";
            case "three": return "third";
            case "five": return "fifth";
            case "eight": return "eighth";
            case "nine": return "ninth";
            case "twelve": return "twelfth";
            default: return w.endsWith("y") ? w.substring(0, w.length() - 1) + "ieth" : w + "th";
        }
    }

    private static final String[] DE_ONES = {"null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn",
            "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn"};
    private static final String[] DE_TENS = {"", "", "zwanzig", "dreißig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig"};

    private static String german(long n) {
        if (n < 20) return DE_ONES[(int) n];
        if (n < 100) {
            int one = (int) (n % 10);
            return one == 0 ? DE_TENS[(int) (n / 10)] : (one == 1 ? "ein" : DE_ONES[one]) + "und" + DE_TENS[(int) (n / 10)];
        }
        if (n < 1000) return germanPrefix(n / 100) + "hundert" + (n % 100 == 0 ? "" : german(n % 100));
        if (n < 1_000_000) return germanPrefix(n / 1000) + "tausend" + (n % 1000 == 0 ? "" : german(n % 1000));
        long m = n / 1_000_000;
        return (m == 1 ? "eine Million" : german(m) + " Millionen") + (n % 1_000_000 == 0 ? "" : " " + german(n % 1_000_000));
    }

    /** "ein" instead of "eins" before hundert / tausend. */
    private static String germanPrefix(long n) {
        if (n == 1) return "ein";
        String g = german(n);
        return n % 100 == 1 ? g.substring(0, g.length() - 1) : g;      // 101 000: einhunderteintausend
    }

    private static final String[] FA_ONES = {"صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه", "ده",
            "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده"};
    private static final String[] FA_TENS = {"", "", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود"};
    private static final String[] FA_HUNDREDS = {"", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد"};

    private static String persian(long n) {
        if (n < 20) return FA_ONES[(int) n];
        if (n < 100) return FA_TENS[(int) (n / 10)] + (n % 10 == 0 ? "" : " و " + FA_ONES[(int) (n % 10)]);
        if (n < 1000) return FA_HUNDREDS[(int) (n / 100)] + (n % 100 == 0 ? "" : " و " + persian(n % 100));
        if (n < 1_000_000) return (n / 1000 == 1 ? "" : persian(n / 1000) + " ") + "هزار" + (n % 1000 == 0 ? "" : " و " + persian(n % 1000));
        return persian(n / 1_000_000) + " میلیون" + (n % 1_000_000 == 0 ? "" : " و " + persian(n % 1_000_000));
    }

    /** Number words → value, for the words of 0 … 1000 in the three languages ("acht" → 8). */
    private static Map<String, Long> known;

    static synchronized long valueOf(String word) {
        if (known == null) {
            known = new HashMap<>();
            for (long i = 0; i <= 1000; i++)
                for (Lang l : Lang.values()) known.putIfAbsent(key(words(i, l)), i);
        }
        String k = key(word == null ? "" : word);
        Long v = known.get(k);
        if (v != null) return v;
        long g = ofGerman(k);
        return g >= 0 ? g : ofEnglish(k);
    }

    /**
     * German number words up to 999,999 as people write them ("hundert", "tausend", "zweitausend",
     * "hundertzwei", "dreissig"); else -1.
     */
    private static long ofGerman(String k) {
        if (!k.matches("[a-zäöü]+")) return -1;
        int t = k.indexOf("tausend");
        if (t < 0) return germanSmall(k);
        String head = k.substring(0, t), tail = k.substring(t + "tausend".length());
        long h = head.isEmpty() || head.equals("ein") ? 1 : germanSmall(head);
        if (h < 0 && head.endsWith("ein")) h = germanSmall(head + "s");        // einhunderteintausend: 101 thousand
        long r = tail.isEmpty() ? 0 : germanSmall(tail);
        return h < 1 || r < 0 ? -1 : h * 1000 + r;
    }

    /** German words of 0 … 999 ("hundert" = einhundert); else -1. */
    private static long germanSmall(String k) {
        if (k.startsWith("hundert")) k = "ein" + k;
        Long v = known.get(k);
        return v != null && v < 1000 && key(german(v)).equals(k) ? v : -1;
    }

    /**
     * English number words of any size ("one thousand nine hundred ninety" → 1990, "a hundred",
     * "one hundred and five"); else -1.
     */
    static long ofEnglish(String text) {
        String t = Text.clean(text).toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return -1;
        String[] toks = t.split("[ -]+");
        if (toks.length == 1 && toks[0].equals("zero")) return 0;
        // The words must follow the order of a written number, or any sequence of number words would add up to
        // something ("one two" was 3, "hundred hundred" 10000): per group of three digits [a|1-99] hundred,
        // then tens and ones, then a larger scale word than the one before.
        long total = 0, cur = 0, lastScale = Long.MAX_VALUE;
        boolean hundreds = false, tens = false, ones = false, article = false, and = false;
        String prev = "";
        for (String tok : toks) {
            int v = java.util.Arrays.asList(EN_ONES).indexOf(tok);
            int ten = java.util.Arrays.asList(EN_TENS).indexOf(tok);
            long scale = tok.equals("thousand") ? 1000 : tok.equals("million") ? 1_000_000 : 0;
            if (tok.equals("a")) {                                    // a hundred, a thousand: only to open a group
                if (article || hundreds || tens || ones || and) return -1;
                article = true;
            } else if (tok.equals("and")) {                           // one hundred and five, one thousand and five
                if (!prev.equals("hundred") && !prev.equals("thousand") && !prev.equals("million")) return -1;
                and = true;
            } else if (v >= 1 && v <= 9) {                            // twenty-one, one hundred five, five
                if (ones || article) return -1;
                cur += v;
                ones = true;
                and = false;
            } else if (v >= 10) {                                     // eleven, one hundred twelve
                if (ones || tens || article) return -1;
                cur += v;
                ones = true;
                and = false;
            } else if (ten > 1) {
                if (ones || tens || article) return -1;
                cur += ten * 10L;
                tens = true;
                and = false;
            } else if (tok.equals("hundred")) {                       // nineteen hundred, a hundred, hundred
                if (hundreds || and) return -1;
                cur = (cur == 0 ? 1 : cur) * 100;
                hundreds = true;
                tens = ones = article = false;
            } else if (scale > 0) {
                // a group of 1-999 before it (thousand alone, a thousand), each scale smaller than the last
                boolean empty = cur == 0;
                if (scale >= lastScale || and || empty && !article && total > 0 || cur > 999) return -1;
                total += (empty ? 1 : cur) * scale;
                lastScale = scale;
                cur = 0;
                hundreds = tens = ones = article = false;
            } else {
                return -1;                                            // a word that is no number word, or zero
            }
            prev = tok;
        }
        if (article || and) return -1;                                // "a", "five and": unfinished
        return total + cur;
    }

    /** The value of a number lookup: its words in any language up to 1000, or the English words of any size. */
    static long valueOfLookup(Lookup l) {
        long n = valueOf(l.query);
        if (n >= 0) return n;
        Lookup.Result en = l.result(Lang.EN);
        return en == null ? -1 : ofEnglish(en.text);
    }

    /** The language whose words for {@code n} are {@code word} (vierzig → German), or null. */
    static Lang languageOf(String word, long n) {
        // the German noun: English writes million small
        if (n == 1_000_000 && Text.clean(word).equals("Million")) return Lang.DE;
        for (Lang l : Lang.values()) if (key(words(n, l)).equals(key(word))) return l;
        // written another way (hundert, zweitausend, a hundred, one hundred and five)
        if (n < 0 || valueOf(word) != n) return null;
        String k = key(word);
        if (ofGerman(k) == n) return Lang.DE;
        if (ofEnglish(k) == n) return Lang.EN;
        return null;
    }

    private static String key(String s) {
        return Text.unifyPersian(Text.clean(s)).toLowerCase(Locale.ROOT).replace('‌', ' ').replace("ß", "ss");
    }

    /** "8" in the script of the language: Persian digits for Persian. */
    static String digits(long n, Lang l) {
        // Locale.US: older Android writes no thousands separator for Locale.ROOT
        String s = String.format(Locale.US, "%,d", n);
        if (l != Lang.FA) return l == Lang.DE ? s.replace(',', '.') : s;
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) b.append(c >= '0' && c <= '9' ? (char) ('۰' + c - '0') : c == ',' ? '٬' : c);
        return b.toString();
    }
}
