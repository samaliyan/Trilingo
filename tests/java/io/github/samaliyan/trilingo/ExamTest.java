package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Practice in the form of an A1 exam (2.10): the parser, the form, the results, and the content of exam_a1.txt. */
public final class ExamTest {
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
        damaged();
        form();
        points();
        results();
        content();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ the parser

    static List<String> sample(int number) {
        return new ArrayList<>(Arrays.asList("// a comment", "## " + number,
                "== H1", "* Im Bus", ": Mann | Ist hier frei?", ": Frau | Ja, bitte.", "? Wo?", "- Im Zug.", "+ Im Bus.", "- Zu Hause.", "fa چون.", "en Because.",
                "== H2", "* Im Zug", ": Ansage | Der Zug hält hier.", "? Der Zug hält.", "= richtig", "fa چون.", "en Because.",
                "== H3", "* Arzt", ": Frau Alt | Guten Tag.", "? Wer?", "+ Frau Alt", "- Herr Alt", "- Herr Neu", "fa چون.", "en Because.",
                "== L1", "* E-Mail", "| Lieber Tom,", "| komm!", "? Tom kommt.", "= falsch", "fa چون.", "en Because.", "? Er schreibt.", "= richtig", "fa چون.", "en Because.",
                "== L2", "* Brot", "a Bäckerei / Brot", "b Kino / Filme", "? Sie möchten Brot.", "= a", "fa چون.", "en Because.",
                "== L3", "* An der Tür", "| Geschlossen", "? Es ist zu.", "= richtig", "fa چون.", "en Because.",
                "== W1", "* Anmeldung", "| Das ist Tom.", "g Land | Peru", "f Vorname | Tom;Tomas | چون. | Because.", "g Alter | 7",
                "== W2", "task de-a1-class-cafe",
                "== S1", "* Sich vorstellen", "k Name", "k Land", "m Ich heiße Tom. | من تام هستم. | My name is Tom.",
                "== S2", "* Essen | Brot", "m Essen Sie Brot? | نان می‌خورید؟ | Do you eat bread?", "m Ja. | بله. | Yes.",
                "== S3", "* Bitten | Tür", "m Die Tür, bitte. | در، لطفاً. | The door, please.", "m Gern. | حتماً. | Sure."));
    }

    static void parser() {
        Exam.Result r = Exam.parse(sample(1));
        eq(Collections.emptyList(), r.errors, "sample: no errors");
        eq(1, r.sets.size(), "one set");
        Exam.Set s = r.sets.get(0);
        eq(11, s.items(null).size(), "items");
        eq(3, s.items(Exam.LISTENING).size(), "listening");
        eq(2, s.items(Exam.WRITING).size(), "writing");
        Exam.Item h = s.part("H1").get(0);
        eq("Frau", h.turns.get(1).who, "speaker");
        eq("Ja, bitte.", h.turns.get(1).text, "said");
        eq(2, h.times(), "a conversation twice");
        eq(1, s.part("H2").get(0).times(), "an announcement once");
        Exam.Slot q = h.slots.get(0);
        eq(Arrays.asList("Im Zug.", "Im Bus.", "Zu Hause."), q.options, "answers in their order");
        eq("Im Bus.", q.answer(), "the right one");
        eq("چون.", q.why(Lang.FA), "reason in Persian");
        eq("Because.", q.why(Lang.EN), "reason in English");
        ok(q.isRight("1") && !q.isRight("0") && !q.isRight(null) && !q.isRight(""), "right or not");
        Exam.Item l = s.part("L1").get(0);
        eq(2, l.slots.size(), "two questions about one text");
        eq("falsch", l.slots.get(0).answer(), "falsch");
        eq(Arrays.asList("Kino", "Filme"), s.part("L2").get(0).offers.get(1), "an offer's lines");
        Exam.Item f = s.part("W1").get(0);
        eq(0, f.given.get(0).before, "a given field before the first");
        eq(1, f.given.get(1).before, "a given field after it");
        eq("de-a1-class-cafe", s.part("W2").get(0).task, "task");
        eq("Brot", s.part("S2").get(0).word, "card");
        eq("Ja.", s.part("S2").get(0).models.get(1).in(Lang.DE), "model answer");
        eq(null, Exam.byNumber(r.sets, 2), "no set 2");
        eq(8, Exam.slots(s.items(null)).size(), "things with a point");
    }

    /** One line changed: the set is left out with the line's number, the next one kept. */
    static void bad(String old, String now, String message) {
        List<String> l = sample(1);
        int at = l.indexOf(old);
        ok(at >= 0, "in the sample: " + old);
        if (now == null) l.remove(at);
        else l.set(at, now);
        l.addAll(sample(2));
        Exam.Result r = Exam.parse(l);
        ok(r.sets.size() == 1 && r.sets.get(0).number == 2, old + " → " + now + ": only the second set");
        ok(String.join("\n", r.errors).contains(message), old + " → " + now + ": " + r.errors);
    }

    static void damaged() {
        bad("+ Im Bus.", "- Im Bus.", "line 7: a question has three answers");
        bad("- Zu Hause.", "+ Zu Hause.", "two right answers");
        bad("- Zu Hause.", null, "three answers");
        bad("- Zu Hause.", "- Im Zug.", "the same answer twice");
        bad("= a", "= c", "the answer is one of");
        bad("= a", "= richtig", "the answer is one of");
        bad("b Kino / Filme", null, "two offers");
        bad("en Because.", null, "a reason");
        bad("== H2", "== H9", "the parts are");
        bad("== H2", "== H1", "each once and in this order");
        bad(": Mann | Ist hier frei?", ": Mann Ist hier frei?", "speaker | sentence");
        bad(": Mann | Ist hier frei?", ": | Ist hier frei?", "speaker | sentence");
        bad(": Ansage | Der Zug hält hier.", null, "said by somebody");
        bad("| Geschlossen", null, "a text to read");
        bad("f Vorname | Tom;Tomas | چون. | Because.", "f Vorname | ; | چون. | Because.", "without an answer");
        bad("f Vorname | Tom;Tomas | چون. | Because.", "f Vorname | Tom", "a field is");
        bad("task de-a1-class-cafe", null, "the part W2 is missing");
        bad("m Ja. | بله. | Yes.", "m Ja. | بله.", "a model sentence is");
        bad("m Ja. | بله. | Yes.", null, "words and model sentences");
        bad("k Land", "x Land", "unknown: x");
        bad("* Essen | Brot", "* Essen", "a card is");
        bad("## 1", "## eins", "a set starts with");
        List<String> twice = sample(1);
        twice.addAll(sample(1));
        eq(1, Exam.parse(twice).sets.size(), "a set twice: the first counts");
        eq(1, Exam.parse(Collections.singletonList("text")).errors.size(), "text before the first set");
        eq(0, Exam.parse(Collections.emptyList()).sets.size(), "nothing");
    }

    // ------------------------------------------------------------------ the form, points, results

    static Exam.Slot field(String accepted) {
        List<String> l = sample(1);
        int at = l.indexOf("f Vorname | Tom;Tomas | چون. | Because.");
        l.set(at, "f Feld | " + accepted + " | چون. | Because.");
        return Exam.parse(l).sets.get(0).part("W1").get(0).slots.get(0);
    }

    static void form() {
        Exam.Slot d = field("14.3.1998;14. März 1998;14.3.98");
        for (String s : new String[]{"14.3.1998", "14.03.1998", " 14. 03. 1998 ", "14/3/1998", "14-03-1998", "14. März 1998", "14 März 1998", "14. Maerz 1998", "14.03.98",
                "14.3.1998.", "14 3 1998", "۱۴.۳.۱۹۹۸"}) ok(d.isRight(s), "the date as " + s);
        for (String s : new String[]{"", " ", null, "4.3.1998", "14.3.1989", "3.14.1998", "14.31998x", "14.3."}) ok(!d.isRight(s), "not the date: " + s);
        Exam.Slot day = field("3. Oktober;3.10.;am 3. Oktober;am 3.10.");
        for (String s : new String[]{"3.10.", "03.10.", "3.10", "3. Oktober", "03. Oktober", "3 oktober", "am 3. Oktober", "am 03.10.", "den 3. Oktober", "3. Okt.", "3 Okt", "3.10.2026", "03.10.26", "3. Oktober 2026"}) ok(day.isRight(s), "the day as " + s);
        ok(!day.isRight("13.10.") && !day.isRight("3.1.") && !day.isRight("Oktober") && !day.isRight("13.10.2026") && !day.isRight("3. Nov.") && !day.isRight("3.1.0"), "another day");
        Exam.Slot code = field("04109");
        ok(code.isRight("04109") && code.isRight(" 04109 ") && !code.isRight("4109"), "a postcode keeps its 0");
        Exam.Slot phone = field("030 23125 417");
        for (String s : new String[]{"03023125417", "030/23125417", "030-23125 417", "(030) 23125417"}) ok(phone.isRight(s), "the number as " + s);
        ok(!phone.isRight("3023125417"), "a phone number keeps its 0");
        Exam.Slot street = field("Schillerstraße 5");
        for (String s : new String[]{"schillerstrasse 5", "Schillerstraße 5", "SCHILLERSTRASSE 5", "Schillerstraße5"}) ok(street.isRight(s), "the street as " + s);
        ok(!street.isRight("Schillerstraße") && !street.isRight("Schillerstraße 6"), "another street");
        ok(field("Köln").isRight("Koeln") && field("Köln").isRight("Ko\u0308ln") && !field("Köln").isRight("Koln"), "ö");
        ok(!field("Tom").isRight("..."), "only signs");
    }

    static void points() {
        Exam.Set s = Exam.parse(sample(1)).sets.get(0);
        List<Exam.Slot> all = Exam.slots(s.items(null));
        String[] g = new String[all.size()];
        eq(8, Exam.open(g), "all open");
        eq("[0, 8]", Arrays.toString(Exam.points(all, g, null)), "nothing answered");
        g[0] = "1";
        g[1] = "1";
        g[7] = "tom";
        eq(5, Exam.open(g), "five open");
        eq("[2, 8]", Arrays.toString(Exam.points(all, g, null)), "two right, one wrong");
        eq("[1, 3]", Arrays.toString(Exam.points(all, g, Exam.LISTENING)), "listening");
        eq("[0, 0]", Arrays.toString(Exam.points(all, g, Exam.SPEAKING)), "speaking has none");
        eq(59, Exam.percent(59, 99), "percent is not rounded up");
        eq(100, Exam.percent(35, 35), "all");
        eq(0, Exam.percent(0, 0), "nothing");
    }

    static void results() {
        ExamResults r = ExamResults.read(null);
        eq("", r.write(), "none");
        ok(r.offer(1, "H", 9, 15), "the first");
        ok(!r.offer(1, "H", 8, 15) && !r.offer(1, "H", 9, 15), "not a worse one");
        ok(r.offer(1, "H", 12, 15), "a better one");
        ok(!r.offer(1, "H", 16, 15) && !r.offer(1, "L", 0, 0) && !r.offer(1, "L", -1, 3), "impossible ones");
        ok(r.offer(2, "X", 0, 35), "none right counts as finished");
        eq("1/H=12/15;2/X=0/35", r.write(), "as text");
        eq("[12, 15]", Arrays.toString(ExamResults.read(r.write()).get(1, "H")), "read again");
        eq(null, r.get(1, "L"), "never finished");
        eq("1/S=1/1", ExamResults.read("x;1/S=1/1;0/H=1/1;1/Q=1/2;1/L=3/2;1/H=;1/W=1/0;1/W=9999999999/1").write(), "damaged entries are skipped");
        ExamResults two = ExamResults.read("1/H=10/15;1/L=7/15;2/X=20/35");
        eq("1/H=12/15;1/L=7/15;2/X=20/35", r.merge(two).write(), "merged");
        eq(r.merge(two).write(), two.merge(r).write(), "either way round");
        eq("1/H=12/15;2/X=0/35", r.write(), "merging changes neither");
        StringBuilder many = new StringBuilder();
        for (int i = 1; i < 999; i++) many.append(i).append("/H=1/2;");
        eq(ExamResults.MAX, ExamResults.read(many.toString()).write().split(";").length, "at most this many");
    }

    // ------------------------------------------------------------------ the content

    static final Pattern WORD = Pattern.compile("[\\p{L}]+(?:[’'-][\\p{L}]+)*"), QUOTED = Pattern.compile("«([^»]*)»|“([^”]*)”");
    /** Words the list of levels puts higher (or does not have) that the A1 texts need: each everyday, or clear from its parts. */
    static final Set<String> ALLOWED = new HashSet<>(Arrays.asList((""
            + "Achtung Anfänger Anmeldung Anzeige Arabisch Arztpraxis Aufzug Autofahrer Autohaus Automaten Backen Bargeld Besserung Bibliothek Birnen Busfahrer Computerkurse "
            + "Damen Dienstagnachmittag Dienstagvormittag Dinge Dreimal Elefanten Elefantenhaus Elektriker Erdgeschoss Erwachsene Fahrgäste Ferien Fest Flug Fluggäste Fluss Flüge "
            + "Fotografieren Fundbüro Fünfmal Gesundheit Gitarre Grüße Handtuch Haustür Hof Ingenieur Kauf Kaufhaus Konzertkarten Kopfschmerzen Käsebrot Laden Leckeres Linie "
            + "Mittwochvormittag Möbelhaus Nachbar Nachbarn Nachricht Paket Parkplatz Passt Persisch Popmusik Praxis Prüfung Quadratmeter Radladen Reisebus Rosen Rufen "
            + "Samstagabend Samstagnachmittag Schalter Schatz Schuhgeschäft Schwimmkurs Sonntagvormittag Spielzeug Sportverein Sprachschule Stadtbad Stock Tanz Tierärztin Türkisch "
            + "Ukrainisch Umzug Unterricht Volleyball Waschmaschine Wiederhören Wohnort Wäsche Wörterbuch Zahlung Zahnarzt Zahnarztpraxis Zahnärztin Zigarette Zoo "
            + "backen beginnt benutzen draußen freundliche geehrter holen kostenlos laden leise leiser mitbringen mitkommen passt per pünktlich rein reparieren reservieren rufen schicken seien "
            + "spazieren steigen verkaufen vermieten vorstellen weh").split(" ")));
    /** Names of people, places and shops. */
    static final Set<String> NAMES = new HashSet<>(Arrays.asList((""
            + "Adler Afghanistan Ah Ahmadi Albers Aleppo Amina Aminas Amir Anna Annas Aydin Bahnhofstraße Ben Berger Berlin Blumenhaus Blumenstraße Brandt Bremen Costa Daria Demir Diallo "
            + "Dimitri Dänemark Elena Eva Felix Frankfurt Fuchs Gartenstraße Ghana Haddad Hamburg Hannover Herat Holm Iran Isfahan Istanbul Jafari Jan Jana Jorge Kaiser Karim "
            + "Karimi Kassel Kern Kim Klaus Kovalenko Kroatien Krone Krüger Köln Leila Leipzig Lena Leon Linde Lindner Luca Marco Mark Max Mehran Mensah Miriam Moradi Moser München Nadia "
            + "Navid Nina Nord Novak Nowak Olena Oliver Parisa Paul Paula Pauls Pavel Pereira Peter Petra Petrova Pohl Popescu Rahimi Reuter Ricci Roma Salzburg Samuel Sandra Santos "
            + "Schiras Selin Sofia Stuttgart Tarek Thomas Tim Ukraine Vogt Weber Wien Wolf Yusuf Ägypten").split(" ")));

    static void content() throws IOException {
        List<String> lines = Files.readAllLines(Paths.get(A + "exam_a1.txt"), StandardCharsets.UTF_8);
        Exam.Result r = Exam.parse(lines);
        eq(Collections.emptyList(), r.errors, "exam_a1.txt: no errors");
        eq(4, r.sets.size(), "four sets");
        Dict deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        LearnerCheck.Words de = LearnerCheck.words(deDict, nouns);
        Map<String, WritingTasks.Task> tasks = new HashMap<>();
        try (FileInputStream in = new FileInputStream(A + "writing.txt")) {
            for (WritingTasks.Task t : WritingTasks.read(in).tasks) tasks.put(t.id, t);
        }

        int[] abc = new int[3], ab = new int[2], rf = new int[2];
        int longest = 0, shortest = 0, choices = 0, longOffer = 0;
        Set<String> texts = new HashSet<>(), titles = new HashSet<>(), used = new HashSet<>();
        List<String> german = new ArrayList<>();
        for (Exam.Set s : r.sets) {
            String at = "set " + s.number + " ";
            int[] rfSet = new int[2];
            // the numbers of a usual A1 exam
            Object[][] count = {{"H1", 6, 6}, {"H2", 4, 4}, {"H3", 5, 5}, {"L1", 2, 5}, {"L2", 5, 5}, {"L3", 5, 5}, {"W1", 1, 5}, {"W2", 1, 0}, {"S1", 2, 0}, {"S2", 6, 0}, {"S3", 4, 0}};
            for (Object[] c : count) {
                eq(c[1], s.part((String) c[0]).size(), at + c[0] + ": items");
                eq(c[2], Exam.slots(s.part((String) c[0])).size(), at + c[0] + ": questions");
            }
            for (Exam.Item i : s.items) {
                String in = at + i.part + " " + i.title + " " + i.word + ": ";
                if (!i.title.isEmpty()) german.add(i.title);
                if (!i.word.isEmpty()) german.add(i.word);
                german.addAll(i.words);
                for (Exam.Turn t : i.turns) {
                    german.add(t.text);
                    ok(t.text.matches(".*[.!?]"), in + "ends with . ! or ?: " + t.text);
                    ok(t.text.length() <= 270, in + "not too long for one line: " + t.text);
                }
                if (i.part.equals("H1")) ok(new HashSet<>(who(i)).size() == 2, in + "two people talk");
                if (i.part.equals("H2") || i.part.equals("H3")) eq(1, new HashSet<>(who(i)).size(), in + "one person speaks");
                german.addAll(i.text);
                for (List<String> o : i.offers) german.addAll(o);
                if (i.part.equals("W2")) {
                    WritingTasks.Task t = tasks.get(i.task);
                    ok(t != null && t.lang == Lang.DE && t.level.equals("A1") && t.points.size() == 3, in + i.task + " is an A1 task with three points");
                    ok(used.add(i.task), in + "another message in each set");
                } else if (!i.part.startsWith(Exam.SPEAKING)) {
                    String text = i.part + who(i) + i.text + i.offers + (i.turns.isEmpty() ? "" : i.turns.get(0).text);
                    ok(texts.add(text), in + "no text twice");
                } else ok(titles.add(i.part + i.title + i.word + (i.part.equals("S1") ? i.models.get(0).de : "")), in + "no card twice");
                for (Exam.Model m : i.models) {
                    german.add(m.de);
                    persian(m.fa, in);
                    english(m.en, in);
                }
                if (i.part.equals("S2") || i.part.equals("S3")) {
                    boolean question = i.part.equals("S2");
                    ok(!question || i.models.get(0).de.endsWith("?") && !i.models.get(1).de.endsWith("?"), in + "a question and an answer");
                }
                for (Exam.Slot q : i.slots) {
                    german.add(q.text);
                    persian(q.why(Lang.FA), in);
                    english(q.why(Lang.EN), in);
                    // what the reasons quote stands in the text (or the question)
                    String all = said(i);
                    for (Lang l : new Lang[]{Lang.FA, Lang.EN}) {
                        Matcher m = QUOTED.matcher(q.why(l));
                        while (m.find()) {
                            String g = m.group(1) != null ? m.group(1) : m.group(2);
                            // (a German word's meaning)
                            if (PersianTextTest.persian(g) || Arrays.asList("only", "until", "without").contains(g)) continue;
                            for (String piece : g.split("\\s*…\\s*")) if (!piece.isEmpty()) ok((all + " " + q.text + " " + q.options + " " + q.accepted).toLowerCase().contains(
                                    piece.replaceAll("[.!?]$", "").toLowerCase()), in + "quoted but not in the text: " + piece);
                        }
                    }
                    if (q.field()) {
                        for (String a : q.accepted) ok(q.isRight(a), in + "accepted: " + a);
                        continue;
                    }
                    if (i.part.equals("L2")) ab[q.right]++;
                    else if (q.options.size() == 2) {
                        rf[q.right]++;
                        rfSet[q.right]++;
                    } else {
                        abc[q.right]++;
                        choices++;
                        int len = q.answer().length(), more = 0, less = 0;
                        for (int k = 0; k < 3; k++) if (k != q.right) {
                            if (q.options.get(k).length() < len) more++;
                            if (q.options.get(k).length() > len) less++;
                        }
                        if (more == 2) longest++;
                        if (less == 2) shortest++;
                        german.addAll(q.options);
                        int sentences = 0;
                        for (String o : q.options) if (o.matches(".*[.!?]")) sentences++;
                        ok(sentences == 0 || sentences == 3, in + "answers of one kind: " + q.options);
                    }
                    if (i.part.equals("L2") && String.join("", i.offers.get(q.right)).length() > String.join("", i.offers.get(1 - q.right)).length()) longOffer++;
                }
            }
            ok(Math.abs(rfSet[0] - rfSet[1]) <= 2, at + "richtig and falsch: " + Arrays.toString(rfSet));
        }
        System.out.println("a/b/c " + Arrays.toString(abc) + ", richtig/falsch " + Arrays.toString(rf) + ", offers " + Arrays.toString(ab)
                + ", right one longest " + longest + " / shortest " + shortest + " of " + choices + ", longer offer " + longOffer);
        for (int n : abc) ok(n * 100 >= 28 * choices && n * 100 <= 39 * choices, "a, b and c equally often: " + Arrays.toString(abc));
        ok(Math.abs(rf[0] - rf[1]) <= 4, "richtig and falsch equally often: " + Arrays.toString(rf));
        ok(Math.abs(ab[0] - ab[1]) <= 2, "both offers equally often: " + Arrays.toString(ab));
        ok(longest * 100 < 45 * choices && shortest * 100 < 45 * choices && longest * 100 > 15 * choices && shortest * 100 > 15 * choices, "not to be guessed by the length: longest " + longest + ", shortest " + shortest);
        ok(longOffer >= 7 && longOffer <= 13, "nor the offer: " + longOffer);

        for (String g : german) for (Exercises.Issue x : LearnerCheck.check(g, Lang.DE, de)) ok(false, "the app's own check: " + g + " — " + x.message);
        List<String> content = new ArrayList<>();
        for (String l : lines) if (!l.startsWith("//")) content.add(l);
        String everything = String.join("\n", content);
        // no exam provider, no book is named
        for (String n : new String[]{"goethe", "telc", "ösd", "start deutsch", "fit in deutsch", "starten wir", "zertifikat"})
            ok(!everything.toLowerCase().contains(n), "does not name " + n);
        ok(!everything.contains("ي") && !everything.contains("ك") && !everything.contains("\t") && !everything.contains("  "), "Persian letters, no tabs or double spaces");
        levels(german, nouns, deDict);
    }

    private static List<String> who(Exam.Item i) {
        List<String> out = new ArrayList<>();
        for (Exam.Turn t : i.turns) out.add(t.who);
        return out;
    }

    /** All of an item that can be heard or read. */
    private static String said(Exam.Item i) {
        StringBuilder b = new StringBuilder(i.title);
        for (Exam.Turn t : i.turns) b.append(' ').append(t.text);
        for (String t : i.text) b.append(' ').append(t);
        for (List<String> o : i.offers) b.append(' ').append(String.join(" ", o));
        return b.toString();
    }

    static void persian(String s, String in) {
        ok(PersianTextTest.persian(s) && PersianTextTest.rightToLeft(s), in + "Persian, from the right: " + s);
        ok(s.matches("(?s).*[.!؟?»]"), in + "ends with a full stop: " + s);
        String own = QUOTED.matcher(s).replaceAll("«»");
        ok(!own.matches("(?s).*[,;?0-9].*"), in + "Persian signs and digits: " + s);
        ok(!own.matches("(?s).*(^|\\s)(ن?می) .*") && !own.matches("(?s).* (ها|های|هایی|ام|ای|تر|ترین)([\\s.،]|$).*"), in + "half-spaces: " + s);
        ok(!s.contains("ه ی ") && !own.matches("(?s).*\\s[.،؛؟!].*"), in + "no space before a sign: " + s);
    }

    static void english(String s, String in) {
        ok(s.matches("(?s).*[.!?”]"), in + "ends with a full stop: " + s);
        ok(!s.contains("'") && !s.contains("\""), in + "typographic signs: " + s);
        String own = QUOTED.matcher(s).replaceAll("“x”");
        for (Exercises.Issue x : EnglishCheck.check(own)) ok(false, in + "the app's own check (en): " + x.message + " — " + s);
    }

    /** Every German word is A1 in the app's list (or a form of one), a name, a number, or one of the few allowed. */
    static void levels(List<String> german, Nouns nouns, Dict deDict) throws IOException {
        Levels levels = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Resolver res = new Resolver(Words.read(Lang.EN, new FileInputStream(A + "words_en.txt")), Words.read(Lang.DE, new FileInputStream(A + "words_de.txt")), nouns,
                Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt")), deDict);
        Map<String, String> high = new TreeMap<>();
        Set<String> seen = new HashSet<>();
        int words = 0;
        for (String g : german) {
            Matcher m = WORD.matcher(g);
            while (m.find()) {
                String w = m.group();
                words++;
                seen.add(w);
                if (NAMES.contains(w) || ALLOWED.contains(w) || w.length() == 1 || Numbers.valueOf(w) >= 0) continue;
                String l = levels.inText(w, Lang.DE, nouns, res.forms(w, Lang.DE));
                if (!"A1".equals(l)) high.putIfAbsent(w + " " + l, g);
            }
        }
        for (Map.Entry<String, String> e : high.entrySet()) ok(false, "above A1: " + e.getKey() + " — " + e.getValue());
        for (Set<String> of : Arrays.asList(ALLOWED, NAMES)) for (String w : of) ok(seen.contains(w), "not used any more: " + w);
        System.out.println(words + " words, " + seen.size() + " different, " + ALLOWED.size() + " allowed");
    }
}
