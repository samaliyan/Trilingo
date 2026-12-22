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
    private static final Set<String> ACC_VERBS = LearnerCheck.set("haben", "sehen", "kaufen", "brauchen", "besuchen", "suchen", "finden",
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

    /** The noun phrase starting at {@code i}, or null. */
    static Np np(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        if (i >= cl.size()) return null;
        LearnerCheck.Tok a = cl.get(i);
        Np n = new Np();
        n.art = i;
        String low = a.low;
        if (low.matches("der|die|das|den|dem")) n.definite = true;
        else if (!einWord(low, n)) return null;
        int j = i + 1;
        while (j < cl.size() && j <= i + 2 && cl.get(j).text.equals(cl.get(j).low)) {
            if (!adjective(cl.get(j))) return null;
            j++;
        }
        if (j >= cl.size()) return null;
        LearnerCheck.Tok noun = cl.get(j);
        // a number between (bei dem 33 Fragen gestellt werden: a relative pronoun; die 200 Euro): no phrase
        for (int k = i + 1; k <= j; k++) if (cl.get(k).afterNumber) return null;
        Nouns.Info info = w.noun(noun.text);
        if (info == null || info.pluralOnly || info.genders.size() != 1) return null;
        boolean singular = noun.text.equals(info.noun), plural = info.isPlural(noun.text);
        if (!singular && !plural) return null;
        int g = "mfn".indexOf(info.genders.get(0).charAt(0));
        // dem Studenten, einem Kunden, des Jungen: one of them (the weak masculine nouns take -n in every case
        // but the nominative), not the plural, which no "dem" or "einem" stands before
        if (!singular && g == 0 && (low.equals("dem") || low.equals("des") || n.ending.equals("em") || n.ending.equals("es"))) return null;
        // der Schlüssel / die Schlüssel: the same word; the article tells (die with a masculine noun: plural)
        boolean same = singular && plural;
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
        // den Namen, meinen Wagen: a masculine noun whose plural is spelled the same is after den an accusative
        // singular or a dative plural (mit den Namen), both right
        if (same && g == 0 && !plural && noun.text.endsWith("n") && (low.equals("den") || !n.definite && n.ending.equals("en")))
            n.either = true;
        n.gender = plural ? 3 : g;
        if (n.gender < 0) return null;
        n.noun = j;
        return n;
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
    private static boolean adjective(LearnerCheck.Tok t) {
        String low = t.low;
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

    /** The case the article as written shows for the noun's gender (den Mann: accusative), or -1. */
    private static int caseOf(Np n, String written) {
        for (int c = 0; c < 3; c++) if (written.equals(article(n, c))) return c;
        return -1;
    }

    private static String adjStem(String low) {
        for (String e : new String[]{"en", "em", "er", "es", "e"}) if (low.endsWith(e)) return low.substring(0, low.length() - e.length());
        return low;
    }

    /** The noun phrase as it should be in case {@code c}, or null when it is right. */
    private static String fixed(String s, List<LearnerCheck.Tok> cl, Np n, int c) {
        if (n.either) {
            // den Touristen: right if it is right as a plural (mit den Touristen) or as a singular (für den Touristen)
            Np pl = new Np();
            pl.art = n.art;
            pl.noun = n.noun;
            pl.gender = 3;
            pl.definite = n.definite;
            pl.stem = n.stem;
            pl.ending = n.ending;
            if (fixedAs(s, cl, pl, c) == null) return null;
        }
        return fixedAs(s, cl, n, c);
    }

    private static String fixedAs(String s, List<LearnerCheck.Tok> cl, Np n, int c) {
        String art = article(n, c);
        if (art == null) return null;
        LearnerCheck.Tok a = cl.get(n.art);
        StringBuilder b = new StringBuilder(Character.isUpperCase(a.text.charAt(0)) ? Character.toUpperCase(art.charAt(0)) + art.substring(1) : art);
        String end = adjEnding(n, c);
        for (int j = n.art + 1; j < n.noun; j++) b.append(' ').append(adjStem(cl.get(j).low)).append(end);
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
                if (!still || moving) continue;
                // the preposition belongs to a noun or adjective with its own case, not to the place of sein:
                // "ein Eingriff in die Privatsphäre", "Viele sind auf eine Beratung angewiesen"
                if (governed(cl, i, p)) continue;
                c = DAT;
                place = true;
            }
            if (c < 0) continue;
            Np n = np(cl, i + 1, w);
            if (n == null) continue;
            // um ein Uhr: the time of day, not die Uhr (the clock)
            if (p.equals("um") && cl.get(n.noun).text.equals("Uhr") && cl.get(n.art).low.equals("ein")) {
                mark(done, n);
                continue;
            }
            String fix = fixed(s, cl, n, c);
            mark(done, n);
            if (fix == null) continue;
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
                // an accusative object written as a dative may be a person (Ich kaufe der Mutter Blumen): only a
                // nominative is surely wrong (Ich sehe der Mann, Ich habe ein Hund)
                if (c == ACC && caseOf(first, cl.get(first.art).low) != NOM) c = -1;
                if (c >= 0) {
                    mark(done, first);
                    String fix = fixed(s, cl, first, c);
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
                mark(done, n);
                continue;
            }
            if (n == null || n.noun == n.art + 1 && (n.weak == null || n.gender != 0)) continue;
            // der, die, das written small at the start of a clause after a comma: a relative pronoun, and what
            // follows a phrase of its own without an article (die Frau, die schöne Bilder malt)
            LearnerCheck.Tok a0 = cl.get(n.art);
            if (n.art == 0 && a0.clauseStart && a0.text.equals(a0.low) && a0.low.matches("der|die|das")) continue;
            int c = caseOf(n, cl.get(n.art).low);
            if (c < 0) continue;
            mark(done, n);
            String fix = fixed(s, cl, n, c);
            if (fix == null) continue;
            String art = cl.get(n.art).text, g = n.gender == 3 ? "plural" : new String[]{"masculine", "feminine", "neuter"}[n.gender];
            String gfa = n.gender == 3 ? "جمع" : new String[]{"مذکر", "مؤنث", "خنثی"}[n.gender];
            out.add(caseIssue(s, cl, n, fix, "ADJECTIVE_ENDING",
                    "After „" + art + "“ with a " + g + " noun the adjective ends in -" + adjEnding(n, c) + ": „" + fix + "“.",
                    "بعد از «" + art + "» و قبل از اسم " + gfa + " صفت پسوند ‎-" + adjEnding(n, c) + " می‌گیرد: «" + fix + "»."));
        }
        return out;
    }

    /**
     * Der Studenten ist krank: der and a weak noun's -(e)n form at the start of the sentence, right before a verb
     * in the third person singular, can only be the subject, in the nominative singular (Der Student). A
     * relative pronoun (der Lehrer, der Studenten unterrichtet) is written small and is no sentence start.
     */
    private static Exercises.Issue genitiveSubject(String s, List<LearnerCheck.Tok> cl, Np n, LearnerCheck.Words w) {
        LearnerCheck.Tok a = cl.get(n.art);
        if (n.art != 0 || !a.low.equals("der") || !Character.isUpperCase(a.text.charAt(0)) || n.noun + 1 >= cl.size()) return null;
        if (!LearnerCheck.opensSentence(s, a.start)) return null;
        LearnerCheck.Tok v = cl.get(n.noun + 1);
        if (!v.text.equals(v.low)) return null;
        String l = LearnerCheck.lemma(v.low, w);
        if (l == null || !LearnerCheck.isFinite(v.low, l, 1 << 2) || LearnerCheck.isFinite(v.low, l, 1 << 5)) return null;
        // Der Helden gedenkt das Volk: gedenken and bedürfen take a genitive, which may come first
        if (l.equals("gedenken") || l.equals("bedürfen")) return null;
        String fix = a.text + " " + n.base;
        return issue(cl, n, fix, "WEAK_NOUN",
                "„" + n.base + "“ is a weak noun: as the subject (nominative singular) it has no -" + n.weak.substring(n.base.length())
                        + ": „" + fix + " " + v.text + "“.",
                "اسم «" + n.base + "» از اسم‌های مذکر ضعیف است (n-Deklination)، ولی وقتی فاعلِ مفرد جمله است پسوند ‎-" + n.weak.substring(n.base.length())
                        + " نمی‌گیرد: «" + fix + " " + v.text + "».");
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
        if (LearnerCheck.persons(t0, false) != 0 || t0.low.equals("wer")) return true;
        if (t0.low.matches(NO_SUBJECT) || t0.low.matches(PREPOSITIONS) || t0.low.startsWith("welch")) return false;
        if (t0.low.matches("den|dem|einen|einem|keinen|keinem|meinen|meinem|deinen|deinem|seinen|seinem|ihren|ihrem|unseren|unserem")) return false;
        Np n = np(cl, 0, w);
        if (n != null && n.noun == v - 1) {
            int c = caseOf(n, t0.low);
            if (n.gender == 0) return c == NOM;
            return c == NOM && !after.definite;
        }
        // no phrase the noun list knows (Herr Müller, Anna, Viele Leute): a word with a capital before the verb
        return Character.isUpperCase(cl.get(v - 1).text.charAt(0)) && (v > 1 || !t0.low.matches("der|die|das"));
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
