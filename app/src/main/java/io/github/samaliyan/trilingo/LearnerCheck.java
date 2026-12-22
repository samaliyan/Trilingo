package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The mistakes learners of German make most, found by the app itself on top of LanguageTool, which misses them
 * or takes them for a typo (Ich möchte dich nicht täusch → "keusch, Zeug"). Each is a general rule over the
 * built-in verb tables and dictionary, with the whole correction and a short explanation in English and
 * Persian:
 * <ul>
 * <li>an infinitive after a modal verb or zu (Ich kann gut schwimme → schwimmen);</li>
 * <li>the conjugated verb last after weil, dass, wenn, ob … (weil ich habe keine Zeit → weil ich keine Zeit habe);</li>
 * <li>the verb second in a main clause (Heute ich gehe → Heute gehe ich);</li>
 * <li>sein or haben in the perfect (Ich habe gegangen → Ich bin gegangen);</li>
 * <li>the participle of an irregular verb (gegeht → gegangen) and the participle after haben (habe … kaufen → gekauft);</li>
 * <li>a separable verb split in a main clause (Ich anrufe dich → Ich rufe dich an);</li>
 * <li>the verb's ending for its subject (Er wohnen → Er wohnt).</li>
 * </ul>
 * A rule speaks only when it is sure: the subject a pronoun (or an article and a noun), the verb one the tables
 * or the dictionary know. Anything else is left to LanguageTool. Pure Java (tested).
 */
final class LearnerCheck {
    private LearnerCheck() { }

    static final String PREFIX = "TRILINGO_";

    /** A word of the sentence and where it is. */
    static final class Tok {
        final String text, low;
        final int start, end;
        /** A clause starts here (after , ; : . ! ? or und, oder, aber …). */
        boolean clauseStart;
        /** Right after und, oder, aber … (Mein Bruder und ich: maybe one subject, not a new clause). */
        boolean afterCoord;
        /** A number stands between this word and the one before (die 200 Euro, bei dem 33 Fragen). */
        boolean afterNumber;

        Tok(String text, int start) {
            this.text = text;
            this.low = text.toLowerCase(Locale.GERMAN);
            this.start = start;
            this.end = start + text.length();
        }
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}]+");
    private static final Set<String> COORD = set("und", "oder", "aber", "denn", "sondern", "doch");
    private static final Set<String> SUB = set("weil", "dass", "obwohl", "wenn", "ob", "damit", "bevor", "nachdem",
            "falls", "sodass", "seitdem", "sobald", "als", "während", "bis", "ehe", "obgleich");
    private static final Set<String> ADVERBS = set("heute", "morgen", "gestern", "jetzt", "dann", "danach", "später",
            "oft", "manchmal", "immer", "leider", "deshalb", "deswegen", "trotzdem", "zuerst", "hier", "dort", "abends",
            "morgens", "mittags", "nachmittags", "nachts", "bald", "plötzlich", "natürlich", "vielleicht", "endlich",
            "nun", "damals", "sonst", "darum", "daher", "außerdem", "anschließend", "schließlich", "zuletzt", "früher",
            "sofort", "gleich", "übermorgen", "vorgestern", "sonntags", "montags", "samstags");
    private static final Set<String> TIME_WORDS = set("abend", "früh", "morgen", "nachmittag", "mittag", "vormittag", "nacht");
    private static final Set<String> FRONT_PREPS = set("am", "im", "um", "nach", "vor", "seit", "in", "an", "bei", "letzte",
            "letzten", "letztes", "nächste", "nächsten", "nächstes", "diese", "diesen", "dieses", "jeden", "jede", "jedes");
    private static final Set<String> DETERMINERS = set("der", "die", "das", "mein", "meine", "dein", "deine", "sein", "seine",
            "ihr", "ihre", "unser", "unsere", "euer", "eure", "ein", "eine", "dieser", "diese", "dieses", "jeder", "jede");
    private static final String[] SEPARABLE = {"zusammen", "zurück", "vorbei", "weiter", "heraus", "herein", "hinaus",
            "hinein", "fern", "fest", "heim", "statt", "teil", "weg", "los", "auf", "aus", "ein", "mit", "vor", "nach",
            "her", "hin", "an", "ab", "zu", "dabei"};
    private static final Set<String> SEP_SET = new HashSet<>(Arrays.asList(SEPARABLE));

    private static final String[] HABEN_PRES = {"habe", "hast", "hat", "haben", "habt", "haben"};
    private static final String[] HABEN_PAST = {"hatte", "hattest", "hatte", "hatten", "hattet", "hatten"};
    private static final String[] SEIN_PRES = {"bin", "bist", "ist", "sind", "seid", "sind"};
    private static final String[] SEIN_PAST = {"war", "warst", "war", "waren", "wart", "waren"};
    private static final Set<String> MODAL_INF = set("können", "müssen", "wollen", "sollen", "dürfen", "mögen", "werden");
    private static final Set<String> MOECHTE = set("möchte", "möchtest", "möchten", "möchtet");

    /** Verbs that always form the perfect with sein (a change of place or state). */
    private static final Set<String> ALWAYS_SEIN = set("gehen", "kommen", "bleiben", "sein", "werden", "fallen", "sterben",
            "passieren", "geschehen", "aufstehen", "einschlafen", "aufwachen", "gelingen", "wachsen", "begegnen", "reisen",
            "wandern", "rennen", "steigen", "einsteigen", "aussteigen", "umsteigen", "ankommen", "abfahren", "aufwachsen",
            "erscheinen", "entstehen", "verschwinden", "sinken", "explodieren", "landen", "abreisen", "zurückkehren",
            "auswandern", "einwandern", "verreisen", "spazieren gehen", "laufen", "fahren", "fliegen", "schwimmen");
    /** Of those, the ones also used with an object and haben (Ich habe das Auto gefahren): only haben → sein is not said. */
    private static final Set<String> SEIN_OR_HABEN = set("fahren", "fliegen", "schwimmen", "laufen");
    /** Separable bases that keep sein: ankommen, ausgehen, hinfallen, einsteigen. */
    private static final Set<String> SEIN_BASES = set("gehen", "kommen", "bleiben", "fallen", "steigen", "laufen", "fahren", "fliegen");
    /** Verbs that never form the perfect with sein (for "Ich bin eine Pizza gegessen"). */
    private static final Set<String> ALWAYS_HABEN = set("essen", "trinken", "machen", "kaufen", "lernen", "arbeiten", "spielen",
            "schlafen", "sehen", "lesen", "schreiben", "sagen", "hören", "kochen", "besuchen", "fragen", "finden", "nehmen",
            "bekommen", "haben", "bezahlen", "putzen", "telefonieren", "studieren", "helfen", "sprechen", "singen", "tanzen",
            "frühstücken", "warten", "suchen", "trinken", "gewinnen", "verlieren", "vergessen", "brauchen", "denken", "wissen",
            "kennen", "zeigen", "schicken", "bringen", "geben", "anrufen", "fernsehen", "lachen", "weinen", "wohnen", "leben");
    /** Verbs whose infinitive stands for the participle after another infinitive (Ersatzinfinitiv): habe ihn kommen sehen. */
    private static final Set<String> ERSATZ = set("lassen", "sehen", "hören", "helfen", "können", "müssen", "wollen", "sollen",
            "dürfen", "mögen", "brauchen");

    private static final Set<String> PRONOUNS = set("ich", "du", "er", "sie", "es", "wir", "ihr", "man");

    /** Persons (0 ich … 5 sie/Sie) a subject pronoun can be; 0 when it is none. */
    static int persons(Tok t, boolean sentenceStart) {
        switch (t.low) {
            case "ich": return 1;
            case "du": return 1 << 1;
            case "er": case "es": case "man": return 1 << 2;
            case "wir": return 1 << 3;
            case "ihr": return 1 << 4;
            case "sie": return 1 << 2 | 1 << 5;
            default: return 0;
        }
    }

    /** Built-in knowledge: the dictionary (for verbs and other words). */
    interface Words {
        /** Whether this is a German verb in the infinitive (täuschen, anrufen). */
        boolean verb(String infinitive);

        /** Whether the word is a German word of another kind (gut, nicht, viel): not a verb form. */
        boolean otherWord(String word);

        /** The noun exactly as written (Haus, Kinder) with its gender, or null. */
        default Nouns.Info noun(String word) {
            return null;
        }

        /** The noun whose plural is spelled {@code word}, or null. */
        default Nouns.Info pluralNoun(String word) {
            return null;
        }
    }

    static Words words(Dict de) {
        return words(de, null);
    }

    static Words words(Dict de, Nouns nouns) {
        return new Words() {
            @Override public Nouns.Info pluralNoun(String word) {
                return nouns == null || word.isEmpty() ? null : nouns.pluralOf(word);
            }

            @Override public Nouns.Info noun(String word) {
                return nouns == null || word.isEmpty() || !Character.isUpperCase(word.charAt(0)) ? null : nouns.exact(word);
            }

            @Override public boolean verb(String inf) {
                if (inf == null || inf.length() < 3) return false;
                GermanVerbs.Parts p = GermanVerbs.analyze(inf);
                if (p == null) return false;
                if (GermanVerbs.isIrregular(p.base) && (p.sep.isEmpty() && p.insep.isEmpty() || dictVerb(inf))) return true;
                // a separable prefix on a verb of the tables (fernsehen, anfangen: the dictionary has Fernsehen only)
                if (!p.sep.isEmpty()) return true;
                return dictVerb(inf);
            }

            private boolean dictVerb(String inf) {
                Dict.Entry e = de == null ? null : de.find(inf);
                if (e == null || !e.word.equals(inf)) return false;
                for (List<Lookup.Sense> ss : e.targets.values())
                    for (Lookup.Sense s : ss) if ("verb".equalsIgnoreCase(s.pos)) return true;
                return false;
            }

            @Override public boolean otherWord(String w) {
                // habe is not die Habe, rufe not die Rufe: a small word is only its own small entry
                Dict.Entry e = de == null ? null : de.find(w);
                if (e == null || !e.word.equals(w)) return false;
                for (List<Lookup.Sense> ss : e.targets.values())
                    for (Lookup.Sense s : ss) if ("verb".equalsIgnoreCase(s.pos)) return false;
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ verbs

    /** The verb a word is a form of (täusch → täuschen, fährt → fahren, anrufe → anrufen), or null. */
    static String lemma(String low, Words w) {
        if (low.length() < 2 || w.otherWord(low)) return null;
        for (String l : GermanVerbs.lemmas(low)) if (w.verb(l)) return l;
        // a bare stem (täusch, mach): the du-imperative, or a form cut short
        if (w.verb(low + "en")) return low + "en";
        if (low.endsWith("e") && w.verb(low + "n")) return low + "n";
        if ((low.endsWith("el") || low.endsWith("er")) && w.verb(low + "n")) return low + "n";
        return null;
    }

    /** The present and past forms (first word: rufe of "rufe an") of a verb, [tense][person]; null if none. */
    static String[][] forms(String inf) {
        Conjugation c = GermanVerbs.conjugate(inf);
        if (c == null || c.tenses.size() < 2) return null;
        String[][] f = new String[2][6];
        for (int t = 0; t < 2; t++)
            for (int i = 0; i < 6; i++) {
                String x = c.tenses.get(t).forms[i];
                if (x.startsWith("ich ") || x.startsWith("du ")) x = x.substring(x.indexOf(' ') + 1);
                int sp = x.indexOf(' ');
                f[t][i] = (sp < 0 ? x : x.substring(0, sp)).toLowerCase(Locale.GERMAN);
            }
        return f;
    }

    static String participle(String inf) {
        Conjugation c = GermanVerbs.conjugate(inf);
        if (c == null) return null;
        for (Conjugation.Info i : c.info) if (i.label.equals("Participle")) return i.value.toLowerCase(Locale.GERMAN);
        return null;
    }

    /** Persons (bits) for which the word is a present or past form of the verb; -1 bits mark the tense in [1]. */
    static int[] finite(String low, String inf) {
        String[][] f = forms(inf);
        int[] out = {0, 0};
        if (f == null) return out;
        for (int t = 0; t < 2; t++) for (int i = 0; i < 6; i++) if (f[t][i].equals(low)) out[t] |= 1 << i;
        return out;
    }

    static boolean isFinite(String low, String inf, int persons) {
        int[] f = finite(low, inf);
        return ((f[0] | f[1]) & persons) != 0;
    }

    static boolean anyFinite(String low, String inf) {
        int[] f = finite(low, inf);
        return (f[0] | f[1]) != 0;
    }

    /** The finite form for the first person of {@code persons}, in the tense the word was in. */
    private static String formFor(String low, String inf, int persons) {
        String[][] f = forms(inf);
        if (f == null) return null;
        int[] was = finite(low, inf);
        int t = was[0] == 0 && was[1] != 0 ? 1 : 0;
        for (int i = 0; i < 6; i++) if ((persons & 1 << i) != 0) return f[t][i];
        return null;
    }

    private static boolean modal(String low) {
        if (MOECHTE.contains(low)) return true;
        for (String m : MODAL_INF) {
            int[] f = finite(low, m);
            if ((f[0] | f[1]) != 0) return true;
        }
        return false;
    }

    private static boolean haben(String low) {
        return Arrays.asList(HABEN_PRES).contains(low) || Arrays.asList(HABEN_PAST).contains(low);
    }

    private static boolean sein(String low) {
        return Arrays.asList(SEIN_PRES).contains(low) || Arrays.asList(SEIN_PAST).contains(low);
    }

    // ------------------------------------------------------------------ checking

    /** The mistakes the app's own rules find in a German sentence, in text order. */
    static List<Exercises.Issue> check(String s, Lang lang, Words w) {
        List<Exercises.Issue> out = new ArrayList<>();
        if (lang == Lang.EN && s != null) return EnglishCheck.check(s);
        if (lang != Lang.DE || s == null || w == null) return out;
        List<Tok> toks = tokens(s);
        List<List<Tok>> clauses = clauses(toks);
        for (int c = 0; c < clauses.size(); c++) {
            List<Tok> cl = clauses.get(c);
            if (cl.isEmpty()) continue;
            boolean sub = SUB.contains(cl.get(0).low);
            boolean first = cl.get(0) == toks.get(0) || startsSentence(s, cl.get(0));
            Exercises.Issue i;
            if (sub) {
                if ((i = verbLast(s, cl, w)) != null) out.add(i);
            } else {
                if (first && (i = verbSecond(s, cl, w)) != null) out.add(i);
                // after und with no verb before it (Mein Bruder und ich spielen): one subject of two, its verb plural
                boolean shared = cl.get(0).afterCoord && c > 0 && noVerb(clauses.get(c - 1), w);
                // after und an object and an infinitive of the modal before it (Ich will Deutsch lernen und die
                // Prüfung bestehen; Er könne … und eine Entschädigung verlangen): no subject and verb of its own
                Tok end = cl.get(cl.size() - 1);
                if (cl.get(0).afterCoord && c > 0 && hasModal(clauses.get(c - 1)) && end.text.equals(end.low)
                        && w.verb(end.low)) shared = true;
                if (!shared) {
                    if ((i = separable(s, cl, w)) != null) out.add(i);
                    else if ((i = agreement(s, cl, w)) != null) out.add(i);
                }
            }
            out.addAll(infinitive(s, cl, w));
            out.addAll(GermanCase.check(s, cl, w));
            List<Exercises.Issue> pp = participles(s, cl, w);
            // the helping verb is judged by the participle as corrected: "Er hat gekommt" is "Er ist gekommen",
            // not "Er hat gekommen"
            Tok last = cl.get(cl.size() - 1);
            String lastPp = last.low;
            for (Exercises.Issue x : pp) if (x.offset == last.start) lastPp = x.replacements.get(0);
            if ((i = perfectAux(cl, w, lastPp)) != null) out.add(i);
            out.addAll(pp);
        }
        // one mistake for a word: the first rule's
        List<Exercises.Issue> kept = new ArrayList<>();
        for (Exercises.Issue i : out) {
            boolean clash = false;
            for (Exercises.Issue k : kept) if (overlaps(i, k)) clash = true;
            if (!clash) kept.add(i);
        }
        Collections.sort(kept, (a, b) -> Integer.compare(a.offset, b.offset));
        return kept;
    }

    /** Whether the clause has a modal verb or werden, also in the Konjunktiv (könne, müsste, würde). */
    private static boolean hasModal(List<Tok> cl) {
        for (Tok t : cl) {
            if (modal(t.low)) return true;
            for (String m : MODAL_INF) if (subjunctive(t.low, m)) return true;
        }
        return false;
    }

    private static boolean noVerb(List<Tok> cl, Words w) {
        for (Tok t : cl) if (t.text.equals(t.low) && lemma(t.low, w) != null) return false;
        return true;
    }

    static boolean overlaps(Exercises.Issue a, Exercises.Issue b) {
        int ae = a.offset + Math.max(1, a.length), be = b.offset + Math.max(1, b.length);
        return a.offset < be && b.offset < ae;
    }

    static List<Tok> tokens(String s) {
        List<Tok> out = new ArrayList<>();
        Matcher m = WORD.matcher(s);
        int prevEnd = -1;
        while (m.find()) {
            Tok t = new Tok(m.group(), m.start());
            String between = prevEnd < 0 ? "" : s.substring(prevEnd, m.start());
            t.clauseStart = prevEnd < 0 || between.matches("(?s).*[,;:.!?()\"„“”–—].*");
            t.afterNumber = between.matches("(?s).*\\d.*");
            out.add(t);
            prevEnd = m.end();
        }
        return out;
    }

    private static boolean startsSentence(String s, Tok t) {
        String before = s.substring(0, t.start).trim();
        return before.isEmpty() || before.matches(".*[.!?:]\\s*[\"„“]?$");
    }

    /**
     * Whether the word at {@code at} opens a sentence: at the start of the text, after . ! ? : ; (Er sagt: Der
     * Student …) or after an opening quote (Er rief „Der Student …“), also both ("Hallo." Der …). The one test for
     * Der + a weak noun as a subject, in {@link #agreement} and in GermanCase, so the two never disagree on it.
     */
    static boolean opensSentence(String s, int at) {
        String raw = s.substring(0, at).trim();
        if (raw.isEmpty() || raw.matches("(?s).*[.!?:;][\"„“”‚‘'«»]*")) return true;
        // an opening quote: „ ‚ » always, " ' “ after a space or alone (Er rief "Der …), not after a word
        if (raw.endsWith("„") || raw.endsWith("‚") || raw.endsWith("»")) return true;
        return raw.matches("(?s)(.*\\s)?[\"'“]");
    }

    /** The clauses: split at punctuation and at und, oder, aber … (left out). */
    static List<List<Tok>> clauses(List<Tok> toks) {
        List<List<Tok>> out = new ArrayList<>();
        List<Tok> cur = new ArrayList<>();
        for (Tok t : toks) {
            if (t.clauseStart && !cur.isEmpty()) {
                out.add(cur);
                cur = new ArrayList<>();
            }
            if (COORD.contains(t.low)) {
                if (!cur.isEmpty()) out.add(cur);
                cur = new ArrayList<>();
                continue;
            }
            t.afterCoord = cur.isEmpty() && !out.isEmpty() && !t.clauseStart;
            cur.add(t);
        }
        if (!cur.isEmpty()) out.add(cur);
        return out;
    }

    static Exercises.Issue issue(Tok from, Tok to, String fix, String rule, String en, String fa) {
        List<String> r = new ArrayList<>();
        r.add(fix);
        return new Exercises.Issue(from.start, to.end - from.start, en, r, PREFIX + rule, fa);
    }

    /** The text of the clause from after token a to the end of token b (the words between, as written). */
    private static String between(String s, Tok a, Tok b) {
        return a.end >= b.end ? "" : s.substring(a.end, b.end).trim();
    }

    /** Subject at {@code at}: a pronoun (its persons), or an article and a noun (he or they), with its length. */
    private static int[] subject(List<Tok> cl, int at) {
        if (at >= cl.size()) return null;
        Tok t = cl.get(at);
        int p = persons(t, false);
        if (p != 0) return new int[]{p, 1};
        if (DETERMINERS.contains(t.low) && at + 1 < cl.size() && Character.isUpperCase(cl.get(at + 1).text.charAt(0)))
            return new int[]{1 << 2 | 1 << 5, 2};
        return null;
    }

    /** Words that may stand between the subject and the verb of a subordinate clause (weil ich heute …, dass er
     *  immer …, ob sie mich noch …): adverbs, nicht, pronouns as objects. Never a verb form themselves. */
    private static final Set<String> MIDFIELD = set("nicht", "auch", "noch", "schon", "sehr", "wirklich", "gern", "gerne",
            "wieder", "nie", "niemals", "immer", "oft", "selten", "bestimmt", "wohl", "ja", "mich", "dich", "ihn", "uns",
            "euch", "mir", "dir", "ihm");
    /** Prepositions of a short phrase between subject and verb (am Wochenende, in Deutschland, zu Hause). */
    private static final Set<String> MID_PREPS = set("am", "im", "in", "zu", "nach", "bei", "um", "vom", "zum", "zur", "aus", "an");
    /** Prepositions and articles that start what follows a verb put too early (fahren nach Hamburg). */
    private static final Set<String> AFTER_VERB = set("nach", "in", "ins", "im", "zu", "zum", "zur", "mit", "an", "am",
            "auf", "aus", "bei", "für", "von", "vom", "den", "die", "das", "dem", "der", "einen", "eine", "ein", "keine",
            "keinen", "kein");

    /**
     * Where the verb would stand after the subject at {@code from} when only adverbs, nicht, object pronouns and
     * short phrases of place or time (am Wochenende, in Deutschland, zu Hause) come first; -1 if anything else does.
     */
    private static int midfieldEnd(List<Tok> cl, int from) {
        int k = from, skipped = 0;
        while (k < cl.size() - 1 && skipped < 5) {
            Tok t = cl.get(k);
            if (!t.text.equals(t.low)) return k;
            if (ADVERBS.contains(t.low) || MIDFIELD.contains(t.low)) {
                k++;
                skipped++;
                continue;
            }
            if (MID_PREPS.contains(t.low)) {
                int j = k + 1;
                if (j < cl.size() && cl.get(j).low.matches("der|die|das|dem|den") && cl.get(j).text.equals(cl.get(j).low)) j++;
                if (j < cl.size() - 1 && Character.isUpperCase(cl.get(j).text.charAt(0))) {
                    skipped += j + 1 - k;
                    k = j + 1;
                    continue;
                }
            }
            return k;
        }
        return k;
    }

    // weil ich habe keine Zeit → weil ich keine Zeit habe; weil ich heute habe keine Zeit
    private static Exercises.Issue verbLast(String s, List<Tok> cl, Words w) {
        // während is a preposition too (Während der Pause hat er gegessen): only with a pronoun after it is it
        // surely the conjunction; bis der Bus kommt is one (bis as a preposition takes no der, die, das)
        boolean prep = cl.get(0).low.equals("während");
        int[] subj = subject(cl, 1);
        if (subj == null || cl.size() < 3 + subj[1] - 1 || prep && subj[1] != 1) return null;
        int from = 1 + subj[1];
        Tok last = cl.get(cl.size() - 1);
        // the verb right after the subject (weil ich habe keine Zeit, dass er ist krank), or after adverbs, nicht,
        // object pronouns and short phrases (weil ich heute habe keine Zeit, weil ich am Wochenende habe …). Any
        // other word first and nothing is said: further on, a word that looks like a verb is mostly something else
        // (einen Hund, zwei Stunden, hinter ihrem Rücken) or a verb rightly before what follows the clause
        int k = midfieldEnd(cl, from);
        if (k < 0 || k >= cl.size()) return null;
        Tok x = cl.get(k);
        if (x == last) return null;                       // already at the end
        if (!x.text.equals(x.low) || articleWord(x.low)) return null;     // a noun or an article (einen)
        String l = lemma(x.low, w);
        if (l == null || !isFinite(x.low, l, subj[0])) return null;
        // a comparison after the verb is standard German (dass sie immer arbeitet wie eine Maschine)
        String compared = cl.get(k + 1).low;
        if (compared.equals("wie") || compared.equals("als")) return null;
        if (k > from) {
            // after other words only an unmistakable verb: haben, sein, werden, a modal; or another verb in a form
            // that is no infinitive (vermisse, liebt), or its infinitive (wir fahren) before a preposition or an
            // article and a noun at the end (weil wir morgen fahren nach Hamburg)
            boolean aux = haben(x.low) || sein(x.low) || modal(x.low);
            if (!aux) {
                if (x.low.equals(l)) {
                    Tok nx = cl.get(k + 1);
                    if (!AFTER_VERB.contains(nx.low) || !nx.text.equals(nx.low)
                            || !Character.isUpperCase(last.text.charAt(0))) return null;
                } else if (w.noun(Character.toUpperCase(x.low.charAt(0)) + x.low.substring(1)) != null) return null;
            }
        }
        // already last: the finite verb ends the clause (dass wir das haben wollen: wollen), also in the
        // Konjunktiv (wenn sie kommen würden, dass sie gehen müsse)
        String ll = last.text.equals(last.low) ? lemma(last.low, w) : null;
        if (ll != null && (isFinite(last.low, ll, subj[0]) || subjunctive(last.low, ll))) return null;
        // no comma after the clause (Wenn es regnet bleibe ich zu Hause): a verb and its subject pronoun right
        // after this verb start the main clause, and the clause's verb is already last
        Tok next = cl.get(k + 1);
        String nl = next.text.equals(next.low) ? lemma(next.low, w) : null;
        int after = k + 2 < cl.size() ? persons(cl.get(k + 2), false) : 0;
        if (nl != null && after != 0 && isFinite(next.low, nl, after)) return null;
        // dass er hat kommen können: haben or werden before two infinitives is right
        if ((haben(x.low) || l.equals("werden")) && ERSATZ.contains(last.low) && k + 2 < cl.size()
                && w.verb(cl.get(cl.size() - 2).low)) return null;
        String rest = between(s, x, last);
        String fix;
        if (SEP_SET.contains(last.low) && w.verb(last.low + l)) {
            String head = between(s, x, cl.get(cl.size() - 2));
            fix = (head.isEmpty() ? "" : head + " ") + last.low + x.low;
        } else {
            fix = rest + " " + x.text;
        }
        String conj = cl.get(0).low;
        return issue(x, last, fix, "VERB_LAST",
                "After „" + conj + "“ the conjugated verb goes to the end of the clause.",
                "بعد از «" + conj + "» فعل صرف‌شده به آخر جمله می‌رود.");
    }

    /** An article or a possessive in any case (einen, meinen, dem, keine): never the verb, though einen is one too. */
    static boolean articleWord(String low) {
        return low.matches("(der|die|das|den|dem|des)|(ein|kein|mein|dein|sein|ihr|unser|eur|euer)(e|en|em|er|es)?");
    }

    /**
     * Whether the word is a Konjunktiv I or II form of the verb (habe, werde, müsse, sei; hätten, würden, wäre,
     * bräuchten, bekämen): built from the infinitive's stem and from the past with its umlaut.
     */
    static boolean subjunctive(String low, String inf) {
        if (inf.equals("sein")) return low.matches("sei|seist|seien|seiet|wäre|wärest|wärst|wären|wäret|wärt");
        // the plural of the Konjunktiv I is the infinitive (ob ich kann kommen: not a verb already last)
        if (low.equals(inf)) return false;
        Set<String> f = new HashSet<>();
        String stem = inf.endsWith("en") ? inf.substring(0, inf.length() - 2) : inf.endsWith("n") ? inf.substring(0, inf.length() - 1) : null;
        if (stem != null) f.add(stem + "e");
        String[][] fs = forms(inf);
        if (fs != null) {
            String past = fs[1][0];                                    // kam, hatte, brauchte, wurde
            if (!past.endsWith("e")) past = past + "e";
            f.add(past);
            int v = -1;
            for (int i = past.length() - 2; i >= 0 && v < 0; i--) if ("aou".indexOf(past.charAt(i)) >= 0) v = i;
            if (v >= 0) {
                if (past.charAt(v) == 'u' && v > 0 && past.charAt(v - 1) == 'a') v--;     // brauchte → bräuchte
                char u = past.charAt(v) == 'a' ? 'ä' : past.charAt(v) == 'o' ? 'ö' : 'ü';
                f.add(past.substring(0, v) + u + past.substring(v + 1));
            }
        }
        for (String b : f) {
            if (low.equals(b) || low.equals(b + "n") || low.equals(b + "st") || low.equals(b + "t")) return true;
        }
        return false;
    }

    // Heute ich gehe ins Kino → Heute gehe ich ins Kino
    private static Exercises.Issue verbSecond(String s, List<Tok> cl, Words w) {
        if (cl.size() < 3) return null;
        Tok t0 = cl.get(0);
        int k;
        if (ADVERBS.contains(t0.low)) k = cl.size() > 3 && TIME_WORDS.contains(cl.get(1).low) ? 2 : 1;
        else if (FRONT_PREPS.contains(t0.low)) {
            k = -1;
            for (int j = 1; j <= 3 && j + 1 < cl.size(); j++) if (persons(cl.get(j), false) != 0) {
                k = j;
                break;
            }
            if (k < 2) return null;
        } else return null;
        if (k + 1 >= cl.size()) return null;
        for (int j = 0; j < k; j++) if (lemma(cl.get(j).low, w) != null && !ADVERBS.contains(cl.get(j).low)
                && !TIME_WORDS.contains(cl.get(j).low)) return null;
        Tok subj = cl.get(k), verb = cl.get(k + 1);
        int p = persons(subj, false);
        if (p == 0) return null;
        String l = lemma(verb.low, w);
        if (l == null || !isFinite(verb.low, l, p)) return null;
        return issue(subj, verb, verb.text + " " + subj.text, "VERB_SECOND",
                "In a main clause the verb comes second: after „" + t0.text + (k > 1 ? " …" : "") + "“ comes the verb, then the subject.",
                "در جمله‌ی اصلی فعل در جایگاه دوم است. پس بعد از «" + t0.text + (k > 1 ? " …" : "") + "» اول فعل می‌آید و بعد فاعل.");
    }

    // Ich anrufe dich morgen → Ich rufe dich morgen an
    private static Exercises.Issue separable(String s, List<Tok> cl, Words w) {
        int[] subj = subject(cl, 0);
        if (subj == null || subj[1] >= cl.size()) return null;
        Tok x = cl.get(subj[1]);
        if (!x.text.equals(x.low)) return null;
        for (String pre : SEPARABLE) {
            if (!x.low.startsWith(pre) || x.low.length() < pre.length() + 2) continue;
            String rest = x.low.substring(pre.length());
            String base = lemma(rest, w);
            if (base == null || !w.verb(pre + base)) continue;
            if (rest.equals(participle(base))) continue;
            if (!isFinite(rest, base, subj[0])) continue;
            Tok last = cl.get(cl.size() - 1);
            String fix = rest + (x == last ? "" : " " + between(s, x, last)) + " " + pre;
            return issue(x, last, fix, "SEPARABLE",
                    "„" + pre + base + "“ is separable: in a main clause „" + pre + "“ goes to the end.",
                    "فعل «" + pre + base + "» جداشدنی است. در جمله‌ی اصلی «" + pre + "» به آخر جمله می‌رود.");
        }
        return null;
    }

    // Er wohnen in Berlin → Er wohnt in Berlin
    private static Exercises.Issue agreement(String s, List<Tok> cl, Words w) {
        if (cl.size() < 2) return null;
        Tok subj = cl.get(0), x = cl.get(1);
        int p = persons(subj, true);
        String who = subj.text;
        // an article and a noun whose number the noun list knows: Die Kinder spielen, Der Hund bellt
        if (p == 0 && cl.size() >= 3 && DETERMINERS.contains(subj.low)) {
            // a number between (Die 200 Euro taten weh): the noun is a plural whatever its form
            if (cl.get(1).afterNumber) return null;
            Nouns.Info n = w.noun(cl.get(1).text);
            if (n == null || n.pluralOnly) return null;
            boolean one = cl.get(1).text.equals(n.noun), many = n.isPlural(cl.get(1).text);
            // a singular that is not feminine, spelled as the plural of another noun, after an article of the
            // plural: the plural is meant (die Bremsen: of die Bremse, not das Bremsen), so nothing is said; a
            // feminine singular stays one (die Ecke, not the plural of das Eck)
            if (one && !many && subj.low.matches("die|meine|deine|seine|ihre|unsere|eure|diese|keine")
                    && !n.genders.contains("f") && w.pluralNoun(cl.get(1).text) != null) return null;
            if (one == many) return null;
            // Der + a weak noun's -(e)n form starting the sentence (Der Studenten ist krank): the singular with a
            // wrong ending, which GermanCase explains (Der Student); not a plural whose verb is wrong
            if (many && !subj.low.matches("die|meine|deine|seine|ihre|unsere|eure|diese|keine")
                    && opensSentence(s, subj.start) && cl.get(1).text.equals(GermanCase.weakForm(n))) return null;
            // die, der, das written small after a comma and a noun, the verb last: a relative pronoun, and the noun
            // after it its object (die Frau, die Kinder hat, der Lehrer, der Studenten unterrichtet): the verb
            // agrees with the noun before the comma. Anywhere else der Kinder spielt is a mistake, as before
            if (relative(s, subj, cl.get(2), w)) return null;
            // one more relative clause of a list without its pronoun (der die Mutter zum Arzt fuhr, die Rechnungen
            // bezahlte und …): after a comma that follows a verb, the noun is the object and the verb last
            if (afterVerbComma(s, subj, w) && cl.get(2) == cl.get(cl.size() - 1)) return null;
            p = many ? 1 << 5 : 1 << 2;
            who = subj.text + " " + cl.get(1).text;
            x = cl.get(2);
        }
        if (p == 0 || subj.low.equals("sie") || !x.text.equals(x.low)) return null;
        String l = lemma(x.low, w);
        if (l == null || !anyFinite(x.low, l) || isFinite(x.low, l, p)) return null;
        // es as a placeholder for the subject after the verb (Es sind viele Leute hier, Es waren einmal …)
        if (subj.low.equals("es") && isFinite(x.low, l, 1 << 5)) return null;
        // the Konjunktiv of reported speech (er habe Pech, ein Dokument fehle, sie seien), also in a sentence of its
        // own (Der Zeuge habe den Mann nicht gesehen; Er lebe hoch): a learner's "Er habe ein Auto" is not told
        if (subjunctive(x.low, l) && (subjunctivePersons(x.low) & p) != 0)
            return null;
        // Der Helden gedenkt das Volk: gedenken and bedürfen take a genitive, which may come first
        if (l.equals("gedenken") || l.equals("bedürfen")) return null;
        // the object first and the subject after the verb (Die Zeitung lese ich jeden Morgen): the verb is right
        int at = cl.indexOf(x) + 1;
        int after = at < cl.size() ? persons(cl.get(at), false) : 0;
        if (after != 0 && isFinite(x.low, l, after)) return null;
        String right = formFor(x.low, l, p);
        if (right == null || right.equals(x.low)) return null;
        return issue(x, x, right, "AGREEMENT",
                "With „" + who + "“ the verb is „" + right + "“.",
                "با «" + who + "» شکل درست فعل «" + right + "» است.");
    }

    /**
     * der, die, das right after a comma that follows a noun it agrees with (die Frau, die …; der Lehrer, der …; die
     * Kinder, die …), with the verb {@code verb} last in its clause (die Frau, die Kinder hat) or before und and a
     * second verb or a second clause with its verb last (die Kinder liebt und kocht, die Kinder hat und in Berlin
     * wohnt): a relative pronoun. And a clause with a verb before the comma, unless the relative clause is closed by
     * a comma (Die Frau, die Kinder hat, wohnt hier). Anything else starts a main clause of its own (Er kommt aus
     * Berlin, die Kinder spielt; Im Sommer, die Kinder spielt), whose verb agrees with it.
     */
    private static boolean relative(String s, Tok t, Tok verb, Words w) {
        if (!t.low.matches("der|die|das") || !t.text.equals(t.low)) return false;
        String before = s.substring(0, t.start).trim();
        if (!before.endsWith(",")) return false;
        List<Tok> prev = tokens(before.substring(Math.max(0, lastIndexOfAny(before, ".!?;:") + 1)));
        if (prev.size() < 2 || !Character.isUpperCase(prev.get(prev.size() - 1).text.charAt(0))) return false;
        if (!agrees(t.low, prev.get(prev.size() - 1).text, w)) return false;
        boolean verbBefore = false;
        for (int i = 0; i < prev.size() - 1; i++) {
            Tok p = prev.get(i);
            if (i > 0 && !p.text.equals(p.low)) continue;          // Essen, Leben: nouns, not verbs
            String l = lemma(p.low, w);
            if (l != null && anyFinite(p.low, l)) verbBefore = true;
        }
        String after = s.substring(verb.end).trim();
        if (after.startsWith("und ") || after.startsWith("oder ")) {
            int end = after.length();
            for (int i = 0; i < after.length(); i++) if (",.;:!?".indexOf(after.charAt(i)) >= 0) { end = i; break; }
            List<Tok> more = tokens(after.substring(after.indexOf(' ') + 1, end));
            if (more.isEmpty()) return false;
            Tok first = more.get(0), last = more.get(more.size() - 1);
            String fl = lemma(first.low, w), ll = lemma(last.low, w);
            boolean lastVerb = last.text.equals(last.low) && ll != null && anyFinite(last.low, ll);
            // und kocht: one more verb; und in Berlin wohnt: more words, the first no verb, the last a verb
            if (!lastVerb || more.size() > 1 && fl != null && anyFinite(first.low, fl)) return false;
            return verbBefore || end < after.length() && after.charAt(end) == ',';
        }
        if (after.startsWith(",")) return true;
        return verbBefore && (after.isEmpty() || ".;:!?".indexOf(after.charAt(0)) >= 0);
    }

    /**
     * Whether a comma right before {@code t} closes a relative or subordinate clause with its verb last (…, der die
     * Mutter zum Arzt fuhr, die Rechnungen …): not a main clause (Ich glaube, die Kinder spielt).
     */
    private static boolean afterVerbComma(String s, Tok t, Words w) {
        if (!t.low.matches("der|die|das") || !t.text.equals(t.low)) return false;
        String before = s.substring(0, t.start).trim();
        if (!before.endsWith(",")) return false;
        before = before.substring(0, before.length() - 1);
        List<Tok> prev = tokens(before.substring(lastIndexOfAny(before, ",;:.!?") + 1));
        if (prev.size() < 3 || !prev.get(0).text.equals(prev.get(0).low)
                || !prev.get(0).low.matches("der|die|das|dem|den") && !SUB.contains(prev.get(0).low)) return false;
        Tok v = prev.get(prev.size() - 1);
        String l = v.text.equals(v.low) ? lemma(v.low, w) : null;
        return l != null && anyFinite(v.low, l);
    }

    /** The persons a Konjunktiv form can be by its ending: habe, sei (ich, er), habest, haben, habet. */
    private static int subjunctivePersons(String low) {
        if (low.endsWith("e") || low.equals("sei")) return 1 | 1 << 2;
        if (low.endsWith("st")) return 1 << 1;
        if (low.endsWith("n")) return 1 << 3 | 1 << 5;
        if (low.endsWith("t")) return 1 << 4;
        return 0;
    }

    /** Where the last of {@code chars} is in {@code s}, or -1. */
    private static int lastIndexOfAny(String s, String chars) {
        for (int i = s.length() - 1; i >= 0; i--) if (chars.indexOf(s.charAt(i)) >= 0) return i;
        return -1;
    }

    /** Whether der, die or das can refer to the noun: die to a feminine or a plural, der to a masculine, das to a neuter. */
    private static boolean agrees(String pronoun, String noun, Words w) {
        Nouns.Info n = w.noun(noun);
        if (n == null) return false;
        boolean plural = n.isPlural(noun) && !noun.equals(n.noun);
        if (pronoun.equals("die")) return plural || n.pluralOnly || n.genders.contains("f");
        return !plural && n.genders.contains(pronoun.equals("der") ? "m" : "n");
    }

    // Ich möchte dich nicht täusch → täuschen; heute zu arbeite → arbeiten
    private static List<Exercises.Issue> infinitive(String s, List<Tok> cl, Words w) {
        List<Exercises.Issue> out = new ArrayList<>();
        Tok last = cl.get(cl.size() - 1);
        for (int k = 0; k < cl.size() - 1; k++) {
            Tok m = cl.get(k);
            boolean zu = m.low.equals("zu") && k + 1 == cl.size() - 1;
            if (!zu && !modal(m.low)) continue;
            // zu before a noun is the preposition (zu Ende, zu Besuch, von Stand zu Stand)
            if (!last.text.equals(last.low)) continue;
            String l = lemma(last.low, w);
            if (l == null || last.low.equals(l) || MODAL_INF.contains(l)) break;
            if (last.low.equals(participle(l))) break;            // wird gebaut, muss gemacht (werden)
            if (!zu && !anyFinite(last.low, l) && w.otherWord(last.low)) break;
            // a past form (bestellten of einer öffentlich bestellten und …): an adjective, no verb cut short
            int[] f = finite(last.low, l);
            if (!zu && f[1] != 0 && f[0] == 0) break;
            if (zu)
                out.add(issue(last, last, l, "ZU_INFINITIVE",
                        "After „zu“ the verb is an infinitive: „" + l + "“.",
                        "بعد از «zu» فعل به شکل مصدر می‌آید: «" + l + "»."));
            else
                out.add(issue(last, last, l, "MODAL_INFINITIVE",
                        "After „" + m.text + "“ the verb goes to the end as an infinitive: „" + l + "“.",
                        "با «" + m.text + "» فعل دوم به شکل مصدر (Infinitiv) در آخر جمله می‌آید: «" + l + "»."));
            break;
        }
        return out;
    }

    private static boolean seinVerb(String inf) {
        if (ALWAYS_SEIN.contains(inf)) return true;
        GermanVerbs.Parts p = GermanVerbs.analyze(inf);
        return p != null && !p.sep.isEmpty() && SEIN_BASES.contains(p.base) && p.insep.isEmpty();
    }

    // Ich habe nach Hause gegangen → bin; Ich bin eine Pizza gegessen → habe. {@code last}: the clause's last word,
    // or the participle it is corrected to
    private static Exercises.Issue perfectAux(List<Tok> cl, Words w, String last) {
        // the participle of every verb it can come from: gefallen is of gefallen (haben) as well as of fallen (sein)
        String l = null;
        boolean allSein = true, allHaben = true;
        List<String> from = new ArrayList<>(GermanVerbs.lemmas(last));
        if (!from.contains(last)) from.add(last);
        for (String c : from) if (w.verb(c) && last.equals(participle(c))) {
            if (l == null) l = c;
            allSein &= seinVerb(c) && !SEIN_OR_HABEN.contains(c);
            allHaben &= ALWAYS_HABEN.contains(c);
        }
        if (l == null) return null;
        for (int k = 0; k < cl.size() - 1; k++) {
            Tok a = cl.get(k);
            if (haben(a.low) && allSein && !(withObject(from, last) && object(cl, k, from.contains("ablaufen")))) {
                String to = swap(a.low, HABEN_PRES, HABEN_PAST, SEIN_PRES, SEIN_PAST);
                return issue(a, a, caseLike(a.text, to), "PERFECT_SEIN",
                        "„" + l + "“ forms the perfect with „sein“ (a change of place or state): „" + to + " … " + last + "“.",
                        "فعل «" + l + "» حرکت یا تغییر حالت را نشان می‌دهد و Perfekt آن با «sein» ساخته می‌شود: «" + to + " … " + last + "».");
            }
            if (sein(a.low) && allHaben && personSubject(cl, k)) {
                String to = swap(a.low, SEIN_PRES, SEIN_PAST, HABEN_PRES, HABEN_PAST);
                return issue(a, a, caseLike(a.text, to), "PERFECT_HABEN",
                        "„" + l + "“ forms the perfect with „haben“: „" + to + " … " + last + "“.",
                        "زمان Perfekt فعل «" + l + "» با «haben» ساخته می‌شود: «" + to + " … " + last + "».");
            }
        }
        return null;
    }

    /** Pronouns and articles of an accusative object (Er hat das Schild umgefahren). */
    private static final Set<String> OBJECT_WORDS = set("den", "das", "die", "ein", "eine", "einen", "keinen", "kein",
            "keine", "meinen", "deinen", "seinen", "ihren", "unseren", "euren", "diesen", "dieses", "diese", "mich",
            "dich", "ihn", "uns", "euch", "es");
    /** Of those, the pronouns: no noun follows them. */
    private static final Set<String> OBJECT_PRONOUNS = set("mich", "dich", "ihn", "uns", "euch", "es");
    /**
     * Compounds of fahren, laufen, fliegen that are also said with an accusative object and haben: knock over
     * (umfahren, umlaufen, anfahren), drive or fly someone or something somewhere (das Auto zurückfahren, dich
     * heimfahren, Verletzte ausfliegen). A list, since most such compounds take no object (davonlaufen,
     * entgegenfahren: the pronoun there is a dative, Er ist uns entgegengefahren). ablaufen: wear out, walk along
     * (Ich habe die Schuhe abgelaufen, Ich habe die Strecke abgelaufen).
     */
    private static final Set<String> WITH_OBJECT = set("umfahren", "umlaufen", "anfahren", "ablaufen", "zurückfahren", "heimfahren",
            "hinfahren", "herfahren", "wegfahren", "rausfahren", "herausfahren", "reinfahren", "hineinfahren", "vorfahren",
            "einfahren", "kaputtfahren", "totfahren", "zurückfliegen", "ausfliegen", "einfliegen");
    /**
     * Nouns of a way or a time: in the accusative they say how far or how long, and the verb keeps sein (Wir sind
     * den ganzen Weg zurückgelaufen, Wir sind das Wochenende weggefahren).
     */
    private static final Set<String> WAY_OR_TIME = set("Weg", "Wege", "Strecke", "Treppe", "Straße", "Berg", "Hügel",
            "Runde", "Umweg", "Kilometer", "Meter", "Stadt", "Tag", "Tage", "Nacht", "Woche", "Wochen", "Wochenende",
            "Stunde", "Stunden", "Minute", "Minuten", "Jahr", "Jahre", "Monat", "Monate", "Abend", "Morgen", "Vormittag",
            "Nachmittag", "Zeit", "Rest", "Sommer", "Winter", "Frühling", "Frühjahr", "Herbst", "Urlaub", "Ferien",
            "Mittag", "Abende", "Nächte", "Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag",
            "Sonnabend", "Sonntag", "Feiertag", "Feiertage", "Moment", "Augenblick", "Sekunde", "Sekunden", "Weile",
            "Semester", "Saison", "Jahrzehnt");
    /** Words that may stand between the helping verb and its object (Gestern hat er das Auto zurückgefahren). */
    private static final Set<String> BEFORE_OBJECT = set("ich", "du", "er", "sie", "wir", "ihr", "man", "schon", "noch",
            "gerade", "eben", "kurz", "schnell");

    /** Whether the participle {@code last} is of a verb of {@link #WITH_OBJECT}. */
    private static boolean withObject(List<String> from, String last) {
        for (String c : from) if (WITH_OBJECT.contains(c) && last.equals(participle(c))) return true;
        return false;
    }

    /**
     * An accusative object right after the helping verb at {@code k} (after a subject pronoun or a short adverb at
     * most): then haben is right (Er hat das Auto zurückgefahren). Not a phrase with a preposition (Ich bin in die
     * Stadt zurückgefahren) and not a way or a time (Er ist den ganzen Weg zurückgefahren) unless the way is
     * what the verb works on ({@code way}: Ich habe die Strecke abgelaufen).
     */
    private static boolean object(List<Tok> cl, int k, boolean way) {
        int j = k + 1;
        for (int skip = 0; skip < 2 && j < cl.size() - 1; skip++) {
            String x = cl.get(j).low;
            if (!BEFORE_OBJECT.contains(x) && !ADVERBS.contains(x)) break;
            j++;
        }
        if (j >= cl.size() - 1 || !OBJECT_WORDS.contains(cl.get(j).low)) return false;
        if (OBJECT_PRONOUNS.contains(cl.get(j).low)) return true;
        // the phrase's noun: the first word with a capital after the article (den ganzen Weg)
        for (int n = j + 1; n < cl.size() - 1; n++) {
            Tok t = cl.get(n);
            if (Character.isUpperCase(t.text.charAt(0))) return way || !WAY_OR_TIME.contains(t.text);
        }
        return false;
    }

    /** ich, du, wir, ihr next to the verb: a person, not a thing (Das Essen ist gekocht is right). */
    private static boolean personSubject(List<Tok> cl, int k) {
        Set<String> people = set("ich", "du", "wir", "ihr");
        return k > 0 && people.contains(cl.get(k - 1).low) || k + 1 < cl.size() && people.contains(cl.get(k + 1).low);
    }

    private static String swap(String low, String[] fromPres, String[] fromPast, String[] toPres, String[] toPast) {
        int i = Arrays.asList(fromPres).indexOf(low);
        if (i >= 0) return toPres[i];
        return toPast[Math.max(0, Arrays.asList(fromPast).indexOf(low))];
    }

    private static String caseLike(String was, String to) {
        return Character.isUpperCase(was.charAt(0)) ? Character.toUpperCase(to.charAt(0)) + to.substring(1) : to;
    }

    /**
     * Verbs with a regular participle too, in another meaning: hängen (hang up: gehängt; be hanging: gehangen),
     * wiegen (rock: gewiegt; weigh: gewogen), bewegen, schaffen, erschrecken, schleifen, weichen …
     */
    private static final Set<String> BOTH_PARTICIPLES = set("hängen", "wiegen", "wegen", "bewegen", "schaffen",
            "schrecken", "erschrecken", "schleifen", "weichen", "schmelzen", "quellen", "löschen", "saugen", "weben",
            "melken", "stecken", "hauen", "senden", "wenden", "gären", "schwellen", "glimmen", "sieden",
            "scheren", "pflegen", "bleichen");

    private static boolean bothParticiples(String inf, String base) {
        if (BOTH_PARTICIPLES.contains(inf) || BOTH_PARTICIPLES.contains(base)) return true;
        for (String b : BOTH_PARTICIPLES) if (inf.endsWith(b)) return true;
        return false;
    }

    // gegeht → gegangen; Ich habe gestern ein Auto kaufen → gekauft
    private static List<Exercises.Issue> participles(String s, List<Tok> cl, Words w) {
        List<Exercises.Issue> out = new ArrayList<>();
        for (Tok t : cl) {
            if (!t.text.equals(t.low) || !t.low.contains("ge") || !t.low.endsWith("t") || w.otherWord(t.low)) continue;
            for (String l : GermanVerbs.lemmas(t.low)) {
                GermanVerbs.Parts p = GermanVerbs.analyze(l);
                if (p == null || !GermanVerbs.isIrregular(p.base) || !w.verb(l) || bothParticiples(l, p.base)) continue;
                String pp = participle(l);
                if (pp == null || pp.equals(t.low) || !pp.endsWith("en") || anyFinite(t.low, l)) continue;
                // a separable verb written together at the end of a clause (bis die Sonne untergeht): finite
                if (!p.sep.isEmpty() && t.low.startsWith(p.sep) && anyFinite(t.low.substring(p.sep.length()), p.base)) continue;
                out.add(issue(t, t, pp, "PARTICIPLE",
                        "„" + l + "“ is irregular: its participle is „" + pp + "“.",
                        "فعل «" + l + "» بی‌قاعده است و اسم مفعولش (Partizip II) «" + pp + "» است."));
                break;
            }
        }
        // haben … infinitive (no modal, no zu, not in a subordinate clause)
        if (cl.size() >= 3 && !SUB.contains(cl.get(0).low)) {
            Tok last = cl.get(cl.size() - 1), before = cl.get(cl.size() - 2);
            int aux = -1;
            for (int k = 0; k < cl.size() - 1; k++) {
                if (modal(cl.get(k).low) || cl.get(k).low.equals("zu")) return out;
                if (aux < 0 && haben(cl.get(k).low)) aux = k;
            }
            if (aux < 0 || aux > 2 || !last.text.equals(last.low) || !w.verb(last.low) || MODAL_INF.contains(last.low)) return out;
            if (ERSATZ.contains(last.low) && lemma(before.low, w) != null) return out;
            String pp = participle(last.low);
            if (pp == null || pp.equals(last.low)) return out;   // gefallen, bekommen: already the participle
            // Wir haben den Stau umfahren (umfuhr, umfahren): the inseparable verb has an object; without one it is
            // the separable verb, as in Ich habe umlaufen → umgelaufen
            if (inseparableParticiple(last.low) && hasObject(cl, aux)) return out;
            out.add(issue(last, last, pp, "PERFECT_PARTICIPLE",
                    "With „" + cl.get(aux).low + "“ the perfect needs the participle: „" + pp + "“.",
                    "برای ساختن Perfekt با «" + cl.get(aux).low + "» اسم مفعول (Partizip II) لازم است: «" + pp + "»."));
        }
        return out;
    }

    /**
     * Inseparable verbs whose participle is their infinitive (umfahren: to drive round, umfahren; übergeben,
     * übergeben). Only a list: um, durch, über, unter make separable verbs of the same bases too (umfallen,
     * durchlesen, unterkommen: umgefallen, durchgelesen, untergekommen), and there "habe … durchlesen" is the
     * learner's mistake. Not durchfahren or durchschlafen, whose inseparable use is rare next to the separable
     * one (Er ist durchgefahren, Er hat durchgeschlafen).
     */
    private static final Set<String> INSEP_SAME = set("umfahren", "umlaufen", "umgeben", "umfangen", "übergeben",
            "überfahren", "überfallen", "übersehen", "überlassen", "übertragen", "überschlagen", "überladen", "übertreten",
            "überkommen", "überlesen", "überschlafen", "unterhalten", "unterlassen", "untergraben", "unterschlagen",
            "unterlaufen", "hinterlassen", "widerfahren", "widerrufen", "durchlaufen");

    /**
     * Whether the clause has an accusative object or a reflexive pronoun besides the helping verb at {@code aux}
     * and the last word: after the helping verb an article, a pronoun of {@link #OBJECT_WORDS}, sich or a word with
     * a capital (Ich habe das Haus umlaufen, Er hat sich übergeben, Er hat Geld übergeben); before it only with
     * the subject pronoun right after it (Den Stau haben wir umfahren), since there it is mostly the subject (Die
     * Kinder haben durchlaufen).
     */
    private static boolean hasObject(List<Tok> cl, int aux) {
        for (int j = aux + 1; j < cl.size() - 1; j++) {
            Tok t = cl.get(j);
            if (OBJECT_WORDS.contains(t.low) || t.low.equals("sich") || !t.text.equals(t.low)) return true;
        }
        boolean subjectAfter = aux + 1 < cl.size() - 1 && cl.get(aux + 1).low.matches("ich|du|er|sie|wir|ihr|man");
        if (subjectAfter) for (int j = 0; j < aux; j++) if (OBJECT_WORDS.contains(cl.get(j).low)) return true;
        return false;
    }

    /** Whether the word is also the participle of an inseparable verb (Wir haben den Stau umfahren). */
    private static boolean inseparableParticiple(String low) {
        return INSEP_SAME.contains(low);
    }

    // ------------------------------------------------------------------ with LanguageTool

    /**
     * The app's findings and LanguageTool's together: where both mark a word, the app's (it has the whole
     * correction and an explanation). A spelling mistake that is a verb cut short (täusch) gets the verb's
     * right form first among its suggestions.
     */
    static List<Exercises.Issue> merge(String s, List<Exercises.Issue> lt, List<Exercises.Issue> ours, Lang lang, Words w) {
        List<Exercises.Issue> out = new ArrayList<>(ours);
        for (Exercises.Issue i : lt) {
            boolean clash = false;
            for (Exercises.Issue o : ours) if (overlaps(i, o)) clash = true;
            if (clash) continue;
            out.add(lang == Lang.DE && w != null ? verbFirst(s, i, w) : i);
        }
        Collections.sort(out, (a, b) -> Integer.compare(a.offset, b.offset));
        return out;
    }

    private static Exercises.Issue verbFirst(String s, Exercises.Issue i, Words w) {
        if (!i.rule.toUpperCase(Locale.ROOT).contains("SPELL") && !i.rule.toUpperCase(Locale.ROOT).contains("MORFOLOGIK")) return i;
        int a = Math.max(0, Math.min(s.length(), i.offset)), e = Math.max(a, Math.min(s.length(), i.offset + i.length));
        String word = s.substring(a, e);
        if (!word.equals(word.toLowerCase(Locale.GERMAN)) || word.contains(" ")) return i;
        String l = lemma(word, w);
        if (l == null) return i;
        String right = l;
        // the subject just before: its form (ich täusch → täusche)
        List<Tok> toks = tokens(s.substring(0, a));
        if (!toks.isEmpty()) {
            int p = persons(toks.get(toks.size() - 1), false);
            if (p != 0) {
                String f = formFor(l + "", l, p);
                if (f != null) right = f;
            }
        }
        if (right.equals(word)) return i;
        List<String> rep = new ArrayList<>();
        rep.add(right);
        for (String r : i.replacements) if (!r.equals(right) && rep.size() < 3) rep.add(r);
        Exercises.Issue out = new Exercises.Issue(i.offset, i.length, i.message, rep, i.rule, i.persian);
        out.category = i.category;
        return out;
    }

    /** The grammar lesson of one of the app's own rules, or null. */
    static String lesson(String rule) {
        switch (rule.startsWith(PREFIX) ? rule.substring(PREFIX.length()) : "") {
            case "MODAL_INFINITIVE": return "de-modal-verbs";
            case "ZU_INFINITIVE": return "de-infinitive-zu";
            case "VERB_LAST": return "de-weil-dass";
            case "VERB_SECOND": return "de-word-order-v2";
            case "PERFECT_SEIN": case "PERFECT_HABEN": case "PERFECT_PARTICIPLE": case "PARTICIPLE": return "de-perfekt";
            case "SEPARABLE": return "de-separable-verbs";
            case "AGREEMENT": return "de-present-regular";
            case "CASE_PREP_DATIVE": return "de-prep-dative";
            case "CASE_PREP_ACCUSATIVE": return "de-prep-accusative";
            case "CASE_PLACE": return "de-two-way-prepositions";
            case "CASE_OBJECT": return "de-nominative-accusative";
            case "CASE_DATIVE_VERB": return "de-dative-verbs";
            case "CASE_TWO_OBJECTS": case "WEAK_NOUN": return "de-dative";     // the dative lesson explains weak nouns
            case "ADJECTIVE_ENDING": return "de-adjective-endings";
            case "EN_PAST_TIME": return "en-past-simple-vs-present-perfect";
            case "EN_PLURAL_SUBJECT": return "en-plural";
            default: return null;
        }
    }

    static Set<String> set(String... xs) {
        return new HashSet<>(Arrays.asList(xs));
    }
}
