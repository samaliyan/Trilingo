package io.github.samaliyan.trilingo;

/**
 * Whether a page shown (a story, a conversation) was read to its end in silence: the learner moved it themselves until
 * its last line came into sight, or the whole page fits on the screen and was looked at for a while. A page that opens,
 * changes its part, turns with the phone or goes back to its old place is not read, even when its last line is in sight:
 * a story opened from far down the list stands at its end for a moment, as Android pulls the old scroll place to the end
 * of a shorter page before the screen can go to its top. Times in ms. Pure Java.
 */
final class ReadEnd {
    /** A page that fits on the screen counts when it was in sight this long. */
    static final long LOOK_MS = 5_000;
    /** A move of the page by the app is over after this long (Android glides for 250 ms). */
    static final long GLIDE_MS = 400;

    private boolean touched, moved;
    private long since, movedAt;

    /** Another page is shown (a text opened, its next part): nothing of it is read yet. */
    void page(long now) {
        touched = false;
        look(now);
    }

    /** The page is drawn again (a setting changed) or in front again: looking at it starts anew. */
    void look(long now) {
        since = now;
        move(now);
    }

    /** The learner's finger, wheel or key is on the page. */
    void touch() {
        touched = true;
    }

    /** The app itself moves the page (to its top, to the place kept, to the sentence being said). */
    void move(long now) {
        moved = true;
        movedAt = now;
    }

    /**
     * Whether a scroll came from the learner. {@code layout}: it came while Android laid the page out; {@code helped}: a
     * screen reader or another aid is on, which moves a page without a touch.
     */
    boolean own(long now, boolean layout, boolean helped) {
        return !layout && (touched || helped) && !(moved && now - movedAt < GLIDE_MS);
    }

    /** Whether a page that {@code fits} on the screen, with nothing to scroll, was looked at long enough. */
    boolean looked(long now, boolean fits) {
        return fits && now - since >= LOOK_MS;
    }
}
