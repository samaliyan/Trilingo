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
    }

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
        if (forced == null || forced == Lang.DE) {
            Umlauts.Fix uf = de == null ? null : Umlauts.fix(q, de, forced == Lang.DE ? null : en);
            if (uf != null && uf.sure) {
                p.text = uf.text;
                p.corrected = true;
            } else if (uf != null) {
                p.hint = uf.text;
            }
        }
        if ((forced == null || forced == Lang.DE) && compounds != null && !p.corrected && !Text.hasPersian(q)
                && !(en != null && en.known(q))) {
            Compounds.Split s = compounds.split(p.text);
            if (s != null) {
                p.split = s;
                // split into German parts and not an English word: German (the service would guess English)
                if (forced == null) p.source = Lang.DE;
                if (s.corrected) {
                    p.text = s.word;
                    p.corrected = true;
                }
            } else if (p.hint == null) {
                // only looks like a compound (bestalen: best + Alen): "Did you mean bestellen?"
                p.hint = compounds.typoOf(p.text);
            }
        }
        // a German noun typed small that the service reads as another word: the word list writes it only with its
        // capital (stunden → Stunden, not the verb stunden "to defer"; dinge → Dinge, not dingen "to hire")
        if ((forced == null || forced == Lang.DE) && !p.corrected && p.split == null && !Text.hasPersian(p.text)) {
            String c = smallNoun(p.text);
            if (c != null) {
                p.text = c;
                p.source = Lang.DE;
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
                }
            }
        }
        // a word both languages have, read as German by someone learning German (war, Bank): decided here, so
        // the built-in dictionary's instant answer and the service both take it as German
        if (forced == null && p.source == null && Words.guessLatin(en, de, p.text) == null) p.source = forLearner(p.text);
        return p;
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
        if (nouns.exact(t) != null) return t;
        String ss = t.replace("ss", "ß");
        return !ss.equals(t) && nouns.exact(ss) != null && (de == null || !de.known(t)) ? ss : null;
    }

    /**
     * A German noun typed small that the word list has only with its capital ("stunden": Stunden; "dinge":
     * Dinge), not as a word of its own (essen, liebe stay); null otherwise, or when it is an English word.
     */
    String smallNoun(String text) {
        if (de == null || nouns == null || text == null) return null;
        String t = Text.clean(text);
        if (t.length() < 3 || t.contains(" ") || !t.equals(t.toLowerCase(Locale.GERMAN)) || !t.matches("[a-zäöüß]+")) return null;
        if (en != null && en.known(t)) return null;
        String c = de.canonical(t);
        if (c.equals(t) || !c.equalsIgnoreCase(t) || !Character.isUpperCase(c.charAt(0))) return null;
        for (String v : de.allSameKey(Words.fold(Lang.DE, t))) if (v.equals(t)) return null;
        return nouns.exact(c) != null ? c : null;
    }

    /** English or German for Latin text (word lists, then German compounds, then the learner's language); null when unsure. */
    Lang guess(String text) {
        Lang g = Words.guessLatin(en, de, text);
        if (g != null || text == null || Text.hasPersian(text)) return g;
        String t = Text.clean(text);
        if (compounds != null && !t.contains(" ") && !(en != null && en.known(t)) && compounds.split(t, true) != null) return Lang.DE;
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
     * common in German than in English ("war" is the 33rd German word, a form of sein; "bald", "also", "fast").
     * The service would take these for English (war → جنگ). Null otherwise: someone learning English keeps the
     * service's choice, and a lower-case "bank" or "kind" stays English.
     */
    Lang forLearner(String text) {
        if (learning != Lang.DE || en == null || de == null || text == null) return null;
        String t = Text.clean(text);
        if (t.length() < 2 || t.contains(" ") || Text.hasPersian(t) || !Text.hasLetter(t)) return null;
        int rd = de.rank(t);
        if (rd < 0) return null;
        String canon = de.canonical(t);
        if (Character.isUpperCase(canon.charAt(0))) return Character.isUpperCase(t.charAt(0)) ? Lang.DE : null;
        int re = en.rank(t);
        return re < 0 || (rd < re && rd < 5000) ? Lang.DE : null;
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
        Lookup d = Dict.choose(p.text, p.source, anyway, now, enDict, deDict, en, de);
        if (d != null) return d;
        if (p.split != null && compounds != null) {
            Lookup c = compounds.lookup(p.split, now);
            if (c != null) return c;
        }
        return null;
    }

    /**
     * The built-in dictionary's entry of an inflected word's base form, for when no answer came from the internet
     * (habe → haben, Häuser → Haus, went → go, رفتم → رفتن), or null. The word's language is the one chosen, else
     * the one the word lists read it as; only a base form the dictionary has, in that language.
     */
    Lookup offlineBase(String text, Lang forced, long now) {
        String q = Text.clean(text);
        if (q.isEmpty() || q.contains(" ")) return null;
        Lang l = forced != null ? forced : Text.hasPersian(q) ? Lang.FA : guess(q);
        if (l == null) return null;
        for (String b : bases(q, l)) {
            if (b.equalsIgnoreCase(q)) continue;
            Lookup d = l == Lang.FA ? Dict.persian(b, enDict, deDict, now) : Dict.choose(b, l, true, now, enDict, deDict, en, de);
            if (d != null && d.source == l) return d;
        }
        return null;
    }

    /** A number in the two other languages: the word, and the ordinal as a second form. */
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
            rs.add(new Lookup.Result(t, Numbers.words(n, t), senses));
        }
        return new Lookup(Numbers.words(n, source), source, rs, NUMBER, now);
    }

    static final String NUMBER = "Number";

    // ------------------------------------------------------------------ dictionary forms

    /** "tisch" → "Tisch": the case the word list (or the noun list) writes. */
    String germanCase(String word) {
        String w = Text.clean(word);
        if (w.isEmpty() || w.contains(" ")) return w;
        // a noun typed with its capital stays one, though the word list writes a more common small word the same
        // way (Schale, not "schale" of schal; Weise, not weise; Schloss, not "schloss" of schließen)
        if (Character.isUpperCase(w.charAt(0)) && (nouns != null && nouns.exact(w) != null
                || deDict != null && deDict.find(w) != null && deDict.find(w).word.equals(w))) return w;
        if (de != null && de.known(w)) return de.canonical(w);
        if (nouns != null && Character.isLowerCase(w.charAt(0)) && nouns.lookup(w) != null) return Compounds.capital(w);
        return w;
    }

    /**
     * Other forms to look a word up under when it has no entry itself, best first: the singular, the infinitive,
     * the adjective without its ending, the male form of -in, the last part of a compound
     * (ging → gehen, Häuser → Haus, kleinen → klein, Lehrerin → Lehrer, Schreibtischlampe → Lampe;
     * went → go, children → child; رفتم → رفتن, کتاب‌ها → کتاب).
     */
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

    List<String> bases(String word, Lang lang) {
        List<String> out = new ArrayList<>();
        String w = Text.clean(word);
        if (w.isEmpty() || w.contains(" ")) return out;
        String low = w.toLowerCase(Locale.ROOT);
        switch (lang) {
            case DE: {
                Nouns.Info n = nouns == null ? null : nouns.exact(Compounds.capital(w));
                String noun = n != null && !n.noun.equals(w) ? n.noun : null;
                // a case ending the noun list does not write: Kindern, Leuten (dative plural), Lebens, Vaters (genitive)
                if (n == null && nouns != null) {
                    String cap = Compounds.capital(w);
                    for (String end : new String[]{"n", "es", "s"}) {
                        if (!cap.endsWith(end) || cap.length() - end.length() < 3) continue;
                        Nouns.Info m = nouns.exact(cap.substring(0, cap.length() - end.length()));
                        if (m != null) {
                            noun = m.noun;
                            break;
                        }
                    }
                }
                boolean lower = Character.isLowerCase(w.charAt(0));
                // a form known for sure (ging → gehen, hätte → haben), an adjective of the dictionary without its
                // ending (schöne → schön, größer → groß, besten → gut), then verbs guessed by the rules that are
                // words of the dictionary (wartet → warten, not waren; echte is no form of "echen")
                String known = GermanVerbs.knownLemma(low);
                String adj = adjectiveBase(low);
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
                if (!lower) add(out, noun, w);
                if (adjFirst) add(out, adj, w);
                add(out, known, w);
                add(out, adj, w);
                if (lower) for (String v : guessed) add(out, v, w);
                add(out, noun, w);
                if (!lower) for (String v : guessed) add(out, v, w);
                // a du-imperative: mach, hör, sag, frag → machen, hören, sagen, fragen
                if (lower && out.isEmpty() && deDict != null && (verbOfDict(low + "en") || listedVerb(low + "en"))) add(out, low + "en", w);
                for (String end : new String[]{"en", "em", "er", "es", "e"})          // any other word + ending
                    if (low.endsWith(end) && low.length() - end.length() >= 3) {
                        String stem = low.substring(0, low.length() - end.length());
                        if (deDict != null && deDict.has(stem)) add(out, deDict.find(stem).word, w);
                    }
                // a pronoun's form: the dictionary's form with -er (anderen, andere → anderer; jeden → jeder)
                for (String end : new String[]{"en", "em", "es", "e"})
                    if (lower && deDict != null && low.endsWith(end) && low.length() - end.length() >= 3) {
                        Dict.Entry p = deDict.exact(low.substring(0, low.length() - end.length()) + "er");
                        List<Lookup.Sense> ps = p == null ? null : p.targets.get(Lang.EN);
                        if (ps != null && !ps.isEmpty() && MeaningSource.coarse(ps.get(0).pos).matches("pronoun|article")) add(out, p.word, w);
                    }
                if (w.endsWith("in") && w.length() > 5) {
                    String m = w.substring(0, w.length() - 2);
                    if (nouns != null && nouns.exact(Compounds.capital(m)) != null) add(out, Compounds.capital(m), w);
                }
                Compounds.Split s = compounds == null ? null : compounds.split(w, true);
                if (s != null) {
                    String last = s.parts.get(s.parts.size() - 1).base;
                    add(out, last, w);
                    if (!s.male.isEmpty()) {
                        String ml = last.substring(0, last.length() - 2);
                        add(out, ml, w);
                    }
                }
                break;
            }
            case EN: {
                add(out, IRREGULAR_EN.get(low), w);
                // an irregular form has that one dictionary form: is → be (not "bee" or "i"), has → have (not "ha")
                if (IRREGULAR_EN.containsKey(low)) break;
                // so has a form of a built-in irregular verb: does → do (not doe), went → go
                String sure = EnglishVerbs.knownLemma(low);
                if (sure != null) {
                    add(out, sure, w);
                    break;
                }
                add(out, EnglishVerbs.lemma(low), w);
                String l = EnglishVerbs.lemma(low);
                if (l != null && !l.equals(low) && !low.startsWith(l.substring(0, Math.max(1, l.length() - 1)))) {
                    out.removeIf(x -> en != null && !en.known(x));
                    break;
                }
                // running → run, not rune: a doubled letter before -ing/-ed is not a dropped e
                boolean doubled = l != null && low.length() > l.length() + 1 && low.startsWith(l)
                        && low.charAt(l.length()) == l.charAt(l.length() - 1);
                if (l != null && !l.equals(low) && !doubled && (low.endsWith("ing") || low.endsWith("ed"))) add(out, l + "e", w);
                if (low.endsWith("ies")) add(out, low.substring(0, low.length() - 3) + "y", w);
                if (low.endsWith("ier") || low.endsWith("iest"))                   // happier, happiest → happy
                    add(out, low.substring(0, low.length() - (low.endsWith("ier") ? 3 : 4)) + "y", w);
                for (String us : Spelling.american(low)) add(out, us, w);           // colour → color
                for (String end : new String[]{"est", "er"})                         // bigger, biggest → big
                    if (!IRREGULAR_EN.containsKey(low) && low.endsWith(end) && low.length() > end.length() + 3) {
                        String s = low.substring(0, low.length() - end.length());
                        if (s.charAt(s.length() - 1) == s.charAt(s.length() - 2)) add(out, s.substring(0, s.length() - 1), w);
                    }
                if (low.endsWith("ves") && low.length() > 4) {                       // lives → life, wolves → wolf
                    add(out, low.substring(0, low.length() - 3) + "fe", w);
                    add(out, low.substring(0, low.length() - 3) + "f", w);
                }
                if (low.endsWith("es")) add(out, low.substring(0, low.length() - 2), w);
                if (low.endsWith("s")) add(out, low.substring(0, low.length() - 1), w);
                if (low.endsWith("er")) add(out, low.substring(0, low.length() - 2), w);
                if (low.endsWith("est")) add(out, low.substring(0, low.length() - 3), w);
                if (low.endsWith("er") && low.length() > 4) add(out, low.substring(0, low.length() - 1), w);   // closer → close
                if (low.endsWith("est") && low.length() > 5) add(out, low.substring(0, low.length() - 2), w);  // nicest → nice
                if (low.endsWith("ly")) add(out, low.substring(0, low.length() - 2), w);
                // keep only real words
                out.removeIf(x -> en != null && !en.known(x));
                break;
            }
            default: {
                String u = Text.unifyPersian(w).replace("‌", "");
                add(out, PersianVerbs.infinitiveOf(w), w);
                // a subjunctive without ب, as in compound verbs (کار کنی): کنی → کردن; not a word of its own (بینی, nose)
                if (out.isEmpty() && (enDict == null || enDict.fromPersian(w).isEmpty()) && (deDict == null || deDict.fromPersian(w).isEmpty()))
                    add(out, PersianVerbs.infinitiveOfBare(w), w);
                // only a real word (مرسی is not مرس + ی, بیمارستان not بیمارست + ان)
                for (String end : new String[]{"های", "ها", "ان", "ی", "ای"})
                    if (u.endsWith(end) && u.length() - end.length() >= 2) {
                        String b = u.substring(0, u.length() - end.length());
                        if (persianWord(b)) add(out, b, w);
                    }
            }
        }
        return out;
    }

    /** Irregular English plurals and comparisons (children → child, better → good). */
    private static final java.util.Map<String, String> IRREGULAR_EN = new java.util.HashMap<>();

    static {
        String[] pairs = {"children", "child", "mice", "mouse", "men", "man", "women", "woman", "feet", "foot",
                "teeth", "tooth", "geese", "goose", "people", "person", "lice", "louse", "oxen", "ox", "dice", "die",
                "better", "good", "best", "good", "worse", "bad", "worst", "bad", "further", "far", "furthest", "far", "farther", "far",
                "farthest", "far", "elder", "old", "eldest", "old", "data", "datum", "criteria", "criterion",
                "phenomena", "phenomenon", "analyses", "analysis", "crises", "crisis", "theses", "thesis"};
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

    private static boolean hasKind(Dict.Entry e, String kind) {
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
