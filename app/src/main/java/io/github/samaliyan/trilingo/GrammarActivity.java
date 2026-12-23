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
 * The Grammar reference: every English and German lesson by level with its state, and a search that finds lessons
 * by topic (in Persian, English or German) or by a word ("fernsehen" → separable verbs). The menu has Find my
 * level, My mistakes and today's grammar review. The course itself (the lessons of the learner's level among the
 * words, the plan for today) is Learn's path ({@link LearnActivity}).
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
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable find = this::render;
    /** The search field is filled in; from then on typing searches. */
    private boolean ready;
    private static final int PAUSE = 250;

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
        TextView title = ui.new Title(21, this);
        title.setText(R.string.hub_reference);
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
        field.setBackground(ui.outline(ui.surface, ui.fieldLine, 24));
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
        Ui.bidi(search);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void afterTextChanged(Editable s) {
                if (!ready) return;
                // the list once the typing pauses; the cross at once, and the levels when the field is empty again
                boolean none = Text.clean(s.toString()).isEmpty();
                clear.setVisibility(none ? View.GONE : View.VISIBLE);
                handler.removeCallbacks(find);
                if (none) render();
                else handler.postDelayed(find, PAUSE);
            }
        });
        search.setOnEditorActionListener((v, id, ev) -> {
            handler.removeCallbacks(find);
            render();
            hideKeyboard();
            return true;
        });
        field.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        clear = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.clear));
        clear.setOnClickListener(v -> search.setText(""));
        field.addView(clear, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int side = ui.sidePadding(720, 16);
        fp.leftMargin = side;
        fp.rightMargin = side;
        fp.topMargin = ui.dp(4);
        root.addView(field, fp);

        // German | English
        tabs = new LinearLayout(this);
        tabs.setPadding(side, ui.dp(12), side, ui.dp(4));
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
                scroll.scrollTo(0, 0);
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i == 1) tp.leftMargin = ui.dp(8);
            tabs.addView(t, tp);
            tab[i] = t;
        }
        root.addView(tabs);

        // the levels stay above the list, the one it stands at marked (in a low window they are its first row)
        levelBar = new FrameLayout(this);
        levelBar.setPadding(side, ui.dp(4), side, ui.dp(4));
        root.addView(levelBar, Page.full());

        scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(side, ui.dp(4), side, ui.dp(24));
        scroll.addView(list);
        // looked at before each picture, whatever moved the list: the mark is never left at another level
        scroll.getViewTreeObserver().addOnPreDrawListener(() -> {
            markLevel();
            return true;
        });
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        // made anew (dark mode, the process ended): what was searched for, and the same place on the page
        String q = saved == null ? getIntent().getStringExtra(EXTRA_QUERY) : saved.getString("query");
        int at = saved == null ? 0 : saved.getInt("scroll", 0);
        if (q != null) search.setText(q);
        ready = true;
        if (Lexicon.grammar() == null) render();       // "Loading…"; with the lessons there, the list is drawn once, below
        Lexicon.load(this, () -> {
            // what the search compares is made now, not at the first letter typed
            Grammar loaded = Lexicon.grammar();
            if (loaded != null) new Thread(loaded::prepareSearch, "grammar-search").start();
        });
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            render();
            if (at > 0) scroll.post(() -> scroll.scrollTo(0, at));
        }));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("query", search.getText().toString());
        out.putInt("scroll", scroll.getScrollY());
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override protected void onRestart() {
        super.onRestart();
        render();                                      // the explanation language may have changed in a lesson
    }

    private void render() {
        if (list == null) return;
        list.removeAllViews();
        levelBar.removeAllViews();
        levelBar.setVisibility(View.GONE);
        levelChips.clear();
        levelHeaders.clear();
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
        List<Grammar.Lesson> found = Lexicon.searchGrammar(q, store.grammarLang());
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
     * All lessons of the language: a suggestion from "Check a sentence", today's grammar review, the exercises,
     * My mistakes, then each level with how much is done and its lessons in order with their states (done with
     * stars, mastered, review due, the next one outlined, the rest).
     */
    private void path(Grammar g, Lang explain) {
        GrammarProgress p = Store.grammarProgress(this);
        long now = System.currentTimeMillis();
        List<Grammar.Lesson> all = g.of(store.grammarLang());
        // the lesson to go on with is outlined on the path; the plan for today (and the streak) is in Learn
        String current = p.continueId(all);
        LinearLayout levels = levelChips();
        boolean fixed = getResources().getConfiguration().screenHeightDp >= 480;
        if (fixed) {
            levelBar.addView(levels, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            levelBar.setVisibility(View.VISIBLE);
        } else list.addView(levels, Page.full(ui.dp(8), 0));
        View sug = suggestionCard(g, p, explain, now);
        if (sug != null) list.addView(sug, Page.full(ui.dp(10), 0));
        List<Grammar.Lesson> both = new ArrayList<>(g.of(Lang.DE));
        both.addAll(g.of(Lang.EN));
        int daily = p.dailyPlan(both, now).size();
        if (daily > 0) list.addView(smallRow(GrammarBadge.of(GrammarBadge.Kind.CLOCK, GrammarViews.orange(ui)),
                getResources().getQuantityString(R.plurals.gx_daily_questions, daily, daily), getString(R.string.gx_daily_note),
                v -> startActivity(new android.content.Intent(this, GrammarReviewActivity.class))), Page.full(ui.dp(10), 0));
        int left = daily > 0 ? 0 : p.dueLessons(both, now).size();          // today's round is done, lessons are left
        if (left > 0) list.addView(smallRow(GrammarBadge.of(GrammarBadge.Kind.CLOCK, GrammarViews.orange(ui)),
                getResources().getQuantityString(R.plurals.gx_daily_left_row, left, left), getString(R.string.gx_daily_note),
                v -> startActivity(new android.content.Intent(this, GrammarReviewActivity.class).putExtra(GrammarReviewActivity.EXTRA_MORE, true))), Page.full(ui.dp(10), 0));
        list.addView(exerciseTiles());
        list.addView(smallRow(Icons.of(Icons.Kind.TABLE, ui.accent), getString(R.string.cheat_title), getString(R.string.cheat_row_note),
                v -> startActivity(new android.content.Intent(this, CheatSheetActivity.class))), Page.full(ui.dp(8), 0));
        int mistakes = p.mistakeCount();
        list.addView(smallRow(Icons.of(Icons.Kind.MISTAKE, ui.danger), getString(R.string.gx_mistakes),
                mistakes == 0 ? getString(R.string.gx_mistakes_none_short)
                        : getResources().getQuantityString(R.plurals.gx_mistakes_n, mistakes, mistakes),
                v -> startActivity(new android.content.Intent(this, MistakesActivity.class))), Page.full(ui.dp(8), 0));
        for (String[] part : PARTS) {
            List<Grammar.Lesson> ls = new ArrayList<>();
            for (Grammar.Lesson l : all) if (Arrays.asList(part).contains(l.level)) ls.add(l);
            if (ls.isEmpty()) continue;
            int done = 0;
            for (Grammar.Lesson l : ls) if (p.done(l.id)) done++;
            View header = levelHeader(part, done, ls, p);
            list.addView(header);
            TextView chip = levels.findViewWithTag(part[0]);
            if (fixed) {
                levelChips.add(chip);
                levelHeaders.add(header);
            }
            chip.setOnClickListener(v -> {
                hideKeyboard();
                scroll.smoothScrollTo(0, header.getTop());
                header.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
            });
            for (int i = 0; i < ls.size(); i++) list.addView(pathRow(ls.get(i), i, ls.size(), p, current, explain, now));
        }
        markedLevel = -1;                               // marked once the list is laid out
    }

    /** The chips above the list, the header each goes to, and the one marked. */
    private FrameLayout levelBar;
    private final List<TextView> levelChips = new ArrayList<>();
    private final List<View> levelHeaders = new ArrayList<>();
    private int markedLevel = -1;

    /** Marks the level the list stands at: the last one whose header has reached the top (the first one before that). */
    private void markLevel() {
        if (levelChips.isEmpty()) return;
        int at = 0;
        if (scroll.getScrollY() > 0) for (int i = 1; i < levelHeaders.size(); i++) if (levelHeaders.get(i).getTop() > 0
                && levelHeaders.get(i).getTop() <= scroll.getScrollY() + ui.dp(48)) at = i;
        if (at == markedLevel) return;
        markedLevel = at;
        for (int i = 0; i < levelChips.size(); i++) {
            boolean on = i == at;
            TextView t = levelChips.get(i);
            t.setTextColor(on ? ui.accent : ui.text);
            t.setBackground(ui.ripple(on ? ui.outline(ui.accentSoft, ui.accent, 14) : ui.outline(ui.surface, ui.line, 14), 14));
            t.setSelected(on);
        }
    }

    /** A1 · A2 · B1 · B2 / C1: a tap goes to that level's lessons (B1 was about eighty rows down). */
    private LinearLayout levelChips() {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < PARTS.length; i++) {
            String name = String.join(" / ", PARTS[i]);
            TextView t = ui.text(14, ui.text, Ui.MEDIUM);
            t.setText(name);
            t.setTag(PARTS[i][0]);
            t.setContentDescription(getString(R.string.level_jump_desc, name));
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(48));
            t.setPadding(ui.dp(4), 0, ui.dp(4), 0);
            t.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 14), 14));
            t.setClickable(true);
            t.setFocusable(true);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, i == PARTS.length - 1 ? 1.4f : 1);
            if (i > 0) p.leftMargin = ui.dp(8);
            row.addView(t, p);
        }
        return row;
    }

    /** The menu of the top bar: Find my level, today's grammar review (My mistakes is a row of the page). */
    private void menu() {
        String[] items = {getString(R.string.gx_find_level), getString(R.string.gx_daily_title)};
        new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                .setItems(items, (d, w) -> {
                    Class<?> c = w == 0 ? PlacementActivity.class : GrammarReviewActivity.class;
                    android.content.Intent it = new android.content.Intent(this, c);
                    if (w == 0) it.putExtra(PlacementActivity.EXTRA_LANG, store.grammarLang().code);
                    startActivity(it);
                }).show();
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
        TextView t = ui.text(15, ui.text, Ui.MEDIUM), n = ui.text(13, ui.sub, Ui.REGULAR);
        t.setText(title);
        n.setText(note);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        if (getResources().getConfiguration().fontScale > 1.2f) {
            // large text: the note under the title, both whole (side by side they were cut)
            LinearLayout both = new LinearLayout(this);
            both.setOrientation(LinearLayout.VERTICAL);
            both.addView(t, Page.full());
            both.addView(n, Page.full(ui.dp(2), 0));
            r.addView(both, tp);
        } else {
            r.addView(t, tp);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.leftMargin = ui.dp(8);
            r.addView(n, np);
        }
        r.setContentDescription(title + ", " + note);
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(click));
        return r;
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
        c.addView(hide, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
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
        TextView name = ui.lines(2, 13, ui.text, Ui.MEDIUM);
        Ui.heading(name);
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
            // earned before lessons were added to the level: how many of them wait
            int left = ls.size() - done;
            bt.setText(left <= 0 ? getString(R.string.gx_level_complete, level)
                    : getResources().getQuantityString(R.plurals.gx_level_new, left, left));
            LinearLayout.LayoutParams btp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btp.leftMargin = ui.dp(6);
            badge.addView(bt, btp);
            done2.addView(badge, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View gap = new View(this);
            done2.addView(gap, new LinearLayout.LayoutParams(0, 1, 1));
            TextView cb = ui.pill(getString(R.string.gx_certificate), false);
            cb.setContentDescription(getString(R.string.gx_certificate_desc, level));
            cb.setOnClickListener(Ui.once(v -> certificate(cert)));
            done2.addView(cb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        facts.setText(c.known == 0 ? getString(R.string.gx_cert_facts, c.lessons, c.stars, c.maxStars)
                : getResources().getQuantityString(R.plurals.gx_cert_known, c.known, c.known, c.lessons - c.known, c.lessons, c.stars, c.maxStars));
        facts.setGravity(Gravity.CENTER);
        facts.setLineSpacing(0, 1.3f);
        frame.addView(facts, Page.full(ui.dp(10), 0));
        TextView when = ui.text(13, ui.sub, Ui.REGULAR);
        when.setText(getString(R.string.gx_cert_date, date));
        when.setGravity(Gravity.CENTER);
        frame.addView(when, Page.full(ui.dp(8), 0));
        v.addView(frame, Page.full());
        String share = c.known == 0 ? getString(R.string.gx_cert_share, langName, c.level, c.lessons, c.stars, c.maxStars, date)
                : getString(R.string.gx_cert_share_known, langName, c.level, c.lessons - c.known, c.known, date);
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
        left.addView(node(p.node(l.id, current, now), i + 1),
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
            TextView sub = ui.lines(2, 12, ui.sub, Ui.REGULAR);
            sub.setText(getString(R.string.grammar_in_progress, s.pos, s.cards));
            GrammarViews.direction(sub, explain);
            texts.addView(sub, Page.full(ui.dp(4), 0));
        }
        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        StringBuilder desc = new StringBuilder(nodeText(p.node(l.id, current, now), i + 1, p.stars(l.id))).append(": ").append(l.title(explain)).append(", ").append(l.level);
        if (due) {
            TextView chip = ui.line(11, GrammarViews.orangeText(ui), Ui.MEDIUM);
            chip.setText(R.string.grammar_review_due);
            chip.setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3));
            chip.setBackground(ui.round(GrammarViews.orangeSoft(ui), 10));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.leftMargin = ui.dp(8);
            card.addView(chip, cp);
        }
        if (done) {
            boolean mastered = p.mastered(l.id);
            int stars = mastered ? 3 : p.stars(l.id);
            if (stars > 0) {
                TextView st = ui.line(12, green, Ui.MEDIUM);
                st.setText(LessonCards.starText(stars));
                st.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sp.leftMargin = ui.dp(8);
                card.addView(st, sp);
            }
        } else if (cur && s != null && s.inProgress()) desc.append(", ").append(getString(R.string.grammar_in_progress, s.pos, s.cards));
        // the circle and the card are one thing to tap, and one stop for TalkBack
        card.setDuplicateParentStateEnabled(true);
        left.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setContentDescription(Ui.marked(desc.toString()));
        row.setOnClickListener(Ui.once(v -> {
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
     * orange with a clock badge (review due).
     */
    private View node(GrammarProgress.Node state, int number) {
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
        return box;
    }

    /** "Lesson 3, done, 2 stars": what the circle shows, in words (the row says it, with the title). */
    private String nodeText(GrammarProgress.Node state, int number, int stars) {
        switch (state) {
            case MASTERED: return getString(R.string.gx_node_mastered, number);
            case READ: return stars > 0 ? getResources().getQuantityString(R.plurals.gx_node_done_stars, stars, number, stars) : getString(R.string.gx_node_done, number);
            case DUE: return getString(R.string.gx_node_due, number);
            case CURRENT: return getString(R.string.gx_node_current, number);
            default: return getString(R.string.gx_node_todo, number);
        }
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

    /** Grammar drills (mixed, up to a level), Find the mistake, Check a sentence — for the language of the tab. */
    private View exerciseTiles() {
        Lang lang = store.grammarLang();
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, ui.dp(10), 0, ui.dp(2));
        String[] labels = {getString(R.string.hub_drills), getString(R.string.find_mistake), getString(R.string.check_sentence)};
        Icons.Kind[] icons = {Icons.Kind.PEN, Icons.Kind.CHECK, Icons.Kind.PROOF};
        for (int i = 0; i < 3; i++) {
            LinearLayout t = ui.actionTile(icons[i], labels[i]);
            final int k = i;
            // once: a quick double tap opened two screens
            t.setOnClickListener(Ui.once(v -> {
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
                            .putExtra(PracticeActivity.EXTRA_LANG, lang.code)
                            .putExtra(PracticeActivity.EXTRA_LEVEL, store.myLevel(lang)));
                } else {
                    // in the tab's language, as the tiles say
                    startActivity(new android.content.Intent(this, CheckActivity.class).putExtra(CheckActivity.EXTRA_LANG, lang.code));
                }
            }));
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
