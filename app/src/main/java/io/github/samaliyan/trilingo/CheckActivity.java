package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.List;

/**
 * Check a sentence you wrote (German, English or Persian): mistakes are marked, with a short explanation,
 * suggested corrections (tap to apply) and the grammar lesson that explains the rule. Uses LanguageTool.
 */
public final class CheckActivity extends Activity {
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
        if (saved != null && Lang.of(saved.getString("lang")) != null) lang = Lang.of(saved.getString("lang"));
        page = new Page(this, ui, getString(R.string.check_sentence));
        LinearLayout c = page.content;

        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < 3; i++) {
            final Lang l = LANGS[i];
            TextView t = ui.text(14, ui.text, Ui.MEDIUM);
            t.setText(l.label);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(40));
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
        Net.init(this);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("lang", lang.code);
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
        Net.run(() -> {
            List<Exercises.Issue> lt;
            try {
                lt = Exercises.parseCheck(Net.post(Exercises.checkUrl(), Exercises.checkBody(s, l)));
            } catch (java.io.IOException | RuntimeException e) {
                lt = null;
            }
            // the app's own rules for the mistakes learners make most (they need the built-in dictionary)
            LearnerCheck.Words w = null;
            if (l == Lang.DE) {
                java.util.concurrent.CountDownLatch loaded = new java.util.concurrent.CountDownLatch(1);
                Lexicon.load(app, loaded::countDown);
                try {
                    loaded.await(20, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                if (Lexicon.dict(Lang.DE) != null) w = LearnerCheck.words(Lexicon.dict(Lang.DE), Lexicon.nouns());
            }
            List<Exercises.Issue> ours = LearnerCheck.check(s, l, w);
            if (lt == null) return ours.isEmpty() ? null : new Checked(ours, true);
            return new Checked(LearnerCheck.merge(s, lt, ours, l, w), false);
        }, (checked, err) -> {
            if (gen != generation || isDestroyed()) return;
            results.removeAllViews();
            if (checked == null) {
                note(getString(R.string.sentence_check_failed), ui.danger);
                return;
            }
            show(s, l, checked.issues);
            // offline: only what the app itself found; the sentence may have more
            if (checked.partial) note(getString(R.string.sentence_check_partial), ui.sub);
        });
    }

    /** What the check found; {@code partial}: LanguageTool could not be reached, only the app's own rules. */
    private static final class Checked {
        final List<Exercises.Issue> issues;
        final boolean partial;

        Checked(List<Exercises.Issue> issues, boolean partial) {
            this.issues = issues;
            this.partial = partial;
        }
    }

    private void note(String msg, int color) {
        TextView t = ui.text(16, color, Ui.MEDIUM);
        t.setText(msg);
        t.setLineSpacing(0, 1.2f);
        results.addView(t, Page.full(ui.dp(4), 0));
    }

    /**
     * Suggests the lesson of the first mistake that has one. A mistake counts once: checking the same sentence
     * again (or after taking a fix for another mistake) does not count it twice.
     */
    private void suggest(String s, Lang l, List<Exercises.Issue> issues) {
        Grammar g = Lexicon.grammar();
        if (g == null) return;
        for (Exercises.Issue i : issues) {
            String id = i.rule.startsWith(LearnerCheck.PREFIX) ? LearnerCheck.lesson(i.rule) : Exercises.lessonFor(i, l);
            if (id != null && g.get(id) != null) {
                String key = l.code + "|" + i.rule + "|" + i.offset + "|" + Integer.toHexString(s.hashCode());
                Store.grammarProgress(this).suggest(id, key, System.currentTimeMillis());
                break;
            }
        }
    }

    private void show(String s, Lang l, List<Exercises.Issue> issues) {
        int green = ui.dark ? 0xFF4ADE80 : 0xFF16A34A;
        if (issues.isEmpty()) {
            note(getString(R.string.check_ok), green);
            // the sentence, right as it is: hear how it sounds
            if (Speech.canSpeak(l)) {
                TextView said = ui.text(16, ui.text, Ui.REGULAR);
                said.setText(s);
                said.setLineSpacing(0, 1.2f);
                GrammarViews.direction(said, l);
                results.addView(ui.withSpeaker(said, s, l), Page.full(ui.dp(8), 0));
            }
            return;
        }
        // the sentence with the mistakes marked
        SpannableStringBuilder b = new SpannableStringBuilder(s);
        for (Exercises.Issue i : issues) {
            int a = Math.max(0, Math.min(s.length(), i.offset)), e = Math.max(a, Math.min(s.length(), i.offset + i.length));
            b.setSpan(new BackgroundColorSpan(ui.dark ? 0x55F0605A : 0x33DC3B33), a, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new ForegroundColorSpan(ui.danger), a, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView marked = ui.text(18, ui.text, Ui.REGULAR);
        marked.setText(b);
        marked.setLineSpacing(0, 1.3f);
        GrammarViews.direction(marked, l);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        card.addView(ui.withSpeaker(marked, s, l));
        results.addView(card, Page.full(0, ui.dp(12)));
        note(getResources().getQuantityString(R.plurals.mistakes_found, issues.size(), issues.size()), ui.text);
        // the lesson for the first mistake that has one is suggested on the Grammar screen (once the lessons are read)
        if (Lexicon.grammar() != null) suggest(s, l, issues);
        else {
            int gen = generation;
            Lexicon.load(this, () -> runOnUiThread(() -> {
                if (gen == generation && !isDestroyed()) suggest(s, l, issues);
            }));
        }

        for (Exercises.Issue i : issues) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackground(ui.round(ui.surface, 18));
            c.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14));
            // (numbers from the service: a negative or huge one must not end the app)
            int wa = Math.max(0, Math.min(s.length(), i.offset));
            int wb = Math.max(wa, (int) Math.min(s.length(), (long) i.offset + i.length));
            String wrong = s.substring(wa, wb);
            TextView w = ui.text(16, ui.danger, Ui.MEDIUM);
            w.setText(wrong);
            GrammarViews.direction(w, l);
            c.addView(w);
            TextView m = ui.text(15, ui.text, Ui.REGULAR);
            m.setText(i.message);
            m.setLineSpacing(0, 1.2f);
            GrammarViews.direction(m, l == Lang.FA ? Lang.FA : Lang.EN);
            c.addView(m, Page.full(ui.dp(4), 0));
            String fa = !i.persian.isEmpty() ? i.persian : CheckMessages.persian(i);
            if (fa != null && !fa.isEmpty() && l != Lang.FA) {
                TextView p = ui.text(15, ui.sub, Ui.REGULAR);
                p.setText(fa);
                p.setLineSpacing(0, 1.25f);
                GrammarViews.direction(p, Lang.FA);
                c.addView(p, Page.full(ui.dp(4), 0));
            }
            if (!i.replacements.isEmpty()) {
                PracticeActivity.Flow fixes = new PracticeActivity.Flow(this, ui.dp(8));
                for (String r : i.replacements) {
                    TextView chip = ui.pill(r, false);
                    chip.setAllCaps(false);
                    chip.setContentDescription(getString(R.string.use_fix, r));
                    chip.setOnClickListener(v -> {
                        String fixed = Exercises.applyFix(text.getText().toString(), s, i.offset, i.length, r);
                        if (fixed == null) return;           // changed since (the results go then, see onCreate)
                        text.setText(fixed);
                        text.setSelection(text.getText().length());
                        check();
                    });
                    fixes.addView(chip);
                }
                c.addView(fixes, Page.full(ui.dp(8), 0));
            }
            String lessonId = i.rule.startsWith(LearnerCheck.PREFIX) ? LearnerCheck.lesson(i.rule) : Exercises.lessonFor(i, l);
            Grammar g = Lexicon.grammar();
            if (lessonId != null && g != null && g.get(lessonId) != null) {
                Grammar.Lesson lesson = g.get(lessonId);
                TextView open = ui.text(14, ui.accent, Ui.MEDIUM);
                open.setText(getString(R.string.open_lesson, lesson.title(Lang.EN)));
                open.setPadding(0, ui.dp(10), 0, 0);
                open.setOnClickListener(v -> GrammarViews.open(this, lesson));
                c.addView(open, Page.full());
            }
            results.addView(c, Page.full(ui.dp(4), ui.dp(8)));
        }
    }
}
