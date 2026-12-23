package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Today's grammar review: two questions from each of the lessons due longest (from Review, Learn and the Grammar
 * screen), and more rounds of it while lessons are left ({@link #EXTRA_MORE}). Each shows the lesson's title and "Open lesson"; a wrong answer goes to "My mistakes".
 * When a lesson's questions are answered its review moves on like a lesson review ({@link GrammarProgress#reviewed}).
 */
public final class GrammarReviewActivity extends Activity {
    /** Another round after today's was done: the lessons still due. */
    static final String EXTRA_MORE = "more";

    /** Kept while the app runs, so the next day's questions are not the same. */
    private static Exercises exercises;

    private Ui ui;
    private Page page;
    private GrammarProgress progress;
    private Lang explain;
    private final List<Exercises.Question> questions = new ArrayList<>();
    /** The lesson each question reviews. */
    private final List<String> owners = new ArrayList<>();
    /** Per lesson: questions left, right answers, questions asked. */
    private final Map<String, int[]> perLesson = new LinkedHashMap<>();
    private int at, right;
    /** The question shown was answered; all were, and the result is shown. */
    private boolean answered, over;

    /** What a new screen (dark mode, another font size, the app closed in the background) goes on with. */
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (questions.isEmpty()) return;
        out.putSerializable("questions", KeptQuestions.pack(questions));
        out.putStringArrayList("owners", new ArrayList<>(owners));
        out.putSerializable("perLesson", new HashMap<>(perLesson));
        out.putInt("right", right);
        out.putInt("at", at + (answered && !over ? 1 : 0));
        out.putBoolean("over", over);
    }

    /** Goes on where the screen before this one was: the same questions, from the one not answered yet. */
    @SuppressWarnings("unchecked")
    private boolean goOn(Bundle saved) {
        List<Exercises.Question> kept = saved == null ? null : KeptQuestions.unpack(saved.getSerializable("questions"));
        List<String> of = saved == null ? null : saved.getStringArrayList("owners");
        Object counts = saved == null ? null : saved.getSerializable("perLesson");
        if (kept == null || kept.isEmpty() || of == null || of.size() != kept.size() || !(counts instanceof Map)) return false;
        for (String id : of) if (Lexicon.grammar() == null || Lexicon.grammar().get(id) == null) return false;
        questions.addAll(kept);
        owners.addAll(of);
        perLesson.putAll((Map<String, int[]>) counts);
        right = saved.getInt("right");
        at = saved.getInt("at");
        if (saved.getBoolean("over")) result();
        else if (at < questions.size()) show();
        else done();
        return true;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        progress = Store.grammarProgress(this);
        explain = new Store(this).explainLang();
        page = new Page(this, ui, getString(R.string.gx_daily_title));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (!isDestroyed() && !goOn(saved)) start();
        }));
    }

    /** Back within the round asks: its answers count, the lessons not finished come again in the next round. */
    @Override public void onBackPressed() {
        LeaveRound.ask(this, ui, !over && (at > 0 || answered) && at + (answered ? 1 : 0) < questions.size(), R.string.round_quit_kept, this::finish);
    }

    static List<Grammar.Lesson> allLessons(Grammar g) {
        List<Grammar.Lesson> all = new ArrayList<>(g.of(Lang.DE));
        all.addAll(g.of(Lang.EN));
        return all;
    }

    /** Today's plan (the lesson of each question), empty when nothing is due or it was done today. */
    static List<String> plan(android.content.Context c) {
        Grammar g = Lexicon.grammar();
        if (g == null) return new ArrayList<>();
        return Store.grammarProgress(c).dailyPlan(allLessons(g), System.currentTimeMillis());
    }

    private void start() {
        Grammar g = Lexicon.grammar();
        if (g == null) return;
        if (exercises == null)
            exercises = new Exercises(g, Lexicon.nouns(), Lexicon.germanLevels(), Lexicon.words(Lang.DE), new Random())
                    // this screen shows tap answers only (GrammarQuiz): no typing, listening or transform cards
                    .allow(Exercises.Question.CHOICE, Exercises.Question.ORDER, Exercises.Question.ARTICLE);
        long now = System.currentTimeMillis();
        List<String> plan = getIntent().getBooleanExtra(EXTRA_MORE, false) ? progress.plan(allLessons(g), now)
                : progress.dailyPlan(allLessons(g), now);
        Map<String, Integer> count = new LinkedHashMap<>();
        for (String id : plan) count.merge(id, 1, Integer::sum);
        Map<String, List<Exercises.Question>> made = new HashMap<>();
        for (Map.Entry<String, Integer> e : count.entrySet()) {
            Grammar.Lesson l = g.get(e.getKey());
            if (l == null) continue;
            List<Exercises.Question> qs = exercises.practice(l, e.getValue());
            if (qs.isEmpty()) continue;
            made.put(l.id, new ArrayList<>(qs));
            perLesson.put(l.id, new int[]{qs.size(), 0, 0});
        }
        // in the order of the plan (the lesson due longest first, the two questions of one lesson apart)
        for (String id : plan) {
            List<Exercises.Question> qs = made.get(id);
            if (qs == null || qs.isEmpty()) continue;
            questions.add(qs.remove(0));
            owners.add(id);
        }
        for (Map.Entry<String, List<Exercises.Question>> e : made.entrySet()) for (Exercises.Question q : e.getValue()) {
            questions.add(q);
            owners.add(e.getKey());
        }
        if (questions.isEmpty()) nothing();
        else show();
    }

    private void nothing() {
        LinearLayout c = page.content;
        c.removeAllViews();
        boolean done = progress.dailyDone(System.currentTimeMillis());
        TextView t = ui.text(18, ui.text, Ui.MEDIUM);
        t.setText(!done ? R.string.gx_daily_nothing : left() > 0 ? R.string.gx_daily_done_more : R.string.gx_daily_done_today);
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
        c.addView(t, Page.full());
        more(c);
        TextView back = ui.pill(getString(R.string.gx_back_to_path), false);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = ui.dp(24);
        c.addView(back, lp);
    }

    /** Lessons still due for review. */
    private int left() {
        Grammar g = Lexicon.grammar();
        return g == null ? 0 : progress.dueLessons(allLessons(g), System.currentTimeMillis()).size();
    }

    /** "7 more lessons are due for review." and the button for the next round; false when none is. */
    private boolean more(LinearLayout c) {
        int left = left();
        if (left == 0) return false;
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(getResources().getQuantityString(R.plurals.gx_daily_left, left, left));
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), 0);
        c.addView(t, Page.full());
        TextView go = ui.pill(getString(R.string.gx_daily_go_on), true);
        go.setOnClickListener(Ui.once(v -> {
            startActivity(new Intent(this, GrammarReviewActivity.class).putExtra(EXTRA_MORE, true));
            finish();
        }));
        go.setMinHeight(ui.dp(50));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(16);
        c.addView(go, lp);
        return true;
    }

    private void show() {
        answered = false;
        LinearLayout c = page.content;
        c.removeAllViews();
        Exercises.Question q = questions.get(at);
        String owner = owners.get(at);
        Grammar.Lesson l = Lexicon.grammar().get(owner);
        page.title.setText(getString(R.string.gx_daily_progress, at + 1, questions.size()));
        TextView sub = ui.text(14, ui.sub, Ui.REGULAR);
        sub.setText(R.string.gx_daily_sub);
        sub.setLineSpacing(0, 1.2f);
        c.addView(sub, Page.full(0, ui.dp(10)));
        TextView next = ui.pill(getString(at + 1 < questions.size() ? R.string.gx_next : R.string.gx_finish), true);
        next.setVisibility(View.GONE);
        LinearLayout card = GrammarQuiz.card(this, ui, q, getString(R.string.gx_question_of, at + 1, questions.size()), l, explain,
                new GrammarQuiz.Answered() {
                    @Override public void answered(boolean ok, String given, String correct) {
                        long now = System.currentTimeMillis();
                        answered = true;
                        Store.notebook(GrammarReviewActivity.this).practiced(ok, now);        // the progress page counts it
                        if (ok) right++;
                        else progress.recordMistake(owner, GrammarQuiz.questionText(q), given, correct, now);
                        int[] s = perLesson.get(owner);
                        if (s != null) {
                            s[0]--;
                            s[2]++;
                            if (ok) s[1]++;
                            if (s[0] == 0) progress.reviewed(owner, s[1], s[2], now);
                            else progress.active(now);
                        }
                        next.setVisibility(View.VISIBLE);
                        page.scroll.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, next.getBottom() + ui.dp(16) - page.scroll.getHeight())));
                    }

                    @Override public Runnable rightAfterAll() {
                        return () -> {
                            right++;
                            progress.rightAfterAll(GrammarQuiz.questionText(q));
                            Store.notebook(GrammarReviewActivity.this).rightAfterAll(System.currentTimeMillis());
                            int[] s = perLesson.get(owner);
                            if (s == null) return;
                            s[1]++;
                            if (s[0] == 0) progress.reviewedAfterAll(owner, s[1], s[2], System.currentTimeMillis());
                        };
                    }
                });
        c.addView(card, Page.full(0, ui.dp(14)));
        Feel.appear(card);
        next.setOnClickListener(Ui.once(v -> {
            at++;
            if (at < questions.size()) show();
            else done();
            ScreenReader.focus(over ? page.content.findViewWithTag("result") : page.content.findViewWithTag("question"));
        }));
        next.setMinHeight(ui.dp(50));
        c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void done() {
        long now = System.currentTimeMillis();
        progress.dailyFinished(now);
        result();
    }

    private void result() {
        over = true;
        long now = System.currentTimeMillis();
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(R.string.gx_daily_title);
        TextView t = ui.text(22, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.gx_daily_result, right, questions.size()));
        t.setTag("result");
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(32), ui.dp(16), 0);
        c.addView(t, Page.full());
        int streak = Streak.combined(Store.notebook(this).progress, progress, now);
        TextView s = ui.text(15, ui.sub, Ui.REGULAR);
        s.setText(getResources().getQuantityString(R.plurals.gx_streak_desc, streak, streak));
        s.setGravity(Gravity.CENTER);
        s.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);
        c.addView(s, Page.full());
        if (right < questions.size()) {
            TextView m = ui.pill(getString(R.string.gx_mistakes), false);
            m.setOnClickListener(Ui.once(v -> {
                startActivity(new Intent(this, MistakesActivity.class));
                finish();
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(24);
            c.addView(m, lp);
        }
        boolean more = more(c);
        TextView back = ui.pill(getString(R.string.gx_done), !more);
        back.setOnClickListener(v -> finish());
        back.setMinHeight(ui.dp(50));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(12);
        c.addView(back, lp);
    }
}
