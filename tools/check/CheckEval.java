package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Measures "Check a sentence" on a sentence set: LanguageTool alone (its answers kept by LtFetch), the app's own
 * rules alone, and both together, as the screen shows them. A mistake is "found" when something is marked, "fixed"
 * when taking the first suggestion of each mark gives the right sentence; a right sentence with a mark is a false
 * alarm. Offline: java CheckEval sentences.txt [lt.jsonl] [-v]
 */
public final class CheckEval {
    public static void main(String[] a) throws Exception {
        String assets = "app/src/main/assets/";
        Dict de = Dict.read(Lang.DE, new FileInputStream(assets + "dict_de.txt"));
        LearnerCheck.Words w = LearnerCheck.words(de, Nouns.read(new FileInputStream(assets + "de_nouns.txt")));
        Map<String, String> lt = new HashMap<>();
        boolean verbose = false;
        for (int i = 1; i < a.length; i++) {
            if (a[i].equals("-v")) verbose = true;
            else for (String line : read(a[i])) {
                Map<String, Object> m = Json.obj(Json.parse(line));
                Object ans = m.get("answer");
                lt.put(Json.str(m, "lang") + "\t" + Json.str(m, "sentence"), ans == null ? null : Json.write(ans));
            }
        }
        // [mode][lang]: found, fixed, wrong total, alarms, right total
        String[] modes = {"LanguageTool", "app rules", "both"};
        Map<String, int[][]> stats = new HashMap<>();
        Map<String, int[]> byKind = new HashMap<>();
        for (String line : read(a[0])) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\t", -1);
            Lang lang = Lang.of(f[0]);
            String s = f[1], right = f[2], kind = f.length > 3 ? f[3] : "";
            String body = lt.get(f[0] + "\t" + s);
            List<Exercises.Issue> ltIssues = body == null ? null : Exercises.parseCheck(body);
            List<Exercises.Issue> ours = LearnerCheck.check(s, lang, w);
            List<Exercises.Issue> both = LearnerCheck.merge(s, ltIssues == null ? new ArrayList<>() : ltIssues, ours, lang, w);
            List<List<Exercises.Issue>> per = new ArrayList<>();
            per.add(ltIssues);
            per.add(ours);
            per.add(ltIssues == null ? null : both);
            StringBuilder row = new StringBuilder();
            for (int m = 0; m < 3; m++) {
                List<Exercises.Issue> is = per.get(m);
                if (is == null) continue;
                int[][] st = stats.computeIfAbsent(modes[m], k -> new int[4][5]);
                int[] x = st[lang.ordinal()];
                String got = apply(s, is);
                if (right.isEmpty()) {
                    x[4]++;
                    if (!is.isEmpty()) x[3]++;
                    row.append(m == 0 ? "" : " | ").append(is.isEmpty() ? "ok" : "ALARM");
                } else {
                    x[2]++;
                    if (!is.isEmpty()) x[0]++;
                    boolean fixed = norm(got).equals(norm(right));
                    if (fixed) x[1]++;
                    row.append(m == 0 ? "" : " | ").append(fixed ? "fixed" : is.isEmpty() ? "missed" : "found");
                    if (m == 2) {
                        int[] k = byKind.computeIfAbsent(lang.code + " " + kind, z -> new int[3]);
                        k[2]++;
                        if (!is.isEmpty()) k[0]++;
                        if (fixed) k[1]++;
                    }
                }
            }
            System.out.println("[" + row + "] " + s);
            if (verbose) {
                for (int m = 0; m < 3; m++) {
                    List<Exercises.Issue> is = per.get(m);
                    if (is == null) continue;
                    for (Exercises.Issue i : is)
                        System.out.println("     " + modes[m] + ": " + i.rule + " '" + s.substring(Math.min(s.length(), i.offset),
                                Math.min(s.length(), i.offset + i.length)) + "' → " + i.replacements + "  " + i.message);
                }
                if (!right.isEmpty()) System.out.println("     want: " + right + "   got: " + apply(s, both));
            }
        }
        System.out.println();
        for (String m : modes) {
            int[][] st = stats.get(m);
            if (st == null) continue;
            for (Lang l : Lang.values()) {
                int[] x = st[l.ordinal()];
                if (x[2] + x[4] == 0) continue;
                System.out.printf("%-13s %s: mistakes found %d/%d, fixed %d/%d; false alarms %d/%d%n", m, l.code,
                        x[0], x[2], x[1], x[2], x[3], x[4]);
            }
        }
        if (!lt.isEmpty()) {
            System.out.println();
            for (Map.Entry<String, int[]> e : new java.util.TreeMap<>(byKind).entrySet())
                System.out.printf("  both, %-16s found %d/%d, fixed %d/%d%n", e.getKey(), e.getValue()[0], e.getValue()[2],
                        e.getValue()[1], e.getValue()[2]);
        }
    }

    /** The sentence with the first suggestion of each mark taken (marks that overlap an earlier one are skipped). */
    static String apply(String s, List<Exercises.Issue> is) {
        List<Exercises.Issue> sorted = new ArrayList<>(is);
        sorted.sort((x, y) -> Integer.compare(y.offset, x.offset));
        String out = s;
        int limit = Integer.MAX_VALUE;
        for (Exercises.Issue i : sorted) {
            if (i.replacements.isEmpty() || i.offset + i.length > limit) continue;
            int a = Math.max(0, Math.min(out.length(), i.offset)), e = Math.max(a, Math.min(out.length(), i.offset + i.length));
            out = out.substring(0, a) + i.replacements.get(0) + out.substring(e);
            limit = i.offset;
        }
        return out;
    }

    static String norm(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }

    static List<String> read(String path) throws Exception {
        List<String> out = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(path), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) out.add(line);
        }
        return out;
    }
}
