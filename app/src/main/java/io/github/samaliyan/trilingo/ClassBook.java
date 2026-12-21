package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * "My class": a study plan that follows the order of the learner's course book ("Starten wir! A1", 12 Lektionen).
 * Each {@link Lektion} links the app's own material to one Lektion of the book: grammar lessons, word groups,
 * conversations and stories that are already in the app, the words the Lektion teaches (with the app's own
 * translations) and writing tasks written for the app. The book's structure is followed; no text comes from it.
 * Pure Java.
 * <p>
 * Format of {@code class_starten_a1.txt} (see the file's header too):
 * <pre>
 * == 1 | Super! | Persian subject | English subject
 * grammar: de-present-regular, de-questions
 * topics: &#64;countries, &#64;languages
 * dialogues: course-introductions
 * stories: Der erste Kurstag; Ankunft
 * word: der Name | اسم | name | Namen | sich vorstellen
 * write: Persian task | English task
 * </pre>
 * Lines starting with {@code #} are comments. A Lektion with a damaged line is left out (and reported), so a slip
 * in the file costs that Lektion, not the screen. {@link #problems} checks the content against the app's data.
 */
final class ClassBook {
    /** The asset with the plan for "Starten wir! A1". */
    static final String FILE = "class_starten_a1.txt";
    /** The book's name, shown as the plan's title. */
    static final String BOOK = "Starten wir! A1";
    /** Words a Lektion has: enough to cover its subjects, few enough to learn in a week or two. */
    static final int MIN_WORDS = 25, MAX_WORDS = 200;
    /** Writing tasks a Lektion has. */
    static final int MIN_WRITING = 1, MAX_WRITING = 2;

    private static final String[] ARTICLES = {"der", "die", "das"};

    /**
     * A word of a Lektion: German (a noun with its article), Persian, English, and optionally the plural of a noun
     * ("Namen"; "-" for a noun with no plural; "" when not given) and the word's theme in the Lektion
     * ("Familie"; "" when not given).
     */
    static final class Word {
        final String de, fa, en, plural, theme;
        /**
         * Another word of the book is spelled the same but for capitals (das Leben, leben). The app tells words
         * apart without regard to case, so the two are told apart here by case, and the noun is saved with its
         * article ({@link ClassPlan#key}). Set by {@link #parse}.
         */
        boolean shared;

        Word(String de, String fa, String en) {
            this(de, fa, en, "", "");
        }

        Word(String de, String fa, String en, String plural, String theme) {
            this.de = de;
            this.fa = fa;
            this.en = en;
            this.plural = plural == null ? "" : plural;
            this.theme = theme == null ? "" : theme;
        }

        /** Whether the plural is known and the noun has one. */
        boolean hasPlural() {
            return !plural.isEmpty() && !plural.equals("-");
        }

        /** "der", "die", "das", or "" when the word has no article. */
        String article() {
            int sp = de.indexOf(' ');
            if (sp < 0) return "";
            String a = de.substring(0, sp);
            for (String x : ARTICLES) if (x.equals(a)) return a;
            return "";
        }

        /** The word without its article ("der Name" → "Name"). */
        String bare() {
            String a = article();
            return a.isEmpty() ? de : de.substring(a.length() + 1).trim();
        }

        String in(Lang l) {
            return l == Lang.DE ? de : l == Lang.EN ? en : fa;
        }
    }

    /** A short writing task for homework, in Persian and English. */
    static final class Prompt {
        final String fa, en;

        Prompt(String fa, String en) {
            this.fa = fa;
            this.en = en;
        }

        /** The task in the learner's explanation language: Persian, else English. */
        String in(Lang l) {
            return l == Lang.FA ? fa : en;
        }
    }

    /** One Lektion of the book and the app's material for it. */
    static final class Lektion {
        final int number;
        /** The book's short German title ("Super!"). */
        final String title;
        /** What the Lektion is about, in Persian and English. */
        final String subjectFa, subjectEn;
        /** Ids of grammar lessons (assets/grammar), word groups (topics.txt, without "@"), conversations (dialogues.txt). */
        final List<String> grammar, topics, dialogues;
        /** German titles of stories in stories_de.txt. */
        final List<String> stories;
        final List<Word> words;
        final List<Prompt> writing;

        Lektion(int number, String title, String subjectFa, String subjectEn, List<String> grammar, List<String> topics,
                List<String> dialogues, List<String> stories, List<Word> words, List<Prompt> writing) {
            this.number = number;
            this.title = title;
            this.subjectFa = subjectFa;
            this.subjectEn = subjectEn;
            this.grammar = Collections.unmodifiableList(new ArrayList<>(grammar));
            this.topics = Collections.unmodifiableList(new ArrayList<>(topics));
            this.dialogues = Collections.unmodifiableList(new ArrayList<>(dialogues));
            this.stories = Collections.unmodifiableList(new ArrayList<>(stories));
            this.words = Collections.unmodifiableList(new ArrayList<>(words));
            this.writing = Collections.unmodifiableList(new ArrayList<>(writing));
        }

        /** The subject in the learner's explanation language: Persian, else English. */
        String subject(Lang l) {
            return l == Lang.FA ? subjectFa : subjectEn;
        }
    }

    /** The Lektionen read and what was wrong ("line N: …"). */
    static final class Result {
        final List<Lektion> lektionen = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
    }

    private ClassBook() {
    }

    static Result read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) lines.add(l);
        }
        return parse(lines);
    }

    static Result parse(List<String> lines) {
        Result r = new Result();
        Builder b = null;
        int line = 0;
        for (String raw : lines) {
            line++;
            if (raw == null) continue;
            String l = raw.replace("\uFEFF", "");
            if (l.endsWith("\r")) l = l.substring(0, l.length() - 1);
            l = l.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            if (l.startsWith("==")) {
                if (b != null) b.finish(r);
                b = Builder.of(l.substring(2), line);
                continue;
            }
            if (b == null) {
                r.errors.add("line " + line + ": text before the first Lektion");
                continue;
            }
            int colon = l.indexOf(':');
            String key = colon > 0 ? l.substring(0, colon).trim().toLowerCase(Locale.ROOT) : "";
            String value = colon > 0 ? l.substring(colon + 1).trim() : "";
            switch (key) {
                case "grammar":
                    b.list(key, value, ",", "[a-z0-9-]+", false, b.grammar, line);
                    break;
                case "topics":
                    b.list(key, value, ",", "[a-z0-9_-]+", true, b.topics, line);
                    break;
                case "dialogues":
                    b.list(key, value, ",", "[a-z0-9_-]+", false, b.dialogues, line);
                    break;
                case "stories":
                    b.list(key, value, ";", null, false, b.stories, line);
                    break;
                case "word": {
                    String[] c = value.split("\\|", -1);
                    if (c.length < 3 || c.length > 5 || c[0].trim().isEmpty() || c[1].trim().isEmpty() || c[2].trim().isEmpty()) {
                        b.bad("line " + line + ": a word is word: German | Persian | English [| plural [| theme]]");
                        break;
                    }
                    Word w = new Word(c[0].trim().replaceAll("\\s+", " "), c[1].trim(), c[2].trim(),
                            c.length > 3 ? c[3].trim() : "", c.length > 4 ? c[4].trim() : "");
                    if (w.hasPlural() && w.article().isEmpty()) {
                        b.bad("line " + line + ": only a noun with der, die or das has a plural");
                        break;
                    }
                    if (!w.article().isEmpty() && (w.bare().isEmpty() || !Character.isUpperCase(w.bare().charAt(0)))) {
                        b.bad("line " + line + ": after der, die or das comes a noun with a capital letter");
                        break;
                    }
                    b.words.add(w);
                    break;
                }
                case "write": {
                    String[] c = value.split("\\|", -1);
                    if (c.length != 2 || c[0].trim().isEmpty() || c[1].trim().isEmpty()) {
                        b.bad("line " + line + ": a writing task is write: Persian | English");
                        break;
                    }
                    b.writing.add(new Prompt(c[0].trim(), c[1].trim()));
                    break;
                }
                default:
                    b.bad("line " + line + ": unknown line (grammar, topics, dialogues, stories, word or write)");
            }
        }
        if (b != null) b.finish(r);
        markShared(r.lektionen);
        return r;
    }

    /** Marks the words spelled the same as another word of the book but for capitals ({@link Word#shared}). */
    static void markShared(List<Lektion> book) {
        Map<String, Set<String>> spellings = new HashMap<>();
        for (Lektion k : book)
            for (Word w : k.words) spellings.computeIfAbsent(w.bare().toLowerCase(Locale.GERMAN), x -> new HashSet<>()).add(w.de);
        for (Lektion k : book)
            for (Word w : k.words) w.shared = spellings.get(w.bare().toLowerCase(Locale.GERMAN)).size() > 1;
    }

    /** The word of the book spelled as {@code w} but for capitals and an article (das Leben for leben), or null. */
    static Word twin(List<Lektion> book, Word w) {
        if (!w.shared) return null;
        String low = w.bare().toLowerCase(Locale.GERMAN);
        for (Lektion k : book)
            for (Word o : k.words)
                if (!o.de.equals(w.de) && o.bare().toLowerCase(Locale.GERMAN).equals(low)) return o;
        return null;
    }

    /** The Lektion with this number, or null. */
    static Lektion byNumber(List<Lektion> all, int number) {
        for (Lektion k : all) if (k.number == number) return k;
        return null;
    }

    /**
     * Everything wrong with the plan's content: the Lektionen are numbered 1, 2, 3 … in order, up to the book's
     * {@link ClassPlan#MAX_LEKTION} (the highest a saved "last Lektion" may be); each has 25 to 200
     * words, none twice, each one {@code knownWord} accepts; one or two writing tasks; and every grammar lesson,
     * word group, conversation and story it names is in the app ({@code null} for a set skips that check).
     */
    static List<String> problems(List<Lektion> book, Set<String> grammarIds, Set<String> topicIds,
                                 Set<String> dialogueIds, Set<String> storyTitles, Predicate<Word> knownWord) {
        List<String> out = new ArrayList<>();
        if (book.isEmpty()) out.add("no Lektion");
        for (int i = 0; i < book.size(); i++) {
            Lektion k = book.get(i);
            String at = "Lektion " + k.number + ": ";
            if (k.number != i + 1) out.add(at + "expected number " + (i + 1));
            if (k.number > ClassPlan.MAX_LEKTION) out.add(at + "the book has " + ClassPlan.MAX_LEKTION + " Lektionen");
            if (k.words.size() < MIN_WORDS || k.words.size() > MAX_WORDS) {
                out.add(at + MIN_WORDS + " to " + MAX_WORDS + " words, not " + k.words.size());
            }
            if (k.writing.size() < MIN_WRITING || k.writing.size() > MAX_WRITING) {
                out.add(at + MIN_WRITING + " or " + MAX_WRITING + " writing tasks, not " + k.writing.size());
            }
            if (k.grammar.isEmpty()) out.add(at + "no grammar lesson");
            Set<String> seen = new HashSet<>();
            for (Word w : k.words) {
                if (!seen.add(w.bare().toLowerCase(Locale.GERMAN))) out.add(at + "the word " + w.de + " is there twice");
                if (knownWord != null && !knownWord.test(w)) out.add(at + "the word " + w.de + " is not in the app's word data");
            }
            missing(out, at, "grammar lesson", k.grammar, grammarIds);
            missing(out, at, "word group", k.topics, topicIds);
            missing(out, at, "conversation", k.dialogues, dialogueIds);
            missing(out, at, "story", k.stories, storyTitles);
        }
        return out;
    }

    private static void missing(List<String> out, String at, String what, List<String> ids, Set<String> known) {
        if (known == null) return;
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            if (!known.contains(id)) out.add(at + "no " + what + " \"" + id + "\" in the app");
            if (!seen.add(id)) out.add(at + "the " + what + " \"" + id + "\" is named twice");
        }
    }

    /** A Lektion being read. */
    private static final class Builder {
        int number, line;
        String title, subjectFa, subjectEn;
        final List<String> grammar = new ArrayList<>(), topics = new ArrayList<>(), dialogues = new ArrayList<>(),
                stories = new ArrayList<>();
        final List<Word> words = new ArrayList<>();
        final List<Prompt> writing = new ArrayList<>();
        final Set<String> keys = new HashSet<>();
        final List<String> errors = new ArrayList<>();

        static Builder of(String head, int line) {
            Builder b = new Builder();
            b.line = line;
            String[] c = head.split("\\|", -1);
            if (c.length != 4) {
                b.bad("line " + line + ": a Lektion starts with == number | German title | Persian subject | English subject");
                return b;
            }
            try {
                b.number = Integer.parseInt(c[0].trim());
            } catch (NumberFormatException e) {
                b.number = 0;
            }
            if (b.number <= 0) b.bad("line " + line + ": the number is 1, 2, 3 …");
            b.title = c[1].trim();
            b.subjectFa = c[2].trim();
            b.subjectEn = c[3].trim();
            if (b.title.isEmpty() || b.subjectFa.isEmpty() || b.subjectEn.isEmpty()) {
                b.bad("line " + line + ": the title and both subjects are needed");
            }
            return b;
        }

        void bad(String e) {
            errors.add(e);
        }

        /** A list line: items split by {@code sep}, each matching {@code pattern} (null: any), "@" taken off if allowed. */
        void list(String key, String value, String sep, String pattern, boolean at, List<String> into, int line) {
            if (!keys.add(key)) {
                bad("line " + line + ": " + key + " is given twice");
                return;
            }
            if (value.isEmpty()) return;
            for (String part : value.split(java.util.regex.Pattern.quote(sep), -1)) {
                String id = part.trim();
                if (at && id.startsWith("@")) id = id.substring(1).trim();
                if (id.isEmpty() || (pattern != null && !id.matches(pattern))) {
                    bad("line " + line + ": a bad entry in " + key + ": \"" + part.trim() + "\"");
                    return;
                }
                into.add(id);
            }
        }

        void finish(Result r) {
            for (Lektion k : r.lektionen) {
                if (k.number == number) bad("line " + line + ": Lektion " + number + " is there twice");
            }
            if (!errors.isEmpty()) {
                r.errors.addAll(errors);
                return;
            }
            r.lektionen.add(new Lektion(number, title, subjectFa, subjectEn, grammar, topics, dialogues, stories, words, writing));
        }
    }
}
