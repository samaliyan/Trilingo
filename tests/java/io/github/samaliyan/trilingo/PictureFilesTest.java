package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The folder of kept word pictures ({@link PictureFiles}): a file name is the SHA-256 of the address (never the
 * address or the word), and a folder over its size loses its least recently used files down to the lower size.
 */
public final class PictureFilesTest {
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

    public static void main(String[] args) {
        names();
        trimming();
        fitting();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void names() {
        // the SHA-256 of "abc" is well known
        eq("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad.img", PictureFiles.name("abc"), "sha-256 of abc");
        String url = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Brötchen.jpg/400px-Brötchen.jpg";
        String n = PictureFiles.name(url);
        eq(64 + PictureFiles.END.length(), n.length(), "64 hex digits");
        ok(n.matches("[0-9a-f]{64}\\.img"), "only hex: " + n);
        ok(!n.contains("Br") && !n.contains("wiki"), "no part of the address");
        eq(n, PictureFiles.name(url), "always the same");
        ok(!n.equals(PictureFiles.name(url + "?x")), "another address, another name");
        ok(PictureFiles.name("https://x.org/کتاب.png").matches("[0-9a-f]{64}\\.img"), "persian address");
    }

    static PictureFiles.Info f(String name, long size, long used) {
        return new PictureFiles.Info(name, size, used);
    }

    static void trimming() {
        List<PictureFiles.Info> small = Arrays.asList(f("a", 10, 1), f("b", 10, 2));
        eq(Collections.emptyList(), PictureFiles.toDelete(small, 20, 10), "at the limit: none");
        eq(Collections.emptyList(), PictureFiles.toDelete(new ArrayList<>(), 20, 10), "empty folder");
        List<PictureFiles.Info> files = Arrays.asList(f("new", 10, 500), f("old", 10, 100), f("mid", 10, 300), f("older", 10, 50));
        // 40 > 35: down to 20, the two least recently used go
        eq(Arrays.asList("older", "old"), PictureFiles.toDelete(files, 35, 20), "least recently used first");
        eq(Arrays.asList("older", "old", "mid"), PictureFiles.toDelete(files, 35, 15), "down to the lower size");
        eq(Arrays.asList("older", "old", "mid", "new"), PictureFiles.toDelete(files, 35, 0), "all when needed");
        // the same time: by name, so always the same choice
        List<PictureFiles.Info> same = Arrays.asList(f("c", 10, 7), f("a", 10, 7), f("b", 10, 7));
        eq(Arrays.asList("a", "b"), PictureFiles.toDelete(same, 25, 10), "same time: by name");
        // one big file used long ago goes alone
        List<PictureFiles.Info> big = Arrays.asList(f("big", 100, 1), f("x", 5, 2), f("y", 5, 3));
        eq(Collections.singletonList("big"), PictureFiles.toDelete(big, 60, 50), "a big old one");
        // the real limits: 61 files of 1 MiB → down to 50 MiB
        List<PictureFiles.Info> real = new ArrayList<>();
        for (int i = 0; i < 61; i++) real.add(f("p" + i, 1024 * 1024, i));
        List<String> gone = PictureFiles.toDelete(real, PictureFiles.MAX_BYTES, PictureFiles.TRIM_TO);
        eq(11, gone.size(), "61 MiB down to 50 MiB");
        eq("p0", gone.get(0), "the oldest first");
        ok(PictureFiles.TRIM_TO < PictureFiles.MAX_BYTES, "trimmed below the limit");
    }

    /** A big picture is kept at about the size it is shown at, its shape kept. */
    static void fitting() {
        eq(null, PictureFiles.fit(700, 500, 700), "not bigger: as it is");
        eq(null, PictureFiles.fit(300, 200, 700), "small: as it is");
        eq("[700, 500]", Arrays.toString(PictureFiles.fit(1400, 1000, 700)), "wide: halved");
        eq("[525, 700]", Arrays.toString(PictureFiles.fit(1050, 1400, 700)), "tall: longer side 700");
        eq("[700, 1]", Arrays.toString(PictureFiles.fit(1399, 1, 700)), "a thin line keeps 1 pixel");
        eq(null, PictureFiles.fit(0, 900, 700), "no size: as it is");
        eq(null, PictureFiles.fit(900, 900, 0), "no target: as it is");
        // the worst PNG (4 bytes a pixel, not compressed) of the kept size is under the most a file may take
        int[] worst = PictureFiles.fit(1399, 1399, 700);
        ok((long) worst[0] * worst[1] * 4 < PictureFiles.MAX_FILE, "a kept PNG fits: " + Arrays.toString(worst));
    }
}
