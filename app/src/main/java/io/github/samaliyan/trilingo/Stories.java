package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Graded stories (A1 … B2) in the language being learned, sentence by sentence with a Persian and a third
 * language's translation; their sentences are also the material of the sentence drills (word order,
 * listening). Pure Java.
 * <p>
 * Format of {@code stories_de.txt} / {@code stories_en.txt}: a story starts with
 * {@code # Title | level | Persian title | other title [| series | episode]}, then its key words
 * ({@code * word<TAB>Persian<TAB>other}), then one sentence a line:
 * {@code sentence<TAB>Persian<TAB>other language} (English for German stories, German for English ones).
 * An empty line starts a paragraph, {@code ==} the story's next part. Comprehension questions after a part's
 * sentences: {@code ? question<TAB>right answer<TAB>wrong<TAB>wrong}. A series is named once:
 * {@code @series Name | Persian | other}. Lines starting with {@code //} are comments.
 */
final class Stories {
    /** One sentence of a story with its translations. */
    static final class Line {
        final String text, fa, other;
        /** Whether a paragraph starts with this sentence, and the part of the story it belongs to (0 first). */
        final boolean paragraph;
        final int part;

        Line(String text, String fa, String other) {
            this(text, fa, other, false, 0);
        }

        Line(String text, String fa, String other, boolean paragraph, int part) {
            this.text = text;
            this.fa = fa;
            this.other = other;
            this.paragraph = paragraph;
            this.part = part;
        }

        /** The translation in {@code explain}: Persian, else the third language ({@link Lang#translation} says which). */
        String meaning(Lang explain) {
            return explain == Lang.FA || other.isEmpty() ? fa : other;
        }

        int words() {
            return Stories.words(text).size();
        }
    }

    /** A question on the story: the right answer is the first of {@code answers}. */
    static final class Question {
        final String question;
        final List<String> answers;
        /** The part of the story it asks about (it comes at that part's end). */
        final int part;

        Question(String question, List<String> answers) {
            this(question, answers, 0);
        }

        Question(String question, List<String> answers, int part) {
            this.question = question;
            this.answers = Collections.unmodifiableList(answers);
            this.part = part;
        }
    }

    /** A word the story needs, shown before it with its meaning. */
    static final class Keyword {
        final String word, fa, other;

        Keyword(String word, String fa, String other) {
            this.word = word;
            this.fa = fa;
            this.other = other;
        }

        String meaning(Lang explain) {
            return explain == Lang.FA || other.isEmpty() ? fa : other;
        }
    }

    /** Stories told one after another with the same people ("Neu in Berlin", episodes 1 to 6). */
    static final class Series {
        final String name, fa, other;

        Series(String name, String fa, String other) {
            this.name = name;
            this.fa = fa;
            this.other = other;
        }

        String title(Lang explain) {
            return explain == Lang.FA || other.isEmpty() ? fa : other;
        }
    }

    static final class Story {
        final String title, level, titleFa, titleOther;
        final List<Line> lines;
        final List<Question> questions;
        final List<Keyword> keywords;
        /** The series it belongs to (null when none) and its episode in it (1 first). */
        final Series series;
        final int episode;
        /** How many parts the story has (1 for a short one). */
        final int parts;

        Story(String title, String level, String titleFa, String titleOther, List<Line> lines, List<Question> questions) {
            this(title, level, titleFa, titleOther, lines, questions, Collections.emptyList(), null, 0);
        }

        Story(String title, String level, String titleFa, String titleOther, List<Line> lines, List<Question> questions,
              List<Keyword> keywords, Series series, int episode) {
            this.title = title;
            this.level = level;
            this.titleFa = titleFa;
            this.titleOther = titleOther;
            this.lines = Collections.unmodifiableList(lines);
            this.questions = Collections.unmodifiableList(questions);
            this.keywords = Collections.unmodifiableList(keywords);
            this.series = series;
            this.episode = series == null ? 0 : episode;
            int p = 0;
            for (Line l : lines) p = Math.max(p, l.part);
            this.parts = p + 1;
        }

        /** The words of the story (for its length and reading time). */
        int words() {
            int n = 0;
            for (Line l : lines) n += l.words();
            return n;
        }

        /** About how long it takes to read, in minutes (a learner reads about 100 words a minute), at least 1. */
        int minutes() {
            return Math.max(1, Math.round(words() / 100f));
        }

        /** The index of the first sentence of {@code part}, or the number of sentences after the last part. */
        int partStart(int part) {
            for (int i = 0; i < lines.size(); i++) if (lines.get(i).part >= part) return i;
            return lines.size();
        }

        /** The indices of the questions on {@code part}. */
        List<Integer> questionsOf(int part) {
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < questions.size(); i++) if (questions.get(i).part == part) out.add(i);
            return out;
        }

        /** The first part with a question not answered yet ({@code answers}: -1), or the first one when there is none. */
        int openPart(int[] answers) {
            int first = -1;
            for (int i = 0; i < questions.size() && i < answers.length; i++)
                if (answers[i] < 0 && (first < 0 || questions.get(i).part < first)) first = questions.get(i).part;
            return Math.max(0, first);
        }

        /** A stable name for remembering that the story was read. */
        String key() {
            // the same key whichever apostrophe the title is written with (progress saved before stays)
            return level + ":" + title.replace('\u2019', '\'');
        }

        String title(Lang explain) {
            return explain == Lang.FA || titleOther.isEmpty() ? titleFa : titleOther;
        }

        /** The whole text, sentences one after another. */
        String text() {
            StringBuilder b = new StringBuilder();
            for (Line l : lines) b.append(b.length() == 0 ? "" : " ").append(l.text);
            return b.toString();
        }
    }

    private Stories() {
    }

    static List<Story> read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) lines.add(l);
        }
        return parse(lines);
    }

    /** Stories from the file's lines; a damaged line (no Persian) is left out, a story without sentences too. */
    static List<Story> parse(List<String> lines) {
        java.util.Map<String, Series> series = new java.util.HashMap<>();
        for (String raw : lines) {
            String l = raw.trim();
            if (!l.startsWith("@series")) continue;
            String[] c = l.substring(7).split("\\|");
            String name = c[0].trim();
            if (!name.isEmpty()) series.put(name, new Series(name, c.length > 1 ? c[1].trim() : name, c.length > 2 ? c[2].trim() : ""));
        }
        List<Story> out = new ArrayList<>();
        Builder b = null;
        for (String raw : lines) {
            String l = raw.trim();
            if (l.startsWith("//") || l.startsWith("@")) continue;
            if (l.isEmpty()) {
                if (b != null) b.newParagraph = true;
                continue;
            }
            if (l.startsWith("#")) {
                if (b != null) b.add(out);
                b = new Builder(l.substring(1).split("\\|"), series);
                continue;
            }
            if (b == null) continue;
            if (l.equals("==")) {
                // a part needs sentences of its own: "==" before any sentence of the part is left out
                if (!b.body.isEmpty() && b.body.get(b.body.size() - 1).part == b.part) b.part++;
                b.newParagraph = true;
                continue;
            }
            if (l.startsWith("?")) {
                String[] q = l.substring(1).split("\t");
                List<String> answers = new ArrayList<>();
                for (int i = 1; i < q.length; i++) if (!q[i].trim().isEmpty()) answers.add(q[i].trim());
                if (!q[0].trim().isEmpty() && answers.size() >= 2) {
                    // a question asks about the last part with sentences
                    int part = b.body.isEmpty() ? 0 : b.body.get(b.body.size() - 1).part;
                    b.questions.add(new Question(q[0].trim(), answers, part));
                }
                continue;
            }
            if (l.startsWith("*")) {
                String[] c = l.substring(1).split("\t");
                if (c.length >= 2 && !c[0].trim().isEmpty() && !c[1].trim().isEmpty())
                    b.keywords.add(new Keyword(c[0].trim(), c[1].trim(), c.length > 2 ? c[2].trim() : ""));
                continue;
            }
            String[] c = l.split("\t");
            if (c.length < 2 || c[0].trim().isEmpty() || c[1].trim().isEmpty()) continue;
            b.body.add(new Line(c[0].trim(), c[1].trim(), c.length > 2 ? c[2].trim() : "", b.body.isEmpty() || b.newParagraph, b.part));
            b.newParagraph = false;
        }
        if (b != null) b.add(out);
        return out;
    }

    /** A story being read from the file. */
    private static final class Builder {
        final String[] head;
        final java.util.Map<String, Series> series;
        final List<Line> body = new ArrayList<>();
        final List<Question> questions = new ArrayList<>();
        final List<Keyword> keywords = new ArrayList<>();
        int part;
        boolean newParagraph = true;

        Builder(String[] head, java.util.Map<String, Series> series) {
            this.head = head;
            this.series = series;
        }

        void add(List<Story> out) {
            if (body.isEmpty()) return;
            String title = head[0].trim();
            String level = head.length > 1 ? head[1].trim().toUpperCase(Locale.ROOT) : "A1";
            if (!level.matches("[ABC][12]")) level = "A1";
            Series s = null;
            int episode = 0;
            if (head.length > 5) {
                String name = head[4].trim();
                try {
                    episode = Integer.parseInt(head[5].trim());
                } catch (NumberFormatException e) {
                    episode = 0;
                }
                if (!name.isEmpty() && episode > 0) s = series.containsKey(name) ? series.get(name) : new Series(name, name, "");
            }
            out.add(new Story(title, level, head.length > 2 ? head[2].trim() : title, head.length > 3 ? head[3].trim() : "", body,
                    questions, keywords, s, episode));
        }
    }

    /** Stories up to {@code level} (the learner's), easiest first; all of them when none is that easy. */
    static List<Story> upTo(List<Story> all, String level) {
        List<Story> out = new ArrayList<>();
        for (Story s : all) if (s.level.compareTo(level == null ? "B2" : level) <= 0) out.add(s);
        if (out.isEmpty()) out.addAll(all);
        Collections.sort(out, (a, b) -> a.level.compareTo(b.level));
        return out;
    }

    /**
     * The levels of {@code all} in the order a list shows them: the learner's own ("B1") first, then the harder ones,
     * then the easier ones from the nearest down. Without texts of the learner's level the nearest easier one is first (a
     * C1 learner starts at B2).
     */
    static List<String> levelsFor(java.util.Collection<String> all, String mine) {
        java.util.TreeSet<String> have = new java.util.TreeSet<>(all);
        if (have.isEmpty()) return new ArrayList<>();
        String own = mine == null ? null : have.floor(mine);
        if (own == null) own = have.first();
        List<String> out = new ArrayList<>(have.tailSet(own, true));
        out.addAll(have.headSet(own, false).descendingSet());
        return out;
    }

    /**
     * The level a series is listed at, of {@code order} ({@link #levelsFor}): the learner's own when the series has
     * episodes of it or was begun and not finished, else its hardest one below it or its easiest one above.
     */
    static String seriesLevel(List<Story> episodes, List<String> order, java.util.function.Predicate<Story> read) {
        String own = order.get(0), low = episodes.get(0).level, high = episodes.get(episodes.size() - 1).level;
        int done = 0;
        for (Story s : episodes) if (read.test(s)) done++;
        if (done > 0 && done < episodes.size() || low.compareTo(own) <= 0 && high.compareTo(own) >= 0) return own;
        return high.compareTo(own) < 0 ? high : low;
    }

    /**
     * The order the {@code n} answers of question {@code qi} are shown in (0 is the right one). The right one stands in
     * another place in each of {@code n} questions one after the other, and in another place than the last time the story
     * was read ({@code round}: how often its questions were answered already): who remembers the place has not read it.
     */
    static List<Integer> order(String key, int round, int qi, int n) {
        List<Integer> places = new ArrayList<>(), wrong = new ArrayList<>(), out = new ArrayList<>();
        if (n <= 0) return out;
        for (int i = 0; i < n; i++) places.add(i);
        for (int i = 1; i < n; i++) wrong.add(i);
        Collections.shuffle(places, new java.util.Random(mix(key.hashCode() * 31L + qi / n)));
        Collections.shuffle(wrong, new java.util.Random(mix((key.hashCode() * 31L + qi) * 31L + round)));
        out.addAll(wrong);
        out.add((places.get(qi % n) + Math.max(0, round)) % n, 0);
        return out;
    }

    /** Spreads a number over all its bits: java.util.Random gives nearly the same first numbers for 7 and 8. */
    private static long mix(long x) {
        x = (x ^ x >>> 33) * 0xff51afd7ed558ccdL;
        x = (x ^ x >>> 33) * 0xc4ceb9fe1a85ec53L;
        return x ^ x >>> 33;
    }

    /** The series of {@code all}, in the order their first episodes come, with their episodes in order. */
    static java.util.LinkedHashMap<Series, List<Story>> series(List<Story> all) {
        java.util.LinkedHashMap<Series, List<Story>> out = new java.util.LinkedHashMap<>();
        for (Story s : all) if (s.series != null) out.computeIfAbsent(s.series, k -> new ArrayList<>()).add(s);
        for (List<Story> eps : out.values()) Collections.sort(eps, (a, b) -> Integer.compare(a.episode, b.episode));
        return out;
    }

    /** The sentences of the stories up to a level with {@code min} to {@code max} words, for the drills. */
    static List<Line> sentences(List<Story> all, String level, int min, int max) {
        List<Line> out = new ArrayList<>();
        for (Story s : upTo(all, level))
            for (Line l : s.lines) {
                int n = l.words();
                if (n >= min && n <= max) out.add(l);
            }
        return out;
    }

    private static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /** The words of a sentence as they stand (letters, digits, apostrophes and hyphens inside a word). */
    static List<String> words(String sentence) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = WORD.matcher(sentence);
        while (m.find()) out.add(m.group());
        return out;
    }

    /** The key of a story's key word in {@link KeyWords}: "die Anmeldung" → anmeldung, "sich melden" → melden, "die Beweise (Pl.)" → beweise. */
    static String glossaryKey(String keyword) {
        String k = keyword.replaceAll("\\s*\\([^)]*\\)", "").trim().toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[.,!?;:]", "");
        k = k.replaceFirst("^(der|die|das|the|a|an|to|sich|ein|eine)\\s+", "");
        return k.trim();
    }
}
