package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Writing practice (1.78): the task file's format, the content itself (every model text passes the app's own
 * checks and covers its points), word counting, the form checks, and the drafts in a backup.
 * <p>
 * Run with a file name to check only that file's tasks (for writing new content):
 * {@code java ... WritingTest path/to/tasks.txt}.
 */
public class WritingTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String A = "app/src/main/assets/";
    static LearnerCheck.Words de;

    public static void main(String[] args) throws IOException {
        Dict dict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        de = LearnerCheck.words(dict, Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        if (args.length > 0) {
            // only a file of new tasks: each problem on a line
            List<String> p = problems(Files.readAllLines(Paths.get(args[0]), StandardCharsets.UTF_8));
            for (String x : p) System.out.println(x);
            System.out.println(p.isEmpty() ? "OK: no problems" : p.size() + " problems");
            return;
        }
        parser();
        counting();
        englishPerSentence();
        chunks();
        checkerFixes();
        reviewFixes();
        form();
        points();
        drafts();
        content();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ content

    /** Everything wrong with a file of tasks: format, the app's own checks of each model, points, form, length. */
    static List<String> problems(List<String> lines) {
        List<String> out = new ArrayList<>();
        WritingTasks.Result r = WritingTasks.parse(lines);
        out.addAll(r.errors);
        for (WritingTasks.Task t : r.tasks) {
            for (Exercises.Issue i : LearnerCheck.check(t.model, t.lang, t.lang == Lang.DE ? de : null)) {
                int a = Math.max(0, i.offset), e = Math.min(t.model.length(), i.offset + i.length);
                out.add(t.id + ": the app's check marks \"" + t.model.substring(a, Math.max(a, e)) + "\": " + i.message
                        + (i.replacements.isEmpty() ? "" : " → " + i.replacements));
            }
            boolean[] c = WritingCheck.covered(t, t.model);
            for (int k = 0; k < c.length; k++) {
                if (!c[k]) out.add(t.id + ": the model has no cue word of the point \"" + t.points.get(k).text + "\" "
                        + t.points.get(k).cues);
            }
            for (WritingCheck.Check f : WritingCheck.form(t, t.model)) {
                if (!f.ok) out.add(t.id + ": the model fails the " + f.what + " check (" + f.hint + ")");
            }
            // each point's cues must not all be found in the bare situation: a text that only copies it would pass
            boolean[] fromSituation = WritingCheck.covered(t, t.situation);
            int copied = 0;
            for (boolean b : fromSituation) if (b) copied++;
            if (copied == c.length) out.add(t.id + ": copying the situation alone covers every point (choose other cues)");
            if (t.points.size() < 3) out.add(t.id + ": fewer than 3 points");
            if (t.phrases.size() < 4) out.add(t.id + ": fewer than 4 phrases");
        }
        return out;
    }

    static void content() throws IOException {
        List<String> lines = Files.readAllLines(Paths.get(A + "writing.txt"), StandardCharsets.UTF_8);
        List<String> p = problems(lines);
        for (String x : p) System.out.println("content: " + x);
        eq(0, p.size(), "content problems");
        List<WritingTasks.Task> all = WritingTasks.parse(lines).tasks;
        // the plan: German 28 (A1 12, one for each Lektion of "My class": 5 messages, 5 informal, 2 formal; A2 4;
        // B1 8: 3 informal, 3 formal, 2 opinion; B2 4), English 10 (A2 3, B1 4, B2 3)
        eq(12, count(all, Lang.DE, "A1", null), "German A1");
        eq(5, count(all, Lang.DE, "A1", WritingTasks.MESSAGE), "German A1 messages");
        eq(5, count(all, Lang.DE, "A1", WritingTasks.INFORMAL), "German A1 informal");
        eq(2, count(all, Lang.DE, "A1", WritingTasks.FORMAL), "German A1 formal");
        eq(0, count(all, Lang.EN, "A1", null), "English A1: none");
        eq(4, count(all, Lang.DE, "A2", null), "German A2");
        eq(8, count(all, Lang.DE, "B1", null), "German B1");
        eq(3, count(all, Lang.DE, "B1", WritingTasks.INFORMAL), "German B1 informal");
        eq(3, count(all, Lang.DE, "B1", WritingTasks.FORMAL), "German B1 formal");
        eq(2, count(all, Lang.DE, "B1", WritingTasks.OPINION), "German B1 opinion");
        eq(4, count(all, Lang.DE, "B2", null), "German B2");
        eq(3, count(all, Lang.EN, "A2", null), "English A2");
        eq(4, count(all, Lang.EN, "B1", null), "English B1");
        eq(3, count(all, Lang.EN, "B2", null), "English B2");
        // no exam names in titles (our own tasks)
        for (WritingTasks.Task t : all) {
            ok(!(t.title + t.titleFa).matches("(?i).*(goethe|telc|ielts|cambridge|toefl|ösd|dtz).*"), t.id + ": no exam name in its title");
        }
        eq(38, WritingTasks.of(all, Lang.DE).size() + WritingTasks.of(all, Lang.EN).size(), "by language");
        ok(!WritingTasks.of(all, Lang.DE).isEmpty() && WritingTasks.of(all, Lang.DE).get(0).level.equals("A1"), "A1 first");
        ok(!WritingTasks.of(all, Lang.EN).isEmpty() && WritingTasks.of(all, Lang.EN).get(0).level.equals("A2"),
                "English: A2 first (no A1 tasks)");
        // the levels in order, in each language
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            List<WritingTasks.Task> by = WritingTasks.of(all, l);
            for (int i = 1; i < by.size(); i++) {
                ok(WritingTasks.LEVELS.indexOf(by.get(i - 1).level) <= WritingTasks.LEVELS.indexOf(by.get(i).level),
                        l + ": by level at " + by.get(i).id);
            }
        }
        // the A1 tasks of the class course: short, German, named de-a1-class-…, the course's order kept
        List<String> a1 = new ArrayList<>();
        for (WritingTasks.Task t : all) {
            if (!t.level.equals("A1")) continue;
            a1.add(t.id);
            ok(t.id.startsWith("de-a1-class-"), t.id + ": id starts with de-a1-class-");
            eq(Lang.DE, t.lang, t.id + ": German");
            ok(t.minutes <= 20, t.id + ": short (at most 20 minutes)");
            ok(t.minWords <= 40, t.id + ": short (at most 40 words)");
        }
        eq(Arrays.asList("de-a1-class-vorstellen", "de-a1-class-familie", "de-a1-class-einkaufen", "de-a1-class-tag",
                "de-a1-class-wochenende", "de-a1-class-wohnung", "de-a1-class-feier", "de-a1-class-ankunft",
                "de-a1-class-cafe", "de-a1-class-urlaub", "de-a1-class-krank", "de-a1-class-termin"), a1,
                "A1: one task for each Lektion, in the course's order");
    }

    static int count(List<WritingTasks.Task> all, Lang l, String level, String kind) {
        int n = 0;
        for (WritingTasks.Task t : all) if (t.lang == l && t.level.equals(level) && (kind == null || t.kind.equals(kind))) n++;
        return n;
    }

    // ------------------------------------------------------------------ format

    static final List<String> SAMPLE = Arrays.asList(
            "// a comment",
            "# de-a2-party | de | A2 | informal | 20 | 30 | A party | یک مهمانی",
            "> Sie feiern Geburtstag.",
            "> Schreiben Sie an Ihren Freund Max.",
            "- Wann ist die Party?\tمهمانی کی است؟\tSamstag|Sonntag|Uhr",
            "- Wer kommt?\tچه کسی می‌آید؟\tFreunde|Kollegen",
            "+ Ich lade dich ein.\tدعوتت می‌کنم.\tI invite you.",
            "= Lieber Max,",
            "=",
            "= am Samstag feiere ich.",
            "= Viele Grüße",
            "",
            "# en-b1-x | en | B1 | formal | 30 | 100 | A complaint | شکایت",
            "> You bought a phone.",
            "- What is wrong?\tچه ایرادی دارد؟\tbroken|screen",
            "+ I am writing to complain.\tمی‌نویسم تا شکایت کنم.\tI am writing to complain.",
            "= Dear Sir or Madam,",
            "= the screen is broken.");

    static void parser() {
        WritingTasks.Result r = WritingTasks.parse(SAMPLE);
        eq(0, r.errors.size(), "sample: no errors " + r.errors);
        eq(2, r.tasks.size(), "two tasks");
        WritingTasks.Task t = r.tasks.get(0);
        eq("de-a2-party", t.id, "id");
        eq(Lang.DE, t.lang, "lang");
        eq("A2", t.level, "level");
        List<String> a1 = new ArrayList<>(SAMPLE.subList(1, 11));
        a1.set(0, a1.get(0).replace("| A2 |", "| A1 |"));
        WritingTasks.Result ra = WritingTasks.parse(a1);
        eq(0, ra.errors.size(), "level A1 is read: " + ra.errors);
        ok(ra.tasks.size() == 1 && ra.tasks.get(0).level.equals("A1"), "level A1");
        eq("informal", t.kind, "kind");
        eq(20, t.minutes, "minutes");
        eq(30, t.minWords, "words");
        eq(45, t.maxWords(), "most words: half again");
        eq("A party", t.title, "title");
        eq("یک مهمانی", t.titleFa, "Persian title");
        eq("Sie feiern Geburtstag.\nSchreiben Sie an Ihren Freund Max.", t.situation, "situation lines");
        eq(2, t.points.size(), "points");
        eq(Arrays.asList("Samstag", "Sonntag", "Uhr"), t.points.get(0).cues, "cues");
        eq("مهمانی کی است؟", t.points.get(0).fa, "point Persian");
        eq("I invite you.", t.phrases.get(0).en, "phrase English");
        eq("Lieber Max,\n\nam Samstag feiere ich.\nViele Grüße", t.model, "model paragraphs");
        eq(Lang.EN, r.tasks.get(1).lang, "second task");

        // errors with their line, and the task left out
        List<String> bad = new ArrayList<>(SAMPLE);
        bad.set(4, "- Wann ist die Party?\tمهمانی کی است؟");                   // no cues
        bad.add("? what is this");
        bad.add("# x | fr | A2 | informal | 20 | 30 | T | ت");
        bad.add("> s");
        bad.add("- p\tپ\tc");
        bad.add("+ a\tب\tc");
        bad.add("= m");
        bad.add("# en-b1-x | en | C1 | letter | ten | 100 | | ");
        r = WritingTasks.parse(bad);
        ok(r.errors.contains("line 5: a point needs its text, its Persian and cue words"), "line of a bad point: " + r.errors);
        ok(r.errors.contains("line 19: unknown line (starts with '?')"), "line of an unknown line");
        ok(r.errors.contains("line 20: the language is de or en"), "bad language");
        ok(r.errors.contains("line 25: the level is A1, A2, B1 or B2"), "bad level");
        ok(r.errors.contains("line 25: the kind is informal, formal, opinion or message"), "bad kind");
        ok(r.errors.contains("line 25: minutes and words are numbers"), "bad numbers");
        ok(r.errors.contains("line 25: both titles are needed"), "titles");
        eq(0, r.tasks.size(), "each task with a bad line is left out (the ? line belongs to en-b1-x)");
        List<String> oneBad = new ArrayList<>(SAMPLE);
        oneBad.set(4, "- Wann ist die Party?\tمهمانی کی است؟");
        r = WritingTasks.parse(oneBad);
        eq(1, r.tasks.size(), "only the good task is kept");
        eq("en-b1-x", r.tasks.get(0).id, "the good one");
        ok(WritingTasks.parse(Arrays.asList("> before", "# a | de")).errors.size() >= 2, "text before a task; short head");
        // the same id twice
        List<String> twice = new ArrayList<>(SAMPLE.subList(1, 11));
        twice.addAll(SAMPLE.subList(1, 11));
        WritingTasks.Result tw = WritingTasks.parse(twice);
        eq(Arrays.asList("line 11: the id de-a2-party is used twice"), tw.errors, "id twice: the line of the second");
        eq(1, tw.tasks.size(), "id twice: the first one kept");
        // numbers out of range; an empty situation or model
        List<String> big = new ArrayList<>(SAMPLE.subList(1, 11));
        big.set(0, big.get(0).replace("| 30 |", "| 2000000000 |"));
        eq(0, WritingTasks.parse(big).tasks.size(), "too many words: left out");
        List<String> empty = new ArrayList<>();
        for (String x : SAMPLE.subList(1, 11)) empty.add(x.startsWith(">") ? ">" : x.startsWith("=") ? "=" : x);
        eq(0, WritingTasks.parse(empty).tasks.size(), "empty situation and model: left out");
    }

    /** False alarms the content showed (1.78): a paragraph break ends a sentence; nouns and adjectives with their preposition. */
    static void checkerFixes() {
        eq(0, LearnerCheck.check("Ich komme nicht, weil ich eine Prüfung habe.\n\nKönnten Sie mir einen Termin geben?", Lang.DE, de).size(),
                "a paragraph break ends the sentence");
        eq(0, LearnerCheck.check("Sie kann mit ihren Cousinen in Kontakt bleiben.\n\nIch finde das gut.", Lang.DE, de).size(),
                "the next paragraph is no infinitive");
        eq(0, LearnerCheck.check("Das wäre ein Eingriff in die Privatsphäre.", Lang.DE, de).size(), "Eingriff in + accusative");
        eq(0, LearnerCheck.check("Viele Menschen sind auf eine persönliche Beratung angewiesen.", Lang.DE, de).size(),
                "angewiesen auf + accusative");
        eq(0, LearnerCheck.check("Ich bin sehr stolz auf meinen Sohn.", Lang.DE, de).size(), "stolz auf");
        eq(0, LearnerCheck.check("Über das Handy bleibt meine Tochter mit ihren Cousinen in Kontakt.", Lang.DE, de).size(),
                "über das Handy = by way of");
        eq(1, LearnerCheck.check("Ich wohne über die Bäckerei.", Lang.DE, de).size(), "still: über = above");
        eq(1, LearnerCheck.check("Ich bin stolz auf meine Familie und lebe auf das Land.", Lang.DE, de).size(),
                "still: an adjective elsewhere in the clause");
        eq(1, EnglishCheck.check("I have met Dr. Brown yesterday.").size(), "Dr. is no sentence end");
        eq(1, LearnerCheck.check("Ich wohne in die Stadt.", Lang.DE, de).size(), "still: wohnen in + accusative is wrong");
        eq(1, LearnerCheck.check("Ich komme nicht, weil ich habe eine Prüfung.\n\nKönnten Sie mir helfen?", Lang.DE, de).size(),
                "still: weil with the verb second");
    }

    /** What the reviewers found (1.78): word forms, short cues, closings inside a sentence, quotes. */
    static void reviewFixes() {
        WritingTasks.Task de = task(Lang.DE, "informal", "Stadt|Buch", "letzte Woche");
        boolean[] c = WritingCheck.covered(de, "Ich mag große Städte. In der letzten Woche habe ich viele Bücher gelesen.");
        ok(c[0] && c[1], "Städte, Bücher, letzten Woche");
        WritingTasks.Task en = task(Lang.EN, "informal", "car|on", "look forward|hear from");
        c = WritingCheck.covered(en, "I am caring for my mother. I am looking forward to it.");
        ok(!c[0] && c[1], "car is not caring; looking forward");
        c = WritingCheck.covered(en, "I only heard from Tom.");
        ok(!c[0] && c[1], "on is not only; heard from");
        // a closing is a line of its own: "deine Antwort" in a sentence is none
        ok(!formOk(de, "Liebe Anna,\nich freue mich auf deine Antwort.", WritingCheck.CLOSING), "no closing in a sentence");
        ok(formOk(de, "Liebe Anna,\nwie geht's?\nDeine Lena", WritingCheck.CLOSING), "Deine Lena");
        WritingTasks.Task formal = task(Lang.DE, "formal", "Termin", "Hilfe");
        ok(formOk(formal, "Sehr geehrte Frau Berg,\nich brauche Hilfe.\nMIT FREUNDLICHEN GRÜSSEN\nAli", WritingCheck.CLOSING), "GRÜSSEN");
        ok(formOk(de, "Liebe Anna,\nwie geht's? Ich freue mich. Liebe Grüße, Lena", WritingCheck.CLOSING), "closing after the last sentence");
        ok(formOk(de, "Liebe Anna,\nwie geht's?\n– Liebe Grüße", WritingCheck.CLOSING), "closing after a dash");
        ok(!formOk(de, "Liebe Anna,\nwie geht's? Danke. Deine Hilfe war super.", WritingCheck.CLOSING), "Deine in a sentence");
        WritingTasks.Task when = task(Lang.EN, "opinion", "when I", "example");
        ok(!WritingCheck.covered(when, "The question when is the best age is hard.")[0], "when I is not when is");
        // "Sie" at a quotation's start is no form of address
        ok(formOk(de, "Liebe Anna,\ner sagte “Sie kommen morgen”. Kommst du auch?\nDeine Lena", WritingCheck.ADDRESS), "quoted Sie");
    }

    static WritingTasks.Task task(Lang l, String kind, String cues1, String cues2) {
        List<String> t = Arrays.asList("# t-x | " + l.code + " | B1 | " + kind + " | 20 | 10 | T | ت",
                "> S", "- P1\tپ\t" + cues1, "- P2\tپ\t" + cues2, "+ a\tب\tc", "= M");
        WritingTasks.Result r = WritingTasks.parse(t);
        if (r.tasks.isEmpty()) throw new IllegalStateException(r.errors.toString());
        return r.tasks.get(0);
    }

    static boolean formOk(WritingTasks.Task t, String text, String what) {
        for (WritingCheck.Check c : WritingCheck.form(t, text)) if (c.what.equals(what)) return c.ok;
        throw new IllegalStateException("no check " + what);
    }

    static void chunks() {
        eq(0, TextChunks.starts("", 10).size(), "empty: no parts");
        eq(Arrays.asList(0), TextChunks.starts("short", 10), "short: one part");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 300; i++) b.append("Das ist Satz ").append(i).append(i % 7 == 0 ? ".\n" : ". ");
        String t = b.toString();
        List<Integer> st = TextChunks.starts(t, 500);
        StringBuilder back = new StringBuilder();
        for (int k = 0; k < st.size(); k++) {
            String part = TextChunks.part(t, st, k);
            ok(part.length() <= 500, "part " + k + " within the limit");
            if (k + 1 < st.size()) ok(part.matches("(?s).*[.\\n]\\s*"), "part " + k + " ends at a sentence or line: " + part.substring(Math.max(0, part.length() - 12)));
            back.append(part);
        }
        eq(t, back.toString(), "the parts make the whole text");
        // no sentence end: cut at a space; no space: at the limit
        String words = String.join(" ", java.util.Collections.nCopies(200, "wort"));
        for (int k : TextChunks.starts(words, 100)) ok(k == 0 || words.charAt(k - 1) == ' ', "cut after a space");
        String one = String.join("", java.util.Collections.nCopies(250, "x"));
        eq(Arrays.asList(0, 100, 200), TextChunks.starts(one, 100), "no space: at the limit");
        // not after an abbreviation: the cut is at the real sentence end, not at "z. B."
        String abbr = "Das ist ein langer Satz. Wir brauchen z. B. Kisten und Taschen";
        eq(Arrays.asList(0, 24), TextChunks.starts(abbr, 40), "no cut at z. B.");
        // a surrogate pair is not cut
        String emoji = String.join("", java.util.Collections.nCopies(60, "\uD83D\uDE00"));
        for (int k : TextChunks.starts(emoji, 51)) ok(k == 0 || !Character.isLowSurrogate(emoji.charAt(k)), "pair kept whole");
    }

    static void englishPerSentence() {
        eq(0, EnglishCheck.check("We moved here last year. I have made many friends.").size(), "a finished time in another sentence");
        List<Exercises.Issue> i = EnglishCheck.check("It is fine. I have seen him yesterday.");
        eq(1, i.size(), "still found in its own sentence");
        eq("have seen", "It is fine. I have seen him yesterday.".substring(i.get(0).offset, i.get(0).offset + i.get(0).length),
                "at its place in the whole text");
        eq(0, EnglishCheck.check("I have lived here since last year.").size(), "since in the sentence");
    }

    static void counting() {
        eq(0, WritingCheck.words(""), "empty");
        eq(0, WritingCheck.words(null), "null");
        eq(4, WritingCheck.words("Ich bin  sehr müde."), "four words");
        eq(3, WritingCheck.words("Hallo – wie geht's?"), "a dash is no word");
        eq(4, WritingCheck.words("z. B. am 3.5."), "z. B. is two, a date one");
        eq(5, WritingCheck.words("Liebe Anna,\n\nwie geht es"), "lines");
        eq(2, WritingCheck.words("E-Mail schreiben"), "E-Mail is one");
        eq(2, WritingCheck.words("سلام دوست"), "Persian");
    }

    static WritingTasks.Task task(Lang l, String kind, int min, String... cues) {
        List<WritingTasks.Point> p = new ArrayList<>();
        for (String c : cues) p.add(new WritingTasks.Point(c, "ف", Arrays.asList(c.split("\\|"))));
        return new WritingTasks.Task("t", l, "B1", kind, 20, min, "T", "ت", "s", p,
                Arrays.asList(new WritingTasks.Phrase("a", "b", "c")), "m");
    }

    static boolean[] cov(WritingTasks.Task t, String text) {
        return WritingCheck.covered(t, text);
    }

    static void points() {
        WritingTasks.Task t = task(Lang.DE, WritingTasks.INFORMAL, 10, "einladen", "Termin", "freundlich", "Geschenk|mitbringen",
                "sich freuen", "mit dem Zug");
        eq("[true, false, false, false, false, false]", Arrays.toString(cov(t, "Ich lade dich zu meiner Party ein.")), "split verb");
        ok(cov(t, "Ich habe alle eingeladen.")[0], "participle of a separable verb");
        ok(cov(t, "Es ist schön, dass du mich einlädst.")[0], "verb last in a clause");
        ok(cov(t, "Ich möchte dich einladen.")[0], "infinitive");
        ok(cov(t, "Wir haben zwei Termine.")[1], "noun plural");
        ok(cov(t, "ein freundlicher Mann")[2], "adjective ending");
        ok(cov(t, "Bring bitte nichts mit!")[3], "imperative, split");
        ok(cov(t, "Ich freue mich sehr.")[4], "reflexive verb");
        ok(cov(t, "Ich komme mit dem Zug.")[5], "phrase");
        ok(!cov(t, "Ich komme mit dem Bus.")[5], "phrase not there");
        ok(!cov(t, "Ich lade das Handy.")[0], "laden without ein is not einladen");
        ok(!cov(t, "Terminal")[1], "a longer word is no form");
        WritingTasks.Task e = task(Lang.EN, WritingTasks.INFORMAL, 10, "arrive", "plan", "invite", "give up");
        ok(cov(e, "We arrived late.")[0], "English past");
        ok(cov(e, "I am arriving on Monday.")[0], "English -ing dropping e");
        ok(cov(e, "We planned it.")[1], "doubled consonant");
        ok(cov(e, "She invites everyone.")[2], "third person");
        ok(cov(e, "Don't give it up.")[3], "phrasal verb split");
        ok(!cov(e, "A plane landed.")[1], "plane is not plan");
    }

    static WritingCheck.Check get(List<WritingCheck.Check> cs, String what) {
        for (WritingCheck.Check c : cs) if (c.what.equals(what)) return c;
        return null;
    }

    static void form() {
        WritingTasks.Task f = task(Lang.DE, WritingTasks.FORMAL, 16, "x");
        String good = "Sehr geehrte Frau Weber,\n\nich schreibe Ihnen, weil ich eine Frage habe. Können Sie mir helfen?\n\nMit freundlichen Grüßen\nAli Rezaei";
        List<WritingCheck.Check> c = WritingCheck.form(f, good);
        ok(get(c, WritingCheck.OPENING).ok, "formal opening");
        ok(get(c, WritingCheck.CLOSING).ok, "formal closing");
        ok(get(c, WritingCheck.ADDRESS).ok, "Sie throughout");
        ok(get(c, WritingCheck.LENGTH).ok, "length " + get(c, WritingCheck.LENGTH).hint);
        c = WritingCheck.form(f, "Hallo Frau Weber,\nkannst du mir helfen?\nViele Grüße");
        ok(!get(c, WritingCheck.OPENING).ok, "Hallo is no formal opening");
        ok(get(c, WritingCheck.CLOSING).ok, "Viele Grüße is fine in a formal letter too");
        ok(!get(c, WritingCheck.ADDRESS).ok, "du in a formal letter");
        eq("Sie", get(c, WritingCheck.ADDRESS).hint, "hint Sie");
        c = WritingCheck.form(f, "Sehr geehrte Damen und Herren,\nich habe eine Frage.\nTschüss");
        ok(!get(c, WritingCheck.CLOSING).ok, "Tschüss is no formal closing");

        WritingTasks.Task i = task(Lang.DE, WritingTasks.INFORMAL, 5, "x");
        c = WritingCheck.form(i, "Liebe Anna,\nwie geht es dir? Hast du Zeit?\nLiebe Grüße\nSara");
        ok(get(c, WritingCheck.OPENING).ok && get(c, WritingCheck.CLOSING).ok && get(c, WritingCheck.ADDRESS).ok, "informal letter");
        c = WritingCheck.form(i, "Lieber Tom,\nwie geht es Ihnen? Haben Sie Zeit?\nBis bald");
        ok(!get(c, WritingCheck.ADDRESS).ok, "Sie in a letter to a friend");
        c = WritingCheck.form(i, "Liebe Anna,\nSie ist meine Schwester. Hast du Zeit?\nViele Grüße");
        ok(get(c, WritingCheck.ADDRESS).ok, "Sie at a sentence's start may be she");
        c = WritingCheck.form(i, "Sehr geehrte Anna,\nwie geht es dir?\nMit freundlichen Grüßen");
        ok(!get(c, WritingCheck.OPENING).ok, "a formal opening to a friend");

        WritingTasks.Task o = task(Lang.DE, WritingTasks.OPINION, 5, "x");
        c = WritingCheck.form(o, "Ich finde, dass man das machen sollte. Was meinen Sie?");
        eq(null, get(c, WritingCheck.OPENING), "an opinion has no opening to check");
        ok(get(c, WritingCheck.ADDRESS).ok, "one form of address");
        c = WritingCheck.form(o, "Ich finde das gut. Was meinst du? Und was denken Sie dazu?");
        ok(!get(c, WritingCheck.ADDRESS).ok, "du and Sie mixed");

        WritingTasks.Task en = task(Lang.EN, WritingTasks.FORMAL, 5, "x");
        c = WritingCheck.form(en, "Dear Mr Smith,\nI am writing to ask about the course.\nYours sincerely,\nAli");
        ok(get(c, WritingCheck.OPENING).ok && get(c, WritingCheck.CLOSING).ok, "English formal");
        eq(null, get(c, WritingCheck.ADDRESS), "no du/Sie in English");
        c = WritingCheck.form(en, "Hi John,\nwhat's up?\nCheers");
        ok(!get(c, WritingCheck.OPENING).ok && !get(c, WritingCheck.CLOSING).ok, "English informal in a formal task");
        WritingTasks.Task ei = task(Lang.EN, WritingTasks.INFORMAL, 3, "x");
        c = WritingCheck.form(ei, "Hi John,\nare you free on Saturday?\nSee you soon,\nAli");
        ok(get(c, WritingCheck.OPENING).ok && get(c, WritingCheck.CLOSING).ok, "English informal");

        // length: at least the minimum, at most half again
        WritingTasks.Task l = task(Lang.EN, WritingTasks.MESSAGE, 4, "x");
        eq(false, get(WritingCheck.form(l, "one two three"), WritingCheck.LENGTH).ok, "too short");
        eq(true, get(WritingCheck.form(l, "one two three four"), WritingCheck.LENGTH).ok, "the least");
        eq(true, get(WritingCheck.form(l, "one two three four five six"), WritingCheck.LENGTH).ok, "the most");
        eq(false, get(WritingCheck.form(l, "one two three four five six seven"), WritingCheck.LENGTH).ok, "too long");
        eq("7/4/6", get(WritingCheck.form(l, "one two three four five six seven"), WritingCheck.LENGTH).hint, "numbers");
        eq(1, WritingCheck.form(l, "x").size(), "a note: only the length");
    }

    static void drafts() {
        // filled in with the drafts store (WritingLog)
        WritingLog a = new WritingLog();
        a.setDraft("t1", "Hallo Anna", 1000);
        a.markChecked("t1", 1100);
        a.markDone("t2", 1200);
        eq("Hallo Anna", a.draft("t1"), "draft");
        ok(a.checked("t1"), "checked once");
        ok(!a.checked("t2"), "t2 not checked");
        ok(a.done("t2"), "t2 done");
        eq("", a.draft("none"), "no draft");
        WritingLog b = WritingLog.fromJson(a.toJson());
        eq("Hallo Anna", b.draft("t1"), "draft after JSON");
        ok(b.checked("t1") && b.done("t2"), "marks after JSON");
        // merge: the newer draft stays, marks are kept from both
        WritingLog phone = new WritingLog();
        phone.setDraft("t1", "Hallo Anna, wie geht's?", 2000);
        phone.setDraft("t3", "neu", 500);
        phone.merge(a.toJson());
        eq("Hallo Anna, wie geht's?", phone.draft("t1"), "newer draft on the phone stays");
        ok(phone.checked("t1"), "checked from the backup");
        ok(phone.done("t2"), "done from the backup");
        eq("neu", phone.draft("t3"), "only on the phone: kept");
        WritingLog older = new WritingLog();
        older.setDraft("t1", "alt", 10);
        older.merge(a.toJson());
        eq("Hallo Anna", older.draft("t1"), "the backup's newer draft wins");
        // twice: nothing changes
        String once = older.toJson();
        older.merge(a.toJson());
        eq(once, older.toJson(), "merging twice changes nothing");
        // damaged input: nothing read, nothing thrown
        eq("", WritingLog.fromJson("{bad").draft("t1"), "damaged");
        WritingLog keep = new WritingLog();
        keep.setDraft("t1", "x", 5);
        keep.merge("[1,2]");
        eq("x", keep.draft("t1"), "a damaged backup part changes nothing");
        // an emptied draft is kept as empty (newer)
        WritingLog e = new WritingLog();
        e.setDraft("t1", "", 3000);
        e.merge(a.toJson());
        eq("", e.draft("t1"), "an emptied newer draft stays empty");
        // the backup part
        String file = Backup.create(new java.util.TreeMap<>(), "{}", "[]", null, null, null, a.toJson(), 1, "1.78");
        Backup.Contents bc = Backup.read(file);
        ok(bc.writingJson != null, "writing in the backup");
        eq("Hallo Anna", WritingLog.fromJson(bc.writingJson).draft("t1"), "draft through the backup");
        eq(null, Backup.read(Backup.create(new java.util.TreeMap<>(), "{}", "[]", 1, "1.77")).writingJson, "older backup: none");
    }
}
