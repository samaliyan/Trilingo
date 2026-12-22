package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * Grammar 1.32: the states of the path's circles, the grammar day streak (day boundaries, time zones), the daily
 * grammar review, "My mistakes" (cap, one per question, off the list after two right answers), the placement
 * test's scoring and level, a level's certificate, and all of it in the file and the backup (merge).
 */
public final class GrammarExtrasTest {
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

    static Grammar.Lesson lesson(String id, String level, Lang lang) {
        Grammar.Lesson l = new Grammar.Lesson();
        l.id = id;
        l.level = level;
        l.lang = lang;
        l.title.put(Lang.EN, "Lesson " + id);
        return l;
    }

    static final long DAY = GrammarProgress.DAY;
    static final TimeZone UTC = TimeZone.getTimeZone("UTC"), TEHRAN = TimeZone.getTimeZone("Asia/Tehran"),
            BERLIN = TimeZone.getTimeZone("Europe/Berlin");
    /** 2026-12-08 00:00 UTC. */
    static final long T0 = 1_796_688_000_000L;

    public static void main(String[] args) throws IOException {
        dayKeys();
        streak();
        mistakes();
        rightAfterAll();
        daily();
        nodes();
        placement();
        certificate();
        certificateKept();
        fileAndBackup();
        realLessons();
        combinedStreak();
        progressTotals();
        backgroundSaves();                          // last: from here on saves are written in the background
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The app writes its files on a background thread (never the main thread): newest text wins, nothing lost. */
    static void backgroundSaves() throws IOException {
        java.io.File dir = java.nio.file.Files.createTempDirectory("fs").toFile();
        java.io.File f = new java.io.File(dir, "grammar.json");
        FileStore.writeInBackground();
        for (int i = 0; i <= 200; i++) FileStore.save(f, "{\"n\":" + i + "}");
        eq("{\"n\":200}", FileStore.read(f), "a save not yet written is read as the newest text");
        FileStore.flush(5000);
        ok(f.isFile(), "written in the background");
        eq("{\"n\":200}", new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8),
                "the newest save is what ends up on the disk");
        GrammarProgress p = new GrammarProgress(f);
        p.recordMistake("de-x", "Ich ___ müde.", "bist", "bin", T0);
        FileStore.flush(5000);
        eq(1, new GrammarProgress(f).mistakes().size(), "a change saved in the background is there after a restart");
    }

    /** "My order is right too": the mistake just kept goes, an older one of the same question comes back. */
    static void rightAfterAll() {
        GrammarProgress p = fresh(UTC);
        p.recordMistake("de-x", "Q1", "a", "b", T0);
        p.recordMistake("de-x", "Q2", "old", "b", T0 + 1);
        p.recordMistake("de-x", "Q3", "a", "b", T0 + 2);
        p.recordMistake("de-x", "Q2", "new", "b", T0 + 3);
        p.rightAfterAll("Q0");
        eq(3, p.mistakeCount(), "a question without a mistake: nothing happens");
        p.rightAfterAll("Q2");
        eq("Q3 Q2 Q1", p.mistakes().get(0).question + " " + p.mistakes().get(1).question + " " + p.mistakes().get(2).question, "at its old place");
        eq("old", p.mistakes().get(1).given, "with its old answer");
        p.rightAfterAll("Q2");
        eq(3, p.mistakeCount(), "a second time changes nothing");
        p.recordMistake("de-x", "Q4", "a", "b", T0 + 4);
        p.rightAfterAll("Q4");
        eq(null, p.mistake("Q4"), "a new one is gone");
        // five questions on one page: any of them, not only the one answered last
        p.rightAfterAll("Q1");
        eq(null, p.mistake("Q1"), "one kept before others goes too");
        ok(p.mistake("Q3") != null && p.mistake("Q2") != null, "the others stay");

        // the daily review: two of two right move it on, fewer do not
        GrammarProgress.State s = p.state("de-y");
        s.done = true;
        s.stage = 1;
        s.next = T0 + DAY;
        long next = s.next, now = T0 + 2 * DAY;
        p.reviewed("de-y", 0, 2, now);
        eq(0, s.stage, "none right: one step back");
        ok(s.weak && s.next == Progress.dueFrom(now, now + DAY), "asked again the next day");
        p.reviewedAfterAll("de-y", 2, 2, now);
        eq(2, s.stage, "right after all: further");
        ok(!s.weak, "and not weak any more");
        ok(s.next > now && s.next != next, "and due again later");
        long kept = s.next;
        p.reviewedAfterAll("de-y", 2, 2, now);
        eq(2, s.stage, "only once");
        eq(kept, s.next, "and nothing else changes");
    }

    static GrammarProgress fresh(TimeZone tz) {
        GrammarProgress p = new GrammarProgress(null);
        p.zone = tz;
        return p;
    }

    static void dayKeys() {
        eq(T0 / DAY, GrammarProgress.dayKey(T0, UTC), "UTC midnight starts a day");
        eq(GrammarProgress.dayKey(T0, UTC), GrammarProgress.dayKey(T0 + DAY - 1, UTC), "last millisecond of the day: same day");
        eq(GrammarProgress.dayKey(T0, UTC) + 1, GrammarProgress.dayKey(T0 + DAY, UTC), "next midnight: next day");
        // 21:00 UTC is already 00:30 the next day in Tehran (UTC+3:30)
        long late = T0 + 21 * 3_600_000L;
        eq(GrammarProgress.dayKey(late, UTC) + 1, GrammarProgress.dayKey(late, TEHRAN), "Tehran is a day ahead at 21:00 UTC");
        eq(GrammarProgress.dayKey(late - 31 * 60_000L, UTC), GrammarProgress.dayKey(late - 31 * 60_000L, TEHRAN),
                "23:59 in Tehran: still the same day as UTC");
        // summer time (Berlin, 2026-03-29: 02:00 → 03:00): local midnight is still the day boundary
        long mar29 = 1_774_742_400_000L;                         // 2026-03-29 00:00 UTC = 01:00 Berlin
        long midnightBerlin = mar29 + 22 * 3_600_000L;           // 2026-03-30 00:00 Berlin (UTC+2) = 22:00 UTC
        eq(GrammarProgress.dayKey(midnightBerlin - 1, BERLIN) + 1, GrammarProgress.dayKey(midnightBerlin, BERLIN),
                "a summer-time day ends at local midnight");
        eq(GrammarProgress.dayKey(mar29 - 3_600_000L, BERLIN), GrammarProgress.dayKey(midnightBerlin - 1, BERLIN),
                "the short 23-hour day is one day");
        // before 1970 the day number stays right (floor, not truncation)
        eq(-1L, GrammarProgress.dayKey(-1, UTC), "the millisecond before 1970 is day -1");
    }

    static void streak() {
        GrammarProgress p = fresh(UTC);
        eq(0, p.streak(T0), "nothing yet: no streak");
        p.active(T0 + 10 * 3_600_000L);
        p.active(T0 + 11 * 3_600_000L);
        eq(1, p.streak(T0 + 12 * 3_600_000L), "two activities on one day: 1 day");
        p.active(T0 + DAY + 1);
        p.active(T0 + 2 * DAY + 5);
        eq(3, p.streak(T0 + 2 * DAY + 10), "three days in a row");
        ok(p.activeToday(T0 + 2 * DAY + 10), "active today");
        eq(3, p.streak(T0 + 3 * DAY + 10), "today nothing yet: the streak up to yesterday still counts");
        ok(!p.activeToday(T0 + 3 * DAY + 10), "not active yet today");
        eq(0, p.streak(T0 + 4 * DAY + 10), "a whole day missed: the streak is over");
        p.active(T0 + 4 * DAY + 20);
        eq(1, p.streak(T0 + 4 * DAY + 30), "a new streak");
        eq(3, p.bestStreak(), "the best streak stays");
        // 23:59 and 00:01: two days
        GrammarProgress q = fresh(UTC);
        q.active(T0 + DAY - 60_000L);
        q.active(T0 + DAY + 60_000L);
        eq(2, q.streak(T0 + DAY + 120_000L), "just before and after midnight: two days");
        // in Tehran the same two moments 21:00 and 22:00 UTC are on two days
        GrammarProgress t = fresh(TEHRAN);
        t.active(T0 + 20 * 3_600_000L);                          // 23:30 Tehran
        t.active(T0 + 21 * 3_600_000L);                          // 00:30 Tehran, the next day
        eq(2, t.streak(T0 + 21 * 3_600_000L), "the phone's time zone decides the day");
        // a card counts once a question was answered; reading the first cards or going back does not
        GrammarProgress c = fresh(UTC);
        long[] now = {T0 + 5_000};
        c.clock = () -> now[0];
        c.at("x", 0, 8, "");
        eq(0, c.streak(now[0]), "opening a lesson at its first card is not a grammar day");
        c.at("x", 1, 8, "---");
        eq(0, c.streak(now[0]), "a card turned over without an answer: no grammar day");
        c.at("x", 2, 8, "1--");
        eq(1, c.streak(now[0]), "a question answered: a grammar day");
        now[0] += DAY;
        c.at("x", 2, 8, "1--");
        c.at("x", 0, 8, "1--");
        eq(1, c.streak(now[0]), "back a card: not counted (yesterday still counts)");
        ok(!c.activeToday(now[0]), "nothing today yet");
        c.finish("x", 2, 3, now[0]);
        eq(2, c.streak(now[0]), "a lesson finished counts");
        // a grammar review answered counts
        GrammarProgress r = fresh(UTC);
        r.reviewed("nothing", 1, 1, T0);
        eq(1, r.streak(T0), "a review question answered counts (even for a lesson not due)");
    }

    static void mistakes() {
        GrammarProgress p = fresh(UTC);
        p.recordMistake("de-sein", "du ___ (sein)", "bin", "bist", T0);
        p.recordMistake("de-sein", "  ", "x", "y", T0);
        p.recordMistake("de-sein", "no answer", "x", " ", T0);
        p.recordMistake("de-sein", null, "x", "y", T0);
        eq(1, p.mistakeCount(), "a mistake without a question or a right answer is not kept");
        p.recordMistake("de-haben", "ich ___ (haben)", "hast", "habe", T0 + 1);
        eq("ich ___ (haben)", p.mistakes().get(0).question, "newest first");
        p.recordMistake("de-sein", " du ___ (sein) ", "sind", "bist", T0 + 2);
        eq(2, p.mistakeCount(), "the same question is kept once");
        eq("du ___ (sein)", p.mistakes().get(0).question, "asked again: back on top");
        eq("sind", p.mistakes().get(0).given, "with the newer answer");
        eq(null, p.mistake("nothing"), "no such mistake");
        // right twice in practice: off the list; wrong starts the count again
        ok(!p.practiced("du ___ (sein)", true, "bist", T0 + 3), "right once: still on the list");
        eq(1, p.mistake("du ___ (sein)").right, "counted");
        ok(!p.practiced("du ___ (sein)", false, "seid", T0 + 4), "wrong: still on the list");
        eq(0, p.mistake("du ___ (sein)").right, "wrong: the count starts again");
        eq("seid", p.mistake("du ___ (sein)").given, "wrong: the new answer is kept");
        ok(!p.practiced("du ___ (sein)", true, "bist", T0 + 5), "right once more");
        ok(p.practiced("du ___ (sein)", true, "bist", T0 + 6), "right twice: off the list");
        eq(null, p.mistake("du ___ (sein)"), "gone");
        eq(1, p.mistakeCount(), "the other stays");
        ok(!p.practiced("not there", true, "", T0 + 7), "an unknown question: nothing happens");
        // recorded again after it left: needs two right answers again
        p.recordMistake("de-sein", "du ___ (sein)", "bin", "bist", T0 + 8);
        p.practiced("du ___ (sein)", true, "bist", T0 + 9);
        ok(p.mistake("du ___ (sein)") != null, "recorded again: two right answers needed again");
        // remove (swipe) and Undo
        int at = p.removeMistake("ich ___ (haben)");
        eq(1, at, "removed from its place");
        eq(-1, p.removeMistake("ich ___ (haben)"), "removing twice: not there");
        GrammarProgress.Mistake back = new GrammarProgress.Mistake("de-haben", "ich ___ (haben)", "hast", "habe", T0 + 1);
        p.restoreMistake(back, at);
        eq("ich ___ (haben)", p.mistakes().get(1).question, "Undo: back at its place");
        p.restoreMistake(back, 0);
        eq(2, p.mistakeCount(), "Undo twice: still once");
        // at most 200, the oldest go
        GrammarProgress cap = fresh(UTC);
        for (int i = 0; i < 205; i++) cap.recordMistake("l", "q" + i, "a", "b", T0 + i);
        eq(GrammarProgress.MISTAKES, cap.mistakeCount(), "at most 200 mistakes");
        eq("q204", cap.mistakes().get(0).question, "the newest is first");
        eq("q5", cap.mistakes().get(199).question, "the oldest five are gone");
        eq(null, cap.mistake("q4"), "q4 dropped");
        cap.recordMistake("l", "q5", "c", "b", T0 + 999);
        eq("q5", cap.mistakes().get(0).question, "an old one asked again moves to the top");
        eq(200, cap.mistakeCount(), "still 200");
        // the list given out is a copy
        cap.mistakes().clear();
        eq(200, cap.mistakeCount(), "the list given out is a copy");
    }

    static List<Grammar.Lesson> lessons() {
        List<Grammar.Lesson> ls = new ArrayList<>();
        for (int i = 0; i < 5; i++) ls.add(lesson("a1-" + i, "A1", Lang.DE));
        for (int i = 0; i < 4; i++) ls.add(lesson("a2-" + i, "A2", Lang.DE));
        for (int i = 0; i < 3; i++) ls.add(lesson("b1-" + i, "B1", Lang.DE));
        for (int i = 0; i < 2; i++) ls.add(lesson("b2-" + i, "B2", Lang.DE));
        ls.add(lesson("c1-0", "C1", Lang.DE));
        return ls;
    }

    static void daily() {
        List<Grammar.Lesson> ls = lessons();
        GrammarProgress p = fresh(UTC);
        eq(Collections.emptyList(), p.dailyPlan(ls, T0), "nothing done: no grammar review");
        p.finish("a1-0", 2, 3, T0);
        eq(Collections.emptyList(), p.dailyPlan(ls, T0 + 1000), "done today: not due yet");
        eq(Arrays.asList("a1-0", "a1-0"), p.dailyPlan(ls, T0 + DAY), "one lesson due: two questions of it");
        p.finish("a1-1", 1, 3, T0 + 1000);
        p.finish("a1-2", 3, 3, T0 + 2000);
        p.finish("a1-3", 3, 3, T0 + 3000);
        List<String> plan = p.dailyPlan(ls, T0 + 2 * DAY);
        eq(Arrays.asList("a1-0", "a1-1", "a1-2", "a1-3", "a1-0", "a1-1", "a1-2", "a1-3"), plan,
                "four due: two questions of each, apart, the one due longest first");
        eq(Arrays.asList(0, 1, 3, 4, 4, 5, 5), Arrays.asList(GrammarProgress.round(0), GrammarProgress.round(1), GrammarProgress.round(3),
                GrammarProgress.round(4), GrammarProgress.round(9), GrammarProgress.round(10), GrammarProgress.round(80)),
                "a round: three lessons, up to five when many wait");
        // answering moves the review on like a lesson review, the stars stay
        int stars = p.stars("a1-1");
        p.reviewed("a1-1", 1, 1, T0 + 2 * DAY);
        eq(1, p.get("a1-1").stage, "right: the next review is further");
        eq(T0 + 2 * DAY + 3 * DAY, p.get("a1-1").next, "after 3 days");
        eq(stars, p.stars("a1-1"), "one right question does not give three stars");
        eq(T0 + 2 * DAY, p.get("a1-1").reviewed, "when reviewed");
        p.reviewed("a1-0", 0, 2, T0 + 2 * DAY);
        eq(0, p.get("a1-0").stage, "wrong: the first stage stays the first");
        eq(T0 + 3 * DAY, p.get("a1-0").next, "back the next day");
        ok(p.mastered("a1-2"), "all right in the lesson: mastered");
        p.reviewed("a1-2", 1, 2, T0 + 2 * DAY);
        eq(0, p.get("a1-2").stage, "half right may be luck: not passed");
        ok(!p.mastered("a1-2") && p.stars("a1-2") == 3, "not mastered for now, the stars stay");
        // the lessons not in today's round are left for another one
        eq(Arrays.asList("a1-3"), p.dueLessons(ls, T0 + 2 * DAY + 1), "one lesson left today");
        eq(Arrays.asList("a1-3", "a1-3"), p.plan(ls, T0 + 2 * DAY + 1), "and its questions");
        long next = p.get("a1-1").next;
        p.reviewed("a1-1", 1, 1, T0 + 2 * DAY + 5);
        eq(next, p.get("a1-1").next, "not due any more: nothing changes");
        p.reviewed("a2-0", 1, 1, T0);
        eq(null, p.get("a2-0"), "a lesson not done: nothing kept");
        // once a day
        p.dailyFinished(T0 + 2 * DAY + 100);
        ok(p.dailyDone(T0 + 2 * DAY + 200), "done today");
        eq(Collections.emptyList(), p.dailyPlan(ls, T0 + 2 * DAY + 300), "done today: nothing more today");
        ok(!p.dailyPlan(ls, T0 + 3 * DAY).isEmpty(), "the next day: again");
        ok(!p.dailyDone(T0 + 3 * DAY), "not done the next day");
        // a lesson listed twice (both languages in one list) is asked once
        List<Grammar.Lesson> twice = new ArrayList<>(ls);
        twice.addAll(ls);
        GrammarProgress d = fresh(UTC);
        d.finish("b1-0", 3, 3, T0);
        eq(Arrays.asList("b1-0", "b1-0"), d.dailyPlan(twice, T0 + DAY), "a lesson in the list twice: still one lesson");
    }

    static void nodes() {
        GrammarProgress p = fresh(UTC);
        eq(GrammarProgress.Node.TODO, p.node("a", "b", T0), "not started");
        eq(GrammarProgress.Node.CURRENT, p.node("b", "b", T0), "the lesson to continue");
        p.finish("a", 2, 3, T0);
        eq(GrammarProgress.Node.READ, p.node("a", "b", T0), "done with 2 stars: read");
        p.finish("m", 3, 3, T0);
        eq(GrammarProgress.Node.MASTERED, p.node("m", "b", T0), "all right: mastered");
        p.finish("n", 9, 10, T0);
        eq(GrammarProgress.Node.MASTERED, p.node("n", "b", T0), "90 %: mastered");
        eq(2, p.stars("n"), "90 % is still two stars");
        p.finish("o", 8, 10, T0);
        eq(GrammarProgress.Node.READ, p.node("o", "b", T0), "80 %: read");
        eq(GrammarProgress.Node.DUE, p.node("m", "b", T0 + DAY), "review due comes first, even mastered");
        p.markKnown(Arrays.asList("k1", "k2"), T0);
        eq(GrammarProgress.Node.READ, p.node("k1", "b", T0 + 30 * DAY), "known: read, never due");
        eq(0, p.stars("k1"), "known: no stars");
        ok(!p.mastered("k1"), "known: not mastered");
        ok(!p.mastered("nothing"), "an unknown lesson is not mastered");
    }

    static void placement() {
        Placement all = new Placement();
        int asked = 0;
        while (!all.over() && asked < 100) {
            all.answer(true);
            asked++;
        }
        eq(12, asked, "all right: three questions per level");
        eq(4, all.passed(), "all four levels passed");
        eq("C1", all.suggested(), "all passed: C1 next");
        eq(null, all.level(), "over: no level");

        Placement p = new Placement();
        eq("A1", p.level(), "starts at A1");
        p.answer(true);
        p.answer(false);
        p.answer(true);
        eq("A1", p.level(), "two right, one wrong: A1 goes on");
        p.answer(true);
        eq("A2", p.level(), "three right, one wrong: A1 passed");
        p.answer(false);
        p.answer(false);
        ok(p.over(), "two wrong: the test ends");
        eq("A2", p.suggested(), "A2 suggested");
        eq(Arrays.asList("A1"), p.passedLevels(), "A1 passed");
        eq(6, p.answered(), "six questions");
        p.answer(true);
        eq(6, p.answered(), "over: answers are not counted");

        Placement z = new Placement();
        z.answer(false);
        z.answer(false);
        ok(z.over(), "two wrong at A1: over");
        eq("A1", z.suggested(), "start at A1");
        eq(0, z.passedLevels().size(), "nothing passed");

        Placement four = new Placement();
        four.answer(false);
        four.answer(true);
        four.answer(true);
        eq("A1", four.level(), "wrong, right, right: one more question");
        four.answer(true);
        eq("A2", four.level(), "four questions, one wrong: passed");

        Placement mixed = new Placement();
        for (int i = 0; i < 3; i++) {                            // A1, A2, B1: right, wrong, right, right
            mixed.answer(true);
            mixed.answer(false);
            mixed.answer(true);
            mixed.answer(true);
        }
        mixed.answer(false);
        mixed.answer(true);
        mixed.answer(false);
        ok(mixed.over(), "B2: two wrong");
        eq("B2", mixed.suggested(), "B2 suggested");
        eq(15, mixed.answered(), "about 15 questions");
        ok(mixed.answered() <= Placement.LEVELS.length * Placement.MAX, "never more than 16");

        Placement none = new Placement();
        none.answer(true);
        none.noQuestions();
        ok(none.over(), "no questions for a level: over");
        eq("A1", none.suggested(), "the level that could not be asked");

        // the lessons below, and where to start
        List<Grammar.Lesson> ls = lessons();
        GrammarProgress gp = fresh(UTC);
        gp.finish("a1-1", 3, 3, T0);
        List<Grammar.Lesson> below = Placement.below(ls, Arrays.asList("A1", "A2"), gp);
        eq(8, below.size(), "A1 and A2 lessons not done yet: 4 + 4");
        List<String> ids = new ArrayList<>();
        for (Grammar.Lesson l : below) ids.add(l.id);
        gp.markKnown(ids, T0);
        ok(gp.allDone(Placement.of(ls, "A1")) && gp.allDone(Placement.of(ls, "A2")), "marked as known: done");
        eq(3, gp.stars("a1-1"), "a lesson done before keeps its stars");
        eq(0, gp.stars("a1-0"), "marked as known: no stars");
        eq(0, Placement.below(ls, Arrays.asList("A1", "A2"), gp).size(), "nothing more to mark");
        eq("b1-0", Placement.start(ls, "B1", gp).id, "start at the first B1 lesson");
        gp.finish("b1-0", 1, 3, T0);
        eq("b1-1", Placement.start(ls, "B1", gp).id, "start at the first B1 lesson not done");
        eq("a1-0", Placement.start(ls, "A1", gp).id, "all done: the level's first lesson");
        eq(null, Placement.start(ls, "XX", gp), "no such level");
        eq(4, Placement.of(ls, "A2").size(), "the lessons of a level");
    }

    static void certificate() {
        List<Grammar.Lesson> ls = lessons();
        List<Grammar.Lesson> a2 = Placement.of(ls, "A2");
        GrammarProgress p = fresh(UTC);
        eq(null, p.certificate("A2", Lang.DE, a2), "nothing done: no certificate");
        p.finish("a2-0", 3, 3, T0);
        p.finish("a2-1", 2, 3, T0 + DAY);
        p.finish("a2-2", 1, 3, T0 + 2 * DAY);
        eq(null, p.certificate("A2", Lang.DE, a2), "one lesson left: no certificate");
        ok(!p.allDone(a2), "not all done");
        p.markKnown(Collections.singletonList("a2-3"), T0 + 3 * DAY);
        GrammarProgress.Certificate c = p.certificate("A2", Lang.DE, a2);
        ok(c != null, "all done: a certificate");
        eq("A2", c.level, "its level");
        eq(Lang.DE, c.lang, "its language");
        eq(4, c.lessons, "its lessons");
        eq(1, c.known, "one of them only marked as known, not done");
        eq(3 + 2 + 1, c.stars, "its stars");
        eq(12, c.maxStars, "stars at most");
        eq(T0 + 3 * DAY, c.date, "the day its last lesson was done");
        eq(false, p.allDone(new ArrayList<>()), "an empty level is not done");
        // a later review does not change the date
        p.reviewed("a2-0", 1, 1, T0 + 5 * DAY);
        eq(T0 + 3 * DAY, p.certificate("A2", Lang.DE, a2).date, "a later review: the same date");
    }

    /** A certificate earned stays when a version adds lessons to the level, also in the file and the backup. */
    static void certificateKept() {
        List<Grammar.Lesson> a2 = new ArrayList<>(Placement.of(lessons(), "A2"));
        GrammarProgress p = fresh(UTC);
        for (int i = 0; i < 3; i++) p.finish("a2-" + i, 3, 3, T0 + i * DAY);
        a2.get(3).since = "2.07";
        String before = p.toJson();                      // a file from before certificates were kept
        GrammarProgress.Certificate c = p.certificate("A2", Lang.DE, a2);
        ok(c != null, "finished before the fourth lesson came: earned");
        eq(3, c.lessons, "for the lessons there were");
        eq(T0 + 2 * DAY, c.date, "with its date");
        GrammarProgress back = fresh(UTC);
        back.merge(p.toJson());
        c = back.certificate("A2", Lang.DE, a2);
        ok(c != null && c.lessons == 3 && c.stars == 9 && c.date == T0 + 2 * DAY, "kept in the file and the backup");
        p.finish("a2-3", 1, 3, T0 + 9 * DAY);
        c = p.certificate("A2", Lang.DE, a2);
        eq(4, c.lessons, "the new lesson done too: the whole level");
        eq(T0 + 9 * DAY, c.date, "its new date");
        // someone who starts now needs every lesson
        GrammarProgress n = fresh(UTC);
        eq(null, n.certificate("A2", Lang.DE, a2), "nothing done");
        for (int i = 0; i < 3; i++) n.finish("a2-" + i, 3, 3, T0 + i * DAY);
        eq(null, n.certificate("A2", Lang.DE, a2), "one lesson left: none");
        n.merge(before);
        ok(n.certificate("A2", Lang.DE, a2) != null, "an old backup is looked at once");
    }

    /** One streak: a day with words (the notebook's log) or grammar counts; neither log is changed. */
    static void combinedStreak() {
        TimeZone before = TimeZone.getDefault();
        TimeZone.setDefault(UTC);
        try {
            Progress words = new Progress();
            GrammarProgress grammar = fresh(null);                 // the phone's zone, like Progress
            long noon = T0 + 12 * 3_600_000L;
            eq(0, Streak.combined(words, grammar, noon), "nothing yet: no streak");
            ok(!Streak.activeToday(words, grammar, noon), "nothing today");
            words.add(noon, Progress.REVIEWS, 1);                  // day 0: words
            grammar.active(noon + DAY);                            // day 1: grammar
            words.add(noon + 2 * DAY, Progress.PRACTICE, 1);       // day 2: both
            grammar.active(noon + 2 * DAY);
            eq(3, Streak.combined(words, grammar, noon + 2 * DAY), "words, grammar, both: three days in a row");
            eq(1, words.streak(noon + 2 * DAY), "the words streak alone is 1 (unchanged)");
            eq(2, grammar.streak(noon + 2 * DAY), "the grammar streak alone is 2 (unchanged)");
            ok(Streak.activeToday(words, grammar, noon + 2 * DAY), "active today");
            eq(3, Streak.combined(words, grammar, noon + 3 * DAY), "today nothing yet: up to yesterday");
            eq(0, Streak.combined(words, grammar, noon + 4 * DAY), "a whole day missed: over");
            grammar.active(noon + 4 * DAY);
            eq(1, Streak.combined(words, grammar, noon + 4 * DAY), "a new streak with grammar only");
            eq(3, Streak.bestCombined(words, grammar, noon + 4 * DAY), "the best combined streak");
            // a word saved counts; a day with only a count of learned words (no answer) does not
            Progress w2 = new Progress();
            w2.add(noon, Progress.SAVED, 1);
            eq(1, Streak.combined(w2, fresh(null), noon), "a word saved counts");
            Progress w3 = new Progress();
            w3.add(noon, Progress.LEARNED, 1);
            eq(0, Streak.combined(w3, fresh(null), noon), "only a count of learned words: not a day");
            eq(1, Streak.combined(w2, null, noon), "without grammar progress: words only");
            // the best is at least each one's own best, even for days outside the window
            Progress old = new Progress();
            for (int i = 0; i < 5; i++) old.add(noon - (Streak.WINDOW + 50 - i) * DAY, Progress.REVIEWS, 1);
            eq(5, Streak.bestCombined(old, fresh(null), noon), "an old best streak of words stays the best");
            ok(grammar.activeOn(GrammarProgress.dayKey(noon + DAY, UTC)), "activeOn reads a grammar day");
            ok(!grammar.activeOn(GrammarProgress.dayKey(noon, UTC)), "no grammar on day 0");
        } finally {
            TimeZone.setDefault(before);
        }
    }

    /** The Progress screen's grammar totals, certificates and words learned per level. */
    static void progressTotals() {
        List<Grammar.Lesson> ls = lessons();
        GrammarProgress p = fresh(UTC);
        GrammarProgress.Totals t = p.totals(ls);
        eq(15, t.lessons, "all lessons");
        eq(0, t.done, "none done");
        eq(45, t.maxStars, "stars at most");
        p.finish("a1-0", 3, 3, T0);                     // 3 stars, mastered
        p.finish("a1-1", 1, 3, T0);                     // done, not mastered
        p.markKnown(Collections.singletonList("a2-0"), T0);   // known: done, no stars
        t = p.totals(ls);
        eq(3, t.done, "three done");
        eq(1, t.mastered, "one mastered");
        eq(p.stars("a1-0") + p.stars("a1-1"), t.stars, "the stars of the lessons");
        eq(0, p.certificates(Lang.DE, ls).size(), "no level finished: no certificate");
        for (int i = 2; i < 5; i++) p.finish("a1-" + i, 2, 3, T0 + i * DAY);
        p.markKnown(Arrays.asList("a2-1", "a2-2", "a2-3"), T0 + 9 * DAY);
        List<GrammarProgress.Certificate> cs = p.certificates(Lang.DE, ls);
        eq(1, cs.size(), "A1 finished: its certificate; A2 only marked as known: none");
        eq("A1", cs.get(0).level, "the certificate's level");
        eq(T0 + 4 * DAY, cs.get(0).date, "its date: the last lesson finished");
        p.finish("b2-0", 3, 3, T0);
        p.finish("b2-1", 3, 3, T0);
        eq(1, p.certificates(Lang.DE, ls).size(), "B2 done but C1 not: B2 / C1 not finished");
        p.finish("c1-0", 3, 3, T0 + 20 * DAY);
        cs = p.certificates(Lang.DE, ls);
        eq(2, cs.size(), "B2 / C1 finished too");
        eq("B2 / C1", cs.get(1).level, "levels in order, B2 and C1 together");
        // words learned per level
        Course c = new Course(null);
        String[][] ws = {{"Tisch", "A1"}, {"Haus", "A1"}, {"gehen", "A1"}, {"Freundschaft", "B1"}, {"rot", "A1"}};
        int[] stages = {3, 5, 2, 4, 3};
        for (int i = 0; i < ws.length; i++) {
            Course.WordState s = c.adopt(Lang.DE, ws[i][0], ws[i][0], "", false, false);
            s.stage = stages[i];
        }
        c.adopt(Lang.EN, "house", "house", "", false, false).stage = 5;
        java.util.Map<String, String> lv = new java.util.HashMap<>();
        for (String[] w : ws) lv.put(w[0], w[1]);
        lv.remove("rot");                                // a word without a level is not counted
        java.util.Map<String, Integer> by = c.learnedByLevel(Lang.DE, lv::get);
        eq("{A1=2, B1=1}", by.toString(), "learned (written right once) by level, A1 first; other languages apart");
    }

    /** The real lessons: every level of the placement test has lessons with questions, in both languages. */
    static void realLessons() throws IOException {
        String a = "app/src/main/assets/";
        Nouns nouns = Nouns.read(new java.io.FileInputStream(a + "de_nouns.txt"));
        Levels deL = Levels.read(new java.io.FileInputStream(a + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new java.io.FileInputStream(a + "words_de.txt"));
        File[] files = new File(a + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new java.io.FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        Exercises ex = new Exercises(g, nouns, deL, de, new java.util.Random(3));
        for (Lang lang : new Lang[]{Lang.DE, Lang.EN})
            for (String level : Placement.LEVELS) {
                List<Grammar.Lesson> ls = Placement.of(g.of(lang), level);
                int with = 0;
                for (Grammar.Lesson l : ls) if (!ex.practice(l, 1).isEmpty()) with++;
                ok(with >= Placement.MAX, lang + " " + level + ": at least 4 lessons with a question (" + with + ")");
            }
        // a whole test with random answers ends after 2 to 16 questions
        java.util.Random rnd = new java.util.Random(7);
        for (int run = 0; run < 200; run++) {
            Placement p = new Placement();
            while (!p.over()) p.answer(rnd.nextInt(3) > 0);
            ok(p.answered() >= 2 && p.answered() <= 16, "a test ends after 2 to 16 questions");
            ok(Arrays.asList("A1", "A2", "B1", "B2", "C1").contains(p.suggested()), "a level is suggested");
        }
        // the daily review finds lessons of both languages
        GrammarProgress p = fresh(UTC);
        p.finish(g.of(Lang.DE).get(0).id, 3, 3, T0);
        p.finish(g.of(Lang.EN).get(0).id, 3, 3, T0 + 1);
        List<Grammar.Lesson> both = new ArrayList<>(g.of(Lang.DE));
        both.addAll(g.of(Lang.EN));
        eq(Arrays.asList(g.of(Lang.DE).get(0).id, g.of(Lang.EN).get(0).id), p.dueLessons(both, T0 + DAY + 5), "both languages in the review");
    }

    static void fileAndBackup() throws IOException {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("grammar-extras");
        File f = new File(dir.toFile(), "grammar.json");
        GrammarProgress p = new GrammarProgress(f);
        p.zone = UTC;
        p.finish("a1-0", 3, 3, T0);
        p.active(T0 + DAY);
        p.active(T0 + 2 * DAY);
        p.recordMistake("a1-0", "Put the words in order: geht / er / heute", "er geht heute", "heute geht er", T0 + 5);
        p.recordMistake("a1-1", "du ___ (sein)\nyou are", "bin", "bist", T0 + 6);
        p.practiced("du ___ (sein)\nyou are", true, "bist", T0 + 7);
        p.dailyFinished(T0 + 2 * DAY);

        GrammarProgress r = new GrammarProgress(f);
        r.zone = UTC;
        eq(3, r.streak(T0 + 2 * DAY), "the streak is kept in the file");
        eq(3, r.bestStreak(), "the best streak is kept");
        ok(r.dailyDone(T0 + 2 * DAY + 5), "today's grammar review done: kept");
        eq(2, r.mistakeCount(), "mistakes kept");
        eq("du ___ (sein)\nyou are", r.mistakes().get(0).question, "in order, with the hint line");
        eq(1, r.mistakes().get(0).right, "the right answers so far kept");
        eq("heute geht er", r.mistakes().get(1).correct, "the right answer kept");
        eq("er geht heute", r.mistakes().get(1).given, "the given answer kept");
        eq("a1-0", r.mistakes().get(1).lesson, "the lesson kept");
        eq(T0 + 5, r.mistakes().get(1).time, "the time kept");

        // in the backup, and merged with another phone's progress: the days of both, the best, the newer mistake
        String text = Backup.create(new java.util.TreeMap<>(), "{}", "[]", null, r.toJson(), T0, "1.32");
        Backup.Contents c = Backup.read(text);
        GrammarProgress phone = fresh(UTC);
        for (int i = 10; i < 15; i++) phone.active(T0 + i * DAY);       // a 5-day streak on the other phone
        phone.recordMistake("a1-1", "du ___ (sein)\nyou are", "seid", "bist", T0 + 100);   // newer there
        phone.recordMistake("a2-0", "wir ___ (haben)", "habt", "haben", T0 + 50);
        phone.merge(c.grammarJson);
        eq(5, phone.streak(T0 + 14 * DAY), "merged: this phone's streak");
        eq(5, phone.bestStreak(), "merged: the best of both (5 > 3)");
        eq(3, phone.mistakeCount(), "merged mistakes: one per question");
        eq("seid", phone.mistake("du ___ (sein)\nyou are").given, "the newer answer wins");
        eq("du ___ (sein)\nyou are", phone.mistakes().get(0).question, "newest first after merging");
        ok(phone.done("a1-0"), "lessons merged as before");
        ok(phone.dailyDone(T0 + 2 * DAY), "the daily review day merged");
        GrammarProgress other = fresh(UTC);
        other.active(T0 + 3 * DAY);                               // joins the backup's days 0..2 into a 4-day run
        other.merge(c.grammarJson);
        eq(4, other.streak(T0 + 3 * DAY), "days of both phones join into one streak");
        eq(4, other.bestStreak(), "best streak recomputed after merging");
        // merging keeps at most 200 mistakes
        GrammarProgress many = fresh(UTC), more = fresh(UTC);
        for (int i = 0; i < 150; i++) many.recordMistake("l", "m" + i, "a", "b", T0 + i);
        for (int i = 0; i < 150; i++) more.recordMistake("l", "n" + i, "a", "b", T0 + 1000 + i);
        many.merge(more.toJson());
        eq(200, many.mistakeCount(), "merged: still at most 200");
        eq("n149", many.mistakes().get(0).question, "merged: newest first");
        // an older file (1.31) without the new fields reads fine
        GrammarProgress old = new GrammarProgress(null);
        old.merge("{\"v\":1,\"migrated\":true,\"lessons\":{\"x\":{\"d\":1,\"b\":2,\"of\":3}}}");
        ok(old.done("x") && old.mistakeCount() == 0 && old.streak(T0) == 0, "an older file: no streak, no mistakes");
        // a damaged entry is skipped
        GrammarProgress bad = new GrammarProgress(null);
        bad.merge("{\"days\":[\"x\",3],\"mistakes\":[1,{\"q\":\"\"},{\"q\":\"ok\",\"c\":\"yes\"}]}");
        eq(1, bad.mistakeCount(), "damaged mistakes skipped");
    }
}
