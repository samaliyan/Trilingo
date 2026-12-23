package io.github.samaliyan.trilingo;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Where a page stands that is drawn anew each time it comes to the front (Practice, Me). After a turn the rows are
 * elsewhere (three tiles side by side, not two): the page goes back to the row or tile that was the first in sight.
 */
final class ScrollPlace {
    private static final String NAME = "placeName", ABOVE = "placeAbove";

    private final Page page;
    private String name;
    private int above;
    private Runnable waiting;
    private int waitingY;

    ScrollPlace(Page page, Bundle saved) {
        this.page = page;
        if (saved == null) return;
        name = saved.getString(NAME);
        above = saved.getInt(ABOVE);
    }

    void save(Bundle out) {
        String n = name;
        int a = above;
        if (n == null && page.scroll.getScrollY() > 0) {
            int[] top = new int[1];
            View v = first(page.content, 0, null, page.scroll.getScrollY(), top);
            if (v != null) {
                n = name(v);
                a = top[0] - page.scroll.getScrollY();
            }
        }
        if (n == null) return;
        out.putString(NAME, n);
        out.putInt(ABOVE, a);
    }

    /** Call before the page is emptied; it goes back to its place once it is laid out again. */
    void keep() {
        int y = page.scroll.getScrollY();
        if (waiting != null) {                      // drawn twice in a row: the place of the first time counts
            page.scroll.removeCallbacks(waiting);
            y = waitingY;
        }
        waitingY = y;
        waiting = () -> {
            waiting = null;
            int[] top = new int[1];
            View v = name == null ? null : first(page.content, 0, name, 0, top);
            page.scroll.scrollTo(0, v == null ? waitingY : Math.max(0, top[0] - above));
            name = null;
        };
        page.scroll.post(waiting);
    }

    private static String name(View v) {
        CharSequence s = v.getContentDescription();
        if (s == null && v instanceof TextView) s = ((TextView) v).getText();
        return s == null || s.length() == 0 ? null : s.toString();
    }

    /** The first named view at or below {@code from}, or the one called {@code called}; its place goes to {@code top}. */
    private static View first(ViewGroup g, int y, String called, int from, int[] top) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            int at = y + v.getTop();
            String n = name(v);
            if (n != null && (called != null ? n.equals(called) : at >= from)) {
                top[0] = at;
                return v;
            }
            if (n == null && v instanceof ViewGroup) {
                View in = first((ViewGroup) v, at, called, from, top);
                if (in != null) return in;
            }
        }
        return null;
    }
}
