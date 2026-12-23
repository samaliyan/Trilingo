package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Stories, conversations and phrases on the learner's way: what counts as read, the place of the answers in the
 * questions, the lists at the learner's own level, a voice that reads on in the dark, a situation found by its name.
 */
public final class StoriesTest {
    static int checks, failures;

    static void ok(boolean c, String what) {
        checks++;
        if (c) return;
        failures++;
        System.out.println("FAIL " + what);
    }

    static void eq(Object want, Object got, String what) {
        ok(String.valueOf(want).equals(String.valueOf(got)), what + ": expected " + want + ", got " + got);
    }

    static final String A = "app/src/main/assets/";
    static final String J = "app/src/main/java/io/github/samaliyan/trilingo/";

    static String source(String name) throws IOException {
        return new String(Files.readAllBytes(new File(J + name).toPath()), StandardCharsets.UTF_8);
    }

    static List<Stories.Story> stories(Lang l) throws IOException {
        try (FileInputStream in = new FileInputStream(A + "stories_" + l.code + ".txt")) {
            return Stories.read(in);
        }
    }

    public static void main(String[] args) throws IOException {
        read();
        rounds();
        places();
        needsReading();
        levels();
        dark();
        end();
        unplugged();
        openQuestions();
        since();
        situations();
        talks();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** A story read in the list is read in "My class" too, and the other way round; the end counts without the questions. */
    static void read() throws IOException {
        Stories.Story s = stories(Lang.DE).get(0);
        StoryProgress p = new StoryProgress();
        Set<String> none = Collections.emptySet();
        ok(!p.read(Lang.DE, s, none), "not opened yet");
        // the way the story screen writes it (My class looked under "A1:Mein Tag", without the language)
        p.finished("de:" + s.key(), 2, 3, 100);
        ok(p.read(Lang.DE, s, none), "read, from the story screen's own record");
        ok(!p.read(Lang.EN, s, none), "an English story of the same name is another one");
        eq(1, source("ClassActivity.java").split("sp\\.get\\(", -1).length, "My class asks with the language only");
        ok(new StoryProgress().read(Lang.DE, s, Collections.singleton("de:" + s.key())), "read before there was this record");
        eq("de:talk:cafe", Dialogues.readKey(Lang.DE, "cafe"), "a conversation gone through, beside the stories read");

        // the last sentence reached: read, the questions stay open and those answered stay answered
        StoryProgress q = new StoryProgress();
        q.answered("k", 7, new int[]{0, -1}, 10);
        q.readToEnd("k", 20);
        ok(q.get("k").done, "read to its end without the questions");
        eq(0, q.get("k").questions, "no result yet");
        eq("[0, -1]", Arrays.toString(q.get("k").answers(2)), "the answer given stays");
        eq(null, q.toContinue(k -> true), "nothing to continue");
        q.finished("k", 2, 2, 30);
        q.readToEnd("k", 40);
        eq("2/2", q.get("k").right + "/" + q.get("k").questions, "read again: the result stays");
    }

    /** How often the questions were answered: in the backup, and a record of an older version reads as before. */
    static void rounds() {
        StoryProgress p = StoryProgress.read("k\t1\t2\t3\t1\t5\t\nold\t4\t0\t0\t0\t6");
        eq(1, p.get("k").rounds, "2.09, with a result: once");
        eq(0, p.get("old").rounds, "2.09, not finished: not yet");
        p.finished("k", 3, 3, 9);
        eq(2, p.get("k").rounds, "again");
        p.reached("k", 4, 10);
        p.answered("k", 5, new int[]{1, -1, -1}, 11);
        eq(2, StoryProgress.read(p.write()).get("k").rounds, "written and read, also while it is read again");
        StoryProgress other = StoryProgress.read("k\t0\t1\t3\t1\t99\t\t7");
        eq(7, p.merge(other).get("k").rounds, "a backup: the higher number");
        eq(1, StoryProgress.read("k\t0\t1\t3\t1\t99\t\tx").get("k").rounds, "a damaged number");
    }

    /** The right answer does not stand at the same place each time the story is read, nor always first or last. */
    static void places() throws IOException {
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            int[] at = new int[3];
            int n = 0;
            Set<String> patterns = new HashSet<>();
            for (Stories.Story s : stories(l)) {
                StringBuilder pattern = new StringBuilder();
                for (int qi = 0; qi < s.questions.size(); qi++) {
                    int k = s.questions.get(qi).answers.size();
                    Set<Integer> seen = new HashSet<>();
                    for (int round = 0; round < k; round++) {
                        List<Integer> o = Stories.order(s.key(), round, qi, k);
                        eq(k, new TreeSet<>(o).size(), "each answer once");
                        eq(o, Stories.order(s.key(), round, qi, k), "the same as long as the story is read (the phone turned)");
                        seen.add(o.indexOf(0));
                    }
                    eq(k, seen.size(), "read again: the right answer stands elsewhere, " + s.title + " " + qi);
                    if (k != 3) continue;
                    int place = Stories.order(s.key(), 0, qi, k).indexOf(0);
                    at[place]++;
                    n++;
                    pattern.append(place);
                }
                patterns.add(pattern.toString());
            }
            for (int i = 0; i < 3; i++) ok(at[i] > n * 0.28 && at[i] < n * 0.39, l + " place " + i + ": " + at[i] + " of " + n);
            ok(patterns.size() > 12, l + ": the stories do not share one pattern, " + patterns.size());
        }
        eq("[]", Stories.order("k", 0, 0, 0), "no answers");
    }

    /**
     * The right answer was the longest one in 62 of 100 questions, so they could be answered without having read. By
     * chance it is one in three; never more than 45 of 100, at no level.
     */
    static void needsReading() throws IOException {
        for (Lang l : new Lang[]{Lang.DE, Lang.EN})
            for (String level : Arrays.asList("A1", "A2", "B1", "B2")) {
                int n = 0, longest = 0, shortest = 0;
                for (Stories.Story s : stories(l)) {
                    if (!s.level.equals(level)) continue;
                    for (Stories.Question q : s.questions) {
                        int right = q.answers.get(0).length(), more = 0, less = 0;
                        for (String a : q.answers.subList(1, q.answers.size())) {
                            if (a.length() < right) less++;
                            if (a.length() > right) more++;
                        }
                        n++;
                        if (less == q.answers.size() - 1) longest++;
                        if (more == q.answers.size() - 1) shortest++;
                    }
                }
                ok(n > 20 && longest < 0.45 * n, l + " " + level + ": the longest is right in " + longest + " of " + n);
                ok(shortest < 0.45 * n, l + " " + level + ": the shortest is right in " + shortest + " of " + n);
            }
    }

    static void levels() throws IOException {
        List<String> all = Arrays.asList("A1", "A2", "B1", "B2");
        eq("[A2, B1, B2, A1]", Stories.levelsFor(all, "A2"), "one's own, the harder ones, then the easier ones");
        eq("[B2, B1, A2, A1]", Stories.levelsFor(all, "C1"), "above all there is: the hardest first");
        eq("[A1, A2, B1, B2]", Stories.levelsFor(all, null), "no level known: the easiest first");
        eq("[A2, B1]", Stories.levelsFor(Arrays.asList("B1", "A2", "B1"), "A1"), "below all there is");
        eq("[]", Stories.levelsFor(Collections.emptyList(), "B1"), "nothing there");
        // a series is listed at one's own level when it has a part of it or is begun, else at the nearest one
        List<Stories.Story> series = new ArrayList<>();
        for (String level : Arrays.asList("A2", "A2", "B1"))
            series.add(new Stories.Story("Teil " + (series.size() + 1), level, "", "", Collections.emptyList(), Collections.emptyList()));
        eq("B1", Stories.seriesLevel(series, Stories.levelsFor(all, "B1"), s -> false), "has a part of one's level");
        eq("B1", Stories.seriesLevel(series, Stories.levelsFor(all, "B2"), s -> false), "easier: at its hardest");
        eq("A2", Stories.seriesLevel(series, Stories.levelsFor(all, "A1"), s -> false), "harder: at its easiest");
        eq("B2", Stories.seriesLevel(series, Stories.levelsFor(all, "B2"), s -> s.title.equals("Teil 1")), "begun: stays in sight");
        eq("B1", Stories.seriesLevel(series, Stories.levelsFor(all, "B2"), s -> true), "read: no more");
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            Set<String> have = new TreeSet<>();
            for (Stories.Story s : stories(l)) have.add(s.level);
            eq("[A1, A2, B1, B2]", have, l + ": the levels of the stories");
        }
    }

    /** Switched off while a text is read: the voice goes on; another screen, another app: it stops. */
    static void dark() {
        ReadOn r = new ReadOn();
        long s = ReadOn.BACK_MS;
        ok(!r.stops(false, false, false), "the screen went dark: reads on");
        ok(!r.stopsAt(false, true, 0), "still dark");
        ok(!r.stopsAt(true, true, 10 * s), "the lock screen is lit by a message: reads on");
        ok(!r.unsure(), "nothing to look at again");
        // a sentence begins between the unlocking and the page coming to the front: it may be only a moment away
        ok(!r.stopsAt(true, false, 20 * s), "just unlocked: the voice goes on");
        ok(r.unsure(), "but the page is asked again");
        ok(!r.stopsAt(true, false, 20 * s + s / 2), "still a moment");
        ok(r.stopsAt(true, false, 21 * s), "a second later another app is in front: stops");
        r.back();
        ok(!r.stopsAt(true, false, 30 * s) && !r.unsure(), "back on the page: goes on");
        r.stops(false, false, false);
        r.stopsAt(true, false, 40 * s);
        ok(!r.stopsAt(false, true, 41 * s) && !r.unsure(), "dark again after a look at the phone: reads on");
        ok(!r.stopsAt(true, false, 50 * s), "the moment is counted from the last unlocking");
        ok(r.stops(false, false, true), "another app: stops");
        r.back();
        ok(!r.stopsAt(true, false, 60 * s), "nothing more to stop");
        ok(r.stops(true, false, true), "Back: stops");
        ok(r.stops(true, false, false), "closed: stops, dark or not");
        ok(!r.stops(false, true, true), "beside another app: in sight, reads on");
        ok(r.stops(true, true, true), "closed beside another app");
    }

    /** Read to the end in silence: only by the learner's own scrolling, or by looking at a page that fits on the screen. */
    static void end() throws IOException {
        long g = ReadEnd.GLIDE_MS, look = ReadEnd.LOOK_MS;
        ReadEnd e = new ReadEnd();
        // tapped far down the list: Android pulls the old scroll place to the end of the shorter page, then the app goes to the top
        e.touch();
        e.page(1_000);
        ok(!e.own(1_010, true, false), "pulled to the end while the page is laid out");
        e.move(1_020);
        ok(!e.own(1_020, false, false), "to the top");
        ok(!e.own(1_010, true, true), "nor with a screen reader");
        ok(!e.own(1_020, false, true), "the app's own move with a screen reader");
        ok(!e.own(60_000, false, false), "a scroll nobody's finger made (a restored place, a long screenshot)");
        // the learner scrolls
        e.touch();
        ok(e.own(60_010, false, false), "the learner's own scrolling");
        ok(!e.own(60_020, true, false), "turned to another size meanwhile: laid out");
        // the next part: from the start again
        e.page(70_000);
        ok(!e.own(70_000 + g, false, false), "the next part: not touched yet");
        e.touch();
        ok(!e.own(70_000 + g - 1, false, false), "still on its way to the top");
        ok(e.own(70_000 + g, false, false), "then the learner's");
        // drawn again (translations on, a question answered): the learner is still the one reading
        e.look(80_000);
        ok(!e.own(80_000, false, false), "put back to its place");
        ok(e.own(80_000 + g, false, false), "scrolled on");
        ok(e.own(90_000, false, true), "a screen reader moves the page without a touch");
        // a page that fits on the screen
        e.page(100_000);
        ok(!e.looked(100_000, true), "just opened, all of it in sight: not read");
        ok(!e.looked(100_000 + look - 1, true), "not for a glance");
        ok(e.looked(100_000 + look, true), "in sight for a while: read");
        ok(!e.looked(200_000, false), "a page to scroll is not read by waiting");
        e.look(200_000);
        ok(!e.looked(200_001, true), "in front again, or drawn again: from now on");
        // the screens tell every move they make themselves (only their lists, where nothing is read, move without it)
        for (String screen : Arrays.asList("StoriesActivity.java", "DialogueActivity.java")) {
            String src = source(screen);
            eq(2, src.split("scroll\\.scrollTo\\(", -1).length, screen + ": one move not told, the list's");
            eq(1, src.split("smoothScroll|setOnScrollChange", -1).length, screen + ": none else");
        }
    }

    /** The voice stops when the earphones are pulled out; the phone is only asked while something is said. */
    static void unplugged() throws IOException {
        int[] n = new int[3];
        boolean[] refused = new boolean[1];
        Unplugged u = new Unplugged(new Unplugged.Phone() {
            @Override public boolean listen() {
                n[0]++;
                return !refused[0];
            }

            @Override public void leave() {
                n[1]++;
            }
        });
        Runnable stop = () -> n[2]++;
        u.pulledOut(stop);
        eq("[0, 0, 0]", Arrays.toString(n), "nothing is said: nothing asked");
        u.begins();
        u.begins();
        eq("[1, 0, 0]", Arrays.toString(n), "two texts one after the other: asked once");
        u.pulledOut(stop);
        eq("[1, 0, 1]", Arrays.toString(n), "pulled out: stopped");
        u.ends();
        u.ends();
        u.pulledOut(stop);
        eq("[1, 1, 1]", Arrays.toString(n), "ended: not asked any more");
        refused[0] = true;
        u.begins();
        u.ends();
        eq("[2, 1, 1]", Arrays.toString(n), "refused: nothing to take back");
        refused[0] = false;
        u.begins();
        eq("[3, 1, 1]", Arrays.toString(n), "asked again with the next text");
        // every end of the voice goes the same way: none leaves the phone asked, nor the music turned down
        String s = source("Speech.java");
        eq(2, s.split("Quiet\\.give\\(", -1).length, "one end for all that is said");
        eq(2, s.split("Quiet\\.take\\(", -1).length, "and one beginning");
    }

    /** A story read to its end opens at its open questions: at the part of the first one. */
    static void openQuestions() throws IOException {
        Stories.Story s = null;
        for (Stories.Story x : stories(Lang.DE)) if (x.parts == 3 && s == null) s = x;
        int[] a = new int[s.questions.size()];
        Arrays.fill(a, -1);
        eq(s.questions.get(0).part, s.openPart(a), "none answered: the first part with a question");
        for (int i = 0; i < a.length; i++) if (s.questions.get(i).part < 2) a[i] = 0;
        eq(2, s.openPart(a), "those of the parts 1 and 2 answered: part 3");
        Arrays.fill(a, 1);
        eq(0, s.openPart(a), "all answered: from the start");
        eq(0, s.openPart(new int[0]), "none known");
    }

    /** Listened to with the screen off, after the page was saved: made anew, it opens at the sentence heard last. */
    static void since() {
        StoryProgress p = new StoryProgress();
        p.reached("k", 12, 100);
        eq(-1, p.since("k", 100), "saved together with the page: the page's own place");
        p.reached("k", 30, 200);
        eq(30, p.since("k", 100), "read on after that");
        eq(-1, p.since("x", 100), "another story");
        eq(-1, p.since("k", Long.MAX_VALUE), "a page saved by an older version: its own place");
    }

    static void situations() throws IOException {
        List<Phrases.Situation> all;
        try (FileInputStream in = new FileInputStream(A + "phrases.txt")) {
            all = Phrases.read(in);
        }
        String[] looked = {
                "doctor|At the doctor's", "Arzt|At the doctor's", "arz|At the doctor's", "Zahnarzt|At the doctor's", "پزشک|At the doctor's", "دکتر|At the doctor's",
                "Wohnung|Looking for a flat", "apartment|Looking for a flat", "خانه|Looking for a flat", "bank|At the bank", "Geld|At the bank",
                "shopping|Shopping", "Einkaufen|Shopping", "خرید|Shopping", "Bahnhof|Bus and train", "بلیت|Bus and train", "بليت|Bus and train",
                "Behörde|At an office", "behorde|At an office", "interview|Job interview", "Kita|School and nursery", "Notfall|Emergency",
                "greeting|Talking to people", "احوال‌پرسی|Talking to people", "احوالپرسی|Talking to people",
                // a space typed for the half-space, two words of the name, and small words
                "احوال پرسی|Talking to people", "گفتگو|Talking to people", "گفت و گو|Talking to people", "مصاحبه کاری|Job interview",
                "مصاحبه ی کاری|Job interview", "دندان پزشک|At the doctor's", "مهد کودک|School and nursery", "صاحب خانه|Looking for a flat",
                "آتش نشانی|Emergency", "der Arzt|At the doctor's", "beim Arzt|At the doctor's", "zum Zahnarzt|At the doctor's",
                "Wohnung suchen|Looking for a flat", "eine Wohnung mieten|Looking for a flat", "to the bank|At the bank", "Doktor|At the doctor's",
                "Ärztin|At the doctor's", "Krankenhaus|At the doctor's", "hospital|At the doctor's", "بیمارستان|At the doctor's",
                "بلیط|Bus and train", "بلیط قطار|Bus and train", "U-Bahn|Bus and train", "U Bahn|Bus and train"};
        for (String l : looked) {
            String[] c = l.split("\\|");
            List<String> names = new ArrayList<>();
            for (Phrases.Situation s : Phrases.situations(all, Phrases.fold(c[0]))) names.add(s.name);
            ok(names.contains(c[1]) && names.size() <= 2, c[0] + " finds " + names);
        }
        for (String none : Arrays.asList("", "a", "do", "octor", "xyz", "ب")) eq(0, Phrases.situations(all, Phrases.fold(none)).size(), "\"" + none + "\" finds none");
        for (String none : Arrays.asList("der", "die", "im", "der a", "Arzt Bahnhof", "in der", "از")) eq(0, Phrases.situations(all, Phrases.fold(none)).size(), "\"" + none + "\" finds none");
        // the whole word first: not the office with its Jobcenter, nor the bank with its کارت بانکی
        eq("Job interview", Phrases.situations(all, "job").get(0).name, "job");
        eq("Job interview", Phrases.situations(all, Phrases.fold("کار")).get(0).name, "کار");
        ok(Phrases.has("می‌خواهم وقت بگیرم.", Phrases.fold("می خواهم")), "a sentence, with a space typed for its half-space");
        ok(Phrases.has("می‌خواهم وقت بگیرم.", Phrases.fold("می خواهم وقت")), "and another word after it");
        ok(!Phrases.has("Ich habe einen Termin.", Phrases.fold("einen Arzt")), "not there");
        for (Phrases.Situation s : all) ok(!s.words.isEmpty(), s.name + " has words to find it with");
        eq("", Phrases.parse(Arrays.asList("## Name | نام", "Ja.\tYes.\tبله.")).get(0).words, "a header without the words, as before");
    }

    /** What there are no ready sentences for (a hotel, a restaurant) is found among the conversations. */
    static void talks() throws IOException {
        List<Dialogues.Dialogue> all;
        try (FileInputStream in = new FileInputStream(A + "dialogues.txt")) {
            all = Dialogues.read(in).dialogues;
        }
        for (Dialogues.Dialogue d : all) ok(!d.words.isEmpty(), d.id + " has words to look for it with, also in German");
        for (String c : Arrays.asList("hotel|hotel-check-in", "restaurant|restaurant", "رستوران|restaurant", "dentist|dentist", "gym|gym",
                "Apotheke|pharmacy", "in der Apotheke|pharmacy", "Post|post-office", "post office|post-office", "پست|post-office", "Friseur|hairdresser",
                "beim Friseur|hairdresser", "Bäckerei|bakery", "Taxi|taxi", "Flohmarkt|flea-market", "دندان پزشک|dentist", "Handy|phone-repair",
                "Deutschkurs|language-course", "Geburtstag|birthday-party", "باشگاه ورزشی|gym", "کافی شاپ|cafe")) {
            String[] p = c.split("\\|");
            List<String> ids = new ArrayList<>();
            for (Dialogues.Dialogue d : Phrases.talks(all, Phrases.fold(p[0]), 4)) ids.add(d.id);
            ok(ids.size() <= 4 && ids.contains(p[1]), p[0] + " finds " + ids);
        }
        for (String c : Arrays.asList("post|post-office", "job|job-interview", "taxi|taxi")) {
            String[] p = c.split("\\|");
            eq(p[1], Phrases.talks(all, p[0], 5).get(0).id, p[0] + ": the whole word first");
        }
        ok(!Phrases.talks(all, Phrases.fold("Termin"), 5).isEmpty(), "in their lines or words");
        String[] once = all.get(0).folded;
        ok(once != null && once.length == all.get(0).turns.size() + 1, "folded");
        Phrases.talks(all, "hotel", 4);
        ok(once == all.get(0).folded, "once, not with every letter typed");
        eq(0, Phrases.talks(all, "ho", 4).size(), "too short");
        eq(0, Phrases.talks(null, "hotel", 4).size(), "the conversations are not read yet");
        eq(0, Phrases.talks(all, "flughafen", 4).size(), "none about it");
    }
}
