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
import android.view.ViewGroup;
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

    /** What a story adds to a tapped word: its sentence's translation, the story's own key words, Play from here. */
    static final class Extra {
        /** The translation of the word's sentence (shown under the meaning), or null. */
        String translation;
        /** The story's key words: the word in lower case (without an article) → its meaning. */
        java.util.Map<String, String> glossary = java.util.Collections.emptyMap();
        /** Reads the story aloud from the word's sentence, or null. */
        Runnable playFrom;
        /** Told the word shown and its meaning when the sheet opens with a meaning (the words looked up). */
        java.util.function.BiConsumer<String, String> onLookup;
        /** The sentence the word was tapped in: kept with the word when it is saved (review "In a sentence"). */
        String sentence;
        /** The reader: whether the word is marked known, and how to change that (null: no such button). */
        Boolean known;
        java.util.function.Consumer<Boolean> setKnown;
        /** Told when the word was saved or marked (the reader colours it again). */
        Runnable onChange;
    }

    static void show(Activity a, Ui ui, String word, Lang lang, String folder) {
        show(a, ui, word, lang, folder, null);
    }

    static void show(Activity a, Ui ui, String word, Lang lang, String folder, Extra extra) {
        long now = System.currentTimeMillis();
        Lookup l = find(word, lang, now);
        String base = l == null ? word : l.query;
        if (lang == Lang.DE && l != null) base = Lexicon.germanCase(base);
        String meaning = l == null ? "" : Notebook.summary(l);
        if (meaning.isEmpty() && extra != null) {
            // not in the dictionary: the story's own key word (a name of a place, a word of the series)
            String g = extra.glossary.get(Stories.glossaryKey(word));
            if (g == null && l != null) g = extra.glossary.get(Stories.glossaryKey(l.query));
            if (g == null) for (String b : Lexicon.resolver().bases(word, lang)) {
                g = extra.glossary.get(Stories.glossaryKey(b));
                if (g != null) break;
            }
            if (g != null) meaning = g;
        }
        String shown = base;
        String subtitle = base.equalsIgnoreCase(word) ? lang.label : a.getString(R.string.form_of, word, lang.label);
        Sheet s = new Sheet(a, ui, shown, subtitle);
        if (extra != null && extra.onLookup != null && !meaning.isEmpty()) extra.onLookup.accept(shown, meaning);
        TextView m = ui.text(17, meaning.isEmpty() ? ui.sub : ui.text, Ui.REGULAR);
        m.setText(meaning.isEmpty() ? a.getString(R.string.word_no_offline) : meaning);
        m.setLineSpacing(0, 1.2f);
        Ui.bidi(m);
        m.setPadding(ui.dp(22), ui.dp(4), ui.dp(22), ui.dp(12));
        s.body.addView(m, Page.full());
        if (extra != null && extra.translation != null && !extra.translation.isEmpty()) {
            TextView tr = ui.text(15, ui.sub, Ui.REGULAR);
            tr.setText(extra.translation);
            tr.setLineSpacing(0, 1.2f);
            Ui.bidi(tr);
            tr.setBackground(ui.round(ui.surface, 14));
            tr.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            LinearLayout.LayoutParams tp = Page.full(0, ui.dp(14));
            tp.leftMargin = ui.dp(16);
            tp.rightMargin = ui.dp(16);
            s.body.addView(tr, tp);
        }

        // the actions wrap onto a second row on a narrow screen (none hidden off the side)
        PracticeActivity.Flow actions = new PracticeActivity.Flow(a, ui.dp(8));
        actions.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(16));
        View listen = ui.actionPill(Icons.Kind.SPEAK, a.getString(R.string.listen));
        listen.setOnClickListener(v -> Speech.speak(a, shown, lang));
        actions.addView(listen, gap(ui));
        if (extra != null && extra.playFrom != null) {
            View play = ui.actionPill(Icons.Kind.PLAY, a.getString(R.string.story_play_from_here));
            play.setOnClickListener(v -> {
                s.dismiss();
                extra.playFrom.run();
            });
            actions.addView(play, gap(ui));
        }
        if (extra != null && extra.sentence != null && (lang == Lang.DE || lang == Lang.EN)
                && Stories.words(extra.sentence).size() >= 2 && Stories.words(extra.sentence).size() <= 25) {
            // say the sentence after the voice, scored word by word
            View shadow = ui.actionPill(Icons.Kind.MIC, a.getString(R.string.shadow_this));
            String sentence = extra.sentence, tr = extra.translation;
            shadow.setOnClickListener(v -> {
                s.dismiss();
                a.startActivity(new android.content.Intent(a, ShadowingActivity.class)
                        .putExtra(ShadowingActivity.EXTRA_SENTENCE, sentence)
                        .putExtra(ShadowingActivity.EXTRA_MEANING, tr == null ? "" : tr)
                        .putExtra(ShadowingActivity.EXTRA_LANG, lang.code));
            });
            actions.addView(shadow, gap(ui));
        }
        Notebook nb = Store.notebook(a);
        String meant = meaning;
        if (!meaning.isEmpty()) {
            boolean saved = nb.isSaved(lang, shown);
            LinearLayout save = ui.actionPill(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR,
                    a.getString(saved ? R.string.saved_word : R.string.save_word));
            save.setOnClickListener(v -> {
                if (nb.isSaved(lang, shown)) return;
                nb.save(lang, shown, meant, folder, System.currentTimeMillis());
                if (extra != null && extra.sentence != null && !extra.sentence.isEmpty())
                    nb.setExample(nb.get(lang, shown), extra.sentence, extra.translation);
                if (extra != null && extra.onChange != null) extra.onChange.run();
                Toast.makeText(a, folder.isEmpty() ? a.getString(R.string.saved_word)
                        : a.getString(R.string.saved_to, folder), Toast.LENGTH_SHORT).show();
                s.dismiss();
            });
            actions.addView(save, gap(ui));
        }
        if (extra != null && extra.setKnown != null && extra.known != null) {
            boolean k = extra.known;
            LinearLayout kn = ui.actionPill(k ? Icons.Kind.CLOSE : Icons.Kind.CHECK,
                    a.getString(k ? R.string.reader_not_known : R.string.reader_i_know));
            kn.setOnClickListener(v -> {
                extra.setKnown.accept(!k);
                if (extra.onChange != null) extra.onChange.run();
                s.dismiss();
            });
            actions.addView(kn, gap(ui));
        }
        View open = ui.actionPill(Icons.Kind.SEARCH, a.getString(R.string.open_translate));
        open.setOnClickListener(v -> {
            s.dismiss();
            a.startActivity(MainActivity.internal(a).putExtra(MainActivity.EXTRA_TEXT, shown)
                    .putExtra(MainActivity.EXTRA_LANG, lang.code).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        });
        actions.addView(open, gap(ui));
        s.body.addView(actions, Page.full());
        s.show();
    }

    /**
     * Shows {@code text} in {@code t} with each word a tap to its meaning (this sheet). A tap beside the words
     * (after the end of a line, below the last one) is not a word's: it goes to the view's own click.
     */
    static void words(Activity a, Ui ui, TextView t, String text, Lang lang, String folder) {
        words(a, ui, t, text, lang, (w, at) -> show(a, ui, w, lang, folder));
    }

    /** A word tapped in a text, with where it starts in the text. */
    interface OnWord {
        void tapped(String word, int at);
    }

    /** As above, a tapped word going to {@code onWord} (with its place, e.g. to know its sentence). */
    static void words(Activity a, Ui ui, TextView t, String text, Lang lang, OnWord onWord) {
        SpannableString s = new SpannableString(text);
        java.util.regex.Matcher m = WORD.matcher(text);
        while (m.find()) {
            String w = m.group();
            if (w.matches("\\d+")) continue;
            int at = m.start();
            s.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) {
                    // the tap is a word's, not the sentence's (the view's own click, like showing a translation)
                    v.cancelPendingInputEvents();
                    onWord.tapped(w.replace('’', '\''), at);
                }

                @Override public void updateDrawState(TextPaint p) {
                    p.setColor(ui.text);
                    p.setUnderlineText(false);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(s, TextView.BufferType.SPANNABLE);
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

    private static ViewGroup.LayoutParams gap(Ui ui) {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
