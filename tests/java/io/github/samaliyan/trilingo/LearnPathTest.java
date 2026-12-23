package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Learn's path day by day: the plan ({@link LearnDay}), the lessons, the saved words and the grammar as the screen runs
 * them, for months, with learners of several kinds. The path must keep moving: no empty day, new words again and again,
 * and never back. And the words it teaches.
 */
public final class LearnPathTest {
    private static int checks, failures;
    private static final String A = "app/src/main/assets/";
    private static final long DAY = 86_400_000L, T0 = 1_767_261_600_000L + 9 * 3_600_000L;      // 2026-01-01, evening
    private static final Map<Lang, Dict> DICT = new EnumMap<>(Lang.class);
    private static final Map<Lang, Words> WORDS = new EnumMap<>(Lang.class);
    private static final Map<Lang, Levels> LEVELS = new EnumMap<>(Lang.class);
    private static Nouns nouns;
    private static CourseThemes themes;
    private static Grammar grammar;

    static void load() throws Exception {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"));
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        themes = CourseThemes.read(new FileInputStream(A + "course_themes.txt"));
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            DICT.put(l, Dict.read(l, new FileInputStream(A + "dict_" + l.code + ".txt")));
            WORDS.put(l, Words.read(l, new FileInputStream(A + "words_" + l.code + ".txt")));
            LEVELS.put(l, Levels.read(new FileInputStream(A + "levels_" + l.code + ".txt")));
        }
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        grammar = new Grammar(all);
    }

    public static void main(String[] args) throws Exception {
        load();
        words();
        rules();
        arranged();
        sameMeaning();
        // the learners, at the same time (each its own course)
        List<Thread> runs = new ArrayList<>();
        for (Learner x : learners()) {
            Thread t = new Thread(() -> {
                try {
                    x.run();
                } catch (RuntimeException | Error e) {
                    e.printStackTrace();
                    ok(false, x.name + ": " + e);
                }
            }, x.name);
            t.start();
            runs.add(t);
        }
        for (Thread t : runs) t.join();
        System.out.println("LearnPathTest: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ the words taught

    private static List<Course.Entry> entries(Lang l, String level) {
        return Course.entries(l, level, LEVELS.get(l), WORDS.get(l), DICT.get(l), nouns, (x, w) -> {
            Dict.Entry e = DICT.get(x).find(w);
            if (e == null) return false;
            for (List<Lookup.Sense> senses : e.targets.values()) if (!senses.isEmpty()) return "verb".equalsIgnoreCase(senses.get(0).pos);
            return false;
        }, themes);
    }

    /** The units of A1 by theme: every word of the file is taught, in its unit, with a meaning and an article. */
    static void themes() {
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            List<CourseThemes.Theme> all = themes.of(l, "A1");
            ok(all.size() >= 45, l + ": themes: " + all.size());
            Map<String, String> where = new HashMap<>();
            for (CourseThemes.Theme t : all) {
                eq(Course.UNIT, t.words.size(), l + " " + t.title + ": a whole unit");
                for (String w : t.words) eq(null, where.put(w, t.title), l + " " + t.title + ": " + w + " in one unit only");
            }
            List<List<Course.Entry>> units = Course.units(entries(l, "A1"));
            for (int i = 0; i < all.size(); i++) {
                List<String> words = new ArrayList<>();
                for (Course.Entry e : units.get(i)) {
                    words.add(e.word);
                    String[] back = e.back.split("\n");
                    String own = themes.meaning(l, e.word);
                    ok(own == null || own.equals(e.back), "the meaning of the theme: " + e.word + ": " + e.back);
                    ok(back.length == 2 && !back[0].trim().isEmpty() && !back[1].trim().isEmpty(), "both meanings: " + e.word + ": " + e.back);
                    if (l == Lang.DE && e.word.length() > 1 && Character.isUpperCase(e.word.charAt(0)) && !e.word.matches("Geschwister|Eltern|Großeltern"))
                        ok(e.display.matches("(der|die|das)(/(der|die|das))? .+") && e.noun, "with its article: " + e.display);
                }
                eq(all.get(i).words, words, l + " unit " + (i + 1));
                eq(all.get(i).title, CourseThemes.title(units.get(i)), "its title");
            }
            for (int i = all.size(); i < units.size(); i++) eq("", CourseThemes.title(units.get(i)), "no theme after the themes");
        }
        for (Course.Entry e : entries(Lang.EN, "A2")) eq("", e.theme, "none at A2");
        for (Course.Entry e : entries(Lang.DE, "A1")) if (e.word.equals("Stift")) {
            eq("der Stift", e.display, "with the article of its meaning");
            Course.WordState s = new Course(null).candidate(Lang.DE, e.word, e.display, e.back, e.noun, e.verb);
            ok(e.noun, "a noun like the others");
            eq(java.util.Arrays.asList("der Stift"), Course.accepted(s, nouns), "typed as der Tisch is, not das Stift");
        }
        for (Course.Entry e : entries(Lang.EN, "A1")) if (e.word.equals("dress")) ok(!e.verb, "dress, das Kleid: not asked as a verb");
        eq("A1", themes.level(Lang.DE, "Speisekarte"), "taught at A1");
        eq(null, themes.level(Lang.DE, "Regierung"), "in no theme");
        // a unit mixed with words met before: its title is that of most of its words
        List<Course.Entry> de = entries(Lang.DE, "A1"), mix = new ArrayList<>(de.subList(0, 3));
        mix.addAll(de.subList(24, 29));
        eq("Family", CourseThemes.title(mix), "five of eight words");
        mix = new ArrayList<>(de.subList(0, 3));
        mix.addAll(de.subList(8, 11));
        mix.addAll(de.subList(24, 26));
        eq("", CourseThemes.title(mix), "no theme has half of them");
    }

    static void words() {
        Map<String, Set<String>> by = new HashMap<>();
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) for (String lv : new String[]{"A1", "A2", "B1", "B2", "C1"}) {
            Set<String> w = new HashSet<>();
            for (Course.Entry e : entries(l, lv)) {
                ok(w.add(e.word), l + " " + lv + ": each word once: " + e.word);
                ok(!CourseWords.rude(e.word), l + " " + lv + ": no rude word: " + e.word);
                ok(Text.hasPersian(e.back) && !WordQuiz.shown(e.back).isEmpty(), "a Persian meaning: " + e.word);
            }
            ok(w.size() > 300, l + " " + lv + ": enough words: " + w.size());
            by.put(l.code + lv, w);
        }
        for (String x : new String[]{"ja", "nein", "danke", "bitte", "sehr", "Mensch", "morgen", "Morgen", "essen", "Essen", "Montag", "Januar", "heißen"})
            ok(by.get("deA1").contains(x), "German A1 teaches " + x);
        for (String x : new String[]{"yes", "no", "Monday", "Sunday", "January", "May", "hello", "umbrella", "seventy"})
            ok(by.get("enA1").contains(x), "English A1 teaches " + x);
        for (String x : new String[]{"proletariat", "edema", "carrion", "penis", "may", "march", "womanizer"})
            ok(!by.get("enA1").contains(x), "English A1 does not teach " + x);
        for (String x : new String[]{"mensch", "Mache", "herzen", "Schau"}) ok(!by.get("deA1").contains(x), "no form of another word: " + x);
        ok(!by.get("enA2").contains("adulterer"), "nor a rare one under A2");
        for (String x : new String[]{"whole", "though", "since", "unlike", "boss", "worried", "lost", "dead"}) ok(by.get("enA2").contains(x), "English A2 teaches " + x);
        for (String x : new String[]{"recht", "wohl", "eben", "halt"}) ok(by.get("deA2").contains(x), "German A2 teaches " + x);
        ok(!by.get("deA2").contains("freuen"), "freuen without its sich is looked up, not taught as: to please");
        themes();
        ok(by.get("deB1").contains("Seele"), "the other levels as before");
        for (String x : new String[]{"entlang", "außerhalb"}) ok(by.get("deB1").contains(x), "German B1 teaches " + x);
        // the noun that is meant, not the rare word with the same letters in small ones
        String[][] nouns = {{"A1", "Ei", "تخم‌مرغ"}, {"A1", "Regen", "باران"}, {"A1", "Wagen", "ماشین"}, {"A1", "Licht", "نور"}, {"A1", "Klasse", "کلاس"},
                {"A1", "Weg", "راه"}, {"A2", "Plan", "برنامه"}, {"A2", "Rücken", "پشت"}, {"A2", "Fest", "جشن"}, {"B1", "Rauch", "دود"}, {"B2", "Schal", "شال‌گردن"}};
        for (String[] n : nouns) {
            int found = 0;
            for (Course.Entry e : entries(Lang.DE, n[0])) {
                if (e.word.equals(n[1])) {
                    found++;
                    ok(WordQuiz.shown(e.back).startsWith(n[2]) && e.noun, "its meaning and article: " + e.display + " " + e.back);
                }
                ok(!e.word.equals(n[1].toLowerCase()) || n[1].equals("Weg") || n[1].equals("Fest"), "not the small word: " + e.word);
            }
            eq(1, found, n[1] + " is taught once");
        }
        // the days with a meaning of their own
        for (Course.Entry e : entries(Lang.EN, "A1")) if (e.word.equals("March")) eq("مارس (ماه)", WordQuiz.shown(e.back), "March is the month");
    }

    // ------------------------------------------------------------------ single rules

    static void rules() {
        Course c = new Course(null);
        long now = T0;
        List<Course.Entry> a1 = entries(Lang.DE, "A1");
        Random rnd = new Random(5);
        Course.WordState tisch = word("Tisch", "der Tisch", true, false), gehen = word("gehen", "gehen", false, true);
        // a word known well is recalled: never only an article, a form or the word read aloud
        c.listening = true;
        Set<Integer> kinds = new HashSet<>();
        for (Course.WordState s : new Course.WordState[]{tisch, gehen}) for (int stage = 0; stage <= 5; stage++) for (int right = 0; right < 8; right++) {
            s.stage = stage;
            s.right = right;
            int k = c.practise(s, a1, rnd).kind;
            ok(Course.recalls(k), "stage " + stage + ": a question that shows the word is known: " + k);
            if (stage >= 4) kinds.add(k);
        }
        eq(new HashSet<>(Arrays.asList(Course.SAY_MEANING, Course.LISTEN, Course.WRITE)), kinds, "in turn: said, heard, typed");
        c.speaking = false;
        for (int right = 0; right < 8; right++) {
            tisch.right = right;
            ok(!Course.spoken(c.practise(tisch, a1, rnd).kind), "cannot speak now: not asked to be said");
        }
        tisch.mistakes[Course.SPEAKING] = 1;
        ok(!Course.spoken(c.practise(tisch, a1, rnd).kind), "nor for a mistake in saying it");
        c.speaking = true;
        eq(Course.SAY, c.practise(tisch, a1, rnd).kind, "else read aloud");
        Course.Exercise say = new Course.Exercise(Course.SAY_MEANING, tisch, new ArrayList<>(), "", "", "", false);
        eq(Course.WRITE, c.silent(say).kind, "said now: typed instead");
        tisch.mistakes[Course.SPEAKING] = 0;
        // an article question leaves the stage, and the word is recalled too in the same review
        tisch.stage = 3;
        tisch.mistakes[Course.ARTICLE] = 2;
        List<Course.Exercise> r = c.review(new ArrayList<>(Arrays.asList(tisch)), a1, rnd, 15);
        eq(2, r.size(), "its article, and the word");
        eq(Course.ARTICLE_Q, r.get(0).kind, "the article first");
        ok(Course.recalls(r.get(1).kind), "then the word recalled");
        c.answer(r.get(0), WordQuiz.RIGHT, true, now);
        eq(3, tisch.stage, "an article guessed moves nothing");
        eq(1, tisch.mistakes[Course.ARTICLE], "but puts a mistake right");
        c.answer(r.get(1), WordQuiz.WRONG, true, now, Course.ARTICLE);
        eq(3, tisch.stage, "the word typed with a wrong article: not forgotten");
        eq(2, tisch.mistakes[Course.ARTICLE], "the article is what was wrong");
        c.answer(r.get(1), WordQuiz.ALMOST, true, now, Course.ARTICLE);
        eq(4, tisch.stage, "typed without its article: known");
        eq(2, tisch.mistakes[Course.ARTICLE], "its article still to be practised");

        // the new words a day: the number chosen is the most
        c.chooseDaily(Lang.DE, 3);
        for (int i = 0; i < 6; i++) c.finished(Lang.DE, 100, 10, now);
        eq(3, c.track(Lang.DE).dailyNew, "3 chosen: never more");
        ok(!c.finished(Lang.DE, 100, 10, now), "10 words met: too early to move up");
        ok(c.finished(Lang.DE, 100, 60, now), "60 met, all easy: offered");
        ok(!c.finished(Lang.DE, 100, 60, now + DAY), "not again the next day");
        ok(c.finished(Lang.DE, 100, 60, now + 8 * DAY), "but a week later");
        c.track(Lang.DE).newToday = 3;
        c.setLevel(Lang.DE, "A2");
        eq(3, c.newLeft(Lang.DE), "a new level: its new words come today");
        ok(!c.finished(Lang.DE, 100, 60, now + 30 * DAY), "and the old lessons say nothing about it");
        Course back = new Course(null);
        back.merge(c.toJson());
        eq(c.toJson(), back.toJson(), "all of it kept in the file");

        // fewer new words the more are due, at least one, none after a long break
        int last = 5;
        for (int due = 0; due < 100; due++) {
            int n = Course.suits(5, due);
            ok(n <= last && n >= (due < Course.PAUSE ? 1 : 0), due + " due: " + n);
            last = n;
        }
        eq(0, last, "a hundred due: none");
        eq(3, Course.suits(3, Course.FEW), "a normal day: all of them");
        Course fewer = new Course(null);
        Course.Track ft = fewer.track(Lang.DE);
        ft.dailyNew = 3;
        fewer.newDay(Lang.DE, now);
        fewer.plan(Lang.DE, 0);
        ft.dailyNew = 4;
        ok(!ft.cut && ft.limit == 3, "the number raised after today's lesson: today's was not cut");
        fewer.newDay(Lang.DE, now + DAY);
        fewer.plan(Lang.DE, 30);
        ok(ft.cut && ft.limit < 4, "30 due: fewer today");
        // the own words of a day are counted, kept in the file, and start again the next day
        for (int i = 0; i < 3; i++) fewer.ownAsked(Lang.DE, now + DAY);
        eq(3, fewer.ownAskedOn(Lang.DE, now + DAY), "three asked");
        Course kept = new Course(null);
        kept.merge(fewer.toJson());
        eq(3, kept.ownAskedOn(Lang.DE, now + DAY), "kept");
        ok(kept.track(Lang.DE).cut, "and why there are fewer");
        eq(0, kept.ownAskedOn(Lang.DE, now + 2 * DAY), "all again the next day");
        // from before 2.04, without the learner's number: a low one had come by itself
        Course older = new Course(null);
        older.merge("{\"learning\":\"de\",\"tracks\":{\"de\":{\"level\":\"A1\",\"new\":3},\"en\":{\"level\":\"A1\",\"new\":8}},\"words\":[]}");
        eq(5, older.track(Lang.DE).most, "up to the usual five");
        eq(8, older.track(Lang.EN).most, "eight stay eight");

        // verb forms by level
        for (int i = 0; i < 60; i++) {
            c.setLevel(Lang.DE, "A1");
            Course.Exercise f = c.form(gehen, rnd);
            ok(f == null || f.tense.equals("Präsens") || f.tense.equals("Perfekt"), "German A1: Präsens and Perfekt: " + (f == null ? "" : f.tense));
            Course.Exercise rain = c.form(word("regnen", "regnen", false, true), rnd);
            ok(rain != null && rain.person.startsWith("er"), "it rains, not du regnest");
        }
        ok(Course.tenseOf(Lang.DE, "A1", "haben", "Simple past") && !Course.tenseOf(Lang.DE, "A1", "können", "Simple past"), "hatte at A1");
        ok(Course.tenseOf(Lang.DE, "A2", "können", "Simple past") && !Course.tenseOf(Lang.DE, "A2", "gehen", "Simple past"), "konnte at A2");
        ok(Course.tenseOf(Lang.DE, "B1", "gehen", "Simple past"), "ging from B1");
        ok(!Course.tenseOf(Lang.EN, "A1", "go", "Simple past") && Course.tenseOf(Lang.EN, "A1", "be", "Simple past"), "was at A1, went later");

        // a word only saved is no practice: the reminder still comes; the streak goes on with it as before
        Notebook day = new Notebook(null);
        day.save(Lang.DE, "Tisch", "table\nمیز", "F", now);
        ok(day.progress.active(Progress.day(now)) && !day.progress.practised(Progress.day(now)), "saved, not practised");
        day.practiced(true, now);
        ok(day.progress.practised(Progress.day(now)), "practised");

        // reviewed until it is known in Practice: known here
        Course d = new Course(null);
        Notebook nb = new Notebook(null);
        List<Course.Entry> unit = a1.subList(0, 8);
        Course.WordState first = d.candidate(Lang.DE, unit.get(0).word, unit.get(0).display, unit.get(0).back, false, false);
        first.introduced = T0;
        d.met(first, T0);
        first.stage = 1;
        nb.save(Lang.DE, first.word, first.back, "F", T0);
        d.settle(Lang.DE, unit, w -> nb.get(Lang.DE, w));
        eq(1, first.stage, "not reviewed yet");
        long at = T0;
        for (int i = 0; i < 6; i++) {
            Notebook.Card k = nb.get(Lang.DE, first.word);
            at = Math.max(at + DAY, k.due);
            nb.answer(k, Notebook.GOOD, at);
        }
        d.settle(Lang.DE, unit, w -> nb.get(Lang.DE, w));
        eq(3, first.stage, "a week or more to its next review: known");
    }

    /** Another word with the meaning asked is not wrong, and never one of the wrong choices. */
    static void sameMeaning() {
        ok(Course.shares("car\nماشین، خودرو", "vehicle\nخودرو"), "one meaning in common");
        ok(Course.shares("March\nمارس (ماه)", "Mars\nمارس"), "the bracket is only a note");
        ok(!Course.shares("car\nماشین", "house\nخانه"), "none");
        ok(!Course.shares("x\n", "y\n"), "nor with nothing");
        List<Course.Entry> pool = Arrays.asList(new Course.Entry("Wagen", "der Wagen", "car\nخودرو", true, false),
                new Course.Entry("Haus", "das Haus", "house\nخانه", true, false), new Course.Entry("Buch", "das Buch", "book\nکتاب", true, false),
                new Course.Entry("Baum", "der Baum", "tree\nدرخت", true, false), new Course.Entry("Bett", "das Bett", "bed\nتخت", true, false));
        Course.WordState auto = word("Auto", "das Auto", true, false);
        auto.back = "car\nماشین، خودرو";
        ok(Course.alsoRight(auto, "der Wagen", pool, null, nouns) && Course.alsoRight(auto, " wagen ", pool, null, nouns), "Wagen is a car too");
        ok(!Course.alsoRight(auto, "das Haus", pool, null, nouns), "Haus is not");
        ok(!Course.alsoRight(auto, "der Auto", pool, null, nouns), "the word itself with a wrong article is a mistake");
        ok(!Course.alsoRight(auto, "", pool, null, nouns), "nothing typed");
        Course.WordState big = word("beginnen", "beginnen", false, true);
        Dict de = DICT.get(Lang.DE);
        big.back = de.summary("beginnen");
        ok(Course.alsoRight(big, "anfangen", null, de, nouns), "looked up in the dictionary: anfangen for beginnen");
        // a form of the word asked is no other word with its meaning, but not the right answer either
        ok(!Course.alsoRight(auto, "die Autos", Arrays.asList(new Course.Entry("Autos", "die Autos", "cars\nماشین", false, false)), de, nouns), "its plural");
        Course.WordState gehen = word("gehen", "gehen", false, true);
        gehen.back = "go\nرفتن";
        ok(!Course.alsoRight(gehen, "ging", Arrays.asList(new Course.Entry("ging", "ging", "went\nرفتن", false, false)), null, nouns), "a form of the verb");
        // a noun of two genders, one without a singular: right with each article it has
        Course.WordState teil = word("Teil", "Teil", false, false), tisch = word("Tisch", "der Tisch", true, false);
        eq(Arrays.asList("Teil", "der Teil", "das Teil"), Course.accepted(teil, nouns), "der or das Teil");
        ok(Course.accepted(word("Leute", nouns.exact("Leute").genders.size() == 1 ? "die Leute" : "Leute", nouns.exact("Leute").genders.size() == 1, false), nouns)
                .contains("die Leute"), "die Leute");
        eq(Arrays.asList("der Tisch"), Course.accepted(tisch, nouns), "one gender: with its article only");
        // saved with its article (two genders, or a plural), or with "to": right without it too
        Course.WordState ownTeil = word("der Teil", "der Teil", false, false), see = word("der See", "der See", false, false),
                kids = word("die Kinder", "die Kinder", false, false), go = word("to go", "to go", false, false);
        ownTeil.back = de.summary("Teil");
        see.back = "lake\nدریاچه";
        go.lang = Lang.EN;
        go.back = "gehen\nرفتن";
        eq(Arrays.asList("der Teil", "Teil"), Course.accepted(ownTeil, nouns), "der Teil or Teil");
        ok(Course.alsoRight(ownTeil, "das Teil", null, de, nouns), "das Teil is right too");
        ok(!Course.alsoRight(see, "die See", null, de, nouns), "die See, the sea, is another word than der See");
        eq(Arrays.asList("die Kinder", "Kinder"), Course.accepted(kids, nouns), "a plural saved: as it was saved");
        eq("die Kinder", Course.courseWord(Lang.DE, "die Kinder", nouns), "Kinder is not written Kind");
        eq("Tisch", Course.courseWord(Lang.DE, "der Tisch", nouns), "der Tisch is the course's Tisch");
        eq("der See", Course.courseWord(Lang.DE, "der See", nouns), "der See stays");
        eq("Leute", Course.courseWord(Lang.DE, "die Leute", nouns), "die Leute is the course's Leute");
        eq("der Erste", Course.courseWord(Lang.DE, "der Erste", nouns), "der Erste is not die Erste");
        eq("Beamte", Course.courseWord(Lang.DE, "der Beamte", nouns), "der Beamte");
        Course news = new Course(null);
        news.met(news.candidate(Lang.DE, "Nachrichten", "Nachrichten", "news\nاخبار", false, false), T0);
        ok(news.saved(Lang.DE, "die Nachrichten", nouns) != null, "the saved die Nachrichten is the course's Nachrichten");
        eq("Nachrichten", Course.courseWord(Lang.DE, "die Nachrichten", nouns, de), "die Nachrichten not met yet: the word the course teaches");
        eq("die Kinder", Course.courseWord(Lang.DE, "die Kinder", nouns, de), "die Kinder has no entry of its own");
        eq("die See", Course.courseWord(Lang.DE, "die See", nouns, de), "die See stays");
        Notebook book = new Notebook(null);
        for (String w : new String[]{"die Leute", "die Nachrichten", "der Beamte"}) {
            book.save(Lang.DE, w, "x", "", 1);
            ok(book.isSaved(Lang.DE, Course.courseWord(Lang.DE, w, nouns, de)), w + ": its card is found for the course's word");
        }
        eq(Arrays.asList("to go", "go"), Course.accepted(go, nouns), "to go or go");
        // a plan without the level's words has nothing to do and is not done
        Course none = new Course(null);
        LearnDay.Today t = new LearnDay.Today();
        t.card = w -> null;
        ok(!new LearnDay(none, Lang.DE, new ArrayList<>(), new ArrayList<>(), new GrammarProgress(null), t, T0).done(), "no words: not done");
        // heard only: no choice with the meaning of a word that sounds the same
        Course.WordState son = word("son", "son", false, false);
        son.lang = Lang.EN;
        son.back = "Sohn\nپسر";
        List<Course.Entry> sounds = new ArrayList<>(pool);
        sounds.add(new Course.Entry("sun", "sun", "Sonne\nخورشید", false, false));
        for (int i = 0; i < 20; i++) ok(!Course.meanings(son, sounds, new Random(i), true).contains("خورشید"), "sun is heard as son");
        ok(Homophones.alike(Lang.EN, "two", "Too") && !Homophones.alike(Lang.EN, "two", "son"), "words that sound the same");
        for (int i = 0; i < 20; i++) {
            Random rnd = new Random(i);
            ok(!Course.wordChoices(auto, pool, rnd).contains("der Wagen"), "never a wrong choice of a word");
            ok(!Course.meanings(auto, pool, rnd).contains("خودرو"), "nor of a meaning");
            ok(!Course.gapChoices(auto, "Auto", pool, rnd).contains("Wagen"), "nor in a gap");
        }
    }

    /** The words met first, in the order met; a word no longer taught keeps its place. */
    static void arranged() {
        List<Course.Entry> level = new ArrayList<>();
        for (int i = 0; i < 24; i++) level.add(new Course.Entry("w" + i, "w" + i, "m" + i, false, false));
        Course c = new Course(null);
        for (int i : new int[]{5, 0, 1, 9}) {
            Course.WordState s = c.candidate(Lang.EN, "w" + i, "w" + i, "m", false, false);
            s.introduced = T0;
            c.met(s, T0);
        }
        Course.WordState old = c.candidate(Lang.EN, "dropped", "dropped", "m", false, false);
        old.introduced = T0;
        c.met(old, T0);
        List<Course.Entry> words = c.arranged(Lang.EN, level, "dropped"::equals);
        eq(25, words.size(), "all of them");
        List<String> head = new ArrayList<>();
        for (Course.Entry e : words.subList(0, 8)) head.add(e.word);
        eq(Arrays.asList("w5", "w0", "w1", "w9", "dropped", "w2", "w3", "w4"), head, "met first, then in course order");
        eq(24, c.arranged(Lang.EN, level, x -> false).size(), "a word of another level is not one of this");
        eq(Arrays.asList("w2", "w3"), names(c.unmet(Lang.EN, words, 2)), "the next new words");
    }

    private static List<String> names(List<Course.Entry> es) {
        List<String> out = new ArrayList<>();
        for (Course.Entry e : es) out.add(e.word);
        return out;
    }

    private static Course.WordState word(String w, String display, boolean noun, boolean verb) {
        Course.WordState s = new Course.WordState();
        s.lang = Lang.DE;
        s.word = w;
        s.display = display;
        s.back = "x\nمعنی";
        s.noun = noun;
        s.verb = verb;
        return s;
    }

    // ------------------------------------------------------------------ months of the path

    static List<Learner> learners() {
        List<Learner> out = new ArrayList<>();
        out.add(new Learner("German A1, all right", Lang.DE, "A1", 1.0));
        out.add(new Learner("German A1, 90 %", Lang.DE, "A1", 0.9));
        out.add(new Learner("German A1, 75 %", Lang.DE, "A1", 0.75));
        out.add(new Learner("English A1, 90 %", Lang.EN, "A1", 0.9));
        out.add(new Learner("German B1, 90 %", Lang.DE, "B1", 0.9));
        Learner silent = new Learner("German A1, never speaks", Lang.DE, "A1", 0.95);
        silent.silent = true;
        out.add(silent);
        Learner practice = new Learner("German A1, reviews in Practice first", Lang.DE, "A1", 0.95);
        practice.practiceFirst = true;
        out.add(practice);
        Learner removes = new Learner("German A1, removes words", Lang.DE, "A1", 0.95);
        removes.removes = true;
        out.add(removes);
        Learner ten = new Learner("German A1, ten a day", Lang.DE, "A1", 0.9);
        ten.daily = 10;
        out.add(ten);
        for (int n : new int[]{40, 600}) {
            Learner own = new Learner("German A1, " + n + " own words saved at once", Lang.DE, "A1", 0.9);
            own.saves = n;
            out.add(own);
        }
        Learner drills = new Learner("German A1, 600 own words and two article drills a day", Lang.DE, "A1", 0.9);
        drills.saves = 600;
        drills.drills = 2;
        out.add(drills);
        return out;
    }

    /** One learner: every day everything of the plan, answering right with a fixed chance. */
    static final class Learner {
        final String name;
        final Lang lang;
        final String level;
        final double right;
        boolean silent, practiceFirst, removes;
        int daily = 5;
        /** So many own words saved on the tenth day, and a few sentences: all due at once, none reviewed. */
        int saves;
        /** So many article drills of Practice a day, on all saved words. */
        int drills;

        Random rnd = new Random(11);
        private final Course course = new Course(null);
        private final Notebook nb = new Notebook(null);
        private final GrammarProgress gp = new GrammarProgress(null);
        private final long[] clock = {T0};
        private long reviewDay = -1, weakDay = -1;
        private int answers, lessonsWithoutAnswer, upOffers, ownAsked, ownToday;
        private final Set<String> asked = new HashSet<>();

        Learner(String name, Lang lang, String level, double right) {
            this.name = name;
            this.lang = lang;
            this.level = level;
            this.right = right;
        }

        private LearnDay.Due cards(long now) {
            return new LearnDay.Due(nb, lang, now, course.ownAskedOn(lang, now), course, nouns);
        }

        private List<Course.WordState> due(long now) {
            List<Course.WordState> out = new ArrayList<>();
            for (Notebook.Card c : cards(now).cards()) {
                out.add(own(c));
            }
            return out;
        }

        /** As LearnActivity.own. */
        private Course.WordState own(Notebook.Card c) {
            Course.WordState s = course.saved(lang, c.word, nouns);
            String word = Course.courseWord(lang, c.word, nouns);
            Nouns.Info n = Course.oneGender(lang, word, nouns);
            return s != null ? s : course.candidate(lang, word, n != null ? n.articles() + " " + word : word, c.back, n != null, false);
        }

        /** Drills of Practice on the saved words: they ask for the article, which does not show that a word is known. */
        private long articles(long now, LearnDay day) {
            for (int i = 0; i < drills; i++) {
                List<Course.WordState> saved = new ArrayList<>();
                for (Notebook.Card c : nb.saved(null)) if (!ReviewModes.sentence(c.word)) saved.add(own(c));
                List<Course.Exercise> ex = course.drill(lang, Course.ARTICLE, saved, day.near(), rnd, 10);
                if (!ex.isEmpty()) now = lesson(ex, now, day, true);
            }
            return now;
        }

        private LearnDay plan(List<Course.Entry> all, List<Grammar.Lesson> lessons, long now) {
            LearnDay.Today t = new LearnDay.Today();
            LearnDay.Due cards = cards(now);
            t.due = cards.reviews.size();
            t.own = cards.own.size();
            t.grammarQuestions = gp.dailyPlan(grammar.of(lang), now).size();
            t.wordsReviewed = reviewDay == Progress.day(now);
            t.weakDone = weakDay == Progress.day(now);
            t.card = w -> nb.get(lang, w);
            return new LearnDay(course, lang, all, lessons, gp, t, now);
        }

        private long lesson(List<Course.Exercise> ex, long now, LearnDay day, boolean review) {
            List<Course.Exercise> run = new ArrayList<>(ex);
            Set<String> moved = new HashSet<>();
            int n = 0, ok = 0;
            for (int i = 0; i < run.size(); i++) {
                Course.Exercise e = run.get(i);
                now += 15_000;
                if (e.kind == Course.INTRO) {
                    course.met(e.word, now);
                    if (!nb.isSaved(lang, e.word.word)) nb.save(lang, e.word.word, e.word.back, "F", now);
                    continue;
                }
                ok(!silent || !Course.spoken(e.kind), name + ": not asked to speak");
                asked.add(e.word.key());
                boolean good = e.again || rnd.nextDouble() < right;
                n++;
                answers++;
                if (good) ok++;
                if (e.word.introduced == 0 && !e.word.visitor && course.state(lang, e.word.word) == null) course.adopt(e.word);
                course.answer(e, good ? WordQuiz.RIGHT : WordQuiz.WRONG, Course.recalls(e.kind) && moved.add(e.word.key()), now);
                Notebook.Card card = nb.get(lang, e.word.word);
                if (Course.recalls(e.kind) && card != null && card.due <= now && !e.again) {
                    if (e.word.introduced == 0 && !e.word.visitor && card.reps == 0) {
                        ownAsked++;
                        ownToday++;
                        course.ownAsked(lang, now);
                    }
                    nb.answer(card, good ? Notebook.GOOD : Notebook.AGAIN, now);
                } else nb.practiced(good, now);
                if (!good && !e.again) run.add(e.repeat());
            }
            if (n == 0) lessonsWithoutAnswer++;
            else if (review) course.counted(lang, now);
            else if (course.finished(lang, Math.round(100f * ok / n), day.met, now)) upOffers++;
            return now;
        }

        void run() {
            final int days = 180;
            gp.clock = () -> clock[0];
            course.track(lang).level = level;
            course.chooseDaily(lang, daily);
            course.listening = true;
            course.speaking = !silent;
            List<Course.Entry> all = entries(lang, level);
            List<Grammar.Lesson> lessons = LearnPath.lessons(grammar.of(lang), level);
            int empty = 0, openAtNight = 0, back = 0, last = 0, noNew = 0, gap = 0, longestGap = 0, grammarDone = 0, most = 0, dueMost = 0;
            boolean allMet = false;
            for (int d = 0; d < days; d++) {
                long now = T0 + d * DAY;
                clock[0] = now;
                if (practiceFirst) for (Notebook.Card c : nb.due(null, lang, null, now, 1000)) nb.answer(c, rnd.nextDouble() < right ? Notebook.GOOD : Notebook.AGAIN, now);
                if (removes && d % 5 == 3) {
                    List<Notebook.Card> saved = nb.saved(null);
                    if (!saved.isEmpty()) nb.remove(lang, saved.get(rnd.nextInt(saved.size())).word, now);
                }
                if (saves > 0 && d == 10) {
                    List<Course.Entry> b2 = entries(lang, "B2");
                    for (int i = 0; i < saves; i++) nb.save(lang, i % 2 == 0 ? b2.get(i).display : b2.get(i).word, b2.get(i).back, "Own", now - 1000 + i);
                    for (int i = 0; i < 120; i++) nb.save(lang, "Das ist mein Satz mit der Nummer " + i + ".", "x", "Own", now - 50_000);
                }
                ownToday = 0;
                int before = answers, met = -1, guard = 0;
                LearnDay day = null;
                while (guard++ < 12) {
                    day = plan(all, lessons, now);
                    if (met < 0) {
                        met = day.met;
                        if (day.steps.isEmpty()) empty++;
                    }
                    if (day.cur < last) back++;
                    last = Math.max(last, day.cur);
                    dueMost = Math.max(dueMost, due(now).size());
                    if (day.done()) break;
                    int k = day.steps.get(day.open).kind;
                    if (k == LearnPath.LESSON) {
                        gp.finish(day.nextGrammar.id, 9, 10, now);
                        grammarDone++;
                        now += 300_000;
                    } else if (k == LearnPath.REVIEW && (day.reviewWords == 0)) {
                        for (String id : new LinkedHashSet<>(gp.dailyPlan(grammar.of(lang), now))) gp.reviewed(id, 1, 1, now);
                        gp.dailyFinished(now);
                    } else {
                        List<Course.WordState> due = due(now);
                        List<Course.Entry> pool = day.near();
                        List<Course.Exercise> ex = k == LearnPath.WORDS ? course.lesson(lang, day.fresh, due, pool, now, rnd)
                                : k == LearnPath.REVIEW ? course.review(due, pool, rnd, day.reviewWords)
                                : course.drill(lang, -1, due, pool, rnd, LearnDay.WEAK);
                        ok(!ex.isEmpty(), name + ", day " + (d + 1) + ": a step has something to do: " + k);
                        now = lesson(ex, now, day, k == LearnPath.REVIEW);
                        if (k == LearnPath.REVIEW) reviewDay = Progress.day(now);
                        if (k == LearnPath.WEAK) weakDay = Progress.day(now);
                    }
                }
                if (!day.done()) openAtNight++;
                if (drills > 0) articles(now + 3_600_000, day);
                ok(ownToday <= Course.OWN, name + ": own words a day: " + ownToday);
                allMet = day.allMet;
                if (day.met == met && !allMet) {
                    noNew++;
                    longestGap = Math.max(longestGap, ++gap);
                } else gap = 0;
                most = Math.max(most, answers - before);
            }
            LearnDay end = plan(all, lessons, T0 + days * DAY);
            int written = 0;
            for (Course.WordState s : course.words.values()) if (s.stage >= Course.LEARNED_STAGE) written++;
            System.out.println("  " + name + ": met " + end.met + " of " + end.words.size() + ", written " + written + ", grammar " + grammarDone + " of "
                    + lessons.size() + ", days without new words " + noNew + " (longest " + longestGap + "), answers a day " + answers / days + ", most " + most
                    + ", most words due " + dueMost + ", move up offered " + upOffers);
            eq(0, empty, name + ": days with an empty plan");
            eq(0, openAtNight, name + ": days whose plan could not be finished");
            eq(0, back, name + ": the unit never goes back");
            eq(0, lessonsWithoutAnswer, name + ": lessons without one answer");
            ok(end.met >= Math.min(end.words.size(), 350), name + ": words met in half a year: " + end.met);
            if (saves > 0) ok(ownAsked >= Math.min(saves, 300), name + ": the own words come too: " + ownAsked);
            ok(written >= end.met / 2, name + ": most of them written right: " + written);
            // the lessons are spread over the words of the level: as far as the words have come, and a dozen is enough
            ok(grammarDone >= Math.min(12, lessons.size() * end.met / end.words.size()), name + ": grammar lessons done: " + grammarDone);
            ok(longestGap <= 3, name + ": new words come nearly every day: " + longestGap);
            ok(most <= 90, name + ": no day is too long: " + most);
            ok(upOffers <= days / 7 + 1, name + ": Move up at most once a week: " + upOffers);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static synchronized void ok(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    private static synchronized void eq(Object expected, Object got, String what) {
        checks++;
        if (expected == null ? got != null : !expected.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + expected + "> got <" + got + ">");
        }
    }
}
