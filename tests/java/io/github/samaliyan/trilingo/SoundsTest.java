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
import java.util.Random;
import java.util.Set;

/** Sound pairs (1.80): the parser, the questions of a round, the scores, and the content of sounds.txt. */
public final class SoundsTest {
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
    static Dict de, en;
    static Set<String> deForms, enForms;

    public static void main(String[] args) throws IOException {
        de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        deForms = forms("words_de.txt");
        enForms = forms("words_en.txt");
        if (args.length > 0) {
            List<String> p = problems(Files.readAllLines(Paths.get(args[0]), StandardCharsets.UTF_8));
            for (String x : p) System.out.println(x);
            System.out.println(p.isEmpty() ? "OK: no problems" : p.size() + " problems");
            return;
        }
        parser();
        round();
        stats();
        heard();
        content();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static List<String> sample(String lang, String id) {
        List<String> l = new ArrayList<>(Arrays.asList("// comment", "## " + lang + " | " + id + " | u and ü | u و ü | لب‌ها گرد، زبان جلو"));
        for (int i = 0; i < 10; i++) l.add("Mutter" + i + "\tMütter" + i + "\tمادر\tمادرها");
        return l;
    }

    static void parser() {
        SoundPairs.Result r = SoundPairs.parse(sample("de", "u-ue"));
        eq(Arrays.asList(), r.errors, "no errors");
        eq(1, r.groups.size(), "one group");
        SoundPairs.Group g = r.groups.get(0);
        eq(Lang.DE, g.lang, "lang");
        eq("u-ue", g.id, "id");
        eq(10, g.pairs.size(), "pairs");
        eq("Mütter3", g.pairs.get(3).word(1), "word 2");
        eq("مادر", g.pairs.get(3).fa(0), "Persian 1");
        List<String> bad = sample("de", "x");
        bad.set(3, "Mutter\tMutter\tم\tم");
        ok(SoundPairs.parse(bad).groups.isEmpty(), "same word twice: left out");
        bad = sample("de", "x");
        bad.set(3, "Mutter\tMütter");
        ok(SoundPairs.parse(bad).groups.isEmpty(), "missing columns");
        ok(SoundPairs.parse(sample("fr", "x")).groups.isEmpty(), "language");
        ok(SoundPairs.parse(sample("de", "X Y")).groups.isEmpty(), "id");
        ok(SoundPairs.parse(new ArrayList<>(sample("de", "x").subList(0, 8))).groups.isEmpty(), "too few pairs");
        List<String> two = sample("de", "x");
        two.addAll(sample("de", "x"));
        two.addAll(sample("en", "x"));
        r = SoundPairs.parse(two);
        eq(2, r.groups.size(), "a duplicate id in one language left out; the same id in another kept");
        eq(1, SoundPairs.of(r.groups, Lang.EN).size(), "by language");
        ok(!SoundPairs.parse(Arrays.asList("a\tb\tc\td")).errors.isEmpty(), "text before a group");
    }

    static void round() {
        SoundPairs.Group g = SoundPairs.parse(sample("de", "x")).groups.get(0);
        SoundPairs.Round r = new SoundPairs.Round(g, new Random(1));
        eq(10, r.total(), "every pair once");
        Set<Integer> seen = new HashSet<>();
        int[] ones = new int[2];
        for (int[] q = r.current(); q != null; q = r.current()) {
            seen.add(q[0]);
            ones[q[1]]++;
            r.answer(q[1]);
        }
        eq(10, seen.size(), "each pair asked");
        eq(10, r.right, "all right");
        eq(0, r.left(), "over");
        ok(ones[0] > 0 && ones[1] > 0, "both words said");
        // a wrong answer: the pair comes back, a few questions later, once
        r = new SoundPairs.Round(g, new Random(2));
        int[] q = r.current();
        int pair = q[0];
        ok(!r.answer(1 - q[1]), "wrong");
        eq(11, r.total(), "the pair once more");
        ok(r.current()[0] != pair, "not right away");
        int again = 0;
        for (q = r.current(); q != null; q = r.current()) {
            if (q[0] == pair) {
                again++;
                r.answer(1 - q[1]);                  // wrong again: no third time
            } else {
                r.answer(q[1]);
            }
        }
        eq(1, again, "back once");
        eq(11, r.asked, "asked");
        eq(9, r.right, "right");
        // kept across a rotation
        r = new SoundPairs.Round(g, new Random(4));
        q = r.current();
        r.answer(1 - q[1]);
        r.answer(r.current()[1]);
        SoundPairs.Round back = SoundPairs.Round.restore(g, r.save(), new Random(5));
        ok(back != null, "restored");
        eq(r.save(), back.save(), "the same round");
        eq(Arrays.toString(r.current()), Arrays.toString(back.current()), "the same question");
        eq(1, back.right, "right kept");
        eq(2, back.asked, "asked kept");
        ok(SoundPairs.Round.restore(g, "0 0 0 10.1", new Random()) == null, "a pair the group no longer has");
        ok(SoundPairs.Round.restore(g, "5 0 0 1.1", new Random()) == null, "past the end");
        ok(SoundPairs.Round.restore(g, "0 2 1 1.1", new Random()) == null, "more right than asked");
        ok(SoundPairs.Round.restore(g, "x", new Random()) == null, "damaged");
        ok(SoundPairs.Round.restore(g, "0 0 5 1.1", new Random()) == null, "asked is not the place reached");
        eq(Arrays.toString(r.previous()), Arrays.toString(back.previous()), "the question answered last kept");
        ok(new SoundPairs.Round(g, new Random(6)).previous() == null, "none answered yet");
        ok(SoundPairs.Round.restore(g, null, new Random()) == null, "none");
        // the word asked over many rounds: both words about as often
        int[] n = new int[2];
        Random rnd = new Random(3);
        for (int i = 0; i < 200; i++) n[new SoundPairs.Round(g, rnd).current()[1]]++;
        ok(n[0] > 60 && n[1] > 60, "both words over rounds: " + n[0] + "/" + n[1]);
    }

    static void stats() {
        SoundPairs.Group g = SoundPairs.parse(sample("de", "u-ue")).groups.get(0);
        SoundPairs.Stats s = SoundPairs.Stats.read("");
        eq("[0, 0]", Arrays.toString(s.of(g)), "never practised");
        s.add(g, 8, 10);
        s.add(g, 4, 5);
        eq("[12, 15]", Arrays.toString(s.of(g)), "added");
        eq("de/u-ue=12/15", s.write(), "written");
        eq("[12, 15]", Arrays.toString(SoundPairs.Stats.read(s.write()).of(g)), "read back");
        eq("de/u-ue=1/2", SoundPairs.Stats.read("de/u-ue=1/2;bad;x=1/2;de/a=3/2;de/b=-1/2;de/c=a/b;DE/x=1/1").write(), "damaged skipped");
        SoundPairs.Stats m = s.merge(SoundPairs.Stats.read("de/u-ue=3/4;en/th=1/1"));
        eq("[12, 15]", Arrays.toString(m.of(g)), "merge keeps the record with more answers");
        eq("de/u-ue=12/15;en/th=1/1", m.write(), "merge adds");
        eq("de/u-ue=20/30", s.merge(SoundPairs.Stats.read("de/u-ue=20/30")).write(), "the other has more");
    }

    static void heard() {
        eq(0, SoundPairs.heardAs(Arrays.asList("Mütter"), "Mütter", "Mutter", Lang.DE), "the word");
        eq(0, SoundPairs.heardAs(Arrays.asList("die mütter.", "Mutter"), "Mütter", "Mutter", Lang.DE), "in a few words, any case");
        eq(1, SoundPairs.heardAs(Arrays.asList("Mutter", "Mütter"), "Mütter", "Mutter", Lang.DE), "the other word: only the first guess counts");
        eq(2, SoundPairs.heardAs(Arrays.asList("Butter"), "Mütter", "Mutter", Lang.DE), "something else");
        eq(2, SoundPairs.heardAs(new ArrayList<>(), "a", "b", Lang.EN), "nothing");
        eq(0, SoundPairs.heardAs(Arrays.asList("I think so"), "think", "sink", Lang.EN), "English");
        eq(0, SoundPairs.heardAs(Arrays.asList("4"), "vier", "für", Lang.DE), "a number written as digits");
        eq(1, SoundPairs.heardAs(Arrays.asList("3"), "tree", "three", Lang.EN), "the other word as digits");
        eq(2, SoundPairs.heardAs(Arrays.asList("5"), "vier", "für", Lang.DE), "another number");
        // words that sound the same: which one is written is the recogniser's choice
        String[][] same = {{"some", "sum", "thumb"}, {"Thai", "tie", "thigh"}, {"steel", "steal", "still"}, {"whine", "wine", "vine"}, {"feat", "feet", "fit"}};
        for (String[] x : same) eq(0, SoundPairs.heardAs(Arrays.asList(x[0]), x[1], x[2], Lang.EN), x[0] + " is " + x[1]);
        String[][] gleich = {{"statt", "Stadt", "Staat"}, {"seid", "seit", "Zeit"}, {"Laib", "Leib", "lieb"}, {"Stil", "Stiel", "steil"}, {"Mine", "Miene", "meine"},
                {"küsste", "Küste", "Kiste"}, {"Lid", "Lied", "Leid"}};
        for (String[] x : gleich) eq(0, SoundPairs.heardAs(Arrays.asList(x[0]), x[1], x[2], Lang.DE), x[0] + " is " + x[1]);
        eq(1, SoundPairs.heardAs(Arrays.asList("some"), "thumb", "sum", Lang.EN), "some for thumb is the other word");
        eq(2, SoundPairs.heardAs(Arrays.asList("same"), "sum", "thumb", Lang.EN), "same is neither");
    }

    // ------------------------------------------------------------------ content

    static void content() throws IOException {
        List<String> lines = Files.readAllLines(Paths.get(A + "sounds.txt"), StandardCharsets.UTF_8);
        List<String> p = problems(lines);
        for (String x : p) System.out.println("  " + x);
        eq(0, p.size(), "sounds.txt: no problems");
        SoundPairs.Result r = SoundPairs.parse(lines);
        ok(SoundPairs.of(r.groups, Lang.DE).size() >= 6, "German groups: " + SoundPairs.of(r.groups, Lang.DE).size());
        ok(SoundPairs.of(r.groups, Lang.EN).size() >= 6, "English groups: " + SoundPairs.of(r.groups, Lang.EN).size());
    }

    /** Everything wrong with a file of groups: format, words the app does not know, pairs twice. */
    static List<String> problems(List<String> lines) {
        List<String> out = new ArrayList<>();
        SoundPairs.Result r = SoundPairs.parse(lines);
        out.addAll(r.errors);
        for (SoundPairs.Group g : r.groups) {
            Dict d = g.lang == Lang.DE ? de : en;
            Set<String> f = g.lang == Lang.DE ? deForms : enForms;
            Set<String> pairs = new HashSet<>();
            for (SoundPairs.Pair p : g.pairs) {
                String at = g.lang.code + "/" + g.id + " (" + p.a + " / " + p.b + "): ";
                for (String w : new String[]{p.a, p.b}) {
                    if (!w.matches("[\\p{L}' -]+")) out.add(at + "\"" + w + "\" is not one word");
                    if (!known(d, w) && !f.contains(w) && !f.contains(w.toLowerCase())) {
                        out.add(at + "\"" + w + "\" is in neither dict_" + g.lang.code + ".txt nor words_" + g.lang.code + ".txt");
                    }
                }
                if (!pairs.add(p.a.toLowerCase() + "/" + p.b.toLowerCase())) out.add(at + "the pair is there twice");
                for (String fa : new String[]{p.faA, p.faB}) {
                    if (!fa.matches(".*[\\u0600-\\u06FF].*")) out.add(at + "the meaning is not in Persian letters");
                }
            }
            if (!g.how.matches(".*[\\u0600-\\u06FF].*")) out.add(g.id + ": the help is not in Persian");
        }
        return out;
    }

    /** The first column of a word-form list: the forms the app knows (plurals, verb forms). */
    static Set<String> forms(String file) throws IOException {
        Set<String> out = new HashSet<>();
        for (String l : Files.readAllLines(Paths.get(A + file), StandardCharsets.UTF_8)) {
            int tab = l.indexOf('\t');
            out.add(tab < 0 ? l.trim() : l.substring(0, tab));
        }
        return out;
    }

    static boolean known(Dict d, String w) {
        String low = w.toLowerCase(), cap = w.isEmpty() ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return d.has(w) || d.has(low) || d.has(cap);
    }
}
