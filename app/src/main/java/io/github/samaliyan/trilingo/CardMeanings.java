package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Until 2.11 a card saved with a meaning chosen on the page had the words of the word's other meanings too (شانه as comb:
 * "comb, shoulder, heckle"). This finds what such a card says without them. Only texts the page wrote: one the learner
 * wrote or changed is never touched, nor is one where the meaning chosen is not sure. Pure Java (tested); used by
 * {@link Backfill#cardMeanings}.
 */
final class CardMeanings {
    private CardMeanings() {
    }

    /** What a card says, and what it is to say. */
    static final class Said {
        final String key, word, back, now;
        final Lang lang;
        /** The page wrote it ({@link Notebook.Card#paged}). */
        final boolean paged;

        Said(String key, Lang lang, String word, String back, boolean paged, String now) {
            this.key = key;
            this.lang = lang;
            this.word = word;
            this.back = back;
            this.paged = paged;
            this.now = now;
        }
    }

    /** The cards to look at, as they are now. */
    static List<Said> of(Notebook nb) {
        List<Said> out = new ArrayList<>();
        for (Notebook.Card c : nb.withoutStar()) out.add(new Said(c.key(), c.lang, c.word, c.back, c.paged, c.back));
        return out;
    }

    /**
     * Those of {@code cards} that have words of a meaning not chosen, with their new text. {@code recent}: the recent words,
     * which know the meaning chosen; {@code meanings}: the meanings of a lookup's word; {@code dictionary}: a card's word in
     * the built-in dictionary, or null.
     */
    static List<Said> find(List<Said> cards, List<Lookup> recent, Function<Lookup, List<Senses.Option>> meanings,
                           Function<Said, Lookup> dictionary) {
        java.util.Map<String, Lookup> chosen = new java.util.HashMap<>();
        for (Lookup l : recent) if (!l.sense.isEmpty()) chosen.putIfAbsent(Notebook.Card.key(l.source, l.query), l);
        List<Said> out = new ArrayList<>();
        for (Said c : cards) {
            String now = null;
            Lookup l = chosen.get(c.key);
            // letter for letter what the page wrote for the meaning chosen there
            if (l != null && c.back.equals(Notebook.summary(l.results))) now = Notebook.summary(Senses.own(l, l.results, meanings.apply(l)));
            else if (c.paged && c.word.split(" ").length <= 3) {
                Lookup d = dictionary.apply(c);
                if (d != null && d.source == c.lang) now = without(c.back, d, meanings.apply(d));
            }
            if (now != null && !now.trim().isEmpty() && !now.equals(c.back)) out.add(new Said(c.key, c.lang, c.word, c.back, c.paged, now));
        }
        return out;
    }

    /** Gives the cards their new text, but not one that was changed meanwhile; how many it was. */
    static int apply(Notebook nb, List<Said> found) {
        java.util.Map<String, Notebook.Card> by = new java.util.HashMap<>();
        for (Notebook.Card c : nb.withoutStar()) by.put(c.key(), c);
        int n = 0;
        for (Said t : found) {
            Notebook.Card c = by.get(t.key);
            if (c == null || !c.back.equals(t.back)) continue;
            c.back = t.now;
            n++;
        }
        if (n > 0) nb.save();
        return n;
    }

    /**
     * {@code back} without the words of other meanings, when the words in front on all its lines are those of one meaning
     * and not of the first one, which a card has when nothing was chosen; else null.
     */
    static String without(String back, Lookup d, List<Senses.Option> options) {
        if (options.size() < 2) return null;
        String[] lines = back.split("\n");
        Senses.Option one = null;
        for (Senses.Option o : options) {
            if (langs(lines, d, o) == null) continue;
            if (one != null) return null;               // two meanings with these words: not sure
            one = o;
        }
        if (one == null || one == options.get(0)) return null;
        java.util.Map<Lang, String> by = Senses.words(d, one, back);
        Lookup as = Senses.choose(d, one, by, Senses.sense(d, one, by));
        StringBuilder out = new StringBuilder();
        List<Lang> langs = langs(lines, d, one);
        for (int i = 0; i < lines.length; i++) {
            Lang of = langs.get(i);
            List<Lookup.Sense> others = Senses.apart(as, as.result(of), options, null);
            String comma = of == Lang.FA ? "\u060C " : ", ";
            if (out.length() > 0) out.append('\n');
            boolean first = true;
            for (String t : lines[i].split(comma)) {
                if (!first && (other(others, t) || named(options, one, of, t) || !Senses.sure(one, d, of, t))) continue;
                if (!first) out.append(comma);
                out.append(t);
                first = false;
            }
        }
        return out.toString();
    }

    /**
     * The languages of the lines, in the order the page writes them (Regime, Plan and Land are words of both), when the word
     * in front of each is the one of {@code o}; else null.
     */
    private static List<Lang> langs(String[] lines, Lookup d, Senses.Option o) {
        List<Lang> out = new ArrayList<>();
        int at = 0;
        for (String line : lines) {
            String first = line.split("[,\u060C]")[0];
            while (at < d.results.size() && !front(first, d.results.get(at).lang, d, o)) at++;
            if (at == d.results.size()) return null;
            out.add(d.results.get(at++).lang);
        }
        return out;
    }

    private static boolean front(String first, Lang l, Lookup d, Senses.Option o) {
        return l != d.source && (l == Lang.FA) == Text.hasPersian(first) && Senses.says(o, l, first);
    }

    private static boolean other(List<Lookup.Sense> others, String word) {
        for (Lookup.Sense s : others) for (String t : s.terms) if (Homographs.same(t, word)) return true;
        return false;
    }

    /** Whether the word is another meaning's by name, and not the one of {@code one}. */
    private static boolean named(List<Senses.Option> options, Senses.Option one, Lang l, String word) {
        if (Senses.says(one, l, word)) return false;
        for (Senses.Option o : options) if (o != one && Senses.says(o, l, word)) return true;
        return false;
    }
}
