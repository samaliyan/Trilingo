package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Words from a text": the words of an English or German text that are probably new for a learner of a
 * given level, in their dictionary form (ging → gehen, Häuser → Haus, went → go), harder words first.
 * Words of the learner's level or below, names, numbers and saved words are left out. Pure Java.
 */
final class TextWords {
    static final class Item {
        final String word;
        /** "B2", or null when the word lists do not give a level (a rare word). */
        final String level;
        final int rank;
        int count = 1;
        /** Where the word is first found in the text (its sentence is kept with it when saved), -1 when unknown. */
        int at = -1;

        Item(String word, String level, int rank) {
            this.word = word;
            this.level = level;
            this.rank = rank;
        }
    }

    private static final Pattern TOKEN = Pattern.compile("[A-Za-zÄÖÜäöüß]+(?:[-'’][A-Za-zÄÖÜäöüß]+)*|[.!?:;,\\n]");
    /** For a learner of each level: a word this common (rank in the frequency list) is probably known. */
    private static final int[] KNOWN_RANK = {800, 2000, 4000, 7000, 11000, 16000};

    private final Lang lang;
    private final Levels levels;
    private final Words words;
    private final Nouns nouns;
    /** The built-in dictionary: its headwords are dictionary forms ("leider" stays, "schönen" becomes "schön"). */
    private final Dict dict;
    /** Made once, when the first capitalised unknown word needs it (not once per such word). */
    private Compounds compounds;
    /** A long text repeats its words: each spelling (and place) is looked up once. */
    private final Map<String, String> bases = new HashMap<>();
    private static final String NONE = "\u0000";

    TextWords(Lang lang, Levels levels, Words words, Nouns nouns, Dict dict) {
        this.lang = lang;
        this.levels = levels;
        this.words = words;
        this.nouns = nouns;
        this.dict = dict;
    }

    /** English or German: the language more of the text's words belong to only; null for Persian or no words. */
    static Lang detect(String text, Words en, Words de) {
        if (text == null || en == null || de == null) return null;
        int e = 0, d = 0, persian = 0, latin = 0;
        for (char c : text.toCharArray()) {
            if (c >= 0x0600 && c <= 0x06FF) persian++;
            else if (Character.isLetter(c)) latin++;
            if (c == 'ä' || c == 'ö' || c == 'ü' || c == 'ß' || c == 'Ä' || c == 'Ö' || c == 'Ü') d += 2;
        }
        if (persian > latin) return null;
        Matcher m = TOKEN.matcher(text);
        while (m.find()) {
            String t = m.group();
            if (t.length() < 2) continue;
            boolean inE = en.known(t), inD = de.known(t);
            if (inE && !inD) e++;
            else if (inD && !inE) d++;
        }
        if (e == 0 && d == 0) return null;
        return d > e ? Lang.DE : Lang.EN;
    }

    /**
     * The probably new words, most useful first (by level, then common before rare).
     * @param myLevel the learner's level ("A2"): words of this level and below are left out
     * @param saved   true for words already in the notebook
     */
    List<Item> find(String text, String myLevel, Predicate<String> saved) {
        int my = Math.max(0, Arrays.asList(Grammar.LEVELS).indexOf(myLevel));
        Map<String, Item> found = new LinkedHashMap<>();
        // "am 3. Mai", "im 2. Stock": that dot ends no sentence (a space instead, so every word keeps its place)
        Matcher m = TOKEN.matcher(text == null ? "" : ORDINAL.matcher(text).replaceAll(" "));
        List<String> tokens = new ArrayList<>();
        List<Integer> places = new ArrayList<>();
        while (m.find()) {
            tokens.add(m.group());
            places.add(m.start());
        }
        java.util.Set<Integer> prefixes = new java.util.HashSet<>();           // the "ab" of "lehnt … ab": no word of its own
        boolean sentenceStart = true;
        for (int i = 0; i < tokens.size(); i++) {
            String t = tokens.get(i);
            if (t.equals(",") || prefixes.contains(i)) continue;
            if (t.length() == 1 && ".!?:;\n".contains(t)) {
                sentenceStart = true;
                continue;
            }
            boolean first = sentenceStart;
            sentenceStart = false;
            String base = null;
            if (lang == Lang.DE && (first || Character.isLowerCase(t.charAt(0)))) {
                int end = clauseEnd(tokens, i);
                // one prefix belongs to one verb: "sahen gleich aus" is aussehen, not ausgleichen too
                base = end > i && !prefixes.contains(end) && !OWN.contains(t.toLowerCase(Locale.ROOT)) ? separated(t, tokens.get(end)) : null;
                if (base != null) prefixes.add(end);
            }
            if (base == null) base = cachedBase(t, first);
            if (base == null) continue;
            String key = SameLetters.key(lang, base);                                // essen and Essen are two
            Item have = found.get(key);
            if (have != null) {
                have.count++;
                continue;
            }
            String level = levels == null ? null : levels.get(base.toLowerCase(Locale.ROOT));
            int rank = words == null ? -1 : words.rank(base);
            int li = level == null ? -1 : Arrays.asList(Grammar.LEVELS).indexOf(level);
            if (li >= 0 && li <= my) continue;                                       // known at this level
            if (li < 0 && (rank < 0 || rank < KNOWN_RANK[Math.min(my, KNOWN_RANK.length - 1)])) continue;
            if (saved != null && saved.test(base)) continue;
            Item item = new Item(base, level, rank < 0 ? Integer.MAX_VALUE : rank);
            item.at = places.get(i);
            found.put(key, item);
        }
        List<Item> out = new ArrayList<>(found.values());
        out.sort((a, b) -> {
            int la = a.level == null ? 9 : Arrays.asList(Grammar.LEVELS).indexOf(a.level);
            int lb = b.level == null ? 9 : Arrays.asList(Grammar.LEVELS).indexOf(b.level);
            if (la != lb) return Integer.compare(la, lb);
            return Integer.compare(a.rank, b.rank);
        });
        return out;
    }

    /** Prefixes that stand alone at the end of a clause (Der Kurs fällt heute aus). */
    static final java.util.Set<String> PREFIXES = new java.util.HashSet<>(Arrays.asList("ab", "an", "auf", "aus", "bei",
            "ein", "fest", "fern", "fort", "her", "herein", "heraus", "herunter", "hin", "hinein", "hinaus", "hinunter", "los", "mit",
            "nach", "nieder", "statt", "teil", "um", "unter", "vor", "vorbei", "weg", "weiter", "wieder", "zu", "zurück", "zusammen"));
    private static final java.util.Set<String> CLAUSE_ENDS = new java.util.HashSet<>(Arrays.asList("und", "oder", "aber", "denn", "sondern"));

    private static final Pattern ORDINAL = Pattern.compile("(?<=\\d)\\.(?=\\s+(Januar|Februar|März|April|Mai|Juni|Juli|August|"
            + "September|Oktober|November|Dezember|Stock|Etage|Klasse)\\b)");

    /**
     * The last word of the clause the word {@code i} is in (before a punctuation mark or und, oder, aber). The end of
     * a line is no end of a clause (a scanned text has one in the middle of its sentences), an empty line is.
     */
    private static int clauseEnd(List<String> tokens, int i) {
        int k = i;
        for (int j = i + 1; j < tokens.size(); j++) {
            String t = tokens.get(j);
            if (t.equals("\n") && j + 1 < tokens.size() && !tokens.get(j + 1).equals("\n")) continue;
            if (!Character.isLetter(t.charAt(0)) || CLAUSE_ENDS.contains(t)) break;
            k = j;
        }
        return k;
    }

    /** "lehnt" with "ab" at the end of its clause → "ablehnen", when that is a known verb; else null. */
    private String separated(String token, String last) {
        if (!PREFIXES.contains(last)) return null;
        String low = token.toLowerCase(Locale.ROOT), v = GermanVerbs.lemma(low);
        if (v == null || v.startsWith("sich ") || low.startsWith("ge") && !v.startsWith("ge")) return null;
        // a finite form of the verb, not a word that only looks like one
        Conjugation c = GermanVerbs.conjugate(v);
        boolean finite = false;
        if (c != null) for (String tense : new String[]{"Present", "Simple past"})
            for (String f : c.tense(tense).forms) if (f.equals(low)) finite = true;
        // the imperative: Ruf mich an!
        if (!finite && c != null && (low + "en").equals(v)) finite = true;
        String whole = last + v;
        return finite && (headword(whole) || leveled(whole) || words != null && words.known(whole)) ? whole : null;
    }

    /** Small words of their own that are also spelled like a verb form: bitte is not bitten, gleich not gleichen. */
    private static final java.util.Set<String> OWN = new java.util.HashSet<>(Arrays.asList("bitte", "gleich", "heiß", "weise", "schlicht"));

    /**
     * {@link #base} once per spelling: the start of a sentence matters only for a word with a capital, so
     * "Haus" mid-sentence and at the start are kept apart, small words are not.
     */
    private String cachedBase(String token, boolean sentenceStart) {
        boolean start = sentenceStart && Character.isUpperCase(token.charAt(0));
        String key = (start ? "^" : "") + token;
        String b = bases.get(key);
        if (b == null) {
            b = base(token, start);
            bases.put(key, b == null ? NONE : b);
            return b;
        }
        return NONE.equals(b) ? null : b;
    }

    /** Dictionary form of a word of the text, or null to leave it out (name, abbreviation, unknown). */
    String base(String token, boolean sentenceStart) {
        String t = token.replace('’', '\'');
        if (t.length() < 2 || t.contains("'")) return null;
        boolean upper = Character.isUpperCase(t.charAt(0));
        if (t.length() > 1 && t.equals(t.toUpperCase(Locale.ROOT))) return null;         // EU, USA
        String low = t.toLowerCase(Locale.ROOT);
        if (lang == Lang.DE) return german(t, low, upper, sentenceStart);
        // English: a capital in the middle of a sentence is a name
        if (upper && !sentenceStart && !"I".equals(t)) return null;
        if (headword(low)) return low;
        String lemma = EnglishVerbs.lemma(low);
        for (String c : new String[]{lemma, lemma == null ? null : lemma + "e",
                low.endsWith("ies") ? low.substring(0, low.length() - 3) + "y" : null,
                low.endsWith("es") ? low.substring(0, low.length() - 2) : null,
                low.endsWith("s") ? low.substring(0, low.length() - 1) : null}) {
            if (c != null && !c.equals(low) && c.length() >= 2 && (headword(c) || leveled(c))) return c;
        }
        return has(low) ? low : null;
    }

    /** A dictionary form: a headword of the built-in dictionary. */
    private boolean headword(String w) {
        return dict != null && dict.find(w) != null && dict.find(w).word.equalsIgnoreCase(w);
    }

    private boolean leveled(String w) {
        return levels != null && levels.get(w) != null;
    }

    private String german(String t, String low, boolean upper, boolean sentenceStart) {
        // a noun (capital letter): its singular ("Häuser" → "Haus"); at the start of a sentence only when
        // the word is not also a common small word ("Gestern", "Das")
        boolean smallWord = words != null && words.known(low) && Character.isLowerCase(words.canonical(low).charAt(0));
        if (upper && !(sentenceStart && smallWord) && nouns != null) {
            Nouns.Info n = nouns.lookup(t);
            if (n == null && t.length() > 4 && (t.endsWith("n") || t.endsWith("s"))) n = nouns.lookup(t.substring(0, t.length() - 1));
            if (n == null && t.length() > 5 && t.endsWith("es")) n = nouns.lookup(t.substring(0, t.length() - 2));
            // a compound guessed from its last part ("Kowalski" → …Ski) must be a known word itself
            if (n != null && (headword(n.noun) || leveled(n.noun) || (words != null && words.known(n.noun)))) return n.noun;
            // a compound of known parts (Marketingassistentin): a real word, even though no list has it
            if (compounds == null && words != null) compounds = new Compounds(words, nouns, dict);
            Compounds.Split cs = compounds == null ? null : compounds.split(t, true);
            if (cs != null && !cs.corrected) return cs.word;
            if (!sentenceStart) return null;                                         // a name
        }
        if (OWN.contains(low)) return low;
        if (GermanVerbs.isKnownForm(low)) {                                        // ging → gehen
            String v = GermanVerbs.lemma(low);
            if (v != null && has(v)) return v;
        }
        if (headword(low)) return low;                                             // leider, gestern
        String v = GermanVerbs.lemma(low);                                         // spielte → spielen
        if (v != null && !v.equals(low) && (headword(v) || leveled(v) || (words != null && words.known(v)))) return v;
        for (String end : new String[]{"en", "em", "er", "es", "e"}) {          // adjective endings: schönen → schön
            String stem = low.length() - end.length() >= 3 && low.endsWith(end) ? low.substring(0, low.length() - end.length()) : null;
            if (stem != null && (headword(stem) || (dict == null && leveled(stem)))) return stem;
        }
        return has(low) ? low : null;
    }

    /** In the level list, or a known word of the language. */
    private boolean has(String w) {
        return (levels != null && levels.get(w) != null) || (words != null && words.known(w));
    }
}
