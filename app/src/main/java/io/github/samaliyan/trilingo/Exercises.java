package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Grammar exercises, made from the lessons and the built-in word data so every answer is right by construction:
 * <ul>
 *   <li><b>Practice</b> — multiple-choice questions: fill in a form from a lesson's table ("du ___ (sein)"),
 *       a gap in a lesson example, articles of real nouns, verb forms from the conjugation engines.</li>
 *   <li><b>Find the mistake</b> — one correct sentence (a lesson example) and versions of it with a typical
 *       mistake (wrong article, verb not in second position, wrong verb form …); pick the correct one.</li>
 *   <li><b>Type the form</b> — a lesson example with its marked part blanked, the infinitive (or noun) in
 *       brackets; <b>der, die or das</b>; <b>Put into …</b> (a sentence and its other form from the lesson's
 *       table); <b>Listen and choose</b> (an example is spoken, pick it among three). See {@link Question}.</li>
 * </ul>
 * A lesson's set mixes these kinds; with the same {@link Random} seed it is the same set.
 * Each call gives a new set; questions already asked in this session are avoided. Pure Java.
 */
final class Exercises {
    static final class Question {
        /**
         * CHOICE: pick one of {@link #options}. ORDER: tap the words ({@link #options}, shuffled) in the right order.
         * TYPE: type the blanked part of the sentence ({@link #prompt} has "___" and maybe "  (base form)");
         * {@link #options} are the accepted answers, the first the right one. ARTICLE: der / die / das
         * ({@link #options} always in that order). TRANSFORM: type {@link #sentence} put into {@link #target}
         * ("Perfekt"); {@link #options} as for TYPE. LISTEN: {@link #sentence} is spoken (not shown); pick it
         * among {@link #options}; {@link #explain} is its Persian translation.
         */
        static final int CHOICE = 0, ORDER = 1, TYPE = 2, ARTICLE = 3, TRANSFORM = 4, LISTEN = 5;
        final int type;
        final String prompt, hint, explain, lessonId;
        final List<String> options;
        final int answer;
        /** TRANSFORM: the sentence to change; LISTEN: the sentence that is spoken. Else "". */
        final String sentence;
        /** TYPE: the hint in brackets (base form, noun) or ""; TRANSFORM: the form to put it into. Else "". */
        final String target;
        /**
         * "Which sentence is correct?": for each option what is wrong with it ("" for the right one), so that the
         * why shown is the one of the sentence tapped ({@link #explain} has the first wrong one's). Else empty.
         */
        List<String> reasons = Collections.emptyList();
        /** "Which sentence is correct?" of the lesson's own ({@link PracticeData.Choice}): the rule, by language. Else empty. */
        java.util.Map<Lang, String> why = Collections.emptyMap();

        /** Why a typed form or an article is the right one, as {@link GrammarWhy#reason} reads it ("Article: der Hund"); else "". */
        String rule = "";

        /** What is wrong with option {@code i} ({@link #reasons}), or null when it is not known. */
        String reason(int i) {
            return i >= 0 && i < reasons.size() && !reasons.get(i).isEmpty() ? reasons.get(i) : null;
        }

        Question(String prompt, String hint, List<String> options, int answer, String explain, String lessonId) {
            this(CHOICE, prompt, hint, options, answer, explain, lessonId);
        }

        Question(int type, String prompt, String hint, List<String> options, int answer, String explain, String lessonId) {
            this(type, prompt, hint, options, answer, explain, lessonId, "", "");
        }

        Question(int type, String prompt, String hint, List<String> options, int answer, String explain, String lessonId,
                 String sentence, String target) {
            this.type = type;
            this.prompt = prompt;
            this.hint = hint == null ? "" : hint;
            this.options = Collections.unmodifiableList(new ArrayList<>(options));
            this.answer = answer;
            this.explain = explain == null ? "" : explain;
            this.lessonId = lessonId;
            this.sentence = sentence == null ? "" : sentence;
            this.target = target == null ? "" : target;
        }

        /** The answer is typed (TYPE, TRANSFORM), not tapped. */
        boolean typed() {
            return type == TYPE || type == TRANSFORM;
        }

        /** The question is heard (LISTEN): a big speaker button, played once when shown. */
        boolean audio() {
            return type == LISTEN;
        }

        /** The right answer: the right option, or the sentence (ORDER). */
        String right() {
            if (type == ORDER) return explain;
            return answer >= 0 && answer < options.size() ? options.get(answer) : "";
        }

        /**
         * The question as one text, the same wherever it is asked (it keys "My mistakes"): the prompt, the
         * words of a word-order question, the hint; a listening question gives its meaning, not the sentence.
         */
        String text() {
            String p = prompt;
            if (type == ORDER) {
                List<String> words = orderWords(explain);      // not the tiles: they may be in small letters
                words.sort(String.CASE_INSENSITIVE_ORDER);
                p = prompt + ": " + String.join(" / ", words);
            }
            if (type == LISTEN) return explain.isEmpty() ? p : p + "\n" + explain;
            return hint.isEmpty() ? p : p + "\n" + hint;
        }
    }

    /** The question types {@link #practice} may give (all by default). */
    private final Set<Integer> allowed = new HashSet<>(Arrays.asList(Question.CHOICE, Question.ORDER, Question.TYPE,
            Question.ARTICLE, Question.TRANSFORM, Question.LISTEN));

    /**
     * Only these question types from now on (for a screen that cannot show the others, e.g. no typing):
     * {@code allow(Question.CHOICE, Question.ORDER, Question.ARTICLE)}. CHOICE is always allowed.
     */
    Exercises allow(int... types) {
        allowed.clear();
        allowed.add(Question.CHOICE);
        for (int t : types) allowed.add(t);
        return this;
    }

    // ================================================================== typed answers

    /**
     * True when {@code typed} is a right answer of a TYPE or TRANSFORM question (any of its options): case,
     * spaces at the ends and doubled spaces do not count; ae / oe / ue / ss count as ä / ö / ü / ß; closing
     * punctuation does not count (in a TRANSFORM, no punctuation counts at all).
     */
    static boolean accepts(Question q, String typed) {
        if (q == null || typed == null) return false;
        boolean sentence = q.type == Question.TRANSFORM;
        String t = foldAnswer(typed, sentence);
        if (t.isEmpty()) return false;
        for (String o : q.options) if (foldAnswer(o, sentence).equals(t)) return true;
        return false;
    }

    /** Whether the words put in order are the sentence of an ORDER question (its tiles have no full stop and no first capital). */
    static boolean ordered(Question q, String given) {
        return q != null && given != null && foldAnswer(given, true).equals(foldAnswer(q.explain, true));
    }

    /** An answer as it is compared: see {@link #accepts}. */
    static String foldAnswer(String s, boolean sentence) {
        String x = s.toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\'').replace('`', '\'')
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        if (sentence) x = x.replaceAll("[^\\p{L}\\p{N}' ]", " ");
        else x = x.replaceAll("^[\\s.,!?;:\"„“”«»…]+", "").replaceAll("[\\s.,!?;:\"„“”«»…]+$", "");
        return x.trim().replaceAll("\\s+", " ");
    }

    private final Grammar grammar;
    private final Nouns nouns;
    private final Levels deLevels;
    private final Words deWords;
    private final Random rnd;
    private final Set<String> seen = new HashSet<>();

    Exercises(Grammar grammar, Nouns nouns, Levels deLevels, Words deWords, Random rnd) {
        this.grammar = grammar;
        this.nouns = nouns;
        this.deLevels = deLevels;
        this.deWords = deWords;
        this.rnd = rnd;
    }

    // ================================================================== practice

    /**
     * Up to {@code n} new questions for one lesson: its own questions first; lessons with few of them are
     * filled up with "which sentence is correct?" and "put the words in order" from the lesson's examples.
     */
    List<Question> practice(Grammar.Lesson l, int n) {
        List<Question> classic = new ArrayList<>();
        for (int round = 0; round < 3 && classic.size() < n * 3; round++) classic.addAll(candidates(l));
        Collections.shuffle(classic, rnd);
        // the other kinds, one of each in turn (their order differs from set to set): first those about the lesson's rule,
        // then the others; hearing a sentence and putting its words in order at most once each
        List<List<Question>> kinds = new ArrayList<>(Arrays.asList(typeQuestions(l), mistakes(l.lang, l, n)));
        List<List<Question>> more = new ArrayList<>(Arrays.asList(listenQuestions(l), articleQuestions(l), transformQuestions(l), order(l, n)));
        for (List<List<Question>> ks : Arrays.asList(kinds, more)) {
            for (List<Question> k : ks) Collections.shuffle(k, rnd);
            Collections.shuffle(ks, rnd);
        }
        kinds.addAll(more);
        List<Question> out = new ArrayList<>();
        Set<String> now = new HashSet<>();
        // first only questions not asked before, each sentence once in the set (one question gives away another's answer);
        // then those asked before; a sentence twice only when the set would be too short (a lesson with few sentences,
        // as on sounds, has a shorter set)
        for (int pass = 0; pass < 3 && out.size() < (pass < 2 ? n : Math.min(n, ENOUGH)); pass++) {
            boolean fresh = pass == 0;
            once = pass < 2;
            take(classic, out, now, Math.min(n, out.size() + Math.max(1, n / 2)), fresh);
            for (boolean any = true; any && out.size() < n; ) {
                any = false;
                for (List<Question> k : kinds) if (out.size() < n && take(k, out, now, out.size() + 1, fresh)) any = true;
            }
            take(classic, out, now, n, fresh);
        }
        once = false;
        for (Question q : out) seen.add(key(q));
        // filled up (asked before or not), but never a question twice in one set
        if (out.size() < Math.min(n, ENOUGH)) addNew(mistakes(l.lang, l, n), out, now, n);              // spares for those in the set
        if (out.size() < Math.min(n, ENOUGH) && allowed.contains(Question.ORDER)) addNew(order(l, n), out, now, n);
        Collections.shuffle(out, rnd);
        tapFirst(out, l);
        return out;
    }

    /** Adds the questions of {@code from} not in the set yet ({@code now}: their keys), until it has {@code n}. */
    private void addNew(List<Question> from, List<Question> out, Set<String> now, int n) {
        for (Question q : from) {
            if (out.size() >= n) return;
            if (allowed.contains(q.type) && now.add(key(q))) out.add(q);
        }
    }

    /** Questions that are enough for a set when more would ask for a sentence twice. */
    private static final int ENOUGH = 5;

    /** While a set is made: no sentence twice, and one question each to listen to and to put in order. */
    private boolean once;

    /** The sentences a question shows or asks for, as they are compared: the right one, and the examples offered besides it. */
    static Set<String> sentences(Question q) {
        Set<String> out = new HashSet<>();
        if (q.type == Question.LISTEN) for (String o : q.options) out.add(foldAnswer(o, true));
        else if (q.type == Question.TRANSFORM) {
            out.add(foldAnswer(q.sentence, true));
            out.add(foldAnswer(q.right(), true));
        } else if (q.type == Question.ORDER || q.type == Question.TYPE) out.add(foldAnswer(q.explain, true));
        else if (q.prompt.equals(GrammarWhy.MISTAKE_PROMPT)) out.add(foldAnswer(q.right(), true));
        else if (q.prompt.contains("___") && !q.hint.isEmpty()) out.add(foldAnswer(spoken(q), true));
        return out;
    }

    /** Whether {@code q} may join the set {@code out} while {@link #once} is on. */
    private static boolean fits(Question q, List<Question> out) {
        Set<String> own = sentences(q);
        for (Question o : out) {
            if (o.type == q.type && (q.type == Question.LISTEN || q.type == Question.ORDER)) return false;
            if (!Collections.disjoint(own, sentences(o))) return false;
        }
        return true;
    }

    /** Moves questions from {@code from} to {@code out} until it has {@code upTo}; false when none was taken. */
    private boolean take(List<Question> from, List<Question> out, Set<String> now, int upTo, boolean fresh) {
        boolean took = false;
        for (java.util.Iterator<Question> it = from.iterator(); it.hasNext() && out.size() < upTo; ) {
            Question q = it.next();
            String k = key(q);
            if (!allowed.contains(q.type) || now.contains(k) || fresh && seen.contains(k) || once && !fits(q, out)) continue;
            it.remove();
            now.add(k);
            out.add(q);
            took = true;
        }
        return took;
    }

    /**
     * The first question is one to tap (an easy start, and a lesson with a single question card never has only
     * typing): a typed first question changes place with the first one to tap, or, when there is none, the
     * set gets one to tap instead of its last question.
     */
    private void tapFirst(List<Question> out, Grammar.Lesson l) {
        if (out.isEmpty() || !out.get(0).typed()) return;
        for (int i = 1; i < out.size(); i++) if (!out.get(i).typed()) {
            Collections.swap(out, 0, i);
            return;
        }
        // one to tap that is not in the set already (it would be asked twice)
        Set<String> in = new HashSet<>();
        for (int i = 1; i < out.size(); i++) in.add(key(out.get(i)));
        List<Question> tap = new ArrayList<>();
        for (Question q : mistakes(l.lang, l, 3)) if (!in.contains(key(q)) && fits(q, out)) tap.add(q);
        if (tap.isEmpty()) for (Question q : mistakes(l.lang, l, 3)) if (!in.contains(key(q))) tap.add(q);
        if (tap.isEmpty()) for (Question q : order(l, 3)) if (!in.contains(key(q))) tap.add(q);
        if (tap.isEmpty()) {
            for (Question q : listenQuestions(l)) if (allowed.contains(q.type) && !in.contains(key(q))) { tap.add(q); break; }
        }
        if (tap.isEmpty()) return;
        if (out.size() > 1) out.set(out.size() - 1, out.get(0));
        out.set(0, tap.get(0));
    }

    /** What makes a question the same as another (not asked twice in a set, avoided in the next sets). */
    static String key(Question q) {
        return q.prompt + "|" + q.hint + (q.sentence.isEmpty() ? "" : "|" + q.sentence);
    }

    /** "Put the words in order" from the lesson's examples (short sentences only). */
    List<Question> order(Grammar.Lesson l, int n) {
        List<String[]> ex = new ArrayList<>(l.examples);
        Collections.shuffle(ex, rnd);
        List<Question> out = new ArrayList<>();
        for (int pass = 0; pass < 2 && out.size() < n; pass++) {
            for (String[] e : ex) {
                if (out.size() >= n) break;
                String k = "O|" + e[0];
                if (pass == 0 && seen.contains(k) || containsQuestion(out, e[0])) continue;
                List<String> words = orderWords(e[0]);
                if (words.size() < 3 || words.size() > 9) continue;
                List<String> tiles = orderTiles(words, l.lang), shuffled = new ArrayList<>(tiles);
                for (int t = 0; t < 10 && shuffled.equals(tiles); t++) Collections.shuffle(shuffled, rnd);
                if (shuffled.equals(tiles)) continue;
                seen.add(k);
                out.add(new Question(Question.ORDER, "Put the words in order", e[1], shuffled, -1, String.join(" ", words), l.id));
            }
        }
        return out;
    }

    private static boolean containsQuestion(List<Question> qs, String sentence) {
        for (Question q : qs) if (q.explain.equals(sentence)) return true;
        return false;
    }

    /** The words of a sentence for "put in order": final punctuation stays on the last word. */
    static List<String> orderWords(String sentence) {
        List<String> out = new ArrayList<>();
        for (String w : sentence.trim().split("\\s+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    /**
     * The words to tap: without the full stop, and the first one in small letters unless it is written with a capital
     * anywhere (a noun, a name, I, Sie), so that neither shows which word is the first and which the last. Where another
     * part of the sentence could stand first as well (Morgen fahre ich … / Ich fahre morgen …) the capital stays: it says
     * which of the right orders is meant.
     */
    private List<String> orderTiles(List<String> words, Lang lang) {
        List<String> out = new ArrayList<>(words);
        int last = out.size() - 1;
        out.set(last, out.get(last).replaceAll("[.!?]+$", ""));
        String first = out.get(0), plain = bare(first);
        if (plain.isEmpty() || !Character.isUpperCase(plain.charAt(0)) || plain.matches("I|I'.*|Sie|Ihr|Ihre|Ihnen")) return out;
        if (otherStart(words, lang)) return out;
        String low = plain.toLowerCase(Locale.ROOT);
        boolean small = lang == Lang.DE ? DE_FIRST.contains(low) || germanVerb(plain, true, true) != null && (nouns == null || nouns.exact(plain) == null)
                : EN_FIRST.contains(low);
        if (small) out.set(0, first.substring(0, 1).toLowerCase(Locale.ROOT) + first.substring(1));
        return out;
    }

    /** Whether another part of the statement could stand first: it has a time, a place, "bitte", or a second clause. */
    private static boolean otherStart(List<String> words, Lang lang) {
        if (words.get(words.size() - 1).endsWith("?")) return false;
        String first = bare(words.get(0)).toLowerCase(Locale.ROOT);
        if (lang == Lang.DE && !DE_SUBJECT.contains(first)) return true;
        for (int i = 0; i < words.size(); i++) if ((lang == Lang.DE ? DE_MOVES : EN_MOVES).contains(bare(words.get(i)).toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** What a German statement begins with when it begins with its subject. */
    private static final Set<String> DE_SUBJECT = new HashSet<>(Arrays.asList(("ich du er es wir ihr man der die das ein eine kein keine mein meine dein deine "
            + "sein seine unser unsere wer was viele alle niemand jemand diese dieser dieses jeder jede jedes").split(" ")));
    /** Words that begin (or are) a part of the sentence that can stand first. */
    private static final Set<String> DE_MOVES = new HashSet<>(Arrays.asList(("heute morgen gestern übermorgen vorgestern jetzt dann danach später bald gleich "
            + "sofort hier dort da oben unten draußen drinnen oft manchmal immer nie selten meistens abends morgens mittags nachmittags nachts montags leider "
            + "vielleicht natürlich bitte trotzdem deshalb deswegen darum am im um in an auf mit nach bei beim von vom zu zum zur seit für ohne gegen "
            + "durch vor hinter unter über neben zwischen trotz wegen während aus bis ab ins ans jeden jede jedes nächste nächsten letzte letzten diese diesen "
            + "wenn weil als ob dass obwohl nachdem bevor falls damit sobald solange indem je").split(" ")));
    private static final Set<String> EN_MOVES = new HashSet<>(Arrays.asList(("yesterday today tomorrow tonight now then later soon sometimes usually often "
            + "every last next at in on after before since until if unless when while although though because please here there maybe perhaps").split(" ")));

    /** Words a sentence may start with that are written small inside one. */
    private static final Set<String> DE_FIRST = new HashSet<>(Arrays.asList(("ich du er es wir man der die das den dem ein eine einen einem einer "
            + "kein keine keinen mein meine meinen dein deine unser unsere sein seine was wer wen wem wie wo woher wohin wann warum wieso wessen welche "
            + "welcher welches welchen womit worauf worüber wofür woran heute morgen gestern jetzt dann danach zuerst später bald hier dort da "
            + "am im um in an auf mit nach bei von vom zum zur seit für ohne gegen durch vor hinter unter über neben zwischen trotz wegen während aus "
            + "wenn weil als ob dass obwohl nachdem bevor falls damit sobald je nicht auch leider vielleicht natürlich eigentlich zwar entweder "
            + "weder sowohl alle viele einige manche jeder jede jedes diese dieser dieses diesen beide niemand jemand etwas nichts letzte nächste nächsten "
            + "ja nein bitte danke guten gute hast ist sind bist habe haben hat kann kannst können darf soll muss möchtest würde").split(" ")));
    private static final Set<String> EN_FIRST = new HashSet<>(Arrays.asList(("you he she it we they my your his her its our their this that these those "
            + "the a an there here what who whose whom which when where why how do does did don't doesn't didn't is are am was were isn't aren't have has had "
            + "can can't could will would should must may might let's let if unless when while although though because before after since until as "
            + "in on at by for from with without to of about under over every each some any no not never always usually often sometimes "
            + "yesterday today tomorrow last next someone somebody everyone everybody nobody nothing something people children both neither either "
            + "one two three it's he's she's they're we're you're that's there's what's who's please turn open close look go come take give").split(" ")));

    /** Up to {@code n} new questions from all lessons of a language up to a level (e.g. "B1"). */
    List<Question> practice(Lang lang, String upTo, int n) {
        List<Grammar.Lesson> ls = new ArrayList<>();
        int max = Arrays.asList(Grammar.LEVELS).indexOf(upTo);
        for (Grammar.Lesson l : grammar.of(lang)) if (max < 0 || l.levelIndex() <= max) ls.add(l);
        Collections.shuffle(ls, rnd);
        List<Question> pool = new ArrayList<>();
        for (Grammar.Lesson l : ls) {
            List<Question> c = candidates(l);
            // and one of the other kinds of this lesson
            List<Question> other = new ArrayList<>();
            for (List<Question> k : Arrays.asList(typeQuestions(l), listenQuestions(l), articleQuestions(l), transformQuestions(l)))
                for (Question q : k) if (allowed.contains(q.type)) other.add(q);
            if (!other.isEmpty()) c.add(other.get(rnd.nextInt(other.size())));
            c.removeIf(q -> !allowed.contains(q.type));
            Collections.shuffle(c, rnd);
            pool.addAll(c.subList(0, Math.min(2, c.size())));
            if (pool.size() >= n * 4) break;
        }
        List<Question> out = pick(pool, n);
        Collections.shuffle(out, rnd);
        for (int i = 1; i < out.size() && out.get(0).typed(); i++) if (!out.get(i).typed()) Collections.swap(out, 0, i);
        return out;
    }

    /** True when the lesson has its own practice questions. */
    boolean hasPractice(Grammar.Lesson l) {
        return !candidates(l).isEmpty();
    }

    private List<Question> pick(List<Question> pool, int n) {
        Collections.shuffle(pool, rnd);
        List<Question> out = new ArrayList<>();
        Set<String> now = new HashSet<>();
        for (int pass = 0; pass < 2 && out.size() < n; pass++) {
            for (Question q : pool) {
                if (out.size() >= n) break;
                String k = key(q);
                if (now.contains(k) || (pass == 0 && seen.contains(k))) continue;
                now.add(k);
                out.add(q);
            }
        }
        for (Question q : out) seen.add(key(q));
        return out;
    }

    private List<Question> candidates(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        out.addAll(tableQuestions(l));
        out.addAll(clozeQuestions(l));
        out.addAll(engineQuestions(l));
        return out;
    }

    /**
     * What a speaker button reads once a question is answered: the right sentence (ORDER), the gap of the
     * prompt filled with the right option ("du ___  (sein)" → "du bist"), or else the right option.
     */
    static String spoken(Question q) {
        if (q.type == Question.ORDER) return q.explain;
        if (q.answer < 0 || q.answer >= q.options.size()) return "";
        String right = q.options.get(q.answer);
        if (q.type == Question.TRANSFORM || q.type == Question.LISTEN) return right;
        String p = q.prompt;
        if (!p.contains("___")) return right;
        // a sentence that starts with the gap: "___ Hund schläft." → "Der Hund schläft."
        if (p.startsWith("___") && p.matches("(?s).*[.!?](  \\(.*\\))?$") && !right.isEmpty())
            right = Character.toUpperCase(right.charAt(0)) + right.substring(1);
        int hint = p.indexOf("  (");
        if (hint >= 0) p = p.substring(0, hint);
        int arrow = p.lastIndexOf('→');
        if (arrow >= 0) p = p.substring(arrow + 1);
        int colon = p.lastIndexOf(':');
        if (colon >= 0 && colon < p.indexOf("___")) p = p.substring(colon + 1);
        return p.replace("___", right).trim();
    }

    /** Options with the answer at a random place. */
    private Question make(String prompt, String hint, String answer, List<String> wrong, String explain, String lesson) {
        List<String> opts = new ArrayList<>();
        Set<String> low = new HashSet<>();
        low.add(answer.toLowerCase(Locale.ROOT));
        for (String w : wrong) if (w != null && !w.isEmpty() && low.add(w.toLowerCase(Locale.ROOT)) && opts.size() < 3) opts.add(w);
        if (opts.isEmpty()) return null;
        int at = rnd.nextInt(opts.size() + 1);
        opts.add(at, answer);
        return new Question(prompt, hint, opts, at, explain, lesson);
    }

    private static boolean shortCell(String c) {
        return !c.isEmpty() && !c.equals("–") && c.length() <= 24 && !c.contains(".") && !c.contains("·") && !c.contains("?");
    }

    // ------------------------------------------------------------------ from the lesson's table

    List<Question> tableQuestions(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        if (l.table.size() < 4) return out;
        String[] head = l.table.get(0);
        if (!TABLE_KINDS.contains(head[0])) return out;
        // a sentence laid out in columns (subject | verb | object | place): "I ___ (place)" has no one answer
        if (Arrays.asList(head).contains("verb") && head[0].equals("subject")) return out;
        for (int c = 1; c < head.length; c++) {
            List<String> column = new ArrayList<>();
            for (int r = 1; r < l.table.size(); r++) {
                String[] row = l.table.get(r);
                if (c < row.length && shortCell(row[c]) && !row[c].contains("(") && !column.contains(row[c])) column.add(row[c]);
            }
            if (column.size() < 3 || head[c].isEmpty()) continue;
            for (int r = 1; r < l.table.size(); r++) {
                String[] row = l.table.get(r);
                if (c >= row.length || !column.contains(row[c]) || row[0].isEmpty() || row[0].length() > 28 || row[0].contains(".")) continue;
                // the same form in another row of this column would make two answers right: also as a part of
                // a cell with "/" (sie and sie / Sie in a pronoun table)
                boolean same = false;
                for (int k = 1; k < l.table.size() && !same; k++)
                    if (k != r && c < l.table.get(k).length) same = overlap(row[c], l.table.get(k)[c]);
                if (same || l.practice.skip.contains(PracticeData.cell(row[0], head[c]))) continue;
                // forms of the same word when there are some: "bleiben → bliebe / bräuchte / fände" is solved by its first letter
                List<String> wrong = WrongForms.of(l.lang, head[c], row[0], row[c], row, head);
                if (wrong.isEmpty()) wrong = new ArrayList<>(column);
                wrong.remove(row[c]);
                if (givenAway(row[0], row[c], wrong)) continue;
                Collections.shuffle(wrong, rnd);
                // "ich ___ (Akkusativ)" and "I ___ (negative)" with "I'm not" would read "ich mich", "I I'm not"
                String prompt = person(row[0]) && !PRONOUN_HEADS.contains(head[c]) && !hasSubject(row[c]) ? row[0] + " ___  (" + head[c] + ")" : head[c] + ": " + row[0] + " → ___";
                Question q = make(prompt, head[0].isEmpty() ? "" : head[0] + " · " + head[c], row[c], wrong, row[0] + " · " + head[c] + " = " + row[c], l.id);
                if (q != null) out.add(q);
            }
        }
        return out;
    }

    /** Whether a word of the question stands in the right cell alone, so that it can be told without knowing it (I → I'm working). */
    private static boolean givenAway(String asked, String right, List<String> wrong) {
        for (String t : asked.split("[^\\p{L}]+")) {
            if (t.isEmpty() || !hasWord(right, t)) continue;
            boolean elsewhere = false;
            for (String x : wrong) elsewhere |= hasWord(x, t);
            if (!elsewhere) return true;
        }
        return false;
    }

    /** {@code t} as a word of {@code s}, or (three letters or more) at the start of one: some in someone. */
    private static boolean hasWord(String s, String t) {
        for (String x : s.split("[^\\p{L}]+")) if (x.equalsIgnoreCase(t) || t.length() >= 3 && x.toLowerCase(Locale.ROOT).startsWith(t.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /**
     * Whether two table cells share a form: the same cell, or a "/"-separated part of one is a part of the other
     * (the *marks* of a key form left out).
     */
    /** True when the data gives the noun no plural form at all. */
    private static boolean noPlural(Nouns.Info n) {
        for (String p : n.plurals) if (!p.isEmpty()) return false;
        return true;
    }

    static boolean overlap(String a, String b) {
        a = a.replace("*", "").trim();
        b = b.replace("*", "").trim();
        Set<String> parts = new HashSet<>();
        for (String x : a.split("/")) if (!x.trim().isEmpty()) parts.add(x.trim());
        for (String x : b.split("/")) if (parts.contains(x.trim())) return true;
        return a.equals(b);
    }

    /** Tables whose rows ask something clear (persons, cases, base forms); not word-order or overview tables. */
    private static final Set<String> TABLE_KINDS = new HashSet<>(Arrays.asList("Person", "", "Kasus", "Nominativ", "Infinitiv",
            "base", "adjective", "Positiv", "singular", "subject", "Verb", "Konnektor", "Verbalstil", "phrasal verb"));

    /** Columns with a word for the person of the row, not a verb form to go with it. */
    private static final Set<String> PRONOUN_HEADS = new HashSet<>(Arrays.asList("Akkusativ", "Dativ", "Nominativ", "m / n", "f / Plural",
            "object", "possessive", "pronoun", "reflexive pronoun"));

    /** A form with its subject in it: I'm not, she's working. */
    private static boolean hasSubject(String form) {
        return form.matches("(?i)(I|you|he|she|it|we|they)\\b.*");
    }

    private static final Set<String> PERSONS = new HashSet<>(Arrays.asList("ich", "du", "er / sie / es", "er/sie/es", "wir", "ihr",
            "sie / Sie", "sie/Sie", "I", "you", "he / she / it", "we", "they", "I / you / we / they", "er / es", "sie", "es"));

    private static boolean person(String s) {
        return PERSONS.contains(s.trim());
    }

    // ------------------------------------------------------------------ gaps in the lesson's examples

    /** A word of an example that is a form in a person/case table; the other forms of its column are the choices. */
    private List<Question> clozeQuestions(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        if (l.table.size() < 4) return out;
        boolean paradigm = true;
        for (int r = 1; r < l.table.size(); r++) {
            String first = l.table.get(r)[0];
            if (!person(first) && !CASES.contains(first)) paradigm = false;
        }
        if (!paradigm) return out;
        for (String[] ex : l.examples) {
            String[] words = ex[0].split(" ");
            for (int i = 0; i < words.length; i++) {
                String w = words[i].replaceAll("[.,!?;:]", "");
                if (w.isEmpty()) continue;
                List<String> column = columnOf(l, w);
                if (column == null) continue;
                List<String> wrong = new ArrayList<>(column);
                wrong.removeIf(x -> x.equalsIgnoreCase(w));
                Collections.shuffle(wrong, rnd);
                String[] gap = words.clone();
                gap[i] = words[i].replace(w, "___");
                String shown = String.join(" ", gap), hint = l.practice.hints.get(shown);
                if (l.practice.skip.contains(shown)) continue;             // another word of the sentence may be asked
                for (String also : l.practice.also(shown)) wrong.removeIf(x -> x.equalsIgnoreCase(also));
                boolean cap = Character.isUpperCase(w.charAt(0)) && i == 0;
                List<String> wr = new ArrayList<>();
                for (String x : wrong) wr.add(cap ? Character.toUpperCase(x.charAt(0)) + x.substring(1) : x);
                Question q = make(shown + (hint == null || hint.isEmpty() ? "" : "  (" + hint + ")"), ex[1], w, wr, ex[0], l.id);
                if (q != null) out.add(q);
                break;                                     // one gap per sentence
            }
        }
        return out;
    }

    private static final Set<String> CASES = new HashSet<>(Arrays.asList("Nominativ", "Akkusativ", "Dativ", "Genitiv"));

    /** The single-word forms of the table column that contains this word (case ignored), or null. */
    private static List<String> columnOf(Grammar.Lesson l, String w) {
        for (int c = 1; c < l.table.get(0).length; c++) {
            List<String> forms = new ArrayList<>();
            boolean has = false;
            for (int r = 1; r < l.table.size(); r++) {
                if (c >= l.table.get(r).length) continue;
                for (String part : l.table.get(r)[c].split("/")) {
                    String f = part.trim();
                    if (f.isEmpty() || f.contains(" ") || f.equals("–")) continue;
                    if (f.equalsIgnoreCase(w)) has = true;
                    if (!forms.contains(f)) forms.add(f);
                }
            }
            if (has && forms.size() >= 3) return forms;
        }
        return null;
    }

    // ------------------------------------------------------------------ from the word data and the conjugation engines

    private List<Question> engineQuestions(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        switch (l.id) {
            case "de-gender-articles":
            case "de-nominative-accusative":
                for (int i = 0; i < 8; i++) addIf(out, articleQuestion(l.id));
                break;
            case "de-plural":
                for (int i = 0; i < 8; i++) addIf(out, pluralQuestion(l.id));
                break;
            case "de-present-regular":
            case "de-present-stem-change":
            case "de-modal-verbs":
            case "de-praeteritum":
            case "de-praeteritum-basic":
                for (int i = 0; i < 8; i++) addIf(out, germanFormQuestion(l.id));
                break;
            case "de-perfekt":
                for (int i = 0; i < 4; i++) addIf(out, auxQuestion(l.id));
                for (int i = 0; i < 4; i++) addIf(out, participleQuestion(l.id));
                break;
            case "de-separable-verbs":
                for (int i = 0; i < 6; i++) addIf(out, separableQuestion(l.id));
                break;
            case "en-past-simple":
            case "en-irregular-verbs":
            case "en-present-perfect":
                for (int i = 0; i < 8; i++)
                    addIf(out, englishPastQuestion(l.id, l.id.equals("en-present-perfect") || l.id.equals("en-irregular-verbs") && i % 2 == 1));
                break;
            case "en-present-simple":
                for (int i = 0; i < 6; i++) addIf(out, englishThirdQuestion(l.id));
                break;
            default:
                break;
        }
        return out;
    }

    private static void addIf(List<Question> out, Question q) {
        if (q != null) out.add(q);
    }

    private <T> T any(List<T> l) {
        return l.isEmpty() ? null : l.get(rnd.nextInt(l.size()));
    }

    private List<String> nounPool;

    private List<String> nouns() {
        if (nounPool != null) return nounPool;
        nounPool = new ArrayList<>();
        if (deLevels == null || nouns == null) return nounPool;
        // everyday nouns, the ones Learn teaches: no rude or odd ones, and none whose plural nobody uses (Lüfte, Tode)
        for (String level : new String[]{"A1", "A2"}) {
            for (String w : deLevels.words(level)) {
                String cap = Character.toUpperCase(w.charAt(0)) + w.substring(1);
                if (!CourseWords.taught(Lang.DE, level, cap, deWords == null ? 0 : deWords.rank(w)) || !PluralDrill.asked(cap)) continue;
                Nouns.Info n = nouns.exact(cap);           // only nouns in the data: a guessed compound may be wrong
                boolean noun = deWords == null || deWords.known(w) && Character.isUpperCase(deWords.canonical(w).charAt(0));
                if (noun && n != null && n.noun.equals(cap) && n.genders.size() == 1 && cap.length() >= 3) nounPool.add(cap);
            }
        }
        return nounPool;
    }

    private Question articleQuestion(String lesson) {
        String w = any(nouns());
        if (w == null) return null;
        Nouns.Info n = nouns.exact(w);
        String a = Nouns.article(n.genders.get(0));
        Question q = article("___ " + w, "der, die or das?", a, a + " " + w, lesson);
        if (q != null) q.rule = "Article: " + a + " " + w;
        return q;
    }

    private Question pluralQuestion(String lesson) {
        String w = any(nouns());
        if (w == null) return null;
        Nouns.Info n = nouns.exact(w);
        String pl = n.plurals.isEmpty() ? "" : n.plurals.get(0);
        if (pl.isEmpty() || pl.equals(w) || !n.also.isEmpty()) return null;     // die Bank: Banken and Bänke
        if (PluralDrill.ALSO.containsKey(w)) return null;                           // Kontos is right besides Konten
        Set<String> wrong = new LinkedHashSet<>(wrongPlurals(w));
        wrong.remove(pl);
        List<String> wl = new ArrayList<>(wrong);
        Collections.shuffle(wl, rnd);
        String art = Nouns.article(n.genders.get(0));
        Question q = make(art + " " + w + " → die ___", "Plural", pl, wl, "die " + pl, lesson);
        if (q != null) {
            PluralDrill.Item item = new PluralDrill.Item(w, art, pl);
            q.why = new java.util.EnumMap<>(Lang.class);
            for (Lang x : Lang.values()) q.why.put(x, PluralDrill.rule(item, x));
        }
        return q;
    }

    /** Plurals a learner could make of {@code w}; none that German spelling rules out (Zitronee, Bosss, Firmäer, Aügenblicke). */
    static List<String> wrongPlurals(String w) {
        Set<String> out = new LinkedHashSet<>();
        String u = umlaut(w);
        // the umlaut stands in the last syllable of the stem only (Fußballspiel: no Fußbällspiel)
        if (!w.toLowerCase(Locale.ROOT).matches(".*(au|[aou])[^aeiouäöüy]*(e[lrn]?)?")) u = w;
        if (w.matches(".*[aiouy]")) {                      // Sofa, Firma
            out.add(w + "s");
            out.add(w + "n");
            out.add(w.substring(0, w.length() - 1) + "en");
            return new ArrayList<>(out);
        }
        boolean e = w.endsWith("e");
        out.add(e ? w + "n" : w.matches(".*e[lr]") ? w + "n" : w + "en");
        if (!e) {
            out.add(w + "e");
            out.add(w + "er");
            out.add(u + "e");
            out.add(u + "er");
        } else if (!w.endsWith("ee")) out.add(w + "r");
        if (!w.matches(".*(s|ß|z|x|sch)")) out.add(w + "s");
        if (!w.endsWith("ee")) out.add(u);                 // zwei Kaffee is said too
        return new ArrayList<>(out);
    }

    /** The noun with an umlaut (Haus → Häus), or itself: none on an ending (Computer) or next to another vowel (Toaster). */
    private static String umlaut(String w) {
        String u = WrongForms.umlaut(w);
        for (int i = 0; i < w.length() && i < u.length(); i++) if (w.charAt(i) != u.charAt(i)) {
            boolean au = u.startsWith("äu", i);
            if (!au && i > 0 && "aeiou".indexOf(w.charAt(i - 1)) >= 0) return w;
            break;
        }
        return u;
    }

    private List<String> verbsFor(String lesson) {
        List<String> all = GermanVerbs.practiceVerbs(), out = new ArrayList<>();
        boolean high = lesson.equals("de-praeteritum");
        for (String v : all) {
            if (v.contains(" ") || GermanVerbs.analyze(v) == null || IMPERSONAL.contains(v)) continue;
            // everyday verbs only: ich ___ (genesen) teaches nothing at A1
            String at = deLevels == null ? "A1" : deLevels.get(v);
            if (at == null || at.compareTo(high ? "B1" : "A2") > 0) continue;
            GermanVerbs.Parts p = GermanVerbs.analyze(v);
            if (!p.sep.isEmpty() || !p.insep.isEmpty()) continue;
            boolean modal = GermanVerbs.isModal(v);
            switch (lesson) {
                case "de-modal-verbs": if (modal) out.add(v); break;
                case "de-present-regular": if (!GermanVerbs.isIrregular(v) && !modal) out.add(v); break;
                case "de-present-stem-change": {
                    Conjugation c = GermanVerbs.conjugate(v);
                    String du = c.tense("Present").forms[1];
                    String stem = v.substring(0, v.length() - 2);
                    if (!modal && GermanVerbs.isIrregular(v) && !du.startsWith(stem) && !v.equals("sein")) out.add(v);
                    break;
                }
                case "de-praeteritum-basic": if (modal || v.equals("sein") || v.equals("haben")) out.add(v); break;
                default: out.add(v);
            }
        }
        return out;
    }

    /** Verbs without ich, du or wir: es regnet, es gelingt mir; and ones whose Perfekt or person is asked nowhere (müssen: hat gemusst). */
    private static final Set<String> IMPERSONAL = new HashSet<>(Arrays.asList("regnen", "schneien", "gelingen", "misslingen", "geschehen",
            "passieren", "klappen", "stattfinden", "gehören", "dauern", "kosten", "stimmen", "funktionieren", "hageln", "donnern", "blitzen",
            "gelten", "scheinen", "schmecken", "ficken", "scheißen", "pissen", "kotzen", "bestehen", "wachsen", "brennen", "blühen",
            "klingeln", "bedeuten", "enthalten", "entstehen", "reichen", "wehtun", "wirken", "platzen", "explodieren",
            "regen", "sterben", "gleichen"));

    private Question germanFormQuestion(String lesson) {
        String v = any(verbsFor(lesson));
        if (v == null) return null;
        Conjugation c = GermanVerbs.conjugate(v);
        if (c == null) return null;
        boolean past = lesson.startsWith("de-praeteritum");
        Conjugation.Tense t = c.tense(past ? "Simple past" : "Present");
        int p = rnd.nextInt(6);
        String ans = t.forms[p];
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < 6; i++) if (!t.forms[i].equals(ans)) wrong.add(t.forms[i]);
        if (past) wrong.add(c.tense("Present").forms[p]);
        Collections.shuffle(wrong, rnd);
        String who = GermanVerbs.PERSONS[p].replace("er/sie/es", "er").replace("sie/Sie", "sie (they)");
        return make(who + " ___  (" + v + ")", past ? "Präteritum" : "Präsens", ans, wrong, who + " " + ans, lesson);
    }

    /**
     * Verbs whose Perfekt has haben or sein by their sense (ich habe / bin gezogen: pulled / moved house) or by the
     * region (gelegen, gestanden): "ich ___ gezogen" has two right answers. fahren, fliegen and laufen are asked:
     * without an object it is sein.
     */
    private static final Set<String> TWO_AUX = new HashSet<>(Arrays.asList("liegen", "stehen", "sitzen", "schwimmen", "hängen",
            "knien", "ziehen", "brechen", "treten", "stoßen", "reißen", "reiten", "biegen", "frieren", "treiben", "schießen",
            "verderben", "folgen", "stürzen", "starten", "schmelzen", "heilen", "rollen", "trocknen", "irren", "erschrecken",
            "scheiden", "weichen", "tanzen", "klettern", "rudern", "segeln", "joggen", "surfen", "bummeln", "kippen", "spritzen",
            "dringen", "schlagen", "streichen", "tauchen", "landen"));

    Question auxQuestion(String lesson) {
        String v = any(verbsFor("all"));
        // verbs both helping verbs are used with (ich habe gelegen; in the south: ich bin gelegen) are not asked
        if (v == null || TWO_AUX.contains(v)) return null;
        Conjugation c = GermanVerbs.conjugate(v);
        String perf = c.tense("Perfect").forms[0];          // "habe gemacht"
        String aux = perf.split(" ")[0];
        String pp = perf.substring(perf.lastIndexOf(' ') + 1);
        String other = aux.equals("habe") ? "bin" : "habe";
        return make("ich ___ " + pp + "  (" + v + ")", "Perfekt: haben or sein?", aux, Collections.singletonList(other), "ich " + aux + " " + pp, lesson);
    }

    private Question participleQuestion(String lesson) {
        String v = any(verbsFor("all"));
        if (v == null) return null;
        Conjugation c = GermanVerbs.conjugate(v);
        String perf = c.tense("Perfect").forms[0];
        String pp = perf.substring(perf.lastIndexOf(' ') + 1);
        String stem = v.endsWith("en") ? v.substring(0, v.length() - 2) : v.substring(0, v.length() - 1);
        // spelled as German does: gebittet, not gebittt; geöffnt has an e too
        String t = stem.matches(".*([td]|[^aeiouäöürlh][mn])") ? "et" : "t";
        Set<String> wrong = new LinkedHashSet<>(Arrays.asList("ge" + stem + t, "ge" + stem + "en", c.tense("Simple past").forms[0], stem + t));
        wrong.remove(pp);
        List<String> wl = new ArrayList<>(wrong);
        Collections.shuffle(wl, rnd);
        return make(v + " → Partizip II: ___", "Perfekt", pp, wl, perf.replace("habe", "ich habe").replace("bin ", "ich bin "), lesson);
    }

    /** Separable verbs that make no whole sentence without an object (Ich lade heute … ein). */
    private static final Set<String> NEEDS_OBJECT = new HashSet<>(Arrays.asList("einladen", "aufmachen", "zumachen", "mitnehmen", "anrufen",
            "mitbringen", "anziehen", "ausziehen", "anmachen", "ausmachen", "abholen", "ausfüllen", "vorstellen", "anbieten", "vorschlagen", "unterschreiben",
            "abgeben", "zurückgeben", "ausgeben", "abschließen", "vorbereiten", "aufschreiben", "wegwerfen", "anschauen", "ansehen", "kennenlernen", "vorlesen",
            "anprobieren", "herunterladen", "weitergeben", "einschalten", "ausschalten"));

    private Question separableQuestion(String lesson) {
        List<String> seps = new ArrayList<>();
        for (Grammar.Lesson l : grammar.of(Lang.DE)) if (l.id.equals("de-separable-verbs")) seps.addAll(l.words);
        seps.removeIf(NEEDS_OBJECT::contains);
        String v = any(seps);
        if (v == null) return null;
        GermanVerbs.Parts p = GermanVerbs.analyze(v);
        Conjugation c = GermanVerbs.conjugate(v);
        if (p == null || p.sep.isEmpty() || c == null) return null;
        String form = c.tense("Present").forms[0];           // "sehe fern"
        String finite = form.split(" ")[0];
        String right = "Ich " + finite + " heute " + p.sep + ".";
        List<String> wrong = Arrays.asList("Ich " + p.sep + finite + " heute.", "Ich heute " + finite + " " + p.sep + ".", "Ich " + v + " heute.");
        return make("ich + " + v + " + heute", "Which is correct?", right, new ArrayList<>(wrong), right, lesson);
    }

    private Question englishPastQuestion(String lesson, boolean participle) {
        String v = any(EN_IRREGULAR);
        if (participle && (v.equals("get") || v.equals("be"))) return null;     // got or gotten
        Conjugation c = EnglishVerbs.conjugate(v);
        if (c == null) return null;
        String past = c.tense("Simple past").forms[0];
        String pp = c.tense("Perfect").forms[0].substring(5);  // "have gone"
        if (v.equals("be")) return null;
        String ans = participle ? pp : past;
        Set<String> wrong = new LinkedHashSet<>(Arrays.asList(regular(v), participle ? past : pp, v, c.tense("Present").forms[2]));
        wrong.remove(ans);
        List<String> wl = new ArrayList<>(wrong);
        Collections.shuffle(wl, rnd);
        String prompt = participle ? "I have ___  (" + v + ")" : "Yesterday I ___  (" + v + ")";
        return make(prompt, participle ? "past participle" : "past simple", ans, wl, (participle ? "have " : "") + ans, lesson);
    }

    /** Irregular verbs that also have an accepted regular past (dreamed, learned, waked …). */
    private static final Set<String> HAS_REGULAR = new HashSet<>(Arrays.asList("wake", "dream", "learn", "burn", "spell", "smell",
            "spill", "spoil", "dwell", "leap", "lean", "kneel", "hang", "prove", "shine", "speed", "light", "knit", "wet", "quit",
            "fit", "bet", "broadcast", "dive", "sneak", "strive", "weave", "thrive", "mow", "sew", "swell", "show", "saw", "shear",
            "plead", "bid", "forecast", "spit", "string", "stink"));

    /** The irregular verbs of everyday English, each with one past only (not dream, learn: dreamed and dreamt). */
    static final List<String> EN_IRREGULAR = Arrays.asList(("go see buy eat drink write read take give make come find lose meet pay say tell "
            + "think know get have do break bring begin build catch choose cut draw drive fall feel fly forget hear hold keep leave lend put "
            + "ride run sell send sing sit sleep speak spend stand steal swim teach throw understand wear win").split(" "));

    static String regular(String v) {
        if (v.endsWith("e")) return v + "d";
        // swimmed, getted, forgetted: the last consonant is doubled as in stopped
        if (v.matches("[^aeiou]*[aeiou][bdgmnpt]") || v.matches("begin|forget")) return v + v.charAt(v.length() - 1) + "ed";
        if (v.endsWith("y") && v.length() > 2 && "aeiou".indexOf(v.charAt(v.length() - 2)) < 0) return v.substring(0, v.length() - 1) + "ied";
        return v + "ed";
    }

    /** Everyday verbs with what makes a sentence of them (She ___ TV every day). */
    static final String[][] EN_DAILY = {{"watch", "TV"}, {"play", "football"}, {"work", "in an office"}, {"study", "English"},
            {"wash", "the dishes"}, {"cook", "dinner"}, {"fix", "bikes"}, {"miss", "the bus"}, {"carry", "a big bag"}, {"finish", "work at five"},
            {"listen", "to music"}, {"travel", "by train"}, {"help", "at home"}, {"teach", "children"}, {"go", "to the gym"}, {"do", "the housework"},
            {"have", "breakfast at seven"}, {"brush", "the dog"}, {"relax", "after work"}, {"try", "a new recipe"}, {"read", "the news"}};

    private Question englishThirdQuestion(String lesson) {
        String[] daily = EN_DAILY[rnd.nextInt(EN_DAILY.length)];
        String v = daily[0];
        Conjugation c = EnglishVerbs.conjugate(v);
        String s = c.tense("Present").forms[2];
        Set<String> wrong = new LinkedHashSet<>(Arrays.asList(v, "is " + v, "do " + v, c.tense("Present continuous").forms[2].substring(3)));
        wrong.remove(s);
        List<String> wl = new ArrayList<>(wrong);
        Collections.shuffle(wl, rnd);
        String who = any(Arrays.asList("She", "He", "My brother", "My friend"));
        return make(who + " ___ " + daily[1] + " every day.  (" + v + ")", "present simple", s, wl, who + " " + s + " " + daily[1] + " every day.", lesson);
    }

    // ================================================================== type the form, article, transform, listen

    /** A question with options der / die / das (always in this order). */
    private static Question article(String prompt, String hint, String right, String explain, String lesson) {
        List<String> opts = Arrays.asList("der", "die", "das");
        int at = opts.indexOf(right);
        return at < 0 ? null : new Question(Question.ARTICLE, prompt, hint, opts, at, explain, lesson);
    }

    private static final Set<String> DE_ARTICLES = new HashSet<>(Arrays.asList("der", "die", "das", "den", "dem", "des",
            "ein", "eine", "einen", "einem", "einer", "eines", "kein", "keine", "keinen", "keinem", "keiner", "keines"));
    private static final Set<String> AUX = new HashSet<>(Arrays.asList("haben", "sein", "werden", "be", "have", "do", "will"));
    private static final Set<String> EN_AUX_FORMS = new HashSet<>(Arrays.asList("am", "is", "are", "was", "were", "be", "been",
            "being", "have", "has", "had", "'s", "'re", "'m", "'ve", "'d", "i'm", "you're", "he's", "she's", "it's", "we're",
            "they're", "i've", "you've", "we've", "they've"));

    /** The words of a sentence part without punctuation at their ends. */
    private static String bare(String w) {
        return w.replaceAll("^[^\\p{L}']+", "").replaceAll("[^\\p{L}']+$", "");
    }

    /**
     * "Type the form": each example with a marked part becomes the sentence with that part blanked ("Ich ___
     * gestern lange gearbeitet.  (haben)"). The hint in brackets: the infinitive / base form when the part is
     * a verb form, the noun when it is article + noun; else none (the Persian translation is the hint).
     */
    List<Question> typeQuestions(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        for (int i = 0; i < l.examples.size() && i < l.marked.size(); i++) {
            String[] ex = l.examples.get(i);
            String plain = ex[0];
            List<int[]> spans = new ArrayList<>(), verbs = new ArrayList<>();
            List<String> hints = new ArrayList<>(), verbHints = new ArrayList<>();
            boolean verb = false;
            for (int[] m : Grammar.marks(l.marked.get(i))) {
                String part = plain.substring(m[0], m[1]);
                String gap = PracticeData.gap(plain, m), own = l.practice.hints.get(gap);
                if (!typeable(part, plain) || l.practice.skip.contains(gap)) continue;
                String h = own != null ? own : typeHint(l.lang, plain, m);
                if (h.isEmpty() && l.lang == Lang.DE && own == null) {
                    h = person(plain, m);
                    // article + noun has the noun as its hint, mein + noun whose it is and the noun (ich, Schlüssel)
                    int sp = part.lastIndexOf(' ');
                    if (h != null && sp > 0 && !h.isEmpty()) {
                        String noun = bare(part.substring(sp + 1));
                        Nouns.Info n = nouns == null || noun.isEmpty() || !Character.isUpperCase(noun.charAt(0)) ? null : nouns.exact(noun);
                        if (n == null && noun.endsWith("s") && nouns != null) n = nouns.exact(noun.substring(0, noun.length() - 1));
                        h = part.matches("(?i)(mein|dein|sein|ihr|unser|eue?r).*") && n != null ? h + ", " + n.noun : "";
                    }
                    if (h == null) continue;                  // sie or Sie, er or es: the translation does not tell which
                }
                spans.add(m);
                hints.add(h);
                boolean ownHint = own != null && !own.isEmpty();
                if (ownHint || !h.isEmpty() && !Character.isUpperCase(h.charAt(0)) && !DE_WHO.contains(h.split(",")[0])) {
                    verbs.add(m);
                    verbHints.add(h);
                    verb |= !ownHint;
                }
            }
            if (spans.isEmpty()) continue;
            // a verb form with its infinitive is the best gap (or one with a hint of its own in the lesson's data)
            if (verb) {
                spans = verbs;
                hints = verbHints;
            }
            int k = rnd.nextInt(spans.size());
            int[] m = spans.get(k);
            String part = plain.substring(m[0], m[1]), h = hints.get(k);
            String gap = PracticeData.gap(plain, m);
            List<String> right = variants(part, l.lang);
            for (String also : l.practice.also(gap)) for (String v : variants(also, l.lang)) if (!right.contains(v)) right.add(v);
            Question q = new Question(Question.TYPE, gap + (h.isEmpty() ? "" : "  (" + h + ")"), ex[1], right, 0, plain, l.id, "", h);
            q.rule = typeRule(l, plain, m, h);
            out.add(q);
        }
        return out;
    }

    /**
     * Why the form typed in the gap {@code m} is the right one, for {@link GrammarWhy#reason}; "" when there is nothing to
     * say or it is not sure (no reason is better than a wrong one).
     */
    private String typeRule(Grammar.Lesson l, String plain, int[] m, String hint) {
        String part = plain.substring(m[0], m[1]), before = plain.substring(0, m[0]).trim(), prev = before.substring(before.lastIndexOf(' ') + 1);
        String[] w = part.split(" ");
        if (l.lang == Lang.DE && w.length == 2 && nouns != null && w[0].matches("(?i)der|die|das|den|dem|des|(ein|kein|mein|dein|sein|ihr|unser|eue?r)(e[mnrs]?)?")) {
            String noun = bare(w[1]);
            Nouns.Info n = noun.isEmpty() || !Character.isUpperCase(noun.charAt(0)) ? null : nouns.exact(noun);
            if (n == null || n.genders.size() != 1 || n.pluralOnly) return "";
            String art = w[0].toLowerCase(Locale.GERMAN);
            boolean n_en = art.matches("den|.*en") && n.genders.get(0).equals("m");
            // den Kunden, einen Löwen: one customer (Akkusativ) or, after a dative preposition, several
            if (n_en && n.plurals.contains(noun) && !art.equals("einen") && !DE_DAT_PREP.contains(prev.toLowerCase(Locale.ROOT))) return "";
            boolean plural = !noun.equals(n.noun) && !art.matches("dem|des|.*e[ms]|einen") && !(n_en && !n.plurals.contains(noun));
            return settled(art.matches("d..") ? articleReason(art, noun, n, plural, prev) : formReason(w[0], noun, n, plural, prev), before, prev);
        }
        String verb = "";                                 // "do, look": look; "stören, Infinitiv Perfekt": stören
        for (String h : hint.split(", ")) if (h.matches("\\p{Ll}+")) verb = h;
        if (verb.isEmpty()) return "";
        if (l.id.startsWith("en-plural")) return part.equals(verb) || part.contains(" ") ? "" : "Form: " + part + " = " + verb + ", plural";
        for (int i = w.length - 1; i >= 0; i--) {
            String x = bare(w[i]).toLowerCase(Locale.ROOT);
            if (x.isEmpty() || x.equals(verb)) continue;
            String label = l.lang == Lang.DE ? germanForm(l.id, verb, x, hint, plain, m, w.length) : englishForm(verb, x, before + (i == 0 ? "" : " " + String.join(" ", Arrays.copyOf(w, i))));
            if (label != null) return "Form: " + x + " = " + verb + ", " + label;
        }
        return "";
    }

    /** {@code reason} with "Dativ or Genitiv" decided by the word before: das Auto der Mutter (Genitiv), Ich schenke der Mutter … (Dativ). */
    private String settled(String reason, String before, String prev) {
        if (!reason.contains("(Dativ or Genitiv)")) return reason;
        String p = bare(prev);
        boolean noun = !p.isEmpty() && Character.isUpperCase(p.charAt(0)) && nouns.exact(p) != null && !before.equals(prev);
        return reason.replace("(Dativ or Genitiv)", noun ? "(Genitiv)" : "(Dativ)");
    }

    /**
     * "Partizip II", "Präsens, du", "Konjunktiv II", "Imperativ, Sie" …: which form of the German verb {@code inf} the word
     * is in the sentence; null when it is none, more than one, or not sure.
     */
    private static String germanForm(String lesson, String inf, String word, String hint, String plain, int[] m, int typed) {
        Conjugation c = inf.equals("möchten") ? null : GermanVerbs.conjugate(inf);
        if (c == null) return null;
        GermanVerbs.Parts p = GermanVerbs.analyze(inf);
        String perf = c.tense("Perfect").forms[0], after = plain.substring(m[1]).trim().replaceFirst("[^\\p{L}].*", "");
        if (perf.substring(perf.lastIndexOf(' ') + 1).equals(word)) return finiteAs(c, p, word) ? null : "Partizip II";
        String all = " " + plain.toLowerCase(Locale.GERMAN).replaceAll("[^\\p{L}]+", " ") + " ";
        if (m[0] == 0 && typed == 1 && (after.equals("Sie") || lesson.contains("imperative"))) return after.equals("Sie") && !plain.trim().endsWith("?") && lesson.contains("imperative") ? "Imperativ, Sie" : null;
        // reported or unreal: "er habe" is no Präsens, "du solltest" no Präteritum
        boolean unreal = hint.contains("Konjunktiv") || lesson.contains("konjunktiv") || lesson.contains("conditional") || lesson.contains("irreal")
                || lesson.contains("als-ob") || lesson.contains("reported") || lesson.contains("wish");
        List<String> found = new ArrayList<>();
        for (String t : new String[]{"Present", "Simple past"}) {
            List<String> who = new ArrayList<>();
            for (int i = 0; i < 6; i++) if (same(c.tense(t).forms[i], p, word)) who.add(GermanVerbs.PERSONS[i]);
            if (who.isEmpty()) continue;
            // a form of one person: only when that person is there ("er möchte" is not the ich form)
            if (who.size() == 1 && who.get(0).matches("ich|du|ihr") && !all.contains(" " + who.get(0) + " ")) return null;
            found.add((t.equals("Present") ? "Präsens" : "Präteritum") + (who.size() == 1 ? ", " + who.get(0) : ""));
        }
        if (unreal) return hint.contains("Konjunktiv II") && !hint.contains("Konjunktiv III") ? "Konjunktiv II" : hint.contains("Konjunktiv I") ? "Konjunktiv I" : null;
        return found.size() == 1 ? found.get(0) : null;
    }

    private static boolean same(String form, GermanVerbs.Parts p, String word) {
        return p != null && !p.sep.isEmpty() ? form.split(" ")[0].equals(word) : form.equals(word);
    }

    /** Whether a participle is a present or past form as well (ihr besucht, er bekommt / bekommen). */
    private static boolean finiteAs(Conjugation c, GermanVerbs.Parts p, String word) {
        for (String t : new String[]{"Present", "Simple past"}) for (String f : c.tense(t).forms) if (same(f, p, word)) return true;
        return false;
    }

    /** What may stand between have / be and the participle: has already left, have you ever met. */
    private static final Set<String> EN_BETWEEN = new HashSet<>(Arrays.asList("not", "never", "ever", "already", "just", "always", "recently",
            "often", "also", "only", "probably", "still", "finally", "really", "been", "i", "you", "he", "she", "it", "we", "they", "yet", "being"));

    /** "past simple", "past participle" (have or be stand before it in {@code upTo}), "he / she / it": the form of an English verb; or null. */
    private static String englishForm(String base, String word, String upTo) {
        Conjugation c = EnglishVerbs.conjugate(base);
        if (c == null || base.equals("be")) return null;
        String past = c.tense("Simple past").forms[0], pp = c.tense("Perfect").forms[0].substring(5);
        if (word.equals(c.tense("Present").forms[2])) return "he / she / it";
        if (word.equals(past) && word.equals(pp)) {
            String clause = upTo.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("(?s).*[,.;:!?]", "").trim();
            String[] w = clause.split("[^\\p{L}']+");
            for (int i = w.length - 1; i >= 0 && i >= w.length - 3; i--) {
                if (w[i].matches("have|has|had|having|been|be|is|are|was|were|being|.+'(ve|s|re)|(has|have|had|is|are|was|were)n't")) return "past participle";
                if (!EN_BETWEEN.contains(w[i])) break;
            }
            return w.length > 0 && w[w.length - 1].matches("i|you|he|she|it|we|they|who") ? "past simple" : null;
        }
        return word.equals(past) ? "past simple" : word.equals(pp) ? "past participle" : null;
    }

    /** The accepted answers: the answer, and in English also with its short forms written out (don't → do not) or the other way round. */
    static List<String> variants(String answer, Lang lang) {
        List<String> out = new ArrayList<>();
        out.add(answer);
        if (lang != Lang.EN) return out;
        if (answer.indexOf('\'') < 0 && answer.indexOf('’') < 0) {
            for (String y : new String[]{
                    answer.replaceAll("(?i)\\b(do|does|did|is|are|was|were|has|have|had|would|could|should|must) not\\b", "$1n't")
                            .replaceAll("(?i)\\bcannot\\b", "can't").replaceAll("(?i)\\bwill not\\b", "won't"),
                    answer.replaceAll("(?i)\\b(would|could|should|must|might|may)( not)? have\\b(?= \\w)", "$1$2've").replace(" not've", "n't've"),
                    // not at the end of a sentence (Yes, I am.); have only before a participle (I've seen, not I've a dog)
                    answer.replaceAll("(?i)\\bI am(?= \\w)", "I'm").replaceAll("(?i)\\b(you|we|they) are(?= \\w)", "$1're")
                            .replaceAll("(?i)\\b(" + SHORT_IS + ") is(?= \\w)", "$1's").replaceAll("(?i)\\b(I|you|he|she|it|we|they) will(?= \\w)", "$1'll")
                            .replaceAll("(?i)\\b(I|you|he|she|it|we|they) would(?= \\w)", "$1'd")})
                if (!out.contains(y)) out.add(y);
            return out;
        }
        String x = answer.replace('’', '\'');
        // before its subject the long form is another one: isn't it → is it not, aren't I → am I not, can't you → can you not
        x = x.replaceAll("(?i)\\baren't I\\b", "am I not").replaceAll("(?i)\\bwon't" + SUBJECT, "will $1 not").replaceAll("(?i)\\bcan't" + SUBJECT, "can $1 not")
                .replaceAll("(?i)\\bshan't" + SUBJECT, "shall $1 not").replaceAll("(?i)\\b([a-z]+)n't" + SUBJECT, "$1 $2 not");
        String[][] whole = {{"can't", "cannot"}, {"won't", "will not"}, {"shan't", "shall not"}, {"I'm", "I am"}, {"let's", "let us"}};
        for (String[] w : whole) x = x.replaceAll("(?i)\\b" + w[0] + "\\b", w[1]);
        x = x.replaceAll("(?i)n't\\b", " not").replaceAll("(?i)'re\\b", " are").replaceAll("(?i)'ve\\b", " have")
                .replaceAll("(?i)'ll\\b", " will")
                .replaceAll("(?i)\\b(" + SHORT_IS + ")'s\\b(?= (been|got|had|become|gone to)\\b)", "$1 has")
                .replaceAll("(?i)\\b(I|you|he|she|it|we|they|who|that|there)'d\\b(?= (better|been|had)\\b)", "$1 had")
                .replaceAll("(?i)\\b(I|you|he|she|it|we|they|who|that|there)'d\\b(?= have\\b)", "$1 would")
                // married is no action here: he is married, not he has married
                .replaceAll("(?i)\\b(" + SHORT_IS + ")'s\\b(?= (married|tired|interested|bored|worried|divorced)\\b)", "$1 is");
        // what is still short may be two things (He's finished: is or has; I'd gone: had, I'd go: would): both count
        for (String is : new String[]{" is", " has"}) for (String would : new String[]{" would", " had"}) {
            String y = x.replaceAll("(?i)\\b(" + SHORT_IS + ")'s\\b", "$1" + is);
            y = y.replaceAll("(?i)\\b(I|you|he|she|it|we|they|who|that|there)'d\\b", "$1" + would);
            // "He has tall" for "He's tall" is no variant: has only before a participle
            if (is.equals(" has") && !y.equals(x) && x.matches("(?i).*\\b(" + SHORT_IS + ")'s\\b.*") && !participleAfter(x, "'s")) continue;
            // I'd never seen: had, I'd never go: would
            if (x.matches("(?i).*'d\\b.*") && would.equals(" had") != participleAfter(x, "'d")) continue;
            if (!y.equals(answer.replace('’', '\'')) && !out.contains(y)) out.add(y);
        }
        return out;
    }

    private static final String SUBJECT = " (I|you|he|she|it|we|they|there)\\b";
    private static final String SHORT_IS = "it|that|there|he|she|what|who|where|how|when|here";

    /** Whether a past participle that is not also the base form stands after the short form ("He's gone"; not "I'd come"). */
    private static boolean participleAfter(String s, String shortForm) {
        int at = s.toLowerCase(Locale.ROOT).indexOf(shortForm);
        String[] next = at < 0 ? new String[0] : s.substring(at + shortForm.length()).trim().split("[^A-Za-z]+");
        for (int i = 0; i < next.length && i < 2; i++) {                 // an adverb may stand between (I'd never seen)
            String n = next[i].toLowerCase(Locale.ROOT), base = n.length() < 2 ? null : EnglishVerbs.lemma(n);
            if (base != null && !base.equals(n) && EnglishVerbs.participle(base).equals(n)) return true;
        }
        return false;
    }

    /** A marked part that can be typed: up to three words, letters, not the whole sentence, no gap marks. */
    static boolean typeable(String part, String sentence) {
        String p = part.trim();
        if (!p.equals(part) || p.isEmpty() || p.length() > 30 || p.split(" ").length > 3) return false;
        if (!p.matches(".*\\p{L}.*") || p.contains("…") || p.contains("/") || p.contains("___") || sentence.contains("___")) return false;
        String rest = sentence.replace(part, "").replaceAll("[^\\p{L}]", "");
        return !rest.isEmpty();
    }

    /** The hint in brackets for a blanked part: an infinitive / base form, a noun, or "". */
    private String typeHint(Lang lang, String plain, int[] m) {
        String part = plain.substring(m[0], m[1]);
        String[] w = part.split(" ");
        if (lang == Lang.DE && w.length >= 2 && DE_ARTICLES.contains(w[0].toLowerCase(Locale.GERMAN))) {
            String noun = bare(w[w.length - 1]);
            return !noun.isEmpty() && Character.isUpperCase(noun.charAt(0)) ? noun : "";
        }
        String before = plain.substring(0, m[0]).trim();
        String prev = before.isEmpty() ? "" : bare(before.substring(before.lastIndexOf(' ') + 1)).toLowerCase(Locale.ROOT);
        String best = null;
        for (int i = 0; i < w.length; i++) {
            String word = bare(w[i]);
            if (word.isEmpty()) continue;
            boolean start = m[0] == 0 && i == 0;
            String last = i == 0 ? prev : bare(w[i - 1]).toLowerCase(Locale.ROOT);
            String inf = lang == Lang.DE ? germanVerb(word, start, w.length > 1 && part.matches(".*\\b(zu|hab\\w*|hat\\w*|hätte\\w*|sein|ist|war\\w*|w[ei]rd\\w*|w[uü]rde\\w*|worden|müssen|können|lassen|dürfen)\\b.*")
                    && !word.matches("(?i)(viel|sein|mein|dein|kein|ein|ihr)(e[mnrs]?)?")) : englishVerb(word, last, part);
            if (lang == Lang.EN && i > 0) {
                String x = word.toLowerCase(Locale.ROOT);
                // had read, would have come: a participle like the base form
                if (inf == null && last.matches("have|has|had") && EnglishVerbs.isIrregular(x) && EnglishVerbs.participle(x).equals(x)) inf = x;
                // used to live: live; does look: do and look (looks is as right without the do)
                boolean base = x.length() > 2 && !EN_NOT_BASE.contains(x);
                if (part.toLowerCase(Locale.ROOT).startsWith("used to ") && i == 2) best = null;
                if (part.toLowerCase(Locale.ROOT).startsWith("used to ") && i == 2) inf = x;
                if (w.length == 2 && base && last.matches("do|does|did") && inf == null) return "do, " + x;
                // have done, been doing: do is the verb here
                if (best != null && AUX.contains(best) && inf != null && x.matches("done|doing|had") && last.matches("have|has|had|been")) best = null;
            }
            if (inf == null) continue;
            if (best == null || AUX.contains(best) && !AUX.contains(inf)) best = inf;
        }
        if (best == null) return "";
        if (lang == Lang.DE && (w.length == 1 || w.length == 2 && w[1].matches("Sie|sie|er|es|ich|du|wir|ihr|man"))) {
            // Ich sehe abends fern: the verb is fernsehen, not sehen
            String clause = plain.substring(m[1]).split("[.,!?;:]", 2)[0].replaceAll(" (und|oder|aber|denn) .*", "").trim();
            String last = clause.substring(clause.lastIndexOf(' ') + 1);
            if (TextWords.PREFIXES.contains(last) && !best.startsWith("sich ") && deWords != null && deWords.known(last + best)) best = last + best;
        }
        if (foldAnswer(best, false).equals(foldAnswer(part, false))) return "";
        return best;
    }

    private static final Set<String> DE_WHO = new HashSet<>(Arrays.asList("ich", "du", "er", "er/es", "sie", "wir", "ihr"));

    /**
     * For a blanked pronoun or possessive, whose it is ("ihr" for euch and eure, "Sie" for Ihnen and Ihre): in the
     * translation both are "شما", او is er and sie. "" when nothing needs saying, null when the answer itself would
     * have to be given away (sie / Sie / er / es alone): then it is not asked.
     */
    private static String person(String plain, int[] m) {
        String part = plain.substring(m[0], m[1]);
        String word = bare(part.split(" ")[0]), low = word.toLowerCase(Locale.GERMAN);
        boolean start = m[0] == 0, capital = Character.isUpperCase(word.isEmpty() ? 'a' : word.charAt(0)) && !start;
        boolean alone = !part.contains(" ");
        if (low.matches("mich|mir|mein(e[mnrs]?)?")) return "ich";
        if (low.matches("dich|dir|dein(e[mnrs]?)?")) return "du";
        if (low.equals("ihn")) return "er";
        if (low.equals("ihm")) return "er/es";
        if (low.matches("sein(e[mnrs]?)") || low.equals("sein") && !alone) return "er/es";
        if (low.matches("uns|unser(e[mnrs]?)?")) return "wir";
        if (low.matches("euch|euer|eure[mnrs]?")) return "ihr";
        if (low.equals("ihnen")) return capital ? "Sie" : start ? null : "sie";
        if (low.matches("ihre[mnrs]?")) return capital ? "Sie" : start ? null : "sie";
        if (alone && low.matches("sie|er|es")) return null;
        if (low.equals("ihr")) {
            if (capital) return "Sie";
            String next = plain.substring(m[1]).trim();
            boolean noun = !alone && Character.isUpperCase(part.split(" ")[1].charAt(0)) || alone && !next.isEmpty() && Character.isUpperCase(next.charAt(0));
            return noun ? "sie" : null;
        }
        return "";
    }

    /** Words after do that are no verb of it (Neither did we). */
    private static final Set<String> EN_NOT_BASE = new HashSet<>(Arrays.asList("you", "she", "they", "the", "not", "was", "were", "this", "that",
            "his", "her", "its", "our", "your", "their", "any", "so"));

    /** Adjectives that only look like a verb form (bekannt: no form of bekennen). */
    private static final Set<String> DE_NOT_VERBS = new HashSet<>(Arrays.asList("bekannt", "verwandt", "beliebt", "berühmt", "geeignet", "gesamt", "gespannt",
            "verschieden", "entfernt", "geduldig", "interessiert"));

    /**
     * The infinitive of a German verb form in a sentence ("gearbeitet" → "arbeiten"), or null. {@code more}: other words
     * stand in the gap with it (gestört zu haben): then any verb of the word list counts, not only the everyday ones.
     */
    private String germanVerb(String word, boolean sentenceStart, boolean more) {
        if (word.isEmpty() || Character.isUpperCase(word.charAt(0)) && !sentenceStart) return null;
        String w = word.toLowerCase(Locale.GERMAN);
        if (!w.matches("[a-zäöüß]+")) return null;
        String inf;
        try {
            if (DE_NOT_VERBS.contains(w)) return null;
            String sure = w.startsWith("ge") ? GermanVerbs.knownLemma(w) : null;      // gekommen: kommen, no verb of its own
            inf = sure != null ? sure : knownVerb(w) ? w : GermanVerbs.lemma(w);      // gefallen is a verb, not the participle of fallen
            // gekochte Eier: kochen
            if (inf != null && inf.startsWith("ge") && deWords != null && !deWords.known(inf) && deWords.known(inf.substring(2))) return inf.substring(2);
        } catch (RuntimeException e) {
            return null;
        }
        if (inf == null || !GermanVerbs.isKnownForm(w) && !knownVerb(inf) && !(more && !inf.equals(w) && deWords != null && deWords.known(inf))) return null;
        Conjugation c = GermanVerbs.conjugate(inf);
        return c != null && hasForm(c, w) ? inf : null;
    }

    /** A verb of the built-in lists (sein, machen …), or one of them with a prefix (ankommen, bezahlen). */
    private boolean knownVerb(String inf) {
        if (practiceVerbs == null) practiceVerbs = new HashSet<>(GermanVerbs.practiceVerbs());
        if (practiceVerbs.contains(inf)) return true;
        GermanVerbs.Parts p = GermanVerbs.analyze(inf);
        return p != null && (!p.sep.isEmpty() || !p.insep.isEmpty()) && practiceVerbs.contains(p.base);
    }

    /** Words that look like English verb forms but are not ("always", "this"). */
    private static final Set<String> EN_NOT_VERBS = new HashSet<>(Arrays.asList("always", "sometimes", "perhaps", "towards",
            "afterwards", "besides", "nowadays", "upstairs", "downstairs", "unless", "yes", "this", "his", "its", "us", "thus",
            "news", "less", "across", "series", "species", "plus", "bus", "gas", "nothing", "something", "anything", "everything",
            "morning", "evening", "during", "ceiling", "building", "meeting", "wedding", "feeling", "interesting", "boring",
            "exciting", "amazing", "tiring", "surprising", "red", "bed", "need", "speed", "hundred", "tired", "bored", "excited"));

    /** The base form of an English verb form ("went" → "go", "is" → "be"), or null. */
    private static String englishVerb(String word, String prev, String part) {
        String w = word.toLowerCase(Locale.ROOT);
        if (!w.matches("[a-z]+") || EN_NOT_VERBS.contains(w)) return null;
        String base = EnglishVerbs.lemma(w);
        if (base == null || base.contains(" ") || base.length() < 2) return null;
        // the guess drops an "e" English words keep: serv(ed) → serve, argu(ed) → argue
        if (!EnglishVerbs.isIrregular(base) && !base.equals(w) && dropsE(base)) base = base + "e";
        else if (!base.equals(w) && base.length() >= 6 && base.endsWith("ell")) base = base.substring(0, base.length() - 1);   // cancell(ed) → cancel
        Conjugation c = EnglishVerbs.conjugate(base);
        if (c == null || !hasForm(c, w)) return null;
        boolean aux = EN_AUX_FORMS.contains(prev) || part.toLowerCase(Locale.ROOT).matches(".*\\b(am|is|are|was|were|been|have|has|had|will)\\b.*");
        if (base.equals("be") || base.equals("have")) return base;
        if (base.equals(w)) return null;
        if (EnglishVerbs.isIrregular(base)) return base;
        if ((w.endsWith("ed") || w.endsWith("ing")) && aux) return base;
        if (w.endsWith("ed") && Arrays.asList("i", "you", "he", "she", "it", "we", "they").contains(prev)) return base;
        if (w.endsWith("s") && Arrays.asList("he", "she", "it").contains(prev)) return base;
        return null;
    }

    /** A stem that has lost the "e" of its verb: serv(e), argu(e), danc(e), surpris(e), creat(e), promot(e). */
    private static boolean dropsE(String b) {
        int n = b.length();
        return b.endsWith("v") || b.endsWith("u") || b.endsWith("z") && !b.endsWith("zz") || b.endsWith("c") && !b.endsWith("ic")
                || n >= 4 && (b.endsWith("is") || b.endsWith("os") || b.endsWith("as")) || n >= 5 && b.endsWith("fus") || n >= 5 && b.endsWith("at") || n >= 6 && b.endsWith("ot")
                || b.endsWith("g") && n >= 3 && "aeiou".indexOf(b.charAt(n - 2)) < 0 && b.charAt(n - 2) != 'n' && b.charAt(n - 2) != 'g';
    }

    private static boolean hasForm(Conjugation c, String w) {
        for (Conjugation.Tense t : c.tenses)
            for (String f : t.forms) for (String x : f.split("[ ,/()]+")) if (x.equals(w)) return true;
        return false;
    }

    /**
     * "der, die or das?" in the lesson's examples: an article before a noun, where the article is the noun's own
     * (der Tisch, die Frau, das Kind, die Kinder), so exactly one of the three is right. German lessons about nouns
     * or articles use any such article; other lessons only a marked one.
     */
    List<Question> articleQuestions(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        if (l.lang != Lang.DE || nouns == null) return out;
        boolean nounLesson = l.cat.equals("nouns") || l.cat.equals("articles");
        for (int i = 0; i < l.examples.size(); i++) {
            String[] ex = l.examples.get(i);
            String plain = ex[0];
            List<int[]> marks = i < l.marked.size() ? Grammar.marks(l.marked.get(i)) : new ArrayList<>();
            int at = 0;
            String[] w = plain.split(" ");
            for (int k = 0; k + 1 < w.length; at += w[k].length() + 1, k++) {
                String art = w[k].toLowerCase(Locale.GERMAN);
                if (!art.equals("der") && !art.equals("die") && !art.equals("das")) continue;
                if (!nounLesson && !inside(marks, at, at + w[k].length())) continue;
                String noun = bare(w[k + 1]);
                if (noun.length() < 2 || !Character.isUpperCase(noun.charAt(0)) || !noun.equals(w[k + 1].replaceAll("[.,!?;:]+$", ""))) continue;
                Nouns.Info n = nouns.exact(noun);         // a noun not in the data: no guessed article
                if (n == null || n.genders.size() != 1 || n.pluralOnly) continue;
                boolean plural = !noun.equals(n.noun);
                String own = plural ? "die" : Nouns.article(n.genders.get(0));
                if (!own.equals(art)) continue;
                String prompt = plain.substring(0, at) + "___" + plain.substring(at + w[k].length());
                Question q = article(prompt, ex[1], art, plural ? "die " + noun + " (Plural)" : own + " " + n.noun, l.id);
                if (q != null) {
                    q.rule = articleReason(art, noun, n, plural, k > 0 ? w[k - 1] : "");
                    out.add(q);
                }
                break;                                     // one gap per sentence
            }
        }
        return out;
    }

    private static boolean inside(List<int[]> spans, int from, int to) {
        for (int[] s : spans) if (from >= s[0] && to <= s[1]) return true;
        return false;
    }

    /**
     * "Put into Perfekt": the lesson's table pairs a sentence with the same sentence in another form (Aktiv →
     * Passiv, direkt → höflich, normal order → inversion …). Only columns whose headers name such forms, and only
     * rows where both cells are whole sentences that share most of their words; a lesson without such pairs has none.
     */
    List<Question> transformQuestions(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        if (l.table.size() < 2) return out;
        String[] head = l.table.get(0);
        for (int a = 0; a < head.length; a++) {
            if (!TRANSFORM_FROM.contains(head[a].toLowerCase(Locale.ROOT).trim())) continue;
            for (int b = a + 1; b < head.length; b++) {
                String to = head[b].trim();
                if (!TRANSFORM_TO.contains(to.toLowerCase(Locale.ROOT))) continue;
                for (int r = 1; r < l.table.size(); r++) {
                    String[] row = l.table.get(r);
                    if (b >= row.length) continue;
                    String src = row[a], dst = row[b];
                    if (!wholeSentence(src) || !wholeSentence(dst) || !samePairs(src, dst)) continue;
                    String label = to;
                    if (a > 0 && !row[0].isEmpty() && !wholeSentence(row[0]) && row[0].length() <= 24) label += " (" + row[0] + ")";
                    String prompt = "Put into " + label + ": " + src;
                    out.add(new Question(Question.TRANSFORM, prompt, "", variants(dst, l.lang), 0, dst, l.id, src, label));
                }
            }
        }
        return out;
    }

    /** Table headers of a form a sentence can be put into, and of the form it comes from. */
    static final Set<String> TRANSFORM_FROM = new HashSet<>(Arrays.asList("aktiv", "active", "präsens", "hauptsatz", "direkt",
            "normal", "normal order", "neutral", "full clause", "direct", "verbalstil", "relativsatz", "full"));
    static final Set<String> TRANSFORM_TO = new HashSet<>(Arrays.asList("passiv", "passive", "perfekt", "höflich / distanziert",
            "emphatic", "inversion", "cleft", "participle clause", "reported", "nominalstil", "erweitertes attribut", "shortened"));

    /** A whole sentence: a capital letter (or a quote) first, ". ! ?" last, at least three words, no "…". */
    static boolean wholeSentence(String s) {
        String t = s.trim();
        if (t.length() < 8 || t.contains("…") || t.contains("...") || t.split(" ").length < 3) return false;
        char f = t.charAt(0), e = t.charAt(t.length() - 1);
        boolean start = Character.isUpperCase(f) || f == '"' || f == '„' || f == '“';
        boolean end = ".!?".indexOf(e) >= 0 || (e == '"' || e == '“' || e == '”') && t.length() > 2 && ".!?".indexOf(t.charAt(t.length() - 2)) >= 0;
        return start && end;
    }

    /**
     * The same sentence in two forms: at least two words in common, together at least half of the longer
     * sentence's words, and the second at most three words longer ("Man repariert das Auto." / "Das Auto wird
     * repariert."; not "Ich rufe dich morgen an." / "Ich habe dich angerufen.", which leaves "morgen" out).
     */
    static boolean samePairs(String a, String b) {
        Set<String> x = new HashSet<>(), y = new HashSet<>();
        for (String w : a.toLowerCase(Locale.ROOT).split("[^\\p{L}']+")) if (!w.isEmpty()) x.add(w);
        for (String w : b.toLowerCase(Locale.ROOT).split("[^\\p{L}']+")) if (!w.isEmpty()) y.add(w);
        int common = 0;
        for (String w : x) if (y.contains(w)) common++;
        return common >= 2 && common * 2 >= Math.max(x.size(), y.size()) && y.size() <= x.size() + 3 && !a.trim().equals(b.trim());
    }

    /**
     * "Listen and choose": an example is spoken; the learner picks it among three written sentences: the right
     * one, the same sentence with its marked part changed (or with a typical mistake), and another example.
     */
    List<Question> listenQuestions(Grammar.Lesson l) {
        List<Question> out = new ArrayList<>();
        if (l.examples.size() < 2) return out;
        for (int i = 0; i < l.examples.size(); i++) {
            String[] ex = l.examples.get(i);
            String s = ex[0];
            if (s.split(" ").length > 14) continue;
            List<String> wrong = new ArrayList<>();
            String changed = changedPart(l, i);
            if (changed != null) wrong.add(changed);
            else {
                List<String[]> mk = l.lang == Lang.DE ? germanMistakes(s) : englishMistakes(s);
                if (!mk.isEmpty()) wrong.add(mk.get(rnd.nextInt(mk.size()))[0]);
            }
            List<String> others = new ArrayList<>();
            for (String[] o : l.examples) if (!o[0].equals(s)) others.add(o[0]);
            Collections.shuffle(others, rnd);
            wrong.addAll(others);
            List<String> opts = new ArrayList<>();
            Set<String> low = new HashSet<>();
            low.add(foldAnswer(s, true));
            for (String w : wrong) if (opts.size() < 2 && low.add(foldAnswer(w, true))) opts.add(w);
            if (opts.size() < 2) continue;
            int at = rnd.nextInt(opts.size() + 1);
            opts.add(at, s);
            out.add(new Question(Question.LISTEN, "Which sentence do you hear?", "", opts, at, ex[1], l.id, s, ""));
        }
        return out;
    }

    /** Example {@code i} with one marked word changed: another form of its table column or of its verb; or null. */
    private String changedPart(Grammar.Lesson l, int i) {
        if (i >= l.marked.size()) return null;
        String plain = l.examples.get(i)[0];
        for (int[] m : Grammar.marks(l.marked.get(i))) {
            String part = plain.substring(m[0], m[1]);
            if (part.contains(" ") || !part.matches("\\p{L}+")) continue;
            List<String> alts = new ArrayList<>();
            List<String> column = l.table.isEmpty() ? null : columnOf(l, part);
            if (column != null) for (String x : column) {
                if (x.contains("(")) continue;             // "(ein)hundert", "(machte)" are no sentence's words
                // a cell's own capital (Mein in a table of titles) is not the sentence's; Sie, Ihr, Ihnen keep theirs
                alts.add(m[0] > 0 && Character.isLowerCase(part.charAt(0)) && !x.matches("I|Sie|Ihr\\p{L}*|Ihnen") ? x.substring(0, 1).toLowerCase(Locale.ROOT) + x.substring(1) : x);
            }
            else {
                String lw = part.toLowerCase(Locale.ROOT);
                String inf = l.lang == Lang.DE ? germanVerb(part, m[0] == 0, false) : englishVerb(part, "", part);
                Conjugation c = inf == null ? null : l.lang == Lang.DE ? GermanVerbs.conjugate(inf) : EnglishVerbs.conjugate(inf);
                if (c != null) for (Conjugation.Tense t : c.tenses) {
                    boolean has = false;
                    for (String f : t.forms) has |= f.equals(lw);
                    if (has) for (String f : t.forms) if (!f.contains(" ") && !alts.contains(f)) alts.add(f);
                }
            }
            alts.removeIf(x -> x.equalsIgnoreCase(part) || x.isEmpty());
            if (alts.isEmpty()) continue;
            String alt = alts.get(rnd.nextInt(alts.size()));
            if (Character.isUpperCase(part.charAt(0))) alt = Character.toUpperCase(alt.charAt(0)) + alt.substring(1);
            return plain.substring(0, m[0]) + alt + plain.substring(m[1]);
        }
        return null;
    }

    // ================================================================== find the mistake

    /** Up to {@code n} "which sentence is correct?" questions from the examples of a language's lessons (or one lesson). */
    List<Question> mistakes(Lang lang, Grammar.Lesson only, int n) {
        List<Grammar.Lesson> from = new ArrayList<>();
        for (Grammar.Lesson l : grammar.of(lang)) if (only == null || l.id.equals(only.id)) from.add(l);
        return mistakes(lang, from, n);
    }

    /** The same from the lessons up to a level ("A2"; null: all levels), so no sentence is far above the learner. */
    List<Question> mistakesUpTo(Lang lang, String upTo, int n) {
        int max = Arrays.asList(Grammar.LEVELS).indexOf(upTo);
        List<Grammar.Lesson> from = new ArrayList<>();
        for (Grammar.Lesson l : grammar.of(lang)) if (max < 0 || l.levelIndex() <= max) from.add(l);
        return mistakes(lang, from, n);
    }

    /** The lessons' own wrong sentences first (they are about their rule), made-up mistakes in the other lessons' examples. */
    private List<Question> mistakes(Lang lang, List<Grammar.Lesson> from, int n) {
        List<String[]> pool = new ArrayList<>();          // sentence, lesson id
        List<Question> written = new ArrayList<>();
        for (Grammar.Lesson l : from) {
            for (PracticeData.Choice c : l.practice.choices) {
                Question q = make(GrammarWhy.MISTAKE_PROMPT, c.meaning, c.right, shuffled(c.wrong), c.why.get(Lang.EN), l.id);
                if (q == null) continue;
                q.why = c.why;
                written.add(q);
            }
            if (l.practice.choices.isEmpty()) for (String[] ex : l.examples) pool.add(new String[]{ex[0], l.id, ex[1]});
        }
        Collections.shuffle(pool, rnd);
        Collections.shuffle(written, rnd);
        List<Question> out = new ArrayList<>();
        Set<String> used = new HashSet<>();
        int of = written.size() + pool.size(), own = from.size() == 1 || of == 0 ? n : (int) Math.ceil((double) n * written.size() / of);
        for (int pass = 0; pass < 2; pass++) for (Question q : written) {
            String k = "M|" + q.right();
            if (out.size() >= own || pass == 0 && seen.contains(k) || !used.add(q.right())) continue;
            out.add(q);
        }
        for (Question q : out) seen.add("M|" + q.right());
        for (int pass = 0; pass < 2 && out.size() < n; pass++) {
            for (String[] s : pool) {
                if (out.size() >= n) break;
                if (pass == 0 && seen.contains("M|" + s[0]) || used.contains(s[0])) continue;
                List<String[]> wrong = lang == Lang.DE ? germanMistakes(s[0]) : englishMistakes(s[0]);
                if (wrong.isEmpty()) continue;
                Collections.shuffle(wrong, rnd);
                List<String> opts = new ArrayList<>();
                String why = wrong.get(0)[1];
                for (String[] w : wrong) if (!opts.contains(w[0]) && opts.size() < 2) opts.add(w[0]);
                Question q = make(GrammarWhy.MISTAKE_PROMPT, s[2], s[0], opts, why, s[1]);
                if (q == null) continue;
                List<String> reasons = new ArrayList<>();
                for (String o : q.options) {
                    String r = "";
                    for (String[] w : wrong) if (w[0].equals(o)) {
                        r = w[1];
                        break;
                    }
                    reasons.add(r);
                }
                q.reasons = Collections.unmodifiableList(reasons);
                seen.add("M|" + s[0]);
                used.add(s[0]);
                out.add(q);
            }
        }
        return out;
    }

    private List<String> shuffled(List<String> l) {
        List<String> out = new ArrayList<>(l);
        Collections.shuffle(out, rnd);
        return out;
    }

    private static final Set<String> DE_PRON = new HashSet<>(Arrays.asList("ich", "du", "er", "sie", "es", "wir", "ihr", "man"));
    private static final Set<String> DE_DET = new HashSet<>(Arrays.asList("der", "die", "das", "ein", "eine", "mein", "meine", "dein", "deine", "unser", "unsere"));
    private static final Set<String> DE_SUB = new HashSet<>(Arrays.asList("weil", "dass", "wenn", "obwohl", "ob", "damit", "bevor", "nachdem", "als"));

    /** Where an example's next sentence starts: not after a number (am 3. Mai) or an abbreviation (Dr. Weiß). */
    private static final java.util.regex.Pattern NEXT_SENTENCE = java.util.regex.Pattern.compile(
            "(?<=\\p{L}{2}[.!?])(?<!\\b(?:Dr|Nr|Hr|Fr|Mr|Ms|St|Mrs|Tel|bzw|usw|ca)\\.)\\s+(?=[\\p{Lu}\"„“])");

    /** Wrong versions of one or more sentences, a mistake inside one of them (no word goes over a full stop). */
    private static List<String[]> eachSentence(String text, java.util.function.Function<String, List<String[]>> wrong) {
        String[] parts = NEXT_SENTENCE.split(text);
        if (parts.length < 2) return wrong.apply(text);
        List<String[]> out = new ArrayList<>();
        int from = 0;
        for (String part : parts) {
            int at = text.indexOf(part, from);
            from = at + part.length();
            for (String[] w : wrong.apply(part)) out.add(new String[]{text.substring(0, at) + w[0] + text.substring(from), w[1]});
        }
        return out;
    }

    /** Wrong versions of a correct German sentence, each with what is wrong. */
    List<String[]> germanMistakes(String sentence) {
        return eachSentence(sentence, this::germanMistakesIn);
    }

    private List<String[]> germanMistakesIn(String sentence) {
        List<String[]> out = new ArrayList<>();
        String end = sentence.endsWith(".") || sentence.endsWith("!") || sentence.endsWith("?") ? sentence.substring(sentence.length() - 1) : "";
        String body = end.isEmpty() ? sentence : sentence.substring(0, sentence.length() - 1);
        if (body.contains("–") || body.contains("\"")) return out;
        String[] w = body.split(" ");

        // 1. wrong article before a noun
        if (nouns != null) {
            for (int i = 0; i + 1 < w.length; i++) {
                String art = w[i].toLowerCase(Locale.ROOT);
                if (!Arrays.asList("der", "die", "das").contains(art)) continue;
                String noun = w[i + 1].replaceAll("[,;:]", "");
                if (noun.isEmpty() || !Character.isUpperCase(noun.charAt(0))) continue;
                // only a noun in the data: a guess (T-Shirt read as a compound of Hirt) would give a wrong reason
                Nouns.Info n = nouns.exact(noun);
                if (n == null || n.genders.size() != 1) continue;
                // a noun made from an adjective (der Angeklagte, die Angeklagte): both articles can be right.
                // Such nouns have no plural in the data, which keeps Tee/Teer or Apotheke/Apotheker asked.
                Nouns.Info adj = noun.endsWith("e") ? nouns.exact(noun + "r") : null;
                if (adj != null && adj.genders.contains("m") && noPlural(n) && noPlural(adj)) continue;
                boolean plural = !noun.equals(n.noun);
                Set<String> possible = new HashSet<>();
                if (plural) possible.addAll(Arrays.asList("die", "der", "den"));
                else switch (n.genders.get(0)) {
                    case "m": possible.addAll(Arrays.asList("der", "den", "dem", "des")); break;
                    case "f": possible.addAll(Arrays.asList("die", "der")); break;
                    default: possible.addAll(Arrays.asList("das", "dem", "des"));
                }
                if (!possible.contains(art)) break;        // the sentence and the data disagree: no question
                for (String x : new String[]{"der", "die", "das"}) {
                    if (possible.contains(x)) continue;
                    String[] c = w.clone();
                    c[i] = i == 0 ? Character.toUpperCase(x.charAt(0)) + x.substring(1) : x;
                    out.add(new String[]{String.join(" ", c) + end, articleReason(art, noun, n, plural, i > 0 ? w[i - 1] : "")});
                    break;
                }
                break;
            }
        }
        // 2. main clause: the verb is not in second position (subject: a pronoun, or article + noun)
        int v = -1;
        if (DE_PRON.contains(w[0].toLowerCase(Locale.ROOT))) v = 1;
        else if (w.length > 2 && DE_DET.contains(w[0].toLowerCase(Locale.ROOT)) && Character.isUpperCase(w[1].charAt(0))) v = 2;
        if (v > 0 && w.length >= v + 3 && !body.contains(",") && finite(w[v])) {
            List<String> c = new ArrayList<>(Arrays.asList(w));
            String verb = c.remove(v);
            c.add(verb);
            out.add(new String[]{String.join(" ", c) + end, "Word order: in a main clause the verb is in second position"});
        }
        // 3. wrong person: "ich bist"
        if (w.length >= 3 && DE_PRON.contains(w[0].toLowerCase(Locale.ROOT)) && !w[0].equalsIgnoreCase("sie") && !w[0].equalsIgnoreCase("man")) {
            String form = w[1].toLowerCase(Locale.ROOT);
            String inf = finite(form) ? GermanVerbs.lemma(form) : null;
            Conjugation c = inf == null ? null : GermanVerbs.conjugate(inf);
            int idx = Arrays.asList("ich", "du", "er", "wir", "ihr").indexOf(w[0].toLowerCase(Locale.ROOT));
            if (c != null && idx >= 0) {
                for (String tense : new String[]{"Present", "Simple past"}) {
                    Conjugation.Tense t = c.tense(tense);
                    String own = t.forms[idx].split(" ")[0];
                    if (!own.equals(form)) continue;
                    for (int k = 0; k < 6; k++) {
                        // "er habe", "er gehe" are right: the reported speech (Konjunktiv I) looks like the ich form
                        if (idx == 2 && k == 0 && tense.equals("Present")) continue;
                        String other = t.forms[k].split(" ")[0];
                        if (!other.equals(form)) {
                            String[] x = w.clone();
                            x[1] = other;
                            out.add(new String[]{String.join(" ", x) + end, "Verb form: " + w[0].toLowerCase(Locale.ROOT) + " " + form});
                            break;
                        }
                    }
                    break;
                }
            }
        }
        // 4. subordinate clause: the verb is not at the end
        for (int i = 0; i < w.length; i++) {
            String a = w[i].replace(",", "").toLowerCase(Locale.ROOT);
            if (!DE_SUB.contains(a) || i == 0 || !w[i - 1].endsWith(",")) continue;
            int stop = w.length;
            for (int k = i + 1; k < w.length; k++) if (w[k].endsWith(",")) { stop = k + 1; break; }
            if (stop - i < 4 || stop != w.length) break;
            List<String> c = new ArrayList<>(Arrays.asList(w));
            String verb = c.remove(stop - 1);
            if (!finite(verb)) break;
            c.add(i + 2, verb);
            out.add(new String[]{String.join(" ", c) + end, "Word order: after \"" + a + "\" the verb goes to the end"});
            break;
        }
        return out;
    }

    /** Prepositions that take the dative, or a place (wo?) with the dative: after them a feminine "der" is dative. */
    private static final Set<String> DE_DAT_PREP = new HashSet<>(Arrays.asList("aus", "bei", "mit", "nach", "seit", "von",
            "zu", "ab", "außer", "gegenüber", "in", "an", "auf", "hinter", "neben", "über", "unter", "vor", "zwischen"));
    /** Prepositions with the accusative. */
    private static final Set<String> DE_AKK_PREP = new HashSet<>(Arrays.asList("für", "ohne", "gegen", "durch", "um", "bis"));
    /** Prepositions with the genitive. */
    private static final Set<String> DE_GEN_PREP = new HashSet<>(Arrays.asList("wegen", "während", "trotz", "statt",
            "anstatt", "innerhalb", "außerhalb", "oberhalb", "unterhalb", "ungeachtet", "seitens", "mangels", "aufgrund",
            "infolge", "anhand", "angesichts", "bezüglich", "hinsichtlich", "jenseits", "diesseits", "zugunsten",
            "anstelle", "abseits", "inmitten", "zwecks"));

    /**
     * What is wrong with a changed article before {@code noun} (a noun of the data, {@code art} the article the
     * right sentence has, {@code before} the word in front of it). When the right article is not the nominative
     * one (vor der Arbeit, die Spiele der Kinder) the reason names the form the sentence needs and its case, not
     * the nominative (die Arbeit), which would not fit there: "Case: vor der Arbeit (Dativ) – die Arbeit is
     * feminine". Otherwise "Article: die Arbeit" / "Article: die Tische is plural".
     */
    static String articleReason(String art, String noun, Nouns.Info n, boolean plural, String before) {
        String nominative = plural ? "die" : Nouns.article(n.genders.get(0));
        if (art.equals(nominative)) return "Article: " + (plural ? "die " + noun + " is plural" : nominative + " " + n.noun);
        String prep = before.replaceAll("[,;:]", "").toLowerCase(Locale.ROOT);
        String kase;
        if ("den".equals(art)) kase = plural ? "Dativ plural" : "Akkusativ";
        else if ("dem".equals(art)) kase = "Dativ";
        else if ("des".equals(art)) kase = "Genitiv";
        else if (plural) kase = "der".equals(art) ? "Genitiv plural" : null;
        else if (DE_DAT_PREP.contains(prep)) kase = "Dativ";
        else if (DE_GEN_PREP.contains(prep)) kase = "Genitiv";
        else kase = "der".equals(art) && "f".equals(n.genders.get(0)) ? "Dativ or Genitiv" : null;
        boolean own = DE_DAT_PREP.contains(prep) || DE_GEN_PREP.contains(prep) || "den".equals(art) && !plural && DE_AKK_PREP.contains(prep);
        String here = (own ? prep + " " : "") + art + " " + noun;
        String what = plural ? noun + " is plural" : nominative + " " + n.noun + " is " + genderName(n.genders.get(0));
        return "Case: " + (own ? "" : "here ") + here + (kase == null ? "" : " (" + kase + ")") + " – " + what;
    }

    /** {@link #articleReason} for ein, kein, mein …: "Case: für meinen Bruder (Akkusativ) – der Bruder is masculine"; "" when its case is not sure. */
    static String formReason(String word, String noun, Nouns.Info n, boolean plural, String before) {
        String g = n.genders.get(0), prep = before.replaceAll("[,;:]", "").toLowerCase(Locale.ROOT);
        String end = word.replaceFirst("(?i)^(ein|kein|mein|dein|sein|ihr|unser|euer|eur)", "");
        boolean dat = DE_DAT_PREP.contains(prep), gen = DE_GEN_PREP.contains(prep), akk = DE_AKK_PREP.contains(prep);
        String kase;
        if (end.equals("en")) kase = plural ? "Dativ plural" : g.equals("m") ? "Akkusativ" : null;
        else if (end.equals("em")) kase = plural || g.equals("f") ? null : "Dativ";
        else if (end.equals("es")) kase = plural || g.equals("f") ? null : "Genitiv";
        else if (end.equals("er")) kase = plural ? "Genitiv plural" : !g.equals("f") ? null : dat ? "Dativ" : gen ? "Genitiv" : "Dativ or Genitiv";
        else kase = null;                                 // mein, meine: Nominativ and Akkusativ look the same
        if (kase == null) return "";
        boolean own = dat || gen || akk;
        return "Case: " + (own ? prep + " " : "here ") + word + " " + noun + " (" + kase + ") – "
                + (plural ? noun + " is plural" : Nouns.article(g) + " " + n.noun + " is " + genderName(g));
    }

    private static String genderName(String g) {
        return "m".equals(g) ? "masculine" : "f".equals(g) ? "feminine" : "neuter";
    }

    private Set<String> practiceVerbs;

    /** A present or simple-past form of a known German verb ("spielt", "ging", "hat"). */
    private boolean finite(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        if (GermanVerbs.isKnownForm(w)) return true;
        if (practiceVerbs == null) practiceVerbs = new HashSet<>(GermanVerbs.practiceVerbs());
        String inf = GermanVerbs.lemma(w);
        if (inf == null || !practiceVerbs.contains(inf) || inf.equals(w)) return false;
        Conjugation c = GermanVerbs.conjugate(inf);
        if (c == null) return false;
        for (String t : new String[]{"Present", "Simple past"}) for (String f : c.tense(t).forms) if (f.equals(w)) return true;
        return false;
    }

    /** Past forms that are also a noun, an adjective or an adverb. */
    private static final Set<String> NOT_ONLY_PAST = new HashSet<>(Arrays.asList("left", "bit", "saw", "thought", "ground", "rose",
            "wound", "shot", "felt", "spoke", "bore", "stole", "lay", "lit", "broke", "fell", "found", "lost", "kept", "won",
            "met", "led", "fed", "dove", "wove", "slid", "stuck", "hung", "spent", "bent", "born", "borne"));
    private static final Set<String> EN_SUBJECTS = new HashSet<>(Arrays.asList("i", "you", "he", "she", "it", "we", "they", "who"));

    private static final Set<String> EN_HE = new HashSet<>(Arrays.asList("he", "she", "it"));

    private static Map<String, String> pastForms;

    /** The irregular past forms and their verbs (went → go), made once: conjugating every verb for every word took long. */
    private static synchronized Map<String, String> pastForms() {
        if (pastForms != null) return pastForms;
        Map<String, String> m = new java.util.HashMap<>();
        for (String v : EnglishVerbs.irregularVerbs()) {
            Conjugation c = EnglishVerbs.conjugate(v);
            if (c == null || v.equals("be") || v.equals("have") || v.equals("do") || HAS_REGULAR.contains(v)) continue;
            String past = c.tense("Simple past").forms[0];
            if (!past.equals(v) && !past.equals(regular(v))) m.putIfAbsent(past, v);
        }
        return pastForms = m;
    }

    /** Wrong versions of a correct English sentence, each with what is wrong. */
    List<String[]> englishMistakes(String sentence) {
        return eachSentence(sentence, this::englishMistakesIn);
    }

    private List<String[]> englishMistakesIn(String sentence) {
        List<String[]> out = new ArrayList<>();
        String[] w = sentence.split(" ");
        for (int i = 0; i + 1 < w.length; i++) {
            String a = w[i].toLowerCase(Locale.ROOT), b = w[i + 1].replaceAll("[.,!?]", "");
            // a / an
            if ((a.equals("a") || a.equals("an")) && b.length() > 1 && !b.toLowerCase(Locale.ROOT).startsWith("u") && !b.toLowerCase(Locale.ROOT).startsWith("h")
                    && !b.toLowerCase(Locale.ROOT).startsWith("eu") && !b.toLowerCase(Locale.ROOT).startsWith("o")) {
                String[] c = w.clone();
                c[i] = (a.equals("a") ? "an" : "a");
                if (Character.isUpperCase(w[i].charAt(0))) c[i] = Character.toUpperCase(c[i].charAt(0)) + c[i].substring(1);
                out.add(new String[]{String.join(" ", c), "a before a consonant sound, an before a vowel sound"});
            }
            // he/she/it + -s
            if (EN_HE.contains(a) && b.length() > 3 && b.endsWith("s") && !b.endsWith("ss") && !b.equals("is") && !b.equals("was") && !b.equals("has")) {
                String base = EnglishVerbs.lemma(b);
                if (base != null && !base.equals(b) && EnglishVerbs.conjugate(base) != null && EnglishVerbs.conjugate(base).tense("Present").forms[2].equals(b)) {
                    String[] c = w.clone();
                    c[i + 1] = w[i + 1].replace(b, base);
                    out.add(new String[]{String.join(" ", c), "he / she / it: the verb needs -s"});
                }
            }
            // be: is / are
            if ((a.equals("i") || a.equals("we") || a.equals("they") || a.equals("you")) && (b.equals("am") || b.equals("are"))) {
                String[] c = w.clone();
                c[i + 1] = w[i + 1].replace(b, "is");
                out.add(new String[]{String.join(" ", c), "to be: I am, you/we/they are, he/she/it is"});
            }
            if (EN_HE.contains(a) && b.equals("is")) {
                String[] c = w.clone();
                c[i + 1] = w[i + 1].replace(b, "are");
                out.add(new String[]{String.join(" ", c), "to be: he / she / it is"});
            }
        }
        // irregular past made regular: went → goed
        for (int i = 0; i < w.length; i++) {
            String b = w[i].replaceAll("[.,!?]", "").toLowerCase(Locale.ROOT);
            if (b.length() < 3) continue;
            // "Turn left", "a bit cheaper", "I saw a saw": only after its subject is it surely the verb
            if (NOT_ONLY_PAST.contains(b) && (i == 0 || !EN_SUBJECTS.contains(w[i - 1].toLowerCase(Locale.ROOT)))) continue;
            String v = pastForms().get(b);
            if (v == null) continue;
            String[] x = w.clone();
            x[i] = w[i].replace(w[i].replaceAll("[.,!?]", ""), regular(v));
            out.add(new String[]{String.join(" ", x), "Irregular verb: " + v + " – " + b});
            break;
        }
        return out;
    }

    // ================================================================== checking your own sentence (LanguageTool)

    static final class Issue {
        final int offset, length;
        final String message;
        final List<String> replacements;
        final String rule;
        /** The explanation in Persian, when the app has one (its own rules, LanguageTool's common ones). */
        final String persian;
        /** LanguageTool's category of the rule (TYPOS, GRAMMAR, CASING …), or "". */
        String category = "";

        Issue(int offset, int length, String message, List<String> replacements, String rule) {
            this(offset, length, message, replacements, rule, "");
        }

        Issue(int offset, int length, String message, List<String> replacements, String rule, String persian) {
            this.offset = offset;
            this.length = length;
            this.message = message;
            this.replacements = replacements;
            this.rule = rule;
            this.persian = persian == null ? "" : persian;
        }

        /** The same mistake at another place (a part of a long text checked alone, put back in the whole). */
        Issue at(int newOffset) {
            Issue i = new Issue(newOffset, length, message, replacements, rule, persian);
            i.category = category;
            return i;
        }
    }

    static String checkUrl() {
        return "https://api.languagetool.org/v2/check";
    }

    static String checkBody(String text, Lang lang) {
        return checkBody(text, OnlineCheck.code(text, lang));
    }

    /** {@code code}: LanguageTool's language code; the whole text's for each part of a long one. */
    static String checkBody(String text, String code) {
        try {
            return "text=" + java.net.URLEncoder.encode(text, "UTF-8") + "&language=" + code + "&level=default";
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The problems LanguageTool found, in text order. Null when the answer cannot be read. */
    static List<Issue> parseCheck(String body) {
        Map<String, Object> m;
        try {
            m = Json.obj(Json.parse(body));
        } catch (RuntimeException e) {
            return null;
        }
        List<Object> ms = Json.arr(m, "matches");
        if (ms == null) return null;
        List<Issue> out = new ArrayList<>();
        for (Object o : ms) {
            Map<String, Object> x = Json.obj(o);
            if (x == null) continue;
            List<String> rep = new ArrayList<>();
            List<Object> rs = Json.arr(x, "replacements");
            if (rs != null) for (Object r : rs) {
                String v = Json.str(Json.obj(r), "value");
                if (v != null && rep.size() < 3) rep.add(v);
            }
            Map<String, Object> rule = Json.obj(x, "rule");
            String msg = Json.str(x, "message");
            Issue is = new Issue((int) Json.num(x, "offset", 0), (int) Json.num(x, "length", 0), msg == null ? "" : msg, rep,
                    rule == null || Json.str(rule, "id") == null ? "" : Json.str(rule, "id"));
            Map<String, Object> cat = rule == null ? null : Json.obj(rule, "category");
            if (cat != null && Json.str(cat, "id") != null) is.category = Json.str(cat, "id");
            out.add(is);
        }
        return out;
    }

    /**
     * Whether the text in the field is no longer the sentence that was checked ({@code checked}, trimmed as it
     * was sent; null: nothing checked). Spaces around it do not count: they were never sent.
     */
    static boolean stale(String current, String checked) {
        return checked != null && !current.trim().equals(checked);
    }

    /**
     * The field's text with a suggested correction {@code r} put in place of the mistake at {@code offset},
     * {@code length} of the checked sentence; null when the text was changed after the check, because the
     * mistake's place would then be another word's. The numbers come from the service: out of range they are
     * kept inside the sentence (in long, so a huge length does not wrap round and insert instead of replace).
     */
    static String applyFix(String current, String checked, int offset, int length, String r) {
        if (checked == null || stale(current, checked)) return null;
        int start = current.indexOf(checked);
        int from = Math.max(0, Math.min(checked.length(), offset));
        int to = (int) Math.max(from, Math.min(checked.length(), (long) offset + length));
        String fixed = checked.substring(0, from) + r + checked.substring(to);
        return current.substring(0, start) + fixed + current.substring(start + checked.length());
    }

    /** A grammar lesson that fits a LanguageTool rule (by its id and message), or null. */
    static String lessonFor(Issue i, Lang lang) {
        String r = (i.rule + " " + i.message).toUpperCase(Locale.ROOT);
        if (lang == Lang.DE) {
            if (r.contains("HILFSVERB") || r.contains("PERFEKT")) return "de-perfekt";
            if (r.contains("DE_AGREEMENT") || r.contains("ARTIKEL") || r.contains("KONGRUENZ") || r.contains("GENUS")) return "de-gender-articles";
            if (r.contains("VERBSTELLUNG") || r.contains("WORTSTELLUNG") || r.contains("VERB_POSITION")) return "de-word-order-v2";
            if (r.contains("DATIV")) return "de-dative";
            if (r.contains("AKKUSATIV")) return "de-nominative-accusative";
            if (r.contains("KOMMA") || r.contains("NEBENSATZ")) return "de-weil-dass";
            if (r.contains("PERSON") || r.contains("VERB")) return "de-present-regular";
        } else if (lang == Lang.EN) {
            if (r.contains("EN_A_VS_AN") || r.contains(" A ") && r.contains(" AN ")) return "en-articles";
            if (r.contains("HE_VERB_AGR") || r.contains("THIRD") || r.contains("AGREEMENT")) return "en-present-simple";
            if (r.contains("PAST") || r.contains("IRREGULAR")) return "en-irregular-verbs";
            if (r.contains("COMPARATIVE") || r.contains("MORE_")) return "en-comparatives";
            if (r.contains("PERFECT")) return "en-present-perfect";
        }
        return null;
    }
}
