package io.github.samaliyan.trilingo;

import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * What the star saves for a looked-up text: the text itself with its translations or, for a Persian one, its
 * translation in the language learned with the Persian as its meaning. A learner who looks up خانه wants to keep
 * (das) Haus, not the word they know. Pure Java.
 */
final class SaveAs {
    final Lang lang;
    final String word;
    /** The back of the card, as {@link Notebook#summary}: a line for each language. */
    final String back;
    /** The Persian text looked up, which is one of the meanings its word may be saved with; "" for a text saved as it is. */
    final String persian;

    private SaveAs(Lang lang, String word, String back, String persian) {
        this.lang = lang;
        this.word = word;
        this.back = back;
        this.persian = persian;
    }

    /** Longest text that is saved: a sentence or two, not a paragraph. */
    static final int MAX = 200;

    /** Whether the star is offered: a word, a phrase or a sentence with a translation. */
    static boolean can(Lookup l) {
        if (l.results.isEmpty() || l.query.length() > MAX && Text.collapse(l.query).length() > MAX) return false;
        for (int i = 0; i < l.query.length(); i++) if (Character.isLetter(l.query.charAt(i))) return true;
        return false;
    }

    /**
     * The text as it was looked up; German nouns with their capital ({@code germanCase}: typed "tisch" → "Tisch"). The page of
     * a small word that is another word than the noun (husten beside Husten) keeps its letters.
     */
    static SaveAs own(Lookup l, UnaryOperator<String> germanCase) {
        String w = Text.clean(l.query);
        boolean small = l.source == Lang.DE && !w.isEmpty() && Character.isLowerCase(w.charAt(0)) && w.indexOf(' ') < 0;
        String word = l.source != Lang.DE || small && !Notebook.oneWord(w) ? w : germanCase.apply(w);
        return new SaveAs(l.source, word, Notebook.summary(l), "");
    }

    /**
     * A translation as the page shows it: without the full stop a service may end one word with, like a sentence ("Haus.").
     * {@code entry}: the built-in dictionary's entry for a word of its language, or null ("MwSt." keeps its own).
     */
    static String shown(Lookup l, Lookup.Result r, Function<String, Lookup> entry) {
        String w = Text.clean(r.text);
        if (w.length() < 3 || !w.endsWith(".") || w.contains(" ") || Text.clean(l.query).endsWith(".")) return r.text;
        String word = w.substring(0, w.length() - 1);
        return entry.apply(word) == null ? r.text : word;
    }

    /**
     * What a lookup is saved as. {@code learning}: the language learned; {@code nouns}: the German nouns; {@code entry}:
     * the built-in dictionary's entry for a word of it, or null; {@code others}: the same for the other foreign language.
     * For a Persian text it is the translation letter for letter as the page shows it, with its article
     * ({@link ShownNoun}); one without a translation is saved as it is.
     */
    static SaveAs of(Lookup l, Lang learning, UnaryOperator<String> germanCase, Nouns nouns, Function<String, Lookup> entry,
                     Function<String, Lookup> others) {
        Lookup.Result r = l.source == Lang.FA && learning != Lang.FA ? l.result(learning) : null;
        String w = r == null ? "" : Text.clean(shown(l, r, entry));
        if (w.isEmpty() || Text.hasPersian(w)) return own(l, germanCase);
        // (the capital of a finished answer is right: industriell, Deutsch)
        String word = learning == Lang.DE ? ShownNoun.saved(l, w, nouns) : w;
        if (learning == Lang.DE) w = Notebook.bareNoun(Lang.DE, w);
        String persian = Text.clean(l.query), other = "";
        Lookup.Result o = l.result(learning == Lang.DE ? Lang.EN : Lang.DE);
        if (o != null) other = Text.clean(o.text);
        Lookup mine = entry.apply(w), its = other.isEmpty() ? null : others.apply(other);
        // both are translations of the Persian; شیر may be Milch in the one and lion in the other
        if (!other.isEmpty() && !w.contains(" ") && !agrees(mine, o.lang, other)) other = "";
        // کوران هوا is one meaning of Zug, and train another
        if (place(mine, persian) > 0 && place(its, persian) == NONE) other = "";
        return new SaveAs(learning, word, other.isEmpty() ? persian : other + "\n" + persian, persian);
    }

    static final int NONE = -1, UNKNOWN = -2;

    /** Where the Persian text stands among an entry's Persian meanings, 0 the first; {@link #NONE}, or {@link #UNKNOWN} without an entry. */
    static int place(Lookup entry, String persian) {
        Lookup.Result r = entry == null ? null : entry.result(Lang.FA);
        if (r == null) return UNKNOWN;
        String k = Notebook.plain(persian);
        int i = 0;
        for (Lookup.Sense s : r.senses) for (String t : s.terms) if (Notebook.plain(t).equals(k)) return i; else i++;
        return NONE;
    }

    /** False only when the dictionary knows the word's translations and {@code other} is none of them. */
    private static boolean agrees(Lookup entry, Lang lang, String other) {
        Lookup.Result r = entry == null ? null : entry.result(lang);
        if (r == null) return true;
        String k = bare(other);
        if (bare(r.text).equals(k)) return true;
        for (Lookup.Sense s : r.senses) for (String t : s.terms) if (bare(t).equals(k)) return true;
        return false;
    }

    /** "to go", "the house" and "das Haus" compared by their word. */
    private static String bare(String s) {
        return Text.key(s).replaceFirst("^(to|the|a|an|der|die|das) (?=.)", "");
    }
}
