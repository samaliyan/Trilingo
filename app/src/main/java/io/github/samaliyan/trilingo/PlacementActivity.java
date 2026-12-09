package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * "Find my level": about 15 grammar questions from A1 up to B2, two to four per level ({@link Placement}),
 * from different lessons of each level. The result becomes the learner's level of that language (Learn's path
 * follows it, {@link Profile#setLevel}), can mark the grammar lessons of the levels passed as known (done,
 * without stars) and starts the first lesson of the level.
 */
public final class PlacementActivity extends Activity {
    /** The language to test ("de" or "en"); missing: the Grammar reference's language. */
    static final String EXTRA_LANG = "lang";

    private Ui ui;
    private Page page;
    private Store store;
    private GrammarProgress progress;
    private Lang lang, explain;
    private Exercises exercises;
    private Placement test;
    private final Random random = new Random();
    /** Lessons already asked (one question per lesson while the level has others). */
    private final Set<String> asked = new HashSet<>();
    /** The result of this test was made the learner's level (once per test). */
    private boolean levelSet;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        progress = Store.grammarProgress(this);
        explain = store.explainLang();
        Lang l = Lang.of(getIntent().getStringExtra(EXTRA_LANG));
        lang = l == Lang.EN ? Lang.EN : l == Lang.DE ? Lang.DE : store.grammarLang();
        page = new Page(this, ui, getString(R.string.gx_find_level));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (!isDestroyed()) intro();
        }));
    }

    private List<Grammar.Lesson> all() {
        return Lexicon.grammar().of(lang);
    }

    private void intro() {
        if (Lexicon.grammar() == null) return;
        test = null;
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(R.string.gx_find_level);
        TextView t = ui.text(20, ui.text, Ui.MEDIUM);
        t.setText(R.string.gx_placement_title);
        c.addView(t, Page.full(ui.dp(8), 0));
        TextView n = ui.text(15, ui.sub, Ui.REGULAR);
        n.setText(R.string.gx_placement_note);
        n.setLineSpacing(0, 1.3f);
        c.addView(n, Page.full(ui.dp(8), 0));
        TextView fa = ui.text(15, ui.sub, Ui.REGULAR);
        fa.setText(R.string.gx_placement_note_fa);
        fa.setLineSpacing(0, 1.4f);
        Ui.bidi(fa);
        c.addView(fa, Page.full(ui.dp(8), 0));
        // which language
        LinearLayout langs = new LinearLayout(this);
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            boolean on = l == lang;
            String name = getString(l == Lang.DE ? R.string.grammar_german : R.string.grammar_english);
            TextView chip = ui.line(15, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            chip.setText(name);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(ui.dp(44));
            chip.setPadding(ui.dp(18), 0, ui.dp(18), 0);
            chip.setBackground(on ? ui.ripple(ui.round(ui.accent, 22), 22) : ui.ripple(ui.outline(ui.bg, ui.line, 22), 22));
            chip.setContentDescription(getString(R.string.grammar_tab_desc, name));
            chip.setSelected(on);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> {
                lang = l;
                intro();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            langs.addView(chip, lp);
        }
        c.addView(langs, Page.full(ui.dp(18), ui.dp(18)));
        TextView start = ui.pill(getString(R.string.gx_placement_start), true);
        start.setOnClickListener(v -> begin());
        c.addView(start, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
    }

    private void begin() {
        Grammar g = Lexicon.grammar();
        if (g == null) return;
        exercises = new Exercises(g, Lexicon.nouns(), Lexicon.germanLevels(), Lexicon.words(Lang.DE), random)
                    // this screen shows tap answers only (GrammarQuiz): no typing, listening or transform cards
                    .allow(Exercises.Question.CHOICE, Exercises.Question.ORDER, Exercises.Question.ARTICLE);
        test = new Placement();
        asked.clear();
        levelSet = false;
        next();
    }

    @Override public void onBackPressed() {
        if (test != null && !test.over()) {          // Back in the test: to the start
            intro();
            return;
        }
        super.onBackPressed();
    }

    /** A question of the current level: from a lesson of it not asked yet, with practice questions first. */
    private Exercises.Question question(String level) {
        List<Grammar.Lesson> ls = Placement.of(all(), level);
        Collections.shuffle(ls, random);
        List<Grammar.Lesson> order = new ArrayList<>();
        for (Grammar.Lesson l : ls) if (!asked.contains(l.id) && exercises.hasPractice(l)) order.add(l);
        for (Grammar.Lesson l : ls) if (!asked.contains(l.id) && !order.contains(l)) order.add(l);
        for (Grammar.Lesson l : ls) if (!order.contains(l)) order.add(l);
        for (Grammar.Lesson l : order) {
            List<Exercises.Question> qs = exercises.practice(l, 1);
            if (qs.isEmpty()) continue;
            asked.add(l.id);
            return qs.get(0);
        }
        return null;
    }

    private void next() {
        while (!test.over()) {
            Exercises.Question q = question(test.level());
            if (q == null) {
                test.noQuestions();
                break;
            }
            show(q);
            return;
        }
        result();
    }

    private void show(Exercises.Question q) {
        LinearLayout c = page.content;
        c.removeAllViews();
        int n = test.answered() + 1;
        page.title.setText(getString(R.string.gx_placement_progress, n));
        TextView lv = ui.text(13, ui.accent, Ui.MEDIUM);
        lv.setText(getString(R.string.gx_placement_level, test.level(), Grammar.levelName(test.level(), explain)));
        c.addView(lv, Page.full(0, ui.dp(10)));
        TextView next = ui.pill(getString(R.string.gx_next), true);
        next.setVisibility(View.GONE);
        LinearLayout card = GrammarQuiz.card(this, ui, q, getString(R.string.question_n, n), null, explain, (ok, given, correct) -> {
            test.answer(ok);
            next.setVisibility(View.VISIBLE);
            page.scroll.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, next.getBottom() + ui.dp(16) - page.scroll.getHeight())));
        });
        c.addView(card, Page.full(0, ui.dp(14)));
        Feel.appear(card);
        next.setOnClickListener(v -> next());
        c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
    }

    private void result() {
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(R.string.gx_find_level);
        String level = test.suggested();
        List<Grammar.Lesson> all = all();
        Grammar.Lesson start = Placement.start(all, level, progress);
        if (start == null && "C1".equals(level)) start = Placement.start(all, "B2", progress);
        TextView head = ui.text(14, ui.sub, Ui.MEDIUM);
        head.setText(R.string.gx_placement_your_level);
        head.setGravity(Gravity.CENTER);
        c.addView(head, Page.full(ui.dp(24), 0));
        TextView big = ui.text(40, ui.accent, Ui.MEDIUM);
        big.setText(level);
        big.setGravity(Gravity.CENTER);
        big.setContentDescription(getString(R.string.gx_placement_your_level) + " " + level);
        c.addView(big, Page.full(ui.dp(4), 0));
        TextView name = ui.text(16, ui.text, Ui.REGULAR);
        name.setText(Grammar.levelName(level, explain));
        name.setGravity(Gravity.CENTER);
        c.addView(name, Page.full(0, 0));
        TextView detail = ui.text(14, ui.sub, Ui.REGULAR);
        List<String> passed = test.passedLevels();
        detail.setText(passed.isEmpty() ? getString(R.string.gx_placement_none_passed)
                : getString(R.string.gx_placement_passed, String.join(", ", passed)));
        detail.setGravity(Gravity.CENTER);
        detail.setLineSpacing(0, 1.25f);
        c.addView(detail, Page.full(ui.dp(12), 0));
        // the result is the learner's level: Learn's path (words and grammar) follows it, as when chosen in Me
        if (!levelSet) {
            Profile.setLevel(this, lang, level);
            levelSet = true;
        }
        TextView set = ui.text(14, ui.sub, Ui.REGULAR);
        set.setText(getString(R.string.gx_placement_level_set, lang.label, level));
        set.setGravity(Gravity.CENTER);
        set.setLineSpacing(0, 1.25f);
        c.addView(set, Page.full(ui.dp(8), ui.dp(20)));
        List<Grammar.Lesson> below = Placement.below(all, passed, progress);
        if (!below.isEmpty()) {
            TextView mark = ui.pill(getResources().getQuantityString(R.plurals.gx_placement_mark, below.size(), below.size()), false);
            mark.setOnClickListener(v -> {
                List<String> ids = new ArrayList<>();
                for (Grammar.Lesson l : below) ids.add(l.id);
                progress.markKnown(ids, System.currentTimeMillis());
                Toast.makeText(this, getResources().getQuantityString(R.plurals.gx_placement_marked, ids.size(), ids.size()),
                        Toast.LENGTH_SHORT).show();
                result();
            });
            c.addView(mark, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
        }
        if (start != null) {
            final Grammar.Lesson first = start;
            TextView go = ui.pill(getString(R.string.gx_placement_start_at, first.title(explain)), true);
            go.setMaxLines(2);
            go.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
            go.setOnClickListener(Ui.once(v -> {
                GrammarViews.open(this, first);
                finish();
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(10);
            go.setMinHeight(ui.dp(50));
            c.addView(go, lp);
        }
        TextView again = ui.pill(getString(R.string.gx_placement_again), false);
        again.setOnClickListener(v -> intro());
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
        ap.topMargin = ui.dp(10);
        c.addView(again, ap);
    }
}
