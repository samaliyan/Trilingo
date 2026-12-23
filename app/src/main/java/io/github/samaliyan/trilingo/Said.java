package io.github.samaliyan.trilingo;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

/** What a screen reader says of a result that came by itself, and of a word inside an English description. */
final class Said {
    private Said() { }

    /** {@code id} with {@code word} in it, the word said with the voice of its language. */
    static CharSequence with(Context c, int id, Lang lang, CharSequence word) {
        String mark = "\u0001";
        return android.text.TextUtils.replace(c.getString(id, mark), new String[]{mark}, new CharSequence[]{Ui.in(lang, word)});
    }

    /**
     * A result came under the learner's button: {@code text} is said, and the screen reader goes to the result's first
     * text, so that the next swipe reads it (the button is far above it, or gone).
     */
    static void result(View box, CharSequence text) {
        if (box == null || !Feel.screenReader(box.getContext())) return;
        Feel.say(box, text);
        focus(box);
    }

    /** The screen reader goes to the first text of {@code box} (once it is laid out). */
    static void focus(View box) {
        if (box == null || !Feel.screenReader(box.getContext())) return;
        box.post(() -> {
            View t = first(box);
            if (t != null) t.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        });
    }

    private static View first(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.getContentDescription() != null) return v;
        if (v instanceof TextView) return ((TextView) v).length() > 0 ? v : null;
        if (!(v instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = first(((ViewGroup) v).getChildAt(i));
            if (f != null) return f;
        }
        return null;
    }
}
