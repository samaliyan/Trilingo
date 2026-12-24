package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/**
 * Which word the Word card widget shows: a saved word that is due for review first; when none is due, the
 * saved words one after another for practice; with no saved words, the recent lookups. Pure Java (tested).
 */
final class WordCards {
    static final int DUE = 0, PRACTICE = 1, RECENT = 2, EMPTY = 3;

    private WordCards() {
    }

    static final class Pick {
        final Notebook.Card card;
        final int mode, due;

        Pick(Notebook.Card card, int mode, int due) {
            this.card = card;
            this.mode = mode;
            this.due = due;
        }
    }

    /**
     * The card to show. {@code current} is the key of the card on the widget now: kept while it is still
     * the right one (so the widget does not change under the user's finger); {@code next} moves on from it.
     */
    static Pick pick(Notebook nb, List<Lookup> recent, long now, String current, boolean next) {
        return pick(nb, recent, nb.due(null, null, now, Integer.MAX_VALUE), now, current, next);
    }

    /**
     * As above, with the due words given: {@link #queue}, the words Review takes (its scope, and the recent
     * words it reviews), so the card and its count agree with the app's.
     */
    static Pick pick(Notebook nb, List<Lookup> recent, List<Notebook.Card> due, long now, String current, boolean next) {
        return pick(nb, recent, due, now, current, next, null);
    }

    /** As above; {@code langs}: the languages a word only looked up is shown in (null: all; a saved one keeps its meaning). */
    static Pick pick(Notebook nb, List<Lookup> recent, List<Notebook.Card> due, long now, String current, boolean next,
                     java.util.Set<Lang> langs) {
        if (!due.isEmpty()) {
            Notebook.Card c = due.get(0);
            if (!next && current != null) for (Notebook.Card d : due) if (d.key().equals(current)) c = d;
            return new Pick(c, DUE, due.size());
        }
        List<Notebook.Card> saved = new ArrayList<>();
        for (Notebook.Card c : nb.saved(null)) if (!c.back.isEmpty()) saved.add(c);
        if (!saved.isEmpty()) return new Pick(rotate(saved, current, next), PRACTICE, 0);
        List<Notebook.Card> rec = recentCards(recent, langs);
        if (!rec.isEmpty()) return new Pick(rotate(rec, current, next), RECENT, 0);
        return new Pick(null, EMPTY, 0);
    }

    /**
     * The words due as Review opened from Practice takes them: of the chosen scope ({@code folder} or
     * {@code lang}, null: all), with the recent words it reviews ({@code reviewRecent}, already
     * {@link Notebook#reviewable}; null: none).
     */
    static List<Notebook.Card> queue(Notebook nb, String folder, Lang lang, List<Lookup> reviewRecent, long now) {
        return nb.due(folder, lang, reviewRecent, now, Integer.MAX_VALUE);
    }

    /**
     * The app's word of the day as the search widget keeps it: "day\tlang\tword\tshown\tmeaning" ({@code shown}
     * with its article: "der Krankenwagen"); "" when a field has a tab or a line break, or the word is empty.
     */
    static String dayRecord(long day, Lang lang, String word, String shown, String meaning) {
        if (lang == null || word == null || shown == null) return "";
        String m = meaning == null ? "" : Text.clean(meaning.split("\n")[0]);
        String w = Text.clean(word), sh = Text.clean(shown);
        if (w.isEmpty() || sh.isEmpty() || (w + sh + m).contains("\t")) return "";
        return day + "\t" + lang.code + "\t" + w + "\t" + sh + "\t" + m;
    }

    /** {word, shown, meaning, language code} of a {@link #dayRecord} when it is {@code day}'s; null otherwise. */
    static String[] dayRow(String record, long day) {
        if (record == null || record.isEmpty()) return null;
        String[] f = record.split("\t", -1);
        if (f.length != 5 || f[2].isEmpty() || f[3].isEmpty() || Lang.of(f[1]) == null) return null;
        try {
            if (Long.parseLong(f[0]) != day) return null;
        } catch (NumberFormatException e) {
            return null;
        }
        return new String[]{f[2], f[3], f[4], f[1]};
    }

    /** Cards for recent lookups of a word or short phrase with a translation, newest first (at most 30). */
    private static List<Notebook.Card> recentCards(List<Lookup> recent, java.util.Set<Lang> langs) {
        List<Notebook.Card> rec = new ArrayList<>();
        if (recent == null) return rec;
        for (Lookup l : recent) {
            String w = Text.clean(l.query);
            String back = Notebook.summary(Notebook.own(l, l.shownIn(langs)));
            if (w.isEmpty() || w.split(" ").length > 3 || back.isEmpty()) continue;
            Notebook.Card c = new Notebook.Card();
            c.lang = l.source;
            c.word = w;
            c.back = back;
            c.folder = "";
            rec.add(c);
            if (rec.size() >= 30) break;
        }
        return rec;
    }

    /** Reviews after which a card is sometimes shown meaning first. */
    static final int REVERSE_REPS = 2;

    /**
     * Whether the card is shown meaning first (recall the word, harder than recognising it): sometimes, for a
     * card reviewed {@link #REVERSE_REPS} times or more, the same way for the card until it is answered (its
     * reviews decide, so it changes from one review to the next).
     */
    static boolean reversed(Notebook.Card c) {
        if (c == null || c.reps < REVERSE_REPS || c.back == null || c.back.isEmpty()) return false;
        return Math.floorMod(c.key().hashCode() + c.reps, 3) == 0;
    }

    /** At most this many letters of an example on the widget. */
    static final int EXAMPLE_MAX = 70;

    /**
     * The card's example made short enough for the widget: whole when it fits, else cut at a word before
     * {@code max} letters with "…"; "" for none.
     */
    static String shortExample(String example, int max) {
        String e = Text.clean(example == null ? "" : example);
        if (e.length() <= max) return e;
        int cut = e.lastIndexOf(' ', max - 1);
        if (cut < max / 2) cut = max - 1;
        return e.substring(0, cut).replaceAll("[\\s,;:]+$", "") + "…";
    }

    /** The current card again, or (next) the one after it; the first when the current one is gone. */
    private static Notebook.Card rotate(List<Notebook.Card> list, String current, boolean next) {
        int at = -1;
        for (int i = 0; i < list.size() && current != null; i++) if (list.get(i).key().equals(current)) at = i;
        if (at < 0) return list.get(0);
        return list.get(next ? (at + 1) % list.size() : at);
    }
}
