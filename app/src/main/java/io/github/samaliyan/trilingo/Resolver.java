package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What typed (or spoken) text is, before it is translated: a number ("8" → هشت / eight / acht), German without
 * umlauts (mude → müde), a German compound with a typo (marketingassitentin → Marketingassistentin), and which
 * language it is in. Also gives what can be answered without the internet (saved dictionary, numbers, compounds
 * built from their parts) and the dictionary forms of words (ging → gehen, Häuser → Haus, رفتم → رفتن).
 * The main screen, the bubble and the coverage check all use this. Pure Java.
 */
final class Resolver {
    final Words en, de;
    final Nouns nouns;
    final Dict enDict, deDict;
    final Compounds compounds;

    Resolver(Words en, Words de, Nouns nouns, Dict enDict, Dict deDict) {
        this.en = en;
        this.de = de;
        this.nouns = nouns;
        this.enDict = enDict;
        this.deDict = deDict;
        compounds = de == null ? null : new Compounds(de, nouns, deDict);
        if (compounds != null) compounds.setEnglish(enDict);
        small = new SmallNouns(this);
    }

    /** The app's own explanations of small words, or null. */
    volatile SmallWords explained;

    /** Which word a German word typed in small letters is (wand: die Wand). */
    final SmallNouns small;

    /** Typed text made ready for translating. */
    static final class Prepared {
        /** The text to translate. */
        String text;
        /** The text as typed, cleaned (the resolver may capitalise a noun: isch → Isch). */
        String typed;
        /** Its language when known here (forced, a number, a German compound); null = the service decides. */
        Lang source;
        /** For a number: its value, else -1. */
        long number = -1;
        /** A decimal number as typed ("3,5"), else null. */
        String decimal;
        /** The text was changed for sure (umlauts, a typo in a compound): "Showing results for …". */
        boolean corrected;
        /** A possible umlaut form ("Did you mean"), or null. */
        String hint;
        /** A German compound's parts, or null. */
        Compounds.Split split;
    }

    /**
     * @param forced the chosen language (null = automatic)
     * @param spoken the language of voice search, when the text was spoken (Persian voice writes "8" for هشت)
     */
    /** Common abbreviations: written out, they translate and have a meaning ("z.B." → "zum Beispiel"). */
    private static final java.util.Map<String, String[]> ABBREVIATIONS = new java.util.HashMap<>();

    static {
        String[][] list = {
                {"de", "z.b.", "zum Beispiel"}, {"de", "usw.", "und so weiter"}, {"de", "d.h.", "das heißt"},
                {"de", "u.a.", "unter anderem"}, {"de", "bzw.", "beziehungsweise"}, {"de", "ca.", "circa"},
                {"de", "evtl.", "eventuell"}, {"de", "ggf.", "gegebenenfalls"}, {"de", "z.t.", "zum Teil"},
                {"de", "u.u.", "unter Umständen"}, {"de", "vgl.", "vergleiche"}, {"de", "inkl.", "inklusive"},
                {"de", "zzgl.", "zuzüglich"}, {"de", "bzgl.", "bezüglich"}, {"de", "mfg", "mit freundlichen Grüßen"},
                {"de", "o.ä.", "oder Ähnliches"}, {"de", "s.o.", "siehe oben"}, {"de", "s.u.", "siehe unten"},
                {"de", "geb.", "geboren"}, {"de", "str.", "Straße"}, {"de", "nr.", "Nummer"},
                {"en", "e.g.", "for example"}, {"en", "i.e.", "that is"}, {"en", "etc.", "et cetera"},
                {"en", "asap", "as soon as possible"}, {"en", "fyi", "for your information"},
                {"en", "btw", "by the way"}, {"en", "aka", "also known as"}, {"en", "approx.", "approximately"},
                {"en", "vs.", "versus"}, {"en", "a.m.", "in the morning"}, {"en", "p.m.", "in the afternoon"},
        };
        for (String[] x : list) ABBREVIATIONS.put(x[1], new String[]{x[0], x[2]});
    }

    Prepared prepare(String typed, Lang forced, Lang spoken) {
        Prepared p = new Prepared();
        String q = Text.clean(typed);
        p.text = q;
        p.typed = q;
        p.source = forced;
        if (Numbers.decimalWords(q, Lang.EN) != null) {
            Lang l = forced != null ? forced : spoken != null ? spoken : Lang.FA;
            p.decimal = q;
            p.source = l;
            p.text = Numbers.decimalWords(q, l);
            return p;
        }
        String[] ab = ABBREVIATIONS.get(q.toLowerCase(Locale.ROOT).replace(" ", ""));
        if (ab != null && (forced == null || forced.code.equals(ab[0]))) {
            p.text = ab[1];
            p.source = Lang.EN.code.equals(ab[0]) ? Lang.EN : Lang.DE;
            p.corrected = true;
            return p;
        }
        long n = Numbers.parse(q);
        // a number written in words (einundzwanzig, چهل و دو): the same as its digits; small ones (acht) stay words
        long w = n < 0 ? Numbers.valueOf(q) : -1;
        if (w > 12) {
            Lang l = Numbers.languageOf(q, w);
            if (l != null && (forced == null || forced == l)) {
                p.number = w;
                p.source = l;
                p.text = Numbers.words(w, l);
                return p;
            }
        }
        if (n >= 0) {
            Lang l = forced != null ? forced : spoken != null ? spoken : Lang.FA;
            p.number = n;
            p.source = l;
            p.text = Numbers.words(n, l);
            return p;
        }
        String word = bare(q, forced);
        // "the end", "das Ende": the article says the language (not the space before a mark: سلام !, « dog »)
        String t = Text.withoutMarks(q);
        if (forced == null && t.contains(" ") && !word.contains(" ")) p.source = t.toLowerCase(Locale.ROOT).startsWith("the ") ? Lang.EN : Lang.DE;
        q = word;
        p.text = q;
        if (forced == null || forced == Lang.DE) {
            Umlauts.Fix uf = de == null ? null : Umlauts.fix(q, de, forced == Lang.DE ? null : en, this::germanWord);
            if (uf != null && uf.sure) {
                p.text = uf.text;
                p.corrected = true;
            } else if (uf != null && (forced == Lang.DE || !englishWord(q) || learning == Lang.DE && de.rank(uf.text) < COMMON)) {
                p.hint = uf.text;
            }
            if (p.hint == null && !p.corrected && learning == Lang.DE) p.hint = sharpS(q);
        }
        if (p.source != Lang.EN && p.source != Lang.FA && compounds != null && !p.corrected && !Text.persian(q)
                && !(en != null && en.known(q))) {
            Compounds.Split s = compounds.split(p.text);
            if (s != null && s.corrected) {
                // one letter beside a compound: it may be a typo (marketingassitentin), it may be a name or a word
                // the lists do not have (Frankfurt, blockchain). The text stays as typed, the compound is offered.
                // Only a dictionary word typed without its umlaut is corrected (Lieblingsgetrank: Lieblingsgetränk).
                if (deDict != null && deDict.exact(s.word) != null && !germanWord(p.text)
                        && Words.fold(Lang.DE, s.word).equals(Words.fold(Lang.DE, p.text))) {
                    p.text = s.word;
                    p.corrected = true;
                    p.source = Lang.DE;
                } else if (!Names.is(p.text) && !englishParts(p.text)) p.hint = s.word;
            } else if (s != null && (forced == Lang.DE || !englishParts(p.text))) {
                p.split = s;
                // split into German parts and not an English word: German (the service would guess English)
                if (forced == null) p.source = Lang.DE;
            } else if (s == null && p.hint == null) {
                // only looks like a compound (bestalen: best + Alen): "Did you mean bestellen?"
                p.hint = compounds.typoOf(p.text);
            }
        }
        // a German noun typed small that the service reads as another word: the word list writes it only with its
        // capital (stunden → Stunden, not the verb stunden "to defer"; dinge → Dinge, not dingen "to hire"), or it is
        // meant rather than the small word (wand: die Wand, not the past of winden; see SmallNouns)
        if ((forced == null || forced == Lang.DE) && p.split == null && !Text.persian(p.text)) {
            // ("tag" is English too: for someone not learning German the service says which it is)
            boolean german = p.source == Lang.DE || Words.guessLatin(en, de, p.text) == Lang.DE && (learning == Lang.DE || en == null || !en.known(p.text));
            String c = german ? small.noun(p.text) : null;
            if (c == null && !p.corrected && !small.staysSmall(p.text)) c = smallNoun(p.text);
            if (c == null && german) c = small.name(p.text);
            if (c != null) {
                p.text = c;
                p.source = Lang.DE;
            } else if (p.source == null && !p.corrected && en != null && en.known(p.text)) {
                // a name both languages write alike (iran: Iran); which of the two it is stays open
                String name = small.name(p.text);
                if (name != null && name.equals(en.canonical(p.text))) p.text = name;
            }
        }
        // a German noun typed with its capital, which English writes small (Band; Fuss, the German Fuß with ss):
        // German for someone learning German (the service and the word lists would take it for English)
        if (forced == null && p.source == null && !p.corrected) {
            String c = capitalNoun(p.text);
            if (c != null) {
                p.source = Lang.DE;
                if (!c.equals(p.text)) {
                    p.text = c;
                    p.corrected = true;
                    p.hint = null;                 // Gruss is Gruß now: not "Did you mean Grüß?" too
                }
            }
        }
        // one slip from a German word and in no English list (marketingassitentin): German, though the service may call
        // it English or Dutch and translate it as that
        if (forced == null && p.source == null && p.hint != null && !(en != null && en.known(p.text)) && !Names.is(p.text)) p.source = Lang.DE;
        // a word both languages have, read as German by someone learning German (war, Bank): decided here, so
        // the built-in dictionary's instant answer and the service both take it as German
        if (forced == null && p.source == null && Words.guessLatin(en, de, p.text) == null) {
            p.source = forLearner(p.text);
            String c = p.source == Lang.DE ? small.noun(p.text) : null;
            if (c == null && p.source == Lang.DE) c = small.name(p.text);
            if (c != null) p.text = c;
        }
        return p;
    }

    /** Nouns whose "eine …" is a phrase of its own (eine Menge: a lot, eine Reihe: a number of). */
    private static final java.util.Set<String> A_LOT = new java.util.HashSet<>(java.util.Arrays.asList(
            "Menge", "Reihe", "Paar", "Mal", "Haufen", "Weile", "Bisschen", "Million", "Milliarde"));

    /**
     * The word itself, for a word typed (or marked in another app) with what stands around it: "Haus.", „Danke!“,
     * "das Haus", "ein Tisch", "the dog", خانه؟ — so the dictionary, Recent and the noun's own page know it. Only a
     * word they have; the article only when it is the noun's one (das Haus), not der Band or die Band, which are
     * two words. Else the text as it is.
     */
    String bare(String text, Lang forced) {
        String t = Text.withoutMarks(text), noun = Text.persian(t) ? null : withoutArticle(t, forced);
        if (noun != null) return noun;
        return t.equals(text) || marked(text, t) || !inLists(t, forced) ? text : t;
    }

    /** The mark belongs to the text: the dictionary writes it (Stimmt!, Es geht.), or it makes a verb an order (Wait!). */
    private boolean marked(String text, String t) {
        if (deDict != null && deDict.exact(text) != null || enDict != null && enDict.exact(text) != null) return true;
        if (!text.endsWith("!") || Text.persian(t)) return false;
        if (t.equals("Achtung") || t.equals("Gesundheit")) return true;      // watch out, bless you: not respect, health
        Dict.Entry e = enDict == null ? null : enDict.exact(t.toLowerCase(Locale.ROOT));
        if (e != null && mainly(e, "verb")) return true;
        if (deDict == null || deDict.find(t) != null) return false;                 // Bitte!, Danke!
        Dict.Entry v = deDict.exact(t.toLowerCase(Locale.GERMAN) + "n");
        return GermanVerbs.knownLemma(t) != null || v != null && mainly(v, "verb");      // Komm!, Warte!
    }

    /** The noun of "das Haus", "ein Tisch", "the dog", or null. */
    private String withoutArticle(String t, Lang forced) {
        int i = t.indexOf(' ');
        if (i < 0 || t.indexOf(' ', i + 1) >= 0) return null;
        String art = t.substring(0, i).toLowerCase(Locale.GERMAN), w = t.substring(i + 1);
        if (art.equals("the")) {
            Dict.Entry e = forced == Lang.DE || enDict == null || enDict.find(t) != null ? null : enDict.exact(w);
            return e != null && mainly(e, "noun") ? w : null;
        }
        if (forced == Lang.EN || nouns == null || deDict != null && deDict.find(t) != null) return null;
        boolean a = art.equals("ein") || art.equals("eine");
        if (!a && !art.equals("der") && !art.equals("die") && !art.equals("das")) return null;
        Nouns.Info n = nouns.exact(Compounds.capital(w));
        if (n == null || !n.noun.equals(Compounds.capital(w)) || n.genders.size() > 1 || a && A_LOT.contains(n.noun)) return null;
        String own = n.articles();
        return own.equals(art) || a && !n.pluralOnly && own.equals("die") == art.equals("eine") ? n.noun : null;
    }

    /** The word (or phrase) is one of the dictionaries, the word lists or the noun list. */
    private boolean inLists(String t, Lang forced) {
        if (Text.persian(t)) return Dict.persian(t, enDict, deDict, 0) != null;
        return forced != Lang.DE && (en != null && en.known(t) || enDict != null && enDict.has(t))
                || forced != Lang.EN && (de != null && de.known(t) || deDict != null && deDict.has(t) || nouns != null && nouns.exact(t) != null);
    }

    /** The first word kind the dictionary gives the word. */
    private static boolean mainly(Dict.Entry e, String kind) {
        for (List<Lookup.Sense> s : e.targets.values()) if (!s.isEmpty()) return kind.equalsIgnoreCase(s.get(0).pos);
        return false;
    }

    /** Among the first words of the German list: such a word is offered for an English one too (fur: für). */
    private static final int COMMON = 300;

    /** The noun list or the German dictionary has the word as it is typed. */
    private boolean germanWord(String w) {
        Dict.Entry e = deDict == null ? null : deDict.exact(w);
        if (e != null && e.word.equals(w) || nouns != null && nouns.exact(w) != null) return true;
        // a verb of the dictionary with a prefix (ausdrucken, to print out); be-, ent-, er- and zer- make no new ones
        // (befordern, erzahlen: befördern, erzählen), and zuenden is zünden
        if (deDict != null && w.endsWith("n") && w.equals(w.toLowerCase(Locale.GERMAN)) && !w.matches("(be|ent|er|zer).*|.*ue.*"))
            for (String pre : Phrasal.PREFIXES)
                if (w.startsWith(pre) && w.length() > pre.length() + 4 && deDict.exact(w.substring(pre.length())) != null) return true;
        return false;
    }

    /** One word that is English and not German (store, fur, manner): right as it stands. */
    private boolean englishWord(String w) {
        return en != null && en.known(w) && Words.guessLatin(en, de, w) == Lang.EN;
    }

    /**
     * The common German word with ß typed with ss, which is an English word too (gross: groß), for someone learning
     * German; else null.
     */
    private String sharpS(String q) {
        if (de == null || !q.contains("ss") || q.contains(" ") || de.known(q)) return null;
        for (String c : de.allSameKey(Words.fold(Lang.DE, q)))
            if (c.contains("ß") && c.replace("ß", "ss").equalsIgnoreCase(q) && de.rank(c) < 3000) return c;
        return null;
    }

    /**
     * The German noun a word with a capital is, for someone learning German: the word itself when the noun list
     * has it (Band), else with ß for ss (Fuss → Fuß); null when it is not one, or English writes it with a
     * capital too (a name).
     */
    String capitalNoun(String text) {
        if (learning != Lang.DE || nouns == null || text == null) return null;
        String t = Text.clean(text);
        if (t.length() < 3 || t.contains(" ") || Text.hasPersian(t) || !Character.isUpperCase(t.charAt(0))
                || !t.substring(1).equals(t.substring(1).toLowerCase(Locale.GERMAN))) return null;
        if (en != null && en.known(t) && Character.isUpperCase(en.canonical(t).charAt(0))) return null;
        if (nouns.exact(t) != null) return readAsEnglish(t) ? null : t;
        String ss = t.replace("ss", "ß");
        return !ss.equals(t) && nouns.exact(ss) != null && (de == null || !de.known(t)) ? ss : null;
    }

    /**
     * A German noun typed small that the word list has only with its capital ("stunden": Stunden; "dinge":
     * Dinge), not as a word of its own (essen, pinkeln stay); null otherwise, or when it is an English word.
     */
    String smallNoun(String text) {
        if (de == null || nouns == null || text == null) return null;
        String t = Text.clean(text);
        if (t.length() < 3 || t.contains(" ") || !t.equals(t.toLowerCase(Locale.GERMAN)) || !t.matches("[a-zäöüß]+")) return null;
        if (en != null && en.known(t) || deDict != null && deDict.exact(t) != null) return null;
        String c = de.canonical(t);
        if (c.equals(t) || !c.equalsIgnoreCase(t) || !Character.isUpperCase(c.charAt(0))) return null;
        for (String v : de.allSameKey(Words.fold(Lang.DE, t))) if (v.equals(t)) return null;
        return nouns.exact(c) != null ? c : null;
    }

    /**
     * A word typed small that is also made of two English words (armrest, bootcamp, wanderlust), or an English word
     * with an ending (kindergartener): not taken for a German compound, the service says which language it is.
     */
    boolean englishParts(String text) {
        String w = Text.clean(text);
        if (en == null || !w.matches("[a-z]{6,40}")) return false;
        for (String e : new String[]{"s", "er", "ers", "ing"})
            if (w.endsWith(e) && w.length() - e.length() >= 7 && en.known(w.substring(0, w.length() - e.length()))) return true;
        for (int i = 3; i <= w.length() - 3; i++) if (englishPart(w.substring(0, i)) && englishPart(w.substring(i))) return true;
        return false;
    }

    private boolean englishPart(String w) {
        int r = en.rank(w);
        return r >= 0 && r < 25000 && Character.isLowerCase(en.canonical(w).charAt(0)) && enDict != null && enDict.has(w);
    }

    /** English or German for Latin text (word lists, then German compounds, then the learner's language); null when unsure. */
    Lang guess(String text) {
        Lang g = Words.guessLatin(en, de, text);
        if (g != null || text == null || Text.persian(text)) return g;
        String t = Text.clean(text);
        if (compounds != null && !t.contains(" ") && !(en != null && en.known(t)) && !englishParts(t)) {
            Compounds.Split s = compounds.split(t, true);
            if (s != null && !s.corrected) return Lang.DE;
        }
        return forLearner(t);
    }

    /**
     * The language being learned (German or English; null = not known), which decides a word both lists have:
     * see {@link #forLearner}.
     */
    volatile Lang learning;

    /**
     * German for a single word both word lists have, when German is being learned and the word reads as German:
     * a noun written with its capital as the German list writes it ("Bank", "Art", "Tor"), or a small word more
     * common in German than in English ("war" is the 33rd German word, a form of sein; "bald", "also", "fast"), if
     * it is a word of the German dictionary or very common.
     * The service would take these for English (war → جنگ). Null otherwise: someone learning English keeps the
     * service's choice, and a lower-case "bank" or "kind" stays English.
     */
    Lang forLearner(String text) {
        if (learning != Lang.DE || en == null || de == null || text == null) return null;
        String t = Text.clean(text);
        if (t.length() < 2 || t.contains(" ") || Text.hasPersian(t) || !Text.hasLetter(t)) return null;
        int rd = de.rank(t);
        if (rd < 0) return null;
        if (readAsEnglish(t)) return Lang.EN;
        String canon = de.canonical(t);
        if (Character.isUpperCase(canon.charAt(0))) return Character.isUpperCase(t.charAt(0)) ? Lang.DE : null;
        int re = en.rank(t);
        if (re < 0) return Lang.DE;
        if (rd >= re || rd >= 5000) return null;
        // a form of a German word that is an English word of its own (hole, lag, sage, leg; not war, a very common
        // one): not sure, so the service decides
        return rd < 100 || deDict == null || deDict.exact(t) != null || enDict == null || enDict.exact(t) == null ? Lang.DE : null;
    }

    /**
     * The other language (German or English) that also has the word a lookup was read in, with another meaning (fast,
     * read as German: also English; gift read as English: also German Gift), or null. Not for Hand, Name or Arm, which
     * mean the same in both, nor for a word that is plainly one of the two.
     */
    Lang alsoIn(Lookup l) {
        String q = l == null ? "" : Text.clean(l.query);
        if (q.isEmpty() || q.contains(" ") || l.source == Lang.FA || enDict == null || deDict == null) return null;
        Lang other = l.source == Lang.DE ? Lang.EN : Lang.DE;
        Lang plain = Words.guessLatin(en, de, q);
        if (plain != null) return null;
        Dict.Entry e = other == Lang.EN ? enDict.exact(q.toLowerCase(Locale.ROOT)) : deDict.exact(q);
        if (e == null && other == Lang.DE) e = deDict.exact(Compounds.capital(q));
        if (e == null || rude(e)) return null;
        // the same meaning: the entry translates it with the word itself, or with the translation shown
        Lookup.Result r = l.result(other);
        for (List<Lookup.Sense> senses : e.targets.values()) for (Lookup.Sense s : senses) for (String t : s.terms) {
            if (t.equalsIgnoreCase(q)) return null;
            for (Lookup.Result x : l.results) if (Text.clean(x.text).equalsIgnoreCase(t)) return null;
        }
        return r != null && Text.clean(r.text).equalsIgnoreCase(q) ? null : other;
    }

    /** The word's first meaning is a vulgar one (English dick, German Puff), nothing to offer unasked. */
    private static boolean rude(Dict.Entry e) {
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        if (fa == null || fa.isEmpty() || fa.get(0).terms.isEmpty()) return false;
        String first = fa.get(0).terms.get(0);
        return first.contains("رکیک") || first.contains("فاحشه");
    }

    /**
     * A word of the German list as it is suggested while typing: the noun when it was begun with a capital, or when
     * the dictionary has no small word (the list writes "schloss" of schließen, the dictionary has das Schloss).
     */
    String suggested(String w, boolean capital) {
        if (w.isEmpty() || Character.isUpperCase(w.charAt(0)) || nouns == null || deDict == null) return w;
        String c = Compounds.capital(w);
        if (!capital && small.noun(w) != null) return c;
        // (habe, macht: the verb's form, not die Habe, die Macht)
        return nouns.exact(c) != null && deDict.exact(c) != null
                && (capital || deDict.exact(w) == null && !(hasKind(deDict.exact(c), "noun") && w.matches("[a-zäöüß]+"))) ? c : w;
    }

    /** A German word as it is offered ("Did you mean"), whatever its case: schule is the noun Schule, not a form of schulen. */
    String offered(String w) {
        return suggested(germanCase(w), false);
    }

    /**
     * A word typed with a capital that is English all the same, as at the start of a sentence: only the English
     * dictionary has it (Food, City, Turkey: the German word list knows them from films), or the German word is
     * rare beside the English one (Police, Country, Rain). "Not" is need in German, though "not" is so common.
     */
    private boolean readAsEnglish(String t) {
        if (enDict == null || deDict == null || t.length() < 2 || !Character.isUpperCase(t.charAt(0))) return false;
        Dict.Entry e = enDict.find(t), d = deDict.exact(t);
        if (e == null || !e.word.equalsIgnoreCase(t)) return false;
        if (OWN_GERMAN.contains(t)) return false;
        Nouns.Info n = nouns == null ? null : nouns.exact(t);
        boolean loan = true;
        if (n != null) for (String p : n.plurals) loan &= p.isEmpty() || p.endsWith("s");
        if (d != null) return e.rank < 100 && d.rank > 1100 && loan || d.rank > 2500 && e.rank * 4 < d.rank;
        // a common German word the dictionary happens to lack stays German
        if (deDict.find(t) != null || de != null && en != null && de.rank(t) >= 0 && de.rank(t) * 2 < rank(en, t)) return false;
        // so does a noun of the list with a German plural (Lack, Quote, Beet, Halter); English are the most common words
        // (More, Thing, Dress), what German texts hardly have (Dentist, Player), loan words with their -s or without a
        // plural (City, Food), and what both languages call the same (Atom)
        if (n == null || e.rank < 1400 || de == null || de.rank(t) < 0 || en != null && de.rank(t) / 8 > rank(en, t)) return true;
        return loan || Dict.hasTerm(e, Lang.DE, t);
    }

    /** German nouns the rules above would take for the English word of the same letters, which means something else. */
    private static final java.util.Set<String> OWN_GERMAN = set("Mode Taste These Slip Tick Tube Ass Dung Gram Lid Billion Interpret Lack "
            + "Moderation Abort");

    private static int rank(Words words, String w) {
        int r = words.rank(w);
        return r < 0 ? Integer.MAX_VALUE : r;
    }

    /**
     * An answer without the internet, or null: a number in words, the built-in dictionary, or a German compound
     * translated from its parts. {@code anyway}: also a word both dictionaries have (no service to decide).
     */
    Lookup offline(Prepared p, boolean anyway, long now) {
        if (p.number >= 0) return number(p.number, p.source, now);
        if (p.decimal != null) {
            List<Lookup.Result> rs = new ArrayList<>();
            for (Lang t : p.source.targets()) {
                List<Lookup.Sense> senses = new ArrayList<>();
                senses.add(new Lookup.Sense("number", java.util.Collections.singletonList(Numbers.decimalWords(p.decimal, t))));
                rs.add(new Lookup.Result(t, Numbers.decimalWords(p.decimal, t), senses));
            }
            return new Lookup(p.text, p.source, rs, NUMBER, now);
        }
        Lookup d = smallGerman(p, anyway, now);
        if (d == null) d = nounFirst(p, now);
        if (d == null) d = Dict.choose(p.text, p.source, anyway, now, enDict, deDict, en, de);
        if (d == null && phrasal != null && (p.source == null || p.source == Lang.EN)) d = phrasal.lookup(p.text, now);
        if (d != null) return d;
        // a verb form that only looks like a compound (kauftest: kaufen, no Kauf + Test)
        String verb = p.split == null ? null : verbReading(p.text);
        if (verb != null) return formOf(p.text, deDict.exact(verb), null, "verb", now);
        // fassungsloser is an adjective in -los, no "version loser"
        if (p.split != null && compounds != null && !p.split.word.endsWith("loser")) {
            Lookup c = compounds.lookup(p.split, now);
            if (c != null) return c;
        }
        return null;
    }

    /**
     * A German word typed small which the dictionary has only with its capital: the noun (wetter: das Wetter), with
     * the verb or the adjective it is a form of after it (spiel: das Spiel, spielen). Where that is what nearly
     * everybody means, it comes first (macht: machen, then die Macht; kleine: klein, then die Kleine). Null for
     * other words, and for one that may be English when no German is asked for.
     */
    private Lookup smallGerman(Prepared p, boolean anyway, long now) {
        String q = Text.clean(p.text);
        // read as the noun already (spiel: das Spiel): the verb's meanings still come after the noun's
        if (p.typed != null && !q.equals(p.typed) && q.equals(small.noun(p.typed)) && smallNoun(p.typed) == null) q = p.typed;
        if (deDict == null || p.source != null && p.source != Lang.DE || !q.matches("[a-zäöüß]{2,}") || q.equals("selbst")) return null;
        Dict.Entry noun = deDict.find(q);
        if (noun == null || !noun.word.equals(Compounds.capital(q))) return null;
        if (p.source == null) {
            if (Words.guessLatin(en, de, q) == Lang.EN) return null;
            int e = enDict == null ? -1 : enDict.rank(q);
            if (e >= 0 && (!anyway || e <= noun.rank)) return null;
        }
        String v = verbReading(q), a = adjectiveBase(q);
        Dict.Entry verb = v == null ? null : deDict.exact(v), adj = a == null ? null : deDict.exact(a);
        if (!hasKind(noun, "noun")) return verb != null || adj != null || !forms(q, Lang.DE).isEmpty() ? null : deDict.lookup(q, now);
        String kind = small.kind(q, noun, verb, adj);
        if (kind.equals("adjective")) return formOf(q, adj, noun, "adjective", now);
        if (kind.equals("verb")) return formOf(q, verb, noun, "verb", now);
        Lookup l = deDict.lookup(noun.word, now);
        if (l != null && verb != null) l = Dict.joined(l, verb, "verb", false, "");
        if (l != null && adj != null) l = Dict.joined(l, adj, "adjective", false, "");
        return l;
    }

    /**
     * Whether a small word that is also a noun of the dictionary is a form of the adjective {@code adj} or of the verb
     * {@code verb} (null: of none) rather than the noun: what the letters and the ranks say (see {@link SmallNouns}).
     */
    String kindOfSmall(String q, Dict.Entry noun, Dict.Entry verb, Dict.Entry adj) {
        if (adj != null && (IRREGULAR_DE.containsKey(q) || adj.rank * 2 < noun.rank
                || nouns != null && nouns.exact(noun.word) != null && nouns.exact(noun.word).plurals.isEmpty() && adj.rank < noun.rank
                // an adjective with its ending that is a noun as well (alte: die Alte; not junge: der Junge, liebe: die Liebe)
                // nor süßen, frischen, made of the adjective (but die Wache is no form of wach)
                || verb != null && verb.word.equals(adj.word + "en") && !q.equals("wache") && adj.rank < verb.rank && adj.rank < noun.rank
                || (verb == null || adj.rank < verb.rank) && nouns != null && nouns.exact(noun.word + "r") != null
                && (adj.rank < noun.rank || q.endsWith("e"))))
            return "adjective";
        return verb != null && verbFirst(q, verb, noun) ? "verb" : "noun";
    }

    /** {@link #nounFirst(String)} as an answer: the noun (Fragen: die Frage), then the small word (fragen). */
    private Lookup nounFirst(Prepared p, long now) {
        if (p.source != null && p.source != Lang.DE || p.source == null && enDict != null && enDict.find(p.text) != null) return null;
        String q = Text.clean(p.text), noun = nounFirst(q);
        Lookup l = noun == null ? null : formOf(q, deDict.exact(noun), null, "noun", now);
        return l == null ? null : Dict.joined(l, deDict.find(q), null, false, noun);
    }

    /**
     * The noun a word with a capital is a plural of (or the dative of one: Tagen, Gründen), where the dictionary has
     * only a small word with the same letters: Stunden is die Stunde, not stunden (to defer); Fragen die Frage before
     * fragen. Null for other words, and where hardly anybody means the noun (Bleiben, Lachen; Wegen).
     */
    String nounFirst(String word) {
        String q = Text.clean(word);
        if (deDict == null || nouns == null || !q.matches("[A-ZÄÖÜ][a-zäöüß]{2,}") || deDict.exact(q) != null || VERB_FIRST.contains(q)) return null;
        Dict.Entry small = deDict.find(q);
        if (small == null || Dict.FUNCTION.contains(deDict.firstKind(small)) || deDict.firstKind(small).equals("adverb")) return null;
        String plural = commonest(nouns.singulars(q));
        if (plural != null) return plural;
        // the dative only of a noun about as common as the verb (Grüßen, Spielen; not Gehören, Wachsen)
        if (!q.endsWith("n")) return null;
        List<String> of = nouns.singulars(cut(q, 1));
        Nouns.Info same = nouns.exact(cut(q, 1));               // Fingern: die Finger, der Finger
        if (same != null && same.isPlural(cut(q, 1)) && !of.contains(same.noun)) of.add(same.noun);
        String dative = commonest(of);
        return dative != null && entryRank(dative) * 4 <= small.rank * 7 ? dative : null;
    }

    private String commonest(List<String> of) {
        String best = null;
        for (String s : of) {
            Dict.Entry e = deDict.exact(s);
            if (e != null && hasKind(e, "noun") && (best == null || e.rank < entryRank(best))) best = s;
        }
        return best;
    }

    /** Found by reading all words of {@link #nounFirst}: the plural is hardly ever meant, or of a noun few know (die Melde). */
    private static final java.util.Set<String> VERB_FIRST = set("Beten Bleiben Ficken Führen Lachen Melden Schenken Schneiden Dauern "
            + "Heiraten Schauen Suchen Lieben Lauten Nähern Drücken Besitzen Halten Steigen Borgen Klatschen Winken Betreffen Malen "
            + "Sinnen Stürzen Loben Streichen Schlucken");

    /** Whether a word is a verb at the beginning of its sentence: "Fragen Sie …", "Stellen wir …", "Suche ich …". */
    static boolean opensWithVerb(String sentence, String word) {
        return sentence != null && java.util.regex.Pattern.compile("(?:^|[.!?:…\\n–—-])[\\s\"„“”»«‚‘'(]*" + java.util.regex.Pattern.quote(word)
                + "\\s+(?:Sie|sie|wir|ich|ihr|du|er|es|man|uns|mich|mir)(?![\\p{L}])").matcher(sentence).find();
    }

    /**
     * The verb form rather than the noun of the same letters: modal and irregular verbs that are more common than
     * the noun (hast, muss, würde; not fahrt, which is only "ihr fahrt"), the er-form (macht, sucht), and the
     * ich-form of a verb much more common than its noun (mache, suche; but reise is die Reise). An order without
     * an ending (spiel, ruf) is the noun first.
     */
    private boolean verbFirst(String q, Dict.Entry verb, Dict.Entry noun) {
        if (GermanVerbs.isModal(verb.word)) return true;
        if (GermanVerbs.knownLemma(q) == null && !q.endsWith("e") && !q.endsWith("t") || GermanVerbs.isImperativeOnly(q)
                || verb.word.equals(q + "en")) return false;
        if (q.endsWith("e")) return verb.rank < 100 || verb.rank * 1.6 < noun.rank;
        return verb.rank < noun.rank && (!onlyYou(q, verb.word) || verb.rank * 5 < noun.rank);
    }

    /** Only "ihr fahrt": no other person of the verb has the form. */
    private static boolean onlyYou(String q, String verb) {
        Conjugation c = GermanVerbs.conjugate(verb);
        if (c != null) for (Conjugation.Tense x : c.tenses)
            for (int i = 0; i < x.forms.length; i++) if (x.forms[i].equals(q) && !x.persons[i].equals("ihr")) return false;
        return true;
    }

    /** A word with the meaning of its verb or adjective, then of the noun with the same letters (null = none). */
    private Lookup formOf(String q, Dict.Entry base, Dict.Entry noun, String kind, long now) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : Lang.DE.targets()) {
            List<Lookup.Sense> senses = new ArrayList<>(), all = base.targets.get(t);
            if (all != null) for (Lookup.Sense s : all) if (s.pos.equals(kind)) senses.add(s);
            if (senses.isEmpty()) return null;
            rs.add(new Lookup.Result(t, senses.get(0).terms.get(0), senses));
        }
        Lookup l = new Lookup(q, Lang.DE, rs, Dict.SERVICE, now, "", base.word, "");
        return noun == null ? l : Dict.joined(l, noun, "noun", false, base.word);
    }

    /**
     * The verb of the dictionary a small German word is really a form of: one whose table has it (macht, kauftest),
     * or an order without its ending (spiel, frag). Not a word that only ends like one (bett is no form of beten).
     */
    String verbReading(String word) {
        String q = Text.clean(word);
        if (deDict == null || !q.matches("[a-zäöüß]{2,}")) return null;
        String known = GermanVerbs.knownLemma(q);
        if (known != null && !known.equals(q) && hasVerb(known)) return known;
        String best = null;
        for (String v : GermanVerbs.lemmas(q))
            if (!v.equals(q) && hasVerb(v) && inTable(v, q) && (best == null || deDict.exact(v).rank < deDict.exact(best).rank)) best = v;
        return best != null ? best : hasVerb(q + "en") ? q + "en" : null;
    }

    private boolean hasVerb(String v) {
        Dict.Entry e = deDict.exact(v);
        return e != null && hasKind(e, "verb");
    }

    /** One of the verb's forms of one word, or its participle. */
    private static boolean inTable(String verb, String form) {
        Conjugation c = GermanVerbs.conjugate(verb);
        if (c == null) return false;
        for (Conjugation.Tense t : c.tenses) for (String f : t.forms) if (f.equals(form)) return true;
        for (Conjugation.Info i : c.info) if (i.label.equals("Participle") && i.value.equals(form)) return true;
        return false;
    }

    /**
     * The built-in dictionary's entry of an inflected word's base form, for when no answer came from the internet
     * (habe → haben, Häuser → Haus, went → go, رفتم → رفتن), or null. The word's language is the one chosen, else
     * the one the word lists read it as; only a base form the dictionary has, in that language.
     */
    Lookup offlineBase(String text, Lang forced, long now) {
        String q = Text.clean(text);
        if (q.isEmpty()) return null;
        Lang l = forced != null ? forced : Text.hasPersian(q) ? Lang.FA : guess(q);
        if (l != null) {
            Lookup d = base(q, l, now);
            // a language only guessed from the word's parts (appoints is no App + …) is not sure
            if (d != null || forced != null || l == Lang.FA) return d;
            Words own = l == Lang.EN ? en : de, other = l == Lang.EN ? de : en;
            if (own != null && own.known(q) && !(other != null && other.known(q))) return null;
        }
        // in none of the word lists (lebtest, "rufe an"), or in both (jobs): the language it is a form in, first the one
        // whose list has it more often, else the one being learned
        boolean english = learning == Lang.EN || en != null && Character.isLowerCase(q.charAt(0)) && en.known(q)
                && (de == null || rank(en, q) < rank(de, q));
        Lookup d = base(q, english ? Lang.EN : Lang.DE, now);
        return d != null ? d : base(q, english ? Lang.DE : Lang.EN, now);
    }

    /** Verbs nearly always said with "sich", which have an entry without it too (Das freut mich): freut → sich freuen. */
    private static final java.util.Set<String> MOSTLY_SELF = set("freuen");

    private Lookup base(String q, Lang l, long now) {
        for (String b : q.contains(" ") ? phraseForms(q, l) : forms(q, l)) {
            if (b.equalsIgnoreCase(q)) continue;
            if (l == Lang.DE && MOSTLY_SELF.contains(b) && deDict != null && deDict.exact("sich " + b) != null) b = "sich " + b;
            Lookup d = l == Lang.FA ? Dict.persian(b, enDict, deDict, now) : Dict.choose(b, l, true, now, enDict, deDict, en, de);
            if (d == null && l == Lang.EN && phrasal != null) d = phrasal.lookup(b, now);
            if (d != null && d.source == l) return d;
        }
        // a verb the dictionary has only with its "sich": freuen, freut → sich freuen
        if (l == Lang.DE && !q.contains(" ") && deDict != null && Character.isLowerCase(q.charAt(0))) {
            List<String> verbs = new ArrayList<>(GermanVerbs.lemmas(q));
            verbs.add(0, q);
            for (String v : verbs) if (deDict.exact("sich " + v) != null) return Dict.choose("sich " + v, l, true, now, enDict, deDict, en, de);
        }
        return null;
    }

    /** The English phrasal verbs, for an answer without internet; null until they are read. */
    volatile Phrasal phrasal;

    private static final java.util.Set<String> PRONOUNS = set("ich du er sie es wir ihr man i you he she it we they");
    private static final java.util.Set<String> REFLEXIVE = set("mich dich sich uns euch mir dir");
    private static final java.util.Set<String> ARTICLES = set("der die das den dem des ein eine einen einem einer eines the a an");

    private static java.util.Set<String> set(String words) {
        return new java.util.HashSet<>(java.util.Arrays.asList(words.split(" ")));
    }

    /**
     * What a verb form or a noun written in several words is of, best first: "sich umziehen", "ich ziehe mich um" →
     * umziehen, "rufe an" → anrufen, "habe gekauft" → kaufen, "die Häuser" → Haus; "got up" → get up; می روم → رفتن.
     * Other phrases give nothing.
     */
    private List<String> phraseForms(String q, Lang l) {
        List<String> out = new ArrayList<>();
        if (l == Lang.FA) return PersianForms.phrase(q, this::persianVerb, this::persianNoun);
        List<String> w = new ArrayList<>(java.util.Arrays.asList(q.split(" ")));
        String first = w.get(0).toLowerCase(Locale.ROOT);
        if (w.size() > 5 || l == Lang.DE && deDict == null || l == Lang.EN && enDict == null) return out;
        if (w.size() == 2 && ARTICLES.contains(first)) return withArticle(first, w.get(1), l);
        if (w.size() == 2 && first.equals("am") && w.get(1).endsWith("sten")) {                  // am schönsten
            add(out, adjectiveBase(w.get(1)), q);
            return out;
        }
        boolean pronoun = PRONOUNS.contains(first), reflexive = false;
        if (pronoun) w.remove(0);
        if (l == Lang.DE) reflexive = w.removeIf(x -> REFLEXIVE.contains(x.toLowerCase(Locale.ROOT)));
        if (w.isEmpty() || !pronoun && !reflexive && w.size() < 2) return out;
        List<String> verbs = l == Lang.DE ? germanPhrase(w) : englishPhrase(w);
        // "es gibt" and "es geht" are no giving and going
        if (first.equals("es") && (verbs.contains("geben") || verbs.contains("gehen"))) return out;
        for (String v : verbs) {
            // a form with an entry of its own is not the base form (du bist: sein; not "wounded": wound, wind)
            String lemma = !pronoun || !w.contains(v) ? null : l == Lang.DE ? GermanVerbs.knownLemma(v) : EnglishVerbs.knownLemma(v);
            if (lemma != null && !lemma.equals(v) && (l == Lang.DE ? deDict : enDict).exact(lemma) != null) add(out, lemma, q);
            if (reflexive) add(out, "sich " + v, q);
            add(out, v, q);
        }
        return out;
    }

    /** The noun after its article in any case ("den Häusern"); not after the article of another noun ("die Band"). */
    private List<String> withArticle(String article, String noun, Lang l) {
        List<String> out = new ArrayList<>();
        if (l == Lang.EN) {
            Dict.Entry e = enDict.find(noun);
            if (!"the a an".contains(article) || e != null && !hasKind(e, "noun")) return out;
            if (e != null) add(out, e.word, "");
            else for (String b : forms(noun, l)) if ((e = enDict.find(b)) != null && hasKind(e, "noun")) add(out, b, "");
            return out;
        }
        String cap = Compounds.capital(noun);
        Nouns.Info n = nouns == null ? null : nouns.exact(cap);
        if (deDict.exact(cap) == null) {
            for (String b : nounForms(cap)) if (deDict.exact(b) != null) add(out, b, "");
        } else if (n != null && (!set("der die das ein eine").contains(article) || (" " + n.articles() + " ").contains(" " + article + " ")
                || article.equals("ein") && !n.articles().equals("die") || article.equals("eine") && n.articles().contains("die"))) add(out, cap, "");
        return out;
    }

    /** The verb of "umziehen", "rufe an", "habe gekauft", "wird gehen" (without its pronouns). */
    private List<String> germanPhrase(List<String> w) {
        List<String> out = new ArrayList<>();
        String first = w.get(0).toLowerCase(Locale.GERMAN), last = w.get(w.size() - 1).toLowerCase(Locale.GERMAN);
        if (w.size() == 1) {
            add(out, hasVerb(first) ? first : verbReading(first), "");
            // a verb the dictionary has only with its "sich" (ich freue mich: sich freuen)
            if (out.isEmpty()) for (String v : GermanVerbs.lemmas(first)) if (deDict.exact("sich " + v) != null) add(out, v, "");
            return out;
        }
        if (w.size() > 2) return out;
        if (first.equals("zu")) {
            if (hasVerb(last)) add(out, last, "");
            return out;
        }
        if (java.util.Arrays.asList(SEPARABLE).contains(last)) {
            List<String> verbs = new ArrayList<>(GermanVerbs.lemmas(first));
            String known = GermanVerbs.knownLemma(first);
            if (known != null) verbs.add(0, known);
            verbs.add(first + "en");
            for (String v : verbs) if (hasVerb(last + v)) add(out, last + v, "");
            return out;
        }
        String aux = GermanVerbs.knownLemma(first);
        if (!"haben".equals(aux) && !"sein".equals(aux) && !"werden".equals(aux)) return out;
        if ("werden".equals(aux) && hasVerb(last)) add(out, last, "");
        String v = verbReading(last);
        if (v == null) v = separable(last);
        Conjugation c = v == null ? null : GermanVerbs.conjugate(v);
        if (c != null) for (Conjugation.Info i : c.info) if (i.label.equals("Participle") && i.value.equals(last)) add(out, v, "");
        return out;
    }

    /** The verb of "goes", "is going", "has gone", or the phrasal verb of "got up", "looking for". */
    private List<String> englishPhrase(List<String> w) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < w.size(); i++) w.set(i, w.get(i).toLowerCase(Locale.ROOT));
        if (w.size() > 1 && set("am is are was were be been have has had will would").contains(w.get(0))) w = w.subList(1, w.size());
        String rest = String.join(" ", w.subList(1, w.size())), first = w.get(0);
        List<String> verbs = new ArrayList<>();
        Dict.Entry e = enDict.find(first);
        if (e != null && hasKind(e, "verb")) verbs.add(e.word);
        for (String b : forms(first, Lang.EN)) if ((e = enDict.find(b)) != null && hasKind(e, "verb")) verbs.add(b);
        for (String v : verbs)
            if (rest.isEmpty()) add(out, v, "");
            else if (phrasal != null && phrasal.meaning(v + " " + rest) != null) add(out, v + " " + rest, "");
        return out;
    }

    /**
     * The closest word that is surely meant for a word nothing knows, for the built-in dictionary's answer without
     * internet; null when none is near (monday is no money, Iran no iron). A word with a capital may be a name: only
     * a German noun is put in its place. A form of a word is no typo.
     */
    String closest(String typed, List<Spelling.Candidate> near) {
        String q = Text.clean(typed), past = regularPast(q);
        if (past != null) return past;
        if (near.isEmpty() || near.get(0).cost >= (q.length() < 6 ? NEAR : NEAR_LONG) || Names.is(q)) return null;
        String c = near.get(0).word;
        // a word typed small is no German noun when an English word is as close (thier: their, not das Tier)
        if (near.size() > 1 && Character.isLowerCase(q.charAt(0)) && Character.isUpperCase(c.charAt(0)) && en != null
                && en.known(near.get(1).word) && near.get(1).cost - near.get(0).cost < 0.1) c = near.get(1).word;
        if (Character.isUpperCase(q.charAt(0)) && (nouns == null || nouns.exact(c) == null)) return null;
        for (Lang l : Text.hasPersian(q) ? new Lang[]{Lang.FA} : new Lang[]{Lang.EN, Lang.DE}) {
            // an English form nothing explains is none: writting is writing, no form of "writ"
            for (String b : forms(q, l)) if (l != Lang.EN || enDict == null || enDict.find(b) != null) return null;
        }
        return c;
    }

    /** The irregular verb a learner gave a regular past (eated, buyed, writed, runned: eat, buy, write, run), or null. */
    private String regularPast(String q) {
        if (en == null || enDict == null || !q.matches("[a-z]{3,}ed") || en.known(q)) return null;
        String s = cut(q, 2);
        for (String b : new String[]{s, s + "e", s.charAt(s.length() - 1) == s.charAt(s.length() - 2) ? cut(s, 1) : s})
            if (EnglishVerbs.isIrregular(b) && enDict.find(b) != null) return b;
        return null;
    }

    /**
     * As far a word may be from what was typed. In a word of up to five letters one wrong letter is as often another
     * word (Iran, iron); in a longer one a missing or wrong letter is a typo nine times out of ten (Wohnug, Kühlschrak).
     */
    private static final double NEAR = 0.85, NEAR_LONG = 1.4;

    /** A number in the two other languages: the word, the ordinal as a second form, and how a year is said. */
    static Lookup number(long n, Lang source, long now) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : source.targets()) {
            List<Lookup.Sense> senses = new ArrayList<>();
            List<String> forms = new ArrayList<>();
            forms.add(Numbers.words(n, t));
            senses.add(new Lookup.Sense("number", forms));
            List<String> ord = new ArrayList<>();
            ord.add(Numbers.ordinal(n, t));
            senses.add(new Lookup.Sense("ordinal", ord));
            // the same digits read as a year: 1990 is neunzehnhundertneunzig, nineteen ninety
            List<String> year = Numbers.yearWords(n, t);
            if (!year.isEmpty() && (n < 2000 || t == Lang.EN)) senses.add(new Lookup.Sense("year", year));
            rs.add(new Lookup.Result(t, Numbers.words(n, t), senses));
        }
        return new Lookup(Numbers.words(n, source), source, rs, NUMBER, now);
    }

    static final String NUMBER = "Number";

    // ------------------------------------------------------------------ dictionary forms

    /**
     * "tisch" → "Tisch": the case the word list (or the noun list) writes. A small word of the dictionary stays small
     * (leidtun is no Leidtun, haltbar no Bar), unless its noun is what is meant (ei → Ei, see {@link SmallNouns}).
     */
    String germanCase(String word) {
        String w = Text.clean(word);
        if (w.isEmpty() || w.contains(" ")) return w;
        // a noun typed with its capital stays one, though the word list writes a more common small word the same
        // way (Schale, not "schale" of schal; Weise, not weise; Schloss, not "schloss" of schließen)
        if (Character.isUpperCase(w.charAt(0)) && (nouns != null && nouns.exact(w) != null
                || deDict != null && deDict.find(w) != null && deDict.find(w).word.equals(w))) return w;
        if (deDict != null && deDict.exact(w) != null && (SameLetters.two(w) || small.noun(w) == null)) return w;
        if (de != null && de.known(w)) return de.canonical(w);
        if (nouns == null || !Character.isLowerCase(w.charAt(0)) || nouns.lookup(w) == null) return w;
        String c = Compounds.capital(w);
        if (nouns.exact(c) != null) return c;
        // only its end is a noun (balkonstuhl: Balkonstuhl): an adjective or a verb may end like one (industriell: die
        // Elle, haltbar: die Bar, fettarm: der Arm, wiederverwenden)
        if (w.matches(".+(iell|atisch)") || ableTo(w)) return w;
        Compounds.Split s = compounds == null ? null : compounds.split(w);
        if (s != null && !s.corrected) {
            // (plants of the balcony, though pflanzen is a verb too: a verb's first part is no noun)
            boolean plural = GermanVerbs.isInfinitive(w) && nouns.exact(Compounds.capital(s.parts.get(0).base)) != null;
            return Character.isLowerCase(s.word.charAt(0)) && !plural ? w : c;
        }
        return GermanVerbs.isInfinitive(w) || w.matches(".+(haft|los|sam|weise)") ? w : c;
    }

    /** An adjective in -bar made of a verb: haltbar (halten), unhaltbar, wiederverwendbar; not Minibar. */
    private boolean ableTo(String w) {
        if (!w.endsWith("bar") || w.length() < 6) return false;
        String verb = w.substring(w.startsWith("un") ? 2 : 0, w.length() - 3) + "en";
        return GermanVerbs.isInfinitive(verb) && !verb.endsWith("ien") || de != null && de.known(verb);
    }

    private static final String[] SEPARABLE = {"zusammen", "kennen", "zurück", "weiter", "wieder", "heraus", "hinaus", "herum", "fest",
            "fort", "nach", "auf", "aus", "bei", "ein", "her", "hin", "los", "mit", "vor", "weg", "dazu", "ab", "an", "um", "zu"};

    /** The infinitive of a separable verb's participle or zu-form (aufgestanden, aufzustehen → aufstehen), or null. */
    String separable(String low) {
        for (String p : SEPARABLE) {
            if (!low.startsWith(p) || low.length() < p.length() + 5) continue;
            String rest = low.substring(p.length());
            String inner = null;
            if (rest.startsWith("ge")) inner = GermanVerbs.lemma(rest);
            if ((inner == null || inner.equals(rest)) && rest.startsWith("zu")) inner = rest.substring(2);
            if (inner == null || inner.equals(rest) || !inner.endsWith("n")) continue;
            String verb = p + inner;
            if (de == null || de.known(verb) || deDict != null && deDict.has(verb)) return verb;
        }
        return null;
    }

    /**
     * Other forms to look a word up under when it has no entry itself, best first: the singular, the infinitive,
     * the adjective without its ending, the male form of -in, the last part of a compound
     * (ging → gehen, Häuser → Haus, kleinen → klein, Lehrerin → Lehrer, Schreibtischlampe → Lampe;
     * went → go, children → child; رفتم → رفتن, کتاب‌ها → کتاب).
     */
    List<String> bases(String word, Lang lang) {
        List<String> out = forms(word, lang);
        LastPart part = lang == Lang.DE ? lastPart(word) : null;
        if (part != null) add(out, part.base, Text.clean(word));
        return out;
    }

    /**
     * {@link #bases} without the last part of a compound: only words the typed one is really a form of, whose word
     * kind takes that ending (Nichte is no form of nicht, James none of jam, ausgelacht none of acht).
     */
    List<String> forms(String word, Lang lang) {
        List<String> out = new ArrayList<>();
        String w = Text.clean(word);
        if (w.isEmpty() || w.contains(" ")) return out;
        if (lang == Lang.DE) germanForms(out, w);
        else if (lang == Lang.EN) englishForms(out, w);
        else persianForms(out, w);
        return out;
    }

    private void germanForms(List<String> out, String w) {
        String low = w.toLowerCase(Locale.ROOT);
        List<String> noun = nounForms(w);
        boolean lower = Character.isLowerCase(w.charAt(0));
        // a form known for sure (ging → gehen, hätte → haben), an adjective of the dictionary without its
        // ending (schöne → schön, größer → groß, besten → gut), then verbs guessed by the rules that are
        // words of the dictionary (wartet → warten, not waren; echte is no form of "echen")
        String known = GermanVerbs.knownLemma(low);
        String adj = adjectiveBase(low);
        // a small word that takes endings, before a noun with the same letters (seine: sein, no old dative of das Sein)
        String small = null;
        if (deDict != null) for (String end : new String[]{"en", "em", "er", "es", "e"})
            if (small == null && low.endsWith(end) && low.length() - end.length() >= 3) {
                Dict.Entry p = deDict.exact(low.substring(0, low.length() - end.length()));
                if (p != null && declined(p)) small = p.word;
            }
        List<String> guessed = new ArrayList<>();
        for (String v : GermanVerbs.lemmas(low)) if (!v.equals(known) && (deDict == null || verbOfDict(v) || listedVerb(v))) guessed.add(v);
        if (deDict == null && guessed.size() > 1) guessed = guessed.subList(0, 1);
        // several words: the more common first (vermisst: vermissen, not vermessen)
        else if (de != null) guessed.sort((a, b) -> Integer.compare(rankOr(a), rankOr(b)));
        // both a verb form and an adjective (heiße: ich heiße, heiß; gleiche: gleich, ich gleiche): the
        // more common word first; the translation service's base form decides later (MeaningSource)
        boolean adjFirst = adj != null && (known == null || moreCommon(adj, known));
        // typed in lower case, a verb form comes first (gefahren → fahren, not die Gefahr), and an
        // adjective before a noun (jungen → jung, roten → rot)
        if (lower) add(out, separable(low), w);
        // at the start of a sentence a verb, a pronoun or an adjective is meant, no old dative (Kaufe, Seine, Gute; but
        // nach Hause) and no plural of a much rarer noun (Warte: warten, not der Wart)
        boolean late = !lower && noun.size() == 1 && lateNoun(w, noun.get(0), known, guessed);
        if (!lower && !late) for (String n : noun) add(out, n, w);
        if (adjFirst) add(out, adj, w);
        add(out, known, w);
        add(out, adj, w);
        if (lower || late) for (String v : guessed) add(out, v, w);
        if (lower || late) add(out, small, w);
        for (String n : noun) add(out, n, w);
        if (!lower) for (String v : guessed) add(out, v, w);
        // a du-imperative: mach, hör, sag, frag → machen, hören, sagen, fragen
        if (lower && out.isEmpty() && deDict != null && (verbOfDict(low + "en") || listedVerb(low + "en"))) add(out, low + "en", w);
        if (deDict == null) return;
        if (out.isEmpty()) add(out, participleOf(low), w);
        // a small word that takes endings (meine, ihrem, vielen → mein, ihr, viel); not "Nichte" (nicht), "oberen" (ober)
        for (String end : new String[]{"en", "em", "er", "es", "e"})
            if (low.endsWith(end) && low.length() - end.length() >= 3) {
                Dict.Entry p = deDict.exact(low.substring(0, low.length() - end.length()));
                if (p != null && (declined(p) || ENDING_WORDS.contains(p.word))) add(out, p.word, w);
            }
        // a pronoun's form: the dictionary's form with -er (anderen, andere → anderer; jeden → jeder)
        for (String end : new String[]{"en", "em", "es", "e"})
            if (lower && low.endsWith(end) && low.length() - end.length() >= 3) {
                Dict.Entry p = deDict.exact(low.substring(0, low.length() - end.length()) + "er");
                if (p != null && declined(p)) add(out, p.word, w);
            }
    }

    /** Whether a capitalised word is a noun only by the old ending of the dative, or by the plural of a much rarer noun. */
    private boolean lateNoun(String w, String noun, String known, List<String> guessed) {
        if (!w.endsWith("e") || !noun.equals(w.substring(0, w.length() - 1)) || w.equals("Hause")) return false;
        Nouns.Info n = nouns.exact(noun);
        if (n == null || !n.isPlural(w) || RARE_PLURAL.contains(w)) return true;
        String v = known != null ? known : guessed.isEmpty() ? null : guessed.get(0);
        Dict.Entry verb = v == null || deDict == null ? null : deDict.exact(v);
        return verb != null && verb.rank < 1000 && verb.rank * 4 < entryRank(noun);
    }

    /** Found by reading all plurals that are also "ich …": hardly ever the noun (Beginne, Halte, Steige: beginnen, halten, steigen). */
    private static final java.util.Set<String> RARE_PLURAL = set("Beginne Besitze Borge Greife Halte Klatsche Lobe Putze Steige Streite "
            + "Tausche Wachse Wehre");

    /** Words the dictionary calls adverbs or numbers that take an adjective's endings all the same. */
    private static final java.util.Set<String> ENDING_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "viel", "gewiss", "hundert", "tausend"));

    /** A pronoun or an article, which has endings like an adjective. */
    private static boolean declined(Dict.Entry e) {
        return hasKind(e, "pronoun") || hasKind(e, "determiner") || hasKind(e, "article");
    }

    /** The verb whose participle a word is with an adjective's ending: geschriebenen → schreiben, lachende → lachen. */
    private String participleOf(String low) {
        for (String end : new String[]{"", "e", "en", "em", "er", "es"}) {
            if (!low.endsWith(end) || low.length() - end.length() < 5) continue;
            String p = low.substring(0, low.length() - end.length());
            if (p.endsWith("nd") && verbOfDict(p.substring(0, p.length() - 1))) return p.substring(0, p.length() - 1);
            if (end.isEmpty() || !p.endsWith("t") && !p.endsWith("n")) continue;
            for (String v : GermanVerbs.lemmas(p)) {
                if (v.equals(p) || !verbOfDict(v)) continue;
                Conjugation c = GermanVerbs.conjugate(v);
                if (c != null) for (Conjugation.Info i : c.info) if (i.label.equals("Participle") && i.value.equals(p)) return v;
            }
        }
        return null;
    }

    /** Nouns with -n in the other cases and -ns in the genitive (des Namens, Glaubens), and das Herz (des Herzens). */
    private static final java.util.Set<String> NS_NOUNS = new java.util.HashSet<>(java.util.Arrays.asList(
            "Name", "Gedanke", "Glaube", "Wille", "Friede", "Buchstabe", "Funke", "Same", "Haufe", "Drache"));

    /**
     * The nouns a German word is a plural or a case of: Häuser, Häusern, Hauses → Haus; Kollegen → Kollege; Leuten →
     * Leute; Lebens → Leben. An ending counts only where a noun of that gender takes it. A female form (Lehrerinnen,
     * Ärztin) also gives the male noun.
     */
    private List<String> nounForms(String w) {
        List<String> out = new ArrayList<>();
        if (nouns == null) return out;
        String cap = Compounds.capital(w);
        Nouns.Info n = nouns.exact(cap);
        // the nouns it is a plural of (Listen: Liste, List), the dictionary's and the more common ones first; a noun
        // of its own may be one as well (Reisen: Reise, das Reisen)
        List<String> singular = nouns.singulars(cap);
        if (deDict != null) singular.sort((a, b) -> Integer.compare(entryRank(a), entryRank(b)));
        for (String s : singular) add(out, s, cap);
        if (n == null) {
            // a plural's dative (Kindern, Leuten), an adjective used as a noun (den Kranken, der Angestellten)
            if (cap.endsWith("n") && cap.length() > 3) {
                String s = cap.substring(0, cap.length() - 1);
                Nouns.Info m = nouns.exact(s);
                if (m != null && (m.pluralOnly || !m.noun.equals(s) || m.isPlural(s) || s.equals("Herr") || adjectiveNoun(s))) add(out, m.noun, cap);
            }
            // the genitive of der and das: Vaters, Hauses, Zeugnisses, Namens; and an old dative (im Hause)
            for (String[] g : new String[][]{{"s", ""}, {"es", ""}, {"ses", ""}, {"ns", ""}, {"ens", ""}, {"e", ""}}) {
                if (!cap.endsWith(g[0]) || cap.length() - g[0].length() < 3) continue;
                String s = cap.substring(0, cap.length() - g[0].length());
                Nouns.Info m = nouns.exact(s);
                if (m == null || !m.noun.equals(s) || !m.genders.contains("m") && !m.genders.contains("n")) continue;
                boolean hiss = s.matches(".*[sßxz]"), fits;
                switch (g[0]) {
                    case "s": fits = !hiss; break;
                    case "es": fits = !s.matches(".*([eaiou]|e[lrn]|chen|lein|ling)"); break;
                    case "ses": fits = s.endsWith("s"); break;
                    case "ns": fits = NS_NOUNS.contains(s); break;
                    case "ens": fits = s.equals("Herz"); break;
                    default: fits = oneVowel(s) && !s.matches(".*[aeiouyäöü]"); break;
                }
                if (fits) add(out, s, cap);
            }
        }
        // the dative of a plural the list has under its noun only (Kerlen), also where a noun nobody looks up has the same
        // letters (Werken: Werke, no das Werken; Bossen, Romanen), and of a second plural (Worten, Keksen); only where the
        // noun is far more common (Klatschen is no Klatsch, Hecken no Heck), and no other form is known (Standen, Seinen)
        if (Character.isUpperCase(w.charAt(0)) && deDict != null && de != null && cap.endsWith("en") && cap.length() > 4 && deDict.find(cap) == null
                && (out.isEmpty() || entryRank(out.get(0)) == Integer.MAX_VALUE)
                && GermanVerbs.knownLemma(cap.toLowerCase(Locale.GERMAN)) == null && adjectiveBase(cap.toLowerCase(Locale.GERMAN)) == null) {
            List<String> of = nouns.singulars(cut(cap, 1));
            of.sort((a, b) -> Integer.compare(entryRank(a), entryRank(b)));
            String s = cut(cap, 2);
            Nouns.Info m = nouns.exact(s);
            if (of.isEmpty() && out.isEmpty() && m != null && m.noun.equals(s) && !m.genders.contains("f")
                    && deDict.exact(s.toLowerCase(Locale.GERMAN)) == null) of.add(s);
            int r = of.isEmpty() ? Integer.MAX_VALUE : entryRank(of.get(0));
            if (r != Integer.MAX_VALUE && (!of.get(0).equals(s) || r < 4000 && r < rank(de, cap) / 4)) out.add(0, of.get(0));
        }
        // the female form of a male noun: Lehrerin, Lehrerinnen → Lehrer; Köchin → Koch, Kundin → Kunde (not der Termin)
        if (n == null || n.genders.contains("f") || n.genders.isEmpty()) {
            String f = cap.endsWith("innen") ? cap.substring(0, cap.length() - 3) : cap;
            if (f.endsWith("in") && f.length() > 5) {
                add(out, !f.equals(cap) && deDict != null && deDict.exact(f) != null ? f : null, cap);
                String m = f.substring(0, f.length() - 2), back = m.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u').replace('Ä', 'A');
                for (String c : new String[]{m, back, m + "e", back + "e"}) {
                    Nouns.Info i = nouns.exact(c);
                    if (i == null || !i.noun.equals(c) || !i.genders.contains("m")) continue;
                    add(out, c, cap);
                    break;
                }
            }
        }
        return out;
    }

    private int entryRank(String w) {
        Dict.Entry e = deDict.exact(w);
        return e == null ? Integer.MAX_VALUE : e.rank;
    }

    /** An adjective or a participle used as a noun, with its ending -e: Kranke, Angestellte, Gefangene. */
    private boolean adjectiveNoun(String s) {
        if (!s.endsWith("e")) return false;
        String low = s.toLowerCase(Locale.GERMAN);
        return nouns.exact(s + "r") != null || adjectiveBase(low) != null || participleOf(low) != null;
    }

    private static boolean oneVowel(String s) {
        return s.toLowerCase(Locale.GERMAN).matches("[^aeiouyäöü]*(au|ei|eu|äu|ie|ai|[aeiouyäöü])[^aeiouyäöü]+");
    }

    // ------------------------------------------------------------------ the last part of a compound

    /** A compound the dictionary lacks and the noun it ends in, which the dictionary has: Haustür = Haus + Tür. */
    static final class LastPart {
        /** The parts in their dictionary form: "Haus + Tür". */
        final String shown;
        /** The last one, an entry of the dictionary. */
        final String base;
        /** Where it begins in the word. */
        final int at;

        LastPart(String shown, String base, int at) {
            this.shown = shown;
            this.base = base;
            this.at = at;
        }
    }

    /** What no part is before a noun: prefixes and prepositions, which change the meaning (Zufall is no Fall). */
    private static final java.util.Set<String> NO_HEAD = new java.util.HashSet<>(java.util.Arrays.asList(
            "auf", "aus", "bei", "ein", "mit", "nach", "vor", "über", "unter", "durch", "wider", "wieder", "her", "hin", "los", "weg",
            "fort", "miss", "ver", "zer", "ent", "emp", "ins", "dar", "der", "die", "das", "den", "dem", "des", "voll", "zurück", "zusammen"));
    /** Ends of place names and family names: Salzburg is no Burg, Hoffmann no Mann. */
    private static final String NAME_ENDS = "Burg|Berg|Dorf|Furt|Bach|Reich|Heim|Hausen|Stein|Mann|Meier|Feld|Wald|Land|Hafen";

    /**
     * The parts of a noun the dictionary lacks and its last part's entry, for "Haustür is Haus + Tür"; null when it
     * is no such compound. The word itself is not that last part, so it is never shown as a form of it.
     */
    LastPart lastPart(String word) {
        String w = Text.clean(word);
        if (deDict == null || nouns == null || de == null || w.length() < 6 || w.length() > 40 || !w.matches("[A-Za-zÄÖÜäöüß]+")) return null;
        String low = w.toLowerCase(Locale.GERMAN);
        if (low.endsWith("ieren") || Names.is(w) || low.matches("ohrfeigen?|neurosen?")) return null;
        // a small word (a verb, an adjective), or an English one
        Nouns.Info whole = nouns.exact(Compounds.capital(w));
        boolean listed = whole != null;
        if (!listed && de.known(w) && Character.isLowerCase(de.canonical(w).charAt(0))) return null;
        if (Character.isLowerCase(w.charAt(0)) && (GermanVerbs.knownLemma(low) != null || adjectiveBase(low) != null
                || en != null && en.known(w))) return null;
        LastPart best = null;
        int bestScore = 0, bestRank = 0, bestAt = 0;
        for (int i = 3; i <= low.length() - 3; i++) {
            Dict.Entry tail = nounEntry(Compounds.capital(low.substring(i)));
            // wohnungsloser is an adjective in -los, no Loser
            if (tail == null || tail.word.equals("Loser") || !listed && tail.word.matches(NAME_ENDS)) continue;
            String head = low.substring(0, i);
            // überlebende is a form of überleben, no Ende
            if (tail.word.equals("Ende") && (de.known(head + "en") || verbOfDict(head + "en") || nouns.exact(Compounds.capital(low) + "r") != null)) continue;
            if (whole != null && !sameNoun(whole, tail.word)) continue;
            Object[] h = head(head, 2, listed);
            if (h == null) continue;
            int score = (Integer) h[1];
            // the longest last part, but the s between the parts is not its first letter (Arbeitsamt: Amt, not Samt)
            boolean link = best != null && score >= bestScore && i == bestAt + 1 && low.charAt(bestAt) == 's' && tail.rank < bestRank;
            if (score <= bestScore && !link) continue;
            best = new LastPart(h[0] + " + " + tail.word, tail.word, i);
            bestScore = score;
            bestRank = tail.rank;
            bestAt = i;
        }
        return best;
    }

    /** A noun of the list ends in another one only if it has its gender and plural (Generatoren: no Tor, Tore). */
    private boolean sameNoun(Nouns.Info whole, String part) {
        Nouns.Info n = nouns.exact(part);
        if (n == null) return false;
        if (whole.pluralOnly || n.pluralOnly) return whole.pluralOnly == n.pluralOnly;
        boolean gender = false;
        for (String g : whole.genders) gender |= n.genders.contains(g);
        String a = whole.plural().toLowerCase(Locale.GERMAN), b = n.plural().toLowerCase(Locale.GERMAN);
        return gender && (a.isEmpty() || b.isEmpty() || a.endsWith(b));
    }

    /** The dictionary's noun a capitalised word is, or is a form of; else null. */
    private Dict.Entry nounEntry(String cap) {
        Dict.Entry e = deDict.exact(cap);
        if (e != null) return hasKind(e, "noun") ? e : null;
        for (String n : nounForms(cap)) if ((e = deDict.exact(n)) != null && hasKind(e, "noun")) return e;
        return null;
    }

    /** The first part(s) of a compound: {dictionary form, 3 for a noun, 2 for an adjective or a verb}; null when none. */
    private Object[] head(String head, int max, boolean rare) {
        if (head.length() < 3 || NO_HEAD.contains(head)) return null;
        // Gesundheit, Zeitung, Freundschaft are never without the s: Gesundheits|amt, not Gesundheit|samt
        if (!head.matches(".*(ung|heit|keit|schaft|ion|tät|tum|ling)")) {
            String noun = headNoun(Compounds.capital(head), rare);
            if (noun != null) return new Object[]{noun, 3};
        }
        for (String link : new String[]{"s", "es"}) {
            if (!head.endsWith(link) || head.length() - link.length() < 3) continue;
            String cap = Compounds.capital(head.substring(0, head.length() - link.length()));
            // the s after -ung, -heit, -ion … is sure (Integrations|kurs)
            if (cap.equals(headNoun(cap, rare || link.equals("s") && cap.matches(".*(ung|heit|keit|schaft|ion|tät)")))) return new Object[]{cap, 3};
        }
        // Sprach|kurs, Schul|buch: the noun without its e, in a compound of the noun list only
        if (rare && deDict.exact(Compounds.capital(head) + "e") != null && nouns.exact(Compounds.capital(head) + "e") != null)
            return new Object[]{Compounds.capital(head) + "e", 3};
        if (adjectiveOfDict(head, false)) return new Object[]{head, 2};
        // an adjective used as a noun (Krankenstation: krank)
        if (head.endsWith("en") && head.length() > 5 && adjectiveOfDict(head.substring(0, head.length() - 2), false))
            return new Object[]{head.substring(0, head.length() - 2), 2};
        for (String end : new String[]{"en", "n"}) if (verbOfDict(head + end) && !head.endsWith("t")) return new Object[]{head + end, 2};
        if (max < 2) return null;
        for (int i = 3; i <= head.length() - 3; i++) {
            Object[] b = head(head.substring(i), 1, false), a = b == null || (Integer) b[1] < 3 ? null : head(head.substring(0, i), 1, false);
            if (a != null) return new Object[]{a[0] + " + " + b[0], 2};
        }
        return null;
    }

    /**
     * A noun (or its plural: Blumen|topf) as a compound's first part, in its dictionary form: one of the dictionary,
     * or a common one of the word list (not Pas and Tor in Pastor, Uzi in Halluzination), with {@code rare} any of five
     * letters or more (Umsatz|steuer, not Tran|s|porter); else null.
     */
    private String headNoun(String cap, boolean rare) {
        if (deDict.exact(cap) != null) return cap;
        for (String s : nouns.singulars(cap)) if (deDict.exact(s) != null) return s;
        Nouns.Info n = nouns.exact(cap);
        int r = de.rank(cap);
        return n != null && cap.length() > 3 && (rare && cap.length() > 4 || r >= 0 && r < 20000 && de.canonical(cap).equals(cap)) ? n.noun : null;
    }

    /** Adverbs in -ly that mean something else than their adjective (hardly: kaum, not hart). */
    private static final java.util.Set<String> OWN_LY = new java.util.HashSet<>(java.util.Arrays.asList(
            "hardly", "lately", "nearly", "shortly", "highly", "mostly", "barely", "scarcely", "presently", "directly", "largely",
            "justly", "evenly", "likely", "readily", "rarely"));

    private void englishForms(List<String> out, String w) {
        String low = w.toLowerCase(Locale.ROOT);
        add(out, IRREGULAR_EN.get(low), w);
        // an irregular form has that one dictionary form: is → be (not "bee" or "i"), has → have (not "ha")
        if (IRREGULAR_EN.containsKey(low)) return;
        // so has a form of a built-in irregular verb: does → do (not doe), went → go
        String sure = EnglishVerbs.knownLemma(low);
        if (sure != null) {
            add(out, sure, w);
            return;
        }
        // a name is no form of a word: James (jam), Oliver (olive), Parker (park); Americans is one of American
        if (Character.isUpperCase(w.charAt(0)) && (Names.is(w) || en != null && en.known(w) && Character.isUpperCase(en.canonical(w).charAt(0)))) {
            String s = low.endsWith("s") ? Compounds.capital(low.substring(0, low.length() - 1)) : null;
            if (s != null && !Names.is(w) && enDict != null && enDict.exact(s) != null) add(out, s, w);
            return;
        }
        String l = EnglishVerbs.lemma(low);
        verb(out, l, w);
        if (l != null && !l.equals(low) && !low.startsWith(l.substring(0, Math.max(1, l.length() - 1)))) return;
        // running → run, not rune: a doubled letter before -ing/-ed is not a dropped e
        boolean doubled = l != null && low.length() > l.length() + 1 && low.startsWith(l)
                && low.charAt(l.length()) == l.charAt(l.length() - 1);
        if (l != null && !l.equals(low) && !doubled && (low.endsWith("ing") || low.endsWith("ed"))) verb(out, l + "e", w);
        for (String us : Spelling.american(low)) english(out, us, w, null);                  // colour → color
        if (low.endsWith("ies")) english(out, cut(low, 3) + "y", w, "noun|verb");
        if (low.endsWith("ves") && low.length() > 4) {                                        // lives → life, wolves → wolf
            english(out, cut(low, 3) + "fe", w, "noun");
            english(out, cut(low, 3) + "f", w, "noun");
        }
        if (low.endsWith("s") && !low.endsWith("ss")) {
            if (low.endsWith("es")) english(out, cut(low, 2), w, "noun|verb");
            // towards, backwards: the same word as toward, backward
            english(out, cut(low, 1), w, low.endsWith("wards") ? null : "noun|verb|number");
        }
        // comparisons of adjectives only: a carer is no car, a jumper not to jump
        for (String end : new String[]{"er", "est"}) {
            if (!low.endsWith(end) || low.length() < end.length() + 3) continue;
            // a word with a capital that no list has is rather a German typo (Weter, Muter)
            if (Character.isUpperCase(w.charAt(0)) && en != null && !en.known(w)) continue;
            String s = cut(low, end.length());
            if (s.endsWith("i")) english(out, cut(s, 1) + "y", w, "adjective|adverb");          // happier, happiest → happy
            if (s.length() > 3 && s.charAt(s.length() - 1) == s.charAt(s.length() - 2))
                english(out, cut(s, 1), w, "adjective|adverb");                               // bigger, biggest → big
            // cuter → cute, not cut; both words (finer: fine, fin): the one that is an adjective first
            english(out, s + "e", w, "adjective|adverb");                                     // closer, nicest → close, nice
            english(out, s, w, "adjective|adverb|determiner");                                // older, fewest → old, few
        }
        if (low.endsWith("ly") && low.length() > 4 && !OWN_LY.contains(low)) {
            english(out, cut(low, 2), w, "adjective");                                        // quickly → quick
            if (low.endsWith("ily")) english(out, cut(low, 3) + "y", w, "adjective");            // easily → easy
            if (low.endsWith("ally")) english(out, cut(low, 4), w, "adjective");                 // automatically → automatic
            if (low.endsWith("bly")) english(out, cut(low, 1) + "e", w, "adjective");            // terribly → terrible
        }
    }

    private static String cut(String s, int n) {
        return s.substring(0, s.length() - n);
    }

    private void verb(List<String> out, String b, String w) {
        // eated, buyed: a mistake, no form (learned, shined are listed)
        String low = w.toLowerCase(Locale.ROOT);
        if (b != null && low.endsWith("ed") && !low.equals(b) && EnglishVerbs.isIrregular(b) && en != null && !en.known(low)) return;
        english(out, b, w, "verb|noun");
    }

    /**
     * Adds a base form that is a real word: an entry of the dictionary of one of the kinds (null: any; the ending
     * must suit it), or a word only the word list has.
     */
    private void english(List<String> out, String b, String w, String kinds) {
        if (b == null || en != null && !en.known(b)) return;
        Dict.Entry e = enDict == null ? null : enDict.exact(b);
        if (e != null && kinds != null) {
            boolean fits = false;
            for (String k : kinds.split("\\|")) fits |= hasKind(e, k);
            if (!fits) return;
        }
        add(out, b, w);
    }

    private void persianForms(List<String> out, String w) {
        String u = Text.unifyPersian(w).replace("\u200c", "");
        boolean plural = Text.unifyPersian(w).contains("\u200cها"), known = persianWord(w);
        // شکست‌های is شکست + ها, no شکسته‌ای (you have broken)
        if (plural) for (String n : PersianForms.nouns(w, x -> writtenNoun(x) != null)) add(out, writtenNoun(n), w);
        add(out, persianVerb(w), w);
        // as it is said: خونه → خانه, اگه → اگر
        add(out, PersianForms.spoken(w, this::persianWord), w);
        // a subjunctive without ب, as in compound verbs (کار کنی): کنی → کردن; not a word of its own (بینی, nose)
        if (out.isEmpty() && (enDict == null || enDict.fromPersian(w).isEmpty()) && (deDict == null || deDict.fromPersian(w).isEmpty()))
            add(out, PersianVerbs.infinitiveOfBare(w), w);
        // an order with its object: ببرش is ببر + ش (take it), no tiger
        if (out.isEmpty() && !known && !PersianForms.whole(w) && u.startsWith("ب") && u.endsWith("ش") && u.length() > 3) add(out, PersianVerbs.infinitiveOf(cut(u, 1)), w);
        // a plain plural, or the ی after a long a, explains the word: متهمان is متهم, no مته (drill); فردای is فردا, no فرد
        if (PersianForms.plural(u, this::persianNoun)) add(out, cut(u, 2), w);
        else if (u.endsWith("ای") && !u.endsWith("های") && u.length() > 3 && persianWord(cut(u, 1))) add(out, cut(u, 1), w);
        // a word of its own is not taken apart
        else if (!known) for (String n : PersianForms.nouns(w, x -> writtenNoun(x) != null)) add(out, writtenNoun(n), w);
        // only a real word (مرسی is not مرس + ی, بیمارستان not بیمارست + ان)
        if (PersianForms.whole(w)) return;
        for (String end : new String[]{"ان", "ی", "ای"})
            // ای only after ه (بچه‌ای) or written apart (باتری‌ای); سرای is سرا, no سر
            if (u.endsWith(end) && u.length() - end.length() >= 2
                    && (!end.equals("ای") || u.endsWith("های") || Text.unifyPersian(w).endsWith("\u200cای"))) {
                String b = u.substring(0, u.length() - end.length());
                if (persianNoun(b)) add(out, b, w);
            }
    }

    /** All forms of the one-word Persian verbs of the dictionaries, without spaces, and their verbs; null until needed. */
    private java.util.Map<String, String> verbForms;

    /** The infinitive of a Persian verb form, also of the less common verbs of the dictionaries (برداشتم → برداشتن), or null. */
    private String persianVerb(String form) {
        String v = PersianVerbs.infinitiveOf(form);
        if (v == null && form.contains(" ")) v = PersianVerbs.infinitiveOf(form.replace(" ", ""));      // می کنم
        // as it is said, before the rare verbs: میرم → رفتن, not مردن
        if (v == null) v = PersianForms.verb(form);
        if (v != null) return v;
        String k = Text.unifyPersian(Text.clean(form)).replace("\u200c", "").replace(" ", "");
        java.util.Map<String, String> m = verbForms();
        v = m.get(k);
        if (v == null && k.contains("نمی")) v = m.get(k.replaceFirst("نمی", "می"));          // نمی‌نوازم, برنمی‌گردم
        return v != null || k.length() < 5 || k.charAt(0) != 'ن' ? v : m.get(k.substring(1));      // ننواختم
    }

    /** Built once (a good part of a second on a phone: the loading thread asks for it first). */
    synchronized java.util.Map<String, String> verbForms() {
        if (verbForms != null) return verbForms;
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (Dict d : new Dict[]{enDict, deDict}) if (d != null) for (String inf : d.persianVerbs()) {
            // their forms are those of رفتن as they are said, and of بستن (بندم, بندی)
            if (inf.equals("ریدن") || inf.equals("ندیدن")) continue;
            Conjugation c = PersianVerbs.conjugate(inf);
            if (c != null) for (Conjugation.Tense t : c.tenses) for (String f : t.forms) {
                String x = f.replace("\u200c", "").replace(" ", "");
                // a short order is mostly another word (بنام, in the name of)
                if (x.length() > 4 || !t.imperative()) m.putIfAbsent(x, inf);
            }
        }
        return verbForms = m;
    }

    /** The noun, also for how it is said (خونه‌ها: خونه → خانه); null when it is none. */
    private String writtenNoun(String x) {
        if (persianNoun(x)) return x;
        String s = PersianForms.verb(x) != null ? null : PersianForms.spoken(x, this::persianWord);
        return s != null && persianNoun(s) ? s : null;
    }

    /** A Persian word that takes a noun's endings: a noun or an adjective of the dictionaries. */
    private boolean persianNoun(String fa) {
        if (enDict == null && deDict == null) return true;
        for (Dict d : new Dict[]{enDict, deDict}) {
            if (d == null) continue;
            int n = 0;
            for (Dict.Entry e : d.fromPersian(fa)) {
                Lookup.Sense s = n++ < 5 ? Dict.senseWith(e, fa) : null;
                if (s != null && (s.pos.endsWith("noun") && !s.pos.equals("pronoun") || s.pos.equals("adjective"))) return true;
            }
        }
        return false;
    }

    /** Irregular English plurals and comparisons (children → child, better → good). */
    private static final java.util.Map<String, String> IRREGULAR_EN = new java.util.HashMap<>();

    static {
        String[] pairs = {"children", "child", "mice", "mouse", "men", "man", "women", "woman", "feet", "foot",
                "teeth", "tooth", "geese", "goose", "people", "person", "lice", "louse", "oxen", "ox", "dice", "die",
                "better", "good", "best", "good", "worse", "bad", "worst", "bad", "further", "far", "furthest", "far", "farther", "far",
                "farthest", "far", "elder", "old", "eldest", "old", "data", "datum", "criteria", "criterion",
                "yourselves", "yourself", "yours", "your", "hers", "her", "ours", "our", "theirs", "their", "its", "it", "phenomena", "phenomenon", "analyses", "analysis", "crises", "crisis", "theses", "thesis"};
        for (int i = 0; i < pairs.length; i += 2) IRREGULAR_EN.put(pairs[i], pairs[i + 1]);
    }

    /** A Persian word the dictionaries know (or any word, without dictionaries). */
    private boolean persianWord(String fa) {
        if (enDict == null && deDict == null) return true;
        return enDict != null && !enDict.fromPersian(fa).isEmpty() || deDict != null && !deDict.fromPersian(fa).isEmpty();
    }

    /** Irregular comparisons (and their stems without an ending): besten → gut, höher → hoch, nächsten → nah. */
    private static final java.util.Map<String, String> IRREGULAR_DE = new java.util.HashMap<>();

    static {
        String[] pairs = {"besser", "gut", "best", "gut", "mehr", "viel", "meist", "viel", "höher", "hoch", "höchst", "hoch",
                "näher", "nah", "nächst", "nah", "lieber", "gern"};
        for (int i = 0; i < pairs.length; i += 2) IRREGULAR_DE.put(pairs[i], pairs[i + 1]);
    }

    /**
     * The adjective (or adverb) of the dictionary a German form is of: its ending, a comparative -er or a
     * superlative -(e)st- off, the umlaut back (schöne → schön, größer → groß, älteren → alt, wichtigste →
     * wichtig, besten → gut, öfter → oft); null when none is an adjective of the dictionary.
     */
    String adjectiveBase(String low) {
        if (deDict == null || low.length() < 4) return null;
        for (String end : new String[]{"", "e", "en", "em", "er", "es", "n"}) {
            if (!low.endsWith(end) || low.length() - end.length() < 2) continue;
            String s = low.substring(0, low.length() - end.length());
            if (!end.isEmpty() && adjectiveOfDict(s, false)) return s;                           // schöne, bessere
            // dunkle, teure: dunkel, teuer without the e of their last syllable
            if (!end.isEmpty() && s.matches(".*([^aeiouäöü]l|[aäe]ur)")) {
                String e = s.substring(0, s.length() - 1) + "e" + s.charAt(s.length() - 1);
                if (adjectiveOfDict(e, false)) return e;
            }
            if (end.length() == 2 && adjectiveOfDict(s + "e", false)) return s + "e";             // letzter → letzte
            String irr = end.isEmpty() ? null : IRREGULAR_DE.get(s);
            if (irr != null && adjectiveOfDict(irr, true)) return irr;
            List<String> stems = new ArrayList<>();
            if (s.endsWith("er") && s.length() > 4) stems.add(s.substring(0, s.length() - 2));       // größer
            // a superlative always has an ending (schönste, am schönsten): liebst is du liebst
            if (!end.isEmpty()) {
                if (s.endsWith("est") && s.length() > 5) stems.add(s.substring(0, s.length() - 3));  // heißeste
                if (s.endsWith("st") && s.length() > 4) stems.add(s.substring(0, s.length() - 2));   // schönste
                if (s.endsWith("t") && s.length() > 4 && "sßzx".indexOf(s.charAt(s.length() - 2)) >= 0)
                    stems.add(s.substring(0, s.length() - 1));                                     // größte
            }
            irr = IRREGULAR_DE.get(s);
            if (irr != null && adjectiveOfDict(irr, true)) return irr;
            for (String st : stems) {
                if (adjectiveOfDict(st, true)) return st;
                String back = st.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u');
                if (!back.equals(st) && adjectiveOfDict(back, true)) return back;
            }
        }
        return null;
    }

    /**
     * A lower-case entry of the German dictionary that is an adjective; with {@code adverb} also an adverb (öfter →
     * oft; but halte is no form of the particle halt, nor Wege of weg).
     */
    private boolean adjectiveOfDict(String w, boolean adverb) {
        Dict.Entry e = deDict.find(w);
        return e != null && e.word.equals(w) && (hasKind(e, "adjective") || adverb && hasKind(e, "adverb"));
    }

    /** An infinitive of the German word list written in lower case (freuen, befinden; not the noun form Jahren). */
    private boolean listedVerb(String v) {
        if (de == null || !de.known(v) || !GermanVerbs.isInfinitive(v) || !Character.isLowerCase(de.canonical(v).charAt(0))) return false;
        Dict.Entry e = deDict == null ? null : deDict.find(v);
        if (e != null && e.word.equals(v)) return false;             // wegen is a preposition of the dictionary
        String k = GermanVerbs.knownLemma(v);
        if (k != null && !k.equals(v)) return false;                 // waren is a form of sein
        // an inflected adjective or pronoun (strengen, gesamten, welchen, ihnen): its stem is a small word itself
        String stem = v.substring(0, v.length() - 2);
        if (v.endsWith("en") && de.known(stem) && Character.isLowerCase(de.canonical(stem).charAt(0))
                && !(en != null && en.known(stem))) return false;          // (warn is English in the German list)
        // a past plural of a known verb (machten, sagten) is no verb of its own
        if (v.endsWith("ten") && v.length() > 5) {
            String p = v.substring(0, v.length() - 3) + "en";
            Dict.Entry pe = deDict == null ? null : deDict.find(p);
            if (pe != null && pe.word.equals(p) || de.known(p)) return false;
        }
        return true;
    }

    /** A lower-case entry of the German dictionary that is a verb, or a built-in irregular verb. */
    private boolean verbOfDict(String w) {
        Dict.Entry e = deDict.find(w);
        return e != null && e.word.equals(w) && hasKind(e, "verb") || GermanVerbs.isIrregular(w);
    }

    static boolean hasKind(Dict.Entry e, String kind) {
        for (List<Lookup.Sense> ss : e.targets.values()) for (Lookup.Sense x : ss) if (kind.equals(x.pos)) return true;
        return false;
    }

    private int rankOr(String w) {
        int r = de.rank(w);
        return r < 0 ? Integer.MAX_VALUE : r;
    }

    /** Whether {@code a} is a more common word than {@code b} by the German word list. */
    private boolean moreCommon(String a, String b) {
        if (de == null) return false;
        int ra = de.rank(a), rb = de.rank(b);
        return ra >= 0 && (rb < 0 || ra < rb);
    }

    private static void add(List<String> out, String b, String word) {
        if (b != null && !b.isEmpty() && !b.equalsIgnoreCase(word) && !out.contains(b)) out.add(b);
    }

    /** A real word of the language (word list, or a German compound of known parts): for Review. */
    boolean isWord(Lang lang, String w) {
        String t = Text.clean(w);
        if (lang == Lang.EN) return en != null && en.known(t);
        if (lang == Lang.DE) return (de != null && de.known(t)) || (compounds != null && compounds.split(t, true) != null && !compounds.split(t, true).corrected);
        return false;
    }

    // ------------------------------------------------------------------ the words of a sentence

    /**
     * The words of a sentence or phrase with their translations from the built-in dictionary, each in its
     * dictionary form ("Ich gehe ins Kino" → gehen: go · رفتن; Kino: cinema · سینما). Very common short words
     * (ich, the, و) are left out. {word, translation} pairs; empty when nothing is found.
     */
    List<String[]> glossary(String text, Lang lang, int max) {
        List<String[]> out = new ArrayList<>();
        Dict d = lang == Lang.EN ? enDict : lang == Lang.DE ? deDict : null;
        List<String> seen = new ArrayList<>();
        for (String raw : Text.clean(text).split("[\\s,.;:!?()\"„“”«»]+")) {
            if (out.size() >= max) break;
            String t = raw.replaceAll("^['’-]+|['’-]+$", "");
            if (t.length() < 2) continue;
            if (lang == Lang.FA) {
                if (seen.contains(t)) continue;
                seen.add(t);
                Lookup l = Dict.persian(t, enDict, deDict, 0);
                if (l == null) for (String b : bases(t, Lang.FA)) if ((l = Dict.persian(b, enDict, deDict, 0)) != null) {
                    t = b;
                    break;
                }
                if (l != null) out.add(new String[]{t, l.result(Lang.EN).text + " · " + l.result(Lang.DE).text});
                continue;
            }
            if (d == null) break;
            Words w = lang == Lang.EN ? en : de;
            int rank = w == null ? -1 : w.rank(t);
            if (rank >= 0 && rank < 60) continue;                       // ich, the, and …
            String form = lang == Lang.DE ? germanCase(t) : t.toLowerCase(Locale.ROOT);
            Dict.Entry e = d.find(form);
            if (e == null) for (String b : bases(form, lang)) if ((e = d.find(b)) != null) break;
            if (e == null || seen.contains(e.word)) continue;
            seen.add(e.word);
            out.add(new String[]{e.word, d.summary(e.word).replace("\n", " · ")});
        }
        return out;
    }
}
