package io.github.samaliyan.trilingo;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * An example sentence for a word from the app's own sentences (offline), as the word of the day's card shows
 * it, also on the back of a review card: found in the background (see {@link SentenceFinder}), and the box that
 * shows it, the word in bold and its meaning in the explanation language below.
 */
final class DayExample {
    private DayExample() {
    }

    /**
     * The example for {@code forms} (the word first); with {@code verb} also for the forms of the word's
     * conjugation. Off the main thread, once the content is loaded ({@link Content#load}).
     */
    static SentenceFinder.Found search(Lang lang, String level, List<String> forms, boolean verb) {
        List<List<Stories.Line>> sources = SentenceFinder.cachedSources(Content.phrases(), Content.dialogues(),
                Content.stories(lang), lang, level);
        List<String> all = new ArrayList<>(forms);
        if (verb) all.addAll(WordOfDay.verbForms(Conjugation.of(lang, forms.get(0))));
        return SentenceFinder.find(all, sources);
    }

    /** Gives the found example (also one with no sentence) on the main thread; nothing when the search failed. */
    interface Done {
        void found(SentenceFinder.Found f);
    }

    /**
     * The example for a word: at once from the cache when looked for before (then {@code done} is called before
     * this returns), else found in the background, {@code forms} made there too (they may use the word lists).
     * The result is kept in the cache per {@code key} ({@link SentenceFinder#key}). Main thread only.
     */
    static void find(Context c, String key, Lang lang, String level, java.util.concurrent.Callable<List<String>> forms, Done done) {
        SentenceFinder.Found kept = SentenceFinder.cached(key);
        if (kept != null) {
            done.found(kept);
            return;
        }
        Content.load(c, () -> Net.run(() -> {
            List<String> f = forms.call();
            if (f == null || f.isEmpty()) return new SentenceFinder.Found(null, f);
            try {
                return search(lang, level, f, false);
            } catch (OutOfMemoryError | StackOverflowError e) {
                return null;                              // given up: looked for again next time
            }
        }, (r, err) -> {
            if (r == null) return;
            SentenceFinder.keep(key, r);
            done.found(r);
        }));
    }

    /**
     * Fills {@code box} with the sentence (the first of {@code forms} in it in bold) and its meaning in
     * {@code explain} (English explained in English: Persian, {@link Lang#translation}; else the third language's when
     * it has no Persian). {@code centered}: as on the
     * back of a review card (centred, both in the secondary colour, a little more space between lines);
     * else as on a lesson's word. Gives the meaning shown ("" for none).
     */
    static String fill(Ui ui, LinearLayout box, Stories.Line e, List<String> forms, Lang learning, Lang explain, boolean centered) {
        return fill(ui, box, e, forms, learning, explain, centered, 0);
    }

    /** As above; on the word of the day's card (its colours) larger, the word with a line of the colour {@code under} (0: none). */
    static String fill(Ui ui, LinearLayout box, Stories.Line e, List<String> forms, Lang learning, Lang explain, boolean centered, int under) {
        box.removeAllViews();
        TextView s = ui.text(ui.strong ? 17 : 15, centered ? ui.sub : ui.text, Ui.REGULAR);
        android.text.SpannableString t = new android.text.SpannableString(e.text);
        int[] at = WordOfDay.place(e.text, forms);
        if (at != null) {
            t.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at[0], at[1], 0);
            if (under != 0) t.setSpan(new UnderSpan(under, ui.dp(2)), at[0], at[1], 0);
        }
        s.setText(t);
        s.setTextLocale(learning == Lang.DE ? Locale.GERMAN : Locale.ENGLISH);
        if (centered) center(s);
        box.addView(s);
        explain = Lang.translation(explain, learning);
        String meaning = e.meaning(explain);
        Lang shown = explain == Lang.FA || e.other.isEmpty() ? Lang.FA : learning == Lang.DE ? Lang.EN : Lang.DE;
        if (meaning.isEmpty() && !e.other.isEmpty()) {             // no Persian: the third language's
            meaning = e.other;
            shown = learning == Lang.DE ? Lang.EN : Lang.DE;
        }
        if (!meaning.isEmpty()) {
            TextView m = ui.text(ui.strong ? 15 : centered ? 14 : 13, ui.sub, Ui.REGULAR);
            m.setText(meaning);
            if (shown == Lang.FA) Ui.bidi(m);
            if (centered) center(m);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.topMargin = ui.dp(centered || ui.strong ? 4 : 2);
            box.addView(m, mp);
        }
        if (centered) {
            // read as one: the sentence, then its meaning
            for (int i = 0; i < box.getChildCount(); i++) box.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            box.setFocusable(true);
            box.setContentDescription(e.text + (meaning.isEmpty() ? "" : ". " + meaning));
        }
        return meaning;
    }

    private static void center(TextView t) {
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setLineSpacing(0, 1.2f);
    }
}
