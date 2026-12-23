package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * "Words from a text": paste an English or German text (an article, an email, a class handout); the words
 * that are probably new at your level are listed, harder ones first, each with its meaning. Tick the ones to
 * learn and save them to a folder in one step.
 */
public final class TextWordsActivity extends Activity {
    static final String EXTRA_TEXT = "text";
    /** The text is private (a letter): shown, but not written to the phone's storage. */
    static final String EXTRA_PRIVATE = "private";
    /** Kept until it is cleared, on this phone only: the text, its ticks and the level (left out of Android's own backup too). */
    private static final String PREFS = "text_words", P_TEXT = "text", P_TICKS = "ticks", P_CHANGED = "ticksChanged", P_LEVEL = "level";
    private boolean keep = true;
    /** Opened with a file whose text has not come: the text kept from last time is still the last one. */
    private boolean waits;
    /**
     * The longest text looked at (a long article): another app may share megabytes, and a longer list of
     * words would be slow to find and to show.
     */
    static final int MAX_TEXT = 20000;
    private static final String[] LEVELS = {"A1", "A2", "B1", "B2", "C1"};

    private Ui ui;
    private Store store;
    private Page page;
    private EditText input;
    private LinearLayout results;
    private Lang lang;
    private final Set<String> chosen = new LinkedHashSet<>();
    private List<TextWords.Item> found = new ArrayList<>();
    /** The text the words in {@link #found} were found in (their sentences are saved with them). */
    private String foundText = "";
    /** The text was longer than {@link #MAX_TEXT}: only its beginning was looked at. */
    private boolean foundCut;
    /** The newest analysis: an older one still running in the background is dropped when it ends. */
    private volatile int gen;               // read by the meanings thread too
    /** The ticked words before a rotation: put back once the words are found again (null: the default ticks). */
    private ArrayList<String> restoreTicks;
    /** The learner ticked or unticked a word of this list: another level keeps those ticks, not the default ones. */
    private boolean ticksChanged;
    private static final String K_TICKS = "ticks", K_SHOWN_LEVEL = "shownLevel", K_TICKS_CHANGED = "ticksChanged";
    /**
     * The level chosen with the chips on this screen (words new at it are listed), null for the learner's own
     * level: a filter here only, the learner's level everywhere else is not changed.
     */
    private String shownLevel;
    /** Rows built at once: a long text has hundreds of words, each row several views. "Show more" adds as many. */
    private static final int PAGE = 150;
    private int rows = PAGE;
    /** Words ticked at first: the most useful ones that have a meaning (one tap must not save 60 words). */
    static final int DEFAULT_TICKS = 10;
    /** Words without a meaning in the built-in dictionary looked up online while the list is open, at most. */
    static final int LOOK_UP = 20;
    /** Meanings found online for this screen's words ("de:Anwohner" → meaning). */
    private final java.util.Map<String, String> online = new java.util.HashMap<>();

    /** Answers and saved words change what the Word card widget shows. */
    @Override protected void onPause() {
        super.onPause();
        WidgetProvider.updateAll(this);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Links.safe(this);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.text_words));
        LinearLayout c = page.content;

        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(R.string.text_words_intro);
        intro.setLineSpacing(0, 1.25f);
        c.addView(intro, Page.full(0, ui.dp(10)));

        input = new EditText(this);
        input.setId(R.id.text_words_input);
        input.setHint(R.string.text_words_hint);
        input.setHintTextColor(ui.sub);
        input.setTextColor(ui.text);
        ui.textSize(input, 16);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(5);
        input.setMaxLines(12);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setBackground(ui.outline(ui.surface, ui.fieldLine, 16));
        input.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        Ui.bidi(input);
        c.addView(input, Page.full());

        // beside each other, and under each other where a large font leaves no room
        PracticeActivity.Flow buttons = new PracticeActivity.Flow(this, ui.dp(10));
        LinearLayout paste = ui.actionPill(Icons.Kind.PASTE, getString(R.string.paste));
        paste.setOnClickListener(v -> paste());
        buttons.addView(paste);
        LinearLayout clear = ui.actionPill(Icons.Kind.CLOSE, getString(R.string.clear));
        clear.setOnClickListener(v -> clear());
        buttons.addView(clear);
        TextView find = ui.pill(getString(R.string.find_words), true);
        find.setOnClickListener(v -> analyse(true));
        buttons.addView(find);
        c.addView(buttons, Page.full(ui.dp(10), ui.dp(6)));
        undoBar = new UndoBar(this, ui, page.root);
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence t, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                if (e.length() == 0 || undoable == null) return;
                undoable = null;                      // written on: the text cleared does not come back over it
                undoBar.hide();
            }
        });

        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        c.addView(results, Page.full());

        String given = getIntent().getStringExtra(EXTRA_TEXT);
        if (given == null && Intent.ACTION_SEND.equals(getIntent().getAction())) {
            CharSequence cs = getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT);     // styled text too
            given = cs == null ? null : cs.toString();
        }
        if (given != null && given.length() > MAX_TEXT) given = given.substring(0, MAX_TEXT);   // see MAX_TEXT
        if (given != null && saved == null) input.setText(given);
        keep = saved == null ? !getIntent().getBooleanExtra(EXTRA_PRIVATE, false) : saved.getBoolean("keep", true);
        android.net.Uri file = (given == null || given.trim().isEmpty()) && Intent.ACTION_SEND.equals(getIntent().getAction())
                ? ReaderActivity.stream(getIntent()) : null;
        waits = saved == null ? file != null : saved.getBoolean("waits");
        if (saved != null) {
            restoreTicks = saved.getStringArrayList(K_TICKS);
            shownLevel = saved.getString(K_SHOWN_LEVEL);
            ticksChanged = saved.getBoolean(K_TICKS_CHANGED);
        } else if ((given == null || given.trim().isEmpty()) && file == null) {
            // opened with nothing: on with the text of last time
            android.content.SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            String text = p.getString(P_TEXT, "");
            if (!text.isEmpty()) {
                input.setText(text);
                String ticks = p.getString(P_TICKS, null);
                restoreTicks = ticks == null ? null : new ArrayList<>(java.util.Arrays.asList(ticks.split("\n")));
                ticksChanged = p.getBoolean(P_CHANGED, false);
                shownLevel = p.getString(P_LEVEL, null);
            }
        }
        Object cleared = getLastNonConfigurationInstance();
        if (cleared instanceof Cleared) offerUndo((Cleared) cleared, Math.max(4000, ((Cleared) cleared).left));
        // posted: when the lists are already loaded the callback runs at once, and after a rotation the
        // typed text is put back into the box only after onCreate (onRestoreInstanceState)
        Lexicon.load(this, () -> input.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (!Text.clean(input.getText().toString()).isEmpty()) analyse(false);
            else if (file != null) load(R.string.reader_loading_file, R.string.reader_file_failed, "",
                    wanted -> Incoming.file(this, file, "", wanted, (p, last, all) -> { }));
        }));
    }

    /** The ticks survive a rotation (the text itself is kept by the box). */
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (!found.isEmpty()) out.putStringArrayList(K_TICKS, new ArrayList<>(chosen));
        else if (restoreTicks != null) out.putStringArrayList(K_TICKS, restoreTicks);
        out.putString(K_SHOWN_LEVEL, shownLevel);
        out.putBoolean(K_TICKS_CHANGED, ticksChanged);
        out.putBoolean("keep", keep);
        out.putBoolean("waits", waits);
    }

    @Override protected void onStop() {
        super.onStop();
        String text = input.getText().toString();
        if (!keep || waits && text.trim().isEmpty()) return;
        android.content.SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit().clear();
        if (!text.trim().isEmpty()) {
            e.putString(P_TEXT, text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text)
                    .putBoolean(P_CHANGED, ticksChanged).putString(P_LEVEL, shownLevel);
            // (no words found yet: a new text has its default ticks)
            java.util.Collection<String> ticks = !found.isEmpty() ? chosen : restoreTicks;
            if (ticks != null) e.putString(P_TICKS, String.join("\n", ticks));
        }
        e.apply();
    }

    /** What Clear took away, for Undo (kept while the screen turns). */
    private static final class Cleared {
        final String text, level;
        final ArrayList<String> ticks;
        final boolean changed, keep;
        long left;

        Cleared(String text, String level, ArrayList<String> ticks, boolean changed, boolean keep) {
            this.text = text;
            this.level = level;
            this.ticks = ticks;
            this.changed = changed;
            this.keep = keep;
        }
    }

    private UndoBar undoBar;
    private Cleared undoable;

    private void clear() {
        gen++;                                        // an analysis still running is not shown
        Cleared was = new Cleared(input.getText().toString(), shownLevel,
                !found.isEmpty() ? new ArrayList<>(chosen) : restoreTicks, ticksChanged, keep);
        input.setText("");
        found.clear();
        chosen.clear();
        restoreTicks = null;
        ticksChanged = false;
        keep = true;
        waits = false;
        results.removeAllViews();
        page.clearFooter();
        if (!was.text.trim().isEmpty()) offerUndo(was, 0);
    }

    /** {@code ms}: for how long (0: as usual). */
    private void offerUndo(Cleared was, long ms) {
        undoable = was;
        Runnable undo = () -> {
            undoable = null;
            if (isFinishing() || isDestroyed() || input.length() > 0) return;      // written on already
            input.setText(was.text);
            shownLevel = was.level;
            restoreTicks = was.ticks;
            ticksChanged = was.changed;
            keep = was.keep;
            analyse(false);
        };
        if (ms > 0) undoBar.show(getString(R.string.check_cleared), undo, ms);
        else undoBar.show(getString(R.string.check_cleared), undo);
    }

    @Override public Object onRetainNonConfigurationInstance() {
        if (undoable == null || undoBar.left() == 0) return null;
        undoable.left = undoBar.left();
        return undoable;
    }

    @Override protected void onDestroy() {
        gen++;                                        // an analysis still running is not shown
        super.onDestroy();
    }

    private void paste() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = cm != null ? cm.getPrimaryClip() : null;
        CharSequence cs = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0).coerceToText(this) : null;
        if (cs == null || cs.toString().trim().isEmpty()) {
            Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        input.setText(cs);
        keep = true;
        analyse(true);
    }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus();
    }

    private interface Source {
        Incoming get(java.util.function.BooleanSupplier wanted) throws java.io.IOException;
    }

    /** The text of a page or file in place of what is in the box, and its words; when it cannot be loaded, those of {@code beside}. */
    private void load(int busy, int failed, String beside, Source from) {
        final int g = ++gen;
        results.removeAllViews();
        page.clearFooter();
        busy(busy);
        Net.run(() -> from.get(() -> g == gen), (r, err) -> {
            if (g != gen || isFinishing() || isDestroyed()) {
                if (r != null) r.drop();
                return;
            }
            if (r == null) {
                results.removeAllViews();
                if (Reading.count(beside) >= 5) words(beside, false);
                else message(getString(Incoming.Unreadable.message(err, failed)), null);
                return;
            }
            r.drop();
            input.setText(r.text.length() > MAX_TEXT ? r.text.substring(0, MAX_TEXT) : r.text);
            words(input.getText().toString(), true);
        });
    }

    private void analyse(boolean user) {
        String raw = input.getText().toString();
        // only a link (what browsers share): the words of that page, not of its address
        String link = Text.menuLink(raw), url = link == null ? null : Incoming.address(link);
        if (url == null) {
            words(raw, user);
            return;
        }
        if (user) hideKeyboard();
        load(R.string.reader_loading_page, R.string.reader_page_failed, raw.replace(link, " "),
                wanted -> Incoming.link(this, url, wanted, (p, last, all) -> { }));
    }

    private void words(String raw, boolean user) {
        // hard line breaks joined, no soft hyphens: a word's place is one in this text
        final String text = Reading.plain(raw.length() > MAX_TEXT ? raw.substring(0, MAX_TEXT) : raw);
        final boolean cut = raw.length() >= MAX_TEXT;
        final int g = ++gen;
        results.removeAllViews();
        page.clearFooter();
        rows = PAGE;
        chosen.clear();
        found = new ArrayList<>();
        if (user) {
            hideKeyboard();
            restoreTicks = null;                      // a new search has its default ticks
            ticksChanged = false;
        }
        if (Text.clean(text).isEmpty()) {
            if (user) Toast.makeText(this, R.string.text_words_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        busy(R.string.loading);
        if (Lexicon.grammar() == null) return;        // (the lists come: onCreate looks again then)
        final String enLevel = store.myLevel(Lang.EN), deLevel = store.myLevel(Lang.DE), filter = shownLevel;
        // a long text has thousands of words, each looked up in several lists: not on the main thread (an ANR)
        new Thread(() -> {
            Lang l = TextWords.detect(text, Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
            String my = filter != null ? filter : l == Lang.DE ? deLevel : enLevel;
            List<TextWords.Item> all = l == null ? null
                    : new TextWords(l, Lexicon.levels(l), Lexicon.words(l), Lexicon.nouns(), Lexicon.dict(l)).find(text, my, null);
            runOnUiThread(() -> {
                if (g != gen || isFinishing() || isDestroyed()) return;
                results.removeAllViews();
                lang = l;
                if (l == null) {
                    message(getString(R.string.text_words_language), getString(R.string.text_words_language_hint));
                    return;
                }
                // saved words are left out here, on the main thread, where the notebook is changed
                Notebook nb = Store.notebook(this);
                List<TextWords.Item> fresh = new ArrayList<>();
                for (TextWords.Item i : all) if (!nb.isSaved(l, i.word)) fresh.add(i);
                found = fresh;
                foundText = text;
                foundCut = cut;
                if (restoreTicks != null) {
                    for (TextWords.Item i : found) if (restoreTicks.contains(i.word)) chosen.add(i.word);
                } else {
                    // the most useful words first (TextWords' order), those with a meaning: the others are
                    // looked up online and ticked by the learner if wanted
                    for (TextWords.Item i : found) {
                        if (chosen.size() >= DEFAULT_TICKS) break;
                        if (!meaningOf(i.word).isEmpty()) chosen.add(i.word);
                    }
                }
                restoreTicks = null;
                render(my);
            });
        }, "text-words").start();
    }

    /** "Loading…" as on the other screens: a quiet line where the result comes. */
    private void busy(int what) {
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(what);
        results.addView(t, Page.full(ui.dp(10), 0));
    }

    private void message(String title, String hint) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 18));
        b.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(title);
        b.addView(t);
        if (hint != null) {
            TextView h = ui.text(14, ui.sub, Ui.REGULAR);
            h.setText(hint);
            h.setLineSpacing(0, 1.2f);
            b.addView(h, Page.full(ui.dp(6), 0));
        }
        results.addView(b, Page.full(ui.dp(10), 0));
    }

    private void render(String my) {
        results.removeAllViews();
        page.clearFooter();
        // "German text · My level:" A1 A2 B1 B2 C1
        TextView head = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        head.setText(getString(R.string.text_lang_level, lang.label));
        Ui.heading(head);
        results.addView(head, Page.full(ui.dp(10), ui.dp(4)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (String lv : LEVELS) {
            boolean on = lv.equals(my);
            TextView t = ui.text(14, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            t.setText(lv);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(48));                // a finger-sized target
            t.setMinWidth(ui.dp(52));
            t.setBackground(ui.ripple(on ? ui.round(ui.accent, 19) : ui.outline(ui.surface, ui.line, 19), 19));
            t.setSelected(on);
            t.setContentDescription(getString(R.string.text_level_desc, lv, Levels.name(lv)));
            t.setOnClickListener(v -> {
                // only what this list shows: the learner's level (Learn, the Reader, Scan) stays as it is
                shownLevel = lv.equals(store.myLevel(lang)) ? null : lv;
                // the learner's own ticks stay; untouched, the new list has its own default ticks
                restoreTicks = ticksChanged ? new ArrayList<>(chosen) : null;
                analyse(false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            row.addView(t, lp);
        }
        hs.addView(row);
        results.addView(hs, Page.full(0, ui.dp(10)));
        if (foundCut) {
            TextView part = ui.text(13, ui.sub, Ui.REGULAR);
            part.setText(getString(R.string.text_words_cut, MAX_TEXT));
            part.setLineSpacing(0, 1.2f);
            results.addView(part, Page.full(0, ui.dp(8)));
        }

        if (found.isEmpty()) {
            message(getString(R.string.text_words_none), getString(R.string.text_words_none_hint));
            return;
        }
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView count = ui.lines(2, 15, ui.text, Ui.MEDIUM);
        count.setText(getResources().getQuantityString(R.plurals.new_words_found, found.size(), found.size()));
        bar.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView all = ui.text(14, ui.accent, Ui.MEDIUM);
        all.setGravity(Gravity.CENTER);
        all.setMinHeight(ui.dp(48));
        all.setPadding(ui.dp(12), 0, ui.dp(4), 0);
        all.setBackground(ui.ripple(null, 0));
        bar.addView(all);
        results.addView(bar, Page.full(0, ui.dp(4)));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(ui.round(ui.surface, 18));
        List<CheckBox> boxes = new ArrayList<>();
        // rows of words with no meaning in the built-in dictionary: their meaning line, filled in online
        java.util.Map<String, TextView> missing = new java.util.LinkedHashMap<>();
        TextView save = ui.pill("", true);
        Runnable update = () -> {
            save.setText(chosen.isEmpty() ? getString(R.string.choose_words) : getResources().getQuantityString(R.plurals.save_n_words, chosen.size(), chosen.size()));
            save.setEnabled(!chosen.isEmpty());
            all.setText(chosen.size() == found.size() ? R.string.select_none : R.string.select_all);
        };
        final java.util.Set<Lang> langs = store.shownTranslations();
        for (TextWords.Item item : found.subList(0, Math.min(rows, found.size()))) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(ui.dp(8), ui.dp(8), 0, ui.dp(8));
            r.setMinimumHeight(ui.dp(56));
            r.setBackground(ui.ripple(null, 0));
            CheckBox cb = new CheckBox(this);
            cb.setChecked(chosen.contains(item.word));
            cb.setButtonTintList(ColorStateList.valueOf(ui.accent));
            cb.setClickable(false);
            cb.setFocusable(false);
            cb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            boxes.add(cb);
            r.addView(cb);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            // the word, small behind it its level and how often it comes: one text, so nothing is cut with a large font
            android.text.SpannableStringBuilder named = new android.text.SpannableStringBuilder(item.word);
            if (item.level != null) small(named, item.level, ui.accent);
            if (item.count > 1) small(named, getString(R.string.times_n, item.count), ui.sub);
            TextView w = ui.text(16, ui.text, Ui.MEDIUM);
            w.setText(named);
            texts.addView(w);
            // English and Persian on their own lines (mixed in one line, the directions get mixed up)
            String meaning = Shown.meaning(meaningOf(item.word), lang, langs);
            boolean lookUp = meaning.isEmpty() && missing.size() < LOOK_UP && online();
            if (!meaning.isEmpty() || lookUp) {
                TextView m = ui.text(14, ui.sub, Ui.REGULAR);
                m.setMaxLines(2);
                m.setEllipsize(android.text.TextUtils.TruncateAt.END);
                m.setText(meaning.isEmpty() ? getString(R.string.word_looking_up) : meaning);
                Ui.bidi(m);
                texts.addView(m, Page.full(ui.dp(2), 0));
                if (lookUp) missing.put(item.word, m);
            }
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            tp.leftMargin = ui.dp(4);
            r.addView(texts, tp);
            if (Speech.canSpeak(lang)) r.addView(ui.speakButton(item.word, lang), ui.speakParams());
            r.setContentDescription(android.text.TextUtils.concat(Ui.in(lang, item.word), item.level == null ? "" : ", " + item.level,
                    meaning.isEmpty() ? "" : ". ", Ui.marked(meaning)));
            // TalkBack hears the row as a check box, ticked or not (the box itself is hidden from it)
            r.setAccessibilityDelegate(checkable(cb));
            r.setOnClickListener(v -> {
                if (!chosen.remove(item.word)) chosen.add(item.word);
                ticksChanged = true;
                cb.setChecked(chosen.contains(item.word));
                Feel.tick(v);
                update.run();
            });
            final Lang wordLang = lang;
            View.OnClickListener open = Ui.once(v -> startActivity(MainActivity.internal(this).putExtra(MainActivity.EXTRA_TEXT, item.word)
                    .putExtra(MainActivity.EXTRA_LANG, wordLang.code).putExtra(MainActivity.EXTRA_MEANING, meaning)));         // Back comes back to the list
            android.widget.ImageButton arrow = ui.iconButton(Icons.Kind.CHEVRON, ui.sub, Said.with(this, R.string.text_words_open, lang, item.word));
            arrow.setOnClickListener(open);
            r.addView(arrow, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(48)));
            r.setOnLongClickListener(v -> {
                open.onClick(v);
                return true;
            });
            list.addView(r);
        }
        all.setOnClickListener(v -> {
            boolean selectAll = chosen.size() != found.size();
            ticksChanged = true;
            chosen.clear();
            if (selectAll) for (TextWords.Item i : found) chosen.add(i.word);
            for (int i = 0; i < boxes.size(); i++) boxes.get(i).setChecked(selectAll);
            update.run();
        });
        results.addView(list, Page.full());
        if (rows < found.size()) {
            TextView m = ui.pill(getString(R.string.show_more_words, Math.min(PAGE, found.size() - rows)), false);
            m.setOnClickListener(v -> {
                rows += PAGE;
                gen++;                                // the meanings still being looked up go on for the new rows
                render(my);
            });
            results.addView(m, Page.full(ui.dp(12), 0));
        }
        TextView tip = ui.text(12, ui.sub, Ui.REGULAR);
        tip.setText(chosen.isEmpty() ? R.string.text_words_tip_none : R.string.text_words_tip);   // none ticked: not "are ticked"
        tip.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), 0);
        results.addView(tip);
        save.setOnClickListener(v -> chooseFolder());
        // always in sight, however long the list is
        save.setMinHeight(ui.dp(52));
        page.footer().addView(save, Page.full());
        update.run();
        lookUp(missing);
    }

    /** {@code t} smaller and in {@code color} at the end of {@code b}. */
    private static void small(android.text.SpannableStringBuilder b, String t, int color) {
        b.append("  ");
        int from = b.length();
        b.append(t);
        b.setSpan(new android.text.style.RelativeSizeSpan(0.75f), from, b.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new android.text.style.ForegroundColorSpan(color), from, b.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** The word's meaning: the built-in dictionary's, else the one found online here; "" for none. */
    private String meaningOf(String word) {
        Dict dict = lang == null ? null : Lexicon.dict(lang);
        String m = dict == null ? "" : dict.summary(word);
        if (!m.isEmpty() || lang == null) return m;
        String o = online.get(lang.code + ":" + word);
        return o == null ? "" : o;
    }

    private boolean online() {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        return cm != null && cm.getActiveNetwork() != null;
    }

    /**
     * The meanings of the words the built-in dictionary lacks ("Anwohner"), one by one from the translation
     * service while the list is open, each shown in its row as it comes; dropped when the list is made anew.
     */
    private void lookUp(java.util.Map<String, TextView> rows) {
        if (rows.isEmpty()) return;
        final int g = gen;
        final Lang l = lang;
        final List<String> words = new ArrayList<>(rows.keySet());
        int service = store.service();
        new Thread(() -> {
            Engine engine = new Engine(Engine.NET);
            try {
                int failures = 0;
                for (String w : words) {
                    if (g != gen) return;
                    String m = "";
                    Engine.How how = new Engine.How();
                    try {
                        Lookup found = engine.translate(w, l, service, System.currentTimeMillis(), how);
                        if (!LookupFlow.noMeaning(found)) m = Notebook.summary(found);
                        failures = 0;
                    } catch (Engine.Failure e) {
                        if (e.offline || ++failures >= 3) m = null;      // no more this time
                    } catch (RuntimeException e) {
                        // an answer that could not be handled: this word stays without a meaning
                    }
                    final String meaning = m;
                    // no more lookups this time: every word still waiting says so (not "Looking it up…" for good)
                    final List<String> rest = m == null ? new ArrayList<>(words.subList(words.indexOf(w), words.size()))
                            : java.util.Collections.singletonList(w);
                    runOnUiThread(() -> {
                        if (g != gen || isFinishing() || isDestroyed()) return;
                        if (meaning == null || meaning.isEmpty()) {
                            for (String x : rest) {
                                TextView row = rows.get(x);
                                if (row != null) row.setText(R.string.word_not_found_short);
                            }
                            return;
                        }
                        // (one that may be wrong still is shown, but a card gets its meaning later)
                        if (!how.open) online.put(l.code + ":" + w, meaning);
                        TextView row = rows.get(w);
                        if (row != null) {
                            String said = Shown.meaning(meaning, l, store.shownTranslations());
                            row.setText(said);
                            Ui.bidi(row);
                            // a screen reader reads the meaning found too
                            View r = (View) row.getParent().getParent();
                            if (r != null && r.getContentDescription() != null)
                                r.setContentDescription(android.text.TextUtils.concat(r.getContentDescription(), ". ", Ui.marked(said)));
                        }
                    });
                    if (m == null) break;
                }
            } finally {
                engine.shutdown();
            }
        }, "text-words-meanings").start();
    }

    /** A row that TalkBack reads as a check box with the state of {@code cb}. */
    static View.AccessibilityDelegate checkable(CheckBox cb) {
        return new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(CheckBox.class.getName());
                info.setCheckable(true);
                info.setChecked(cb.isChecked());
            }

            @Override public void onInitializeAccessibilityEvent(View host, android.view.accessibility.AccessibilityEvent event) {
                super.onInitializeAccessibilityEvent(host, event);
                event.setClassName(CheckBox.class.getName());     // a tap is announced as "checked" / "not checked"
                event.setChecked(cb.isChecked());
            }
        };
    }

    private void chooseFolder() {
        if (chosen.isEmpty()) return;
        Notebook nb = Store.notebook(this);
        String suggested = getString(R.string.text_folder_name, DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date()));
        FolderPicker.choose(this, ui, nb, getString(R.string.save_to), suggested, this::save);
    }

    private void save(String folder) {
        Notebook nb = Store.notebook(this);
        List<String> words = new ArrayList<>(chosen);
        int added = nb.saveAll(lang, words, this::meaningOf, folder, System.currentTimeMillis(), false);
        // each word keeps the first sentence of the text it is in (review "In a sentence"); one file write
        java.util.Map<String, Integer> where = new java.util.HashMap<>();
        for (TextWords.Item i : found) where.put(i.word, i.at);
        for (String w : words) {
            Notebook.Card c = nb.get(lang, w);
            Integer at = where.get(w);
            if (c == null || !c.saved || !c.example.isEmpty()) continue;
            String s = at == null || at < 0 ? "" : Reading.sentenceAt(foundText, at, lang);
            if (s.isEmpty()) s = Reading.sentenceWith(foundText, w, lang);
            if (!s.isEmpty()) {
                c.example = s;
                c.exampleTr = "";
            }
        }
        nb.save();
        Backfill.start(this);                         // words the built-in dictionary does not have
        Toast.makeText(this, getResources().getQuantityString(R.plurals.saved_n_words, added, added), Toast.LENGTH_LONG).show();
        analyse(false);
    }
}
