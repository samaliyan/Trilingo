package io.github.samaliyan.trilingo;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Request addresses and answer parsing of the two free translation services. Pure Java.
 * Google Translate (the public endpoint used by browser extensions) gives the translation plus dictionary
 * meanings grouped by word type; MyMemory is the backup and gives one translation.
 */
final class Services {
    private Services() { }

    static final int GOOGLE = 0, MYMEMORY = 1;
    static final String[] NAMES = {"Google Translate", "MyMemory"};

    static final int MAX_SENSES = 5, MAX_TERMS = 8;

    /** What an answer's error says when it is no answer at all: a refusal, a pause kept because of one, a web page. */
    static final String REFUSED = "refused", PAUSE = "paused", SIGN_IN = "sign-in page";

    /** The service has had enough requests (or is still left alone for that): asking again makes it longer. */
    static boolean refused(IOException e) {
        String m = e == null ? null : e.getMessage();
        return paused(e) || REFUSED.equals(m) || "limit".equals(m) || "service: 429".equals(m) || "http 429".equals(m)
                || "http 403".equals(m) || "http 503".equals(m);
    }

    static boolean paused(IOException e) {
        return e != null && PAUSE.equals(e.getMessage());
    }

    /**
     * A web page with status 200 in place of an answer: the sign-in page of a hotel's or a train's network, which says
     * nothing about the service, or Google's page about unusual traffic, which is a refusal.
     */
    private static void noPage(String body) throws IOException {
        String s = body == null ? "" : body.trim();
        if (!s.startsWith("<")) return;
        String low = s.substring(0, Math.min(s.length(), 20_000)).toLowerCase(java.util.Locale.ROOT);
        throw new IOException(low.contains("unusual traffic") || low.contains("/sorry/") ? REFUSED : SIGN_IN);
    }

    /** One answer of a service: the translation and the language it detected (may be null). */
    /** One word of Google's dictionary: its kind, the words it translates back to (ruler, rule, ferule), its weight. */
    static final class Entry {
        final String pos, word;
        final List<String> back;
        final double score;

        Entry(String pos, String word, List<String> back, double score) {
            this.pos = pos == null ? "" : pos;
            this.word = word;
            this.back = back;
            this.score = score;
        }
    }

    static final class Answer {
        final Lookup.Result result;
        final String detected;
        final List<String> detectedCandidates;
        /** Google's spelling correction of the typed text ("Did you mean"), or "" when it looks right. */
        final String suggestion;
        /** Dictionary form of the typed word (habe → haben), or "". */
        String baseForm = "";
        /** Google explains the typed word in its own dictionary (English or German): a real word. */
        boolean defined;
        /** Google's dictionary words with the words they translate back to and how common they are (object form only). */
        final List<Entry> entries = new ArrayList<>();

        Answer(Lookup.Result result, String detected, List<String> candidates, String suggestion) {
            this.result = result;
            this.detected = detected;
            this.detectedCandidates = candidates;
            this.suggestion = suggestion == null ? "" : suggestion;
        }
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ Google

    /** @param sl source code or "auto" */
    static String googleUrl(String q, String sl, Lang tl) {
        // dt=md, for one word: its definitions, which only real words have (quokka), see WordCheck
        boolean word = q.trim().split("\\s+").length == 1;
        return "https://translate.googleapis.com/translate_a/single?client=gtx&dj=1" + (word ? "&dt=md" : "")
                + "&hl=en&ie=UTF-8&oe=UTF-8"
                + "&sl=" + sl + "&tl=" + tl.code + "&dt=t&dt=bd&dt=qc&q=" + enc(q);
    }

    /** Reads Google's answer; understands the object form (dj=1) and the older array form. */
    static Answer parseGoogle(String body, Lang target) throws IOException {
        noPage(body);
        Object root;
        try {
            root = Json.parse(body);
        } catch (IllegalArgumentException e) {
            throw new IOException("bad answer", e);
        }
        StringBuilder text = new StringBuilder();
        List<Lookup.Sense> senses = new ArrayList<>();
        String src = null, spell = null, base = null;
        List<String> cands = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        List<Object> definitions = null;
        // each dictionary group's base form, with the group's words
        List<String> groupBase = new ArrayList<>();
        List<List<String>> groupTerms = new ArrayList<>();

        Map<String, Object> m = Json.obj(root);
        if (m != null) {
            List<Object> sentences = Json.arr(m, "sentences");
            if (sentences != null) {
                for (Object so : sentences) {
                    String t = Json.str(Json.obj(so), "trans");
                    if (t != null) text.append(t);
                }
            }
            List<Object> dict = Json.arr(m, "dict");
            if (dict != null) {
                for (Object d : dict) {
                    Map<String, Object> dm = Json.obj(d);
                    // a group of the word as the first part of compounds (Hunde-: canine, Hör-: aural): not the word
                    if (combining(Json.str(dm, "base_form"))) continue;
                    List<String> terms = new ArrayList<>();
                    List<Object> ts = Json.arr(dm, "terms");
                    if (ts != null) for (Object t : ts) if (Json.str(t) != null) terms.add((String) t);
                    if (terms.isEmpty()) {
                        List<Object> es = Json.arr(dm, "entry");
                        if (es != null) for (Object e : es) {
                            String w = Json.str(Json.obj(e), "word");
                            if (w != null) terms.add(w);
                        }
                    }
                    addSense(senses, Json.str(dm, "pos"), terms);
                    List<Object> es = Json.arr(dm, "entry");
                    if (es != null) for (Object e : es) {
                        Map<String, Object> em = Json.obj(e);
                        String w = Json.str(em, "word");
                        if (w == null) continue;
                        List<String> back = new ArrayList<>();
                        List<Object> rs = Json.arr(em, "reverse_translation");
                        if (rs != null) for (Object r : rs) if (Json.str(r) != null) back.add((String) r);
                        entries.add(new Entry(Json.str(dm, "pos"), w, back, Json.num(em, "score", 0)));
                    }
                    String bf = baseForm(Json.str(dm, "base_form"));
                    if (bf != null && (base == null || "verb".equals(Json.str(dm, "pos")))) base = bf;
                    if (bf != null) {
                        groupBase.add(bf);
                        groupTerms.add(terms);
                    }
                }
            }
            src = Json.str(m, "src");
            definitions = Json.arr(m, "definitions");
            spell = Json.str(Json.obj(m, "spell"), "spell_res");
            List<Object> ls = Json.arr(Json.obj(m, "ld_result"), "srclangs");
            if (ls != null) for (Object l : ls) if (Json.str(l) != null) cands.add((String) l);
        } else {
            List<Object> a = Json.arr(root);
            if (a == null) throw new IOException("bad answer");
            List<Object> sentences = Json.arr(Json.at(a, 0));
            if (sentences != null) {
                for (Object so : sentences) {
                    String t = Json.str(Json.at(Json.arr(so), 0));
                    if (t != null) text.append(t);
                }
            }
            List<Object> dict = Json.arr(Json.at(a, 1));
            if (dict != null) {
                for (Object d : dict) {
                    List<Object> da = Json.arr(d);
                    if (combining(Json.str(Json.at(da, 3)))) continue;
                    List<String> terms = new ArrayList<>();
                    List<Object> ts = Json.arr(Json.at(da, 1));
                    if (ts != null) for (Object t : ts) if (Json.str(t) != null) terms.add((String) t);
                    addSense(senses, Json.str(Json.at(da, 0)), terms);
                    String bf = baseForm(Json.str(Json.at(da, 3)));
                    if (bf != null && (base == null || "verb".equals(Json.str(Json.at(da, 0))))) base = bf;
                    if (bf != null) {
                        groupBase.add(bf);
                        groupTerms.add(terms);
                    }
                }
            }
            src = Json.str(Json.at(a, 2));
            definitions = Json.arr(Json.at(a, 12));
            spell = Json.str(Json.at(Json.arr(Json.at(a, 7)), 1));
        }
        String t = text.toString().trim();
        // Nothing in it: the service read the text and has nothing for it ("empty answer": a name, a typo; not asked
        // again) only when the answer is a real one, which always names the language it read. Without that it is
        // an answer of 200 that is no translation ({}, an error object, an empty list): a failure for now, so
        // the word is asked again later and the phone's own translation is tried meanwhile.
        if (t.isEmpty() && senses.isEmpty()) throw new IOException(src != null && !src.isEmpty() ? "empty answer" : "bad answer");
        if (t.isEmpty()) t = senses.get(0).terms.get(0);
        // The base form of the group the translation itself is in: "gleiche" translated as "same" is a form of
        // the adjective gleich, not of the verb gleichen ("ich gleiche"), though the verb's group names one
        // too. Only when no group has the translation is a verb's base form preferred (habe → haben).
        search:
        for (int i = 0; i < groupBase.size(); i++) {
            for (String w : groupTerms.get(i)) {
                if (Text.clean(w).equalsIgnoreCase(Text.clean(t))) {
                    base = groupBase.get(i);
                    break search;
                }
            }
        }
        Answer ans = new Answer(new Lookup.Result(target, t, senses), src, cands, suggestion(spell));
        ans.baseForm = base == null ? "" : Text.clean(base);
        ans.defined = definitions != null && !definitions.isEmpty() && ("en".equals(src) || "de".equals(src));
        ans.entries.addAll(entries);
        return ans;
    }

    /** A base form that is the first part of compounds ("Hunde-"). */
    private static boolean combining(String bf) {
        return bf != null && bf.trim().endsWith("-");
    }

    /** A base form without the exclamation mark an interjection's has ("Danke!", "Oh!"); null for none. */
    private static String baseForm(String bf) {
        if (bf == null) return null;
        String b = bf.trim();
        while (b.endsWith("!")) b = b.substring(0, b.length() - 1).trim();
        return b.isEmpty() ? null : b;
    }

    /** Cleans Google's correction (it may carry <b>/<i> marks); "" when there is none. */
    static String suggestion(String spell) {
        if (spell == null) return "";
        String c = Text.clean(Text.unescapeHtml(spell.replaceAll("<[^>]*>", "")));
        return c.length() > Text.MAX_LEN ? "" : c;
    }

    private static void addSense(List<Lookup.Sense> senses, String pos, List<String> terms) {
        if (senses.size() >= MAX_SENSES) return;
        Set<String> seen = new LinkedHashSet<>();
        List<String> keep = new ArrayList<>();
        for (String t : terms) {
            String c = Text.clean(t);
            if (c.isEmpty() || !seen.add(c.toLowerCase(java.util.Locale.ROOT))) continue;
            keep.add(c);
            if (keep.size() >= MAX_TERMS) break;
        }
        if (!keep.isEmpty()) senses.add(new Lookup.Sense(pos == null ? "" : pos.trim(), keep));
    }

    // ------------------------------------------------------------------ MyMemory

    static String myMemoryUrl(String q, Lang sl, Lang tl) {
        return "https://api.mymemory.translated.net/get?q=" + enc(q) + "&langpair=" + sl.code + "%7C" + tl.code;
    }

    static Answer parseMyMemory(String body, Lang target) throws IOException {
        noPage(body);
        Map<String, Object> m;
        try {
            m = Json.obj(Json.parse(body));
        } catch (IllegalArgumentException e) {
            throw new IOException("bad answer", e);
        }
        if (m == null) throw new IOException("bad answer");
        Object st = m.get("responseStatus");
        String status = st instanceof Double ? String.valueOf(((Double) st).intValue()) : String.valueOf(st);
        String t = Text.unescapeHtml(Json.str(Json.obj(m, "responseData"), "translatedText"));
        // When the daily free limit is used up, the "translation" is a warning text (with status 200 or 429).
        if (t != null && t.startsWith("MYMEMORY WARNING")) throw new IOException("limit");
        if (t != null && t.startsWith("QUERY LENGTH LIMIT")) throw new IOException("too long");
        if (!"200".equals(status) || t == null || t.trim().isEmpty()) throw new IOException("service: " + status);
        return new Answer(new Lookup.Result(target, t.trim(), new ArrayList<>()), null, new ArrayList<>(), "");
    }
}
