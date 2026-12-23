package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a restore does on a phone in use: it only adds. No fewer words, no finished story open again, no lower level, no
 * lost number of new words a day, no setting changed that was chosen on this phone.
 */
public final class RestoreTest {
    private static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (!java.util.Objects.equals(exp, got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected " + exp + " but was " + got);
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    public static void main(String[] args) throws Exception {
        readKinds();
        settings();
        sets();
        levels();
        oldPlanLevel();
        extras();
        stories();
        coursePlan();
        courseOld();
        levelStays();
        lektion();
        littleMemory();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The kinds as the app has them, read from the source of {@code Store.kind} (that class needs Android). */
    private static final Map<String, Character> KINDS = new TreeMap<>();

    static void readKinds() throws java.io.IOException {
        String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/java/io/github/samaliyan/trilingo/Store.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        Map<String, String> names = new TreeMap<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(K_[A-Z_]+) = \"([^\"]+)\"").matcher(src);
        while (m.find()) names.put(m.group(1), m.group(2));
        names.put("RestoreRules.PLURAL_MISSED", RestoreRules.PLURAL_MISSED);
        String body = src.substring(src.indexOf("static char kind(String key)"));
        body = body.substring(0, body.indexOf("default:"));
        List<String> waiting = new java.util.ArrayList<>();
        m = java.util.regex.Pattern.compile("case (?:\"([^\"]+)\"|([\\w.]+)):|return '(\\w)';").matcher(body);
        while (m.find()) {
            if (m.group(3) != null) {
                for (String k : waiting) KINDS.put(k, m.group(3).charAt(0));
                waiting.clear();
            } else {
                String k = m.group(1) != null ? m.group(1) : names.get(m.group(2));
                ok(k != null, "a name of Store: " + m.group(2));
                if (k != null) waiting.add(k);
            }
        }
        // what a backup must bring back: a key that is not in Store.kind would be skipped without a word
        for (String k : new String[]{"storyProgress", "dialogueBest", "examResults", "soundStats", "storiesRead", "classCan", "classNotes", "classLektion",
                "pluralMissed", "autoBackupMode", "weekGoal", "reminder", "learning", "grammarLang", "saveHistory", "onboarded", "readLessons"})
            ok(KINDS.containsKey(k), "restored: " + k);
    }

    static int kind(String key) {
        Character k = KINDS.get(key);
        return k != null ? k : key.startsWith("myLevel") || key.startsWith("placement.") ? 's' : 0;
    }

    static Map<String, String> map(String... kv) {
        Map<String, String> m = new TreeMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    static Map<String, String> changes(Map<String, String> mine, Map<String, String> theirs) {
        return RestoreRules.changes(mine, theirs, null, RestoreTest::kind);
    }

    static void settings() {
        Map<String, String> theirs = map("theme", "i:1", "weekGoal", "i:50", "reminder", "i:1200", "haptics", "b:false");
        eq(map("weekGoal", "i:50", "reminder", "i:1200", "haptics", "b:false"), changes(map("theme", "i:2"), theirs),
                "the theme chosen here stays, the rest is taken");
        eq(theirs, changes(map(), theirs), "a new phone takes all");
        eq(map(), changes(map("reminder", "i:-1"), map("reminder", "i:1200")), "a reminder turned off here stays off");

        eq(map("examResults", "s:1/H=12/15;2/X=20/35"), changes(map("examResults", "s:1/H=12/15"), map("examResults", "s:1/H=9/15;2/X=20/35")),
                "the exam practice: the better result of each part");

        // the privacy switch: a backup never turns the saving of looked-up words on
        eq(map(), changes(map("saveHistory", "b:false"), map("saveHistory", "b:true")), "saving stays off");
        eq(map(), changes(map("saveHistory", "b:true"), map("saveHistory", "b:false")), "chosen on here: stays");
        eq(map("saveHistory", "b:false"), changes(map(), map("saveHistory", "b:false")), "never touched here: off is taken");
        eq(map("onboarded", "b:true"), changes(map("onboarded", "b:false"), map("onboarded", "b:true")), "the introduction was seen");
        eq(map(), changes(map("onboarded", "b:true"), map("onboarded", "b:false")), "and is not shown again");

        // the language to learn: written by the app when first asked for, both are written by a choice
        Map<String, String> english = map("learning", "s:en", "grammarLang", "s:en", "dictationLang", "s:en");
        eq(english, changes(map("learning", "s:de"), english), "German was only the start: the backup's English");
        eq(map(), changes(map("learning", "s:de", "grammarLang", "s:de", "dictationLang", "s:de"), english), "German chosen here stays");

        // automatic backup: how often, for the question "choose a folder on this phone"
        eq(map("autoBackupMode", "i:2"), changes(map(), map("autoBackupMode", "i:2")), "it was on");
        eq(map(), changes(map("autoBackupMode", "i:0"), map("autoBackupMode", "i:2")), "turned off here: not asked");

        // damaged and foreign values
        eq(map(), changes(map(), map("theme", "i:9", "haptics", "s:x", "nothing", "b:true", "weekGoal", "i:x", "learning", "s", "storiesRead", "S:[",
                "reviewScope", null)), "damaged values are skipped");
    }

    static void sets() {
        eq(map("storiesRead", "S:[\"a\",\"b\",\"c\"]"), changes(map("storiesRead", "S:[\"b\",\"c\"]"), map("storiesRead", "S:[\"a\",\"b\"]")), "joined");
        eq(map("classCan", "S:[\"1:I can\"]"), changes(map(), map("classCan", "S:[\"1:I can\",3]")), "only texts");
        eq("S:[\"a\\\"b\"]", RestoreRules.set(RestoreRules.set("S:[\"a\\\"b\"]")), "there and back");
    }

    /** Both languages' levels after a restore; {@code mine} and {@code theirs} as "de=B1 en=A1!" (! the app's own start level). */
    static String levels(String mine, String theirs) {
        Map<String, String> m = levelMap(mine), t = levelMap(theirs);
        m.putAll(changes(m, t));
        StringBuilder b = new StringBuilder();
        for (String l : new String[]{"de", "en"}) {
            if (b.length() > 0) b.append(' ');
            String v = m.get("myLevel" + l);
            b.append(l).append('=').append(v == null ? "-" : v.substring(2)).append("b:true".equals(m.get("startLevel" + l)) ? "!" : "");
        }
        return b.toString();
    }

    static Map<String, String> levelMap(String s) {
        Map<String, String> m = new TreeMap<>();
        for (String x : s.split(" ")) {
            if (x.isEmpty()) continue;
            String l = x.substring(0, 2), v = x.substring(3);
            m.put("myLevel" + l, "s:" + v.replace("!", ""));
            if (v.endsWith("!")) m.put("startLevel" + l, "b:true");
            m.put("levelJoined" + l, "b:true");
        }
        return m;
    }

    static void levels() {
        eq("de=B1 en=B2", levels("de=A1! en=B2", "de=B1 en=A2!"), "a backup of a phone where only German was learned leaves English alone");
        eq("de=B1 en=A2!", levels("de=A1! en=A1!", "de=B1 en=A2!"), "a new phone takes the backup's level");
        eq("de=B2 en=A1!", levels("de=B2 en=A1!", "de=A2 en=A1!"), "an older backup of the same phone does not take the level back");
        eq("de=B2 en=C1", levels("de=A2 en=B1", "de=B2 en=C1"), "both chosen: the higher one");
        eq("de=A1 en=A1!", levels("de=A2! en=A1!", "de=A1 en=A1!"), "a level chosen beats one the app started with");
        eq("de=A2! en=A2!", levels("de=A1! en=A1!", ""), "a backup from before 2.03 without a level: the one everybody had");
        eq("de=B1 en=B1", levels("de=B1 en=B1", ""), "but not when one was chosen here");
        eq("de=B1 en=A1!", levels("de=B1 en=A1!", "de=Z9 en=A1!"), "a damaged level is none");
    }

    /** Before the two levels were one, Learn's plan had a level of its own, and that was the one the learner saw. */
    static void oldPlanLevel() {
        String plan = "{\"learning\":\"de\",\"tracks\":{\"de\":{\"level\":\"B1\",\"new\":7,\"day\":20000},\"en\":{\"level\":\"B2\",\"new\":5,\"day\":-1}}}";
        Map<String, String> old = map("myLevelde", "s:A2", "myLevelen", "s:A2");
        eq(map("myLevelde", "s:B1", "startLevelde", "b:false", "myLevelen", "s:A2", "startLevelen", "b:false"),
                RestoreRules.changes(levelMap("de=A1! en=A1!"), old, plan, RestoreTest::kind), "the level of a plan begun counts");
        old.put("levelJoinedde", "b:true");
        eq("s:A2", RestoreRules.changes(levelMap("de=A1!"), old, plan, RestoreTest::kind).get("myLevelde"), "joined already: the learner's level");
        eq("s:A2", RestoreRules.changes(levelMap("de=A1!"), old, "{\"tracks\":", RestoreTest::kind).get("myLevelde"), "a damaged plan");
    }

    static void extras() {
        eq(map("pluralMissed", "s:Haus\nTisch\nBaum"), changes(map("pluralMissed", "s:Haus\nTisch"), map("pluralMissed", "s:Baum\nHaus")), "missed plurals joined, this phone's first");
        StringBuilder many = new StringBuilder("s:");
        for (int i = 0; i < PluralDrill.MISSED_MAX; i++) many.append(i > 0 ? "\n" : "").append("Wort").append(i);
        String all = changes(map("pluralMissed", many.toString()), map("pluralMissed", "s:Baum")).get("pluralMissed");
        eq(many.toString(), all, "not more than the drill keeps, this phone's stay");
        eq(map("placement.de", "s:{}"), changes(map(), map("placement.de", "s:{}")), "an unfinished test comes along");
        eq(map(), changes(map("placement.de", "s:{\"open\":1}"), map("placement.de", "s:{}")), "not over one begun here");
        eq(map(), changes(map("placement.asked.de", "s:[]"), map("placement.de", "s:{}")), "nor when one was finished here");
    }

    static void stories() {
        // finished on one phone, only opened again on the other a day later: finished, with its result
        StoryProgress a = new StoryProgress(), b = new StoryProgress();
        a.finished("s", 4, 5, 100);
        b.reached("s", 2, 200);
        for (StoryProgress m : Arrays.asList(copy(b).merge(copy(a)), copy(a).merge(copy(b)))) {
            StoryProgress.Entry e = m.get("s");
            ok(e.done, "still finished");
            eq("4 of 5", e.right + " of " + e.questions, "with its result");
            eq(2, e.sentence, "the place is the newer one");
            eq(200L, e.time, "and its time");
        }
        // two results: the better one, whichever is newer
        StoryProgress c = new StoryProgress(), d = new StoryProgress();
        c.finished("s", 5, 5, 100);
        d.finished("s", 1, 5, 200);
        eq(5, copy(d).merge(copy(c)).get("s").right, "the better result of an older one");
        eq(5, copy(c).merge(copy(d)).get("s").right, "either way round");
        // answers given in the newer sitting stay
        StoryProgress e = new StoryProgress(), f = new StoryProgress();
        e.answered("s", 12, new int[]{0, 2, -1}, 300);
        f.finished("s", 2, 3, 100);
        StoryProgress.Entry x = copy(f).merge(copy(e)).get("s");
        ok(x.done && x.right == 2 && x.answers(3) != null, "the answers of the new sitting, the result of the old one");
    }

    private static StoryProgress copy(StoryProgress p) {
        return StoryProgress.read(p.write());
    }

    static String plan(String level, int most, String more, String words) {
        return "{\"learning\":\"de\",\"tracks\":{\"de\":{\"level\":\"" + level + "\",\"new\":" + most + ",\"most\":" + most + ",\"day\":20000" + more
                + "}},\"words\":[" + words + "]}";
    }

    static void coursePlan() {
        String word = "{\"l\":\"de\",\"w\":\"Haus\",\"s\":1}", other = "{\"l\":\"de\",\"w\":\"Tisch\",\"s\":4,\"r\":5}";
        // one word tried on the new phone before the restore: the chosen number of the old phone is taken
        Course here = course(plan("A1", 5, "", word));
        here.merge(plan("B1", 15, ",\"recent\":[80,90]", other));
        Course.Track t = here.track(Lang.DE);
        eq("15 15 B1", t.most + " " + t.dailyNew + " " + t.level, "15 new words a day, as before");
        eq(Arrays.asList(80, 90), t.recent, "with the lessons of that level");
        eq(2, here.words.size(), "both words");
        // a number chosen here stays, also the app's own number
        Course chosen = course(plan("A1", 5, "", word));
        chosen.chooseDaily(Lang.DE, 5);
        chosen.merge(plan("A1", 15, "", other));
        eq(5, chosen.track(Lang.DE).most, "5 chosen here stays 5");
        Course again = course(chosen.toJson());
        ok(again.track(Lang.DE).chosen, "a choice is kept in the file");
        Course ten = course(plan("A1", 10, "", word));
        ten.merge(plan("A1", 15, "", other));
        eq(10, ten.track(Lang.DE).most, "10 chosen before the choice was kept: stays");
        // the backup never chose: nothing changes
        Course seven = course(plan("A1", 7, "", word));
        seven.merge(plan("A1", 5, "", other));
        eq(7, seven.track(Lang.DE).most, "the app's own number does not replace a chosen one");
        // level and number set here in the introduction, no word met yet: neither is lost
        Course fresh = new Course(null);
        fresh.setLevel(Lang.DE, "B2");
        fresh.chooseDaily(Lang.DE, 3);
        fresh.merge(plan("B1", 15, "", other));
        eq("3 B2", fresh.track(Lang.DE).most + " " + fresh.track(Lang.DE).level, "chosen on the new phone: stays");
        // a lower level in the backup
        Course high = course(plan("B2", 5, ",\"recent\":[70]", word));
        high.merge(plan("A2", 5, ",\"recent\":[10]", other));
        eq("B2", high.track(Lang.DE).level, "never a lower level");
        eq(Arrays.asList(70), high.track(Lang.DE).recent, "and its lessons");
        // the other language, not learned here at all
        Course english = course("{\"learning\":\"de\",\"tracks\":{},\"words\":[" + word + "]}");
        english.track(Lang.EN);
        english.merge("{\"learning\":\"en\",\"tracks\":{\"en\":{\"level\":\"B1\",\"new\":10,\"day\":20000}},\"words\":[{\"l\":\"en\",\"w\":\"tree\",\"s\":2}]}");
        eq("B1 10", english.track(Lang.EN).level + " " + english.track(Lang.EN).most, "its plan is taken as it was");
        eq(Lang.DE, english.learning, "the language learned here stays");
    }

    /** What a new version writes is read by the rules of an older one: the added field is skipped, the rest is as before. */
    static void courseOld() {
        Course c = course(plan("A1", 5, "", ""));
        ok(!c.toJson().contains("chosen"), "nothing new in the file until a number is chosen");
        Map<String, String> s = map("pluralMissed", "s:Haus", "autoBackupMode", "i:2");
        String text = Backup.create(s, "{}", "[]", c.toJson(), 1L, "2.08");
        List<Object> none = Json.arr(Json.parse("[]"));
        eq(none.size(), Backup.read(text).history.size(), "read");
        eq(1, Backup.FORMAT, "the same format");
        eq("s:Haus", Backup.read(text).settings.get("pluralMissed"), "an extra setting is in the settings");
    }

    private static Course course(String json) {
        Course c = new Course(null);
        c.merge(json);
        return c;
    }

    /** A higher level in the backup than the one chosen here: Learn's counts of today are not lost by going up and back. */
    static void levelStays() {
        String word = "{\"l\":\"de\",\"w\":\"Haus\",\"s\":1}";
        Course mine = course(plan("A2", 5, "", word)), theirs = course(plan("B1", 5, "", word));
        Course.Track t = mine.track(Lang.DE);
        t.newToday = 3;
        t.limit = 5;
        mine.merge(theirs.toJson(), java.util.EnumSet.of(Lang.DE));
        eq("A2", mine.track(Lang.DE).level, "chosen here: stays");
        eq(3, mine.track(Lang.DE).newToday, "and the words of today stay counted");
        mine.merge(theirs.toJson(), java.util.EnumSet.noneOf(Lang.class));
        eq("B1", mine.track(Lang.DE).level, "not chosen: the higher one");
    }

    static void lektion() {
        eq(map("classLektion", "i:12"), changes(map("classLektion", "i:1"), map("classLektion", "i:12")), "My class goes on where the class is");
        eq(map(), changes(map("classLektion", "i:9"), map("classLektion", "i:4")), "never back");
    }

    /** Too little memory for a backup with many books: read without them, everything else comes back. */
    static void littleMemory() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("lib-memory").toFile();
        Library a = new Library(new java.io.File(dir, "a"));
        StringBuilder book = new StringBuilder("Er sagte: \"body\" \\ {[,:]} Ende\n");
        while (book.length() < 30_000) book.append("Das ist ein Satz mit \"Anführung\" und \\ und \u00fcber.\n");
        a.update(a.add("Buch \"eins\"", "https://x.org/a?b={c}", Lang.DE, book.toString(), 1000), 7, 20, 40, 2000);
        a.add("Kurz", "", Lang.EN, "A short text, five words.", 3000);
        a.setKnown(Lang.DE, "Haus", true);
        String settings = "{\"body\":\"reader\"}", writing = "{\"body\":\"my own draft\",\"reader\":{\"body\":\"stays\"}}";
        String whole = Backup.create(map("theme", "i:1", "body", "s:x\"y\\"), "{\"cards\":[{\"w\":\"Haus\",\"s\":1,\"body\":\"stays\"}]}", "[]", settings, null,
                a.toJson(Reading.MAX_CHARS, 4_000_000), writing, 5000, "2.08");
        // in pieces, as a slow stream gives them
        String less = Backup.withoutTexts(new java.io.StringReader(whole) {
            @Override public int read(char[] b, int off, int n) throws java.io.IOException {
                return super.read(b, off, Math.min(n, 7));
            }
        });
        ok(less.length() < 1500, "the books are out: " + less.length());
        Backup.Contents all = Backup.read(whole), few = Backup.read(less);
        eq(all.notebookJson, few.notebookJson, "the words");
        eq(all.settings, few.settings, "the settings");
        eq(all.courseJson, few.courseJson, "the plan");
        eq(all.writingJson, few.writingJson, "the drafts");
        eq(1, few.savedWords, "counted");
        Library b = new Library(new java.io.File(dir, "b"));
        List<String> left = new java.util.ArrayList<>();
        eq(1, b.merge(few.readerJson, left), "the reader's known words");
        eq(new java.util.TreeSet<>(Arrays.asList("Buch \"eins\"", "Kurz")), new java.util.TreeSet<>(left), "the texts left out are named");
        eq(0, b.items().size(), "and none is there empty");
        // a phone that has the book keeps it, with the page further on
        a.update(a.items().get(1), 2, 20, 10, 2500);
        a.merge(few.readerJson, left = new java.util.ArrayList<>());
        eq(7, a.items().get(1).page, "the page further on");
        eq(0, left.size(), "nothing is missing here");
        eq(whole, Backup.withoutTexts(new java.io.StringReader(whole.replace("\"body\":", "\"bode\":"))).replace("\"bode\":", "\"body\":"), "the rest is copied as it is");
    }
}
