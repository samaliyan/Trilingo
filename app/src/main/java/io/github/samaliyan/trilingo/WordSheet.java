package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * A word tapped in a story or a phrase: its dictionary form and meaning from the built-in dictionary (no
 * network, at once), with Listen, Save (to a folder of the notebook) and Open in Translate for everything
 * else (examples, pictures, the grammar).
 */
final class WordSheet {
    private WordSheet() {
    }

    /** The word's dictionary form and its entry: "trinke" → trinken, "Kollegen" → Kollege; null when none. */
    static Lookup find(String word, Lang lang, long now) {
        Lookup l = Lexicon.dictionary(word, lang, true, now);
        if (l != null) return l;
        // the first word of a sentence: "Danach", "Mit"
        String low = word.toLowerCase(Locale.ROOT);
        if (!low.equals(word)) {
            l = Lexicon.dictionary(low, lang, true, now);
            if (l != null && lang == Lang.EN) return l;
        }
        Lookup cap = l;
        for (String b : Lexicon.resolver().bases(word, lang)) {
            l = Lexicon.dictionary(b, lang, true, now);
            if (l != null) return l;
        }
        if (!low.equals(word)) for (String b : Lexicon.resolver().bases(low, lang)) {
            l = Lexicon.dictionary(b, lang, true, now);
            if (l != null) return l;
        }
        return cap;
    }

    static void show(Activity a, Ui ui, String word, Lang lang, String folder) {
        long now = System.currentTimeMillis();
        Lookup l = find(word, lang, now);
        String base = l == null ? word : l.query;
        if (lang == Lang.DE && l != null) base = Lexicon.germanCase(base);
        String shown = base;
        String subtitle = base.equalsIgnoreCase(word) ? lang.label : a.getString(R.string.form_of, word, lang.label);
        Sheet s = new Sheet(a, ui, shown, subtitle);
        String meaning = l == null ? "" : Notebook.summary(l);
        TextView m = ui.text(17, meaning.isEmpty() ? ui.sub : ui.text, Ui.REGULAR);
        m.setText(meaning.isEmpty() ? a.getString(R.string.word_no_offline) : meaning);
        m.setLineSpacing(0, 1.2f);
        Ui.bidi(m);
        m.setPadding(ui.dp(22), ui.dp(4), ui.dp(22), ui.dp(12));
        s.body.addView(m, Page.full());

        LinearLayout actions = new LinearLayout(a);
        actions.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(16));
        View listen = ui.actionPill(Icons.Kind.SPEAK, a.getString(R.string.listen));
        listen.setOnClickListener(v -> Speech.speak(a, shown, lang));
        actions.addView(listen, gap(ui));
        Notebook nb = Store.notebook(a);
        if (!meaning.isEmpty()) {
            boolean saved = nb.isSaved(lang, shown);
            LinearLayout save = ui.actionPill(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR,
                    a.getString(saved ? R.string.saved_word : R.string.save_word));
            save.setOnClickListener(v -> {
                if (nb.isSaved(lang, shown)) return;
                nb.save(lang, shown, meaning, folder, System.currentTimeMillis());
                Toast.makeText(a, folder.isEmpty() ? a.getString(R.string.saved_word)
                        : a.getString(R.string.saved_to, folder), Toast.LENGTH_SHORT).show();
                s.dismiss();
            });
            actions.addView(save, gap(ui));
        }
        View open = ui.actionPill(Icons.Kind.SEARCH, a.getString(R.string.open_translate));
        open.setOnClickListener(v -> {
            s.dismiss();
            a.startActivity(MainActivity.internal(a).putExtra(MainActivity.EXTRA_TEXT, shown)
                    .putExtra(MainActivity.EXTRA_LANG, lang.code).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        });
        actions.addView(open);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(actions);
        s.body.addView(hs, Page.full());
        s.show();
    }

    /**
     * Shows {@code text} in {@code t} with each word a tap to its meaning (this sheet). A tap beside the words
     * (after the end of a line, below the last one) is not a word's: it goes to the view's own click.
     */
    static void words(Activity a, Ui ui, TextView t, String text, Lang lang, String folder) {
        SpannableString s = new SpannableString(text);
        java.util.regex.Matcher m = WORD.matcher(text);
        while (m.find()) {
            String w = m.group();
            if (w.matches("\\d+")) continue;
            s.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) {
                    // the tap is a word's, not the sentence's (the view's own click, like showing a translation)
                    v.cancelPendingInputEvents();
                    show(a, ui, w.replace('’', '\''), lang, folder);
                }

                @Override public void updateDrawState(TextPaint p) {
                    p.setColor(ui.text);
                    p.setUnderlineText(false);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(s);
        t.setMovementMethod(Taps.INSTANCE);
        t.setHighlightColor(ui.accentSoft);
    }

    private static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /** Link taps only on the text itself: Android's own takes a tap after a line's end for its last word. */
    private static final class Taps extends LinkMovementMethod {
        static final Taps INSTANCE = new Taps();

        @Override public boolean onTouchEvent(TextView w, Spannable buf, MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) {
                Layout l = w.getLayout();
                if (l != null) {
                    float x = e.getX() - w.getTotalPaddingLeft() + w.getScrollX();
                    int y = (int) e.getY() - w.getTotalPaddingTop() + w.getScrollY();
                    int line = l.getLineForVertical(y);
                    if (y < 0 || y > l.getHeight() || x < l.getLineLeft(line) || x > l.getLineRight(line)) {
                        Selection.removeSelection(buf);
                        return false;
                    }
                }
            }
            return super.onTouchEvent(w, buf, e);
        }
    }

    private static LinearLayout.LayoutParams gap(Ui ui) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.rightMargin = ui.dp(8);
        return p;
    }
}
