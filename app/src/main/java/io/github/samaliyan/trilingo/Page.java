package io.github.samaliyan.trilingo;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The frame of a secondary screen: a top bar (back, title, optional button on the right) and scrolling content. */
final class Page {
    final LinearLayout root, bar, content;
    final ScrollView scroll;
    final TextView title;
    private final ImageButton back;
    private final int ui48, pad4, pad12;
    private final Activity activity;
    private final Ui ui;
    /** The fixed bar under the content ({@link #footer}), made when first used. */
    private LinearLayout footer;

    @SuppressWarnings("deprecation")
    Page(Activity a, Ui ui, CharSequence titleText) {
        ui48 = ui.dp(48);
        activity = a;
        this.ui = ui;
        root = new Root(a);
        root.setOrientation(LinearLayout.VERTICAL);
        // a search field on the page does not take the focus (and open the keyboard) by itself
        root.setFocusableInTouchMode(true);
        // nor does the whole page turn grey as "focused" when a keyboard is connected to the phone
        root.setDefaultFocusHighlightEnabled(false);
        root.setBackgroundColor(ui.bg);
        bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(4), ui.dp(8), ui.dp(8), ui.dp(4));
        pad4 = ui.dp(4);
        pad12 = ui.dp(12);
        back = ui.iconButton(Icons.Kind.BACK, ui.text, a.getString(R.string.back));
        // Back as the system Back: a screen may ask first (LearnActivity: "Quit the lesson?")
        back.setOnClickListener(v -> a.onBackPressed());
        bar.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        title = ui.new Title(21, a);
        title.setText(titleText);
        title.setPadding(ui.dp(4), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(bar);
        scroll = new ScrollView(a);
        // a fixed id: Android keeps where the page was scrolled to over a rotation or a change of theme or style
        scroll.setId(R.id.page_scroll);
        scroll.setFillViewport(true);
        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        int side = side();
        content.setPadding(side, ui.dp(4), side, ui.dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        a.setContentView(root);
    }

    /** How wide the column is at most (dp). */
    private int column = 720;

    /** The margin at the sides: on tablets a readable column in the middle. */
    private int side() {
        return ui.sidePadding(column, 16);
    }

    /** What stands at the top of the screen: the row's number, and how much of it is above. Kept when a screen is made anew. */
    float place() {
        int y = scroll.getScrollY();
        for (int i = 0; y > 0 && i < content.getChildCount(); i++) {
            View v = content.getChildAt(i);
            if (v.getBottom() > y) return i + Math.max(0, y - v.getTop()) / (float) v.getHeight();
        }
        return 0;
    }

    /** Where {@code place} is now, once the page is laid out. */
    int yOf(float place) {
        View v = place <= 0 ? null : content.getChildAt((int) place);
        return v == null ? 0 : v.getTop() + Math.round((place - (int) place) * v.getHeight());
    }

    /** A narrower column, for a screen with a running text to read: long lines are hard to follow. */
    void column(int dp) {
        column = dp;
        int side = side();
        content.setPadding(side, content.getPaddingTop(), side, content.getPaddingBottom());
    }

    /** The page's frame: turned, folded or made wider, the column gets its new margins (many screens are not made again then). */
    @SuppressLint("ViewConstructor")
    private final class Root extends LinearLayout {
        Root(Activity a) {
            super(a);
        }

        @Override protected void onConfigurationChanged(android.content.res.Configuration c) {
            super.onConfigurationChanged(c);
            int side = side();
            if (content != null) content.setPadding(side, content.getPaddingTop(), side, content.getPaddingBottom());
            if (footer != null) footer.setPadding(side, footer.getPaddingTop(), side, footer.getPaddingBottom());
        }
    }

    /** Shows or hides the Back button of the top bar (a tab's own screen has none: the tab bar is there). */
    void showBack(boolean show) {
        back.setVisibility(show ? View.VISIBLE : View.GONE);
        title.setPadding(show ? pad4 : pad12, 0, 0, 0);   // without Back, in line with the content
        title.setMinHeight(ui48);                          // the bar keeps its height
        title.setGravity(Gravity.CENTER_VERTICAL);
    }

    /**
     * A bar fixed under the scrolling content, above the system bar (and the keyboard): a drill's main action
     * stays in one place whatever the card above it holds, so answering becomes a habit. Shown while it holds
     * something; {@link #clearFooter} empties it.
     */
    LinearLayout footer() {
        if (footer == null) {
            footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.VERTICAL);
            int side = side();
            footer.setPadding(side, ui.dp(8), side, ui.dp(12));
            footer.setBackgroundColor(ui.bg);
            footer.setElevation(ui.dp(6));
            root.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        footer.setVisibility(View.VISIBLE);
        return footer;
    }

    /** Empties the fixed bar and hides it (a screen without an action there). */
    void clearFooter() {
        if (footer == null) return;
        footer.removeAllViews();
        footer.setVisibility(View.GONE);
    }

    /** Adds a view at the right end of the top bar. */
    void action(View v) {
        bar.addView(v, new LinearLayout.LayoutParams(ui48, ui48));
    }

    static LinearLayout.LayoutParams full() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams full(int topMargin, int bottomMargin) {
        LinearLayout.LayoutParams p = full();
        p.topMargin = topMargin;
        p.bottomMargin = bottomMargin;
        return p;
    }
}
