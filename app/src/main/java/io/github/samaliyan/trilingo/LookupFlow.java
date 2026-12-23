package io.github.samaliyan.trilingo;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The translation screen's looking up, without its views: what the typed text is looked up as, the history and
 * the prefetched suggestions tried first, the translation service asked in the background, its answer tidied up
 * (spelling corrections, a phrasal verb's first meaning) and handed back, and the word saved to the history once
 * the user stops typing. {@link MainActivity} owns one and draws what it is given ({@link Host}).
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

        /** The source language chosen with the chips; null = automatic. */
        Lang forced();

        /** The result on screen, or null (the home page, a message). */
        Lookup shown();

        /**
         * Draws a lookup.
         * @param keepScroll a refresh of the word on screen: the reader's place is kept
         */
        void showLookup(Lookup l, boolean detected, boolean corrected, boolean keepScroll);

        void showMessage(String title, String hint, boolean retry);

        /** A word nothing knows: not translated; the words it may be are offered. */
        void showUnknown(String typed, java.util.List<String> near);

        void showRecent();

        /** The progress line under the field. */
        void setBusy(boolean busy);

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
        if (q.equals(lastQuery) && shown != null) return;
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
        // a guess an older version saved for a word nothing knows: judged anew, not shown again
        // the answer of the phone or the built-in dictionary: the service's replaces it now that there is internet
        if (guessKept(l) || keptAsForm(l, online()) || needsRefresh(l) && online() && Text.key(host.typed()).equals(Text.key(l.query))) {
            lookupOwn(l.source);
            return;
        }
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

    /** A kept answer that is asked for again when there is internet. */
    private boolean needsRefresh(Lookup l) {
        // translated on the phone without internet, or saved by an older version (an answer since corrected)
        return Answers.refresh(l, OnDevice.SERVICE.equals(l.service) || store.stale(l.query));
    }

    /** What the app itself knows of the text (dictionary, number). A compound's parts are no answer: said apart. */
    static Lookup builtIn(Resolver.Prepared prep, boolean anyway) {
        Lookup l = Lexicon.resolver().offline(prep, anyway, System.currentTimeMillis());
        return l != null && Compounds.SERVICE.equals(l.service) ? null : l;
    }

    /** A compound's parts with their meanings (Daten (data) + Schutz (protection)), also of the compound offered; "" for none. */
    static String partsOf(Resolver.Prepared prep, java.util.Set<Lang> shown) {
        Compounds c = Lexicon.resolver().compounds;
        if (c == null) return "";
        if (prep.split != null || prep.hint == null) return c.partsText(prep.split, shown);
        // (Fahradschloss: "Fahrradschloss = …", which is not the word typed)
        String parts = c.partsText(c.split(prep.hint), shown);
        return parts.isEmpty() ? "" : prep.hint + " = " + parts;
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

    /** True when {@code l} is the built-in dictionary's closest word, shown for an unknown word without an answer. */
    boolean isOfflineGuess(Lookup l) {
        return l != null && l == offlineGuess;
    }

    /** Why the closest word was shown: {@link #GUESS_OFFLINE}, {@link #GUESS_NOTHING} or {@link #GUESS_NO_ANSWER}. */
    int guessReason() {
        return guessReason;
    }

    /** True when the closest word shown is the base form of the typed word (habe → haben), not a typo's fix. */
    boolean guessIsBase() {
        return guessIsBase;
    }

    /** The service's answer for a word nothing knows, asked for all the same; said so above it. */
    private Lookup serviceGuess;

    /** True when {@code l} is the service's guess for a word that is in no dictionary ("Translate it anyway"). */
    boolean isServiceGuess(Lookup l) {
        return l != null && l == serviceGuess;
    }

    /** No internet; the service answered with nothing for the text (a name, a typo); the service did not answer. */
    static final int GUESS_OFFLINE = 0, GUESS_NOTHING = 1, GUESS_NO_ANSWER = 2;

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
        // asked for as typed ("Search instead"): none of the corrections below
        final boolean exact = !exactKey.isEmpty() && exactKey.equals(Text.key(q));
        // What the text is: a number (8 → هشت), German without umlauts (mude → müde), a compound with a
        // typo (marketingassitentin → Marketingassistentin), its language — decided without the network.
        final Resolver.Prepared prep = exact ? asTyped(q, host.forced()) : Lexicon.resolver().prepare(q, host.forced(), null);
        if (!Text.hasLetter(prep.text)) {
            host.setBusy(false);
            boolean digits = prep.text.codePoints().anyMatch(Character::isDigit);
            host.showMessage(context.getString(digits ? R.string.only_numbers : R.string.no_letters), null, false);
            return;
        }
        final boolean umlautFixed = prep.corrected;
        final String umlautHint = prep.hint;
        final String query = prep.text;

        final Lang f = host.forced();
        // Automatic: the language our word lists see (put on is English); a lookup kept from before under
        // another language (a wrong guess of the service) is not taken for it.
        Lang known = f != null ? f : prep.source != null ? prep.source : Lexicon.guessLatin(query);
        // the word lists are still loading: the language is not known yet, so nothing kept is taken for it
        boolean unsure = known == null && !Text.persian(query) && Lexicon.words(Lang.EN) == null;
        // ("Schloss" is not the "schloss" of schließen looked up before)
        Lookup cached = unsure ? null : Answers.kept(history, query, q, known, Lexicon::germanCase);
        // a corrected word kept under the typed one is not the typed word
        if (exact && cached != null && !Text.key(cached.query).equals(Text.key(query))) cached = null;
        // nor the noun the verb with its letters (Rücken, rücken)
        if (exact && cached != null && known == Lang.DE && !Answers.sameLetters(cached.query, query)) cached = null;
        if (cached != null && keptAsForm(cached, online())) cached = null;
        // a guess an older version saved for a word nothing knows: not shown again, the word is judged anew
        final Lookup oldGuess = cached != null && guessKept(cached) ? cached : null;
        if (oldGuess != null) cached = null;
        // a longer text translated on the phone is shown as it is, never sent by itself (a private letter: privacy_tip)
        if (!onlineKey.isEmpty() && onlineKey.equals(Text.key(q))) cached = null;
        else if (cached == null) cached = OnDevice.kept(query, f, history);
        onlineKey = "";
        Lookup pre = cached == null && !unsure ? prefetched.get(prefetchKey(query, f)) : null;
        if (cached == null && pre != null && (known == null || pre.source == known)) cached = pre;
        // Shown at once: the saved lookup, or what is known without the network (dictionary, number). A dictionary
        // answer is replaced by the translation service's (richer) answer when it arrives, and stays when there is
        // no internet; a number needs no service.
        Lookup offline = cached != null ? cached : builtIn(prep, false);
        if (offline != null) {
            host.setBusy(false);
            host.showLookup(offline, f == null && prep.number < 0 && prep.decimal == null, umlautFixed, false);
            shownFor = SameLetters.key(Lang.DE, q);
            scheduleSave(offline, now);
            boolean refresh = offline == cached ? needsRefresh(cached) : Answers.refresh(offline, false);
            if (!refresh || !online()) return;
        }
        final Lookup instant = offline;
        if (OnDevice.staysHere(instant)) return;
        host.setBusy(true);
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
            List<Spelling.Candidate> none = null;            // a word nothing knows: the words it may be
            boolean guessed = false;                         // such a word's answer, asked for all the same
            try {
                res = engine.translate(query, source, service, System.currentTimeMillis(), wanted);
                // An English phrasal verb opens with its first (most common) meaning from the built-in list:
                // "put on" as wear (پوشیدن · tragen), not the service's word-for-word قرار دادن. The others are
                // a tap away under "Which meaning?".
                res = firstMeaning(res);
                final String serviceFix = res.suggestion;
                // a slip of a German word the service took for English and read through (arbeitsvertag)
                String meant = !exact && f == null ? WordCheck.germanSlip(res, query, Lexicon.LISTS) : null;
                // A word nothing knows (kumm, isch, nain, dange): the answer is the sound written in Persian
                // letters or another word altogether, never its meaning
                boolean unknown = prep.split == null && WordCheck.notAWord(res, prep, Lexicon.LISTS);
                if (unknown && !exact) {
                    String word = WordCheck.asTyped(query, prep);
                    List<Spelling.Candidate> near = WordCheck.near(word, f, serviceFix, Lexicon.LISTS);
                    if (umlautHint != null) WordCheck.offer(near, word, umlautHint);
                    String sure = meant != null ? meant : WordCheck.sure(word, near, serviceFix);
                    none = near;
                    if (sure != null) try {
                        res = engine.translate(sure, f != null ? f : meant != null ? Lang.DE : Lexicon.guessLatin(sure), service, System.currentTimeMillis(), wanted);
                        corrected = true;
                        none = null;
                    } catch (Engine.Failure ignored) {
                        // the guess is not shown instead: the word is offered
                    }
                }
                guessed = unknown && exact;
                // A single word no list knows, with a correction we are sure of (anzeihen → anziehen)
                Spelling.Candidate fix = unknown || exact || prep.split != null || query.contains(" ") ? null : likelyFix(query, f);
                if (fix != null && fix.cost >= 0.85) fix = null;
                // a prefix and a known verb (anräumen): a real word the lists lack, not a typo of abräumen
                boolean madeWord = (f == null || f == Lang.DE) && Lexicon.prefixVerb(query);
                if (madeWord) fix = null;
                if (meant != null && !unknown && !madeWord) fix = new Spelling.Candidate(meant, 0);
                // No correction from the service for a word it does not know: the closest word of the built-in list.
                if (!unknown && !res.hasSuggestion() && echoes(res) && !madeWord) {
                    // automatic and one word: English and German both (Termien is German, though the
                    // service took it for English)
                    String near = f == null && !query.contains(" ") ? Lexicon.closestAny(query) : Lexicon.closest(query, res.source);
                    if (near == null && res.source == Lang.DE && prep.split != null) near = prep.split.word;
                    if (near != null) res = res.withSuggestion(near);
                }
                // The service "translated" a word no list knows (hous → Haus): a very likely correction is
                // still offered, without replacing the answer.
                if (!res.hasSuggestion() && !echoes(res) && fix != null) res = res.withSuggestion(fix.word);
                if (!corrected) res = Answers.offered(res, umlautHint, Lexicon.resolver()::offered);
                // a long word with two typos (liblingsplaz): the word meant, offered as "Did you mean"
                // (also when the service guessed a translation: it reads through typos, the dictionaries do not)
                if (!unknown && !res.hasSuggestion() && fix == null && !madeWord && prep.split == null && !query.contains(" ")) {
                    String far = Lexicon.longFix(query, f);
                    if (far != null) res = res.withSuggestion(far);
                }
                // Misspelled and the "translation" only repeats it: show the corrected word's translation instead.
                // Also when the service left the typo as it is in English or German and only wrote it in Persian
                // letters (anzeihen → آنزیهن), or itself suggested the same word we are sure of.
                // Or, in automatic mode, when the service read the typo as another language than the word meant
                // (Schmeterling as English): its "translation" is only a guess at a word that does not exist.
                Lang fixLang = fix == null ? null : meant != null ? Lang.DE : Lexicon.guessLatin(fix.word);
                boolean sureFix = fix != null && res.hasSuggestion() && fix.word.equalsIgnoreCase(res.suggestion)
                        && (untranslated(res) || fix.word.equalsIgnoreCase(serviceFix)
                        || f == null && fixLang != null && fixLang != res.source);
                if (!unknown && !exact && res.hasSuggestion() && (echoes(res) || sureFix) && WordCheck.mayReplace(query, res.suggestion, serviceFix)) {
                    try {
                        Lookup fixed = engine.translate(res.suggestion, f != null ? f : sureFix ? fixLang : Lexicon.guessLatin(res.suggestion), service, System.currentTimeMillis(), wanted);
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
            if (r0IsOnDevice(res) && (instant != null || echoes(res) || builtIn(prep, true) != null)) res = null;
            // Without an answer (no internet) a misspelt word is not lost: the built-in dictionary's entry
            // for the closest word, shown as "Showing results for".
            // An inflected form (habe, ging, Häuser, went) is no typo: the entry of its base form, said so.
            Lookup nearOffline = null;
            boolean nearIsBase = false;
            if (!exact && res == null && instant == null && prep.number < 0 && prep.split == null && builtIn(prep, true) == null) {
                // the word the resolver already offers (strasse: Straße) before the closest of the list
                if (umlautHint != null) nearOffline = Lexicon.dictionary(umlautHint, Lang.DE, true, System.currentTimeMillis());
                boolean compound = nearOffline == null && umlautHint != null && !partsOf(prep, null).isEmpty();
                if (nearOffline == null && !compound) {
                    nearOffline = Lexicon.resolver().offlineBase(query, f, System.currentTimeMillis());
                    nearIsBase = nearOffline != null;
                }
                if (nearOffline == null && !compound) {
                    nearOffline = Lexicon.closest(query, f, System.currentTimeMillis());
                }
            }
            final Lookup near = nearOffline;
            final boolean nearBase = nearIsBase;
            final Lookup r = res;
            final Engine.Failure x = fail;
            final boolean fixedWord = corrected;
            final List<Spelling.Candidate> offered = none;
            final boolean guess = guessed;
            host.runOnUiThread(() -> {
                if (g != generation || host.isFinishing() || host.isDestroyed()) return;
                host.setBusy(false);
                if (offered != null) {
                    // nothing is saved for it; an answer an older version saved for it goes (it was a guess)
                    handler.removeCallbacks(saveTask);
                    pendingSave = null;
                    if (instant != null) history.remove(instant);
                    if (oldGuess != null) history.remove(oldGuess);
                    List<String> words = new java.util.ArrayList<>();
                    for (Spelling.Candidate c : offered) words.add(c.word);
                    host.showUnknown(WordCheck.asTyped(query, prep), words);
                    shownFor = SameLetters.key(Lang.DE, q);
                    return;
                }
                if (guess && r != null) {
                    serviceGuess = r;
                    host.showLookup(r, f == null, umlautFixed, false);
                    shownFor = SameLetters.key(Lang.DE, q);
                    return;
                }
                if (instant != null) {
                    // the dictionary answer is on screen: replaced only by a real translation of the same word
                    if (!Answers.replaces(r, umlautHint, fixedWord, service)) return;
                    host.showLookup(r, f == null, umlautFixed, true);
                    shownFor = SameLetters.key(Lang.DE, q);
                    scheduleSave(r.withSuggestion(""), now);        // the word is right as typed: kept
                    store.fresh(query);
                    return;
                }
                Lookup shownNow = r;
                if (shownNow == null) shownNow = builtIn(prep, true);
                if (shownNow == null && near != null) {
                    offlineGuess = near;
                    guessIsBase = nearBase;
                    guessReason = noInternet(x) ? GUESS_OFFLINE : x != null && x.emptyAnswer() ? GUESS_NOTHING : GUESS_NO_ANSWER;
                    host.showLookup(near, f == null, true, false);
                    shownFor = SameLetters.key(Lang.DE, q);
                    return;
                }
                if (shownNow != null) {
                    host.showLookup(shownNow, f == null && prep.number < 0, umlautFixed || (r != null && fixedWord), false);
                    shownFor = SameLetters.key(Lang.DE, q);
                    scheduleSave(shownNow, now);
                } else {
                    // no connection, or a network without working internet (a sign-in page, no answer)
                    boolean offlineNow = noInternet(x);
                    String hint = context.getString(offlineNow ? R.string.error_offline_hint : R.string.error_service_hint);
                    // a compound: the parts the dictionary knows, not put together to a translation of their own
                    // (Datenschutz is no "date protection")
                    String parts = partsOf(prep, store.shownTranslations());
                    String part = !parts.isEmpty() || f != null && f != Lang.DE ? null : WordSheet.lastPart(query, store.shownTranslations());
                    if (!parts.isEmpty()) hint = context.getString(R.string.parts_known, parts) + "\n\n" + hint;
                    // of which only the last part is known: said so, never shown as the word's meaning
                    else if (part != null) hint = context.getString(R.string.last_part_known, part) + "\n\n" + hint;
                    // no offline translation on the phone yet: where to get it
                    Set<Lang> have = OnDevice.known();
                    if (have == null || !have.containsAll(java.util.Arrays.asList(OnDevice.MODELS)))
                        hint += "\n\n" + context.getString(R.string.offline_tip);
                    host.showMessage(context.getString(offlineNow ? R.string.error_offline : R.string.error_service), hint, true);
                }
            });
        }, "lookup").start();
    }

    /** The text as typed, for "Search instead": its language only as chosen (or the word lists' guess). */
    private static Resolver.Prepared asTyped(String q, Lang forced) {
        Resolver.Prepared p = new Resolver.Prepared();
        p.text = q;
        p.source = forced;
        return p;
    }

    /** An English phrasal verb of the built-in list, with the list's first meaning first. */
    private static Lookup firstMeaning(Lookup res) {
        Phrasal ph = Lexicon.phrasal();
        return ph == null || res == null ? res : ph.ownWords(res);
    }

    private static boolean r0IsOnDevice(Lookup l) {
        return l != null && OnDevice.SERVICE.equals(l.service);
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

    // ------------------------------------------------------------------ what an answer is

    /** A saved answer that is only a guess (kumm → "cum", saved by an older version). */
    static boolean guessKept(Lookup l) {
        return l.sense.isEmpty() && WordCheck.notAWord(l, null, Lexicon.LISTS);
    }

    /**
     * An answer an older version kept for the verb or adjective with the letters of the noun that is meant (wand: of
     * winden), when it can be asked for anew: by the service, or in the built-in dictionary.
     */
    static boolean keptAsForm(Lookup l, boolean online) {
        return l.source == Lang.DE && Lexicon.resolver().small.keptAsForm(l.query)
                && (online || Lexicon.dictionary(Compounds.capital(Text.clean(l.query)), Lang.DE, true, 0) != null);
    }

    /** No meaning to keep from this answer: the text given back, or a guess for a word nothing knows. */
    static boolean noMeaning(Lookup l) {
        return echoes(l) || WordCheck.notAWord(l, null, Lexicon.LISTS);
    }

    /** True when every result is just the typed text again (the service did not know the word). */
    static boolean echoes(Lookup l) {
        return Answers.echoes(l);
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

    // ------------------------------------------------------------------ saving to the history

    /** The word is saved to the history once the user has stopped typing (or copied it, pressed Enter…). */
    private void scheduleSave(Lookup l, boolean now) {
        handler.removeCallbacks(saveTask);
        // A word that is probably misspelled ("Did you mean …") is not kept in the history.
        pendingSave = l.hasSuggestion() ? null : l;
        if (pendingSave == null) return;
        if (now) saveNow();
        else handler.postDelayed(saveTask, SAVE_DELAY);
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
        if (l == null || !store.saveHistory() || Answers.nounKept(history, l, Lexicon::germanCase)) return;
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
        return network(context) != NET_NONE;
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
