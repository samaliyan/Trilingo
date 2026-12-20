package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * "My mistakes", in two parts. Words: the words of the learning language with mistakes (Learn's weak words),
 * with what went wrong; "Practise words" starts Learn's drill of them. Grammar: the grammar questions answered
 * wrong (newest first) with the lesson, your answer (red) and the right answer (green). Swipe one away (or ×)
 * to remove it, with Undo. "Practice these" asks them again (pick the right answer, or type it when there is
 * nothing to choose from); right twice takes one off the list. The title counts both.
 */
public final class MistakesActivity extends Activity {
    /** Questions in one practice at most. */
    static final int PRACTICE = 10;
    /** Words shown at most (the rest as "and N more"). */
    static final int WORDS_SHOWN = 30;

    private Ui ui;
    private Page page;
    private GrammarProgress progress;
    private Lang explain;
    private final Random random = new Random();
    /** The lists were loaded (Lexicon): the list is shown again when coming back (from the words' drill). */
    private boolean loaded;

    // practice
    private List<GrammarProgress.Mistake> round;
    private int at, right, cleared;
    /** The last removed mistake and its place (for Undo). */
    private GrammarProgress.Mistake removed;
    private int removedAt = -1;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        progress = Store.grammarProgress(this);
        explain = new Store(this).explainLang();
        page = new Page(this, ui, getString(R.string.gx_mistakes));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Bundle kept = saved == null ? null : saved.getBundle("round");
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            loaded = true;
            if (kept == null || !restoreRound(kept)) list();
        }));
    }

    /** The question on the screen was answered (Next is shown). */
    private boolean answeredNow;

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (round == null) return;
        // a practice going on is kept over a rotation: its questions, where it is, how it went
        Bundle b = new Bundle();
        ArrayList<String> lessons = new ArrayList<>(), questions = new ArrayList<>(), given = new ArrayList<>(),
                correct = new ArrayList<>();
        for (GrammarProgress.Mistake m : round) {
            lessons.add(m.lesson);
            questions.add(m.question);
            given.add(m.given);
            correct.add(m.correct);
        }
        b.putStringArrayList("lessons", lessons);
        b.putStringArrayList("questions", questions);
        b.putStringArrayList("given", given);
        b.putStringArrayList("correct", correct);
        b.putInt("at", answeredNow ? at + 1 : at);        // one answered counts: on with the next one
        b.putInt("right", right);
        b.putInt("cleared", cleared);
        out.putBundle("round", b);
    }

    /** Goes on with a practice kept by {@link #onSaveInstanceState}; false when there is none to go on with. */
    private boolean restoreRound(Bundle b) {
        ArrayList<String> lessons = b.getStringArrayList("lessons"), questions = b.getStringArrayList("questions"),
                given = b.getStringArrayList("given"), correct = b.getStringArrayList("correct");
        if (questions == null || lessons == null || given == null || correct == null || questions.isEmpty()
                || lessons.size() != questions.size() || given.size() != questions.size() || correct.size() != questions.size()) return false;
        List<GrammarProgress.Mistake> r = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            // the list's own mistake (so a right answer counts on it); one cleared meanwhile as it was
            GrammarProgress.Mistake m = progress.mistake(questions.get(i));
            r.add(m != null ? m : new GrammarProgress.Mistake(lessons.get(i), questions.get(i), given.get(i), correct.get(i), 0));
        }
        round = r;
        at = Math.max(0, b.getInt("at"));
        right = b.getInt("right");
        cleared = b.getInt("cleared");
        removed = null;
        if (at < round.size()) ask();
        else result();
        return true;
    }

    private boolean resumed;

    @Override protected void onResume() {
        super.onResume();
        // back from the words' drill: the words answered right may have left the list
        if (resumed && loaded && round == null) list();
        resumed = true;
    }

    @Override public void onBackPressed() {
        if (round != null) {                         // Back in a practice: back to the list
            round = null;
            list();
            return;
        }
        super.onBackPressed();
    }

    private Grammar.Lesson lesson(String id) {
        Grammar g = Lexicon.grammar();
        return g == null || id == null || id.isEmpty() ? null : g.get(id);
    }

    // ------------------------------------------------------------------ the list

    private void list() {
        round = null;
        LinearLayout c = page.content;
        c.removeAllViews();
        Lang lang = Links.learning(this);
        List<Course.WordState> words = Store.course(this).weak(lang);
        List<GrammarProgress.Mistake> all = progress.mistakes();
        int total = words.size() + all.size();
        page.title.setText(total > 0 ? getString(R.string.mx_title_n, total) : getString(R.string.gx_mistakes));
        if (removed != null) c.addView(undoBar(), Page.full(0, ui.dp(10)));

        // words
        c.addView(header(getString(R.string.mx_words)), Page.full(ui.dp(4), ui.dp(8)));
        if (words.isEmpty()) {
            empty(c, getString(R.string.mx_words_empty), getString(R.string.mx_words_empty_hint));
        } else {
            TextView n = ui.text(14, ui.sub, Ui.REGULAR);
            n.setText(getResources().getQuantityString(R.plurals.mx_words_count, words.size(), words.size(), lang.label));
            n.setLineSpacing(0, 1.2f);
            c.addView(n, Page.full(0, ui.dp(10)));
            TextView drill = ui.pill(getString(R.string.mx_practise_words), true);
            drill.setOnClickListener(Ui.once(v -> startActivity(Links.drillWeakWords(this))));
            c.addView(drill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
            for (int i = 0; i < Math.min(WORDS_SHOWN, words.size()); i++) c.addView(wordRow(words.get(i)), Page.full(ui.dp(10), 0));
            if (words.size() > WORDS_SHOWN) {
                TextView more = ui.text(13, ui.sub, Ui.REGULAR);
                more.setText(getString(R.string.mx_words_more, words.size() - WORDS_SHOWN));
                more.setGravity(Gravity.CENTER);
                c.addView(more, Page.full(ui.dp(10), 0));
            }
        }

        // grammar
        c.addView(header(getString(R.string.mx_grammar)), Page.full(ui.dp(24), ui.dp(8)));
        if (all.isEmpty()) {
            empty(c, getString(R.string.mx_grammar_empty), getString(R.string.gx_mistakes_empty_hint));
            return;
        }
        TextView n = ui.text(14, ui.sub, Ui.REGULAR);
        n.setText(getResources().getQuantityString(R.plurals.gx_mistakes_count, all.size(), all.size()));
        n.setLineSpacing(0, 1.2f);
        c.addView(n, Page.full(0, ui.dp(10)));
        TextView practice = ui.pill(getString(R.string.gx_practice_these), true);
        practice.setOnClickListener(v -> practice());
        c.addView(practice, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
        for (GrammarProgress.Mistake m : all) c.addView(row(m), Page.full(ui.dp(10), 0));
    }

    /** A part's heading (as on the Progress screen). */
    private TextView header(String text) {
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(text);
        if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
        return h;
    }

    /** A part with nothing in it: a short line and what comes here. */
    private void empty(LinearLayout c, String title, String hint) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(title);
        t.setGravity(Gravity.CENTER);
        box.addView(t, Page.full());
        TextView h = ui.text(14, ui.sub, Ui.REGULAR);
        h.setText(hint);
        h.setGravity(Gravity.CENTER);
        h.setLineSpacing(0, 1.25f);
        box.addView(h, Page.full(ui.dp(8), 0));
        c.addView(box, Page.full());
    }

    /** The name of what went wrong with a word (as Learn names it). */
    private String skillName(int skill) {
        switch (skill) {
            case Course.SPELLING: return getString(R.string.learn_skill_spelling);
            case Course.ARTICLE: return getString(R.string.learn_skill_article);
            case Course.FORM: return getString(R.string.learn_skill_form);
            case Course.SPEAKING: return getString(R.string.learn_skill_speaking);
            default: return getString(R.string.learn_skill_meaning);
        }
    }

    /** A weak word: what went wrong most, the word, its meaning. */
    private View wordRow(Course.WordState w) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        int n = w.mistakeCount();
        String skill = skillName(w.weakest() < 0 ? Course.MEANING : w.weakest());
        TextView k = ui.text(12, ui.danger, Ui.MEDIUM);
        k.setText(getResources().getQuantityString(R.plurals.mx_word_mistakes, n, n, skill));
        box.addView(k, Page.full());
        TextView word = ui.text(17, ui.text, Ui.MEDIUM);
        word.setText(w.display);
        Ui.bidi(word);
        box.addView(word, Page.full(ui.dp(2), 0));
        String meaning = w.back == null ? "" : w.back.trim().replace("\n", " · ");
        if (!meaning.isEmpty()) {
            TextView m = ui.text(14, ui.sub, Ui.REGULAR);
            m.setText(meaning);
            Ui.bidi(m);
            box.addView(m, Page.full(ui.dp(2), 0));
        }
        box.setContentDescription(getString(R.string.mx_word_desc, w.display, k.getText()));
        return box;
    }

    private View undoBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(ui.round(ui.surface, 14));
        bar.setPadding(ui.dp(14), ui.dp(4), ui.dp(4), ui.dp(4));
        TextView t = ui.line(14, ui.text, Ui.REGULAR);
        t.setText(R.string.gx_mistake_removed);
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView undo = ui.pill(getString(R.string.undo), false);
        undo.setOnClickListener(v -> {
            progress.restoreMistake(removed, removedAt);
            removed = null;
            list();
        });
        bar.addView(undo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
        return bar;
    }

    private void remove(GrammarProgress.Mistake m) {
        removedAt = progress.removeMistake(m.question);
        removed = removedAt >= 0 ? m : null;
        list();
    }

    private View row(GrammarProgress.Mistake m) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(14), ui.dp(10), ui.dp(4), ui.dp(12));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Grammar.Lesson l = lesson(m.lesson);
        TextView lt = ui.text(12, ui.sub, Ui.MEDIUM);
        if (l != null) GrammarViews.show(lt, l.title(explain) + " · " + l.level, explain);
        top.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton x = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.gx_mistake_remove));
        x.setOnClickListener(v -> remove(m));
        top.addView(x, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        box.addView(top, Page.full());
        TextView q = ui.text(16, ui.text, Ui.MEDIUM);
        q.setText(m.question);
        q.setLineSpacing(0, 1.2f);
        Ui.bidi(q);
        q.setPadding(0, 0, ui.dp(10), 0);
        box.addView(q, Page.full());
        if (!m.given.isEmpty()) {
            TextView g = ui.text(15, ui.danger, Ui.REGULAR);
            g.setText(getString(R.string.gx_your_answer, m.given));
            Ui.bidi(g);
            box.addView(g, Page.full(ui.dp(6), 0));
        }
        TextView r = ui.text(15, GrammarViews.green(ui), Ui.MEDIUM);
        r.setText(getString(R.string.gq_right_answer, m.correct));
        Ui.bidi(r);
        box.addView(r, Page.full(ui.dp(4), 0));
        if (m.right > 0) {
            TextView once = ui.text(12, ui.sub, Ui.REGULAR);
            once.setText(R.string.gx_mistake_once_right);
            box.addView(once, Page.full(ui.dp(4), 0));
        }
        SwipeRow swipe = new SwipeRow(this, ui, box);
        SwipeRow.Action del = () -> {
            box.post(() -> remove(m));
            return true;
        };
        swipe.onLeft(Icons.Kind.CLOSE, getString(R.string.remove), ui.danger, del);
        swipe.onRight(Icons.Kind.CLOSE, getString(R.string.remove), ui.danger, del);
        return swipe;
    }

    // ------------------------------------------------------------------ practice

    private void practice() {
        round = progress.mistakes();
        if (round.size() > PRACTICE) round = new ArrayList<>(round.subList(0, PRACTICE));
        Collections.shuffle(round, random);
        at = 0;
        right = 0;
        cleared = 0;
        removed = null;
        ask();
    }

    /** Answers to choose from: the right one, your answer, and (gap questions only) up to two right answers of other mistakes. */
    static List<String> options(GrammarProgress.Mistake m, List<GrammarProgress.Mistake> all, Random rnd) {
        List<String> out = new ArrayList<>();
        out.add(m.correct);
        if (!m.given.isEmpty() && !GrammarQuiz.norm(m.given).equals(GrammarQuiz.norm(m.correct))) out.add(m.given);
        List<GrammarProgress.Mistake> others = new ArrayList<>(all);
        Collections.shuffle(others, rnd);
        // only a gap question takes other answers: for "which sentence is correct?" another right sentence
        // would be right as well
        boolean gap = m.question.contains("___");
        for (GrammarProgress.Mistake o : others) {
            if (!gap || out.size() >= 3) break;
            if (o == m || !o.lesson.equals(m.lesson)) continue;
            boolean same = false;
            for (String x : out) if (GrammarQuiz.norm(x).equals(GrammarQuiz.norm(o.correct))) same = true;
            if (!same && !o.correct.isEmpty()) out.add(o.correct);
        }
        Collections.shuffle(out, rnd);
        return out;
    }

    private void ask() {
        LinearLayout c = page.content;
        c.removeAllViews();
        GrammarProgress.Mistake m = round.get(at);
        page.title.setText(getString(R.string.gx_practice_progress, at + 1, round.size()));
        Grammar.Lesson l = lesson(m.lesson);
        TextView next = ui.pill(getString(at + 1 < round.size() ? R.string.gx_next : R.string.gx_finish), true);
        next.setVisibility(View.GONE);
        answeredNow = false;
        final int step = at;
        GrammarQuiz.Answered done = (ok, given, correct) -> {
            if (answeredNow || at != step) return;            // counted once
            answeredNow = true;
            if (ok) right++;
            if (progress.practiced(m.question, ok, given, System.currentTimeMillis())) {
                cleared++;
                TextView gone = ui.text(13, GrammarViews.green(ui), Ui.MEDIUM);
                gone.setText(R.string.gx_mistake_cleared);
                c.addView(gone, c.indexOfChild(next), Page.full(0, ui.dp(10)));
            }
            next.setVisibility(View.VISIBLE);
            page.scroll.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, next.getBottom() + ui.dp(16) - page.scroll.getHeight())));
        };
        List<String> opts = options(m, progress.mistakes(), random);
        String head = getString(R.string.gx_question_of, at + 1, round.size());
        View card = opts.size() >= 2
                ? GrammarQuiz.choiceCard(this, ui, m.question, opts, opts.indexOf(m.correct), head, l, explain, done)
                : GrammarQuiz.typing(this, ui, m.question, m.correct, head, l, explain, done);
        c.addView(card, Page.full(0, ui.dp(14)));
        Feel.appear(card);
        next.setOnClickListener(v -> {
            if (round == null || at != step) return;          // a second tap would skip a question
            at++;
            if (at < round.size()) ask();
            else result();
        });
        c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
    }

    private void result() {
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(R.string.gx_mistakes);
        TextView t = ui.text(22, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.gx_daily_result, right, round.size()));
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(32), ui.dp(16), 0);
        c.addView(t, Page.full());
        TextView s = ui.text(15, ui.sub, Ui.REGULAR);
        s.setText(getResources().getQuantityString(R.plurals.gx_mistakes_cleared_n, cleared, cleared));
        s.setGravity(Gravity.CENTER);
        s.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);
        c.addView(s, Page.full());
        TextView back = ui.pill(getString(R.string.gx_back_to_list), true);
        back.setOnClickListener(v -> list());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50));
        lp.topMargin = ui.dp(24);
        c.addView(back, lp);
        round = null;
    }
}
