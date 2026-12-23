package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToIntFunction;

/**
 * What the learner chose in the introduction, Me and Settings is kept to everywhere: the language of the translations
 * of stories, phrases and examples, and the languages shown for a word looked up.
 */
public final class ChoicesTest {
    private static int checks, failures;
    static final String A = "app/src/main/assets/", J = "app/src/main/java/io/github/samaliyan/trilingo/";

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

    static String source(String name) throws IOException {
        return new String(Files.readAllBytes(new File(J + name).toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws IOException {
        translationLanguage();
        shownLanguages();
        senseChips();
        introduction();
        weeklyGoal();
        keptEverywhere();
        cardsWithFormerGerman();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** English explained in English is translated into Persian, not into German, which the learner may not know. */
    static void translationLanguage() throws IOException {
        eq(Lang.FA, Lang.translation(Lang.FA, Lang.EN), "English, explained in Persian");
        eq(Lang.FA, Lang.translation(Lang.EN, Lang.EN), "English, explained in English");
        eq(Lang.DE, Lang.translation(Lang.DE, Lang.EN), "English, explained in German (chosen)");
        eq(Lang.FA, Lang.translation(Lang.FA, Lang.DE), "German, explained in Persian");
        eq(Lang.EN, Lang.translation(Lang.EN, Lang.DE), "German, explained in English");
        eq(Lang.FA, Lang.translation(Lang.DE, Lang.DE), "German, explained in German");
        eq(Lang.FA, Lang.translation(null, Lang.DE), "nothing chosen");

        // every sentence of the English stories, for a learner of English with explanations in English
        List<Stories.Story> all;
        try (FileInputStream in = new FileInputStream(A + "stories_en.txt")) {
            all = Stories.read(in);
        }
        int lines = 0, persian = 0;
        for (Stories.Story s : all) for (Stories.Line l : s.lines) {
            lines++;
            if (Text.hasPersian(l.meaning(Lang.translation(Lang.EN, Lang.EN)))) persian++;
        }
        ok(lines > 500, "stories read: " + lines);
        eq(lines, persian, "sentences of the English stories with a Persian translation");

        // no screen has a rule of its own
        for (String f : new String[]{"StoriesActivity.java", "PhrasesActivity.java", "ShadowingActivity.java", "SentenceDrillActivity.java",
                "DialogueActivity.java", "WritingActivity.java"})
            ok(source(f).contains("Profile.translationLang("), f + " asks Profile for the language of its translations");
        // a conversation's lines to say from their meaning, those tapped and those saved follow it too: no Persian by itself
        eq(1, source("DialogueActivity.java").split("\\bt\\.fa\\b", -1).length, "t.fa in the conversations");
        ok(source("MainActivity.java").contains("nb.setExample(c, e.text, e.meaning(Profile.translationLang(store, learning)))"),
                "the word of the day is saved with its example as the card shows it");
        for (File f : new File(J).listFiles((d, n) -> n.endsWith(".java")))
            ok(!new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replaceAll("\\s+", " ")
                    .contains("explainLang() == Lang.FA ? Lang.FA : lang == Lang.DE"), f.getName() + ": no rule of its own");
    }

    static Set<Lang> langs(Lang... l) {
        Set<Lang> out = EnumSet.noneOf(Lang.class);
        out.addAll(Arrays.asList(l));
        return out;
    }

    static void shownLanguages() {
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "house", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        Lookup haus = new Lookup("Haus", Lang.DE, rs, "t", 1);
        eq(langs(Lang.EN), Shown.langs(haus, langs(Lang.EN, Lang.DE)), "Haus without Persian");
        eq(langs(Lang.EN, Lang.FA), Shown.langs(haus, langs(Lang.DE)), "only German chosen: a German word shows both");
        eq(langs(Lang.EN, Lang.FA), Shown.langs(haus, EnumSet.allOf(Lang.class)), "all chosen");
        eq(langs(), Shown.langs(null, langs(Lang.EN)), "no lookup");

        String back = Notebook.summary(haus);
        eq("house\nخانه", Shown.meaning(back, Lang.DE, EnumSet.allOf(Lang.class)), "all chosen: as it is");
        eq("house", Shown.meaning(back, Lang.DE, langs(Lang.EN, Lang.DE)), "without Persian");
        eq("خانه", Shown.meaning(back, Lang.DE, langs(Lang.FA)), "only Persian");
        eq("house\nخانه", Shown.meaning(back, Lang.DE, langs(Lang.DE)), "never empty");
        eq("das Haus", Shown.meaning("das Haus\nخانه", Lang.EN, langs(Lang.EN, Lang.DE)), "an English word's other line is German");
        eq("خانه", Shown.meaning("das Haus\nخانه", Lang.EN, langs(Lang.EN, Lang.FA)), "German off");
        eq("house", Shown.meaning("house\nHaus", Lang.FA, langs(Lang.EN)), "a Persian word: English, then German");
        eq("Haus", Shown.meaning("house\nHaus", Lang.FA, langs(Lang.DE)), "a Persian word, only German");
        eq("house", Shown.meaning("house", Lang.FA, langs(Lang.DE)), "one line: kept");
        eq("خانه", Shown.meaning("خانه", Lang.DE, langs(Lang.EN)), "only a Persian meaning: kept");
        eq("", Shown.meaning("", Lang.DE, langs(Lang.EN)), "no meaning");
    }

    /** "Which meaning?" in a shown language: over the words of the app's level lists. */
    static void senseChips() throws IOException {
        Dict en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt")), de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Senses.Lex lex = Senses.lex(en, de);
        Dict.Entry e = de.find("Bank");
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : Lang.DE.targets()) rs.add(new Lookup.Result(t, e.targets.get(t).get(0).terms.get(0), e.targets.get(t)));
        Lookup bank = new Lookup("Bank", Lang.DE, rs, Dict.SERVICE, 1);
        List<String> chips = new ArrayList<>();
        for (Senses.Option o : Senses.of(bank, null, new HashSet<>(Arrays.asList("noun")), e.targets, lex)) {
            chips.add(Senses.label(bank, o, langs(Lang.EN)));
            eq(o.label, Senses.label(bank, o, langs(Lang.EN, Lang.FA)), "with Persian: its own word");
        }
        eq(Arrays.asList("bank", "bench"), chips.subList(0, Math.min(2, chips.size())), "Bank without Persian");

        // two meanings with the same English word are one chip: the chosen one, so that it is marked
        List<Senses.Option> two = new ArrayList<>();
        Lookup until = null;
        for (String w : new String[]{"bis", "anstatt", "außerhalb"}) {
            Dict.Entry x = de.exact(w);
            List<Lookup.Result> r = new ArrayList<>();
            Set<String> kinds = new HashSet<>();
            for (Lang t : Lang.DE.targets()) {
                r.add(new Lookup.Result(t, x.targets.get(t).get(0).terms.get(0), x.targets.get(t)));
                for (Lookup.Sense s : x.targets.get(t)) if (s.pos != null) kinds.add(s.pos);
            }
            Lookup look = new Lookup(w, Lang.DE, r, Dict.SERVICE, 1);
            List<Senses.Option> os = Senses.of(look, null, kinds, x.targets, lex);
            for (Senses.Option a : os) for (Senses.Option b : os)
                if (two.isEmpty() && os.indexOf(a) < os.indexOf(b) && Senses.label(look, a, langs(Lang.EN)).equals(Senses.label(look, b, langs(Lang.EN)))) {
                    two.addAll(Arrays.asList(a, b));
                    until = look;
                }
        }
        eq(2, two.size(), "a word with two meanings that are one in English");
        for (Senses.Option o : two) {
            Map<String, Senses.Option> one = Senses.chips(until, two, langs(Lang.EN), x -> x == o);
            eq(1, one.size(), "one chip");
            eq(o, one.values().iterator().next(), "it is the chosen meaning's");
        }
        eq(two.get(0), Senses.chips(until, two, langs(Lang.EN), x -> false).values().iterator().next(), "none chosen: the first's");

        int words = 0, rows = 0, kept = 0, foreign = 0;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            Dict d = l == Lang.DE ? de : en;
            for (String line : Files.readAllLines(new File(A + (l == Lang.DE ? "levels_de.txt" : "levels_en.txt")).toPath(), StandardCharsets.UTF_8)) {
                String w = line.split("\t")[0].trim();
                Dict.Entry x = w.isEmpty() || w.startsWith("#") || w.startsWith("//") ? null : d.exact(w);
                if (x == null) continue;
                List<Lookup.Result> r = new ArrayList<>();
                Set<String> kinds = new HashSet<>();
                for (Lang t : l.targets()) {
                    List<Lookup.Sense> ss = x.targets.get(t);
                    if (ss == null || ss.isEmpty() || ss.get(0).terms.isEmpty()) continue;
                    r.add(new Lookup.Result(t, ss.get(0).terms.get(0), ss));
                    if (t == Lang.FA) for (Lookup.Sense s : ss) if (s.pos != null) kinds.add(s.pos);
                }
                if (r.size() < 2) continue;
                words++;
                Lookup look = new Lookup(x.word, l, r, Dict.SERVICE, 1);
                List<Senses.Option> os = Senses.of(look, null, kinds, x.targets, lex);
                if (os.isEmpty()) continue;
                rows++;
                Set<String> labels = new LinkedHashSet<>();
                for (Senses.Option o : os) {
                    String s = Senses.label(look, o, Shown.langs(look, langs(Lang.EN, Lang.DE)));
                    if (Text.hasPersian(s)) foreign++;
                    if (!s.isEmpty()) labels.add(s);
                }
                if (labels.size() >= 2) kept++;
            }
        }
        System.out.println("which meaning, without Persian: " + words + " words, " + rows + " with a choice, " + kept + " keep it");
        ok(rows > 500, "words with a choice: " + rows);
        eq(0, foreign, "no Persian chip while Persian is not shown");
        ok(kept * 10 >= rows * 8, "most keep the choice in the other language: " + kept + " of " + rows);
    }

    /** Who is asked for language and level, and that nobody gets past the questions without answering them. */
    static void introduction() throws IOException {
        ok(Intro.asks(false, false, true, true), "a new install");
        ok(Intro.asks(false, false, false, true), "installed over an older version that was never opened");
        ok(Intro.asks(false, true, false, false), "closed on the questions, and updated since");
        ok(!Intro.asks(false, false, false, false), "an updated app with data");
        for (boolean pending : new boolean[]{false, true}) for (boolean never : new boolean[]{false, true})
            for (boolean unused : new boolean[]{false, true}) ok(!Intro.asks(true, pending, never, unused), "answered before: never again");

        // Next from the first page to the end; three pages about the app at most
        int page = Intro.QUESTIONS, seen = 0;
        ok(!Intro.skippable(page), "the questions cannot be skipped");
        for (int to; (to = Intro.next(page)) != Intro.DONE; page = to) {
            eq(page == Intro.QUESTIONS, Intro.answers(page, to), "going on from page " + page);
            ok(Intro.skippable(to), "page " + to + " can be skipped");
            eq(page, Intro.back(to, true, true), "Back from page " + to);
            seen++;
        }
        eq(3, seen, "pages about the app");
        eq(Intro.LEAVE, Intro.back(Intro.QUESTIONS, false, true), "Back on the questions leaves the app");
        ok(!Intro.answers(Intro.QUESTIONS, Intro.LEAVE), "and answers nothing");
        eq(Intro.DONE, Intro.back(Intro.QUESTIONS, true, false), "opened from Settings: back to Settings");
        // first opened with a text from another app: not answered yet, and opened in Settings
        eq(Intro.DONE, Intro.back(Intro.QUESTIONS, false, false), "opened from Settings before it was answered: to Settings, not out of the app");

        // kept on this phone: a backup must not bring the questions back on another
        ok(source("Store.java").matches("(?s).*LOCAL = new java\\.util\\.HashSet<>\\(java\\.util\\.Arrays\\.asList\\([^;]*K_INTRO_PENDING.*"),
                "the open introduction is not in a backup");
        String xml = new String(Files.readAllBytes(new File("app/src/main/res/values/strings.xml").toPath()), StandardCharsets.UTF_8);
        for (String q : new String[]{"intro_ask_language", "intro_ask_level", "intro_ask_explain"}) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("name=\"" + q + "\">([^<]*)<").matcher(xml);
            ok(m.find() && Text.hasPersian(m.group(1)) && m.group(1).endsWith("؟") && m.group(1).length() <= 30, q + ": one short Persian question");
        }
    }

    /** No weekly goal nobody chose; the one chosen, and the former 20 of who works with it, stay. */
    static void weeklyGoal() {
        ok(WeekGoal.beginsWithout(false, false), "a new learner");
        ok(!WeekGoal.beginsWithout(false, true), "words or practice before 2.09");
        ok(!WeekGoal.beginsWithout(true, false), "a goal chosen");
        eq(0, WeekGoal.inEffect(null, true), "a new learner: no goal");
        eq(20, WeekGoal.inEffect(null, false), "works with the former goal");
        for (int g : WeekGoal.GOALS) for (boolean none : new boolean[]{false, true}) eq(g, WeekGoal.inEffect(g, none), "chosen: " + g);
        eq(0, WeekGoal.inEffect(7, true), "damaged");
        eq(20, WeekGoal.inEffect(7, false), "damaged, former goal");

        // a new phone: an older version's backup without a word about the goal brings the 20 along, a newer one's says "none"
        ToIntFunction<String> kind = k -> k.equals(WeekGoal.KEY) ? 'i' : 0;
        Map<String, String> old = new TreeMap<>(Collections.singletonMap("theme", "i:1"));
        WeekGoal.fromBackup(old);
        eq("i:20", old.get(WeekGoal.KEY), "a backup before 2.09");
        Map<String, String> mine = new TreeMap<>(Collections.singletonMap(WeekGoal.NONE, "b:true"));
        eq("i:20", RestoreRules.changes(mine, old, null, kind).get(WeekGoal.KEY), "restored on a new phone");
        mine.put(WeekGoal.KEY, "i:0");
        eq(null, RestoreRules.changes(mine, old, null, kind).get(WeekGoal.KEY), "not over a choice made here");
        Map<String, String> none = new TreeMap<>(Collections.singletonMap(WeekGoal.NONE, "b:true"));
        WeekGoal.fromBackup(none);
        eq(null, none.get(WeekGoal.KEY), "a backup of a learner without a goal");
        ok(RestoreRules.changes(new TreeMap<>(), none, null, kind).isEmpty(), "takes the goal of nobody");
        Map<String, String> set = new TreeMap<>(Collections.singletonMap(WeekGoal.KEY, "i:35"));
        WeekGoal.fromBackup(set);
        eq("i:35", set.get(WeekGoal.KEY), "a goal set");
        Map<String, String> empty = new TreeMap<>();
        WeekGoal.fromBackup(empty);
        ok(empty.isEmpty(), "a backup without settings");
    }

    /** Settings that several screens ask for, asked for in one way. */
    static void keptEverywhere() throws IOException {
        int dialogs = 0;
        for (File f : new File(J).listFiles((d, n) -> n.endsWith(".java"))) {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            // words looked up are not reviewed while they are not saved: only the switch itself asks for the wish alone
            if (!f.getName().equals("Store.java") && !f.getName().equals("SettingsActivity.java"))
                ok(!s.contains("reviewRecent()"), f.getName() + " asks for recentInReview()");
            // a dialog in the app's own light, dark or style colours, whatever the phone's are
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("new (?:android\\.app\\.)?(AlertDialog\\.Builder|TimePickerDialog|DatePickerDialog)\\(\\s*([^;]{0,60})").matcher(s);
            while (m.find()) {
                dialogs++;
                ok(m.group(2).contains("dialogTheme()"), f.getName() + ": " + m.group().replaceAll("\\s+", " "));
            }
        }
        ok(dialogs > 40, "dialogs: " + dialogs);
    }

    /**
     * Cards that 2.08 saved for English explained in English: a phrase with its German as the meaning, a word with the
     * story's German under its sentence. They get the Persian; what the learner wrote and all else on the cards stays.
     */
    static void cardsWithFormerGerman() throws IOException {
        List<Stories.Story> stories;
        List<Phrases.Situation> phrases;
        try (FileInputStream in = new FileInputStream(A + "stories_en.txt")) {
            stories = Stories.read(in);
        }
        try (FileInputStream in = new FileInputStream(A + "phrases.txt")) {
            phrases = Phrases.read(in);
        }
        FormerGerman former = new FormerGerman(stories, phrases);
        int n = 0;
        for (Stories.Story st : stories) for (Stories.Line l : st.lines) if (l.fa.equals(former.of(l.text, l.other))) n++;
        for (Phrases.Situation p : phrases) for (Phrases.Phrase x : p.phrases) if (x.fa.equals(former.of(x.en, x.de))) n++;
        int all = 0;
        for (Stories.Story st : stories) all += st.lines.size();
        for (Phrases.Situation p : phrases) all += p.phrases.size();
        eq(all, n, "every sentence of the stories and phrases is found with its Persian");
        eq("رضا باورش نمی‌شود.", former.of("Reza can’t believe it.", "Reza kann es nicht glauben."), "a sentence that was changed after 2.09, as it was");
        eq("بعد فکر تازه‌ای به ذهن لیلا می‌رسد.", former.of("Then Leila has a new idea.", "Dann hat Leila eine neue Idee."), "and one whose person has another name now");
        eq(null, former.of("Reza can’t believe it.", "Reza glaubt es nicht."), "with the learner's own German: not touched");
        ok(new FormerGerman(java.util.Collections.emptyList(), java.util.Collections.emptyList()).isEmpty(), "the files not read: nothing is known");

        Phrases.Phrase p = phrases.get(0).phrases.get(0), p2 = phrases.get(1).phrases.get(1), p3 = phrases.get(2).phrases.get(0);
        Stories.Line l = stories.get(0).lines.get(0), l2 = stories.get(1).lines.get(2);
        File f = File.createTempFile("former", ".json");
        Files.delete(f.toPath());
        long day = Notebook.DAY, now = 1_000 * day;
        Notebook nb = new Notebook(f);
        Notebook.Card phrase = nb.save(Lang.EN, p.en, p.de, "Phrases", now);
        nb.answer(phrase, Notebook.GOOD, now + day);
        Notebook.Card word = nb.save(Lang.EN, "neighbour", "Nachbar\nهمسایه", "Stories", now);
        nb.setExample(word, l.text, l.other);
        nb.answer(word, Notebook.EASY, now + day);
        // the learner's own: another German for the app's sentence, their own sentence, a word, a German card
        nb.save(Lang.EN, p2.en, p2.de + " (höflich)", "", now);
        Notebook.Card own = nb.save(Lang.EN, "garden", "Garten", "", now);
        nb.setExample(own, "My garden is small.", "Mein Garten ist klein.");
        Notebook.Card mixed = nb.save(Lang.EN, "street", "خیابان", "", now);
        nb.setExample(mixed, l2.text, l.other);                      // the German of another sentence
        nb.save(Lang.DE, p3.de, p3.en, "", now);
        String before = nb.toJson();
        int open = FormerGerman.open(nb);
        ok(open != 0, "there is something to look at");

        eq(2, former.apply(nb), "the phrase and the word of the story");
        eq(p.fa, nb.get(Lang.EN, p.en).back, "the phrase is asked with its Persian");
        eq(l.fa, nb.get(Lang.EN, "neighbour").exampleTr, "the sentence has its Persian");
        // put back by hand, the notebook is letter for letter the one before: schedule, history, folders, own texts
        String after = nb.toJson();
        eq(before, after.replace("\"b\":" + Json.quote(p.fa), "\"b\":" + Json.quote(p.de))
                .replace("\"et\":" + Json.quote(l.fa), "\"et\":" + Json.quote(l.other)), "nothing else has changed");
        FileStore.flush(8000);
        eq(after, new Notebook(f).toJson(), "and it is kept");
        Files.deleteIfExists(f.toPath());

        int left = FormerGerman.open(nb);
        ok(left != 0 && left != open, "the learner's own are left");
        eq(0, former.apply(nb), "a second time nothing changes");
        eq(left, FormerGerman.open(nb), "and nothing new is to be looked at");
        nb.save(Lang.EN, p3.en, p3.de, "", now);                     // from a backup of 2.08, read later
        ok(FormerGerman.open(nb) != left, "a card that comes later is looked at");
        eq(1, former.apply(nb), "and gets its Persian");
        eq(0, FormerGerman.open(new Notebook(null)), "no cards: the stories are not read");
        ok(source("Backfill.java").contains("Profile.translationLang(store, Lang.EN) != Lang.FA) return;"), "who chose German keeps it");
    }
}
