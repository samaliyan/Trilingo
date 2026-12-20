package io.github.samaliyan.trilingo;

import android.content.Context;
import android.text.Layout;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A row of a word (its first child, a text) and buttons of a fixed width after it (the speaker): the buttons
 * sit right after the word, not at the row's end, and always keep their room. A word too long for the row
 * wraps within the room the buttons leave, and is then only as wide as its longest line, so the buttons
 * stay right after it; a button never leaves the row. Other children are counted by their fixed width.
 */
final class WordRow extends LinearLayout {
    WordRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
    }

    /** The room the children after the word take: their fixed widths and margins. */
    private int buttons() {
        int used = 0;
        for (int i = 1; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            used += Math.max(0, lp.width) + lp.leftMargin + lp.rightMargin;
        }
        return used;
    }

    @Override protected void measureChildWithMargins(View child, int parentWidth, int widthUsed, int parentHeight, int heightUsed) {
        boolean word = getChildCount() > 0 && child == getChildAt(0) && child instanceof TextView;
        // the word is measured first: it gets what the buttons leave
        super.measureChildWithMargins(child, parentWidth, widthUsed + (word ? buttons() : 0), parentHeight, heightUsed);
        if (!word) return;
        TextView t = (TextView) child;
        Layout l = t.getLayout();
        if (l == null || l.getLineCount() < 2) return;
        // wrapped: as wide as its longest line (a wrapped text is otherwise as wide as all its room)
        float longest = 0;
        for (int i = 0; i < l.getLineCount(); i++) longest = Math.max(longest, l.getLineWidth(i));
        int w = (int) Math.ceil(longest) + t.getTotalPaddingLeft() + t.getTotalPaddingRight();
        if (w <= 0 || w >= t.getMeasuredWidth()) return;
        LayoutParams lp = (LayoutParams) t.getLayoutParams();
        int hs = getChildMeasureSpec(parentHeight, getPaddingTop() + getPaddingBottom() + lp.topMargin + lp.bottomMargin + heightUsed, lp.height);
        t.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), hs);
    }
}
