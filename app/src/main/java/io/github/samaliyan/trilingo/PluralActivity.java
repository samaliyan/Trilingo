package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * German plurals, ten at a time: "das Haus → die …"; type the plural. Your saved German nouns first, then
 * nouns of your level and the levels below. After each answer the rule behind the plural, with examples,
 * so the next noun can be guessed (most feminine nouns take -(e)n, one-syllable neuter nouns -er …); a
 * missing umlaut counts as almost right; a noun answered wrong comes back at the end of the round, and is kept
 * (in this screen's own preferences) to come first in the next rounds until it is answered right at once.
 */
public final class PluralActivity extends Activity {
    private static final int N = 10;
    /** Nouns answered wrong that open a new round, at most. */
    private static final int MISSED_PER_ROUND = 5;
    /** The kept missed nouns (also written by Review when a plural is missed there). */
    static final String PREFS = "plural_drill", MISSED = "missed";
    /** Asked recently (while the app runs), so a new round brings other nouns. */
    private static final Set<String> recent = new HashSet<>();

    private Ui ui;
    private Store store;
    private Page page;
    private Lang explain;
    private final List<PluralDrill.Item> queue = new ArrayList<>();
    private final Set<PluralDrill.Item> again = new HashSet<>();
    private int at, right;
    /** The result of the answer shown (PluralDrill.RIGHT …), or -1 while the question is open. */
    private int result = -1;
    private String typed = "";
    private EditText input;
    private final Random random = new Random();
    /** The round has been set up (the word lists were read). */
    private boolean loaded;
    /** The round of before the screen was made anew (dark mode, process death); null: none. */
    private Bundle savedRound;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        explain = store.explainLang() == Lang.FA ? Lang.FA : Lang.EN;
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        page = new Page(this, ui, getString(R.string.plurals));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.warmUp(this);
        savedRound = saved != null && saved.getString("queue") != null ? saved : null;
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            loaded = true;
            if (!restore()) start();
        }));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (!loaded) {
            // made anew again before the lists were read: the round of before is kept as it was
            if (savedRound != null) out.putAll(savedRound);
            return;
        }
        out.putString("queue", PluralDrill.save(queue, again));
        out.putInt("at", at);
        out.putInt("right", right);
        out.putInt("result", result);
        // the question open: what is being typed
        out.putString("typed", result < 0 && input != null ? input.getText().toString() : typed);
    }

    /**
     * The round of before the screen was made anew (a switch to dark mode, or the app closed in the background):
     * the same nouns, the place, the score and the answer typed. False when there is none (or it does not fit).
     */
    private boolean restore() {
        Bundle b = savedRound;
        savedRound = null;
        if (b == null || !PluralDrill.restore(b.getString("queue"), queue, again)) return false;
        at = Math.max(0, Math.min(b.getInt("at"), queue.size()));
        right = Math.max(0, b.getInt("right"));
        result = at < queue.size() ? b.getInt("result", -1) : -1;
        if (result > PluralDrill.WRONG) result = -1;
        String t = b.getString("typed");
        typed = t == null ? "" : t;
        render();
        return true;
    }

    /** Back within the round asks: its answers count, and the nouns missed come first the next time. */
    @Override public void onBackPressed() {
        int answers = at + (result >= 0 ? 1 : 0);
        LeaveRound.ask(this, ui, answers > 0 && answers < queue.size(), R.string.round_quit_kept, this::finish);
    }

    @Override protected void onStop() {
        Speech.stop();
        super.onStop();
    }

    private void start() {
        queue.clear();
        again.clear();
        at = 0;
        right = 0;
        // saved nouns first (in a new order each round), then the level's nouns and the easier levels'
        List<String> saved = new ArrayList<>(), level = new ArrayList<>();
        for (Notebook.Card c : Store.notebook(this).saved(null)) if (c.lang == Lang.DE) saved.add(c.word);
        Collections.shuffle(saved, random);
        Levels lv = Lexicon.levels(Lang.DE);
        String mine = store.myLevel(Lang.DE);
        if (lv != null)
            for (String l : Grammar.LEVELS) {
                level.addAll(lv.words(l));
                if (l.equals(mine)) break;
            }
        Collections.shuffle(level, random);
        // the nouns answered wrong in earlier rounds come first (a few of them, newest first)
        List<String> missed = PluralDrill.missed(missedRecord());
        if (missed.size() > MISSED_PER_ROUND) missed = new ArrayList<>(missed.subList(0, MISSED_PER_ROUND));
        List<String> words = new ArrayList<>();
        for (String w : saved) if (!recent.contains(w)) words.add(w);
        for (String w : level) if (!recent.contains(w)) words.add(w);
        List<PluralDrill.Item> items = PluralDrill.items(PluralDrill.missedFirst(missed, words), Lexicon.nouns(), Lexicon.words(Lang.DE), N);
        if (items.size() < N) {
            // all asked lately: start over
            recent.clear();
            words.clear();
            words.addAll(saved);
            words.addAll(level);
            items = PluralDrill.items(PluralDrill.missedFirst(missed, words), Lexicon.nouns(), Lexicon.words(Lang.DE), N);
        }
        for (PluralDrill.Item i : items) recent.add(i.noun);
        queue.addAll(items);
        show();
    }

    private void show() {
        result = -1;
        typed = "";
        render();
    }

    private void render() {
        LinearLayout c = page.content;
        c.removeAllViews();
        if (queue.isEmpty()) {
            TextView t = ui.text(15, ui.sub, Ui.REGULAR);
            t.setText(R.string.plurals_none);
            c.addView(t);
            return;
        }
        if (at >= queue.size()) {
            done(c);
            return;
        }
        PluralDrill.Item item = queue.get(at);
        TextView count = ui.text(13, ui.sub, Ui.REGULAR);
        count.setText(getString(R.string.n_of_m, at + 1, queue.size()));
        c.addView(count, Page.full(0, ui.dp(8)));
        TextView task = ui.text(14, ui.sub, Ui.REGULAR);
        task.setText(R.string.plurals_task);
        c.addView(task, Page.full(0, ui.dp(6)));
        TextView q = ui.text(26, ui.text, Ui.MEDIUM);
        q.setText(Ui.in(Lang.DE, item.article + " " + item.noun + "  →  die …"));
        q.setTag("question");
        c.addView(ui.withSpeaker(q, item.article + " " + item.noun, Lang.DE), Page.full(0, ui.dp(4)));
        Dict dict = Lexicon.dict(Lang.DE);
        String meaning = dict == null ? "" : dict.summary(item.noun);
        if (!meaning.isEmpty()) {
            TextView m = ui.text(14, ui.sub, Ui.REGULAR);
            m.setText(meaning);
            Ui.bidi(m);
            c.addView(m, Page.full(0, ui.dp(12)));
        }

        input = new EditText(this);
        input.setHint(R.string.plurals_hint);
        input.setHintTextColor(ui.sub);
        input.setTextColor(ui.text);
        ui.textSize(input, 20);
        input.setSingleLine(true);
        // a plural is a noun: capital first letter; no suggestions that would give it away
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setBackground(ui.outline(ui.surface, result < 0 ? ui.fieldLine : result == PluralDrill.WRONG ? ui.danger
                : result == PluralDrill.RIGHT ? ui.good : ui.almost(), 14));
        input.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        input.setMinHeight(ui.dp(52));
        input.setText(typed);
        input.setEnabled(result < 0);
        input.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_DONE || e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                check();
                return true;
            }
            return false;
        });
        c.addView(new LetterKeys(this, ui, input, () -> true), Page.full());
        c.addView(input, Page.full(0, ui.dp(12)));

        if (result < 0) {
            PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));       // under each other with a large font
            TextView check = ui.pill(getString(R.string.check), true);
            check.setOnClickListener(v -> check());
            row.addView(check);
            TextView skip = ui.pill(getString(R.string.plurals_show), false);
            skip.setOnClickListener(v -> {
                typed = "";
                answer(PluralDrill.WRONG);
            });
            row.addView(skip);
            c.addView(row, Page.full());
            if (Feel.screenReader(this)) return;             // it reads the question first
            input.requestFocus();
            input.post(() -> {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null && input != null) imm.showSoftInput(input, 0);
            });
            return;
        }
        PluralDrill.Item now = shown(item);
        TextView verdict = ui.text(17, result == PluralDrill.WRONG ? ui.danger : result == PluralDrill.RIGHT ? ui.good : ui.almost(), Ui.MEDIUM);
        verdict.setText(verdict(now));
        verdict.setTag("verdict");
        c.addView(verdict, Page.full(0, ui.dp(6)));
        TextView a = ui.text(22, ui.text, Ui.MEDIUM);
        a.setText(Ui.in(Lang.DE, "die " + now.plural));
        c.addView(ui.withSpeaker(a, "die " + now.plural, Lang.DE), Page.full(0, ui.dp(8)));
        TextView rule = ui.text(15, ui.text, Ui.REGULAR);
        GrammarViews.explain(rule, PluralDrill.rule(now, explain));
        rule.setLineSpacing(0, 1.25f);
        rule.setBackground(ui.round(ui.surface, 14));
        rule.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        c.addView(rule, Page.full(0, ui.dp(12)));
        TextView next = ui.pill(getString(R.string.next), true);
        next.setOnClickListener(Ui.once(v -> {
            at++;
            show();
            ScreenReader.focus(page.content.findViewWithTag(at < queue.size() ? "question" : "score"));
        }));
        c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // the keyboard goes; the answer is said
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    /** With the plural to show once it is answered: the learner's own when it is the noun's second one. */
    private PluralDrill.Item shown(PluralDrill.Item item) {
        return result == PluralDrill.WRONG ? item : PluralDrill.written(typed, item);
    }

    private String verdict(PluralDrill.Item item) {
        return result == PluralDrill.RIGHT ? getString(R.string.correct)
                : result == PluralDrill.ALMOST ? getString(R.string.almost, "die " + item.plural) : getString(R.string.wrong);
    }

    private void check() {
        if (result >= 0 || input == null) return;
        typed = input.getText().toString();
        if (typed.trim().isEmpty()) return;
        answer(PluralDrill.check(typed, queue.get(at)));
    }

    private void answer(int r) {
        result = r;
        PluralDrill.Item item = shown(queue.get(at));
        boolean ok = r != PluralDrill.WRONG;
        if (ok && !again.contains(queue.get(at))) right++;
        if (!ok && again.add(queue.get(at))) queue.add(queue.get(at));
        // kept for the next rounds until answered right at the first try
        if (!ok) setMissedRecord(PluralDrill.addMissed(missedRecord(), item.noun));
        else if (!again.contains(queue.get(at))) setMissedRecord(PluralDrill.removeMissed(missedRecord(), item.noun));
        Store.notebook(this).practiced(ok, System.currentTimeMillis());
        render();
        ScreenReader.verdict(page.content.findViewWithTag("verdict"), ok ? verdict(item)
                : verdict(item) + ". " + getString(R.string.gq_right_answer, "die " + item.plural));
        if (Speech.canSpeak(Lang.DE) && !Feel.screenReader(this)) Speech.speak(this, "die " + item.plural, Lang.DE);
    }

    /** The nouns answered wrong, kept between rounds ({@link PluralDrill#missed}). */
    private String missedRecord() {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getString(MISSED, "");
    }

    private void setMissedRecord(String record) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(MISSED, record).apply();
    }

    private void done(LinearLayout c) {
        int first = queue.size() - again.size();
        TextView t = ui.text(20, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.score, right, first));
        t.setTag("score");
        c.addView(t, Page.full(ui.dp(8), ui.dp(16)));
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        TextView more = ui.pill(getString(R.string.drill_more), true);
        more.setOnClickListener(v -> {
            start();
            ScreenReader.focus(page.content.findViewWithTag("question"));
        });
        row.addView(more);
        TextView close = ui.pill(getString(R.string.done), false);
        close.setOnClickListener(v -> finish());
        row.addView(close);
        c.addView(row, Page.full());
        View focus = getCurrentFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && focus != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
    }
}
