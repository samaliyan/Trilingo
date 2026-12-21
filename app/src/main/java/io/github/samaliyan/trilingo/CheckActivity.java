package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;


/**
 * Check a sentence you wrote (German, English or Persian): mistakes are marked, with a short explanation,
 * suggested corrections (tap to apply) and the grammar lesson that explains the rule. Uses LanguageTool.
 */
public final class CheckActivity extends Activity {
    /** The language to check in (a Lang code), e.g. the grammar tab's; else the language being learned. */
    static final String EXTRA_LANG = "lang";
    private Ui ui;
    private Page page;
    private EditText text;
    private LinearLayout results;
    private Lang lang = Lang.DE;
    private final TextView[] langChips = new TextView[3];
    private static final Lang[] LANGS = {Lang.DE, Lang.EN, Lang.FA};
    private int generation;
    /** The sentence the results on screen (or the check under way) are for; null: none. */
    private String checked;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        lang = new Store(this).learning();       // starts on the language being learned (the chips change it)
        Lang asked = Lang.of(getIntent().getStringExtra(EXTRA_LANG));
        if (asked != null) lang = asked;
        if (saved != null && Lang.of(saved.getString("lang")) != null) lang = Lang.of(saved.getString("lang"));
        page = new Page(this, ui, getString(R.string.check_sentence));
        LinearLayout c = page.content;

        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < 3; i++) {
            final Lang l = LANGS[i];
            TextView t = ui.text(14, ui.text, Ui.MEDIUM);
            t.setText(l.label);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(48));
            t.setClickable(true);
            t.setFocusable(true);
            t.setOnClickListener(v -> {
                lang = l;
                chips();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = ui.dp(8);
            row.addView(t, lp);
            langChips[i] = t;
        }
        c.addView(row, Page.full(ui.dp(4), ui.dp(12)));

        text = new EditText(this);
        text.setId(R.id.check_text);
        text.setHint(R.string.check_hint);
        text.setHintTextColor(ui.sub);
        text.setTextColor(ui.text);
        text.setTextSize(17 * ui.scale);
        text.setMinLines(3);
        text.setGravity(Gravity.TOP | Gravity.START);
        // no keyboard autocorrect: it would change the sentence to be checked (often into another language:
        // "Ich habe gestern" → "Inch have heater") and hide the learner's own mistakes
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        text.setBackground(ui.outline(ui.surface, ui.line, 16));
        text.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        Ui.bidi(text);
        // the results (and their corrections) belong to the sentence as it was checked: once it is changed they
        // go, and a check still under way is not shown - its corrections would point at other words now
        text.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int start, int count, int after) { }

            @Override public void onTextChanged(CharSequence t, int start, int before, int count) { }

            @Override public void afterTextChanged(android.text.Editable e) {
                if (!Exercises.stale(e.toString(), checked)) return;
                checked = null;
                generation++;
                results.removeAllViews();
            }
        });
        c.addView(text, Page.full());

        TextView check = ui.pill(getString(R.string.check), true);
        check.setOnClickListener(v -> check());
        c.addView(check, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
        ((LinearLayout.LayoutParams) check.getLayoutParams()).topMargin = ui.dp(12);

        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        c.addView(results, Page.full(ui.dp(12), 0));

        TextView practice = ui.pill(getString(R.string.find_mistake_practice), false);
        practice.setOnClickListener(v -> startActivity(new Intent(this, PracticeActivity.class)
                .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_MISTAKES)
                .putExtra(PracticeActivity.EXTRA_LANG, (lang == Lang.FA ? Lang.DE : lang).code)));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = ui.dp(20);
        pp.gravity = Gravity.CENTER_HORIZONTAL;
        c.addView(practice, pp);
        TextView src = ui.text(11, ui.sub, Ui.REGULAR);
        src.setText(R.string.check_source);
        src.setGravity(Gravity.CENTER);
        c.addView(src, Page.full(ui.dp(12), 0));
        chips();
        Net.start(this);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("lang", lang.code);
        // the sentence checked (or being checked): after a rotation its check is run again, so the results (or
        // the check under way) are not lost; the text itself the EditText keeps
        if (checked != null) out.putString("checked", checked);
    }

    @Override protected void onRestoreInstanceState(Bundle saved) {
        super.onRestoreInstanceState(saved);              // puts the text back (its change clears the old results)
        String was = saved.getString("checked");
        if (was != null && was.equals(text.getText().toString().trim())) check();
    }

    private void chips() {
        for (int i = 0; i < 3; i++) {
            boolean on = LANGS[i] == lang;
            langChips[i].setTextColor(on ? ui.onAccent : ui.text);
            langChips[i].setBackground(ui.ripple(on ? ui.round(ui.accent, 20) : ui.outline(ui.surface, ui.line, 20), 20));
            langChips[i].setSelected(on);
            langChips[i].setContentDescription(getString(R.string.check_in, LANGS[i].label));
        }
    }

    private void check() {
        String s = text.getText().toString().trim();
        if (s.isEmpty()) return;
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(text.getWindowToken(), 0);
        int gen = ++generation;
        checked = s;
        Lang l = lang;
        results.removeAllViews();
        ProgressBar p = new ProgressBar(this);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        results.addView(p, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        android.content.Context app = getApplicationContext();
        Net.run(() -> SentenceCheck.run(app, s, l), (checked, err) -> {
            if (gen != generation || isFinishing() || isDestroyed()) return;
            results.removeAllViews();
            if (checked == null) {
                SentenceCheck.note(this, ui, results, getString(R.string.sentence_check_failed), ui.danger);
                return;
            }
            SentenceCheck.show(this, ui, results, s, l, checked.issues, (i, r) -> {
                String fixed = Exercises.applyFix(text.getText().toString(), s, i.offset, i.length, r);
                if (fixed == null) return;           // changed since (the results go then, see onCreate)
                text.setText(fixed);
                text.setSelection(text.getText().length());
                check();
            }, () -> gen == generation);
            // offline: only what the app itself found; the sentence may have more
            if (checked.partial) SentenceCheck.note(this, ui, results, getString(R.string.sentence_check_partial), ui.sub);
        });
    }
}
