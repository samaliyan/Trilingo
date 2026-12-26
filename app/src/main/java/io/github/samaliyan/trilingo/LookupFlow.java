package io.github.samaliyan.trilingo;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;

import java.util.List;
import java.util.Set;

/**
 * The translation screen's looking up, without its views: when the text in the field is looked up, the suggestions
 * fetched ahead, the network's state, and the word saved to the history once the user stops typing. What a lookup
 * shows, when, and what it asks is decided in {@link LookupRun}. {@link MainActivity} owns one and draws what it is
 * given ({@link Host}).
 *
 * <p>Threading: every method here is called on the screen thread, and the {@link Host} is only called there.
 * The network and the waiting for the word lists happen on a "lookup" thread (or {@link Net#POOL} for the
 * prefetch); their answers come back through {@link Host#runOnUiThread} or the activity's handler. Each new
 * text raises {@link #generation}: an answer for an older text is thrown away, and its requests given up. The
 * handler is the activity's, so its {@code removeCallbacksAndMessages(null)} in onDestroy also stops the
 * delayed lookup, save and prefetch.
 */
final class LookupFlow {
    /** What the flow needs from the screen. Called on the screen thread only. */
    interface Host {
        /** The text in the search field, as typed. */
        String typed();

        /** The text in the field when it is translated in parts ({@link LongText#needed}), whole and with its lines; else null. */
        String text();

        /** Translates such a text; {@code kept}: its translation from before; {@code online}: not the phone's. */
        void showText(String text, Lookup kept, boolean online);

        /** The source language chosen with the chips; null = automatic. */
        Lang forced();

        /** The result on screen, or null (the home page, a message). */
        Lookup shown();

        /**
         * Draws a lookup.
         * @param keepScroll a refresh of the word on screen: the reader's place is kept
         */
        void showLookup(Lookup l, boolean detected, boolean corrected, boolean keepScroll);

        /** {@code offline}: translation on the phone would have helped and is not set up: the way there is offered. */
        void showMessage(String title, String hint, boolean retry, boolean offline);

        /** A text translated on the phone before, which cannot do it now: nothing is sent unless it is asked for. */
        void showStays();

        /** The online translation was asked for and did not come: the line under the phone's says so. */
        void showStillOnPhone(String line);

        /** A word nothing knows: not translated; the words it may be are offered. */
        void showUnknown(String typed, java.util.List<String> near);

        void showRecent();

        /** The progress line under the field. */
        void setBusy(boolean busy);

        /** The result on screen belongs to the text before: it is no answer to the one typed now. */
        void setOld(boolean old);

        // (the activity's own methods)
        boolean isFinishing();

        boolean isDestroyed();

        void runOnUiThread(Runnable r);
    }

    private static final long TYPE_DELAY = 400, SAVE_DELAY = 2000;

    private final Context context;
    private final Host host;
    private final Handler handler;
    private final Store store;
    private final History history;
    private final Engine engine;

    /** Increases with every new text; answers for an older text are thrown away. Written on the screen thread. */
    private volatile int generation;
    private String lastQuery = "";
    /** Key of the typed text the shown result answers (differs from shown.query after a spelling correction). */
    private String shownFor = "";

    /**
     * The word tapped in a list that says what it means there (a word group, a saved card): it opens with that meaning,
     * whichever is the usual one. {@code sure}: the meaning itself, of a list of the app; or null.
     */
    private String meantWord, meant;
    private Lang meantLang;
    private Senses.Option sure;

    void meant(String word, Lang lang, String meaning, Senses.Option sure) {
        meantWord = bareKey(lang, word);
        meantLang = lang;
        meant = meaning;
        this.sure = sure;
    }

    /** Another meaning was chosen, or something typed: the word opens as any other. */
    void meantNot() {
        meant = null;
    }

    /** "die Bank", "sich anziehen" on a card are looked up as Bank, anziehen. */
    private static String bareKey(Lang lang, String word) {
        return SameLetters.key(lang, Topics.core(word));
    }

    /** {@code page}: for the page; false: to remember it (only a meaning "Which meaning?" offers). */
    private Lookup asMeant(Lookup l, boolean page) {
        if (l == null || meant == null || l.source != meantLang || !bareKey(l.source, l.query).equals(meantWord)) return l;
        if (!page) return Lexicon.asMeant(l, meant, null);
        Topics topics = Topics.get();
        return Lexicon.asMeant(l, meant, sure != null || topics == null ? sure : topics.meant(l.query, l.source, meant));
    }

    /** The meaning the word was opened with, kept while the screen is made again (the phone turned). */
    Object meaning() {
        return meant == null ? null : new Object[]{meantWord, meantLang, meant, sure};
    }

    void meaning(Object kept) {
        if (kept == null) return;
        Object[] k = (Object[]) kept;
        meantWord = (String) k[0];
        meantLang = (Lang) k[1];
        meant = (String) k[2];
        sure = (Senses.Option) k[3];
    }

    /** The phone's memory of looked-up words, apart from Recent. */
    private final AnswerDisk.Use kept;

    /** Another meaning was chosen for the word on screen: kept with it. */
    void keepChosen(Lookup l) {
        kept.keep(l);
    }

    private Lookup pendingSave;
    private final Runnable saveTask = () -> save(false);
    private final Runnable typeTask = () -> lookup(false);

    LookupFlow(Context context, Host host, Handler handler, Store store, History history, Engine engine) {
        this.context = context;
        this.host = host;
        this.handler = handler;
        this.store = store;
        this.history = history;
        this.engine = engine;
        kept = new AnswerDisk.Use(context, store);
    }

    // ------------------------------------------------------------------ generations

    /** The current generation: an answer started under it is shown only while it is still the current one. */
    int generation() {
        return generation;
    }

    /** Something else takes the screen (a meaning chosen, the screen closed): answers on their way are dropped. */
    int newGeneration() {
        return ++generation;
    }

    // ------------------------------------------------------------------ typing

    /**
     * The text to look up as typed, without corrections ("Search instead for hous"); "" for none. Kept while that
     * text stays in the field, so a refresh of it is not corrected again.
     */
    private String exactKey = "";
    /** The dictionary's closest word shown without internet in place of an unknown typed word, or null. */
    private Lookup offlineGuess;
    private int guessReason;
    /** The guess is the base form of the typed word (habe → haben), not the closest word to a typo. */
    private boolean guessIsBase;

    /** The field's text changed (typed, cleared): looked up 400 ms after the last key press. */
    void textChanged() {
        handler.removeCallbacks(typeTask);
        String q = Text.clean(host.typed());
        if (!Text.key(q).equals(exactKey)) exactKey = "";
        Lookup shown = host.shown();
        if (q.equals(lastQuery) && shown != null && host.text() == null) {
            // typed back to the text on screen (not while a lookup for this one is still on its way)
            if (lastQueryShown() || Text.clean(shown.query).equals(q)) host.setOld(false);
            return;
        }
        host.setOld(true);
        generation++;           // an answer still on its way is for the text before: not shown under this one
        // (the text looked up last is then the one on screen: typing back to the given-up one asks for it again)
        lastQuery = shown != null ? Text.clean(shown.query) : "";
        host.setBusy(false);
        if (q.isEmpty()) {
            lastQuery = "";
            host.setBusy(false);
            saveNow();
            host.showRecent();
            return;
        }
        handler.postDelayed(typeTask, TYPE_DELAY);
    }

    /** The lookup waiting for the user to stop typing is not needed (Enter looks up at once). */
    void cancelTyping() {
        handler.removeCallbacks(typeTask);
    }

    boolean lastQueryShown() {
        return host.shown() != null && shownFor.equals(SameLetters.key(Lang.DE, host.typed()));
    }

    /** A lookup kept before (a recent word) is put on screen as it is, and saved again as the latest. */
    void showSaved(Lookup l) {
        if (host.text() != null) {
            generation++;
            lastQuery = Text.clean(l.query);
            host.showText(l.query, l, false);
            scheduleSave(l, true);
            return;
        }
        // a guess an older version saved for a word nothing knows: judged anew, not shown again
        // the answer of the phone or the built-in dictionary: the service's replaces it now that there is internet
        if (guessKept(l) || keptAsForm(l, online()) || LookupRun.needsRefresh(l, store.service(), store.stale(l.query)) && online()
                && Text.key(host.typed()).equals(Text.key(l.query))) {
            lookupOwn(l.source);
            return;
        }
        meantNot();
        lastQuery = Text.clean(l.query);
        generation++;
        host.showLookup(l, true, false, false);
        shownFor = SameLetters.key(Lang.DE, l.query);
        scheduleSave(l, true);
    }

    /** The result on screen before a turn is put there again: nothing is asked for, and nothing saved again. */
    void showAgain(Lookup l, boolean detected, boolean corrected) {
        handler.removeCallbacks(typeTask);
        lastQuery = Text.clean(host.typed());
        generation++;
        host.setBusy(false);
        host.showLookup(l, detected, corrected, false);
        shownFor = SameLetters.key(Lang.DE, host.typed());
    }

    /** What the app itself knows of the text (dictionary, number). A compound's parts are no answer: said apart. */
    static Lookup builtIn(Resolver.Prepared prep, boolean anyway) {
        return LookupRun.builtIn(prep, Lexicon.LISTS, anyway, System.currentTimeMillis());
    }

    /** A compound's parts with their meanings (Daten (data) + Schutz (protection)), also of the compound offered; "" for none. */
    static String partsOf(Resolver.Prepared prep, java.util.Set<Lang> shown) {
        return LookupRun.partsOf(prep, Lexicon.resolver(), shown);
    }

    // ------------------------------------------------------------------ looking up

    /** Looks up the text in the field as it was typed: no spelling correction replaces it. */
    void lookupExact() {
        exactKey = Text.key(host.typed());
        lookup(true);
    }

    /**
     * Looks up a word the app itself put in the field, written as German writes it (a card, a word of the family, of a
     * text): "rücken" is the verb there, though typing it means der Rücken.
     */
    void lookupOwn(Lang lang) {
        if (lang == Lang.DE && Lexicon.resolver().small.ownReading(host.typed())) lookupExact();
        else lookup(true);
    }

    /** The text asked for with "translate it online" ({@link #lookupOnline}), "" for none. */
    private String onlineKey = "";

    /** The text in the field was translated on the phone and stayed there ({@link OnDevice#staysHere}): now it may be sent. */
    void lookupOnline() {
        onlineKey = Text.key(host.typed());
        lookup(true);
    }

    private boolean again;

    /** "Try again" under a message: asked once more also while the service would be left alone for a while. */
    void lookupAgain() {
        again = true;
        lookup(true);
    }

    /** True when {@code l} is the built-in dictionary's closest word, shown for an unknown word without an answer. */
    boolean isOfflineGuess(Lookup l) {
        return l != null && l == offlineGuess;
    }

    /** Why the closest word was shown: {@link LookupRun#GUESS_OFFLINE} … */
    int guessReason() {
        return guessReason;
    }

    /** True when the closest word shown is the base form of the typed word (habe → haben), not a typo's fix. */
    boolean guessIsBase() {
        return guessIsBase;
    }

    /** The service's answer for a word nothing knows, asked for all the same; said so above it. */
    private Lookup serviceGuess;
    private List<String> guessWords = new java.util.ArrayList<>();

    /** The words such a word may be, the likeliest first. */
    List<String> guessWords() {
        return guessWords;
    }

    /** True when {@code l} is the service's guess for a word that is in no dictionary ("Translate it anyway"). */
    boolean isServiceGuess(Lookup l) {
        return l != null && l == serviceGuess;
    }

    /** The text asked for as typed ("Search instead"), "" for none: kept over a rotation. */
    String exactKey() {
        return exactKey;
    }

    void keepExact(String key) {
        exactKey = key == null ? "" : key;
    }

    /** Looks up the current text: from the history if possible, else from the service. */
    void lookup(boolean now) {
        handler.removeCallbacks(typeTask);
        final String q = Text.clean(host.typed());
        final int g = ++generation;
        lastQuery = q;
        if (q.isEmpty()) {
            host.showRecent();
            return;
        }
        final String text = host.text();
        if (text != null && Text.hasLetter(q)) {
            host.setBusy(false);
            host.showText(text, null, !onlineKey.isEmpty() && onlineKey.equals(Text.key(q)));
            onlineKey = "";
            again = false;
            return;
        }
        final LookupRun run = new LookupRun(home, new Shown(g, q, now), engine, store.service(), q, host.forced());
        // asked for as typed ("Search instead"): no correction
        run.exact = !exactKey.isEmpty() && exactKey.equals(Text.key(q));
        run.online = !onlineKey.isEmpty() && onlineKey.equals(Text.key(q));
        run.again = again;
        onlineKey = "";
        again = false;
        if (!run.begin()) return;
        if (run.instant == null) host.setOld(true);      // (a word tapped, not typed: the field has it already)
        new Thread(run::ask, "lookup").start();
    }

    /** What the app has at hand for a lookup. */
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
            return kept.find(word, typed, known);
        }

        @Override public boolean outdated(Lookup l) {
            return kept.old(l);
        }

        @Override public void forget(Lookup l) {
            history.remove(l);
            kept.forget(l);
        }

        @Override public Lookup fetched(String query, Lang forced) {
            return prefetched.get(prefetchKey(query, forced));
        }

        @Override public boolean stale(String query) {
            return store.stale(query);
        }

        @Override public boolean online() {
            return LookupFlow.this.online();
        }

        @Override public boolean noInternet(Engine.Failure x) {
            return LookupFlow.this.noInternet(x);
        }

        @Override public long time() {
            return System.currentTimeMillis();
        }
    };

    /** The screen, for one lookup: what an older one brings is not shown. */
    private final class Shown implements LookupRun.Screen {
        private final int g;
        private final String typed;
        /** Enter was pressed (or a word tapped): kept in Recent at once, not only when it stays a while. */
        private final boolean now;

        Shown(int g, String typed, boolean now) {
            this.g = g;
            this.typed = typed;
            this.now = now;
        }

        @Override public boolean wanted() {
            return g == generation;
        }

        @Override public void post(Runnable r) {
            host.runOnUiThread(() -> {
                if (g == generation && !host.isFinishing() && !host.isDestroyed()) r.run();
            });
        }

        @Override public void busy(boolean on) {
            host.setBusy(on);
        }

        @Override public void show(Lookup l, boolean detected, boolean corrected, boolean update) {
            Lookup as = asMeant(l, true);
            if (update && as == l) replaced(context, host.shown(), l);
            host.showLookup(as, detected, corrected, update);
            shownFor = SameLetters.key(Lang.DE, typed);
        }

        @Override public void guess(Lookup l, List<String> words, boolean detected, boolean update) {
            serviceGuess = l;
            guessWords = words;
            show(l, detected, false, update);
        }

        @Override public void near(Lookup l, boolean detected, int why, boolean base) {
            offlineGuess = l;
            guessIsBase = base;
            guessReason = why;
            show(l, detected, true, false);
        }

        @Override public void unknown(String word, List<String> words) {
            host.showUnknown(word, words);
            shownFor = SameLetters.key(Lang.DE, typed);
        }

        @Override public void failed(Engine.Failure x, Resolver.Prepared prep) {
            message(x, prep);
        }

        @Override public void stillOnPhone(Engine.Failure x) {
            host.showStillOnPhone(context.getString(R.string.via_still_on_phone, context.getString(why(context, x))));
        }

        @Override public void noWords(boolean digits) {
            host.showMessage(context.getString(digits ? R.string.only_numbers : R.string.no_letters), null, false, false);
        }

        @Override public void save(Lookup l) {
            if (l != null) {
                scheduleSave(l, now);
                return;
            }
            handler.removeCallbacks(saveTask);
            pendingSave = null;
        }

        @Override public void fresh(String query) {
            store.fresh(query);
            // (an answer still to be saved is written as a new one)
            if (pendingSave == null) kept.fresh(query);
        }

        @Override public void open(String query) {
            store.open(query);
            kept.open(query);
        }
    }

    /** The answer {@code before} on screen is replaced by {@code now}: a word saved with its meaning follows it. */
    static void replaced(Context context, Lookup before, Lookup now) {
        if (before != null && !noMeaning(now)) Answers.follow(Store.notebook(context), before, now);
    }

    /** No answer for {@code prep}: why, what the dictionary knows of its parts, and what helps. */
    private void message(Engine.Failure x, Resolver.Prepared prep) {
        if (x != null && x.stays) {
            host.showStays();
            return;
        }
        Lang f = host.forced();
        // no connection, or a network without working internet (a sign-in page, no answer)
        int why = why(context, x);
        boolean offlineNow = why == R.string.error_offline, pause = why == R.string.error_pause;
        String hint = context.getString(offlineNow ? R.string.error_offline_hint : pause ? R.string.error_pause_hint : R.string.error_service_hint);
        // a compound: the parts the dictionary knows, not put together to a translation of their own
        // (Datenschutz is no "date protection")
        String parts = partsOf(prep, store.shownTranslations());
        String part = !parts.isEmpty() || f != null && f != Lang.DE ? null : WordSheet.lastPart(prep.text, store.shownTranslations());
        if (!parts.isEmpty()) hint = context.getString(R.string.parts_known, parts) + "\n\n" + hint;
        // of which only the last part is known: said so, never shown as the word's meaning
        else if (part != null) hint = context.getString(R.string.last_part_known, part) + "\n\n" + hint;
        // no offline translation on the phone yet: where to get it
        Set<Lang> have = OnDevice.known();
        boolean offline = have == null || !have.containsAll(java.util.Arrays.asList(OnDevice.MODELS));
        if (offline) hint += "\n\n" + context.getString(R.string.offline_tip);
        host.showMessage(context.getString(why), hint, true, offline);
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

    /** The word suggestions now under the field: the first is fetched a moment later, if the user waits. */
    void suggestionsShown(List<String> words) {
        lastSuggestions = words;
        handler.removeCallbacks(prefetchTask);
        if (!words.isEmpty()) handler.postDelayed(prefetchTask, 700);
    }

    private static String prefetchKey(String word, Lang forced) {
        // with its capital as the word lists write it: "Schloss" does not get the answer of "schloss" (schließen)
        return Lexicon.germanCase(word) + "|" + (forced == null ? "auto" : forced.code);
    }

    private void prefetch() {
        if (host.isFinishing() || lastSuggestions.isEmpty() || !online()) return;
        final Lang f = host.forced();
        final int service = store.service();
        if (engine.resting(service)) return;                 // it refused just now: only what is asked for is asked
        // Only the first suggestion, and only one the built-in dictionary does not answer already: the free
        // service limits how often it may be asked, so nothing is fetched that is not likely to be needed.
        for (String w : lastSuggestions.subList(0, 1)) {
            final String key = prefetchKey(w, f);
            if (prefetched.containsKey(key) || prefetching.contains(key) || history.find(w, f) != null || kept.has(w, f)
                    || Lexicon.dictionary(w, f, false, 0) != null) continue;
            final Lang source = f != null ? f : Lexicon.guessLatin(w);
            if (source == null) continue;                     // language unknown: it would take three requests
            prefetching.add(key);
            Net.POOL.execute(() -> {
                Lookup r = null;
                try {
                    Engine.How how = new Engine.How();
                    how.others = false;
                    how.patient = true;                      // nobody waits for it
                    r = engine.translate(w, source, service, System.currentTimeMillis(), how);
                    if (how.open) r = null;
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

    // ------------------------------------------------------------------ what an answer is

    /** A saved answer that is only a guess (kumm → "cum", saved by an older version). */
    static boolean guessKept(Lookup l) {
        return LookupRun.guessKept(l, Lexicon.LISTS);
    }

    /**
     * An answer an older version kept for the verb or adjective with the letters of the noun that is meant (wand: of
     * winden), when it can be asked for anew: by the service, or in the built-in dictionary.
     */
    static boolean keptAsForm(Lookup l, boolean online) {
        return LookupRun.keptAsForm(l, Lexicon.LISTS, online);
    }

    /** No meaning to keep from this answer: the text given back, or a guess for a word nothing knows. */
    static boolean noMeaning(Lookup l) {
        return WordCheck.noMeaning(l, Lexicon.LISTS);
    }

    /** Such an answer is worth to be shown, with the note that it is a guess ({@link WordCheck#showsGuess}). */
    static boolean showsGuess(Lookup l) {
        return WordCheck.showsGuess(l, Lexicon.LISTS);
    }

    /** True when every result is just the typed text again (the service did not know the word). */
    static boolean echoes(Lookup l) {
        return Answers.echoes(l);
    }

    // ------------------------------------------------------------------ saving to the history

    /** The word is saved to the history once the user has stopped typing (or copied it, pressed Enter…). */
    private void scheduleSave(Lookup l, boolean now) {
        handler.removeCallbacks(saveTask);
        // A word that is probably misspelled ("Did you mean …") is not kept in the history.
        // a meaning that "Which meaning?" offers is remembered, as one chosen there; another one (نه of the numbers: nine) is
        // only this page's: typed later, the word would open with it and there would be no way back
        Lookup as = asMeant(l, false);
        if (as != l && !Senses.several(as, Lexicon.senses(as), store.shownTranslations())) as = l;
        pendingSave = l.hasSuggestion() ? null : as;
        if (pendingSave == null) return;
        if (now) saveNow();
        else handler.postDelayed(saveTask, SAVE_DELAY);
    }

    /** A text translated in parts is complete: into Recent. */
    void keepText(Lookup l) {
        scheduleSave(l, true);
    }

    /** The word on screen, if not saved yet, is saved now (the screen is left, the word copied …). */
    void saveNow() {
        save(true);
    }

    /** {@code finished}: not only a pause while typing, so the next word does not take this one's place. */
    private void save(boolean finished) {
        handler.removeCallbacks(saveTask);
        Lookup l = pendingSave;
        pendingSave = null;
        if (l == null) return;
        kept.keep(l);
        if (!store.saveHistory() || Answers.nounKept(history, l, Lexicon::germanCase)) return;
        history.add(l.withTime(System.currentTimeMillis()), finished);
        WidgetProvider.updateAll(context);
    }

    // ------------------------------------------------------------------ the network

    /**
     * True when the phone has a network that may reach the internet. Requests are still tried on a network
     * Android has not validated (its check can be blocked where the services answer, e.g. behind some VPNs);
     * whether it has only decides how a failure is explained.
     */
    boolean online() {
        return online(context);
    }

    /** As above, for the small window. */
    static boolean online(Context context) {
        return network(context) != NET_NONE;
    }

    /** What to say of a failed translation ({@code err} may be null): no internet, a service that wants a pause, or no answer. */
    static int why(Context context, Throwable err) {
        return noInternet(context, err) ? R.string.error_offline
                : err instanceof Engine.Failure && ((Engine.Failure) err).refused ? R.string.error_pause : R.string.error_service;
    }

    /** True when {@code err} (a failed translation, or null) is best shown as "no internet", not a service error. */
    boolean noInternet(Throwable err) {
        return noInternet(context, err);
    }

    /** As above, for the small window. */
    static boolean noInternet(Context context, Throwable err) {
        // (not a hotel or train sign-in page, not a network without a way out; unknown counts as working: "no internet"
        // is not claimed without reason)
        int n = network(context);
        return Engine.Failure.noInternet(err instanceof Engine.Failure ? (Engine.Failure) err : null, n != NET_NONE,
                n == NET_VALIDATED || n == NET_UNKNOWN);
    }

    private static final int NET_UNKNOWN = -1, NET_NONE = 0, NET_UNVALIDATED = 1, NET_VALIDATED = 2;

    /** What the active network offers: none, internet not (yet) validated, validated internet, or unknown. */
    private static int network(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return NET_UNKNOWN;
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n != null ? cm.getNetworkCapabilities(n) : null;
            if (nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return NET_NONE;
            return nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? NET_VALIDATED : NET_UNVALIDATED;
        } catch (RuntimeException e) {
            return NET_UNKNOWN;      // unknown: do not claim "no internet"
        }
    }
}
