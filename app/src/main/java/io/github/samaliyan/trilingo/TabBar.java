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
        setId(R.id.tab_bar);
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
            icon.setImageDrawable(Icons.of(ICONS[i], on ? ui.navOn : ui.navIcon));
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
                TextView b = ui.line(10, Ui.onColor(ui.danger), Ui.MEDIUM);
                b.setGravity(Gravity.CENTER);
                b.setMinWidth(ui.dp(16));
                b.setMinHeight(ui.dp(16));
                b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
                b.setBackground(ui.roundFull(ui.danger, 8));
                b.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                b.setVisibility(GONE);
                android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
                box.addView(b, bp);
                item.addView(box, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                badge = b;
                practiceItem = item;
            } else item.addView(icon, new LayoutParams(ui.dp(compact ? 44 : 56), ui.dp(28)));
            TextView t = ui.line(12, on ? ui.navOn : ui.navIcon, Ui.MEDIUM);
            // with a very large font the four names still fit beside each other
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(t.getTextSize(), ui.dp(15)));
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
                else if (a.findViewById(R.id.page_scroll) instanceof android.widget.ScrollView)     // the open tab: to its top
                    ((android.widget.ScrollView) a.findViewById(R.id.page_scroll)).smoothScrollTo(0, 0);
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
    static void open(Activity from, int tab) {
        open(from, tab, false);
    }

    /** The Learn tab; {@code begin}: with today's next open step begun at once ({@link LearnActivity#EXTRA_GO}). */
    static void learn(Activity from, boolean begin) {
        open(from, LEARN, begin);
    }

    @SuppressWarnings("deprecation")
    private static void open(Activity from, int tab, boolean begin) {
        // Translate opened for a text another app shared is alone in a task of its own: the other tabs are opened in
        // the app's task, where they may be open already (two Learn pages would ask the same words twice)
        if (tab != TRANSLATE && guest(from)) {
            from.startActivity(DoorActivity.intent(from, tab == LEARN ? WayIn.LEARN : tab == PRACTICE ? WayIn.PRACTICE : WayIn.ME));
            return;
        }
        // from a page the door put above a test, or one opened there ("Open Translate" in Review or Saved words): above
        // the test too, Back leads to it; as a tab its Back would close the app with the test in it
        if (Pages.overAnother(from.getTaskId())) {
            Intent it = new Intent(from, screen(tab)).putExtra(EXTRA_TAB, false);
            if (tab != TRANSLATE || Pages.translatePage(from, from.getTaskId())) it.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            from.startActivity(it);
            return;
        }
        Intent it = new Intent(from, screen(tab)).putExtra(EXTRA_TAB, true)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (begin) it.putExtra(LearnActivity.EXTRA_GO, true);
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
        return WayIn.tab(a.isTaskRoot(), said(it), it != null && (it.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    /**
     * The same for a page made anew (dark mode, text size, the app ended by Android), from what it was last ({@code
     * saved} has it under {@link #EXTRA_TAB}): it gets the intent it was first opened with, not the one that brought
     * it above a test since.
     */
    static boolean openedAsTab(Activity a, android.os.Bundle saved) {
        boolean tab = saved != null && saved.containsKey(EXTRA_TAB) ? WayIn.tabAgain(saved.getBoolean(EXTRA_TAB), a.isTaskRoot()) : openedAsTab(a);
        if (a.getIntent() != null && tab != said(a.getIntent()) > 0) a.getIntent().putExtra(EXTRA_TAB, tab);
        return tab;
    }

    /** Whether the page, a tab or not until now, is one after {@code now} brought it to the front ({@link WayIn#tabNow}). */
    static boolean tabNow(Activity a, boolean was, Intent now, boolean byNewTask) {
        int said = said(now);
        // (kept in its own intent, which it gets again when it is made anew)
        if (said != 0 && a.getIntent() != null) a.getIntent().putExtra(EXTRA_TAB, said > 0);
        return WayIn.tabNow(was, a.isTaskRoot(), icon(now), said, byNewTask && now != null && (now.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    /** What the app itself says of the page in an intent: 1 a tab, -1 a page above another one, 0 nothing. */
    private static int said(Intent it) {
        return it == null || !it.hasExtra(EXTRA_TAB) ? 0 : it.getBooleanExtra(EXTRA_TAB, false) ? 1 : -1;
    }

    /** The intent of the app's icon. */
    static boolean icon(Intent it) {
        return it != null && Intent.ACTION_MAIN.equals(it.getAction()) && it.hasCategory(Intent.CATEGORY_LAUNCHER);
    }

    /** The page was opened for a text another app shared ({@link TextMenuActivity}): a task (and a card in the recent apps) of its own. */
    private static boolean guest(Activity a) {
        return a.getIntent() != null && WayIn.guest(a.getIntent().getFlags());
    }

    /** True when the tab bar of the page is to be seen: a tab with nothing begun on it. */
    static boolean inView(Activity a) {
        View bar = a.findViewById(R.id.tab_bar);
        return bar != null && bar.getVisibility() == VISIBLE;
    }

    /** True for an intent that puts the page above another one ({@link DoorActivity}): no tab bar, Back goes there. */
    static boolean overAnother(Intent it) {
        return said(it) < 0;
    }
}
