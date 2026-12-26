package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The small translation panel the bubble, the widget and the text menu open over the current app: it takes
 * the copied (or sent) text, shows it in the two other languages (saved words and the built-in dictionary at
 * once, then the translation service), and offers the language to read it as, Save, listen, copy and "Open
 * in Trilingo". The word looked up goes into Recent, as in the app. Tap outside or Back to close.
 */
public class BubbleActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ui ui;
    private Store store;
    private History history;
    private Engine engine;
    /** The app-wide voice ({@link Speech}) has answered: the speakers can be shown (for its languages). */
    private boolean voiceAnswered;
    /** The translation shown, so it gets its speakers once the voice has answered. */
    private Lookup shown;
    /** Its heading when not "From German" (null: that one). */
    private String shownHead;
    /** What was changed in the typed text ("Showing results for Müll"), or null; and the words offered for it. */
    private String note;
    private List<String> offers = new ArrayList<>();
    private EditText input;
    private ProgressBar busy;
    private LinearLayout results;
    private boolean readClipboard;
    /** From the widget's search bar: type a word here (what is copied is not read in). */
    static final String EXTRA_TYPE = "type";
    /** From a word on the widget: its translation right here, over the home screen. */
    static final String EXTRA_WORD = "word";
    /** With {@link #EXTRA_WORD}: the language the word is in (its code); none: found out from the word. */
    static final String EXTRA_LANG = "lang";
    private volatile int generation;
    private final Runnable typed = () -> translate(false);
    /** The language the text is read as (the chip in the header); null: found out from the text. */
    private Lang forced;
    /**
     * The text a language came with (a widget's row: "Gift" in German); null when chosen on the chip. A language
     * sent with a word is for that word: what is typed next is read in any language again.
     */
    private String forcedFor;
    /** What was looked up before the line of the other word was tapped ({@link #other}): text, language, {@link #forcedFor}; for Back. */
    private String[] before;
    private TextView langChip;
    private ImageButton star;
    /** The text {@link #shown} was looked up for, and the lookup last kept in Recent. */
    private String shownFor;
    private Lookup kept;
    /** A result left on screen for a moment while typing is kept in Recent, as the app keeps it. */
    private final Runnable keepIdle = this::keepShown;
    private int keyboardRequest;
    private boolean keyboardUp;
    /** The word last taken out of the saved words with the star: a second tap on it puts it back as it was. */
    private Notebook.Removed unsaved;
    /** The same when only one meaning was taken off. */
    private Notebook.Meaning unsavedMeaning;
    /** What was looked up when it was taken out ({@link MainActivity#starKey}). */
    private String unsavedFor = "";
    /** The folder list or the question the star opened, closed with the window. */
    private android.app.AlertDialog folderDialog;
    /** The whole of a text longer than a lookup takes (the field has its start), its lines kept; or null. */
    private String whole;
    private boolean settingText;
    /** The one link of the text in the field ({@link Text#menuLink}): for the Reader, not translated; or null. */
    private String link;
    /** The choices the result was drawn with (languages shown), and the look of the window. */
    private String drawnWith = "";
    private int themeAtStart, scaleAtStart;
    private long openedAt;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        store = new Store(this);
        memory = new AnswerDisk.Use(this, store);
        themeAtStart = store.look();
        scaleAtStart = store.textScale();
        history = Store.history(this);
        engine = new Engine(Engine.NET);
        engine.fallback = OnDevice::translate;      // no service answers: translated on the phone, if its models are there
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        Lexicon.load(this, null);

        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0x66000000);
        // (the bubble goes when the window comes: the second tap of a double tap on it is not one outside the window)
        openedAt = android.os.SystemClock.uptimeMillis();
        scrim.setOnClickListener(v -> {
            if (android.os.SystemClock.uptimeMillis() - openedAt > 500) finish();
        });
        scrim.setContentDescription(getString(R.string.close));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 24));
        card.setPadding(ui.dp(18), ui.dp(8), ui.dp(8), ui.dp(18));
        card.setClickable(true);                         // taps inside do not close the panel
        card.setElevation(ui.dp(8));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        // the language to read the text as: Auto, English, German, Persian (a word such as "Gift", "also" or
        // "Rock" is in more than one)
        langChip = ui.line(13, ui.accent, Ui.MEDIUM);
        langChip.setGravity(Gravity.CENTER_VERTICAL);
        langChip.setBackground(ui.ripple(ui.round(ui.accentSoft, 16), 16));
        langChip.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        langChip.setOnClickListener(v -> {
            forced = forced == null ? Lang.EN : forced == Lang.EN ? Lang.DE : forced == Lang.DE ? Lang.FA : null;
            forcedFor = null;                    // chosen here: kept for what is typed next
            showLang();
            handler.removeCallbacks(typed);
            translate(false);
        });
        // a finger-sized target (48dp), the chip drawn 36dp high inside it
        langChip.setMinHeight(ui.dp(48));
        langChip.setBackground(ui.touchInset(ui.ripple(ui.round(ui.accentSoft, 16), 16), 0, 6));
        if (saved != null) {
            forced = Lang.of(saved.getString("forced"));                   // the language chosen stays on a turn
            forcedFor = saved.getString("forcedFor");
            before = saved.getStringArray("before");
        }
        showLang();
        head.addView(langChip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        // Save, as the app's star: a word looked up over another app goes into the saved words at once
        star = ui.iconButton(Icons.Kind.STAR, ui.sub, getString(R.string.save_word));
        star.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        star.setOnClickListener(v -> toggleSave());
        star.setVisibility(View.GONE);
        head.addView(star, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton paste = ui.iconButton(Icons.Kind.PASTE, ui.sub, getString(R.string.paste));
        paste.setOnClickListener(v -> {
            String t = clipboard();
            if (t.isEmpty()) Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show();
            else setText(t);
        });
        paste.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(paste, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton close = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.close));
        close.setOnClickListener(v -> finish());
        close.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(close, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(head);

        input = new EditText(this);
        input.setId(R.id.bubble_input);
        // from the widget's search bar nothing copied is read: "Type a word", as in the app
        input.setHint(getIntent() != null && getIntent().getBooleanExtra(EXTRA_TYPE, false) ? R.string.input_hint : R.string.bubble_hint_input);
        input.setHintTextColor(ui.sub);
        input.setTextColor(ui.text);
        ui.textSize(input, 19);
        input.setMaxLines(3);
        input.setHorizontallyScrolling(false);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setBackground(ui.outline(ui.bg, ui.line, 14));
        input.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        Ui.bidi(input);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (!settingText) whole = null;     // typed on: no longer the text that was cut
                generation++;       // an answer still on its way is for the text before
                handler.removeCallbacks(typed);
                handler.removeCallbacks(keepIdle);
                handler.postDelayed(typed, 450);
            }
        });
        input.setOnEditorActionListener((v, id, ev) -> {
            handler.removeCallbacks(typed);
            translate(true);
            return true;
        });
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.rightMargin = ui.dp(10);
        card.addView(input, ip);

        busy = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        busy.setIndeterminate(true);
        busy.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        busy.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(4));
        bp.rightMargin = ui.dp(10);
        card.addView(busy, bp);

        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        // the results scroll: copied paragraphs, or synonyms in two languages with the keyboard up, made the
        // card taller than the screen and cut off its end and "Open in Trilingo" (its weight lets it shrink to
        // the room left; it is as tall as its content otherwise)
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(results, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView open = ui.pill(getString(R.string.open_in_app), false);
        open.setMinHeight(ui.dp(48));
        open.setOnClickListener(v -> {
            String t = Text.clean(input.getText().toString()), link = Text.menuLink(all()), words = link == null ? all() : Text.withoutLinks(all());
            // read as chosen here (a language sent with a word: only for that word)
            Lang l = forced != null && (forcedFor == null || forcedFor.equals(t)) ? forced : null;
            Intent go = link != null && !Text.hasLetter(words) ? DoorActivity.read(this, link) : DoorActivity.word(this, words, l);
            // the meaning chosen here is the one the page opens with (also when nothing is kept in Recent)
            if (link == null && shown != null && !shown.sense.isEmpty() && t.equals(shownFor))
                go.putExtra(MainActivity.EXTRA_LANG, shown.source.code).putExtra(MainActivity.EXTRA_MEANING, Notebook.summary(shown));
            startActivity(go);
            finish();
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.topMargin = ui.dp(12);
        op.rightMargin = ui.dp(10);
        card.addView(open, op);

        int side = ui.sidePadding(560, 12);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        cp.setMargins(side, ui.dp(48), side, ui.dp(16));     // some of the screen above stays, to tap and close
        scrim.addView(card, cp);
        setContentView(scrim);
        Feel.appear(card);
        if (saved == null) showWord(getIntent());
        else readClipboard = saved.getBoolean("read", true);      // turned: what was typed stays, the clipboard is not read over it

        Speech.whenReady(this, voiceReady);
    }

    /** The text as a whole: what is in the field, or the longer one it has the start of. */
    private String all() {
        if (whole != null) return whole;
        String typed = input.getText().toString();
        return Text.tooLong(typed) ? Text.forReader(typed) : Text.clean(typed);
    }

    /** Over a rotation: the long text the field has the start of. */
    @Override public Object onRetainNonConfigurationInstance() {
        return whole;
    }

    @Override protected void onRestoreInstanceState(Bundle saved) {
        super.onRestoreInstanceState(saved);      // (the field gets its text back, as if it were typed)
        Object kept = getLastNonConfigurationInstance();
        whole = kept instanceof String ? (String) kept : null;
        if (saved.getBoolean("stays")) OnPhone.stayNow(input.getText().toString());
    }

    /** Opened again after a while: in the look and the languages chosen in Settings meanwhile. */
    @Override protected void onResume() {
        super.onResume();
        if (store.look() != themeAtStart || store.textScale() != scaleAtStart) recreate();
        else if (shown != null && !drawnWith.equals(String.valueOf(store.shownTranslations()))) show(shown, shownHead);
    }

    /** Kept, so that a closed panel can be taken off the voice's waiting list. */
    private final Runnable voiceReady = () -> {
        if (isDestroyed()) return;
        voiceAnswered = true;
        if (shown != null) show(shown, shownHead);
    };

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readClipboard = false;               // opened again from the bubble: read what is copied now
        openedAt = android.os.SystemClock.uptimeMillis();
        // new text from outside is read anew (a language chosen for "Gift" is not the one of the next word)
        boolean wasForced = forced != null;
        forced = null;
        forcedFor = null;
        before = null;
        showLang();
        boolean word = intent != null && intent.getStringExtra(EXTRA_WORD) != null;
        showWord(intent);
        // the text on screen read as "Auto" says now (when the clipboard brings nothing new, it stays)
        // (not kept in Recent for that: the learner came to type or paste something else)
        if (wasForced && !word && input.length() > 0) translate(false);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (forced != null) out.putString("forced", forced.code);
        if (forcedFor != null) out.putString("forcedFor", forcedFor);
        if (before != null) out.putStringArray("before", before);
        out.putBoolean("read", readClipboard);
        out.putBoolean("stays", OnPhone.stays(all()));
    }

    /** A word sent from the widget is translated at once (and what is copied is not read in), in its language if sent. */
    private void showWord(Intent it) {
        String w = it == null ? null : it.getStringExtra(EXTRA_WORD);
        if (w == null || Text.clean(w).isEmpty()) return;
        readClipboard = true;
        Lang l = Lang.of(it.getStringExtra(EXTRA_LANG));
        if (l != null) {
            forced = l;
            forcedFor = Text.clean(w);
            showLang();
        }
        setText(w);
    }

    /** Android 10+ lets an app read the clipboard only while its window has focus. */
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || readClipboard) return;
        readClipboard = true;
        boolean typing = getIntent() != null && getIntent().getBooleanExtra(EXTRA_TYPE, false);
        String t = typing ? "" : clipboard();
        if (!t.isEmpty() && !Text.clean(Text.joined(t)).equals(Text.clean(input.getText().toString()))) setText(t);
        else if (t.isEmpty() && (typing || input.getText().length() == 0)) {
            if (typing) input.selectAll();
            openKeyboard();
        }
    }

    /**
     * Opens the keyboard, asking again for a few seconds until it is up (Android 8 left the field with a
     * cursor and no keyboard after one implicit request); once it was up, closing it is the user's choice.
     */
    private void openKeyboard() {
        input.requestFocus();
        int req = ++keyboardRequest;
        keyboardUp = false;
        // on the screen's handler: cleared with the screen (onDestroy), also on a turn
        for (int ms : new int[]{0, 300, 800, 1500, 2500, 4000}) handler.postDelayed(() -> askKeyboard(req), ms);
    }

    private void askKeyboard(int req) {
        if (isFinishing() || isDestroyed() || req != keyboardRequest || keyboardUp || !input.hasFocus()) return;
        if (keyboardVisible()) {
            keyboardUp = true;
            return;
        }
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.showSoftInput(input, 0);
    }

    private boolean keyboardVisible() {
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsets wi = input.getRootWindowInsets();
            return wi != null && wi.isVisible(android.view.WindowInsets.Type.ime());
        }
        View root = getWindow().getDecorView();
        android.graphics.Rect r = new android.graphics.Rect();
        root.getWindowVisibleDisplayFrame(r);
        int h = root.getRootView().getHeight();
        return h > 0 && h - r.bottom > h / 5;
    }

    /** The language chip: "Auto ▾" or the language chosen. */
    private void showLang() {
        String name = forced == null ? getString(R.string.auto) : forced.label;
        langChip.setText(name + " \u25BE");
        langChip.setContentDescription(getString(R.string.bubble_lang_desc, name));
    }

    @Override protected void onPause() {
        super.onPause();
        // closed (Back, a tap outside, the close button, Home): the word on screen goes into Recent
        if (isFinishing()) keepShown();
    }

    @Override protected void onStop() {
        super.onStop();
        // left without closing (another app came over it): kept too, as the app keeps a word it is left on
        keepShown();
    }

    @Override protected void onDestroy() {
        if (folderDialog != null && folderDialog.isShowing()) folderDialog.dismiss();   // not a leaked window
        handler.removeCallbacksAndMessages(null);
        generation++;
        engine.shutdown();
        Speech.cancel(voiceReady);
        Speech.stop();
        super.onDestroy();
    }

    private String clipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        try {
            ClipData clip = cm != null ? cm.getPrimaryClip() : null;
            if (clip != null && sensitive(clip.getDescription())) return "";      // a password: not read in, not sent
            CharSequence cs = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0).coerceToText(this) : null;
            String t = cs == null ? "" : Text.forReader(cs.toString());
            return Text.collapse(t).isEmpty() ? "" : t;
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Copied text the copying app marked as sensitive (a password, a code; Android 13+ hides it too). */
    private static boolean sensitive(android.content.ClipDescription d) {
        if (d == null) return false;
        android.os.PersistableBundle extras = d.getExtras();          // API 24
        // ClipDescription.EXTRA_IS_SENSITIVE (API 33); password managers set the same key on older Android too
        return extras != null && extras.getBoolean("android.content.extra.IS_SENSITIVE", false);
    }

    /** Looks up a text from outside or a word offered: as one line, its start when it is longer than a lookup takes. */
    private void setText(String raw) {
        String t = Text.joined(raw);
        settingText = true;
        input.setText(Text.clean(t));
        settingText = false;
        whole = Text.tooLong(t) ? Text.forReader(raw) : null;
        input.setSelection(input.getText().length());
        handler.removeCallbacks(typed);
        translate(true);
    }

    private void translate(boolean save) {
        translate(save, false);
    }

    /** {@code online}: the text was translated on the phone and stayed there, and is to be sent now. */
    private void translate(boolean save, boolean online) {
        // a reading still waiting to be kept is not kept: another one takes its place now (the chip, Search)
        handler.removeCallbacks(keepIdle);
        final String field = Text.clean(input.getText().toString());
        if (forcedFor != null && !forcedFor.equals(field)) {
            forced = null;                       // the language sent with a word: not for what is typed after it
            forcedFor = null;
            showLang();
        }
        int g = ++generation;
        // the address of a page (often a private one) is not sent to a translator: what a message says beside it is
        link = Text.menuLink(all());
        final String typed = link == null ? field : Text.clean(Text.withoutLinks(all()));
        if (link != null && !Text.hasLetter(typed)) {
            busy.setVisibility(View.INVISIBLE);
            message(getString(R.string.bubble_link));
            return;
        }
        // the same reading and the same decisions as on the main screen ({@link LookupRun}); "" for no text
        LookupRun run = new LookupRun(home, new Shown(g, field, save), engine, store.service(), typed, Text.fitting(forced, typed));
        // a word sent or opened as it is written: "rücken" is the verb here, not der Rücken
        run.exact = forced == Lang.DE && typed.equals(forcedFor) && Lexicon.resolver().small.ownReading(typed);
        run.online = online;
        lookup = run;
        note = null;
        offers = new ArrayList<>();
        if (run.begin()) Net.POOL.execute(run::ask);
    }

    /** The lookup of the text in the field. */
    private LookupRun lookup;
    /** The phone's memory of looked-up words, apart from Recent. */
    private AnswerDisk.Use memory;

    /** What the window has at hand for a lookup. */
    private final LookupRun.Home home = new LookupRun.Home() {
        @Override public WordCheck.Lists lists() {
            return Lexicon.LISTS;
        }

        @Override public void awaitLists() {
            Lexicon.await(4000);
        }

        @Override public History history() {
            return history;
        }

        @Override public Lookup remembered(String word, String typed, Lang known) {
            return memory.find(word, typed, known);
        }

        @Override public boolean outdated(Lookup l) {
            return memory.old(l);
        }

        @Override public void forget(Lookup l) {
            history.remove(l);
            memory.forget(l);
        }

        @Override public Lookup fetched(String query, Lang chosen) {
            return null;
        }

        @Override public boolean stale(String query) {
            return store.stale(query);
        }

        @Override public boolean online() {
            return LookupFlow.online(BubbleActivity.this);
        }

        @Override public boolean noInternet(Engine.Failure x) {
            return LookupFlow.noInternet(BubbleActivity.this, x);
        }

        @Override public long time() {
            return System.currentTimeMillis();
        }
    };

    /** The window, for one lookup: what an older one brings is not shown. */
    private final class Shown implements LookupRun.Screen {
        private final int g;
        private final String field;
        /** Not typed here (copied, a word tapped, Search): into Recent at once. */
        private final boolean save;

        Shown(int g, String field, boolean save) {
            this.g = g;
            this.field = field;
            this.save = save;
        }

        @Override public boolean wanted() {
            return g == generation;                 // typed on meanwhile: given up, the thread is free for the new text
        }

        @Override public void post(Runnable r) {
            handler.post(() -> {
                if (g == generation && !isFinishing()) r.run();
            });
        }

        @Override public void busy(boolean on) {
            busy.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        }

        @Override public void show(Lookup l, boolean detected, boolean corrected, boolean update) {
            if (update) LookupFlow.replaced(BubbleActivity.this, shown, l);
            if (MainActivity.echoes(l)) {
                message(getString(R.string.bubble_unknown));
                return;
            }
            Resolver.Prepared prep = lookup.prep;
            // read as another word before it was looked up (mude → müde), or its answer is another word's (anzeihen → anziehen)
            boolean read = corrected && prep.corrected && Text.key(l.query).equals(Text.key(prep.text));
            note = read ? getString(R.string.showing_results_for) + " " + l.query : null;
            String offer = corrected ? null : l.hasSuggestion() ? l.suggestion : prep.hint;
            offers = offer == null ? new ArrayList<>() : java.util.Collections.singletonList(offer);
            BubbleActivity.this.show(l, corrected && !read ? getString(R.string.showing_results_for) + " " + l.query : null, field);
        }

        @Override public void guess(Lookup l, List<String> words, boolean detected, boolean update) {
            note = null;
            offers = words;
            // (a heading of its own: not a word to save)
            BubbleActivity.this.show(l, getString(R.string.unknown_guess_note), field);
        }

        @Override public void near(Lookup l, boolean detected, int why, boolean base) {
            note = null;
            offers = new ArrayList<>();
            BubbleActivity.this.show(l, base ? getString(R.string.form_of, Text.clean(l.query), l.source.label)
                    : getString(why == LookupRun.GUESS_OFFLINE ? R.string.offline_closest : why == LookupRun.GUESS_NOTHING
                    ? R.string.service_nothing_closest : R.string.service_closest) + " " + l.query, field);
        }

        @Override public void unknown(String word, List<String> words) {
            BubbleActivity.this.unknown(word, words);
        }

        @Override public void failed(Engine.Failure x, Resolver.Prepared prep) {
            if (x != null && x.stays) {
                message(getString(R.string.stays_on_phone));
                TextView go = ui.pill(getString(R.string.translate_online), false);
                go.setOnClickListener(Ui.once(v -> translate(true, true)));
                results.addView(go, offeredAt());
                return;
            }
            String m = getString(LookupFlow.why(BubbleActivity.this, x));
            String parts = LookupFlow.partsOf(prep, store.shownTranslations());
            message(parts.isEmpty() ? m : m + "\n\n" + getString(R.string.parts_known, parts));
        }

        @Override public void stillOnPhone(Engine.Failure x) {
            Toast.makeText(BubbleActivity.this, LookupFlow.why(BubbleActivity.this, x), Toast.LENGTH_SHORT).show();
        }

        @Override public void noWords(boolean digits) {
            results.removeAllViews();
            shown = null;
            showStar();
            if (digits) message(getString(R.string.only_numbers));
        }

        @Override public void save(Lookup l) {
            handler.removeCallbacks(keepIdle);
            if (l == null) return;
            if (save) keep(l);
            else handler.postDelayed(keepIdle, 2000);   // while the word is typed: once it has stayed a moment
        }

        @Override public void fresh(String query) {
            store.fresh(query);
            // (an answer still to be kept is written as a new one)
            if (kept == shown) memory.fresh(query);
        }

        @Override public void open(String query) {
            store.open(query);
            memory.open(query);
        }
    }

    private void keep(Lookup l) {
        kept = l;
        memory.keep(l);
        if (!store.saveHistory() || l.hasSuggestion() || Answers.nounKept(history, l, Lexicon::germanCase)) return;
        history.add(l.withTime(System.currentTimeMillis()));
        WidgetProvider.updateAll(this);
    }

    /**
     * The result on screen into Recent, once: only a lookup of the whole text now in the field (not of a
     * half-typed word still being looked up), not a "Did you mean" and not a base form shown for an
     * inflected word.
     */
    private void keepShown() {
        handler.removeCallbacks(keepIdle);
        if (shown == null || shown == kept || shownHead != null || input == null) return;
        if (!Text.clean(input.getText().toString()).equals(shownFor)) return;
        keep(shown);
    }

    /** The star: shown for a result that can be saved, filled when its word is saved. */
    private void showStar() {
        if (star == null) return;
        SaveAs as = shown == null || shown.hasSuggestion() || shownHead != null ? null : saveAs(shown);
        star.setVisibility(as == null ? View.GONE : View.VISIBLE);
        if (as == null) return;
        boolean saved = Store.notebook(this).has(as);
        star.setImageDrawable(Icons.of(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, saved ? ui.accent : ui.sub));
        String d = getString(saved ? R.string.unsave_word : R.string.save_word);
        star.setContentDescription(d);
        star.setTooltipText(d);
    }

    /** What a lookup is saved as (a Persian word as the German or English one), as on the Translate page; null for a long text. */
    private SaveAs saveAs(Lookup l) {
        return SaveAs.can(l) ? MainActivity.saveAs(this, l) : null;
    }

    /** Saves the word on screen (in a folder when there are folders), or takes it out again. */
    private void toggleSave() {
        Lookup l = shown;
        SaveAs as = l == null ? null : saveAs(l);
        if (as == null) return;
        Notebook nb = Store.notebook(this);
        if (nb.has(as)) {
            Notebook.Off off = nb.off(as);
            if (off == Notebook.Off.WORD || off == Notebook.Off.MEANING) takeOff(nb, l, as, off == Notebook.Off.MEANING);
            else folderDialog = StarQuestion.ask(this, ui, as, off == Notebook.Off.ASK_WORD ? null : () -> takeOff(nb, l, as, true),
                    () -> takeOff(nb, l, as, false));
            return;
        }
        Notebook.Removed back = unsaved;
        Notebook.Meaning meaning = unsavedMeaning;
        unsaved = null;
        unsavedMeaning = null;
        boolean again = unsavedFor.equals(MainActivity.starKey(l));
        if (again && (back != null || meaning != null && nb.giveBack(meaning))) {
            if (back != null) nb.undoRemove(back);
            keepShown();
            WidgetProvider.updateAll(this);
            Toast.makeText(this, R.string.word_saved, Toast.LENGTH_SHORT).show();
            showStar();
            Feel.pop(star);
            return;
        }
        if (nb.lacks(as)) {
            nb.addMeaning(as);
            keepShown();
            WidgetProvider.updateAll(this);
            Toast.makeText(this, getString(R.string.meaning_added, MainActivity.named(as)), Toast.LENGTH_SHORT).show();
            showStar();
            Feel.pop(star);
            return;
        }
        java.util.List<String> folders = nb.folders();
        if (folders.isEmpty()) {
            saveIn(nb, as, "");
            return;
        }
        folderDialog = FolderPicker.choose(this, ui, nb, getString(R.string.save_to), "", f -> saveIn(nb, as, f));
    }

    /** The meaning or the whole word taken out; a second tap on the star puts it back as it was (its folder, text and reviews). */
    private void takeOff(Notebook nb, Lookup l, SaveAs as, boolean one) {
        unsavedMeaning = one ? nb.takeMeaning(as) : null;
        unsaved = one ? null : nb.remove(as, System.currentTimeMillis());
        unsavedFor = MainActivity.starKey(l);
        if (unsaved != null || unsavedMeaning != null)
            Toast.makeText(this, one ? getString(R.string.meaning_unsaved, MainActivity.named(as)) : getString(R.string.bubble_unsaved), Toast.LENGTH_SHORT).show();
        WidgetProvider.updateAll(this);
        showStar();
    }

    private void saveIn(Notebook nb, SaveAs as, String folder) {
        if (isFinishing()) return;
        // the word still on screen (its online meaning may have come in while the folders were open: saved with it)
        Lookup now = shown;
        SaveAs one = now == null ? null : saveAs(now);
        if (one == null || !Notebook.Card.key(one.lang, one.word).equals(Notebook.Card.key(as.lang, as.word))) {
            showStar();                  // another word is on screen now: the star is for that one
            return;
        }
        nb.savePage(one, folder, System.currentTimeMillis());
        keepShown();                     // a saved word is in Recent too
        WidgetProvider.updateAll(this);
        Toast.makeText(this, MainActivity.savedText(this, now, one, folder), Toast.LENGTH_SHORT).show();
        showStar();
        Feel.pop(star);
    }

    /** A word that is in no dictionary: not translated; the words it may be, each a tap away. */
    private void unknown(String typed, List<String> near) {
        message(getString(R.string.unknown_word, typed));
        for (String word : near) results.addView(offered(word), offeredAt());
    }

    private void message(String m) {
        shown = null;
        showStar();
        results.removeAllViews();
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(m);
        t.setPadding(0, ui.dp(12), ui.dp(10), 0);
        results.addView(t);
        if (link != null) results.addView(reader(R.string.bubble_link_read, link), offeredAt());
    }

    /**
     * Shows {@code l}, looked up for the text {@code typed}; {@code head} (not null) in place of "From German"
     * (the base form of the typed word).
     */
    private void show(Lookup l, String head, String typed) {
        shownFor = typed;
        show(l, head);
    }

    /** As above, for the text already shown (the voice has answered: the speakers come). */
    private void show(Lookup l, String head) {
        boolean other = shown != l;
        shown = l;
        shownHead = head;
        showStar();
        results.removeAllViews();
        // a new result from its top (a long one scrolled down stayed scrolled)
        if (other && results.getParent() instanceof android.widget.ScrollView) ((android.widget.ScrollView) results.getParent()).scrollTo(0, 0);
        drawnWith = String.valueOf(store.shownTranslations());
        String all = all();
        boolean cut = link == null && Text.tooLong(all);
        if (cut) {
            TextView first = ui.text(13, ui.sub, Ui.REGULAR);
            first.setText(getString(R.string.text_cut, Text.MAX_LEN));
            first.setPadding(0, ui.dp(6), ui.dp(10), 0);
            results.addView(first);
        }
        if (note != null && head == null) {
            TextView changed = ui.text(13, ui.sub, Ui.REGULAR);
            changed.setText(note);
            Ui.bidi(changed);
            changed.setPadding(0, ui.dp(6), ui.dp(10), 0);
            results.addView(changed);
        }
        // "From German · das Wasser" with a speaker for the word itself (a German noun with its article)
        LinearLayout fromRow = new LinearLayout(this);
        fromRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView from = ui.text(13, ui.sub, Ui.MEDIUM);
        String word = SaveAs.own(l, Lexicon::germanCase).word;
        String article = head == null && l.source == Lang.DE ? articleOf(l, word) : null;
        android.text.SpannableStringBuilder fb = new android.text.SpannableStringBuilder(
                head != null ? head : getString(R.string.from_lang, l.source.label));
        if (article != null) {
            fb.append(" \u00B7 ");
            int at = fb.length();
            fb.append(article);
            fb.setSpan(new android.text.style.ForegroundColorSpan(MainActivity.articleColor(article, ui.dark)), at, fb.length(), 0);
            fb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, fb.length(), 0);
            fb.append(' ').append(Ui.in(l.source, word));
        }
        from.setText(fb);
        Ui.bidi(from);
        fromRow.addView(from, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (head == null && word != null && voiceAnswered && Speech.has(l.source)) {
            String said = article != null ? article + " " + word : word;
            ImageButton sayWord = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.speak_lang, l.source.label));
            sayWord.setOnClickListener(v -> Speech.speak(this, said, l.source));
            sayWord.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
            fromRow.addView(sayWord, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        }
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = ui.dp(6);
        fp.rightMargin = ui.dp(48);           // the speaker lines up with the translations' speakers
        if (fromRow.getChildCount() == 1) fp.rightMargin = ui.dp(10);
        results.addView(fromRow, fp);
        View also = head == null && link == null && l.source == Lang.DE ? other(l) : null;
        if (also != null) results.addView(also, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Lookup own = Text.clean(l.query).contains(" ") && l.query.length() > 40 ? null : Lexicon.dictionary(l.query, l.source, true, 0);
        // only the languages chosen in Settings (Translations shown)
        for (Lookup.Result r : l.shownIn(store.shownTranslations())) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView tag = ui.line(11, ui.langColor(r.lang), Ui.MEDIUM);
            tag.setText(r.lang.label.toUpperCase(Locale.ROOT));
            tag.setLetterSpacing(0.08f);
            texts.addView(tag);
            final String text = MainActivity.shownText(l, r);
            TextView main = ui.text(text.length() > 60 ? 16 : 20, ui.text, Ui.REGULAR);
            // a German noun with its article in its colour, as on the Translate page (Copy and Replace: the word alone, as it
            // goes into a sentence, where the article may be another)
            Nouns.Info noun = r.lang == Lang.DE ? ShownNoun.of(l, text, Lexicon.nouns()) : null;
            main.setText(Ui.in(r.lang, noun == null ? text : MainActivity.withArticle(noun, Text.clean(text), ui)));
            Ui.heading(main);
            main.setTextIsSelectable(true);
            Ui.bidi(main);
            texts.addView(main);
            View instead = link == null ? replace(r) : null;         // (the link would be gone from the text)
            java.util.List<String> more = MoreWords.of(r, own, Senses.apart(l, r, Lexicon.senses(l), own));
            if (!more.isEmpty()) {
                TextView m = ui.text(14, ui.sub, Ui.REGULAR);
                android.text.SpannableStringBuilder mb = new android.text.SpannableStringBuilder();
                for (String t : more) {
                    if (mb.length() > 0) mb.append(r.lang == Lang.FA ? "\u060C " : ", ");
                    Nouns.Info n = r.lang == Lang.DE ? ShownNoun.of(l, t, Lexicon.nouns()) : null;
                    mb.append(n == null ? t : MainActivity.withArticle(n, Text.clean(t), ui));
                }
                m.setText(Ui.in(r.lang, mb));
                Ui.bidi(m);
                texts.addView(m);
            }
            if (instead != null) texts.addView(instead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            // a speaker once the voice has answered, for each language it has (Persian too, when installed)
            if (voiceAnswered && Speech.has(r.lang)) {
                ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.speak_lang, r.lang.label));
                String said = noun == null ? r.text : spoken(noun, Text.clean(text));
                say.setOnClickListener(v -> Speech.speak(this, said, r.lang));
                say.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
                row.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            }
            ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, getString(R.string.copy_lang, r.lang.label));
            copy.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text));
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
            });
            copy.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
            row.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = ui.dp(10);
            results.addView(row, rp);
        }
        // the other meanings of the word (در: in · door), as on the Translate page: those known without asking a service
        View senses = head == null && link == null ? SenseChips.row(this, ui, l, store.shownTranslations(), true, (o, chip) -> choose(l, o, chip)) : null;
        if (senses != null) {
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.topMargin = ui.dp(12);
            results.addView(senses, sp);
        }
        if (!offers.isEmpty()) {
            TextView label = ui.text(13, ui.sub, Ui.REGULAR);
            label.setText(R.string.did_you_mean);
            label.setPadding(0, ui.dp(10), ui.dp(10), 0);
            results.addView(label);
            for (String o : offers) results.addView(offered(o), offeredAt());
        }
        if (cut && readable(all)) results.addView(reader(R.string.text_cut_reader, all), offeredAt());
        if (link != null) results.addView(reader(R.string.bubble_link_read, link), offeredAt());
    }

    /** Another meaning of the word on screen: shown, kept in Recent and on its saved card, as on the Translate page. */
    private void choose(Lookup l, Senses.Option o, View chip) {
        if (shown != l) return;
        Feel.tick(chip);
        generation++;                                   // an answer still on its way does not take its place
        busy.setVisibility(View.INVISIBLE);
        handler.removeCallbacks(keepIdle);
        java.util.Map<Lang, String> by = SenseChips.words(o);
        Lookup chosen = Senses.choose(l, o, by, Senses.sense(l, o, by));
        if (Store.notebook(this).choose(l.source, l.query, Notebook.summary(l), Notebook.summary(chosen)))
            Toast.makeText(this, R.string.saved_meaning_changed, Toast.LENGTH_SHORT).show();
        keep(chosen);
        show(chosen, null);
    }

    /** The article of the German word looked up: of the meaning chosen, when it says it (Band as جلد: der). */
    private static String articleOf(Lookup l, String word) {
        Nouns nouns = Lexicon.nouns();
        Nouns.Info n = nouns == null || l.sense.isEmpty() || word == null ? null : nouns.lookup(word), one = ShownNoun.chosen(l, n);
        return one != n ? one.articles() : ReviewModes.articleOf(word, nouns);
    }

    /** "das Haus", "die Häuser": as it is shown (with two articles, the first). */
    private static String spoken(Nouns.Info n, String word) {
        String article = n.plural(word) ? "die" : n.articles().split(" / ")[0].trim();
        return article.isEmpty() ? word : article + " " + n.afterArticle(word);
    }

    /** Under a translation: a button that uses it; none here (see {@link ReplaceActivity}). */
    View replace(Lookup.Result r) {
        return null;
    }

    /** "Also the past of winden (to wind)" under die Wand, as on the main screen; a tap translates that word. */
    private View other(Lookup l) {
        Resolver res = Lexicon.resolver();
        SmallNouns.Other o = res.small.other(l.query, store.explainLang());
        if (o == null) return null;
        TextView t = ui.text(13, ui.accent, Ui.MEDIUM);
        t.setText(MainActivity.otherText(this, o));
        Ui.bidi(t);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(ui.dp(48));
        t.setPadding(0, 0, ui.dp(10), 0);
        t.setBackground(ui.ripple(null, 12));
        t.setOnClickListener(Ui.once(v -> {
            // back to the word it came from (Essen, essen)
            if (before != null && before[0].equalsIgnoreCase(o.word) && goBack()) return;
            before = new String[]{Text.clean(input.getText().toString()), forced == null ? null : forced.code, forcedFor};
            forced = Lang.DE;
            forcedFor = o.word;
            showLang();
            setText(o.word);
        }));
        return t;
    }

    /** The word again whose line was tapped; false when something else was typed since, or none was. */
    private boolean goBack() {
        String[] to = before;
        before = null;
        if (to == null || forcedFor == null || !forcedFor.equals(Text.clean(input.getText().toString()))) return false;
        forced = Lang.of(to[1]);
        forcedFor = to[2];
        showLang();
        setText(to[0]);
        return true;
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (!goBack()) super.onBackPressed();
    }

    /** The Reader takes German and English texts only. */
    private static boolean readable(String text) {
        Words de = Lexicon.words(Lang.DE), en = Lexicon.words(Lang.EN);
        if (de == null || en == null) return false;
        Lang l = Reading.language(text, de::known, en::known);
        return l == Lang.DE || l == Lang.EN;
    }

    /** Opens the Reader with a page's address or the whole text. */
    private View reader(int label, String text) {
        TextView b = ui.pill(getString(label), false);
        b.setOnClickListener(Ui.once(v -> {
            startActivity(DoorActivity.read(this, text));
            finish();
        }));
        return b;
    }

    /** A word the typed one may be; a tap translates it. */
    private View offered(String word) {
        TextView row = ui.text(17, ui.accent, Ui.MEDIUM);
        row.setText(word);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(ui.dp(48));
        row.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        row.setBackground(ui.ripple(ui.round(ui.accentSoft, 14), 14));
        row.setContentDescription(getString(R.string.did_you_mean_desc, word));
        row.setOnClickListener(v -> setText(word));
        return row;
    }

    private LinearLayout.LayoutParams offeredAt() {
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = ui.dp(8);
        rp.rightMargin = ui.dp(10);
        return rp;
    }
}
