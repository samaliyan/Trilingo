package io.github.samaliyan.trilingo;

import java.util.function.UnaryOperator;

/**
 * Which answer may stand for which word: a kept one (Recent, a suggestion fetched ahead) for the word typed now, the
 * service's for the built-in dictionary's on screen. The main screen and the bubble both use these. Pure Java.
 */
final class Answers {
    private Answers() {
    }

    /** True when every result is just the typed text again (the service did not know the word). */
    static boolean echoes(Lookup l) {
        for (Lookup.Result r : l.results) if (!Text.key(r.text).equals(Text.key(l.query))) return false;
        return true;
    }

    /**
     * The answer with the word the resolver offers ({@code hint}, null for none) as its "Did you mean": when the
     * service offers none, or only cuts the one typed word in two (marketingassitentin: "marketing assistentin").
     * The service writes its own small (marketingassistentin): a German word is offered as it is written, a noun with
     * its capital. {@code german}: how German writes a word.
     */
    static Lookup offered(Lookup l, String hint, UnaryOperator<String> german) {
        if (hint == null || l.hasSuggestion() && !hint.equalsIgnoreCase(l.suggestion)
                && (!l.suggestion.contains(" ") || hint.contains(" ") || l.query.contains(" "))) {
            if (l.source != Lang.DE || !l.hasSuggestion() || l.suggestion.contains(" ")) return l;
            String written = german.apply(l.suggestion);
            return written.equalsIgnoreCase(l.suggestion) ? l.withSuggestion(written) : l;
        }
        return l.withSuggestion(hint);
    }

    /**
     * Whether the answer kept for {@code kept} is one for {@code typed} as well. German words that differ in their
     * capital only are one word when both are written the same way in the end (haus, Haus), and two when they are not
     * (schloss, a form of schließen, and das Schloss). {@code germanCase}: how the word lists write a word.
     */
    static boolean sameWord(Lookup kept, String typed, UnaryOperator<String> germanCase) {
        String a = Text.clean(kept.query), b = Text.clean(typed);
        return a.equals(b) || kept.source != Lang.DE || a.contains(" ") || germanCase.apply(a).equals(germanCase.apply(b));
    }

    /** One word, whatever its capital (haus, Haus), and not two with the same letters (rücken, der Rücken). */
    static boolean sameLetters(String a, String b) {
        return SameLetters.key(Lang.DE, a).equals(SameLetters.key(Lang.DE, b));
    }

    /**
     * The answer Recent keeps for the word looked up now, or null: under the word as it is shown, else as an older
     * version kept it, with its article or mark ({@code typed}: "the dog", "Hilfe!").
     */
    static Lookup kept(History recent, String word, String typed, Lang known, UnaryOperator<String> germanCase) {
        Lookup l = recent.find(word, known);
        if (l != null && sameWord(l, word, germanCase)) return l;
        return typed.length() > word.length() && Text.key(typed).contains(Text.key(word)) ? recent.find(typed, known) : null;
    }

    /**
     * Whether Recent has the noun written like this other word ("Schloss" for "schloss", a form of schließen): both
     * have one place in the list, and the noun keeps it.
     */
    static boolean nounKept(History recent, Lookup l, UnaryOperator<String> germanCase) {
        Lookup k = recent.find(l.query, l.source);
        return k != null && !sameWord(k, l.query, germanCase) && Character.isUpperCase(Text.clean(k.query).charAt(0));
    }

    /**
     * Whether an answer on screen is asked for again when there is internet: it came from the built-in dictionary or
     * from a compound's parts, or ({@code poor}) from the phone itself or an older version. A meaning the learner
     * chose stays.
     */
    static boolean refresh(Lookup l, boolean poor) {
        return l.sense.isEmpty() && (Dict.SERVICE.equals(l.service) || Compounds.SERVICE.equals(l.service) || poor);
    }

    /**
     * Whether the service's answer {@code r} takes the place of the dictionary's or a kept one: a real translation of
     * the same word, not the text given back and not an answer to a typo. {@code own}: the app's own "Did you mean"
     * (fur: für), which says nothing against the answer; {@code asked}: the service chosen in Settings, whose
     * backup gives one word without meanings. {@code r} is null when no service answered.
     */
    static boolean replaces(Lookup r, String own, boolean corrected, int asked) {
        if (r == null || corrected || echoes(r)) return false;
        boolean backup = asked == Services.GOOGLE && Services.NAMES[Services.MYMEMORY].equals(r.service);
        return !backup && (!r.hasSuggestion() || r.suggestion.equals(own));
    }

    /**
     * A better answer took the place of {@code before} on the page (Ader: حالت, then رگ): a word saved with its meaning
     * gets the better one. A meaning chosen or written by the learner stays, and so does one of several.
     */
    static boolean follow(Notebook nb, Lookup before, Lookup now) {
        if (!before.key().equals(now.key())) return false;
        String was = Notebook.summary(before);
        Notebook.Card c = nb.get(now.source, now.query);
        return c != null && c.back.equals(was) && nb.choose(now.source, now.query, was, Notebook.summary(now));
    }
}
