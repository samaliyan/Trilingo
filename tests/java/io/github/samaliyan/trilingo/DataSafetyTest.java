package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

/**
 * Data safety (1.75): the reader's data in the backup, the automatic backup's rules, and the notice of a data
 * file that was damaged. No network, no Android.
 */
public class DataSafetyTest {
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
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        readerRoundTrip();
        readerMerge();
        readerLimits();
        readerBadInput();
        backupReader();
        autoBackupDue();
        autoBackupNames();
        autoBackupHash();
        damagedNotice();
        saveFailing();
        tmpRecovered();
        damagedHeld();
        undoRemove();
        folderScope();
        mergeFolderCase();
        emptyWord();
        backupProblems();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static File temp(String name) throws IOException {
        return Files.createTempDirectory(name).toFile();
    }

    static final long T0 = 1_766_000_000_000L;

    static void readerRoundTrip() throws IOException {
        Library a = new Library(temp("lib-a"));
        a.setKnown(Lang.DE, "Haus", true);
        a.setKnown(Lang.DE, "gehen", true);
        a.setKnown(Lang.EN, "house", true);
        Library.Item one = a.add("Erster Text", "https://example.org/a", Lang.DE, "Das ist der erste Text. Er ist kurz.", T0);
        Library.Item two = a.add("Second", "", Lang.EN, "This is the second text.", T0 + 1000);
        a.update(one, 3, 7, 40, T0 + 2000);
        String json = a.toJson(300_000, 4_000_000);
        ok(Json.obj(Json.parse(json)) != null, "reader json parses");

        File bdir = temp("lib-b");
        Library b = new Library(bdir);
        int added = b.merge(json);
        eq(3, added, "known words added to an empty reader");
        ok(b.isKnown(Lang.DE, "Haus") && b.isKnown(Lang.DE, "gehen") && b.isKnown(Lang.EN, "house"), "known words back");
        ok(!b.isKnown(Lang.EN, "Haus"), "known words stay in their language");
        eq(2, b.items().size(), "both texts back");
        Library.Item bo = b.get(one.id);
        ok(bo != null, "first text by id");
        if (bo != null) {
            eq("Erster Text", bo.title, "title");
            eq("https://example.org/a", bo.source, "source");
            eq(Lang.DE, bo.lang, "language");
            eq(3, bo.page, "page");
            eq(7, bo.pages, "pages");
            eq(40, bo.percent, "percent");
            eq(T0 + 2000, bo.opened, "opened");
            eq("Das ist der erste Text. Er ist kurz.", b.text(bo), "body");
        }
        eq(one.id, b.items().get(0).id, "the last opened text first");
        ok(b.get(two.id) != null && "This is the second text.".equals(b.text(b.get(two.id))), "second body");

        // the same backup again: nothing twice
        eq(0, b.merge(json), "again: no new known words");
        eq(2, b.items().size(), "again: no text twice");

        // a new Library on the same folder (the app started again) sees what was merged
        Library b2 = new Library(bdir);
        eq(2, b2.items().size(), "merged texts saved");
        ok(b2.isKnown(Lang.EN, "house"), "merged known words saved");
    }

    static void readerMerge() throws IOException {
        Library a = new Library(temp("lib-m1"));
        Library.Item t = a.add("T", "", Lang.DE, "eins zwei drei", T0);
        a.update(t, 5, 9, 10, T0 + 5000);
        a.setKnown(Lang.DE, "eins", true);
        String json = a.toJson(300_000, 4_000_000);

        // the phone already has the text, read less far but opened later
        Library b = new Library(temp("lib-m2"));
        b.merge(json);
        Library.Item bt = b.get(t.id);
        b.update(bt, 2, 9, 30, T0 + 9000);
        b.setKnown(Lang.DE, "zwei", true);
        eq(0, b.merge(json), "union: eins already known");
        bt = b.get(t.id);
        eq(5, bt.page, "the page further on stays");
        eq(T0 + 9000, bt.opened, "the newer opened stays");
        ok(b.isKnown(Lang.DE, "eins") && b.isKnown(Lang.DE, "zwei"), "union of known words");

        // the page on the phone further on: kept
        b.update(bt, 8, 9, 30, T0 + 9500);
        b.merge(json);
        eq(8, b.get(t.id).page, "the phone's page further on stays");

        // another spelling of a known word is the same word (Reading.key)
        Library c = new Library(temp("lib-m3"));
        int n = c.merge("{\"known\":{\"de\":[\"Eins\",\"eins\",\"EINS\"]},\"texts\":[]}");
        eq(1, n, "spellings: one word");
        eq(1, c.knownCount(Lang.DE), "spellings: one known word");
        ok(c.isKnown(Lang.DE, "eins"), "spelling read as the key");
        eq(0, c.merge("{\"known\":{\"de\":[\"eins\"]}}"), "the same word again: none added");

        // a text without its body that is not on the phone is left out
        Library d = new Library(temp("lib-m4"));
        d.merge("{\"texts\":[{\"id\":\"abc123\",\"title\":\"x\",\"source\":\"\",\"lang\":\"de\",\"page\":1,\"pages\":2,\"percent\":5,\"opened\":7}]}");
        eq(0, d.items().size(), "no body, not on the phone: skipped");

        // more than MAX_TEXTS: the oldest go
        Library e = new Library(temp("lib-m5"));
        StringBuilder sb = new StringBuilder("{\"texts\":[");
        for (int i = 0; i < Library.MAX_TEXTS + 5; i++) {
            if (i > 0) sb.append(',');
            sb.append("{\"id\":\"t").append(i).append("\",\"title\":\"T").append(i)
                    .append("\",\"source\":\"\",\"lang\":\"en\",\"page\":1,\"pages\":3,\"percent\":0,\"opened\":")
                    .append(T0 + i).append(",\"body\":\"text ").append(i).append("\"}");
        }
        e.merge(sb.append("]}").toString());
        eq(Library.MAX_TEXTS, e.items().size(), "at most MAX_TEXTS texts");
        ok(e.get("t0") == null && e.get("t4") == null, "the oldest dropped");
        ok(e.get("t5") != null && e.get("t" + (Library.MAX_TEXTS + 4)) != null, "the newest kept");

        // a restore never pushes out a text on the phone (one being read, one shared but not yet opened)
        Library f = new Library(temp("lib-m6"));
        List<String> mine = new ArrayList<>();
        for (int i = 0; i < Library.MAX_TEXTS - 2; i++) mine.add(f.add("Mine " + i, "", Lang.DE, "mein Text " + i, T0 - 1000 + i).id);
        f.merge(sb.toString());
        eq(Library.MAX_TEXTS, f.items().size(), "full after the restore");
        boolean all = true;
        for (String id : mine) all &= f.get(id) != null;
        ok(all, "every text on the phone kept, unopened ones too");
        ok(f.get("t" + (Library.MAX_TEXTS + 4)) != null && f.get("t" + (Library.MAX_TEXTS + 3)) != null, "the backup's newest fill the room");

        // known words with spaces around them: the word itself
        Library g = new Library(temp("lib-m7"));
        g.merge("{\"known\":{\"de\":[\" Haus \"]}}");
        ok(g.isKnown(Lang.DE, "Haus"), "known word trimmed");
    }

    static void readerLimits() throws IOException {
        Library a = new Library(temp("lib-l"));
        StringBuilder big = new StringBuilder();
        while (big.length() < 2000) big.append("Ein langer Satz. ");
        Library.Item book = a.add("Book", "", Lang.DE, big.toString(), T0);
        Library.Item s1 = a.add("S1", "", Lang.DE, "kurz eins", T0 + 1);
        Library.Item s2 = a.add("S2", "", Lang.DE, "kurz zwei zwei", T0 + 2);
        Map<String, Object> m = Json.obj(Json.parse(a.toJson(1000, 4_000_000)));
        List<Object> texts = Json.arr(m, "texts");
        eq(3, texts.size(), "all texts listed");
        for (Object o : texts) {
            Map<String, Object> x = Json.obj(o);
            if (book.id.equals(Json.str(x, "id"))) ok(Json.str(x, "body") == null, "a text over the limit has no body");
            else ok(Json.str(x, "body") != null, "a short text has its body");
        }
        // the total: the newest first, the older ones without a body
        Map<String, Object> m2 = Json.obj(Json.parse(a.toJson(1000, 14)));
        for (Object o : Json.arr(m2, "texts")) {
            Map<String, Object> x = Json.obj(o);
            String id = Json.str(x, "id");
            if (id.equals(s2.id)) ok(Json.str(x, "body") != null, "total: newest kept");
            if (id.equals(s1.id)) ok(Json.str(x, "body") == null, "total: older without body");
        }
        // a text without body on a phone that has it: its progress still merges
        Library b = new Library(temp("lib-l2"));
        b.merge(a.toJson(300_000, 4_000_000));
        a.update(a.get(book.id), 4, 6, 12, T0 + 99);
        b.merge(a.toJson(1000, 4_000_000));
        eq(4, b.get(book.id).page, "progress of a text sent without body");
    }

    static void readerBadInput() throws IOException {
        Library a = new Library(temp("lib-bad"));
        for (String bad : new String[]{null, "", "not json", "[1,2]", "\"text\"", "{"}) {
            boolean threw = false;
            try {
                a.merge(bad);
            } catch (IllegalArgumentException e) {
                threw = true;
            }
            ok(threw, "bad input refused: " + bad);
        }
        // wrong kinds inside: skipped, nothing breaks
        eq(0, a.merge("{\"known\":[1,2],\"texts\":{\"a\":1}}"), "wrong kinds inside");
        eq(0, a.merge("{\"known\":{\"de\":\"Haus\",\"en\":[1,null,true]}}"), "wrong kinds of words");
        // dangerous ids: refused
        File dir = temp("lib-ids");
        Library d = new Library(dir);
        for (String id : new String[]{"../x", "a/b", "..", "", "ABC", "a.b", "x\\y", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}) {
            d.merge("{\"texts\":[{\"id\":" + Json.quote(id) + ",\"title\":\"t\",\"lang\":\"de\",\"opened\":1,\"body\":\"evil\"}]}");
        }
        eq(0, d.items().size(), "dangerous ids refused");
        String[] written = dir.list((x, n) -> n.startsWith("text-"));
        ok(written == null || written.length == 0, "no text file written for a refused id");
        // a missing or unknown language: skipped
        d.merge("{\"texts\":[{\"id\":\"ok1\",\"title\":\"t\",\"lang\":\"xx\",\"opened\":1,\"body\":\"b\"}]}");
        eq(0, d.items().size(), "unknown language skipped");
        d.merge("{\"texts\":[{\"id\":\"ok2\",\"title\":\"t\",\"lang\":\"de\",\"page\":-5,\"pages\":-1,\"percent\":900,\"opened\":1,\"body\":\"b\"}]}");
        Library.Item i = d.get("ok2");
        ok(i != null && i.page == 0 && i.pages == 0 && i.percent <= 100, "numbers out of range clamped");
        StringBuilder longTitle = new StringBuilder();
        while (longTitle.length() < 5000) longTitle.append("title ");
        d.merge("{\"texts\":[{\"id\":\"ok3\",\"title\":" + Json.quote(longTitle.toString())
                + ",\"lang\":\"en\",\"page\":1e300,\"pages\":4,\"opened\":1e300,\"body\":\"b\"}]}");
        Library.Item h = d.get("ok3");
        ok(h != null && h.page == 3, "a huge page is capped to the last page");
        ok(h != null && h.opened == 0, "a time far ahead is not taken");
        String future = "{\"texts\":[{\"id\":\"ok3\",\"lang\":\"en\",\"opened\":1e15,\"body\":\"b\"}]}";
        d.merge(future);
        eq(0L, d.get("ok3").opened, "a time far ahead does not move a text up either");
        ok(h != null && h.title.length() <= 300, "a long title is shortened");
    }

    static void backupReader() throws IOException {
        Library a = new Library(temp("lib-bk"));
        a.setKnown(Lang.DE, "Baum", true);
        a.add("T", "", Lang.DE, "Ein Baum.", T0);
        String reader = a.toJson(300_000, 4_000_000);
        String text = Backup.create(new TreeMap<>(), "{}", "[]", null, null, reader, T0, "1.75");
        Backup.Contents c = Backup.read(text);
        ok(c.readerJson != null, "backup with reader");
        Library b = new Library(temp("lib-bk2"));
        eq(1, b.merge(c.readerJson), "restored known words");
        eq(1, b.items().size(), "restored text");

        // an older backup (no reader) still reads
        Backup.Contents old = Backup.read(Backup.create(new TreeMap<>(), "{}", "[]", null, "{}", T0, "1.74"));
        eq(null, old.readerJson, "old backup: no reader");
        Backup.Contents older = Backup.read(Backup.create(new TreeMap<>(), "{}", "[]", T0, "1.60"));
        eq(null, older.readerJson, "older overload still reads");
        // reader of the wrong kind: left out, the rest reads
        String wrong = "{\"kind\":\"trilingo-backup\",\"format\":1,\"created\":1,\"settings\":{},\"notebook\":{},\"history\":[],\"reader\":[1,2]}";
        eq(null, Backup.read(wrong).readerJson, "reader as an array: ignored");
        eq(Backup.FORMAT, 1, "format stays 1");
    }

    static final long DAY = 86_400_000L;

    static void autoBackupDue() {
        long now = T0;
        ok(!AutoBackup.due(0, now, AutoBackup.OFF, null, "h"), "off: never");
        ok(AutoBackup.due(0, now, AutoBackup.WEEKLY, null, "h"), "never backed up: due");
        ok(!AutoBackup.due(now - DAY, now, AutoBackup.WEEKLY, "a", "b"), "weekly: one day not enough");
        ok(AutoBackup.due(now - 7 * DAY, now, AutoBackup.WEEKLY, "a", "b"), "weekly: seven days");
        ok(!AutoBackup.due(now - 7 * DAY, now, AutoBackup.WEEKLY, "a", "a"), "nothing changed: not due");
        ok(AutoBackup.due(now - DAY, now, AutoBackup.DAILY, "a", "b"), "daily: a day");
        ok(!AutoBackup.due(now - 60_000, now, AutoBackup.DAILY, "a", "b"), "daily: same day");
        ok(AutoBackup.due(now + 3 * DAY, now, AutoBackup.WEEKLY, "a", "b"), "clock set back: due");
        ok(!AutoBackup.due(now + 3 * DAY, now, AutoBackup.WEEKLY, "a", "a"), "clock set back, nothing changed: not due");
        ok(!AutoBackup.due(0, now, 7, null, "h"), "unknown mode: never");
        // the calendar day counts, not 24 hours: 23:00 → 08:00 the next day is a new day
        long eleven = Progress.dayStart(now) + 23 * 3_600_000L;
        ok(AutoBackup.due(eleven, eleven + 9 * 3_600_000L, AutoBackup.DAILY, "a", "b"), "daily: next calendar day");
    }

    static void autoBackupNames() {
        long t = Progress.dayStart(T0) + 10 * 3_600_000L;
        String n = AutoBackup.name(t);
        ok(n.matches("trilingo-auto-\\d{4}-\\d{2}-\\d{2}\\.json"), "name pattern " + n);
        eq(new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date(t)),
                n.substring("trilingo-auto-".length(), n.length() - 5), "name is the local date");
        // just after midnight in Berlin is still the day before in UTC: the phone's day counts
        long justAfter = Progress.dayStart(T0) + 60_000L;
        eq(new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date(justAfter)),
                AutoBackup.name(justAfter).substring(14, 24), "local day just after midnight");

        List<String> names = new ArrayList<>(Arrays.asList(
                "trilingo-auto-2026-12-01.json", "trilingo-auto-2026-12-08.json", "notes.txt",
                "trilingo-auto-2026-11-24.json", "trilingo-backup-2026-12-01.json", "trilingo-auto-2026-12-15.json",
                "trilingo-auto-2026-12-22.json", "trilingo-auto-2026-12-22 (1).json", "trilingo-auto-2026-1-1.json",
                "my-trilingo-auto-2026-01-01.json", "trilingo-auto-2026-12-01.json.bak", null));
        List<String> del = AutoBackup.toDelete(names, 4);
        eq(Arrays.asList("trilingo-auto-2026-11-24.json"), del, "only the oldest of the app's own");
        eq(new ArrayList<String>(), AutoBackup.toDelete(names, 10), "keep many: none");
        eq(Arrays.asList("trilingo-auto-2026-12-08.json", "trilingo-auto-2026-12-01.json", "trilingo-auto-2026-11-24.json"),
                AutoBackup.toDelete(names, 2), "keep two");
        eq(new ArrayList<String>(), AutoBackup.toDelete(new ArrayList<>(), 4), "empty folder");
        // the file just written (an older date: the clock was set back) is never the one deleted
        List<String> back = AutoBackup.toDelete(names, 4, "trilingo-auto-2026-11-01.json");
        ok(!back.contains("trilingo-auto-2026-11-01.json"), "the new file stays");
        eq(Arrays.asList("trilingo-auto-2026-12-01.json", "trilingo-auto-2026-11-24.json"),
                AutoBackup.toDelete(withNew(names, "trilingo-auto-2026-11-01.json"), 4, "trilingo-auto-2026-11-01.json"),
                "with the new file: it and the three newest stay");
        // the backups from before a damage stay, beside the newest four
        List<String> kept = AutoBackup.split(AutoBackup.keepAlso("", "trilingo-auto-2026-11-24.json"));
        eq(new ArrayList<String>(), AutoBackup.toDelete(names, 4, "trilingo-auto-2026-12-22.json", kept), "kept from before a damage");
        eq(Arrays.asList("trilingo-auto-2026-12-01.json"),
                AutoBackup.toDelete(names, 3, "trilingo-auto-2026-12-22.json", kept), "kept ones do not count among the newest");
        String k = "";
        for (String kn : new String[]{"trilingo-auto-2026-01-01.json", "trilingo-auto-2026-02-01.json", "trilingo-auto-2026-02-01.json",
                "trilingo-auto-2026-03-01.json", "trilingo-auto-2026-04-01.json"}) k = AutoBackup.keepAlso(k, kn);
        eq(Arrays.asList("trilingo-auto-2026-02-01.json", "trilingo-auto-2026-03-01.json", "trilingo-auto-2026-04-01.json"),
                AutoBackup.split(k), "at most three kept, the oldest go, none twice");
        eq(new ArrayList<String>(), AutoBackup.split("../evil,notes.txt,"), "only the app's own names kept");
    }

    static List<String> withNew(List<String> names, String n) {
        List<String> out = new ArrayList<>(names);
        out.add(n);
        return out;
    }

    static void autoBackupHash() {
        String a = Backup.create(new TreeMap<>(), "{\"cards\":[]}", "[]", T0, "1.75");
        String b = Backup.create(new TreeMap<>(), "{\"cards\":[]}", "[]", T0 + 99_999, "1.75");
        String c = Backup.create(new TreeMap<>(), "{\"cards\":[1]}", "[]", T0, "1.75");
        eq(AutoBackup.hash(a), AutoBackup.hash(b), "the time of the backup does not count");
        ok(!AutoBackup.hash(a).equals(AutoBackup.hash(c)), "a change counts");
        ok(AutoBackup.hash(a).length() >= 16, "hash long enough");
    }

    static void damagedNotice() throws IOException {
        File files = temp("files");
        File marks = new File(files, FileStore.DAMAGED_DIR);
        FileStore.noticeIn(marks);
        eq(new ArrayList<String>(), FileStore.takeDamaged(), "nothing damaged");
        File nb = new File(files, "notebook.json");
        Files.write(nb.toPath(), "{ broken".getBytes(StandardCharsets.UTF_8));
        new Notebook(nb);
        File reader = new File(files, "reader");
        reader.mkdirs();
        Files.write(new File(reader, "known.json").toPath(), "[[".getBytes(StandardCharsets.UTF_8));
        new Library(reader);
        // looked at but not yet answered: still there (a restart while the question is up asks again)
        ok(FileStore.peekDamaged().contains("notebook.json"), "peek sees it");
        ok(FileStore.peekDamaged().contains("notebook.json"), "peek leaves it");
        FileStore.forgetDamaged("reader/known.json");
        eq(Arrays.asList("notebook.json"), FileStore.peekDamaged(), "one answered, the other stays");
        new Library(reader);                            // the file is still broken: read again, told again
        List<String> got = FileStore.takeDamaged();
        ok(got.contains("notebook.json"), "damaged notebook noticed: " + got);
        ok(got.contains("reader/known.json"), "damaged reader file noticed: " + got);
        eq(new ArrayList<String>(), FileStore.takeDamaged(), "taken once");
        ok(FileStore.damagedCopy(nb) != null && FileStore.damagedCopy(nb).isFile(), "the damaged copy is there");
        // not taken: still there for the next start (the notice is a file, not memory)
        Files.write(nb.toPath(), "{ broken again".getBytes(StandardCharsets.UTF_8));
        new Notebook(nb);
        FileStore.noticeIn(marks);                  // the next start
        eq(Arrays.asList("notebook.json"), FileStore.takeDamaged(), "after a restart, until taken");
        eq(new ArrayList<String>(), FileStore.takeDamaged(), "then gone");
        FileStore.noticeIn(null);
    }

    static void saveFailing() throws IOException {
        File dir = temp("fail");
        File bad = new File(new File(dir, "missing-folder"), "x.json");
        FileStore.save(bad, "{}");
        ok(FileStore.saveFailing(), "a failed save is noticed");
        new File(dir, "missing-folder").mkdirs();
        FileStore.save(bad, "{}");
        ok(!FileStore.saveFailing(), "a good save clears it");
    }

    // ------------------------------------------------------------------ fixes of round 3

    static String text(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** The main file missing, the newest text only in .tmp: read takes it, the next write puts it in place first. */
    static void tmpRecovered() throws IOException {
        File dir = temp("tmp");
        File f = new File(dir, "notebook.json"), tmp = new File(dir, "notebook.json.tmp");
        Files.write(tmp.toPath(), "newest".getBytes(StandardCharsets.UTF_8));
        eq("newest", FileStore.read(f), "read takes the .tmp of an unfinished save");
        ok(FileStore.write(f, "next"), "the next write works");
        eq("next", text(f), "the main file has the next text");
        ok(!tmp.exists(), "no .tmp left");
        // a write that cannot put its file in place leaves the old file as it is (it was deleted before)
        File d = new File(dir, "busy.json");
        ok(d.mkdirs() && new File(d, "inside").createNewFile(), "a target that cannot be replaced");
        ok(!FileStore.write(d, "x"), "the write fails");
        ok(new File(d, "inside").isFile(), "the old one is untouched");
        String[] left = dir.list((x, n) -> n.startsWith("busy.json.tmp"));
        eq(0, left == null ? -1 : left.length, "no temporary file left behind");
        // a damaged .tmp (the only text) is kept aside too
        File g = new File(dir, "history.json");
        Files.write(new File(dir, "history.json.tmp").toPath(), "{ bad".getBytes(StandardCharsets.UTF_8));
        FileStore.keepDamaged(g, T0);
        ok(FileStore.damagedCopy(g) != null && "{ bad".equals(text(FileStore.damagedCopy(g))), "the damaged .tmp is kept");
    }

    /** A damaged file that cannot be kept aside is not overwritten by the next save until it can be. */
    static void damagedHeld() throws IOException {
        File dir = temp("held");
        File f = new File(dir, "notebook.json");
        Files.write(f.toPath(), "{ broken".getBytes(StandardCharsets.UTF_8));
        File block = new File(dir, FileStore.DAMAGED_DIR);
        ok(block.createNewFile(), "no room for the damaged folder (a file in its place)");
        Notebook nb = new Notebook(f);
        ok(FileStore.held(f), "kept from being overwritten");
        nb.save(Lang.DE, "Haus", "house", "", T0);
        eq("{ broken", text(f), "the save does not destroy the damaged file");
        ok(FileStore.saveFailing(), "the save is told as failed (the bar of the screens)");
        ok(block.delete(), "room again");
        nb.save(Lang.DE, "Tisch", "table", "", T0);
        ok(!FileStore.held(f), "kept aside now, no longer held");
        File copy = FileStore.damagedCopy(f);
        ok(copy != null && "{ broken".equals(text(copy)), "the damaged text is in the damaged folder");
        ok(new Notebook(f).isSaved(Lang.DE, "Haus") && new Notebook(f).isSaved(Lang.DE, "Tisch"), "then the words are saved");
        ok(!FileStore.saveFailing(), "saving works again");
    }


    /** Undo of Remove puts the word back without counting it as a new word again. */
    static void undoRemove() throws IOException {
        File f = new File(temp("undo"), "notebook.json");
        long now = System.currentTimeMillis(), old = now - 10 * DAY;
        long oldDay = Progress.day(old), today = Progress.day(now);
        Notebook a = new Notebook(f);
        a.save(Lang.DE, "Haus", "house", "Home", old);
        Notebook.Card c = a.get(Lang.DE, "Haus");
        c.reps = 3;
        c.stability = 12;
        a.save();
        Notebook nb = new Notebook(f);                      // a later run of the app
        eq(1, nb.progress.on(oldDay, Progress.SAVED), "counted on its day");
        Notebook.Removed r = nb.remove(Lang.DE, "Haus", now);
        ok(!nb.isSaved(Lang.DE, "Haus"), "removed");
        nb.undoRemove(r);
        ok(nb.isSaved(Lang.DE, "Haus"), "back");
        eq(1, nb.progress.on(oldDay, Progress.SAVED), "not counted again on its old day");
        eq(0, nb.progress.on(today, Progress.SAVED), "nor today");
        eq("Home", nb.get(Lang.DE, "Haus").folder, "its folder");
        eq(3, nb.get(Lang.DE, "Haus").reps, "its review progress");
        eq(old, nb.get(Lang.DE, "Haus").added, "its date");
        // a new word of today: removing takes it from today's count, Undo gives it back
        nb.save(Lang.DE, "Tisch", "table", "", now);
        eq(1, nb.progress.on(today, Progress.SAVED), "a new word today");
        Notebook.Removed r2 = nb.remove(Lang.DE, "Tisch", now);
        eq(0, nb.progress.on(today, Progress.SAVED), "taken back");
        ok(nb.get(Lang.DE, "Tisch") == null, "a new card without reviews goes");
        nb.undoRemove(r2);
        eq(1, nb.progress.on(today, Progress.SAVED), "counted once after Undo");
        ok(nb.isSaved(Lang.DE, "Tisch"), "back after Undo");
        eq(now, nb.get(Lang.DE, "Tisch").added, "with its date");
        ok(new Notebook(f).isSaved(Lang.DE, "Tisch"), "saved to the file");
    }

    static void folderScope() {
        eq("folder:Job", Notebook.scopeAfterRename("folder:Work", "Work", "Job"), "the chosen folder follows its name");
        eq("folder:Work", Notebook.scopeAfterRename("folder:work", "Home", "Work"), "merged into the folder of the scope");
        eq("folder:Other", Notebook.scopeAfterRename("folder:Other", "Work", "Job"), "another folder stays");
        eq("lang:de", Notebook.scopeAfterRename("lang:de", "Work", "Job"), "a language stays");
        eq("", Notebook.scopeAfterDelete("folder:Work", "Work"), "deleted: all words");
        eq("folder:Other", Notebook.scopeAfterDelete("folder:Other", "Work"), "another folder stays after a delete");
        Notebook nb = new Notebook(null);
        nb.addFolder("Work");
        eq("Job", nb.renameFolder("Work", "Job"), "the new name");
        eq(null, nb.renameFolder("Job", "Job"), "nothing changed");
    }

    /** A backup's "work" goes into the "Work" here, with its words. */
    static void mergeFolderCase() {
        Notebook from = new Notebook(null);
        from.save(Lang.DE, "Stift", "pen", "work", T0);
        from.save(Lang.DE, "Buch", "book", "School", T0);
        Notebook nb = new Notebook(null);
        nb.addFolder("Work");
        nb.save(Lang.DE, "Tisch", "table", "Work", T0);
        nb.merge(from.toJson());
        eq(Arrays.asList("Work", "School"), nb.folders(), "one folder of each name");
        eq("Work", nb.get(Lang.DE, "Stift").folder, "the backup's word in the folder here");
        eq(2, nb.count("Work"), "both words in it");
        eq(0, nb.count("work"), "none left under the other case");
    }

    static void emptyWord() {
        Notebook nb = new Notebook(null);
        nb.merge("{\"folders\":[],\"cards\":[{\"l\":\"de\",\"w\":\"\",\"s\":1},{\"l\":\"de\",\"w\":\"  \",\"s\":1},"
                + "{\"l\":\"de\",\"w\":\"Haus\",\"s\":1}]}");
        eq(1, nb.count(null), "a card without a word is not read");
    }

    static void backupProblems() {
        String newer = "{\"kind\":\"" + Backup.KIND + "\",\"format\":" + (Backup.FORMAT + 1) + "}";
        Throwable e = null;
        try {
            Backup.read(newer);
        } catch (RuntimeException x) {
            e = x;
        }
        eq(Backup.NEWER, Backup.problem(e), "a newer version's backup");
        e = null;
        try {
            Backup.read("hello");
        } catch (RuntimeException x) {
            e = x;
        }
        eq(Backup.NOT_BACKUP, Backup.problem(e), "not a backup");
        eq(Backup.TOO_BIG, Backup.problem(new Backup.TooBig(false)), "too big");
        eq(Backup.NO_MEMORY, Backup.problem(new Backup.TooBig(true)), "not in memory");
        eq(Backup.UNREADABLE, Backup.problem(new IOException("offline")), "could not be read");
    }
}
