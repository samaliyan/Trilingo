package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ImageView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongPredicate;

/**
 * Progress, in four parts. This week: the streak (days in a row with words or grammar, {@link Streak}) and the
 * last seven days as dots, this week's numbers, and the mistakes to practise (words and grammar, opening My
 * mistakes). Words: words learned and saved, words learned per level, and two charts of the last eight weeks —
 * words learned, and answers given — and the reviews coming in the next seven days. Grammar: the lessons done of the learning language, stars, lessons
 * mastered, grammar mistakes. Certificates: each level finished, with its date.
 */
public final class ProgressActivity extends Activity {
    private Ui ui;
    private Page page;
    private ScrollPlace place;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        page = new Page(this, ui, getString(R.string.progress));
        place = new ScrollPlace(page, saved);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        place.save(out);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!ui.isCurrent(this)) {                 // the look was changed in Settings meanwhile
            recreate();
            return;
        }
        fill();
        // the grammar lessons and word levels come with the lists: shown as soon as they are there
        if (Lexicon.grammar() == null) Lexicon.load(this, () -> runOnUiThread(() -> {
            if (!isDestroyed()) fill();
        }));
    }

    private void fill() {
        Notebook nb = Store.notebook(this);
        Progress p = nb.progress;
        GrammarProgress gp = Store.grammarProgress(this);
        Lang lang = Links.learning(this);
        long now = System.currentTimeMillis();
        place.keep();
        LinearLayout c = page.content;
        c.removeAllViews();

        // ---------------------------------------------------------------- the last 7 days
        // the dots and the numbers below are the last 7 days (today and the 6 before), not the calendar week:
        // said so, as the weekly goal's card (Monday to today) would otherwise seem to count other words
        c.addView(header(getString(R.string.progress_last_7_days)), Page.full(ui.dp(4), ui.dp(8)));
        LinearLayout top = box();
        int streak = Streak.combined(p, gp, now), best = Streak.bestCombined(p, gp, now);
        TextView big = ui.text(40, ui.accent, Ui.MEDIUM);
        big.setText(String.valueOf(streak));
        top.addView(big);
        TextView label = ui.text(16, ui.text, Ui.MEDIUM);
        label.setText(getResources().getQuantityString(R.plurals.streak_label, streak));
        top.addView(label);
        TextView bestT = ui.text(13, ui.sub, Ui.REGULAR);
        bestT.setText(getString(R.string.progress_best, best) + " · " + getString(R.string.progress_streak_note));
        top.addView(bestT, Page.full(ui.dp(2), ui.dp(12)));
        top.addView(weekDots(Streak.either(p, gp), now));
        top.setContentDescription(getResources().getQuantityString(R.plurals.streak_days, streak, streak) + ". "
                + getString(R.string.progress_best, best) + ". " + getString(R.string.progress_streak_note));
        c.addView(top, Page.full(0, ui.dp(12)));

        int acc = p.accuracy(now);
        c.addView(grid(new String[][]{
                {String.valueOf(p.week(now, Progress.REVIEWS, 0) + p.week(now, Progress.PRACTICE, 0)), getString(R.string.progress_answers)},
                {acc < 0 ? "–" : acc + "%", getString(R.string.progress_right)},
                {String.valueOf(p.week(now, Progress.SAVED, 0)), getString(R.string.progress_saved)},
                {String.valueOf(p.week(now, Progress.LEARNED, 0)), getString(R.string.progress_learned_week)},
        }), Page.full());

        // mistakes to practise → My mistakes
        int wordMistakes = Store.course(this).weak(lang).size(), grammarMistakes = gp.mistakeCount();
        c.addView(mistakesRow(wordMistakes, grammarMistakes), Page.full(0, ui.dp(4)));

        // weekly goal (Monday to Sunday) and last week's report
        c.addView(goalCard(p, now), Page.full(ui.dp(8), ui.dp(4)));

        // ---------------------------------------------------------------- words
        c.addView(header(getString(R.string.progress_words)), Page.full(ui.dp(18), ui.dp(8)));
        // the learner's own words and those of My class, a word that is in both once
        Notebook cls = Store.classWords(this);
        List<Notebook.Card> both = ClassWords.both(nb, cls), reviewed = new ArrayList<>();
        int learned = 0;
        for (Notebook.Card x : both) {
            if (x.interval >= 21) learned++;
            if (x.reps > 0) reviewed.add(x);
        }
        TextView total = ui.text(14, ui.sub, Ui.REGULAR);
        total.setText(getString(R.string.progress_total, learned, ClassWords.saved(nb, cls)));
        total.setLineSpacing(0, 1.25f);
        c.addView(total, Page.full(0, ui.dp(12)));
        // what is coming: the same day boundaries as the review itself
        int[] ahead = nb.forecast(now, 7);
        int week = Notebook.total(ahead);
        TextView coming = ui.text(14, ui.sub, Ui.REGULAR);
        coming.setText(getString(R.string.progress_forecast, ahead[0], ahead[1], week));
        c.addView(coming, Page.full(0, ui.dp(12)));
        // how well the words are kept (FSRS stability): well, fragile, and hard words won back this week
        MemoryStrength mem = MemoryStrength.of(reviewed, now);
        if (mem.well + mem.fragile + mem.rescued > 0) {
            TextView strength = ui.text(14, ui.text, Ui.REGULAR);
            strength.setText(getString(R.string.progress_memory, mem.well, mem.fragile, mem.rescued));
            strength.setLineSpacing(0, 1.25f);
            c.addView(strength, Page.full(0, ui.dp(2)));
            TextView note = ui.text(12, ui.sub, Ui.REGULAR);
            note.setText(R.string.progress_memory_note);
            note.setLineSpacing(0, 1.2f);
            c.addView(note, Page.full(0, ui.dp(12)));
        }
        c.addView(byLevel(lang), Page.full(0, ui.dp(12)));
        c.addView(chart(getString(R.string.progress_chart_learned), p.weeks(now, Progress.LEARNED, 8), now), Page.full(0, ui.dp(12)));
        List<Integer> answers = p.weeks(now, Progress.REVIEWS, 8);
        List<Integer> practice = p.weeks(now, Progress.PRACTICE, 8);
        for (int i = 0; i < answers.size(); i++) answers.set(i, answers.get(i) + practice.get(i));
        c.addView(chart(getString(R.string.progress_chart_answers), answers, now), Page.full(0, ui.dp(12)));
        if (week > 0) {
            List<Integer> days = new java.util.ArrayList<>();
            for (int v : ahead) days.add(v);
            c.addView(chart(getString(R.string.progress_chart_forecast), days, 0, getString(R.string.progress_today),
                    getString(R.string.progress_in_7_days), getString(R.string.progress_days_first_today)), Page.full(0, ui.dp(12)));
        }
        if (p.isEmpty()) {
            TextView none = ui.text(14, ui.sub, Ui.REGULAR);
            none.setText(R.string.progress_empty);
            none.setLineSpacing(0, 1.25f);
            c.addView(none, Page.full(ui.dp(4), ui.dp(12)));
        }
        TextView practise = ui.pill(getString(R.string.learn), true);
        practise.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, LearnActivity.class))));
        c.addView(practise, Page.full(ui.dp(4), 0));

        // ---------------------------------------------------------------- grammar
        Grammar g = Lexicon.grammar();
        List<Grammar.Lesson> lessons = g == null ? null : g.of(lang);
        c.addView(header(getString(R.string.progress_grammar)), Page.full(ui.dp(22), ui.dp(8)));
        if (lessons == null) {
            TextView wait = ui.text(14, ui.sub, Ui.REGULAR);
            wait.setText(R.string.loading);
            c.addView(wait, Page.full(0, ui.dp(12)));
        } else {
            GrammarProgress.Totals t = gp.totals(lessons);
            TextView which = ui.text(14, ui.sub, Ui.REGULAR);
            which.setText(getString(R.string.progress_grammar_lang, lang.label));
            c.addView(which, Page.full(0, ui.dp(8)));
            c.addView(grid(new String[][]{
                    {getString(R.string.progress_of, t.done, t.lessons), getString(R.string.progress_lessons_done)},
                    {getString(R.string.progress_of, t.stars, t.maxStars), getString(R.string.progress_stars)},
                    {String.valueOf(t.mastered), getString(R.string.progress_mastered)},
                    {String.valueOf(grammarMistakes), getString(R.string.progress_grammar_mistakes)},
            }), Page.full());
        }

        // ---------------------------------------------------------------- certificates
        c.addView(header(getString(R.string.progress_certificates)), Page.full(ui.dp(12), ui.dp(8)));
        List<GrammarProgress.Certificate> certs = lessons == null ? null : gp.certificates(lang, lessons);
        if (certs == null || certs.isEmpty()) {
            TextView none = ui.text(14, ui.sub, Ui.REGULAR);
            none.setText(certs == null ? R.string.loading : R.string.progress_certificates_none);
            none.setLineSpacing(0, 1.25f);
            c.addView(none, Page.full(0, ui.dp(20)));
        } else {
            for (GrammarProgress.Certificate cert : certs) c.addView(certificateRow(cert), Page.full(0, ui.dp(10)));
            c.addView(new View(this), Page.full(0, ui.dp(10)));
        }
    }

    /** A part's heading. */
    private TextView header(String text) {
        TextView h = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        h.setText(text);
        Ui.heading(h);
        return h;
    }

    /** Two rows of two numbers with their labels. */
    private View grid(String[][] cells) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int r = 0; r < cells.length / 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 2; k++) {
                String[] cell = cells[r * 2 + k];
                LinearLayout b = box();
                TextView n = ui.text(24, ui.text, Ui.MEDIUM);
                n.setText(cell[0]);
                b.addView(n);
                TextView t = ui.text(13, ui.sub, Ui.REGULAR);
                t.setText(cell[1]);
                b.addView(t);
                b.setContentDescription(cell[0] + " " + cell[1]);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                if (k > 0) lp.leftMargin = ui.dp(10);
                row.addView(b, lp);
            }
            grid.addView(row, Page.full(0, ui.dp(10)));
        }
        return grid;
    }

    /** "Mistakes to practise": words and grammar; opens My mistakes. */
    private View mistakesRow(int words, int grammar) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        ImageView i = new ImageView(this);
        i.setImageDrawable(Icons.of(Icons.Kind.PEN, ui.danger));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        t.setText(R.string.progress_mistakes);
        texts.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(words + grammar == 0 ? getString(R.string.progress_mistakes_none)
                : getString(R.string.progress_mistakes_split, getResources().getQuantityString(R.plurals.words_n, words, words), grammar));
        texts.addView(n);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        TextView count = ui.line(20, words + grammar == 0 ? ui.sub : ui.text, Ui.MEDIUM);
        count.setText(String.valueOf(words + grammar));
        r.addView(count);
        ImageView go = new ImageView(this);
        go.setImageDrawable(Icons.of(Icons.Kind.CHEVRON, ui.sub));
        go.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
        gp.leftMargin = ui.dp(6);
        r.addView(go, gp);
        r.setContentDescription(getString(R.string.progress_mistakes_desc, getResources().getQuantityString(R.plurals.words_n, words, words), grammar));
        r.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, MistakesActivity.class))));
        return r;
    }

    /** Words learned (written right at least once in Learn) per level, of the learning language. */
    private View byLevel(Lang lang) {
        LinearLayout b = box();
        TextView t = ui.lines(2, 14, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.progress_by_level, lang.label));
        b.addView(t);
        CourseThemes themes = Lexicon.themes();
        Map<String, Integer> by = Lexicon.levels(lang) == null ? java.util.Collections.emptyMap()
                : Store.course(this).learnedByLevel(lang, w -> {
                    String theme = themes == null ? null : themes.level(lang, w);       // taught there, whatever the word list says
                    return theme != null ? theme : Lexicon.level(w, lang);
                });
        StringBuilder desc = new StringBuilder(t.getText());
        if (by.isEmpty()) {
            TextView none = ui.text(13, ui.sub, Ui.REGULAR);
            none.setText(Lexicon.levels(lang) == null ? getString(R.string.loading) : getString(R.string.progress_by_level_none));
            none.setLineSpacing(0, 1.25f);
            b.addView(none, Page.full(ui.dp(6), 0));
            desc.append(". ").append(none.getText());
        }
        for (Map.Entry<String, Integer> e : by.entrySet()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = ui.lines(2, 14, ui.sub, Ui.REGULAR);
            String level = e.getKey(), title = Levels.name(level);
            name.setText(title.isEmpty() ? level : getString(R.string.progress_by_level_row, level, title));
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView n = ui.line(16, ui.text, Ui.MEDIUM);
            n.setText(String.valueOf(e.getValue()));
            row.addView(n);
            b.addView(row, Page.full(ui.dp(8), 0));
            desc.append(", ").append(name.getText()).append(": ").append(e.getValue());
        }
        b.setContentDescription(desc);
        return b;
    }

    /** A level's certificate: the medal, its name, the date and stars. Nothing to open. */
    private View certificateRow(GrammarProgress.Certificate cert) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.outline(GrammarViews.greenSoft(ui), GrammarViews.green(ui), 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        ImageView medal = new ImageView(this);
        medal.setImageDrawable(GrammarBadge.of(GrammarBadge.Kind.MEDAL, GrammarViews.green(ui)));
        medal.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(medal, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        String langName = getString(cert.lang == Lang.DE ? R.string.grammar_german : R.string.grammar_english);
        t.setText(getString(R.string.gx_cert_title, langName, cert.level));
        texts.addView(t);
        TextView d = ui.text(13, ui.sub, Ui.REGULAR);
        String date = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(new Date(cert.date));
        d.setText(getString(R.string.progress_cert_row, date, cert.stars, cert.maxStars));
        texts.addView(d);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        r.setContentDescription(t.getText() + ". " + d.getText());
        return r;
    }

    /**
     * The weekly goal of new words: how far this week is (a bar), what is left and the days left; last week's
     * numbers to compare; a tap changes the goal.
     */
    private View goalCard(Progress p, long now) {
        Store store = new Store(this);
        int goal = store.weekGoal();
        long monday = WeekGoal.monday(Progress.day(now));
        WeekGoal.Report week = WeekGoal.report(p, now, 0, goal), last = WeekGoal.report(p, now, 1, store.weekGoalFor(monday - 7));
        LinearLayout b = box();
        b.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        String head = goal > 0 ? getString(R.string.goal_progress, week.saved, goal) : getString(R.string.goal_none);
        t.setText(head);
        b.addView(t);
        String note;
        if (goal > 0) {
            View bar = new View(this) {
                @Override protected void onDraw(Canvas cv) {
                    Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
                    float h = getHeight(), w = getWidth();
                    pt.setColor(ui.line);
                    cv.drawRoundRect(new RectF(0, 0, w, h), h / 2, h / 2, pt);
                    pt.setColor(ui.accent);
                    float f = week.percent() / 100f;
                    if (f > 0) cv.drawRoundRect(new RectF(0, 0, Math.max(h, w * f), h), h / 2, h / 2, pt);
                }
            };
            bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(8));
            bp.topMargin = ui.dp(10);
            bp.bottomMargin = ui.dp(8);
            b.addView(bar, bp);
            long daysLeft = WeekGoal.monday(Progress.day(now)) + 6 - Progress.day(now);
            note = week.reached() ? getString(R.string.goal_reached)
                    : getResources().getQuantityString(R.plurals.goal_left, (int) daysLeft + 1, goal - week.saved, (int) daysLeft + 1);
        } else {
            note = getString(R.string.goal_set_hint);
        }
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(note);
        b.addView(n);
        String lastLine = "";
        if (!last.isEmpty()) {
            TextView l = ui.text(13, ui.sub, Ui.REGULAR);
            lastLine = lastWeek(this, last);
            l.setText(lastLine);
            l.setLineSpacing(0, 1.2f);
            b.addView(l, Page.full(ui.dp(6), 0));
        }
        b.setContentDescription(head + ". " + note + ". " + (lastLine.isEmpty() ? "" : lastLine + ". ") + getString(R.string.goal_change));
        b.setOnClickListener(Ui.once(v -> {
            String[] names = new String[WeekGoal.GOALS.length];
            int sel = 0;
            for (int i = 0; i < names.length; i++) {
                int g = WeekGoal.GOALS[i];
                names[i] = g == 0 ? getString(R.string.goal_off) : getResources().getQuantityString(R.plurals.goal_words, g, g);
                if (g == goal) sel = i;
            }
            new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                    .setTitle(R.string.goal_title)
                    .setSingleChoiceItems(names, sel, (d, i) -> {
                        store.setWeekGoal(WeekGoal.GOALS[i], monday);
                        d.dismiss();
                        fill();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        }));
        return b;
    }

    /** Last week in one line (the progress page and Monday's reminder): words, answers, right, days, the goal. */
    static String lastWeek(android.content.Context c, WeekGoal.Report last) {
        int acc = last.accuracy();
        return c.getString(R.string.goal_last_week, last.saved, last.answers, acc < 0 ? "–" : acc + "%", last.days)
                + (last.goal > 0 ? " · " + (last.reached() ? c.getString(R.string.goal_was_reached)
                : c.getString(R.string.goal_not_reached, last.goal)) : "");
    }

    private LinearLayout box() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 18));
        b.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        return b;
    }

    /** The last seven days: a filled dot for a day with words or grammar, the day's letter under it. */
    private View weekDots(LongPredicate active, long now) {
        LinearLayout row = new LinearLayout(this);
        long today = Progress.day(now);
        SimpleDateFormat f = new SimpleDateFormat("EEEEE", Locale.ENGLISH);
        for (int i = 6; i >= 0; i--) {
            long d = today - i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            View dot = new View(this);
            boolean on = active.test(d);
            dot.setBackground(on ? ui.roundFull(ui.accent, 12) : ui.outlineFull(ui.bg, ui.line, 12));
            col.addView(dot, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
            TextView t = ui.line(11, i == 0 ? ui.text : ui.sub, i == 0 ? Ui.MEDIUM : Ui.REGULAR);
            // the day's letter, from noon of that day in the phone's time zone
            long noon = d * Progress.DAY + Progress.DAY / 2 - java.util.TimeZone.getDefault().getOffset(now);
            t.setText(f.format(new Date(noon)));
            t.setGravity(Gravity.CENTER);
            col.addView(t, new LinearLayout.LayoutParams(ui.dp(22), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return row;
    }

    private View chart(String title, List<Integer> values, long now) {
        return chart(title, values, values.size() - 1, getString(R.string.progress_8_weeks_ago),
                getString(R.string.progress_last_7_days), getString(R.string.progress_weeks_oldest_first));
    }

    /** Bars of {@code values}, the one at {@code mark} in the accent colour, labelled at both ends. */
    private View chart(String title, List<Integer> values, int mark, String first, String last, String order) {
        LinearLayout b = box();
        TextView t = ui.lines(2, 14, ui.text, Ui.MEDIUM);
        t.setText(title);
        b.addView(t);
        Bars bars = new Bars(this, values, mark);
        b.addView(bars, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(150)));
        StringBuilder desc = new StringBuilder(title);
        for (int i = 0; i < values.size(); i++)
            desc.append(i == 0 ? ": " : ", ").append(values.get(i));
        b.setContentDescription(desc.append(" (").append(order).append(')'));
        LinearLayout labels = new LinearLayout(this);
        TextView a = ui.line(11, ui.sub, Ui.REGULAR);
        a.setText(first);
        labels.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView z = ui.line(11, ui.sub, Ui.REGULAR);
        z.setText(last);
        labels.addView(z);
        b.addView(labels, Page.full(ui.dp(4), 0));
        return b;
    }

    /** Bars with their numbers above; the marked one (this week, or today) in the accent colour. */
    private final class Bars extends View {
        private final List<Integer> values;
        private final int mark;
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG), num = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Bars(Context c, List<Integer> values, int mark) {
            super(c);
            this.values = values;
            this.mark = mark;
            num.setTextAlign(Paint.Align.CENTER);
            num.setTextSize(ui.dp(11));
            num.setColor(ui.sub);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas c) {
            int n = values.size();
            if (n == 0) return;
            int max = 1;
            for (int v : values) max = Math.max(max, v);
            float w = getWidth(), h = getHeight(), top = ui.dp(18), bottom = h - ui.dp(2);
            float slot = w / n, bw = Math.min(slot * 0.6f, ui.dp(28));
            for (int i = 0; i < n; i++) {
                int v = values.get(i);
                float cx = slot * i + slot / 2;
                float bh = v == 0 ? ui.dp(2) : Math.max(ui.dp(4), (bottom - top) * v / max);
                bar.setColor(i == mark ? ui.accent : ui.accentSoft);
                r.set(cx - bw / 2, bottom - bh, cx + bw / 2, bottom);
                c.drawRoundRect(r, ui.dp(6), ui.dp(6), bar);
                if (v > 0) c.drawText(String.valueOf(v), cx, bottom - bh - ui.dp(4), num);
            }
        }
    }
}
