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
         * abwinken, Sonntag of sonntags); else null.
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
        if (f == null) f = lang == Lang.DE ? german(w, p, now) : lang == Lang.EN ? english(w, p, phrases, now) : null;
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
            Found f = name(p) ? null : out.containsKey(p.at()) ? null : phrase(p, lang, 0);
            if (f == null && lang == Lang.EN && !name(p)) f = phrasal(p, 0);
            if (f != null) out.put(p.at(), f.word);
            else if (name(p)) out.put(p.at(), "");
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

    /** The fixed phrase the word is part of (of course, zu Hause, es gibt), or null. */
    private Found phrase(Place p, Lang lang, long now) {
        Dict d = dict(lang);
        if (d == null) return null;
        Found best = null;
        for (String whole : lang == Lang.DE ? GERMAN : ENGLISH) {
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
                p.tokens.add(m.group().replace('’', '\''));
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
            return token(by).toLowerCase(Locale.ROOT);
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

    private static final Set<String> TITLES = set("Herr Herrn Frau Familie Dr Prof Mr Mrs Ms Miss Sir Onkel Tante Aunt Uncle Opa Oma Schwester "
            + "Pfleger Professor Doktor Doctor Officer Nurse");

    /** Whether the word is the name after Frau, Mr or a first name: Herr Klein, Dr. Becker, Tom Baker. */
    static boolean isName(String sentence, int at) {
        Place p = Place.of(sentence, at, "");
        return p != null && name(p);
    }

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

    private static boolean name(Place p) {
        if (!Character.isUpperCase(p.token(0).charAt(0))) return false;
        String before = p.token(-1);
        // Dr. Becker, Mr. Brook (Herr Doktor. Auf Wiedersehen!)
        if (before.equals(".") && p.token(-2).matches("Dr|Prof|Mr|Mrs|Ms|Hr|Fr|St|Gen|Sen|Gov|Rev|Capt")) return true;
        // eine Frau Kräuter aus ihrem Garten: that Frau is no title
        if (before.equals("Frau") && p.low(-2).matches(ARTICLES)) return false;
        if (before.equals("Schwester") || before.equals("Pfleger") || before.equals("Nurse")) return Names.person(p.token(0));
        return TITLES.contains(before) && !TITLES.contains(p.token(0)) || Names.person(before) && !before.endsWith("s")
                && !before.contains("'") && p.token(0).length() > 1 && surname(p.token(0));
    }

    /** After a first name: a family name, no noun of the sentence (gibt Neda Wasser). */
    private static boolean surname(String w) {
        return w.length() > 2 && Character.isLowerCase(w.charAt(1)) && Names.person(w);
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

    private static boolean has(Dict.Entry e, String kind) {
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
    }

    private Found german(String w, Place p, long now) {
        String low = w.toLowerCase(Locale.GERMAN);
        if (p != null && name(p)) return new Found(w, w, null, true, null);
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
        Found f = inside ? noun(w, low, now) : small(w, low, upper, p, now);
        if (f != null) return f;
        for (String s : WITH_DAS) if (low.equals(s + "s")) return found(s, w, lookup(s, Lang.DE, now));
        long n = w.length() > 4 ? Numbers.valueOf(low) : -1;
        if (n > 12 && Numbers.languageOf(low, n) == Lang.DE) return found(w, w, Resolver.number(n, Lang.DE, now));
        return untold(w, low, upper, !inside, now);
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
        String verb = GermanVerbs.knownLemma(low);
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
    private Found noun(String w, String low, long now) {
        String plural = lists.nounFirst(w);
        if (plural != null) return found(plural, w, only(lookup(plural, Lang.DE, now), plural, "noun"));
        Dict d = dict(Lang.DE);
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
        // viele, andere, etwas with the capital of a title or an old spelling
        Dict.Entry e = d == null ? null : d.exact(low);
        if (title == null && e != null && !has(e, "verb")) return found(low, w, lookup(low, Lang.DE, now));
        Resolver.LastPart part = title == null ? null : lists.lastPart(title);
        return title == null || title.equals(w) ? null : partly(title, w, part == null ? null : lookup(part.base, Lang.DE, now));
    }

    /** A female form keeps its own title with the male noun's meaning: Hausärztinnen → Hausärztin. */
    private static Found titled(String w, String base, Lookup l) {
        String f = female(w, base);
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
        if (v != null) return verb(v, w, p, now);
        if (low.matches("hohe[mnrs]?") && lookup("hoch", Lang.DE, now) != null) return found("hoch", w, only(lookup("hoch", Lang.DE, now), "hoch", "adjective"));
        // Fragen Sie den Arzt: the verb, not die Fragen
        boolean asks = upper && p != null && p.opens() && p.token(1).matches("Sie|sie|wir|ich|ihr|du|er|es|man|uns|mich|mir");
        Dict d = dict(Lang.DE);
        // die reichen Leute, der gefallene Schnee: between an article and its noun stands no verb
        String adj = !upper && p != null && p.low(-1).matches(ARTICLES) && Place.word(p.token(1)) && Character.isUpperCase(p.token(1).charAt(0))
                ? lists.adjectiveBase(low) : null;
        if (adj != null && !adj.equals(low) && d != null && has(d.exact(low), "verb"))
            return found(adj, w, only(lookup(adj, Lang.DE, now), adj, "adjective"));
        String noun = upper && !asks ? lists.nounFirst(w) : null;
        // Haben Sie Zeit? is no credit side
        Lookup l = lookup(noun != null ? noun : asks ? low : w, Lang.DE, now);
        if (l == null && upper) l = lookup(low, Lang.DE, now);
        if (l != null) {
            Dict.Entry e = d.find(l.query);
            String title = upper && e.word.equals(low) ? low : lists.germanCase(l.query);
            // hat verloren: to lose; ist verloren: lost
            if (p != null && !upper && !has(e, "verb")) for (String x : GermanVerbs.lemmas(low))
                if (has(d.exact(x), "verb") && SeparatedVerbs.participle(x).equals(low) && had(p)) return verb(x, w, p, now);
            // the verb of the same letters is not meant beside another verb: Das Hemd ist weiß
            if (p != null && !upper && !verbs.finite(low).isEmpty() && !has(e, "verb") && !e.word.equals(l.baseForm)) l = d.lookup(l.query, now);
            if (has(e, "verb") && e.word.equals(low)) {
                // seven or to sift, my or to mean: only the first before a noun
                boolean more = has(e, "number") || has(e, "adjective") || has(e, "adverb") || has(e, "noun");
                for (String k : Dict.FUNCTION) more |= has(e, k);
                if (!more || GermanVerbs.isModal(low)) return verb(low, w, p, now);
                if (p != null && beforeNoun(p)) l = without(l, "verb");
            }
            return found(title, w, l);
        }
        if (upper && Names.is(w)) return found(w, w, null);
        List<String> forms = new ArrayList<>(lists.forms(w, Lang.DE));
        if (upper) for (String b : lists.forms(low, Lang.DE)) if (!forms.contains(b)) forms.add(b);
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

    private static boolean had(Place p) {
        for (String t : p.clause(JOINS)) if (t.toLowerCase(Locale.GERMAN).matches("hat|habe|hast|haben|habt|hatte|hatten|hattest|hattet|hätte|hätten|hättest")) return true;
        return false;
    }

    private boolean beforeNoun(Place p) {
        for (int k = 1; k <= 3 && Place.word(p.token(k)); k++) {
            if (Character.isUpperCase(p.token(k).charAt(0))) return true;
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
        if (e == null || has(e, "verb") || Dict.FUNCTION.contains(dict(Lang.DE).firstKind(e)) || !p.token(0).equals(low) && !p.opens()) return null;
        String v = null;
        for (String x : verbs.finite(low)) if (v == null && has(dict(Lang.DE).exact(x), "verb")) v = x;
        if (v == null || v.equals(low)) return null;
        boolean subject = false;
        List<String> clause = p.clause(JOINS);
        if (clause.isEmpty()) return null;
        // entfernt, überrascht: as often a participle; the verb only beside its subject or at the end of a clause with dass
        if (SeparatedVerbs.participle(v).equals(low) && !(p.token(-1) + " " + p.token(1)).matches("(?:.* )?(?:ich|er|sie|es|du|man|wer)(?: .*)?")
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
        for (int k = 2; k < infinitive.length() - 3 && d != null; k++)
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

    // ------------------------------------------------------------------ English

    private Found english(String w, Place p, boolean phrases, long now) {
        if (p != null && name(p)) return new Found(w, w, null, true, null);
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
                if (Names.is(host) || Names.person(host)) return found(host, w, null);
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
            if (kind == null && !low.endsWith("s") && !low.endsWith("er") && !low.endsWith("est") && has(d.find(b), "verb")
                    && (low.endsWith("ed") || low.endsWith("ing") || b.equals(EnglishVerbs.lemma(low)))) kind = "verb";
            return found(b, w, kind == null ? l : only(l, b, kind));
        }
        return null;
    }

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
    private static final Set<String> SUBJECTS = set("i you we they he she it who");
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
        // the tapped word is the verb, or one of the small words after it
        for (int back = 0; back <= 4; back++) {
            String t = p.token(-back);
            if (!Place.word(t)) return null;
            for (Phrasal.Entry e : lists.phrasal.english(infinitive(p, -back))) {
                int[] at = parts(p, -back, e.verb.split(" "));
                if (at == null || back > 0 && !contains(at, 0)) continue;
                Lookup l = lists.phrasal.lookup(e.verb, now);
                if (l == null) continue;
                StringBuilder b = new StringBuilder(t);
                for (int k = 1; k < at.length; k++) b.append(at[k] == at[k - 1] + 1 ? " " : " … ").append(p.token(at[k]));
                return found(e.verb, b.toString(), l);
            }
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

    private String infinitive(Place p, int by) {
        String low = p.low(by), known = EnglishVerbs.knownLemma(low);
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
        if (BEFORE_NOUN.contains(before) || before.endsWith("'s") && !before.equals("let's") || verb[0].equals("back") && MOVING.contains(before)) return null;
        // put it on, take your shoes off: up to three words between, none of them another preposition
        if (!p.low(k).equals(verb[1])) {
            if (verb.length > 2 || PREPOSITIONS.contains(verb[1]) && !verb[1].equals("on") && !verb[1].equals("in")) return null;
            int gap = 0;
            while (gap < 3 && !p.low(k).equals(verb[1])) {
                String t = p.low(k);
                if (!Place.word(t) || PREPOSITIONS.contains(t) || t.equals("to") || PARTICLES.contains(t)) return null;
                if (gap == 0 && !OBJECTS.contains(t) && !BEFORE_NOUN.contains(t) && !Character.isUpperCase(p.token(k).charAt(0))) return null;
                // When do you get up? You've got your work cut out: up is the other verb's
                if (gap > 0 && (OBJECTS.contains(p.low(k - 1)) && !BEFORE_NOUN.contains(p.low(k - 1)) || verbFirst(t))) return null;
                gap++;
                k++;
            }
            // holds the back of the bike
            if (!p.low(k).equals(verb[1]) || BEFORE_NOUN.contains(p.low(k - 1)) && !OBJECTS.contains(p.low(k - 1))) return null;
            // put the book on the table
            if (!PARTICLES.contains(verb[1]) && Place.word(p.token(k + 1)) && !p.low(k + 1).matches("and|or|but|before|when|because|again|now|for|as|so")) return null;
        } else if (!PARTICLES.contains(verb[1]) && verb.length == 2 && !SURE_VERBS.contains(whole)) {
            // came in the evening, went on Monday
            String t = p.low(k + 1);
            if (Place.word(t) && !t.matches("and|or|but|before|when|because|again|now|as|so|to|with")) return null;
        }
        // looked up at the board, looks out of the window, came up to him, wait for an hour: said of the place or the time
        String then = p.low(k + 1);
        if (verb.length == 2 && (whole.equals("look up") && then.matches("at|from|to") || whole.equals("look out") && Place.word(then)
                || whole.matches("(?:come|go|look|put|back) (?:up|down)") && then.equals("to") || whole.equals("hold up") && !BE.contains(before)
                || whole.equals("wait for") && (Numbers.valueOf(then) >= 0 || Character.isDigit((then + " ").charAt(0))
                || (then + " " + p.low(k + 2)).matches("(?:long|hours|ages|days|weeks|months|years) .*|(?:a|an) (?:while|moment|minute|second|hour|few|long|week|couple).*")))) return null;
        at[1] = k;
        for (int x = 2; x < verb.length; x++) {
            at[x] = ++k;
            if (!p.low(k).equals(verb[x])) return null;
        }
        return at;
    }

    /** Two-word verbs meant whatever follows: look for the key, turn on the light. */
    private static final Set<String> SURE_VERBS = new HashSet<>(Arrays.asList("look for", "look after", "look at", "look into", "wait for",
            "listen to", "deal with", "think about", "turn on", "switch on", "put on", "try on", "fill in", "hand in", "turn into", "take after", "stand for"));

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }
}
