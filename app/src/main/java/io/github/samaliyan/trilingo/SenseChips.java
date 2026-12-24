package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** "Which meaning?": the meanings of a word as chips, on the Translate page and in the small window. */
final class SenseChips {
    private SenseChips() {
    }

    interface Choice {
        void choose(Senses.Option o, View chip);
    }

    /** The row for {@code l}, or null when the word has one meaning; {@code known}: only meanings that need no internet. */
    static View row(Activity a, Ui ui, Lookup l, Set<Lang> shown, boolean known, Choice choice) {
        List<Senses.Option> options = Lexicon.senses(l);
        if (known) for (Senses.Option o : options) if (!Senses.complete(l, words(o))) return null;
        // in a language that is shown (Settings, Translations shown): Haus without Persian is house · building
        Set<Lang> langs = Shown.langs(l, shown);
        // shown as chosen only when the translation on screen is that meaning (a phrasal verb's English
        // meanings are not chosen until tapped: "put on" first shows قرار دادن, which is none of them)
        java.util.function.Predicate<Senses.Option> chosen = o -> Senses.shown(l, o);
        Map<String, Senses.Option> chips = Senses.chips(l, options, langs, chosen);
        if (chips.size() < 2) return null;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView h = ui.line(12, ui.sub, Ui.MEDIUM);
        h.setText(R.string.which_meaning);
        box.addView(h);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        row.setBaselineAligned(false);                 // a chip of two lines beside one of one: both whole, of one height
        for (Map.Entry<String, Senses.Option> chip : chips.entrySet()) {
            Senses.Option o = chip.getValue();
            String label = text(l, o, chip.getKey(), langs);
            boolean on = chosen.test(o);
            TextView c = ui.lines(2, 15, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            if (o.hint.isEmpty()) c.setText(label);
            else {
                // "in" says little by itself: under it, smaller, which one it is (داخل)
                android.text.SpannableStringBuilder two = new android.text.SpannableStringBuilder(label).append('\n');
                int from = two.length();
                two.append(o.hint);
                two.setSpan(new android.text.style.RelativeSizeSpan(0.8f), from, two.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                c.setText(two);
                label = label + " (" + o.hint + ")";
            }
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(48));                 // drawn 44dp
            c.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            c.setBackground(ui.touchInset(on ? ui.ripple(ui.round(ui.accent, 22), 22) : ui.ripple(ui.outline(ui.bg, ui.line, 22), 22), 2));
            c.setContentDescription(a.getString(on ? R.string.meaning_chosen_desc : R.string.meaning_choose_desc, label));
            c.setSelected(on);
            if (!on) c.setOnClickListener(v -> choice.choose(o, c));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.rightMargin = ui.dp(8);
            row.addView(c, lp);
        }
        hs.addView(row);
        box.addView(hs, Page.full(ui.dp(6), 0));
        return box;
    }

    /** The words of a meaning whose words are known without asking a service. */
    static Map<Lang, String> words(Senses.Option o) {
        Map<Lang, String> by = new java.util.EnumMap<>(o.known);
        by.put(o.lang, o.label);
        return by;
    }

    /** "door · die Tür": a Persian word's meaning in both languages, so that the German is chosen too; a word they share once ("in"). */
    private static String text(Lookup l, Senses.Option o, String label, Set<Lang> langs) {
        String de = o.known.get(Lang.DE);
        if (l.source != Lang.FA || de == null || o.lang != Lang.EN || !langs.contains(Lang.DE) || !langs.contains(Lang.EN)) return label;
        // (with the article of this meaning: der See, die See)
        Nouns.Info n = ShownNoun.of(Senses.choose(l, o, words(o), o.label), de, Lexicon.nouns());
        String german = n == null ? de : n.named(de);
        return german.equals(label) ? label : label + " \u00B7 " + german;
    }
}
