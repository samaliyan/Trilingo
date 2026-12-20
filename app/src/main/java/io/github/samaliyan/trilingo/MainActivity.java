package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The one screen: type (or paste, or select in another app) a word and see it in the two other languages.
 * Results come from the history when the word was looked up before (instant, works offline),
 * otherwise from the translation service, 400 ms after the last key press.
 */
public final class MainActivity extends Activity implements DetailSheets.Host {
    static final String ACTION_OPEN = "io.github.samaliyan.trilingo.OPEN";
    /** From the widget's microphone: listen at once. */
    static final String ACTION_VOICE = "io.github.samaliyan.trilingo.VOICE";
    static final String EXTRA_TEXT = "io.github.samaliyan.trilingo.TEXT";
    /** With {@link #EXTRA_TEXT}: the language of the text ("de"), looked up as that language. */
    static final String EXTRA_LANG = "io.github.samaliyan.trilingo.LANG";

    private static final long TYPE_DELAY = 400, SAVE_DELAY = 2000;
    private static final int RECENT_SHOWN = 100;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ui ui;
    private Store store;
    private History history;
    private Engine engine;
    private Updater updater;
    private DetailSheets sheets;
    private int themeAtStart, scaleAtStart;

    private EditText input;
    private ImageButton clearBtn, pasteBtn;
    private ProgressBar busy;
    private LinearLayout content;
    private HorizontalScrollView suggestScroll;
    private LinearLayout suggestRow;
    private ScrollView scroll;
    private final TextView[] chips = new TextView[4];
    /** The bottom navigation (shown when this screen is the Translate tab, hidden while the keyboard is up). */
    private TabBar tabBar;
    /** The search field's frame: its edge and shadow follow the field's focus (see {@link #focusField}). */
    private LinearLayout searchField;
    /**
     * Opened as the Translate tab (the app's first screen, a widget, the tile, the tab bar): Back on the empty
     * screen leaves the app. Opened from another screen with a word (Scan text), Back returns to that screen.
     */
    private boolean tabRoot;
    /** The keyboard is up and leaves too little room: the tab bar makes room for it. */
    private boolean tabBarCramped;
    /** The keyboard is up. */
    private boolean keyboardShown;

    /** Source language chosen with the chips; null = automatic. */
    private Lang forced;
    /**
     * True when {@link #forced} was set for one word only (a saved word, a word of a text): the chip goes back
     * to automatic as soon as the user types something else. A chip the user picked stays.
     */
    private boolean forcedOnce;
    /** Increases with every new text; answers for an older text are thrown away. Written on the screen thread. */
    private volatile int generation;
    private String lastQuery = "";
    private Lookup shown;
    /** Key of the typed text the shown result answers (differs from shown.query after a spelling correction). */
    private String shownFor = "";
    private boolean shownCorrected;
    private boolean settingText;

    private Lookup pendingSave;
    private final Runnable saveTask = this::saveNow;
    private final Runnable typeTask = () -> lookup(false);

    /** Open the keyboard as soon as the window has focus (it cannot be opened before). */
    private boolean wantKeyboard;

    private Voice voice;
    private MeaningView meaningView;
    /** The word family card of the result on screen, its family and the lookup it is of. */
    private LinearLayout familyBox;
    private WordFamily.Family family;
    private String familyKey = "";
    private ImageButton micBtn;
    private static final int VOICE_REQUEST = 52;
    private Lang voiceLang;
    /** Other spellings the speech recognizer heard, shown above the result ("Did you say …"). */
    private List<String> voiceAlternatives = new java.util.ArrayList<>();
    private final Set<Lang> speakable = EnumSet.noneOf(Lang.class);

    // ------------------------------------------------------------------ lifecycle

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Links.safe(this);
        token(this);                                   // before any intent is read: see internal()
        store = new Store(this);
        // First start of a new install: a short introduction. (Updated installs already know the app.)
        boolean introduce = false;
        if (!store.onboarded()) {
            introduce = saved == null && store.isNew() && Store.history(this).items().isEmpty() && incomingText(getIntent()) == null;
            store.setOnboarded(true);
        }
        ui = Ui.of(this);
        ui.applyWindow(this);
        themeAtStart = store.theme();
        scaleAtStart = store.textScale();
        history = Store.history(this);
        engine = new Engine(Engine.NET);
        engine.fallback = OnDevice::translate;      // no service answers: translated on the phone, if its models are there
        OnDevice.refresh(null);                      // which offline models are there (for the no-internet hint)
        updater = new Updater(this, ui);
        sheets = new DetailSheets(this, ui, this);
        Net.POOL.execute(() -> Net.init(this));          // disk work, off the screen thread
        if (store.bubble()) BubbleService.start(this);   // e.g. after the app was stopped
        Backfill.start(this);                            // saved words still without a translation
        voice = new Voice(this);
        meaningView = new MeaningView(this, ui, new MeaningView.Host() {
            @Override public boolean canSpeak(Lang l) {
                return speakable.contains(l);
            }

            @Override public void speak(String text, Lang l) {
                MainActivity.this.speak(text, l);
            }

            @Override public void openWord(String word) {
                MainActivity.this.openWord(word);
            }

            @Override public void meaningShown(Lookup l, Meaning m) {
                // Wiktionary's words of the family join the card (after the dictionary's own)
                if (familyBox == null || family == null || !l.key().equals(familyKey)) return;
                WordFamily wf = wordFamily();
                if (wf == null) return;
                wf.merge(family, m.related, m.family);
                renderFamily(familyBox, family);
            }
        }, voice);
        // Builds the irregular-verb index once, off the screen thread, so the first result shows without delay.
        new Thread(() -> GermanVerbs.isKnownForm("habe"), "verbs").start();
        if (saved != null) {
            forced = Lang.of(saved.getString("forced"));
            forcedOnce = saved.getBoolean("forcedOnce");
            // turned while the speech recognizer or the microphone question was open: its answer still counts
            voiceLang = Lang.of(saved.getString("voiceLang"));
            voice.setWaitingForPermission(saved.getBoolean("voicePermission", false), saved.getString("voicePermissionFor"));
        }

        boolean hasText = incomingText(getIntent()) != null;
        // Opened from the app icon the keyboard stays down, so the tab bar at the bottom (Learn, Practice, Me)
        // is seen; a tap on the field brings it up. From the widget or the tile (OPEN) it comes up at once.
        // From the app icon the keyboard stays down (a tap on the field brings it up); the widget's search
        // bar and the tile open the app to type, with the keyboard up and the tab bar above it.
        boolean typeNow = saved == null && !hasText && ACTION_OPEN.equals(getIntent().getAction());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | (typeNow ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN));
        tabRoot = TabBar.openedAsTab(this);
        build();
        updateChips();
        // Word lists and German nouns (loaded once per process, in the background). The callback may run
        // at once when they are already loaded, so it comes after build(); it posts to the screen thread.
        Lexicon.load(this, () -> handler.post(() -> {
            if (isDestroyed() || input == null) return;
            // a lookup kept from before under a wrong language ("put on" as German) is not shown again
            history.dropMisdetected(Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
            // the home page drawn before the lists were there (opened from the widget or the tile, the app not
            // yet running) is drawn again with what needs them: the word of the day, the recent words' levels
            if (shown == null && Text.clean(input.getText().toString()).isEmpty()) showRecent();
            if (shown != null) showLookup(shown, forced == null, shownCorrected);
            if (input.hasFocus()) updateSuggestions();
        }));
        // After a rotation the restored text triggers onTextChanged by itself (shown again from the history).
        // Opened again from the recent apps after Back: the first intent comes once more. What it asked (a shared
        // text to look up, the microphone) was done then and is not done again.
        boolean again = (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (saved == null && !again) {
            wantKeyboard = typeNow;
            handleIntent(getIntent());
        }

        // the app-wide voice: once it is known which languages it has, the result gets its speaker buttons
        Speech.whenReady(this, speechReady);
        if (introduce) {
            afterIntro = true;
            startActivity(new Intent(this, OnboardingActivity.class));
        }
        // (an update question waits behind the introduction until it is closed)
        if (saved == null && store.autoUpdate() && System.currentTimeMillis() - store.lastUpdateCheck() > 12 * 60 * 60_000L) {
            updater.check(true);
        }
    }

    /** The introduction is open over this screen: when it closes, the keyboard comes up (as on a normal start). */
    private boolean afterIntro;

    @Override protected void onRestart() {
        super.onRestart();
        if (afterIntro) afterIntro = false;     // the keyboard stays down: the tab bar is seen first
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        intent = Links.safe(intent);
        setIntent(intent);
        // brought to the front by the tab bar (or a widget): from now on this screen is the Translate tab
        if (!tabRoot && (TabBar.fromTabBar(intent) || (intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0)) {
            tabRoot = true;
            updateTabBar();
        }
        handleIntent(intent);
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.theme() != themeAtStart || store.textScale() != scaleAtStart) {
            recreate();
            return;
        }
        if (Text.clean(input.getText().toString()).isEmpty()) showRecent();   // history may have been cleared in Settings
        DataNotice.onResume(this, ui);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && wantKeyboard) {
            wantKeyboard = false;
            openKeyboardNow();
        }
    }

    @Override protected void onPause() {
        saveNow();
        voice.release();            // the microphone is not kept recording behind another app
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (forced != null) out.putString("forced", forced.code);
        out.putBoolean("forcedOnce", forcedOnce);
        out.putBoolean("fromOutside", fromOutside);
        out.putBoolean("afterIntro", afterIntro);
        if (voiceLang != null) out.putString("voiceLang", voiceLang.code);
        out.putBoolean("voicePermission", voice.waitingForPermission());
        if (voice.askedFor() != null) out.putString("voicePermissionFor", voice.askedFor());
    }

    /**
     * The field gets its text back here, which counts as typing: the language an opened word was looked up as
     * (Gift as German) and "came from another app" would be dropped, and the word shown as another language.
     */
    @Override protected void onRestoreInstanceState(Bundle saved) {
        Lang f = forced;
        boolean once = forcedOnce;
        super.onRestoreInstanceState(saved);
        forced = f;
        forcedOnce = once;
        fromOutside = saved.getBoolean("fromOutside");
        updateChips();
    }

    @Override protected void onStop() {
        Speech.stop();              // what is being read aloud does not go on behind another app (Home)
        super.onStop();
    }

    @Override protected void onDestroy() {
        Speech.cancel(speechReady);
        handler.removeCallbacksAndMessages(null);
        generation++;
        engine.shutdown();
        updater.destroy();
        voice.release();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ intents

    /**
     * True when the intent came from the app itself: it carries the app's secret token (see internal()).
     * Other apps can open this screen (launcher icon, Share, the text menu, OPEN), but its own extras and
     * actions are then ignored — another app must not make it look up text (sent to the translation
     * service, kept in the history) or start the microphone.
     */
    static boolean fromApp(Intent it) {
        if (it == null) return false;
        String t = it.getStringExtra(EXTRA_TOKEN);
        return t != null && sToken != null && t.equals(sToken);
    }

    static final String EXTRA_TOKEN = "io.github.samaliyan.trilingo.TOKEN";
    private static volatile String sToken;

    /**
     * An intent to the main screen from the app itself (other screens, widgets, tile, bubble): it carries a
     * secret made once per install, so the app's own extras (a word to look up, the microphone) are honoured
     * only for the app, not for any other app that starts the exported main screen.
     */
    static Intent internal(android.content.Context c) {
        return new Intent(c, MainActivity.class).putExtra(EXTRA_TOKEN, token(c));
    }

    static synchronized String token(android.content.Context c) {
        if (sToken != null) return sToken;
        android.content.SharedPreferences p = c.getApplicationContext().getSharedPreferences("internal", MODE_PRIVATE);
        String t = p.getString("token", null);
        if (t == null) {
            byte[] b = new byte[16];
            new java.security.SecureRandom().nextBytes(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
            t = sb.toString();
            p.edit().putString("token", t).apply();
            sToken = t;
            // a new token (e.g. the app's data was cleared): widgets made before still hold the old one, so
            // they are redrawn with this one (sToken is set first: their internal() does not come back here)
            try {
                WidgetProvider.updateAll(c.getApplicationContext());
            } catch (RuntimeException ignored) {
                // no widget service: nothing to redraw
            }
            return t;
        }
        sToken = t;
        return t;
    }

    /** Text handed to the app: selected text ("Trilingo" in the text menu), shared text, or a widget row. */
    private static String incomingText(Intent it) {
        if (it == null) return null;
        CharSequence cs = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(it.getAction())) cs = it.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        else if (Intent.ACTION_SEND.equals(it.getAction())) cs = it.getCharSequenceExtra(Intent.EXTRA_TEXT);
        else if (fromApp(it) && it.hasExtra(EXTRA_TEXT)) cs = it.getStringExtra(EXTRA_TEXT);
        if (cs == null) return null;
        String t = Text.clean(cs.toString());
        return t.isEmpty() ? null : t;
    }

    private void handleIntent(Intent it) {
        String text = incomingText(it);
        // something new is shown: a sheet of the old result (examples, conjugation …) does not stay over it
        if (text != null || (it != null && ((ACTION_VOICE.equals(it.getAction()) && fromApp(it)) || ACTION_OPEN.equals(it.getAction()))))
            Sheet.closeAll(this);
        if (text != null) {
            // a word of a known language (a saved word, a word of a text): looked up as that language
            Lang l = fromApp(it) && it.hasExtra(EXTRA_LANG) ? Lang.of(it.getStringExtra(EXTRA_LANG)) : null;
            if (l != null) forceOnce(l);
            // text from another app (Share, the text menu): Back returns to that app, not to the home screen
            fromOutside = !fromApp(it);
            setInput(text);
            lookup(true);
            hideKeyboard();
        } else if (it != null && ACTION_VOICE.equals(it.getAction()) && fromApp(it)) {
            wantKeyboard = false;
            setInput("");
            voiceSearch();
        } else if (it != null && ACTION_OPEN.equals(it.getAction())) {
            // From the widget or the quick-settings tile: a clean field, ready to type (the tab bar
            // stays in sight above the keyboard).
            forced = null;
            forcedOnce = false;
            updateChips();
            setInput("");
            showKeyboard();
        }
    }

    // ------------------------------------------------------------------ layout

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);

        // Search field (Grammar and Settings are in the Practice and Me tabs)
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(4));

        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ui.outline(ui.surface, ui.line, 26));
        searchField = field;
        field.setPadding(ui.dp(14), 0, ui.dp(2), 0);
        field.setMinimumHeight(ui.dp(52));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.Kind.SEARCH, ui.sub));
        field.addView(icon, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));

        input = new EditText(this);
        input.setId(R.id.input);
        input.setBackground(null);
        input.setHint(R.string.input_hint);
        input.setHintTextColor(ui.sub);
        input.setTextColor(ui.text);
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18 * ui.scale);     // the "Text size" setting too
        input.setTypeface(Ui.REGULAR);
        input.setPadding(ui.dp(10), ui.dp(12), ui.dp(6), ui.dp(12));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setHorizontallyScrolling(false);      // long text wraps (up to 4 lines) but Enter still means "search"
        input.setMaxLines(4);
        input.setContentDescription(getString(R.string.input_hint));
        Ui.bidi(input);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (!settingText) MainActivity.this.onTextChanged();
            }
        });
        input.setOnEditorActionListener((v, actionId, ev) -> {
            boolean enter = ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                handler.removeCallbacks(typeTask);
                if (!lastQueryShown()) lookup(true);
                saveNow();
                hideKeyboard();
                return true;
            }
            return false;
        });
        field.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        input.setOnFocusChangeListener((v, has) -> focusField(has));
        focusField(false);

        clearBtn = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.clear));
        clearBtn.setOnClickListener(v -> {
            setInput("");
            onTextChanged();
            showKeyboard();
        });
        field.addView(clearBtn, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46)));
        pasteBtn = ui.iconButton(Icons.Kind.PASTE, ui.sub, getString(R.string.paste));
        pasteBtn.setOnClickListener(v -> paste());
        field.addView(pasteBtn, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46)));
        micBtn = ui.iconButton(Icons.Kind.MIC, ui.sub, getString(R.string.voice_search));
        micBtn.setOnClickListener(v -> voiceSearch());
        field.addView(micBtn, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46)));

        top.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(top);

        // Word suggestions while typing (dicti → dictionary), right under the field
        suggestScroll = new HorizontalScrollView(this);
        suggestScroll.setHorizontalScrollBarEnabled(false);
        suggestRow = new LinearLayout(this);
        suggestRow.setPadding(ui.dp(12), ui.dp(2), ui.dp(12), ui.dp(2));
        suggestScroll.addView(suggestRow);
        suggestScroll.setVisibility(View.GONE);
        root.addView(suggestScroll);

        // Source language chips
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        String[] labels = {getString(R.string.auto), Lang.EN.label, Lang.DE.label, Lang.FA.label};
        for (int k = 0; k < 4; k++) {
            final Lang l = k == 0 ? null : Lang.values()[k - 1];
            TextView c = ui.text(14, ui.text, Ui.MEDIUM);
            c.setText(labels[k]);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(36));
            c.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            c.setClickable(true);
            c.setFocusable(true);
            c.setContentDescription(getString(R.string.from_chip, labels[k]));
            c.setOnClickListener(v -> {
                forcedOnce = false;
                if (forced == l) return;
                forced = l;
                updateChips();
                updateSuggestions();
                if (!Text.clean(input.getText().toString()).isEmpty()) lookup(true);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            row.addView(c, lp);
            chips[k] = c;
        }
        hs.addView(row);
        root.addView(hs);

        busy = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        busy.setIndeterminate(true);
        busy.setIndeterminateTintList(ColorStateList.valueOf(ui.accent));
        busy.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(4));
        bp.leftMargin = ui.dp(16);
        bp.rightMargin = ui.dp(16);
        root.addView(busy, bp);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int side = ui.sidePadding(1100, 12);
        content.setPadding(side, ui.dp(4), side, ui.dp(72));      // room for the undo bar under the last row
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(root);
        frame.addView(buildUndoBar());
        // the tab bar under the screen (and under the undo bar, which floats above it)
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(ui.bg);
        outer.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        tabBar = new TabBar(this, ui, TabBar.TRANSLATE);
        outer.addView(tabBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(outer);
        updateFieldButtons();
        updateTabBar();
        // Suggestions belong to typing: when the keyboard closes (Back, scrolling …) they go away.
        // With an empty field the tab bar stays above the keyboard, so it is in sight when the app opens to
        // type (the widget, the tile). Once a word is typed the result needs the room, and on a short window
        // (landscape, a small phone) it always does: then the tab bar makes room for the keyboard.
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            android.graphics.Rect r = new android.graphics.Rect();
            root.getWindowVisibleDisplayFrame(r);
            boolean keyboard = root.getRootView().getHeight() - r.bottom > ui.dp(150);
            if (!keyboard && suggestScroll.getVisibility() == View.VISIBLE) suggestScroll.setVisibility(View.GONE);
            boolean cramped = keyboard && r.height() < ui.dp(TAB_BAR_ROOM);
            if (cramped != tabBarCramped || keyboard != keyboardShown) {
                tabBarCramped = cramped;
                keyboardShown = keyboard;
                root.post(this::updateTabBar);       // not while this layout pass is running
            }
        });
    }

    /** Height (dp) the window keeps above the keyboard before the tab bar makes room for it. */
    static final int TAB_BAR_ROOM = 420;

    private void updateTabBar() {
        if (tabBar == null) return;
        boolean typing = keyboardShown && input != null && !Text.clean(input.getText().toString()).isEmpty();
        int v = tabRoot && !tabBarCramped && !typing ? View.VISIBLE : View.GONE;
        if (tabBar.getVisibility() != v) tabBar.setVisibility(v);
    }

    private void updateChips() {
        for (int k = 0; k < 4; k++) {
            boolean on = (k == 0 && forced == null) || (k > 0 && forced == Lang.values()[k - 1]);
            chips[k].setTextColor(on ? ui.onAccent : ui.text);
            chips[k].setBackground(ui.ripple(on ? ui.round(ui.accent, 18) : ui.outline(ui.surface, ui.line, 18), 18));
            chips[k].setSelected(on);
        }
    }

    private void updateFieldButtons() {
        boolean empty = input.getText().length() == 0;
        clearBtn.setVisibility(empty ? View.GONE : View.VISIBLE);
        pasteBtn.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ typing and looking up

    private void setInput(String t) {
        settingText = true;
        input.setText(t);
        input.setSelection(input.getText().length());
        settingText = false;
        updateFieldButtons();
    }

    /** The word on screen came from another app (Share, the text menu); cleared once the user types. */
    private boolean fromOutside;

    /**
     * Back with a word on screen goes back to the home screen (recent words), as the Clear button does, instead
     * of leaving the app; with nothing typed (or a word another app sent), Back leaves: as the Translate tab, the
     * whole app (the other tabs behind it are closed too, none of them comes up); opened from another screen,
     * back to that screen.
     */
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (input != null && input.getText().length() > 0 && !fromOutside) {
            saveNow();                              // the word stays in Recent, as when it is left by typing
            setInput("");
            onTextChanged();
            hideKeyboard();
            return;
        }
        if (tabRoot) {
            saveNow();
            finishAffinity();
            return;
        }
        super.onBackPressed();
    }

    private void onTextChanged() {
        if (!settingText) fromOutside = false;
        updateTabBar();                           // typing: the result gets the tab bar's room
        if (forcedOnce) {                         // the language was for the opened word only
            forcedOnce = false;
            forced = null;
            updateChips();
        }
        voiceAlternatives.clear();
        updateFieldButtons();
        updateSuggestions();
        handler.removeCallbacks(typeTask);
        String q = Text.clean(input.getText().toString());
        if (q.equals(lastQuery) && shown != null) return;
        generation++;           // an answer still on its way is for the text before: not shown under this one
        // (the text looked up last is then the one on screen: typing back to the given-up one asks for it again)
        lastQuery = shown != null ? Text.clean(shown.query) : "";
        busy.setVisibility(View.INVISIBLE);
        if (q.isEmpty()) {
            lastQuery = "";
            busy.setVisibility(View.INVISIBLE);
            saveNow();
            showRecent();
            return;
        }
        handler.postDelayed(typeTask, TYPE_DELAY);
    }

    /** Shows the words that start with what is being typed; tapping one translates it. */
    private void updateSuggestions() {
        List<String> words = input.hasFocus() ? Lexicon.suggestions(input.getText().toString(), forced, 6) : new java.util.ArrayList<>();
        suggestRow.removeAllViews();
        for (String w : words) {
            TextView c = ui.text(15, ui.text, Ui.REGULAR);
            c.setText(w);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(36));
            c.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            c.setBackground(ui.ripple(ui.round(ui.accentSoft, 18), 18));
            c.setContentDescription(getString(R.string.suggestion_desc, w));
            c.setOnClickListener(v -> {
                setInput(w);
                suggestScroll.setVisibility(View.GONE);
                lookup(true);
                hideKeyboard();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            lp.topMargin = ui.dp(4);
            lp.bottomMargin = ui.dp(4);
            suggestRow.addView(c, lp);
        }
        suggestScroll.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE);
        suggestScroll.scrollTo(0, 0);
        lastSuggestions = words;
        handler.removeCallbacks(prefetchTask);
        if (!words.isEmpty()) handler.postDelayed(prefetchTask, 700);
    }

    private boolean lastQueryShown() {
        return shown != null && shownFor.equals(Text.key(input.getText().toString()));
    }

    /** Looks up the current text: from the history if possible, else from the service. */
    private void lookup(boolean now) {
        handler.removeCallbacks(typeTask);
        final String q = Text.clean(input.getText().toString());
        final int g = ++generation;
        lastQuery = q;
        if (q.isEmpty()) {
            showRecent();
            return;
        }
        // What the text is: a number (8 → هشت), German without umlauts (mude → müde), a compound with a
        // typo (marketingassitentin → Marketingassistentin), its language — decided without the network.
        final Resolver.Prepared prep = Lexicon.resolver().prepare(q, forced, null);
        if (!Text.hasLetter(prep.text)) {
            busy.setVisibility(View.INVISIBLE);
            showMessage(getString(R.string.no_letters), null, false);
            return;
        }
        final boolean umlautFixed = prep.corrected;
        final String umlautHint = prep.hint;
        final String query = prep.text;

        long now0 = System.currentTimeMillis();
        // Automatic: the language our word lists see (put on is English); a lookup kept from before under
        // another language (a wrong guess of the service) is not taken for it.
        Lang known = forced != null ? forced : prep.source != null ? prep.source : Lexicon.guessLatin(query);
        // the word lists are still loading: the language is not known yet, so nothing kept is taken for it
        boolean unsure = known == null && !Text.hasPersian(query) && Lexicon.words(Lang.EN) == null;
        Lookup cached = unsure ? null : history.find(query, known);
        Lookup pre = cached == null && !unsure ? prefetched.get(prefetchKey(query, forced)) : null;
        if (cached == null && pre != null) cached = pre;
        // Shown at once: the saved lookup, or what is known without the network (dictionary, number, a
        // compound's parts). A dictionary answer is replaced by the translation service's (richer) answer
        // when it arrives, and stays when there is no internet; a number needs no service.
        Lookup offline = cached != null ? cached : Lexicon.resolver().offline(prep, false, now0);
        if (offline != null) {
            busy.setVisibility(View.INVISIBLE);
            showLookup(offline, forced == null && prep.number < 0 && prep.decimal == null, umlautFixed);
            shownFor = Text.key(q);
            scheduleSave(offline, now);
            boolean refresh = Dict.SERVICE.equals(offline.service) || Compounds.SERVICE.equals(offline.service)
                    // translated on the phone without internet: the service's answer replaces it when online
                    || OnDevice.SERVICE.equals(offline.service)
                    // saved by an older version (an answer since corrected): asked again, the saved one shown meanwhile
                    || offline == cached && cached.sense.isEmpty() && store.stale(query);
            if (!refresh || !online()) return;
        }
        final Lookup instant = offline;
        busy.setVisibility(View.VISIBLE);
        final Lang f = forced;
        // Automatic: a word only German (or only English) has is decided here; the rest by the service.
        final int service = store.service();
        new Thread(() -> {
            // right after the app starts the word lists may still be loading: wait a moment for them, so the
            // language is decided by them and not guessed by the service
            if (f == null && prep.source == null && Lexicon.words(Lang.EN) == null) Lexicon.await(4000);
            // already typed on (or the screen closed) meanwhile: this answer would be thrown away
            if (g != generation) return;
            final Lang source = f != null ? f : prep.source != null ? prep.source : Lexicon.guessLatin(query);
            // typed on meanwhile (or the screen closed): the requests of this lookup are given up, so they do
            // not hold the threads the newer lookup needs
            final java.util.function.BooleanSupplier wanted = () -> g == generation;
            Lookup res = null;
            Engine.Failure fail = null;
            boolean corrected = false;                       // the service's word was replaced by a corrected one
            try {
                res = engine.translate(query, source, service, System.currentTimeMillis(), wanted);
                // An English phrasal verb opens with its first (most common) meaning from the built-in list:
                // "put on" as wear (پوشیدن · tragen), not the service's word-for-word قرار دادن. The others are
                // a tap away under "Which meaning?".
                res = firstMeaning(res, service);
                final String serviceFix = res.suggestion;
                // A single word no list knows, with a correction we are sure of (anzeihen → anziehen)
                Spelling.Candidate fix = prep.split != null || query.contains(" ") ? null : likelyFix(query, f);
                if (fix != null && fix.cost >= 0.85) fix = null;
                // a prefix and a known verb (anräumen): a real word the lists lack, not a typo of abräumen
                boolean madeWord = (f == null || f == Lang.DE) && Lexicon.prefixVerb(query);
                if (madeWord) fix = null;
                // No correction from the service for a word it does not know: the closest word of the built-in list.
                if (!res.hasSuggestion() && echoes(res) && !madeWord) {
                    // automatic and one word: English and German both (Termien is German, though the
                    // service took it for English)
                    String near = f == null && !query.contains(" ") ? Lexicon.closestAny(query) : Lexicon.closest(query, res.source);
                    if (near == null && res.source == Lang.DE && prep.split != null) near = prep.split.word;
                    if (near != null) res = res.withSuggestion(near);
                }
                // The service "translated" a word no list knows (hous → Haus): a very likely correction is
                // still offered, without replacing the answer.
                if (!res.hasSuggestion() && !echoes(res) && fix != null) res = res.withSuggestion(fix.word);
                if (!res.hasSuggestion() && umlautHint != null) res = res.withSuggestion(umlautHint);
                // a long word with two typos (liblingsplaz): the word meant, offered as "Did you mean"
                // (also when the service guessed a translation: it reads through typos, the dictionaries do not)
                if (!res.hasSuggestion() && fix == null && !madeWord && prep.split == null && !query.contains(" ")) {
                    String far = Lexicon.longFix(query, f);
                    if (far != null) res = res.withSuggestion(far);
                }
                // Misspelled and the "translation" only repeats it: show the corrected word's translation instead.
                // Also when the service left the typo as it is in English or German and only wrote it in Persian
                // letters (anzeihen → آنزیهن), or itself suggested the same word we are sure of.
                // Or, in automatic mode, when the service read the typo as another language than the word meant
                // (Schmeterling as English): its "translation" is only a guess at a word that does not exist.
                Lang fixLang = fix == null ? null : Lexicon.guessLatin(fix.word);
                boolean sureFix = fix != null && res.hasSuggestion() && fix.word.equalsIgnoreCase(res.suggestion)
                        && (untranslated(res) || fix.word.equalsIgnoreCase(serviceFix)
                        || f == null && fixLang != null && fixLang != res.source);
                if (res.hasSuggestion() && (echoes(res) || sureFix)) {
                    try {
                        Lookup fixed = engine.translate(res.suggestion, f != null ? f : Lexicon.guessLatin(res.suggestion), service, System.currentTimeMillis(), wanted);
                        res = fixed;
                        corrected = true;
                    } catch (Engine.Failure ignored) {
                        // keep the first answer with its "Did you mean"
                    }
                }
            } catch (Engine.Failure e) {
                fail = e;
            } catch (RuntimeException e) {
                // an answer the tidying-up steps could not handle: a service error, not a crash of the app
                res = null;
                fail = new Engine.Failure(false, e);
            }
            // given up for a newer lookup: nothing to show (and no failure)
            if (g != generation || (fail != null && fail.cancelled)) return;
            // translated on the phone: only when nothing better is known. The built-in dictionary's answer (on
            // screen already, or for the closest word) is richer, and a word the phone only repeats is a typo.
            if (r0IsOnDevice(res) && (instant != null || echoes(res) || Lexicon.resolver().offline(prep, true, 0) != null)) res = null;
            // Without an answer (no internet) a misspelt word is not lost: the built-in dictionary's entry
            // for the closest word, shown as "Showing results for".
            Lookup nearOffline = null;
            if (res == null && instant == null && prep.number < 0 && Lexicon.resolver().offline(prep, true, 0) == null) {
                List<Spelling.Candidate> c = Lexicon.spellings(query, f, 1);
                if (!c.isEmpty()) nearOffline = Lexicon.dictionary(c.get(0).word, f, true, System.currentTimeMillis());
            }
            final Lookup near = nearOffline;
            final Lookup r = res;
            final Engine.Failure x = fail;
            final boolean fixedWord = corrected;
            runOnUiThread(() -> {
                if (g != generation || isFinishing() || isDestroyed()) return;
                busy.setVisibility(View.INVISIBLE);
                if (instant != null) {
                    // the dictionary answer is on screen: replaced only by a real translation of the same word
                    if (r == null || echoes(r) || r.hasSuggestion() || fixedWord) return;
                    // the backup service gives one word without meanings: the dictionary's answer is better
                    if (service == Services.GOOGLE && Services.NAMES[Services.MYMEMORY].equals(r.service)) return;
                    int y = scroll.getScrollY();
                    showLookup(r, f == null, umlautFixed);
                    scroll.post(() -> scroll.scrollTo(0, y));
                    shownFor = Text.key(q);
                    scheduleSave(r, now);
                    store.fresh(query);
                    return;
                }
                Lookup shownNow = r;
                if (shownNow == null) shownNow = Lexicon.resolver().offline(prep, true, System.currentTimeMillis());
                if (shownNow == null && near != null) {
                    showLookup(near, f == null, true);
                    shownFor = Text.key(q);
                    return;
                }
                if (shownNow != null) {
                    showLookup(shownNow, f == null && prep.number < 0, umlautFixed || (r != null && fixedWord));
                    shownFor = Text.key(q);
                    scheduleSave(shownNow, now);
                } else {
                    // no connection, or a network without working internet (a sign-in page, no answer)
                    boolean offlineNow = (x != null && x.offline) || !online()
                            || (x != null && x.unreachable && !validated());
                    String hint = getString(offlineNow ? R.string.error_offline_hint : R.string.error_service_hint);
                    // no offline translation on the phone yet: where to get it
                    Set<Lang> have = OnDevice.known();
                    if (have == null || !have.containsAll(java.util.Arrays.asList(OnDevice.MODELS)))
                        hint += "\n\n" + getString(R.string.offline_tip);
                    showMessage(getString(offlineNow ? R.string.error_offline : R.string.error_service), hint, true);
                }
            });
        }, "lookup").start();
    }

    // ------------------------------------------------------------------ prefetching suggestions

    /** Translations of the first suggestions, fetched while the user still types (tapping one is instant). */
    private final java.util.Map<String, Lookup> prefetched = new java.util.LinkedHashMap<String, Lookup>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Lookup> e) {
            return size() > 40;
        }
    };
    private final Set<String> prefetching = new java.util.HashSet<>();
    private List<String> lastSuggestions = new java.util.ArrayList<>();
    private final Runnable prefetchTask = this::prefetch;

    private static String prefetchKey(String word, Lang forced) {
        return Text.key(word) + "|" + (forced == null ? "auto" : forced.code);
    }

    private void prefetch() {
        if (isFinishing() || lastSuggestions.isEmpty() || !online()) return;
        final Lang f = forced;
        final int service = store.service();
        // Only the first suggestion, and only one the built-in dictionary does not answer already: the free
        // service limits how often it may be asked, so nothing is fetched that is not likely to be needed.
        for (String w : lastSuggestions.subList(0, 1)) {
            final String key = prefetchKey(w, f);
            if (prefetched.containsKey(key) || prefetching.contains(key) || history.find(w, f) != null
                    || Lexicon.dictionary(w, f, false, 0) != null) continue;
            final Lang source = f != null ? f : Lexicon.guessLatin(w);
            if (source == null) continue;                     // language unknown: it would take three requests
            prefetching.add(key);
            Net.POOL.execute(() -> {
                Lookup r = null;
                try {
                    r = engine.translate(w, source, service, System.currentTimeMillis());
                } catch (Engine.Failure | RuntimeException ignored) {
                    // the normal lookup tries again when the word is chosen
                }
                final Lookup res = r != null && !echoes(r) && !r.hasSuggestion() ? r : null;
                handler.post(() -> {
                    prefetching.remove(key);
                    if (res != null) prefetched.put(key, res);
                });
            });
        }
    }

    /** True when every result is just the typed text again (the service did not know the word). */
    static boolean echoes(Lookup l) {
        for (Lookup.Result r : l.results) if (!Text.key(r.text).equals(Text.key(l.query))) return false;
        return true;
    }

    /**
     * The service left the word as it is in English or German (a typo it did not know: anzeihen → anzeihen),
     * whatever it wrote in Persian letters (often only the same sounds: آنزیهن).
     */
    static boolean untranslated(Lookup l) {
        for (Lookup.Result r : l.results)
            if (r.lang != Lang.FA && Text.key(r.text).equals(Text.key(l.query))) return true;
        return false;
    }

    /**
     * The best correction of a typed word, or null: automatic, in English and German both (the service may take
     * a German typo for English); a chosen language in that language only (an English word with a capital is
     * taken for a name).
     */
    private static Spelling.Candidate likelyFix(String query, Lang f) {
        if (f == null) return Lexicon.bestAny(query);
        if (f == Lang.EN && Character.isUpperCase(query.charAt(0))) return null;
        List<Spelling.Candidate> all = Lexicon.spellings(query, f, 1);
        return all.isEmpty() ? null : all.get(0);
    }

    /** The word is saved to the history once the user has stopped typing (or copied it, pressed Enter…). */
    private void scheduleSave(Lookup l, boolean now) {
        handler.removeCallbacks(saveTask);
        // A word that is probably misspelled ("Did you mean …") is not kept in the history.
        pendingSave = l.hasSuggestion() ? null : l;
        if (pendingSave == null) return;
        if (now) saveNow();
        else handler.postDelayed(saveTask, SAVE_DELAY);
    }

    private void saveNow() {
        handler.removeCallbacks(saveTask);
        Lookup l = pendingSave;
        pendingSave = null;
        if (l == null || !store.saveHistory()) return;
        history.add(l.withTime(System.currentTimeMillis()));
        WidgetProvider.updateAll(this);
    }

    private void paste() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = cm != null ? cm.getPrimaryClip() : null;
        CharSequence cs = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0).coerceToText(this) : null;
        String t = cs != null ? Text.clean(cs.toString()) : "";
        if (t.isEmpty()) {
            Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        setInput(t);
        lookup(true);
        hideKeyboard();
    }

    // ------------------------------------------------------------------ showing results

    /**
     * @param corrected the typed text was misspelled and unknown, so {@code l} is the corrected word's lookup
     */
    private void showLookup(Lookup l, boolean detected, boolean corrected) {
        shown = l;
        shownCorrected = corrected;
        content.removeAllViews();

        LinearLayout src = new LinearLayout(this);
        src.setGravity(Gravity.CENTER_VERTICAL);
        src.setPadding(ui.dp(6), 0, 0, 0);
        src.setMinimumHeight(ui.dp(44));
        TextView from = ui.line(13, ui.sub, Ui.MEDIUM);
        from.setText(getString(detected ? R.string.from_detected : R.string.from_lang, l.source.label));
        src.addView(from);
        String level = MeaningView.applies(l) ? Lexicon.level(l.query, l.source) : null;
        if (level != null) {
            TextView lv = ui.text(12, ui.accent, Ui.MEDIUM);
            lv.setText(level);
            lv.setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3));
            lv.setBackground(ui.round(ui.accentSoft, 10));
            lv.setContentDescription(getString(R.string.level_desc, level, Levels.name(level)));
            lv.setTooltipText(level + " · " + Levels.name(level));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = ui.dp(8);
            src.addView(lv, lp);
        }
        src.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (MeaningView.applies(l) && !l.results.isEmpty()) src.addView(starButton(l), new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        if (speakable.contains(l.source)) {
            ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.speak_lang, l.source.label));
            say.setOnClickListener(v -> speak(l.query, l.source));
            src.addView(say, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        }
        content.addView(src);
        View kinds = kindRow(l);
        if (kinds != null) content.addView(kinds);

        // one suggestion: a word the recognizer also heard and that is a real word (gemütlich) goes before a
        // spelling correction (demütig); the other heard words join the other spellings below it
        String suggestion = corrected ? null : l.hasSuggestion() ? l.suggestion : null;
        if (!corrected && !voiceAlternatives.isEmpty()) {
            String heard = knownAlternative(l);
            if (heard != null && (suggestion != null || !Spelling.known(Lexicon.words(l.source), Text.clean(l.query)))) suggestion = heard;
        }
        boolean suggestionCard = corrected || suggestion != null;
        if (!voiceAlternatives.isEmpty() && !suggestionCard) content.addView(alternativesRow(l));
        View numRow = numberRow(l);
        if (numRow != null) content.addView(numRow);
        View groups = topicRow(l);
        if (groups != null) content.addView(groups);
        View nounRow = typedNounRow(l);
        if (nounRow != null) content.addView(nounRow);
        View senseRow = senseRow(l);
        // the meanings to choose from: under the first translation, so that the answer stays at the top on a
        // small screen with the keyboard up. When the meaning comes first they are written in the translation's
        // language (قفل · قلعه), so they wait with it behind "Show translation"
        if (corrected) content.addView(correctedRow(l.query));
        else if (suggestion != null) content.addView(suggestionRow(suggestion));
        if (suggestionCard) {
            View also = otherSpellings(corrected ? l.query : suggestion, l);
            if (also != null) content.addView(also);
        }

        boolean meaning = MeaningView.shows(l);
        LinearLayout picture = column(), meaningBox = column();
        if (meaning) content.addView(modeSwitch(l, detected, corrected));
        // Tablet or sideways: the two parts side by side; on a phone one below the other.
        LinearLayout first = content, second = content;
        if (ui.wide()) {
            LinearLayout cols = new LinearLayout(this);
            first = column();
            second = column();
            cols.addView(first, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            sp.leftMargin = ui.dp(14);
            cols.addView(second, sp);
            content.addView(cols);
        }
        View actions = actionRow(l);
        // a false friend's note under the first translation: the answer stays at the top
        View falseFriend = falseFriendRow(l);
        if (meaning && store.meaningFirst()) {
            // learn from the meaning first; the translation is one tap away
            first.addView(picture);
            first.addView(meaningBox);
            LinearLayout hidden = column();
            // shown already for this word (a meaning chosen after it was shown: it stays shown)
            String word = l.source + ":" + Text.clean(l.query).toLowerCase(Locale.ROOT);
            boolean open = word.equals(revealedWord);
            hidden.setVisibility(open ? View.VISIBLE : View.GONE);
            for (Lookup.Result r : l.shownIn(store.shownTranslations())) {
                hidden.addView(card(l, r));
                if (senseRow != null && senseRow.getParent() == null) hidden.addView(senseRow);
            }
            if (senseRow != null && senseRow.getParent() == null) hidden.addView(senseRow);
            View fam = familyCard(l);
            TextView reveal = ui.pill(getString(R.string.show_translation), true);
            if (open) reveal.setVisibility(View.GONE);
            reveal.setOnClickListener(v -> {
                revealedWord = word;
                reveal.setVisibility(View.GONE);
                hidden.setVisibility(View.VISIBLE);
                Feel.appear(hidden);
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
            rp.bottomMargin = ui.dp(12);
            second.addView(reveal, rp);
            if (falseFriend != null) second.addView(falseFriend);
            second.addView(hidden);
            second.addView(fam);
            if (actions != null) second.addView(actions);
        } else {
            // translation, its tools (examples, conjugation …), then the picture and the meaning
            for (Lookup.Result r : l.shownIn(store.shownTranslations())) {
                first.addView(card(l, r));
                if (falseFriend != null && falseFriend.getParent() == null) first.addView(falseFriend);
                if (senseRow != null && senseRow.getParent() == null) first.addView(senseRow);
            }
            if (senseRow != null && senseRow.getParent() == null) first.addView(senseRow);
            if (falseFriend != null && falseFriend.getParent() == null) first.addView(falseFriend);
            first.addView(familyCard(l));
            if (actions != null) first.addView(actions);
            if (meaning) second.addView(picture);
            if (meaning) second.addView(meaningBox);
        }

        boolean fromDict = Dict.SERVICE.equals(l.service), onPhone = OnDevice.SERVICE.equals(l.service);
        if (Services.NAMES[Services.MYMEMORY].equals(l.service) || fromDict || onPhone) {
            TextView via = ui.text(12, ui.sub, Ui.REGULAR);
            via.setText(fromDict ? getString(R.string.via_dictionary) : onPhone ? getString(R.string.via_on_device)
                    : getString(R.string.via_service, l.service));
            via.setPadding(ui.dp(6), ui.dp(4), 0, 0);
            content.addView(via);
        }
        if (meaning) meaningView.fill(l, picture, meaningBox);
        scroll.scrollTo(0, 0);
        if (!l.key().equals(animatedKey)) Feel.appear(content);      // a new word fades in; a refresh does not
        animatedKey = l.key();
    }

    private static boolean r0IsOnDevice(Lookup l) {
        return l != null && OnDevice.SERVICE.equals(l.service);
    }

    private String animatedKey = "";
    /** The word whose translation was shown with "Show translation" (when the meaning comes first). */
    private String revealedWord = "";

    // ------------------------------------------------------------------ voice search

    /** Speak a word you heard: the phone's speech recognition writes it (in the chosen language). */
    private void voiceSearch() {
        Intent probe = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        if (probe.resolveActivity(getPackageManager()) == null) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        if (forced != null) {
            startVoice(forced);
            return;
        }
        Lang[] langs = {Lang.EN, Lang.DE, Lang.FA};
        String[] names = {Lang.EN.label, Lang.DE.label, Lang.FA.label};
        int cur = java.util.Arrays.asList(langs).indexOf(store.voiceLang());
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.voice_which)
                .setSingleChoiceItems(names, cur, (d, i) -> {
                    d.dismiss();
                    store.setVoiceLang(langs[i]);
                    startVoice(langs[i]);
                })
                .show();
    }

    @SuppressWarnings("deprecation")
    private void startVoice(Lang l) {
        Intent it = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        String tag = l == Lang.DE ? "de-DE" : l == Lang.EN ? "en-US" : "fa-IR";
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, tag);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt, l.label));
        voiceLang = l;
        try {
            startActivityForResult(it, VOICE_REQUEST);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (DataNotice.onActivityResult(this, request, result, data)) return;
        if (request != VOICE_REQUEST || result != RESULT_OK || data == null) return;
        java.util.ArrayList<String> heard = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (heard == null || heard.isEmpty()) return;
        List<String> alt = new java.util.ArrayList<>();
        for (String h : heard) {
            String c = Text.clean(h);
            boolean dup = false;
            for (String a : alt) dup |= a.equalsIgnoreCase(c);
            if (!c.isEmpty() && !dup) alt.add(c);
        }
        if (alt.isEmpty()) return;
        if (voiceLang != null) {
            forced = voiceLang;
            updateChips();
        }
        voiceAlternatives = alt.size() > 1 ? alt : new java.util.ArrayList<>();
        setInput(alt.get(0));
        lookup(true);
        hideKeyboard();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == Voice.PERMISSION_REQUEST)
            voice.permissionResult(results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED,
                    results.length > 0);
    }

    /** The first other word the recognizer heard that is a known word of the language looked up in, or null. */
    private String knownAlternative(Lookup l) {
        Words w = Lexicon.words(l.source);
        if (w == null) return null;
        for (String a : voiceAlternatives) {
            if (Text.key(a).equals(Text.key(l.query)) || a.contains(" ")) continue;
            if (Spelling.known(w, a)) return a;
        }
        return null;
    }

    /**
     * The word kinds of the looked-up word, as in a dictionary ("Noun", "Verb · Adjective"): tap one to see
     * that kind's meaning (light as a verb: روشن کردن). The kind shown now is marked.
     */
    private View kindRow(Lookup l) {
        if (!MeaningView.applies(l) || l.results.isEmpty() || Resolver.NUMBER.equals(l.service)) return null;
        String q = Text.clean(l.query);
        java.util.Set<String> dictKinds = new java.util.HashSet<>();
        List<String> dictOrder = new ArrayList<>();
        Dict d = Lexicon.dict(l.source);
        // the typed word's own entry: habe is not the noun die Habe (possessions), so its kinds are the verb's
        Dict.Entry de = d == null ? null : d.own(q, Lexicon.words(Lang.DE));
        if (de != null) {
            List<Lookup.Sense> ss = de.targets.get(l.source == Lang.FA ? Lang.EN : Lang.FA);
            if (ss != null) for (Lookup.Sense x : ss) if (x.pos != null) {
                dictKinds.add(x.pos.toLowerCase(Locale.ROOT));
                dictOrder.add(x.pos);
            }
        }
        boolean noun = l.source == Lang.DE && !q.contains(" ") && germanNoun(q, true) != null
                && (Character.isUpperCase(q.charAt(0)) || dictKinds.isEmpty() || dictKinds.contains("noun"));
        List<String> kinds = Senses.kinds(l, dictKinds, dictOrder, noun);
        if (kinds.isEmpty()) return null;
        String shownKind = Senses.shownKind(l);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(6), 0, 0, ui.dp(10));
        for (String k : kinds) {
            Senses.Option o = kinds.size() > 1 ? Senses.ofKind(l, k) : null;
            boolean on = kinds.size() > 1 && k.equals(shownKind);
            TextView c = ui.text(13, on ? ui.onAccent : ui.accent, Ui.MEDIUM);
            c.setText(k);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(o != null && !on ? 44 : 28));
            c.setPadding(ui.dp(12), ui.dp(3), ui.dp(12), ui.dp(3));
            c.setBackground(on ? ui.round(ui.accent, 14) : o != null ? ui.ripple(ui.outline(ui.bg, ui.accent, 14), 14) : ui.round(ui.accentSoft, 14));
            c.setSelected(on);
            if (o != null && !on) {
                c.setContentDescription(getString(R.string.word_kind_show_desc, k, o.label));
                c.setOnClickListener(v -> chooseSense(l, o, c));
            } else c.setContentDescription(getString(R.string.word_kind_desc, k));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(6);
            row.addView(c, lp);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    // ------------------------------------------------------------------ word family

    private static WordFamily wordFamily() {
        Dict en = Lexicon.dict(Lang.EN), de = Lexicon.dict(Lang.DE);
        return en == null || de == null ? null
                : new WordFamily(en, de, Lexicon.nouns(), Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
    }

    /**
     * The word's family across word kinds (Freund → Freundschaft, freundlich), below the translations: one line
     * with the words, opened (as the user last left it) to a row per word with its kind and meaning; tap a word to
     * translate it. Not shown when the word has no family (or is no single English or German word).
     */
    private View familyCard(Lookup l) {
        LinearLayout box = column();
        familyBox = box;
        familyKey = l.key();
        family = null;
        WordFamily wf = wordFamily();
        if (wf != null && MeaningView.applies(l) && l.source != Lang.FA && !l.results.isEmpty()
                && !Resolver.NUMBER.equals(l.service)) {
            String q = Text.clean(l.query);
            List<String> words = new ArrayList<>();
            words.add(q);
            if (!l.baseForm.isEmpty()) words.add(l.baseForm);
            Resolver r = Lexicon.resolver();
            if (r != null) words.addAll(r.bases(q, l.source));
            family = wf.of(l.source, words.toArray(new String[0]));
        }
        renderFamily(box, family);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        box.setLayoutParams(lp);
        return box;
    }

    private void renderFamily(LinearLayout box, WordFamily.Family f) {
        box.removeAllViews();
        if (f == null || f.isEmpty()) {
            box.setVisibility(View.GONE);
            return;
        }
        box.setVisibility(View.VISIBLE);
        box.setBackground(ui.round(ui.surface, 18));
        boolean open = store.familyOpen();
        String list = f.words();

        // the header: "Word family  Freundschaft, freundlich  ›" — tap to open or close
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(ui.dp(52));
        head.setPadding(ui.dp(16), ui.dp(4), ui.dp(12), ui.dp(4));
        head.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        TextView title = ui.line(14, ui.accent, Ui.MEDIUM);
        title.setText(R.string.word_family);
        head.addView(title);
        TextView words = ui.line(15, ui.text, Ui.REGULAR);
        words.setText(open ? "" : list);
        words.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        head.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView chev = new ImageView(this);
        chev.setImageDrawable(Icons.of(Icons.Kind.CHEVRON, ui.sub));
        chev.setRotation(open ? 90 : 0);
        chev.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(chev, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        head.setClickable(true);
        head.setFocusable(true);
        head.setContentDescription(getString(open ? R.string.family_open_desc : R.string.family_closed_desc, list));
        head.setOnClickListener(v -> {
            boolean now = !store.familyOpen();
            store.setFamilyOpen(now);
            renderFamily(box, f);
            if (now && box.getChildCount() > 1) Feel.appear(box.getChildAt(1));
        });
        box.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!open) return;

        LinearLayout rows = column();
        rows.setPadding(0, 0, 0, ui.dp(8));
        // the word itself first, with its kind: where the others stand next to it
        rows.addView(familyRow(f.kind, f.kind, "", f.word, getString(R.string.family_this_word), "", null));
        for (java.util.Map.Entry<String, List<WordFamily.Member>> e : f.byKind.entrySet()) {
            boolean firstOfKind = true;
            for (WordFamily.Member m : e.getValue()) {
                rows.addView(familyRow(firstOfKind ? m.kind : "", m.kind, m.article, m.word, m.fa, m.en, () -> openWord(m.word, f.lang)));
                firstOfKind = false;
            }
        }
        if (f.adverbNote) {
            TextView note = ui.text(13, ui.sub, Ui.REGULAR);
            note.setText(f.adverbEn.isEmpty() ? getString(R.string.family_adverb_plain, f.word)
                    : getString(R.string.family_adverb, f.word, f.adverbEn));
            note.setLineSpacing(0, 1.2f);
            note.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(4));
            rows.addView(note);
        }
        box.addView(rows);
    }

    /**
     * One word of the family: its kind ({@code label}, shown on the first word of a kind), (article and) word, and
     * its Persian and English meaning. {@code open} null: the looked-up word itself, not tappable.
     */
    private View familyRow(String label, String kind, String article, String word, String fa, String en, Runnable open) {
        boolean self = open == null;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(48));
        row.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        TextView k = ui.line(12, ui.sub, Ui.MEDIUM);
        k.setText(label);
        row.addView(k, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.27f));

        LinearLayout w = new LinearLayout(this);
        w.setGravity(Gravity.CENTER_VERTICAL);
        if (!article.isEmpty()) {
            TextView a = ui.text(12, ui.sub, Ui.REGULAR);
            a.setSingleLine(true);
            a.setText(article);
            a.setPadding(0, 0, ui.dp(4), 0);
            w.addView(a);
        }
        TextView t = ui.line(16, self ? ui.accent : ui.text, Ui.MEDIUM);
        t.setText(word);
        w.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.38f);
        wp.rightMargin = ui.dp(8);
        row.addView(w, wp);

        LinearLayout m = column();
        TextView faView = ui.line(self ? 13 : 15, self ? ui.sub : ui.text, Ui.REGULAR);
        faView.setText(fa);
        Ui.bidi(faView);
        m.addView(faView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!en.isEmpty()) {
            TextView enView = ui.line(12, ui.sub, Ui.REGULAR);
            enView.setText(en);
            Ui.bidi(enView);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ep.topMargin = ui.dp(2);
            m.addView(enView, ep);
        }
        row.addView(m, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f));
        if (!self) {
            row.setBackground(ui.ripple(ui.round(ui.surface, 12), 12));
            row.setClickable(true);
            row.setFocusable(true);
            String meaning = fa.isEmpty() ? en : en.isEmpty() ? fa : fa + ", " + en;
            row.setContentDescription(meaning.isEmpty() ? getString(R.string.suggestion_desc, word)
                    : getString(R.string.family_member_desc, kind, (article + " " + word).trim(), meaning));
            row.setOnClickListener(v -> open.run());
        }
        return row;
    }

    /** "You said: … · or: a, b" — tap another spelling the recognizer heard. */
    private View alternativesRow(Lookup l) {
        LinearLayout box = column();
        box.setPadding(ui.dp(6), 0, 0, ui.dp(10));
        TextView h = ui.line(13, ui.sub, Ui.MEDIUM);
        h.setText(R.string.voice_or);
        box.addView(h);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (String a : voiceAlternatives) {
            if (Text.key(a).equals(Text.key(l.query))) continue;
            TextView chip = ui.pill(a, false);
            chip.setContentDescription(getString(R.string.suggestion_desc, a));
            chip.setOnClickListener(v -> {
                setInput(a);
                lookup(true);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            lp.topMargin = ui.dp(6);
            row.addView(chip, lp);
        }
        hs.addView(row);
        box.addView(hs);
        return box;
    }

    // ------------------------------------------------------------------ home: the tools above the recent words

    /**
     * The tools above the recent words: Scan text and Words from a text (voice search is in the field). Review,
     * the practices and the saved words are in the Learn, Practice and Me tabs.
     */
    private View toolsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, ui.dp(4), 0, ui.dp(6));
        String[] labels = {getString(R.string.scan_text), getString(R.string.text_words)};
        Icons.Kind[] icons = {Icons.Kind.CAMERA, Icons.Kind.LIST};
        Class<?>[] screens = {ScanActivity.class, TextWordsActivity.class};
        for (int i = 0; i < labels.length; i++) {
            LinearLayout t = ui.actionPill(icons[i], labels[i]);
            final Class<?> screen = screens[i];
            t.setOnClickListener(Ui.once(v -> {
                hideKeyboard();
                startActivity(new Intent(this, screen));
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48));
            if (i > 0) lp.leftMargin = ui.dp(10);
            row.addView(t, lp);
        }
        // a large text size may make the row wider than the screen: it then scrolls sideways
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    /** "Translation | Meaning": which comes first. The choice is remembered. */
    private View modeSwitch(Lookup l, boolean detected, boolean corrected) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, 0, 0, ui.dp(10));
        String[] names = {getString(R.string.mode_translation), getString(R.string.mode_meaning)};
        for (int i = 0; i < 2; i++) {
            boolean meaningMode = i == 1;
            boolean on = store.meaningFirst() == meaningMode;
            TextView t = ui.text(13, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(34));
            t.setBackground(ui.ripple(on ? ui.round(ui.accent, 17) : ui.outline(ui.surface, ui.line, 17), 17));
            t.setSelected(on);
            t.setContentDescription(getString(meaningMode ? R.string.mode_meaning_desc : R.string.mode_translation_desc));
            t.setOnClickListener(v -> {
                if (store.meaningFirst() == meaningMode) return;
                store.setMeaningFirst(meaningMode);
                showLookup(l, detected, corrected);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i == 1) lp.leftMargin = ui.dp(8);
            row.addView(t, lp);
        }
        return row;
    }

    /** Star: saves the word in the notebook (choosing a folder when there are folders); tap again to remove. */
    private ImageButton starButton(Lookup l) {
        Notebook nb = Store.notebook(this);
        // German nouns are saved with their capital (typed "tisch" → "Tisch")
        String word = l.source == Lang.DE ? Lexicon.germanCase(Text.clean(l.query)) : Text.clean(l.query);
        ImageButton star = ui.iconButton(Icons.Kind.STAR, ui.sub, "");
        Runnable update = () -> {
            boolean saved = nb.isSaved(l.source, word);
            star.setImageDrawable(Icons.of(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, saved ? ui.accent : ui.sub));
            String d = getString(saved ? R.string.unsave_word : R.string.save_word);
            star.setContentDescription(d);
            star.setTooltipText(d);
        };
        update.run();
        star.setOnClickListener(v -> {
            if (nb.isSaved(l.source, word)) {
                nb.unsave(l.source, word);
                Toast.makeText(this, R.string.word_unsaved, Toast.LENGTH_SHORT).show();
                update.run();
                Feel.tick(star);
                return;
            }
            List<String> folders = nb.folders();
            if (folders.isEmpty()) {
                nb.save(l.source, word, Notebook.summary(l), "", System.currentTimeMillis());
                Toast.makeText(this, R.string.word_saved, Toast.LENGTH_SHORT).show();
                update.run();
                Feel.pop(star);
                return;
            }
            FolderPicker.choose(this, ui, nb, getString(R.string.save_to), "", f -> {
                nb.save(l.source, word, Notebook.summary(l), f, System.currentTimeMillis());
                Toast.makeText(this, f.isEmpty() ? getString(R.string.word_saved) : getString(R.string.saved_to, f),
                        Toast.LENGTH_SHORT).show();
                update.run();
                Feel.pop(star);
            });
        });
        return star;
    }

    /** "Did you mean house?" — tap to look up the corrected word instead. */
    private View suggestionRow(String suggestion) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(ui.ripple(ui.round(ui.accentSoft, 18), 18));
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        row.setMinimumHeight(ui.dp(56));
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = ui.line(13, ui.sub, Ui.MEDIUM);
        label.setText(R.string.did_you_mean);
        row.addView(label);
        TextView word = ui.text(18, ui.accent, Ui.MEDIUM);
        word.setText(suggestion);
        Ui.bidi(word);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = ui.dp(2);
        row.addView(word, wp);
        row.setContentDescription(getString(R.string.did_you_mean_desc, suggestion));
        row.setOnClickListener(v -> {
            setInput(suggestion);
            lookup(true);
            hideKeyboard();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        row.setLayoutParams(lp);
        return row;
    }

    /**
     * "Examples" and "Conjugation" under the translations (the translation itself stays at the top),
     * each shown only when it has something to show.
     */
    private View actionRow(Lookup l) {
        boolean examples = sheets.hasExamples(l);
        java.util.Map<Lang, String> verbs = Verbs.of(l);
        java.util.Map<Lang, List<Phrasal.Entry>> families = Lexicon.families(verbs);
        List<View> tiles = new java.util.ArrayList<>();
        if (examples) {
            LinearLayout b = ui.actionTile(Icons.Kind.EXAMPLES, getString(R.string.examples));
            b.setOnClickListener(Ui.once(v -> {
                saveNow();
                sheets.showExamples(l);
            }));
            tiles.add(b);
        }
        if (!verbs.isEmpty()) {
            LinearLayout b = ui.actionTile(Icons.Kind.TABLE, getString(R.string.conjugation));
            b.setOnClickListener(Ui.once(v -> {
                saveNow();
                sheets.showConjugation(verbs, l.source);
            }));
            tiles.add(b);
        }
        if (!families.isEmpty()) {
            boolean english = families.containsKey(Lang.EN);
            LinearLayout b = ui.actionTile(Icons.Kind.FAMILY, getString(english ? R.string.phrasal_verbs : R.string.prefix_verbs));
            b.setOnClickListener(Ui.once(v -> {
                saveNow();
                sheets.showFamilies(families, verbs, l.source, this::openWord);
            }));
            tiles.add(b);
        }
        List<Grammar.Lesson> lessons = Lexicon.lessonsFor(l, verbs, 8);
        if (!lessons.isEmpty()) {
            LinearLayout b = ui.actionTile(Icons.Kind.BOOK, getString(R.string.grammar));
            b.setOnClickListener(Ui.once(v -> {
                saveNow();
                showGrammar(l, lessons);
            }));
            tiles.add(b);
        }
        if (tiles.isEmpty()) return null;
        // up to three in a row; four as two rows of two, so every label fits
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, ui.dp(12));
        int perRow = tiles.size() == 4 ? 2 : tiles.size();
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rp.topMargin = ui.dp(10);
                box.addView(row, rp);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i % perRow > 0) lp.leftMargin = ui.dp(10);
            row.addView(tiles.get(i), lp);
        }
        return box;
    }

    /** The grammar lessons about the looked-up word (e.g. separable verbs for "fernsehen"). */
    private void showGrammar(Lookup l, List<Grammar.Lesson> lessons) {
        Sheet sheet = new Sheet(this, ui, getString(R.string.grammar_for_word), Text.clean(l.query));
        Lang explain = store.explainLang();
        for (Grammar.Lesson x : lessons)
            sheet.body.addView(GrammarViews.row(this, ui, x, explain, true, v -> startActivity(new Intent(this, LessonActivity.class)
                    // no path behind the word's lesson: its "Back to path" opens the Grammar reference
                    .putExtra(LessonActivity.EXTRA_ID, x.id).putExtra(LessonActivity.EXTRA_TO_REFERENCE, true))));
        TextView all = ui.pill(getString(R.string.grammar_all), false);
        all.setOnClickListener(v -> {
            sheet.dialog.dismiss();
            startActivity(new Intent(this, GrammarActivity.class));
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = ui.dp(4);
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.body.addView(all, ap);
        sheet.show();
    }

    /** Translates a word chosen in a panel (a phrasal verb, a prefix verb). */
    private void openWord(String word) {
        openWord(word, null);
    }

    /** Translates a word chosen in a panel, as {@code lang} (null: automatic) — "Hand" of a German group is German. */
    private void openWord(String word, Lang lang) {
        if (lang != null) forceOnce(lang);
        else {
            forced = null;
            forcedOnce = false;
            updateChips();
        }
        setInput(word);
        lookup(true);
        hideKeyboard();
    }

    /** Looks up the next word as {@code l}; the chip goes back to automatic when the user types again. */
    private void forceOnce(Lang l) {
        if (forced == l && !forcedOnce) return;   // the user's own chip already says so: keep it
        forced = l;
        forcedOnce = true;
        updateChips();
    }

    // DetailSheets.Host
    @Override public boolean canSpeak(Lang l) {
        return speakable.contains(l);
    }

    @Override public Engine engine() {
        return engine;
    }

    @Override public int service() {
        return store.service();
    }

    /**
     * "Other spellings": the next best corrections of what was typed, under "Did you mean" or "Showing
     * results for" — tap one to look it up.
     */
    private View otherSpellings(String shown, Lookup l) {
        String typed = Text.clean(input.getText().toString());
        // what the recognizer also heard comes first (not the word looked up, nor the one suggested)
        List<String> heard = new ArrayList<>();
        for (String a : voiceAlternatives) {
            if (Text.key(a).equals(Text.key(l.query)) || Text.key(a).equals(Text.key(shown))) continue;
            heard.add(a);
        }
        if ((typed.contains(" ") || typed.isEmpty()) && heard.isEmpty()) return null;
        // the search takes a moment on a slow phone: done in the background, the row appears when ready
        LinearLayout holder = column();
        int gen = generation;
        new Thread(() -> {
            List<String> words = new ArrayList<>();
            for (String a : heard) if (words.size() < 3) words.add(a);
            int max = Math.min(5, words.size() + 3);
            for (Spelling.Candidate c : typed.contains(" ") || typed.isEmpty() ? new ArrayList<Spelling.Candidate>()
                    : Lexicon.spellings(typed, forced, 6)) {
                // not the word shown, nor just a form of it (Kühlschrank → Kühlschränke), nor one already there
                String k = c.word.toLowerCase(Locale.ROOT), sh = shown.toLowerCase(Locale.ROOT);
                if (k.equals(sh) || sh.length() >= 4 && (k.startsWith(sh) || Words.fold(Lang.DE, k).startsWith(Words.fold(Lang.DE, sh)))) continue;
                boolean dup = false;
                for (String w : words) dup |= Text.key(w).equals(Text.key(c.word));
                if (!dup && words.size() < max) words.add(c.word);
            }
            runOnUiThread(() -> {
                if (gen != generation || isDestroyed() || words.isEmpty()) return;
                holder.addView(spellingRow(words));
            });
        }, "spellings").start();
        return holder;
    }

    private View spellingRow(List<String> words) {
        LinearLayout box = column();
        TextView h = ui.line(12, ui.sub, Ui.MEDIUM);
        h.setText(R.string.other_spellings);
        box.addView(h);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (String w : words) {
            TextView c = ui.line(15, ui.text, Ui.MEDIUM);
            c.setText(w);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(44));
            c.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            c.setBackground(ui.ripple(ui.outline(ui.bg, ui.line, 22), 22));
            c.setContentDescription(getString(R.string.suggestion_desc, w));
            c.setOnClickListener(v -> {
                setInput(w);
                lookup(true);
                hideKeyboard();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            row.addView(c, lp);
        }
        hs.addView(row);
        box.addView(hs, Page.full(ui.dp(6), 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(14);
        box.setLayoutParams(lp);
        return box;
    }

    /**
     * Today's word in the language being learned, of the learner's level, on a card with a picture: the word
     * (a German noun with its article) with a speaker, its kind, and its meaning in the other two languages;
     * the star saves it. The day's word is kept, so it stays the same all day, also once saved from the card.
     * A picture of the word itself is looked for in the background (once a day, unless turned off in
     * Settings) and shown at the card's end; when there is none, the card has no picture (never one of
     * another word). A tap looks the word up.
     */
    private View wordOfDayCard() {
        Lang learning = store.learning();
        Notebook nb = Store.notebook(this);
        long now = System.currentTimeMillis();
        long day = Progress.day(now);
        dailyCard = false;
        dailyKey = "";
        String level = store.myLevel(learning);
        String[] today = WordOfDay.forToday(store.dailyWord(), Lexicon.levels(learning), Lexicon.dict(learning), learning, level, now,
                x -> nb.isSaved(learning, x) || learning == Lang.DE && nb.isSaved(learning, Lexicon.germanCase(x)));
        if (today == null) return null;
        if (today[1] != null) store.setDailyWord(today[1]);
        String w = today[0];
        String word = learning == Lang.DE ? Lexicon.germanCase(w) : w;
        Dict dict = Lexicon.dict(learning);
        Lookup l = dict == null ? null : dict.lookup(word, now);
        String kind = l == null || l.results.isEmpty() || l.results.get(0).senses.isEmpty() ? ""
                : l.results.get(0).senses.get(0).pos.toLowerCase(Locale.ROOT);
        // an article and plural only for a noun (manchmal is no compound of "Mal": the dictionary says adverb)
        Nouns.Info noun = learning == Lang.DE && kind.startsWith("noun") ? germanNoun(word, true) : null;
        // a picture only of a thing, an action or a quality: an adverb's photo is of its letters on a sign
        boolean picturable = kind.startsWith("noun") || kind.startsWith("verb") || kind.startsWith("adj");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        DayPicture scene = new DayPicture(ui.dark, ui.surface, ui.dp(20));
        card.setBackground(ui.ripple(scene, 20));
        // the photo is cut to the card's rounded corners (the background's outline, see DayPicture)
        card.setClipToOutline(true);
        card.setPadding(ui.dp(18), ui.dp(10), ui.dp(10), ui.dp(8));
        card.setMinimumHeight(ui.dp(190));

        // Word of the day · B1                                    ☆
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView sun = new ImageView(this);
        sun.setImageDrawable(Icons.of(Icons.Kind.SUNRISE, ui.accent));
        head.addView(sun, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        TextView h = ui.line(15, ui.text, Ui.MEDIUM);
        h.setText(getString(R.string.word_of_day, level));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        hp.leftMargin = ui.dp(8);
        head.addView(h, hp);
        if (l != null) {
            ImageButton star = starButton(l);
            star.setBackground(ui.ripple(ui.round(ui.dark ? 0x40101828 : 0xD9FFFFFF, 20), 20));
            int sp = ui.dp(10);
            star.setPadding(sp, sp, sp, sp);
            head.addView(star, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        }
        card.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(44)));
        scene.setTop(ui.dp(54));                         // a drawing's tile under the header's star

        // the text takes the whole width; once a picture is shown it keeps to the card's start
        LinearLayout body = new LinearLayout(this);
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        body.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 64));
        View room = new View(this);
        body.addView(room, new LinearLayout.LayoutParams(0, 1, 0));

        WordRow wordRow = new WordRow(this);
        wordRow.setGravity(Gravity.CENTER_VERTICAL);
        CharSequence shownWord = noun != null ? withArticle(noun, word) : word;
        int len = word.length();
        TextView big = ui.text(len <= 8 ? 32 : len <= 12 ? 26 : 22, ui.text, Ui.MEDIUM);
        big.setTypeface(android.graphics.Typeface.create(big.getTypeface(), android.graphics.Typeface.BOLD));
        big.setText(shownWord);
        // a long compound (die Geschwindigkeitsbegrenzung) breaks with a hyphen instead of being cut, the article
        // on its own line if need be
        big.setTextLocale(learning == Lang.DE ? Locale.GERMAN : Locale.ENGLISH);
        big.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_FULL);
        big.setMaxLines(4);
        big.setEllipsize(android.text.TextUtils.TruncateAt.END);   // only at a very large text size
        // the speaker right after the word, in the same place with a picture or without (see WordRow)
        wordRow.addView(big, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dailySpeaker = Speech.canSpeak(learning);
        if (dailySpeaker) {
            ImageButton say = ui.speakButton(noun != null ? spokenNoun(noun, word) : word, learning);
            android.graphics.drawable.LayerDrawable ic = new android.graphics.drawable.LayerDrawable(
                    new android.graphics.drawable.Drawable[]{Icons.of(Icons.Kind.SPEAK, ui.accent)});
            ic.setLayerSize(0, ui.dp(20), ui.dp(20));
            say.setImageDrawable(ic);
            say.setBackground(ui.ripple(ui.round(ui.accentSoft, 20), 20));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
            sp.leftMargin = ui.dp(10);
            wordRow.addView(say, sp);
        }
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = ui.dp(4);
        text.addView(wordRow, wp);

        // DE  noun  · Plural die Berge
        StringBuilder said = new StringBuilder(getString(R.string.word_of_day, level)).append(": ")
                .append(noun != null ? spokenNoun(noun, word) : word);
        LinearLayout kindRow = new LinearLayout(this);
        kindRow.setGravity(Gravity.CENTER_VERTICAL);
        kindRow.addView(langChip(learning));
        if (!kind.isEmpty()) {
            TextView k = ui.line(12, ui.accent, Ui.MEDIUM);
            k.setText(kind);
            k.setBackground(ui.round(ui.accentSoft, 10));
            k.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            kp.leftMargin = ui.dp(8);
            kindRow.addView(k, kp);
            said.append(", ").append(kind);
        }
        String plural = noun == null || noun.pluralOnly ? "" : noun.plural();
        if (!plural.isEmpty() && !plural.equals(word)) {
            TextView pl = ui.text(13, ui.sub, Ui.REGULAR);           // a long plural wraps, never cut
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(getString(R.string.plural)).append(' ');
            b.append(pluralArticle()).append(' ').append(plural);
            pl.setText(b);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            pp.leftMargin = ui.dp(8);
            kindRow.addView(pl, pp);
            said.append(", ").append(getString(R.string.plural)).append(' ').append(pluralArticle().toString()).append(' ').append(plural);
        }
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kp.topMargin = ui.dp(4);
        text.addView(kindRow, kp);

        // its meaning in the other two languages, Persian last
        if (l != null) for (Lang t : new Lang[]{learning == Lang.DE ? Lang.EN : Lang.DE, Lang.FA}) {
            for (Lookup.Result r : l.results) {
                if (r.lang != t) continue;
                String m = r.summary(1);
                if (m.isEmpty()) continue;
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(langChip(t));
                TextView v = ui.text(16, ui.text, Ui.REGULAR);
                v.setText(m);
                v.setMaxLines(2);
                v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                if (t == Lang.FA) Ui.bidi(v);
                // as wide as the meaning: a short Persian one stays next to its label, not at the column's end
                LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vp.leftMargin = ui.dp(10);
                row.addView(v, vp);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.topMargin = ui.dp(8);
                text.addView(row, rp);
                said.append(". ").append(t.label).append(": ").append(m);
            }
        }
        card.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // who the picture is by, once there is one
        TextView credit = ui.line(10, ui.sub, Ui.REGULAR);
        credit.setVisibility(View.GONE);
        // on a small backing of the card's colour, so it stays readable over any photo
        credit.setBackground(ui.round((ui.surface & 0x00FFFFFF) | 0xE6000000, 8));
        credit.setPadding(ui.dp(6), ui.dp(1), ui.dp(6), ui.dp(1));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.END;
        cp.topMargin = ui.dp(4);
        cp.rightMargin = ui.dp(6);
        card.addView(credit, cp);

        card.setContentDescription(said);
        card.setOnClickListener(v -> openWord(word, learning));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        lp.topMargin = ui.dp(4);
        card.setLayoutParams(lp);
        dailyKey = day + "|" + learning.code + "|" + word;
        dailyCard = true;
        dailyScene = scene;
        dailyCredit = credit;
        dailyRoom = room;
        if (l != null && picturable && store.dailyPictures()) dailyPicture(l, word, day);
        return card;
    }

    /** "DE", "EN", "FA" on the language's colour, before a line in that language. */
    private TextView langChip(Lang l) {
        TextView c = ui.line(10, 0xFFFFFFFF, Ui.MEDIUM);
        c.setText(l.code.toUpperCase(Locale.ROOT));
        c.setTypeface(android.graphics.Typeface.create(c.getTypeface(), android.graphics.Typeface.BOLD));
        c.setGravity(Gravity.CENTER);
        c.setMinWidth(ui.dp(26));
        c.setPadding(ui.dp(5), ui.dp(1), ui.dp(5), ui.dp(1));
        c.setBackground(ui.round(ui.langColor(l), 5));
        c.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return c;
    }

    /** Whether the home page shows a word of the day, drawn with a speaker (as {@link Speech#canSpeak} said then). */
    private boolean dailyCard, dailySpeaker;
    /** The card on screen now ("day|lang|word"), its background, credit line and the room kept for a picture. */
    private String dailyKey = "";
    private DayPicture dailyScene;
    private TextView dailyCredit;
    private View dailyRoom;

    /**
     * The search for the day's picture, for the whole app run (a screen turned or opened again does not start
     * a second one; its result goes to the screen shown by then): the word being looked for, the screen to
     * show it on, and the search that last failed for want of internet and when. Used on the main thread only.
     */
    private static String dailyLoading = "", dailyFailed = "";
    private static long dailyFailedAt;
    /** How many times in a row the search for {@link #dailyFailed} did not get an answer from every source. */
    private static int dailyTries;
    private static java.lang.ref.WeakReference<MainActivity> dailyHost = new java.lang.ref.WeakReference<>(null);

    /**
     * The picture of today's word for its card: the one kept for today (from memory, or downloaded again),
     * else looked for as the meaning page does (the page's own picture, a drawing, a photo tagged with exactly
     * that word), once a day. Nothing is shown when nothing fits.
     */
    private void dailyPicture(Lookup l, String word, long day) {
        String key = dailyKey;
        dailyHost = new java.lang.ref.WeakReference<>(this);
        String[] kept = WordOfDay.picture(store.dailyPicture(), day, l.source, word);
        if (kept != null && WordOfDay.NONE.equals(kept[0])) return;
        if (kept != null) {
            android.graphics.Bitmap b = Net.cachedBitmap(kept[0]);
            if (b != null) {
                showDailyPicture(b, kept[1]);
                return;
            }
        }
        if (key.equals(dailyLoading)) return;
        // no internet a moment ago: not tried again each time the home page is shown
        if (key.equals(dailyFailed) && android.os.SystemClock.elapsedRealtime() - dailyFailedAt < 10 * 60_000L) return;
        dailyLoading = key;
        Store prefs = store;
        // not on the meaning page's picture threads: the word looked up first never waits behind this one
        Net.run(() -> {
            String url, source;
            if (kept != null) {
                url = kept[0];
                source = kept[1];
            } else {
                Meaning text = MeaningSource.loadText(l, Net::get, Lexicon.resolver());
                Meaning p = text == null ? null : MeaningSource.loadPicture(text, l, Net::get, Lexicon.resolver(), MeaningSource.PICTURE_TIME);
                if (p == null || p.image.isEmpty()) {
                    // every source answered and none had a picture: not asked again today; else (a source did
                    // not answer) asked again later, a few times
                    boolean sure = text != null && !text.incomplete && p != null && !p.incomplete;
                    return new Object[]{null, sure ? WordOfDay.NONE : null, "partial"};
                }
                url = Meaning.fileUrl(p.image, 400);
                if (url.startsWith("http://")) url = "https://" + url.substring(7);
                source = p.imageSource;
            }
            try {
                return new Object[]{Net.bitmap(url, 700), url, source};
            } catch (java.io.IOException e) {
                // the address answers, but not with a picture: none for today; no internet: tried again later
                String m = String.valueOf(e.getMessage());
                boolean gone = m.startsWith("HTTP 4") && !m.startsWith("HTTP 429");   // 429: too many asks, later
                if (gone || m.equals("not a picture") || m.equals("too big")) return new Object[]{null, WordOfDay.NONE, ""};
                throw e;
            }
        }, (r, err) -> {
            if (key.equals(dailyLoading)) dailyLoading = "";
            boolean partly = r != null && r[1] == null;    // answered, but a source did not
            if (r == null || partly) {                     // no internet, or a source did not answer
                dailyTries = key.equals(dailyFailed) ? dailyTries + 1 : 1;
                dailyFailed = key;
                dailyFailedAt = android.os.SystemClock.elapsedRealtime();
                // asked three times with a source that keeps failing: no picture today
                if (!partly || dailyTries < 3 || !prefs.dailyPictures()) return;
                r = new Object[]{null, WordOfDay.NONE, ""};
            }
            String url = (String) r[1];
            MainActivity host = dailyHost.get();
            // kept for today (the preferences need no screen), unless the card shows another word by now
            boolean current = (host == null || key.equals(host.dailyKey)) && prefs.dailyPictures();
            if (current) {
                String record = WordOfDay.pictureRecord(day, l.source, word, url, (String) r[2]);
                // an address that cannot be kept: none for today, so the search is not made again and again
                prefs.setDailyPicture(!record.isEmpty() ? record : WordOfDay.pictureRecord(day, l.source, word, WordOfDay.NONE, ""));
            }
            if (r[0] == null || host == null || host.isDestroyed() || !current) return;
            host.showDailyPicture((android.graphics.Bitmap) r[0], (String) r[2]);
        });
    }

    /** The picture on the card, the text kept to the card's start beside it, and who it is by. */
    private void showDailyPicture(android.graphics.Bitmap b, String source) {
        if (dailyScene == null || dailyCredit == null) return;
        dailyScene.setPicture(b, Pictograms.SOURCE.equals(source));
        if (dailyRoom != null) {
            LinearLayout.LayoutParams rp = (LinearLayout.LayoutParams) dailyRoom.getLayoutParams();
            rp.weight = 36;
            dailyRoom.setLayoutParams(rp);
        }
        dailyCredit.setText(MeaningView.credit(this, source));
        dailyCredit.setVisibility(View.VISIBLE);
    }

    /** "Watch out": the word looks like one of another language but means something else (Gift: poison). */
    private View falseFriendRow(Lookup l) {
        FalseFriends ff = FalseFriends.get();
        Lang explain = store.explainLang();
        String note = ff == null ? null : ff.note(l, explain);
        if (note == null) return null;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(ui.outline(ui.surface, ui.langColor(Lang.DE), 18));
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        TextView label = ui.line(13, ui.langColor(Lang.DE), Ui.MEDIUM);
        label.setText(R.string.false_friend);
        row.addView(label);
        TextView t = ui.text(15, ui.text, Ui.REGULAR);
        t.setText(explain == Lang.FA ? Grammar.isolateLatin(note) : note);
        t.setLineSpacing(0, 1.25f);
        GrammarViews.direction(t, explain);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = ui.dp(4);
        row.addView(t, tp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        row.setLayoutParams(lp);
        return row;
    }

    private View correctedRow(String corrected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(ui.round(ui.accentSoft, 18));
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        TextView label = ui.line(13, ui.sub, Ui.MEDIUM);
        label.setText(R.string.showing_results_for);
        row.addView(label);
        TextView word = ui.text(18, ui.accent, Ui.MEDIUM);
        word.setText(corrected);
        Ui.bidi(word);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = ui.dp(2);
        row.addView(word, wp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        row.setLayoutParams(lp);
        return row;
    }

    // ------------------------------------------------------------------ German articles

    /**
     * Article and plural of a German noun from the built-in list. Words from the translation service count
     * only when capitalised (German nouns always are); a typed word may be in lower case ({@code typed}).
     */
    private Nouns.Info germanNoun(String word, boolean typed) {
        Nouns n = Lexicon.nouns();
        String w = Text.clean(word);
        if (n == null || w.isEmpty() || w.contains(" ")) return null;
        if (!typed && !Character.isUpperCase(w.charAt(0))) return null;
        return n.lookup(w);
    }

    private int articleColor(String article) {
        switch (article) {
            case "der": return ui.dark ? 0xFF7AB0FF : 0xFF2563EB;
            case "die": return ui.dark ? 0xFFF87171 : 0xFFDC2626;
            default: return ui.dark ? 0xFF4ADE80 : 0xFF16A34A;
        }
    }

    /** The plural "die" is not feminine: shown in a neutral colour. */
    private CharSequence pluralArticle() {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder("die");
        b.setSpan(new android.text.style.ForegroundColorSpan(ui.sub), 0, 3, 0);
        b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, 3, 0);
        return b;
    }

    /** "der", "die" or "das" in its colour (blue / red / green, as in most German textbooks). */
    private CharSequence coloredArticles(String articles) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        String[] parts = articles.split(" / ");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) b.append(" / ");
            int st = b.length();
            b.append(parts[i]);
            b.setSpan(new android.text.style.ForegroundColorSpan(articleColor(parts[i])), st, b.length(), 0);
            b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, b.length(), 0);
        }
        return b;
    }

    /** "das Haus"; for a plural form ("Häuser") the plural article "die". */
    private CharSequence withArticle(Nouns.Info n, String shownWord) {
        boolean plural = !n.noun.equalsIgnoreCase(shownWord) && n.plurals.contains(shownWord);
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        b.append(plural || n.pluralOnly ? pluralArticle() : coloredArticles(n.articles()));
        b.append(' ').append(shownWord);
        return b;
    }

    /** What a speaker says for a German noun: "das Haus" (the first article), "die Häuser" for a plural. */
    private static String spokenNoun(Nouns.Info n, String shownWord) {
        boolean plural = !n.noun.equalsIgnoreCase(shownWord) && n.plurals.contains(shownWord);
        String article = plural ? "die" : n.articles().split(" / ")[0].trim();
        return article.isEmpty() ? shownWord : article + " " + shownWord;
    }

    /** {@code v} with a speaker for {@code text} at its end, when there is a voice for the language. */
    private View withSay(View v, String text, Lang l) {
        return speakable.contains(l) ? ui.withSpeaker(v, text, l) : v;
    }

    /** Small line under a German noun: its plural (or its singular, when the plural is shown). */
    private View otherNumber(Nouns.Info n, String shownWord) {
        boolean plural = !n.noun.equalsIgnoreCase(shownWord) && n.plurals.contains(shownWord);
        String other = plural ? n.noun : n.plural();
        if (other.isEmpty() || other.equals(shownWord)) return null;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = ui.line(13, ui.sub, Ui.REGULAR);
        label.setText(plural ? R.string.singular : R.string.plural);
        row.addView(label);
        TextView v = ui.line(15, ui.text, Ui.MEDIUM);
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        b.append(plural && !n.pluralOnly ? coloredArticles(n.articles()) : pluralArticle()).append(' ').append(other);
        v.setText(b);
        v.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = ui.dp(8);
        row.addView(v, lp);
        if (speakable.contains(Lang.DE)) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            row.addView(ui.speakButton(v.getText().toString(), Lang.DE), ui.speakParams());
        }
        row.setPadding(0, ui.dp(4), 0, 0);
        return row;
    }

    /** Noun meanings with their articles: "das Haus, das Heim, die Wohnung". */
    private CharSequence nounsWithArticles(List<String> terms, String sep) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) b.append(sep);
            String t = terms.get(i);
            Nouns.Info n = germanNoun(t, false);
            if (n != null) b.append(withArticle(n, t));
            else b.append(t);
        }
        return b;
    }

    /** For a German noun that was typed: "das Haus · Plural die Häuser" under the language line. */
    private View typedNounRow(Lookup l) {
        if (l.source != Lang.DE) return null;
        String q = Text.clean(l.query);
        if (q.isEmpty() || q.contains(" ")) return null;
        boolean nounMeaning = Character.isUpperCase(q.charAt(0));
        for (Lookup.Result r : l.results) {
            if (!r.senses.isEmpty() && r.senses.get(0).pos.toLowerCase(Locale.ROOT).startsWith("noun")) nounMeaning = true;
            if (!r.senses.isEmpty() && !r.senses.get(0).pos.toLowerCase(Locale.ROOT).startsWith("noun")
                    && !Character.isUpperCase(q.charAt(0))) return null;
        }
        if (!nounMeaning) return null;
        Nouns.Info n = germanNoun(q, true);
        if (n == null) return null;
        String shown = Character.toUpperCase(q.charAt(0)) + q.substring(1);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 18));
        box.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        TextView word = ui.text(22, ui.text, Ui.REGULAR);
        word.setText(withArticle(n, shown));
        word.setTextIsSelectable(true);
        box.addView(withSay(word, spokenNoun(n, shown), Lang.DE));
        View other = otherNumber(n, shown);
        if (other != null) box.addView(other);
        box.setContentDescription(getString(R.string.german_noun_desc, n.articles(), n.noun));
        View parts = partsView(shown);
        if (parts != null) box.addView(parts);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        box.setLayoutParams(lp);
        return box;
    }

    /**
     * The parts of a German compound the dictionary does not have as a whole, each with its translation;
     * tap a part to look it up. "Female form of …" for a -in word.
     */
    private View partsView(String word) {
        Resolver res = Lexicon.resolver();
        Compounds.Split s = res.compounds == null ? null : res.compounds.split(word);
        if (s == null) return null;
        LinearLayout box = column();
        box.setPadding(0, ui.dp(10), 0, 0);
        TextView h = ui.line(12, ui.sub, Ui.MEDIUM);
        h.setText(R.string.word_parts);
        box.addView(h);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < s.parts.size(); i++) {
            Compounds.Part p = s.parts.get(i);
            if (i > 0) {
                TextView plus = ui.text(16, ui.sub, Ui.REGULAR);
                plus.setText("+");
                plus.setPadding(ui.dp(6), 0, ui.dp(6), 0);
                plus.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(plus);
            }
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
            chip.setBackground(ui.ripple(ui.outline(ui.bg, ui.line, 12), 12));
            chip.setMinimumHeight(ui.dp(44));
            TextView t = ui.line(15, ui.text, Ui.MEDIUM);
            t.setText(p.base);
            chip.addView(t);
            String[] tr = res.compounds.translate(p.base);
            String meaning = tr == null ? "" : tr[0];
            if (!meaning.isEmpty()) {
                TextView m = ui.line(12, ui.sub, Ui.REGULAR);
                m.setText(meaning);
                chip.addView(m);
            }
            chip.setContentDescription(getString(R.string.word_part_desc, p.base, meaning));
            chip.setOnClickListener(v -> {
                setInput(p.base);
                lookup(true);
            });
            row.addView(chip);
        }
        hs.addView(row);
        box.addView(hs, Page.full(ui.dp(6), 0));
        if (!s.male.isEmpty()) {
            TextView f = ui.line(13, ui.sub, Ui.REGULAR);
            f.setText(getString(R.string.female_form, s.male));
            box.addView(f, Page.full(ui.dp(8), 0));
        }
        return box;
    }

    /**
     * "Which meaning?" for a word with several (put on: wear · switch on · gain weight). The chosen one is
     * translated again, so the German and Persian, the explanation and the picture follow it; it is kept, so
     * the word opens with it next time and is saved with it.
     */
    private View senseRow(Lookup l) {
        if (Resolver.NUMBER.equals(l.service)) return null;
        Phrasal ph = Lexicon.phrasal();
        String phrasal = ph == null || l.source != Lang.EN ? null : ph.meaning(Text.clean(l.query).toLowerCase(Locale.ROOT));
        // the word kinds the built-in dictionary knows (noun, verb …); without an entry, no choice by kind
        java.util.Set<String> kinds = new java.util.HashSet<>();
        Dict d = Lexicon.dict(l.source);
        Dict.Entry de = d == null ? null : d.own(l.query, Lexicon.words(Lang.DE));
        if (de != null) {
            // the kinds of the language the choices are in (Persian; English for a Persian word)
            List<Lookup.Sense> ss = de.targets.get(l.source == Lang.FA ? Lang.EN : Lang.FA);
            if (ss != null) for (Lookup.Sense x : ss) if (x.pos != null) kinds.add(x.pos.toLowerCase(Locale.ROOT));
        }
        // a Persian word has no entry of its own: every kind, but only meanings the dictionaries confirm
        List<Senses.Option> options = Senses.of(l, phrasal, l.source == Lang.FA ? null : kinds,
                de == null ? null : de.targets, Senses.lex(Lexicon.dict(Lang.EN), Lexicon.dict(Lang.DE)));
        if (options.isEmpty()) return null;
        LinearLayout box = column();
        box.setPadding(0, 0, 0, ui.dp(12));
        TextView h = ui.line(12, ui.sub, Ui.MEDIUM);
        h.setText(R.string.which_meaning);
        box.addView(h);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < options.size(); i++) {
            Senses.Option o = options.get(i);
            // the chosen one: the meaning kept for this word, else the first
            // shown as chosen only when the translation on screen is that meaning (a phrasal verb's English
            // meanings are not chosen until tapped: "put on" first shows قرار دادن, which is none of them)
            boolean on = !l.sense.isEmpty() && o.label.equalsIgnoreCase(l.sense) || isChosen(l, o);
            TextView c = ui.line(15, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            c.setText(o.label);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(44));
            c.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            c.setBackground(on ? ui.ripple(ui.round(ui.accent, 22), 22) : ui.ripple(ui.outline(ui.bg, ui.line, 22), 22));
            c.setContentDescription(getString(on ? R.string.meaning_chosen_desc : R.string.meaning_choose_desc, o.label));
            c.setSelected(on);
            if (!on) c.setOnClickListener(v -> chooseSense(l, o, c));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            row.addView(c, lp);
        }
        hs.addView(row);
        box.addView(hs, Page.full(ui.dp(6), 0));
        return box;
    }

    /** For an English phrasal verb with listed meanings: the lookup with the first one chosen (network). */
    private Lookup firstMeaning(Lookup res, int service) {
        if (res == null || res.source != Lang.EN || !res.sense.isEmpty()) return res;
        Phrasal ph = Lexicon.phrasal();
        String m = ph == null ? null : ph.meaning(Text.clean(res.query).toLowerCase(Locale.ROOT));
        List<Senses.Option> options = m == null ? java.util.Collections.emptyList() : Senses.of(res, m);
        if (options.isEmpty() || !options.get(0).verb) return res;
        Senses.Option o = options.get(0);
        try {
            Lookup t = engine.translate(Senses.query(o), Lang.EN, service, System.currentTimeMillis());
            java.util.Map<Lang, String> by = new java.util.EnumMap<>(Lang.class);
            for (Lookup.Result r : t.results) by.put(r.lang, r.text);
            return Senses.choose(res, o, by, Senses.gloss(o));
        } catch (Engine.Failure e) {
            return res;
        }
    }

    /** A Persian (or English) chip is the chosen meaning when its word is the translation shown now. */
    private static boolean isChosen(Lookup l, Senses.Option o) {
        Lookup.Result r = l.result(o.lang);
        return r != null && Text.clean(r.text).equalsIgnoreCase(o.label);
    }

    private void chooseSense(Lookup l, Senses.Option o, View chip) {
        if (!online()) {
            Toast.makeText(this, R.string.error_offline, Toast.LENGTH_SHORT).show();
            return;
        }
        Feel.tick(chip);
        busy.setVisibility(View.VISIBLE);
        saveNow();              // the lookup itself first: saved later, it would take the chosen meaning's place
        int gen = ++generation;
        String q = Senses.query(o);
        Net.run(() -> engine.translate(q, o.lang, store.service(), System.currentTimeMillis()), (res, err) -> {
            if (gen != generation || isDestroyed()) return;
            busy.setVisibility(View.INVISIBLE);
            if (res == null) {
                Toast.makeText(this, R.string.error_service, Toast.LENGTH_SHORT).show();
                return;
            }
            java.util.Map<Lang, String> by = new java.util.EnumMap<>(Lang.class);
            for (Lookup.Result r : res.results) by.put(r.lang, r.text);
            // the word the dictionaries pair with the meaning (Bank as نیمکت: bench), over the service's
            // translation of the chip alone
            by.putAll(o.known);
            // the meaning in English: the chip itself (wear), the English paired with it (bench, clock), or the
            // English of a Persian chip (پوشیدن → wear)
            String sense = o.lang == Lang.EN ? Senses.gloss(o) : !o.english.isEmpty() ? o.english
                    : by.containsKey(Lang.EN) ? by.get(Lang.EN) : q;
            Lookup chosen = Senses.choose(l, o, by, sense);
            if (store.saveHistory()) history.add(chosen);       // not kept when recent words are turned off
            WidgetProvider.updateAll(this);
            showLookup(chosen, false, shownCorrected);
        });
    }

    /** "Number 8" above the translation of a number typed or spoken in digits. */
    private View numberRow(Lookup l) {
        String typed = Text.clean(input.getText().toString());
        // digits typed: always a number, whichever service answered; number words: the number lookup's value
        long n = Numbers.parse(typed);
        if (n < 0 && Resolver.NUMBER.equals(l.service)) n = Numbers.valueOfLookup(l);
        String shown;
        if (n >= 0 && Numbers.decimalWords(typed, Lang.EN) == null) shown = Numbers.digits(n, Lang.EN);
        else if (Numbers.decimalWords(typed, Lang.EN) != null) shown = typed;
        else return null;
        TextView t = ui.line(13, ui.sub, Ui.MEDIUM);
        t.setText(getString(R.string.number_row, shown));
        t.setPadding(ui.dp(6), 0, 0, ui.dp(10));
        return t;
    }

    /** "Colors · see all": the word groups the looked-up word is in (days, months, fruit, …). */
    private View topicRow(Lookup l) {
        Topics topics = Topics.get();
        if (topics == null) return null;
        List<Topics.Hit> hits = topics.find(l);
        if (hits.isEmpty()) return null;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 0, 0, ui.dp(10));
        int n = 0;
        for (Topics.Hit h : hits) {
            if (n++ == 2) break;
            Lang lang = h.word.in(l.source) != null ? l.source : Lang.EN;
            String name = h.topic.name.get(lang == Lang.EN ? Lang.EN : lang);
            TextView p = ui.pill(getString(R.string.topic_see_all, name, h.topic.words.size()), false);
            p.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            Ui.bidi(p);             // a Persian name with "see all": in the order of the Persian
            p.setOnClickListener(Ui.once(v -> {
                saveNow();
                TopicSheet.show(this, ui, h.topic, h.word, lang, this::openWord);
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (n > 1) lp.topMargin = ui.dp(6);
            row.addView(p, lp);
        }
        return row;
    }

    private View card(Lookup l, Lookup.Result r) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(ui.langCard(r.lang, 18));
        c.setPadding(ui.dp(18), ui.dp(6), ui.dp(6), ui.dp(18));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView tag = ui.line(12, ui.langColor(r.lang), Ui.MEDIUM);
        tag.setText(r.lang.label.toUpperCase(Locale.ROOT));
        tag.setLetterSpacing(0.08f);
        head.addView(tag, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Nouns.Info noun = r.lang == Lang.DE ? germanNoun(r.text, false) : null;
        if (speakable.contains(r.lang)) {
            ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.speak_lang, r.lang.label));
            final String said = noun != null ? spokenNoun(noun, r.text) : r.text;
            say.setOnClickListener(v -> {
                speak(said, r.lang);
                saveNow();
            });
            head.addView(say, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        }
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, getString(R.string.copy_lang, r.lang.label));
        copy.setOnClickListener(v -> copy(r.text));
        head.addView(copy, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        c.addView(head);

        TextView main = ui.text(r.text.length() > 60 ? 18 : 24, ui.text, Ui.REGULAR);
        main.setText(noun != null ? withArticle(noun, r.text) : r.text);
        main.setTextIsSelectable(true);
        main.setLineSpacing(0, 1.2f);
        Ui.bidi(main);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.rightMargin = ui.dp(12);
        c.addView(main, mp);
        if (noun != null) {
            View other = otherNumber(noun, r.text);
            if (other != null) c.addView(other);
        }

        String sep = r.lang == Lang.FA ? "\u060C " : ", ";
        for (Lookup.Sense s0 : r.senses) {
            // the main word is already shown big above: not again as its own line or at the start of a list
            List<String> rest = new ArrayList<>();
            for (String t : s0.terms) if (!Text.clean(t).equalsIgnoreCase(Text.clean(r.text))) rest.add(t);
            if (rest.isEmpty()) continue;
            Lookup.Sense s = new Lookup.Sense(s0.pos == null ? "" : s0.pos, rest);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(14);
            lp.rightMargin = ui.dp(12);
            if (!s.pos.isEmpty()) {
                TextView pos = ui.line(12, ui.sub, Ui.MEDIUM);
                pos.setText(s.pos.substring(0, 1).toUpperCase(Locale.ROOT) + s.pos.substring(1));
                c.addView(pos, lp);
                lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = ui.dp(4);
                lp.rightMargin = ui.dp(12);
            }
            TextView terms = ui.text(16, ui.text, Ui.REGULAR);
            boolean germanNouns = r.lang == Lang.DE && s.pos.toLowerCase(Locale.ROOT).startsWith("noun");
            terms.setText(germanNouns ? nounsWithArticles(s.terms, sep) : String.join(sep, s.terms));
            terms.setTextIsSelectable(true);
            terms.setLineSpacing(0, 1.25f);
            Ui.bidi(terms);
            View line = withSay(terms, terms.getText().toString(), r.lang);
            if (line != terms) lp.rightMargin = 0;
            c.addView(line, lp);
        }

        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.bottomMargin = ui.dp(12);
        c.setLayoutParams(cp);
        return c;
    }

    private void showMessage(String title, String hint, boolean retry) {
        shown = null;
        content.removeAllViews();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 18));
        box.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(title);
        t.setLineSpacing(0, 1.2f);
        box.addView(t);
        if (hint != null) {
            TextView s = ui.text(14, ui.sub, Ui.REGULAR);
            s.setText(hint);
            s.setLineSpacing(0, 1.25f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(6);
            box.addView(s, lp);
        }
        if (retry) {
            TextView b = ui.pill(getString(R.string.retry), true);
            b.setOnClickListener(v -> lookup(true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(14);
            box.addView(b, lp);
        }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = ui.dp(8);
        content.addView(box, bp);
    }

    /** Empty field: the recent words, or a short introduction when there are none. */
    private void showRecent() {
        shown = null;
        content.removeAllViews();
        scroll.scrollTo(0, 0);                         // a long result may have been scrolled down
        if (!Store.notebookLoaded()) {
            // right after the app starts the saved words may still be read (in the background, see TrilingoApp):
            // the home page comes as soon as they are there, the screen thread does not wait for the file
            Store.whenNotebookLoaded(this, () -> runOnUiThread(() -> {
                if (!isDestroyed() && shown == null && content.getChildCount() == 0
                        && Text.clean(input.getText().toString()).isEmpty()) showRecent();
            }));
            return;
        }
        content.addView(toolsRow());
        View daily = wordOfDayCard();
        if (daily != null) content.addView(daily);
        List<Lookup> items = history.items();
        if (items.isEmpty() || !store.saveHistory()) {
            intro();
            return;
        }
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(ui.dp(6), ui.dp(8), 0, ui.dp(4));
        TextView t = ui.line(13, ui.accent, Ui.MEDIUM);
        t.setText(R.string.recent);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView clear = ui.text(14, ui.sub, Ui.MEDIUM);
        clear.setText(R.string.clear_history_short);
        clear.setGravity(Gravity.CENTER);
        clear.setMinHeight(ui.dp(40));
        clear.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        clear.setBackground(ui.ripple(null, 0));
        clear.setOnClickListener(v -> confirmClear());
        head.addView(clear);
        content.addView(head);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(ui.round(ui.surface, 18));
        list.setClipToOutline(true);                   // the swipe bands keep the rounded corners
        Notebook nb = Store.notebook(this);
        int n = Math.min(items.size(), RECENT_SHOWN);
        for (int k = 0; k < n; k++) list.addView(recentRow(items.get(k), nb));
        content.addView(list);
        TextView tip = ui.text(12, ui.sub, Ui.REGULAR);
        tip.setText(R.string.recent_tip);
        tip.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), 0);
        content.addView(tip);
    }

    /** One recent word: tap to show it; swipe right to save it, left to remove it (long press: the same as a menu). */
    private View recentRow(Lookup l, Notebook nb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        row.setMinimumHeight(ui.dp(60));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ui.ripple(ui.round(ui.surface, 0), 0));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView q = ui.line(16, ui.text, Ui.REGULAR);
        q.setText(l.query);
        Ui.bidi(q);
        top.addView(q, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final boolean canSave = MeaningView.applies(l) && !l.results.isEmpty();
        final String word = l.source == Lang.DE ? Lexicon.germanCase(Text.clean(l.query)) : Text.clean(l.query);
        ImageView mark = new ImageView(this);
        mark.setImageDrawable(Icons.of(Icons.Kind.STAR_ON, ui.accent));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mark.setVisibility(canSave && nb.isSaved(l.source, word) ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16));
        mp.leftMargin = ui.dp(8);
        top.addView(mark, mp);
        row.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView s = ui.line(14, ui.sub, Ui.REGULAR);
        s.setText(l.results.get(0).summary(2));
        Ui.bidi(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(4);
        row.addView(s, lp);
        row.setOnClickListener(v -> {
            setInput(l.query);
            lastQuery = Text.clean(l.query);
            generation++;
            showLookup(l, true, false);
            shownFor = Text.key(l.query);
            scheduleSave(l, true);
            hideKeyboard();
        });

        SwipeRow swipe = new SwipeRow(this, ui, row);
        Runnable toggleSave = () -> {
            boolean now = !nb.isSaved(l.source, word);
            if (now) nb.save(l.source, word, Notebook.summary(l), "", System.currentTimeMillis());
            else nb.unsave(l.source, word);
            mark.setVisibility(now ? View.VISIBLE : View.GONE);
            if (now) Feel.pop(mark);
            Toast.makeText(this, now ? R.string.word_saved : R.string.word_unsaved, Toast.LENGTH_SHORT).show();
        };
        Runnable remove = () -> {
            int index = history.items().indexOf(l);
            history.remove(l);
            // the review progress of the word goes with it, and comes back with Undo
            Notebook.Card card = nb.takeRecent(l.source, l.query);
            WidgetProvider.updateAll(this);
            collapse(swipe);
            showUndo(getString(R.string.removed_word, l.query), () -> {
                history.restore(l, index);
                nb.putBack(card);
                WidgetProvider.updateAll(this);
                if (Text.clean(input.getText().toString()).isEmpty()) showRecent();
            });
        };
        if (canSave) swipe.onRight(Icons.Kind.STAR, getString(R.string.save_word), ui.accent, () -> {
            toggleSave.run();
            return false;
        });
        swipe.onLeft(Icons.Kind.CLOSE, getString(R.string.remove), ui.danger, () -> {
            remove.run();
            return true;
        });
        row.setOnLongClickListener(v -> {
            boolean saved = canSave && nb.isSaved(l.source, word);
            List<String> names = new java.util.ArrayList<>();
            if (canSave) names.add(getString(saved ? R.string.unsave_word : R.string.save_word));
            names.add(getString(R.string.remove));
            new AlertDialog.Builder(this, ui.dialogTheme())
                    .setTitle(l.query)
                    .setItems(names.toArray(new String[0]), (d, i) -> {
                        if (canSave && i == 0) toggleSave.run();
                        else remove.run();
                    })
                    .show();
            return true;
        });
        // the same actions for screen readers
        row.setContentDescription(l.query + ". " + s.getText());
        accessibilityActions(row, canSave, toggleSave, remove);
        return swipe;
    }

    /** Custom accessibility actions ("Save word", "Remove"), so the swipes are not the only way. */
    private void accessibilityActions(View row, boolean canSave, Runnable save, Runnable remove) {
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (canSave) info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.action_save, getString(R.string.save_word)));
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.action_remove, getString(R.string.remove)));
            }

            @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
                if (action == R.id.action_save && canSave) {
                    save.run();
                    return true;
                }
                if (action == R.id.action_remove) {
                    remove.run();
                    return true;
                }
                return super.performAccessibilityAction(host, action, args);
            }
        });
    }

    /** The row's height shrinks to nothing, then it is taken out of the list. */
    private void collapse(View v) {
        int h = v.getHeight();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(h, 0);
        a.setDuration(180);
        a.addUpdateListener(x -> {
            v.getLayoutParams().height = (int) x.getAnimatedValue();
            v.requestLayout();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
                if (history.items().isEmpty() && Text.clean(input.getText().toString()).isEmpty()) showRecent();
            }
        });
        a.start();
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
        handler.removeCallbacks(hideUndo);
        handler.postDelayed(hideUndo, 8000);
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

    private void intro() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(10), ui.dp(28), ui.dp(10), 0);
        TextView t = ui.text(22, ui.text, Ui.MEDIUM);
        t.setText(R.string.intro_title);
        box.addView(t);
        TextView b = ui.text(15, ui.sub, Ui.REGULAR);
        b.setText(R.string.intro_body);
        b.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(10);
        box.addView(b, lp);
        if (canPinWidget(this)) {
            TextView pin = ui.pill(getString(R.string.widget_add_home), false);
            pin.setOnClickListener(v -> pinWidget(this));
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pp.topMargin = ui.dp(20);
            box.addView(pin, pp);
        }
        if (!store.saveHistory()) box.addView(historyOff(), 0);   // why no recent words are shown
        content.addView(box);
    }

    /** With saving turned off the list is hidden and nothing new is kept: said plainly, with a way back. */
    private View historyOff() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        card.setBackground(ui.outline(ui.surface, ui.accent, 18));
        TextView t = ui.text(15, ui.text, Ui.MEDIUM);
        t.setText(R.string.history_off_title);
        card.addView(t);
        TextView b = ui.text(14, ui.sub, Ui.REGULAR);
        b.setText(R.string.history_off_body);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = ui.dp(4);
        card.addView(b, bp);
        TextView on = ui.pill(getString(R.string.history_off_turn_on), true);
        on.setOnClickListener(v -> {
            store.setSaveHistory(true);
            WidgetProvider.updateAll(this);
            showRecent();
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.topMargin = ui.dp(12);
        card.addView(on, op);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.bottomMargin = ui.dp(22);
        card.setLayoutParams(cp);
        return card;
    }

    private void confirmClear() {
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.clear_history_confirm)
                .setMessage(R.string.clear_history_body)
                .setPositiveButton(R.string.clear_history_short, (d, w) -> {
                    history.clear();
                    Store.notebook(this).forgetAllRecent();
                    WidgetProvider.updateAll(this);
                    showRecent();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * True when the phone has a network that may reach the internet. Requests are still tried on a network
     * Android has not validated (its check can be blocked where the services answer, e.g. behind some VPNs);
     * {@link #validated} only decides how a failure is explained.
     */
    private boolean online() {
        return network() != NET_NONE;
    }

    /**
     * True when Android found working internet on the network (not a hotel or train sign-in page, not a
     * network without a way out). Unknown counts as validated: "no internet" is not claimed without reason.
     */
    private boolean validated() {
        int n = network();
        return n == NET_VALIDATED || n == NET_UNKNOWN;
    }

    private static final int NET_UNKNOWN = -1, NET_NONE = 0, NET_UNVALIDATED = 1, NET_VALIDATED = 2;

    /** What the active network offers: none, internet not (yet) validated, validated internet, or unknown. */
    private int network() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return NET_UNKNOWN;
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n != null ? cm.getNetworkCapabilities(n) : null;
            if (nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return NET_NONE;
            return nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? NET_VALIDATED : NET_UNVALIDATED;
        } catch (RuntimeException e) {
            return NET_UNKNOWN;      // unknown: do not claim "no internet"
        }
    }

    // ------------------------------------------------------------------ widget pinning (also used by Settings)

    static boolean canPinWidget(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        return m != null && m.isRequestPinAppWidgetSupported();
    }

    static void pinWidget(Context c) {
        pinWidget(c, WidgetProvider.class);
    }

    /** Asks the launcher to place a widget of the app (the search bar, or the Word card). */
    static void pinWidget(Context c, Class<?> widget) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        boolean ok = false;
        try {
            ok = m != null && m.requestPinAppWidget(new ComponentName(c, widget), null, null);
        } catch (RuntimeException ignored) {
            ok = false;
        }
        if (!ok) Toast.makeText(c, R.string.widget_add_manual, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ copy, speak, keyboard

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text));
        // Android 13+ shows its own confirmation.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        saveNow();
    }

    static Locale locale(Lang l) {
        return Speech.locale(l);
    }

    /** Kept, so that a closed screen can be taken off the voice's waiting list. */
    private final Runnable speechReady = this::onSpeechReady;

    private void onSpeechReady() {
        if (isDestroyed()) return;
        speakable.clear();
        for (Lang l : Lang.values()) if (Speech.has(l)) speakable.add(l);
        // the home page was drawn before the voices were ready: its word of the day gets (or loses) its speaker
        if (shown == null && dailyCard && dailySpeaker != Speech.has(store.learning()) && input != null
                && Text.clean(input.getText().toString()).isEmpty() && content.getChildCount() > 0) {
            int y = scroll.getScrollY();
            showRecent();
            scroll.post(() -> scroll.scrollTo(0, y));             // where the page had been scrolled to
            return;
        }
        if (shown != null && !speakable.isEmpty() && input != null) showLookup(shown, forced == null, shownCorrected);
    }

    @Override public void speak(String text, Lang l) {
        Speech.speak(this, text, l);
    }

    /**
     * The search field: a soft shadow lifts it off the screen; while it is being typed in, its edge is the
     * accent colour and the shadow a little deeper, so where the typing goes is clear.
     */
    private void focusField(boolean focused) {
        if (searchField == null) return;
        searchField.setBackground(ui.outline(ui.surface, focused ? ui.accent : ui.line, 26));
        searchField.setElevation(ui.dp(focused ? 4 : 1.5f));
    }

    /** Opens the keyboard now if the window has focus, otherwise as soon as it gets it. */
    private void showKeyboard() {
        input.requestFocus();
        if (hasWindowFocus()) openKeyboardNow();
        else wantKeyboard = true;
    }

    /** Which request to open the keyboard is the current one; an older one's retries stop. */
    private int keyboardRequest;
    /** The keyboard of the current request came up: no more retries (the user may close it again). */
    private boolean keyboardCameUp;

    private void openKeyboardNow() {
        input.requestFocus();
        int req = ++keyboardRequest;
        keyboardCameUp = false;
        // Right after the app starts the keyboard service may not be connected yet: ask again a little
        // later, for a few seconds on a slow first start — but only until it has come up once. Once it was
        // up, closing it (the Back or hide-keyboard button) is the user's choice and it stays closed.
        input.post(() -> askKeyboard(req));
        // (up to 6 s: on a cold start the keyboard app itself may still be starting)
        for (int ms : new int[]{450, 1200, 2000, 3000, 4500, 6000}) input.postDelayed(() -> askKeyboard(req), ms);
    }

    private void askKeyboard(int req) {
        if (isFinishing() || !input.hasFocus() || req != keyboardRequest) return;
        if (keyboardVisible()) keyboardCameUp = true;
        if (keyboardCameUp) return;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) c.show(WindowInsets.Type.ime());
        }
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        // an explicit request (0): this screen opens to type a word. An implicit one may be left unanswered
        // (Android 14: the keyboard connected to the field and still stayed down)
        if (im != null) im.showSoftInput(input, 0);
        // seen up a moment later: the later retries are not needed
        input.postDelayed(() -> {
            if (req == keyboardRequest && keyboardVisible()) keyboardCameUp = true;
        }, 300);
    }

    private boolean keyboardVisible() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsets wi = input.getRootWindowInsets();
            return wi != null && wi.isVisible(WindowInsets.Type.ime());
        }
        // Android 8–10: the keyboard is up when it covers a good part of the window
        View root = getWindow().getDecorView();
        android.graphics.Rect r = new android.graphics.Rect();
        root.getWindowVisibleDisplayFrame(r);
        int h = root.getRootView().getHeight();
        return h > 0 && h - r.bottom > h / 5;
    }

    private void hideKeyboard() {
        keyboardRequest++;          // a pending request's retries stop
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus();
        if (suggestScroll != null) suggestScroll.setVisibility(View.GONE);
    }
}
