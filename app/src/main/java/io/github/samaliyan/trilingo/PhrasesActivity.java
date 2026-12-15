package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * Ready sentences for everyday situations in Germany and elsewhere (at the doctor's, at an office, the bank,
 * looking for a flat, a job interview, a phone call …) in the language being learned, each with its meaning,
 * a speaker, Save (to a folder named after the situation, so the notebook's review asks them) and Copy; a
 * word taps to its meaning. A search finds a sentence in any of the three languages; each situation can be
 * practised with the word-order and listening drills.
 */
public final class PhrasesActivity extends Activity {
    private static final String STATE_SITUATION = "situation";

    private Ui ui;
    private Store store;
    private Page page;
    private Lang lang;
    private Phrases.Situation situation;
    private EditText search;
    private LinearLayout results;
    private String restore;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        lang = store.learning();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.phrases));
        restore = saved == null ? null : saved.getString(STATE_SITUATION);
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.warmUp(this);
        Lexicon.load(this, () -> runOnUiThread(() -> Content.load(this, () -> {
            if (isDestroyed()) return;
            if (restore != null) for (Phrases.Situation s : Content.phrases()) if (s.name.equals(restore)) situation = s;
            if (situation != null) open(situation);
            else list();
        })));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (situation != null) out.putString(STATE_SITUATION, situation.name);
    }

    @Override protected void onStop() {
        Speech.stop();
        super.onStop();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (situation != null) {
            situation = null;
            list();
            return;
        }
        super.onBackPressed();
    }

    /** Persian, or English for German learners and German for English learners. */
    private Lang explain() {
        return store.explainLang() == Lang.FA ? Lang.FA : lang == Lang.DE ? Lang.EN : Lang.DE;
    }

    // ------------------------------------------------------------------ the situations

    private void list() {
        page.title.setText(R.string.phrases);
        LinearLayout c = page.content;
        c.removeAllViews();
        List<Phrases.Situation> all = Content.phrases();
        if (all.isEmpty()) {
            TextView t = ui.text(15, ui.sub, Ui.REGULAR);
            t.setText(R.string.phrases_none);
            c.addView(t);
            return;
        }
        search = new EditText(this);
        search.setId(R.id.phrases_search);
        search.setHint(R.string.phrases_search);
        search.setHintTextColor(ui.sub);
        search.setTextColor(ui.text);
        ui.textSize(search, 16);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setBackground(ui.outline(ui.surface, ui.line, 14));
        search.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        search.setMinHeight(ui.dp(48));
        Ui.bidi(search);
        c.addView(search, Page.full(0, ui.dp(10)));
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        c.addView(results, Page.full());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int b, int n) {
            }

            @Override public void afterTextChanged(Editable e) {
                fill();
            }
        });
        fill();
    }

    private void fill() {
        LinearLayout c = results;
        c.removeAllViews();
        String q = search == null ? "" : fold(search.getText().toString().trim());
        Lang explain = explain();
        if (!q.isEmpty()) {
            int n = 0;
            for (Phrases.Situation s : Content.phrases())
                for (Phrases.Phrase p : s.phrases) {
                    if (n >= 40) break;
                    if (!fold(p.de).contains(q) && !fold(p.en).contains(q) && !fold(p.fa).contains(q)) continue;
                    c.addView(phrase(p, s, explain), Page.full(0, ui.dp(8)));
                    n++;
                }
            if (n == 0) {
                TextView t = ui.text(15, ui.sub, Ui.REGULAR);
                t.setText(R.string.nothing_found);
                c.addView(t);
            }
            return;
        }
        for (Phrases.Situation s : Content.phrases()) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
            r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
            r.setMinimumHeight(ui.dp(60));
            TextView t = ui.line(16, ui.text, Ui.MEDIUM);
            t.setText(explain == Lang.FA ? s.nameFa : s.name);
            Ui.bidi(t);
            r.addView(t, Page.full());
            TextView n = ui.text(13, ui.sub, Ui.REGULAR);
            n.setText(getResources().getQuantityString(R.plurals.n_sentences, s.phrases.size(), s.phrases.size()));
            r.addView(n);
            r.setContentDescription(t.getText() + ". " + n.getText());
            r.setOnClickListener(Ui.once(v -> open(s)));
            c.addView(r, Page.full(0, ui.dp(8)));
        }
    }

    /** For the search: lower case, without accents and Persian letter forms (ي → ی) or half-spaces. */
    private static String fold(String s) {
        String f = java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace("ß", "ss");
        return Text.unifyPersian(f).replace("‌", "");
    }

    // ------------------------------------------------------------------ one situation

    private void open(Phrases.Situation s) {
        situation = s;
        Lang explain = explain();
        page.title.setText(explain == Lang.FA ? s.nameFa : s.name);
        LinearLayout c = page.content;
        c.removeAllViews();
        LinearLayout row = new LinearLayout(this);
        View order = ui.actionPill(Icons.Kind.PEN, getString(R.string.word_order));
        order.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_ORDER)));
        row.addView(order);
        View listen = ui.actionPill(Icons.Kind.EAR, getString(R.string.listening));
        listen.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_LISTEN)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = ui.dp(8);
        row.addView(listen, sp);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        c.addView(hs, Page.full(0, ui.dp(10)));
        for (Phrases.Phrase p : s.phrases) c.addView(phrase(p, s, explain), Page.full(0, ui.dp(8)));
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
    }

    private void drill(String mode) {
        startActivity(new Intent(this, SentenceDrillActivity.class).putExtra(SentenceDrillActivity.EXTRA_MODE, mode)
                .putExtra(SentenceDrillActivity.EXTRA_SITUATION, situation.name));
    }

    /** A sentence: tappable words, its meaning, speaker, Save and Copy. */
    private View phrase(Phrases.Phrase p, Phrases.Situation s, Lang explain) {
        String text = p.in(lang), meaning = p.in(explain);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 16));
        card.setPadding(ui.dp(14), ui.dp(8), ui.dp(4), ui.dp(4));
        TextView t = ui.text(17, ui.text, Ui.MEDIUM);
        t.setText(tappable(text, s));
        t.setMovementMethod(LinkMovementMethod.getInstance());
        t.setHighlightColor(ui.accentSoft);
        t.setPadding(0, 0, ui.dp(10), 0);
        card.addView(t, Page.full());
        TextView m = ui.text(15, ui.sub, Ui.REGULAR);
        m.setText(meaning);
        Ui.bidi(m);
        m.setPadding(0, ui.dp(2), ui.dp(10), 0);
        card.addView(m, Page.full());
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        ImageButton speak = ui.speakButton(text, lang);
        actions.addView(speak, ui.speakParams());
        Notebook nb = Store.notebook(this);
        String folder = s.name;
        boolean saved = nb.isSaved(lang, text);
        ImageButton star = ui.iconButton(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent,
                getString(saved ? R.string.unsave_word : R.string.save_word));
        star.setOnClickListener(v -> {
            boolean now = !nb.isSaved(lang, text);
            if (now) nb.save(lang, text, meaning, folder, System.currentTimeMillis());
            else nb.unsave(lang, text);
            star.setImageDrawable(Icons.of(now ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent));
            star.setContentDescription(getString(now ? R.string.unsave_word : R.string.save_word));
            if (now) Toast.makeText(this, getString(R.string.saved_to, folder), Toast.LENGTH_SHORT).show();
        });
        actions.addView(star, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, getString(R.string.copy));
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(text, text));
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        });
        actions.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(actions, Page.full());
        card.setContentDescription(text + ". " + meaning);
        return card;
    }

    private CharSequence tappable(String text, Phrases.Situation s) {
        SpannableString sp = new SpannableString(text);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*").matcher(text);
        while (m.find()) {
            String w = m.group();
            if (w.matches("\\d+")) continue;
            sp.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) {
                    WordSheet.show(PhrasesActivity.this, ui, w.replace('’', '\''), lang, s.name);
                }

                @Override public void updateDrawState(TextPaint p) {
                    p.setColor(ui.text);
                    p.setUnderlineText(false);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sp;
    }
}
