package io.github.samaliyan.trilingo;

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
}
