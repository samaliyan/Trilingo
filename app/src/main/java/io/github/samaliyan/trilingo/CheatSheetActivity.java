package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Cheat sheets ({@link CheatSheets}): without {@link #EXTRA_SHEET} the list of a language's sheets (German |
 * English tabs), with it one sheet — its tables and tips on one page, and the full lessons at the end. Captions,
 * tips and titles follow the explanation language of the grammar (the button in the bar changes it).
 * "Test me" on a sheet covers the tables' key cells ({@link TableQuiz}): tap one to see it, again if it was not
 * known; a count at the end (nothing is kept).
 */
public final class CheatSheetActivity extends Activity {
    /** The sheet to show (its id); none = the list. */
    static final String EXTRA_SHEET = "sheet";

    private static volatile List<CheatSheets.Sheet> cache;

    private Ui ui;
    private Store store;
    private LinearLayout list, tabs;
    private final TextView[] tab = new TextView[2];
    private String sheetId;
    /** "Test me" is on: the tables' key cells are covered. */
    private boolean testing;
    /** In a test, per table of the sheet (in order): which cells are covered and each cell's state. */
    private final List<boolean[][]> masks = new java.util.ArrayList<>();
    private final List<int[][]> states = new java.util.ArrayList<>();
    /** The states as kept over a rotation, until the tables are drawn again. */
    private String[] keptStates;
    private TextView counter;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        ui = Ui.of(this);
        ui.applyWindow(this);
        sheetId = getIntent().getStringExtra(EXTRA_SHEET);
        if (saved != null) {
            testing = saved.getBoolean("testing");
            keptStates = saved.getStringArray("testStates");
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(4), ui.dp(8), ui.dp(12), ui.dp(4));
        ImageButton back = ui.iconButton(Icons.Kind.BACK, ui.text, getString(R.string.back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        TextView title = ui.new Title(21, this);
        title.setText(R.string.cheat_title);
        title.setPadding(ui.dp(4), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(GrammarViews.explainButton(this, ui, store, this::render));
        root.addView(bar);

        tabs = new LinearLayout(this);
        tabs.setPadding(ui.sidePadding(720, 16), ui.dp(8), ui.sidePadding(720, 16), ui.dp(4));
        String[] names = {getString(R.string.grammar_german), getString(R.string.grammar_english)};
        for (int i = 0; i < 2; i++) {
            final Lang l = i == 0 ? Lang.DE : Lang.EN;
            TextView t = ui.text(14, ui.text, Ui.MEDIUM);
            t.setText(names[i]);
            t.setContentDescription(getString(R.string.grammar_tab_desc, names[i]));
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(48));
            t.setClickable(true);
            t.setFocusable(true);
            t.setOnClickListener(v -> {
                if (store.grammarLang() == l) return;
                store.setGrammarLang(l);
                render();
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i == 1) tp.leftMargin = ui.dp(8);
            tabs.addView(t, tp);
            tab[i] = t;
        }
        root.addView(tabs);

        ScrollView scroll = new ScrollView(this);
        scroll.setId(R.id.page_scroll);                // Android keeps its place over a turn
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int side = ui.sidePadding(720, 16);
        list.setPadding(side, ui.dp(4), side, ui.dp(28));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        render();
        if (cache == null || Lexicon.grammar() == null) {
            android.content.res.AssetManager am = getAssets();
            new Thread(() -> {
                try {
                    if (cache == null) {
                        try (InputStream in = am.open("cheatsheets.txt")) {
                            cache = CheatSheets.parse(in);
                        }
                    }
                } catch (IOException e) {
                    cache = java.util.Collections.emptyList();
                }
                runOnUiThread(() -> {
                    if (!isDestroyed()) render();
                });
            }, "cheatsheets").start();
            Lexicon.load(this, () -> runOnUiThread(() -> {
                if (!isDestroyed()) render();
            }));
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("testing", testing);
        String[] kept = new String[states.size()];
        for (int i = 0; i < kept.length; i++) kept[i] = encode(states.get(i));
        out.putStringArray("testStates", kept);
    }

    /** A table's cell states as text: one digit per cell, rows separated by "/". */
    private static String encode(int[][] st) {
        StringBuilder b = new StringBuilder();
        for (int r = 0; r < st.length; r++) {
            if (r > 0) b.append('/');
            for (int x : st[r]) b.append((char) ('0' + x));
        }
        return b.toString();
    }

    /** {@link #encode}'s text back into {@code into} when it has the same shape; false when it has not. */
    private static boolean decode(String s, int[][] into) {
        if (s == null) return false;
        String[] rows = s.split("/", -1);
        if (rows.length != into.length) return false;
        for (int r = 0; r < rows.length; r++) if (rows[r].length() != into[r].length) return false;
        for (int r = 0; r < rows.length; r++)
            for (int c = 0; c < rows[r].length(); c++) {
                int x = rows[r].charAt(c) - '0';
                into[r][c] = x == TableQuiz.KNEW || x == TableQuiz.MISSED ? x : TableQuiz.HIDDEN;
            }
        return true;
    }

    @Override protected void onRestart() {
        super.onRestart();
        render();                                      // the explanation language may have changed in a lesson
    }

    private void render() {
        list.removeAllViews();
        List<CheatSheets.Sheet> all = cache;
        Lang explain = store.explainLang();
        CheatSheets.Sheet sheet = all == null || sheetId == null ? null : CheatSheets.get(all, sheetId);
        tabs.setVisibility(sheetId == null ? View.VISIBLE : View.GONE);
        if (all == null) {
            empty(getString(R.string.loading));
            return;
        }
        if (sheetId != null) {
            if (sheet == null) empty(getString(R.string.cheat_none));
            else sheet(sheet, explain);
            return;
        }
        Lang lang = store.grammarLang();
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 0) == (lang == Lang.DE);
            tab[i].setTextColor(on ? ui.onAccent : ui.text);
            tab[i].setBackground(ui.ripple(on ? ui.round(ui.accent, 20) : ui.outline(ui.surface, ui.line, 20), 20));
            tab[i].setSelected(on);
        }
        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(R.string.cheat_intro);
        intro.setLineSpacing(0, 1.25f);
        list.addView(intro, Page.full(ui.dp(6), ui.dp(6)));
        List<CheatSheets.Sheet> mine = CheatSheets.of(all, lang);
        if (mine.isEmpty()) empty(getString(R.string.cheat_none));
        for (CheatSheets.Sheet s : mine) list.addView(row(s, explain), Page.full(ui.dp(8), 0));
    }

    /** A sheet in the list: its title, levels and how many tables. */
    private View row(CheatSheets.Sheet s, Lang explain) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 16), 16));
        r.setPadding(ui.dp(14), ui.dp(12), ui.dp(10), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        ImageView i = new ImageView(this);
        i.setImageDrawable(Icons.of(Icons.Kind.TABLE, ui.accent));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        GrammarViews.show(t, s.title(explain), explain);
        texts.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(getResources().getQuantityString(R.plurals.cheat_tables, s.tables(), s.level, s.tables()));
        texts.addView(n);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(texts, tp);
        ImageView go = new ImageView(this);
        go.setImageDrawable(Icons.of(Icons.Kind.CHEVRON, ui.sub));
        go.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(go, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        r.setContentDescription(android.text.TextUtils.concat(Ui.marked(s.title(explain)), ", ", n.getText()));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, CheatSheetActivity.class).putExtra(EXTRA_SHEET, s.id))));
        return r;
    }

    /** One sheet: its title, the tables and tips in order, then its full lessons. */
    private void sheet(CheatSheets.Sheet s, Lang explain) {
        TextView t = ui.text(22, ui.text, Ui.MEDIUM);
        GrammarViews.show(t, s.title(explain), explain);
        Ui.heading(t);
        list.addView(t, Page.full(ui.dp(8), 0));
        TextView lv = ui.text(13, ui.sub, Ui.REGULAR);
        lv.setText(getString(R.string.cheat_levels, s.level, s.lang == Lang.DE ? getString(R.string.grammar_german) : getString(R.string.grammar_english)));
        list.addView(lv, Page.full(ui.dp(2), ui.dp(4)));
        // test me: the key cells covered
        TextView test = ui.pill(getString(testing ? R.string.cheat_test_off : R.string.cheat_test_on), !testing);
        test.setOnClickListener(v -> {
            testing = !testing;
            states.clear();
            masks.clear();
            keptStates = null;
            render();
        });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = ui.dp(8);
        list.addView(test, tp);
        if (testing) {
            TextView how = ui.text(14, ui.sub, Ui.REGULAR);
            how.setText(R.string.cheat_test_how);
            how.setLineSpacing(0, 1.25f);
            list.addView(how, Page.full(ui.dp(8), 0));
        }
        int table = 0;
        for (CheatSheets.Block b : s.blocks) {
            if (b.table) {
                String cap = b.caption(explain);
                if (!cap.isEmpty()) {
                    TextView c = ui.text(16, ui.text, Ui.MEDIUM);
                    GrammarViews.show(c, cap, explain);
                    Ui.heading(c);
                    list.addView(c, Page.full(ui.dp(18), ui.dp(8)));
                }
                View tv;
                if (testing) {
                    if (table >= states.size()) {
                        boolean[][] mask = TableQuiz.hidden(b.rows, b.marked);
                        int[][] st = new int[mask.length][];
                        for (int r = 0; r < mask.length; r++) st[r] = new int[mask[r].length];
                        if (keptStates != null && table < keptStates.length) decode(keptStates[table], st);
                        masks.add(mask);
                        states.add(st);
                    }
                    tv = GrammarTable.build(this, ui, b.rows, b.marked, false, Integer.MAX_VALUE, null, masks.get(table),
                            states.get(table), this::count);
                } else {
                    tv = GrammarTable.build(this, ui, b.rows, b.marked, false, Integer.MAX_VALUE, null);
                }
                table++;
                ((LinearLayout.LayoutParams) tv.getLayoutParams()).topMargin = cap.isEmpty() ? ui.dp(14) : 0;
                list.addView(tv);
            } else {
                list.addView(tip(b.tip(explain), explain), Page.full(ui.dp(12), 0));
            }
        }
        keptStates = null;
        if (testing) {
            counter = ui.text(16, ui.text, Ui.MEDIUM);
            counter.setLineSpacing(0, 1.25f);
            counter.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            list.addView(counter, Page.full(ui.dp(18), 0));
            count();
            TextView again = ui.pill(getString(R.string.cheat_test_again), false);
            again.setOnClickListener(v -> {
                for (int[][] st : states) for (int[] row : st) java.util.Arrays.fill(row, TableQuiz.HIDDEN);
                render();
            });
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ap.topMargin = ui.dp(10);
            list.addView(again, ap);
        }
        Grammar g = Lexicon.grammar();
        if (g == null || s.see.isEmpty()) return;
        boolean any = false;
        for (String id : s.see) {
            Grammar.Lesson l = g.get(id);
            if (l == null) continue;
            if (!any) list.addView(GrammarViews.header(this, ui, getString(R.string.cheat_lessons)));
            any = true;
            list.addView(GrammarViews.row(this, ui, l, explain, false, v -> GrammarViews.open(this, l)));
        }
    }

    /** The test's count: knew it, didn't, still covered (all shown: how many were known). */
    private void count() {
        if (counter == null) return;
        int knew = 0, missed = 0, left = 0;
        for (int t = 0; t < states.size(); t++) {
            boolean[][] mask = masks.get(t);
            int[][] st = states.get(t);
            for (int r = 0; r < mask.length; r++)
                for (int c = 0; c < mask[r].length; c++) {
                    if (!mask[r][c]) continue;
                    if (st[r][c] == TableQuiz.KNEW) knew++;
                    else if (st[r][c] == TableQuiz.MISSED) missed++;
                    else left++;
                }
        }
        counter.setText(left == 0 ? getString(R.string.cheat_test_done, knew, knew + missed)
                : getString(R.string.cheat_test_count, knew, missed, left));
    }

    /** A short tip: an accent line at the start, the text. */
    private View tip(String text, Lang explain) {
        LinearLayout box = new LinearLayout(this);
        box.setBackground(ui.round(ui.accentSoft, 14));
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        TextView t = ui.text(15, ui.text, Ui.REGULAR);
        GrammarViews.prose(t, text, explain, ui.accent);
        t.setLineSpacing(0, explain == Lang.FA ? 1.4f : 1.25f);
        t.setTextIsSelectable(true);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private void empty(String text) {
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
        list.addView(t, Page.full());
    }
}
