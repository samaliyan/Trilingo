package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Why a word order was wrong, for the word-order drill: which tiles are out of place (those not in the longest
 * run of words in the sentence's order), which word is the conjugated verb, and the rule in one sentence, in
 * Persian or English, with the grammar lesson that teaches it: after weil, dass, wenn … the verb goes to the
 * end of that clause, like in Persian; in a main clause it is the second part (not always the second word), not
 * last as in Persian; in a yes/no question and in a command it comes first; after a question word or phrase (wie
 * alt, welches Buch) it comes right after it; in English it comes after the subject, and in a question the
 * helping verb comes before the subject. A sentence with quotes is read in its parts: each sentence of the quote,
 * and the clause after it („Haben Sie Zeit?“, fragt sie: the question; „Nein“, sagt er: sagt). The verb is only
 * marked where it is sure; else only the rule is said, or nothing. A rule is given as the reason only when the
 * learner's order breaks it. Pure Java.
 */
final class OrderHelp {
    private OrderHelp() {
    }

    /** The lessons the explanations open. */
    static final String LESSON_V2 = "de-word-order-v2", LESSON_WEIL = "de-weil-dass", LESSON_EN = "en-word-order",
            LESSON_IMP = "de-imperative", LESSON_MIDDLE = "de-word-order-tekamolo";

    /** Where a rule puts the conjugated verb: second, first, after the question word, last in its clause. */
    private enum Place {SECOND, FIRST, AFTER_W, LAST}

    /**
     * German words after which the conjugated verb goes to the end of its clause (when they start the clause;
     * damit only after a comma, als only with a verb at the clause's end).
     */
    static final Set<String> SUBORDINATORS = new HashSet<>(Arrays.asList("weil", "dass", "wenn", "ob", "obwohl",
            "damit", "bevor", "nachdem", "falls", "sobald", "sodass", "ehe", "als"));

    /** German question words: the verb comes right after them. */
    static final Set<String> W_WORDS = new HashSet<>(Arrays.asList("wer", "was", "wo", "wann", "wie", "warum",
            "wohin", "woher", "welche", "welcher", "welches", "welchen", "welchem", "wieso", "weshalb", "wem", "wen", "wessen",
            "wozu", "womit", "wofür", "worüber", "worauf", "woran", "wovon", "wieviel"));

    /** The explanation of a wrong order. */
    static final class Help {
        /** The rule, in the explanation language. */
        final String text;
        /** The lesson that teaches it (an id of the grammar files). */
        final String lesson;
        /** The place of the conjugated verb among the sentence's pieces ({@link SentenceDrills#pieces}), or -1. */
        final int verb;
        /** The rule's place for the verb, and where the clause it is about starts. */
        private final Place place;
        private final int from;

        Help(String text, String lesson, int verb) {
            this(text, lesson, verb, Place.SECOND, 0);
        }

        private Help(String text, String lesson, int verb, Place place, int from) {
            this.text = text;
            this.lesson = lesson;
            this.verb = verb;
            this.place = place;
            this.from = from;
        }
    }

    /**
     * For each tile placed ({@code chosen}, in the order placed), whether it is out of place: not one of the
     * longest run of tiles that are in the sentence's order (capitals do not count).
     */
    static boolean[] outOfPlace(List<String> chosen, String sentence) {
        return outOfPlace(chosen, SentenceDrills.pieces(sentence));
    }

    /** As {@link #outOfPlace(List, String)}, against the pieces {@code right} in a right order. */
    static boolean[] outOfPlace(List<String> chosen, List<String> right) {
        int n = chosen.size(), m = right.size();
        int[][] l = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--)
            for (int j = m - 1; j >= 0; j--)
                l[i][j] = same(chosen.get(i), right.get(j)) ? l[i + 1][j + 1] + 1 : Math.max(l[i + 1][j], l[i][j + 1]);
        boolean[] out = new boolean[n];
        Arrays.fill(out, true);
        int i = 0, j = 0;
        while (i < n && j < m) {
            if (same(chosen.get(i), right.get(j)) && l[i][j] == l[i + 1][j + 1] + 1) {
                out[i] = false;
                i++;
                j++;
            } else if (l[i + 1][j] >= l[i][j + 1]) {
                i++;
            } else {
                j++;
            }
        }
        return out;
    }

    /** The right order the learner came closest to: the sentence's own, or one of {@code also} with fewer tiles out of place. */
    static List<String> closest(List<String> chosen, String sentence, List<List<String>> also) {
        List<String> best = SentenceDrills.pieces(sentence);
        int off = count(outOfPlace(chosen, best));
        for (List<String> o : also) {
            int k = count(outOfPlace(chosen, o));
            if (k >= off) continue;
            off = k;
            best = o;
        }
        return best;
    }

    private static int count(boolean[] off) {
        int n = 0;
        for (boolean b : off) if (b) n++;
        return n;
    }

    private static boolean same(String a, String b) {
        return a.toLowerCase(Locale.ROOT).equals(b.toLowerCase(Locale.ROOT));
    }

    private static Set<String> practiceVerbs;

    /** Konjunktiv II forms said every day (ich möchte, ich würde, ich hätte gern …). */
    private static final Set<String> POLITE = new HashSet<>(Arrays.asList("möchte", "möchtest", "möchten", "möchtet",
            "würde", "würdest", "würden", "würdet", "hätte", "hättest", "hätten", "hättet", "wäre", "wärst", "wären",
            "wärt", "könnte", "könntest", "könnten", "könntet", "sollte", "solltest", "sollten", "solltet", "müsste",
            "müssten", "dürfte", "dürften"));

    /** A present or simple-past form of a German verb the app knows ("gehe", "kauft", "ging", "ist"); not a participle. */
    static boolean finite(String word) {
        return finite(word, null);
    }

    /**
     * As {@link #finite(String)}, also for a verb only the dictionary {@code d} knows (may be null): its
     * infinitive is a verb entry there ("regnet": regnen). Every infinitive the form may have is tried: warte
     * is warten (not war + te), schauten is schauen.
     */
    static boolean finite(String word, Dict d) {
        String w = word.toLowerCase(Locale.GERMAN);
        if (w.length() < 2) return false;
        if (POLITE.contains(w)) return true;
        Set<String> pv;
        synchronized (OrderHelp.class) {
            if (practiceVerbs == null) practiceVerbs = new HashSet<>(GermanVerbs.practiceVerbs());
            pv = practiceVerbs;
        }
        boolean known = GermanVerbs.isKnownForm(w);
        for (String inf : GermanVerbs.lemmas(w)) if (formOf(w, inf, known || pv.contains(inf), d)) return true;
        return false;
    }

    /** Whether {@code w} is a present or simple-past form of {@code inf}, a verb the app ({@code known}) or {@code d} knows. */
    private static boolean formOf(String w, String inf, boolean known, Dict d) {
        if (!known) {
            Dict.Entry e = d == null ? null : d.find(inf);
            if (e == null || !e.word.equals(inf) || !"verb".equals(Course.firstPos(e))) return false;
        }
        Conjugation c = GermanVerbs.conjugate(inf);
        if (c == null) return false;
        for (String t : new String[]{"Present", "Simple past"}) {
            Conjugation.Tense tense = c.tense(t);
            if (tense == null) continue;
            for (String f : tense.forms) if (w.equals(f)) return true;
        }
        return false;
    }

    /** Whether the word is also the participle of its verb (verstanden, überrascht, gemacht). */
    static boolean participle(String word) {
        String w = word.toLowerCase(Locale.GERMAN);
        for (String inf : GermanVerbs.lemmas(w)) {
            Conjugation c = GermanVerbs.conjugate(inf);
            if (c == null) continue;
            for (Conjugation.Info i : c.info) if (i.label.equals("Participle") && i.value.equals(w)) return true;
        }
        return false;
    }

    /** Words that only look like a verb form (meine: ich meine; bitte: ich bitte): never the conjugated verb. */
    private static final Set<String> NOT_VERBS = new HashSet<>(Arrays.asList("bitte", "danke", "der", "die", "das",
            "dem", "den", "des"));

    static {
        // articles and possessives with every ending (mein, meine, meinen …; ein, kein, unser, euer …)
        for (String stem : new String[]{"ein", "kein", "mein", "dein", "sein", "ihr", "unser", "euer", "eur", "dies", "jed"})
            for (String end : new String[]{"", "e", "en", "em", "er", "es"}) NOT_VERBS.add(stem + end);
    }

    /** An article, a possessive, bitte or danke: never the conjugated verb, wherever it stands. */
    static boolean notVerb(String word) {
        return NOT_VERBS.contains(word.toLowerCase(Locale.GERMAN));
    }

    /** An article or possessive (not bitte or danke): the words after it belong to its noun. */
    static boolean article(String word) {
        String w = word.toLowerCase(Locale.GERMAN);
        return NOT_VERBS.contains(w) && !w.equals("bitte") && !w.equals("danke");
    }

    /** Subject pronouns: the word before one at the start of a question is its verb (Essen wir heute?). */
    static final Set<String> SUBJECTS = new HashSet<>(Arrays.asList("ich", "du", "er", "sie", "es", "wir",
            "ihr", "man"));

    /** Object pronouns: after a preposition they end the first part (Bei uns gibt es …, Mit ihm spreche ich …). */
    static final Set<String> OBJECTS = new HashSet<>(Arrays.asList("mir", "dir", "ihm", "ihr", "uns", "euch",
            "ihnen", "mich", "dich", "ihn", "sich", "es", "sie", "wem", "wen", "was"));

    /** Prepositions before a question word: um wie viel Uhr, mit wem, seit wann, für wen. */
    private static final Set<String> BEFORE_W = new HashSet<>(Arrays.asList("um", "mit", "seit", "für", "an", "von",
            "zu", "bis", "aus", "in", "auf", "über", "nach", "bei", "gegen", "ohne", "durch", "unter", "ab"));

    /** Prepositions (also with their article: im, zum): the first part of the sentence goes on to their noun. */
    private static final Set<String> PREPOSITIONS = new HashSet<>(BEFORE_W);

    static {
        PREPOSITIONS.addAll(Arrays.asList("im", "am", "zum", "zur", "vom", "beim", "ins", "ans", "aufs", "vor", "hinter",
                "neben", "zwischen", "wegen", "trotz", "außer", "während", "gegenüber"));
    }

    /** Words after "wie" that belong to the question word: wie alt, wie viel, wie lange … */
    private static final Set<String> WIE_PHRASE = new HashSet<>(Arrays.asList("alt", "viel", "viele", "vielen",
            "lange", "lang", "oft", "spät", "weit", "groß", "teuer", "schnell", "hoch", "früh", "gut", "schwer", "breit",
            "wenig", "wenige", "genau", "sehr"));

    /** Words that join two main clauses: a subordinator may come right after them (…, und wenn …). */
    static final Set<String> CLAUSE_JOINS = new HashSet<>(Arrays.asList("und", "aber", "oder", "denn", "doch"));

    /** Words that start a zu-infinitive clause (um … zu, ohne … zu, statt … zu). */
    private static final Set<String> ZU_CLAUSES = new HashSet<>(Arrays.asList("um", "ohne", "statt", "anstatt"));

    /** Words after which a noun-like -e form is still a command (Rede nicht! Rede mit mir!), not "Ruhe bitte!". */
    private static final Set<String> AFTER_COMMAND = new HashSet<>(Arrays.asList("nicht", "mit", "doch", "mal",
            "endlich", "lauter", "langsamer", "mir", "mich", "uns"));

    /** Short words a full stop follows without ending the sentence (Dr. Müller, z. B.); a number too (am 3. Mai). */
    private static final Set<String> ABBREVIATIONS = new HashSet<>(Arrays.asList("dr", "nr", "hr", "fr", "prof", "st",
            "str", "ca", "bzw", "usw", "z", "b", "d", "h", "evtl", "ggf", "inkl", "vgl", "tel"));

    /** The words of a sentence (its pieces), the text before each, and how many quotes are open at each. */
    static final class Words {
        final List<String> p;
        /** gap[i]: the text before piece i; gap[size]: the text after the last. */
        final String[] gap;
        final int[] depth;

        Words(String s, List<String> p) {
            this.p = p;
            int n = p.size();
            gap = new String[n + 1];
            depth = new int[n];
            int at = 0, open = 0;
            for (int i = 0; i <= n; i++) {
                int st = i < n ? s.indexOf(p.get(i), at) : s.length();
                if (st < 0) st = at;                                   // never: the pieces are cut from s
                gap[i] = s.substring(at, st);
                for (int k = 0; k < gap[i].length(); k++) open = quote(gap[i].charAt(k), open);
                if (i == n) break;
                depth[i] = open;
                at = st + p.get(i).length();
            }
        }

        String low(int i) {
            return p.get(i).toLowerCase(Locale.GERMAN);
        }

        boolean upper(int i) {
            return Character.isUpperCase(p.get(i).charAt(0));
        }

        /** Whether a comma, dash, colon, bracket or quote stands right before piece i: a new part starts there. */
        boolean breakBefore(int i) {
            String g = gap[i];
            for (int k = 0; k < g.length(); k++) if (",;:–—()„“”‚‘»«\"".indexOf(g.charAt(k)) >= 0) return true;
            return g.contains(" - ");
        }
    }

    /** The number of open quotes after {@code c}: „ ‚ » open one; “ ‘ « close one (or open an English-style one). */
    private static int quote(char c, int open) {
        if (c == '„' || c == '‚' || c == '»') return open + 1;
        if (c == '“' || c == '‘' || c == '"') return open > 0 ? open - 1 : open + 1;
        if (c == '”' || c == '«') return Math.max(0, open - 1);
        return open;
    }

    /**
     * The parts to explain, in order, as {first piece, end, kind}: each sentence of the item ("Guten Morgen! Ich
     * bin …"; also inside a quote), and after a quote and a comma the reporting clause (kind 1: „…“, sagt er).
     */
    static List<int[]> units(Words w) {
        List<int[]> out = new ArrayList<>();
        int n = w.p.size(), from = 0, kind = 0;
        for (int i = 1; i < n; i++) {
            String g = w.gap[i];
            int close = Math.max(g.lastIndexOf('“'), Math.max(g.lastIndexOf('”'), g.lastIndexOf('"')));
            boolean report = w.depth[i] == 0 && w.depth[i - 1] > 0 && close >= 0 && g.indexOf(',', close) > close;
            // a colon before a capital starts a new clause too ("… zurückgehalten: Müsste er …?")
            boolean end = !report && w.upper(i) && (sentenceEnd(g) || g.trim().startsWith(":")) && !(g.trim().startsWith(".")
                    && (ABBREVIATIONS.contains(w.low(i - 1)) || w.p.get(i - 1).matches("\\d+")));
            if (!report && !end) continue;
            out.add(new int[]{from, i, kind});
            from = i;
            kind = report ? 1 : 0;
        }
        out.add(new int[]{from, n, kind});
        return out;
    }

    private static boolean sentenceEnd(String gap) {
        for (int k = 0; k < gap.length(); k++) if (".!?…".indexOf(gap.charAt(k)) >= 0) return true;
        return false;
    }

    /** The text without the quotes, brackets and spaces at its end. */
    private static String withoutCloseMarks(String s) {
        int e = s.length();
        while (e > 0 && " \t“”‘’\"«»)]".indexOf(s.charAt(e - 1)) >= 0) e--;
        return s.substring(0, e);
    }

    /**
     * Why the order of {@code sentence} is what it is (to show after a wrong order), in {@code explain}
     * (Persian, else English); null when there is nothing sure to say. {@code d}: the German dictionary, to
     * know more verbs (may be null). The verb is only marked when it is sure; else only the rule is said.
     */
    static Help explain(String sentence, Lang lang, Lang explain, Dict d) {
        if (sentence == null) return null;
        boolean fa = explain == Lang.FA;
        List<String> p = SentenceDrills.pieces(sentence);
        if (p.size() < 2) return null;
        if (lang == Lang.EN) {
            boolean question = withoutCloseMarks(sentence.trim()).endsWith("?");
            String svo = fa ? "ترتیب جمله در انگلیسی فاعل، فعل، مفعول است. فعل بعد از فاعل می‌آید، نه مثل فارسی در آخر جمله."
                    : "English order is subject – verb – object: the verb comes after the subject, not at the end as in Persian.";
            // a question: the helping verb before the subject (Where do you live? Can you help me?)
            if (question) svo += fa ? " در سؤال، فعل کمکی (do، is یا can) قبل از فاعل می‌آید."
                    : " In a question the helping verb (do, is, can) comes before the subject.";
            return new Help(svo, LESSON_EN, -1);
        }
        if (lang != Lang.DE) return null;
        // each sentence of the item (and the clause after a quote) on its own: the first with a sure verb, else
        // the first rule
        Words w = new Words(sentence, p);
        Help first = null;
        for (int[] u : units(w)) {
            Help h = unit(w, u[0], u[1], u[2] == 1, fa, d);
            if (h == null) continue;
            if (h.verb >= 0) return h;
            if (first == null) first = h;
        }
        return first;
    }

    /**
     * Why the order the learner built ({@code chosen}, no right order) is wrong, only when it is sure: the rule of the
     * verb when the learner's verb breaks it (not second in a main clause, not last after weil …), its second part not at
     * the end, a pronoun after a noun, a time after a place; else only to compare. As {@link #explain(String, Lang, Lang,
     * Dict)} otherwise; {@code n}: the German nouns (may be null).
     */
    static Help explain(List<String> chosen, String sentence, Lang lang, Lang explain, Dict d, Nouns n) {
        Help rule = explain(sentence, lang, explain, d);
        if (rule == null || chosen == null || chosen.isEmpty()) return rule;
        boolean fa = explain == Lang.FA;
        List<String> p = SentenceDrills.pieces(sentence);
        List<Integer> built = built(chosen, p);
        if (built == null) return rule;
        if (lang == Lang.EN) {
            Help late = timeBetween(built, sentence, p, fa, d);
            if (late != null) return late;
            for (int[] sv : WordOrders.subjectVerbs(sentence, p, d)) if (apart(built, sv, p)) return rule;
            return new Help(fa ? COMPARE_FA : COMPARE_EN, LESSON_EN, -1);
        }
        Words w = new Words(sentence, p);
        boolean statement = false;
        List<int[]> parts = WordOrders.parts(sentence, p, d, n), verbs = new ArrayList<>();
        for (int[] u : units(w)) {
            Help h = unit(w, u[0], u[1], u[2] == 1, fa, d);
            if (h == null || h.verb < 0) continue;
            statement |= h.place == Place.SECOND || h.place == Place.LAST;
            int end = h.place == Place.LAST ? u[1] : nextClause(w, h.verb, u[1], d);
            if (misplaced(built, h, u[0], end, parts, w)) return h;
            if (h.place == Place.LAST) {
                // the verb with weil, dass … stands right: then the one of the main clause beside it
                Help main = main(w, u[0], u[1], fa, d);
                // (the clause may stand before that verb as a whole)
                if (main != null && main.verb >= 0 && main.verb != h.verb) {
                    if (!wholeBefore(built, h.from, h.verb, main.verb, u[0], u[1]) && misplaced(built, main, u[0], u[1], parts, w)) return main;
                    verbs.add(new int[]{main.verb, u[1]});
                }
                continue;
            }
            verbs.add(new int[]{h.verb, end});
            // …, und er geht nach Hause: the next main clause has its own verb
            for (int i = end; i < u[1]; i = nextClause(w, i, u[1], d)) {
                int v = joinedVerb(w, i, u[1], d), e = joinedEnd(w, i, u[1]);
                Help next = new Help(v2(fa, v).text, LESSON_V2, v, Place.SECOND, i + 1);
                if (misplaced(built, next, i + 1, e, parts, w)) return next;
                verbs.add(new int[]{v, e});
            }
        }
        for (int[] v : verbs) {
            Help h = second(built, w, v[0], v[1], fa, d);
            if (h != null) return h;
        }
        Help h = oneMove(built, sentence, p, parts, fa, d, n);
        return h != null ? h : new Help(fa ? COMPARE_FA : COMPARE_EN, statement ? LESSON_MIDDLE : rule.lesson, -1);
    }

    private static final String COMPARE_EN = "Compare your sentence with the right one.";
    private static final String COMPARE_FA = "جمله‌ی خود را با جمله‌ی درست مقایسه کنید.";

    // ------------------------------------------------------------------ the next main clause (…, und er geht …)

    /** Where the next main clause after the verb at {@code v} starts: its und, aber … (or {@code e}: there is none for sure). */
    private static int nextClause(Words w, int v, int e, Dict d) {
        for (int i = v + 1; i < e; i++) if (CLAUSE_JOINS.contains(w.low(i)) && joinedVerb(w, i, e, d) >= 0) return i;
        return e;
    }

    /** The end of what the und, aber … at {@code i} joins: the next comma or joining word. */
    private static int joinedEnd(Words w, int i, int e) {
        for (int k = i + 1; k < e; k++) if (w.breakBefore(k) || CLAUSE_JOINS.contains(w.low(k))) return k;
        return e;
    }

    /** The verb of the main clause that the und, aber … at {@code i} starts (und er geht …, und geht …); -1 when it is not sure. */
    private static int joinedVerb(Words w, int i, int e, Dict d) {
        int end = joinedEnd(w, i, e);
        if (end - i < 3 || SUBORDINATORS.contains(w.low(i + 1)) || W_WORDS.contains(w.low(i + 1)) || ZU_CLAUSES.contains(w.low(i + 1))) return -1;
        // …, weil er krank ist und nicht kommt; der dort wohnt und …: the verb is last there too
        for (int k = i; k >= 0; k--) {
            if (k > 0 && !w.breakBefore(k)) continue;
            String x = w.low(k);
            if (k < i && (SUBORDINATORS.contains(x) || W_WORDS.contains(x) || ZU_CLAUSES.contains(x) || article(x) && k > 0) || k > 0 && w.depth[k] != w.depth[i]) return -1;
            break;
        }
        int v = verbAt(w, i + 1, 0, d) && !adjective(w, i + 1, end) ? i + 1 : mainVerb(w, i, end, 0, d);
        if (v < 0 || v == end - 1 || w.depth[v] != w.depth[i]) return -1;
        // gehen, verstanden: a verb's second part, unless wir, sie or er stands beside it
        String x = w.low(v), a = w.low(v - 1), b = w.low(v + 1);
        if (GermanVerbs.lemmas(x).contains(x) && !a.equals("wir") && !b.equals("wir") && !a.equals("sie") && !b.equals("sie")) return -1;
        if (participle(x) && !SUBJECTS.contains(a) && !SUBJECTS.contains(b)) return -1;
        String last = w.low(end - 1);
        return !w.upper(end - 1) && clauseVerb(last, d) && !participle(last) && !GermanVerbs.lemmas(last).contains(last) ? -1 : v;
    }

    // ------------------------------------------------------------------ the rest of the sentence

    /** Verbs with an infinitive at the end of the clause (kann … kommen, wird … regnen, lässt … reparieren). */
    private static final Set<String> WITH_INFINITIVE = new HashSet<>(Arrays.asList("können", "müssen", "wollen", "sollen", "dürfen",
            "mögen", "werden", "lassen"));

    /** The rule of the verb's second part (gelesen, kommen, an) when the learner put words of its clause after it; or null. */
    private static Help second(List<Integer> built, Words w, int v, int e, boolean fa, Dict d) {
        int end = v + 1;
        // … gehen und dort schlafen: each part has its own end
        while (end < e && !w.breakBefore(end) && !(CLAUSE_JOINS.contains(w.low(end)) && !w.upper(end - 1) && (participle(w.low(end - 1)) || infinitive(w.low(end - 1), d)))) end++;
        int b = end - 1;
        if (b - v < 2 || w.upper(b)) return null;
        String x = w.low(b), lesson = null;
        List<String> verb = GermanVerbs.lemmas(w.low(v));
        boolean helps = verb.contains("haben") || verb.contains("sein") || verb.contains("werden");
        boolean modal = POLITE.contains(w.low(v)) && !helps;
        for (String inf : verb) modal |= WITH_INFINITIVE.contains(inf);
        int from = b;
        if (helps && participle(x)) {
            // Das ist verboten, ist befristet: an adjective, not ist gekommen
            if (verb.contains("sein") && !withSein(x)) return null;
            lesson = "de-perfekt";
        } else if (modal && infinitive(x, d)) {
            lesson = "de-modal-verbs";
            if (b - v > 2 && !w.upper(b - 1) && (x.equals("werden") || x.equals("haben") || x.equals("sein")) && participle(w.low(b - 1))) from--;
        } else if (Arrays.asList(SEPARABLE).contains(x)) {
            for (String inf : verb) if (infinitive(x + inf, d)) lesson = "de-separable-verbs";
        }
        if (lesson == null) return null;
        boolean after = false;
        int at = -1;
        for (int i = built.indexOf(v) + 1; i < built.size(); i++) {
            int k = built.get(i);
            if (k >= from && k <= b) at = Math.max(at, i);
            else if (k > v && k < from && !w.low(k).equals("bitte")) after |= at >= 0;
        }
        if (!after) return null;
        String words = String.join(" ", w.p.subList(from, b + 1));
        return new Help(fa ? "بخش دوم فعل (" + words + ") به آخر جمله می‌رود." : "The second part of the verb (" + words + ") goes to the end.", lesson, -1);
    }

    /** Whether the participle is one of a verb with sein in the Perfekt (gekommen, passiert). */
    private static boolean withSein(String participle) {
        for (String inf : GermanVerbs.lemmas(participle)) {
            Conjugation c = GermanVerbs.conjugate(inf);
            boolean sein = false, own = false;
            if (c != null) for (Conjugation.Info i : c.info) {
                sein |= i.label.equals("Perfect with") && i.value.contains("sein");
                own |= i.label.equals("Participle") && i.value.equals(participle);
            }
            if (sein && own) return true;
        }
        return false;
    }

    /** Whether the word is a verb's infinitive that the app or the dictionary knows (kommen, anrufen). */
    private static boolean infinitive(String x, Dict d) {
        Dict.Entry e = d == null ? null : d.find(x);
        if (e != null && e.word.equals(x)) return "verb".equals(Course.firstPos(e));
        return GermanVerbs.lemmas(x).contains(x) && finite(x, d);
    }

    /** When the learner's order is right but for one pronoun behind a noun or one time behind a place: that rule; else null. */
    private static Help oneMove(List<Integer> built, String sentence, List<String> p, List<int[]> parts, boolean fa, Dict d, Nouns n) {
        List<List<String>> right = null;
        for (int[] x : parts) for (int[] y : parts) {
            // (Heute sieht der Verkäufer ihn: a noun that is the subject may stand before it)
            boolean pronoun = x[2] == WordOrders.Kind.PRONOUN.ordinal() && y[2] == WordOrders.Kind.NOUN.ordinal() && y[3] != 2;
            // (zum ersten Mal in Berlin, in Berlin zum ersten Mal: both)
            boolean time = x[2] == WordOrders.Kind.TIME.ordinal() && !p.get(x[0]).equalsIgnoreCase("zum") && (y[2] == WordOrders.Kind.PLACE.ordinal() || y[3] == 1);
            if (!pronoun && !time) continue;
            int at = whole(built, x), to = whole(built, y);
            if (at < 0 || to < 0 || at < to) continue;
            List<Integer> moved = new ArrayList<>(built);
            List<Integer> part = moved.subList(at, at + x[1] - x[0]), copy = new ArrayList<>(part);
            part.clear();
            moved.addAll(to, copy);
            if (right == null) {
                right = new ArrayList<>(WordOrders.others(sentence, Lang.DE, d, n));
                right.add(p);
            }
            if (!WordOrders.among(words(moved, p), right)) continue;
            String a = String.join(" ", p.subList(x[0], x[1])), b = String.join(" ", p.subList(y[0], y[1]));
            if (pronoun) return new Help(fa ? "در اینجا ضمیر (" + a + ") قبل از اسم (" + b + ") می‌آید." : "The pronoun (" + a + ") comes before the noun (" + b + ") here.",
                    LESSON_MIDDLE, -1);
            return new Help(fa ? "در اینجا زمان (" + a + ") قبل از مکان (" + b + ") می‌آید." : "The time (" + a + ") comes before the place (" + b + ") here.", LESSON_MIDDLE, -1);
        }
        return null;
    }

    /** Where the part {first piece, end, …} stands in the order built, in one piece; -1 when it does not. */
    private static int whole(List<Integer> built, int[] part) {
        int at = built.indexOf(part[0]);
        for (int i = part[0]; i < part[1]; i++) if (at + i - part[0] >= built.size() || built.get(at + i - part[0]) != i) return -1;
        return at;
    }

    private static List<String> words(List<Integer> order, List<String> p) {
        List<String> out = new ArrayList<>();
        for (int i : order) out.add(p.get(i));
        return out;
    }

    // ------------------------------------------------------------------ English

    /** I went yesterday to the cinema: right but for the time, which goes to the end; or null. */
    private static Help timeBetween(List<Integer> built, String sentence, List<String> p, boolean fa, Dict d) {
        int[] t = WordOrders.time(sentence, p, d);
        // His tone was now very different, she at first liked it: these stand in the middle too
        if (t == null || Arrays.asList("now", "nowadays", "afterwards").contains(p.get(t[0]).toLowerCase(Locale.ROOT)) || p.get(t[1] - 1).toLowerCase(Locale.ROOT).equals("first")) return null;
        int at = whole(built, t);
        if (at <= 0 || at + t[1] - t[0] == built.size()) return null;
        List<Integer> moved = new ArrayList<>(built);
        List<Integer> part = moved.subList(at, at + t[1] - t[0]), copy = new ArrayList<>(part);
        part.clear();
        moved.addAll(copy);
        List<List<String>> right = new ArrayList<>(WordOrders.others(sentence, Lang.EN, d, null));
        right.add(p);
        if (!WordOrders.among(words(moved, p), right)) return null;
        String a = String.join(" ", p.subList(t[0], t[1]));
        if (t[0] == 0) return new Help(fa ? "در اینجا زمان (" + a + ") در اول یا آخر جمله می‌آید." : "The time (" + a + ") comes at the beginning or at the end here.", LESSON_EN, -1);
        return new Help(fa ? "در اینجا زمان (" + a + ") به آخر جمله می‌رود." : "The time (" + a + ") goes to the end here.", LESSON_EN, -1);
    }

    /** Words that may stand between a subject and its verb (I often go), besides those in -ly. */
    private static final Set<String> E_BETWEEN = new HashSet<>(Arrays.asList("always", "often", "never", "ever", "also", "just", "still", "sometimes",
            "then", "now", "soon", "already", "only", "even", "almost", "not", "both", "all", "seldom", "first", "however", "perhaps", "maybe", "once"));

    /** Words that may start something that belongs to a noun (a card for the girl who plays chess). */
    private static final Set<String> E_OF_NOUN = new HashSet<>(Arrays.asList("for", "of", "with", "in", "on", "at", "from", "to", "about", "near", "behind",
            "under", "next", "without", "who", "which", "that", "and", "or"));

    /**
     * Whether the order built breaks the rule of the English subject and verb for sure: {@code sv} is {the subject's first
     * piece, its end, the verb}. The verb before its subject (in a question: after it), or another
     * part of the sentence between them.
     */
    private static boolean apart(List<Integer> built, int[] sv, List<String> p) {
        int v = built.indexOf(sv[2]);
        boolean question = sv[2] < sv[0];
        int last = -1;
        for (int i = sv[0]; i < sv[1]; i++) {
            int at = built.indexOf(i);
            // “…,” says Ali: said both ways
            if (question ? at < v : at > v) return question || !WordOrders.E_SAYING.contains(p.get(sv[2]).toLowerCase(Locale.ROOT));
            last = Math.max(last, at);
        }
        if (question) return false;
        boolean other = false;
        for (int i = last + 1; i < v; i++) {
            String x = p.get(built.get(i)).toLowerCase(Locale.ROOT);
            other |= !E_BETWEEN.contains(x) && !x.endsWith("ly");
        }
        if (!other) return false;
        // The old man in a small house lives: what follows a noun may belong to it
        return sv[1] - sv[0] == 1 && WordOrders.E_SUBJECTS.contains(p.get(sv[0]).toLowerCase(Locale.ROOT))
                || !E_OF_NOUN.contains(p.get(built.get(last + 1)).toLowerCase(Locale.ROOT));
    }

    /** The sentence's pieces in the order built (equal words: those in place first); null when the words are others. */
    private static List<Integer> built(List<String> chosen, List<String> p) {
        boolean[] off = outOfPlace(chosen, p);
        Integer[] out = new Integer[chosen.size()];
        boolean[] used = new boolean[p.size()];
        int j = 0;
        for (int i = 0; i < out.length; i++) {
            if (off[i]) continue;
            while (j < p.size() && !same(chosen.get(i), p.get(j))) j++;
            if (j >= p.size()) return null;
            out[i] = j;
            used[j++] = true;
        }
        for (int i = 0; i < out.length; i++) {
            for (int k = 0; k < p.size() && out[i] == null; k++) if (!used[k] && same(chosen.get(i), p.get(k))) {
                out[i] = k;
                used[k] = true;
            }
            if (out[i] == null) return null;
        }
        // of two equal words each is the one whose neighbours it has (weil ich krank bin | ich bleibe)
        for (int i = 0; i < out.length; i++)
            for (int k = i + 1; k < out.length; k++) if (same(chosen.get(i), chosen.get(k))) {
                int now = beside(out, i) + beside(out, k);
                swap(out, i, k);
                if (beside(out, i) + beside(out, k) <= now) swap(out, i, k);
            }
        return out.length == p.size() ? Arrays.asList(out) : null;
    }

    private static void swap(Integer[] a, int i, int k) {
        Integer x = a[i];
        a[i] = a[k];
        a[k] = x;
    }

    /** How many neighbours of the piece at {@code i} are its neighbours in the sentence too. */
    private static int beside(Integer[] a, int i) {
        return (i > 0 && a[i - 1] == a[i] - 1 ? 1 : 0) + (i + 1 < a.length && a[i + 1] == a[i] + 1 ? 1 : 0);
    }

    /** Whether the pieces {@code from} to {@code to} and no others of the sentence s to e stand before {@code verb}. */
    private static boolean wholeBefore(List<Integer> built, int from, int to, int verb, int s, int e) {
        List<Integer> before = new ArrayList<>(built.subList(0, built.indexOf(verb)));
        before.removeIf(i -> i < s || i >= e);
        if (before.size() != to - from + 1) return false;
        for (int i : before) if (i < from || i > to) return false;
        return true;
    }

    /**
     * Whether the verb of the rule {@code h} (of the sentence s to e) breaks it in the order built, for sure: with
     * nothing or more than one part before it in a main clause (Heute ich gehe …), not first in a question or command,
     * not after all words of its clause with weil, dass …
     */
    private static boolean misplaced(List<Integer> built, Help h, int s, int e, List<int[]> parts, Words w) {
        int at = built.indexOf(h.verb);
        Set<Integer> before = new HashSet<>();
        for (int i : built.subList(0, at)) if (i >= s && i < e) before.add(i);
        Set<Integer> right = new HashSet<>();
        for (int i = s; i < h.verb; i++) right.add(i);
        if (h.place == Place.LAST) {
            for (int i = h.from; i < h.verb; i++) if (!before.contains(i)) return true;
            return false;
        }
        // Bitte rufen Sie …!
        if (h.place == Place.FIRST) before.removeIf(i -> w.low(i).equals("bitte"));
        if (h.place != Place.SECOND) return !(h.place == Place.FIRST ? right.containsAll(before) : right.equals(before));
        // who says it (sagt er): the verb right after the quote, or that part first (er sagt …)
        boolean says = h.verb == s || w.gap[e].contains(":") || w.gap[e].contains("„");
        if (before.isEmpty()) return !says || at == 0;
        if (h.verb == s && before.size() < at) return true;
        // Auch Leila kommt; bitte ich brauche …: the small word goes with the part, or stands outside
        int first = built.get(0) >= s && built.get(0) < e ? built.get(0) : -1;
        if (before.size() > 1 && first >= 0 && first != 0 && AT_FRONT.contains(w.low(first))) before.remove(first);
        if (right.equals(before)) return false;
        // one part of the sentence before the verb is right, whichever it is (an und, aber before it does not count)
        Set<Integer> part = new HashSet<>(before);
        int start = e;
        for (int[] x : parts) if (x[0] >= s) start = Math.min(start, x[0]);
        // ich ins Kino gehe: a pronoun and something else
        boolean pronoun = false, joined = false;
        for (int i = s; start < e && i < start; i++) part.remove(i);
        if (part.isEmpty()) return true;
        for (int i : part) {
            pronoun |= SUBJECT_ONLY.contains(w.low(i));
            joined |= w.low(i).equals("und") || w.low(i).equals("oder") || w.low(i).equals("selbst") || w.low(i).equals("alle");
        }
        if (pronoun && !joined && part.size() > 1) return true;
        for (int[] x : parts) {
            Set<Integer> one = new HashSet<>();
            for (int i = x[0]; i < x[1]; i++) one.add(i);
            if (one.equals(part)) return false;
        }
        if (CLAUSE_JOINS.contains(w.low(s)) && before.size() > 1) before.remove(s);
        int min = java.util.Collections.min(before), max = java.util.Collections.max(before);
        // side by side in the sentence, its parts not known: it may be one part
        return max - min >= before.size();
    }

    /** Small words said before the first part of a sentence. */
    private static final Set<String> AT_FRONT = new HashSet<>(Arrays.asList("auch", "nur", "sogar", "bitte"));
    /** Pronouns that are a sentence's subject and nothing else. */
    private static final Set<String> SUBJECT_ONLY = new HashSet<>(Arrays.asList("ich", "du", "er", "wir", "man"));

    /** The rule of the main clause, with its verb at {@code verb} (or -1). */
    private static Help v2(boolean fa, int verb) {
        return new Help(fa ? "در جمله‌ی اصلی، فعل صرف‌شده در جایگاه دوم می‌آید، نه مثل فارسی در آخر جمله. جایگاه دوم یعنی بخش دوم جمله، نه همیشه کلمه‌ی دوم."
                : "In a German main clause the conjugated verb is the second part of the sentence (not always the second word): Heute gehe ich …, Der alte Mann geht … — not last, as in Persian.",
                LESSON_V2, verb);
    }

    /** The explanation of the pieces {@code s} to {@code e} (not included): one sentence, or a reporting clause. */
    private static Help unit(Words w, int s, int e, boolean reporting, boolean fa, Dict d) {
        // „Nein“, sagt er: the quote is the first part, the verb comes right after it
        if (reporting) return verbAt(w, s, s, d) ? v2(fa, s) : null;
        if (e - s < 2) return null;
        // a clause with weil, dass, wenn …: its verb at the end of the clause
        Help sub = subordinate(w, s, e, fa, d);
        return sub != null ? sub : main(w, s, e, fa, d);
    }

    /** The rule of the sentence {@code s} to {@code e} itself, not of a clause with weil, dass … in it. */
    private static Help main(Words w, int s, int e, boolean fa, Dict d) {
        String end = w.gap[e];
        boolean question = end.indexOf('?') >= 0, bang = !question && end.indexOf('!') >= 0;
        // Ja, … / Entschuldigung, … / Tom, …: the clause starts after them
        int o = afterInterjections(w, s, e, d);
        if (e - o < 2) return null;
        List<String> q = w.p.subList(o, e);
        // a command: the verb first (Komm bitte! Kommen Sie bitte herein!)
        int imp = command(q, question, bang, d);
        if (imp >= 0) {
            return new Help(fa ? "جمله‌ی امری با فعل شروع می‌شود." : "In a command the verb comes first.", LESSON_IMP, o + imp, Place.FIRST, s);
        }
        if (question && verbFirst(q, d)) {
            return new Help(fa ? "سؤالی که جوابش بله یا نه است، با فعل صرف‌شده شروع می‌شود."
                    : "In a yes/no question the conjugated verb comes first.", LESSON_V2, o, Place.FIRST, s);
        }
        int qw = question ? questionWord(q) : -1;
        if (qw >= 0) {
            return new Help(fa ? "این سؤال با کلمه‌ی پرسشی شروع می‌شود، یا با عبارتی مثل wie alt و welches Buch. فعل صرف‌شده بلافاصله بعد از آن می‌آید."
                    : "In a W-question the question word (or a phrase like wie alt, welches Buch) comes first and the conjugated verb comes second, right after it.",
                    LESSON_V2, questionVerb(w, o + qw, e, s, d), Place.AFTER_W, s);
        }
        // no question, yet a clause of its own first: a question word (Wer mehr hat, zahlt mehr), weil, als …
        // (Als sie zurückkamen, zeigte …) or um … zu (Um die Miete zu bezahlen, arbeitete er …); the verb of the
        // sentence comes right after its comma. A question word without a comma (Wie schön das ist!): nothing sure.
        int b = CLAUSE_JOINS.contains(w.low(o)) && o + 2 < e ? o + 1 : o;               // Doch als sie ankamen, …
        String l = w.low(b);
        boolean wq = W_WORDS.contains(l), zu = ZU_CLAUSES.contains(l);
        // als before a noun is no clause (Als Mitglied bekommt man …)
        boolean clause = SUBORDINATORS.contains(l) && !l.equals("damit") && !(l.equals("als") && alsPhrase(w, b, e, s, d));
        if (!question && (wq || zu || clause)) {
            int c = -1;
            for (int i = b + 1; i < e && c < 0; i++) if (w.breakBefore(i) && w.depth[i] == w.depth[b]) c = i;
            if (c >= 0 && w.gap[c].contains(",") && (!zu || c - 2 > b && w.low(c - 2).equals("zu")))
                return v2(fa, verbAt(w, c, s, d) ? c : -1);
            if (wq) return null;
        }
        // after a part of its own (Wenn ja, komme ich): the verb right after the comma
        if (o > s && !question && verbAt(w, o, s, d)) return v2(fa, o);
        // a clause with weil, als … whose verb is not known: never one of its words as the verb of the sentence
        if (clause) return v2(fa, -1);
        // a sentence that starts with a verb and is none of the above: the rule only
        return v2(fa, verbFirst(q, d) ? -1 : mainVerb(w, o, e, s, d));
    }

    /**
     * A clause with weil, dass, wenn … among the pieces {@code s} to {@code e}, and its verb at its end; or null.
     * A clause ends at a comma, dash, colon, semicolon or bracket; a quote inside it is passed over (Wenn Reza
     * „Ach, …“ sagt). A clause whose last word is no verb form shows nothing (Wenn ja, …), nor a zu-infinitive
     * (Angst, als Querulant zu gelten) or "als" with the verb right after it (als würde sie lesen: als ob).
     */
    private static Help subordinate(Words w, int s, int e, boolean fa, Dict d) {
        List<List<Integer>> clauses = new ArrayList<>();
        int max = 8;
        int[] cur = new int[max];
        boolean[] broken = new boolean[max];
        Arrays.fill(cur, -1);
        for (int i = s; i < e; i++) {
            if (i > s) {
                String g = w.gap[i];
                int dp = w.depth[i - 1];
                for (int k = 0; k < g.length(); k++) {
                    char c = g.charAt(k);
                    int nd = quote(c, dp);
                    if (nd != dp) broken[Math.min(Math.max(nd, dp), max - 1)] = true;   // a quote starts or ends
                    else if (",;:–—()".indexOf(c) >= 0) for (int x = Math.min(dp, max - 1); x < max; x++) broken[x] = true;
                    dp = nd;
                }
                if (g.contains(" - ")) for (int x = Math.min(dp, max - 1); x < max; x++) broken[x] = true;
            }
            int dd = Math.min(w.depth[i], max - 1);
            for (int x = dd + 1; x < max; x++) broken[x] = true;               // a word outside ends a quote's clause
            if (cur[dd] < 0 || broken[dd]) {
                clauses.add(new ArrayList<>());
                cur[dd] = clauses.size() - 1;
                broken[dd] = false;
            }
            clauses.get(cur[dd]).add(i);
        }
        for (List<Integer> c : clauses) {
            for (int k = 0; k < c.size() && k < 2; k++) {
                int at = c.get(k);
                String word = w.p.get(at), low = w.low(at);
                if (!SUBORDINATORS.contains(low)) continue;
                // only at the start of a clause: first, or after und / aber / oder (not: ich bin damit zufrieden)
                if (k == 1 && !CLAUSE_JOINS.contains(w.low(c.get(0)))) continue;
                // in small letters, unless it starts the sentence or a quote (die Ehe is no ehe)
                boolean first = k == 0 && (at == s || w.gap[at].contains("„") || w.gap[at].contains(":"));
                if (!first && Character.isUpperCase(word.charAt(0))) continue;
                // a subject and a verb after it (not: wenn möglich, als Kind)
                if (c.size() - 1 - k < 2) continue;
                // damit is mostly "with it" (Was machst du damit? Damit kann ich nichts anfangen): only after a comma
                if (low.equals("damit") && (k != 0 || !w.gap[at].contains(","))) continue;
                // als with the verb right after it is als ob (tat so, als würde sie lesen); als + a noun and the verb
                // is no clause (Als Selbstständige müsste sie …)
                if (low.equals("als") && (finite(w.p.get(c.get(k + 1)), d) || alsPhrase(w, c.get(k), e, s, d))) continue;
                int last = c.get(c.size() - 1);
                // a zu-infinitive is no clause with a conjugated verb (Angst, als Querulant zu gelten)
                if (w.low(c.get(c.size() - 2)).equals("zu")) continue;
                // the clause's last word must be a verb form ("…, weil ich krank bin"), else there is no rule to show
                if (w.upper(last) || !clauseVerb(w.p.get(last), d)) continue;
                return new Help(fa ? "بعد از «" + low + "» فعل صرف‌شده به آخر جمله‌ی وابسته می‌رود، درست مثل فارسی."
                        : "After “" + low + "” the conjugated verb goes to the end of that part of the sentence (the subordinate clause) — just like in Persian.",
                        LESSON_WEIL, last, Place.LAST, at);
            }
        }
        return null;
    }

    /**
     * Whether "als" at piece {@code a} goes with a noun, the verb of the sentence right after it (Als Kind wohnte
     * ich …, Als Mitglied bekommt man …), not a clause (Als Fatemeh ihre Tochter sah, …).
     */
    private static boolean alsPhrase(Words w, int a, int e, int s, Dict d) {
        return a + 2 < e && w.upper(a + 1) && !w.p.get(a + 1).equals("Sie") && !w.breakBefore(a + 2)
                && verbAt(w, a + 2, s, d);
    }

    /** Konjunktiv I forms of reported speech (…, dass er krank sei): verbs at the end of a clause. */
    private static final Set<String> REPORTED = new HashSet<>(Arrays.asList("sei", "seiest", "seien", "könne",
            "müsse", "wolle", "solle", "dürfe", "möge", "wisse", "gebe", "komme", "habe", "werde"));

    /** Separable prefixes: at the end of a clause the verb is one word with them (…, bevor sie anrief). */
    private static final String[] SEPARABLE = {"zurück", "zusammen", "weiter", "vorbei", "davon", "heraus", "herein",
            "hinaus", "hinein", "herunter", "nach", "fest", "teil", "statt", "schwer", "frei", "weg", "auf", "aus",
            "bei", "ein", "mit", "vor", "her", "hin", "los", "ab", "an", "zu", "um"};

    /** The conjugated verb at the end of a subordinate clause: a verb form, also with its prefix or in Konjunktiv I. */
    static boolean clauseVerb(String word, Dict d) {
        if (notVerb(word)) return false;
        String w = word.toLowerCase(Locale.GERMAN);
        if (finite(w, d) || REPORTED.contains(w)) return true;
        for (String pre : SEPARABLE) {
            if (!w.startsWith(pre) || w.length() < pre.length() + 3) continue;
            String rest = w.substring(pre.length());
            // not an infinitive (…, und Geld zurücklegen): only a form with an ending of its own (anrief, aufpasst)
            if (rest.startsWith("ge") || rest.startsWith("zu") || GermanVerbs.lemmas(rest).contains(rest)) continue;
            if (finite(rest, d)) return true;
        }
        return false;
    }

    /**
     * Where the clause starts after words set off by a comma (or a colon) before it, which have no verb (Ja, …,
     * Entschuldigung, …, Tom, …, Wenn ja, …, Tatsächlich: …): at most twice, three words each; else {@code s}.
     */
    static int afterInterjections(Words w, int s, int e, Dict d) {
        int o = s;
        for (int round = 0; round < 2; round++) {
            int c = -1;
            for (int i = o + 1; i < e && i <= o + 3; i++) {
                if (!w.breakBefore(i)) continue;
                if ((w.gap[i].contains(",") || w.gap[i].trim().equals(":")) && w.depth[i] == w.depth[o]) c = i;
                break;
            }
            if (c < 0 || c >= e - 1) break;
            // a relative clause or a noun after the comma, no clause of its own (Der Mann, der dort wohnt, …;
            // Sabine, die als Buchhalterin arbeitete, …; Herr Albrecht, der Koordinator, …); but Danke, das ist nett
            if (article(w.p.get(c)) && !(c + 2 < e && verbAt(w, c + 1, s, d) && !w.breakBefore(c + 2))) break;
            for (int i = o; i < c; i++) {
                String x = w.p.get(i);
                if (!notVerb(x) && finite(x, d)) return o;
                // a small word after the first is a verb or adverb of a clause (Tom lachte, …), but for a few
                // (Wenn ja, Na gut, Ach so)
                if (i > o && !Character.isUpperCase(x.charAt(0)) && !SHORT_ANSWERS.contains(x.toLowerCase(Locale.GERMAN))
                        && !SUBORDINATORS.contains(w.low(o))) return o;
            }
            o = c;
        }
        return o;
    }

    /** Small words in a part set off before the clause (Wenn ja, …; Na gut, …; Ach so, …). */
    private static final Set<String> SHORT_ANSWERS = new HashSet<>(Arrays.asList("ja", "nein", "so", "gut", "bitte",
            "danke", "doch", "klar", "mal", "schon", "okay", "ok"));

    /** A conjugated verb at piece i: a verb form, not an article or possessive; a capital after {@code s} is a noun. */
    static boolean verbAt(Words w, int i, int s, Dict d) {
        String x = w.p.get(i);
        if (i > s && Character.isUpperCase(x.charAt(0))) return false;
        if (notVerb(x)) return false;
        return finite(x, d);
    }

    /**
     * The verb of a main clause from piece {@code o}, or -1: the word right after its first part, which is one
     * word (Heute gehe ich), names (Herr Becker sagt), or a phrase with an article or a preposition up to its
     * noun (Der alte Mann geht, In einer engen Straße parkten, Mit meinen Freunden spiele ich, Bei uns gibt es);
     * not a participle at the end (Alles verstanden?). Else the first verb form, as {@link #scanVerb} finds it.
     */
    private static int mainVerb(Words w, int o, int e, int s, Dict d) {
        int j = o;
        if (CLAUSE_JOINS.contains(w.low(j)) || w.low(j).equals("sondern")) j++;       // Und er fährt …
        if (j + 1 >= e || w.breakBefore(j + 1)) return -1;
        String l0 = w.low(j);
        int k = j + 1;
        boolean prep = PREPOSITIONS.contains(l0);
        if (prep || article(l0)) {
            if (!prep && !w.upper(k) && finite(w.p.get(k), d) && !adjective(w, k, e)) {
                // the article as a pronoun: Das ist …, Die kommen morgen, Dieser sagte …
                return verbAt(w, k, s, d) ? k : -1;
            }
            if (prep && OBJECTS.contains(w.low(k))) {
                k++;
            } else {
                // up to the noun: articles, numbers and adjectives first (einer engen Straße, 8 Uhr); a verb
                // form not right after an article or preposition ends a phrase without a noun (Um halb acht
                // fahre ich, Die beiden hatten …)
                while (k < e && k < j + 5 && !w.upper(k) && !w.breakBefore(k)) {
                    if (SUBJECTS.contains(w.low(k))) return -1;                        // a clause (Seit ich …)
                    String prev = w.low(k - 1);
                    if (k > j + 1 && !article(prev) && !PREPOSITIONS.contains(prev) && verbAt(w, k, s, d)) return k;
                    k++;
                }
                while (k < e && w.upper(k) && !w.breakBefore(k)) k++;
            }
        } else {
            // names and other capitalised words go together: Herr Becker sagt, Nächsten Freitag frage ich
            while (k < e && w.upper(k) && !w.breakBefore(k)) k++;
        }
        if (k < e && !w.breakBefore(k) && !(k == e - 1 && participle(w.p.get(k))) && verbAt(w, k, s, d)) return k;
        return scanVerb(w, o, e, s, d);
    }

    /**
     * The first verb form among the first words of a main clause whose first part is longer (Eine Woche später
     * unterschreibt sie …, Arash und ich decken …), or -1. Never a word right after an article or preposition
     * (einer engen Straße), the last word of a longer clause or a participle at the end (gegessen, verstanden),
     * nor past a comma, dash or quote (Das Haus, das wir kauften, …).
     */
    private static int scanVerb(Words w, int o, int e, int s, Dict d) {
        for (int i = o + 1; i < e && i < o + 7; i++) {
            if (w.breakBefore(i)) return -1;
            String prev = w.low(i - 1);
            if (article(prev) || PREPOSITIONS.contains(prev)) continue;
            if (e - o > 2 && i == e - 1) return -1;
            if (!verbAt(w, i, s, d)) continue;
            // an infinitive or participle at the end of its clause is the verb's second part (lass uns nicht
            // gegeneinander kämpfen, …)
            String x = w.low(i);
            if ((i + 1 >= e || w.breakBefore(i + 1)) && (GermanVerbs.lemmas(x).contains(x) || participle(x))) return -1;
            return i;
        }
        return -1;
    }

    /** Whether piece k is an adjective before a noun (das alte Haus), not a verb after a pronoun (das ist Ihre …). */
    private static boolean adjective(Words w, int k, int e) {
        String x = w.low(k);
        if (!(x.endsWith("e") || x.endsWith("en") || x.endsWith("er") || x.endsWith("es") || x.endsWith("em"))) return false;
        return k + 1 < e && w.upper(k + 1) && !w.breakBefore(k + 1) && !notVerb(w.p.get(k + 1)) && !w.p.get(k + 1).equals("Sie");
    }

    /**
     * The verb of a W-question whose question word is at {@code a}, or -1: right after the whole phrase (wie alt
     * bist, wie lange dauert, welches Buch liest, was für ein Auto hast, um wie viel Uhr beginnt).
     */
    static int questionVerb(Words w, int a, int e, int s, Dict d) {
        String wq = w.low(a);
        int k = a + 1;
        if (wq.equals("wie")) {
            while (k < e && WIE_PHRASE.contains(w.low(k))) k++;
        } else if (wq.startsWith("welch") || wq.equals("wessen") || wq.equals("was") && k < e && w.low(k).equals("für")) {
            if (wq.equals("was")) k++;
            while (k < e && k < a + 5 && !w.upper(k) && !w.breakBefore(k)) k++;
        }
        // the noun of the phrase (welches Buch, wie viel Uhr), not the formal Sie
        while (k < e && w.upper(k) && !w.p.get(k).equals("Sie") && !w.breakBefore(k)) k++;
        if (k >= e || w.breakBefore(k)) return -1;
        if (verbAt(w, k, s, d)) return k;
        // wo wohnst du?: right after a question word of its own and before its subject, when the verb is not known
        if (k == a + 1 && k + 1 < e && !w.upper(k) && !notVerb(w.p.get(k))
                && (SUBJECTS.contains(w.low(k + 1)) || w.p.get(k + 1).equals("Sie") || article(w.p.get(k + 1)))) return k;
        return -1;
    }

    /**
     * Whether the first word is the conjugated verb: a verb form, not an article or possessive, and not a noun
     * the dictionary knows (Essen ist …, Leben ist …) unless a subject pronoun follows (Essen wir?).
     */
    static boolean verbFirst(List<String> p, Dict d) {
        String w = p.get(0);
        if (notVerb(w) || !finite(w, d)) return false;
        Dict.Entry e = d == null ? null : d.exact(w);
        boolean noun = e != null && "noun".equals(Course.firstPos(e));
        return !noun || p.size() > 1 && SUBJECTS.contains(p.get(1).toLowerCase(Locale.GERMAN));
    }

    /**
     * The place of the verb of a command, or -1: "Kommen Sie bitte herein!", "Bitte rufen Sie mich an.", "Nimm
     * den Bus.", and with "!" "Warte auf mich!", "Arbeite nicht so viel!", "Mach das Fenster zu!", "Gehen wir!".
     * A sentence that only might be one is not ({@code -1}), nor a question („Haben Sie Zeit?“).
     */
    static int command(List<String> p, boolean question, boolean bang, Dict d) {
        if (question) return -1;
        // und, aber … before it: Aber lass uns …, Und komm bald wieder!
        int j = CLAUSE_JOINS.contains(p.get(0).toLowerCase(Locale.GERMAN)) && p.size() > 2 ? 1 : 0;
        if (j > 0) {
            int c = command(p.subList(1, p.size()), false, bang, d);
            return c < 0 ? -1 : c + 1;
        }
        int i = p.get(0).equalsIgnoreCase("bitte") && p.size() > 2 ? 1 : 0;
        String w = p.get(i), low = w.toLowerCase(Locale.GERMAN);
        if (notVerb(w)) return -1;
        String next = i + 1 < p.size() ? p.get(i + 1) : "", after = i + 2 < p.size() ? p.get(i + 2) : "";
        // the Sie (or wir) form: an infinitive-like verb right before Sie; with nothing after it only with "!"
        // („Wissen Sie“, sagte sie: you know)
        if ((next.equals("Sie") || bang && next.equals("wir")) && (bang || after.length() > 0) && low.endsWith("en")
                && finite(low, d)) return i;
        // a form that is only a du-imperative (komm, geh, nimm, lies); without "!" only when the dictionary does
        // not have it as another word (heiß is also hot)
        if (GermanVerbs.isImperativeOnly(low)) {
            Dict.Entry e = d == null ? null : d.exact(low);
            if (bang || d != null && (e == null || "verb".equals(Course.firstPos(e)))) return i;
        }
        if (!bang || i != 0) return -1;
        String nl = next.toLowerCase(Locale.GERMAN);
        // das before a noun is its article (Mach das Fenster zu!), not the subject (Ist das schön!)
        boolean subject = SUBJECTS.contains(nl) || nl.equals("das") && !(after.length() > 0 && Character.isUpperCase(after.charAt(0)));
        // warte auf mich! (not: ist das schön!, Schönen Tag noch!)
        if (verbFirst(p, d)) return subject || low.endsWith("en") ? -1 : 0;
        // a du form in -e that is also a noun: Rede nicht! (not: Ruhe bitte!)
        if (low.endsWith("e") && finite(low, d) && AFTER_COMMAND.contains(nl)) return 0;
        // the du form of a regular verb, its stem: mach, sag, hör, kauf (machen, sagen, hören, kaufen); a noun
        // too (der Kauf) when its object follows (Kauf das Brot!)
        if (SUBJECTS.contains(nl) || low.length() <= 2 || finite(low, d) || !finite(low + "en", d) || d == null) return -1;
        boolean noun = d.exact(w) != null || d.exact(low) != null;
        return !noun || article(next) || AFTER_COMMAND.contains(nl) ? 0 : -1;
    }

    /**
     * Where the question word (or phrase: wie alt, welches Buch, was für ein Auto, um wie viel Uhr) of a
     * W-question starts, or -1 when the sentence does not start with one.
     */
    static int questionWord(List<String> p) {
        String w0 = p.get(0).toLowerCase(Locale.GERMAN);
        if (W_WORDS.contains(w0)) return 0;
        return p.size() > 2 && BEFORE_W.contains(w0) && W_WORDS.contains(p.get(1).toLowerCase(Locale.GERMAN)) ? 1 : -1;
    }
}
