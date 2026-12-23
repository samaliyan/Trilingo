package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which word a German word typed in small letters is, when the same letters are a noun and a small word: many learners
 * type everything small. "wand" is die Wand, not the past of winden; "stand" is the past of stehen, not der Stand. The
 * one place that decides it, for the typed word (see {@link Resolver#prepare}), the built-in dictionary's answer, the
 * service's ({@link Engine}, {@link Polish}) and the suggestions; it also names the other of the two words, which the
 * page offers. A capital always means the noun. Pure Java.
 * <p>
 * The noun is a word as it stands, the verb's form is only one of many (whoever wants the verb mostly types its
 * infinitive): so the noun is meant unless the form is the far more common word (the rule, {@link Resolver#kindOfSmall}),
 * and where counting letters misleads, unless a list below says so. Words that are two words by their capital
 * ({@link SameLetters}: essen and Essen) are taken as they are typed, but for those of the list NOUN.
 */
final class SmallNouns {
    private final Resolver r;

    SmallNouns(Resolver r) {
        this.r = r;
    }

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }

    /**
     * The noun all the same, found by reading every word the rule takes for the small one: the noun is learned early
     * (die Rede, das Verbot, die Träne, die Taube) and the verb's form is one of books (schloss, riss, stahl).
     */
    private static final Set<String> NOUN = set("rede folge schloss verdienst stahl schütze zwang riss strich biss floh trieb schwamm "
            + "ritt maß pfiff bissen wende rast bremse hupe sperre verbot träne funke scheide matte taube ebene erwachsene erwachsener "
            + "verwandte verletzte note rippe maler halter grille falte speise krähe jugendliche prominente fortgeschrittene alleinerziehende "
            // plurals: everyday ones beside a verb about as common, or beside the adjective they are made of
            + "beweise berge grüße küsse scheine sprachen wiesen verhöre verwandten platten ebenen erwachsenen verletzten feigen lichter "
            + "tauben schalen matten vereine uniformen stiere "
            // these have a small word of their own in the dictionary, which hardly anybody looks up (licht: sparse;
            // kraft: by virtue of; regen: to move; schal: stale; ei: oh; mensch: gosh; daten: to go out with)
            + "licht kraft regen schal gen kapital uniform rücken haken knoten streifen posten fetzen schuld not mittel viertel abkommen anliegen "
            + "schmerzen ober mensch ei daten rahmen stier terminal medium senior link power "
            + "andenken krach waise vanille kardinal "
            // or which is the word of a later level (klasse: great; wagen: to dare; rasen: to speed; ehe: before)
            + "klasse wagen laden husten unternehmen schulden vergnügen wiedersehen versehen tropfen rasen schrecken lokal ehe weise "
            // people whose name says more than its adjective (acquaintance, fiancée; not obdachlose: homeless)
            + "bekannte verlobte geliebte "
            // and their plurals beside a verb few know (tränen: to water; quellen: to swell; zeugen: to father)
            + "diamanten perlen ketten quellen tränen funken zeugen mauern schultern federn betten listen krallen schichten reihen "
            + "herzen bomben rippen schlagzeilen");

    /**
     * The small word all the same, found by reading every word the rule takes for the noun: what everybody says (ich
     * glaube, schau mal, fang an, ich wiege 60 Kilo, ich buche) beside a noun of books or none (der Fang, der Greif, die
     * Bete), an infinitive (heulen), an adjective with its ending (blonde, mobile).
     */
    private static final Set<String> SMALL = set("glaube schau fang steig greif blas lauf bete wiege buche heulen aufspüren rauschen "
            + "staunen röntgen nachsitzen bedacht mobile blonde menschliches weiche "
            // plurals of nouns that are first of all a small word (mitten in der Nacht, grade, ich schätze, die Tür streichen)
            + "mitten grade schätze male schlucke strecken schwächen plagen taufen fluten sonnen mühen garden");

    /**
     * The noun a word typed in small letters is ("wand" → Wand, "tage" → Tage), or null: it stays the small word
     * (stand, habe, essen), it is no noun, or the lists do not say (then the service's answer does, see
     * {@link Polish}).
     */
    String noun(String typed) {
        String q = Text.clean(typed == null ? "" : typed);
        if (r.deDict == null || r.nouns == null || !q.matches("[a-zäöüß]{2,}") || SMALL.contains(q)) return null;
        if (SameLetters.two(q) && !NOUN.contains(q)) return null;
        String c = Compounds.capital(q);
        Dict.Entry n = r.deDict.exact(c);
        if (n == null) return plural(q, c) || NOUN.contains(q) && r.nouns.exact(c) != null ? c : null;
        if (!Resolver.hasKind(n, "noun")) return null;
        if (NOUN.contains(q)) return c;
        return r.deDict.exact(q) == null && "noun".equals(kind(q, n, entry(r.verbReading(q)), entry(r.adjectiveBase(q)))) ? c : null;
    }

    /**
     * A name or a word with a mark or more capitals that the dictionary writes only with its capital (deutschland →
     * Deutschland, café → Café, e-mail → E-Mail, wc → WC), or null.
     */
    String name(String typed) {
        String q = Text.clean(typed == null ? "" : typed);
        if (r.deDict == null || q.length() < 2 || q.contains(" ") || !q.equals(q.toLowerCase(Locale.GERMAN)) || SMALL.contains(q)
                || r.deDict.exact(q) != null) return null;
        Dict.Entry e = r.deDict.find(q);
        if (e == null || !e.word.equalsIgnoreCase(q) || r.verbReading(q) != null || r.adjectiveBase(q) != null) return null;
        // (any other noun is for noun() to decide)
        return Resolver.hasKind(e, "proper noun") || !q.matches("[a-zäöüß]+") || !e.word.equals(Compounds.capital(q)) ? e.word : null;
    }

    /** Whether the small word is meant though the word list writes these letters with a capital (blas: of blasen, not der Blas). */
    boolean staysSmall(String typed) {
        return SMALL.contains(Text.clean(typed == null ? "" : typed));
    }

    /**
     * Whether an answer kept for this word in small letters is one of an older version, for the verb or adjective the
     * letters are a form of, where the noun is meant now (wand: of winden; not haus, whose answer was the noun's).
     */
    boolean keptAsForm(String kept) {
        String q = Text.clean(kept == null ? "" : kept);
        return noun(q) != null && r.deDict.exact(q) == null && (r.verbReading(q) != null || r.adjectiveBase(q) != null);
    }

    /** Whether a word in small letters is an entry of its own though typing it means the noun (rücken: to move). */
    boolean ownReading(String word) {
        String q = Text.clean(word == null ? "" : word);
        return noun(q) != null && r.deDict.exact(q) != null;
    }

    /**
     * The noun the service read a small word as, where the lists do not say: it names the noun as its dictionary form
     * ({@code base}: Kante for "kante") and gives nouns as its meanings, and the dictionary knows no verb nor adjective
     * with these letters. Null: it stays as it is (habe, whose base the service calls Habe).
     */
    String read(String typed, String base, boolean nounMeanings) {
        String q = Text.clean(typed == null ? "" : typed), b = Text.clean(base == null ? "" : base);
        if (!nounMeanings || r.deDict == null || r.nouns == null || !q.matches("[a-zäöüß]{3,}") || SameLetters.two(q) || SMALL.contains(q)) return null;
        String c = Compounds.capital(q);
        if (r.nouns.exact(c) == null || !b.equals(c) && !r.nouns.singulars(c).contains(b)) return null;
        String irregular = GermanVerbs.knownLemma(q);
        return r.deDict.exact(q) == null && r.verbReading(q) == null && r.adjectiveBase(q) == null && irregular == null ? c : null;
    }

    private Dict.Entry entry(String word) {
        return word == null ? null : r.deDict.exact(word);
    }

    /** What a small word is that has no entry of its own but the noun {@code noun}: "noun", "verb" or "adjective". */
    String kind(String q, Dict.Entry noun, Dict.Entry verb, Dict.Entry adj) {
        if (NOUN.contains(q)) return "noun";
        if (SMALL.contains(q)) return verb != null ? "verb" : adj != null ? "adjective" : "noun";
        return r.kindOfSmall(q, noun, verb, adj);
    }

    /**
     * The plural of a noun of the dictionary, where the small word is no form of a word of the dictionary, or only of a
     * verb clearly rarer than the noun (tage: die Tage, not tagen; träume: die Träume; but spiele stays: ich spiele).
     */
    private boolean plural(String q, String c) {
        Dict.Entry one = singular(c);
        if (one == null) return false;
        if (NOUN.contains(q)) return true;
        if (r.deDict.exact(q) != null) return false;
        if (r.adjectiveBase(q) != null) return false;
        Dict.Entry verb = entry(r.verbReading(q));
        return verb == null || one.rank * 3 < verb.rank * 2;
    }

    /** The commonest noun of the dictionary whose plural is {@code plural}, or null. */
    private Dict.Entry singular(String plural) {
        Dict.Entry best = null;
        for (String s : r.nouns.singulars(plural)) {
            Dict.Entry e = r.deDict.exact(s);
            if (e != null && Resolver.hasKind(e, "noun") && (best == null || e.rank < best.rank)) best = e;
        }
        return best;
    }

    // ------------------------------------------------------------------ the other of the two words

    /**
     * Words the line is not shown for, found by reading them all: hardly anybody needs them (small letters: verbs and
     * adjectives beside their noun; with a capital: nouns beside their small word). Of a verb's noun (das Lachen) and
     * a noun made of an adjective (der Weiße) nothing is said that the small word does not say already.
     */
    private static final Set<String> RARE = set("tagen erden not herzen haaren bomben heiligen zeugen ketten quellen reihen schiffen spitzen "
            + "preisen krallen schichten listen schlagzeilen funken tränen perlen rippen sinnen unterliegen abkommen andenken nahen "
            + "engen weiten frischen rahmen daten mensch ei licht uniform kapital mittel viertel gen schal power terminal stier medium senior link "
            + "ober kraft regen bang jenseits briefen diamanten federn mauern betten schultern anliegen "
            + "Habe Hast Aus Nichts Muss Lose Selbst Unter Male Erste Dritte Beste Alte Alt Fort Tief Jenseits Sowieso Näher Bleibe Gegenüber "
            + "Leisten Fang Wart Steig Schwere Melde Führe Normale Heil Nix Bete Füllen Lade Wehe Schneide Bot Reif Schenke Wuchs "
            + "Blonde Platt Greif Lache Borg Sang Weiche Bedacht Log Fraß Mithilfe Fix Jade Leiste Eigen Kotze Fülle Mobile Spare "
            + "Ahne Blas Rechte Scheiße Erden Heiraten Foltern Nachfragen Dauern Breiten Tiefen Fernen Schauen Buchen Scheiden Engen Weiten");

    /** No form of the small word they look like (Meister: not of meist), or of one nobody would think of (ihr last). */
    private static final Set<String> NO_FORM = set("meister schaden halter maler bäcker klassen note noten orangen jaden last");

    /** Nouns spelled as an infinitive that say more than the verb: das Essen (food), der Wagen (car), die Kosten. */
    private static final Set<String> OWN_NOUN = set("morgen wissen leben essen treffen wagen gefallen schulden schreiben vertrauen laden "
            + "überleben vergnügen fernsehen unternehmen versprechen leiden verhalten nutzen kosten verlangen schweigen benehmen graben "
            + "versehen bedenken vorhaben tropfen versagen vorgehen auftreten rasen schrecken husten vorkommen beben posten "
            + "wiedersehen ansehen fetzen rücken schmerzen haken knoten streifen");

    /** An order without its ending (spiel!) is only said of everyday verbs, and a form of a verb rarer than this by few. */
    private static final int ORDER = 1000, KNOWN = 6500;

    /** What the other word with the same letters is, for the line on the page that names it. */
    enum Kind { PAST, FORM, VERB, ADJECTIVE, WORD, NOUN, PLURAL }

    /** The other word with the letters of a German word: a tap on its line opens it. */
    static final class Other {
        final Kind kind;
        /**
         * The word named, which a tap opens: the infinitive (winden), the noun (Stand; for a plural its singular: fragen,
         * die Frage, a word the dictionary has), the small word itself.
         */
        final String word;
        /** The noun's article ("der"), else "". */
        final String article;
        /** Its first meaning in the learner's language of explanations ("to wind"), or "" (not in the dictionary). */
        final String meaning;

        Other(Kind kind, String word, String article, String meaning) {
            this.kind = kind;
            this.word = word;
            this.article = article;
            this.meaning = meaning;
        }

        /** "der Stand (stand)", the meaning kept together whatever its direction. */
        String shown() {
            String w = article.isEmpty() ? word : article + " " + word;
            return meaning.isEmpty() ? w : w + " (\u2068" + meaning + "\u2069)";
        }
    }

    /**
     * The other word with the letters of the German word on screen: for a noun the verb or adjective its small letters
     * are a form of (Wand: the past of winden) or are themselves (Essen: essen), for a small word the noun (stand: der
     * Stand; spiele: the plural of das Spiel). Null when there is none, or one nobody needs. {@code explain}: the
     * language of its meaning.
     */
    Other other(String query, Lang explain) {
        String w = Text.clean(query == null ? "" : query);
        if (r.deDict == null || r.nouns == null || !w.matches("[A-ZÄÖÜa-zäöüß][a-zäöüß]+")) return null;
        String q = w.substring(0, 1).toLowerCase(Locale.GERMAN) + w.substring(1);
        return q.equals(w) ? nounOf(w, explain) : smallOf(w, q, explain);
    }

    private Other smallOf(String noun, String q, Lang explain) {
        Dict.Entry n = r.deDict.exact(noun);
        if (n != null ? !Resolver.hasKind(n, "noun") : singular(noun) == null) return null;
        Dict.Entry own = r.deDict.exact(q);
        if (own != null) {
            String pos = own.targets.get(Lang.EN).get(0).pos;
            return RARE.contains(q) ? null : new Other(pos.equals("verb") ? Kind.VERB : pos.equals("adjective") ? Kind.ADJECTIVE : Kind.WORD,
                    q, "", meaning(own, pos, explain));
        }
        if (NO_FORM.contains(q)) return null;
        String v = r.verbReading(q), a = r.adjectiveBase(q);
        Dict.Entry verb = entry(v), adj = entry(a);
        Kind form = verb == null || RARE.contains(v) ? null : form(v, q, verb.rank);
        if (adj != null && Resolver.hasKind(adj, "adjective") && !RARE.contains(a) && (form == null || adj.rank < verb.rank))
            return new Other(Kind.FORM, a, "", meaning(adj, "adjective", explain));
        return form == null ? null : new Other(form, v, "", meaning(verb, "verb", explain));
    }

    private Other nounOf(String q, Lang explain) {
        String c = Compounds.capital(q);
        Dict.Entry n = r.deDict.exact(c);
        if (RARE.contains(c) || GermanVerbs.isInfinitive(q) && n != null && !OWN_NOUN.contains(q)) return null;
        // (an older version kept "haus": that is das Haus itself, no other word)
        if (r.deDict.exact(q) == null && noun(q) != null) return null;
        Dict.Entry one = n != null ? n : singular(c);
        Nouns.Info i = one == null || RARE.contains(one.word) || !Resolver.hasKind(one, "noun") ? null : r.nouns.exact(one.word);
        // (weißer: der Weiße, but "ein Weißer")
        if (i == null || n != null && r.deDict.exact(q) == null && (q.endsWith("er") || q.endsWith("es")) && r.adjectiveBase(q) != null) return null;
        return new Other(n != null ? Kind.NOUN : Kind.PLURAL, one.word, i.articles(), meaning(one, "noun", explain));
    }

    /** What form of the verb it is: PAST when it is one of its simple past only (wand), FORM, or null: none worth naming. */
    private static Kind form(String verb, String form, int rank) {
        Conjugation c = GermanVerbs.conjugate(verb);
        boolean past = false, order = false, other = false;
        if (c != null) for (Conjugation.Tense x : c.tenses) for (String f : x.forms) {
            if (!f.equals(form)) continue;
            if (x.name.equals("Simple past")) past = true;
            else if (x.imperative()) order = true;
            else other = true;
        }
        if (c != null) for (Conjugation.Info i : c.info) other |= i.label.equals("Participle") && i.value.equals(form);
        if (past && !other) return Kind.PAST;
        return (other || past) && rank < KNOWN || order && rank < ORDER ? Kind.FORM : null;
    }

    private static final Set<String> NO_TO = set("must can could should may might would");

    /** The first meaning of the entry's word kind, an English verb with its "to" (to ask; not "to must", "to was"); "" for none. */
    private static String meaning(Dict.Entry e, String pos, Lang explain) {
        List<Lookup.Sense> all = e.targets.get(explain);
        if (all != null) for (Lookup.Sense s : all) {
            if (!s.pos.equals(pos)) continue;
            String m = s.terms.get(0);
            return explain == Lang.EN && pos.equals("verb") && GermanVerbs.isInfinitive(e.word) && !NO_TO.contains(m)
                    ? "to " + m : m;
        }
        return "";
    }
}
