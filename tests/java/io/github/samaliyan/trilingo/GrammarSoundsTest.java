package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The A1 pronunciation lessons added for the class book (assets/grammar/de_A1_sounds.txt): ü and ö, the two ch
 * sounds, the spoken and the silent h, and p/t/k with a breath against soft b/d/g. Each is read with the other
 * lessons, A1 and German, in three languages with mistake notes; its tables follow its own rule; the sound-pair
 * groups it sends the learner to exist in sounds.txt, and its word pairs are pairs there; the questions made from
 * it are sane.
 */
public final class GrammarSoundsTest {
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
    static final List<String> IDS = Arrays.asList("de-sound-ch", "de-sound-umlauts", "de-sound-h", "de-sound-strong-soft");

    public static void main(String[] args) throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        SoundPairs.Result sounds = SoundPairs.read(new FileInputStream(A + "sounds.txt"));
        file();
        lessons(g);
        groups(g, sounds);
        tables(g);
        links(g);
        questions(g);
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The new lessons are in the sounds file, after the ones it had. */
    static void file() throws IOException {
        List<Grammar.Lesson> own = Grammar.parse(new FileInputStream(A + "grammar/de_A1_sounds.txt"), 0);
        List<String> ids = new ArrayList<>();
        for (Grammar.Lesson l : own) ids.add(l.id);
        ok(ids.containsAll(IDS), "the new lessons are in de_A1_sounds.txt: " + ids);
        ok(ids.containsAll(Arrays.asList("de-sound-ig", "de-sound-diphthongs", "de-sound-letters", "de-sound-final-devoicing")),
                "the older sound lessons are still there");
        for (String id : ids) ok(id.startsWith("de-sound-"), "only sound lessons in the file: " + id);
    }

    /** Each lesson: well formed, A1, German, explained in three languages with mistake notes, Persian written right. */
    static void lessons(Grammar g) {
        for (String p : g.problems()) System.out.println("PROBLEM: " + p);
        eq(0, g.problems().size(), "all lessons together have no problems (ids unique, links known)");
        List<Grammar.Lesson> path = LearnPath.lessons(g.of(Lang.DE), "A1");
        Set<String> sentences = new HashSet<>();
        for (Grammar.Lesson l : g.of(Lang.DE))
            if (l.id.startsWith("de-sound-") && !IDS.contains(l.id)) for (String[] x : l.examples) sentences.add(x[0]);
        for (String id : IDS) {
            Grammar.Lesson l = g.get(id);
            ok(l != null, id + ": read");
            if (l == null) continue;
            eq("A1", l.level, id + ": level");
            eq("other", l.cat, id + ": category");
            eq(Lang.DE, l.lang, id + ": teaches German");
            ok(path.contains(l), id + ": on the German A1 path");
            ok(l.examples.size() >= 6, id + ": at least 6 examples (" + l.examples.size() + ")");
            ok(l.table.size() >= 7, id + ": a table of words");
            ok(!l.see.isEmpty(), id + ": links to related lessons");
            for (String s : l.see) ok(g.get(s) != null && g.get(s).id.startsWith("de-sound-"), id + ": see a sound lesson " + s);
            for (Lang e : Grammar.EXPLAIN) {
                ok(!l.title(e).isEmpty(), id + ": title " + e);
                ok(l.body.get(e) != null && l.body.get(e).size() >= 4, id + ": text in " + e);
                ok(CommonMistake.notes(l, e).size() >= 2, id + ": two mistake notes in " + e);
                ok(l.summary(e).size() >= 2, id + ": summary in " + e);
                for (String n : CommonMistake.notes(l, e)) ok(n.contains("→"), id + ": a mistake note shows wrong → right: " + n);
            }
            eq(CommonMistake.notes(l, Lang.FA).size(), CommonMistake.notes(l, Lang.EN).size(), id + ": as many notes in fa as in en");
            eq(CommonMistake.notes(l, Lang.DE).size(), CommonMistake.notes(l, Lang.EN).size(), id + ": as many notes in de as in en");
            eq(l.body(Lang.FA).size(), l.body(Lang.EN).size(), id + ": the same paragraphs in fa and en");
            eq(l.body(Lang.DE).size(), l.body(Lang.EN).size(), id + ": the same paragraphs in de and en");
            ok(String.join(" ", l.body(Lang.FA)).contains("فارسی"), id + ": compared with Persian sounds");
            // Persian: no Arabic letter forms, the present-tense prefix joined with a half-space (می‌خواهم)
            List<String> persian = new ArrayList<>(l.body(Lang.FA));
            persian.addAll(l.summary(Lang.FA));
            persian.add(l.title(Lang.FA));
            for (String[] x : l.examples) persian.add(x[1]);
            for (String p : persian) {
                ok(!p.contains("ي") && !p.contains("ك"), id + ": Persian letters: " + p);
                ok(!p.matches("(?s).*(^|[\\s«(])ن?می [\\u0600-\\u06FF].*"), id + ": می‌ with a half-space: " + p);
                ok(Text.hasPersian(p), id + ": Persian text: " + p);
            }
            for (Lang e : new Lang[]{Lang.EN, Lang.DE}) {
                List<String> text = new ArrayList<>(l.body(e));
                text.addAll(l.summary(e));
                text.add(l.title(e));
                for (String p : text) ok(!Text.hasPersian(p), id + ": no Persian script in " + e + ": " + p);
            }
            for (String[] x : l.examples) {
                ok(!Text.hasPersian(x[0]) && !Text.hasPersian(x[2]), id + ": German and English columns: " + x[0]);
                ok(x[0].matches(".*[.!?]$"), id + ": an example ends a sentence: " + x[0]);
                ok(sentences.add(x[0]), id + ": no example twice in the sound lessons: " + x[0]);
            }
        }
    }

    private static final Pattern QUOTED = Pattern.compile("[«„\"]([^»“\"]+)[»“\"]");

    /** The sound-pair groups each lesson sends the learner to are real groups, named as the app lists them. */
    static void groups(Grammar g, SoundPairs.Result sounds) {
        eq(0, sounds.errors.size(), "sounds.txt reads: " + sounds.errors);
        Set<String> names = new HashSet<>();
        for (SoundPairs.Group x : SoundPairs.of(sounds.groups, Lang.DE)) names.add(x.name);
        List<List<String>> expected = Arrays.asList(Arrays.asList("ch and sch"), Arrays.asList("i and ü", "u and ü", "o and ö"),
                Arrays.asList("h at the start"), Arrays.asList("p and b", "t and d", "g and k"));
        for (int i = 0; i < IDS.size(); i++) {
            Grammar.Lesson l = g.get(IDS.get(i));
            if (l == null) continue;
            for (Lang e : Grammar.EXPLAIN) {
                List<String> body = l.body(e);
                String last = body.get(body.size() - 1);
                ok(last.contains("Practice") && last.contains("Sound pairs"), l.id + ": ends with where to practise, " + e);
                List<String> named = new ArrayList<>();
                Matcher m = QUOTED.matcher(last);
                while (m.find()) named.add(m.group(1));
                eq(expected.get(i), named, l.id + ": the groups named in " + e);
                for (String n : named) ok(names.contains(n), l.id + ": a sound-pair group of sounds.txt: " + n);
            }
        }
        // the word pairs the lessons contrast are pairs of sounds.txt (the drill has them)
        Set<String> pairs = new HashSet<>();
        for (SoundPairs.Group x : SoundPairs.of(sounds.groups, Lang.DE))
            for (SoundPairs.Pair p : x.pairs) {
                pairs.add(p.a + "|" + p.b);
                pairs.add(p.b + "|" + p.a);
            }
        for (String p : Arrays.asList("Pass|Bass", "packen|backen", "Tank|Dank", "Tier|dir", "Kasse|Gasse", "Karten|Garten",
                "Tür|Tier", "küssen|Kissen", "Mütter|Mutter", "schön|schon", "Vögel|Vogel", "Haus|aus", "hier|ihr", "heiß|Eis", "halt|alt"))
            ok(pairs.contains(p), "a pair of sounds.txt: " + p);
    }

    /** The tables follow the lessons' own rules. */
    static void tables(Grammar g) {
        // ch: the ach-Laut after a, o, u, au; the ich-Laut after the other vowels, after l, n, r and in -chen
        Grammar.Lesson ch = g.get("de-sound-ch");
        for (String[] row : ch.table.subList(1, ch.table.size())) eq(chSound(row[0]), row[1], "ch in " + row[0]);
        // ü and ö: the word has the sound; its partner is another word
        Grammar.Lesson um = g.get("de-sound-umlauts");
        for (String[] row : um.table.subList(1, um.table.size())) {
            ok(row[0].toLowerCase(Locale.GERMAN).contains(row[1]), row[0] + " has " + row[1]);
            ok(row[2].equals("lang") || row[2].equals("kurz"), row[0] + ": long or short");
            ok(!row[3].equals(row[0]), row[0] + ": another word to tell apart");
        }
        // h: said at the start of a word or of a part, silent after a vowel
        Grammar.Lesson h = g.get("de-sound-h");
        for (String[] row : h.table.subList(1, h.table.size())) {
            String w = row[0].toLowerCase(Locale.GERMAN);
            int at = w.indexOf('h');
            ok(at >= 0, row[0] + " has an h");
            boolean afterVowel = at > 0 && "aeiouäöü".indexOf(w.charAt(at - 1)) >= 0;
            if (row[1].equals("stumm")) ok(afterVowel, row[0] + ": silent after a vowel");
            else {
                eq("gesprochen", row[1], row[0] + ": said or silent");
                ok(at == 0 || row[2].startsWith("Anfang von "), row[0] + ": said at the start of a word or a part");
            }
        }
        // p, t, k with a breath; b, d, g without
        Grammar.Lesson ps = g.get("de-sound-strong-soft");
        for (String[] row : ps.table.subList(1, ps.table.size())) {
            String first = row[0].substring(0, 1).toLowerCase(Locale.GERMAN);
            eq(first, row[1], row[0] + ": the first letter");
            eq("ptk".contains(first) ? "stark, mit Hauch" : "weich, ohne Hauch", row[2], row[0] + ": strong or soft");
        }
    }

    /** The ch sound of a word by the rule the lesson teaches (its first ch). */
    static String chSound(String word) {
        String w = word.toLowerCase(Locale.GERMAN);
        int at = w.indexOf("ch");
        if (w.endsWith("chen") && at == w.length() - 4 && w.length() > 4 && "aou".indexOf(w.charAt(at - 1)) < 0) return "ich-Laut";
        if (at >= 2 && (w.startsWith("eu", at - 2) || w.startsWith("äu", at - 2))) return "ich-Laut";
        if (at >= 2 && w.startsWith("au", at - 2)) return "ach-Laut";
        char before = w.charAt(at - 1);
        return "aou".indexOf(before) >= 0 ? "ach-Laut" : "ich-Laut";
    }

    /** The older lessons point to the new ones where they meet, and nothing says the opposite. */
    static void links(Grammar g) {
        ok(g.get("de-sound-final-devoicing").see.contains("de-sound-strong-soft"), "the end of a word → the start of a word");
        ok(g.get("de-sound-strong-soft").see.contains("de-sound-final-devoicing"), "the start of a word → the end of a word");
        ok(g.get("de-sound-ig").see.contains("de-sound-ch"), "-ig → the two ch");
        ok(g.get("de-sound-ch").see.contains("de-sound-ig"), "the two ch → -ig");
        ok(g.get("de-sound-vowel-length").see.contains("de-sound-h") && g.get("de-sound-vowel-length").see.contains("de-sound-umlauts"),
                "long and short vowels → h and the umlauts");
        // the same rule as the older lessons: -ig is said with the soft ch; ei / eu are followed by the soft ch
        String ch = String.join(" ", g.get("de-sound-ch").body(Lang.EN));
        ok(ch.contains("billig") && ch.contains("-ig"), "ch: -ig has the soft ch, as in de-sound-ig");
        ok(ch.contains("after l, n and r"), "ch: after l, n, r soft, as in sounds.txt");
        String h = String.join(" ", g.get("de-sound-h").body(Lang.EN));
        ok(h.contains("silent") && h.contains("long"), "h: silent after a vowel and a sign of length, as in de-sound-vowel-length");
        String ps = String.join(" ", g.get("de-sound-strong-soft").body(Lang.EN));
        ok(ps.contains("gelb, Hund, Tag"), "p/t/k: the end of a word as in de-sound-final-devoicing");
    }

    /** The questions made from the lessons: right answers that belong to the lesson. */
    static void questions(Grammar g) throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        int asked = 0;
        for (int seed = 1; seed <= 3; seed++) {
            Exercises ex = new Exercises(g, nouns, deL, de, new Random(seed));
            for (String id : IDS) {
                Grammar.Lesson l = g.get(id);
                List<Exercises.Question> qs = ex.practice(l, 5);
                ok(!qs.isEmpty(), id + ": questions from its examples");
                asked += qs.size();
                for (Exercises.Question q : qs) {
                    eq(id, q.lessonId, id + ": the question belongs to the lesson");
                    if (q.type == Exercises.Question.ORDER) {
                        ok(isExample(l, q.explain), id + ": order: an example sentence: " + q.explain);
                        continue;
                    }
                    ok(q.answer >= 0 && q.answer < q.options.size(), id + ": an answer: " + q.prompt);
                    Set<String> opts = new HashSet<>();
                    for (String o : q.options) ok(opts.add(o.toLowerCase(Locale.ROOT)), id + ": no option twice: " + q.prompt);
                }
            }
        }
        ok(asked > 0, "the sound lessons have practice questions");
    }

    static boolean isExample(Grammar.Lesson l, String s) {
        for (String[] x : l.examples) if (x[0].equals(s)) return true;
        return false;
    }
}
