package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The built-in dictionary of common English and German words with their translations (from Wiktionary,
 * see tools/build_dict.py). Gives an answer at once and without internet. Persian words are found
 * through the Persian translations of both dictionaries. Pure Java.
 */
final class Dict {
    static final String SERVICE = "Offline dictionary";
    private static final int MAX_POS = 3, MAX_TERMS = 4;

    static final class Entry {
        final String word;
        final int rank;
        final Map<Lang, List<Lookup.Sense>> targets = new EnumMap<>(Lang.class);

        Entry(String word, int rank) {
            this.word = word;
            this.rank = rank;
        }
    }

    final Lang lang;
    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, List<Entry>> byKey = new HashMap<>();

    Dict(Lang lang, List<String> lines) {
        this.lang = lang;
        for (String line : lines) {
            Entry e = parse(line, entries.size());
            if (e == null) continue;
            entries.add(e);
            byKey.computeIfAbsent(e.word.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(e);
        }
    }

    static Dict read(Lang lang, InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) if (!l.isEmpty()) lines.add(l);
        }
        return new Dict(lang, lines);
    }

    /** "house\tde=noun:Haus,Gebäude;verb:unterbringen\tfa=noun:خانه" → entry; null when damaged. */
    static Entry parse(String line, int rank) {
        String[] cols = line.split("\t");
        if (cols.length < 3 || cols[0].trim().isEmpty()) return null;
        Entry e = new Entry(cols[0].trim(), rank);
        for (int i = 1; i < cols.length; i++) {
            int eq = cols[i].indexOf('=');
            Lang l = eq > 0 ? Lang.of(cols[i].substring(0, eq)) : null;
            if (l == null) continue;
            List<Lookup.Sense> senses = new ArrayList<>();
            for (String part : cols[i].substring(eq + 1).split(";")) {
                int c = part.indexOf(':');
                if (c <= 0) continue;
                List<String> terms = new ArrayList<>();
                for (String t : part.substring(c + 1).split(",")) if (!t.trim().isEmpty()) terms.add(t.trim());
                if (!terms.isEmpty()) senses.add(new Lookup.Sense(part.substring(0, c), terms));
            }
            if (!senses.isEmpty()) e.targets.put(l, senses);
        }
        return e.targets.size() == 2 ? e : null;
    }

    int size() {
        return entries.size();
    }

    /** The entry for a word: the same spelling first ("Essen" the noun, "essen" the verb), else any case. */
    /** Words whose first Persian meaning is {@code fa} (پوشیدن → anziehen), most common first; at most {@code max}. */
    List<String> byPersian(String fa, int max) {
        List<String> out = new ArrayList<>();
        String k = Text.clean(fa);
        for (Entry e : entries) {
            List<Lookup.Sense> s = e.targets.get(Lang.FA);
            if (s == null || s.isEmpty() || s.get(0).terms.isEmpty()) continue;
            if (Text.clean(s.get(0).terms.get(0)).equals(k) && !out.contains(e.word)) out.add(e.word);
            if (out.size() >= max) break;
        }
        return out;
    }

    /**
     * Words with {@code term} among their meanings in {@code target} of the word kind {@code pos} (German schnell,
     * adverb → quickly, fast), most common first; at most {@code max}.
     */
    List<String> withMeaning(Lang target, String term, String pos, int max) {
        List<String> out = new ArrayList<>();
        for (Entry e : entries) {
            List<Lookup.Sense> ss = e.targets.get(target);
            if (ss == null) continue;
            for (Lookup.Sense s : ss)
                if (s.pos.equals(pos) && s.terms.contains(term) && !out.contains(e.word)) out.add(e.word);
            if (out.size() >= max) break;
        }
        return out;
    }

    Entry find(String word) {
        String w = clean(word);
        if (lang == Lang.EN && w.toLowerCase(Locale.ROOT).startsWith("to ")) w = w.substring(3);
        List<Entry> es = byKey.get(w.toLowerCase(Locale.ROOT));
        if (es == null || es.isEmpty()) return null;
        for (Entry e : es) {
            if (!e.word.equals(w)) continue;
            // written with a capital at the start of a sentence: Unter is unter (not the card), Sun is the sun
            Entry low = Character.isUpperCase(w.charAt(0)) ? lowerCase(es) : null;
            return low != null && sentenceStart(e, low) ? low : e;
        }
        // typed in lower case: a lower-case entry (verb, adjective) before a noun
        if (!w.isEmpty() && Character.isLowerCase(w.charAt(0)))
            for (Entry e : es) if (Character.isLowerCase(e.word.charAt(0))) return e;
        return es.get(0);
    }

    /**
     * The entry of exactly the typed word (in any case), or null. German typed in small letters is not the noun
     * written with a capital when it is a small word of its own: habe (a form of haben) is not die Habe, gute not
     * die Güte, selbst not das Selbst, so the noun's word kinds are not the word's. A capitalized entry of another
     * kind (Oder: "or") is the word's.
     */
    Entry own(String query, Words deWords) {
        String q = clean(query);
        Entry e = q.isEmpty() ? null : find(q);
        if (e == null || !e.word.equalsIgnoreCase(q)) return null;
        if (lang == Lang.DE && !e.word.equals(q) && Character.isUpperCase(e.word.charAt(0)) && Character.isLowerCase(q.charAt(0))
                && firstKind(e).toLowerCase(Locale.ROOT).contains("noun")
                && (GermanVerbs.isKnownForm(q) || deWords != null && deWords.known(q) && Character.isLowerCase(deWords.canonical(q).charAt(0))))
            return null;
        // a verb's infinitive typed with its capital is the noun (das Aussehen, the look; das Essen, the food): not
        // the verb's entry (aussehen: به نظر رسیدن)
        if (lang == Lang.DE && !e.word.equals(q) && Character.isLowerCase(e.word.charAt(0)) && Character.isUpperCase(q.charAt(0))
                && firstKind(e).toLowerCase(Locale.ROOT).startsWith("verb") && q.endsWith("n"))
            return null;
        return e;
    }

    /** The entry spelled exactly so (case counts: "Morgen" the noun, "morgen" the adverb), or null. */
    Entry exact(String word) {
        String w = clean(word);
        List<Entry> es = byKey.get(w.toLowerCase(Locale.ROOT));
        if (es != null) for (Entry e : es) if (e.word.equals(w)) return e;
        return null;
    }

    /** A word as typed, its curly apostrophe as the dictionary writes it (don’t → don't). */
    private static String clean(String word) {
        return Text.clean(word).replace('\u2019', '\'');
    }

    private static Entry lowerCase(List<Entry> es) {
        for (Entry e : es) if (Character.isLowerCase(e.word.charAt(0))) return e;
        return null;
    }

    /** Word kinds of small words a sentence often starts with (unter, bitte, will). */
    private static final java.util.Set<String> FUNCTION = new java.util.HashSet<>(java.util.Arrays.asList(
            "preposition", "conjunction", "pronoun", "article", "determiner", "particle"));

    /** German nouns meant by their capital: Ehe is the marriage, not "before"; Kraft the strength, not "by virtue of". */
    private static final java.util.Set<String> NOUNS = new java.util.HashSet<>(java.util.Arrays.asList(
            "Dank", "Ehe", "Gen", "Kraft", "Ober", "Paar"));

    /**
     * Whether a capitalized entry is only a rarer noun or name of a word written with a capital because it starts
     * a sentence: German Unter (the card) of unter (a preposition); English Sun or Man, a name for the same thing
     * as sun or man. Real nouns (Essen, Morgen) and names of other things (China, May) keep their entry.
     */
    private boolean sentenceStart(Entry cap, Entry low) {
        String ck = firstKind(cap), lk = firstKind(low);
        if (!ck.equals("noun") && !ck.equals("proper noun")) return false;
        if (FUNCTION.contains(lk)) return !NOUNS.contains(cap.word);
        if (lang != Lang.EN || !ck.equals("proper noun")) return false;
        Lang other = Lang.DE;
        List<Lookup.Sense> a = cap.targets.get(other), b = low.targets.get(other);
        if (a == null || b == null) return false;
        for (Lookup.Sense x : a) for (String t : x.terms) if (has(b, t)) return true;
        return false;
    }

    /** The word kind of an entry's first meaning (in the first other language). */
    private String firstKind(Entry e) {
        List<Lookup.Sense> s = e.targets.get(lang == Lang.DE ? Lang.EN : Lang.DE);
        return s == null || s.isEmpty() ? "" : s.get(0).pos;
    }

    private static final java.util.Set<String> CONTENT = new java.util.HashSet<>(java.util.Arrays.asList(
            "noun", "verb", "adjective", "adverb"));

    /**
     * Whether a word of a level list suits the word of the day: a word of its own in this dictionary (not only a
     * form of another, as faced, liebst or geht are), a noun, verb, adjective or adverb (not ab, an or dieses),
     * and not a vulgar word.
     */
    boolean dailyWord(String word) {
        String w = Text.clean(word);
        if (w.isEmpty()) return false;
        Entry e = find(w);
        if (e == null || !e.word.equalsIgnoreCase(w) || offensive(e) || vulgar(e)) return false;
        return CONTENT.contains(firstKind(e));
    }

    /** Swear words: fine to look up, not to be offered unasked. */
    private static final java.util.Set<String> VULGAR = new java.util.HashSet<>(java.util.Arrays.asList(
            "asshole", "arsehole", "shit", "fuck", "fucking", "bitch", "dick", "cock", "pussy", "bastard", "wanker",
            "bollocks", "piss", "crap", "arschloch", "scheiße", "scheisse", "ficken", "wichser", "miststück"));

    /**
     * Whether an entry is a swear word: by its own word, or when every word of its first meaning in another
     * language is one (Arschloch: asshole, arsehole). Hahn (cock, rooster) has a meaning that is not.
     */
    private boolean vulgar(Entry e) {
        if (VULGAR.contains(e.word.toLowerCase(Locale.ROOT))) return true;
        for (List<Lookup.Sense> ss : e.targets.values()) {
            if (ss.isEmpty()) continue;
            boolean all = true;
            for (String t : ss.get(0).terms) all &= VULGAR.contains(t.toLowerCase(Locale.ROOT));
            if (all) return true;
        }
        return false;
    }

    boolean has(String word) {
        return find(word) != null;
    }

    /** Rank of the word (0 = most common), or -1. */
    int rank(String word) {
        Entry e = find(word);
        return e == null ? -1 : e.rank;
    }

    /** The word's lookup (as the translation service gives it), or null when the dictionary does not have it. */
    Lookup lookup(String query, long now) {
        Entry e = find(query);
        if (e == null) return null;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : lang.targets()) {
            List<Lookup.Sense> s = e.targets.get(t);
            if (s == null || s.isEmpty()) return null;
            rs.add(new Lookup.Result(t, s.get(0).terms.get(0), s));
        }
        return new Lookup(Text.clean(query), lang, rs, SERVICE, now);
    }

    /** "Haus, Gebäude · خانه" — a short summary for lists (the back of a flashcard). */
    String summary(String word) {
        Lookup l = lookup(word, 0);
        return l == null ? "" : Notebook.summary(l);
    }

    /**
     * The lookup from the dictionaries for typed text, or null. {@code source} null = automatic: Persian script
     * is Persian; a Latin word only one dictionary (or word list) has is taken from it. A word both have
     * ("Gift", "Rat") is left to the translation service unless {@code anyway} (then the more common one wins).
     */
    static Lookup choose(String query, Lang source, boolean anyway, long now, Dict en, Dict de, Words enWords, Words deWords) {
        Lookup l = pick(query, source, anyway, now, en, de, enWords, deWords);
        if (l != null && l.source == Lang.DE) l = withVerbForm(l, de, deWords);
        if (l != null && l.source == Lang.EN) l = withVerbForm(l, en, enWords);
        // German typed in lower case is a noun ("tisch" → Tisch) only when it is not a small word of its own:
        // "habe" is a form of haben, not the noun "die Habe"
        if (l != null && l.source == Lang.DE && deWords != null) {
            String q = Text.clean(query);
            Entry e = de.find(q);
            if (e != null && !e.word.equals(q) && Character.isUpperCase(e.word.charAt(0)) && Character.isLowerCase(q.charAt(0))
                    && (GermanVerbs.isKnownForm(q) || (deWords.known(q) && Character.isLowerCase(deWords.canonical(q).charAt(0)))))
                return null;
        }
        return l;
    }

    /**
     * A headword that is also a form of a common verb (weiß: white, and a form of wissen; saw: a saw, and the past
     * of see): the verb's meaning added to the entry's. It comes first when the verb is very common, or common
     * and the entry only a noun (saw, felt, won), else after it (weiß, lost, bitte); then the lookup names the
     * verb as its base form. The word lists decide how common.
     */
    static Lookup withVerbForm(Lookup l, Dict d, Words words) {
        String q = Text.clean(l.query), low = q.toLowerCase(Locale.ROOT);
        Entry e = d.find(q);
        if (e == null || q.contains(" ")) return l;
        String lemma;
        if (d.lang == Lang.DE) {
            lemma = GermanVerbs.formOf(low);
            if (lemma != null && GermanVerbs.isInfinitive(low) && kinds(e).contains("verb")) lemma = null;  // gefallen
        } else {
            lemma = EnglishVerbs.irregularPast(low);
            if (lemma == null && low.endsWith("ed") && !kinds(e).contains("verb")) lemma = EnglishVerbs.lemma(low);  // learned
        }
        if (lemma == null || lemma.equalsIgnoreCase(e.word)) return l;
        Entry b = d.find(lemma);
        if (b == null || !b.word.equalsIgnoreCase(lemma)) return l;
        int r = words == null ? -1 : words.rank(lemma);
        String k = d.firstKind(e);
        boolean first = r >= 0 && (r < 100 || r < 1000 && (k.equals("noun") || k.equals("proper noun") || k.equals("verb")));
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result x : l.results) {
            List<Lookup.Sense> verb = new ArrayList<>();
            List<Lookup.Sense> bs = b.targets.get(x.lang);
            if (bs != null) for (Lookup.Sense s : bs) if (s.pos.equals("verb")) verb.add(s);
            if (verb.isEmpty()) return l;
            // the entry already gives the verb's meaning (lass: let, as lassen)
            for (Lookup.Sense s : x.senses) if (s.pos.equals("verb") && s.terms.contains(verb.get(0).terms.get(0))) return l;
            List<Lookup.Sense> senses = new ArrayList<>();
            if (first) senses.addAll(verb);
            senses.addAll(x.senses);
            if (!first) senses.addAll(verb);
            while (senses.size() > MAX_POS + 1) senses.remove(senses.size() - 1);
            rs.add(new Lookup.Result(x.lang, senses.get(0).terms.get(0), senses));
        }
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, first ? b.word : l.baseForm, l.sense);
    }

    /** The word is in the dictionary and every kind it has is one of {@code kinds} (uns: only a pronoun). */
    boolean only(String word, java.util.Set<String> kinds) {
        Entry e = find(word);
        if (e == null) return false;
        java.util.Set<String> k = kinds(e);
        return !k.isEmpty() && kinds.containsAll(k);
    }

    private static java.util.Set<String> kinds(Entry e) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (List<Lookup.Sense> ss : e.targets.values()) for (Lookup.Sense s : ss) out.add(s.pos);
        return out;
    }

    private static Lookup pick(String query, Lang source, boolean anyway, long now, Dict en, Dict de, Words enWords, Words deWords) {
        String q = Text.clean(query);
        if (q.isEmpty() || en == null || de == null || q.split(" ").length > 3) return null;
        if (source == Lang.FA || (source == null && Text.hasPersian(q))) return persian(q, en, de, now);
        if (source == Lang.EN) return en.lookup(q, now);
        if (source == Lang.DE) return de.lookup(q, now);
        Lang guess = Words.guessLatin(enWords, deWords, q);
        if (guess == Lang.EN) return en.lookup(q, now);
        if (guess == Lang.DE) return de.lookup(q, now);
        int re = en.rank(q), rd = de.rank(q);
        if (re < 0 && rd < 0) return null;
        if (re < 0) return de.lookup(q, now);
        if (rd < 0) {
            // a German word or verb form only the English dictionary has (war, will, half, bat, bring, lag): the
            // service decides; with no service, the more common of the two words (war: a form of sein)
            boolean german = deWords != null && deWords.known(q) || GermanVerbs.isKnownForm(q);
            if (!german) return en.lookup(q, now);
            if (!anyway) return null;
            Lookup form = verbForm(q, de, now);
            int we = enWords == null ? -1 : enWords.rank(q), wd = deWords == null ? -1 : deWords.rank(q);
            return form != null && wd >= 0 && (we < 0 || wd < we) ? form : en.lookup(q, now);
        }
        if (!anyway) return null;
        return (rd < re ? de : en).lookup(q, now);
    }

    /** A German irregular verb form's lookup from its infinitive's entry (war → sein), or null. */
    private static Lookup verbForm(String q, Dict de, long now) {
        String inf = GermanVerbs.formOf(q);
        Lookup base = inf == null ? null : de.lookup(inf, now);
        if (base == null) return null;
        return new Lookup(Text.clean(q), Lang.DE, base.results, SERVICE, now, "", inf);
    }

    // ------------------------------------------------------------------ Persian → English / German

    /** Persian comparison key: Arabic letter forms unified, no half-spaces or vowel marks. */
    static String persianKey(String s) {
        if (s == null) return "";
        // One pass without regular expressions: the index makes a key for every Persian term of both
        // dictionaries (a long freeze on a phone otherwise). Text that needs more than that (longer than
        // Text.MAX_LEN, control characters) takes the slow way, which gives the same key.
        int n = s.length();
        if (n > Text.MAX_LEN) return persianKeySlow(s);
        StringBuilder b = new StringBuilder(n);
        boolean space = false;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r' || c == 0x00A0 || c == 0x200C) {
                space = true;
                continue;
            }
            if (c < ' ') return persianKeySlow(s);
            if ((c >= 0x064B && c <= 0x065F) || c == 0x0670 || c == 0x0640) continue;
            if (c == 0x064A || c == 0x0649) c = 0x06CC;
            else if (c == 0x0643) c = 0x06A9;
            if (space && b.length() > 0) b.append(' ');
            space = false;
            b.append(c);
        }
        return b.toString();
    }

    /** {@link #persianKey} the plain way (kept for unusual text; the fast way must give the same). */
    static String persianKeySlow(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : Text.unifyPersian(Text.clean(s)).toCharArray()) {
            if (c == 0x200C) b.append(' ');
            else if ((c >= 0x064B && c <= 0x065F) || c == 0x0670 || c == 0x0640) continue;
            else b.append(c);
        }
        return b.toString().replaceAll(" +", " ").trim();
    }

    /**
     * Slurs and vulgar words: never offered for a Persian word (ابی, a spelling of آبی "blue", is also a slur for
     * "fag"; کس "someone" is also a vulgar word). Words of the entry (English or German) and Persian terms.
     */
    private static final java.util.Set<String> OFFENSIVE = new java.util.HashSet<>(java.util.Arrays.asList(
            "fag", "faggot", "nigger", "nigga", "cunt", "twat", "whore", "slut", "schwuchtel", "neger", "fotze",
            "hure", "schlampe", "flittchen", "nutte"));
    private static final java.util.Set<String> OFFENSIVE_FA = new java.util.HashSet<>(java.util.Arrays.asList(
            "کونی", "بچه کونی", "ضعیفه", "کس", "کص", "سوراخ کس", "کیر", "کون", "جنده", "سیاه سوخته", "غلام سیاه",
            "کاکا سیاه", "مادهسگ", "سلیطه"));

    /** Whether an entry is a slur or a vulgar word (by its own word, or for German by its English words). */
    private boolean offensive(Entry e) {
        if (OFFENSIVE.contains(e.word.toLowerCase(Locale.ROOT))) return true;
        List<Lookup.Sense> other = e.targets.get(lang == Lang.DE ? Lang.EN : Lang.DE);
        if (lang == Lang.DE && other != null)
            for (Lookup.Sense s : other) for (String t : s.terms) if (OFFENSIVE.contains(t.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** Persian term → entries whose translation it is, the main translation and common words first. */
    private Map<String, List<Entry>> persian, persianCompact;
    /** Persian terms that are the main translation of some entry (not only a rare, later meaning). */
    private java.util.Set<String> persianMain;

    /**
     * Builds the Persian index now (the loading thread does, so that the first Persian word typed does not
     * freeze the screen while it is built).
     */
    void warmPersian() {
        persianIndex();
    }

    private synchronized Map<String, List<Entry>> persianIndex() {
        if (persian != null) return persian;
        Map<String, List<long[]>> scored = new HashMap<>(), compact = new HashMap<>();
        java.util.Set<String> main = new java.util.HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            List<Lookup.Sense> fa = e.targets.get(Lang.FA);
            // a short form (don't, let's) is no answer to a Persian word (نکن, بیا): only looked up itself
            if (fa == null || offensive(e) || e.word.indexOf('\'') >= 0) continue;
            for (int s = 0; s < fa.size(); s++) {
                List<String> terms = fa.get(s).terms;
                for (int t = 0; t < terms.size(); t++) {
                    String key = persianKey(terms.get(t));
                    if (OFFENSIVE_FA.contains(key)) continue;
                    // the first word of the first meaning counts most; a later, rarer meaning much less
                    long score = e.rank + (s == 0 && t == 0 ? 0 : t == 0 ? 4000 : 8000 + 2000L * t);
                    scored.computeIfAbsent(key, k -> new ArrayList<>()).add(new long[]{score, i});
                    compact.computeIfAbsent(key.replace(" ", ""), k -> new ArrayList<>()).add(new long[]{score, i});
                    if (s == 0 && t == 0) main.add(key);
                }
            }
        }
        persianCompact = sorted(compact);
        persianMain = main;
        persian = sorted(scored);
        return persian;
    }

    private Map<String, List<Entry>> sorted(Map<String, List<long[]>> scored) {
        Map<String, List<Entry>> out = new HashMap<>();
        for (Map.Entry<String, List<long[]>> m : scored.entrySet()) {
            List<long[]> v = m.getValue();
            v.sort((a, b) -> Long.compare(a[0], b[0]));
            List<Entry> es = new ArrayList<>(v.size());
            // an entry once (its best place): by its index, not List.contains (slow for common terms)
            java.util.Set<Integer> seen = v.size() > 1 ? new java.util.HashSet<>() : null;
            for (long[] x : v) {
                int i = (int) x[1];
                if (seen == null || seen.add(i)) es.add(entries.get(i));
            }
            out.put(m.getKey(), es);
        }
        return out;
    }

    /**
     * Words of this dictionary that translate the Persian word, best first. Written with or without a
     * half-space or space (پنج‌شنبه، پنجشنبه، خدا حافظ) it is the same word.
     */
    List<Entry> fromPersian(String fa) {
        String key = persianKey(fa);
        List<Entry> es = persianIndex().get(key);
        if (es == null) es = persianCompact.get(key.replace(" ", ""));
        return es == null ? new ArrayList<>() : es;
    }

    /** Whether the Persian word is the main translation of some entry. */
    private boolean persianMain(String fa) {
        persianIndex();
        String key = persianKey(fa);
        if (persianMain.contains(key)) return true;
        List<Entry> es = persian.get(key);
        return es == null && persianCompact.containsKey(key.replace(" ", ""));
    }

    /** A Persian word's lookup from the English and the German dictionary; null when either has nothing. */
    static Lookup persian(String query, Dict en, Dict de, long now) {
        if (en == null || de == null || !Text.hasPersian(query)) return null;
        String q = Text.clean(query);
        // ا typed for آ (ابی for آبی, اپارتمان): the word with آ, unless the typed one is a main translation itself
        if (q.length() > 1 && q.charAt(0) == 'ا') {
            String alt = "آ" + q.substring(1);
            if (!en.persianMain(q) && !de.persianMain(q) && (en.persianMain(alt) || de.persianMain(alt))) q = alt;
        }
        List<Entry> e = en.fromPersian(q), d = de.fromPersian(q);
        if (e.isEmpty() && d.isEmpty()) return null;
        boolean paired = true;
        if (!e.isEmpty() && !d.isEmpty()) {
            // English and German from the same meaning (کرم: cream and Sahne, not cream and Wurm; من: my and
            // mein, not my and ich); when none of the best agree, German as the best English word's translation
            int[] p = samePair(e, d);
            if (p != null) {
                e = front(e, p[0]);
                d = front(d, p[1]);
            } else paired = false;
        }
        // one side missing: the translation of the other side's best word (same word type)
        List<Lookup.Sense> enS = e.isEmpty() ? viaOther(d.get(0), Lang.EN) : group(e);
        List<Lookup.Sense> deS = d.isEmpty() || !paired ? viaOther(e.get(0), Lang.DE) : group(d);
        if (enS.isEmpty() || deS.isEmpty()) return null;
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, enS.get(0).terms.get(0), enS));
        rs.add(new Lookup.Result(Lang.DE, deS.get(0).terms.get(0), deS));
        return new Lookup(Text.clean(query), Lang.FA, rs, SERVICE, now);
    }

    /** Words grouped by their word type ("noun: house, home"), in the order found. */
    private static List<Lookup.Sense> group(List<Entry> es) {
        Map<String, List<String>> byPos = new LinkedHashMap<>();
        for (Entry x : es) {
            List<Lookup.Sense> fa = x.targets.get(Lang.FA);
            String pos = fa == null || fa.isEmpty() ? "" : fa.get(0).pos;
            List<String> t = byPos.computeIfAbsent(pos, k -> new ArrayList<>());
            if (t.size() < MAX_TERMS && byPos.size() <= MAX_POS && !t.contains(x.word)) t.add(x.word);
        }
        List<Lookup.Sense> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> m : byPos.entrySet()) if (!m.getValue().isEmpty()) out.add(new Lookup.Sense(m.getKey(), m.getValue()));
        return out;
    }

    /**
     * An English entry and a German entry (among the best few of each) that translate each other, one of them
     * the best of its side; null when none do.
     */
    private static int[] samePair(List<Entry> e, List<Entry> d) {
        int n = Math.min(5, e.size()), m = Math.min(5, d.size());
        for (int j = 0; j < m; j++) if (pair(e.get(0), d.get(j))) return new int[]{0, j};
        for (int i = 1; i < n; i++) if (pair(e.get(i), d.get(0))) return new int[]{i, 0};
        return null;
    }

    private static boolean pair(Entry en, Entry de) {
        return has(en.targets.get(Lang.DE), de.word) || has(de.targets.get(Lang.EN), en.word);
    }

    private static boolean has(List<Lookup.Sense> senses, String word) {
        if (senses == null) return false;
        for (Lookup.Sense s : senses) for (String t : s.terms) if (t.equalsIgnoreCase(word)) return true;
        return false;
    }

    private static List<Entry> front(List<Entry> es, int i) {
        if (i == 0) return es;
        List<Entry> out = new ArrayList<>(es);
        out.add(0, out.remove(i));
        return out;
    }

    private static List<Lookup.Sense> viaOther(Entry e, Lang want) {
        List<Lookup.Sense> s = e.targets.get(want);
        return s == null ? new ArrayList<>() : s;
    }
}
