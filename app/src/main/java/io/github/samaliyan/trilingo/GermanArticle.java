package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * An article that cannot go with its noun in any case (Der Haus, mein Schwester, eine Hund, das Mann, Mein Eltern):
 * the gender or the number is wrong, whatever the sentence. The gender is the built-in noun list's, and a noun with
 * two genders, or one of a few that vary (der or das Laptop), is left alone. What the article should be is only said
 * where the case is sure: a feminine or neuter noun has one form for the nominative and the accusative; a masculine
 * one is judged as the subject, after sein, or as the object of a common verb (there by GermanCase). Pure Java (tested).
 */
final class GermanArticle {
    private GermanArticle() { }

    private static final int NOM = 0, ACC = 1, DAT = 2;
    static final String[] GENDER_EN = {"masculine", "feminine", "neuter"};
    static final String[] GENDER_FA = {"مذکر", "مؤنث", "خنثی"};
    static final String[] DER = {"der", "die", "das"};

    /** Nouns the list has with one gender that are said with another too. */
    static final Set<String> VARIES = LearnerCheck.set("virus", "laptop", "keks", "event", "e-mail", "email", "sms", "ketchup",
            "kaugummi", "radio", "liter", "meter", "filter", "foto", "tram", "curry", "zubehör", "prospekt", "poster", "bonbon",
            "baguette", "terminal", "sakko", "verdienst", "gehalt", "band", "kiefer", "leiter", "steuer", "tor", "erbe", "schild", "hut",
            "kunde", "flur", "weise", "golf", "moment", "tau", "mangel", "pony", "single", "service", "essay", "countdown", "spray",
            "match", "gummi", "marzipan", "gelee", "hektar", "sandwich", "sellerie", "ersparnis", "joghurt", "teil", "monat", "cola",
            "blog", "podcast", "download", "test", "see", "bund", "heide", "messer", "otter", "reis", "schock", "stift", "taube", "ball",
            "chor", "dotter", "knäuel", "lakritz", "mail", "nutella", "party", "pyjama", "quiz", "raster", "techno", "triangel", "tweet",
            "uhr", "prozent", "mal", "paar", "pfund", "mist", "gang", "akt", "bauer", "junge", "alter", "ober", "gemeinde", "hof", "bus",
            "dummy", "kater", "otto", "spam", "chat", "comic", "looping", "manga", "silo", "sofa", "taxi", "twitter", "wiki");

    /** An article or possessive: its stem ("d", "ein", "mein", "dies" …) and its ending. */
    static final class Det {
        final String stem, end;

        Det(String stem, String end) {
            this.stem = stem;
            this.end = end;
        }

        boolean definite() {
            return stem.equals("d");
        }

        /** The article for a gender (0 m, 1 f, 2 n, 3 plural) and case, or null (ein has no plural). */
        String form(int g, int c) {
            if (definite()) return new String[][]{{"der", "den", "dem"}, {"die", "die", "der"}, {"das", "das", "dem"}, {"die", "die", "den"}}[g][c];
            boolean strong = stem.matches("dies|jed|welch|jen");
            if (g == 3 && stem.matches("ein|jed")) return null;
            String e = new String[][]{{strong ? "er" : "", "en", "em"}, {"e", "e", "er"}, {strong ? "es" : "", strong ? "es" : "", "em"},
                    {"e", "e", "en"}}[g][c];
            return (stem.equals("euer") && !e.isEmpty() ? "eur" : stem) + e;
        }

        /** Whether the article as written can stand before a noun of this gender and number, in any case. */
        boolean fits(String low, int g, String noun) {
            for (int c = 0; c < 3; c++) if (low.equals(form(g, c)) && !(g == 3 && c == DAT && !noun.matches(".*[ns]"))) return true;
            // the genitive: der Frau, der Kinder, meiner Kinder
            return (g == 1 || g == 3) && low.equals(form(1, DAT));
        }
    }

    static Det det(String low) {
        if (low.matches("der|die|das|den|dem")) return new Det("d", low.substring(1));
        for (String st : new String[]{"kein", "mein", "dein", "sein", "unser", "ein", "ihr", "euer", "eur", "dies", "jed", "welch"})
            if (low.startsWith(st) && low.substring(st.length()).matches("|e|en|em|er") || low.equals(st + "es") && st.matches("dies|jed|welch"))
                return low.equals("dies") || low.equals("jed") || low.equals("welch") || low.equals("eur") ? null
                        : new Det(st.equals("eur") ? "euer" : st, low.substring(st.length()));
        return null;
    }

    /** Verbs a dative stands with, so that a noun phrase after them may be one. */
    private static final Set<String> DATIVE = LearnerCheck.set("helfen", "danken", "antworten", "folgen", "gratulieren", "vertrauen",
            "zuhören", "begegnen", "widersprechen", "zustimmen", "gehören", "gefallen", "fehlen", "schmecken", "passen", "glauben", "geben",
            "schenken", "zeigen", "bringen", "schicken", "erklären", "empfehlen", "leihen", "erzählen", "anbieten", "senden", "sagen",
            "kaufen", "holen", "kochen", "schreiben", "bestellen", "vorlesen", "wünschen", "versprechen", "reichen", "gelingen", "passieren",
            "verkaufen", "mitbringen", "erlauben", "verbieten", "raten", "ähneln", "gleichen", "drohen", "dienen", "schaden", "nützen");
    /** Verbs of motion: in, an, auf … after them take the accusative. */
    private static final Set<String> MOVING = LearnerCheck.set("gehen", "fahren", "fliegen", "laufen", "kommen", "legen", "stellen", "setzen",
            "bringen", "rennen", "steigen", "einsteigen", "reisen", "ziehen", "umziehen", "springen", "werfen");
    private static final Set<String> TWO_WAY = LearnerCheck.set("in", "an", "auf", "über", "unter", "vor", "hinter", "neben", "zwischen");
    private static final String TIMES = "(mon|diens|donners|frei|sams|sonn)tag|mittwoch|sonnabend|tag|abend|morgen|mittag|nacht|woche|monat|jahr"
            + "|minute|stunde|sekunde|sommer|winter|herbst|frühling|januar|februar|märz|april|mai|juni|juli|august|september|oktober|november|dezember";

    static List<Exercises.Issue> check(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w) {
        List<Exercises.Issue> out = new ArrayList<>();
        for (int i = 0; i + 1 < cl.size(); i++) {
            LearnerCheck.Tok a = cl.get(i);
            Det d = a.part || a.afterNumber && i > 0 ? null : det(a.low);
            if (d == null) continue;
            int j = i + 1;
            while (j < cl.size() && j <= i + 2 && cl.get(j).text.equals(cl.get(j).low) && GermanCase.adjective(cl.get(j), w)) j++;
            if (j >= cl.size() || cl.get(j).text.equals(cl.get(j).low) || cl.get(j).part) continue;
            boolean number = false;
            for (int k = i + 1; k <= j; k++) number |= cl.get(k).afterNumber;
            LearnerCheck.Tok n = cl.get(j);
            Nouns.Info info = GermanCase.info(n.text, w);
            if (number || info == null || info.genders.size() > 1 || VARIES.contains(n.low) || LearnerCheck.adjectiveNoun(n.text, w)
                    || j + 1 < cl.size() && cl.get(j + 1).start == n.end + 1 && LearnerCheck.isName(cl.get(j + 1), w)) continue;
            // the plural of another noun with the same letters (die Bremse, das Bremsen), or an infinitive as a noun
            if (w.verb(n.low) || !info.pluralOnly && w.pluralNoun(n.text) != null && !w.pluralNoun(n.text).noun.equals(info.noun)) continue;
            int g = info.pluralOnly ? 3 : "mfn".indexOf(info.genders.get(0).charAt(0));
            boolean one = !info.pluralOnly && n.text.equals(info.noun), many = info.pluralOnly || info.isPlural(n.text);
            if (g < 0 || !one && !many) continue;
            Exercises.Issue x = subject(s, cl, i, j, d, info, g, one, many, w);
            if (x != null) {
                out.add(x);
                i = j;
                continue;
            }
            // der Studenten, dem Kollegen: a weak noun's ending is GermanCase's
            if (!one && GermanCase.weakForm(info) != null && n.text.equals(GermanCase.weakForm(info))) continue;
            if (one && d.fits(a.low, g, n.text) || many && d.fits(a.low, 3, n.text)) continue;
            if (pronoun(s, cl, i, j, d, info, w)) continue;
            int c = theCase(cl, i, j, a.low, one ? g : 3, w);
            if (c < 0) continue;
            String fix = phrase(cl, i, j, d, one ? g : 3, c, n.text, w);
            if (fix != null && !fix.equals(s.substring(a.start, n.end))) {
                // in der Schwimmbad (gehen) → ins Schwimmbad
                boolean ins = i > 0 && cl.get(i - 1).low.matches("in|an") && fix.startsWith("das ");
                if (ins) fix = cl.get(i - 1).text + "s" + fix.substring(3);
                out.add(gender(cl, ins ? i - 1 : i, j, fix, info, one ? g : 3));
                i = j;
            }
        }
        return out;
    }

    private static Exercises.Issue gender(List<LearnerCheck.Tok> cl, int i, int j, String fix, Nouns.Info info, int g) {
        String n = cl.get(j).text;
        if (g == 3) return LearnerCheck.issue(cl.get(i), cl.get(j), fix, "NUMBER",
                "„" + n + "“ is a plural: „" + fix + "“.",
                "«" + n + "» جمع است؛ پس «" + fix + "» درست است.");
        return LearnerCheck.issue(cl.get(i), cl.get(j), fix, "GENDER",
                "„" + info.noun + "“ is " + GENDER_EN[g] + " (" + DER[g] + " " + info.noun + "): „" + fix + "“.",
                "اسم «" + info.noun + "» " + GENDER_FA[g] + " است (" + DER[g] + " " + info.noun + ")؛ پس «" + fix + "» درست است.");
    }

    /** The phrase with the article and adjectives for a gender and case; null when there is no such article. */
    private static String phrase(List<LearnerCheck.Tok> cl, int i, int j, Det d, int g, int c, String noun, LearnerCheck.Words w) {
        String art = d.form(g, c);
        if (art == null) return null;
        String a = cl.get(i).text;
        StringBuilder b = new StringBuilder(Character.isUpperCase(a.charAt(0)) ? Character.toUpperCase(art.charAt(0)) + art.substring(1) : art);
        boolean bare = art.equals(d.stem);
        String end = bare ? g == 0 ? "er" : "es" : g == 3 || c == DAT || c == ACC && g == 0 ? "en" : "e";
        for (int k = i + 1; k < j; k++) b.append(' ').append(GermanCase.adjStem(cl.get(k).low, w)).append(end);
        return b.append(' ').append(noun).toString();
    }

    /**
     * der, die, das that may be a pronoun and no article: a relative one after a comma or a noun (der Mann, der Auto
     * fährt), and das before a noun without an article (Ist das Kaffee? weil das Spaß macht). So das is judged only
     * before a noun one can count, after a verb with an object. ihr before a noun is mostly "you" or "to her", sein
     * may be the verb, meine too (Ich meine Kaffee).
     */
    private static boolean pronoun(String s, List<LearnerCheck.Tok> cl, int i, int j, Det d, Nouns.Info info, LearnerCheck.Words w) {
        LearnerCheck.Tok a = cl.get(i);
        String before = i > 0 ? cl.get(i - 1).low : "";
        if (d.stem.equals("ihr") && d.end.isEmpty() || d.stem.matches("jed") || a.low.equals("meine") && before.equals("ich")) return true;
        if (a.low.equals("sein")) for (LearnerCheck.Tok t : cl) if (LearnerCheck.isModal(t.low)) return true;
        if (!d.definite()) return false;
        if (i == 0 && !LearnerCheck.opensSentence(s, a.start) || i > 0 && Character.isUpperCase(cl.get(i - 1).text.charAt(0)) && i > 1) return true;
        if (info.plural().isEmpty() && !info.pluralOnly) return true;
        if (!a.low.equals("das")) return false;
        if (info.pluralOnly || !cl.get(j).text.equals(info.noun)) return true;                    // Für mich hat das große Vorteile
        if (info.noun.toLowerCase(java.util.Locale.GERMAN).matches(TIMES) || i == 0) return true;
        String l = LearnerCheck.lemma(before, w);
        return l == null || !GermanCase.ACC_VERBS.contains(l) || l.matches("finden|machen|lernen|nehmen|hören|verstehen|mögen|möchten");
    }

    /** The case the phrase [i, j] surely stands in, or -1. For a feminine, neuter or plural noun ACC stands for NOM too. */
    private static int theCase(List<LearnerCheck.Tok> cl, int i, int j, String art, int g, LearnerCheck.Words w) {
        if (art.matches("dem|.*em")) return -1;
        String before = i > 0 ? cl.get(i - 1).low : "";
        boolean moving = false, dative = false;
        for (int k = 0; k < cl.size(); k++) {
            LearnerCheck.Tok t = cl.get(k);
            if (k > 0 && !t.text.equals(t.low)) continue;
            String l = LearnerCheck.lemma(t.low, w);
            if (l == null) continue;
            moving |= MOVING.contains(l);
            dative |= DATIVE.contains(l);
        }
        if (TWO_WAY.contains(before)) return moving && !before.matches("über|vor|unter") ? ACC : -1;
        if (LearnerCheck.RELATIVE_PREPS.contains(before) || GermanCase.adverbish(before) && before.matches("gegenüber|außer|wegen|trotz|statt|während|ab|bis"))
            return -1;
        String l = i > 0 ? LearnerCheck.lemma(before, w) : null;
        boolean sein = "sein".equals(l) && !before.equals("sein") && !before.equals("gewesen");
        if (sein) {
            // Das ist mein Mutter egal: a dative with an adjective
            LearnerCheck.Tok last = cl.get(cl.size() - 1);
            return last.low.matches(DATIVE_ADJECTIVES) || last.text.equals(last.low) && LearnerCheck.lemma(last.low, w) != null ? -1 : NOM;
        }
        // Ich kaufe die Brot: die, das, ein are never a dative, so a verb with one does not matter
        if (dative && !art.matches("die|das|(ein|kein|mein|dein|unser)e?")) return -1;
        if (g != 0) return ACC;
        // Ich sehe das Mann: right after a verb that takes an object
        return art.matches("die|das") && i > 0 && l != null && GermanCase.ACC_VERBS.contains(l) && !before.equals(l) && j == i + 1
                && !l.matches("finden|machen|nennen|heißen") ? ACC : -1;
    }

    private static final String DATIVE_ADJECTIVES = "egal|wichtig|peinlich|kalt|warm|heiß|schlecht|übel|langweilig|klar|bekannt|recht|möglich|neu"
            + "|lieber|unangenehm|treu|ähnlich|dankbar|böse|fremd|nah|nahe|lästig|gleich|angenehm|unbekannt|lieb|schwindlig|zu";

    /**
     * The phrase as the subject at the start of a sentence, the verb right after it: Der Haus ist groß → Das Haus;
     * Die Zug sind voll → Die Züge; Der Kinder spielen → Die Kinder; Die Mädchen ist nett: one or more, both offered.
     */
    private static Exercises.Issue subject(String s, List<LearnerCheck.Tok> cl, int i, int j, Det d, Nouns.Info info, int g,
                                           boolean one, boolean many, LearnerCheck.Words w) {
        LearnerCheck.Tok a = cl.get(i), n = cl.get(j);
        if (i != 0 || j + 1 >= cl.size()) return null;
        boolean opens = LearnerCheck.opensSentence(s, a.start) && !s.substring(0, a.start).trim().endsWith(":");
        // also after a comma (Er sagt, der Kinder ist krank), unless the article is a relative pronoun
        if (!opens && (a.coord == null || !d.stem.equals("d")) && !s.substring(0, a.start).trim().endsWith(",")) return null;
        LearnerCheck.Tok x = cl.get(j + 1);
        if (!opens && LearnerCheck.relative(s, a, x, w)) return null;
        if (!x.text.equals(x.low) || x.part) return null;
        String l = LearnerCheck.lemma(x.low, w);
        if (l == null || !LearnerCheck.anyFinite(x.low, l) || !d.end.matches("|e|er|es|ie|as")) return null;
        boolean verbOne = LearnerCheck.isFinite(x.low, l, 1 << 2), verbMany = LearnerCheck.isFinite(x.low, l, 1 << 5);
        if (!verbOne && !verbMany) return null;
        if (l.equals("gedenken") || l.equals("bedürfen")) return null;
        // Der Kind wurde geholfen: a verb of the dative, so the noun is no subject
        if (l.equals("werden") && cl.get(cl.size() - 1).low.matches(LearnerCheck.DATIVE_PASSIVE)) return null;
        int fits = LearnerCheck.articleFits(a.low, n.text, w);
        if (d.stem.matches("jed|welch|dies") && fits == 0) fits = one && a.low.equals(d.form(g, NOM)) || many && a.low.equals(d.form(3, NOM)) ? 1 : 0;
        boolean after = LearnerCheck.subjectAfter(cl, j + 2, x.low, l, w);
        if (fits != 0) {
            // Die Mädchen ist, Die Lehrer ist: the article of the plural (or of a feminine noun), the verb of one
            if (one && many && g != 1 && fits == 1 << 5 && verbOne && !verbMany && !after && j == i + 1 && !d.stem.equals("welch"))
                return both(cl, i, j, x, d, info, g, x.low, LearnerCheck.formFor(x.low, l, 1 << 5), w);
            return null;
        }
        // Der Frau gehört das Haus, Der Tochter ist kalt: der may be a dative before a feminine noun
        if (a.low.matches("der|.*er") && one && g == 1 && !d.stem.matches("unser|euer")) {
            LearnerCheck.Tok last = cl.get(cl.size() - 1);
            if (!x.low.matches("ist|war") || after || !w.adjective(last.low) || last.low.matches(DATIVE_ADJECTIVES)) return null;
            for (int k = j + 2; k < cl.size(); k++) if (!cl.get(k).text.equals(cl.get(k).low)) return null;
        }
        if (one && many && a.low.equals("der") && g == 2 && verbMany) one = false;                 // Der Mädchen spielen
        if (one) {
            if (verbMany && !verbOne) {
                // Die Zug sind voll: article and verb say more than one
                String pl = info.plural();
                if (!a.low.matches("die|.*e") || pl.isEmpty() || after) return null;
                String fix = phrase(cl, i, j, d, 3, NOM, pl, w);
                return fix == null ? null : LearnerCheck.issue(a, n, fix, "NUMBER",
                        "The article and the verb are in the plural, so the noun too: „" + fix + "“.",
                        "حرف تعریف و فعل جمع‌اند، پس اسم هم باید جمع باشد: «" + fix + "».");
            }
            // Die Apfel isst Reza: the object first
            String fix = phrase(cl, i, j, d, g, after ? ACC : NOM, n.text, w);
            return fix == null ? null : gender(cl, i, j, fix, info, g);
        }
        if (after) return null;
        String fix = phrase(cl, i, j, d, 3, NOM, n.text, w);
        if (verbMany) return fix == null ? null : gender(cl, i, j, fix, info, 3);
        // Der Studenten ist krank: a weak noun in the singular, whose ending GermanCase explains
        if (info.pluralOnly || j != i + 1) return null;
        if (n.text.equals(GermanCase.weakForm(info)))
            return GermanCase.genitiveSubject(s, cl, w);
        return both(cl, i, j, x, d, info, g, x.low, LearnerCheck.formFor(x.low, l, 1 << 5), w);
    }

    /** One or more: „Das Mädchen ist“ or „Die Mädchen sind“; the learner knows which is meant. */
    private static Exercises.Issue both(List<LearnerCheck.Tok> cl, int i, int j, LearnerCheck.Tok x, Det d, Nouns.Info info, int g, String one,
                                        String many, LearnerCheck.Words w) {
        String sg = phrase(cl, i, j, d, g, NOM, info.noun, w), pl = phrase(cl, i, j, d, 3, NOM, cl.get(j).text, w);
        if (sg == null || many == null) return null;
        List<String> r = new ArrayList<>();
        r.add(sg + " " + one);
        String en = "„" + info.noun + "“ is " + GENDER_EN[g] + ". One: „" + sg + " " + one + "“",
                fa = "اسم «" + info.noun + "» " + GENDER_FA[g] + " است. یکی: «" + sg + " " + one + "»";
        if (pl != null) {
            r.add(pl + " " + many);
            en += "; more than one: „" + pl + " " + many + "“";
            fa += "؛ چندتا: «" + pl + " " + many + "»";
        }
        return new Exercises.Issue(cl.get(i).start, x.end - cl.get(i).start, en + ".", r, LearnerCheck.PREFIX + "NUMBER", fa + ".");
    }
}
