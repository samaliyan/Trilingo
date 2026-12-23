package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pieces shared by the Grammar screen, the lesson screen and the "Grammar" panel of a looked-up word. */
final class GrammarViews {
    private GrammarViews() { }

    static final String[] EXPLAIN_NAMES = {"Persian", "English", "German"};

    static String explainName(Lang l) {
        return EXPLAIN_NAMES[l == Lang.FA ? 0 : l == Lang.EN ? 1 : 2];
    }

    /** "German · A1 · Verbs" */
    static String meta(Grammar.Lesson l, boolean withLanguage) {
        String s = l.level + " · " + Grammar.categoryName(l.cat, Lang.EN);
        return withLanguage ? (l.lang == Lang.DE ? "German" : "English") + " · " + s : s;
    }

    /** Persian text is set right-to-left (and right-aligned) even when it starts with a German or English word. */
    static void direction(TextView t, Lang lang) {
        if (lang == Lang.FA) {
            t.setTextDirection(View.TEXT_DIRECTION_RTL);
            t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            t.setGravity(Gravity.RIGHT);
        } else {
            t.setTextDirection(View.TEXT_DIRECTION_LTR);
            t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            t.setGravity(Gravity.LEFT);
        }
    }

    /** Sets text in a language: Persian right-to-left with its German/English words kept intact (see Grammar.isolateLatin). */
    static void show(TextView t, String text, Lang lang) {
        t.setText(lang == Lang.FA ? Grammar.isolateLatin(text) : text);
        direction(t, lang);
    }

    /**
     * An explanation of the app (a rule, a reason, a tip): right to left as a whole when it is Persian, also when it
     * starts with a German word or an ending ("-en …"), its Latin words kept in their own order.
     */
    static void explain(TextView t, String text) {
        show(t, text, Text.hasPersian(text) ? Lang.FA : Lang.EN);
    }

    /**
     * An explanation with German or English in it: in Persian each example stands on left-to-right lines of its
     * own, in {@code accent} (see {@link Prose#readable}); in English or German as it is.
     */
    static void prose(TextView t, String text, Lang lang, int accent) {
        if (lang != Lang.FA) {
            show(t, text, lang);
            return;
        }
        StringBuilder b = new StringBuilder();
        for (String p : text.split("\n", -1)) {
            if (b.length() > 0) b.append('\n');
            if (!p.isEmpty()) b.append(Prose.readable(p));
        }
        android.text.SpannableString s = new android.text.SpannableString(b);
        for (int from = 0, to; from < b.length(); from = to + 1) {
            to = b.indexOf("\n", from);
            if (to < 0) to = b.length();
            if (to > from && b.charAt(from) == Prose.LRM) s.setSpan(new android.text.style.ForegroundColorSpan(accent), from, to, 0);
        }
        t.setText(s);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        t.setGravity(Gravity.START);
    }

    /** A lesson in a list: its title in the explanation language, level and topic below, an arrow on the right. */
    static View row(Activity a, Ui ui, Grammar.Lesson l, Lang explain, boolean withLanguage, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(8), ui.dp(12));
        row.setMinimumHeight(ui.dp(64));
        row.setBackground(ui.ripple(ui.round(ui.surface, 16), 16));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = ui.text(16, ui.text, Ui.MEDIUM);
        show(title, l.title(explain), explain);
        title.setLineSpacing(0, 1.15f);
        texts.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView sub = ui.lines(2, 13, ui.sub, Ui.REGULAR);
        sub.setText(meta(l, withLanguage));
        direction(sub, explain);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = ui.dp(4);
        texts.addView(sub, sp);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView arrow = new ImageView(a);
        arrow.setImageDrawable(Icons.of(Icons.Kind.CHEVRON, ui.sub));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
        ap.leftMargin = ui.dp(8);
        row.addView(arrow, ap);
        row.setContentDescription(Ui.marked(l.title(explain) + ", " + meta(l, true)));
        row.setOnClickListener(Ui.once(click));            // a quick second tap opens no second lesson
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    /** Small label above a group of lessons ("A1 · Beginner"). */
    static TextView header(Activity a, Ui ui, String text) {
        TextView h = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        h.setText(text);
        Ui.heading(h);
        h.setAllCaps(true);
        h.setLetterSpacing(0.06f);
        h.setPadding(ui.dp(6), ui.dp(16), ui.dp(6), ui.dp(8));
        return h;
    }

    /** Pill in the top bar that shows and changes the explanation language. */
    static TextView explainButton(Activity a, Ui ui, Store store, Runnable changed) {
        TextView b = ui.pill(explainName(store.explainLang()), false);
        b.setMinHeight(ui.dp(48));
        b.setContentDescription(a.getString(R.string.explain_in_desc, explainName(store.explainLang())));
        b.setOnClickListener(v -> {
            int cur = store.explainLang() == Lang.FA ? 0 : store.explainLang() == Lang.EN ? 1 : 2;
            new AlertDialog.Builder(a, ui.dialogTheme())
                    .setTitle(R.string.explain_in)
                    .setSingleChoiceItems(EXPLAIN_NAMES, cur, (d, i) -> {
                        d.dismiss();
                        store.setExplainLang(Grammar.EXPLAIN[i]);
                        b.setText(EXPLAIN_NAMES[i]);
                        b.setContentDescription(a.getString(R.string.explain_in_desc, EXPLAIN_NAMES[i]));
                        changed.run();
                    })
                    .show();
        });
        return b;
    }

    /** Opens a lesson as cards. */
    static void open(Activity a, Grammar.Lesson l) {
        a.startActivity(new Intent(a, LessonActivity.class).putExtra(LessonActivity.EXTRA_ID, l.id));
    }

    /** Opens a lesson's review: its questions again. */
    static void openReview(Activity a, Grammar.Lesson l) {
        a.startActivity(new Intent(a, LessonActivity.class).putExtra(LessonActivity.EXTRA_ID, l.id)
                .putExtra(LessonActivity.EXTRA_REVIEW, true));
    }

    // ------------------------------------------------------------------ after a wrong answer

    /**
     * Under a wrong answer, in the explanation language: why the right answer is right ({@link GrammarWhy}, may be
     * null) and the lesson's note on this mistake ({@link CommonMistake}, may be null; a summary line comes under
     * the summary's title). Nothing is added when both are null.
     */
    static void afterWrong(Activity a, Ui ui, LinearLayout into, String why, Lang explain, CommonMistake.Note note) {
        if (why != null && !why.isEmpty()) {
            TextView w = ui.text(15, ui.text, Ui.MEDIUM);
            show(w, why, explain);
            w.setLineSpacing(0, explain == Lang.FA ? 1.4f : 1.25f);
            w.setTextIsSelectable(true);
            into.addView(w, Page.full(ui.dp(8), 0));
        }
        if (note == null || note.text.isEmpty()) return;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(orangeSoft(ui), 12));
        box.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        if (note.summary) {
            TextView h = ui.text(13, orangeText(ui), Ui.MEDIUM);
            show(h, Grammar.summaryTitle(note.lang), note.lang);
            box.addView(h, Page.full());
        }
        TextView t = ui.text(14, orangeText(ui), Ui.REGULAR);
        show(t, note.text, note.lang);
        t.setLineSpacing(0, note.lang == Lang.FA ? 1.45f : 1.3f);
        t.setTextIsSelectable(true);
        box.addView(t, Page.full(note.summary ? ui.dp(4) : 0, 0));
        into.addView(box, Page.full(ui.dp(8), 0));
    }

    /** {@link #afterWrong} for {@code q} answered {@code given}: its why and its lesson's note (null lesson: none). */
    static void afterWrong(Activity a, Ui ui, LinearLayout into, Exercises.Question q, Grammar.Lesson lesson, String given,
                           Lang explain) {
        String why = q == null ? null : GrammarWhy.of(q, given, explain);
        String right = q == null ? "" : q.type == Exercises.Question.CHOICE || q.type == Exercises.Question.ARTICLE
                ? Exercises.spoken(q) : q.right();
        CommonMistake.Note note = CommonMistake.note(lesson, explain, right, given, q == null ? "" : q.right());
        // a reason of its own says it better than a line of the summary
        if (why != null && note != null && note.summary) note = null;
        afterWrong(a, ui, into, why, explain, note);
    }

    // ------------------------------------------------------------------ colours of the lessons (light / dark)

    static int green(Ui ui) {
        return ui.dark ? 0xFF4ADE80 : 0xFF15803D;
    }

    static int greenSoft(Ui ui) {
        return ui.dark ? 0xFF13291C : 0xFFF0FDF4;
    }

    static int redSoft(Ui ui) {
        return ui.dark ? 0xFF2E1616 : 0xFFFEF2F2;
    }

    /** The highlighted key part of an example. */
    static int orange(Ui ui) {
        return ui.dark ? 0xFFFB923C : 0xFFC2410C;
    }

    static int orangeSoft(Ui ui) {
        return ui.dark ? 0xFF2B1C10 : 0xFFFFF7ED;
    }

    static int orangeLine(Ui ui) {
        return ui.dark ? 0xFF7C3A12 : 0xFFFED7AA;
    }

    static int orangeText(Ui ui) {
        return ui.dark ? 0xFFFDBA74 : 0xFF7C2D12;
    }

    /**
     * {@code text} with the parts {@code spans} ({start, end}) highlighted: orange and bold, or on a card in the
     * accent colour ({@code onAccent}) dark text on a light yellow marker.
     */
    static CharSequence highlight(Ui ui, String text, java.util.List<int[]> spans, boolean onAccent) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(text);
        for (int[] s : spans) {
            int from = Math.max(0, Math.min(text.length(), s[0])), to = Math.max(from, Math.min(text.length(), s[1]));
            if (to <= from) continue;
            if (onAccent) {
                b.setSpan(new android.text.style.BackgroundColorSpan(0xFFFDE68A), from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.setSpan(new android.text.style.ForegroundColorSpan(0xFF111827), from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                b.setSpan(new android.text.style.ForegroundColorSpan(orange(ui)), from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return b;
    }

    /**
     * "My order is right too" under a wrong order: German often allows more than one (Ich gehe heute mit Anna ins
     * Kino / Ich gehe mit Anna heute ins Kino), and the app knows only the lesson's.
     */
    static void mineRight(Activity a, Ui ui, LinearLayout into, Runnable action) {
        TextView mine = ui.pill(a.getString(R.string.order_mine_right), false);
        mine.setTag("mine");
        mine.setOnClickListener(Ui.once(v -> action.run()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(12);
        into.addView(mine, lp);
    }
}
