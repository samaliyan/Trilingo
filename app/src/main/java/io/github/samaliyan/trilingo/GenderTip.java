package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * A tip on the gender of a German noun, from the rules of the grammar lesson "gender from the word ending"
 * (de-gender-endings), kept here as the app's one table of them for Learn's tip and Review's reason
 * ({@link ReviewGender}) alike: the ending rule the noun follows ({@link #rule}: -ung → die, -chen → das,
 * -ling → der …), the form for women in -in (its stem a der noun: Lehrerin → Lehrer), the infinitive made a
 * noun ({@link #infinitive}: das Kochen), the note that not every noun in -er is der, or, for a real compound
 * ({@link #compoundHead}), that its last part decides (die Tür → die Haustür). A rule is only given when the
 * noun's own article agrees with it, so a tip never teaches a wrong gender. The colours of the articles are
 * the app's (der blue, die red, das green). Pure Java.
 */
final class GenderTip {
    private GenderTip() {
    }

    /** The colour of an article as the app shows it everywhere: at least 4.5:1 on every light card, tinted ones too. */
    static int color(String article, boolean dark) {
        switch (article == null ? "" : article) {
            case "der": return dark ? 0xFF7AB0FF : 0xFF1D5BE0;
            case "die": return dark ? 0xFFF87171 : 0xFFCF2222;
            default: return dark ? 0xFF4ADE80 : 0xFF137537;
        }
    }

    /** Kinds of {@link Rule}: an ending, the small forms (-chen, -lein), a form for women (-in), an infinitive. */
    static final int ENDING = 0, SMALL = 1, FEMALE = 2, INFINITIVE = 3;

    /**
     * One rule of the lesson "gender from the word ending": the endings that count ({@link #forms}), the ones
     * it is named by ({@link #named}), the article it gives, whether it has (as good as) no exceptions, and its
     * examples. The one table of these rules, for Learn's tip and Review's reason alike.
     */
    static final class Rule {
        final int kind;
        final String article;
        final boolean always;
        final String[] named, forms;
        /** Ends that do not count, as patterns of the whole word (-tum after a consonant is no -um: der Irrtum). */
        final String[] not;
        /** "die Wohnung, die Zeitung". */
        final String examples;

        Rule(int kind, String article, boolean always, String[] named, String[] forms, String[] not, String examples) {
            this.kind = kind;
            this.article = article;
            this.always = always;
            this.named = named;
            this.forms = forms;
            this.not = not;
            this.examples = examples;
        }

        /** The ending of {@code low} (a lower-case noun at least two letters longer) that counts for this rule, or null. */
        String ending(String low) {
            for (String n : not) if (low.matches(n)) return null;
            for (String f : forms) if (low.endsWith(f) && low.length() >= f.length() + 2) return f;
            return null;
        }

        /** The rule in a sentence, in Persian ({@code fa}) or English: "Nouns ending in -ung are always die: …". */
        String text(boolean fa) {
            return text(fa, null);
        }

        /** As {@link #text(boolean)}, with {@code example} ("die Zeitung") in place of the rule's own examples when not null. */
        String text(boolean fa, String example) {
            String ex = example != null ? example : fa ? examples.replace(", ", "، ") : examples;
            switch (kind) {
                case SMALL:
                    return fa ? "پسوندهای \u200E-chen\u200E و \u200E-lein\u200E اسم را کوچک می‌کنند و این اسم‌ها همیشه das می‌گیرند: " + ex + "."
                            : "The small-form endings -chen and -lein always make a noun das: " + ex + ".";
                case FEMALE:
                    return fa ? "اسم‌هایی که با پسوند \u200E-in\u200E برای زن‌ها ساخته می‌شوند همیشه die می‌گیرند: " + ex + "."
                            : "Nouns for women made with -in are always die: " + ex + ".";
                case INFINITIVE:
                    return fa ? "وقتی مصدر به اسم تبدیل می‌شود، همیشه das می‌گیرد: " + ex + "."
                            : "An infinitive used as a noun is always das: " + ex + ".";
                default:
                    StringBuilder e = new StringBuilder();
                    for (int i = 0; i < named.length; i++) {
                        if (i > 0) e.append(fa ? " یا " : " or ");
                        e.append(fa ? "\u200E-" + named[i] + "\u200E" : "-" + named[i]);
                    }
                    if (fa) return "اسم‌هایی که به " + e + " ختم می‌شوند " + (always ? "همیشه " : "معمولاً ") + article + " می‌گیرند: " + ex + ".";
                    return "Nouns ending in " + e + " are " + (always ? "always " : "usually ") + article + ": " + ex + ".";
            }
        }
    }

    private static final String[] NONE = new String[0];

    private static Rule ending(String article, boolean always, String examples, String... endings) {
        return new Rule(ENDING, article, always, endings, endings, NONE, examples);
    }

    /**
     * The lesson's ending rules, longest endings first where they overlap (-tion before -ion). -um is usually
     * das (das Datum), but not -tum after a consonant (der Irrtum, das Eigentum) nor -aum (der Baum, der Raum).
     */
    private static final Rule[] RULES = {
            ending("die", true, "die Wohnung, die Zeitung", "ung"),
            ending("die", true, "die Freiheit, die Gesundheit", "heit"),
            ending("die", true, "die Möglichkeit", "keit"),
            ending("die", true, "die Freundschaft, die Mannschaft", "schaft"),
            // -ion alone has exceptions (das Stadion, der Spion): -tion and -sion have none
            ending("die", true, "die Information, die Diskussion", "tion", "sion"),
            ending("die", false, "die Region, die Religion", "ion"),
            ending("die", true, "die Universität", "tät"),
            new Rule(SMALL, "das", true, new String[]{"chen", "lein"}, new String[]{"chen", "lein"}, NONE, "das Mädchen, das Brötchen"),
            ending("das", false, "das Dokument", "ment"),
            new Rule(ENDING, "das", false, new String[]{"um"}, new String[]{"um"}, new String[]{".*[^aeiouäöü]tum", ".*aum"},
                    "das Museum, das Datum"),
            ending("der", false, "der Frühling, der Lehrling", "ling"),
            ending("der", false, "der Tourismus", "ismus"),
            ending("der", false, "der Motor", "or"),
            ending("der", false, "der Friseur, der Ingenieur", "eur"),
            ending("die", true, "die Bäckerei, die Metzgerei", "erei"),
            ending("die", false, "die Polizei, die Partei", "ei"),
            ending("die", false, "die Familie, die Energie", "ie"),
            ending("die", false, "die Musik, die Fabrik", "ik"),
            ending("die", false, "die Natur, die Kultur", "ur"),
            ending("die", true, "die Konferenz, die Intelligenz", "enz"),
            ending("die", false, "die Garage, die Etage", "age"),
            ending("die", false, "die Lampe, die Tasche", "e"),
    };

    /**
     * Nouns in -chen that are no small forms: der Kuchen, der Knochen, der Rachen, der Drachen, and the Zeichen
     * family (das Zeichen, Kennzeichen, Fragezeichen, Abzeichen, Sternzeichen …), and the plural die Sachen
     * (Badesachen). An infinitive (das Kochen) is
     * none either: see {@link #rule}.
     */
    private static final String[] NOT_SMALL = {"zeichen", "kuchen", "knochen", "rachen", "drachen", "sachen"};

    /**
     * Endings of a female form in -in (die Lehrerin, die Freundin, die Autorin) for when no nouns are known to
     * test its stem with ({@link #femaleForm}); not -in alone (die Medizin, der Termin). "ärztin" is a word of
     * its own too (die Ärztin).
     */
    private static final String[] FEMALE_FORMS = {"erin", "istin", "antin", "entin", "ärztin", "ktin", "eurin", "ndin", "orin"};
    private static final Set<String> WHOLE_FEMALE = new HashSet<>(Arrays.asList("ärztin"));
    private static final Rule FEMALE_RULE = new Rule(FEMALE, "die", true, new String[]{"in"}, FEMALE_FORMS, NONE, "die Lehrerin, die Ärztin");
    private static final Rule INFINITIVE_RULE = new Rule(INFINITIVE, "das", true, new String[]{"en"}, new String[]{"en"}, NONE, "das Essen, das Leben");

    /** Days, months and seasons: der. */
    private static final Set<String> TIMES = new HashSet<>(Arrays.asList("Montag", "Dienstag", "Mittwoch", "Donnerstag",
            "Freitag", "Samstag", "Sonnabend", "Sonntag", "Januar", "Februar", "März", "April", "Mai", "Juni", "Juli",
            "August", "September", "Oktober", "November", "Dezember", "Frühling", "Sommer", "Herbst", "Winter"));

    /** Whether {@code noun} is a day, a month or a season (der Montag, der Mai, der Winter). */
    static boolean isTime(String noun) {
        String w = Text.clean(noun == null ? "" : noun);
        return !w.isEmpty() && TIMES.contains(Compounds.capital(w.toLowerCase(Locale.GERMAN)));
    }

    /** "Days, months and seasons are der: …", with {@code example} ("der Montag") or the rule's own examples (null). */
    static String timesText(boolean fa, String example) {
        if (fa) return "اسم روزها، ماه‌ها و فصل‌ها der می‌گیرد: " + (example != null ? example : "der Montag، der Mai، der Winter") + ".";
        return "Days, months and seasons are der: " + (example != null ? example : "der Montag, der Mai, der Winter") + ".";
    }

    /** As {@link #rule(String, String, Predicate, Predicate)}, with no nouns to test a female form's stem with. */
    static Rule rule(String noun, String article, Predicate<String> isVerb) {
        return rule(noun, article, isVerb, null);
    }

    /**
     * The rule {@code noun} falls under by its form, or null: an ending rule whatever {@code article} is (a noun
     * with another article is an exception to it), the female -in for a form for women ({@link #femaleForm};
     * {@code isMasculine}: a der noun, may be null), and the infinitive rule only for an infinitive
     * ({@code isVerb}, may be null; see {@link #infinitive}) that is das (der Laden is no infinitive made a
     * noun). A noun in -chen that is an infinitive or ends in one (das Kochen, das Kinderlachen, das
     * Verbrechen) or is of the Zeichen family is no small form. Short words (Tor, Raum) are left out. The
     * caller compares {@link Rule#article} with the noun's article.
     */
    static Rule rule(String noun, String article, Predicate<String> isVerb, Predicate<String> isMasculine) {
        String w = Text.clean(noun == null ? "" : noun);
        if (w.length() < 3) return null;
        String low = w.toLowerCase(Locale.GERMAN);
        boolean infinitive = low.endsWith("en") && isVerb != null && isVerb.test(low);
        for (Rule r : RULES) {
            if (r.ending(low) == null) continue;
            if (r.kind == SMALL && (notSmall(low) || infinitiveEnd(low, isVerb))) continue;     // das Kochen, das Zeichen
            return r;
        }
        if (femaleForm(w, isMasculine)) return FEMALE_RULE;
        if (infinitive && article != null && article.trim().equalsIgnoreCase("das")) return INFINITIVE_RULE;
        return null;
    }

    private static boolean notSmall(String low) {
        for (String n : NOT_SMALL) if (low.endsWith(n)) return true;
        return false;
    }

    /**
     * Whether {@code low} is an infinitive or ends in one of 5 letters or more after 2 letters or more (das
     * Gebrechen, das Kinderlachen, das Kriegsverbrechen; not das Frauchen: F + rauchen).
     */
    private static boolean infinitiveEnd(String low, Predicate<String> isVerb) {
        if (isVerb == null || !low.endsWith("en")) return false;
        if (isVerb.test(low)) return true;
        for (int i = 2; i <= low.length() - 5; i++) if (isVerb.test(low.substring(i))) return true;
        return false;
    }

    /** Whether {@code noun} ends in -chen or -lein but is no small form (der Kuchen, das Zeichen, das Kochen, das Verbrechen). */
    static boolean smallLookalike(String noun, Predicate<String> isVerb) {
        String low = Text.clean(noun == null ? "" : noun).toLowerCase(Locale.GERMAN);
        if (low.length() < 6 || !low.endsWith("chen") && !low.endsWith("lein")) return false;
        return notSmall(low) || infinitiveEnd(low, isVerb);
    }

    /**
     * Whether {@code noun} (of gender die) is a female form made with -in: its stem is a der noun
     * ({@code isMasculine}): Lehrerin → Lehrer, Köchin → Koch, Ärztin → Arzt, Kollegin → Kollege, Türkin →
     * Türke; also one of the endings of {@link #FEMALE_FORMS} (Haushälterin, Autorin). Not die Medizin or die
     * Disziplin.
     */
    static boolean femaleForm(String noun, Predicate<String> isMasculine) {
        String w = Text.clean(noun == null ? "" : noun);
        if (w.length() < 5 || !w.endsWith("in")) return false;
        String low = w.toLowerCase(Locale.GERMAN);
        for (String f : FEMALE_FORMS)
            if (low.endsWith(f) && (WHOLE_FEMALE.contains(f) ? low.length() >= f.length() : low.length() > f.length() + 1))
                return true;
        if (isMasculine == null) return false;
        String stem = w.substring(0, w.length() - 2);
        String plain = withoutUmlaut(stem);
        for (String s : new String[]{stem, stem + "e", plain, plain + "e"}) if (s.length() >= 3 && isMasculine.test(s)) return true;
        return false;
    }

    /** The stem with its last umlaut taken off (Köch → Koch, Ärzt → Arzt); unchanged without one. */
    private static String withoutUmlaut(String s) {
        for (int i = s.length() - 1; i >= 0; i--) {
            int k = "äöüÄÖÜ".indexOf(s.charAt(i));
            if (k >= 0) return s.substring(0, i) + "aouAOU".charAt(k) + s.substring(i + 1);
        }
        return s;
    }

    /** Whether a word is a der noun of {@code n} as its singular headword (for {@link #femaleForm}). */
    static Predicate<String> masculine(Nouns n) {
        return t -> {
            Nouns.Info i = n == null ? null : n.exact(t);
            return i != null && t.equals(i.noun) && i.genders.contains("m");
        };
    }

    /**
     * Whether a word, in small letters, is a verb's infinitive ("kochen", "lachen", "rauschen"): a verb the
     * conjugation tables know, else a word the German dictionary ({@code dict}) has as a verb, else one it does
     * not have at all that the word list ({@code words}) writes in small letters with a form of a verb beside it
     * (rauscht, klatschte). Not "gestern", "eigen" (the dictionary's adverb and adjective), "weihnachten" nor
     * "gewissen" (no verb ge|wissen). Either may be null.
     */
    static Predicate<String> infinitive(Dict dict, Words words) {
        return new Infinitive(dict, words);
    }

    /** The test of {@link #infinitive}; also tells whether a noun in -er is made from a verb ({@link #makesAgent}). */
    private static final class Infinitive implements Predicate<String> {
        private final Dict dict;
        private final Words words;

        Infinitive(Dict dict, Words words) {
            this.dict = dict;
            this.words = words;
        }

        @Override
        public boolean test(String v) {
            String low = Text.clean(v == null ? "" : v).toLowerCase(Locale.GERMAN);
            if (!GermanVerbs.isInfinitive(low)) return false;
            if (known(low)) return true;
            Dict.Entry e = dict == null ? null : dict.exact(low);
            if (e != null) return hasKind(e, "verb");
            if (words == null || words.rank(low) < 0 || !low.equals(words.canonical(low))) return false;
            String stem = low.substring(0, low.length() - (low.endsWith("ern") || low.endsWith("eln") ? 1 : 2));
            for (String f : new String[]{stem + "t", stem + "te", stem + "et", stem + "st", "ge" + stem + "t"})
                if (words.rank(f) >= 0 && f.equals(words.canonical(f))) return true;
            return false;
        }

        /** A verb of the conjugation tables; a ge- word they only guess as ge + verb (gewissen: das Gewissen) is not. */
        private static boolean known(String low) {
            String l = GermanVerbs.knownLemma(low);
            return l != null && l.equals(low) && (!low.startsWith("ge") || GermanVerbs.isIrregular(low));
        }

        /**
         * Whether a noun in -er with {@code stem} (lehr for Lehrer) is made from a verb: the verb is one of the
         * tables or of the dictionary (not only of the word list), and the stem is no adjective, number or
         * pronoun of its own (der Reiche, der Achter, der Einer are not made from reichen, achten, einen).
         */
        boolean makesAgent(String stem) {
            if (NOT_AGENTS.contains(stem)) return false;
            Dict.Entry own = dict == null ? null : dict.exact(stem);
            if (own != null && (hasKind(own, "adjective") || hasKind(own, "number") || hasKind(own, "pronoun") || hasKind(own, "determiner")))
                return false;
            for (String v : new String[]{stem + "en", stem + "n"})
                if (GermanVerbs.isInfinitive(v) && (known(v) || hasKind(dict == null ? null : dict.exact(v), "verb"))) return true;
            return false;
        }
    }

    /** Stems of nouns in -er that look made from a verb but are not (der Irre, der Krieger, der Schauer, der Schoner, der Bitter). */
    private static final java.util.Set<String> NOT_AGENTS = new java.util.HashSet<>(java.util.Arrays.asList(
            "irr", "krieg", "schau", "schon", "leid", "gebiet", "bitt"));

    private static boolean hasKind(Dict.Entry e, String kind) {
        if (e == null) return false;
        for (java.util.List<Lookup.Sense> ss : e.targets.values()) for (Lookup.Sense s : ss) if (s.pos.startsWith(kind)) return true;
        return false;
    }

    /** As {@link #tip(String, String, Lang, Predicate, Predicate, String, String)}, with no nouns to test a female form's stem with. */
    static String tip(String noun, String article, Lang explain, Predicate<String> isVerb, String lastPart, String lastArticle) {
        return tip(noun, article, explain, isVerb, null, lastPart, lastArticle);
    }

    /**
     * The tip for {@code noun} with its {@code article} (der, die or das), in {@code explain} (Persian, else English);
     * null when no rule fits. {@code isVerb} tells an infinitive ("lehren", "essen"; see {@link #infinitive}),
     * {@code isMasculine} a der noun (see {@link #masculine}); either may be null. {@code lastPart} and
     * {@code lastArticle} are the last part of a compound and its article (null when the noun is no compound;
     * see {@link #compoundHead}).
     */
    static String tip(String noun, String article, Lang explain, Predicate<String> isVerb, Predicate<String> isMasculine,
                      String lastPart, String lastArticle) {
        if (noun == null || article == null || noun.length() < 3 || !Character.isUpperCase(noun.charAt(0))) return null;
        String a = article.trim().toLowerCase(Locale.ROOT);
        if (!a.equals("der") && !a.equals("die") && !a.equals("das")) return null;
        boolean fa = explain == Lang.FA;
        String low = noun.toLowerCase(Locale.GERMAN);
        if (TIMES.contains(noun) && a.equals("der")) return timesText(fa, null);
        Rule r = rule(noun, a, isVerb, isMasculine);
        // die Hausaufgabe: "the last part decides, die Aufgabe" says more than "-e is usually die"
        if (r != null && a.equals(r.article) && low.endsWith("e")) {
            String c = compound(noun, a, fa, lastPart, lastArticle);
            if (c != null) return c;
        }
        if (r != null) return a.equals(r.article) ? r.text(fa) : compound(noun, a, fa, lastPart, lastArticle);   // an exception: no rule
        if (low.endsWith("er") && low.length() > 4) {
            String stem = low.substring(0, low.length() - 2);
            boolean fromVerb = isVerb instanceof Infinitive ? ((Infinitive) isVerb).makesAgent(stem)
                    : !NOT_AGENTS.contains(stem) && isVerb != null && (isVerb.test(stem + "en") || isVerb.test(stem + "n"));
            if (a.equals("der") && fromVerb)
                return fa ? "اگر با پسوند \u200E-er\u200E از فعل اسمِ شخص یا ابزار بسازیم، آن اسم معمولاً der می‌گیرد: der Lehrer، der Fahrer."
                        : "Nouns in -er made from a verb (a person or a tool) are usually der: der Lehrer, der Fahrer.";
            if (!a.equals("der")) {
                String c = compound(noun, a, fa, lastPart, lastArticle);
                if (c != null) return c;
                return fa ? "هر اسمی که به \u200E-er\u200E ختم شود der نمی‌گیرد: das Zimmer، die Mutter. این اسم را با حرف تعریفش حفظ کنید."
                        : "Not every noun in -er is der: das Zimmer, die Mutter. Learn this one with its article.";
            }
        }
        return compound(noun, a, fa, lastPart, lastArticle);
    }

    // ------------------------------------------------------------------ compounds

    /** From this rank on a word of the word list is not common enough to be a part of a compound line (Nager in Teenager). */
    private static final int COMMON = 15000;
    /**
     * Beginnings that are a prefix or a piece of a longer word, not a word a compound starts with (Pro-gramm,
     * Ver-stand, Foto-graf, Uni-form, Para-meter, Gen-darm, Kap-elle, Tali-ban, All-eingang, Her-mann …).
     */
    private static final Set<String> FRAGMENTS = new HashSet<>(Arrays.asList(
            "ab", "an", "auf", "aus", "bei", "ein", "mit", "nach", "vor", "zu", "um", "über", "unter", "durch",
            "gegen", "hinter", "ver", "vers", "verb", "ent", "emp", "er", "ge", "be", "zer", "miss", "un", "ur", "pro", "prä",
            "trans", "tran", "mini", "minis", "teen", "tab", "schoko", "kom", "komm", "kon", "sub", "super", "ultra",
            "multi", "anti", "inter", "mono", "bio", "öko", "dar", "her", "hin", "wider", "wieder", "zusammen", "fort",
            "nieder", "heraus", "überein", "gen", "red", "kombi", "mikro", "spa", "kap", "lei", "ken", "garde", "foto",
            "dia", "uni", "para", "pas", "pa", "ma", "mara", "tali", "all", "allein", "lang", "bal", "gel"));
    /**
     * Nouns that split into words but are no compounds of them (das Programm is no Gramm, der Teenager no Nager,
     * der Diebstahl no Stahl, der Maulwurf no Wurf).
     */
    private static final Set<String> NOT_COMPOUNDS = new HashSet<>(Arrays.asList("programm", "transport", "minister",
            "schriftsteller", "teenager", "schokolade", "tabelle", "kommode", "verbreiten", "verstand", "ballast",
            "gelaber", "verbleib", "alleingang", "darsteller", "außenseiter", "langweiler", "hermann", "diebstahl",
            "maulwurf", "ohrfeige", "armbrust", "greenhorn", "malware"));
    /** Common 3-letter nouns that end real compounds (die Haustür, der Bahnhof); another 3-letter end is too likely a piece (Kommode: Ode). */
    private static final Set<String> SHORT_HEADS = new HashSet<>(Arrays.asList("tür", "uhr", "tag", "zug", "weg", "hof", "bad",
            "tee", "eis", "arm", "ohr", "bus", "rad", "bau", "ort", "rat", "hut", "tal", "see", "typ"));

    /**
     * The last part of {@code noun} (of {@code gender}: "m", "f" or "n") as a real compound, as a noun ("Tür" for
     * Haustür, "Angebot" for Sonderangebot), or null; the one compound check of Learn's tip and Review's reason.
     * No compound line is better than a wrong one, so only when the word parts ({@code split}, from
     * {@link Compounds}, typo not corrected) are two or more, the noun is not one known to only look like a
     * compound (Teenager, Schriftsteller), and the longest common noun at its end that leaves a word before it
     * ({@link #firstPart}: a noun, a verb's stem or an adjective of the dictionary, of 3 letters or more and not
     * a prefix or piece such as Pro, Ver, Foto, Uni) is a singular noun of the dictionary (or a compound of
     * such words itself: Haltestelle), common ({@code words}: rank under {@link #COMMON}), of 4 letters or more
     * (or a common short noun: Tür, Tag) and of the same one gender as the noun. Any of the data may be null:
     * then none.
     */
    static String compoundHead(String noun, String gender, Compounds.Split split, Nouns n, Words words, Dict dict) {
        if (noun == null || gender == null || split == null || split.corrected || split.parts == null || split.parts.size() < 2
                || n == null || words == null || dict == null) return null;
        String w = Text.clean(noun);
        if (w.length() < 6 || NOT_COMPOUNDS.contains(w.toLowerCase(Locale.GERMAN))) return null;
        String head = head(w, n, words, dict, true);
        Nouns.Info li = head == null ? null : n.exact(head);
        return li != null && li.genders.size() == 1 && li.genders.get(0).equals(gender) ? head : null;
    }

    /** The longest common noun at the end of {@code w} with a word before it, or null; {@code deeper}: the noun may be a compound itself. */
    private static String head(String w, Nouns n, Words words, Dict dict, boolean deeper) {
        for (int i = 3; i <= w.length() - 3; i++) {
            String tail = Compounds.capital(w.substring(i).toLowerCase(Locale.GERMAN));
            if (headNoun(tail, n, words, dict, deeper) && firstPart(w.substring(0, i), n, words, dict)) return tail;
        }
        return null;
    }

    /** Whether {@code tail} ("Tür") is a common singular noun of the dictionary, or a compound of such words ({@code deeper}). */
    private static boolean headNoun(String tail, Nouns n, Words words, Dict dict, boolean deeper) {
        String low = tail.toLowerCase(Locale.GERMAN);
        if (low.length() < 3 || low.length() == 3 && !SHORT_HEADS.contains(low)) return false;
        Nouns.Info li = n.exact(tail);
        if (li == null || !tail.equals(li.noun) || !common(tail, words)) return false;
        return hasKind(dict.exact(tail), "noun") || deeper && head(tail, n, words, dict, false) != null;
    }

    /**
     * Whether {@code first} (the start of a compound, maybe with a linking -s, -es, -n, -en, -er, -e or -ens:
     * Geburts-, Kinder-, Schul-) is a word a compound starts with: a common noun of the dictionary (Haus, Kind),
     * the stem of a common verb of it (Wohn-, Schreib-, Halte-) or a common adjective of it (Kühl-); 3 letters or
     * more and not a prefix or piece of a word ({@link #FRAGMENTS}).
     */
    private static boolean firstPart(String first, Nouns n, Words words, Dict dict) {
        String f = first.toLowerCase(Locale.GERMAN);
        java.util.List<String> forms = new java.util.ArrayList<>();
        forms.add(f);
        for (String link : new String[]{"ens", "es", "en", "er", "s", "n", "e"})
            if (f.endsWith(link)) forms.add(f.substring(0, f.length() - link.length()));
        for (String c : forms) {
            if (c.length() < 3 || FRAGMENTS.contains(c)) continue;
            for (String noun : new String[]{Compounds.capital(c), Compounds.capital(c) + "e"}) {
                Nouns.Info i = n.exact(noun);
                if (i != null && common(noun, words) && hasKind(dict.exact(i.noun), "noun")) return true;
            }
            for (String verb : new String[]{c + "en", c + "n"})
                if (common(verb, words) && hasKind(dict.exact(verb), "verb")) return true;
            if (common(c, words) && hasKind(dict.exact(c), "adjective")) return true;
        }
        return false;
    }

    private static boolean common(String word, Words words) {
        int r = words.rank(word);
        return r >= 0 && r < COMMON;
    }

    /**
     * Whether {@code noun} ends in a noun of several genders that has {@code gender} too, after 3 letters or more
     * (das Haupttor, das Garagentor: das Tor or der Tor): its gender comes from that noun, so an ending rule it
     * does not follow (-or: usually der) is no exception to point out.
     */
    static boolean endsInMixedNoun(String noun, String gender, Nouns n) {
        String w = Text.clean(noun == null ? "" : noun);
        if (n == null || gender == null) return false;
        for (int i = 3; i <= w.length() - 3; i++) {
            String tail = Compounds.capital(w.substring(i).toLowerCase(Locale.GERMAN));
            Nouns.Info li = n.exact(tail);
            if (li != null && tail.equals(li.noun) && li.genders.size() > 1 && li.genders.contains(gender)) return true;
        }
        return false;
    }

    /** "The last part decides: die Tür → die Haustür", when the noun is a compound whose last part has its article. */
    private static String compound(String noun, String a, boolean fa, String lastPart, String lastArticle) {
        if (lastPart == null || lastArticle == null || lastPart.isEmpty() || lastPart.equalsIgnoreCase(noun)
                || NOT_COMPOUNDS.contains(noun.toLowerCase(Locale.GERMAN))
                || !a.equals(lastArticle.trim().toLowerCase(Locale.ROOT)) || !noun.toLowerCase(Locale.GERMAN).endsWith(lastPart.toLowerCase(Locale.GERMAN)))
            return null;
        return compoundText(a, lastPart, noun, fa);
    }

    /** "In a compound noun the last part decides the gender: die Tür → die Haustür." ({@code a}: the article). */
    static String compoundText(String a, String lastPart, String noun, boolean fa) {
        String pair = a + " " + lastPart + " → " + a + " " + noun;
        return fa ? "حرف تعریف اسم مرکب همان حرف تعریف بخش آخر آن است: " + pair + "."
                : "In a compound noun the last part decides the gender: " + pair + ".";
    }
}
