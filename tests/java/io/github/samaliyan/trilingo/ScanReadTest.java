package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * "Scan text" without a phone: how large a picture is read and in which strips, the lines of the strips put together
 * (none twice, none cut), the lines a finger chooses, the lines of a sentence joined for the translation, the parts
 * the services accept, and the language of a tapped word.
 */
public final class ScanReadTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean b, String what) {
        eq(true, b, what);
    }

    public static void main(String[] args) throws IOException {
        size();
        strips();
        inFile();
        merge();
        choose();
        askew();
        creep();
        halves();
        flow();
        stories();
        parts();
        language();
        photo();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ sizes

    static String size(int w, int h) {
        ScanPlan p = ScanPlan.of(w, h, false);
        return p.w + "x" + p.h + " in " + p.strips.size() + (p.more ? " and more" : "");
    }

    static void size() {
        // photos: as before, about 1500 to 3000 px on the long side
        eq("2000x1500 in 1", size(4000, 3000), "a 12 megapixel photo");
        eq("1500x2000 in 1", size(3000, 4000), "the same upright");
        eq("2000x1500 in 1", size(8000, 6000), "a 48 megapixel photo");
        eq("1600x1200 in 1", size(1600, 1200), "a small photo is not made smaller");
        eq("1080x600 in 1", size(1080, 600), "a sign");
        // screenshots keep their size: letters of 14 sp are 20 to 30 px high
        eq("1080x2400 in 1", size(1080, 2400), "a screenshot");
        eq("1440x3200 in 1", size(1440, 3200), "a screenshot of a sharp screen (was halved to 720 px)");
        eq("1080x3200 in 1", size(1080, 3200), "a screen and a half (was halved to 540 px)");
        // long screenshots in strips, not made small (were 270 and 135 px wide)
        eq("1080x6500 in 3", size(1080, 6500), "a chat");
        eq("1080x12000 in 6", size(1080, 12000), "an article");
        eq("1080x20000 in 10", size(1080, 20000), "a long article");
        eq("1080x43416 in 20 and more", size(1080, 60000), "too long: only the first part, which is said");
        eq("1440x16000 in 7", size(1440, 16000), "a long one of a sharp screen");
        eq("1100x9000 in 4", size(2200, 18000), "a very wide long one is halved");
        eq("1800x4600 in 2", size(1800, 4600), "a long one of a tablet (was halved to 900 px)");
        eq("1512x2016 in 1", size(3024, 4032), "a photo a little over the longest side is none");
        eq("2500x375 in 1", size(10000, 1500), "a panorama: as before, no wider than a phone draws");
    }

    /** For every size: what is in memory at once stays small, letters large enough, every line whole in some strip. */
    static void strips() {
        int most = 0;
        for (int w = 100; w <= 9000; w += 137) for (int h = 100; h <= 40000; h = h * 11 / 10 + 13) for (int low = 0; low < 2; low++) {
            ScanPlan p = ScanPlan.of(w, h, low == 1);
            String what = w + "x" + h + (low == 1 ? " low" : "");
            int read = 0, before = 0;
            for (int i = 0; i < p.strips.size(); i++) {
                int[] s = p.strips.get(i);
                read = Math.max(read, p.w * (s[1] - s[0]));
                if (i > 0 && before - s[0] < ScanPlan.overlap(p.w)) eq("overlap", before - s[0], what + ": strip " + i);
                before = s[1];
                int[] piece = p.piece(i);
                if (piece[0] < s[0] || piece[1] > s[1] || piece[1] - piece[0] > ScanPlan.LONGEST) eq("inside its strip", Arrays.toString(piece), what);
                if (piece[0] != (i == 0 ? 0 : p.piece(i - 1)[1])) eq("no gap", Arrays.toString(piece), what);
            }
            if (p.strips.get(0)[0] != 0 || before != p.h || p.piece(p.strips.size() - 1)[1] != p.h) eq("the whole picture", p.h, what);
            if (!p.more && p.h != Math.max(1, h / p.sample)) eq(h / p.sample, p.h, what + ": height");
            most = Math.max(most, read);
            if (read > (low == 1 && p.strips.size() == 1 ? ScanPlan.WHOLE_LOW : ScanPlan.WHOLE)) eq("little memory", read, what);
            if (p.strips.size() > 1 && p.sample > 1 && p.w < ScanPlan.SHORT) eq("large letters", p.w, what);
            int[] shown = ScanPlan.shown(p.w, p.h, 1080, low == 1);
            long bytes = (long) shown[0] * (long) Math.ceil((double) p.h * shown[0] / p.w) * shown[1];
            if (p.strips.size() > 1 && bytes > (low == 1 ? ScanPlan.SHOWN_LOW : ScanPlan.SHOWN) * 1.02) eq("little memory on the screen", bytes, what);
            ScanPlan all = ScanPlan.whole(w, h, low == 1);
            if ((long) all.w * (h / all.sample) > ScanPlan.WHOLE) eq("little memory as a whole", all.w + "x" + h / all.sample, what);
        }
        ok(most <= ScanPlan.WHOLE, "no more than " + ScanPlan.WHOLE + " pixels at once: " + most);
        // little is read twice: only what the strips share
        ScanPlan chat = ScanPlan.of(1080, 5200, false);
        eq("[0, 1878] [1661, 3539] [3322, 5200]", Arrays.toString(chat.strips.get(0)) + " " + Arrays.toString(chat.strips.get(1)) + " " + Arrays.toString(chat.strips.get(2)), "5200 px in three");
        eq("[1080, 2]", Arrays.toString(ScanPlan.shown(1080, 12000, 1080, false)), "12000 px high: sharp on the screen, 26 MB");
        eq("[720, 4]", Arrays.toString(ScanPlan.shown(1080, 12000, 720, false)), "on a small screen: 23 MB, all colours");
        eq("[720, 2]", Arrays.toString(ScanPlan.shown(1080, 12000, 720, true)), "a phone with little memory: 12 MB");
    }

    /** The part of the file for a part of the upright picture: tried on pictures of numbers, for each way a phone is held. */
    static void inFile() {
        int fw = 5, fh = 3;
        for (int deg = 0; deg < 360; deg += 90) {
            boolean side = deg % 180 != 0;
            int w = side ? fh : fw, h = side ? fw : fh;
            int[][] up = new int[h][w];
            for (int y = 0; y < fh; y++) for (int x = 0; x < fw; x++) {
                int v = y * fw + x;
                if (deg == 0) up[y][x] = v;
                else if (deg == 90) up[x][fh - 1 - y] = v;
                else if (deg == 180) up[fh - 1 - y][fw - 1 - x] = v;
                else up[fw - 1 - x][y] = v;
            }
            for (int t = 0; t < h; t++) for (int b = t + 1; b <= h; b++) for (int l = 0; l < w; l++) for (int r = l + 1; r <= w; r++) {
                Set<Integer> want = new HashSet<>(), got = new HashSet<>();
                for (int y = t; y < b; y++) for (int x = l; x < r; x++) want.add(up[y][x]);
                int[] f = ScanPlan.inFile(new int[]{l, t, r, b}, w, h, deg);
                for (int y = f[1]; y < f[3]; y++) for (int x = f[0]; x < f[2]; x++) got.add(y * fw + x);
                if (!want.equals(got)) eq(want, got, deg + " degrees " + l + "," + t + "," + r + "," + b);
            }
        }
        ok(true, "parts of a turned file");
    }

    // ------------------------------------------------------------------ strips put together

    /** A line of {@code text} whose letters are {@code high} px high, at (x, y). */
    static ScanPage.Line line(String text, int x, int y, int high, int block) {
        ScanPage.Line l = new ScanPage.Line(text, x, y, x + text.length() * high / 2, y + high, block);
        int at = x;
        for (String w : text.split(" ")) {
            int to = at + w.length() * high / 2;
            l.words.add(new ScanText.Item(w, at, y, to, y + high));
            at = to + high / 2;
        }
        return l;
    }

    /** What the recogniser gives for one strip: whole lines, a cut one as nonsense, blocks numbered anew, places a little off. */
    static List<ScanPage.Line> seen(List<ScanPage.Line> page, int top, int bottom, Random rnd) {
        List<ScanPage.Line> out = new ArrayList<>();
        int block = -1, before = -1;
        for (ScanPage.Line l : page) {
            int t = Math.max(l.top, top), b = Math.min(l.bottom, bottom);
            if (b - t < 5) continue;
            if (l.block != before) block++;
            before = l.block;
            int off = rnd.nextInt(5) - 2;
            boolean cut = t > l.top || b < l.bottom;
            ScanPage.Line n = new ScanPage.Line(cut ? "l1|i " + l.text.replace('e', 'c') : l.text, l.left + off, cut ? t : t + off / 2, l.right + off, cut ? b : b + off / 2, block);
            for (ScanText.Item w : l.words)
                n.words.add(new ScanText.Item(cut ? w.raw.replace('e', 'c') : w.raw, w.left + off, n.top, w.right + off, n.bottom));
            out.add(n);
        }
        return out;
    }

    /**
     * A recogniser that is not the same twice: it groups lines into other blocks ({@code split}: how often), misses a line
     * ({@code miss}), and its box of a line cut in half ends some way before the edge ({@code gap}, in px).
     */
    static List<ScanPage.Line> moody(List<ScanPage.Line> strip, int top, int bottom, Random rnd, double split, double miss, int gap) {
        List<ScanPage.Line> out = new ArrayList<>();
        int block = 0, before = strip.isEmpty() ? 0 : strip.get(0).block;
        for (ScanPage.Line l : strip) {
            boolean other = l.block != before;
            before = l.block;
            if (other ? rnd.nextDouble() >= split || l.top < (out.isEmpty() ? 0 : out.get(out.size() - 1).top) : rnd.nextDouble() < split) block++;
            if (rnd.nextDouble() < miss) continue;
            int g = l.text.startsWith("l1|i") ? rnd.nextInt(gap + 1) : 0;
            int t = l.top == top ? Math.min(l.bottom - 4, l.top + g) : l.top, b = l.bottom == bottom ? Math.max(t + 4, l.bottom - g) : l.bottom;
            ScanPage.Line n = new ScanPage.Line(l.text, l.left, t, l.right, b, block);
            for (ScanText.Item w : l.words) n.words.add(new ScanText.Item(w.raw, w.left, t, w.right, b));
            out.add(n);
        }
        return out;
    }

    static ScanPage read(List<ScanPage.Line> page, int w, int h, Random rnd) {
        return read(page, w, h, rnd, 0, 0, 0);
    }

    static ScanPage read(List<ScanPage.Line> page, int w, int h, Random rnd, double split, double miss, int gap) {
        ScanPlan p = ScanPlan.of(w, h, false);
        ScanPage out = new ScanPage();
        for (int[] s : p.strips) out.add(moody(seen(page, s[0], s[1], rnd), s[0], s[1], rnd, split, miss, gap), s[0], s[1]);
        return out;
    }

    static void merge() {
        Random rnd = new Random(5);
        // a long page of paragraphs in letters of all sizes: read in strips it is the same text
        for (int round = 0; round < 60; round++) {
            List<ScanPage.Line> page = new ArrayList<>();
            int y = 40, n = 0, block = 0;
            while (y < 11000) {
                int high = 24 + rnd.nextInt(60), many = 1 + rnd.nextInt(9);
                for (int i = 0; i < many; i++) {
                    page.add(line("Zeile " + n++ + " mit einem Text", 40, y, high, block));
                    y += high + high / 3;
                }
                block++;
                y += high * 2 + rnd.nextInt(300);
            }
            ScanPage all = new ScanPage();
            all.add(page, 0, y + 200);
            ScanPage got = read(page, 1080, y + 200, rnd);
            if (!all.text().equals(got.text())) {
                eq(all.text(), got.text(), "round " + round);
                break;
            }
        }
        ok(true, "pages in strips");
        // two columns side by side, cut by the strips: each goes on where it stopped
        List<ScanPage.Line> two = new ArrayList<>();
        for (int c = 0; c < 2; c++) for (int i = 0; i < 100; i++) two.add(line((c == 0 ? "links " : "rechts ") + i, 40 + c * 540, 40 + i * 60, 40, c));
        ScanPage all = new ScanPage();
        all.add(two, 0, 6200);
        eq(all.text(), read(two, 1080, 6200, rnd).text(), "two columns");
        // a recogniser that groups the lines of each strip in another way, misses some, or draws the box of half a line too
        // small: the lines stay in the order of the page, and no half line stays
        String[] how = {"other blocks", "missed lines", "small boxes of cut lines", "all of it"};
        double[][] moods = {{.1, 0, 0}, {0, .03, 0}, {0, 0, 12}, {.05, .02, 12}};
        for (int columns = 1; columns <= 2; columns++) for (int m = 0; m < how.length; m++) {
            int wrong = 0, cut = 0, twice = 0, lost = 0;
            for (int round = 0; round < 150; round++) {
                List<ScanPage.Line> pg = new ArrayList<>();
                int block = 0, n = 0;
                for (int c = 0; c < columns; c++) {
                    int y = 40 + rnd.nextInt(60);
                    while (y < 9000) {
                        int high = 30 + rnd.nextInt(20), many = 1 + rnd.nextInt(8);
                        for (int i = 0; i < many; i++) {
                            pg.add(line("nr" + n++ + " eine Zeile", 40 + 540 * c, y, high, block));
                            y += high + high / 3 + rnd.nextInt(3);
                        }
                        block++;
                        y += high + rnd.nextInt(120);
                    }
                }
                ScanPage g = read(pg, 1080, 9700, rnd, moods[m][0], moods[m][1], (int) moods[m][2]);
                int last = -1;
                Set<Integer> there = new HashSet<>();
                boolean ordered = true;
                for (ScanPage.Line l : g.lines) {
                    if (l.text.contains("Zcilc")) cut++;
                    for (ScanText.Item w : l.words) if (w.raw.matches("nr\\d+")) {
                        int no = Integer.parseInt(w.raw.substring(2));
                        if (!there.add(no)) twice++;
                        if (no < last) ordered = false;
                        last = no;
                    }
                }
                if (!ordered) wrong++;
                lost += n - there.size();
            }
            String what = columns + (columns == 1 ? " column, " : " columns, ") + how[m];
            eq(0, wrong, what + ": pages in the wrong order");
            eq(0, twice, what + ": lines there twice");
            // (a line missed in the one strip where it is whole cannot be there)
            if (moods[m][1] == 0) eq("0 0", cut + " " + lost, what + ": half lines, lines lost");
        }
        // each word is there once, and knows its line
        ScanPage p = read(two, 1080, 6200, rnd);
        eq(400, p.words().size() + numbers(p), "every word once");
        for (ScanText.Item w : p.words()) if (!p.lines.get(w.line).words.contains(w)) eq("its line", w.line, w.text);
        // a line higher than what two strips share is cut in both: kept once
        List<ScanPage.Line> big = new ArrayList<>(Arrays.asList(line("oben", 40, 100, 40, 0), line("RIESIG", 40, 2100, 420, 1), line("unten", 40, 4500, 40, 2)));
        ScanPage b = new ScanPage();
        b.add(seen(big, 0, 2376, rnd), 0, 2376);
        b.add(seen(big, 2160, 4600, rnd), 2160, 4600);
        eq(3, b.lines.size(), "a letter higher than the overlap: " + b.text());
        // the second strip saw only half of a line the first one saw whole, or the other way round: nothing twice, nothing lost
        ScanPage h = new ScanPage();
        h.add(new ArrayList<>(Arrays.asList(line("Guten", 40, 2200, 40, 0))), 0, 2376);
        h.add(new ArrayList<>(Arrays.asList(line("Guten Morgen", 41, 2201, 40, 0), line("Anna", 40, 2260, 40, 0))), 2160, 4600);
        eq("Guten\nMorgen\nAnna", h.text(), "half a line read before");
        // one picture, one strip: the text as it was read
        ScanPage one = new ScanPage();
        one.add(Arrays.asList(line("Bitte die Tür", 0, 0, 20, 0), line("schließen", 0, 30, 20, 0), line("Exit", 0, 200, 20, 1)), 0, 300);
        eq("Bitte die Tür\nschließen\n\nExit", one.text(), "lines, and a blank line between blocks");
        eq("Bitte die Tür\nschließen", one.blockText(1), "the block of a line");
    }

    static int numbers(ScanPage p) {
        int n = 0;
        for (ScanPage.Line l : p.lines) for (ScanText.Item w : l.words) if (w.text.isEmpty()) n++;
        return n;
    }

    // ------------------------------------------------------------------ choosing lines

    static String chosen(ScanPage p, float x1, float y1, float x2, float y2) {
        return ScanPage.text(p.chosen(p.at(x1, y1, 60), x1, y1, x2, y2)).replace('\n', '/');
    }

    static void choose() {
        ScanPage p = new ScanPage();
        List<ScanPage.Line> ls = new ArrayList<>();
        ls.add(line("Der Zug nach Bonn faehrt heute", 20, 100, 40, 0));       // 20 to 620
        ls.add(line("leider nicht.", 20, 150, 40, 0));                       // a short last line
        ls.add(line("Bitte nehmen Sie den Bus an", 20, 250, 40, 1));
        ls.add(line("der Haltestelle.", 20, 300, 40, 1));
        ls.add(line("Rechts steht etwas anderes", 700, 100, 40, 2));
        ls.add(line("in der zweiten Spalte.", 700, 150, 40, 2));
        p.add(ls, 0, 400);
        eq("Der Zug nach Bonn faehrt heute", chosen(p, 500, 120, 500, 120), "the line under the finger");
        eq("leider nicht.", chosen(p, 100, 192, 100, 192), "between two lines: the nearest one");
        eq("Der Zug nach Bonn faehrt heute/leider nicht.//Bitte nehmen Sie den Bus an", chosen(p, 500, 120, 500, 270),
                "straight down beside the short line: it is chosen too, the other column is not");
        eq("Der Zug nach Bonn faehrt heute/leider nicht.//Bitte nehmen Sie den Bus an", chosen(p, 500, 270, 480, 120), "from the bottom to the top");
        eq("Der Zug nach Bonn faehrt heute/leider nicht.//Rechts steht etwas anderes/in der zweiten Spalte.", chosen(p, 300, 120, 900, 160), "across both columns");
        eq(null, p.at(400, 900, 60), "far from every line");
        List<ScanPage.Line> one = p.chosen(p.at(100, 120, 60), 100, 120, 100, 120), more = p.change(one, 1);
        eq("Der Zug nach Bonn faehrt heute\nleider nicht.", ScanPage.text(more), "one line more");
        eq(ScanPage.text(one), ScanPage.text(p.change(more, -1)), "and one less");
        eq(1, p.change(one, -1).size(), "one line stays");
        eq(1, p.change(Arrays.asList(p.lines.get(5)), 1).size(), "nothing after the last line");
    }

    /** The upright box around a part of a page turned by {@code deg} degrees, as the recogniser gives it. */
    static int[] turned(double x1, double y1, double x2, double y2, double deg) {
        double l = 1e9, t = 1e9, r = -1e9, b = -1e9;
        for (double[] q : new double[][]{{x1, y1}, {x2, y1}, {x1, y2}, {x2, y2}}) {
            double[] p = turned(q[0], q[1], deg);
            l = Math.min(l, p[0]);
            t = Math.min(t, p[1]);
            r = Math.max(r, p[0]);
            b = Math.max(b, p[1]);
        }
        return new int[]{(int) l, (int) t, (int) r, (int) b};
    }

    static double[] turned(double x, double y, double deg) {
        double s = Math.sin(Math.toRadians(deg)), c = Math.cos(Math.toRadians(deg));
        return new double[]{x * c - y * s, x * s + y * c};
    }

    /** A page photographed a little askew: a finger chooses the lines it is on, not those whose boxes reach there. */
    static void askew() {
        Random rnd = new Random(3);
        String[] text = {"am", "Haltestelle", "wir", "Unterlagen", "zu", "bringen", "Montag", "die", "Frau", "Bescheinigung"};
        for (double deg : new double[]{-6, -3, -1, 0, 1, 2, 3, 5, 8, 90}) {
            ScanPage p = new ScanPage();
            List<ScanPage.Line> ls = new ArrayList<>();
            int high = 34, step = 52, n = 24;
            int[] ends = new int[n];
            for (int i = 0; i < n; i++) {
                int x = 100, y = 600 + i * step, end = i % 6 == 5 ? 420 : 1000;           // (every sixth line is short)
                List<ScanText.Item> words = new ArrayList<>();
                while (true) {
                    String w = text[rnd.nextInt(text.length)];
                    int to = x + w.length() * 17;
                    if (to > end) break;
                    int[] e = turned(x, y + rnd.nextInt(4), to, y + high - rnd.nextInt(4), deg);
                    words.add(new ScanText.Item(w, e[0], e[1], e[2], e[3]));
                    ends[i] = to;
                    x = to + 14;
                }
                int[] e = turned(100, y, ends[i], y + high, deg);
                ScanPage.Line l = new ScanPage.Line("line " + i, e[0], e[1], e[2], e[3], i / 6);
                l.words.addAll(words);
                ls.add(l);
            }
            p.add(ls, 0, 3000);
            int held = 0, along = 0, down = 0, all = 0;
            for (int round = 0; round < 400; round++) {
                int i = rnd.nextInt(n), j = Math.min(n - 1, i + 1 + rnd.nextInt(5));
                double x = 110 + rnd.nextInt(ends[i] - 120), x2 = 110 + rnd.nextInt(ends[i] - 120), y = 600 + i * step + high / 2.0;
                double[] a = turned(x, y, deg), b = turned(x2, y, deg), c = turned(x + rnd.nextInt(40) - 20, 600 + j * step + high / 2.0, deg);
                ScanPage.Line first = p.at((float) a[0], (float) a[1], 60);
                all++;
                if (ls.subList(i, i + 1).equals(p.chosen(first, (float) a[0], (float) a[1], (float) a[0], (float) a[1]))) held++;
                if (ls.subList(i, i + 1).equals(p.chosen(first, (float) a[0], (float) a[1], (float) b[0], (float) b[1]))) along++;
                if (ls.subList(i, j + 1).equals(p.chosen(first, (float) a[0], (float) a[1], (float) c[0], (float) c[1]))) down++;
            }
            if (deg == 90) {
                eq(all, held, "a picture on its side: the line under the finger");
                continue;
            }
            eq(all + " " + all + " " + all, held + " " + along + " " + down, deg + " degrees askew: held on a line, drawn along it, drawn down to another");
        }
    }

    /** How far the page moves in half a second (30 pictures) under a finger at {@code y} of the screen, held after it went {@code moved}. */
    static int moves(int y, int moved, int scrolled, int screen, int photo) {
        int at = scrolled;
        for (int i = 0; i < 30; i++) at += ScanPage.creep(at + y, moved, at, Math.min(photo, at + screen), photo, 147, 21, 26);
        return at - scrolled;
    }

    /** The page goes on under a finger that is drawn to its edge, not under one that is only held near it. */
    static void creep() {
        eq(0, moves(1450, 0, 500, 1500, 6000), "held still on a line near the lower edge");
        eq(0, moves(1450, 15, 500, 1500, 6000), "trembling");
        eq(0, moves(40, 0, 500, 1500, 6000), "held still near the upper edge");
        eq(0, moves(1380, 400, 0, 1440, 1440), "the photo is whole in view: there is nothing to move to");
        eq(0, moves(1450, -300, 500, 1500, 6000), "drawn up, but still near the lower edge");
        int slow = moves(1440, 50, 500, 1500, 6000), fast = moves(1490, 700, 500, 1500, 6000);
        ok(slow > 0 && slow < 250 && fast > 600, "drawn down over the edge: slowly at first (" + slow + "), then faster (" + fast + ")");
        ok(moves(20, -700, 2500, 1500, 6000) < -500, "and up");
        ok(moves(1490, 700, 4400, 1500, 6000) <= 100 + 26, "to the photo's end and no farther");
        // what is coloured
        ScanPage.Line flat = line("Der Zug nach Bonn", 20, 100, 40, 0), askew = new ScanPage.Line("Der Zug", 0, 0, 400, 60, 0);
        askew.words.add(new ScanText.Item("Der", 0, 0, 180, 42));
        askew.words.add(new ScanText.Item("Zug", 200, 18, 400, 60));
        eq(1, ScanPage.marks(flat).size(), "a line as a whole");
        eq("[0, 0, 200, 42][200, 18, 400, 60]", Arrays.toString(ScanPage.marks(askew).get(0)) + Arrays.toString(ScanPage.marks(askew).get(1)), "one that is askew word by word, without a gap");
    }

    static void halves() {
        ScanPage p = new ScanPage();
        p.add(Arrays.asList(line("Die weitere Bear-", 0, 0, 20, 0), line("beitung dauert. Der Ein-", 0, 30, 20, 0),
                line("und Ausgang, per E-Mail-", 0, 60, 20, 0), line("Adresse oder an-", 0, 90, 20, 0), line("rufen", 0, 200, 20, 1)), 0, 300);
        p.joinHalves(Lang.DE, null);
        List<String> w = new ArrayList<>();
        for (ScanText.Item i : p.words()) w.add(i.word());
        eq("[Die, weitere, Bearbeitung, Bearbeitung, dauert, Der, Ein, und, Ausgang, per, E-Mail-Adresse, E-Mail-Adresse, oder, an, rufen]", w.toString(),
                "either half of a divided word is the whole word");
        eq("Die weitere Bearbeitung dauert.", ScanSentence.sentence(p.texts(), p.blockNumbers(), 0, "Bear", 0, Lang.DE, "Bearbeitung", null),
                "and its sentence is kept");
        eq("Die weitere Bearbeitung dauert.", ScanSentence.sentence(p.texts(), p.blockNumbers(), 1, "beitung", 0, Lang.DE, "Bearbeitung", null),
                "from its second half too");
    }

    // ------------------------------------------------------------------ lines joined

    static final Set<String> ENGLISH = new HashSet<>(Arrays.asList("information", "well", "known", "self", "made"));

    static void joined(String want, String photo, Lang l) {
        eq(want.replace("|", "\n"), ScanFlow.flow(photo.replace("|", "\n"), l, l == Lang.EN ? ENGLISH::contains : null), photo);
    }

    static void flow() {
        // sentences broken anywhere are whole again
        joined("wir haben Ihren Antrag vom 3. Mai erhalten. Die Bearbeitung dauert noch.",
                "wir haben Ihren An-|trag vom 3. Mai er-|halten. Die Bear-|beitung dauert noch.", Lang.DE);
        joined("Ihr Termin ist am 3. Mai um 10 Uhr. Bitte bringen Sie Ihren Ausweis mit.",
                "Ihr Termin ist am|3. Mai um 10 Uhr. Bitte|bringen Sie Ihren|Ausweis mit.", Lang.DE);
        joined("Das gilt z. B. für Kinder in der 10. Klasse.", "Das gilt z. B.|für Kinder in der|10. Klasse.", Lang.DE);
        joined("Betreten der Baustelle verboten", "Betreten der Baustelle|verboten", Lang.DE);
        joined("Kein Zutritt für Unbefugte", "Kein|Zutritt für|Unbefugte", Lang.DE);
        joined("The well-known information is self-made.", "The well-|known infor-|mation is self-|made.", Lang.EN);
        joined("Der Ein- und Ausgang ist hier. Schreiben Sie an die E-Mail-Adresse.", "Der Ein-|und Ausgang ist hier. Schreiben Sie an die E-Mail-|Adresse.", Lang.DE);
        joined("BEARBEITUNG", "BEAR-|BEITUNG", Lang.DE);
        joined("Er lacht: „Kommt alle rein, das Essen ist fertig.“", "Er lacht:|„Kommt alle rein,|das Essen ist|fertig.“", Lang.DE);
        // paragraphs stay apart, also without a blank line (there was room for the next word)
        joined("Die Schule beginnt am Montag um acht Uhr morgens.|Bitte kommen Sie nicht zu spät, sonst ist die Tür zu.",
                "Die Schule beginnt am Montag um|acht Uhr morgens.|Bitte kommen Sie nicht zu spät,|sonst ist die Tür zu.", Lang.DE);
        joined("Wir haben geschlossen.||Bitte klingeln Sie nebenan.", "Wir haben|geschlossen.||Bitte klingeln|Sie nebenan.", Lang.DE);
        // a paragraph the recogniser cut in two goes on
        joined("wir haben über Ihren Antrag noch nicht entschieden.", "wir haben über Ihren Antrag noch||nicht entschieden.", Lang.DE);
        joined("Wir bitten um Ihre Antwort bis spätestens zum 15.03.2027.", "Wir bitten um Ihre Antwort bis spätestens zum||15.03.2027.", Lang.DE);
        // what stands on lines of its own stays there
        for (String s : new String[]{"Ausgang|Toiletten|Parkhaus", "Jobcenter Berlin Mitte|Seydelstraße 2-5|10117 Berlin", "der Tisch|der Kühlschrank|die Lampe|das Bett",
                "apple|banana|bread|cheese", "Schnitzel mit Pommes|Nudeln mit Tomatensoße|Suppe mit Brot|Tee oder Kaffee", "Montag 9-12 Uhr|Dienstag 9-12 Uhr|Mittwoch geschlossen",
                "- Milch kaufen|- Anna anrufen|- Rechnung bezahlen", "1. Wasser kochen|2. Nudeln hinein|3. Zehn Minuten warten", "Telefon: 030 1234|Fax: 030 1235|E-Mail: info@amt.de",
                "Sehr geehrte Frau Karimi,|wir danken für Ihren Brief.", "Erdgeschoss||Bitte leise sein", "Mit freundlichen Grüßen|Anna Schulz", "Exit||Ausgang", ""})
            joined(s, s, Lang.DE);
        // a list without signs after a line with a colon: each point stays on its line
        for (String s : new String[]{
                "Bitte reichen Sie folgende Unterlagen ein:|Kopie des Mietvertrags|Nachweis über die Miete|Kontoauszüge der letzten drei Monate|Lohnabrechnungen seit Januar|Kopie der Geburtsurkunde",
                "Im Preis sind enthalten:|Frühstück im Hotel|Fahrt mit dem Bus|Eintritt in das Museum|Führung durch die Altstadt",
                "Es sprechen:|Frau Dr. Berger vom Jugendamt|Herr Yilmaz vom Mieterverein|Frau Sommer von der Schule",
                "Folgende Unterlagen fehlen noch:|Kontoauszüge der letzten drei Monate|Nachweis über die Krankenversicherung|Kopie vom Mietvertrag|Vielen Dank.",
                "Bitte beachten:|Hände waschen|Abstand halten|Maske tragen", "Bitte bringen Sie mit:|Personalausweis|Mietvertrag|die letzten drei Lohnabrechnungen|Kontoauszüge",
                "Zutaten für vier Personen:|500 g Mehl|2 Eier|1 Liter Milch|etwas Salz"}) joined(s, s, Lang.DE);
        joined("You will need:|200 g of flour|A pinch of salt|Butter for the pan|Two eggs", "You will need:|200 g of flour|A pinch of salt|Butter for the pan|Two eggs", Lang.EN);
        joined("Folgende Nachweise fehlen:|Meldebescheinigung|Steuerbescheid des letzten Jahres|Bescheinigung der Krankenkasse über die Höhe der Beiträge|Mietvertrag",
                "Folgende Nachweise fehlen:|Meldebescheinigung|Steuerbescheid des letzten Jahres|Bescheinigung der Krankenkasse über die|Höhe der Beiträge|Mietvertrag", Lang.DE);
        // running text after a colon is no list, also when the photo ends before its last dot
        joined("Wir teilen Ihnen mit:|Ihr Antrag vom 3. Mai ist bei uns eingegangen und wird in den nächsten Wochen bearbeitet",
                "Wir teilen Ihnen mit:|Ihr Antrag vom 3. Mai ist bei uns|eingegangen und wird in den nächsten|Wochen bearbeitet", Lang.DE);
        joined("Unsere Bitte:|Stellen Sie Ihr Fahrrad nicht vor die Haustür, denn dort ist der Fluchtweg",
                "Unsere Bitte:|Stellen Sie Ihr Fahrrad nicht vor die|Haustür, denn dort ist der|Fluchtweg", Lang.DE);
        joined("Er kaufte alles ein:|Brot vom Bäcker, Käse, eine Flasche Wein, Äpfel und vieles mehr aus dem Laden an der Ecke",
                "Er kaufte alles ein:|Brot vom Bäcker, Käse, eine Flasche|Wein, Äpfel und vieles mehr aus dem|Laden an der Ecke", Lang.DE);
        joined("Hinweis:|Die Praxis bleibt vom 1. bis 14. August geschlossen. Die Vertretung übernimmt Dr. Klein.",
                "Hinweis:|Die Praxis bleibt vom 1. bis 14. August|geschlossen. Die Vertretung übernimmt|Dr. Klein.", Lang.DE);
        // a heading, or a name, before a line that begins anew
        joined("Wichtige Hinweise zum Antrag|Bitte füllen Sie alle Felder aus und schicken Sie das Formular zurück.",
                "Wichtige Hinweise zum Antrag|Bitte füllen Sie alle Felder aus und|schicken Sie das Formular zurück.", Lang.DE);
        joined("Frau|Maria von der Heide|Am alten Markt 3|50667 Köln", "Frau|Maria von der Heide|Am alten Markt 3|50667 Köln", Lang.DE);
        joined("Das 3-jährige Kind kommt von 8-12 Uhr.", "Das 3-|jährige Kind kommt von 8-|12 Uhr.", Lang.DE);
        joined("Kinder von 3- bis 6 Jahren", "Kinder von 3-|bis 6 Jahren", Lang.DE);
        // corrected by hand, with other line ends
        joined("Das ist gut.", "Das ist|\r\n|gut.".replace("|\r\n|", "\r\n"), Lang.DE);
    }

    /** The paragraphs of the app's own stories: "de" or "en". */
    static List<List<String>> stories(String file) throws IOException {
        List<List<String>> out = new ArrayList<>();
        List<String> page = new ArrayList<>();
        StringBuilder p = new StringBuilder();
        for (String l : Files.readAllLines(Paths.get("app/src/main/assets/" + file), StandardCharsets.UTF_8)) {
            boolean head = l.startsWith("#") || l.startsWith("==");
            if (l.startsWith("//") || l.startsWith("*") || l.startsWith("?") || l.startsWith("@")) continue;
            if (l.trim().isEmpty() || head) {
                if (p.length() > 0) page.add(p.toString());
                p.setLength(0);
                if (head && !page.isEmpty()) {
                    out.add(page);
                    page = new ArrayList<>();
                }
                continue;
            }
            p.append(p.length() > 0 ? " " : "").append(l.split("\t")[0].trim());
        }
        if (p.length() > 0) page.add(p.toString());
        out.add(page);
        return out;
    }

    /** How wide a letter is printed, about. */
    static double width(String s) {
        double w = 0;
        for (char c : s.toCharArray()) w += "iljIt.,;:'!|".indexOf(c) >= 0 ? .28 : "fr-() ".indexOf(c) >= 0 ? .35 : "mwMW".indexOf(c) >= 0 ? .85 : Character.isUpperCase(c) ? .68 : .55;
        return w;
    }

    /**
     * Running text after a line with a colon, printed in columns, its end cut off by the edge of the photo: hardly ever
     * taken for a list (whose lines would stay apart).
     */
    static void colon(Lang l, Words known) throws IOException {
        Random rnd = new Random(9);
        int breaks = 0, left = 0;
        for (double column : new double[]{18, 25, 35}) for (List<String> page : stories(l == Lang.DE ? "stories_de.txt" : "stories_en.txt"))
            for (String s : String.join(" ", page).split("(?<=[.!?]) ")) {
                String[] ls = printed(s.replaceAll("[.!?“”\"]+$", ""), column, rnd).split("\n");
                if (ls.length < 3) continue;
                breaks += ls.length - 1;
                left += Math.max(0, ScanFlow.flow("Das ist so:\n" + String.join("\n", ls), l, known::known).split("\n").length - 2);
            }
        ok(left <= breaks / 100, l + ": " + left + " of " + breaks + " breaks left in running text after a colon");
    }

    /** A paragraph printed in a column, some long words divided. */
    static String printed(String par, double column, Random rnd) {
        StringBuilder b = new StringBuilder(), line = new StringBuilder();
        for (String w : par.split(" ")) {
            if (line.length() > 0 && width(line + " " + w) > column) {
                if (w.matches("\\p{L}{9,}[.,]?") && rnd.nextInt(2) == 0) {
                    int k = 3 + rnd.nextInt(w.length() - 7);
                    if (width(line + " " + w.substring(0, k) + "-") <= column) {
                        line.append(' ').append(w, 0, k).append('-');
                        w = w.substring(k);
                    }
                }
                b.append(line).append('\n');
                line.setLength(0);
            }
            line.append(line.length() > 0 ? " " : "").append(w);
        }
        return b.append(line).toString();
    }

    /** The stories printed in columns of a book, a letter and a phone: read again, the paragraphs are what they were. */
    static void stories() throws IOException {
        Random rnd = new Random(7);
        Words de = Words.read(Lang.DE, new FileInputStream("app/src/main/assets/words_de.txt")), en = Words.read(Lang.EN, new FileInputStream("app/src/main/assets/words_en.txt"));
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) for (double column : new double[]{18, 25, 35, 50}) {
            int all = 0, whole = 0, breaks = 0, left = 0;
            Words known = l == Lang.DE ? de : en;
            if (column == 18) colon(l, known);
            for (List<String> page : stories(l == Lang.DE ? "stories_de.txt" : "stories_en.txt")) {
                StringBuilder photo = new StringBuilder();
                for (String p : page) photo.append(photo.length() > 0 ? "\n\n" : "").append(printed(p, column, rnd));
                Set<String> got = new HashSet<>(Arrays.asList(ScanFlow.flow(photo.toString(), l, known::known).split("\n+")));
                breaks += photo.toString().split("\n").length - 2 * page.size() + 1;
                all += page.size();
                for (String p : page) if (got.contains(p)) whole++;
                left += got.size() - page.size();
            }
            // (what is left are breaks after a colon, and some before a noun)
            ok(whole >= all * 97 / 100, l + " column " + column + ": " + whole + " of " + all + " paragraphs whole");
            ok(left <= breaks / 200, l + " column " + column + ": " + left + " of " + breaks + " breaks left inside paragraphs");
        }
    }

    // ------------------------------------------------------------------ parts for the services

    static void parts() throws IOException {
        for (List<String> page : stories("stories_de.txt")) {
            String text = String.join("\n\n", page);
            StringBuilder back = new StringBuilder();
            for (ScanFlow.Part p : ScanFlow.parts(text, Text.MAX_LEN, Lang.DE)) {
                back.append(p.glue).append(p.text);
                if (p.text.length() > Text.MAX_LEN) eq("at most " + Text.MAX_LEN, p.text.length(), p.text);
                if (".!?“:…".indexOf(p.text.charAt(p.text.length() - 1)) < 0) eq("a whole sentence", "", p.text);
            }
            if (!text.equals(back.toString())) eq(text, back.toString(), "nothing lost, paragraphs kept");
        }
        ok(true, "the stories in parts");
        StringBuilder one = new StringBuilder("Er kaufte");
        while (one.length() < 1000) one.append(" Brot, und danach ging er noch einmal nach Hause");
        List<ScanFlow.Part> cut = ScanFlow.parts(one + ".", 450, Lang.DE);
        for (ScanFlow.Part p : cut) ok(p.text.length() <= 450, "a sentence too long: " + p.text.length());
        ok(cut.get(0).text.endsWith("Brot,"), "cut after a comma: " + cut.get(0).text);
        eq(" ", cut.get(1).glue, "joined again with a space");
        for (String s : ScanFlow.sentences(one + ".", Lang.DE)) ok(s.length() <= 450, "read aloud in pieces too: " + s.length());
        eq(3, ScanFlow.parts(new String(new char[1000]).replace('\0', 'x'), 450, null).size(), "without any space");
        eq(0, ScanFlow.parts(" \n ", 450, null).size(), "no text");
        eq(1, ScanFlow.parts("Ausgang\nToiletten\n\nExit", 450, null).size(), "short lines go together");
        eq("[Ausgang., Am 3. Mai ist zu., Kommen Sie, morgen!]".replace("Sie, ", "Sie "), ScanFlow.sentences("Ausgang.\nAm 3. Mai ist zu. Kommen Sie morgen!", Lang.DE).toString(), "read aloud sentence by sentence");
    }

    /** The camera photo of a letter does not stay when the app was swiped away on the scan screen. */
    static void photo() {
        long now = 1_000_000_000L, min = 60_000L;
        ok(ScanText.photoLeft(now - 60 * min, now, false), "an hour old, no scan screen: it goes");
        ok(!ScanText.photoLeft(now - 60 * min, now, true), "Android opens the scan screen again: it reads it");
        ok(!ScanText.photoLeft(now - min, now, false), "just taken: its scan screen may be on its way back");
        ok(ScanText.photoLeft(now + 24 * 60 * min, now, false), "from tomorrow (the clock was changed): it goes");
        ok(ScanText.photoLeft(0, now, false), "one that could not be deleted before");
    }

    // ------------------------------------------------------------------ language

    static void language() throws IOException {
        Words en = Words.read(Lang.EN, new FileInputStream("app/src/main/assets/words_en.txt")), de = Words.read(Lang.DE, new FileInputStream("app/src/main/assets/words_de.txt"));
        Resolver r = new Resolver(en, de, Nouns.read(new FileInputStream("app/src/main/assets/de_nouns.txt")),
                Dict.read(Lang.EN, new FileInputStream("app/src/main/assets/dict_en.txt")), Dict.read(Lang.DE, new FileInputStream("app/src/main/assets/dict_de.txt")));
        for (Lang learning : new Lang[]{Lang.DE, Lang.EN}) {
            r.learning = learning;
            for (String w : "war was man fast die stark An tag bald Rock also links Teller bin arm gut so an mutter halt wand hat sage den Update".split(" "))
                eq(Lang.EN, ScanLang.word(w, "", Lang.EN, r), "learning " + learning + ", on an English page: " + w);
            for (String w : "Not Last Most Gift Rat war was die den hat also fast Update per Häusern gingen Mietvertragsbedingungen".split(" "))
                eq(Lang.DE, ScanLang.word(w, "", Lang.DE, r), "learning " + learning + ", on a German page: " + w);
            // the other language's own words
            eq(Lang.DE, ScanLang.word("Ausgang", "", Lang.EN, r), "Ausgang on an English page");
            eq(Lang.EN, ScanLang.word("the", "", Lang.DE, r), "the on a German page");
            eq(Lang.EN, ScanLang.word("on", "", Lang.DE, r), "on on a German page (films have it)");
            // a page in two languages: the block it stands in
            eq(Lang.DE, ScanLang.word("die", "Bitte halten Sie die Tür geschlossen", Lang.EN, r), "a German paragraph on an English page");
            eq(Lang.EN, ScanLang.word("die", "Please do not let the plants die here", Lang.DE, r), "an English paragraph on a German page");
            eq(Lang.DE, ScanLang.word("Last", "Last ab 3 t", Lang.DE, r), "too few words in the block: the page");
            eq(Lang.DE, ScanLang.word("Ausgang", "", null, r), "nothing known of the page: the word alone");
            eq(Lang.EN, ScanLang.word("Xqzv", "", null, r), "nor of the word");
        }
        eq(null, ScanLang.page("Sehr geehrte Damen", null, null), "the lists not loaded: not known (the screen waits for them)");
        eq(null, ScanLang.page("Jl qF 12", en, de), "nothing in it: not known");
        // a sign whose words both languages have was read well, though its language is not known
        eq(null, ScanLang.page("Hotel Museum", en, de), "in both languages");
        for (String s : new String[]{"Hotel", "Bus\nTaxi\nHotel\nMuseum", "Post", "Restaurant 12"}) ok(ScanLang.readable(s, en, de), "read well: " + s);
        for (String s : new String[]{"Jl qF 12", "", "12 34", "Lwl gjjb iol Jgj"}) ok(!ScanLang.readable(s, en, de), "hardly a word: " + s);
        // a page in two languages: each block is translated from its own, in the order of the page
        String two = "Bitte halten Sie die Tür geschlossen und melden Sie sich an der Rezeption.\n\nPlease keep the door closed and report to the reception desk.\n\nVielen Dank!";
        StringBuilder langs = new StringBuilder(), back = new StringBuilder();
        for (ScanFlow.Part q : ScanFlow.partsIn(two, Text.MAX_LEN, b -> ScanLang.block(b, Lang.DE, r))) {
            langs.append(q.lang).append(' ');
            back.append(q.glue).append(q.text);
        }
        eq("DE EN DE ", langs.toString(), "the language of each part");
        eq(two, back.toString(), "nothing lost between them");
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            int parts = 0, other = 0;
            for (List<String> page : stories(l == Lang.DE ? "stories_de.txt" : "stories_en.txt"))
                for (ScanFlow.Part q : ScanFlow.partsIn(String.join("\n\n", page), Text.MAX_LEN, b -> ScanLang.block(b, l, r))) {
                    parts++;
                    if (q.lang != l) other++;
                }
            eq(0, other, l + " stories: parts of " + parts + " taken for the other language");
        }
        // over the app's own stories: hardly a word of a page is taken for the other language's, and those are names
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            r.learning = Lang.DE;
            int n = 0, wrong = 0;
            for (List<String> page : stories(l == Lang.DE ? "stories_de.txt" : "stories_en.txt")) {
                String text = String.join("\n\n", page);
                Lang p = ScanLang.page(text, en, de);
                if (p != l) eq(l, p, "a story's language: " + text.substring(0, 40));
                Set<String> words = new HashSet<>();
                for (String b : page) for (String s : b.split("\\s+")) {
                    String w = ScanSentence.token(s);
                    if (w.isEmpty() || !words.add(w)) continue;
                    n++;
                    if (ScanLang.word(w, b, p, r) != l) wrong++;
                }
            }
            ok(wrong <= n / 500, l + " stories: " + wrong + " of " + n + " words in the other language");
        }
    }
}
