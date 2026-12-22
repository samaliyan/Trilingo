package io.github.samaliyan.trilingo;

import java.util.Locale;
import java.util.function.Predicate;

/**
 * The one-line reason given after a wrong der/die/das in Review: the ending rule of the lesson "Gender from the
 * word ending" (de-gender-endings) when the noun follows it, a note when it is an exception, "in a compound the
 * last part decides" for a real compound, else "learn it with its article". In the learner's explanation
 * language (Persian or English). The rules, the female form, the infinitive and the compound check are
 * {@link GenderTip}'s (the one table for Learn and Review); this class only words Review's line. Pure Java.
 */
final class ReviewGender {
    private ReviewGender() {
    }

    /**
     * The line for a card's German {@code word} (its article taken off), or null when it is no singular noun of
     * one gender (a plural form such as Kinder has no line: its article is die). {@code split}: its word parts
     * or null; {@code words} and {@code dict}: the German word list and dictionary, for the compound check
     * ({@link GenderTip#compoundHead}; none without them); {@code isVerb}: an infinitive (may be null; see
     * {@link GenderTip#infinitive}).
     */
    static String forWord(String word, Nouns n, Compounds.Split split, Words words, Dict dict, Predicate<String> isVerb,
                          boolean persian) {
        String w = SentenceFinder.stripArticle(word == null ? "" : word, Lang.DE);
        Nouns.Info info = ReviewModes.singular(w, n);
        if (info == null || info.pluralOnly || info.genders.size() != 1) return null;
        String gender = info.genders.get(0);
        String last = GenderTip.compoundHead(info.noun, gender, split, n, words, dict);
        return rule(info.noun, gender, last, persian, isVerb, GenderTip.masculine(n), !GenderTip.endsInMixedNoun(info.noun, gender, n));
    }

    /** As {@link #rule(String, String, String, boolean, Predicate, Predicate)}, with no verbs and no stems known. */
    static String rule(String noun, String gender, String lastPart, boolean persian) {
        return rule(noun, gender, lastPart, persian, null, null);
    }

    /**
     * The line for {@code noun} (without article) of {@code gender} ("m", "f", "n"). {@code lastPart}: the last
     * part of the noun as a compound with the same gender (Tür for Haustür), or null. {@code persian}: in
     * Persian, else English. {@code isVerb}: whether a word is an infinitive (das Essen); {@code isMasculine}:
     * whether a word is a der noun (the stem of a female form); either may be null.
     */
    static String rule(String noun, String gender, String lastPart, boolean persian, Predicate<String> isVerb,
                       Predicate<String> isMasculine) {
        return rule(noun, gender, lastPart, persian, isVerb, isMasculine, true);
    }

    /** As above; {@code exceptions}: an ending rule the noun does not follow is pointed out (not for das Haupttor). */
    private static String rule(String noun, String gender, String lastPart, boolean persian, Predicate<String> isVerb,
                               Predicate<String> isMasculine, boolean exceptions) {
        String w = Text.clean(noun);
        String article = Nouns.article(gender);
        String with = article + " " + w;
        if (gender.equals("m") && GenderTip.isTime(w)) return GenderTip.timesText(persian, with);
        GenderTip.Rule r = GenderTip.rule(w, article, isVerb, isMasculine);
        // the female form keeps its two examples (die Lehrerin, die Ärztin); the others show the card's noun
        // die Hausaufgabe: its last part (die Aufgabe) says more than "-e is usually die"
        boolean parts = lastPart != null && !lastPart.isEmpty() && !lastPart.equalsIgnoreCase(w);
        if (r != null && r.article.equals(article) && !(parts && w.endsWith("e"))) return r.text(persian, r.kind == GenderTip.FEMALE ? null : with);
        if (parts)
            return GenderTip.compoundText(article, lastPart, w, persian);
        String low = w.toLowerCase(Locale.GERMAN);
        if (exceptions && r != null && r.kind == GenderTip.ENDING) {
            String ending = r.ending(low), usual = r.article, e = dash(ending, persian);
            if (r.always)
                return persian ? "اسم " + with + " استثناست. " + e + " در این کلمه پسوند نیست، برای همین " + usual + " نمی‌گیرد."
                        : with + " is an exception: -" + ending + " here is not the ending that makes a noun " + usual + ".";
            return persian ? "اسم " + with + " استثناست. بیشتر اسم‌هایی که به " + e + " ختم می‌شوند " + usual + " می‌گیرند، ولی این یکی نه."
                    : with + " is an exception: most nouns ending in -" + ending + " are " + usual + ", but not this one.";
        }
        // der Kuchen, der Knochen: -chen that is no small form (das Zeichen is das all the same: no exception)
        if (exceptions && !gender.equals("n") && (r != null && r.kind == GenderTip.SMALL || GenderTip.smallLookalike(w, isVerb))) {
            String ending = low.endsWith("lein") ? "lein" : "chen";
            return persian ? "اسم " + with + " استثناست. " + dash(ending, true) + " در این کلمه پسوند کوچک‌کننده نیست."
                    : with + " is an exception: -" + ending + " here is not the small-form ending.";
        }
        return persian ? "از روی شکل این اسم نمی‌شود حرف تعریفش را فهمید. آن را با حرف تعریفش حفظ کنید: " + with + "."
                : "No ending rule for this one: learn it with its article: " + with + ".";
    }

    /** "-ung", kept left-to-right in Persian text (as the lessons write it). */
    private static String dash(String ending, boolean persian) {
        return persian ? "\u200E-" + ending + "\u200E" : "-" + ending;
    }
}
