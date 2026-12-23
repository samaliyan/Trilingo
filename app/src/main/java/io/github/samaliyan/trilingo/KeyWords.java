package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The key words of a story (or the word of a class row) for the sheet of a tapped word: their meanings were written
 * for exactly this text ("zwei Bund Petersilie": bunches, no federation) and come before the dictionary's. Pure Java.
 */
final class KeyWords {
    /** Words of a key word that stand for others ("jemanden", "someone"): not looked for in the text. */
    private static final String OPEN = "someone|something|somebody|jemanden|jemandem|etwas|sich|oneself";
    private static final String SMALL = "auf|an|um|für|von|mit|for|to|of|at|with";

    private final Map<String, Stories.Keyword> words = new LinkedHashMap<>();

    KeyWords(List<Stories.Keyword> list) {
        for (Stories.Keyword k : list) {
            String key = Stories.glossaryKey(k.word);
            words.putIfAbsent(key, k);
            // "verzichten auf", "to apply for", "sich etwas eingestehen": also by the main word alone
            String[] w = key.split(" ");
            if (w.length == 2 && (w[1].matches(SMALL) || w[0].matches(OPEN))) words.putIfAbsent(w[w[0].matches(OPEN) ? 1 : 0], k);
            // "die Wohngemeinschaft (WG)"
            Matcher m = Pattern.compile("\\(([A-ZÄÖÜ]{2,})\\)").matcher(k.word);
            if (m.find()) words.putIfAbsent(Stories.glossaryKey(m.group(1)), k);
        }
    }

    /** A key word under other spellings too (a class word with its forms). */
    void add(String spelling, Stories.Keyword k) {
        words.putIfAbsent(Stories.glossaryKey(spelling), k);
    }

    /** The meaning as saved words have it: the first other language, then the second (German: English, Persian). */
    static String meaning(Stories.Keyword k, Lang lang) {
        if (k.other.isEmpty()) return k.fa;
        return lang == Lang.EN ? k.fa + "\n" + k.other : k.other + "\n" + k.fa;
    }

    /** The key word as a title: "Anmeldung", "wake up" (no article, no "to", no "(Pl.)"), "das schlechte Gewissen". */
    static String title(Stories.Keyword k) {
        String w = k.word.replaceAll("\\s*\\([^)]*\\)", "").trim(), bare = w.replaceFirst("^(der|die|das|the|a|an|to)\\s+", "");
        return w.matches("(der|die|das) .*") && bare.contains(" ") ? w : bare;
    }

    /** What the sheet of a tapped word says. */
    static final class Said {
        /** The title, and the word Save keeps. */
        final String word;
        /** The key word's meaning, else the dictionary's; "" when neither has one. */
        final String meaning;
        /** The dictionary's entry when it is about the word shown, or null. */
        final Lookup entry;
        /** A part of the word with an entry (das Amt of Gesundheitsamt, die Angst of "Angst haben"), or null. */
        final Lookup part;
        /** What the dictionary says besides the key word's meaning, a line for each language, or "". */
        final String also;
        /** The word it says that of when it is another one: brechen for the key word "gebrochen"; else "". */
        final String other;

        private Said(String word, String meaning, Lookup entry, Lookup part, String other, String also) {
            this.word = word;
            this.meaning = meaning;
            this.entry = entry;
            this.part = part;
            this.other = other;
            this.also = also;
        }

        /** The dictionary's other meanings in the languages shown, in one line; "" for none. */
        String also(Lang lang, java.util.Set<Lang> langs) {
            StringBuilder b = new StringBuilder();
            for (String line : also.split("\n")) {
                Lang of = Text.hasPersian(line) ? Lang.FA : lang == Lang.DE ? Lang.EN : Lang.DE;
                if (!line.isEmpty() && langs.contains(of)) b.append(b.length() == 0 ? "" : " · ").append(line);
            }
            return b.length() == 0 || other.isEmpty() ? b.toString() : other + " – " + b;
        }
    }

    /**
     * What the sheet of a tapped word says: the key word it is meant as, first, with the dictionary's entry under it;
     * else the word meant there.
     *
     * @param keys  the text's key words, or null
     * @param given the word's meaning when the screen has its own (the class plan's "das Leben"), or null
     */
    static Said said(KeyWords keys, String text, int at, String word, WordInText.Found f, String given, Resolver lists, Lang lang) {
        Stories.Keyword k = keys == null ? null : keys.meant(text, at, word, f, lists, lang);
        if (k == null && given == null) return new Said(f.word, f.meaning(), f.entry, f.part, "", "");
        String title = k == null ? f.word : title(k), meaning = given != null ? given : meaning(k, lang);
        boolean same = title.equalsIgnoreCase(f.word);
        if (title.contains(" ") && !same) return new Said(title, meaning, null, f.entry, "", "");
        // "gebrochen" (broken) under its own title, the dictionary's brechen named
        return new Said(title, meaning, same ? f.entry : null, null, same ? "" : f.word, besides(meaning, f.entry));
    }

    /**
     * The key word a tapped word is, or is a part of ("Angst" of "Angst haben", where the sentence has both words
     * close together); null when none is meant.
     *
     * @param text  the text the word was tapped in, or null
     * @param at    its place there
     * @param found the word meant there
     */
    Stories.Keyword meant(String text, int at, String word, WordInText.Found found, Resolver lists, Lang lang) {
        if (words.isEmpty() || found.name) return null;
        if (text != null && at >= 0) for (Map.Entry<String, Stories.Keyword> e : words.entrySet())
            if (e.getKey().contains(" ") && together(text, at, word, e.getKey().split("'? "), verb(e.getValue(), lang), lists, lang)) return e.getValue();
        Stories.Keyword k = words.get(Stories.glossaryKey(found.word));
        if (k != null && !otherKind(k, found)) return k;
        // a key word that is a form of another word: a viewing, burnt, gebrochen
        Stories.Keyword form = words.get(Stories.glossaryKey(word));
        if (form != null && form != k) return form;
        // a form of a word no list has (die Gehaltsnachweise, allergens)
        if (found.entry == null || found.word.contains(" ")) for (Map.Entry<String, Stories.Keyword> e : words.entrySet())
            if (!e.getKey().contains(" ") && (same(word, e.getKey(), lists, lang) || found.entry == null && ending(word, e.getKey(), lang)))
                return e.getValue();
        return null;
    }

    private static boolean ending(String word, String key, Lang lang) {
        String w = Stories.glossaryKey(word);
        return key.length() > 4 && w.startsWith(key) && w.substring(key.length()).matches(lang == Lang.DE ? "e|en|er|ern|n|s|es|innen|nen" : "s|es|ed|d|ing");
    }

    /** Whether a key word of several words is a verb with its words, which may stand apart (signed me off work). */
    private static boolean verb(Stories.Keyword k, Lang lang) {
        String last = k.word.substring(k.word.lastIndexOf(' ') + 1);
        return lang == Lang.DE ? GermanVerbs.isInfinitive(last) && Character.isLowerCase(last.charAt(0))
                : k.word.startsWith("to ") || k.word.matches(".*\\b(someone|something)\\b.*|\\S+ (in|out|up|down|off|on|over|away|back)");
    }

    /** "die Reise" is not the "reise" of "ich reise", "to turn" not Neda's turn, her turn (die Reihe) not "turned". */
    private static boolean otherKind(Stories.Keyword k, WordInText.Found f) {
        if (f.entry == null) return false;
        if (k.other.matches("(der|die|das) .*")) return !hasNoun(f.entry);
        if (k.word.matches("(der|die|das) .*")) return Character.isLowerCase(f.word.charAt(0)) && !f.word.contains(" ") && Character.isLowerCase(f.written.charAt(0));
        if (!k.word.startsWith("to ")) return false;
        for (Lookup.Result r : f.entry.results) for (Lookup.Sense s : r.senses) if (s.pos.equals("verb") || s.pos.equals("phrase")) return false;
        return true;
    }

    /** False for an entry shown as a verb or adjective only. */
    private static boolean hasNoun(Lookup l) {
        boolean other = false;
        for (Lookup.Result r : l.results) for (Lookup.Sense s : r.senses) {
            if (s.pos.equals("noun")) return true;
            other |= s.pos.equals("verb") || s.pos.equals("adjective") || s.pos.equals("adverb");
        }
        return !other;
    }

    /** Whether all these words stand close together around the place, the tapped one among them. */
    private static boolean together(String text, int at, String word, String[] key, boolean verb, Resolver lists, Lang lang) {
        List<String> all = new ArrayList<>();
        int here = -1;
        Matcher m = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*|[.!?]").matcher(text);
        while (m.find()) {
            if (at >= m.start() && at < m.end()) here = all.size();
            all.add(m.group());
        }
        if (here < 0) return false;
        int own = -1, first = here, last = here, n = 0;
        for (int i = 0; i < key.length; i++) {
            if (key[i].matches(OPEN)) continue;
            n++;
            if (own < 0 && same(word, key[i], lists, lang)) own = i;
        }
        if (own < 0) return false;
        for (int i = 0; i < key.length; i++) {
            if (i == own || key[i].matches(OPEN)) continue;
            int found = -1;
            for (int d = 1; d <= 6 && found < 0; d++)
                for (int j : new int[]{here + d, here - d})
                    // English keeps the order: the "in" before "a drawer and plugged it in" is not that of "plug in"
                    if (found < 0 && j >= 0 && j < all.size() && (lang == Lang.DE || j > here == i > own) && !ends(all, here, j)
                            && same(all.get(j), key[i], lists, lang)) found = j;
            if (found < 0) return false;
            first = Math.min(first, found);
            last = Math.max(last, found);
        }
        // the words of a thing's name (food bank, sore throat) stand side by side
        return n > 1 && (verb || last - first < n);
    }

    private static boolean ends(List<String> all, int a, int b) {
        for (int i = Math.min(a, b); i < Math.max(a, b); i++) if (all.get(i).matches("[.!?]")) return true;
        return false;
    }

    /** Whether a word of the text is the key word or a form of it. */
    private static boolean same(String word, String key, Resolver lists, Lang lang) {
        if (Stories.glossaryKey(word).equals(key)) return true;
        for (String b : lists.forms(word, lang)) if (Stories.glossaryKey(b).equals(key)) return true;
        return false;
    }

    /**
     * What the dictionary says besides the key word's meaning, a line for each language ("federation, alliance"); ""
     * when nothing new.
     */
    static String besides(String meaning, Lookup entry) {
        if (entry == null) return "";
        java.util.Set<String> have = new java.util.HashSet<>();
        for (String t : meaning.replaceAll("\\([^)]*\\)", "").split("[,،;؛\\n/]")) have.add(plain(t));
        StringBuilder out = new StringBuilder();
        for (String line : Notebook.summary(entry).split("\n")) {
            StringBuilder b = new StringBuilder();
            for (String t : line.split("[,،]\\s*")) if (!t.trim().isEmpty() && !have.contains(plain(t)))
                b.append(b.length() == 0 ? "" : Text.hasPersian(line) ? "، " : ", ").append(t.trim());
            if (b.length() > 0) out.append(out.length() == 0 ? "" : "\n").append(b);
        }
        return out.toString();
    }

    /** A meaning without what makes no other word of it: note, article, half-space, spelling of -ise. */
    private static String plain(String term) {
        return term.replaceAll("\\([^)]*\\)|[؟?!]|[\\s\u200c]+(?=[\u0600-\u06ff])", "").replace('’', '\'').replaceAll("is(e|ation)\\b", "iz$1").trim()
                .toLowerCase(java.util.Locale.ROOT).replaceFirst("^(der|die|das|to|the|a|an) ", "");
    }
}
