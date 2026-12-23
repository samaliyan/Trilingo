package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Graded stories, the sentence drills, situation phrases, the official-letter explainer, the plural drill and
 * the weekly goal, with the app's own data files. No network.
 */
public class FeatureTest {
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
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        stories();
        drills();
        phrases();
        letters();
        plurals();
        week();
        meanings();
        learnerCheck();
        reviewScope();
        offlineFallback();
        fsrs();
        reviewModes();
        reading();
        usage();
        shadowing();
        cheatSheets();
        mlKitStarted();
        auditFixes();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void stories() throws IOException {
        for (String f : new String[]{"stories_de.txt", "stories_en.txt"}) {
            List<Stories.Story> all = Stories.read(new FileInputStream(A + f));
            ok(all.size() >= 30, f + " has stories");
            Map<String, Integer> perLevel = new HashMap<>();
            for (Stories.Story s : all) perLevel.merge(s.level, 1, Integer::sum);
            for (String lv : new String[]{"A1", "A2", "B1", "B2"}) ok(perLevel.getOrDefault(lv, 0) >= 6, f + " stories of " + lv);
            Set<String> keys = new HashSet<>();
            for (Stories.Story s : all) {
                ok(keys.add(s.key()), f + " unique " + s.key());
                ok(s.lines.size() >= 6, f + " " + s.title + " long enough");
                ok(s.questions.size() >= 2, f + " " + s.title + " has questions");
                // long enough for its level (the writers' targets, with room), parts with sentences and questions
                int[] min = {"A1".equals(s.level) ? 150 : "A2".equals(s.level) ? 280 : "B1".equals(s.level) ? 480 : 650};
                ok(s.words() >= min[0], f + " " + s.title + " long enough for " + s.level + ": " + s.words());
                ok(s.keywords.size() >= 5, f + " " + s.title + " key words");
                for (Stories.Keyword k : s.keywords) ok(k.fa.matches(".*[\\u0600-\\u06FF].*") && !k.other.isEmpty(), f + " key word " + k.word);
                for (int part = 0; part < s.parts; part++) {
                    ok(s.partStart(part + 1) - s.partStart(part) >= 4, f + " " + s.title + " part " + part + " has sentences");
                    ok(s.questionsOf(part).size() >= 2, f + " " + s.title + " part " + part + " has questions");
                }
                ok(s.lines.get(0).paragraph, f + " " + s.title + " starts a paragraph");
                int sentences = 0, longest = 0;
                for (Stories.Line l : s.lines) {
                    sentences = l.paragraph ? 1 : sentences + 1;
                    longest = Math.max(longest, sentences);
                }
                ok(longest <= 9, f + " " + s.title + " paragraphs not too long: " + longest);
                ok(!s.titleFa.equals(s.title) && !s.titleOther.isEmpty(), f + " " + s.title + " titles");
                for (Stories.Line l : s.lines) {
                    ok(!l.fa.isEmpty() && !l.other.isEmpty(), f + " translations: " + l.text);
                    ok(l.fa.matches(".*[\\u0600-\\u06FF].*"), f + " Persian is Persian: " + l.fa);
                    ok(!l.text.matches(".*[\\u0600-\\u06FF].*"), f + " text has no Persian: " + l.text);
                }
                for (Stories.Question q : s.questions)
                    ok(q.answers.size() >= 3 && new HashSet<>(q.answers).size() == q.answers.size(), f + " answers " + q.question);
            }
            ok(Stories.upTo(all, "A1").stream().allMatch(s -> s.level.equals("A1")), f + " upTo A1");
            List<Stories.Story> b2 = Stories.upTo(all, null);
            eq(all.size(), b2.size(), f + " upTo B2 all");
            ok(b2.get(0).level.equals("A1") && b2.get(b2.size() - 1).level.equals("B2"), f + " easiest first");
            Map<Stories.Series, List<Stories.Story>> series = Stories.series(all);
            eq(1, series.size(), f + " one series");
            for (Map.Entry<Stories.Series, List<Stories.Story>> e : series.entrySet()) {
                ok(e.getKey().fa.matches(".*[\\u0600-\\u06FF].*") && !e.getKey().other.isEmpty(), f + " series titles " + e.getKey().name);
                eq(6, e.getValue().size(), f + " six episodes");
                for (int i = 0; i < e.getValue().size(); i++) eq(i + 1, e.getValue().get(i).episode, f + " episode " + (i + 1));
            }
            ok(Stories.sentences(all, "A2", 4, 9).size() >= 30, f + " drill sentences");
        }
        List<Stories.Story> p = Stories.parse(Arrays.asList("// c", "# T | b2 | ت | X", "Hallo Welt.\tسلام\tHello",
                "kaputt", "? Wer?\tA\tB", "? Leer?\tA", "# Leer | A1 | ل | E"));
        eq(1, p.size(), "story without lines left out");
        eq("B2", p.get(0).level, "level read");
        eq(1, p.get(0).lines.size(), "damaged line left out");
        eq(1, p.get(0).questions.size(), "question with one answer left out");
        eq(Arrays.asList("Er", "geht's", "E-Mail", "3"), Stories.words("Er geht's, E-Mail: 3!"), "words");
        eq("Hello", p.get(0).lines.get(0).meaning(Lang.EN), "meaning en");
        eq("سلام", p.get(0).lines.get(0).meaning(Lang.FA), "meaning fa");
        eq("A1", Stories.parse(Arrays.asList("# T | Z9", "a\tب")).get(0).level, "bad level is A1");
        // parts, paragraphs, key words, series
        List<Stories.Story> q = Stories.parse(Arrays.asList("@series Neu | نو | New", "# E2 | A1 | ت | T | Neu | 2", "* das Haus\tخانه\thouse",
                "* kaputt", "==", "Eins.\tیک\tOne", "Zwei.\tدو\tTwo", "", "Drei.\tسه\tThree", "? F1?\tA\tB\tC", "==", "==",
                "Vier eins.\tچهار\tFour", "? F2?\tA\tB", "# E1 | A1 | ت | T | Neu | 1", "Null.\tصفر\tZero", "# X | A2 | ت | T | Neu | x", "Y.\tی\tY"));
        Stories.Story e2 = q.get(0);
        eq(1, e2.keywords.size(), "damaged key word left out");
        eq("خانه", e2.keywords.get(0).meaning(Lang.FA), "key word meaning");
        eq("house", e2.keywords.get(0).meaning(Lang.EN), "key word meaning other");
        eq(2, e2.parts, "== before sentences and twice in a row: one break");
        ok(e2.lines.get(0).paragraph && !e2.lines.get(1).paragraph && e2.lines.get(2).paragraph && e2.lines.get(3).paragraph, "paragraphs");
        eq(Arrays.asList(0, 0, 0, 1), Arrays.asList(e2.lines.get(0).part, e2.lines.get(1).part, e2.lines.get(2).part, e2.lines.get(3).part), "parts");
        eq(3, e2.partStart(1), "part start");
        eq(4, e2.partStart(2), "after the last part");
        eq(Arrays.asList(0), e2.questionsOf(0), "question of part 1");
        eq(Arrays.asList(1), e2.questionsOf(1), "question of part 2");
        eq(5, e2.words(), "words");
        eq(1, e2.minutes(), "at least a minute");
        eq("نو", e2.series.title(Lang.FA), "series named");
        eq(2, e2.episode, "episode");
        eq(null, q.get(2).series, "bad episode: no series");
        Map<Stories.Series, List<Stories.Story>> sq = Stories.series(q);
        eq(1, sq.size(), "one series");
        eq("E1", sq.values().iterator().next().get(0).title, "episodes in order");
        eq("haus", Stories.glossaryKey("das Haus"), "glossary key");
        eq("melden", Stories.glossaryKey("sich melden"), "glossary key sich");
        eq("deposit", Stories.glossaryKey("the deposit"), "glossary key en");
        storyProgress();
    }

    static void storyProgress() {
        StoryProgress p = new StoryProgress();
        p.reached("de:A1:A", 5, 100);
        p.reached("de:A1:B", 3, 200);
        p.finished("de:A1:C", 2, 3, 300);
        eq("de:A1:B", p.toContinue(k -> true).key, "continue the last read");
        eq("de:A1:A", p.toContinue(k -> !k.endsWith("B")).key, "a story no longer in the app is not continued");
        StoryProgress r = StoryProgress.read(p.write() + "\nbroken\tx\n\tl");
        eq(3, r.all().size(), "read back, damaged lines left out");
        eq(5, r.get("de:A1:A").sentence, "sentence read back");
        ok(r.get("de:A1:C").done && r.get("de:A1:C").right == 2 && r.get("de:A1:C").questions == 3, "result read back");
        eq(100, r.get("de:A1:C").percent(10), "done is 100%");
        eq(50, r.get("de:A1:A").percent(10), "half");
        eq(99, new StoryProgress.Entry("k", 10, 0, 0, false, 0).percent(10), "not 100% before it is finished");
        r.reached("de:A1:C", 4, 400);
        ok(r.get("de:A1:C").done, "read again: still finished");
        eq(null, r.toContinue(k -> k.endsWith("C")), "a finished story is not continued");
        eq("de:A1:C", r.recent().get(0).key, "most recent first");
        StoryProgress many = new StoryProgress();
        for (int i = 0; i < StoryProgress.MAX + 5; i++) many.reached("k" + i, 1, i);
        eq(StoryProgress.MAX, many.all().size(), "kept to the most recent");
        eq(null, many.get("k0"), "oldest left out");
        eq(2, new StoryProgress.Entry("k", 1, 5, 2, false, 0).right, "right not more than the questions");
        // answers kept between sittings, cleared once the story is finished
        StoryProgress ans = new StoryProgress();
        ans.answered("s", 12, new int[]{0, 2, -1, -1}, 10);
        StoryProgress back = StoryProgress.read(ans.write());
        eq(Arrays.toString(new int[]{0, 2, -1, -1}), Arrays.toString(back.get("s").answers(4)), "answers read back");
        eq(12, back.get("s").sentence, "sentence with the answers");
        eq(null, back.get("s").answers(3), "answers of another story length ignored");
        back.reached("s", 20, 11);
        eq(Arrays.toString(new int[]{0, 2, -1, -1}), Arrays.toString(back.get("s").answers(4)), "answers kept while reading on");
        back.finished("s", 3, 4, 12);
        eq(null, back.get("s").answers(4), "answers cleared when finished");
        eq(null, new StoryProgress.Entry("k", 0, 0, 0, false, 0, "x,1").answers(2), "damaged answers ignored");
        eq(5L, StoryProgress.read("k\t1\t0\t0\t0\t5").get("k").time, "a line of the older format");
        // a backup restored: the newer of each story kept
        StoryProgress here = new StoryProgress(), backup = new StoryProgress();
        here.reached("a", 9, 100);
        backup.reached("a", 2, 50);
        backup.reached("b", 3, 60);
        here.merge(backup);
        eq(9, here.get("a").sentence, "newer kept");
        eq(3, here.get("b").sentence, "missing added");
    }

    static void drills() {
        String s = "Am Abend koche ich Reis mit Gemüse.";
        for (long seed = 0; seed < 200; seed++) {
            List<String> sh = SentenceDrills.shuffled(s, seed);
            ok(!sh.equals(SentenceDrills.pieces(s)), "shuffled differs " + seed);
            List<String> a = new ArrayList<>(sh), b = new ArrayList<>(SentenceDrills.pieces(s));
            a.sort(null);
            b.sort(null);
            eq(b, a, "same words " + seed);
        }
        eq(SentenceDrills.shuffled(s, 5), SentenceDrills.shuffled(s, 5), "same seed same order");
        eq(Arrays.asList("Ja"), SentenceDrills.shuffled("Ja!", 1), "one word");
        for (long seed = 0; seed < 100; seed++)
            ok(!SentenceDrills.inOrder(SentenceDrills.shuffled("Das ist das Haus.", seed), "Das ist das Haus."), "never already right " + seed);
        List<Stories.Line> twins = new ArrayList<>();
        for (int i = 0; i < 4; i++) twins.add(new Stories.Line("S" + i, "م" + i, "Meaning " + i));
        twins.add(new Stories.Line("S9", "م9", "meaning 1"));
        for (long seed = 0; seed < 30; seed++) {
            Set<String> low = new HashSet<>();
            for (String o : SentenceDrills.listening(twins, 0, Lang.EN, seed).options) low.add(o.toLowerCase(Locale.ROOT));
            eq(4, low.size(), "no two options that differ only in capitals " + seed);
        }
        ok(SentenceDrills.inOrder(Arrays.asList("am", "Abend", "koche", "ich", "Reis", "mit", "Gemüse"), s), "in order, small first letter");
        ok(!SentenceDrills.inOrder(Arrays.asList("Am", "Abend", "ich", "koche", "Reis", "mit", "Gemüse"), s), "wrong order");
        ok(!SentenceDrills.inOrder(Arrays.asList("Am", "Abend"), s), "not all words");
        List<Stories.Line> pool = new ArrayList<>();
        for (int i = 0; i < 10; i++) pool.add(new Stories.Line("Satz " + i, "جمله " + "ی".repeat(i), "sentence " + "x".repeat(i)));
        pool.add(new Stories.Line("Gleich", "جمله ", "same as 0"));
        for (long seed = 0; seed < 50; seed++) {
            SentenceDrills.Choice c = SentenceDrills.listening(pool, 0, Lang.FA, seed);
            eq(4, c.options.size(), "4 options");
            eq("جمله ", c.options.get(c.answer), "right answer at its place");
            eq(4, new HashSet<>(c.options).size(), "no same meaning twice");
        }
        SentenceDrills.Choice c = SentenceDrills.listening(pool, 5, Lang.EN, 1);
        for (String o : c.options) ok(Math.abs(o.length() - "sentence xxxxx".length()) <= 2, "close in length: " + o);
        eq(null, SentenceDrills.listening(pool.subList(0, 3), 0, Lang.FA, 1), "pool too small");
        eq(null, SentenceDrills.listening(pool, 99, Lang.FA, 1), "index out of the pool");
        List<Integer> r = SentenceDrills.round(20, 8, 3);
        eq(8, r.size(), "round size");
        eq(8, new HashSet<>(r).size(), "round no repeats");
        eq(5, SentenceDrills.round(5, 8, 3).size(), "round of a small pool");
    }

    static void phrases() throws IOException {
        List<Phrases.Situation> all = Phrases.read(new FileInputStream(A + "phrases.txt"));
        ok(all.size() >= 10, "situations");
        Set<String> names = new HashSet<>();
        for (Phrases.Situation s : all) {
            ok(names.add(s.name), "unique " + s.name);
            ok(s.phrases.size() >= 7, s.name + " phrases");
            ok(s.nameFa.matches(".*[\\u0600-\\u06FF].*"), s.name + " Persian name");
            for (Phrases.Phrase p : s.phrases) {
                ok(p.fa.matches(".*[\\u0600-\\u06FF].*") && !p.de.matches(".*[\\u0600-\\u06FF].*")
                        && !p.en.matches(".*[\\u0600-\\u06FF].*"), "languages in their columns: " + p.de);
                ok(p.de.matches(".*[.?!]$") && p.en.matches(".*[.?!]$"), "sentence ends: " + p.de + " / " + p.en);
            }
        }
        Phrases.Phrase p = all.get(0).phrases.get(0);
        eq(p.de, p.asLine(Lang.DE).text, "as German line");
        eq(p.en, p.asLine(Lang.DE).other, "German line's other is English");
        eq(p.de, p.asLine(Lang.EN).other, "English line's other is German");
        int n = 0;
        for (Phrases.Situation s : all) n += s.phrases.size();
        eq(n, Phrases.lines(all, Lang.EN).size(), "all lines");
    }

    static void letters() throws IOException {
        Letters l = Letters.read(new FileInputStream(A + "letters.txt"));
        ok(l.senders.size() >= 20 && l.kinds.size() >= 15 && l.terms.size() >= 50, "letter lists: " + l.senders.size() + "/"
                + l.kinds.size() + "/" + l.terms.size());
        for (Letters.Entry e : l.kinds) ok(!e.doFa.isEmpty() && !e.doEn.isEmpty(), "what to do: " + e.label);
        for (List<Letters.Entry> list : Arrays.asList(l.senders, l.kinds, l.terms))
            for (Letters.Entry e : list) ok(!e.fa.isEmpty() && !e.en.isEmpty() && e.fa.matches(".*[\\u0600-\\u06FF].*"), "explained: " + e.label);
        String job = "Jobcenter Berlin Mitte\nBerlin, 03.02.2027\nAktenzeichen: 123D45678\n\nEinladung\n\n"
                + "Sehr geehrte Frau Ahmadi,\nbitte kommen Sie am 15.03.2027 um 9:30 Uhr in das Jobcenter, Zimmer 204.\n"
                + "Bitte reichen Sie bis zum 10.03.2027 Ihre Kontoauszüge der letzten drei Monate ein. "
                + "Kommen Sie ohne wichtigen Grund nicht, kann Ihr Bürgergeld gemindert werden (Leistungsminderung).\n"
                + "Geben Sie uns bitte Bescheid, wenn Sie den Termin nicht wahrnehmen können.";
        Letters.Report r = l.analyze(job);
        ok(r.senders.size() == 1 && r.senders.get(0).label.contains("Jobcenter"), "sender Jobcenter");
        ok(r.kinds.stream().anyMatch(e -> e.label.startsWith("Einladung")), "kind invitation");
        eq(Arrays.asList("Jobcenter"), r.senderNames, "sender as written");
        eq(Arrays.asList("Amtsgericht"), l.analyze("Amtsgericht Köln, Beschluss").senderNames, "court as written");
        ok(r.kinds.stream().noneMatch(e -> e.label.contains("bescheid")), "'Bescheid geben' is no decision");
        ok(r.senders.stream().noneMatch(e -> e.label.contains("gericht")), "no court");
        eq(3, r.dates.size(), "dates");
        eq("03.02.2027", r.dates.get(0).date, "letter date");
        eq(Letters.Date.OTHER, r.dates.get(0).kind, "letter date is other");
        eq(Letters.Date.APPOINTMENT, r.dates.get(1).kind, "appointment");
        eq("9:30", r.dates.get(1).time, "appointment time");
        eq(Letters.Date.DEADLINE, r.dates.get(2).kind, "deadline");
        ok(r.hasDeadline(), "has deadline");
        eq(Arrays.asList("Aktenzeichen: 123D45678"), r.references, "reference");
        ok(r.terms.containsKey("Kontoauszüge") && r.terms.containsKey("Bürgergeld"), "terms " + r.terms.keySet());
        String bill = "Stadtwerke München\nMahnung\nRechnungsnummer: 2027-55-118\nDer Betrag von 84,50 € war am 01.12.2026 fällig. "
                + "Bitte überweisen Sie 89,50 EUR bis spätestens 20. Januar 2027 auf das Konto IBAN DE89 3704 0044 0532 0130 00. "
                + "Gegen diesen Bescheid können Sie innerhalb eines Monats nach Zugang Widerspruch einlegen.";
        r = l.analyze(bill);
        eq(Arrays.asList("84,50 €", "89,50 €"), r.amounts, "amounts");
        eq(Arrays.asList("DE89370400440532013000"), r.ibans, "iban");
        eq("20. Januar 2027", r.dates.get(1).date, "month name date");
        eq(Letters.Date.DEADLINE, r.dates.get(1).kind, "deadline with month name");
        eq(Letters.Date.OTHER, r.dates.get(0).kind, "a date that 'was due' is past, no deadline");
        eq(Letters.Date.DEADLINE, l.analyze("Der Betrag ist fällig am 01.12.2026.").dates.get(0).kind, "fällig am is a deadline");
        eq(1, r.periods.size(), "period");
        ok(r.periods.get(0).startsWith("innerhalb eines Monats"), "period text " + r.periods);
        ok(r.kinds.stream().anyMatch(e -> e.label.contains("Mahnung")), "reminder");
        ok(r.kinds.stream().anyMatch(e -> e.label.contains("bescheid")), "'diesen Bescheid' is a decision");
        ok(r.kinds.stream().noneMatch(e -> e.label.equals("\\bRechnung\\b")), "Rechnungsnummer is no invoice");
        ok(l.looksOfficial(job) && l.looksOfficial(bill), "official");
        ok(!l.looksOfficial("Hallo Tom, wie geht es dir? Wir sehen uns am Samstag im Park, ich bringe Kuchen mit. Bis bald, deine Anna!"),
                "a friend's note is not official");
        ok(!l.looksOfficial(null) && l.analyze(null).isEmpty(), "null");
        ok(l.analyze("Der Brief ist an Sie gerichtet.").senders.isEmpty(), "'gerichtet' is no court");
        eq(0, l.analyze("am 31.02.2027 und 40.13.2027").dates.size(), "impossible days left out");
        eq(1, l.analyze("am 29.02.2028").dates.size(), "leap day");
        eq(Letters.Date.OTHER, l.analyze("Bitte zahlen Sie bis morgen. Am 05.05.2027 ist Feiertag.").dates.get(0).kind,
                "'bis' of the sentence before does not count");
        eq("[2027, 3, 5]", Arrays.toString(Letters.ymd("05.03.2027")), "ymd digits");
        eq("[2027, 1, 20]", Arrays.toString(Letters.ymd("20. Januar 2027")), "ymd January");
        eq("[2027, 1, 20]", Arrays.toString(Letters.ymd("20. Jänner 2027")), "ymd Jänner");
        eq("[2027, 3, 2]", Arrays.toString(Letters.ymd("2. März 2027")), "ymd März");
        eq("[2027, 3, 2]", Arrays.toString(Letters.ymd("2. Maerz 2027")), "ymd Maerz");
        eq("[2027, 12, 31]", Arrays.toString(Letters.ymd("31. Dezember 2027")), "ymd December");
        eq("[2027, 4, 1]", Arrays.toString(Letters.ymd("1. april 2027")), "ymd small letter");
        eq(null, Letters.ymd("31. Februar 2027"), "no 31 February");
        eq(null, Letters.ymd("morgen"), "no date");
        for (Letters.Date d : l.analyze(bill).dates) ok(Letters.ymd(d.date) != null, "found dates parse: " + d.date);
        eq(Arrays.asList("Kassenzeichen: 4711 0815"), l.analyze("Kassenzeichen: 4711 0815 bitte bei Zahlung angeben.").references,
                "reference without the words after it");
        eq(Arrays.asList("Az.: S 12 AS 345/26"), l.analyze("Az.: S 12 AS 345/26. Sehr geehrte").references.size() == 1
                ? l.analyze("Az.: S 12 AS 345/26. Sehr geehrte").references : null, "court file number");
        eq("", l.analyze("Termin am 05.05.2027 um 25 Uhr").dates.get(0).time, "no 25 o'clock");
        eq("9:05", l.analyze("Termin am 05.05.2027 um 9.05 Uhr").dates.get(0).time, "9.05 Uhr");
        Letters bad = Letters.parse(Arrays.asList("[term]", "((\tx\ty", "ok\tخوب\tgood"));
        eq(1, bad.terms.size(), "bad pattern left out");
        eq(0, Letters.parse(Arrays.asList("[future]", "x\tب\tc")).terms.size(), "unknown section read as nothing");
        eq(0, Letters.parse(Arrays.asList("[term]", "x\t\tc")).terms.size(), "empty explanation left out");
        // amounts
        eq(Arrays.asList("100 €"), l.analyze("Seite 1 von 2 100 € offen").amounts, "page number is no amount");
        eq(Arrays.asList("1.234,50 €"), l.analyze("Summe 1.234,50 € bitte").amounts, "thousands");
        eq(Arrays.asList("120,00 €"), l.analyze("Betrag EUR 120,00 zahlen").amounts, "EUR before");
        ok(!l.analyze("Betrag 50,- € zahlen").amounts.isEmpty(), "50,- €");
        // deadlines and appointments
        eq(Letters.Date.DEADLINE, l.analyze("Bitte antworten Sie bis Mo. 10.03.2027.").dates.get(0).kind, "abbreviated weekday");
        eq(Letters.Date.DEADLINE, l.analyze("Reichen Sie die Unterlagen bis zum 10.03.2027 ein.").dates.get(0).kind, "bis zum");
        eq(Letters.Date.OTHER, l.analyze("Gesendet am 10.03.2027.").dates.get(0).kind, "sent date");
        Letters.Report t = l.analyze("Sprechzeiten Montag bis Freitag. Ihr Termin: 15.03.2027 um 10:00 Uhr, Zimmer 3.");
        eq(Letters.Date.APPOINTMENT, t.dates.get(0).kind, "office hours with bis do not make a deadline");
        eq("10:00", t.dates.get(0).time, "appointment hour");
        eq("[1985, 5, 12]", Arrays.toString(Letters.ymd(l.analyze("geboren am 12.05.85").dates.get(0).date)), "two-digit year 85");
        eq("[2027, 5, 12]", Arrays.toString(Letters.ymd(l.analyze("am 12.05.27 fällig").dates.get(0).date)), "two-digit year 27");
        eq(Letters.Date.DEADLINE, l.analyze("Bitte zahlen Sie bis 15.03.2027: danach Mahngebühr.").dates.get(0).kind, "a date before a colon");
        eq(Letters.Date.APPOINTMENT, l.analyze("Ihr Termin am 10.03.2027: Bitte bringen Sie den Ausweis.").dates.get(0).kind, "an appointment before a colon");
        eq(Letters.Date.DEADLINE, l.analyze("Fälligkeitsdatum: 15.03.2027").dates.get(0).kind, "Fälligkeitsdatum");
        eq(Letters.Date.DEADLINE, l.analyze("Fälligkeit: 15.03.2027").dates.get(0).kind, "Fälligkeit");
        eq(Letters.Date.DEADLINE, l.analyze("Bitte senden Sie die Anlage 3 bis zum 15.03.2027 zurück.").dates.get(0).kind, "a number before bis is no period");
        eq(Letters.Date.DEADLINE, l.analyze("Bitte zahlen Sie die Miete für März 2027 bis zum 03.03.2027.").dates.get(0).kind, "a year before bis is no period");
        Letters.Report per = l.analyze("Bewilligt für die Zeit vom 01.01.2027 bis einschließlich 30.06.2027.");
        eq(Letters.Date.OTHER, per.dates.get(per.dates.size() - 1).kind, "the end of a period with einschließlich");
        Letters.Report two = l.analyze("Termin: 10.03.2027 - 12.03.2027");
        eq(Letters.Date.APPOINTMENT, two.dates.get(1).kind, "an appointment over two days");
        eq(Letters.Date.OTHER, l.analyze("Bitte zahlen Sie bis Monatsende (siehe Anlage 2). Am 15.03.2027 kommt der Techniker.").dates.get(0).kind,
                "a sentence that ends with a bracket");
        eq(Letters.Date.OTHER, l.analyze("Bitte zahlen Sie bis Monatsende 84,50 €. Am 05.03.2027 kommt der Techniker.").dates.get(0).kind,
                "a sentence that ends with €");
        eq(Letters.Date.DEADLINE, l.analyze("Zahlbar bis einschl. 15.03.2027.").dates.get(0).kind, "einschl. is no sentence end");
        eq(Arrays.asList("Kassenzeichen: 1234567"), l.analyze("Kassenzeichen: 1234567 IBAN DE89 3704 0044 0532 0130 00").references, "reference before an IBAN");
        eq(Arrays.asList("Kundennummer: 123456"), l.analyze("Kundennummer 123456 EUR 84,50").references, "reference before an amount");
        ok(!l.analyze("Zahlungsaufforderung über 120 €").kinds.isEmpty(), "Zahlungsaufforderung");
        ok(!l.analyze("Die Vermieterin teilt mit").senders.isEmpty(), "Vermieterin");
        ok(!l.analyze("Wir laden Sie hiermit zu einem Termin in unserem Jobcenter ein.").kinds.isEmpty(), "a long invitation");
        ok(!l.analyze("Hiermit lehnen wir Ihren Antrag ab").kinds.isEmpty(), "a refusal at the end of the text");
        for (String app : new String[]{"Ihre Rechnung können Sie online einsehen. Laden Sie dazu unsere App herunter und loggen Sie sich mit Ihrer Kundennummer ein.",
                "Laden Sie das Formular auf unserer Internetseite herunter und reichen Sie es bei uns ein.",
                "Laden Sie die Nachweise im Portal hoch, wir sehen sie uns dann ein."})
            ok(l.analyze(app).kinds.stream().noneMatch(e -> e.label.contains("Einladung")), "a download is no invitation: " + app);
        eq(Letters.Date.OTHER, l.analyze("Leistungen werden für die Zeit vom 1. Januar 2027 bis 30. Juni 2027 bewilligt.").dates.get(1).kind,
                "a period with month names");
        eq(Letters.Date.OTHER, l.analyze("Bitte bringen Sie zum Termin die Kontoauszüge vom 01.01.2027 bis 31.03.2027 mit.").dates.get(1).kind,
                "statements for a period are no appointment");
        ok(!l.analyze("Hiermit lehnen wir Ihren Antrag vom 01.02.2027 ab\nBegründung: fehlt").kinds.isEmpty(), "a refusal at a line end");
        eq(Letters.Date.APPOINTMENT, l.analyze("Ihr Termin: Mittwoch, 10.03.2027 bzgl. Ihrer Arbeitsuche um 9:30 Uhr").dates.get(0).kind,
                "an appointment with words between it and its time (shown without a time: better none than a wrong one)");
        eq(Arrays.asList("Kundennummer: 4711 0815"), l.analyze("Kundennummer: 4711 0815 TEL 030 12345678").references, "a reference before TEL");
        ok(l.analyze("Aktenzeichen: S 12 AS 345/26 4711 4711 4711 4711 4711 4711 4711").references.get(0).startsWith("Aktenzeichen: S 12 AS 345/26"),
                "a too long number keeps its start");
        ok(!l.analyze("Aktenzeichen: 2 C 345/26 4711 4711 4711 4711 4711 4711 4711").references.isEmpty(), "a too long number with a digit first");
        String[][] noTime = {{"Bitte bringen Sie den Bescheid vom 01.02.2027 zum Termin am 10.03.2027 um 9 Uhr mit.", "01.02.2027"},
                {"Bezug: Ihr Antrag vom 05.01.2027 auf Bürgergeld; Termin am 10.03.2027 um 9:30 Uhr", "05.01.2027"},
                {"Geburtsdatum 01.01.1990 Termin: Mittwoch, 10.03.2027 um 9:30 Uhr", "01.01.1990"},
                {"Rechnung vom 15.12.2026 für die Reparatur am 10.12.2026 von 8 bis 10 Uhr", "15.12.2026"},
                {"Berlin, 15.12.2026 Öffnungszeiten: Montag bis Freitag 8:00 - 12:00 Uhr", "15.12.2026"}};
        for (String[] nt : noTime)
            for (Letters.Date d : l.analyze(nt[0]).dates)
                if (d.date.equals(nt[1])) {
                    eq("", d.time, "no other date's time: " + nt[0]);
                    eq(Letters.Date.OTHER, d.kind, "still other: " + nt[0]);
                }
        Letters.Report later = l.analyze("Bitte bringen Sie den Bescheid vom 01.02.2027 zum Termin am 10.03.2027 um 9 Uhr mit.");
        eq("9:00", later.dates.get(1).time, "the appointment keeps its time");
        eq("", l.analyze("Zahlbar bis 31.01.2027 ohne Abzug; Servicezeiten Mo-Fr 8 Uhr").dates.get(0).time, "service hours are no time");
        for (String sent : new String[]{"Die Frist gilt auch für Rechtsmittel. Ihr Antrag vom 10.03.2027 wird geprüft.",
                "Fällig wird ein Drittel. Bescheid vom 10.03.2027", "Ihr Termin ist im Hotel. Am 10.03.2027 erhalten Sie den Bescheid."})
            eq(Letters.Date.OTHER, l.analyze(sent).dates.get(0).kind, "a word ending in -tel ends a sentence: " + sent);
        ok(!l.analyze("Bitte reichen Sie die Unterlagen, die Sie noch nicht vorgelegt haben, bis zum 31.03.2027 ein.").kinds.isEmpty(), "a relative clause with Sie");
        ok(l.analyze("Wir laden Sie zu dem Termin, den Sie telefonisch vereinbart haben, ein.").kinds.stream().anyMatch(e -> e.label.contains("Einladung")),
                "an invitation with a relative clause");
        ok(l.analyze("Laden Sie im Portal bitte ein\naktuelles biometrisches Foto hoch.").kinds.stream().noneMatch(e -> e.label.contains("Einladung")),
                "ein at a line end before a small word");
        ok(l.analyze("Lehnen Sie eine zumutbare Arbeit ohne wichtigen Grund ab, kann Ihr Bürgergeld gemindert werden.").kinds.stream()
                .noneMatch(e -> e.label.contains("Ablehnung")), "lehnen Sie is a condition, no refusal");
        for (String multi : new String[]{"Ihr Termin findet vom 10.03.2027 bis 12.03.2027 statt.",
                "Wir laden Sie zu einem Bewerbungstraining vom 01.04.2027 bis 05.04.2027 ein.", "Termin: Mo., 10.03.2027 bis Mi., 12.03.2027"})
            eq(Letters.Date.APPOINTMENT, l.analyze(multi).dates.get(1).kind, "an appointment over days: " + multi);
        eq(Letters.Date.DEADLINE, l.analyze("Frist: 1. März bis 15. März 2027").dates.get(0).kind, "a deadline given as a period");
        String[][] times = {{"Ihr Termin am 10.03.2027 ab 9 Uhr im Jobcenter.", "9:00"},
                {"Wir laden Sie am 10.03.2027 von 9:00 Uhr bis 11:00 Uhr ein.", "9:00"},
                {"Termin am 10.03.2027 um 9:30 Uhr - 10:00 Uhr.", "9:30"},
                {"Termin: Mittwoch, 10.03.2027, 9:00 - 10:00 Uhr", "9:00"},
                {"Termin am 10.03.2027, Beginn 9:00 Uhr bis ca. 12:00 Uhr", "9:00"},
                {"Ihr Termin: 10.03.2027 um 9:00 bis voraussichtlich 11:00 Uhr", "9:00"},
                {"Arzttermin: 10.03.2027 - 9:30 Uhr", "9:30"},
                {"Mittwoch, 10.03.2027 um 9:00 Uhr - Raum 2.14", "9:00"},
                {"Bitte reichen Sie die Unterlagen spätestens am 31.03.2027 bis 12:00 Uhr ein.", "12:00"},
                {"Ihr Termin: 10.03.2027; Uhrzeit: 9:30 Uhr", "9:30"},
                {"Termin am 10.03.2027 (statt 03.03.2027) um 9 Uhr", ""},
                {"Hauptverhandlung am 10.03.2027 von 9.00 Uhr an im Saal 101.", "9:00"},

                {"zwischen 8 und 12 Uhr am 10.03.2027", ""}};
        for (String[] tt : times) eq(tt[1], l.analyze(tt[0]).dates.get(0).time, "time: " + tt[0]);
        eq(Letters.Date.APPOINTMENT, l.analyze("Mittwoch, 10.03.2027 um 9:00 Uhr - Raum 2.14").dates.get(0).kind, "a time makes an appointment");
        Letters.Report course = l.analyze("Der Kurs findet vom 01.04.2027 bis 05.04.2027 jeweils von 8:30 Uhr bis 15:00 Uhr statt.");
        eq(Letters.Date.APPOINTMENT, course.dates.get(1).kind, "a course over days");
        eq("8:30", course.dates.get(1).time, "a course's daily time");
        String[] notThisTime = {"Für Rückfragen zu unserem Schreiben vom 01.03.2027 sind wir montags bis freitags von 8 bis 16 Uhr erreichbar.",
                "Bei Fragen zu Ihrem Bescheid vom 01.03.2027 erreichen Sie uns telefonisch Mo. bis Fr. 8 - 12 Uhr.",
                "Datum: 01.03.2027 Telefon: 030 123 (Mo.–Fr. 8–12 Uhr)",
                "Ihr Termin am 10.03.2027; bitte rufen Sie uns bei Verhinderung von 8 bis 12 Uhr an.",
                "Bitte zahlen Sie den Betrag bis zum 15.03.2027; Rückfragen Mo–Fr 8–16 Uhr",
                "Zu Ihrem Antrag vom 05.01.2027 haben Sie bis zum 15.03.2027, 12 Uhr, Gelegenheit zur Stellungnahme.",
                "Wir haben Ihren Widerspruch vom 05.01.2027 erhalten und bitten Sie, bis 15.03.2027 um 12 Uhr fehlende Unterlagen vorzulegen.",
                "1. Termin: 10.03.2027 (2. Termin: 17.03.2027, 14 Uhr)",
                "Termin: 10.03.2027, Raum 3 - 9:30 Uhr", "Behandlungstermin 10.03.2027, Zimmer 12 – 10 Uhr",
                "Termin am 10.03.2027 in Raum 1.05 – 10:00 Uhr"};
        for (String nt : notThisTime) {
            Letters.Date first = l.analyze(nt).dates.get(0);
            eq("", first.time, "no time that is not the date's: " + nt);
        }
        eq("12:00", l.analyze("Zu Ihrem Antrag vom 05.01.2027 haben Sie bis zum 15.03.2027, 12 Uhr, Gelegenheit zur Stellungnahme.").dates.get(1).time,
                "the deadline keeps its hour");
        eq(Letters.Date.OTHER, l.analyze("Zu Ihrem Antrag vom 05.01.2027 reichen Sie bitte bis 15.03.2027, 12:00 Uhr, die Kontoauszüge ein.").dates.get(0).kind,
                "the application's date stays a date");
        for (String fr : new String[]{"Die Einspruchsfrist läuft vom 01.03.2027 bis 01.04.2027.", "Die Unterlagen sind einzureichen vom 01.03.2027 bis 15.03.2027."}) {
            Letters.Report pr = l.analyze(fr);
            eq(Letters.Date.DEADLINE, pr.dates.get(pr.dates.size() - 1).kind, "a deadline period's end: " + fr);
        }
        for (String le : new String[]{"Wir laden Sie zu einem Gespräch ein\nBitte bringen Sie den Ausweis mit.",
                "Wir lehnen die Kostenübernahme ab\nGegen diesen Bescheid können Sie Widerspruch einlegen.",
                "Hiermit lehnen wir Ihren Antrag ab\nRechtsbehelfsbelehrung"})
            ok(!l.analyze(le).kinds.isEmpty(), "a line end before a new sentence: " + le);
        ok(l.analyze("Bitte lehnen Sie das Angebot nicht ab.").kinds.stream().noneMatch(e -> e.label.contains("Ablehnung")), "bitte lehnen Sie … nicht ab");
        String[] appts = {"Bitte kommen Sie am 12.03.2027 zum vereinbarten Gespräch um 9 Uhr.",
                "Wir bitten Sie, am 12.03.2027 im Jobcenter um 9:30 Uhr vorzusprechen.",
                "Die Verhandlung findet am 12.03.2027, Saal 2.14, um 10:30 Uhr statt.",
                "Die Ablesung der Heizkostenverteiler erfolgt am 12.03.2027 in der Zeit von 8:00 bis 12:00 Uhr.",
                "Am 12.03.2027 wird zwischen 8 und 14 Uhr das Wasser abgestellt.", "Wir erwarten Sie am 12.03.2027 bereits um 8:45 Uhr.",
                "Integrationskurs ab 01.04.2027, montags bis freitags 8:30 Uhr",
                "Die Maßnahme findet vom 01.04.2027 bis 30.06.2027 statt, jeweils von 8:00 bis 12:00 Uhr.",
                "Kurs vom 01.04.2027 bis 30.06.2027, Beginn: 8:30 Uhr", "Seminar vom 12.03.2027 bis 14.03.2027 jeweils 8:30 Uhr"};
        for (String ap2 : appts)
            for (Letters.Date d : l.analyze(ap2).dates) eq(Letters.Date.APPOINTMENT, d.kind, "an appointment with its time further on: " + ap2 + " " + d.date);
        eq("9:30", l.analyze("Ihr Termin am 12.03.2027 (Donnerstag) um 9:30 Uhr").dates.get(0).time, "a weekday in brackets");
        String[] plainDates = {"Sie haben den mit Schreiben vom 20.11.2026 vereinbarten Termin um 9:00 Uhr ohne wichtigen Grund nicht wahrgenommen.",
                "Mit Schreiben vom 01.12.2026 wurden Sie für den heutigen Tag um 9:00 Uhr eingeladen.",
                "Sie sind der Einladung vom 01.12.2026 zum Gespräch um 9:00 Uhr nicht gefolgt.",
                "Bescheid vom 01.12.2026 Bitte melden Sie sich um 8 Uhr an der Information.",
                "Ihr Antrag vom 01.12.2026 ist am Montag um 10:15 Uhr bei uns eingegangen.",
                "Ihr Mietvertrag vom 01.03.2020; die Wohnungsübergabe findet um 10 Uhr statt.",
                "Ihr Kind Max, geboren am 03.05.2020, wird zur Schuleingangsuntersuchung am Montag um 9 Uhr eingeladen.",
                "Herr Max Mustermann, geb. 01.01.1990, Termin: morgen 9:30 Uhr",
                "Berlin, 15.12.2026 Sehr geehrter Herr Ali, bitte kommen Sie um 9 Uhr.",
                "Kündigung zum 31.03.2027 - Die Schlüsselübergabe erfolgt am selben Tag um 10 Uhr.",
                "Rechnungsdatum 01.12.2026 Lieferzeit 10 Uhr", "Tattag: 12.11.2026 Tatzeit: 14:35 Uhr",
                "Ab dem 05.01.2027 ist unser Büro montags bis freitags von 8 bis 12 Uhr geöffnet.",
                "Ab dem 01.02.2027 ändern sich unsere Sprechstunden: montags 8 bis 12 Uhr.",
                "Ab 05.01.2027 erreichen Sie uns Mo-Fr von 8 bis 16 Uhr.", "Ab dem 04.01.2027 sind wir wieder ab 8 Uhr für Sie da.",
                "Die Kasse ist vom 23.12.2026 bis 02.01.2027 geschlossen, danach wieder ab 8 Uhr geöffnet.",
                "Am 24.12.2026 und 31.12.2026 schließen wir bereits um 12 Uhr.",
                "Ihre Nachricht vom 10.12.2026 (Donnerstag) 14:32 Uhr"};
        for (String pl : plainDates)
            for (Letters.Date d : l.analyze(pl).dates)
                ok(d.kind != Letters.Date.APPOINTMENT || d.date.equals("12.03.2027"), "a plain date is no appointment: " + pl + " " + d.date);
        eq("9:00", l.analyze("Ihr Termin zum 10.03.2027 um 9 Uhr").dates.get(0).time, "Termin zum keeps its time");
        String[][] withTime = {{"Termindatum: 10.03.2027 Uhrzeit: 09:00 Uhr", "9:00"}, {"Prüfungsdatum: 10.03.2027 um 9:00 Uhr", "9:00"},
                {"Verhandlungsdatum: 10.03.2027, 10:00 Uhr, Saal 12", "10:00"},
                {"Bitte kommen Sie zum 10.03.2027 um 9:00 Uhr in unser Büro.", "9:00"},
                {"Die Wohnungsübergabe erfolgt zum 31.03.2027 um 10 Uhr.", "10:00"},
                {"Der Lehrgang findet vom 10.03.2027, 9:00 Uhr, bis 14.03.2027, 16:00 Uhr statt.", "9:00"}};
        for (String[] wt : withTime) {
            Letters.Date d0 = l.analyze(wt[0]).dates.get(0);
            eq(Letters.Date.APPOINTMENT, d0.kind, "an appointment: " + wt[0]);
            eq(wt[1], d0.time, "its time: " + wt[0]);
        }
        for (String ap3 : new String[]{"Bitte melden Sie sich am 10.03.2027 im Jobcenter, Raum 2.14, um 9:30 Uhr.",
                "Am 10.03.2027 werden die Rauchmelder in Ihrer Wohnung zwischen 8 und 12 Uhr gewartet.",
                "Die Anhörung am 10.03.2027 im Amtsgericht wird um 9 Uhr eröffnet.",
                "Anschließend findet am 10.03.2027 in Raum 2 um 9 Uhr ein Gespräch statt.",
                "Um Ihre Ziele zu erreichen, nehmen Sie am 10.03.2027 im Raum 3 um 9 Uhr an der Maßnahme teil.",
                "Sehr geehrter Herr Ali, am 10.03.2027 findet in Raum 3 um 9 Uhr Ihr Beratungsgespräch statt."})
            eq(Letters.Date.APPOINTMENT, l.analyze(ap3).dates.get(0).kind, "an appointment with words between: " + ap3);
        // review 9: two salutations, event dates, "zum" with a deadline hour or midnight, weekly hours, a period's end
        eq(Letters.Date.APPOINTMENT, l.analyze("Sehr geehrte Frau Ali, sehr geehrter Herr Ali, am 10.03.2027 findet um 9 Uhr Ihr Termin statt.").dates.get(0).kind, "two salutations");
        eq(Letters.Date.APPOINTMENT, l.analyze("Sehr geehrte Frau Ali, sehr geehrter Herr Ali, Ihr Termin ist am 10.03.2027.").dates.get(0).kind, "two salutations, a Termin");
        eq(Letters.Date.DEADLINE, l.analyze("Sehr geehrte Frau Ali, sehr geehrter Herr Ali, bitte zahlen Sie bis 10.03.2027.").dates.get(0).kind, "two salutations, a deadline");
        eq(Letters.Date.DEADLINE, l.analyze("Sehr geehrter Herr Ali bitte zahlen Sie bis 10.03.2027 den Betrag.").dates.get(0).kind, "a salutation without its comma");
        eq(Letters.Date.APPOINTMENT, l.analyze("Sehr geehrte Damen und Herren Ihr Termin am 10.03.2027 im Jobcenter.").dates.get(0).kind, "Damen und Herren without a comma");
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 300; i++) many.append(i % 7 == 0 ? "Sehr geehrte Frau A, sehr geehrter Herr B, " : "am 10.03.2027 um 9 Uhr Termin. ");
        l.analyze(many.toString());
        String[] notAppointment = {"Bestelldatum: 01.12.2026, 14:32 Uhr", "Auftragsdatum: 01.12.2026 14:32 Uhr",
                "Behandlungsdatum: 01.12.2026, 10:30 Uhr", "Aufnahmedatum: 01.12.2026 um 08:15 Uhr", "Zustellungsdatum: 01.12.2026, 10:30 Uhr",
                "Die Anmeldung muss zum 15.01.2027 bis 12 Uhr vorliegen.", "Bitte räumen Sie die Wohnung zum 31.03.2027 bis 10 Uhr.",
                "Die Wohnung ist zum 31.03.2027 bis 12 Uhr geräumt zu übergeben.",
                "Der Versicherungsschutz beginnt zum 01.04.2027, 0:00 Uhr.", "Der Vertrag beginnt zum 01.04.2027 um 0 Uhr.",
                "Der Stromliefervertrag beginnt zum 01.04.2027 um 0:00 Uhr.", "Das Mietverhältnis beginnt zum 01.04.2027, 12:00 Uhr.",
                "Ab dem 04.01.2027 können Sie wieder montags bis freitags von 8 bis 16 Uhr zu uns kommen.",
                "Am 24.12.2026 und am 31.12.2026 können Sie nur von 8 bis 12 Uhr zu uns kommen.",
                "Ab dem 01.02.2027 können Sie sich montags bis freitags zwischen 9 und 12 Uhr in der Eingangszone melden.",
                "Ab dem 01.01.2027 melden Sie Störungen bitte montags bis freitags von 7 bis 18 Uhr unter 0800 123456.",
                "Ab dem 01.01.2027 können Sie Ihre Ansprechpartnerin ohne Termin montags von 8 bis 12 Uhr erreichen."};
        for (String na : notAppointment)
            for (Letters.Date d : l.analyze(na).dates) {
                ok(d.kind != Letters.Date.APPOINTMENT, "no appointment: " + na + " " + d.date);
                ok(d.time.isEmpty() || d.kind == Letters.Date.DEADLINE, "no time: " + na + " " + d.date);
            }
        Letters.Report lg = l.analyze("Der Lehrgang findet vom 10.03.2027, 9:00 Uhr, bis 14.03.2027, 16:00 Uhr statt.");
        eq(Letters.Date.APPOINTMENT, lg.dates.get(1).kind, "a period's end after the first day's time");
        eq("", lg.dates.get(1).time, "the end's time is when it ends, not when to come");
        // review 10: a deadline before the appointment is no period's end; "zum" with a time; -datum stems; hours after the time
        for (String dl2 : new String[]{"Bitte bestätigen Sie Ihren Termin am 20.03.2027 um 10:00 Uhr bis zum 15.03.2027.",
                "Bitte sagen Sie den Termin am 20.03.2027 um 9 Uhr bis zum 18.03.2027 ab, falls Sie verhindert sind.",
                "Bitte melden Sie sich für den Kurs am 20.03.2027 um 9 Uhr bis 15.03.2027 an."}) {
            Letters.Report rr = l.analyze(dl2);
            eq(Letters.Date.APPOINTMENT, rr.dates.get(0).kind, "the appointment: " + dl2);
            eq(Letters.Date.DEADLINE, rr.dates.get(1).kind, "the deadline before it: " + dl2);
        }
        String[][] zumTimes = {{"Bitte finden Sie sich zum 10.03.2027 um 9 Uhr in Zimmer 12 ein.", "9:00"},
                {"Wir bitten Sie, sich zum 10.03.2027 um 9:00 Uhr in Zimmer 12 einzufinden.", "9:00"},
                {"Bitte stellen Sie sich zum 10.03.2027 um 9 Uhr bei Frau Meyer vor.", "9:00"},
                {"Sie sind zum 10.03.2027 um 9:00 Uhr in unser Büro geladen.", "9:00"},
                {"Der Umzug erfolgt zum 31.03.2027 um 8 Uhr.", "8:00"},
                {"Startdatum: 10.03.2027, 8:30 Uhr", "8:30"}, {"Ihr Kurs: Startdatum 10.03.2027 um 8:30 Uhr", "8:30"},
                {"Abholdatum: 10.03.2027, 10:00 Uhr", "10:00"}, {"Prüfdatum: 10.03.2027 um 9 Uhr", "9:00"},
                {"Kursstartdatum: 10.03.2027 um 9 Uhr", "9:00"}, {"Ihr Termin: Vorstellungsgesprächsdatum 10.03.2027 um 9 Uhr", "9:00"}};
        for (String[] zt : zumTimes) {
            Letters.Date d0 = l.analyze(zt[0]).dates.get(0);
            eq(Letters.Date.APPOINTMENT, d0.kind, "an appointment: " + zt[0]);
            eq(zt[1], d0.time, "its time: " + zt[0]);
        }
        eq(Letters.Date.OTHER, l.analyze("Kündigung zum 31.03.2027 um 12 Uhr").dates.get(0).kind, "a notice's date");
        for (String ap4 : new String[]{"Ihr Praktikum beginnt am 01.04.2027 und findet montags bis freitags von 8 bis 16 Uhr statt.",
                "Am 10.03.2027 findet in Raum 3 um 9 Uhr Ihr Beratungsgespräch statt; Sie erreichen uns unter 0800.",
                "Ihre Maßnahme beginnt am 01.04.2027 im Bildungszentrum um 8 Uhr, das Sie mit der Linie 5 erreichen.",
                "Der Strom wird am 10.03.2027 nur von 9 bis 11 Uhr abgeschaltet."})
            eq(Letters.Date.APPOINTMENT, l.analyze(ap4).dates.get(0).kind, "still an appointment: " + ap4);
        Letters.Report perNoYear = l.analyze("Die Maßnahme findet vom 10.03. bis 14.03.2027 statt.");
        eq(Letters.Date.APPOINTMENT, perNoYear.dates.get(perNoYear.dates.size() - 1).kind, "a period without the start's year");
        // review 11: New Year periods, zum deadlines, validity words, hours after the time, "können Sie", weekly hours
        for (String ny : new String[]{"Bewilligungszeitraum vom 01.12. bis 31.05.2027.", "Ihr Bewilligungszeitraum: 1. Dezember bis 31. Mai 2027.",
                "Der Kurs findet vom 28.12. bis 08.01.2027 statt.", "Die Maßnahme läuft vom 15.11. bis 15.02.2027, jeweils von 8 bis 12 Uhr.",
                "Schulferien vom 23.12. bis 06.01.2027.", "vom 00.13. bis 01.03.2027",
                "Der Betrag ist zum 15.03.2027 um 12 Uhr fällig.", "Ihre Wohnung ist zum 31.03.2027 um 12 Uhr zu räumen.",
                "Die Unterlagen müssen zum 15.03.2027, 12:00 Uhr, bei uns vorliegen.", "Bitte reichen Sie die Unterlagen zum 15.03.2027, 12 Uhr ein.",
                "Die Zahlung wird zum 15.03.2027 um 10 Uhr abgebucht."})
            for (Letters.Date d : l.analyze(ny).dates)
                ok(d.kind != Letters.Date.DEADLINE || ny.matches(".*(fällig|räumen|vorliegen|reichen).*"), "no false deadline: " + ny + " " + d.date);
        for (String za : new String[]{"Der Betrag ist zum 15.03.2027 um 12 Uhr fällig.", "Ihre Wohnung ist zum 31.03.2027 um 12 Uhr zu räumen.",
                "Die Unterlagen müssen zum 15.03.2027, 12:00 Uhr, bei uns vorliegen.", "Bitte reichen Sie die Unterlagen zum 15.03.2027, 12 Uhr ein.",
                "Die Zahlung wird zum 15.03.2027 um 10 Uhr abgebucht.", "Lastschrifteinzugsdatum: 01.04.2027 um 10 Uhr",
                "Leistungsbeginndatum 01.04.2027, Beginn 8 Uhr",
                "Am 10.03.2027 ist unser Büro wegen eines Seminars nur von 8 bis 12 Uhr geöffnet.",
                "Am 10.03.2027 ist unser Büro nur von 8 bis 12 Uhr geöffnet; Termine entfallen.",
                "Wegen Wartungsarbeiten ist das Kundenportal am 10.03.2027 in der Zeit von 8 bis 12 Uhr nicht erreichbar.",
                "Am 24.12.2026 findet keine Beratung statt, das Büro ist nur von 9 bis 12 Uhr geöffnet.",
                "Ab Montag, den 04.01.2027, vergeben wir Termine montags bis freitags von 8 bis 16 Uhr.",
                "Am 04.01.2027 eröffnet unser neues Büro, Termine montags bis freitags von 8 bis 16 Uhr."})
            ok(l.analyze(za).dates.get(0).kind != Letters.Date.APPOINTMENT, "no false appointment: " + za);
        String[][] keep = {{"Bitte kommen Sie zum 10.03.2027, Beginn 9 Uhr, in unser Büro.", "9:00"},
                {"Die Wohnungsübergabe erfolgt zum 31.03.2027 um 10 Uhr, da das Mietverhältnis endet.", "10:00"},
                {"Bitte kommen Sie zum 10.03.2027 um 9 Uhr zur Beratung über Ihre Krankenversicherung.", "9:00"},
                {"Bitte kommen Sie zum 10.03.2027 um 9 Uhr zur Vertragsunterzeichnung.", "9:00"},
                {"Im Rahmen Ihres Arbeitsvertrags bitten wir Sie, zum 10.03.2027 um 9 Uhr zu kommen.", "9:00"},
                {"Bitte melden Sie sich zum 10.03.2027 um 9 Uhr, damit Ihre Leistung weiter gilt.", "9:00"},
                {"Zur Besichtigung am 10.03.2027 können Sie ab 9 Uhr kommen.", ""},
                {"Die Maßnahme läuft vom 15.11. bis 15.02.2027, jeweils von 8 bis 12 Uhr.", "8:00"}};
        for (String[] kp : keep) {
            Letters.Report kr = l.analyze(kp[0]);
            Letters.Date d0 = kr.dates.get(kr.dates.size() - 1);
            eq(Letters.Date.APPOINTMENT, d0.kind, "keeps the appointment: " + kp[0]);
            eq(kp[1], d0.time, "keeps its time: " + kp[0]);
        }
        eq(Letters.Date.APPOINTMENT, l.analyze("Am 10.03.2027 können Sie um 9 Uhr an der Anhörung teilnehmen.").dates.get(0).kind, "können Sie with an event");
        // review 12: each date judged by its own clause: a deadline, then a fact, then office hours, then an appointment
        String A = "A", D = "D", O = "O";
        String[][] clauses = {
                {"Die Wohnung ist zum 31.03.2027 bis 12 Uhr geräumt zu übergeben.", D, "12:00"},
                {"Bitte räumen Sie die Wohnung zum 31.03.2027 bis 10 Uhr.", D, "10:00"},
                {"Die Anmeldung muss zum 15.01.2027 bis 12 Uhr vorliegen.", D, "12:00"},
                {"Der Betrag ist am 15.03.2027 um 12 Uhr fällig.", D, "12:00"}, {"Die Miete ist am 03.04.2027 fällig.", D, ""},
                {"Die Kursgebühr ist zum 15.03.2027 um 12 Uhr fällig.", D, "12:00"},
                {"Die Miete ist zum 01.04.2027 um 12 Uhr zu zahlen, bei Fragen kommen Sie zu uns.", D, "12:00"},
                {"Bitte zahlen Sie den Betrag zum 15.03.2027 um 12 Uhr, damit wir den Termin nicht absagen müssen.", D, "12:00"},
                {"Der Betrag von 84,50 € war am 01.12.2026 fällig.", O, ""},
                {"Die Zahlung wird am 15.03.2027 um 10 Uhr abgebucht.", O, ""}, {"Wir haben Ihre E-Mail am 10.03.2027 um 9:12 Uhr erhalten.", O, ""},
                {"Der Unfall ereignete sich am 10.12.2026 gegen 17 Uhr.", O, ""}, {"Sie wurden am 10.12.2026 um 14:30 Uhr geblitzt.", O, ""},
                {"Die Kontrolle erfolgte am 10.12.2026 um 14:30 Uhr.", O, ""}, {"Tatzeit: 10.12.2026, 14:30 Uhr", O, ""},
                {"Am 24.12.2026 können Sie von 9 bis 12 Uhr zu uns kommen, danach ist das Büro geschlossen.", O, ""},
                {"Die Beratung findet ab dem 04.01.2027 montags von 8 bis 12 Uhr statt.", O, ""},
                {"Am 24.12.2026 nehmen alle Mitarbeiter an einer Schulung teil, das Bürgerbüro ist von 8 bis 10 Uhr besetzt.", O, ""},
                {"Bitte bestätigen Sie den Termin am 20.03. um 10 Uhr bis zum 15.03.2027.", D, ""},
                {"Die Unterlagen zum Kurs am 20.03. bis 15.03.2027 einreichen.", D, ""},
                {"Bitte sprechen Sie zum 10.03.2027 um 9 Uhr in Zimmer 12 vor.", A, "9:00"},
                {"Wir erwarten Sie zum 10.03.2027 um 9 Uhr in Zimmer 12.", A, "9:00"},
                {"Sie werden zum 10.03.2027 um 9 Uhr vorgeladen.", A, "9:00"},
                {"Die Mitgliederversammlung findet zum 12.03.2027 um 19 Uhr statt.", A, "19:00"},
                {"Der Handwerker kommt zum 12.03.2027 zwischen 8 und 12 Uhr.", A, "8:00"},
                {"Bitte seien Sie zum 12.03.2027 um 9 Uhr anwesend.", A, "9:00"},
                {"Bitte bringen Sie Ihr Kind zum 10.03.2027 um 8 Uhr in die Kita.", A, "8:00"},
                {"Ihre Anhörung am 10.03.2027 beginnt um 9 Uhr, Fragen können Sie vorab stellen.", A, ""},
                {"Termin: Montag, 10.03.2027 von 9 Uhr bis Mittwoch, 12.03.2027", A, ""},
                {"Seminar: 10.03.2027 von 9 Uhr bis 12.03.2027 16 Uhr", A, ""},
                // review 13
                {"Bitte reichen Sie die Unterlagen zum 15.03.2027 ein.", D, ""}, {"Bitte legen Sie die Kontoauszüge zum 15.03.2027 vor.", D, ""},
                {"Zu Ihrem Termin am 10.03.2027 um 9 Uhr sind folgende Unterlagen vorzulegen: Pass, Mietvertrag.", A, "9:00"},
                {"Der Gerichtsvollzieher kommt am 12.03.2027 um 9 Uhr, um die Wohnung zu räumen.", A, "9:00"},
                {"Bitte erscheinen Sie am 10.03.2027 um 9 Uhr, um Ihre Unterlagen einzureichen.", A, "9:00"},
                {"Bitte kommen Sie am 10.03.2027 um 9 Uhr und reichen Sie dort die Unterlagen ein.", A, "9:00"},
                {"Die Rechnung vom 01.12.2026 ist sofort fällig.", O, ""}, {"Ab dem 01.04.2027 ist ein monatlicher Abschlag von 85 € zu zahlen.", O, ""},
                {"Gemäß Bescheid vom 10.12.2026 ist der Betrag sofort zu zahlen.", O, ""}, {"Seit dem 01.01.2027 ist der Beitrag monatlich zu zahlen.", O, ""},
                {"Der Strom ist am 10.03.2027 bis 14 Uhr abgeschaltet.", O, ""}, {"Die Straße ist am 10.03.2027 bis 16 Uhr gesperrt.", O, ""},
                {"Die Kita betreut Ihr Kind am 23.12.2026 bis 12 Uhr.", O, ""},
                {"Ihr Antrag wurde bewilligt; die erste Rate ist am 15.01.2027 fällig.", D, ""},
                {"Wie bereits mitgeteilt wurde, ist der Restbetrag am 15.01.2027 fällig.", D, ""},
                {"Nachdem wir Ihren Antrag erhalten haben, findet am 10.03.2027 um 9 Uhr das Gespräch statt.", A, "9:00"},
                {"Da Ihr Ausweis abgelaufen war, kommen Sie bitte am 10.03.2027 um 9 Uhr zu uns.", A, "9:00"},
                {"Ihren elektronischen Aufenthaltstitel erhalten Sie am 10.03.2027 um 10 Uhr in Zimmer 3.", A, "10:00"},
                {"Die Schlüssel sind zum 31.03.2027 zurückzugeben.", D, ""}, {"Die Wohnung muss zum 31.03.2027 besenrein übergeben werden.", D, ""},
                {"Die Anmeldung zum Kurs ist zum 15.03.2027, 12 Uhr, abzuschließen.", D, "12:00"},
                {"Wir erwarten Ihre Zahlung zum 15.03.2027.", D, ""},
                {"Die Kündigung Ihres Kurses wird zum 31.03.2027 um 12 Uhr wirksam.", O, ""},
                {"Am 10.03.2027 findet Ihr Termin statt.", A, ""}, {"Ihr Seminar findet am 10.03.2027 statt.", A, ""},
                {"Am 10.03.2027 findet in Raum 3 um 9 Uhr Ihr Beratungsgespräch statt, bei Fragen rufen Sie uns an.", A, ""},
                {"Am 24.12.2026 kommen Sie bitte nur von 9 bis 12 Uhr, da wir danach geschlossen haben.", O, ""},
                {"Am 24.12.2026 findet die Beratung nur von 9 bis 12 Uhr statt, danach ist das Büro geschlossen.", O, ""},
                {"Die Unterlagen hätten bis zum 01.12.2026 vorliegen müssen.", O, ""}, {"Die Zahlung war fällig am 01.12.2026.", O, ""},
                {"Bitte teilen Sie uns Ihren Zählerstand zum 31.12.2026 bis 15.01.2027 mit.", D, ""},
                {"Der Betrag ist bis spätestens 15.03.2027 zu zahlen, sonst kommt der Gerichtsvollzieher am 20.03.2027 um 9 Uhr.", A, "9:00"},
                {"Ihr Kind ist am 23.12.2026 spätestens um 12 Uhr abzuholen.", D, "12:00"},
                // review 14
                {"Wir bitten Sie, am 10.03.2027 um 9 Uhr im Jobcenter vorbeizukommen.", A, "9:00"},
                {"Sie müssen am 10.03.2027 um 9 Uhr persönlich anwesend sein.", A, "9:00"},
                {"Bitte legen Sie am 10.03.2027 um 9 Uhr Ihren Ausweis vor.", A, "9:00"},
                {"Am 10.03.2027 müssen Sie nicht persönlich anwesend sein.", O, ""},
                {"Am 15.03.2027 werden Verzugszinsen in Höhe von 5 % berechnet.", O, ""},
                {"Die Untersuchungsgebühr ist am 15.03.2027 fällig.", D, ""}, {"Die Gerichtskosten für die Verhandlung sind zum 15.03.2027 zu zahlen.", D, ""},
                {"Die Frist wurde bis zum 31.03.2027 verlängert.", D, ""}, {"Ihr Antrag wurde bewilligt und die erste Rate ist am 15.01.2027 fällig.", D, ""},
                {"Die Unterlagen sind am 15.03.2027, einem Montag, einzureichen.", D, ""},
                {"Die Unterlagen sind am 15.03.2027 bis 12 Uhr, persönlich oder per Post, einzureichen.", D, "12:00"},
                {"Bitte reichen Sie die Unterlagen am 15.03.2027, spätestens um 12 Uhr, ein.", D, "12:00"},
                {"Am 10.03.2027 erhalten Sie die Ergebnisse der Prüfung.", O, ""}, {"Am 05.03.2027 bekommen Sie Ihren Termin per Post.", O, ""},
                {"Die Bescheide vom 01.12.2026, 05.12.2026 und 10.12.2026 sind vorzulegen.", O, ""},
                {"Falls Sie bis heute nicht gezahlt haben, kommt der Gerichtsvollzieher am 20.03.2027 um 9 Uhr.", A, "9:00"},
                {"Der Termin am 10.03.2027 um 9 Uhr wird abgesagt.", O, ""}, {"Die Sprechstunde am 10.03.2027 um 9 Uhr fällt aus.", O, ""},
                {"Zahlungstermin: 15.03.2027", D, ""}, {"Am 15.03.2027 endet die Widerspruchsfrist.", D, ""},
                {"Die Anmeldung zum Kurs muss zum 15.03.2027 um 12 Uhr erfolgt sein.", D, "12:00"},
                {"Ihre Unterlagen sind am 01.12.2026 bei uns eingegangen, Ihr Termin ist am 10.03.2027 um 9 Uhr.", A, "9:00"},
                {"Die Kurse finden am 10.03.2027 und 17.03.2027 statt.", A, ""},
                {"Am 24.12.2026 kommen Sie zu uns von 9 bis 12 Uhr, bitte beachten Sie die geänderten Öffnungszeiten.", O, ""},
                // review 15: a comma or "und" inside one clause, finite "called off" only, more frames and participles
                {"Ihr Termin beim Jobcenter, Zimmer 214, am 10.03.2027.", A, ""},
                {"Die Verhandlung wird vertagt und am 10.03.2027 fortgesetzt.", A, ""},
                {"Ihre Frist zur Stellungnahme, gemäß § 24 SGB X, läuft am 15.03.2027 ab.", D, ""},
                {"Zahlen Sie bitte den Betrag von 1.234,56 €, zuzüglich Mahngebühren, am 15.03.2027.", D, ""},
                {"Bitte reichen Sie die Lohnabrechnungen, Kontoauszüge und Mietverträge am 15.03.2027 ein.", D, ""},
                {"Falls Sie bis heute nicht gezahlt haben, kommt der Gerichtsvollzieher am 20.03.2027 um 9 Uhr.", A, "9:00"},
                {"Am 15.03.2027 ist der Abschlag von 85 € zu zahlen und am 15.04.2027 der nächste.", D, ""},
                {"Nachholtermin für die abgesagte Sitzung: 10.03.2027 um 9 Uhr.", A, "9:00"},
                {"Ihr neuer Termin am 10.03.2027 um 9 Uhr ersetzt den entfallenen Termin.", A, "9:00"},
                {"Ihr Termin am 10.03.2027 um 9 Uhr findet nicht im Raum 3, sondern im Raum 5 statt.", A, "9:00"},
                {"Der Kurs am 10.03.2027 um 9 Uhr fällt nicht aus.", A, "9:00"},
                {"Der Kurs am 10.03.2027 um 9 Uhr fällt aus.", O, ""},
                {"Am 10.03.2027 haben Sie Ihren Termin im Jobcenter.", A, ""},
                {"Am 10.03.2027 wird die Verhandlung fortgesetzt.", A, ""},
                {"Wir erwarten Sie am 10.03.2027 zum Gespräch.", A, ""},
                {"Am 15.03.2027 schicken wir Ihnen die Einladung zum Gespräch.", O, ""},
                {"Der Unfall ereignete sich am 01.03.2027, Schadensmeldungen sind binnen einer Woche einzureichen.", O, ""},
                {"Am 28.02.2027 endete Ihr Arbeitsverhältnis, eine Kopie der Kündigung ist vorzulegen.", O, ""},
                {"Die Nachweise sind am 15.03.2027 beizubringen, andernfalls können wir den Antrag nicht bearbeiten.", D, ""},
                {"Die Wohnung ist am 31.03.2027 zurückzugeben, keinesfalls später.", D, ""},
                {"Die Rechnung muss am 15.03.2027 beglichen werden.", D, ""},
                {"Der Betrag muss am 15.03.2027 überwiesen werden.", D, ""},
                {"Der Vertrag muss am 15.03.2027 unterschrieben sein.", D, ""},
                {"Sie müssen am 10.03.2027 um 9 Uhr dort sein.", A, "9:00"},
                {"Am 10.03.2027 ist mit Unterbrechungen der Wasserversorgung zu rechnen.", O, ""},
                {"Am 24.12.2026 ist die Hotline nur eingeschränkt zu erreichen.", O, ""},
                {"Die Miete für März wurde bis zum 03.03.2027 nicht gezahlt.", O, ""},
                {"Die Leistungen wurden bis zum 31.12.2026 gezahlt.", O, ""},
                {"Die Frist wurde bis zum 31.03.2027 verlängert.", D, ""},
                {"Am 15.03.2027 ist Ihr Zahlungstermin.", D, ""},
                {"Rückzahlungstermin: 15.03.2027.", D, ""},
                {"Zahlungstermine: 15.03.2027 und 15.04.2027.", D, ""},
                // review 16: the whole clause only when one side of the cut has no verb; narrower frames and inheritance
                {"Ihr Antrag auf Fristverlängerung, eingegangen am 01.03.2027, wurde bewilligt.", O, ""},
                {"Jobcenter Mitte, Team Terminvergabe, Berlin, 15.12.2026", O, ""},
                {"Bitte beachten Sie die Zahlungsfrist, unser Büro ist am 24.12.2026 geschlossen.", O, ""},
                {"Die Untersuchung ist abgeschlossen, das Ergebnis erhalten Sie am 20.03.2027.", O, ""},
                {"Nach Ablauf der Frist, also ab dem 16.03.2027, berechnen wir Säumniszuschläge.", O, ""},
                {"Bitte legen Sie den Ausweis bereit, wir holen Sie am 10.03.2027 ab.", O, ""},
                {"Zu Ihrem Termin bei Frau Müller, Team 512, kommen Sie bitte am 10.03.2027.", A, ""},
                {"Einladung zum Elterngespräch, Klasse 4b: 10.03.2027", A, ""},
                {"Am 01.03.2027 haben Sie Ihren Termin ohne wichtigen Grund versäumt.", O, ""},
                {"Am 15.03.2027 schicken wir Ihnen die Unterlagen zur Beratung.", O, ""},
                {"Am 01.04.2027 erwarten Sie höhere Abschläge.", O, ""},
                {"Wir haben für Sie einen Termin vereinbart und erwarten Sie am 10.03.2027.", A, ""},
                {"Am 31.03.2027 ist Ihr Integrationskurs beendet.", O, ""},
                {"Am 01.04.2027 ändern sich Ihre Zahlungstermine.", O, ""},
                {"Die Unterlagen sind am 15.03.2027 hochzuladen.", D, ""},
                {"Das Bundesgebiet ist am 31.03.2027 zu verlassen.", D, ""},
                {"Am 15.03.2027 ist die Straße zwischen Hausnummer 2 und 20 nicht zu befahren.", O, ""},
                {"Der Betrag ist am 15.03.2027, wie bereits mitgeteilt worden ist, zu zahlen.", D, ""},
                {"Die Rate ist am 15.03.2027, anders als angekündigt, nicht zu zahlen.", O, ""},
                {"Am 01.04.2027 muss der Beitragssatz erhöht werden.", O, ""},
                {"Sie wurden bis zum 15.03.2027 zur Mitwirkung aufgefordert.", D, ""},
                {"Die Zahlung wurde bis zum 15.03.2027 ausgesetzt.", O, ""},
                {"Ihr Arbeitslosengeld wurde bis zum 28.02.2027 bewilligt und ausgezahlt.", O, ""},
                {"Die Kündigungsfrist endet am 31.03.2027, das Mietverhältnis am 30.06.2027.", O, ""},
                {"Die Miete ist am 03.03.2027 fällig und am 01.04.2027 die nächste Erhöhung.", O, ""},
                {"Bitte zahlen Sie bis zum 15.03.2027, am 16.03.2027 beginnt das Mahnverfahren.", O, ""},
                {"Am 10.03.2027 um 9 Uhr ist der Zugang zur Wohnung zu gewähren.", A, "9:00"},
                // review 17: adjectives are no verbs, stative passives no past facts, setting passives stay deadlines
                {"Ihr nächster Gesprächstermin beim Jobcenter, Raum 3.14, ist am 10.03.2027.", A, ""},
                {"Bitte zahlen Sie die Miete und die anteiligen Nebenkosten am 03.03.2027.", D, ""},
                {"Der Termin, den Sie telefonisch vereinbart haben, ist am 10.03.2027.", A, ""},
                {"Am 10.03.2027 um 19 Uhr sind Sie herzlich zum Elternabend eingeladen.", A, "19:00"},
                {"Für den 10.03.2027 um 10 Uhr ist eine Besichtigung der Wohnung geplant.", A, "10:00"},
                {"Am 10.03.2027 haben Sie Ihren Termin wie vereinbart.", A, ""},
                {"Die angeforderten Unterlagen wurden bis zum 01.03.2027 nicht vorgelegt.", O, ""},
                {"Ihre Aufenthaltserlaubnis wurde bis zum 31.03.2027 erteilt.", D, ""},
                {"Am 10.03.2027 sind im Bürgeramt längere Wartezeiten zu befürchten.", O, ""},
                {"Die Nachzahlung ist am 15.03.2027 fällig, nicht zu verwechseln mit der monatlichen Rate.", D, ""},
                {"Am 15.03.2027 schicken wir Ihnen ein Merkblatt, wie die Unterlagen einzureichen sind.", O, ""},
                {"Am 15.03.2027 erklären wir Ihnen, wie der Restbetrag zu zahlen ist.", O, ""},
                {"Nach Ihrem abgeschlossenen Integrationskurs findet am 10.03.2027 der Abschlusstest statt.", A, ""},
                {"Finanzamt Köln-Süd, Fristenstelle, Köln, den 15.12.2026", O, ""},
                {"Ihr Widerspruch, per E-Mail eingegangen am 01.03.2027, wird geprüft.", O, ""}};
        eq(Letters.Date.OTHER, l.analyze("Ihre Unterlagen sind am 01.12.2026 bei uns eingegangen, Ihr Termin ist am 10.03.2027 um 9 Uhr.").dates.get(0).kind,
                "a past arrival is no deadline");
        for (String chain : new String[]{"Die Raten sind am 15.03.2027 und am 15.04.2027 fällig.",
                "Die Vorauszahlungen sind am 10.03.2027, 10.06.2027, 10.09.2027 und 10.12.2027 zu entrichten."})
            for (Letters.Date d : l.analyze(chain).dates) eq(Letters.Date.DEADLINE, d.kind, "each date of a chain: " + chain + " " + d.date);
        // digits outside 0-9 (a font's bold digits) must not crash the analysis
        l.analyze("Termin am \uD835\uDFCF\uD835\uDFCE.\uD835\uDFCE\uD835\uDFD1.2027 um \uD835\uDFD7 Uhr, am ١٠.٠٣.٢٠٢٧ um ٩ Uhr");
        for (String[] c : clauses) {
            Letters.Report cr = l.analyze(c[0]);
            Letters.Date dl = cr.dates.get(cr.dates.size() - 1);
            String got = dl.kind == Letters.Date.APPOINTMENT ? A : dl.kind == Letters.Date.DEADLINE ? D : O;
            eq(c[1] + " " + c[2], got + " " + dl.time, "clause rule: " + c[0]);
        }
        ok(l.analyze("Der Antrag muss am 31.03.2027 bis 24 Uhr bei uns eingegangen sein.").dates.get(0).kind != Letters.Date.APPOINTMENT,
                "bis 24 Uhr is no appointment");
        Letters.Report dz = l.analyze("Datum: 12.03.2027 Zeit: 9:30 Uhr");
        eq("9:30", dz.dates.get(0).time, "Zeit:");
        Letters.Report ef = l.analyze("Einspruchsfrist: Vom 01.03.2027 bis 31.03.2027");
        eq(Letters.Date.DEADLINE, ef.dates.get(1).kind, "a deadline period after a heading");
        eq("4711", Letters.firstNumber("4711 01.03.2027 0815 2 3 4 5 6 7 8 9 10 11"), "a date is no part of a number");
        eq("12 150785 M 123 4567", Letters.firstNumber("12 150785 M 123 4567 8901 2345 6789 0123"), "a pension number with spaces");
        eq("21 815 08150 0301", Letters.firstNumber("21 815 08150 0301 4711 4711 4711 4711"), "a tax number with spaces");
        for (String per2 : new String[]{"Zahlbar innerhalb von 14 Tagen, Zeitraum 01.12.2026 bis 31.12.2026",
                "Der Betrag ist fällig für den Zeitraum 01.01.2027 bis 31.03.2027.", "Nachzureichen sind Kontoauszüge vom 01.10.2026 bis 31.12.2026.",
                "Vorzulegen sind die Kontoauszüge vom 01.10.2026 bis zum 31.12.2026.", "Fälligkeit: Leistungszeitraum 01.12.2026 - 31.12.2026",
                "Die Frist für Unterlagen aus dem Zeitraum 01.10.2026 bis 31.12.2026 beachten."}) {
            Letters.Report pr = l.analyze(per2);
            eq(Letters.Date.OTHER, pr.dates.get(pr.dates.size() - 1).kind, "the end of a period is no deadline: " + per2);
        }
        for (String dl2 : new String[]{"Bitte reichen Sie die Unterlagen zu Ihrem Antrag vom 05.01.2027 bis spätestens 15.03.2027 ein.",
                "Bitte reichen Sie die Unterlagen zu Ihrem Antrag vom 05.01.2027 bis Freitag, 15.03.2027 ein.",
                "Gegen den Bescheid vom 01.02.2027 bis spätestens 01.03.2027 Widerspruch einlegen."}) {
            Letters.Report pr = l.analyze(dl2);
            eq(Letters.Date.DEADLINE, pr.dates.get(pr.dates.size() - 1).kind, "a deadline after another date: " + dl2);
        }
        for (String lineEnd : new String[]{"Wir lehnen Ihren Antrag ab\nund weisen darauf hin, dass", "Hiermit laden wir Sie zu einem Gespräch ein\nam Mittwoch.",
                "Wir laden Sie zum Termin ein\n– bitte pünktlich", "Bitte reichen Sie den Nachweis ein\nz. B. per Post", "Wir lehnen Sie als Mieter ab.",
                "Wir lehnen Ihren Antrag ab\nMit freundlichen Grüßen"})
            ok(!l.analyze(lineEnd).kinds.isEmpty(), "a kind at a line end: " + lineEnd);
        eq("123D456789", Letters.firstNumber("123D456789 0815 4711 1234 5678 9012 3456"), "a number run into others");
        eq("2 C 345/26", Letters.firstNumber("2 C 345/26 4711 4711 4711 4711 4711"), "a court number with a digit first");
        eq(0, l.analyze("Rechnungsnummer: 2026-000123456789012345678901234567890").references.size(), "one group too long is left out");
        // kinds that must not match ordinary words
        Letters.Report plain = l.analyze("Ich lade Sie herzlich ein, die Dokumente liegen bei. Die Abteilung ist zuständig.");
        eq(0, plain.kinds.size(), "no kind in a plain sentence: " + plain.kinds.stream().map(e -> e.label).reduce("", (x, y) -> x + y));
        eq(0, l.analyze("Der Vermieterverband informiert.").senders.size(), "Vermieterverband is no landlord");
        ok(l.analyze("Oberlandesgericht Hamm").senders.size() == 1, "higher court");
        ok(Letters.Date.class != null && !l.looksOfficial("Hallo Anna, wie geht es dir?"), "a private message is not official");
        ok(l.looksOfficial("Jobcenter Köln, Einladung zum Termin. Bitte bringen Sie Ihren Ausweis und den letzten Bescheid zu dem Termin mit."), "Jobcenter letter is official");
    }

    static void plurals() throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Words used = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        List<PluralDrill.Item> items = PluralDrill.items(Arrays.asList("das Haus", "Haus", "Leute", "Milch", "die Frau", "schnell",
                "der Tisch", "Kind", "Auto", "Lehrer", "Vater", "Lehrerin", "Museum"), nouns, used, 100);
        List<String> got = new ArrayList<>();
        for (PluralDrill.Item i : items) got.add(i.article + " " + i.noun + " → " + i.plural);
        ok(got.contains("das Haus → Häuser") && got.contains("die Frau → Frauen") && got.contains("der Tisch → Tische"), "items " + got);
        ok(got.stream().noneMatch(x -> x.contains("Leute") || x.contains("Milch") || x.contains("schnell")), "no plural-only, uncountable, adjective");
        eq(1L, got.stream().filter(x -> x.contains(" Haus ")).count(), "each noun once");
        eq(0, PluralDrill.items(Arrays.asList("Frühling"), nouns, null, 9).size() - 1, "without the list, the dictionary plural Frühlinge comes");
        eq(2, PluralDrill.items(Arrays.asList("Haus", "Frau", "Tisch"), nouns, used, 2).size(), "max");
        // the levels' lists are in small letters: a noun in them is asked as the word list writes it, a verb is not
        List<String> small = new ArrayList<>();
        for (PluralDrill.Item i : PluralDrill.items(Arrays.asList("abendessen", "essen", "schnell", "tisch"), nouns, used, 9)) small.add(i.noun);
        ok(small.contains("Abendessen") && small.contains("Tisch"), "small letters: nouns found " + small);
        ok(!small.contains("Essen") && !small.contains("Schnell"), "small letters: no verb, no adjective " + small);
        Levels lv = Levels.read(new FileInputStream(A + "levels_de.txt"));
        ok(PluralDrill.items(lv.words("A1"), nouns, used, 10).size() == 10, "a new learner (nothing saved) has A1 nouns to practise");
        PluralDrill.Item haus = new PluralDrill.Item("Haus", "das", "Häuser");
        eq(PluralDrill.RIGHT, PluralDrill.check("Häuser", haus), "right");
        eq(PluralDrill.RIGHT, PluralDrill.check(" die Häuser ", haus), "with die");
        eq(PluralDrill.ALMOST, PluralDrill.check("häuser", haus), "small letter");
        eq(PluralDrill.ALMOST, PluralDrill.check("Hauser", haus), "no umlaut");
        eq(PluralDrill.ALMOST, PluralDrill.check("Haeuser", haus), "ae");
        eq(PluralDrill.WRONG, PluralDrill.check("Hause", haus), "wrong");
        eq(PluralDrill.WRONG, PluralDrill.check("", haus), "empty");
        eq(PluralDrill.WRONG, PluralDrill.check(null, haus), "null");
        String[][] endings = {{"Haus", "Häuser", "" + PluralDrill.ER, "true"}, {"Kind", "Kinder", "" + PluralDrill.ER, "false"},
                {"Tag", "Tage", "" + PluralDrill.E, "false"}, {"Stuhl", "Stühle", "" + PluralDrill.E, "true"},
                {"Frau", "Frauen", "" + PluralDrill.EN, "false"}, {"Lampe", "Lampen", "" + PluralDrill.EN, "false"},
                {"Lehrerin", "Lehrerinnen", "" + PluralDrill.EN, "false"}, {"Auto", "Autos", "" + PluralDrill.S, "false"},
                {"Lehrer", "Lehrer", "" + PluralDrill.NONE, "false"}, {"Vater", "Väter", "" + PluralDrill.NONE, "true"},
                {"Museum", "Museen", "" + PluralDrill.OTHER, "false"}, {"Bus", "Busse", "" + PluralDrill.E, "false"},
                {"Ergebnis", "Ergebnisse", "" + PluralDrill.E, "false"}, {"Termin", "Termine", "" + PluralDrill.E, "false"}};
        for (String[] e : endings) {
            PluralDrill.Item i = new PluralDrill.Item(e[0], "der", e[1]);
            eq(Integer.parseInt(e[2]), PluralDrill.ending(i), "ending " + e[0]);
            eq(Boolean.parseBoolean(e[3]), PluralDrill.umlaut(i), "umlaut " + e[0]);
            ok(PluralDrill.rule(i, Lang.FA).matches(".*[\\u0600-\\u06FF].*") && !PluralDrill.rule(i, Lang.EN).isEmpty(), "rule " + e[0]);
        }
        ok(PluralDrill.rule(new PluralDrill.Item("Lehrerin", "die", "Lehrerinnen"), Lang.EN).startsWith("+nen"), "+nen");
        ok(PluralDrill.rule(new PluralDrill.Item("Frau", "die", "Frauen"), Lang.EN).startsWith("+en"), "+en");
        ok(PluralDrill.rule(new PluralDrill.Item("Lampe", "die", "Lampen"), Lang.EN).startsWith("+n"), "+n");
        ok(PluralDrill.rule(new PluralDrill.Item("Haus", "das", "Häuser"), Lang.EN).startsWith("+er and an umlaut"), "+er umlaut");
        ok(PluralDrill.rule(new PluralDrill.Item("Bus", "der", "Busse"), Lang.EN).startsWith("+se."), "+se");
        PluralDrill.Item vater = new PluralDrill.Item("Vater", "der", "Väter");
        eq(PluralDrill.WRONG, PluralDrill.check("Vater", vater), "the singular is no answer");
        eq(PluralDrill.WRONG, PluralDrill.check("die vater", vater), "the singular in small letters is no answer");
        eq(PluralDrill.ALMOST, PluralDrill.check("Vaeter", vater), "ae for ä");
        PluralDrill.Item ab = new PluralDrill.Item("Abenteuer", "das", "Abenteuer");
        eq(PluralDrill.RIGHT, PluralDrill.check("Abenteuer", ab), "a word with ue stays right");
        eq(PluralDrill.ALMOST, PluralDrill.check("abenteuer", ab), "a word with ue in small letters");
        PluralDrill.Item lehrer = new PluralDrill.Item("Lehrer", "der", "Lehrer");
        eq(PluralDrill.RIGHT, PluralDrill.check("Lehrer", lehrer), "same form is right where the plural is the same");
        ok(PluralDrill.rule(new PluralDrill.Item("Mutter", "die", "Mütter"), Lang.EN).contains("Mutter"), "feminine with only an umlaut explained");
    }

    static void week() throws IOException {
        java.io.File f = java.io.File.createTempFile("notebook", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        long t = System.currentTimeMillis(), today = Progress.day(t);
        for (int i = 0; i < 5; i++) {
            nb.save(Lang.DE, "Tisch", "table", "", t);
            nb.unsave(Lang.DE, "Tisch");
        }
        nb.save(Lang.DE, "Tisch", "table", "", t);
        eq(1, nb.progress.on(today, Progress.SAVED), "a star tapped on and off counts one new word");
        nb.unsave(Lang.DE, "Tisch");
        eq(0, nb.progress.on(today, Progress.SAVED), "and none when taken back");
        nb.save(Lang.DE, "Haus", "house", "", t);
        nb.get(Lang.DE, "Haus").reps = 3;                  // a word learned before: its card stays when unsaved
        for (int i = 0; i < 5; i++) {
            nb.unsave(Lang.DE, "Haus");
            nb.save(Lang.DE, "Haus", "house", "", t);
        }
        eq(1, nb.progress.on(today, Progress.SAVED), "a learned word's star on and off counts once");
        f.delete();
        // 2027-01-04 is a Monday: day 20 822
        eq(20_822L, WeekGoal.monday(20_822), "Monday");
        eq(20_822L, WeekGoal.monday(20_828), "Sunday");
        eq(20_829L, WeekGoal.monday(20_829), "next Monday");
        eq(4L, WeekGoal.monday(4), "1970-01-05 is a Monday");
        eq(-3L, WeekGoal.monday(0), "1970-01-01 (a Thursday) is in the week of 1969-12-29");
        Progress p = new Progress();
        long mon = 20_822L * Progress.DAY + 12 * 3_600_000L - java.util.TimeZone.getDefault().getOffset(20_822L * Progress.DAY);
        p.add(mon, Progress.SAVED, 6);
        p.add(mon, Progress.REVIEWS, 10);
        p.add(mon, Progress.REVIEWS_RIGHT, 8);
        p.add(mon + 2 * Progress.DAY, Progress.SAVED, 5);
        p.add(mon + 2 * Progress.DAY, Progress.PRACTICE, 10);
        p.add(mon + 2 * Progress.DAY, Progress.PRACTICE_RIGHT, 9);
        p.add(mon + 3 * Progress.DAY, Progress.SPOKEN, 1);
        p.add(mon - Progress.DAY, Progress.SAVED, 100); // Sunday of the week before
        WeekGoal.Report r = WeekGoal.report(p, mon + 6 * Progress.DAY, 0, 10);
        eq(11, r.saved, "saved this week");
        eq(20, r.answers, "answers");
        eq(85, r.accuracy(), "accuracy");
        eq(3, r.days, "days");
        ok(r.reached(), "goal reached");
        eq(100, r.percent(), "percent capped");
        WeekGoal.Report last = WeekGoal.report(p, mon + 6 * Progress.DAY, 1, 10);
        eq(100, last.saved, "last week");
        WeekGoal.Report part = WeekGoal.report(p, mon + 1 * Progress.DAY, 0, 20);
        eq(6, part.saved, "Monday to today");
        eq(30, part.percent(), "percent");
        ok(!part.reached(), "not reached");
        WeekGoal.Report none = WeekGoal.report(new Progress(), mon, 0, 0);
        ok(none.isEmpty() && none.accuracy() == -1 && !none.reached() && none.percent() == 100, "empty, no goal");
    }

    static Lookup.Result res(Lang l, String main, String pos, String... terms) {
        List<Lookup.Sense> ss = new ArrayList<>();
        if (terms.length > 0) ss.add(new Lookup.Sense(pos, java.util.Arrays.asList(terms)));
        return new Lookup.Result(l, main, ss);
    }

    static List<String> labels(List<Senses.Option> os) {
        List<String> out = new ArrayList<>();
        for (Senses.Option o : os) out.add(o.label);
        return out;
    }

    /** The meanings of a word: several of one kind, and everything on the screen following the one chosen. */
    static void meanings() throws IOException {
        Dict en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Senses.Lex lex = Senses.lex(en, de);
        Set<String> nouns = new HashSet<>(java.util.Arrays.asList("noun"));

        // Bank: a bank and a bench, both nouns
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(res(Lang.EN, "bank", "noun", "bank", "bench"));
        rs.add(res(Lang.FA, "بانک", "noun", "بانک", "نیمکت"));
        Lookup bank = new Lookup("Bank", Lang.DE, rs, "t", 1);
        List<Senses.Option> o = Senses.of(bank, null, nouns, de.find("Bank").targets, lex);
        eq(java.util.Arrays.asList("بانک", "نیمکت"), labels(o), "Bank: two meanings of one kind");
        eq("bench", o.get(1).known.get(Lang.EN), "the bench's English from the dictionaries");
        eq("bench", o.get(1).english, "the meaning in English");
        eq(0, Senses.of(bank, null, nouns).size(), "without the dictionaries: one per kind, as before");

        // Schloss: castle, lock, palace
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "castle", "noun", "castle", "lock", "palace"));
        rs.add(res(Lang.FA, "قلعه", "noun", "قلعه", "قفل", "کاخ"));
        o = Senses.of(new Lookup("Schloss", Lang.DE, rs, "t", 1), null, nouns, de.find("Schloss").targets, lex);
        ok(labels(o).contains("قفل") && labels(o).contains("قلعه"), "Schloss: the lock and the castle " + labels(o));

        // Grund: دلیل and علت are one meaning (reason), زمین another
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "reason", "noun", "reason", "ground"));
        rs.add(res(Lang.FA, "دلیل", "noun", "دلیل", "علت", "زمین"));
        o = Senses.of(new Lookup("Grund", Lang.DE, rs, "t", 1), null, nouns, de.find("Grund").targets, lex);
        ok(labels(o).contains("دلیل") && labels(o).contains("زمین") && !labels(o).contains("علت"),
                "the same meaning said differently is one meaning " + labels(o));

        // spring (English): the season and the source of water
        rs = new ArrayList<>();
        rs.add(res(Lang.DE, "Frühling", "noun", "Frühling", "Quelle"));
        rs.add(res(Lang.FA, "بهار", "noun", "بهار", "چشمه"));
        Lookup spring = new Lookup("spring", Lang.EN, rs, "t", 1);
        o = Senses.of(spring, null, nouns, en.find("spring").targets, lex);
        ok(labels(o).contains("بهار") && labels(o).contains("چشمه"), "spring: season and well " + labels(o));
        eq("بهار", o.get(0).label, "the translation shown first");

        // a word the dictionaries pair with nothing is not a meaning of its own; the first must be paired
        Senses.Lex fake = (from, w, to) -> "b".equals(w) ? java.util.Arrays.asList("ب") : "c".equals(w)
                ? java.util.Arrays.asList("پ") : new ArrayList<>();
        List<Senses.Group> g = Senses.groups(java.util.Arrays.asList("ب", "ت", "پ"), java.util.Arrays.asList("b", "c"), Lang.FA, Lang.EN, fake);
        eq(2, g.size(), "two meanings");
        eq(java.util.Arrays.asList("ب"), g.get(0).words, "an unpaired word is left out");
        eq(null, Senses.groups(java.util.Arrays.asList("ت", "ب"), java.util.Arrays.asList("b"), Lang.FA, Lang.EN, fake),
                "the first word unpaired: no grouping");

        // prepositions are not split into meanings
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "on", "preposition", "on", "to"));
        rs.add(res(Lang.FA, "روی", "preposition", "روی", "به"));
        eq(0, Senses.of(new Lookup("auf", Lang.DE, rs, "t", 1), null, new HashSet<>(java.util.Arrays.asList("preposition")),
                de.find("auf").targets, lex).size(), "auf: no meanings to choose");

        // choosing: the chosen meaning's kind is taken as the word's (light as روشن کردن: a verb)
        rs = new ArrayList<>();
        List<Lookup.Sense> fa = new ArrayList<>();
        fa.add(new Lookup.Sense("noun", java.util.Arrays.asList("نور", "روشنایی")));
        fa.add(new Lookup.Sense("verb", java.util.Arrays.asList("روشن کردن")));
        rs.add(new Lookup.Result(Lang.FA, "نور", fa));
        rs.add(new Lookup.Result(Lang.DE, "Licht", new ArrayList<>()));
        Lookup light = new Lookup("light", Lang.EN, rs, "t", 1);
        Map<Lang, String> by = new java.util.EnumMap<>(Lang.class);
        by.put(Lang.DE, "anzünden");
        Lookup lit = Senses.choose(light, new Senses.Option("روشن کردن", Lang.FA, false, "verb"), by, "to light");
        eq("verb", MeaningSource.mainKind(lit), "the chosen meaning's kind");
        eq("Verb", Senses.shownKind(lit), "the word kinds row marks it");
        eq("Noun", Senses.shownKind(light), "before choosing: the noun");

        // the explanation of a German word: the chosen meaning's first (Wiktionary's English of each meaning)
        Meaning m = new Meaning(Lang.DE, "Bank");
        Meaning.Sense s1 = new Meaning.Sense("Noun", "Sitzgelegenheit für mehrere Personen", "");
        s1.english.add("bench");
        Meaning.Sense s2 = new Meaning.Sense("Noun", "Geldinstitut", "");
        s2.english.add("bank");
        m.senses.add(s1);
        m.senses.add(s2);
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "bank", "noun", "bench"));
        rs.add(res(Lang.FA, "بانک", "noun", "نیمکت"));
        Lookup money = new Lookup("Bank", Lang.DE, rs, "t", 1, "", "", "bank");
        MeaningSource.first(m, x -> !java.util.Collections.disjoint(x.english, MeaningSource.senseWords(money)));
        eq("Geldinstitut", m.senses.get(0).text, "the bank's explanation first");
        eq("Sitzgelegenheit für mehrere Personen", m.senses.get(1).text, "the bench's after it");

        // its picture: only one said to be of that meaning
        m.englishBySense.put(1, new HashSet<>(java.util.Arrays.asList("bench")));
        m.englishBySense.put(2, new HashSet<>(java.util.Arrays.asList("bank")));
        m.pictures.add(new Meaning.Picture("Bench.jpg", "", new HashSet<>(java.util.Arrays.asList(1))));
        eq(null, m.pictureOfMeaning(MeaningSource.senseWords(money)), "the bench is not the bank's picture");
        eq("Bench.jpg", m.pictureOfMeaning(new HashSet<>(java.util.Arrays.asList("bench"))).file, "the bench's picture");
        // no meaning chosen: the translation shown names one of the page's meanings, so the bench is not taken
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "bank", "noun", "bank"));
        rs.add(res(Lang.FA, "بانک", "noun", "بانک"));
        Lookup plain = new Lookup("Bank", Lang.DE, rs, "t", 1);
        ok(m.namesMeaning(MeaningSource.senseWords(plain)), "the bank shown is one of the page's meanings");
        eq(null, m.pictureOfMeaning(MeaningSource.senseWords(plain)), "so not the bench's picture");
        ok(!m.namesMeaning(new HashSet<>(java.util.Arrays.asList("seat"))), "a translation of no meaning: the page's picture stays");

        // a drawing only of the meaning shown: treffen as "meet" is not drawn as a ball hitting a target, which
        // the service's other meaning (hit · زدن) confirms
        String hitDrawing = "[{\"_id\":24084,\"keywords\":[{\"keyword\":\"treffen\",\"type\":3},{\"keyword\":\"hit\",\"type\":3},"
                + "{\"keyword\":\"زدن\",\"type\":3}],\"categories\":[\"verb\"]}]";
        String meetDrawing = "[{\"_id\":27126,\"keywords\":[{\"keyword\":\"ملاقات کردن\",\"type\":3}],\"categories\":[\"verb\"]}]";
        MeaningSource.Fetch drawings = url -> url.contains("/search/treffen") || url.contains("/search/hit")
                || url.contains("%D8%B2%D8%AF%D9%86") ? hitDrawing
                : url.contains("%D9%85%D9%84%D8%A7%D9%82%D8%A7%D8%AA") ? meetDrawing : "[]";
        List<Lookup.Result> meet = new ArrayList<>();
        meet.add(res(Lang.EN, "meet", "verb", "meet", "hit"));
        meet.add(res(Lang.FA, "ملاقات کردن", "verb", "ملاقات کردن", "زدن"));
        Meaning dm = new Meaning(Lang.DE, "treffen");
        ok(!MeaningSource.pictogram(dm, new Lookup("treffen", Lang.DE, meet, "t", 1), Pictograms.VERB, drawings),
                "treffen as meet: not the drawing of hitting");
        // …but a drawing a translation shown finds, whose words in the other language shown agree: "meet again"
        // (two people meeting) in English, no Persian words; not ملاقات کردن's drawing of a visit ("visit")
        String visit = "[{\"_id\":4772,\"keywords\":[{\"keyword\":\"ملاقات کردن\",\"type\":3},"
                + "{\"keyword\":\"دیدن\",\"type\":3}],\"categories\":[\"verb\"]}]";
        String again = "[{\"_id\":39520,\"keywords\":[{\"keyword\":\"meet again\",\"type\":3}],\"categories\":[\"verb\"]}]";
        MeaningSource.Fetch meeting = url -> {
            if (url.contains("/search/treffen") || url.contains("/search/hit") || url.contains("%D8%B2%D8%AF%D9%86")) return hitDrawing;
            if (url.contains("/search/meet")) return again;
            if (url.contains("/search/%D9%85%D9%84%D8%A7%D9%82%D8%A7%D8%AA") || url.contains("/search/%D8%AF%DB%8C%D8%AF%D9%86")) return visit;
            if (url.endsWith("/en/4772")) return "{\"_id\":4772,\"keywords\":[{\"keyword\":\"visit\",\"type\":3}]}";
            if (url.endsWith("/fa/4772")) return "{\"_id\":4772,\"keywords\":[{\"keyword\":\"ملاقات کردن\",\"type\":3}]}";
            if (url.endsWith("/en/39520")) return "{\"_id\":39520,\"keywords\":[{\"keyword\":\"meet again\",\"type\":3}]}";
            if (url.endsWith("/fa/39520")) return "{\"_id\":39520,\"keywords\":[]}";
            return "[]";
        };
        dm = new Meaning(Lang.DE, "treffen");
        ok(MeaningSource.pictogram(dm, new Lookup("treffen", Lang.DE, meet, "t", 1), Pictograms.VERB, meeting),
                "treffen as meet: a drawing of meeting");
        eq(Pictograms.imageUrl(39520), dm.image, "two people meeting, not a visit, not hitting");
        List<Lookup.Result> visitOnly = new ArrayList<>();
        visitOnly.add(res(Lang.EN, "meet", "verb", "meet"));
        visitOnly.add(res(Lang.FA, "ملاقات کردن", "verb", "ملاقات کردن"));
        MeaningSource.Fetch noAgain = url -> url.contains("/search/meet") ? "[]" : meeting.get(url);
        dm = new Meaning(Lang.DE, "treffen");
        ok(!MeaningSource.pictogram(dm, new Lookup("treffen", Lang.DE, visitOnly, "t", 1), Pictograms.VERB, noAgain),
                "only a drawing of a visit: none");
        // kennenlernen (one meaning: get to know): "get to know" is drawn as knowing a person, whose Persian
        // (شناختن) the dictionary gives for the word; ziehen as pull is not drawn as drawing a picture (کشیدن,
        // "draw"), though the dictionary gives ziehen "draw" too: it has several meanings
        Dict kDe = new Dict(Lang.DE, java.util.Arrays.asList(
                "kennenlernen\ten=verb:get to know\tfa=verb:آشنا شدن,شناختن",
                "ziehen\ten=verb:pull,draw,move\tfa=verb:کشیدن,نقل مکان کردن"));
        Resolver kr = new Resolver(null, null, null, null, kDe);
        String know = "[{\"_id\":6993,\"keywords\":[{\"keyword\":\"know\",\"type\":3}],\"categories\":[\"verb\"]}]";
        String drawPic = "[{\"_id\":8088,\"keywords\":[{\"keyword\":\"کشیدن\",\"type\":3},{\"keyword\":\"رسم کردن\",\"type\":3}],\"categories\":[\"verb\"]}]";
        MeaningSource.Fetch acquaint = url -> {
            if (url.contains("/en/search/know") || url.contains("/fa/search/%D8%B4%D9%86%D8%A7%D8%AE%D8%AA%D9%86")) return know;
            if (url.endsWith("/en/6993")) return "{\"_id\":6993,\"keywords\":[{\"keyword\":\"know\",\"type\":3}]}";
            if (url.endsWith("/fa/6993")) return "{\"_id\":6993,\"keywords\":[{\"keyword\":\"شناختن\",\"type\":3}]}";
            if (url.contains("/fa/search/%DA%A9%D8%B4%DB%8C%D8%AF%D9%86") || url.contains("/en/search/draw")) return drawPic;
            if (url.endsWith("/en/8088")) return "{\"_id\":8088,\"keywords\":[{\"keyword\":\"draw\",\"type\":3}]}";
            if (url.endsWith("/fa/8088")) return "{\"_id\":8088,\"keywords\":[{\"keyword\":\"کشیدن\",\"type\":3}]}";
            return "[]";
        };
        List<Lookup.Result> getToKnow = new ArrayList<>();
        getToKnow.add(res(Lang.EN, "get to know", "verb", "get to know"));
        getToKnow.add(res(Lang.FA, "آشنا شدن", "verb", "آشنا شدن"));
        dm = new Meaning(Lang.DE, "kennenlernen");
        ok(MeaningSource.pictogram(dm, new Lookup("kennenlernen", Lang.DE, getToKnow, "t", 1), Pictograms.VERB, acquaint, kr),
                "kennenlernen: a drawing of knowing a person");
        eq(Pictograms.imageUrl(6993), dm.image, "that drawing");
        dm = new Meaning(Lang.DE, "kennenlernen");
        ok(!MeaningSource.pictogram(dm, new Lookup("kennenlernen", Lang.DE, getToKnow, "t", 1), Pictograms.VERB, acquaint),
                "without the dictionary, شناختن is not of the meaning shown");
        List<Lookup.Result> pull = new ArrayList<>();
        pull.add(res(Lang.EN, "pull", "verb", "pull"));
        pull.add(res(Lang.FA, "کشیدن", "verb", "کشیدن"));
        dm = new Meaning(Lang.DE, "ziehen");
        ok(!MeaningSource.pictogram(dm, new Lookup("ziehen", Lang.DE, pull, "t", 1), Pictograms.VERB, acquaint, kr),
                "ziehen as pull: not the drawing of drawing a picture");
        List<Lookup.Result> drawing = new ArrayList<>();
        drawing.add(res(Lang.EN, "draw", "verb", "draw"));
        drawing.add(res(Lang.FA, "کشیدن", "verb", "کشیدن"));
        dm = new Meaning(Lang.DE, "ziehen");
        ok(MeaningSource.pictogram(dm, new Lookup("ziehen", Lang.DE, drawing, "t", 1), Pictograms.VERB, acquaint, kr),
                "ziehen as draw: that drawing");
        eq(Pictograms.imageUrl(8088), dm.image, "of drawing a picture");
        eq("[get to know, know]", Pictograms.terms("", "get to know").toString(), "get to know is drawn as know");

        // a verb page's pictures in its text, each of the meaning its caption names first
        String zpage = "=== {{Wortart|Verb|Deutsch}} ===\n"
                + "[[File: Tug of war.jpg|miniatur|[1] [[Tauziehen]]: [[Kind]]er ''ziehen'' an einem [[Seil]].]]\n"
                + "[[File:Rowing.webm|miniatur|[1] an den Riemen ''ziehen'']]\n"
                + "[[File:Geese.jpg|miniatur|[7] Gänse ''ziehen'' in ihr Winterquartier.]]\n"
                + "[[File:No meaning.jpg|miniatur|Ein Bild]]\n";
        List<Meaning.Picture> zp = Meaning.inlinePictures(zpage, "ziehen");
        eq(2, zp.size(), "two pictures that say their meaning (no video, none without a meaning)");
        eq("Tug of war.jpg", zp.get(0).file, "the first: tug of war");
        ok(zp.get(0).senses.contains(1) && zp.get(1).senses.contains(7), "each with its meaning");
        ok(zp.get(0).caption.startsWith("Tauziehen"), "its caption without the meaning's number");
        List<Lookup.Result> hit = new ArrayList<>();
        hit.add(res(Lang.EN, "hit", "verb", "hit", "meet"));
        hit.add(res(Lang.FA, "زدن", "verb", "زدن", "ملاقات کردن"));
        dm = new Meaning(Lang.DE, "treffen");
        ok(MeaningSource.pictogram(dm, new Lookup("treffen", Lang.DE, hit, "t", 1), Pictograms.VERB, drawings),
                "treffen as hit: the drawing of hitting");
        eq(Pictograms.imageUrl(24084), dm.image, "that drawing");
        // an English meaning chosen ("put on" as wear) is looked for by its own word: its drawing stays even when
        // the German shown (tragen) has none of its own
        String dress = "[{\"_id\":6627,\"keywords\":[{\"keyword\":\"wear\",\"type\":3},{\"keyword\":\"anziehen\",\"type\":3},"
                + "{\"keyword\":\"لباس پوشیدن\",\"type\":3}],\"categories\":[\"usual verbs\"]}]";
        MeaningSource.Fetch clothes = url -> url.contains("/search/wear") || url.contains("/search/anziehen")
                || url.contains("%D9%84%D8%A8%D8%A7%D8%B3") ? dress : "[]";
        List<Lookup.Result> wear = new ArrayList<>();
        wear.add(res(Lang.DE, "tragen", "verb", "tragen", "anziehen"));
        wear.add(res(Lang.FA, "پوشیدن", "verb", "پوشیدن", "لباس پوشیدن"));
        dm = new Meaning(Lang.EN, "put on");
        ok(MeaningSource.pictogram(dm, new Lookup("put on", Lang.EN, wear, "t", 1, "", "", "wear"), Pictograms.VERB, clothes),
                "put on as wear: the drawing of dressing");
        eq(Pictograms.imageUrl(6627), dm.image, "that drawing");

        // a Persian word: its explanation that names another word of the meaning first
        Set<String> same = new HashSet<>(java.util.Arrays.asList("درنده"));
        ok(MeaningSource.mentions("جانوری درنده از خانواده گربه‌سانان", same), "a word of its own");
        ok(!MeaningSource.mentions("درندگی", same), "not inside another word");

        // examples: only sentences of the chosen meaning
        List<Examples.Candidate> cs = new ArrayList<>();
        Map<Lang, String> t1 = new java.util.EnumMap<>(Lang.class);
        t1.put(Lang.EN, "I sit on the bench.");
        t1.put(Lang.FA, "روی نیمکت می‌نشینم.");
        Map<Lang, String> t2 = new java.util.EnumMap<>(Lang.class);
        t2.put(Lang.EN, "The bank is closed.");
        t2.put(Lang.FA, "بانک بسته است.");
        Map<Lang, String> t3 = new java.util.EnumMap<>(Lang.class);
        t3.put(Lang.EN, "There are two benches here.");
        t3.put(Lang.FA, "اینجا دو تا هست.");
        cs.add(new Examples.Candidate(new Examples.Example("Die Bank ist zu.", t2), new boolean[]{true, true}));
        cs.add(new Examples.Candidate(new Examples.Example("Ich sitze auf der Bank.", t1), new boolean[]{true, true}));
        cs.add(new Examples.Candidate(new Examples.Example("Hier sind zwei Bänke.", t3), new boolean[]{true, true}));
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "bench", "noun", "bank"));
        rs.add(res(Lang.FA, "نیمکت", "noun", "بانک"));
        Lookup bench = new Lookup("Bank", Lang.DE, rs, "t", 1, "", "", "bench");
        Map<Lang, Set<String>> exp = Examples.expected(bench);
        ok(!exp.get(Lang.EN).contains("bank"), "the other meaning's words are not expected");
        List<Examples.Example> ex = Examples.select(cs, Lang.DE, exp, 5, true);
        eq(2, ex.size(), "only the bench sentences");
        for (Examples.Example e : ex) ok(!e.text.contains("zu"), "not the bank's: " + e.text);
        eq(3, Examples.select(cs, Lang.DE, exp, 5, false).size(), "without a chosen meaning: all, ranked");

        // a verb's meaning: its sentences have it in any form (hits, met, می‌زند, ملاقات کردم)
        cs = new ArrayList<>();
        String[][] tr = {
                {"Er trifft den Ball.", "He hits the ball.", "او به توپ ضربه می\u200cزند."},
                {"Der Pfeil traf das Ziel.", "The arrow struck the target.", "تیر به هدف زد."},
                {"Ich habe ihn gestern getroffen.", "I met him yesterday.", "دیروز او را ملاقات کردم."},
                {"Wir treffen uns morgen.", "We will see each other tomorrow.", "فردا همدیگر را می\u200cبینیم."}};
        for (String[] x : tr) {
            Map<Lang, String> t = new java.util.EnumMap<>(Lang.class);
            t.put(Lang.EN, x[1]);
            t.put(Lang.FA, x[2]);
            cs.add(new Examples.Candidate(new Examples.Example(x[0], t), new boolean[]{true, true}));
        }
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "hit", "verb", "hit"));
        rs.add(res(Lang.FA, "زدن", "verb", "زدن"));
        ex = Examples.select(cs, Lang.DE, Examples.expected(new Lookup("treffen", Lang.DE, rs, "t", 1, "", "", "hit")), 5, true);
        eq(2, ex.size(), "treffen as زدن: hits, زد " + ex.size());
        for (Examples.Example e : ex) ok(!e.text.contains("getroffen") && !e.text.contains("morgen"), "not the meeting: " + e.text);
        rs = new ArrayList<>();
        rs.add(res(Lang.EN, "meet", "verb", "meet"));
        rs.add(res(Lang.FA, "ملاقات کردن", "verb", "ملاقات کردن"));
        ex = Examples.select(cs, Lang.DE, Examples.expected(new Lookup("treffen", Lang.DE, rs, "t", 1, "", "", "meet")), 5, true);
        eq(1, ex.size(), "treffen as ملاقات کردن: met, ملاقات کردم");
        eq("Ich habe ihn gestern getroffen.", ex.isEmpty() ? "" : ex.get(0).text, "the meeting sentence");
        Set<String> f = Examples.lemmas("Er hat ihn getroffen und traf sie.", Lang.DE);
        ok(f.contains("treffen"), "German forms to the verb " + f);
        ok(Examples.hasVerb(Examples.lemmas("نکردم", Lang.FA), "کردن"), "a negative past to its verb");
        ok(!Examples.hasVerb(Examples.lemmas("کار را تمام کردم", Lang.FA), "ملاقات کردن"), "a compound needs its own noun");
        ok(Examples.hasVerb(Examples.lemmas("کار را تمام کردم", Lang.FA), "تمام کردن"), "a compound verb in the past");
    }

    static String fixed(String s, LearnerCheck.Words w) {
        List<Exercises.Issue> is = LearnerCheck.check(s, Lang.DE, w);
        List<Exercises.Issue> sorted = new ArrayList<>(is);
        sorted.sort((x, y) -> Integer.compare(y.offset, x.offset));
        String out = s;
        for (Exercises.Issue i : sorted) out = out.substring(0, i.offset) + i.replacements.get(0) + out.substring(i.offset + i.length);
        return out;
    }

    /** The app's own sentence check: the mistakes learners make most, each with its whole correction. */
    static void learnerCheck() throws IOException {
        LearnerCheck.Words w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        String[][] fix = {
                {"Ich möchte dich nicht täusch.", "Ich möchte dich nicht täuschen."},
                {"Wir müssen morgen früh aufsteht.", "Wir müssen morgen früh aufstehen."},
                {"Ich habe vergessen, dich anzurufe.", "Ich habe vergessen, dich anzurufe."},       // not a form it knows: left alone
                {"Er hat keine Zeit, das Buch zu liest.", "Er hat keine Zeit, das Buch zu lesen."},
                {"Ich glaube, dass sie hat recht.", "Ich glaube, dass sie recht hat."},
                {"Ich weiß nicht, ob ich kann kommen.", "Ich weiß nicht, ob ich kommen kann."},
                {"Wenn du kommst morgen, kochen wir.", "Wenn du morgen kommst, kochen wir."},
                {"Ich frage, ob er fängt bald an.", "Ich frage, ob er bald anfängt."},
                {"Jetzt wir essen.", "Jetzt essen wir."},
                {"Im Sommer wir fahren ans Meer.", "Im Sommer fahren wir ans Meer."},
                {"Sie ist nach Paris geflogen.", "Sie ist nach Paris geflogen."},
                {"Du hast spät eingeschlafen.", "Du bist spät eingeschlafen."},
                {"Wir sind viel gelernt.", "Wir haben viel gelernt."},
                {"Ich habe ein Buch gelest.", "Ich habe ein Buch gelesen."},
                {"Er fernsieht jeden Abend.", "Er sieht jeden Abend fern."},
                {"Du gehe nach Hause.", "Du gehst nach Hause."},
                {"Ich fahrt morgen.", "Ich fahre morgen."},
        };
        for (String[] f : fix) eq(f[1], fixed(f[0], w), "fixed: " + f[0]);
        String[] right = {"Hat dir der Film gefallen?", "Ich habe einen Brief bekommen.", "Er ist vom Baum gefallen.", "Er hat das Auto in die Garage gefahren.", "Das Essen ist gekocht.", "Ich bin verheiratet.",
                "Das Haus wird gebaut.", "Er muss gehen.", "Ich habe ihn kommen sehen.", "Morgen fahre ich.",
                "Weil ich müde bin, schlafe ich.", "Dass er kommt, freut mich.", "Ich möchte, dass du bleibst.",
                "Meine Schwester und ich wohnen hier.", "Sie hat Hunger.", "Ich bin einkaufen.", "Heute Abend kochen wir.",
                "Er sagt, dass wir das machen können.", "Ich rufe dich an.", "Wir kaufen ein.", "Ich habe nichts zu essen.",
                "Das ist schwer zu verstehen.", "Als ich jung war, spielte ich Fußball.", "Ich habe gut geschlafen.",
                "Gestern war ich krank.", "Er wird müde.", "Ich habe Kochen gelernt.", "Du kannst gut kochen."};
        for (String r : right) eq(0, LearnerCheck.check(r, Lang.DE, w).size(), "right: " + r);
        // the subject after the verb, an object first, a weak noun in the dative: right as written (found by the review)
        String[] alsoRight = {"Was macht der Vater?", "Wann fängt der Film an?", "Heute kocht der Vater.", "Jetzt liest der Lehrer.",
                "Morgen bezahlt der Chef.", "Wen sucht der Polizist?", "Wo kauft der Mann das Brot?", "Das Brot kauft der Mann.",
                "Den Brief schreibt der Chef.", "Gestern hat der Mann angerufen.", "Er gibt dem Studenten das Buch.",
                "Ich helfe dem Jungen.", "Sie antwortet dem Kunden.", "Ich gebe dem Touristen die Karte.",
                "Die Zeitung lese ich jeden Morgen.", "Kommt der Mann heute?", "Sieht der Mann den Hund?",
                "Am Montag kommt der Chef.", "Welchen Film sieht der Mann?", "Die Suppe kocht der Vater."};
        for (String r : alsoRight) eq(0, LearnerCheck.check(r, Lang.DE, w).size(), "right: " + r);
        // and the mistakes these rules are for are still found
        String[][] caseFix = {{"Ich sehe der Mann.", "Ich sehe den Mann."}, {"Heute sehe ich der Mann.", "Heute sehe ich den Mann."},
                {"Der Hund sieht der Mann.", "Der Hund sieht den Mann."}, {"Ich habe ein Hund.", "Ich habe einen Hund."},
                {"Peter kauft der Tisch.", "Peter kauft den Tisch."}, {"Ich helfe der Mann.", "Ich helfe dem Mann."},
                {"Die Kinder spielt im Garten.", "Die Kinder spielen im Garten."},
                {"Die Frau hat ein Hund.", "Die Frau hat einen Hund."}, {"Das Kind isst ein Apfel.", "Das Kind isst einen Apfel."},
                {"Meine Schwester hat ein Freund.", "Meine Schwester hat einen Freund."},
                {"Die Kinder haben ein Hund.", "Die Kinder haben einen Hund."}, {"Meine Eltern haben ein Garten.", "Meine Eltern haben einen Garten."},
                {"Herr Müller kauft ein Tisch.", "Herr Müller kauft einen Tisch."}, {"Frau Müller hat ein Hund.", "Frau Müller hat einen Hund."},
                {"Ich und meine Frau haben ein Sohn.", "Ich und meine Frau haben einen Sohn."},
                {"Maria hat ein Hund.", "Maria hat einen Hund."}, {"Viele Leute haben ein Hund.", "Viele Leute haben einen Hund."}};
        for (String[] c : caseFix) eq(c[1], fixed(c[0], w), "fixed: " + c[0]);

        // every finding has its rule, its explanation in English and Persian, and a lesson
        List<Exercises.Issue> is = LearnerCheck.check("Ich weiß, dass er ist krank.", Lang.DE, w);
        eq(1, is.size(), "one mistake");
        ok(is.get(0).message.contains("dass") && is.get(0).persian.contains("dass"), "explained in English and Persian");
        eq("de-weil-dass", LearnerCheck.lesson(is.get(0).rule), "its lesson");
        eq(0, LearnerCheck.check("I go home.", Lang.EN, w).size(), "German rules only for German");

        // with LanguageTool: the app's finding over LanguageTool's for the same word; a verb cut short gets its form first
        List<Exercises.Issue> lt = new ArrayList<>();
        lt.add(new Exercises.Issue(23, 6, "Möglicher Tippfehler gefunden.", Arrays.asList("keusch", "Zeug"), "GERMAN_SPELLER_RULE"));
        List<Exercises.Issue> both = LearnerCheck.merge("Ich möchte dich nicht täusch.", lt,
                LearnerCheck.check("Ich möchte dich nicht täusch.", Lang.DE, w), Lang.DE, w);
        eq(1, both.size(), "one mark for täusch");
        eq("täuschen", both.get(0).replacements.get(0), "the app's correction");
        lt.clear();
        lt.add(new Exercises.Issue(4, 6, "Möglicher Tippfehler gefunden.", Arrays.asList("keusch"), "GERMAN_SPELLER_RULE"));
        both = LearnerCheck.merge("Ich täusch mich.", lt, new ArrayList<>(), Lang.DE, w);
        eq(Arrays.asList("täusche", "keusch"), both.get(0).replacements, "the verb's form for ich first");

        // case: the article and adjective the sentence needs
        String[][] cases = {
                {"Ich fahre mit die Straßenbahn.", "Ich fahre mit der Straßenbahn."},
                {"Das Geschenk ist für der Vater.", "Das Geschenk ist für den Vater."},
                {"Wir sitzen in die Küche.", "Wir sitzen in der Küche."},
                {"Ich habe der Schlüssel.", "Ich habe den Schlüssel."},
                {"Er hilft die Nachbarin.", "Er hilft der Nachbarin."},
                {"Sie zeigt die Touristin das Museum.", "Sie zeigt der Touristin das Museum."},
                {"Das ist ein interessante Buch.", "Das ist ein interessantes Buch."},
                {"Ich spiele mit die Kinder.", "Ich spiele mit den Kindern."},
                {"Die Kinder spielt im Hof.", "Die Kinder spielen im Hof."},
        };
        for (String[] f : cases) eq(f[1], fixed(f[0], w), "case: " + f[0]);
        String[] caseRight = {"Ich lege das Buch auf den Tisch.", "Das Buch liegt auf dem Tisch.", "Ich kaufe meiner Mutter Blumen.",
                "Ich bin in die Stadt gegangen.", "Ich habe der Frau geholfen.", "Ich warte auf den Bus.", "Der Mann sieht den Hund.",
                "Den Mann sehe ich nicht.", "Ich gehe in den Park.", "Er ist ein guter Lehrer."};
        for (String r : caseRight) eq(0, LearnerCheck.check(r, Lang.DE, w).size(), "case right: " + r);
        is = LearnerCheck.check("Er fährt mit der Bus.", Lang.DE, w);
        eq("de-prep-dative", LearnerCheck.lesson(is.get(0).rule), "the dative prepositions' lesson");
        ok(is.get(0).persian.contains("بعد از «mit» همیشه حالت Dativ می‌آید"), "the case named in Persian");

        // English: the two mistakes LanguageTool lets pass
        eq("I saw him yesterday.", fixedEn("I have seen him yesterday."), "past with a finished time");
        eq("People are nice.", fixedEn("People is nice."), "people is plural");
        eq(0, EnglishCheck.check("I have lived here since 2010.").size(), "since: the perfect is right");
        eq(0, EnglishCheck.check("A person is nice.").size(), "a singular noun");

        // LanguageTool's findings explained in Persian: by rule, else by category
        Exercises.Issue sp = new Exercises.Issue(0, 3, "Möglicher Tippfehler gefunden.", new ArrayList<>(), "GERMAN_SPELLER_RULE");
        eq("احتمالاً املای این کلمه درست نیست.", CheckMessages.persian(sp), "spelling");
        Exercises.Issue g = new Exercises.Issue(0, 3, "x", new ArrayList<>(), "SOME_NEW_RULE");
        eq(null, CheckMessages.persian(g), "an unknown rule without a category");
        g.category = "GRAMMAR";
        eq("احتمالاً اینجا یک اشتباه گرامری هست.", CheckMessages.persian(g), "an unknown grammar rule");
        List<Exercises.Issue> parsed = Exercises.parseCheck("{\"matches\":[{\"offset\":0,\"length\":3,\"message\":\"m\",\"replacements\":[],"
                + "\"rule\":{\"id\":\"DE_CASE\",\"category\":{\"id\":\"CASING\"}}}]}");
        eq("CASING", parsed.get(0).category, "the category read");
    }

    static String fixedEn(String s) {
        String out = s;
        List<Exercises.Issue> is = new ArrayList<>(EnglishCheck.check(s));
        is.sort((x, y) -> Integer.compare(y.offset, x.offset));
        for (Exercises.Issue i : is) out = out.substring(0, i.offset) + i.replacements.get(0) + out.substring(i.offset + i.length);
        return out;
    }

    /** Review: every due word counted (not 99 at most), and one language or one folder to choose. */
    static void reviewScope() throws IOException {
        java.io.File f = java.io.File.createTempFile("review", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        nb.addFolder("Class");
        long now = 1_000_000L;
        for (int i = 0; i < 70; i++) nb.save(Lang.DE, "Wort" + i, "word " + i, i < 30 ? "Class" : "", now);
        for (int i = 0; i < 50; i++) nb.save(Lang.EN, "word" + i, "واژه " + i, "", now);
        eq(120, nb.due(null, null, now + 1, Integer.MAX_VALUE).size(), "all 120 due, not 99");
        eq(70, nb.due(null, Lang.DE, null, now + 1, Integer.MAX_VALUE).size(), "German only");
        eq(50, nb.due(null, Lang.EN, null, now + 1, Integer.MAX_VALUE).size(), "English only");
        eq(30, nb.due("Class", null, null, now + 1, Integer.MAX_VALUE).size(), "one folder");
        for (Notebook.Card c : nb.due(null, Lang.EN, null, now + 1, 20)) ok(c.lang == Lang.EN, "an English card");
        f.delete();
    }

    /** 1.70: no service reachable → the on-device translation; a service that answered "nothing" → none. */
    static void offlineFallback() {
        Engine down = new Engine((url, t) -> { throw new java.net.UnknownHostException("no network"); });
        down.total = 400;
        down.backupMin = 200;
        List<Lang> asked = new java.util.ArrayList<>();
        down.fallback = (q, src, now) -> {
            asked.add(src);
            List<Lookup.Result> rs = new java.util.ArrayList<>();
            for (Lang t : src.targets()) rs.add(new Lookup.Result(t, "x-" + t.code, new java.util.ArrayList<>()));
            return new Lookup(q, src, rs, "On-device translation", now);
        };
        try {
            Lookup l = down.translate("Haus", Lang.DE, Services.GOOGLE, 5);
            eq("On-device translation", l.service, "offline: translated on the phone");
            eq("x-fa", l.result(Lang.FA).text, "offline: the phone's Persian");
            eq("[DE]", asked.toString(), "offline: the chosen language is passed");
            down.translate("خانه", null, Services.GOOGLE, 5);
            eq(Lang.FA, asked.get(1), "offline: Persian letters say Persian");
        } catch (Engine.Failure e) {
            ok(false, "offline: fallback used " + e);
        }
        Engine none = new Engine((url, t) -> { throw new java.net.UnknownHostException("no network"); });
        none.total = 400;
        none.backupMin = 200;
        try {
            none.translate("Haus", Lang.DE, Services.GOOGLE, 5);
            ok(false, "offline: no fallback → failure");
        } catch (Engine.Failure e) {
            ok(e.offline, "offline: no fallback → offline failure");
        }
        // the phone's translation failing too keeps the services' failure
        Engine both = new Engine((url, t) -> { throw new java.net.UnknownHostException("no network"); });
        both.total = 400;
        both.backupMin = 200;
        both.fallback = (q, src, now) -> { throw new IOException("no offline models"); };
        try {
            both.translate("Haus", Lang.DE, Services.GOOGLE, 5);
            ok(false, "offline: failing fallback → failure");
        } catch (Engine.Failure e) {
            ok(e.offline, "offline: failing fallback → still offline");
        }
    }

    /** 1.70: FSRS scheduling; older cards keep their progress. */
    static void fsrs() {
        long day = Notebook.DAY, t0 = 1_000_000_000_000L;
        // recall falls with time, 90% after one stability
        ok(Math.abs(Fsrs.recall(10, 10) - 0.9) < 0.001, "fsrs: 90% after S days");
        eq(10.0, Fsrs.interval(10), "fsrs: interval = stability at 90%");
        ok(Fsrs.initDifficulty(Fsrs.AGAIN) > Fsrs.initDifficulty(Fsrs.EASY), "fsrs: again → harder");
        // a word always known grows faster than a word often forgotten
        Notebook.Card easy = card(), hard = card();
        long t = t0;
        Notebook.grade(easy, Notebook.GOOD, t);
        Notebook.grade(hard, Notebook.AGAIN, t);
        Notebook.grade(hard, Notebook.GOOD, t + 10 * Notebook.MINUTE);
        for (int i = 0; i < 4; i++) {
            Notebook.grade(easy, Notebook.GOOD, easy.due);
            Notebook.grade(hard, Notebook.GOOD, hard.due);
        }
        ok(easy.interval > hard.interval, "fsrs: known word further than a forgotten one: " + easy.interval + " > " + hard.interval);
        ok(easy.difficulty < hard.difficulty, "fsrs: difficulty follows the lapses");
        ok(easy.interval <= Fsrs.MAX_DAYS, "fsrs: capped");
        // remembered after a long time (late) → pushed out further than on time
        Notebook.Card a = card(), b = card();
        Notebook.grade(a, Notebook.GOOD, t0);
        Notebook.grade(b, Notebook.GOOD, t0);
        Notebook.grade(a, Notebook.GOOD, t0 + day);
        Notebook.grade(b, Notebook.GOOD, t0 + day);
        Notebook.grade(a, Notebook.GOOD, a.due);
        Notebook.grade(b, Notebook.GOOD, b.due + 20 * day);
        ok(b.stability > a.stability, "fsrs: a late success counts more");
        // an older card (×2.5 intervals) keeps its progress: about its interval again
        Notebook.Card old = card();
        old.reps = 4;
        old.interval = 15;
        old.due = t0;
        Notebook.migrate(old);
        eq(t0 - 15 * day, old.last, "fsrs: older card's last review");
        Notebook.grade(old, Notebook.GOOD, t0);
        ok(old.interval > 15 && old.interval < 80, "fsrs: older card goes on from its interval: " + old.interval);
        // saved and read back
        java.io.File f;
        try {
            f = java.io.File.createTempFile("fsrs", ".json");
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        f.delete();
        Notebook n = new Notebook(f);
        n.save(Lang.DE, "Haus", "house", "", t0);
        Notebook.Card c = n.get(Lang.DE, "Haus");
        n.answer(c, Notebook.GOOD, t0);
        n.answer(c, Notebook.GOOD, t0 + day);
        Notebook.Card r = new Notebook(f).get(Lang.DE, "Haus");
        ok(r != null && Math.abs(r.stability - c.stability) < 0.001 && r.last == c.last
                && Math.abs(r.difficulty - c.difficulty) < 0.001, "fsrs: state kept in the file");
        f.delete();
    }

    static Notebook.Card card() {
        Notebook.Card c = new Notebook.Card();
        c.lang = Lang.DE;
        c.word = "x";
        c.back = "y";
        return c;
    }

    /** 1.70: review modes — typed answers and sentences with a gap. */
    static void reviewModes() {
        ReviewModes.Cloze z = ReviewModes.cloze("Ich gehe nach Hause.", "gehen", Lang.DE);
        ok(z != null && z.answer.equals("gehe") && z.gapped().equals("Ich _____ nach Hause."), "cloze: a form of the verb");
        z = ReviewModes.cloze("Das Haus ist alt.", "das Haus", Lang.DE);
        ok(z != null && z.answer.equals("Haus"), "cloze: the noun without its article");
        z = ReviewModes.cloze("She likes houses.", "house", Lang.EN);
        ok(z != null && z.answer.equals("houses"), "cloze: English plural");
        eq(null, ReviewModes.cloze("Er schläft.", "Haus", Lang.DE), "cloze: word not there");
        eq(null, ReviewModes.cloze("Das ist ein Geheimnis und geheim.", "gehen", Lang.DE), "cloze: geheim is not a form of gehen");
        eq("walked", ReviewModes.cloze("We walked home.", "walk", Lang.EN).answer, "cloze: walked for walk");
        eq("arbeitete", ReviewModes.cloze("Er arbeitete lange.", "arbeiten", Lang.DE).answer, "cloze: arbeitete");
        eq("stopped", ReviewModes.cloze("The bus stopped here.", "stop", Lang.EN).answer, "cloze: stopped");
        eq("planned", ReviewModes.cloze("We planned it.", "plan", Lang.EN).answer, "cloze: planned");
        z = ReviewModes.cloze("I want to give up.", "to give up", Lang.EN);
        eq(null, z, "cloze: phrases are not gapped");
        eq(Dictation.Grade.RIGHT, ReviewModes.check("Haus", null, "das Haus", Lang.DE, null).grade, "type: article may be typed");
        eq(Dictation.Grade.RIGHT, ReviewModes.check("Haus", null, "Haus", Lang.DE, null).grade, "type: or left out");
        eq(Dictation.Grade.ALMOST, ReviewModes.check("Haus", null, "haus", Lang.DE, null).grade, "type: German capital");
        eq(Dictation.Grade.ALMOST, ReviewModes.check("gehe", "gehen", "gehen", Lang.DE, null).grade, "sentence: the dictionary form is almost");
        eq(ReviewModes.NOTE_FORM, ReviewModes.check("gehe", "gehen", "gehen", Lang.DE, null).note, "sentence: told why");
        eq(Dictation.Grade.WRONG, ReviewModes.check("Haus", null, "Hund", Lang.DE, null).grade, "type: wrong word");
        eq(Notebook.AGAIN, ReviewModes.suggested(Dictation.Grade.WRONG), "wrong → again");
        eq(Notebook.GOOD, ReviewModes.suggested(Dictation.Grade.ALMOST), "almost → good");
        Notebook.Card c = card();
        eq(ReviewModes.FLASH, ReviewModes.forCard(ReviewModes.MIXED, c, true, true), "mixed: a new word as a flashcard");
        c.reps = 3;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 10; i++) {
            c.reps = 3 + i;
            int m = ReviewModes.forCard(ReviewModes.MIXED, c, false, false);
            ok(m != ReviewModes.LISTEN && m != ReviewModes.SENTENCE, "mixed: no listening without a voice, no sentence without one");
            seen.add(ReviewModes.forCard(ReviewModes.MIXED, c, true, true));
        }
        ok(seen.size() >= 4, "mixed: the modes change " + seen);
        eq(ReviewModes.TYPE, ReviewModes.forCard(ReviewModes.LISTEN, c, false, true), "listen without a voice → type");
        eq(ReviewModes.TYPE, ReviewModes.forCard(ReviewModes.SENTENCE, c, true, false), "sentence without one → type");
    }

    /** 1.70: the reader — web pages, EPUB books, pages, known share, the library. */
    static void shadowing() {
        List<String> g = java.util.Arrays.asList("ich gehe heute in die Stadt", "ich gehe heute in die statt");
        Shadowing.Result r = Shadowing.score("Ich gehe heute in die Stadt.", g, Lang.DE);
        eq(100, r.percent, "shadowing: all heard");
        eq("ich gehe heute in die Stadt", r.heard, "shadowing: the best guess");
        r = Shadowing.score("Ich gehe heute in die Stadt.", java.util.Collections.singletonList("ich gehe in die Stadt"), Lang.DE);
        eq(Shadowing.MISSED, r.marks[2], "shadowing: a word left out is missed");
        eq(83, r.percent, "shadowing: 5 of 6");
        r = Shadowing.score("Wir wohnen in der Bahnhofstraße.", java.util.Collections.singletonList("wir wohnen in der Bahnhof Strasse"), Lang.DE);
        eq(100, r.percent, "shadowing: a compound heard as two words, ß as ss");
        r = Shadowing.score("Der Zug kommt um 7 Uhr.", java.util.Collections.singletonList("der Zug kommt um sieben Uhr"), Lang.DE);
        eq(100, r.percent, "shadowing: a number written as a word");
        r = Shadowing.score("Der Zug kommt um sieben Uhr.", java.util.Collections.singletonList("der Zug kommt um 7 Uhr"), Lang.DE);
        eq(100, r.percent, "shadowing: a word written as a number");
        r = Shadowing.score("I'm going to the supermarket.", java.util.Collections.singletonList("I'm going to the supermarkets"), Lang.EN);
        eq(Shadowing.CLOSE, r.marks[4], "shadowing: a long word a sound off is close");
        eq(90, r.percent, "shadowing: close counts half");
        r = Shadowing.score("Das Haus ist groß.", java.util.Collections.singletonList("das Hans ist groß"), Lang.DE);
        eq(Shadowing.MISSED, r.marks[1], "shadowing: a short word a sound off is another word");
        r = Shadowing.score("Das ist gut.", java.util.Collections.singletonList("gut das ist"), Lang.DE);
        ok(r.percent < 100 && r.percent >= 60, "shadowing: words in another order count once " + r.percent);
        r = Shadowing.score("Das ist gut.", new ArrayList<>(), Lang.DE);
        eq(0, r.percent, "shadowing: nothing heard");
        eq(3, r.marks.length, "shadowing: every word marked");
        r = Shadowing.score("Das ist gut.", java.util.Collections.singletonList("also das ist wirklich gut ja"), Lang.DE);
        // "wirklich" is not in the sentence: half a word; also, ja are what one says while thinking
        eq(83, r.percent, "shadowing: a word more costs half a word, a filler nothing");
        eq("[wirklich]", r.extra.toString(), "shadowing: the word more");
        eq(3, Shadowing.band(95), "band");
        eq(2, Shadowing.band(70), "band");
        eq(1, Shadowing.band(45), "band");
        eq(0, Shadowing.band(10), "band");
    }

    static void usage() {
        List<List<String>> auf = Usage.verbForms(Conjugation.of(Lang.DE, "aufstehen"));
        ok(auf.contains(java.util.Arrays.asList("stehe", "auf")), "usage: aufstehen has stehe … auf " + auf);
        ok(auf.contains(java.util.Collections.singletonList("aufgestanden")), "usage: aufstehen has aufgestanden");
        ok(auf.contains(java.util.Collections.singletonList("aufzustehen")), "usage: aufstehen has aufzustehen");
        for (List<String> f : auf) ok(!f.contains("bin") && !f.contains("ist") && !f.contains("sie"), "usage: no auxiliaries " + f);
        eq(2, Usage.find("Ich stehe jeden Tag um sieben Uhr auf.", auf).size(), "usage: a split verb is found in both parts");
        eq(0, Usage.find("Ich stehe hier, auf dem Platz.", auf).size(), "usage: not across a comma");
        eq(1, Usage.find("Er ist früh aufgestanden.", auf).size(), "usage: the participle");
        String q = Usage.query(auf);
        ok(q.contains("=aufgestanden") && q.matches(".*\\(\\(=[^()]*=stehe[^()]*\\) =auf\\).*"), "usage: query groups the split forms: " + q);
        List<List<String>> freuen = Usage.verbForms(Conjugation.of(Lang.DE, "sich freuen"));
        for (List<String> f : freuen) ok(!f.contains("mich") && !f.contains("sich"), "usage: no reflexive pronoun " + f);
        ok(Usage.find("Wir freuen uns sehr.", freuen).size() == 1, "usage: a reflexive verb");
        List<List<String>> up = Usage.verbForms(Conjugation.of(Lang.EN, "give up"));
        ok(up.contains(java.util.Arrays.asList("gave", "up")), "usage: give up has gave up " + up);
        eq(2, Usage.find("She never gave it up.", up).size(), "usage: a phrasal verb with its object between");
        eq(0, Usage.find("He gave me a cup.", up).size(), "usage: give alone is not give up");
        List<List<String>> haus = Usage.germanNounForms("das Haus", java.util.Collections.singletonList("Häuser"));
        ok(Usage.flat(haus).containsAll(java.util.Arrays.asList("Haus", "Hauses", "Häuser", "Häusern")), "usage: noun forms " + haus);
        eq(1, Usage.find("In den Häusern ist es warm.", haus).size(), "usage: dative plural");
        List<List<String>> city = Usage.englishNounForms("city");
        ok(Usage.flat(city).contains("cities"), "usage: English plural");
        int[] s = Usage.find("Big cities are loud.", city).get(0);
        eq("cities", "Big cities are loud.".substring(s[0], s[1]), "usage: the span");
    }

    static void reading() {
        String html = "<html><head><title>Ignored</title><meta property=\"og:title\" content=\"Der Wald im Herbst\">"
                + "<script>var x = '<p>no</p>';</script><style>p{}</style></head><body><nav><p>Home News Sport Weather Contact us now please</p></nav>"
                + "<article><h1>Der Wald</h1><p>Im Herbst werden die Bl&auml;tter gelb und fallen von den B&#228;umen.</p>"
                + "<p>Menu</p><li>Die Tiere sammeln Futter f&uuml;r den langen Winter.</li></article><footer><p>Copyright by the very big company 2026</p></footer></body></html>";
        String[] r = Reading.fromHtml(html);
        eq("Der Wald im Herbst", r[0], "html: og:title");
        eq("Der Wald\n\nIm Herbst werden die Blätter gelb und fallen von den Bäumen.\n\nDie Tiere sammeln Futter für den langen Winter.",
                r[1], "html: the article's sentences, not menus, scripts or footers");
        StringBuilder big = new StringBuilder("<html><body><nav><p>Menu one two three four five six</p>");
        for (int i = 0; i < 40000; i++) big.append("<p>Das ist der Satz Nummer ").append(i).append(" in diesem langen Text.\n<li>x");
        long t0 = System.nanoTime();
        String[] bigR = Reading.fromHtml(big.toString());
        ok((System.nanoTime() - t0) / 1_000_000 < 3000, "html: unclosed <p> and <nav> on a 2 MB page read fast");
        ok(bigR[1].startsWith("Menu one two three four five six\n\nDas ist der Satz Nummer 0 in diesem langen Text."), "html: an unclosed <nav> hides nothing, an unclosed <p> ends at the next");
        eq("Erster Absatz hat genug Wörter hier drin.\n\nZweiter Absatz hat auch genug Wörter drin.",
                Reading.fromHtml("<div>Erster Absatz hat genug Wörter hier drin.<!-- <p>no comment here at all please</p> --><div>Zweiter Absatz hat auch genug Wörter drin.</div></div>")[1],
                "html: a page without paragraphs, comments left out");
        eq("Das ist der Haupttext der Seite mit genug Wörtern.", Reading.fromHtml("<main><p>Das ist der Haupttext der Seite mit genug Wörtern.</p></main>"
                + "<aside><article><p>Teaser text that is long enough to count yes.</p></article></aside><script>var a='<article><p>no no no no no no</p></article>';</script>")[1],
                "html: an article in an aside or a script is not the page's article");
        eq("This is a long sentence with more than six words here.\n\nShort words make a sentence of six words too.",
                Reading.fromHtml("<blockquote><div>This is a long sentence with more than six words here.</div></blockquote><ul><li><span>Short</span> <div>words make a sentence of six words too.</div></li></ul>")[1],
                "html: a div inside a quotation or a list item is part of it");
        eq("Klicken Sie hier und lesen Sie dann bitte weiter.", Reading.fromHtml("<p>Klicken Sie hier <button>OK</button> und lesen Sie dann bitte weiter.</p>")[1],
                "html: a button inside a sentence is cut out of it");
        eq("Ein Satz mit einem Kommentar darin und genug Wörtern.", Reading.fromHtml("<p>Ein Satz mit einem <!-- a > b --> Kommentar darin und genug Wörtern.</p>")[1],
                "html: a comment with > inside");
        StringBuilder bad = new StringBuilder("<p>Ein guter Satz mit genug Wörtern steht hier.</p>");
        for (int i = 0; i < 20000; i++) bad.append("<button>x<form>y");
        bad.append("</button></form>");
        long t1 = System.nanoTime();
        Reading.fromHtml(bad.toString());
        ok((System.nanoTime() - t1) / 1_000_000 < 3000, "html: many unclosed buttons and forms read fast");
        StringBuilder raw = new StringBuilder("<p>Ein guter Satz mit genug Wörtern steht hier.</p>");
        for (int i = 0; i < 100000; i++) raw.append("<script>x<style>y<a ");
        long t2 = System.nanoTime();
        Reading.fromHtml(raw.toString());
        ok((System.nanoTime() - t2) / 1_000_000 < 3000, "html: unclosed scripts, styles and tags read fast");
        eq("Ein Kommentar mit genug Wörtern steht hier eins.\n\nDer Haupttext hat genug Wörter im ersten Absatz.\n\nDer Haupttext hat genug Wörter im zweiten Absatz.\n\nEin Kommentar mit genug Wörtern steht hier zwei.",
                Reading.fromHtml("<article><p>Ein Kommentar mit genug Wörtern steht hier eins.</p></article><div><p>Der Haupttext hat genug Wörter im ersten Absatz.</p>"
                        + "<p>Der Haupttext hat genug Wörter im zweiten Absatz.</p></div><article><p>Ein Kommentar mit genug Wörtern steht hier zwei.</p></article>")[1],
                "html: short articles (comments) do not replace the page's text");
        eq("a & b — “c”", Reading.entities("a &amp; b &mdash; &#x201C;c&#8221;"), "html: entities");
        eq("Ü".getBytes(java.nio.charset.StandardCharsets.UTF_8).length, 2, "utf8");
        eq("Größe", Reading.decode("<meta charset=\"iso-8859-1\">Größe".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)).replaceAll("^<[^>]+>", ""), "decode: Latin-1 page");
        eq("Größe", Reading.decode("Größe".getBytes(java.nio.charset.StandardCharsets.UTF_8)), "decode: UTF-8");
        eq("Der Verkehr ist dicht - sehr.", Reading.joinLines(java.util.Arrays.asList("Der Ver-", "kehr ist dicht -", "sehr.")), "pdf lines: hyphen joined, dash kept");
        eq("OEBPS/Text/ch1.xhtml", Reading.resolve("OEBPS/content/", "../Text/ch1.xhtml#p2"), "epub: relative path");
        // a small EPUB
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(bo)) {
                String[][] files = {
                        {"mimetype", "application/epub+zip"},
                        {"META-INF/container.xml", "<container><rootfiles><rootfile full-path=\"OEBPS/content.opf\"/></rootfiles></container>"},
                        {"OEBPS/content.opf", "<package><metadata><dc:title>Kleines Buch</dc:title></metadata><manifest>"
                                + "<item id=\"c2\" href=\"Text/two.xhtml\" media-type=\"application/xhtml+xml\"/>"
                                + "<item id=\"c1\" href=\"Text/one.xhtml\" media-type=\"application/xhtml+xml\"/></manifest>"
                                + "<spine><itemref idref=\"c1\"/><itemref idref=\"c2\"/></spine></package>"},
                        {"OEBPS/Text/one.xhtml", "<html><body><p>Das ist der erste Satz im Buch hier.</p></body></html>"},
                        {"OEBPS/Text/two.xhtml", "<html><body><p>Und das ist der zweite Satz danach.</p></body></html>"}};
                for (String[] f : files) {
                    z.putNextEntry(new java.util.zip.ZipEntry(f[0]));
                    z.write(f[1].getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    z.closeEntry();
                }
            }
            String[] b = Reading.fromEpub(new java.io.ByteArrayInputStream(bo.toByteArray()));
            eq("Kleines Buch", b[0], "epub: title");
            eq("Das ist der erste Satz im Buch hier.\n\nUnd das ist der zweite Satz danach.", b[1], "epub: chapters in the spine's order");
        } catch (IOException e) {
            ok(false, "epub: " + e);
        }
        // pages of about 350 words, at paragraph ends
        StringBuilder t = new StringBuilder();
        for (int i = 0; i < 12; i++) t.append(i > 0 ? "\n\n" : "").append("Wort ".repeat(100).trim()).append('.');
        List<String> pages = Reading.pages(t.toString());
        eq(4, pages.size(), "pages: 1200 words in pages of up to 350");
        ok(pages.stream().allMatch(p -> Reading.count(p) <= 350), "pages: none too long");
        // known share: names not counted
        Reading.Stats st = Reading.stats("Anna sieht den Hund. Der Hund schläft.", w -> w.equals("Anna") ? Reading.Status.NAME
                : w.equals("Hund") ? Reading.Status.NEW : w.equals("schläft") ? Reading.Status.LEARNING : Reading.Status.KNOWN);
        eq(7, st.words, "stats: words");
        eq(1, st.newWords, "stats: different new words");
        eq(67, st.percent(), "stats: known or learning share without names (4 of 6)");
        eq("Der Hund schläft.", Reading.sentenceAt("Anna sieht den Hund. Der Hund schläft. Gut!", 26), "sentence of a word");
        java.util.Set<String> de = new java.util.HashSet<>(java.util.Arrays.asList("der", "hund", "und", "die", "katze", "ist", "gross")),
                en = new java.util.HashSet<>(java.util.Arrays.asList("the", "dog", "and", "cat", "is", "big"));
        eq(Lang.DE, Reading.language("Der Hund und die Katze", de::contains, en::contains), "language: German");
        eq(Lang.EN, Reading.language("The dog and the cat is big", de::contains, en::contains), "language: English");
        eq(Lang.FA, Reading.language("سگ و گربه", de::contains, en::contains), "language: Persian");
        eq(null, Reading.language("Le chien et le chat", de::contains, en::contains), "language: neither");
        // the library keeps texts and known words
        try {
            java.io.File dir = java.nio.file.Files.createTempDirectory("reader").toFile();
            Library lib = new Library(dir);
            Library.Item i = lib.add("", "https://example.org/a", Lang.DE, "Der Hund schläft im Garten unter dem Baum.", 5);
            lib.setKnown(Lang.DE, "Hund", true);
            lib.update(i, 2, 7, 88, 9);
            Library back = new Library(dir);
            eq(1, back.items().size(), "library: kept");
            Library.Item j = back.items().get(0);
            eq("Der Hund schläft im Garten unter dem Baum.", j.title, "library: title from the first words");
            ok(j.page == 2 && j.pages == 7 && j.percent == 88, "library: place and share kept");
            eq("Der Hund schläft im Garten unter dem Baum.", back.text(j), "library: text kept");
            ok(back.isKnown(Lang.DE, "hund") && !back.isKnown(Lang.EN, "hund"), "library: known words per language");
            for (int k = 0; k < Library.MAX_TEXTS + 3; k++) back.add("t" + k, "", Lang.EN, "Some text here.", 10 + k);
            eq(Library.MAX_TEXTS, back.items().size(), "library: the oldest go");
        } catch (IOException e) {
            ok(false, "library: " + e);
        }
    }

    /** 1.71: cheat sheets — the file is sound, every lesson link exists, both languages have sheets; the parser. */
    /**
     * ML Kit does not start itself (the manifest removes its provider, for a faster app start): every source file
     * that calls ML Kit must start it through MlKitStart first. Without it, a feature works only after another one
     * happened to start ML Kit (1.70: offline download failed with "MlKitContext has not been initialized").
     */
    static void mlKitStarted() throws IOException {
        java.io.File dir = new java.io.File(A).getParentFile();
        java.io.File src = new java.io.File(dir, "java/io/github/samaliyan/trilingo");
        String manifest = new String(java.nio.file.Files.readAllBytes(new java.io.File(dir, "AndroidManifest.xml").toPath()), "UTF-8");
        boolean removed = manifest.matches("(?s).*MlKitInitProvider\"[^>]*tools:node=\"remove\".*");
        int users = 0;
        for (java.io.File f : src.listFiles((d, n) -> n.endsWith(".java"))) {
            if (f.getName().equals("MlKitStart.java")) continue;
            String code = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
            if (!code.matches("(?s).*(RemoteModelManager|Translation\\.getClient|TextRecognition\\.getClient|com\\.google\\.mlkit\\.vision).*")) continue;
            users++;
            ok(!removed || code.contains("MlKitStart.ensure("), f.getName() + " starts ML Kit before using it");
            ok(!code.contains("MlKit.initialize("), f.getName() + " starts ML Kit only through MlKitStart");
        }
        ok(users >= 3, "ML Kit users found (" + users + ")");
    }

    static void cheatSheets() throws IOException {
        java.io.File[] files = new java.io.File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> lessons = new ArrayList<>();
        for (int i = 0; i < files.length; i++) lessons.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(lessons);
        List<CheatSheets.Sheet> all = CheatSheets.parse(new FileInputStream(A + "cheatsheets.txt"));
        eq(Collections.emptyList(), CheatSheets.check(all, g), "cheat sheets sound");
        ok(CheatSheets.of(all, Lang.DE).size() >= 10, "German cheat sheets");
        ok(CheatSheets.of(all, Lang.EN).size() >= 10, "English cheat sheets");
        for (CheatSheets.Sheet s : all) for (CheatSheets.Block b : s.blocks)
            if (b.table) for (String[] r : b.rows) for (String c : r) ok(!c.contains("*"), s.id + ": marks taken out of " + c);
        List<CheatSheets.Sheet> p = CheatSheets.parse(Arrays.asList("# note", "=== de-x", "level: A1", "title.fa: ت", "title.en: T",
                "title.de: T", "see: de-a, de-b", "--- table", "caption.fa: ک", "caption.en: C", "caption.de: C", "der | *den*", "x | y",
                "--- tip", "fa: نکته", "en: Tip", "--- table", "a | b | c", "=== en-y", "title.en: Y"));
        eq(2, p.size(), "two sheets");
        CheatSheets.Sheet x = p.get(0);
        eq(Lang.DE, x.lang, "language from the id");
        eq(Arrays.asList("de-a", "de-b"), x.see, "lessons");
        eq(3, x.blocks.size(), "blocks in order");
        eq(2, x.tables(), "tables");
        eq("den", x.blocks.get(0).rows.get(0)[1], "marks taken out");
        eq("*den*", x.blocks.get(0).marked.get(0)[1], "marks kept as written");
        eq("C", x.blocks.get(0).caption(Lang.DE), "caption");
        eq("Tip", x.blocks.get(1).tip(Lang.DE), "a tip falls back to English");
        List<String> problems = CheatSheets.check(p, null);
        ok(problems.contains("de-x: tip without de"), "a tip needs every language: " + problems);
        ok(problems.contains("de-x: a table needs a header and a row"), "one-row table found");
        ok(problems.contains("en-y: no table"), "sheet without a table found");
        eq(Lang.EN, p.get(1).lang, "English sheet");
    }

    /** Faults found by the full review: each stays fixed. */
    static void auditFixes() throws IOException {
        // words saved together count as new words of the day, as a word saved alone
        java.io.File f = java.io.File.createTempFile("notebook", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        long t = System.currentTimeMillis(), today = Progress.day(t);
        eq(3, nb.saveAll(Lang.DE, Arrays.asList("Haus", "Baum", "Tisch"), w -> "x", "", t), "three saved together");
        eq(3, nb.progress.on(today, Progress.SAVED), "each counts for the day");
        nb.save(Lang.DE, "Hund", "dog", "", t);
        nb.unsave(Lang.DE, "Baum");
        eq(3, nb.progress.on(today, Progress.SAVED), "one taken back: the others still count");
        eq(0, nb.saveAll(Lang.DE, Arrays.asList("Haus"), w -> "x", "", t), "saved already: not new");
        eq(3, nb.progress.on(today, Progress.SAVED), "and not counted again");

        // a review days ahead is due from the start of its day
        long evening = Progress.dayStart(t) + 20 * 3_600_000L + 15 * 60_000L;
        Notebook.Card c = nb.get(Lang.DE, "Haus");
        nb.answer(c, Fsrs.GOOD, evening);
        ok(c.due > evening && c.due <= evening + Notebook.DAY, "due the next day");
        ok(c.due >= evening + 8 * 3_600_000L && c.due < Progress.dayStart(evening) + Notebook.DAY + 6 * 3_600_000L, "early that day, some hours after the answer");
        Notebook.Card late = nb.get(Lang.DE, "Hund");
        nb.answer(late, Fsrs.GOOD, Progress.dayStart(t) + 23 * 3_600_000L + 50 * 60_000L);
        ok(late.due >= Progress.dayStart(t) + Notebook.DAY + 7 * 3_600_000L, "answered just before midnight: not there again at once");
        eq("1 day", Notebook.preview(nb.get(Lang.DE, "Tisch"), evening)[1], "the button still says 1 day");

        // a number too big for JSON is refused (it was read as Infinity and written back as a bare word)
        for (String bad : new String[]{"1e999", "-1e999", "{\"a\":1e400}", "\"\\u-123\"", "\"\\u+123\""}) {
            boolean thrown = false;
            try {
                Json.parse(bad);
            } catch (IllegalArgumentException e) {
                thrown = true;
            }
            ok(thrown, "refused: " + bad);
        }
        eq(1e300, Json.parse("1e300"), "a big finite number is read");

        // a backup's grammar progress never lowers a lesson's best result
        GrammarProgress mine = new GrammarProgress(null), theirs = new GrammarProgress(null);
        mine.finish("l", 10, 10, t);
        theirs.finish("l", 7, 10, t - 40 * GrammarProgress.DAY);
        theirs.finish("l", 7, 10, t - 30 * GrammarProgress.DAY);      // a review passed: it got further
        ok(theirs.get("l").rank() > mine.get("l").rank(), "the backup's copy got further");
        mine.merge(theirs.toJson());
        eq(10, mine.get("l").best, "the better result is kept");
        eq(3, mine.stars("l"), "stars do not go down");
        eq(t - 40 * GrammarProgress.DAY, mine.get("l").completed, "the first finish is kept");
        mine.merge("[]");
        mine.merge("{\"lessons\":5");
        eq(10, mine.get("l").best, "a damaged section changes nothing");

        // a page that never closes its tags is read fast
        StringBuilder page = new StringBuilder();
        for (int i = 0; i < 60_000; i++) page.append("<title>");
        long start = System.nanoTime();
        Reading.fromHtml(page.toString());
        StringBuilder tag = new StringBuilder("<p>text</p><");
        for (int i = 0; i < 300_000; i++) tag.append('a');
        Reading.fromHtml(tag.toString());
        StringBuilder open = new StringBuilder("<p>");
        for (int i = 0; i < 100_000; i++) open.append("a <");
        Reading.fromHtml(open.append("</p>").toString());
        ok((System.nanoTime() - start) / 1_000_000 < 4000, "unclosed tags: " + (System.nanoTime() - start) / 1_000_000 + " ms");
        eq("Der Titel", Reading.fromHtml("<html><head><TITLE lang=de>Der  Titel</TITLE></head><body><p>x</p></body></html>")[0], "the title is still found");
        eq("", Reading.fromHtml("<title>never closed<p>text</p>")[0], "no end: no title");

        // numbers: "ein" inside a bigger number, the zeros after the point in Persian
        eq("einhunderteintausend", Numbers.words(101_000, Lang.DE), "101 000");
        eq("zweihunderteintausendeins", Numbers.words(201_001, Lang.DE), "201 001");
        eq(101_000L, Numbers.valueOf("einhunderteintausend"), "and read back");
        eq(21_000L, Numbers.valueOf("einundzwanzigtausend"), "21 000 read");
        eq("einundzwanzig Millionen", Numbers.words(21_000_000, Lang.DE), "21 000 000");
        eq("eintausendeins", Numbers.words(1001, Lang.DE), "1001");
        eq("elftausend", Numbers.words(11_000, Lang.DE), "11 000");
        eq("سه ممیز صفر پنج", Numbers.decimalWords("3.05", Lang.FA), "3.05 in Persian");
        eq("سه ممیز پنج", Numbers.decimalWords("3.5", Lang.FA), "3.5 in Persian");
        eq("صفر ممیز صفر پنج", Numbers.decimalWords("0,05", Lang.FA), "0,05 in Persian");

        // dictation: a letter whose lower case is longer, Persian typed with Arabic letters
        ok(Dictation.check("İstanbul ist groß.", "Istanbul ist gros", Lang.DE) != null, "no failure on İ");
        eq(Dictation.Grade.RIGHT, Dictation.check("کتاب خوبی است؟", "كتاب خوبي است", Lang.FA).grade, "Arabic keyboard, Persian text");
        eq(Dictation.Grade.RIGHT, Dictation.check("می‌روم", "میروم", Lang.FA).grade, "the half-space does not count");

        // a verb form: another form of the verb is wrong, a typing slip is still "almost"
        WordQuiz.Question du = new WordQuiz.Question(WordQuiz.VERB, Lang.DE, "du ___", "machen · Present", "machst",
                Collections.singletonList("machst"), Collections.emptyList(), "machen");
        eq(WordQuiz.WRONG, WordQuiz.check(du, "macht"), "another person's form");
        eq(WordQuiz.WRONG, WordQuiz.check(du, "mache"), "another person's form");
        eq(WordQuiz.ALMOST, WordQuiz.check(du, "machsst"), "a typing slip");
        eq(WordQuiz.RIGHT, WordQuiz.check(du, "Machst"), "the form itself");
        WordQuiz.Question its = new WordQuiz.Question(WordQuiz.WRITE, Lang.EN, "", "", "it's", Collections.singletonList("it's"),
                Collections.emptyList(), "it's");
        eq(WordQuiz.RIGHT, WordQuiz.check(its, "it’s"), "the curly apostrophe");

        // plurals: a second plural in use is right, a full stop does not count
        PluralDrill.Item wort = new PluralDrill.Item("Wort", "das", "Wörter");
        eq(PluralDrill.RIGHT, PluralDrill.check("Worte", wort), "Worte");
        eq(PluralDrill.RIGHT, PluralDrill.check("die Wörter.", wort), "a full stop");
        eq(PluralDrill.WRONG, PluralDrill.check("Worts", wort), "still wrong");

        // the reader: a text without full stops is cut into pages all the same
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < 20_000; i++) list.append("wort").append(i % 7 == 0 ? "\n" : " ");
        List<String> pages = Reading.pages(list.toString());
        ok(pages.size() >= 20_000 / (Reading.PAGE_WORDS * 2), "pages: " + pages.size());
        for (String p : pages) ok(Reading.count(p) <= Reading.PAGE_WORDS * 2, "no page holds the book: " + Reading.count(p));
        ok(pages.get(0).contains("\n"), "the lines stay lines");

        // British spellings are no mistakes
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        for (String b : new String[]{"grey", "cheque", "learnt", "dreamt", "tyre", "tyres", "storey", "amongst", "kerb", "plough"})
            ok(Spelling.known(en, b), "British: " + b);
        ok(!Spelling.known(en, "greyy") && !Spelling.known(en, "lernt"), "a typo is still one");

        // Persian written with the ezafe on ه, vowel signs or Arabic letter forms is the same word
        Words fa = Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt"));
        ok(fa.known("خانه") && fa.known("کتاب") && fa.known("ایران"), "the plain words are in the list");
        for (String p : new String[]{"خانۀ", "خانهٔ", "خانه‌ی", "کِتاب", "إيران", "كتاب"}) ok(Spelling.known(fa, p), "Persian: " + p);
        ok(!Spelling.known(fa, "کتابپ"), "a typo is still one");

        // a template of bars only
        ok(Meaning.plain("x {{|}} y {{||}} z").contains("x"), "bars only: no failure");
    }
}
