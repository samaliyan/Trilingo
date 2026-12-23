package io.github.samaliyan.trilingo;

/**
 * Where the bubble ({@link BubbleService}) rests: at the left or right side, at a part of the height. Kept so, not
 * in pixels, it is at the same side, as high as before, after the phone is turned or unfolded. Pure Java.
 */
final class BubblePlace {
    private BubblePlace() {
    }

    /** Whether a bubble of {@code size} at {@code x} is nearer to the right side. */
    static boolean right(int x, int screenW, int size) {
        return x + size / 2 >= screenW / 2;
    }

    /** The same for a place kept by a version before 2.09: in pixels of the screen upright, whichever way the phone is held now. */
    static boolean rightBefore(int x, int screenW, int screenH, int size) {
        return right(x, Math.min(screenW, screenH), size);
    }

    static int x(boolean right, int screenW, int size, int margin) {
        return right ? Math.max(0, screenW - size - margin) : margin;
    }

    /** The part of the free height above the bubble: 0 at the top, 1 at the bottom ({@code top}, {@code bottom}: kept free). */
    static float part(int y, int screenH, int size, int top, int bottom) {
        int room = screenH - size - top - bottom;
        return room <= 0 ? 0 : Math.max(0, Math.min(1, (y - top) / (float) room));
    }

    static int y(float part, int screenH, int size, int top, int bottom) {
        int room = Math.max(0, screenH - size - top - bottom);
        return top + Math.round(Math.max(0, Math.min(1, part)) * room);
    }
}
