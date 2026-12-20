package io.github.samaliyan.trilingo;

/**
 * What the word of the day's card remembers beyond today's word: yesterday's word (for "Yesterday: X —
 * remember it?") and whether today's meaning was already shown (the meaning is hidden until the learner has
 * guessed). Records as {@link WordOfDay#dayRecord} writes them ("day\tlang\tlevel\tword"). Pure Java.
 */
final class DayMemory {
    private DayMemory() {
    }

    /** The day of a word-of-the-day record, or -1. */
    static long day(String record) {
        if (record == null || record.isEmpty()) return -1;
        String[] f = record.split("\t", -1);
        if (f.length != 4 || f[3].isEmpty()) return -1;
        try {
            return Long.parseLong(f[0]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * When today's record {@code next} replaces {@code old}: the record to keep as yesterday's ({@code old} when
     * it is of the day before {@code next}'s), else null (the one kept stays as it is).
     */
    static String previous(String old, String next) {
        long a = day(old), b = day(next);
        return a >= 0 && b >= 0 && a == b - 1 ? old : null;
    }

    /** Yesterday's word in {@code lang} from the kept record, when it is of the day before {@code today}; else null. */
    static String yesterday(String record, long today, Lang lang) {
        if (day(record) != today - 1 || lang == null) return null;
        String[] f = record.split("\t", -1);
        return lang.code.equals(f[1]) ? f[3] : null;
    }

    /** The mark kept once today's meaning was shown: the card's key ("day|lang|word"). */
    static boolean shown(String kept, String cardKey) {
        return kept != null && !kept.isEmpty() && kept.equals(cardKey);
    }
}
