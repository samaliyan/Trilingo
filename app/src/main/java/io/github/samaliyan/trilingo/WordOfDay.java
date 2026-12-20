package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * One word a day in the language being learned, of the learner's level: the same all day, another tomorrow,
 * never a word already saved. Pure Java.
 */
final class WordOfDay {
    private WordOfDay() {
    }

    /**
     * The word for {@code day} (days since 1970) from {@code words} (one level's list, in a fixed order),
     * skipping words for which {@code skip} is true; null when there are none.
     */
    static String pick(List<String> words, long day, Predicate<String> skip) {
        if (words == null || words.isEmpty()) return null;
        int n = words.size();
        // day after day a jump of about 0.618 of the list (a number with no factor in common with its length):
        // no word comes back before every other has had its day, and the next day's word is far away in the alphabet
        long jump = coprime(Math.round(n * 0.6180339887), n);
        long start = Math.floorMod(day * jump + 13, n);
        long step = coprime(Math.round(n * 0.3819660113), n);  // the words tried after a skipped one, spread too
        for (int i = 0; i < n; i++) {
            String w = words.get((int) Math.floorMod(start + i * step, (long) n));
            if (w == null || w.trim().isEmpty() || w.contains(" ") && w.split(" ").length > 3) continue;
            if (skip == null || !skip.test(w)) return w;
        }
        return null;
    }

    /** The first number from {@code a} on with no factor in common with {@code n}. */
    static long coprime(long a, long n) {
        if (n <= 1) return 1;
        for (long x = Math.max(1, a); ; x++) if (gcd(x, n) == 1) return x;
    }

    private static long gcd(long a, long b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    /**
     * Today's word for the learner: from their language's level lists ({@code Lexicon.levels}) and level
     * ({@code level} "A2"), keeping the words {@code dict} has as words of their own.
     */
    static String today(Levels lv, Dict dict, String level, long now, Predicate<String> skip) {
        if (lv == null) return null;
        return pick(words(lv, dict, level), Progress.day(now), skip);
    }

    /** The last list made: the home page asks each time it is shown, the list is made once. */
    private static Object[] cache;

    /** The words of a level that may be the word of the day (no inflected forms, no small function words, nothing vulgar). */
    static synchronized List<String> words(Levels lv, Dict dict, String level) {
        Object[] c = cache;
        if (c != null && c[0] == lv && c[1] == dict && level.equals(c[2])) {
            @SuppressWarnings("unchecked") List<String> l = (List<String>) c[3];
            return l;
        }
        List<String> words = lv.words(level);
        String lvl = level;
        if (words.isEmpty()) {
            words = lv.words("A2");
            lvl = "A2";
        }
        String used = lvl;
        if (dict != null) words.removeIf(w -> !dict.dailyWord(w) || formOfEasier(lv, w, dict.lang, used));
        cache = new Object[]{lv, dict, level, words};
        return words;
    }

    /**
     * Whether a word is a form of a verb the learner meets at this level or before (said of say, won of win,
     * gestorben of sterben): that verb has its own day. A form whose verb is harder (bekannt of bekennen) is a
     * word to learn on its own.
     */
    static boolean formOfEasier(Levels lv, String w, Lang lang, String level) {
        String base = lang == Lang.EN ? EnglishVerbs.knownLemma(w) : lang == Lang.DE ? GermanVerbs.knownLemma(w) : null;
        if (base == null || base.equalsIgnoreCase(w)) return false;
        String bl = lv.get(base);
        return bl != null && bl.compareTo(level) <= 0;
    }

    // ------------------------------------------------------------------ the day's word, kept

    /**
     * Today's word as kept on the phone: "day\tlang\tlevel\tword", so it stays the same all day, also when it
     * is saved from its card (a saved word is otherwise skipped) or the app is started again.
     */
    static String dayRecord(long day, Lang lang, String level, String word) {
        if (lang == null || level == null || word == null || word.isEmpty()
                || (level + word).matches("(?s).*[\\t\\n\\r].*")) return "";
        return day + "\t" + lang.code + "\t" + level + "\t" + word;
    }

    /**
     * Today's word for the home page and the reminder alike: the one kept for today ({@code record}), else
     * picked anew ({@link #today}, skipping the words {@code saved} says are saved). Returns {word, record to
     * keep} (the record null when nothing new is to be kept), or null when there is no word.
     */
    static String[] forToday(String record, Levels lv, Dict dict, Lang lang, String level, long now, Predicate<String> saved) {
        long day = Progress.day(now);
        String kept = dayWord(record, day, lang, level);
        if (kept != null) return new String[]{kept, null};
        String w = today(lv, dict, level, now, saved);
        return w == null ? null : new String[]{w, dayRecord(day, lang, level, w)};
    }

    /** The kept word when it is today's, for this language and level; null otherwise. */
    static String dayWord(String record, long day, Lang lang, String level) {
        if (record == null || record.isEmpty() || lang == null || level == null) return null;
        String[] f = record.split("\t", -1);
        if (f.length != 4 || f[3].isEmpty()) return null;
        try {
            if (Long.parseLong(f[0]) != day) return null;
        } catch (NumberFormatException e) {
            return null;
        }
        return lang.code.equals(f[1]) && level.equals(f[2]) ? f[3] : null;
    }

    // ------------------------------------------------------------------ the day's picture

    /**
     * The day's picture as kept on the phone: "day\tlang\tword\turl\tsource", so the card does not look for it
     * again each time it is shown. Fields with a tab or a line break are not kept.
     */
    static String pictureRecord(long day, Lang lang, String word, String url, String source) {
        String src = source == null ? "" : source;
        if (lang == null || word == null || url == null || word.isEmpty() || !url.startsWith("https://") && !url.equals(NONE)
                || (word + url + src).matches("(?s).*[\t\n\r].*")) return "";
        return day + "\t" + lang.code + "\t" + word + "\t" + url + "\t" + src;
    }

    /** {url, source} of the kept picture ({@link #NONE} as url: none was found) when it is today's, of this word in this language; null otherwise. */
    static String[] picture(String record, long day, Lang lang, String word) {
        if (record == null || record.isEmpty() || lang == null || word == null) return null;
        String[] f = record.split("\t", -1);
        if (f.length != 5) return null;
        try {
            if (Long.parseLong(f[0]) != day) return null;
        } catch (NumberFormatException e) {
            return null;
        }
        if (!lang.code.equals(f[1]) || !word.equals(f[2]) || !f[3].startsWith("https://") && !f[3].equals(NONE)) return null;
        return new String[]{f[3], f[4]};
    }

    /** "none" kept for today's word: no picture fits it; the card shows none and nothing is looked for again today. */
    static final String NONE = "none";

    // ------------------------------------------------------------------ the day's example

    /** Words an example sentence has: long enough to show the word in use, short enough to read at a glance. */
    static final int EXAMPLE_MIN = 4, EXAMPLE_MAX = 12;

    /**
     * An example sentence for {@code word} from the app's own sentences ({@code sources}, the best kind first:
     * the situation phrases, the conversations, the stories): one with the word as it stands (a lower-case word
     * also at a sentence's start: "Manchmal …"; a German noun only with its capital), of
     * {@link #EXAMPLE_MIN}–{@link #EXAMPLE_MAX} words and with a translation. Of a source, the one nearest to
     * seven words, the first of those; a later source only when an earlier has none. Null when none has one.
     */
    static Stories.Line example(String word, List<List<Stories.Line>> sources) {
        return example(java.util.Collections.singletonList(word), sources);
    }

    /**
     * As above, for any of {@code forms}: the word first, then its other forms (ging, gegangen; die Berge), a
     * sentence with the word itself first when two are as good.
     */
    static Stories.Line example(List<String> forms, List<List<Stories.Line>> sources) {
        if (forms == null || forms.isEmpty() || forms.get(0) == null || forms.get(0).trim().isEmpty() || sources == null) return null;
        String word = forms.get(0);
        for (List<Stories.Line> lines : sources) {
            if (lines == null) continue;
            Stories.Line best = null;
            int bestScore = Integer.MAX_VALUE;
            for (Stories.Line l : lines) {
                if (l == null || l.fa.isEmpty() && l.other.isEmpty()) continue;
                int n = Stories.words(l.text).size();
                if (n < EXAMPLE_MIN || n > EXAMPLE_MAX) continue;
                int score;
                if (place(l.text, word) != null) score = 2 * Math.abs(n - 7);
                else if (place(l.text, forms) != null) score = 2 * Math.abs(n - 7) + 1;
                else continue;
                if (score < bestScore) {
                    best = l;
                    bestScore = score;
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    /** Where the first of {@code forms} that is in {@code sentence} stands there ({@link #place(String, String)}), or null. */
    static int[] place(String sentence, List<String> forms) {
        if (forms == null) return null;
        for (String f : forms) {
            int[] at = place(sentence, f);
            if (at != null) return at;
        }
        return null;
    }

    /** A word of a sentence, as {@link Stories#words} reads them. */
    private static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /** Words before a name: a noun after one is someone's name (Dr. Berg). */
    private static final java.util.Set<String> TITLES = new java.util.HashSet<>(java.util.Arrays.asList(
            "Dr", "Herr", "Herrn", "Frau", "Prof", "Mr", "Mrs", "Ms", "Miss", "Doctor"));

    /** Words that only help to make a tense (bin gegangen, has gone, will go): the form is the other word. */
    private static final java.util.Set<String> HELPERS = new java.util.HashSet<>(java.util.Arrays.asList(
            "bin", "bist", "ist", "sind", "seid", "habe", "hast", "hat", "haben", "habt", "werde", "wirst", "wird",
            "werden", "werdet", "am", "are", "is", "have", "has", "will"));

    /**
     * The forms of a verb to find in a sentence, from its table: each form of one word (geht, ging, went), and
     * of a form made with a helping verb the other word (gegangen, gone, going). A form of two words that are
     * both the verb's (stehe auf) is left out: "stehe" alone is another verb, and so are a reflexive verb's
     * (freue mich), which then has none. The infinitive is not among them. A form may also be another word
     * (weiß of wissen is also the colour): an example is a help to read, not a proof of the meaning.
     */
    static List<String> verbForms(Conjugation c) {
        List<String> out = new ArrayList<>();
        if (c == null) return out;
        for (Conjugation.Tense t : c.tenses) {
            for (String f : t.forms) {
                if (f == null) continue;
                String[] w = f.trim().split("\\s+");
                String form = w.length == 1 ? w[0] : w.length == 2 && HELPERS.contains(w[0].toLowerCase(java.util.Locale.ROOT)) ? w[1] : null;
                if (form != null && !form.isEmpty() && !form.equals(c.verb) && !out.contains(form)) out.add(form);
            }
        }
        return out;
    }

    /**
     * Where {@code word} (one word or several) stands in {@code sentence} as whole words: {start, end} of its
     * first place, or null. A word written with a capital (a German noun: "Berg") is found only so; one in
     * small letters also with a capital where a sentence starts ("Manchmal …", "… gut. Manchmal …").
     */
    static int[] place(String sentence, String word) {
        if (sentence == null || word == null) return null;
        String w = word.trim();
        if (w.isEmpty()) return null;
        List<int[]> at = new ArrayList<>();                 // each word of the sentence: {start, end}
        java.util.regex.Matcher m = WORD.matcher(sentence);
        while (m.find()) at.add(new int[]{m.start(), m.end()});
        List<String> want = Stories.words(w);
        if (want.isEmpty()) return null;
        boolean exact = Character.isUpperCase(want.get(0).codePointAt(0));
        for (int i = 0; i + want.size() <= at.size(); i++) {
            boolean all = true;
            for (int k = 0; k < want.size() && all; k++) {
                String got = sentence.substring(at.get(i + k)[0], at.get(i + k)[1]);
                String x = want.get(k);
                // a word in small letters with a capital only where a sentence starts: essen is not "Essen"
                // (the food) in the middle of a sentence
                all = got.equals(x) || !exact && got.equalsIgnoreCase(x) && (k > 0 || startsSentence(sentence, at.get(i)[0]));
            }
            // a name, not the word: Dr. Berg, Frau Koch, Mr Black
            if (all && exact && i > 0 && TITLES.contains(sentence.substring(at.get(i - 1)[0], at.get(i - 1)[1]))) all = false;
            if (all) return new int[]{at.get(i)[0], at.get(i + want.size() - 1)[1]};
        }
        return null;
    }

    /** Whether the word at {@code at} starts a sentence: nothing but quotes or spaces before it since the last . ! or ? */
    private static boolean startsSentence(String sentence, int at) {
        for (int i = at - 1; i >= 0; i--) {
            char c = sentence.charAt(i);
            if (Character.isWhitespace(c) || "„“\"«»‚‘'(–-".indexOf(c) >= 0) continue;
            // not after a colon (a capital there is mostly a noun: "Er sagt: Essen ist fertig") nor after a
            // number's dot ("am 3. Morgen")
            return ".!?".indexOf(c) >= 0 && !(c == '.' && i > 0 && Character.isDigit(sentence.charAt(i - 1)));
        }
        return true;
    }

    /** The word's kind as its dictionary entry gives it first ("noun", "verb", "adverb"), in small letters; "" when unknown. */
    static String kind(Lookup l) {
        return l == null || l.results.isEmpty() || l.results.get(0).senses.isEmpty() ? ""
                : l.results.get(0).senses.get(0).pos.toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Whether a word of this kind ({@link #kind}) gets a picture: a thing, an action or a quality, and a drawing
     * of an adverb (manchmal: boxes, some ticked); a pronoun's or a conjunction's photo is of its letters on a sign.
     */
    static boolean picturable(String kind) {
        return kind.startsWith("noun") || kind.startsWith("verb") || kind.startsWith("adj")
                || kind.equals("adverb") || kind.endsWith(" adverb");
    }

    /** A regular English plural (city → cities, box → boxes, dog → dogs); an irregular one is not found. */
    static String englishPlural(String w) {
        if (w.length() > 1 && w.endsWith("y") && "aeiou".indexOf(w.charAt(w.length() - 2)) < 0) return w.substring(0, w.length() - 1) + "ies";
        if (w.endsWith("s") || w.endsWith("x") || w.endsWith("z") || w.endsWith("ch") || w.endsWith("sh")) return w + "es";
        return w + "s";
    }
}
