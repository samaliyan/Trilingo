package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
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
 * from different lessons of each level ("I don't know yet" counts as wrong: a guess should not pass a level).
 * The learner chooses whether the result becomes their level of that language (Learn's path follows it,
 * {@link Profile#setLevel}) or the level stays; the grammar lessons of the levels passed can be marked as known
 * (done, without stars), and the first lesson of the level started.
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
    /** The result of this test was made the learner's level (once per test), or the learner kept their level. */
    private boolean levelSet, levelKept;
    /** Lessons answered wrong in this test: not marked as known, listed to brush up. */
    private final Set<String> missed = new java.util.LinkedHashSet<>();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        progress = Store.grammarProgress(this);
        explain = store.explainLang();
        Lang l = Lang.of(getIntent().getStringExtra(EXTRA_LANG));
        lang = l == Lang.EN ? Lang.EN : l == Lang.DE ? Lang.DE : store.grammarLang();
        // made anew (a rotation, dark mode): the language chosen and the test so far stay
        Lang was = saved == null ? null : Lang.of(saved.getString("lang"));
        if (was == Lang.EN || was == Lang.DE) lang = was;
        Placement kept = saved == null ? null : Placement.restore(saved.getIntArray("test"));
        if (kept != null) {
            ArrayList<String> ids = saved.getStringArrayList("asked");
            if (ids != null) asked.addAll(ids);
            ArrayList<String> wrong = saved.getStringArrayList("missed");
            if (wrong != null) missed.addAll(wrong);
            levelSet = saved.getBoolean("levelSet");
            levelKept = saved.getBoolean("levelKept");
        }
        page = new Page(this, ui, getString(R.string.gx_find_level));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            if (kept != null && Lexicon.grammar() != null) resume(kept);
            else intro();
        }));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("lang", lang.code);
        if (test == null) return;
        out.putIntArray("test", test.save());
        out.putStringArrayList("asked", new ArrayList<>(asked));
        out.putStringArrayList("missed", new ArrayList<>(missed));
        out.putBoolean("levelSet", levelSet);
        out.putBoolean("levelKept", levelKept);
    }

    /** Goes on with a kept test: the result when it is over, else a question of its level (the answers count). */
    private void resume(Placement kept) {
        exercises = newExercises(Lexicon.grammar());
        test = kept;
        next();
    }

    /** The exercises of the test: tap answers only (GrammarQuiz), no typing, listening or transform cards. */
    private Exercises newExercises(Grammar g) {
        return new Exercises(g, Lexicon.nouns(), Lexicon.germanLevels(), Lexicon.words(Lang.DE), random)
                .allow(Exercises.Question.CHOICE, Exercises.Question.ORDER, Exercises.Question.ARTICLE);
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
        GrammarViews.explain(fa, getString(R.string.gx_placement_note_fa));
        fa.setLineSpacing(0, 1.4f);
        c.addView(fa, Page.full(ui.dp(8), 0));
        // which language
        LinearLayout langs = new LinearLayout(this);
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            boolean on = l == lang;
            String name = getString(l == Lang.DE ? R.string.grammar_german : R.string.grammar_english);
            TextView chip = ui.line(15, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            chip.setText(name);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(ui.dp(48));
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
        exercises = newExercises(g);
        test = new Placement();
        asked.clear();
        missed.clear();
        levelSet = false;
        levelKept = false;
        next();
    }

    @Override public void onBackPressed() {
        if (test != null && !test.over()) {          // Back in the test: asked first, then to the start
            new AlertDialog.Builder(this, ui.dialogTheme())
                    .setMessage(R.string.gx_placement_leave)
                    .setPositiveButton(R.string.gx_placement_leave_yes, (d, w) -> {
                        if (!isFinishing() && !isDestroyed() && test != null && !test.over()) intro();
                    })
                    .setNegativeButton(R.string.learn_keep_going, null)
                    .show();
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
        // not known: counted as wrong at once (three options are guessed right a third of the time)
        TextView unsure = ui.pill(getString(R.string.gx_placement_dont_know), false);
        boolean[] counted = {false};
        LinearLayout card = GrammarQuiz.card(this, ui, q, getString(R.string.question_n, n), null, explain, (ok, given, correct) -> {
            if (counted[0]) return;
            counted[0] = true;
            test.answer(ok);
            if (!ok && q.lessonId != null) missed.add(q.lessonId);
            unsure.setVisibility(View.GONE);
            next.setVisibility(View.VISIBLE);
            page.scroll.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, next.getBottom() + ui.dp(16) - page.scroll.getHeight())));
        });
        c.addView(card, Page.full(0, ui.dp(14)));
        Feel.appear(card);
        next.setOnClickListener(v -> {
            if (counted[0] && page.content.indexOfChild(next) >= 0) next();     // once: a second tap would skip one
        });
        c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
        unsure.setOnClickListener(v -> {
            if (counted[0] || page.content.indexOfChild(unsure) < 0) return;
            counted[0] = true;
            test.answer(false);
            if (q.lessonId != null) missed.add(q.lessonId);
            next();
        });
        c.addView(unsure, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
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
        // the learner chooses: the result as their level (Learn's path, words and grammar, follows it, as when
        // chosen in Me), or the level they have; the same level needs no choice
        String now = Profile.level(this, lang);
        if (!levelSet && !levelKept && level.equals(now)) levelSet = true;
        TextView set = ui.text(14, ui.sub, Ui.REGULAR);
        set.setText(levelSet ? getString(R.string.gx_placement_level_set, lang.label, level)
                : levelKept ? getString(R.string.gx_placement_kept, lang.label, now)
                : getString(R.string.gx_placement_ask, lang.label, now));
        set.setGravity(Gravity.CENTER);
        set.setLineSpacing(0, 1.25f);
        set.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        c.addView(set, Page.full(ui.dp(8), ui.dp(levelSet || levelKept ? 20 : 12)));
        if (!levelSet && !levelKept) {
            TextView take = ui.pill(getString(R.string.gx_placement_take, level), true);
            take.setOnClickListener(Ui.once(v -> {
                Profile.setLevel(this, lang, level);
                levelSet = true;
                result();
            }));
            c.addView(take, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
            TextView keep = ui.pill(getString(R.string.gx_placement_keep, now), false);
            keep.setOnClickListener(Ui.once(v -> {
                levelKept = true;
                result();
            }));
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
            kp.topMargin = ui.dp(8);
            kp.bottomMargin = ui.dp(20);
            c.addView(keep, kp);
        }
        List<Grammar.Lesson> below = Placement.below(all, passed, progress, missed);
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
        // one main button at a time: first the level is chosen, then the lesson to start at is offered
        if (start != null && (levelSet || levelKept)) {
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
        // the lessons of the questions answered wrong: to brush up (they are not marked as known)
        List<Grammar.Lesson> brush = Placement.brushUp(all, missed);
        if (!brush.isEmpty()) {
            c.addView(GrammarViews.header(this, ui, getString(R.string.gx_placement_brush_up)), Page.full(ui.dp(12), 0));
            TextView why = ui.text(14, ui.sub, Ui.REGULAR);
            why.setText(R.string.gx_placement_brush_up_note);
            why.setLineSpacing(0, 1.25f);
            c.addView(why, Page.full(0, ui.dp(8)));
            for (Grammar.Lesson l : brush)
                c.addView(GrammarViews.row(this, ui, l, explain, false, Ui.once(v -> GrammarViews.open(this, l))));
        }
        TextView again = ui.pill(getString(R.string.gx_placement_again), false);
        again.setOnClickListener(v -> intro());
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
        ap.topMargin = ui.dp(10);
        c.addView(again, ap);
    }
}
