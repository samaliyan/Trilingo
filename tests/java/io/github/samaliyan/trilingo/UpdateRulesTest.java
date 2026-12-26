package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** The self-update: which addresses, when it is offered, what it says of its changes, and a download that goes on. */
public final class UpdateRulesTest {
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
        hosts();
        offered();
        changes();
        parts();
        problem();
        wholeApk();
        file();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void hosts() {
        for (String h : new String[]{"github.com", "api.github.com", "GitHub.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"})
            ok(UpdateRules.hostOk(h), h);
        for (String h : new String[]{null, "", "githubusercontent.com", "evilgithub.com", "github.com.evil.org", "evilgithubusercontent.com", "github.io",
                "x.githubusercontent.com.evil.org"}) ok(!UpdateRules.hostOk(h), "not " + h);
    }

    static final long DAY = 86_400_000L;

    static void offered() {
        long now = 1_766_000_000_000L;
        ok(UpdateRules.offer(208, 0, 0, 0, now), "a new version");
        ok(!UpdateRules.offer(208, 208, 0, 0, now), "skipped");
        ok(!UpdateRules.offer(207, 208, 0, 0, now), "older than the skipped one");
        ok(UpdateRules.offer(209, 208, 0, 0, now), "the next one after a skipped one");
        ok(!UpdateRules.offer(208, 0, 208, now - DAY, now), "Later: not the next day");
        ok(UpdateRules.offer(208, 0, 208, now - 3 * DAY, now), "but after three days");
        ok(UpdateRules.offer(209, 0, 208, now - DAY, now), "a newer one than the one put off");
        ok(UpdateRules.offer(208, 0, 208, now + DAY, now), "the clock set back");
    }

    static void changes() throws Exception {
        eq("• Themes for A1\n• New lessons\n• The search is faster",
                UpdateRules.changes("- **Themes for A1**: \"Unit 4 · Family\". German begins with 58 units.\r\n\n* **New lessons.** Each with exercises.\n"
                        + "  - a detail\n- The `search` is faster. It also finds 2.08 now.\n\ncode=5"), "the beginnings only");
        eq("• Version 2.08 for z.B. all", UpdateRules.changes("- Version 2.08 for z.B. all"), "a dot in a number ends nothing");
        eq("", UpdateRules.changes("Fixes."), "no points");
        eq("", UpdateRules.changes(null), "no notes");
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 12; i++) many.append("- **Point ").append(i).append("**: x\n");
        String m = UpdateRules.changes(many.toString());
        ok(m.startsWith("• Point 0\n") && m.endsWith("• Point 7\n…"), "eight and a sign that there are more");
        // the app's own notes: each version gives whole lines, not one of five changes cut in a sentence
        String log = new String(Files.readAllBytes(Paths.get("CHANGELOG.md")), StandardCharsets.UTF_8);
        int versions = 0;
        for (String part : log.split("(?m)^## ")) {
            if (!part.matches("(?s)[2-9]\\.\\d.*")) continue;
            versions++;
            String c = UpdateRules.changes(part);
            ok(!c.isEmpty(), "changes of " + part.substring(0, 4));
            for (String line : c.split("\n")) {
                ok(line.equals("…") || line.startsWith("• ") && line.length() < 200, part.substring(0, 4) + ": " + line);
                ok(!line.contains("**") && !line.contains("`"), "plain text: " + line);
            }
        }
        ok(versions >= 8, "versions read: " + versions);
        String v = log.substring(log.indexOf("## 2.07"), log.indexOf("## 2.06"));
        eq(5, UpdateRules.changes(v).split("\n").length, "all five changes of 2.07");
        eq("24 MB", UpdateRules.megabytes(24L * 1024 * 1024 + 9), "size");
        eq("0.5 MB", UpdateRules.megabytes(512 * 1024), "a small one");
        eq("10 MB", UpdateRules.megabytes(10 * 1024 * 1024 - 5), "about ten");
    }

    static void parts() {
        String tag = "\"0x8DC\"";
        UpdateRules.Part p = new UpdateRules.Part(208, tag, 1000);
        UpdateRules.Part back = UpdateRules.Part.read(p.write());
        ok(back != null && back.code == 208 && back.size == 1000 && back.etag.equals(tag), "kept and read");
        for (String bad : new String[]{null, "", "x", "1\n2", "a\nb\nc", "1\n2\n3\n4"}) eq(null, UpdateRules.Part.read(bad), "not one: " + bad);
        eq("", new UpdateRules.Part(1, "a\nb", 1).etag, "a mark of two lines is none");

        eq(400L, UpdateRules.from(p, 208, 400), "goes on");
        eq(1000L, UpdateRules.from(p, 208, 1000), "all there");
        eq(0L, UpdateRules.from(p, 209, 400), "another build: anew");
        eq(0L, UpdateRules.from(p, 208, 1001), "more than the whole: anew");
        eq(0L, UpdateRules.from(p, 208, 0), "nothing there");
        eq(0L, UpdateRules.from(null, 208, 400), "nothing known of it");
        eq(0L, UpdateRules.from(new UpdateRules.Part(208, tag, -1), 208, 400), "its size not known");

        int append = UpdateRules.APPEND, whole = UpdateRules.WHOLE, again = UpdateRules.AGAIN;
        eq(append, UpdateRules.answer(206, "bytes 400-999/1000", tag, 400, p), "the rest of the same file");
        eq(again, UpdateRules.answer(206, "bytes 400-1999/2000", tag, 400, p), "another size: not joined");
        eq(again, UpdateRules.answer(206, "bytes 400-999/1000", "\"other\"", 400, p), "another file of the same size: not joined");
        eq(again, UpdateRules.answer(206, "bytes 400-999/1000", null, 400, p), "the mark is missing now: not joined");
        eq(again, UpdateRules.answer(206, "bytes 0-999/1000", tag, 400, p), "another place: not joined");
        eq(again, UpdateRules.answer(206, null, tag, 400, p), "not said which bytes");
        eq(whole, UpdateRules.answer(200, null, tag, 400, p), "from the start");
        eq(again, UpdateRules.answer(416, "bytes */1000", tag, 400, p), "no such bytes");
        // a weak mark, or none, does not say that the bytes are the same: two files would be mixed
        String weak = "W/\"0x8DC\"";
        eq(again, UpdateRules.answer(206, "bytes 400-999/1000", weak, 400, new UpdateRules.Part(208, weak, 1000)), "a weak mark: not joined");
        eq(again, UpdateRules.answer(206, "bytes 400-999/1000", null, 400, new UpdateRules.Part(208, "", 1000)), "no marks at all: not joined");
        eq(0L, UpdateRules.from(new UpdateRules.Part(208, weak, 1000), 208, 400), "a weak mark: anew");
        eq(0L, UpdateRules.from(new UpdateRules.Part(208, "", 1000), 208, 400), "no mark: anew");
        ok(UpdateRules.strong(tag) && !UpdateRules.strong("W/\"1\"") && !UpdateRules.strong(null) && !UpdateRules.strong("\"\""), "strong marks");
        eq("[0, 0, 5000]", Arrays.toString(UpdateRules.range("bytes 0-0/5000")), "the size from one byte");
        eq(null, UpdateRules.range("bytes 0-0/*"), "the size not said");

        long now = 1_766_000_000_000L;
        ok(UpdateRules.keepPart(208, now - DAY, 207, now), "a part of yesterday");
        ok(!UpdateRules.keepPart(208, now - 8 * DAY, 207, now), "an old one");
        ok(!UpdateRules.keepPart(208, now, 208, now), "installed meanwhile");
        eq("1000 2000 4000 8000 8000", UpdateRules.waitBefore(1) + " " + UpdateRules.waitBefore(2) + " " + UpdateRules.waitBefore(3) + " "
                + UpdateRules.waitBefore(4) + " " + UpdateRules.waitBefore(9), "the waits");
    }

    static void problem() throws Exception {
        String u = UpdateRules.problemUrl("https://github.com/x/y", "2.08", 321, "14", 34);
        ok(u.startsWith("https://github.com/x/y/issues/new?body="), "a new entry");
        ok(!u.contains(" ") && !u.contains("\n") && !u.contains("+"), "one address");
        String body = java.net.URLDecoder.decode(u.substring(u.indexOf('=') + 1), "UTF-8");
        ok(body.contains("Trilingo 2.08 (build 321), Android 14 (API 34)"), "the versions");
        ok(body.startsWith("What happened?"), "and what to write");
    }

    /** A file Android does not read: whole (for a newer Android) or damaged. */
    /** 2.18: the smaller file only for a phone that runs 64-bit code. */
    static void file() {
        ok(UpdateRules.file(new String[]{"arm64-v8a", "armeabi-v7a", "armeabi"}).equals("Trilingo-arm64.apk"), "a 64-bit phone");
        ok(UpdateRules.file(new String[]{"armeabi-v7a", "armeabi"}).equals("Trilingo.apk"), "a 32-bit phone");
        ok(UpdateRules.file(new String[]{"x86_64", "arm64-v8a"}).equals("Trilingo-arm64.apk"), "another one that runs it too");
        ok(UpdateRules.file(new String[0]).equals("Trilingo.apk") && UpdateRules.file(null).equals("Trilingo.apk"), "not known");
    }

    static void wholeApk() throws Exception {
        java.io.File f = java.io.File.createTempFile("app", ".apk"), g = java.io.File.createTempFile("app", ".apk");
        byte[] code = new byte[50_000];
        new java.util.Random(1).nextBytes(code);
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(f))) {
            z.putNextEntry(new java.util.zip.ZipEntry("AndroidManifest.xml"));
            z.write(new byte[]{3, 0, 8, 0});
            z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("classes.dex"));
            z.write(code);
            z.closeEntry();
        }
        ok(UpdateRules.wholeApk(f), "whole");
        byte[] all = java.nio.file.Files.readAllBytes(f.toPath());
        java.nio.file.Files.write(g.toPath(), Arrays.copyOf(all, all.length / 2));
        ok(!UpdateRules.wholeApk(g), "cut off");
        byte[] flipped = all.clone();
        flipped[all.length / 2] ^= 0x55;
        java.nio.file.Files.write(g.toPath(), flipped);
        ok(!UpdateRules.wholeApk(g), "a byte wrong in the middle");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(g))) {
            z.putNextEntry(new java.util.zip.ZipEntry("readme.txt"));
            z.closeEntry();
        }
        ok(!UpdateRules.wholeApk(g), "a zip that is no app");
        f.delete();
        g.delete();
    }
}
