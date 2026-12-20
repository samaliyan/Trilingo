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
 * marked where it is sure; else only the rule is said, or nothing. Pure Java.
 */
final class OrderHelp {
    private OrderHelp() {
    }

    /** The lessons the explanations open. */
    static final String LESSON_V2 = "de-word-order-v2", LESSON_WEIL = "de-weil-dass", LESSON_EN = "en-word-order",
            LESSON_IMP = "de-imperative";

    /**
     * German words after which the conjugated verb goes to the end of its clause (when they start the clause;
     * damit only after a comma, als only with a verb at the clause's end).
     */
    static final Set<String> SUBORDINATORS = new HashSet<>(Arrays.asList("weil", "dass", "wenn", "ob", "obwohl",
            "damit", "bevor", "nachdem", "falls", "sobald", "sodass", "ehe", "als"));

    /** German question words: the verb comes right after them. */
    private static final Set<String> W_WORDS = new HashSet<>(Arrays.asList("wer", "was", "wo", "wann", "wie", "warum",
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

        Help(String text, String lesson, int verb) {
            this.text = text;
            this.lesson = lesson;
            this.verb = verb;
        }
    }

    /**
     * For each tile placed ({@code chosen}, in the order placed), whether it is out of place: not one of the
     * longest run of tiles that are in the sentence's order (capitals do not count).
     */
    static boolean[] outOfPlace(List<String> chosen, String sentence) {
        List<String> right = SentenceDrills.pieces(sentence);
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
    private static boolean participle(String word) {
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
    private static boolean notVerb(String word) {
        return NOT_VERBS.contains(word.toLowerCase(Locale.GERMAN));
    }

    /** An article or possessive (not bitte or danke): the words after it belong to its noun. */
    private static boolean article(String word) {
        String w = word.toLowerCase(Locale.GERMAN);
        return NOT_VERBS.contains(w) && !w.equals("bitte") && !w.equals("danke");
    }

    /** Subject pronouns: the word before one at the start of a question is its verb (Essen wir heute?). */
    private static final Set<String> SUBJECTS = new HashSet<>(Arrays.asList("ich", "du", "er", "sie", "es", "wir",
            "ihr", "man"));

    /** Object pronouns: after a preposition they end the first part (Bei uns gibt es …, Mit ihm spreche ich …). */
    private static final Set<String> OBJECTS = new HashSet<>(Arrays.asList("mir", "dir", "ihm", "ihr", "uns", "euch",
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
    private static final Set<String> CLAUSE_JOINS = new HashSet<>(Arrays.asList("und", "aber", "oder", "denn", "doch"));

    /** Words that start a zu-infinitive clause (um … zu, ohne … zu, statt … zu). */
    private static final Set<String> ZU_CLAUSES = new HashSet<>(Arrays.asList("um", "ohne", "statt", "anstatt"));

    /** Words after which a noun-like -e form is still a command (Rede nicht! Rede mit mir!), not "Ruhe bitte!". */
    private static final Set<String> AFTER_COMMAND = new HashSet<>(Arrays.asList("nicht", "mit", "doch", "mal",
            "endlich", "lauter", "langsamer", "mir", "mich", "uns"));

    /** Short words a full stop follows without ending the sentence (Dr. Müller, z. B.); a number too (am 3. Mai). */
    private static final Set<String> ABBREVIATIONS = new HashSet<>(Arrays.asList("dr", "nr", "hr", "fr", "prof", "st",
            "str", "ca", "bzw", "usw", "z", "b", "d", "h", "evtl", "ggf", "inkl", "vgl", "tel"));

    /** The words of a sentence (its pieces), the text before each, and how many quotes are open at each. */
    private static final class Words {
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
    private static List<int[]> units(Words w) {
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
            String svo = fa ? "ترتیب جمله در انگلیسی فاعل – فعل – مفعول است: فعل بعد از فاعل می‌آید، نه مثل فارسی در آخر جمله."
                    : "English order is subject – verb – object: the verb comes after the subject, not at the end as in Persian.";
            // a question: the helping verb before the subject (Where do you live? Can you help me?)
            if (question) svo += fa ? " در سؤال، فعل کمکی (do، is، can) قبل از فاعل می‌آید."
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

    /** The rule of the main clause, with its verb at {@code verb} (or -1). */
    private static Help v2(boolean fa, int verb) {
        return new Help(fa ? "در جمله‌ی اصلی، فعل صرف‌شده در جایگاه دوم می‌آید (بخش دوم جمله، نه لزوماً کلمه‌ی دوم)، نه در آخر جمله مثل فارسی."
                : "In a German main clause the conjugated verb is the second part of the sentence (not always the second word): Heute gehe ich …, Der alte Mann geht … — not last, as in Persian.",
                LESSON_V2, verb);
    }

    /** The explanation of the pieces {@code s} to {@code e} (not included): one sentence, or a reporting clause. */
    private static Help unit(Words w, int s, int e, boolean reporting, boolean fa, Dict d) {
        // „Nein“, sagt er: the quote is the first part, the verb comes right after it
        if (reporting) return verbAt(w, s, s, d) ? v2(fa, s) : null;
        if (e - s < 2) return null;
        String end = w.gap[e];
        boolean question = end.indexOf('?') >= 0, bang = !question && end.indexOf('!') >= 0;
        // a clause with weil, dass, wenn …: its verb at the end of the clause
        Help sub = subordinate(w, s, e, fa, d);
        if (sub != null) return sub;
        // Ja, … / Entschuldigung, … / Tom, …: the clause starts after them
        int o = afterInterjections(w, s, e, d);
        if (e - o < 2) return null;
        List<String> q = w.p.subList(o, e);
        // a command: the verb first (Komm bitte! Kommen Sie bitte herein!)
        int imp = command(q, question, bang, d);
        if (imp >= 0) {
            return new Help(fa ? "در جمله‌ی امری فعل اول می‌آید." : "In a command the verb comes first.", LESSON_IMP, o + imp);
        }
        if (question && verbFirst(q, d)) {
            return new Help(fa ? "در سؤال بله/خیر، فعل صرف‌شده اول جمله می‌آید."
                    : "In a yes/no question the conjugated verb comes first.", LESSON_V2, o);
        }
        int qw = question ? questionWord(q) : -1;
        if (qw >= 0) {
            return new Help(fa ? "در سؤال با کلمه‌ی پرسشی، کلمه‌ی پرسشی (یا عبارتی مثل wie alt یا welches Buch) اول می‌آید و فعل صرف‌شده در جایگاه دوم، بلافاصله بعد از آن."
                    : "In a W-question the question word (or a phrase like wie alt, welches Buch) comes first and the conjugated verb comes second, right after it.",
                    LESSON_V2, questionVerb(w, o + qw, e, s, d));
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
                return new Help(fa ? "بعد از «" + low + "» فعل صرف‌شده به آخر همان بخشِ جمله (جمله‌ی وابسته) می‌رود — درست مثل فارسی."
                        : "After “" + low + "” the conjugated verb goes to the end of that part of the sentence (the subordinate clause) — just like in Persian.",
                        LESSON_WEIL, last);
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
    private static boolean clauseVerb(String word, Dict d) {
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
    private static int afterInterjections(Words w, int s, int e, Dict d) {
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
    private static boolean verbAt(Words w, int i, int s, Dict d) {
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
    private static int questionVerb(Words w, int a, int e, int s, Dict d) {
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
    private static boolean verbFirst(List<String> p, Dict d) {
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
    private static int command(List<String> p, boolean question, boolean bang, Dict d) {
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
        if (verbFirst(p, d)) return subject ? -1 : 0;                             // warte auf mich! (not: ist das schön!)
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
    private static int questionWord(List<String> p) {
        String w0 = p.get(0).toLowerCase(Locale.GERMAN);
        if (W_WORDS.contains(w0)) return 0;
        return p.size() > 2 && BEFORE_W.contains(w0) && W_WORDS.contains(p.get(1).toLowerCase(Locale.GERMAN)) ? 1 : -1;
    }
}
