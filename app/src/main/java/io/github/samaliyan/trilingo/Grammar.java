package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Grammar lessons for English and German, levels A1–C1, explained in Persian, English and German.
 * Lessons are plain text files in assets/grammar (format below); this class reads, checks and
 * searches them. Pure Java.
 *
 * <pre>
 * === de-separable-verbs          lesson id (unique; "en-" or "de-" = the language it teaches)
 * level: A1                       A1 A2 B1 B2 C1
 * cat: verbs                      see {@link #CATEGORIES}
 * title.fa: …   title.en: …   title.de: …
 * keys: fernsehen, trennbar, …    extra search words (any language)
 * words: fernsehen, anrufen …     words that link a looked-up word to this lesson (exact)
 * tags: de-sep-verb               word kinds that link to this lesson (see {@link #tagsFor})
 * see: de-word-order              related lessons
 * --- fa | --- en | --- de        explanation: paragraphs (blank line between), "• " bullets
 * --- table                       rows "a | b | c", the first row is the header; a lesson may have several
 *                                 tables (another "--- table"): the first is the one exercises use
 * --- examples                    rows "sentence | Persian | English (German lessons) or German (English lessons)"
 *                                 the sentence may mark its key part with asterisks: "Ich sehe heute *fern*."
 * --- summary.fa | .en | .de      the lesson in short: 2–4 lines, each starting with "• " (optional)
 * </pre>
 * The asterisks are taken out when the lessons are read ({@link Lesson#examples} and {@link Lesson#table} have
 * the plain text used everywhere: speech, search, exercises); {@link #highlights} and {@link #marks} give the
 * marked parts ({@link Lesson#marked}, {@link Lesson#markedTable} keep the text as written). Table cells may be
 * marked the same way.
 */
final class Grammar {
    static final String[] LEVELS = {"A1", "A2", "B1", "B2", "C1"};
    static final String[] CATEGORIES = {"verbs", "tenses", "nouns", "articles", "cases", "pronouns", "adjectives",
            "adverbs", "prepositions", "sentences", "questions", "conditionals", "passive", "other"};

    /** Explanation languages, in the order they are offered. */
    static final Lang[] EXPLAIN = {Lang.FA, Lang.EN, Lang.DE};

    private static final Set<String> PARTICLES = new LinkedHashSet<>(Arrays.asList("up", "down", "out", "off", "on", "in",
            "away", "back", "over", "around", "round", "through", "along", "after", "into", "about", "across", "forward", "by", "apart"));

    static final class Lesson {
        String id, level = "", cat = "";
        Lang lang;                                     // the language the lesson teaches
        final Map<Lang, String> title = new EnumMap<>(Lang.class);
        final Map<Lang, List<String>> body = new EnumMap<>(Lang.class);
        /** The lesson in short, per explanation language: lines starting with "• " (none when the lesson has no summary). */
        final Map<Lang, List<String>> summary = new EnumMap<>(Lang.class);
        final List<String> keys = new ArrayList<>(), words = new ArrayList<>(), tags = new ArrayList<>(), see = new ArrayList<>();
        final List<String[]> table = new ArrayList<>(), examples = new ArrayList<>();
        /** Each example's sentence as written, with its "*key part*" marks (examples has them taken out). */
        final List<String> marked = new ArrayList<>();
        /** Each table row as written, with its "*key part*" marks ({@link #table} has them taken out). */
        final List<String[]> markedTable = new ArrayList<>();
        /** Every table of the lesson in order, plain and as written: the first is {@link #table} / {@link #markedTable}. */
        final List<List<String[]>> tables = new ArrayList<>(), markedTables = new ArrayList<>();
        /** Its wrong sentences, other right answers and hints ({@link #practice}). */
        PracticeData.Extra practice = PracticeData.NONE;
        int order;                                     // position in its file (lessons keep the author's order)

        String title(Lang l) {
            String t = title.get(l);
            return t != null ? t : title.get(Lang.EN);
        }

        List<String> body(Lang l) {
            List<String> b = body.get(l);
            return b != null ? b : body.get(Lang.EN);
        }

        /** The summary lines in {@code l}, else in English, else in Persian; empty when the lesson has none. */
        List<String> summary(Lang l) {
            List<String> s = summary.get(l);
            if (s == null || s.isEmpty()) s = summary.get(Lang.EN);
            if (s == null || s.isEmpty()) s = summary.get(Lang.FA);
            return s == null ? Collections.emptyList() : s;
        }

        int levelIndex() {
            return Arrays.asList(LEVELS).indexOf(level);
        }
    }

    private final List<Lesson> lessons = new ArrayList<>();
    private final Map<String, Lesson> byId = new HashMap<>();

    Grammar(List<Lesson> all) {
        for (Lesson l : all) {
            lessons.add(l);
            byId.put(l.id, l);
        }
        lessons.sort((a, b) -> {
            int c = a.lang.compareTo(b.lang);
            if (c != 0) return c;
            c = Integer.compare(a.levelIndex(), b.levelIndex());
            return c != 0 ? c : Integer.compare(a.order, b.order);
        });
    }

    /** Gives the lessons what their exercises need besides the text ({@link PracticeData#parse}). */
    Grammar practice(Map<String, PracticeData.Extra> data) {
        for (Map.Entry<String, PracticeData.Extra> e : data.entrySet()) {
            Lesson l = byId.get(e.getKey());
            if (l != null) l.practice = e.getValue();
        }
        return this;
    }

    List<Lesson> all() {
        return Collections.unmodifiableList(lessons);
    }

    List<Lesson> of(Lang lang) {
        List<Lesson> out = new ArrayList<>();
        for (Lesson l : lessons) if (l.lang == lang) out.add(l);
        return out;
    }

    Lesson get(String id) {
        return byId.get(id);
    }

    // ------------------------------------------------------------------ reading

    static List<Lesson> parse(InputStream in, int orderStart) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) lines.add(line);
        }
        return parse(lines, orderStart);
    }

    static List<Lesson> parse(List<String> lines, int orderStart) {
        List<Lesson> out = new ArrayList<>();
        Lesson cur = null;
        String section = null;
        StringBuilder para = new StringBuilder();
        for (String raw : lines) {
            String line = raw.replace("\r", "");
            if (line.startsWith("=== ")) {
                if (cur != null) flush(cur, section, para);
                cur = new Lesson();
                cur.id = line.substring(4).trim();
                cur.lang = cur.id.startsWith("de-") ? Lang.DE : Lang.EN;
                cur.order = orderStart + out.size();
                out.add(cur);
                section = null;
                continue;
            }
            if (cur == null || line.startsWith("#")) continue;
            if (line.startsWith("--- ")) {
                flush(cur, section, para);
                section = line.substring(4).trim();
                if (section.equals("table")) {
                    if (cur.tables.isEmpty()) {
                        cur.tables.add(cur.table);
                        cur.markedTables.add(cur.markedTable);
                    } else if (!cur.tables.get(cur.tables.size() - 1).isEmpty()) {
                        cur.tables.add(new ArrayList<>());
                        cur.markedTables.add(new ArrayList<>());
                    }
                }
                continue;
            }
            if (section == null) {
                int c = line.indexOf(':');
                if (c < 0) continue;
                String k = line.substring(0, c).trim(), v = line.substring(c + 1).trim();
                switch (k) {
                    case "level": cur.level = v; break;
                    case "cat": cur.cat = v; break;
                    case "title.fa": cur.title.put(Lang.FA, v); break;
                    case "title.en": cur.title.put(Lang.EN, v); break;
                    case "title.de": cur.title.put(Lang.DE, v); break;
                    case "keys": cur.keys.addAll(list(v)); break;
                    case "words": for (String w : list(v)) cur.words.add(w.toLowerCase(Locale.ROOT)); break;
                    case "tags": cur.tags.addAll(list(v)); break;
                    case "see": cur.see.addAll(list(v)); break;
                    default: break;
                }
                continue;
            }
            if (section.startsWith("summary.")) {
                Lang sl = Lang.of(section.substring(8));
                String t = line.trim();
                if (sl == null || t.isEmpty()) continue;
                List<String> sum = cur.summary.computeIfAbsent(sl, k -> new ArrayList<>());
                if (t.startsWith("•") || sum.isEmpty()) sum.add(t);
                else sum.set(sum.size() - 1, sum.get(sum.size() - 1) + " " + t);    // a line that goes on
                continue;
            }
            switch (section) {
                case "table":
                    if (!line.trim().isEmpty()) {
                        String[] c = cells(line);
                        if (cur.tables.isEmpty()) {          // rows before any "--- table" line cannot happen; be safe
                            cur.tables.add(cur.table);
                            cur.markedTables.add(cur.markedTable);
                        }
                        cur.markedTables.get(cur.markedTables.size() - 1).add(c.clone());
                        for (int i = 0; i < c.length; i++) c[i] = stripMarks(c[i]);
                        cur.tables.get(cur.tables.size() - 1).add(c);
                    }
                    break;
                case "examples":
                    if (!line.trim().isEmpty()) {
                        String[] c = cells(line);
                        cur.marked.add(c[0]);
                        for (int i = 0; i < c.length; i++) c[i] = stripMarks(c[i]);
                        cur.examples.add(c);
                    }
                    break;
                default:
                    if (line.trim().isEmpty()) flush(cur, section, para);
                    else if (line.trim().startsWith("•")) {
                        flush(cur, section, para);
                        para.append(line.trim());
                        flush(cur, section, para);
                    } else {
                        if (para.length() > 0) para.append(' ');
                        para.append(line.trim());
                    }
            }
        }
        if (cur != null) flush(cur, section, para);
        return out;
    }

    private static void flush(Lesson l, String section, StringBuilder para) {
        if (para.length() == 0) return;
        Lang lang = section == null ? null : Lang.of(section);
        if (lang != null) l.body.computeIfAbsent(lang, k -> new ArrayList<>()).add(para.toString());
        para.setLength(0);
    }

    private static List<String> list(String v) {
        List<String> out = new ArrayList<>();
        for (String s : v.split(",")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    private static String[] cells(String line) {
        String[] c = line.split("\\|", -1);
        for (int i = 0; i < c.length; i++) c[i] = c[i].trim();
        return c;
    }

    /** Problems in the lessons (missing texts, broken links, duplicate ids); empty when all is well. */
    List<String> problems() {
        List<String> p = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (Lesson l : lessons) {
            if (!ids.add(l.id)) p.add(l.id + ": duplicate id");
            if (l.levelIndex() < 0) p.add(l.id + ": level " + l.level);
            if (!Arrays.asList(CATEGORIES).contains(l.cat)) p.add(l.id + ": category " + l.cat);
            for (Lang e : EXPLAIN) {
                if (l.title.get(e) == null || l.title.get(e).isEmpty()) p.add(l.id + ": no title." + e.code);
                if (l.body.get(e) == null || l.body.get(e).isEmpty()) p.add(l.id + ": no text " + e.code);
            }
            if (l.examples.size() < 3) p.add(l.id + ": fewer than 3 examples");
            for (String[] ex : l.examples) if (ex.length != 3 || ex[0].isEmpty() || ex[1].isEmpty() || ex[2].isEmpty())
                p.add(l.id + ": example needs 3 parts: " + String.join(" | ", ex));
            for (String m : l.marked) if (!marksOk(m)) p.add(l.id + ": unpaired * in example: " + m);
            for (List<String[]> mt : l.markedTables)
                for (String[] row : mt) for (String m : row) if (!marksOk(m)) p.add(l.id + ": unpaired * in table: " + m);
            for (List<String[]> t : l.tables) {
                if (t.size() < 2) p.add(l.id + ": a table needs a header and a row");
                int cols = t.isEmpty() ? 0 : t.get(0).length;
                for (String[] row : t) if (row.length != cols) p.add(l.id + ": table row has " + row.length + " cells, header " + cols);
            }
            for (String s : l.see) if (!byId.containsKey(s)) p.add(l.id + ": see unknown lesson " + s);
            if (!l.summary.isEmpty()) for (Lang e : EXPLAIN) {
                List<String> sum = l.summary.get(e);
                if (sum == null || sum.isEmpty()) p.add(l.id + ": no summary." + e.code);
                else {
                    if (sum.size() > 6) p.add(l.id + ": summary." + e.code + " has " + sum.size() + " lines");
                    for (String x : sum) if (!x.startsWith("•")) p.add(l.id + ": summary line without •: " + x);
                }
            }
        }
        return p;
    }

    // ------------------------------------------------------------------ word kinds

    /**
     * Kinds of a word that lessons can be about: "de-noun", "de-verb", "de-sep-verb", "de-insep-verb",
     * "de-reflexive", "de-modal", "de-strong-verb", "en-verb", "en-irregular-verb", "en-phrasal".
     */
    static Set<String> tagsFor(String word, Lang lang, Nouns nouns, Words list) {
        Set<String> tags = new LinkedHashSet<>();
        String w = Text.clean(word);
        if (w.isEmpty()) return tags;
        if (lang == Lang.DE) {
            String lw = w.toLowerCase(Locale.GERMAN);
            String inf = GermanVerbs.analyze(lw) != null ? lw : GermanVerbs.isKnownForm(lw) ? GermanVerbs.lemma(lw) : null;
            boolean nounFirst = Character.isUpperCase(w.charAt(0));
            if (inf != null && !nounFirst) {
                GermanVerbs.Parts p = GermanVerbs.analyze(inf);
                if (p != null && (list == null || list.known(p.reflexive ? p.full : inf) || GermanVerbs.isIrregular(p.base) || p.reflexive)) {
                    tags.add("de-verb");
                    if (!p.sep.isEmpty()) tags.add("de-sep-verb");
                    if (!p.insep.isEmpty()) tags.add("de-insep-verb");
                    if (p.reflexive) tags.add("de-reflexive");
                    if (Arrays.asList("können", "dürfen", "müssen", "sollen", "wollen", "mögen").contains(p.base)) tags.add("de-modal");
                    else if (GermanVerbs.isIrregular(p.base)) tags.add("de-strong-verb");
                }
            }
            if (nouns != null && !w.contains(" ") && (nounFirst || !tags.contains("de-verb")) && nouns.lookup(w) != null
                    && (nounFirst || list == null || !list.known(lw) || Character.isUpperCase(list.canonical(lw).charAt(0))))
                tags.add("de-noun");
        } else if (lang == Lang.EN) {
            String v = EnglishVerbs.clean(w);
            if (v != null) {
                String base = v.contains(" ") ? v : EnglishVerbs.lemma(v);
                if (base != null && EnglishVerbs.isIrregular(base.split(" ")[0])) {
                    tags.add("en-verb");
                    tags.add("en-irregular-verb");
                }
                String[] p = v.split(" ");
                if (p.length >= 2 && p.length <= 3 && PARTICLES.contains(p[1])) tags.add("en-phrasal");
            }
        }
        return tags;
    }

    /**
     * Lessons about a word: lessons that list it in "words", then lessons about its kind ("tags").
     * {@code lang} is the word's language; only lessons teaching that language are returned.
     */
    List<Lesson> about(String word, Lang lang, Set<String> tags, int max) {
        List<Lesson> out = new ArrayList<>();
        String w = Text.clean(word).toLowerCase(Locale.ROOT);
        if (w.isEmpty() || lang == Lang.FA) return out;
        Set<String> parts = new LinkedHashSet<>(Arrays.asList(w.split("[^\\p{L}]+")));
        for (Lesson l : lessons) {
            if (l.lang != lang) continue;
            for (String x : l.words) if (x.equals(w) || (x.indexOf(' ') < 0 && parts.contains(x))) {
                out.add(l);
                break;
            }
        }
        // then lessons about the word's kind; the rarer the kind, the more specific the lesson (separable verbs before verbs)
        Map<String, Integer> used = new HashMap<>();
        for (Lesson l : lessons) for (String t : l.tags) used.merge(t, 1, Integer::sum);
        List<Lesson> byKind = new ArrayList<>();
        Map<Lesson, Integer> rank = new HashMap<>();
        for (Lesson l : lessons) {
            if (l.lang != lang || out.contains(l)) continue;
            int best = Integer.MAX_VALUE;
            for (String t : l.tags) if (tags.contains(t)) best = Math.min(best, used.get(t));
            if (best == Integer.MAX_VALUE) continue;
            byKind.add(l);
            rank.put(l, best);
        }
        byKind.sort((x, y) -> Integer.compare(rank.get(x), rank.get(y)));
        out.addAll(byKind);
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /**
     * Lessons for a looked-up word: about the typed word first (if it is English or German), then about
     * its German or English translation. {@code verbs} is {@link Verbs#of(Lookup)}: it tells which words are verbs.
     */
    List<Lesson> forLookup(Lookup l, Map<Lang, String> verbs, Nouns nouns, Words de, Words en, int max) {
        List<Lesson> out = new ArrayList<>();
        List<Lang> order = new ArrayList<>();
        order.add(l.source);
        for (Lang x : new Lang[]{Lang.DE, Lang.EN}) if (!order.contains(x)) order.add(x);
        for (Lang lang : order) {
            if (lang == Lang.FA) continue;
            String word = null;
            if (lang == l.source) word = l.query;
            else for (Lookup.Result r : l.results) if (r.lang == lang) { word = r.text; break; }
            if (word == null || Text.clean(word).isEmpty() || Text.clean(word).split(" ").length > 3) continue;
            Words list = lang == Lang.DE ? de : en;
            Set<String> tags = tagsFor(word, lang, nouns, list);
            String verb = verbs == null ? null : verbs.get(lang);
            if (verb != null) {
                tags.add(lang == Lang.DE ? "de-verb" : "en-verb");
                tags.addAll(tagsFor(verb, lang, nouns, list));
                if (lang == Lang.DE) tags.remove("de-noun");
            }
            if (lang != l.source) {                     // a translation: only its specific lessons, not every verb lesson
                tags.remove("de-verb");
                tags.remove("en-verb");
            }
            for (Lesson x : about(word, lang, tags, max)) if (!out.contains(x)) out.add(x);
            if (verb != null && !verb.equalsIgnoreCase(Text.clean(word)))
                for (Lesson x : about(verb, lang, tags, max)) if (!out.contains(x)) out.add(x);
        }
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    // ------------------------------------------------------------------ search

    /**
     * Text as the search compares it: lower case, German umlauts folded (ä → a), Arabic ي / ك as Persian ی / ک,
     * Persian short vowels and the half-space dropped, punctuation (؟ ? ، , « » …) as spaces, single spaces.
     */
    static String norm(String s) {
        String t = Words.fold(Lang.DE, Text.unifyPersian(Text.clean(s)));
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= 0x064B && c <= 0x0652 || c == 0x0670 || c == 0x0640) continue;       // ِ  ُ  َ  ّ  ـ
            if (c == 0x200C || c == 0x200F || c == 0x200E) b.append(' ');                   // half-space, marks
            else if (Character.isLetterOrDigit(c) || c == '\'' || c == '-' || c == '+') b.append(c);
            else b.append(' ');
        }
        return b.toString().trim().replaceAll(" +", " ");
    }

    /**
     * Words of a typed question that say nothing about the topic ("کی از sein استفاده کنم؟" → "sein"):
     * question words, "use", "difference", "between", "and", "or", "in German" …
     */
    static final Set<String> QUESTION_WORDS = new LinkedHashSet<>(Arrays.asList("کی", "چه", "چطور", "چطوری", "چگونه", "از",
            "استفاده", "کنم", "کنیم", "کنیم", "کرد", "کرد", "فرق", "تفاوت", "بین", "و", "یا", "در", "آلمانی", "المانی", "انگلیسی",
            "را", "رو", "با", "به", "می", "چی", "چیه", "چیست", "کدوم", "کدام", "است", "هست", "یعنی", "برای", "این", "اون", "آن",
            "که", "شود", "میشه", "میشود", "بگم", "بگویم", "باید", "بکار", "کار", "ببرم", "میبرم", "معنی", "معنای", "زبان", "توی",
            "داره", "دارد", "ها", "های", "هم", "اگه", "اصلا", "اصلاً", "لطفا", "لطفاً", "دقیقا", "دقیقاً", "مورد", "درباره",
            "کجا", "کنه", "کند", "بزنم", "بنویسم", "نوشت", "گفت", "میگن", "میگیم"));

    /** The words of a search that tell its topic: {@link #norm}ed, without {@link #QUESTION_WORDS}. */
    static List<String> topicWords(String query) {
        List<String> out = new ArrayList<>();
        for (String w : norm(query).split(" ")) if (!w.isEmpty() && !QUESTION_WORDS.contains(w)) out.add(w);
        return out;
    }

    /**
     * Lessons for what was typed in the grammar search: a topic in any of the three languages
     * ("separable", "trennbar", "جداشدنی"), a word ("fernsehen" → separable verbs), or a question in Persian
     * ("کی از sein استفاده کنم؟", "فرق wenn و als"): its question words are left out and the rest is
     * matched against the lessons' search keys, titles and words, a key that is the same question first.
     * Best first; empty for an empty query.
     */
    List<Lesson> search(String query, Nouns nouns, Words de, Words en) {
        String full = norm(query);
        List<Lesson> out = new ArrayList<>();
        if (full.isEmpty()) return out;
        List<String> topic = topicWords(query);
        boolean question = !topic.isEmpty() && topic.size() < full.split(" ").length;
        String q = question ? String.join(" ", topic) : full;
        Set<String> fullWords = new LinkedHashSet<>(Arrays.asList(full.split(" ")));
        String[] terms = q.split(" ");
        Map<Lesson, Integer> score = new HashMap<>();
        for (Lesson l : lessons) {
            int s = 0;
            for (Lang e : EXPLAIN) {
                String t = norm(l.title(e));
                if (t.equals(q)) s += 40;
                else if (t.startsWith(q)) s += 25;
                else if (t.contains(q)) s += 18;
            }
            for (String k : l.keys) {
                String nk = norm(k);
                if (nk.equals(q) || nk.equals(full)) s += 30;
                else if (nk.startsWith(q) && q.length() >= 3) s += 14;
                else if (nk.contains(q) && q.length() >= 4) s += 8;
                // a key that is (almost) the same question, about the same words: "کی از sein استفاده کنم"
                // (not "کی از Dativ استفاده کنم", which only shares the question words)
                String[] kw = nk.split(" ");
                if (question && kw.length >= 2) {
                    Set<String> keyWords = new LinkedHashSet<>(Arrays.asList(kw));
                    int common = 0;
                    boolean sameTopic = false, otherTopic = false;
                    for (String w : keyWords) {
                        if (fullWords.contains(w)) common++;
                        if (!QUESTION_WORDS.contains(w)) {
                            if (fullWords.contains(w)) sameTopic = true;
                            else otherTopic = true;
                        }
                    }
                    int union = keyWords.size() + fullWords.size() - common;
                    if (sameTopic && !otherTopic && common * 10 >= union * 6) s += 100 + 150 * common / union;   // stronger than any one word
                }
            }
            for (String x : l.words) if (norm(x).equals(q)) s += 30;
            int hit = 0;                                   // every term somewhere in titles / keys
            for (String term : terms) {
                if (term.length() < 2) continue;
                boolean found = false;
                for (Lang e : EXPLAIN) found |= norm(l.title(e)).contains(term);
                for (String k : l.keys) found |= norm(k).contains(term);
                if (found) hit++;
            }
            if (terms.length > 1 && hit == terms.length) s += 12;
            if (question) s += topicScore(l, topic);
            if (s == 0 && q.length() >= 3) {               // the word appears in an example sentence
                for (String[] ex : l.examples) {
                    for (String part : norm(ex[0]).split("[^\\p{L}]+")) if (part.equals(q)) {
                        s += 3;
                        break;
                    }
                    if (s > 0) break;
                }
            }
            if (s > 0) score.put(l, s);
        }
        // a word: the lessons about its kind (fernsehen → separable verbs)
        if (terms.length <= 2) {
            String word = question ? q : query;
            for (Lang lang : new Lang[]{Lang.DE, Lang.EN}) {
                Set<String> tags = tagsFor(word, lang, nouns, lang == Lang.DE ? de : en);
                for (Lesson l : about(word, lang, tags, 6)) score.merge(l, question ? 6 : 20, Integer::sum);
            }
        }
        out.addAll(score.keySet());
        out.sort((a, b) -> {
            int c = Integer.compare(score.get(b), score.get(a));
            if (c != 0) return c;
            c = Integer.compare(a.levelIndex(), b.levelIndex());
            return c != 0 ? c : Integer.compare(a.order, b.order);
        });
        return out;
    }

    /**
     * How well the topic words of a question match a lesson, word by word (whole words, not parts of words):
     * a search key that is the word, a word of a title or a key, a word of the lesson's "words"; more when
     * every topic word matches.
     */
    private static int topicScore(Lesson l, List<String> topic) {
        int s = 0, matched = 0;
        Set<String> titleWords = new java.util.HashSet<>(), keyWords = new java.util.HashSet<>(), keys = new java.util.HashSet<>(), words = new java.util.HashSet<>();
        for (Lang e : EXPLAIN) titleWords.addAll(Arrays.asList(norm(l.title(e)).split(" ")));
        for (String k : l.keys) {
            String nk = norm(k);
            keys.add(nk);
            keyWords.addAll(Arrays.asList(nk.split(" ")));
        }
        for (String w : l.words) words.add(norm(w));
        for (String t : topic) {
            int m = 0;
            if (keys.contains(t)) m += 10;
            if (titleWords.contains(t)) m += 6;
            if (keyWords.contains(t)) m += 5;
            if (words.contains(t)) m += 6;
            if (m > 0) matched++;
            s += m;
        }
        if (topic.size() > 1 && matched == topic.size()) s += 10;
        return s;
    }

    /** The title of the summary card: "In short", «خلاصه», "Kurz gesagt". */
    static String summaryTitle(Lang in) {
        return in == Lang.FA ? "خلاصه" : in == Lang.DE ? "Kurz gesagt" : "In short";
    }

    // ------------------------------------------------------------------ Persian text with Latin words

    private static final char LRI = (char) 0x2066, PDI = (char) 0x2069;

    /**
     * Persian text with German or English inside: each Latin run ("Ich sehe jeden Abend fern.") is wrapped in a
     * left-to-right isolate, so its punctuation stays where it belongs instead of jumping to the other side.
     * Brackets are left outside the runs so they still pair up with the Persian text around them.
     */
    static String isolateLatin(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (!isLatinLetter(c)) {
                b.append(c);
                i++;
                continue;
            }
            int j = i, lastStrong = i;
            while (j < n && (isLatinLetter(s.charAt(j)) || inRun(s.charAt(j)))) {
                if (isLatinLetter(s.charAt(j)) || Character.isDigit(s.charAt(j))) lastStrong = j;
                j++;
            }
            int end = lastStrong + 1;                  // closing punctuation of the run: . ! ? … right after it
            while (end < j && ".!?…".indexOf(s.charAt(end)) >= 0) end++;
            b.append(LRI).append(s, i, end).append(PDI);
            i = end;
        }
        return b.toString();
    }

    private static boolean isLatinLetter(char c) {
        return Character.isLetter(c) && Character.UnicodeBlock.of(c) != Character.UnicodeBlock.ARABIC
                && Character.UnicodeBlock.of(c) != Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A
                && Character.UnicodeBlock.of(c) != Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B;
    }

    private static boolean inRun(char c) {
        return c == ' ' || Character.isDigit(c) || "'’.,!?…-/+=→·&*\"„“".indexOf(c) >= 0;
    }

    // ------------------------------------------------------------------ marked key parts of examples

    /** {@code s} without the "*" marks. */
    static String stripMarks(String s) {
        return s == null ? null : s.replace("*", "");
    }

    /** True when the marks pair up and each marks something ("*fern*", not "*fern" or "**"). */
    static boolean marksOk(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '*') n++;
        return n % 2 == 0 && !s.contains("**");
    }

    /** The parts marked "*…*" in {@code marked}, as {start, end} in the sentence without the marks. */
    static List<int[]> marks(String marked) {
        List<int[]> out = new ArrayList<>();
        if (marked == null || !marksOk(marked)) return out;
        int plain = 0, start = -1;
        for (int i = 0; i < marked.length(); i++) {
            if (marked.charAt(i) == '*') {
                if (start < 0) {
                    start = plain;
                } else {
                    if (plain > start) out.add(new int[]{start, plain});
                    start = -1;
                }
            } else {
                plain++;
            }
        }
        return out;
    }

    /**
     * The parts of example {@code i} to highlight: its "*…*" marks, or else the words of the lesson's "words"
     * list that the sentence contains (whole words, any case). {start, end} in {@code examples.get(i)[0]}.
     */
    static List<int[]> highlights(Lesson l, int i) {
        if (i < 0 || i >= l.examples.size()) return new ArrayList<>();
        List<int[]> m = i < l.marked.size() ? marks(l.marked.get(i)) : new ArrayList<>();
        return m.isEmpty() ? wordSpans(l.examples.get(i)[0], l.words) : m;
    }

    /** Highlights for any sentence of a lesson: an example's own, or the lesson's words in it. */
    static List<int[]> highlights(Lesson l, String sentence) {
        for (int i = 0; i < l.examples.size(); i++) if (l.examples.get(i)[0].equals(sentence)) return highlights(l, i);
        return wordSpans(sentence, l.words);
    }

    /** Where the words (or word groups) of {@code words} stand in {@code text}: whole words only, any case. */
    static List<int[]> wordSpans(String text, java.util.Collection<String> words) {
        List<int[]> out = new ArrayList<>();
        if (text == null || words == null) return out;
        String low = text.toLowerCase(Locale.ROOT);
        if (low.length() != text.length()) return out;      // (lower case changed the length: no safe positions)
        for (String w : words) {
            if (w == null || w.isEmpty()) continue;
            String lw = w.toLowerCase(Locale.ROOT);
            for (int at = low.indexOf(lw); at >= 0; at = low.indexOf(lw, at + 1)) {
                int end = at + lw.length();
                boolean startOk = at == 0 || !Character.isLetter(low.charAt(at - 1));
                boolean endOk = end == low.length() || !Character.isLetter(low.charAt(end));
                if (!startOk || !endOk) continue;
                boolean overlaps = false;
                for (int[] o : out) if (at < o[1] && end > o[0]) overlaps = true;
                if (!overlaps) out.add(new int[]{at, end});
            }
        }
        out.sort((a, b) -> Integer.compare(a[0], b[0]));
        return out;
    }

    // ------------------------------------------------------------------ German / English sentences in Persian text

    /** A piece of a paragraph: Persian text, or a German/English sentence to show on a left-to-right line of its own. */
    static final class Piece {
        final String text;
        final boolean latin;

        Piece(String text, boolean latin) {
            this.text = text;
            this.latin = latin;
        }
    }

    /**
     * A Persian paragraph cut where a German or English example follows a colon ("…: Ich sehe jeden Abend
     * fern. …", "…: der Computer، der Bus، das Taxi"): the example becomes a piece of its own, so it can stand on
     * its own left-to-right line. A list may carry Persian glosses in brackets ("Guten Morgen (صبح)") and the words
     * و، یا، نه، ولی between its German. Every character is kept: the pieces joined give the paragraph again. A
     * paragraph without such an example is one piece.
     */
    static List<Piece> latinPieces(String para) {
        List<Piece> out = new ArrayList<>();
        int from = 0, i = 0, depth = 0, n = para.length();
        while (i < n) {
            char c = para.charAt(i);
            if (c == '(' || c == '«') depth++;
            else if ((c == ')' || c == '»') && depth > 0) depth--;
            if (c != ':' || depth > 0) {
                i++;
                continue;
            }
            int s = i + 1;
            while (s < n && para.charAt(s) == ' ') s++;
            int end = exampleEnd(para, s);
            if (end > s && isExample(para.substring(s, end))) {
                if (s > from) out.add(new Piece(para.substring(from, s), false));
                out.add(new Piece(para.substring(s, end), true));
                from = end;
                i = end;
            } else i++;
        }
        if (from < n || out.isEmpty()) out.add(new Piece(para.substring(from), false));
        return out;
    }

    /** Where the example list or sentences that start at {@code s} end ({@code s} when there is none). */
    private static int exampleEnd(String p, int s) {
        int end = s, pos = s, n = p.length();
        while (pos < n) {
            int stop = itemEnd(p, pos);
            int german = germanEnd(p, pos, stop);
            if (german <= pos) break;
            if (!onlyMarks(p, german, stop)) {
                // a sentence that goes on in Persian is a Persian sentence with German words in it; only a first
                // example closed by its own mark or bracket ("Ich will gehen (می‌خواهم بروم) و بعد") stands alone
                if (pos == s && ".!?…)\"”".indexOf(p.charAt(german - 1)) >= 0) end = german;
                break;
            }
            // "…؛ Wohin? جهت را می‌پرسد": a question word the Persian goes on about is not one more example
            if (pos > s && p.charAt(german - 1) == '?' && p.substring(pos, german).indexOf(' ') < 0) {
                int k = stop;
                while (k < n && p.charAt(k) == ' ') k++;
                if (k < n && hasPersian(p.substring(k, k + 1))) break;
            }
            end = german;
            pos = stop;
            while (pos < n && " ،؛/".indexOf(p.charAt(pos)) >= 0) pos++;
        }
        return end;
    }

    /** Where the list item (or sentence) starting at {@code pos} ends: at the next separator outside brackets. */
    static int itemEnd(String p, int pos) {
        int depth = 0, n = p.length();
        for (int k = pos; k < n; k++) {
            char c = p.charAt(k);
            if (c == '(' || c == '«') depth++;
            else if ((c == ')' || c == '»') && depth > 0) depth--;
            if (depth > 0) continue;
            if (c == '،' || c == '؛') return k;
            if (c == '/' && k > pos && p.charAt(k - 1) == ' ' && k + 1 < n && p.charAt(k + 1) == ' ') return k;
            if (sentenceEnds(p, k)) return k + 1;
        }
        return n;
    }

    /** ". ! ? …" that ends a sentence: not in "3. Mai", "z. B." or "4.000". */
    private static boolean sentenceEnds(String p, int k) {
        char c = p.charAt(k);
        if (".!?…".indexOf(c) < 0 || k + 1 < p.length() && p.charAt(k + 1) != ' ') return false;
        if (c != '.') return true;
        int w = k;
        while (w > 0 && p.charAt(w - 1) != ' ') w--;
        String before = p.substring(w, k);
        return !(before.length() == 1 && Character.isLetter(before.charAt(0)))
                && !(!before.isEmpty() && Character.isDigit(before.charAt(before.length() - 1)));
    }

    private static final List<String> CONNECTORS = Arrays.asList("و", "یا", "نه", "ولی");

    /** The end of the German or English at the start of {@code p[pos, stop)} ({@code pos} when there is none). */
    private static int germanEnd(String p, int pos, int stop) {
        int end = pos, k = pos;
        boolean any = false;
        while (k < stop) {
            char c = p.charAt(k);
            if (c == ' ') {
                k++;
                continue;
            }
            if (c == '(') {                                  // a gloss, whole (Persian inside is fine)
                int depth = 0, close = -1;
                for (int j = k; j < stop && close < 0; j++) {
                    if (p.charAt(j) == '(') depth++;
                    else if (p.charAt(j) == ')' && --depth == 0) close = j;
                }
                if (close < 0 || !any) break;
                k = close + 1;
                end = k;
                continue;
            }
            int w = k + 1;
            while (w < stop && p.charAt(w) != ' ' && p.charAt(w) != '(') w++;
            String word = p.substring(k, w);
            if (hasPersian(word)) {
                if (!any || !CONNECTORS.contains(word)) break;
                k = w;                                       // taken only when German follows
                continue;
            }
            for (int j = 0; j < word.length(); j++) any |= isLatinLetter(word.charAt(j)) || word.charAt(j) >= '0' && word.charAt(j) <= '9';
            end = w;
            k = w;
        }
        return any ? end : pos;
    }

    /** A Latin example as it is read aloud: without its Persian notes and joining words. */
    static String spoken(String latin) {
        StringBuilder b = new StringBuilder();
        int depth = 0, open = 0;
        for (int i = 0; i < latin.length(); i++) {
            char c = latin.charAt(i);
            if (c == '(' && depth++ == 0) open = b.length();
            b.append(c);
            if (c == ')' && depth > 0 && --depth == 0 && hasPersian(b.substring(open))) b.setLength(open);
        }
        return b.toString().replaceAll("(?<![\\p{L}])(و|یا|نه|ولی)(?![\\p{L}])", " ").replace('،', ',').replace('؛', ';')
                .replaceAll("[ \\t]+", " ").replaceAll(" ([,;.!?])", "$1").trim();
    }

    private static boolean hasPersian(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) && Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC) return true;
        }
        return false;
    }

    private static boolean onlyMarks(String p, int from, int to) {
        for (int k = from; k < to; k++) if (" .!?…\"”’".indexOf(p.charAt(k)) < 0 && p.charAt(k) != 0x200E) return false;
        return true;
    }

    /** A list of at least two items, or a phrase of at least three words: worth a line of its own. */
    private static boolean isExample(String run) {
        int letters = 0;
        for (int i = 0; i < run.length(); i++) if (isLatinLetter(run.charAt(i))) letters++;
        int words = 0;
        for (String w : run.replaceAll("\\([^)]*\\)", " ").split("[\\s،؛]+")) if (!w.isEmpty() && !hasPersian(w) && !w.equals("/")) words++;
        int items = 0;
        for (int k = 0; k < run.length(); items++) {
            k = itemEnd(run, k);
            while (k < run.length() && " ،؛/".indexOf(run.charAt(k)) >= 0) k++;
        }
        return letters >= 6 && words >= 3 || items >= 2 && letters >= 4;
    }

    /** True when the lesson is about {@code word}: the "Grammar" button of that word would list it. */
    boolean isAbout(Lesson l, String word, Nouns nouns, Words list) {
        if (word == null || l == null) return false;
        return about(word, l.lang, tagsFor(word, l.lang, nouns, list), 12).contains(l);
    }

    // ------------------------------------------------------------------ names

    static String levelName(String level, Lang in) {
        int i = Arrays.asList(LEVELS).indexOf(level);
        String[][] n = {
                {"مبتدی", "Beginner", "Anfänger"},
                {"مقدماتی", "Elementary", "Grundlagen"},
                {"متوسط", "Intermediate", "Mittelstufe"},
                {"بالاتر از متوسط", "Upper intermediate", "Obere Mittelstufe"},
                {"پیشرفته", "Advanced", "Fortgeschritten"}};
        if (i < 0) return level;
        return n[i][in == Lang.FA ? 0 : in == Lang.EN ? 1 : 2];
    }

    static String categoryName(String cat, Lang in) {
        int i = Arrays.asList(CATEGORIES).indexOf(cat);
        String[][] n = {
                {"فعل‌ها", "Verbs", "Verben"}, {"زمان‌ها", "Tenses", "Zeitformen"}, {"اسم‌ها", "Nouns", "Nomen"},
                {"حرف تعریف", "Articles", "Artikel"}, {"حالت‌ها", "Cases", "Kasus"}, {"ضمیرها", "Pronouns", "Pronomen"},
                {"صفت‌ها", "Adjectives", "Adjektive"}, {"قیدها", "Adverbs", "Adverbien"}, {"حرف اضافه", "Prepositions", "Präpositionen"},
                {"ساختار جمله", "Sentences", "Satzbau"}, {"سؤال‌ها", "Questions", "Fragen"}, {"جمله‌های شرطی", "Conditionals", "Bedingungssätze"},
                {"مجهول", "Passive", "Passiv"}, {"سایر", "Other", "Sonstiges"}};
        if (i < 0) return cat;
        return n[i][in == Lang.FA ? 0 : in == Lang.EN ? 1 : 2];
    }
}
