package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** The reasons shown after a wrong answer, right orders that are not the example's, and options that give nothing away. */
public final class QuestionReasonTest {
    private static int checks, failed;
    private static final String A = "app/src/main/assets/";

    private static void ok(boolean cond, String what) {
        checks++;
        if (!cond) {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    private static Grammar g;
    private static Nouns nouns;
    private static Levels levels;
    private static Words de;

    private static Exercises with(long seed) {
        return new Exercises(g, nouns, levels, de, new Random(seed));
    }

    /** The reason of the typed question {@code gap} of a lesson; null when it is never asked. */
    private static String rule(String lesson, String gap) {
        for (int s = 0; s < 40; s++) for (Exercises.Question q : with(s).typeQuestions(g.get(lesson)))
            if (q.prompt.equals(gap) || q.prompt.startsWith(gap + "  (")) return q.rule;
        return null;
    }

    private static void says(String lesson, String gap, String want) {
        String r = rule(lesson, gap);
        ok(want.equals(r), lesson + ": " + gap + " -> " + r + ", not " + want);
    }

    public static void main(String[] args) throws IOException {
        g = PracticeDataTest.grammar();
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        levels = Levels.read(new FileInputStream(A + "levels_de.txt"));
        de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        reasons();
        order();
        options();
        sets();
        System.out.println("QuestionReasonTest: " + checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void reasons() {
        says("en-plural", "The ___ are in the car.", "Form: boxes = box, plural");
        says("de-n-declension", "Im Zoo haben wir ___ gesehen.", "Case: here einen Löwen (Akkusativ) – der Löwe is masculine");
        says("en-wish", "It's high time you ___ a job.", "Form: found = find, past simple");
        says("en-past-simple", "I got up, ___ breakfast and left the house.", "");
        says("de-dative", "Ich schenke ___ Blumen.", "Case: here meiner Mutter (Dativ) – die Mutter is feminine");
        says("de-genitive", "Die Wohnung ___ ist sehr hell.", "Case: here meiner Schwester (Genitiv) – die Schwester is feminine");
        int typed = 0;
        for (Grammar.Lesson l : g.all()) for (int s = 0; s < 3; s++) for (Exercises.Question q : with(s).typeQuestions(l)) {
            typed++;
            ok(!q.rule.contains("Dativ or Genitiv"), "one case: " + q.prompt + " " + q.rule);
            if (q.rule.startsWith("Form: ")) {
                for (Lang in : Lang.values()) ok(GrammarWhy.of(q, in) != null, "a text for " + q.rule);
                if (l.id.startsWith("en-plural")) ok(q.rule.endsWith(", plural"), l.id + ": " + q.prompt + " " + q.rule);
                if (q.hint.contains("Konjunktiv")) ok(q.rule.contains("Konjunktiv") || q.rule.endsWith("Partizip II"), q.prompt + " " + q.rule);
                for (String who : new String[]{"ich", "du", "ihr"}) if (q.rule.endsWith(", " + who))
                    ok((" " + q.explain.toLowerCase(java.util.Locale.GERMAN).replaceAll("[^\\p{L}]+", " ") + " ").contains(" " + who + " "), "that person is there: " + q.explain + " " + q.rule);
            }
        }
        ok(typed > 3000, "typed questions looked at: " + typed);
        String fa = GrammarWhy.reason("Form: boxes = box, plural", Lang.FA);
        ok("جمع «box» می‌شود «boxes».".equals(fa), "plural in Persian: " + fa);
        // the clause in front was right, the main clause was not
        Exercises.Question q = new Exercises.Question(Exercises.Question.ORDER, "Put the words in order", "", Arrays.asList("a"), 0, "Wenn ich Zeit habe, rufe ich dich an.", "de-wenn-ob");
        ok(GrammarWhy.of(q, "Wenn ich Zeit habe, ich rufe dich an", Lang.FA).contains("با فعل شروع"), "the verb begins the main clause");
        ok(GrammarWhy.of(q, "Wenn ich habe Zeit, rufe ich dich an", Lang.FA) == null, "another mistake: not this reason");
        ok(GrammarWhy.of(q, null, Lang.DE) == null, "not known what was given");
    }

    /** Where another part of the sentence could stand first, the capital says which one is meant. */
    private static void order() {
        int kept = 0, small = 0;
        Set<String> told = new HashSet<>(), hidden = new HashSet<>();
        for (Lang lang : new Lang[]{Lang.DE, Lang.EN}) for (Grammar.Lesson l : g.of(lang)) for (Exercises.Question q : with(1).order(l, 100)) {
            String first = Exercises.orderWords(q.explain).get(0);
            if (!q.options.contains(first)) small++;
            else kept++;
            (q.options.contains(first) ? told : hidden).add(q.explain);
        }
        ok(kept > 200 && small > 200, "both kinds: " + kept + " kept, " + small + " small");
        for (String s : hidden) ok(s.endsWith("?") || s.endsWith("!") && !s.contains("bitte") || !s.matches("(Morgen|Heute|Am|Im|Dann|Jetzt|Gestern|In|Nach|Um|Bitte|Yesterday|Tomorrow|If|When|Because)\\b.*"), "its first word is not hidden: " + s);
        ok(told.stream().anyMatch(s -> s.startsWith("Morgen ")), "Morgen … keeps its capital");
        ok(hidden.stream().noneMatch(s -> s.matches("Ich .* (morgen|heute) .*\\.")), "Ich … morgen … keeps it too");
    }

    /** The end of the form {@code o} of the noun asked for ("das Meer → die ___"), from the noun's last two letters on. */
    private static String joined(String o, String prompt) {
        String noun = prompt.substring(0, prompt.indexOf(" →"));
        noun = noun.substring(noun.lastIndexOf(' ') + 1);
        return o.startsWith(noun) ? o.substring(Math.max(0, noun.length() - 2)) : o;
    }

    private static void options() {
        for (int s = 0; s < 30; s++) for (Grammar.Lesson l : g.all()) {
            if (s > 2 && !l.id.matches("de-plural|de-perfekt|en-past-simple|en-present-simple|de-separable-verbs|en-irregular-verbs")) continue;
            Exercises ex = with(s);
            for (Exercises.Question q : ex.practice(l, 8)) {
                if (q.type == Exercises.Question.LISTEN) for (String o : q.options) ok(!o.contains("(") || q.sentence.contains("("), "no table cell with brackets: " + o);
                if (l.id.equals("de-plural") && q.prompt.contains("→ die ___")) for (String o : q.options)
                    // (where the ending is joined on: das Meer has its own eer)
                    ok(!joined(o, q.prompt).matches(".*(eee|eer|sss|zs|ßs|aü.*)") || o.equals(q.right()), "a form German could have: " + q.prompt + " " + q.options);
                if (l.id.equals("de-perfekt")) for (String o : q.options) ok(!o.matches("ge.*[td]t") || o.equals(q.right()), "gewartet, not gewartt: " + q.options);
                for (String o : q.options) ok(!o.matches("havees|studyes|washs|runed|swimed|geted|begined|sited"), "spelled as English does: " + q.options);
            }
        }
        for (String[] x : new String[][]{{"swim", "swimmed"}, {"get", "getted"}, {"begin", "beginned"}, {"eat", "eated"}, {"fly", "flied"}, {"write", "writed"}, {"read", "readed"},
                {"stand", "standed"}, {"run", "runned"}, {"understand", "understanded"}, {"feel", "feeled"}, {"draw", "drawed"}}) ok(x[1].equals(Exercises.regular(x[0])), x[0] + ": " + Exercises.regular(x[0]));
        ok(!Exercises.wrongPlurals("Zitrone").contains("Zitronee") && !Exercises.wrongPlurals("Boss").contains("Bosss") && !Exercises.wrongPlurals("Firma").contains("Firmaer"), "possible plurals only");
        ok(!Exercises.wrongPlurals("Fußballspiel").toString().contains("ä"), "an umlaut in the last syllable only: " + Exercises.wrongPlurals("Fußballspiel"));
        ok(Exercises.wrongPlurals("Haus").contains("Häuser") && Exercises.wrongPlurals("Stuhl").contains("Stühle"), "the plurals themselves are among them");
    }

    /** A lesson's questions: as many as asked for, none a sentence twice while there are others, the first one to tap. */
    private static void sets() {
        int twice = 0, all = 0;
        for (Grammar.Lesson l : g.all()) for (int s = 0; s < 3; s++) {
            Random rnd = new Random(s);
            List<Exercises.Question> qs = new ArrayList<>(new Exercises(g, nouns, levels, de, rnd).practice(l, 8));
            int own = qs.size();
            LessonCards.fill(qs, l, 8, rnd);
            LessonCards.seenFirst(qs, own, l);
            ok(qs.size() == 8, l.id + ": eight questions, not " + qs.size());
            ok(own == 0 || !qs.get(0).typed(), l.id + ": the first question is one to tap");
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < qs.size(); i++) {
                Set<String> own2 = i < own ? Exercises.sentences(qs.get(i)) : Collections.singleton(Exercises.foldAnswer(qs.get(i).prompt, true));
                all++;
                if (!Collections.disjoint(seen, own2)) twice++;
                seen.addAll(own2);
            }
        }
        ok(twice * 100 < all, "a sentence twice in a set: " + twice + " of " + all);
    }
}
