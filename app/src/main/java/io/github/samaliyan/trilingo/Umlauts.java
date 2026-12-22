package io.github.samaliyan.trilingo;

import java.util.Locale;

/**
 * German words typed without ä, ö, ü or ß: "mude" → "müde", "strasse" → "Straße", "fuer" → "für".
 * A word that is not an English or German word is corrected for sure; a real English word that is much
 * rarer than the German one ("fur" / "für"), a rare German noun (Wahrung / Währung) and what may be a name
 * (Kuhn, Uber) only get a "Did you mean". An English text is left alone. Pure Java.
 */
final class Umlauts {
    private Umlauts() { }

    /** Corrected text, and whether it is sure (every changed word was unknown). */
    static final class Fix {
        final String text;
        final boolean sure;

        Fix(String text, boolean sure) {
            this.text = text;
            this.sure = sure;
        }
    }

    private static boolean hasUmlaut(String s) {
        for (char c : s.toCharArray()) if ("äöüßÄÖÜ".indexOf(c) >= 0) return true;
        return false;
    }

    /** The word as it is typed on a keyboard without ä, ö, ü and ß: Größe → groesse. */
    private static String spelled(String w) {
        return w.toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
    }

    /** The German word whose spelling with ae, oe, ue and ss is exactly the one typed (groesse: Größe, not große), or null. */
    private static String exactly(Words de, String lower) {
        for (String c : de.allSameKey(Words.fold(Lang.DE, lower.replace("ae", "a").replace("oe", "o").replace("ue", "u"))))
            if (hasUmlaut(c) && spelled(c).equals(lower)) return c;
        return null;
    }

    static Fix fix(String text, Words de, Words en) {
        return fix(text, de, en, null);
    }

    /**
     * @param isWord whether the noun list or the dictionary has a German word as it is typed, or null: such a word
     *               (Losung, not Lösung; ausdrucken, not ausdrücken) is never changed for sure
     * @return the fixed text, or null when nothing needs fixing
     */
    static Fix fix(String text, Words de, Words en, java.util.function.Predicate<String> isWord) {
        if (de == null || text == null || Text.persian(text)) return null;
        // English with a German-looking name or loanword in it (The Uber driver was late, Mr Muller is here)
        Lang read = en == null ? Lang.DE : Words.guessLatin(en, de, text);
        boolean several = Text.clean(text).contains(" ");
        if (several && read == Lang.EN) return null;
        String[] parts = text.split("(?<=[^A-Za-zÄÖÜäöüß])|(?=[^A-Za-zÄÖÜäöüß])");
        StringBuilder out = new StringBuilder();
        boolean changed = false, allSure = true;
        int words = 0;
        for (String t : parts) {
            if (!t.matches("[A-Za-z]{2,}")) {
                out.append(t);
                continue;
            }
            if (++words > 8) return null;          // a long sentence: leave it to the translation service
            String lower = t.toLowerCase(Locale.ROOT);
            String cand = lower.matches(".*(ae|oe|ue).*") ? exactly(de, lower) : null;
            if (cand == null || de.known(lower) || (en != null && en.known(lower))) cand = de.sameKey(Words.fold(Lang.DE, lower));
            if (cand == null || !hasUmlaut(cand)) {
                String alt = lower.replace("ae", "a").replace("oe", "o").replace("ue", "u");
                cand = null;
                // typed ae/oe/ue: the word with the umlaut, also when one without exists (schoen → schön, not schon)
                if (!alt.equals(lower))
                    for (String c : de.allSameKey(Words.fold(Lang.DE, alt))) if (hasUmlaut(c)) {
                        cand = c;
                        break;
                    }
                // "fuer" → "für" only when the ae/oe/ue spelling itself is not a word
                if (cand != null && (de.known(lower) || (en != null && en.known(lower)))) cand = null;
            }
            if (cand == null || !hasUmlaut(cand)) {
                out.append(t);
                continue;
            }
            int rDe = de.rank(lower), rEn = en == null ? -1 : en.rank(lower), rCand = de.rank(cand);
            boolean known = rDe >= 0 || rEn >= 0;
            boolean capital = Character.isUpperCase(t.charAt(0));
            boolean word = isWord != null && isWord.test(t), same = spelled(cand).equals(lower);
            // a noun of the noun list the word list lacks (Losung, Anhalt), and one word typed with a capital that is
            // no noun with an umlaut (Kuhn, Uber: a name), may be meant as they stand: only asked. Not when it is
            // spelled out (Schluessel, Naehe), nor a noun the word list writes small (Munze: münze, die Münze)
            if (!known && (word || capital && !several && !same && Character.isLowerCase(cand.charAt(0))
                    && !(isWord != null && isWord.test(Compounds.capital(cand))))) allSure = false;
            if (known) {
                int r = rDe >= 0 ? rDe : rEn;
                // the typed word is common enough, a word of its own (Ware, ausdrucken), or no noun (I plane, not
                // Pläne): keep it. Strasse is the same word as Straße, though.
                if ((long) rCand * 4 >= r || !same && (word || !capital && Character.isUpperCase(cand.charAt(0)))) {
                    out.append(t);
                    continue;
                }
                allSure = false;
            }
            String fixed = cand;
            if (capital && Character.isLowerCase(cand.charAt(0)))
                fixed = Character.toUpperCase(cand.charAt(0)) + cand.substring(1);
            out.append(fixed);
            changed = true;
        }
        // several words that do not read as German (doner kebab): only asked
        return changed ? new Fix(out.toString(), allSure && (!several || read == Lang.DE)) : null;
    }
}
