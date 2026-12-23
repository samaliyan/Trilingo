package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Conversations with roles (1.79): the parser, the best scores, and the content of dialogues.txt. */
public final class DialogueTest {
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
        de = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        if (args.length > 0) {
            // only a file of new conversations: each problem on a line
            List<String> p = problems(Files.readAllLines(Paths.get(args[0]), StandardCharsets.UTF_8));
            for (String x : p) System.out.println(x);
            System.out.println(p.isEmpty() ? "OK: no problems" : p.size() + " problems");
            return;
        }
        parser();
        best();
        said();
        checker();
        content();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static List<String> sample() {
        List<String> l = new ArrayList<>(Arrays.asList(
                "// a comment",
                "## doc-x | A2 | At the doctor's | پیش پزشک | At the doctor's",
                "@A Patient | بیمار",
                "@B Receptionist | منشی"));
        for (int i = 0; i < 8; i++) {
            l.add((i % 2 == 0 ? "A" : "B") + "\tSatz " + i + ".\tLine " + i + ".\tجمله " + i + ".");
        }
        return l;
    }

    static void parser() {
        Dialogues.Result r = Dialogues.parse(sample());
        eq(Arrays.asList(), r.errors, "sample: no errors");
        eq(1, r.dialogues.size(), "one conversation");
        Dialogues.Dialogue d = r.dialogues.get(0);
        eq("doc-x", d.id, "id");
        eq("A2", d.level, "level");
        eq("At the doctor's", d.situation, "situation");
        eq("Patient", d.a.name, "role A");
        eq("منشی", d.b.nameFa, "role B in Persian");
        eq(8, d.turns.size(), "turns");
        eq(Arrays.asList(1, 3, 5, 7), d.turns(Dialogues.B), "B's lines");
        eq("Line 2.", d.turns.get(2).in(Lang.EN), "English");
        eq("Satz 2.", d.turns.get(2).in(Lang.DE), "German");
        // a bad line: that conversation is left out, the next one kept
        List<String> two = new ArrayList<>(sample());
        two.set(5, "A\tnur Deutsch");
        List<String> next = sample();
        next.set(1, "## doc-y | B1 | Next | بعدی | ");
        two.addAll(next.subList(1, next.size()));
        r = Dialogues.parse(two);
        eq(1, r.dialogues.size(), "the bad one left out");
        eq("doc-y", r.dialogues.get(0).id, "the good one kept");
        eq("", r.dialogues.get(0).situation, "no situation");
        ok(!r.errors.isEmpty() && r.errors.get(0).startsWith("line 6:"), "the bad line's number: " + r.errors);
        // too few lines, one role only, a missing role, a duplicate id, a bad head
        List<String> few = new ArrayList<>(sample().subList(0, 8));
        ok(!Dialogues.parse(few).errors.isEmpty(), "too few lines");
        List<String> one = new ArrayList<>(sample());
        for (int i = 4; i < one.size(); i++) one.set(i, one.get(i).replaceFirst("^B", "A"));
        eq(0, Dialogues.parse(one).dialogues.size(), "one role only");
        List<String> noB = new ArrayList<>(sample());
        noB.remove(3);
        eq(0, Dialogues.parse(noB).dialogues.size(), "no @B");
        List<String> twice = new ArrayList<>(sample());
        twice.addAll(sample().subList(1, sample().size()));
        r = Dialogues.parse(twice);
        eq(1, r.dialogues.size(), "duplicate id: the first kept");
        eq(1, r.errors.size(), "duplicate id reported");
        ok(!Dialogues.parse(Arrays.asList("## bad", "@A x | y")).errors.isEmpty(), "bad head");
        ok(!Dialogues.parse(Arrays.asList("A\tx\ty\tz")).errors.isEmpty(), "text before a conversation");
        // CRLF and a BOM
        List<String> crlf = new ArrayList<>();
        for (String s : sample()) crlf.add(s + "\r");
        crlf.set(0, "\uFEFF" + crlf.get(0));
        eq(1, Dialogues.parse(crlf).dialogues.size(), "CRLF and BOM");
        // levels and subjects
        List<String> lv = new ArrayList<>(sample());
        List<String> b1 = sample();
        b1.set(1, "## doc-b | B1 | Later | بعد | At the bank");
        List<String> a1 = sample();
        a1.set(1, "## doc-a | A1 | First | اول | at the doctor's");
        lv.addAll(b1.subList(1, b1.size()));
        lv.addAll(a1.subList(1, a1.size()));
        List<Dialogues.Dialogue> all = Dialogues.parse(lv).dialogues;
        List<String> ids = new ArrayList<>();
        for (Dialogues.Dialogue x : Dialogues.forLevel(all, "A2")) ids.add(x.id);
        eq(Arrays.asList("doc-x", "doc-a", "doc-b"), ids, "A2 and below first");
        eq(2, Dialogues.about(all, "At the doctor's").size(), "about a situation (any case)");
        eq(0, Dialogues.about(all, "").size(), "no situation: none");
        eq("doc-b", Dialogues.byId(all, "doc-b").id, "by id");
    }

    /** What Back asks about, and what is left of a try: "I said it" (no score) counts as said. */
    static void said() {
        int[] s = {Dialogues.NONE, Dialogues.NONE};
        ok(!Dialogues.begun(s), "nothing said yet");
        s[0] = Dialogues.said(s[0]);
        ok(Dialogues.begun(s), "one line said without a score: Back asks before the role is dropped");
        eq(55, Dialogues.said(55), "a try scored before stays");
        eq(Dialogues.SAID, Dialogues.saidRight(40), "said right, badly heard: no score");
        eq(90, Dialogues.saidRight(90), "a good first try stays after a worse second one");
        eq(Dialogues.SAID, Dialogues.saidRight(Dialogues.NONE), "not scored");
        // the words to look for it with may be there or not
        List<String> l = sample();
        eq("", Dialogues.parse(l).dialogues.get(0).words, "a header without the words, as before");
        l.set(1, l.get(1) + " | Arzt, clinic");
        eq("Arzt, clinic", Dialogues.parse(l).dialogues.get(0).words, "with them");
        eq("At the doctor's", Dialogues.parse(l).dialogues.get(0).situation, "the situation");
    }

    static void best() {
        DialogueBest b = DialogueBest.read("");
        eq(-1, b.get("doc", "A", Lang.DE), "not played");
        ok(b.offer("doc", "A", Lang.DE, 70), "a first score");
        ok(!b.offer("doc", "A", Lang.DE, 60), "a lower one is not kept");
        ok(b.offer("doc", "A", Lang.DE, 85), "a better one");
        ok(!b.offer("doc", "A", Lang.DE, 101), "over 100: no");
        eq(-1, b.get("doc", "B", Lang.DE), "the other role apart");
        eq(-1, b.get("doc", "A", Lang.EN), "the other language apart");
        String w = b.write();
        eq("doc/A/de=85", w, "written");
        eq(85, DialogueBest.read(w).get("doc", "A", Lang.DE), "read back");
        DialogueBest other = DialogueBest.read("doc/A/de=90;doc/B/en=40;bad;x/C/de=3;y/A/de=200;z/A/de=abc;=5");
        eq("doc/A/de=90;doc/B/en=40", other.write(), "damaged entries skipped");
        DialogueBest m = b.merge(DialogueBest.read("doc/A/de=50;doc/B/en=40"));
        eq(85, m.get("doc", "A", Lang.DE), "merge keeps the better");
        eq(40, m.get("doc", "B", Lang.EN), "merge adds");
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 700; i++) big.append("d").append(i).append("/A/de=5;");
        eq(DialogueBest.MAX, DialogueBest.read(big.toString()).write().split(";").length, "at most MAX");
    }

    /** A false alarm the conversations showed: a plural spelled like a neuter noun (die Bremsen / das Bremsen). */
    static void checker() {
        eq(0, LearnerCheck.check("Die Bremsen machen seit ein paar Tagen komische Geräusche.", Lang.DE, de).size(), "die Bremsen machen");
        eq(1, LearnerCheck.check("Die Kinder macht Lärm.", Lang.DE, de).size(), "still: die Kinder macht");
        eq(1, LearnerCheck.check("Der Hund bellen laut.", Lang.DE, de).size(), "still: der Hund bellen");
        for (String s : new String[]{"Die Hund bellen laut.", "Meine Bruder wohnen in Berlin.", "Die Auto fahren schnell.",
                "Diese Tisch stehen hier.", "Seine Freund kommen morgen.", "Die Ecke sind dunkel.", "Die Krise kommen.",
                "Die Halle sind groß.", "Meine Akte liegen hier."}) {
            ok(!LearnerCheck.check(s, Lang.DE, de).isEmpty(), "still flagged: " + s);
        }
    }

    // ------------------------------------------------------------------ content

    static void content() throws IOException {
        List<String> lines = Files.readAllLines(Paths.get(A + "dialogues.txt"), StandardCharsets.UTF_8);
        List<String> p = problems(lines);
        for (String x : p) System.out.println("  " + x);
        eq(0, p.size(), "dialogues.txt: no problems");
        Dialogues.Result r = Dialogues.parse(lines);
        ok(r.dialogues.size() >= 12, "at least 12 conversations: " + r.dialogues.size());
    }

    /** Everything wrong with a file of conversations: format, length, numbers, the app's own checks, subjects. */
    static List<String> problems(List<String> lines) throws IOException {
        List<String> out = new ArrayList<>();
        Dialogues.Result r = Dialogues.parse(lines);
        out.addAll(r.errors);
        Set<String> situations = new HashSet<>();
        for (Phrases.Situation s : Phrases.read(new FileInputStream(A + "phrases.txt"))) situations.add(s.name.toLowerCase());
        for (Dialogues.Dialogue d : r.dialogues) {
            String at = d.id + ": ";
            if (!d.situation.isEmpty() && !situations.contains(d.situation.toLowerCase())) {
                out.add(at + "no situation \"" + d.situation + "\" in phrases.txt");
            }
            String low = (d.name + " " + d.a.name + " " + d.b.name).toLowerCase();
            for (String exam : new String[]{"goethe", "telc", "ielts", "cambridge", "dtz", "ösd"}) {
                if (low.contains(exam)) out.add(at + "an exam's name: " + exam);
            }
            int run = 0;
            String last = "";
            for (int i = 0; i < d.turns.size(); i++) {
                Dialogues.Turn t = d.turns.get(i);
                String line = at + "line " + (i + 1) + " (" + t.de + "): ";
                run = t.role.equals(last) ? run + 1 : 1;
                last = t.role;
                if (run > 2) out.add(line + "the same role three times in a row");
                for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
                    String s = t.in(l);
                    int words = s.split("\\s+").length;
                    if (words > 14) out.add(line + l.code + " has " + words + " words (at most 14)");
                    if (s.matches(".*\\d.*")) out.add(line + l.code + " has a digit (write numbers as words)");
                    if (!s.matches(".*[.!?…]$")) out.add(line + l.code + " does not end with . ! ? or …");
                }
                if (!t.fa.matches(".*[\\u0600-\\u06FF].*")) out.add(line + "the Persian is not in Persian letters");
                for (Exercises.Issue x : LearnerCheck.check(t.de, Lang.DE, de)) out.add(line + "the app's own check (de): " + x.message);
                for (Exercises.Issue x : EnglishCheck.check(t.en)) out.add(line + "the app's own check (en): " + x.message + " — " + t.en);
            }
        }
        return out;
    }
}
