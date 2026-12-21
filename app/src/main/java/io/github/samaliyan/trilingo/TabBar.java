package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The bottom navigation of the four main screens: Translate, Learn, Practice and Me. Each tab is one screen
 * (an Activity) that is brought to the front when its tab is tapped, so it keeps its state; Back on Learn,
 * Practice or Me goes to Translate, and Back on Translate leaves the app. The Practice tab shows how many
 * words and grammar questions are due ({@link DueCount}).
 */
final class TabBar extends LinearLayout implements DueCount.Listener {
    static final int TRANSLATE = 0, LEARN = 1, PRACTICE = 2, ME = 3;
    /** Marks an intent made by the tab bar: the screen is a tab (shows the bar, Back goes to Translate). */
    static final String EXTRA_TAB = "io.github.samaliyan.trilingo.TAB";

    private static final int[] LABELS = {R.string.tab_translate, R.string.tab_learn, R.string.tab_practice, R.string.tab_me};
    private static final Icons.Kind[] ICONS = {Icons.Kind.GLOBE, Icons.Kind.BOOK, Icons.Kind.CARDS, Icons.Kind.PERSON};

    private final Activity a;
    private final Ui ui;
    private final int selected;
    private final LinearLayout row;
    private int builtFor = -1;
    /** The number on the Practice tab (words and grammar questions due), and the tab it is on. */
    private TextView badge;
    private View practiceItem;

    TabBar(Activity a, Ui ui, int selected) {
        super(a);
        this.a = a;
        this.ui = ui;
        this.selected = selected;
        setOrientation(VERTICAL);
        setBackgroundColor(ui.navBg);
        // the phone's own navigation bar under it in the same tint: one band at the bottom
        a.getWindow().setNavigationBarColor(ui.navBg);
        View divider = new View(a);
        divider.setBackgroundColor(ui.navLine);
        divider.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(divider, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1))));
        row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        build();
        DueCount.listen(this);
    }

    /** The screen comes to the front (a tab chosen, back from a review): what is due is counted again. */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) DueCount.refresh(getContext());
    }

    @Override public void dueCounted() {
        showDue();
    }

    /** The Practice tab's number: words and grammar questions due ("99+" past 99), none when nothing is due. */
    private void showDue() {
        if (badge == null) return;
        int n = DueCount.total();
        String label = a.getString(LABELS[PRACTICE]);
        if (n <= 0) {
            badge.setVisibility(GONE);
            practiceItem.setContentDescription(label);
            return;
        }
        badge.setText(n > 99 ? "99+" : String.valueOf(n));
        badge.setVisibility(VISIBLE);
        practiceItem.setContentDescription(a.getString(R.string.tab_due_desc, label, n));
    }

    /** Hidden (as on Translate while typing), the phone's navigation bar goes back to the screen's colour. */
    @Override
    public void setVisibility(int v) {
        super.setVisibility(v);
        if (a != null && ui != null) a.getWindow().setNavigationBarColor(v == VISIBLE ? ui.navBg : ui.bg);
    }

    /** The screens keep running when the phone turns (configChanges), so the bar follows the new shape itself. */
    @Override
    protected void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        build();
    }

    /**
     * Upright: the icon above its label (56dp). Sideways the height is scarce, so the icon sits beside its
     * label and the bar is 48dp: the cards of a word keep their room.
     */
    private void build() {
        int orientation = a.getResources().getConfiguration().orientation;
        if (orientation == builtFor) return;
        builtFor = orientation;
        boolean compact = orientation == Configuration.ORIENTATION_LANDSCAPE;
        int h = ui.dp(compact ? 48 : 56);
        row.removeAllViews();
        row.setMinimumHeight(h);
        for (int i = 0; i < LABELS.length; i++) {
            boolean on = i == selected;
            String label = a.getString(LABELS[i]);
            LinearLayout item = new LinearLayout(a);
            item.setOrientation(compact ? HORIZONTAL : VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(h);
            item.setPadding(ui.dp(2), ui.dp(compact ? 2 : 4), ui.dp(2), ui.dp(compact ? 2 : 4));
            item.setBackground(ui.ripple(null, 0));
            ImageView icon = new ImageView(a);
            icon.setImageDrawable(Icons.of(ICONS[i], on ? ui.accent : ui.navIcon));
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            int ph = ui.dp(compact ? 10 : 16), pv = ui.dp(3);
            icon.setPadding(ph, pv, ph, pv);
            // the chosen tab: its icon on a soft accent pill
            if (on) icon.setBackground(ui.round(ui.navPill, 14));
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (i == PRACTICE) {
                // the number due, at the icon's top end
                android.widget.FrameLayout box = new android.widget.FrameLayout(a);
                box.addView(icon, new android.widget.FrameLayout.LayoutParams(ui.dp(compact ? 44 : 56), ui.dp(28)));
                TextView b = ui.line(10, 0xFFFFFFFF, Ui.MEDIUM);
                b.setGravity(Gravity.CENTER);
                b.setMinWidth(ui.dp(16));
                b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
                b.setBackground(ui.roundFull(ui.danger, 8));
                b.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                b.setVisibility(GONE);
                android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(16), Gravity.TOP | Gravity.END);
                box.addView(b, bp);
                item.addView(box, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                badge = b;
                practiceItem = item;
            } else item.addView(icon, new LayoutParams(ui.dp(compact ? 44 : 56), ui.dp(28)));
            TextView t = ui.line(12, on ? ui.accent : ui.navIcon, Ui.MEDIUM);
            t.setText(label);
            t.setGravity(Gravity.CENTER);
            LayoutParams tp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (compact) tp.setMarginStart(ui.dp(6)); else tp.topMargin = ui.dp(3);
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
        showDue();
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
