package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Saved words (with folders) and the spaced-repetition state of every word that was reviewed.
 * One JSON file. Pure Java; used on the UI thread.
 *
 * Review: "Again" shows the word again in a few minutes; "Good" and "Easy" set the next review with FSRS
 * (see {@link Fsrs}): when the chance of still knowing the word falls to 90%.
 */
final class Notebook {
    static final long MINUTE = 60_000L, DAY = 24 * 60 * MINUTE;
    static final int AGAIN = 0, GOOD = 1, EASY = 2;
    static final int SORT_NEWEST = 0, SORT_OLDEST = 1, SORT_AZ = 2, SORT_LEVEL = 3, SORT_HARDEST = 4, SORT_DUE = 5;

    static final class Card {
        String word, back, folder;
        Lang lang;
        boolean saved;
        long added, due;
        double interval;          // days
        int reps, lapses;
        /** FSRS memory state (see {@link Fsrs}): days until recall falls to 90%, 1…10, last answer's time. */
        double stability, difficulty;
        long last;
        /** A real sentence with the word (from the text it was saved from, or from Tatoeba) and its translation. */
        String example = "", exampleTr = "";
        /** The meaning is the page's, as it was saved from there: another one chosen there takes its place. */
        boolean paged;
        /**
         * What the star of a Persian word wrote on the card, letter for letter: "bank\nبانک", then "bench\nنیمکت" as lines
         * of their own. Only that is ever taken off again; all other text was there before, or is the learner's.
         */
        List<String> star = Collections.emptyList();

        String key() {
            return key(lang, word);
        }

        /**
         * A German word keeps the capital it was saved with (fragen, Fragen), in other texts case does not count.
         * {@link #get} knows the other spellings of a word (tisch, Tisch).
         */
        static String key(Lang l, String w) {
            String k = Text.key(w);
            if (l == Lang.DE && !k.isEmpty() && k.indexOf(' ') < 0 && capital(Text.clean(w))) k = first(k, true);
            return l.code + "|" + k;
        }

        boolean isNew() {
            return reps == 0;
        }
    }

    private final File file;
    private final List<String> folders = new ArrayList<>();
    private final Map<String, Card> cards = new LinkedHashMap<>();
    /** What was done each day (streak, weekly chart). */
    final Progress progress;
    /** The notebook of the learner's own words, whose days these cards count in (null: this is that one). */
    private final Notebook own;

    Notebook(File file) {
        this(file, null);
    }

    /**
     * Cards kept apart from the learner's own saved words {@code own} (My class: {@link ClassWords}), in a file of
     * their own: what is learned here counts in the same days (streak, charts), which are written with {@code own}.
     */
    Notebook(File file, Notebook own) {
        this.file = file;
        this.own = own;
        progress = own == null ? new Progress() : own.progress;
        load();
    }

    /** Every card, saved or only reviewed. */
    List<Card> all() {
        return new ArrayList<>(cards.values());
    }

    /** The card kept under exactly this key ({@link Card#key}), or null. */
    Card at(String key) {
        return cards.get(key);
    }

    /** A card moved here from another notebook as it is (its reviews, meaning, folder); not written: {@link #save}. */
    void put(Card c) {
        cards.put(c.key(), c);
        if (!c.folder.isEmpty() && !folders.contains(c.folder)) folders.add(c.folder);
    }

    /** Takes a card out as if it had never been here (moved to another notebook); not written: {@link #save}. */
    void drop(Card c) {
        cards.remove(c.key(), c);
        savedOn.remove(c.key());
    }

    /** Takes a folder out that no card is in any more; not written: {@link #save}. */
    void dropFolder(String name) {
        for (Card c : cards.values()) if (name.equals(c.folder)) return;
        folders.remove(name);
    }

    // ------------------------------------------------------------------ folders and saved words

    List<String> folders() {
        return Collections.unmodifiableList(folders);
    }

    boolean addFolder(String name) {
        String n = Text.clean(name);
        if (n.isEmpty()) return false;
        for (String f : folders) if (f.equalsIgnoreCase(n)) return false;
        folders.add(n);
        save();
        return true;
    }

    /** Renames a folder; returns the name it has now (null: nothing changed). */
    String renameFolder(String from, String to) {
        String n = Text.clean(to);
        int i = folders.indexOf(from);
        if (i < 0 || n.isEmpty() || n.equals(from)) return null;
        // to the name of another folder (in any case, as addFolder sees it): the two become one, under the
        // name typed now; only the case of this folder's own name changed ("work" → "Work"): renamed
        int j = -1;
        for (int k = 0; k < folders.size() && j < 0; k++) if (k != i && folders.get(k).equalsIgnoreCase(n)) j = k;
        if (j >= 0) {
            String other = folders.get(j);
            folders.set(j, n);
            folders.remove(i);
            for (Card c : cards.values()) if (other.equals(c.folder)) c.folder = n;
        } else {
            folders.set(i, n);
        }
        for (Card c : cards.values()) if (from.equals(c.folder)) c.folder = n;
        save();
        return n;
    }

    /**
     * Review's chosen scope ("folder:<name>", see Store.reviewScope) after the folder {@code from} was renamed
     * to {@code to}: the folder's new name, also when it was the other folder that the two became one under;
     * any other scope stays.
     */
    static String scopeAfterRename(String scope, String from, String to) {
        if (scope == null || to == null || !scope.startsWith("folder:")) return scope;
        String f = scope.substring(7);
        return f.equals(from) || f.equalsIgnoreCase(to) ? "folder:" + to : scope;
    }

    /** Review's scope after the folder {@code name} was deleted: all words when it was that folder. */
    static String scopeAfterDelete(String scope, String name) {
        return scope != null && scope.equals("folder:" + name) ? "" : scope;
    }

    /** Removes the folder; its words stay saved, without a folder. */
    void deleteFolder(String name) {
        folders.remove(name);
        for (Card c : cards.values()) if (name.equals(c.folder)) c.folder = "";
        save();
    }

    /**
     * The word's card; a German noun with its article and without it ("der Tisch", "Tisch") are one word, and the
     * card of either is found for both. Not a noun with another article: der See and die See are two, and a card See may
     * be either. Else the card an older version saved as it was typed (haus; "the dog", "Hilfe!"), for the word the page
     * shows now (Haus, dog, Hilfe), and the card "dog" for "the dog", which Recent may still have. Not another word with
     * the same letters: fragen, die Fragen.
     */
    Card get(Lang l, String word) {
        return find(l, word, false);
    }

    /**
     * As {@link #get}, but only a card that is surely this word's: for See not that of der See, which may be the lake alone.
     * What is saved, imported or read from a backup goes on such a card, else on one of its own.
     */
    Card strict(Lang l, String word) {
        return find(l, word, true);
    }

    /**
     * The card a word of the course is reviewed by. The course has one word where these letters are two here (Bitte, bitte;
     * Fragen, fragen), and an older version had one card for both: the one spelled the other way is the word's when it has a
     * meaning of the course's text {@code back}, else it is a word of its own.
     */
    Card taught(Lang l, String word, String back) {
        Card c = get(l, word);
        if (c != null || l != Lang.DE || back == null || SameLetters.two(word) || otherCase(word).equals(word)) return c;
        c = get(l, otherCase(word));
        if (c != null) for (String t : back.split("\n|" + TERMS)) if (!t.trim().isEmpty() && means(c, t.trim())) return c;
        return null;
    }

    private Card find(Lang l, String word, boolean strict) {
        Card c = own(l, word, strict);
        java.util.function.BiFunction<Lang, String, String> page = shown;
        String w = c != null || word == null || page == null || apart(l, word) ? "" : Text.clean(page.apply(l, Text.clean(word)));
        if (w.isEmpty() || w.indexOf(' ') >= 0) return c;
        // ("die Alte" is Alte, but not der Alte)
        strict |= !bareNoun(l, word).equals(Text.clean(word));
        c = own(l, w, strict);
        if (c != null || strict && l == Lang.DE && several(w)) return c;
        boolean noun = l == Lang.DE && capital(w);
        String k = Text.key(w);
        for (String a : l == Lang.EN ? TYPED_EN : noun ? TYPED_DE : TYPED) for (String m : MARKS) for (int big = 0; big < 2; big++) {
            if (a.isEmpty() && m.isEmpty() || big == 1 && (l != Lang.DE || !a.isEmpty())) continue;
            Card x = cards.get(l.code + "|" + a + (big == 1 ? first(k, true) : k) + m);
            String is = x == null ? "" : Text.clean(page.apply(l, x.word));
            if (x != null && Text.key(is).equals(k) && (l != Lang.DE || capital(is) == capital(w) || oneWord(w))) return x;
        }
        return null;
    }

    /** What the page shows for a text typed with an article or a mark ({@link Resolver#bare}); null until the dictionary is read. */
    static volatile java.util.function.BiFunction<Lang, String, String> shown;
    /** The word lists, which tell two words with the same letters from two spellings of one ({@link #oneWord}); null until they are read. */
    static volatile Resolver lists;
    /** The meanings a lookup's word has ({@link Lexicon#senses}), to know the words of the one chosen; null until the lists are read. */
    static volatile java.util.function.Function<Lookup, List<Senses.Option>> meanings;
    private static final String[] TYPED = {""}, TYPED_EN = {"", "the "}, TYPED_DE = {"", "ein ", "eine ", "der ", "die ", "das "};
    private static final String[] MARKS = {"", "!", "?", ".", "؟"};

    private static boolean capital(String w) {
        return !w.isEmpty() && Character.isUpperCase(w.charAt(0));
    }

    /** The word with its first letter as a capital, or small. */
    private static String first(String w, boolean big) {
        String a = w.substring(0, 1);
        return (big ? a.toUpperCase(Locale.ROOT) : a.toLowerCase(Locale.ROOT)) + w.substring(1);
    }

    /** One word with its first letter the other way (haus, Haus); a text of several words as it is. */
    static String otherCase(String word) {
        String w = Text.clean(word);
        return w.isEmpty() || w.indexOf(' ') >= 0 ? word : first(w, !capital(w));
    }

    /**
     * Whether a German word is the same with the other first letter: haus, typed so in an older version, is Haus, and Kaufen,
     * typed so, kaufen. Not where both are words: fragen (to ask) and Fragen (questions), sein and Sein, ei (oh) and Ei. A form
     * of a verb or an adjective that nobody means who types it small is no word: schule is Schule ({@link SmallNouns}).
     */
    static boolean oneWord(String word) {
        String small = first(word, false), big = first(word, true);
        Resolver r = lists;
        if (SameLetters.two(small)) return false;
        if (r == null) return true;
        if (r.deDict != null && r.deDict.exact(small) != null && r.deDict.exact(big) != null) return false;
        return r.germanCase(small).equals(big) || r.germanCase(big).equals(small)
                || r.deDict != null && r.deDict.exact(small) == null && big.equals(r.small.noun(small));
    }

    private Card own(Lang l, String word, boolean strict) {
        Card c = cards.get(Card.key(l, word));
        if (c != null || l != Lang.DE || word == null) return c;
        String w = Text.clean(word);
        int space = w.indexOf(' ');
        if (w.isEmpty()) return null;
        if (space < 0) {
            c = cards.get(Card.key(l, first(w, !capital(w))));
            if (c != null && oneWord(w)) return c;
            if (!capital(w) || strict && several(w)) return null;
            for (String a : ARTICLES) {
                c = cards.get(Card.key(l, a + w));
                if (c != null && !(strict && apart(l, c.word))) return c;
            }
            return null;
        }
        String bare = bareNoun(l, w);
        if (bare.equals(w) || apart(l, w)) return null;
        c = cards.get(Card.key(l, bare));
        if (c != null || lists == null) return c;
        // (das Schwimmen is not the card of schwimmen)
        c = cards.get(Card.key(l, first(bare, false)));
        return c != null && oneWord(bare) ? c : null;
    }

    /** Whether the noun is another word with another article (der See, die See), so that a card without one may be either. */
    static boolean several(String noun) {
        Resolver r = lists;
        return ShownNoun.several(noun, r == null ? null : r.nouns);
    }

    /** Whether a noun with this article is not simply the noun: {@link #several}, or der Alte beside die Alte, the one in the list. */
    private static boolean apart(Lang l, String word) {
        String bare = bareNoun(l, word), w = Text.clean(word);
        if (bare.equals(w)) return false;
        if (several(bare)) return true;
        Resolver r = lists;
        Nouns.Info n = r == null || r.nouns == null || !bare.endsWith("e") ? null : r.nouns.exact(bare);
        return n != null && n.noun.equals(bare) && !n.articles().contains(w.substring(0, 3).toLowerCase(Locale.ROOT))
                && r.adjectiveBase(first(bare, false)) != null;
    }

    private static final String[] ARTICLES = {"der ", "die ", "das "};

    /** "Tisch" for "der Tisch" (one word), any other text as it is. */
    static String bareNoun(Lang l, String word) {
        String w = Text.clean(word == null ? "" : word);
        if (l != Lang.DE || w.length() < 5 || w.charAt(3) != ' ' || w.indexOf(' ', 4) >= 0 || !Character.isUpperCase(w.charAt(4))) return w;
        String a = w.substring(0, 3);
        return a.equalsIgnoreCase("der") || a.equalsIgnoreCase("die") || a.equalsIgnoreCase("das") ? w.substring(4) : w;
    }

    /** The key a word has here: its card's own ("Tisch" for "der Tisch" when Tisch is the card), else the word's (one for haus, Haus). */
    private String keyOf(Lang l, String word) {
        Card c = get(l, word);
        String w = c != null || l != Lang.DE ? "" : Text.clean(word);
        return c != null ? c.key() : Card.key(l, !w.isEmpty() && w.indexOf(' ') < 0 && oneWord(w) ? first(w, true) : word);
    }

    boolean isSaved(Lang l, String word) {
        Card c = get(l, word);
        return c != null && c.saved;
    }

    /** Whether the word itself is saved ({@link #strict}): not See by the card of der See. */
    boolean keeps(Lang l, String word) {
        Card c = strict(l, word);
        return c != null && c.saved;
    }

    /**
     * Saves what the star of a page stands for. A word that has a card already (reviewed, or taken off before) gets that
     * one back with the text it had; a Persian word's meaning comes to it when it is not there.
     */
    Card savePage(SaveAs as, String folder, long now) {
        Card c = card(as);
        // (polen, saved so with the learner's own text, for لهستان: the card of the word all the same, which gets the meaning)
        if (c == null || as.persian.isEmpty()) c = strict(as.lang, as.word);
        boolean fresh = c == null || c.back.trim().isEmpty() || c.paged && c.star.isEmpty() && as.persian.isEmpty();
        if (fresh) {
            c = cardFor(as.lang, c == null ? as.word : c.word, as.back, now);
            c.paged = true;
            if (!as.persian.isEmpty()) c.star = Collections.singletonList(as.back);
        } else if (!means(c, as.persian.isEmpty() ? WordQuiz.shown(as.back).split(TERMS)[0] : as.persian)) {
            add(c, as.back);                    // (the page's meaning now, on a card that has another one)
        }
        // (a star has no folder to give: a word saved before, for another meaning, stays in its own)
        return keep(c, c.saved && folder.isEmpty() ? c.folder : folder, now);
    }

    /**
     * The card the star of a lookup stands for, saved or not; null for none. A noun that is another word with another article
     * has a card for each: one without an article is its card only when it has this meaning.
     */
    private Card card(SaveAs as) {
        Card c = get(as.lang, as.word);
        if (as.persian.isEmpty()) {
            // (die Alte before der Alte, which the page of Alte is not about)
            Card own = strict(as.lang, as.word);
            return own == null ? c : own;
        }
        if (as.lang != Lang.DE) return c;
        String bare = bareNoun(Lang.DE, as.word);
        if (!several(bare) && !apart(as.lang, as.word) || c != null && Card.key(c.lang, c.word).equals(Card.key(as.lang, as.word))) return c;
        for (String w : new String[]{bare, first(bare, false), ARTICLES[0] + bare, ARTICLES[1] + bare, ARTICLES[2] + bare}) {
            // (die See has its own article: der See is another word, whatever its card says)
            if (!bare.equals(as.word) && w.indexOf(' ') > 0) continue;
            c = cards.get(Card.key(Lang.DE, w));
            if (c != null && means(c, as.persian) && (capital(w) || w.indexOf(' ') > 0 || oneWord(bare))) return c;
        }
        return null;
    }

    /**
     * Whether the star of a lookup is on: its word is saved and, for a Persian text, with this meaning. Bank saved for
     * بانک is not yet saved for نیمکت.
     */
    boolean has(SaveAs as) {
        Card c = card(as);
        return c != null && c.saved && (as.persian.isEmpty() || means(c, as.persian));
    }

    /** Whether the word of a lookup is saved, but not with this meaning yet: its star adds it ({@link #addMeaning}). */
    boolean lacks(SaveAs as) {
        Card c = card(as);
        return c != null && c.saved && !as.persian.isEmpty() && !means(c, as.persian);
    }

    /**
     * Another meaning for a saved word, in lines of its own under what its card has: "bank / بانک / bench / نیمکت". The
     * text that was there stays letter for letter, as do its reviews, folder and example.
     */
    void addMeaning(SaveAs as) {
        if (!lacks(as)) return;
        add(card(as), as.back);
        save();
    }

    private static void add(Card c, String lines) {
        c.back = c.back.isEmpty() ? lines : c.back + "\n" + lines;
        List<String> all = new ArrayList<>(c.star);
        all.remove(lines);
        all.add(lines);
        c.star = all;
    }

    /** Where the lines stand on a card's back, just as the star wrote them (the last place); -1: not any more. */
    private static int at(String back, String lines) {
        return ("\n" + back + "\n").lastIndexOf("\n" + lines + "\n");
    }

    /** The back without the lines, and as it was before they came. */
    private static String without(String back, String lines) {
        int i = at(back, lines), end = i + lines.length();
        if (i < 0) return back;
        return i > 0 ? back.substring(0, i - 1) + back.substring(end) : end < back.length() ? back.substring(end + 1) : "";
    }

    /** What stands on a card besides the star's lines: the page's own text, or the learner's. */
    static String rest(Card c) {
        String b = c.back;
        for (String lines : c.star) b = without(b, lines);
        return b;
    }

    /** The meaning a card is asked by: its own text comes before what the star added later. */
    static String asked(Card c) {
        String own = c.star.isEmpty() ? c.back : rest(c);
        return own.trim().isEmpty() ? c.back : own;
    }

    /** One list of terms on a line of a card's back; {@link #PARTS} also takes brackets and "=" apart, as learners write them. */
    private static final String TERMS = "[,;/\u060C\u061B]", PARTS = "[,;/\u060C\u061B()=:\u00B7|]";

    /** Persian as the dictionary finds it: این طور is این‌طور, قبلا is قبلاً, اخر is آخر. Other texts by their letters. */
    static String plain(String s) {
        return Text.hasPersian(s) ? Dict.persianKey(s).replace(" ", "").replace('آ', 'ا').toLowerCase(Locale.ROOT) : Text.key(s);
    }

    /** Whether the card has this Persian meaning: on a line of its own, or as one of a list. */
    static boolean means(Card c, String persian) {
        String p = plain(persian);
        for (String lines : c.star) if (at(c.back, lines) >= 0 && saysLast(lines, p)) return true;
        for (String line : c.back.split("\n")) {
            if (plain(line).equals(p)) return true;
            if (Text.hasPersian(line)) for (String ends : new String[]{TERMS, PARTS}) for (String t : line.split(ends)) if (plain(t).equals(p)) return true;
        }
        return false;
    }

    /** Whether the star's lines are the ones of this Persian text ({@code p}: {@link #plain}), which stands last. */
    private static boolean saysLast(String lines, String p) {
        for (int i = -1; ; ) {
            if (plain(lines.substring(i + 1)).equals(p)) return true;
            i = lines.indexOf('\n', i + 1);
            if (i < 0) return false;
        }
    }

    /** The lines the star of this lookup added, when they still stand on the card as it wrote them; else null. */
    private static String linesOf(Card c, SaveAs as) {
        for (String lines : c.star)
            if (at(c.back, lines) >= 0 && (as.persian.isEmpty() ? lines.equals(as.back) : saysLast(lines, plain(as.persian)))) return lines;
        return null;
    }

    /** What a tap on a star that is on does: takes the word off, or its meaning; or asks, with or without the meaning to choose. */
    enum Off { WORD, MEANING, ASK, ASK_WORD }

    /**
     * The word goes at once only when its card has nothing but the meaning of this lookup. Another meaning, or text of the
     * learner: the learner is asked. The meaning can be taken off alone when the star itself wrote it.
     */
    Off off(SaveAs as) {
        Card c = card(as);
        if (c == null || c.back.trim().isEmpty() || plain(c.back).equals(plain(as.back))) {
            // (a word saved without a meaning, which the star gave it: it stays, as it was)
            return c != null && !c.paged && linesOf(c, as) != null && rest(c).trim().isEmpty() ? Off.MEANING : Off.WORD;
        }
        List<String> stars = new ArrayList<>();
        for (String lines : c.star) if (at(c.back, lines) >= 0) stars.add(lines);
        boolean bare = rest(c).trim().isEmpty();
        if (as.persian.isEmpty()) return c.paged && (stars.isEmpty() || bare && stars.size() == 1) ? Off.WORD : Off.ASK_WORD;
        if (linesOf(c, as) != null) return !bare ? Off.ASK : stars.size() > 1 ? Off.ASK : c.paged ? Off.WORD : Off.MEANING;
        // the page's own text with this one Persian meaning, or the Persian alone
        String fa = "";
        for (String line : c.back.split("\n")) if (Text.hasPersian(line)) fa += line;
        return plain(fa).equals(plain(as.persian)) && (c.paged && stars.isEmpty() || fa.equals(c.back)) ? Off.WORD : Off.ASK_WORD;
    }

    /** What {@link #takeMeaning} did, for {@link #giveBack}. */
    static final class Meaning {
        final Card card;
        private final String before, after;
        private final List<String> star;

        Meaning(Card card, String before, List<String> star, String after) {
            this.card = card;
            this.before = before;
            this.star = star;
            this.after = after;
        }
    }

    /**
     * Takes the lines off that the star of this lookup added; all else on the card stays letter for letter. Null, and nothing
     * done, when they do not stand there as they were added (edited by hand): nothing is guessed.
     */
    Meaning takeMeaning(SaveAs as) {
        Card c = card(as);
        String lines = c == null || !c.saved ? null : linesOf(c, as);
        if (lines == null) return null;
        Meaning m = new Meaning(c, c.back, c.star, without(c.back, lines));
        List<String> left = new ArrayList<>(c.star);
        left.remove(lines);
        c.back = m.after;
        c.star = left;
        save();
        return m;
    }

    /** Undoes {@link #takeMeaning}; not (false) when the card was removed or its meaning changed meanwhile. */
    boolean giveBack(Meaning m) {
        if (cards.get(m.card.key()) != m.card || !m.card.back.equals(m.after)) return false;
        m.card.back = m.before;
        m.card.star = m.star;
        save();
        return true;
    }

    /**
     * The whole word of a star taken off, for {@link #undoRemove}. A card that stays for its reviews says again what it said
     * before the star added this lookup's meaning.
     */
    Removed remove(SaveAs as, long now) {
        Card c = card(as);
        if (c == null) return null;
        String lines = linesOf(c, as), before = c.back;
        List<String> star = c.star;
        Removed r = remove(c, now);
        if (lines != null && !without(before, lines).trim().isEmpty()) {
            List<String> left = new ArrayList<>(star);
            left.remove(lines);
            c.back = without(before, lines);
            c.star = left;
        }
        r.text = new Meaning(c, before, star, c.back);
        save();
        return r;
    }

    /**
     * Another meaning was chosen for a saved word on its page: the card asks that one from now on, its reviews and
     * folder stay, and so do several meanings the learner added with the star. Not when the learner wrote the meaning, or
     * it came with the word from elsewhere (a lesson, an import): then the card has none of the page's own ({@code shown}:
     * the one the page had until now).
     */
    boolean choose(Lang l, String word, String shown, String back) {
        Card c = get(l, word);
        if (c == null || !c.saved || back.isEmpty() || back.equals(c.back)) return false;
        String own = rest(c), fa = WordQuiz.shown(back);
        if (!c.paged && !own.trim().isEmpty() && !own.equals(shown)) return false;
        List<String> stars = new ArrayList<>();
        for (String lines : c.star) if (at(c.back, lines) >= 0) stars.add(lines);
        if (own.trim().isEmpty() && stars.size() == 1) stars.clear();            // its one meaning: the chosen one instead
        for (String lines : stars) if (saysLast(lines, plain(fa)) || saysLast(lines, plain(fa.split(TERMS)[0]))) return false;
        c.back = stars.isEmpty() ? back : back + "\n" + String.join("\n", stars);
        c.star = stars;
        c.paged = true;
        save();
        return true;
    }

    /** Saves (or updates) a word with its translation summary in a folder ("" = no folder). */
    Card save(Lang l, String word, String back, String folder, long now) {
        Card c = cardFor(l, word, back, now);
        // (a noun typed small keeps the capital its card has)
        if (l != Lang.DE || capital(Text.clean(word)) || !capital(c.word)) respell(c, word);
        return keep(c, folder, now);
    }

    /** The card saved, in the folder; a word that was not saved counts as a new one of today. */
    private Card keep(Card c, String folder, long now) {
        if (!c.saved) {
            progress.add(now, Progress.SAVED, 1);
            savedOn.put(c.key(), Progress.day(now));
        }
        c.saved = true;
        c.folder = folderFor(folder);
        if (!c.folder.isEmpty() && !folders.contains(c.folder)) folders.add(c.folder);
        save();
        return c;
    }

    /** The spelling chosen now ("Tisch", not an earlier "tisch"); with or without the article a card stays as it is. */
    private void respell(Card c, String word) {
        String w = Text.clean(word), old = c.key();
        if (!Text.key(w).equals(Text.key(c.word)) || w.equals(c.word)) return;
        cards.remove(old);
        c.word = w;
        cards.put(c.key(), c);
        Long on = savedOn.remove(old);
        if (on != null) savedOn.put(c.key(), on);
    }

    /**
     * Moves the card of {@code from} to the spelling {@code to} ("Leben" → "das Leben"), with its review progress,
     * folder and meaning, when {@code to} has no card yet; {@code write}: the file is written now. Returns whether
     * it moved.
     */
    boolean rename(Lang l, String from, String to, boolean write) {
        Card c = cards.get(Card.key(l, from));
        String k = Card.key(l, to);
        if (c == null || Text.clean(to).isEmpty() || cards.containsKey(k)) return false;
        String old = c.key();
        cards.remove(old);
        c.word = Text.clean(to);
        cards.put(k, c);
        Long on = savedOn.remove(old);
        if (on != null) savedOn.put(k, on);
        if (write) save();
        return true;
    }

    /**
     * Makes the cards of {@code from} and {@code into}, two spellings of one word ("Leben" and "das Leben"), one card
     * under {@code into}: the review progress of the one reviewed more, saved when either was, with the saved one's
     * folder, the meaning of {@code into} with what the other one has besides ({@link #join}), and its example. Only
     * {@link #rename} when {@code into} has no card. {@code write}: the file is written now. Returns whether anything
     * changed.
     */
    boolean merge(Lang l, String from, String into, boolean write) {
        Card a = cards.get(Card.key(l, from)), b = cards.get(Card.key(l, into));
        if (a == null || a == b) return false;
        if (b == null) return rename(l, from, into, write);
        Card keep = a.reps > b.reps ? a : b, other = keep == a ? b : a;
        String folder = b.saved || !a.saved ? (b.folder.isEmpty() ? a.folder : b.folder) : a.folder;
        Card both = new Card();
        both.back = "";
        join(both, b);
        join(both, a);
        String example = !b.example.isEmpty() ? b.example : a.example, exampleTr = !b.example.isEmpty() ? b.exampleTr : a.exampleTr;
        boolean saved = a.saved || b.saved;
        Long onA = savedOn.remove(a.key()), onB = savedOn.remove(b.key());
        cards.remove(a.key());
        cards.remove(b.key());
        keep.word = Text.clean(into);
        keep.saved = saved;
        keep.folder = folder == null ? "" : folder;
        keep.back = both.back;
        keep.paged = both.paged;
        keep.star = both.star;
        keep.example = example;
        keep.exampleTr = exampleTr;
        keep.added = Math.min(keep.added, other.added);
        cards.put(keep.key(), keep);
        if (onB != null || onA != null) savedOn.put(keep.key(), onB != null ? onB : onA);
        if (write) save();
        return true;
    }

    /** The day each word was saved on in this run of the app (counted as a new word that day). */
    private final java.util.Map<String, Long> savedOn = new java.util.HashMap<>();

    /** A word answered wrong in a drill that counts as right after all ("My order is right too"). */
    void rightAfterAll(long now) {
        progress.add(now, Progress.PRACTICE_RIGHT, 1);
        save();
    }

    void unsave(Lang l, String word) {
        remove(l, word, System.currentTimeMillis());
    }

    /**
     * What {@link #remove} did to one word, so that Undo ({@link #undoRemove}) puts back exactly that: the same
     * card (its review progress, date, folder) and the day's count only if it was taken from it.
     */
    static final class Removed {
        final Card card;
        final boolean wasSaved, uncounted, dropped;
        final String folder;
        final Long savedOnDay;
        final long at;
        private Meaning text;                   // what the card said, when the star took its meaning off with the word

        Removed(Card card, boolean wasSaved, boolean uncounted, boolean dropped, Long savedOnDay, long at) {
            this.card = card;
            this.wasSaved = wasSaved;
            this.uncounted = uncounted;
            this.dropped = dropped;
            this.folder = card.folder;
            this.savedOnDay = savedOnDay;
            this.at = at;
        }
    }

    /** As {@link #unsave}; returns what was done (null: the word was not there), for {@link #undoRemove}. */
    Removed remove(Lang l, String word, long now) {
        return remove(l, word, now, true);
    }

    /** Several words removed (selected in Saved words), the file written once; for {@link #undoRemoveAll}. */
    List<Removed> removeAll(List<Card> words, long now) {
        List<Removed> out = new ArrayList<>();
        for (Card c : words) {
            if (!c.saved) continue;                   // only saved words (as moveAll)
            Removed r = remove(c.lang, c.word, now, false);
            if (r != null) out.add(r);
        }
        save();
        return out;
    }

    /** Undoes {@link #removeAll}, the file written once. */
    void undoRemoveAll(List<Removed> removed) {
        for (Removed r : removed) undoRemove(r, false);
        save();
    }

    /** Several saved words moved to {@code folder} ("" none), the file written once; returns how many. */
    int moveAll(List<Card> words, String folder) {
        String f = folderFor(folder == null ? "" : Text.clean(folder));
        int n = 0;
        for (Card w : words) {
            Card c = get(w.lang, w.word);
            if (c == null || !c.saved) continue;
            c.folder = f;
            n++;
        }
        if (!f.isEmpty() && !folders.contains(f)) folders.add(f);
        save();
        return n;
    }

    /** The meaning of a saved word, as the learner wrote it (a wrong or empty one put right). */
    boolean editBack(Lang l, String word, String back) {
        Card c = get(l, word);
        String b = back == null ? "" : back.trim();
        if (c == null || b.isEmpty() || b.equals(c.back)) return false;
        c.back = b;
        // the star's lines that the learner left as they were can still be taken off alone
        List<String> left = new ArrayList<>();
        for (String lines : c.star) if (at(b, lines) >= 0) left.add(lines);
        c.star = left;
        c.paged = !left.isEmpty() && rest(c).trim().isEmpty();
        save();
        return true;
    }

    private Removed remove(Lang l, String word, long now, boolean write) {
        Card c = get(l, word);
        if (c == null) return null;
        Removed r = remove(c, now);
        if (write) save();
        return r;
    }

    private Removed remove(Card c, long now) {
        // a word saved today and taken back is no new word of today (a star tapped twice counts once at most)
        long today = Progress.day(now);
        Long on = savedOn.remove(c.key());
        boolean countedToday = on != null ? on == today : c.reps == 0 && Progress.day(c.added) == today;
        boolean uncounted = c.saved && countedToday && progress.on(today, Progress.SAVED) > 0;
        if (uncounted) progress.add(now, Progress.SAVED, -1);
        Removed r = new Removed(c, c.saved, uncounted, c.reps == 0, on, now);
        c.saved = false;
        if (c.reps == 0) cards.remove(c.key());
        return r;
    }

    /**
     * Undoes {@link #remove}: the word is saved again as it was, without counting it as a new word a second
     * time (an old word was never taken from today's count; a word of today gets back the one taken).
     */
    void undoRemove(Removed r) {
        undoRemove(r, true);
    }

    private void undoRemove(Removed r, boolean write) {
        if (r == null) return;
        Card c = r.card;
        Card now = cards.get(c.key());
        // saved again meanwhile (another screen, an import): that save stands and was counted itself
        if (now != null && now.saved) return;
        if (now != null && now != c) {
            if (r.wasSaved) {
                now.saved = true;
                now.folder = r.folder;
            }
        } else {
            if (now == null) cards.put(c.key(), c);
            c.saved = r.wasSaved;
            c.folder = r.folder;
            if (r.text != null && c.back.equals(r.text.after)) {
                c.back = r.text.before;
                c.star = r.text.star;
            }
            now = c;
        }
        if (now.saved && !now.folder.isEmpty() && !folders.contains(now.folder)) folders.add(now.folder);
        if (r.uncounted) progress.add(r.at, Progress.SAVED, 1);
        if (r.savedOnDay != null) savedOn.put(c.key(), r.savedOnDay);
        if (write) save();
    }

    private Card cardFor(Lang l, String word, String back, long now) {
        Card c = strict(l, word);
        if (c == null) {
            c = new Card();
            c.lang = l;
            c.word = Text.clean(word);
            c.folder = "";
            c.added = now;
            c.due = now;
            cards.put(c.key(), c);
        }
        if (back != null && !back.isEmpty()) {
            c.back = back;
            c.paged = false;
            c.star = Collections.emptyList();
        }
        if (c.back == null) c.back = "";
        return c;
    }

    /** Saved words, newest first; {@code folder} null = all, "" = without a folder. */
    List<Card> saved(String folder) {
        List<Card> out = new ArrayList<>();
        for (Card c : cards.values()) if (c.saved && (folder == null || folder.equals(c.folder))) out.add(c);
        out.sort((a, b) -> Long.compare(b.added, a.added));
        return out;
    }

    /** Words whose spelling or translation contains the search (any case; "mude" finds "müde"). */
    static List<Card> filter(List<Card> in, String query) {
        String q = fold(Text.clean(query));
        if (q.isEmpty()) return new ArrayList<>(in);
        List<Card> out = new ArrayList<>();
        for (Card c : in) if (fold(c.word).contains(q) || fold(c.back).contains(q)) out.add(c);
        return out;
    }

    static String fold(String s) {
        String x = Text.unifyPersian(s == null ? "" : s).toLowerCase(Locale.ROOT).replace("\u200C", "");
        return x.replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss");
    }

    /** Sorts saved words; {@code level} gives a word's level ("B1") or null, for {@link #SORT_LEVEL}. */
    static void sort(List<Card> list, int mode, java.util.function.Function<Card, String> level) {
        java.util.Comparator<Card> newest = (a, b) -> Long.compare(b.added, a.added);
        // the folded spelling and the level of each word worked out once, not in every comparison (a list of
        // thousands is compared some 60 000 times: the level lookup each time took long on a phone)
        Map<Card, String> folded = new java.util.IdentityHashMap<>();
        java.util.Comparator<Card> az = (a, b) -> {
            int c = folded.computeIfAbsent(a, x -> fold(x.word)).compareTo(folded.computeIfAbsent(b, x -> fold(x.word)));
            return c != 0 ? c : a.word.compareTo(b.word);
        };
        switch (mode) {
            case SORT_OLDEST: list.sort((a, b) -> Long.compare(a.added, b.added)); break;
            case SORT_AZ: list.sort(az); break;
            case SORT_LEVEL:
                Map<Card, String> levels = new java.util.IdentityHashMap<>();
                for (Card c : list) levels.put(c, level.apply(c));
                list.sort((a, b) -> {
                    String la = levels.get(a), lb = levels.get(b);
                    int c = (la == null ? "Z" : la).compareTo(lb == null ? "Z" : lb);   // words without a level last
                    return c != 0 ? c : az.compare(a, b);
                });
                break;
            case SORT_HARDEST:
                list.sort((a, b) -> {
                    int c = Integer.compare(b.lapses, a.lapses);
                    return c != 0 ? c : newest.compare(a, b);
                });
                break;
            case SORT_DUE: list.sort((a, b) -> Long.compare(a.due, b.due)); break;
            default: list.sort(newest);
        }
    }

    /** Saves several words at once (one file write); words already saved keep their folder. Returns how many are new. */
    int saveAll(Lang l, List<String> words, java.util.function.Function<String, String> back, String folder, long now) {
        int added = saveAll(l, words, back, folder, now, false);
        save();
        return added;
    }

    /** As {@link #saveAll(Lang, List, java.util.function.Function, String, long)}; the file is written only if {@code write}. */
    int saveAll(Lang l, List<String> words, java.util.function.Function<String, String> back, String folder, long now,
                boolean write) {
        folder = folderFor(folder);
        int added = 0;
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            if (keeps(l, w)) continue;
            Card c = cardFor(l, w, back.apply(w), now - i);       // keeps the text's order among "newest first"
            respell(c, w);
            c.saved = true;
            c.folder = folder;
            // each is a new word of today, as a word saved alone (the streak and the week's goal count it)
            progress.add(now, Progress.SAVED, 1);
            savedOn.put(c.key(), Progress.day(now));
            added++;
        }
        if (!folder.isEmpty() && !folders.contains(folder)) folders.add(folder);
        changes++;
        if (write) save();
        return added;
    }

    /** Sets the translation of a saved word (filled in later, when it was saved without one). */
    void setBack(Lang l, String word, String back) {
        Card c = get(l, word);
        if (c == null || back == null || back.isEmpty()) return;
        c.back = back;
        save();
    }

    /**
     * Gives the cards of {@code l} other translations: {@code of} gets the word or sentence with its meaning, and the
     * example with its translation, and says the new one (null: it stays). All else on the card stays as it is: the
     * word, the folder, its reviews. Saved when something changed; how many cards it was.
     */
    int retranslate(Lang l, java.util.function.BinaryOperator<String> of) {
        int n = 0;
        for (Card c : cards.values()) {
            if (c.lang != l) continue;
            String back = c.back.isEmpty() ? null : of.apply(c.word, c.back);
            String tr = c.example.isEmpty() || c.exampleTr.isEmpty() ? null : of.apply(c.example, c.exampleTr);
            if (back != null) c.back = back;
            if (tr != null) c.exampleTr = tr;
            if (back != null || tr != null) n++;
        }
        if (n > 0) save();
        return n;
    }

    /** A sentence with the word (from Tatoeba, or the text it was saved from) and its translation, kept. */
    void setExample(Card c, String sentence, String translation) {
        if (c == null || sentence == null || sentence.trim().isEmpty()) return;
        c.example = sentence.trim();
        c.exampleTr = translation == null ? "" : translation.trim();
        if (cards.get(c.key()) == c) save();            // a recent word's card is kept once it is answered
    }

    /** Saved words that still have no translation. */
    /** The cards whose text no star of a Persian word wrote, for {@link CardMeanings}. */
    List<Card> withoutStar() {
        List<Card> out = new ArrayList<>();
        for (Card c : cards.values()) if (c.star.isEmpty() && !c.back.trim().isEmpty()) out.add(c);
        return out;
    }

    /**
     * Saved sentences whose meaning is only the title of the lesson they were written in (as versions before 2.02
     * saved them): the title is taken away, so that they get their translation (Backfill). Returns how many.
     */
    int dropTitles(java.util.Collection<String> titles) {
        int n = 0;
        for (Card c : cards.values()) {
            if (!c.saved || !ReviewModes.sentence(c.word) || !titles.contains(c.back)) continue;
            c.back = "";
            n++;
        }
        if (n > 0) save();
        return n;
    }

    List<Card> withoutBack() {
        List<Card> out = new ArrayList<>();
        for (Card c : cards.values()) if (c.saved && c.back.isEmpty()) out.add(c);
        return out;
    }

    /** Number of saved words and of words with review progress. */
    int size() {
        return cards.size();
    }

    /**
     * Adds a backup's words: missing words are added, a word both have keeps the one with more review
     * progress and the meanings of both ({@link #join}), and is saved when either is. Two spellings become one card only
     * where they are surely one word and the backup has not both. Returns the number of words that are saved now and were not
     * before (the review progress of words that were only looked up is merged too, but not counted).
     */
    int merge(String json) {
        Notebook other = new Notebook(null);
        other.read(json);
        int added = 0;
        // folders as addFolder sees them, whatever the case: "work" of the backup goes into the "Work" here
        Map<String, String> sameFolder = new HashMap<>();
        for (String f : other.folders) {
            String have = folderNamed(f);
            if (have == null) folders.add(f);
            else if (!have.equals(f)) sameFolder.put(f, have);
        }
        progress.merge(other.progress);             // the days learned (streak, charts)
        java.util.Set<String> here = new java.util.HashSet<>(cards.keySet());
        for (Card o : other.cards.values()) {
            String mapped = sameFolder.get(o.folder);
            if (mapped == null && !o.folder.isEmpty() && !folders.contains(o.folder)) mapped = folderNamed(o.folder);
            if (mapped != null) o.folder = mapped;
            Card c = cards.get(o.key());
            // (before the word lists are read nothing tells whether two spellings are one word: two cards then)
            if (c == null && (o.lang != Lang.DE || lists != null)) c = strict(o.lang, o.word);
            if (c != null && !c.key().equals(o.key()) && (!here.contains(c.key()) || other.cards.containsKey(c.key()))) c = null;
            if (c == null) {
                cards.put(o.key(), o);
                if (o.saved) added++;
                continue;
            }
            if (o.saved && !c.saved) added++;
            unite(c, o);
        }
        save();
        return added;
    }

    /** Two cards of one word, read from two files, as one ({@code c}): nothing that is on either gets lost. */
    static void unite(Card c, Card o) {
        if (o.reps > c.reps) {
            c.due = o.due;
            c.interval = o.interval;
            c.reps = o.reps;
            c.lapses = o.lapses;
            c.stability = o.stability;
            c.difficulty = o.difficulty;
            c.last = o.last;
        }
        if (o.saved && !c.saved) {
            c.saved = true;
            c.folder = o.folder;
        }
        join(c, o);
        if (c.example.isEmpty()) {
            c.example = o.example;
            c.exampleTr = o.exampleTr;
        }
        if (c.folder.isEmpty() && c.saved) c.folder = o.folder;
        if (o.added > 0 && (c.added == 0 || o.added < c.added)) c.added = o.added;
    }

    /** The meanings of {@code o} come to {@code c}, a card of the same word: those it has not yet, in lines of their own. */
    private static void join(Card c, Card o) {
        String theirs = o.back == null ? "" : o.back;
        if (c.back.trim().isEmpty() || c.paged && within(c.back, theirs) && !c.back.equals(theirs)) {
            // (the page's own text, all of which the other one has too)
            if (theirs.trim().isEmpty()) return;
            c.back = theirs;
            c.paged = o.paged;
            c.star = o.star;
            return;
        }
        if (c.back.equals(theirs) && c.star.isEmpty() && !c.paged) {
            // (what the star wrote, which a round through an older version forgets)
            c.star = o.star;
            c.paged = o.paged;
        }
        if (within(theirs, c.back)) return;
        for (String lines : o.star)
            if (at(theirs, lines) >= 0 && !within(lines.substring(lines.lastIndexOf('\n') + 1), c.back)) add(c, lines);
        for (String line : theirs.split("\n")) if (!within(line, c.back)) {
            c.back += "\n" + line;
            c.paged &= o.paged;
        }
    }

    /** Whether every term of the text stands on the other one. */
    private static boolean within(String text, String on) {
        java.util.Set<String> has = new java.util.HashSet<>();
        for (String line : on.split("\n")) {
            has.add(plain(line));
            for (String t : line.split(TERMS)) has.add(plain(t));
        }
        for (String line : text.split("\n")) if (!has.contains(plain(line)))
            for (String t : line.split(TERMS)) if (!t.trim().isEmpty() && !has.contains(plain(t))) return false;
        return true;
    }

    /** A copy of what a card says, for {@link #sayAgain}. */
    static Card said(Card c) {
        Card x = new Card();
        x.lang = c.lang;
        x.word = c.word;
        x.back = c.back;
        x.example = c.example;
        x.exampleTr = c.exampleTr;
        x.paged = c.paged;
        x.star = c.star;
        return x;
    }

    /** The card says again what it said before ({@link #said}); not when it is another word by now. */
    void sayAgain(Card c, Card before) {
        if (cards.get(c.key()) != c || !Text.key(c.word).equals(Text.key(before.word))) return;
        respell(c, before.word);
        c.back = before.back;
        c.example = before.example;
        c.exampleTr = before.exampleTr;
        c.paged = before.paged;
        c.star = before.star;
    }

    /** The folder of this name in any case ("work" finds "Work"); null when there is none. */
    private String folderNamed(String name) {
        for (String f : folders) if (f.equalsIgnoreCase(name)) return f;
        return null;
    }

    /** The folder a word goes into: one that is there in another case ("reise" for "Reise"), else the name as given. */
    private String folderFor(String name) {
        if (name == null || name.isEmpty()) return "";
        String have = folders.contains(name) ? name : folderNamed(name);
        return have == null ? name : have;
    }

    /** The number of saved words of a folder (as {@code saved(folder).size()}, without making and sorting the list). */
    int count(String folder) {
        int n = 0;
        for (Card c : cards.values()) if (c.saved && (folder == null || folder.equals(c.folder))) n++;
        return n;
    }

    /**
     * The number of saved words of each folder ("" = without a folder), in one pass: {@link #count} of every
     * folder chip at once. A folder without saved words is not in the map.
     */
    Map<String, Integer> countsByFolder() {
        Map<String, Integer> out = new HashMap<>();
        for (Card c : cards.values()) if (c.saved) out.merge(c.folder, 1, Integer::sum);
        return out;
    }

    // ------------------------------------------------------------------ review

    // ------------------------------------------------------------------ hard words, forecast

    /**
     * A saved word answered "Again" this many times is a hard word (a "leech" in Anki): it keeps slipping, and
     * seeing it in sentences helps more than one more card. Its schedule stays as it is; it is only shown.
     */
    static final int HARD_LAPSES = 4;

    /** A saved word that keeps slipping ({@link #HARD_LAPSES}). */
    static boolean hard(Card c) {
        return c != null && c.saved && c.lapses >= HARD_LAPSES;
    }

    /** The hard words of a folder ({@code null}: all, "": without a folder), the hardest first. */
    List<Card> hardWords(String folder) {
        List<Card> out = new ArrayList<>();
        for (Card c : saved(folder)) if (hard(c)) out.add(c);
        out.sort((a, b) -> a.lapses != b.lapses ? Integer.compare(b.lapses, a.lapses) : a.word.compareToIgnoreCase(b.word));
        return out;
    }

    /**
     * The review of hard words only: those due by {@code now} ({@code Long.MAX_VALUE}: all of them), oldest due
     * first, at most {@code max}. Words without a translation are left out, as in {@link #due}: they have no back.
     */
    List<Card> hardDue(String folder, long now, int max) {
        List<Card> out = new ArrayList<>();
        for (Card c : hardWords(folder)) if (c.due <= now && !c.back.isEmpty()) out.add(c);
        out.sort((a, b) -> Long.compare(a.due, b.due));
        return out.size() > max ? new ArrayList<>(out.subList(0, Math.max(0, max))) : out;
    }

    /**
     * The first day of a {@link #forecast} with words to review: {count, day} (day 0: later today, 1: tomorrow),
     * or {0, -1} when none of its days has any.
     */
    static int[] nextUp(int[] forecast) {
        for (int d = 0; d < forecast.length; d++) if (forecast[d] > 0) return new int[]{forecast[d], d};
        return new int[]{0, -1};
    }

    /** The sum of a {@link #forecast} ("Next 7 days" on Progress: today and the six days after it). */
    static int total(int[] forecast) {
        int n = 0;
        for (int v : forecast) n += v;
        return n;
    }

    /**
     * How many saved words come up for review on each of the next {@code days} days: [0] is today (until the
     * end of the day, overdue words included), [1] tomorrow and so on, by the phone's days ({@link Progress#day})
     * as the review itself counts them. Words without a translation are never reviewed, so not counted.
     */
    int[] forecast(long now, int days) {
        return forecast(null, null, now, days);
    }

    /**
     * As above, only the words a review of {@code folder} ({@code null}: all) and {@code lang} ({@code null}: all
     * languages) shows: "Next: 5 later today, 12 tomorrow" at the end of a review that has nothing left.
     */
    int[] forecast(String folder, Lang lang, long now, int days) {
        return forecast(folder, lang, null, now, days);
    }

    /**
     * As above, with the recent lookups a review takes ({@code recent}, as for {@link #due}): the cards of those
     * already reviewed come back too, though not saved; with them, every saved word counts (as in {@link #due}).
     */
    int[] forecast(String folder, Lang lang, List<Lookup> recent, long now, int days) {
        int[] out = new int[Math.max(0, days)];
        if (out.length == 0) return out;
        long today = Progress.day(now);
        java.util.Set<String> recentKeys = new java.util.HashSet<>();
        if (recent != null) for (Lookup l : recent) recentKeys.add(keyOf(l.source, l.query));
        for (Card c : cards.values()) {
            if (c.back == null || c.back.isEmpty() || lang != null && c.lang != lang) continue;
            boolean inScope = c.saved ? (recent != null || folder == null || folder.equals(c.folder))
                    : recent != null && recentKeys.contains(c.key());
            if (!inScope) continue;
            long d = Math.max(0, Progress.day(c.due) - today);
            if (d < out.length) out[(int) d]++;
        }
        return out;
    }

    /**
     * Cards to review now, most overdue first: saved words (of a folder, or all), and — when
     * {@code recent} is given — recently looked-up words too (they get a card the first time).
     */
    List<Card> due(String folder, List<Lookup> recent, long now, int max) {
        return due(folder, null, recent, now, max);
    }

    /** As above, only the words of one language when {@code lang} is given (German words only). */
    List<Card> due(String folder, Lang lang, List<Lookup> recent, long now, int max) {
        List<Card> out = new ArrayList<>();
        java.util.Set<String> recentKeys = new java.util.HashSet<>();
        if (recent != null) {
            for (Lookup l : recent) {
                String k = keyOf(l.source, l.query);
                if (!recentKeys.add(k) || cards.containsKey(k)) continue;
                // a recent word gets a card only when it is answered (see answer): nothing is stored before
                Card c = new Card();
                c.lang = l.source;
                c.word = Text.clean(l.query);
                c.back = summary(l);
                c.paged = true;
                c.folder = "";
                c.added = l.time;
                c.due = l.time;
                if (c.due <= now && !c.back.isEmpty() && (lang == null || c.lang == lang)) out.add(c);
            }
        }
        for (Card c : cards.values()) {
            // saved words (of the folder); with recent words also those already reviewed and still in Recent
            boolean inScope = c.saved ? (recent != null || folder == null || folder.equals(c.folder))
                    : recent != null && recentKeys.contains(c.key());
            if (inScope && c.due <= now && !c.back.isEmpty() && (lang == null || c.lang == lang)) out.add(c);
        }
        out.sort((a, b) -> Long.compare(a.due, b.due));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /**
     * Recent lookups worth reviewing: real words of English or German (in the word lists), not misspellings,
     * not long sentences, and with a real translation. Typos and half-typed words never become cards.
     */
    static List<Lookup> reviewable(List<Lookup> recent, Words en, Words de) {
        if (en == null || de == null) return new ArrayList<>();
        return reviewable(recent, (lang, w) -> (lang == Lang.EN ? en : de).known(w));
    }

    /** As above; {@code isWord} decides what a real word is (with German compounds: Marketingassistentin). */
    static List<Lookup> reviewable(List<Lookup> recent, java.util.function.BiPredicate<Lang, String> isWord) {
        List<Lookup> out = new ArrayList<>();
        if (recent == null) return out;
        for (Lookup l : recent) {
            if (l.source == Lang.FA || l.hasSuggestion() || l.results.isEmpty()) continue;
            String q = Text.clean(l.query);
            String[] parts = q.split(" ");
            if (q.length() < 2 || parts.length > 3) continue;
            boolean known = true;
            for (String p : parts) known &= isWord.test(l.source, p.replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", ""));
            if (!known) continue;
            boolean echo = true;
            for (Lookup.Result r : l.results) echo &= Text.key(r.text).equals(Text.key(q));
            if (!echo) out.add(l);
        }
        return out;
    }

    /** A word removed from Recent is no longer reviewed (unless it is saved). */
    void forgetRecent(Lang l, String word) {
        takeRecent(l, word);
    }

    /**
     * As {@link #forgetRecent}, and returns the card it removed (null when none was), so that Undo can put
     * its review progress back with {@link #putBack}.
     */
    Card takeRecent(Lang l, String word) {
        Card c = get(l, word);
        if (c == null || c.saved) return null;
        cards.remove(c.key());
        save();
        return c;
    }

    /** Puts back a card removed by {@link #takeRecent} (undo); a card made again meanwhile is kept. */
    void putBack(Card c) {
        if (c == null || c.lang == null || c.word == null || cards.containsKey(c.key())) return;
        cards.put(c.key(), c);
        save();
    }

    /** Recent was cleared: the review progress of words that were not saved goes too. */
    void forgetAllRecent() {
        cards.values().removeIf(c -> !c.saved);
        save();
    }

    /** When the card would come back for each answer ("10 min", "1 day", "16 days"), for the buttons. */
    static String[] preview(Card c, long now) {
        String[] out = new String[3];
        for (int g = 0; g < 3; g++) {
            Card x = copy(c);
            grade(x, g, now);
            // days ahead: the days themselves (the card is due from the start of that day, some hours less)
            out[g] = when(x.interval >= 1 ? Math.round(x.interval * DAY) : x.due - now);
        }
        return out;
    }

    private static Card copy(Card c) {
        Card x = new Card();
        x.interval = c.interval;
        x.reps = c.reps;
        x.lapses = c.lapses;
        x.stability = c.stability;
        x.difficulty = c.difficulty;
        x.last = c.last;
        x.due = c.due;
        return x;
    }

    /** "40 min", "5 h", "5 days", "2 months": how far ahead {@code ms} is. */
    static String whenText(long ms) {
        if (ms >= 60 * MINUTE && ms < DAY) {                       // "5 h", not "300 min"
            long h = Math.round((double) ms / (60 * MINUTE));
            return h >= 24 ? "1 day" : h + " h";
        }
        return when(ms);
    }

    private static String when(long ms) {
        if (ms < DAY) return Math.max(1, ms / MINUTE) + " min";
        long d = Math.round((double) ms / DAY);
        if (d < 31) return d + (d == 1 ? " day" : " days");
        if (d < 365) {
            long m = Math.round(d / 30.0);
            return m + (m == 1 ? " month" : " months");
        }
        double y = Math.round(d / 36.5) / 10.0;
        return (y == Math.rint(y) ? String.valueOf((long) y) : String.valueOf(y)) + (y == 1 ? " year" : " years");
    }

    /**
     * A card reviewed with an older version (×2.5 intervals) gets an FSRS state from what it had: its interval
     * as the stability, a difficulty that grows with its lapses, and the last review where its interval began.
     */
    static void migrate(Card c) {
        if (c.stability > 0 || c.reps == 0) return;
        c.stability = Math.max(0.5, c.interval);
        c.difficulty = Math.min(10, Fsrs.initDifficulty(Fsrs.GOOD) + 0.8 * c.lapses);
        c.last = c.interval > 0 ? c.due - Math.round(c.interval * DAY) : c.due - 10 * MINUTE;
    }

    /** Answers closer than this are of one session, though midnight may lie between them. */
    private static final long SESSION = 4 * 60 * MINUTE;

    /**
     * Applies an answer: updates the card's memory state (FSRS) and sets the next due time. "Again" brings the
     * word back in 10 minutes; a new word answered "Good" comes back the next day (a first step, as in Anki);
     * after that the next review is when the chance of still knowing it falls to 90%.
     */
    static void grade(Card c, int answer, long now) {
        int g = answer == AGAIN ? Fsrs.AGAIN : answer == EASY ? Fsrs.EASY : Fsrs.GOOD;
        boolean fresh = c.reps == 0;
        // a lapse is a learned word forgotten (as Anki's leeches count): not a new word's "Again", nor the same
        // word answered "Again" once more in the session it was forgotten in (its interval is 0 then)
        boolean learned = !fresh && c.interval > 0;
        migrate(c);
        if (fresh || c.stability <= 0) {
            c.stability = Fsrs.initStability(g);
            c.difficulty = Fsrs.initDifficulty(g);
        } else {
            // whole days of the calendar, as the schedule counts them: a word answered at 20:00 and again the next
            // morning was remembered over a night, though not over 24 hours
            double days = c.last > 0 ? Math.max(0, Progress.day(now) - Progress.day(c.last)) : c.interval;
            // but not over midnight only: Again at 23:55 and Good at 00:05 are one session
            if (c.last > 0 && now - c.last < SESSION) days = 0;
            c.stability = c.last > 0 && days < 1 ? Fsrs.sameDayStability(c.stability, g)
                    : Fsrs.nextStability(c.difficulty, c.stability, days, g);
            c.difficulty = Fsrs.nextDifficulty(c.difficulty, g);
        }
        c.last = now;
        if (g == Fsrs.AGAIN) {
            if (learned) c.lapses++;
            c.interval = 0;
            c.due = now + 10 * MINUTE;
        } else {
            double days = fresh && g == Fsrs.GOOD ? 1 : Fsrs.interval(c.stability);
            c.interval = days;
            c.due = now + Math.round(days * DAY);
            if (days >= 1) c.due = Progress.dueFrom(now, c.due);
        }
        c.reps++;
    }

    /** What {@link #answer} did to a card, so that {@link #undoAnswer} puts back exactly that. */
    static final class Answered {
        final Card card;
        private final Card before;
        private final boolean right, learned, joined;
        private final long at;

        private Answered(Card card, Card before, boolean right, boolean learned, boolean joined, long at) {
            this.card = card;
            this.before = before;
            this.right = right;
            this.learned = learned;
            this.joined = joined;
            this.at = at;
        }
    }

    Answered answer(Card shown, int answer, long now) {
        // the word was saved elsewhere since it was put on screen (a recent word, a backup read): the card of the
        // notebook takes the answer, and the one on screen shows it
        Card kept = cards.get(shown.key()), c = kept == null ? shown : kept;
        Answered a = answerKept(c, answer, now);
        if (c != shown) {
            shown.interval = c.interval;
            shown.reps = c.reps;
            shown.lapses = c.lapses;
            shown.stability = c.stability;
            shown.difficulty = c.difficulty;
            shown.last = c.last;
            shown.due = c.due;
        }
        return a;
    }

    private Answered answerKept(Card c, int answer, long now) {
        Card before = copy(c);
        grade(c, answer, now);
        boolean right = answer != AGAIN, learned = before.interval < 21 && c.interval >= 21;
        progress.add(now, Progress.REVIEWS, 1);
        if (right) progress.add(now, Progress.REVIEWS_RIGHT, 1);
        if (learned) progress.add(now, Progress.LEARNED, 1);
        boolean joined = !cards.containsKey(c.key());
        if (joined) cards.put(c.key(), c);                            // a recent word's first review
        save();
        return new Answered(c, before, right, learned, joined, now);
    }

    /**
     * Takes back an answer (a tap on the wrong button): the card's schedule and the day's counts are as they were
     * before it. False when the card was answered again meanwhile (on the widget): that answer stands.
     */
    boolean undoAnswer(Answered a) {
        if (a == null || a.card.last != a.at) return false;
        Card c = a.card, b = a.before;
        c.interval = b.interval;
        c.reps = b.reps;
        c.lapses = b.lapses;
        c.stability = b.stability;
        c.difficulty = b.difficulty;
        c.last = b.last;
        c.due = b.due;
        // a recent word that got its card with this answer (and was not saved since) had none before
        if (a.joined && !c.saved && cards.get(c.key()) == c) cards.remove(c.key());
        progress.add(a.at, Progress.REVIEWS, -1);
        if (a.right) progress.add(a.at, Progress.REVIEWS_RIGHT, -1);
        if (a.learned) progress.add(a.at, Progress.LEARNED, -1);
        save();
        return true;
    }

    /** Takes back a {@link #practiced} answer. */
    void undoPracticed(boolean right, long at) {
        progress.add(at, Progress.PRACTICE, -1);
        if (right) progress.add(at, Progress.PRACTICE_RIGHT, -1);
        save();
    }

    /** A practice answer (type the word, der/die/das, verb forms), for the progress page. */
    void practiced(boolean right, long now) {
        progress.add(now, Progress.PRACTICE, 1);
        if (right) progress.add(now, Progress.PRACTICE_RIGHT, 1);
        save();
    }

    /** A word said well in "Say it". */
    void spoke(long now) {
        progress.add(now, Progress.SPOKEN, 1);
        save();
    }

    /** Every card reviewed at least once (saved or a recent word's), for the memory counts on Progress. */
    List<Card> reviewed() {
        List<Card> out = new ArrayList<>();
        for (Card c : cards.values()) if (c.reps > 0) out.add(c);
        return out;
    }

    /** Number of reviewed words that are not due for at least three weeks ("learned"). */
    int learned() {
        int n = 0;
        for (Card c : cards.values()) if (c.interval >= 21) n++;
        return n;
    }

    /**
     * "table · میز" — the translations of a lookup, for the back of a card: with a meaning chosen, only words of that one
     * (comb chosen for شانه: no shoulder).
     */
    static String summary(Lookup l) {
        return summary(own(l, l.results));
    }

    /** {@code results}, some of the translations of {@code l}, without the words of the meanings that were not chosen. */
    static List<Lookup.Result> own(Lookup l, List<Lookup.Result> results) {
        java.util.function.Function<Lookup, List<Senses.Option>> of = meanings;
        return l.sense.isEmpty() || of == null ? results : Senses.own(l, results, of.apply(l));
    }

    /** As above, of some of a lookup's translations. */
    static String summary(List<Lookup.Result> results) {
        StringBuilder b = new StringBuilder();
        for (Lookup.Result r : results) {
            if (r.text.isEmpty()) continue;
            if (b.length() > 0) b.append('\n');
            b.append(r.summary(2));
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ export

    /** As {@link #ankiExport(String, java.util.function.Function)}, the words as they are saved. */
    String ankiExport(String folder) {
        return ankiExport(folder, null);
    }

    /**
     * Tab-separated file Anki can import (front, back, tags, the sentence saved with the word and its translation),
     * for saved words of a folder (null = all). {@code article}: the article to put before a word (null: none);
     * those words have a tag that says so, so an import takes it off again.
     */
    String ankiExport(String folder, java.util.function.Function<Card, String> article) {
        StringBuilder b = new StringBuilder("#separator:tab\n#html:false\n#tags column:3\n"
                + "#columns:Front\tBack\tTags\tExample\tExample translation\n");
        for (Card c : saved(folder)) {
            String art = article == null ? null : article.apply(c);
            b.append(clean(art == null ? c.word : art + " " + c.word)).append('\t').append(clean(c.back.replaceAll("\n\\s*", ";"))).append('\t')
                    // tags that keep their meaning in any order (Anki sorts a note's tags and may add its own),
                    // so an import can give each word its language and folder back (WordImport)
                    .append("trilingo::").append(c.lang.code)
                    .append(c.folder.isEmpty() ? "" : " trilingo::folder::" + c.folder.replace(' ', '_'))
                    .append(art == null ? "" : " trilingo::article");
            if (!c.example.isEmpty()) {
                b.append('\t').append(clean(c.example));
                if (!c.exampleTr.isEmpty()) b.append('\t').append(clean(c.exampleTr));
            }
            b.append('\n');
        }
        return b.toString();
    }

    String printHtml(String folder, String title) {
        return printHtml(folder, title, null);
    }

    /**
     * The saved words as a page to print or save as PDF: word, its translations, language and folder.
     * {@code article}: the article to print before a word, in its colour (null: none).
     */
    String printHtml(String folder, String title, java.util.function.Function<Card, String> article) {
        StringBuilder b = new StringBuilder("<!doctype html><html><head><meta charset=\"utf-8\"><title>").append(esc(title))
                .append("</title><style>body{font-family:sans-serif;margin:24px;color:#111}h1{font-size:20px}")
                .append("table{border-collapse:collapse;width:100%}td,th{border-bottom:1px solid #ccc;padding:6px 8px;")
                .append("text-align:start;vertical-align:top;font-size:13px}th{background:#eef2fb}.w{font-weight:600;font-size:15px}")
                .append(".l{color:#666;white-space:nowrap}")
                .append(".der{color:#2563eb}.die{color:#dc2626}.das{color:#15803d}</style></head><body><h1>").append(esc(title)).append("</h1><table><tr>")
                .append("<th>Word</th><th>Translation</th><th>Language</th><th>Folder</th></tr>");
        for (Card c : saved(folder)) {
            String art = article == null ? null : article.apply(c);
            b.append("<tr><td dir=\"auto\" class=\"w\">").append(art == null ? "" : "<span class=\"" + art + "\">" + art + "</span> ")
                    .append(esc(c.word)).append("</td><td dir=\"auto\">")
                    .append(esc(c.back).replace("\n", "<br>")).append("</td><td class=\"l\">").append(c.lang.label)
                    .append("</td><td dir=\"auto\" class=\"l\">").append(esc(c.folder)).append("</td></tr>");
        }
        return b.append("</table></body></html>").toString();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String clean(String s) {
        String t = s.replace('\t', ' ').replace('\n', ' ').replace("\r", "");
        // a cell that starts with a quote is read as a quoted cell (by Anki, and by WordImport): quote it,
        // and one that starts with # would be read as a comment line
        return t.startsWith("\"") || t.startsWith("#") ? "\"" + t.replace("\"", "\"\"") + "\"" : t;
    }

    // ------------------------------------------------------------------ file

    private void load() {
        String text;
        try {
            text = FileStore.read(file);
        } catch (IOException e) {
            FileStore.keepDamaged(file);
            return;
        }
        if (text == null) return;
        Map<String, Object> whole;
        try {
            whole = Json.obj(Json.parse(text));
        } catch (RuntimeException e) {
            whole = null;
        }
        // a broken file starts empty, but is kept aside first (the next save would overwrite it)
        if (whole == null) {
            FileStore.keepDamaged(file);
            return;
        }
        read(whole);                // the text parsed once (it was parsed twice: a big notebook took twice as long)
    }

    /** Reads words and folders from JSON (the file's format); damaged parts are skipped. */
    private void read(String json) {
        Map<String, Object> m;
        try {
            m = Json.obj(Json.parse(json));
        } catch (RuntimeException e) {
            return;                 // a broken file starts empty
        }
        read(m);
    }

    /** As {@link #read(String)}, from the parsed file. */
    private void read(Map<String, Object> m) {
        try {
            if (m == null) return;
            List<Object> fs = Json.arr(m, "folders");
            if (fs != null) for (Object o : fs) if (o instanceof String) folders.add((String) o);
            if (own == null) progress.read(Json.obj(m.get("log")));
            List<Object> cs = Json.arr(m, "cards");
            if (cs == null) return;
            for (Object o : cs) {
                Map<String, Object> x = Json.obj(o);
                Lang l = x == null ? null : Lang.of(Json.str(x, "l"));
                String w = x == null ? null : Json.str(x, "w");
                if (l == null || w == null || w.trim().isEmpty()) continue;   // no word: nothing to show or review
                Card c = new Card();
                c.lang = l;
                c.word = w;
                c.back = orEmpty(Json.str(x, "b"));
                c.folder = orEmpty(Json.str(x, "f"));
                c.saved = Json.num(x, "s", 0) == 1;
                c.added = (long) Json.num(x, "a", 0);
                c.due = (long) Json.num(x, "d", 0);
                c.interval = Json.num(x, "i", 0);
                c.reps = (int) Json.num(x, "r", 0);
                c.lapses = (int) Json.num(x, "x", 0);
                c.stability = Json.num(x, "st", 0);
                c.difficulty = Json.num(x, "df", 0);
                c.last = (long) Json.num(x, "lr", 0);
                c.example = orEmpty(Json.str(x, "e"));
                c.exampleTr = orEmpty(Json.str(x, "et"));
                c.paged = Json.num(x, "p", 0) == 1;
                List<Object> js = Json.arr(x, "j");
                if (Json.num(x, "j", 0) == 1) c.star = Collections.singletonList(c.back);
                if (js != null) {
                    c.star = new ArrayList<>();
                    for (Object j : js) if (j instanceof String && !((String) j).isEmpty()) c.star.add((String) j);
                }
                migrate(c);                                       // reviewed with an older version
                if (!c.saved && c.reps == 0) continue;           // a recent word never reviewed (older versions kept these)
                Card twice = cards.putIfAbsent(c.key(), c);
                if (twice != null) unite(twice, c);
            }
        } catch (RuntimeException e) {
            // a broken file starts empty
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * Goes up with every change (each change ends in {@link #save}, a bulk save without writing in
     * {@link #saveAll}): a screen that keeps something worked out from the cards (the reader's saved words)
     * works it out again only when this has moved.
     */
    int changes;

    void save() {
        changes++;
        if (file != null) FileStore.save(file, toJson());           // a failure is remembered and shown once
        if (own != null) own.save();              // the days, which both count in
    }

    /** Everything as JSON (the file's format, also used in backups). */
    String toJson() {
        StringBuilder b = new StringBuilder("{\"folders\":[");
        for (int i = 0; i < folders.size(); i++) b.append(i > 0 ? "," : "").append(Json.quote(folders.get(i)));
        b.append("],\"cards\":[");
        boolean first = true;
        for (Card c : cards.values()) {
            if (!first) b.append(',');
            first = false;
            b.append("{\"l\":").append(Json.quote(c.lang.code)).append(",\"w\":").append(Json.quote(c.word))
                    .append(",\"b\":").append(Json.quote(c.back)).append(",\"f\":").append(Json.quote(c.folder))
                    .append(",\"s\":").append(c.saved ? 1 : 0).append(",\"a\":").append(c.added).append(",\"d\":").append(c.due)
                    .append(",\"i\":").append(fixed(c.interval, 3)).append(",\"r\":").append(c.reps)
                    .append(",\"x\":").append(c.lapses);
            if (c.stability > 0)
                b.append(",\"st\":").append(fixed(c.stability, 4))
                        .append(",\"df\":").append(fixed(c.difficulty, 4))
                        .append(",\"lr\":").append(c.last);
            if (!c.example.isEmpty())
                b.append(",\"e\":").append(Json.quote(c.example)).append(",\"et\":").append(Json.quote(c.exampleTr));
            if (c.paged) b.append(",\"p\":1");
            // (1: the star wrote all of it)
            if (c.star.size() == 1 && c.star.get(0).equals(c.back)) b.append(",\"j\":1");
            else if (!c.star.isEmpty()) {
                b.append(",\"j\":[");
                for (int i = 0; i < c.star.size(); i++) b.append(i > 0 ? "," : "").append(Json.quote(c.star.get(i)));
                b.append(']');
            }
            b.append('}');
        }
        b.append(']');
        if (own == null) b.append(",\"log\":").append(progress.toJson(System.currentTimeMillis()));
        return b.append('}').toString();
    }

    /**
     * {@code String.format(Locale.ROOT, "%." + decimals + "f", v)}, the same text, without the formatter: the
     * file is written on every answer, and three formats per card took most of the time with thousands of
     * cards. The usual case (zero or a positive number below ten million that is not near a half of its last
     * place) is worked out with whole numbers; anything else (negative, -0.0, NaN, huge, a near tie where the
     * formatter's own decimal digits decide) goes to the formatter as before.
     */
    static String fixed(double v, int decimals) {
        long scale = decimals == 3 ? 1000 : decimals == 4 ? 10000 : 0;
        if (scale == 0 || !(v >= 0) || v >= 1e7 || (v == 0 && 1 / v < 0))
            return String.format(Locale.ROOT, "%." + decimals + "f", v);
        double x = v * scale;
        double fraction = x - Math.floor(x);
        // far from a tie: any correct digits of v round the same way (v·scale is off by far less than this)
        if (Math.abs(fraction - 0.5) < 1e-3) return String.format(Locale.ROOT, "%." + decimals + "f", v);
        long r = (long) Math.floor(x + 0.5);
        long whole = r / scale, part = r % scale;
        StringBuilder b = new StringBuilder(24).append(whole).append('.');
        for (long p = scale / 10; p > 1 && part < p; p /= 10) b.append('0');
        return b.append(part).toString();
    }
}
