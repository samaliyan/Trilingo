package io.github.samaliyan.trilingo;

import android.content.Context;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

/**
 * Where a screen reader's focus goes when a drill changes by itself: to the verdict after an answer, to the question
 * after Next. Without a screen reader nothing here moves or changes the page.
 */
final class ScreenReader {
    private ScreenReader() { }

    /** Focus to {@code v}, once the page around it is drawn (and brought into view). */
    static void focus(View v) {
        if (v == null || !Feel.screenReader(v.getContext())) return;
        v.postDelayed(() -> {
            if (!v.isAttachedToWindow() || !v.isShown()) return;
            v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
            v.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }, 150);
    }

    /**
     * The verdict {@code said} about an answer: read by the focus moving to {@code v}, the line that shows it (an
     * announcement would be cut off by that move); announced as before when the focus cannot be moved.
     */
    static void verdict(View v, CharSequence said) {
        if (v == null) return;
        if (!Feel.screenReader(v.getContext())) {
            Feel.say(v, said);
            return;
        }
        boolean shown = said == null || said.length() == 0
                || v instanceof TextView && said.toString().contentEquals(((TextView) v).getText());
        v.setContentDescription(shown ? null : said);
        focus(v);
    }

    /** {@code text} said in its own language: Persian when it is Persian, else in {@code lang} (null: not known). */
    static CharSequence own(CharSequence text, Lang lang) {
        return text == null ? null : Ui.in(Text.hasPersian(text.toString()) ? Lang.FA : lang, text);
    }

    /** The app's words of {@code id} ("Answer: %1$s") around {@code text}, which is said in its own language. */
    static CharSequence with(Context c, int id, String text, Lang lang) {
        String[] around = c.getString(id, "\n").split("\n", 2);
        return TextUtils.concat(around[0], own(text, lang), around.length > 1 ? around[1] : "");
    }

    /**
     * The prompt of a grammar question, its German (or English) sentence marked with its language; the app's own
     * line above a question ("Put the words in order") stays as it is.
     */
    static CharSequence prompt(Exercises.Question q, Lang lang) {
        if (q.type == Exercises.Question.ORDER || q.type == Exercises.Question.LISTEN || q.prompt.equals(GrammarWhy.MISTAKE_PROMPT))
            return q.prompt;
        int at = q.type == Exercises.Question.TRANSFORM && !q.sentence.isEmpty() ? q.prompt.lastIndexOf(q.sentence) : 0;
        if (at <= 0) return own(q.prompt, lang);
        return TextUtils.concat(q.prompt.substring(0, at), own(q.prompt.substring(at), lang));
    }

    /**
     * "Put the words in order": the learner's sentence so far, in its own language, then what a tap on it does; once
     * {@code checked}, the sentence alone.
     */
    static void order(TextView built, Lang lang, boolean checked) {
        CharSequence sentence = built.getText();
        if (sentence.length() == 0) built.setContentDescription(built.getContext().getString(R.string.order_hint));
        else if (checked) built.setContentDescription(Ui.in(lang, sentence));
        else built.setContentDescription(TextUtils.concat(Ui.in(lang, sentence.toString()), ". ",
                    built.getContext().getString(R.string.order_desc)));
    }
}
