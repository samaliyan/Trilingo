package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The saved card of a word met while reading, also when an earlier version kept it under another title: "freuen" (now
 * sich freuen), "felt" (feel), "bist" (sein), "geschrieben" (schreiben). Such a card is this word's: nothing is saved
 * twice, and its review goes on. Pure Java.
 */
final class SavedCard {
    private SavedCard() {
    }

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
        c = bare.equals(title) ? null : nb.get(lang, bare);
        if (c != null && c.saved) return c;
        // "listen to", met before as listen
        int space = bare.indexOf(' ');
        if (space > 0) {
            c = lang == Lang.EN && bare.substring(space + 1).matches("to|at|for|of|about") ? nb.get(lang, bare.substring(0, space)) : null;
            return c != null && c.saved && alike(c.back, meaning) ? c : null;
        }
        Set<String> forms = forms(bare, lang, lists);
        if (lists.forms(written, lang).contains(bare) || words.find(written, lang, 0).word.equals(bare)) forms.add(written);
        // möchte, once kept as mögen; not Fahrerin as Fahrer
        if (!Character.isUpperCase(bare.charAt(0))) forms.addAll(lists.forms(bare, lang));
        forms.remove(bare);
        for (String x : forms) {
            c = nb.get(lang, x);
            // "left", saved as links, is not leave
            if (c != null && c.saved && (alike(c.back, meaning) || plain(words.find(x, lang, 0).word).equals(plain(bare)))) return c;
        }
        return null;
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

    private static String plain(String title) {
        return title.toLowerCase(Locale.ROOT).replaceFirst("^sich ", "");
    }
}
