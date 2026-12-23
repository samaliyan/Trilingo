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
 * Everyday conversations between two people (at the doctor's, at the bank, a flat viewing …), each line in
 * German, English and Persian, so one file serves both languages a learner can learn. The learner listens to a
 * conversation or takes one of its two roles. Pure Java.
 * <p>
 * Format of {@code dialogues.txt}:
 * <pre>
 * ## id | level | English name | Persian name | situation in phrases.txt (English name, may be empty) | words
 * &#64;A Patient | بیمار
 * &#64;B Receptionist | منشی
 * A&lt;TAB&gt;German&lt;TAB&gt;English&lt;TAB&gt;Persian
 * B&lt;TAB&gt;…
 * </pre>
 * The words (optional) are those a learner may look for it with ("Apotheke, chemist, دارو"). Lines starting with
 * {@code //} are comments. A conversation with a bad line is left out (and reported), so a
 * slip in the file costs that conversation, not the screen.
 */
final class Dialogues {
    static final String A = "A", B = "B";
    static final List<String> LEVELS = Collections.unmodifiableList(Arrays.asList("A1", "A2", "B1"));
    /** Lines a conversation has: enough to be one, few enough to play in a few minutes. */
    static final int MIN_TURNS = 8, MAX_TURNS = 24;

    /** One line of a conversation: who says it, in each language. */
    static final class Turn {
        final String role, de, en, fa;

        Turn(String role, String de, String en, String fa) {
            this.role = role;
            this.de = de;
            this.en = en;
            this.fa = fa;
        }

        String in(Lang l) {
            return l == Lang.DE ? de : l == Lang.EN ? en : fa;
        }

        /** The line as a story sentence in {@code learning}: Persian and the third language as its meanings. */
        Stories.Line asLine(Lang learning) {
            return new Stories.Line(in(learning), fa, learning == Lang.DE ? en : de);
        }
    }

    /** A role: its name in English and Persian ("Patient", "بیمار"). */
    static final class Role {
        final String name, nameFa;

        Role(String name, String nameFa) {
            this.name = name;
            this.nameFa = nameFa;
        }
    }

    static final class Dialogue {
        final String id, level, name, nameFa;
        /** The English name of the situation in phrases.txt on the same subject ("" none). */
        final String situation;
        /** Other words to look for it with ("" none). */
        final String words;
        final Role a, b;
        final List<Turn> turns;
        /** For the search ({@link Phrases#talks}), made once: its names and words, then each line in the three languages. */
        volatile String[] folded;

        Dialogue(String id, String level, String name, String nameFa, String situation, String words, Role a, Role b, List<Turn> turns) {
            this.id = id;
            this.level = level;
            this.name = name;
            this.nameFa = nameFa;
            this.situation = situation;
            this.words = words;
            this.a = a;
            this.b = b;
            this.turns = Collections.unmodifiableList(turns);
        }

        Role role(String r) {
            return A.equals(r) ? a : b;
        }

        /** The indexes of the lines {@code role} says, in order. */
        List<Integer> turns(String role) {
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < turns.size(); i++) if (turns.get(i).role.equals(role)) out.add(i);
            return out;
        }
    }

    /** The conversations read and what was wrong ("line N: …"). */
    static final class Result {
        final List<Dialogue> dialogues = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
    }

    private Dialogues() {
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
            String l = raw.replace("\uFEFF", "");
            if (l.endsWith("\r")) l = l.substring(0, l.length() - 1);
            if (l.trim().isEmpty() || l.trim().startsWith("//")) continue;
            if (l.startsWith("##")) {
                if (b != null) b.finish(r);
                b = Builder.of(l.substring(2), line);
                continue;
            }
            if (b == null) {
                r.errors.add("line " + line + ": text before the first conversation");
                continue;
            }
            if (l.startsWith("@")) {
                String[] c = l.substring(1).split("\\|", -1);
                String who = c[0].length() > 0 ? c[0].substring(0, 1) : "";
                String name = c[0].length() > 1 ? c[0].substring(1).trim() : "";
                if (c.length != 2 || !(who.equals(A) || who.equals(B)) || name.isEmpty() || c[1].trim().isEmpty()) {
                    b.bad("line " + line + ": a role is @A English name | Persian name");
                } else if ((who.equals(A) ? b.a : b.b) != null) {
                    b.bad("line " + line + ": the role " + who + " is named twice");
                } else if (who.equals(A)) {
                    b.a = new Role(name, c[1].trim());
                } else {
                    b.b = new Role(name, c[1].trim());
                }
                continue;
            }
            String[] c = l.split("\t", -1);
            String who = c[0].trim();
            if (c.length != 4 || !(who.equals(A) || who.equals(B))
                    || c[1].trim().isEmpty() || c[2].trim().isEmpty() || c[3].trim().isEmpty()) {
                b.bad("line " + line + ": a line is A or B, then German, English and Persian, separated by tabs");
                continue;
            }
            b.turns.add(new Turn(who, c[1].trim(), c[2].trim(), c[3].trim()));
        }
        if (b != null) b.finish(r);
        return r;
    }

    /** The conversations of {@code level} and below first, then the others (each group in the file's order). */
    static List<Dialogue> forLevel(List<Dialogue> all, String level) {
        int top = LEVELS.indexOf(level);
        List<Dialogue> mine = new ArrayList<>(), more = new ArrayList<>();
        for (Dialogue d : all) (top < 0 || LEVELS.indexOf(d.level) <= top ? mine : more).add(d);
        mine.addAll(more);
        return mine;
    }

    /** The conversations on the subject of a situation of phrases.txt (by its English name). */
    static List<Dialogue> about(List<Dialogue> all, String situation) {
        List<Dialogue> out = new ArrayList<>();
        if (situation == null || situation.isEmpty()) return out;
        for (Dialogue d : all) if (d.situation.equalsIgnoreCase(situation)) out.add(d);
        return out;
    }

    /** The key a conversation gone through is kept under, beside the stories read ({@link Store#storiesRead}). */
    static String readKey(Lang l, String id) {
        return l.code + ":talk:" + id;
    }

    /** Every line of {@code all} as a sentence in {@code learning}, for the word of the day's example. */
    static List<Stories.Line> lines(List<Dialogue> all, Lang learning) {
        List<Stories.Line> out = new ArrayList<>();
        for (Dialogue d : all) for (Turn t : d.turns) out.add(t.asLine(learning));
        return out;
    }

    // ------------------------------------------------------------------ a role's scores

    /** In a role, a line's score when it was not tried yet, and when it was said without one ("I said it"). */
    static final int NONE = -1, SAID = -2;

    /** A line said without a score: a try scored before stays. */
    static int said(int score) {
        return score < 0 ? SAID : score;
    }

    /** "I said it right" after a try heard badly: it has no score then, but a good one from an earlier try stays. */
    static int saidRight(int score) {
        return score < Shadowing.GOOD ? SAID : score;
    }

    /** Whether any line of the role was said (Back asks before it is dropped). */
    static boolean begun(int[] scores) {
        for (int s : scores) if (s != NONE) return true;
        return false;
    }

    static Dialogue byId(List<Dialogue> all, String id) {
        for (Dialogue d : all) if (d.id.equals(id)) return d;
        return null;
    }

    /** A conversation being read. */
    private static final class Builder {
        String id, level, name, nameFa, situation, words = "";
        Role a, b;
        int line;
        final List<Turn> turns = new ArrayList<>();
        final List<String> errors = new ArrayList<>();

        static Builder of(String head, int line) {
            Builder b = new Builder();
            b.line = line;
            String[] c = head.split("\\|", -1);
            if (c.length != 5 && c.length != 6) {
                b.bad("line " + line + ": a conversation's first line is ## id | level | name | Persian name | situation | words (or without them)");
                return b;
            }
            b.id = c[0].trim();
            b.level = c[1].trim().toUpperCase(Locale.ROOT);
            b.name = c[2].trim();
            b.nameFa = c[3].trim();
            b.situation = c[4].trim();
            if (c.length > 5) b.words = c[5].trim();
            if (!b.id.matches("[a-z0-9_-]+")) b.bad("line " + line + ": the id is lower-case letters, digits, - and _");
            if (!LEVELS.contains(b.level)) b.bad("line " + line + ": the level is A1, A2 or B1");
            if (b.name.isEmpty() || b.nameFa.isEmpty()) b.bad("line " + line + ": both names are needed");
            return b;
        }

        void bad(String e) {
            errors.add(e);
        }

        void finish(Result r) {
            if (a == null || b == null) bad("line " + line + ": both roles (@A and @B) are needed");
            if (turns.size() < MIN_TURNS || turns.size() > MAX_TURNS) {
                bad("line " + line + ": a conversation has " + MIN_TURNS + " to " + MAX_TURNS + " lines, not " + turns.size());
            }
            int as = 0;
            for (Turn t : turns) if (t.role.equals(A)) as++;
            if (as == 0 || as == turns.size()) bad("line " + line + ": both roles speak");
            for (Dialogue d : r.dialogues) if (d.id.equals(id)) bad("line " + line + ": the id " + id + " is used twice");
            if (!errors.isEmpty()) {
                r.errors.addAll(errors);
                return;
            }
            r.dialogues.add(new Dialogue(id, level, name, nameFa, situation, words, a, b, turns));
        }
    }
}
