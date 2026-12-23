package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * "Find my level": about 15 questions on grammar and words from A1 up to B2, two to four per level ({@link Placement},
 * {@link PlacementQuestions}; "I don't know yet" counts as wrong: a guess should not pass a level). A test left in the
 * middle is kept for {@value #KEEP_DAYS} days and goes on where it was.
 * The learner chooses whether the result becomes their level of that language (Learn's path follows it,
 * {@link Profile#setLevel}) or the level stays; the grammar lessons of the levels passed can be marked as known
 * (done, without stars), and the first lesson of the level started.
 */
public final class PlacementActivity extends Activity {
    /** The language to test ("de" or "en"); missing: the Grammar reference's language. */
    static final String EXTRA_LANG = "lang";
    /** Opened from the introduction: the result leads back to its questions, not into a lesson. */
    static final String EXTRA_INTRO = "intro";

    private Ui ui;
    private Page page;
    private Store store;
    private GrammarProgress progress;
    private Lang lang, explain;
    private Placement test;
    private final Random random = new Random();
    /** The questions asked in this test ({@link PlacementQuestions.Item#key}). */
    private final Set<String> asked = new LinkedHashSet<>();
    /** The question on the screen, not answered yet, and the order of its answers; "" when there is none. */
    private String open = "";
    private long order;
    /** The result of this test was made the learner's level (once per test), or the learner kept their level. */
    private boolean levelSet, levelKept;
    /** The result of this test was on the screen: the test is done. */
    private boolean seen;
    /** Lessons answered wrong in this test: not marked as known, listed to brush up. */
    private final Set<String> missed = new LinkedHashSet<>();
    /** The tests kept by language: "de" the one not finished, "asked_de" the questions of the last one. */
    static final String PREFS = "placement", ASKED = "asked_";
    private static final int KEEP_DAYS = 7;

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
        String kept = saved == null ? null : saved.getString("test");
        page = new Page(this, ui, getString(R.string.gx_find_level));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            if (kept != null && Lexicon.grammar() != null && take(kept)) next();
            else intro();
        }));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("lang", lang.code);
        if (test != null) out.putString("test", written());
    }

    @Override protected void onStop() {
        super.onStop();
        keep();
    }

    /** Keeps a test whose result was not shown yet (and forgets one that is done), so that it can go on later. */
    private void keep() {
        if (test == null) return;
        SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        if (seen) e.remove(lang.code).putString(ASKED + lang.code, new JSONArray(asked).toString());
        else if (test.answered() > 0) e.putString(lang.code, written());
        e.apply();
    }

    /** The test as a text: see {@link #take}. */
    private String written() {
        try {
            JSONArray n = new JSONArray();
            for (int i : test.save()) n.put(i);
            return new JSONObject().put("test", n).put("asked", new JSONArray(asked)).put("missed", new JSONArray(missed))
                    .put("open", open).put("order", order).put("levelSet", levelSet).put("levelKept", levelKept)
                    .put("at", System.currentTimeMillis()).toString();
        } catch (JSONException e) {
            return "";
        }
    }

    /** Goes back to a test as {@link #written} gave it; false when the text is not one. */
    private boolean take(String text) {
        try {
            JSONObject o = new JSONObject(text);
            Placement was = placement(o);
            if (was == null) return false;
            test = was;
            asked.clear();
            asked.addAll(list(o.optJSONArray("asked")));
            missed.clear();
            missed.addAll(list(o.optJSONArray("missed")));
            open = o.optString("open");
            order = o.optLong("order");
            levelSet = o.optBoolean("levelSet");
            levelKept = o.optBoolean("levelKept");
            seen = false;
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    private static Placement placement(JSONObject o) {
        JSONArray n = o.optJSONArray("test");
        int[] numbers = new int[n == null ? 0 : n.length()];
        for (int i = 0; i < numbers.length; i++) numbers[i] = n.optInt(i, -1);
        return Placement.restore(numbers);
    }

    private static List<String> list(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    /** The kept test of the language, or null: none, done, or too long ago. */
    private String unfinished() {
        String text = getSharedPreferences(PREFS, MODE_PRIVATE).getString(lang.code, "");
        if (text.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(text);
            Placement was = placement(o);
            long age = System.currentTimeMillis() - o.optLong("at");
            return was == null || age < 0 || age > KEEP_DAYS * Progress.DAY ? null : text;
        } catch (JSONException e) {
            return null;
        }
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
        // which language (from the introduction: the one chosen there, whose level is asked)
        LinearLayout langs = new LinearLayout(this);
        boolean asked = getIntent().getBooleanExtra(EXTRA_INTRO, false);
        for (Lang l : asked ? new Lang[0] : new Lang[]{Lang.DE, Lang.EN}) {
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
        String kept = unfinished();
        if (kept != null) {
            TextView on = ui.pill(getString(R.string.gx_placement_continue), true);
            on.setOnClickListener(Ui.once(v -> {
                if (take(kept)) next();
                else begin();
            }));
            on.setMinHeight(ui.dp(50));
            c.addView(on, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        TextView start = ui.pill(getString(kept == null ? R.string.gx_placement_start : R.string.gx_placement_anew), kept == null);
        start.setOnClickListener(Ui.once(v -> begin()));
        start.setMinHeight(ui.dp(50));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = kept == null ? 0 : ui.dp(8);
        c.addView(start, sp);
    }

    private void begin() {
        // the test given up is forgotten, but its questions are not asked again at once
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        String old = p.getString(lang.code, "");
        if (!old.isEmpty()) {
            SharedPreferences.Editor e = p.edit().remove(lang.code);
            try {
                JSONArray n = new JSONObject(old).optJSONArray("asked");
                if (n != null) e.putString(ASKED + lang.code, n.toString());
            } catch (JSONException damaged) {
                // nothing to keep of it
            }
            e.apply();
        }
        test = new Placement();
        open = "";
        seen = false;
        asked.clear();
        missed.clear();
        levelSet = false;
        levelKept = false;
        next();
    }

    @Override public void onBackPressed() {
        if (test != null && !seen) {                 // Back in the test: to its start, where it can go on
            if (test.over()) {                       // (after the last answer: its result)
                next();
                return;
            }
            LeaveRound.ask(this, ui, test.answered() > 0, R.string.round_quit_kept, () -> {
                keep();
                intro();
            });
            return;
        }
        super.onBackPressed();
    }

    private void next() {
        PlacementQuestions all = Lexicon.placement();
        while (!test.over()) {
            String level = test.level();
            PlacementQuestions.Item i = all == null ? null : open.isEmpty() ? null : all.get(open);
            if (i == null && all != null) {
                int at = Placement.index(level);
                i = all.next(lang, level, test.right(at) + test.wrong(at), asked, before(), random);
                order = random.nextLong();
            }
            if (i == null) {
                test.noQuestions();
                break;
            }
            open = i.key();
            asked.add(open);
            show(i.question(order));
            return;
        }
        seen = true;
        keep();
        result();
    }

    /** The questions of the last test: asked again only when a level has no others. */
    private Set<String> before() {
        try {
            return new LinkedHashSet<>(list(new JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE).getString(ASKED + lang.code, "[]"))));
        } catch (JSONException e) {
            return new LinkedHashSet<>();
        }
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
            open = "";
            if (!ok && q.lessonId != null) missed.add(q.lessonId);
            unsure.setVisibility(View.GONE);
            next.setVisibility(View.VISIBLE);
            page.scroll.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, next.getBottom() + ui.dp(16) - page.scroll.getHeight())));
        });
        c.addView(card, Page.full(0, ui.dp(14)));
        Feel.appear(card);
        next.setOnClickListener(v -> {
            if (!counted[0] || page.content.indexOfChild(next) < 0) return;      // once: a second tap would skip one
            next();
            focus();
        });
        next.setMinHeight(ui.dp(50));
        c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        unsure.setOnClickListener(v -> {
            if (counted[0] || page.content.indexOfChild(unsure) < 0) return;
            counted[0] = true;
            test.answer(false);
            open = "";
            if (q.lessonId != null) missed.add(q.lessonId);
            next();
            focus();
        });
        c.addView(unsure, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** A screen reader goes on with the question that came, or the result. */
    private void focus() {
        ScreenReader.focus(page.content.findViewWithTag(seen ? "result" : "question"));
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
        big.setTag("result");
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
            take.setMinHeight(ui.dp(50));
            c.addView(take, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView keep = ui.pill(getString(R.string.gx_placement_keep, now), false);
            keep.setOnClickListener(Ui.once(v -> {
                levelKept = true;
                result();
            }));
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
            mark.setMinHeight(ui.dp(50));
            c.addView(mark, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        // one main button at a time: first the level is chosen, then the lesson to start at is offered
        boolean fromIntro = getIntent().getBooleanExtra(EXTRA_INTRO, false);
        if (start != null && !fromIntro && (levelSet || levelKept)) {
            final Grammar.Lesson first = start;
            TextView go = ui.pill(getString(R.string.gx_placement_start_at, first.title(explain)), true);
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
        // opened from the introduction: back to its questions, not into a lesson on top of it
        if (fromIntro && (levelSet || levelKept)) {
            TextView go = ui.pill(getString(R.string.learn_continue), true);
            go.setOnClickListener(Ui.once(v -> finish()));
            go.setMinHeight(ui.dp(50));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(10);
            c.addView(go, lp);
        }
        // the lessons of the questions answered wrong: to brush up (they are not marked as known)
        List<Grammar.Lesson> brush = fromIntro ? new ArrayList<>() : Placement.brushUp(all, missed);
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
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = ui.dp(10);
        c.addView(again, ap);
    }
}
