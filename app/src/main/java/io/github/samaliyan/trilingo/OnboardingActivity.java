package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A short introduction on the first start: first the learning profile (the language being learned, the level in it, the
 * language of the explanations; German, A1 and Persian unless changed), then three pages about the app (swipe or Next),
 * which Skip leaves. The rules are in {@link Intro}. Can be opened again from Settings.
 */
public final class OnboardingActivity extends Activity {
    /** The introduction came by itself, at the first start (Translate is under it), not from Settings. */
    static final String EXTRA_FIRST = "first";
    /** The pages about the app, after the questions. */
    private static final Icons.Kind[] ICONS = {Icons.Kind.SEARCH, Icons.Kind.CARDS, Icons.Kind.CAMERA};
    private static final int[] TITLES = {R.string.intro1_title, R.string.intro3_title, R.string.intro4_title};
    private static final int[] BODIES = {R.string.intro1_body, R.string.intro3_body, R.string.intro4_body};
    private Store store;

    private Ui ui;
    private int index;
    private LinearLayout pageBox, dots, top;
    private TextView next, skip, more;
    private android.widget.ScrollView sv;
    /** All the questions were on the screen (a low phone or large text shows them in two parts). */
    private boolean seenAll;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        if (saved != null) {
            index = saved.getInt("page");
            seenAll = saved.getBoolean("seenAll");
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);
        int side = ui.sidePadding(560, 24);
        root.setPadding(side, ui.dp(8), side, ui.dp(16));

        top = new LinearLayout(this);
        top.setGravity(Gravity.END);
        skip = ui.text(15, ui.sub, Ui.MEDIUM);
        skip.setText(R.string.skip);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(ui.dp(48));
        skip.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        skip.setBackground(ui.ripple(null, 0));
        skip.setOnClickListener(v -> finish());
        top.addView(skip);
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout middle = new FrameLayout(this);
        pageBox = new LinearLayout(this);
        pageBox.setOrientation(LinearLayout.VERTICAL);
        pageBox.setGravity(Gravity.CENTER_HORIZONTAL);
        middle.addView(pageBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(middle);
        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> showMore());
        sv.getViewTreeObserver().addOnGlobalLayoutListener(this::showMore);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // one place for both: the dots, or on the questions "More below" while some of them are not on the screen
        FrameLayout foot = new FrameLayout(this);
        dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        dots.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        foot.addView(dots, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(24), Gravity.CENTER));
        more = ui.text(14, ui.accent, Ui.MEDIUM);
        more.setText(R.string.intro_more);
        more.setGravity(Gravity.CENTER);
        more.setVisibility(View.INVISIBLE);
        foot.addView(more, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(foot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        next = ui.pill("", true);
        next.setOnClickListener(v -> {
            // questions still hidden are shown first: nobody goes on from a choice they have not seen
            if (index == Intro.QUESTIONS && !seenAll) sv.smoothScrollBy(0, Math.max(ui.dp(48), sv.getHeight() * 3 / 4));
            else go(Intro.next(index), true);
        });
        LinearLayout.LayoutParams np = Page.full();
        next.setMinHeight(ui.dp(52));
        np.topMargin = ui.dp(6);
        root.addView(next, np);
        setContentView(root);

        GestureDetector g = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(b.getX() - a.getX()) < ui.dp(40)) return false;
                if (vx < 0 && index < Intro.PAGES - 1) next.performClick();
                else if (vx > 0 && index > Intro.QUESTIONS) go(Intro.back(index, true, false), false);
                return true;
            }
        });
        middle.setOnTouchListener((v, e) -> g.onTouchEvent(e));
        show(index, true);
    }

    /** Back on a later page goes to the page before; on the questions see {@link Intro#back}. */
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        int to = Intro.back(index, store.onboarded(), getIntent().getBooleanExtra(EXTRA_FIRST, false));
        if (to == Intro.DONE) super.onBackPressed();
        else go(to, false);
    }

    /** To page {@code to}, or out. Going on from the questions answers them, with what is chosen there. */
    private void go(int to, boolean forward) {
        if (Intro.answers(index, to)) store.setOnboarded(true);
        if (to == Intro.LEAVE) finishAffinity();        // Translate under it as well: the next start asks again
        else if (to == Intro.DONE) finish();
        else show(to, forward);
    }

    /** "More below" while questions are not on the screen yet. */
    private void showMore() {
        boolean hidden = index == Intro.QUESTIONS && sv.canScrollVertically(1);
        if (index == Intro.QUESTIONS && sv.getHeight() > 0 && !hidden) seenAll = true;
        more.setVisibility(hidden ? View.VISIBLE : View.INVISIBLE);
        dots.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", index);
        out.putBoolean("seenAll", seenAll);
    }

    private void show(int i, boolean forward) {
        index = i;
        pageBox.removeAllViews();
        paintLevel = () -> { };
        if (i == Intro.QUESTIONS) questions();
        else about(i - 1);
        sv.scrollTo(0, 0);

        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            pageBox.setAlpha(0f);
            pageBox.setTranslationX(ui.dp(forward ? 24 : -24));
            pageBox.animate().alpha(1f).translationX(0).setDuration(220).start();
        }

        dots.removeAllViews();
        for (int k = 0; k < Intro.PAGES; k++) {
            View d = new View(this);
            boolean on = k == i;
            d.setBackground(ui.roundFull(on ? ui.accent : ui.line, 4));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ui.dp(on ? 22 : 8), ui.dp(8));
            dp.leftMargin = ui.dp(4);
            dp.rightMargin = ui.dp(4);
            dots.addView(d, dp);
        }
        boolean last = Intro.next(i) == Intro.DONE;
        setTitle(i == Intro.QUESTIONS ? R.string.intro5_title : TITLES[i - 1]);       // a screen reader says which page it is
        next.setText(last ? R.string.get_started : R.string.next);
        top.setVisibility(Intro.skippable(i) ? View.VISIBLE : View.GONE);       // its room is the questions'
        skip.setVisibility(last ? View.INVISIBLE : View.VISIBLE);
        showMore();
    }

    /** A page about the app: a picture and two lines. */
    private void about(int i) {
        FrameLayout art = new FrameLayout(this);
        art.setBackground(ui.roundFull(ui.accentSoft, 80));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(ICONS[i], ui.accent));
        art.addView(icon, new FrameLayout.LayoutParams(ui.dp(68), ui.dp(68), Gravity.CENTER));
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ui.dp(160), ui.dp(160));
        ap.bottomMargin = ui.dp(28);
        pageBox.addView(art, ap);
        TextView t = ui.text(25, ui.text, Ui.MEDIUM);
        t.setText(TITLES[i]);
        t.setGravity(Gravity.CENTER);
        Ui.heading(t);
        pageBox.addView(t, Page.full());
        TextView b = ui.text(16, ui.sub, Ui.REGULAR);
        b.setText(BODIES[i]);
        b.setGravity(Gravity.CENTER);
        b.setLineSpacing(0, 1.3f);
        pageBox.addView(b, Page.full(ui.dp(12), 0));
        // which service gets a text that is looked up: one quiet line where looking up is explained
        if (TITLES[i] == R.string.intro1_title)
            pageBox.addView(link(R.string.privacy, Ui.once(v -> About.privacy(this, ui))), Page.full(ui.dp(12), 0));
        pageBox.setContentDescription(getString(R.string.intro_page, index + 1, Intro.PAGES) + ". " + getString(TITLES[i]) + ". "
                + getString(BODIES[i]));
    }

    /** The first page: three choices, each with its question in Persian. Low enough for a 5-inch phone. */
    private void questions() {
        // the choices are buttons of their own: the page is not read as one block
        pageBox.setContentDescription(null);
        TextView t = ui.text(21, ui.text, Ui.MEDIUM);
        t.setText(R.string.intro5_title);
        t.setGravity(Gravity.CENTER);
        Ui.heading(t);
        pageBox.addView(t, Page.full());
        TextView b = ui.text(13, ui.sub, Ui.REGULAR);
        b.setText(R.string.intro5_body);
        b.setGravity(Gravity.CENTER);
        pageBox.addView(b, Page.full(ui.dp(4), 0));
        String[] learnNames = new String[Profile.LEARNABLE.length];
        for (int k = 0; k < learnNames.length; k++) learnNames[k] = Profile.LEARNABLE[k].label;
        pageBox.addView(choice(getString(R.string.profile_learning), R.string.intro_ask_language, learnNames,
                () -> java.util.Arrays.asList(Profile.LEARNABLE).indexOf(store.learning()),
                k -> {
                    Profile.setLearning(this, Profile.LEARNABLE[k]);
                    paintLevel.run();               // the level of that language
                }), Page.full(ui.dp(12), 0));
        pageBox.addView(level(), Page.full(ui.dp(12), 0));
        pageBox.addView(choice(getString(R.string.profile_explain), R.string.intro_ask_explain, GrammarViews.EXPLAIN_NAMES,
                () -> java.util.Arrays.asList(Grammar.EXPLAIN).indexOf(store.explainLang()),
                k -> store.setExplainLang(Grammar.EXPLAIN[k])), Page.full(ui.dp(4), 0));
    }

    /** A quiet line that opens something. */
    private TextView link(int text, View.OnClickListener open) {
        TextView t = ui.text(14, ui.accent, Ui.MEDIUM);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(48));
        t.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        t.setBackground(ui.ripple(null, 12));
        t.setOnClickListener(open);
        return t;
    }

    /** Shows the level of the language chosen (its chips and what the level means). */
    private Runnable paintLevel = () -> { };

    /** The level in the language chosen, what it means in a few words, and a short test for who is not sure. */
    private View level() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int[] notes = {R.string.intro_level_a1, R.string.intro_level_a2, R.string.intro_level_b1, R.string.intro_level_b2,
                R.string.intro_level_c1};
        // all in one place, one of them seen: the page keeps its height when another level is chosen
        FrameLayout note = new FrameLayout(this);
        for (int n : notes) {
            TextView x = ui.text(13, ui.sub, Ui.REGULAR);
            x.setText(n);
            x.setGravity(Gravity.CENTER);
            note.addView(x, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        java.util.function.IntSupplier now = () -> java.util.Arrays.asList(Profile.LEVELS).indexOf(Profile.level(this, store.learning()));
        Runnable say = () -> {
            int cur = Math.max(0, now.getAsInt());
            for (int k = 0; k < notes.length; k++) note.getChildAt(k).setVisibility(k == cur ? View.VISIBLE : View.INVISIBLE);
        };
        box.addView(choice(getString(R.string.profile_my_level), R.string.intro_ask_level, Profile.LEVELS, now, k -> {
            Profile.setLevel(this, store.learning(), Profile.LEVELS[k]);
            say.run();
        }));
        Runnable chips = repaint;
        paintLevel = () -> {
            chips.run();
            say.run();
        };
        say.run();
        box.addView(note, Page.full(ui.dp(6), 0));
        // (the lesson the test offers to start at would lead out of the introduction)
        box.addView(link(R.string.intro_level_test, Ui.once(v -> startActivity(new android.content.Intent(this, PlacementActivity.class)
                .putExtra(PlacementActivity.EXTRA_LANG, store.learning().code).putExtra(PlacementActivity.EXTRA_INTRO, true)))), Page.full());
        return box;
    }

    /** Back from the short test: the level it set. */
    @Override protected void onResume() {
        super.onResume();
        paintLevel.run();
    }

    /** Paints the chips of the last {@link #choice} again. */
    private Runnable repaint = () -> { };

    /** A label, its question in Persian ({@code ask}) and a row of chips, one of them chosen ({@code current}); a tap chooses another ({@code pick}). */
    private View choice(String label, int ask, String[] names, java.util.function.IntSupplier current, java.util.function.IntConsumer pick) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView l = ui.lines(2, 14, ui.sub, Ui.MEDIUM);
        l.setText(label);
        l.setGravity(Gravity.CENTER);
        box.addView(l, Page.full());
        TextView q = ui.text(14, ui.text, Ui.REGULAR);
        q.setText(ask);
        q.setGravity(Gravity.CENTER);
        box.addView(q, Page.full(ui.dp(1), 0));
        // the chips wrap onto more rows (large text, a narrow phone) instead of being cut off at the edge
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8), true);
        TextView[] chips = new TextView[names.length];
        Runnable paint = () -> {
            int cur = current.getAsInt();
            for (int k = 0; k < chips.length; k++) {
                boolean on = k == cur;
                chips[k].setTextColor(on ? ui.onAccent : ui.text);
                chips[k].setBackground(ui.ripple(on ? ui.round(ui.accent, 22) : ui.outline(ui.surface, ui.line, 22), 22));
                chips[k].setSelected(on);
            }
        };
        for (int k = 0; k < names.length; k++) {
            TextView c = ui.line(15, ui.text, Ui.MEDIUM);
            c.setText(names[k]);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(48));
            c.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            c.setContentDescription(getString(R.string.intro_choice_desc, label, names[k]));
            c.setClickable(true);
            c.setFocusable(true);
            final int pos = k;
            c.setOnClickListener(v -> {
                pick.accept(pos);
                paint.run();
            });
            row.addView(c, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            chips[k] = c;
        }
        paint.run();
        repaint = paint;
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = ui.dp(5);
        box.addView(row, rp);
        return box;
    }
}
