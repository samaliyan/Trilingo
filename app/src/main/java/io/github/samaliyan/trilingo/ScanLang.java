package io.github.samaliyan.trilingo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The language of a scanned page and of a word tapped on it: the page's own words decide ("die", "war", "Not" are
 * German words on a German page and English ones on an English page), whatever language is being learned. Pure Java.
 */
final class ScanLang {
    private static final Pattern WORD = Pattern.compile("\\p{L}{2,}");

    private static final int COMMON = 200;

    private ScanLang() {
    }

    /**
     * English or German: the language more of the text's words belong to only; null when nothing in it tells (no words
     * of either, or the lists are not loaded).
     */
    static Lang page(String text, Words en, Words de) {
        return TextWords.detect(text, en, de);
    }

    /**
     * Whether a text whose language nothing tells was still read well: most of its words are known, in both languages
     * ("Hotel", "Bus / Taxi / Museum"). Of Persian writing read as Latin letters hardly one is.
     */
    static boolean readable(String text, Words en, Words de) {
        if (text == null || en == null || de == null) return false;
        int all = 0, known = 0;
        Matcher m = WORD.matcher(text);
        while (m.find()) {
            all++;
            if (m.group().length() >= 3 && (en.known(m.group()) || de.known(m.group()))) known++;
        }
        return known > 0 && known * 2 >= all;
    }

    /**
     * The language to look a tapped word up in: that of the block it stands in when enough of its words tell (the
     * English half of a page in two languages), else the page's, as long as that language has the word or its base form;
     * a word it does not have (a quote, a name, "Exit" on a German sign) is read as the word lists read it alone.
     * {@code r}: the word lists and dictionaries.
     */
    static Lang word(String word, String block, Lang page, Resolver r) {
        return word(word, block(block, page, r), r);
    }

    /** The same for a block whose language is known already ({@link #block}; null: nothing tells). */
    static Lang word(String word, Lang here, Resolver r) {
        Lang alone = r.guess(word);
        if (here == null) return alone == null ? Lang.EN : alone;
        if (has(r, word, here)) return here;
        Lang other = here == Lang.DE ? Lang.EN : Lang.DE;
        return has(r, word, other) || alone == other ? other : here;
    }

    /** The block's own language (three words or more that only one of the languages has, and few of the other), else the page's. */
    static Lang block(String text, Lang page, Resolver r) {
        Words en = r.en, de = r.de;
        if (text == null || en == null || de == null) return page;
        int e = 0, d = 0;
        Matcher m = WORD.matcher(text);
        while (m.find()) {
            boolean inE = en.known(m.group()), inD = de.known(m.group());
            if (inE && !inD) e++;
            else if (inD && !inE) d++;
        }
        return Math.max(e, d) < 3 || Math.max(e, d) < 3 * Math.min(e, d) ? page : d > e ? Lang.DE : Lang.EN;
    }

    /**
     * Whether a language has the word. The word lists were counted in films, so the German one has "on" too: a word that
     * only the other language's dictionary has, and that is one of the commonest there, does not count.
     */
    private static boolean has(Resolver r, String word, Lang l) {
        Words own = l == Lang.DE ? r.de : r.en, not = l == Lang.DE ? r.en : r.de;
        int a = own == null ? -1 : own.rank(word), b = not == null ? -1 : not.rank(word);
        if (a < 0) return !form(r, word, l).isEmpty();
        return b < 0 || b > COMMON || a < 10 * COMMON || !form(r, word, l).isEmpty() || form(r, word, l == Lang.DE ? Lang.EN : Lang.DE).isEmpty();
    }

    /** The dictionary's word that this one is or is a form of ("" for none). */
    private static String form(Resolver r, String word, Lang l) {
        Dict d = l == Lang.DE ? r.deDict : r.enDict;
        Words own = l == Lang.DE ? r.de : r.en;
        if (d != null && d.find(word) != null) return word;
        for (String f : r.forms(word, l)) if (d != null && d.find(f) != null || own != null && own.known(f)) return f;
        return "";
    }
}
