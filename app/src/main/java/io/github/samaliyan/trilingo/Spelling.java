package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * "Did you mean": the known words closest to a misspelt one, best first.
 *
 * <p>Up to two or three mistakes for longer words. A mistake costs less when it is a typical one:
 * a neighbouring key (QWERTY, QWERTZ, the Persian layout), a missing or doubled letter (Schmeterling),
 * two letters swapped (Fruend), a letter that sounds the same (ph/f, ä/e, ß/ss; in Persian س/ص/ث,
 * ز/ذ/ض/ظ, ت/ط, ه/ح, ق/غ, ا/ع) or a left-out vowel. Among equally close words the more common wins.
 */
final class Spelling {
    private Spelling() {
    }

    static final class Candidate {
        final String word;
        final double cost;

        Candidate(String word, double cost) {
            this.word = word;
            this.cost = cost;
        }

        @Override public String toString() {
            return word + "(" + String.format(Locale.ROOT, "%.2f", cost) + ")";
        }
    }

    /**
     * A real word, not a typo: in the list; a Persian verb form of a known verb (میروم، نخریدم، بروید); a British
     * spelling of a known American word (colour, organise, centre, travelling, licence, catalogue).
     */
    static boolean known(Words w, String typed) {
        if (w == null) return false;
        String t = Text.clean(typed);
        if (t.isEmpty() || w.known(t)) return true;
        if (w.lang == Lang.FA) {
            String inf = t.contains(" ") ? null : PersianVerbs.infinitiveOf(t, w::known);
            return inf != null && (w.known(inf) || PersianVerbs.analyze(inf) != null);
        }
        if (w.lang == Lang.EN) {
            for (String us : american(t.toLowerCase(Locale.ROOT))) if (w.known(us)) return true;
            // British words no rule gives (grey, learnt, tyre), also with -s: right as written. (Only here: they are
            // not looked up as the American word, which may be another word too: storey is no story.)
            String low = t.toLowerCase(Locale.ROOT);
            if (BRITISH_WORDS.containsKey(low) || low.endsWith("s") && BRITISH_WORDS.containsKey(low.substring(0, low.length() - 1))) return true;
        }
        return false;
    }

    /** The British endings and the American ones, for any word. */
    private static final java.util.Map<java.util.regex.Pattern, String> ENDINGS = new java.util.LinkedHashMap<>();
    static {
        ENDINGS.put(java.util.regex.Pattern.compile("is(e|ed|es|ing|er|ers|ation|ations)$"), "iz$1");  // organise, realised, organisation
        ENDINGS.put(java.util.regex.Pattern.compile("ys(e|ed|es|ing)$"), "yz$1");  // analyse
        ENDINGS.put(java.util.regex.Pattern.compile("our(s|ed|ing|ite|ites|ful|able|er|ers|hood|hoods)?$"), "or$1");  // colour, favourite, neighbourhood
        ENDINGS.put(java.util.regex.Pattern.compile("([aeiou])ll(ed|ing|er|ers)$"), "$1l$2");  // travelling, cancelled, traveller
        ENDINGS.put(java.util.regex.Pattern.compile("ogue(s)?$"), "og$1");  // catalogue, dialogue
        ENDINGS.put(java.util.regex.Pattern.compile("amme(s)?$"), "am$1");  // programme
    }

    /** The American spellings a British one may stand for (colour → color, organise → organize). */
    static List<String> american(String low) {
        List<String> out = new ArrayList<>();
        if (low.length() < 4 || low.contains(" ")) return out;
        for (java.util.Map.Entry<java.util.regex.Pattern, String> r : ENDINGS.entrySet()) {
            String us = r.getKey().matcher(low).replaceFirst(r.getValue());
            if (!us.equals(low)) out.add(us);
        }
        // -re and -ence only for the known British words: a general rule took typos (ovre, numbre, sence) for them
        for (String suffix : new String[]{"", "s", "d"}) {
            if (suffix.length() > 0 && !low.endsWith(suffix)) continue;
            String stem = low.substring(0, low.length() - suffix.length());
            if (BRITISH_RE.contains(stem)) {
                String us = stem.replace("manoeu", "maneu");                   // manoeuvre → maneuver
                out.add(us.substring(0, us.length() - 2) + "er" + suffix);
            }
            if (!suffix.equals("d") && BRITISH_ENCE.contains(stem))
                out.add(stem.substring(0, stem.length() - 4) + "ense" + suffix);
        }
        return out;
    }

    /** British spellings and forms that are right as they are (each followed by the American word, for the reader). */
    private static final java.util.Map<String, String> BRITISH_WORDS = new java.util.HashMap<>();

    static {
        String[] pairs = {"grey", "gray", "cheque", "check", "learnt", "learned", "dreamt", "dreamed", "spelt", "spelled",
                "burnt", "burned", "leapt", "leaped", "spilt", "spilled", "spoilt", "spoiled", "smelt", "smelled",
                "amongst", "among", "whilst", "while", "plough", "plow", "kerb", "curb", "tyre", "tire", "storey", "story",
                "pyjamas", "pajamas", "aluminium", "aluminum", "jewellery", "jewelry", "cosy", "cozy", "mould", "mold",
                "moustache", "mustache", "sceptical", "skeptical", "practise", "practice", "draught", "draft",
                "doughnut", "donut", "sulphur", "sulfur", "aeroplane", "airplane", "mum", "mom", "maths", "math",
                "fulfil", "fulfill", "skilful", "skillful", "enrol", "enroll", "woollen", "woolen",
                "marvellous", "marvelous", "counsellor", "counselor", "towards", "toward", "ageing", "aging",
                "judgement", "judgment", "sceptic", "skeptic", "tonne", "ton", "ploughed", "plowed", "practised", "practiced"};
        for (int i = 0; i + 1 < pairs.length; i += 2) BRITISH_WORDS.put(pairs[i], pairs[i + 1]);
    }

    /** The American word of a British one no rule gives (grey → gray), or null. */
    static String americanWord(String low) {
        return BRITISH_WORDS.get(low);
    }

    /** British words in -re whose American spelling ends in -er (centre → center). */
    private static final java.util.Set<String> BRITISH_RE = new java.util.HashSet<>(java.util.Arrays.asList(
            "centre", "epicentre", "theatre", "amphitheatre", "metre", "kilometre", "centimetre", "millimetre",
            "litre", "millilitre", "fibre", "calibre", "sombre", "spectre", "meagre", "lustre", "manoeuvre",
            "sabre", "sceptre", "mitre", "goitre", "louvre", "nitre", "saltpetre", "reconnoitre", "sepulchre",
            "accoutre", "titre"));

    /** British nouns in -ence whose American spelling ends in -ense (licence → license). */
    private static final java.util.Set<String> BRITISH_ENCE = new java.util.HashSet<>(java.util.Arrays.asList(
            "licence", "defence", "offence", "pretence"));

    /** The best suggestion for one word, or null (known, too short, or nothing close). */
    static String best(Words w, String typed) {
        List<String> s = suggest(w, typed, 1);
        return s.isEmpty() ? null : s.get(0);
    }

    /** Up to {@code max} known words close to the typed one, best first; empty when the word is known. */
    static List<String> suggest(Words w, String typed, int max) {
        List<String> out = new ArrayList<>();
        for (Candidate c : candidates(w, typed, max)) out.add(c.word);
        return out;
    }

    static List<Candidate> candidates(Words w, String typed, int max) {
        return candidates(w, typed, max, 3);
    }

    /** Words no correction offers (kumm is komm, not an English vulgarity); typed as they are, they are looked up. */
    private static final java.util.Set<String> RUDE = new java.util.HashSet<>(java.util.Arrays.asList(
            "cum", "cums", "cunt", "fuck", "fucks", "fucked", "fucking", "cock", "cocks", "dick", "dicks", "slut", "sluts",
            "whore", "whores", "porn", "porno", "tits", "fick", "ficken", "fickt", "fotze", "wichse", "wichsen", "hure",
            "huren", "nutte", "nutten"));

    static boolean rude(String word) {
        return word != null && RUDE.contains(word.toLowerCase(Locale.ROOT));
    }

    /** Also for a word the list holds: one listed rare that is no word after all (isch, meant as ich). */
    static List<Candidate> evenIfListed(Words w, String typed, int max) {
        return candidates(w, typed, max, 3, true);
    }

    /** As above; in a sentence two-letter words are corrected too (how ar you). */
    private static List<Candidate> candidates(Words w, String typed, int max, int minLength) {
        return candidates(w, typed, max, minLength, false);
    }

    private static List<Candidate> candidates(Words w, String typed, int max, int minLength, boolean listedToo) {
        List<Candidate> out = new ArrayList<>();
        if (w == null) return out;
        String t = Text.clean(typed);
        if (t.isEmpty() || t.contains(" ")) return out;
        String low = norm(w.lang, t);
        if (low.length() < minLength || !listedToo && known(w, t) || !hasLetters(low)) return out;
        double limit = limit(low.length());
        String key = sound(w.lang, low);
        List<Candidate> all = new ArrayList<>();
        int n = w.size();
        for (int r = 0; r < n; r++) {
            String word = w.word(r);
            // (a Persian word may lose its half-spaces, so there the length is known only then)
            if (w.lang != Lang.FA && Math.abs(word.length() - low.length()) > 3) continue;
            String c = norm(w.lang, word);
            if (Math.abs(c.length() - low.length()) > 3 || c.length() < 2) continue;
            // a cheap first test: the first or the second letter usually is right
            if (c.charAt(0) != low.charAt(0) && (c.length() < 2 || low.length() < 2
                    || c.charAt(1) != low.charAt(1) && c.charAt(0) != low.charAt(1) && c.charAt(1) != low.charAt(0))
                    && !similar(w.lang, c.charAt(0), low.charAt(0))) continue;
            double d = distance(w.lang, low, c, limit);
            if (d > 0.6) {
                double ds = distance(w.lang, key, sound(w.lang, c), limit) + 0.35;   // sounds the same
                d = Math.min(d, ds);
            }
            if (w.lang == Lang.DE && d > 0.6) d = Math.min(d, suffixSwap(low, c, limit));
            if (d > limit) continue;
            // a common word is a likelier meaning: up to 0.5 for the rarest; the first letter is seldom wrong
            // (gemütig is gemütlich more likely than demütig)
            double first = c.charAt(0) != low.charAt(0) && !similar(w.lang, c.charAt(0), low.charAt(0)) ? 0.3 : 0;
            double cost = d + first + 0.1 * Math.log10(r + 10);
            all.add(new Candidate(cased(word, t, w.lang), cost));
        }
        Collections.sort(all, (a, b) -> Double.compare(a.cost, b.cost));
        List<String> seen = new ArrayList<>();
        for (Candidate c : all) {
            String k = c.word.toLowerCase(Locale.ROOT);
            if (seen.contains(k) || k.equals(low) || rude(k)) continue;
            seen.add(k);
            out.add(c);
            if (out.size() >= max) break;
        }
        return out;
    }

    /** German adjective endings learners mix up (gemütig → gemütlich, launich → launisch). */
    private static final String[] DE_SUFFIXES = {"lich", "isch", "ig", "ich"};

    /** The distance when one German adjective ending is taken for another: the stems' distance plus 0.6. */
    private static double suffixSwap(String typed, String word, double limit) {
        double best = limit + 1;
        for (String a : DE_SUFFIXES) {
            if (!typed.endsWith(a) || typed.length() - a.length() < 3) continue;
            for (String b : DE_SUFFIXES) {
                if (a.equals(b) || !word.endsWith(b) || word.length() - b.length() < 3) continue;
                String st = typed.substring(0, typed.length() - a.length()), sw = word.substring(0, word.length() - b.length());
                if (st.charAt(0) != sw.charAt(0)) continue;
                best = Math.min(best, distance(Lang.DE, st, sw, limit) + 0.6);
            }
        }
        return best;
    }

    /**
     * A sentence with each unknown word replaced by its best suggestion ("how ar you todya" →
     * "how are you today"), or null when nothing changed.
     */
    static String phrase(Words w, String typed) {
        if (w == null) return null;
        String t = Text.clean(typed);
        if (!t.contains(" ")) return best(w, t);
        String[] parts = t.split(" ");
        if (parts.length > 12) return null;
        boolean changed = false;
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            String core = p.replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "");
            List<Candidate> c = core.length() >= 2 && !known(w, core) ? candidates(w, core, 1, 2) : null;
            String fix = c == null || c.isEmpty() ? null : c.get(0).word;
            if (b.length() > 0) b.append(' ');
            if (fix != null) {
                b.append(p.replace(core, fix));
                changed = true;
            } else b.append(p);
        }
        return changed ? b.toString() : null;
    }

    /** How many mistakes a word of this length may have. */
    static double limit(int len) {
        if (len <= 2) return 0.6;
        if (len <= 3) return 0.8;
        if (len <= 4) return 1.05;
        if (len <= 6) return 1.75;
        if (len <= 9) return 2.1;
        return 2.7;
    }

    private static boolean hasLetters(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) return true;
        return false;
    }

    /** Lower case; Persian letter forms unified, without half-spaces. */
    static String norm(Lang l, String s) {
        String x = s.toLowerCase(Locale.ROOT);
        if (l == Lang.FA) x = Text.unifyPersian(x).replace(String.valueOf((char) 0x200C), "").replace('آ', 'ا');
        return x;
    }

    /** The word written as it sounds, so that sound-alike spellings meet (fysik/physik, sähr/sehr). */
    static String sound(Lang l, String s) {
        String x = s;
        switch (l) {
            case FA:
                x = x.replaceAll("[صث]", "س").replaceAll("[ذضظ]", "ز").replace('ط', 'ت').replace('ح', 'ه')
                        .replace('غ', 'ق').replace('ع', 'ا').replace("ئ", "ی").replace("ؤ", "و").replace("أ", "ا")
                        // spoken Persian: خونه / خانه, مهربون / مهربان
                        .replace("ون", "ان");
                break;
            case DE:
                // typed without umlauts: schoen, Kuehlschrank
                x = x.replace("ae", "ä").replace("oe", "ö").replace("ue", "ü");
                // as heard: shule (Schule), arbait (Arbeit), doitsch (deutsch)
                if (!x.contains("sch")) x = x.replace("sh", "sch");
                x = x.replace("ai", "ei").replace("oi", "eu");
                x = x.replace("ß", "ss").replace("ph", "f").replace("th", "t").replace("dt", "t").replace("ck", "k")
                        .replace("tz", "z").replace("äu", "eu").replace('ä', 'e').replace('v', 'f').replace('y', 'i')
                        .replace("ie", "i").replace("ah", "a").replace("eh", "e").replace("ih", "i").replace("oh", "o")
                        .replace("uh", "u").replace("qu", "kw");
                break;
            default:
                x = x.replace("ce", "se").replace("ci", "si").replace("ph", "f").replace("ck", "k").replace("gh", "g").replace("wr", "r").replace("kn", "n")
                        .replace('y', 'i').replace("ee", "i").replace("ea", "i").replace("ou", "u").replace("oo", "u")
                        .replace('c', 'k').replace('z', 's');
        }
        // doubled letters sound like one
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < x.length(); i++) if (i == 0 || x.charAt(i) != x.charAt(i - 1)) b.append(x.charAt(i));
        return b.toString();
    }

    /** The suggestion with the case the user typed (a capital first letter stays). */
    private static String cased(String word, String typed, Lang l) {
        if (l == Lang.FA || word.isEmpty()) return word;
        if (Character.isUpperCase(typed.charAt(0)) && Character.isLowerCase(word.charAt(0)))
            return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        return word;
    }

    /**
     * Weighted edit distance (Damerau, adjacent swaps), stopping early once every path costs more than
     * {@code limit}.
     */
    static double distance(Lang l, String a, String b, double limit) {
        int n = a.length(), m = b.length();
        double[] missA = indels(l, a), missB = indels(l, b);
        Costs costs = Costs.OF[l.ordinal()];
        int[] codeB = new int[m];
        for (int j = 0; j < m; j++) codeB[j] = costs.code(b.charAt(j));
        // three rows are enough (the one before the last for two letters swapped): this runs for thousands of words
        double[] before = new double[m + 1], last = new double[m + 1], row = new double[m + 1];
        for (int j = 1; j <= m; j++) last[j] = last[j - 1] + missB[j - 1];
        double left = 0;
        for (int i = 1; i <= n; i++) {
            char x = a.charAt(i - 1);
            int cx = costs.code(x);
            left += missA[i - 1];
            row[0] = left;
            double rowMin = Double.MAX_VALUE;
            for (int j = 1; j <= m; j++) {
                char y = b.charAt(j - 1);
                double v = Math.min(last[j] + missA[i - 1], row[j - 1] + missB[j - 1]);
                v = Math.min(v, last[j - 1] + (cx < 0 || codeB[j - 1] < 0 ? sub(l, x, y) : costs.sub[cx][codeB[j - 1]]));
                if (i > 1 && j > 1 && x == b.charAt(j - 2) && a.charAt(i - 2) == y && x != y)
                    v = Math.min(v, before[j - 2] + 0.5);
                row[j] = v;
                rowMin = Math.min(rowMin, v);
            }
            if (rowMin > limit) return limit + 1;
            double[] free = before;
            before = last;
            last = row;
            row = free;
        }
        return last[m];
    }

    private static double[] indels(Lang l, String s) {
        double[] d = new double[s.length()];
        for (int i = 0; i < d.length; i++) d[i] = indel(l, s, i);
        return d;
    }

    /** {@link #sub} of all pairs of a language's letters, worked out once. */
    private static final class Costs {
        private static final String LATIN = "abcdefghijklmnopqrstuvwxyzäöüß", PERSIAN = "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهیئآأؤ";
        private static final Costs[] OF = {new Costs(Lang.values()[0]), new Costs(Lang.values()[1]), new Costs(Lang.values()[2])};
        /** By {@link #code} of the two letters. */
        final double[][] sub;
        private final int first;
        private final int[] codes;

        private Costs(Lang l) {
            String letters = l == Lang.FA ? PERSIAN : LATIN;
            first = l == Lang.FA ? 0x600 : 0;
            codes = new int[0x100];
            java.util.Arrays.fill(codes, -1);
            for (int i = 0; i < letters.length(); i++) codes[letters.charAt(i) - first] = i;
            sub = new double[letters.length()][letters.length()];
            for (int i = 0; i < sub.length; i++) for (int j = 0; j < sub.length; j++) sub[i][j] = Spelling.sub(l, letters.charAt(i), letters.charAt(j));
        }

        /** A letter's place in {@link #sub}, -1 for one that is not in it. */
        int code(char c) {
            int i = c - first;
            return i >= 0 && i < codes.length ? codes[i] : -1;
        }
    }

    /** A letter missing or extra: cheap when it doubles its neighbour or is a vowel left out. */
    static double indel(Lang l, String s, int i) {
        char c = s.charAt(i);
        if (i > 0 && s.charAt(i - 1) == c || i + 1 < s.length() && s.charAt(i + 1) == c) return 0.4;
        if (l == Lang.FA) return "اوی".indexOf(c) >= 0 ? 0.5 : 1;
        if (l == Lang.DE && c == 'h' && i > 0 && "aeiouäöü".indexOf(s.charAt(i - 1)) >= 0) return 0.5;
        // English: a silent h (which, whether) or a silent e at the end (hous → house)
        if (l == Lang.EN && c == 'h' && i > 0 && "cstwgp".indexOf(s.charAt(i - 1)) >= 0) return 0.5;
        if (l == Lang.EN && c == 'e' && i == s.length() - 1) return 0.5;
        // German: a final t is often not heard (nich, is, jetz)
        if (l == Lang.DE && c == 't' && i == s.length() - 1) return 0.7;
        return "aeiou".indexOf(c) >= 0 ? 0.8 : 1;
    }

    static double sub(Lang l, char x, char y) {
        if (x == y) return 0;
        if (similar(l, x, y)) return 0.3;
        // soft and hard consonants, which German learners mix up (dange / danke)
        if (l == Lang.DE && ("dt".indexOf(x) >= 0 && "dt".indexOf(y) >= 0 || "bp".indexOf(x) >= 0 && "bp".indexOf(y) >= 0
                || "gk".indexOf(x) >= 0 && "gk".indexOf(y) >= 0)) return 0.5;
        if (neighbours(l, x, y)) return 0.6;
        if (l != Lang.FA && "aeiouäöüy".indexOf(x) >= 0 && "aeiouäöüy".indexOf(y) >= 0) return 0.7;
        return 1;
    }

    private static final String[] SAME_FA = {"سصث", "زذضظ", "تط", "هح", "قغ", "اعأآ", "یئ", "وؤ", "جچحخ", "کگ", "بپ", "رز"};
    private static final String[] SAME_DE = {"aä", "oö", "uü", "sß", "fv", "vw", "iy", "eä", "kc", "zc"};
    private static final String[] SAME_EN = {"kc", "sz", "iy", "fv"};

    /** Letters people mix up because they sound (or look) the same. */
    static boolean similar(Lang l, char x, char y) {
        for (String g : l == Lang.FA ? SAME_FA : l == Lang.DE ? SAME_DE : SAME_EN)
            if (g.indexOf(x) >= 0 && g.indexOf(y) >= 0) return true;
        return false;
    }

    private static final String[] QWERTY = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] QWERTZ = {"qwertzuiopü", "asdfghjklöä", "yxcvbnm"};
    private static final String[] PERSIAN_KEYS = {"ضصثقفغعهخحجچ", "شسیبلاتنمکگ", "ظطزرذدپو"};

    /** Keys next to each other on the keyboard the language is usually typed on. */
    static boolean neighbours(Lang l, char x, char y) {
        String[] rows = l == Lang.FA ? PERSIAN_KEYS : l == Lang.DE ? QWERTZ : QWERTY;
        int[] p = pos(rows, x), q = pos(rows, y);
        if (p == null || q == null) return false;
        int dr = Math.abs(p[0] - q[0]);
        // the rows are shifted by about half a key
        int dc = q[1] - p[1] + (q[0] > p[0] ? 0 : 0);
        return dr == 0 && Math.abs(dc) == 1 || dr == 1 && (q[0] > p[0] ? dc == 0 || dc == -1 : dc == 0 || dc == 1);
    }

    private static int[] pos(String[] rows, char c) {
        for (int r = 0; r < rows.length; r++) {
            int i = rows[r].indexOf(c);
            if (i >= 0) return new int[]{r, i};
        }
        return null;
    }
}
