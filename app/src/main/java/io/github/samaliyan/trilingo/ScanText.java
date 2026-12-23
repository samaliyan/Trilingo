package io.github.samaliyan.trilingo;

import java.util.List;

/**
 * The words read from a photo, with their place: which one a tap means. Pure Java, so it is tested without a phone.
 */
final class ScanText {
    private ScanText() {
    }

    static final class Item {
        /** The word without the signs at its ends ("" for a number), and as it was read ("Haus,"). */
        final String text, raw;
        final int left, top, right, bottom;
        /** The number of its line in the page. */
        int line;
        /** A word divided at the line's end ("Bear-" "beitung"): its other half, and the whole word. */
        Item other;
        String whole;
        /** The language it is looked up in, and whether it is above the learner's level (known once the page is read). */
        Lang lang;
        boolean above;

        Item(String raw, int left, int top, int right, int bottom) {
            this.raw = raw;
            text = ScanSentence.token(raw);
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        /** The word to look up. */
        String word() {
            return other == null ? text : whole;
        }
    }

    /** The word nearest to a tap (inside it, or within {@code reach}), or null. */
    static Item at(List<Item> words, float x, float y, float reach) {
        Item best = null;
        float bestD = Float.MAX_VALUE;
        for (Item w : words) {
            // to its edge, not its middle: a tap just above the end of a long word means that word
            float dx = Math.max(0, Math.max(w.left - x, x - w.right)), dy = Math.max(0, Math.max(w.top - y, y - w.bottom));
            float d = dx * dx + dy * dy;
            if (d < bestD) {
                bestD = d;
                best = w;
            }
        }
        return best != null && bestD <= reach * reach ? best : null;
    }

    /** Whether a word is above the learner's level ("B2" word for an "A2" learner); unknown words are not. */
    static boolean aboveLevel(String wordLevel, String myLevel) {
        return wordLevel != null && myLevel != null && wordLevel.compareTo(myLevel) > 0;
    }

    /** How long a photo may be on its way to a scan screen that Android closed while the camera was open. */
    static final long PHOTO_WAITS_MS = 15 * 60_000L;

    /**
     * True for a camera photo nobody needs any more: no scan screen is open, and it was written ({@code written}) so long
     * ago that none waits for it (or in the future: the phone's clock was changed).
     */
    static boolean photoLeft(long written, long now, boolean scanOpen) {
        return !scanOpen && (now - written > PHOTO_WAITS_MS || written - now > PHOTO_WAITS_MS);
    }

    /**
     * True when a closed scan screen may delete the camera photo: no scan screen opened the camera after this
     * one did ({@code latestCameraAt}: when any last did; 0: never), so the file is not a new photo another
     * screen is waiting for.
     */
    static boolean scanPhotoMayGo(long latestCameraAt, long myCameraAt) {
        return latestCameraAt == 0 || latestCameraAt <= myCameraAt;
    }
}
