package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * "Removed from saved words · Undo" at the bottom of a screen for 8 seconds (longer when the phone asks for more time
 * to act), over whatever is there: added to the activity's own content frame, so a screen needs nothing for it. With a
 * host column it stands at the end of that instead (a lesson, a writing task, My class).
 */
final class UndoBar {
    private final Activity activity;
    private final Ui ui;
    private LinearLayout bar;
    private TextView message;
    private Runnable action;
    private String key;                                // of the word that Undo brings back; null for anything else
    private long shownAt, until;
    private final LinearLayout host;                   // null: over the activity's content
    private final Runnable hide = this::hide;

    UndoBar(Activity activity, Ui ui) {
        this(activity, ui, null);
    }

    /** At the end of {@code host} (a column) instead: it pushes what is above it up and covers nothing. */
    UndoBar(Activity activity, Ui ui, LinearLayout host) {
        this.activity = activity;
        this.ui = ui;
        this.host = host;
        if (host != null) {
            build();
            bar.setVisibility(View.GONE);
        }
    }

    void show(String text, Runnable undo) {
        int ms = 8000;
        AccessibilityManager am = activity.getSystemService(AccessibilityManager.class);
        if (am != null && android.os.Build.VERSION.SDK_INT >= 29)
            ms = am.getRecommendedTimeoutMillis(ms, AccessibilityManager.FLAG_CONTENT_TEXT | AccessibilityManager.FLAG_CONTENT_CONTROLS);
        show(text, undo, ms);
        bar.announceForAccessibility(text + ". " + activity.getString(R.string.undo));
    }

    /** As above, for {@code ms} (what was left of it when the screen turned). */
    void show(String text, Runnable undo, long ms) {
        if (bar == null) build();
        message.setText(text);
        action = undo;
        key = null;
        shownAt = android.os.SystemClock.uptimeMillis();
        until = shownAt + ms;
        bar.setVisibility(View.VISIBLE);
        if (host == null) bar.bringToFront();
        Feel.appear(bar);
        bar.removeCallbacks(hide);
        bar.postDelayed(hide, ms);
    }

    void hide() {
        if (bar != null) {
            bar.removeCallbacks(hide);
            bar.setVisibility(View.GONE);
        }
        action = null;
        key = null;
        until = 0;
    }

    /** As {@link #show(String, Runnable)}, for a word taken off the saved words ({@link Notebook.Card#key()}). */
    void show(String text, String key, Runnable undo) {
        show(text, undo);
        this.key = key;
    }

    /**
     * Saving the word that Undo offers to bring back is the same as Undo: it returns as it was (its folder, the
     * learner's own meaning, its reviews). False for another word: that one is saved, and Undo stays.
     */
    boolean takeBack(String key) {
        Runnable r = action;
        if (r == null || key == null || !key.equals(this.key)) return false;
        hide();
        r.run();
        return true;
    }

    /** The time left to undo, in ms; 0 when nothing is offered. */
    long left() {
        return action == null ? 0 : Math.max(0, until - android.os.SystemClock.uptimeMillis());
    }

    private void build() {
        bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(18), ui.dp(4), ui.dp(6), ui.dp(4));
        bar.setMinimumHeight(ui.dp(52));
        bar.setBackground(ui.round(ui.dark ? 0xFFE6E9EE : 0xFF232A33, 14));
        if (host == null) bar.setElevation(ui.dp(8));
        bar.setClickable(true);                       // a tap on its message does not reach what is under it
        message = ui.line(14, ui.dark ? 0xFF12161C : 0xFFF2F4F7, Ui.REGULAR);
        message.setId(R.id.undo_text);
        bar.addView(message, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView undo = ui.text(14, ui.dark ? 0xFF2563EB : 0xFF7AB0FF, Ui.MEDIUM);
        undo.setText(R.string.undo);
        undo.setId(R.id.undo_button);
        undo.setGravity(Gravity.CENTER);
        undo.setMinHeight(ui.dp(48));
        undo.setMinWidth(ui.dp(48));
        undo.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        undo.setBackground(ui.ripple(null, 0));
        undo.setOnClickListener(v -> {
            // right after it came up: the second tap of a double tap on what it covers
            if (android.os.SystemClock.uptimeMillis() - shownAt < 500) return;
            Runnable r = action;
            hide();
            if (r != null) r.run();
        });
        bar.addView(undo);
        if (host != null) {
            LinearLayout.LayoutParams in = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            in.setMargins(ui.sidePadding(640, 12), 0, ui.sidePadding(640, 12), ui.dp(12));
            host.addView(bar, in);
            return;
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.setMargins(ui.dp(12), 0, ui.dp(12), ui.dp(12));
        ((ViewGroup) activity.findViewById(android.R.id.content)).addView(bar, lp);
    }
}
