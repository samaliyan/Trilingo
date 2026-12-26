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
    /** With {@link #EXTRA_TEXT} and {@link #EXTRA_LANG}: what the word means where it was tapped ("bench\nنیمکت"). */
    static final String EXTRA_MEANING = "io.github.samaliyan.trilingo.MEANING";

    private static final int RECENT_SHOWN = 100;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ui ui;
    private Store store;
    private History history;
    private Engine engine;
    /** The looking up behind the screen: what to ask, the answers, saving to the history (see LookupFlow). */
    private LookupFlow flow;
    private Updater updater;
    private DetailSheets sheets;
    private int themeAtStart, scaleAtStart;

    private EditText input;
    private ImageButton clearBtn, pasteBtn;
    private ProgressBar busy;
    private ResultPane content;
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
    /** A keyboard on the screen (docked or floating) was up before: when it closes, the suggestions close too. */
    private boolean keyboardSeen;

    /** Source language chosen with the chips; null = automatic. */
    private Lang forced;
    /**
     * True when {@link #forced} was set for one word only (a saved word, a word of a text): the chip goes back
     * to automatic as soon as the user types something else. A chip the user picked stays.
     */
    private boolean forcedOnce;
    private Lookup shown;
    private boolean shownCorrected;
    private boolean settingText;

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

    /** This version is the one installed first: whoever has not seen the introduction yet is new. */
    static boolean neverUpdated(android.content.Context c) {
        try {
            android.content.pm.PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return i.firstInstallTime == i.lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }

    /** The page's task is one of the app's own (not a launcher's or another app's it was put into). */
    private boolean ownTask() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) for (android.app.ActivityManager.AppTask t : am.getAppTasks())
                if (t.getTaskInfo().persistentId == getTaskId()) return true;
        } catch (RuntimeException e) {
            // not known: the page is shown
        }
        return false;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // (asked in this order: the task is looked for only when it may matter)
        if (WayIn.onlyForward(saved != null, isTaskRoot(), TabBar.icon(getIntent()), true) && ownTask()) {
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        Links.safe(this);
        token(this);                                   // before any intent is read: see internal()
        store = new Store(this);
        // First start of a new install: a short introduction, until its questions are answered. (Updated installs
        // already know the app.)
        boolean introduce = false;
        if (saved == null && !store.onboarded()) {
            if (Intro.asks(false, store.introPending(), neverUpdated(this), store.isNew() && Store.history(this).items().isEmpty())) {
                store.setIntroPending();
                // a new learner starts at the beginning until the introduction's question (or Me) says otherwise;
                // an app used before keeps the level it had
                for (Lang l : Profile.LEARNABLE) store.startLevel(l, Profile.LEVELS[0]);
                // opened the first time with a text from another app: the introduction comes the next time
                introduce = incomingText(getIntent()) == null;
            } else store.setOnboarded(true);
        }
        ui = Ui.of(this);
        ui.applyWindow(this);
        themeAtStart = store.look();             // the light/dark choice and the style
        scaleAtStart = store.textScale();
        history = Store.history(this);
        engine = new Engine(Engine.NET);
        engine.fallback = OnDevice::translate;      // no service answers: translated on the phone, if its models are there
        OnDevice.refresh(null);                      // which offline models are there (for the no-internet hint)
        flow = new LookupFlow(this, new LookupFlow.Host() {
            @Override public String typed() {
                return input.getText().toString();
            }

            @Override public Lang forced() {
                return typedLang();
            }

            @Override public Lookup shown() {
                return shown;
            }

            @Override public void showLookup(Lookup l, boolean detected, boolean corrected, boolean keepScroll) {
                // a richer answer for the word on screen: the reader stays where they were
                if (keepScroll) redraw(l, detected, corrected);
                else MainActivity.this.showLookup(l, detected, corrected);
                StringBuilder said = new StringBuilder(l.query).append(':');
                for (Lookup.Result r : l.shownIn(store.shownTranslations())) said.append(' ').append(r.text).append('.');
                content.say(said.toString());
            }

            @Override public void showMessage(String title, String hint, boolean retry, boolean offline) {
                MainActivity.this.showMessage(title, hint, retry ? R.string.retry : 0, v -> flow.lookupAgain());
                if (offline) offerOffline();
                content.say(title);
            }

            @Override public void showStillOnPhone(String line) {
                if (staysLine == null || !staysLine.isAttachedToWindow()) return;
                staysLine.setText(line);
                content.say(line);
            }

            @Override public void showStays() {
                String m = getString(R.string.stays_on_phone);
                MainActivity.this.showMessage(m, getString(R.string.stays_on_phone_hint), R.string.translate_online, v -> flow.lookupOnline());
                content.say(m);
            }

            @Override public void showUnknown(String typed, List<String> near) {
                MainActivity.this.showUnknown(typed, near);
                content.say(getString(R.string.unknown_word, typed));
            }

            @Override public void showRecent() {
                MainActivity.this.showRecent();
            }

            @Override public void setBusy(boolean on) {
                busy.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            }

            @Override public void setOld(boolean old) {
                content.setOld(old && (shown != null || content.text != null || content.isOld()));
                if (!old) return;
                content.text = null;                 // the rest of the text before is not asked for any more
                if (textVoice != null && textVoice.speaking != null) Speech.stop();
            }

            @Override public String text() {
                String raw = longText != null ? longText : input.getText().toString();
                return LongText.shown(raw, history, Lexicon.resolver());
            }

            @Override public void showText(String text, Lookup kept, boolean online) {
                MainActivity.this.showText(text, kept, online);
            }

            @Override public boolean isFinishing() {
                return MainActivity.this.isFinishing();
            }

            @Override public boolean isDestroyed() {
                return MainActivity.this.isDestroyed();
            }

            @Override public void runOnUiThread(Runnable r) {
                MainActivity.this.runOnUiThread(r);
            }
        }, handler, store, history, engine);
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

            @Override public void openWord(String word, Lang lang) {
                MainActivity.this.openWord(word, lang);
            }

            @Override public java.util.Set<String> opened() {
                return opened;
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
            kept = getLastNonConfigurationInstance() instanceof Kept ? (Kept) getLastNonConfigurationInstance() : null;
            homeY = saved.getInt("homeY");
            recentSearch = saved.getString("recentSearch");
            recentAll = saved.getBoolean("recentAll");
            foundAll = saved.getBoolean("foundAll");
            List<String> texts = saved.getStringArrayList("aside"), langs = saved.getStringArrayList("asideLang");
            List<String> exact = saved.getStringArrayList("asideExact");
            for (int i = 0; texts != null && langs != null && i < texts.size() && i < langs.size(); i++) {
                Aside a = new Aside(texts.get(i), kept != null && i < kept.whole.length ? kept.whole[i] : null, Lang.of(langs.get(i)));
                String x = exact != null && i < exact.size() ? exact.get(i) : "";
                a.reading = !x.isEmpty();
                a.once = x.startsWith("1");
                a.exact = x.isEmpty() ? "" : x.substring(1);
                aside.add(a);
            }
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
        tabRoot = TabBar.openedAsTab(this, saved);
        build();
        updateChips();
        // Word lists and German nouns (loaded once per process, in the background). The callback may run
        // at once when they are already loaded, so it comes after build(); it posts to the screen thread.
        Lexicon.load(this, () -> handler.post(() -> {
            if (isDestroyed() || input == null) return;
            // a lookup kept from before under a wrong language ("put on" as German) is not shown again
            history.dropMisdetected(Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
            Backfill.ownSentences(this);
            Backfill.cardMeanings(this, false);
            // the home page drawn before the lists were there (opened from the widget or the tile, the app not
            // yet running) is drawn again with what needs them: the word of the day, the recent words' levels
            if (shown == null && Text.clean(input.getText().toString()).isEmpty()) showRecent();
            if (shown != null) redrawShown();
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
            startActivity(new Intent(this, OnboardingActivity.class).putExtra(OnboardingActivity.EXTRA_FIRST, true));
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
        if (TabBar.icon(intent)) return;            // the app comes to the front as it was left
        setIntent(intent);
        // brought to the front by the tab bar (or a widget): from now on this screen is the Translate tab; above
        // a test it is not
        boolean tab = TabBar.tabNow(this, tabRoot, intent, true);
        if (tab != tabRoot) {
            tabRoot = tab;
            updateTabBar();                         // (onResume draws the home page with the tab's tools)
        }
        handleIntent(intent);
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.look() != themeAtStart || store.textScale() != scaleAtStart) {
            recreate();
            return;
        }
        if (Text.clean(input.getText().toString()).isEmpty()) showRecent();   // history may have been cleared in Settings
        else if (shown != null && !shownWith.equals(choices())) redrawShown();   // changed in Settings or Me meanwhile
        else if (content.text != null && !shownWith.equals(choices())) flow.lookup(true);
        // back from "Install voice" or the phone's settings: the new voice is found
        if (voicesAsked && !allVoices()) {
            if (Speech.recheck(this)) Speech.whenReady(this, speechReady);
            else onSpeechReady();
        }
        DataNotice.onResume(this, ui);
        if (updater != null) updater.resume();      // an install question that came while away
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && wantKeyboard) {
            wantKeyboard = false;
            openKeyboardNow();
        }
        // only the start opens the keyboard by itself: else it came up again, over the page, each time a panel or the
        // large picture was closed ("always visible" holds for every return to the window)
        if (!hasFocus) getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }

    @Override protected void onPause() {
        flow.saveNow();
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
        out.putString("exactKey", flow.exactKey());
        out.putBoolean("stays", OnPhone.stays(longText != null ? longText : input.getText().toString()));
        out.putBoolean("brought", brought);
        out.putBoolean(TabBar.EXTRA_TAB, tabRoot);
        java.util.ArrayList<String> texts = new java.util.ArrayList<>(), langs = new java.util.ArrayList<>(), exact = new java.util.ArrayList<>();
        for (Aside a : aside) {
            exact.add(a.reading ? (a.once ? "1" : "0") + a.exact : "");
            texts.add(a.text);
            langs.add(a.lang == null ? "" : a.lang.code);
        }
        out.putStringArrayList("aside", texts);
        out.putStringArrayList("asideLang", langs);
        out.putStringArrayList("asideExact", exact);
        out.putInt("homeY", homeShown ? pageY() : homeY);
        out.putString("recentSearch", recentSearch);
        out.putBoolean("recentAll", recentAll);
        out.putBoolean("foundAll", foundAll);
        out.putFloat("at", shown == null && content.text == null || content.getHeight() == 0 ? 0 : pageY() / (float) content.getHeight());
    }

    /**
     * What a turn (or a change of style, dark mode) takes along to the new screen beside the saved state; none of it
     * is written down.
     */
    private static final class Kept {
        /** {@link #longText}, and the whole of each text put {@link #aside} (they may be large). */
        String longText;
        String[] whole;
        Undo undo;
        /** The result on screen, or null when there is none or its answer is still on its way (asked for again then). */
        Lookup shown;
        boolean corrected;
        List<String> heard;
        /** What was open: see {@link #revealedWord}, {@link #opened}, {@link DetailSheets#openPanel}. */
        String revealed, panel;
        Lang panelTab;
        java.util.Set<String> opened;
        /** The word the learner's recording is of. */
        String voiceFor;
        /** The meaning the word was opened with (see {@link LookupFlow#meant}). */
        Object meaning;
    }

    /** From the screen before a turn, until the field has its text back. */
    private Kept kept;

    @Override public Object onRetainNonConfigurationInstance() {
        Kept k = new Kept();
        k.undo = undo;
        if (undo != null) undo.draw = null;
        k.longText = longText;
        k.meaning = flow == null ? null : flow.meaning();
        k.whole = new String[aside.size()];
        for (int i = 0; i < k.whole.length; i++) k.whole[i] = aside.get(i).whole;
        if (flow == null || !flow.lastQueryShown() || busy.getVisibility() == View.VISIBLE
                || flow.isOfflineGuess(shown) || flow.isServiceGuess(shown)) return k;
        k.shown = shown;
        k.corrected = shownCorrected;
        k.heard = voiceAlternatives;
        k.revealed = revealedWord;
        k.opened = opened;
        k.voiceFor = meaningView.voiceFor();
        k.panel = sheets.openPanel();
        k.panelTab = sheets.openTab();
        return k;
    }

    /** The result that was on screen before a turn, as it was: not looked up again, what was open is open. */
    private void showKept(Kept k) {
        voiceAlternatives = k.heard;
        revealedWord = k.revealed;
        opened.addAll(k.opened);
        meaningView.keepVoice(k.voiceFor);
        animatedKey = k.shown.key();                        // (no fading in: it was there)
        flow.showAgain(k.shown, typedLang() == null, k.corrected);
        Runnable panel = k.panel == null ? null : panels.get(k.panel);
        if (panel != null) handler.post(() -> {             // once the screen is there
            if (isFinishing() || isDestroyed() || shown != k.shown) return;
            sheets.startWith(k.panelTab);
            panel.run();
        });
    }

    /** Parts of the result on screen that the learner opened (all terms, all meanings): open when it is drawn again. */
    private final java.util.Set<String> opened = new java.util.HashSet<>();
    /** The panels of the word on screen by name ({@link DetailSheets#openPanel}). */
    private final java.util.Map<String, Runnable> panels = new java.util.HashMap<>();

    /** Where the page is to be scrolled to as soon as it is laid out (px; -1: nothing waits), see {@link #scrollLater}. */
    private int goingTo = -1;
    /** The place in a result before a turn, as a part of the page's height (it is another one now); 0: none. */
    private float returnTo;

    /** Where the page is, or is about to be: drawn twice in a row it still comes back to its place. */
    private int pageY() {
        return goingTo >= 0 ? goingTo : scroll.getScrollY();
    }

    private void scrollLater(int y) {
        goingTo = y;
        scroll.post(() -> {
            if (goingTo != y) return;
            goingTo = -1;
            scroll.scrollTo(0, y);
        });
    }

    /** Draws a result over the one on screen for the same text, the page staying where it was. */
    private void redraw(Lookup l, boolean detected, boolean corrected) {
        int y = pageY();
        showLookup(l, detected, corrected);
        if (returnTo <= 0) scrollLater(y);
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
        brought = saved.getBoolean("brought");
        // (the field's text came back as typing, which forgot these)
        Kept k = kept;
        kept = null;
        longText = k == null ? null : k.longText;
        typedByHand = false;
        if (!homeShown) homeY = saved.getInt("homeY");
        recentSearch = saved.getString("recentSearch");
        returnTo = saved.getFloat("at");
        if (longText == null) {
            // the app was ended meanwhile (nothing kept): a shared text whose start is in the field is in the intent
            String in = incomingText(getIntent());
            if (in != null && LongText.needed(in, Lexicon.resolver()) && Text.clean(Text.joined(in)).equals(Text.clean(input.getText().toString())))
                longText = Text.forReader(in);
        }
        if (saved.getBoolean("stays")) {
            OnPhone.stayNow(input.getText().toString());
            if (longText != null) OnPhone.stayNow(longText);
        }
        flow.keepExact(saved.getString("exactKey"));
        updateChips();
        if (k != null) flow.meaning(k.meaning);
        if (k != null && k.shown != null) showKept(k);
        if (k != null && k.undo != null) showAgain(k.undo);
    }

    @Override protected void onStop() {
        Speech.stop();              // what is being read aloud does not go on behind another app (Home)
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (flow == null) {                 // closed before anything was made (see onCreate)
            super.onDestroy();
            return;
        }
        Speech.cancel(speechReady);
        handler.removeCallbacksAndMessages(null);
        flow.newGeneration();              // answers still on their way are not shown on a closed screen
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
        // as it came (its lines too): a longer text than a lookup takes is cut by the lookup, and offered whole
        // in the reader
        String t = cs.toString();
        return Text.collapse(t).isEmpty() ? null : t;
    }

    private void handleIntent(Intent it) {
        String text = incomingText(it);
        // something new is shown: a sheet of the old result (examples, conjugation …) does not stay over it
        if (text != null || (it != null && ((ACTION_VOICE.equals(it.getAction()) && fromApp(it)) || ACTION_OPEN.equals(it.getAction())))) {
            Sheet.closeAll(this);
            putAside(text);
        }
        if (text != null) {
            // a word of a known language (a saved word, a word of a text): looked up as that language
            Lang l = fromApp(it) && it.hasExtra(EXTRA_LANG) ? Lang.of(it.getStringExtra(EXTRA_LANG)) : null;
            if (l != null) forceOnce(l);
            else {
                // any other text (shared, a recent word of the widget or the bubble) is detected afresh: a
                // Persian chip left from before would translate "Haus" from Persian (as openWord does)
                forced = null;
                forcedOnce = false;
                updateChips();
            }
            // text from another app (Share, the text menu): Back returns to that app, not to the home screen
            fromOutside = !fromApp(it);
            setText(text);
            brought = true;
            String meaning = l != null && it.hasExtra(EXTRA_MEANING) ? it.getStringExtra(EXTRA_MEANING) : null;
            if (meaning != null) flow.meant(Text.clean(text), l, meaning, null);
            else flow.meantNot();
            flow.lookupOwn(l);
            hideKeyboard();
        } else if (it != null && ACTION_VOICE.equals(it.getAction()) && fromApp(it)) {
            wantKeyboard = false;
            setInput("");
            // the widget's mic: straight to listening in the language chosen last time (its prompt names it;
            // the mic on this screen asks), not a question first every time
            if (store.hasVoiceLang() && new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .resolveActivity(getPackageManager()) != null) startVoice(store.voiceLang());
            else voiceSearch();
        } else if (it != null && ACTION_OPEN.equals(it.getAction())) {
            // From the widget or the quick-settings tile: a clean field, ready to type (the tab bar
            // stays in sight above the keyboard).
            forced = null;
            forcedOnce = false;
            updateChips();
            setInput("");
            leaveHome();                                // the home page from its top, not a search in it
            homeY = 0;
            recentSearch = null;
            showKeyboard();
        }
    }

    /**
     * What was typed in the field when a word (or the empty field) from a widget or the small window took its place,
     * when it can be found nowhere else (a long text, one without an answer yet, Recent switched off): Back brings it
     * back, the last one first. {@code whole}: its {@link #longText}.
     */
    private static final class Aside {
        final String text, whole;
        final Lang lang;
        /** The word whose other reading was opened ({@link #openOther}); typing a new word forgets it. */
        boolean reading;
        /** Of such a word: {@link #forcedOnce}, and whether it was asked for as typed ({@link LookupFlow#exactKey}). */
        boolean once;
        String exact = "";

        Aside(String text, String whole, Lang lang) {
            this.text = text;
            this.whole = whole;
            this.lang = lang;
        }
    }

    private final List<Aside> aside = new java.util.ArrayList<>();
    /** The text in the field was put there by a widget, the small window or another app, not typed. */
    private boolean brought;

    private void putAside(String next) {
        String typed = input == null ? "" : input.getText().toString();
        if (Text.clean(typed).isEmpty() || fromOutside || next != null && Text.key(next).equals(Text.key(typed))) return;
        flow.saveNow();
        if (WayIn.putAside(typed, !brought || longText != null, shown != null && store.saveHistory(),
                longText == null && !Text.tooLong(typed) && history.find(Text.clean(typed), forced) != null))
            aside.add(new Aside(typed, longText, forced));
    }

    private void bringBack() {
        flow.saveNow();                             // the word stays in Recent
        Aside a = aside.remove(aside.size() - 1);
        forced = a.lang;
        forcedOnce = a.reading ? a.once : a.lang != null;
        updateChips();
        setInput(a.text);
        longText = a.whole;
        if (a.reading) flow.keepExact(a.exact);
        flow.lookup(true);
        hideKeyboard();
    }

    /** Translate is shown as the tab (not opened over another page). */
    boolean isTab() {
        return tabRoot;
    }

    // ------------------------------------------------------------------ layout

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);

        // Search field (Grammar and Settings are in the Practice and Me tabs)
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        // sideways (and in a short split screen) the height is for the answer: the field is lower, and the languages stand
        // beside it where there is the width
        shortWindow = getResources().getConfiguration().screenHeightDp < SHORT_WINDOW;
        boolean beside = shortWindow && ui.wide();
        top.setPadding(ui.dp(12), ui.dp(shortWindow ? 4 : 10), ui.dp(12), ui.dp(shortWindow ? 2 : 4));

        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ui.outline(ui.surface, ui.line, 26));
        searchField = field;
        field.setPadding(ui.dp(14), 0, ui.dp(2), 0);
        field.setMinimumHeight(ui.dp(shortWindow ? 48 : 52));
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
        int inside = ui.dp(shortWindow ? 8 : 12);
        input.setPadding(ui.dp(10), inside, ui.dp(6), inside);
        input.setInputType(WORD_INPUT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setHorizontallyScrolling(false);      // long text wraps (up to 4 lines) but Enter still means "search"
        input.setMaxLines(shortWindow ? 2 : 4);
        // no content description: TalkBack would read it in place of the typed text (the hint says it when empty)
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
                flow.cancelTyping();
                if (!flow.lastQueryShown()) flow.lookup(true);
                flow.saveNow();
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
        field.addView(clearBtn, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        pasteBtn = ui.iconButton(Icons.Kind.PASTE, ui.sub, getString(R.string.paste));
        pasteBtn.setOnClickListener(v -> paste());
        field.addView(pasteBtn, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        micBtn = ui.iconButton(Icons.Kind.MIC, ui.sub, getString(R.string.voice_search));
        micBtn.setOnClickListener(v -> voiceSearch());
        field.addView(micBtn, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));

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
        row.setPadding(ui.dp(12), 0, ui.dp(beside ? 0 : 12), 0);
        String[] labels = {getString(R.string.auto), Lang.EN.label, Lang.DE.label, Lang.FA.label};
        for (int k = 0; k < 4; k++) {
            final Lang l = k == 0 ? null : Lang.values()[k - 1];
            TextView c = ui.text(14, ui.text, Ui.MEDIUM);
            c.setText(labels[k]);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(48));                  // tall enough to tap; the chip drawn 36dp (updateChips)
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
                if (!Text.clean(input.getText().toString()).isEmpty()) flow.lookup(true);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            row.addView(c, lp);
            chips[k] = c;
        }
        hs.addView(row);
        chipRow = beside ? null : hs;
        if (beside) {
            hs.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            top.addView(hs, new LinearLayout.LayoutParams(Math.min(hs.getMeasuredWidth(),
                    ui.dp(getResources().getConfiguration().screenWidthDp * 0.48f)), ViewGroup.LayoutParams.WRAP_CONTENT));
        } else root.addView(hs);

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
        content = new ResultPane(this);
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
        int[] at = new int[2];
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            android.graphics.Rect r = new android.graphics.Rect();
            root.getWindowVisibleDisplayFrame(r);
            root.getRootView().getLocationOnScreen(at);     // (split screen: the window may start lower down)
            boolean keyboard = root.getRootView().getHeight() - (r.bottom - at[1]) > ui.dp(150);
            // a keyboard that floats takes no room; with one of its own (plugged in) none is ever seen here: the
            // suggestions stay then until the field is left
            boolean typing = keyboard;
            if (!typing && android.os.Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsets in = root.getRootWindowInsets();
                typing = in != null && in.isVisible(android.view.WindowInsets.Type.ime());
            }
            keyboardSeen |= typing;
            if (!typing && keyboardSeen && suggestScroll.getVisibility() == View.VISIBLE) suggestScroll.setVisibility(View.GONE);
            boolean cramped = keyboard && r.height() < ui.dp(TAB_BAR_ROOM);
            boolean tight = keyboard && r.height() < ui.dp(TIGHT);
            if (cramped != tabBarCramped || keyboard != keyboardShown || tight != tightWindow) {
                tabBarCramped = cramped;
                keyboardShown = keyboard;
                tightWindow = tight;
                root.post(() -> {                    // not while this layout pass is running
                    updateTabBar();
                    input.setMaxLines(tightWindow ? 1 : shortWindow ? 2 : 4);
                    showQuick();
                });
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
        // while a word is typed in a short, narrow window the languages make room for the answer too
        if (chipRow != null) chipRow.setVisibility(shortWindow && typing ? View.GONE : View.VISIBLE);
    }

    /** Below this height (dp) the window is short: a phone turned sideways, half of a split screen. */
    private static final int SHORT_WINDOW = 480;
    private boolean shortWindow;
    /** The languages under the field; null where they stand beside it. */
    private View chipRow;
    /**
     * With less than this height (dp) above the keyboard no card of the answer is to be seen: the answer comes in one line
     * under the field ({@link #showQuick}); a tap on it closes the keyboard, and the whole answer is there.
     */
    private static final int TIGHT = 260;
    private boolean tightWindow;
    /** The answer in one line; null: none for the text in the field. */
    private CharSequence quick;
    private View quickView;

    private void setQuick(CharSequence answer) {
        quick = answer;
        showQuick();
    }

    private void showQuick() {
        if (quickView != null) suggestRow.removeView(quickView);
        quickView = null;
        if (!tightWindow || quick == null || quick.length() == 0) {
            if (suggestRow.getChildCount() == 0) suggestScroll.setVisibility(View.GONE);
            return;
        }
        TextView t = ui.line(16, ui.text, Ui.MEDIUM);
        t.setText(quick);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);          // (each language in its own direction, see quickOf)
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(ui.dp(48));
        t.setMaxWidth(getResources().getDisplayMetrics().widthPixels - ui.dp(40));
        t.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        t.setBackground(ui.touchInset(ui.ripple(ui.outline(ui.surface, ui.accent, 18), 18), 4));
        t.setOnClickListener(v -> hideKeyboard());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = ui.dp(8);
        suggestRow.addView(t, 0, lp);
        quickView = t;
        suggestScroll.setVisibility(View.VISIBLE);
        suggestScroll.scrollTo(0, 0);
    }

    /** "das Haus · خانه": the translations as the cards show them, in their order. */
    private CharSequence quickOf(Lookup l, List<Lookup.Result> results) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        for (Lookup.Result r : results) {
            String word = shownText(l, r);
            if (word.isEmpty()) continue;
            Nouns.Info noun = r.lang == Lang.DE ? ShownNoun.of(l, word, Lexicon.nouns()) : null;
            if (b.length() > 0) b.append(" · ");
            b.append('\u2068').append(Ui.in(r.lang, noun != null ? withArticle(noun, word) : word)).append('\u2069');
        }
        return b;
    }

    private void updateChips() {
        for (int k = 0; k < 4; k++) {
            boolean on = (k == 0 && forced == null) || (k > 0 && forced == Lang.values()[k - 1]);
            chips[k].setTextColor(on ? ui.onAccent : ui.text);
            chips[k].setBackground(ui.touchInset(ui.ripple(on ? ui.round(ui.accent, 18) : ui.outline(ui.surface, ui.line, 18), 18), 6));
            chips[k].setSelected(on);
        }
    }

    /**
     * One word is typed with the app's own suggestions; from the first space on (a phrase, a sentence) the keyboard
     * may suggest words. Enter still searches, and nothing is corrected by itself (no auto-correct flag).
     */
    private static final int WORD_INPUT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            SENTENCE_INPUT = InputType.TYPE_CLASS_TEXT;
    private static final java.util.regex.Pattern FIRST_SPACE = java.util.regex.Pattern.compile("\\S\\s");

    /** Longer than the pause between two letters: a keyboard started again while someone types loses letters. */
    private static final long KEYBOARD_PAUSE = 800;
    private boolean keyboardOutdated;
    private final Runnable restartKeyboard = () -> {
        keyboardOutdated = false;
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null && input.hasFocus()) im.restartInput(input);
    };

    private void updateInputType() {
        int type = FIRST_SPACE.matcher(input.getText()).find() ? SENTENCE_INPUT : WORD_INPUT;
        if (type != input.getInputType()) {
            input.setRawInputType(type);             // (setInputType would make the field one line again)
            keyboardOutdated = true;
        }
        if (!keyboardOutdated) return;
        // told once the typing pauses: every letter typed meanwhile puts it off
        input.removeCallbacks(restartKeyboard);
        input.postDelayed(restartKeyboard, KEYBOARD_PAUSE);
    }

    private void updateFieldButtons() {
        updateInputType();
        boolean empty = input.getText().length() == 0;
        clearBtn.setVisibility(empty ? View.GONE : View.VISIBLE);
        pasteBtn.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ typing and looking up

    private void setInput(String t) {
        longText = null;                          // a long text, when it is one, is noted after (paste, Share)
        brought = false;
        returnTo = 0;                             // the place kept over a turn was the word's before
        settingText = true;
        input.setText(t);
        input.setSelection(input.getText().length());
        settingText = false;
        typedByHand = false;
        quick = null;
        updateFieldButtons();
    }

    /** A text from outside (pasted, shared) or from Recent: as one line in the field, its own lines kept beside it. */
    private void setText(String raw) {
        String t = Text.collapse(Text.joined(raw));
        setInput(t.length() <= LongText.KEPT ? t : Text.clean(t));
        longText = LongText.needed(raw, Lexicon.resolver()) ? Text.forReader(raw) : null;
    }

    /** The word on screen came from another app (Share, the text menu); cleared once the user types. */
    private boolean fromOutside;
    /**
     * A shared or pasted text that is translated in parts ({@link LongText}), or null: as it came, with its lines (the
     * field has it as one line, or only its start), at most {@link Text#READER_MAX} characters.
     */
    private String longText;
    /** The choices the result on screen was drawn with ({@link #choices}): changed meanwhile, it is drawn again. */
    private String shownWith = "";

    /** What a result's look follows: Meaning first and the languages shown (Settings), the learner's languages (Me). */
    private String choices() {
        return store.meaningFirst() + "|" + store.shownTranslations() + "|" + store.learning() + "|" + store.explainLang();
    }

    /**
     * Opened from another screen (a saved word, a word of a text): Back returns to that screen at once. As the
     * Translate tab, Back with a word on screen goes back to the home screen (recent words), as the Clear button
     * does, instead of leaving the app; with nothing typed (or a word another app sent), Back leaves the whole
     * app (the other tabs behind it are closed too, none of them comes up).
     */
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (!aside.isEmpty()) {
            bringBack();
            return;
        }
        if (!tabRoot) {
            if (flow != null) flow.saveNow();       // the word stays in Recent
            super.onBackPressed();
            return;
        }
        if (homeShown && recentSearch != null) {
            endRecentSearch();
            return;
        }
        if (input != null && input.getText().length() > 0 && !fromOutside) {
            flow.saveNow();                         // the word stays in Recent, as when it is left by typing
            setInput("");
            onTextChanged();
            hideKeyboard();
            return;
        }
        flow.saveNow();
        finishAffinity();
    }

    private void onTextChanged() {
        if (!settingText) {
            flow.meantNot();
            fromOutside = false;
            brought = false;
            returnTo = 0;
            aside.removeIf(a -> a.reading);
            longText = null;                      // typed on: no longer the text that was cut
            if (!Text.clean(input.getText().toString()).isEmpty()) {
                // a new word: after it the home page starts at its top again, with all its words
                typedByHand = true;
                homeY = 0;
                recentSearch = null;
            }
        }
        updateTabBar();                           // typing: the result gets the tab bar's room
        if (forcedOnce) {                         // the language was for the opened word only
            forcedOnce = false;
            forced = null;
            updateChips();
        }
        voiceAlternatives.clear();
        updateFieldButtons();
        quick = null;
        updateSuggestions();
        flow.textChanged();
    }

    /** The language chosen for the typed text; none for Persian text while the chip says German (see {@link Text#fitting}). */
    private Lang typedLang() {
        return Text.fitting(forced, input == null ? null : input.getText().toString());
    }

    /** Shows the words that start with what is being typed; tapping one translates it. */
    private void updateSuggestions() {
        List<String> words = input.hasFocus() ? Lexicon.suggestions(input.getText().toString(), typedLang(), 6) : new java.util.ArrayList<>();
        suggestRow.removeAllViews();
        for (String w : words) {
            TextView c = ui.text(15, ui.text, Ui.REGULAR);
            c.setText(w);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(48));                  // tall enough to tap; the chip itself drawn 36dp
            c.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            c.setBackground(ui.touchInset(ui.ripple(ui.round(ui.accentSoft, 18), 18), 6));
            c.setContentDescription(getString(R.string.suggestion_desc, w));
            c.setOnClickListener(v -> {
                setInput(w);
                suggestScroll.setVisibility(View.GONE);
                flow.lookup(true);
                hideKeyboard();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            suggestRow.addView(c, lp);
        }
        suggestScroll.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE);
        suggestScroll.scrollTo(0, 0);
        showQuick();
        flow.suggestionsShown(words);
    }

    /** True when every result is just the typed text again (kept here for the bubble and the backfill). */
    static boolean echoes(Lookup l) {
        return LookupFlow.echoes(l);
    }

    private void paste() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = cm != null ? cm.getPrimaryClip() : null;
        CharSequence cs = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0).coerceToText(this) : null;
        String raw = cs != null ? cs.toString() : "", t = Text.collapse(raw);
        if (t.isEmpty()) {
            Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        setText(raw);
        flow.lookup(true);
        hideKeyboard();
    }

    // ------------------------------------------------------------------ showing results

    /**
     * @param corrected the typed text was misspelled and unknown, so {@code l} is the corrected word's lookup
     */
    /** The line "Tap here to translate it online" under what is shown, or an older one that is gone. */
    private TextView staysLine;

    private void showLookup(Lookup l, boolean detected, boolean corrected) {
        if (shown == null || !shown.key().equals(l.key())) {      // (Essen and essen are two)
            hush();
            if (shown != null) opened.clear();
        }
        leaveHome();
        shown = l;
        shownCorrected = corrected;
        shownWith = choices();
        content.removeAllViews();
        hideTypedSuggestion(l);

        // 1. A changed word first: what is shown is not what was typed (corrected), or may not be the word meant
        // ("Did you mean"). Read before the answer, with a way back to the typed word.
        // One suggestion: a word the recognizer also heard and that is a real word (gemütlich) goes before a
        // spelling correction (demütig); the other heard words join the other spellings below it.
        String suggestion = corrected ? null : l.hasSuggestion() ? l.suggestion : null;
        if (!corrected && !voiceAlternatives.isEmpty()) {
            String heard = knownAlternative(l);
            if (heard != null && (suggestion != null || !Spelling.known(Lexicon.words(l.source), Text.clean(l.query)))) suggestion = heard;
        }
        boolean suggestionCard = corrected || suggestion != null;
        if (flow.isServiceGuess(l)) content.addView(guessNote());
        if (corrected) content.addView(correctedRow(l));
        else if (suggestion != null) content.addView(suggestionRow(suggestion));
        if (suggestionCard) {
            View also = otherSpellings(corrected ? l.query : suggestion, l);
            if (also != null) content.addView(also);
        }
        if (!voiceAlternatives.isEmpty() && !suggestionCard) content.addView(alternativesRow(l));

        // 2. One line about the word: its language, its kind (when it has one), its level; save and speak
        List<String> kinds = wordKinds(l);
        // (a Persian word whose meanings are offered under the answer: only the kind of the one shown)
        if (kinds.size() > 1 && l.source == Lang.FA && Homographs.of(l).size() > 1) {
            String kind = Senses.shownKind(l);
            kinds = kind.isEmpty() ? new java.util.ArrayList<>() : java.util.Collections.singletonList(kind);
        }
        content.addView(headerRow(l, detected, kinds.size() == 1 ? kinds.get(0) : null));
        View kindChips = kindRow(l, kinds);
        if (kindChips != null) content.addView(kindChips);
        View numRow = numberRow(l);
        if (numRow != null) content.addView(numRow);
        // the typed German noun with its article and plural, or the typed German verb's main forms
        View nounRow = typedNounRow(l);
        if (nounRow != null) content.addView(nounRow);
        else {
            View forms = l.source == Lang.DE ? verbFormsRow(l, null) : null;
            if (forms != null) content.addView(forms);
        }
        // the other word with these letters (die Wand: the past of winden), before anything one has to scroll for
        View other = otherRow(l);
        if (other != null) content.addView(other);

        // (the explanation asks a server for the words: not for a text that stays on this phone)
        boolean meaning = MeaningView.shows(l) && !OnDevice.staysHere(l);
        LinearLayout picture = column(), meaningBox = column();
        // Tablet or sideways: the two parts side by side; on a phone one below the other.
        LinearLayout first = content, second = content;
        // (without a meaning everything is in the first part: two columns would leave the right half empty)
        if (ui.wide() && meaning) {
            LinearLayout cols = new LinearLayout(this);
            first = column();
            second = column();
            cols.addView(first, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            sp.leftMargin = ui.dp(14);
            cols.addView(second, sp);
            content.addView(cols);
        }
        View senseRow = senseRow(l), half = halfNote(l);
        View actions = actionRow(l);
        View groups = topicRow(l);
        // a false friend's note under the first translation: the answer stays at the top
        View falseFriend = falseFriendRow(l);
        // also under a false friend's note: that says what the other word means, this row opens it (fast)
        View also = detected && suggestion == null && !corrected ? alsoRow(l) : null;
        // the language being learned first, then the learner's own language
        List<Lookup.Result> results = new ArrayList<>(l.shownIn(store.shownTranslations()));
        Lang learning = store.learning(), own = store.explainLang();
        results.sort((a, b) -> Integer.compare(Lang.rank(a.lang, l.source, learning, own), Lang.rank(b.lang, l.source, learning, own)));
        if (meaning && store.meaningFirst()) {
            // learn from the meaning first (Settings); the translation is one tap away
            first.addView(picture);
            first.addView(meaningBox);
            LinearLayout hidden = column();
            // shown already for this word (a meaning chosen after it was shown: it stays shown)
            String word = l.key();
            boolean open = word.equals(revealedWord);
            hidden.setVisibility(open ? View.VISIBLE : View.GONE);
            for (Lookup.Result r : results) {
                hidden.addView(card(l, r));
                if (senseRow != null && senseRow.getParent() == null) hidden.addView(senseRow);
            }
            if (senseRow != null && senseRow.getParent() == null) hidden.addView(senseRow);
            if (half != null) hidden.addView(half);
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
            if (also != null) second.addView(also);
            second.addView(familyCard(l));
            if (groups != null) second.addView(groups);
            if (actions != null) second.addView(actions);
        } else {
            // translation, its tools (examples, conjugation …), then the picture and the meaning
            for (Lookup.Result r : results) {
                first.addView(card(l, r));
                if (falseFriend != null && falseFriend.getParent() == null) first.addView(falseFriend);
                if (senseRow != null && senseRow.getParent() == null) first.addView(senseRow);
            }
            if (half != null) first.addView(half);
            if (senseRow != null && senseRow.getParent() == null) first.addView(senseRow);
            if (falseFriend != null && falseFriend.getParent() == null) first.addView(falseFriend);
            if (also != null) first.addView(also);
            first.addView(familyCard(l));
            if (groups != null) first.addView(groups);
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
            if (OnDevice.staysHere(l)) {                // sent only when asked for
                via.setText(R.string.via_on_device_stays);
                via.setTextColor(ui.accent);
                via.setMinHeight(ui.dp(48));
                via.setGravity(Gravity.CENTER_VERTICAL);
                via.setBackground(ui.ripple(null, 0));
                via.setOnClickListener(Ui.once(v -> flow.lookupOnline()));
                staysLine = via;
            }
            content.addView(via);
        }
        if (meaning) meaningView.fill(l, picture, meaningBox);
        goingTo = -1;
        scroll.scrollTo(0, 0);
        if (returnTo > 0) scroll.post(() -> {
            if (returnTo > 0 && shown == l) scroll.scrollTo(0, Math.round(returnTo * content.getHeight()));
            if (shown == l) returnTo = 0;
        });
        // (the meaning first: the translation is not given away here)
        setQuick(meaning && store.meaningFirst() && !l.key().equals(revealedWord) ? getString(R.string.show_translation) : quickOf(l, results));
        if (!l.key().equals(animatedKey)) Feel.appear(content);      // a new word fades in; a refresh does not
        animatedKey = l.key();
    }

    /**
     * The word's language, its kind when it has a single one ("German · noun") and its level, with the star and
     * the speaker: one line above the translations.
     */
    private View headerRow(Lookup l, boolean detected, String kind) {
        LinearLayout src = new LinearLayout(this);
        src.setGravity(Gravity.CENTER_VERTICAL);
        src.setPadding(ui.dp(6), 0, 0, 0);
        src.setMinimumHeight(ui.dp(48));
        // the language, then the kind and the level as small chips; the star and the speaker always keep their room
        LinearLayout info = new LinearLayout(this);
        info.setGravity(Gravity.CENTER_VERTICAL);
        TextView from = ui.line(13, ui.sub, Ui.MEDIUM);
        from.setText(getString(detected ? R.string.from_detected : R.string.from_lang, l.source.label));
        Ui.heading(from);
        // (it shrinks, with an ellipsis, before the kind and level chips do, and only when the row is too narrow:
        // the chips follow it)
        info.addView(from, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (kind != null) {
            TextView k = ui.line(12, ui.accent, Ui.MEDIUM);
            k.setText(kind);
            k.setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3));
            k.setBackground(ui.round(ui.accentSoft, 10));
            k.setContentDescription(getString(R.string.word_kind_desc, kind));
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            kp.leftMargin = ui.dp(8);
            info.addView(k, kp);
        }
        String level = MeaningView.applies(l) ? Lexicon.level(l.query, l.source) : null;
        if (level != null) {
            TextView lv = ui.text(12, ui.accent, Ui.MEDIUM);
            lv.setText(level);
            lv.setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3));
            lv.setBackground(ui.round(ui.accentSoft, 10));
            lv.setContentDescription(getString(R.string.level_desc, level, Levels.name(level)));
            lv.setTooltipText(level + " · " + Levels.name(level));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = ui.dp(6);
            info.addView(lv, lp);
        }
        // the line as wide as its texts, at most the room left by the star and the speaker
        android.widget.FrameLayout room = new android.widget.FrameLayout(this);
        room.addView(info, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.START));
        src.addView(room, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (SaveAs.can(l)) src.addView(starButton(l), new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        View say = speaker(l.query, l.source, null);
        if (say != null) src.addView(say, ui.speakParams());
        return src;
    }

    /** Reads a long text's translation aloud. */
    private TextVoice textVoice;

    /**
     * The speaker of the text looked up or of a translation. Without a German or English voice on the phone it is
     * dimmed and offers to install one (few phones have a Persian voice: nothing is shown then; nor before the
     * phone's voice has answered).
     */
    private View speaker(String text, Lang lang, Runnable also) {
        if (speakable.contains(lang)) return ui.speakButton(text, lang, getString(R.string.speak_lang, lang.label), also);
        if (lang == Lang.FA || Speech.starting()) return null;
        ImageButton b = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.no_voice, lang.label));
        b.setAlpha(0.45f);
        b.setOnClickListener(v -> Speech.offerVoice(this, lang));
        return b;
    }

    private View shareButton(Lang l, java.util.function.Supplier<String> text) {
        ImageButton share = ui.iconButton(Icons.Kind.SHARE, ui.sub, getString(R.string.share_lang, l.label));
        share.setOnClickListener(Ui.once(v -> {
            flow.saveNow();
            try {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text.get()), null));
            } catch (RuntimeException e) {
                copy(text.get());                          // no app takes a text: on the clipboard at least
            }
        }));
        return share;
    }

    /**
     * A text of several lines, or one longer than a lookup takes: translated in parts, in order, with its lines
     * ({@link LongText}). {@code kept}: its translation from Recent, or null.
     */
    private void showText(String raw, Lookup kept, boolean online) {
        Lang chosen = typedLang();
        String choices = choices(), key = chosen + "|" + choices + "|" + raw;
        if (!online && key.equals(content.text)) return;             // (Enter pressed while it is being translated)
        if (shown != null || content.text != null) content.setOld(true);
        int gen = flow.generation();
        Lookup before = kept != null ? kept : LongText.before(raw, chosen, history);
        // (right after the app starts the word lists tell the languages a moment later)
        Net.run(() -> {
            Lexicon.await(4000);
            return LongText.open(raw, before, online, chosen, Lexicon.resolver());
        }, (t, err) -> {
            if (gen != flow.generation() || isFinishing() || isDestroyed() || t == null) return;
            hush();
            leaveHome();
            shown = null;
            shownWith = choices;
            opened.clear();
            content.removeAllViews();
            content.text = key;
            TextView from = ui.text(14, ui.sub, Ui.MEDIUM);
            from.setText(getString(R.string.from_lang, t.lang.label));
            Ui.heading(from);
            from.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), 0);
            content.addView(from);
            LinearLayout box = column();
            content.addView(box);
            if (textVoice == null) textVoice = new TextVoice(this, ui);
            ScanTranslation page = new ScanTranslation(this, ui, engine, store, box, new ScanTranslation.Host() {
                @Override public void copy(String text) {
                    MainActivity.this.copy(text);
                }

                @Override public void say(ImageButton b, String text, Lang l) {
                    textVoice.say(b, text, l);
                }

                @Override public void buttons(LinearLayout head, Lang l, java.util.function.Supplier<String> text) {
                    head.addView(shareButton(l, text), new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
                }

                @Override public boolean wanted() {
                    return key.equals(content.text);
                }

                @Override public void translated(LongText done) {
                    Lookup whole = done.whole(System.currentTimeMillis());
                    if (whole != null) flow.keepText(whole);
                    content.say(getString(R.string.text_translated));
                }

                @Override public void again() {
                    flow.lookupOnline();
                }
            });
            List<Lang> order = new java.util.ArrayList<>(java.util.Arrays.asList(t.lang.targets()));
            order.sort(java.util.Comparator.comparingInt(l -> Lang.rank(l, t.lang, store.learning(), store.explainLang())));
            if (t.complete()) page.kept(t, order);
            else page.start(t, order, online);
            // the reader takes German and English
            if (Text.tooLong(raw) && t.lang != Lang.FA) {
                TextView open = ui.pill(getString(R.string.text_cut_reader), false);
                open.setOnClickListener(Ui.once(v -> {
                    hideKeyboard();
                    startActivity(new Intent(this, ReaderActivity.class).setAction(Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, Text.forReader(raw)));
                }));
                LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                op.topMargin = ui.dp(16);
                content.addView(open, op);
            }
            goingTo = -1;
            scroll.scrollTo(0, 0);
            float at = returnTo;                                     // (turned: what is translated is there again)
            returnTo = 0;
            if (at > 0) scroll.post(() -> scroll.scrollTo(0, Math.round(at * content.getHeight())));
        });
    }

    /** The word typed in full is one of the suggestions under the field: that chip says nothing new. */
    private void hideTypedSuggestion(Lookup l) {
        if (suggestRow == null || suggestScroll.getVisibility() != View.VISIBLE) return;
        String typed = Text.key(input.getText().toString());
        if (!typed.equals(Text.key(l.query))) return;
        for (int k = suggestRow.getChildCount() - 1; k >= 0; k--) {
            View c = suggestRow.getChildAt(k);
            if (c instanceof TextView && Text.key(((TextView) c).getText().toString()).equals(typed)) suggestRow.removeViewAt(k);
        }
        if (suggestRow.getChildCount() == 0) suggestScroll.setVisibility(View.GONE);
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
        hush();                                    // the microphone would hear it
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
        if (request != VOICE_REQUEST) return;
        java.util.ArrayList<String> heard = Heard.of(this, result, data);
        if (heard == null) return;
        List<String> alt = new java.util.ArrayList<>();
        for (String h : heard) {
            String c = Text.clean(h);
            boolean dup = false;
            for (String a : alt) dup |= a.equalsIgnoreCase(c);
            if (!c.isEmpty() && !dup) alt.add(c);
        }
        if (alt.isEmpty()) return;
        // the spoken language is for this word only (as a word opened from a panel): typing goes back to
        // automatic, unless the user's own chip said this language already
        if (voiceLang != null) forceOnce(voiceLang);
        voiceAlternatives = alt.size() > 1 ? alt : new java.util.ArrayList<>();
        setInput(alt.get(0));
        flow.lookup(true);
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

    /** The word's kinds (noun, verb …), the one shown first; empty when it has none to show. */
    private List<String> wordKinds(Lookup l) {
        if (!MeaningView.applies(l) || l.results.isEmpty() || Resolver.NUMBER.equals(l.service)) return new ArrayList<>();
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
        return Senses.kinds(l, dictKinds, dictOrder, noun);
    }

    /**
     * A word with several kinds (Fliege: noun · verb): one chip each, the one shown chosen; tap another to see
     * that meaning. A single kind is written in the line above instead.
     */
    private View kindRow(Lookup l, List<String> kinds) {
        if (kinds.size() < 2) return null;
        String shownKind = Senses.shownKind(l);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(6), 0, 0, ui.dp(10));
        for (String k : kinds) {
            Senses.Option o = Senses.ofKind(l, k);
            boolean on = k.equals(shownKind);
            TextView c = ui.text(13, on ? ui.onAccent : ui.accent, Ui.MEDIUM);
            c.setText(k);
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(ui.dp(48));                 // all the same height, each tall enough to tap; drawn 44dp
            c.setPadding(ui.dp(14), ui.dp(5), ui.dp(14), ui.dp(5));
            c.setBackground(ui.touchInset(on ? ui.round(ui.accent, 22) : o != null ? ui.ripple(ui.outline(ui.bg, ui.accent, 22), 22) : ui.round(ui.accentSoft, 22), 2));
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
            Resolver r = Lexicon.resolver();
            List<String> words = WordFamily.roots(q, l.baseForm, r == null ? null : r.bases(q, l.source), l.source, Lexicon.nouns());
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
        head.setBackground(ui.ripple(ui.plain(0x00000000, 18), 18));       // on the family's card: its line shows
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
        head.setContentDescription(voiced(getString(open ? R.string.family_open_desc : R.string.family_closed_desc, list), f.lang, list));
        Ui.heading(head);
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
        rows.addView(familyRow(f.lang, f.kind, f.kind, "", f.word, getString(R.string.family_this_word), "", null));
        // in the languages shown (Settings, Translations shown), as the translations above it
        List<Lang> langs = Shown.of(f.lang, store.shownTranslations());
        for (java.util.Map.Entry<String, List<WordFamily.Member>> e : f.byKind.entrySet()) {
            boolean firstOfKind = true;
            for (WordFamily.Member m : e.getValue()) {
                String[] said = m.said(langs);
                rows.addView(familyRow(f.lang, firstOfKind ? m.kind : "", m.kind, m.article, m.word, said[0], said[1], () -> openWord(m.word, f.lang, (f.lang == Lang.DE ? m.en : m.de) + "\n" + m.fa)));
                firstOfKind = false;
            }
        }
        if (f.adverbNote) {
            TextView note = ui.text(13, ui.sub, Ui.REGULAR);
            note.setText(f.adverbEn.isEmpty() || !langs.contains(Lang.EN) ? getString(R.string.family_adverb_plain, f.word)
                    : getString(R.string.family_adverb, f.word, f.adverbEn));
            note.setLineSpacing(0, 1.2f);
            note.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(4));
            rows.addView(note);
        }
        box.addView(rows);
    }

    /**
     * One word of the family: its kind ({@code label}, shown on the first word of a kind), (article and) word, and
     * its meaning, with a second one under it ("" for none). {@code open} null: the looked-up word itself, not tappable.
     */
    private View familyRow(Lang lang, String label, String kind, String article, String word, String fa, String en, Runnable open) {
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
        // the whole word: a long one ("Verantwortlichkeit") takes a second line instead of ending in "…"
        TextView t = ui.text(16, self ? ui.accent : ui.text, self && ui.plainAccent() ? Ui.BOLD : Ui.MEDIUM);
        t.setMaxLines(3);
        t.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_FULL);
        t.setTextLocale(lang == Lang.DE ? Locale.GERMAN : Locale.ENGLISH);
        t.setText(word);
        w.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.38f);
        wp.rightMargin = ui.dp(8);
        row.addView(w, wp);

        LinearLayout m = column();
        TextView faView = ui.text(self ? 13 : 15, self ? ui.sub : ui.text, Ui.REGULAR);
        faView.setMaxLines(2);
        faView.setEllipsize(android.text.TextUtils.TruncateAt.END);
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
            row.setBackground(ui.ripple(ui.plain(0x00000000, 12), 12));
            row.setClickable(true);
            row.setFocusable(true);
            String meaning = fa.isEmpty() ? en : en.isEmpty() ? fa : fa + ", " + en;
            String of = (article + " " + word).trim();
            row.setContentDescription(meaning.isEmpty() ? voiced(getString(R.string.suggestion_desc, word), lang, word)
                    : voiced(getString(R.string.family_member_desc, kind, of, meaning), lang, of, Lang.FA, fa, Lang.EN, en));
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
                flow.lookup(true);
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
     * The tools above the recent words: Scan text, Read and Words from a text (voice search is in the field). Review,
     * the practices and the saved words are in the Learn, Practice and Me tabs.
     */
    private View toolsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, ui.dp(4), 0, ui.dp(6));
        String[] labels = {getString(R.string.scan_text), getString(R.string.reader), getString(R.string.text_words)};
        Icons.Kind[] icons = {Icons.Kind.CAMERA, Icons.Kind.BOOK, Icons.Kind.LIST};
        Class<?>[] screens = {ScanActivity.class, ReaderActivity.class, TextWordsActivity.class};
        for (int i = 0; i < labels.length; i++) {
            LinearLayout t = ui.actionPill(icons[i], labels[i]);
            t.setPadding(ui.dp(10), 0, ui.dp(12), 0);                    // (the three beside each other on most phones)
            final Class<?> screen = screens[i];
            t.setOnClickListener(Ui.once(v -> {
                hideKeyboard();
                startActivity(new Intent(this, screen));
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48));
            if (i > 0) lp.leftMargin = ui.dp(8);
            row.addView(t, lp);
        }
        // a large text size may make the row wider than the screen: it then scrolls sideways
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    /**
     * A description with words of other languages in it, each to be said by the voice of its language: {@code words} are
     * pairs of a language and a text, in the order they stand in {@code said}.
     */
    private static CharSequence voiced(String said, Object... words) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(said);
        int from = 0;
        for (int i = 0; i + 1 < words.length; i += 2) {
            Lang l = (Lang) words[i];
            String w = (String) words[i + 1];
            int at = l == null || w.isEmpty() ? -1 : said.indexOf(w, from);
            if (at < 0) continue;
            from = at + w.length();
            b.replace(at, from, Ui.in(l, w));
        }
        return b;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    /**
     * What the star saves for {@code l} ({@link SaveAs}): for a Persian text its translation in the language learned,
     * but a Persian card saved by an older version is still the one its star stands for.
     */
    static SaveAs saveAs(Context c, Lookup l) {
        SaveAs own = SaveAs.own(l, Lexicon::germanCase);
        if (l.source != Lang.FA || Store.notebook(c).isSaved(own.lang, own.word)) return own;
        Lang learning = new Store(c).learning();
        Dict d = Lexicon.dict(learning), other = Lexicon.dict(learning == Lang.DE ? Lang.EN : Lang.DE);
        return SaveAs.of(l, learning, Lexicon::germanCase, Lexicon.nouns(), w -> d == null ? null : d.lookup(w, 0),
                w -> other == null ? null : other.lookup(w, 0));
    }

    /** A translation's text as it is shown and saved ({@link SaveAs#shown}). */
    static String shownText(Lookup l, Lookup.Result r) {
        Dict d = r.lang == Lang.FA ? null : Lexicon.dict(r.lang);
        return SaveAs.shown(l, r, w -> d == null ? null : d.lookup(w, 0));
    }

    private SaveAs saveAs(Lookup l) {
        return saveAs(this, l);
    }

    /** "Saved", or for a Persian word what is saved: "Saved: das Haus". */
    private void toastSaved(Lookup l, SaveAs as, String folder) {
        String said = savedText(this, l, as, folder);
        Toast.makeText(this, said, Toast.LENGTH_SHORT).show();
    }

    static String savedText(Context c, Lookup l, SaveAs as, String folder) {
        boolean own = as.lang == l.source;
        if (!folder.isEmpty()) return own ? c.getString(R.string.saved_to, folder) : c.getString(R.string.word_saved_as_to, folder, named(as));
        return own ? c.getString(R.string.word_saved) : c.getString(R.string.word_saved_as, named(as));
    }

    /** The saved word with its article, as the list shows it: "das Haus". */
    static String named(SaveAs as) {
        String article = as.lang == Lang.DE ? ReviewModes.articleOf(as.word, Lexicon.nouns()) : null;
        return article == null ? as.word : article + " " + as.word;
    }

    /** What a star stands for, whatever its word is saved as by now: the text looked up. */
    static String starKey(Lookup l) {
        return Notebook.Card.key(l.source, l.query);
    }

    /**
     * A star that is on, tapped: the saved word is taken off when its card has nothing but the meaning looked up; with more
     * on it, the learner is asked ({@link StarQuestion}). {@code draw}: the star shown anew.
     */
    private void takeOff(Notebook nb, Lookup l, SaveAs as, Runnable draw) {
        Notebook.Off off = nb.off(as);
        if (off == Notebook.Off.WORD || off == Notebook.Off.MEANING) {
            takeOff(nb, l, as, off == Notebook.Off.MEANING, draw);
            return;
        }
        StarQuestion.ask(this, ui, as, off == Notebook.Off.ASK_WORD ? null : () -> {
            takeOff(nb, l, as, true, draw);
            draw.run();
        }, () -> {
            takeOff(nb, l, as, false, draw);
            draw.run();
        });
    }

    /** As above, once it is clear what goes. With Undo it returns as it was (folder, meanings, review progress). */
    private void takeOff(Notebook nb, Lookup l, SaveAs as, boolean meaning, Runnable draw) {
        Notebook.Meaning one = meaning ? nb.takeMeaning(as) : null;
        Notebook.Removed was = meaning ? null : nb.remove(as, System.currentTimeMillis());
        if (one == null && was == null) return;                  // (changed on another screen meanwhile)
        Context app = getApplicationContext();
        showUndo(one != null ? getString(R.string.meaning_unsaved, named(as)) : getString(R.string.word_unsaved), starKey(l), () -> {
            if (one != null) nb.giveBack(one);
            else nb.undoRemove(was);
            WidgetProvider.updateAll(app);
        }, draw);
        WidgetProvider.updateAll(this);
    }

    /** Another meaning of a word that is saved: it comes to the word's card, whose reviews and folder stay. */
    private void addMeaning(Notebook nb, SaveAs as) {
        nb.addMeaning(as);
        WidgetProvider.updateAll(this);
        Toast.makeText(this, getString(R.string.meaning_added, named(as)), Toast.LENGTH_SHORT).show();
    }

    /** Star: saves the word in the notebook (choosing a folder when there are folders); tap again to remove. */
    private ImageButton starButton(Lookup l) {
        return starButton(l, null, ui);
    }

    /**
     * As above; {@code afterSave} runs once the word is saved (the day card keeps its example sentence with it);
     * {@code ui}: the colours where it stands.
     */
    private ImageButton starButton(Lookup l, Runnable afterSave, Ui ui) {
        Notebook nb = Store.notebook(this);
        SaveAs[] as = {saveAs(l)};
        ImageButton star = ui.iconButton(Icons.Kind.STAR, ui.sub, "");
        Runnable update = () -> {
            as[0] = saveAs(l);
            boolean saved = nb.has(as[0]);
            star.setImageDrawable(Icons.of(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, saved ? ui.accent : ui.sub));
            String d = getString(saved ? R.string.unsave_word : R.string.save_word);
            star.setContentDescription(d);
            star.setTooltipText(d);
        };
        update.run();
        star.setOnClickListener(v -> {
            if (nb.has(as[0])) {
                takeOff(nb, l, as[0], () -> {
                    // the page drawn again meanwhile (voices or word lists ready): its own star shows it
                    if (star.isAttachedToWindow()) update.run();
                    else redrawPage();
                });
                update.run();
                Feel.tick(star);
                return;
            }
            if (takeBack(l)) {
                update.run();                          // it may have been taken off elsewhere on the screen
                Feel.pop(star);
                return;
            }
            if (nb.lacks(as[0])) {
                addMeaning(nb, as[0]);
                update.run();
                Feel.pop(star);
                return;
            }
            List<String> folders = nb.folders();
            if (folders.isEmpty()) {
                nb.savePage(as[0], "", System.currentTimeMillis());
                if (afterSave != null) afterSave.run();
                WidgetProvider.updateAll(this);
                toastSaved(l, as[0], "");
                update.run();
                Feel.pop(star);
                return;
            }
            FolderPicker.choose(this, ui, nb, getString(R.string.save_to), "", f -> {
                nb.savePage(as[0], f, System.currentTimeMillis());
                if (afterSave != null) afterSave.run();
                WidgetProvider.updateAll(this);
                toastSaved(l, as[0], f);
                update.run();
                Feel.pop(star);
            });
        });
        return star;
    }

    /** "Did you mean house?" — tap to look up the corrected word instead. */
    /**
     * A word that is in no dictionary (kumm, isch): no translation, which would only be a guess; the words it
     * may be, and the service's guess when asked for.
     */
    private void showUnknown(String typed, List<String> near) {
        if (shown != null) hush();
        leaveHome();
        shown = null;
        opened.clear();
        content.removeAllViews();
        LinearLayout box = column();
        box.setBackground(ui.round(ui.surface, 18));
        box.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(8));
        TextView t = ui.text(17, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.unknown_word, typed));
        Ui.heading(t);
        t.setLineSpacing(0, 1.2f);
        box.addView(t);
        TextView why = ui.text(14, ui.sub, Ui.REGULAR);
        why.setText(R.string.unknown_word_hint);
        why.setLineSpacing(0, 1.25f);
        box.addView(why, Page.full(ui.dp(6), 0));
        if (!near.isEmpty()) {
            TextView label = ui.line(13, ui.sub, Ui.MEDIUM);
            label.setText(R.string.did_you_mean);
            box.addView(label, Page.full(ui.dp(16), ui.dp(6)));
            for (String word : near) box.addView(nearRow(word), Page.full(0, ui.dp(8)));
        }
        TextView guess = ui.line(14, ui.accent, Ui.MEDIUM);
        guess.setText(R.string.unknown_show_guess);
        guess.setGravity(Gravity.CENTER_VERTICAL);
        guess.setMinHeight(ui.dp(48));
        guess.setBackground(ui.ripple(null, 12));
        guess.setOnClickListener(v -> {
            Feel.tick(guess);
            hideKeyboard();
            flow.lookupExact();
        });
        box.addView(guess, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = ui.dp(8);
        content.addView(box, bp);
        setQuick(t.getText());
    }

    /** One word offered for an unknown one, with its language; a tap translates it. */
    private View nearRow(String word) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ui.ripple(ui.round(ui.accentSoft, 14), 14));
        row.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        row.setMinimumHeight(ui.dp(48));
        TextView w = ui.text(18, ui.accent, Ui.MEDIUM);
        w.setText(word);
        row.addView(w, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Lang l = Text.fitting(forced, word) != null ? forced : Text.persian(word) ? Lang.FA
                : Spelling.known(Lexicon.words(Lang.DE), word) ? Lang.DE : Lang.EN;
        TextView tag = ui.line(12, ui.sub, Ui.REGULAR);
        tag.setText(l.label);
        row.addView(tag);
        row.setContentDescription(voiced(getString(R.string.did_you_mean_desc, word), l, word));
        row.setOnClickListener(v -> openWord(word, l));
        return row;
    }

    /** "Also an English word: fast" under a word that was read as German; a tap translates it as the other one. */
    private View alsoRow(Lookup l) {
        Resolver res = Lexicon.resolver();
        Lang other = res.alsoIn(l);
        if (other == null) return null;
        String word = other == Lang.DE ? res.offered(l.query) : Text.clean(l.query).toLowerCase(Locale.ROOT);
        TextView t = ui.text(14, ui.accent, Ui.MEDIUM);
        t.setText(getString(other == Lang.DE ? R.string.also_german : R.string.also_english, word));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(ui.dp(48));
        t.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        t.setBackground(ui.ripple(null, 12));
        t.setOnClickListener(v -> openWord(word, other));
        return t;
    }

    /**
     * "Also the past of winden (to wind)" under die Wand, "Also a noun: der Stand (…)" under stand: the other word with
     * the same letters ({@link SmallNouns#other}); a tap opens it as a page of its own, Back comes back.
     */
    private View otherRow(Lookup l) {
        SmallNouns.Other o = l.source == Lang.DE ? Lexicon.resolver().small.other(l.query, store.explainLang()) : null;
        if (o == null) return null;
        TextView t = ui.text(14, ui.accent, Ui.MEDIUM);
        t.setText(otherText(this, o));
        Ui.bidi(t);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(ui.dp(48));
        t.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        t.setBackground(ui.ripple(null, 12));
        t.setOnClickListener(Ui.once(v -> openOther(o.word)));
        return t;
    }

    static String otherText(Context c, SmallNouns.Other o) {
        int text;
        switch (o.kind) {
            case PAST: text = R.string.also_past; break;
            case FORM: text = R.string.also_form; break;
            case VERB: text = R.string.also_verb; break;
            case ADJECTIVE: text = R.string.also_adjective; break;
            case NOUN: text = R.string.also_noun; break;
            case PLURAL: text = R.string.also_plural; break;
            default: text = R.string.also_word;
        }
        return c.getString(text, o.shown());
    }

    /** Opens the other word with the letters of the one on screen; Back brings this one back. */
    private void openOther(String word) {
        Aside last = aside.isEmpty() ? null : aside.get(aside.size() - 1);
        if (last != null && last.reading && Text.clean(last.text).equalsIgnoreCase(word)) {
            bringBack();                            // back to the word it came from (Essen, essen): the two do not pile up
            return;
        }
        flow.saveNow();                             // the word stays in Recent
        Aside a = new Aside(input.getText().toString(), longText, forced);
        a.reading = true;
        a.once = forcedOnce;
        a.exact = flow.exactKey();
        aside.add(a);
        forceOnce(Lang.DE);
        setInput(word);
        // as it is written: "rücken" is the verb here, not der Rücken
        flow.lookupOwn(Lang.DE);
        hideKeyboard();
    }

    /** Above the service's translation of a word that is in no dictionary, with the words it may be. */
    private View guessNote() {
        LinearLayout box = column();
        TextView t = ui.text(14, ui.sub, Ui.REGULAR);
        t.setText(R.string.unknown_guess_note);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(12));
        box.addView(t);
        if (flow.guessWords().isEmpty()) return box;
        TextView label = ui.line(13, ui.sub, Ui.MEDIUM);
        label.setText(R.string.did_you_mean);
        label.setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(6));
        box.addView(label);
        for (String word : flow.guessWords()) box.addView(nearRow(word), Page.full(0, ui.dp(8)));
        return box;
    }

    /** In place of a translation that is not there: on its way, or it did not come (a tap asks again); else null. */
    private View halfNote(Lookup l) {
        Lang[] all = l.source.targets();
        if (l.results.size() != 1 || all.length < 2 || Dict.SERVICE.equals(l.service)) return null;
        Lang missing = l.result(all[0]) == null ? all[0] : all[1];
        if (store.shownTranslations() != null && !store.shownTranslations().contains(missing)) return null;
        boolean waits = busy.getVisibility() == View.VISIBLE;
        TextView t = ui.text(14, waits ? ui.sub : ui.accent, Ui.REGULAR);
        t.setText(getString(waits ? R.string.half_waiting : R.string.half_missing, missing.label));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(ui.dp(48));
        t.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(12));
        if (!waits) {
            t.setBackground(ui.ripple(null, 12));
            t.setOnClickListener(Ui.once(v -> flow.lookupAgain()));
        }
        return t;
    }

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
        row.setContentDescription(voiced(getString(R.string.did_you_mean_desc, suggestion), shown == null ? null : shown.source, suggestion));
        row.setOnClickListener(v -> openOffered(suggestion, shown));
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
        panels.clear();
        if (examples) {
            LinearLayout b = ui.actionTile(Icons.Kind.EXAMPLES, getString(R.string.examples));
            b.setOnClickListener(Ui.once(v -> {
                flow.saveNow();
                sheets.showExamples(l);
            }));
            panels.put(DetailSheets.EXAMPLES, () -> sheets.showExamples(l));
            tiles.add(b);
        }
        if (!verbs.isEmpty()) {
            LinearLayout b = ui.actionTile(Icons.Kind.TABLE, getString(R.string.conjugation));
            b.setOnClickListener(Ui.once(v -> {
                flow.saveNow();
                sheets.showConjugation(verbs, l.source);
            }));
            panels.put(DetailSheets.CONJUGATION, () -> sheets.showConjugation(verbs, l.source));
            tiles.add(b);
        }
        if (!families.isEmpty()) {
            boolean english = families.containsKey(Lang.EN);
            LinearLayout b = ui.actionTile(Icons.Kind.FAMILY, getString(english ? R.string.phrasal_verbs : R.string.prefix_verbs));
            Runnable show = () -> sheets.showFamilies(families, verbs, l.source, (w, lang) -> openWord(w, lang));
            b.setOnClickListener(Ui.once(v -> {
                flow.saveNow();
                show.run();
            }));
            panels.put(DetailSheets.FAMILIES, show);
            tiles.add(b);
        }
        List<Grammar.Lesson> lessons = Lexicon.lessonsFor(l, verbs, 8);
        if (!lessons.isEmpty()) {
            LinearLayout b = ui.actionTile(Icons.Kind.BOOK, getString(R.string.grammar));
            b.setOnClickListener(Ui.once(v -> {
                flow.saveNow();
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
        openWord(word, lang, false);
    }

    private void openWord(String word, Lang lang, boolean meant) {
        if (!meant) flow.meantNot();
        if (lang != null) forceOnce(lang);
        else {
            forced = null;
            forcedOnce = false;
            updateChips();
        }
        setInput(word);
        flow.lookupOwn(lang);
        hideKeyboard();
    }

    /** Translates a word of a group ("The house": door · die Tür · در) with the meaning it has there. */
    private void openWord(Topics.Word w, Lang lang) {
        flow.meant(w.bare(lang), lang, w.meaning(lang), w.sense(lang));
        openWord(w.bare(lang), lang, true);
    }

    /** Translates a word shown with its meaning (the word of the day, a part of a compound): as that. */
    private void openWord(String word, Lang lang, String meaning) {
        boolean said = meaning != null && !meaning.trim().isEmpty();
        if (said) flow.meant(word, lang, meaning, null);
        openWord(word, lang, said);
    }

    /**
     * Translates a word offered for the typed one ("Did you mean", other spellings) in the language it is a word of;
     * in both lists, in the language of the lookup {@code l}. A chosen language that fits stays.
     */
    private void openOffered(String word, Lookup l) {
        if (forced == null || Text.fitting(forced, word) == null) {
            boolean de = Spelling.known(Lexicon.words(Lang.DE), word), en = Spelling.known(Lexicon.words(Lang.EN), word);
            Lang lang = Text.persian(word) ? Lang.FA : de != en ? de ? Lang.DE : Lang.EN : de && l != null && l.source != Lang.FA ? l.source : null;
            if (lang != null) forceOnce(lang);
        }
        setInput(word);
        flow.lookup(true);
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
        int gen = flow.generation();
        new Thread(() -> {
            List<String> words = new ArrayList<>();
            for (String a : heard) if (words.size() < 3) words.add(a);
            int max = Math.min(5, words.size() + 3);
            for (Spelling.Candidate c : typed.contains(" ") || typed.isEmpty() ? new ArrayList<Spelling.Candidate>()
                    : Lexicon.spellings(typed, Text.fitting(forced, typed), 6)) {
                // not the word shown, nor just a form of it (Kühlschrank → Kühlschränke), nor one already there
                String k = c.word.toLowerCase(Locale.ROOT), sh = shown.toLowerCase(Locale.ROOT);
                if (k.equals(sh) || sh.length() >= 4 && (k.startsWith(sh) || Words.fold(Lang.DE, k).startsWith(Words.fold(Lang.DE, sh)))) continue;
                boolean dup = false;
                for (String w : words) dup |= Text.key(w).equals(Text.key(c.word));
                if (!dup && words.size() < max) words.add(c.word);
            }
            runOnUiThread(() -> {
                if (gen != flow.generation() || isDestroyed() || words.isEmpty()) return;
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
            c.setMinHeight(ui.dp(48));                 // drawn 44dp
            c.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            c.setBackground(ui.touchInset(ui.ripple(ui.outline(ui.bg, ui.line, 22), 22), 2));
            c.setContentDescription(voiced(getString(R.string.suggestion_desc, w), shown == null ? null : shown.source, w));
            c.setOnClickListener(v -> openOffered(w, shown));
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
     * The word of the day on one line ("Word of the day · A1 — das Haus", with a speaker): above the recent words,
     * it leaves them in sight. A tap opens the whole card (meaning, example, picture), open for the rest of the day.
     */
    private View wordOfDayLine(String word, Lang learning, String level, Nouns.Info noun, String cardKey) {
        Ui on = ui.onStrong();                             // white on the card's own strong colour
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(on.ripple(dayGround(on, 18), 18));
        row.setPadding(on.dp(14), on.dp(6), on.dp(4), on.dp(6));
        row.setMinimumHeight(on.dp(64));
        ImageView sun = new ImageView(this);
        sun.setImageDrawable(Icons.of(Icons.Kind.SUNRISE, DayColors.SUN));
        sun.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(sun, new LinearLayout.LayoutParams(on.dp(22), on.dp(22)));
        LinearLayout text = column();
        TextView h = on.line(12, on.sub, Ui.MEDIUM);
        h.setText(getString(R.string.word_of_day, level));
        text.addView(h);
        TextView w = on.line(18, on.text, Ui.MEDIUM);
        w.setText(noun != null ? withArticle(noun, word, on) : word);
        text.addView(w);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = on.dp(12);
        row.addView(text, tp);
        String said = noun != null ? spokenNoun(noun, word) : word;
        if (Speech.canSpeak(learning)) row.addView(on.speakButton(said, learning), new LinearLayout.LayoutParams(on.dp(48), on.dp(48)));
        ImageView chev = new ImageView(this);
        chev.setImageDrawable(Icons.of(Icons.Kind.CHEVRON, on.sub));
        chev.setRotation(90);                               // opens downwards
        chev.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(on.dp(20), on.dp(20));
        cp.leftMargin = on.dp(4);
        cp.rightMargin = on.dp(10);
        row.addView(chev, cp);
        row.setContentDescription(android.text.TextUtils.concat(getString(R.string.word_of_day, level) + ": ", Ui.in(learning, said),
                ". " + getString(R.string.day_open_desc)));
        Ui.heading(row);
        row.setOnClickListener(v -> {
            store.setDailyOpen(cardKey);
            int at = content.indexOfChild(row);
            View full = wordOfDayCard(false);
            if (at < 0 || full == null) return;
            content.removeViewAt(at);
            content.addView(full, at);
            Feel.appear(full);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = on.dp(12);
        lp.topMargin = on.dp(4);
        row.setLayoutParams(lp);
        return row;
    }

    /**
     * Today's word in the language being learned, of the learner's level, on a card with a picture and in a strong
     * colour ({@link DayColors}: no other card looks like it, with a picture or without): the word
     * (a German noun with its article) with a speaker, its kind, and its meaning in the other two languages;
     * the star saves it. The day's word is kept, so it stays the same all day, also once saved from the card.
     * A picture of the word itself is looked for in the background (once a day, unless turned off in
     * Settings) and shown at the card's end; when there is none, the card has no picture (never one of
     * another word). A tap looks the word up.
     */
    private View wordOfDayCard(boolean compact) {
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
        String kind = WordOfDay.kind(l);
        // an article and plural only for a noun (manchmal is no compound of "Mal": the dictionary says adverb)
        Nouns.Info noun = learning == Lang.DE && kind.startsWith("noun") ? germanNoun(word, true) : null;
        // a picture only of a thing, an action or a quality, and a drawing of an adverb (manchmal: boxes, some
        // ticked); a pronoun's or a conjunction's photo is of its letters on a sign
        boolean picturable = WordOfDay.picturable(kind);
        String cardKey = day + "|" + learning.code + "|" + word;
        // the search widget shows the same word of the day (with its article and first translation)
        WidgetProvider.keepDayWord(this, day, learning, word, noun != null ? withArticle(noun, word).toString() : word,
                l == null ? "" : WidgetProvider.meaning(l, store.shownTranslations()));
        if (compact && !DayMemory.shown(store.dailyOpen(), cardKey)) return wordOfDayLine(word, learning, level, noun, cardKey);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        Ui on = ui.onStrong();                             // the colours for the card's own strong colour
        int[] colors = DayColors.of(ui.style, ui.dark);
        DayPicture scene = new DayPicture(colors[0], colors[1], on.dp(20));
        card.setBackground(on.ripple(scene, 20));
        // the photo is cut to the card's rounded corners (the background's outline, see DayPicture)
        card.setClipToOutline(true);
        card.setPadding(on.dp(18), on.dp(8), on.dp(6), on.dp(10));
        card.setMinimumHeight(on.dp(190));

        // Word of the day · B1                                    ☆
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView sun = new ImageView(this);
        sun.setImageDrawable(Icons.of(Icons.Kind.SUNRISE, DayColors.SUN));
        head.addView(sun, new LinearLayout.LayoutParams(on.dp(22), on.dp(22)));
        TextView h = on.line(15, on.sub, Ui.MEDIUM);
        h.setText(getString(R.string.word_of_day, level));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        hp.leftMargin = on.dp(8);
        head.addView(h, hp);
        if (l != null) {
            // the star keeps the example sentence shown on the card with the saved word
            ImageButton star = starButton(l, () -> keepDailyExample(learning, word, level), on);
            // 48dp to tap, the round drawn 40dp (and the star 20dp), in the card's colour: seen over a photo too
            star.setBackground(on.touchInset(on.rippleFull(on.roundFull((on.surface & 0x00FFFFFF) | 0xCC000000, 20), 20), 4, 4));
            int sp = on.dp(14);
            star.setPadding(sp, sp, sp, sp);
            head.addView(star, new LinearLayout.LayoutParams(on.dp(48), on.dp(48)));
        }
        card.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, on.dp(48)));
        scene.setTop(on.dp(56));                         // a drawing's tile under the header's star

        // the word takes the whole width; once a picture is shown it keeps to the card's start
        LinearLayout body = new LinearLayout(this);
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        body.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 64));
        View room = new View(this);
        body.addView(room, new LinearLayout.LayoutParams(0, 1, 0));

        WordRow wordRow = new WordRow(this);
        wordRow.setGravity(Gravity.CENTER_VERTICAL);
        CharSequence shownWord = noun != null ? withArticle(noun, word, on) : word;
        int len = word.length();
        TextView big = on.text(len <= 8 ? 32 : len <= 12 ? 28 : 22, on.text, Ui.MEDIUM);
        big.setTypeface(Ui.BOLD);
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
            ImageButton say = on.speakButton(noun != null ? spokenNoun(noun, word) : word, learning);
            android.graphics.drawable.LayerDrawable ic = new android.graphics.drawable.LayerDrawable(
                    new android.graphics.drawable.Drawable[]{Icons.of(Icons.Kind.SPEAK, on.accent)});
            ic.setLayerSize(0, on.dp(20), on.dp(20));
            say.setImageDrawable(ic);
            // 48dp to tap, the round drawn 40dp as before
            say.setBackground(on.touchInset(on.rippleFull(on.roundFull(on.accentSoft, 20), 20), 4, 4));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(on.dp(48), on.dp(48));
            sp.leftMargin = on.dp(6);
            wordRow.addView(say, sp);
        }
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = on.dp(4);
        text.addView(wordRow, wp);

        // noun · plural: die Berge (one quiet line; a long plural wraps, never cut)
        android.text.SpannableStringBuilder said = new android.text.SpannableStringBuilder(getString(R.string.word_of_day, level)).append(": ")
                .append(Ui.in(learning, noun != null ? spokenNoun(noun, word) : word));
        StringBuilder about = new StringBuilder(kind);
        if (!kind.isEmpty()) said.append(", ").append(kind);
        String plural = noun == null || noun.pluralOnly ? "" : noun.pluralsShown();
        if (!plural.isEmpty() && !plural.equals(word)) {
            if (about.length() > 0) about.append(" · ");
            about.append(getString(R.string.day_plural, plural));
            said.append(", ").append(getString(R.string.plural)).append(' ').append(Ui.in(learning, "die " + plural));
        }
        if (about.length() > 0) {
            TextView k = on.text(14, on.sub, Ui.REGULAR);
            k.setText(about);
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            kp.topMargin = on.dp(2);
            text.addView(k, kp);
        }

        // its meaning in the other languages, Persian last: hidden until "Show meaning" is tapped (a guess
        // first fixes the word better than reading it); once shown it stays shown all day
        boolean open = DayMemory.shown(store.dailyShown(), cardKey);
        dailyMeaningShown = open;
        LinearLayout meanings = new LinearLayout(this);
        meanings.setOrientation(LinearLayout.VERTICAL);
        android.text.SpannableStringBuilder saidMeaning = new android.text.SpannableStringBuilder();
        // (in the languages shown: Settings, Translations shown)
        java.util.Set<Lang> shownLangs = Shown.langs(l, store.shownTranslations());
        List<Lang> others = new java.util.ArrayList<>(java.util.Arrays.asList(learning == Lang.DE ? Lang.EN : Lang.DE, Lang.FA));
        others.retainAll(shownLangs);
        if (l != null) for (Lang t : others) {
            for (Lookup.Result r : l.results) {
                if (r.lang != t) continue;
                String m = r.summary(1);
                if (m.isEmpty()) continue;
                // English | cup, mug: the language's name, a bar and the meaning in the language's own colour
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int color = on.langColor(t);
                TextView name = on.line(13, color, Ui.MEDIUM);
                name.setText(t.label);
                float widest = 0;                          // the bars stand under each other, at any text size
                for (Lang o : others) widest = Math.max(widest, name.getPaint().measureText(o.label));
                row.addView(name, new LinearLayout.LayoutParams(Math.max(on.dp(56), (int) Math.ceil(widest) + on.dp(6)), ViewGroup.LayoutParams.WRAP_CONTENT));
                View bar = new View(this);
                bar.setBackground(on.round(color, 2));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(on.dp(3), ViewGroup.LayoutParams.MATCH_PARENT);
                bp.topMargin = bp.bottomMargin = on.dp(3);
                row.addView(bar, bp);
                TextView v = on.text(19, color, Ui.MEDIUM);
                v.setTypeface(Ui.BOLD);
                v.setText(m);
                v.setMaxLines(2);
                v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                if (t == Lang.FA) Ui.bidi(v);
                // as wide as the meaning: a short Persian one stays next to its label, not at the column's end
                LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vp.leftMargin = on.dp(12);
                row.addView(v, vp);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.topMargin = on.dp(meanings.getChildCount() == 0 ? 12 : 6);
                rp.rightMargin = on.dp(12);
                meanings.addView(row, rp);
                saidMeaning.append(". ").append(t.label).append(": ").append(Ui.in(t, m));
            }
        }
        if (open || meanings.getChildCount() == 0) {
            // no meaning to hide (no pill to show it): the example's translation is not hidden either
            dailyMeaningShown = true;
            said.append(saidMeaning);
        } else {
            meanings.setVisibility(View.GONE);
            TextView reveal = on.pill(getString(R.string.day_show_meaning), true);
            reveal.setAllCaps(false);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, on.dp(48));
            vp.topMargin = on.dp(8);
            text.addView(reveal, vp);
            reveal.setOnClickListener(v -> {
                store.setDailyShown(cardKey);
                dailyMeaningShown = true;
                reveal.setVisibility(View.GONE);
                meanings.setVisibility(View.VISIBLE);
                Feel.appear(meanings);
                dailySaid = android.text.TextUtils.concat(dailySaid, saidMeaning);
                showExampleMeaning();
                if (dailyCardView != null) dailyCardView.setContentDescription(dailySaid);
                meanings.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            });
        }
        card.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(meanings, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // under a thin line, over the card's whole width: a sentence with the word, from the app's own phrases,
        // conversations and stories (see dailyExample)
        LinearLayout under = new LinearLayout(this);
        under.setOrientation(LinearLayout.VERTICAL);
        under.setVisibility(View.GONE);
        View line = new View(this);
        line.setBackgroundColor(DayColors.LINE);
        under.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, on.dp(1)));
        LinearLayout example = new LinearLayout(this);
        example.setOrientation(LinearLayout.VERTICAL);
        under.addView(example, Page.full(on.dp(12), on.dp(6)));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = on.dp(16);
        ep.rightMargin = on.dp(12);
        card.addView(under, ep);
        View yesterday = yesterdayRow(learning, day, nb, now);
        if (yesterday != null) card.addView(yesterday, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // who the picture is by, once there is one
        TextView credit = on.line(10, on.sub, Ui.REGULAR);
        credit.setVisibility(View.GONE);
        // on a small backing of the card's colour, so it stays readable over any photo
        credit.setBackground(on.round((on.surface & 0x00FFFFFF) | 0xE6000000, 8));
        credit.setPadding(on.dp(6), on.dp(1), on.dp(6), on.dp(1));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.END;
        cp.topMargin = on.dp(4);
        cp.rightMargin = on.dp(6);
        card.addView(credit, cp);

        card.setContentDescription(said);
        Ui.heading(card);
        card.setOnClickListener(v -> openWord(word, learning, l == null ? null : Notebook.summary(l)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = on.dp(12);
        lp.topMargin = on.dp(4);
        card.setLayoutParams(lp);
        dailyKey = cardKey;
        dailyCard = true;
        dailyScene = scene;
        dailyUi = on;
        dailyCredit = credit;
        dailyRoom = room;
        dailyExampleBox = example;
        dailyExampleShown = null;
        // the word in the sentence has a line of its article's colour under it
        dailyMark = noun == null || noun.pluralOnly ? on.sub : DayColors.article(noun.articles().split(" / ")[0].trim());
        // a photo ends where a text over the card's whole width begins
        card.addOnLayoutChangeListener((v, x0, y0, x1, y1, a0, b0, a1, b1) ->
                scene.setEnd(pictureEnd(x1 - x0, meanings, under, yesterday)));
        dailyCardView = card;
        dailySaid = said;
        if (l != null && picturable && store.dailyPictures()) dailyPicture(l, word, day);
        // its other forms count too (ging, gegangen; die Berge; goes, went)
        List<String> forms = new ArrayList<>();
        forms.add(word);
        if (!plural.isEmpty() && !plural.equals(word)) forms.add(plural);
        if (learning == Lang.EN && kind.startsWith("noun")) forms.add(WordOfDay.englishPlural(word));
        dailyExample(forms, kind.startsWith("verb"), learning, level);
        return card;
    }

    /** The strong colour of the day's word behind its one line. */
    private android.graphics.drawable.Drawable dayGround(Ui on, float radiusDp) {
        android.graphics.drawable.GradientDrawable g = on.round(on.surface, radiusDp);
        g.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TL_BR);
        g.setColors(DayColors.of(ui.style, ui.dark));
        return g;
    }

    /**
     * Where the day's picture has to be gone (px from the card's top): at the first meaning too long for the text
     * column beside it, else at the example or yesterday's word; 0 when nothing stands under the word.
     */
    private static float pictureEnd(int width, ViewGroup meanings, View... below) {
        if (meanings.getVisibility() == View.VISIBLE) for (int i = 0; i < meanings.getChildCount(); i++) {
            ViewGroup row = (ViewGroup) meanings.getChildAt(i);
            View v = row.getChildAt(row.getChildCount() - 1);
            if (meanings.getLeft() + row.getLeft() + v.getRight() > width * DayPicture.TEXT_TO) return meanings.getTop() + row.getTop();
        }
        for (View v : below) if (v != null && v.getVisibility() == View.VISIBLE) return v.getTop();
        return 0;
    }

    /** Whether the home page shows a word of the day, drawn with a speaker (as {@link Speech#canSpeak} said then). */
    private boolean dailyCard, dailySpeaker;
    /** The card on screen now ("day|lang|word"), its background, credit line and the room kept for a picture. */
    private String dailyKey = "";
    private DayPicture dailyScene;
    /** The colours for what stands on the card ({@link Ui#onStrong}). */
    private Ui dailyUi;
    private TextView dailyCredit;
    private View dailyRoom;
    /** The card's example box, the colour of the line under its word, the card and what it reads aloud. */
    private LinearLayout dailyExampleBox;
    private int dailyMark;
    /** Whether today's meaning is shown (else hidden behind "Show meaning"); the example shown on the card. */
    private boolean dailyMeaningShown = true;
    private Stories.Line dailyExampleShown;
    private View dailyCardView;
    private CharSequence dailySaid = "";
    /**
     * The day's example: for which "lang|level|word" it was found (for the whole app run; null line: none
     * fits), which is being looked for now, and the screen to show it on. Main thread only.
     */
    private static String dailyExampleFor = "", dailyExampleLoading = "", dailyExampleWanted = "";
    private static java.lang.ref.WeakReference<MainActivity> dailyHostOfExample = new java.lang.ref.WeakReference<>(null);
    private static Stories.Line dailyExampleLine;
    /** The forms the example was looked for with (its word is shown in bold). Main thread only, as the two above. */
    private static List<String> dailyExampleForms = new ArrayList<>();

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
        String[] today = WordOfDay.picture(store.dailyPicture(), day, l.source, word);
        if (today == null && !WordPicture.ready()) {
            // the pictures kept from earlier app runs are read first (a moment): a word seen before is not looked for again
            WordPicture.whenReady(() -> {
                if (!isDestroyed() && key.equals(dailyKey)) dailyPicture(l, word, day);
            });
            return;
        }
        // none kept for today: the one kept for this word (a review card's, an earlier day's), if any
        String[] kept = today != null ? today : WordPicture.remembered(l.source, word);
        if (kept != null && WordOfDay.NONE.equals(kept[0])) return;
        if (kept != null) {
            android.graphics.Bitmap b = Net.cachedBitmap(kept[0]);
            if (b != null) {
                showDailyPicture(b, kept[0], kept[1]);
                return;
            }
        }
        if (key.equals(dailyLoading)) return;
        // no internet a moment ago: not tried again each time the home page is shown
        if (key.equals(dailyFailed) && android.os.SystemClock.elapsedRealtime() - dailyFailedAt < 10 * 60_000L) return;
        dailyLoading = key;
        Store prefs = store;
        int memoryGen = WordPicture.generation();
        // not on the meaning page's picture threads: the word looked up first never waits behind this one
        // every source answered and none had a picture: not asked again today; else (a source did not answer)
        // asked again later, a few times (see WordPicture)
        Net.run(() -> {
            if (kept != null) {
                Object[] r = WordPicture.download(kept[0], kept[1]);
                // today's: as it is; the word's kept address gives no picture any more: looked for again
                if (today != null || !WordOfDay.NONE.equals(r[1])) return r;
            }
            return WordPicture.find(l);
        }, (r, err) -> {
            if (key.equals(dailyLoading)) dailyLoading = "";
            // the picture did not download this time (a refusal, not a picture): not kept as today's "none",
            // and not asked again for a while (as with no internet)
            if (r != null && WordPicture.brief(r)) {
                if (today == null) WordPicture.remember(l.source, word, r, memoryGen);   // for this app run only
                dailyFailed = key;
                dailyFailedAt = android.os.SystemClock.elapsedRealtime();
                return;
            }
            boolean partly = r != null && r[1] == null;    // answered, but a source did not
            boolean sure = !partly;
            if (r == null || partly) {                     // no internet, or a source did not answer
                dailyTries = key.equals(dailyFailed) ? dailyTries + 1 : 1;
                dailyFailed = key;
                dailyFailedAt = android.os.SystemClock.elapsedRealtime();
                // asked three times with a source that keeps failing: no picture today
                if (!partly || dailyTries < 3 || !prefs.dailyPictures()) return;
                r = new Object[]{null, WordOfDay.NONE, ""};
            }
            String url = (String) r[1];
            // what a search found is kept for the word too (a review card or a later day then needs no search);
            // a picture that did not download: for this app run only (see WordPicture.brief)
            if (sure && today == null && (kept == null || !url.equals(kept[0]))) {
                WordPicture.remember(l.source, word, r, memoryGen);
            }
            MainActivity host = dailyHost.get();
            // kept for today (the preferences need no screen), unless the card shows another word by now
            boolean current = (host == null || key.equals(host.dailyKey)) && prefs.dailyPictures();
            if (current) {
                String record = WordOfDay.pictureRecord(day, l.source, word, url, (String) r[2]);
                // an address that cannot be kept: none for today, so the search is not made again and again
                prefs.setDailyPicture(!record.isEmpty() ? record : WordOfDay.pictureRecord(day, l.source, word, WordOfDay.NONE, ""));
            }
            if (r[0] == null || host == null || host.isDestroyed() || !current) return;
            host.showDailyPicture((android.graphics.Bitmap) r[0], url, (String) r[2]);
        });
    }

    /**
     * An example sentence for the day's word (or one of its {@code forms}, the word first), found in the app's
     * own sentences (offline) in the background once per app run, and shown on the card.
     */
    private void dailyExample(List<String> forms, boolean verb, Lang learning, String level) {
        String word = forms.get(0);
        String key = learning.code + "|" + level + "|" + word;
        dailyHostOfExample = new java.lang.ref.WeakReference<>(this);
        dailyExampleWanted = key;
        if (key.equals(dailyExampleFor)) {
            showDailyExample(dailyExampleLine, dailyExampleForms, learning);
            return;
        }
        // looked for already (the home page shown again, a turned screen): its answer comes to the card shown then
        if (key.equals(dailyExampleLoading)) return;
        dailyExampleLoading = key;
        String cardKey = dailyKey;
        Content.load(this, () -> {
            Net.run(() -> {
                try {
                    // the phrases, the conversations, the stories (a harder story only when none is): see DayExample
                    SentenceFinder.Found f = DayExample.search(learning, level, forms, verb);
                    return new Object[]{f.line, new ArrayList<>(f.forms)};
                } catch (OutOfMemoryError | StackOverflowError e) {
                    return null;                              // given up: looked for again next time
                }
            }, (r, err) -> {
                if (key.equals(dailyExampleLoading)) dailyExampleLoading = "";
                if (r == null) return;                        // the search failed: looked for again next time
                // a search for another card (the level changed meanwhile): the one asked for last counts
                if (!key.equals(dailyExampleWanted)) return;
                dailyExampleFor = key;
                dailyExampleLine = (Stories.Line) r[0];
                @SuppressWarnings("unchecked") List<String> all = (List<String>) r[1];
                dailyExampleForms = all;
                // the screen shown now (this one, or the one it was turned into), if it still shows this word
                MainActivity host = dailyHostOfExample.get();
                if (host == null || host.isFinishing() || host.isDestroyed() || !cardKey.equals(host.dailyKey)) return;
                host.showDailyExample(dailyExampleLine, all, learning);
            });
        });
    }

    /** The example on the card (the word in bold, its meaning below), unless there is none. */
    private void showDailyExample(Stories.Line e, List<String> forms, Lang learning) {
        if (dailyExampleBox == null || e == null) return;
        String meaning = DayExample.fill(dailyUi, dailyExampleBox, e, forms, learning, store.explainLang(), false, dailyMark);
        ((View) dailyExampleBox.getParent()).setVisibility(View.VISIBLE);
        dailyExampleShown = e;
        // the sentence's meaning would give the word's away: shown with it
        if (!dailyMeaningShown) for (int i = 1; i < dailyExampleBox.getChildCount(); i++) dailyExampleBox.getChildAt(i).setVisibility(View.GONE);
        if (dailyCardView != null) dailyCardView.setContentDescription(android.text.TextUtils.concat(dailySaid, ". ", Ui.in(learning, e.text),
                meaning.isEmpty() || !dailyMeaningShown ? "" : ". ", dailyMeaningShown ? Ui.in(Profile.translationLang(store, learning), meaning) : ""));
    }

    /** The example's meaning, once the word's meaning is shown. */
    private void showExampleMeaning() {
        if (dailyExampleBox == null) return;
        for (int i = 1; i < dailyExampleBox.getChildCount(); i++) dailyExampleBox.getChildAt(i).setVisibility(View.VISIBLE);
        if (dailyExampleShown != null) {
            Lang to = Profile.translationLang(store, store.learning());
            String m = dailyExampleShown.meaning(to);
            dailySaid = android.text.TextUtils.concat(dailySaid, ". ", Ui.in(store.learning(), dailyExampleShown.text), m.isEmpty() ? "" : ". ", Ui.in(to, m));
        }
    }

    /**
     * Saved from the day card's star: the example sentence shown on the card goes with the word (as a
     * sentence found while reading does), unless the word has one already.
     */
    private void keepDailyExample(Lang learning, String word, String level) {
        Stories.Line e = dailyExampleLine;
        if (e == null || !(learning.code + "|" + level + "|" + word).equals(dailyExampleFor)) return;
        Notebook nb = Store.notebook(this);
        Notebook.Card c = nb.get(learning, word);
        if (c == null || !c.example.isEmpty()) return;
        nb.setExample(c, e.text, e.meaning(Profile.translationLang(store, learning)));     // as the card shows it
    }

    /**
     * "Yesterday: Haus – remember it?" at the foot of the day card: tap to see it with its meaning, and "Add to
     * review" saves it (one tap) when it is not saved yet. Null when there was no word yesterday (or it is unknown).
     */
    private View yesterdayRow(Lang learning, long day, Notebook nb, long now) {
        String w = DayMemory.yesterday(store.dailyPrevious(), day, learning);
        if (w == null) return null;
        String word = learning == Lang.DE ? Lexicon.germanCase(w) : w;
        Dict dict = Lexicon.dict(learning);
        Lookup l = dict == null ? null : dict.lookup(word, now);
        if (l == null) return null;
        Nouns.Info noun = learning == Lang.DE && WordOfDay.kind(l).startsWith("noun") ? germanNoun(word, true) : null;
        Ui on = ui.onStrong();                             // white on the card's own strong colour
        CharSequence shown = noun != null ? withArticle(noun, word, on) : word;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, on.dp(4), on.dp(8), 0);
        TextView t = on.text(13, on.sub, Ui.REGULAR);
        t.setText(yesterdayText(R.string.day_yesterday, shown, null));
        t.setMinHeight(on.dp(48));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setContentDescription(voiced(getString(R.string.day_yesterday_reveal, word), learning, word));
        String meaning = WordQuiz.shown(Shown.meaning(Notebook.summary(l), learning, store.shownTranslations()));
        boolean[] open = {false};
        t.setOnClickListener(v -> {
            if (open[0]) {
                openWord(word, learning, Notebook.summary(l));
                return;
            }
            open[0] = true;
            t.setText(yesterdayText(0, shown, meaning));
            t.setContentDescription(android.text.TextUtils.concat(Ui.in(learning, word), " = ", Text.persian(meaning) ? Ui.in(Lang.FA, meaning) : meaning));
            Feel.tick(v);
        });
        Ui.bidi(t);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (!nb.isSaved(learning, word)) {
            TextView add = on.pill(getString(R.string.day_add_review), false);
            add.setAllCaps(false);
            add.setOnClickListener(v -> {
                if (nb.isSaved(learning, word)) return;
                nb.save(learning, word, Notebook.summary(l), "", System.currentTimeMillis());
                Toast.makeText(this, R.string.day_added_review, Toast.LENGTH_SHORT).show();
                WidgetProvider.updateAll(this);
                Feel.pop(v);
                v.setVisibility(View.GONE);
            });
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, on.dp(48));
            ap.leftMargin = on.dp(8);
            row.addView(add, ap);
        }
        return row;
    }

    /** "Yesterday: das Haus – remember it?", or once opened "das Haus = house" (the word in its colours). */
    private CharSequence yesterdayText(int res, CharSequence word, String meaning) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        if (meaning == null) {
            String full = getString(res, "\u0000");
            int at = full.indexOf('\u0000');
            b.append(full, 0, at).append(word).append(full.substring(at + 1));
        } else {
            b.append(word).append(" = ").append(meaning);
        }
        return b;
    }

    /** The picture on the card, the text kept to the card's start beside it, and who it is by. */
    private void showDailyPicture(android.graphics.Bitmap b, String url, String source) {
        if (dailyScene == null || dailyCredit == null) return;
        dailyScene.setPicture(b, Pictograms.SOURCE.equals(source));
        if (dailyRoom != null) {
            LinearLayout.LayoutParams rp = (LinearLayout.LayoutParams) dailyRoom.getLayoutParams();
            rp.weight = 36;
            dailyRoom.setLayoutParams(rp);
        }
        MeaningView.showCredit(dailyCredit, url, source);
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

    /**
     * "Showing results for Haus" above the answer when the typed word was changed (hous → Haus), with "Search
     * instead for hous" to look up what was typed. Without internet the word may only be the built-in
     * dictionary's closest one: said so.
     */
    private View correctedRow(Lookup l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(ui.round(ui.accentSoft, 18));
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(6));
        boolean guess = flow.isOfflineGuess(l);
        TextView label = ui.line(13, ui.sub, Ui.MEDIUM);
        int why = flow.guessReason();
        String typed = Text.clean(input.getText().toString());
        if (guess && flow.guessIsBase() && !typed.isEmpty()) {
            // habe → haben: "“habe” is a form of:", not a typo's closest word
            label.setText(getString(why == LookupRun.GUESS_OFFLINE ? R.string.offline_form
                    : why == LookupRun.GUESS_NOTHING ? R.string.service_nothing_form : R.string.service_form, typed));
            Ui.bidi(label);
        } else label.setText(!guess ? R.string.showing_results_for : why == LookupRun.GUESS_OFFLINE ? R.string.offline_closest
                : why == LookupRun.GUESS_NOTHING ? R.string.service_nothing_closest : R.string.service_closest);
        label.setSingleLine(false);
        row.addView(label);
        TextView word = ui.text(18, ui.accent, Ui.MEDIUM);
        word.setText(Text.clean(l.query));
        Ui.bidi(word);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = ui.dp(2);
        row.addView(word, wp);
        if (!typed.isEmpty() && !Text.key(typed).equals(Text.key(l.query))) {
            TextView instead = ui.line(14, ui.accent, Ui.MEDIUM);
            instead.setText(getString(R.string.search_instead, typed));
            Ui.bidi(instead);
            instead.setGravity(Gravity.CENTER_VERTICAL);
            instead.setMinHeight(ui.dp(48));
            instead.setBackground(ui.ripple(null, 12));
            instead.setOnClickListener(v -> {
                Feel.tick(instead);
                hideKeyboard();
                flow.lookupExact();
            });
            row.addView(instead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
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
        return articleColor(article, ui.dark);
    }

    /** An article's colour (der blue, die red, das green), as shown everywhere in the app (Review too). */
    static int articleColor(String article, boolean dark) {
        return GenderTip.color(article, dark);
    }

    /** The plural "die" is not feminine: shown in a neutral colour. */
    private CharSequence pluralArticle() {
        return pluralArticle(ui);
    }

    private static CharSequence pluralArticle(Ui ui) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder("die");
        b.setSpan(new android.text.style.ForegroundColorSpan(ui.sub), 0, 3, 0);
        b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, 3, 0);
        return b;
    }

    /** "der", "die" or "das" in its colour (blue / red / green, as in most German textbooks). */
    private CharSequence coloredArticles(String articles) {
        return coloredArticles(articles, ui);
    }

    /** On the word of the day's strong colour in lighter shades. */
    private static CharSequence coloredArticles(String articles, Ui ui) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        String[] parts = articles.split(" / ");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) b.append(" / ");
            int st = b.length();
            b.append(parts[i]);
            b.setSpan(new android.text.style.ForegroundColorSpan(ui.strong ? DayColors.article(parts[i])
                    : articleColor(parts[i], ui.dark)), st, b.length(), 0);
            b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, b.length(), 0);
        }
        return b;
    }

    /** "das Haus"; for a plural form ("Häuser") the plural article "die". */
    private CharSequence withArticle(Nouns.Info n, String shownWord) {
        return withArticle(n, shownWord, ui);
    }

    static CharSequence withArticle(Nouns.Info n, String shownWord, Ui ui) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        b.append(n.plural(shownWord) ? pluralArticle(ui) : coloredArticles(n.articles(), ui));
        String said = n.afterArticle(shownWord);
        b.append(' ').append(said);
        // der Angestellte, but ein Angestellter
        if (!said.equals(shownWord)) b.append(" (ein ").append(shownWord).append(')');
        return b;
    }

    /** What a speaker says for a German noun: "das Haus" (the first article), "die Häuser" for a plural. */
    private static String spokenNoun(Nouns.Info n, String shownWord) {
        boolean plural = !n.noun.equalsIgnoreCase(shownWord) && n.isPlural(shownWord);
        String article = plural ? "die" : n.articles().split(" / ")[0].trim();
        return article.isEmpty() ? shownWord : article + " " + n.afterArticle(shownWord);
    }

    /** {@code v} with a speaker for {@code text} at its end, when there is a voice for the language. */
    private View withSay(View v, String text, Lang l) {
        return speakable.contains(l) ? ui.withSpeaker(v, text, l) : v;
    }

    /** Small line under a German noun: its plural (or its singular, when the plural is shown). */
    private View otherNumber(Nouns.Info n, String shownWord) {
        boolean plural = !n.noun.equalsIgnoreCase(shownWord) && n.isPlural(shownWord);
        String other = plural ? n.noun : n.pluralsShown();
        if (other.isEmpty() || other.equals(shownWord)) return null;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = ui.line(13, ui.sub, Ui.REGULAR);
        label.setText(plural ? R.string.singular : R.string.plural);
        row.addView(label);
        // the whole plural: a long one ("die Verantwortungen", with a large text) takes a second line
        TextView v = ui.text(15, ui.text, Ui.MEDIUM);
        v.setTextLocale(Locale.GERMAN);
        v.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_FULL);
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        b.append(plural && !n.pluralOnly ? coloredArticles(n.articles()) : pluralArticle()).append(' ').append(other);
        v.setText(b);
        v.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.leftMargin = ui.dp(8);
        row.addView(v, lp);
        if (speakable.contains(Lang.DE)) {
            row.addView(ui.speakButton(v.getText().toString(), Lang.DE), ui.speakParams());
        }
        row.setPadding(0, ui.dp(4), 0, 0);
        return row;
    }

    /** Noun meanings with their articles: "das Haus, das Heim, die Wohnung". */
    private CharSequence nounsWithArticles(Lookup l, List<String> terms, String sep) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) b.append(sep);
            String t = terms.get(i);
            Nouns.Info n = ShownNoun.of(l, t, Lexicon.nouns());
            if (n != null) b.append(withArticle(n, Text.clean(t)));
            else b.append(t);
        }
        return b;
    }

    /**
     * For a German noun that was typed: "das Haus · Pl. die Häuser" on one line under the language line, with a
     * speaker for both, and the parts of a compound the dictionary does not have as a whole.
     */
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
        if (!nounMeaning || ShownNoun.country(l)) return null;
        // a meaning chosen that says the article (Band as جلد): that one
        Nouns.Info n = ShownNoun.chosen(l, germanNoun(q, true));
        if (n == null) return null;
        String shown = Character.toUpperCase(q.charAt(0)) + q.substring(1);
        boolean plural = !n.noun.equalsIgnoreCase(shown) && n.isPlural(shown);
        String other = plural ? n.noun : n.pluralsShown();
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(withArticle(n, shown));
        String said = spokenNoun(n, shown);
        if (!other.isEmpty() && !other.equals(shown)) {
            b.append("  ·  ");
            int st = b.length();
            b.append(getString(plural ? R.string.singular_short : R.string.plural_short)).append(' ');
            b.setSpan(new android.text.style.ForegroundColorSpan(ui.sub), st, b.length(), 0);
            b.setSpan(new android.text.style.RelativeSizeSpan(0.8f), st, b.length(), 0);
            b.append(plural && !n.pluralOnly ? coloredArticles(n.articles()) : pluralArticle()).append(' ').append(other);
            said += ", " + (plural && !n.pluralOnly ? n.articles().split(" / ")[0].trim() : "die") + " " + other;
        }
        LinearLayout box = column();
        box.setPadding(ui.dp(6), 0, 0, ui.dp(8));
        TextView word = ui.text(20, ui.text, Ui.REGULAR);
        word.setText(b);
        word.setTextIsSelectable(true);
        word.setContentDescription(voiced(getString(R.string.german_noun_desc, n.articles(), n.noun)
                + (other.isEmpty() || other.equals(shown) ? "" : ". " + getString(plural ? R.string.singular : R.string.plural) + ": " + other),
                Lang.DE, n.articles() + " " + n.noun, Lang.DE, other));
        box.addView(withSay(word, said, Lang.DE));
        View parts = partsView(shown);
        if (parts != null) box.addView(parts);
        return box;
    }

    /**
     * A German verb's main forms on one line: "sieht fern · sah fern · hat ferngesehen" (er/sie/es now, in the
     * past, and the perfect), the three a learner needs. For the typed verb ({@code r} null) under the language
     * line; in the German card ({@code r}) when the translation is that verb.
     */
    private View verbFormsRow(Lookup l, Lookup.Result r) {
        if (Resolver.NUMBER.equals(l.service)) return null;
        String verb = Verbs.of(l).get(Lang.DE);
        if (verb == null) return null;
        if (r != null && !Text.clean(r.text).equalsIgnoreCase(verb)) return null;
        String forms = GermanVerbs.principalParts(verb);
        if (forms == null) return null;
        TextView t = ui.text(r == null ? 17 : 15, r == null ? ui.text : ui.sub, Ui.REGULAR);
        t.setText(forms);
        t.setTextIsSelectable(true);
        t.setContentDescription(voiced(getString(R.string.verb_forms_desc, forms.replace(" · ", ", ")), Lang.DE, forms.replace(" · ", ", ")));
        View v = withSay(t, forms.replace(" · ", ", "), Lang.DE);
        if (r == null) v.setPadding(ui.dp(6), 0, 0, ui.dp(8));
        else v.setPadding(0, ui.dp(2), 0, 0);
        return v;
    }

    /**
     * The parts of a German compound the dictionary does not have as a whole, each with its translation;
     * tap a part to look it up. "Female form of …" for a -in word.
     */
    private View partsView(String word) {
        Resolver res = Lexicon.resolver();
        Compounds.Split s = res.compounds == null ? null : res.compounds.split(word);
        if (s == null || s.corrected) return null;             // (another word than the one typed)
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
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setMinimumHeight(ui.dp(48));
            TextView t = ui.line(15, ui.text, Ui.MEDIUM);
            t.setText(p.base);
            chip.addView(t);
            String meaning = res.compounds.meaning(p.base, store.shownTranslations());
            if (!meaning.isEmpty()) {
                TextView m = ui.line(12, ui.sub, Ui.REGULAR);
                m.setText(meaning);
                chip.addView(m);
            }
            chip.setContentDescription(voiced(getString(R.string.word_part_desc, p.base, meaning), Lang.DE, p.base));
            chip.setOnClickListener(v -> openWord(p.base, Lang.DE, meaning));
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
        View box = SenseChips.row(this, ui, l, store.shownTranslations(), false, (o, chip) -> chooseSense(l, o, chip));
        if (box != null) box.setPadding(0, 0, 0, ui.dp(12));
        return box;
    }

    private void chooseSense(Lookup l, Senses.Option o, View chip) {
        flow.meantNot();
        // the dictionaries have the meaning's word in both languages (Bank as نیمکت: bench): shown without the service
        if (!o.known.isEmpty()) {
            Feel.tick(chip);
            flow.saveNow();
            flow.newGeneration();
            busy.setVisibility(View.INVISIBLE);     // (an answer still on its way does not come any more)
            showSense(l, o, new java.util.EnumMap<>(o.known));
            return;
        }
        if (!flow.online()) {
            Toast.makeText(this, R.string.error_offline, Toast.LENGTH_SHORT).show();
            return;
        }
        Feel.tick(chip);
        busy.setVisibility(View.VISIBLE);
        flow.saveNow();         // the lookup itself first: saved later, it would take the chosen meaning's place
        int gen = flow.newGeneration();
        String q = Senses.query(o);
        java.util.function.BooleanSupplier wanted = () -> gen == flow.generation();
        Net.run(() -> engine.translate(q, o.lang, store.service(), System.currentTimeMillis(), wanted), (res, err) -> {
            if (gen != flow.generation() || isFinishing() || isDestroyed()) return;
            busy.setVisibility(View.INVISIBLE);
            if (res == null) {
                // the connection lost on the way (or a sign-in page): said as such, as a lookup does
                Toast.makeText(this, flow.noInternet(err) ? R.string.error_offline : R.string.error_service, Toast.LENGTH_SHORT).show();
                return;
            }
            java.util.Map<Lang, String> by = new java.util.EnumMap<>(Lang.class);
            for (Lookup.Result r : res.results) by.put(r.lang, r.text);
            showSense(l, o, by);
        });
    }

    /** Shows the lookup with the chosen meaning ({@code by}: its words per language) and keeps it so. */
    private void showSense(Lookup l, Senses.Option o, java.util.Map<Lang, String> by) {
        Lookup chosen = Senses.choose(l, o, by, Senses.sense(l, o, by));
        flow.keepChosen(chosen);
        if (store.saveHistory()) history.add(chosen);       // not kept when recent words are turned off
        // a saved word is asked with the meaning chosen now; one whose meaning the learner wrote stays as it is
        Notebook nb = Store.notebook(this);
        if (nb.choose(l.source, l.query, Notebook.summary(l), Notebook.summary(chosen)))
            Toast.makeText(this, R.string.saved_meaning_changed, Toast.LENGTH_SHORT).show();
        WidgetProvider.updateAll(this);
        showLookup(chosen, false, shownCorrected);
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
                flow.saveNow();
                TopicSheet.show(this, ui, h.topic, h.word, lang, this::openWord);
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (n > 1) lp.topMargin = ui.dp(6);
            row.addView(p, lp);
        }
        return row;
    }

    /** Words shown of one kind's meanings before "N more" (four are shown, rather than three and "1 more"). */
    private static final int TERMS_SHOWN = 3;

    private View card(Lookup l, Lookup.Result r) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(ui.langCard(r.lang, 18));
        c.setPadding(ui.dp(18), ui.dp(6), ui.dp(6), ui.dp(18));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView tag = ui.line(12, ui.langColor(r.lang), Ui.MEDIUM);
        tag.setText(r.lang.label.toUpperCase(Locale.ROOT));
        Ui.heading(tag);
        tag.setLetterSpacing(0.08f);
        head.addView(tag, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final String word = shownText(l, r);
        Nouns.Info noun = r.lang == Lang.DE ? ShownNoun.of(l, word, Lexicon.nouns()) : null;
        View say = speaker(noun != null ? spokenNoun(noun, word) : word, r.lang, flow::saveNow);
        if (say != null) head.addView(say, ui.speakParams());
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, getString(R.string.copy_lang, r.lang.label));
        // "das Haus"; the word alone where it has two articles
        final String text = noun == null || noun.named(word).contains(" / ") ? word : noun.named(word);
        copy.setOnClickListener(v -> copy(text));
        head.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        head.addView(shareButton(r.lang, () -> text), new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        c.addView(head);

        TextView main = ui.text(word.length() > 60 ? 18 : 24, ui.text, Ui.REGULAR);
        main.setText(Ui.in(r.lang, noun != null ? withArticle(noun, word) : word));
        main.setTextIsSelectable(true);
        main.setLineSpacing(0, 1.2f);
        Ui.bidi(main);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.rightMargin = ui.dp(12);
        c.addView(main, mp);
        if (noun != null) {
            View other = otherNumber(noun, word);
            if (other != null) c.addView(other);
        } else if (r.lang == Lang.DE && l.source != Lang.DE) {
            // the German verb's main forms (see → sehen: sieht · sah · hat gesehen)
            View forms = verbFormsRow(l, r);
            if (forms != null) c.addView(forms);
        }

        Senses.Split words = Senses.split(l, r, l.sense.isEmpty() ? java.util.Collections.emptyList() : Lexicon.senses(l));
        addSenses(c, l, r, words.own);
        if (!says(words.others, r.text)) {
            // the words of the meanings not chosen (door for در: in, at, to) are a tap away, not mixed with its own
            String part = r.lang + ":others";
            if (opened.contains(part)) addSenses(c, l, r, words.others);
            else {
                TextView all = ui.line(13, ui.accent, Ui.MEDIUM);
                all.setText(R.string.other_meanings);
                all.setGravity(Gravity.CENTER_VERTICAL);
                all.setMinHeight(ui.dp(48));
                all.setPadding(0, 0, ui.dp(12), 0);
                all.setBackground(ui.ripple(null, 10));
                all.setContentDescription(getString(R.string.other_meanings_desc, r.lang.label));
                all.setOnClickListener(v -> {
                    opened.add(part);
                    int at = c.indexOfChild(all);
                    c.removeView(all);
                    addSenses(c, l, r, words.others);
                    // the link is gone: TalkBack goes on with what it opened
                    View first = c.getChildAt(at);
                    if (first != null) first.post(() -> first.performAccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null));
                });
                c.addView(all, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }

        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.bottomMargin = ui.dp(12);
        c.setLayoutParams(cp);
        return c;
    }

    /** Whether {@code senses} have no word but {@code main}, which the card shows already. */
    private static boolean says(List<Lookup.Sense> senses, String main) {
        for (Lookup.Sense s : senses) for (String t : s.terms) if (!Text.clean(t).equalsIgnoreCase(Text.clean(main))) return false;
        return true;
    }

    /** The other words of a translation by their kind, under it in its card. */
    private void addSenses(LinearLayout c, Lookup l, Lookup.Result r, List<Lookup.Sense> senses) {
        String sep = r.lang == Lang.FA ? "\u060C " : ", ";
        for (Lookup.Sense s0 : senses) {
            // the main word is already shown big above: not again as its own line or at the start of a list
            List<String> rest = new ArrayList<>();
            for (String t : s0.terms) if (!Text.clean(t).equalsIgnoreCase(Text.clean(r.text))) rest.add(t);
            if (rest.isEmpty()) continue;
            Lookup.Sense s = new Lookup.Sense(s0.pos == null ? "" : s0.pos, rest);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(10);
            lp.rightMargin = ui.dp(12);
            if (!s.pos.isEmpty()) {
                TextView pos = ui.line(12, ui.sub, Ui.MEDIUM);
                pos.setText(s.pos.substring(0, 1).toUpperCase(Locale.ROOT) + s.pos.substring(1));
                c.addView(pos, lp);
                lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = ui.dp(2);
                lp.rightMargin = ui.dp(12);
            }
            // the three most common first; the rest a tap away (a long list hides the answer on a phone)
            boolean germanNouns = r.lang == Lang.DE && s.pos.toLowerCase(Locale.ROOT).startsWith("noun");
            List<String> few = s.terms.size() > TERMS_SHOWN + 1 ? s.terms.subList(0, TERMS_SHOWN) : s.terms;
            TextView terms = ui.text(16, ui.text, Ui.REGULAR);
            terms.setText(Ui.in(r.lang, germanNouns ? nounsWithArticles(l, few, sep) : String.join(sep, few)));
            terms.setTextIsSelectable(true);
            terms.setLineSpacing(0, 1.25f);
            Ui.bidi(terms);
            View line = withSay(terms, terms.getText().toString(), r.lang);
            if (line != terms) lp.rightMargin = 0;
            c.addView(line, lp);
            if (few.size() < s.terms.size()) {
                int more = s.terms.size() - few.size();
                TextView all = ui.line(13, ui.accent, Ui.MEDIUM);
                all.setText(getResources().getQuantityString(R.plurals.more_terms, more, more));
                all.setGravity(Gravity.CENTER_VERTICAL);
                all.setMinHeight(ui.dp(48));
                all.setPadding(0, 0, ui.dp(12), 0);
                all.setBackground(ui.ripple(null, 10));
                final int at = c.indexOfChild(line);
                LinearLayout.LayoutParams linePars = lp;
                String part = r.lang + ":" + s.pos + ":" + s.terms.get(0);
                Runnable open = () -> {
                    opened.add(part);
                    terms.setText(Ui.in(r.lang, germanNouns ? nounsWithArticles(l, s.terms, sep) : String.join(sep, s.terms)));
                    all.setVisibility(View.GONE);
                    // the speaker reads the whole list now: the line is made again with it
                    if (line != terms) {
                        ((ViewGroup) line).removeView(terms);
                        c.removeView(line);
                        c.addView(withSay(terms, terms.getText().toString(), r.lang), at, linePars);
                    }
                };
                all.setOnClickListener(v -> {
                    open.run();
                    // the link is gone: TalkBack goes on with the whole list
                    terms.post(() -> terms.performAccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null));
                });
                c.addView(all, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (opened.contains(part)) open.run();
            }
        }
    }

    /** Under the message that a word could not be translated: the way to translation on the phone, which would have done it. */
    private void offerOffline() {
        LinearLayout box = (LinearLayout) content.getChildAt(0);
        TextView b = ui.pill(getString(R.string.offline_set_up), false);
        b.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_OFFLINE, true))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(8);
        box.addView(b, lp);
    }

    /** {@code button}: what a tap does about it, 0 for none. */
    private void showMessage(String title, String hint, int button, View.OnClickListener tap) {
        if (shown != null) hush();
        leaveHome();
        shown = null;
        opened.clear();
        content.removeAllViews();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 18));
        box.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(title);
        Ui.heading(t);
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
        if (button != 0) {
            TextView b = ui.pill(getString(button), true);
            b.setOnClickListener(tap);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(14);
            box.addView(b, lp);
        }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = ui.dp(8);
        content.addView(box, bp);
        setQuick(title);
    }

    /** The word on screen goes: what is said, played or recorded of it ends too. */
    private void hush() {
        Speech.stop();
        voice.release();
    }

    /** Empty field: the recent words, or a short introduction when there are none. */
    private void showRecent() {
        if (shown != null) hush();
        // drawn again (Undo, back from another screen, voices ready): it stays where it was; back from a word: where
        // it was left
        int y = homeShown ? pageY() : homeY;
        boolean typing = recentField != null && recentField.hasFocus();
        homeShown = true;
        homeWaits = false;
        homeY = 0;
        shown = null;
        opened.clear();
        recentField = null;
        goingTo = -1;
        content.removeAllViews();
        scroll.scrollTo(0, 0);                         // a long result may have been scrolled down
        if (!Store.notebookLoaded()) {
            homeShown = false;
            homeWaits = true;
            homeY = y;
            // (what does not need them is there at once)
            if (tabRoot && recentSearch == null) {
                if (store.todayCard()) content.addView(todayCard(), Page.full(ui.dp(4), 0));
                content.addView(toolsRow());
            }
            // right after the app starts the saved words may still be read (in the background, see TrilingoApp):
            // the home page comes as soon as they are there, the screen thread does not wait for the file
            Store.whenNotebookLoaded(this, () -> runOnUiThread(() -> {
                if (!isDestroyed() && shown == null && homeWaits
                        && Text.clean(input.getText().toString()).isEmpty()) showRecent();
            }));
            return;
        }
        List<Lookup> items = history.items();
        boolean recent = !items.isEmpty() && store.saveHistory();
        if (!recent) recentSearch = null;
        if (recentSearch == null) {
            // (a Translate opened over another screen does not open more screens on top: Back goes there)
            boolean today = tabRoot && store.todayCard();
            if (today) content.addView(todayCard(), Page.full(ui.dp(4), 0));
            if (tabRoot) content.addView(toolsRow());
            // with recent words the word of the day is one line (tap: the whole card), so the recent words are in sight
            View daily = wordOfDayCard(recent);
            if (daily != null) content.addView(daily);
            // "My class · Lektion N — continue", where "To do today" does not say it
            View myClass = today && todayCard.hasLektion() ? null : ClassActivity.homeCard(this, ui, store);
            if (myClass != null) content.addView(myClass);
        }
        if (!recent) {
            intro();
            if (y > 0) scrollLater(y);
            return;
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        if (recentSearch == null) content.addView(recentHead());
        else {
            content.addView(recentSearchField(list));
            if (typing) recentField.requestFocus();
        }
        content.addView(list);
        fillRecent(list, y);
        if (y > 0) scrollLater(y);
    }

    /** "To do today": the same view each time the page is drawn, so that it does not flicker. */
    private View todayCard() {
        if (todayCard == null) todayCard = new TodayCard(this, ui, store);
        todayCard.show();
        return todayCard;
    }

    private TodayCard todayCard;

    /** The home page is on screen. */
    private boolean homeShown;
    /** Of the home page only its top is there: the rest comes with the saved words. */
    private boolean homeWaits;
    /** Where the home page was scrolled to when a word of it was opened: Back or Clear leads there again. */
    private int homeY;
    /** What Recent is searched for (null: not searched), kept while a word found is looked at. */
    private String recentSearch;
    private EditText recentField;
    /** All the recent words are listed, not only the last {@link #RECENT_SHOWN}. */
    private boolean recentAll;
    /** The same for the words the search finds, until its text changes. */
    private boolean foundAll;

    /** The home page makes room for a result: {@link #homeY} remembers its place, unless a new word was typed. */
    private void leaveHome() {
        if (!homeShown) return;
        homeShown = false;
        homeY = typedByHand ? 0 : pageY();
    }

    /** The text in the field was typed, not put there by a tap on a word. */
    private boolean typedByHand;

    private View recentHead() {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(ui.dp(6), ui.dp(4), 0, 0);
        TextView t = ui.line(13, ui.accent, Ui.MEDIUM);
        t.setText(R.string.recent);
        Ui.heading(t);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton find = ui.iconButton(Icons.Kind.SEARCH, ui.sub, getString(R.string.recent_search));
        find.setOnClickListener(v -> {
            recentSearch = "";
            foundAll = false;
            showRecent();
            if (recentField == null) return;
            recentField.requestFocus();
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(recentField, 0);
        });
        head.addView(find, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        TextView clear = ui.text(14, ui.sub, Ui.MEDIUM);
        clear.setText(R.string.clear_history_short);
        clear.setGravity(Gravity.CENTER);
        clear.setMinHeight(ui.dp(48));
        clear.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        clear.setBackground(ui.ripple(null, 0));
        clear.setOnClickListener(v -> confirmClear());
        head.addView(clear);
        return head;
    }

    /** The field that searches Recent, at the top of the page (nothing else is above the words found). */
    private View recentSearchField(LinearLayout list) {
        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ui.outline(ui.surface, ui.line, 22));
        field.setPadding(ui.dp(14), 0, ui.dp(2), 0);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.Kind.SEARCH, ui.sub));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        field.addView(icon, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        EditText e = new EditText(this);
        recentField = e;
        e.setId(R.id.recent_search);
        e.setSaveEnabled(false);                       // kept by the screen (recentSearch)
        e.setBackground(null);
        e.setMinHeight(ui.dp(48));
        e.setHint(R.string.recent_search);
        e.setHintTextColor(ui.sub);
        e.setTextColor(ui.text);
        ui.textSize(e, 16);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setPadding(ui.dp(10), ui.dp(10), ui.dp(6), ui.dp(10));
        Ui.bidi(e);
        e.setText(recentSearch);
        e.setSelection(e.length());
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (recentField != e) return;
                recentSearch = s.toString();
                foundAll = false;
                fillRecent(list, 0);
            }
        });
        e.setOnEditorActionListener((v, id, ev) -> {
            hideKeyboard();
            return true;
        });
        field.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton close = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.recent_search_close));
        close.setOnClickListener(v -> endRecentSearch());
        field.addView(close, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(4);
        lp.bottomMargin = ui.dp(10);
        field.setLayoutParams(lp);
        return field;
    }

    private void endRecentSearch() {
        recentSearch = null;
        homeShown = false;                             // the whole page again, from its top
        homeY = 0;
        hideKeyboard();
        showRecent();
    }

    /** Words found by the search that are listed at once (each letter typed lists them anew). */
    private static final int FOUND_SHOWN = 30;

    /** The recent words, or the ones the search finds; at least those down to the place {@code y} at once. */
    private void fillRecent(LinearLayout box, int y) {
        box.removeAllViews();
        recentStars.clear();
        boolean searched = recentSearch != null;
        List<Lookup> items = searched ? history.search(recentSearch, store.shownTranslations()) : new ArrayList<>(history.items());
        if (items.isEmpty()) {
            TextView none = ui.text(15, ui.sub, Ui.REGULAR);
            none.setText(getString(R.string.recent_search_none, Text.clean(recentSearch)));
            none.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), 0);
            none.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            box.addView(none);
            return;
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(ui.round(ui.surface, 18));
        list.setClipToOutline(true);                   // the swipe bands keep the rounded corners
        box.addView(list);
        int n = Math.min(items.size(), (searched ? foundAll : recentAll) ? History.MAX : searched ? FOUND_SHOWN : RECENT_SHOWN);
        // (a row is 60dp or higher)
        addRecent(box, list, items, 0, n, Math.max(FOUND_SHOWN, y / ui.dp(60) + 20));
        if (n < items.size()) {
            int more = items.size() - n;
            TextView all = ui.pill(getResources().getQuantityString(R.plurals.recent_more, more, more), false);
            all.setOnClickListener(v -> {
                if (searched) foundAll = true;
                else recentAll = true;
                box.removeView(all);
                addRecent(box, list, items, n, items.size(), FOUND_SHOWN);
            });
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ap.topMargin = ui.dp(10);
            box.addView(all, ap);
        }
        if (searched) return;
        TextView tip = ui.text(12, ui.sub, Ui.REGULAR);
        tip.setText(R.string.recent_tip);
        tip.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), 0);
        box.addView(tip);
    }

    /** Adds the rows {@code from} to {@code to}: {@code now} of them at once, the others a few at a time after them. */
    private void addRecent(LinearLayout box, LinearLayout list, List<Lookup> items, int from, int to, int now) {
        Notebook nb = Store.notebook(this);
        int end = Math.min(to, from + now);
        for (int k = from; k < end; k++) list.addView(recentRow(items.get(k), nb));
        if (end < to) list.post(() -> {
            if (list.getParent() == box && box.getParent() == content) addRecent(box, list, items, end, to, 15);
        });
    }

    /** The star of a row in Recent: what it stands for, and what draws it again. */
    private static final class RecentStar {
        final Lookup of;
        final SaveAs[] as;
        final Runnable update;

        RecentStar(Lookup of, SaveAs[] as, Runnable update) {
            this.of = of;
            this.as = as;
            this.update = update;
        }
    }

    /** The stars of the rows on the page. */
    private final List<RecentStar> recentStars = new ArrayList<>();

    /**
     * Draws the star of the row of {@code l} and of all rows that stand for this saved word: دروازه and گل فوتبال are both
     * das Tor. (The row's word is another one by now when its old Persian card was taken off.)
     */
    private void starsAnew(Lookup l, SaveAs one) {
        String key = cardKey(one);
        for (RecentStar s : recentStars) if (s.of == l || cardKey(s.as[0]).equals(key)) s.update.run();
    }

    /** One key for a noun with its article and without it (der See, See): one card may stand for both. */
    private static String cardKey(SaveAs as) {
        return Notebook.Card.key(as.lang, Notebook.bareNoun(as.lang, as.word));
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
        // (a text of several lines as one)
        final String name = Text.clean(l.query);
        q.setText(name);
        Ui.bidi(q);
        top.addView(q, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final boolean canSave = SaveAs.can(l);
        final SaveAs[] as = {saveAs(l)};
        final java.util.function.BooleanSupplier isSaved = () -> nb.has(as[0]);
        ImageView mark = new ImageView(this);
        mark.setImageDrawable(Icons.of(Icons.Kind.STAR_ON, ui.accent));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mark.setVisibility(canSave && isSaved.getAsBoolean() ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16));
        mp.leftMargin = ui.dp(8);
        top.addView(mark, mp);
        row.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView s = ui.line(14, ui.sub, Ui.REGULAR);
        // the translation the card shows first: Persian under a German word for a learner with Persian explanations
        Lookup.Result main = null;
        for (Lookup.Result r : l.shownIn(store.shownTranslations()))
            if (main == null || Lang.rank(r.lang, l.source, store.learning(), store.explainLang())
                    < Lang.rank(main.lang, l.source, store.learning(), store.explainLang())) main = r;
        if (main == null) main = l.results.get(0);
        main = Notebook.own(l, java.util.Collections.singletonList(main)).get(0);          // (the meaning chosen alone)
        final CharSequence said = android.text.TextUtils.concat(Ui.in(l.source, name), ". ", Ui.in(main.lang, Text.clean(main.summary(2))));
        s.setText(Text.clean(main.summary(2)));
        Ui.bidi(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(4);
        row.addView(s, lp);
        row.setOnClickListener(v -> {
            forceOnce(l.source);                               // read in its language again when the phone is turned
            setText(l.query);
            flow.showSaved(l);
            hideKeyboard();
        });

        SwipeRow swipe = new SwipeRow(this, ui, row);
        Runnable[] toggleSave = {null};
        // the swipe says what it does now: a saved word is taken off the saved words by it
        Runnable update = () -> {
            as[0] = saveAs(l);
            boolean saved = isSaved.getAsBoolean();
            mark.setVisibility(saved ? View.VISIBLE : View.GONE);
            row.setContentDescription(saved ? android.text.TextUtils.concat(said, ". " + getString(R.string.word_saved)) : said);
            swipe.onRight(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, getString(saved ? R.string.unsave_word : R.string.save_word),
                    saved ? ui.sub : ui.accent, () -> {
                        toggleSave[0].run();
                        return false;
                    });
        };
        if (canSave) recentStars.add(new RecentStar(l, as, update));
        toggleSave[0] = () -> {
            SaveAs one = as[0];
            if (isSaved.getAsBoolean()) {
                takeOff(nb, l, one, () -> {
                    if (row.isAttachedToWindow()) starsAnew(l, one);
                    else if (Text.clean(input.getText().toString()).isEmpty()) showRecent();
                });
                starsAnew(l, one);
                return;
            }
            if (!takeBack(l)) {
                if (nb.lacks(one)) addMeaning(nb, one);
                else {
                    nb.savePage(one, "", System.currentTimeMillis());
                    toastSaved(l, one, "");
                    WidgetProvider.updateAll(this);
                }
            }
            starsAnew(l, one);
            Feel.pop(mark);
        };
        Runnable remove = () -> {
            int index = history.items().indexOf(l);
            history.remove(l);
            // the review progress of the word goes with it, and comes back with Undo
            Notebook.Card card = nb.takeRecent(l.source, l.query);
            WidgetProvider.updateAll(this);
            collapse(swipe);
            Context app = getApplicationContext();
            History all = history;
            showUndo(getString(R.string.removed_word, name), null, () -> {
                all.restore(l, index);
                nb.putBack(card);
                WidgetProvider.updateAll(app);
            }, () -> {
                if (Text.clean(input.getText().toString()).isEmpty()) showRecent();
            });
        };
        row.setContentDescription(said);
        if (canSave) update.run();
        swipe.onLeft(Icons.Kind.CLOSE, getString(R.string.remove), ui.danger, () -> {
            remove.run();
            return true;
        });
        row.setOnLongClickListener(v -> {
            boolean saved = canSave && isSaved.getAsBoolean();
            List<String> names = new java.util.ArrayList<>();
            if (canSave) names.add(getString(saved ? R.string.unsave_word : R.string.save_word));
            names.add(getString(R.string.remove));
            new AlertDialog.Builder(this, ui.dialogTheme())
                    .setTitle(name)
                    .setItems(names.toArray(new String[0]), (d, i) -> {
                        if (canSave && i == 0) toggleSave[0].run();
                        else remove.run();
                    })
                    .show();
            return true;
        });
        // the same actions for screen readers
        accessibilityActions(row, canSave, isSaved, () -> toggleSave[0].run(), remove);
        return swipe;
    }

    /** Custom accessibility actions ("Save word" or "Remove from saved words", "Remove"), so the swipes are not the only way. */
    private void accessibilityActions(View row, boolean canSave, java.util.function.BooleanSupplier saved, Runnable save, Runnable remove) {
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (canSave) info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.action_save,
                        getString(saved.getAsBoolean() ? R.string.unsave_word : R.string.save_word)));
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
    /** What can be undone now, or null. It is kept when the phone is turned: only {@link #draw} belongs to one screen. */
    private static final class Undo {
        String text;
        /** Of the word that comes back; null for anything else. */
        String key;
        /** Puts the word back; nothing of a screen in it. */
        Runnable back;
        Runnable draw;
        /** When the bar goes ({@link android.os.SystemClock#uptimeMillis}). */
        long until;
    }

    private Undo undo;
    private final Runnable hideUndo = () -> {
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        undo = null;
    };

    private void undoNow() {
        Undo u = undo;
        handler.removeCallbacks(hideUndo);
        hideUndo.run();
        if (u == null) return;
        u.back.run();
        u.draw.run();
    }

    /** As {@link UndoBar#takeBack}: saving the word just taken off brings it back as it was. */
    private boolean takeBack(Lookup l) {
        if (undo == null || !starKey(l).equals(undo.key)) return false;
        undoNow();
        Toast.makeText(this, R.string.word_saved, Toast.LENGTH_SHORT).show();
        return true;
    }

    /** {@code back} outlives this screen ({@link Undo}); {@code draw} shows on it what came back. */
    private void showUndo(String text, String key, Runnable back, Runnable draw) {
        Undo u = new Undo();
        u.text = text;
        u.key = key;
        u.back = back;
        u.draw = draw;
        undo = u;
        undoText.setText(text);
        undoBar.setVisibility(View.VISIBLE);
        Feel.appear(undoBar);
        undoBar.announceForAccessibility(text + ". " + getString(R.string.undo));
        handler.removeCallbacks(hideUndo);
        // longer when the phone asks for more time to act (accessibility settings)
        int ms = 8000;
        android.view.accessibility.AccessibilityManager am = getSystemService(android.view.accessibility.AccessibilityManager.class);
        if (am != null && android.os.Build.VERSION.SDK_INT >= 29)
            ms = am.getRecommendedTimeoutMillis(ms, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT
                    | android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS);
        u.until = android.os.SystemClock.uptimeMillis() + ms;
        handler.postDelayed(hideUndo, ms);
    }

    /** The bar of the screen before a turn, for the time it had left (a moment at least: the screen has to turn). */
    private void showAgain(Undo u) {
        undo = u;
        u.draw = this::redrawPage;
        undoText.setText(u.text);
        undoBar.setVisibility(View.VISIBLE);
        handler.postDelayed(hideUndo, Math.max(4000, u.until - android.os.SystemClock.uptimeMillis()));
    }

    private View buildUndoBar() {
        undoBar = new LinearLayout(this);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setPadding(ui.dp(18), ui.dp(4), ui.dp(6), ui.dp(4));
        undoBar.setMinimumHeight(ui.dp(52));
        undoBar.setBackground(ui.round(ui.dark ? 0xFFE6E9EE : 0xFF232A33, 14));
        undoBar.setElevation(ui.dp(6));
        undoBar.setClickable(true);                    // a tap on its message does not reach the word under it
        undoText = ui.line(14, ui.dark ? 0xFF12161C : 0xFFF2F4F7, Ui.REGULAR);
        undoText.setId(R.id.undo_text);
        undoBar.addView(undoText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView undo = ui.text(14, ui.dark ? 0xFF1D4ED8 : 0xFF7AB0FF, Ui.MEDIUM);
        undo.setText(R.string.undo);
        undo.setId(R.id.undo_button);
        undo.setGravity(Gravity.CENTER);
        undo.setMinHeight(ui.dp(48));
        undo.setMinWidth(ui.dp(48));
        undo.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        undo.setBackground(ui.ripple(null, 0));
        undo.setOnClickListener(v -> undoNow());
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
        Ui.heading(t);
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
                    Net.clearCache();
                    MeaningView.forget();
                    Store.notebook(this).forgetAllRecent();
                    WidgetProvider.updateAll(this);
                    showRecent();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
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
        flow.saveNow();
    }

    static Locale locale(Lang l) {
        return Speech.locale(l);
    }

    /** Kept, so that a closed screen can be taken off the voice's waiting list. */
    private final Runnable speechReady = this::onSpeechReady;

    private void onSpeechReady() {
        if (isDestroyed()) return;
        Set<Lang> before = EnumSet.noneOf(Lang.class);
        before.addAll(speakable);
        speakable.clear();
        for (Lang l : Lang.values()) if (Speech.has(l)) speakable.add(l);
        // the home page was drawn before the voices were ready: its word of the day gets (or loses) its speaker
        if (shown == null && dailyCard && dailySpeaker != Speech.has(store.learning()) && input != null
                && Text.clean(input.getText().toString()).isEmpty() && content.getChildCount() > 0) {
            showRecent();
            return;
        }
        // the result gets its speakers (or the offer to install a voice), drawn again only when the voices changed
        // and where it was scrolled to
        boolean told = !voicesAsked && !allVoices();
        voicesAsked = true;
        if (shown != null && (told || !speakable.equals(before)) && input != null) redrawShown();
    }

    /** The phone's voice has answered: which languages it speaks is known. */
    private boolean voicesAsked;

    /** The phone reads both languages learned aloud. */
    private boolean allVoices() {
        return speakable.contains(Lang.DE) && speakable.contains(Lang.EN);
    }

    /** What is on screen (a result or the home page) drawn again, the page staying where it was. */
    private void redrawPage() {
        if (shown != null) redrawShown();
        else if (input != null && Text.clean(input.getText().toString()).isEmpty()) showRecent();
    }

    /** The result on screen drawn again (word lists or voices now ready), the page staying where it was. */
    private void redrawShown() {
        redraw(shown, typedLang() == null, shownCorrected);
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
