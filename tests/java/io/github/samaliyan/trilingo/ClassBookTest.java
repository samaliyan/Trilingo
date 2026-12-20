package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/** "My class" (Starten wir! A1): the parser, the validator, and the real plan checked against the app's data. */
public final class ClassBookTest {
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

    public static void main(String[] args) throws IOException {
        parser();
        validator();
        content();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static List<String> sample(int number) {
        List<String> l = new ArrayList<>(Arrays.asList(
                "== " + number + " | Super! | معرفی | Introductions",
                "grammar: de-questions, de-numbers",
                "topics: @countries, languages",
                "dialogues: cafe",
                "stories: Mein Tag; Der erste Kurstag",
                "word: der Name | اسم | name",
                "word: wohnen | زندگی کردن | to live",
                "write: خودت را معرفی کن. | Introduce yourself."));
        return l;
    }

    /** A word line of the plan, for the checks of single words. */
    static ClassBook.Word word(String de) {
        List<String> l = sample(1);
        l.add("word: " + de + " | واژه | word");
        List<ClassBook.Word> ws = ClassBook.parse(l).lektionen.get(0).words;
        return ws.get(ws.size() - 1);
    }

    static void parser() {
        List<String> s = new ArrayList<>(Arrays.asList("# a comment", ""));
        s.addAll(sample(1));
        ClassBook.Result r = ClassBook.parse(s);
        eq(Arrays.asList(), r.errors, "sample: no errors");
        eq(1, r.lektionen.size(), "one Lektion");
        ClassBook.Lektion k = r.lektionen.get(0);
        eq(1, k.number, "number");
        eq("Super!", k.title, "title");
        eq("معرفی", k.subject(Lang.FA), "subject in Persian");
        eq("Introductions", k.subject(Lang.EN), "subject in English");
        eq(Arrays.asList("de-questions", "de-numbers"), k.grammar, "grammar ids");
        eq(Arrays.asList("countries", "languages"), k.topics, "topic ids without @");
        eq(Arrays.asList("cafe"), k.dialogues, "dialogue ids");
        eq(Arrays.asList("Mein Tag", "Der erste Kurstag"), k.stories, "story titles");
        eq(2, k.words.size(), "words");
        eq("der", k.words.get(0).article(), "article");
        eq("Name", k.words.get(0).bare(), "bare noun");
        eq("", k.words.get(1).article(), "a verb has no article");
        eq("wohnen", k.words.get(1).bare(), "bare verb");
        eq("اسم", k.words.get(0).in(Lang.FA), "Persian");
        eq("Introduce yourself.", k.writing.get(0).in(Lang.EN), "writing task in English");
        eq("خودت را معرفی کن.", k.writing.get(0).in(Lang.FA), "writing task in Persian");
        eq(k, ClassBook.byNumber(r.lektionen, 1), "by number");
        eq(null, ClassBook.byNumber(r.lektionen, 2), "by number: none");
        // empty lists are fine
        List<String> empty = sample(1);
        empty.set(3, "dialogues:");
        eq(0, ClassBook.parse(empty).lektionen.get(0).dialogues.size(), "an empty list");
        // CRLF and a BOM
        List<String> crlf = new ArrayList<>();
        for (String x : sample(1)) crlf.add(x + "\r");
        crlf.set(0, "\uFEFF" + crlf.get(0));
        eq(1, ClassBook.parse(crlf).lektionen.size(), "CRLF and BOM");
        // malformed lines: that Lektion is left out, the next one kept, the line reported
        String[] bad = {
                "word: der Name | اسم",                  // a part missing
                "word: | اسم | name",                     // no German
                "word: der name | اسم | name",           // article + small letter
                "write: only one part",                   // no English
                "grammar: de-questions, De Numbers",     // a bad id
                "topics: @, colors",                      // an empty id
                "stories: Mein Tag;",                     // an empty title
                "grammar: de-x",                          // grammar twice
                "something else",                         // unknown line
                "colour: red",                            // unknown key
        };
        for (String b : bad) {
            List<String> two = new ArrayList<>(sample(1));
            two.add(3, b);
            two.addAll(sample(2));
            r = ClassBook.parse(two);
            eq(1, r.lektionen.size(), "bad line left out: " + b);
            ok(r.lektionen.size() == 1 && r.lektionen.get(0).number == 2, "the next Lektion kept: " + b);
            ok(!r.errors.isEmpty() && r.errors.get(0).startsWith("line 4:"), "the bad line's number: " + b + " " + r.errors);
        }
        // bad heads
        for (String h : new String[]{"== x | Super! | معرفی | Intro", "== 0 | Super! | معرفی | Intro",
                "== 1 | Super! | معرفی", "== 1 |  | معرفی | Intro", "==", "== -3 | a | b | c"}) {
            List<String> l = sample(1);
            l.set(0, h);
            r = ClassBook.parse(l);
            eq(0, r.lektionen.size(), "bad head: " + h);
            ok(!r.errors.isEmpty(), "bad head reported: " + h);
        }
        // text before the first Lektion; the same number twice
        r = ClassBook.parse(Arrays.asList("word: der Name | اسم | name"));
        ok(!r.errors.isEmpty() && r.lektionen.isEmpty(), "text before a Lektion");
        List<String> twice = sample(1);
        twice.addAll(sample(1));
        r = ClassBook.parse(twice);
        eq(1, r.lektionen.size(), "the same number twice: the first kept");
        eq(1, r.errors.size(), "the same number twice reported");
        // no crash on nothing or odd input
        eq(0, ClassBook.parse(new ArrayList<>()).lektionen.size(), "nothing");
        eq(0, ClassBook.parse(Arrays.asList("==|||", "|||", ":", "word:", "write:|")).lektionen.size(), "odd input");
        eq(0, ClassBook.parse(Arrays.asList((String) null)).lektionen.size(), "a null line");
        // the optional plural and theme of a word
        List<String> pl = sample(1);
        pl.add("word: die Mutter | مادر | mother | Mütter | Familie");
        pl.add("word: das Obst | میوه | fruit | - | Essen");
        pl.add("word: kochen | آشپزی کردن | to cook");
        List<ClassBook.Lektion> pk = ClassBook.parse(pl).lektionen;
        eq(1, pk.size(), "plural and theme: parsed");
        List<ClassBook.Word> pw = pk.get(0).words;
        ClassBook.Word mutter = pw.get(pw.size() - 3), obst = pw.get(pw.size() - 2), kochen = pw.get(pw.size() - 1);
        eq("Mütter", mutter.plural, "plural");
        eq("Familie", mutter.theme, "theme");
        ok(mutter.hasPlural(), "has a plural");
        ok(!obst.hasPlural(), "\"-\": no plural");
        eq("", kochen.plural, "no plural given");
        eq("", kochen.theme, "no theme given");
        List<String> badPl = sample(1);
        badPl.add("word: kochen | آشپزی کردن | to cook | Kochen");
        eq(0, ClassBook.parse(badPl).lektionen.size(), "a plural on a word without an article is a damaged line");
        List<String> six = sample(1);
        six.add("word: die Mutter | مادر | mother | Mütter | Familie | x");
        eq(0, ClassBook.parse(six).lektionen.size(), "six parts is a damaged line");
    }

    static void validator() {
        List<String> l = new ArrayList<>();
        l.addAll(sample(1));
        l.addAll(sample(2));
        List<ClassBook.Lektion> book = ClassBook.parse(l).lektionen;
        Set<String> g = new HashSet<>(Arrays.asList("de-questions", "de-numbers"));
        Set<String> t = new HashSet<>(Arrays.asList("countries", "languages"));
        Set<String> d = new HashSet<>(Arrays.asList("cafe"));
        Set<String> st = new HashSet<>(Arrays.asList("Mein Tag", "Der erste Kurstag"));
        List<String> p = ClassBook.problems(book, g, t, d, st, w -> true);
        // only the word counts are wrong in the sample (2 words, not 25)
        eq(2, p.size(), "two Lektionen with too few words: " + p);
        ok(p.get(0).contains("words"), "too few words");
        // unknown ids and titles are reported, each once
        p = ClassBook.problems(book, new HashSet<>(Arrays.asList("de-questions")), new HashSet<>(), new HashSet<>(),
                new HashSet<>(Arrays.asList("Mein Tag")), w -> !w.de.equals("wohnen"));
        int grammar = 0, topic = 0, dialogue = 0, story = 0, word = 0;
        for (String x : p) {
            if (x.contains("grammar lesson \"de-numbers\"")) grammar++;
            if (x.contains("word group")) topic++;
            if (x.contains("conversation \"cafe\"")) dialogue++;
            if (x.contains("story \"Der erste Kurstag\"")) story++;
            if (x.contains("wohnen is not in")) word++;
        }
        eq(2, grammar, "unknown grammar id (in both Lektionen)");
        eq(4, topic, "unknown topic ids");
        eq(2, dialogue, "unknown dialogue id");
        eq(2, story, "unknown story");
        eq(2, word, "unknown word");
        // numbering, duplicate words, writing tasks
        List<String> one = sample(3);
        one.add("word: der Name | نام | name");
        one.add("write: الف | b");
        one.add("write: ب | c");
        p = ClassBook.problems(ClassBook.parse(one).lektionen, null, null, null, null, null);
        String all = String.join("\n", p);
        ok(all.contains("expected number 1"), "numbered from 1: " + all);
        ok(all.contains("der Name is there twice"), "a word twice: " + all);
        ok(all.contains("writing tasks, not 3"), "too many writing tasks: " + all);
        List<String> same = sample(1);
        same.set(3, "dialogues: cafe, cafe");
        ok(String.join("\n", ClassBook.problems(ClassBook.parse(same).lektionen, null, null, d, null, null)).contains("named twice"),
                "an id twice");
        eq(Arrays.asList("no Lektion"), ClassBook.problems(new ArrayList<>(), null, null, null, null, null), "an empty plan");
    }

    // ------------------------------------------------------------------ the real plan

    static void content() throws IOException {
        ClassBook.Result r;
        try (InputStream in = new FileInputStream(A + ClassBook.FILE)) {
            r = ClassBook.read(in);
        }
        for (String e : r.errors) System.out.println("  " + e);
        eq(0, r.errors.size(), ClassBook.FILE + ": no format errors");
        eq(12, r.lektionen.size(), "12 Lektionen");
        for (int i = 0; i < r.lektionen.size(); i++) eq(i + 1, r.lektionen.get(i).number, "Lektion numbers in order");
        eq("Super!", r.lektionen.get(0).title, "Lektion 1's title");
        eq("Beruf und Leben", r.lektionen.get(11).title, "Lektion 12's title");

        Set<String> grammar = new HashSet<>();
        int order = 0;
        for (File f : new File(A + "grammar").listFiles()) {
            if (!f.getName().startsWith("de_")) continue;
            try (InputStream in = new FileInputStream(f)) {
                for (Grammar.Lesson l : Grammar.parse(in, order)) grammar.add(l.id);
            }
            order += 1000;
        }
        ok(grammar.contains("de-ja-nein-doch") && grammar.contains("de-compound-nouns") && grammar.contains("de-genitive-names"),
                "the new grammar lessons are read");
        Set<String> topics = new HashSet<>();
        try (InputStream in = new FileInputStream(A + "topics.txt")) {
            for (Topics.Topic t : Topics.read(in).all) topics.add(t.id);
        }
        Set<String> dialogues = new HashSet<>();
        try (InputStream in = new FileInputStream(A + "dialogues.txt")) {
            for (Dialogues.Dialogue d : Dialogues.read(in).dialogues) dialogues.add(d.id);
        }
        for (String id : new String[]{"course-introductions", "greetings-goodbye", "flea-market", "personal-details-phone", "dream-job"}) {
            ok(dialogues.contains(id), "the new conversation " + id);
        }
        Set<String> stories = new HashSet<>();
        try (InputStream in = new FileInputStream(A + "stories_de.txt")) {
            for (Stories.Story s : Stories.read(in)) if (s.level.equals("A1") || s.level.equals("A2")) stories.add(s.title);
        }

        // the app's word data: the offline dictionary, the German word list, and the nouns with their articles
        Set<String> dict = new HashSet<>(), notNoun = new HashSet<>();
        for (String line : Files.readAllLines(Paths.get(A + "dict_de.txt"), StandardCharsets.UTF_8)) {
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            dict.add(line.substring(0, tab).toLowerCase(Locale.GERMAN));
            // a word the dictionary has, as written, as something other than a common noun (Sie: pronoun, Polen: name)
            for (String part : line.substring(tab + 1).split("\t")) {
                if (!part.startsWith("en=")) continue;
                for (String sense : part.substring(3).split(";")) {
                    if (!sense.startsWith("noun:")) notNoun.add(line.substring(0, tab));
                }
            }
        }
        Set<String> list = new HashSet<>();
        for (String line : Files.readAllLines(Paths.get(A + "words_de.txt"), StandardCharsets.UTF_8)) {
            list.add(line.trim().toLowerCase(Locale.GERMAN));
        }
        Nouns nouns;
        try (InputStream in = new FileInputStream(A + "de_nouns.txt")) {
            nouns = Nouns.read(in);
        }
        List<String> wrong = new ArrayList<>();
        Predicate<ClassBook.Word> known = w -> {
            String bare = w.bare(), low = bare.toLowerCase(Locale.GERMAN);
            Nouns.Info n = Character.isUpperCase(bare.charAt(0)) ? nouns.exact(bare) : null;
            if (!w.article().isEmpty()) {
                // a noun: in the noun data, with the article the data gives it
                if (n == null) return false;
                if (!Arrays.asList(n.articles().split(" / ")).contains(w.article())) {
                    wrong.add(w.de + " (the data says " + n.articles() + ")");
                    return false;
                }
                return dict.contains(low) || list.contains(low) || n.noun.equals(bare);
            }
            // Polen (the country; the noun data has it as the plural of Pole) or Rom (the city; also a noun): fine
            // without an article when the dictionary has the word as a name or another kind of word
            if (n != null && !notNoun.contains(bare)) {
                wrong.add(w.de + " (a noun without its article)");
                return false;
            }
            return dict.contains(low) || list.contains(low);
        };
        List<String> p = ClassBook.problems(r.lektionen, grammar, topics, dialogues, stories, known);
        for (String x : p) System.out.println("  " + x);
        for (String x : wrong) System.out.println("  " + x);
        eq(0, p.size(), ClassBook.FILE + ": no problems");

        // each Lektion links something of every kind and has its words in three languages
        int words = 0;
        for (ClassBook.Lektion k : r.lektionen) {
            String at = "Lektion " + k.number + ": ";
            ok(!k.topics.isEmpty(), at + "word groups");
            ok(!k.dialogues.isEmpty(), at + "conversations");
            ok(!k.stories.isEmpty(), at + "stories");
            for (ClassBook.Word w : k.words) {
                ok(w.fa.matches(".*[\\u0600-\\u06FF].*"), at + w.de + ": Persian in Persian letters");
                ok(!w.en.matches(".*[\\u0600-\\u06FF].*"), at + w.de + ": English without Persian letters");
            }
            for (ClassBook.Prompt x : k.writing) {
                ok(x.fa.matches(".*[\\u0600-\\u06FF].*"), at + "the writing task in Persian");
                ok(!x.en.matches(".*[\\u0600-\\u06FF].*"), at + "the writing task in English");
            }
            words += k.words.size();
        }
        ok(words >= 12 * ClassBook.MIN_WORDS, "words in all: " + words);
        // Lektion 1's place names the noun data also has as nouns (Polen: Pole's plural; Rom), and the formal Sie
        List<String> first = new ArrayList<>();
        for (ClassBook.Word w : r.lektionen.get(0).words) first.add(w.de);
        ok(first.contains("Polen") && first.contains("Rom"), "Lektion 1: Polen and Rom");
        ok(known.test(word("Polen")) && known.test(word("Rom")), "Polen and Rom: names, fine without an article");
        ok(!known.test(word("Tisch")), "still: a common noun without its article is not");
        ok(nouns.exact("Sie") == null, "Sie is no noun in the data (the formal pronoun)");
        boolean formal = false;
        for (ClassBook.Word w : r.lektionen.get(0).words) formal |= w.de.equals("sie") && w.en.contains("you (formal)");
        ok(formal, "Lektion 1: sie also gives the formal Sie (one card: the app does not tell sie from Sie)");
    }
}
