package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The article and adjective of a German noun in the case the sentence needs, the mistakes LanguageTool misses
 * most (Ich sehe der Mann, mit der Bus, Ich habe ein Hund, ein schöne Haus). A noun phrase is an article, up to
 * two adjectives and a noun whose gender the built-in noun list knows (one gender only). Its case comes from
 * what is sure:
 * <ul>
 * <li>a preposition with one case (mit dem, für den), or in, an, auf … with a verb of being somewhere (wohnen in der);</li>
 * <li>the object of a common verb with an accusative object (sehen, haben, kaufen) or a dative one (helfen,
 * danken); with geben, zeigen … two objects: the person dative, the thing accusative;</li>
 * <li>else only the adjective's ending after its article (ein schönes Haus).</li>
 * </ul>
 * A weak masculine noun (n-declension: der Tourist, der Kollege) takes -(e)n in every case but the nominative
 * singular: dem Touristen, den Kollegen.
 * Pure Java (tested).
 */
final class GermanCase {
    private GermanCase() { }

    private static final int NOM = 0, ACC = 1, DAT = 2;
    private static final String[] CASE_EN = {"nominative", "accusative", "dative"};
    private static final String[] CASE_FA = {"Nominativ", "Akkusativ", "Dativ"};

    /** [gender m f n pl][case] */
    private static final String[][] DEF = {{"der", "den", "dem"}, {"die", "die", "der"}, {"das", "das", "dem"}, {"die", "die", "den"}};
    private static final String[][] EIN_END = {{"", "en", "em"}, {"e", "e", "er"}, {"", "", "em"}, {"e", "e", "en"}};
    private static final String[] EIN_STEMS = {"ein", "kein", "mein", "dein", "sein", "ihr", "unser", "euer"};

    private static final Set<String> DAT_PREPS = LearnerCheck.set("mit", "bei", "von", "aus", "nach", "seit", "gegenüber", "außer", "zu");
    private static final Set<String> ACC_PREPS = LearnerCheck.set("für", "durch", "ohne", "gegen", "um");
    private static final Set<String> TWO_WAY = LearnerCheck.set("in", "an", "auf", "über", "unter", "vor", "hinter", "neben", "zwischen");
    /** Verbs of being somewhere: in, an, auf … take the dative (Ich wohne in der Stadt). */
    private static final Set<String> STATIC = LearnerCheck.set("wohnen", "leben", "sein", "bleiben", "arbeiten", "liegen", "stehen",
            "sitzen", "schlafen", "studieren", "übernachten", "frühstücken", "parken", "lernen", "spielen");
    /** Helping verbs: the verb that decides the case is the other one (Ich habe der Frau geholfen: helfen). */
    private static final Set<String> HELPERS = LearnerCheck.set("haben", "sein", "werden", "können", "müssen", "wollen", "sollen",
            "dürfen", "mögen", "möchten");
    /** Verbs whose object is in the accusative. */
    static final Set<String> ACC_VERBS = LearnerCheck.set("haben", "sehen", "kaufen", "brauchen", "besuchen", "suchen", "finden",
            "lieben", "kennen", "nehmen", "essen", "trinken", "lesen", "schreiben", "fragen", "bekommen", "mögen", "hören", "machen",
            "bauen", "treffen", "verstehen", "vergessen", "bestellen", "bezahlen", "öffnen", "schließen", "putzen", "waschen", "tragen",
            "verlieren", "gewinnen", "anrufen", "holen", "benutzen", "lernen", "kochen", "malen", "rufen", "fangen", "werfen",
            "möchten", "reparieren", "mieten", "verkaufen", "einladen", "abholen", "fotografieren", "besitzen", "füttern", "begrüßen");
    /** Verbs whose object is in the dative. */
    private static final Set<String> DAT_VERBS = LearnerCheck.set("helfen", "danken", "antworten", "folgen", "gratulieren", "vertrauen",
            "zuhören", "begegnen", "widersprechen", "zustimmen");
    /** Verbs with a person (dative) and a thing (accusative). */
    private static final Set<String> TWO_OBJECTS = LearnerCheck.set("geben", "schenken", "zeigen", "bringen", "schicken", "erklären",
            "empfehlen", "leihen", "erzählen", "anbieten", "senden");

    /** Verbs with a thing in the accusative that may be done for a person in the dative (kaufen, kochen). */
    private static final Set<String> FOR_SOMEONE = LearnerCheck.set("kaufen", "holen", "machen", "kochen", "schreiben", "bestellen", "bauen",
            "malen", "öffnen", "reparieren", "waschen", "tragen", "verkaufen", "lesen");

    /** A surely finite verb at {@code at} (Ich finde der Film ist gut: ist). */
    private static boolean finiteAfter(List<LearnerCheck.Tok> cl, int at, LearnerCheck.Words w) {
        return at < cl.size() && cl.get(at).text.equals(cl.get(at).low) && LearnerCheck.surelyFinite(cl.get(at).low, w) != null;
    }

    /** A noun phrase in the clause: article, adjectives, noun. */
    static final class Np {
        int art, noun;
        int gender;                 // 0 m, 1 f, 2 n, 3 plural
        boolean definite;
        String stem = "", ending = "";
        /** A weak masculine noun: its form outside the nominative singular (Touristen) and its lemma (Tourist). */
        String weak, base;
        /** den Touristen, meinen Kollegen: an accusative singular or a dative plural, both right. */
        boolean either;
        /**
         * der Studenten, einer Kollegen: maybe a genitive plural (Die Zahl der Studenten), so judged only where
         * something governs it (mit der Kollegen → dem Kollegen) or it is the subject (Der Studenten ist krank).
         */
        boolean genitive;

        int end() {
            return noun;
        }
    }

    /**
     * One person who does not stand without an article (mit ihr Mann → mit ihrem Mann). No plurals and no things:
     * mit ihr Kinder haben, mit ihr Auto fahren, mit ihr Geburtstag feiern are right.
     */
    private static final java.util.regex.Pattern OF_HERS = java.util.regex.Pattern.compile("(ehe|groß|schwieger)?(mann|bruder|vater|sohn|mutter|tochter|schwester)|freund|freundin|tante|cousin|cousine");

    /** The noun phrase starting at {@code i}, or null. */
    static Np np(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        if (i >= cl.size()) return null;
        LearnerCheck.Tok a = cl.get(i);
        if (a.part) return null;
        Np n = new Np();
        n.art = i;
        String low = a.low;
        if (low.matches("der|die|das|den|dem")) n.definite = true;
        else if (!einWord(low, n)) return null;
        int j = i + 1;
        while (j < cl.size() && j <= i + 2 && cl.get(j).text.equals(cl.get(j).low)) {
            if (!adjective(cl.get(j), w)) return null;
            j++;
        }
        if (j >= cl.size()) return null;
        LearnerCheck.Tok noun = cl.get(j);
        // a number between (bei dem 33 Fragen gestellt werden: a relative pronoun; die 200 Euro): no phrase
        for (int k = i + 1; k <= j; k++) if (cl.get(k).afterNumber) return null;
        Nouns.Info info = info(noun.text, w);
        // kein Plural-s, Die indirekte Ja/Nein-Frage: the noun is only a part of the word
        if (info == null || info.pluralOnly || info.genders.size() != 1 || noun.part || LearnerCheck.adjectiveNoun(noun.text, w)) return null;
        // ihre alten Schiffe: the list's die Schiffe without a plural is the plural of das Schiff
        if (noun.text.equals(info.noun) && info.plural().isEmpty() && w.pluralNoun(noun.text) != null) return null;
        // mit den Fischen, seinen Werken: the dative plural of der Fisch, though the list also has das Fischen
        boolean en = low.equals("den") || n.ending.equals("en");
        String many = en && noun.text.endsWith("n") ? noun.text.substring(0, noun.text.length() - 1) : null;
        Nouns.Info one = many == null ? null : w.noun(many);
        if (many != null && (w.pluralNoun(many) != null || one != null && one.isPlural(many))) return null;
        boolean singular = noun.text.equals(info.noun), plural = info.isPlural(noun.text);
        // das Warten, beim Schließen: the infinitive as a noun, not the plural of die Warte
        if (plural && !singular && w.verb(noun.low) && (low.matches("das|dem") || n.ending.matches("|em"))) return null;
        if (!singular && !plural) return null;
        int g = "mfn".indexOf(info.genders.get(0).charAt(0));
        // dem Studenten, einem Kunden, des Jungen: one of them (the weak masculine nouns take -n in every case
        // but the nominative), not the plural, which no "dem" or "einem" stands before
        if (!singular && g == 0 && (low.equals("dem") || low.equals("des") || n.ending.equals("em") || n.ending.equals("es"))) return null;
        // der Schlüssel / die Schlüssel, der Laden / die Laden (of die Lade): the same word; the article tells (die with
        // a masculine noun: plural)
        boolean same = singular && (plural || w.pluralNoun(noun.text) != null);
        if (same) plural = g != 1 && (low.equals("die") || n.ending.equals("e") && !n.definite);
        n.weak = weakForm(info);
        n.base = info.noun;
        // der Studenten, unserer Kunden: the genitive plural (Die Zahl der Studenten) or a relative pronoun before a
        // plural (der Lehrer, der Studenten unterrichtet), both right where nothing governs the phrase; after mit,
        // in a verb's object (Ich helfe der Studenten) it is the singular with a wrong article
        n.genitive = n.weak != null && noun.text.equals(n.weak) && (low.equals("der") || n.ending.equals("er"));
        // Mit der Studenten Hilfe schaffen wir das: a genitive before its noun, known by the finite verb right after
        // that noun (the whole phrase comes first). Not before an object (mit der Kollegen Kaffee getrunken: dem)
        if (n.genitive && j + 2 < cl.size() && Character.isUpperCase(cl.get(j + 1).text.charAt(0))
                && finiteVerb(cl.get(j + 2), w)) return null;
        if (n.weak != null && noun.text.equals(n.weak)) {
            // Touristen is also the singular outside the nominative: plural only after die, meine, keine …;
            // after den, meinen … it may be either (den Touristen: accusative singular or dative plural)
            plural = low.equals("die") || !n.definite && n.ending.equals("e");
            n.either = !plural && (low.equals("den") || !n.definite && n.ending.equals("en"));
        }
        // den Namen, meinen Wagen, den Mädchen: a noun whose plural is spelled the same is after den an accusative
        // singular or a dative plural (mit den Namen), both right
        if (same && !plural && noun.text.matches(".*[ns]") && en) n.either = true;
        // der neuen Lehrer, der vielen Fehler: with -en only a genitive plural (Viele der neuen Lehrer)
        if (same && g != 1 && low.equals("der") && j > i + 1) {
            n.genitive = true;
            for (int k = i + 1; k < j; k++) n.genitive &= cl.get(k).low.endsWith("en");
        }
        n.gender = plural ? 3 : g;
        if (n.gender < 0) return null;
        n.noun = j;
        return n;
    }

    /** Countries with an article the noun list lacks. */
    private static final Set<String> COUNTRIES_M = LearnerCheck.set("Iran", "Irak", "Libanon", "Sudan", "Jemen", "Kongo"),
            COUNTRIES_F = LearnerCheck.set("Schweiz", "Türkei", "Ukraine", "Slowakei", "Mongolei");

    /** The noun with its gender, countries too (aus dem Iran, in der Türkei), or null. */
    static Nouns.Info info(String noun, LearnerCheck.Words w) {
        boolean m = COUNTRIES_M.contains(noun);
        int hyphen = noun.lastIndexOf('-');
        if (hyphen > 0 && w.noun(noun) == null) {
            // die U-Bahn, das WG-Zimmer: the last part's gender
            Nouns.Info last = w.noun(noun.substring(hyphen + 1));
            if (last == null) return null;
            String head = noun.substring(0, hyphen + 1);
            List<String> pl = new ArrayList<>();
            for (String p : last.plurals) pl.add(p.isEmpty() ? "" : head + p);
            return new Nouns.Info(head + last.noun, last.genders, pl, last.pluralOnly);
        }
        if (!m && !COUNTRIES_F.contains(noun)) return w.noun(noun);
        return new Nouns.Info(noun, java.util.Collections.singletonList(m ? "m" : "f"), java.util.Collections.singletonList(""));
    }

    /** A finite verb written small (schaffen, ist). */
    private static boolean finiteVerb(LearnerCheck.Tok t, LearnerCheck.Words w) {
        if (!t.text.equals(t.low)) return false;
        String l = LearnerCheck.lemma(t.low, w);
        return l != null && LearnerCheck.anyFinite(t.low, l);
    }

    /** Endings of weak masculine nouns (der Tourist, Student, Elefant, Soldat, Planet, Biologe, Fotograf …). */
    private static final String[] WEAK_ENDINGS = {"ist", "ent", "ant", "at", "et", "oge", "graf", "graph", "nom",
            "soph", "krat", "naut", "mensch", "nachbar", "bauer", "held", "bär", "prinz", "fürst", "kamerad", "narr",
            "hirt", "pilot", "architekt", "chirurg", "idiot", "patriot", "bandit", "satellit", "favorit"};

    /**
     * Masculine nouns of the noun list with a weak noun's ending and plural that are not weak (der Spant, des
     * Spants) or are listed with the wrong gender (die Elbe, die Spaßbremse): a false finding is worse than a
     * missed one.
     */
    private static final Set<String> NOT_WEAK = LearnerCheck.set("spant", "live", "elbe", "pinotage", "spassbremse",
            "zelte", "torrente");

    /**
     * The form of a weak masculine noun outside the nominative singular (Tourist → Touristen, Kollege → Kollegen),
     * or null. Only where the plural is the noun and -(e)n and its ending is one of weak nouns: der Staat, dem
     * Staat and der Professor, dem Professor have such a plural too, but are not weak. Not der See and its
     * compounds (dem Stausee, im Baggersee): strong in the singular, though their plural is Seen.
     */
    static String weakForm(Nouns.Info info) {
        if (info.genders.size() != 1 || !info.genders.get(0).equals("m")) return null;
        String n = info.noun, pl = info.plural(), low = lower(n);
        if (!pl.equals(n + "n") && !pl.equals(n + "en")) return null;
        if (low.endsWith("staat") || low.endsWith("magnet")) return null;      // dem Staat; dem Magnet or Magneten
        if (low.endsWith("ee") || NOT_WEAK.contains(low)) return null;          // dem Stausee
        if (low.endsWith("e")) return pl;                                       // der Kollege, Junge, Name
        for (String e : WEAK_ENDINGS) if (low.endsWith(e)) return pl;
        return null;
    }

    private static boolean einWord(String low, Np n) {
        for (String st : EIN_STEMS) {
            String[] stems = st.equals("euer") ? new String[]{"euer", "eur"} : new String[]{st};
            for (String s : stems) {
                if (!low.startsWith(s)) continue;
                String end = low.substring(s.length());
                if (end.matches("|e|en|em|er|es") && !(s.equals("eur") && end.isEmpty())) {
                    if (st.equals("ein") && end.equals("es")) return false;      // eines: genitive, not handled
                    n.stem = st;
                    n.ending = end;
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * A word that may be an adjective between an article and its noun: not another article or possessive (ihr
     * einen Apfel, der eine Rolle spielt, ihr euer Leben), not one of the words that only look like one (ein
     * bisschen, die beiden, der immer …, ihr gegenüber).
     */
    static boolean adjective(LearnerCheck.Tok t, LearnerCheck.Words w) {
        String low = t.low;
        // die anderen waren Lernende, nach dem bekommen Adjektive: a verb, not an adjective before the noun
        if (t.part || low.matches(NOT_ADJECTIVE) || low.matches("waren|wären|hatten|hätten|wurden|würden|haben|werden|konnten|mussten")
                || w.verb(low) && !w.adjective(low) && !LearnerCheck.adjectiveForm(low, w)) return false;
        if (low.length() <= 3 || !low.matches(".*(e|en|em|er|es)")) return false;
        if (low.matches("sehr|viele|wenige|alle|beide|einige|andere|beiden|bisschen|immer|wieder|gegenüber|aber|oder"
                + "|einer|eines|keiner|jeder|jedes|jedem|jeden|jener|dieser|dieses|diesem|diesen|selber|manche|manchen"
                + "|lauter|weder|über|unter|hinter|außer|sondern|später|früher")) return false;
        return !LearnerCheck.articleWord(low);
    }

    /** The article for a gender and case, of the same kind as written (ein → einen, der → den, mein → meinem). */
    private static String article(Np n, int c) {
        if (n.definite) return DEF[n.gender][c];
        if (n.stem.equals("ein") && n.gender == 3) return null;             // ein has no plural
        String end = EIN_END[n.gender][c];
        String stem = n.stem.equals("euer") && !end.isEmpty() ? "eur" : n.stem;
        return stem + end;
    }

    /** The adjective's ending after an article (mixed or weak declension). */
    private static String adjEnding(Np n, int c) {
        boolean bare = !n.definite && EIN_END[n.gender][c].isEmpty();
        if (bare) return n.gender == 0 ? "er" : "es";            // ein guter Mann, ein schönes Haus
        if (n.gender == 3) return "en";
        if (c == NOM) return "e";
        if (c == ACC && n.gender != 0) return "e";
        return "en";
    }

    /** The finding for an article of the wrong gender (eine Hund → einen Hund). */
    private static Exercises.Issue gender(List<LearnerCheck.Tok> cl, Np n, String fix) {
        return issue(cl, n, fix, "GENDER",
                "„" + n.base + "“ is " + GermanArticle.GENDER_EN[n.gender] + " (" + GermanArticle.DER[n.gender] + " " + n.base + "): here „" + fix + "“.",
                "اسم «" + n.base + "» " + GermanArticle.GENDER_FA[n.gender] + " است (" + GermanArticle.DER[n.gender] + " " + n.base + ")؛ اینجا «" + fix + "» درست است.");
    }

    /** The case the article as written shows for the noun's gender (den Mann: accusative), or -1. */
    private static int caseOf(Np n, String written) {
        for (int c = 0; c < 3; c++) if (written.equals(article(n, c))) return c;
        return -1;
    }

    static String adjStem(String low, LearnerCheck.Words w) {
        for (String e : new String[]{"en", "em", "er", "es", "e"}) if (low.endsWith(e)) {
            String cut = low.substring(0, low.length() - e.length());
            // ein schwer Koffer, ein zerbrochen Glas: the word has no ending yet, -er and -en are its own
            if (!e.equals("e") && !w.adjective(cut) && (w.adjective(low) || LearnerCheck.isParticiple(low, w)))
                return low.endsWith("auer") || low.endsWith("euer") ? cut + "r" : low;                  // ein teures Auto
            return cut;
        }
        return low;
    }

    /** The noun phrase as it should be in case {@code c}, or null when it is right. */
    private static String fixed(String s, List<LearnerCheck.Tok> cl, Np n, int c, LearnerCheck.Words w) {
        if (n.either) {
            // den Touristen: right if it is right as a plural (mit den Touristen) or as a singular (für den Touristen)
            Np pl = new Np();
            pl.art = n.art;
            pl.noun = n.noun;
            pl.gender = 3;
            pl.definite = n.definite;
            pl.stem = n.stem;
            pl.ending = n.ending;
            if (fixedAs(s, cl, pl, c, w) == null) return null;
        }
        return fixedAs(s, cl, n, c, w);
    }

    private static String fixedAs(String s, List<LearnerCheck.Tok> cl, Np n, int c, LearnerCheck.Words w) {
        String art = article(n, c);
        if (art == null) return null;
        LearnerCheck.Tok a = cl.get(n.art);
        StringBuilder b = new StringBuilder(Character.isUpperCase(a.text.charAt(0)) ? Character.toUpperCase(art.charAt(0)) + art.substring(1) : art);
        String end = adjEnding(n, c);
        for (int j = n.art + 1; j < n.noun; j++) b.append(' ').append(adjStem(cl.get(j).low, w)).append(end);
        String noun = cl.get(n.noun).text;
        if (c == DAT && n.gender == 3 && !noun.endsWith("n") && !noun.endsWith("s")) noun = noun + "n";     // den Kindern
        if (n.weak != null && n.gender == 0) noun = c == NOM ? n.base : n.weak;                            // dem Touristen
        b.append(' ').append(noun);
        String was = s.substring(a.start, cl.get(n.noun).end).replaceAll("\\s+", " ");
        return b.toString().equals(was) ? null : b.toString();
    }

    private static Exercises.Issue issue(List<LearnerCheck.Tok> cl, Np n, String fix, String rule, String en, String fa) {
        return LearnerCheck.issue(cl.get(n.art), cl.get(n.noun), fix, rule, en, fa);
    }

    /**
     * The finding for a noun phrase: where only a weak noun's ending is wrong (dem Tourist → dem Touristen) that
     * ending is explained, not the case the article already has right.
     */
    private static Exercises.Issue caseIssue(String s, List<LearnerCheck.Tok> cl, Np n, String fix, String rule, String en, String fa) {
        if (n.weak != null && n.gender == 0) {
            String was = s.substring(cl.get(n.art).start, cl.get(n.noun).end).replaceAll("\\s+", " ");
            int a = was.lastIndexOf(' '), b = fix.lastIndexOf(' ');
            if (a > 0 && b > 0 && was.substring(0, a).equals(fix.substring(0, b))) {
                String end = n.weak.substring(n.base.length());
                return issue(cl, n, fix, "WEAK_NOUN",
                        "„" + n.base + "“ is a weak noun: outside the nominative singular it ends in -" + end + ": „" + fix + "“.",
                        "اسم «" + n.base + "» از اسم‌های مذکر ضعیف است (n-Deklination) و جز در Nominativ مفرد پسوند ‎-" + end + " می‌گیرد: «" + fix + "».");
            }
        }
        return issue(cl, n, fix, rule, en, fa);
    }

    static List<Exercises.Issue> check(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w) {
        List<Exercises.Issue> out = new ArrayList<>();
        // the verbs of the clause (finite, infinitive or participle)
        List<String> verbs = new ArrayList<>();
        // the verbs after zu (Darauf war ein Fleck zu sehen): their object is no object of the helping verb
        List<String> afterZu = new ArrayList<>();
        int finite = -1;
        String finiteLemma = null;
        for (int i = 0; i < cl.size(); i++) {
            LearnerCheck.Tok t = cl.get(i);
            if (!t.text.equals(t.low) && i > 0) continue;
            String l = LearnerCheck.lemma(t.low, w);
            // danke is also the word of thanks, which the dictionary knows: after ich the verb (Ich danke dir)
            if (l == null && t.low.equals("danke") && i > 0 && cl.get(i - 1).low.equals("ich")) l = "danken";
            if (l == null) continue;
            verbs.add(l);
            if (i > 0 && cl.get(i - 1).low.equals("zu")) afterZu.add(l);
            if (finite < 0 && LearnerCheck.anyFinite(t.low, l)) {
                finite = i;
                finiteLemma = t.low.startsWith("möcht") ? "möchten" : l;
            }
        }
        boolean[] done = new boolean[cl.size()];
        // prepositions
        for (int i = 0; i + 1 < cl.size(); i++) {
            String p = cl.get(i).low;
            if (cl.get(i).part) continue;                    // das Plug-in, mit/ohne Milch
            int c = DAT_PREPS.contains(p) ? DAT : ACC_PREPS.contains(p) ? ACC : -1;
            boolean place = false;
            if (c < 0 && TWO_WAY.contains(p)) {
                // only when every verb of the clause (but the helping ones) is one of being somewhere:
                // Ich bin in die Stadt gegangen is right (gehen), Ich wohne in die Stadt is not
                boolean still = false, moving = false;
                for (String v : verbs) {
                    if (STATIC.contains(v)) still = true;
                    else if (!HELPERS.contains(v)) moving = true;
                }
                if (!still || moving || notPlace(cl, i, p, finite, w)) continue;
                // the preposition belongs to a noun or adjective with its own case, not to the place of sein:
                // "ein Eingriff in die Privatsphäre", "Viele sind auf eine Beratung angewiesen"
                if (governed(cl, i, p)) continue;
                c = DAT;
                place = true;
            }
            if (c < 0) continue;
            Np n = np(cl, i + 1, w);
            if (n == null) continue;
            // das von ihr gemalte Bild, mit ihr verwandte Leute: ihr is "her", and the noun has its own article or none
            // and mit ihr Tee trinken, von ihr Geld bekommen: only before somebody or something of hers it is a mistake
            if (n.stem.equals("ihr") && n.ending.isEmpty() && (n.noun > n.art + 1 || c == DAT && !OF_HERS.matcher(cl.get(n.noun).low).matches())) {
                mark(done, n);
                continue;
            }
            // um ein Uhr, gegen ein Uhr: the time of day, not die Uhr (the clock); nach ein Prozent
            if (cl.get(n.noun).text.matches("Uhr|Prozent") && cl.get(n.art).low.equals("ein")) {
                mark(done, n);
                continue;
            }
            if (noPreposition(cl, i, p, n, verbs, w)) {
                mark(done, n);
                continue;
            }
            String fix = fixed(s, cl, n, c, w);
            mark(done, n);
            if (fix == null) continue;
            // Sie reist nach die Schweiz: a country with an article takes in and the accusative
            String land = cl.get(n.noun).text;
            if (p.equals("nach") && n.noun == n.art + 1 && COUNTRIES_F.contains(land) | COUNTRIES_M.contains(land) && !cl.get(n.art).low.matches("dem|der")) {
                String in = (cl.get(i).text.equals("Nach") ? "In " : "in ") + (n.gender == 1 ? "die " : "den ") + land;
                out.add(LearnerCheck.issue(cl.get(i), cl.get(n.noun), in, "CASE_PLACE",
                        "„" + land + "“ has an article, and with it one says „in“, not „nach“: „" + in + "“.",
                        "«" + land + "» با حرف تعریف می‌آید و برای رفتن به آنجا «in» به کار می‌رود، نه «nach»: «" + in + "»."));
                continue;
            }
            // zu die Schule → zur Schule, in den Winter → im Winter; with its preposition the short form is the usual one
            String joined = n.definite && n.gender != 3 && c == DAT && !(n.weak != null && (p.equals("bei") || fix.startsWith(cl.get(n.art).text + " "))) ? contraction(p, fix) : null;
            if (joined != null) {
                if (Character.isUpperCase(cl.get(i).text.charAt(0))) joined = Character.toUpperCase(joined.charAt(0)) + joined.substring(1);
                out.add(LearnerCheck.issue(cl.get(i), cl.get(n.noun), joined, place ? "CASE_PLACE" : "CASE_PREP_DATIVE",
                        (place ? "„" + p + "“ for where or when something is takes the dative: „" : "„" + p + "“ always takes the dative: „") + p + " " + fix
                                + "“, short „" + joined + "“.",
                        (place ? "وقتی «" + p + "» جا یا زمان چیزی را نشان می‌دهد، بعد از آن حالت Dativ می‌آید: «" : "بعد از «" + p + "» همیشه حالت Dativ می‌آید: «")
                                + p + " " + fix + "»، کوتاه: «" + joined + "»."));
                continue;
            }
            String still = null;
            for (String v : verbs) if (STATIC.contains(v)) still = v;
            if (place)
                out.add(caseIssue(s, cl, n, fix, "CASE_PLACE",
                        "„" + p + "“ for where something is (" + still + ") takes the dative: „" + fix + "“.",
                        "وقتی «" + p + "» جای چیزی را نشان می‌دهد (" + still + ")، بعد از آن حالت " + CASE_FA[DAT] + " می‌آید: «" + fix + "»."));
            else
                out.add(caseIssue(s, cl, n, fix, c == DAT ? "CASE_PREP_DATIVE" : "CASE_PREP_ACCUSATIVE",
                        "„" + p + "“ always takes the " + CASE_EN[c] + ": „" + fix + "“.",
                        "بعد از «" + p + "» همیشه حالت " + CASE_FA[c] + " می‌آید: «" + fix + "»."));
        }
        // objects of the finite verb: right after it (and after a subject pronoun that follows it)
        if (finite >= 0 && finiteLemma != null) {
            int at = finite + 1;
            // the subject after the verb (Heute sehe ich …): what follows it is an object
            // ihr only when the verb agrees with it: in "Ich gebe ihr die Adresse" ihr is the dative, no subject
            boolean subjectAfter = at < cl.size() && LearnerCheck.persons(cl.get(at), false) != 0
                    && (!cl.get(at).low.equals("ihr") || LearnerCheck.isFinite(cl.get(finite).low, finiteLemma, 1 << 4));
            if (subjectAfter) at++;
            // a dative pronoun first (Er gibt ihr einen Apfel, Ich zeige dir das Foto): the phrase after it is the thing
            boolean dativeGiven = at < cl.size() && cl.get(at).low.matches("mir|dir|ihm|ihr|uns|euch|ihnen");
            if (dativeGiven) at++;
            if (at < cl.size() && cl.get(at).low.matches("heute|morgen|gestern|jetzt|gern|gerne|oft|immer|auch|nur|schon|bald")) at++;
            Np first = at < cl.size() && !done[at] ? np(cl, at, w) : null;
            // no subject found before the verb: the noun after it is the subject itself (Was macht der Vater?
            // Heute kocht der Vater. Kommt der Mann? Den Brief schreibt der Chef.) and stays as it is
            if (first != null && !subjectAfter && !subjectBefore(cl, finite, w, first)) first = null;
            String v = finiteLemma;
            // a helping verb: the other verb decides (habe … geholfen: helfen)
            if (HELPERS.contains(v)) for (String o : verbs) if (!HELPERS.contains(o) && !afterZu.contains(o)) v = o;
            boolean bare = false;
            if (first != null && first.genitive && first.noun + 1 < cl.size()
                    && Character.isUpperCase(cl.get(first.noun + 1).text.charAt(0))) {
                // der + a weak noun's -en form before a word with a capital: a genitive before its noun (Ich sehe
                // der Kollegen Auto, Ich gebe der Studenten Eltern das Buch), as it was before weak nouns were
                // judged. Only geben, zeigen … with that noun and nothing after it want the person there, in the
                // dative (Ich gebe der Kollegen Bücher → dem Kollegen): then the noun is the thing given
                int k = first.noun + 2;
                bare = TWO_OBJECTS.contains(v) && w.noun(cl.get(first.noun + 1).text) != null
                        && (k >= cl.size() || np(cl, k, w) == null && !Character.isUpperCase(cl.get(k).text.charAt(0)));
                if (!bare) first = null;
            }
            if (first != null) {
                Np second = np(cl, first.noun + 1, w);
                // die Bücher der Studenten: a genitive after the object, not a second object
                if (second != null && second.genitive) second = null;
                // das Buch der Frau, den Brief seinem Vater, eine Kopie der ersten Seite, das Ende der Geschichte: a
                // dative or a genitive second, so the first is the thing (accusative), as it is
                if (second != null && caseOf(second, cl.get(second.art).low) != NOM && caseOf(second, cl.get(second.art).low) != ACC)
                    second = null;
                int c = -1;
                String rule = null;
                if (TWO_OBJECTS.contains(v) && (second != null || bare) && !dativeGiven) {
                    c = DAT;
                    rule = "CASE_TWO_OBJECTS";
                } else if (DAT_VERBS.contains(v)) {
                    c = DAT;
                    rule = "CASE_DATIVE_VERB";
                } else if (ACC_VERBS.contains(v) || TWO_OBJECTS.contains(v)) {
                    c = ACC;
                    rule = "CASE_OBJECT";
                }
                // Ich habe eine Hund, Ich sehe das Mann: no case has that article, so the gender is what is wrong
                if (c == ACC && !first.definite && first.gender != 3 && caseOf(first, cl.get(first.art).low) < 0
                        && first.stem.matches("ein|kein|mein|dein|unser|euer") && !GermanArticle.VARIES.contains(cl.get(first.noun).low)
                        && !finiteAfter(cl, first.noun + 1, w)) {
                    mark(done, first);
                    String fix = fixed(s, cl, first, ACC, w);
                    if (fix != null) {
                        out.add(gender(cl, first, fix));
                        first = null;
                    }
                }
                if (first == null) c = -1;
                // an accusative object written as a dative may be a person (Ich kaufe der Mutter Blumen): only a
                // nominative is surely wrong (Ich sehe der Mann, Ich habe ein Hund)
                else if (c == ACC && caseOf(first, cl.get(first.art).low) != NOM) c = -1;
                // Ich kaufe mein Bruder ein Buch: a person and a thing, so the person is in the dative
                if (c == ACC && FOR_SOMEONE.contains(v) && second != null && first.gender == 0 && !THINGS.contains(cl.get(first.noun).low)
                        && caseOf(first, cl.get(first.art).low) == NOM && !finiteAfter(cl, second.noun + 1, w)) {
                    c = DAT;
                    rule = "CASE_TWO_OBJECTS";
                }
                if (c >= 0) {
                    mark(done, first);
                    // Ich finde der Film ist gut: a clause of its own, and the phrase its subject
                    String fix = finiteAfter(cl, first.noun + 1, w) ? null : fixed(s, cl, first, c, w);
                    if (fix != null) {
                        String en, fa;
                        if (rule.equals("CASE_TWO_OBJECTS")) {
                            en = "With „" + v + "“ the person is in the dative („" + fix + "“), the thing in the accusative.";
                            fa = "با فعل «" + v + "» شخص در حالت Dativ («" + fix + "») و چیز در حالت Akkusativ می‌آید.";
                        } else if (c == DAT) {
                            en = "„" + v + "“ takes the dative: „" + fix + "“.";
                            fa = "فعل «" + v + "» حالت " + CASE_FA[DAT] + " می‌خواهد: «" + fix + "».";
                        } else {
                            en = "The object of „" + v + "“ is in the accusative: „" + fix + "“.";
                            fa = "مفعول فعل «" + v + "» در حالت " + CASE_FA[ACC] + " می‌آید: «" + fix + "».";
                        }
                        out.add(caseIssue(s, cl, first, fix, rule, en, fa));
                    }
                }
            }
        }
        // any other noun phrase: the adjective's ending after its article (ein schöne Haus → ein schönes Haus), and
        // a weak noun's ending after its article (Ich sehe den Tourist → den Touristen)
        for (int i = 0; i < cl.size(); i++) {
            if (done[i]) continue;
            Np n = np(cl, i, w);
            if (n != null && n.genitive) {
                // nothing governs it: a genitive plural (Die Zahl der Studenten) unless it starts the sentence
                // before a verb in the singular, the subject (Der Studenten ist krank → Der Student)
                Exercises.Issue subject = genitiveSubject(s, cl, n, w);
                if (subject != null) out.add(subject);
                // Der neuen Lehrer ist nett: the subject too, but what is wrong is the adjective, told below
                if (n.weak != null || n.art != 0 || !LearnerCheck.opensSentence(s, cl.get(0).start) || !singularVerb(cl, n, w)) {
                    mark(done, n);
                    continue;
                }
            }
            if (n == null || n.noun == n.art + 1 && (n.weak == null || n.gender != 0)) continue;
            // der, die, das written small at the start of a clause after a comma: a relative pronoun, and what
            // follows a phrase of its own without an article (die Frau, die schöne Bilder malt)
            LearnerCheck.Tok a0 = cl.get(n.art);
            if (n.art == 0 && a0.clauseStart && a0.text.equals(a0.low) && a0.low.matches("der|die|das")) continue;
            int c = caseOf(n, cl.get(n.art).low);
            if (c < 0) continue;
            mark(done, n);
            String fix = fixed(s, cl, n, c, w);
            if (fix == null) continue;
            String art = cl.get(n.art).text, g = n.gender == 3 ? "plural" : new String[]{"masculine", "feminine", "neuter"}[n.gender];
            String gfa = n.gender == 3 ? "جمع" : new String[]{"مذکر", "مؤنث", "خنثی"}[n.gender];
            out.add(caseIssue(s, cl, n, fix, "ADJECTIVE_ENDING",
                    "After „" + art + "“ with a " + g + " noun the adjective ends in -" + adjEnding(n, c) + ": „" + fix + "“.",
                    "بعد از «" + art + "» و قبل از اسم " + gfa + " صفت پسوند ‎-" + adjEnding(n, c) + " می‌گیرد: «" + fix + "»."));
        }
        return out;
    }

    /** Small words that end like an adjective but never stand as one before a noun. */
    private static final String NOT_ADJECTIVE = "vier|sieben|weiter|ohne|gegen|neben|zwischen|eben|gestern|morgen|innen|außen|unten"
            + "|oben|hinten|vorne|drüben|gerade|heute|beinahe|gerne|super|mehrere|unterwegs|draußen|drinnen|bitte|danke|nämlich|besonders";

    /**
     * Whether the word at {@code i}, a preposition elsewhere, governs no case here, or the phrase {@code n} after it
     * is not its own: Ich lerne, um meinem Sohn zu helfen; Seit der Vater krank ist; Was ist das für ein Mann; vom
     * Sofa aus den Garten sehen; meinem Kollegen gegenüber ein schlechtes Gewissen haben; die Stadt, in der Studenten
     * wohnen; bis in die Nacht arbeiten.
     */
    private static boolean noPreposition(List<LearnerCheck.Tok> cl, int i, String p, Np n, List<String> verbs, LearnerCheck.Words w) {
        LearnerCheck.Tok last = cl.get(cl.size() - 1);
        String before = i > 0 ? cl.get(i - 1).low : "";
        boolean endsInVerb = last.text.equals(last.low) && n.noun < cl.size() - 1 && LearnerCheck.lemma(last.low, w) != null;
        if (p.matches("um|ohne") && LearnerCheck.endsWithZuInfinitive(cl, w)) return true;
        if (p.equals("um")) for (int k = n.noun + 1; k < cl.size(); k++) if (cl.get(k).low.equals("willen")) return true;
        if (p.equals("seit")) {
            // seit der Vater krank ist: the clause's only verb, at its end
            if (!endsInVerb) return false;
            for (int k = 0; k < i; k++) if (finiteVerb(cl.get(k), w)) return false;
            return i == 0 || !cl.get(0).low.matches("weil|dass|wenn|ob|obwohl|der|die|das|dem|den|w(ie|o|ann|arum|er|en|em|as)");
        }
        if (p.equals("für")) {
            for (int k = 0; k < i; k++) if (cl.get(k).low.equals("was")) return true;                   // was für ein Mann
            return false;
        }
        if (p.equals("aus")) {
            for (int k = Math.max(0, i - 4); k < i; k++) if (cl.get(k).low.matches("von|vom")) return true;
            return false;
        }
        if (p.equals("gegenüber") || p.equals("nach")) {
            // meinen Kollegen gegenüber, mir gegenüber, meiner Meinung nach: the phrase stands before it
            if (p.equals("gegenüber") && before.matches("mir|dir|ihm|ihr|uns|euch|ihnen")) return true;
            if (p.equals("nach") && !before.matches("meinung|ansicht|auffassung|reihe|erfahrung|wahrscheinlichkeit")) return relativeAfter(cl, i, n, w);
            for (int k = i - 1; k >= Math.max(0, i - 4); k--)
                if (cl.get(k).low.matches("(d|ein|kein|mein|dein|sein|ihr|unser|eur)(em|er|en)|aller")) return true;
        }
        // mit das beste Buch, mit ein Grund dafür: "one of the"
        if (p.equals("mit") && (cl.get(n.noun).text.matches("Grund|Faktor") || n.noun > n.art + 1 && cl.get(n.art + 1).low.matches(".+st(e|en)")))
            return true;
        // alle außer mein Bruder: also a conjunction, with the case of the word it leaves out
        if (p.equals("außer")) for (LearnerCheck.Tok t : cl) if (t.low.matches("alle[smrn]?|jede[rsmn]?|niemand|nieman(dem|den)|nichts|keine?[rmns]?")) return true;
        // bis zu der Bus hält: no phrase with zu
        if (p.equals("zu") && before.equals("bis") && endsInVerb) return true;
        return relativeAfter(cl, i, n, w);
    }

    /** die Stadt, in der Studenten wohnen: a relative pronoun, and a noun of its own after it. */
    private static boolean relativeAfter(List<LearnerCheck.Tok> cl, int i, Np n, LearnerCheck.Words w) {
        LearnerCheck.Tok last = cl.get(cl.size() - 1), a = cl.get(n.art);
        return i == 0 && cl.get(0).clauseStart && cl.get(0).text.equals(cl.get(0).low) && a.low.matches("der|die|das|dem|den")
                && n.noun < cl.size() - 1 && last.text.equals(last.low) && LearnerCheck.lemma(last.low, w) != null;
    }

    /** The noun phrase at {@code at} is a masculine one in the nominative (der Vater, ein Mann, mein Bruder): a subject. */
    static boolean masculine(List<LearnerCheck.Tok> cl, int at, LearnerCheck.Words w) {
        Np n = np(cl, at, w);
        return n != null && n.gender == 0 && caseOf(n, cl.get(n.art).low) == NOM;
    }

    /** Adverbs and other words a sentence starts with, by their ending or as they are, that the dictionary may lack. */
    static boolean adverbish(String low) {
        return low.matches(".*(lich|weise|mals?|tens|dem|wärts|falls|halb)|" + NO_SUBJECT + "|" + PREPOSITIONS + "|statt|anstatt|dank|laut|gemäß"
                + "|entlang|aufgrund|infolge|angesichts|pro|als|nur|auch|sogar|gerade|genau|fast|kaum|noch|schon|erst|eben|draußen|drinnen|unten"
                + "|oben|links|rechts|nebenan|unterwegs|neulich|bisher|vorher|nachher|irgend(wann|wo|wie|wer|was)|da(r)?(an|auf|aus|bei|durch|für"
                + "|gegen|hinter|in|mit|nach|neben|rum|runter|über|vor|zu|zwischen)|zudem|jedoch|dennoch|sowieso|zusammen|allein|danke|bitte|nein|ja"
                + "|doch|okay|hallo|tschüss|innerhalb|außerhalb|unterdessen|mittlerweile|inzwischen|zwar|umso|je|ganz|sehr|viel|wenig|mehr|weder"
                + "|entweder|sowohl|dies(e|er|es)?|jede[rs]?|alle[s]?|nichts|etwas|manch(e|er|es)|beide[s]?|einige[s]?|zwei|drei|vier|fünf|wer|kein(e|er)?");
    }

    /**
     * Der Studenten ist krank: der and a weak noun's -(e)n form at the start of the sentence, right before a verb
     * in the third person singular, can only be the subject, in the nominative singular (Der Student). A
     * relative pronoun (der Lehrer, der Studenten unterrichtet) is written small and is no sentence start.
     */
    static Exercises.Issue genitiveSubject(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w) {
        Np n = np(cl, 0, w);
        return n == null || !n.genitive || n.weak == null ? null : nominativeWeak(cl, n, w);
    }

    private static Exercises.Issue genitiveSubject(String s, List<LearnerCheck.Tok> cl, Np n, LearnerCheck.Words w) {
        LearnerCheck.Tok a = cl.get(n.art);
        if (n.weak == null || n.art != 0 || !a.low.equals("der") || !Character.isUpperCase(a.text.charAt(0)) || n.noun + 1 >= cl.size()) return null;
        if (!LearnerCheck.opensSentence(s, a.start)) return null;
        return nominativeWeak(cl, n, w);
    }

    private static Exercises.Issue nominativeWeak(List<LearnerCheck.Tok> cl, Np n, LearnerCheck.Words w) {
        LearnerCheck.Tok a = cl.get(n.art);
        if (!singularVerb(cl, n, w)) return null;
        LearnerCheck.Tok v = cl.get(n.noun + 1);
        String fix = a.text + " " + n.base;
        return issue(cl, n, fix, "WEAK_NOUN",
                "„" + n.base + "“ is a weak noun: as the subject (nominative singular) it has no -" + n.weak.substring(n.base.length())
                        + ": „" + fix + " " + v.text + "“.",
                "اسم «" + n.base + "» از اسم‌های مذکر ضعیف است (n-Deklination)، ولی وقتی فاعلِ مفرد جمله است پسوند ‎-" + n.weak.substring(n.base.length())
                        + " نمی‌گیرد: «" + fix + " " + v.text + "».");
    }

    /** Whether a verb that can only be he, she or it stands right after the phrase. */
    private static boolean singularVerb(List<LearnerCheck.Tok> cl, Np n, LearnerCheck.Words w) {
        if (n.noun + 1 >= cl.size()) return false;
        LearnerCheck.Tok v = cl.get(n.noun + 1);
        if (!v.text.equals(v.low)) return false;
        String l = LearnerCheck.lemma(v.low, w);
        // Der Helden gedenkt das Volk: gedenken and bedürfen take a genitive, which may come first
        return l != null && LearnerCheck.isFinite(v.low, l, 1 << 2) && !LearnerCheck.isFinite(v.low, l, 1 << 5)
                && !l.equals("gedenken") && !l.equals("bedürfen");
    }

    /** Words a sentence starts with that are not its subject: the subject then follows the verb. */
    private static final String NO_SUBJECT = "was|wen|wem|wessen|wann|wo|wie|warum|wieso|weshalb|wohin|woher|heute|morgen|gestern"
            + "|jetzt|dann|hier|dort|da|oft|zuerst|danach|später|manchmal|vielleicht|natürlich|leider|deshalb|darum|trotzdem"
            + "|außerdem|morgens|abends|mittags|nachmittags|nachts|nun|bald|immer|endlich|plötzlich|gleich|also|so|dort|übermorgen"
            + "|vorgestern|montags|dienstags|mittwochs|donnerstags|freitags|samstags|sonntags|hoffentlich|normalerweise|meistens";

    private static final String PREPOSITIONS = "am|im|in|ins|an|ans|auf|mit|nach|bei|beim|von|vom|zu|zum|zur|für|ohne|um|aus|seit"
            + "|vor|über|unter|durch|gegen|wegen|trotz|während|ab|bis|neben|zwischen|hinter";

    /**
     * A subject before the finite verb at {@code v}, so that the noun phrase {@code after} the verb is an object.
     * Not one: a question word, an adverb or a phrase with a preposition (Was macht der Vater? Heute kocht der
     * Vater. Am Montag kommt der Chef.) and a phrase in the accusative or dative (Den Brief schreibt der Chef.).
     * Surely one: a pronoun, a name, a masculine phrase in the nominative (Der Mann, Mein Bruder). A feminine,
     * neuter or plural phrase may be either: the subject when what follows is "ein …" (Die Frau hat ein Hund),
     * left alone before "der …", where it may be the object put first (Das Brot kauft der Mann).
     */
    private static boolean subjectBefore(List<LearnerCheck.Tok> cl, int v, LearnerCheck.Words w, Np after) {
        if (v <= 0) return false;
        LearnerCheck.Tok t0 = cl.get(0);
        // a thing or an animal is no subject of sehen, kaufen … (Die Frau kauft ein Tisch, Das Kind hat ein Hund); a
        // person after the verb may be (Die Zeitung liest mein Vater, Das Auto hat mein Bruder)
        boolean thing = THINGS.contains(cl.get(after.noun).low);
        if (t0.low.matches("es|sie|ihr")) {
            String l = LearnerCheck.lemma(cl.get(v).low, w);
            // Sie zeigt die Gäste …: the verb does not agree with the phrase, so that is an object
            if (l != null && !LearnerCheck.isFinite(cl.get(v).low, l, after.gender == 3 ? 1 << 5 : 1 << 2)) thing = true;
            // Sie zeigt die Touristin das Museum: two phrases after the verb, so sie is the subject
            if (np(cl, after.noun + 1, w) != null) thing = true;
            return l != null && LearnerCheck.isFinite(cl.get(v).low, l, LearnerCheck.persons(t0, false))
                    && (thing || t0.low.equals("sie") && !after.definite);
        }
        if (LearnerCheck.persons(t0, false) != 0 || t0.low.equals("wer")) return true;
        if (t0.low.matches(NO_SUBJECT) || t0.low.matches(PREPOSITIONS) || t0.low.startsWith("welch")) return false;
        if (t0.low.matches("den|dem|einen|einem|keinen|keinem|meinen|meinem|deinen|deinem|seinen|seinem|ihren|ihrem|unseren|unserem")) return false;
        Np n = np(cl, 0, w);
        if (n != null && n.noun == v - 1) {
            int c = caseOf(n, t0.low);
            if (n.gender == 0) return c == NOM;
            String l = LearnerCheck.lemma(cl.get(v).low, w);
            // Die Hausaufgaben macht mein Bruder: the verb does not agree with the first phrase
            // (Ich und meine Frau haben: a second subject, the verb in the plural)
            if (l == null || !LearnerCheck.isFinite(cl.get(v).low, l, n.gender == 3 || t0.coord != null ? 1 << 5 : 1 << 2)) return false;
            return c == NOM && !after.definite && (thing || l.equals("haben") && !participleLast(cl, w) && person(cl.get(n.noun).low));
        }
        // no phrase the noun list knows: a name (Herr Müller, Anna), or a few words that can only start a subject
        if (v == 2 && t0.low.matches("herr|frau|familie")) return thing || !after.definite;
        if (LearnerCheck.isName(cl.get(v - 1), w) && (v == 1 || LearnerCheck.isName(t0, w)))
            return thing || !after.definite;
        return thing && Character.isUpperCase(cl.get(v - 1).text.charAt(0)) && (v == 1 ? w.noun(t0.text) != null
                : t0.low.matches("der|die|das|alle|viele|einige|manche|beide|jeder|jede|jedes|diese|dieser|dieses|(m|d|s)eine?|ihre?|unsere?|eure"));
    }

    private static boolean participleLast(List<LearnerCheck.Tok> cl, LearnerCheck.Words w) {
        LearnerCheck.Tok last = cl.get(cl.size() - 1);
        return last.text.equals(last.low) && LearnerCheck.isParticiple(last.low, w);
    }

    /** Whether the feminine, neuter or plural noun is a person (Frau, Kind, Eltern, Lehrerin). */
    static boolean person(String low) {
        return low.matches(".*(frau|frauen|mutter|mütter|schwester|schwestern|tochter|töchter|oma|tante|kind|kinder|mädchen|baby|eltern|leute"
                + "|freunde|familie|dame|nichte|cousine|brüder|söhne|männer|freundin|person|.{4}in|.{4}innen)");
    }

    /** Masculine nouns learners use most as an object that is no person. */
    static final Set<String> THINGS = LearnerCheck.set("tisch", "stuhl", "schrank", "apfel", "kuchen", "kaffee", "tee", "saft", "wein",
            "käse", "salat", "fisch", "reis", "zucker", "brief", "film", "computer", "laptop", "fernseher", "koffer", "schlüssel", "mantel",
            "rock", "pullover", "schal", "hut", "schuh", "ring", "ball", "stift", "kuli", "bleistift", "rucksack", "regenschirm", "teller",
            "löffel", "topf", "termin", "urlaub", "ausflug", "kurs", "test", "text", "satz", "artikel", "roman", "garten", "balkon",
            "baum", "platz", "job", "vertrag", "ausweis", "pass", "führerschein", "kühlschrank", "herd", "teppich", "spiegel", "sessel",
            "fehler", "preis", "rabatt", "geldbeutel", "korb", "becher", "wagen", "anzug", "hund", "vogel", "kaugummi", "kamm", "hammer",
            "plan", "weg", "zettel", "pfeffer", "honig", "senf", "keks", "burger", "döner", "joghurt", "spaß", "hunger", "durst", "schnupfen",
            "husten", "drucker", "bildschirm", "stadtplan", "führerschein", "parkplatz", "fahrschein", "aufzug", "keller", "schirm", "kinderwagen");

    /** zu + dem Arzt → zum Arzt, in + dem Bett → im Bett, bei + dem Arzt → beim Arzt; null where the two words stay apart (in der Stadt). */
    private static String contraction(String p, String phrase) {
        String[][] forms = {{"bei", "dem", "beim"}, {"zu", "dem", "zum"}, {"zu", "der", "zur"}, {"in", "dem", "im"}, {"an", "dem", "am"}};
        for (String[] f : forms) if (p.equals(f[0]) && phrase.startsWith(f[1] + " ")) return f[2] + phrase.substring(3);
        return null;
    }

    private static void mark(boolean[] done, Np n) {
        for (int j = n.art; j <= n.noun; j++) done[j] = true;
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.GERMAN);
    }

    /** Nouns that take a two-way preposition with the accusative ("Eingriff in", "Antwort auf"), by preposition. */
    private static final java.util.Map<String, Set<String>> NOUN_PREP = new java.util.HashMap<>();
    /** Adjectives and participles with "sein" whose preposition takes the accusative ("angewiesen auf"). */
    private static final java.util.Map<String, Set<String>> ADJ_PREP = new java.util.HashMap<>();

    static {
        NOUN_PREP.put("in", LearnerCheck.set("eingriff", "einblick", "einstieg", "vertrauen", "einführung", "einladung"));
        NOUN_PREP.put("auf", LearnerCheck.set("antwort", "lust", "anspruch", "recht", "blick", "rücksicht", "einfluss",
                "wirkung", "auswirkung", "auswirkungen", "hinweis", "bezug", "verzicht", "hoffnung", "anrecht", "reaktion", "freude"));
        NOUN_PREP.put("über", LearnerCheck.set("information", "informationen", "artikel", "bericht", "diskussion", "gespräch",
                "freude", "ärger", "überblick", "meinung"));
        ADJ_PREP.put("auf", LearnerCheck.set("angewiesen", "stolz", "gespannt", "sauer", "wütend", "böse", "neidisch",
                "eifersüchtig", "neugierig", "gefasst", "aufmerksam", "scharf", "vorbereitet", "spezialisiert", "fixiert"));
        ADJ_PREP.put("in", LearnerCheck.set("verliebt", "vertieft", "verwickelt"));
        ADJ_PREP.put("über", LearnerCheck.set("froh", "glücklich", "traurig", "enttäuscht", "überrascht", "verärgert",
                "informiert", "erstaunt", "empört", "besorgt", "erfreut", "sauer", "wütend", "böse"));
    }

    /** "über" meaning "by way of" takes the accusative even with a place verb: "über das Handy in Kontakt bleiben". */
    private static final Set<String> MEDIA = LearnerCheck.set("handy", "telefon", "internet", "netz", "e-mail", "mail",
            "app", "video", "videoanruf", "videoanrufe", "chat", "plattform", "webseite", "internetseite");

    /** Nouns of a way or a message, whose preposition says where to (der Weg in die Stadt, ein Brief an die Schule). */
    private static final Set<String> TOWARDS = LearnerCheck.set("weg", "reise", "fahrt", "flug", "zug", "bus", "straße", "tür", "ausflug",
            "umzug", "rückkehr", "einreise", "ausreise", "brief", "einladung", "eintritt", "sprung", "blick", "schritt", "ticket",
            "fahrkarte", "karte", "eingang", "zugang", "investition", "wechsel", "rückfahrt", "heimfahrt", "hinfahrt", "anreise",
            "abreise", "rückflug", "hinflug", "rückreise", "transport", "lieferung", "übersetzung", "integration", "aufnahme", "frage", "bitte",
            "erinnerung", "erinnerungen", "glaube", "gedanke", "gedanken", "anpassung", "anschluss", "bericht", "nachricht", "mail", "e-mail",
            "gruß", "grüße", "dank", "wunsch", "umstieg", "spaziergang", "tor", "fenster", "treppe", "angriff", "sicht", "aussicht", "post",
            "warten", "vorbereitung", "aufstieg", "abstieg", "besuch", "besuche", "verbindung", "brücke", "tunnel", "schlüssel", "schreiben", "anruf",
            "beitrag", "steuer", "anforderungen", "anforderung", "rückweg", "heimweg", "hinweg", "reisen", "wege", "briefe", "fragen");

    /**
     * Whether in, an, auf … at {@code i} does not say where something is although the clause has only such verbs:
     * über is mostly "about" (viel über die Kultur lernen); bis in die Nacht arbeiten; Der Weg in die Stadt ist weit;
     * auf den ersten Blick; In die Stadt ist es nicht weit; in den Tag hinein schlafen.
     */
    private static boolean notPlace(List<LearnerCheck.Tok> cl, int i, String p, int finite, LearnerCheck.Words w) {
        if (p.equals("über")) {
            for (LearnerCheck.Tok t : cl) if ("wohnen".equals(LearnerCheck.lemma(t.low, w))) return false;    // über der Bäckerei
            return true;
        }
        LearnerCheck.Tok last = cl.get(cl.size() - 1);
        if (last.low.matches("hinein|rein|ein|hinaus|raus|hinauf|rauf|hinunter|runter|zu|an|auf|aus")) return true;
        for (LearnerCheck.Tok t : cl) if (t.low.matches("weit|unterwegs|hinein|gewöhnt|eingeladen")) return true;
        if (i > 0) {
            LearnerCheck.Tok before = cl.get(i - 1);
            if (before.low.equals("bis") || TOWARDS.contains(before.low)) return true;
            // a noun and its phrase before the verb: Die Erinnerung an unseren Schultag ist lebendig
            if (i < finite && Character.isUpperCase(before.text.charAt(0)) && w.noun(before.text) != null) return true;
        }
        // the word right after the phrase: auf den ersten Blick, auf deine Antwort gespannt, auf die Dauer
        for (int k = i + 1; k < Math.min(cl.size(), i + 5); k++)
            if (Character.isUpperCase(cl.get(k).text.charAt(0)))
                return p.equals("auf") && cl.get(k).text.matches("Blick|Antwort|Frage|Idee|Dauer|Weise|Art|Zeit|Reaktion|Minute|Sekunde|Tag|Cent|Prüfung")
                        || p.equals("an") && cl.get(k).text.matches("Arbeit|Reihe");
        return false;
    }

    /** True when the preposition at {@code i} depends on the noun before it or on an adjective next to it. */
    private static boolean governed(List<LearnerCheck.Tok> cl, int i, String p) {
        if (p.equals("über")) for (int k = i + 1; k < Math.min(cl.size(), i + 4); k++) if (MEDIA.contains(cl.get(k).low)) return true;
        Set<String> nouns = NOUN_PREP.get(p), adjs = ADJ_PREP.get(p);
        if (nouns != null && i > 0 && nouns.contains(cl.get(i - 1).low)) return true;
        // the adjective just before ("stolz auf") or after the preposition ("auf … angewiesen"), not anywhere
        // in the clause: "stolz auf meine Familie und lebe auf das Land" still has a mistake
        if (adjs != null) {
            if (i > 0 && adjs.contains(cl.get(i - 1).low)) return true;
            for (int k = i + 1; k < cl.size(); k++) {
                if (adjs.contains(cl.get(k).low)) return true;
                String w = cl.get(k).low;
                if (DAT_PREPS.contains(w) || ACC_PREPS.contains(w) || TWO_WAY.contains(w)) break;
            }
        }
        return false;
    }
}
