package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * How large a picture is read, and in which pieces: a photo in one go, a long screenshot (1080 x 12000) in strips
 * that overlap, each about as high as a phone's screen. Its letters stay as large as they were (made small enough to
 * fit as a whole they are 5 px high, and nothing is found), and only one strip at a time is in memory. Pure Java, so
 * it is tested without a phone.
 */
final class ScanPlan {
    /** The recogniser needs letters of about 16 px: the picture is not halved below these sides (short, long). */
    static final int SHORT = 1000, LONG = 1500;
    /** The most a picture read in one go may have: pixels (4 bytes each), and the longest side a phone draws as one. */
    static final int WHOLE = 9_000_000, WHOLE_LOW = 5_000_000, LONGEST = 4000;
    /** The most strips read (about 44,000 px of a 1080 px wide picture). */
    static final int STRIPS = 20;
    /** The memory for the picture on the screen of a long screenshot, in bytes. */
    static final int SHOWN = 28 << 20, SHOWN_LOW = 14 << 20;

    /** The picture is read at 1/{@code sample} of its size ... */
    final int sample;
    /** ... which is {@code w} x {@code h}, upright (of a picture too long only the part that is read). */
    final int w, h;
    /** The strips to read, from the top: {top, bottom}. */
    final List<int[]> strips;
    /** The picture goes on below what is read. */
    final boolean more;

    private ScanPlan(int sample, int w, int h, List<int[]> strips, boolean more) {
        this.sample = sample;
        this.w = w;
        this.h = h;
        this.strips = strips;
        this.more = more;
    }

    /** The plan for a picture of {@code w} x {@code h} once it is upright; {@code low}: a phone with little memory. */
    static ScanPlan of(int w, int h, boolean low) {
        int s = 1;
        while (Math.min(w, h) / (s * 2) >= SHORT && Math.max(w, h) / (s * 2) >= LONG) s *= 2;
        if (!tall(w / s, h / s))
            while ((long) (w / s) * (h / s) > (low ? WHOLE_LOW : WHOLE) || Math.max(w, h) / s > LONGEST) s *= 2;
        return at(w, h, s);
    }

    /** The plan for a long picture that can only be opened as a whole (some formats): as large as memory allows. */
    static ScanPlan whole(int w, int h, boolean low) {
        int s = of(w, h, low).sample;
        while ((long) (w / s) * (h / s) > (low ? WHOLE_LOW : WHOLE)) s *= 2;
        return at(w, h, s);
    }

    private static ScanPlan at(int fullW, int fullH, int s) {
        int w = Math.max(1, fullW / s), h = Math.max(1, fullH / s);
        List<int[]> out = new ArrayList<>();
        if (!tall(w, h)) {
            out.add(new int[]{0, h});
            return new ScanPlan(s, w, h, out, false);
        }
        int high = Math.max(1600, Math.min(2800, Math.round(w * 2.2f))), over = overlap(w), step = high - over;
        int n = (h - over + step - 1) / step;
        boolean more = n > STRIPS;
        if (more) {
            n = STRIPS;
            h = high + (n - 1) * step;
        }
        // all of one height (the last one is no narrow rest), and no higher than needed: nothing is read twice for nothing
        high = Math.min(high, (h + (n - 1) * over + n - 1) / n);
        for (int i = 0; i < n; i++) {
            int top = n == 1 ? 0 : (int) ((long) (h - high) * i / (n - 1));
            out.add(new int[]{top, Math.min(h, top + high)});
        }
        return new ScanPlan(s, w, h, out, more);
    }

    /** A picture read in strips: far longer than a phone's screen (or a tablet's: 1800 x 4600). */
    static boolean tall(int w, int h) {
        return h > 3200 && h > w * 2.6f || h > LONGEST && h > w;
    }

    /** How much two strips have in common: higher than any line of text, so each line is whole in one of them. */
    static int overlap(int w) {
        return Math.max(160, w / 5);
    }

    /** Where the piece on the screen that comes from strip {@code i} begins and ends: in the middle of the overlaps. */
    int[] piece(int i) {
        int top = i == 0 ? 0 : (strips.get(i)[0] + strips.get(i - 1)[1]) / 2;
        int bottom = i == strips.size() - 1 ? h : (strips.get(i + 1)[0] + strips.get(i)[1]) / 2;
        return new int[]{top, bottom};
    }

    /**
     * How a long picture of {@code w} x {@code h} is kept for the screen, {@code screen} px wide: {its width, bytes
     * for a pixel (4, or 2 with fewer colours)}, so that it takes no more than {@link #SHOWN}.
     */
    static int[] shown(int w, int h, int screen, boolean low) {
        long most = low ? SHOWN_LOW : SHOWN;
        int sw = Math.max(1, Math.min(w, screen));
        long pixels = (long) sw * h * sw / w;
        if (pixels * 4 <= most) return new int[]{sw, 4};
        if (pixels * 2 > most) sw = Math.max(1, (int) (sw * Math.sqrt(most / (pixels * 2.0))));
        return new int[]{sw, 2};
    }

    /**
     * Where a part {left, top, right, bottom} of the upright picture ({@code w} x {@code h}) lies in the file, whose
     * picture is turned by {@code degrees} to the right to stand upright.
     */
    static int[] inFile(int[] r, int w, int h, int degrees) {
        switch ((degrees % 360 + 360) % 360) {
            case 90: return new int[]{r[1], w - r[2], r[3], w - r[0]};
            case 180: return new int[]{w - r[2], h - r[3], w - r[0], h - r[1]};
            case 270: return new int[]{h - r[3], r[0], h - r[1], r[2]};
            default: return r;
        }
    }
}
