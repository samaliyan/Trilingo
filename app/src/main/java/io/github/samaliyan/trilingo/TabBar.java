package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The bottom navigation of the four main screens: Translate, Learn, Practice and Me. Each tab is one screen
 * (an Activity) that is brought to the front when its tab is tapped, so it keeps its state; Back on Learn,
 * Practice or Me goes to Translate, and Back on Translate leaves the app.
 */
final class TabBar extends LinearLayout {
    static final int TRANSLATE = 0, LEARN = 1, PRACTICE = 2, ME = 3;
    /** Marks an intent made by the tab bar: the screen is a tab (shows the bar, Back goes to Translate). */
    static final String EXTRA_TAB = "io.github.samaliyan.trilingo.TAB";

    private static final int[] LABELS = {R.string.tab_translate, R.string.tab_learn, R.string.tab_practice, R.string.tab_me};
    private static final Icons.Kind[] ICONS = {Icons.Kind.GLOBE, Icons.Kind.BOOK, Icons.Kind.CARDS, Icons.Kind.PERSON};

    TabBar(Activity a, Ui ui, int selected) {
        super(a);
        setOrientation(VERTICAL);
        setBackgroundColor(ui.surface);
        View divider = new View(a);
        divider.setBackgroundColor(ui.line);
        divider.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(divider, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(56));
        for (int i = 0; i < LABELS.length; i++) {
            boolean on = i == selected;
            String label = a.getString(LABELS[i]);
            LinearLayout item = new LinearLayout(a);
            item.setOrientation(VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(ui.dp(56));
            item.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4));
            item.setBackground(ui.ripple(null, 0));
            ImageView icon = new ImageView(a);
            icon.setImageDrawable(Icons.of(ICONS[i], on ? ui.accent : ui.sub));
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            int ph = ui.dp(16), pv = ui.dp(3);
            icon.setPadding(ph, pv, ph, pv);
            // the chosen tab: its icon on a soft accent pill
            if (on) icon.setBackground(ui.round(ui.accentSoft, 14));
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.addView(icon, new LayoutParams(ui.dp(56), ui.dp(28)));
            TextView t = ui.line(12, on ? ui.accent : ui.sub, Ui.MEDIUM);
            t.setText(label);
            t.setGravity(Gravity.CENTER);
            LayoutParams tp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = ui.dp(3);
            item.addView(t, tp);
            item.setContentDescription(label);
            item.setSelected(on);
            item.setClickable(true);
            item.setFocusable(true);
            final int tab = i;
            item.setOnClickListener(v -> {
                if (tab != selected) open(a, tab);
            });
            row.addView(item, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static Class<?> screen(int tab) {
        switch (tab) {
            case LEARN: return LearnActivity.class;
            case PRACTICE: return PracticeHubActivity.class;
            case ME: return MeActivity.class;
            default: return MainActivity.class;
        }
    }

    /** Shows a tab: its screen comes to the front as it was left (or opens the first time), without animation. */
    @SuppressWarnings("deprecation")
    static void open(Activity from, int tab) {
        Intent it = new Intent(from, screen(tab)).putExtra(EXTRA_TAB, true)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        from.startActivity(it);
        from.overridePendingTransition(0, 0);
    }

    /**
     * True when {@code a} was opened as a tab: by the tab bar, as the first screen of the app's task, or by a
     * widget, tile or notification (a new task). Opened from another screen (a word from Scan text, Learn from
     * Progress), it is an ordinary screen: no tab bar, and Back returns to that screen.
     */
    static boolean openedAsTab(Activity a) {
        Intent it = a.getIntent();
        if (a.isTaskRoot()) return true;
        return it != null && (it.getBooleanExtra(EXTRA_TAB, false) || (it.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    /** True for an intent from the tab bar (a screen brought to the front becomes a tab). */
    static boolean fromTabBar(Intent it) {
        return it != null && it.getBooleanExtra(EXTRA_TAB, false);
    }
}
