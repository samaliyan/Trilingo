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
 * nothing to choose from), each followed by a new sentence of the same rule (its lesson): a mistake leaves the
 * list only when the new sentence is right too ({@link MistakeRound}), so the rule is learned, not the one
 * sentence. A lesson with no new sentence to ask: right twice takes it off, as before. The title counts both.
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
    /** For each question of the round: a new sentence of the mistake's rule, or null (the kept question). */
    private List<Exercises.Question> freshQs = new ArrayList<>();
    /** The mistakes (their questions) that have a new sentence in this round. */
    private final java.util.Set<String> withFresh = new java.util.HashSet<>();
    /** Makes the new sentences (made once the word lists are read). */
    private Exercises exercises;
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
        // a new sentence is made again (another one of the same rule): only that it was one is kept
        boolean[] fresh = new boolean[round.size()];
        for (int i = 0; i < fresh.length && i < freshQs.size(); i++) fresh[i] = freshQs.get(i) != null;
        b.putBooleanArray("fresh", fresh);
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
        boolean[] saved = b.getBooleanArray("fresh");
        int n = questions.size();
        boolean[] wanted = new boolean[n], made = new boolean[n];
        List<GrammarProgress.Mistake> all = new ArrayList<>();
        List<Exercises.Question> qs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            // the list's own mistake (so a right answer counts on it); one cleared meanwhile as it was
            GrammarProgress.Mistake m = progress.mistake(questions.get(i));
            if (m == null) m = new GrammarProgress.Mistake(lessons.get(i), questions.get(i), given.get(i), correct.get(i), 0);
            all.add(m);
            wanted[i] = saved != null && i < saved.length && saved[i];
            Exercises.Question q = wanted[i] ? MistakeRound.fresh(exercises(), lesson(m.lesson), m.question) : null;
            made[i] = q != null;
            qs.add(q);
        }
        // a new sentence that cannot be made again is left out: the kept question is not asked twice
        int[] keep = MistakeRound.restored(wanted, made, Math.max(0, b.getInt("at")));
        List<GrammarProgress.Mistake> r = new ArrayList<>();
        List<Exercises.Question> f = new ArrayList<>();
        withFresh.clear();
        for (int k = 0; k < keep.length - 1; k++) {
            int i = keep[k];
            r.add(all.get(i));
            f.add(qs.get(i));
            if (qs.get(i) != null) withFresh.add(all.get(i).question);
        }
        if (r.isEmpty()) return false;
        round = r;
        freshQs = f;
        at = keep[keep.length - 1];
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
        if (removed != null || forgotten != null) c.addView(undoBar(), Page.full(0, ui.dp(10)));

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
        box.setPadding(ui.dp(14), ui.dp(4), ui.dp(4), ui.dp(12));
        int n = w.mistakeCount();
        String skill = skillName(w.weakest() < 0 ? Course.MEANING : w.weakest());
        TextView k = ui.text(12, ui.danger, Ui.MEDIUM);
        k.setText(getResources().getQuantityString(R.plurals.mx_word_mistakes, n, n, skill));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(k, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton x = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.mx_word_remove, w.display));
        x.setOnClickListener(v -> forget(w));
        top.addView(x, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        box.addView(top, Page.full());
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
            if (removed != null) progress.restoreMistake(removed, removedAt);
            if (forgotten != null) {
                Course course = Store.course(this);
                Course.WordState w = course.kept(forgotten.lang, forgotten.word);       // as it is now
                if (w == null) w = forgotten;
                for (int i = 0; i < forgottenWas.length; i++) w.mistakes[i] += forgottenWas[i];
                course.keep(w);
                course.save();
            }
            removed = null;
            forgotten = null;
            list();
        });
        bar.addView(undo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
        return bar;
    }

    private void remove(GrammarProgress.Mistake m) {
        removedAt = progress.removeMistake(m.question);
        removed = removedAt >= 0 ? m : null;
        forgotten = null;
        list();
    }

    /** The word whose mistakes were just taken off the list, and what they were (for Undo). */
    private Course.WordState forgotten;
    private int[] forgottenWas;

    /** A word known by now: its mistakes are forgotten; the word itself stays where it is in Learn. */
    private void forget(Course.WordState w) {
        forgotten = w;
        forgottenWas = w.mistakes.clone();
        java.util.Arrays.fill(w.mistakes, 0);
        Store.course(this).save();
        removed = null;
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
            // a lesson with no new sentence to ask: the kept question right once more takes it off
            TextView once = ui.text(12, ui.sub, Ui.REGULAR);
            once.setText(freshExists(m) ? R.string.mx_once_right_fresh : R.string.gx_mistake_once_right);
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

    /** For each lesson (its id) whether a new sentence of it can be asked: made once, for the list's "right once". */
    private final java.util.Map<String, Boolean> freshLessons = new java.util.HashMap<>();

    /** Whether a mistake's lesson has a new sentence to ask (else the kept question alone takes it off). */
    private boolean freshExists(GrammarProgress.Mistake m) {
        Boolean has = freshLessons.get(m.lesson);
        if (has == null) {
            has = MistakeRound.fresh(exercises(), lesson(m.lesson), m.question) != null;
            freshLessons.put(m.lesson, has);
        }
        return has;
    }

    // ------------------------------------------------------------------ practice

    /** The maker of new sentences for the mistakes' lessons (questions to tap: there is no typing for them). */
    private Exercises exercises() {
        if (exercises == null && Lexicon.grammar() != null) {
            exercises = new Exercises(Lexicon.grammar(), Lexicon.nouns(), Lexicon.germanLevels(), Lexicon.words(Lang.DE), random)
                    .allow(Exercises.Question.CHOICE, Exercises.Question.ORDER, Exercises.Question.ARTICLE);
        }
        return exercises;
    }

    private void practice() {
        List<GrammarProgress.Mistake> ms = progress.mistakes();
        if (ms.size() > PRACTICE) ms = new ArrayList<>(ms.subList(0, PRACTICE));
        Collections.shuffle(ms, random);
        // each mistake, then a new sentence of its rule (when its lesson has one)
        List<Exercises.Question> fresh = new ArrayList<>();
        boolean[] has = new boolean[ms.size()];
        for (int i = 0; i < ms.size(); i++) {
            Exercises.Question q = MistakeRound.fresh(exercises(), lesson(ms.get(i).lesson), ms.get(i).question);
            fresh.add(q);
            has[i] = q != null;
        }
        round = new ArrayList<>();
        freshQs = new ArrayList<>();
        withFresh.clear();
        for (int[] x : MistakeRound.plan(has, PRACTICE)) {
            GrammarProgress.Mistake m = ms.get(x[0]);
            round.add(m);
            freshQs.add(x[1] == 1 ? fresh.get(x[0]) : null);
            if (x[1] == 1) withFresh.add(m.question);
        }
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
        Exercises.Question fq = at < freshQs.size() ? freshQs.get(at) : null;
        boolean hasFresh = withFresh.contains(m.question);
        page.title.setText(getString(R.string.gx_practice_progress, at + 1, round.size()));
        Grammar.Lesson l = lesson(m.lesson);
        if (fq != null) {
            // why another sentence: the rule, not the one sentence, is practised
            TextView why = ui.text(14, ui.accent, Ui.MEDIUM);
            why.setText(R.string.mx_fresh_note);
            why.setLineSpacing(0, 1.2f);
            c.addView(why, Page.full(0, ui.dp(8)));
        }
        TextView next = ui.pill(getString(at + 1 < round.size() ? R.string.gx_next : R.string.gx_finish), true);
        next.setVisibility(View.GONE);
        answeredNow = false;
        final int step = at;
        GrammarQuiz.Answered done = (ok, given, correct) -> {
            if (answeredNow || at != step) return;            // counted once
            answeredNow = true;
            if (ok) right++;
            long now = System.currentTimeMillis();
            GrammarProgress.Mistake live = progress.mistake(m.question);
            int effect = MistakeRound.effect(fq != null, ok, live == null ? 0 : live.right, GrammarProgress.MISTAKE_RIGHT, hasFresh);
            boolean gone = false;
            if (live != null && effect == MistakeRound.RIGHT) gone = progress.practiced(m.question, true, given, now);
            // a new sentence answered wrong: the mistake starts again, its own wrong answer kept as it was
            else if (live != null && effect == MistakeRound.WRONG) progress.practiced(m.question, false, fq != null ? null : given, now);
            int note = gone ? (fq != null ? R.string.mx_cleared_fresh : R.string.gx_mistake_cleared)
                    : ok && fq == null && hasFresh ? R.string.mx_then_fresh : 0;
            if (note != 0) {
                if (gone) cleared++;
                TextView t = ui.text(13, GrammarViews.green(ui), Ui.MEDIUM);
                t.setText(note);
                c.addView(t, c.indexOfChild(next), Page.full(0, ui.dp(10)));
            }
            next.setVisibility(View.VISIBLE);
            page.scroll.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, next.getBottom() + ui.dp(16) - page.scroll.getHeight())));
        };
        List<String> opts = options(m, progress.mistakes(), random);
        String head = getString(R.string.gx_question_of, at + 1, round.size());
        View card = fq != null ? GrammarQuiz.card(this, ui, fq, head, l, explain, done) : opts.size() >= 2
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
