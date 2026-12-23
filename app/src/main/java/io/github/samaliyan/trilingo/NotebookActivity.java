package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Saved words: folders, the words in them, review a folder, export for Anki. */
public final class NotebookActivity extends Activity {
    private static final int EXPORT = 61;
    private static final int IMPORT = 62;

    private Ui ui;
    private Notebook nb;
    private Page page;
    /** null = all words, "" = words without a folder, else a folder name. */
    private String folder;
    /** Only the hard words of the folder ({@link Notebook#hard}). */
    private boolean hard;
    private Store store;
    private EditText search;
    private LinearLayout body;
    /**
     * Words selected ("Select" or a long press starts it): a tap then selects or not, and the bar at the bottom moves
     * or removes them all at once. Their keys ({@link Notebook.Card#key}): a search or another folder keeps them.
     */
    private final java.util.Set<String> selected = new java.util.LinkedHashSet<>();
    private boolean selecting;
    /** The words listed now, with those behind "Show more" (what Select all takes). */
    private List<Notebook.Card> listed = new ArrayList<>();

    /** Answers and saved words change what the Word card widget shows. */
    @Override protected void onPause() {
        super.onPause();
        WidgetProvider.updateAll(this);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        nb = Store.notebook(this);
        if (saved != null && saved.containsKey("folder")) folder = saved.getString("folder");
        if (saved != null) hard = saved.getBoolean("hard");
        if (saved != null && saved.getStringArrayList("selected") != null) selected.addAll(saved.getStringArrayList("selected"));
        if (saved != null) {
            selecting = saved.getBoolean("selecting") || !selected.isEmpty();
            shown = Math.max(PAGE, saved.getInt("shown", PAGE));
            firstRows = Math.max(FIRST, saved.getInt("rowsSeen"));     // the page is scrolled back to them at once
        }
        if (saved != null && saved.getInt("importProblem") != 0) {
            int problem = saved.getInt("importProblem");
            showProblem(problem);
        }
        if (saved != null && saved.getString("importUri") != null) {
            // the preview was open (or being read) when the screen turned: read the file again and show it
            importUri = android.net.Uri.parse(saved.getString("importUri"));
            importSwap = saved.getBoolean("importSwap");
            importLang = Lang.of(saved.getString("importLang"));
            importFolder = saved.getString("importFolder", "");
        }
        store = new Store(this);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.saved_words));
        ImageButton sort = ui.iconButton(Icons.Kind.SORT, ui.text, getString(R.string.sort));
        sort.setOnClickListener(v -> chooseSort());
        page.action(sort);
        ImageButton export = ui.iconButton(Icons.Kind.SHARE, ui.text, getString(R.string.import_export));
        export.setOnClickListener(v -> exportMenu());
        page.action(export);

        // search: stays while the list below is rebuilt
        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ui.outline(ui.surface, ui.fieldLine, 22));
        field.setPadding(ui.dp(14), 0, ui.dp(2), 0);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.Kind.SEARCH, ui.sub));
        field.addView(icon, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        search = new EditText(this);
        search.setId(R.id.notebook_search);
        search.setBackground(null);
        search.setMinHeight(ui.dp(48));
        search.setHint(R.string.search_saved);
        search.setHintTextColor(ui.sub);
        search.setTextColor(ui.text);
        ui.textSize(search, 16);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(ui.dp(10), ui.dp(10), ui.dp(6), ui.dp(10));
        Ui.bidi(search);
        field.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton clear = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.clear));
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> search.setText(""));
        field.addView(clear, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                clear.setVisibility(e.length() == 0 ? View.GONE : View.VISIBLE);
                // a list of thousands is filtered and its rows rebuilt: once typing pauses, not on every key
                // (an emptied field shows the whole list at once, worked out afresh: an import empties it after
                // changing the folder and the words)
                typing.removeCallbacks(searchRender);
                if (e.length() == 0) render(false);
                else typing.postDelayed(searchRender, SEARCH_DELAY_MS);
            }
        });
        search.setOnEditorActionListener((v, id, ev) -> {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
            return true;
        });
        page.content.addView(field, Page.full(0, ui.dp(6)));
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        page.content.addView(body, Page.full());
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(ui.round(ui.surface, 18));
        page.content.addView(list, Page.full(ui.dp(4), 0));
        under = new android.widget.FrameLayout(this);
        page.content.addView(under, Page.full());

        page.content.setPadding(page.content.getPaddingLeft(), page.content.getPaddingTop(),
                page.content.getPaddingRight(), ui.dp(72));      // room for the bar under the last row
        undoBar = new UndoBar(this, ui);
        // the screen turned while Undo was offered: offered on, for the rest of its time (some seconds at least)
        Object kept = getLastNonConfigurationInstance();
        if (kept instanceof Undoable) showUndo((Undoable) kept, Math.max(4000, ((Undoable) kept).left));
    }

    // ------------------------------------------------------------------ undo bar

    private UndoBar undoBar;

    /** Words just removed, or just imported, while Undo is offered: kept when the screen turns or changes its theme. */
    private static final class Undoable {
        final String text;
        final List<Notebook.Removed> removed;
        /** The import to take back; null: words were removed. */
        WordImport.Done imported;
        long left;

        Undoable(String text, List<Notebook.Removed> removed) {
            this.text = text;
            this.removed = removed;
        }
    }

    private Undoable undoable;

    /** "3 words removed · Undo"; {@code ms}: for how long (0: as usual). */
    private void showUndo(Undoable u, long ms) {
        undoable = u;
        Runnable undo = () -> {
            undoable = null;
            if (isFinishing() || isDestroyed()) return;
            if (u.imported != null) {
                WordImport.undo(nb, u.imported, System.currentTimeMillis());
                Toast.makeText(this, R.string.import_undone, Toast.LENGTH_SHORT).show();
            } else nb.undoRemoveAll(u.removed);
            render();
        };
        if (ms > 0) undoBar.show(u.text, undo, ms);
        else undoBar.show(u.text, undo);
    }

    @Override public Object onRetainNonConfigurationInstance() {
        if (undoable == null || undoBar.left() == 0) return null;
        undoable.left = undoBar.left();
        return undoable;
    }

    @Override public void onBackPressed() {
        if (selecting) {                               // Back ends the selection first
            endSelection();
            render();
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (undoBar != null) undoBar.hide();
        Sheet.closeAll(this);
        typing.removeCallbacksAndMessages(null);
        importGen++;                                   // a read still running finds no screen to show
        if (importDialog != null) importDialog.dismiss();
        if (importSub != null) importSub.dismiss();
        super.onDestroy();
    }

    private void chooseSort() {
        String[] names = {getString(R.string.sort_newest), getString(R.string.sort_oldest), getString(R.string.sort_az),
                getString(R.string.sort_level), getString(R.string.sort_hardest), getString(R.string.sort_due)};
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.sort)
                .setSingleChoiceItems(names, store.notebookSort(), (d, i) -> {
                    d.dismiss();
                    store.setNotebookSort(i);
                    render();
                    page.scroll.scrollTo(0, 0);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (folder != null) out.putString("folder", folder);
        out.putBoolean("hard", hard);
        if (!selected.isEmpty()) out.putStringArrayList("selected", new ArrayList<>(selected));
        out.putBoolean("selecting", selecting);
        out.putInt("shown", shown);
        out.putInt("rowsSeen", rowsSeen());
        if (importProblem != 0) out.putInt("importProblem", importProblem);
        if (importUri != null) {
            out.putString("importUri", importUri.toString());
            out.putBoolean("importSwap", importSwap);
            if (importLang != null) out.putString("importLang", importLang.code);
            out.putString("importFolder", importFolder);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!ui.isCurrent(this)) {                 // the look was changed in Settings meanwhile
            recreate();
            return;
        }
        render();
        if (importUri != null && importDialog == null && !importReading) readImport();
    }

    /** How long typing must pause before the list is searched again. */
    private static final long SEARCH_DELAY_MS = 250;
    private final android.os.Handler typing = new android.os.Handler(android.os.Looper.getMainLooper());
    /** The list again for the search text, from what the last full render worked out. */
    private final Runnable searchRender = () -> {
        if (isFinishing() || isDestroyed()) return;
        render(true);
    };

    // What the last full render worked out that a new search text does not change: the folder counts, the
    // words of the folder (before the search) and the words' levels. Only a search reuses them; anything
    // else (a word removed or moved, another folder, the sort, coming back to the screen) works them out again.
    private java.util.Map<String, Integer> counts;
    private int hardCount;
    private List<Notebook.Card> folderWords;
    private final java.util.Map<Notebook.Card, String> levels = new java.util.IdentityHashMap<>();

    private void render() {
        render(false);
    }

    /** The word's level ({@link Lexicon#level}), looked up once per word between full renders. */
    private String level(Notebook.Card w) {
        if (levels.containsKey(w)) return levels.get(w);
        String l = Lexicon.level(w.word, w.lang);
        // none while the word lists still load: asked again next time; none once they are there: none
        if (l != null || Lexicon.levels(w.lang) != null) levels.put(w, l);
        return l;
    }

    /** @param searchOnly only the search text changed: the counts and the folder's words of the last render stay */
    private void render(boolean searchOnly) {
        typing.removeCallbacks(searchRender);         // this render reads the search text as it is now
        typing.removeCallbacks(moreRows);
        LinearLayout c = body;
        c.removeAllViews();
        under.removeAllViews();
        if (folder != null && !folder.isEmpty() && !nb.folders().contains(folder)) folder = null;
        if (!searchOnly || counts == null || folderWords == null) {
            counts = nb.countsByFolder();
            hardCount = nb.hardWords(folder).size();
            if (hardCount == 0) hard = false;     // a folder without hard words: its words, not an empty list
            folderWords = hard ? nb.hardWords(folder) : nb.saved(folder);
            levels.clear();
        }
        int all = 0;
        for (int n : counts.values()) all += n;
        Integer none = counts.get("");
        int noFolder = none == null ? 0 : none;

        // folders
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, 0, 0, ui.dp(4));
        View chosen = null;                           // the chip of the folder shown: kept in sight
        // first, so it is in sight however many folders there are
        TextView add = chip(getString(R.string.new_folder), false, v -> newFolder(), null);
        add.setContentDescription(getString(R.string.new_folder));
        row.addView(add);
        TextView allChip = chip(getString(R.string.all_words, all), folder == null, v -> select(null), null);
        row.addView(allChip);
        if (folder == null) chosen = allChip;
        if (noFolder > 0 && !nb.folders().isEmpty())
            row.addView(chip(getString(R.string.no_folder_n, noFolder), "".equals(folder), v -> select(""), null));
        // the hard words of the folder chosen: a filter on top of the folder, not a folder of its own
        if (hardCount > 0) {
            TextView h = chip(getString(R.string.hard_words_n, hardCount), hard, v -> {
                hard = !hard;
                render();
            }, null);
            row.addView(h, 2);
        }
        for (String f : nb.folders()) {
            TextView t = chip(f + "  " + count(f), f.equals(folder), v -> select(f), v -> {
                folderMenu(f);
                return true;
            });
            row.addView(t);
            if (f.equals(folder)) chosen = t;
        }
        hs.addView(row);
        c.addView(hs);
        keepInSight(hs, chosen);

        String query = search.getText().toString();
        boolean searching = !Text.clean(query).isEmpty();
        if (folder != null && !folder.isEmpty() && !searching) c.addView(folderLine(folder));
        if (!selected.isEmpty()) {                   // a word taken off the saved words elsewhere is not selected any more
            java.util.Set<String> there = new java.util.HashSet<>();
            for (Notebook.Card w : nb.saved(null)) there.add(w.key());
            selected.retainAll(there);
        }

        List<Notebook.Card> words = new ArrayList<>(folderWords);   // a copy: the sort below works in place
        everywhere = false;
        if (searching && all > 0) {
            words = Notebook.filter(words, query);
            // nothing in the folder shown: the word may be in another one, "not found" would be wrong
            if (words.isEmpty() && (folder != null || hard)) {
                words = Notebook.filter(nb.saved(null), query);
                everywhere = !words.isEmpty();
            }
            if (words.isEmpty()) {
                nothingListed();
                TextView t = ui.text(15, ui.sub, Ui.REGULAR);
                t.setText(getString(R.string.search_none, Text.clean(query)));
                t.setGravity(Gravity.CENTER);
                t.setPadding(ui.dp(16), ui.dp(32), ui.dp(16), 0);
                c.addView(t, Page.full());
                return;
            }
        }
        // the hard words stay hardest first: that is the point of the filter
        if (!hard || everywhere) Notebook.sort(words, store.notebookSort(), this::level);
        if (words.isEmpty()) {
            if (all == 0) endSelection();
            nothingListed();
            TextView t = ui.text(16, ui.text, Ui.MEDIUM);
            // a folder with nothing in it while other words are saved: how words get into it
            boolean emptyFolder = all > 0 && folder != null;
            t.setText(!emptyFolder ? getString(R.string.saved_empty)
                    : folder.isEmpty() ? getString(R.string.no_folder_empty) : getString(R.string.folder_empty, folder));
            t.setGravity(Gravity.CENTER);
            t.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
            c.addView(t, Page.full());
            TextView h = ui.text(14, ui.sub, Ui.REGULAR);
            h.setText(emptyFolder ? R.string.folder_empty_hint : R.string.saved_empty_hint);
            h.setGravity(Gravity.CENTER);
            h.setLineSpacing(0, 1.25f);
            h.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);
            c.addView(h, Page.full());
            if (all == 0) {
                TextView go = ui.pill(getString(R.string.drill_none_open), true);
                go.setOnClickListener(Ui.once(v -> {
                    TabBar.open(this, TabBar.TRANSLATE);
                    finish();
                }));
                go.setMinHeight(ui.dp(52));
                c.addView(go, Page.full(ui.dp(24), 0));
            }
            return;
        }
        if (!searching) {
            // as many as Review will show: the cards due now, or — none due — the folder's cards anyway.
            // One pass: the first cards by due time, those due by now counted (not on every search keystroke).
            List<Notebook.Card> first = hard ? nb.hardDue(folder, Long.MAX_VALUE, ReviewActivity.SESSION)
                    : nb.due(folder, null, Long.MAX_VALUE, ReviewActivity.SESSION);
            long now = System.currentTimeMillis();
            int due = 0;
            for (Notebook.Card card : first) if (card.due <= now) due++;
            final boolean anyway = due == 0;
            int toReview = anyway ? first.size() : due;
            TextView review = ui.pill(getResources().getQuantityString(R.plurals.review_these, toReview, toReview), true);
            review.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ReviewActivity.class)
                    .putExtra(ReviewActivity.EXTRA_FOLDER, folder == null ? ReviewActivity.ALL_SAVED : folder)
                    .putExtra(ReviewActivity.EXTRA_ANYWAY, anyway)
                    .putExtra(ReviewActivity.EXTRA_HARD, hard))));
            if (toReview > 0) c.addView(review, Page.full());
        } else if (everywhere) {
            TextView where = ui.text(14, ui.text, Ui.REGULAR);
            where.setText(folder == null || folder.isEmpty() ? getString(R.string.search_elsewhere_here)
                    : getString(R.string.search_elsewhere, folder));
            where.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
            c.addView(where, Page.full());
        }
        c.addView(listLine(searching, words.size()), Page.full(ui.dp(4), 0));

        listed = words;
        listedKeys.clear();
        for (Notebook.Card w : listed) listedKeys.add(w.key());
        selectionBar();
        list.setVisibility(View.VISIBLE);
        nextRow = 0;
        // the rows no longer wanted go first; those that stay are not made again (so a small change is one row)
        java.util.Set<View> wanted = new java.util.HashSet<>();
        for (int i = 0; i < Math.min(words.size(), shown); i++) {
            Row r = rows.get(words.get(i).key());
            if (r != null) wanted.add(r.view);
        }
        for (int i = list.getChildCount() - 1; i >= 0; i--) if (!wanted.contains(list.getChildAt(i))) list.removeViewAt(i);
        if (rows.size() > shown + PAGE) rows.values().removeIf(r -> !wanted.contains(r.view));
        addRows(firstRows);
        firstRows = FIRST;
    }

    /** "12 words found" (a search) or "12 words", and "Select" while nothing is being selected. */
    private View listLine(boolean searching, int n) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = ui.lines(2, 13, ui.sub, Ui.MEDIUM);
        t.setText(getResources().getQuantityString(searching ? R.plurals.found_n : R.plurals.words_n, n, n));
        t.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setMinimumHeight(ui.dp(48));
        if (selecting) return row;
        TextView select = ui.text(14, ui.accent, Ui.MEDIUM);
        select.setText(R.string.select_word);
        select.setContentDescription(getString(R.string.select_words_desc));
        select.setGravity(Gravity.CENTER);
        select.setMinHeight(ui.dp(48));
        select.setMinWidth(ui.dp(56));
        select.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        select.setBackground(ui.ripple(null, 12));
        select.setOnClickListener(v -> {
            selecting = true;
            render(true);
        });
        row.addView(select);
        return row;
    }

    /** No word on the list: what was selected before stays (the bar says that it is not in view). */
    private void nothingListed() {
        listed = new ArrayList<>();
        listedKeys.clear();
        list.removeAllViews();
        list.setVisibility(View.GONE);
        selectionBar();
    }

    // ------------------------------------------------------------------ the rows

    /** The list's rows, one below the other, and what stands under them ("Show more"). */
    private LinearLayout list;
    private android.widget.FrameLayout under;
    /** New rows made at once, and then in each small step until the page of {@link #PAGE} is full. */
    private static final int FIRST = 50, STEP = 12;
    private int firstRows = FIRST;
    private int nextRow;
    private final java.util.Set<String> listedKeys = new java.util.HashSet<>();

    /** The row made for a word, and all that it shows: used again as long as both are the same. */
    private static final class Row {
        final Notebook.Card card;
        final String shows;
        final View view;

        Row(Notebook.Card card, String shows, View view) {
            this.card = card;
            this.shows = shows;
            this.view = view;
        }
    }

    private final java.util.Map<String, Row> rows = new java.util.HashMap<>();
    private final Runnable moreRows = () -> {
        if (!isFinishing() && !isDestroyed()) addRows(STEP);
    };

    /**
     * Puts the rows of the words listed in their places from {@link #nextRow} on, at most {@code fresh} of them newly
     * made (a row is a dozen views: hundreds at once stop a small phone for a moment); the rest follows in steps.
     */
    private void addRows(int fresh) {
        int upTo = Math.min(listed.size(), shown);
        long now = System.currentTimeMillis();
        for (; nextRow < upTo; nextRow++) {
            Notebook.Card w = listed.get(nextRow);
            String shows = shows(w, now);
            Row r = rows.get(w.key());
            if (r == null || r.card != w || !r.shows.equals(shows)) {
                if (fresh-- <= 0) {
                    typing.post(moreRows);
                    return;
                }
                if (r != null) list.removeView(r.view);
                r = new Row(w, shows, wordRow(w));
                rows.put(w.key(), r);
            } else if (r.view.isSelected() != selected.contains(w.key())) paint(r.view, w);
            if (list.getChildAt(nextRow) == r.view) continue;
            if (r.view.getParent() != null) list.removeView(r.view);
            list.addView(r.view, nextRow);
        }
        if (upTo == listed.size()) return;
        TextView m = ui.pill(getString(R.string.show_more_words, Math.min(PAGE, listed.size() - upTo)), false);
        m.setOnClickListener(v -> {
            shown += PAGE;
            under.removeAllViews();
            addRows(STEP);
        });
        android.widget.FrameLayout.LayoutParams mp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = ui.dp(12);
        under.removeAllViews();
        under.addView(m, mp);
    }

    /** How many rows reach from the top to the end of what is on the screen. */
    private int rowsSeen() {
        int end = page.scroll.getScrollY() + page.scroll.getHeight() - list.getTop(), n = list.getChildCount();
        int i = 0;
        while (i < n && list.getChildAt(i).getTop() < end) i++;
        return i;
    }

    /** All that a word's row shows, but whether it is selected. */
    private String shows(Notebook.Card w, long now) {
        return named(w).toString() + '\n' + Speech.canSpeak(w.lang) + '\n' + w.back + '\n' + details(w) + '\n' + Notebook.hard(w) + '\n' + status(w, now);
    }

    /** "German · B1 · Class": the folder only where words of several folders stand together. */
    private String details(Notebook.Card w) {
        String level = level(w);
        return w.lang.label + (level == null ? "" : " · " + level)
                + ((folder == null || everywhere) && !w.folder.isEmpty() ? " · " + w.folder : "");
    }

    private void endSelection() {
        selecting = false;
        selected.clear();
    }

    /** The words listed come from all folders: the search found none in the folder shown. */
    private boolean everywhere;

    /** The row of chips as far as it was moved, further only as needed to have {@code chip} in sight; before it is drawn. */
    private void keepInSight(HorizontalScrollView hs, View chip) {
        hs.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                hs.getViewTreeObserver().removeOnPreDrawListener(this);
                int x = chipsAt, w = hs.getWidth(), gap = ui.dp(24);
                if (chip != null && w > 0) {
                    if (chip.getRight() + gap > x + w) x = chip.getRight() + gap - w;
                    if (chip.getLeft() - gap < x) x = Math.max(0, chip.getLeft() - gap);
                }
                hs.scrollTo(x, 0);
                chipsAt = hs.getScrollX();
                hs.setOnScrollChangeListener((v, l, t, ol, ot) -> chipsAt = l);
                return true;
            }
        });
    }

    private int chipsAt;

    /** Under the chips: the folder shown by name, and a button to rename or delete it (as a long press on its chip). */
    private View folderLine(String f) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = ui.lines(2, 16, ui.text, Ui.BOLD);
        name.setText(f);
        Ui.heading(name);
        Ui.bidi(name);
        name.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton more = ui.iconButton(Icons.Kind.MORE, ui.sub, getString(R.string.folder_options));
        more.setOnClickListener(v -> folderMenu(f));
        row.addView(more, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        return row;
    }

    /** The article of a saved German noun with one gender ("der" for Tisch), or null: also when it is saved with it. */
    private static String article(Notebook.Card w) {
        return w.lang == Lang.DE ? ReviewModes.articleOf(w.word, Lexicon.nouns()) : null;
    }

    /** The word as the list shows it: a German noun with its article, in the article's colour. */
    private CharSequence named(Notebook.Card w) {
        String art = article(w), whole = art == null ? w.word : art + " " + w.word;
        if (art == null && w.lang == Lang.DE && w.word.matches("(der|die|das) \\p{Lu}\\S*")) art = w.word.substring(0, 3);
        if (art == null) return whole;
        android.text.SpannableString b = new android.text.SpannableString(whole);
        // (the die of a plural is not feminine: in grey, as on the Translate page)
        boolean plural = whole.equals(w.word) && ReviewModes.plural(w.word.substring(4), Lexicon.nouns());
        b.setSpan(new android.text.style.ForegroundColorSpan(plural ? ui.sub : MainActivity.articleColor(art, ui.dark)), 0, 3, 0);
        return b;
    }

    /** Rows in the list at first; "Show more" adds another page. */
    private static final int PAGE = 300;
    private int shown = PAGE;

    /** The saved words of a folder, from the counts of the last full render ({@link Notebook#count}). */
    private int count(String f) {
        Integer n = counts.get(f);
        return n == null ? 0 : n;
    }

    private void select(String f) {
        folder = f;
        shown = PAGE;
        render();
    }

    private TextView chip(String label, boolean on, View.OnClickListener click, View.OnLongClickListener longClick) {
        TextView t = ui.text(14, on ? ui.onAccent : ui.text, Ui.MEDIUM);
        // "Class  12": the count in a lighter colour, so the name reads first
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s+(\\d+)$").matcher(label);
        if (m.find()) {
            android.text.SpannableString sp = new android.text.SpannableString(label);
            sp.setSpan(new android.text.style.ForegroundColorSpan(on ? ui.onAccent : ui.sub), m.start(1), m.end(1), 0);
            sp.setSpan(new android.text.style.RelativeSizeSpan(0.9f), m.start(1), m.end(1), 0);
            t.setText(sp);
        } else t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(48));                     // a finger-sized target around the 38dp chip
        t.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        t.setBackground(ui.touchInset(ui.ripple(on ? ui.round(ui.accent, 19) : ui.outline(ui.surface, ui.line, 19), 19), 0, 5));
        t.setSelected(on);
        t.setOnClickListener(click);
        if (longClick != null) t.setOnLongClickListener(longClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = ui.dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    /**
     * A saved word: the word alone on its line (it wraps with a large font), its meaning, and small under them where it
     * stands in review, its language, level and folder; the speaker beside them.
     */
    private View wordRow(Notebook.Card w) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(60));
        boolean speaks = Speech.canSpeak(w.lang), hardWord = Notebook.hard(w);
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(speaks ? 8 : 18), ui.dp(12));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView word = ui.text(17, ui.text, Ui.MEDIUM);
        word.setText(named(w));
        Ui.bidi(word);
        texts.addView(word, Page.full());
        TextView back = ui.lines(2, 14, ui.sub, Ui.REGULAR);
        String meaning = w.back.isEmpty() ? getString(R.string.no_meaning_yet) : w.back;
        back.setText(meaning);
        Ui.bidi(back);
        texts.addView(back, Page.full(ui.dp(4), 0));
        LinearLayout last = new LinearLayout(this);
        last.setGravity(Gravity.CENTER_VERTICAL);
        if (hardWord) {
            TextView badge = ui.line(11, ui.danger, Ui.MEDIUM);
            badge.setText(R.string.hard_badge);
            badge.setPadding(ui.dp(6), ui.dp(1), ui.dp(6), ui.dp(1));
            badge.setBackground(ui.outline(ui.surface, ui.danger, 8));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.rightMargin = ui.dp(6);
            last.addView(badge, bp);
        }
        // where the word stands in review (new, due now, back in 5 days, learned), then language, level and folder
        String status = status(w, System.currentTimeMillis()), details = details(w);
        TextView st = ui.text(12, ui.sub, Ui.MEDIUM);
        android.text.SpannableString line = new android.text.SpannableString(status + " · " + details);
        line.setSpan(new android.text.style.ForegroundColorSpan(statusColor(w)), 0, status.length(), 0);
        st.setText(line);
        last.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        texts.addView(last, Page.full(ui.dp(4), 0));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (speaks) {
            LinearLayout.LayoutParams sp = ui.speakParams();
            sp.leftMargin = ui.dp(4);
            row.addView(ui.speakButton(w.word, w.lang), sp);
        }
        row.setTag(R.id.row_desc, android.text.TextUtils.concat(Ui.in(w.lang, named(w)), ". ", Ui.marked(meaning),
                hardWord ? ". " + getString(R.string.hard_badge) : "", ". " + status + ". " + details));
        row.setOnClickListener(v -> {
            if (selecting) toggle(w, v);
            else wordSheet(w);
        });
        row.setOnLongClickListener(v -> {
            Feel.tick(v);
            toggle(w, v);
            return true;
        });
        paint(row, w);
        // a screen reader names the long press: "Select", or "Unselect" on a selected row
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,
                        host.getContext().getString(selected.contains(w.key()) ? R.string.unselect_word : R.string.select_word)));
            }
        });
        return row;
    }

    /** "New", "Due now", "Back in 5 days", "Learned · back in 3 months". */
    private String status(Notebook.Card w, long now) {
        if (w.isNew()) return getString(R.string.status_new);
        if (w.due <= now) return getString(R.string.status_due);
        String in = Notebook.whenText(w.due - now);
        return w.interval >= 21 ? getString(R.string.status_learned, in) : getString(R.string.status_back_in, in);
    }

    private int statusColor(Notebook.Card w) {
        if (w.isNew()) return ui.sub;
        if (w.due <= System.currentTimeMillis()) return ui.accent;
        return w.interval >= 21 ? ui.good : ui.sub;
    }

    /** A word selected or not; the bar at the bottom says how many. */
    private void toggle(Notebook.Card w, View row) {
        if (!selected.remove(w.key())) selected.add(w.key());
        paint(row, w);
        if (selecting) selectionBar();
        else {
            selecting = true;
            render(true);
        }
        row.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
    }

    /** A row as selected or not: its colour, its selected state, and what a screen reader says. */
    private void paint(View row, Notebook.Card w) {
        boolean on = selected.contains(w.key());
        row.setBackground(ui.ripple(on ? new android.graphics.drawable.ColorDrawable(ui.accentSoft) : null, 0));
        row.setSelected(on);
        row.setContentDescription((CharSequence) row.getTag(R.id.row_desc));      // "selected" is said by the screen reader from setSelected
    }

    /** The selected cards, those a search or a folder hides now among them (the bar counts them). */
    private List<Notebook.Card> selectedCards() {
        List<Notebook.Card> out = new ArrayList<>();
        for (Notebook.Card w : nb.saved(null)) if (selected.contains(w.key())) out.add(w);
        return out;
    }

    /** At the bottom while words are being selected: how many (and how many of them are not on the list), Move, Remove, Select all, and ✕ to stop. */
    private void selectionBar() {
        page.clearFooter();
        if (!selecting) return;
        undoBar.hide();                               // it sat over Move and Remove
        LinearLayout f = page.footer();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageButton close = ui.iconButton(Icons.Kind.CLOSE, ui.text, getString(R.string.selection_end));
        close.setOnClickListener(v -> {
            endSelection();
            render(true);
        });
        top.addView(close, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        int hidden = 0;
        for (String k : selected) if (!listedKeys.contains(k)) hidden++;
        boolean any = !selected.isEmpty();
        TextView n = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        n.setText(!any ? getString(R.string.select_words_tip)
                : getResources().getQuantityString(R.plurals.selected_n, selected.size(), selected.size())
                + (hidden == 0 ? "" : " · " + getString(R.string.selected_hidden, hidden)));
        n.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        top.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (selected.size() - hidden < listed.size()) {
            TextView all = ui.text(14, ui.accent, Ui.MEDIUM);
            all.setText(R.string.select_all);
            all.setGravity(Gravity.CENTER);
            all.setMinHeight(ui.dp(48));
            all.setPadding(ui.dp(12), 0, ui.dp(12), 0);
            all.setBackground(ui.ripple(null, 12));
            all.setOnClickListener(v -> {
                for (Notebook.Card w : listed) selected.add(w.key());
                render(true);
            });
            top.addView(all);
        }
        f.addView(top, Page.full());
        LinearLayout actions = new LinearLayout(this);
        LinearLayout move = ui.actionPill(Icons.Kind.FOLDER, getString(R.string.move_to_folder), true);
        move.setOnClickListener(Ui.once(v -> FolderPicker.choose(this, ui, nb, getString(R.string.move_to_folder), "", to -> {
            int moved = nb.moveAll(selectedCards(), to);
            endSelection();
            render();
            Toast.makeText(this, to.isEmpty() ? getResources().getQuantityString(R.plurals.moved_out_n, moved, moved)
                    : getResources().getQuantityString(R.plurals.moved_n, moved, moved, to), Toast.LENGTH_SHORT).show();
        })));
        actions.addView(move, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout remove = ui.actionPill(Icons.Kind.CLOSE, getString(R.string.remove));
        remove.setOnClickListener(v -> {
            List<Notebook.Removed> removed = nb.removeAll(selectedCards(), System.currentTimeMillis());
            endSelection();
            render();
            showUndo(new Undoable(getResources().getQuantityString(R.plurals.removed_n, removed.size(), removed.size()), removed), 0);
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        rp.leftMargin = ui.dp(10);
        actions.addView(remove, rp);
        for (View b : new View[]{move, remove}) {
            b.setEnabled(any);
            b.setAlpha(any ? 1f : 0.45f);
        }
        f.addView(actions, Page.full(ui.dp(4), 0));
    }

    /**
     * A tap on a word: its meaning (to edit), the sentence saved with it, where it stands in review, and Listen,
     * Move, Remove and Open in Translate.
     */
    private void wordSheet(Notebook.Card w) {
        String level = level(w);
        Sheet s = new Sheet(this, ui, Ui.in(w.lang, named(w)), w.lang.label + (level == null ? "" : " · " + level)
                + (w.folder.isEmpty() ? "" : " · " + w.folder));
        TextView m = ui.text(17, w.back.isEmpty() ? ui.sub : ui.text, Ui.REGULAR);
        m.setText(w.back.isEmpty() ? getString(R.string.no_meaning_yet) : w.back);
        m.setLineSpacing(0, 1.2f);
        Ui.bidi(m);
        m.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        s.body.addView(m, Page.full());
        if (!w.example.isEmpty()) {
            TextView ex = ui.text(15, ui.text, Ui.REGULAR);
            ex.setText(w.exampleTr.isEmpty() ? w.example : w.example + "\n" + w.exampleTr);
            ex.setLineSpacing(0, 1.2f);
            Ui.bidi(ex);
            ex.setBackground(ui.round(ui.surface, 14));
            ex.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            s.body.addView(ex, Page.full(ui.dp(10), 0));
        }
        TextView st = ui.text(14, statusColor(w), Ui.MEDIUM);
        long now = System.currentTimeMillis();
        st.setText(w.isNew() ? status(w, now) : getString(R.string.status_line, status(w, now),
                getResources().getQuantityString(R.plurals.times_reviewed_n, w.reps, w.reps)));
        st.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        s.body.addView(st, Page.full(ui.dp(12), 0));
        PracticeActivity.Flow actions = new PracticeActivity.Flow(this, ui.dp(8));
        LinearLayout edit = ui.actionPill(Icons.Kind.PEN, getString(R.string.edit_meaning), w.back.isEmpty());
        edit.setOnClickListener(v -> FolderPicker.ask(this, ui, getString(R.string.edit_meaning), w.back, R.string.meaning_hint, true, text -> {
            if (nb.editBack(w.lang, w.word, text)) {
                s.dismiss();
                render();
            }
        }));
        actions.addView(edit, sheetGap());
        if (Speech.canSpeak(w.lang)) {
            LinearLayout listen = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.listen));
            listen.setOnClickListener(v -> Speech.speak(this, w.word, w.lang));
            actions.addView(listen, sheetGap());
        }
        LinearLayout move = ui.actionPill(Icons.Kind.FOLDER, getString(R.string.move_to_folder));
        move.setOnClickListener(v -> FolderPicker.choose(this, ui, nb, getString(R.string.move_to_folder), "", f -> {
            nb.moveAll(java.util.Collections.singletonList(w), f);
            s.dismiss();
            render();
        }));
        actions.addView(move, sheetGap());
        LinearLayout remove = ui.actionPill(Icons.Kind.CLOSE, getString(R.string.remove));
        remove.setOnClickListener(v -> {
            s.dismiss();
            String word = w.word;
            // what removing did, so Undo puts back exactly that: the same card (review progress, date,
            // folder), and not counted again as a new word of today
            Notebook.Removed removed = nb.remove(w.lang, word, System.currentTimeMillis());
            render();
            if (removed != null)
                showUndo(new Undoable(getString(R.string.removed_word, word), java.util.Collections.singletonList(removed)), 0);
        });
        actions.addView(remove, sheetGap());
        LinearLayout open = ui.actionPill(Icons.Kind.SEARCH, getString(R.string.open_translate));
        open.setOnClickListener(Ui.once(v -> {
            s.dismiss();
            // (no CLEAR_TOP: a Translate screen under this one would close the saved words; Back comes back here)
            startActivity(MainActivity.internal(this).putExtra(MainActivity.EXTRA_TEXT, w.word)
                    .putExtra(MainActivity.EXTRA_LANG, w.lang.code).putExtra(MainActivity.EXTRA_MEANING, w.back));
        }));
        actions.addView(open, sheetGap());
        s.body.addView(actions, Page.full(ui.dp(16), 0));
        s.show();
    }

    private ViewGroup.MarginLayoutParams sheetGap() {
        return new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void newFolder() {
        ask(getString(R.string.new_folder), "", name -> {
            if (!nb.addFolder(name)) Toast.makeText(this, R.string.folder_exists, Toast.LENGTH_SHORT).show();
            else folder = Text.clean(name);
            render();
        });
    }

    private void folderMenu(String f) {
        String[] items = {getString(R.string.rename), getString(R.string.delete_folder)};
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(f)
                .setItems(items, (d, i) -> {
                    if (i == 0) ask(getString(R.string.rename), f, name -> {
                        String other = null;
                        for (String x : nb.folders()) if (!x.equals(f) && x.equalsIgnoreCase(Text.clean(name))) other = x;
                        if (other == null) {
                            rename(f, name);
                            return;
                        }
                        // the name of another folder: the two would become one, and nothing takes them apart again
                        new AlertDialog.Builder(this, ui.dialogTheme())
                                .setMessage(getString(R.string.folder_merge_ask, other, f))
                                .setPositiveButton(R.string.folder_merge, (d2, w) -> rename(f, name))
                                .setNegativeButton(android.R.string.cancel, null)
                                .show();
                    });
                    else new AlertDialog.Builder(this, ui.dialogTheme())
                            .setMessage(getString(R.string.delete_folder_confirm, f))
                            .setPositiveButton(R.string.delete_folder, (d2, w) -> {
                                nb.deleteFolder(f);
                                store.setReviewScope(Notebook.scopeAfterDelete(store.reviewScope(), f));
                                folder = null;
                                render();
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                })
                .show();
    }

    private void rename(String f, String name) {
        String now = nb.renameFolder(f, name);
        // Review's chosen folder follows the new name (else Review would fall back to all words)
        if (now != null) store.setReviewScope(Notebook.scopeAfterRename(store.reviewScope(), f, now));
        folder = Text.clean(name);
        render();
    }

    interface Answer {
        void text(String s);
    }

    private void ask(String title, String value, Answer answer) {
        FolderPicker.ask(this, ui, title, value, R.string.folder_name_hint, answer::text);
    }

    // ------------------------------------------------------------------ export for Anki

    /** Export: a file for Anki, or a page to print / save as PDF. */
    private void exportMenu() {
        String[] items = {getString(R.string.export_anki), getString(R.string.print_list), getString(R.string.import_words)};
        new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.import_export)
                .setItems(items, (d, i) -> {
                    if (i == 2) pickImport();
                    else if (nb.count(folder) == 0) Toast.makeText(this, R.string.saved_empty, Toast.LENGTH_SHORT).show();
                    else if (i == 0) export();
                    else print();
                })
                .show();
    }

    /** Kept while the page is printed: the print system reads it after this method returns. */
    private android.webkit.WebView printView;

    /** The words as a table, given to the phone's print screen (which can also save it as a PDF). */
    private void print() {
        String title = getString(R.string.saved_words) + (folder == null || folder.isEmpty() ? "" : " · " + folder);
        android.webkit.WebView w = new android.webkit.WebView(this);
        w.getSettings().setJavaScriptEnabled(false);
        w.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView view, android.webkit.WebResourceRequest r) {
                return true;
            }

            @Override public void onPageFinished(android.webkit.WebView view, String url) {
                android.print.PrintManager pm = (android.print.PrintManager) getSystemService(PRINT_SERVICE);
                try {
                    if (pm == null) throw new IllegalStateException("no print service");
                    pm.print(title, view.createPrintDocumentAdapter(title), new android.print.PrintAttributes.Builder().build());
                } catch (RuntimeException e) {
                    Toast.makeText(NotebookActivity.this, R.string.print_failed, Toast.LENGTH_LONG).show();
                }
            }
        });
        w.loadDataWithBaseURL(null, nb.printHtml(folder, title, NotebookActivity::article), "text/html", "UTF-8", null);
        printView = w;
    }

    @SuppressWarnings("deprecation")
    private void export() {
        if (nb.count(folder) == 0) {
            Toast.makeText(this, R.string.saved_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String name = "trilingo" + (folder == null || folder.isEmpty() ? "" : "-" + folder.replace(' ', '-')) + ".txt";
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(it, EXPORT);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Opens a chosen file for writing, emptied ("wt"); some document providers do not know that mode
     * ("Unsupported mode"): then plain "w" (the file was just made, so it is empty anyway).
     */
    static OutputStream openForWriting(android.content.ContentResolver cr, android.net.Uri uri) throws java.io.IOException {
        try {
            return cr.openOutputStream(uri, "wt");
        } catch (java.io.IOException | RuntimeException e) {
            return cr.openOutputStream(uri, "w");
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == IMPORT) {
            if (result != RESULT_OK || data == null || data.getData() == null) return;
            importUri = data.getData();
            importSwap = false;
            importLang = null;
            importFolder = folder == null ? "" : folder;
            readImport();
            return;
        }
        if (request != EXPORT || result != RESULT_OK || data == null || data.getData() == null) return;
        // the words taken here (the notebook is used on this thread only); the file written in the background,
        // as the backup is: a cloud folder can be slow or not answer, and the screen must not wait for it
        final String text;
        final int n;
        try {
            text = nb.ankiExport(folder, NotebookActivity::article);
            n = nb.count(folder);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show();
            return;
        }
        final android.net.Uri to = data.getData();
        final android.content.ContentResolver cr = getContentResolver();
        final android.content.Context app = getApplicationContext();
        Net.run(AutoBackupWriter.POOL, null, () -> {
            try (OutputStream o = openForWriting(cr, to)) {
                if (o == null) throw new java.io.IOException("no stream");
                o.write(text.getBytes(StandardCharsets.UTF_8));
            } catch (OutOfMemoryError e) {
                throw new java.io.IOException("too big for memory");    // said, not a crash
            }
            return n;
        }, (done, e) -> {
            // told with the app's context: the file is written (or not) whether this screen is still open or not
            if (done == null) Toast.makeText(app, R.string.export_failed, Toast.LENGTH_LONG).show();
            else Toast.makeText(app, app.getResources().getQuantityString(R.plurals.exported_n, done, done), Toast.LENGTH_LONG).show();
        });
    }

    // ------------------------------------------------------------------ import a word list

    /** The file being imported (kept across a turn of the screen); null when no import is open. */
    private android.net.Uri importUri;
    private boolean importSwap;
    /** The language chosen for rows the file does not mark (null: not chosen yet, the learning language). */
    private Lang importLang;
    private String importFolder = "";
    private WordImport.Result importResult;
    private AlertDialog importDialog;
    /** The language or folder list opened from the preview, closed with the screen (it would leak its window). */
    private AlertDialog importSub;
    /** A refusal shown (its message), kept so a turn of the screen shows it again. */
    private int importProblem;
    /** Each read gets the next number; a read that finishes after a newer one started (or the screen closed) is dropped. */
    private int importGen;
    private boolean importReading;

    @SuppressWarnings("deprecation")
    private void pickImport() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/*", "application/csv", "application/vnd.ms-excel",
                        "application/octet-stream"});
        try {
            startActivityForResult(it, IMPORT);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.import_failed, Toast.LENGTH_LONG).show();
        }
    }

    /** Reads and parses the file away from the screen's thread (5,000 rows must not stop the screen). */
    private void readImport() {
        android.net.Uri uri = importUri;
        boolean swap = importSwap;
        int g = ++importGen;
        importReading = true;
        if (importDialog != null) {
            importDialog.dismiss();
            importDialog = null;
        }
        Toast.makeText(this, R.string.import_reading, Toast.LENGTH_SHORT).show();
        android.content.ContentResolver cr = getContentResolver();
        new Thread(() -> {
            WordImport.Result r;
            try {
                r = WordImport.parse(readAtMost(cr, uri, WordImport.MAX_BYTES + 1), swap);
            } catch (java.io.IOException | RuntimeException e) {
                r = null;
            }
            WordImport.Result done = r;
            runOnUiThread(() -> {
                if (g != importGen || isFinishing() || isDestroyed()) return;
                importReading = false;
                imported(done);
            });
        }, "word-import").start();
    }

    /** The file's bytes, at most {@code max} of them (one more than allowed tells that it is too big). */
    private static byte[] readAtMost(android.content.ContentResolver cr, android.net.Uri uri, int max) throws java.io.IOException {
        try (java.io.InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("no stream");
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while (out.size() < max && (n = in.read(buf, 0, Math.min(buf.length, max - out.size()))) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private void imported(WordImport.Result r) {
        int problem = r == null ? R.string.import_failed
                : r.error == WordImport.TOO_BIG ? R.string.import_too_big
                : r.error == WordImport.ENCODING ? R.string.import_encoding
                : r.error == WordImport.NOT_TEXT ? R.string.import_not_text
                : r.rows.isEmpty() ? R.string.import_none : 0;
        if (problem != 0) {
            importUri = null;
            showProblem(problem);
            return;
        }
        importResult = r;
        showImport();
    }

    private void showProblem(int problem) {
        importProblem = problem;
        importDialog = new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.import_title)
                .setMessage(problem)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        // closed by the person (not by a turn of the screen): not shown again
        importDialog.setOnDismissListener(d -> {
            if (!isChangingConfigurations()) importProblem = 0;
        });
        importDialog.show();
    }

    /** True when every row names its own language (our own export): the language choice does not apply. */
    private static boolean allOwnLang(List<WordImport.Row> rows) {
        for (WordImport.Row x : rows) if (x.lang == null) return false;
        return true;
    }

    private static boolean allOwnFolder(List<WordImport.Row> rows) {
        for (WordImport.Row x : rows) if (x.folder == null) return false;
        return true;
    }

    /** The preview: how many words, the first five, the language and folder to save them in, and Import. */
    private void showImport() {
        WordImport.Result r = importResult;
        Lang lang = importLang != null ? importLang : store.learning();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = ui.dp(22);
        box.setPadding(pad, ui.dp(8), pad, 0);
        TextView count = ui.text(15, ui.text, Ui.BOLD);
        int already = WordImport.alreadySaved(r.rows, nb, lang);
        count.setText(getString(R.string.import_found, r.rows.size() - already, already, r.skippedCount));
        box.addView(count);
        // why lines were left out, and what was changed: said before the import, not found out after it
        int[] names = {0, R.string.import_reason_word, R.string.import_reason_meaning, R.string.import_reason_long, R.string.import_reason_twice};
        StringBuilder why = new StringBuilder();
        for (int i = 1; i < names.length; i++) if (r.reasons[i] > 0)
            why.append(why.length() == 0 ? "" : " · ").append(getString(names[i], r.reasons[i]));
        if (why.length() > 0) box.addView(importNote(getString(R.string.import_reasons, why)));
        if (r.shortened > 0) box.addView(importNote(getResources().getQuantityString(R.plurals.import_shortened, r.shortened, r.shortened)));
        if (r.swapped && !importSwap) box.addView(importNote(getString(R.string.import_turned)));
        if (r.truncated) box.addView(importNote(getString(R.string.import_truncated)));
        for (int i = 0; i < Math.min(5, r.rows.size()); i++) {
            WordImport.Row x = r.rows.get(i);
            TextView t = ui.line(15, ui.text, Ui.REGULAR);
            int nl = x.meaning.indexOf('\n');
            t.setText(x.word + "  —  " + (nl < 0 ? x.meaning : x.meaning.substring(0, nl) + " …"));
            Ui.bidi(t);
            t.setPadding(0, ui.dp(i == 0 ? 12 : 6), 0, 0);
            box.addView(t);
        }
        if (!allOwnLang(r.rows)) {
            TextView t = choiceRow(getString(R.string.import_language, lang.label));
            t.setOnClickListener(v -> chooseImportLang());
            box.addView(t);
        } else {
            TextView t = ui.text(14, ui.sub, Ui.REGULAR);
            t.setText(R.string.import_language_own);
            t.setPadding(0, ui.dp(14), 0, 0);
            box.addView(t);
        }
        if (!allOwnFolder(r.rows)) {
            TextView t = choiceRow(getString(R.string.import_folder,
                    importFolder.isEmpty() ? getString(R.string.no_folder) : importFolder));
            t.setOnClickListener(v -> importSub = FolderPicker.choose(this, ui, nb, getString(R.string.save_to), "", f -> {
                importSub = null;
                if (isFinishing() || isDestroyed() || importResult == null) return;
                importFolder = f;
                reshowImport();
            }));
            box.addView(t);
        } else {
            TextView t = ui.text(14, ui.sub, Ui.REGULAR);
            t.setText(R.string.import_folder_own);
            t.setPadding(0, ui.dp(8), 0, 0);
            box.addView(t);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        importDialog = new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.import_title)
                .setView(sv)
                .setPositiveButton(R.string.import_do, null)
                .setNeutralButton(R.string.import_swap, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        // a dialog closed by Cancel, Back or a tap outside ends the import; one closed by the code does not
        importDialog.setOnCancelListener(d -> endImport());
        importDialog.show();
        importDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            endImport();
            importDialog.dismiss();
            importDialog = null;
        });
        importDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            importSwap = !importSwap;
            readImport();                                  // read again: limits and duplicates follow the new word column
        });
        importDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(Ui.once(v -> doImport()));
    }

    private static final long IMPORT_UNDO_MS = 20000;

    private TextView importNote(String text) {
        TextView t = ui.text(14, ui.sub, Ui.REGULAR);
        t.setText(text);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(0, ui.dp(6), 0, 0);
        return t;
    }

    private TextView choiceRow(String label) {
        TextView t = ui.lines(2, 15, ui.accent, Ui.BOLD);
        t.setText(label);
        t.setPadding(0, ui.dp(14), 0, ui.dp(4));
        t.setMinHeight(ui.dp(48));
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private void reshowImport() {
        if (importDialog != null) {
            importDialog.dismiss();
            importDialog = null;
        }
        showImport();
    }

    private void chooseImportLang() {
        Lang[] all = Lang.values();
        String[] names = new String[all.length];
        for (int i = 0; i < all.length; i++) names[i] = all[i].label;
        Lang now = importLang != null ? importLang : store.learning();
        importSub = new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.import_language_title)
                .setSingleChoiceItems(names, now.ordinal(), (d, i) -> {
                    d.dismiss();
                    importSub = null;
                    if (isFinishing() || isDestroyed() || importResult == null) return;
                    importLang = all[i];
                    reshowImport();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void endImport() {
        importUri = null;
        importResult = null;
        importGen++;
    }

    private void doImport() {
        WordImport.Result r = importResult;
        if (r == null) return;
        Lang lang = importLang != null ? importLang : store.learning();
        String into = importFolder;
        WordImport.Done done = WordImport.importAll(nb, r.rows, lang, into, System.currentTimeMillis());
        int added = done.cards.size();
        if (importDialog != null) importDialog.dismiss();
        importDialog = null;
        endImport();
        if (added == 0) {
            Toast.makeText(this, R.string.import_nothing_new, Toast.LENGTH_LONG).show();
        } else {
            // a wrong file, or the wrong way round: taken back as a whole (longer than for one word: it is looked at first)
            Undoable u = new Undoable(getResources().getQuantityString(R.plurals.import_done, added, added), null);
            u.imported = done;
            showUndo(u, IMPORT_UNDO_MS);
            page.content.announceForAccessibility(u.text + ". " + getString(R.string.undo));
        }
        // show the words where they went: their folder (or all, when the file chose the folders)
        folder = allOwnFolder(r.rows) || into.isEmpty() ? null : into;
        hard = false;
        shown = PAGE;
        // a search typed before would hide the new words (clearing it shows the list again)
        if (search.length() > 0) search.setText("");
        else render();
    }
}
