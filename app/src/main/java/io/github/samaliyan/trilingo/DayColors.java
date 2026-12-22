package io.github.samaliyan.trilingo;

/**
 * The colours of the word-of-the-day card: one strong colour of the style (a soft run from one shade to another), so
 * the card stands apart from the other cards also on a day without a picture; on it the word and its sentence white,
 * each meaning in its language's colour, the rest pale. Pure Java: the test measures that every text on it can be
 * read (4.5:1).
 */
final class DayColors {
    /** The word and its sentence; second-rank text (white, a little see-through); the quiet pills. */
    static final int TEXT = 0xFFFFFFFF, SUB = 0xD0FFFFFF, SOFT = 0x1FFFFFFF;
    /** One colour for each language of the meanings, on the card nothing else has it. */
    static final int EN = 0xFFFFE08A, DE = 0xFFFFCFA0, FA = 0xFF62EFFF;
    /** The thin line above the example. */
    static final int LINE = 0x47FFFFFF;
    /** The sun of its header. */
    static final int SUN = 0xFFFFD978;
    /** How much of a photo is left where the text column ends. */
    static final int PHOTO_LEFT = 0x10;

    private DayColors() {
    }

    /** An article in the app's colours (der blue, die red, das green), light enough for the card. */
    static int article(String a) {
        switch (a) {
            case "der": return 0xFFBFD8FF;
            case "die": return 0xFFFFC4CE;
            default: return 0xFF9BE870;
        }
    }

    /** The card's colour at its start and its end; {@code style} as in Store (0 classic, 1 notebook, 2 three colours). */
    static int[] of(int style, boolean dark) {
        switch (style) {
            case 1: return dark ? new int[]{0xFF24315F, 0xFF303F78} : new int[]{0xFF172554, 0xFF2A3C80};
            case 2: return dark ? new int[]{0xFF303030, 0xFF3D3D3D} : new int[]{0xFF111111, 0xFF2F2F2F};
            default: return dark ? new int[]{0xFF1E3A8A, 0xFF2447A8} : new int[]{0xFF1A3E9E, 0xFF2150C8};
        }
    }
}
