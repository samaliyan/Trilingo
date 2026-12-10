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
    }

    Lookup apply(Lookup l) {
        if (l == null || l.results.isEmpty()) return l;
        String q = Text.clean(l.query);
        boolean word = !q.isEmpty() && q.split(" ").length <= 3;
        if (!word) return l;
        Lookup read = baseForm(notTheNoun(l));
        boolean changed = read != l;
        l = read;
        // English and German first: the Persian is checked against the other translation as it will be shown
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : l.results) {
            if (r.lang == Lang.FA) {
                rs.add(r);
                continue;
            }
            Lookup.Result x = homograph(l, r);
            if (x == r) x = untranslated(l, r);
            if (x == r) x = germanInfinitive(l, r);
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
            Lookup.Result h = homograph(mid, r);
            if (h == r) h = persianInfinitive(mid, r);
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
        return changed ? new Lookup(l.query, l.source, out, l.service, l.time, l.suggestion, l.baseForm, l.sense) : l;
    }

    /**
     * A German word in small letters the service read as the noun written with a capital: its word kinds are
     * the noun's (habe → "have", but listed as noun: possessions, the meaning of die Habe; gute → good, listed
     * as die Güte; macht → "might", die Macht). The noun's word kinds are dropped and the word's own dictionary
     * form named (haben, gut, machen) with its meanings; a translation that was the noun's (might) becomes the
     * dictionary form's (make · درست کردن).
     */
    private Lookup notTheNoun(Lookup l) {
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
        if (PersianVerbs.isVerbInfinitive(main) || PersianVerbs.isInfinitive(main) || !actsAsVerb(other(l))) return r;
        String inf = persianInfinitive(main);
        if (inf == null) return r;
        Dict.Entry e = null;
        if (l.source == Lang.DE && deDict != null) {
            String base = germanVerbBase(l, q);
            if (base == null) return r;
            e = deDict.exact(base);
        } else if (l.source == Lang.EN && enDict != null) {
            String low = q.toLowerCase(Locale.ROOT);
            // a form (is → است, am → هستم) is translated as the form; only the dictionary form as the infinitive
            if (EnglishVerbs.knownLemma(low) != null || !low.equals(EnglishVerbs.lemma(low))) return r;
            e = enDict.own(q, null);
            List<Lookup.Sense> fa = e == null ? null : e.targets.get(Lang.FA);
            if (fa == null || fa.isEmpty() || !MeaningSource.coarse(fa.get(0).pos).equals("verb")) return r;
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
        boolean form = l.source == Lang.DE && (!englishBase(other(l)) || duImperative(q) && persianOrder(main));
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

    private String persian(Lookup l, Lookup.Result r, String main) {
        // the dictionary's first meaning, when the service lists it too but put another one first
        Dict.Entry e = entry(l);
        if (e != null) {
            List<Lookup.Sense> fa = e.targets.get(Lang.FA);
            String first = fa == null || fa.isEmpty() || fa.get(0).terms.isEmpty() ? null : fa.get(0).terms.get(0);
            // no Persian at all (des → "des"): the dictionary's word
            if (first != null && !Text.hasPersian(main) && !listed(r.senses, main)) main = first;
            if (first != null && !same(first, main) && !listed(fa, main)
                    // the service lists the dictionary's word too; or it gave no list at all and its word is an
                    // order (go → برو), or German went through English and lost its meaning: a verb (anziehen →
                    // put on → قرار دادن), or a word whose English is the dictionary's too (Tisch → table → جدول).
                    // Otherwise the service's word stays: the dictionary's first word may be another meaning
                    // (Termin → appointment → قرار ملاقات, not the date خرما; Strom → electricity → برق, not جریان).
                    && (listed(r.senses, first) || r.senses.isEmpty() && (infinitive(fa.get(0), first) && !main.endsWith("ن")
                    || l.source == Lang.DE && (germanVerb(l.query, fa) || sameEnglish(l, e))))) main = first;
            // A poor Persian answer (no word kinds, or fewer than the other translation has) whose word is none
            // of the dictionary's, while the other translation agrees with the dictionary: the service went
            // astray (gleich → حتی, "even"; its English "same · like · immediately" is the dictionary's gleich).
            // The dictionary's word of the kind the other translation was given as (adjective: یکسان).
            // A word the dictionary has, or one of its words is part of (Brötchen → نان: نان کوچک), stays; so
            // does a word the service's own Persian list has (that list only lacks a kind, see persianSenses).
            if (fa != null && !fa.isEmpty() && poor(l, r, e) && !listed(r.senses, main) && !near(fa, main) && agrees(l, e)
                    && !throughOther(l, e, main)) {
                String k = otherKind(l, e);
                String best = null;
                for (Lookup.Sense s : fa) {
                    if (s.terms.isEmpty()) continue;
                    if (best == null) best = s.terms.get(0);
                    if (k != null && s.pos != null && s.pos.equalsIgnoreCase(k)) {
                        best = s.terms.get(0);
                        break;
                    }
                }
                if (best != null) main = best;
            }
            // The Persian word is the dictionary's word of another kind than the other translation was given as
            // (einen → "a", a determiner, but Persian متحد کردن, the dictionary's verb "unite"): the dictionary's
            // word of the other translation's kind (یک)
            String k = fa == null ? null : otherKind(l, e);
            if (k != null && !listedAs(fa, main, k) && listedOtherKind(fa, main, k)) {
                for (Lookup.Sense s : fa) {
                    if (kind(s).equals(k) && !s.terms.isEmpty()) {
                        main = s.terms.get(0);
                        break;
                    }
                }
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
                && !(listed(e.targets.get(Lang.FA), main) && !otherIsVerb(l, e))) {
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
        boolean dictWord = dictFa != null && listedOtherKind(dictFa, main, "verb") && !listedAs(dictFa, main, "verb");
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
                return noun != null ? noun : inf;
            }
        }
        return main;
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
    /** A German noun given a Persian verb: the dictionary's first Persian noun, else null. */
    private String nounFor(Lookup l, Dict.Entry e, String main) {
        if (e == null || l.source != Lang.DE || !e.word.equalsIgnoreCase(Text.clean(l.query)) || !germanNoun(l.query, e)
                || !PersianVerbs.isVerbInfinitive(main)) return null;
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        if (fa == null || listedAs(fa, main, "noun")) return null;
        for (Lookup.Sense s : fa) {
            if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith("noun")) continue;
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
        Lookup.Result o = other(l);
        if (o == null || !listedText(e.targets.get(o.lang), o.text)) return false;
        Dict od = o.lang == Lang.EN ? enDict : o.lang == Lang.DE ? deDict : null;
        Dict.Entry oe = od == null ? null : od.find(Text.clean(o.text));
        return oe != null && listed(oe.targets.get(Lang.FA), main);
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
            return common && en != null && en.known(low) ? low : main;
        }
        if (r.lang == Lang.DE) {
            // a German word keeps its capital only as a noun (or a name: then the list does not have it small)
            boolean noun = nouns != null && nouns.exact(t) != null;
            // a verb's form for an English verb is no noun though the noun list has one so spelled (is → "Ist",
            // the rare noun das Ist; be → "Sein"): in small letters
            if (noun && l.source == Lang.EN && Character.isLowerCase(q.charAt(0)) && englishVerb(q)
                    && (EnglishVerbs.knownLemma(q) != null && GermanVerbs.isKnownForm(low) || GermanVerbs.isInfinitive(low))) noun = false;
            boolean small = l.source == Lang.FA || l.source == Lang.EN && Character.isLowerCase(q.charAt(0));
            return !noun && small && de != null && de.known(low) ? low : main;
        }
        return main;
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

    private static boolean listedAs(List<Lookup.Sense> senses, String term, String kind) {
        for (Lookup.Sense s : senses) {
            if (s.pos == null || !s.pos.toLowerCase(Locale.ROOT).startsWith(kind)) continue;
            for (String t : s.terms) if (same(t, term)) return true;
        }
        return false;
    }

    /** The term is listed in senses of a kind other than {@code kind} ("verb", compared as {@link #kind}). */
    private static boolean listedOtherKind(List<Lookup.Sense> senses, String term, String kind) {
        for (Lookup.Sense s : senses) {
            if (kind(s).equals(kind)) continue;
            for (String t : s.terms) if (same(t, term)) return true;
        }
        return false;
    }

    private static boolean listed(List<Lookup.Sense> senses, String term) {
        if (senses == null) return false;
        for (Lookup.Sense s : senses) for (String t : s.terms) if (same(t, term)) return true;
        return false;
    }

    private static boolean same(String a, String b) {
        return Text.unifyPersian(Text.clean(a)).equals(Text.unifyPersian(Text.clean(b)));
    }
}
