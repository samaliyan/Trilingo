package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Speed with a big notebook: 5000 saved cards (German and English words from the level lists, 12 folders,
 * review state, some with examples) and the operations the screens run on it: loading and saving the file,
 * "is it saved?" for every row, the review lists, folders, search, sorting, the forecast, the Anki export and
 * import, the backup and its restore, the word of the day and the widget's card.
 *
 * Each operation runs a few times; the median is printed and must stay under a generous limit, so the suite
 * does not fail on a slow machine. A phone (ART) is slower than a desktop JVM, so the numbers here are the
 * floor, not what the phone shows: they are there to catch an O(n²) step, not to promise milliseconds.
 */
public final class PerfTest {
    static int checks, failures;
    static final int CARDS = 5000;
    /** Most any single operation may take here (median of its runs), in milliseconds. */
    static final long LIMIT_MS = 500;
    static final long T0 = 1_780_000_000_000L;      // a fixed "now" (2026), so the runs are the same each time
    static final String A = "app/src/main/assets/";
    static final Map<String, Double> TIMES = new TreeMap<>();
    static final List<String> ORDER = new ArrayList<>();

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

    /** Runs {@code op} {@code runs} times; records the median (ms) and checks it against {@link #LIMIT_MS}. */
    static <T> T time(String name, int runs, Supplier<T> op) {
        T last = null;
        double[] ms = new double[runs];
        for (int r = 0; r < runs; r++) {
            long t = System.nanoTime();
            last = op.get();
            ms[r] = (System.nanoTime() - t) / 1e6;
        }
        java.util.Arrays.sort(ms);
        double median = ms[runs / 2];
        TIMES.put(name, median);
        ORDER.add(name);
        checks++;
        if (median > LIMIT_MS) {
            failures++;
            System.out.println("FAIL " + name + ": " + String.format(Locale.ROOT, "%.1f", median) + " ms (limit " + LIMIT_MS + ")");
        }
        return last;
    }

    public static void main(String[] args) throws IOException {
        File dir = Files.createTempDirectory("trilingo-perf").toFile();
        File file = new File(dir, "notebook.json");
        Levels deLevels = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Levels enLevels = Levels.read(new FileInputStream(A + "levels_en.txt"));
        Dict deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));

        // ---------------------------------------------------------------- a notebook of 5000 cards
        Random rnd = new Random(42);
        List<String> de = words(A + "levels_de.txt", true), en = words(A + "levels_en.txt", false);
        Collections.shuffle(de, rnd);
        Collections.shuffle(en, rnd);
        List<String> folders = new ArrayList<>();
        for (String f : new String[]{"Arbeit", "Reisen", "Essen", "Familie", "Schule", "Gesundheit", "Work", "Travel",
                "Food", "Tech", "Mein Buch", "B2 Prüfung"}) folders.add(f);
        Notebook nb = new Notebook(file);
        for (String f : folders) nb.addFolder(f);
        for (int i = 0; i < CARDS; i++) {
            boolean german = i % 5 != 0 && i / 2 < de.size() || i / 2 >= en.size();      // about 4 German : 1 English
            Lang l = german ? Lang.DE : Lang.EN;
            String w = german ? de.get(i % de.size()) : en.get(i % en.size());
            if (nb.isSaved(l, w)) continue;
            long added = T0 - (long) (rnd.nextDouble() * 400 * Notebook.DAY);
            String folder = rnd.nextInt(4) == 0 ? "" : folders.get(rnd.nextInt(folders.size()));
            List<String> one = Collections.singletonList(w);
            nb.saveAll(l, one, x -> rnd.nextInt(20) == 0 ? "" : "تر " + x + ", " + x.toLowerCase(Locale.ROOT) + "-2", folder, added, false);
            Notebook.Card c = nb.get(l, w);
            // review state: a third new, the rest reviewed with FSRS (some due, some weeks ahead, some hard)
            int reviews = rnd.nextInt(3) == 0 ? 0 : 1 + rnd.nextInt(8);
            long t = added;
            for (int k = 0; k < reviews; k++) {
                t += (long) ((1 + rnd.nextInt(20)) * Notebook.DAY * 0.7);
                Notebook.grade(c, rnd.nextInt(6) == 0 ? Notebook.AGAIN : rnd.nextInt(5) == 0 ? Notebook.EASY : Notebook.GOOD, t);
            }
            if (rnd.nextInt(10) == 0) c.lapses = Notebook.HARD_LAPSES + rnd.nextInt(3);
            if (rnd.nextInt(4) == 0) {
                c.example = "Das ist ein Beispiel mit " + w + ", das man gut lesen kann.";
                c.exampleTr = "این یک مثال با " + w + " است.";
            }
        }
        while (nb.size() < CARDS) {                    // a few duplicates of the shuffled lists: fill up
            String w = "Wort" + nb.size();
            nb.saveAll(Lang.DE, Collections.singletonList(w), x -> "واژه", "", T0 - nb.size(), false);
        }
        eq(CARDS, nb.saved(null).size(), "5000 saved cards");
        ok(!nb.hardWords(null).isEmpty(), "some hard words");

        // recent lookups (the History holds at most 300)
        List<Lookup> recent = new ArrayList<>();
        for (int i = 0; i < History.MAX; i++) {
            String q = i % 2 == 0 ? de.get(de.size() - 1 - i) : en.get(en.size() - 1 - i);
            Lang l = i % 2 == 0 ? Lang.DE : Lang.EN;
            List<Lookup.Result> rs = new ArrayList<>();
            rs.add(new Lookup.Result(Lang.FA, "ترجمه " + i, Collections.singletonList(new Lookup.Sense("noun",
                    java.util.Arrays.asList("یک", "دو")))));
            recent.add(new Lookup(q, l, rs, "Google Translate", T0 - i * 60_000L));
        }

        // ---------------------------------------------------------------- the file
        String json = time("serialise (toJson)", 5, nb::toJson);
        System.out.println("notebook.json: " + json.length() / 1024 + " KB");
        time("save (toJson + write + fsync)", 5, () -> {
            nb.save();
            return null;
        });
        Notebook loaded = time("load (read + parse)", 5, () -> new Notebook(file));
        eq(CARDS, loaded.saved(null).size(), "all cards back after load");
        eq(json, loaded.toJson(), "the same file after load");

        // ---------------------------------------------------------------- lookups and lists
        List<Notebook.Card> all = nb.saved(null);
        Integer hits = time("isSaved x10000 (5000 hits, 5000 misses)", 5, () -> {
            int n = 0;
            for (Notebook.Card c : all) if (nb.isSaved(c.lang, c.word)) n++;
            for (int i = 0; i < CARDS; i++) if (nb.isSaved(Lang.DE, "nichtda" + i)) n++;
            return n;
        });
        eq(CARDS, hits, "isSaved finds every saved word");
        List<Notebook.Card> due = time("due today (all, no limit)", 5, () -> nb.due(null, null, T0, Integer.MAX_VALUE));
        ok(!due.isEmpty() && due.size() < CARDS, "some words due, not all: " + due.size());
        time("due with 300 recent lookups", 5, () -> nb.due(null, recent, T0, Integer.MAX_VALUE));
        time("review scopes (all, DE, EN, each folder)", 5, () -> {
            int n = nb.due(null, null, recent, T0, Integer.MAX_VALUE).size();
            for (Lang l : new Lang[]{Lang.DE, Lang.EN}) n += nb.due(null, l, recent, T0, Integer.MAX_VALUE).size();
            for (String f : nb.folders()) n += nb.due(f, null, null, T0, Integer.MAX_VALUE).size();
            return n;
        });
        time("saved(all), newest first", 5, () -> nb.saved(null));
        Integer chips = time("folder chips (count all, none, each folder, hard)", 5, () -> {
            int n = nb.count(null) + nb.count("") + nb.hardWords(null).size();
            for (String f : nb.folders()) n += nb.count(f);
            return n;
        });
        ok(chips > CARDS, "folder counts");
        int sum = nb.count("");
        for (String f : nb.folders()) sum += nb.count(f);
        eq(CARDS, sum, "each card in one folder (or none)");
        time("search \"ha\" (filter all)", 5, () -> Notebook.filter(all, "ha"));
        time("search as typed: h, ha, hau, haus", 5, () -> {
            int n = 0;
            for (String q : new String[]{"h", "ha", "hau", "haus"}) n += Notebook.filter(all, q).size();
            return n;
        });
        java.util.function.Function<Notebook.Card, String> level =
                c -> (c.lang == Lang.DE ? deLevels : enLevels).of(c.word, c.lang, null);
        String[] modes = {"newest", "oldest", "A-Z", "level", "hardest", "due"};
        for (int m = Notebook.SORT_NEWEST; m <= Notebook.SORT_DUE; m++) {
            final int mode = m;
            time("sort " + modes[m], 3, () -> {
                List<Notebook.Card> l = new ArrayList<>(all);
                Collections.shuffle(l, new Random(7));
                Notebook.sort(l, mode, level);
                return l;
            });
        }
        // the sort works each word's key out once: the same order as comparing the keys each time
        List<Notebook.Card> byLevel = new ArrayList<>(all), byAz = new ArrayList<>(all);
        Notebook.sort(byLevel, Notebook.SORT_LEVEL, level);
        Notebook.sort(byAz, Notebook.SORT_AZ, level);
        List<Notebook.Card> refAz = new ArrayList<>(all), refLevel = new ArrayList<>(all);
        java.util.Comparator<Notebook.Card> az = (a, b) -> {
            int c = foldRef(a.word).compareTo(foldRef(b.word));
            return c != 0 ? c : a.word.compareTo(b.word);
        };
        refAz.sort(az);
        refLevel.sort((a, b) -> {
            String la = level.apply(a), lb = level.apply(b);
            int c = (la == null ? "Z" : la).compareTo(lb == null ? "Z" : lb);
            return c != 0 ? c : az.compare(a, b);
        });
        ok(refAz.equals(byAz), "A-Z: the same order as before the keys were kept");
        ok(refLevel.equals(byLevel), "level: the same order as before the levels were kept");
        int counted = 0;
        for (String f : nb.folders()) {
            eq(nb.saved(f).size(), nb.count(f), "count = saved().size(): " + f);
            counted++;
        }
        eq(nb.saved(null).size(), nb.count(null), "count(null) = all saved");
        eq(nb.saved("").size(), nb.count(""), "count(\"\") = saved without a folder");
        ok(counted == folders.size(), "every folder counted");
        // the folder chips' counts in one pass: the same as count() of each
        Map<String, Integer> byFolder = time("folder counts in one pass (countsByFolder)", 5, nb::countsByFolder);
        int inAll = 0;
        for (int n : byFolder.values()) inAll += n;
        eq(nb.count(null), inAll, "countsByFolder: all");
        eq(nb.count(""), byFolder.getOrDefault("", 0), "countsByFolder: without a folder");
        for (String f : nb.folders()) eq(nb.count(f), byFolder.getOrDefault(f, 0), "countsByFolder: " + f);
        // the review's scope chips, counted from the "All" list (as ReviewActivity.scopeRow): one due() per chip
        for (List<Lookup> rec : java.util.Arrays.asList(null, recent)) {
            List<Notebook.Card> dueAll = nb.due(null, null, rec, T0, Integer.MAX_VALUE);
            Map<Lang, Integer> lc = new java.util.HashMap<>();
            Map<String, Integer> fc = new java.util.HashMap<>();
            for (Notebook.Card c : dueAll) {
                lc.merge(c.lang, 1, Integer::sum);
                if (c.saved) fc.merge(c.folder, 1, Integer::sum);
            }
            String with = rec == null ? " (no recent)" : " (with recent)";
            for (Lang l : new Lang[]{Lang.DE, Lang.EN})
                eq(nb.due(null, l, rec, T0, Integer.MAX_VALUE).size(), lc.getOrDefault(l, 0), "scope chip " + l + with);
            for (String f : nb.folders())
                eq(nb.due(f, null, null, T0, Integer.MAX_VALUE).size(), fc.getOrDefault(f, 0), "scope chip " + f + with);
        }
        // every change moves the counter the reader's saved words are kept by
        int ch = nb.changes;
        nb.setBack(all.get(0).lang, all.get(0).word, all.get(0).back);
        ok(nb.changes > ch, "a change moves Notebook.changes");
        ch = nb.changes;
        nb.saveAll(Lang.DE, Collections.singletonList("Perfzählwort"), x -> "x", "", T0, false);
        ok(nb.changes > ch, "a bulk save without writing moves Notebook.changes");
        nb.unsave(Lang.DE, "Perfzählwort");
        fixedSameAsFormat();
        time("hard words + hard review", 5, () -> nb.hardDue(null, T0, ReviewActivity_SESSION));
        time("Notebook page review button (due, first 20)", 5, () -> nb.due(null, null, Long.MAX_VALUE, ReviewActivity_SESSION));
        time("progress page (learned, forecast 7 days)", 5, () -> nb.learned() + Notebook.total(nb.forecast(T0, 7)));
        time("words without translation", 5, nb::withoutBack);
        time("reader: saved words by key", 5, () -> {
            Map<String, Double> m = new java.util.HashMap<>();
            for (Notebook.Card c : nb.saved(null)) if (c.lang == Lang.DE) m.put(Reading.key(c.word), c.interval);
            return m;
        });
        time("widget card (WordCards.pick)", 5, () -> WordCards.pick(nb, recent, T0, null, false));
        time("widget card queue (WordCards.queue)", 5, () -> WordCards.queue(nb, null, null, recent, T0));

        // ---------------------------------------------------------------- review answers
        Notebook.Card first = due.get(0);
        time("answer buttons preview", 5, () -> Notebook.preview(first, T0));
        time("one answer (grade + save the file)", 5, () -> {
            nb.answer(nb.due(null, null, T0, 1).get(0), Notebook.GOOD, T0);
            return null;
        });

        // ---------------------------------------------------------------- word of the day
        // the learner's level list with many of its words saved: the pick skips them one by one
        String lv = "B1";
        Lang dl = Lang.DE;
        String[] today = time("word of the day (B1, saved skipped)", 5, () -> {
            WordOfDay.words(deLevels, deDict, lv);           // the list is cached after the first time, as in the app
            return WordOfDay.forToday("", deLevels, deDict, dl, lv, T0, x -> nb.isSaved(dl, x) || nb.isSaved(dl, cap(x)));
        });
        ok(today != null && !nb.isSaved(dl, cap(today[0])), "the word of the day is not a saved word");
        Notebook everyB1 = new Notebook(null);
        List<String> b1 = WordOfDay.words(deLevels, deDict, lv);
        everyB1.saveAll(dl, b1, x -> "x", "", T0, false);
        time("word of the day, every B1 word saved", 5,
                () -> WordOfDay.forToday("", deLevels, deDict, dl, lv, T0, x -> everyB1.isSaved(dl, x)));
        System.out.println("B1 list for the word of the day: " + b1.size() + " words");

        // ---------------------------------------------------------------- export and import
        String anki = time("Anki export (all)", 5, () -> nb.ankiExport(null));
        time("print page (HTML, all)", 5, () -> nb.printHtml(null, "Trilingo"));
        WordImport.Result r = time("Anki import: parse 5000 rows", 3, () -> WordImport.parse(anki));
        ok(r.rows.size() >= CARDS - 300, "the export's rows read back: " + r.rows.size() + " (words without a translation are skipped)");
        time("Anki import: already saved count", 5, () -> WordImport.alreadySaved(r.rows, nb, Lang.DE));
        Integer imported = time("Anki import into an empty notebook", 3, () -> WordImport.importInto(new Notebook(null), r.rows, Lang.DE, "", T0));
        eq(r.rows.size(), imported, "every row imported");

        Map<String, String> settings = new TreeMap<>();
        settings.put("theme", "I:0");
        settings.put("learning", "S:de");
        StringBuilder hist = new StringBuilder("[");
        for (int i = 0; i < recent.size(); i++) hist.append(i > 0 ? "," : "").append(recent.get(i).toJson());
        String histJson = hist.append(']').toString();
        String backup = time("backup: create", 5, () -> Backup.create(settings, nb.toJson(), histJson, T0, "1.0"));
        System.out.println("backup file: " + backup.length() / 1024 + " KB");
        Backup.Contents bc = time("backup: read", 5, () -> Backup.read(backup));
        eq(CARDS, bc.savedWords, "the backup counts its saved words");
        Integer restored = time("restore into an empty notebook", 3, () -> new Notebook(null).merge(bc.notebookJson));
        eq(CARDS, restored, "every saved word restored");
        Notebook same = new Notebook(file);
        Integer again = time("restore into the same notebook (no new words)", 3, () -> same.merge(bc.notebookJson));
        eq(0, again, "no word twice");

        // ---------------------------------------------------------------- the table
        System.out.println();
        System.out.println(String.format(Locale.ROOT, "%-52s %10s", "operation (" + CARDS + " cards)", "median ms"));
        for (String name : ORDER) System.out.println(String.format(Locale.ROOT, "%-52s %10.2f", name, TIMES.get(name)));
        System.out.println();
        for (File f : dir.listFiles()) //noinspection ResultOfMethodCallIgnored
            f.delete();
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Notebook.fixed gives exactly what String.format gave (the file stays byte for byte the same). */
    static void fixedSameAsFormat() {
        List<Double> vs = new ArrayList<>(java.util.Arrays.asList(0.0, -0.0, 1.0, -1.0, 0.5, 0.0005, 0.00005, 0.0015,
                0.00015, 1.2345, 1.23445, 2.5e-4, 2.5e-5, 0.9995, 0.99995, 9.9995, 21.0, 36500.0, 1e-9, 1e-300,
                Double.MIN_VALUE, 123456.78905, 9_999_999.9999, 1e7, 1e7 + 0.5, 1e9, 1e15, 1e300, Double.MAX_VALUE,
                -0.0004, -2.5, -1e-9, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.1, 0.2, 0.3,
                1.0 / 3, 2.0 / 3, Math.PI, Math.E, 4.35, 2.675, 1.005, 1.0005, 0.125, 0.0625, 0.03125));
        Random r = new Random(9);
        for (int i = 0; i < 200_000; i++) {
            switch (i % 6) {
                case 0: vs.add(r.nextDouble() * 10); break;                          // difficulty
                case 1: vs.add(r.nextDouble() * 400); break;                         // stability, interval
                case 2: vs.add(Math.pow(10, r.nextDouble() * 20 - 10)); break;       // any size
                case 3: vs.add(r.nextInt(100_000) / 1000.0 + 0.0005); break;         // near ties
                case 4: vs.add(r.nextInt(100_000) / 10000.0 + 0.00005); break;
                default: vs.add((r.nextDouble() - 0.5) * 1e8); break;                // negatives too
            }
        }
        int bad = 0;
        for (double v : vs)
            for (int d = 3; d <= 4; d++) {
                String exp = String.format(Locale.ROOT, "%." + d + "f", v), got = Notebook.fixed(v, d);
                if (!exp.equals(got) && bad++ < 10) System.out.println("FAIL fixed(" + v + ", " + d + "): " + exp + " vs " + got);
            }
        eq(0, bad, "fixed() = String.format for " + vs.size() + " values");
    }

    /** As ReviewActivity.SESSION (an Android class, not compiled here). */
    static final int ReviewActivity_SESSION = 20;

    /** Notebook's private fold(), as it is: the reference the sort is compared with. */
    static String foldRef(String s) {
        String x = Text.unifyPersian(s == null ? "" : s).toLowerCase(Locale.ROOT).replace("\u200C", "");
        return x.replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss");
    }

    /** German nouns with a capital, as the dictionary page shows them (Tisch). */
    static String cap(String w) {
        return w.isEmpty() ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }

    /** The words of a level list (one word, letters only), German ones with a capital as nouns are saved. */
    static List<String> words(String path, boolean german) throws IOException {
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8)) {
            int t = line.indexOf('\t');
            if (t <= 1) continue;
            String w = line.substring(0, t);
            if (!w.matches("\\p{L}+")) continue;
            out.add(german && out.size() % 2 == 0 ? cap(w) : w);
        }
        return out;
    }
}
