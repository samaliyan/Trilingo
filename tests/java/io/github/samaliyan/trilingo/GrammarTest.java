package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Grammar lessons: every lesson file is complete and consistent, search by topic and by word. */
public final class GrammarTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL: " + what + " — expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String ASSETS = "app/src/main/assets/";

    static String ids(List<Grammar.Lesson> ls) {
        StringBuilder b = new StringBuilder();
        for (Grammar.Lesson l : ls) b.append(b.length() == 0 ? "" : ", ").append(l.id);
        return "[" + b + "]";
    }

    static String first(List<Grammar.Lesson> ls) {
        return ls.isEmpty() ? null : ls.get(0).id;
    }

    static boolean top(List<Grammar.Lesson> ls, String id, int n) {
        for (int i = 0; i < Math.min(n, ls.size()); i++) if (ls.get(i).id.equals(id)) return true;
        return false;
    }

    private static String runs(CharSequence text) {
        StringBuilder b = new StringBuilder();
        for (int[] r : Prose.persianRuns(text)) b.append(b.length() > 0 ? " " : "").append(r[0]).append('-').append(r[1]);
        return b.toString();
    }

    public static void main(String[] args) throws IOException {
        Words en = Words.read(Lang.EN, new FileInputStream(ASSETS + "words_en.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(ASSETS + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(ASSETS + "de_nouns.txt"));

        File[] files = new File(ASSETS + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        ok(files != null && files.length >= 6, "lesson files present");
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        List<String> order = Grammar.orderIds(new FileInputStream(ASSETS + "grammar_order.txt"));
        Grammar g = new Grammar(all).order(order);

        // ---------------------------------------------------------------- content
        // 2.07: the levels of grammar_order.txt are listed whole, each lesson once
        Set<String> listed = new java.util.HashSet<>();
        for (String id : order) ok(listed.add(id), "grammar_order.txt: twice " + id);
        for (String id : order) ok(g.get(id) != null, "grammar_order.txt: no lesson " + id);
        for (Grammar.Lesson l : all) if (l.level.equals("A1")) ok(listed.contains(l.id), "grammar_order.txt: A1 lesson not listed: " + l.id);
        List<String> problems = g.problems();
        for (String p : problems) System.out.println("PROBLEM: " + p);
        eq(0, problems.size(), "lessons have no problems");
        // 1.96: every lesson asks 4 to 8 questions (a long lesson asked one)
        int fewQ = 0, manyQ = 0;
        for (Grammar.Lesson l : all) {
            int q = LessonCards.questionCount(l, Lang.EN);
            if (q < 4) fewQ++;
            if (q > 8) manyQ++;
        }
        eq(0, fewQ, "no lesson with fewer than 4 questions planned");
        eq(0, manyQ, "no lesson with more than 8 questions planned");
        int deN = g.of(Lang.DE).size(), enN = g.of(Lang.EN).size();
        System.out.println(deN + " German and " + enN + " English lessons");
        ok(deN >= 55 && enN >= 45, "enough lessons");
        for (Lang l : new Lang[]{Lang.DE, Lang.EN})
            for (String level : Grammar.LEVELS) {
                int n = 0;
                for (Grammar.Lesson x : g.of(l)) if (x.level.equals(level)) n++;
                ok(n >= 3, l + " has lessons at " + level + ": " + n);
            }
        // order: German A1 first, levels ascending
        List<Grammar.Lesson> deL = g.of(Lang.DE);
        eq("de-alphabet-spelling", deL.get(0).id, "first German lesson");
        for (int i = 1; i < deL.size(); i++) ok(deL.get(i - 1).levelIndex() <= deL.get(i).levelIndex(), "levels ascending at " + deL.get(i).id);
        // text has no stray markup and Persian has no Arabic letter forms
        for (Grammar.Lesson l : g.all()) {
            for (String p : l.body(Lang.FA)) ok(!p.contains("ي") && !p.contains("ك"), l.id + ": Persian letters");
            for (Lang e : Grammar.EXPLAIN) for (String p : l.body(e)) ok(!p.contains("---") && !p.startsWith("==="), l.id + ": clean text");
            ok(l.body(Lang.FA).size() >= 1 && l.body(Lang.EN).size() >= 1 && l.body(Lang.DE).size() >= 1, l.id + ": all three explanations");
        }
        // parsing details
        Grammar.Lesson sep = g.get("de-separable-verbs");
        ok(sep != null, "separable verbs lesson");
        eq("A1", sep.level, "level");
        eq(Lang.DE, sep.lang, "teaches German");
        ok(sep.title(Lang.FA).contains("fernsehen"), "Persian title");
        ok(sep.words.contains("fernsehen"), "words lower case");
        ok(sep.body(Lang.FA).size() >= 4, "paragraphs and bullets split: " + sep.body(Lang.FA).size());
        ok(sep.body(Lang.FA).get(3).startsWith("•"), "bullet is its own paragraph");
        eq(3, sep.table.get(0).length, "table columns");
        eq("Ich sehe jeden Abend fern.", sep.examples.get(0)[0], "example sentence");
        eq("I watch TV every evening.", sep.examples.get(0)[2], "example translation");
        eq("Separable verbs (like fernsehen, anrufen)", sep.title(Lang.EN), "English title");

        // ---------------------------------------------------------------- word kinds
        Set<String> t = Grammar.tagsFor("fernsehen", Lang.DE, nouns, de);
        ok(t.contains("de-sep-verb") && t.contains("de-verb"), "fernsehen is a separable verb: " + t);
        ok(!t.contains("de-noun"), "fernsehen is not (here) a noun: " + t);
        t = Grammar.tagsFor("Fernsehen", Lang.DE, nouns, de);
        ok(t.contains("de-noun"), "das Fernsehen is a noun: " + t);
        t = Grammar.tagsFor("verstehen", Lang.DE, nouns, de);
        ok(t.contains("de-insep-verb") && !t.contains("de-sep-verb"), "verstehen inseparable: " + t);
        t = Grammar.tagsFor("sich freuen", Lang.DE, nouns, de);
        ok(t.contains("de-reflexive"), "sich freuen reflexive: " + t);
        t = Grammar.tagsFor("können", Lang.DE, nouns, de);
        ok(t.contains("de-modal"), "können modal: " + t);
        t = Grammar.tagsFor("fahren", Lang.DE, nouns, de);
        ok(t.contains("de-strong-verb"), "fahren strong: " + t);
        t = Grammar.tagsFor("Tisch", Lang.DE, nouns, de);
        ok(t.contains("de-noun") && !t.contains("de-verb"), "Tisch noun: " + t);
        t = Grammar.tagsFor("tisch", Lang.DE, nouns, de);
        ok(t.contains("de-noun"), "tisch typed lower case is still a noun: " + t);
        t = Grammar.tagsFor("essen", Lang.DE, nouns, de);
        ok(t.contains("de-verb"), "essen is a verb: " + t);
        t = Grammar.tagsFor("ruft", Lang.DE, nouns, de);
        ok(t.contains("de-verb"), "a conjugated form: " + t);
        t = Grammar.tagsFor("go", Lang.EN, nouns, en);
        ok(t.contains("en-irregular-verb"), "go irregular: " + t);
        t = Grammar.tagsFor("went", Lang.EN, nouns, en);
        ok(t.contains("en-irregular-verb"), "went irregular: " + t);
        t = Grammar.tagsFor("give up", Lang.EN, nouns, en);
        ok(t.contains("en-phrasal"), "give up phrasal: " + t);
        eq(0, Grammar.tagsFor("", Lang.DE, nouns, de).size(), "empty word");

        // ---------------------------------------------------------------- lessons about a word (the "Grammar" button)
        List<Grammar.Lesson> a = g.about("fernsehen", Lang.DE, Grammar.tagsFor("fernsehen", Lang.DE, nouns, de), 6);
        eq("de-separable-verbs", first(a), "fernsehen → separable verbs first: " + ids(a));
        a = g.about("anrufen", Lang.DE, Grammar.tagsFor("anrufen", Lang.DE, nouns, de), 6);
        eq("de-separable-verbs", first(a), "anrufen → separable verbs: " + ids(a));
        a = g.about("aufräumen", Lang.DE, Grammar.tagsFor("aufräumen", Lang.DE, nouns, de), 6);
        ok(top(a, "de-separable-verbs", 2), "aufräumen (by kind) → separable verbs: " + ids(a));
        a = g.about("Tisch", Lang.DE, Grammar.tagsFor("Tisch", Lang.DE, nouns, de), 6);
        ok(top(a, "de-gender-articles", 3) && top(a, "de-plural", 3), "noun → articles and plural: " + ids(a));
        a = g.about("helfen", Lang.DE, Grammar.tagsFor("helfen", Lang.DE, nouns, de), 6);
        ok(top(a, "de-dative-verbs", 2), "helfen → dative verbs: " + ids(a));
        a = g.about("weil", Lang.DE, Grammar.tagsFor("weil", Lang.DE, nouns, de), 6);
        eq("de-weil-dass", first(a), "weil → subordinate clauses: " + ids(a));
        a = g.about("went", Lang.EN, Grammar.tagsFor("went", Lang.EN, nouns, en), 6);
        ok(top(a, "en-irregular-verbs", 3) && top(a, "en-past-simple", 3), "went → irregular verbs / past simple: " + ids(a));
        a = g.about("give up", Lang.EN, Grammar.tagsFor("give up", Lang.EN, nouns, en), 6);
        eq("en-phrasal-verbs", first(a), "give up → phrasal verbs: " + ids(a));
        a = g.about("although", Lang.EN, Grammar.tagsFor("although", Lang.EN, nouns, en), 6);
        eq("en-linking-contrast", first(a), "although → linking words: " + ids(a));
        eq(0, g.about("خانه", Lang.FA, Grammar.tagsFor("خانه", Lang.FA, nouns, null), 6).size(), "Persian words have no lessons");
        a = g.about("fernsehen", Lang.EN, Grammar.tagsFor("fernsehen", Lang.EN, nouns, en), 6);
        for (Grammar.Lesson l : a) ok(l.lang == Lang.EN, "only lessons of the word's language");
        ok(g.about("x", Lang.DE, Grammar.tagsFor("Tisch", Lang.DE, nouns, de), 1).size() <= 1, "max respected");

        ok(!Grammar.tagsFor("watch TV", Lang.EN, nouns, en).contains("en-phrasal"), "watch TV is no phrasal verb");

        // ---------------------------------------------------------------- lessons for a lookup
        java.util.List<Lookup.Sense> verbSense = java.util.Collections.singletonList(new Lookup.Sense("verb", Arrays.asList("watch TV")));
        Lookup fern = new Lookup("fernsehen", Lang.DE, Arrays.asList(
                new Lookup.Result(Lang.EN, "watch TV", verbSense),
                new Lookup.Result(Lang.FA, "تلویزیون دیدن", java.util.Collections.emptyList())), "Google", 0);
        List<Grammar.Lesson> fl = g.forLookup(fern, Verbs.of(fern), nouns, de, en, 8);
        eq("de-separable-verbs", first(fl), "lookup fernsehen → separable verbs first: " + ids(fl));
        Lookup tisch = new Lookup("Tisch", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "table", java.util.Collections.emptyList())), "Google", 0);
        fl = g.forLookup(tisch, Verbs.of(tisch), nouns, de, en, 8);
        ok(top(fl, "de-gender-articles", 2), "lookup Tisch → articles: " + ids(fl));
        Lookup went = new Lookup("went", Lang.EN, Arrays.asList(new Lookup.Result(Lang.DE, "ging",
                java.util.Collections.singletonList(new Lookup.Sense("verb", Arrays.asList("gehen"))))), "Google", 0);
        fl = g.forLookup(went, Verbs.of(went), nouns, de, en, 8);
        ok(top(fl, "en-irregular-verbs", 2), "lookup went → irregular verbs: " + ids(fl));
        Lookup house = new Lookup("خانه", Lang.FA, Arrays.asList(new Lookup.Result(Lang.DE, "Haus", java.util.Collections.emptyList()),
                new Lookup.Result(Lang.EN, "house", java.util.Collections.emptyList())), "Google", 0);
        fl = g.forLookup(house, Verbs.of(house), nouns, de, en, 8);
        ok(top(fl, "de-gender-articles", 2), "Persian word → German translation's lessons: " + ids(fl));
        Lookup sentence = new Lookup("Ich gehe heute mit meinen Freunden ins Kino", Lang.DE, java.util.Collections.emptyList(), "Google", 0);
        eq(0, g.forLookup(sentence, Verbs.of(sentence), nouns, de, en, 8).size(), "no lessons for a long sentence");

        // ---------------------------------------------------------------- search box
        List<Grammar.Lesson> s = g.search("fernsehen", nouns, de, en);
        eq("de-separable-verbs", first(s), "search a word: fernsehen: " + ids(s));
        s = g.search("trennbar", nouns, de, en);
        eq("de-separable-verbs", first(s), "German key: " + ids(s));
        s = g.search("separable", nouns, de, en);
        eq("de-separable-verbs", first(s), "English title: " + ids(s));
        s = g.search("جداشدنی", nouns, de, en);
        eq("de-separable-verbs", first(s), "Persian title: " + ids(s));
        s = g.search("fern ته جمله", nouns, de, en);
        ok(top(s, "de-separable-verbs", 2), "the way he described it: " + ids(s));
        s = g.search("akkusativ", nouns, de, en);
        ok(top(s, "de-nominative-accusative", 2), "akkusativ: " + ids(s));
        s = g.search("Dativ", nouns, de, en);
        eq("de-dative", first(s), "Dativ: " + ids(s));
        s = g.search("perfekt", nouns, de, en);
        eq("de-perfekt", first(s), "perfekt: " + ids(s));
        s = g.search("present perfect", nouns, de, en);
        eq("en-present-perfect", first(s), "present perfect: " + ids(s));
        s = g.search("passive", nouns, de, en);
        ok(top(s, "en-passive", 3) && top(s, "de-passive", 3), "passive in both languages: " + ids(s));
        s = g.search("مجهول", nouns, de, en);
        ok(top(s, "en-passive", 3) || top(s, "de-passive", 3), "Persian topic: " + ids(s));
        s = g.search("ماضی نقلی", nouns, de, en);
        ok(top(s, "en-present-perfect", 3), "Persian term: " + ids(s));
        s = g.search("konjunktiv", nouns, de, en);
        ok(top(s, "de-konjunktiv2", 3), "konjunktiv: " + ids(s));
        s = g.search("relativsatz", nouns, de, en);
        ok(top(s, "de-relative-clauses", 2), "relativsatz: " + ids(s));
        s = g.search("relativsatze", nouns, de, en);
        ok(s.size() >= 0, "no crash on near words");
        s = g.search("wechselprapositionen", nouns, de, en);
        eq("de-two-way-prepositions", first(s), "umlaut typed without dots: " + ids(s));
        s = g.search("go", nouns, de, en);
        ok(top(s, "en-irregular-verbs", 4), "go → irregular verbs: " + ids(s));
        s = g.search("phrasal", nouns, de, en);
        eq("en-phrasal-verbs", first(s), "phrasal: " + ids(s));
        s = g.search("if", nouns, de, en);
        ok(top(s, "en-conditionals-0-1", 3), "if → conditionals: " + ids(s));
        s = g.search("sein haben", nouns, de, en);
        ok(top(s, "de-pronouns-sein-haben", 2), "two words: " + ids(s));
        eq(0, g.search("", nouns, de, en).size(), "empty search");
        // 2.06: plurals, other spellings of a letter, questions in English and German, the tab's language first, a typing slip
        for (String[] f : new String[][]{{"سؤال", "de-questions"}, {"سوالی کردن", "de-questions"}, {"فعلهای جداشدنی", "de-separable-verbs"},
                {"فعل‌های جداشدنی", "de-separable-verbs"}, {"افعال جداشدنی", "de-separable-verbs"}, {"افعال مدال", "de-modal-verbs"}, {"ضمایر", "de-pronouns-cases"},
                {"صفات", "de-adjectives-sein"}, {"حروف تعریف", "de-gender-articles"}, {"حروف اضافه", "de-prep-accusative"}, {"آینده", "de-future"},
                {"اینده", "de-future"}, {"Praeteritum", "de-praeteritum"}, {"articles", "de-gender-articles"}, {"چه موقع از sein استفاده کنم", "de-perfekt"},
                {"چه وقت از sein استفاده کنم؟", "de-perfekt"}, {"کی از sein استفاده کنم", "de-perfekt"}, {"wann benutzt man sein", "de-pronouns-sein-haben"},
                {"wann ist es dass oder das", "de-weil-dass"}, {"how to use some and any", "en-countable"}, {"when do I use in or on", "en-prepositions-time-place"},
                {"difference between say and tell", "en-say-tell"}, {"how to say the time", "de-time-date"}, {"akusativ", "de-nominative-accusative"},
                {"passiv", "de-passive"}, {"presnt perfect", "en-present-perfect"}, {"went", "en-irregular-verbs"}, {"present perfect", "en-present-perfect"}}) {
            s = g.search(f[0], nouns, de, en, Lang.DE);
            ok(top(s, f[1], f[0].startsWith("how to say") ? 2 : f[0].equals("akusativ") ? 3 : 1), "German tab: " + f[0] + " → " + f[1] + ": " + ids(s));
        }
        for (String[] f : new String[][]{{"حرف اضافه", "en-prepositions-time-place"}, {"حرف تعریف", "en-articles"}, {"آینده", "en-future"}, {"جمع", "en-plural"},
                {"مجهول", "en-passive"}, {"گذشته", "en-past-simple"}, {"modal verbs", "en-can"}, {"dativ", "de-dative"}, {"fernsehen", "de-separable-verbs"}}) {
            s = g.search(f[0], nouns, de, en, Lang.EN);
            eq(f[1], first(s), "English tab: " + f[0] + ": " + ids(s));
        }
        s = g.search("in on at", nouns, de, en, Lang.EN);
        ok(s.size() < 20, "not every lesson with a small word: " + s.size());
        eq("فعل جداشدن", String.join(" ", GrammarSearch.stem("فعلهای"), GrammarSearch.stem("جداشدنی")), "stems");
        eq("سوال", GrammarSearch.norm("سؤال"), "hamza");
        ok(GrammarSearch.oneLetter("akusativ", "akkusativ") && GrammarSearch.oneLetter("simpel", "simple") && !GrammarSearch.oneLetter("dativ", "dativ")
                && !GrammarSearch.oneLetter("dativ", "genitiv"), "one letter away");
        eq(0, g.search("   ", nouns, de, en).size(), "blank search");
        eq(0, g.search("qqqzzz", nouns, de, en).size(), "nothing found");

        // Persian text with Latin words
        String iso = Grammar.isolateLatin("مثلاً fernsehen (تلویزیون دیدن): Ich sehe jeden Abend fern. فعل");
        eq("مثلاً \u2066fernsehen\u2069 (تلویزیون دیدن): \u2066Ich sehe jeden Abend fern.\u2069 فعل", iso, "Latin runs isolated");
        eq("\u2066habe gemacht\u2069، \u2066bin gegangen\u2069", Grammar.isolateLatin("habe gemacht، bin gegangen"), "Persian comma splits runs");
        eq("(\u2066sehe\u2069)", Grammar.isolateLatin("(sehe)"), "brackets stay outside");
        eq("\u2066fahren → du fährst\u2069", Grammar.isolateLatin("fahren → du fährst"), "arrow inside run");
        eq("فقط فارسی.", Grammar.isolateLatin("فقط فارسی."), "Persian only unchanged");
        // a step's Persian title stands on a right-to-left line of its own, also one that starts with a German word
        eq("Grammar:\n\u200Fگذشته‌ی نقلی (\u2066Perfekt\u2069): \u2066habe\u00A0gemacht\u2069", Grammar.ownLine(
                "Grammar: \u2068گذشته‌ی نقلی (Perfekt): habe gemacht\u2069", "گذشته‌ی نقلی (Perfekt): habe gemacht"), "a Persian title");
        eq("Grammar quiz:\n\u200F\u2066weil\u2069 و \u2066dass\u2069", Grammar.ownLine("Grammar quiz: \u2068weil و dass\u2069", "weil و dass"), "starts in German");
        eq("Grammar: \u2068Perfect\u2069", Grammar.ownLine("Grammar: \u2068Perfect\u2069", "Perfect"), "an English title as before");
        // a translation's generic verb lessons are not listed
        for (Grammar.Lesson x : g.forLookup(fern, Verbs.of(fern), nouns, de, en, 8))
            ok(x.lang == Lang.DE, "fernsehen: no English tense lessons from 'watch TV': " + x.id);

        cardsAndProgress(g);
        summaryAndQuestions(g, all, nouns, de, en);

        // names
        eq("Verbs", Grammar.categoryName("verbs", Lang.EN), "category name");
        eq("مبتدی", Grammar.levelName("A1", Lang.FA), "level name");

        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** 1.31: the lesson in short (summary sections), search by a Persian question, the mistake hook. */
    static void summaryAndQuestions(Grammar g, List<Grammar.Lesson> all, Nouns nouns, Words de, Words en) {
        // ---------------------------------------------------------------- summary sections
        List<String> text = Arrays.asList(
                "=== de-test-summary", "level: A1", "cat: verbs", "title.fa: آزمون", "title.en: Test", "title.de: Test",
                "--- fa", "یک بند.", "--- en", "One paragraph.", "--- de", "Ein Absatz.",
                "--- summary.fa", "• فعل دوم است.", "• fern به آخر می‌رود.", "",
                "--- summary.en", "• The verb is second.", "• The prefix goes", "  to the end.",
                "--- summary.de", "• Das Verb steht an Position 2.", "• Das Präfix steht am Ende.", "• Drei.",
                "--- table", "a | b", "1 | 2", "3 | 4",
                "--- examples", "Ich *sehe* fern. | من تلویزیون می‌بینم. | I watch TV.",
                "=== de-test-plain", "level: A1", "cat: verbs", "--- en", "Text.", "--- examples", "Ich bin da. | هستم. | I'm here.");
        List<Grammar.Lesson> parsed = Grammar.parse(text, 0);
        Grammar.Lesson sl = parsed.get(0), plain = parsed.get(1);
        eq(Arrays.asList("• فعل دوم است.", "• fern به آخر می‌رود."), sl.summary(Lang.FA), "summary.fa lines");
        eq(Arrays.asList("• The verb is second.", "• The prefix goes to the end."), sl.summary(Lang.EN), "summary.en: a line that goes on");
        eq(3, sl.summary(Lang.DE).size(), "summary.de lines");
        eq(Arrays.asList("One paragraph."), sl.body(Lang.EN), "the summary is not part of the explanation");
        eq(Arrays.asList("Ein Absatz."), sl.body(Lang.DE), "the summary is not part of the German explanation");
        eq(1, sl.examples.size(), "examples after the summary still read");
        eq(3, sl.table.size(), "table after the summary still read");
        ok(plain.summary(Lang.FA).isEmpty() && plain.summary(Lang.EN).isEmpty(), "a lesson without summary");
        List<LessonCards.Card> sc = LessonCards.plan(sl, Lang.FA, 2);
        eq(LessonCards.SUMMARY, sc.get(sc.size() - 2).type, "summary card before the result");
        eq(sc.size() - 2, LessonCards.summaryAt(sc), "where the summary card is");
        List<LessonCards.Card> pc = LessonCards.plan(plain, Lang.FA, 2);
        eq(-1, LessonCards.summaryAt(pc), "no summary card without a summary");
        eq(LessonCards.DONE, pc.get(pc.size() - 1).type, "still ends with the result");
        List<String> noSummary = new ArrayList<>(text.subList(0, text.indexOf("--- summary.fa")));
        noSummary.addAll(text.subList(text.indexOf("--- table"), text.size()));
        eq(LessonCards.questionCount(Grammar.parse(noSummary, 0).get(0), Lang.EN), LessonCards.questionCount(sl, Lang.EN), "the summary does not take a question card");
        List<LessonCards.Card> enCards = LessonCards.plan(sl, Lang.EN, 2);
        eq(LessonCards.summaryAt(enCards), LessonCards.map(sc, LessonCards.summaryAt(sc), enCards), "another explanation language: the same summary card");
        Grammar sg = new Grammar(parsed);
        for (String p : sg.problems()) ok(!p.contains(": summary") && !p.contains("no summary"), "summary is well formed: " + p);
        List<String> broken = new ArrayList<>(text);
        broken.set(broken.indexOf("• Drei."), "Drei.");
        broken.remove("--- summary.fa");
        broken.remove("• فعل دوم است.");
        broken.remove("• fern به آخر می‌رود.");
        Grammar bg = new Grammar(Grammar.parse(broken, 0));
        boolean missing = false;
        for (String p : bg.problems()) missing |= p.contains("no summary.fa");
        ok(missing, "a summary missing in one language is a problem: " + bg.problems());
        eq("In short", Grammar.summaryTitle(Lang.EN), "summary title");
        eq("خلاصه", Grammar.summaryTitle(Lang.FA), "summary title in Persian");

        // ---------------------------------------------------------------- search by a Persian question
        eq("کی از sein استفاده کنم", Grammar.norm("كِی از sein استفاده کنم؟"), "normalised: ك ی, short vowels, ؟");
        eq("فرق wenn و als", Grammar.norm("فرق  wenn، و als?"), "normalised: punctuation and spaces");
        eq("می شود", Grammar.norm("می‌شود"), "normalised: half-space");
        eq(Arrays.asList("sein"), Grammar.topicWords("کِی از sein استفاده کنم؟"), "question words left out");
        eq(Arrays.asList("wenn", "als"), Grammar.topicWords("فرق wenn و als"), "difference between: the two words");
        List<Grammar.Lesson> s = g.search("فرق wenn و als", nouns, de, en);
        eq("de-temporal-clauses", first(s), "فرق wenn و als → time clauses: " + ids(s));
        s = g.search("تفاوت بین wenn و als چیه؟", nouns, de, en);
        eq("de-temporal-clauses", first(s), "another way to ask it: " + ids(s));
        s = g.search("کی از Dativ استفاده کنم؟", nouns, de, en);
        eq("de-dative", first(s), "when do I use the dative: " + ids(s));
        s = g.search("فرق some و any", nouns, de, en);
        ok(top(s, "en-countable", 2), "some or any: " + ids(s));
        s = g.search("فرق Perfekt و Präteritum", nouns, de, en);
        ok(top(s, "de-praeteritum", 3) && top(s, "de-perfekt", 5), "Perfekt or Präteritum: " + ids(s));
        s = g.search("مجهول در آلمانی", nouns, de, en);
        ok(top(s, "de-passive", 3), "Persian title word with filler words: " + ids(s));
        s = g.search("کِی از sein استفاده کنم؟", nouns, de, en);
        ok(!s.isEmpty(), "a question about sein finds lessons: " + ids(s));
        // a lesson whose keys hold the question (as the lessons get them): that lesson first
        List<Grammar.Lesson> copy = new ArrayList<>();
        for (Grammar.Lesson l : all) copy.add(l);
        Grammar.Lesson perfekt = null;
        for (Grammar.Lesson l : copy) if (l.id.equals("de-perfekt")) perfekt = l;
        boolean has = false;
        for (String k : perfekt.keys) has |= Grammar.norm(k).contains("sein") && Grammar.norm(k).contains("استفاده");
        if (!has) perfekt.keys.add("کی از sein استفاده کنم");
        Grammar withKeys = new Grammar(copy);
        s = withKeys.search("کِی از sein استفاده کنم؟", nouns, de, en);
        eq("de-perfekt", first(s), "کی از sein استفاده کنم → Perfekt with sein: " + ids(s));
        s = withKeys.search("کی باید از sein استفاده کنم", nouns, de, en);
        eq("de-perfekt", first(s), "the question asked a bit differently: " + ids(s));
        s = withKeys.search("کی از Dativ استفاده کنم؟", nouns, de, en);
        eq("de-dative", first(s), "the same question about another word: that word's lesson: " + ids(s));
        ok(!top(s, "de-perfekt", 3), "a key that only shares the question words does not count: " + ids(s));
        s = withKeys.search("sein", nouns, de, en);
        ok(!"de-perfekt".equals(first(s)), "the word alone still finds sein and haben first: " + ids(s));
        if (!has) perfekt.keys.remove(perfekt.keys.size() - 1);

        // ---------------------------------------------------------------- the mistake hook
        Exercises.Question q = new Exercises.Question(Exercises.Question.TYPE, "Ich ___ müde.  (sein)", "", Arrays.asList("bin"), 0, "Ich bin müde.", "de-pronouns-sein-haben");
        LessonCards.Mistake m = LessonCards.mistakeOf(q, "x", "bist");
        eq("de-pronouns-sein-haben|Ich ___ müde.  (sein)|bist|bin", m.lessonId + "|" + m.question + "|" + m.given + "|" + m.correct, "mistake of a typed answer");
        Exercises.Question lq = new Exercises.Question(Exercises.Question.LISTEN, "Which sentence do you hear?", "",
                Arrays.asList("Ich bin müde.", "Ich bist müde.", "Er ist da."), 0, "خسته‌ام.", null, "Ich bin müde.", "");
        m = LessonCards.mistakeOf(lq, "de-x", "Er ist da.");
        // the question is its meaning, not the sentence itself (that is the answer)
        eq("de-x|Which sentence do you hear?\nخسته‌ام.|Er ist da.|Ich bin müde.", m.lessonId + "|" + m.question + "|" + m.given + "|" + m.correct, "mistake of a listening question");
        Exercises.Question oq = new Exercises.Question(Exercises.Question.ORDER, "Put the words in order", "",
                Arrays.asList("müde", "Ich", "bin"), -1, "Ich bin müde", null);
        eq("Put the words in order: bin / Ich / müde", LessonCards.mistakeOf(oq, "de-x", "bin Ich müde").question,
                "a word-order mistake keeps its words (two such mistakes are two entries)");
        List<LessonCards.Mistake> got = new ArrayList<>();
        LessonCards.mistake(q, "x", "bist");                           // nobody listens: nothing happens
        LessonCards.onMistake = got::add;
        LessonCards.mistake(q, "x", "bist");
        eq(1, got.size(), "the hook is told");
        LessonCards.onMistake = x -> { throw new IllegalStateException("broken listener"); };
        LessonCards.mistake(q, "x", "bist");                           // a broken listener does not stop the lesson
        LessonCards.onMistake = null;
        ok(true, "a broken listener is caught");
    }

    static String spans(List<int[]> s, String text) {
        StringBuilder b = new StringBuilder();
        for (int[] x : s) b.append(b.length() == 0 ? "" : ",").append(text, x[0], x[1]);
        return b.toString();
    }

    private static long REVIEW1(long day) {
        return GrammarProgress.REVIEW_DAYS[0] * day;
    }

    /** 1.27: lessons as cards (nothing lost), marked key parts, Latin examples in Persian text, progress. */
    static void cardsAndProgress(Grammar g) throws IOException {
        // ---------------------------------------------------------------- nothing of any lesson is lost on the cards
        int lessons = 0;
        for (Grammar.Lesson l : g.all()) {
            lessons++;
            for (Lang e : Grammar.EXPLAIN) {
                List<String> body = l.body(e);
                // the groups of paragraphs, joined, are the explanation: every paragraph once, in order
                List<String> joined = new ArrayList<>();
                for (List<Integer> grp : LessonCards.group(body)) {
                    ok(!grp.isEmpty(), l.id + " " + e + ": no empty card");
                    for (int i : grp) joined.add(body.get(i));
                }
                eq(body, joined, l.id + " " + e + ": cards hold the whole explanation");
                for (int qn = 1; qn <= 3; qn++) {
                    List<LessonCards.Card> cards = LessonCards.plan(l, e, qn);
                    List<String> shown = new ArrayList<>();
                    List<Integer> examples = new ArrayList<>(), questions = new ArrayList<>();
                    int tables = 0;
                    for (LessonCards.Card c : cards) {
                        if (c.type == LessonCards.EXPLAIN) for (int i : c.items) shown.add(body.get(i));
                        if (c.type == LessonCards.EXAMPLES) {
                            examples.addAll(c.items);
                            ok(c.items.size() >= 1 && c.items.size() <= LessonCards.PER_CARD, l.id + ": 1 to 3 examples a card");
                        }
                        if (c.type == LessonCards.QUESTION) questions.add(c.items.get(0));
                        if (c.type == LessonCards.TABLE) tables++;
                    }
                    eq(body, shown, l.id + " " + e + ": every paragraph and bullet on a card");
                    List<Integer> all = new ArrayList<>();
                    for (int i = 0; i < l.examples.size(); i++) all.add(i);
                    eq(all, examples, l.id + ": every example on a card, once");
                    eq(l.table.isEmpty() ? 0 : 1, tables, l.id + ": the tables (all of them) on one card");
                    eq(qn, questions.size(), l.id + ": question cards");
                    eq(LessonCards.EXPLAIN, cards.get(0).type, l.id + ": starts with the explanation");
                    eq(LessonCards.DONE, cards.get(cards.size() - 1).type, l.id + ": ends with the result");
                    // the summary, when the lesson has one: once, right before the result
                    int summaries = 0;
                    for (LessonCards.Card c : cards) if (c.type == LessonCards.SUMMARY) summaries++;
                    eq(l.summary(e).isEmpty() ? 0 : 1, summaries, l.id + " " + e + ": a summary card when there is a summary");
                    eq(l.summary(e).isEmpty() ? -1 : cards.size() - 2, LessonCards.summaryAt(cards), l.id + ": the summary before the result");
                    if (!l.summary(e).isEmpty()) eq(LessonCards.SUMMARY, cards.get(cards.size() - 2).type, l.id + ": summary card second to last");
                }
                // a Persian paragraph cut around its German/English example keeps every character
                if (e == Lang.FA) for (String p : body) {
                    StringBuilder b = new StringBuilder();
                    for (Grammar.Piece piece : Grammar.latinPieces(p)) {
                        b.append(piece.text);
                        if (piece.latin) {
                            // Persian only in a bracketed gloss, or a word joining two examples
                            String outside = piece.text.replaceAll("\\([^()]*\\)", " ").replaceAll("(?<![\\p{L}])(و|یا|نه|ولی)(?![\\p{L}])", " ");
                            boolean persianLetter = false;
                            for (char ch : outside.toCharArray())
                                persianLetter |= Character.isLetter(ch) && Character.UnicodeBlock.of(ch) == Character.UnicodeBlock.ARABIC;
                            ok(!persianLetter && !piece.text.trim().isEmpty(), l.id + ": Latin piece is Latin: " + piece.text);
                            int depth = 0;
                            for (char ch : piece.text.toCharArray()) depth += ch == '(' ? 1 : ch == ')' ? -1 : 0;
                            ok(depth <= 0, l.id + ": no open bracket on a Latin line: " + piece.text);
                        }
                    }
                    eq(p, b.toString(), l.id + ": Latin pieces keep all characters");
                }
            }
            // highlights are inside their sentence; sentences and table cells have no marks left
            for (String[] ex : l.examples) for (String x : ex) ok(!x.contains("*"), l.id + ": no * left in examples: " + x);
            eq(l.table.size(), l.markedTable.size(), l.id + ": a marked copy of each table row");
            for (int r = 0; r < l.table.size(); r++) {
                eq(l.table.get(r).length, l.markedTable.get(r).length, l.id + ": marked row has the same cells");
                for (int c = 0; c < l.table.get(r).length; c++) {
                    String cell = l.table.get(r)[c];
                    ok(!cell.contains("*"), l.id + ": no * left in the table: " + cell);
                    eq(cell, Grammar.stripMarks(l.markedTable.get(r)[c]), l.id + ": marked cell is the cell");
                    for (int[] h : Grammar.marks(l.markedTable.get(r)[c])) ok(h[0] >= 0 && h[1] <= cell.length() && h[0] < h[1], l.id + ": table highlight inside the cell");
                }
            }
            for (int i = 0; i < l.examples.size(); i++) {
                String s = l.examples.get(i)[0];
                for (int[] h : Grammar.highlights(l, i)) ok(h[0] >= 0 && h[1] <= s.length() && h[0] < h[1], l.id + ": highlight inside the sentence");
                eq(s, Grammar.stripMarks(l.marked.get(i)), l.id + ": marked sentence is the sentence");
            }
            // the card plan of a review: the questions, then the result
            eq(4, LessonCards.review(3).size(), "review cards");
        }
        ok(lessons > 100, "all lessons checked: " + lessons);

        // grouping: a lead-in with ":" stays with its bullets; long text goes on several cards
        List<String> paras = Arrays.asList("When the verb does not split:", "• one", "• two", "Another paragraph.");
        List<List<Integer>> grp = LessonCards.group(paras);
        ok(grp.get(0).size() >= 2 && grp.get(0).get(1) == 1, "lead-in stays with its first bullet: " + grp);
        String longP = new String(new char[300]).replace('\0', 'a');
        eq(3, LessonCards.group(Arrays.asList(longP, longP, longP)).size(), "long paragraphs: one per card");
        eq(1, LessonCards.group(Arrays.asList("a.", "b.")).size(), "two short paragraphs share a card");
        eq(2, LessonCards.group(Arrays.asList("a.", "b.", "c.")).size(), "at most two paragraphs a card");

        // Latin example after a colon on its own line
        List<Grammar.Piece> ps = Grammar.latinPieces("مثلاً fernsehen (تلویزیون دیدن): Ich sehe jeden Abend fern. فعل اصلی (sehe) در جایگاه دوم است.");
        eq(3, ps.size(), "Persian, example, Persian");
        eq("Ich sehe jeden Abend fern.", ps.get(1).text, "the example");
        ok(ps.get(1).latin && !ps.get(0).latin && !ps.get(2).latin, "kinds");
        eq(1, Grammar.latinPieces("پیشوند: ab و an.").size(), "a single word stays in the text");
        eq("ab، an، auf، aus.", Grammar.latinPieces("پیشوندهای رایج: ab، an، auf، aus. در تلفظ").get(1).text, "a German list on its own line");
        ps = Grammar.latinPieces("مثل: an apple، an hour (h خوانده نمی‌شود)");
        eq("an apple، an hour (h خوانده نمی‌شود)", ps.get(1).text, "a bracketed note stays with its example");
        eq(1, Grammar.latinPieces("فقط فارسی: بدون مثال.").size(), "no example");
        ps = Grammar.latinPieces("• با فعل مُدال، فعل در آخر جمله کامل می‌ماند: Ich will heute fernsehen.");
        eq("Ich will heute fernsehen.", ps.get(ps.size() - 1).text, "example at the end of a bullet");
        ps = Grammar.latinPieces("مثال: Ich will gehen (می‌خواهم بروم) و بعد");
        eq("Ich will gehen (می‌خواهم بروم)", ps.get(1).text, "the translation in brackets stays with its example");
        eq("I'm cold, I'm right.", Grammar.spoken("I'm cold (سردم است)، I'm right (حق با من است)."), "read aloud without the Persian");
        eq("go → went, see → saw", Grammar.spoken("go → went، see → saw (درس بعدی)"), "a note at the end is not read");
        prose(g);
        Grammar.Lesson sep = g.get("de-separable-verbs");
        boolean anyLatin = false;
        for (Grammar.Piece x : Grammar.latinPieces(sep.body(Lang.FA).get(0))) anyLatin |= x.latin;
        ok(anyLatin, "separable verbs: the example of the first paragraph on its own line");

        // ---------------------------------------------------------------- marks "*…*" in examples
        List<Grammar.Lesson> ml = Grammar.parse(Arrays.asList(
                "=== de-test", "level: A1", "cat: verbs", "title.fa: t", "title.en: t", "title.de: t", "words: fernsehen, anrufen",
                "--- fa", "x", "--- en", "x", "--- de", "x", "--- examples",
                "Ich sehe heute *fern*. | امروز تلویزیون می‌بینم. | I watch TV today.",
                "*Ich* rufe dich *an*. | زنگ می‌زنم. | I call you.",
                "Ich will anrufen. | می‌خواهم زنگ بزنم. | I want to call.",
                "Ich *will fern. | x | y"), 0);
        Grammar.Lesson m = ml.get(0);
        eq("Ich sehe heute fern.", m.examples.get(0)[0], "marks taken out of the sentence");
        eq("Ich sehe heute *fern*.", m.marked.get(0), "marked sentence kept");
        eq("fern", spans(Grammar.highlights(m, 0), m.examples.get(0)[0]), "marked part");
        eq("Ich,an", spans(Grammar.highlights(m, 1), m.examples.get(1)[0]), "two marked parts");
        eq("anrufen", spans(Grammar.highlights(m, 2), m.examples.get(2)[0]), "no marks: the lesson's words");
        eq("Ich will fern.", m.examples.get(3)[0], "unpaired mark taken out");
        eq(0, Grammar.marks("Ich *will fern.").size(), "unpaired mark: no highlight");
        ok(!Grammar.marksOk("a ** b") && Grammar.marksOk("a *b* c") && !Grammar.marksOk("*a"), "marks pair up");
        eq("fern", spans(Grammar.highlights(m, "Ich sehe heute fern."), "Ich sehe heute fern."), "highlights of a sentence");
        Grammar mg = new Grammar(ml);
        boolean flagged = false;
        for (String p : mg.problems()) flagged |= p.contains("unpaired *");
        ok(flagged, "an unpaired mark is a problem");
        eq("", spans(Grammar.wordSpans("Fernsehen ist toll", Arrays.asList("fern")), "Fernsehen ist toll"), "whole words only");

        // ---------------------------------------------------------------- questions from examples
        Exercises.Question tq = LessonCards.translation(sep, 0, new java.util.Random(3));
        ok(tq != null && tq.options.size() == 3, "translation question");
        if (tq != null) eq(sep.examples.get(0)[1], tq.options.get(tq.answer), "its answer is the example's translation");
        eq(3, LessonCards.stars(5, 5), "all right: 3 stars");
        eq(2, LessonCards.stars(1, 2), "half: 2 stars");
        eq(0, LessonCards.stars(0, 3), "none right: no star");
        eq(1, LessonCards.stars(1, 3), "under half: 1 star");
        // 1.96: a lesson is done with at least half right
        eq(true, LessonCards.passed(2, 4), "half right: done");
        eq(false, LessonCards.passed(1, 4), "under half: not done yet");
        eq(true, LessonCards.passed(0, 0), "no questions: done");
        eq(0, LessonCards.stars(-1, 0), "no result: no stars");
        eq("★★☆", LessonCards.starText(2), "star text");

        // ---------------------------------------------------------------- the same card after another explanation language
        for (Grammar.Lesson l : g.all()) {
            List<LessonCards.Card> fa = LessonCards.plan(l, Lang.FA, 3), en = LessonCards.plan(l, Lang.EN, 3);
            for (int i = 0; i < fa.size(); i++) {
                int j = LessonCards.map(fa, i, en);
                LessonCards.Card a = fa.get(i), b = en.get(j);
                eq(a.type, b.type, l.id + ": same kind of card after the language change (" + i + ")");
                if (a.type == LessonCards.QUESTION) eq(a.items, b.items, l.id + ": the same question");
                if (a.type == LessonCards.EXAMPLES) ok(b.items.contains(a.items.get(0)), l.id + ": the same examples");
                eq(i, LessonCards.map(fa, i, fa), l.id + ": the same plan: the same card");
            }
        }
        // ---------------------------------------------------------------- the moving prefix of separable verbs
        ok(Arrays.equals(new int[]{4, 8, 21, 25}, LessonCards.movingSpan("Ich *sehe* jeden Abend *fern*.")), "verb and prefix");
        ok(LessonCards.movingSpan("*Kommst* du *mit*?") != null, "a question");
        eq(null, LessonCards.movingSpan("Ich habe *ferngesehen*."), "one marked part: nothing moves");
        eq(null, LessonCards.movingSpan("Ich *sehe* *fern*."), "nothing between verb and prefix");
        eq(null, LessonCards.movingSpan("Ich *sehe* fern, *weil* ich müde bin."), "the last part not at the end");
        eq(null, LessonCards.movingSpan("Ich *sehe* jeden Abend *fern*"), "no closing punctuation");
        eq(null, LessonCards.movingSpan("Ich *sehe* jeden *Abend fern*."), "two words do not move");
        eq(null, LessonCards.movingSpan("Ich *sehe* jeden Abend *fern."), "unpaired marks");
        // 1.29: the still picture of the move (animations off, a wrapped sentence, the screen reader)
        eq("Ich sehe fern jeden Abend.", LessonCards.prefixAfterVerb("Ich *sehe* jeden Abend *fern*."), "prefix right after the verb");
        eq("Kommst mit du?", LessonCards.prefixAfterVerb("*Kommst* du *mit*?"), "question: after the verb");
        eq("Der Zug kommt an um acht Uhr.", LessonCards.prefixAfterVerb("Der Zug *kommt* um acht Uhr *an*."), "verb in the middle");
        ok(Arrays.equals(new int[]{4, 8, 9, 13}, LessonCards.prefixAfterVerbSpan("Ich *sehe* jeden Abend *fern*.")), "span of the moved prefix");
        for (String mk : new String[]{"Ich *sehe* jeden Abend *fern*.", "*Kommst* du *mit*?", "Der Zug *kommt* um acht Uhr *an*."}) {
            int[] a = LessonCards.prefixAfterVerbSpan(mk), mv = LessonCards.movingSpan(mk);
            String before = LessonCards.prefixAfterVerb(mk), plain = Grammar.stripMarks(mk);
            eq(plain.substring(mv[2], mv[3]), before.substring(a[2], a[3]), "moved prefix span: " + mk);
            eq(plain.substring(mv[0], mv[1]), before.substring(a[0], a[1]), "verb span: " + mk);
            eq(plain.length(), before.length(), "same length: " + mk);
        }
        eq("Ich sehe fern jeden Abend. → Ich sehe jeden Abend fern.", LessonCards.stillPicture("Ich *sehe* jeden Abend *fern*."), "still picture in words");
        eq(null, LessonCards.stillPicture("Ich habe *ferngesehen*."), "no move: no picture");
        eq(null, LessonCards.prefixAfterVerbSpan("Ich *sehe* *fern*."), "no move: no span");
        List<String> moving = new ArrayList<>();
        for (Grammar.Lesson l : g.of(Lang.DE)) {
            boolean sepLesson = LessonCards.separable(l);
            if (LessonCards.keyMovingSpan(l) != null) moving.add(l.id);
            for (int i = 0; i < l.marked.size(); i++) {
                int[] mv = LessonCards.movingSpan(l.marked.get(i));
                if (mv == null) continue;
                String plain = l.examples.get(i)[0];
                ok(mv[0] < mv[1] && mv[1] < mv[2] && mv[2] < mv[3] && plain.substring(mv[3]).matches("[.!?…]+"),
                        l.id + ": the prefix ends the sentence: " + plain);
                if (sepLesson) ok(LessonCards.splitInfinitive(l, l.marked.get(i)) != null, l.id + ": infinitive of " + plain);
            }
        }
        eq(Arrays.asList("de-separable-verbs"), moving, "lessons whose first card moves the prefix");
        ok(!LessonCards.separable(g.get("de-insep-verbs")), "inseparable verbs: not a separable lesson");
        ok(!LessonCards.separable(g.get("de-modal-verbs")), "modal verbs: not a separable lesson");
        Grammar.Lesson sv = g.get("de-separable-verbs");
        eq("fern|sehen", String.join("|", LessonCards.splitInfinitive(sv, sv.marked.get(0))), "fernsehen split");
        eq("an|rufen", String.join("|", LessonCards.splitInfinitive(sv, sv.marked.get(1))), "anrufen split");
        eq("an|kommen", String.join("|", LessonCards.splitInfinitive(sv, sv.marked.get(2))), "ankommen split (from words)");
        eq(null, LessonCards.splitInfinitive(sv, "Er *gibt* das Buch *ab*."), "abgeben: not in the lesson");
        eq(null, LessonCards.splitInfinitive(sv, "Ich habe *ferngesehen*."), "no moving prefix: no split");

        // ---------------------------------------------------------------- table column widths
        int[] tw = LessonCards.tableWidths(new int[]{340, 80, 80}, new int[]{100, 60, 60}, 300);
        eq(135, tw[0], "wide first column: capped at 45% of the room");
        ok(tw[1] == 80 && tw[2] == 80, "the scrolling columns keep their natural width");
        tw = LessonCards.tableWidths(new int[]{340, 80}, new int[]{250, 60}, 300);
        eq(180, tw[0], "a long word: wider, but at most 60% of the room");
        tw = LessonCards.tableWidths(new int[]{100, 80}, new int[]{50, 50}, 300);
        ok(tw[0] == 160 && tw[1] == 140, "a table that fits fills the room: " + tw[0] + "," + tw[1]);
        tw = LessonCards.tableWidths(new int[]{120, 200, 200}, new int[]{60, 60, 60}, 300);
        ok(tw[0] == 120 && tw[1] == 200 && tw[2] == 200, "a narrow first column stays as it is");
        tw = LessonCards.tableWidths(new int[]{400}, new int[]{100}, 300);
        eq(400, tw[0], "a single column is not cut");
        for (int room : new int[]{240, 300, 360, 500})
            for (int w0 : new int[]{50, 200, 340, 600}) {
                int[] x = LessonCards.tableWidths(new int[]{w0, 90, 120}, new int[]{Math.min(w0, 150), 50, 50}, room);
                ok(x[0] <= room * 60 / 100 || x[0] + x[1] + x[2] <= room + 3, "room left for the other columns: " + w0 + " in " + room);
                ok(x[1] >= 90 && x[2] >= 120, "other columns at least their natural width");
            }

        // ---------------------------------------------------------------- progress
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("grammar");
        File f = new File(dir.toFile(), "grammar.json");
        long day = GrammarProgress.DAY, t0 = 1_764_000_000_000L;
        GrammarProgress p = new GrammarProgress(f);
        List<Grammar.Lesson> de = g.of(Lang.DE);
        eq(de.get(0).id, p.continueId(de), "nothing done: the first lesson");
        p.migrate(new java.util.HashSet<>(Arrays.asList(de.get(0).id)), t0);
        ok(p.done(de.get(0).id), "a lesson read before counts as done");
        ok(!p.due(de.get(0).id, t0 + 30 * day), "read before: no review");
        eq(0, p.stars(de.get(0).id), "read before: no stars");
        p.finish(de.get(0).id, 2, 2, t0);
        ok(p.due(de.get(0).id, t0 + day) && p.stars(de.get(0).id) == 3, "read before, then done as cards: stars and reviews");
        p.migrate(new java.util.HashSet<>(Arrays.asList(de.get(1).id)), t0);
        ok(!p.done(de.get(1).id), "migration happens once");
        eq(de.get(1).id, p.continueId(de), "next not done");
        String id = de.get(2).id;
        p.opened(id, t0);
        p.at(id, 2, 7, "1--");
        eq(id, p.continueId(de), "the lesson in progress comes first");
        eq(1, p.get(id).right(), "answers so far");
        p.finish(id, 2, 3, t0);
        ok(p.done(id) && !p.get(id).inProgress(), "finished");
        eq(2, p.stars(id), "2 of 3: two stars");
        // due the next day from its start (not 24 hours to the minute after the answer), some hours later at least
        ok(!p.due(id, t0 + 8 * 3_600_000L - 1) && p.due(id, t0 + day), "review after 1 day");
        p.finish(id, 3, 3, t0 + day);
        eq(3, p.stars(id), "better result kept");
        ok(!p.due(id, t0 + day + 2 * day) && p.due(id, t0 + day + 3 * day), "then after 3 days");
        p.finish(id, 0, 3, t0 + 4 * day);
        ok(p.due(id, t0 + 5 * day) && !p.due(id, t0 + 4 * day + 1000), "a poor review: one step back, again the next day");
        eq(3, p.stars(id), "best result stays");
        ok(!p.mastered(id), "but not mastered until a review is passed");
        p.finish(id, 3, 3, t0 + 5 * day);
        ok(p.mastered(id) && p.due(id, t0 + 8 * day) && !p.due(id, t0 + 7 * day), "passed: mastered again, then 3 days");
        p.finish(id, 3, 3, t0 + 8 * day);
        p.finish(id, 3, 3, t0 + 15 * day);
        p.finish(id, 3, 3, t0 + 36 * day);
        ok(!p.due(id, t0 + 400 * day), "after 1, 3, 7, 21 days: no more reviews");
        p.finish(id, 1, 3, t0 + 40 * day);
        eq(3, p.stars(id), "not due: doing it again keeps the best");
        p.suggest("de-perfekt", t0);
        p.suggest("de-perfekt", t0 + 1);
        eq("de-perfekt", p.suggestion(t0 + day), "suggested lesson");
        eq(2, p.suggestCount, "suggested twice");
        p.suggest("de-perfekt", "de|RULE|3|abc", t0 + 2);
        p.suggest("de-perfekt", "de|RULE|3|abc", t0 + 3);
        eq(3, p.suggestCount, "the same mistake checked again counts once");
        p.suggest("de-perfekt", "de|RULE|9|abc", t0 + 4);
        eq(4, p.suggestCount, "another mistake counts");
        eq(4, new GrammarProgress(f).suggestCount, "count kept in the file");
        GrammarProgress kf = new GrammarProgress(f);
        kf.suggest("de-perfekt", "de|RULE|3|abc", t0 + 5);
        eq(4, kf.suggestCount, "counted mistakes kept in the file");
        kf.suggest("en-articles", "en|R|0|x", t0 + 6);
        eq(1, kf.suggestCount, "another lesson: counting starts again");
        p.suggest("de-perfekt", t0 + 4);
        eq(null, p.suggestion(t0 + 20 * day), "an old suggestion is not shown");
        p.opened("de-perfekt", t0 + 2);
        eq(null, p.suggestion(t0 + 3), "opening the lesson clears the suggestion");
        // the questions' seed comes back with the place, and is gone once finished
        String sid = de.get(6).id;
        p.at(sid, 2, 7, "1-", 1234567890123456789L);
        eq(1234567890123456789L, new GrammarProgress(f).get(sid).seed, "question seed kept in the file (exactly)");
        p.at(sid, 3, 7, "10");
        eq(1234567890123456789L, p.get(sid).seed, "seed kept when moving on");
        // a done lesson gone through again is not "in progress" and not the lesson to continue
        p.finish(sid, 1, 2, t0);
        eq(0L, p.get(sid).seed, "finished: no seed");
        p.opened(sid, t0 + 50 * day);
        p.at(sid, 2, 7, "--", 5);
        ok(p.get(sid).midway() && !p.get(sid).inProgress(), "done, gone through again: midway, not in progress");
        ok(!sid.equals(p.continueId(de)), "a done lesson is not the one to continue");
        // a review without questions scores nothing and does not move the review on
        String rid = de.get(7).id;
        p.finish(rid, 2, 2, t0);
        int stage = p.get(rid).stage;
        p.finish(rid, 0, 0, t0 + day);
        eq(stage, p.get(rid).stage, "a review without questions: the stage stays");
        eq(3, p.stars(rid), "a review without questions: the stars stay");
        ok(p.due(rid, t0 + day + REVIEW1(day)), "it comes back again");
        GrammarProgress none = new GrammarProgress(null);
        none.finish(rid, 0, 0, t0);
        eq(0, none.stars(rid), "done without questions: no stars");
        // read back from the file
        GrammarProgress q = new GrammarProgress(f);
        ok(q.done(id) && q.done(de.get(0).id), "kept in the file");
        eq(3, q.stars(id), "stars kept");
        q.migrate(new java.util.HashSet<>(Arrays.asList(de.get(5).id)), t0);
        ok(!q.done(de.get(5).id), "migrated once, also after reading the file");
        // merge: the more advanced state wins, nothing is removed
        GrammarProgress other = new GrammarProgress(null);
        other.at(de.get(3).id, 3, 8, "");
        other.at(id, 4, 9, "");                       // not done there: the done state here stays
        other.finish(de.get(4).id, 1, 2, t0);
        q.merge(other.toJson());
        ok(q.done(id) && q.get(de.get(3).id).pos == 3 && q.done(de.get(4).id), "merged");
        ok(q.done(de.get(0).id), "nothing removed");
        // in the backup
        String text = Backup.create(new java.util.TreeMap<>(), "{}", "[]", null, q.toJson(), t0, "1.27");
        Backup.Contents c = Backup.read(text);
        ok(c.grammarJson != null, "grammar progress in the backup");
        GrammarProgress fromBackup = new GrammarProgress(null);
        fromBackup.merge(c.grammarJson);
        ok(fromBackup.done(id) && fromBackup.stars(id) == 3, "restored from the backup");
        eq(null, Backup.read(Backup.create(new java.util.TreeMap<>(), "{}", "[]", t0, "1.26")).grammarJson, "older backup: none");
        java.util.Map<String, String> settings = new java.util.TreeMap<>();
        settings.put("readLessons", "S:[\"de-perfekt\",\"en-articles\"]");
        eq(Arrays.asList("de-perfekt", "en-articles"), Backup.readLessons(Backup.read(Backup.create(settings, "{}", "[]", t0, "1.26"))),
                "lessons read, from an older backup");
        // a damaged file starts again, kept aside
        java.nio.file.Files.write(f.toPath(), "{broken".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        GrammarProgress broken = new GrammarProgress(f);
        ok(!broken.done(id), "damaged file: starts empty");
        File[] kept = FileStore.damagedDir(f).listFiles();
        ok(kept != null && kept.length == 1, "damaged file kept aside");
    }

    /** Persian explanations with German in them: each line has its direction, nothing of the text is lost. */
    private static void prose(Grammar g) throws IOException {
        // the screenshot: a tip that starts with a German word was drawn left to right
        String frau = "Frau و Herr فقط با نام خانوادگی می‌آیند: Frau Keller، Herr Brandt؛ هیچ‌وقت با اسم کوچک.";
        String[] lines = Prose.readable("•  " + frau).split("\n");
        eq(4, lines.length, "Frau/Herr: heading, two names, the rest");
        ok(lines[0].charAt(0) == Prose.RLM && lines[1].charAt(0) == Prose.LRM && lines[2].charAt(0) == Prose.LRM
                && lines[3].charAt(0) == Prose.RLM, "Frau/Herr: right to left, the names left to right");
        ok(lines[1].endsWith("Frau Keller") && lines[2].endsWith("Herr Brandt"), "one name a line");
        eq(Arrays.asList("der Käse, der Reis, der Honig", "das Brot, das Obst"),
                Prose.rows("der Käse، der Reis، der Honig؛ das Brot، das Obst"), "a group a line");
        eq(Arrays.asList("sehr (خیلی)", "nicht so (نه چندان):", "Die Küche ist richtig groß."),
                Prose.rows("sehr (خیلی)، nicht so (نه چندان): Die Küche ist richtig groß."), "the sentence after a colon");
        String wo = Prose.readable("Wo? جا را می‌پرسد: Ich bin im Kino؛ Wohin? جهت را می‌پرسد: Ich gehe ins Kino.");
        ok(wo.split("\n").length == 4 && wo.contains("Ich bin im Kino\n" + Prose.RLM),
                "a question word the Persian goes on about stays with the Persian: " + wo);

        // the parts a screen reader says with a Persian voice
        eq("0-8", runs("کتاب خوب» das Buch"), "Persian before German");
        eq("4-15", runs("das کتاب ۱۲ خوب, der"), "the digits between two Persian words belong to them");
        eq("0-4 8-12", runs("کتاب ab خانه"), "two parts");
        eq("", runs("das Buch 12"), "no Persian");
        eq("", runs(null), "no text");
        eq(Arrays.asList(0), Prose.persianStarts("du را برای دوستان و خانواده به کار می‌برند."), "Persian that starts with du");
        eq(Arrays.asList(5), Prose.persianStarts("Haus\ndu را برای دوستان و خانواده به کار می‌برند."), "only the Persian paragraph");
        for (String t : new String[]{"das Haus = خانه", "I am going home (دارم می‌روم).", "Hello, how are you?",
                "سلام به همه‌ی دوستان Haus", "", Prose.RLM + "du را برای دوستان و خانواده به کار می‌برند.",
                // an English label before Persian
                "Grammar quiz: ضمیرهای شخصی و فعل‌های sein و haben", "Not quite: خوشم می‌آید (از مزه‌اش)، خوشمزه است",
                "Lektion 3 · خوردن و نوشیدن در خانه و رستوران",
                // a word, a dash and its meaning (the words missed in a review)
                "der Tisch — میز بزرگ چوبی", "übernachten – شب را جایی ماندن"})
            ok(Prose.persianStarts(t).isEmpty(), "no mark needed: " + t);

        List<String> all = new ArrayList<>();
        try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(
                new FileInputStream("app/src/main/assets/class_starten_a1.txt"), "UTF-8"))) {
            for (String line; (line = in.readLine()) != null; )
                if (line.startsWith("tip: ")) all.add(line.substring(5).split(" \\| ")[0]);
        }
        ok(all.size() > 50, "the class tips are read: " + all.size());
        for (Grammar.Lesson l : g.all()) all.addAll(l.body(Lang.FA));
        for (String p : all) {
            String out = Prose.readable(p);
            // separators become line breaks; every letter and digit stays, in order
            eq(lettersOf(p), lettersOf(out), "nothing lost: " + p);
            if (out.equals(p)) continue;
            for (String line : out.split("\n")) ok(line.charAt(0) == Prose.RLM || line.charAt(0) == Prose.LRM, "each line has a direction: " + p);
        }
    }

    private static String lettersOf(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) b.append(s.charAt(i));
        return b.toString();
    }
}
