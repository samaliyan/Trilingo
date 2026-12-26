package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;

/**
 * The word pictures kept between app runs ({@link PictureMemory}): written and read back the same (also German
 * and Persian words, tabs and line breaks in a field), the least recently used word goes first, "none" and found
 * pictures expire after their time, broken lines and a foreign file are left out, the text stays under its size.
 */
public final class PictureMemoryTest {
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

    static final long NOW = 1_800_000_000_000L;
    static final long DAY = PictureMemory.DAY;

    public static void main(String[] args) {
        roundTrip();
        limits();
        expiry();
        broken();
        merge();
        size();
        failedDownloads();
        meaningPage();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void roundTrip() {
        PictureMemory m = new PictureMemory();
        ok(m.put("de|Brötchen", "https://upload.wikimedia.org/a/Br%C3%B6tchen.jpg", "Wikimedia Commons", NOW - DAY), "put");
        ok(m.put("en|tree", "", "", NOW - 2 * DAY), "put none");
        ok(m.put("de|Straße", "https://x.org/s.jpg", "کتابخانهٔ آزاد\tبا تب", NOW), "put persian source");
        ok(m.put("de|weird\\key\nline", "https://x.org/\\t.png", "a\r\nb", NOW), "put escapes");
        String text = m.write(NOW);
        ok(text.startsWith(PictureMemory.HEADER + "\n"), "header first");
        eq(5, text.split("\n").length, "one line per word");
        PictureMemory back = PictureMemory.read(text, NOW);
        eq(4, back.size(), "all read back");
        PictureMemory.Entry b = back.get("de|Brötchen", NOW);
        eq("https://upload.wikimedia.org/a/Br%C3%B6tchen.jpg", b.address, "address");
        eq("Wikimedia Commons", b.source, "source");
        eq(NOW - DAY, b.savedAt, "time");
        ok(back.get("en|tree", NOW).none(), "none kept as none");
        eq("کتابخانهٔ آزاد\tبا تب", back.get("de|Straße", NOW).source, "persian with tab");
        PictureMemory.Entry w = back.get("de|weird\\key\nline", NOW);
        ok(w != null, "escaped key");
        eq("https://x.org/\\t.png", w == null ? null : w.address, "backslash t not a tab");
        eq("a\r\nb", w == null ? null : w.source, "line breaks");
        eq(text, PictureMemory.read(text, NOW).write(NOW), "same text again");
        // order kept: the least recently used still goes first after reading
        PictureMemory two = new PictureMemory(2);
        two.put("a", "", "", NOW);
        two.put("b", "", "", NOW);
        PictureMemory again = PictureMemory.read(two.write(NOW), NOW);
        PictureMemory small = new PictureMemory(2);
        small.addOlder(again);
        small.put("c", "", "", NOW);
        ok(small.get("a", NOW) == null && small.get("b", NOW) != null, "order survives the file");
        eq("x\\ty\\nz\\\\", PictureMemory.escape("x\ty\nz\\"), "escape");
        eq("x\ty\nz\\", PictureMemory.unescape("x\\ty\\nz\\\\"), "unescape");
    }

    static void limits() {
        PictureMemory m = new PictureMemory(3);
        m.put("a", "", "", NOW);
        m.put("b", "", "", NOW);
        m.put("c", "", "", NOW);
        ok(m.get("a", NOW) != null, "a used");              // a is now the most recently used
        m.put("d", "", "", NOW);
        eq(3, m.size(), "at most 3");
        ok(m.get("b", NOW) == null, "least recently used went");
        ok(m.get("a", NOW) != null && m.get("c", NOW) != null && m.get("d", NOW) != null, "others stay");
        PictureMemory big = new PictureMemory();
        for (int i = 0; i < PictureMemory.MAX + 50; i++) big.put("de|w" + i, "https://x.org/" + i, "s", NOW);
        eq(PictureMemory.MAX, big.size(), "default limit");
        ok(big.get("de|w0", NOW) == null && big.get("de|w" + (PictureMemory.MAX + 49), NOW) != null, "oldest went");
        PictureMemory read = PictureMemory.read(big.write(NOW), NOW);
        eq(PictureMemory.MAX, read.size(), "limit after reading");
        StringBuilder longKey = new StringBuilder();
        for (int i = 0; i <= PictureMemory.MAX_KEY; i++) longKey.append('k');
        ok(!m.put(longKey.toString(), "", "", NOW), "too long a key not kept");
        ok(!m.put("", "", "", NOW), "empty key not kept");
        ok(!m.put(null, "", "", NOW), "no key not kept");
        StringBuilder longUrl = new StringBuilder("https://x.org/");
        while (longUrl.length() <= PictureMemory.MAX_ADDRESS) longUrl.append('u');
        ok(!m.put("de|lang", longUrl.toString(), "", NOW), "too long an address not kept");
        ok(m.put("de|null", null, null, NOW) && m.get("de|null", NOW).none(), "null address: none");
    }

    static void expiry() {
        PictureMemory m = new PictureMemory();
        m.put("none-fresh", "", "", NOW - 29 * DAY);
        m.put("none-old", "", "", NOW - 31 * DAY);
        m.put("found-fresh", "https://x.org/1", "s", NOW - 179 * DAY);
        m.put("found-old", "https://x.org/2", "s", NOW - 181 * DAY);
        m.put("future", "https://x.org/3", "s", NOW + 3 * DAY);
        m.put("bit-ahead", "https://x.org/4", "s", NOW + 60_000);
        String text = m.write(NOW);
        ok(!text.contains("none-old") && !text.contains("found-old") && !text.contains("future"), "old ones not written");
        PictureMemory back = PictureMemory.read(text, NOW);
        eq(3, back.size(), "fresh ones read");
        ok(back.get("none-fresh", NOW) != null, "none for 29 days");
        ok(back.get("found-fresh", NOW) != null, "found for 179 days");
        ok(back.get("bit-ahead", NOW) != null, "a clock a little ahead is fine");
        ok(m.get("none-old", NOW) == null, "none after 30 days asked again");
        ok(m.get("found-old", NOW) == null, "found after 180 days asked again");
        ok(m.get("future", NOW) == null, "time far in the future: asked again");
        ok(m.get("none-fresh", NOW + 2 * DAY) == null, "expires as time goes on");
        // a file read later drops what expired since it was written
        eq(1, PictureMemory.read(back.write(NOW), NOW + 40 * DAY).size(), "read later");
    }

    static void broken() {
        String good = "de|Haus\thttps://x.org/h.jpg\tCommons\t" + NOW;
        String text = PictureMemory.HEADER + "\n"
                + good + "\n"
                + "only\ttwo\n"
                + "de|a\thttps://x.org\tsrc\tnot-a-number\n"
                + "de|b\thttps://x.org\tsrc\t" + NOW + "\textra\tmore\n"
                + "\thttps://x.org\tsrc\t" + NOW + "\n"
                + "de|c\\q\thttps://x.org\tsrc\t" + NOW + "\n"
                + "de|d\\\thttps://x.org\tsrc\t" + NOW + "\n"
                + "de|e\thttps://x.org\tsrc\t-5\n"
                + "\n"
                + "fa|کتاب\t\t\t" + NOW + "\r\n"
                + "de|cut\thttps://x.org/c";                  // a write cut short
        PictureMemory m = PictureMemory.read(text, NOW);
        eq(2, m.size(), "only good lines");
        ok(m.get("de|Haus", NOW) != null, "good line");
        ok(m.get("fa|کتاب", NOW) != null && m.get("fa|کتاب", NOW).none(), "persian key, CRLF");
        eq(0, PictureMemory.read(good + "\n", NOW).size(), "no header: nothing");
        eq(0, PictureMemory.read("trilingo-pictures\t2\n" + good + "\n", NOW).size(), "other format: nothing");
        eq(0, PictureMemory.read("", NOW).size(), "empty");
        eq(0, PictureMemory.read(null, NOW).size(), "null");
        byte[] junk = new byte[300];
        for (int i = 0; i < junk.length; i++) junk[i] = (byte) (i * 37);
        eq(0, PictureMemory.read(new String(junk, StandardCharsets.UTF_8), NOW).size(), "junk");
        eq(null, PictureMemory.unescape("a\\"), "lone backslash");
        eq(null, PictureMemory.unescape("a\\x"), "unknown escape");
    }

    static void merge() {
        PictureMemory file = new PictureMemory();
        file.put("de|Hund", "https://x.org/old.jpg", "old", NOW - 10 * DAY);
        file.put("de|Katze", "", "", NOW - 5 * DAY);
        PictureMemory run = new PictureMemory();
        run.put("de|Hund", "https://x.org/new.jpg", "new", NOW);
        run.addOlder(file);
        eq("https://x.org/new.jpg", run.get("de|Hund", NOW).address, "this run wins");
        ok(run.get("de|Katze", NOW).none(), "file's word added");
        PictureMemory small = new PictureMemory(2);
        small.put("mine", "", "", NOW);
        PictureMemory older = new PictureMemory();
        older.put("o1", "", "", NOW);
        older.put("o2", "", "", NOW);
        older.put("o3", "", "", NOW);
        small.addOlder(older);
        eq(2, small.size(), "limit when merging");
        ok(small.get("mine", NOW) != null && small.get("o3", NOW) != null, "newest kept");
        PictureMemory c = run.copy();
        run.clear();
        eq(0, run.size(), "cleared");
        eq(2, c.size(), "copy not cleared");
        // with "Save history" off only the pictures of saved words go into the file
        PictureMemory saved = c.copy(k -> k.equals("de|Hund"));
        eq(1, saved.size(), "only the words kept");
        ok(saved.get("de|Hund", NOW) != null, "the kept word");
        eq(2, c.size(), "the whole list stays as it is");
    }

    static void size() {
        PictureMemory m = new PictureMemory();
        StringBuilder url = new StringBuilder("https://x.org/");
        while (url.length() < PictureMemory.MAX_ADDRESS - 10) url.append('ü');
        for (int i = 0; i < PictureMemory.MAX; i++) m.put("de|w" + i, url.toString(), "source", NOW);
        String text = m.write(NOW);
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        ok(bytes <= PictureMemory.MAX_BYTES, "under the size: " + bytes);
        PictureMemory back = PictureMemory.read(text, NOW);
        ok(back.size() > 0 && back.size() < PictureMemory.MAX, "some left out");
        ok(back.get("de|w" + (PictureMemory.MAX - 1), NOW) != null, "the most recent stay");
        ok(back.get("de|w0", NOW) == null, "the least recent went");
        // a usual memory: Commons thumbnail addresses, all 2000 words fit
        PictureMemory usual = new PictureMemory();
        for (int i = 0; i < PictureMemory.MAX; i++)
            usual.put("de|Wort" + i, "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Picture_" + i + ".jpg/400px-Picture_" + i + ".jpg",
                    "Wikimedia Commons", NOW);
        String u = usual.write(NOW);
        eq(PictureMemory.MAX, PictureMemory.read(u, NOW).size(), "usual: all kept");
        ok(u.getBytes(StandardCharsets.UTF_8).length < 300 * 1024, "usual: small");
    }

    /** What the meaning page keeps: its keys, the caption, and a picture found while a source did not answer. */
    static void meaningPage() {
        String bank = PictureMemory.pageKey(Lang.DE, "bank", "", "bank"), bench = PictureMemory.pageKey(Lang.DE, "bank", "bench", "bench");
        ok(!bank.equals(bench) && !bank.equals(PictureMemory.pageKey(Lang.DE, "bank", "", "bench")), "a picture is of its meaning");
        eq("bank", PictureMemory.wordOf(bench), "the word of a page's key");
        eq("Haus", PictureMemory.wordOf("de|Haus"), "the word of a review card's key");
        eq("a b", PictureMemory.wordOf(PictureMemory.pageKey(Lang.EN, "a|b", "x|y", null)), "a bar in a field");
        PictureMemory m = new PictureMemory();
        ok(m.put(bank, "https://x.org/b.jpg", "Wikipedia", "Eine Bank\tin Köln", NOW), "put with a caption");
        ok(m.putPartial(bench, "https://x.org/s.jpg", "Pixabay", "", NOW), "put partial");
        PictureMemory back = PictureMemory.read(m.write(NOW), NOW);
        eq("Eine Bank\tin Köln", back.get(bank, NOW).caption, "caption read back");
        eq("", back.get(bench, NOW).caption, "no caption");
        ok(back.get(bench, NOW + PictureMemory.PARTIAL_AGE - DAY) != null, "partial: kept for a while");
        ok(back.get(bench, NOW + PictureMemory.PARTIAL_AGE + DAY) == null, "partial: then looked for again");
        ok(back.get(bank, NOW + 100 * DAY) != null, "complete: kept long");
        StringBuilder longer = new StringBuilder();
        while (longer.length() < 900) longer.append("Wort ");
        ok(m.put(bank, "https://x.org/b.jpg", "", longer.toString(), NOW), "a long caption");
        eq(PictureMemory.MAX_CAPTION, m.get(bank, NOW).caption.length(), "is cut");
    }

    /** Which failed downloads mean "no picture at that address" (believed for one app run only). */
    static void failedDownloads() {
        ok(PictureMemory.noPictureThere("HTTP 404"), "404: none there");
        ok(PictureMemory.noPictureThere("HTTP 403"), "403: none there");
        ok(PictureMemory.noPictureThere("not a picture"), "not a picture");
        ok(PictureMemory.noPictureThere("too big"), "too big");
        ok(!PictureMemory.noPictureThere("HTTP 429"), "429: busy, later");
        ok(!PictureMemory.noPictureThere("HTTP 500"), "500: later");
        ok(!PictureMemory.noPictureThere("HTTP 503"), "503: later");
        ok(!PictureMemory.noPictureThere("Unable to resolve host"), "no internet: later");
        ok(!PictureMemory.noPictureThere(null), "no message: later");
        ok(!PictureMemory.noPictureThere("timeout"), "timeout: later");
    }
}
