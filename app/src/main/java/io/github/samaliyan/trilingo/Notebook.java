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
        /** Another meaning was added from its own page (Bank: بانک, then نیمکت): the star of each takes off only that one. */
        boolean joined;

        String key() {
            return key(lang, word);
        }

        /** Case does not count ("tisch" is Tisch), but for the German words that are two (essen, Essen). */
        static String key(Lang l, String w) {
            return l.code + "|" + SameLetters.key(l, w);
        }

        boolean isNew() {
            return reps == 0;
        }
    }

    private final File file;
    private final List<String> folders = new ArrayList<>();
    private final Map<String, Card> cards = new LinkedHashMap<>();
    /** What was done each day (streak, weekly chart). */
    final Progress progress = new Progress();

    Notebook(File file) {
        this.file = file;
        load();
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
     * card of either is found for both. Not a noun with another article: der See and die See are two. Else the card an
     * older version saved as it was typed ("the dog", "Hilfe!"), for the word the page shows now (dog, Hilfe), and the
     * card "dog" for "the dog", which Recent may still have.
     */
    Card get(Lang l, String word) {
        Card c = own(l, word);
        java.util.function.BiFunction<Lang, String, String> page = shown;
        String w = c != null || word == null || page == null ? "" : Text.clean(page.apply(l, Text.clean(word)));
        if (w.isEmpty() || w.indexOf(' ') >= 0) return c;
        c = own(l, w);
        if (c != null) return c;
        boolean noun = l == Lang.DE && Character.isUpperCase(w.charAt(0));
        String key = SameLetters.key(l, w);
        for (String a : l == Lang.EN ? TYPED_EN : noun ? TYPED_DE : TYPED) for (String m : MARKS) {
            Card x = a.isEmpty() && m.isEmpty() ? null : cards.get(l.code + "|" + a + Text.key(w) + m);
            if (x != null && SameLetters.key(l, page.apply(l, x.word)).equals(key)) return x;
        }
        return null;
    }

    /** What the page shows for a text typed with an article or a mark ({@link Resolver#bare}); null until the dictionary is read. */
    static volatile java.util.function.BiFunction<Lang, String, String> shown;
    private static final String[] TYPED = {""}, TYPED_EN = {"", "the "}, TYPED_DE = {"", "ein ", "eine ", "der ", "die ", "das "};
    private static final String[] MARKS = {"", "!", "?", ".", "؟"};

    private Card own(Lang l, String word) {
        Card c = cards.get(Card.key(l, word));
        if (c != null || l != Lang.DE || word == null) return c;
        String w = Text.clean(word);
        int space = w.indexOf(' ');
        if (space < 0) {
            if (w.isEmpty() || !Character.isUpperCase(w.charAt(0))) return null;
            for (String a : ARTICLES) {
                c = cards.get(Card.key(l, a + w));
                if (c != null) return c;
            }
            return null;
        }
        String bare = w.substring(space + 1);
        if (bare.isEmpty() || bare.indexOf(' ') >= 0 || !Character.isUpperCase(bare.charAt(0))) return null;
        for (String a : ARTICLES) if (w.regionMatches(true, 0, a, 0, space + 1) && a.length() == space + 1) {
            c = cards.get(Card.key(l, bare));
            // the card is a noun's: das Schwimmen is not the card of schwimmen
            return c != null && !c.word.isEmpty() && Character.isUpperCase(c.word.charAt(0)) ? c : null;
        }
        return null;
    }

    private static final String[] ARTICLES = {"der ", "die ", "das "};

    /** "Tisch" for "der Tisch" (one word), any other text as it is. */
    static String bareNoun(Lang l, String word) {
        String w = Text.clean(word == null ? "" : word);
        if (l != Lang.DE || w.length() < 5 || w.charAt(3) != ' ' || w.indexOf(' ', 4) >= 0 || !Character.isUpperCase(w.charAt(4))) return w;
        String a = w.substring(0, 3);
        return a.equalsIgnoreCase("der") || a.equalsIgnoreCase("die") || a.equalsIgnoreCase("das") ? w.substring(4) : w;
    }

    /** The key a word has here: its card's own ("Tisch" for "der Tisch" when Tisch is the card), else the word's. */
    private String keyOf(Lang l, String word) {
        Card c = get(l, word);
        return c == null ? Card.key(l, word) : c.key();
    }

    boolean isSaved(Lang l, String word) {
        Card c = get(l, word);
        return c != null && c.saved;
    }

    /** As {@link #save(Lang, String, String, String, long)}, from the page of the word: see {@link #choose}. */
    Card savePage(SaveAs as, String folder, long now) {
        Card c = save(as.lang, as.word, as.back, folder, now);
        if (!c.paged) {
            c.paged = true;
            save();
        }
        return c;
    }

    /**
     * Whether the star of a lookup is on: its word is saved and, for a Persian text, with this meaning. Bank saved for
     * بانک is not yet saved for نیمکت.
     */
    boolean has(SaveAs as) {
        Card c = get(as.lang, as.word);
        return c != null && c.saved && (as.persian.isEmpty() || line(c.back, as.persian, "[,;/\u060C\u061B()=:\u00B7|]") >= 0);
    }

    /** Whether the word of a lookup is saved, but not with this meaning yet: its star adds it ({@link #addMeaning}). */
    boolean lacks(SaveAs as) {
        return isSaved(as.lang, as.word) && !has(as);
    }

    /**
     * Another meaning for a saved word, after those its card has: "bank, bench / بانک، نیمکت". Its reviews, folder and
     * example stay, and so does what the learner wrote (the new meaning gets lines of its own under it).
     */
    void addMeaning(SaveAs as) {
        Card c = get(as.lang, as.word);
        if (c == null || !c.saved || has(as)) return;
        c.back = c.back.trim().isEmpty() ? as.back : joined(c, as);
        c.joined = true;
        save();
    }

    /** One list of terms on a line of a card's back. */
    private static final String TERM_ENDS = "\\s*[,;/\u060C\u061B]\\s*";

    private static String[] terms(String line) {
        return line.trim().split(TERM_ENDS);
    }

    private static String joined(Card c, SaveAs as) {
        int cut = as.back.lastIndexOf('\n');
        String other = cut < 0 ? "" : as.back.substring(0, cut);
        String[] lines = c.back.split("\n");
        int n = lines.length;
        // the page's own two lists take one word more; a sentence, or a meaning written otherwise, is not taken apart
        if (c.paged && n == (other.isEmpty() ? 1 : 2) && terms(as.persian).length == 1 && terms(other).length == 1
                && Text.hasPersian(lines[n - 1]) && (n == 1 || !Text.hasPersian(lines[0]))) {
            boolean there = false;
            if (n == 2) for (String t : terms(lines[0])) there |= fold(t).equals(fold(other));
            return (n == 1 ? "" : lines[0] + (there ? "" : ", " + other) + "\n") + lines[n - 1] + "\u060C " + as.persian;
        }
        return c.back + "\n" + as.back;
    }

    /** The line of a card's back with this Persian meaning, alone or as one of a list ({@code ends} between them); -1 for none. */
    private static int line(String back, String persian, String ends) {
        String[] lines = back.split("\n");
        String p = fold(Text.clean(persian));
        for (int i = 0; i < lines.length; i++) {
            if (fold(Text.clean(lines[i])).equals(p)) return i;
            if (Text.hasPersian(lines[i])) for (String t : lines[i].split(ends)) if (fold(t.trim()).equals(p)) return i;
        }
        return -1;
    }

    /** What {@link #takeMeaning} did, for {@link #giveBack}. */
    static final class Meaning {
        final Card card;
        private final String before, after;

        Meaning(Card card, String before, String after) {
            this.card = card;
            this.before = before;
            this.after = after;
        }
    }

    /**
     * Takes one meaning off a card that got several of them from their own pages, with its English when that stands at
     * the same place of the list; the card stays saved. Null when the word has no other such meaning: then the star
     * takes the whole word off ({@link #remove}).
     */
    Meaning takeMeaning(SaveAs as) {
        Card c = get(as.lang, as.word);
        if (c == null || !c.saved || !c.joined || as.persian.isEmpty()) return null;
        int at = line(c.back, as.persian, TERM_ENDS);
        if (at < 0) return null;
        List<String> lines = new ArrayList<>(java.util.Arrays.asList(c.back.split("\n")));
        String p = fold(Text.clean(as.persian));
        boolean list = !fold(Text.clean(lines.get(at))).equals(p), other = at > 0 && !Text.hasPersian(lines.get(at - 1));
        if (list) {
            List<String> fa = new ArrayList<>(java.util.Arrays.asList(terms(lines.get(at))));
            int k = 0;
            while (!fold(fa.get(k)).equals(p)) k++;
            if (other) {
                List<String> en = new ArrayList<>(java.util.Arrays.asList(terms(lines.get(at - 1))));
                if (en.size() == fa.size()) {
                    en.remove(k);
                    lines.set(at - 1, String.join(", ", en));
                }
            }
            fa.remove(k);
            lines.set(at, String.join("\u060C ", fa));
        } else {
            lines.remove(at);
            if (other) lines.remove(at - 1);
        }
        String rest = String.join("\n", lines);
        if (!Text.hasPersian(rest)) return null;
        Meaning m = new Meaning(c, c.back, rest);
        c.back = rest;
        save();
        return m;
    }

    /** Undoes {@link #takeMeaning}; not when the card was removed or its meaning changed meanwhile. */
    void giveBack(Meaning m) {
        if (cards.get(m.card.key()) != m.card || !m.card.back.equals(m.after)) return;
        m.card.back = m.before;
        save();
    }

    /**
     * Another meaning was chosen for a saved word on its page: the card asks that one from now on, its reviews and
     * folder stay. Not when the learner wrote the meaning, or it came with the word from elsewhere (a lesson, an
     * import): then the card has none of the page's own ({@code shown}: the one the page had until now).
     */
    boolean choose(Lang l, String word, String shown, String back) {
        Card c = get(l, word);
        if (c == null || !c.saved || back.isEmpty() || back.equals(c.back)) return false;
        if (c.joined && c.paged) {
            // it has several from their own pages: the chosen one comes to them
            String fa = WordQuiz.shown(back);
            if (line(c.back, fa, TERM_ENDS) >= 0 || line(c.back, terms(fa)[0], TERM_ENDS) >= 0) return false;
            c.back = c.back + "\n" + back;
            save();
            return true;
        }
        if (!c.paged && !c.back.isEmpty() && !c.back.equals(shown)) return false;
        c.back = back;
        c.paged = true;
        c.joined = false;
        save();
        return true;
    }

    /** Saves (or updates) a word with its translation summary in a folder ("" = no folder). */
    Card save(Lang l, String word, String back, String folder, long now) {
        Card before = get(l, word);
        if (before == null || !before.saved) {
            progress.add(now, Progress.SAVED, 1);
            savedOn.put(keyOf(l, word), Progress.day(now));
        }
        Card c = cardFor(l, word, back, now);
        respell(c, word);
        c.saved = true;
        c.folder = folderFor(folder);
        if (!c.folder.isEmpty() && !folders.contains(c.folder)) folders.add(c.folder);
        save();
        return c;
    }

    /** The spelling chosen now ("Tisch", not an earlier "tisch"); with or without the article a card stays as it is. */
    private static void respell(Card c, String word) {
        if (Card.key(c.lang, word).equals(c.key())) c.word = Text.clean(word);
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
     * folder and the meaning and example of {@code into} where it has them. Only {@link #rename} when {@code into}
     * has no card. {@code write}: the file is written now. Returns whether anything changed.
     */
    boolean merge(Lang l, String from, String into, boolean write) {
        Card a = cards.get(Card.key(l, from)), b = cards.get(Card.key(l, into));
        if (a == null || a == b) return false;
        if (b == null) return rename(l, from, into, write);
        Card keep = a.reps > b.reps ? a : b, other = keep == a ? b : a;
        String folder = b.saved || !a.saved ? (b.folder.isEmpty() ? a.folder : b.folder) : a.folder;
        String back = b.back != null && !b.back.trim().isEmpty() ? b.back : a.back;
        boolean paged = (b.back != null && !b.back.trim().isEmpty() ? b : a).paged;
        boolean joined = (b.back != null && !b.back.trim().isEmpty() ? b : a).joined;
        String example = !b.example.isEmpty() ? b.example : a.example, exampleTr = !b.example.isEmpty() ? b.exampleTr : a.exampleTr;
        boolean saved = a.saved || b.saved;
        Long onA = savedOn.remove(a.key()), onB = savedOn.remove(b.key());
        cards.remove(a.key());
        cards.remove(b.key());
        keep.word = Text.clean(into);
        keep.saved = saved;
        keep.folder = folder == null ? "" : folder;
        keep.back = back == null ? "" : back;
        keep.paged = paged;
        keep.joined = joined;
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
        c.paged = false;
        c.joined = false;
        save();
        return true;
    }

    private Removed remove(Lang l, String word, long now, boolean write) {
        Card c = get(l, word);
        if (c == null) return null;
        // a word saved today and taken back is no new word of today (a star tapped twice counts once at most)
        long today = Progress.day(now);
        Long on = savedOn.remove(c.key());
        boolean countedToday = on != null ? on == today : c.reps == 0 && Progress.day(c.added) == today;
        boolean uncounted = c.saved && countedToday && progress.on(today, Progress.SAVED) > 0;
        if (uncounted) progress.add(now, Progress.SAVED, -1);
        Removed r = new Removed(c, c.saved, uncounted, c.reps == 0, on, now);
        c.saved = false;
        if (c.reps == 0) cards.remove(c.key());
        if (write) save();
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
            now = c;
        }
        if (now.saved && !now.folder.isEmpty() && !folders.contains(now.folder)) folders.add(now.folder);
        if (r.uncounted) progress.add(r.at, Progress.SAVED, 1);
        if (r.savedOnDay != null) savedOn.put(c.key(), r.savedOnDay);
        if (write) save();
    }

    private Card cardFor(Lang l, String word, String back, long now) {
        Card c = get(l, word);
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
            c.joined = false;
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
            if (isSaved(l, w)) continue;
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
     * progress, and is saved when either is. Returns the number of words that are saved now and were not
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
        for (Card o : other.cards.values()) {
            String mapped = sameFolder.get(o.folder);
            if (mapped == null && !o.folder.isEmpty() && !folders.contains(o.folder)) mapped = folderNamed(o.folder);
            if (mapped != null) o.folder = mapped;
            Card c = get(o.lang, o.word);
            if (c == null) {
                cards.put(o.key(), o);
                if (o.saved) added++;
                continue;
            }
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
                added++;
                c.saved = true;
                c.folder = o.folder;
            }
            if (c.back.isEmpty()) {
                c.back = o.back;
                c.paged = o.paged;
                c.joined = o.joined;
            }
            if (c.example.isEmpty()) {
                c.example = o.example;
                c.exampleTr = o.exampleTr;
            }
            if (c.folder.isEmpty() && c.saved) c.folder = o.folder;
            if (o.added > 0 && (c.added == 0 || o.added < c.added)) c.added = o.added;
        }
        save();
        return added;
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

    /** "table · میز" — the translations of a lookup in one line, for the back of a card. */
    static String summary(Lookup l) {
        return summary(l.results);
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
            progress.read(Json.obj(m.get("log")));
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
                c.joined = Json.num(x, "j", 0) == 1;
                migrate(c);                                       // reviewed with an older version
                if (!c.saved && c.reps == 0) continue;           // a recent word never reviewed (older versions kept these)
                cards.put(c.key(), c);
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
        if (file == null) return;
        FileStore.save(file, toJson());           // a failure is remembered and shown once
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
            if (c.joined) b.append(",\"j\":1");
            b.append('}');
        }
        b.append("],\"log\":").append(progress.toJson(System.currentTimeMillis())).append('}');
        return b.toString();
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
