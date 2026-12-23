package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The word meant at a place of a text, in its dictionary form, with its entry of the built-in dictionary: the "an" of
 * "Navid kommt in Berlin an" is ankommen, "Ihre Angaben" are die Angabe (not angeben), "ich weiß" is wissen, Neda's
 * "turn" a noun. The base forms are {@link Resolver}'s; here the sentence decides which of them it is. The word sheet,
 * the Reader's colours and "Find new words" use this. Pure Java.
 */
final class WordInText {
    static final class Found {
        /** Its dictionary form: the sheet's title, and what Save keeps. */
        final String word;
        /** As it stands in the sentence: the word, or "kommt … an" for a verb in two parts. */
        final String written;
        /** What the built-in dictionary says about it, only the word kind meant; null when it has no entry. */
        final Lookup entry;
        /** A person's name (Frau Klein, Mr Brook): no word to look up. */
        final boolean name;
        /**
         * Without an entry: what the dictionary knows of it, no form of the word (Amt of Gesundheitsamt, winken of
         * abwinken, Sonntag of sonntags); of a name, the word it also is (Frau Klein: klein); else null.
         */
        final Lookup part;

        Found(String word, String written, Lookup entry, boolean name, Lookup part) {
            this.word = word;
            this.written = written;
            this.entry = entry;
            this.name = name;
            this.part = part;
        }

        /** A town, a country, a feast: in the dictionary as a name (Köln: Cologne). */
        boolean proper() {
            return entry != null && entry.results.get(0).senses.get(0).pos.equals("proper noun");
        }

        /** The meaning in two lines, "" without an entry. */
        String meaning() {
            return entry == null ? "" : Notebook.summary(entry);
        }
    }

    private final Resolver lists;
    private final SeparatedVerbs verbs;

    /** @param german the German level list, or null */
    WordInText(Resolver lists, Levels german) {
        this.lists = lists;
        verbs = new SeparatedVerbs(lists, german);
    }

    SeparatedVerbs verbs() {
        return verbs;
    }

    /** A word on its own (a word list, a caption): only its spelling says what it is. */
    Found find(String word, Lang lang, long now) {
        return find(word, lang, null, -1, now);
    }

    /** As {@link #find(String, Lang, long)}, kept: the Reader asks for each word of a text again whenever it is opened. */
    Found kept(String word, Lang lang) {
        String key = lang.code + word;
        Found f = kept.get(key);
        if (f != null) return f;
        if (kept.size() > 6000) kept.clear();
        f = find(word, lang, 0);
        kept.put(key, f);
        return f;
    }

    private final Map<String, Found> kept = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The word at {@code at} of its sentence.
     * @param sentence the sentence, or null
     * @param at       where the word begins in it; -1 when not known (then its first place there)
     */
    Found find(String word, Lang lang, String sentence, int at, long now) {
        String w = word.replace('’', '\'');
        Place p = Place.of(sentence, at, w);
        SeparatedVerbs.Verb v = lang == Lang.DE && p != null ? verbs.at(sentence, p.at()) : null;
        return v != null ? verb(v.infinitive, v.written(sentence), p, now) : find(w, lang, p, true, now);
    }

    /** @param phrases whether "of course" and "look for" are one word */
    private Found find(String w, Lang lang, Place p, boolean phrases, long now) {
        Found f = p == null || !phrases ? null : phrase(p, lang, now);
        if (f == null && !w.isEmpty()) f = lang == Lang.DE ? german(w, p, now) : lang == Lang.EN ? english(w, p, phrases, now) : null;
        return f != null ? f : found(w, w, null);
    }

    /**
     * Every word of a text, single words only (course of "of course", looked for: look), by its place; a verb in two
     * parts once, at its first part. For "Find new words".
     */
    Map<Integer, Found> all(String text, Lang lang, long now) {
        Map<Integer, Found> out = new java.util.LinkedHashMap<>();
        Place p = Place.read(text);
        Map<Integer, SeparatedVerbs.Verb> parts = parts(text, lang);
        for (p.i = 0; p.i < p.tokens.size(); p.i++) {
            if (!Place.word(p.token(0))) continue;
            SeparatedVerbs.Verb v = parts.get(p.at());
            if (v == null) out.put(p.at(), find(p.token(0), lang, p, false, now));
            else if (v.at == p.at()) out.put(p.at(), verb(v.infinitive, v.written(text), p, now));
        }
        return out;
    }

    /** The two parts of each separated verb of the text, by their places. */
    private Map<Integer, SeparatedVerbs.Verb> parts(String text, Lang lang) {
        Map<Integer, SeparatedVerbs.Verb> out = new java.util.HashMap<>();
        if (lang == Lang.DE) for (SeparatedVerbs.Verb v : verbs.in(text)) {
            out.put(v.at, v);
            out.put(v.prefixAt, v);
        }
        return out;
    }

    /**
     * What the words of a text are that their spelling alone does not say, by their places: both parts of "kommt … an"
     * ankommen, of "looking for" look for, and "" for the name after Herr or Mr. For the Reader, which asks about each
     * spelling once.
     */
    Map<Integer, String> special(String text, Lang lang) {
        Map<Integer, String> out = new java.util.HashMap<>();
        for (Map.Entry<Integer, SeparatedVerbs.Verb> e : parts(text, lang).entrySet()) out.put(e.getKey(), e.getValue().infinitive);
        Place p = Place.read(text);
        for (p.i = 0; p.i < p.tokens.size(); p.i++) {
            if (!Place.word(p.token(0))) continue;
            boolean name = name(p, lang);
            Found f = name || out.containsKey(p.at()) ? null : phrase(p, lang, 0);
            if (f == null && lang == Lang.EN && !name) f = phrasal(p, 0);
            if (f != null) out.put(p.at(), f.word);
            else if (name) out.put(p.at(), "");
        }
        return out;
    }

    // ------------------------------------------------------------------ phrases

    /** Words that mean something else together; shown as one where the dictionary has them. */
    private static final String[] ENGLISH = {"there is", "of course", "by the way", "next to", "at least", "at last", "at first", "instead of",
            "because of", "in front of", "as well", "such as", "supposed to", "used to", "all right", "each other", "a few", "a bit", "a lot", "a lot of",
            "on time", "no one", "so far", "right now", "for example"};
    private static final String[] GERMAN = {"es gibt", "vor allem", "zum Beispiel", "zum Glück", "gar nicht", "noch einmal", "noch nicht", "noch nie",
            "nicht mehr", "immer wieder", "immer noch", "ein paar", "ein bisschen", "ein wenig", "Auf Wiedersehen", "in Ordnung", "nach Hause", "zu Hause",
            "zu Fuß", "gern geschehen", "auf jeden Fall", "auf keinen Fall"};
    /** The phrases of each word that is in one: a text's words are asked one by one, and most are in none. */
    private static final Map<String, List<String>> ENGLISH_BY = byWord(ENGLISH), GERMAN_BY = byWord(GERMAN);

    private static Map<String, List<String>> byWord(String[] phrases) {
        Map<String, List<String>> out = new java.util.HashMap<>();
        for (String whole : phrases) for (String w : new HashSet<>(Arrays.asList(whole.equals("es gibt") ? new String[]{"es", "gibt", "gab", "gäbe", "gebe"}
                : whole.toLowerCase(Locale.ROOT).split(" ")))) out.computeIfAbsent(w, k -> new ArrayList<>()).add(whole);
        return out;
    }

    /** The fixed phrase the word is part of (of course, zu Hause, es gibt), or null. */
    private Found phrase(Place p, Lang lang, long now) {
        List<String> phrases = (lang == Lang.DE ? GERMAN_BY : ENGLISH_BY).get(p.low(0));
        Dict d = dict(lang);
        if (d == null || phrases == null) return null;
        Found best = null;
        for (String whole : phrases) {
            String[] words = whole.toLowerCase(Locale.ROOT).split(" ");
            if (best != null && whole.length() < best.word.length()) continue;
            String as = whole.equals("es gibt") ? thereIs(p) : null;
            for (int back = 0; back < words.length && as == null; back++) {
                boolean same = true;
                StringBuilder b = new StringBuilder();
                for (int k = 0; k < words.length && same; k++) {
                    String t = p.low(k - back);
                    same = t.equals(words[k]) || whole.equals("there is") && k == 1 && t.matches("are|was|were|has|have|isn't|aren't|wasn't|weren't|will|must|might");
                    b.append(k == 0 ? "" : " ").append(p.token(k - back));
                }
                // is there, are there: a question
                if (!same && whole.equals("there is") && back == 0 && p.low(0).equals("there") && ASKED.contains(p.low(-1))) {
                    same = true;
                    b = new StringBuilder(p.token(-1) + " " + p.token(0));
                }
                String before = p.low(-back - 1), next = p.low(words.length - back);
                // I was used to it, not more than ten, a bit better, at first glance, a few: others stay as they are
                if (whole.equals("used to") && (ASKED.contains(before) || before.matches("be|been|get|got|getting")) || whole.equals("nicht mehr") && next.equals("als")
                        || whole.equals("there is") && back == 1 || whole.equals("so far") && next.matches("away|from")) same = false;
                if (same) as = b.toString();
            }
            if (as != null && d.exact(whole) != null) best = found(whole, as, d.lookup(whole, now));
        }
        return best;
    }

    /** "gibt es" or "es gibt" with nobody who gives: there is; else null. Only for the verb: "es" itself stays es. */
    private static String thereIs(Place p) {
        if (!p.low(0).matches("gibt|gab|gäbe|gebe")) return null;
        if (p.low(-1).equals("es")) return p.token(-1) + " " + p.token(0);
        if (!p.low(1).equals("es")) return null;
        String before = p.token(-1), first = p.low(-2);
        // Sara gibt es mir, der Mann gibt es ihr
        if (before.toLowerCase(Locale.GERMAN).matches("er|sie|ich|du|man|wer|der|die|das") || Names.person(before) && !Place.word(p.token(-2))
                || Place.word(before) && Character.isUpperCase(before.charAt(0)) && first.matches("der|die|das|ein|eine|(?:m|d|s)eine?|ihre?|unsere?")) return null;
        return p.token(0) + " " + p.token(1);
    }

    // ------------------------------------------------------------------ the sentence

    /** The word among the words and marks of its sentence. */
    private static final class Place {
        private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*|[^\\s\\p{L}\\p{N}]|\\n(?=\\s*\\n)");
        final List<String> tokens = new ArrayList<>();
        final List<Integer> starts = new ArrayList<>();
        /** The tokens in small letters. */
        private final List<String> low = new ArrayList<>();
        int i = -1;

        static Place of(String sentence, int at, String word) {
            if (sentence == null || sentence.isEmpty()) return null;
            Place p = read(sentence);
            for (int k = 0; k < p.tokens.size() && p.i < 0; k++)
                if (at < 0 ? p.tokens.get(k).equals(word) : at >= p.starts.get(k) && at < p.starts.get(k) + p.tokens.get(k).length()) p.i = k;
            return p.i < 0 ? null : p;
        }

        /** The whole text, at no word yet. */
        static Place read(String text) {
            Place p = new Place();
            Matcher m = TOKEN.matcher(text);
            while (m.find()) {
                String t = m.group().replace('’', '\'');
                p.tokens.add(t);
                p.low.add(t.toLowerCase(Locale.ROOT));
                p.starts.add(m.start());
            }
            return p;
        }

        int at() {
            return starts.get(i);
        }

        /** The token {@code by} places on, "" outside the sentence. */
        String token(int by) {
            int k = i + by;
            return k < 0 || k >= tokens.size() ? "" : tokens.get(k);
        }

        String low(int by) {
            int k = i + by;
            return k < 0 || k >= low.size() ? "" : low.get(k);
        }

        static boolean word(String t) {
            return !t.isEmpty() && Character.isLetter(t.charAt(0));
        }

        /** The word begins its sentence, a quotation or what follows a colon: there it has a capital of any kind. */
        boolean opens() {
            return i == 0 || !word(token(-1)) && !token(-1).equals(",") && !Character.isDigit(token(-1).charAt(0));
        }

        /** The words of its clause (between two marks, und, oder, aber), without the word itself. */
        List<String> clause(Set<String> joins) {
            int a = i, b = i;
            while (a > 0 && inside(tokens.get(a - 1), joins)) a--;
            while (b + 1 < tokens.size() && inside(tokens.get(b + 1), joins)) b++;
            List<String> out = new ArrayList<>(tokens.subList(a, i));
            out.addAll(tokens.subList(i + 1, b + 1));
            return out;
        }

        private static boolean inside(String t, Set<String> joins) {
            return Character.isLetterOrDigit(t.charAt(0)) && !joins.contains(t);
        }
    }

    private static final Set<String> TITLES = set("Herr Herrn Frau Dr Prof Mr Mrs Ms Miss Sir Aunt Uncle Professor Doktor Doctor Officer");
    /** Before a name, but as often before a thing: Tante Erna, ihrer Oma Geld schicken, mit der Familie Urlaub machen. */
    private static final Set<String> FAMILY = set("Familie Onkel Tante Opa Oma Schwester Bruder Pfleger Nurse");
    /** What a person is called by after Herr and Frau without its being a name: Herr Ober, Frau Bundeskanzlerin. */
    private static final java.util.regex.Pattern ROLE = java.util.regex.Pattern.compile("(?i:\\p{L}*(?:lehrer|direktor|nachbar|kollege|minister|präsident|kanzler"
            + "|bürgermeister|doktor|professor|anwalt|pfarrer|pastor|kommissar|hauptmann|wachtmeister|inspektor|ingenieur|architekt|vorsitzende|abgeordnete"
            + "|beamte|dozent|rektor|trainer|chef|kapitän|botschafter|senator|bischof|schaffner|polizist|leiter|sekretär|general|kellner|arzt)[nrs]?)|Ober|Oberst|Wirt|Gott");
    /** Family names that are words as well (Names has more: Klein, Stein). */
    private static final Set<String> SURNAMES = set("Bauer Klein Wolf Schwarz König Kaiser Fuchs Lang Lange Weiß Jung Hahn Vogel Stein Jäger Groß Busch Engel Graf Richter Koch "
            + "Fischer Schneider Becker Weber Wagner Zimmermann Schäfer Keller Krüger Mann Braun Kraus Horn Winkler Schreiber Kramer Krämer Berger Roth Beck Ziegler Sauer Schuster "
            + "Vogt Bäcker Müller Schmidt Hoffmann Schulz Sommer Winter Kurz Hartmann");
    /** First names that are words as well: meine Schwester Rosa. */
    private static final Set<String> FLOWERS = set("Rosa Viola Erika Iris Jasmin Heide Flora Linde Ernst Mark Kai");

    /** Whether the word at a place begins its sentence. */
    static boolean opens(String text, int at) {
        for (int i = at - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                if (c == '\n' && i > 0 && text.charAt(i - 1) == '\n') return true;
            } else return !Character.isLetterOrDigit(c) && c != ',' && c != '-';
        }
        return true;
    }

    /** Whether the word is the name after Frau, Mr or a first name (Herr Klein, Dr. Becker, Tom Baker), and no thing or role there. */
    private boolean name(Place p, Lang lang) {
        String w = p.token(0), before = p.token(-1);
        if (!Character.isUpperCase(w.charAt(0)) || w.equals("I")) return false;
        // Dr. Becker, Mr. Brook, Dr. med. Vogel (Herr Doktor. Auf Wiedersehen!)
        if (before.equals(".") && p.token(-2).matches("Dr|Prof|Mr|Mrs|Ms|Hr|Fr|St|Gen|Sen|Gov|Rev|Capt")
                || before.equals(".") && p.token(-2).matches("med|jur|phil|nat|Ing") && p.token(-4).equals("Dr")) return true;
        if (FAMILY.contains(before)) return Names.person(w) || FLOWERS.contains(w) || before.equals("Familie") && SURNAMES.contains(w) || !before.equals("Nurse") && unknown(w, lang);
        if (before.startsWith("Herr") || before.equals("Frau")) {
            if (TITLES.contains(w)) return false;
            boolean called = Names.person(w) || FLOWERS.contains(w) || SURNAMES.contains(w) || Names.is(w) && !w.equals("Essen");
            // half dem Herrn Koffer tragen, seiner Frau Blumen kaufen, eine Frau Kräuter aus ihrem Garten: the article is that of a man, a wife
            if (p.low(-2).matches(ARTICLES)) return called || unknown(w, lang);
            // Herr Lehrer, Frau Kollegin; Frau Martin is a name
            return called || !ROLE.matcher(w).matches() && !(before.equals("Frau") && w.endsWith("in") && !unknown(w, lang));
        }
        if (lang == Lang.EN && CALLED.contains(w)) {
            // I met Rose at the library; Rose called; Will Smith was here (not: Will Anna come?)
            if (!p.opens()) return Place.word(before) && !BEFORE_NOUN.contains(p.low(-1)) && Character.isLowerCase(before.charAt(0)) && !adjective(before);
            return w.equals("Will") ? Place.word(p.token(1)) && Character.isUpperCase(p.token(1).charAt(0)) && past(p.low(2)) : past(p.low(1));
        }
        // die Müllers
        if (w.endsWith("s") && before.matches("[Dd]ie|den") && SURNAMES.contains(w.substring(0, w.length() - 1)) && lists.nounFirst(w) == null) return true;
        return TITLES.contains(before) && !TITLES.contains(w) || Names.person(before) && (!before.endsWith("s") || Names.is(before))
                && !before.contains("'") && w.length() > 2 && Character.isLowerCase(w.charAt(1)) && (Names.person(w) || SURNAMES.contains(w));
    }

    /** English first names that are words as well. */
    private static final Set<String> CALLED = set("Rose Grace Will Lily Daisy Ivy Jasmine Amber Ruby Pearl Iris Holly Heather Violet");

    /** Is it what somebody did or is: called, said, was. */
    private boolean past(String t) {
        return ASKED.contains(t) || t.matches("has|had") || EnglishVerbs.irregularPast(t) != null && !EnglishVerbs.irregularPast(t).equals(t) || t.endsWith("ed") && EnglishVerbs.lemma(t) != null;
    }

    /** No list knows the word, whole or in parts: after Tante it is a name (Tante Svenja). */
    private boolean unknown(String w, Lang lang) {
        return dict(lang) != null && dict(lang).find(w) == null && !lists.isWord(lang, w) && lists.forms(w, lang).isEmpty() && (lang != Lang.DE || lists.lastPart(w) == null);
    }

    /** A name, with the word it also is. */
    private Found named(String w, Lang lang, long now) {
        Dict d = dict(lang);
        return new Found(w, w, null, true, d == null || d.find(w) == null ? null : d.lookup(w, now));
    }

    // ------------------------------------------------------------------ entries

    private Dict dict(Lang l) {
        return l == Lang.DE ? lists.deDict : lists.enDict;
    }

    private Lookup lookup(String q, Lang l, long now) {
        Dict d = dict(l);
        Lookup r = d == null || q == null || q.isEmpty() ? null : d.lookup(q, now);
        if (r == null) return null;
        r = Dict.withVerbForm(r, d, l == Lang.DE ? lists.de : lists.en);
        if (l != Lang.DE || lists.de == null) return r;
        // small letters are not the noun of the same letters: habe is a form of haben, not die Habe
        Dict.Entry e = d.find(q);
        String c = Text.clean(q);
        return !e.word.equals(c) && Character.isUpperCase(e.word.charAt(0)) && Character.isLowerCase(c.charAt(0))
                && (GermanVerbs.isKnownForm(c) || lists.de.known(c) && Character.isLowerCase(lists.de.canonical(c).charAt(0))) ? null : r;
    }

    static boolean has(Dict.Entry e, String kind) {
        if (e != null) for (List<Lookup.Sense> ss : e.targets.values()) for (Lookup.Sense s : ss) if (s.pos.equals(kind)) return true;
        return false;
    }

    /** The lookup with the senses of these word kinds only, under the title {@code word}; all its senses when it has none of them. */
    private static Lookup only(Lookup l, String word, String... kinds) {
        if (l == null) return null;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : l.results) {
            List<Lookup.Sense> keep = new ArrayList<>();
            for (Lookup.Sense s : r.senses) if (Arrays.asList(kinds).contains(s.pos)) keep.add(s);
            rs.add(keep.isEmpty() ? r : new Lookup.Result(r.lang, keep.get(0).terms.get(0), keep));
        }
        return new Lookup(word, l.source, rs, l.service, l.time, l.suggestion, "", l.sense);
    }

    private static Found found(String title, String written, Lookup l) {
        return new Found(title, written, l, false, null);
    }

    private static Found partly(String title, String written, Lookup part) {
        return new Found(title, written, null, false, part);
    }

    // ------------------------------------------------------------------ German

    private static final Set<String> JOINS = set("und oder aber denn sondern");
    /** ans, aufs: the preposition with its das, where the dictionary has no entry of its own. */
    private static final String[] WITH_DAS = {"an", "auf", "durch", "für", "um", "über", "unter", "vor", "hinter", "in"};
    /** Forms of very common verbs that no table has, or that have an entry of their own for questions only (gesehen: seen). */
    private static final Map<String, String> FORMS = new java.util.HashMap<>();
    static {
        FORMS.put("worden", "werden");
        FORMS.put("seien", "sein");
        FORMS.put("seiest", "sein");
        FORMS.put("gesehen", "sehen");
        FORMS.put("getrunken", "trinken");
        FORMS.put("gelangt", "gelangen");                                // not: ihr gelangt, past of gelingen
    }

    private Found german(String w, Place p, long now) {
        String low = w.toLowerCase(Locale.GERMAN);
        if (p != null && name(p, Lang.DE)) return named(w, Lang.DE, now);
        boolean upper = Character.isUpperCase(w.charAt(0));
        if (p != null && upper && low.matches("sie|ihr(e[mnrs]?)?")) return polite(w, low, p, now);
        // geht's, gibt's, hab's
        if (w.endsWith("'s") && w.length() > 4 && dict(Lang.DE) != null && !dict(Lang.DE).has(w)) {
            Found f = german(w.substring(0, w.length() - 2), null, now);
            return new Found(f.word, w, f.entry, false, f.part);
        }
        if (FORMS.containsKey(low)) return verb(FORMS.get(low), w, p, now);
        Found own = upper && p != null && !p.opens() ? null : formEntry(w, low, p, now);
        if (own != null) return own;
        if (p != null && (low.equals("sein"))) return possessive(p) ? found("sein", w, only(lookup("sein", Lang.DE, now), "sein", "pronoun", "determiner"))
                : verb("sein", w, p, now);
        boolean inside = upper && p != null && !p.opens() && w.length() > 1 && !Character.isUpperCase(w.charAt(1));
        Found f = inside ? noun(w, low, p, now) : small(w, low, upper, p, now);
        if (f != null) return f;
        for (String s : WITH_DAS) if (low.equals(s + "s")) return found(s, w, lookup(s, Lang.DE, now));
        long n = w.length() > 4 ? Numbers.valueOf(low) : -1;
        if (n > 12 && Numbers.languageOf(low, n) == Lang.DE) return found(w, w, Resolver.number(n, Lang.DE, now));
        String adj = !upper || !inside && p != null && describes(p) ? described(low) : null;
        return adj != null ? found(adj, w, null) : untold(w, low, upper, !inside, now);
    }

    /**
     * The dictionary has entries for some forms of verbs (trank: drank): shown and saved is the verb, trinken; but
     * wäre, hätte, würde, möchte and müsste mean something of their own (would be), with one title for all persons.
     */
    private Found formEntry(String w, String low, Place p, long now) {
        Dict d = dict(Lang.DE);
        Dict.Entry e = d == null ? null : d.exact(low);
        if (e == null || !e.word.equals(low)) return null;
        for (String c : WOULD) if (low.matches(c.substring(0, c.length() - 1) + "(?:e|en|e?st|e?t)") && has(d.exact(c), "verb"))
            return found(c, w, only(d.lookup(c, now), c, "verb"));
        // ans Ziel gelangen, Kinder verziehen: verbs of their own, not the past of gelingen, verzeihen
        String verb = GermanVerbs.knownLemma(low), stem = low.replaceFirst("^(ge|ver)", "");
        if (has(e, "verb") && !stem.equals(low) && has(d.exact(stem), "verb") && !SeparatedVerbs.participle(stem).equals(low)
                && !(verb != null && SeparatedVerbs.participle(verb).equals(low) && p != null && has(p, HAD))) return null;
        return verb == null || verb.equals(low) || !d.firstKind(e).equals("verb") || !has(d.exact(verb), "verb") ? null : verb(verb, w, p, now);
    }

    private static final String[] WOULD = {"wäre", "hätte", "würde", "möchte", "müsste"};

    /**
     * Sie and Ihr with a capital: in a sentence "you, your"; at its beginning "Sie geht" is she, "Sie gehen" they or you,
     * "Ihre Schwester" her, their or your.
     */
    private Found polite(String w, String low, Place p, long now) {
        Lookup you = lookup(w, Lang.DE, now), other = lookup(low, Lang.DE, now);
        if (!p.opens() || you == null || other == null) return found(w, w, you != null ? you : other);
        // Ihr Mann: her, their, your; Ihr könnt: you
        Lookup hers = low.equals("ihr") && !Place.word(p.token(1)) || low.equals("ihr") && verbs.finite(p.low(1)).isEmpty() ? lookup("ihre", Lang.DE, now) : null;
        if (!low.equals("sie")) return found(low, w, both(hers != null ? hers : other, you, low, 0));
        String next = p.low(1);
        boolean many = next.endsWith("en") || next.equals("sind");
        for (String v : verbs.finite(next)) if (!many) return found("sie", w, both(other, null, "sie", 1));
        return many || Place.word(next) ? found("Sie", w, both(you, other, "Sie", 1)) : found(w, w, you);
    }

    /** The first meanings of one small word and then of the other: her, their, your. {@code each}: how many of each (0: all). */
    private static Lookup both(Lookup a, Lookup b, String word, int each) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : a.results) {
            List<String> terms = new ArrayList<>(first(r, each));
            Lookup.Result o = b == null ? null : b.result(r.lang);
            // Sie sind: you, they; not she
            if (o != null) for (String t : each == 1 ? second(o) : first(o, each)) if (!terms.contains(t)) terms.add(t);
            rs.add(new Lookup.Result(r.lang, terms.get(0), Collections.singletonList(new Lookup.Sense("pronoun", terms))));
        }
        return new Lookup(word, a.source, rs, a.service, a.time);
    }

    private static List<String> first(Lookup.Result r, int n) {
        List<String> all = r.senses.get(0).terms;
        return n == 0 ? all : all.subList(0, Math.min(n, all.size()));
    }

    private static List<String> second(Lookup.Result r) {
        List<String> all = r.senses.get(0).terms;
        return all.size() < 2 ? all : all.subList(1, 2);
    }

    /** "sein Bruder", "sein neues Auto": his; else the verb (kann sein, zu sein). */
    private static boolean possessive(Place p) {
        for (int k = 1; k <= 4; k++) {
            String t = p.token(k);
            if (!Place.word(t)) return false;
            if (Character.isUpperCase(t.charAt(0))) return !p.low(-1).equals("zu");
            if (t.matches("wird|soll|kann|muss|mag|will|würde|könnte|sollte|müsste|und|oder|zu")) return false;
        }
        return false;
    }

    /**
     * A noun inside a sentence: its capital says so. Its singular where the noun list has it (Angaben: die Angabe, not
     * angeben), an adjective or an infinitive used as a noun (der Kranke, beim Lesen), never a form of a verb.
     */
    private Found noun(String w, String low, Place p, long now) {
        String plural = lists.nounFirst(w);
        if (plural != null) return found(plural, w, only(lookup(plural, Lang.DE, now), plural, "noun"));
        Dict d = dict(Lang.DE);
        // Er bricht sich die Arme, beide Arme, in die Arme: no poor person
        if (low.equals("arme") && p != null && (p.low(-1).matches("beide|zwei|lange|kurze|(?:mein|dein|sein|ihr|unser|eur)e") || p.low(-1).equals("die")
                && p.token(-2).matches("[A-ZÄÖÜa-zäöüß]+") && !p.low(-2).matches("und|and|oder|or|dass|wenn|weil|ob|als|da|denn|aber|wie|ist|war|hat|tut|wo|warum")))
            return found("Arm", w, lookup("Arm", Lang.DE, now));
        Dict.Entry own = d == null ? null : d.find(w);
        if (own != null && (Character.isUpperCase(own.word.charAt(0)) || !has(own, "verb") || low.endsWith("n")))
            return found(lists.germanCase(w), w, Character.isUpperCase(own.word.charAt(0)) ? d.lookup(w, now) : lookup(w, Lang.DE, now));
        if (Names.is(w)) return found(w, w, null);
        String title = null;
        for (String b : lists.forms(w, Lang.DE)) {
            if (!Character.isUpperCase(b.charAt(0))) continue;
            if (title == null) title = female(w, b);
            Lookup l = d == null || d.exact(b) == null && !has(d.exact(b.toLowerCase(Locale.GERMAN)), "number") ? null : lookup(b, Lang.DE, now);
            if (l != null) return titled(w, b, l);
        }
        String adj = lists.adjectiveBase(low);
        if (adj != null && !adj.equals(low)) {
            Lookup l = lookup(adj, Lang.DE, now);
            if (l != null) return found(adj, w, only(l, adj, "adjective", "adverb", "number"));
        }
        // im Folgenden, die Befragten: folgen, befragen
        java.util.regex.Matcher doing = DOING.matcher(low);
        String of = title != null || d == null ? null : doing.matches() ? doing.group(1) : low.matches(".*(?:t|en)e[mnrs]?") ? SeparatedVerbs.of(low.replaceFirst("e[mnrs]?$", "")) : null;
        if (of != null && entry(of)) return partly(w.replaceFirst("e[mnrs]$", "e"), w, only(d.lookup(has(d.exact(of), "verb") ? of : "sich " + of, now), of, "verb"));
        // viele, andere, etwas with the capital of a title or an old spelling
        Dict.Entry e = d == null ? null : d.exact(low);
        if (title == null && e != null && !has(e, "verb")) return found(low, w, lookup(low, Lang.DE, now));
        Resolver.LastPart part = title == null ? null : lists.lastPart(title);
        return title == null || title.equals(w) ? null : partly(title, w, part == null ? null : lookup(part.base, Lang.DE, now));
    }

    /** A female form keeps its own title with the male noun's meaning: Hausärztinnen → Hausärztin. */
    private static Found titled(String w, String base, Lookup l) {
        String f = female(w, base);
        // no waiter, no magic, no gentleman
        if (f.matches("Oberin|Zauberin|Herrin|Stadträtin|Stickerin")) return found(f, w, null);
        return found(f, w, f.equals(base) ? l : only(l, f));
    }

    private static String female(String w, String base) {
        String f = w.endsWith("innen") ? w.substring(0, w.length() - 3) : w;
        return !f.endsWith("in") || base.endsWith("in") || base.length() >= f.length() ? base : f;
    }

    /** A word in small letters, or at the beginning of a sentence. */
    private Found small(String w, String low, boolean upper, Place p, long now) {
        // ich weiß, weiß er: the clause has no other verb
        String v = p == null ? null : verbOf(low, p);
        if (v == null && p != null && !upper) v = noAdjective(low, p);
        if (v == null && p != null) v = either(low, p);
        if (v != null) return verb(v, w, p, now);
        Found f = upper && p != null && p.opens() ? first(w, low, p, now) : null;
        if (f != null) return f;
        if (low.matches("hohe[mnrs]?") && lookup("hoch", Lang.DE, now) != null) return found("hoch", w, only(lookup("hoch", Lang.DE, now), "hoch", "adjective"));
        // Fragen Sie den Arzt: the verb, not die Fragen
        boolean asks = upper && p != null && p.opens() && p.token(1).matches("Sie|sie|wir|ich|ihr|du|er|es|man|uns|mich|mir");
        Dict d = dict(Lang.DE);
        // die reichen Leute, der gefallene Schnee: between an article and its noun stands no verb
        String adj = !upper && p != null && p.low(-1).matches(ARTICLES) && Place.word(p.token(1)) && Character.isUpperCase(p.token(1).charAt(0))
                ? lists.adjectiveBase(low) : null;
        // Eine heiße Suppe, Er trinkt kühle Milch: not heißen, kühlen
        if (adj == null && !upper && p != null && d != null && d.exact(low) == null && !verbs.finite(low).isEmpty() && describes(p) && p.clause(JOINS).stream().anyMatch(this::finite)) adj = lists.adjectiveBase(low);
        if (adj != null && !adj.equals(low) && d != null && (has(d.exact(low), "verb") || d.exact(low) == null && !verbs.finite(low).isEmpty() && has(d.exact(adj), "adjective")))
            return found(adj, w, only(lookup(adj, Lang.DE, now), adj, "adjective"));
        String noun = upper && !asks ? lists.nounFirst(w) : null;
        // Haben Sie Zeit? is no credit side
        Lookup l = lookup(noun != null ? noun : asks ? low : w, Lang.DE, now);
        if (l == null && upper) l = lookup(low, Lang.DE, now);
        if (l != null) {
            Dict.Entry e = d.find(l.query);
            String title = upper && e.word.equals(low) ? low : lists.germanCase(l.query);
            // hat verloren, ist gestorben, wurde geschrieben: the verb; ist verloren, ist gut geschrieben: lost, written
            if (p != null && !upper && !has(e, "verb")) for (String x : GermanVerbs.lemmas(low))
                if (has(d.exact(x), "verb") && SeparatedVerbs.participle(x).equals(low)
                        && (has(p, HAD) || has(p, IS) && withSein(x) || has(p, BECOME) && low.endsWith("en") && !STATES.contains(low) && !p.low(1).matches("ge(?:hen|ht)"))) return verb(x, w, p, now);
            // the verb of the same letters is not meant beside another verb: Das Hemd ist weiß
            if (p != null && !upper && !verbs.finite(low).isEmpty() && !has(e, "verb") && !e.word.equals(l.baseForm)) l = d.lookup(l.query, now);
            if (has(e, "verb") && e.word.equals(low)) {
                boolean more = has(e, "number") || has(e, "adjective") || has(e, "adverb") || has(e, "noun");
                for (String k : Dict.FUNCTION) more |= has(e, k);
                if (!more || GermanVerbs.isModal(low)) return verb(low, w, p, now);
                String meant = p == null ? "" : meant(low, e, p, upper && !asks);
                if (meant.equals("verb")) return verb(low, w, p, now);
                if (meant.equals("other")) l = without(l, "verb");
            }
            return found(title, w, l);
        }
        if (upper && Names.is(w)) return found(w, w, null);
        // Waren Sie schon …: the verb before die Ware
        List<String> forms = new ArrayList<>(lists.forms(asks ? low : w, Lang.DE));
        if (upper) for (String b : lists.forms(asks ? w : low, Lang.DE)) if (!forms.contains(b)) forms.add(b);
        // mitten is no Mitte, notfalls no Notfall: a small word of the word list is no form of a noun
        boolean own = !upper && lists.de != null && lists.de.known(w) && Character.isLowerCase(lists.de.canonical(w).charAt(0));
        for (String b : forms) {
            boolean n = Character.isUpperCase(b.charAt(0));
            if (n && own) continue;
            l = lookup(b, Lang.DE, now);
            if (l == null && !n && d != null && d.exact("sich " + b) != null) return verb(b, w, p, now);
            if (l == null) continue;
            if (n) return upper ? titled(w, b, l) : found(b, w, l);
            if (has(d.exact(b), "verb") && GermanVerbs.lemmas(low).contains(b) || b.equals(lists.separable(low))) return verb(b, w, p, now);
            return found(b, w, b.equals(lists.adjectiveBase(low)) ? only(l, b, "adjective", "adverb", "pronoun", "determiner", "number") : l);
        }
        String whole = upper ? null : verbs.joined(low);
        return whole == null ? null : verb(whole, w, p, now);
    }

    /**
     * What a word is that is both a verb and something else (meinen: my, mean; sieben: seven, sift; vergessen: forgotten,
     * forget): "verb", "other", or "" where its sentence does not say.
     */
    private String meant(String low, Dict.Entry e, Place p, boolean title) {
        boolean adjective = has(e, "adjective") && !low.equals("linken"), noun = beforeNoun(p);
        List<String> clause = p.clause(JOINS);
        String finite = null;
        for (int k = 0; k < clause.size(); k++) if (finite == null && finite(k == 0 ? clause.get(k).toLowerCase(Locale.GERMAN) : clause.get(k))) finite = clause.get(k).toLowerCase(Locale.GERMAN);
        String before = p.low(-1), next = p.low(1);
        boolean subject = finite == null && !clause.isEmpty(), last = !Place.word(p.token(1)) || JOINS.contains(p.token(1)),
                may = before.equals("zu") || finite != null && GermanVerbs.isModal(String.valueOf(GermanVerbs.knownLemma(finite)));
        if (!adjective) {
            // meinen Bruder, sieben Tage, mit einigen Freunden; but: Was meinen Anna und Tom?
            if (has(e, "number") || low.matches("einen|linken")) return noun ? "other" : "";
            if (noun) return subject && !PLACES.contains(before) && (Names.person(p.token(1)) || clause.get(0).toLowerCase(Locale.GERMAN).matches("was|wie|warum|wen")) ? "verb" : "other";
            // Was meinen Sie?, Die Länder einigen sich, Was kann er meinen?
            return subject && (p.low(-1).matches("wir|sie") || next.matches("sie|wir|sich|uns|es|" + ARTICLES) || !before.isEmpty() && Place.word(before) && !PLACES.contains(before)) || may && last ? "verb" : "";
        }
        if (title) return "";
        // Wir verlassen Berlin, Kunden erhalten Rabatt: an adjective without an ending stands before no noun
        if (subject || noun || may) return "verb";
        if (clause.isEmpty()) return "";
        // Er ist sehr erfahren, Er wirkt verlegen, Sie lächelte verlegen; but: Er ist verlassen worden, Er hat es vergessen
        boolean done = SeparatedVerbs.participle(low).equals(low);
        if (has(p, "worden") || done && (has(p, HAD) || has(p, BECOME))) return "verb";
        if (has(p, IS) && !low.equals("übertragen") || !done && has(p, "wurden?") || has(p, "wirk(?:t|te|en|ten)|scheint?|schien(?:en)?|bleib(?:t|en)|blieb(?:en)?|fühl(?:t|te|e|en)|kling(?:t|en)|klang(?:en)?")
                || last && before.equals(finite)) return "other";
        return "";
    }

    private static final String HAD = "hat|habe|hast|haben|habt|hatte|hatten|hattest|hattet|hätte|hätten|hättest",
            IS = "ist|sind|bin|bist|war|waren|warst|wart|seid|sei|seien|wäre|wären", BECOME = "wird|werden|werde|wurde|wurden|würde|würden|worden";
    /** What somebody or something is, though spelled like a participle: wurde geboren, wurde betrunken. */
    private static final Set<String> STATES = set("geboren betrunken gelassen besessen verschieden verlegen vollkommen offen eigen");

    private static boolean has(Place p, String words) {
        for (String t : p.clause(JOINS)) if (t.toLowerCase(Locale.GERMAN).matches(words)) return true;
        return false;
    }

    /** ist gefallen, ist verschwunden. */
    private static boolean withSein(String verb) {
        Conjugation c = GermanVerbs.conjugate(verb);
        if (c != null) for (Conjugation.Info i : c.info) if (i.label.equals("Perfect with")) return i.value.startsWith("sein");
        return false;
    }

    /**
     * A form of two verbs: "Das gehört mir", "Hat das dir gehört?" (gehören), "Ich habe es gehört" (hören); "Es hat mir
     * gefallen" (gefallen), "Er ist gefallen" (fallen). Null for other words.
     */
    private String either(String low, Place p) {
        for (int i = low.indexOf("ge"); i >= 0 && i < 6; i = low.indexOf("ge", i + 1)) {
            String pre = low.substring(0, i), rest = low.substring(i);
            if (i > 0 && !SeparatedVerbs.isPrefix(pre) || !rest.matches("ge.{3,}[nt]")) continue;
            List<String> of = new ArrayList<>(GermanVerbs.lemmas(rest));
            String strong = GermanVerbs.strongParticiple("ab" + rest);            // abgefallen: fallen
            if (strong != null) of.add(strong.substring(2));
            for (String own : of) {
                String other = own.startsWith("ge") ? own.substring(2) : "";
                if (!of.contains(other) || !SeparatedVerbs.participle(other).equals(rest) || !entry(pre + own) || !entry(pre + other)) continue;
                boolean sein = withSein(other);
                if (has(p, HAD)) return pre + (sein || own.equals("gehören") && dative(p) ? own : other);
                if (has(p, IS) && !has(p, "worden")) return pre + (sein ? other : own);
                if (has(p, BECOME)) return pre + (sein || rest.endsWith("n") && !p.clause(JOINS).contains("es") ? own : other);
                // Schon gehört?
                for (String t : p.clause(JOINS)) if (Character.isUpperCase(t.charAt(0)) && !t.matches("Schon|Nie|Noch|Gut") || t.matches("ich|du|er|sie|es|wir|ihr|das|mir|dir|wem|zu|man")) return pre + own;
                return pre + (sein ? own : other);
            }
        }
        return null;
    }

    private boolean entry(String verb) {
        Dict d = dict(Lang.DE);
        return d != null && (has(d.exact(verb), "verb") || d.exact("sich " + verb) != null);
    }

    /** Somebody is given, told or owned by: mir, dem Mann; not "von ihm". */
    private static boolean dative(Place p) {
        String before = "";
        for (String t : p.clause(JOINS)) {
            if (t.toLowerCase(Locale.GERMAN).matches("mir|dir|ihm|ihnen|wem|(?:[dmsk]|ein|mein|dein|sein|kein|ihr|unser|eur|dies|jed)em")
                    && !before.matches("(?:[Vv]on|[Mm]it|[Bb]ei|[Zz]u|[Aa]us|[Nn]ach|[Ss]eit|[Ii]n|[Aa]n|[Aa]uf|[Vv]or|[Üü]ber|[Uu]nter|[Hh]inter|[Nn]eben)")) return true;
            before = t;
        }
        return false;
    }

    /** Words that say how, after an order: Schlaf gut, Spiel nicht so laut, Macht nichts. */
    private static final String MANNER = "nicht|nichts|nie|mal|doch|bloß|so|weiter|lieber|(?:schön|schnell|langsam|leise|laut|ruhig|vorsichtig|fleißig|gut|tief)(?:er)?";

    /**
     * The first word of a sentence has a capital whatever it is: Liebe Anna, Morgen fahre ich, Laut Polizei, Macht das
     * Spaß?, Koch die Kartoffeln! Null where the words after it do not say that no noun is meant.
     */
    private Found first(String w, String low, Place p, long now) {
        Dict d = dict(Lang.DE);
        String next = p.token(1), after = p.low(1);
        if (d == null || !Place.word(next)) return null;
        Dict.Entry own = d.exact(low);
        List<String> forms = lists.forms(w, Lang.DE);
        // Falls du kommst: no Fall, a small word of the word list
        if (own == null && !forms.isEmpty() && Character.isUpperCase(forms.get(0).charAt(0)) && verbs.order(low, true).isEmpty() && d.exact(w) == null && lists.nouns != null && lists.nouns.exact(w) == null && lists.de != null && lists.de.known(w)
                && Character.isLowerCase(lists.de.canonical(w).charAt(0)) && GermanVerbs.lemmas(low).isEmpty() && lists.adjectiveBase(low) == null) return found(low, w, null);
        boolean noun = d.exact(w) != null || lists.nounFirst(w) != null || own == null && !forms.isEmpty() && Character.isUpperCase(forms.get(0).charAt(0));
        // Heiße Suppe tut gut, Leere Flaschen: no verb where the noun of an adjective follows; but: Leere die Flasche
        String of = noun ? null : lists.adjectiveBase(low);
        if (of != null && !of.equals(low) && own == null && has(d.exact(of), "adjective") && !verbs.finite(low).isEmpty() && describes(p) && !Names.person(next)
                && p.clause(JOINS).stream().anyMatch(this::finite)) return found(of, w, only(lookup(of, Lang.DE, now), of, "adjective"));
        if (!noun && !low.matches("lieber|halt|achtet?")) return null;
        String adj = low.equals("lieber") ? "lieb" : lists.adjectiveBase(low);
        if (adj != null && !adj.equals(low) && has(d.exact(adj), "adjective") && (own == null || !Dict.FUNCTION.contains(d.firstKind(own)))
                && !(low.equals("lieber") && p.clause(JOINS).contains("als")) && describes(p)) return found(adj, w, only(lookup(adj, Lang.DE, now), adj, "adjective"));
        if (low.equals("morgen") && (!verbs.finite(after).isEmpty() || next.matches("früh|Früh|Abend|Nachmittag|Mittag|Vormittag|Nacht"))) return found(low, w, lookup(low, Lang.DE, now));
        // Sowieso kommt er nicht, Weg ist er, Mal sehen, Ehe er geht
        if (own != null && (d.firstKind(own).equals("adverb") && (!verbs.finite(after).isEmpty() || low.equals("mal") && GermanVerbs.isInfinitive(after))
                || low.equals("los") && after.matches("geht|ging|geht's|gehts") || low.equals("ehe") && after.matches("ich|du|er|sie|es|wir|ihr|man|das|die"))) return found(low, w, lookup(low, Lang.DE, now));
        if (low.equals("weg") && after.matches("mit|damit|da|hier|von")) return found(low, w, lookup(low, Lang.DE, now));
        if (low.matches("dank|laut|trotz|statt") && (Character.isUpperCase(next.charAt(0)) && !next.matches("Sie|Ihnen|Gott") || after.matches("de[rsm]|(?:ein|mein|dein|sein|kein|ihr|unser|eur|dies)e[rsm]")))
            return found(low, w, only(lookup(low, Lang.DE, now), low, "preposition"));
        // Laut ist es hier; Laut und deutlich; Fest steht, dass …
        if (own != null && has(own, "adjective") && (after.matches("ist|war|wird|steht") && p.low(2).matches("es|er|sie|das|hier|,")
                || after.equals("und") && Character.isLowerCase((p.token(2) + "A").charAt(0)) && has(d.exact(p.token(2)), "adjective"))) return found(low, w, only(lookup(low, Lang.DE, now), low, "adjective", "adverb"));
        String v = order(low, p);
        return v == null ? null : verb(v, w, p, now);
    }

    /** "Liebe Anna", "Alte und kranke Menschen": an adjective, for its noun follows. */
    private boolean describes(Place p) {
        for (int k = 1; k <= 6; k++) {
            String t = p.token(k);
            if (t.matches(",|und|oder")) t = p.token(++k);
            else if (Place.word(t) && Character.isUpperCase(t.charAt(0))) return !t.matches("Sie|Ihr(?:e[mnrs]?)?|Ihnen");
            if (!Place.word(t) || Character.isUpperCase(t.charAt(0)) || lists.adjectiveBase(t) == null || t.matches(ARTICLES)) return false;
        }
        return false;
    }

    /** The verb that begins a question or an order (Kosten die Tomaten …?, Kauf bitte Brot), when its sentence has no other finite verb; else null. */
    private String order(String low, Place p) {
        List<String> all = new ArrayList<>(verbs.finite(low));
        all.addAll(verbs.order(low, true));
        String v = null;
        for (String x : all) if (v == null && entry(x)) v = x;
        if (v == null || low.equals("ende")) return null;
        List<String> clause = p.clause(JOINS);
        if (clause.isEmpty()) return null;                                       // Leben und leben lassen
        for (String t : clause) if (finite(t)) return null;
        String next = p.token(1), after = p.low(1), last = clause.get(clause.size() - 1);
        // Schlaf nicht vergessen!
        if (clause.size() > 1 && last.equals(last.toLowerCase(Locale.GERMAN)) && GermanVerbs.isInfinitive(last) && entry(last)) return null;
        String end = "";
        for (int k = 1; end.isEmpty() && !p.token(k).isEmpty(); k++) if (p.token(k).matches("[.!?…]")) end = p.token(k);
        boolean asks = end.equals("?"), many = low.endsWith("n");
        // Kosten der Reise, Klage einer Mieterin: whose; only a question has the verb there
        if (after.matches("d(?:er|es)|(?:ein|mein|dein|sein|kein|ihr|unser|eur|dies)e[rs]") || many) return asks && (after.matches(ARTICLES) || Character.isUpperCase(next.charAt(0))) ? v : null;
        if (after.matches(ARTICLES)) return end.isEmpty() ? null : v;
        if (after.matches("mi(?:r|ch)|di(?:r|ch)|uns|ihm|ihn")) return v;             // Mal mir ein Bild!
        if (after.equals("bitte")) return Place.word(p.token(2)) && !PLACES.contains(p.low(2)) ? v : null;
        if (after.equals("auf")) return low.startsWith("achte") ? v : null;
        return after.matches(MANNER) ? v : null;
    }

    private static final Set<String> PLACES = set("in im an am auf bei beim zu zum zur um für von vom mit nach ab aus über unter vor");

    private boolean beforeNoun(Place p) {
        for (int k = 1; k <= 3 && Place.word(p.token(k)); k++) {
            // Was meinen Sie?
            if (Character.isUpperCase(p.token(k).charAt(0))) return !p.token(k).matches("Sie|Ihnen|Ihr(?:e[mnrs]?)?");
            if (lists.adjectiveBase(p.token(k)) == null || p.token(k).matches(ARTICLES)) return false;
        }
        return Character.isDigit((p.token(1) + " ").charAt(0));
    }

    /** The lookup without the senses of one word kind (unless it has no others). */
    private static Lookup without(Lookup l, String kind) {
        List<String> others = new ArrayList<>();
        for (Lookup.Result r : l.results) for (Lookup.Sense s : r.senses) if (!s.pos.equals(kind)) others.add(s.pos);
        return only(l, l.query, others.toArray(new String[0]));
    }

    private static final String ARTICLES = "der|die|das|den|dem|des|eine[mnrs]?|ein|(?:k|m|d|s)eine?[mnrs]?|ihre[mnrs]?|unsere?[mnrs]?|diese[mnrs]?|alle";

    /** The verb a word is a finite form of, when its clause has a subject for it and no other finite verb; else null. */
    private String verbOf(String low, Place p) {
        Dict.Entry e = dict(Lang.DE) == null ? null : dict(Lang.DE).exact(low);
        // only where the dictionary has another word of the same letters (weiß, danke, schicke)
        // Ich meine es ernst, Ich weise ihn darauf hin; but: ob ich meine Schwester anrufe
        boolean ich = (p.low(-1).equals("ich") || p.low(1).equals("ich")) && (low.matches("bitte|danke") || low.matches("meine|weise") && (!beforeNoun(p) || p.low(-1).equals("ich") && (p.token(-2).isEmpty() || ".!?:;,„“\"»«‚‘–—(".contains(p.token(-2)))));
        if (e == null || has(e, "verb") || !ich && Dict.FUNCTION.contains(dict(Lang.DE).firstKind(e)) || !p.token(0).equals(low) && !p.opens()) return null;
        String v = !ich || low.equals("danke") ? null : low.equals("bitte") ? "bitten" : low + "n";
        for (String x : verbs.finite(low)) if (v == null && has(dict(Lang.DE).exact(x), "verb")) v = x;
        if (v == null || v.equals(low)) return null;
        boolean subject = false;
        List<String> clause = p.clause(JOINS);
        if (clause.isEmpty()) return null;
        // entfernt, überrascht: as often a participle; the verb only beside its subject or at the end of a clause with dass
        // (die Katze versteckt sich, versteckt den Ball)
        if (SeparatedVerbs.participle(v).equals(low) && !p.low(1).matches("sich|mich|dich|uns|euch|den|einen|(?:m|d|s|k)einen|ihren|unseren") && !(p.token(-1) + " " + p.token(1)).matches("(?:.* )?(?:ich|er|sie|es|du|man|wer)(?: .*)?")
                && !clause.get(0).matches("dass|weil|wenn|ob|obwohl|als|wo|wie|was|der|die|das|den|dem|denen|dessen|deren")) return null;
        for (int k = 0; k < clause.size(); k++) {
            String t = clause.get(k);
            if (finite(k == 0 ? t.toLowerCase(Locale.GERMAN) : t)) return null;
            subject |= low.endsWith("e") ? t.equalsIgnoreCase("ich") : t.matches("ich|er|sie|es|du|man|wer|jeder|niemand|keiner|das") || Names.person(t)
                    || Character.isUpperCase(t.charAt(0));
        }
        return subject ? v : null;
    }

    /**
     * "informierte sich", "überraschte sie", "wenn ich es schicke": a form in -te, or in -e with ich, is the verb where
     * no noun follows; with one it is the adjective of the same letters (die informierte Frau, eine schicke, neue Jacke).
     */
    private String noAdjective(String low, Place p) {
        if (dict(Lang.DE) == null || dict(Lang.DE).exact(low) != null || p.low(-1).matches(ARTICLES + "|am|im|zum|zur|beim|vom|ins|ans")
                || !low.matches(".*te(n|st|t)?") && !(low.endsWith("e") && (p.clause(JOINS).contains("ich") || p.clause(JOINS).contains("Ich")))) return null;
        for (int k = 1; k <= 6; k++) {
            String t = p.token(k);
            if (t.matches(",|und|oder|aber")) continue;
            if (!Place.word(t)) break;
            if (Character.isUpperCase(t.charAt(0)) && !Names.person(t)) return null;
            if (!t.matches(".*e[mnrs]?") || lists.adjectiveBase(t) == null || !verbs.finite(t).isEmpty()) break;
        }
        for (String x : verbs.finite(low)) if (!x.equals(low) && (dict(Lang.DE).exact(x) != null || dict(Lang.DE).exact("sich " + x) != null)) return x;
        for (String x : GermanVerbs.lemmas(low)) if (!x.equals(low) && lists.adjectiveBase(low) != null && lists.de != null && lists.de.known(x)
                && Character.isLowerCase(lists.de.canonical(x).charAt(0))) return x;
        return null;
    }

    /** A finite verb for sure: ist, hat, kann, geht (not gehen, which may be an infinitive). */
    private boolean finite(String t) {
        if (t.matches("sind|haben|werden|können|müssen|sollen|wollen|dürfen|möchten")) return true;
        if (verbs.finite(t).isEmpty()) return false;
        String known = GermanVerbs.knownLemma(t);
        Dict.Entry e = dict(Lang.DE).exact(t);
        return known != null ? !known.equals(t) : !verbs.finite(t).contains(t) && e == null && lists.adjectiveBase(t) == null;
    }

    /** A verb, with its "sich" where the clause has it and the dictionary knows both (sich vorstellen, vorstellen). */
    private Found verb(String infinitive, String written, Place p, long now) {
        Dict d = dict(Lang.DE);
        String self = "sich " + infinitive;
        boolean plain = d != null && d.exact(infinitive) != null;
        if (d != null && d.exact(self) != null && (!plain || p != null && reflexive(p))) return found(self, written, d.lookup(self, now));
        Lookup l = d == null || !plain ? null : d.lookup(infinitive, now);
        if (infinitive.equals("leidtun") && l == null && d != null && d.exact("es tut mir leid") != null)
            return found(infinitive, written, only(d.lookup("es tut mir leid", now), infinitive));
        if (l != null) return found(infinitive, written, only(l, infinitive, "verb"));
        // sie winkte ab, no entry: to wave is a part of it
        Lookup simple = null;
        for (int k = infinitive.length() - 4; k >= 2 && d != null; k--)        // herausstellen: stellen, not ausstellen
            if (simple == null && SeparatedVerbs.isPrefix(infinitive.substring(0, k)) && has(d.exact(infinitive.substring(k)), "verb"))
                simple = only(d.lookup(infinitive.substring(k), now), infinitive.substring(k), "verb");
        return partly(infinitive, written, simple);
    }

    /** "Ich freue mich", "Melde dich!", "stellt sich vor"; not "Er meldet mich an". */
    private static boolean reflexive(Place p) {
        List<String> c = p.clause(JOINS);
        for (int k = 0; k < c.size(); k++) c.set(k, c.get(k).toLowerCase(Locale.GERMAN));
        if (c.contains("sich") || c.contains("ich") && (c.contains("mich") || c.contains("mir")) || c.contains("du") && (c.contains("dich") || c.contains("dir"))
                || c.contains("wir") && c.contains("uns") || c.contains("ihr") && c.contains("euch")) return true;
        // an order: Stell dich vor!
        return p.opens() && (p.low(1).equals("dich") || p.low(1).equals("euch")) && !p.low(0).endsWith("st");
    }

    private static final java.util.regex.Pattern DOING = java.util.regex.Pattern.compile("(\\p{L}{2,}e(?:n|ln|rn))d(?:e[mnrs]?)?");

    /**
     * A word without an entry, to look up online: under its surest form (Besichtigungstermine → Besichtigungstermin,
     * heruntergefallen → herunterfallen), else as it is; with its last part, or the noun of sonntags, where known.
     */
    private Found untold(String w, String low, boolean upper, boolean first, long now) {
        if (upper && Names.is(w)) return found(w, w, null);
        // im kommenden Jahr, die spielenden Kinder: kommend, spielend, made of their verb
        java.util.regex.Matcher m = (!upper || first) && !dict(Lang.DE).has(low) ? DOING.matcher(low) : null;
        if (m != null && m.matches()) for (String v : new String[]{m.group(1), "sich " + m.group(1)})
            if (has(dict(Lang.DE).exact(v), "verb")) return partly(m.group(1) + "d", w, only(lookup(v, Lang.DE, now), v, "verb"));
        String title = null, noun = null;
        for (String b : lists.forms(w, Lang.DE)) {
            boolean n = Character.isUpperCase(b.charAt(0));
            if ((n == upper || !n && first) && title == null) title = b;
            if (n && !upper && noun == null && low.endsWith("s")) noun = b;
        }
        // zuckte, gezuckt: a verb of the word list
        if (title == null && (!upper || first) && lists.de != null) for (String x : GermanVerbs.lemmas(low))
            if (title == null && !x.equals(low) && GermanVerbs.isInfinitive(x) && lists.de.known(x) && Character.isLowerCase(lists.de.canonical(x).charAt(0))) title = x;
        // Tagelang at the beginning of a sentence
        if (title == null && upper && first && lists.de != null && lists.de.known(low) && Character.isLowerCase(lists.de.canonical(low).charAt(0))) title = low;
        if (title != null || noun != null) return partly(title != null ? title : w, w, noun == null ? null : lookup(noun, Lang.DE, now));
        Resolver.LastPart part = lists.lastPart(w);
        if (part == null) return found(w, w, null);
        Lookup l = lookup(part.base, Lang.DE, now);
        // the last part in its dictionary form: Fachfragen → Fachfrage; Kundenberaterinnen → Kundenberaterin
        String tail = w.substring(part.at);
        if (lists.nouns != null && lists.nouns.exact(w) != null || has(dict(Lang.DE).exact(tail), "verb") || tail.endsWith("in") && !part.base.endsWith("in")) return partly(w, w, l);
        if (tail.endsWith("innen") && !part.base.endsWith("in")) return partly(w.substring(0, w.length() - 3), w, l);
        return partly(w.substring(0, part.at) + part.base.toLowerCase(Locale.GERMAN), w, l);
    }

    private static final java.util.regex.Pattern ADJECTIVE = java.util.regex.Pattern.compile("(\\p{L}{2,}(?:isch|lich|ig|los|voll|(?<!sc)haft|reich|iv|al|ell|iert|bar|sam|mäßig))(?:e[mnrs]?)");

    /** An adjective without an entry, known by its ending: biologische → biologisch; not beschäftige, a verb. Else null. */
    private String described(String low) {
        java.util.regex.Matcher m = ADJECTIVE.matcher(low);
        if (lists.de == null || !m.matches()) return null;
        String s = m.group(1);
        for (String f : new String[]{s + "t", s + "et", s + "te", s.endsWith("iert") ? s.substring(0, s.length() - 1) + "en" : s + "t"}) if (lists.de.known(f)) return null;
        // nachreichen: reichen
        for (int i = 2; i < low.length() - 4; i++)
            if ((SeparatedVerbs.isPrefix(low.substring(0, i)) || low.substring(0, i).matches("be|ver|er|ent|zer|miss")) && entry(low.substring(i).replaceFirst("e$", "en"))) return null;
        return entry(s + "en") ? null : s;
    }

    // ------------------------------------------------------------------ English

    private Found english(String w, Place p, boolean phrases, long now) {
        if (p != null && name(p, Lang.EN)) return named(w, Lang.EN, now);
        String low = w.toLowerCase(Locale.ROOT);
        Dict d = dict(Lang.EN);
        if (d == null) return null;
        Found two = p == null || !phrases ? null : phrasal(p, now);
        if (two != null) return two;
        Dict.Entry own = d.find(w);
        if (own == null) {
            // Arash's, the teachers', I've without an entry: the word before the apostrophe
            int cut = w.indexOf('\'');
            if (cut > 0) {
                String host = w.endsWith("n't") ? w.substring(0, w.length() - 3) : w.substring(0, cut);
                if (host.isEmpty()) return null;                                  // He did n't come: a word of its own in some texts
                if (Names.is(host) || Names.person(host)) return found(host, w, null);
                // the Smiths' house: no smith
                if (p != null && !p.opens() && Character.isUpperCase(w.charAt(0)) && d.find(host) == null && !Character.isUpperCase((p.token(1) + " ").charAt(0))) return found(host, w, null);
                Found f = english(host, null, false, now);
                if (f == null) return null;
                // what's, I'll: no form of what; teacher's is one of teacher
                Dict.Entry e = f.entry == null ? null : d.find(f.word);
                boolean small = !w.endsWith("'s") || e != null && !has(e, "noun");
                return small && !w.endsWith("s'") ? partly(w, w, f.entry) : new Found(f.word, w, f.entry, false, f.part);
            }
            long n = w.length() > 4 ? Numbers.valueOf(low) : -1;
            if (n > 12 && Numbers.languageOf(low, n) == Lang.EN) return found(w, w, Resolver.number(n, Lang.EN, now));
        }
        Found meant = p == null ? null : meant(w, low, p, own, now);
        if (meant != null) return meant;
        String kind = p == null ? null : kind(p, w, low);
        // saw, left, felt as verbs: see, leave, feel
        String past = EnglishVerbs.irregularPast(low);
        boolean plain = kind == null && p != null && own != null && d.firstKind(own).equals("verb") && !BEFORE_NOUN.contains(p.low(-1));
        if (("verb".equals(kind) || plain || kind == null && p != null && past != null && own != null && acts(p, low, past, own)) && past != null && !past.equals(low) && d.find(past) != null && !d.find(past).word.equals(own == null ? "" : own.word))
            return found(past, w, only(lookup(past, Lang.EN, now), past, "verb"));
        // the green leaves, their lives: leaf and life, not the verbs
        if ("noun".equals(kind) && low.endsWith("ves")) for (String f : new String[]{"f", "fe"}) {
            String leaf = low.substring(0, low.length() - 3) + f;
            if (has(d.exact(leaf), "noun")) return found(leaf, w, lookup(leaf, Lang.EN, now));
        }
        if (own != null) {
            // Why, There at the beginning of a sentence: why, there
            String title = own.word.equals(low) && (p == null || p.opens()) ? low : w;
            Lookup l = lookup(title, Lang.EN, now);
            return found(l.query, w, kind == null ? l : only(l, l.query, kind));
        }
        // Brooks, James inside a sentence: names, no brook and no jam
        boolean upper = Character.isUpperCase(w.charAt(0)), listed = lists.en != null && lists.en.known(w);
        boolean name = upper && (Names.is(w) || listed && Character.isUpperCase(lists.en.canonical(w).charAt(0)) || p != null && !p.opens() && !listed);
        List<String> forms = new ArrayList<>(lists.forms(w, Lang.EN));
        if (upper && !name) for (String b : lists.forms(low, Lang.EN)) if (!forms.contains(b)) forms.add(b);
        for (String b : forms) {
            Lookup l = lookup(b, Lang.EN, now);
            if (l == null) continue;
            // the Millers live next door; not: the Germans
            if (upper && p != null && !p.opens() && w.endsWith("s") && p.low(-1).equals("the") && Character.isLowerCase((p.token(1) + "A").charAt(0))
                    && Character.isLowerCase(d.find(b).word.charAt(0))) return found(w, w, null);
            if (kind == null && !low.endsWith("s") && !low.endsWith("er") && !low.endsWith("est") && has(d.find(b), "verb")
                    && (low.endsWith("ed") || low.endsWith("ing") || b.equals(EnglishVerbs.lemma(low)))) kind = "verb";
            return found(b, w, kind == null ? l : only(l, b, kind));
        }
        // teaspoons: looked up online as teaspoon
        for (String b : forms) if (!name && low.endsWith("s") && lists.en != null && !b.endsWith("s") && lists.en.known(b) && Character.isLowerCase(lists.en.canonical(b).charAt(0))) return found(b, w, null);
        return null;
    }

    /**
     * The verb of a form that has an entry of its own as another word (I used a knife, They are building a school, The sun
     * rose at six, He lay on the sofa), or "like" as in "looks like rain"; null where the words around do not say so.
     */
    private Found meant(String w, String low, Place p, Dict.Entry own, long now) {
        Dict d = dict(Lang.EN);
        int b = -1;
        while (OFTEN.contains(p.low(b)) || p.low(b).equals("not")) b--;
        String before = p.low(b), next = p.low(1), past = EnglishVerbs.irregularPast(low);
        if (low.equals("like") && (before.matches("(?:look|sound|feel|smell|taste|seem)(?:s|ed)?|felt|smelt|be|been|being|just|something|anything|nothing") || ASKED.contains(before) || before.matches(".*'(?:s|re|m)")))
            return found(low, w, only(lookup(low, Lang.EN, now), low, "preposition"));
        // to found, to saw: no past there
        if ((p.low(-1).equals("to") || TO_DO.contains(before)) && !low.endsWith("ing")) {
            if (past == null || past.equals(low)) return null;
            if (own == null) return low.equals("found") ? found(low, w, null) : null;
            return own.word.equals(low) && has(own, "verb") ? found(low, w, only(lookup(low, Lang.EN, now), low, "verb")) : null;
        }
        if (own == null || !own.word.equals(low)) return null;
        if (low.equals("lay")) return next.matches("in|on|at|under|beside|between|behind|near|next|across|down|there|here|still|awake|asleep|dead|flat|back|around|[.,!?;]") && !THINGS.contains(p.low(2).equals("your") ? "your" : "")
                ? found("lie", w, only(lookup("lie", Lang.EN, now), "lie", "verb")) : null;
        boolean subject = SUBJECTS.contains(before) || Place.word(before) && (Names.person(p.token(b)) || isNoun(before) && !adjective(before) && !before.equals("bit") && !verbFirst(before));
        String verb = null;
        if (low.endsWith("ing") && d.firstKind(own).equals("noun") && !next.equals("of")
                && (!has(own, "adjective") || THINGS.contains(next) || PREPOSITIONS.contains(next))) {
            if ((ASKED.contains(before) || before.equals("be")) && !p.low(b - 1).startsWith("there") || before.matches("been|(?:i'm|(?:you|we|they)'re|(?:he|she|it)'s)") || p.low(-1).equals("to") && p.low(-2).equals("forward")
                    || THINGS.contains(next) && (PREPOSITIONS.contains(before) || before.matches("before|after|while|when"))) verb = EnglishVerbs.lemma(low);
        } else if (low.endsWith("ed") && !has(own, "verb") && past == null) {
            if (SUBJECTS.contains(before) || HAVE.contains(before) && !(isNoun(next) && !THINGS.contains(next)) || subject && THINGS.contains(next)) verb = EnglishVerbs.lemma(low);
        } else if (past != null && !past.equals(low) && d.firstKind(own).equals("noun") && subject && !next.equals("of") && !alone(p, b)) {
            verb = past;
        }
        return verb == null || verb.equals(low) || !has(d.exact(verb), "verb") ? null : found(verb, w, only(lookup(verb, Lang.EN, now), verb, "verb"));
    }

    /** Whether the clause has a verb besides the word: "He bought a chain saw in town", "The knife wound was deep". */
    private boolean alone(Place p, int subject) {
        for (int k = 1; Place.word(p.token(k)) && !CLAUSE.contains(p.low(k)); k++) if (TO_BE.contains(p.low(k)) || MODALS.contains(p.low(k)) || k == 1 && past(p.low(k))) return true;
        for (int k = subject; Place.word(p.token(k)) && !CLAUSE.contains(p.low(k)); k--) {
            String t = p.low(k);
            if (TO_BE.contains(t) || MODALS.contains(t) || past(t) || k < subject && verbFirst(t) && !PREPOSITIONS.contains(t)) return true;
        }
        return false;
    }

    private static final Set<String> CLAUSE = set("and but or because when while if that who which as so before after until than what where how");
    /** Before the plain form of a verb. */
    private static final Set<String> TO_DO = set("will would can could shall should may might must do does did don't doesn't didn't can't cannot won't couldn't wouldn't "
            + "shouldn't mustn't let's i'll you'll we'll they'll he'll she'll it'll");

    /** lost his phone, had never spoken, everything felt new: the past of a verb, not the adjective (or felt, the cloth) it also is. */
    private boolean acts(Place p, String low, String past, Dict.Entry own) {
        String next = p.low(1);
        int b = -1;
        while (OFTEN.contains(p.low(b))) b--;
        String before = p.low(b);
        if (past.equals(low) || BEFORE_NOUN.contains(p.low(-1)) || PREPOSITIONS.contains(p.low(-1))) return false;
        if (low.equals("felt")) return true;
        if (dict(Lang.EN).firstKind(own).equals("noun")) return false;
        boolean named = Place.word(before) && (Names.is(p.token(b)) || Character.isUpperCase(p.token(b).charAt(0)) && b == -1);
        boolean subject = named || Place.word(before) && isNoun(before) && !adjective(before) && !before.equals("bit");
        if (HAVE.contains(before) || subject && HAVE.contains(p.low(b - 1))) return true;
        if (before.matches("is|are|was|were|be|been|get|got|turn|turned|bottom|top|front|hand|side")) return false;
        if (THINGS.contains(next)) return true;                                           // left the lights on
        if (before.equals("and")) return next.endsWith("ly") || p.low(b - 1).endsWith("ed") || EnglishVerbs.irregularPast(p.low(b - 1)) != null;
        return subject && low.matches("left|lost|bent") && (named || !isNoun(next));       // not: the transport lost property office
    }

    private static final Set<String> HAVE = set("have has had having haven't hasn't hadn't i've you've we've they've");
    private static final Set<String> THINGS = set("a an the my your his her its our their it him them me us");

    private static final Set<String> BEFORE_NOUN = set("a an the my your his her its our their these those some any every each another no whose "
            + "one two three four five six seven eight nine ten many few several both");
    private static final Set<String> SUBJECTS = set("i you we they he she it who everyone everybody someone somebody nobody anyone people");
    private static final Set<String> MODALS = set("will would can could shall should may might must do does did don't doesn't didn't can't cannot "
            + "won't couldn't wouldn't shouldn't mustn't let's please i'll you'll we'll they'll he'll she'll it'll i'd you'd we'd they'd he'd she'd");
    private static final Set<String> OFTEN = set("always never also often just really still usually only sometimes then even not now both all");
    private static final Set<String> PREPOSITIONS = set("of for with from at in on by without into about");
    private static final Set<String> TO_BE = set("is are was were has have had will can");
    private static final Set<String> MOVING = set("go goes going went gone come came coming get got getting drive drove walk walked travel back way cycle "
            + "cycled return returned returning commute");

    /** The word kind a homograph is meant as (a turn, to turn), where the words around it say so for sure; else null. */
    private String kind(Place p, String w, String low) {
        Dict d = dict(Lang.EN);
        boolean noun = false, verb = false, adjective = false;
        List<String> all = new ArrayList<>(Collections.singletonList(w));
        if (d.find(w) == null) all.addAll(lists.forms(low, Lang.EN));
        for (String b : all) {
            Dict.Entry e = d.find(b);
            if (e == null) continue;
            noun = has(e, "noun");
            verb = has(e, "verb");
            adjective = has(e, "adjective");
            break;
        }
        verb |= EnglishVerbs.irregularPast(low) != null;
        if ((noun ? 1 : 0) + (verb ? 1 : 0) + (adjective ? 1 : 0) < 2) return null;
        // briefly: from the adjective, never from the verb
        if (low.endsWith("ly") && d.find(w) == null) return adjective ? "adjective" : null;
        boolean ing = low.endsWith("ing"), ed = low.endsWith("ed"), plural = low.endsWith("s") && d.find(w) == null;
        String first = d.find(w) == null ? "" : d.firstKind(d.find(w)), before = p.low(-1), next = p.low(1);
        int b = -1;
        while (OFTEN.contains(before) || before.equals("longer") || before.equals("no") && b < -1) before = p.low(--b);
        // Is it ready? Are you free? keep it open
        String verbBefore = p.low(b - 1);
        if (adjective && !first.equals("adverb") && SUBJECTS.contains(before) && (ASKED.contains(verbBefore) || before.equals("it") && Place.word(verbBefore) && !MODALS.contains(verbBefore)
                && verbFirst(verbBefore))) return "adjective";
        if (low.equals("better") || before.equals("to") && plural) verb = false;
        if (verb && !ing) {
            if (before.equals("to")) {
                boolean place = low.equals("work") && MOVING.contains(p.low(-2));
                return place ? "noun" : "verb";
            }
            if (SUBJECTS.contains(before) || MODALS.contains(before)) return "verb";
            // Turn left, Call me: an order, or a question's helper before its subject (Did you call?)
            if (p.opens() && !ed && (BEFORE_NOUN.contains(next) || next.matches("me|him|us|them|it|here|there|up|down|off|on|in|out"))) return "verb";
        }
        // back to the article over the adjectives between: a good long rest
        int k = -1;
        while (k > -4 && Place.word(p.token(k)) && !BEFORE_NOUN.contains(p.low(k)) && !p.low(k).endsWith("'s") && adjective(p.low(k))) k--;
        boolean phrase = BEFORE_NOUN.contains(p.low(k)) || p.low(k).endsWith("'s") && !SUBJECTS.contains(p.low(k).replace("'s", "")) && !p.low(k).matches("that's|there's|what's|here's|let's");
        if (phrase) {
            // three minutes early: a plural is the noun, whatever follows; not the whole flat smells, a woman in front of her turns
            if (plural) return !noun || verb && (k < -1 && isNoun(p.low(-1)) || before.equals("her") && PREPOSITIONS.contains(p.low(-2)) && Place.word(next)
                    || Numbers.valueOf(before) >= 0 && has(d.find(p.low(-2)), "noun") && !verbFirst(p.low(-2))) ? null : "noun";
            // her plane lands: the noun and its verb
            if (noun && first.equals("noun") && next.endsWith("s") && !next.endsWith("ss") && !p.low(2).matches("|[.,!?;:].*") && !TO_BE.contains(p.low(2))) return "noun";
            // round the plants, Henry the Eighth, a filling will do, the flat next to mine
            if (next.matches("a|an|the|my|your|his|her|its|our|their|these|those") || low.equals("next") || low.equals("will") && k < -1
                    || Numbers.valueOf(low) >= 0 && !before.matches("a|an|one|two|three|this")) return null;
            boolean more = Place.word(next) && !TO_BE.contains(next) && !PREPOSITIONS.contains(next) && !next.equals("next")
                    && (namesThing(next) && !adjective(next) || adjective(next) && Place.word(p.token(2)) && namesThing(p.low(2))
                    || adjective && !first.equals("noun") && isNoun(next) && !next.endsWith("ed") && !(next.endsWith("s") && verbFirst(next)));
            // the first five minutes, a grey one
            if (adjective && (low.matches("first|last") && Place.word(next) && !TO_BE.contains(next) || next.matches("ones?"))) return "adjective";
            // the ground floor, a stone cottage: two nouns
            if (more) return adjective && !first.equals("noun") ? "adjective" : null;
            if (ing && d.find(w) == null || first.equals("adjective") && Numbers.valueOf(before) >= 0) return null;
            if (noun && !ed) return "noun";
            return null;
        }
        if (k == -1 && PREPOSITIONS.contains(p.low(-1)) && noun && !ing && !ed && !(Place.word(next) && namesThing(next))
                && !low.matches("last|first|least|most|once|all|that|long|short|good|best|general|particular|time")) return "noun";
        return null;
    }

    private boolean isNoun(String t) {
        Dict.Entry e = dict(Lang.EN).find(t);
        if (e == null) for (String b : lists.forms(t, Lang.EN)) if (e == null) e = dict(Lang.EN).find(b);
        return has(e, "noun");
    }

    private boolean adjective(String t) {
        Dict.Entry e = dict(Lang.EN).find(t);
        if (e == null) for (String b : lists.forms(t, Lang.EN)) if (e == null) e = dict(Lang.EN).find(b);
        return has(e, "adjective") || t.equals("very") || t.equals("more") || t.equals("most");
    }

    /** A noun, or an adjective before one, follows. */
    private boolean namesThing(String t) {
        Dict d = dict(Lang.EN);
        Dict.Entry e = d.find(t);
        if (e == null) for (String b : lists.forms(t, Lang.EN)) if (e == null) e = d.find(b);
        if (e == null) return !t.matches(".*(ed|ly)");
        String k = d.firstKind(e);
        return k.equals("noun") || k.equals("adjective") || k.equals("proper noun");
    }

    /** Particles that are hardly ever a preposition after a verb: got up, came back. */
    private static final Set<String> PARTICLES = set("up out off away back down together along ahead behind apart married");
    private static final Set<String> OBJECTS = set("me you him her it us them this that these those");

    /** The English verb of two words a tapped word is part of (woke up, put it on), from the built-in list; else null. */
    private Found phrasal(Place p, long now) {
        if (lists.phrasal == null) return null;
        Set<String> small = small();
        // the tapped word is the verb, or one of the small words after it
        for (int back = 0; back <= (small.contains(p.low(0)) ? 4 : 0); back++) {
            String t = p.token(-back);
            if (!Place.word(t)) return null;
            boolean follows = false;
            for (int k = 1; k <= 4 && !follows; k++) follows = small.contains(p.low(k - back));
            if (!follows) continue;
            Phrasal.Entry best = null;                                     // put up with, before put up
            int[] places = null;
            for (Phrasal.Entry e : families.computeIfAbsent(p.low(-back), w -> lists.phrasal.english(infinitive(w)))) {
                int[] at = parts(p, -back, e.verb.split(" "));
                if (at == null || places != null && at.length <= places.length) continue;
                best = e;
                places = at;
            }
            Lookup l = best == null || back > 0 && !contains(places, 0) ? null : lists.phrasal.lookup(best.verb, now);
            if (l == null) continue;
            StringBuilder b = new StringBuilder(t);
            for (int k = 1; k < places.length; k++) b.append(places[k] == places[k - 1] + 1 ? " " : " … ").append(p.token(places[k]));
            return found(best.verb, b.toString(), l);
        }
        return null;
    }

    private static final Set<String> ASKED = set("is are was were am isn't aren't wasn't weren't");
    private static final Set<String> BE = set("is are was were be been being am get got gets getting");

    /** A verb before anything else: get, go, cut (not work, which may be the object). */
    private boolean verbFirst(String t) {
        String past = EnglishVerbs.irregularPast(t);
        Dict.Entry e = dict(Lang.EN).find(past != null ? past : t);
        if (e == null) for (String b : lists.forms(t, Lang.EN)) if (e == null) e = dict(Lang.EN).find(b);
        return e != null && dict(Lang.EN).firstKind(e).equals("verb");
    }

    private static boolean contains(int[] at, int place) {
        for (int a : at) if (a == place) return true;
        return false;
    }

    /** The phrasal verbs of each verb form met so far: a text has few different ones. */
    private final Map<String, List<Phrasal.Entry>> families = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile Set<String> small;

    private Set<String> small() {
        Set<String> s = small;
        if (s == null) small = s = lists.phrasal.small();
        return s;
    }

    private String infinitive(String low) {
        String known = EnglishVerbs.knownLemma(low);
        if (known != null) return known;
        String l = EnglishVerbs.lemma(low);
        if (l == null) return low;
        return lists.phrasal.english(l).isEmpty() && !lists.phrasal.english(l + "e").isEmpty() ? l + "e" : l;
    }

    /** Where the words of a phrasal verb stand from {@code from} on, or null when it is not meant there. */
    private int[] parts(Place p, int from, String[] verb) {
        int[] at = new int[verb.length];
        at[0] = from;
        String whole = String.join(" ", verb), before = p.low(from - 1);
        int k = from + 1;
        // his hand in his pocket, go back down the hill: no verb
        if (BEFORE_NOUN.contains(before) || before.endsWith("'s") && !before.matches("(?:let|what|that|who|he|she|it|there|where|how|everything|something|nothing)'s") || verb[0].equals("back") && MOVING.contains(before)) return null;
        // put it on, take your shoes off: up to three words between, none of them another preposition
        if (!p.low(k).equals(verb[1])) {
            if (verb.length > 2 || PREPOSITIONS.contains(verb[1]) && !verb[1].equals("on") && !verb[1].equals("in")) return null;
            int gap = 0;
            while (gap < 3 && !p.low(k).equals(verb[1])) {
                String t = p.low(k);
                if (!Place.word(t) || PREPOSITIONS.contains(t) || t.equals("to") || PARTICLES.contains(t)) return null;
                if (gap == 0 && !OBJECTS.contains(t) && !BEFORE_NOUN.contains(t) && !Character.isUpperCase(p.token(k).charAt(0))) return null;
                // When do you get up? You've got your work cut out: up is the other verb's
                if (gap > 0 && !BEFORE_NOUN.contains(p.low(k - 1)) && !p.low(k - 1).equals("this") && (OBJECTS.contains(p.low(k - 1)) || verbFirst(t))) return null;
                gap++;
                k++;
            }
            // holds the back of the bike
            if (!p.low(k).equals(verb[1]) || BEFORE_NOUN.contains(p.low(k - 1)) && !OBJECTS.contains(p.low(k - 1))) return null;
            String thing = p.low(k - 1), then = p.low(k + 1);
            // brought the box up the stairs, looked him up and down, work the night shift out of town (but: woke me up the next day)
            // gave you back the card
            boolean again = verb[1].equals("back") && gap == 1 && OBJECTS.contains(thing);
            if (then.equals("home")
                    || !again && then.matches("a|an|the|my|your|his|her|its|our|their") && !p.low(k + 2).matches("next|following|same|other|moment|minute|second|whole")
                    || then.equals("to") && verb[1].matches("up|down") || then.equals("and") && PARTICLES.contains(p.low(k + 2))) return null;
            // took a day off, took the bus back, put her hand up
            if (whole.equals("take off") && thing.matches(TIME) || verb[1].equals("back") && thing.matches(RIDE) || whole.equals("put up") && thing.matches("hands?|arms?")) return null;
            // put the book on the table
            if (!PARTICLES.contains(verb[1]) && Place.word(p.token(k + 1)) && !then.matches("and|or|but|before|when|because|again|now|for|as|so")
                    && !(whole.equals("hand in") && then.matches("by|late|early|on|at|today|tomorrow|yesterday|yet|last|next"))) return null;
        } else if (!PARTICLES.contains(verb[1]) && verb.length == 2 && !SURE_VERBS.contains(whole)) {
            // came in the evening, went on Monday
            String t = p.low(k + 1);
            if (Place.word(t) && !t.matches("and|or|but|before|when|because|again|now|as|so|to|with") && !(whole.equals("go on") && t.matches("here|there|in|at|outside|inside"))
                    && !(whole.matches("(?:go|keep) on") && t.endsWith("ing") && t.length() > 4 && !t.matches("evening|morning|during|thing|king|ring|spring|string|nothing|(?:some|any|every)thing")) && !(whole.equals("check in") && t.equals("at"))
                    && !(whole.equals("get on") && (t.matches("well|badly|better|fine|at") || BEFORE_NOUN.contains(t) && p.low(k + 2).matches(RIDE))) && !(whole.equals("take on") && (BEFORE_NOUN.contains(t) || t.matches("more|new|extra")) && !p.low(k + 2).matches("left|right|first|last|way|day|morning")))
                return null;
        }
        // ran into an old friend, into trouble; ran into the house
        if (whole.equals("run into")) {
            boolean met = false;
            for (int x = k + 1; x <= k + 4 && Place.word(p.token(x)) && !PREPOSITIONS.contains(p.low(x)); x++) met |= p.low(x).matches(MET) || Names.person(p.token(x));
            if (!met) return null;
        }
        // ran out of milk, out of time; ran out of the house, out of school
        if (whole.equals("run out of")) {
            String place = p.low(k + 2);
            if (place.matches("school|bed|church|town|work|class|doors|here|there|prison|hospital")
                    || place.matches("a|an|the|my|your|his|her|its|our|their|this|that|these|those") && !p.low(k + 3).matches("money|time|food|supplies|patience|ideas|medicine|cash|savings|stuff")) return null;
        }
        // looked up at the board, looks out of the window, came up to him, wait for an hour: said of the place or the time
        String then = p.low(k + 1);
        if (verb.length == 2 && (whole.equals("look up") && then.matches("at|from|to") || whole.equals("look out") && Place.word(then)
                || whole.matches("(?:go|walk) out") && then.equals("of")
                || whole.matches("(?:come|go|look|put|back) (?:up|down)") && then.equals("to") || whole.equals("hold up") && !BE.contains(before) || whole.equals("work out") && then.equals("of")
                || whole.equals("look for") && (then + " " + p.low(k + 2)).matches("(?:hours|ages) .*|an? (?:while|moment|minute|second)")
                || whole.equals("wait for") && (Numbers.valueOf(then) >= 0 || Character.isDigit((then + " ").charAt(0))
                || (then + " " + p.low(k + 2)).matches("(?:long|hours|ages|days|weeks|months|years) .*|(?:a|an) (?:while|moment|minute|second|hour|few|long|week|couple).*")))) return null;
        at[1] = k;
        for (int x = 2; x < verb.length; x++) {
            at[x] = ++k;
            if (!p.low(k).equals(verb[x])) return null;
        }
        return at;
    }

    private static final String TIME = "(?:day|week|month|year|morning|afternoon|evening|night|hour|minute|time|monday|tuesday|wednesday|thursday|friday|saturday|sunday"
            + "|january|february|march|april|may|june|july|august|september|october|november|december|summer|winter|weekend)s?";
    private static final String MET = "(?:friend|neighbou?r|colleague|teacher|classmate|cousin|brother|sister|problem|difficult(?:y|ie)|people|boss|uncle|aunt|doctor)s?|trouble|someone|somebody|me|you|him|her|us|them|each";
    private static final String RIDE = "bus|train|ferry|boat|plane|flight|taxi|cab|tram|tube|metro|underground|subway|coach|car|lift|bike|ship";

    /** Two-word verbs meant whatever follows: look for the key, turn on the light. */
    private static final Set<String> SURE_VERBS = new HashSet<>(Arrays.asList("look for", "look after", "look at", "look into", "wait for",
            "listen to", "deal with", "think about", "turn on", "switch on", "put on", "try on", "fill in", "hand in", "turn into", "take after", "stand for", "come across", "run into", "hold on"));

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }
}
