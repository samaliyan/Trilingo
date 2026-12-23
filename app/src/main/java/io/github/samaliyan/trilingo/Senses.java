package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The meanings of a word with several ("put on": wear · switch on · gain weight), to choose the one meant.
 * For an English phrasal verb they come from the built-in list (in English); otherwise one per word kind from
 * the Persian translation (light: نور · سبک · روشن کردن), or for a Persian word from its English one. Choosing one translates that
 * meaning again ({@link #query}), so the German and Persian, the explanation and the picture all follow it.
 * Pure Java (tested).
 */
final class Senses {
    static final int MAX = 6;

    static final class Option {
        /** What the chip shows. */
        final String label;
        /** The language of the label (and of what is translated to find the other languages). */
        final Lang lang;
        /** A meaning of an English phrasal verb (a verb: translated as "to wear"). */
        final boolean verb;
        /** The word kind of the meaning ("noun"); "" when not one kind's. */
        final String kind;
        /**
         * The meaning's word in the third language as the built-in dictionaries pair it with the label (Bank as
         * نیمکت: bench), kept over the translation service's, which translates the label without the word
         * (چوب alone is wood, not the bat). Empty when not known.
         */
        final java.util.Map<Lang, String> known = new java.util.EnumMap<>(Lang.class);
        /** The meaning in English other than the word itself (watch as ساعت: clock), or "". */
        String english = "";

        Option(String label, Lang lang) {
            this(label, lang, false);
        }

        Option(String label, Lang lang, boolean verb) {
            this(label, lang, verb, "");
        }

        Option(String label, Lang lang, boolean verb, String kind) {
            this.label = label;
            this.lang = lang;
            this.verb = verb;
            this.kind = kind == null ? "" : kind;
        }
    }

    /** The built-in dictionaries: a word's translations into a language (all kinds); empty when not known. */
    interface Lex {
        List<String> of(Lang from, String word, Lang to);
    }

    /** {@link Lex} over the built-in English and German dictionaries (either may be null). */
    static Lex lex(Dict en, Dict de) {
        return (from, word, to) -> {
            Dict d = from == Lang.EN ? en : from == Lang.DE ? de : null;
            Dict.Entry e = d == null ? null : d.find(word);
            List<String> out = new ArrayList<>();
            String w = Text.clean(word).replaceFirst("^(?i)to ", "");
            if (e == null || !e.word.equalsIgnoreCase(w)) return out;
            List<Lookup.Sense> ss = e.targets.get(to);
            if (ss != null) for (Lookup.Sense s : ss) out.addAll(s.terms);
            return out;
        };
    }

    /** Kinds whose words are not split into meanings (in, auf: every use is "a meaning"). */
    private static final java.util.Set<String> FUNCTION = new java.util.HashSet<>(java.util.Arrays.asList(
            "preposition", "article", "determiner", "particle", "postposition", "abbreviation"));
    /** At most this many meanings of one word kind. */
    static final int PER_KIND = 4;

    private Senses() {
    }

    /** The meanings to choose from; empty when the word has only one, or is a sentence. */
    static List<Option> of(Lookup l, String phrasalMeanings) {
        return of(l, phrasalMeanings, null);
    }

    /**
     * As above; {@code kinds}: the word kinds the built-in dictionary knows for the word (noun, verb …). A
     * kind only the translation service lists is mostly a rare use ("give" as a noun: دهش) and is not offered.
     */
    static List<Option> of(Lookup l, String phrasalMeanings, java.util.Set<String> kinds) {
        return of(l, phrasalMeanings, kinds, null, null);
    }

    /**
     * As above, with the word's own dictionary entry ({@code entry}, may be null) and the dictionaries
     * ({@code lex}, may be null): then the different meanings of one word kind are offered too (Bank: بانک ·
     * نیمکت; Schloss: قلعه · قفل · کاخ), not only one per kind. Words of one kind are different meanings when
     * the dictionaries pair them with different words of the third language (بانک · bank, نیمکت · bench);
     * words paired with the same one are that meaning said differently (دلیل, علت: reason). A word the
     * dictionaries do not pair with any is not offered as a meaning of its own. {@code kinds} null (a Persian
     * word, which has no entry): every kind, but only meanings the dictionaries confirm.
     */
    static List<Option> of(Lookup l, String phrasalMeanings, java.util.Set<String> kinds,
                           java.util.Map<Lang, List<Lookup.Sense>> entry, Lex lex) {
        List<Option> out = new ArrayList<>();
        String q = Text.clean(l.query);
        if (q.isEmpty() || q.split(" ").length > 3 || l.results.isEmpty()) return out;
        if (l.source == Lang.EN && phrasalMeanings != null && !phrasalMeanings.isEmpty()) {
            for (String m : phrasalMeanings.split(";")) add(out, new Option(Text.clean(m), Lang.EN, true));
        }
        if (out.size() < 2) {
            out.clear();
            Lang own = l.source == Lang.FA ? Lang.EN : Lang.FA;
            Lang third = l.source == Lang.DE ? Lang.EN : Lang.DE;
            Lookup.Result r = l.result(own), rt = l.result(third);
            List<Lookup.Sense> ownDict = entry == null ? null : entry.get(own), thirdDict = entry == null ? null : entry.get(third);
            boolean confirmOnly = kinds == null && lex != null;
            // one meaning per word kind (light: نور as a noun, سبک as an adjective, روشن کردن as a verb), or with
            // the dictionaries each meaning of a kind
            List<String> order = new ArrayList<>();
            if (r != null) for (Lookup.Sense s : r.senses) addKind(order, s);
            if (lex != null && ownDict != null) for (Lookup.Sense s : ownDict) addKind(order, s);
            for (String k : order) {
                if (kinds != null && !kinds.contains(k)) continue;
                List<String> cs = terms(r == null ? null : r.senses, k);
                if (lex != null) for (String t : terms(ownDict, k)) if (!containsIgnoreCase(cs, t)) cs.add(t);
                if (cs.isEmpty()) continue;
                List<String> ts = terms(rt == null ? null : rt.senses, k);
                if (lex != null) for (String t : terms(thirdDict, k)) if (!containsIgnoreCase(ts, t)) ts.add(t);
                List<Group> groups = lex == null || FUNCTION.contains(k) ? null : groups(cs, ts, own, third, lex);
                if (groups == null || groups.size() < 2 && !confirmOnly) {
                    if (confirmOnly && groups == null) continue;
                    // the first word of the kind (as before: the translation's own order)
                    String first = r == null ? "" : firstTerm(r.senses, k);
                    add(out, new Option(first.isEmpty() ? cs.get(0) : first, own, false, k));
                    continue;
                }
                int n = 0;
                for (Group g : groups) {
                    if (n++ >= PER_KIND) break;
                    // the group of the translation shown is named by it (so its chip shows as chosen)
                    String label = r != null && containsIgnoreCase(g.words, r.text) ? Text.clean(r.text) : g.words.get(0);
                    Option o = new Option(label, own, false, k);
                    String t = g.third.get(0);
                    o.known.put(third, t);
                    o.english = english(l, own, third, o.label, t, lex);
                    add(out, o);
                }
            }
            if (out.size() >= 2 && r != null) {
                // the translation shown first, as the first chip
                String main = Text.clean(r.text);
                for (int i = 0; i < out.size(); i++) {
                    if (out.get(i).label.equalsIgnoreCase(main)) {
                        out.add(0, out.remove(i));
                        break;
                    }
                }
            }
        }
        return out.size() >= 2 ? out : Collections.emptyList();
    }

    /**
     * The chips of "Which meaning?" by what they say ({@link #label}), in the options' order. Two meanings that are the
     * same word in the languages shown are one chip: the one chosen now, so that it is seen to be chosen, else the first.
     */
    static java.util.Map<String, Option> chips(Lookup l, List<Option> options, java.util.Set<Lang> langs,
                                               java.util.function.Predicate<Option> chosen) {
        java.util.Map<String, Option> out = new java.util.LinkedHashMap<>();
        for (Option o : options) {
            String label = label(l, o, langs);
            if (label.isEmpty()) continue;
            Option there = out.get(label);
            if (there == null || !chosen.test(there) && chosen.test(o)) out.put(label, o);
        }
        return out;
    }

    /**
     * What the chip of {@code o} says when only {@code langs} are shown ({@link Shown#langs}): its own word; in a hidden
     * language (Haus as خانه, without Persian) the word of a shown one the dictionaries pair with it, or that
     * translation's first word of the same kind; "" when there is none (the chip is left out).
     */
    static String label(Lookup l, Option o, java.util.Set<Lang> langs) {
        if (o.lang == l.source || langs.contains(o.lang)) return o.label;
        for (Lang t : langs) {
            String known = o.known.get(t);
            if (known != null && !known.isEmpty()) return known;
        }
        if (!o.kind.isEmpty()) for (Lang t : langs) {
            Lookup.Result r = l.result(t);
            String first = r == null ? "" : firstTerm(r.senses, o.kind);
            if (!first.isEmpty() && first.length() <= 40) return first;
        }
        return "";
    }

    private static void addKind(List<String> order, Lookup.Sense s) {
        if (s.terms.isEmpty() || s.pos == null || s.pos.isEmpty()) return;
        String k = s.pos.toLowerCase(Locale.ROOT);
        if (!order.contains(k)) order.add(k);
    }

    /** The words of one kind ({@code k}), in order, without duplicates or long phrases. */
    private static List<String> terms(List<Lookup.Sense> senses, String k) {
        List<String> out = new ArrayList<>();
        if (senses == null) return out;
        for (Lookup.Sense s : senses) {
            if (s.pos == null || !s.pos.equalsIgnoreCase(k)) continue;
            for (String t : s.terms) {
                String c = Text.clean(t);
                if (!c.isEmpty() && c.length() <= 40 && !containsIgnoreCase(out, c)) out.add(c);
            }
        }
        return out;
    }

    private static String firstTerm(List<Lookup.Sense> senses, String k) {
        for (Lookup.Sense s : senses)
            if (s.pos != null && s.pos.equalsIgnoreCase(k) && !s.terms.isEmpty()) return Text.clean(s.terms.get(0));
        return "";
    }

    private static boolean containsIgnoreCase(List<String> list, String w) {
        String k = key(w);
        for (String x : list) if (key(x).equals(k)) return true;
        return false;
    }

    private static String key(String w) {
        return Text.clean(w).toLowerCase(Locale.ROOT).replaceFirst("^to ", "");
    }

    /**
     * The words {@code cs} (in the chips' language {@code own}) grouped by meaning: each group with its words
     * and the third language's words {@code ts} the dictionaries pair them with. Two words are one meaning when
     * a word of the third language links them. Null when the first word is paired with none (the groups would
     * not say which meaning it is). Only words paired with one of {@code ts} are in a group.
     */
    /** One meaning: its words in the chips' language and the third language's words paired with them. */
    static final class Group {
        final List<String> words = new ArrayList<>(), third = new ArrayList<>();
    }

    static List<Group> groups(List<String> cs, List<String> ts, Lang own, Lang third, Lex lex) {
        int n = cs.size(), m = ts.size();
        int[] parent = new int[n + m];
        for (int i = 0; i < parent.length; i++) parent[i] = i;
        boolean[] linked = new boolean[n + m];
        for (int j = 0; j < m; j++) {
            List<String> back = lex.of(third, ts.get(j), own);
            for (int i = 0; i < n; i++) {
                boolean pair = containsIgnoreCase(back, cs.get(i));
                if (!pair && own != Lang.FA) pair = containsIgnoreCase(lex.of(own, cs.get(i), third), ts.get(j));
                if (!pair) continue;
                linked[i] = linked[n + j] = true;
                parent[find(parent, i)] = find(parent, n + j);
            }
        }
        if (n == 0 || !linked[0]) return null;
        java.util.Map<Integer, Group> byRoot = new java.util.LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            if (!linked[i]) continue;
            byRoot.computeIfAbsent(find(parent, i), x -> new Group()).words.add(cs.get(i));
        }
        for (int j = 0; j < m; j++) {
            Group g = linked[n + j] ? byRoot.get(find(parent, n + j)) : null;
            if (g != null) g.third.add(ts.get(j));
        }
        return new ArrayList<>(byRoot.values());
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) i = parent[i] = parent[parent[i]];
        return i;
    }

    /**
     * The meaning in English, other than the looked-up word itself: the English word paired with it (Bank as
     * نیمکت: bench), for an English word the English of its German word (watch as ساعت, Uhr: clock), for a
     * Persian word the chip's English; "" when there is none.
     */
    private static String english(Lookup l, Lang own, Lang third, String label, String thirdWord, Lex lex) {
        if (own == Lang.EN) return label;
        if (third == Lang.EN) return thirdWord;
        String q = key(l.query);
        for (String e : lex.of(Lang.DE, thirdWord, Lang.EN)) if (!key(e).equals(q)) return Text.clean(e);
        return "";
    }

    /**
     * The word kinds of the looked-up word, as a dictionary shows them ("Noun", "Verb", "Adjective"), most
     * usual first: from the translation's word kinds (only those the built-in dictionary knows, when it has the
     * word: {@code dictKinds}), else the dictionary's, else "Noun" for a known German noun ({@code noun}).
     */
    static List<String> kinds(Lookup l, java.util.Set<String> dictKinds, List<String> dictOrder, boolean noun) {
        List<String> out = new ArrayList<>();
        String q = Text.clean(l.query);
        if (q.isEmpty() || q.split(" ").length > 3) return out;
        Lang own = l.source == Lang.FA ? Lang.EN : Lang.FA;
        List<Lookup.Result> rs = new ArrayList<>();
        if (l.result(own) != null) rs.add(l.result(own));
        for (Lookup.Result r : l.results) if (r.lang != own) rs.add(r);
        for (Lookup.Result r : rs) {
            for (Lookup.Sense s : r.senses) {
                if (s.pos == null || s.pos.trim().isEmpty() || s.terms.isEmpty()) continue;
                String k = s.pos.trim().toLowerCase(Locale.ROOT);
                if (dictKinds != null && !dictKinds.isEmpty() && !dictKinds.contains(k)) continue;
                String label = label(k);
                if (!out.contains(label)) out.add(label);
            }
            if (!out.isEmpty()) break;
        }
        if (out.isEmpty() && dictOrder != null) for (String k : dictOrder) {
            String label = label(k.toLowerCase(Locale.ROOT));
            if (!label.isEmpty() && !out.contains(label)) out.add(label);
        }
        if (out.isEmpty() && noun) out.add("Noun");
        return out;
    }

    /** "noun" → "Noun", "phrasal verb" → "Phrasal verb". */
    static String label(String kind) {
        String k = Text.clean(kind);
        return k.isEmpty() ? "" : Character.toUpperCase(k.charAt(0)) + k.substring(1).toLowerCase(Locale.ROOT);
    }

    /**
     * The meaning of one word kind to switch to (light as a verb: روشن کردن), from the translation's first word
     * of that kind; null when the translation has none of that kind.
     */
    static Option ofKind(Lookup l, String kind) {
        Lang own = l.source == Lang.FA ? Lang.EN : Lang.FA;
        Lookup.Result r = l.result(own);
        if (r == null) return null;
        for (Lookup.Sense s : r.senses) {
            if (s.pos == null || s.terms.isEmpty() || !label(s.pos).equals(kind)) continue;
            String t = Text.clean(s.terms.get(0));
            return t.isEmpty() || t.length() > 40 ? null : new Option(t, own);
        }
        return null;
    }

    /** The word kind of the translation shown now (its word is the first of that kind), or "". */
    static String shownKind(Lookup l) {
        Lang own = l.source == Lang.FA ? Lang.EN : Lang.FA;
        Lookup.Result r = l.result(own);
        if (r == null) return "";
        for (Lookup.Sense s : r.senses) {
            if (s.pos == null) continue;
            for (String t : s.terms) if (Text.clean(t).equalsIgnoreCase(Text.clean(r.text))) return label(s.pos);
        }
        // a chosen meaning: its kind is put first (see choose)
        if (!l.sense.isEmpty() && !r.senses.isEmpty() && r.senses.get(0).pos != null) return label(r.senses.get(0).pos);
        // a translation without word groups (Stifte → خودکار): the kind of the other translation's word (pens: a noun)
        if (r.senses.isEmpty())
            for (Lookup.Result o : l.results) {
                if (o == r || o.lang == l.source) continue;
                for (Lookup.Sense s : o.senses) {
                    if (s.pos == null) continue;
                    for (String t : s.terms) if (Text.clean(t).equalsIgnoreCase(Text.clean(o.text))) return label(s.pos);
                }
            }
        return "";
    }

    private static void add(List<Option> out, Option o) {
        if (o.label.isEmpty() || out.size() >= MAX || o.label.length() > 40) return;
        for (Option x : out) if (x.label.equalsIgnoreCase(o.label)) return;
        out.add(o);
    }

    /**
     * What to translate to get the chosen meaning in the other languages: "gain (weight)" → "gain weight";
     * a Persian or English word as it is.
     */
    static String query(Option o) {
        String q = Text.clean(o.label.replace("(", " ").replace(")", " "));
        // a verb meaning with "to": the service then gives the infinitive (پوشیدن), not an order (بپوش)
        return o.verb && !q.startsWith("to ") ? "to " + q : q;
    }

    /**
     * The meaning in English that is kept with the lookup when {@code o} is chosen: the chip itself (wear), the English
     * paired with it (bench, clock), the English of a Persian chip ({@code by}: پوشیدن → wear). None known (party as
     * حزب): the word with the chip in brackets, so the choice is kept and is another meaning than the first one.
     */
    static String sense(Lookup l, Option o, java.util.Map<Lang, String> by) {
        if (o.lang == Lang.EN) return gloss(o);
        String en = !o.english.isEmpty() ? o.english : by.get(Lang.EN);
        if (en != null && !en.isEmpty()) return en;
        return l.source == Lang.EN ? Text.clean(l.query) + " (" + gloss(o) + ")" : query(o);
    }

    /** The meaning in English as kept with the word ("wear", "gain weight"), without "to". */
    static String gloss(Option o) {
        return Text.clean(o.label.replace("(", " ").replace(")", " ")).replaceFirst("^to ", "");
    }

    /**
     * The lookup with the chosen meaning: each language takes the translation of that meaning ({@code byLang},
     * from translating {@link #query}); the option's own word stays as chosen. The other words of the first
     * lookup stay after it, so nothing is lost. {@code sense} is the meaning in English.
     */
    static Lookup choose(Lookup l, Option o, java.util.Map<Lang, String> byLang, String sense) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lookup.Result r : l.results) {
            String main = r.lang == o.lang ? o.label : byLang.get(r.lang);
            if (main == null || Text.clean(main).isEmpty()) main = r.text;
            // "to wear" was asked: the German "zu tragen" is tragen, the Persian "برای روشن کردن" روشن کردن; only of a
            // verb (so that: برای اینکه; too much: zu viel)
            main = Text.clean(main);
            if (o.verb) main = main.replaceFirst("^(zu|to|um) ", "").replaceFirst("^برای ", "");
            // a verb meaning comes back from the service as a conjugated form now and then (wear → "tragt"):
            // the dictionary form, as everywhere else (tragen)
            if (o.verb && r.lang == Lang.DE && !main.contains(" ") && !main.isEmpty()
                    && Character.isLowerCase(main.charAt(0)) && !GermanVerbs.isInfinitive(main)) {
                String inf = GermanVerbs.lemma(main);
                if (inf != null && GermanVerbs.isInfinitive(inf)) main = inf;
            }
            List<Lookup.Sense> senses = new ArrayList<>();
            for (Lookup.Sense s : r.senses) {
                List<String> rest = new ArrayList<>();
                for (String t : s.terms) if (!t.equalsIgnoreCase(main)) rest.add(t);
                // the chosen meaning's kind first, with its word, so the word is taken as that kind (light as
                // روشن کردن: a verb); the screen does not list the main word twice
                if (!o.kind.isEmpty() && o.kind.equalsIgnoreCase(s.pos)) {
                    if (r.lang == o.lang || s.terms.size() != rest.size()) rest.add(0, main);
                    if (rest.isEmpty()) continue;
                    int at = 0;
                    while (at < senses.size() && o.kind.equalsIgnoreCase(senses.get(at).pos)) at++;
                    senses.add(at, new Lookup.Sense(s.pos, rest));
                } else if (!rest.isEmpty()) senses.add(new Lookup.Sense(s.pos, rest));
            }
            rs.add(new Lookup.Result(r.lang, main, senses));
        }
        return new Lookup(l.query, l.source, rs, l.service, l.time, l.suggestion, l.baseForm, sense);
    }

    /** Whether a definition belongs to the chosen meaning: it has one of the meaning's words (wear → "to wear"). */
    static boolean matches(String definition, String sense) {
        if (sense == null || sense.isEmpty()) return false;
        String d = " " + definition.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L} ]", " ") + " ";
        for (String w : sense.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L} ]", " ").split(" +")) {
            if (w.length() < 3 || STOP.contains(w)) continue;
            String stem = w.length() > 5 ? w.substring(0, w.length() - 2) : w;
            if (d.contains(" " + stem)) return true;
        }
        return false;
    }

    private static final List<String> STOP = java.util.Arrays.asList("the", "and", "for", "with", "into", "onto", "from",
            "something", "someone", "one", "own", "your", "you");
}
