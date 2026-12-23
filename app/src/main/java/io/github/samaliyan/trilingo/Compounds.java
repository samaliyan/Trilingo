package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * German compound words: Marketingassistentin = Marketing + Assistentin, Bundesregierung = Bund(es) + Regierung.
 * Finds the parts (also when one part has a typo: "marketingassitentin" → Marketing + Assistentin), the
 * female form (-in), and a translation built from the parts' translations. Pure Java.
 */
final class Compounds {
    static final String SERVICE = "Word parts";
    /** Linking letters between parts: Arbeit-s-platz, Bund-es-regierung, Blume-n-topf, Kind-er-garten. */
    private static final String[] LINKS = {"es", "s", "en", "n", "er", "e"};
    /** Endings that look like words but make one word, not a compound (Freund-schaft, Gesund-heit). */
    private static final java.util.Set<String> SUFFIXES = new java.util.HashSet<>(java.util.Arrays.asList(
            "schaft", "heit", "keit", "ung", "nis", "tum", "ling", "chen", "lein", "ion", "tät", "ismus", "ist", "ler", "erin",
            "isch", "lich", "bar", "sam", "haft", "los", "ig", "end", "ern", "eln", "ieren"));

    /** One part: as it stands in the word ("Bundes") and its dictionary form ("Bund"). */
    static final class Part {
        final String shown, base;

        Part(String shown, String base) {
            this.shown = shown;
            this.base = base;
        }
    }

    static final class Split {
        final List<Part> parts;
        /** The whole word, written correctly, with its capital ("Marketingassistentin"). */
        final String word;
        /** True when a typo in a part was corrected. */
        final boolean corrected;
        /** For a female form (-in): the male form ("Marketingassistent"), else "". */
        final String male;

        Split(List<Part> parts, String word, boolean corrected, String male) {
            this.parts = parts;
            this.word = word;
            this.corrected = corrected;
            this.male = male;
        }
    }

    private final Words de;
    private final Nouns nouns;
    private final Dict dict;

    Compounds(Words de, Nouns nouns, Dict dict) {
        this.de = de;
        this.nouns = nouns;
        this.dict = dict;
    }

    /**
     * The parts of a German compound the app does not know as a whole, or null (not a compound, unknown
     * parts, or a known word — those have their own translation).
     */
    Split split(String typed) {
        return split(typed, false);
    }

    /** {@code known}: also split a word the app knows as a whole (for its meaning and picture: Lieblingsessen). */
    Split split(String typed, boolean known) {
        String w = Text.clean(typed);
        if (w.length() < 7 || w.contains(" ") || !w.matches("[A-Za-zÄÖÜäöüß]+") || de == null) return null;
        String low = w.toLowerCase(Locale.GERMAN);
        if (!known && isKnownWhole(low)) return null;
        List<Part> best = parts(low, 3);
        // a typo of a known word that only looks like a compound (bestalen: best + Alen, meant bestellen)
        if (best != null && !isKnownWhole(low) && weak(best) && !inflected(low) && typo(low) != null) return null;
        boolean corrected = false;
        // a typo is only looked for in a word of normal length: its checks grow with the cube of the length
        if (best == null && low.length() <= Words.MAX_TYPO_LEN && !isKnownWhole(low)) {
            best = fuzzy(low);
            corrected = best != null;
        }
        if (best == null || best.size() < 2) return null;
        StringBuilder word = new StringBuilder();
        for (Part p : best) word.append(p.shown.toLowerCase(Locale.GERMAN));
        Part last = best.get(best.size() - 1);
        // typed with a capital: a noun compound (Lieblingsessen: …Essen, not essen)
        if (Character.isUpperCase(w.charAt(0)) && Character.isLowerCase(last.base.charAt(0)) && nouns != null
                && nouns.exact(capital(last.base)) != null) {
            last = new Part(capital(last.shown), capital(last.base));
            best.set(best.size() - 1, last);
        }
        // a noun compound is written with a capital (Marketingassistentin); others not (hellblau)
        boolean noun = Character.isUpperCase(last.base.charAt(0));
        String whole = noun ? capital(word.toString()) : word.toString();
        return new Split(best, whole, corrected, noun ? male(whole, last.base) : "");
    }

    /**
     * The known word a typed word is a typo of, when it only looks like a compound of weak parts (bestalen is
     * bestellen, not best + Alen); else null. "Did you mean" offers it.
     */
    String typoOf(String typed) {
        String w = Text.clean(typed);
        if (w.length() < 7 || w.contains(" ") || !w.matches("[A-Za-zÄÖÜäöüß]+") || de == null) return null;
        String low = w.toLowerCase(Locale.GERMAN);
        if (isKnownWhole(low)) return null;
        List<Part> p = parts(low, 3);
        return p != null && weak(p) && !inflected(low) ? typo(low) : null;
    }

    /**
     * A split that a typo may also give: its last part (the word's head) is a noun the word list does not have or
     * has only among its rarest words (Alen, an old measure: best + Alen). Real compounds end in a common word
     * (Haus + Tür, Zeitung + Artikel), and a split ending in a verb form is left as it was. Also a split that
     * starts with a pronoun or an article (unsaren: uns + Aren, meant unseren): German compounds do not.
     */
    private boolean weak(List<Part> parts) {
        if (pronounFront(parts)) return true;
        String low = parts.get(parts.size() - 1).base.toLowerCase(Locale.GERMAN);
        int r = de.rank(low);
        return strength(low) >= 2 && (r < 0 || r >= RARE);
    }

    /** Word kinds no compound starts with. */
    private static final java.util.Set<String> NO_FRONT = new java.util.HashSet<>(java.util.Arrays.asList(
            "pronoun", "article", "determiner", "conjunction"));

    /** The first part is only a pronoun, article or conjunction in the dictionary (uns, dein, und). */
    private boolean pronounFront(List<Part> parts) {
        return dict != null && parts.size() > 1 && dict.only(parts.get(0).base, NO_FRONT);
    }

    /** From this rank on a word of the word list counts as rare. */
    private static final int RARE = 25000;
    /** Endings of an inflected form: Zeitungsartikeln, Fahrgästen, übersetzte are no typos of their base. */
    private static final String[] ENDINGS = {"n", "en", "s", "es", "e", "er", "ern", "em", "t", "te", "ten", "st"};

    /** Every part is a dictionary word or a noun, not only a word form (best, from beste). */
    private boolean words(List<Part> parts) {
        for (Part p : parts) if (strength(p.base) < 2) return false;
        return true;
    }

    /** An inflected form of a known word or of a compound of common words (Quadratmetern, vorkamen). */
    private boolean inflected(String low) {
        if (GermanVerbs.isKnownForm(low)) return true;
        for (String e : ENDINGS) {
            if (low.length() - e.length() < 4 || !low.endsWith(e)) continue;
            String stem = low.substring(0, low.length() - e.length());
            if (isKnownWhole(stem)) return true;
            List<Part> p = parts(stem, 3);
            if (p != null && !weak(p) && words(p)) return true;         // weak: also a pronoun in front
        }
        return false;
    }

    /**
     * Words checked by {@link #typo} and their answers ("" for none), for all instances (the check reads the
     * whole word list; a text's words are checked by a new instance each).
     */
    private static final java.util.Map<String, String> TYPOS = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) {
                    return size() > 256;
                }
            });

    /**
     * The known word close to {@code low} (one or two typical mistakes: bestalen → bestellen), or null. Real
     * compounds the list lacks are almost never this close to a known word.
     */
    private String typo(String low) {
        String known = TYPOS.get(low);
        if (known != null) return known.isEmpty() ? null : known;
        List<Spelling.Candidate> c = Spelling.candidates(de, low, 1);
        String fix = !c.isEmpty() && c.get(0).cost < 1.5 ? c.get(0).word : null;
        // the same word with another ending is an inflected form, not a typo
        if (fix != null) {
            String f = fix.toLowerCase(Locale.GERMAN);
            int same = 0;
            while (same < f.length() && same < low.length() && f.charAt(same) == low.charAt(same)) same++;
            if (same >= Math.min(f.length(), low.length()) - 1) fix = null;
        }
        TYPOS.put(low, fix == null ? "" : fix);
        return fix;
    }

    /** The word itself is known (Kühlschrank, Freundschaft): it needs no splitting. */
    boolean isKnownWhole(String low) {
        int r = de.rank(low);
        return (r >= 0 && r < 40000) || (dict != null && dict.has(low)) || (nouns != null && nouns.exact(capital(low)) != null);
    }

    /**
     * The best split of a lower-case word into up to {@code max} known parts. Of all splits the one whose
     * parts are dictionary words wins; then the longer last part (the part that decides the meaning).
     */
    private List<Part> parts(String low, int max) {
        List<Part> best = null;
        int bestScore = -1;
        for (int i = 3; i <= low.length() - 3; i++) {
            String tail = low.substring(i);
            if (!isNounOrWord(tail) || SUFFIXES.contains(tail)) continue;
            // a short last part that is only a word form, no noun or dictionary word (Couchsur|fing): no split
            if (tail.length() < 5 && strength(tail) < 2) continue;
            List<Part> front = front(low.substring(0, i), max - 1);
            if (front == null) continue;
            front.add(new Part(cased(tail), cased(tail)));
            int score = 0;
            for (Part p : front) score += strength(p.base);
            // the average strength: more parts must not win just by adding up (Assistent, not Assi + Stent)
            score = score * 100 / front.size() - front.size() * 50 + tail.length();
            if (score > bestScore) {
                bestScore = score;
                best = front;
            }
        }
        return best;
    }

    /** 3: in the built-in dictionary; 2: a known noun; 1: just a known word form. */
    private int strength(String part) {
        String low = part.toLowerCase(Locale.GERMAN);
        if (dict != null && dict.has(low)) return 3;
        if (nouns != null && nouns.exact(capital(low)) != null) return 2;
        return 1;
    }

    /** The front of a compound: one known word (maybe with a linking s/es/n…), or itself a compound. */
    private List<Part> front(String head, int max) {
        if (max < 1 || head.length() < 3) return null;
        // the word itself (Haus) or without a linking letter (Bundes → Bund, Lieblings → Liebling): the stronger
        Part best = isWord(head) ? new Part(cased(head), cased(head)) : null;
        int bestStrength = best == null ? 0 : strength(head);
        for (String link : LINKS) {
            if (head.endsWith(link) && head.length() - link.length() >= 3) {
                String base = head.substring(0, head.length() - link.length());
                if (isWord(base) && strength(base) > bestStrength) {
                    best = new Part(cased(head), cased(base));
                    bestStrength = strength(base);
                }
            }
        }
        if (best != null) return list(best);
        if (max >= 2) return parts(head, max);
        return null;
    }

    /**
     * What a compound's last part is in the name of a place or a family. One letter beside two known words such a
     * word is far more often a name than a typo (Frankfurt is no Krank + Furt, Hoffmann no Hof + Mann).
     */
    private static final java.util.Set<String> NAME_ENDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "burg", "burgs", "berg", "berge", "bergen", "dorf", "furt", "feld", "felde", "felder", "heim", "hausen", "bach", "stadt",
            "land", "länder", "lande", "mann", "meier", "stein", "steiner", "wald", "born", "kirchen", "kirche", "hafen", "brück", "brücken",
            "mund", "reich", "bauer", "kamp", "horst", "polis"));

    /** The typed part and the known word differ in their last letters only: another ending, no typing mistake. */
    private static boolean endingOnly(String typed, String fixed) {
        int same = 0;
        while (same < typed.length() && same < fixed.length() && typed.charAt(same) == fixed.charAt(same)) same++;
        return typed.length() - same <= 1 && fixed.length() - same <= 1;
    }

    /**
     * Whether {@code fixed} is what was meant by the part {@code typed} of a compound: a noun of the dictionary,
     * long enough that one letter hardly makes it another word, with the first letter as typed (nobody misses
     * that one: Düsseldorf is no Rüssel + Dorf), and different in more than its ending (Anmeldebestätigung is
     * right as it is, not Anmelden + Bestätigung).
     */
    private boolean meant(String typed, String fixed) {
        String f = fixed.toLowerCase(Locale.GERMAN);
        return typed.length() >= 6 && f.charAt(0) == typed.charAt(0) && !endingOnly(typed, f) && strength(f) >= 2
                && nouns != null && nouns.exact(capital(f)) != null;
    }

    /** What ends in one of these takes an s before the next part: Zulassung + Stelle = Zulassungsstelle. */
    private static String link(String part) {
        return part.matches(".*(ung|heit|keit|schaft|ion|tät)") ? "s" : "";
    }

    /** The parts known as they stand are nouns of the dictionary, of 4 letters or more (not um + s, wie + Baden). */
    private boolean nounsOnly(List<Part> parts) {
        for (Part p : parts)
            if (p.base.length() < 4 || strength(p.base) < 2 || !Character.isUpperCase(p.base.charAt(0))) return false;
        return true;
    }

    /**
     * A compound of known words, or a word one letter beside one. The second may be a name or a rare word as well
     * (Lufthansa, blockchain): nothing is put in its place, but it is not "no word" either.
     */
    boolean nearly(String typed) {
        String w = Text.clean(typed);
        if (w.length() < 7 || !w.matches("[A-Za-zÄÖÜäöüß]+") || de == null) return false;
        java.util.Map.Entry<String, Boolean> last = nearlyLast;
        if (last != null && last.getKey().equals(w)) return last.getValue();
        boolean yes = split(w, true) != null || fuzzy(w.toLowerCase(Locale.GERMAN), false) != null;
        nearlyLast = new java.util.AbstractMap.SimpleImmutableEntry<>(w, yes);
        return yes;
    }

    /** The last word asked for with {@link #nearly} and the answer: a kept word is judged on the screen's thread. */
    private volatile java.util.Map.Entry<String, Boolean> nearlyLast;

    /** One typing mistake in one part: the other part known exactly, the misspelled one one letter away. */
    private List<Part> fuzzy(String low) {
        return fuzzy(low, true);
    }

    /** {@code sure}: only when the word meant is plain ({@link #meant}), else any two parts that come near. */
    private List<Part> fuzzy(String low, boolean sure) {
        if (low.length() > Words.MAX_TYPO_LEN) return null;
        // one typo in a whole known word (Schmeterling → Schmetterling) is a spelling mistake, not a compound
        if (de.closest(low) != null) return null;
        // ae/oe/ue typed for ä/ö/ü (Duesseldorf, not Dussel + Dorf): left to the umlaut fix
        if (low.matches(".*(?<![eaqi])(ae|oe|ue).*")) return null;
        for (int i = 3; i <= low.length() - 4; i++) {
            String head = low.substring(0, i), tail = low.substring(i);
            List<Part> front = front(head, 2);
            // only a part of 5+ letters is corrected, and only to a noun or dictionary word (wlan is not plan)
            if (front != null && tail.length() >= 5 && (!sure || nounsOnly(front))) {
                String fixed = de.closest(tail);
                if (fixed != null && (!sure || meant(tail, fixed) && !NAME_ENDS.contains(fixed.toLowerCase(Locale.GERMAN))) && isNounOrWord(fixed.toLowerCase(Locale.GERMAN)) && strength(fixed) >= 2) {
                    Part f = front.get(front.size() - 1);
                    front.set(front.size() - 1, new Part(f.shown + link(f.shown), f.base));
                    front.add(new Part(cased(fixed), cased(fixed)));
                    return front;
                }
            }
            if (isNounOrWord(tail) && head.length() >= 5
                    && (!sure || !NAME_ENDS.contains(tail) && nounsOnly(list(new Part(cased(tail), cased(tail)))))) {
                String fixed = de.closest(head);
                if (fixed != null && (!sure || meant(head, fixed)) && isWord(fixed.toLowerCase(Locale.GERMAN)) && strength(fixed) >= 2) {
                    List<Part> out = list(new Part(cased(fixed) + link(fixed), cased(fixed)));
                    out.add(new Part(cased(tail), cased(tail)));
                    return out;
                }
            }
        }
        return null;
    }

    /** "Marketingassistentin" → "Marketingassistent" when the last part is a female form of a known noun. */
    private String male(String word, String last) {
        if (nouns == null || !last.endsWith("in") || last.length() < 6) return "";
        // a word of its own in -in that is not female (der Termin, das Benzin): no male form
        Nouns.Info self = nouns.exact(capital(last));
        if (self != null && !self.genders.contains("f")) return "";
        String m = last.substring(0, last.length() - 2);
        for (String c : new String[]{m, m.replace("ä", "a").replace("ö", "o").replace("ü", "u")}) {
            Nouns.Info i = nouns.lookup(capital(c));
            if (i != null && i.genders.contains("m")) return word.substring(0, word.length() - last.length()) + c.toLowerCase(Locale.GERMAN);
        }
        return "";
    }

    /** A known word of at least 3 letters (word list or built-in dictionary). */
    private boolean isWord(String low) {
        if (low.length() < 3) return false;
        int r = de.rank(low);
        return (r >= 0 && r < 40000) || (dict != null && dict.has(low));
    }

    private boolean isNounOrWord(String low) {
        return isWord(low) || (nouns != null && low.length() >= 3 && nouns.exact(capital(low)) != null);
    }

    /** Written as the word list has it (nouns with a capital, "blau" small). */
    private String cased(String low) {
        Dict.Entry e = dict == null ? null : dict.find(low);
        boolean noun = nouns != null && nouns.exact(capital(low)) != null;
        // the dictionary has a small word of the same letters, but the word is the noun (Daten in Datenschutz)
        if (e != null && noun && e.word.equals(low) && Character.isUpperCase(de.canonical(low).charAt(0))) return capital(low);
        if (e != null) return e.word;
        if (noun) return capital(low);
        return de.known(low) ? de.canonical(low) : low;
    }

    private static List<Part> list(Part p) {
        List<Part> l = new ArrayList<>();
        l.add(p);
        return l;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ translation from the parts

    private Dict english;

    /** The English dictionary, for parts that are English words (Marketing, Handy is not). */
    void setEnglish(Dict en) {
        english = en;
    }

    /**
     * {English, Persian} of one part: from the German dictionary; a female form (-in) through the male one
     * (Assistentin → Assistent); an English loanword (Marketing) from the English dictionary. Null if none.
     */
    String[] translate(String part) {
        Lookup l = dict.lookup(part, 0);
        if (l == null && part.endsWith("in") && part.length() > 5) l = dict.lookup(part.substring(0, part.length() - 2), 0);
        if (l != null) return new String[]{l.result(Lang.EN).text, l.result(Lang.FA).text};
        Lookup e = english == null ? null : english.lookup(part.toLowerCase(Locale.ROOT), 0);
        if (e != null) return new String[]{part.toLowerCase(Locale.ROOT), e.result(Lang.FA).text};
        return null;
    }

    /** What a part means, in one language: English, or Persian when only that is shown ({@link Shown}); "" for none. */
    String meaning(String part, java.util.Set<Lang> chosen) {
        String[] t = translate(part);
        if (t == null) return "";
        java.util.List<Lang> langs = Shown.of(Lang.DE, chosen);
        if (langs.contains(Lang.EN) && !t[0].isEmpty()) return t[0];
        return langs.contains(Lang.FA) && !t[1].isEmpty() ? t[1] : t[0];
    }

    /** "Daten (data) + Schutz (protection)": the parts with what each means, as far as the dictionary has them; "" for none. */
    String partsText(Split s, java.util.Set<Lang> chosen) {
        if (s == null || dict == null) return "";
        StringBuilder b = new StringBuilder();
        for (Part p : s.parts) {
            String m = meaning(p.base, chosen);
            if (b.length() > 0) b.append(" + ");
            b.append(p.base);
            if (!m.isEmpty() && !m.equalsIgnoreCase(p.base)) b.append(" (").append(m).append(')');
        }
        return b.toString();
    }

    /**
     * A translation built from the parts ("marketing assistant", "دستیار بازاریابی"): English keeps the German
     * order, Persian puts the main (last) part first. Null when a part has no translation.
     */
    Lookup lookup(Split s, long now) {
        if (dict == null) return null;
        List<String> en = new ArrayList<>(), fa = new ArrayList<>();
        for (Part p : s.parts) {
            String[] t = translate(p.base);
            if (t == null) return null;
            en.add(t[0]);
            fa.add(t[1]);
        }
        java.util.Collections.reverse(fa);
        String e = String.join(" ", en).toLowerCase(Locale.ROOT), f = String.join(" ", fa);
        List<Lookup.Result> rs = new ArrayList<>();
        List<Lookup.Sense> fs = new ArrayList<>(), es = new ArrayList<>();
        fs.add(new Lookup.Sense("noun", java.util.Collections.singletonList(f)));
        es.add(new Lookup.Sense("noun", java.util.Collections.singletonList(e)));
        for (Lang t : Lang.DE.targets()) rs.add(new Lookup.Result(t, t == Lang.FA ? f : e, t == Lang.FA ? fs : es));
        return new Lookup(s.word, Lang.DE, rs, SERVICE, now);
    }
}
