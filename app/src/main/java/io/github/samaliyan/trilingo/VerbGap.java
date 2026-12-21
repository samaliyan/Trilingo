package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A German verb in two parts in a sentence, for Learn's "word in a sentence" exercise: the Perfekt (a form of
 * haben or sein and the participle: "Gestern bin ich ins Kino gegangen"; "…, weil ich gegangen bin") and a
 * separable verb split in two ("Ich stehe um sieben Uhr auf"). Both parts become gaps ("Gestern ___ ich ins
 * Kino ___."), the answer is both parts, written "bin … gegangen" ({@link #SEP} between them).
 * <p>
 * The parts are only taken when they are safe to find: the participle or the particle closes its clause (a
 * clause ends at a punctuation mark or before und, oder, aber, sondern), the helping verb is the one the
 * verb's table names, and the finite part stands before it in the same clause (in a subordinate clause the
 * helping verb may come right after the participle). Otherwise nothing is found and the exercise keeps its
 * one-word gap. A modal with an infinitive ("Ich soll sie anrufen") is not a form of the verb in two parts,
 * nor is "zu" with an infinitive written like the participle ("Ich habe noch viel zu bekommen"). Pure Java.
 */
final class VerbGap {
    private VerbGap() {
    }

    /** Between the two parts of an answer: "bin … gegangen". */
    static final String SEP = " … ";

    /** Two parts of the verb in a sentence: where each stands and how it is written there. */
    static final class Parts {
        /** {start, end} of the first and of the second part in the sentence. */
        final int start1, end1, start2, end2;
        /** As written in the sentence ("Hast", "eingekauft"). */
        final String first, second;
        /** Perfekt (a helping verb and the participle); else a separable verb split in two. */
        final boolean perfect;
        /** In a Perfekt: the participle comes first, the helping verb after it ("…, weil ich gegangen bin"). */
        final boolean auxLast;

        Parts(String sentence, int[] a, int[] b, boolean perfect, boolean auxLast) {
            this.start1 = a[0];
            this.end1 = a[1];
            this.start2 = b[0];
            this.end2 = b[1];
            this.first = sentence.substring(a[0], a[1]);
            this.second = sentence.substring(b[0], b[1]);
            this.perfect = perfect;
            this.auxLast = auxLast;
        }

        /** The answer: "bin … gegangen". */
        String form() {
            return first + SEP + second;
        }
    }

    /** Whether a gap's form is of two parts ("bin … gegangen"): two single words with {@link #SEP} between them. */
    static boolean twoPart(String form) {
        return split(form) != null;
    }

    /** The two parts of a two-part form, or null when it is not one. */
    static String[] split(String form) {
        if (form == null) return null;
        int at = form.indexOf(SEP);
        if (at <= 0 || form.indexOf(SEP, at + 1) >= 0) return null;
        String a = form.substring(0, at), b = form.substring(at + SEP.length());
        if (!oneWord(a) || !oneWord(b)) return null;
        return new String[]{a, b};
    }

    private static boolean oneWord(String w) {
        return !w.isEmpty() && WORD.matcher(w).matches();
    }

    // ------------------------------------------------------------------ the words of a sentence

    /** A word of a sentence, as {@link Stories#words} reads them. */
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /**
     * Words that start a new clause of their own (the particle or participle before them closes one). "denn"
     * too, but not in a question, where it is a particle ("Wo bist du denn gewesen?"): see {@link #dennJoins}.
     */
    private static final Set<String> JOINS = new HashSet<>(Arrays.asList("und", "oder", "aber", "sondern"));
    /** Of {@link #JOINS}, the ones that may join two nouns in one clause ("Ich habe Brot und Milch gekauft"). */
    private static final Set<String> NOUN_JOINS = new HashSet<>(Arrays.asList("und", "oder"));

    /** One word of a sentence: where it stands, its text, the number of its clause. */
    private static final class Tok {
        final int start, end, clause;
        final String text;
        final boolean sentenceStart;

        Tok(int start, int end, String text, int clause, boolean sentenceStart) {
            this.start = start;
            this.end = end;
            this.text = text;
            this.clause = clause;
            this.sentenceStart = sentenceStart;
        }

        int[] at() {
            return new int[]{start, end};
        }
    }

    /**
     * The words of a sentence with their clauses: a new clause after , ; : . ! ? – — ( ) (not a dot after a
     * number of one or two digits: "am 3. Mai") and at und, oder, aber, sondern (not at und or oder between two
     * nouns before the word closing the clause: "Ich habe Brot und Milch gekauft"). A new sentence starts after
     * . ! ? (not a number's dot) and at a quote after a colon (Er fragt: „Stehst du auf?“).
     */
    private static List<Tok> words(String sentence) {
        List<int[]> at = new ArrayList<>();
        List<Boolean> breaks = new ArrayList<>(), starts = new ArrayList<>();
        Matcher m = WORD.matcher(sentence);
        int last = 0;
        while (m.find()) {
            String between = sentence.substring(last, m.start());
            boolean newSentence = at.isEmpty(), brk = false;
            for (int i = 0; i < between.length(); i++) {
                char c = between.charAt(i);
                if (",;:.!?–—()".indexOf(c) < 0) continue;
                boolean numberDot = c == '.' && i == 0 && ordinal(sentence, last);
                if (!numberDot) brk = true;
                if (".!?".indexOf(c) >= 0 && !numberDot) newSentence = true;
                if (c == ':' && between.substring(i).matches("(?s).*[„\"«].*")) newSentence = true;
            }
            at.add(new int[]{m.start(), m.end()});
            breaks.add(brk);
            starts.add(newSentence);
            last = m.end();
        }
        List<Tok> out = new ArrayList<>();
        int clause = 0, n = at.size();
        for (int k = 0; k < n; k++) {
            String text = sentence.substring(at.get(k)[0], at.get(k)[1]);
            if (k > 0 && breaks.get(k)) clause++;
            else if (k > 0 && JOINS.contains(text.toLowerCase(Locale.ROOT)) && !nounJoin(sentence, at, breaks, starts, k)) clause++;
            else if (k > 0 && text.equalsIgnoreCase("denn") && dennJoins(sentence, at, k)) clause++;
            out.add(new Tok(at.get(k)[0], at.get(k)[1], text, clause, starts.get(k)));
        }
        return out;
    }

    /** Words a clause after "denn" often starts with (its subject). */
    private static final Set<String> SUBJECTS = new HashSet<>(Arrays.asList("ich", "du", "er", "sie", "es", "wir",
            "ihr", "man", "der", "die", "das", "mein", "meine", "dein", "deine", "sein", "seine", "unser", "unsere",
            "ein", "eine"));

    /**
     * Whether "denn" (word {@code k}) joins two clauses, also without a comma ("Er ist nicht gekommen denn er war
     * krank"), and is no particle: not in a question ("Wo bist du denn gewesen?"), not "mehr denn je" (than),
     * not "denn doch". Where the sentence has no end sign, only when a subject follows.
     */
    private static boolean dennJoins(String s, List<int[]> at, int k) {
        if (k + 1 >= at.size()) return false;
        String before = s.substring(at.get(k - 1)[0], at.get(k - 1)[1]).toLowerCase(Locale.ROOT);
        String after = s.substring(at.get(k + 1)[0], at.get(k + 1)[1]);
        String low = after.toLowerCase(Locale.ROOT);
        if (low.equals("je") || low.equals("doch")) return false;
        if (before.equals("mehr") || before.equals("eher") || before.equals("weniger") || before.equals("lieber")) return false;
        int end = endSign(s, at.get(k)[1]);
        if (end == '?') return false;
        if (end != 0) return true;
        return SUBJECTS.contains(low) || Character.isUpperCase(after.codePointAt(0));
    }

    /**
     * How the sentence going on at {@code from} ends: '?' when its run of end signs has a question mark (also "!?"),
     * '.' or '!' otherwise, 0 when the text ends without one. A dot after a number of one or two digits ("am 3.
     * Mai") or of an ellipsis does not end it.
     */
    private static char endSign(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ends = c == '?' || c == '!' || c == '.' && !(Character.isDigit(s.charAt(i - 1)) && ordinal(s, i))
                    && !(i + 1 < s.length() && s.charAt(i + 1) == '.') && !(i > 0 && s.charAt(i - 1) == '.');
            if (!ends) continue;
            int j = i;
            boolean q = false;
            while (j < s.length() && "?!.".indexOf(s.charAt(j)) >= 0) {
                if (s.charAt(j) == '?') q = true;
                j++;
            }
            return q ? '?' : c;
        }
        return 0;
    }

    /** Whether the number ending at {@code end} has one or two digits (its dot is an ordinal's: "am 3. Mai"). */
    private static boolean ordinal(String s, int end) {
        int b = end;
        while (b > 0 && Character.isDigit(s.charAt(b - 1))) b--;
        return end - b >= 1 && end - b <= 2 && (b == 0 || !Character.isLetter(s.charAt(b - 1)));
    }

    /**
     * Whether word {@code k} (und, oder) joins two nouns in one clause: a noun before it (a capital, not where a
     * sentence starts), a noun after it, and right after that the word closing the clause, in small letters
     * ("Brot und Milch gekauft.", "Brot oder Käse ein.").
     */
    private static boolean nounJoin(String s, List<int[]> at, List<Boolean> breaks, List<Boolean> starts, int k) {
        if (!NOUN_JOINS.contains(s.substring(at.get(k)[0], at.get(k)[1]).toLowerCase(Locale.ROOT))) return false;
        if (k < 1 || k + 2 >= at.size() || starts.get(k - 1) || breaks.get(k + 1) || breaks.get(k + 2)) return false;
        String before = s.substring(at.get(k - 1)[0], at.get(k - 1)[1]), noun = s.substring(at.get(k + 1)[0], at.get(k + 1)[1]),
                close = s.substring(at.get(k + 2)[0], at.get(k + 2)[1]);
        boolean closes = k + 3 == at.size() || breaks.get(k + 3);
        // the closing word a participle (ge…) or a separable prefix: "Zeit und Anna studiert" (Anna studies) is
        // two clauses without a comma, not one
        String low = close.toLowerCase(Locale.ROOT);
        boolean verbEnd = low.startsWith("ge") || PARTICLES.contains(low);
        return closes && verbEnd && Character.isUpperCase(before.codePointAt(0)) && Character.isUpperCase(noun.codePointAt(0))
                && !noun.equals("Sie") && Character.isLowerCase(close.codePointAt(0));
    }

    /** Whether a word of the sentence is {@code want} (in small letters): a capital only where a sentence starts. */
    private static boolean is(Tok t, String want) {
        if (t.text.equals(want)) return true;
        return t.sentenceStart && t.text.equalsIgnoreCase(want);
    }

    private static boolean isAny(Tok t, Set<String> want) {
        for (String w : want) if (is(t, w)) return true;
        return false;
    }

    // ------------------------------------------------------------------ the verb's parts

    /** The verb's infinitive without "sich", in small letters. */
    private static String infinitive(Conjugation c) {
        String v = c.verb.toLowerCase(Locale.ROOT).trim();
        return v.startsWith("sich ") ? v.substring(5).trim() : v;
    }

    private static String info(Conjugation c, String label) {
        for (Conjugation.Info i : c.info) if (i.label.equals(label)) return i.value;
        return null;
    }

    /** The participle as one word ("gegangen", "aufgestanden"), or null. */
    static String participle(Conjugation c) {
        String pp = c == null ? null : info(c, "Participle");
        return pp == null || !oneWord(pp) ? null : pp.toLowerCase(Locale.ROOT);
    }

    /** "haben" or "sein": the helping verb of the verb's Perfekt, or null. */
    static String auxiliary(Conjugation c) {
        String a = c == null ? null : info(c, "Perfect with");
        return "haben".equals(a) || "sein".equals(a) ? a : null;
    }

    /** The separable prefix as one word ("auf", "an"), or null for a verb with none. */
    static String particle(Conjugation c) {
        String p = c == null ? null : info(c, "Separable prefix");
        return p == null || !oneWord(p) ? null : p.toLowerCase(Locale.ROOT);
    }

    /** The helping verb's forms (present, then past), person by person: {"bin", "bist", …} and {"war", …}. */
    private static String[][] auxForms(String aux) {
        Conjugation a = Conjugation.of(Lang.DE, aux);
        if (a == null) return new String[0][];
        List<String[]> out = new ArrayList<>();
        for (String name : new String[]{"Present", "Simple past"}) {
            Conjugation.Tense t = a.tense(name);
            if (t == null) continue;
            String[] f = new String[t.forms.length];
            for (int i = 0; i < f.length; i++) f[i] = t.forms[i].trim().toLowerCase(Locale.ROOT);
            out.add(f);
        }
        return out.toArray(new String[0][]);
    }

    private static Set<String> all(String[][] forms) {
        Set<String> s = new HashSet<>();
        for (String[] f : forms) for (String x : f) if (oneWord(x)) s.add(x);
        return s;
    }

    /** The finite part of a separable verb's forms ("stehe", "stand", "steh"): the forms ending with its particle. */
    private static Set<String> stems(Conjugation c, String particle) {
        Set<String> s = new HashSet<>();
        for (String name : new String[]{"Present", "Simple past", "Imperative"}) {
            Conjugation.Tense t = c.tense(name);
            if (t == null) continue;
            for (String f : t.forms) {
                String[] w = f.trim().toLowerCase(Locale.ROOT).split("\\s+");
                if (w.length >= 2 && w[w.length - 1].equals(particle) && oneWord(w[0])) s.add(w[0]);
            }
        }
        return s;
    }

    // ------------------------------------------------------------------ finding the parts

    /**
     * The verb's two parts in {@code sentence} (a German verb's table {@code c}): its Perfekt, else its split
     * form; null when neither is there safely (then the one-word gap stays).
     */
    static Parts find(String sentence, Conjugation c) {
        if (sentence == null || c == null || c.lang != Lang.DE) return null;
        List<Tok> w = words(sentence);
        Parts p = perfect(sentence, w, c);
        return p != null ? p : split(sentence, w, c);
    }

    /** The form for the gap when the verb is in two parts there ("bin … gegangen"), else null. */
    static String form(String sentence, Conjugation c) {
        Parts p = find(sentence, c);
        return p == null ? null : p.form();
    }

    private static Parts perfect(String sentence, List<Tok> w, Conjugation c) {
        String pp = participle(c), aux = auxiliary(c);
        if (pp == null || aux == null) return null;
        Set<String> auxes = all(auxForms(aux));
        for (int j = 0; j < w.size(); j++) {
            Tok t = w.get(j);
            if (!t.text.equals(pp)) continue;
            // "zu" and the infinitive, written as the participle (Ich habe noch viel zu bekommen): no Perfekt
            if (j > 0 && w.get(j - 1).clause == t.clause && w.get(j - 1).text.equalsIgnoreCase("zu")) continue;
            boolean last = j + 1 == w.size() || w.get(j + 1).clause != t.clause;
            if (!last) {
                // a subordinate clause: the participle, then the helping verb closing it ("…, weil ich gegangen bin")
                Tok n = w.get(j + 1);
                boolean nLast = j + 2 == w.size() || w.get(j + 2).clause != n.clause;
                if (nLast && isAny(n, auxes)) return new Parts(sentence, t.at(), n.at(), true, true);
                continue;
            }
            // a main clause: the nearest form of the helping verb before it, in its clause
            for (int i = j - 1; i >= 0 && w.get(i).clause == t.clause; i--)
                if (isAny(w.get(i), auxes)) return new Parts(sentence, w.get(i).at(), t.at(), true, false);
        }
        return null;
    }

    private static Parts split(String sentence, List<Tok> w, Conjugation c) {
        String part = particle(c);
        if (part == null) return null;
        Set<String> stems = stems(c, part);
        if (stems.isEmpty()) return null;
        for (int j = 0; j < w.size(); j++) {
            Tok t = w.get(j);
            if (!t.text.equals(part)) continue;
            boolean last = j + 1 == w.size() || w.get(j + 1).clause != t.clause;
            if (!last) continue;
            for (int i = j - 1; i >= 0 && w.get(i).clause == t.clause; i--)
                if (isAny(w.get(i), stems)) return new Parts(sentence, w.get(i).at(), t.at(), false, false);
        }
        return null;
    }

    /**
     * Where the two parts of {@code form} ("bin … gegangen") stand in {@code sentence}: {start1, end1, start2,
     * end2}, found as {@link #find} finds them (the second part, then the nearest first part before it in its
     * clause), or null.
     */
    static int[] locate(String sentence, String form) {
        String[] p = split(form);
        if (sentence == null || p == null) return null;
        List<Tok> w = words(sentence);
        for (int j = 0; j < w.size(); j++) {
            if (!w.get(j).text.equals(p[1])) continue;
            for (int i = j - 1; i >= 0 && w.get(i).clause == w.get(j).clause; i--)
                if (w.get(i).text.equals(p[0])) return new int[]{w.get(i).start, w.get(i).end, w.get(j).start, w.get(j).end};
        }
        return null;
    }

    /** The sentence with both parts left out: "Gestern ___ ich ins Kino ___." (the sentence itself when they are not found). */
    static String gapped(String sentence, String form) {
        if (sentence == null) return "";
        int[] at = locate(sentence, form);
        if (at == null) return sentence;
        return sentence.substring(0, at[0]) + "___" + sentence.substring(at[1], at[2]) + "___" + sentence.substring(at[3]);
    }

    // ------------------------------------------------------------------ the typed answer

    /** The typed answer with "…", "..." and commas between the parts made spaces: "bin…gegangen" → "bin gegangen". */
    static String spaced(String typed) {
        if (typed == null) return "";
        return typed.replace("…", " ").replace("...", " ").replace(",", " ").replaceAll("\\s+", " ").trim();
    }

    /**
     * How a typed answer to a two-part gap went ({@link WordQuiz#RIGHT}, ALMOST, WRONG): the two parts in their
     * order, with a space, "…", "..." or a comma between them; letter case does not count (as in every typed
     * answer). One letter off is a slip (ALMOST), unless the part typed otherwise is a mistake of its own (see
     * {@link #wrongPart}): another form of the verb (hat for hast, steht for stehst), another separable prefix
     * (stehe aus for stehe auf), a participle made wrong (geschwimmen, getrinken, gegeht): then it is wrong.
     */
    static int check(Lang lang, String verb, String form, String typed) {
        String[] p = split(form);
        if (p == null) return WordQuiz.WRONG;
        String right = p[0] + " " + p[1];
        String t = spaced(typed);
        WordQuiz.Question q = new WordQuiz.Question(WordQuiz.WRITE, lang, "", "", right, Collections.singletonList(right),
                new ArrayList<>(), verb);
        int v = WordQuiz.check(q, t);
        if (v == WordQuiz.ALMOST) {
            String n = WordQuiz.norm(lang, t);
            String[] two = n.split(" ");
            if (verb != null && (WordQuiz.isForm(lang, verb, n) || two.length == 2 && WordQuiz.isForm(lang, verb, two[1] + " " + two[0])))
                v = WordQuiz.WRONG;
            else if (isAuxForm(two, p, lang)) v = WordQuiz.WRONG;
            else if (two.length == 2 && lang == Lang.DE) {
                Conjugation c = verb == null ? null : Conjugation.of(lang, verb);
                String[] typedParts = t.toLowerCase(Locale.ROOT).split(" ");
                for (int k = 0; k < 2 && typedParts.length == 2; k++)
                    if (wrongPart(lang, c, p, k, typedParts[k])) v = WordQuiz.WRONG;
            }
        }
        return v;
    }

    /** Separable prefixes a learner may type for another (stehe aus for stehe auf, rufe ab for rufe an). */
    private static final Set<String> PARTICLES = new HashSet<>(Arrays.asList(
            "ab", "an", "auf", "aus", "bei", "ein", "fern", "fest", "fort", "her", "hin", "los", "mit", "nach", "um", "vor",
            "vorbei", "weg", "weiter", "wieder", "zu", "zurück", "zusammen", "durch", "über", "unter", "dabei", "heim", "hoch",
            "teil", "statt", "kennen"));

    private static final String VOWELS = "aeiouyäöü";

    /**
     * Whether part {@code k} of the answer {@code right} typed as {@code typed} (in small letters) is a mistake of
     * its own, not a typing slip: where the answer has the separable prefix, another prefix (aus for auf); where
     * it has the participle, one of {@link #wrongParticiples}, the participle with its vowels changed
     * (geschwimmen for geschwommen, getrunken → getrinken), or made with the other ending (gegeht, gemachen,
     * gefahrt, gekaufen). A letter left out, doubled or swapped (gegngen, auff) stays a slip.
     */
    static boolean wrongPart(Lang lang, Conjugation c, String[] right, int k, String typed) {
        String r = letters(right[k]), x = letters(typed);
        if (WordQuiz.norm(lang, r).equals(WordQuiz.norm(lang, x))) return false;
        // an umlaut typed without its dots (gehort for gehört, on a keyboard without them), or one letter left out
        // or added (gearbeitt, gemachet): a slip, as everywhere else in the app
        if (plain(r).equals(plain(x)) || oneLetterApart(r, x)) return false;
        String sep = particle(c), pp = participle(c);
        boolean isParticle = sep != null ? k == 1 && r.equals(sep) : k == 1 && PARTICLES.contains(r) && !auxWord(right[0]);
        if (isParticle) return PARTICLES.contains(x) || PARTICLES.contains(WordQuiz.norm(lang, x));
        boolean isParticiple = pp != null ? r.equals(pp) : auxWord(right[1 - k]) && !auxWord(r);
        if (!isParticiple) return false;
        if (c != null) for (String bad : wrongParticiples(c)) if (bad.equals(x)) return true;
        if (vowelsOnly(r, x) || vowelsOnly(WordQuiz.norm(lang, r), WordQuiz.norm(lang, x))) return true;
        // the other ending: -t for -en and -en for -t (gegeht, gemachen), with ge- or without
        String base = r.endsWith("en") ? r.substring(0, r.length() - 2) : r.endsWith("t") ? r.substring(0, r.length() - 1) : null;
        if (base != null && (x.equals(base + "t") || x.equals(base + "en") || x.equals(base + "et"))) return true;
        return false;
    }

    /** {@code w} with ä, ö, ü as a, o, u. */
    private static String plain(String w) {
        return w.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u');
    }

    /** Whether {@code b} is {@code a} with one letter more or one letter less. */
    static boolean oneLetterApart(String a, String b) {
        if (Math.abs(a.length() - b.length()) != 1) return false;
        String longer = a.length() > b.length() ? a : b, shorter = a.length() > b.length() ? b : a;
        int i = 0;
        while (i < shorter.length() && shorter.charAt(i) == longer.charAt(i)) i++;
        return shorter.substring(i).equals(longer.substring(i + 1));
    }

    /** A word in small letters, without the signs around it. */
    private static String letters(String w) {
        return w.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}'’-]", "");
    }

    /**
     * Whether two words of the same length differ only in vowels, in one place or more (geschwommen,
     * geschwimmen; geblieben, gebleiben). Two vowels side by side swapped (gekauft, gekuaft) are a slip, not
     * this, unless they are ie and ei.
     */
    private static boolean vowelsOnly(String a, String b) {
        if (a.length() != b.length() || a.equals(b)) return false;
        int first = -1, last = -1;
        for (int i = 0; i < a.length(); i++) {
            char x = a.charAt(i), y = b.charAt(i);
            if (x == y) continue;
            if (VOWELS.indexOf(x) < 0 || VOWELS.indexOf(y) < 0) return false;
            if (first < 0) first = i;
            last = i;
        }
        boolean swapped = last == first + 1 && a.charAt(first) == b.charAt(last) && a.charAt(last) == b.charAt(first);
        String pair = a.substring(first, last + 1);
        return !swapped || pair.equals("ie") || pair.equals("ei");
    }

    /** Whether a word is a form of haben or sein (present or past). */
    private static boolean auxWord(String w) {
        String x = w.toLowerCase(Locale.ROOT);
        return all(auxForms("haben")).contains(x) || all(auxForms("sein")).contains(x);
    }

    /** Whether a typed part where the answer has a helping verb is another form of haben or sein (hat for hast). */
    private static boolean isAuxForm(String[] typed, String[] right, Lang lang) {
        if (typed.length != 2) return false;
        for (int k = 0; k < 2; k++) {
            String r = WordQuiz.norm(lang, right[k]);
            if (r.equals(WordQuiz.norm(lang, typed[k]))) continue;
            for (String aux : new String[]{"haben", "sein"})
                if (all(auxForms(aux)).contains(r) && WordQuiz.isForm(lang, aux, typed[k])) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ choices

    /** Verbs whose Perfekt takes haben as well as sein (Ich bin nach Berlin gefahren / Ich habe das Auto gefahren). */
    private static final Set<String> BOTH = new HashSet<>(Arrays.asList(
            "fahren", "fliegen", "schwimmen", "reiten", "segeln", "rudern", "paddeln", "surfen", "joggen", "treten",
            "stoßen", "brechen", "schmelzen", "frieren", "verderben", "trocknen", "ziehen", "tanzen", "klettern",
            "starten", "landen", "biegen", "scheiden", "heilen", "rasen",
            // sein in the Perfekt, but "habe … gelaufen" / "habe … gefolgt" are right too (a race run, an order obeyed)
            "laufen", "folgen"));

    /** Subject pronouns with one person each: ich, du, wir (the place of their form in a table). */
    private static final String[] PRONOUNS = {"ich", "du", null, "wir"};

    /**
     * Up to four answers for a two-part gap ({@code form}, as {@link #find} gave it in {@code sentence}), one
     * right, in random order. The wrong ones are wrong in a useful way and never another right one: in a
     * Perfekt the other helping verb (habe … gegangen; only for a verb with sein that never takes haben), a
     * participle made wrong (gegeht, gegehen, geaufstanden) and the parts swapped; in a split verb the parts
     * swapped (auf … stehe) and, when the clause's subject is ich, du or wir, another person's form (stehst …
     * auf). The first word has a capital when the right one has one. Only the right one when the form is not
     * the verb's two parts in the sentence.
     */
    static List<String> choices(String sentence, String form, Conjugation c, Random rnd) {
        List<String> out = new ArrayList<>();
        if (form == null) return out;
        out.add(form);
        Parts p = find(sentence, c);
        if (p == null || !p.form().equals(form)) return out;
        boolean capital = Character.isUpperCase(form.codePointAt(0));
        List<String> wrong = new ArrayList<>();
        String inf = infinitive(c);
        if (p.perfect) {
            String aux = p.auxLast ? p.second : p.first, pp = p.auxLast ? p.first : p.second;
            String other = "sein".equals(auxiliary(c)) && !both(inf, c) ? otherAux(aux) : null;
            aux = aux.toLowerCase(Locale.ROOT);
            pp = pp.toLowerCase(Locale.ROOT);
            if (other != null) wrong.add(p.auxLast ? pp + SEP + other : other + SEP + pp);
            for (String bad : wrongParticiples(c)) wrong.add(p.auxLast ? bad + SEP + aux : aux + SEP + bad);
        } else wrong.addAll(personForms(sentence, p, c));
        // the parts swapped: after the other helping verb and the wrong participles, or after the first person's form
        String swapped = p.second.toLowerCase(Locale.ROOT) + SEP + p.first.toLowerCase(Locale.ROOT);
        wrong.add(p.perfect ? wrong.size() : Math.min(1, wrong.size()), swapped);
        for (String x : wrong) {
            if (out.size() >= 4) break;
            String y = capital ? cap(x) : lower(x);
            boolean dup = false;
            for (String o : out) dup |= o.equalsIgnoreCase(y);
            if (!dup) out.add(y);
        }
        Collections.shuffle(out, rnd);
        return out;
    }

    private static boolean both(String inf, Conjugation c) {
        if (BOTH.contains(inf)) return true;
        String sep = particle(c);
        if (sep != null && inf.startsWith(sep) && BOTH.contains(inf.substring(sep.length()))) return true;
        for (String b : BOTH) if (inf.endsWith(b)) return true;       // abfahren, losfliegen, umziehen
        return false;
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    private static String lower(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toLowerCase(Locale.ROOT) + s.substring(1);
    }

    /** The other helping verb in the same person and tense: bin → habe, war → hatte; null when unknown. */
    static String otherAux(String aux) {
        String a = aux.toLowerCase(Locale.ROOT);
        String[][] sein = auxForms("sein"), haben = auxForms("haben");
        for (int t = 0; t < Math.min(sein.length, haben.length); t++)
            for (int i = 0; i < Math.min(sein[t].length, haben[t].length); i++) {
                if (sein[t][i].equals(a)) return haben[t][i];
                if (haben[t][i].equals(a)) return sein[t][i];
            }
        return null;
    }

    /** Inseparable prefixes: their verbs make the participle without ge- (besucht, verstanden). */
    private static final String[] INSEP = {"be", "ge", "er", "ver", "zer", "ent", "emp", "miss"};

    /**
     * Participles made the wrong way, as learners make them, never one of the verb's own forms: ge- before the
     * separable prefix (geaufstanden), the weak ending on a strong verb (gegeht, gefahrt), ge- with the
     * infinitive (gegehen, gemachen), ge- where there is none (gebesucht, gestudiert). At most two.
     */
    static List<String> wrongParticiples(Conjugation c) {
        List<String> out = new ArrayList<>();
        String pp = participle(c);
        if (pp == null) return out;
        String inf = infinitive(c);
        String sep = particle(c);
        if (sep == null) sep = "";
        if (!inf.startsWith(sep) || inf.contains(" ")) return out;
        String rest = inf.substring(sep.length());
        String stem = rest.endsWith("en") ? rest.substring(0, rest.length() - 2)
                : rest.endsWith("ln") || rest.endsWith("rn") ? rest.substring(0, rest.length() - 1) : null;
        boolean noGe = rest.endsWith("ieren");
        for (String pre : INSEP) noGe |= rest.startsWith(pre) && rest.length() > pre.length() + 3;
        List<String> cand = new ArrayList<>();
        String after = pp.substring(Math.min(sep.length(), pp.length()));
        if (!sep.isEmpty() && pp.startsWith(sep) && after.startsWith("ge")) cand.add("ge" + sep + after.substring(2));
        if (stem != null && !stem.isEmpty()) {
            if (noGe) cand.add("ge" + pp);
            else {
                cand.add(sep + "ge" + stem + "t");
                cand.add(sep + "ge" + rest);
            }
        }
        Set<String> own = ownWords(c);
        for (String x : cand) {
            if (out.size() >= 2) break;
            if (x.length() < 4 || x.equals(pp) || own.contains(x) || out.contains(x) || !oneWord(x)) continue;
            out.add(x);
        }
        return out;
    }

    /** Every word of every form of the verb, in small letters. */
    private static Set<String> ownWords(Conjugation c) {
        Set<String> s = new HashSet<>();
        s.add(infinitive(c));
        for (Conjugation.Tense t : c.tenses)
            for (String f : t.forms) if (f != null) for (String x : f.toLowerCase(Locale.ROOT).split("[\\s/]+")) s.add(x.trim());
        return s;
    }

    /**
     * For a split verb whose clause has ich, du or wir as its subject (and the form in the sentence is that
     * person's): the forms of ich, du and er in the same tense written otherwise ("stehst … auf", "steht … auf"
     * for "stehe … auf"); else none. Not for sie or Sie, whose forms may be right either way (sie steht, sie
     * stehen).
     */
    static List<String> personForms(String sentence, Parts p, Conjugation c) {
        List<String> out = new ArrayList<>();
        List<Tok> w = words(sentence);
        int clause = -1;
        for (Tok t : w) if (t.start == p.start1) clause = t.clause;
        int person = -1;
        for (Tok t : w) {
            if (t.clause != clause) continue;
            for (int i = 0; i < PRONOUNS.length; i++)
                if (PRONOUNS[i] != null && t.text.equalsIgnoreCase(PRONOUNS[i])) person = person == -1 || person == i ? i : -2;
        }
        if (person < 0) return out;
        String right = p.first.toLowerCase(Locale.ROOT), part = p.second.toLowerCase(Locale.ROOT);
        for (String name : new String[]{"Present", "Simple past"}) {
            Conjugation.Tense t = c.tense(name);
            if (t == null || person >= t.forms.length || !first(t.forms[person], part).equals(right)) continue;
            for (int i = 0; i < 3 && i < t.forms.length; i++) {
                String f = first(t.forms[i], part);
                if (i != person && !f.isEmpty() && !f.equals(right) && !out.contains(f + SEP + p.second)) out.add(f + SEP + p.second);
            }
            return out;
        }
        return out;
    }

    /** The first word of a form that ends with {@code particle} ("stehe" of "stehe auf"), in small letters; "" otherwise. */
    private static String first(String form, String particle) {
        String[] f = form.trim().toLowerCase(Locale.ROOT).split("\\s+");
        return f.length >= 2 && f[f.length - 1].equals(particle) ? f[0] : "";
    }

    // ------------------------------------------------------------------ a sentence with the verb in two parts

    /**
     * A sentence with the German verb {@code c} in two parts (its Perfekt: "Ich bin ins Kino gegangen", or split:
     * "Ich stehe um sieben Uhr auf") from {@code sources} (the best kind first), as {@link WordOfDay#example}
     * chooses one: of {@link WordOfDay#EXAMPLE_MIN}–{@link WordOfDay#EXAMPLE_MAX} words, with a translation, the
     * one nearest to seven words (the first of those) of the first source that has one. Null when none has it.
     */
    static Stories.Line example(Conjugation c, List<List<Stories.Line>> sources) {
        if (c == null || sources == null || c.lang != Lang.DE) return null;
        String part = particle(c), pp = participle(c);
        if (part == null && pp == null) return null;
        for (List<Stories.Line> lines : sources) {
            if (lines == null) continue;
            Stories.Line best = null;
            int bestScore = Integer.MAX_VALUE;
            for (Stories.Line l : lines) {
                if (l == null || l.fa.isEmpty() && l.other.isEmpty()) continue;
                if (!(pp != null && l.text.contains(pp) || part != null && l.text.contains(part))) continue;
                int n = Stories.words(l.text).size();
                if (n < WordOfDay.EXAMPLE_MIN || n > WordOfDay.EXAMPLE_MAX) continue;
                int score = Math.abs(n - 7);
                if (score >= bestScore || find(l.text, c) == null) continue;
                best = l;
                bestScore = score;
            }
            if (best != null) return best;
        }
        return null;
    }

    // ------------------------------------------------------------------ kept for the app run

    /** Two-part sentences looked for, per {@link SentenceFinder#key}: an array of one (the line, or null: none). */
    private static final SentenceFinder.Lru<String, Stories.Line[]> SPLIT = new SentenceFinder.Lru<>(SentenceFinder.CACHE);

    /** The two-part sentence kept for {@code key}: null when not looked for yet, else an array of one (its line may be null). */
    static Stories.Line[] cached(String key) {
        synchronized (SPLIT) {
            return SPLIT.get(key);
        }
    }

    /** Keeps the two-part sentence found for {@code key} (also that there is none). */
    static void keep(String key, Stories.Line line) {
        synchronized (SPLIT) {
            SPLIT.put(key, new Stories.Line[]{line});
        }
    }

    /** Forgets every kept two-part sentence (for the tests). */
    static void clear() {
        synchronized (SPLIT) {
            SPLIT.clear();
        }
    }
}
