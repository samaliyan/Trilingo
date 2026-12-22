package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Pairs of words that differ in one sound a Persian speaker does not hear apart (Mutter / Mütter, ship / sheep),
 * in groups by sound; which word of a pair to ask next; and the score of each group. Pure Java.
 * <p>
 * Format of {@code sounds.txt}:
 * <pre>
 * ## lang | id | English name | Persian name | how the sounds are made, in Persian
 * word 1&lt;TAB&gt;word 2&lt;TAB&gt;Persian meaning 1&lt;TAB&gt;Persian meaning 2
 * </pre>
 * Lines starting with {@code //} are comments. A group with a bad line is left out (and reported).
 */
final class SoundPairs {
    /** Pairs a group has: enough to practise, few enough for one sitting. */
    static final int MIN_PAIRS = 10, MAX_PAIRS = 15;

    static final class Pair {
        final String a, b, faA, faB;

        Pair(String a, String b, String faA, String faB) {
            this.a = a;
            this.b = b;
            this.faA = faA;
            this.faB = faB;
        }

        String word(int which) {
            return which == 0 ? a : b;
        }

        String fa(int which) {
            return which == 0 ? faA : faB;
        }
    }

    /** One sound contrast in one language, with its pairs. */
    static final class Group {
        final Lang lang;
        final String id, name, nameFa, how;
        final List<Pair> pairs;

        Group(Lang lang, String id, String name, String nameFa, String how, List<Pair> pairs) {
            this.lang = lang;
            this.id = id;
            this.name = name;
            this.nameFa = nameFa;
            this.how = how;
            this.pairs = Collections.unmodifiableList(pairs);
        }
    }

    static final class Result {
        final List<Group> groups = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
    }

    private SoundPairs() {
    }

    static Result read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) lines.add(l);
        }
        return parse(lines);
    }

    static Result parse(List<String> lines) {
        Result r = new Result();
        String[] head = null;
        int headLine = 0;
        List<Pair> pairs = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        int line = 0;
        for (String raw : lines) {
            line++;
            String l = raw.replace("\uFEFF", "");
            if (l.endsWith("\r")) l = l.substring(0, l.length() - 1);
            if (l.trim().isEmpty() || l.trim().startsWith("//")) continue;
            if (l.startsWith("##")) {
                finish(r, head, headLine, pairs, bad);
                head = l.substring(2).split("\\|", -1);
                headLine = line;
                pairs = new ArrayList<>();
                bad = new ArrayList<>();
                continue;
            }
            if (head == null) {
                r.errors.add("line " + line + ": text before the first group");
                continue;
            }
            String[] c = l.split("\t", -1);
            if (c.length != 4 || c[0].trim().isEmpty() || c[1].trim().isEmpty() || c[2].trim().isEmpty() || c[3].trim().isEmpty()) {
                bad.add("line " + line + ": a pair is word, word, Persian, Persian, separated by tabs");
                continue;
            }
            String a = c[0].trim(), b = c[1].trim();
            if (a.equalsIgnoreCase(b)) {
                bad.add("line " + line + ": the two words are the same");
                continue;
            }
            pairs.add(new Pair(a, b, c[2].trim(), c[3].trim()));
        }
        finish(r, head, headLine, pairs, bad);
        return r;
    }

    private static void finish(Result r, String[] head, int line, List<Pair> pairs, List<String> bad) {
        if (head == null) return;
        List<String> errors = new ArrayList<>(bad);
        if (head.length != 5) {
            errors.add("line " + line + ": a group's first line is ## lang | id | name | Persian name | how");
            r.errors.addAll(errors);
            return;
        }
        Lang lang = Lang.of(head[0].trim());
        String id = head[1].trim(), name = head[2].trim(), nameFa = head[3].trim(), how = head[4].trim();
        if (lang != Lang.DE && lang != Lang.EN) errors.add("line " + line + ": the language is de or en");
        if (!id.matches("[a-z0-9_-]+")) errors.add("line " + line + ": the id is lower-case letters, digits, - and _");
        if (name.isEmpty() || nameFa.isEmpty() || how.isEmpty()) errors.add("line " + line + ": the names and the help are needed");
        if (pairs.size() < MIN_PAIRS || pairs.size() > MAX_PAIRS) {
            errors.add("line " + line + ": a group has " + MIN_PAIRS + " to " + MAX_PAIRS + " pairs, not " + pairs.size());
        }
        for (Group g : r.groups) if (g.lang == lang && g.id.equals(id)) errors.add("line " + line + ": the id " + id + " is used twice");
        if (!errors.isEmpty()) {
            r.errors.addAll(errors);
            return;
        }
        r.groups.add(new Group(lang, id, name, nameFa, how, pairs));
    }

    static List<Group> of(List<Group> all, Lang l) {
        List<Group> out = new ArrayList<>();
        for (Group g : all) if (g.lang == l) out.add(g);
        return out;
    }

    // ------------------------------------------------------------------ questions

    /**
     * The questions of one round: which pair, and which of its two words is said. A round is every pair once
     * (in a random order, each word as likely); then the pairs answered wrong once more, so a missed contrast
     * comes back before the round ends.
     */
    static final class Round {
        private final Group group;
        private final Random random;
        private final List<int[]> queue = new ArrayList<>();
        private int at;
        int right, asked;

        Round(Group group, Random random) {
            this.group = group;
            this.random = random;
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < group.pairs.size(); i++) order.add(i);
            Collections.shuffle(order, random);
            for (int i : order) queue.add(new int[]{i, random.nextInt(2)});
        }

        /** The question now ({pair, which word}), or null when the round is over. */
        int[] current() {
            return at < queue.size() ? queue.get(at) : null;
        }

        /** The learner chose word {@code chosen} of the pair; true when right. A wrong pair comes back later. */
        boolean answer(int chosen) {
            int[] q = current();
            if (q == null) return false;
            boolean ok = chosen == q[1];
            asked++;
            if (ok) {
                right++;
            } else if (countOf(q[0]) < 2) {
                // once more, a few questions later (not right away: the learner would hear the same word again),
                // or at the end when fewer are left (after the last question: next, there is nothing between)
                int put = Math.min(queue.size(), at + 3);
                queue.add(put, new int[]{q[0], random.nextInt(2)});
            }
            at++;
            return ok;
        }

        private int countOf(int pair) {
            int n = 0;
            for (int[] q : queue) if (q[0] == pair) n++;
            return n;
        }

        /** The question answered last ({pair, which}), or null before the first answer. */
        int[] previous() {
            return at > 0 ? queue.get(at - 1).clone() : null;
        }

        int left() {
            return queue.size() - at;
        }

        int total() {
            return queue.size();
        }

        Group group() {
            return group;
        }

        /** The round as text, to keep it across a rotation: {@code at right asked pair.which pair.which …}. */
        String save() {
            StringBuilder b = new StringBuilder().append(at).append(' ').append(right).append(' ').append(asked);
            for (int[] q : queue) b.append(' ').append(q[0]).append('.').append(q[1]);
            return b.toString();
        }

        /** A round saved by {@link #save()}, or null when the text does not fit the group (the file changed). */
        static Round restore(Group group, String saved, Random random) {
            if (saved == null) return null;
            String[] p = saved.trim().split(" ");
            // each pair is asked once, and a wrong one at most once more
            if (p.length < 4 || p.length - 3 > group.pairs.size() * 2) return null;
            try {
                Round r = new Round(group, random);
                r.queue.clear();
                for (int i = 3; i < p.length; i++) {
                    String[] q = p[i].split("\\.");
                    if (q.length != 2) return null;
                    int pair = Integer.parseInt(q[0]), which = Integer.parseInt(q[1]);
                    if (pair < 0 || pair >= group.pairs.size() || which < 0 || which > 1) return null;
                    r.queue.add(new int[]{pair, which});
                }
                r.at = Integer.parseInt(p[0]);
                r.right = Integer.parseInt(p[1]);
                r.asked = Integer.parseInt(p[2]);
                if (r.at < 0 || r.at > r.queue.size() || r.right < 0 || r.right > r.asked || r.asked != r.at) {
                    return null;
                }
                return r;
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    // ------------------------------------------------------------------ what the recogniser heard

    /**
     * How the recogniser's first guess compares with the word to say: 0 it is the word, 1 it is the other word of
     * the pair, 2 something else (or nothing). Only the first guess counts: it is what the phone understood. A
     * guess of a few words ("die Mütter") counts when one of its words is the word, and so does a word that sounds
     * the same (some for sum, seid for seit): the ear cannot tell which was said.
     */
    static int heardAs(List<String> guesses, String word, String other, Lang lang) {
        if (guesses == null || guesses.isEmpty() || guesses.get(0) == null) return 2;
        List<String> got = new ArrayList<>();
        for (String w : guesses.get(0).toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}']+")) {
            if (!w.isEmpty()) got.add(w);
        }
        if (says(got, word)) return 0;
        if (says(got, other)) return 1;
        for (String g : got) if (Shadowing.sameSound(word, g, lang)) return 0;
        for (String g : got) if (Shadowing.sameSound(other, g, lang)) return 1;
        return 2;
    }

    /** Numbers a recogniser writes as digits ("4" for vier or four); not 11: "elf" is also an English word. */
    private static final String[][] NUMBERS = {
            {"0", "null", "zero"}, {"1", "eins", "one"}, {"2", "zwei", "two"}, {"3", "drei", "three"},
            {"4", "vier", "four"}, {"5", "fünf", "five"}, {"6", "sechs", "six"}, {"7", "sieben", "seven"},
            {"8", "acht", "eight"}, {"9", "neun", "nine"}, {"10", "zehn", "ten"},
            {"12", "zwölf", "twelve"}, {"20", "zwanzig", "twenty"}, {"100", "hundert", "hundred"}};

    private static boolean says(List<String> got, String word) {
        String w = word.toLowerCase(java.util.Locale.ROOT);
        if (got.contains(w)) return true;
        for (String[] n : NUMBERS) if ((n[1].equals(w) || n[2].equals(w)) && got.contains(n[0])) return true;
        return false;
    }

    // ------------------------------------------------------------------ the score of each group

    /**
     * How each group went: answers right of answers given, over all rounds, kept as one text setting so that it
     * goes into the backup: {@code de/u-ue=12/15;en/th-s=3/10}. A restore keeps, for each group, the record with
     * more answers (two phones' records cannot be added up without counting a round twice).
     */
    static final class Stats {
        static final int MAX = 200;
        private final Map<String, int[]> map = new TreeMap<>();

        static Stats read(String text) {
            Stats s = new Stats();
            if (text == null) return s;
            for (String e : text.split(";")) {
                int eq = e.lastIndexOf('='), slash = e.lastIndexOf('/');
                if (eq <= 0 || slash < eq || s.map.size() >= MAX) continue;
                String k = e.substring(0, eq);
                if (!k.matches("[a-z]{2}/[a-z0-9_-]+")) continue;
                try {
                    int right = Integer.parseInt(e.substring(eq + 1, slash)), total = Integer.parseInt(e.substring(slash + 1));
                    if (right >= 0 && total >= right && total <= 1_000_000) s.map.put(k, new int[]{right, total});
                } catch (NumberFormatException ignored) {
                    // skipped
                }
            }
            return s;
        }

        String write() {
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, int[]> e : map.entrySet()) {
                if (b.length() > 0) b.append(';');
                b.append(e.getKey()).append('=').append(e.getValue()[0]).append('/').append(e.getValue()[1]);
            }
            return b.toString();
        }

        private static String key(Group g) {
            return g.lang.code + "/" + g.id;
        }

        /** {right, total} of a group ({0, 0} when never practised). */
        int[] of(Group g) {
            int[] v = map.get(key(g));
            return v == null ? new int[]{0, 0} : v.clone();
        }

        void add(Group g, int right, int total) {
            if (right < 0 || total < right) return;
            String k = key(g);
            int[] v = map.get(k);
            if (v == null && map.size() >= MAX) return;
            if (v == null) v = new int[2];
            map.put(k, new int[]{Math.min(1_000_000, v[0] + right), Math.min(1_000_000, v[1] + total)});
        }

        Stats merge(Stats other) {
            Stats s = new Stats();
            s.map.putAll(map);
            for (Map.Entry<String, int[]> e : other.map.entrySet()) {
                int[] mine = s.map.get(e.getKey());
                if (mine == null && s.map.size() >= MAX) continue;
                if (mine == null || e.getValue()[1] > mine[1]) s.map.put(e.getKey(), e.getValue().clone());
            }
            return s;
        }
    }
}
