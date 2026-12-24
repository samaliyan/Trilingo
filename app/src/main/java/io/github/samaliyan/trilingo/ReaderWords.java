package io.github.samaliyan.trilingo;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words of a text in the Reader and how well the learner knows them, for the text's colours and its share of
 * known words. A word is judged by its spelling, once; only a verb in two parts is judged as the whole verb at both
 * places ("kommt … an": ankommen), and a name after Herr or Mr is a name. Pure Java.
 */
final class ReaderWords {
    /** Before the key of a word that is a name where it stands (Herr Klein), apart from the word (klein). */
    private static final String NAME = "@";

    /** A word of the text: the key its state is kept under, and its place. */
    interface OnWord {
        void word(String key, int start, int end);
    }

    private final WordInText words;
    private final Resolver lists;
    private final Lang lang;
    /** A word's level (B1), or null. */
    private final Function<String, String> level;
    /** The places of each page that its words' spelling does not say, found once a page (its words are asked for again and again). */
    private final Map<String, Map<Integer, String>> special = new HashMap<>();
    /** Names the text itself shows ({@link #findNames}), as {@link Reading#key}; null before its pages were counted. */
    private volatile Set<String> names;

    ReaderWords(WordInText words, Resolver lists, Lang lang, Function<String, String> level) {
        this.words = words;
        this.lists = lists;
        this.lang = lang;
        this.level = level;
    }

    private synchronized Map<Integer, String> special(String page) {
        return special.computeIfAbsent(page, t -> words.special(t, lang));
    }

    /** The words of a page in their order, each under its key. */
    void each(String page, OnWord to) {
        Map<Integer, String> at = special(page);
        Matcher m = Reading.WORD.matcher(page);
        while (m.find()) {
            String s = at.get(m.start());
            // Mrd., Abs., Gen.: a short form without an entry is no word to learn
            if (s == null && page.startsWith(".", m.end()) && Reading.isShort(m.group(), lang) && words.kept(m.group(), lang).entry == null) s = "";
            to.word(s == null ? m.group() : s.isEmpty() ? NAME + m.group() : s, m.start(), m.end());
        }
    }

    /** The key of the word at a place of a page (as written there: don’t with its own apostrophe), or null. */
    String at(String page, int place) {
        String[] found = {null};
        each(page, (k, a, b) -> {
            if (place >= a && place < b) found[0] = k;
        });
        return found[0];
    }

    /** The counts over all pages, by the states {@code status} gives (asked once for each different word). */
    Reading.Stats stats(Iterable<String> pages, Function<String, Reading.Status> status) {
        if (names == null) names = findNames(pages);
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String p : pages) each(p, (k, a, b) -> n.merge(k, 1, Integer::sum));
        return Reading.stats(n, status);
    }

    /**
     * How well a word is known: marked known; saved (learned after three weeks of good reviews, else being
     * learned), also under its dictionary form (gingen → gehen); a word of a level below the reader's (A1 for
     * a B1 reader), and the smallest words (und, jeden, it's) for all, but not one the learner said they do not know yet
     * ({@code not}); a name is not counted. Else new.
     *
     * @param saved the saved words by {@link Reading#key}, with their review interval
     * @param my    the reader's level (B1), or null
     */
    Reading.Status judge(String w, Map<String, Double> saved, Predicate<String> known, Predicate<String> not, String my) {
        switch (basis(w, saved, known, not, my)) {
            case NEW: return Reading.Status.NEW;
            case NAME: return Reading.Status.NAME;
            case LEARNING: return Reading.Status.LEARNING;
            default: return Reading.Status.KNOWN;
        }
    }

    /**
     * What {@link #judge} goes by: marked known by the learner, learned in Review, only taken from their level (or one of
     * the smallest words), nothing to know (an abbreviation of a title, a letter); saved and being learned; new; a name.
     */
    enum Basis { MARKED, REVIEWED, LEVEL, NOTHING, LEARNING, NEW, NAME }

    Basis basis(String w, Map<String, Double> saved, Predicate<String> known, Predicate<String> not, String my) {
        if (w.startsWith(NAME)) return Basis.NAME;
        if (w.length() < 2 || TITLES.matcher(w).matches()) return Basis.NOTHING;
        String k = Reading.key(w);
        if (known.test(k)) return Basis.MARKED;
        WordInText.Found f = words.kept(w, lang);
        String base = Reading.key(f.word);
        Double iv = saved.get(k);
        if (iv == null) iv = saved.get(base);
        if (iv == null) iv = saved.get(plain(base));
        // lost, saved from "she lost it" as lose
        List<String> forms = lists.forms(w, lang);
        for (String b : forms) if (iv == null && sameCase(b, w)) iv = saved.get(Reading.key(b));
        if (iv != null) return iv >= 21 ? Basis.REVIEWED : Basis.LEARNING;
        boolean unknown = not.test(k);
        if (!unknown) {
            if (known.test(base) || known.test(plain(base))) return Basis.MARKED;
            for (String b : forms) if (sameCase(b, w) && known.test(Reading.key(b))) return Basis.MARKED;
        }
        // "Not known yet" of gehen is one of ging too
        unknown |= not.test(base) || not.test(plain(base));
        for (String b : forms) unknown |= sameCase(b, w) && not.test(Reading.key(b));
        if (unknown) return Basis.NEW;
        // it's, they've, didn't: as well known as it, they, did
        String host = lang == Lang.EN ? host(k) : null;
        if (host != null && !host.equals(k)) return basis(Character.isUpperCase(w.charAt(0)) ? Compounds.capital(host) : host, saved, known, not, my);
        String dictionary = plain(f.word), l = level.apply(dictionary);
        if (l == null) l = level.apply(dictionary.contains(" ") ? dictionary.substring(0, dictionary.indexOf(' ')) : w);    // spazieren gehen
        // Hausärztin: as well known as Hausarzt
        if (l == null && lang == Lang.DE && dictionary.endsWith("in")) for (String b : forms) if (l == null && sameCase(b, w)) l = level.apply(b);
        // sonntags, vormittags: as well known as Sonntag
        if (l == null && f.entry == null && f.part != null && k.equals(w) && k.equals(Reading.key(f.part.query) + "s")) l = level.apply(f.part.query);
        if (l != null && my != null && l.compareTo(my) < 0) return Basis.LEVEL;
        if (small(f.word, l) || small(f.word, level.apply(w)) || lang == Lang.DE && small(f.word, level.apply(f.word.replaceFirst("[rs]$", "")))) return Basis.LEVEL;
        // Köln: Cologne, in the dictionary as a name
        boolean named = f.entry == null ? name(w) : l == null && Character.isUpperCase(w.charAt(0)) && f.proper();
        return named ? Basis.NAME : Basis.NEW;
    }

    /** How many words of the text (not names) each {@link Basis} stands for. */
    Map<Basis, Integer> bases(Iterable<String> pages, Function<String, Basis> basis) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String p : pages) each(p, (k, a, b) -> n.merge(k, 1, Integer::sum));
        Map<Basis, Integer> out = new java.util.EnumMap<>(Basis.class);
        for (Map.Entry<String, Integer> w : n.entrySet()) {
            Basis b = basis.apply(w.getKey());
            if (b != Basis.NAME) out.merge(b, w.getValue(), Integer::sum);
        }
        return out;
    }

    /**
     * The parts of the text's known share in percent, in the order level, marked, reviewed, learning: together what
     * {@link Reading.Stats#percent} says.
     */
    static int[] shares(Map<Basis, Integer> n) {
        int all = 0;
        for (int x : n.values()) all += x;
        int[] parts = {n.getOrDefault(Basis.LEVEL, 0) + n.getOrDefault(Basis.NOTHING, 0), n.getOrDefault(Basis.MARKED, 0),
                n.getOrDefault(Basis.REVIEWED, 0), n.getOrDefault(Basis.LEARNING, 0)};
        int[] out = new int[parts.length];
        int sum = 0, said = 0;
        for (int i = 0; i < parts.length; i++) {
            sum += parts[i];
            // (rounded so that they add up)
            int to = all == 0 ? 0 : Math.round(100f * sum / all);
            out[i] = to - said;
            said = to;
        }
        return out;
    }

    /** Angaben is no form of angeben. */
    private boolean sameCase(String form, String w) {
        return lang != Lang.DE || Character.isUpperCase(form.charAt(0)) == Character.isUpperCase(w.charAt(0));
    }

    /** "sich freuen" → freuen, "to go" → go. */
    private static String plain(String base) {
        return base.replaceFirst("^(sich|der|die|das|to) ", "");
    }

    /** The word before 's, 've, 'd, 'll, 'm, 're and n't, else the word itself. */
    static String host(String low) {
        if (low.equals("can't") || low.equals("won't") || low.equals("shan't")) return low.equals("can't") ? "can" : low.equals("won't") ? "will" : "shall";
        return low.replaceFirst("(?<=.)(?:'(?:s|ve|d|ll|m|re)|n't|(?<=s)')$", "");
    }

    /**
     * One of the smallest, most common words (articles, pronouns, prepositions, conjunctions): known from the start.
     * Asked with the level of each of its forms: jede and jeden are of A1, jeder and jedem in the list of A2.
     */
    private boolean small(String word, String level) {
        if (level != null && !level.equals("A1")) return false;
        Dict d = lang == Lang.DE ? lists.deDict : lists.enDict;
        Words list = lang == Lang.DE ? lists.de : lists.en;
        Dict.Entry e = d == null ? null : d.exact(word.toLowerCase(java.util.Locale.ROOT));
        if (e == null || list == null || !Dict.FUNCTION.contains(d.firstKind(e))) return false;
        int rank = list.rank(word);
        return rank >= 0 && rank < 1000;
    }

    private static final Pattern TITLES = Pattern.compile("Dr|Prof|Hr|Fr|Mr|Mrs|Ms");

    /**
     * A name, without an entry in the dictionary. In German every noun has a capital (Pendler, Schienennetz): only a
     * name the app knows or the text shows is one; in English a capital is enough when no list has the word.
     */
    private boolean name(String w) {
        if (!Character.isUpperCase(w.charAt(0))) return false;
        Set<String> n = names;
        return Names.is(w) || Names.person(w) || n != null && (n.contains(Reading.key(w)) || n.contains(owner(w)))
                || lang != Lang.DE && !lists.isWord(lang, w);
    }

    /** "Effis" → effi. */
    private static String owner(String w) {
        return Reading.key(w).replaceFirst("(?<=..)'?s$", "");
    }

    /**
     * The names a text shows: any word after Herr or Mr; and in German a word no list has that comes again and again
     * without an article and with a verb of one person ("Effi lachte", never "die Effis lachten"): without this the
     * hero of a novel would count as its most common new word; or that is a place (in Neukölln, aus Schiras). A word
     * met once or twice needs more: what only a person does ("Laleh lachte") or is ("meine Freundin Laleh").
     */
    private Set<String> findNames(Iterable<String> pages) {
        Set<String> out = new HashSet<>();
        Map<String, int[]> seen = new HashMap<>();             // how often, after an article, before such a verb, as a place, as a person
        for (String page : pages) {
            Map<Integer, String> at = special(page);
            for (Map.Entry<Integer, String> e : at.entrySet()) if (e.getValue().isEmpty()) {
                Matcher m = Reading.WORD.matcher(page).region(e.getKey(), page.length());
                if (m.lookingAt()) out.add(owner(m.group()));
            }
            if (lang != Lang.DE) continue;
            Matcher m = Reading.WORD.matcher(page);
            String before = "", capital = null;
            while (m.find()) {
                String w = m.group();
                if (capital != null && ONE_PERSON.matcher(w).matches()) seen.get(capital)[2]++;
                if (capital != null && SAID.matcher(w).matches()) seen.get(capital)[4]++;
                capital = null;
                if (Character.isUpperCase(w.charAt(0)) && w.length() > 2 && !THING.matcher(w).matches()) {
                    capital = owner(w);
                    int[] n = seen.computeIfAbsent(capital, x -> new int[5]);
                    n[0]++;
                    if (ARTICLE.matcher(before).matches()) n[1]++;
                    if (before.matches("in|nach|aus")) n[3]++;
                    if (FRIEND.matcher(before).matches()) n[4]++;
                }
                before = w;
            }
        }
        for (Map.Entry<String, int[]> e : seen.entrySet()) {
            int[] n = e.getValue();
            String w = Compounds.capital(e.getKey());
            boolean often = n[0] >= 3 && n[1] * 5 <= n[0] && n[2] > 0, person = often || n[4] > 0 && n[1] == 0, place = n[3] > 0 && n[1] == 0;
            if (!person && !place || lists.isWord(lang, w)) continue;
            WordInText.Found f = words.kept(w, lang);
            if (f.entry == null && (often || f.part == null && (lists.nouns == null || lists.nouns.exact(w) == null))) out.add(e.getKey());
        }
        return out;
    }

    private static final Pattern ARTICLE = Pattern.compile("(?i)(d(er|ie|as|en|em|es)|(k|m|d|s)?ein(e[mnrs]?)?|(ihr|unser|euer|eur|dies|jed|jen|welch|viel|all)(e[mnrs]?)?|im|am|zum|zur|beim|vom|ins|ans|\\p{L}+(e|en|er|es|em))");
    private static final Pattern ONE_PERSON = Pattern.compile("ist|war|hat|hatte|wird|wurde|kann|konnte|will|wollte|muss|musste|ging|kam|sah|stand|lag|saß|gab|nahm|ließ|sprach|blieb|rief|lief|fand|schrieb"
            + "|sagt|geht|kommt|steht|sieht|macht|fragt|nickt|lacht|sagte|fragte|nickte|lachte|lächelte|machte|dachte|wusste|schüttelte|antwortete|meinte|erzählte|hörte|legte|setzte|stellte|blickte|schaute");
    private static final Pattern SAID = Pattern.compile("(?:sag|frag|nick|lach|lächel|antworte|erzähl|mein|schüttel|wohn|arbeite|lern|freu)(?:t|te)|geht|ging|kommt|kam|sah|saß|rief|lief|schrieb|sprach|dachte|wusste|heißt|hieß|möchte|wollte");
    private static final Pattern FRIEND = Pattern.compile("(?:Freund|Kollege|Kollegin|Nachbar|Bruder|Schwester|Mutter|Vater|Sohn|Tochter|Cousine?|Onkel|Tante|Opa|Oma|Frau|Mann|Chef|Lehrer|Mitbewohner)(?:in|n)?|heiße|heißt|namens");
    private static final Pattern THING = Pattern.compile(".*(ung|heit|keit|schaft|ion|tät|ismus|ment|[A-ZÄÖÜ])s?");
}
