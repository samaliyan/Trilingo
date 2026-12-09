package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Grammar: every English and German lesson by level, and a search that finds lessons by topic
 * (in Persian, English or German) or by a word ("fernsehen" → separable verbs).
 */
public final class GrammarActivity extends Activity {
    /** Optional text to search for when the screen opens. */
    static final String EXTRA_QUERY = "query";

    private Ui ui;
    private Store store;
    private EditText search;
    private ImageButton clear;
    private LinearLayout list, tabs;
    private ScrollView scroll;
    private final TextView[] tab = new TextView[2];

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        // opened anew, the screen starts on the language being learned; its German | English tabs browse the other
        if (saved == null) store.setGrammarLang(store.learning());
        ui = Ui.of(this);
        ui.applyWindow(this);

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
        title.setText(R.string.grammar);
        title.setPadding(ui.dp(4), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(GrammarViews.explainButton(this, ui, store, this::render));
        ImageButton more = ui.iconButton(Icons.Kind.LIST, ui.text, getString(R.string.gx_more));
        more.setImageDrawable(GrammarBadge.of(GrammarBadge.Kind.DOTS, ui.text));
        more.setOnClickListener(v -> menu());
        bar.addView(more, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(48)));
        root.addView(bar);

        // search field
        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ui.outline(ui.surface, ui.line, 24));
        field.setPadding(ui.dp(14), 0, ui.dp(2), 0);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.Kind.SEARCH, ui.sub));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        field.addView(icon, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        search = new EditText(this);
        search.setBackground(null);
        search.setHint(R.string.grammar_search_hint);
        search.setHintTextColor(ui.sub);
        search.setTextColor(ui.text);
        ui.textSize(search, 16);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(ui.dp(10), ui.dp(12), ui.dp(4), ui.dp(12));
        search.setContentDescription(getString(R.string.grammar_search_hint));
        Ui.bidi(search);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void afterTextChanged(Editable s) {
                render();
            }
        });
        search.setOnEditorActionListener((v, id, ev) -> {
            hideKeyboard();
            return true;
        });
        field.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        clear = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.clear));
        clear.setOnClickListener(v -> search.setText(""));
        field.addView(clear, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.leftMargin = ui.dp(16);
        fp.rightMargin = ui.dp(16);
        fp.topMargin = ui.dp(4);
        root.addView(field, fp);

        // German | English
        tabs = new LinearLayout(this);
        tabs.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(4));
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
                scroll.scrollTo(0, 0);
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i == 1) tp.leftMargin = ui.dp(8);
            tabs.addView(t, tp);
            tab[i] = t;
        }
        root.addView(tabs);

        scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(24));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        String q = saved == null ? getIntent().getStringExtra(EXTRA_QUERY) : null;
        if (q != null) search.setText(q);
        render();
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (!isDestroyed()) render();
        }));
    }

    @Override protected void onRestart() {
        super.onRestart();
        render();                                      // the explanation language may have changed in a lesson
    }

    private void render() {
        if (list == null) return;
        list.removeAllViews();
        String q = Text.clean(search.getText().toString());
        clear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
        Lang explain = store.explainLang();
        Grammar g = Lexicon.grammar();
        tabs.setVisibility(q.isEmpty() ? View.VISIBLE : View.GONE);
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 0) == (store.grammarLang() == Lang.DE);
            tab[i].setTextColor(on ? ui.onAccent : ui.text);
            tab[i].setBackground(ui.ripple(on ? ui.round(ui.accent, 20) : ui.outline(ui.surface, ui.line, 20), 20));
            tab[i].setSelected(on);
        }
        if (g == null) {
            note(getString(R.string.loading), null);
            return;
        }
        if (q.isEmpty()) {
            path(g, explain);
            return;
        }
        List<Grammar.Lesson> found = Lexicon.searchGrammar(q);
        if (found.isEmpty()) {
            note(getString(R.string.grammar_nothing), getString(R.string.grammar_nothing_hint));
            return;
        }
        list.addView(GrammarViews.header(this, ui, getResources().getQuantityString(R.plurals.lessons_found, found.size(), found.size())));
        for (Grammar.Lesson l : found)
            list.addView(GrammarViews.row(this, ui, l, explain, true, v -> {
                hideKeyboard();
                GrammarViews.open(this, l);
            }));
    }

    /** Levels on the path; B2 and C1 share one part. */
    private static final String[][] PARTS = {{"A1"}, {"A2"}, {"B1"}, {"B2", "C1"}};

    /**
     * The lessons as a path: the lesson to continue on top, a suggestion from "Check a sentence", the exercises,
     * then each level with how much is done and its lessons in order (done, the current one, the rest).
     */
    private void path(Grammar g, Lang explain) {
        GrammarProgress p = Store.grammarProgress(this);
        long now = System.currentTimeMillis();
        List<Grammar.Lesson> all = g.of(store.grammarLang());
        String current = p.continueId(all);
        list.addView(streakRow(p, now), Page.full(ui.dp(6), 0));
        View cont = continueCard(g, p, current, all, explain, now);
        if (cont != null) list.addView(cont, Page.full(ui.dp(10), 0));
        int doneAll = 0;
        for (Grammar.Lesson l : all) if (p.done(l.id)) doneAll++;
        if (doneAll < 3) list.addView(placementCard(), Page.full(ui.dp(10), 0));
        View sug = suggestionCard(g, p, explain, now);
        if (sug != null) list.addView(sug, Page.full(ui.dp(10), 0));
        List<Grammar.Lesson> both = new ArrayList<>(g.of(Lang.DE));
        both.addAll(g.of(Lang.EN));
        int daily = p.dailyPlan(both, now).size();
        if (daily > 0) list.addView(smallRow(GrammarBadge.of(GrammarBadge.Kind.CLOCK, GrammarViews.orange(ui)),
                getResources().getQuantityString(R.plurals.gx_daily_questions, daily, daily), getString(R.string.gx_daily_note),
                v -> startActivity(new android.content.Intent(this, GrammarReviewActivity.class))), Page.full(ui.dp(10), 0));
        list.addView(exerciseTiles());
        int mistakes = p.mistakeCount();
        list.addView(smallRow(Icons.of(Icons.Kind.PEN, ui.danger), getString(R.string.gx_mistakes),
                mistakes == 0 ? getString(R.string.gx_mistakes_none_short)
                        : getResources().getQuantityString(R.plurals.gx_mistakes_n, mistakes, mistakes),
                v -> startActivity(new android.content.Intent(this, MistakesActivity.class))), Page.full(ui.dp(8), 0));
        for (String[] part : PARTS) {
            List<Grammar.Lesson> ls = new ArrayList<>();
            for (Grammar.Lesson l : all) if (Arrays.asList(part).contains(l.level)) ls.add(l);
            if (ls.isEmpty()) continue;
            int done = 0;
            for (Grammar.Lesson l : ls) if (p.done(l.id)) done++;
            list.addView(levelHeader(part, done, ls, p));
            for (int i = 0; i < ls.size(); i++) list.addView(pathRow(ls.get(i), i, ls.size(), p, current, explain, now));
        }
    }

    /** The menu of the top bar: Find my level, My mistakes, today's grammar review. */
    private void menu() {
        String[] items = {getString(R.string.gx_find_level), getString(R.string.gx_mistakes), getString(R.string.gx_daily_title)};
        new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                .setItems(items, (d, w) -> {
                    Class<?> c = w == 0 ? PlacementActivity.class : w == 1 ? MistakesActivity.class : GrammarReviewActivity.class;
                    android.content.Intent it = new android.content.Intent(this, c);
                    if (w == 0) it.putExtra(PlacementActivity.EXTRA_LANG, store.grammarLang().code);
                    startActivity(it);
                }).show();
    }

    /** The grammar streak: a flame and "3 days" (grey while today has no grammar yet), and the best. */
    private View streakRow(GrammarProgress p, long now) {
        // one streak in the whole app: a day with words or grammar counts
        Progress words = Store.notebook(this).progress;
        int n = Streak.combined(words, p, now);
        boolean today = Streak.activeToday(words, p, now);
        int bestAll = Streak.bestCombined(words, p, now);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(2));
        ImageView flame = new ImageView(this);
        flame.setImageDrawable(GrammarBadge.of(GrammarBadge.Kind.FLAME, today ? GrammarViews.orange(ui) : ui.sub));
        flame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(flame, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        TextView t = ui.line(14, today ? ui.text : ui.sub, Ui.MEDIUM);
        t.setText(getResources().getQuantityString(R.plurals.gx_streak_days, n, n));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(8);
        row.addView(t, tp);
        if (bestAll > n) {
            TextView best = ui.line(12, ui.sub, Ui.REGULAR);
            best.setText(getString(R.string.gx_streak_best, bestAll));
            row.addView(best);
        }
        row.setContentDescription(getResources().getQuantityString(R.plurals.gx_streak_desc, n, n)
                + (today ? "" : ", " + getString(R.string.gx_streak_not_today)));
        row.setFocusable(true);
        return row;
    }

    /** "Not sure where to start? Find my level" (while fewer than three lessons are done). */
    private View placementCard() {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(ui.ripple(ui.outline(ui.accentSoft, ui.accent, 16), 16));
        c.setPadding(ui.dp(14), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(15, ui.text, Ui.MEDIUM);
        t.setText(R.string.gx_find_level_title);
        texts.addView(t, Page.full());
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(R.string.gx_find_level_note);
        n.setLineSpacing(0, 1.2f);
        texts.addView(n, Page.full(ui.dp(2), 0));
        c.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView go = ui.pill(getString(R.string.gx_find_level), true);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40));
        gp.leftMargin = ui.dp(10);
        c.addView(go, gp);
        View.OnClickListener open = Ui.once(v -> startActivity(new android.content.Intent(this, PlacementActivity.class)
                .putExtra(PlacementActivity.EXTRA_LANG, store.grammarLang().code)));
        go.setOnClickListener(open);
        c.setOnClickListener(open);
        return c;
    }

    /** A row with an icon, a title and a note (My mistakes, today's grammar review). */
    private View smallRow(android.graphics.drawable.Drawable icon, String title, String note, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 16), 16));
        r.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        r.setMinimumHeight(ui.dp(52));
        ImageView i = new ImageView(this);
        i.setImageDrawable(icon);
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        TextView t = ui.line(15, ui.text, Ui.MEDIUM);
        t.setText(title);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(t, tp);
        TextView n = ui.line(13, ui.sub, Ui.REGULAR);
        n.setText(note);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.leftMargin = ui.dp(8);
        r.addView(n, np);
        r.setContentDescription(title + ", " + note);
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(click));
        return r;
    }

    /** The lesson to go on with: title, its first example, how far, and Continue (or Start / Review). */
    private View continueCard(Grammar g, GrammarProgress p, String id, List<Grammar.Lesson> all, Lang explain, long now) {
        Grammar.Lesson l = id == null ? null : g.get(id);
        boolean reviewing = false;
        if (l == null) {                                       // all done: the first one due for review
            for (Grammar.Lesson x : all) if (p.due(x.id, now)) {
                l = x;
                reviewing = true;
                break;
            }
        }
        if (l == null) {
            TextView t = ui.text(14, ui.sub, Ui.REGULAR);
            t.setText(R.string.grammar_all_done);
            t.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), 0);
            return t;
        }
        final Grammar.Lesson lesson = l;
        final boolean rev = reviewing;
        GrammarProgress.State s = p.get(l.id);
        boolean going = s != null && s.inProgress();
        int white = ui.onAccent;
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(ui.ripple(ui.round(ui.accent, 20), 20));
        c.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(18));
        TextView head = ui.line(12, white, Ui.MEDIUM);
        head.setText(getString(rev ? R.string.grammar_review_head : going ? R.string.grammar_continue_head : R.string.grammar_next_head, l.level));
        head.setAllCaps(true);
        head.setLetterSpacing(0.08f);
        head.setAlpha(0.85f);
        c.addView(head);
        TextView title = ui.text(19, white, Ui.MEDIUM);
        GrammarViews.show(title, l.title(explain), explain);
        title.setLineSpacing(0, 1.3f);
        c.addView(title, Page.full(ui.dp(8), 0));
        if (!l.examples.isEmpty()) {
            TextView ex = ui.text(15, white, Ui.MEDIUM);
            ex.setText(GrammarViews.highlight(ui, l.examples.get(0)[0], Grammar.highlights(l, 0), true));
            ex.setLineSpacing(0, 1.3f);
            GrammarViews.direction(ex, l.lang);
            c.addView(ex, Page.full(ui.dp(8), 0));
        }
        if (going) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(bar(s.pos, s.cards, (white & 0x00FFFFFF) | 0x4D000000, white),
                    new LinearLayout.LayoutParams(0, ui.dp(6), 1));
            TextView n = ui.line(12, white, Ui.MEDIUM);
            n.setText(getString(R.string.grammar_cards_progress, s.pos, s.cards));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.leftMargin = ui.dp(12);
            row.addView(n, np);
            c.addView(row, Page.full(ui.dp(12), 0));
        }
        TextView go = ui.text(15, ui.accent, Ui.MEDIUM);
        go.setText(rev ? R.string.grammar_review : going ? R.string.grammar_continue : R.string.grammar_start);
        go.setGravity(Gravity.CENTER);
        go.setMinHeight(ui.dp(44));
        go.setPadding(ui.dp(22), 0, ui.dp(22), 0);
        go.setBackground(ui.ripple(ui.round(ui.dark ? ui.surface : 0xFFFFFFFF, 22), 22));
        go.setClickable(true);
        go.setFocusable(true);
        View.OnClickListener open = Ui.once(v -> {
            if (rev) GrammarViews.openReview(this, lesson);
            else GrammarViews.open(this, lesson);
        });
        go.setOnClickListener(open);
        c.setOnClickListener(open);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = ui.dp(14);
        c.addView(go, gp);
        return c;
    }

    /** A thin rounded progress bar: {@code done} of {@code of} filled. */
    private View bar(int done, int of, int track, int fill) {
        LinearLayout b = new LinearLayout(this);
        b.setBackground(ui.round(track, 3));
        b.setWeightSum(Math.max(1, of));
        if (done > 0) {
            View f = new View(this);
            f.setBackground(ui.round(fill, 3));
            b.addView(f, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.min(done, Math.max(1, of))));
        }
        b.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return b;
    }

    /** "Check a sentence found a mistake that … explains. Open the lesson?" (when it found one lately). */
    private View suggestionCard(Grammar g, GrammarProgress p, Lang explain, long now) {
        String id = p.suggestion(now);
        Grammar.Lesson l = id == null ? null : g.get(id);
        if (l == null) return null;
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(ui.ripple(ui.outline(GrammarViews.orangeSoft(ui), GrammarViews.orangeLine(ui), 16), 16));
        c.setPadding(ui.dp(14), ui.dp(10), ui.dp(2), ui.dp(10));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.Kind.BOOK, GrammarViews.orange(ui)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        c.addView(icon, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        TextView t = ui.text(14, GrammarViews.orangeText(ui), Ui.REGULAR);
        t.setText(Grammar.isolateLatin(getResources().getQuantityString(R.plurals.grammar_suggest, p.suggestCount, p.suggestCount, l.title(explain))));
        Ui.bidi(t);
        t.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        c.addView(t, tp);
        ImageButton hide = ui.iconButton(Icons.Kind.CLOSE, GrammarViews.orangeText(ui), getString(R.string.grammar_suggest_hide));
        hide.setOnClickListener(v -> {
            p.dropSuggestion();
            render();
        });
        c.addView(hide, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        c.setOnClickListener(Ui.once(v -> GrammarViews.open(this, l)));
        return c;
    }

    /** "A1 · Beginner      7 of 18 done" and a green bar. */
    private View levelHeader(String[] part, int done, List<Grammar.Lesson> ls, GrammarProgress p) {
        int of = ls.size();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(4), ui.dp(22), ui.dp(4), ui.dp(10));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = ui.line(13, ui.text, Ui.MEDIUM);
        name.setText(String.join(" / ", part) + " · " + Grammar.levelName(part[part.length - 1], Lang.EN));
        name.setAllCaps(true);
        name.setLetterSpacing(0.06f);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView n = ui.line(13, ui.sub, Ui.REGULAR);
        n.setText(getString(R.string.grammar_level_done, done, of));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.leftMargin = ui.dp(8);
        row.addView(n, np);
        box.addView(row);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6));
        bp.topMargin = ui.dp(10);
        box.addView(bar(done, of, ui.line, GrammarViews.green(ui)), bp);
        String level = String.join(" / ", part);
        GrammarProgress.Certificate cert = p.certificate(level, store.grammarLang(), ls);
        // a level only marked as known (Find my level) earned no stars: no certificate for it
        if (cert != null && cert.stars > 0) {
            LinearLayout done2 = new LinearLayout(this);
            done2.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout badge = new LinearLayout(this);
            badge.setGravity(Gravity.CENTER_VERTICAL);
            badge.setBackground(ui.round(GrammarViews.greenSoft(ui), 14));
            badge.setPadding(ui.dp(10), ui.dp(5), ui.dp(12), ui.dp(5));
            ImageView medal = new ImageView(this);
            medal.setImageDrawable(GrammarBadge.of(GrammarBadge.Kind.MEDAL, GrammarViews.green(ui)));
            medal.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            badge.addView(medal, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
            TextView bt = ui.line(13, GrammarViews.green(ui), Ui.MEDIUM);
            bt.setText(getString(R.string.gx_level_complete, level));
            LinearLayout.LayoutParams btp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btp.leftMargin = ui.dp(6);
            badge.addView(bt, btp);
            done2.addView(badge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View gap = new View(this);
            done2.addView(gap, new LinearLayout.LayoutParams(0, 1, 1));
            TextView cb = ui.pill(getString(R.string.gx_certificate), false);
            cb.setContentDescription(getString(R.string.gx_certificate_desc, level));
            cb.setOnClickListener(Ui.once(v -> certificate(cert)));
            done2.addView(cb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
            box.addView(done2, Page.full(ui.dp(10), 0));
        }
        return box;
    }

    /** The certificate of a finished level, with Share (as text). */
    private void certificate(GrammarProgress.Certificate c) {
        String langName = getString(c.lang == Lang.DE ? R.string.grammar_german : R.string.grammar_english);
        String date = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(new java.util.Date(c.date));
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(ui.dp(20), ui.dp(22), ui.dp(20), ui.dp(8));
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setGravity(Gravity.CENTER_HORIZONTAL);
        frame.setBackground(ui.outline(GrammarViews.greenSoft(ui), GrammarViews.green(ui), 18));
        frame.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        ImageView medal = new ImageView(this);
        medal.setImageDrawable(GrammarBadge.of(GrammarBadge.Kind.MEDAL, GrammarViews.green(ui)));
        medal.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        frame.addView(medal, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        TextView head = ui.text(13, ui.sub, Ui.MEDIUM);
        head.setText(R.string.gx_cert_head);
        head.setAllCaps(true);
        head.setLetterSpacing(0.08f);
        head.setGravity(Gravity.CENTER);
        frame.addView(head, Page.full(ui.dp(10), 0));
        TextView title = ui.text(22, ui.text, Ui.MEDIUM);
        title.setText(getString(R.string.gx_cert_title, langName, c.level));
        title.setGravity(Gravity.CENTER);
        frame.addView(title, Page.full(ui.dp(6), 0));
        TextView facts = ui.text(15, ui.text, Ui.REGULAR);
        facts.setText(getString(R.string.gx_cert_facts, c.lessons, c.stars, c.maxStars));
        facts.setGravity(Gravity.CENTER);
        facts.setLineSpacing(0, 1.3f);
        frame.addView(facts, Page.full(ui.dp(10), 0));
        TextView when = ui.text(13, ui.sub, Ui.REGULAR);
        when.setText(getString(R.string.gx_cert_date, date));
        when.setGravity(Gravity.CENTER);
        frame.addView(when, Page.full(ui.dp(8), 0));
        v.addView(frame, Page.full());
        String share = getString(R.string.gx_cert_share, langName, c.level, c.lessons, c.stars, c.maxStars, date);
        new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                .setView(v)
                .setPositiveButton(R.string.gx_share, (d, w) -> {
                    android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, share);
                    try {
                        startActivity(android.content.Intent.createChooser(send, getString(R.string.gx_share)));
                    } catch (android.content.ActivityNotFoundException e) {
                        android.widget.Toast.makeText(this, share, android.widget.Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.close, null)
                .show();
    }

    /** A lesson on the path: a circle (done ✓, current outlined, others numbered) on the line, and its card. */
    private View pathRow(Grammar.Lesson l, int i, int count, GrammarProgress p, String current, Lang explain, long now) {
        boolean done = p.done(l.id), cur = l.id.equals(current), due = p.due(l.id, now);
        GrammarProgress.State s = p.get(l.id);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout left = new FrameLayout(this);
        left.addView(new PathLine(this, i > 0, i < count - 1), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int green = GrammarViews.green(ui);
        left.addView(node(p.node(l.id, current, now), i + 1, p.stars(l.id)),
                new FrameLayout.LayoutParams(ui.dp(48), ui.dp(48), Gravity.CENTER));
        row.addView(left, new LinearLayout.LayoutParams(ui.dp(48), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(ui.dp(56));
        card.setPadding(ui.dp(14), ui.dp(10), ui.dp(12), ui.dp(10));
        card.setBackground(ui.ripple(cur ? ui.outline(ui.surface, ui.accent, 16) : ui.round(ui.surface, 16), 16));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = ui.text(15, ui.text, cur ? Ui.MEDIUM : Ui.REGULAR);
        GrammarViews.show(title, l.title(explain), explain);
        title.setLineSpacing(0, 1.2f);
        texts.addView(title, Page.full());
        if (cur && s != null && s.inProgress()) {
            TextView sub = ui.line(12, ui.sub, Ui.REGULAR);
            sub.setText(getString(R.string.grammar_in_progress, s.pos, s.cards));
            GrammarViews.direction(sub, explain);
            texts.addView(sub, Page.full(ui.dp(4), 0));
        }
        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        StringBuilder desc = new StringBuilder(l.title(explain)).append(", ").append(l.level);
        if (due) {
            TextView chip = ui.line(11, GrammarViews.orangeText(ui), Ui.MEDIUM);
            chip.setText(R.string.grammar_review_due);
            chip.setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3));
            chip.setBackground(ui.round(GrammarViews.orangeSoft(ui), 10));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.leftMargin = ui.dp(8);
            card.addView(chip, cp);
            desc.append(", ").append(getString(R.string.grammar_review_due));
        }
        if (done) {
            boolean mastered = p.mastered(l.id);
            int stars = mastered ? 3 : p.stars(l.id);
            desc.append(", ").append(getString(R.string.grammar_lesson_done_desc));
            if (mastered) desc.append(", ").append(getString(R.string.gx_mastered));
            if (stars > 0) {
                TextView st = ui.line(12, green, Ui.MEDIUM);
                st.setText(LessonCards.starText(stars));
                st.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sp.leftMargin = ui.dp(8);
                card.addView(st, sp);
                desc.append(", ").append(getString(R.string.grammar_stars_desc, stars));
            }
        } else if (cur) {
            desc.append(", ").append(getString(R.string.grammar_lesson_current_desc));
        }
        card.setContentDescription(desc.toString());
        card.setOnClickListener(Ui.once(v -> {
            hideKeyboard();
            if (due) GrammarViews.openReview(this, l);
            else GrammarViews.open(this, l);
        }));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        cp.leftMargin = ui.dp(14);
        cp.topMargin = ui.dp(5);
        cp.bottomMargin = ui.dp(5);
        row.addView(card, cp);
        return row;
    }

    /** Light green of a lesson read (done, not mastered). */
    private int greenLight() {
        return ui.dark ? 0xFF1F4D33 : 0xFFBBF7D0;
    }

    /**
     * A lesson's circle on the path, with its number inside: grey (not started), outlined in the accent colour
     * (the lesson to continue), light green with a tick badge (done), solid green with a tick badge (mastered),
     * orange with a clock badge (review due). Says its state in words.
     */
    private View node(GrammarProgress.Node state, int number, int stars) {
        FrameLayout box = new FrameLayout(this);
        FrameLayout circle = new FrameLayout(this);
        int green = GrammarViews.green(ui), white = ui.dark ? ui.bg : 0xFFFFFFFF;
        int numColor;
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        switch (state) {
            case MASTERED:
                d.setColor(green);
                numColor = white;
                break;
            case READ:
                d.setColor(greenLight());
                d.setStroke(ui.dp(2), green);
                numColor = ui.dark ? 0xFFBBF7D0 : 0xFF166534;
                break;
            case DUE:
                d.setColor(GrammarViews.orangeSoft(ui));
                d.setStroke(ui.dp(3), GrammarViews.orange(ui));
                numColor = GrammarViews.orange(ui);
                break;
            case CURRENT:
                d.setColor(ui.surface);
                d.setStroke(ui.dp(3), ui.accent);
                numColor = ui.accent;
                break;
            default:
                d.setColor(ui.surface);
                d.setStroke(ui.dp(3), ui.line);
                numColor = ui.sub;
        }
        circle.setBackground(d);
        TextView num = ui.text(15, numColor, Ui.MEDIUM);
        num.setText(String.valueOf(number));
        num.setGravity(Gravity.CENTER);
        num.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        circle.addView(num, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(circle, new FrameLayout.LayoutParams(ui.dp(42), ui.dp(42), Gravity.CENTER));
        if (state == GrammarProgress.Node.READ || state == GrammarProgress.Node.MASTERED || state == GrammarProgress.Node.DUE) {
            ImageView badge = new ImageView(this);
            boolean due = state == GrammarProgress.Node.DUE;
            int color = due ? GrammarViews.orange(ui) : green;
            badge.setImageDrawable(GrammarBadge.badge(due ? GrammarBadge.Kind.CLOCK : GrammarBadge.Kind.TICK, white, color, ui.bg));
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            box.addView(badge, new FrameLayout.LayoutParams(ui.dp(19), ui.dp(19), Gravity.BOTTOM | Gravity.END));
        }
        String desc;
        switch (state) {
            case MASTERED: desc = getString(R.string.gx_node_mastered, number); break;
            case READ: desc = stars > 0 ? getResources().getQuantityString(R.plurals.gx_node_done_stars, stars, number, stars) : getString(R.string.gx_node_done, number); break;
            case DUE: desc = getString(R.string.gx_node_due, number); break;
            case CURRENT: desc = getString(R.string.gx_node_current, number); break;
            default: desc = getString(R.string.gx_node_todo, number);
        }
        box.setContentDescription(desc);
        return box;
    }

    /** The vertical line that joins the circles of the path (from the row above, to the row below). */
    private final class PathLine extends View {
        private final boolean up, down;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        PathLine(android.content.Context c, boolean up, boolean down) {
            super(c);
            this.up = up;
            this.down = down;
            paint.setColor(ui.line);
            paint.setStrokeWidth(ui.dp(3));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float x = getWidth() / 2f, mid = getHeight() / 2f;
            c.drawLine(x, up ? 0 : mid, x, down ? getHeight() : mid, paint);
        }
    }

    /** Practice (mixed, up to a level), Find the mistake, Check a sentence — for the language of the tab. */
    private View exerciseTiles() {
        Lang lang = store.grammarLang();
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, ui.dp(10), 0, ui.dp(2));
        String[] labels = {getString(R.string.practice), getString(R.string.find_mistake), getString(R.string.check_sentence)};
        Icons.Kind[] icons = {Icons.Kind.PEN, Icons.Kind.CHECK, Icons.Kind.TABLE};
        for (int i = 0; i < 3; i++) {
            LinearLayout t = ui.actionTile(icons[i], labels[i]);
            final int k = i;
            t.setOnClickListener(v -> {
                if (k == 0) {
                    String[] levels = new String[Grammar.LEVELS.length];
                    for (int j = 0; j < levels.length; j++) levels[j] = getString(R.string.up_to_level, Grammar.LEVELS[j]) + "  ·  " + Grammar.levelName(Grammar.LEVELS[j], Lang.EN);
                    new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                            .setTitle(R.string.practice_which)
                            .setItems(levels, (d, j) -> startActivity(new android.content.Intent(this, PracticeActivity.class)
                                    .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_PRACTICE)
                                    .putExtra(PracticeActivity.EXTRA_LANG, lang.code)
                                    .putExtra(PracticeActivity.EXTRA_LEVEL, Grammar.LEVELS[j])))
                            .show();
                } else if (k == 1) {
                    startActivity(new android.content.Intent(this, PracticeActivity.class)
                            .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_MISTAKES)
                            .putExtra(PracticeActivity.EXTRA_LANG, lang.code));
                } else {
                    startActivity(new android.content.Intent(this, CheckActivity.class));
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = ui.dp(8);
            row.addView(t, lp);
        }
        return row;
    }

    private void note(String title, String hint) {
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(title);
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
        list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (hint != null) {
            TextView h = ui.text(14, ui.sub, Ui.REGULAR);
            h.setText(hint);
            h.setGravity(Gravity.CENTER);
            h.setLineSpacing(0, 1.25f);
            h.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);
            list.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }
}
