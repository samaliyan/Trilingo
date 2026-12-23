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
 * given level, in their dictionary form (ging → gehen, Häuser → Haus, went → go; {@link WordInText}), harder words
 * first. Words of the learner's level or below, names, numbers and saved words are left out. Pure Java.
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
    /** What each word is in its sentence. */
    private final WordInText in;
    private final Resolver lists;

    /** @param dict the built-in dictionary: its headwords are dictionary forms ("leider" stays, "schönen" becomes "schön") */
    TextWords(Lang lang, Levels levels, Words words, Nouns nouns, Dict dict) {
        this.lang = lang;
        this.levels = levels;
        this.words = words;
        boolean german = lang == Lang.DE;
        lists = german ? new Resolver(null, words, nouns, null, dict) : new Resolver(words, null, null, dict, null);
        in = new WordInText(lists, german ? levels : null);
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
     * @param text    as {@link Reading#tidy} makes it (each word's place is one in that)
     * @param myLevel the learner's level ("A2"): words of this level and below are left out
     * @param saved   true for words already in the notebook
     */
    List<Item> find(String text, String myLevel, Predicate<String> saved) {
        int my = Math.max(0, Arrays.asList(Grammar.LEVELS).indexOf(myLevel));
        Map<String, Item> found = new LinkedHashMap<>();
        // "Bundes|regierung" with a soft hyphen, "Tür" with its dots as a sign of their own: one word
        text = Reading.tidy(text);
        // "am 3. Mai", "im 2. Stock": that dot ends no sentence (a space instead, so every word keeps its place)
        String t = ORDINAL.matcher(text).replaceAll(" ");
        for (Map.Entry<Integer, WordInText.Found> f : in.all(t, lang, 0).entrySet()) {
            int at = f.getKey();
            String written = f.getValue().written;
            if (t.startsWith(written + ".", at) && Reading.isShort(written, lang)) continue;
            String base = base(f.getValue(), WordInText.opens(t, at));
            if (base == null) continue;
            String plain = base.startsWith("sich ") ? base.substring(5) : base;
            String key = SameLetters.key(lang, base);                                // essen and Essen are two
            Item have = found.get(key);
            if (have != null) {
                have.count++;
                continue;
            }
            String level = levels == null ? null : levels.get(plain.toLowerCase(Locale.ROOT));
            int rank = words == null ? -1 : words.rank(plain);
            int li = level == null ? -1 : Arrays.asList(Grammar.LEVELS).indexOf(level);
            if (li >= 0 && li <= my || li < 0 && f.getValue().proper()) continue;    // known at this level; Bayern
            if (li < 0 && (rank < 0 || rank < KNOWN_RANK[Math.min(my, KNOWN_RANK.length - 1)])) continue;
            if (saved != null && (saved.test(base) || saved.test(plain))) continue;
            Item item = new Item(base, level, rank < 0 ? Integer.MAX_VALUE : rank);
            item.at = at;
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

    private static final Pattern ORDINAL = Pattern.compile("(?<=\\d)\\.(?=\\s+(Januar|Februar|März|April|Mai|Juni|Juli|August|"
            + "September|Oktober|November|Dezember|Stock|Etage|Klasse)\\b)");

    /** Dictionary form of a word of the text, or null to leave it out (name, abbreviation, unknown). */
    String base(String token, boolean sentenceStart) {
        return base(in.find(token, lang, sentenceStart ? token : ", " + token, sentenceStart ? 0 : 2, 0), sentenceStart);
    }

    private String base(WordInText.Found f, boolean sentenceStart) {
        String t = f.written, w = f.word;
        if (f.name || t.length() < 2 || t.contains("'") || t.contains("’") || t.equals(t.toUpperCase(Locale.ROOT))) return null;       // EU, USA
        boolean upper = Character.isUpperCase(t.charAt(0));
        // English: a capital in the middle of a sentence is a name
        if (lang == Lang.EN && upper && !sentenceStart) return null;
        if (Names.is(t) || Names.person(t) || t.matches("Ihr(e[mnrs]?)?|Mrs?|Ms")) return null;
        if (f.entry != null) return w;
        // overheard, holders: a form of a word that only the word list has
        if (w.equalsIgnoreCase(t) && (lang == Lang.EN || !has(w))) for (String b : lists.forms(t, lang))
            if (!b.equals(w) && has(b) && Character.isUpperCase(b.charAt(0)) == upper) return b;
        // Jack, Gen.: at the beginning of a sentence too the capital is a name's where no word in small letters is known
        if (lang == Lang.EN && upper) return has(t.toLowerCase(Locale.ROOT)) && !named(t) ? w.toLowerCase(Locale.ROOT) : null;
        if (has(w)) return upper || Character.isLowerCase(w.charAt(0)) ? w : null;
        // a compound of known parts (Marketingassistentin): a real word, even though no list has it
        Compounds.Split cs = lang == Lang.DE && upper && lists.compounds != null ? lists.compounds.split(w, true) : null;
        return cs != null && !cs.corrected ? cs.word : null;
    }

    /** Whether the word list writes the word with a capital (Josh). */
    private boolean named(String t) {
        return words != null && words.known(t) && Character.isUpperCase(words.canonical(t).charAt(0));
    }

    /** In the level list, or a known word of the language. */
    private boolean has(String w) {
        return (levels != null && levels.get(w) != null) || (words != null && words.known(w));
    }
}
