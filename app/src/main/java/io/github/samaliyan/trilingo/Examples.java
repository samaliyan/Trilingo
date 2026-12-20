package io.github.samaliyan.trilingo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Example sentences from Tatoeba (tatoeba.org, CC BY): real, short sentences written and translated by people.
 * This class builds the request, reads the answer and picks the simplest good examples. Pure Java.
 */
final class Examples {
    private Examples() { }

    static final int MAX = 3;
    static final String SOURCE = "Tatoeba";

    /** One example: a sentence in the typed word's language and its translations (only the two other languages). */
    static final class Example {
        final String text;
        final Map<Lang, String> translations;

        Example(String text, Map<Lang, String> translations) {
            this.text = text;
            this.translations = Collections.unmodifiableMap(new LinkedHashMap<>(translations));
        }

        Example with(Lang l, String t) {
            Map<Lang, String> m = new LinkedHashMap<>(translations);
            m.put(l, t);
            return new Example(text, m);
        }
    }

    /**
     * {@code f} applied to every example, up to {@code threads} at a time, the results in the list's order: the
     * sentences missing a translation are translated together, not one after the other (nine sentences one by
     * one kept the panel waiting for many seconds). An example whose {@code f} fails, or is not reached because
     * the thread was interrupted, stays as it is.
     */
    static List<Example> eachAtOnce(List<Example> list, int threads, java.util.function.UnaryOperator<Example> f) {
        List<Example> out = new ArrayList<>(list);
        if (list.isEmpty()) return out;
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(Math.max(1, Math.min(threads, list.size())));
        try {
            List<java.util.concurrent.Future<Example>> done = new ArrayList<>();
            for (Example e : list) done.add(pool.submit(() -> f.apply(e)));
            for (int i = 0; i < done.size(); i++) {
                try {
                    Example x = done.get(i).get();
                    if (x != null) out.set(i, x);
                } catch (java.util.concurrent.ExecutionException e) {
                    // this sentence with the translations it has
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return out;
    }

    static String code(Lang l) {
        switch (l) {
            case EN: return "eng";
            case DE: return "deu";
            default: return "pes";
        }
    }

    static Lang fromCode(String c) {
        if ("eng".equals(c)) return Lang.EN;
        if ("deu".equals(c)) return Lang.DE;
        if ("pes".equals(c)) return Lang.FA;
        return null;
    }

    /** Examples make sense for a word or a short phrase, not for a sentence. */
    static boolean suitable(String q) {
        String c = Text.clean(q);
        return Text.hasLetter(c) && c.split(" ").length <= 3 && c.length() <= 40;
    }

    /** Quality filters, best first: recorded by a person (proofread), written by a native speaker, any. */
    static final String[] FILTERS = {"&has_audio=yes", "&is_native=yes", ""};

    static String url(String word, Lang src, String filter) {
        String w = Text.clean(word);
        if (src == Lang.FA) w = Text.unifyPersian(w);
        String q = w.contains(" ") ? "\"" + w + "\"" : "=" + w;      // exact word, or the exact phrase
        Lang[] t = src.targets();
        return "https://api.tatoeba.org/v1/sentences?lang=" + code(src) + "&q=" + Services.enc(q)
                + "&trans%3Alang=" + code(t[0]) + "%2C" + code(t[1])
                + "&showtrans=matching&word_count=3-12&sort=relevance&limit=40&is_unapproved=no&is_orphan=no" + filter;
    }

    /**
     * Tatoeba search for sentences with one tense of a verb: any of its forms ("=ging | =gingst | …"); for a
     * tense of two words the fixed word and any of the changing ones ("=gegangen (=bin | =bist | =ist …)").
     */
    static String tenseQuery(String[] forms) {
        List<String[]> all = new ArrayList<>();
        for (String f : forms) {
            String c = Text.clean(f.replaceAll("\\(.*?\\)", " ").replaceAll("[^\\p{L}\\p{M}'\u200c ]", " "));
            if (!c.isEmpty()) all.add(c.split(" "));
        }
        if (all.isEmpty()) return "";
        boolean sameLength = true;
        for (String[] t : all) sameLength &= t.length == all.get(0).length;
        java.util.LinkedHashSet<String> fixed = new java.util.LinkedHashSet<>(), varying = new java.util.LinkedHashSet<>();
        if (sameLength && all.get(0).length > 1) {
            // the words every form has (the participle, "werde … gehen") and the others (the auxiliary)
            for (String w : all.get(0)) {
                boolean everywhere = true;
                for (String[] t : all) everywhere &= java.util.Arrays.asList(t).contains(w);
                if (everywhere) fixed.add(w);
            }
            for (String[] t : all) for (String w : t) if (!fixed.contains(w)) varying.add(w);
        }
        if (!sameLength || all.get(0).length > 1 && (fixed.isEmpty() || varying.size() > 8)) {
            // forms of different shape (geh / gehen Sie, رفته‌ام / رفته است): any of the forms, each whole
            java.util.LinkedHashSet<String> any = new java.util.LinkedHashSet<>();
            for (String[] t : all) {
                if (t.length == 1) any.add("=" + t[0]);
                else {
                    StringBuilder b = new StringBuilder("(");
                    for (String w : t) b.append(b.length() > 1 ? " " : "").append('=').append(w);
                    any.add(b.append(')').toString());
                }
            }
            return String.join(" | ", any);
        }
        if (all.get(0).length == 1) for (String[] t : all) varying.add(t[0]);
        StringBuilder q = new StringBuilder();
        for (String w : fixed) q.append(q.length() > 0 ? " " : "").append('=').append(w);
        if (!varying.isEmpty()) {
            StringBuilder or = new StringBuilder();
            for (String w : varying) or.append(or.length() > 0 ? " | " : "").append('=').append(w);
            if (q.length() > 0) q.append(" (").append(or).append(')');
            else q.append(or);
        }
        return q.toString();
    }

    /**
     * Whether a sentence found for a tense really shows it: not a form of a longer tense that contains the
     * same word ("خواهیم رفت" is future, not the past رفت; "… gehen werde" is future, not the present), and
     * for the imperative not a question and the verb among the first words ("Geh nach Hause!").
     */
    static boolean showsTense(String sentence, String[] forms, List<String[]> otherTenses, boolean imperative) {
        return showsTense(sentence, forms, otherTenses, imperative, null);
    }

    /**
     * As above; {@code imperativeForms} (when the verb has them): a sentence that starts with one is an
     * order ("Go there alone."), not an example of the present.
     */
    static boolean showsTense(String sentence, String[] forms, List<String[]> otherTenses, boolean imperative,
                              String[] imperativeForms) {
        if (!imperative && imperativeForms != null && !sentence.trim().endsWith("?")) {
            String[] first = Text.unifyPersian(sentence.toLowerCase(Locale.ROOT)).trim().split("[^\\p{L}\\p{M}'\u200c]+");
            String head = first.length > 0 && first[0].isEmpty() && first.length > 1 ? first[1] : first.length > 0 ? first[0] : "";
            for (String w : tenseWords(imperativeForms)) {
                if (Text.unifyPersian(w.toLowerCase(Locale.ROOT)).equals(head)) return false;
            }
        }
        Set<String> ws = new HashSet<>();
        String low = Text.unifyPersian(sentence.toLowerCase(Locale.ROOT));
        for (String w : low.split("[^\\p{L}\\p{M}'\u200c]+")) if (!w.isEmpty()) ws.add(w);
        Set<String> mine = new HashSet<>();
        for (String w : tenseWords(forms)) mine.add(Text.unifyPersian(w.toLowerCase(Locale.ROOT)));
        for (String[] other : otherTenses) {
            for (String f : other) {
                List<String> tw = tenseWords(new String[]{f});
                if (tw.size() < 2) continue;
                boolean all = true, longer = false;
                for (String w : tw) {
                    String x = Text.unifyPersian(w.toLowerCase(Locale.ROOT));
                    all &= ws.contains(x);
                    longer |= !mine.contains(x);
                }
                if (all && longer) return false;
            }
        }
        if (imperative) {
            if (sentence.trim().endsWith("?")) return false;
            String[] first = low.trim().split("[^\\p{L}\\p{M}'\u200c]+");
            boolean early = false;
            for (int i = 0; i < Math.min(3, first.length); i++) early |= mine.contains(first[i]);
            return early;
        }
        return true;
    }

    /** The words of a tense's forms, to make them bold in the sentences. */
    static List<String> tenseWords(String[] forms) {
        List<String> out = new ArrayList<>();
        for (String f : forms) {
            String c = Text.clean(f.replaceAll("\\(.*?\\)", " ").replaceAll("[^\\p{L}\\p{M}'\u200c ]", " "));
            for (String w : c.split(" ")) if (!w.isEmpty() && !out.contains(w)) out.add(w);
        }
        return out;
    }

    /** As {@link #url}, for a ready search ({@link #tenseQuery}). */
    static String queryUrl(String query, Lang src, String filter) {
        Lang[] t = src.targets();
        String q = src == Lang.FA ? Text.unifyPersian(query) : query;
        return "https://api.tatoeba.org/v1/sentences?lang=" + code(src) + "&q=" + Services.enc(q)
                + "&trans%3Alang=" + code(t[0]) + "%2C" + code(t[1])
                + "&showtrans=matching&word_count=3-14&sort=relevance&limit=40&is_unapproved=no&is_orphan=no" + filter;
    }

    /** A sentence with its translations and how good an example it is. */
    static final class Candidate {
        final Example example;
        final boolean[] direct;
        double score;

        Candidate(Example e, boolean[] direct) {
            this.example = e;
            this.direct = direct;
        }
    }

    /** Reads one Tatoeba answer. */
    static List<Candidate> parse(String body, Lang src) throws IOException {
        List<Object> data;
        try {
            data = Json.arr(Json.obj(Json.parse(body)), "data");
        } catch (IllegalArgumentException e) {
            throw new IOException("bad answer", e);
        }
        if (data == null) throw new IOException("bad answer");
        Lang[] targets = src.targets();
        List<Candidate> out = new ArrayList<>();
        for (Object o : data) {
            Map<String, Object> m = Json.obj(o);
            String text = Text.clean(Json.str(m, "text"));
            if (text.isEmpty()) continue;
            Map<Lang, String> tr = new LinkedHashMap<>();
            boolean[] direct = new boolean[2];
            for (int k = 0; k < 2; k++) {
                Lang l = targets[k];
                String best = null;
                boolean d0 = false;
                List<Object> ts = Json.arr(m, "translations");
                if (ts != null) {
                    for (Object to : ts) {
                        Map<String, Object> tm = Json.obj(to);
                        if (fromCode(Json.str(tm, "lang")) != l) continue;
                        String tt = Text.clean(Json.str(tm, "text"));
                        if (tt.isEmpty()) continue;
                        boolean d = Boolean.TRUE.equals(tm == null ? null : tm.get("is_direct"));
                        if (best == null || (d && !d0)) {
                            best = tt;
                            d0 = d;
                        }
                    }
                }
                if (best != null) {
                    tr.put(l, best);
                    direct[k] = d0;
                }
            }
            out.add(new Candidate(new Example(text, tr), direct));
        }
        return out;
    }

    /** Names that Tatoeba uses in very many sentences; such sentences make weaker examples. */
    private static final Set<String> NAMES = new HashSet<>(java.util.Arrays.asList(
            "tom", "mary", "john", "sami", "layla", "ken", "jack", "maria", "ziri", "yanni", "dan", "linda",
            "mennad", "baya", "rima", "skura", "fadil", "dania", "jim", "bob", "alice", "muiriel", "taninna",
            "mike", "jane", "bill", "kate", "lucy", "emily", "marika", "tatoeba"));

    private static Set<String> wordSet(String s) {
        Set<String> w = new HashSet<>();
        for (String x : s.toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) if (!x.isEmpty()) w.add(x);
        return w;
    }

    /**
     * Picks the best {@code max} examples. Good: both translations made by people, the translation uses
     * the expected meaning ({@code expected}: words of the lookup's translations), 4–9 words, a plain
     * statement, no recurring names. Very similar sentences are not shown twice.
     * The candidates' order (quality filter, then relevance) breaks ties.
     */
    static List<Example> select(List<Candidate> all, Lang src, Map<Lang, Set<String>> expected, int max) {
        return select(all, src, expected, max, false);
    }

    /**
     * As above; {@code only}: a meaning was chosen (Bank as نیمکت), so only sentences whose translation has
     * one of its words (bench, نیمکت) are shown — a sentence about the other meaning (money in the bank) is not.
     */
    static List<Example> select(List<Candidate> all, Lang src, Map<Lang, Set<String>> expected, int max, boolean only) {
        Lang[] targets = src.targets();
        List<Candidate> scored = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Candidate c : all) {
            String t = c.example.text;
            if (!seen.add(Text.key(t).replaceAll("[.!?]+$", ""))) continue;
            double s = 0;
            boolean of = false;
            for (int k = 0; k < 2; k++) {
                String tr = c.example.translations.get(targets[k]);
                if (tr == null) continue;
                s += c.direct[k] ? 3 : 1;
                Set<String> exp = expected == null ? null : expected.get(targets[k]);
                if (exp != null) {
                    Set<String> tw = wordSet(tr);
                    Set<String> forms = null;
                    for (String e : exp) {
                        boolean hit = has(tw, e) || (e.contains(" ") && tr.toLowerCase(Locale.ROOT).contains(e));
                        if (!hit) {
                            if (forms == null) forms = lemmas(tr, targets[k]);
                            hit = hasVerb(forms, e);
                        }
                        if (hit) {
                            s += 2;
                            of = true;
                            break;
                        }
                    }
                }
            }
            if (only && !of) continue;
            Set<String> ws = wordSet(t);
            int words = t.split(" ").length;
            if (words >= 4 && words <= 9) s += 1;
            if (t.endsWith(".")) s += 0.5;
            if (t.endsWith("!")) s -= 0.5;
            for (String n : NAMES) if (ws.contains(n)) {
                s -= 3;
                break;
            }
            c.score = s;
            int at = 0;
            while (at < scored.size() && scored.get(at).score >= s) at++;
            scored.add(at, c);
        }
        List<Example> out = new ArrayList<>();
        List<Set<String>> chosen = new ArrayList<>();
        for (Candidate c : scored) {
            if (out.size() >= max) break;
            Set<String> ws = wordSet(c.example.text);
            boolean similar = false;
            for (Set<String> o : chosen) {
                Set<String> inter = new HashSet<>(ws);
                inter.retainAll(o);
                Set<String> union = new HashSet<>(ws);
                union.addAll(o);
                if (!union.isEmpty() && inter.size() * 1.0 / union.size() >= 0.5) similar = true;
            }
            if (similar) continue;
            chosen.add(ws);
            out.add(c.example);
        }
        return out;
    }

    /**
     * A sentence's word is the expected word or a form of it: the word with an ending (bench → benches; Bank →
     * Bänke is not found, which only costs a sentence).
     */
    static boolean has(Set<String> words, String e) {
        if (words.contains(e)) return true;
        if (e.contains(" ") || e.length() < 4) return false;
        for (String w : words) if (w.startsWith(e) && w.length() - e.length() <= 3) return true;
        return false;
    }

    /**
     * A sentence's words with the base forms of its verbs, for {@link #hasVerb}: hits → hit, met → meet,
     * trifft/getroffen → treffen, می‌زند/زد/نزدم → زدن, کنند → کردن. Persian is unified, the rest lower case.
     */
    static Set<String> lemmas(String text, Lang lang) {
        Set<String> out = new HashSet<>();
        String t = lang == Lang.FA ? Text.unifyPersian(text) : text.toLowerCase(Locale.ROOT);
        for (String w : t.split("[^\\p{L}\\p{M}\\u200c]+")) {
            String x = w.replace("\u200c", "");
            if (x.isEmpty()) continue;
            out.add(x);
            if (lang == Lang.EN) {
                String b = EnglishVerbs.lemma(x);
                if (b != null) out.add(b);
            } else if (lang == Lang.DE) {
                for (String b : GermanVerbs.lemmas(x)) out.add(b.toLowerCase(Locale.ROOT));
            } else {
                String b = PersianVerbs.infinitiveOf(w);
                if (b == null) b = PersianVerbs.infinitiveOfBare(w);
                if (b != null) out.add(Text.unifyPersian(b));
            }
        }
        return out;
    }

    /**
     * Whether a sentence ({@code forms}: its {@link #lemmas}) has the expected word in any form of a verb: hit in
     * "He hits the ball", زدن in «او توپ را می‌زند», ملاقات کردن in «دیروز او را ملاقات کردم» (each word of a
     * compound verb, its verb in any form).
     */
    static boolean hasVerb(Set<String> forms, String e) {
        String x = Text.hasPersian(e) ? Text.unifyPersian(e).replace("\u200c", "") : e.toLowerCase(Locale.ROOT);
        if (x.isEmpty()) return false;
        for (String w : x.split(" ")) if (!w.isEmpty() && !forms.contains(w)) return false;
        return true;
    }

    /**
     * Words of the lookup's translations, by language, for {@link #select}. With a chosen meaning only its
     * own words (Bank as نیمکت: bench, نیمکت), not the other meanings' still listed after them.
     */
    static Map<Lang, Set<String>> expected(Lookup l) {
        Map<Lang, Set<String>> m = new java.util.EnumMap<>(Lang.class);
        if (l == null) return m;
        for (Lookup.Result r : l.results) {
            Set<String> s = new HashSet<>();
            String main = r.text.toLowerCase(Locale.ROOT);
            if (main.split(" ").length <= 3) s.add(main.startsWith("to ") ? main.substring(3) : main);
            if (!l.sense.isEmpty()) {
                m.put(r.lang, s);
                continue;
            }
            for (Lookup.Sense sense : r.senses) for (String t : sense.terms) {
                String x = t.toLowerCase(Locale.ROOT);
                s.add(x.startsWith("to ") ? x.substring(3) : x);
            }
            m.put(r.lang, s);
        }
        return m;
    }

    /**
     * Where the word appears in a sentence, as [start, end) pairs, for bold text. Case is ignored; for
     * German and English only whole words count.
     */
    static List<int[]> find(String text, String word) {
        List<int[]> out = new ArrayList<>();
        String w = Text.clean(word);
        if (w.isEmpty()) return out;
        boolean persian = Text.hasPersian(w);
        String t = persian ? Text.unifyPersian(text) : text.toLowerCase(Locale.ROOT);
        String needle = persian ? Text.unifyPersian(w) : w.toLowerCase(Locale.ROOT);
        int from = 0;
        while (true) {
            int i = t.indexOf(needle, from);
            if (i < 0) break;
            int end = i + needle.length();
            boolean ok = persian || ((i == 0 || !Character.isLetter(t.charAt(i - 1))) && (end >= t.length() || !Character.isLetter(t.charAt(end))));
            if (ok) out.add(new int[]{i, end});
            from = end;
        }
        return out;
    }
}
