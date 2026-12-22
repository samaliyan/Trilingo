package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the writing check says about texts as learners write them (tests/fixtures/writing.txt): it finds points in
 * their own words, praises no nonsense, and knows the usual greetings and closings. Of answers its cue words were
 * not chosen with ("D") it finds about half: the screen asks about the rest and calls nothing missing.
 */
public class WritingFoundTest {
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

    static List<WritingTasks.Task> all;

    public static void main(String[] args) throws IOException {
        all = WritingTasks.read(new FileInputStream("app/src/main/assets/writing.txt")).tasks;
        cues();
        texts();
        shown();
        closings();
        greetings();
        finished();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Every kind of word a cue asks for exists ("@plcae" would never be found, and nobody would see why). */
    static void cues() {
        for (WritingTasks.Task t : all) for (WritingTasks.Point p : t.points) for (String c : p.cues) {
            int depth = 0;
            for (char x : c.toCharArray()) depth += x == '(' ? 1 : x == ')' ? -1 : 0;
            eq(0, depth, t.id + ": brackets of " + c);
            for (String w : c.split("[()|+!\\s]+")) {
                if (w.startsWith("@")) ok((t.lang == Lang.DE ? WritingCheck.KINDS_DE : WritingCheck.KINDS_EN).containsKey(w), t.id + ": no kind of word " + w);
            }
        }
    }

    static void texts() throws IOException {
        Map<String, WritingTasks.Task> by = new HashMap<>();
        for (WritingTasks.Task t : all) by.put(t.id, t);
        Map<String, int[]> n = new HashMap<>();
        for (String k : "A B C D N M left".split(" ")) n.put(k, new int[2]);
        String[] head = null;
        for (String l : Files.readAllLines(Paths.get("tests/fixtures/writing.txt"), StandardCharsets.UTF_8)) {
            if (l.startsWith("# ")) head = l.substring(2).trim().split(" ");
            if (head == null || l.isEmpty() || l.startsWith("#") || l.startsWith("//")) continue;
            boolean nonsense = head[0].equals("N") || head[0].equals("M");
            for (WritingTasks.Task t : nonsense ? WritingTasks.of(all, head.length > 1 ? Lang.EN : Lang.DE) : Arrays.asList(by.get(head[1]))) {
                boolean[] c = WritingCheck.covered(t, l);
                int left = !nonsense && head.length > 2 ? Integer.parseInt(head[2]) - 1 : -1;
                for (int i = 0; i < c.length; i++) {
                    int[] of = n.get(i == left ? "left" : head[0]);
                    of[1]++;
                    if (c[i]) of[0]++;
                }
            }
        }
        StringBuilder b = new StringBuilder("points found:");
        for (String k : "A B C D N M left".split(" ")) b.append(' ').append(k).append(' ').append(n.get(k)[0]).append('/').append(n.get(k)[1]);
        System.out.println(b);
        eq(144 + 144 + 106, n.get("A")[1] + n.get("B")[1] + n.get("C")[1], "points of the answers");
        ok(n.get("A")[0] + n.get("B")[0] + n.get("C")[0] >= 388, "answers the cue words were chosen with");
        // the honest number: nobody chose a cue word with these texts (before cues had to stand together: 24)
        ok(n.get("D")[0] >= 37, "answers the cue words were not chosen with");
        ok(n.get("N")[0] <= 32, "nonsense is praised (before: 124)");
        ok(n.get("M")[0] <= 21, "more nonsense is praised (before: 55)");
        ok(n.get("left")[0] <= 3, "a point left out is ticked");
    }

    /** The sentence shown for a point; what is no sentence of the writer's shows nothing. */
    static void shown() {
        WritingTasks.Task t = task("de-a2-umzug");
        String[] e = WritingCheck.evidence(t, "Hallo Karim, kannst du mir am Samstag helfen? Wir treffen uns um 9 Uhr.");
        eq("kannst du mir am Samstag helfen?", e[0], "help: the sentence without the greeting");
        eq("Wir treffen uns um 9 Uhr.", e[1], "when");
        eq(null, e[2], "nothing about the car");
        eq(null, WritingCheck.evidence(t, "")[0], "an empty text");
        eq(null, WritingCheck.evidence(t, "helfen Auto Uhr Pizza Samstag Hilfe")[0], "a row of words");
        eq(null, WritingCheck.evidence(t, "Ihr Freund Karim hat ein Auto.")[2], "copied from the task");
        WritingTasks.Task me = task("de-a1-class-vorstellen");
        eq("[true, true, true]", Arrays.toString(WritingCheck.covered(me, "Hallo, mein Name ist Ali. Ich bin aus Afghanistan und lebe in Bonn. Ich kann Paschtu und ein bisschen Deutsch.")), "bin aus, lebe in, kann");
        eq("[false, false, false]", Arrays.toString(WritingCheck.covered(me, "Ich bin müde. In der Stadt gibt es viele Sprachen.")), "bin, Stadt and Sprachen alone");
        // a greeting and a closing are about no point
        WritingTasks.Task f = WritingTest.task(Lang.DE, WritingTasks.INFORMAL, 5, "freundlich", "bald", "Anna");
        eq("[false, false, false]", Arrays.toString(WritingCheck.covered(f, "Liebe Anna,\nwie geht es dir heute?\nBis bald\nMina")), "greeting and closing are left out");
        ok(!WritingCheck.covered(f, "Sehr geehrte Frau Berg,\nich habe eine Frage.\nMit freundlichen Grüßen\nMina")[0], "Mit freundlichen Grüßen is about nobody friendly");
        ok(WritingCheck.covered(f, "Liebe Mina,\nmeine Chefin ist freundlich.\nBis bald\nAnna")[0], "friendly in a sentence");
        ok(WritingCheck.covered(f, "Liebe Mina,\nwie geht es dir?\nBis bald\nMina\nPS: Ich habe Anna getroffen.")[2], "a P.S. counts");
        // cues that must stand together, and one that must not be there
        WritingTasks.Task g = WritingTasks.parse(Arrays.asList("# t | de | A1 | message | 5 | 5 | T | ت", "> S", "- a\tف\t(wohnen|leben) + (in|bei)|Zuhause",
                "- b\tف\tkommen + @day + !nicht", "+ P\tف\tE", "= M")).tasks.get(0);
        eq("[(wohnen|leben) + (in|bei), Zuhause]", g.points.get(0).cues.toString(), "a | in brackets ends no cue");
        ok(WritingCheck.covered(g, "Ich lebe in Bochum.")[0], "leben + in");
        ok(!WritingCheck.covered(g, "Ich lebe gern. Die Uhr ist in der Küche.")[0], "in another sentence");
        ok(WritingCheck.covered(g, "Ich komme am Montag.")[1] && !WritingCheck.covered(g, "Ich komme am Montag nicht.")[1], "not on Monday");
        ok(WritingCheck.covered(g, "Leider geht es nicht. Ich komme am Montag.")[1], "a nicht in another sentence");
        eq("[Am 3. März war ich da., Ja, gern! Ich komme um neun., Wie geht es dir? Und du?]",
                WritingCheck.sentences("Am 3. März war ich da. Ja, gern! Ich komme um neun. Wie geht es dir? Und du?").toString(), "sentences");
        eq("[Ich wohne im 3. Stock.]", WritingCheck.sentences("Ich wohne im 3. Stock.").toString(), "a number with a full stop ends no sentence");
    }

    static void closings() {
        String[][] good = {
                {"de", "informal", "Schöne Grüße|Bis Samstag!|Bis morgen!|Tschüss|Tschüß|VG|LG|Gruß|Viele liebe Grüße|Mit lieben Grüßen|Beste Grüße|Lieben Gruß|Liebe Grüsse|Viele Gruesse|Ganz liebe Grüße|Alles Gute|Mach's gut|Bis nächste Woche|Bis zum nächsten Mal|Dein|Deine|Eure|Ciao|Küsschen"},
                {"de", "formal", "Mit freundlichen Grüßen|Mit freundlichem Gruß|Hochachtungsvoll|Freundliche Grüße|Mit besten Grüßen|Beste Grüße|Vielen Dank und freundliche Grüße"},
                {"en", "informal", "Your friend|Warm regards|Kind regards|With love|Yours|Talk to you soon|Write back soon|Write soon|Best wishes|Love|See you on Friday|Lots of love|Cheers|Take care|Have a nice weekend|Thanks"},
                {"en", "formal", "Respectfully|Many thanks|Yours sincerely|Yours faithfully|Kind regards|Sincerely yours|With best regards|Yours truly"}};
        for (String[] g : good) {
            Lang l = Lang.of(g[0]);
            for (String c : g[2].split("\\|")) for (String end : new String[]{c + "\nMina", c + ",\nMina", c}) {
                WritingCheck.Check k = closing(l, g[1], end);
                ok(k.ok, g[0] + " " + g[1] + " closing: " + end.replace("\n", " / "));
            }
        }
        // the other kind's closing is a mistake; one nobody knows is a question
        for (String c : "Tschüss|Bis bald|LG|Küsschen".split("\\|")) {
            WritingCheck.Check k = closing(Lang.DE, "formal", c + "\nMina Ahmadi");
            ok(!k.ok && k.unknown == null, "no formal closing: " + c);
        }
        ok(!closing(Lang.DE, "informal", "Mit freundlichen Grüßen\nMina").ok, "too formal for a friend");
        eq("Liebe Grüse", closing(Lang.DE, "informal", "Liebe Grüse\nMina").unknown, "a misspelt closing: a question");
        eq("Mit freundliche Grüßen", closing(Lang.DE, "formal", "Mit freundliche Grüßen\nMina Ahmadi").unknown, "a wrong ending: a question");
        eq("Sei umschlungen", closing(Lang.DE, "informal", "Sei umschlungen\nMina").unknown, "a closing of the writer's own");
        WritingCheck.Check none = closing(Lang.DE, "informal", "Mina");
        ok(!none.ok && none.unknown == null, "only the name: no closing");
        // the address or the number under the name is no closing
        for (String end : new String[]{"Musterstr. 5, 50667 Köln", "Musterweg 5\n50667 Köln", "Tel. 0221 1234567", "mina@example.org"}) {
            ok(closing(Lang.DE, "formal", "Mit freundlichen Grüßen\nMina Ahmadi\n" + end).ok, "over the address: " + end);
            WritingCheck.Check bare = closing(Lang.DE, "formal", "Mina Ahmadi\n" + end);
            ok(!bare.ok && (bare.unknown == null || !bare.unknown.contains("50667") && !bare.unknown.contains("Muster")), "no address asked about: " + bare.unknown);
        }
        // points ticked by hand belong to the text they were ticked for
        String mine = "Liebe Anna, ich lade dich zu meinem Geburtstag am Samstag ein. Bring bitte einen Salat mit.";
        ok(WritingCheck.sameText(mine, mine + " Viele Grüße, Mina"), "a text written on");
        ok(WritingCheck.sameText(mine, mine.replace("lade", "läde").replace("Salat", "Kuchen")), "a text corrected");
        ok(!WritingCheck.sameText(mine, "Sehr geehrte Damen und Herren, unsere Heizung ist seit Montag kaputt."), "another text");
        // the British pairs
        eq(false, has(form(Lang.EN, "Dear Mr Smith,\nI have a question about it.\nYours sincerely\nMina"), WritingCheck.PAIR), "a name and sincerely");
        eq(true, has(form(Lang.EN, "Dear Mr Smith,\nI have a question about it.\nYours faithfully\nMina"), WritingCheck.PAIR), "a name and faithfully");
        eq(true, has(form(Lang.EN, "Dear Sir or Madam,\nI have a question about it.\nYours sincerely\nMina"), WritingCheck.PAIR), "no name and sincerely");
        eq(false, has(form(Lang.EN, "Dear Sir or Madam,\nI have a question about it.\nKind regards\nMina"), WritingCheck.PAIR), "Kind regards goes with both");
    }

    static void greetings() {
        for (String g : "Liebe Lena,|Guten Tag Lena,|Meine liebe Lena,|Hallo Lena!|Hi,|Lieber Tom|Guten Morgen Lena,".split("\\|")) ok(opening(Lang.DE, "informal", g).ok, "greeting: " + g);
        for (String g : "Sehr geehrte Frau Berg,|Sehr geehrter Herr Lang,|Sehr geehrte Damen und Herren,|Guten Tag Frau Berg,".split("\\|")) ok(opening(Lang.DE, "formal", g).ok, "greeting: " + g);
        for (String g : "My dear Sam,|Dear Sam,|Good morning Sam,|Hey Sam!".split("\\|")) ok(opening(Lang.EN, "informal", g).ok, "greeting: " + g);
        eq("Salam Lena,", opening(Lang.DE, "informal", "Salam Lena,").unknown, "a greeting nobody knows: a question");
        eq("Sehr geehrter Damen und Herren,", opening(Lang.DE, "formal", "Sehr geehrter Damen und Herren,").unknown, "a wrong ending: a question");
        WritingCheck.Check k = opening(Lang.DE, "formal", "Hallo Frau Berg,");
        ok(!k.ok && k.unknown == null, "Hallo in a formal letter is still marked");
        ok(opening(Lang.DE, "informal", "ich komme morgen zu dir.").unknown == null, "no greeting at all");
    }

    /** Words alone finish no task, and a single word opens no model text. */
    static void finished() {
        WritingTasks.Task t = task("de-a2-umzug");
        eq(30, t.minWords, "the task's least words");
        eq(10, WritingCheck.wordsForModel(t), "a third of them for the model text");
        eq(2, WritingCheck.pointsForDone(t), "half of the points");
        String thirty = new String(new char[30]).replace("\0", "wort ");
        ok(!WritingCheck.done(t, thirty, 0) && !WritingCheck.done(t, thirty, 1), "thirty words about something else");
        ok(WritingCheck.done(t, thirty, 2), "long enough, half of the points");
        ok(!WritingCheck.done(t, "Kannst du mir helfen?", 4), "too short");
        for (WritingTasks.Task x : all) {
            int n = 0;
            for (boolean b : WritingCheck.covered(x, x.model)) if (b) n++;
            ok(WritingCheck.done(x, x.model, n), x.id + ": the model text is a done task");
        }
    }

    static WritingTasks.Task task(String id) {
        for (WritingTasks.Task t : all) if (t.id.equals(id)) return t;
        throw new IllegalStateException(id);
    }

    static List<WritingCheck.Check> form(Lang l, String text) {
        return WritingCheck.form(WritingTest.task(l, "formal", 5, "x"), text);
    }

    static boolean has(List<WritingCheck.Check> cs, String what) {
        return WritingTest.get(cs, what) != null;
    }

    static WritingCheck.Check closing(Lang l, String kind, String end) {
        String hello = l == Lang.DE ? "Hallo Anna,\nwie geht es dir heute und was machst du am Abend?\n" : "Hi Anna,\nhow are you today and what are you doing tonight?\n";
        return WritingTest.get(WritingCheck.form(WritingTest.task(l, kind, 5, "x"), hello + end), WritingCheck.CLOSING);
    }

    static WritingCheck.Check opening(Lang l, String kind, String first) {
        return WritingTest.get(WritingCheck.form(WritingTest.task(l, kind, 5, "x"), first + "\nwie geht es dir heute und was machst du?\nViele Grüße\nMina"), WritingCheck.OPENING);
    }
}
