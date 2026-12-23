package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A word's family across word kinds, from the built-in data and without the internet: the verb, noun, adjective
 * and adverb of the same root (Freund → Freundschaft, freundlich; bedeuten → Bedeutung; quick → quickly,
 * quickness), each with its first Persian (and, for German, English) meaning from the dictionary.
 * <p>
 * Members are made by the common rules of word formation (-ung, -er, -heit/-keit, -lich/-ig, -ly, -ness, -tion …)
 * and a small table of irregular pairs (verstehen → Verständnis, gehen → Gang, strong → strength), and each one is
 * checked: a word of the dictionary of that kind, or — for the most regular endings only — a word of the word list
 * (or a noun of the noun list), so no word is made up. A word the rules reach backwards (Schönheit → schön) is a
 * root whose family is shown too. The Wiktionary words of the meaning card can be added ({@link #merge}). Pure Java.
 */
final class WordFamily {
    static final String NOUN = "Noun", VERB = "Verb", ADJECTIVE = "Adjective", ADVERB = "Adverb";
    static final String[] KINDS = {NOUN, VERB, ADJECTIVE, ADVERB};
    /**
     * The words to make the family of a word typed ({@code q}), with the service's dictionary form and the app's
     * base forms of it: a form of a German noun typed with its capital (Stifte) is that noun's only, not of the verb
     * of the same letters (ich stifte: stiften, whose family is Stiftung, Stifter), unless it is a verb used as a
     * noun (das Essen).
     */
    static List<String> roots(String q, String baseForm, List<String> bases, Lang lang, Nouns nouns) {
        List<String> out = new ArrayList<>();
        String w = Text.clean(q);
        out.add(w);
        List<String> more = new ArrayList<>();
        if (baseForm != null && !Text.clean(baseForm).isEmpty()) more.add(Text.clean(baseForm));
        if (bases != null) more.addAll(bases);
        boolean noun = lang == Lang.DE && nouns != null && nouns.formOf(w) != null;
        for (String b : more) {
            String c = Text.clean(b);
            if (c.isEmpty() || out.contains(c) || noun && Character.isLowerCase(c.charAt(0))) continue;
            out.add(c);
        }
        return out;
    }

    /** Most members shown per word kind. */
    static final int PER_KIND = 4;

    /** One word of the family. */
    static final class Member {
        final String word, kind;
        /** First Persian meaning ("" when only the word list knows the word). */
        final String fa;
        /** For a German word its first English meaning, else "". */
        final String en;
        /** For an English word its first German meaning, else "". */
        final String de;
        /** der / die / das of a German noun, else "". */
        final String article;

        Member(String word, String kind, String fa, String en, String article) {
            this(word, kind, fa, en, "", article);
        }

        Member(String word, String kind, String fa, String en, String de, String article) {
            this.word = word;
            this.kind = kind;
            this.fa = fa;
            this.en = en;
            this.de = de;
            this.article = article;
        }

        /**
         * What it means in the languages shown ({@link Shown#of}): the Persian with a German word's English under it;
         * without Persian the English, or an English word's German. The meanings it has when they are in none of them.
         */
        String[] said(java.util.Collection<Lang> langs) {
            String f = langs.contains(Lang.FA) ? fa : "", other = langs.contains(Lang.EN) ? en : "";
            if (!langs.contains(Lang.FA) && other.isEmpty() && langs.contains(Lang.DE)) other = de;
            if (f.isEmpty() && other.isEmpty()) {
                f = fa;
                other = en;
            }
            return f.isEmpty() ? new String[]{other, ""} : new String[]{f, other};
        }

        boolean hasMeaning() {
            return !fa.isEmpty() || !en.isEmpty();
        }

        @Override public String toString() {
            return kind + ":" + word;
        }
    }

    /** The family of one word. */
    static final class Family {
        final String word;
        final Lang lang;
        /** The word's own kind (Noun, Verb, Adjective, Adverb). */
        final String kind;
        /** Kind → members, in the order Noun, Verb, Adjective, Adverb; at most {@link #PER_KIND} each. */
        final Map<String, List<Member>> byKind = new LinkedHashMap<>();
        /** A German adjective is its own adverb (schnell = quickly): say so. */
        boolean adverbNote;
        /** For the note: the English adverb of the German adjective (quickly), or "". */
        String adverbEn = "";

        Family(String word, Lang lang, String kind) {
            this.word = word;
            this.lang = lang;
            this.kind = kind;
        }

        boolean isEmpty() {
            return byKind.isEmpty();
        }

        List<Member> members() {
            List<Member> out = new ArrayList<>();
            for (List<Member> ms : byKind.values()) out.addAll(ms);
            return out;
        }

        /**
         * "Freundschaft, freundlich" — the members' words, for the closed card: those with a meaning first, so the
         * line never starts with (or, cut short, shows only) a word without one.
         */
        String words() {
            List<String> w = new ArrayList<>();
            for (Member m : members()) if (m.hasMeaning()) w.add(m.word);
            for (Member m : members()) if (!m.hasMeaning()) w.add(m.word);
            return String.join(", ", w);
        }

        boolean has(String word) {
            for (Member m : members()) if (m.word.equals(word)) return true;
            return false;
        }

        /** The member's word kind, or null. */
        String kindOf(String word) {
            for (Member m : members()) if (m.word.equals(word)) return m.kind;
            return null;
        }
    }

    private final Dict en, de;
    private final Nouns nouns;
    private final Words enWords, deWords;

    WordFamily(Dict en, Dict de, Nouns nouns, Words enWords, Words deWords) {
        this.en = en;
        this.de = de;
        this.nouns = nouns;
        this.enWords = enWords;
        this.deWords = deWords;
    }

    // ------------------------------------------------------------------ irregular pairs

    /** Families the rules do not find: "word/kind" (n, v, a, d = adverb), the commonest first. */
    private static final String[] GROUPS_DE = {
            "verstehen/v Verständnis/n verständlich/a", "gehen/v Gang/n", "sprechen/v Sprache/n Gespräch/n",
            "fliegen/v Flug/n", "helfen/v Hilfe/n hilfreich/a", "sehen/v Sicht/n sichtbar/a", "fahren/v Fahrt/n",
            "interessieren/v Interesse/n interessant/a", "schreiben/v Schrift/n schriftlich/a", "denken/v Gedanke/n",
            "singen/v Gesang/n", "trinken/v Getränk/n", "schlafen/v Schlaf/n schläfrig/a", "leben/v Leben/n lebendig/a",
            "kaufen/v Kauf/n Käufer/n", "verkaufen/v Verkauf/n Verkäufer/n", "laufen/v Lauf/n Läufer/n",
            "springen/v Sprung/n", "ziehen/v Zug/n", "danken/v Dank/n dankbar/a", "lieben/v Liebe/n lieb/a",
            "hoffen/v Hoffnung/n", "fühlen/v Gefühl/n", "wachsen/v Wachstum/n", "tun/v Tat/n", "gewinnen/v Gewinn/n Gewinner/n",
            "verlieren/v Verlust/n Verlierer/n", "sitzen/v Sitz/n", "liegen/v Lage/n", "fallen/v Fall/n", "schlagen/v Schlag/n",
            "ankommen/v Ankunft/n", "abfahren/v Abfahrt/n", "heiß/a Hitze/n heizen/v", "hoch/a Höhe/n", "jung/a Jugend/n",
            "alt/a Alter/n", "froh/a Freude/n freuen/v fröhlich/a", "freuen/v Freude/n", "traurig/a Trauer/n",
            "gut/a Güte/n", "nah/a Nähe/n", "glauben/v Glaube/n", "wissen/v Wissen/n", "essen/v Essen/n",
            "kennen/v Kenntnis/n bekannt/a", "erkennen/v Erkenntnis/n", "geben/v Gabe/n", "beginnen/v Beginn/n",
            "anfangen/v Anfang/n", "besuchen/v Besuch/n Besucher/n", "bitten/v Bitte/n", "rufen/v Ruf/n",
            "frieren/v Frost/n", "wahr/a Wahrheit/n", "teuer/a Teuerung/n", "dunkel/a Dunkelheit/n", "trocken/a trocknen/v",
            "stark/a Stärke/n stärken/v", "schwach/a Schwäche/n schwächen/v", "Angst/n ängstlich/a", "Gefahr/n gefährlich/a gefährden/v", "Natur/n natürlich/a", "Kunst/n künstlich/a",
            "Erfolg/n erfolgreich/a", "Hunger/n hungrig/a", "Durst/n durstig/a", "Ruhe/n ruhig/a", "Kraft/n kräftig/a",
            "Mut/n mutig/a", "Geduld/n geduldig/a", "Schmutz/n schmutzig/a", "Arbeit/n arbeiten/v", "Antwort/n antworten/v",
    };

    private static final String[] GROUPS_EN = {
            "good/a well/d", "choose/v choice/n", "live/v life/n alive/a", "believe/v belief/n", "deep/a depth/n deepen/v",
            "strong/a strength/n strengthen/v", "high/a height/n", "long/a length/n lengthen/v", "wide/a width/n widen/v",
            "true/a truth/n truly/d", "die/v death/n dead/a", "hot/a heat/n", "speak/v speech/n", "lose/v loss/n",
            "sell/v sale/n", "think/v thought/n", "fly/v flight/n", "sing/v song/n", "grow/v growth/n", "proud/a pride/n",
            "wise/a wisdom/n", "free/a freedom/n", "young/a youth/n", "warm/a warmth/n", "able/a ability/n",
            "clear/a clarity/n", "explain/v explanation/n", "pronounce/v pronunciation/n", "describe/v description/n",
            "succeed/v success/n successful/a", "fail/v failure/n", "please/v pleasure/n pleasant/a", "know/v knowledge/n",
            "laugh/v laughter/n", "feel/v feeling/n", "fast/a fast/d", "hard/a hard/d", "late/a late/d", "bad/a badly/d",
            "full/a fully/d", "public/a publicly/d", "hunger/n hungry/a", "anger/n angry/a", "danger/n dangerous/a",
            "lie/v lie/n", "begin/v beginning/n", "marry/v marriage/n", "enter/v entrance/n", "weigh/v weight/n",
            "breathe/v breath/n", "bathe/v bath/n", "child/n childhood/n", "friend/n friendship/n friendly/a",
    };

    /** -ly words that are no adverb of the adjective (hardly is not "in a hard way"). */
    private static final Set<String> FALSE_LY = new java.util.HashSet<>(java.util.Arrays.asList(
            "hardly", "lately", "nearly", "shortly", "barely", "highly", "presently", "fairly", "pretty", "justly",
            "early", "only", "ugly", "holy", "jolly", "silly", "belly", "bully", "lily", "rally", "family", "supply",
            "apply", "reply", "fly", "July", "italy", "likely", "lovely", "lonely", "costly", "deadly", "daily",
            "weekly", "monthly", "yearly", "friendly", "lively", "orderly", "elderly", "kindly", "goodly", "badly"));

    /** Of these the adverbs with a meaning of their own, never related although the dictionary has them. */
    private static final Set<String> OWN_SENSE = new java.util.HashSet<>(java.util.Arrays.asList(
            "hardly", "lately", "nearly", "shortly", "barely", "highly", "presently"));

    /**
     * Words a rule makes that only look like the family and even share a translation: die Fliege (the insect "fly")
     * is no noun of fliegen, die Lache (a puddle) none of lachen.
     */
    private static final Set<String> LOOKALIKES = new java.util.HashSet<>(java.util.Arrays.asList("Fliege", "Lache"));

    private static String[][] groups(Lang lang) {
        String[] src = lang == Lang.DE ? GROUPS_DE : GROUPS_EN;
        String[][] out = new String[src.length][];
        for (int i = 0; i < src.length; i++) out[i] = src[i].split(" ");
        return out;
    }

    private static String kindCode(String c) {
        switch (c) {
            case "n": return NOUN;
            case "v": return VERB;
            case "a": return ADJECTIVE;
            default: return ADVERB;
        }
    }

    // ------------------------------------------------------------------ the family

    /** A candidate member: a word, its kind, whether the word list alone may confirm it, and how sure it is. */
    private static final class Cand {
        final String word, kind;
        final boolean listed;
        final int order;
        /** The word the rule made it from (null for the table and roots). */
        String from;

        Cand(String word, String kind, boolean listed, int order) {
            this.word = word;
            this.kind = kind;
            this.listed = listed;
            this.order = order;
        }
    }

    /** Order of candidates: the table, a rule from the word, a rule from its root, Wiktionary, das Fahren. */
    private static final int CURATED = 0, DIRECT = 1, ROOT = 2, LAST = 3;

    /**
     * The family of the first of {@code words} (the word as typed, then its dictionary forms) that is a noun,
     * verb, adjective or adverb of the dictionary; empty for other words (und, the) and Persian.
     */
    Family of(Lang lang, String... words) {
        Family none = new Family(words.length == 0 ? "" : words[0], lang, "");
        if (lang == Lang.FA || dict(lang) == null) return none;
        for (String w0 : words) {
            String w = canonical(lang, w0);
            if (w == null) continue;
            List<String> kinds = kinds(lang, w);
            if (kinds.isEmpty()) continue;
            return build(lang, w, kinds);
        }
        return none;
    }

    /** The word as the dictionary writes it (freund → Freund, Quick → quick), or null. */
    private String canonical(Lang lang, String w0) {
        String w = w0 == null ? "" : Text.clean(w0);
        if (w.isEmpty() || w.contains(" ") || w.length() < 2) return null;
        if (lang == Lang.EN) return w.toLowerCase(Locale.ROOT);
        Dict.Entry e = de.exact(w);
        if (e != null) return e.word;
        e = de.find(w);
        if (e != null && e.word.equalsIgnoreCase(w)) return e.word;
        return w;
    }

    private Family build(Lang lang, String w, List<String> kinds) {
        Family f = new Family(w, lang, kinds.get(0));
        List<Cand> cands = new ArrayList<>();
        for (String[] g : groups(lang)) {
            boolean in = false;
            for (String x : g) in |= x.substring(0, x.indexOf('/')).equals(w);
            if (!in) continue;
            for (String x : g) {
                int s = x.indexOf('/');
                cands.add(new Cand(x.substring(0, s), kindCode(x.substring(s + 1)), false, CURATED));
            }
        }
        for (String k : kinds) cands.addAll(forward(lang, w, k, DIRECT));
        // roots: a word the rules make this one from (Schönheit ← schön, Fahrer ← fahren), and their family
        for (String[] r : roots(lang, w)) {
            cands.add(new Cand(r[0], r[1], false, ROOT));
            for (Cand c : forward(lang, r[0], r[1], ROOT)) cands.add(c);
        }
        add(f, cands);
        if (lang == Lang.DE && kinds.contains(ADJECTIVE)) {
            f.adverbNote = true;
            f.adverbEn = englishAdverb(w);
        }
        return f;
    }

    /** Adds the checked candidates to the family, best first, at most {@link #PER_KIND} per kind. */
    private void add(Family f, List<Cand> cands) {
        Lang lang = f.lang;
        Map<String, List<Member>> sure = new HashMap<>(), listed = new HashMap<>();
        Set<String> seen = new LinkedHashSet<>();
        List<Cand> sorted = new ArrayList<>(cands);
        sorted.sort((a, b) -> Integer.compare(a.order, b.order));          // stable: the rules' order stays
        Map<String, Member> lastResort = new HashMap<>();
        for (Cand c : sorted) {
            if (c.word.equals(f.word) || !seen.add(c.word + "/" + c.kind)) continue;
            if (lang == Lang.EN && c.word.equalsIgnoreCase(f.word)) continue;
            Member m = check(lang, c.word, c.kind, c.listed);
            if (m == null || c.from != null && (!linked(lang, c.from, c.word) || LOOKALIKES.contains(c.word))) continue;
            if (c.order == LAST) {
                lastResort.putIfAbsent(m.kind, m);
                continue;
            }
            (m.hasMeaning() ? sure : listed).computeIfAbsent(m.kind, k -> new ArrayList<>()).add(m);
        }
        for (String k : KINDS) {
            List<Member> ms = new ArrayList<>();
            for (Member m : sure.getOrDefault(k, new ArrayList<>())) if (!contains(ms, m.word)) ms.add(m);
            for (Member m : listed.getOrDefault(k, new ArrayList<>())) if (!contains(ms, m.word)) ms.add(m);
            if (ms.isEmpty() && lastResort.containsKey(k)) ms.add(lastResort.get(k));
            // a word already shown under another kind is not shown again (a German adjective is its adverb)
            ms.removeIf(m -> f.has(m.word));
            if (ms.size() > PER_KIND) ms = new ArrayList<>(ms.subList(0, PER_KIND));
            if (!ms.isEmpty()) f.byKind.put(k, ms);
        }
    }

    private static boolean contains(List<Member> ms, String w) {
        for (Member m : ms) if (m.word.equals(w)) return true;
        return false;
    }

    /**
     * Adds the words of the meaning card (German Wiktionary's "Wortbildungen" by kind, or English Wiktionary's
     * word family) that the dictionary can translate and that are the word with an ending (Freundin, strongly; not
     * the compounds Fahrrad or stronghold), after the family's own members.
     */
    void merge(Family f, Map<String, List<String>> related, List<String> plain) {
        if (f == null || f.lang == Lang.FA || f.kind.isEmpty()) return;
        List<String[]> words = new ArrayList<>();
        if (related != null) for (Map.Entry<String, List<String>> e : related.entrySet())
            for (String w : e.getValue()) words.add(new String[]{w, e.getKey()});
        if (plain != null) for (String w : plain) words.add(new String[]{w, ""});
        if (words.isEmpty()) return;
        Map<String, List<Member>> all = new LinkedHashMap<>();
        for (String k : KINDS) all.put(k, new ArrayList<>(f.byKind.getOrDefault(k, new ArrayList<>())));
        for (String[] x : words) {
            String w = Text.clean(x[0]);
            if (w.isEmpty() || w.contains(" ") || w.equals(f.word) || f.has(w)) continue;
            if (!withEnding(f, w)) continue;
            Dict.Entry e = entry(f.lang, w);
            if (e == null) continue;
            String kind = KINDS_OF.containsKey(x[1]) ? x[1] : null;
            List<String> ks = kindsOf(e);
            if (kind == null || !ks.contains(kind)) kind = ks.isEmpty() ? null : ks.get(0);
            if (kind == null) continue;
            if (f.lang == Lang.DE && kind.equals(NOUN) != Character.isUpperCase(w.charAt(0))) continue;
            Member m = member(f.lang, e, w, kind);
            List<Member> ms = all.get(kind);
            if (ms.size() < PER_KIND && !contains(ms, w)) ms.add(m);
        }
        f.byKind.clear();
        for (String k : KINDS) if (!all.get(k).isEmpty()) f.byKind.put(k, all.get(k));
    }

    private static final String[] ENDINGS_DE = {"ung", "er", "in", "heit", "keit", "igkeit", "schaft", "lich", "ig", "isch",
            "bar", "los", "sam", "nis", "e", "t", "en", "n"};
    private static final String[] ENDINGS_EN = {"ly", "ily", "ally", "ness", "iness", "ity", "ion", "tion", "ation", "sion",
            "ment", "er", "r", "or", "ful", "less", "able", "ible", "ive", "ize", "ise", "en", "al", "ous", "y", "ship",
            "hood", "ance", "ence", "th", "ing", "ed"};

    /** {@code w} is the family's word (without its own ending) with a common ending of the language. */
    private static boolean withEnding(Family f, String w) {
        String root = fold(stem(f.word, f.kind));
        if (f.lang == Lang.EN && (root.endsWith("e") || root.endsWith("y"))) root = root.substring(0, root.length() - 1);
        String x = fold(w);
        for (String end : f.lang == Lang.DE ? ENDINGS_DE : ENDINGS_EN) {
            if (!x.endsWith(end)) continue;
            String rest = x.substring(0, x.length() - end.length());
            if (rest.startsWith(root) && rest.length() <= root.length() + 2) return true;
        }
        return false;
    }

    private static final Map<String, Boolean> KINDS_OF = new HashMap<>();

    static {
        for (String k : KINDS) KINDS_OF.put(k, true);
    }

    private static String fold(String w) {
        return w.toLowerCase(Locale.ROOT).replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss");
    }

    // ------------------------------------------------------------------ checking a word

    private Dict dict(Lang lang) {
        return lang == Lang.DE ? de : lang == Lang.EN ? en : null;
    }

    /** The dictionary entry spelled exactly so (German case counts; English in small letters), or null. */
    private Dict.Entry entry(Lang lang, String w) {
        Dict d = dict(lang);
        if (d == null) return null;
        return d.exact(lang == Lang.EN ? w.toLowerCase(Locale.ROOT) : w);
    }

    /** The word's kinds among noun, verb, adjective and adverb, the first meaning's first. */
    private List<String> kinds(Lang lang, String w) {
        Dict.Entry e = entry(lang, w);
        List<String> ks = e == null ? new ArrayList<>() : kindsOf(e);
        // a small word (und, the: an article that is also an adverb in "the more"): no family
        if (e != null && (ks.isEmpty() || kind(firstPos(e)) == null)) return new ArrayList<>();
        // a rare kind of one translation only is not the word's (very: "derselbe" as an adjective → no verify)
        if (e != null && e.targets.get(Lang.FA) != null) {
            List<String> fa = new ArrayList<>();
            for (Lookup.Sense s : e.targets.get(Lang.FA)) fa.add(kind(s.pos));
            String first = ks.get(0);
            ks.removeIf(k -> !k.equals(first) && !fa.contains(k));
        }
        if (lang == Lang.DE && Character.isUpperCase(w.charAt(0))) {
            ks.removeIf(k -> !k.equals(NOUN));
            if (ks.isEmpty() && nounOfList(w)) ks.add(NOUN);
        } else if (lang == Lang.DE) {
            ks.remove(NOUN);
            if (ks.isEmpty() && GermanVerbs.isIrregular(w)) ks.add(VERB);
        }
        return ks;
    }

    private static List<String> kindsOf(Dict.Entry e) {
        List<String> ks = new ArrayList<>();
        for (List<Lookup.Sense> ss : e.targets.values())
            for (Lookup.Sense s : ss) {
                String k = kind(s.pos);
                if (k != null && !ks.contains(k)) ks.add(k);
            }
        // the order of the first target's meanings decides which kind is the word's own
        List<Lookup.Sense> first = e.targets.isEmpty() ? null : e.targets.values().iterator().next();
        if (first != null && !first.isEmpty()) {
            String k = kind(first.get(0).pos);
            if (k != null) {
                ks.remove(k);
                ks.add(0, k);
            }
        }
        return ks;
    }

    private static String firstPos(Dict.Entry e) {
        List<Lookup.Sense> first = e.targets.isEmpty() ? null : e.targets.values().iterator().next();
        return first == null || first.isEmpty() ? "" : first.get(0).pos;
    }

    /** Noun, Verb, Adjective or Adverb for a dictionary word kind; null for others (pronoun, preposition …). */
    static String kind(String pos) {
        switch (MeaningSource.coarse(pos)) {
            case "noun": return pos.toLowerCase(Locale.ROOT).contains("proper") ? null : NOUN;
            case "verb": return VERB;
            case "adjective": return ADJECTIVE;
            case "adverb": return ADVERB;
            default: return null;
        }
    }

    private boolean nounOfList(String w) {
        if (nouns == null) return false;
        Nouns.Info i = nouns.exact(w);
        return i != null && i.noun.equals(w);
    }

    /**
     * The member for a word of that kind, or null when it is not a real word of the kind: a dictionary word, or
     * with {@code listed} a word of the word list (a German noun of the noun list).
     */
    private Member check(Lang lang, String w, String kind, boolean listed) {
        if (w.length() < 2) return null;
        if (lang == Lang.DE && (kind.equals(NOUN) != Character.isUpperCase(w.charAt(0)))) return null;
        if (lang == Lang.EN && kind.equals(ADVERB) && OWN_SENSE.contains(w)) return null;
        Dict.Entry e = entry(lang, w);
        if (e != null && kindsOf(e).contains(kind)) return member(lang, e, w, kind);
        if (!listed) return null;
        // without a meaning only a fairly common word (Schnelligkeit, happily; not Glücklichkeit)
        Words list = lang == Lang.EN ? enWords : deWords;
        int rank = list == null ? -1 : list.rank(w);
        if (rank < 0 || rank >= COMMON) return null;
        if (lang == Lang.EN) {
            if (kind.equals(ADVERB) && FALSE_LY.contains(w)) return null;
            return new Member(w, kind, "", "", "");
        }
        if (kind.equals(NOUN)) return nounOfList(w) ? new Member(w, kind, "", "", article(w)) : null;
        if (!deWords.canonical(w).equals(w)) return null;
        if (kind.equals(VERB) && !listedVerb(w)) return null;
        return new Member(w, kind, "", "", "");
    }

    /** A word known only from the word list is shown when it is among this many most common words. */
    static final int COMMON = 20000;

    /** An infinitive of the word list that is no form of another word (warmen is warm + -en, waren of sein). */
    private boolean listedVerb(String v) {
        if (!GermanVerbs.isInfinitive(v)) return false;
        String k = GermanVerbs.knownLemma(v);
        if (k != null && !k.equals(v)) return false;
        String stem = v.endsWith("en") ? v.substring(0, v.length() - 2) : v.substring(0, v.length() - 1);
        // warmen is the adjective warm with an ending; wärm is only the imperative of wärmen
        return de == null || de.exact(stem) == null;
    }

    private String article(String noun) {
        if (nouns == null) return "";
        Nouns.Info i = nouns.exact(noun);
        return i != null && i.noun.equals(noun) ? i.articles() : "";
    }

    private Member member(Lang lang, Dict.Entry e, String w, String kind) {
        String fa = first(e, Lang.FA, kind);
        String other = lang == Lang.DE ? first(e, Lang.EN, kind) : "", german = lang == Lang.EN ? first(e, Lang.DE, kind) : "";
        return new Member(w, kind, fa, other, german, lang == Lang.DE && kind.equals(NOUN) ? article(w) : "");
    }

    /** The first meaning of that kind in {@code target} (else the first meaning at all). */
    private static String first(Dict.Entry e, Lang target, String kind) {
        List<Lookup.Sense> ss = e.targets.get(target);
        if (ss == null || ss.isEmpty()) return "";
        for (Lookup.Sense s : ss) if (kind.equals(kind(s.pos)) && !s.terms.isEmpty()) return s.terms.get(0);
        return ss.get(0).terms.isEmpty() ? "" : ss.get(0).terms.get(0);
    }

    /**
     * The English adverb of the German adjective's own English adjective (schnell: quick → quickly; glücklich:
     * happy → happily; gut: good → well), checked in the English dictionary or word list; "" when none is found.
     * The English adjective whose Persian is the German word's comes first (glücklich: خوشحال is happy, not lucky);
     * an adverb that differs from its adjective is preferred (quickly rather than fast).
     */
    String englishAdverb(String adjective) {
        Dict.Entry e = de == null || en == null ? null : de.exact(adjective);
        List<Lookup.Sense> ss = e == null ? null : e.targets.get(Lang.EN);
        if (ss == null) return "";
        List<String> terms = new ArrayList<>();
        for (Lookup.Sense s : ss) if (ADJECTIVE.equals(kind(s.pos))) for (String t : s.terms) if (!t.contains(" ") && !terms.contains(t)) terms.add(t);
        List<Lookup.Sense> fa = e.targets.get(Lang.FA);
        String main = first(e, Lang.FA, ADJECTIVE);
        List<String> best = new ArrayList<>(), same = new ArrayList<>(), other = new ArrayList<>();
        for (String t : terms) {
            Dict.Entry te = en.exact(t);
            if (te != null && !main.isEmpty() && first(te, Lang.FA, ADJECTIVE).equals(main)) best.add(t);
            else (te != null && share(te.targets.get(Lang.FA), fa, SAME) ? same : other).add(t);
        }
        same.addAll(0, best);
        same.addAll(other);
        String plain = "";
        for (String t : same) {
            String a = adverbOf(t);
            if (a.isEmpty()) continue;
            if (!a.equals(t)) return a;
            if (plain.isEmpty()) plain = a;
        }
        return plain;
    }

    /** The adverb of an English adjective (quick → quickly, good → well, fast → fast), or "". */
    private String adverbOf(String adjective) {
        for (String[] g : groups(Lang.EN)) {
            boolean in = false;
            for (String x : g) in |= x.equals(adjective + "/a");
            if (in) for (String x : g) if (x.endsWith("/d")) return x.substring(0, x.length() - 2);
        }
        for (Cand x : english(adjective, ADJECTIVE, DIRECT))
            if (x.kind.equals(ADVERB) && check(Lang.EN, x.word, ADVERB, x.listed) != null) return x.word;
        return "";
    }

    // ------------------------------------------------------------------ the rules

    private static Cand c(String w, String kind, boolean listed, int order) {
        return new Cand(w, kind, listed, order);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String low(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    /** The last a, o, u (or au) with its umlaut: kurz → kürz, Traum → Träum; unchanged when it has none. */
    static String umlaut(String s) {
        for (int i = s.length() - 1; i >= 0; i--) {
            char ch = s.charAt(i);
            if (ch == 'u' && i > 0 && s.charAt(i - 1) == 'a') return s.substring(0, i - 1) + "äu" + s.substring(i + 1);
            if (ch == 'a' || ch == 'o' || ch == 'u') return s.substring(0, i) + (ch == 'a' ? 'ä' : ch == 'o' ? 'ö' : 'ü') + s.substring(i + 1);
            if ("äöüeiy".indexOf(ch) >= 0) return s;
        }
        return s;
    }

    static String noUmlaut(String s) {
        return s.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u');
    }

    /** Words the rules make from {@code w} of kind {@code kind} (not yet checked). */
    private List<Cand> forward(Lang lang, String w, String kind, int order) {
        List<Cand> out = lang == Lang.DE ? german(w, kind, order) : english(w, kind, order);
        for (Cand x : out) x.from = w;
        return out;
    }

    /** Endings that make a word of the same meaning for sure (Bedeutung of bedeuten, Schönheit of schön). */
    private static final String[] SURE = {"ung", "heit", "keit", "ation"};

    /**
     * Whether two German dictionary words made from each other by a rule are of one family by their meanings too:
     * the same English word (Spiel: play — spielen: play) or a Persian word that starts the same (Frage: سؤال —
     * fragen: سؤال کردن; Fahrer: راننده — fahren: راندن), so that Reis (rice) is not taken for the noun of reisen,
     * Wein (wine) of weinen, nor Leber (liver: live + r) of leben. Always true for a word
     * the dictionary does not have (only the most regular rules reach those) and for the surest endings.
     */
    private boolean linked(Lang lang, String a, String b) {
        if (lang != Lang.DE) return true;
        for (String end : SURE) if (a.endsWith(end) || b.endsWith(end)) return true;
        Dict.Entry x = entry(lang, a), y = entry(lang, b);
        if (x == null || y == null) return true;
        return share(x.targets.get(Lang.EN), y.targets.get(Lang.EN), SAME) || share(x.targets.get(Lang.FA), y.targets.get(Lang.FA), 3);
    }

    /** Some word of a meaning in one list starts the same as some word in the other (first {@code n} letters; {@link #SAME}: the same word). */
    private static final int SAME = 0;

    private static boolean share(List<Lookup.Sense> a, List<Lookup.Sense> b, int n) {
        if (a == null || b == null) return false;
        for (String p : words(a, n)) for (String q : words(b, n))
            if (n == SAME ? p.equals(q) : p.startsWith(q.substring(0, Math.min(n, q.length()))) || q.startsWith(p.substring(0, Math.min(n, p.length())))) return true;
        return false;
    }

    private static List<String> words(List<Lookup.Sense> ss, int n) {
        List<String> out = new ArrayList<>();
        for (Lookup.Sense s : ss)
            for (String t : s.terms)
                for (String w : Text.unifyPersian(t).toLowerCase(Locale.ROOT).replace("\u200c", " ").split("[\\s,;()]+"))
                    if (w.length() >= (n == SAME ? 3 : Math.min(n, 3)) && !STOP.contains(w)) out.add(w);
        return out;
    }

    /** Words of a meaning that say nothing of it (to be, کردن). */
    private static final Set<String> STOP = new java.util.HashSet<>(java.util.Arrays.asList(
            "the", "and", "get", "make", "be", "have", "one", "something", "someone", "oneself", "kind",
            "کردن", "شدن", "داشتن", "دادن", "زدن", "گرفتن", "بودن", "آمدن", "کسی", "چیزی", "خود", "یک"));

    private static List<Cand> german(String w, String kind, int order) {
        List<Cand> out = new ArrayList<>();
        switch (kind) {
            case VERB: {
                if (!GermanVerbs.isInfinitive(w)) break;
                if (w.endsWith("ieren")) {
                    String s = w.substring(0, w.length() - 5);
                    out.add(c(cap(s + "ierung"), NOUN, true, order));
                    out.add(c(cap(s + "ation"), NOUN, false, order));
                    out.add(c(cap(s + "e"), NOUN, false, order));
                    out.add(c(s + "ant", ADJECTIVE, false, order));
                    out.add(c(s + "ent", ADJECTIVE, false, order));
                    break;
                }
                String s = w.endsWith("eln") || w.endsWith("ern") ? w.substring(0, w.length() - 1) : w.substring(0, w.length() - 2);
                out.add(c(cap(s + "ung"), NOUN, true, order));
                out.add(c(cap(s + "er"), NOUN, false, order));
                out.add(c(cap(umlaut(s) + "er"), NOUN, false, order));
                out.add(c(cap(s + "e"), NOUN, false, order));
                out.add(c(cap(s), NOUN, false, order));
                out.add(c(cap(s + "t"), NOUN, false, order));
                out.add(c(cap(s + "nis"), NOUN, false, order));
                out.add(c(s + "bar", ADJECTIVE, true, order));
                out.add(c(s + "lich", ADJECTIVE, false, order));
                out.add(c(umlaut(s) + "lich", ADJECTIVE, false, order));
                out.add(c(cap(w), NOUN, false, LAST));                    // das Fahren: only when no other noun
                break;
            }
            case NOUN: {
                String l = low(w);
                List<String> stems = new ArrayList<>();
                stems.add(l);
                if (l.endsWith("e")) stems.add(l.substring(0, l.length() - 1));              // Sonne → sonn-ig
                if ((l.endsWith("er") || l.endsWith("el")) && l.length() > 4)                  // Hunger → hungr-ig
                    stems.add(l.substring(0, l.length() - 2) + l.charAt(l.length() - 1));
                for (String st : new ArrayList<>(stems)) if (!umlaut(st).equals(st)) stems.add(umlaut(st));
                for (String st : stems) {
                    out.add(c(st + "lich", ADJECTIVE, true, order));
                    out.add(c(st + "ig", ADJECTIVE, true, order));
                    out.add(c(st + "isch", ADJECTIVE, true, order));
                }
                out.add(c(l + "los", ADJECTIVE, false, order));
                out.add(c(w + "schaft", NOUN, true, order));
                // the verb: Bedeutung → bedeuten, Wanderung → wandern, Fahrer → fahren, Reise → reisen, Arbeit → arbeiten
                if (l.endsWith("ung") && l.length() > 5) {
                    String s = l.substring(0, l.length() - 3);
                    out.add(c(s + (s.endsWith("er") || s.endsWith("el") ? "n" : "en"), VERB, true, order));
                }
                if (l.endsWith("ierung")) out.add(c(l.substring(0, l.length() - 6) + "ieren", VERB, true, order));
                if (l.endsWith("ation")) out.add(c(l.substring(0, l.length() - 5) + "ieren", VERB, false, order));
                if (l.endsWith("er") && l.length() > 4) {
                    String s = l.substring(0, l.length() - 2);
                    out.add(c(s + "en", VERB, false, order));
                    out.add(c(noUmlaut(s) + "en", VERB, false, order));
                }
                if (l.endsWith("e")) out.add(c(l + "n", VERB, false, order));
                else {
                    out.add(c(l + "en", VERB, false, order));
                    out.add(c(umlaut(l) + "en", VERB, false, order));
                }
                if (l.endsWith("t") && l.length() > 4) out.add(c(l.substring(0, l.length() - 1) + "en", VERB, false, order));
                if (l.endsWith("nis") && l.length() > 6) out.add(c(l.substring(0, l.length() - 3) + "en", VERB, false, order));
                // the adjective of an abstract noun: Schönheit → schön, Möglichkeit → möglich, Schnelligkeit → schnell
                for (String end : new String[]{"igkeit", "heit", "keit"})
                    if (l.endsWith(end) && l.length() > end.length() + 2) out.add(c(l.substring(0, l.length() - end.length()), ADJECTIVE, false, order));
                if (l.endsWith("schaft") && l.length() > 8) out.add(c(w.substring(0, w.length() - 6), NOUN, false, order));
                if (l.endsWith("e") && !noUmlaut(l).equals(l)) out.add(c(noUmlaut(l.substring(0, l.length() - 1)), ADJECTIVE, false, order));  // Wärme → warm
                break;
            }
            case ADJECTIVE: {
                out.add(c(cap(w) + "heit", NOUN, true, order));
                out.add(c(cap(w) + "keit", NOUN, true, order));
                out.add(c(cap(w) + "igkeit", NOUN, true, order));
                out.add(c(cap(umlaut(w)) + "e", NOUN, false, order));                             // warm → Wärme
                if (!umlaut(w).equals(w)) out.add(c(umlaut(w) + "en", VERB, true, order));        // warm → wärmen
                out.add(c("ver" + umlaut(w) + "ern", VERB, false, order));                        // lang → verlängern
                // the noun or verb it is made of: freundlich → Freund, glücklich → Glück, sonnig → Sonne, essbar → essen
                for (String end : new String[]{"lich", "ig", "isch", "los", "bar"}) {
                    if (!w.endsWith(end) || w.length() < end.length() + 3) continue;
                    String s = w.substring(0, w.length() - end.length());
                    for (String st : new String[]{s, noUmlaut(s)}) {
                        out.add(c(cap(st), NOUN, false, order));
                        out.add(c(cap(st) + "e", NOUN, false, order));
                        if (st.length() > 3 && "lr".indexOf(st.charAt(st.length() - 1)) >= 0)
                            out.add(c(cap(st.substring(0, st.length() - 1) + "e" + st.charAt(st.length() - 1)), NOUN, false, order));
                        if (end.equals("bar")) out.add(c(st + "en", VERB, false, order));
                    }
                }
                break;
            }
            default:
                break;
        }
        return out;
    }

    private static boolean vowel(char ch) {
        return "aeiou".indexOf(ch) >= 0;
    }

    /** big → bigg (before -er, -est, -y): one vowel before one consonant at the end of a short word. */
    private static String doubled(String w) {
        int n = w.length();
        if (n < 3 || n > 5) return w;
        char a = w.charAt(n - 3), b = w.charAt(n - 2), z = w.charAt(n - 1);
        return !vowel(a) && vowel(b) && !vowel(z) && "wxy".indexOf(z) < 0 ? w + z : w;
    }

    private static List<Cand> english(String w, String kind, int order) {
        List<Cand> out = new ArrayList<>();
        String noE = w.endsWith("e") && w.length() > 3 ? w.substring(0, w.length() - 1) : w;      // die: no "dial"
        String yI = w.endsWith("y") && w.length() > 2 && !vowel(w.charAt(w.length() - 2)) ? w.substring(0, w.length() - 1) + "i" : w;
        switch (kind) {
            case ADJECTIVE: {
                // the adverb: quick → quickly, happy → happily, simple → simply, basic → basically, full → fully
                if (w.endsWith("le") && w.length() > 3 && !vowel(w.charAt(w.length() - 3))) out.add(c(w.substring(0, w.length() - 1) + "y", ADVERB, true, order));
                else if (w.endsWith("ic")) out.add(c(w + "ally", ADVERB, true, order));
                else if (w.endsWith("ll")) out.add(c(w + "y", ADVERB, true, order));
                else if (w.endsWith("ue")) out.add(c(noE + "ly", ADVERB, true, order));
                else out.add(c(yI + "ly", ADVERB, true, order));
                out.add(c(yI + "ness", NOUN, true, order));
                out.add(c(noE + "ity", NOUN, false, order));
                out.add(c(w + "ity", NOUN, false, order));
                if (w.endsWith("ble")) out.add(c(w.substring(0, w.length() - 3) + "bility", NOUN, false, order));
                if (w.endsWith("ent")) out.add(c(w.substring(0, w.length() - 1) + "ce", NOUN, false, order));
                if (w.endsWith("ant")) out.add(c(w.substring(0, w.length() - 1) + "ce", NOUN, false, order));
                out.add(c(w + "th", NOUN, false, order));
                out.add(c(w + "dom", NOUN, false, order));
                out.add(c(w + "en", VERB, false, order));
                out.add(c(noE + "en", VERB, false, order));
                out.add(c(doubled(w) + "en", VERB, false, order));
                out.add(c(w + "ize", VERB, false, order));
                out.add(c(noE + "ize", VERB, false, order));
                out.add(c(yI + "fy", VERB, false, order));
                if (w.endsWith("le")) out.add(c(w.substring(0, w.length() - 2) + "ify", VERB, false, order));
                break;
            }
            case VERB: {
                out.add(c(w + "ment", NOUN, false, order));
                out.add(c(w.endsWith("e") ? w + "r" : doubled(w) + "er", NOUN, false, order));
                if (!w.endsWith("e")) out.add(c(w + "er", NOUN, false, order));     // care: carer, not career
                out.add(c(w + "or", NOUN, false, order));
                out.add(c(noE + "or", NOUN, false, order));
                out.add(c(w + "ion", NOUN, false, order));
                out.add(c(noE + "ion", NOUN, false, order));
                out.add(c(w + "ation", NOUN, false, order));
                out.add(c(noE + "ation", NOUN, false, order));
                if (w.endsWith("de") || w.endsWith("se")) out.add(c(w.substring(0, w.length() - 2) + "sion", NOUN, false, order));
                if (w.endsWith("d") || w.endsWith("t")) out.add(c(w.substring(0, w.length() - 1) + "sion", NOUN, false, order));
                if (w.endsWith("it")) out.add(c(w.substring(0, w.length() - 1) + "ssion", NOUN, false, order));
                if (w.endsWith("y")) out.add(c(yI + "cation", NOUN, false, order));
                out.add(c(noE + "al", NOUN, false, order));
                out.add(c(noE + "ance", NOUN, false, order));
                out.add(c(noE + "ence", NOUN, false, order));
                out.add(c(noE + "ure", NOUN, false, order));
                out.add(c(noE + "able", ADJECTIVE, true, order));
                out.add(c(w + "able", ADJECTIVE, true, order));
                out.add(c(noE + "ible", ADJECTIVE, false, order));
                out.add(c(noE + "ive", ADJECTIVE, false, order));
                out.add(c(w + "ive", ADJECTIVE, false, order));
                if (w.endsWith("de")) out.add(c(w.substring(0, w.length() - 2) + "sive", ADJECTIVE, false, order));
                out.add(c(w + "ful", ADJECTIVE, false, order));
                break;
            }
            case NOUN: {
                out.add(c(yI + "ful", ADJECTIVE, false, order));
                out.add(c(w + "less", ADJECTIVE, true, order));
                out.add(c(w + "y", ADJECTIVE, false, order));
                out.add(c(doubled(w) + "y", ADJECTIVE, false, order));
                out.add(c(noE + "y", ADJECTIVE, false, order));
                out.add(c(w + "al", ADJECTIVE, false, order));
                out.add(c(noE + "al", ADJECTIVE, false, order));
                out.add(c(w + "ous", ADJECTIVE, false, order));
                out.add(c(noE + "ous", ADJECTIVE, false, order));
                out.add(c(w + "ic", ADJECTIVE, false, order));
                out.add(c(w + "ly", ADJECTIVE, false, order));
                out.add(c(w + "ship", NOUN, false, order));
                out.add(c(w + "hood", NOUN, false, order));
                out.add(c(w + "ize", VERB, false, order));
                out.add(c(noE + "ize", VERB, false, order));
                // the verb of a noun made from one: decision → decide, movement → move, teacher → teach
                if (w.endsWith("ment") && w.length() > 6) out.add(c(w.substring(0, w.length() - 4), VERB, false, order));
                if (w.endsWith("sion")) for (String e : new String[]{"de", "d", "t", "se"}) out.add(c(w.substring(0, w.length() - 4) + e, VERB, false, order));
                if (w.endsWith("ssion")) out.add(c(w.substring(0, w.length() - 3), VERB, false, order));
                if (w.endsWith("ation")) {
                    out.add(c(w.substring(0, w.length() - 5), VERB, false, order));
                    out.add(c(w.substring(0, w.length() - 5) + "e", VERB, false, order));
                }
                if (w.endsWith("ion")) {
                    out.add(c(w.substring(0, w.length() - 3), VERB, false, order));
                    out.add(c(w.substring(0, w.length() - 3) + "e", VERB, false, order));
                }
                if ((w.endsWith("er") || w.endsWith("or")) && w.length() > 4) {
                    String s = w.substring(0, w.length() - 2);
                    out.add(c(s, VERB, false, order));
                    out.add(c(s + "e", VERB, false, order));
                    if (s.length() > 2 && s.charAt(s.length() - 1) == s.charAt(s.length() - 2)) out.add(c(s.substring(0, s.length() - 1), VERB, false, order));
                }
                if (w.endsWith("ness") && w.length() > 6) {
                    String s = w.substring(0, w.length() - 4);
                    out.add(c(s.endsWith("i") ? s.substring(0, s.length() - 1) + "y" : s, ADJECTIVE, false, order));
                }
                if (w.endsWith("ity") && w.length() > 5) {
                    String s = w.substring(0, w.length() - 3);
                    out.add(c(s, ADJECTIVE, false, order));
                    out.add(c(s + "e", ADJECTIVE, false, order));
                    if (s.endsWith("bil")) out.add(c(s.substring(0, s.length() - 3) + "ble", ADJECTIVE, false, order));
                }
                if (w.endsWith("ence") || w.endsWith("ance")) out.add(c(w.substring(0, w.length() - 2) + "t", ADJECTIVE, false, order));
                break;
            }
            case ADVERB: {
                // the adjective of an adverb: quickly → quick, happily → happy, simply → simple, basically → basic
                if (OWN_SENSE.contains(w)) break;
                if (w.endsWith("ally") && w.length() > 6) out.add(c(w.substring(0, w.length() - 4), ADJECTIVE, false, order));
                if (w.endsWith("ily") && w.length() > 5) out.add(c(w.substring(0, w.length() - 3) + "y", ADJECTIVE, false, order));
                if (w.endsWith("ly") && w.length() > 4) {
                    out.add(c(w.substring(0, w.length() - 2), ADJECTIVE, false, order));
                    out.add(c(w.substring(0, w.length() - 2) + "e", ADJECTIVE, false, order));
                    out.add(c(w.substring(0, w.length() - 1) + "e", ADJECTIVE, false, order));
                }
                break;
            }
            default:
                break;
        }
        return out;
    }

    /** A word without its infinitive ending (fahren → fahr, wandern → wander), for comparing lengths. */
    private static String stem(String w, String kind) {
        if (!kind.equals(VERB) || !GermanVerbs.isInfinitive(w)) return w;
        return w.endsWith("en") ? w.substring(0, w.length() - 2) : w.substring(0, w.length() - 1);
    }

    /**
     * The roots of a word {word, kind}: dictionary words the rules make it from (Schönheit ← schön, Fahrer ←
     * fahren, quickly ← quick, decision ← decide). Each one's own rules must give the word back.
     */
    private List<String[]> roots(Lang lang, String w) {
        List<String[]> out = new ArrayList<>();
        Set<String> tried = new LinkedHashSet<>();
        for (String k : kinds(lang, w))
            for (Cand back : forward(lang, w, k, ROOT)) {
                if (!tried.add(back.word + "/" + back.kind)) continue;
                Dict.Entry e = entry(lang, back.word);
                if (e == null || !kindsOf(e).contains(back.kind) || back.word.equals(w)) continue;
                // a root is the shorter word (Fahrer ← fahren, not lesen ← Leser; kurz → Kürze, not back)
                int rs = stem(back.word, back.kind).length(), ws = stem(w, k).length();
                if (rs > ws || rs == ws && !back.kind.equals(VERB)) continue;
                for (Cand again : forward(lang, back.word, back.kind, ROOT))
                    if (again.word.equals(w) && kinds(lang, w).contains(again.kind) && linked(lang, back.word, w)) {
                        out.add(new String[]{back.word, back.kind});
                        break;
                    }
            }
        return out;
    }
}
