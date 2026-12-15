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
 * Short graded stories (A1 … B1) in the language being learned, sentence by sentence with a Persian and a third
 * language's translation; their sentences are also the material of the sentence drills (word order,
 * listening). Pure Java.
 * <p>
 * Format of {@code stories_de.txt} / {@code stories_en.txt}: a story starts with
 * {@code # Title | level | Persian title | other title}, then one sentence a line:
 * {@code sentence<TAB>Persian<TAB>other language} (English for German stories, German for English ones).
 * A comprehension question after the sentences: {@code ? question<TAB>right answer<TAB>wrong<TAB>wrong}.
 * Lines starting with {@code //} are comments.
 */
final class Stories {
    /** One sentence of a story with its translations. */
    static final class Line {
        final String text, fa, other;

        Line(String text, String fa, String other) {
            this.text = text;
            this.fa = fa;
            this.other = other;
        }

        /** The translation in {@code explain} (Persian, else the third language). */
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

        Question(String question, List<String> answers) {
            this.question = question;
            this.answers = Collections.unmodifiableList(answers);
        }
    }

    static final class Story {
        final String title, level, titleFa, titleOther;
        final List<Line> lines;
        final List<Question> questions;

        Story(String title, String level, String titleFa, String titleOther, List<Line> lines, List<Question> questions) {
            this.title = title;
            this.level = level;
            this.titleFa = titleFa;
            this.titleOther = titleOther;
            this.lines = Collections.unmodifiableList(lines);
            this.questions = Collections.unmodifiableList(questions);
        }

        /** A stable name for remembering that the story was read. */
        String key() {
            return level + ":" + title;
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
        List<Story> out = new ArrayList<>();
        String[] head = null;
        List<Line> body = new ArrayList<>();
        List<Question> questions = new ArrayList<>();
        for (String raw : lines) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("//")) continue;
            if (l.startsWith("#")) {
                add(out, head, body, questions);
                head = l.substring(1).split("\\|");
                body = new ArrayList<>();
                questions = new ArrayList<>();
                continue;
            }
            if (l.startsWith("?")) {
                String[] q = l.substring(1).split("\t");
                List<String> answers = new ArrayList<>();
                for (int i = 1; i < q.length; i++) if (!q[i].trim().isEmpty()) answers.add(q[i].trim());
                if (head != null && !q[0].trim().isEmpty() && answers.size() >= 2) questions.add(new Question(q[0].trim(), answers));
                continue;
            }
            String[] c = l.split("\t");
            if (head == null || c.length < 2 || c[0].trim().isEmpty() || c[1].trim().isEmpty()) continue;
            body.add(new Line(c[0].trim(), c[1].trim(), c.length > 2 ? c[2].trim() : ""));
        }
        add(out, head, body, questions);
        return out;
    }

    private static void add(List<Story> out, String[] head, List<Line> body, List<Question> questions) {
        if (head == null || body.isEmpty()) return;
        String title = head[0].trim();
        String level = head.length > 1 ? head[1].trim().toUpperCase(Locale.ROOT) : "A1";
        if (!level.matches("[ABC][12]")) level = "A1";
        out.add(new Story(title, level, head.length > 2 ? head[2].trim() : title, head.length > 3 ? head[3].trim() : "", body,
                questions));
    }

    /** Stories up to {@code level} (the learner's), easiest first; all of them when none is that easy. */
    static List<Story> upTo(List<Story> all, String level) {
        List<Story> out = new ArrayList<>();
        for (Story s : all) if (s.level.compareTo(level == null ? "B1" : level) <= 0) out.add(s);
        if (out.isEmpty()) out.addAll(all);
        Collections.sort(out, (a, b) -> a.level.compareTo(b.level));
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

    /** The words of a sentence as they stand (letters, digits, apostrophes and hyphens inside a word). */
    static List<String> words(String sentence) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*").matcher(sentence);
        while (m.find()) out.add(m.group());
        return out;
    }
}
