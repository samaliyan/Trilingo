package io.github.samaliyan.trilingo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * The letters ä ö ü ß above a field in which German is written, for a keyboard without them, and a key for the capital
 * Ä Ö Ü. Shown only while the field has the focus and {@code german} says so (its language may change on the screen).
 */
@SuppressLint("ViewConstructor")
final class LetterKeys extends LinearLayout implements ViewTreeObserver.OnPreDrawListener {
    private static final String LETTERS = "äöüß";
    private final EditText field;
    private final BooleanSupplier german;
    private final TextView[] keys = new TextView[LETTERS.length()];
    private final TextView shift;
    /** The capital key was tapped: the next letter is written the other way than the field asks for. */
    private boolean turned;
    /** What the keys show now. */
    private boolean capital;

    LetterKeys(Context c, Ui ui, EditText field, BooleanSupplier german) {
        super(c);
        this.field = field;
        this.german = german;
        // held sideways most keyboards take the whole screen and hide the keys; a long text is better written so
        if ((field.getInputType() & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0) field.setImeOptions(field.getImeOptions() | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        setGravity(Gravity.START);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        for (int i = 0; i < keys.length; i++) {
            keys[i] = key(ui);
            keys[i].setOnClickListener(v -> write(((TextView) v).getText().toString()));
        }
        shift = key(ui);
        shift.setText("⇧");
        shift.setContentDescription(c.getString(R.string.key_capitals));
        shift.setOnClickListener(v -> {
            turned = !turned;
            invalidate();
        });
        label();
        setVisibility(GONE);
    }

    private TextView key(Ui ui) {
        TextView k = ui.pill("", false);
        k.setMinWidth(ui.dp(48));
        k.setPadding(0, 0, 0, 0);
        ui.textSize(k, 18);
        LayoutParams lp = new LayoutParams(ui.dp(48), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (getChildCount() > 0) lp.leftMargin = ui.dp(4);
        lp.bottomMargin = ui.dp(8);
        addView(k, lp);
        return k;
    }

    private void label() {
        for (int i = 0; i < keys.length; i++) {
            String s = LETTERS.substring(i, i + 1);
            if (capital && !s.equals("ß")) s = s.toUpperCase(Locale.GERMAN);
            keys[i].setText(s);
            keys[i].setContentDescription(getContext().getString(capital && !s.equals("ß") ? R.string.key_capital_letter : R.string.key_letter, s));
        }
        shift.setSelected(capital);
    }

    /** Writes {@code letter} at the cursor (over what is selected), as the keyboard would. */
    private void write(String letter) {
        Editable t = field.getText();
        int a = field.getSelectionStart(), b = field.getSelectionEnd();
        if (a < 0 || b < 0) a = b = t.length();
        turned = false;
        // a word the keyboard is still composing is taken as it is, else it would write over the letter
        BaseInputConnection.removeComposingSpans(t);
        int from = Math.min(a, b);
        t.replace(from, Math.max(a, b), letter);
        // what was selected is replaced, the letter for it would be selected
        Selection.setSelection(t, Math.min(from + letter.length(), t.length()));
        if (!field.hasFocus()) field.requestFocus();
    }

    /** Whether the field itself begins with a capital here (the start of a sentence, or of a word when it asks for that). */
    private boolean asked() {
        int caps = field.getInputType() & (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        int at = Math.min(field.getSelectionStart(), field.getSelectionEnd());
        return caps != 0 && at >= 0 && TextUtils.getCapsMode(field.getText(), at, caps) != 0;
    }

    @Override public boolean onPreDraw() {
        // also while one of the keys has the focus (a keyboard with arrow keys)
        int now = german.getAsBoolean() && field.isEnabled() && (field.hasFocus() || hasFocus()) ? VISIBLE : GONE;
        boolean same = now == getVisibility();
        if (!same) {
            turned = false;
            setVisibility(now);
        }
        if (now == VISIBLE && capital != (asked() != turned)) {
            capital = !capital;
            label();
        }
        return same;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }
}
