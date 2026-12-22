package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The search over the grammar lessons: a topic in any of the three languages ("separable", "trennbar", «جداشدنی»), a word
 * ("fernsehen" → separable verbs), or a question («کی از sein استفاده کنم؟», "difference between say and tell"): its
 * question words are left out and the rest is matched against the lessons' search keys, titles and words, a key that is
 * the same question first. Plurals find what the singular finds («ضمایر», «فعل‌های جداشدنی», "articles"), and other
 * spellings of a letter are the same letter («سؤال», "Praeteritum").
 */
final class GrammarSearch {
    private GrammarSearch() {
    }

    // ------------------------------------------------------------------ the text as it is compared

    /**
     * Text as the search compares it: lower case, German umlauts folded (ä → a), Arabic ي / ك as Persian ی / ک, the
     * letters with a hamza or madda without it (سؤال → سوال, آینده → اینده), Persian short vowels and the half-space
     * dropped, punctuation (؟ ? ، , « » …) as spaces, single spaces.
     */
    static String norm(String s) {
        String t = Words.fold(Lang.DE, Text.unifyPersian(Text.clean(s)));
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= 0x064B && c <= 0x0655 || c == 0x0670 || c == 0x0640 || c == 0x0621) continue;       // ِ  ُ  َ  ّ  ـ  ء
            if (c == 0x0624) c = 'و';
            else if (c == 0x0626) c = 'ی';
            else if (c == 0x0622 || c == 0x0623 || c == 0x0625) c = 'ا';
            else if (c == 0x0629 || c == 0x06C0) c = 'ه';
            if (c == 0x200C || c == 0x200F || c == 0x200E) b.append(' ');                   // half-space, marks
            else if (Character.isLetterOrDigit(c) || c == '\'' || c == '-' || c == '+') b.append(c);
            else b.append(' ');
        }
        return b.toString().trim().replaceAll(" +", " ");
    }

    /**
     * Words of a typed question that say nothing about the topic («کی از sein استفاده کنم؟» → "sein"): question words,
     * "use", "difference", "between", "and", "or", "in German" …
     */
    private static final Set<String> QUESTION_WORDS = normed("کی", "چه", "چطور", "چطوری", "چگونه", "از", "استفاده", "کنم",
            "کنیم", "کرد", "فرق", "تفاوت", "بین", "و", "یا", "در", "آلمانی", "المانی", "انگلیسی", "را", "رو", "با", "به", "می",
            "چی", "چیه", "چیست", "کدوم", "کدام", "است", "هست", "یعنی", "برای", "این", "اون", "آن", "که", "شود", "میشه",
            "میشود", "بگم", "بگویم", "باید", "بکار", "کار", "ببرم", "میبرم", "معنی", "معنای", "زبان", "توی", "داره", "دارد",
            "ها", "های", "هایی", "هم", "اگه", "اصلا", "اصلاً", "لطفا", "لطفاً", "دقیقا", "دقیقاً", "مورد", "درباره", "کجا",
            "کنه", "کند", "بزنم", "بنویسم", "نوشت", "گفت", "میگن", "میگیم");

    /** The same for a question in English or German, taken out only when the search is one ({@link #ASKED}). */
    private static final Set<String> LATIN_WORDS = normed("how", "to", "use", "used", "using", "do", "does", "i", "we", "you", "is", "are", "the",
            "a", "an", "what", "when", "why", "which", "difference", "between", "and", "or", "vs", "should", "can", "mean", "means",
            "in", "english", "german", "correct", "right", "it", "of", "for",
            "wann", "wie", "was", "warum", "welche", "welcher", "benutzt", "benutze", "benutzen", "verwendet", "verwende", "verwenden", "gebraucht",
            "man", "ich", "ist", "sind", "es", "heißt", "bedeutet", "unterschied", "zwischen", "und", "oder", "der", "auf", "deutsch", "englisch",
            "nimmt", "sagt", "bildet");
    private static final Pattern ASKED = Pattern.compile("(how (to|do|does|can|should)|when (to|do|does|should|is)|what (is|are|does)|why (is|do|does)|which|"
            + "(the )?difference|unterschied|der unterschied|wann|wie|was|warum) .+");

    private static Set<String> normed(String... words) {
        Set<String> out = new LinkedHashSet<>();
        for (String w : words) out.add(norm(w));
        return out;
    }

    /** «چه موقع», «چه وقت», «چه زمانی» ask the same as «کی». */
    private static final Pattern WHEN = Pattern.compile("(^| )چه (موقع|وقت|موقعی|وقتی|زمان|زمانی)(?= |$)");

    /** "how to say the time" asks for the time, not for "say". */
    private static final Pattern HOW_SAY = Pattern.compile("^(how (?:to|do (?:i|you|we)|can i)) (?:say|tell|express|write|form) ");

    /** The typed text, {@link #norm}ed; one way to ask "when". */
    private static String query(String typed) {
        return HOW_SAY.matcher(WHEN.matcher(norm(typed)).replaceAll("$1کی")).replaceFirst("$1 ");
    }

    /** The words of a search that tell its topic: {@link #norm}ed, without the words a question is asked with. */
    static List<String> topicWords(String typed) {
        String q = query(typed);
        List<String> out = new ArrayList<>(), topic = new ArrayList<>();
        for (String w : q.split(" ")) if (!w.isEmpty() && !QUESTION_WORDS.contains(w)) out.add(w);
        if (!ASKED.matcher(q).matches()) return out;
        for (String w : out) if (!LATIN_WORDS.contains(w)) topic.add(w);
        if (!topic.isEmpty()) return topic;
        // "when to use a or the", "der Unterschied zwischen in und auf": the words after "use" and "between" are the topic
        for (String cut : new String[]{" between ", " zwischen ", " use "}) {
            int i = q.indexOf(cut);
            if (i < 0) continue;
            for (String w : q.substring(i + cut.length()).split(" ")) if (!w.matches("and|or|und|oder")) topic.add(w);
            return topic;
        }
        return out;
    }

    // ------------------------------------------------------------------ singular and plural

    /** Arabic plurals, with their singular as a search word. */
    private static final Map<String, String> BROKEN = new HashMap<>();

    static {
        for (String[] p : new String[][]{{"افعال", "فعل"}, {"ضمایر", "ضمیر"}, {"قیود", "قید"}, {"حروف", "حرف"}, {"اسامی", "اسم"}, {"اعداد", "عدد"},
                {"ارقام", "رقم"}, {"قواعد", "قاعده"}, {"اشکال", "شکل"}, {"جملات", "جمله"}, {"کلمات", "کلمه"}, {"صفات", "صفت"}, {"لغات", "لغت"},
                {"حالات", "حالت"}, {"زمانها", "زمان"}, {"مصادر", "مصدر"}, {"حروفی", "حرف"}, {"ایام", "روز"}, {"ساعات", "ساعت"}})
            BROKEN.put(norm(p[0]), norm(p[1]));
    }

    /** A {@link #norm}ed word without what makes it a plural (or a Persian ی at its end), so that both find the same. */
    static String stem(String w) {
        String b = BROKEN.get(w);
        if (b != null) return b;
        int n = w.length();
        if (n > 0 && w.charAt(0) >= 0x0600) {
            for (String end : new String[]{"هایی", "های", "ها"}) if (n >= end.length() + 2 && w.endsWith(end)) return stem(w.substring(0, n - end.length()));
            if (n >= 6 && w.endsWith("ات")) return w.substring(0, n - 2);
            return n >= 4 && w.endsWith("ی") ? w.substring(0, n - 1) : w;
        }
        // plain string work, no patterns: the index stems tens of thousands of words
        if (n >= 4) {
            w = without(w, "ae");
            w = without(w, "oe");
            for (int i = w.indexOf("ue"); i >= 0; i = w.indexOf("ue", i + 1)) if (i == 0 || "aeq".indexOf(w.charAt(i - 1)) < 0) {
                w = w.substring(0, i + 1) + w.substring(i + 2);
                break;
            }
        }
        n = w.length();
        return n >= 5 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is") ? w.substring(0, n - 1) : w;
    }

    /** The first {@code two} (ae, oe) without its e. */
    private static String without(String w, String two) {
        int i = w.indexOf(two);
        return i < 0 ? w : w.substring(0, i + 1) + w.substring(i + 2);
    }

    /** The words of a {@link #norm}ed text, each {@link #stem}med, the plural endings written apart («فعل های») left out. */
    private static List<String> words(String normed) {
        List<String> out = new ArrayList<>();
        for (String w : normed.split(" ")) if (!w.isEmpty() && !w.matches("ها|های|هایی")) out.add(stem(w));
        return out;
    }

    private static String stems(String normed) {
        return String.join(" ", words(normed));
    }

    // ------------------------------------------------------------------ the lessons

    /** What the search compares of a lesson. */
    static final class Index {
        final List<String> titles = new ArrayList<>(), keys = new ArrayList<>();
        final Set<String> titleWords = new HashSet<>(), keyWords = new HashSet<>(), words = new HashSet<>(), exampleWords = new HashSet<>();

        Index(Grammar.Lesson l) {
            for (Lang e : Grammar.EXPLAIN) titles.add(stems(norm(l.title(e))));
            for (String k : l.keys) keys.add(stems(norm(k)));
            for (String t : titles) titleWords.addAll(Arrays.asList(t.split(" ")));
            for (String k : keys) keyWords.addAll(Arrays.asList(k.split(" ")));
            for (String w : l.words) words.add(stems(norm(w)));
            for (String[] ex : l.examples) for (String w : norm(ex[0]).split("[^\\p{L}]+")) exampleWords.add(stem(w));
        }

        /** Whether a title or key has {@code term} (in a word; at its start when it is short: "articles" is not in "particles"). */
        boolean has(String term) {
            if (titleWords.contains(term) || keyWords.contains(term)) return true;
            if (term.length() < 3) return false;
            for (String w : titleWords) if (within(w, term)) return true;
            for (String w : keyWords) if (within(w, term)) return true;
            return false;
        }

        private static boolean within(String w, String term) {
            return w.startsWith(term) || term.length() >= 6 && w.endsWith(term) && !w.equals("p" + term);
        }
    }

    /** Points for the lessons in the language of the chosen tab. */
    private static final int OWN = 15;

    /**
     * The lessons for {@code typed}, best first; those of {@code first} (the chosen tab) before equally good ones of the
     * other language, then the lower level. Empty for an empty query.
     */
    static List<Grammar.Lesson> search(Grammar g, List<Grammar.Lesson> lessons, String typed, Nouns nouns, Words de, Words en, Lang first) {
        // a typing slip ("akusativ", "present perfact"); one word that finds something as it is typed is none
        List<Grammar.Lesson> as = find(g, lessons, typed, nouns, de, en, first);
        if (!as.isEmpty() && !norm(typed).contains(" ")) return as;
        String near = near(g, lessons, norm(typed), real(typed, nouns, de, en), de, en);
        List<Grammar.Lesson> out = near == null ? new ArrayList<>() : find(g, lessons, near, nouns, de, en, first);
        return out.isEmpty() ? as : out;
    }

    private static List<Grammar.Lesson> find(Grammar g, List<Grammar.Lesson> lessons, String typed, Nouns nouns, Words de, Words en, Lang first) {
        String asked = query(typed), full = stems(asked);
        List<Grammar.Lesson> out = new ArrayList<>();
        if (full.isEmpty()) return out;
        List<String> plain = topicWords(typed), topic = new ArrayList<>();
        for (String w : plain) topic.add(stem(w));
        int said = 0;
        for (String w : asked.split(" ")) if (!w.matches("ها|های|هایی")) said++;
        boolean question = !topic.isEmpty() && topic.size() < said;
        String q = question ? String.join(" ", topic) : full;
        Set<String> fullWords = new LinkedHashSet<>(Arrays.asList(full.split(" ")));
        String[] terms = q.split(" ");
        Map<Grammar.Lesson, Integer> score = new HashMap<>();
        for (Grammar.Lesson l : lessons) {
            Index x = g.searchIndex(l);
            int s = 0;
            for (String t : x.titles) {
                if (t.equals(q)) s += 40;
                else if (t.startsWith(q)) s += 25;
                else if (contains(t, q)) s += 18;
            }
            for (String k : x.keys) {
                if (k.equals(q) || k.equals(full)) s += 30;
                else if (k.startsWith(q) && q.length() >= 3) s += 14;
                else if (contains(k, q) && q.length() >= 4) s += 8;
                if (question) s += sameQuestion(k, fullWords);
            }
            if (x.words.contains(q)) s += 30;
            int hit = 0;                                   // every term somewhere in titles / keys
            for (String term : terms) if (x.has(term)) hit++;
            if (terms.length > 1 && hit == terms.length) s += 12;
            if (question) s += topicScore(x, topic);
            // the word appears in an example sentence
            if (s == 0 && q.length() >= 3 && x.exampleWords.contains(q)) s = 3;
            if (s > 0) score.put(l, s);
        }
        // a word: the lessons about its kind (fernsehen → separable verbs)
        if (terms.length <= 2) {
            String word = question ? String.join(" ", plain) : typed;
            for (Lang lang : new Lang[]{Lang.DE, Lang.EN}) {
                Set<String> tags = Grammar.tagsFor(word, lang, nouns, lang == Lang.DE ? de : en);
                for (Grammar.Lesson l : g.about(word, lang, tags, 6)) score.merge(l, question ? 6 : 20, Integer::sum);
            }
        }
        int best = 0;
        for (int s : score.values()) best = Math.max(best, s);
        // a clear answer: not the many lessons that only share a small word with it
        for (Map.Entry<Grammar.Lesson, Integer> e : score.entrySet()) if (best < 30 || e.getValue() * 8 >= Math.min(best, 80)) out.add(e.getKey());
        Map<Grammar.Lesson, Integer> rank = new HashMap<>();
        for (Grammar.Lesson l : out) rank.put(l, (score.get(l) + (l.lang == first && score.get(l) >= 8 ? OWN + score.get(l) / 2 : 0)) / 4);
        out.sort((a, b) -> {
            int c = Integer.compare(rank.get(b), rank.get(a));
            if (c != 0) return c;
            c = Integer.compare(a.levelIndex(), b.levelIndex());
            if (c != 0) return c;
            c = Integer.compare(score.get(b), score.get(a));
            return c != 0 ? c : Integer.compare(a.order, b.order);
        });
        return out;
    }

    /** {@code q} in {@code text}, from the start of a word, or inside one when it is long ("Vergangenheit" in a compound). */
    private static boolean contains(String text, String q) {
        int i = text.indexOf(q);
        while (i >= 0) {
            if (i == 0 || text.charAt(i - 1) == ' ' || text.charAt(i - 1) == '-' || q.length() >= 6 && text.charAt(i - 1) != 'p') return true;
            i = text.indexOf(q, i + 1);
        }
        return false;
    }

    /**
     * Points for a key that is (almost) the same question about the same words: «کی از sein استفاده کنم» (not «کی از Dativ
     * استفاده کنم», which only shares the question words).
     */
    private static int sameQuestion(String key, Set<String> fullWords) {
        Set<String> keyWords = new LinkedHashSet<>(Arrays.asList(key.split(" ")));
        if (keyWords.size() < 2) return 0;
        int common = 0;
        boolean sameTopic = false, otherTopic = false;
        for (String w : keyWords) {
            if (fullWords.contains(w)) common++;
            if (!STEMMED_QUESTION_WORDS.contains(w)) {
                if (fullWords.contains(w)) sameTopic = true;
                else otherTopic = true;
            }
        }
        int union = keyWords.size() + fullWords.size() - common;
        return sameTopic && !otherTopic && common * 10 >= union * 6 ? 100 + 150 * common / union : 0;       // stronger than any one word
    }

    private static final Set<String> STEMMED_QUESTION_WORDS = new HashSet<>();

    static {
        for (String w : QUESTION_WORDS) STEMMED_QUESTION_WORDS.add(stem(w));
    }

    /**
     * How well the topic words of a question match a lesson, word by word (whole words, not parts of words):
     * a search key that is the word, a word of a title or a key, a word of the lesson's "words"; more when
     * every topic word matches.
     */
    private static int topicScore(Index x, List<String> topic) {
        int s = 0, matched = 0;
        for (String t : topic) {
            int m = 0;
            if (x.keys.contains(t)) m += 10;
            if (x.titleWords.contains(t)) m += 6;
            if (x.keyWords.contains(t)) m += 5;
            if (x.words.contains(t)) m += 6;
            if (m > 0) matched++;
            s += m;
        }
        if (topic.size() > 1 && matched == topic.size()) s += 10;
        return s;
    }

    /** The words of {@code typed} that are words as they are written (Schüler, Hütte), as {@link #norm} gives them. */
    private static Set<String> real(String typed, Nouns nouns, Words de, Words en) {
        Set<String> out = new HashSet<>();
        for (String w : typed.trim().split("[^\\p{L}'-]+")) {
            if (w.isEmpty()) continue;
            String low = w.toLowerCase(java.util.Locale.ROOT), cap = low.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + low.substring(1);
            if (de != null && de.known(low) || en != null && en.known(low) || nouns != null && nouns.exact(cap) != null) out.add(norm(w));
        }
        return out;
    }

    /**
     * The search with each unknown word (5 letters or more, not in the lessons and not in the word lists) as the word of a
     * title or key one letter away; null: none is near.
     */
    private static String near(Grammar g, List<Grammar.Lesson> lessons, String normed, Set<String> real, Words de, Words en) {
        List<String> out = new ArrayList<>();
        boolean found = false;
        for (String w : normed.split(" ")) {
            String s = stem(w), best = null;
            boolean known = s.length() < 5 || QUESTION_WORDS.contains(w) || LATIN_WORDS.contains(w) || de != null && de.known(w) || en != null && en.known(w)
                    || real.contains(w);
            for (Grammar.Lesson l : known ? new ArrayList<Grammar.Lesson>() : lessons) {
                Index x = g.searchIndex(l);
                known |= x.has(s) || x.words.contains(s) || x.exampleWords.contains(s);
            }
            if (!known) for (Grammar.Lesson l : lessons) {
                Index x = g.searchIndex(l);
                for (Set<String> ws : Arrays.asList(x.titleWords, x.keyWords)) for (String k : ws)
                    if (k.length() >= 5 && k.charAt(0) == s.charAt(0) && oneLetter(s, k) && (best == null || k.compareTo(best) < 0)) best = k;
            }
            found |= best != null;
            out.add(best == null ? w : best);
        }
        return found ? String.join(" ", out) : null;
    }

    /** Whether one letter more, one less, another one or two that changed places make {@code b} of {@code a}. */
    static boolean oneLetter(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1 || a.equals(b)) return false;
        int i = 0, n = Math.min(a.length(), b.length());
        while (i < n && a.charAt(i) == b.charAt(i)) i++;
        String x = a.substring(i), y = b.substring(i);
        if (x.length() > y.length()) return x.substring(1).equals(y);
        if (x.length() < y.length()) return y.substring(1).equals(x);
        if (x.substring(1).equals(y.substring(1))) return true;
        return x.length() >= 2 && x.charAt(0) == y.charAt(1) && x.charAt(1) == y.charAt(0) && x.substring(2).equals(y.substring(2));
    }
}
