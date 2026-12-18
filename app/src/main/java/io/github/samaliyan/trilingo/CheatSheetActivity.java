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

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        ui = Ui.of(this);
        ui.applyWindow(this);
        sheetId = getIntent().getStringExtra(EXTRA_SHEET);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(4), ui.dp(8), ui.dp(12), ui.dp(4));
        ImageButton back = ui.iconButton(Icons.Kind.BACK, ui.text, getString(R.string.back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        TextView title = ui.line(22, ui.text, Ui.MEDIUM);
        title.setText(R.string.cheat_title);
        title.setPadding(ui.dp(4), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(GrammarViews.explainButton(this, ui, store, this::render));
        root.addView(bar);

        tabs = new LinearLayout(this);
        tabs.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(4));
        String[] names = {getString(R.string.grammar_german), getString(R.string.grammar_english)};
        for (int i = 0; i < 2; i++) {
            final Lang l = i == 0 ? Lang.DE : Lang.EN;
            TextView t = ui.text(14, ui.text, Ui.MEDIUM);
            t.setText(names[i]);
            t.setContentDescription(getString(R.string.grammar_tab_desc, names[i]));
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(40));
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
        TextView n = ui.line(13, ui.sub, Ui.REGULAR);
        n.setText(getResources().getQuantityString(R.plurals.cheat_tables, s.tables(), s.level, s.tables()));
        texts.addView(n);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(texts, tp);
        ImageView go = new ImageView(this);
        go.setImageDrawable(Icons.of(Icons.Kind.CHEVRON, ui.sub));
        go.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(go, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        r.setContentDescription(s.title(explain) + ", " + n.getText());
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, CheatSheetActivity.class).putExtra(EXTRA_SHEET, s.id))));
        return r;
    }

    /** One sheet: its title, the tables and tips in order, then its full lessons. */
    private void sheet(CheatSheets.Sheet s, Lang explain) {
        TextView t = ui.text(22, ui.text, Ui.MEDIUM);
        GrammarViews.show(t, s.title(explain), explain);
        list.addView(t, Page.full(ui.dp(8), 0));
        TextView lv = ui.line(13, ui.sub, Ui.REGULAR);
        lv.setText(getString(R.string.cheat_levels, s.level, s.lang == Lang.DE ? getString(R.string.grammar_german) : getString(R.string.grammar_english)));
        list.addView(lv, Page.full(ui.dp(2), ui.dp(4)));
        for (CheatSheets.Block b : s.blocks) {
            if (b.table) {
                String cap = b.caption(explain);
                if (!cap.isEmpty()) {
                    TextView c = ui.text(16, ui.text, Ui.MEDIUM);
                    GrammarViews.show(c, cap, explain);
                    list.addView(c, Page.full(ui.dp(18), ui.dp(8)));
                }
                View table = GrammarTable.build(this, ui, b.rows, b.marked, false, Integer.MAX_VALUE, null);
                ((LinearLayout.LayoutParams) table.getLayoutParams()).topMargin = cap.isEmpty() ? ui.dp(14) : 0;
                list.addView(table);
            } else {
                list.addView(tip(b.tip(explain), explain), Page.full(ui.dp(12), 0));
            }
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

    /** A short tip: an accent line at the start, the text. */
    private View tip(String text, Lang explain) {
        LinearLayout box = new LinearLayout(this);
        box.setBackground(ui.round(ui.accentSoft, 14));
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        TextView t = ui.text(15, ui.text, Ui.REGULAR);
        GrammarViews.show(t, text, explain);
        t.setLineSpacing(0, explain == Lang.FA ? 1.4f : 1.25f);
        t.setTextIsSelectable(true);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private void empty(String text) {
        TextView t = ui.text(16, ui.sub, Ui.REGULAR);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
        list.addView(t, Page.full());
    }
}
