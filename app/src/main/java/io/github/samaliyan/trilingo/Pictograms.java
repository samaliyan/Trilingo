package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pictures that show what a word means — above all actions (put on, eat, switch on) and qualities (beautiful),
 * which have no photo of their own. They come from ARASAAC (arasaac.org), a free collection of clear drawings
 * made for learning and communication; each has the words it shows and their kind (verb, noun, adjective).
 *
 * A drawing is used only when one of its own words is exactly the word asked for, of the same kind — "put on"
 * is not shown with "put on shoes" alone when a drawing of "dress · wear" exists; nothing is better than a wrong
 * picture. Drawings by Sergio Palao for ARASAAC, Government of Aragón, licence CC BY-NC-SA.
 */
final class Pictograms {
    /**
     * Kinds, as ARASAAC numbers them. It files adverbs (manchmal, immer, hier) with the adjectives as
     * "descriptive" words: {@link #ADVERB} is the same kind, named for what is asked.
     */
    static final int NOUN = 2, VERB = 3, ADJECTIVE = 4, ADVERB = 4;
    static final String SOURCE = "ARASAAC";

    /** Topics a learner's word should not open with (a word like "take off" also has such drawings). */
    private static final Set<String> AVOID = new HashSet<>(Arrays.asList("sexuality", "sex", "intimate hygiene",
            "underwear", "disruptive behavior", "violence", "drug", "drugs", "weapon"));

    private Pictograms() { }

    static String searchUrl(String english) {
        return searchUrl(Lang.EN, english);
    }

    /** ARASAAC has the words of its drawings in English, German and Persian. */
    static String searchUrl(Lang lang, String word) {
        try {
            return "https://api.arasaac.org/api/pictograms/" + lang.code + "/search/"
                    + java.net.URLEncoder.encode(word, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One drawing with its words in {@code lang}. */
    static String drawingUrl(Lang lang, int id) {
        return "https://api.arasaac.org/api/pictograms/" + lang.code + "/" + id;
    }

    /**
     * Whether a drawing's words in one language (the answer of {@link #drawingUrl}) agree with the words shown
     * in that language: one of them is a word shown (or "… again"), or it has no words there. False when the
     * answer is not a drawing, or the drawing is of a topic to avoid.
     */
    static boolean agrees(String json, List<String> shown) {
        Map<String, Object> p;
        try {
            p = Json.obj(Json.parse(json));
        } catch (RuntimeException e) {
            return false;
        }
        if (p == null || Json.num(p, "_id", -1) < 0) return false;
        if (Boolean.TRUE.equals(p.get("sex")) || Boolean.TRUE.equals(p.get("violence"))) return false;
        List<String> topics = new ArrayList<>(strings(Json.arr(p, "categories")));
        topics.addAll(strings(Json.arr(p, "tags")));
        for (String c : topics) if (AVOID.contains(norm(c))) return false;
        List<Object> kws = Json.arr(p, "keywords");
        if (kws == null || kws.isEmpty()) return true;
        for (Object k : kws) {
            String w = norm(Json.str(Json.obj(k), "keyword"));
            for (String t : shown) if (same(w, t) || same(w, t + " again")) return true;
        }
        return false;
    }

    static String imageUrl(int id) {
        return "https://static.arasaac.org/pictograms/" + id + "/" + id + "_500.png";
    }

    /**
     * The best drawing in a search answer for {@code term} of {@code kind}, or -1. {@code hint} (may be empty)
     * is what the meaning is about — "clothes" for "take off (clothes)": a drawing about it comes first.
     */
    static int best(String json, String term, int kind, String hint) {
        return best(json, term, kind, hint, null);
    }

    /**
     * As above; when {@code sense} is given (the word is ambiguous: "take off" chosen as "remove (clothes)"), the
     * drawing must also be of that meaning — one of its words is the meaning's word, or it is about the hint.
     */
    static int best(String json, String term, int kind, String hint, String sense) {
        return best(json, term, kind, hint, sense, null);
    }

    /** The drawings in a search answer that are of {@code term} of {@code kind} (not of a topic to avoid). */
    static Set<Integer> ids(String json, String term, int kind) {
        Set<Integer> out = new HashSet<>();
        List<Object> all;
        try {
            all = Json.arr(Json.parse(json));
        } catch (RuntimeException e) {
            return out;
        }
        if (all == null) return out;
        for (Object o : all) {
            int id = exact(Json.obj(o), norm(term), kind);
            if (id >= 0) out.add(id);
        }
        return out;
    }

    /** The drawing's number if it is of {@code t} (already normalised) of {@code kind}, else -1. */
    private static int exact(Map<String, Object> p, String t, int kind) {
        if (p == null || Boolean.TRUE.equals(p.get("sex")) || Boolean.TRUE.equals(p.get("violence"))) return -1;
        int id = (int) Json.num(p, "_id", -1);
        List<String> topics = new ArrayList<>(strings(Json.arr(p, "categories")));
        topics.addAll(strings(Json.arr(p, "tags")));
        for (String c : topics) if (AVOID.contains(norm(c))) return -1;
        List<Object> kws = Json.arr(p, "keywords");
        if (kws == null) return -1;
        for (Object k : kws) {
            Map<String, Object> kw = Json.obj(k);
            String w = norm(Json.str(kw, "keyword"));
            // "meet again" is a drawing of meeting: the same act, once more
            if ((same(w, t) || same(w, t + " again")) && (int) Json.num(kw, "type", -1) == kind) return id;
        }
        return -1;
    }

    /** A word that confirms a drawing, in its language, with a weight. */
    static final class Check {
        final Lang lang;
        final String word;
        final int weight;

        Check(Lang lang, String word, int weight) {
            this.lang = lang;
            this.word = word;
            this.weight = weight;
        }
    }

    static boolean has(List<Check> cs, Lang lang, String word) {
        for (Check c : cs) if (c.lang == lang && c.word.equals(word)) return true;
        return false;
    }

    /** Adds a check word (cleaned; "to wear" → wear) unless that word is there already. */
    static void add(List<Check> cs, Lang lang, String word, int weight) {
        String t = strip(word);
        if (t.isEmpty() || t.contains("(") || has(cs, lang, t)) return;
        cs.add(new Check(lang, t, weight));
    }

    static String strip(String s) {
        return norm(s).replaceFirst("^(zu|sich|to) ", "").replaceFirst("^(der|die|das|ein|eine) ", "");
    }

    static int best(String json, String term, int kind, String hint, String sense, Set<Integer> allowed) {
        return best(json, term, kind, hint, sense, allowed, null);
    }

    /** {@code confirmed}: how strongly each drawing is confirmed in other languages; the stronger first. */
    static int best(String json, String term, int kind, String hint, String sense, Set<Integer> allowed,
                    Map<Integer, Integer> confirmed) {
        List<Object> all;
        try {
            all = Json.arr(Json.parse(json));
        } catch (RuntimeException e) {
            return -1;
        }
        if (all == null) return -1;
        String t = norm(term), h = norm(hint);
        int bestId = -1, bestScore = -1;
        for (Object o : all) {
            Map<String, Object> p = Json.obj(o);
            if (p == null || Boolean.TRUE.equals(p.get("sex")) || Boolean.TRUE.equals(p.get("violence"))) continue;
            int id = (int) Json.num(p, "_id", -1);
            if (id < 0 || allowed != null && !allowed.contains(id)) continue;
            List<String> topics = new ArrayList<>(strings(Json.arr(p, "categories")));
            topics.addAll(strings(Json.arr(p, "tags")));
            boolean avoid = false;
            for (String c : topics) if (AVOID.contains(norm(c))) avoid = true;
            if (avoid) continue;
            int exact = -1;                       // the place of the asked word among the drawing's words
            List<String> words = new ArrayList<>();
            List<Object> kws = Json.arr(p, "keywords");
            if (kws == null) continue;
            for (Object k : kws) {
                Map<String, Object> kw = Json.obj(k);
                String w = norm(Json.str(kw, "keyword"));
                words.add(w);
                if (exact < 0 && same(w, t) && (int) Json.num(kw, "type", -1) == kind) exact = words.size() - 1;
            }
            if (exact < 0) continue;
            if (sense != null) {
                String head = norm(sense.replaceAll("\\(.*?\\)", " ")).replaceFirst("^to ", "");
                boolean of = words.contains(head);
                if (!h.isEmpty()) for (String c : topics) if (norm(c).contains(h)) of = true;
                if (!of) continue;
            }
            int conf = confirmed == null || !confirmed.containsKey(id) ? 0 : confirmed.get(id);
            if (confirmed != null) {
                // one weak confirmation (another meaning the service lists) only for the standard drawing of
                // the word ("usual verbs", "core vocabulary"): not anziehen as tightening a clamp
                boolean core = false;
                for (String c : topics) {
                    String n = norm(c);
                    if (n.equals("usual verbs") || n.startsWith("core vocabulary")) core = true;
                }
                if (conf < 2 && !(conf >= 1 && core)) continue;
            }
            int score = 10 + 4 * conf;
            // a drawing of several actions (bestellen · schicken · bitten: a request) is less clear than one of
            // this word alone (ordering in a restaurant)
            int others = 0;
            for (Object k : kws) {
                Map<String, Object> kw = Json.obj(k);
                String w = norm(Json.str(kw, "keyword"));
                if ((int) Json.num(kw, "type", -1) == kind && !w.contains(t) && !t.contains(w)) others++;
            }
            if (others >= 2) score -= 3;
            if (exact == 0) score += 3;                               // the drawing is mainly of this word
            if (!h.isEmpty()) {
                for (String c : topics) if (norm(c).contains(h)) { score += 6; break; }
                for (String w : words) if (!w.equals(t) && w.contains(h)) { score += 6; break; }
            }
            for (String c : topics) {
                String n = norm(c);
                if (n.equals("usual verbs") || n.startsWith("core vocabulary")) { score += 2; break; }
            }
            if (score > bestScore) {
                bestScore = score;
                bestId = id;
            }
        }
        return bestId;
    }

    /**
     * The English words to look for, best first: a chosen meaning ("take off" as "remove (clothes)" →
     * "remove clothes", "remove"), then the English word itself. At most three words each.
     */
    static List<String> terms(String sense, String english) {
        List<String> out = new ArrayList<>();
        if (sense != null && !sense.trim().isEmpty()) {
            String joined = norm(sense.replace("(", " ").replace(")", " "));
            String head = norm(sense.replaceAll("\\(.*?\\)", " "));
            add(out, joined);
            add(out, head);
        }
        String en = english == null ? "" : norm(english);
        add(out, en);
        // "get to know" is coming to know: its drawing is of knowing (a person)
        if (en.matches("get to [a-z]+")) add(out, en.substring(7));
        // پوشیدن comes back as "wearing", رانندگی as "driving": the verb itself (wear, drive, run)
        if (en.endsWith("ing") && en.length() > 5 && !en.contains(" ")) {
            String stem = en.substring(0, en.length() - 3);
            add(out, stem);
            add(out, stem + "e");
            int n = stem.length();
            if (n >= 3 && stem.charAt(n - 1) == stem.charAt(n - 2)) add(out, stem.substring(0, n - 1));
        }
        return out;
    }

    /** What a meaning is about: the words in brackets of "remove (clothes)"; "" when none. */
    static String hint(String sense) {
        if (sense == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\(([^)]*)\\)").matcher(sense);
        return m.find() ? norm(m.group(1)) : "";
    }

    private static void add(List<String> out, String t) {
        t = t.replaceFirst("^(to|the|a|an) ", "").trim();
        if (t.isEmpty() || t.split(" ").length > 3 || out.contains(t)) return;
        out.add(t);
    }

    private static List<String> strings(List<Object> l) {
        List<String> out = new ArrayList<>();
        if (l != null) for (Object o : l) if (o instanceof String) out.add((String) o);
        return out;
    }

    /**
     * The same word written another way: "hard-working" · "hardworking" · "hard working", Persian with or
     * without the half space (سخت‌کوش · سخت کوش · سختکوش) and with Arabic or Persian letters (ي/ی, ك/ک).
     */
    static boolean same(String a, String b) {
        return squash(a).equals(squash(b));
    }

    private static String squash(String s) {
        return norm(s).replace('\u064A', '\u06CC').replace('\u0649', '\u06CC').replace('\u0643', '\u06A9')
                .replaceAll("[\\s\\-\u200c\u200d_]", "");
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
