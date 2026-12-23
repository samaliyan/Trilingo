package io.github.samaliyan.trilingo;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

/**
 * The part of the Translate page that shows an answer. While a new text has none yet, the answer of the text before is
 * only half visible and its buttons do nothing: copied, spoken or saved now, it would be taken for the new text's.
 */
final class ResultPane extends LinearLayout {
    private boolean old;
    /** The long text whose translation is shown, and how ({@code MainActivity.showText}); null for anything else. */
    volatile String text;
    /** Spoken last by a screen reader: the same answer drawn again is not said twice. */
    private String said = "";

    ResultPane(Context c) {
        super(c);
        setOrientation(VERTICAL);
    }

    void setOld(boolean on) {
        if (on == old) return;
        old = on;
        animate().cancel();
        setTranslationY(0);
        setAlpha(on ? 0.4f : 1f);
        setDescendantFocusability(on ? FOCUS_BLOCK_DESCENDANTS : FOCUS_BEFORE_DESCENDANTS);
        setImportantForAccessibility(on ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (on) said = "";
    }

    boolean isOld() {
        return old;
    }

    /** Something else is shown now. */
    @Override public void removeAllViews() {
        super.removeAllViews();
        text = null;
        setOld(false);
    }

    /** No touch reaches the buttons of an old answer; the page still scrolls. */
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        return old || super.onInterceptTouchEvent(e);
    }

    /** Tells a screen reader what has arrived, once it has finished speaking. */
    void say(String text) {
        if (text.equals(said)) return;
        said = text;
        announceForAccessibility(text);
    }
}
