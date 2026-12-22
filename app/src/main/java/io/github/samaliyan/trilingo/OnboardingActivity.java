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
 * A short introduction on the first start: four pages (swipe or Next), each with one picture and two
 * lines, then the learning profile (the language being learned, the level in it, the language of the explanations;
 * German, A1 and Persian unless changed). Skip leaves at once (the profile keeps its defaults). Can be opened again from Settings.
 */
public final class OnboardingActivity extends Activity {
    private static final Icons.Kind[] ICONS = {Icons.Kind.SEARCH, Icons.Kind.BOOK, Icons.Kind.CARDS, Icons.Kind.CAMERA, Icons.Kind.PERSON};
    private static final int[] TITLES = {R.string.intro1_title, R.string.intro2_title, R.string.intro3_title, R.string.intro4_title,
            R.string.intro5_title};
    private static final int[] BODIES = {R.string.intro1_body, R.string.intro2_body, R.string.intro3_body, R.string.intro4_body,
            R.string.intro5_body};
    /** The last page: the learning profile. */
    private static final int PROFILE = ICONS.length - 1;
    private Store store;

    private Ui ui;
    private int index;
    private LinearLayout pageBox, dots;
    private TextView next, skip;
    private View widget;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        if (saved != null) index = saved.getInt("page");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);
        int side = ui.sidePadding(560, 24);
        root.setPadding(side, ui.dp(12), side, ui.dp(20));

        LinearLayout top = new LinearLayout(this);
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
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(middle);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        dots.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(dots, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(28)));

        if (MainActivity.canPinWidget(this)) {
            TextView w = ui.pill(getString(R.string.widget_add_home), false);
            w.setOnClickListener(v -> MainActivity.pinWidget(this));
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
            wp.topMargin = ui.dp(10);
            root.addView(w, wp);
            widget = w;
        }
        next = ui.pill("", true);
        next.setOnClickListener(v -> {
            if (index < ICONS.length - 1) show(index + 1, true);
            else finish();
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52));
        np.topMargin = ui.dp(10);
        root.addView(next, np);
        setContentView(root);

        GestureDetector g = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(b.getX() - a.getX()) < ui.dp(40)) return false;
                if (vx < 0 && index < ICONS.length - 1) show(index + 1, true);
                else if (vx > 0 && index > 0) show(index - 1, false);
                return true;
            }
        });
        middle.setOnTouchListener((v, e) -> g.onTouchEvent(e));
        show(index, true);
    }

    /** Back on a later page goes to the page before (on the first page it leaves, as Skip). */
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (index > 0) {
            show(index - 1, false);
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", index);
    }

    private void show(int i, boolean forward) {
        index = i;
        pageBox.removeAllViews();
        paintLevel = () -> { };
        FrameLayout art = new FrameLayout(this);
        art.setBackground(ui.roundFull(ui.accentSoft, 80));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(ICONS[i], ui.accent));
        boolean small = i == PROFILE;           // room for the choices under it
        art.addView(icon, new FrameLayout.LayoutParams(ui.dp(small ? 48 : 68), ui.dp(small ? 48 : 68), Gravity.CENTER));
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ui.dp(small ? 104 : 160), ui.dp(small ? 104 : 160));
        ap.bottomMargin = ui.dp(small ? 20 : 28);
        pageBox.addView(art, ap);
        TextView t = ui.text(25, ui.text, Ui.MEDIUM);
        t.setText(TITLES[i]);
        t.setGravity(Gravity.CENTER);
        pageBox.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView b = ui.text(16, ui.sub, Ui.REGULAR);
        b.setText(BODIES[i]);
        b.setGravity(Gravity.CENTER);
        b.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = ui.dp(12);
        pageBox.addView(b, bp);
        pageBox.setContentDescription(getString(R.string.intro_page, i + 1, ICONS.length) + ". " + getString(TITLES[i]) + ". " + getString(BODIES[i]));
        if (i == PROFILE) {
            // the choices are buttons of their own: the page is not read as one block
            pageBox.setContentDescription(null);
            String[] learnNames = new String[Profile.LEARNABLE.length];
            for (int k = 0; k < learnNames.length; k++) learnNames[k] = Profile.LEARNABLE[k].label;
            pageBox.addView(choice(getString(R.string.profile_learning), learnNames,
                    () -> java.util.Arrays.asList(Profile.LEARNABLE).indexOf(store.learning()),
                    k -> {
                        store.setLearning(Profile.LEARNABLE[k]);
                        paintLevel.run();               // the level of that language
                    }), Page.full(ui.dp(24), 0));
            pageBox.addView(level(), Page.full(ui.dp(16), 0));
            pageBox.addView(choice(getString(R.string.profile_explain), GrammarViews.EXPLAIN_NAMES,
                    () -> java.util.Arrays.asList(Grammar.EXPLAIN).indexOf(store.explainLang()),
                    k -> store.setExplainLang(Grammar.EXPLAIN[k])), Page.full(ui.dp(16), 0));
        }

        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            pageBox.setAlpha(0f);
            pageBox.setTranslationX(ui.dp(forward ? 24 : -24));
            pageBox.animate().alpha(1f).translationX(0).setDuration(220).start();
        }

        dots.removeAllViews();
        for (int k = 0; k < ICONS.length; k++) {
            View d = new View(this);
            boolean on = k == i;
            d.setBackground(ui.roundFull(on ? ui.accent : ui.line, 4));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ui.dp(on ? 22 : 8), ui.dp(8));
            dp.leftMargin = ui.dp(4);
            dp.rightMargin = ui.dp(4);
            dots.addView(d, dp);
        }
        boolean last = i == ICONS.length - 1;
        next.setText(last ? R.string.get_started : R.string.next);
        skip.setVisibility(last ? View.INVISIBLE : View.VISIBLE);
        if (widget != null) widget.setVisibility(last ? View.VISIBLE : View.GONE);
    }

    /** Shows the level of the language chosen (its chips and what the level means). */
    private Runnable paintLevel = () -> { };

    /** The level in the language chosen, what it means in a few words, and a short test for who is not sure. */
    private View level() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView note = ui.text(14, ui.sub, Ui.REGULAR);
        note.setGravity(Gravity.CENTER);
        note.setLineSpacing(0, 1.2f);
        int[] notes = {R.string.intro_level_a1, R.string.intro_level_a2, R.string.intro_level_b1, R.string.intro_level_b2,
                R.string.intro_level_c1};
        java.util.function.IntSupplier now = () -> java.util.Arrays.asList(Profile.LEVELS).indexOf(Profile.level(this, store.learning()));
        Runnable say = () -> note.setText(notes[Math.max(0, now.getAsInt())]);
        box.addView(choice(getString(R.string.profile_my_level), Profile.LEVELS, now, k -> {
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
        TextView test = ui.text(14, ui.accent, Ui.MEDIUM);
        test.setText(R.string.intro_level_test);
        test.setGravity(Gravity.CENTER);
        test.setMinHeight(ui.dp(48));
        test.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        test.setBackground(ui.ripple(null, 12));
        test.setOnClickListener(Ui.once(v -> Profile.findLevel(this)));
        box.addView(test, Page.full());
        return box;
    }

    /** Back from the short test: the level it set. */
    @Override protected void onResume() {
        super.onResume();
        paintLevel.run();
    }

    /** Paints the chips of the last {@link #choice} again. */
    private Runnable repaint = () -> { };

    /** A label and a row of chips, one of them chosen ({@code current}); a tap chooses another ({@code pick}). */
    private View choice(String label, String[] names, java.util.function.IntSupplier current, java.util.function.IntConsumer pick) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView l = ui.line(14, ui.sub, Ui.MEDIUM);
        l.setText(label);
        l.setGravity(Gravity.CENTER);
        box.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        rp.topMargin = ui.dp(8);
        box.addView(row, rp);
        return box;
    }
}
