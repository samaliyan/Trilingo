package io.github.samaliyan.trilingo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * What the Reader makes of a page, a book, a file or a pasted text (tests/fixtures/reading: pages, books and texts of
 * our own, built like those on the web). For each one a list of what must be there, in order, and what must not:
 * short paragraphs are text, menus, cookie banners and footers are not.
 */
public class ReadingTest {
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

    public static void main(String[] args) throws IOException {
        fixtures();
        pages();
        broken();
        signs();
        encodings();
        pasted();
        pdf();
        paging();
        parts();
        kept();
        restored();
        kinds();
        marked();
        System.out.println("ReadingTest: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static String page(String html) {
        return Reading.fromHtml(html)[1];
    }

    // ------------------------------------------------------------------ the pages and texts of tests/fixtures/reading

    /** A folder as the .epub file it would be. */
    private static byte[] epub(File dir) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(dir.toPath())) {
            s.filter(Files::isRegularFile).sorted().forEach(files::add);
        }
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (Path p : files) {
                z.putNextEntry(new ZipEntry(dir.toPath().relativize(p).toString().replace(File.separatorChar, '/')));
                z.write(Files.readAllBytes(p));
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /**
     * NAME.expect beside a page, book or text: "+ line" must be there, exactly and in this order; "- text" must not be
     * anywhere; "? line" may be there; every other line is one too many. "= empty": nothing readable.
     */
    static void fixtures() throws IOException {
        File[] all = new File("tests/fixtures/reading").listFiles();
        ok(all != null && all.length > 80, "the fixtures are there");
        if (all == null) return;
        Arrays.sort(all);
        int lines = 0;
        for (File f : all) {
            String name = f.getName();
            if (name.endsWith(".expect")) continue;
            String text = f.isDirectory() ? Reading.fromEpub(new ByteArrayInputStream(epub(f)))[1] : Reading.decode(Files.readAllBytes(f.toPath()));
            if (name.endsWith(".html")) text = page(text);
            else if (name.endsWith(".txt")) text = Reading.plain(text);
            List<String> got = new ArrayList<>(), left = new ArrayList<>();
            for (String l : text.split("\n")) if (!l.trim().isEmpty()) got.add(l.trim());
            left.addAll(got);
            int at = 0;
            for (String e : Files.readAllLines(new File("tests/fixtures/reading", name.replaceFirst("\\.html$", "") + ".expect").toPath())) {
                if (e.equals("= empty")) eq("", text, name + ": nothing to read");
                if (e.length() < 3) continue;
                String v = e.substring(2);
                if (e.startsWith("+ ")) {
                    int k = at;
                    while (k < got.size() && !got.get(k).equals(v)) k++;
                    ok(k < got.size(), name + ": must be there: " + v);
                    if (k < got.size()) at = k + 1;
                    left.remove(v);
                    lines++;
                } else if (e.startsWith("? ")) left.removeAll(java.util.Collections.singleton(v));
                else if (e.startsWith("- ")) ok(!text.contains(v), name + ": must not be there: " + v);
            }
            eq(new ArrayList<String>(), left, name + ": one too many");
        }
        ok(lines > 430, "lines looked for: " + lines);
    }

    // ------------------------------------------------------------------ single rules

    static void pages() {
        eq("Er sah sie an.\n\nNirgends.\n\nDann ging er langsam zur Tür und machte sie leise hinter sich zu.",
                page("<p>Er sah sie an.</p><p>Nirgends.</p><p>Dann ging er langsam zur Tür und machte sie leise hinter sich zu.</p>"), "short paragraphs of a story stay");
        String poem = page("<h2>Am Fluss</h2><p>Der Nebel hebt sich leise,<br>die Weiden stehen stumm,<br/>\nein Boot zieht seine Kreise<br />und kehrt am Ufer um.</p>");
        eq("Am Fluss\n\nDer Nebel hebt sich leise,\ndie Weiden stehen stumm,\nein Boot zieht seine Kreise\nund kehrt am Ufer um.", poem, "a poem keeps its lines");
        eq("Ein Satz, der im Quelltext der Seite über drei Zeilen geht, ist eine Zeile.",
                page("<p>Ein Satz, der im Quelltext\n   der Seite über drei Zeilen\r\n geht, ist eine Zeile.</p>"), "the lines of the page's source are not lines of the text");
        eq("Der Wald ist im Herbst besonders schön und sehr still.", page("<p><b>D</b>er Wald ist im <i>Herbst</i> besonders schön und sehr still.</p>"), "a big first letter is part of its word");
        eq("Von Anna Berg 12. Mai um neun Uhr, in der Zeitung von gestern.",
                page("<p><span>Von Anna Berg</span><span>12. Mai</span> um neun Uhr, in der Zeitung von gestern.</p>"), "two parts set side by side are not one word");
        eq("Die Wohnung hat 62 m² und liegt im dritten Stock.", page("<p>Die Wohnung hat 62 m<sup>2</sup> und liegt im dritten Stock.</p>"), "m²");
        eq("Berlin hat fast vier Millionen Einwohner und viele Seen.",
                page("<p>Berlin hat fast vier Millionen<sup id=r1><a href=\"#n1\">[1]</a></sup> Einwohner und viele Seen.</p>"), "the number of a note is not text");
        eq("Lesen Sie den Bericht über die neue Brücke in Ruhe durch.", page("<p>Lesen Sie den <a href=x>Bericht über die neue Brücke</a> in Ruhe durch.</p>"), "a link in a sentence stays");
        eq("Drei Dinge braucht man dafür:\n\nMehl\nWasser\nSalz\n\nMehr ist es nicht, sagt der Bäcker und lacht.",
                page("<p>Drei Dinge braucht man dafür:</p><ul><li>Mehl</li><li>Wasser</li><li>Salz</li></ul><p>Mehr ist es nicht, sagt der Bäcker und lacht.</p>"), "a short list in the text");
        eq("", page("<div>Loading…</div><p>Please enable JavaScript.</p>"), "a page that a script would fill: nothing to read");
        eq("", page("<div class=cookie-banner><p>Wir verwenden Cookies auf dieser Website, um Ihr Erlebnis zu verbessern. Stimmen Sie zu?</p></div>"), "only a question about cookies: nothing to read");
        ok(page("<h1>Cookies wie bei Oma</h1><p>Für die Cookies brauchen Sie Butter, Zucker und zwei Eier.</p><p>Alles gut mischen.</p>").contains("Butter"), "a recipe for cookies is a text");
        eq("Ein Absatz.\n\nNoch ein Absatz mit ein paar Wörtern mehr als der erste.\n\nEnde.",
                page("<div style=\"a:b\" title=\"2 > 1\">Ein Absatz.</div><div>Noch ein Absatz mit ein paar Wörtern mehr als der erste.</div><div>Ende.</div>"), "a > in an attribute is no end of the tag");
        eq("Ist 3 < 5 wahr? Ja, denn drei ist kleiner als fünf.", page("<p>Ist 3 < 5 wahr? Ja, denn drei ist kleiner als fünf.</p>"), "a < that begins no tag");
    }

    /** Pages of machines gone wrong: fast, and nothing hidden. */
    static void broken() {
        String[] units = {"<div>", "<ul><li>x", "<table><tr><td>", "<a href=x>", "</div>", "<div class=\"cookie\">", "<nav>", "<p title=\"", "<sup>", "&amp", "<button>Wie geht das hier?", "<!--", "<span class=sr-only>",
                "<article>", "<input type=email>", "<dl><dt>a<dd>b", "<blockquote><p>Ja.", "<h2>Eins</h2>"};
        for (String u : units) {
            StringBuilder b = new StringBuilder();
            while (b.length() < 1_000_000) b.append(u);
            String text = "<p>Dieser eine Satz steht ganz am Anfang der kaputten Seite.</p>";
            long t = System.nanoTime();
            String r = page(text + b);
            long ms = (System.nanoTime() - t) / 1_000_000;
            ok(ms < 4000, "a million letters of " + u + ": " + ms + " ms");
            ok(r.contains("Dieser eine Satz") || u.equals("<h2>Eins</h2>") || u.startsWith("<button"), "the text before a million letters of " + u + " is found");
        }
    }

    static void signs() {
        eq("Ça va? Smørrebrød, señor – „naïve“ Ærø × 2", Reading.entities("&Ccedil;a va? Sm&oslash;rrebr&oslash;d, se&ntilde;or &ndash; &bdquo;na&iuml;ve&ldquo; &AElig;r&oslash; &times; 2"), "all names of Latin letters");
        eq("5 € – „so“ …", Reading.entities("5 &#128; &#150; &#132;so&#147; &#133;"), "numbers of old Windows pages");
        eq("&xyz; &#0; A&B &", Reading.entities("&xyz; &#0; A&B &"), "unknown ones stay as they are");
        eq("Bundesregierung", Reading.tidy("Bun\u00ADdes\u00ADre\u00ADgie\u00ADrung"), "soft hyphens are not seen, so they are not there");
        eq("Bundesregierung", Reading.fromHtml("<title>Bun&shy;des&shy;regierung</title>")[0], "nor in a title");
        eq("schöne Tür", Reading.tidy("scho\u0308ne Tu\u0308r"), "u and two dots are ü");
        eq("می\u200cروم", Reading.tidy("می\u200cروم"), "the half space of Persian stays");
        eq("a\nb\nc\n\nd", Reading.tidy("\uFEFFa\r\nb\rc\fd\u0000 "), "all kinds of line ends");
        eq("Donaudampfschiff", Reading.tidy("Donau\u00AD\ndampfschiff"), "a soft hyphen at the end of a line");
    }

    static void encodings() {
        String t = "Grüße aus Köln – schön, daß Sie „hier“ sind. 5 €!";
        Charset win = Charset.forName("windows-1252");
        eq(t, Reading.decode(t.getBytes(win)), "windows-1252 without a word about it");
        eq(t, Reading.decode(t.getBytes(StandardCharsets.UTF_8)), "utf-8");
        eq(t, Reading.decode(t.getBytes(win), "text/plain; charset=utf-8"), "windows-1252 that says it is utf-8");
        byte[] le = t.getBytes(StandardCharsets.UTF_16LE), be = t.getBytes(StandardCharsets.UTF_16BE);
        eq(t, Reading.decode(join(new byte[]{(byte) 0xFF, (byte) 0xFE}, le)), "utf-16 with its mark");
        eq(t, Reading.decode(join(new byte[]{(byte) 0xFE, (byte) 0xFF}, be)), "utf-16, the other order");
        eq(t, Reading.decode(le), "utf-16 without a mark");
        eq(t, Reading.decode(be), "utf-16 without a mark, the other order");
        String fa = "امروز هوا خوب است و ما به پارک می\u200cرویم.";
        eq(fa, Reading.decode(fa.getBytes(StandardCharsets.UTF_8)), "Persian, utf-8");
        eq(fa, Reading.decode(join(new byte[]{(byte) 0xFF, (byte) 0xFE}, fa.getBytes(StandardCharsets.UTF_16LE))), "Persian, utf-16");
        // a file cut in the middle of its last letter is still utf-8
        byte[] u = "Ein Text mit einem ü und noch einem ü".getBytes(StandardCharsets.UTF_8);
        ok(Reading.decode(Arrays.copyOf(u, u.length - 1)).startsWith("Ein Text mit einem ü und"), "cut in a letter");
        eq("Hallo Welt", Reading.decode("Hallo Welt".getBytes(StandardCharsets.US_ASCII)), "plain letters");
        eq("", Reading.decode(new byte[0]), "nothing");
        eq("<?xml version='1.0' encoding='iso-8859-1'?><p>Übung</p>", Reading.decode("<?xml version='1.0' encoding='iso-8859-1'?><p>Übung</p>".getBytes(StandardCharsets.ISO_8859_1)), "named by XML");
        // a text that talks about a charset does not have it
        String talk = "Schreiben Sie charset=koi8-r in die Kopfzeile, dann sind die Umlaute (ä, ö, ü) weg.";
        eq(talk, Reading.decode(talk.getBytes(StandardCharsets.UTF_8)), "a charset named in a plain text");
    }

    private static byte[] join(byte[] a, byte[] b) {
        byte[] r = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    // ------------------------------------------------------------------ hard line breaks

    static void pasted() {
        eq("Er wohnt seit drei Jahren in einem kleinen Haus am Rand der Stadt und fährt jeden Tag mit dem Rad zur Arbeit.",
                Reading.plain("Er wohnt seit drei Jahren in einem kleinen Haus am Rand der Stadt\nund fährt jeden Tag mit dem Rad zur Arbeit."), "two lines of an e-mail are one sentence");
        String[] stay = {
            "Kauf bitte ein:\nMilch\nBrot\nzwei Zwiebeln",
            "Mia: Kommst du heute mit ins Kino? Der Film fängt um acht Uhr an.\nBen: nein, ich muss leider noch bis neun Uhr arbeiten, tut mir leid.\nMia: schade, dann gehe ich mit Sara und erzähle dir morgen alles.",
            "Ich gehe durch den Wald\nund höre, wie es knackt,\nda hat mich eine alte Angst\nganz leise angepackt.",
            "Anna Berg\nSchulstraße 5\n12345 Neustadt",
            "Der erste Absatz ist lang genug, um in einer Zeile zu stehen, und er hört mit einem Punkt auf.\nDer zweite Absatz ist kurz.\nDer dritte auch.",
            "Mit freundlichen Grüßen\nIhre Stadtwerke",
            "",
            "Nur eine Zeile.",
            // lists of words with long lines, some of which begin with a small letter
            "der Bahnhof, die Bahnhöfe – the station; a place where trains stop\ndie Verspätung, die Verspätungen – the delay; when a train is late\nder Fahrplan, die Fahrpläne – the timetable; it shows the times\numsteigen, ist umgestiegen – to change trains; to take another one",
            "verschieben; einen Termin auf einen anderen Tag legen und Bescheid geben\nabsagen; sagen, dass man zu einem Termin nicht kommen kann\nvereinbaren; einen Termin zusammen festlegen, am Telefon oder online\npünktlich; genau zu der Zeit, die man vereinbart hat, nicht später",
            "to put off = to move something to a later time or date\nto call off = to decide that something will not take place\nto look forward to = to be happy about something in the future\nto run out of = to have nothing left of something you need",
            "sich bewerben: Ich habe mich bei drei Firmen um eine Stelle beworben.\nkündigen: Mein Nachbar hat seine Wohnung zum Ende des Jahres gekündigt.\neinziehen: Wir können schon am ersten März in die Wohnung einziehen.\numziehen: Meine Schwester ist letzten Sommer nach Bremen umgezogen.",
            "verlängern\teinen Vertrag, ein Buch aus der Bücherei länger behalten\nausleihen\tetwas nehmen und später wieder zurückgeben müssen\nzurückgeben\tetwas wieder zu dem Menschen bringen, dem es gehört\nüberziehen\tetwas zu spät zurückgeben und eine Gebühr zahlen",
            "die Miete, das Geld für die Wohnung in jedem Monat\ndie Kaution, das Geld für den Vermieter am Anfang\nder Vertrag, ein Papier mit allen wichtigen Regeln\nkündigen, sagen, dass man bald ausziehen möchte",
            // poems with long lines
            "Und wenn ich dann am Abend durch die leeren Gassen gehe,\nund alle Fenster dunkel sind und nur der Mond noch scheint,\ndann denke ich an dich und frage mich, wo du jetzt bist,\nund ob du auch an mich denkst, irgendwo in einem Zug.",
            "I walked along the river when the morning light was grey,\nand counted all the houses that were standing on the hill,\nand every single window had a story it could say,\nand every single story had a silence in it still.",
            "She found an evening English class at a community centre near his flat\nand went with him to sign up. The teacher,\nMrs Turner, was a calm woman\nin her sixties who had taught adults for many years.\n\n"
                    + "After the first lesson, Bijan stayed behind\nand told her about his fears.\nMrs Turner smiled. “Children learn quickly in some ways,\nbut adults have important advantages,” she said.",
            "He read it three times and then danced around the kitchen\nwith his wife.\nHis joy did not last long.\nPlot 27 had not been used for two years,\n\n"
                    + "and it was completely covered\nin weeds as tall as his shoulders. The shed had no door,\nand there were broken bottles everywhere.",
            "Zutaten für den Teig, reicht für zwei kleine Bleche oder eine Form:\n250 g Mehl, am besten eine Mischung aus Weizen und Dinkel\n3 Eier, möglichst groß und nicht direkt aus dem Kühlschrank\n1 Prise Salz und etwas geriebene Schale einer Zitrone\nund zum Schluss noch ein kleiner Löffel Honig für den Glanz",
            "studieren | hat studiert | in Köln und Bremen ohne ge-\nbesuchen | hat besucht | einen Kurs an der Schule\nverstehen | hat verstanden | ohne ge-\nankommen | ist angekommen | um acht Uhr am Bahnhof"
        };
        for (String s : stay) eq(s, Reading.plain(s), "its lines stay: " + s.replace('\n', '|'));
        // cut at a width, the same paragraphs come out whole: from a narrow column to a wide window
        String[] whole = {
            "Die Stadtwerke Neustadt teilen mit, dass am kommenden Dienstag zwischen acht und zwölf Uhr das Wasser in der Schulstraße abgestellt wird. Grund sind Arbeiten an einer Leitung aus dem Jahr 1962. Bitte füllen Sie vorher einige Flaschen. Wer Fragen hat, kann die Nummer 0123 4567 anrufen. Für ältere Menschen, die Hilfe brauchen, kommt auf Wunsch ein Mitarbeiter mit Wasser ins Haus.",
            "The council says that the old library on Mill Lane will close at the end of June because the roof is no longer safe. All books will move to the new building next to the station, which opens in September. Until then, readers can order books online and pick them up at the town hall. Late fees will not be charged in July and August."
        };
        String points = "einen Antrag stellen und alle Papiere mitbringen;\nden Vertrag lesen und dann erst unterschreiben;\ndie Kaution überweisen und den Beleg aufheben;\nden Schlüssel abholen und die Zähler ablesen.";
        eq(whole[0] + "\n\n" + points, Reading.plain(wrap(whole[0], 50) + "\n\n" + points), "points that end with a semicolon stay beside a text that was cut");
        for (int width : new int[]{45, 50, 72, 80, 100, 130, 160}) {
            for (String s : whole) eq(s, Reading.plain(wrap(s, width)), "cut after " + width + " letters");
            eq(whole[0] + "\n\n" + whole[1], Reading.plain(wrap(whole[0], width) + "\n\n" + wrap(whole[1], width)), "two paragraphs cut after " + width);
        }
        eq("Die Haus- und Gartenarbeit bleibt.", Reading.joinLines(Arrays.asList("Die Haus-", "und Gartenarbeit bleibt.")), "Haus- und Gartenarbeit");
        eq("Die Nord-Süd-Straße ist offen.", Reading.joinLines(Arrays.asList("Die Nord-", "Süd-Straße ist offen.")), "Nord-Süd");
        eq("Das Wetter bleibt schön.", Reading.joinLines(Arrays.asList("Das Wet-", "ter bleibt schön.")), "Wet-ter");
    }

    /** Cut into lines of so many letters, as a mail program does it. */
    private static String wrap(String s, int width) {
        StringBuilder b = new StringBuilder();
        int line = 0;
        for (String w : s.split(" ")) {
            if (line > 0 && line + 1 + w.length() > width) {
                b.append('\n');
                line = 0;
            } else if (line > 0) {
                b.append(' ');
                line++;
            }
            b.append(w);
            line += w.length();
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ PDF

    static void pdf() {
        List<List<String>> pages = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            pages.add(new ArrayList<>(Arrays.asList(i % 2 == 0 ? "Das Haus am Kanal" : "Marta Lindt",
                    i == 1 ? "Kapitel 1" : i == 4 ? "Kapitel 2" : i + ". Woche",
                    "Auf Seite " + i + " steht ein ganzer Satz.", i == 3 ? "Nirgends." : "Hallo.",
                    i == 5 ? "Dann ging sie in den Gar-" : "Ende.", String.valueOf(i))));
        }
        pages.get(5).set(1, "ten und sah nach den Rosen.");
        String t = Reading.pdfText(pages);
        ok(t.contains("Kapitel 1\n\nAuf Seite 1") && t.contains("Kapitel 2\n\nAuf Seite 4"), "pdf: chapters stay: " + t);
        ok(t.contains("\n\nNirgends.\n\n"), "pdf: a short sentence stays");
        eq(1, (t + " ").split("Das Haus am Kanal").length - 1, "pdf: what stands on top of the pages is there once");
        eq(1, (t + " ").split("Marta Lindt").length - 1, "pdf: left and right pages");
        ok(!t.matches("(?s).*\\n\\d\\n.*") && !t.endsWith("6"), "pdf: no page numbers");
        ok(t.contains("Dann ging sie in den Garten und sah nach den Rosen."), "pdf: a sentence over two pages is one: " + t);
        // a workbook: an exercise on each page, the book's name with the page's number, opening hours, prices, a day
        pages.clear();
        for (int i = 1; i <= 8; i++) pages.add(Arrays.asList("Übung " + i, "Schreiben Sie Satz " + i + " in Ihr Heft.", "0" + i + ":00 – 12:00", i + ",50 €", "2" + i + ".12.2026",
                i + " €", "***", "Deutsch im Alltag " + (i + 11), String.valueOf(i + 11)));
        t = Reading.pdfText(pages);
        for (int i = 1; i <= 8; i++) for (String s : new String[]{"Übung " + i, "0" + i + ":00 – 12:00", i + ",50 €", i + " €", "2" + i + ".12.2026"}) ok(("\n" + t + "\n").contains("\n" + s + "\n"), "pdf: stays: " + s + ": " + t);
        eq(1, t.split("Deutsch im Alltag", -1).length - 1, "pdf: the book's name once, with the page's number or not");
        ok(!("\n" + t + "\n").contains("\n12\n") && !t.contains("*"), "pdf: no page number, no line of signs");
        eq("", Reading.pdfText(Arrays.asList(Arrays.asList("Seite 1 von 2", "- 1 -"), new ArrayList<>())), "pdf: only page numbers");
    }

    // ------------------------------------------------------------------ pages, parts

    static void paging() {
        // a conversation in one paragraph of 200 lines: its lines stay
        StringBuilder talk = new StringBuilder();
        for (int i = 0; i < 200; i++) talk.append(i % 2 == 0 ? "Mia: Kommst du heute mit mir ins Kino? Um acht?" : "Ben: Ja, z. B. mit Tom.").append(i < 199 ? "\n" : "");
        List<String> p = Reading.pages(talk.toString(), Lang.DE, Reading.LAYOUT);
        ok(p.size() > 2, "a long conversation has pages: " + p.size());
        eq(talk.toString(), String.join("\n", p), "a long conversation keeps every line");
        for (String x : p) ok(Reading.count(x) <= Reading.PAGE_WORDS, "no page is too long");
        // one long paragraph: cut after a sentence, not after "z. B."
        StringBuilder para = new StringBuilder();
        for (int i = 0; i < 160; i++) para.append("Wir essen gern Obst, z. B. Äpfel und Birnen. ");
        for (String x : Reading.pages(para.toString().trim(), Lang.DE, Reading.LAYOUT)) ok(x.endsWith("Birnen.") && x.startsWith("Wir"), "a page ends with a sentence");
        // a text kept before 2.09: cut into pages as it was, so its page is the same one; soft hyphens are taken out
        List<String> old = Reading.pages(talk.toString());
        eq(talk.toString().replace("\n", " "), String.join(" ", old).replace("\n", " "), "old layout: nothing lost");
        ok(!old.get(0).contains("\n"), "old layout: as it was");
        eq(Arrays.asList("Die Bundesregierung tagt."), Reading.pages("Die Bun\u00ADdes\u00ADregierung tagt."), "old layout: soft hyphens");
        // a smiley between two sentences of a long paragraph is not lost
        String smiley = "Wir essen gern Obst und trinken Tee. ".repeat(80) + "😀 " + "Wir essen gern Brot und trinken Saft. ".repeat(80) + "🎉";
        String joined = String.join(" ", Reading.pages(smiley, Lang.DE, Reading.LAYOUT));
        eq(smiley, joined, "signs only stay in a long paragraph");
        // the place of a word on the page → the sentence read aloud
        List<int[]> rs = Reading.sentenceRanges("Eins ist da. Zwei auch.\nDrei nicht.", 1500);
        eq(0, Reading.sentenceIndex(rs, 3), "the first sentence");
        eq(1, Reading.sentenceIndex(rs, 14), "the second");
        eq(2, Reading.sentenceIndex(rs, 23), "a line's end: the next one");
        eq(2, Reading.sentenceIndex(rs, 99), "past the end: the last");
        eq(0, Reading.sentenceIndex(new ArrayList<>(), 5), "no sentence");
    }

    static void parts() {
        // a novel on one web page: whole, to its last word
        String novel = "<html><title>Roman</title><body><h1>Roman</h1>" + "<p>Ein Satz über die Stadt, der hier steht. Und noch einer.</p>\n".repeat(20_000) + "<p>Das ist das letzte Wort.</p></body></html>";
        String all = Reading.fromHtml(novel)[1];
        ok(all.length() > 1_100_000 && all.endsWith("Das ist das letzte Wort."), "a very long page is whole: " + all.length());
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 300; i++) b.append("Absatz ").append(i).append(" hat hier einen Satz. Und noch einen.\n\n");
        String t = b.toString().trim();
        int e = Reading.partEnd(t, 5000);
        ok(e <= 5000 && e > 4000 && t.substring(0, e).endsWith("\n\n"), "a part ends with a paragraph");
        eq(t.length(), Reading.partEnd(t, t.length()), "a text that fits is whole");
        String one = t.replaceAll("\\s+", " ");
        ok(one.substring(0, Reading.partEnd(one, 5000)).endsWith(". "), "else with a sentence");
        String dates = "Der Kurs beginnt am 3. Mai im 2. Stock, z. B. mit Frau Berg. ".repeat(200);
        for (int max = 5000; max < 5070; max++) ok(dates.substring(0, Reading.partEnd(dates, max)).endsWith("Berg. "), "not after \"am 3.\" or \"z. B.\": " + max);
        String lump = "x".repeat(4999) + "\uD83D\uDE00";
        eq(4999, Reading.partEnd(lump, 5000), "no sign is cut in two");
        ok(Reading.binary("PNG\u0000\u0001\u0002\u0003\u0000\u0000abc") && !Reading.binary("Ein Text.\r\n\tNoch einer.") && !Reading.binary(""), "a picture is no text");
    }

    // ------------------------------------------------------------------ what is kept

    private static File temp(String name) throws IOException {
        return Files.createTempDirectory("trilingo-" + name).toFile();
    }

    static void kept() throws IOException {
        File dir = temp("reader"), rests = new File(temp("rests"), "reader");
        Library lib = new Library(dir, rests);
        Library.Item a = lib.add("Ein Buch", "buch.epub", Lang.DE, "Der erste Teil des Buches.", 1_000_000);
        eq(Reading.LAYOUT, a.layout, "a new text has the new layout");
        a.part = 1;
        a.more = true;
        a.place = 77;
        a.pdfPages = 312;
        a.pdfTo = 60;
        a.pdfLost = 2;
        ok(lib.setRest(a, "Der zweite Teil."), "the rest is put aside");
        lib.update(a, 3, 9, 80, 1_000_001);
        lib = new Library(dir, rests);
        a = lib.items().get(0);
        eq("3/9/77/1/true/312/60/2", a.page + "/" + a.pages + "/" + a.place + "/" + a.part + "/" + a.more + "/" + a.pdfPages + "/" + a.pdfTo + "/" + a.pdfLost, "kept in the list's file");
        eq("Der zweite Teil.", FileStore.read(lib.rest(a)), "and its rest");
        // the next part: the rest moves on
        Library.Item b = lib.add("Ein Buch · 2", "buch.epub", Lang.DE, "Der zweite Teil.", 1_000_002);
        File pdf = new File(temp("cache"), "x.pdf");
        Files.write(pdf.toPath(), new byte[]{1, 2, 3});
        ok(lib.setRest(b, pdf) && !pdf.exists() && lib.rest(b).getName().endsWith(".pdf"), "a PDF's copy moves to it");
        lib.setRest(a, "");
        eq(null, lib.rest(a), "nothing left at the first one");
        a.next = b.id;
        lib.save();
        // a backup and another phone: the texts with their places, without the rests
        Library other = new Library(temp("reader2"), new File(temp("rests2"), "r"));
        other.merge(lib.toJson(100_000, 100_000));
        Library.Item a2 = other.get(a.id);
        eq("3/77/1/true/" + b.id + "/312", a2.page + "/" + a2.place + "/" + a2.layout + "/" + a2.more + "/" + a2.next + "/" + a2.pdfPages, "in a backup too");
        eq(null, other.rest(a2), "the rest is on the first phone only");
        lib.remove(b);
        eq(0, rests.listFiles().length, "removed with its rest");
        // the rest of a text that is gone goes when the app starts
        Files.write(new File(rests, "zz9.txt").toPath(), new byte[]{1});
        new Library(dir, rests);
        eq(0, rests.listFiles().length, "no rest without its text");
        // the language corrected
        lib.setLang(a, Lang.EN);
        a = new Library(dir, rests).get(a.id);
        eq(Lang.EN + "/-1/3", a.lang + "/" + a.percent + "/" + a.page, "its language, its page as before");

        // a list written by 2.08, and a backup from there: read as before
        File was = temp("reader208");
        Files.write(new File(was, "library.json").toPath(), ("{\"texts\":[{\"id\":\"abc1\",\"t\":\"Alt\",\"s\":\"\",\"l\":\"de\",\"p\":4,\"n\":7,\"k\":66,\"o\":5}]}").getBytes(StandardCharsets.UTF_8));
        Files.write(new File(was, "text-abc1.txt").toPath(), "Ein alter Text.".getBytes(StandardCharsets.UTF_8));
        Library.Item old = new Library(was).items().get(0);
        eq("4/7/66/0/0/0/false/null", old.page + "/" + old.pages + "/" + old.percent + "/" + old.layout + "/" + old.place + "/" + old.part + "/" + old.more + "/" + old.next, "an old text is as it was");
        Library fresh = new Library(temp("reader3"));
        fresh.merge("{\"texts\":[{\"id\":\"abc1\",\"title\":\"Alt\",\"lang\":\"de\",\"page\":4,\"pages\":7,\"body\":\"Ein alter Text.\",\"next\":\"../x\",\"place\":-5,\"pdfPages\":9e9}]}");
        old = fresh.items().get(0);
        eq("4/0/0/null/100000", old.page + "/" + old.layout + "/" + old.place + "/" + old.next + "/" + old.pdfPages, "a backup of 2.08, and strange values");
        ok(!new Library(was).toJson(1000, 1000).contains("layout"), "nothing new is written for an old text");
    }

    /** A book in four parts: the number of the part, its text, what comes after it. */
    private static Library.Item part(Library lib, int k, String rest, Library.Item before, long now) {
        Library.Part p = new Library.Part();
        p.number = k;
        p.rest = rest;
        p.before = before;
        return lib.add(k == 1 ? "Buch" : "Buch · " + k, "buch.txt", Lang.DE, "Das ist der Teil " + k + " des Buches.", now, p);
    }

    /** All that can be read from {@code i} on, as the button at a text's end goes on. */
    private static String walk(Library lib, Library.Item i) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int n = 0; i != null && n < 9; n++) {
            b.append(i.part);
            Library.Item after = i.next == null ? null : lib.get(i.next);
            File rest = lib.rest(i);
            if (after == null && rest == null) return b.append(i.more ? " and no way on" : "").toString();
            if (after == null) {
                String r = FileStore.read(rest);
                after = part(lib, i.part + 1, r.length() > 1 ? r.substring(1) : "", i, 2_000_000 + n);
            }
            i = after;
        }
        return b.toString();
    }

    /** A long text on another phone: its parts come with the backup, what comes after them does not. */
    static void restored() throws IOException {
        Library lib = new Library(temp("long"), new File(temp("longrests"), "r"));
        Library.Item one = part(lib, 1, "234", null, 1_000_000);
        ok(new Library(temp("none")).items().isEmpty() && one.more && one.part == 1 && "234".equals(FileStore.read(lib.rest(one))), "a part with its rest");
        Library.Item two = part(lib, 2, "34", one, 1_000_001);
        eq(two.id + "/null/34", one.next + "/" + lib.rest(one) + "/" + FileStore.read(lib.rest(two)), "the rest is the second part's now");
        // opened again while the second part is here: nothing is put aside twice
        eq(one, part(lib, 1, "234", null, 1_000_002), "the same text again");
        eq(two.id + "/null/true", one.next + "/" + lib.rest(one) + "/" + one.more, "goes on with the second part");
        eq("1234", walk(lib, one), "all parts on the first phone");

        File rests = new File(temp("longrests2"), "r");
        Library first = new Library(temp("long1"), new File(temp("longrests1"), "r")), other = new Library(temp("long2"), rests);
        one = part(first, 1, "234", null, 1_000_000);
        two = part(first, 2, "34", one, 1_000_001);
        first.update(two, 3, 9, 50, 1_000_002);
        other.merge(first.toJson(100_000, 100_000));
        eq("12 and no way on", walk(other, other.get(one.id)), "on the other phone nothing follows the second part");
        Library.Item again = part(other, 1, "234", null, 1_000_003);
        eq(one.id, again.id, "the file opened again: the same text");
        eq("1234", walk(other, again), "all parts can be read");
        eq(4, other.items().size(), "no part is there twice");
        eq(3, other.get(two.id).page, "the second part's page is as it was");

        // a PDF: its copy goes from part to part; what is written is told by the list
        File copy = new File(temp("cache2"), "reader-old-1.pdf");
        Files.write(copy.toPath(), new byte[]{1, 2, 3});
        Library.Part p = new Library.Part();
        p.number = 1;
        p.pdfTo = 60;
        p.pdfPages = 200;
        p.pdf = copy;
        Library.Item a = other.add("Heft", "heft.pdf", Lang.DE, "Seiten eins bis sechzig.", 1_000_004, p);
        ok(!copy.exists() && other.rest(a).getName().equals(a.id + ".pdf") && a.more, "the copy is kept with the text");
        Library.Part q = new Library.Part();
        q.number = 2;
        q.pdfFrom = 60;
        q.pdfTo = 120;
        q.pdfPages = 200;
        q.pdf = other.rest(a);
        q.before = a;
        Library.Item b = other.add("Heft · 2", "heft.pdf", Lang.DE, "Seiten bis hundertzwanzig.", 1_000_005, q);
        eq(b.id + "/null/" + b.id + ".pdf", a.next + "/" + other.rest(a) + "/" + other.rest(b).getName(), "then with the next one");
        // nothing but pictures after it: no way on is offered, the copy goes
        other.ended(b);
        eq("false/null/200", b.more + "/" + other.rest(b) + "/" + b.pdfTo, "the last pages have no text");

        // copies in the cache that an earlier start left
        File cache = temp("cache3");
        for (String n : new String[]{"reader-1-5.pdf", "reader-77.pdf", "reader-2-5.pdf", "scan.pdf", "reader.txt"}) Files.write(new File(cache, n).toPath(), new byte[]{1});
        Library.sweep(cache, "reader-2-");
        String[] left = cache.list();
        Arrays.sort(left);
        eq(Arrays.asList("reader-2-5.pdf", "reader.txt", "scan.pdf"), Arrays.asList(left), "old copies go, others stay");
        Library.sweep(new File(cache, "none"), "reader-2-");
    }

    /** What a file holds: told by its first letters, then by its type and name. */
    static void kinds() {
        String[][] all = {
            {"text", "PKW und Bus: was kostet der Weg zur Arbeit?", "verkehr.txt", "text/plain"},
            {"zip", "PK\u0003\u0004\u0014", "buch.epub", "application/epub+zip"},
            {"pdf", "%PDF-1.7", "", "application/octet-stream"},
            {"pdf", "%PDF-1.7", "x", "text/html"},
            {"pdf", "\n\n%PDF-1.4", "brief.pdf", ""},
            {"pdf", "junk %PDF-1.4", "brief.pdf", "text/html"},
            {"html", "<!DOCTYPE html><title>Anmelden</title>", "brief.pdf", "text/html"},
            {"html", "Bitte melden Sie sich an.", "brief.pdf", "text/html; charset=utf-8"},
            {"html", "\n<html><body>Anmelden", "brief.pdf", "application/pdf"},
            {"html", "<h1>Mein Tag</h1>\n<p>Ich stehe um sechs Uhr auf.</p>", "tag.txt", "text/plain"},
            {"html", "\u00EF\u00BB\u00BF<div class=\"text\">\n<p>Ich stehe auf.</p></div>", "", ""},
            {"html", "\u00FF\u00FE<\0h\0t\0m\0l\0>\0", "", ""},
            {"html", "Mein Tag", "tag.HTM", ""},
            {"text", "<- so sieht ein Pfeil aus, und 3 < 4", "", "text/plain"},
            {"text", "<Mia> Kommst du? <Ben> Ja.", "chat.txt", "text/plain"},
            {"rtf", "{\\rtf1\\ansi Hallo", "brief.txt", "text/plain"},
            {"text", "", "", ""}
        };
        for (String[] a : all) eq(a[0], Reading.kind(a[1].getBytes(StandardCharsets.ISO_8859_1), a[2], a[3]), "what it holds: " + a[1] + "|" + a[2] + "|" + a[3]);
    }

    /** "I know all 60 blue words here" can be undone: only what that tap added goes. */
    static void marked() throws IOException {
        Library lib = new Library(temp("known"));
        lib.setKnown(Lang.DE, "Haus", true);
        List<String> added = lib.addKnown(Lang.DE, Arrays.asList("Haus", "Garten", "garten", "Tür"));
        eq(Arrays.asList(Reading.key("Garten"), Reading.key("Tür")), added, "what was not known before");
        lib.forget(Lang.DE, added, new ArrayList<>());
        ok(lib.isKnown(Lang.DE, "Haus") && !lib.isKnown(Lang.DE, "Garten") && !lib.isKnown(Lang.DE, "Tür"), "undone");
        eq(1, lib.knownCount(Lang.DE), "one word known, as before");

        // "Not known yet": one word is never both, and Undo brings it back
        lib.setNotKnown(Lang.DE, "Haus", true);
        ok(lib.isNotKnown(Lang.DE, "haus") && !lib.isKnown(Lang.DE, "Haus") && !lib.isNotKnown(Lang.EN, "Haus"), "not known, in German");
        List<String> page = Arrays.asList("Haus", "Garten"), not = lib.notKnown(Lang.DE, page);
        added = lib.addKnown(Lang.DE, page);
        ok(lib.isKnown(Lang.DE, "Haus") && !lib.isNotKnown(Lang.DE, "Haus"), "all of the page known");
        lib.forget(Lang.DE, added, not);
        ok(!lib.isKnown(Lang.DE, "Haus") && lib.isNotKnown(Lang.DE, "Haus") && !lib.isNotKnown(Lang.DE, "Garten"), "undone: not known again");
        File dir = temp("notknown");
        Library one = new Library(dir);
        one.setNotKnown(Lang.EN, "house", true);
        one.setKnown(Lang.EN, "garden", true);
        Library again = new Library(dir);
        ok(again.isNotKnown(Lang.EN, "house") && again.isKnown(Lang.EN, "garden"), "kept over a start");
        // a backup: the phone's own marks go before it
        Library other = new Library(temp("notknown2"));
        other.setKnown(Lang.EN, "house", true);
        other.setNotKnown(Lang.EN, "garden", true);
        other.merge(again.toJson(1000, 10_000));
        ok(other.isKnown(Lang.EN, "house") && !other.isNotKnown(Lang.EN, "house"), "known here stays known");
        ok(other.isNotKnown(Lang.EN, "garden") && !other.isKnown(Lang.EN, "garden"), "not known here stays so");
        Library empty = new Library(temp("notknown3"));
        empty.merge(again.toJson(1000, 10_000));
        ok(empty.isNotKnown(Lang.EN, "house") && empty.isKnown(Lang.EN, "garden"), "a new phone takes both");
        ok(!new Library(temp("notknown4")).toJson(1000, 10_000).contains("notKnown"), "none: the backup is as before");
        one.setKnown(Lang.EN, "house", true);
        ok(!one.isNotKnown(Lang.EN, "house"), "\"I know this word\" takes it back");
    }
}
