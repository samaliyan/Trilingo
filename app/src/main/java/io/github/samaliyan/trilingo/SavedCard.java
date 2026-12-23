package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The saved card of a word met while reading, also when an earlier version kept it under another title: "freuen" (now
 * sich freuen), "felt" (feel), "bist" (sein), "geschrieben" (schreiben). Such a card is this word's: nothing is saved
 * twice, and its review goes on. A noun's card is never the verb's or the adjective's of the same letters: die Suche
 * and suchen are two words. Pure Java.
 */
final class SavedCard {
    private SavedCard() {
    }

    /** Small words that each have a title of their own: meine is no form of meinen, seine none of sein. */
    private static final java.util.regex.Pattern OWN = java.util.regex.Pattern.compile("(?:(?:k|m|d|s)?ein|ihr|unser|eur|einig)(?:e[mnrs]?)?|euer");

    /** Forms of a verb with a title of their own: möchte, once mögen. */
    private static final Set<String> WOULD = new HashSet<>(Arrays.asList("möchte", "hätte", "würde", "wäre", "müsste", "könnte", "sollte", "dürfte"));

    /**
     * The card, or null when the word is not saved.
     *
     * @param title   the sheet's title (the word's dictionary form)
     * @param written the word as it was tapped, else the title
     * @param meaning the meaning shown, or ""
     */
    static Notebook.Card find(Notebook nb, WordInText words, Resolver lists, Lang lang, String title, String written, String meaning) {
        Notebook.Card c = nb.get(lang, title);
        if (c != null && c.saved) return c;
        String bare = lang == Lang.DE ? title.replaceFirst("^sich ", "") : title;
        if (lang == Lang.DE && OWN.matcher(bare).matches() && !title.equals("sein")) return null;
        c = bare.equals(title) ? null : nb.get(lang, bare);
        // "freuen", now sich freuen; not verlassen (leave) for sich verlassen (rely on)
        if (c != null && c.saved && fits(c, bare, lang, words, lists, meaning) && (near(c.back, meaning) || lists.deDict == null || lists.deDict.exact(bare) == null)) return c;
        // "listen to", met before as listen
        int space = bare.indexOf(' ');
        if (space > 0) {
            c = lang == Lang.EN && bare.substring(space + 1).matches("to|at|for|of|about") ? nb.get(lang, bare.substring(0, space)) : null;
            return c != null && c.saved && alike(c.back, meaning) ? c : null;
        }
        Set<String> forms = forms(bare, lang, lists);
        if (lists.forms(written, lang).contains(bare) || words.find(written, lang, 0).word.equals(bare)) forms.add(written);
        // möchte, once kept as mögen; not Fahrerin as Fahrer, actually as actual, leer as leeren
        if (lang == Lang.DE && WOULD.contains(bare)) forms.addAll(lists.forms(bare, lang));
        forms.remove(bare);
        if (lang == Lang.DE) forms.removeIf(x -> OWN.matcher(x).matches() && !x.equals(written));
        for (String x : forms) {
            c = nb.get(lang, x);
            // "left", saved as links, is not leave
            if (c != null && c.saved && fits(c, bare, lang, words, lists, meaning)
                    && (plain(words.find(x, lang, 0).word).equals(plain(bare)) || alike(c.back, meaning) && !another(x, bare, written, lang, lists))) return c;
        }
        return null;
    }

    /**
     * Whether the card may be the title's as far as its capital goes: Suche is not suchen. But "männer", typed small,
     * is Mann, and "Vergessen" or "Formeller", once kept as it stood at the beginning of a sentence, is vergessen, formell.
     */
    private static boolean fits(Notebook.Card c, String title, Lang lang, WordInText words, Resolver lists, String meaning) {
        if (lang != Lang.DE) return true;
        String w = Text.withoutMarks(c.word).replaceFirst("^(?i:der|die|das|eine?) ", "");
        if (w.isEmpty()) return false;
        boolean noun = Character.isUpperCase(title.charAt(0));
        if (Character.isUpperCase(w.charAt(0)) == noun) return true;
        if (noun) return Character.isUpperCase(words.find(w, lang, 0).word.charAt(0));
        if (!w.equals(c.word)) return false;
        Dict.Entry own = lists.deDict == null ? null : lists.deDict.exact(w);
        if (own != null) {
            // "Hast", kept with have, own, hurry: the verb of a question, not die Hast
            String first = c.back == null ? "" : KeyWords.plain(c.back.split("[,،;؛·/\\n]", 2)[0]);
            for (java.util.List<Lookup.Sense> ss : own.targets.values()) for (Lookup.Sense x : ss) for (String t : x.terms) if (KeyWords.plain(t).equals(first)) return false;
            return !first.isEmpty() && alike(first, meaning);
        }
        return w.equalsIgnoreCase(title) ? alike(c.back, meaning) : (lists.nouns == null || lists.nouns.exact(w) == null) && plain(words.find(w.toLowerCase(Locale.GERMAN), lang, 0).word).equals(plain(title));
    }

    /**
     * Whether a form of the title is another word all the same, though it means much the same: kühl (cool) beside kühlen,
     * Polen (Poland) beside der Pole, contents beside content. Not gesehen (seen), nor reading, met as was reading.
     */
    private static boolean another(String form, String title, String written, Lang lang, Resolver lists) {
        if (lang == Lang.EN) {
            if (form.equals(EnglishVerbs.past(title)) || form.equals(EnglishVerbs.participle(title)) && EnglishVerbs.isIrregular(title)) return false;
            Dict.Entry e = lists.enDict == null ? null : lists.enDict.exact(title);
            boolean verb = e != null && lists.enDict.firstKind(e).equals("verb");
            return !verb || form.endsWith("s") && !title.equals("be") || form.endsWith("ing") && !form.equals(written) && lists.enDict.exact(form) != null;
        }
        if (Character.isUpperCase(title.charAt(0))) return true;
        Dict.Entry e = lists.deDict == null ? null : lists.deDict.exact(form);
        // "weiß", kept with white, know, where Ich weiß is tapped again
        if (e == null || form.equals(written) || SeparatedVerbs.participle(title).equals(form)) return false;
        boolean verb = WordInText.has(e, "verb");
        return verb != (title.endsWith("n") && WordInText.has(lists.deDict.exact(title), "verb") || WOULD.contains(title));
    }

    /** The forms of a word that may have an entry of their own (bist, geschrieben; felt, lost). */
    private static Set<String> forms(String word, Lang lang, Resolver lists) {
        Set<String> out = new LinkedHashSet<>();
        if (lang == Lang.EN) {
            if (EnglishVerbs.isIrregular(word)) out.addAll(Arrays.asList(EnglishVerbs.past(word), EnglishVerbs.participle(word)));
            out.addAll(Arrays.asList(EnglishVerbs.pastRegular(word), EnglishVerbs.ing(word), EnglishVerbs.third(word), word + "'s"));
            if (word.equals("be")) out.addAll(Arrays.asList("am", "is", "are", "was", "were", "been"));
        } else if (lang == Lang.DE && Character.isUpperCase(word.charAt(0))) {
            Nouns.Info n = lists.nouns == null ? null : lists.nouns.exact(word);
            if (n != null) out.addAll(n.plurals);
        } else if (lang == Lang.DE) {
            Conjugation c = word.endsWith("n") ? GermanVerbs.conjugate(word) : null;
            if (c != null) {
                for (String tense : new String[]{"Present", "Simple past", "Imperative"}) {
                    Conjugation.Tense t = c.tense(tense);
                    if (t != null) for (String f : t.forms) if (f.indexOf(' ') < 0) out.add(f);
                }
                for (Conjugation.Info i : c.info) if (i.label.equals("Participle") && !i.value.matches("gefallen|geraten")) out.add(i.value);
            }
            // möchte: möchtest; blau: blaue
            for (String end : word.endsWith("te") ? new String[]{"n", "st", "t"} : new String[]{"e", "en", "er", "es", "em"}) if (c == null) out.add(word + end);
        }
        return out;
    }

    /** Whether two meanings have a word in common. */
    private static boolean alike(String a, String b) {
        if (a == null || b == null) return false;
        Set<String> have = new HashSet<>();
        for (String t : a.split("[,،;؛·/\\n]")) {
            String p = KeyWords.plain(t), en = p.matches("[a-z]+") ? EnglishVerbs.lemma(p) : null;
            have.add(p);
            have.add(en);                               // gelernt: learned
        }
        have.remove("");
        for (String t : b.split("[,،;؛·/\\n]")) if (have.contains(KeyWords.plain(t))) return true;
        return false;
    }

    /** As {@link #alike}, or with one word of the meanings in common: lohnen (be worth), sich lohnen (be worth it). */
    private static boolean near(String a, String b) {
        if (alike(a, b)) return true;
        if (a == null || b == null) return false;
        Set<String> have = new HashSet<>(Arrays.asList(a.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{M}\u200c]+")));
        for (String t : b.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{M}\u200c]+")) if (t.length() > 2 && !LIGHT.contains(t) && have.contains(t)) return true;
        return false;
    }

    /** Words that say nothing of a meaning by themselves. */
    private static final Set<String> LIGHT = new HashSet<>(Arrays.asList(("have make take get put give let become oneself something someone somebody with into from for the and not one's "
            + "sich etwas jemanden jemandem sein haben machen werden lassen für mit auf von کردن شدن دادن زدن گرفتن داشتن بودن آمدن رفتن کشیدن خوردن آوردن خود چیزی کسی").split(" ")));

    private static String plain(String title) {
        return title.toLowerCase(Locale.ROOT).replaceFirst("^sich ", "");
    }
}
