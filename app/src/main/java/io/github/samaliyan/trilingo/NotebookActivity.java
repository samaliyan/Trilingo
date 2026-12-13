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
import java.util.List;

/** Saved words: folders, the words in them, review a folder, export for Anki. */
public final class NotebookActivity extends Activity {
    private static final int EXPORT = 61;

    private Ui ui;
    private Notebook nb;
    private Page page;
    /** null = all words, "" = words without a folder, else a folder name. */
    private String folder;
    private Store store;
    private EditText search;
    private LinearLayout body;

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
        store = new Store(this);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.saved_words));
        ImageButton sort = ui.iconButton(Icons.Kind.SORT, ui.text, getString(R.string.sort));
        sort.setOnClickListener(v -> chooseSort());
        page.action(sort);
        ImageButton export = ui.iconButton(Icons.Kind.SHARE, ui.text, getString(R.string.export_anki));
        export.setOnClickListener(v -> exportMenu());
        page.action(export);

        // search: stays while the list below is rebuilt
        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ui.outline(ui.surface, ui.line, 22));
        field.setPadding(ui.dp(14), 0, ui.dp(2), 0);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.Kind.SEARCH, ui.sub));
        field.addView(icon, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        search = new EditText(this);
        search.setId(R.id.notebook_search);
        search.setBackground(null);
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
        field.addView(clear, new LinearLayout.LayoutParams(ui.dp(42), ui.dp(42)));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                clear.setVisibility(e.length() == 0 ? View.GONE : View.VISIBLE);
                render();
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

        // the page under an Undo bar (shown after a word is removed), like the main screen's
        page.content.setPadding(page.content.getPaddingLeft(), page.content.getPaddingTop(),
                page.content.getPaddingRight(), ui.dp(72));      // room for the bar under the last row
        ((ViewGroup) page.root.getParent()).removeView(page.root);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(page.root);
        frame.addView(buildUndoBar());
        setContentView(frame);
    }

    // ------------------------------------------------------------------ undo bar

    private LinearLayout undoBar;
    private TextView undoText;
    private Runnable undoAction;
    private final Runnable hideUndo = () -> {
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        undoAction = null;
    };

    private void showUndo(String text, Runnable undo) {
        undoText.setText(text);
        undoAction = undo;
        undoBar.setVisibility(View.VISIBLE);
        Feel.appear(undoBar);
        undoBar.removeCallbacks(hideUndo);
        undoBar.postDelayed(hideUndo, 8000);
    }

    private View buildUndoBar() {
        undoBar = new LinearLayout(this);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setPadding(ui.dp(18), ui.dp(4), ui.dp(6), ui.dp(4));
        undoBar.setMinimumHeight(ui.dp(52));
        undoBar.setBackground(ui.round(ui.dark ? 0xFFE6E9EE : 0xFF232A33, 14));
        undoBar.setElevation(ui.dp(6));
        undoText = ui.line(14, ui.dark ? 0xFF12161C : 0xFFF2F4F7, Ui.REGULAR);
        undoText.setId(R.id.undo_text);
        undoBar.addView(undoText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView undo = ui.text(14, ui.dark ? 0xFF2563EB : 0xFF7AB0FF, Ui.MEDIUM);
        undo.setText(R.string.undo);
        undo.setId(R.id.undo_button);
        undo.setGravity(Gravity.CENTER);
        undo.setMinHeight(ui.dp(44));
        undo.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        undo.setBackground(ui.ripple(null, 0));
        undo.setOnClickListener(v -> {
            Runnable r = undoAction;
            hideUndo.run();
            if (r != null) r.run();
        });
        undoBar.addView(undo);
        undoBar.setVisibility(View.GONE);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.setMargins(ui.dp(12), 0, ui.dp(12), ui.dp(12));
        undoBar.setLayoutParams(lp);
        return undoBar;
    }

    @Override protected void onDestroy() {
        if (undoBar != null) undoBar.removeCallbacks(hideUndo);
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
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (folder != null) out.putString("folder", folder);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        LinearLayout c = body;
        c.removeAllViews();
        if (folder != null && !folder.isEmpty() && !nb.folders().contains(folder)) folder = null;

        // folders
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, ui.dp(4), 0, ui.dp(8));
        row.addView(chip(getString(R.string.all_words, nb.count(null)), folder == null, v -> select(null), null));
        if (nb.count("") > 0 && !nb.folders().isEmpty())
            row.addView(chip(getString(R.string.no_folder_n, nb.count("")), "".equals(folder), v -> select(""), null));
        for (String f : nb.folders()) row.addView(chip(f + "  " + nb.count(f), f.equals(folder), v -> select(f), v -> {
            folderMenu(f);
            return true;
        }));
        TextView add = chip(getString(R.string.new_folder), false, v -> newFolder(), null);
        add.setContentDescription(getString(R.string.new_folder));
        row.addView(add);
        hs.addView(row);
        c.addView(hs);

        List<Notebook.Card> words = nb.saved(folder);
        String query = search.getText().toString();
        boolean searching = !Text.clean(query).isEmpty();
        if (searching && !words.isEmpty()) {
            words = Notebook.filter(words, query);
            if (words.isEmpty()) {
                TextView t = ui.text(15, ui.sub, Ui.REGULAR);
                t.setText(getString(R.string.search_none, Text.clean(query)));
                t.setGravity(Gravity.CENTER);
                t.setPadding(ui.dp(16), ui.dp(32), ui.dp(16), 0);
                c.addView(t, Page.full());
                return;
            }
        }
        Notebook.sort(words, store.notebookSort(), w -> Lexicon.level(w.word, w.lang));
        if (words.isEmpty()) {
            TextView t = ui.text(16, ui.text, Ui.MEDIUM);
            t.setText(R.string.saved_empty);
            t.setGravity(Gravity.CENTER);
            t.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
            c.addView(t, Page.full());
            TextView h = ui.text(14, ui.sub, Ui.REGULAR);
            h.setText(R.string.saved_empty_hint);
            h.setGravity(Gravity.CENTER);
            h.setLineSpacing(0, 1.25f);
            h.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);
            c.addView(h, Page.full());
            return;
        }
        if (!searching) {
            // as many as Review will show: the cards due now, or — none due — the folder's cards anyway.
            // One pass: the first cards by due time, those due by now counted (not on every search keystroke).
            List<Notebook.Card> first = nb.due(folder, null, Long.MAX_VALUE, ReviewActivity.SESSION);
            long now = System.currentTimeMillis();
            int due = 0;
            for (Notebook.Card card : first) if (card.due <= now) due++;
            final boolean anyway = due == 0;
            int toReview = anyway ? first.size() : due;
            TextView review = ui.pill(getResources().getQuantityString(R.plurals.review_these, toReview, toReview), true);
            review.setOnClickListener(v -> startActivity(new Intent(this, ReviewActivity.class)
                    .putExtra(ReviewActivity.EXTRA_FOLDER, folder == null ? ReviewActivity.ALL_SAVED : folder)
                    .putExtra(ReviewActivity.EXTRA_ANYWAY, anyway)));
            if (toReview > 0) c.addView(review, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
        } else {
            TextView n = ui.line(13, ui.sub, Ui.MEDIUM);
            n.setText(getResources().getQuantityString(R.plurals.found_n, words.size(), words.size()));
            n.setPadding(ui.dp(6), 0, 0, 0);
            c.addView(n);
        }

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(ui.round(ui.surface, 18));
        for (Notebook.Card w : words) list.addView(wordRow(w));
        c.addView(list, Page.full(ui.dp(12), 0));
    }

    private void select(String f) {
        folder = f;
        render();
    }

    private TextView chip(String label, boolean on, View.OnClickListener click, View.OnLongClickListener longClick) {
        TextView t = ui.text(14, on ? ui.onAccent : ui.text, Ui.MEDIUM);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(38));
        t.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        t.setBackground(ui.ripple(on ? ui.round(ui.accent, 19) : ui.outline(ui.surface, ui.line, 19), 19));
        t.setSelected(on);
        t.setOnClickListener(click);
        if (longClick != null) t.setOnLongClickListener(longClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = ui.dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private View wordRow(Notebook.Card w) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        row.setMinimumHeight(ui.dp(60));
        row.setBackground(ui.ripple(null, 0));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView word = ui.line(17, ui.text, Ui.MEDIUM);
        word.setText(w.word);
        Ui.bidi(word);
        top.addView(word, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView meta = ui.line(12, ui.sub, Ui.MEDIUM);
        String level = Lexicon.level(w.word, w.lang);
        meta.setText(w.lang.label + (level == null ? "" : " · " + level) + (folder == null && !w.folder.isEmpty() ? " · " + w.folder : ""));
        top.addView(meta);
        if (Speech.canSpeak(w.lang)) {
            LinearLayout.LayoutParams sp = ui.speakParams();
            sp.leftMargin = ui.dp(4);
            top.addView(ui.speakButton(w.word, w.lang), sp);
            row.setPadding(ui.dp(18), ui.dp(8), ui.dp(8), ui.dp(12));
        }
        row.addView(top, Page.full());
        TextView back = ui.text(14, ui.sub, Ui.REGULAR);
        back.setText(w.back);
        back.setMaxLines(2);
        back.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.bidi(back);
        row.addView(back, Page.full(ui.dp(4), 0));
        row.setOnClickListener(v -> startActivity(MainActivity.internal(this)
                .putExtra(MainActivity.EXTRA_TEXT, w.word).putExtra(MainActivity.EXTRA_LANG, w.lang.code).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        row.setOnLongClickListener(v -> {
            wordMenu(w);
            return true;
        });
        row.setContentDescription(w.word + ". " + w.back);
        return row;
    }

    private void wordMenu(Notebook.Card w) {
        String[] items = {getString(R.string.move_to_folder), getString(R.string.remove)};
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(w.word)
                .setItems(items, (d, i) -> {
                    if (i == 1) {
                        // what the card had, so Undo saves it again as it was (its review progress stays
                        // on the card when it has been reviewed; a new card is made again with its date)
                        Lang lang = w.lang;
                        String word = w.word, back = w.back, inFolder = w.folder;
                        long added = w.added;
                        nb.unsave(lang, word);
                        render();
                        showUndo(getString(R.string.removed_word, word), () -> {
                            if (isFinishing() || isDestroyed()) return;
                            nb.save(lang, word, back, inFolder, added);
                            render();
                        });
                        return;
                    }
                    List<String> fs = nb.folders();
                    String[] names = new String[fs.size() + 1];
                    names[0] = getString(R.string.no_folder);
                    for (int k = 0; k < fs.size(); k++) names[k + 1] = fs.get(k);
                    new AlertDialog.Builder(this, ui.dialogTheme())
                            .setTitle(R.string.move_to_folder)
                            .setItems(names, (d2, k) -> {
                                nb.save(w.lang, w.word, w.back, k == 0 ? "" : fs.get(k - 1), w.added);
                                render();
                            })
                            .show();
                })
                .show();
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
                        nb.renameFolder(f, name);
                        folder = Text.clean(name);
                        render();
                    });
                    else new AlertDialog.Builder(this, ui.dialogTheme())
                            .setMessage(getString(R.string.delete_folder_confirm, f))
                            .setPositiveButton(R.string.delete_folder, (d2, w) -> {
                                nb.deleteFolder(f);
                                folder = null;
                                render();
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                })
                .show();
    }

    interface Answer {
        void text(String s);
    }

    private void ask(String title, String value, Answer answer) {
        EditText e = new EditText(this);
        e.setText(value);
        // the app's colours, not the system theme's (dark text on the app's dark dialog could not be read)
        e.setTextColor(ui.text);
        e.setHintTextColor(ui.sub);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setSelection(value.length());
        LinearLayout box = new LinearLayout(this);
        box.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // the keyboard goes with the dialog (else it stays up over the list)
        Runnable hide = () -> {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(e.getWindowToken(), 0);
        };
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(title)
                .setView(box)
                .setOnDismissListener(d -> hide.run())
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    if (!Text.clean(e.getText().toString()).isEmpty()) answer.text(e.getText().toString());
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ export for Anki

    /** Export: a file for Anki, or a page to print / save as PDF. */
    private void exportMenu() {
        if (nb.count(folder) == 0) {
            Toast.makeText(this, R.string.saved_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = {getString(R.string.export_anki), getString(R.string.print_list)};
        new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.export_choose)
                .setItems(items, (d, i) -> {
                    if (i == 0) export();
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
        w.loadDataWithBaseURL(null, nb.printHtml(folder, title), "text/html", "UTF-8", null);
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
        if (request != EXPORT || result != RESULT_OK || data == null || data.getData() == null) return;
        try (OutputStream o = openForWriting(getContentResolver(), data.getData())) {
            if (o == null) throw new java.io.IOException("no stream");
            o.write(nb.ankiExport(folder).getBytes(StandardCharsets.UTF_8));
            int n = nb.count(folder);
            Toast.makeText(this, getResources().getQuantityString(R.plurals.exported_n, n, n), Toast.LENGTH_LONG).show();
        } catch (java.io.IOException | RuntimeException e) {
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_LONG).show();
        }
    }
}
