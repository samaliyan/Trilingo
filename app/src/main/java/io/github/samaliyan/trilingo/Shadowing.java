package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scores a sentence said aloud (shadowing): what the phone's speech recognition wrote, against the sentence,
 * word by word. The recogniser writes real words, so a word it got is a word that was understood; a word
 * written a sound or two differently ("Strasse" for "Straße", "then" for "than") is close; a word it did
 * not write was not understood. Of its guesses the one that fits best counts.
 *
 * <p>Some things are written one way and said another: "z. B." is said "zum Beispiel", "7:30 Uhr" "halb acht"
 * or "sieben Uhr dreißig", "3,50 €" "drei Euro fünfzig", "1999" "nineteen ninety-nine". So the sentence is
 * first cut into {@link Reading}s, each a word or a few words with every way they may be said; a recogniser
 * result that matches any of the ways counts as right. The recogniser does the same in reverse (it may write
 * "7:30" for "halb acht"), so what it wrote is read the same way. Where the app cannot be sure how something
 * is said ("B2", "3a", "2:1", a phone number) the words are left out of the score unless heard as written:
 * never counted wrong for a reading the app does not know. Pure Java.
 */
final class Shadowing {
    private Shadowing() {}

    /** How a written word was heard. SKIPPED: the app is not sure how it is said, so it is not scored. */
    static final int MISSED = 0, CLOSE = 1, RIGHT = 2, SKIPPED = -1;

    static final class Result {
        /** The words of the sentence as they stand ({@link Stories#words}), and how each was heard. */
        final List<String> words;
        final int[] marks;
        /** The recogniser's guess that fitted best. */
        final String heard;
        /**
         * 0 to 100: a right word counts whole, a close one half; a skipped word does not count at all. With no
         * word to count (all skipped), 100 when something was heard, 0 when nothing was.
         */
        final int percent;

        Result(List<String> words, int[] marks, String heard) {
            this.words = words;
            this.marks = marks;
            this.heard = heard;
            int points = 0, counted = 0;
            for (int m : marks)
                if (m != SKIPPED) {
                    points += m;
                    counted++;
                }
            // nothing the app can judge (only words it is not sure how to say): something heard is no failure
            this.percent = counted == 0 ? (heard.isEmpty() ? 0 : 100) : Math.round(points * 50f / counted);
        }

        int count(int mark) {
            int n = 0;
            for (int m : marks) if (m == mark) n++;
            return n;
        }
    }

    /** The best score of the guesses (nothing heard, 0 %, when there are none). */
    static Result score(String sentence, List<String> guesses, Lang lang) {
        List<String> words = Stories.words(sentence);
        List<Reading> want = readings(sentence, lang);
        Tokens ids = new Tokens();
        Lattice a = new Lattice(want, false, ids);
        // only the sentence's own tokens are ever compared with heard ones: they get the first ids
        int wantIds = ids.size();
        List<String> heard = new ArrayList<>();
        List<Lattice> rows = new ArrayList<>();
        if (guesses != null)
            for (String g : guesses) {
                if (g == null) continue;
                String h = g.trim();
                List<Reading> got = readings(h, lang);
                Lattice b = new Lattice(got, false, ids);
                // a long text full of numbers: each reading said its usual way only, to bound the work
                if ((long) a.nodes * b.nodes > MAX_CELLS) b = new Lattice(got, true, ids);
                heard.add(h);
                rows.add(b);
            }
        // scored against nothing, so that what cannot be read is still left out rather than missed
        if (heard.isEmpty()) {
            heard.add("");
            rows.add(new Lattice(new ArrayList<>(), false, ids));
        }
        a.pairs(ids, ids.size());
        Aligner al = new Aligner(a, want, words.size(), ids, wantIds, lang);
        Result best = null;
        for (int k = 0; k < rows.size(); k++) {
            Lattice b = rows.get(k);
            b.pairs(ids, wantIds);
            Result r = new Result(words, al.align(b), heard.get(k));
            if (best == null || r.percent > best.percent) best = r;
            if (best.percent == 100) break;      // none can do better
        }
        return best;
    }

    static Result scoreOne(String sentence, String heard, Lang lang) {
        return score(sentence, java.util.Collections.singletonList(heard == null ? "" : heard), lang);
    }

    /** Above this a sentence counts as said right (for the progress page and the round's summary). */
    static final int GOOD = 70;

    /** The verdict on a score: 3 excellent (90 and up), 2 good (70), 1 almost (40), 0 try again. */
    static int band(int percent) {
        return percent >= 90 ? 3 : percent >= GOOD ? 2 : percent >= 40 ? 1 : 0;
    }

    /**
     * Above this many cells (sentence nodes times heard nodes) a heard text is read its usual way only. A
     * sentence of twelve words with a date, a time and a sum has some 200 nodes; a heard text as long has as
     * many: 40 000. Only a heard text far longer than anything said in one breath comes near the limit.
     */
    private static final int MAX_CELLS = 400_000;

    /** Points of a right and of a close token; a written token not heard costs 1, so the shorter fitting way wins. */
    private static final int POINT = 1000;

    private static int value(int mark) {
        return mark * POINT;
    }

    /** Each different token as a number, so that comparing two is comparing numbers (and their likeness is looked up once). */
    private static final class Tokens {
        final java.util.Map<String, Integer> ids = new java.util.HashMap<>();
        final List<String> all = new ArrayList<>();

        int id(String t) {
            Integer i = ids.get(t);
            if (i == null) {
                ids.put(t, i = all.size());
                all.add(t);
            }
            return i;
        }

        int find(String t) {
            Integer i = ids.get(t);
            return i == null ? -1 : i;
        }

        int size() {
            return all.size();
        }
    }

    /**
     * The readings of a text as one graph: from a node a token leads to the next; each way of a reading is a
     * path from the node before it to the node after it (ways that start alike share their start). So every
     * choice of ways of all readings is a path, and no choice needs to be listed: 1 Brot, 1 Ei, 1 Apfel heard
     * (six ways each) is 18 paths side by side, not 216 texts. Nodes are numbered so that a token always leads
     * to a higher one; node 0 is the start, the last node the end.
     */
    private static final class Lattice {
        int nodes = 1, edges, start;
        int[] to = new int[16], tok = new int[16], owner = new int[16], reading = new int[16];
        int[][] out;
        /** For each node, the two tokens in a row whose joined form is a known token: that token, the end node, the two edges. */
        int[][] pairTok, pairEnd, pairFirst, pairSecond;

        Lattice(List<Reading> readings, boolean firstOnly, Tokens ids) {
            int[] from = new int[16];
            for (int u = 0; u < readings.size(); u++) {
                Reading r = readings.get(u);
                int s = nodes - 1, firstEdge = edges;
                java.util.Map<Long, Integer> next = new java.util.HashMap<>();
                Set<Long> last = new HashSet<>();
                for (int w = 0; w < (firstOnly ? 1 : r.ways.size()); w++) {
                    List<String> t = r.ways.get(w);
                    int[] o = r.owners.get(w);
                    int at = s;
                    for (int p = 0; p < t.size(); p++) {
                        int id = ids.id(t.get(p)), own = o == null ? -1 : o[p];
                        long key = ((long) at << 42) | ((long) id << 21) | (own + 1);
                        boolean end = p == t.size() - 1;
                        Integer n = end ? null : next.get(key);
                        if (end && !last.add(key)) break;                     // the same way twice
                        if (n == null) {
                            if (edges == to.length) {
                                int c = edges * 2;
                                from = Arrays.copyOf(from, c);
                                to = Arrays.copyOf(to, c);
                                tok = Arrays.copyOf(tok, c);
                                owner = Arrays.copyOf(owner, c);
                                reading = Arrays.copyOf(reading, c);
                            }
                            from[edges] = at;
                            to[edges] = end ? -1 : nodes;            // -1: the reading's end, numbered once all its ways are in
                            tok[edges] = id;
                            owner[edges] = own;
                            reading[edges] = u;
                            edges++;
                            if (!end) next.put(key, n = nodes++);
                        }
                        if (!end) at = n;
                    }
                }
                int e = nodes++;
                for (int d = firstEdge; d < edges; d++) if (to[d] == -1) to[d] = e;
            }
            outEdges(from);
            merge();
        }

        private void outEdges(int[] from) {
            int[] count = new int[nodes];
            for (int d = 0; d < edges; d++) count[from[d]]++;
            out = new int[nodes][];
            for (int x = 0; x < nodes; x++) out[x] = new int[count[x]];
            Arrays.fill(count, 0);
            for (int d = 0; d < edges; d++) out[from[d]][count[from[d]]++] = d;
        }

        /**
         * Nodes from which the same tokens lead on alike become one: a date's 5 ways of the day times 6 of the
         * month times 4 of the year are 15 tokens side by side, not 120 paths. Each node is merged into the
         * highest of its kind, so a token still leads to a higher node.
         */
        private void merge() {
            int[] same = new int[nodes];
            java.util.Map<String, Integer> kinds = new java.util.HashMap<>();
            StringBuilder b = new StringBuilder();
            for (int x = nodes - 1; x >= 0; x--) {
                long[] keys = new long[out[x].length];
                for (int q = 0; q < keys.length; q++) {
                    int d = out[x][q];
                    keys[q] = ((long) same[to[d]] << 42) | ((long) tok[d] << 21) | (owner[d] + 1);
                }
                Arrays.sort(keys);
                b.setLength(0);
                for (long k : keys) b.append(k).append(' ');
                // the reading too: its tokens' marks go to its words
                if (keys.length > 0) b.append('r').append(reading[out[x][0]]);
                Integer n = kinds.get(b.toString());
                if (n == null) kinds.put(b.toString(), n = x);
                same[x] = n;
            }
            int[] number = new int[nodes];
            int kept = 0;
            for (int x = 0; x < nodes; x++) if (same[x] == x) number[x] = kept++;
            int[] from = new int[edges], oldTo = to.clone(), oldTok = tok.clone(), oldOwner = owner.clone(), oldReading = reading.clone();
            int e = 0;
            for (int x = 0; x < nodes; x++) {
                if (same[x] != x) continue;
                // two tokens alike from here that now lead to the same node are one
                Set<Long> seen = new HashSet<>();
                for (int d : out[x]) {
                    if (!seen.add(((long) same[oldTo[d]] << 42) | ((long) oldTok[d] << 21) | (oldOwner[d] + 1))) continue;
                    from[e] = number[x];
                    to[e] = number[same[oldTo[d]]];
                    tok[e] = oldTok[d];
                    owner[e] = oldOwner[d];
                    reading[e] = oldReading[d];
                    e++;
                }
            }
            start = number[same[0]];
            nodes = kept;
            edges = e;
            outEdges(from);
        }

        /** Finds the pairs of tokens in a row whose joined form is a token with an id below {@code limit}. */
        void pairs(Tokens ids, int limit) {
            pairTok = new int[nodes][];
            pairEnd = new int[nodes][];
            pairFirst = new int[nodes][];
            pairSecond = new int[nodes][];
            int[] t = new int[8], e = new int[8], f = new int[8], g = new int[8];
            for (int x = 0; x < nodes; x++) {
                int n = 0;
                for (int d1 : out[x])
                    for (int d2 : out[to[d1]]) {
                        int id = ids.find(ids.all.get(tok[d1]) + ids.all.get(tok[d2]));
                        if (id < 0 || id >= limit) continue;
                        if (n == t.length) {
                            t = Arrays.copyOf(t, n * 2);
                            e = Arrays.copyOf(e, n * 2);
                            f = Arrays.copyOf(f, n * 2);
                            g = Arrays.copyOf(g, n * 2);
                        }
                        t[n] = id;
                        e[n] = to[d2];
                        f[n] = d1;
                        g[n] = d2;
                        n++;
                    }
                pairTok[x] = Arrays.copyOf(t, n);
                pairEnd[x] = Arrays.copyOf(e, n);
                pairFirst[x] = Arrays.copyOf(f, n);
                pairSecond[x] = Arrays.copyOf(g, n);
            }
        }
    }

    /**
     * The marks of the written words: the best path through the sentence's graph alongside a path through
     * what was heard. A token right gets 2, close 1, a written token not heard costs a little, a heard one not
     * written nothing; a compound may be heard as two words (Bahnhofstraße → Bahnhof Strasse) and two written
     * tokens as one (twenty five → twenty-five, z B → zB).
     */
    private static final class Aligner {
        final Lattice a;
        final List<Reading> want;
        final int wordCount, wantIds;
        final Tokens ids;
        final Lang lang;
        /** How alike a sentence token and a heard one are (MISSED, CLOSE, RIGHT), plus 1; 0 not yet known. */
        final byte[] alike;
        int[] f = new int[0];

        Aligner(Lattice a, List<Reading> want, int wordCount, Tokens ids, int wantIds, Lang lang) {
            this.a = a;
            this.want = want;
            this.wordCount = wordCount;
            this.ids = ids;
            this.wantIds = wantIds;
            this.lang = lang;
            alike = new byte[wantIds * ids.size()];
        }

        int same(int w, int g) {
            if (w == g) return RIGHT;
            int k = w * ids.size() + g;
            if (alike[k] == 0) alike[k] = (byte) (Shadowing.same(ids.all.get(w), ids.all.get(g), lang) + 1);
            return alike[k] - 1;
        }

        int[] align(Lattice b) {
            int na = a.nodes, nb = b.nodes;
            if (f.length < na * nb) f = new int[na * nb];
            int[] f = this.f;
            for (int x = na - 1; x >= 0; x--)
                for (int y = nb - 1; y >= 0; y--) {
                    int v = x == na - 1 && y == nb - 1 ? 0 : Integer.MIN_VALUE;
                    int[] bo = b.out[y];
                    for (int e : bo) v = Math.max(v, f[x * nb + b.to[e]]);
                    for (int d : a.out[x]) {
                        int xd = a.to[d] * nb, ta = a.tok[d];
                        v = Math.max(v, f[xd + y] - 1);
                        for (int e : bo) {
                            int s = same(ta, b.tok[e]);
                            if (s > 0) v = Math.max(v, value(s) + f[xd + b.to[e]]);
                        }
                        int[] pt = b.pairTok[y];
                        for (int q = 0; q < pt.length; q++) if (pt[q] == ta) v = Math.max(v, value(RIGHT) + f[xd + b.pairEnd[y][q]]);
                    }
                    int[] pt = a.pairTok[x];
                    for (int q = 0; q < pt.length; q++)
                        for (int e : bo) if (b.tok[e] == pt[q]) v = Math.max(v, 2 * value(RIGHT) + f[a.pairEnd[x][q] * nb + b.to[e]]);
                    f[x * nb + y] = v;
                }
            // follow the best path, noting how each sentence token on it was heard
            int[] ownMin = new int[wordCount], sharedMin = new int[want.size()], allMin = new int[want.size()];
            Arrays.fill(ownMin, NONE);
            Arrays.fill(sharedMin, NONE);
            Arrays.fill(allMin, NONE);
            int x = a.start, y = b.start;
            while (x != na - 1 || y != nb - 1) {
                int v = f[x * nb + y];
                int[] bo = b.out[y];
                step:
                {
                    int[] pt = a.pairTok[x];
                    for (int q = 0; q < pt.length; q++)
                        for (int e : bo)
                            if (b.tok[e] == pt[q] && v == 2 * value(RIGHT) + f[a.pairEnd[x][q] * nb + b.to[e]]) {
                                note(a.pairFirst[x][q], RIGHT, ownMin, sharedMin, allMin);
                                note(a.pairSecond[x][q], RIGHT, ownMin, sharedMin, allMin);
                                x = a.pairEnd[x][q];
                                y = b.to[e];
                                break step;
                            }
                    for (int d : a.out[x]) {
                        int xd = a.to[d] * nb, ta = a.tok[d];
                        int[] bp = b.pairTok[y];
                        for (int q = 0; q < bp.length; q++)
                            if (bp[q] == ta && v == value(RIGHT) + f[xd + b.pairEnd[y][q]]) {
                                note(d, RIGHT, ownMin, sharedMin, allMin);
                                x = a.to[d];
                                y = b.pairEnd[y][q];
                                break step;
                            }
                        for (int e : bo) {
                            int s = same(ta, b.tok[e]);
                            if (s > 0 && v == value(s) + f[xd + b.to[e]]) {
                                note(d, s, ownMin, sharedMin, allMin);
                                x = a.to[d];
                                y = b.to[e];
                                break step;
                            }
                        }
                    }
                    for (int d : a.out[x])
                        if (v == f[a.to[d] * nb + y] - 1) {
                            note(d, MISSED, ownMin, sharedMin, allMin);
                            x = a.to[d];
                            break step;
                        }
                    for (int e : bo)
                        if (v == f[x * nb + b.to[e]]) {
                            y = b.to[e];
                            break step;
                        }
                    throw new IllegalStateException("no step");
                }
            }
            // a word is as good as the worst token said for it (its own, or the reading's as a whole)
            int[] marks = new int[wordCount];
            for (int u = 0; u < want.size(); u++) {
                Reading r = want.get(u);
                for (int w = r.from; w < r.to && w < wordCount; w++) {
                    int m = Math.min(ownMin[w], sharedMin[u]);
                    if (m == NONE) m = allMin[u] == NONE ? MISSED : allMin[u];
                    // the app is not sure how it is said: right if heard as written, else left out
                    if (r.unsure && m != RIGHT) m = SKIPPED;
                    marks[w] = m;
                }
            }
            return marks;
        }

        private void note(int d, int mark, int[] ownMin, int[] sharedMin, int[] allMin) {
            int u = a.reading[d], o = a.owner[d];
            allMin[u] = Math.min(allMin[u], mark);
            if (o < 0) sharedMin[u] = Math.min(sharedMin[u], mark);
            else if (o < ownMin.length) ownMin[o] = Math.min(ownMin[o], mark);
        }
    }

    /** No token said for a word yet (above every mark). */
    private static final int NONE = 9;

    /** RIGHT, CLOSE or MISSED for two tokens. */
    private static int same(String want, String got, Lang lang) {
        if (want.equals(got)) return RIGHT;
        // only a longer word may be heard a sound off: short ones differ by a sound from other words (Haus, Hans)
        if (want.length() < 5 || got.length() < 4) return MISSED;
        // a number (or a code like XR250) a digit off is another number, not nearly the same
        if (hasDigit(want) || hasDigit(got)) return MISSED;
        double limit = want.length() <= 6 ? 1.0 : 1.6;
        if (!nearEnough(want, got, limit)) return MISSED;
        return Spelling.distance(lang, got, want, limit) <= limit ? CLOSE : MISSED;
    }

    /**
     * A quick test that rules out most pairs before the spelling distance (the slow part of scoring): in
     * {@link Spelling#distance} a letter left out or added costs at least 0.4 and a letter changed at least
     * 0.3; a change settles one letter that one word has more of than the other on each side, a letter left
     * out or added one on one side, a swap none. So those counts give a cost the distance cannot be below.
     */
    private static boolean nearEnough(String a, String b, double limit) {
        if (Math.abs(a.length() - b.length()) * 0.4 > limit) return false;
        int[] count = new int[128];
        int other = 0;
        for (int i = 0; i < a.length(); i++) {
            char c = a.charAt(i);
            if (c < 128) count[c]++;
            else other++;
        }
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (c < 128) count[c]--;
            else other--;
        }
        int more = 0, fewer = 0;
        for (int k : count)
            if (k > 0) more += k;
            else fewer -= k;
        // letters past ASCII are only counted together: a bound that is never too high
        if (other > 0) more += other;
        else fewer -= other;
        // a changed letter settles one on each side (0.3 at least), one left out or added one side (0.4)
        return Math.min(more, fewer) * 0.3 + Math.abs(more - fewer) * 0.4 <= limit;
    }

    private static boolean hasDigit(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isDigit(s.charAt(i))) return true;
        return false;
    }

    /** A word as the tokens it is said as: small letters, ä as ae, a number as its words. */
    static List<String> tokens(String word, Lang lang) {
        List<String> out = new ArrayList<>();
        String w = word.toLowerCase(Locale.ROOT).replace('’', '\'');
        if (w.matches("\\d{1,9}")) {
            String said = Numbers.words(Long.parseLong(w), lang);
            if (said != null && !said.isEmpty()) return said(said);
        }
        String f = fold(w.replaceAll("['\\-]", ""));
        if (!f.isEmpty()) out.add(f);
        return out;
    }

    private static String fold(String s) {
        return s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
    }

    /** Words as said ("twenty-five", "o'clock", "zum Beispiel") → tokens: twenty five, oclock, zum beispiel. */
    private static List<String> said(String phrase) {
        List<String> out = new ArrayList<>();
        for (String s : phrase.toLowerCase(Locale.ROOT).replace('’', '\'').split("[\\s-]+")) {
            String f = fold(s.replace("'", ""));
            if (!f.isEmpty()) out.add(f);
        }
        return out;
    }

    /**
     * One or a few written words (from, to: their places in {@link Stories#words}) and the ways they may be
     * said, each a row of tokens; the first is the usual one. Owners: for each way, the written word each token
     * says ("sieben Uhr dreißig": 7, Uhr, 30), so that a time said in part is marked in part; null, or -1 for
     * a token, where the tokens say the words together ("halb acht"). Unsure: the app does not know how they
     * are said, so its one way is the words as written, and not hearing them is not counted.
     */
    static final class Reading {
        final int from, to;
        final List<List<String>> ways;
        final List<int[]> owners;
        final boolean unsure;

        Reading(int from, int to, Ways ways, boolean unsure) {
            this.from = from;
            this.to = to;
            this.ways = ways.tokens;
            this.owners = ways.owners;
            this.unsure = unsure;
        }
    }

    /** Ways to say something, each with the written word of each token (null: the words together). */
    static final class Ways {
        final List<List<String>> tokens = new ArrayList<>();
        final List<int[]> owners = new ArrayList<>();

        Ways() {}

        Ways(List<List<String>> plain) {
            for (List<String> t : plain) add(t, null);
        }

        Ways add(List<String> t, int[] o) {
            tokens.add(t);
            owners.add(o);
            return this;
        }

        Ways add(List<String> t) {
            return add(t, null);
        }

        /** Tokens all said for one written word. */
        Ways add(List<String> t, int word) {
            int[] o = new int[t.size()];
            Arrays.fill(o, word);
            return add(t, o);
        }

        Ways addAll(Ways w) {
            for (int i = 0; i < w.tokens.size(); i++) add(w.tokens.get(i), w.owners.get(i));
            return this;
        }

        Ways addAll(List<List<String>> plain) {
            for (List<String> t : plain) add(t, null);
            return this;
        }

        /** Each way of this followed by each way of {@code b}. */
        Ways then(Ways b) {
            Ways out = new Ways();
            for (int i = 0; i < tokens.size(); i++)
                for (int j = 0; j < b.tokens.size(); j++) {
                    int[] x = owners.get(i), y = b.owners.get(j);
                    int[] o = null;
                    if (x != null || y != null) {
                        o = new int[tokens.get(i).size() + b.tokens.get(j).size()];
                        Arrays.fill(o, -1);
                        if (x != null) System.arraycopy(x, 0, o, 0, x.length);
                        if (y != null) System.arraycopy(y, 0, o, tokens.get(i).size(), y.length);
                    }
                    out.add(join(tokens.get(i), b.tokens.get(j)), o);
                }
            return out;
        }
    }

    /** Tokens of a way put together part by part, each part said for one written word (-1: for the words together). */
    private static final class Said {
        final List<String> tokens = new ArrayList<>();
        final List<Integer> owners = new ArrayList<>();

        Said put(List<String> t, int word) {
            for (String x : t) {
                tokens.add(x);
                owners.add(word);
            }
            return this;
        }

        Said put(String phrase, int word) {
            return put(said(phrase), word);
        }

        void into(Ways w) {
            int[] o = new int[owners.size()];
            for (int i = 0; i < o.length; i++) o[i] = owners.get(i);
            w.add(tokens, o);
        }
    }

    /** The text cut into readings, covering each of its words once, in order. */
    static List<Reading> readings(String text, Lang lang) {
        return new Reader(text == null ? "" : text, lang).read();
    }

    // the same words as Stories.words, with where they stand, to see the marks between them (". : , % €")
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /** Abbreviations: the letters between the dots, then the ways they are said. */
    private static final String[][] ABBREVIATIONS_DE = {
            {"z b", "zum beispiel"}, {"d h", "das heißt"}, {"usw", "und so weiter"}, {"ca", "circa|zirka"},
            {"dr", "doktor"}, {"nr", "nummer"}, {"bzw", "beziehungsweise"}, {"etc", "et cetera|etcetera"}};
    private static final String[][] ABBREVIATIONS_EN = {
            {"mr", "mister"}, {"mrs", "missus|misses|missis"}, {"dr", "doctor"}, {"e g", "for example|e g"},
            {"i e", "that is|i e"}, {"etc", "et cetera|etcetera"}, {"vs", "versus"}, {"a m", "a m|am"}, {"p m", "p m|pm"}};
    /** English titles are often written without the dot (British usage); they are no other word. */
    private static final Set<String> NO_DOT_EN = new HashSet<>(Arrays.asList("mr", "mrs", "dr"));

    private static final List<String> MONTHS_DE = Arrays.asList("januar", "februar", "maerz", "april", "mai", "juni", "juli",
            "august", "september", "oktober", "november", "dezember");
    private static final List<String> MONTHS_EN = Arrays.asList("january", "february", "march", "april", "may", "june", "july",
            "august", "september", "october", "november", "december");
    /** Words after which a German "3." is the ordinal (am 3., der 3., im 2. Stock). */
    private static final Set<String> BEFORE_ORDINAL = new HashSet<>(Arrays.asList("am", "im", "vom", "zum", "beim", "zur", "der",
            "die", "das", "den", "dem", "des", "ab", "seit", "bis", "jeden", "jede", "jedes"));
    /** Words after which "7.30" is a time, not a decimal. */
    private static final Set<String> BEFORE_TIME = new HashSet<>(Arrays.asList("um", "gegen", "ab", "bis", "at", "until",
            "till", "from", "by", "before", "after", "around"));

    /** Cuts a text into readings, left to right, trying the patterns that span several words first. */
    private static final class Reader {
        final String text;
        final Lang lang;
        final List<String> words = new ArrayList<>();
        final List<Integer> starts = new ArrayList<>(), ends = new ArrayList<>();
        final List<Reading> out = new ArrayList<>();

        Reader(String text, Lang lang) {
            this.text = text;
            this.lang = lang;
            Matcher m = WORD.matcher(text);
            while (m.find()) {
                words.add(m.group());
                starts.add(m.start());
                ends.add(m.end());
            }
        }

        List<Reading> read() {
            int i = 0;
            while (i < words.size()) {
                int n = abbreviation(i);
                if (n == 0 && digits(i)) n = number(i);
                if (n == 0) n = englishOrdinal(i);
                if (n == 0) {
                    if (word(i).matches(".*\\p{N}.*")) unsure(i, i + 1);
                    else add(i, i + 1, one(tokens(words.get(i), lang)));
                    n = 1;
                }
                i += n;
            }
            return out;
        }

        // ---- the text around the words

        int size() {
            return words.size();
        }

        String word(int i) {
            return i >= 0 && i < size() ? words.get(i).toLowerCase(Locale.ROOT) : "";
        }

        boolean digits(int i) {
            return i >= 0 && i < size() && words.get(i).matches("[0-9]+");
        }

        int num(int i) {
            String w = words.get(i);
            return w.length() > 9 ? -1 : Integer.parseInt(w);
        }

        /** What stands between word i and the next (to the end of the text after the last word). */
        String after(int i) {
            return text.substring(ends.get(i), i + 1 < size() ? starts.get(i + 1) : text.length());
        }

        String before(int i) {
            return text.substring(i > 0 ? ends.get(i - 1) : 0, starts.get(i));
        }

        boolean spaceAfter(int i) {
            return i + 1 < size() && after(i).trim().isEmpty() && !after(i).isEmpty();
        }

        void add(int from, int to, Ways ways, boolean unsure) {
            Ways clean = new Ways();
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < ways.tokens.size(); i++) {
                List<String> w = ways.tokens.get(i);
                int[] o = ways.owners.get(i);
                if (!w.isEmpty() && seen.add(w + Arrays.toString(o))) clean.add(w, o);
            }
            if (clean.tokens.isEmpty()) {
                unsure(from, to);
                return;
            }
            out.add(new Reading(from, to, clean, unsure));
        }

        void add(int from, int to, Ways ways) {
            add(from, to, ways, false);
        }

        void add(int from, int to, List<List<String>> ways) {
            add(from, to, new Ways(ways), false);
        }

        /** The words as written, scored only if heard so; each its own token, so that one heard is right. */
        void unsure(int from, int to) {
            Said literal = new Said();
            for (int i = from; i < to; i++) literal.put(Arrays.asList(fold(word(i).replaceAll("['’\\-]", ""))), i);
            Ways w = new Ways();
            literal.into(w);
            out.add(new Reading(from, to, w, true));
        }

        // ---- abbreviations

        int abbreviation(int i) {
            for (String[] a : lang == Lang.DE ? ABBREVIATIONS_DE : lang == Lang.EN ? ABBREVIATIONS_EN : new String[0][]) {
                String[] parts = a[0].split(" ");
                int last = i + parts.length - 1;
                if (last >= size()) continue;
                boolean fits = true;
                for (int q = 0; q < parts.length && fits; q++) {
                    fits = word(i + q).equals(parts[q]);
                    // between the letters only a dot and a space: "z. B." and "z.B." but not "z B"
                    if (fits && q < parts.length - 1) fits = after(i + q).matches("\\.\\s?");
                }
                if (!fits) continue;
                boolean dot = after(last).startsWith(".");
                if (!dot && !(lang == Lang.EN && parts.length == 1 && NO_DOT_EN.contains(a[0]))) continue;
                List<List<String>> ways = new ArrayList<>();
                for (String s : a[1].split("\\|")) ways.add(said(s));
                // the recogniser may write the letters without their dots: "usw", "vs", "z B" (or "zB", one token)
                ways.add(Arrays.asList(parts));
                add(i, last + 1, ways);
                return parts.length;
            }
            return 0;
        }

        // ---- numbers

        /** Readings that start at a word of digits: date, time, money, percent, decimal, ordinal, year, number. */
        int number(int i) {
            int n = date(i);
            if (n > 0) return n;
            // "7:30": a time when two digits follow; "2:1" (a score, a ratio) is not
            if (words.get(i).length() <= 2 && after(i).equals(":") && digits(i + 1) && words.get(i + 1).length() == 2
                    && num(i) <= 24 && num(i + 1) <= 59)
                return time(i, num(i), num(i + 1), null);

            char group = lang == Lang.DE ? '.' : ',';
            String whole = words.get(i);
            int last = i;
            boolean grouped = false;
            if (whole.length() <= 3 && !leadingZero(whole))
                while (after(last).equals(String.valueOf(group)) && digits(last + 1) && words.get(last + 1).length() == 3) {
                    whole += words.get(last + 1);
                    last++;
                    grouped = true;
                }
            String frac = null;
            char sep = 0;
            String g = after(last);
            if ((g.equals(",") || g.equals(".")) && digits(last + 1) && words.get(last + 1).length() <= 3
                    && !(after(last + 1).matches("[.,:]") && digits(last + 2))) {
                frac = words.get(last + 1);
                sep = g.charAt(0);
                last++;
            }
            if (whole.length() > 9 || (leadingZero(whole) && frac == null)) return glued(i, last);
            long w = Long.parseLong(whole);

            String currency = currencyBefore(i);
            int to = last + 1;
            if (currency == null) currency = currencyAfter(last);
            if (currency == null && frac != null && spaceAfter(last) && CURRENCY_WORDS.containsKey(word(last + 1))) {
                currency = CURRENCY_WORDS.get(word(last + 1));
                to = last + 2;
            }
            if (currency != null) {
                add(i, to, money(currency, w, frac));
                return to - i;
            }
            if (after(last).trim().startsWith("%")) {
                List<List<String>> ways = new ArrayList<>();
                for (List<String> r : frac == null ? numbers(w, false) : decimal(w, frac, sep))
                    for (String p : lang == Lang.DE ? new String[]{"prozent"} : new String[]{"percent", "per cent"}) ways.add(join(r, said(p)));
                add(i, last + 1, ways);
                return last + 1 - i;
            }
            if (frac != null) {
                // "7.30": a time after "um" / "at" or before "Uhr" / "a.m."; else a decimal or a time
                if (sep == '.' && frac.length() == 2 && w <= 24 && Integer.parseInt(frac) <= 59) {
                    String next = word(last + 1);
                    boolean sure = BEFORE_TIME.contains(word(i - 1)) || next.equals("uhr") || next.equals("am") || next.equals("pm")
                            || ((next.equals("a") || next.equals("p")) && after(last + 1).startsWith("."));
                    return time(i, (int) w, Integer.parseInt(frac), sure ? null : new Ways(decimal(w, frac, sep)));
                }
                // a comma in English is not a decimal point: "3,5" is not sure
                if (lang == Lang.EN && sep == ',') return glued(i, last);
                add(i, last + 1, decimal(w, frac, sep));
                return last + 1 - i;
            }
            if (grouped) {
                add(i, last + 1, numbers(w, false));
                return last + 1 - i;
            }
            int glued = glued(i, i);
            if (glued > 0) return glued;
            if (lang == Lang.DE && after(i).matches("\\.\\s*") && !after(i).isEmpty()) return germanOrdinal(i, w);
            List<List<String>> ways = numbers(w, true);
            // "May 3" is said "May third" as often as "May three"
            if (lang == Lang.EN && MONTHS_EN.contains(word(i - 1)) && w >= 1 && w <= 31 && before(i).trim().isEmpty())
                ways.add(said(Numbers.ordinal(w, Lang.EN)));
            ways.add(digitsAsWritten(i));
            add(i, i + 1, ways);
            return 1;
        }

        boolean leadingZero(String digits) {
            return digits.length() > 1 && digits.charAt(0) == '0';
        }

        /**
         * Numbers written together in a way the app cannot read for sure: a phone number (030 1234), a score
         * or fraction (2:1, 1/2), a sign (+49, -5). From word i on (at least to {@code last}); 0 if none.
         */
        int glued(int i, int last) {
            int k = last;
            while (digits(k + 1) && (spaceAfter(k) || after(k).matches("[^\\p{L}\\p{N}\\s]"))) k++;
            String b = before(i);
            boolean sign = b.endsWith("+") || b.endsWith("-") || b.endsWith("−") || b.endsWith("/") || b.endsWith("#");
            if (k == i && !sign && !leadingZero(words.get(i)) && words.get(i).length() <= 9 && k == last) return 0;
            unsure(i, k + 1);
            return k + 1 - i;
        }

        /**
         * German "3." is "dritte(n)": sure after "am", "der", before a month or a small word. At the end of the
         * sentence the dot may only end it: "Er ist 3.", "seit 2010.", "bis 3." are the number; after "am", "der"
         * the ordinal too ("ab dem 3."). The digits as written also count: the recogniser may leave out the dot.
         */
        int germanOrdinal(int i, long n) {
            List<List<String>> ways = germanOrdinals(n);
            boolean end = i + 1 >= size();
            String next = words.get(Math.min(i + 1, size() - 1));
            boolean sure = BEFORE_ORDINAL.contains(word(i - 1))
                    || (!end && (MONTHS_DE.contains(fold(word(i + 1))) || Character.isLowerCase(next.charAt(0))));
            if (end) {
                List<List<String>> ordinals = ways;
                ways = numbers(n, true);
                if (BEFORE_ORDINAL.contains(word(i - 1))) ways.addAll(ordinals);
            } else if (!sure) ways.addAll(numbers(n, true));                                // either reading is right
            ways.add(digitsAsWritten(i));
            add(i, i + 1, ways);
            return 1;
        }

        /** Digits as one token as written ("3"): heard so, they are the same number however it is said. */
        List<String> digitsAsWritten(int i) {
            return Arrays.asList(words.get(i));
        }

        List<List<String>> germanOrdinals(long n) {
            List<List<String>> ways = new ArrayList<>();
            String base = Numbers.ordinal(n, Lang.DE);
            // der dritte, am dritten, ein dritter, ein drittes, im dritten
            for (String end : new String[]{"", "n", "r", "s", "m"}) ways.add(said(base + end));
            return ways;
        }

        /** German date "3.5." or "3.5.2024": am dritten fünften / dritten Mai (zweitausendvierundzwanzig). */
        int date(int i) {
            if (lang != Lang.DE || words.get(i).length() > 2 || !after(i).equals(".") || !digits(i + 1)
                    || words.get(i + 1).length() > 2 || !after(i + 1).startsWith(".")) return 0;
            int d = num(i), mo = num(i + 1);
            if (d < 1 || d > 31 || mo < 1 || mo > 12) return 0;
            Ways days = new Ways(), months = new Ways();
            for (List<String> t : germanOrdinals(d)) days.add(t, i);
            for (List<String> t : germanOrdinals(mo)) months.add(t, i + 1);
            months.add(said(MONTHS_DE.get(mo - 1)), i + 1);
            Ways ways = days.then(months);
            int to = i + 2;
            if (digits(i + 2) && after(i + 1).matches("\\.\\s?") && (words.get(i + 2).length() == 4 || words.get(i + 2).length() == 2)) {
                long y = num(i + 2);
                Ways years = new Ways();
                for (List<String> t : numbers(y, true)) years.add(t, i + 2);
                if (y < 100) years.add(said(Numbers.words(2000 + y, Lang.DE)), i + 2);
                ways = ways.then(years);
                to = i + 3;
            } else if (words.get(i + 1).length() == 2 && d <= 24 && BEFORE_TIME.contains(word(i - 1)))
                // "um 8.10." at the end of a sentence: the dot ends it, and 8.10 is a time (after "ab", "bis" either)
                return time(i, d, mo, ways);
            add(i, to, ways);
            return to - i;
        }

        /**
         * The ways of hour:minute, with the word "Uhr" after it; {@code others}: other readings that are also
         * right. Hour, minute and "Uhr" said one by one are each the token of its written word, so "sieben Uhr"
         * for "7:30 Uhr" is 7 and Uhr right, 30 missed; "halb acht" says them together.
         */
        int time(int i, int h, int m, Ways others) {
            int to = i + 2;
            boolean uhr = lang == Lang.DE && word(i + 2).equals("uhr") && spaceAfter(i + 1);
            if (uhr) to++;
            int hw = i, mw = i + 1, uw = uhr ? i + 2 : -1;
            Ways ways = new Ways();
            int h12 = h % 12 == 0 ? 12 : h % 12, next = (h + 1) % 12 == 0 ? 12 : (h + 1) % 12;
            List<Integer> hours = new ArrayList<>(Arrays.asList(h));
            if (h12 != h) hours.add(h12);
            if (lang == Lang.DE) {
                for (int hh : hours)
                    for (String c : hourWords(hh)) {
                        if (m == 0) {
                            new Said().put(c, hw).put("uhr", uw).into(ways);
                            if (!uhr) new Said().put(c, hw).into(ways);
                        } else {
                            new Said().put(c, hw).put("uhr", uw).put(Numbers.words(m, lang), mw).into(ways);
                            new Said().put(c, hw).put(Numbers.words(m, lang), mw).into(ways);
                        }
                    }
                String n = Numbers.words(next, lang), c = Numbers.words(h12, lang);
                switch (m) {
                    case 0: break;
                    case 15: ways.add(said("viertel nach " + c)); ways.add(said("viertel " + n)); break;
                    case 25: ways.add(said("fünf vor halb " + n)); break;
                    case 30: ways.add(said("halb " + n)); break;
                    case 35: ways.add(said("fünf nach halb " + n)); break;
                    case 45: ways.add(said("viertel vor " + n)); ways.add(said("dreiviertel " + n)); break;
                    default:
                        if (m < 30) ways.add(said(Numbers.words(m, lang) + " nach " + c));
                        else ways.add(said(Numbers.words(60 - m, lang) + " vor " + n));
                }
            } else {
                for (int hh : hours) {
                    String c = Numbers.words(hh, lang);
                    if (m == 0) {
                        new Said().put(c, hw).put("o'clock", -1).into(ways);
                        new Said().put(c, hw).into(ways);
                    } else if (m < 10) {
                        new Said().put(c, hw).put("oh " + Numbers.words(m, lang), mw).into(ways);
                        new Said().put(c, hw).put("zero " + Numbers.words(m, lang), mw).into(ways);
                    } else new Said().put(c, hw).put(Numbers.words(m, lang), mw).into(ways);
                }
                String n = Numbers.words(next, lang), c = Numbers.words(h12, lang);
                switch (m) {
                    case 0: break;
                    case 15: ways.add(said("quarter past " + c)); ways.add(said("a quarter past " + c)); break;
                    case 30: ways.add(said("half past " + c)); ways.add(said("half " + c)); break;
                    case 45: ways.add(said("quarter to " + n)); ways.add(said("a quarter to " + n)); break;
                    default:
                        if (m < 30) ways.add(said(Numbers.words(m, lang) + " past " + c));
                        else ways.add(said(Numbers.words(60 - m, lang) + " to " + n));
                }
            }
            if (others != null) ways.addAll(others);
            add(i, to, ways);
            return to - i;
        }

        /** An hour as said before "Uhr": "ein Uhr", not "eins Uhr" (both are heard). */
        List<String> hourWords(int h) {
            List<String> out = new ArrayList<>();
            out.add(Numbers.words(h, lang));
            if (lang == Lang.DE && h == 1) out.add("ein");
            return out;
        }

        /** A whole number before a unit ("Euro", "Komma"): German 1 also "ein", "eine", "einen". */
        List<List<String>> cardinals(long n) {
            List<List<String>> out = new ArrayList<>();
            out.add(said(Numbers.words(n, lang)));
            if (lang == Lang.DE && n == 1) for (String e : new String[]{"ein", "eine", "einen"}) out.add(said(e));
            return out;
        }

        /** A whole number: its words; a year also as a year (1999 → nineteen ninety-nine); German 1 also "ein". */
        List<List<String>> numbers(long n, boolean year) {
            List<List<String>> ways = new ArrayList<>();
            ways.add(said(Numbers.words(n, lang)));
            if (year && n >= 1000 && n <= 9999) for (String y : Numbers.yearWords(n, lang)) ways.add(said(y));
            // "1 Buch" is said "ein Buch"
            if (lang == Lang.DE && n == 1) for (String e : new String[]{"ein", "eine", "einen", "einem", "einer"}) ways.add(said(e));
            return ways;
        }

        /** 3,5 → drei Komma fünf; 3.5 → three point five (a German "3.5" also "drei Punkt fünf"). */
        List<List<String>> decimal(long w, String frac, char sep) {
            List<List<String>> ways = new ArrayList<>();
            List<String> whole = said(Numbers.words(w, lang));
            List<String> digits = new ArrayList<>();
            for (char c : frac.toCharArray()) digits.addAll(said(Numbers.words(c - '0', lang)));
            if (lang == Lang.DE) {
                for (List<String> wh : cardinals(w)) {
                    ways.add(join(wh, join(said("komma"), digits)));
                    if (sep == '.') ways.add(join(wh, join(said("punkt"), digits)));
                    // "3,25" is also said "drei Komma fünfundzwanzig"
                    if (frac.length() == 2 && frac.charAt(0) != '0') ways.add(join(wh, join(said("komma"), said(Numbers.words(Integer.parseInt(frac), lang)))));
                }
            } else {
                ways.add(join(whole, join(said("point"), digits)));
                if (w == 0) ways.add(join(said("point"), digits));
            }
            return ways;
        }

        /** The ways a sum is said: 5 € → fünf Euro; 3,50 € → drei Euro fünfzig, drei fünfzig; $3.50 → three dollars and fifty cents. */
        List<List<String>> money(String currency, long w, String frac) {
            String[] names, cents;
            if (lang == Lang.DE) {
                names = new String[]{currency.equals("€") ? "euro" : currency.equals("$") ? "dollar" : "pfund"};
                cents = new String[]{currency.equals("£") ? "pence" : "cent"};
            } else {
                names = currency.equals("€") ? new String[]{"euros", "euro"} : currency.equals("$") ? new String[]{"dollars", "dollar"}
                        : new String[]{"pounds", "pound"};
                cents = currency.equals("£") ? new String[]{"pence", "p"} : new String[]{"cents", "cent"};
            }
            List<List<String>> ways = new ArrayList<>();
            List<String> whole = said(Numbers.words(w, lang));
            if (frac == null) {
                for (List<String> r : numbers(w, false)) for (String n : names) ways.add(join(r, said(n)));
                return ways;
            }
            String and = lang == Lang.DE ? "und" : "and";
            if (frac.length() == 2) {
                int c = Integer.parseInt(frac);
                List<String> cw = said(Numbers.words(c, lang));
                // "1,50 €": "einen Euro fünfzig", "ein Euro fünfzig", "eins fünfzig"
                for (List<String> wh : cardinals(w))
                    for (String n : names) {
                        if (c == 0) ways.add(join(wh, said(n)));
                        else {
                            ways.add(join(wh, join(said(n), cw)));
                            for (String ct : cents) ways.add(join(wh, join(said(n + " " + and), join(cw, said(ct)))));
                        }
                    }
                if (c > 0) ways.add(join(whole, cw));
                if (w == 0 && c > 0) for (String ct : cents) ways.add(join(cw, said(ct)));
            }
            for (List<String> d : decimal(w, frac, lang == Lang.DE ? ',' : '.')) for (String n : names) ways.add(join(d, said(n)));
            return ways;
        }

        String currencyBefore(int i) {
            String b = before(i).trim();
            return b.isEmpty() ? null : symbol(b.charAt(b.length() - 1));
        }

        String currencyAfter(int i) {
            String a = after(i).trim();
            return a.isEmpty() ? null : symbol(a.charAt(0));
        }

        String symbol(char c) {
            return c == '€' ? "€" : c == '$' ? "$" : c == '£' ? "£" : null;
        }

        /** English "3rd", "21st": the ordinal's words. */
        int englishOrdinal(int i) {
            Matcher m = Pattern.compile("([0-9]{1,9})(st|nd|rd|th)").matcher(word(i));
            if (lang != Lang.EN || !m.matches()) return 0;
            add(i, i + 1, one(said(Numbers.ordinal(Long.parseLong(m.group(1)), Lang.EN))));
            return 1;
        }
    }

    private static final java.util.Map<String, String> CURRENCY_WORDS = new java.util.HashMap<>();

    static {
        for (String w : new String[]{"euro", "euros", "eur"}) CURRENCY_WORDS.put(w, "€");
        for (String w : new String[]{"dollar", "dollars", "usd"}) CURRENCY_WORDS.put(w, "$");
        for (String w : new String[]{"pfund", "pound", "pounds", "gbp"}) CURRENCY_WORDS.put(w, "£");
    }

    private static List<List<String>> one(List<String> way) {
        List<List<String>> ways = new ArrayList<>();
        ways.add(way);
        return ways;
    }

    private static List<String> join(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }
}
