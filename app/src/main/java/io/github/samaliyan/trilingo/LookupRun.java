package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * One lookup of the Translate page (and of the small window), from the text in the field to the last thing shown for it.
 * All that is decided on the way is decided here and not in the screens, so that tests can run it with a made-up network
 * and clock: what is shown at once, whether a service is asked, what its answer is worth (a word at all? another word
 * meant?), what is shown while the answer is slow and when none comes. {@link #begin} runs on the screen's thread,
 * {@link #ask} on one of its own; the screen is only touched through {@link Screen#post}, while the text is still
 * wanted. Pure Java.
 */
final class LookupRun {
    /** What the app has at hand for a lookup: its word lists, what was looked up before, the network's state. */
    interface Home {
        WordCheck.Lists lists();

        /** Waits a moment for the word lists of an app that has just started. */
        void awaitLists();

        History history();

        /** The answer the phone kept for the word apart from Recent ({@link AnswerMemory}), or null. */
        default Lookup remembered(String word, String typed, Lang known) {
            return null;
        }

        /** {@code l} is such an answer, and to be asked for again. */
        default boolean outdated(Lookup l) {
            return false;
        }

        /** {@code l} turned out to be no answer: not kept any longer. */
        default void forget(Lookup l) {
            history().remove(l);
        }

        /** The answer fetched ahead for a suggested word, or null. */
        Lookup fetched(String query, Lang forced);

        /** An older version saved the answer for this text and it has been corrected since. */
        boolean stale(String query);

        /** The phone has a network that may reach the internet. */
        boolean online();

        /** A failure (null: none) is best explained as "no internet". */
        boolean noInternet(Engine.Failure x);

        long time();
    }

    /** Where it is shown. All but {@link #wanted} and {@link #post} is called on the screen's thread. */
    interface Screen {
        /** The text is still the one in the field of an open screen; asked from any thread. */
        boolean wanted();

        /** Runs it on the screen's thread. */
        void post(Runnable r);

        /** A better answer is on its way. */
        void busy(boolean on);

        /**
         * @param detected  the language was found, not chosen by the learner
         * @param corrected another word than the typed one ("Showing results for …")
         * @param update    in place of what is shown for the same text: nothing moves
         */
        void show(Lookup l, boolean detected, boolean corrected, boolean update);

        /** The service's answer for a word that is in no dictionary: only a guess, said so, with the words it may be. */
        void guess(Lookup l, List<String> words, boolean detected, boolean update);

        /** The dictionary's entry nearest to the typed word, when there is no answer ({@code why}: GUESS_…; {@code base}: its base form). */
        void near(Lookup l, boolean detected, int why, boolean base);

        /** A word nothing knows, not translated: the words it may be. */
        void unknown(String word, List<String> words);

        /** Neither a service nor the phone has anything for the text. */
        void failed(Engine.Failure x, Resolver.Prepared prep);

        /**
         * The online translation was asked for ("translate it online"), and no service gave one ({@code x}: why, may be null):
         * what is shown is the phone's still. Said, for else the tap seems to do nothing.
         */
        void stillOnPhone(Engine.Failure x);

        /** There is nothing to translate in it (only digits it cannot read, or only signs). */
        void noWords(boolean digits);

        /** This answer may be kept in Recent ({@code l} null: nothing is, also not what was to be kept). */
        void save(Lookup l);

        /** The answer of an older version for this text is replaced now. */
        void fresh(String query);

        /** The answer kept for this text may be a wrong meaning still ({@link Engine.How#open}): asked for again next time. */
        default void open(String query) { }
    }

    /** No internet; the service answered with nothing for the text (a name, a typo); the service did not answer. */
    static final int GUESS_OFFLINE = 0, GUESS_NOTHING = 1, GUESS_NO_ANSWER = 2;

    /** A corrected word asked for after the first answer has at least this time (ms), and both together the total and this. */
    private static final int SECOND = 5000;

    private final Home home;
    private final Screen screen;
    private final Engine engine;
    private final int service;
    private final Lang forced;
    private final String typed;
    private final WordCheck.Lists lists;
    private final Fixes fixes;

    /** The typed text itself is wanted ("Search instead for"): nothing corrects it. */
    boolean exact;
    /** The learner asked for the online answer of a text that was translated on the phone and stayed there. */
    boolean online;
    /** "Try again" was tapped. */
    boolean again;

    Resolver.Prepared prep;
    /** What is asked for: the typed text as the app reads it (a number in words, umlauts put in). */
    String query = "";
    /** Shown at once, before any service is asked: a kept answer or the built-in dictionary's; or null. */
    Lookup instant;
    /** The language asked for; null when the service has to tell it. */
    Lang source;

    /** The last answer of the service (or the phone) as it is shown, null when none came; why; what became of it. */
    Lookup answer;
    Engine.Failure failure;
    boolean corrected;
    /** The service explains the typed word in its dictionary. */
    boolean defined;
    /** The words offered for a word nothing knows that is not translated, else null. */
    List<String> offered;
    /** The answer is shown as a guess. */
    boolean guessed;
    /** The dictionary's nearest entry, shown without an answer. */
    Lookup near;

    /** A guess an older version saved for a word nothing knows. */
    private Lookup oldGuess;
    /** Translated on the phone before, and nobody asked for the online translation: nothing is sent. */
    private boolean stays;
    /** An answer was kept while it may still be a wrong meaning; the word is right once the last one is here. */
    private volatile boolean open;
    /** The last answer is such a one: its correction did not come. */
    private boolean unsettled;
    /** Both dictionaries have the word: the likelier entry, shown when the service does not tell the language soon. */
    private Lookup spare;
    /** What is on screen for this text (screen's thread only). */
    private Lookup shown;
    private boolean shownCorrected;
    private volatile boolean something;
    /** The dictionary's entry of the word meant in place of the typed one. */
    private Lookup meant;

    LookupRun(Home home, Screen screen, Engine engine, int service, String typed, Lang forced) {
        this.home = home;
        this.screen = screen;
        this.engine = engine;
        this.service = service;
        this.typed = Text.clean(typed);
        this.forced = forced;
        lists = home.lists();
        fixes = new Fixes(lists);
    }

    // ------------------------------------------------------------------ at once

    /** Shows what the app itself knows. True when a service is to be asked too: {@link #ask}, on another thread. */
    boolean begin() {
        // What the text is: a number (8 → هشت), German without umlauts (mude → müde), a compound with a
        // typo (marketingassitentin → Marketingassistentin), its language — decided without the network.
        prep = exact ? asTyped(typed, forced) : lists.resolver().prepare(typed, forced, null);
        query = prep.text;
        if (!Text.hasLetter(query)) {
            screen.busy(false);
            screen.noWords(query.codePoints().anyMatch(Character::isDigit));
            return false;
        }
        // Automatic: the language our word lists see (put on is English); a lookup kept from before under
        // another language (a wrong guess of the service) is not taken for it.
        Lang known = forced != null ? forced : prep.source != null ? prep.source : lists.resolver().guess(query);
        // the word lists are still loading: the language is not known yet, so nothing kept is taken for it
        boolean unsure = known == null && !Text.persian(query) && lists.words(Lang.EN) == null;
        // ("Schloss" is not the "schloss" of schließen looked up before)
        Lookup kept = unsure ? null : Answers.kept(home.history(), query, typed, known, lists.resolver()::germanCase);
        // gone from Recent, or there with less (the built-in dictionary's, looked up without internet)
        if (!unsure && !online && (kept == null || Answers.refresh(kept, false))) {
            Lookup before = home.remembered(query, typed, known);
            if (before != null) kept = before;
        }
        // a corrected word kept under the typed one is not the typed word
        if (exact && kept != null && !Text.key(kept.query).equals(Text.key(query))) kept = null;
        // nor the noun the verb with its letters (Rücken, rücken)
        if (exact && kept != null && known == Lang.DE && !Answers.sameLetters(kept.query, query)) kept = null;
        if (kept != null && keptAsForm(kept, lists, home.online())) kept = null;
        // a guess an older version saved for a word nothing knows: not shown again, the word is judged anew
        if (kept != null && guessKept(kept, lists)) {
            oldGuess = kept;
            kept = null;
        }
        // a longer text translated on the phone is shown as it is, never sent by itself (a private letter: privacy_tip)
        if (online) {
            kept = null;
            OnPhone.allow(typed);
            OnPhone.allow(query);
        } else {
            stays = OnPhone.stays(query) || OnPhone.stays(typed);
            if (kept == null || stays && !OnPhone.is(kept)) {
                Lookup phone = OnPhone.kept(query, forced, home.history());
                if (phone != null) kept = phone;
            }
        }
        Lookup ahead = kept == null && !unsure ? home.fetched(query, forced) : null;
        if (kept == null && ahead != null && (known == null || ahead.source == known)) kept = ahead;
        // Shown at once: the saved lookup, or what is known without the network (dictionary, number). A dictionary
        // answer is replaced by the translation service's (richer) answer when it arrives, and stays when there is
        // no internet; a number needs no service.
        instant = kept != null ? kept : builtIn(prep, lists, false, home.time());
        if (instant != null) {
            screen.busy(false);
            put(instant, prep.number < 0 && prep.decimal == null, prep.corrected, false);
            screen.save(instant);
            if (!(kept != null ? refreshed(kept) : Answers.refresh(instant, false)) || !home.online()) return false;
            if (stays || OnPhone.staysHere(instant)) return false;
        }
        screen.busy(true);
        return true;
    }

    /** A kept answer that is asked for again when there is internet. */
    private boolean refreshed(Lookup l) {
        return needsRefresh(l, service, home.stale(l.query) || home.outdated(l));
    }

    /**
     * Whether a kept answer is asked for again when there is internet: translated on the phone, saved by an older version
     * and corrected since ({@code stale}), or the backup's one word where the chosen service gives meanings.
     */
    static boolean needsRefresh(Lookup l, int service, boolean stale) {
        return Answers.refresh(l, stale || OnPhone.is(l) || service == Services.GOOGLE && Services.NAMES[Services.MYMEMORY].equals(l.service));
    }

    // ------------------------------------------------------------------ the service

    /** Asks the service and shows what comes; blocks until the last word on it is said. */
    void ask() {
        // right after the app starts the word lists may still be loading: wait a moment for them, so the
        // language is decided by them and not guessed by the service
        if (forced == null && prep.source == null && lists.words(Lang.EN) == null) home.awaitLists();
        // already typed on (or the screen closed) meanwhile: this answer would be thrown away
        if (!screen.wanted()) return;
        source = forced != null ? forced : prep.source != null ? prep.source : lists.resolver().guess(query);
        spare = instant != null ? null : builtIn(prep, lists, true, home.time());
        Verdict v = null;
        try {
            long from = home.time();
            Engine.How how = how(false);
            Lookup first = engine.translate(query, source, service, from, how);
            unsettled = how.open;
            defined = first.defined();
            lost = how.failed;
            v = judge(first);
            // the phone gives back a word it does not know (Mechatroniker): that no service answered is what there is to say
            if (v.unknown && !v.guess && v.near.isEmpty() && OnPhone.is(first) && how.failed != null) {
                failure = how.failed;
                v = null;
            }
            // (what is on screen already is an answer for the typed word: no other one takes its place)
            if (v != null && v.instead != null && instant != null) corrected = true;
            else if (v != null && v.instead != null && screen.wanted()) {
                Lookup other = instead(v, (int) Math.max(SECOND, engine.total + 3000 - (home.time() - from)));
                if (other != null) {
                    v = new Verdict(other);
                    corrected = true;
                }
            }
        } catch (Engine.Failure e) {
            failure = e;
        } catch (RuntimeException e) {
            // an answer the tidying-up steps could not handle: a service error, not a crash of the app
            v = null;
            failure = new Engine.Failure(false, e);
        }
        if (lost == null) lost = failure;
        // given up for a newer lookup: nothing to show (and no failure)
        if (!screen.wanted() || failure != null && failure.cancelled) return;
        if (v != null && v.unknown && !v.guess && !corrected) {
            offered = v.words();
        } else if (v != null && !useless(v.answer)) {
            answer = v.answer;
        }
        guessed = answer != null && v.guess && !corrected;
        final List<String> words = guessed ? v.words() : null;
        boolean base = false;
        // Without an answer (no internet) a misspelt word is not lost: the built-in dictionary's entry
        // for the closest word, shown as "Showing results for".
        // An inflected form (habe, ging, Häuser, went) is no typo: the entry of its base form, said so.
        if (!exact && offered == null && answer == null && instant == null && spare == null && !something && prep.number < 0 && prep.split == null) {
            // the word the resolver already offers (strasse: Straße) before the closest of the list
            if (prep.hint != null) near = fixes.dictionary(prep.hint, Lang.DE, true, home.time());
            if (near == null && (prep.hint == null || partsOf(prep, lists.resolver(), null).isEmpty())) {
                near = lists.resolver().offlineBase(query, forced, home.time());
                base = near != null;
                if (near == null) near = fixes.closest(query, forced, home.time());
            }
        }
        final boolean nearIsBase = base;
        post(() -> {
            last(words, nearIsBase);
            if (online && OnPhone.staysHere(shown)) screen.stillOnPhone(lost);
        });
    }

    /** Why no service translated it, when the phone did. */
    private Engine.Failure lost;

    /** How the service is asked; {@code second}: for a corrected word, after the first answer. */
    private Engine.How how(boolean second) {
        Engine.How how = new Engine.How();
        how.wanted = screen::wanted;
        how.half = true;
        how.stays = stays;
        how.lost = !home.online();
        how.again = again || online;         // (in the service's pause a tap that asks for it counts as "Try again")
        // the backup's one word, or the phone's, does not take the place of the dictionary's entry or of a kept answer
        how.others = service != Services.GOOGLE || (instant == null || OnPhone.is(instant)) && spare == null;
        how.early = l -> early(l, second, how);
        // no word from the service yet: the entry of the likelier language, until it tells
        if (spare != null) how.slow = () -> post(() -> {
            if (shown == null) put(spare, prep.number < 0, prep.corrected, false);
        });
        return how;
    }

    /** An answer while the better one is on its way: shown when it is one of the word that was typed (or meant). */
    private void early(Lookup l, boolean second, Engine.How how) {
        Lookup r;
        try {
            Verdict v = second ? new Verdict(firstMeaning(l)) : judge(l);
            if (v.instead != null && instant == null) {
                // the service itself does not know the word: what it still has to say about it is not needed
                how.enough = Services.NAMES[Services.GOOGLE].equals(l.service);
                Lookup d = how.enough ? null : fixes.dictionary(v.instead, v.insteadLang, true, home.time());
                if (d != null) meanwhile(d);
                return;
            }
            if (v.instead != null || v.unknown && !v.guess || useless(v.answer) || second && meant != null && poor(v.answer)) return;
            r = v.answer;
            if (v.guess) {
                if (instant == null) post(() -> guess(r, v.words()));
                return;
            }
        } catch (RuntimeException e) {
            return;                                 // the last answer says what there is to say
        }
        post(() -> {
            if (instant != null && !takes(r, second)) return;
            something = true;
            put(r, true, prep.corrected || second, shown != null);
            // (the phone's, or half an answer, is not kept while the service's is on its way)
            if (OnPhone.is(r) || !whole(r)) return;
            screen.save(second ? r : instant != null ? r.withSuggestion("") : r);
            // typed on before the correction is here: this one is not the word's last
            if (how.open) {
                open = true;
                screen.open(r.query);
            }
        });
    }

    /** The answer for the word meant in place of the typed one, within {@code time} ms; null when none came. */
    private Lookup instead(Verdict v, int time) {
        // the dictionary has the word meant: shown while the service is asked, and better than what the backup has
        Lookup d = fixes.dictionary(v.instead, v.insteadLang, true, home.time());
        meant = d;
        if (d != null) meanwhile(d);
        Engine.How how = how(true);
        how.slow = null;
        how.others = service != Services.GOOGLE || d == null;
        how.time = time;
        try {
            Lookup l = firstMeaning(engine.translate(v.instead, v.insteadLang, service, home.time(), how));
            boolean dictionary = d != null && poor(l);
            unsettled = how.open && !dictionary;
            return dictionary ? d : l;
        } catch (Engine.Failure e) {
            // the first answer stays with its "Did you mean", or the word is offered
            if (!e.cancelled && d != null) unsettled = false;
            return e.cancelled ? null : d;
        }
    }

    /** The dictionary's entry of the word meant, until the service's answer for it is here. */
    private void meanwhile(Lookup entry) {
        post(() -> {
            something = true;
            put(entry, true, true, shown != null);
        });
    }

    /** Less than the dictionary has. */
    private static boolean poor(Lookup l) {
        return !whole(l) || OnPhone.is(l) || Answers.echoes(l);
    }

    /** What the last answer changes; on the screen's thread. */
    private void last(List<String> guessWords, boolean nearIsBase) {
        screen.busy(false);
        if (offered != null) {
            // nothing is saved for it; an answer an older version saved for it goes (it was a guess)
            screen.save(null);
            if (instant != null) home.forget(instant);
            if (oldGuess != null) home.forget(oldGuess);
            screen.unknown(WordCheck.asTyped(query, prep), offered);
            return;
        }
        if (guessWords != null) {
            if (oldGuess != null) home.forget(oldGuess);
            guess(answer, guessWords);
            return;
        }
        if (instant != null) {
            // the dictionary answer is on screen: replaced only by a real translation of the same word
            if (!takes(answer, corrected)) return;
            put(answer, true, prep.corrected, true);
            if (!whole(answer)) return;
            screen.save(answer.withSuggestion(""));        // the word is right as typed: kept
            if (unsettled) screen.open(answer.query);
            else screen.fresh(query);
            return;
        }
        if (answer != null) {
            put(answer, prep.number < 0, prep.corrected || corrected, shown != null);
            if (!whole(answer)) return;
            screen.save(answer);
            if (unsettled) screen.open(answer.query);
            else if (open) screen.fresh(answer.query);
            return;
        }
        if (spare != null) {
            if (shown == null) put(spare, prep.number < 0, prep.corrected, false);
            screen.save(spare);
            return;
        }
        if (shown != null) return;                          // what came meanwhile stays: nothing better did
        if (near != null) {
            screen.near(near, forced == null, home.noInternet(failure) ? GUESS_OFFLINE : failure != null && failure.emptyAnswer()
                    ? GUESS_NOTHING : GUESS_NO_ANSWER, nearIsBase);
            return;
        }
        screen.failed(failure, prep);
    }

    /** Whether the answer takes the place of what was shown at once. */
    private boolean takes(Lookup r, boolean another) {
        if (r != null && OnPhone.is(instant)) return !another && !Answers.echoes(r) && !OnPhone.is(r) && whole(r);
        return r != null && whole(r) && Answers.replaces(r, prep.hint, another, service);
    }

    private void guess(Lookup l, List<String> words) {
        something = true;
        boolean update = shown != null;
        shown = l;
        screen.guess(l, words, forced == null, update);
    }

    private void put(Lookup l, boolean detected, boolean another, boolean update) {
        if (shown != null && another == shownCorrected && same(shown, l)) return;
        shown = l;
        shownCorrected = another;
        screen.show(l, forced == null && detected, another, update);
    }

    /** Nothing to be seen is different (a half answer is shown again: now it is known that the rest does not come). */
    private static boolean same(Lookup a, Lookup b) {
        return a == b && whole(a) || a.query.equals(b.query) && whole(a) && a.withTime(0).toJson().equals(b.withTime(0).toJson());
    }

    /** Both translations are there. */
    static boolean whole(Lookup l) {
        return l.results.size() > 1;
    }

    private void post(Runnable r) {
        screen.post(() -> {
            if (screen.wanted()) r.run();
        });
    }

    // ------------------------------------------------------------------ what an answer is worth

    /** What becomes of an answer of the service. */
    private static final class Verdict {
        Lookup answer;
        /** The word that is meant, to be asked for in its place, or null. */
        String instead;
        Lang insteadLang;
        /** Nothing knows the word: the answer is a guess; the words it may be. */
        boolean unknown;
        List<Spelling.Candidate> near;
        /** The guess is shown all the same (asked for, or the word may be a name). */
        boolean guess;

        Verdict(Lookup answer) {
            this.answer = answer;
        }

        List<String> words() {
            List<String> out = new ArrayList<>();
            if (near != null) for (Spelling.Candidate c : near) out.add(c.word);
            return out;
        }
    }

    /**
     * Translated on the phone, or only half: only when nothing better is known. The built-in dictionary's answer (on
     * screen already) is richer, and a word the phone only repeats is a typo.
     */
    private boolean useless(Lookup l) {
        return (OnPhone.is(l) || !whole(l)) && (instant != null || spare != null) || OnPhone.is(l) && Answers.echoes(l);
    }

    private Verdict judge(Lookup first) {
        // An English phrasal verb opens with its first (most common) meaning from the built-in list:
        // "put on" as wear (پوشیدن · tragen), not the service's word-for-word قرار دادن. The others are
        // a tap away under "Which meaning?".
        Lookup res = firstMeaning(first);
        Verdict v = new Verdict(res);
        final String serviceFix = res.suggestion;
        // a slip of a German word the service took for English and read through (arbeitsvertag)
        String slip = !exact && forced == null ? WordCheck.germanSlip(res, query, lists) : null;
        // A word nothing knows (kumm, isch, nain, dange): the answer is the sound written in Persian
        // letters or another word altogether, never its meaning
        v.unknown = prep.split == null && WordCheck.unlisted(res, prep, lists);
        v.guess = v.unknown && exact;
        if (v.unknown && exact) return v;
        if (v.unknown) {
            String word = WordCheck.asTyped(query, prep);
            v.near = WordCheck.near(word, forced, serviceFix, lists);
            if (prep.hint != null) WordCheck.offer(v.near, word, prep.hint);
            v.instead = slip != null ? slip : WordCheck.sure(word, v.near, serviceFix);
            if (v.instead != null) v.insteadLang = forced != null ? forced : slip != null ? Lang.DE : lists.resolver().guess(v.instead);
            // no word comes near and it was typed with a capital: a name most likely (Netflix, Wembley). And the backup
            // never says whether it knows a word (googeln). What they make of it is shown as the guess it is
            v.guess = !Answers.echoes(res) && (Character.isUpperCase(word.charAt(0)) && v.near.isEmpty() || !WordCheck.notAWord(res, prep, lists));
            if (v.guess) v.answer = res.withSuggestion("");
            return v;
        }
        // A single word no list knows, with a correction we are sure of (anzeihen → anziehen)
        Spelling.Candidate fix = exact || prep.split != null || query.contains(" ") ? null : fixes.likely(query, forced);
        if (fix != null && fix.cost >= 0.85) fix = null;
        // a prefix and a known verb (anräumen): a real word the lists lack, not a typo of abräumen
        boolean madeWord = (forced == null || forced == Lang.DE) && fixes.prefixVerb(query);
        if (madeWord) fix = null;
        if (slip != null && !madeWord) fix = new Spelling.Candidate(slip, 0);
        boolean echo = Answers.echoes(res);
        // No correction from the service for a word it does not know: the closest word of the built-in list.
        if (!res.hasSuggestion() && echo && !madeWord) {
            // automatic and one word: English and German both (Termien is German, though the
            // service took it for English)
            String close = forced == null && !query.contains(" ") ? fixes.closestAny(query) : fixes.closest(query, res.source);
            if (close == null && res.source == Lang.DE && prep.split != null) close = prep.split.word;
            if (close != null) res = res.withSuggestion(close);
        }
        // The service "translated" a word no list knows (hous → Haus): a very likely correction is
        // still offered, without replacing the answer.
        if (!res.hasSuggestion() && !echo && fix != null) res = res.withSuggestion(fix.word);
        res = Answers.offered(res, prep.hint, lists.resolver()::offered);
        // a long word with two typos (liblingsplaz): the word meant, offered as "Did you mean"
        // (also when the service guessed a translation: it reads through typos, the dictionaries do not)
        if (!res.hasSuggestion() && fix == null && !madeWord && prep.split == null && !query.contains(" ")) {
            String far = fixes.longFix(query, forced);
            if (far != null) res = res.withSuggestion(far);
        }
        v.answer = res;
        // Misspelled and the "translation" only repeats it: show the corrected word's translation instead.
        // Also when the service left the typo as it is in English or German and only wrote it in Persian
        // letters (anzeihen → آنزیهن), or itself suggested the same word we are sure of.
        // Or, in automatic mode, when the service read the typo as another language than the word meant
        // (Schmeterling as English): its "translation" is only a guess at a word that does not exist.
        Lang fixLang = fix == null ? null : slip != null ? Lang.DE : lists.resolver().guess(fix.word);
        boolean sureFix = fix != null && res.hasSuggestion() && fix.word.equalsIgnoreCase(res.suggestion)
                && (untranslated(res) || fix.word.equalsIgnoreCase(serviceFix)
                || forced == null && fixLang != null && fixLang != res.source);
        if (!exact && res.hasSuggestion() && (echo || sureFix) && WordCheck.mayReplace(query, res.suggestion, serviceFix)) {
            v.instead = res.suggestion;
            v.insteadLang = forced != null ? forced : sureFix ? fixLang : lists.resolver().guess(res.suggestion);
        }
        return v;
    }

    /** An English phrasal verb of the built-in list, with the list's first meaning first. */
    private Lookup firstMeaning(Lookup res) {
        Phrasal ph = lists.resolver().phrasal;
        return ph == null || res == null ? res : ph.ownWords(res);
    }

    /**
     * The service left the word as it is in English or German (a typo it did not know: anzeihen → anzeihen),
     * whatever it wrote in Persian letters (often only the same sounds: آنزیهن).
     */
    private static boolean untranslated(Lookup l) {
        for (Lookup.Result r : l.results)
            if (r.lang != Lang.FA && Text.key(r.text).equals(Text.key(l.query))) return true;
        return false;
    }

    // ------------------------------------------------------------------ what the app itself knows

    /** The text as typed, for "Search instead": its language only as chosen (or the word lists' guess). */
    private static Resolver.Prepared asTyped(String q, Lang forced) {
        Resolver.Prepared p = new Resolver.Prepared();
        p.text = q;
        p.source = forced;
        return p;
    }

    /** What the app itself knows of the text (dictionary, number). A compound's parts are no answer: said apart. */
    static Lookup builtIn(Resolver.Prepared prep, WordCheck.Lists lists, boolean anyway, long now) {
        Lookup l = lists.resolver().offline(prep, anyway, now);
        return l != null && Compounds.SERVICE.equals(l.service) ? null : l;
    }

    /** A compound's parts with their meanings (Daten (data) + Schutz (protection)), also of the compound offered; "" for none. */
    static String partsOf(Resolver.Prepared prep, Resolver resolver, java.util.Set<Lang> shown) {
        Compounds c = resolver.compounds;
        if (c == null) return "";
        if (prep.split != null || prep.hint == null) return c.partsText(prep.split, shown);
        // (Fahradschloss: "Fahrradschloss = …", which is not the word typed)
        String parts = c.partsText(c.split(prep.hint), shown);
        return parts.isEmpty() ? "" : prep.hint + " = " + parts;
    }

    /**
     * An answer an older version kept for the verb or adjective with the letters of the noun that is meant (wand: of
     * winden), when it can be asked for anew: by the service, or in the built-in dictionary.
     */
    static boolean keptAsForm(Lookup l, WordCheck.Lists lists, boolean online) {
        SmallNouns small = lists.resolver().small;
        // or the dictionary's own answer for the rare small word (ei: "oh"), shown before the noun was meant
        boolean own = Dict.SERVICE.equals(l.service) && l.sense.isEmpty() && small.ownReading(l.query);
        return l.source == Lang.DE && (own || small.keptAsForm(l.query))
                && (online || new Fixes(lists).dictionary(Compounds.capital(Text.clean(l.query)), Lang.DE, true, 0) != null);
    }

    /** A saved answer that is only a guess (kumm → "cum", saved by an older version). */
    static boolean guessKept(Lookup l, WordCheck.Lists lists) {
        return l.sense.isEmpty() && WordCheck.notAWord(l, null, lists);
    }
}
