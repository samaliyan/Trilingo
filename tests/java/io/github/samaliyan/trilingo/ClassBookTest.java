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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
        kindsAndSearch();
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
                "write: خودت را معرفی کن. | Introduce yourself.",
                "can: گفتن اسم خود | Say your name",
                "ask: Wie heißt du? | Ich heiße …. | اسمت چیست؟ | What is your name?",
                "tip: Frau و Herr با نام خانوادگی | Frau and Herr go with the family name | words"));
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
                "group: Wetter | آب و هوا",               // a word group without its English name
                "group: | آب و هوا | Weather",            // a word group without its German name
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
        // what the Lektion teaches to do, the questions to ask (with an answer), notes on its words
        ClassBook.Lektion one = ClassBook.parse(sample(1)).lektionen.get(0);
        eq(1, one.can.size(), "a can-do line");
        eq("Say your name", one.can.get(0).in(Lang.EN), "the can-do line in English");
        eq(1, one.ask.size(), "a question");
        eq("Wie heißt du?", one.ask.get(0).de, "the question");
        eq("Ich heiße ….", one.ask.get(0).answer, "its answer");
        eq("اسمت چیست؟", one.ask.get(0).meaning(Lang.FA), "what it means in Persian");
        eq("What is your name?", one.ask.get(0).meaning(Lang.EN), "what it means in English");
        eq(1, one.tips.size(), "a tip");
        for (String damaged : new String[]{"ask: Wie heißt du? | Ich heiße …. | اسمت چیست؟", "ask: Wie heißt du | Ich heiße …. | اسمت چیست؟ | What?",
                "ask: Wie heißt du? |  | اسمت چیست؟ | What is your name?", "can: فقط فارسی", "tip: a | b | c"}) {
            List<String> l = sample(1);
            l.add(damaged);
            eq(0, ClassBook.parse(l).lektionen.size(), "a damaged line: " + damaged);
        }
        List<String> noAsk = new ArrayList<>(sample(1));
        noAsk.removeIf(x -> x.startsWith("ask:"));
        ok(String.join("\n", ClassBook.problems(ClassBook.parse(noAsk).lektionen, null, null, null, null, null)).contains("questions, not 0"),
                "a Lektion with no question is reported");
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

    static ClassBook.Word firstWord(List<ClassPlan.Hit> hits) {
        for (ClassPlan.Hit x : hits) if (x.kind == ClassPlan.HIT_WORD) return x.word;
        return null;
    }

    /** The grammar lessons of the app. */
    static Grammar grammar() throws IOException {
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        return new Grammar(all);
    }

    /**
     * The notes: each has a kind and can be ticked; and "which small word with what": each search finds the note that
     * teaches it, before the questions, and the grammar lessons with it.
     */
    static void notes(List<ClassBook.Lektion> book) throws IOException {
        Grammar g = grammar();
        String[][] taught = {{"um", "um acht Uhr"}, {"am", "am Montag"}, {"im", "im Sommer"}, {"bei", "bei Siemens"}, {"als", "als Koch"},
                {"nach", "nach Hause"}, {"mit", "mit dem Bus"}, {"seit", "seit acht Jahren"}, {"vor", "vor der Arbeit"},
                {"zwischen", "zwischen Bonn und Köln"}, {"für", "für meinen Hund"}, {"auf", "auf dem Balkon"}, {"denn", "Wo wohnst du denn"},
                {"doch", "Das ist doch Reis"}, {"so um", "so um eins"}, {"ab", "ab 80 Euro"}, {"Lieblings", "der Lieblingsfilm"},
                {"halb", "halb acht"}, {"zu Hause", "zu Hause"}, {"schon", "Es ist schon elf"}};
        for (String[] x : taught) {
            List<ClassPlan.Hit> h = ClassPlan.search(book, x[0], id -> g.get(id).title(Lang.EN), id -> g.get(id).body(Lang.EN), ClassPlan.PER_KIND);
            int at = 0, found = -1, lessons = 0;
            boolean early = false;
            for (ClassPlan.Hit y : h) {
                if (y.kind == ClassPlan.HIT_TIP) {
                    at++;
                    if (found < 0 && y.text.contains(x[1])) found = at;
                } else if (y.kind == ClassPlan.HIT_QUESTION || y.kind == ClassPlan.HIT_CAN) early |= at == 0;
                if (y.kind == ClassPlan.HIT_GRAMMAR) lessons++;
            }
            ok(found > 0, x[0] + ": the note with " + x[1] + " is found (" + at + " notes)");
            ok(!early, x[0] + ": the notes come before the questions");
            if (!x[0].equals("so um") && !x[0].equals("Lieblings")) ok(lessons > 0, x[0] + ": a grammar lesson has it");
        }
        // a lesson that has the query only in its text says where
        boolean line = false;
        for (ClassPlan.Hit y : ClassPlan.search(book, "hunderteins", id -> g.get(id).title(Lang.EN), id -> g.get(id).body(Lang.EN), 5))
            line |= y.kind == ClassPlan.HIT_GRAMMAR && y.line.contains("hunderteins");
        ok(line, "hunderteins: the line of the lesson on numbers");
        eq("short", ClassPlan.around("short", "o", 20), "a short line whole");
        String cut = ClassPlan.around("one two three four five six seven eight nine ten eleven twelve thirteen", "nine", 30);
        ok(cut.contains("nine") && cut.startsWith("… ") && cut.endsWith(" …") && cut.length() < 40, "a long line around the word: " + cut);
        String far = "eins zwei drei vier fünf sechs sieben acht neun zehn elf zwölf ";
        ok(ClassPlan.around(far + "das ist sehr schön heute", "schoen", 24).contains("schön"), "oe finds ö in a cut line");
        ok(ClassPlan.around(far + "ein Geschenk für dich", "fuer", 24).contains("für"), "ue finds ü in a cut line");
        ok(ClassPlan.around(far + "این جمله گفته می\u200cشود و بس", "میشود", 24).contains("می\u200cشود"), "without the half space");
        ok(ClassPlan.around(far + "این جمله گفته می شود و بس", "میشود", 24).contains("می شود"), "nor the space");
        cut = ClassPlan.around("Datum und Uhrzeit am Montag und um acht Uhr abends in der Schule", "um", 24);
        ok(cut.contains(" um "), "the word itself, not Datum: " + cut);
        Map<String, Integer> of = new HashMap<>();
        int n = 0;
        for (ClassBook.Lektion k : book) for (ClassBook.Prompt t : k.tips) {
            of.merge(t.kind, 1, Integer::sum);
            n++;
        }
        System.out.println(n + " notes " + of);
        eq(new HashSet<>(ClassBook.NOTE_KINDS), of.keySet(), "the kinds of notes");
        ClassBook.Lektion one = book.get(0);
        Set<String> known = new HashSet<>(Arrays.asList(ClassPlan.noteKey(one, one.tips.get(0))));
        eq(one.tips.size() - 1, ClassPlan.notes(one, "", known).size(), "a ticked note is not open");
        eq(one.tips.size(), ClassPlan.notes(one, "", null).size(), "all of them");
        for (ClassBook.Prompt t : ClassPlan.notes(one, "prep", null)) eq("prep", t.kind, "one kind only");
        List<String> odd = new ArrayList<>(sample(1));
        int errors = ClassBook.parse(odd).errors.size();
        odd.add("tip: a | b | odd");
        eq(errors + 1, ClassBook.parse(odd).errors.size(), "an unknown kind is an error");
        odd.set(odd.size() - 1, "can: a | b | prep");
        eq(errors + 1, ClassBook.parse(odd).errors.size(), "a can-do line has no kind");
    }

    static int count(List<ClassPlan.Hit> hits, int kind) {
        int n = 0;
        for (ClassPlan.Hit h : hits) if (h.kind == kind) n++;
        return n;
    }

    /** The Words part's filter (der, die, das, verbs …) and the search of the whole book. */
    static void kindsAndSearch() throws IOException {
        // word groups: named in Persian and English, each for a theme the words have
        List<String> g = sample(1);
        g.add("word: das Wetter | آب و هوا | weather | | Wetter");
        g.add("group: Wetter | آب و هوا | Weather");
        ClassBook.Lektion gk = ClassBook.parse(g).lektionen.get(0);
        ok(gk.group("Wetter") != null && gk.group("Wetter").en.equals("Weather"), "a word group's name");
        ok(gk.group("") == null && gk.group("Farben") == null, "no name for no theme, or a theme not named");
        ok(!String.join("\n", ClassBook.problems(ClassBook.parse(g).lektionen, null, null, null, null, null)).contains("group"),
                "a named group: no problem with it");
        g.add("group: Wetter | هوا | The weather");
        ok(ClassBook.parse(g).lektionen.isEmpty(), "a word group named twice: the Lektion left out");
        g.remove(g.size() - 1);
        g.add("group: Farben | رنگ‌ها | Colours");
        ok(String.join("\n", ClassBook.problems(ClassBook.parse(g).lektionen, null, null, null, null, null)).contains("no word has the group Farben"),
                "a group no word has");
        g.remove(g.size() - 1);
        g.add("word: rot | قرمز | red | | Farben");
        ok(String.join("\n", ClassBook.problems(ClassBook.parse(g).lektionen, null, null, null, null, null)).contains("Farben has no group"),
                "a theme with no group line");

        eq(ClassPlan.KIND_DER, ClassPlan.kind(word("der Name")), "der Name: der");
        eq(ClassPlan.KIND_DIE, ClassPlan.kind(word("die Frau")), "die Frau: die");
        eq(ClassPlan.KIND_DAS, ClassPlan.kind(word("das Auto")), "das Auto: das");
        List<String> l = sample(1);
        l.add("word: heißen | نام داشتن | to be called");
        l.add("word: können | توانستن | can, to be able to");
        l.add("word: möchten | می‌خواهم | would like");
        l.add("word: sich vorstellen | خود را معرفی کردن | to introduce oneself");
        l.add("word: modern | مدرن | modern");
        l.add("word: Wie bitte? | ببخشید؟ | Pardon?");
        l.add("word: Guten Tag | روز بخیر | good day");
        List<ClassBook.Word> ws = ClassBook.parse(l).lektionen.get(0).words;
        int[] want = {ClassPlan.KIND_DER, ClassPlan.KIND_VERB, ClassPlan.KIND_VERB, ClassPlan.KIND_VERB, ClassPlan.KIND_VERB,
                ClassPlan.KIND_VERB, ClassPlan.KIND_OTHER, ClassPlan.KIND_PHRASE, ClassPlan.KIND_PHRASE};
        for (int i = 0; i < want.length; i++) eq(want[i], ClassPlan.kind(ws.get(i)), "the kind of " + ws.get(i).de);
        eq(1, ClassPlan.ofKind(ws, ClassPlan.KIND_DER).size(), "the der words");
        eq(ws.size(), ClassPlan.ofKind(ws, -1).size(), "all words");

        List<ClassBook.Lektion> book;
        try (InputStream in = new FileInputStream(A + ClassBook.FILE)) {
            book = ClassBook.read(in).lektionen;
        }
        ClassBook.Word w = firstWord(ClassPlan.search(book, "madchen", null, null, 50));
        ok(w != null && w.de.equals("das Mädchen"), "madchen finds das Mädchen, without the umlaut");
        w = firstWord(ClassPlan.search(book, "Tisch", null, null, 50));
        ok(w != null && w.bare().equals("Tisch"), "Tisch first for Tisch, before Tischtennis");
        List<ClassPlan.Hit> h;
        h = ClassPlan.search(book, "خانواده", null, null, 50);
        ok(count(h, ClassPlan.HIT_WORD) > 0, "Persian finds words: " + count(h, ClassPlan.HIT_WORD));
        h = ClassPlan.search(book, "e", null, null, 50);
        eq(0, h.size(), "one letter finds nothing");
        h = ClassPlan.search(book, "a", null, null, 50);
        eq(0, h.size(), "one letter finds nothing (a)");
        ok(!ClassPlan.searchable("a") && !ClassPlan.searchable(" ?! ") && ClassPlan.searchable("ab"), "searchable from two letters");
        h = ClassPlan.search(book, "en", null, null, 5);
        for (int kind = ClassPlan.HIT_LEKTION; kind <= ClassPlan.HIT_TIP; kind++)
            ok(count(h, kind) <= 6, "at most the number asked for, and one more, of a kind: " + count(h, kind));
        // the very word typed comes first: "ich" the word, not 60 questions and can-do lines with ich in them
        h = ClassPlan.search(book, "ich", null, null, ClassPlan.PER_KIND);
        ok(h.get(0).kind == ClassPlan.HIT_WORD && h.get(0).word.de.equals("ich"), "ich: the word ich first, not " + h.get(0).kind);
        // the kinds in their order, after a kind with the word itself
        h = ClassPlan.search(book, "essen", id -> id.equals("de-present-regular") ? "Present tense: regular verbs" : null, null, 200);
        ok(h.get(0).kind == ClassPlan.HIT_WORD && h.get(0).word.de.equals("essen"), "essen: the word essen first");
        ok(count(h, ClassPlan.HIT_LEKTION) > 0, "essen: the Lektion Essen und Trinken found too");
        h = ClassPlan.search(book, "um", id -> id.equals("de-time-prepositions") ? "Time prepositions: am, um, im" : null, null, 50);
        ok(count(h, ClassPlan.HIT_GRAMMAR) > 0, "um: the grammar lesson on am, um and im found");
        List<Integer> kinds = Arrays.asList(ClassPlan.HIT_LEKTION, ClassPlan.HIT_GROUP, ClassPlan.HIT_WORD, ClassPlan.HIT_TIP,
                ClassPlan.HIT_GRAMMAR, ClassPlan.HIT_QUESTION, ClassPlan.HIT_CAN);
        for (int i = 1; i < h.size(); i++)
            if (h.get(i - 1).kind != ClassPlan.HIT_WORD)
                ok(kinds.indexOf(h.get(i - 1).kind) <= kinds.indexOf(h.get(i).kind), "after the word, the kinds in order");
        for (ClassPlan.Hit x : h) ok(x.rank % ClassPlan.IN_LESSON < 3, "um is not looked for inside Datum: " + x.text);
        notes(book);
        // a Persian word typed without its half space, or with a space for it
        String half = null;
        for (ClassBook.Lektion k : book) for (ClassBook.Word x : k.words) if (half == null && x.fa.matches("[^ ،(]+\u200c[^ ،(]+.*")) half = x.fa.split("[ ،(]")[0];
        ok(half != null, "a Persian word with a half space");
        if (half != null) {
            ok(count(ClassPlan.search(book, half.replace("\u200c", ""), null, null, 50), ClassPlan.HIT_WORD) > 0, "found without the half space: " + half);
            ok(count(ClassPlan.search(book, half.replace("\u200c", " "), null, null, 50), ClassPlan.HIT_WORD) > 0, "found with a space for it: " + half);
        }
        // ae for ä: Gruesse finds Grüße words, maedchen finds Mädchen
        w = firstWord(ClassPlan.search(book, "maedchen", null, null, 50));
        ok(w != null && w.de.equals("das Mädchen"), "maedchen finds das Mädchen");
        // a word group by its Persian, English or German name, before the words in it
        String[][] groups = {{"آب و هوا", "Wetter"}, {"وسایل نقلیه", "Verkehrsmittel"}, {"weather", "Wetter"},
                {"روزهای هفته", "Wochentage"}, {"روز های هفته", "Wochentage"}, {"جهت", "Himmelsrichtungen"},
                {"Verkehrsmittel", "Verkehrsmittel"}, {"means of transport", "Verkehrsmittel"}, {"ماه ها", "Monate"}};
        for (String[] x : groups) {
            h = ClassPlan.search(book, x[0], null, null, ClassPlan.PER_KIND);
            ClassPlan.Hit first = null;
            for (ClassPlan.Hit y : h) if (first == null && y.kind == ClassPlan.HIT_GROUP) first = y;
            ok(first != null && first.text.equals(x[1]), x[0] + " finds the word group " + x[1]);
            ok(!h.isEmpty() && h.get(0).kind == ClassPlan.HIT_GROUP, x[0] + ": the group before its words");
        }
        // the whole book by kind: every Lektion's questions, can-do lines, tips, words of each kind …
        int asks = 0, cans = 0, tipN = 0, groupN = 0, wordN = 0;
        Set<String> lessons = new HashSet<>();
        for (ClassBook.Lektion k : book) {
            asks += k.ask.size();
            cans += k.can.size();
            tipN += k.tips.size();
            groupN += k.groups.size();
            wordN += k.words.size();
            lessons.addAll(k.grammar);
        }
        eq(asks, ClassPlan.everything(book, ClassPlan.ALL_QUESTIONS).size(), "all the questions");
        eq(cans, ClassPlan.everything(book, ClassPlan.ALL_CAN).size(), "all the can-do lines");
        eq(tipN, ClassPlan.everything(book, ClassPlan.ALL_TIPS).size(), "all the tips");
        eq(groupN, ClassPlan.everything(book, ClassPlan.ALL_GROUPS).size(), "all the word groups");
        eq(lessons.size(), ClassPlan.everything(book, ClassPlan.ALL_GRAMMAR).size(), "every grammar lesson once");
        int byKind = 0;
        for (int what : new int[]{ClassPlan.ALL_DER, ClassPlan.ALL_DIE, ClassPlan.ALL_DAS, ClassPlan.ALL_VERBS,
                ClassPlan.ALL_PHRASES, ClassPlan.ALL_OTHER}) {
            for (ClassPlan.Hit x : ClassPlan.everything(book, what))
                ok(ClassPlan.kind(x.word) == ClassPlan.wordKind(what), x.word.de + ": of the kind asked for");
            byKind += ClassPlan.everything(book, what).size();
        }
        eq(wordN, byKind, "every word in one kind");
        h = ClassPlan.everything(book, ClassPlan.ALL_QUESTIONS);
        for (int i = 1; i < h.size(); i++) ok(h.get(i - 1).lektion.number <= h.get(i).lektion.number, "in the book's order");
        ok(ClassPlan.lektionenOf(book, "de-time-prepositions").containsAll(Arrays.asList(4, 5, 7, 10, 12)),
                "the time prepositions lesson in Lektion 4, 5, 7, 10, 12: " + ClassPlan.lektionenOf(book, "de-time-prepositions"));
        ok(ClassPlan.lektionenOf(book, ClassPlan.WHICH_WORD).containsAll(Arrays.asList(1, 4, 5, 6, 7, 8, 10, 11, 12)),
                "which word with what: in every Lektion with prepositions: " + ClassPlan.lektionenOf(book, ClassPlan.WHICH_WORD));
        // the verbs with a prefix: the separable ones (an|rufen) first, then the ones that stay on (verstehen)
        h = ClassPlan.everything(book, ClassPlan.ALL_PREFIXES);
        Map<String, String> pre = new HashMap<>();
        for (ClassPlan.Hit x : h) pre.put(x.word.de, x.text + (x.rank == 0 ? "|" : "-"));
        eq("an|", pre.get("anrufen"), "anrufen: an comes off");
        eq("auf|", pre.get("aufstehen"), "aufstehen: auf comes off");
        eq("ein|", pre.get("einkaufen"), "einkaufen: ein comes off");
        eq("fern|", pre.get("fernsehen"), "fernsehen: fern comes off");
        eq("ein|", pre.get("einladen"), "einladen: ein comes off");
        eq("weh|", pre.get("wehtun"), "wehtun: weh comes off (es tut weh)");
        eq("krank|", pre.get("krankschreiben"), "krankschreiben: krank comes off");
        eq("tut weh · tat weh · hat wehgetan", GermanVerbs.principalParts("wehtun"), "wehtun: its forms");
        eq("schreibt krank · schrieb krank · hat krankgeschrieben", GermanVerbs.principalParts("krankschreiben"),
                "krankschreiben: its forms");
        eq("ver-", pre.get("verstehen"), "verstehen: ver stays on");
        eq("be-", pre.get("besuchen"), "besuchen: be stays on");
        eq("über-", pre.get("übersetzen"), "übersetzen: über stays on");
        ok(!pre.containsKey("gehen") && !pre.containsKey("kennen"), "a verb with no prefix is not there");
        for (int i = 1; i < h.size(); i++) {
            ClassPlan.Hit a = h.get(i - 1), b = h.get(i);
            ok(a.rank < b.rank || a.rank == b.rank && a.text.compareTo(b.text) <= 0, "by prefix, the separable ones first");
        }
        // the plurals: every noun with a plural once, grouped by how its plural is made, in the book's order
        h = ClassPlan.everything(book, ClassPlan.ALL_PLURALS);
        Map<String, Integer> pl = new HashMap<>();
        Set<String> nounsWithPlural = new HashSet<>();
        for (ClassBook.Lektion k : book)
            for (ClassBook.Word nw : k.words) if (!nw.article().isEmpty() && !nw.plural.isEmpty()) nounsWithPlural.add(nw.de);
        for (ClassPlan.Hit x : h) ok(pl.put(x.word.de, x.rank) == null, x.word.de + ": once among the plurals");
        eq(nounsWithPlural.size(), h.size(), "every noun with its plural given");
        for (int i = 1; i < h.size(); i++) {
            ClassPlan.Hit a = h.get(i - 1), b = h.get(i);
            ok(a.rank < b.rank || a.rank == b.rank && a.lektion.number <= b.lektion.number, "plurals: by group, then book order");
        }
        String[][] plurals = {{"der Tisch", "e"}, {"die Stadt", "uml-e"}, {"der Apfelsaft", "uml-e"}, {"das Kind", "er"},
                {"das Haus", "uml-er"}, {"das Krankenhaus", "uml-er"}, {"die Lampe", "en"}, {"die Frau", "en"},
                {"die Kollegin", "nen"}, {"das Kino", "s"}, {"das Zimmer", "same"}, {"der Apfel", "uml"},
                {"die Mutter", "uml"}, {"das Museum", "other"}, {"die Firma", "other"}, {"die Milch", "none"},
                {"der Freund", "e"}};
        String[] names = {"e", "uml-e", "er", "uml-er", "en", "nen", "s", "same", "uml", "other", "none"};
        for (String[] x : plurals) {
            Integer at = pl.get(x[0]);
            ok(at != null, x[0] + ": among the plurals");
            if (at != null) eq(x[1], names[at], x[0] + ": its plural group");
        }
        eq("Häus", ClassPlan.umlaut("Haus"), "umlaut: au → äu");
        eq("Mütter", ClassPlan.umlaut("Mutter"), "umlaut: the last a, o or u");
        eq("Freund", ClassPlan.umlaut("Freund"), "umlaut: eu takes none");
        eq("Ärzt", ClassPlan.umlaut("Arzt"), "umlaut: a capital letter");
        eq("Tisch", ClassPlan.umlaut("Tisch"), "umlaut: no a, o or u");
        eq(-1, ClassPlan.pluralPattern(new ClassBook.Word("gehen", "رفتن", "to go", "", "")), "a verb has no plural group");
        eq(ClassPlan.PL_E, ClassPlan.pluralPattern(new ClassBook.Word("der Balkon", "بالکن", "balcony", "Balkone / Balkons", "")),
                "of two plurals the first counts");
        eq(ClassPlan.KIND_OTHER, ClassPlan.kind(new ClassBook.Word("gerne", "با کمال میل", "gladly; to like doing", "", "")),
                "gerne (gladly; to like doing) is no verb");
        eq("madchen", ClassPlan.fold("Ma\u0308dchen"), "fold: an umlaut made of two characters");
        eq("present tense regular verbs", ClassPlan.fold("Present tense: regular verbs"), "fold: punctuation as space");
        eq("madchen strasse", ClassPlan.fold("Mädchen Straße"), "fold: umlauts and ß");
        eq("کتاب ها", ClassPlan.fold("كتاب\u200cها"), "fold: Arabic letters and the half space");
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
        // every Lektion: what it teaches to do, the questions to ask and answer, in German, Persian and English
        for (ClassBook.Lektion k : r.lektionen) {
            String at = "Lektion " + k.number + ": ";
            ok(k.can.size() >= 6, at + "6 or more can-do lines, not " + k.can.size());
            ok(k.ask.size() >= 10, at + "10 or more questions, not " + k.ask.size());
            for (ClassBook.Prompt c : k.can) ok(Text.hasPersian(c.fa) && !Text.hasPersian(c.en), at + "can-do in Persian and English: " + c.en);
            for (ClassBook.Prompt c : k.tips) ok(Text.hasPersian(c.fa) && !Text.hasPersian(c.en), at + "tip in Persian and English: " + c.en);
            for (ClassBook.Question q : k.ask) {
                ok(!Text.hasPersian(q.de) && !Text.hasPersian(q.answer), at + "question and answer in German: " + q.de);
                ok(q.answer.matches(".*[.!?…]$"), at + "the answer ends with . ! or ?: " + q.answer);
                ok(Text.hasPersian(q.fa) && !Text.hasPersian(q.en), at + "the question's meaning in Persian and English: " + q.de);
            }
        }
        List<String> asked = new ArrayList<>();
        for (ClassBook.Question q : r.lektionen.get(0).ask) asked.add(q.de);
        ok(asked.contains("Wie heißen Sie?") && asked.contains("Wie heißt du?"), "Lektion 1 asks the name, formally and not: " + asked);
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
