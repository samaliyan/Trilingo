package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * All the words of a group ("Colors": red, blue, …) in the three languages, the looked-up one marked.
 * Tapping a word looks it up, in the language of the sheet ("Hand" of a German group is German).
 */
final class TopicSheet {
    private TopicSheet() { }

    static void show(Activity a, Ui ui, Topics.Topic t, Topics.Word current, Lang lang,
                     java.util.function.BiConsumer<String, Lang> open) {
        String title = t.name.get(Lang.EN);
        String sub = lang == Lang.EN ? null : t.name.get(lang);
        Sheet sheet = new Sheet(a, ui, title, sub);
        TextView count = ui.line(13, ui.sub, Ui.REGULAR);
        count.setText(a.getString(R.string.topic_count, t.words.size()));
        count.setPadding(ui.dp(4), 0, 0, ui.dp(8));
        sheet.body.addView(count);
        for (Topics.Word w : t.words) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            boolean here = w == current;
            row.setBackground(ui.ripple(ui.round(here ? ui.accentSoft : ui.surface, 14), 14));
            row.setClickable(true);
            row.setFocusable(true);
            if (t.kind == Topics.Kind.COLOR) {
                View dot = new View(a);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                try {
                    g.setColor(Color.parseColor(w.extra));
                } catch (RuntimeException e) {
                    g.setColor(ui.line);
                }
                g.setStroke(ui.dp(1), ui.line);
                dot.setBackground(g);
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ui.dp(26), ui.dp(26));
                dp.rightMargin = ui.dp(12);
                row.addView(dot, dp);
            }
            LinearLayout texts = new LinearLayout(a);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView main = ui.line(17, here ? ui.accent : ui.text, here && ui.plainAccent() ? Ui.BOLD : Ui.MEDIUM);
            main.setText(w.in(lang));
            Ui.bidi(main);
            texts.addView(main);
            StringBuilder others = new StringBuilder();
            java.util.List<Lang> langs = Shown.of(lang, new Store(a).shownTranslations());
            for (Lang o : Lang.values()) {
                if (!langs.contains(o)) continue;
                if (others.length() > 0) others.append("  ·  ");
                others.append(w.in(o));
            }
            TextView rest = ui.line(13, ui.sub, Ui.REGULAR);
            rest.setText(others);
            Ui.bidi(rest);
            texts.addView(rest);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            // no speaker once the voice is known to lack the language
            // of two forms ("عمو / دایی") only the first is read, with its article (der Onkel), without a note («(جمع)»)
            if (Speech.canSpeak(lang)) row.addView(ui.speakButton(Topics.spoken(Topics.forms(w.in(lang))[0]), lang), ui.speakParams());
            row.setOnClickListener(v -> {
                sheet.dismiss();
                open.accept(w.bare(lang), lang);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = ui.dp(6);
            sheet.body.addView(row, lp);
        }
        sheet.show();
    }
}
