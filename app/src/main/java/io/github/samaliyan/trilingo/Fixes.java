package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The words a typo may be meant as, and the built-in dictionary's entries for them, from the app's word lists
 * ({@link Lexicon} in the app, the same files in the tests and in the lookup tool). Pure Java.
 */
final class Fixes {
    private final WordCheck.Lists lists;

    Fixes(WordCheck.Lists lists) {
        this.lists = lists;
    }

    /**
     * The word from the built-in dictionary, or null. {@code source} null = automatic: Persian script is
     * Persian; a Latin word only one dictionary has is taken from it. A word both have ("Gift", "Rat") is
     * left to the translation service unless {@code anyway} (then the more common one wins).
     */
    Lookup dictionary(String query, Lang source, boolean anyway, long now) {
        return Dict.choose(query, source, anyway, now, lists.dict(Lang.EN), lists.dict(Lang.DE), lists.words(Lang.EN), lists.words(Lang.DE));
    }

    /**
     * The closest known word (or sentence with its misspelt words fixed) for a typo in this language, or
     * null.
     */
    String closest(String typed, Lang lang) {
        String t = Text.clean(typed);
        // An English word written with a capital is usually a name: no guessing.
        if (t.isEmpty() || (lang == Lang.EN && Character.isUpperCase(t.charAt(0)) && !t.contains(" "))) return null;
        return Spelling.phrase(lists.words(lang), t);
    }

    /**
     * A German verb the lists do not have, made of a prefix and a verb they have (anräumen = an + räumen):
     * a real word, not a typo of a near one (abräumen).
     */
    boolean prefixVerb(String typed) {
        Words d = lists.words(Lang.DE);
        String t = Text.clean(typed).toLowerCase(Locale.ROOT);
        if (d == null || t.contains(" ") || !t.endsWith("n") || d.known(t)) return false;
        for (String p : Phrasal.PREFIXES) {
            if (!t.startsWith(p)) continue;
            String base = t.substring(p.length());
            if (base.length() >= 4 && (base.endsWith("en") || base.endsWith("ern") || base.endsWith("eln")) && d.known(base))
                return true;
        }
        return false;
    }

    /**
     * A long word with two typos (liblingsplaz → Lieblingsplatz): one-letter corrections do not reach it.
     * Only words of 9 letters or more, and only a correction that is still close; null when none.
     */
    String longFix(String typed, Lang lang) {
        String t = Text.clean(typed);
        if (t.length() < 9 || t.contains(" ") || Text.hasPersian(t)) return null;
        Spelling.Candidate best = null;
        for (Lang l : lang == null ? new Lang[]{Lang.DE, Lang.EN} : new Lang[]{lang}) {
            Words w = lists.words(l);
            if (w == null || Spelling.known(w, t)) return null;
            List<Spelling.Candidate> cs = Spelling.candidates(w, t, 2);
            if (!cs.isEmpty() && cs.get(0).cost < 0.85 && (best == null || cs.get(0).cost < best.cost)) best = cs.get(0);
        }
        return best == null ? null : best.word;
    }

    /** The best correction of one word in English or German (or Persian for Persian letters), or null. */
    String closestAny(String typed) {
        Spelling.Candidate c = bestAny(typed);
        return c == null ? null : c.word;
    }

    /**
     * As {@link #closestAny}, with how sure it is. A capitalised word is only corrected to a German word
     * (Termien → Termin); otherwise it is taken for a name.
     */
    Spelling.Candidate bestAny(String typed) {
        String t = Text.clean(typed);
        if (t.isEmpty() || t.contains(" ")) return null;
        if (Character.isUpperCase(t.charAt(0)) && !Text.hasPersian(t)) {
            List<Spelling.Candidate> d = Spelling.candidates(lists.words(Lang.DE), t, 1);
            return d.isEmpty() || Spelling.known(lists.words(Lang.EN), t) ? null : d.get(0);
        }
        List<Spelling.Candidate> c = spellings(t, null, 1);
        return c.isEmpty() ? null : c.get(0);
    }

    /** The built-in dictionary's entry for the word meant by a typo, when there is no internet; null when none is near. */
    Lookup closest(String typed, Lang lang, long now) {
        String c = lists.resolver().closest(typed, spellings(typed, lang, 2));
        return c == null ? null : dictionary(c, lang, true, now);
    }

    /**
     * Up to {@code max} spelling suggestions for one typed word, best first: in the given language, or (null)
     * in English and German together, or Persian for Persian letters.
     */
    List<Spelling.Candidate> spellings(String typed, Lang lang, int max) {
        String t = Text.clean(typed);
        List<Spelling.Candidate> out = new ArrayList<>();
        if (t.isEmpty() || t.contains(" ")) return out;
        List<Lang> langs = new ArrayList<>();
        if (lang != null) langs.add(lang);
        else if (Text.hasPersian(t)) langs.add(Lang.FA);
        else {
            langs.add(Lang.EN);
            langs.add(Lang.DE);
        }
        for (Lang l : langs) {
            Words w = lists.words(l);
            // known in one of the languages: no typo
            if (w != null && Spelling.known(w, t)) return new ArrayList<>();
        }
        for (Lang l : langs) out.addAll(Spelling.candidates(lists.words(l), t, max));
        out.sort((a, b) -> Double.compare(a.cost, b.cost));
        List<Spelling.Candidate> best = new ArrayList<>();
        for (Spelling.Candidate c : out) {
            boolean dup = false;
            for (Spelling.Candidate b : best) dup |= b.word.equalsIgnoreCase(c.word);
            if (!dup && best.size() < max) best.add(c);
        }
        return best;
    }

    /**
     * The best correction of a typed word, or null: automatic, in English and German both (the service may take
     * a German typo for English); a chosen language in that language only (an English word with a capital is
     * taken for a name).
     */
    Spelling.Candidate likely(String query, Lang chosen) {
        if (chosen == null) return bestAny(query);
        if (chosen == Lang.EN && Character.isUpperCase(query.charAt(0))) return null;
        List<Spelling.Candidate> all = spellings(query, chosen, 1);
        return all.isEmpty() ? null : all.get(0);
    }
}
