package io.github.samaliyan.trilingo;

/**
 * The colours of the word-of-the-day card: one strong colour of the style (a soft run from one shade to another) with
 * white text, so the card stands apart from the other cards also on a day without a picture. Pure Java: the test
 * measures that every text on it can be read (4.5:1).
 */
final class DayColors {
    /** Second-rank text (white, a little see-through), the quiet pills and chips, the example's box. */
    static final int TEXT = 0xFFFFFFFF, SUB = 0xF0FFFFFF, SOFT = 0x1FFFFFFF, INSET = 0x330A143C;
    /** The sun of its header. */
    static final int SUN = 0xFFFFD978;
    /** How much of the card's colour lies over a photo where the text column ends. */
    static final int OVER_PHOTO = 0xE0;

    private DayColors() {
    }

    /** The card's colour at its start and its end; {@code style} as in Store (0 classic, 1 notebook, 2 three colours). */
    static int[] of(int style, boolean dark) {
        switch (style) {
            case 1: return dark ? new int[]{0xFF24315F, 0xFF303F78} : new int[]{0xFF172554, 0xFF2A3C80};
            case 2: return dark ? new int[]{0xFF303030, 0xFF3D3D3D} : new int[]{0xFF111111, 0xFF2F2F2F};
            default: return dark ? new int[]{0xFF1E3A8A, 0xFF2447A8} : new int[]{0xFF1D49C6, 0xFF2458E0};
        }
    }
}
