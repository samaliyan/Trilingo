package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fixes of 1.88: the reason of a wrong article in "Which sentence is correct?" names the form the sentence needs
 * (vor der Arbeit, Dativ), not the nominative (die Arbeit); table questions never have two right answers (sie and
 * sie / Sie in a pronoun table); Persian words of a word group with another common meaning (سیر, کره, شانه,
 * چینی) show the group only for the group's meaning.
 */
public final class ReasonFixTest {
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
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        articleReasons(g, nouns, deL, de);
        tables(g, nouns, deL, de);
        topics();
        notes();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static String reason(List<String[]> mistakes) {
        for (String[] m : mistakes) if (m[1].startsWith("Article:") || m[1].startsWith("Case:")) return m[1];
        return null;
    }

    static final Pattern ARTICLE = Pattern.compile("Article: (der|die|das) (\\S+)( is plural)?");
    static final Pattern CASE = Pattern.compile("Case: (?:here )?(?:(\\S+) )?(der|die|das) (\\S+)(?: \\(([^)]+)\\))? – (.+)");

    /** The article reasons: the form named is the one in the right sentence, and a case only where it is sure. */
    static void articleReasons(Grammar g, Nouns nouns, Levels deL, Words de) {
        Exercises small = new Exercises(g, new Nouns(Arrays.asList("Arbeit\tf:Arbeiten", "Tür\tf:Türen",
                "Kind\tn:Kinder", "Tisch\tm:Tische", "Frau\tf:Frauen")), deL, de, new Random(1));
        eq("Case: vor der Arbeit (Dativ) – die Arbeit is feminine", reason(small.germanMistakes("Ich habe Angst vor der Arbeit.")),
                "vor der Arbeit: the dative, not die Arbeit");
        eq("Case: auf der Tür (Dativ) – die Tür is feminine", reason(small.germanMistakes("Auf der Tür steht ein Name.")),
                "a preposition at the start of the sentence");
        eq("Case: wegen der Arbeit (Genitiv) – die Arbeit is feminine", reason(small.germanMistakes("Ich komme wegen der Arbeit nicht.")),
                "wegen der Arbeit: the genitive");
        eq("Case: here der Frau (Dativ or Genitiv) – die Frau is feminine", reason(small.germanMistakes("Ich helfe der Frau.")),
                "no preposition: dative or genitive, not a guess");
        eq("Case: here der Kinder (Genitiv plural) – Kinder is plural", reason(small.germanMistakes("Das Spiel der Kinder ist laut.")),
                "a plural der: the genitive plural");
        eq("Article: die Arbeit", reason(small.germanMistakes("Die Arbeit ist schwer.")), "the nominative stays as it was");
        eq("Article: der Tisch", reason(small.germanMistakes("Der Tisch ist neu.")), "a masculine noun");
        eq("Article: die Kinder is plural", reason(small.germanMistakes("Die Kinder spielen.")), "a plural die");
        eq("Article: die Tür", reason(small.germanMistakes("Ich öffne die Tür.")), "an accusative that looks nominative");
        Exercises adj = new Exercises(g, new Nouns(Arrays.asList("Angeklagte\tf:", "Angeklagter\tm:")), deL, de, new Random(1));
        eq(null, reason(adj.germanMistakes("Der Angeklagte schweigt.")), "der / die Angeklagte: no article question");
        Exercises job = new Exercises(g, new Nouns(Arrays.asList("Apotheke\tf:Apotheken", "Apotheker\tm:Apotheker",
                "Tee\tm:Tees", "Teer\tm:Teere")), deL, de, new Random(1));
        eq("Article: die Apotheke", reason(job.germanMistakes("Die Apotheke ist zu.")), "Apotheke/Apotheker: still asked");
        eq("Article: der Tee", reason(job.germanMistakes("Der Tee ist heiß.")), "Tee/Teer: still asked");
        eq("Case: ungeachtet der Arbeit (Genitiv) – die Arbeit is feminine",
                reason(small.germanMistakes("Ungeachtet der Arbeit gehe ich heute ins Kino.")), "ungeachtet: the genitive");

        // the why in the explanation language: the case and the form, in Persian, English and German
        eq("«Arbeit» مؤنث است (die Arbeit). بعد از «vor» حالت Dativ لازم است و حرف تعریفش der می‌شود: vor der Arbeit. این حرف اضافه در جواب Wo? و Wann? با Dativ و در جواب Wohin? با Akkusativ می‌آید.",
                GrammarWhy.reason("Case: vor der Arbeit (Dativ) – die Arbeit is feminine", Lang.FA), "Persian: vor der Arbeit");
        eq("“Arbeit” is feminine (die Arbeit), but after “vor” it is in the Dativ here (Wo? and Wann?: Dativ, Wohin?: Akkusativ), so the article is der: vor der Arbeit.",
                GrammarWhy.reason("Case: vor der Arbeit (Dativ) – die Arbeit is feminine", Lang.EN), "English: vor der Arbeit");
        eq("„Arbeit“ ist feminin (die Arbeit), aber nach „vor“ steht hier der Dativ (Wo? und Wann?: Dativ, Wohin?: Akkusativ) und der Artikel ist der: vor der Arbeit.",
                GrammarWhy.reason("Case: vor der Arbeit (Dativ) – die Arbeit is feminine", Lang.DE), "German: vor der Arbeit");
        eq("«Frau» مؤنث است (die Frau). در این جمله در حالت Dativ یا Genitiv قرار دارد و حرف تعریفش der می‌شود: der Frau.",
                GrammarWhy.reason("Case: here der Frau (Dativ or Genitiv) – die Frau is feminine", Lang.FA), "Persian: no preposition");
        eq("“Kinder” is plural here, in the Genitiv, so the article is der: der Kinder.",
                GrammarWhy.reason("Case: here der Kinder (Genitiv plural) – Kinder is plural", Lang.EN), "English: a genitive plural");
        eq("«Probleme» اینجا جمع است و بعد از «trotz» حالت Genitiv لازم است. پس حرف تعریفش der می‌شود: trotz der Probleme.",
                GrammarWhy.reason("Case: trotz der Probleme (Genitiv plural) – Probleme is plural", Lang.FA), "Persian: trotz der Probleme");
        // every German example of every lesson with the real nouns: the form a reason names is in the sentence
        Exercises ex = new Exercises(g, nouns, deL, de, new Random(2));
        Set<String> cases = new TreeSet<>();
        int reasons = 0;
        for (Grammar.Lesson l : g.of(Lang.DE)) {
            for (String[] e : l.examples) {
                String sentence = e[0].replace("*", "");
                String r = reason(ex.germanMistakes(sentence));
                if (r == null) continue;
                reasons++;
                String low = " " + sentence.toLowerCase(Locale.ROOT).replaceAll("[.,!?;:]", " ") + " ";
                Matcher a = ARTICLE.matcher(r), c = CASE.matcher(r);
                if (a.matches()) {
                    ok(low.contains(" " + (a.group(3) != null ? "die" : a.group(1)) + " " + a.group(2).toLowerCase(Locale.ROOT) + " "),
                            "the article named is the sentence's: " + r + " / " + sentence);
                } else if (c.matches()) {
                    String form = (c.group(1) == null ? "" : c.group(1) + " ") + c.group(2) + " " + c.group(3);
                    ok(low.contains(" " + form.toLowerCase(Locale.ROOT) + " "), "the form named is the sentence's: " + r + " / " + sentence);
                    ok(!c.group(5).startsWith(c.group(2) + " " + c.group(3)), "the nominative is not given as the fix: " + r);
                    for (Lang x : Grammar.EXPLAIN) {
                        String why = GrammarWhy.reason(r, x);
                        ok(why != null && why.contains(form + ".") && (x != Lang.FA || Text.hasPersian(why)), "a why in " + x + ": " + r + " → " + why);
                    }
                    cases.add(r + "   ← " + sentence + "\n      " + GrammarWhy.reason(r, Lang.FA));
                } else ok(false, "a known reason: " + r);
            }
        }
        ok(reasons > 50, "many article reasons checked (" + reasons + ")");
        ok(!cases.isEmpty(), "some reasons name a case");
        // the questions themselves, over many seeds: no article reason names the nominative where it does not fit
        Set<String> shown = new TreeSet<>();
        for (int seed = 1; seed <= 12; seed++) {
            Exercises e = new Exercises(g, nouns, deL, de, new Random(seed));
            for (Exercises.Question q : e.mistakes(Lang.DE, null, 400)) {
                String right = q.right().toLowerCase(Locale.ROOT).replaceAll("[.,!?;:]", " ");
                for (String r : q.reasons) {
                    Matcher a = ARTICLE.matcher(r);
                    if (a.matches() && a.group(3) == null)
                        ok((" " + right + " ").contains(" " + a.group(1) + " " + a.group(2).toLowerCase(Locale.ROOT) + " "),
                                "a question's article reason fits its sentence: " + r + " / " + q.right());
                    if (r.startsWith("Case:")) shown.add(r);
                }
            }
        }
        System.out.println("Reasons that name a case (" + cases.size() + " examples):");
        for (String s : cases) System.out.println("  " + s);
        System.out.println("Shown in questions over 12 seeds: " + shown.size() + " case reasons");
    }

    /** Table questions: no other choice shares a form with the answer (sie and sie / Sie). */
    static void tables(Grammar g, Nouns nouns, Levels deL, Words de) {
        ok(Exercises.overlap("sie", "sie / Sie"), "sie is a part of sie / Sie");
        ok(Exercises.overlap("ihnen / Ihnen", "Ihnen"), "a part of the first cell");
        ok(Exercises.overlap("*dem*", "dem"), "the marks do not count");
        ok(!Exercises.overlap("sie", "Sie"), "sie and Sie are two forms");
        ok(!Exercises.overlap("mich", "mir"), "different forms");
        Grammar.Lesson pron = g.get("de-a1-pronouns-akk-dat");
        ok(pron != null, "the pronoun lesson is there");
        Set<String> asked = new TreeSet<>();
        int tableQs = 0;
        for (int seed = 1; seed <= 6; seed++) {
            Exercises ex = new Exercises(g, nouns, deL, de, new Random(seed));
            for (Grammar.Lesson l : g.all()) {
                for (Exercises.Question q : ex.practice(l, 40)) {
                    if (q.type != Exercises.Question.CHOICE || !q.explain.contains(" · ") || !q.explain.endsWith(" = " + q.right()))
                        continue;
                    tableQs++;
                    if (l == pron) asked.add(q.explain);
                    for (int i = 0; i < q.options.size(); i++)
                        if (i != q.answer) ok(!Exercises.overlap(q.options.get(i), q.right()),
                                l.id + ": one right answer: " + q.prompt + " " + q.options);
                }
            }
        }
        ok(tableQs > 100, "many table questions checked (" + tableQs + ")");
        // the table has the rows sie (Singular), sie (Plural) and Sie: their accusative "sie" is the same form twice
        ok(!asked.contains("sie (Singular) · Akkusativ = sie") && !asked.contains("sie (Plural) · Akkusativ = sie"),
                "the accusative sie of two rows is not asked: " + asked);
        ok(asked.contains("ich · Akkusativ = mich") && asked.contains("sie (Plural) · Dativ = ihnen"),
                "the other forms still asked: " + asked);
    }

    static Lookup look(String q, Lang l, Object... results) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (int i = 0; i + 1 < results.length; i += 2) rs.add(new Lookup.Result((Lang) results[i], (String) results[i + 1], new ArrayList<>()));
        return new Lookup(q, l, rs, "Google", 0);
    }

    static String group(Topics t, Lookup l) {
        List<Topics.Hit> h = t.find(l);
        return h.isEmpty() ? null : h.get(0).topic.id;
    }

    /** Persian words with two common meanings: the group only for the group's meaning. */
    static void topics() throws IOException {
        Topics t;
        try (InputStream in = new FileInputStream(A + "topics.txt")) {
            t = Topics.read(in);
        }
        String[][] words = {
                // Persian, group, its meaning (EN, DE), the other meaning (EN, DE)
                {"سیر", "vegetables", "garlic", "der Knoblauch", "full", "satt"},
                {"کره", "food", "butter", "die Butter", "Korea", "Korea"},
                {"شانه", "body", "shoulder", "die Schulter", "comb", "der Kamm"},
                {"چینی", "languages", "Chinese", "Chinesisch", "porcelain", "das Porzellan"}};
        for (String[] w : words) {
            ok(Topics.vague(Lang.FA, w[0]), w[0] + ": a Persian word with two meanings");
            ok(!t.find(w[0], Lang.FA).isEmpty() && w[1].equals(t.find(w[0], Lang.FA).get(0).topic.id), w[0] + ": in its group");
            eq(w[1], group(t, look(w[0], Lang.FA, Lang.EN, w[2], Lang.DE, w[3])), w[0] + " (" + w[2] + ")");
            eq(null, group(t, look(w[0], Lang.FA, Lang.EN, w[4], Lang.DE, w[5])), w[0] + " (" + w[4] + ") is not in " + w[1]);
            // the other meaning may have a group of its own (full: opposites), never the Persian word's
            ok(!w[1].equals(group(t, look(w[5], Lang.DE, Lang.FA, w[0]))), w[5] + " → " + w[0] + " is not in " + w[1]);
            eq(w[1], group(t, look(w[3], Lang.DE, Lang.FA, w[0])), w[3] + " itself");
        }
    }

    /** A note in brackets and a reflexive sich are shown but not looked up: «سردرد (جمع)», sich anziehen. */
    static void notes() throws IOException {
        String text = "@routine|Daily routine|Tagesablauf|کارهای روزانه|plain\n"
                + "get dressed|sich anziehen|لباس پوشیدن\n"
                + "furniture|die Möbel|مبلمان (جمع)\n"
                + "headache|die Kopfschmerzen|سردرد (جمع)\n";
        Topics t = Topics.read(new java.io.ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        for (String[] f : new String[][]{{"anziehen", "DE"}, {"sich anziehen", "DE"}, {"Möbel", "DE"}, {"die Möbel", "DE"},
                {"سردرد", "FA"}, {"سردرد (جمع)", "FA"}, {"مبلمان", "FA"}, {"headache", "EN"}}) {
            List<Topics.Hit> h = t.find(f[0], Lang.valueOf(f[1]));
            ok(!h.isEmpty() && "routine".equals(h.get(0).topic.id), f[0] + " finds the group");
        }
        Topics.Word dress = t.find("anziehen", Lang.DE).get(0).word;
        eq("sich anziehen", dress.in(Lang.DE), "shown with sich");
        eq("anziehen", dress.bare(Lang.DE), "looked up without sich");
        Topics.Word head = t.find("سردرد", Lang.FA).get(0).word;
        eq("سردرد (جمع)", head.in(Lang.FA), "shown with its note");
        eq("سردرد", head.bare(Lang.FA), "looked up without the note");
        eq("Kopfschmerzen", head.bare(Lang.DE), "a noun without its article, as before");
        eq("hallo", Topics.core("hallo"), "a plain word");
        eq("(جمع)", Topics.core("(جمع)"), "only a note: kept");
        eq("sich", Topics.core("sich"), "only sich: kept");
        eq(0, t.find("جمع", Lang.FA).size(), "the note itself finds nothing");
    }
}
