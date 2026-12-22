package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Writing tasks of the kind written in exams (an email to a friend, a formal letter, an opinion in a discussion, a
 * short note), in German and English, A1 to B2 (the German A1 tasks follow the class course "My class"), with the
 * points to write about, useful phrases and a model text. The tasks are our own, written for the app; none copies a
 * real exam's question. Pure Java.
 *
 * <p>Format of {@code writing.txt} (one task after another):
 * <pre>
 * # id | lang | level | kind | minutes | min words | English title | Persian title
 * &gt; the situation, in the language of the task (several lines make paragraphs)
 * - a point to write about&lt;TAB&gt;the same in Persian&lt;TAB&gt;cues that show it is there (separated by |); each a word, a
 *   phrase, or several that must stand in one sentence: (wohnen|leben) + in, see WritingCheck
 * + a useful phrase&lt;TAB&gt;Persian&lt;TAB&gt;English
 * = the model text (one line each; an empty "=" line between paragraphs)
 * </pre>
 * {@code kind} is {@code informal}, {@code formal}, {@code opinion} or {@code message}. Lines starting with
 * {@code //} and empty lines are left out. A line that does not fit is reported with its number
 * ({@link Result#errors}), and the task it belongs to is left out, so a mistake in the file shows in the tests
 * and never as a half task on the screen.
 */
final class WritingTasks {
    private WritingTasks() {
    }

    static final String INFORMAL = "informal", FORMAL = "formal", OPINION = "opinion", MESSAGE = "message";
    static final List<String> KINDS = Collections.unmodifiableList(Arrays.asList(INFORMAL, FORMAL, OPINION, MESSAGE));
    /** Limits a task's numbers stay within (a slip of a digit would show a task nobody can do). */
    static final int MAX_MINUTES = 120, MAX_WORDS = 1000;
    static final List<String> LEVELS = Collections.unmodifiableList(Arrays.asList("A1", "A2", "B1", "B2"));

    /** Something the text should say, and the words that probably show it does. */
    static final class Point {
        final String text, fa;
        final List<String> cues;

        Point(String text, String fa, List<String> cues) {
            this.text = text;
            this.fa = fa;
            this.cues = Collections.unmodifiableList(cues);
        }
    }

    /** A ready phrase for such a text (Redemittel), with its Persian and English. */
    static final class Phrase {
        final String text, fa, en;

        Phrase(String text, String fa, String en) {
            this.text = text;
            this.fa = fa;
            this.en = en;
        }
    }

    static final class Task {
        final String id, level, kind, title, titleFa, situation, model;
        final Lang lang;
        final int minutes, minWords;
        final List<Point> points;
        final List<Phrase> phrases;

        Task(String id, Lang lang, String level, String kind, int minutes, int minWords, String title, String titleFa,
             String situation, List<Point> points, List<Phrase> phrases, String model) {
            this.id = id;
            this.lang = lang;
            this.level = level;
            this.kind = kind;
            this.minutes = minutes;
            this.minWords = minWords;
            this.title = title;
            this.titleFa = titleFa;
            this.situation = situation;
            this.points = Collections.unmodifiableList(points);
            this.phrases = Collections.unmodifiableList(phrases);
            this.model = model;
        }

        /** The most words the text should have: half as many again as the least (exams count both ways). */
        int maxWords() {
            return minWords + (minWords + 1) / 2;
        }
    }

    /** The tasks read, and what did not fit ("line 12: ..."). */
    static final class Result {
        final List<Task> tasks = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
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
        for (int n = 0; n < lines.size(); n++) {
            String raw = lines.get(n);
            int line = n + 1;
            if (n == 0 && raw.startsWith("\uFEFF")) raw = raw.substring(1);
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("//")) continue;
            char kind = l.charAt(0);
            String rest = l.substring(1).trim();
            if (kind == '#') {
                if (b != null) b.finish(r);
                b = Builder.of(rest, line, r);
                continue;
            }
            if (b == null) {
                r.errors.add("line " + line + ": text before the first task");
                continue;
            }
            switch (kind) {
                case '>':
                    b.situation.add(rest);
                    break;
                case '=':
                    b.model.add(rest);                 // an empty one is a paragraph break
                    break;
                case '-': {
                    String[] c = rest.split("\t");
                    List<String> cues = new ArrayList<>();
                    if (c.length >= 3) for (String q : c[2].split("\\|(?![^(]*\\))")) if (!q.trim().isEmpty()) cues.add(q.trim());
                    if (c.length < 3 || c[0].trim().isEmpty() || c[1].trim().isEmpty() || cues.isEmpty()) {
                        b.bad("line " + line + ": a point needs its text, its Persian and cue words");
                    } else {
                        b.points.add(new Point(c[0].trim(), c[1].trim(), cues));
                    }
                    break;
                }
                case '+': {
                    String[] c = rest.split("\t");
                    if (c.length < 3 || c[0].trim().isEmpty() || c[1].trim().isEmpty() || c[2].trim().isEmpty()) {
                        b.bad("line " + line + ": a phrase needs its text, its Persian and its English");
                    } else {
                        b.phrases.add(new Phrase(c[0].trim(), c[1].trim(), c[2].trim()));
                    }
                    break;
                }
                default:
                    b.bad("line " + line + ": unknown line (starts with '" + kind + "')");
            }
        }
        if (b != null) b.finish(r);
        return r;
    }

    /** A task being read. */
    private static final class Builder {
        String id, level, kind, title, titleFa;
        Lang lang;
        int minutes, minWords, line;
        final List<String> situation = new ArrayList<>(), model = new ArrayList<>();
        final List<Point> points = new ArrayList<>();
        final List<Phrase> phrases = new ArrayList<>();
        final List<String> errors = new ArrayList<>();

        static Builder of(String head, int line, Result r) {
            Builder b = new Builder();
            b.line = line;
            String[] c = head.split("\\|", -1);
            if (c.length != 8) {
                b.bad("line " + line + ": a task's first line has 8 parts separated by |");
                return b;
            }
            for (int i = 0; i < c.length; i++) c[i] = c[i].trim();
            b.id = c[0];
            b.lang = Lang.of(c[1]);
            b.level = c[2].toUpperCase(Locale.ROOT);
            b.kind = c[3].toLowerCase(Locale.ROOT);
            b.title = c[6];
            b.titleFa = c[7];
            try {
                b.minutes = Integer.parseInt(c[4]);
                b.minWords = Integer.parseInt(c[5]);
            } catch (NumberFormatException e) {
                b.bad("line " + line + ": minutes and words are numbers");
            }
            if (!b.id.matches("[a-z0-9_-]+")) b.bad("line " + line + ": the id is lower-case letters, digits, - and _");
            if (b.lang != Lang.DE && b.lang != Lang.EN) b.bad("line " + line + ": the language is de or en");
            if (!LEVELS.contains(b.level)) b.bad("line " + line + ": the level is A1, A2, B1 or B2");
            if (!KINDS.contains(b.kind)) b.bad("line " + line + ": the kind is informal, formal, opinion or message");
            if (b.title.isEmpty() || b.titleFa.isEmpty()) b.bad("line " + line + ": both titles are needed");
            if (b.minutes <= 0 || b.minWords <= 0) b.bad("line " + line + ": minutes and words are more than 0");
            if (b.minutes > MAX_MINUTES || b.minWords > MAX_WORDS) {
                b.bad("line " + line + ": at most " + MAX_MINUTES + " minutes and " + MAX_WORDS + " words");
            }
            return b;
        }

        void bad(String e) {
            errors.add(e);
        }

        void finish(Result r) {
            // the same id twice: the drafts and progress of one would show on the other; the first one is kept
            for (Task t : r.tasks) if (t.id.equals(id)) bad("line " + line + ": the id " + id + " is used twice");
            if (String.join("", situation).trim().isEmpty()) bad("line " + line + ": the task has no situation (>)");
            if (points.isEmpty()) bad("line " + line + ": the task has no points (-)");
            if (phrases.isEmpty()) bad("line " + line + ": the task has no phrases (+)");
            if (String.join("", model).trim().isEmpty()) bad("line " + line + ": the task has no model text (=)");
            if (!errors.isEmpty()) {
                r.errors.addAll(errors);
                return;
            }
            r.tasks.add(new Task(id, lang, level, kind, minutes, minWords, title, titleFa, String.join("\n", situation),
                    points, phrases, paragraphs(model)));
        }
    }

    /** The model's lines as text: lines of one paragraph on their own lines, an empty "=" a blank line. */
    private static String paragraphs(List<String> lines) {
        StringBuilder b = new StringBuilder();
        for (String l : lines) {
            if (b.length() > 0) b.append('\n');
            b.append(l);
        }
        return b.toString().replaceAll("\n{3,}", "\n\n").trim();
    }

    /** The tasks in {@code lang}, by level (A1 first) and then in the file's order. */
    static List<Task> of(List<Task> all, Lang lang) {
        List<Task> out = new ArrayList<>();
        for (String level : LEVELS) for (Task t : all) if (t.lang == lang && t.level.equals(level)) out.add(t);
        return out;
    }
}
