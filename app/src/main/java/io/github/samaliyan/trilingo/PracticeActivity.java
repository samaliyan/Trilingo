package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Grammar exercises, five at a time, with "5 new questions" for another set:
 * "Practice" (for one lesson, or mixed up to a level) and "Find the mistake" (which sentence is correct?).
 */
public final class PracticeActivity extends Activity {
    static final String EXTRA_MODE = "mode", EXTRA_LESSON = "lesson", EXTRA_LANG = "lang", EXTRA_LEVEL = "level";
    static final String MODE_PRACTICE = "practice", MODE_MISTAKES = "mistakes";
    private static final int N = 5;
    /** Kept while the app runs, so "5 new questions" does not repeat questions from before. */
    private static Exercises exercises;

    private Ui ui;
    private Page page;
    private int answered, right;
    private final List<Exercises.Question> current = new ArrayList<>();
    /** What was answered to each question of {@link #current} (null: not yet): each counts once, and comes back. */
    private String[] given = new String[0];
    private Lang explain;

    /** Typed and not checked yet, by question: kept when the set is drawn again. */
    private final java.util.HashMap<Integer, String> drafts = new java.util.HashMap<>();

    @Override protected void onPause() {
        // (beside another app on a split screen, Android 8 and 9 pause the one not touched: it goes on reading)
        if (!isInMultiWindowMode() || isFinishing()) Speech.stop();          // the sentence being read does not go on behind the next screen
        super.onPause();
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // a wrong grammar answer goes into "My mistakes"
        final android.content.Context app = getApplicationContext();
        LessonCards.onMistake = mk -> Store.grammarProgress(app).recordMistake(mk.lessonId, mk.question, mk.given, mk.correct,
                System.currentTimeMillis());
        ui = Ui.of(this);
        ui.applyWindow(this);
        explain = new Store(this).explainLang();
        boolean mistakes = MODE_MISTAKES.equals(getIntent().getStringExtra(EXTRA_MODE));
        page = new Page(this, ui, getString(mistakes ? R.string.find_mistake
                : getIntent().getStringExtra(EXTRA_LESSON) == null ? R.string.hub_drills : R.string.practice_lesson));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        // a level chosen on this screen ("up to B1") is the one after it was made again, too
        if (saved != null && saved.containsKey("level")) getIntent().putExtra(EXTRA_LEVEL, saved.getString("level"));
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            if (!restore(saved)) next();
        }));
    }

    /** The set that was on the screen, its answers as they were; false when none was kept. */
    @SuppressWarnings("unchecked")
    private boolean restore(Bundle saved) {
        List<Exercises.Question> kept = saved == null ? null : KeptQuestions.unpack(saved.getSerializable("questions"));
        String[] was = saved == null ? null : saved.getStringArray("given");
        if (kept == null || kept.isEmpty() || was == null || was.length != kept.size()) return false;
        current.clear();
        current.addAll(kept);
        given = was;
        restorePlaced(saved, placing);
        Object typed = saved.getSerializable("drafts");
        if (typed instanceof java.util.Map) drafts.putAll((java.util.Map<Integer, String>) typed);
        answered = 0;
        right = 0;
        render(lesson());
        return true;
    }

    /** Back, once a question is answered and before all are: asks (the answers count, the set does not come again). */
    @Override public void onBackPressed() {
        LeaveRound.ask(this, ui, answered > 0 && answered < current.size(), R.string.round_quit_kept, this::finish);
    }

    /** "Put the words in order": the words placed so far, for each question. */
    private final java.util.HashMap<Integer, ArrayList<String>> placing = new java.util.HashMap<>();

    /** Reads what a screen saved under "placing" into {@code into}. */
    @SuppressWarnings("unchecked")
    static void restorePlaced(Bundle saved, java.util.Map<Integer, ArrayList<String>> into) {
        Object kept = saved == null ? null : saved.getSerializable("placing");
        if (kept instanceof java.util.Map) into.putAll((java.util.Map<Integer, ArrayList<String>>) kept);
    }

    /** The words placed before the card was drawn again: in the sentence, and gone from the words to tap. */
    static void showPlaced(List<String> placed, List<TextView> chips, TextView built) {
        if (placed.isEmpty()) return;
        List<TextView> free = new ArrayList<>(chips);
        for (String w : placed) for (TextView t : free) if (t.getText().toString().equals(w)) {
            t.setVisibility(View.INVISIBLE);
            t.setClickable(false);
            free.remove(t);
            break;
        }
        built.setText(String.join(" ", placed));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putSerializable("placing", new java.util.HashMap<>(placing));
        out.putSerializable("drafts", new java.util.HashMap<>(drafts));
        if (!current.isEmpty()) {
            out.putSerializable("questions", KeptQuestions.pack(current));
            out.putStringArray("given", given);
        }
        if (getIntent().hasExtra(EXTRA_LEVEL)) out.putString("level", getIntent().getStringExtra(EXTRA_LEVEL));
    }

    private Exercises exercises() {
        if (exercises == null && Lexicon.grammar() != null)
            exercises = new Exercises(Lexicon.grammar(), Lexicon.nouns(), Lexicon.germanLevels(), Lexicon.words(Lang.DE), new Random());
        return exercises;
    }

    private Grammar.Lesson lesson() {
        String id = getIntent().getStringExtra(EXTRA_LESSON);
        return id == null || Lexicon.grammar() == null ? null : Lexicon.grammar().get(id);
    }

    private Lang lang() {
        Grammar.Lesson l = lesson();
        if (l != null) return l.lang;
        Lang x = Lang.of(getIntent().getStringExtra(EXTRA_LANG));
        return x == null ? Lang.DE : x;
    }

    private void next() {
        Exercises ex = exercises();
        if (ex == null) return;
        boolean mistakes = MODE_MISTAKES.equals(getIntent().getStringExtra(EXTRA_MODE));
        Grammar.Lesson l = lesson();
        current.clear();
        placing.clear();
        drafts.clear();
        if (mistakes && l == null) current.addAll(ex.mistakesUpTo(lang(), getIntent().getStringExtra(EXTRA_LEVEL), N));
        else if (mistakes) current.addAll(ex.mistakes(lang(), l, N));
        else if (l != null) current.addAll(ex.practice(l, N));
        else current.addAll(ex.practice(lang(), getIntent().getStringExtra(EXTRA_LEVEL), N));
        answered = 0;
        right = 0;
        given = new String[current.size()];
        render(l);
    }

    private void render(Grammar.Lesson l) {
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView sub = ui.text(14, ui.sub, Ui.MEDIUM);
        String about = l != null ? l.title(explain) : (lang() == Lang.DE ? getString(R.string.grammar_german) : getString(R.string.grammar_english))
                + (getIntent().getStringExtra(EXTRA_LEVEL) == null ? "" : " · " + getString(R.string.up_to_level, getIntent().getStringExtra(EXTRA_LEVEL)));
        if (l != null) GrammarViews.show(sub, about, explain);        // the title in the explanation language
        else sub.setText(about);
        c.addView(sub, Page.full(0, ui.dp(8)));
        if (l == null && getIntent().getStringExtra(EXTRA_LEVEL) != null) {
            // the drills start at the learner's level: another level is chosen here
            sub.setText(getString(R.string.practice_level_change, about));
            sub.setTextColor(ui.accent);
            sub.setMinHeight(ui.dp(48));
            sub.setGravity(Gravity.CENTER_VERTICAL);
            sub.setBackground(ui.ripple(null, 12));
            sub.setOnClickListener(v -> chooseLevel());
        }
        if (current.isEmpty()) {
            TextView t = ui.text(16, ui.text, Ui.MEDIUM);
            t.setText(R.string.practice_none);
            c.addView(t, Page.full(ui.dp(24), 0));
            return;
        }
        for (int i = 0; i < current.size(); i++) c.addView(question(i + 1, current.get(i)));
        TextView score = ui.text(16, ui.text, Ui.MEDIUM);
        score.setGravity(Gravity.CENTER);
        score.setTag("score");
        score.setVisibility(View.GONE);
        c.addView(score, Page.full(ui.dp(8), ui.dp(8)));
        showScore();                                    // a set shown again with all its answers
        TextView more = ui.pill(getString(R.string.five_more), true);
        more.setOnClickListener(v -> {
            next();
            page.scroll.scrollTo(0, 0);
            ScreenReader.focus(page.content.findViewWithTag("question"));
        });
        more.setMinHeight(ui.dp(52));
        c.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Another level for the mixed drills: "up to A1" … "up to C1"; a new set at once. */
    private void chooseLevel() {
        String[] levels = new String[Grammar.LEVELS.length];
        for (int j = 0; j < levels.length; j++)
            levels[j] = getString(R.string.up_to_level, Grammar.LEVELS[j]) + "  ·  " + Grammar.levelName(Grammar.LEVELS[j], explain);
        new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.practice_which)
                .setItems(levels, (d, j) -> {
                    getIntent().putExtra(EXTRA_LEVEL, Grammar.LEVELS[j]);
                    next();
                    page.scroll.scrollTo(0, 0);
                })
                .show();
    }

    private void finished() {
        answered++;
        showScore();
    }

    /** The score under the set, once every question is answered. */
    private void showScore() {
        if (current.isEmpty() || answered < current.size()) return;
        View s = page.content.findViewWithTag("score");
        if (s instanceof TextView) {
            ((TextView) s).setText(getString(R.string.score, right, current.size()));
            s.setVisibility(View.VISIBLE);
        }
    }

    private LinearLayout box() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 18));
        b.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        b.setLayoutParams(Page.full(0, ui.dp(12)));
        return b;
    }

    private View question(int n, Exercises.Question q) {
        LinearLayout b = box();
        TextView num = ui.line(12, ui.accent, Ui.MEDIUM);
        num.setText(getString(R.string.question_n, n));
        b.addView(num);
        TextView p = ui.text(18, ui.text, Ui.MEDIUM);
        boolean voice = Speech.canSpeak(lang());
        if (q.audio()) {
            // a sentence to hear (or, with no voice for the language, its meaning) and the written choices
            p.setText(voice ? R.string.lesson_listen_task : R.string.lesson_listen_no_voice);
        } else {
            p.setText(ScreenReader.prompt(q, lang()));
        }
        p.setTag("question");
        p.setLineSpacing(0, 1.2f);
        GrammarViews.direction(p, Lang.EN);
        b.addView(p, Page.full(ui.dp(6), 0));
        if (q.audio() && voice) {
            TextView play = ui.pill(getString(R.string.lesson_listen_play), false);
            android.graphics.drawable.Drawable speaker = Icons.of(Icons.Kind.SPEAK, ui.accent);
            speaker.setBounds(0, 0, ui.dp(20), ui.dp(20));          // an icon has no size of its own
            play.setCompoundDrawablesRelative(speaker, null, null, null);
            play.setCompoundDrawablePadding(ui.dp(8));
            play.setPadding(ui.dp(16), ui.dp(6), ui.dp(18), ui.dp(6));
            int[] plays = {0};
            play.setOnClickListener(v -> Speech.speak(this, q.sentence, lang(), plays[0]++ == 0 ? 1f : 0.8f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(10);
            b.addView(play, lp);
        } else if (q.audio()) {
            TextView m = ui.text(16, ui.text, Ui.REGULAR);
            GrammarViews.show(m, q.explain, Lang.FA);
            b.addView(m, Page.full(ui.dp(6), 0));
        }
        if (!q.hint.isEmpty()) {
            TextView h = ui.text(14, ui.sub, Ui.REGULAR);
            boolean persian = Text.hasPersian(q.hint);
            GrammarViews.show(h, q.hint, persian ? Lang.FA : Lang.EN);
            b.addView(h, Page.full(ui.dp(4), 0));
        }
        TextView result = ui.text(14, ui.sub, Ui.REGULAR);
        result.setVisibility(View.GONE);
        result.setLineSpacing(0, 1.2f);
        int qi = n - 1;
        if (q.type == Exercises.Question.ORDER) order(b, q, qi, result);
        else if (q.typed()) typing(b, q, qi, result);
        else choice(b, q, qi, result);
        // already answered (drawn again after a rotation): reveal ran before the box and the link were added
        Boolean shownOk = result.getTag() instanceof Boolean ? (Boolean) result.getTag() : null;
        // once answered: the result, with a speaker for the right answer
        View resultBox = ui.withSpeaker(result, Exercises.spoken(q), lang());
        if (resultBox != result) {
            result.setVisibility(View.VISIBLE);
            resultBox.setVisibility(shownOk != null ? View.VISIBLE : View.GONE);
            resultBox.setTag("result");
        }
        b.addView(resultBox, Page.full(ui.dp(10), 0));
        if (q.lessonId != null && Lexicon.grammar() != null && Lexicon.grammar().get(q.lessonId) != null
                && !q.lessonId.equals(getIntent().getStringExtra(EXTRA_LESSON))) {
            Grammar.Lesson l = Lexicon.grammar().get(q.lessonId);
            TextView open = ui.text(14, ui.accent, Ui.MEDIUM);
            open.setText(getString(R.string.open_lesson, l.title(explain)));
            open.setPadding(0, ui.dp(10), 0, ui.dp(4));
            open.setMinHeight(ui.dp(48));
            open.setGravity(Gravity.CENTER_VERTICAL);
            open.setVisibility(Boolean.FALSE.equals(shownOk) ? View.VISIBLE : View.GONE);
            open.setTag("lesson");
            open.setOnClickListener(v -> GrammarViews.open(this, l));
            b.addView(open, Page.full());
        }
        return b;
    }

    private void reveal(LinearLayout b, TextView result, boolean ok, String text) {
        result.setText((ok ? getString(R.string.correct) : getString(R.string.wrong)) + (text.isEmpty() ? "" : "  " + text));
        result.setTextColor(ok ? ui.good : ui.danger);
        result.setVisibility(View.VISIBLE);
        result.setTag(ok);                          // read by question() when this runs while it is drawn
        View box = b.findViewWithTag("result");
        if (box != null) box.setVisibility(View.VISIBLE);
        View lesson = b.findViewWithTag("lesson");
        if (lesson != null && !ok) lesson.setVisibility(View.VISIBLE);
        if (ok) right++;
        // drawn with its answer again after a rotation, the card is not on the page yet: neither said nor counted
        if (b.isAttachedToWindow()) {
            ScreenReader.verdict(result, result.getText());
            Store.notebook(this).practiced(ok, System.currentTimeMillis());       // the streak and the progress page
        }
        finished();
    }

    private void choice(LinearLayout b, Exercises.Question q, int qi, TextView result) {
        List<TextView> buttons = new ArrayList<>();
        for (int i = 0; i < q.options.size(); i++) {
            final int k = i;
            TextView o = ui.text(16, ui.text, Ui.REGULAR);
            o.setText(ScreenReader.own(q.options.get(i), lang()));
            o.setMinHeight(ui.dp(48));
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
            o.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 14), 14));
            o.setClickable(true);
            o.setFocusable(true);
            o.setTextDirection(View.TEXT_DIRECTION_LTR);
            o.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
            buttons.add(o);
            b.addView(o, Page.full(ui.dp(8), 0));
            o.setOnClickListener(v -> {
                if (given[qi] != null) return;              // answered (a quick second tap): counted once
                given[qi] = q.options.get(k);
                for (TextView x : buttons) x.setClickable(false);
                boolean ok = k == q.answer;
                if (ok) Feel.right(o);
                else {
                    Feel.wrong(o);
                    LessonCards.mistake(q, getIntent().getStringExtra(EXTRA_LESSON), q.options.get(k));
                }
                showChoice(b, q, buttons, k, result);
            });
        }
        // shown again (a rotation): as it was answered
        int was = given[qi] == null ? -1 : q.options.indexOf(given[qi]);
        if (given[qi] != null) {
            for (TextView x : buttons) x.setClickable(false);
            if (was >= 0) showChoice(b, q, buttons, was, result);
            else reveal(b, result, false, q.explain);
        }
    }

    /** The answer tapped ({@code k}) and the right one marked, and the result. */
    private void showChoice(LinearLayout b, Exercises.Question q, List<TextView> buttons, int k, TextView result) {
        boolean ok = k == q.answer;
        if (q.answer >= 0 && q.answer < buttons.size()) {
            buttons.get(q.answer).setBackground(ui.outline(ui.surface, ui.good, 14));
            buttons.get(q.answer).setTextColor(ui.good);
        }
        if (!ok) {
            buttons.get(k).setBackground(ui.outline(ui.surface, ui.danger, 14));
            buttons.get(k).setTextColor(ui.danger);
        }
        reveal(b, result, ok, ok ? "" : q.audio() ? q.right() + "  " + q.explain : q.explain);
        if (!ok) why(b, q, q.options.get(k));
    }

    /**
     * Under a wrong answer: why the right one is right and the lesson's note on this mistake, in the explanation
     * language ({@link GrammarViews#afterWrong}); drawn once per question, also when it is shown again.
     */
    private void why(LinearLayout b, Exercises.Question q, String given) {
        if (b.findViewWithTag("why") != null) return;
        Grammar.Lesson l = q.lessonId == null || Lexicon.grammar() == null ? null : Lexicon.grammar().get(q.lessonId);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setTag("why");
        GrammarViews.afterWrong(this, ui, box, q, l, given, explain);
        if (box.getChildCount() > 0) b.addView(box, Page.full());
    }

    /** Type the answer, then Check: any case, ae/oe/ue/ss for umlauts ({@link Exercises#accepts}). */
    private void typing(LinearLayout b, Exercises.Question q, int qi, TextView result) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText in = new android.widget.EditText(this);
        in.setHint(R.string.lesson_answer_field);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 17);
        // one logical line (Enter = Check, no autocorrect) that wraps on screen for a long sentence
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setHorizontallyScrolling(false);
        in.setMaxLines(4);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setTextDirection(View.TEXT_DIRECTION_LTR);
        in.setBackground(ui.outline(ui.bg, ui.fieldLine, 12));
        in.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        in.setMinHeight(ui.dp(48));
        in.setContentDescription(getString(R.string.lesson_answer_field));
        row.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView check = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = ui.dp(10);
        row.addView(check, cp);
        b.addView(row, Page.full(ui.dp(10), 0));
        if (given[qi] != null) {                       // shown again (a rotation): as it was answered
            boolean ok = Exercises.accepts(q, given[qi]);
            in.setText(given[qi]);
            in.setEnabled(false);
            in.setTextColor(ok ? ui.good : ui.danger);
            check.setVisibility(View.GONE);
            reveal(b, result, ok, ok ? "" : Exercises.spoken(q));
            if (!ok) why(b, q, given[qi]);
            return;
        }
        in.setText(drafts.get(qi));
        in.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int n, int c) { }

            @Override public void onTextChanged(CharSequence t, int a, int n, int c) { }

            @Override public void afterTextChanged(android.text.Editable e) {
                drafts.put(qi, e.toString());
            }
        });
        Runnable submit = () -> {
            String typed = in.getText().toString().trim();
            if (typed.isEmpty() || given[qi] != null) return;     // answered (Check and Done at once): counted once
            given[qi] = typed;
            boolean ok = Exercises.accepts(q, typed);
            in.setEnabled(false);
            in.setTextColor(ok ? ui.good : ui.danger);
            check.setVisibility(View.GONE);
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(in.getWindowToken(), 0);
            if (ok) Feel.right(in);
            else {
                Feel.wrong(in);
                LessonCards.mistake(q, getIntent().getStringExtra(EXTRA_LESSON), typed);
            }
            reveal(b, result, ok, ok ? "" : Exercises.spoken(q));
            if (!ok) why(b, q, typed);
        };
        check.setOnClickListener(v -> submit.run());
        in.setOnEditorActionListener((v, action, e) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    && (e == null || e.getKeyCode() != android.view.KeyEvent.KEYCODE_ENTER || e.getAction() != android.view.KeyEvent.ACTION_DOWN)) return false;
            submit.run();
            return true;
        });
    }

    /** Tap the words in order; tap a placed word to take it back. Checked when all words are placed. */
    private void order(LinearLayout b, Exercises.Question q, int qi, TextView result) {
        TextView built = ui.text(17, ui.text, Ui.MEDIUM);
        built.setMinHeight(ui.dp(48));
        built.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        built.setBackground(ui.round(ui.bg, 12));
        built.setHint(R.string.order_hint);
        built.setHintTextColor(ui.sub);
        b.addView(built, Page.full(ui.dp(10), 0));
        Flow words = new Flow(this, ui.dp(8));
        b.addView(words, Page.full(ui.dp(10), 0));
        ArrayList<String> placed = placing.containsKey(qi) ? placing.get(qi) : new ArrayList<>();
        placing.put(qi, placed);
        List<TextView> chips = new ArrayList<>();
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            built.setText(String.join(" ", placed));
            ScreenReader.order(built, lang(), false);
            if (placed.size() < q.options.size()) ScreenReader.focus(built);       // the word tapped is gone from under the finger
            else {
                if (given[qi] != null) return;
                given[qi] = String.join(" ", placed);
                for (TextView t : chips) t.setClickable(false);
                built.setClickable(false);
                boolean ok = Exercises.ordered(q, String.join(" ", placed));
                built.setTextColor(ok ? ui.good : ui.danger);
                if (ok) built.setText(q.explain);          // with its capital and full stop
                ScreenReader.order(built, lang(), true);
                if (ok) Feel.right(built);
                else {
                    Feel.wrong(built);
                    LessonCards.mistake(q, getIntent().getStringExtra(EXTRA_LESSON), String.join(" ", placed));
                }
                reveal(b, result, ok, ok ? "" : q.explain);
                if (!ok) {
                    why(b, q, given[qi]);
                    mine(b, q, qi, built, result);
                }
            }
        };
        for (String w : q.options) {
            TextView chip = ui.pill(w, false);
            chip.setAllCaps(false);
            chip.setContentDescription(ScreenReader.with(this, R.string.lesson_word_desc, w, lang()));
            chip.setOnClickListener(v -> {
                if (given[qi] != null) return;
                placed.add(w);
                chip.setVisibility(View.INVISIBLE);
                chip.setClickable(false);
                refresh[0].run();
            });
            chips.add(chip);
            words.addView(chip);
        }
        built.setOnClickListener(v -> {                    // take the last word back
            if (placed.isEmpty() || placed.size() == q.options.size()) return;
            String last = placed.remove(placed.size() - 1);
            for (TextView t : chips) if (t.getVisibility() == View.INVISIBLE && t.getText().toString().equals(last)) {
                t.setVisibility(View.VISIBLE);
                t.setClickable(true);
                break;
            }
            refresh[0].run();
        });
        if (given[qi] == null) showPlaced(placed, chips, built);
        ScreenReader.order(built, lang(), false);
        if (given[qi] != null) {                       // shown again (a rotation): the order given
            boolean ok = Exercises.ordered(q, given[qi]);
            built.setText(ok ? q.explain : given[qi]);
            ScreenReader.order(built, lang(), true);
            built.setClickable(false);
            built.setTextColor(ok ? ui.good : ui.danger);
            for (TextView t : chips) {
                t.setVisibility(View.INVISIBLE);
                t.setClickable(false);
            }
            reveal(b, result, ok, ok ? "" : q.explain);
            if (!ok) {
                why(b, q, given[qi]);
                b.post(() -> mine(b, q, qi, built, result));       // under the result, which is added after this
            }
        }
    }

    /** "My order is right too": the answer counts as right, and the mistake just kept leaves the list. */
    private void mine(LinearLayout b, Exercises.Question q, int qi, TextView built, TextView result) {
        GrammarViews.mineRight(this, ui, b, () -> {
            if (q.explain.equals(given[qi])) return;
            given[qi] = q.explain;
            right++;
            Store.grammarProgress(this).rightAfterAll(q.text());
            Store.notebook(this).rightAfterAll(System.currentTimeMillis());
            built.setTextColor(ui.good);
            result.setText(R.string.correct);
            result.setContentDescription(null);
            result.setTextColor(ui.good);
            View lesson = b.findViewWithTag("lesson");
            if (lesson != null) lesson.setVisibility(View.GONE);
            for (String t : new String[]{"why", "mine"}) {
                View v = b.findViewWithTag(t);
                if (v != null) b.removeView(v);
            }
            Feel.right(built);
            showScore();
        });
    }

    /** Lays out its children in rows, wrapping like words in a line of text (each row centred, if asked). */
    static final class Flow extends android.view.ViewGroup {
        private final int gap;
        private final boolean center;

        Flow(android.content.Context c, int gap) {
            this(c, gap, false);
        }

        Flow(android.content.Context c, int gap, boolean center) {
            super(c);
            this.gap = gap;
            this.center = center;
        }

        @Override protected void onMeasure(int ws, int hs) {
            int width = MeasureSpec.getSize(ws);
            int room = Math.max(0, width - getPaddingLeft() - getPaddingRight());     // its padding is kept clear
            int x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                ch.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (x > 0 && x + ch.getMeasuredWidth() > room) {
                    x = 0;
                    y += rowH + gap;
                    rowH = 0;
                }
                x += ch.getMeasuredWidth() + gap;
                rowH = Math.max(rowH, ch.getMeasuredHeight());
            }
            setMeasuredDimension(width, Math.max(getSuggestedMinimumHeight(), getPaddingTop() + y + rowH + getPaddingBottom()));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int left = getPaddingLeft(), top = getPaddingTop();
            int room = Math.max(0, r - l - left - getPaddingRight());
            int x = 0, y = 0, rowH = 0, rowStart = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (x > 0 && x + ch.getMeasuredWidth() > room) {
                    shift(rowStart, i, room - (x - gap));
                    rowStart = i;
                    x = 0;
                    y += rowH + gap;
                    rowH = 0;
                }
                ch.layout(left + x, top + y, left + x + ch.getMeasuredWidth(), top + y + ch.getMeasuredHeight());
                x += ch.getMeasuredWidth() + gap;
                rowH = Math.max(rowH, ch.getMeasuredHeight());
            }
            shift(rowStart, getChildCount(), room - (x - gap));
        }

        /** Centres the row of children {@code from} to {@code to} (exclusive), which leaves {@code free} pixels. */
        private void shift(int from, int to, int free) {
            if (!center || free <= 0) return;
            for (int i = from; i < to; i++) getChildAt(i).offsetLeftAndRight(free / 2);
        }
    }
}
