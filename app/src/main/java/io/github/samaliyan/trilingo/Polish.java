package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tidies the translation service's answer for one word with the built-in dictionaries and word lists:
 * <ul>
 * <li>a Persian verb as its infinitive (gehen → رفتن, not the order برو; drive → رانندگی کردن, not
 * رانندگی کنید), when the answer's own word list has the infinitive;</li>
 * <li>the meaning the dictionary gives first when the service's first word is another one it also lists
 * (Tisch → میز, not جدول, the table of a spreadsheet; Apfel → سیب, not اپل, the company);</li>
 * <li>small letters where the language writes them (Haus → house, not House; also → auch, not Auch), a
 * capital only for a German noun.</li>
 * </ul>
 * Pure Java (tested).
 */
final class Polish {
    private final Dict enDict, deDict;
    private final Words en, de;
    private final Nouns nouns;

    Polish(Dict enDict, Dict deDict, Words en, Words de, Nouns nouns) {
        this.enDict = enDict;
        this.deDict = deDict;
        this.en = en;
        this.de = de;
        this.nouns = nouns;
        small = new Resolver(en, de, nouns, enDict, deDict).small;
    }

    /** Which word a German word in small letters is (wand: die Wand). */
    final SmallNouns small;

    Lookup apply(Lookup l) {
        if (l == null || l.results.isEmpty()) return l;
        String q = Text.clean(l.query);
        boolean word = !q.isEmpty() && q.split(" ").length <= 3;
        if (!word) return l;
        // a noun in small letters the service itself reads as the noun (kante: Kante, edge): that noun, with its article
        String noun = l.source == Lang.DE ? small.read(q, l.baseForm, nounMeanings(l)) : null;
        if (noun != null) {
            q = noun;
            l = new Lookup(q, l.source, l.results, l.service, l.time, l.suggestion, l.baseForm.equals(q) ? "" : l.baseForm, l.sense);
        }
        l = withoutTheVerb(l, q);
        final Lookup given = l;
        Lookup read = idiom(objectVerb(baseForm(notTheNoun(persianVerbForm(nounNotVerbForm(l))))));
        boolean changed = read != l;
        l = read;
        // English and German first: the Persian is checked against the other translation as it will be shown
        boolean confusedWord = false;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : l.results) {
            if (r.lang == Lang.FA) {
                rs.add(r);
                continue;
            }
            Lookup.Result x = homograph(l, r);
            if (x == r) x = untranslated(l, r);
            if (x == r) x = shortened(l, r);
            if (x == r) x = germanInfinitive(l, r);
            if (x == r) x = englishVerbForm(l, r);
            if (x == r) x = unlistedNoun(l, r);
            if (x == r) x = singular(l, r);
            if (x == r) {
                x = confused(l, r);
                if (x != r) confusedWord = true;
            }
            String main = cased(l, x, x.text);
            if (x != r || !main.equals(r.text)) {
                changed = true;
                rs.add(new Lookup.Result(r.lang, main, x.senses));
            } else rs.add(r);
        }
        Lookup mid = changed ? new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense) : l;
        List<Lookup.Result> out = new ArrayList<>();
        for (Lookup.Result r : mid.results) {
            if (r.lang != Lang.FA) {
                out.add(r);
                continue;
            }
            Lookup.Result g = withoutGloss(r);
            if (g != r) {
                changed = true;
                r = g;
            }
            Lookup.Result h = listedInfinitive(mid, r);
            if (h == r) h = dictPlural(mid, r);
            if (h == r) h = homograph(mid, r);
            // the English was of another word (drucken → "press", drücken's): the Persian is too (را فشار دادن)
            if (h == r && confusedWord) h = confused(mid, r);
            if (h == r) h = persianInfinitive(mid, r);
            if (h == r) h = participle(mid, r);
            if (h == r) h = adjectiveCopula(mid, r);
            if (h == r) h = dugSlip(r);
            if (h == r) h = echoOrSlip(mid, r);
            if (h != r) {
                changed = true;
                out.add(h);
                continue;
            }
            String main = persian(mid, r, r.text);
            List<Lookup.Sense> senses = persianSenses(mid, r);
            // a Persian verb without word kinds for a verb (umfahren → bypass, a verb · دور زدن): listed as the verb
            if (senses.isEmpty() && PersianVerbs.isVerbInfinitive(main) && actsAsVerb(other(mid))) {
                List<String> one = new ArrayList<>();
                one.add(Text.clean(main));
                senses = java.util.Collections.singletonList(new Lookup.Sense(verbKind(other(mid)), one));
            }
            if (!main.equals(r.text) || senses != r.senses) {
                changed = true;
                out.add(new Lookup.Result(r.lang, main, senses));
            } else out.add(r);
        }
        // Persian written without its madda (امد for آمد): the spelling the Persian word list knows
        for (int i = 0; i < out.size(); i++) {
            Lookup.Result r = out.get(i);
            if (r.lang == Lang.DE) continue;
            Lookup.Result m = r.lang == Lang.FA ? withMadda(r) : new Lookup.Result(r.lang, capitalI(r.text), r.senses);
            if (r.lang == Lang.EN && m.text.equals(r.text)) continue;
            if (m != r) {
                changed = true;
                out.set(i, m);
            }
        }
        Lookup done = changed ? new Lookup(l.query, l.source, out, l.service, l.time, l.suggestion, l.baseForm, l.sense) : l;
        return PluralMeanings.agree(Homographs.agree(ofTheWord(pair(sameKind(done), given))), nouns, deDict, enDict);
    }

    /**
     * The groups below the main word are of another, rarer word written alike, and do not have the main word at all
     * (hause → "home", listed as hausen: live, wreak havoc; schönen → "beautiful", as schönen: brighten; are → "sind",
     * as the area Ar; please → "bitte", as the verb gefallen): the groups of the entry it is a form of or stands
     * for (Haus, schön, be, please), which has the main word. That is its dictionary form too.
     */
    private Lookup ofTheWord(Lookup l) {
        String q = Text.clean(l.query);
        Lookup.Result o = other(l);
        if (l.source == Lang.FA || o == null || q.contains(" ") || !Character.isLowerCase(q.charAt(0))) return l;
        List<Dict.Entry> of = new ArrayList<>(java.util.Arrays.asList(entry(l), verbOf(l), declined(l), dative(l)));
        Dict.Entry word = null;
        for (Dict.Entry e : of) if (word == null && e != null && hasForm(e.targets.get(o.lang), o)) word = e;
        if (word == null) return l;
        boolean stray = !o.senses.isEmpty() && !hasForm(o.senses, o), verb = word == of.get(1);
        List<Lookup.Result> rs = new ArrayList<>();
        boolean changed = false;
        for (Lookup.Result r : l.results) {
            List<Lookup.Sense> own = word.targets.get(r.lang);
            boolean take = own != null && (r.senses.isEmpty() ? stray : hasForm(own, r) && !hasForm(r.senses, r));
            changed |= take;
            // the group of the main word first; of a verb's form only the verb (said: sagen, not Mitspracherecht)
            List<Lookup.Sense> groups = new ArrayList<>();
            if (take) for (Lookup.Sense s : own)
                if (!verb || MeaningSource.coarse(s.pos).equals("verb")) groups.add(groups.size() > 0 && !hasForm(groups, r) && hasForm(java.util.Collections.singletonList(s), r) ? 0 : groups.size(), s);
            rs.add(take && !groups.isEmpty() ? new Lookup.Result(r.lang, r.text, groups) : r);
        }
        if (!changed) return l;
        String base = !stray ? l.baseForm : word.word.equals(q) ? "" : word.word;
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, base, l.sense);
    }

    /** Whether the groups have the main word, or the verb it is a form of (sagte: sagen; گفت: گفتن). */
    static boolean hasForm(List<Lookup.Sense> list, Lookup.Result r) {
        if (list == null) return false;
        if (has(list, r.text)) return true;
        String x = r.lang == Lang.FA ? persianInfinitive(r.text) : lemma(r);
        return x != null && has(list, x);
    }

    /** The entry of the noun a word in small letters is the old dative of (hause: Haus, as in nach Hause), or null. */
    private Dict.Entry dative(Lookup l) {
        String q = Text.clean(l.query);
        return l.source != Lang.DE || deDict == null || !q.matches("[a-zäöüß]{3,}e") ? null : deDict.exact(Compounds.capital(q.substring(0, q.length() - 1)));
    }

    // ------------------------------------------------------------------ one sense in both languages

    /**
     * A word (or phrase) with its own dictionary entry is shown as a pair of one sense of that entry, never as a
     * fragment the service made of it (the → را; run → laufen · اجرا کردن; danke → "thanks to" · با تشکر از). A
     * preposition, conjunction, article or particle is shown as the entry has it first (auf → on · روی, not on · در;
     * about → über · درباره‌ی, not um · حدود): its uses are many, and the service names any of them. Of another word the
     * service's words stay when both are the entry's and go together (sofa → couch · کاناپه). When only one is, or they are
     * of two senses (Schloss → lock · قلعه), its partner in the entry is shown with it (laufen · دویدن), of two the
     * sense the entry has first (castle · قلعه); when none is, the entry's first pair (gleich → even · حتی: same ·
     * یکسان). The service's words stay below.
     *
     * @param given the service's answer as it came
     */
    private Lookup pair(Lookup l, Lookup given) {
        Lookup.Result fa = l.result(Lang.FA), o = other(l), raw = given.result(Lang.FA);
        if (l.source == Lang.FA) return pairOfPersian(l);
        if (fa == null || o == null || raw == null) return l;
        Dict.Entry e = entry(l), base = verbOf(l);
        // a verb's form, or a word that is one too (said, felt; gone → رفته, not رفتن): the service's own pair, when it is
        // the verb's (sagte · گفت). A German form is shown as its English is (konnte → could · توانستن).
        if (base != null && (l.source == Lang.EN || e == null) && formPair(given, base) && (l.source == Lang.EN || !same(persianInfinitive(raw.text), fa.text)))
            return with(l, fa, first(fa, raw));
        // a form of a noun read as a rare verb (hause → home · زندگی کردن)
        if (e == null && base == null && strayVerb(l, fa) && same(o.text, other(given).text) && persianInfinitive(raw.text) == null && matches(other(given), raw)) return with(l, fa, first(fa, raw));
        boolean form = e == null;
        if (form) e = declined(l);
        List<Lookup.Sense> os = e == null ? null : e.targets.get(o.lang), fs = e == null ? null : e.targets.get(Lang.FA);
        if (os == null || fs == null || os.isEmpty() || fs.isEmpty()) return l;
        // an order put as another verb of the service's list (think → فکر کن, shown as اندیشیدن): the entry's فکر کردن
        String said = fa.text, inf = persianInfinitive(raw.text);
        if (inf == null) inf = infinitive(raw.text);
        if (inf != null && !hasTerm(fs, said) && hasTerm(fs, inf)) said = inf;
        String[] w = form || !leads(l, e, os, fs, said) ? null : new String[]{os.get(0).terms.get(0),
                MeaningSource.coarse(os.get(0).pos).equals(MeaningSource.coarse(fs.get(0).pos)) ? fs.get(0).terms.get(0) : firstPartner(o.lang, os, fs)}, mine = null, theirs = null;
        int my = Integer.MAX_VALUE, their = my;
        boolean astray = false;
        for (int g = 0; g < os.size() && w == null; g++) {
            Lookup.Sense s = os.get(g);
            int i = place(s, o.text);
            // (eben → even · حتی: "even" meant as the adverb, which eben is not)
            astray |= i >= 0 && !faKey(fa.text).startsWith(faKey(raw.text)) && otherReading(o, s, os, raw.text);
            if (i < 0 || astray) continue;
            for (Lookup.Sense p : partners(s, os, fs)) {
                int j = place(p, said);
                if (w == null && (j >= 0 ? goTogether(o.lang, s, i, p, j) : fits(o.lang, s, i, p, said, raw)))
                    w = new String[]{s.terms.get(i), j < 0 ? said : p.terms.get(j)};
            }
            String t = mine != null ? null : partner(o.lang, s, i, os, fs);
            if (t != null) {
                mine = new String[]{s.terms.get(i), t};
                my = g * Services.MAX_TERMS + i;
            }
        }
        for (int g = 0; g < fs.size() && w == null && theirs == null && !astray; g++) {
            Lookup.Sense p = fs.get(g);
            int j = place(p, said);
            // a word the service itself lists for it (Hahn → faucet · شیر آب) stays too
            if (j >= 0 && listedText(other(given).senses, o.text) && linked(o.lang, o.text, p.terms.get(j))) return l;
            String t = j < 0 ? null : partner(o.lang, p, j, fs, os);
            if (t != null) {
                theirs = new String[]{t, p.terms.get(j)};
                their = g * Services.MAX_TERMS + j;
            }
        }
        // a form's words that are right together stay (gleiche → same · همان; not gleichen → same · برابر کردن)
        if (form && w == null && (mine != null || theirs != null)) {
            if (matches(o, fa)) return l;
            if (matches(o, raw)) return with(l, fa, first(fa, raw));
        }
        if (w == null) w = mine != null && my <= their ? mine : theirs;
        if (w == null) w = new String[]{os.get(0).terms.get(0), firstPartner(o.lang, os, fs)};
        l = with(l, o, leading(o, w[0], os));
        return with(l, fa, leading(fa, w[1], fs));
    }

    /** The Persian word of the entry's first meaning. */
    private String firstPartner(Lang lang, List<Lookup.Sense> os, List<Lookup.Sense> fs) {
        String t = partner(lang, os.get(0), 0, os, fs);
        return t != null ? t : fs.get(0).terms.get(0);
    }

    /** The kinds of small words whose first meaning in the dictionary is the ordinary one, whatever the service names. */
    private static final java.util.Set<String> SMALL_KINDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "preposition", "conjunction", "article", "particle"));
    /** So many of the first words of a word list were read one by one: the dictionary's first pair is the ordinary meaning. */
    private static final int READ = 300;

    /**
     * The entry decides alone: of a preposition, conjunction …; of a pronoun or determiner whose two words are not each
     * other's partner though both are the entry's (that → das · که); of one of the first words of the word list, whose
     * English or German word the entry lacks (sicher → secure · امن: sure · مطمئن).
     */
    private boolean leads(Lookup l, Dict.Entry e, List<Lookup.Sense> os, List<Lookup.Sense> fs, String fa) {
        String k = (l.source == Lang.DE ? deDict : enDict).firstKind(e);
        if (SMALL_KINDS.contains(k)) return true;
        Lookup.Result o = other(l);
        if (Dict.FUNCTION.contains(k)) {
            if (!has(os, o.text) || !has(fs, fa)) return false;
            for (Lookup.Sense s : os) if (place(s, o.text) >= 0) {
                String t = partner(o.lang, s, place(s, o.text), os, fs);
                return t == null || !sameWord(t, fa);
            }
            return false;
        }
        Words words = l.source == Lang.DE ? de : en;
        int rank = words == null || !e.word.equals(Text.clean(l.query)) ? -1 : words.rank(e.word);
        return rank >= 0 && rank < READ && !has(os, o.text);
    }

    /**
     * The same for a Persian word, whose entry is made of the English and German words that have it: گفتن → tell, say ·
     * sagen, not "to say" · "zu sagen"; خانه → home · heim: Haus. Of nouns it is the most common one they are made
     * of that leads (Haus, then Zuhause). Words of which neither is there stay.
     */
    private Lookup pairOfPersian(Lookup l) {
        String q = Text.clean(l.query);
        Lookup.Result en = l.result(Lang.EN), de = l.result(Lang.DE);
        // a form is not the word written like it (بخور, "eat!": the incense)
        if (en == null || de == null || persianInfinitive(q) != null && !PersianVerbs.isVerbInfinitive(q)) return l;
        Lookup d = Dict.persian(q, enDict, deDict, l.time);
        Lookup.Result den = d == null ? null : d.result(Lang.EN), dde = d == null ? null : d.result(Lang.DE);
        if (den == null || dde == null) return l;
        // an infinitive is the verb: خواندن is read · lesen, not "reading" · Lektüre
        List<Lookup.Sense> es = verbs(q, den.senses), ds = verbs(q, dde.senses);
        String a = term(es, en.text), b = term(ds, de.text);
        if (a == null && b == null) {
            if (term(den.senses, en.text) == null && term(dde.senses, de.text) == null) return l;
            a = es.get(0).terms.get(0);
        }
        if (a == null) a = pairedWith(b, Lang.DE, ds, es);
        else if (b == null) b = pairedWith(a, Lang.EN, es, ds);
        // (a word of its own, not the other meaning the service chose: شیر → lion · Löwe stays)
        String de1 = b == null ? null : commoner(b, Lang.DE, ds, den.senses), en1 = a == null ? null : commoner(a, Lang.EN, es, dde.senses);
        if (de1 != null) b = de1;
        if (en1 != null) a = en1;
        if (a != null) l = with(l, en, leading(en, a, den.senses));
        return b == null ? l : with(l, de, leading(de, b, dde.senses));
    }

    /** For a Persian infinitive the groups of verbs, else (or when there is none) all. */
    private static List<Lookup.Sense> verbs(String q, List<Lookup.Sense> senses) {
        List<Lookup.Sense> out = new ArrayList<>();
        if (PersianVerbs.isVerbInfinitive(q)) for (Lookup.Sense s : senses) if (MeaningSource.coarse(s.pos).equals("verb")) out.add(s);
        return out.isEmpty() ? senses : out;
    }

    /** The entry's own word for a word of the service (to go: go; um zu sehen: sehen; der Baum: Baum), or null. */
    private static String term(List<Lookup.Sense> list, String word) {
        String w = Text.clean(word).replaceFirst("^(um )?zu ", "");
        for (Lookup.Sense s : list) if (place(s, w) >= 0) return s.terms.get(place(s, w));
        return null;
    }

    /**
     * The entry's first noun when it means the same as the service's noun and is much more common (Zuhause: Haus, both
     * "home"), or null.
     */
    private String commoner(String word, Lang lang, List<Lookup.Sense> mine, List<Lookup.Sense> others) {
        Lookup.Sense s = mine.get(0);
        Words words = lang == Lang.DE ? de : en;
        if (words == null || place(s, word) < 1 || !MeaningSource.coarse(s.pos).equals("noun")) return null;
        String top = s.terms.get(0);
        int a = words.rank(top), b = words.rank(word);
        if (a < 0 || b >= 0 && b < 4 * (a + 1) || NOT_ORDINARY.contains(top)) return null;
        Dict d = lang == Lang.DE ? deDict : enDict;
        // (the list counts "du hast" for die Hast and "ich muss" for das Muss)
        if (lang == Lang.DE) for (String v : GermanVerbs.lemmas(top)) if (verb(d.exact(v))) return null;
        Dict.Entry x = d.exact(top), y = d.exact(word);
        if (x == null || y == null) return null;
        List<Lookup.Sense> xs = x.targets.get(lang == Lang.DE ? Lang.EN : Lang.DE), ys = y.targets.get(lang == Lang.DE ? Lang.EN : Lang.DE);
        if (xs != null && ys != null) for (Lookup.Sense o : ys) for (String t : o.terms) if (listedText(xs, t) && has(others, t)) return top;
        return null;
    }

    /** Common nouns that are not the ordinary word for what they mean: said among friends, or only of one use. */
    private static final java.util.Set<String> NOT_ORDINARY = new java.util.HashSet<>(java.util.Arrays.asList(
            "Drink", "Uni", "Güte", "Nachbarschaft", "Porter", "Akzent"));

    private static boolean verb(Dict.Entry e) {
        if (e != null) for (List<Lookup.Sense> t : e.targets.values()) for (Lookup.Sense s : t) if (MeaningSource.coarse(s.pos).equals("verb")) return true;
        return false;
    }

    /** The word of the other language's list that translates {@code word}: by its own entry, else the first of its kind. */
    private String pairedWith(String word, Lang lang, List<Lookup.Sense> mine, List<Lookup.Sense> list) {
        Dict d = lang == Lang.EN ? enDict : deDict;
        Dict.Entry x = d == null ? null : d.exact(word);
        List<Lookup.Sense> own = x == null ? null : x.targets.get(lang == Lang.EN ? Lang.DE : Lang.EN);
        for (Lookup.Sense s : list) for (String t : s.terms) if (listedText(own, t)) return t;
        for (Lookup.Sense m : mine) if (place(m, word) >= 0)
            for (Lookup.Sense s : list) if (MeaningSource.coarse(s.pos).equals(MeaningSource.coarse(m.pos))) return s.terms.get(0);
        return null;
    }

    /**
     * Whether the word's main words are settled by {@link #pair}: no further question to the service is needed. So are
     * two words that go together and are not of the rare verb it lists (hause → home · خانه, not hausen "to live").
     */
    boolean settled(Lookup l) {
        if (l == null || l.source == Lang.FA) return false;
        Lookup.Result o = other(l), fa = l.result(Lang.FA);
        return entry(l) != null || l.source == Lang.DE && o != null && fa != null && !o.senses.isEmpty() && !listedText(o.senses, o.text)
                && linked(o.lang, o.text, fa.text);
    }

    /** Whether one of the groups has the word. */
    static boolean has(List<Lookup.Sense> senses, String word) {
        for (Lookup.Sense s : senses) if (place(s, word) >= 0) return true;
        return false;
    }

    /** The place of a word in a group of the dictionary, or -1. */
    private static int place(Lookup.Sense s, String word) {
        for (int i = 0; i < s.terms.size(); i++) if (sameWord(s.terms.get(i), word)) return i;
        // (right → درست است: درست)
        String bare = Text.persian(word) ? withoutCopula(word) : null;
        return bare == null || bare.equals(word) ? -1 : place(s, bare);
    }

    /** One word in any of the three languages: case, "to", an article, half spaces and tanwin do not count. */
    private static boolean sameWord(String a, String b) {
        return Text.persian(a) ? faKey(a).replace(" ", "").equals(faKey(b).replace(" ", "")) : sameText(a, b);
    }

    /**
     * The groups of the other language that translate this one of {@code mine}: of its word kind, else of a near one,
     * else those of a kind {@code mine} lacks (the verb "to cradle" has none: گهواره is the noun's).
     */
    private static List<Lookup.Sense> partners(Lookup.Sense s, List<Lookup.Sense> mine, List<Lookup.Sense> list) {
        String k = MeaningSource.coarse(s.pos);
        List<Lookup.Sense> out = new ArrayList<>();
        for (Lookup.Sense p : list) if (MeaningSource.coarse(p.pos).equals(k)) out.add(p);
        if (out.isEmpty()) for (Lookup.Sense p : list) if (MeaningSource.near(k).contains(MeaningSource.coarse(p.pos))) out.add(p);
        if (out.isEmpty()) for (Lookup.Sense p : list) {
            boolean taken = false;
            for (Lookup.Sense m : mine) taken |= MeaningSource.coarse(m.pos).equals(MeaningSource.coarse(p.pos));
            if (!taken) out.add(p);
        }
        return out;
    }

    /** The Persian meanings of an English or German word in its own entry, or null. */
    private List<Lookup.Sense> persianOf(Lang lang, String word) {
        Dict d = lang == Lang.EN ? enDict : deDict;
        // (with its capital: Sie is شما, sie او)
        String w = Text.clean(word).replaceFirst("^(to|the|a|an|der|die|das) ", "");
        Dict.Entry x = d == null ? null : d.find(w);
        return x != null && x.word.equalsIgnoreCase(w) ? x.targets.get(Lang.FA) : null;
    }

    /**
     * The service's Persian is none of the entry's words but goes with its other word: a word of one of them (Brötchen
     * → نان for نان صبحانه; not او for مال او), or one the service itself lists, of that word's own (gleich → same · همان).
     */
    private boolean fits(Lang lang, Lookup.Sense s, int i, Lookup.Sense p, String main, Lookup.Result raw) {
        if (!SMALL.contains(faKey(main))) for (String t : p.terms) if (words(t).contains(Text.unifyPersian(Text.clean(main)))) return true;
        List<Lookup.Sense> own = listed(raw.senses, main) ? persianOf(lang, s.terms.get(i)) : null;
        if (own != null) for (Lookup.Sense x : own)
            if (MeaningSource.coarse(x.pos).equals(MeaningSource.coarse(s.pos)) && hasTerm(java.util.Collections.singletonList(x), main)) return true;
        return false;
    }

    /** Persian pronouns and prepositions, which alone are not the word they are part of (مال او, به او). */
    private static final java.util.Set<String> SMALL = new java.util.HashSet<>(java.util.Arrays.asList(
            "من", "تو", "او", "ما", "شما", "انها", "ان ها", "ان", "این", "به", "در", "از", "با", "که", "را"));

    /** Persian given as a verb for a small word that is no known verb. */
    private boolean strayVerb(Lookup l, Lookup.Result fa) {
        String q = Text.clean(l.query);
        return l.source == Lang.DE && !q.isEmpty() && Character.isLowerCase(q.charAt(0)) && !GermanVerbs.isInfinitive(q)
                && PersianVerbs.isVerbInfinitive(fa.text);
    }

    /** Whether the English or German word's own entry has the Persian word (castle: قلعه). */
    private boolean linked(Lang lang, String a, String b) {
        return Text.persian(a) ? hasTerm(persianOf(lang, b), a) : hasTerm(persianOf(lang, a), b);
    }

    /** The two main words are translations of each other, also as forms of a verb (sagte · گفت: sagen, گفتن). */
    private boolean matches(Lookup.Result o, Lookup.Result fa) {
        if (o == null || fa == null) return false;
        String inf = persianInfinitive(fa.text);
        for (String x : new String[]{o.text, lemma(o)})
            if (x != null && (linked(o.lang, x, fa.text) || inf != null && linked(o.lang, x, inf))) return true;
        return false;
    }

    private static String lemma(Lookup.Result o) {
        String t = bare(o.text);
        return o.lang == Lang.EN ? EnglishVerbs.lemma(t) : GermanVerbs.lemma(t);
    }

    /** The service's pair is this verb's, as a form: said → sagte · گفت (say: sagen · گفتن). */
    private boolean formPair(Lookup l, Dict.Entry base) {
        Lookup.Result o = other(l), fa = l.result(Lang.FA);
        String x = o == null ? null : lemma(o), inf = fa == null ? null : persianInfinitive(fa.text);
        return x != null && inf != null && !same(inf, fa.text) && listedText(base.targets.get(o.lang), x) && hasTerm(base.targets.get(Lang.FA), inf);
    }

    /** The entry of the verb the typed word is a form of, or null. */
    private Dict.Entry verbOf(Lookup l) {
        String q = Text.clean(l.query), low = q.toLowerCase(Locale.ROOT);
        // (Rufe: the noun)
        if (l.source == Lang.DE && !q.isEmpty() && Character.isUpperCase(q.charAt(0))) return null;
        String base = l.source == Lang.EN ? EnglishVerbs.knownLemma(low) : GermanVerbs.knownLemma(low);
        Dict d = l.source == Lang.EN ? enDict : deDict;
        return base == null || base.equals(low) || d == null ? null : d.exact(base);
    }

    /** English words of the possessives (mein: my). */
    private static final java.util.Set<String> POSSESSIVE = new java.util.HashSet<>(java.util.Arrays.asList(
            "my", "your", "his", "its", "her", "our", "their"));

    /**
     * The entry a German possessive or adjective with an ending is a form of (unsere: unser; schönen: schön), or
     * null. Of ihr only the possessive (ihren: her · مال او, not "you" · شما).
     */
    private Dict.Entry declined(Lookup l) {
        String q = Text.clean(l.query);
        if (l.source != Lang.DE || deDict == null || q.contains(" ")) return null;
        for (String end : new String[]{"en", "em", "es", "er", "e"}) {
            if (!q.endsWith(end)) continue;
            String stem = q.substring(0, q.length() - end.length());
            if (stem.equals("eur")) stem = "euer";
            Dict.Entry b = deDict.exact(stem);
            if (b == null) continue;
            if (stem.matches("[mds]ein|[iI]hr|unser|euer") && !q.equals("ihnen")) {
                Dict.Entry p = new Dict.Entry(b.word, b.rank);
                for (java.util.Map.Entry<Lang, List<Lookup.Sense>> t : b.targets.entrySet()) {
                    List<Lookup.Sense> out = new ArrayList<>();
                    for (Lookup.Sense s : t.getValue()) {
                        List<String> terms = new ArrayList<>();
                        for (String x : s.terms) if (t.getKey() == Lang.FA ? x.startsWith("مال ") : POSSESSIVE.contains(x)) terms.add(x);
                        if (!terms.isEmpty()) out.add(new Lookup.Sense(s.pos, terms));
                    }
                    p.targets.put(t.getKey(), out);
                }
                return p;
            }
            // (not schöner, "more beautiful"; nor liebe, which the service reads as die Liebe)
            List<Lookup.Sense> en = b.targets.get(Lang.EN);
            if (!end.equals("er") && (b.word.equals(l.baseForm) || listedText(en, other(l).text)) && en != null && !en.isEmpty() && MeaningSource.coarse(en.get(0).pos).equals("adjective")) return b;
        }
        return null;
    }

    /**
     * The service meant the other translation's word as another kind than this group (raw Persian: حتی for "even"), one
     * the typed word can be (not einsteigen → board · تخته: the verb, whatever the Persian).
     */
    private boolean otherReading(Lookup.Result o, Lookup.Sense s, List<Lookup.Sense> all, String raw) {
        List<Lookup.Sense> own = persianOf(o.lang, o.text);
        boolean here = false, there = false;
        if (own != null) for (Lookup.Sense p : own) {
            boolean kind = MeaningSource.coarse(p.pos).equals(MeaningSource.coarse(s.pos));
            here |= kind;
            if (!hasTerm(java.util.Collections.singletonList(p), raw)) continue;
            if (kind) return false;
            for (Lookup.Sense m : all) there |= MeaningSource.coarse(m.pos).equals(MeaningSource.coarse(p.pos));
        }
        return here && there;
    }

    /** Not of two senses: one of them has a partner of its own in the other's group (lock: قفل, not قلعه). */
    private boolean goTogether(Lang lang, Lookup.Sense s, int i, Lookup.Sense p, int j) {
        String a = s.terms.get(i), b = p.terms.get(j);
        // the entry's own first pair, or the only word of its group
        boolean kind = MeaningSource.coarse(s.pos).equals(MeaningSource.coarse(p.pos));
        if (kind && (i == 0 && j == 0 || s.terms.size() == 1) || linked(lang, a, b)) return true;
        for (String t : s.terms) if (linked(lang, t, b)) return false;
        for (String t : p.terms) if (linked(lang, a, t)) return false;
        return true;
    }

    /**
     * The word of the other language that goes with the entry's word {@code i} of group {@code s}: one its own entry
     * has (or a word of it: away · دور, "دور از اینجا"), else the group's word that no other word of {@code s} has,
     * at the same place if it can be; or null.
     */
    private String partner(Lang lang, Lookup.Sense s, int i, List<Lookup.Sense> mine, List<Lookup.Sense> list) {
        List<Lookup.Sense> ps = partners(s, mine, list);
        String a = s.terms.get(i);
        for (Lookup.Sense p : ps) for (String t : p.terms) if (linked(lang, a, t)) return t;
        if (!Text.persian(a)) {
            List<Lookup.Sense> own = persianOf(lang, a);
            // (einsteigen: "get in", in no dictionary: the group's first word)
            if (own == null && i == 0 && !ps.isEmpty()) return ps.get(0).terms.get(0);
            if (own != null) for (Lookup.Sense p : ps) for (String t : p.terms) if (near(own, t)) return t;
        }
        for (Lookup.Sense p : ps) {
            String free = null;
            for (int j = 0; j < p.terms.size(); j++) {
                boolean taken = false;
                for (String x : s.terms) taken |= linked(lang, x, p.terms.get(j));
                if (!taken && (free == null || j == i)) free = p.terms.get(j);
            }
            if (free != null) return free;
        }
        return i == 0 && !ps.isEmpty() ? ps.get(0).terms.get(0) : null;
    }

    /** The result with another main word: the service's own, with what is shown below it. */
    private static Lookup.Result first(Lookup.Result r, Lookup.Result given) {
        return same(r.text, given.text) ? r : new Lookup.Result(r.lang, Text.clean(given.text), given.senses.isEmpty() ? r.senses : given.senses);
    }

    /** The result with the entry's word first, in its group; what the service gave stays after it. */
    static Lookup.Result leading(Lookup.Result r, String word, List<Lookup.Sense> dict) {
        if (r.text.equals(word)) return r;
        if (sameWord(r.text, word)) return same(r.text, word) && r.lang == Lang.FA ? r : new Lookup.Result(r.lang, word, r.senses);
        String k = "", old = Text.clean(r.text);
        List<String> all = new ArrayList<>();
        all.add(word);
        for (Lookup.Sense s : dict) if (k.isEmpty() && place(s, word) >= 0) {
            k = s.pos;
            all.addAll(s.terms);
        }
        Lookup.Sense hit = null;
        for (Lookup.Sense s : r.senses) if (hit == null && MeaningSource.coarse(s.pos).equals(MeaningSource.coarse(k))) hit = s;
        if (hit != null) {
            all.subList(1, all.size()).clear();
            all.addAll(hit.terms);
        }
        boolean seen = false;
        for (Lookup.Sense s : r.senses) seen |= place(s, old) >= 0;
        if (!seen) all.add(Math.min(all.size(), Services.MAX_TERMS - 1), old);
        List<String> group = new ArrayList<>();
        for (String t : all) {
            boolean has = false;
            for (String x : group) has |= sameWord(x, t);
            if (!has && group.size() < Services.MAX_TERMS) group.add(t);
        }
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense(hit != null ? hit.pos : k, group));
        for (Lookup.Sense s : r.senses) if (s != hit && senses.size() < Services.MAX_SENSES) senses.add(s);
        return new Lookup.Result(r.lang, word, senses);
    }

    /**
     * An English word that is a noun and a verb (hop, hug, climb) answered as one kind in Persian and the other in
     * German (hop → رازک, the plant · hüpfen): both shown as one kind, the English dictionary's first German kind
     * (else the Persian answer's), each from its own list of that kind when the service gave one.
     */
    Lookup sameKind(Lookup l) {
        if (l == null || l.source != Lang.EN) return l;
        String q = Text.clean(l.query);
        if (q.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0))) return l;
        Lookup.Result fa = l.result(Lang.FA), de = other(l);
        if (fa == null || de == null) return l;
        String fk = kindOf(fa, true), dk = kindOf(de, false);
        Dict.Entry e = enDict == null ? null : enDict.own(q.toLowerCase(Locale.ROOT), null);
        // the Persian not in the service's lists (suspect → مشکوک): its kind in the dictionary (an adjective)
        if (fk.isEmpty() && e != null) fk = kindOf(new Lookup.Result(Lang.FA, fa.text, e.targets.getOrDefault(Lang.FA,
                java.util.Collections.emptyList())), true);
        if (!major(fk) || !major(dk) || fk.equals(dk)) return l;
        String target = null;
        List<Lookup.Sense> d = e == null ? null : e.targets.get(Lang.DE);
        if (d != null && !d.isEmpty()) target = MeaningSource.coarse(d.get(0).pos);
        if (!major(target)) target = fk;
        // both only to a word the dictionary has for that kind (the service's noun list for skate opens
        // with ادم پست, a bad man): the service's own lists are not always in order of use
        List<Lookup.Sense> f = e == null ? null : e.targets.get(Lang.FA);
        Lookup.Result nf = toKind(fa, fk, target, f, true), nd = toKind(de, dk, target, d, true);
        // no Persian verb in the dictionary (peel: only پوست, the noun): the service's own verb made of the noun
        // shown (پوست کندن), which is that noun's own action and so of the same meaning
        if (nf == fa && "verb".equals(target) && "noun".equals(fk)) {
            String v = verbOfNoun(fa);
            if (v != null) nf = toKind(fa, fk, target, java.util.Collections.singletonList(
                    new Lookup.Sense("verb", java.util.Collections.singletonList(v))), true);
        }
        // no Persian verb in the dictionary at all (suspect: مظنون, مشکوک): the service's own first verb
        // (سوء ظن داشتن), as the German and the meaning are the verb
        if (nf == fa && "verb".equals(target) && "verb".equals(dk) && !hasKind(f, "verb")) nf = toKind(fa, fk, target, null, false);
        if (nf == fa && nd == de) return l;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x == fa ? nf : x == de ? nd : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense);
    }

    /** The service's first Persian infinitive that holds the main noun's words (پوست → پوست کندن), or null. */
    private static String verbOfNoun(Lookup.Result fa) {
        List<String> mw = words(fa.text);
        if (mw.isEmpty()) return null;
        for (Lookup.Sense s : fa.senses) {
            if (!MeaningSource.coarse(s.pos).equals("verb")) continue;
            for (String t : s.terms) {
                List<String> tw = words(t);
                if (tw.size() > mw.size() && tw.subList(0, mw.size()).equals(mw)
                        && (PersianVerbs.isVerbInfinitive(t) || PersianVerbs.isInfinitive(t))) return Text.clean(t);
            }
        }
        return null;
    }

    private static boolean major(String k) {
        return "noun".equals(k) || "verb".equals(k) || "adjective".equals(k);
    }

    /** The word kind of the group holding the main word; a Persian verb with no group is a verb. */
    /**
     * The word kind of a German or English translation: of the group that lists it, else of the first group when
     * the translation itself is not listed (entmutigt, given as an adjective with mutlos, verzagt).
     */
    private static String givenKind(Lookup.Result r) {
        String k = kindOf(r, false);
        if (!k.isEmpty() || r.senses.isEmpty()) return k;
        return MeaningSource.coarse(r.senses.get(0).pos);
    }

    private static String kindOf(Lookup.Result r, boolean persian) {
        for (Lookup.Sense s : r.senses)
            for (String t : s.terms) if (persian ? same(t, r.text) : sameText(t, r.text)) return MeaningSource.coarse(s.pos);
        return persian && persianVerb(r.text) ? "verb" : "";
    }

    /**
     * The result with a group of word kind {@code target} first and its main word: the dictionary's first word of
     * that kind the service also lists, else the dictionary's first; with no dictionary words of that kind (strict)
     * the result stays (chime: schlagen, the service's first German verb, is not what a bell does).
     */
    private static Lookup.Result toKind(Lookup.Result r, String kind, String target, List<Lookup.Sense> dict, boolean strict) {
        if (kind.equals(target)) return r;
        List<String> known = new ArrayList<>();
        if (dict != null) for (Lookup.Sense s : dict) if (MeaningSource.coarse(s.pos).equals(target)) for (String t : s.terms) known.add(Text.clean(t));
        if (strict && known.isEmpty()) return r;
        Lookup.Sense hit = null;
        for (Lookup.Sense s : r.senses) if (hit == null && MeaningSource.coarse(s.pos).equals(target) && !s.terms.isEmpty()) hit = s;
        String main = null;
        for (String t : known) if (main == null && hit != null && (strict ? listed(java.util.Collections.singletonList(hit), t) : listedText(java.util.Collections.singletonList(hit), t))) main = t;
        if (main == null && !known.isEmpty()) main = known.get(0);
        if (main == null && hit != null) main = Text.clean(hit.terms.get(0));
        if (main == null) return r;
        List<Lookup.Sense> senses = new ArrayList<>();
        if (hit == null) senses.add(new Lookup.Sense(target, known));
        else {
            List<String> terms = new ArrayList<>();
            terms.add(main);
            for (String t : hit.terms) if (!(strict ? same(t, main) : sameText(t, main))) terms.add(t);
            senses.add(new Lookup.Sense(hit.pos, terms));
        }
        for (Lookup.Sense s : r.senses) if (s != hit) senses.add(s);
        return new Lookup.Result(r.lang, main, senses);
    }

    /** The Persian word list (Lexicon sets it), to put back a missing madda; null in tests that need none. */
    static volatile Words persianWords;

    /** The Persian as written: its madda ({@link #madda}) and a plural's half space ({@link #halfSpace}). */
    private static Lookup.Result withMadda(Lookup.Result r) {
        String main = halfSpace(madda(r.text));
        boolean changed = !main.equals(r.text);
        List<Lookup.Sense> senses = new ArrayList<>();
        for (Lookup.Sense s : r.senses) {
            List<String> terms = new ArrayList<>();
            for (String t : s.terms) {
                String m = halfSpace(madda(t));
                if (!m.equals(t)) changed = true;
                terms.add(m);
            }
            senses.add(new Lookup.Sense(s.pos, terms));
        }
        return changed ? new Lookup.Result(r.lang, main, senses) : r;
    }

    private static final java.util.regex.Pattern PLURAL_SPACE =
            java.util.regex.Pattern.compile("([\\u0621-\\u064A\\u0671-\\u06D3\\u06FA-\\u06FC]) +(ها|های|هایی|هایم|هایت|هایش|هایمان|هایتان|هایشان)(?![\\u0600-\\u06FF])");

    /** می and نمی before a verb; not می, the wine (می و معشوق, می ناب). */
    private static final java.util.regex.Pattern VERB_SPACE =
            java.util.regex.Pattern.compile("(?<![\\u0600-\\u06FF\\u200C])(ن?می) +(?!(و|را|ناب)(?![\\u0600-\\u06FF]))(?=[\\u0621-\\u06CC])");

    /** A Persian plural or verb written with a space (قلم ها, می رود) with the half space it is written with: قلم‌ها, می‌رود. */
    static String halfSpace(String fa) {
        if (fa == null || fa.indexOf('ه') < 0 && fa.indexOf('م') < 0) return fa;
        return VERB_SPACE.matcher(PLURAL_SPACE.matcher(fa).replaceAll("$1\u200c$2")).replaceAll("$1\u200c");
    }

    private static final java.util.regex.Pattern SMALL_I = java.util.regex.Pattern.compile("(?<![\\p{L}\\p{N}.'’/-])i(?=(['’](m|ve|ll|d))?( |$))");

    /** The English "I", which the service writes small in a short answer (رفتم → "i went"). */
    static String capitalI(String en) {
        return en == null || en.indexOf(' ') < 0 || en.indexOf('i') < 0 ? en : SMALL_I.matcher(en).replaceAll("I");
    }

    /** Each word that starts with ا, unknown as it is but known with آ (امد → آمد, اخر → آخر). */
    static String madda(String text) {
        Words fa = persianWords;
        if (fa == null || text == null || text.indexOf('ا') < 0) return text;
        String[] w = text.split(" ", -1);
        boolean changed = false;
        for (int i = 0; i < w.length; i++) {
            String t = w[i];
            if (t.length() < 2 || t.charAt(0) != 'ا' || fa.known(t)) continue;
            String a = "آ" + t.substring(1);
            if (fa.known(a)) {
                w[i] = a;
                changed = true;
            }
        }
        return changed ? String.join(" ", w) : text;
    }

    /** A grammar note in place of a Persian word: "گذشته فعل امدن" ("past of the verb come"), "اسم مفعول …". */
    static boolean gloss(String fa) {
        String t = faKey(fa);
        return t.startsWith("گذشته فعل") || t.startsWith("ماضی فعل") || t.startsWith("اسم مفعول") || t.startsWith("صفت مفعولی")
                || t.startsWith("وجه وصفی") || t.startsWith("سوم شخص مفرد");
    }

    /** The Persian without grammar notes (came → "گذشته فعل امدن", listed with امد): the first real word shown. */
    private static Lookup.Result withoutGloss(Lookup.Result r) {
        boolean any = gloss(r.text);
        for (Lookup.Sense s : r.senses) for (String t : s.terms) any |= gloss(t);
        if (!any) return r;
        List<Lookup.Sense> out = new ArrayList<>();
        String first = null;
        for (Lookup.Sense s : r.senses) {
            List<String> terms = new ArrayList<>();
            for (String t : s.terms) if (!gloss(t)) terms.add(t);
            if (terms.isEmpty()) continue;
            if (first == null) first = terms.get(0);
            out.add(new Lookup.Sense(s.pos, terms));
        }
        String main = gloss(r.text) ? first : r.text;
        return main == null ? r : new Lookup.Result(r.lang, main, out);
    }

    /**
     * A German word in small letters the service read as the noun written with a capital: its word kinds are
     * the noun's (habe → "have", but listed as noun: possessions, the meaning of die Habe; gute → good, listed
     * as die Güte; macht → "might", die Macht). The noun's word kinds are dropped and the word's own dictionary
     * form named (haben, gut, machen) with its meanings; a translation that was the noun's (might) becomes the
     * dictionary form's (make · درست کردن).
     */
    private Lookup notTheNoun(Lookup l) {
        return notTheNounRead(l);
    }

    /**
     * A German noun (typed with its capital) shown in Persian as a said or ordered verb (Glückwunsch → تبریک
     * می گویم, "I congratulate"; Bescheid → اطلاع دهید, "inform!"; Aussehen → نگاه کن, "look!"): the
     * dictionary's Persian noun (تبریک), else the service's first Persian noun that is no verb (اطلاع, نگاه).
     * <p>
     * A form of a noun that is no verb used as a noun (Stifte, the plural of Stift, not das Essen) is read as that
     * noun, though the service reads the verb of the same letters (ich stifte, of stiften: "to cause"): the noun is
     * its dictionary form, a Persian verb is put behind the noun even as an infinitive (Stifte → قلم‌ها, not
     * باعث شدن), and the nouns are listed first.
     */
    private Lookup nounNotVerbForm(Lookup l) {
        if (l.source != Lang.DE || nouns == null) return l;
        String q = Text.clean(l.query);
        if (q.length() < 3 || q.contains(" ") || !Character.isUpperCase(q.charAt(0))) return l;
        Nouns.Info info = nouns.exact(q);
        // a verb used as a noun (das Empfinden), not in the noun lists: its Persian infinitive names the act
        boolean nominal = info == null && nominalInfinitive(q);
        if (info == null && !nominal) return l;
        // a form of a noun (Stifte of Stift), not the noun itself (Lauf, Heute) nor a verb used as one (das Essen)
        String formOf = nouns.formOf(q);
        boolean form = formOf != null;
        Lookup asNoun = form ? readAsNoun(l, formOf) : l;
        Lookup.Result fa = asNoun.result(Lang.FA);
        if (fa == null) return asNoun;
        String main = Text.clean(fa.text);
        // the Persian is no verb (قلم‌ها): the noun's reading fits it
        if (main.isEmpty() || !persianVerb(main)) return asNoun;
        // a verb said or ordered: no infinitive (خوردن may name the act of das Essen, دویدن that of der Lauf) unless
        // the word is a noun's form
        if (!form && (PersianVerbs.isVerbInfinitive(main) || PersianVerbs.isInfinitive(main))) return l;
        String pick = null;
        Dict.Entry e = deDict == null ? null : deDict.find(q);
        if (e != null && e.word.equals(q) && e.targets.get(Lang.FA) != null)
            for (Lookup.Sense x : e.targets.get(Lang.FA))
                if (pick == null && kind(x).startsWith("noun")) for (String t : x.terms) if (pick == null && !persianVerb(t)) pick = Text.clean(t);
        if (pick == null) for (Lookup.Sense x : fa.senses)
            if (pick == null && kind(x).startsWith("noun")) for (String t : x.terms) if (pick == null && !persianVerb(t) && !same(t, main)) pick = Text.clean(t);
        // a real noun's form said as a verb made of one of the noun's own words (Rufe → فریاد می زند, "shouts"):
        // that word (فریاد)
        if (pick == null && form) {
            Dict.Entry ne = deDict == null ? null : deDict.exact(formOf);
            List<Lookup.Sense> nf = ne == null ? null : ne.targets.get(Lang.FA);
            List<String> said = words(main);
            if (nf != null) for (Lookup.Sense x : nf)
                if (pick == null && kind(x).startsWith("noun"))
                    for (String t : x.terms) if (pick == null && !t.contains(" ") && said.size() > 1 && listedWord(said, t)) pick = Text.clean(t);
        }
        if (pick == null && (nominal || nominalInfinitive(q))) {
            String inf = persianInfinitive(main);
            // a compound with کردن or زدن: its first part is the noun (احساس کنید → احساس; فریاد بزن → فریاد)
            if (inf != null) {
                List<String> w = words(inf);
                String last = w.get(w.size() - 1);
                pick = w.size() >= 2 && (last.equals("کردن") || last.equals("زدن")) ? String.join(" ", w.subList(0, w.size() - 1)) : inf;
            }
        }
        // no Persian noun for it: the answer stays the verb's, all of it (not a noun's base form over a verb: Küsse,
        // می بوسم)
        if (pick == null || pick.isEmpty()) return l;
        // the nouns first (the chips read Noun · Verb, the noun chosen), the verb's other words after them
        List<Lookup.Sense> senses = new ArrayList<>(), others = new ArrayList<>();
        for (Lookup.Sense x : fa.senses) {
            List<String> ts = new ArrayList<>();
            for (String t : x.terms) if (!same(t, main)) ts.add(t);
            if (!ts.isEmpty()) (kind(x).startsWith("noun") ? senses : others).add(new Lookup.Sense(x.pos, ts));
        }
        senses.addAll(others);
        if (senses.isEmpty()) senses.add(new Lookup.Sense("noun", new ArrayList<>(java.util.Collections.singletonList(pick))));
        return with(asNoun, fa, new Lookup.Result(Lang.FA, pick, senses));
    }

    /**
     * A form of a German noun the service read as a verb form of the same letters (Stifte: "pens", with the groups
     * of stiften): the noun as the dictionary form (the meaning, the level and the word family are the noun's),
     * and an English translation without a noun group gets one with its own word, before the verb's.
     */
    private static Lookup readAsNoun(Lookup l, String noun) {
        String bf = Text.clean(l.baseForm == null ? "" : l.baseForm);
        boolean base = !bf.equals(noun) && (bf.isEmpty() || Character.isLowerCase(bf.charAt(0)));
        Lookup.Result en = l.result(Lang.EN);
        Lookup.Result enNow = en;
        if (en != null && !en.senses.isEmpty() && !Text.clean(en.text).isEmpty() && !hasKind(en.senses, "noun")
                && !listedText(en.senses, en.text) && !en.text.contains(" ")) {
            List<Lookup.Sense> ss = new ArrayList<>();
            ss.add(new Lookup.Sense("noun", new ArrayList<>(java.util.Collections.singletonList(Text.clean(en.text)))));
            ss.addAll(en.senses);
            enNow = new Lookup.Result(Lang.EN, en.text, ss);
        }
        if (!base && enNow == en) return l;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x == en ? enNow : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, base ? noun : l.baseForm, l.sense);
    }

    /** A capitalised German infinitive (Empfinden, Festnehmen): the small-letter word is a verb the app knows. */
    private boolean nominalInfinitive(String q) {
        String low = q.toLowerCase(Locale.GERMAN);
        if (!GermanVerbs.isInfinitive(low)) return false;
        if (low.equals(GermanVerbs.knownLemma(low))) return true;
        Dict.Entry e = deDict == null ? null : deDict.exact(low);
        List<Lookup.Sense> fs = e == null ? null : e.targets.get(Lang.FA);
        return fs != null && !fs.isEmpty() && kind(fs.get(0)).startsWith("verb");
    }

    /**
     * A noun of the dictionary the service was asked for in small letters and read as the verb with its letters (wand:
     * a form of winden, "wind, twist"): without that verb, with the dictionary's own meanings where none are left.
     */
    private Lookup withoutTheVerb(Lookup l, String q) {
        if (l.source != Lang.DE || deDict == null || !Character.isUpperCase(q.charAt(0)) || l.baseForm.isEmpty()
                || !Character.isLowerCase(l.baseForm.charAt(0))) return l;
        Dict.Entry e = deDict.exact(q);
        String low = q.toLowerCase(Locale.GERMAN);
        if (e == null || !Resolver.hasKind(e, "noun") || deDict.exact(low) != null || !l.baseForm.equals(GermanVerbs.lemma(low))) return l;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : l.results) {
            List<Lookup.Sense> own = e.targets.get(r.lang), left = new ArrayList<>(), verb = new ArrayList<>();
            for (Lookup.Sense s : r.senses) (kind(s).startsWith("verb") ? verb : left).add(s);
            if (own == null || own.isEmpty()) {
                rs.add(r);
                continue;
            }
            boolean verbs = left.isEmpty() && !listedText(own, r.text) && (listedText(verb, r.text) || persianVerb(r.text));
            rs.add(new Lookup.Result(r.lang, verbs ? own.get(0).terms.get(0) : r.text, left.isEmpty() ? own : left));
        }
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, "", l.sense);
    }

    /** Whether the English of a German word is a noun: its first meanings, or the group its translation stands in. */
    private static boolean nounMeanings(Lookup l) {
        Lookup.Result r = l.result(Lang.EN);
        if (r == null || r.senses.isEmpty()) return false;
        if (kind(r.senses.get(0)).startsWith("noun")) return true;
        for (Lookup.Sense s : r.senses) if (kind(s).startsWith("noun") && listed(java.util.Collections.singletonList(s), r.text)) return true;
        return false;
    }

    private Lookup notTheNounRead(Lookup l) {
        String q = Text.clean(l.query), bf = Text.clean(l.baseForm == null ? "" : l.baseForm);
        if (l.source != Lang.DE || deDict == null || bf.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0))) return l;
        boolean nouns = false, mainListed = false;
        for (Lookup.Result r : l.results) {
            if (r.lang == Lang.FA) continue;
            for (Lookup.Sense s : r.senses) {
                if (kind(s).startsWith("noun")) nouns = true;
                if (listed(java.util.Collections.singletonList(s), r.text)) mainListed = true;
            }
        }
        String lemma = smallBase(q);
        // the noun with a capital (habe: die Habe), or another word altogether, whose groups do not even hold the
        // translation (weißt → "know", listed as weißen: whiten; gesagt → "said", listed as gesägt: serrated),
        // while the word is a form of a word of the dictionary (wissen, sagen)
        boolean noun = Character.isUpperCase(bf.charAt(0)) && smallWord(q) && nouns;
        boolean other = !noun && !mainListed && !bf.equalsIgnoreCase(q) && lemma != null && !lemma.equalsIgnoreCase(bf);
        if (!noun && !other) return l;
        Dict.Entry le = lemma == null ? null : deDict.find(lemma);
        if (le != null && !le.word.equals(lemma)) le = null;
        List<Lookup.Result> rs = new ArrayList<>();
        boolean asNoun = false;
        if (noun) for (Lookup.Result r : l.results) {
            if (r.lang == Lang.FA) continue;
            for (Lookup.Sense s : r.senses) if (kind(s).startsWith("noun") && listed(java.util.Collections.singletonList(s), r.text)) asNoun = true;
        }
        for (Lookup.Result r : l.results) {
            if (r.lang == Lang.FA && !asNoun) {
                rs.add(r);
                continue;
            }
            List<Lookup.Sense> own = new ArrayList<>(), mine = new ArrayList<>();
            if (noun) for (Lookup.Sense s : r.senses) if (!kind(s).startsWith("noun")) own.add(s);
            List<Lookup.Sense> ls = le == null ? null : le.targets.get(r.lang);
            if (ls != null) for (Lookup.Sense s : ls) if (!kind(s).startsWith("noun")) mine.add(s);
            String main = r.text;
            if (asNoun && !mine.isEmpty()) main = mine.get(0).terms.get(0);
            List<Lookup.Sense> senses = own.isEmpty() ? mine : own;
            if (r.lang == Lang.FA && !asNoun) senses = r.senses;
            rs.add(new Lookup.Result(r.lang, main, senses));
        }
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, lemma == null ? "" : lemma, l.sense);
    }

    /**
     * A conjugated Persian verb typed (کنی "you do", دارم "I have"), which is no word of the dictionaries on its
     * own (not بینی, the nose; not روی, on): its dictionary form is the infinitive (کردن، داشتن), not the present
     * stem the service may name (دار, the gallows, whose noun groups are then the stem's, not the verb's). An
     * English or German answer that only spells the Persian as a name (کنی → "Kenny") is the dictionary's word
     * for the infinitive (do, tun), the one the service lists among its own meanings first.
     */
    private Lookup persianVerbForm(Lookup l) {
        if (l.source != Lang.FA || enDict == null || deDict == null) return l;
        String q = Text.clean(l.query);
        if (q.isEmpty() || q.contains(" ") || PersianVerbs.isInfinitive(q)) return l;
        String inf = PersianVerbs.infinitiveOf(q);
        // a subjunctive without ب, as in compound verbs (کار کنی): کنی → کردن
        if (inf == null) inf = PersianVerbs.infinitiveOfBare(q);
        if (inf == null || same(inf, q)) return l;
        if (!enDict.fromPersian(q).isEmpty() || !deDict.fromPersian(q).isEmpty()) return l;
        String bf = Text.clean(l.baseForm == null ? "" : l.baseForm);
        boolean stem = !bf.isEmpty() && !same(bf, inf) && !PersianVerbs.isVerbInfinitive(bf);
        Lookup dict = Dict.persian(inf, enDict, deDict, l.time);
        boolean changed = stem || bf.isEmpty();
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : l.results) {
            Lookup.Result d0 = dict == null ? null : dict.result(r.lang);
            // the dictionary's verbs only (داشتن: have, not the adjective "own")
            List<Lookup.Sense> dv = new ArrayList<>();
            if (d0 != null) for (Lookup.Sense s : d0.senses) if (MeaningSource.coarse(s.pos).equals("verb")) dv.add(s);
            Lookup.Result d = d0 == null ? null : dv.isEmpty() ? d0 : new Lookup.Result(r.lang, dv.get(0).terms.get(0), dv);
            List<Lookup.Sense> senses = r.senses;
            boolean verbGroups = false;
            for (Lookup.Sense s : r.senses) verbGroups |= MeaningSource.coarse(s.pos).equals("verb");
            if (stem && d != null && !verbGroups) senses = d.senses;
            String main = r.text;
            if (d != null && nameLike(r)) {
                main = null;
                for (Lookup.Sense s : d.senses) for (String t : s.terms) if (main == null && listedText(r.senses, t)) main = t;
                if (main == null) main = d.text;
                if (senses.isEmpty()) senses = d.senses;
            }
            if (!main.equals(r.text) || senses != r.senses) {
                changed = true;
                rs.add(new Lookup.Result(r.lang, main, senses));
            } else rs.add(r);
        }
        return changed ? new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, inf, l.sense) : l;
    }

    /** An English or German answer that is a name (Kenny): one word with a capital, which the word list lacks. */
    private boolean nameLike(Lookup.Result r) {
        String t = Text.clean(r.text);
        if (t.length() < 2 || t.contains(" ") || !Character.isUpperCase(t.charAt(0)) || Text.hasPersian(t) || listedText(r.senses, t)) return false;
        String low = t.toLowerCase(Locale.ROOT);
        if (r.lang == Lang.EN) return en != null && !en.known(low);
        if (r.lang == Lang.DE) return de != null && !de.known(t) && !de.known(low);
        return false;
    }

    /**
     * The service's dictionary form when it is another form of the same irregular verb, or a word the form only
     * looks like (konnte → "könnte": können; does → "doe", a female deer: do): the verb's infinitive.
     */
    private Lookup baseForm(Lookup l) {
        String q = Text.clean(l.query), bf = Text.clean(l.baseForm == null ? "" : l.baseForm);
        if (q.isEmpty() || q.contains(" ") || bf.isEmpty() || bf.equalsIgnoreCase(q) || !Character.isLowerCase(q.charAt(0))) return l;
        String low = q.toLowerCase(Locale.ROOT), sure = null;
        if (l.source == Lang.DE) {
            String k = GermanVerbs.knownLemma(low);
            // (not gleiche → gleich: an adjective of the dictionary, though also the order "gleich!" of gleichen)
            if (k != null && !k.equals(bf) && Character.isLowerCase(bf.charAt(0)) && GermanVerbs.isKnownForm(bf)
                    && k.equals(GermanVerbs.knownLemma(bf)) && (deDict == null || deDict.exact(bf) == null)) sure = k;
        } else if (l.source == Lang.EN) {
            String k = EnglishVerbs.knownLemma(low);
            if (k != null && !k.equalsIgnoreCase(bf)) sure = k;
        }
        return sure == null ? l : new Lookup(l.query, l.source, l.results, l.service, l.time, l.suggestion, sure, l.sense);
    }

    /**
     * A German word whose dictionary has it both with a capital and in small letters (der Morgen: morning; morgen:
     * tomorrow), answered with the other spelling's meaning: the meaning of the spelling typed, from the service's
     * group of that kind when it has one, else from the dictionary. A capital only at the start of a sentence
     * (Unter, the card, typed for unter) is left alone: the dictionary reads it as the small word.
     */
    private Lookup.Result homograph(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query);
        if (l.source != Lang.DE || deDict == null || q.isEmpty() || q.contains(" ")) return r;
        Dict.Entry own = deDict.find(q);
        if (own == null || !own.word.equals(q)) return r;
        Dict.Entry alt = deDict.exact(Character.isUpperCase(q.charAt(0)) ? q.toLowerCase(Locale.GERMAN) : Compounds.capital(q));
        if (alt == null || alt == own) return r;
        List<Lookup.Sense> mine = own.targets.get(r.lang), theirs = alt.targets.get(r.lang);
        if (mine == null || mine.isEmpty() || mine.get(0).terms.isEmpty() || theirs == null) return r;
        boolean fa = r.lang == Lang.FA;
        if ((fa ? listed(mine, r.text) : listedText(mine, r.text)) || !(fa ? listed(theirs, r.text) : listedText(theirs, r.text))) return r;
        String k = kind(mine.get(0));
        java.util.Set<String> theirKinds = new java.util.HashSet<>(), myKinds = new java.util.HashSet<>();
        for (Lookup.Sense s : theirs) theirKinds.add(kind(s));
        for (Lookup.Sense s : mine) myKinds.add(kind(s));
        // the service's group of the typed spelling's kind (Morgen: its nouns) first, with the dictionary's word
        // (wissen → "knowledge", die Wissen's, listed as the verb "realize": know)
        for (Lookup.Sense s : r.senses) {
            if (!kind(s).equals(k) || s.terms.isEmpty() || (fa ? listed(theirs, s.terms.get(0)) : listedText(theirs, s.terms.get(0)))) continue;
            List<Lookup.Sense> senses = new ArrayList<>();
            senses.add(s);
            for (Lookup.Sense x : r.senses) if (x != s) senses.add(x);
            return new Lookup.Result(r.lang, mine.get(0).terms.get(0), senses);
        }
        List<Lookup.Sense> senses = new ArrayList<>(mine);
        for (Lookup.Sense x : r.senses)
            if (!myKinds.contains(kind(x)) && !theirKinds.contains(kind(x)) && senses.size() < Services.MAX_SENSES) senses.add(x);
        return new Lookup.Result(r.lang, mine.get(0).terms.get(0), senses);
    }

    /**
     * A verb answered in Persian with a conjugated form (habe → "have" · دارند, "they have"; konnte → توانست; can
     * → می تواند): the infinitive (داشتن، توانستن), the dictionary's for the verb's dictionary form (haben, können,
     * can), with the verb's Persian words; the service's form stays in the list. For a German form in small
     * letters whose dictionary form is a verb, or an English verb typed in its dictionary form. Null-safe: the
     * result itself when nothing changes.
     */
    private Lookup.Result persianInfinitive(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query), main = Text.clean(r.text);
        if (q.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0)) || main.isEmpty()) return r;
        if (PersianVerbs.isVerbInfinitive(main) || PersianVerbs.isInfinitive(main)) return r;
        if (!actsAsVerb(other(l)) && !bareVerbForm(l, q)) return r;
        String inf = persianInfinitive(main);
        Dict.Entry e;
        if (l.source == Lang.DE && deDict != null) {
            String base = germanVerbBase(l, q);
            if (base == null) {
                Lookup.Result x = verbOfEnglish(l, r, q, main, inf);
                // a German infinitive no list knows, given in Persian in a form of a verb (warnen → "warn" ·
                // هشدار دهد): the infinitive, as for a known one (هشدار دادن)
                if (x != r || inf == null || !englishBase(other(l)) || !q.toLowerCase(Locale.GERMAN).endsWith("n")) return x;
                base = q.toLowerCase(Locale.GERMAN);
            }
            e = deDict.exact(base);
            List<String> v = verbs(e);
            if (!v.isEmpty() && !listed(e.targets.get(Lang.FA), main) && !ownWord(l, r, main)) {
                String of = formOf(main, v);
                if (of != null) inf = of;                  // طول می کشد: طول کشیدن (not کشتن), the verb's own
                else if (otherVerb(main, inf, v) && englishAgrees(l) || notAVerb(l, q, main, inf))
                    return verbOfDictionary(l, r, main, inf, v);
            }
            if (v.isEmpty()) {
                Lookup.Result x = verbOfEnglish(l, r, q, main, inf);
                if (x != r) return x;
            }
            if (inf == null) return r;
        } else if (l.source == Lang.EN && enDict != null) {
            if (inf == null) return verbOfEnglish(l, r, q, main, null);
            String low = q.toLowerCase(Locale.ROOT);
            // a form (is → است, am → هستم) is translated as the form; only the dictionary form as the infinitive
            if (EnglishVerbs.knownLemma(low) != null || !low.equals(EnglishVerbs.lemma(low))) return r;
            e = enDict.own(q, null);
            List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
            // the dictionary's Persian a verb first, or (notice: a noun first) a verb too, with the German
            // shown as the verb: an order (اطلاع دهید, "notify!") is never the answer for the verb
            boolean faVerb = false;
            if (fa != null) for (Lookup.Sense s : fa) faVerb |= MeaningSource.coarse(s.pos).equals("verb");
            if (fa == null || fa.isEmpty()) {
                // a verb the dictionary lacks (hire · استخدام کنید, "hire!"): the infinitive when the service
                // lists it as a verb too (استخدام کردن) and the German is a verb
                if (!actsAsVerb(other(l)) || !listedAs(r.senses, inf, "verb")) return r;
            } else if (!MeaningSource.coarse(fa.get(0).pos).equals("verb") && !(faVerb && actsAsVerb(other(l)))) return r;
        } else return r;
        List<String> verbs = new ArrayList<>();
        List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
        if (fa != null) for (Lookup.Sense s : fa) if (MeaningSource.coarse(s.pos).equals("verb")) verbs.addAll(s.terms);
        String best = inf;
        if (!verbs.isEmpty() && !listed(java.util.Collections.singletonList(new Lookup.Sense("verb", verbs)), inf) && !inf.contains(" "))
            for (String t : verbs) {
                if (PersianVerbs.isVerbInfinitive(t) || PersianVerbs.isInfinitive(t)) {
                    best = t;
                    break;
                }
            }
        // The Persian mirrors the English: for the English dictionary form (habe → "have") the infinitive, never
        // a form of another person (دارند, "they have"); for an English form (ist → "is", ging → "went") the
        // service's Persian form (است, رفت), the infinitive after it in the list
        // a du-imperative (geh → "go" · برو, sag → بگو) keeps the order too
        // when the Persian is an order too (not hab → دارند, sei → باشد)
        // the German itself an infinitive the service took for a past (begeben → "embarked" · سوار شد): no form
        String low = q.toLowerCase(Locale.GERMAN);
        boolean ownInfinitive = l.source == Lang.DE && GermanVerbs.isInfinitive(low) && e != null && low.equals(e.word.toLowerCase(Locale.GERMAN));
        boolean form = l.source == Lang.DE && (!englishBase(other(l)) && !ownInfinitive || duImperative(q) && persianOrder(main));
        List<String> terms = new ArrayList<>();
        List<String> all = new ArrayList<>();
        if (form) all.add(main);
        all.add(best);
        all.addAll(verbs);
        for (Lookup.Sense s : r.senses) if (MeaningSource.coarse(s.pos).equals("verb")) all.addAll(s.terms);
        all.add(main);
        for (String t : all) {
            String c = Text.clean(t);
            boolean seen = false;
            for (String x : terms) seen |= same(x, c);
            if (!c.isEmpty() && !seen && terms.size() < Services.MAX_TERMS) terms.add(c);
        }
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense(verbKind(other(l)), terms));
        for (Lookup.Sense s : r.senses) if (!MeaningSource.coarse(s.pos).equals("verb") && senses.size() < Services.MAX_SENSES) senses.add(s);
        return new Lookup.Result(r.lang, form ? main : best, senses);
    }

    /**
     * An English past or participle (used, base use) answered in Persian with an adjective of another meaning,
     * none of whose words the verb's Persian has (دست دوم, "second-hand", for استفاده کردن): the participle of
     * the verb the service lists too (استفاده‌شده), the adjective after it.
     */
    private Lookup.Result participle(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query), bf = Text.clean(l.baseForm == null ? "" : l.baseForm), main = Text.clean(r.text);
        if (l.source != Lang.EN || enDict == null || q.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0))
                || bf.isEmpty() || bf.equalsIgnoreCase(q) || main.isEmpty()) return r;
        String low = q.toLowerCase(Locale.ROOT), b = bf.toLowerCase(Locale.ROOT);
        if (!b.equals(EnglishVerbs.knownLemma(low)) && !low.equals(b + "d") && !low.equals(b + "ed") && !b.equals(EnglishVerbs.lemma(low))) return r;
        if (!low.endsWith("ed") && !low.endsWith("en") && !low.endsWith("t")) return r;
        if (PersianVerbs.isVerbInfinitive(main) || persianInfinitive(main) != null || participle(main)) return r;
        List<String> verbs = new ArrayList<>(verbs(enDict.own(bf, null)));
        for (Lookup.Sense s : r.senses) if (MeaningSource.coarse(s.pos).equals("verb")) verbs.addAll(s.terms);
        if (verbs.isEmpty()) return r;
        List<String> mw = words(main);
        java.util.Set<String> parts = new java.util.HashSet<>();
        for (String v : verbs) {
            List<String> vw = words(v);
            for (String w : vw) if (mw.contains(w)) return r;              // tired → خسته (خسته کردن): its own
            if (vw.size() >= 2) parts.add(String.join(" ", vw.subList(0, vw.size() - 1)));
        }
        for (Lookup.Sense s : r.senses)
            for (String t : s.terms) {
                List<String> tw = words(t);
                if (tw.size() >= 2 && participle(t) && parts.contains(String.join(" ", tw.subList(0, tw.size() - 1)))) {
                    List<Lookup.Sense> senses = new ArrayList<>();
                    for (Lookup.Sense x : r.senses) {
                        if (!x.terms.contains(t)) {
                            senses.add(x);
                            continue;
                        }
                        List<String> terms = new ArrayList<>();
                        terms.add(t);
                        for (String y : x.terms) if (!y.equals(t)) terms.add(y);
                        senses.add(0, new Lookup.Sense(x.pos, terms));
                    }
                    return new Lookup.Result(r.lang, t, senses);
                }
            }
        return r;
    }

    /**
     * A German verb the built-in dictionary lacks, given as a verb in English but answered in Persian with no verb
     * at all (schneien → "snow" · برف, the noun): the service's own Persian verb if it lists one, else the
     * Persian verb the English dictionary has for the English verb (snow → برف آمدن); the noun after it.
     */
    private Lookup.Result verbOfEnglish(Lookup l, Lookup.Result r, String q, String main, String inf) {
        if (inf != null || main.endsWith(" است") || main.startsWith("خواه")) return r;
        String low = q.toLowerCase(Locale.GERMAN);
        if (l.source == Lang.EN) return verbOfGerman(l, r, low, main);
        if (!low.endsWith("n") && GermanVerbs.knownLemma(low) == null) return r;
        // a noun too (essen: das Essen), more common than the verb: the noun may be meant
        // (the word list has no capitals, so das Essen and essen share one rank: the noun's Persian must not be
        // the service's answer for the verb, as برف is not a verb's: then the verb is meant; else it stays)
        if (nounToo(q) && GermanVerbs.knownLemma(low) == null && !GermanVerbs.isInfinitive(low)
                && !moreCommon(low, nouns.exact(Compounds.capital(Text.clean(q))).noun)) return r;
        for (String w : faKey(main).split(" ")) if (PersianVerbs.infinitiveOf(w) != null) return r;
        for (Lookup.Sense s : r.senses) if (MeaningSource.coarse(s.pos).equals("verb") && listed(java.util.Collections.singletonList(s), main)) return r;
        String verb = null;
        for (Lookup.Sense s : r.senses)
            if (verb == null && MeaningSource.coarse(s.pos).equals("verb") && !s.terms.isEmpty()) verb = s.terms.get(0);
        List<String> more = new ArrayList<>();
        if (verb == null && enDict != null) {
            Lookup.Result o = other(l);
            String t = o == null ? "" : Text.clean(o.text).toLowerCase(Locale.ROOT).replaceFirst("^to ", "");
            if (t.isEmpty() || t.contains(" ")) return r;
            List<String> v = verbs(enDict.own(EnglishVerbs.lemma(t), null));
            if (v.isEmpty()) return r;
            verb = v.get(0);
            more.addAll(v);
        }
        if (verb == null) return r;
        return verbFirst(l, r, main, verb, more);
    }

    /**
     * The same for an English verb in its dictionary form (sneeze → "niesen" · عطسه, the noun): the service's
     * Persian verb, else the German dictionary's Persian verb for the German verb; only when the German was given
     * as a verb and the English word has no Persian verb of its own in the dictionary that the answer is.
     */
    private Lookup.Result verbOfGerman(Lookup l, Lookup.Result r, String low, String main) {
        if (deDict == null || !low.equals(EnglishVerbs.lemma(low)) || EnglishVerbs.knownLemma(low) != null) return r;
        for (String w : faKey(main).split(" ")) if (PersianVerbs.infinitiveOf(w) != null) return r;
        for (Lookup.Sense s : r.senses) if (MeaningSource.coarse(s.pos).equals("verb") && listed(java.util.Collections.singletonList(s), main)) return r;
        Dict.Entry own = enDict.own(low, null);
        List<Lookup.Sense> ownFa = own == null ? null : own.targets.get(Lang.FA);
        if (ownFa != null && !ownFa.isEmpty() && !MeaningSource.coarse(ownFa.get(0).pos).equals("verb")) return r;   // a noun first (snow)
        String verb = null;
        List<String> more = new ArrayList<>(verbs(own));
        for (Lookup.Sense s : r.senses)
            if (verb == null && MeaningSource.coarse(s.pos).equals("verb") && !s.terms.isEmpty()) verb = s.terms.get(0);
        if (verb == null && !more.isEmpty()) verb = more.get(0);
        if (verb == null) {
            Lookup.Result o = other(l);
            String t = o == null ? "" : Text.clean(o.text);
            if (t.isEmpty() || t.contains(" ") || !Character.isLowerCase(t.charAt(0))) return r;
            List<String> v = verbs(deDict.exact(t));
            if (v.isEmpty()) return r;
            verb = v.get(0);
            more.addAll(v);
        }
        return verbFirst(l, r, main, verb, more);
    }

    /** The result with {@code verb} as the main word and a verb group first, the other groups and the noun after. */
    private Lookup.Result verbFirst(Lookup l, Lookup.Result r, String main, String verb, List<String> more) {
        List<String> terms = new ArrayList<>();
        terms.add(verb);
        for (String t : more) if (!listed(java.util.Collections.singletonList(new Lookup.Sense("verb", terms)), t) && terms.size() < Services.MAX_TERMS) terms.add(t);
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense(verbKind(other(l)), terms));
        boolean nounListed = false;
        for (Lookup.Sense s : r.senses) {
            nounListed |= listed(java.util.Collections.singletonList(s), main);
            if (!MeaningSource.coarse(s.pos).equals("verb") && senses.size() < Services.MAX_SENSES) senses.add(s);
        }
        if (!nounListed && senses.size() < Services.MAX_SENSES) senses.add(new Lookup.Sense("noun", java.util.Collections.singletonList(main)));
        return new Lookup.Result(r.lang, verb, senses);
    }

    /**
     * The English to ask the service for when a verb is shown in Persian with no verb at all, and neither
     * dictionary has one (zischen → "hiss" · هیس, hop → "hüpfen" · رازک, the plant): "to" and the English verb,
     * so that the service answers with the verb (to hiss → هیس کردن); else null. The answer goes to
     * {@link #withPersianVerb}.
     */
    String verbQuery(Lookup l) {
        if (l == null || l.source == Lang.FA) return null;
        String q = Text.clean(l.query);
        // an English phrasal verb (look forward to → مشتاقانه منتظر, no verb): asked as a verb too ("to look
        // forward to" → مشتاقانه منتظر بودن); its own list of verbs is the phrase's, of all its meanings, so it
        // is not taken instead
        // (a meaning asked as "to …" already, as the app asks a chosen meaning, is not asked again)
        boolean phrase = l.source == Lang.EN && q.contains(" ") && q.split(" ").length <= 4
                && !q.toLowerCase(Locale.ROOT).startsWith("to ");
        if (q.isEmpty() || q.contains(" ") && !phrase || !Character.isLowerCase(q.charAt(0))) return null;
        Lookup.Result fa = l.result(Lang.FA), o = other(l);
        if (fa == null || o == null || !actsAsVerb(o)) return null;
        String main = Text.clean(fa.text);
        if (main.isEmpty() || persianVerb(main)) return null;
        if (!phrase)
            for (Lookup.Sense s : fa.senses) if (MeaningSource.coarse(s.pos).equals("verb")) return null;  // the service listed verbs
        if (l.source == Lang.EN) {
            String v = q.toLowerCase(Locale.ROOT);
            return v.startsWith("to ") ? v : "to " + v;
        }
        // German: the English verb as the service gave it, else its first verb (verhungern → "starvation": starve)
        String t = Text.clean(o.text).toLowerCase(Locale.ROOT).replaceFirst("^to ", "");
        for (Lookup.Sense s : o.senses)
            if (MeaningSource.coarse(s.pos).equals("verb") && listedText(java.util.Collections.singletonList(s), t)) return "to " + t;
        for (Lookup.Sense s : o.senses)
            if (MeaningSource.coarse(s.pos).equals("verb") && !s.terms.isEmpty()) return "to " + Text.clean(s.terms.get(0)).toLowerCase(Locale.ROOT);
        return t.isEmpty() || o.senses.size() > 0 ? null : "to " + t;
    }

    /**
     * The English to ask the service for when a German noun is shown in Persian as a verb (Husten → "cough" ·
     * سرفه کردن, Schnupfen → "sniffles" · بو می کشد, "he sniffs"): the English noun, whose Persian is the noun;
     * else null. The answer goes to {@link #withPersianNoun}.
     */
    String nounQuery(Lookup l) {
        if (l == null || l.source != Lang.DE) return null;
        String q = Text.clean(l.query);
        if (q.length() < 2 || q.contains(" ") || !Character.isUpperCase(q.charAt(0))) return null;
        Lookup.Result fa = l.result(Lang.FA), o = other(l);
        if (fa == null || o == null || o.senses.isEmpty() || !MeaningSource.coarse(o.senses.get(0).pos).equals("noun")) return null;
        String main = Text.clean(fa.text), t = Text.clean(o.text).toLowerCase(Locale.ROOT);
        if (main.isEmpty() || !persianVerb(main) || t.isEmpty() || t.contains(" ") || t.startsWith("to ")) return null;
        for (Lookup.Sense s : fa.senses) if (MeaningSource.coarse(s.pos).equals("noun")) return null;  // the service listed nouns
        return t;
    }

    /**
     * A German noun typed in its singular answered in English with the plural (Arbeitnehmer → "employees"; the
     * same spelling is both): the singular the service lists too (employee), the plural after it.
     */
    private Lookup.Result singular(Lookup l, Lookup.Result r) {
        if (l.source != Lang.DE || r.lang != Lang.EN || nouns == null) return r;
        String q = Text.clean(l.query), main = Text.clean(r.text);
        if (q.length() < 3 || q.contains(" ") || !Character.isUpperCase(q.charAt(0)) || main.contains(" ")) return r;
        Nouns.Info n = nouns.exact(q);
        if (n == null || n.pluralOnly || !n.noun.equals(q)) return r;
        String one = englishSingular(main);
        if (one == null) return r;
        boolean listed = false;
        for (Lookup.Sense s : r.senses)
            if (MeaningSource.coarse(s.pos).equals("noun")) for (String t : s.terms) listed |= same(t, one);
        if (!listed) return r;
        List<String> terms = new ArrayList<>();
        terms.add(one);
        List<Lookup.Sense> senses = new ArrayList<>();
        boolean done = false;
        for (Lookup.Sense s : r.senses) {
            if (done || !MeaningSource.coarse(s.pos).equals("noun")) {
                senses.add(s);
                continue;
            }
            done = true;
            for (String t : s.terms) if (!same(t, one) && terms.size() < Services.MAX_TERMS) terms.add(t);
            if (!listed(java.util.Collections.singletonList(new Lookup.Sense(s.pos, terms)), main) && terms.size() < Services.MAX_TERMS) terms.add(main);
            senses.add(new Lookup.Sense(s.pos, terms));
        }
        return new Lookup.Result(r.lang, one, senses);
    }

    /**
     * The plural of a German noun (Tische, Hefte, Stifte) in Persian, from its singular's dictionary entry: the
     * service's Persian singular the entry gives, made plural (Stifte → خودکار‌ها, not خودکار); and a Persian word
     * the entry does not give while the English is the plural of one of its words (Tische → "tables", Persian
     * جداول, tables of data; Hefte → "notebooks", نوت بوک): the entry's first Persian noun in the plural
     * (میز‌ها, دفتر‌ها). A plural of one of the entry's words (قلم‌ها, اهداف, برادران) is kept.
     */
    private Lookup.Result dictPlural(Lookup l, Lookup.Result r) {
        if (l.source != Lang.DE || r.lang != Lang.FA || nouns == null || deDict == null || !l.sense.isEmpty()) return r;
        String q = Text.clean(l.query), main = Text.clean(r.text);
        if (q.length() < 3 || q.contains(" ") || !Character.isUpperCase(q.charAt(0)) || main.isEmpty() || !Text.hasPersian(main)) return r;
        Nouns.Info n = nouns.exact(q);
        if (n == null || n.pluralOnly || n.noun.equals(q) || !n.plurals.contains(q)) return r;
        Dict.Entry e = deDict.exact(n.noun);
        List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA), en = e == null ? null : e.targets.get(Lang.EN);
        if (fa == null || fa.isEmpty() || en == null) return r;
        List<String> mine = new ArrayList<>();
        for (Lookup.Sense x : fa) if (kind(x).startsWith("noun")) for (String t : x.terms) mine.add(Text.clean(t));
        if (mine.isEmpty() || mine.get(0).contains(" ")) return r;
        String plural;
        if (listedWord(mine, main)) {
            // the singular the entry gives, in the plural; not a word that is a plural already (اطلاعات, مقررات;
            // شرایط, given with its singular شرط)
            List<String> others = new ArrayList<>();
            for (String t : mine) if (!same(t, main)) others.add(t);
            if (pluralWord(main) || pluralOfListed(main, others)) return r;
            plural = main;
        } else {
            if (pluralOfListed(main, mine)) return r;                       // a plural of the entry's word: as it is
            // the English must be the plural of the entry's first word (tables: Tisch's table), whose Persian is
            // the entry's first too (not Rufe → "shouts", the third of reputation, call, shout)
            Lookup.Result o = l.result(Lang.EN);
            String one = o == null ? null : englishSingular(Text.clean(o.text));
            String firstEn = null;
            for (Lookup.Sense x : en) if (firstEn == null && kind(x).startsWith("noun") && !x.terms.isEmpty()) firstEn = Text.clean(x.terms.get(0));
            if (one == null || firstEn == null || !one.equalsIgnoreCase(firstEn)) return r;
            plural = mine.get(0);
        }
        String now = plural + "\u200cها";
        List<String> terms = new ArrayList<>();
        terms.add(now);
        List<Lookup.Sense> senses = new ArrayList<>();
        boolean done = false;
        for (Lookup.Sense x : r.senses) {
            if (done || !kind(x).startsWith("noun")) {
                senses.add(x);
                continue;
            }
            done = true;
            for (String t : x.terms) if (!same(t, now) && terms.size() < Services.MAX_TERMS) terms.add(t);
            senses.add(new Lookup.Sense(x.pos, terms));
        }
        if (!done) senses.add(0, new Lookup.Sense("noun", terms));
        return new Lookup.Result(Lang.FA, now, senses);
    }

    /**
     * A Persian word that is a plural as it is: with ها, or an Arabic plural in ات of a word the list knows
     * (اطلاعات of اطلاع, مقررات of مقرر, تبلیغات of تبلیغ; without the list, every word in ات).
     */
    static boolean pluralWord(String fa) {
        String m = faKey(fa);
        if (m.endsWith("ها") || m.endsWith("های")) return true;
        if (m.length() < 5 || !m.endsWith("ات") || m.contains(" ")) return false;
        Words w = persianWords;
        String stem = m.substring(0, m.length() - 2);
        return w == null || w.known(stem) || w.known(stem + "ه") || w.known(stem + "ت");
    }

    /**
     * The Persian is a plural of one of these words, in any of its forms: with ها (قلم‌ها, رویاها for رؤیا), with
     * ان or ات (برادران, کلمات), or an Arabic plural (اهداف of هدف, دفاتر of دفتر, حقایق of حقیقت): the word's
     * consonants are found in it in their order, with at most two more.
     */
    static boolean pluralOfListed(String fa, List<String> words) {
        String m = faKey(fa).replaceFirst(" ?(ها|های)$", "").trim();
        if (m.isEmpty()) return false;
        String rm = consonants(m, false);
        for (String w : words) {
            String t = faKey(w);
            if (t.isEmpty()) continue;
            if (t.replace("ء", "").replace('ؤ', 'و').equals(m.replace("ء", "").replace('ؤ', 'و'))) return true;
            // with and without a final ت (حقیقت: حقایق; وقت: اوقات)
            for (String rt : new String[]{consonants(t, true), consonants(t, false)})
                if (rt.length() >= 2 && rm.length() <= rt.length() + 2 && inOrder(rt, rm)) return true;
        }
        return false;
    }

    /** The letters of a Persian word that are not long vowels (ا و ی), nor a final ه; a singular's final ت too (حقیقت). */
    private static String consonants(String fa, boolean singular) {
        StringBuilder b = new StringBuilder();
        for (String w : fa.split(" ")) {
            if (w.length() > 2 && (w.endsWith("ه") || w.endsWith("ة") || singular && w.endsWith("ت"))) w = w.substring(0, w.length() - 1);
            for (char c : w.toCharArray()) if ("اآأإوؤیيىئء".indexOf(c) < 0) b.append(c);
        }
        return b.toString();
    }

    /** Every letter of a in b, in the same order. */
    private static boolean inOrder(String a, String b) {
        int i = 0;
        for (int j = 0; j < b.length() && i < a.length(); j++) if (b.charAt(j) == a.charAt(i)) i++;
        return i == a.length();
    }

    private static boolean listedWord(List<String> words, String w) {
        for (String x : words) if (same(x, w)) return true;
        return false;
    }

    /** The singular of a plain English plural (employees → employee, boxes → box, cities → city), or null. */
    static String englishSingular(String w) {
        String t = Text.clean(w);
        if (t.length() < 4 || !t.equals(t.toLowerCase(Locale.ROOT)) || !t.endsWith("s") || t.endsWith("ss") || t.endsWith("us")
                || t.endsWith("is")) return null;
        if (t.endsWith("ies")) return t.substring(0, t.length() - 3) + "y";
        if (t.matches(".*(ch|sh|x|z)es")) return t.substring(0, t.length() - 2);
        return t.substring(0, t.length() - 1);
    }

    /**
     * The English to ask for when a German noun in its singular is shown in Persian in the plural (Arbeitnehmer →
     * employee · کارمندان): the English singular, else null. The answer goes to {@link #withPersianSingular}.
     */
    String singularQuery(Lookup l) {
        if (l == null || l.source != Lang.DE || nouns == null) return null;
        String q = Text.clean(l.query);
        if (q.length() < 3 || q.contains(" ") || !Character.isUpperCase(q.charAt(0))) return null;
        Nouns.Info n = nouns.exact(q);
        if (n == null || n.pluralOnly || !n.noun.equals(q)) return null;
        Lookup.Result fa = l.result(Lang.FA), o = other(l);
        if (fa == null || o == null) return null;
        String main = Text.clean(fa.text), t = Text.clean(o.text);
        if (!persianPlural(main) || t.isEmpty() || t.contains(" ") || englishSingular(t) != null) return null;
        return t.toLowerCase(Locale.ROOT);
    }

    /** Ends in the Persian plural ها or ان after a word of its own (کارمندان, کتاب ها). */
    private static boolean persianPlural(String fa) {
        String t = Text.clean(fa).replace('\u200c', ' ');
        if (t.isEmpty() || t.contains(" ") && !t.endsWith(" ها") && !t.endsWith(" های")) return false;
        return t.endsWith(" ها") || t.length() >= 5 && (t.endsWith("ها") || t.endsWith("ان"));
    }

    /** The answer's Persian first when it is the plural's own singular (کارمند for کارمندان), the plural after it. */
    Lookup withPersianSingular(Lookup l, Lookup.Result answer) {
        Lookup.Result fa = l.result(Lang.FA);
        if (answer == null || fa == null) return l;
        String one = Text.clean(answer.text), main = Text.clean(fa.text).replace('\u200c', ' ');
        if (one.isEmpty() || !Text.hasPersian(one) || one.length() >= main.length() || !main.startsWith(one)) return l;
        String rest = main.substring(one.length()).trim();
        if (!rest.equals("ها") && !rest.equals("ان") && !rest.equals("های")) return l;
        List<String> terms = new ArrayList<>();
        terms.add(one);
        for (Lookup.Sense s : answer.senses)
            if (MeaningSource.coarse(s.pos).equals("noun"))
                for (String x : s.terms) if (!same(x, one) && terms.size() < Services.MAX_TERMS) terms.add(Text.clean(x));
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense("noun", terms));
        for (Lookup.Sense s : fa.senses) if (senses.size() < Services.MAX_SENSES) senses.add(s);
        Lookup.Result r = new Lookup.Result(fa.lang, one, senses);
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x == fa ? r : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense);
    }

    /**
     * The English to ask for when the Persian is given in Latin letters (Lebenslauf → "CV" · CV): the English
     * written out as the service lists it (curriculum vitae), else null; the answer goes to {@link #withPersianWord}.
     */
    String latinQuery(Lookup l) {
        if (l == null || l.source == Lang.FA) return null;
        Lookup.Result fa = l.result(Lang.FA), en = l.source == Lang.EN ? null : l.result(Lang.EN);
        if (fa == null || Text.hasPersian(fa.text) || !Text.clean(fa.text).matches(".*[A-Za-z].*")) return null;
        for (Lookup.Sense s : fa.senses) for (String t : s.terms) if (Text.hasPersian(t)) return null;   // the list has one
        String q = l.source == Lang.EN ? Text.clean(l.query) : en == null ? "" : Text.clean(en.text);
        if (en != null) for (Lookup.Sense s : en.senses)
            for (String t : s.terms) if (!same(t, q) && !same(t, fa.text) && Text.clean(t).length() > q.length()) return Text.clean(t).toLowerCase(Locale.ROOT);
        return null;
    }

    /** The answer's Persian first when it is written in Persian letters, the Latin shown before after it. */
    Lookup withPersianWord(Lookup l, Lookup.Result answer) {
        Lookup.Result fa = l.result(Lang.FA);
        if (answer == null || fa == null) return l;
        String w = Text.clean(answer.text);
        if (w.isEmpty() || !Text.hasPersian(w) || w.matches(".*[A-Za-z].*")) return l;
        List<String> terms = new ArrayList<>();
        terms.add(w);
        String kind = "noun";
        for (Lookup.Sense s : answer.senses) {
            for (String x : s.terms) if (!same(x, w) && Text.hasPersian(x) && terms.size() < Services.MAX_TERMS) terms.add(Text.clean(x));
            if (s == answer.senses.get(0) && s.pos != null) kind = s.pos;
        }
        if (terms.size() < Services.MAX_TERMS) terms.add(Text.clean(fa.text));
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense(kind, terms));
        Lookup.Result r = new Lookup.Result(fa.lang, w, senses);
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x == fa ? r : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense);
    }

    private static boolean hasKind(List<Lookup.Sense> senses, String kind) {
        if (senses != null) for (Lookup.Sense s : senses) if (MeaningSource.coarse(s.pos).equals(kind) && !s.terms.isEmpty()) return true;
        return false;
    }

    /** The lookup with one result replaced. */
    private static Lookup with(Lookup l, Lookup.Result old, Lookup.Result now) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x == old ? now : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense);
    }

    /**
     * A German verb answered in English with only the object of its verb phrase (fernsehen → "TV", listed as the
     * verb "watch TV") and in Persian with that object's word (تلویزیون): the phrase in English, and in Persian
     * the object with the English verb's Persian verb (تلویزیون نگاه کردن).
     */
    private Lookup objectVerb(Lookup l) {
        if (l.source != Lang.DE || enDict == null) return l;
        String q = Text.clean(l.query);
        if (q.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0))) return l;
        Lookup.Result en = l.result(Lang.EN), fa = l.result(Lang.FA);
        if (en == null || fa == null) return l;
        String m = Text.clean(en.text), f = Text.clean(fa.text);
        if (m.isEmpty() || m.contains(" ") || f.isEmpty() || !Text.hasPersian(f) || persianVerb(f)) return l;
        for (Lookup.Sense s : en.senses) if (!MeaningSource.coarse(s.pos).equals("verb") && listedText(java.util.Collections.singletonList(s), m)) return l;
        for (Lookup.Sense s : en.senses) {
            if (!MeaningSource.coarse(s.pos).equals("verb")) continue;
            for (String t : s.terms) {
                String[] w = Text.clean(t).split(" ");
                if (w.length < 2 || w.length > 3 || !w[w.length - 1].equalsIgnoreCase(m)) continue;
                if (w.length == 3 && !w[1].equalsIgnoreCase("the") && !w[1].equalsIgnoreCase("a")) continue;
                Dict.Entry e = enDict.own(w[0].toLowerCase(Locale.ROOT), null);
                List<String> v = verbs(e);
                if (v.isEmpty()) return l;
                String verb = Text.clean(v.get(0));
                String phrase = f + " " + verb;
                List<String> terms = new ArrayList<>();
                terms.add(phrase);
                List<Lookup.Sense> senses = new ArrayList<>();
                senses.add(new Lookup.Sense("verb", terms));
                senses.addAll(fa.senses);
                Lookup x = with(l, fa, new Lookup.Result(fa.lang, phrase, senses));
                return with(x, x.result(Lang.EN), new Lookup.Result(en.lang, Text.clean(t), en.senses));
            }
        }
        return l;
    }

    /** The English words the built-in dictionary gives each word of a German phrase (Schwein haben: pig, swine, have…). */
    private java.util.Set<String> literalEnglish(String q) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String w : Text.clean(q).split(" ")) {
            for (String v : new String[]{w, w.toLowerCase(Locale.GERMAN), Compounds.capital(w)}) {
                Dict.Entry e = deDict.exact(v);
                List<Lookup.Sense> en = e == null ? null : e.targets.get(Lang.EN);
                if (en != null) for (Lookup.Sense s : en) for (String t : s.terms) for (String x : Text.clean(t).toLowerCase(Locale.ROOT).split(" ")) out.add(x);
            }
        }
        return out;
    }

    /** The Persian words the built-in dictionary gives each noun of a German phrase (Schwein: خوک). */
    private List<String> literalPersian(String q) {
        List<String> out = new ArrayList<>();
        for (String w : Text.clean(q).split(" ")) {
            if (!Character.isUpperCase(w.charAt(0))) continue;
            Dict.Entry e = deDict.exact(w);
            List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
            if (fa != null) for (Lookup.Sense s : fa) if (MeaningSource.coarse(s.pos).equals("noun")) for (String t : s.terms) out.add(Text.clean(t));
        }
        return out;
    }

    /** Each word of the English is one the dictionary gives a word of the German phrase ("have pig"). */
    private static boolean wordForWord(String en, java.util.Set<String> literal) {
        String[] w = Text.clean(en).toLowerCase(Locale.ROOT).replaceFirst("^to ", "").split(" ");
        int n = 0;
        for (String x : w) {
            if (x.equals("a") || x.equals("the") || x.equals("an")) continue;
            if (!literal.contains(x)) return false;
            n++;
        }
        return n >= 2;
    }

    /**
     * A German idiom answered in English word for word (Schwein haben → "have pig"): the meaning the service lists
     * that is not word for word (luck out). The Persian follows in {@link #idiomQuery}.
     */
    private Lookup idiom(Lookup l) {
        if (l.source != Lang.DE || deDict == null) return l;
        String q = Text.clean(l.query);
        int n = q.split(" ").length;
        if (n < 2 || n > 4) return l;
        Lookup.Result en = l.result(Lang.EN);
        if (en == null) return l;
        if (literalPersian(q).isEmpty()) return l;                 // a phrase with a noun (not warten auf)
        java.util.Set<String> lit = literalEnglish(q);
        if (!wordForWord(en.text, lit)) return l;
        String meaning = null;
        for (Lookup.Sense s : en.senses)
            for (String t : s.terms) {
                if (wordForWord(t, lit) || sameText(t, en.text)) return l;     // the service gives it word for word too (Kein Problem)
                if (meaning == null && !Text.clean(t).isEmpty()) meaning = Text.clean(t);
            }
        return meaning == null ? l : with(l, en, new Lookup.Result(en.lang, meaning, en.senses));
    }

    /**
     * The English to ask for when a German idiom is shown in Persian word for word (Schwein haben → خوک داشته
     * باشید) and in English by its meaning: that meaning ("to luck out"), else null; see {@link #withPersianIdiom}.
     */
    String idiomQuery(Lookup l) {
        if (l == null || l.source != Lang.DE || deDict == null) return null;
        String q = Text.clean(l.query);
        int n = q.split(" ").length;
        if (n < 2 || n > 4) return null;
        Lookup.Result en = l.result(Lang.EN), fa = l.result(Lang.FA);
        if (en == null || fa == null || wordForWord(en.text, literalEnglish(q))) return null;
        if (!literalIn(fa.text, literalPersian(q))) return null;
        String t = Text.clean(en.text).toLowerCase(Locale.ROOT);
        return actsAsVerb(en) && !t.startsWith("to ") ? "to " + t : t;
    }

    private static boolean literalIn(String fa, List<String> words) {
        String k = " " + faKey(fa) + " ";
        for (String w : words) if (!w.isEmpty() && k.contains(" " + faKey(w) + " ")) return true;
        return false;
    }

    /** The answer for {@link #idiomQuery} in Persian first when it is not word for word too; the literal after it. */
    Lookup withPersianIdiom(Lookup l, Lookup.Result answer) {
        Lookup.Result fa = l.result(Lang.FA);
        if (answer == null || fa == null) return l;
        String w = withoutTo(answer.text);
        if (w.isEmpty() || !Text.hasPersian(w) || literalIn(w, literalPersian(l.query))) return l;
        String inf = persianInfinitive(w);
        if (inf != null && !PersianVerbs.isVerbInfinitive(w)) w = inf;
        List<String> terms = new ArrayList<>();
        terms.add(w);
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense(persianVerb(w) ? "verb" : "phrase", terms));
        senses.addAll(fa.senses);
        return with(l, fa, new Lookup.Result(fa.lang, w, senses));
    }

    /**
     * The German to ask for when an English participle or comparative the German gives as an adjective (relieved →
     * erleichtert; upsetting → verstörend; hotter → heißer) is shown in Persian as a verb (تخفیف دادن; واژگون کردن;
     * بالکنت گفتن, "to stutter"): the German adjective, whose Persian is an adjective; else null.
     */
    String adjectiveQuery(Lookup l) {
        if (l == null || l.source != Lang.EN) return null;
        String q = Text.clean(l.query).toLowerCase(Locale.ROOT);
        // a participle (relieved, upsetting, deranged) or a comparative (hotter → heißer, shown as بالکنت گفتن)
        boolean participle = (q.endsWith("ed") || q.endsWith("en") || q.endsWith("ing")) && !q.equals(EnglishVerbs.lemma(q));
        if (q.isEmpty() || q.contains(" ") || !participle && !q.endsWith("er")) return null;
        Lookup.Result fa = l.result(Lang.FA), de = other(l);
        if (fa == null || de == null || !"adjective".equals(givenKind(de))) return null;
        if (!persianVerb(Text.clean(fa.text))) return null;
        String t = Text.clean(de.text);
        return t.isEmpty() || t.contains(" ") ? null : t;
    }

    /**
     * The German to ask for when an English word the German gives as a noun (doings → Taten; usefulness →
     * Nützlichkeit; browns → Brauntöne) is shown in Persian as a verb (انجام می دهد; مفید بودن; قهوه ای
     * کردن): the German noun, whose Persian is a noun; else null.
     */
    String englishNounQuery(Lookup l) {
        if (l == null || l.source != Lang.EN) return null;
        String q = Text.clean(l.query).toLowerCase(Locale.ROOT);
        if (q.length() < 4 || q.contains(" ")) return null;
        Lookup.Result fa = l.result(Lang.FA), de = other(l);
        if (fa == null || de == null || !persianVerb(Text.clean(fa.text))) return null;
        String t = Text.clean(de.text);
        if (t.isEmpty() || t.contains(" ") || !Character.isUpperCase(t.charAt(0)) || !"noun".equals(givenKind(de))) return null;
        return t;
    }

    /** The Persian noun of the answer for {@link #englishNounQuery} first, the verb after it; unchanged when it is a verb too. */
    Lookup withPersianNounOfGerman(Lookup l, Lookup.Result answer) {
        Lookup.Result fa = l.result(Lang.FA);
        if (answer == null || fa == null) return l;
        String w = Text.clean(answer.text);
        if (w.isEmpty() || !Text.hasPersian(w) || persianVerb(w) || w.matches(".*[A-Za-z].*") || same(w, fa.text)) {
            // the German noun answered with a verb too (Treffer → ضربه بزنید): the first word of the service's own
            // Persian noun group for the English word (hits → اصابت; fights → جنگ)
            for (Lookup.Sense s : fa.senses)
                if (MeaningSource.coarse(s.pos).equals("noun") && !s.terms.isEmpty() && !persianVerb(s.terms.get(0)))
                    return with(l, fa, first(fa, Text.clean(s.terms.get(0))));
            return l;
        }
        List<String> terms = new ArrayList<>();
        terms.add(w);
        for (Lookup.Sense s : answer.senses)
            if (MeaningSource.coarse(s.pos).equals("noun")) for (String x : s.terms) if (!same(x, w) && terms.size() < Services.MAX_TERMS) terms.add(Text.clean(x));
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense("noun", terms));
        senses.addAll(fa.senses);
        return with(l, fa, new Lookup.Result(fa.lang, w, senses));
    }

    /** The Persian adjective of the answer for {@link #adjectiveQuery} first, the verb after it. */
    Lookup withPersianAdjective(Lookup l, Lookup.Result answer) {
        Lookup.Result fa = l.result(Lang.FA);
        if (answer == null || fa == null) return l;
        String w = withoutCopula(Text.clean(answer.text));
        if (w.isEmpty() || !Text.hasPersian(w) || plainVerb(w) || persianInfinitive(w) != null && w.contains(" ")) {
            w = "";
            for (Lookup.Sense s : answer.senses)     // the answer a verb (راحت شد): its own first adjective
                if (w.isEmpty() && MeaningSource.coarse(s.pos).equals("adjective") && !s.terms.isEmpty()) w = Text.clean(s.terms.get(0));
            // none either (resigned → resigniert · استعفا داد): the participle of the English verb's Persian
            // compound (مستعفی شدن → مستعفی شده; admiring · تحسین کردن → تحسین کننده)
            if (w.isEmpty()) w = persianParticiple(Text.clean(l.query).toLowerCase(Locale.ROOT), Text.clean(fa.text));
            if (w == null || w.isEmpty()) return l;
        }
        List<String> terms = new ArrayList<>();
        terms.add(w);
        for (Lookup.Sense s : answer.senses)
            if (MeaningSource.coarse(s.pos).equals("adjective"))
                for (String x : s.terms) if (!same(x, w) && terms.size() < Services.MAX_TERMS) terms.add(Text.clean(x));
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense("adjective", terms));
        senses.addAll(fa.senses);
        return with(l, fa, new Lookup.Result(fa.lang, w, senses));
    }

    /**
     * The participle of a Persian compound verb for an English -ed or -ing form: X کردن or X شدن → X شده for -ed,
     * X کردن → X کننده for -ing; null for any other.
     */
    static String persianParticiple(String english, String inf) {
        List<String> w = words(inf);
        if (w.size() < 2) return null;
        String last = w.get(w.size() - 1), head = String.join(" ", w.subList(0, w.size() - 1));
        if (persianVerb(head)) return null;
        if (english.endsWith("ed") && (last.equals("کردن") || last.equals("شدن"))) return head + " شده";
        if (english.endsWith("ing") && last.equals("کردن")) return head + " کننده";
        return null;
    }

    /** An adjective with "is" or "became" after it (علاقه مند است, راحت شد): the adjective; else the text itself. */
    static String withoutCopula(String fa) {
        String t = Text.clean(fa);
        for (String c : new String[]{" است", " هست", " شد", " شده", " شده است"}) {
            if (!t.endsWith(c)) continue;
            String a = t.substring(0, t.length() - c.length()).trim();
            if (!a.isEmpty() && !plainVerb(a) && persianInfinitive(a) == null) return a;
        }
        return t;
    }

    /**
     * A word answered in Persian with an adjective and "is" (interested → علاقه مند است), the other language an
     * adjective (interessiert): the adjective alone.
     */
    private Lookup.Result adjectiveCopula(Lookup l, Lookup.Result r) {
        Lookup.Result o = other(l);
        String main = Text.clean(r.text);
        if (o == null || main.isEmpty() || !"adjective".equals(kindOf(o, false))) return r;
        String a = withoutCopula(main);
        if (a.equals(main)) return r;
        List<String> terms = new ArrayList<>();
        terms.add(a);
        List<Lookup.Sense> senses = new ArrayList<>();
        boolean done = false;
        for (Lookup.Sense s : r.senses) {
            if (!done && MeaningSource.coarse(s.pos).equals("adjective")) {
                done = true;
                for (String t : s.terms) if (!same(t, a) && terms.size() < Services.MAX_TERMS) terms.add(t);
                senses.add(new Lookup.Sense(s.pos, terms));
            } else senses.add(s);
        }
        if (!done) senses.add(0, new Lookup.Sense("adjective", terms));
        return new Lookup.Result(r.lang, a, senses);
    }

    /**
     * The service's Persian put right by the dictionary, in two narrow cases: the answer alone in a group of its
     * own while a later group of the same kind holds the dictionary's word (excited → ناراحت, "upset", alone, and
     * هیجان زده in the next group), and a slip of one letter from a dictionary word the service lists too
     * (deny → انکار کندن for انکار کردن).
     */
    private Lookup.Result echoOrSlip(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query), main = Text.clean(r.text);
        if (q.isEmpty() || main.isEmpty() || r.senses.size() < 1) return r;
        Dict d = l.source == Lang.EN ? enDict : l.source == Lang.DE ? deDict : null;
        Dict.Entry e = d == null ? null : d.own(q, null);
        List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
        if (fa == null || fa.isEmpty() || listed(fa, main)) return r;
        // a slip of one letter
        for (Lookup.Sense s : fa)
            for (String t : s.terms)
                if (oneLetter(faKey(t), faKey(main)) && listed(r.senses, t)) return first(r, Text.clean(t));
        // the answer alone in its group
        Lookup.Sense own = null;
        for (Lookup.Sense s : r.senses) if (own == null && listed(java.util.Collections.singletonList(s), main)) own = s;
        if (own == null || own.terms.size() != 1) return r;
        String kind = MeaningSource.coarse(own.pos);
        for (Lookup.Sense s : r.senses) {
            if (s == own || !MeaningSource.coarse(s.pos).equals(kind)) continue;
            for (Lookup.Sense ds : fa)
                if (MeaningSource.coarse(ds.pos).equals(kind))
                    for (String t : ds.terms) if (listed(java.util.Collections.singletonList(s), t)) return first(r, Text.clean(t));
        }
        return r;
    }

    /** The result with this term first (in its group, and as the main text). */
    /**
     * A verb typed in its dictionary form (konzentrieren, hire) answered in Persian with an order or a person's
     * form (تمرکز کنید, "concentrate!") while the service lists the infinitive too (تمرکز کردن): the infinitive.
     */
    private Lookup.Result listedInfinitive(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query), main = Text.clean(r.text);
        if (q.isEmpty() || q.contains(" ") || main.isEmpty() || !Character.isLowerCase(q.charAt(0))) return r;
        if (PersianVerbs.isVerbInfinitive(main) || PersianVerbs.isInfinitive(main)) return r;
        boolean base = l.source == Lang.DE ? q.endsWith("n") && q.equalsIgnoreCase(Text.clean(l.baseForm == null ? "" : l.baseForm))
                : l.source == Lang.EN && q.equals(EnglishVerbs.lemma(q));
        if (!base) return r;
        String inf = persianInfinitive(main);
        if (inf == null || same(inf, main) || !listed(r.senses, inf)) return r;
        return first(r, inf);
    }

    /**
     * The service's slip of کندن ("to dig") for کردن in a compound verb (solve → حل کندن, deny → انکار کندن)
     * when it lists the کردن form too (حل کردن): that form, and the slip dropped from the list.
     */
    static Lookup.Result dugSlip(Lookup.Result r) {
        String main = Text.clean(r.text);
        if (!main.endsWith(" کندن") || main.indexOf(' ') != main.lastIndexOf(' ')) return r;
        String alt = main.substring(0, main.length() - "کندن".length()) + "کردن";
        if (!listed(r.senses, alt)) return r;
        Lookup.Result f = first(r, alt);
        List<Lookup.Sense> senses = new ArrayList<>();
        for (Lookup.Sense s : f.senses) {
            List<String> ts = new ArrayList<>();
            for (String t : s.terms) if (!same(t, main)) ts.add(t);
            if (!ts.isEmpty()) senses.add(new Lookup.Sense(s.pos, ts));
        }
        return new Lookup.Result(r.lang, alt, senses);
    }

    private static Lookup.Result first(Lookup.Result r, String t) {
        List<Lookup.Sense> senses = new ArrayList<>();
        Lookup.Sense hit = null;
        for (Lookup.Sense s : r.senses) if (hit == null && listed(java.util.Collections.singletonList(s), t)) hit = s;
        if (hit != null) {
            List<String> terms = new ArrayList<>();
            terms.add(t);
            for (String x : hit.terms) if (!same(x, t)) terms.add(x);
            senses.add(new Lookup.Sense(hit.pos, terms));
        }
        for (Lookup.Sense s : r.senses) if (s != hit) senses.add(s);
        return new Lookup.Result(r.lang, t, senses);
    }

    /** The same but for one letter put in place of another. */
    private static boolean oneLetter(String a, String b) {
        if (a.length() != b.length() || a.length() < 4 || a.equals(b)) return false;
        int n = 0;
        for (int i = 0; i < a.length(); i++) if (a.charAt(i) != b.charAt(i)) n++;
        return n == 1;
    }

    /**
     * The German to ask for when a German noun has one Persian word and no word list (Gleis → "track" · آهنگ, a
     * song's track; Lineal → "ruler" · حاکم, the king): the service went through the English word and took
     * another of its meanings. The noun with its article (das Gleis) names the thing; else null. The answer goes
     * to {@link #withPersianArticle}.
     */
    String articleQuery(Lookup l) {
        if (l == null || l.source != Lang.DE || nouns == null) return null;
        String q = Text.clean(l.query);
        if (q.length() < 3 || q.contains(" ") || !Character.isUpperCase(q.charAt(0))) return null;
        Nouns.Info n = nouns.exact(q);
        if (n == null || n.pluralOnly || !n.noun.equals(q) || n.genders.size() != 1) return null;
        Lookup.Result fa = l.result(Lang.FA), en = l.result(Lang.EN);
        if (fa == null || en == null || !fa.senses.isEmpty()) return null;
        String main = Text.clean(fa.text);
        if (main.isEmpty() || !Text.hasPersian(main) || persianVerb(main)) return null;
        // only when the English word stands for other German nouns too (track: Spur; ruler: Herrscher), so it has
        // other meanings, and the Persian is not the first word of one of the word's kinds in the dictionary
        // (vinegar: Essig alone, not asked; can: قوطی leads the noun, not asked; ruler: خط‌کش leads, so حاکم, listed
        // after it, is asked about)
        Dict.Entry e = enDict == null ? null : enDict.own(Text.clean(en.text).toLowerCase(Locale.ROOT), null);
        List<Lookup.Sense> efa = e == null ? null : e.targets.get(Lang.FA), ede = e == null ? null : e.targets.get(Lang.DE);
        if (ede == null || leads(efa, main)) return null;
        boolean others = false;
        for (Lookup.Sense x : ede)
            if (MeaningSource.coarse(x.pos).equals("noun")) for (String t : x.terms) others |= !same(t, q) && Character.isUpperCase(t.charAt(0));
        if (!others) return null;
        return Nouns.article(n.genders.get(0)) + " " + q;
    }

    /**
     * When asking with the article did not help (the service goes through English again: das Lineal → the ruler →
     * حاکم, the king). Google's dictionary of the English word into German ({@code enDe}: Herrscher, Lineal,
     * Maßstab …) and into Persian ({@code enFa}: خط کش, حکمران, فرمانروا …) list for each word the English words it
     * translates back to. A German noun that goes back to the English word alone (Lineal: ruler) has no meaning of
     * its own there; the Persian of the other German nouns shares their other English words (فرمانروا: sovereign,
     * like Herrscher). The most common Persian noun that shares none, well ahead of the next (خط کش 0.20, حکمران
     * 0.02), is the word's; else the lookup as it was.
     */
    Lookup withPersianSense(Lookup l, Services.Answer enFa, Services.Answer enDe) {
        Lookup.Result fa = l.result(Lang.FA), en = l.result(Lang.EN);
        if (fa == null || en == null || enFa == null || enDe == null) return l;
        String q = Text.clean(l.query), english = Text.clean(en.text).toLowerCase(Locale.ROOT);
        Services.Entry own = null;
        java.util.Set<String> others = new java.util.HashSet<>();
        for (Services.Entry e : enDe.entries) {
            if (!MeaningSource.coarse(e.pos).equals("noun")) continue;
            boolean me = Text.clean(e.word).equalsIgnoreCase(q);
            if (me) own = e;
            for (String b : e.back) {
                String x = Text.clean(b).toLowerCase(Locale.ROOT);
                if (!x.equals(english) && !me) others.add(x);
            }
        }
        if (own == null || others.isEmpty()) return l;
        for (String b : own.back) if (!Text.clean(b).equalsIgnoreCase(english)) return l;
        Services.Entry best = null;
        double next = 0;
        for (Services.Entry e : enFa.entries) {
            if (!MeaningSource.coarse(e.pos).equals("noun") || !e.back.isEmpty() && !hasEnglish(e.back, english)) continue;
            String w = Text.clean(e.word);
            if (w.isEmpty() || !Text.hasPersian(w) || plainVerb(w)) continue;
            boolean shared = false;
            for (String b : e.back) shared |= others.contains(Text.clean(b).toLowerCase(Locale.ROOT));
            if (shared) continue;
            if (best == null || e.score > best.score) {
                if (best != null) next = Math.max(next, best.score);
                best = e;
            } else next = Math.max(next, e.score);
        }
        if (best == null || best.score <= 0 || best.score < 3 * next || same(best.word, fa.text)) return l;
        String w = Text.clean(best.word);
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense("noun", new ArrayList<>(java.util.Collections.singletonList(w))));
        return with(l, fa, new Lookup.Result(fa.lang, w, senses));
    }

    private static boolean hasEnglish(List<String> back, String english) {
        for (String b : back) if (Text.clean(b).equalsIgnoreCase(english)) return true;
        return false;
    }

    /**
     * A German adjective with its ending typed without umlauts that the service took for its umlaut twin (toten →
     * töten · to kill; junger → jünger · younger; schwarzen → schwärzen · to blacken): the adjective (tot,
     * jung, schwarz), to ask again into English and Persian; null otherwise. The answers go to
     * {@link #withAdjectiveBase}.
     */
    String umlautAdjectiveQuery(Lookup l) {
        if (l == null || l.source != Lang.DE || deDict == null) return null;
        String q = Text.clean(l.query), b = Text.clean(l.baseForm);
        if (!q.matches("[a-zäöüß]{4,}")) return null;
        // taken for its umlaut twin (toten → töten), or answered in Persian with a verb (offene → باز کردن, "to
        // open"; doppelte → دو برابر کردن, "to double") while the dictionary has the adjective (offen, doppelt)
        boolean twin = q.matches("[a-z]+") && !b.isEmpty() && !b.equals(q) && Words.fold(Lang.DE, b).equals(q);
        Lookup.Result fa = l.result(Lang.FA);
        boolean verb = fa != null && persianVerb(Text.clean(fa.text));
        if (!twin && !verb) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(.+?)(e|en|em|er|es)").matcher(q);
        if (!m.matches()) return null;
        // the longest stem the dictionary has as a word of its own (dumm-er, not dumme-r)
        for (String stem : new String[]{q.substring(0, q.length() - 1), m.group(1)}) {
            if (stem.length() < 3 || stem.equals(q)) continue;
            Dict.Entry e = deDict.find(stem);
            if (e == null || !e.word.equals(stem)) continue;
            if (twin) return stem;
            // only an adjective of the dictionary, and not a verb form typed (offene is no form of a verb "offenen")
            List<Lookup.Sense> fs = e.targets.get(Lang.FA);
            if (fs == null || fs.isEmpty() || !MeaningSource.coarse(fs.get(0).pos).equals("adjective") || GermanVerbs.isKnownForm(q)) continue;
            return stem;
        }
        return null;
    }

    /** The lookup with the answers for {@link #umlautAdjectiveQuery} (into English and Persian) and its dictionary form. */
    Lookup withAdjectiveBase(Lookup l, String base, Lookup.Result en, Lookup.Result fa) {
        if (en == null || fa == null || Text.clean(en.text).isEmpty() || Text.clean(fa.text).isEmpty()) return l;
        // the adjective answered with a verb too (sauber → تمیز کردن): the dictionary's Persian adjective (تمیز)
        String ft = Text.clean(fa.text);
        if (PersianVerbs.isVerbInfinitive(ft) || PersianVerbs.isInfinitive(ft) || plainVerb(ft)) {
            String adj = null;
            Dict.Entry e = deDict == null ? null : deDict.exact(base);
            List<Lookup.Sense> fs = e == null ? null : e.targets.get(Lang.FA);
            if (fs != null) for (Lookup.Sense s : fs)
                if (adj == null && kind(s).startsWith("adjective")) for (String t : s.terms)
                    if (adj == null && !PersianVerbs.isVerbInfinitive(t) && !PersianVerbs.isInfinitive(t)) adj = Text.clean(t);
            if (adj == null) return l;
            List<String> ts = new ArrayList<>();
            ts.add(adj);
            List<Lookup.Sense> ss = new ArrayList<>();
            ss.add(new Lookup.Sense("adjective", ts));
            for (Lookup.Sense s : fa.senses) ss.add(s);
            fa = new Lookup.Result(Lang.FA, adj, ss);
        }
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x.lang == Lang.EN ? new Lookup.Result(Lang.EN, en.text, en.senses)
                : x.lang == Lang.FA ? new Lookup.Result(Lang.FA, fa.text, fa.senses) : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, base, l.sense);
    }

    /** The same English word, but for an article and case (track · "the track"). */
    boolean sameEnglish(String a, String b) {
        if (a == null || b == null) return false;
        java.util.function.Function<String, String> f = x -> Text.clean(x).toLowerCase(Locale.ROOT).replaceFirst("^(the|a|an) ", "").replaceAll("[.!]+$", "");
        String x = f.apply(a), y = f.apply(b);
        return !x.isEmpty() && x.equals(y);
    }

    /** The answer for {@link #articleQuery} in Persian first when it is another noun; the first answer after it. */
    Lookup withPersianArticle(Lookup l, Lookup.Result answer) {
        Lookup.Result fa = l.result(Lang.FA);
        if (answer == null || fa == null) return l;
        String w = Text.clean(answer.text);
        if (w.isEmpty() || !Text.hasPersian(w) || plainVerb(w) || w.matches(".*[A-Za-z].*") || same(w, fa.text)) return l;
        // the article said as a word ("این ریل"): without it
        w = w.replaceFirst("^(این|آن|یک) ", "");
        if (w.isEmpty() || same(w, fa.text)) return l;
        List<String> terms = new ArrayList<>();
        terms.add(w);
        for (Lookup.Sense x : answer.senses)
            if (MeaningSource.coarse(x.pos).equals("noun")) for (String t : x.terms) if (!same(t, w) && terms.size() < Services.MAX_TERMS) terms.add(Text.clean(t));
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense("noun", terms));
        return with(l, fa, new Lookup.Result(fa.lang, w, senses));
    }

    /** The lookup with the Persian noun of the answer for {@link #nounQuery} first, the verb shown before after it. */
    Lookup withPersianNoun(Lookup l, Lookup.Result answer) {
        Lookup.Result fa = l.result(Lang.FA);
        if (answer == null || fa == null) return l;
        String noun = Text.clean(answer.text);
        if (noun.isEmpty() || plainVerb(noun) || !Text.hasPersian(noun)) return l;
        List<String> terms = new ArrayList<>();
        terms.add(noun);
        for (Lookup.Sense s : answer.senses)
            if (MeaningSource.coarse(s.pos).equals("noun"))
                for (String x : s.terms) if (!same(x, noun) && !plainVerb(x) && terms.size() < Services.MAX_TERMS) terms.add(Text.clean(x));
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense("noun", terms));
        for (Lookup.Sense s : fa.senses) if (senses.size() < Services.MAX_SENSES) senses.add(s);
        Lookup.Result r = new Lookup.Result(fa.lang, noun, senses);
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x == fa ? r : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense);
    }

    /**
     * Plainly a Persian verb: an infinitive, a form with می or نمی, or one ending in است. Narrower than
     * {@link #persianVerb}, which also reads a noun's last word as a verb form (آبریزش بینی: بینی, "you see").
     */
    private static boolean plainVerb(String fa) {
        String t = Text.clean(fa);
        if (PersianVerbs.isVerbInfinitive(t) || PersianVerbs.isInfinitive(t)) return true;
        String k = faKey(t);
        return k.startsWith("می ") || k.startsWith("نمی ") || k.contains(" می ") || k.contains(" نمی ") || k.endsWith(" است");
    }

    /** The lookup with the Persian verb of the answer for {@link #verbQuery} first, the noun shown before after it. */
    Lookup withPersianVerb(Lookup l, Lookup.Result answer) {
        if (answer == null) return l;
        Lookup.Result fa = l.result(Lang.FA);
        String verb = null;
        String t = withoutTo(answer.text);
        if (persianVerb(t)) {
            String inf = persianInfinitive(t);
            verb = PersianVerbs.isVerbInfinitive(t) || PersianVerbs.isInfinitive(t) || inf == null ? t : inf;
        }
        List<String> more = new ArrayList<>();
        for (Lookup.Sense s : answer.senses)
            if (MeaningSource.coarse(s.pos).equals("verb")) for (String x : s.terms) if (persianVerb(withoutTo(x))) more.add(withoutTo(x));
        if (verb == null && !more.isEmpty()) verb = more.get(0);
        if (verb == null || fa == null) return l;
        Lookup.Result r = verbFirst(l, fa, Text.clean(fa.text), verb, more);
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) rs.add(x == fa ? r : x);
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, l.sense);
    }

    /** The Persian of "to …" read word for word (به هیس کردن): without the به before an infinitive. */
    private static String withoutTo(String fa) {
        String t = Text.clean(fa);
        if (!t.startsWith("به ")) return t;
        String rest = t.substring(3).trim();
        return PersianVerbs.isVerbInfinitive(rest) || PersianVerbs.isInfinitive(rest) || persianInfinitive(rest) != null && rest.equals(persianInfinitive(rest)) ? rest : t;
    }

    /** A Persian verb in any form: an infinitive, a conjugated or compound verb, an order, a modal word or است. */
    static boolean persianVerb(String fa) {
        String t = Text.clean(fa);
        if (t.isEmpty()) return false;
        if (PersianVerbs.isVerbInfinitive(t) || PersianVerbs.isInfinitive(t) || persianInfinitive(t) != null || infinitive(t) != null) return true;
        String k = faKey(t);
        if (k.startsWith("باید") || k.startsWith("نباید") || k.startsWith("شاید") || k.startsWith("می توان") || k.endsWith(" است")
                || k.startsWith("می ") || k.startsWith("نمی ")) return true;
        for (String w : k.split(" ")) if (PersianVerbs.infinitiveOf(w) != null) return true;
        return false;
    }

    /** A Persian passive participle: its last word شده (استفاده‌شده، استفاده شده). */
    private static boolean participle(String fa) {
        List<String> w = words(fa);
        return w.size() >= 2 && w.get(w.size() - 1).equals("شده");
    }

    /**
     * A German verb form in small letters the service gave no English word kinds for (darfst → "may", magst →
     * "like"): a form of a built-in verb, and not also a noun written with a capital.
     */
    private boolean bareVerbForm(Lookup l, String q) {
        Lookup.Result o = other(l);
        if (l.source != Lang.DE || o == null || !o.senses.isEmpty()) return false;
        String low = q.toLowerCase(Locale.GERMAN);
        return GermanVerbs.knownLemma(low) != null && !GermanVerbs.isInfinitive(low) && !nounToo(q);
    }

    /** A German word in small letters that is also a noun with a capital (sorge: die Sorge; tage: die Tage). */
    private boolean nounToo(String q) {
        return nouns != null && nouns.exact(Compounds.capital(Text.clean(q))) != null;
    }

    /**
     * The Persian word is right as it is: the typed word's own dictionary entry has it (danke → ممنون, not
     * danken's تشکر کردن), the service lists it as no verb, or it is a modal word (sollte → باید).
     */
    private boolean ownWord(Lookup l, Lookup.Result r, String main) {
        Dict.Entry own = entry(l);
        if (own != null && listed(own.targets.get(Lang.FA), main)) return true;
        for (Lookup.Sense s : r.senses) if (!MeaningSource.coarse(s.pos).equals("verb") && listed(java.util.Collections.singletonList(s), main)) return true;
        String k = faKey(main);
        return k.startsWith("باید") || k.startsWith("نباید") || k.startsWith("بایست") || k.startsWith("شاید") || k.startsWith("می توان");
    }

    /**
     * The English translation is the German verb's, as the service lists its meanings (liegt → "lies": lie), so
     * a Persian form of another verb came from another meaning of the English word; not when the English is
     * another reading itself (gestanden → "confessed", of gestehen, while the meanings listed are stehen's).
     */
    private static boolean englishAgrees(Lookup l) {
        Lookup.Result o = other(l);
        if (o == null) return false;
        if (o.senses.isEmpty()) return true;
        String t = Text.clean(o.text).toLowerCase(Locale.ROOT).replaceFirst("^to ", "");
        if (t.isEmpty()) return false;
        if (listedText(o.senses, t)) return true;
        String w = t.split(" ")[0], lemma = EnglishVerbs.lemma(w);
        String rest = t.substring(w.length());
        return listedText(o.senses, lemma + rest) || t.contains(" ") && listedText(o.senses, "be" + rest);
    }

    /** The dictionary entry's Persian verbs (empty for none). */
    private static List<String> verbs(Dict.Entry e) {
        List<String> out = new ArrayList<>();
        List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
        if (fa != null) for (Lookup.Sense s : fa) if (MeaningSource.coarse(s.pos).equals("verb")) out.addAll(s.terms);
        return out;
    }

    /** The verb of the list a conjugated Persian form is a form of (می کشد: کشیدن of طول کشیدن, کشیدن), or null. */
    private static String formOf(String form, List<String> verbs) {
        String k = faKey(form);
        for (String v : verbs) {
            if (faKey(v).equals(k)) return v;
            Conjugation c = PersianVerbs.conjugate(v);
            // not the future (خواهد شد for würde: left as it is, see persianInfinitive)
            if (c != null) for (Conjugation.Tense t : c.tenses)
                if (!t.name.equals("Future")) for (String f : t.forms) if (faKey(f).equals(k)) return Text.clean(v);
        }
        return null;
    }

    /**
     * A Persian form of another verb than the dictionary's for the German verb: the service went through the
     * English and took another meaning of it (liegt → "lies" → دروغ می گوید, "tells lies"; nennt → "calls" → تماس
     * می گیرد, "phones"; gerettet → "saved" → ذخیره شده است, "stored"). The same verb is no other one: one of the
     * list, its simple verb (باقی ماندن · ماندن) or its passive (کشته شدن · کشتن).
     */
    private static boolean otherVerb(String main, String inf, List<String> verbs) {
        String i = inf;
        if (i == null && main.endsWith(" است")) i = persianInfinitive(main.substring(0, main.length() - 4));
        if (i == null || i.startsWith("خواه")) return false;
        String[] w = faKey(i).split(" ");
        String last = w[w.length - 1];
        for (String v : verbs) {
            String kv = faKey(v);
            if (kv.equals(faKey(i)) || kv.equals(last)) return false;
            // the passive: کشته شدن of کشتن, نامیده شدن of نامیدن
            if (last.equals("شدن") && w.length >= 2 && w[w.length - 2].endsWith("ه")) {
                String act = w[w.length - 2].substring(0, w[w.length - 2].length() - 1) + "ن";
                String[] vw = kv.split(" ");
                if (vw[vw.length - 1].equals(act)) return false;
            }
        }
        return true;
    }

    /**
     * A Persian noun or other word for a German verb form the English gave as a verb (funktioniert → "functions"
     * → توابع, mathematical functions; fährt → "drives" → درایوها; hoffe → "hope" → امید): not a form of a verb,
     * not "… است" (passt → مناسب است) or a future. A form in small letters that is a noun too (beweise: die
     * Beweise) is the verb as well when the verb is the more common word (see {@link #englishVerbForm}).
     */
    private boolean notAVerb(Lookup l, String q, String main, String inf) {
        if (inf != null || main.endsWith(" است") || main.startsWith("خواه")) return false;
        // a noun too (tage: die Tage), more common than the verb: the noun's Persian stays
        String base = nounToo(q) ? germanVerbBase(l, q) : null;
        if (base != null && !moreCommon(base, nouns.exact(Compounds.capital(Text.clean(q))).noun)) return false;
        for (String w : faKey(main).split(" ")) if (PersianVerbs.infinitiveOf(w) != null) return false;
        Lookup.Result o = other(l);
        if (o == null) return false;
        if (o.senses.isEmpty()) return bareVerbForm(l, q);
        String t = Text.clean(o.text).toLowerCase(Locale.ROOT).replaceFirst("^to ", "");
        if (t.isEmpty()) return false;
        // a verb of several words (heiße → "be called"): one of the service's verbs as it is
        if (t.contains(" ")) {
            for (Lookup.Sense s : o.senses)
                if (MeaningSource.coarse(s.pos).equals("verb") && listedText(java.util.Collections.singletonList(s), t)) return true;
            return false;
        }
        String lemma = EnglishVerbs.lemma(t);
        for (Lookup.Sense s : o.senses)
            if (MeaningSource.coarse(s.pos).equals("verb") && (listedText(java.util.Collections.singletonList(s), t)
                    || listedText(java.util.Collections.singletonList(s), lemma))) return true;
        return false;
    }

    /**
     * The dictionary's verb for a German verb form the service answered with another meaning (see {@link
     * #otherVerb}, {@link #notAVerb}), in the same form: the infinitive for an English dictionary form (sage →
     * "say" · گفتن), else the service's tense and person (nennt → "calls" · می‌نامد; gerettet → نجات داده است),
     * or the English one's (funktioniert → "functions" · کار می‌کند); the dictionary's verbs in the list.
     */
    private Lookup.Result verbOfDictionary(Lookup l, Lookup.Result r, String main, String inf, List<String> verbs) {
        String v = Text.clean(verbs.get(0)), q = Text.clean(l.query);
        boolean form = !englishBase(other(l)) || duImperative(q) && persianOrder(main);
        String shown = v;
        if (form) {
            String f = null;
            String i = inf != null ? inf : main.endsWith(" است") ? persianInfinitive(main.substring(0, main.length() - 4)) : null;
            if (i != null) f = sameSlot(main, i, v);
            if (f == null && inf == null) f = englishSlot(other(l), v);
            if (f != null) shown = f;
        }
        List<String> terms = new ArrayList<>();
        terms.add(shown);
        for (String t : verbs) {
            String c = Text.clean(t);
            boolean seen = false;
            for (String x : terms) seen |= same(x, c);
            if (!c.isEmpty() && !seen && terms.size() < Services.MAX_TERMS) terms.add(c);
        }
        List<Lookup.Sense> senses = new ArrayList<>();
        senses.add(new Lookup.Sense(verbKind(other(l)), terms));
        for (Lookup.Sense s : r.senses) if (!MeaningSource.coarse(s.pos).equals("verb") && senses.size() < Services.MAX_SENSES) senses.add(s);
        return new Lookup.Result(r.lang, shown, senses);
    }

    /** The form of verb {@code v} in the tense and person {@code form} has as a form of {@code inf}, or null. */
    private static String sameSlot(String form, String inf, String v) {
        Conjugation a = PersianVerbs.conjugate(inf), b = PersianVerbs.conjugate(v);
        if (a == null || b == null) return null;
        String k = faKey(form);
        for (Conjugation.Tense t : a.tenses)
            for (int p = 0; p < t.forms.length; p++) {
                if (!faKey(t.forms[p]).equals(k)) continue;
                for (Conjugation.Tense u : b.tenses) if (u.name.equals(t.name) && p < u.forms.length) return u.forms[p];
            }
        return null;
    }

    /** Verb {@code v} in the English translation's form: "calls" → he, present; "called" → he, past; else null. */
    private static String englishSlot(Lookup.Result o, String v) {
        if (o == null) return null;
        String t = Text.clean(o.text).toLowerCase(Locale.ROOT);
        if (t.isEmpty() || t.contains(" ")) return null;
        String lemma = EnglishVerbs.lemma(t);
        String tense = null;
        boolean past = t.equals("was") || t.equals("were");
        if (!past && !t.equals(lemma) && t.endsWith("s")) tense = "Present";
        else if (past || t.endsWith("ed") && !t.equals(lemma) || EnglishVerbs.knownLemma(t) != null && !t.endsWith("ing")
                && !EnglishVerbs.isModal(t)) tense = "Simple past";
        Conjugation c = tense == null ? null : PersianVerbs.conjugate(v);
        if (c != null) for (Conjugation.Tense u : c.tenses) if (u.name.equals(tense)) return u.forms[2];
        return null;
    }

    /** A Persian order: its last word starts with ب and has no personal ending (برو, بیا, بگو; not باشد, بود). */
    private static boolean persianOrder(String fa) {
        String[] w = Text.clean(fa).split(" ");
        String last = w[w.length - 1];
        return last.length() >= 2 && last.startsWith("ب") && !last.matches(".*[دمی]$");
    }

    /**
     * A German du-imperative: the only form of a built-in verb so spelled (geh, komm, lies), or a verb of the
     * dictionary without its ending (sag, mach, hör); not gehe (ich gehe) or gehst.
     */
    private boolean duImperative(String q) {
        String low = Text.clean(q).toLowerCase(Locale.GERMAN);
        if (GermanVerbs.isImperativeOnly(low)) return true;
        if (low.length() < 2 || GermanVerbs.isKnownForm(low) || low.matches(".*(e|t|n)$") || deDict == null) return false;
        Dict.Entry e = deDict.exact(low + "en");
        List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
        if (fa != null) for (Lookup.Sense s : fa) if (MeaningSource.coarse(s.pos).equals("verb")) return true;
        return false;
    }

    /** An English verb translation in its dictionary form ("have", "could"), not a form of one (is, went, said, goes). */
    private static boolean englishBase(Lookup.Result o) {
        if (o == null) return false;
        String t = Text.clean(o.text).toLowerCase(Locale.ROOT).replaceFirst("^to ", "");
        if (t.isEmpty()) return false;
        String w = t.split(" ")[0];
        return EnglishVerbs.knownLemma(w) == null && w.equals(EnglishVerbs.lemma(w));
    }

    /**
     * The infinitive of a conjugated Persian verb, or null: دارند → داشتن, "می تواند" (written with a space) →
     * توانستن, and of a compound verb's last word: "تبدیل شد" → "تبدیل شدن", "انجام می دهد" → "انجام دادن".
     * Not a future (خواهد شد, "will become") or a form with است (داده شده است), whose meaning is another.
     */
    static String persianInfinitive(String fa) {
        String t = Text.clean(fa).replaceAll("(^| )(ن?می) ", "$1$2" + PersianVerbs.Z);
        if (t.isEmpty()) return null;
        String[] w = t.split(" ");
        if (w.length == 1) return PersianVerbs.infinitiveOf(t);
        if (w.length > 3 || w[0].startsWith("خواه") || w[w.length - 1].equals("است")) return null;
        String inf = PersianVerbs.infinitiveOf(w[w.length - 1]);
        // a compound verb's subjunctive has no ب: درک کنند → درک کردن
        if (inf == null && !w[0].equals("می") && !w[0].equals("نمی")) inf = PersianVerbs.infinitiveOfBare(w[w.length - 1]);
        if (inf == null) return null;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length - 1; i++) b.append(w[i]).append(' ');
        return b.append(inf).toString();
    }

    /** The word kind of a verb translation's group ("auxiliary verb" for could), else "verb". */
    private static String verbKind(Lookup.Result o) {
        if (o != null) for (Lookup.Sense s : o.senses)
            for (String t : s.terms) if (sameText(t, o.text) && MeaningSource.coarse(s.pos).equals("verb")) return s.pos;
        return "verb";
    }

    /** The infinitive a German word in small letters is a form of (the service's base form, else a sure form), or null. */
    private String germanVerbBase(Lookup l, String q) {
        String low = q.toLowerCase(Locale.GERMAN);
        List<String> cands = new ArrayList<>();
        String bf = Text.clean(l.baseForm == null ? "" : l.baseForm);
        if (!bf.isEmpty()) cands.add(bf);
        String k = GermanVerbs.knownLemma(low);
        if (k != null) cands.add(k);
        if (GermanVerbs.isInfinitive(low)) cands.add(low);
        for (String b : cands) {
            if (b.isEmpty() || !Character.isLowerCase(b.charAt(0)) || !GermanVerbs.isInfinitive(b)) continue;
            Dict.Entry e = deDict.exact(b);
            List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
            boolean verb = false;
            if (fa != null) for (Lookup.Sense s : fa) verb |= MeaningSource.coarse(s.pos).equals("verb");
            if (verb || e == null && GermanVerbs.isKnownForm(b)) return b;
        }
        return null;
    }

    /**
     * A German verb for an English verb typed in its dictionary form, given as another form (be → "sei", the
     * subjunctive; can → "dürfen", may): the dictionary's verb when the service lists it too (sein, können).
     */
    private Lookup.Result germanInfinitive(Lookup l, Lookup.Result r) {
        if (l.source != Lang.EN || r.lang != Lang.DE || enDict == null) return r;
        String q = Text.clean(l.query), low = q.toLowerCase(Locale.ROOT);
        // "to wear" is tragen, not "zu tragen"
        String zu = low.matches("to [a-z]+") && Text.clean(r.text).startsWith("zu ") ? Text.clean(r.text).substring(3) : "";
        if (!zu.isEmpty() && GermanVerbs.isInfinitive(zu)) return new Lookup.Result(r.lang, zu, r.senses);
        if (q.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0))) return r;
        if (EnglishVerbs.knownLemma(low) != null || !low.equals(EnglishVerbs.lemma(low))) return r;
        Dict.Entry e = enDict.own(q, null);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(Lang.DE);
        if (d == null || d.isEmpty() || !MeaningSource.coarse(d.get(0).pos).equals("verb")) return r;
        if (!r.senses.isEmpty() && !MeaningSource.coarse(r.senses.get(0).pos).equals("verb")) return r;
        // a noun the service chose (lie → Lüge, tear → Träne) is no verb form: kept
        String word = Text.clean(r.text);
        if (word.isEmpty() || word.contains(" ") || !Character.isLowerCase(word.charAt(0))) return r;
        for (Lookup.Sense s : r.senses) if (!MeaningSource.coarse(s.pos).equals("verb") && listedText(java.util.Collections.singletonList(s), word)) return r;
        List<Lookup.Sense> verbs = new ArrayList<>();
        for (Lookup.Sense s : d) if (MeaningSource.coarse(s.pos).equals("verb")) verbs.add(s);
        if (listedText(verbs, r.text)) return r;
        String main = null;
        for (Lookup.Sense s : verbs) for (String t : s.terms) if (main == null && listedText(r.senses, t)) main = t;
        if (main == null && r.senses.isEmpty()) {
            String k = GermanVerbs.knownLemma(Text.clean(r.text));
            if (k != null && listedText(verbs, k)) main = k;
        }
        return main == null ? r : new Lookup.Result(r.lang, main, r.senses);
    }

    /**
     * The English of a German verb given as another word: an inflected form for the infinitive (fragen →
     * "questions"), or a form of a verb none of the service's verb meanings has (sage → "saw", read as säge): the
     * first of the service's meanings (ask, say), all of them verbs of the German verb.
     */
    private Lookup.Result englishVerbForm(Lookup l, Lookup.Result r) {
        if (l.source != Lang.DE || r.lang != Lang.EN || r.senses.isEmpty() || deDict == null) return r;
        String q = Text.clean(l.query), w = Text.clean(r.text).toLowerCase(Locale.ROOT);
        if (q.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0)) || w.isEmpty() || w.contains(" ")) return r;
        for (Lookup.Sense s : r.senses) if (!MeaningSource.coarse(s.pos).equals("verb") || s.terms.isEmpty()) return r;
        if (germanVerbBase(l, q) == null) return r;
        String lemma = EnglishVerbs.lemma(w), low = q.toLowerCase(Locale.GERMAN);
        boolean infinitive = low.equals(Text.clean(l.baseForm == null ? "" : l.baseForm).toLowerCase(Locale.GERMAN))
                && GermanVerbs.isInfinitive(low);
        if (lemma == null) return r;
        // an inflected form of one of the meanings (questions: question), for the infinitive
        boolean inflected = infinitive && !w.equals(lemma) && !listedText(r.senses, w) && listedText(r.senses, lemma);
        // a past (saw) for a German present form (sage, ich sage): another word's (säge)
        boolean past = EnglishVerbs.knownLemma(w) != null && !w.endsWith("s") && !w.endsWith("ing") && !EnglishVerbs.isModal(w);
        boolean other = past && !listedText(r.senses, w) && !listedText(r.senses, lemma) && presentOnly(low, germanVerbBase(l, q));
        if (inflected || other) return new Lookup.Result(r.lang, r.senses.get(0).terms.get(0), r.senses);
        // a form in small letters the service read as the noun with a capital or an adjective's form (beweise →
        // "proofs", die Beweise; heiße → "hot", heiß), while its groups are the verb's: the verb (ich beweise,
        // heiße), the dictionary's first word the service lists, when the verb is the more common word
        String base = germanVerbBase(l, q);
        // not a word of its own spelled so (bitte → please, the particle; not ich bitte, ask)
        if (base == null || low.equals(base) || !GermanVerbs.lemmas(low).equals(java.util.Collections.singletonList(base))
                || deDict.exact(low) != null) return r;
        // an English verb is the verb read (soll → should, würden → would), though not the one the groups list
        boolean unlisted = !listedText(r.senses, w) && !listedText(r.senses, lemma) && !EnglishVerbs.isModal(w)
                && EnglishVerbs.knownLemma(w) == null && !englishVerb(lemma);
        // an English -s form for a German form that is no "er/sie/es" form: the noun's plural (worries)
        boolean plural = !unlisted && !listedText(r.senses, w) && w.endsWith("s") && !w.equals(lemma) && nounToo(q) && !thirdPerson(low, base);
        String rival = nounToo(q) ? nouns.exact(Compounds.capital(q)).noun : adjectiveForm(low);
        if (!(unlisted && rival != null || plural)) return r;
        // typed in small letters on a phone, the noun or adjective is meant unless the verb is the more common word
        // (tage: Tag before tagen, the days; heiße: heißen before heiß)
        if (!moreCommon(base, rival)) return r;
        Dict.Entry e = deDict.exact(base);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(Lang.EN);
        if (d != null) for (Lookup.Sense s : d) for (String t : s.terms) if (listedText(r.senses, t)) return new Lookup.Result(r.lang, t, r.senses);
        return new Lookup.Result(r.lang, r.senses.get(0).terms.get(0), r.senses);
    }

    /** Whether the German word list ranks the verb before the other word (a word it lacks counts as rare). */
    private boolean moreCommon(String verb, String rival) {
        if (de == null || rival == null) return true;
        int v = de.rank(verb), o = de.rank(rival);
        return v >= 0 && (o < 0 || v < o);
    }

    /** The adjective of the dictionary a German word in small letters is a form of (heiße: heiß), or null. */
    private String adjectiveForm(String low) {
        for (String end : new String[]{"en", "em", "er", "es", "e"}) {
            if (!low.endsWith(end) || low.length() - end.length() < 2) continue;
            Dict.Entry e = deDict.exact(low.substring(0, low.length() - end.length()));
            List<Lookup.Sense> en = e == null ? null : e.targets.get(Lang.EN);
            if (en != null && !en.isEmpty() && MeaningSource.coarse(en.get(0).pos).equals("adjective")) return e.word;
        }
        return null;
    }

    /** The form is the verb's present "er/sie/es" form (sorgt), which an English -s form translates. */
    private static boolean thirdPerson(String low, String base) {
        Conjugation c = GermanVerbs.conjugate(base);
        if (c != null) for (Conjugation.Tense t : c.tenses) {
            if (!t.name.equals("Present") || t.forms.length < 3) continue;
            for (String x : Text.clean(t.forms[2]).toLowerCase(Locale.GERMAN).split(" ")) if (x.equals(low)) return true;
        }
        return false;
    }

    /** A German form that is only a present or an order of the verb (sage), no past or participle (sagte, gesagt). */
    private static boolean presentOnly(String low, String base) {
        Conjugation c = base == null ? null : GermanVerbs.conjugate(base);
        if (c == null) return false;
        boolean present = false;
        for (Conjugation.Tense t : c.tenses)
            for (String f : t.forms) {
                String[] w = Text.clean(f).toLowerCase(Locale.GERMAN).split(" ");
                boolean has = false;
                for (String x : w) has |= x.equals(low);
                if (!has) continue;
                if (t.name.equals("Present") || t.name.equals("Imperative")) present = true;
                else if (!t.name.equals("Future")) return false;
            }
        return present;
    }

    /**
     * A German word answered with the translation of a word it is easily taken for (drucken, "print", answered
     * "press", the meaning of drücken), which is none of the service's own meanings for it, while the built-in
     * dictionary's word is one of them: the dictionary's word. For Persian (called only after the English was so
     * corrected) the dictionary's Persian word the service lists too.
     */
    private Lookup.Result confused(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query), main = Text.clean(r.text);
        if (l.source != Lang.DE || deDict == null || q.isEmpty() || q.contains(" ") || main.isEmpty() || r.senses.isEmpty()) return r;
        Dict.Entry e = deDict.exact(q);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(r.lang);
        if (d == null || d.isEmpty()) return r;
        boolean fa = r.lang == Lang.FA;
        if (fa ? listed(d, main) : listedText(d, main)) return r;
        if (!fa && listedText(r.senses, main)) return r;            // the service's own meaning: its choice
        for (Lookup.Sense s : d)
            for (String t : s.terms)
                if (fa ? listed(r.senses, t) : listedText(r.senses, t)) return new Lookup.Result(r.lang, Text.clean(t), r.senses);
        return r;
    }

    /**
     * An English word answered in German with a noun none of the service's German meanings has, all of them of
     * other kinds (may → "Mai", the month; its meanings: können, dürfen): the first of those meanings.
     */
    private Lookup.Result unlistedNoun(Lookup l, Lookup.Result r) {
        if (l.source != Lang.EN || r.lang != Lang.DE || r.senses.isEmpty() || enDict == null) return r;
        String t = Text.clean(r.text), q = Text.clean(l.query);
        if (t.isEmpty() || t.contains(" ") || !Character.isUpperCase(t.charAt(0)) || q.isEmpty()
                || !Character.isLowerCase(q.charAt(0))) return r;
        for (Lookup.Sense s : r.senses)
            for (String x : s.terms) if (sameText(x.replaceAll("[!?.]+$", ""), t)) return r;
        for (Lookup.Sense s : r.senses) if (MeaningSource.coarse(s.pos).equals("noun") || s.terms.isEmpty()) return r;
        // the dictionary does not have it either (please → Bitte, sorry → Entschuldigung: its words)
        Dict.Entry e = enDict.own(q, null);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(Lang.DE);
        if (d == null || d.isEmpty() || listedText(d, t)) return r;
        for (Lookup.Sense s : d) for (String x : s.terms) if (listedText(r.senses, x)) return new Lookup.Result(r.lang, x, r.senses);
        return new Lookup.Result(r.lang, r.senses.get(0).terms.get(0), r.senses);
    }

    /** The translation was given as a verb: the kind of its group that holds its word, else its first kind. */
    private static boolean actsAsVerb(Lookup.Result o) {
        if (o == null || o.senses.isEmpty()) return false;
        for (Lookup.Sense s : o.senses) for (String t : s.terms) if (sameText(t, o.text)) return MeaningSource.coarse(s.pos).equals("verb");
        return MeaningSource.coarse(o.senses.get(0).pos).equals("verb");
    }

    /** An English verb, or a form of one (is: be), as the English dictionary has it (its first German meaning is a verb). */
    private boolean englishVerb(String q) {
        String low = Text.clean(q).toLowerCase(Locale.ROOT);
        String base = EnglishVerbs.knownLemma(low);
        Dict.Entry e = enDict == null ? null : enDict.own(base == null ? low : base, null);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(Lang.DE);
        return d != null && !d.isEmpty() && MeaningSource.coarse(d.get(0).pos).equals("verb");
    }

    /** The dictionary form of a German word in small letters: a verb's infinitive or an adjective without its ending. */
    private String smallBase(String q) {
        String low = q.toLowerCase(Locale.ROOT);
        String known = GermanVerbs.knownLemma(low);
        if (known != null && !known.equals(low)) return known;
        for (String end : new String[]{"en", "em", "er", "es", "e"}) {
            if (!low.endsWith(end) || low.length() - end.length() < 2) continue;
            Dict.Entry e = deDict.find(low.substring(0, low.length() - end.length()));
            if (e != null && e.word.equals(low.substring(0, low.length() - end.length()))) return e.word;
        }
        for (String v : GermanVerbs.lemmas(low)) {
            Dict.Entry e = deDict.find(v);
            if (e != null && e.word.equals(v) && !v.equals(low)) return v;
        }
        return null;
    }

    /**
     * English or German that only repeats the typed word (dem → "dem", des → "des", who → "WHO", Art → "art"),
     * when the dictionary has the word with other words for that language: the dictionary's (dem → the). Its
     * word kinds come first, then the service's of other kinds. A word the dictionary also writes the same way
     * in the other language (Hotel → hotel) stays.
     */
    private Lookup.Result untranslated(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query);
        if (q.contains(" ") || !Text.key(r.text).equals(Text.key(q))) return r;
        Dict.Entry e = entry(l);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(r.lang);
        if (d == null || d.isEmpty() || d.get(0).terms.isEmpty() || listedText(d, q)) return r;
        List<Lookup.Sense> senses = new ArrayList<>(d);
        java.util.Set<String> kinds = new java.util.HashSet<>();
        for (Lookup.Sense s : d) kinds.add(kind(s));
        for (Lookup.Sense s : r.senses) if (!kinds.contains(kind(s)) && senses.size() < Services.MAX_SENSES) senses.add(s);
        return new Lookup.Result(r.lang, d.get(0).terms.get(0), senses);
    }

    /**
     * A word answered with a shortened one, or a verb form that is only repeated (komm → "comm.", "komm"), which the
     * dictionary does not have for the word nor for the verb it is a form of: the dictionary's word (come).
     */
    private Lookup.Result shortened(Lookup l, Lookup.Result r) {
        String q = Text.clean(l.query), t = Text.clean(r.text);
        if (q.isEmpty() || q.contains(" ") || q.endsWith(".")) return r;
        boolean cut = t.matches("\\p{L}{3,}\\.");
        if (!cut && !t.equalsIgnoreCase(q)) return r;
        Dict.Entry e = entry(l);
        if (e == null || e.targets.get(r.lang) == null) e = verbOf(l);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(r.lang);
        if (d == null || d.isEmpty() || d.get(0).terms.isEmpty() || listedText(d, t) || listedText(r.senses, t)) return r;
        // the dictionary's first word the service lists too, else its first
        for (Lookup.Sense s : d) for (String x : s.terms) if (listedText(r.senses, x)) return new Lookup.Result(r.lang, x, r.senses);
        return new Lookup.Result(r.lang, d.get(0).terms.get(0), r.senses.isEmpty() ? new ArrayList<>(d) : r.senses);
    }

    private String persian(Lookup l, Lookup.Result r, String main) {
        // the dictionary's first meaning, when the service lists it too but put another one first
        Dict.Entry e = entry(l);
        if (e != null) {
            List<Lookup.Sense> fa = e.targets.get(Lang.FA);
            String first = fa == null || fa.isEmpty() || fa.get(0).terms.isEmpty() ? null : fa.get(0).terms.get(0);
            // no Persian at all (des → "des"): the dictionary's word
            if (first != null && !Text.hasPersian(main) && !listed(r.senses, main)) main = first;
            // the dictionary's spelling of the same word (واقعا → واقعاً)
            if (fa != null) for (Lookup.Sense s : fa) for (String t : s.terms) if (same(t, main)) main = t;
            if (first != null && !same(first, main) && !listed(fa, main) && !(faKey(first) + " ").endsWith(" " + faKey(main) + " ")
                    // the service lists the dictionary's word too; or it gave no list at all and its word is an
                    // order (go → برو), or German went through English and lost its meaning: a verb (anziehen →
                    // put on → قرار دادن), or a word whose English is the dictionary's too (Tisch → table → جدول).
                    // Otherwise the service's word stays: the dictionary's first word may be another meaning
                    // (Termin → appointment → قرار ملاقات, not the date خرما; Strom → electricity → برق, not جریان).
                    // And only when it goes with the other translation shown: verlegen (embarrassed · خجالت زده) does not
                    // become گم کردن, "to lose", nor row (rudern · پارو زدن) ردیف. Nor a word that is the end of the
                    // dictionary's (lieben: دوست داشتن, not خیلی دوست داشتن).
                    && (listed(r.senses, first) || r.senses.isEmpty() && (infinitive(fa.get(0), first) && !main.endsWith("ن")
                    || l.source == Lang.DE && (germanVerb(l.query, fa) || sameEnglish(l, e)))) && goesWith(l, e, first, main)) main = first;
            // A poor Persian answer (no word kinds, or fewer than the other translation has) whose word is none
            // of the dictionary's, while the other translation agrees with the dictionary: the service went
            // astray (gleich → حتی, "even"; its English "same · like · immediately" is the dictionary's gleich).
            // The dictionary's word of the kind the other translation was given as (adjective: یکسان).
            // A word the dictionary has, or one of its words is part of (Brötchen → نان: نان کوچک), stays; so
            // does a word the service's own Persian list has (that list only lacks a kind, see persianSenses).
            if (fa != null && !fa.isEmpty() && poor(l, r, e) && !listed(r.senses, main) && !near(fa, main) && agrees(l, e)
                    && !throughOther(l, e, main)) {
                String best = dictWord(l, e, fa, main);
                if (best != null && goesWith(l, e, best, main)) main = best;
            }
            // The Persian word is the dictionary's word of another kind than the other translation was given as
            // (einen → "a", a determiner, but Persian متحد کردن, the dictionary's verb "unite"): the dictionary's
            // word of the other translation's kind (یک)
            String k = fa == null ? null : otherKind(l, e);
            // (not away from the English word's own first kind: stand → ایستادن with "Stand", the noun: the German is
            // brought to the verb by sameKind, the Persian does not become غرفه)
            if (k != null && !listedAs(fa, main, k) && listedOtherKind(fa, main, k) && !firstKind(l, e, fa, main)) {
                for (Lookup.Sense s : fa) {
                    if (kind(s).equals(k) && !s.terms.isEmpty()) {
                        // (Achtung · attention keeps توجه, which the dictionary only has as the call "Achtung!")
                        if (goesWith(l, e, s.terms.get(0), main)) main = s.terms.get(0);
                        break;
                    }
                }
            }
            // The Persian word is none of the service's own Persian words of the other translation's kind, which
            // is the dictionary's first kind too (miss → vermissen, a verb, but Persian خانم "Miss"; start → Start,
            // a noun, but شروع کنید "start!"; already → bereits · در حال
            // حاضر, "at present"): the dictionary's word of that kind the service lists, else the service's first
            String alt = k == null ? null : ofKind(fa, r.senses, main, k);
            if (alt != null) main = alt;
            // An answer with word kinds whose first word its own list lacks, while the list has the dictionary's
            // words and the other translation is a word of the dictionary entry itself: astray too (bit →
            // bisschen, but Persian بیت, the computer bit, listing تکه · ذره): the dictionary's word as above (کمی)
            else if (fa != null && !fa.isEmpty() && strayed(l, r, e, main) && !listed(r.senses, main) && !near(fa, main)
                    && !throughOther(l, e, main)) {
                String best = dictWord(l, e, fa, main);
                if (best != null) main = best;
            }
        }
        // a German noun the service gave a verb for, through English (Übung → exercise → ورزش کردن, "to do
        // sports"): the dictionary's first noun (تمرین)
        String noun = nounFor(l, e, main);
        if (noun != null) return noun;
        // a German verb the service gave a noun for (einsteigen → board → تخته): the dictionary's verb. Not a word
        // the dictionary lists as another kind, which the other translation is too (sondern → but → بلکه, a
        // conjunction; the verb "trennen" is a rare meaning)
        if (e != null && l.source == Lang.DE && !main.endsWith("ن") && e.word.equalsIgnoreCase(Text.clean(l.query))
                && Text.clean(l.query).toLowerCase(Locale.ROOT).endsWith("n")
                && !(listed(e.targets.get(Lang.FA), main) && !otherIsVerb(l, e)) && !noVerb(l, r, e, main)) {
            List<Lookup.Sense> fa = e.targets.get(Lang.FA);
            if (fa != null) for (Lookup.Sense s : fa) {
                if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith("verb")) continue;
                for (String t : s.terms) if (t.endsWith("ن")) return t;
            }
        }
        // a verb (its first kind is verb): the infinitive (…ن), not an order (برو، رانندگی کنید)
        boolean verb = !r.senses.isEmpty() && r.senses.get(0).pos != null && r.senses.get(0).pos.toLowerCase(Locale.ROOT).startsWith("verb");
        // not the dictionary's word of another kind (please → لطفا, though the service lists it under verbs
        // first; its verb is "to please": خوشحال کردن)
        List<Lookup.Sense> dictFa = e == null ? null : e.targets.get(Lang.FA);
        boolean dictWord = dictFa != null && (listedOtherKind(dictFa, main, "verb") && !listedAs(dictFa, main, "verb")
                // nor the dictionary's own first word, a verb without infinitive (must → باید, not لابد شدن)
                || !dictFa.isEmpty() && !dictFa.get(0).terms.isEmpty() && same(dictFa.get(0).terms.get(0), main));
        if (verb && !main.endsWith("ن") && !dictWord) {
            for (Lookup.Sense s : r.senses) {
                if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith("verb")) continue;
                for (String t : s.terms) {
                    if (t.endsWith("ن") && (t.endsWith("تن") || t.endsWith("دن") || t.endsWith("یدن") || t.endsWith("ستن"))) {
                        return t;
                    }
                }
            }
        }
        // without word kinds (a phrase): "روشن کنید" → "روشن کردن"; also "روشن کن" (an order, though it ends in ن)
        if (!PersianVerbs.isVerbInfinitive(main)) {
            String inf = infinitive(main);
            if (inf != null && (verb || r.senses.isEmpty())) {
                // an order for a German noun (Schloss → lock → "قفل کن"): the dictionary's noun, not "قفل کردن"
                noun = nounFor(l, e, inf);
                if (noun != null) return noun;
                // a request is one in Persian too (Help me → به من کمک کن)
                if (verb || verbAsked(l)) return inf;
            }
        }
        return main;
    }

    /** The words an English verb of two or three words ends in (turn on, look forward to): not "me", "it", "again". */
    private static final java.util.Set<String> PARTICLES = new java.util.HashSet<>(java.util.Arrays.asList((
            "up on off out in down away back over through along around about into after for with to of at by forward "
            + "apart across aside behind upon ahead together").split(" ")));
    /** German words that make a text a sentence or a request, though it ends in an infinitive (bitte warten, wir gehen). */
    private static final java.util.Set<String> SENTENCE = new java.util.HashSet<>(java.util.Arrays.asList((
            "bitte ich du er sie es wir ihr man mich dich mir dir uns euch ihnen ihm mal doch lass lasst lassen und wer was wo "
            + "wann wie warum").split(" ")));

    /**
     * Whether the typed text names a verb, so its translation is an infinitive (warten → صبر کردن, although the
     * service says "wait!"): one word that is no German order (warte), "to" + verb, an English verb with its particle
     * (turn on), a German phrase that ends in the infinitive (Tür öffnen). A request or a sentence is none: Help me,
     * Open the door, Bitte warten, Sie müssen warten. An English one written with a capital is a request.
     */
    private boolean verbAsked(Lookup l) {
        String q = Text.withoutMarks(Text.clean(l.query)), low = q.toLowerCase(Locale.GERMAN);
        String[] w = low.split(" ");
        if (l.source == Lang.EN) {
            if (w.length == 1 || w[0].equals("to")) return true;
            String base = EnglishVerbs.knownLemma(w[0]);
            if (Character.isUpperCase(q.charAt(0)) || base != null && !w[0].equals(base)) return false;
            for (int i = 1; i < w.length; i++) if (!PARTICLES.contains(w[i])) return false;
            return true;
        }
        if (l.source != Lang.DE) return false;
        String last = w[w.length - 1];
        // (a noun may get an order through English; Warte, Komm with a capital are orders themselves)
        if (w.length == 1) return germanVerb(last) || Character.isUpperCase(q.charAt(0)) && (deDict != null && deDict.exact(q) != null
                || !germanVerb(low + "n") && !germanVerb(low + "en"));
        if (!germanVerb(last)) return false;
        String[] typed = q.split(" ");
        for (int i = 0; i < w.length - 1; i++) {
            // a pronoun or bitte; a verb of its own (Können Sie helfen, geh schlafen), but not another infinitive
            // (einkaufen gehen), an article or a noun
            if (SENTENCE.contains(w[i])) return false;
            String v = GermanVerbs.knownLemma(w[i]);
            if (v != null && (GermanVerbs.isModal(v) || !germanVerb(w[i]) && Character.isLowerCase(typed[i].charAt(0))
                    && !w[i].matches("(m|d|s)?ein(e|en|er|em|es)?"))) return false;
        }
        return true;
    }

    /** A German infinitive: written like one and known as a verb (not Boden, Segen). */
    private boolean germanVerb(String low) {
        if (!GermanVerbs.isInfinitive(low)) return false;
        if (GermanVerbs.isKnownForm(low)) return true;
        Dict.Entry e = deDict == null ? null : deDict.exact(low);
        List<Lookup.Sense> en = e == null ? null : e.targets.get(Lang.EN);
        return en != null && !en.isEmpty() && kind(en.get(0)).startsWith("verb");
    }

    /**
     * The Persian word is right as no verb (verlegen · embarrassed: خجالت زده): one of the dictionary's own words of
     * another kind, unless the dictionary knows the other translation as a verb; or listed by the service as a kind
     * that the other translation has and the dictionary knows for the typed word (شرمنده, an adjective). Or the
     * other translation is a pronoun (sein · his: او, not بودن).
     */
    private boolean noVerb(Lookup l, Lookup.Result r, Dict.Entry e, String main) {
        Lookup.Result o = other(l);
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        if (o == null || fa == null) return false;
        Dict.Entry oe = enDict == null || o.lang != Lang.EN ? null : enDict.exact(Text.clean(o.text).toLowerCase(Locale.ROOT));
        List<Lookup.Sense> own = oe == null ? null : oe.targets.get(Lang.FA);
        if (own != null && !own.isEmpty() && kind(own.get(0)).matches("pronoun|determiner")) return true;
        if (listedText(e.targets.get(o.lang), o.text)) return false;
        for (Lookup.Sense s : fa) if (!kind(s).startsWith("verb") && hasTerm(java.util.Collections.singletonList(s), main)) return true;
        String k = otherKind(l, e);
        if (k == null || k.startsWith("verb") || !listedAs(r.senses, main, k)) return false;
        for (Lookup.Sense s : fa) if (kind(s).equals(k)) return true;
        return false;
    }

    /**
     * Whether the dictionary's Persian word {@code first} belongs to the other translation on screen, better than the
     * service's word {@code main} does, which the typed word's entry lacks: the other word's own entry lists it
     * (Tisch · table: میز). When that entry has neither, the typed word's entry must have the other word, and the
     * Persian one as the first of the same kind (anziehen · put on: پوشیدن); an English word, which the service
     * translates straight into Persian, also the German one as the first (not fall · Sturz: پاییز).
     */
    private boolean goesWith(Lookup l, Dict.Entry e, String first, String main) {
        Lookup.Result o = other(l);
        if (o == null || Text.clean(o.text).isEmpty()) return true;
        Dict od = o.lang == Lang.EN ? enDict : deDict;
        String word = Text.clean(o.text), base = o.lang == Lang.EN ? EnglishVerbs.knownLemma(word) : GermanVerbs.knownLemma(word);
        List<Lookup.Sense> words = e.targets.get(o.lang), fa = e.targets.get(Lang.FA);
        // (muss: müssen)
        for (String w : base == null || base.equals(word) ? new String[]{word} : new String[]{word, base}) {
            Dict.Entry oe = od == null ? null : od.find(w);
            List<Lookup.Sense> list = oe == null ? null : oe.targets.get(Lang.FA);
            if (hasTerm(list, first)) return true;
            if (hasTerm(list, main) && (l.source != Lang.DE || sameMeaning(words, fa, list, w, main))) return false;
            if (words != null && fa != null) for (Lookup.Sense s : words)
                for (String t : l.source == Lang.DE || s.terms.isEmpty() ? s.terms : s.terms.subList(0, 1)) if (sameText(t, w))
                    for (Lookup.Sense p : fa) if (kind(p).equals(kind(s)) && !p.terms.isEmpty() && same(p.terms.get(0), first)) return true;
        }
        return false;
    }

    /**
     * Whether an English word's own Persian word may stand for the German word typed. Not when it belongs to another
     * meaning of the English word (Ufer · bank: بانک; dauern · last: آخرین; Etage · floor: کف): the German entry lists
     * the English word, and has Persian words of that kind, none of which is near it. When the two entries share
     * another word, that one is better than the first (bringen · take: بردن, not آوردن).
     */
    private static boolean sameMeaning(List<Lookup.Sense> words, List<Lookup.Sense> fa, List<Lookup.Sense> list, String word, String main) {
        // (Achtung · attention keeps توجه, which the entry has only as the call "Achtung!")
        if (words == null || fa == null || listed(fa, main)) return true;
        boolean other = false;
        for (Lookup.Sense s : words) {
            if (!listedText(java.util.Collections.singletonList(s), word)) continue;
            for (Lookup.Sense p : fa) if (kind(p).equals(kind(s)) && !p.terms.isEmpty()) {
                if (near(java.util.Collections.singletonList(p), main)) return true;
                for (String t : p.terms) if (hasTerm(list, t)) return true;
                other = true;
            }
        }
        return !other;
    }

    /** The Persian word is in the lists, written with or without its spaces (خجالت زده, خجالت‌زده). */
    private static boolean hasTerm(List<Lookup.Sense> senses, String term) {
        String k = faKey(term).replace(" ", "");
        if (senses != null) for (Lookup.Sense s : senses) for (String t : s.terms) if (faKey(t).replace(" ", "").equals(k)) return true;
        return false;
    }

    // ------------------------------------------------------------------ a poor Persian answer

    /** The dictionary entry of exactly the typed word (German or English), or null. */
    private Dict.Entry entry(Lookup l) {
        Dict d = l.source == Lang.DE ? deDict : l.source == Lang.EN ? enDict : null;
        // German in small letters is not the noun written with a capital when it is a word of its own: habe (a
        // form of haben) is not die Habe (possessions), gute not die Güte, waren not die Waren
        return d == null ? null : d.own(l.query, de);
    }

    /** A German word in small letters that is a word of its own: a verb form, or written so in the word list. */
    private boolean smallWord(String q) {
        if (q.isEmpty() || q.contains(" ") || !Character.isLowerCase(q.charAt(0))) return false;
        return GermanVerbs.isKnownForm(q) || de != null && de.known(q) && Character.isLowerCase(de.canonical(q).charAt(0));
    }

    /** The other translation (English for a German word, German for an English one), or null. */
    private static Lookup.Result other(Lookup l) {
        for (Lookup.Result x : l.results) if (x.lang != Lang.FA && x.lang != l.source) return x;
        return null;
    }

    /** The other translation's first word kind is a verb, or it gives no kinds. */
    /**
     * A German noun given a Persian verb: the dictionary's first Persian noun, else null; the same for an
     * adjective whose dictionary meanings are only adjectives (dicht → "close" · بستن: متراکم).
     */
    private String nounFor(Lookup l, Dict.Entry e, String main) {
        if (e == null || l.source != Lang.DE || !e.word.equalsIgnoreCase(Text.clean(l.query))
                || !PersianVerbs.isVerbInfinitive(main)) return null;
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        if (fa == null || fa.isEmpty()) return null;
        String k = germanNoun(l.query, e) ? "noun" : null;
        if (k == null) {
            for (Lookup.Sense s : fa) if (!kind(s).startsWith("adjective")) return null;
            k = "adjective";
        }
        if (listedAs(fa, main, k)) return null;
        for (Lookup.Sense s : fa) {
            if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith(k)) continue;
            for (String t : s.terms) if (!PersianVerbs.isVerbInfinitive(t)) return t;
        }
        return null;
    }

    private static boolean otherIsVerb(Lookup l, Dict.Entry e) {
        Lookup.Result o = other(l);
        // the kind its own word was given as (einen → "a", a determiner, though the service listed only "unite")
        String k = o == null || e == null ? null : otherKind(l, e);
        if (k != null) return k.startsWith("verb");
        return o == null || o.senses.isEmpty() || kind(o.senses.get(0)).startsWith("verb");
    }

    /** A sense's word kind in small letters; the service's "article" is the dictionary's "determiner". */
    private static String kind(Lookup.Sense s) {
        String k = s.pos == null ? "" : s.pos.trim().toLowerCase(Locale.ROOT);
        return k.equals("article") ? "determiner" : k;
    }

    /**
     * The word kinds the dictionary has Persian words for that the Persian answer lacks while the other
     * translation has them (gleich: adjective and adverb in English, none in Persian), in the other's order.
     */
    private static List<String> missingKinds(Lookup l, Lookup.Result r, Dict.Entry e) {
        List<String> out = new ArrayList<>();
        Lookup.Result o = other(l);
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        if (o == null || fa == null) return out;
        java.util.Set<String> has = new java.util.HashSet<>(), dict = new java.util.HashSet<>();
        for (Lookup.Sense s : r.senses) has.add(kind(s));
        for (Lookup.Sense s : fa) dict.add(kind(s));
        for (Lookup.Sense s : o.senses) {
            String k = kind(s);
            if (!k.isEmpty() && dict.contains(k) && !has.contains(k) && !out.contains(k)) out.add(k);
        }
        return out;
    }

    /** The Persian answer has no word kinds, or fewer than the word has (see {@link #missingKinds}). */
    private static boolean poor(Lookup l, Lookup.Result r, Dict.Entry e) {
        return r.senses.isEmpty() || !missingKinds(l, r, e).isEmpty();
    }

    /** Whether the other translation agrees with the dictionary: its word, or one of its words, is listed there. */
    private static boolean agrees(Lookup l, Dict.Entry e) {
        Lookup.Result o = other(l);
        List<Lookup.Sense> list = o == null ? null : e.targets.get(o.lang);
        if (list == null) return false;
        if (listedText(list, o.text)) return true;
        for (Lookup.Sense s : o.senses) for (String t : s.terms) if (listedText(list, t)) return true;
        return false;
    }

    /**
     * The Persian word translates the other translation's word, which the dictionary lists for the typed word
     * too (Leiter → manager → مدیر): a meaning of the word, kept.
     */
    private boolean throughOther(Lookup l, Dict.Entry e, String main) {
        Dict.Entry oe = otherEntry(l, e);
        return oe != null && listed(oe.targets.get(Lang.FA), main) && shared(l, e, main) == null;
    }

    /**
     * The dictionary's word for a Persian answer that went astray (see {@link #persian}): the word the other
     * translation's own entry shares with the typed word's (welche → which → که, "that", while both entries have
     * کدام; jeder → everyone → همه, both have هر کس), else the first of the kind the other translation was given
     * as, else the dictionary's first word.
     */
    private String dictWord(Lookup l, Dict.Entry e, List<Lookup.Sense> fa, String main) {
        String best = shared(l, e, main);
        if (best != null) return best;
        String k = otherKind(l, e);
        for (Lookup.Sense s : fa) {
            if (s.terms.isEmpty()) continue;
            if (best == null) best = s.terms.get(0);
            if (k != null && s.pos != null && s.pos.equalsIgnoreCase(k)) return s.terms.get(0);
        }
        return best;
    }

    /** The dictionary entry of the other translation's word, when the typed word's entry lists that word; or null. */
    private Dict.Entry otherEntry(Lookup l, Dict.Entry e) {
        Lookup.Result o = other(l);
        if (o == null || !listedText(e.targets.get(o.lang), o.text)) return null;
        Dict od = o.lang == Lang.EN ? enDict : o.lang == Lang.DE ? deDict : null;
        return od == null ? null : od.find(Text.clean(o.text));
    }

    /**
     * The Persian word went through the other translation (welche → which → که), whose own entry also has one of
     * the typed word's Persian words (کدام): that word, the meaning both share; else null.
     */
    private String shared(Lookup l, Dict.Entry e, String main) {
        Dict.Entry oe = otherEntry(l, e);
        List<Lookup.Sense> fa = e.targets.get(Lang.FA), ofa = oe == null ? null : oe.targets.get(Lang.FA);
        if (fa == null || ofa == null || !listed(ofa, main)) return null;
        for (Lookup.Sense s : fa) for (String t : s.terms) if (!same(t, main) && listed(ofa, t)) return t;
        return null;
    }

    /**
     * The service's Persian only spells the typed word in Persian letters (bit → بیت, the computer bit), a word
     * its own list lacks, while the list has the dictionary's words and the other translation is a word of the
     * dictionary entry itself (see {@link #persian}).
     */
    private static boolean strayed(Lookup l, Lookup.Result r, Dict.Entry e, String main) {
        Lookup.Result o = other(l);
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        if (o == null || r.senses.isEmpty() || fa == null || !listedText(e.targets.get(o.lang), o.text)
                || !soundsLike(main, Text.clean(l.query))) return false;
        for (Lookup.Sense s : fa) for (String t : s.terms) if (listed(r.senses, t)) return true;
        return false;
    }

    /** Persian written as a Latin word sounds, compared by consonants (بیت · bit; کنی · Kenny), two at least. */
    static boolean soundsLike(String fa, String latin) {
        String a = faSkeleton(fa), b = latinSkeleton(latin);
        return a.length() >= 2 && a.equals(b);
    }

    private static String faSkeleton(String fa) {
        String t = faKey(fa);
        if (t.isEmpty() || t.contains(" ")) return "";
        String from = "بپتطثسصجچحهخدذزضظرژشغقفکگلمن", to = "bpttsssjqhhkdzzzzrjsgkfkglmn";
        if (t.endsWith("ه")) t = t.substring(0, t.length() - 1);
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) {
            int i = from.indexOf(c);
            if (i >= 0) b.append(to.charAt(i));
            else if ("اویعءئ".indexOf(c) < 0) return "";
        }
        return collapse(b);
    }

    private static String latinSkeleton(String latin) {
        String t = latin.toLowerCase(Locale.ROOT).replace('q', 'k').replace("ph", "f").replace("ck", "k").replace("sh", "s")
                .replace("ch", "q").replace("th", "t").replace("kh", "k").replace("gh", "g").replace('x', 'k').replace('v', 'f');
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) {
            if ("aeiouyw".indexOf(c) >= 0) continue;
            if (c < 'a' || c > 'z') return "";
            b.append(c == 'c' ? 'k' : c);
        }
        return collapse(b);
    }

    private static String collapse(CharSequence s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) if (i == 0 || s.charAt(i) != s.charAt(i - 1)) b.append(s.charAt(i));
        return b.toString();
    }

    /**
     * The word kind the other translation was given as: the kind of its group that holds its word, else the
     * dictionary's kind of that word, else the first of its kinds whose words the dictionary lists.
     */
    private static String otherKind(Lookup l, Dict.Entry e) {
        Lookup.Result o = other(l);
        if (o == null) return null;
        for (Lookup.Sense s : o.senses) for (String t : s.terms) if (sameText(t, o.text) && !kind(s).isEmpty()) return kind(s);
        List<Lookup.Sense> list = e.targets.get(o.lang);
        if (list != null) for (Lookup.Sense s : list) for (String t : s.terms) if (sameText(t, o.text)) return kind(s);
        for (Lookup.Sense s : o.senses) for (String t : s.terms) if (listedText(list, t) && !kind(s).isEmpty()) return kind(s);
        return null;
    }

    /**
     * The Persian word kinds: when the service gave none, or fewer than the word has, the dictionary's Persian
     * words of each kind are added (merged with the service's, none twice), in the other translation's order of
     * kinds, so the Persian card lists meanings per word kind as the English one does. Otherwise as given.
     */
    private List<Lookup.Sense> persianSenses(Lookup l, Lookup.Result r) {
        Dict.Entry e = entry(l);
        List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
        if (fa == null || fa.isEmpty() || !poor(l, r, e)) return r.senses;
        List<String> add = new ArrayList<>();
        if (r.senses.isEmpty()) {
            // all the dictionary's kinds, those of the other translation first, in its order
            Lookup.Result o = other(l);
            if (o != null) for (Lookup.Sense s : o.senses) {
                String k = kind(s);
                for (Lookup.Sense d : fa) if (kind(d).equals(k) && !add.contains(k)) add.add(k);
            }
            for (Lookup.Sense d : fa) if (!add.contains(kind(d))) add.add(kind(d));
        } else add.addAll(missingKinds(l, r, e));
        List<Lookup.Sense> out = new ArrayList<>(r.senses);
        for (String k : add) {
            if (out.size() >= Services.MAX_SENSES) break;
            for (Lookup.Sense d : fa) {
                if (!kind(d).equals(k)) continue;
                List<String> terms = new ArrayList<>();
                for (String t : d.terms) if (!listed(out, t) && !terms.contains(t)) terms.add(t);
                if (!terms.isEmpty()) out.add(new Lookup.Sense(d.pos, terms));
                break;
            }
        }
        return out.size() == r.senses.size() ? r.senses : out;
    }

    /**
     * The word is one of the dictionary's Persian words, or one of them is a whole word of it or it a whole
     * word of one of them (نان and نان کوچک; برابر and برابر بودن).
     */
    private static boolean near(List<Lookup.Sense> fa, String main) {
        List<String> mw = words(main);
        for (Lookup.Sense s : fa) {
            for (String t : s.terms) {
                if (same(t, main)) return true;
                List<String> tw = words(t);
                String m = String.join(" ", mw), tt = String.join(" ", tw);
                if (!m.isEmpty() && !tt.isEmpty() && (tw.contains(m) || mw.contains(tt))) return true;
            }
        }
        return false;
    }

    private static List<String> words(String fa) {
        List<String> out = new ArrayList<>();
        for (String w : Text.unifyPersian(Text.clean(fa)).split("[\\s‌]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    /** English or German words compared: case, "to " and an article do not count. */
    private static boolean sameText(String a, String b) {
        return bare(a).equals(bare(b)) && !bare(a).isEmpty();
    }

    private static String bare(String s) {
        return Text.clean(s).toLowerCase(Locale.ROOT).replaceFirst("^(to|the|a|an|der|die|das) ", "");
    }

    private static boolean listedText(List<Lookup.Sense> senses, String term) {
        if (senses == null) return false;
        for (Lookup.Sense s : senses) for (String t : s.terms) if (sameText(t, term)) return true;
        return false;
    }

    /** "رانندگی کنید" → "رانندگی کردن", "برو" stays (no general rule for the stem). */
    static String infinitive(String fa) {
        String t = Text.clean(fa);
        String[][] endings = {{" کنید", " کردن"}, {" کن", " کردن"}, {" شوید", " شدن"}, {" شو", " شدن"}, {" دهید", " دادن"},
                {" بدهید", " دادن"}, {" بزنید", " زدن"}, {" بگیرید", " گرفتن"}};
        for (String[] e : endings) if (t.endsWith(e[0])) return t.substring(0, t.length() - e[0].length()) + e[1];
        return null;
    }

    private String cased(Lookup l, Lookup.Result r, String main) {
        String t = Text.clean(main);
        // a German noun the service wrote in small letters (نان → brot): with its capital
        if (r.lang == Lang.DE && !t.isEmpty() && !t.contains(" ") && Character.isLowerCase(t.charAt(0)) && nouns != null
                && de != null && nouns.exact(Compounds.capital(t)) != null && de.known(t)
                && Character.isUpperCase(de.canonical(t).charAt(0))) return Compounds.capital(t);
        if (t.isEmpty() || t.contains(" ") || !Character.isUpperCase(t.charAt(0))) return main;
        // the word typed with a capital in English is a name or the start of a sentence: kept
        if (l.source == Lang.EN && Character.isUpperCase(Text.clean(l.query).charAt(0))) return main;
        String low = t.toLowerCase(Locale.ROOT);
        String q = Text.clean(l.query);
        if (r.lang == Lang.EN) {
            // from a German common noun (Haus, Tisch) or a German word in small letters: not a name
            boolean common = l.source == Lang.DE && (Character.isLowerCase(q.charAt(0)) || nouns != null && nouns.exact(q) != null);
            return common && en != null && en.known(low) && !englishCapital(l, t, low) ? low : main;
        }
        if (r.lang == Lang.DE) {
            // the polite you is written with a capital: "sie" is she or they
            if (t.matches("Sie|Ihnen|Ihr(e[mnrs]?)?") && polite(l)) return main;
            // a noun of the service's own list (ground: noun "Boden"), before the same word small as another kind; else
            // of the dictionary's (shopping: Einkaufen; but today: heute, swim: schwimmen)
            Boolean noun0 = listedNoun(r.senses, t, low);
            Dict.Entry e = noun0 != null ? null : entry(l);
            Boolean noun1 = e == null ? noun0 : listedNoun(e.targets.get(Lang.DE), t, low);
            if (noun1 != null && noun1) return main;
            // a German word keeps its capital only as a noun (or a name: then the list does not have it small)
            boolean noun = nouns != null && nouns.exact(t) != null;
            // a verb's form for an English verb is no noun though the noun list has one so spelled (is → "Ist",
            // the rare noun das Ist; be → "Sein"): in small letters
            if (noun && l.source == Lang.EN && Character.isLowerCase(q.charAt(0)) && englishVerb(q) && !englishNoun(q, t)
                    && (GermanVerbs.isKnownForm(low) || germanVerb(low))) noun = false;
            // a word the noun list has (das Heute, das Du, das Jetzt) given as another kind: today → "Heute",
            // listed first as the adverb heute; تو → "Du" for the pronoun "you"
            if (noun && !low.equals(t) && (smallKind(l, r, t, low) || r.senses.isEmpty() && noun1 != null)) noun = false;
            boolean small = l.source == Lang.FA || l.source == Lang.EN && Character.isLowerCase(q.charAt(0));
            // (a noun form the noun list lacks: Worte, Kekse, which the word list has with their capital only)
            return !noun && small && de != null && de.known(low) && (noun0 != null || !Character.isUpperCase(de.canonical(low).charAt(0))) ? low : main;
        }
        return main;
    }

    /** The typed word is "you" or "your" (شما, مال شما), so a German Sie or Ihr is the polite form. */
    private static boolean polite(Lookup l) {
        String q = Text.clean(l.query).toLowerCase(Locale.ROOT);
        return l.source == Lang.EN ? q.matches("(.* )?(you|your|yours|yourself|yourselves)( .*)?") : (" " + faKey(q) + " ").contains(" شما ");
    }

    /** An English word that is written with its capital: I, a month, a language, God (the dictionary has it so). */
    private boolean englishCapital(Lookup l, String t, String low) {
        if (t.equals("I")) return true;
        Dict.Entry e = entry(l);
        if (e != null && e.targets.get(Lang.EN) != null) for (Lookup.Sense s : e.targets.get(Lang.EN))
            for (String x : s.terms) if (x.equalsIgnoreCase(t)) return x.equals(t);
        if (enDict != null && enDict.exact(t) != null) return enDict.exact(low) == null;
        return enDict != null && enDict.exact(low) == null && Character.isUpperCase(en.canonical(low).charAt(0));
    }

    /**
     * Whether the word groups have the German word first as a noun with its capital (TRUE), or first in small
     * letters (FALSE: today, heute before das Heute); null when they do not have it.
     */
    private static Boolean listedNoun(List<Lookup.Sense> senses, String t, String low) {
        if (senses != null) for (Lookup.Sense s : senses)
            for (String x : s.terms) {
                String c = Text.clean(x);
                if (c.equals(t) && MeaningSource.coarse(s.pos).equals("noun")) return true;
                if (c.equals(low)) return false;
            }
        return null;
    }

    /**
     * The English word is a noun of the dictionary itself, not only a verb's form (meeting, shopping; not being), or
     * the dictionary has the German noun {@code t} for it (lie: Lüge).
     */
    private boolean englishNoun(String q, String t) {
        Dict.Entry e = enDict == null ? null : enDict.own(Text.clean(q).toLowerCase(Locale.ROOT), null);
        List<Lookup.Sense> d = e == null ? null : e.targets.get(Lang.DE);
        if (d == null || d.isEmpty()) return false;
        for (Lookup.Sense s : d) if (kind(s).startsWith("noun") && s.terms.contains(t)) return true;
        return MeaningSource.coarse(d.get(0).pos).equals("noun");
    }

    /**
     * Whether a German word with a capital is meant in small letters: the service's German groups list it small
     * as another kind before any noun (today: adverb heute, then noun Heute); or, with no groups (from Persian),
     * the dictionary has it small as the kind the English translation was given as (you: pronoun du; now: jetzt),
     * or, the English giving no kind, small and not as a noun, and not with a capital.
     */
    private boolean smallKind(Lookup l, Lookup.Result r, String t, String low) {
        if (!r.senses.isEmpty()) {
            for (Lookup.Sense s : r.senses)
                for (String x : s.terms) {
                    String c = Text.clean(x);
                    if (c.equals(t)) return false;
                    if (c.equals(low)) return !MeaningSource.coarse(s.pos).equals("noun");
                }
            return false;
        }
        if (l.source != Lang.FA || deDict == null) return false;
        Dict.Entry small = deDict.exact(low);
        List<Lookup.Sense> en = small == null ? null : small.targets.get(Lang.EN);
        if (en == null || en.isEmpty()) return false;
        Lookup.Result o = l.result(Lang.EN);
        if (o != null && !o.senses.isEmpty()) {
            String k = null;
            for (Lookup.Sense s : o.senses) for (String x : s.terms) if (k == null && sameText(x, o.text)) k = MeaningSource.coarse(s.pos);
            if (k == null || k.equals("noun")) return false;
            for (Lookup.Sense s : en) if (MeaningSource.coarse(s.pos).equals(k)) return true;
            return false;
        }
        return !MeaningSource.coarse(en.get(0).pos).equals("noun") && deDict.exact(t) == null;
    }

    /** A Persian infinitive (رفتن، خوردن), not a noun that only ends in ن (جریان، نردبان). */
    private static boolean infinitive(Lookup.Sense s, String t) {
        return (t.endsWith("دن") || t.endsWith("تن")) && (s.pos == null || s.pos.toLowerCase(Locale.ROOT).startsWith("verb"));
    }

    /** Whether the service's English answer is the dictionary entry's first English word (the same meaning). */
    private static boolean sameEnglish(Lookup l, Dict.Entry e) {
        Lookup.Result en = l.result(Lang.EN);
        List<Lookup.Sense> s = e.targets.get(Lang.EN);
        return en != null && s != null && !s.isEmpty() && !s.get(0).terms.isEmpty()
                && Text.clean(en.text).equalsIgnoreCase(Text.clean(s.get(0).terms.get(0)));
    }

    /** A German verb (small letters, …n) whose dictionary meanings start with a verb. */
    private static boolean germanVerb(String query, List<Lookup.Sense> fa) {
        String q = Text.clean(query);
        return !q.isEmpty() && Character.isLowerCase(q.charAt(0)) && q.endsWith("n")
                && fa.get(0).pos != null && fa.get(0).pos.toLowerCase(Locale.ROOT).startsWith("verb");
    }

    /** A German noun: written with a capital, known as a noun, or the dictionary's first meaning is a noun. */
    private boolean germanNoun(String query, Dict.Entry e) {
        String q = Text.clean(query);
        if (q.isEmpty() || q.contains(" ")) return false;
        if (Character.isUpperCase(q.charAt(0)) || nouns != null && nouns.exact(q) != null) return true;
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        return fa != null && !fa.isEmpty() && fa.get(0).pos != null && fa.get(0).pos.toLowerCase(Locale.ROOT).startsWith("noun");
    }

    /** See {@link #persian}: the word of kind {@code k} for a main word not listed as one, or null. */
    private static String ofKind(List<Lookup.Sense> dict, List<Lookup.Sense> service, String main, String k) {
        if (dict == null || dict.isEmpty() || !kind(dict.get(0)).equals(k) || listedAs(dict, main, k)) return null;
        List<Lookup.Sense> mine = new ArrayList<>();
        for (Lookup.Sense s : service) if (kind(s).equals(k) && !s.terms.isEmpty()) mine.add(s);
        if (mine.isEmpty() || listed(mine, main)) return null;
        // of another kind: a verb form for a noun (start → شروع کنید), no verb for a verb (miss → خانم), or listed
        // by the service as another kind
        boolean verb = persianInfinitive(main) != null || infinitive(main) != null || PersianVerbs.isVerbInfinitive(main);
        if ((k.equals("verb") ? !verb : verb) || listedOtherKind(service, main, k)) {
            for (Lookup.Sense d : dict) {
                if (!kind(d).equals(k)) continue;
                for (String t : d.terms) if (listed(mine, t)) return t;
            }
            return mine.get(0).terms.get(0);
        }
        // a word none of the lists has, while the service lists the dictionary's first word (already → در حال
        // حاضر, "at present", the service listing قبلا): that word
        String first = dict.get(0).terms.isEmpty() ? null : dict.get(0).terms.get(0);
        if (first != null && !listed(service, main) && !listed(dict, main) && listed(mine, first)) return first;
        return null;
    }

    private static boolean listedAs(List<Lookup.Sense> senses, String term, String kind) {
        for (Lookup.Sense s : senses) {
            if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith(kind)) continue;
            for (String t : s.terms) if (same(t, term)) return true;
        }
        return false;
    }

    /** For an English word: the Persian term is listed under the kind the dictionary's German meanings begin with. */
    private static boolean firstKind(Lookup l, Dict.Entry e, List<Lookup.Sense> fa, String term) {
        List<Lookup.Sense> de = l.source != Lang.EN ? null : e.targets.get(Lang.DE);
        return de != null && !de.isEmpty() && major(MeaningSource.coarse(de.get(0).pos)) && listedAs(fa, term, kind(de.get(0)));
    }

    /** The term is listed in senses of a kind other than {@code kind} ("verb", compared as {@link #kind}). */
    private static boolean listedOtherKind(List<Lookup.Sense> senses, String term, String kind) {
        for (Lookup.Sense s : senses) {
            if (kind(s).equals(kind)) continue;
            for (String t : s.terms) if (same(t, term)) return true;
        }
        return false;
    }

    /** The term is the first word of one of the senses (each kind's main word). */
    private static boolean leads(List<Lookup.Sense> senses, String term) {
        if (senses == null) return false;
        for (Lookup.Sense s : senses) if (!s.terms.isEmpty() && same(s.terms.get(0), term)) return true;
        return false;
    }

    private static boolean listed(List<Lookup.Sense> senses, String term) {
        if (senses == null) return false;
        for (Lookup.Sense s : senses) for (String t : s.terms) if (same(t, term)) return true;
        return false;
    }

    private static boolean same(String a, String b) {
        return faKey(a).equals(faKey(b));
    }

    /**
     * Persian compared as written by hand or by the service: without short vowels and tanwin (قبلاً · قبلا), alef
     * madda as alef (آغاز · اغاز), a half space as a space (می‌رود · می رود), Arabic ی and ک as Persian.
     */
    static String faKey(String s) {
        String t = Text.unifyPersian(Text.clean(s == null ? "" : s));
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) {
            if (c >= 0x064B && c <= 0x065F || c == 0x0670) continue;
            b.append(c == 'آ' || c == 'أ' || c == 'إ' ? 'ا' : c == PersianVerbs.Z.charAt(0) ? ' ' : c);
        }
        return b.toString().replaceAll(" +", " ").trim();
    }
}
