package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * One grammar lesson as a row of short cards ({@link LessonCards}): the explanation, questions, the table,
 * all examples and a last card with the result; swipe or Next / Back. "Whole lesson" ({@link #EXTRA_WHOLE})
 * shows everything on one scrolling page: explanation, table, examples (with translations and a speaker
 * button), practice and related lessons. A review ({@link #EXTRA_REVIEW}) is the lesson's questions again.
 * A lesson not done yet starts with a guess (not scored); a wrong answer shows why and the lesson's note on
 * that mistake; the last card asks for a sentence of one's own ("Now you"); examples can be saved for Review.
 */
public final class LessonActivity extends Activity {
    private UndoBar undoBar;
    static final String EXTRA_ID = "id", EXTRA_WHOLE = "whole", EXTRA_REVIEW = "review";
    /**
     * Opened where no path is behind it (a word's grammar on Translate): "Back to path" opens the Grammar
     * reference. Otherwise it simply goes back to the screen that opened the lesson (Learn's path, the reference).
     */
    static final String EXTRA_TO_REFERENCE = "toReference";

    private Ui ui;
    private Store store;
    private GrammarProgress progress;
    private boolean canSpeak, whole, review;
    private Grammar.Lesson lesson;

    // the whole lesson on one page
    private LinearLayout content;
    private ScrollView scroll;

    // the cards
    private FrameLayout host;
    private LinearLayout nav;
    private Segments segments;
    private List<LessonCards.Card> cards;
    private final List<Exercises.Question> questions = new ArrayList<>();
    private final Set<Integer> translationQs = new HashSet<>();
    private char[] answers = new char[0];
    private int pos;
    /** The seed of this run's questions: the same questions come back (rotation, Continue) with their answers. */
    private long seed;
    private boolean finished, started;
    private GestureDetector swipe;
    private boolean noSwipe, dragging;
    private float downX, downY;
    private int slop;
    private final List<View> noSwipeViews = new ArrayList<>();
    private Bundle saved;
    /** "Guess, then see why": the question before the explanation, not scored; null: no guess card in this run. */
    private Exercises.Question guess;
    /** The option tapped for {@link #guess}, -1: not yet. */
    private int guessAnswer = -1;
    /** "Now you" on the last card: the sentence being written, and the one checked (its results shown); null: none. */
    private String nowYouDraft = "", nowYouChecked;
    /** Counts the "Now you" checks: a result that is not the latest one is not shown. */
    private int nowYouGen;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Net.start(this);                                 // the disk caches for pictures and meanings
        // a wrong grammar answer goes into "My mistakes"
        final android.content.Context app = getApplicationContext();
        LessonCards.onMistake = mk -> Store.grammarProgress(app).recordMistake(mk.lessonId, mk.question, mk.given, mk.correct,
                System.currentTimeMillis());
        this.saved = saved;
        if (saved != null) {
            placeKept = saved.getFloat("place", -1);
            guessAnswer = saved.getInt("guessAnswer", -1);
            nowYouDraft = saved.getString("nowYouDraft", "");
            nowYouChecked = saved.getString("nowYouChecked");
        }
        store = new Store(this);
        ui = Ui.of(this);
        ui.applyWindow(this);
        progress = Store.grammarProgress(this);
        whole = getIntent().getBooleanExtra(EXTRA_WHOLE, false);
        review = getIntent().getBooleanExtra(EXTRA_REVIEW, false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(4), ui.dp(8), ui.dp(8), ui.dp(4));
        if (whole) {
            ImageButton back = ui.iconButton(Icons.Kind.BACK, ui.text, getString(R.string.back));
            back.setOnClickListener(v -> finish());
            bar.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            TextView title = ui.new Title(18, this);
            title.setText(R.string.lesson_whole);
            title.setPadding(ui.dp(4), 0, 0, 0);
            bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            bar.addView(GrammarViews.explainButton(this, ui, store, this::build));
            root.addView(bar);
            scroll = new ScrollView(this);
            content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(ui.sidePadding(720, 16), ui.dp(8), ui.sidePadding(720, 16), ui.dp(32));
            scroll.addView(content);
            root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        } else {
            ImageButton close = ui.iconButton(Icons.Kind.CLOSE, ui.text, getString(R.string.lesson_close));
            close.setOnClickListener(v -> finish());
            bar.addView(close, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            segments = new Segments(this);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ui.dp(24), 1);
            sp.leftMargin = ui.dp(4);
            sp.rightMargin = ui.dp(10);
            bar.addView(segments, sp);
            bar.addView(GrammarViews.explainButton(this, ui, store, this::build));
            ImageButton all = ui.iconButton(Icons.Kind.LIST, ui.text, getString(R.string.lesson_whole));
            all.setOnClickListener(Ui.once(v -> openWhole()));
            bar.addView(all, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            root.addView(bar);
            host = new FrameLayout(this);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
            hp.leftMargin = ui.sidePadding(640, 16);
            hp.rightMargin = hp.leftMargin;
            hp.topMargin = ui.dp(8);
            root.addView(host, hp);
            nav = new LinearLayout(this);
            nav.setGravity(Gravity.CENTER_VERTICAL);
            nav.setPadding(ui.sidePadding(640, 16), ui.dp(12), ui.sidePadding(640, 16), ui.dp(16));
            root.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
            swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (a == null || b == null || cards == null) return false;
                    float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                    if (Math.abs(dx) < ui.dp(80) || Math.abs(dx) < 2 * Math.abs(dy) || Math.abs(vx) < ui.dp(300)) return false;
                    if (dx < 0) next();
                    else prev();
                    return true;
                }
            });
        }
        undoBar = new UndoBar(this, ui, root);         // "Removed from review · Undo" after a star is tapped off
        setContentView(root);

        // the app-wide voice: once it has answered, the examples get their speaker buttons
        Speech.whenReady(this, speechReady);
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (!isDestroyed()) build();
        }));
    }

    /**
     * Where the page stood before the screen was made anew: which of its parts was at the top and how much of it was
     * scrolled by (2.25: a quarter of the third), as a turned page has other heights; -1 once it stands there again.
     */
    private float placeKept = -1;

    private static float place(ScrollView sv, ViewGroup parts) {
        int y = sv.getScrollY();
        for (int i = 0; y > 0 && i < parts.getChildCount(); i++) {
            View v = parts.getChildAt(i);
            if (v.getHeight() > 0 && v.getBottom() > y) return i + Math.max(0, Math.min(0.99f, (y - v.getTop()) / (float) v.getHeight()));
        }
        return 0;
    }

    /** Back to {@code at} once the new page is laid out. */
    private void toPlace(ScrollView sv, ViewGroup parts, float at) {
        placeKept = at;
        sv.post(() -> {
            if (placeKept < 0) return;
            placeKept = -1;
            View v = parts.getChildAt((int) at);
            if (at > 0 && v != null) sv.scrollTo(0, Math.round(v.getTop() + (at - (int) at) * v.getHeight()));
        });
    }

    /** The place of the page or card shown now. */
    private float placeNow() {
        if (placeKept >= 0) return placeKept;
        if (whole) return scroll == null || content == null ? 0 : place(scroll, content);
        ScrollView sv = host == null || host.getChildCount() == 0 ? null : (ScrollView) host.getChildAt(0);
        return sv == null ? 0 : place(sv, (ViewGroup) sv.getChildAt(0));
    }

    /** Kept, so that a closed screen can be taken off the voice's waiting list. */
    private final Runnable speechReady = () -> {
        if (isDestroyed()) return;
        canSpeak = true;
        if (lesson != null) build();
    };

    @Override protected void onPause() {
        if (move != null) move.pause();     // the prefix stops moving (and stays in its place) when the screen is left
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (move != null) move.resume();    // and moves again on return, if the sentence is on screen
    }

    @Override protected void onDestroy() {
        if (undoBar != null) undoBar.hide();
        stopMoving();
        Speech.cancel(speechReady);
        super.onDestroy();
    }

    @Override protected void onStop() {
        Speech.stop();          // a long explanation does not go on reading behind another screen
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putFloat("place", placeNow());
        out.putInt("pos", pos);
        out.putString("answers", new String(answers));
        out.putBoolean("finished", finished);
        out.putString("finishedWith", finishedWith);
        out.putLong("seed", seed);
        out.putStringArray("typed", typed);
        out.putStringArray("drafts", drafts);
        out.putSerializable("placing", new java.util.HashMap<>(placing));
        out.putIntegerArrayList("played", new ArrayList<>(played));
        out.putBoolean("guess", guess != null);
        out.putInt("guessAnswer", guessAnswer);
        out.putString("nowYouDraft", nowYouDraft);
        if (nowYouChecked != null) out.putString("nowYouChecked", nowYouChecked);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (swipe != null) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                noSwipe = inNoSwipe(e.getRawX(), e.getRawY());
                dragging = false;
                downX = e.getRawX();
                downY = e.getRawY();
            }
            if (!noSwipe) swipe.onTouchEvent(e);
            if (!noSwipe && !dragging && action == MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(e.getRawX() - downX), dy = Math.abs(e.getRawY() - downY);
                if (dx > slop && dx > dy) {
                    // a sideways drag turns the card: the view under the finger (an answer) gets no click
                    dragging = true;
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
            }
            if (dragging) return true;
        }
        return super.dispatchTouchEvent(e);
    }

    /** A swipe that starts on the table scrolls the table, it does not turn the card. */
    private boolean inNoSwipe(float x, float y) {
        int[] at = new int[2];
        for (View v : noSwipeViews) {
            if (!v.isShown()) continue;
            v.getLocationOnScreen(at);
            if (x >= at[0] && x < at[0] + v.getWidth() && y >= at[1] && y < at[1] + v.getHeight()) return true;
        }
        return false;
    }

    /** {@code v} with a speaker for {@code text} at its end, once the voice has this language. */
    private View say(View v, String text, Lang l) {
        return canSpeak && Speech.has(l) ? ui.withSpeaker(v, text, l) : v;
    }

    private void speak(String text) {
        Speech.speak(this, text, lesson.lang);
    }

    private void build() {
        Grammar g = Lexicon.grammar();
        if (g == null) return;
        lesson = g.get(getIntent().getStringExtra(EXTRA_ID));
        if (lesson == null) {
            finish();
            return;
        }
        if (whole) {
            buildWhole(g);
            return;
        }
        setTitle(lesson.title(store.explainLang()));      // the screen's name for a screen reader (no title is shown)
        if (!started) start();
        // the explanation language may have changed: the cards are planned again, on the same card
        if (!review) {
            List<LessonCards.Card> was = cards;
            cards = LessonCards.plan(lesson, store.explainLang(), questions.size(), guess != null);
            pos = LessonCards.map(was, pos, cards);
        }
        pos = Math.max(0, Math.min(pos, cards.size() - 1));
        render(0);
    }

    /** The first build: the questions, and where to go on from. */
    private void start() {
        started = true;
        long now = System.currentTimeMillis();
        GrammarProgress.State s = progress.get(lesson.id);
        progress.opened(lesson.id, now);
        if (review && !progress.done(lesson.id)) review = false;
        int n = review ? 3 : LessonCards.questionCount(lesson, store.explainLang());
        // the same seed makes the same questions: after a rotation, or when the lesson is continued. After an update of
        // the app it makes others: then new ones, not answered yet, and the lesson goes on before its first question
        int version = Ui.versionCode(this);
        if (saved != null && !LessonCards.sameQuestions(saved.getLong("seed", 0), version)) {
            saved = null;
            placeKept = -1;
        }
        boolean midway = saved == null && !review && s != null && s.midway(), resume = midway && LessonCards.sameQuestions(s.seed, version);
        int left = s == null ? 0 : s.pos;
        // the run goes on with as many questions as it had: the explanation language, changed meanwhile, has more or fewer
        String kept = saved != null ? saved.getString("answers", "") : resume ? s.answers : "";
        if (!kept.isEmpty() && !review) n = kept.length();
        if (saved != null) seed = saved.getLong("seed", 0);
        else if (resume) seed = s.seed;
        else seed = LessonCards.seed(new Random(), version);
        make(n, saved != null && saved.containsKey("guess") ? (Boolean) saved.getBoolean("guess") : null, resume, s);
        if (saved != null) {
            pos = saved.getInt("pos", 0);
            finished = saved.getBoolean("finished", false);
            finishedWith = saved.getString("finishedWith");
            String a = saved.getString("answers", "");
            boolean same = a.length() == answers.length;
            if (same) answers = a.toCharArray();
            String[] t = saved.getStringArray("typed");
            if (t != null && t.length == typed.length) typed = t;
            String[] d = saved.getStringArray("drafts");
            if (d != null && d.length == drafts.length) drafts = d;
            if (same) PracticeActivity.restorePlaced(saved, placing);
            ArrayList<Integer> heard = saved.getIntegerArrayList("played");
            if (heard != null) played.addAll(heard);
        } else if (resume) {
            // go on where the lesson was left, with its questions: the same card in the cards planned now
            // (another explanation language groups them differently; the guess card may not be there now)
            pos = leftPlan != null ? LessonCards.map(leftPlan, left, cards) : left;
            if (s.answers.length() == answers.length) answers = s.answers.toCharArray();
        } else if (midway) pos = Math.min(left, Math.max(0, LessonCards.firstQuestion(cards)));
    }

    /** The cards a run continued was left on ({@link LessonCards#savedPlan}); null: not continued, or not known. */
    private List<LessonCards.Card> leftPlan;

    /**
     * The questions of {@link #seed} and the cards with them. {@code guessing}: with a guess card or without one; null: as a
     * new run or the one continued ({@code resume}, {@code s}) has it.
     */
    private void make(int n, Boolean guessing, boolean resume, GrammarProgress.State s) {
        questions.clear();
        translationQs.clear();
        guess = null;
        Random rnd = new Random(seed);
        Exercises ex = null;
        if (Lexicon.grammar() != null) {
            ex = new Exercises(Lexicon.grammar(), Lexicon.nouns(), Lexicon.germanLevels(), Lexicon.words(Lang.DE), rnd);
            try {
                questions.addAll(ex.practice(lesson, n));
            } catch (RuntimeException ignored) {
                // the questions below instead
            }
        }
        while (questions.size() > n) questions.remove(questions.size() - 1);
        int own = questions.size();
        LessonCards.fill(questions, lesson, n, rnd);
        for (int i = own; i < questions.size(); i++) translationQs.add(i);
        LessonCards.seenFirst(questions, own, lesson);
        // a lesson not done yet starts with a guess (made after the questions: they stay the same for the seed);
        // a lesson continued gets it only when it was started with it (progress kept before had no guess card).
        // The cards it was left on are found again even when the explanation language was changed since.
        leftPlan = resume ? LessonCards.savedPlan(lesson, store.explainLang(),
                s.answers.isEmpty() ? questions.size() : s.answers.length(), s.cards) : null;
        boolean withGuess = guessing != null ? guessing : !review && LessonCards.guessFirst(progress.done(lesson.id), resume, leftPlan);
        if (withGuess && ex != null) {
            ex.allow(Exercises.Question.CHOICE, Exercises.Question.ARTICLE);
            // not one of the scored questions (a set may repeat questions): its answer would be seen first
            for (int tries = 0; tries < 4 && guess == null; tries++) {
                try {
                    List<Exercises.Question> g = ex.practice(lesson, 1);
                    if (!g.isEmpty() && LessonCards.guessable(g.get(0), questions)) guess = g.get(0);
                } catch (RuntimeException ignored) {
                    break;                                 // no guess card then
                }
            }
        }
        if (guess == null) guessAnswer = -1;
        answers = new char[questions.size()];
        Arrays.fill(answers, '-');
        typed = new String[questions.size()];
        drafts = new String[questions.size()];
        cards = review ? LessonCards.review(questions.size()) : LessonCards.plan(lesson, store.explainLang(), questions.size(), guess != null);
    }

    private int right() {
        int n = 0;
        for (char c : answers) if (c == '1') n++;
        return n;
    }

    private void next() {
        if (cards != null && pos < cards.size() - 1) go(pos + 1, 1);
    }

    private void prev() {
        if (pos > 0) go(pos - 1, -1);
    }

    private void go(int to, int dir) {
        pos = to;
        if (!review && !finished) progress.at(lesson.id, pos, cards.size(), new String(answers), seed);
        render(dir);
    }

    private void openWhole() {
        startActivity(new Intent(this, LessonActivity.class).putExtra(EXTRA_ID, lesson.id).putExtra(EXTRA_WHOLE, true));
    }

    // ================================================================== the cards

    private void render(int dir) {
        float place = dir == 0 ? placeNow() : 0;       // the same card drawn again stays where it was
        stopMoving();
        View focused = getCurrentFocus();               // a typed answer's keyboard does not stay over the next card
        if (focused != null) {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
        LessonCards.Card card = cards.get(pos);
        boolean last = card.type == LessonCards.DONE;
        String now = new String(answers);
        // a lesson not done yet is done only with at least half of its questions right (1.96): fewer, and its
        // last card offers the questions again ("Almost there"); a lesson done before keeps being reviewed
        boolean doneBefore = review || progress.done(lesson.id);
        notYet = last && !doneBefore && !LessonCards.passed(right(), answers.length);
        if (last && !notYet && LessonCards.shouldRecord(finished, finishedWith, now, answers.length, doneBefore)) {
            // the result card shows these answers, so these are kept: the first time the lesson is done (a question
            // not answered counts as wrong), and again when questions were answered after it (the best result is
            // kept, the review date stays). A done lesson without questions has no result: its review date stays.
            progress.finish(lesson.id, right(), answers.length, System.currentTimeMillis());
            finishedWith = now;
        }
        if (last && !notYet) finished = true;
        if (notYet) {
            // left here, the lesson goes on at its questions (new ones), not at its first card
            int at = LessonCards.firstQuestion(cards);
            char[] none = new char[answers.length];
            Arrays.fill(none, '-');
            if (at > 0) progress.at(lesson.id, at, cards.size(), new String(none), LessonCards.seed(new Random(), Ui.versionCode(this)));
        }
        segments.set(cards.size(), pos, last);
        segments.setContentDescription(getString(R.string.lesson_progress_desc, pos + 1, cards.size()));
        noSwipeViews.clear();
        Lang ex = store.explainLang();

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 24));
        box.setPadding(ui.dp(20), ui.dp(22), ui.dp(20), ui.dp(22));
        sv.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        switch (card.type) {
            case LessonCards.EXPLAIN: explainCard(box, card, ex); break;
            case LessonCards.TABLE:
                box.addView(label(getString(R.string.grammar_table)));
                for (int t = 0; t < lesson.tables.size(); t++)
                    box.addView(table(t, true, Integer.MAX_VALUE), Page.full(ui.dp(14), 0));
                break;
            case LessonCards.EXAMPLES:
                box.addView(label(getString(R.string.examples)));
                for (int i : card.items) box.addView(example(lesson.examples.get(i), i, ex, true), Page.full(ui.dp(12), 0));
                break;
            case LessonCards.QUESTION: questionCard(box, card.items.get(0)); break;
            case LessonCards.GUESS: guessCard(box, ex); break;
            case LessonCards.SUMMARY:
                box.addView(label(getString(R.string.lesson_summary)));
                box.addView(summary(ex, true), Page.full(ui.dp(10), 0));
                break;
            default: doneCard(box, ex); break;
        }
        host.removeAllViews();
        host.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (dir != 0) {
            sv.setAlpha(0f);
            sv.setTranslationX(dir * ui.dp(36));
            sv.animate().alpha(1f).translationX(0).setDuration(180).start();
        }
        toPlace(sv, box, place);
        navigation(last);
        if (dir != 0) {
            View ask = box.findViewWithTag("question");
            ScreenReader.focus(ask != null ? ask : box.getChildAt(0));
        }
    }

    /**
     * Back / Next under a card (Skip under a question not answered yet); under the last card: Back to path / Next
     * lesson, or Try the questions again when fewer than half were right.
     */
    private void navigation(boolean last) {
        nav.removeAllViews();
        if (last && notYet) {
            TextView path = button(getString(R.string.lesson_back_to_path), false);
            path.setOnClickListener(v -> backToPath());
            nav.addView(path, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            TextView again = button(getString(R.string.lesson_try_again), true);
            again.setOnClickListener(Ui.once(v -> tryAgain()));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            ap.leftMargin = ui.dp(10);
            nav.addView(again, ap);
            return;
        }
        if (last) {
            TextView path = button(getString(R.string.lesson_back_to_path), false);
            path.setOnClickListener(v -> backToPath());
            nav.addView(path, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            Grammar.Lesson nx = nextLesson();
            if (nx != null) {
                TextView n = button(getString(R.string.lesson_next_lesson), true);
                n.setOnClickListener(Ui.once(v -> {
                    // the next lesson goes back to the same screen as this one
                    startActivity(new Intent(this, LessonActivity.class).putExtra(EXTRA_ID, nx.id)
                            .putExtra(EXTRA_TO_REFERENCE, getIntent().getBooleanExtra(EXTRA_TO_REFERENCE, false)));
                    finish();
                }));
                LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                np.leftMargin = ui.dp(10);
                nav.addView(n, np);
            }
            return;
        }
        if (pos > 0) {
            TextView b = button(getString(R.string.back), false);
            b.setOnClickListener(v -> prev());
            nav.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        // a question not answered yet: Skip, not Next (it counts as wrong), so going past it is a choice
        LessonCards.Card here = cards.get(pos);
        boolean open = here.type == LessonCards.QUESTION && here.items.get(0) < answers.length && answers[here.items.get(0)] == '-';
        TextView n = button(getString(open ? R.string.lesson_skip : R.string.next), !open);
        n.setOnClickListener(v -> next());
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, pos > 0 ? 2 : 1);
        if (pos > 0) np.leftMargin = ui.dp(10);
        nav.addView(n, np);
    }

    /** Fewer than half right on a lesson not done yet: its last card, whose button gives the questions again. */
    private boolean notYet;

    /**
     * Questions once more, from the first: new ones, not those whose answers were just shown (of a few sets the one with
     * the fewest of them).
     */
    private void tryAgain() {
        Set<String> had = new HashSet<>();
        for (Exercises.Question q : questions) had.add(Exercises.key(q));
        int n = questions.size(), version = Ui.versionCode(this), fewest = Integer.MAX_VALUE;
        boolean guessing = guess != null;
        long best = seed;
        Random rnd = new Random();
        for (int i = 0; i < 4 && fewest > 0; i++) {
            seed = LessonCards.seed(rnd, version);
            make(n, guessing, false, null);
            int same = 0;
            for (Exercises.Question q : questions) if (had.contains(Exercises.key(q))) same++;
            if (questions.size() < n) same += 100;
            if (same < fewest) {
                fewest = same;
                best = seed;
            }
        }
        if (seed != best) {
            seed = best;
            make(n, guessing, false, null);
        }
        placing.clear();
        played.clear();
        guessAnswer = -1;                                  // another question to guess, not answered yet
        finishedWith = null;
        finished = false;
        notYet = false;
        int at = LessonCards.firstQuestion(cards);
        go(at >= 0 ? at : 0, -1);
    }

    private TextView button(String label, boolean filled) {
        TextView b = ui.text(16, filled ? ui.onAccent : ui.text, Ui.MEDIUM);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(ui.dp(52));                     // the bar grows with a large font (two lines)
        b.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        b.setBackground(ui.ripple(filled ? ui.round(ui.accent, 26) : ui.outline(ui.surface, ui.line, 26), 26));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** Back to the path the lesson was opened from (Learn's or the Grammar reference's); see {@link #EXTRA_TO_REFERENCE}. */
    private void backToPath() {
        if (getIntent().getBooleanExtra(EXTRA_TO_REFERENCE, false))
            startActivity(new Intent(this, GrammarActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    private Grammar.Lesson nextLesson() {
        Grammar g = Lexicon.grammar();
        if (g == null) return null;
        List<Grammar.Lesson> all = g.of(lesson.lang);
        int i = all.indexOf(lesson);
        return i >= 0 && i + 1 < all.size() ? all.get(i + 1) : null;
    }

    /** "CARD 2 · YOUR TURN" */
    private TextView label(String kind) {
        TextView t = ui.line(12, ui.accent, Ui.MEDIUM);
        t.setText(getString(R.string.lesson_card_n, pos + 1, kind));
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        return t;
    }

    private void explainCard(LinearLayout box, LessonCards.Card card, Lang ex) {
        boolean first = pos == LessonCards.firstExplain(cards);
        box.addView(label(getString(R.string.lesson_kind_idea)));
        if (first) {
            TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
            meta.setText(GrammarViews.meta(lesson, true));
            GrammarViews.direction(meta, ex);
            box.addView(meta, Page.full(ui.dp(10), 0));
            TextView title = ui.text(22, ui.text, Ui.MEDIUM);
            GrammarViews.show(title, lesson.title(ex), ex);
            title.setLineSpacing(0, 1.25f);
            Ui.heading(title);
            box.addView(title, Page.full(ui.dp(6), ui.dp(4)));
        }
        List<String> body = lesson.body(ex);
        boolean firstPara = true, key = first && !lesson.examples.isEmpty();
        for (int i : card.items) {
            box.addView(paragraph(body.get(i), ex), Page.full(ui.dp(firstPara ? 14 : body.get(i).startsWith("•") ? 8 : 14), 0));
            if (firstPara && key) {
                // 1.29: the key example right after the first paragraph, where a phone shows it without scrolling
                box.addView(keyExample(ex), Page.full(ui.dp(16), ui.dp(4)));
                key = false;
            }
            firstPara = false;
        }
        if (key) box.addView(keyExample(ex), Page.full(ui.dp(20), 0));
    }

    /**
     * A paragraph of the explanation. In Persian, a German or English example after a colon stands on its own
     * left-to-right line under the Persian text (see {@link Grammar#latinPieces}).
     */
    private View paragraph(String p, Lang ex) {
        boolean bullet = p.startsWith("•");
        List<Grammar.Piece> pieces = ex == Lang.FA ? Grammar.latinPieces(p) : java.util.Collections.singletonList(new Grammar.Piece(p, false));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        for (Grammar.Piece piece : pieces) {
            String t = piece.text.trim();
            if (t.isEmpty()) continue;
            TextView tv = ui.text(piece.latin ? 17 : 16, ui.text, piece.latin ? Ui.MEDIUM : Ui.REGULAR);
            tv.setLineSpacing(0, ex == Lang.FA && !piece.latin ? 1.45f : 1.3f);
            if (piece.latin) {
                tv.setText(ScreenReader.own(String.join("\n", Prose.rows(t)), lesson.lang));          // one example a line
                GrammarViews.direction(tv, Lang.EN);
                tv.setTextIsSelectable(true);
                tv.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
                tv.setBackground(ui.round(ui.bg, 12));
                col.addView(say(tv, Grammar.spoken(t), lesson.lang), Page.full(ui.dp(6), ui.dp(6)));
            } else {
                GrammarViews.show(tv, t, ex);
                if (bullet) {
                    if (ex == Lang.FA) tv.setPadding(0, 0, ui.dp(6), 0);
                    else tv.setPadding(ui.dp(6), 0, 0, 0);
                }
                col.addView(tv, Page.full());
            }
        }
        return col;
    }

    /** The lesson's first example, large, with its key part highlighted, the translation and a speaker. */
    private View keyExample(Lang ex) {
        String[] e = lesson.examples.get(0);
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.bg, 16));
        b.setPadding(ui.dp(16), ui.dp(16), ui.dp(8), ui.dp(16));
        int[] moving = LessonCards.keyMovingSpan(lesson);
        String[] inf = moving == null ? null : LessonCards.splitInfinitive(lesson, lesson.marked.get(0));
        if (inf != null) {
            // separable verb: the infinitive in two colours above the sentence, "fern" + "sehen"
            TextView i = ui.text(20, ui.text, Ui.MEDIUM);
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(inf[0] + inf[1]);
            sb.setSpan(new android.text.style.ForegroundColorSpan(GrammarViews.orange(ui)), 0, inf[0].length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.ForegroundColorSpan(ui.accent), inf[0].length(), sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i.setText(Ui.in(lesson.lang, sb));
            GrammarViews.direction(i, lesson.lang);
            b.addView(i, Page.full(0, ui.dp(10)));
        }
        List<int[]> spans = Grammar.highlights(lesson, 0);
        TextView s = ui.text(21, ui.text, Ui.MEDIUM);
        s.setText(highlighted(e[0], spans, false));
        s.setLineSpacing(0, 1.2f);
        s.setTextIsSelectable(true);
        GrammarViews.direction(s, lesson.lang);
        View sentence = moving != null ? movingPrefix(s, e[0], spans, moving, lesson.marked.get(0)) : s;
        b.addView(say(sentence, e[0], lesson.lang));
        String tr = ex == Lang.FA || e.length < 3 ? e[1] : (lesson.lang == Lang.DE ? Lang.EN : Lang.DE) == ex ? e[2] : e[1];
        Lang trLang = tr.equals(e[1]) ? Lang.FA : ex;
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        GrammarViews.show(t, tr, trLang);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(0, 0, ui.dp(8), 0);
        b.addView(t, Page.full(ui.dp(8), 0));
        return b;
    }

    /** The moving prefix of the first card (separable verbs); null when there is none. */
    private PrefixMove move;

    /** Stops the moving prefix for good (another card, the screen closed) and shows the sentence as it is. */
    private void stopMoving() {
        PrefixMove m = move;
        move = null;
        if (m != null) m.release();
    }

    /**
     * The key sentence of a separable-verb lesson with its prefix moving ({@code mv}: verb start/end, prefix
     * start/end): a copy of the prefix starts right after the verb and slides in an arc to its place at the end
     * of the sentence, while the real prefix is transparent (the sentence keeps its text and its layout). It plays
     * while the sentence is on screen, three times with a pause, and again on a tap. When animations are off
     * (battery saver, "remove animations") or the sentence does not fit on one line, a still picture shows the
     * move instead: the sentence with the prefix after the verb, faded, an arrow, and the real sentence.
     */
    private View movingPrefix(TextView s, String plain, List<int[]> spans, int[] mv, String marked) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        String still = LessonCards.stillPicture(marked);
        if (still != null) col.setContentDescription(still);

        // the still picture: "Ich sehe fern jeden Abend." faded, and an arrow down to where "fern" goes
        TextView before = ui.text(18, ui.text, Ui.MEDIUM);
        int[] bs = LessonCards.prefixAfterVerbSpan(marked);
        String bt = LessonCards.prefixAfterVerb(marked);
        if (bt != null && bs != null) before.setText(highlighted(bt, Arrays.asList(new int[]{bs[0], bs[1]}, new int[]{bs[2], bs[3]}), false));
        before.setAlpha(0.55f);
        before.setLineSpacing(0, 1.2f);
        GrammarViews.direction(before, lesson.lang);
        before.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        before.setVisibility(View.GONE);
        col.addView(before, Page.full());

        FrameLayout f = new FrameLayout(this);
        ArrowView arrow = new ArrowView(before, f, s, bs, mv);
        arrow.setVisibility(View.GONE);
        col.addView(arrow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(26)));

        // the sentence, with room above it for the arc of the moving prefix
        int lift = Math.round(0.6f * s.getLineHeight());
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = lift;
        f.addView(s, sp);
        String prefix = plain.substring(mv[2], mv[3]);
        int pad = ui.dp(3);
        TextView o = ui.text(21, ui.text, Ui.MEDIUM);
        o.setText(highlighted(prefix, java.util.Collections.singletonList(new int[]{0, prefix.length()}), false));
        o.setMaxLines(1);
        o.setPadding(pad, 0, pad, 0);
        o.setBackground(ui.round(ui.bg, 6));      // at the start it stands in front of the word after the verb
        o.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        o.setClickable(false);
        o.setFocusable(false);
        o.setVisibility(View.INVISIBLE);
        f.addView(o, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(f, Page.full());

        CharSequence normal = highlighted(plain, spans, false);
        android.text.SpannableStringBuilder hidden = new android.text.SpannableStringBuilder(normal);
        hidden.setSpan(new android.text.style.ForegroundColorSpan(android.graphics.Color.TRANSPARENT), mv[2], mv[3],
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        stopMoving();
        PrefixMove m = new PrefixMove(s, o, new View[]{before, arrow}, normal, hidden, mv, pad);
        move = m;
        View.OnClickListener replay = v -> m.replay();
        col.setOnClickListener(replay);
        s.setOnClickListener(replay);
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) m.showStill();
        return col;
    }

    /** The moving prefix: plays while the sentence is on screen ({@link #ROUNDS} times), stops when it is not. */
    private final class PrefixMove {
        final TextView s, o;
        final View[] still;
        final CharSequence normal, hidden;
        final int[] mv;
        final int pad;
        final android.graphics.Rect seen = new android.graphics.Rect();
        final android.view.ViewTreeObserver.OnScrollChangedListener onScroll = this::check;
        final android.view.ViewTreeObserver.OnGlobalLayoutListener onLayout = this::check;
        final Runnable cycle = this::cycle;
        android.view.ViewTreeObserver observer;
        android.animation.ValueAnimator va;
        boolean playing, paused, released, stillShown;
        /** How often the prefix has moved since the card came, or since the last tap: then it stays still. */
        static final int ROUNDS = 3;
        int rounds;
        final Runnable rest = this::halt;
        int tries;
        float from, to, base, lift;

        final View.OnAttachStateChangeListener attach = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                listen();
                check();
            }

            @Override public void onViewDetachedFromWindow(View v) {
                unlisten();
                halt();
            }
        };

        PrefixMove(TextView s, TextView o, View[] still, CharSequence normal, CharSequence hidden, int[] mv, int pad) {
            this.s = s;
            this.o = o;
            this.still = still;
            this.normal = normal;
            this.hidden = hidden;
            this.mv = mv;
            this.pad = pad;
            s.addOnAttachStateChangeListener(attach);
        }

        void listen() {
            unlisten();
            observer = s.getViewTreeObserver();
            observer.addOnScrollChangedListener(onScroll);
            observer.addOnGlobalLayoutListener(onLayout);
        }

        void unlisten() {
            if (observer != null && observer.isAlive()) {
                observer.removeOnScrollChangedListener(onScroll);
                observer.removeOnGlobalLayoutListener(onLayout);
            }
            observer = null;
        }

        /** Most of the sentence on screen, the screen in front. */
        boolean visible() {
            return !paused && s.isShown() && s.getWindowVisibility() == View.VISIBLE && s.getHeight() > 0
                    && s.getGlobalVisibleRect(seen) && seen.height() * 3 >= s.getHeight() * 2;
        }

        void check() {
            if (released || stillShown || rounds >= ROUNDS && !playing) return;
            boolean v = visible();
            if (v && !playing) {
                playing = true;
                tries = 0;
                o.removeCallbacks(cycle);
                o.postDelayed(cycle, 400);
            } else if (!v && playing) {
                halt();
            }
        }

        /** Stops moving; the sentence shows as it is. */
        void halt() {
            playing = false;
            o.removeCallbacks(cycle);
            o.removeCallbacks(rest);
            if (va != null) {
                va.removeAllListeners();
                va.removeAllUpdateListeners();
                va.cancel();
                va = null;
            }
            o.setVisibility(View.INVISIBLE);
            s.setText(normal);
        }

        /** A tap: from the start, now. */
        void replay() {
            if (released || stillShown) return;
            halt();
            paused = false;
            playing = true;
            rounds = 0;
            tries = 0;
            o.post(cycle);
        }

        void pause() {
            paused = true;
            halt();
        }

        void resume() {
            paused = false;
            check();
        }

        void release() {
            released = true;
            halt();
            unlisten();
            s.removeOnAttachStateChangeListener(attach);
        }

        /** Nothing moves: the still picture (prefix after the verb, an arrow) above the sentence. */
        void showStill() {
            halt();
            stillShown = true;
            for (View v : still) {
                v.setVisibility(View.VISIBLE);
                v.invalidate();
            }
        }

        /** Where the prefix starts and lands, from the sentence as it is laid out now; false when it cannot move. */
        boolean measure() {
            android.text.Layout lay = s.getLayout();
            if (lay == null || s.getWidth() == 0 || o.getWidth() == 0) {
                if (tries++ < 20) o.postDelayed(cycle, 100);       // not laid out yet: measure again a moment later
                else showStill();
                return false;
            }
            if (lay.getLineCount() != 1 || lay.getLineForOffset(mv[0]) != 0 || lay.getLineForOffset(mv[3]) != 0) {
                showStill();                                    // a wrapped sentence (narrow screen, large text)
                return false;
            }
            float left = s.getLeft() + s.getTotalPaddingLeft();
            from = left + lay.getPrimaryHorizontal(mv[1]) + s.getPaint().measureText(" ") - pad;
            to = left + lay.getPrimaryHorizontal(mv[2]) - pad;
            base = s.getTop() + s.getTotalPaddingTop() + lay.getLineBaseline(0) - o.getBaseline();
            lift = 0.6f * s.getLineHeight();
            return true;
        }

        void cycle() {
            if (released || stillShown || !playing) return;
            if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
                showStill();
                return;
            }
            if (!measure()) return;
            s.setText(hidden);
            o.setTranslationX(from);
            o.setTranslationY(base);
            o.setVisibility(View.VISIBLE);
            android.view.animation.Interpolator ease = new android.view.animation.AccelerateDecelerateInterpolator();
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(1100);
            a.setInterpolator(new android.view.animation.LinearInterpolator());
            a.addUpdateListener(x -> {
                float t = (float) x.getAnimatedValue();
                o.setTranslationX(from + (to - from) * ease.getInterpolation(t));
                o.setTranslationY(base - lift * (float) Math.sin(Math.PI * t));   // over the words between
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator x) {
                    o.setTranslationX(to);                       // exactly on the real place
                    o.setTranslationY(base);
                    if (playing && !released) o.postDelayed(++rounds < ROUNDS ? cycle : rest, 1500);
                }
            });
            va = a;
            a.start();
        }
    }

    /** The arrow of the still picture: from the prefix after the verb down to its place at the end. */
    private final class ArrowView extends View {
        final TextView before, s;
        final View frame;
        final int[] bs, mv;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path path = new android.graphics.Path();

        ArrowView(TextView before, View frame, TextView s, int[] bs, int[] mv) {
            super(LessonActivity.this);
            this.before = before;
            this.frame = frame;
            this.s = s;
            this.bs = bs;
            this.mv = mv;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(ui.dp(2));
            paint.setColor(GrammarViews.orange(ui));
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** The middle of the text from {@code a} to {@code b} of {@code t}, in this view's coordinates; -1 if unknown. */
        private float middle(TextView t, int dx, int a, int b) {
            android.text.Layout l = t.getLayout();
            if (l == null || a < 0 || b > t.getText().length()) return -1;
            float x = l.getPrimaryHorizontal(a) + t.getPaint().measureText(t.getText(), a, b) / 2f;
            return dx + t.getLeft() + t.getTotalPaddingLeft() + x - getLeft();
        }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth(), m = ui.dp(3);
            float x1 = bs == null ? -1 : middle(before, 0, bs[2], bs[3]);
            float x2 = middle(s, frame.getLeft(), mv[2], mv[3]);
            if (x1 < 0 || x2 < 0) x1 = x2 = Math.max(x1, Math.max(x2, w / 2f));
            x1 = Math.min(Math.max(x1, m), w - m);
            x2 = Math.min(Math.max(x2, m), w - m);
            path.reset();
            path.moveTo(x1, m);
            path.cubicTo(x1, h * 0.75f, x2, h * 0.25f, x2, h - m);
            c.drawPath(path, paint);
            float head = ui.dp(6);
            c.drawLine(x2, h - m, x2 - head * 0.7f, h - m - head, paint);
            c.drawLine(x2, h - m, x2 + head * 0.7f, h - m - head, paint);
        }
    }

    /** Text with highlighted parts: orange and bold in a lesson; on a coloured card ({@code onAccent}) a light marker. */
    CharSequence highlighted(String text, List<int[]> spans, boolean onAccent) {
        return Ui.in(lesson.lang, GrammarViews.highlight(ui, text, spans, onAccent));
    }

    // ------------------------------------------------------------------ questions

    private void questionCard(LinearLayout box, int qi) {
        box.addView(label(getString(review ? R.string.lesson_kind_review : R.string.lesson_kind_turn)));
        if (qi >= questions.size()) return;
        Exercises.Question q = questions.get(qi);
        boolean translation = translationQs.contains(qi);
        boolean voice = canSpeak && Speech.has(lesson.lang);
        if (q.typed() || q.audio()) {
            // what to do: "Type the missing part", "Put into Perfekt", "Which sentence do you hear?"
            TextView task = ui.text(15, ui.sub, Ui.MEDIUM);
            task.setText(q.type == Exercises.Question.TRANSFORM ? getString(R.string.lesson_transform_task, q.target)
                    : q.type == Exercises.Question.TYPE ? getString(R.string.lesson_type_task)
                    : getString(voice ? R.string.lesson_listen_task : R.string.lesson_listen_no_voice));
            GrammarViews.direction(task, Lang.EN);
            box.addView(task, Page.full(ui.dp(12), 0));
        }
        TextView p = ui.text(19, ui.text, Ui.MEDIUM);
        p.setLineSpacing(0, 1.25f);
        p.setTag("question");
        if (q.audio() && voice) {
            box.addView(listenButton(q, qi), Page.full(ui.dp(14), ui.dp(4)));
        } else if (q.audio()) {
            // no voice for the language: the sentence's meaning instead, pick the sentence
            GrammarViews.show(p, q.explain, Lang.FA);
            box.addView(p, Page.full(ui.dp(8), 0));
        } else if (q.type == Exercises.Question.TRANSFORM) {
            p.setText(highlighted(q.sentence, Grammar.highlights(lesson, q.sentence), false));
            GrammarViews.direction(p, lesson.lang);
            box.addView(say(p, q.sentence, lesson.lang), Page.full(ui.dp(8), 0));
        } else {
            p.setText(translation ? getString(R.string.lesson_translation_task) : ScreenReader.prompt(q, lesson.lang));
            GrammarViews.direction(p, Lang.EN);
            box.addView(p, Page.full(ui.dp(q.typed() ? 8 : 12), 0));
        }
        boolean more = !q.audio() && q.type != Exercises.Question.TRANSFORM;      // those show nothing more before the answer
        if (more && translation) {
            TextView s = ui.text(19, ui.text, Ui.MEDIUM);
            s.setText(highlighted(q.prompt, Grammar.highlights(lesson, q.prompt), false));
            s.setLineSpacing(0, 1.2f);
            GrammarViews.direction(s, lesson.lang);
            box.addView(say(s, q.prompt, lesson.lang), Page.full(ui.dp(10), 0));
        } else if (more && !q.hint.isEmpty()) {
            TextView h = ui.text(15, ui.sub, Ui.REGULAR);
            GrammarViews.show(h, q.hint, Text.hasPersian(q.hint) ? Lang.FA : Lang.EN);
            h.setLineSpacing(0, 1.3f);
            box.addView(h, Page.full(ui.dp(6), 0));
        }
        LinearLayout feedback = new LinearLayout(this);
        feedback.setOrientation(LinearLayout.VERTICAL);
        feedback.setVisibility(View.GONE);
        if (q.type == Exercises.Question.ORDER) order(box, q, qi, feedback);
        else if (q.typed()) typing(box, q, qi, feedback);
        else if (q.type == Exercises.Question.ARTICLE) articles(box, q, qi, feedback);
        else choice(box, q, qi, translation, feedback);
        box.addView(feedback, Page.full(ui.dp(18), 0));
        if (answers[qi] != '-') showFeedback(feedback, q, translation, answers[qi] == '1');
    }

    private void answered(int qi, boolean ok, LinearLayout feedback, Exercises.Question q, boolean translation, View where, String given) {
        answers[qi] = ok ? '1' : '0';
        if (qi < typed.length) typed[qi] = given;
        if (!review && !finished) progress.at(lesson.id, pos, cards.size(), new String(answers), seed);
        Store.notebook(this).practiced(ok, System.currentTimeMillis());       // the answers on the progress page, and the streak
        if (ok) Feel.right(where);
        else {
            Feel.wrong(where);
            LessonCards.mistake(q, lesson.id, given);
        }
        showFeedback(feedback, q, translation, ok);
        String form = translation ? q.options.get(q.answer) : Exercises.spoken(q);
        ScreenReader.verdict(feedback.findViewWithTag("verdict"), getString(ok ? R.string.correct : R.string.wrong) + (ok || form.isEmpty() ? "" : ". " + getString(R.string.gq_right_answer, form)));
        if (cards.get(pos).type == LessonCards.QUESTION) navigation(false);      // Skip becomes Next
    }

    /** What was typed or tapped for each question (shown under a wrong typed answer). */
    private String[] typed = new String[0];
    /** Typed and not checked yet, for each question: kept when the card is drawn again (a rotation, Explain in). */
    private String[] drafts = new String[0];
    /** "Put the words in order": the words placed so far, for each question. */
    private final java.util.HashMap<Integer, ArrayList<String>> placing = new java.util.HashMap<>();
    /** The answers the result was last kept with ({@link GrammarProgress#finish}); null: not kept in this run. */
    private String finishedWith;
    /** Listening questions already played once (each plays by itself only the first time it is shown). */
    private final Set<Integer> played = new HashSet<>();

    /**
     * The big speaker of a listening question: plays the sentence once when the card is first shown, and again
     * (a little slower) on every tap.
     */
    private View listenButton(Exercises.Question q, int qi) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageButton b = ui.iconButton(Icons.Kind.SPEAK, ui.onAccent, getString(R.string.lesson_listen_play));
        b.setBackground(ui.rippleFull(ui.roundFull(ui.accent, 44), 44));
        int pad = ui.dp(22);
        b.setPadding(pad, pad, pad, pad);
        b.setTag("question");
        int[] plays = {0};
        View.OnClickListener play = v -> Speech.speak(this, q.sentence, lesson.lang, plays[0]++ == 0 ? 1f : 0.8f);
        b.setOnClickListener(play);
        col.addView(b, new LinearLayout.LayoutParams(ui.dp(88), ui.dp(88)));
        TextView again = ui.text(14, ui.accent, Ui.MEDIUM);
        again.setText(R.string.lesson_listen_play);
        again.setGravity(Gravity.CENTER);
        again.setMinHeight(ui.dp(40));
        again.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        again.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);    // the button says it
        again.setOnClickListener(play);
        col.addView(again, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (answers[qi] == '-' && !Feel.screenReader(this) && played.add(qi)) {
            int at = pos;
            b.postDelayed(() -> {
                if (!isDestroyed() && pos == at && b.isShown() && plays[0] == 0) play.onClick(b);
            }, 450);
        }
        return col;
    }

    /** Type the answer, then Check (or the keyboard's Done): any case, ae/oe/ue/ss for umlauts ({@link Exercises#accepts}). */
    private void typing(LinearLayout box, Exercises.Question q, int qi, LinearLayout feedback) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText in = new android.widget.EditText(this);
        in.setHint(R.string.lesson_answer_field);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 18);
        // one logical line (Enter = Check, no autocorrect) that wraps on screen for a long sentence
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setHorizontallyScrolling(false);
        in.setMaxLines(4);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setTextDirection(View.TEXT_DIRECTION_LTR);
        in.setBackground(ui.outline(ui.bg, ui.fieldLine, 14));
        in.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        in.setMinHeight(ui.dp(52));
        in.setContentDescription(getString(R.string.lesson_answer_field));
        row.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView check = ui.pill(getString(R.string.check), true);
        check.setMinWidth(ui.dp(72));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = ui.dp(10);
        row.addView(check, cp);
        box.addView(row, Page.full(ui.dp(16), 0));
        noSwipeViews.add(in);                          // selecting text does not turn the card
        if (answers[qi] != '-') {                      // answered before: as it was
            String was = qi < typed.length ? typed[qi] : null;
            // a lesson continued later keeps its answers but not what was typed: a right answer was the right
            // form; a wrong one is not known (the right form is shown below), so no empty field stands there
            if (was == null && answers[qi] == '1' && q.answer >= 0 && q.answer < q.options.size()) was = q.options.get(q.answer);
            if (was == null || was.isEmpty()) {
                row.setVisibility(View.GONE);
                return;
            }
            in.setText(was);
            in.setEnabled(false);
            in.setTextColor(answers[qi] == '1' ? GrammarViews.green(ui) : ui.danger);
            check.setVisibility(View.GONE);
            return;
        }
        if (qi < drafts.length && drafts[qi] != null) {
            in.setText(drafts[qi]);
            in.setSelection(in.getText().length());
        }
        in.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence t, int a, int b, int c) { }

            @Override public void afterTextChanged(android.text.Editable t) {
                if (qi < drafts.length && answers[qi] == '-') drafts[qi] = t.toString();
            }
        });
        Runnable submit = () -> {
            String given = in.getText().toString();
            if (given.trim().isEmpty()) {
                in.requestFocus();
                return;
            }
            boolean ok = Exercises.accepts(q, given);
            in.setEnabled(false);
            in.setTextColor(ok ? GrammarViews.green(ui) : ui.danger);
            in.setBackground(ui.outline(ui.bg, ok ? GrammarViews.green(ui) : ui.danger, 14));
            check.setVisibility(View.GONE);
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(in.getWindowToken(), 0);
            answered(qi, ok, feedback, q, false, in, given.trim());
        };
        check.setOnClickListener(v -> submit.run());
        in.setOnEditorActionListener((v, action, e) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    && (e == null || e.getKeyCode() != android.view.KeyEvent.KEYCODE_ENTER || e.getAction() != android.view.KeyEvent.ACTION_DOWN)) return false;
            submit.run();
            return true;
        });
    }

    /** der / die / das as three big chips in a row. */
    private void articles(LinearLayout box, Exercises.Question q, int qi, LinearLayout feedback) {
        LinearLayout row = new LinearLayout(this);
        boolean done = answers[qi] != '-';
        int green = GrammarViews.green(ui);
        List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < q.options.size(); i++) {
            final int k = i;
            TextView c = ui.text(18, ui.text, Ui.MEDIUM);
            c.setText(q.options.get(i));
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(56));
            c.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 16), 16));
            c.setClickable(!done);
            c.setFocusable(!done);
            if (!done) c.setContentDescription(ScreenReader.with(this, R.string.lesson_option_desc, q.options.get(i), lesson.lang));
            if (done && i == q.answer) {
                c.setBackground(ui.outline(ui.surface, green, 16));
                c.setTextColor(green);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (i > 0) lp.leftMargin = ui.dp(10);
            row.addView(c, lp);
            chips.add(c);
            if (done) continue;
            c.setOnClickListener(v -> {
                for (TextView x : chips) x.setClickable(false);
                boolean ok = k == q.answer;
                chips.get(q.answer).setBackground(ui.outline(ui.surface, green, 16));
                chips.get(q.answer).setTextColor(green);
                if (!ok) {
                    c.setBackground(ui.outline(ui.surface, ui.danger, 16));
                    c.setTextColor(ui.danger);
                }
                answered(qi, ok, feedback, q, false, c, q.options.get(k));
            });
        }
        box.addView(row, Page.full(ui.dp(16), 0));
    }

    /** "Richtig!" with the right form, its key part highlighted (or "Not quite." and the right form). */
    private void showFeedback(LinearLayout f, Exercises.Question q, boolean translation, boolean ok) {
        f.removeAllViews();
        int green = GrammarViews.green(ui), fg = ok ? green : ui.danger;
        f.setBackground(ui.outline(ok ? GrammarViews.greenSoft(ui) : GrammarViews.redSoft(ui), ok ? green : ui.danger, 16));
        f.setPadding(ui.dp(14), ui.dp(12), ui.dp(8), ui.dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (ok) {
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(Icons.of(Icons.Kind.CHECK, green));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
            ip.rightMargin = ui.dp(8);
            head.addView(icon, ip);
        }
        TextView t = ui.text(16, fg, Ui.MEDIUM);
        t.setText(ok ? getString(lesson.lang == Lang.DE ? R.string.lesson_right_de : R.string.correct) : getString(R.string.wrong));
        t.setTag("verdict");
        head.addView(t);
        f.addView(head);
        String form = translation ? q.options.get(q.answer) : Exercises.spoken(q);
        if (!form.isEmpty()) {
            TextView s = ui.text(17, ui.text, Ui.REGULAR);
            if (translation) GrammarViews.show(s, form, Lang.FA);
            else {
                s.setText(highlighted(form, Grammar.highlights(lesson, form), false));
                GrammarViews.direction(s, lesson.lang);
            }
            s.setLineSpacing(0, 1.25f);
            f.addView(translation ? s : say(s, form, lesson.lang), Page.full(ui.dp(6), 0));
        }
        int qi = questions.indexOf(q);
        if (!ok && q.typed() && qi >= 0 && qi < typed.length && typed[qi] != null && !typed[qi].isEmpty()) {
            TextView y = ui.text(14, ui.sub, Ui.REGULAR);        // what was typed, under the right form
            y.setText(getString(R.string.lesson_your_answer, typed[qi]));
            GrammarViews.direction(y, Lang.EN);
            f.addView(y, Page.full(ui.dp(6), 0));
        }
        if (q.audio() && !q.explain.isEmpty()) {
            TextView m = ui.text(15, ui.sub, Ui.REGULAR);        // what the heard sentence means
            GrammarViews.show(m, q.explain, Lang.FA);
            f.addView(m, Page.full(ui.dp(6), 0));
        }
        // why, in the explanation language, and the lesson's own note on the mistake (not before the explanation)
        if (!ok) {
            Lang ex = store.explainLang();
            if (q == guess) GrammarViews.afterWrong(this, ui, f, GrammarWhy.ofAnswer(q,
                    guessAnswer >= 0 && guessAnswer < q.options.size() ? q.options.get(guessAnswer) : null, ex), ex, null);
            else {
                String given = qi >= 0 && qi < typed.length ? typed[qi] : null;
                // a lesson continued later knows only that the answer was wrong, not which sentence was tapped:
                // no why that may be another sentence's (the lesson's note stays)
                if (given == null && !q.typed()) GrammarViews.afterWrong(this, ui, f, GrammarWhy.ofAnswer(q, null, ex), ex,
                        CommonMistake.note(lesson, ex, q.type == Exercises.Question.CHOICE || q.type == Exercises.Question.ARTICLE
                                ? Exercises.spoken(q) : q.right(), null));
                else GrammarViews.afterWrong(this, ui, f, q, lesson, given, ex);
                if (q.type == Exercises.Question.ORDER && given != null && qi >= 0 && !finished) GrammarViews.mineRight(this, ui, f, () -> {
                    if (answers[qi] == '1') return;
                    answers[qi] = '1';
                    typed[qi] = null;
                    progress.rightAfterAll(q.text());
                    Store.notebook(this).rightAfterAll(System.currentTimeMillis());
                    if (!review) progress.at(lesson.id, pos, cards.size(), new String(answers), seed);
                    View built = f.getParent() instanceof View ? ((View) f.getParent()).findViewWithTag("order") : null;
                    if (built instanceof TextView) {
                        ((TextView) built).setTextColor(GrammarViews.green(ui));
                        Feel.right(built);
                    }
                    showFeedback(f, q, translation, true);
                });
            }
        }
        f.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------ guess first

    /**
     * "Guess, then see why": a question before the explanation, not scored and not kept as a mistake; once
     * answered, the right answer (and why) and "Let's see why", on to the explanation.
     */
    private void guessCard(LinearLayout box, Lang ex) {
        box.addView(label(getString(R.string.lesson_kind_guess)));
        Exercises.Question q = guess;
        boolean fa = ex == Lang.FA;                      // the card speaks the explanation language
        TextView title = ui.text(21, ui.text, Ui.MEDIUM);
        GrammarViews.show(title, getString(fa ? R.string.lesson_guess_title_fa : R.string.lesson_guess_title), ex);
        title.setLineSpacing(0, 1.2f);
        box.addView(title, Page.full(ui.dp(8), 0));
        TextView about = ui.text(14, ui.sub, Ui.MEDIUM);
        GrammarViews.show(about, lesson.title(ex), ex);
        box.addView(about, Page.full(ui.dp(4), 0));
        TextView note = ui.text(14, ui.sub, Ui.REGULAR);
        GrammarViews.show(note, getString(fa ? R.string.lesson_guess_note_fa : R.string.lesson_guess_note), ex);
        note.setLineSpacing(0, 1.25f);
        box.addView(note, Page.full(ui.dp(6), 0));
        if (q == null) return;
        // the explanation first, for a learner who would rather not guess (the guess is never counted)
        TextView teach = ui.pill(getString(fa ? R.string.lesson_guess_teach_fa : R.string.lesson_guess_teach), false);
        teach.setOnClickListener(v -> next());
        teach.setContentDescription(teach.getText());
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = ui.dp(10);
        box.addView(teach, tp);
        TextView p = ui.text(19, ui.text, Ui.MEDIUM);
        p.setText(ScreenReader.prompt(q, lesson.lang));
        p.setLineSpacing(0, 1.25f);
        GrammarViews.direction(p, Lang.EN);
        box.addView(p, Page.full(ui.dp(16), 0));
        if (!q.hint.isEmpty()) {
            TextView h = ui.text(15, ui.sub, Ui.REGULAR);
            GrammarViews.show(h, q.hint, Text.hasPersian(q.hint) ? Lang.FA : Lang.EN);
            h.setLineSpacing(0, 1.3f);
            box.addView(h, Page.full(ui.dp(6), 0));
        }
        LinearLayout feedback = new LinearLayout(this);
        feedback.setOrientation(LinearLayout.VERTICAL);
        feedback.setVisibility(View.GONE);
        TextView why = ui.pill(getString(fa ? R.string.lesson_guess_why_fa : R.string.lesson_guess_see_why), true);
        why.setOnClickListener(v -> next());
        why.setVisibility(View.GONE);
        List<TextView> buttons = new ArrayList<>();
        int green = GrammarViews.green(ui);
        Runnable[] mark = new Runnable[1];
        mark[0] = () -> {
            for (TextView x : buttons) {
                x.setClickable(false);
                x.setFocusable(false);
            }
            buttons.get(q.answer).setBackground(ui.outline(ui.surface, green, 14));
            buttons.get(q.answer).setTextColor(green);
            if (guessAnswer != q.answer && guessAnswer >= 0 && guessAnswer < buttons.size()) {
                buttons.get(guessAnswer).setBackground(ui.outline(ui.surface, ui.danger, 14));
                buttons.get(guessAnswer).setTextColor(ui.danger);
            }
            showFeedback(feedback, q, false, guessAnswer == q.answer);
            why.setVisibility(View.VISIBLE);
            teach.setVisibility(View.GONE);
        };
        for (int i = 0; i < q.options.size(); i++) {
            final int k = i;
            TextView o = ui.text(16, ui.text, Ui.REGULAR);
            o.setText(ScreenReader.own(q.options.get(i), lesson.lang));
            GrammarViews.direction(o, Text.hasPersian(q.options.get(i)) ? Lang.FA : Lang.EN);
            o.setGravity(o.getGravity() | Gravity.CENTER_VERTICAL);
            o.setMinHeight(ui.dp(48));
            o.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            o.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 14), 14));
            o.setClickable(true);
            o.setFocusable(true);
            o.setContentDescription(ScreenReader.with(this, R.string.lesson_option_desc, q.options.get(i), lesson.lang));
            o.setOnClickListener(v -> {
                if (guessAnswer >= 0) return;
                guessAnswer = k;
                if (k == q.answer) Feel.right(o);
                else Feel.wrong(o);
                mark[0].run();
                ScreenReader.focus(feedback.findViewWithTag("verdict"));
            });
            buttons.add(o);
            box.addView(o, Page.full(ui.dp(8), 0));
        }
        box.addView(feedback, Page.full(ui.dp(18), 0));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = ui.dp(12);
        box.addView(why, wp);
        if (guessAnswer >= 0) mark[0].run();               // answered before (a rotation, back from the explanation)
    }

    private void choice(LinearLayout box, Exercises.Question q, int qi, boolean translation, LinearLayout feedback) {
        List<TextView> buttons = new ArrayList<>();
        boolean done = answers[qi] != '-';
        int green = GrammarViews.green(ui);
        for (int i = 0; i < q.options.size(); i++) {
            final int k = i;
            TextView o = ui.text(16, ui.text, Ui.REGULAR);
            o.setMinHeight(ui.dp(48));
            o.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            o.setLineSpacing(0, 1.2f);
            if (translation) GrammarViews.show(o, q.options.get(i), Lang.FA);
            else {
                o.setText(ScreenReader.own(q.options.get(i), lesson.lang));
                GrammarViews.direction(o, Text.hasPersian(q.options.get(i)) ? Lang.FA : Lang.EN);
            }
            o.setGravity(o.getGravity() | Gravity.CENTER_VERTICAL);
            o.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 14), 14));
            o.setClickable(!done);
            o.setFocusable(!done);
            if (!done) o.setContentDescription(ScreenReader.with(this, R.string.lesson_option_desc, q.options.get(i), lesson.lang));
            if (done && i == q.answer) {
                o.setBackground(ui.outline(ui.surface, green, 14));
                o.setTextColor(green);
            }
            buttons.add(o);
            box.addView(o, Page.full(ui.dp(8), 0));
            if (done) continue;
            o.setOnClickListener(v -> {
                for (TextView x : buttons) x.setClickable(false);
                boolean ok = k == q.answer;
                buttons.get(q.answer).setBackground(ui.outline(ui.surface, green, 14));
                buttons.get(q.answer).setTextColor(green);
                if (!ok) {
                    o.setBackground(ui.outline(ui.surface, ui.danger, 14));
                    o.setTextColor(ui.danger);
                }
                answered(qi, ok, feedback, q, translation, o, q.options.get(k));
            });
        }
    }

    /** Tap the words in order; tap the sentence to take the last word back. Checked when all are placed. */
    private void order(LinearLayout box, Exercises.Question q, int qi, LinearLayout feedback) {
        TextView built = ui.text(18, ui.text, Ui.MEDIUM);
        built.setMinHeight(ui.dp(56));
        built.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        built.setBackground(ui.outline(ui.bg, ui.line, 14));
        built.setTag("order");
        built.setHint(R.string.order_hint);
        built.setHintTextColor(ui.sub);
        GrammarViews.direction(built, Lang.EN);
        ScreenReader.order(built, lesson.lang, false);
        box.addView(built, Page.full(ui.dp(14), 0));
        if (answers[qi] != '-') {                      // answered before: the sentence as it is
            built.setText(q.explain);
            ScreenReader.order(built, lesson.lang, true);
            return;
        }
        PracticeActivity.Flow words = new PracticeActivity.Flow(this, ui.dp(8));
        box.addView(words, Page.full(ui.dp(12), 0));
        // the words placed so far are kept when the card is drawn again (a rotation, the next card and back)
        ArrayList<String> placed = placing.containsKey(qi) ? placing.get(qi) : new ArrayList<>();
        placing.put(qi, placed);
        List<TextView> chips = new ArrayList<>();
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            built.setText(String.join(" ", placed));
            ScreenReader.order(built, lesson.lang, placed.size() == q.options.size());
            if (placed.size() < q.options.size()) ScreenReader.focus(built);       // the word tapped is gone from under the finger
            else {
                for (TextView t : chips) t.setClickable(false);
                built.setClickable(false);
                boolean ok = Exercises.ordered(q, String.join(" ", placed));
                if (ok) built.setText(q.explain);                  // with its capital and full stop
                ScreenReader.order(built, lesson.lang, true);
                built.setTextColor(ok ? GrammarViews.green(ui) : ui.danger);
                answered(qi, ok, feedback, q, false, built, String.join(" ", placed));
            }
        };
        for (String w : q.options) {
            TextView chip = ui.text(17, ui.text, Ui.MEDIUM);
            chip.setText(w);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(ui.dp(48));
            chip.setMinWidth(ui.dp(48));
            chip.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
            chip.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 12), 12));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setContentDescription(ScreenReader.with(this, R.string.lesson_word_desc, w, lesson.lang));
            chip.setOnClickListener(v -> {
                placed.add(w);
                chip.setVisibility(View.INVISIBLE);
                chip.setClickable(false);
                refresh[0].run();
            });
            chips.add(chip);
            words.addView(chip);
        }
        PracticeActivity.showPlaced(placed, chips, built);
        ScreenReader.order(built, lesson.lang, false);
        built.setOnClickListener(v -> {
            if (placed.isEmpty() || placed.size() == q.options.size()) return;
            String last = placed.remove(placed.size() - 1);
            for (TextView t : chips) if (t.getVisibility() == View.INVISIBLE && t.getText().toString().equals(last)) {
                t.setVisibility(View.VISIBLE);
                t.setClickable(true);
                break;
            }
            refresh[0].run();
        });
    }

    // ------------------------------------------------------------------ the lesson in short

    /** The language the summary is shown in: the explanation language, else English, else Persian. */
    private Lang summaryLang(Lang ex) {
        for (Lang l : new Lang[]{ex, Lang.EN, Lang.FA}) {
            List<String> s = lesson.summary.get(l);
            if (s != null && !s.isEmpty()) return l;
        }
        return ex;
    }

    /**
     * The lesson in short: "In short" (or its Persian / German title), the summary lines (Persian right-to-left
     * with its German and English words kept intact) and the first three rows of the table.
     */
    private View summary(Lang ex, boolean inCard) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        Lang sl = summaryLang(ex);
        TextView title = ui.text(21, ui.text, Ui.MEDIUM);
        GrammarViews.show(title, Grammar.summaryTitle(sl), sl);
        col.addView(title, Page.full());
        boolean first = true;
        for (String line : lesson.summary(sl)) {
            TextView t = ui.text(16, ui.text, Ui.REGULAR);
            GrammarViews.prose(t, line, sl, ui.accent);
            t.setLineSpacing(0, sl == Lang.FA ? 1.45f : 1.3f);
            t.setTextIsSelectable(true);
            if (sl == Lang.FA) t.setPadding(0, 0, ui.dp(6), 0);
            else t.setPadding(ui.dp(6), 0, 0, 0);
            col.addView(t, Page.full(ui.dp(first ? 12 : 8), 0));
            first = false;
        }
        if (!lesson.table.isEmpty()) col.addView(table(inCard, 4), Page.full(ui.dp(14), 0));
        return col;
    }

    // ------------------------------------------------------------------ the last card

    private void doneCard(LinearLayout box, Lang ex) {
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int green = GrammarViews.green(ui);
        FrameLayout circle = new FrameLayout(this);
        circle.setBackground(ui.roundFull(GrammarViews.greenSoft(ui), 42));
        ImageView check = new ImageView(this);
        check.setImageDrawable(Icons.of(Icons.Kind.CHECK, green));
        check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        circle.addView(check, new FrameLayout.LayoutParams(ui.dp(40), ui.dp(40), Gravity.CENTER));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ui.dp(84), ui.dp(84));
        cp.topMargin = ui.dp(6);
        box.addView(circle, cp);
        TextView title = ui.text(22, ui.text, Ui.MEDIUM);
        title.setText(notYet ? R.string.lesson_almost_title : review ? R.string.lesson_review_done_title : R.string.lesson_done_title);
        title.setGravity(Gravity.CENTER);
        box.addView(title, Page.full(ui.dp(16), 0));
        if (notYet) {
            // not done yet: the circle without its tick, and what finishes the lesson
            check.setVisibility(View.INVISIBLE);
            circle.setBackground(ui.roundFull(GrammarViews.orangeSoft(ui), 42));
        }
        // no questions (nothing to score): the best result so far, if there is one
        int stars = answers.length == 0 ? progress.stars(lesson.id) : LessonCards.stars(right(), answers.length);
        TextView score = ui.text(16, ui.sub, Ui.REGULAR);
        String st = answers.length == 0 ? "" : getString(R.string.lesson_score, right(), answers.length) + "  ·  ";
        score.setText(st + LessonCards.starText(stars));
        score.setContentDescription(st + getString(R.string.grammar_stars_desc, stars));
        score.setGravity(Gravity.CENTER);
        if (answers.length == 0 && stars == 0) score.setVisibility(View.GONE);
        box.addView(score, Page.full(ui.dp(6), 0));
        if (notYet) {
            TextView why = ui.text(15, ui.text, Ui.REGULAR);
            why.setText(R.string.lesson_almost_note);
            why.setGravity(Gravity.CENTER);
            why.setLineSpacing(0, 1.25f);
            box.addView(why, Page.full(ui.dp(12), 0));
        }

        // the learner's own saved words that this lesson is about
        LinearLayout mine = new LinearLayout(this);
        mine.setOrientation(LinearLayout.VERTICAL);
        mine.setBackground(ui.round(ui.bg, 16));
        mine.setPadding(ui.dp(14), ui.dp(12), ui.dp(6), ui.dp(12));
        mine.setVisibility(View.GONE);
        box.addView(mine, Page.full(ui.dp(18), 0));
        if (!notYet) {
            fillOwnWords(mine);

            // when it comes back
            GrammarProgress.State s = progress.get(lesson.id);
            TextView when = ui.text(14, ui.sub, Ui.REGULAR);
            long days = s == null || s.next <= 0 ? -1 : Math.max(1, Progress.day(s.next) - Progress.day(System.currentTimeMillis()));
            when.setText(days < 0 ? getString(R.string.lesson_no_more_reviews) : days <= 1 ? getString(R.string.lesson_comes_back)
                    : getString(R.string.lesson_next_review, (int) days));
            when.setGravity(Gravity.CENTER);
            when.setLineSpacing(0, 1.3f);
            box.addView(when, Page.full(ui.dp(16), 0));

            // now you: a sentence of one's own with the rule (not scored, may be left)
            if (!review) nowYou(box);
        }
        // not done yet: the summary, the whole lesson and its practice below stay, to read it again before trying

        // related lessons
        Grammar g = Lexicon.grammar();
        boolean any = false;
        for (String id : lesson.see) {
            Grammar.Lesson r = g == null ? null : g.get(id);
            if (r == null) continue;
            if (!any) {
                TextView h = GrammarViews.header(this, ui, getString(R.string.grammar_related));
                box.addView(h, Page.full());
            }
            any = true;
            View row = GrammarViews.row(this, ui, r, ex, r.lang != lesson.lang, Ui.once(v -> GrammarViews.open(this, r)));
            row.setBackground(ui.ripple(ui.round(ui.bg, 16), 16));
            box.addView(row);
        }
        // the lesson in short, again
        if (!review && LessonCards.summaryAt(cards) >= 0) {
            TextView again = ui.pill(getString(R.string.lesson_summary), false);
            again.setOnClickListener(v -> {
                int at = LessonCards.summaryAt(cards);
                if (at >= 0) go(at, -1);
            });
            box.addView(again, Page.full(ui.dp(14), 0));
        }
        // practice and the whole lesson
        LinearLayout more = new LinearLayout(this);
        TextView practice = ui.pill(getString(R.string.practice_lesson), false);
        practice.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, PracticeActivity.class)
                .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_PRACTICE)
                .putExtra(PracticeActivity.EXTRA_LESSON, lesson.id))));
        more.addView(practice, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        TextView all = ui.pill(getString(R.string.lesson_whole), false);
        all.setOnClickListener(Ui.once(v -> openWhole()));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        ap.leftMargin = ui.dp(8);
        more.addView(all, ap);
        box.addView(more, Page.full(ui.dp(14), 0));
    }

    /**
     * "Now you": write one sentence about yourself with the rule, and check it (the sentence check: the app's own
     * rules work offline, LanguageTool online). A sentence found right (or right after a correction) can be
     * saved to the learner's words for Review. Not scored; the card can be left without it.
     */
    private void nowYou(LinearLayout box) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.bg, 16));
        card.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(14));
        TextView h = ui.text(16, ui.text, Ui.MEDIUM);
        h.setText(R.string.lesson_now_you);
        card.addView(h, Page.full());
        TextView task = ui.text(14, ui.sub, Ui.REGULAR);
        task.setText(getString(R.string.lesson_now_you_task, lesson.lang.label));
        task.setLineSpacing(0, 1.25f);
        card.addView(task, Page.full(ui.dp(4), 0));
        android.widget.EditText in = new android.widget.EditText(this);
        in.setHint(R.string.lesson_now_you_hint);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 17);
        // no autocorrect: it would hide the learner's own mistakes (as on the Check screen)
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setHorizontallyScrolling(false);
        in.setMaxLines(4);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setTextDirection(View.TEXT_DIRECTION_LTR);
        in.setBackground(ui.outline(ui.surface, ui.fieldLine, 14));
        in.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        in.setMinHeight(ui.dp(52));
        in.setContentDescription(getString(R.string.lesson_now_you_hint));
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(300)});
        in.setText(nowYouDraft);
        card.addView(in, Page.full(ui.dp(10), 0));
        noSwipeViews.add(in);
        TextView check = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = ui.dp(10);
        card.addView(check, cp);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        card.addView(results, Page.full(ui.dp(10), 0));
        TextView skip = ui.text(12, ui.sub, Ui.REGULAR);
        skip.setText(R.string.lesson_now_you_note);
        card.addView(skip, Page.full(ui.dp(6), 0));
        in.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence t, int a, int b, int c) { }

            @Override public void afterTextChanged(android.text.Editable t) {
                nowYouDraft = t.toString();
                // the results belong to the sentence as it was checked
                if (Exercises.stale(nowYouDraft, nowYouChecked)) {
                    nowYouChecked = null;
                    nowYouGen++;
                    results.removeAllViews();
                }
            }
        });
        check.setOnClickListener(v -> nowYouCheck(in, results));
        in.setOnEditorActionListener((v, action, e) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    && (e == null || e.getKeyCode() != android.view.KeyEvent.KEYCODE_ENTER || e.getAction() != android.view.KeyEvent.ACTION_DOWN)) return false;
            nowYouCheck(in, results);
            return true;
        });
        box.addView(card, Page.full(ui.dp(18), 0));
        // drawn again (a rotation, back to this card): the sentence checked is checked again, its results stay
        if (nowYouChecked != null && nowYouChecked.equals(nowYouDraft.trim())) nowYouCheck(in, results);
    }

    private void nowYouCheck(android.widget.EditText in, LinearLayout results) {
        String s = in.getText().toString().trim();
        if (s.isEmpty()) {
            in.requestFocus();
            return;
        }
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(in.getWindowToken(), 0);
        int gen = ++nowYouGen;
        nowYouChecked = s;
        Lang l = lesson.lang;
        results.removeAllViews();
        android.widget.ProgressBar p = new android.widget.ProgressBar(this);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        results.addView(p, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        android.content.Context app = getApplicationContext();
        Net.run(() -> SentenceCheck.run(app, s, l), (got, err) -> {
            if (gen != nowYouGen || isFinishing() || isDestroyed() || !results.isAttachedToWindow()) return;
            results.removeAllViews();
            if (got == null && err != null) {
                SentenceCheck.note(this, ui, results, getString(R.string.sentence_check_failed), ui.danger);
                return;
            }
            if (got == null) {
                // offline, and the app's own rules found nothing: right as far as can be said
                SentenceCheck.note(this, ui, results, getString(R.string.lesson_now_you_offline), ui.sub);
                saveSentence(results, s);
                return;
            }
            SentenceCheck.show(this, ui, results, s, l, got, (i, r) -> {
                String fixed = Exercises.applyFix(in.getText().toString(), s, i.offset, i.length, r);
                if (fixed == null) return;           // changed since (the results went then)
                in.setText(fixed);
                in.setSelection(in.getText().length());
                nowYouCheck(in, results);
            }, () -> gen == nowYouGen);
            if (got.partial) SentenceCheck.note(this, ui, results, SentenceCheck.why(this, got, R.string.sentence_check_partial), ui.sub);
            if (got.issues.isEmpty()) saveSentence(results, s);
        });
    }

    /** "Save to my words": the learner's own sentence, for Review; its translation is asked for ({@link Backfill}). */
    private void saveSentence(LinearLayout results, String sentence) {
        Notebook nb = Store.notebook(this);
        boolean was = nb.isSaved(lesson.lang, sentence);
        TextView save = ui.pill(getString(was ? R.string.lesson_now_you_saved : R.string.lesson_now_you_save), !was);
        save.setEnabled(!was);
        save.setOnClickListener(v -> {
            if (nb.isSaved(lesson.lang, sentence)) return;
            nb.save(lesson.lang, sentence, "", "", System.currentTimeMillis());
            Backfill.start(this);
            save.setText(R.string.lesson_now_you_saved);
            save.setEnabled(false);
            // no meaning yet: Review asks it once its translation has come
            android.widget.Toast.makeText(this, R.string.saved_to_review_later, android.widget.Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(10);
        results.addView(save, lp);
    }

    /** "With your words": saved words of the lesson's language that it is about, with translation and speaker. */
    private void fillOwnWords(LinearLayout mine) {
        List<Notebook.Card> saved = Store.notebook(this).saved(null);
        Grammar.Lesson l = lesson;
        new Thread(() -> {
            List<Notebook.Card> hits = new ArrayList<>();
            for (Notebook.Card c : saved) {
                if (hits.size() >= 5) break;
                try {
                    if (c.lang == l.lang && Lexicon.lessonApplies(l, c.word)) hits.add(c);
                } catch (RuntimeException ignored) {
                    // a word the engines cannot read: left out
                }
            }
            runOnUiThread(() -> {
                if (isDestroyed() || hits.isEmpty() || mine.getParent() == null) return;
                TextView h = ui.text(14, ui.text, Ui.MEDIUM);
                h.setText(R.string.lesson_with_your_words);
                mine.addView(h);
                for (Notebook.Card c : hits) {
                    LinearLayout texts = new LinearLayout(this);
                    texts.setOrientation(LinearLayout.VERTICAL);
                    TextView w = ui.text(16, ui.text, Ui.MEDIUM);
                    w.setText(c.word);
                    GrammarViews.direction(w, Lang.EN);
                    texts.addView(w);
                    if (c.back != null && !c.back.isEmpty()) {
                        TextView b = ui.text(14, ui.sub, Ui.REGULAR);
                        b.setText(c.back);
                        Ui.bidi(b);
                        texts.addView(b, Page.full(ui.dp(2), 0));
                    }
                    mine.addView(ui.withSpeaker(texts, c.word, c.lang), Page.full(ui.dp(6), 0));
                }
                TextView n = ui.text(12, ui.sub, Ui.REGULAR);
                n.setText(R.string.lesson_with_your_words_note);
                mine.addView(n, Page.full(ui.dp(6), 0));
                mine.setVisibility(View.VISIBLE);
            });
        }, "lesson-words").start();
    }

    // ================================================================== the whole lesson on one page

    private void buildWhole(Grammar g) {
        float place = placeNow();
        content.removeAllViews();
        noSwipeViews.clear();
        Lang ex = store.explainLang();

        TextView meta = ui.line(13, ui.accent, Ui.MEDIUM);
        meta.setText(GrammarViews.meta(lesson, true));
        GrammarViews.direction(meta, ex);
        content.addView(meta, full());
        TextView title = ui.text(23, ui.text, Ui.MEDIUM);
        GrammarViews.show(title, lesson.title(ex), ex);
        title.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams tp = full();
        tp.topMargin = ui.dp(6);
        tp.bottomMargin = ui.dp(14);
        StringBuilder all = new StringBuilder(lesson.title(ex));
        for (String p : lesson.body(ex)) all.append(".\n").append(p.startsWith("•") ? p.substring(1).trim() : p);
        content.addView(say(title, all.toString(), ex), tp);

        // the lesson in short, first
        if (!lesson.summary(ex).isEmpty()) {
            LinearLayout sc = card();
            sc.addView(summary(ex, false));
            LinearLayout.LayoutParams sp = full();
            sp.bottomMargin = ui.dp(14);
            content.addView(sc, sp);
        }

        // explanation
        LinearLayout card = card();
        boolean firstPara = true;
        for (String p : lesson.body(ex)) {
            boolean bullet = p.startsWith("•");
            TextView t = ui.text(16, ui.text, Ui.REGULAR);
            GrammarViews.prose(t, p, ex, ui.accent);
            t.setLineSpacing(0, ex == Lang.FA ? 1.45f : 1.3f);
            if (bullet) {
                if (ex == Lang.FA) t.setPadding(0, 0, ui.dp(6), 0);
                else t.setPadding(ui.dp(6), 0, 0, 0);
            }
            LinearLayout.LayoutParams lp = full();
            if (!firstPara) lp.topMargin = ui.dp(bullet ? 6 : 12);
            card.addView(t, lp);
            firstPara = false;
        }
        content.addView(card);

        // table
        if (!lesson.table.isEmpty()) {
            section(getString(R.string.grammar_table));
            for (int t = 0; t < lesson.tables.size(); t++) {
                View v = table(t, false, Integer.MAX_VALUE);
                if (t > 0) ((LinearLayout.LayoutParams) v.getLayoutParams()).topMargin = ui.dp(12);
                content.addView(v);
            }
        }

        // examples
        section(getString(R.string.examples));
        for (int i = 0; i < lesson.examples.size(); i++) {
            View e = example(lesson.examples.get(i), i, ex, false);
            LinearLayout.LayoutParams lp = full();
            lp.bottomMargin = ui.dp(8);
            content.addView(e, lp);
        }

        // practice
        TextView practice = ui.pill(getString(R.string.practice_lesson), true);
        practice.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, PracticeActivity.class)
                .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_PRACTICE)
                .putExtra(PracticeActivity.EXTRA_LESSON, lesson.id))));
        practice.setMinHeight(ui.dp(52));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pl.topMargin = ui.dp(8);
        content.addView(practice, pl);

        // related lessons
        boolean any = false;
        for (String id : lesson.see) {
            Grammar.Lesson r = g.get(id);
            if (r == null) continue;
            if (!any) section(getString(R.string.grammar_related));
            any = true;
            content.addView(GrammarViews.row(this, ui, r, ex, r.lang != lesson.lang, v -> GrammarViews.open(this, r)));
        }
        toPlace(scroll, content, place);
    }

    private LinearLayout.LayoutParams full() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(ui.round(ui.surface, 18));
        c.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(18));
        c.setLayoutParams(full());
        return c;
    }

    private void section(String name) {
        content.addView(GrammarViews.header(this, ui, name));
    }

    // ================================================================== table and examples (both views)

    /**
     * The lesson's table, every row and column: the first column stays in place while the others scroll
     * sideways when the table is wider than the screen. A wide first column takes at most about 45% of the
     * width and its cells wrap ({@link LessonCards#tableWidths}), so the other columns always have room.
     * Header row tinted, rows separated by thin lines; "*key parts*" of the cells highlighted.
     */
    private View table(boolean inCard, int most) {
        return table(0, inCard, most);
    }

    /** Table {@code which} of the lesson (0 = the first), its first {@code most} rows (the header counts). */
    private View table(int which, boolean inCard, int most) {
        return GrammarTable.build(this, ui, lesson.tables.get(which), lesson.markedTables.get(which), inCard, most, noSwipeViews);
    }

    /** Example sentence with a speaker button, its Persian translation and its English or German translation. */
    private View example(String[] e, int index, Lang explain, boolean inCard) {
        LinearLayout c = card();
        if (inCard) c.setBackground(ui.round(ui.bg, 16));
        c.setPadding(ui.dp(inCard ? 14 : 18), ui.dp(12), ui.dp(8), ui.dp(14));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView s = ui.text(17, ui.text, Ui.MEDIUM);
        s.setText(highlighted(e[0], Grammar.highlights(lesson, index), false));
        s.setLineSpacing(0, 1.2f);
        s.setTextIsSelectable(true);
        GrammarViews.direction(s, lesson.lang);
        top.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (canSpeak && Speech.has(lesson.lang)) {
            ImageButton sp = ui.iconButton(Icons.Kind.SPEAK, ui.accent, getString(R.string.speak_lang, lesson.lang.label));
            sp.setOnClickListener(v -> speak(e[0]));
            top.addView(sp, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        }
        // translations: the explanation language's first
        String fa = e.length > 1 ? e[1] : "", other = e.length > 2 ? e[2] : "";
        Lang otherLang = lesson.lang == Lang.DE ? Lang.EN : Lang.DE;
        boolean otherFirst = explain == otherLang;
        top.addView(saveButton(e[0], otherFirst && !other.isEmpty() ? other : fa), new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        c.addView(top);
        String[] order = otherFirst ? new String[]{other, fa} : new String[]{fa, other};
        Lang[] langs = otherFirst ? new Lang[]{otherLang, Lang.FA} : new Lang[]{Lang.FA, otherLang};
        for (int i = 0; i < 2; i++) {
            if (order[i].isEmpty()) continue;
            TextView t = ui.text(i == 0 ? 15 : 14, i == 0 ? ui.text : ui.sub, Ui.REGULAR);
            GrammarViews.show(t, order[i], langs[i]);
            t.setLineSpacing(0, 1.2f);
            t.setPadding(0, 0, ui.dp(10), 0);
            LinearLayout.LayoutParams lp = full();
            lp.topMargin = ui.dp(i == 0 ? 6 : 4);
            View tv = say(t, order[i], langs[i]);
            if (tv != t) t.setPadding(0, 0, 0, 0);
            c.addView(tv, lp);
        }
        return c;
    }

    /**
     * A star that saves an example sentence for Review, with its translation; again: taken off, with Undo (the
     * card's review progress comes back with it).
     */
    private ImageButton saveButton(String sentence, String back) {
        Notebook nb = Store.notebook(this);
        boolean was = nb.isSaved(lesson.lang, sentence);
        ImageButton star = ui.iconButton(was ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent,
                getString(was ? R.string.unsave_sentence : R.string.save_sentence));
        star.setOnClickListener(v -> {
            boolean now = !nb.isSaved(lesson.lang, sentence);
            if (now && !undoBar.takeBack(Notebook.Card.key(lesson.lang, sentence))) {
                nb.save(lesson.lang, sentence, back, "", System.currentTimeMillis());
                android.widget.Toast.makeText(this, R.string.saved_to_review, android.widget.Toast.LENGTH_SHORT).show();
            } else if (!now) {
                Notebook.Removed removed = nb.remove(lesson.lang, sentence, System.currentTimeMillis());
                if (removed != null) undoBar.show(getString(R.string.sentence_unsaved), Notebook.Card.key(lesson.lang, sentence), () -> {
                    if (isFinishing() || isDestroyed()) return;
                    nb.undoRemove(removed);
                    starState(star, nb.isSaved(lesson.lang, sentence));
                });
            }
            starState(star, now);
        });
        return star;
    }

    private void starState(ImageButton star, boolean saved) {
        star.setImageDrawable(Icons.of(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent));
        star.setContentDescription(getString(saved ? R.string.unsave_sentence : R.string.save_sentence));
    }

    // ================================================================== the progress bar of the cards

    /** One segment per card: those reached in the accent colour, all green on the last card. */
    private final class Segments extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int n, at;
        private boolean end;

        Segments(android.content.Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void set(int n, int at, boolean end) {
            this.n = n;
            this.at = at;
            this.end = end;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (n <= 0) return;
            float gap = ui.dp(4), h = ui.dp(6), y = (getHeight() - h) / 2f;
            float w = (getWidth() - gap * (n - 1)) / n;
            for (int i = 0; i < n; i++) {
                paint.setColor(end ? GrammarViews.green(ui) : i <= at ? ui.accent : ui.line);
                float x = i * (w + gap);
                r.set(x, y, x + w, y + h);
                c.drawRoundRect(r, h / 2, h / 2, paint);
            }
        }
    }
}
