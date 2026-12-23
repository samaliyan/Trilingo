package io.github.samaliyan.trilingo;

import android.content.Context;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityManager;
import android.widget.ScrollView;

/**
 * Follows a scrolling page for {@link ReadEnd}: {@code seen} is run when the learner scrolled it, and once when a page
 * that fits on the screen was looked at for a while. The screen then looks whether the last line is in sight.
 */
final class EndWatch {
    private final ScrollView scroll;
    private final Runnable seen;
    private final AccessibilityManager aids;
    private final ReadEnd end = new ReadEnd();
    private final Runnable look = this::look;
    private boolean front;

    EndWatch(ScrollView scroll, Runnable seen) {
        this.scroll = scroll;
        this.seen = seen;
        aids = (AccessibilityManager) scroll.getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (end.own(now(), scroll.isInLayout(), aids != null && aids.isEnabled())) seen.run();
        });
    }

    private static long now() {
        return SystemClock.uptimeMillis();
    }

    /** Another page is shown. */
    void page() {
        end.page(now());
        again();
    }

    /** The page is drawn again: one that fits is looked at from now on. */
    void again() {
        end.look(now());
        scroll.removeCallbacks(look);
        if (front) scroll.postDelayed(look, ReadEnd.LOOK_MS);
    }

    /** From onResume: the page is in front (again). */
    void back() {
        front = true;
        again();
    }

    /** From onPause: nobody looks at the page now. */
    void away() {
        front = false;
        scroll.removeCallbacks(look);
    }

    /** From the screen's onUserInteraction. */
    void touch() {
        end.touch();
    }

    /** The app moves the page to {@code y}. */
    void to(int y) {
        end.move(now());
        scroll.scrollTo(0, y);
    }

    /** As {@link #to}, gliding there. */
    void glide(int y) {
        end.move(now());
        scroll.smoothScrollTo(0, y);
    }

    private void look() {
        int h = scroll.getHeight();
        if (h > 0 && end.looked(now(), scroll.getChildCount() > 0 && scroll.getChildAt(0).getHeight() <= h)) seen.run();
    }
}
