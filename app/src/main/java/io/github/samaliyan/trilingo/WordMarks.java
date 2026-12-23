package io.github.samaliyan.trilingo;

/**
 * How new and learning words are marked in a text ({@link TextMarks}): a line for a new word, dots for one being learned, in a
 * colour that is seen and yet quiet. Pure Java.
 */
final class WordMarks {
    /** What a mark needs against its ground (WCAG: 3:1 for what is no text), and a little more for thin lines. */
    static final double SEEN = 3.2;

    private WordMarks() { }

    /** The contrast of two colours (WCAG), 1 to 21. */
    static double contrast(int a, int b) {
        double x = light(a) + 0.05, y = light(b) + 0.05;
        return Math.max(x, y) / Math.min(x, y);
    }

    private static double light(int c) {
        return 0.2126 * linear(c >> 16 & 255) + 0.7152 * linear(c >> 8 & 255) + 0.0722 * linear(c & 255);
    }

    private static double linear(int v) {
        double x = v / 255.0;
        return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
    }

    /** The palest {@code colour}, mixed into the first ground, that is still {@link #SEEN} on every one of them. */
    static int quiet(int colour, int... grounds) {
        for (int part = 30; part < 100; part += 2) {
            int c = mix(colour, grounds[0], part);
            boolean seen = true;
            for (int g : grounds) seen &= contrast(c, g) >= SEEN;
            if (seen) return c;
        }
        return colour | 0xFF000000;
    }

    /** {@code part} percent of {@code a}, the rest {@code b}. */
    private static int mix(int a, int b, int part) {
        int c = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) c = c << 8 | ((a >> shift & 255) * part + (b >> shift & 255) * (100 - part)) / 100;
        return c;
    }

    /**
     * A dotted line from {@code left} to {@code right}: the start and end of each dot, one after the other. It begins and ends
     * with a whole dot, and has two at least, so that a short word's is not taken for a line.
     */
    static float[] dots(float left, float right, float dot, float gap) {
        float room = right - left;
        int n = Math.max(2, (int) ((room + gap) / (dot + gap)));
        float step = (room - dot) / (n - 1);
        float[] out = new float[2 * n];
        for (int i = 0; i < n; i++) {
            out[2 * i] = left + i * step;
            out[2 * i + 1] = out[2 * i] + dot;
        }
        return out;
    }
}
