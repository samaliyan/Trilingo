package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The lines read from a picture, in reading order: strip after strip of a long one, where the strips overlap and a line
 * in both of them is kept once, whole. Also which lines a finger drawn over the picture chooses. Pure Java, so it is
 * tested without a phone.
 */
final class ScanPage {
    /** A line of text with its words, its place in the picture and its block (paragraph). */
    static final class Line {
        String text;
        final int left, top, right, bottom;
        int block;
        final List<ScanText.Item> words = new ArrayList<>();

        Line(String text, int left, int top, int right, int bottom, int block) {
            this.text = text;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.block = block;
        }

        int height() {
            return bottom - top;
        }

        /**
         * A line this near to a strip's edge may be cut off there. Wide, for the box of half a line may end some way before
         * the edge; a whole line taken for a cut one loses nothing, the other strip has it whole too.
         */
        private int edge() {
            return Math.max(16, height() / 3);
        }
    }

    final List<Line> lines = new ArrayList<>();
    private int blocks, end;

    /**
     * Adds the lines of the strip from {@code top} to {@code bottom} (their places are those in the whole picture).
     * Strips come from the top, each beginning above the end of the one before it.
     */
    void add(List<Line> strip, int top, int bottom) {
        // a line cut off at the end of the strip before is whole in this one
        lines.removeIf(a -> a.bottom >= end - a.edge() && a.top > top + a.edge() && touches(a, strip));
        // the line of the strips before that each one is, wholly or in part
        Line[] same = new Line[strip.size()];
        for (int i = 0; i < same.length; i++) same[i] = known(strip.get(i), top);
        // the others go where they stand in this strip: behind the line before them (the recogniser may group the lines
        // of two strips differently, and may have missed one in the strip before)
        Map<Integer, Integer> block = new HashMap<>();
        Line before = null;
        for (int i = 0; i < same.length; i++) {
            Line b = strip.get(i);
            if (same[i] != null && b.words.isEmpty()) {              // read already
                block.put(b.block, same[i].block);
                before = same[i];
                continue;
            }
            int at;
            Integer to = same[i] != null ? Integer.valueOf(same[i].block) : block.get(b.block);
            if (same[i] != null) {
                b.text = spaced(b.words);
                boolean left = !same[i].words.isEmpty() && b.words.get(b.words.size() - 1).right <= same[i].words.get(0).left;
                at = lines.indexOf(same[i]) + (left ? 0 : 1);
            } else {
                Line from = before;
                for (int j = i + 1; to == null && j < same.length && strip.get(j).block == b.block; j++) if (same[j] != null) to = same[j].block;
                if (to == null) {
                    Line above = above(b);
                    if (above != null) {
                        to = above.block;
                        from = above;
                    } else to = blocks++;
                }
                at = place(b, from);
            }
            block.put(b.block, to);
            b.block = to;
            lines.add(at, b);
            before = b;
        }
        end = Math.max(end, bottom);
        for (int i = 0; i < lines.size(); i++) for (ScanText.Item w : lines.get(i).words) w.line = i;
    }

    /** The line of the strips before that {@code b} lies on, or null; {@code b} keeps only the words not read there. */
    private Line known(Line b, int top) {
        if (end == 0) return null;
        // one cut off at the beginning of this strip was whole in the one before
        boolean cut = top > 0 && b.top <= top + b.edge() && b.bottom < end - b.edge();
        Line same = null;
        for (Line a : lines) {
            if (a.bottom <= top || !over(a, b)) continue;
            int n = b.words.size();
            if (cut || n == 0) b.words.clear();
            else b.words.removeIf(w -> covered(w, a));
            if (b.words.size() < n || n == 0) same = a;
            if (b.words.isEmpty()) break;
        }
        return same;
    }

    /**
     * Where a new line goes: behind {@code from}, the one before it in its strip, and behind those below that one that
     * stand above it in the same column; without one, behind the last line above it in its column, else at the end.
     */
    private int place(Line b, Line from) {
        int at = from == null ? 0 : lines.indexOf(from) + 1;
        if (from == null) {
            Line up = null;
            int first = -1;
            for (int i = 0; i < lines.size(); i++) {
                Line a = lines.get(i);
                if (!sameColumn(a, b)) continue;
                if (first < 0) first = i;
                if (isAbove(a, b) && (up == null || a.top >= up.top)) {
                    up = a;
                    at = i + 1;
                }
            }
            return up != null ? at : first >= 0 ? first : lines.size();
        }
        while (at < lines.size() && sameColumn(lines.get(at), b) && isAbove(lines.get(at), b)) at++;
        return at;
    }

    private static boolean sameColumn(Line a, Line b) {
        return Math.min(a.right, b.right) > Math.max(a.left, b.left);
    }

    private static boolean isAbove(Line a, Line b) {
        return a.top + a.bottom < b.top + b.bottom;
    }

    private static boolean touches(Line a, List<Line> in) {
        for (Line b : in) if (over(a, b)) return true;
        return false;
    }

    /** Whether two lines lie on each other (most of the flatter one's height, and side by side they are not). */
    private static boolean over(Line a, Line b) {
        int h = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top), w = Math.min(a.right, b.right) - Math.max(a.left, b.left);
        return w > 0 && h * 2 > Math.min(a.height(), b.height());
    }

    private static boolean covered(ScanText.Item w, Line by) {
        for (ScanText.Item o : by.words) {
            int a = Math.min(o.right, w.right) - Math.max(o.left, w.left), b = Math.min(o.bottom, w.bottom) - Math.max(o.top, w.top);
            if (a > 0 && b > 0 && a * 2 > Math.min(o.right - o.left, w.right - w.left) && b * 2 > Math.min(o.bottom - o.top, w.bottom - w.top)) return true;
        }
        return false;
    }

    /** The line of the strips before that {@code b} goes on from: right above it, as high, beginning in the same place. */
    private Line above(Line b) {
        for (int i = lines.size() - 1; i >= 0; i--) {
            Line a = lines.get(i);
            int gap = b.top - a.bottom, h = Math.max(a.height(), b.height());
            if (end > 0 && a.bottom > end - 3 * h && gap > -h / 2 && gap * 10 < h * 8 && Math.abs(a.left - b.left) < h
                    && Math.min(a.height(), b.height()) * 10 > h * 7) return a;
        }
        return null;
    }

    private static String spaced(List<ScanText.Item> words) {
        StringBuilder b = new StringBuilder();
        for (ScanText.Item w : words) b.append(b.length() > 0 ? " " : "").append(w.raw);
        return b.toString();
    }

    /** The words that can be tapped, in reading order. */
    List<ScanText.Item> words() {
        List<ScanText.Item> out = new ArrayList<>();
        for (Line l : lines) for (ScanText.Item w : l.words) if (!w.text.isEmpty()) out.add(w);
        return out;
    }

    /** The text as it stands in the picture: line by line, a blank line between blocks. */
    String text() {
        return text(lines);
    }

    static String text(List<Line> lines) {
        StringBuilder b = new StringBuilder();
        Line before = null;
        for (Line l : lines) {
            if (before != null) b.append(before.block == l.block ? "\n" : "\n\n");
            b.append(l.text);
            before = l;
        }
        return b.toString();
    }

    List<String> texts() {
        List<String> out = new ArrayList<>();
        for (Line l : lines) out.add(l.text);
        return out;
    }

    List<Integer> blockNumbers() {
        List<Integer> out = new ArrayList<>();
        for (Line l : lines) out.add(l.block);
        return out;
    }

    /** The text of the block {@code line} belongs to, its lines one after another. */
    String blockText(int line) {
        if (line < 0 || line >= lines.size()) return "";
        StringBuilder b = new StringBuilder();
        for (Line l : lines) if (l.block == lines.get(line).block) b.append(b.length() > 0 ? "\n" : "").append(l.text);
        return b.toString();
    }

    /**
     * Joins the words divided at a line's end, so that a tap on either half looks up the whole word ("Bear-" and
     * "beitung": Bearbeitung).
     */
    void joinHalves(Lang lang, java.util.function.Predicate<String> known) {
        for (Line l : lines) for (ScanText.Item w : l.words) w.other = null;
        for (int i = 0; i + 1 < lines.size(); i++) {
            Line a = lines.get(i), b = lines.get(i + 1);
            if (a.block != b.block || a.words.isEmpty() || b.words.isEmpty()) continue;
            ScanText.Item x = a.words.get(a.words.size() - 1), y = b.words.get(0);
            if (y.text.isEmpty() || !Character.isLetter(y.raw.charAt(0))) continue;
            String whole = ScanFlow.divided(x.raw, y.text, lang, known);
            if (whole == null) continue;
            x.whole = y.whole = ScanSentence.token(whole);
            x.other = y;
            y.other = x;
        }
    }

    // ------------------------------------------------------------------ choosing lines

    /**
     * How far the lines of the picture go down for each pixel to the right: a photo is often a little askew, and then the
     * upright boxes of its lines lie on each other (at 3 degrees a line 1000 px long has a box 52 px higher than it is).
     * Its words tell where a line really runs. NaN for a picture on its side: there the boxes are right.
     */
    private float slope() {
        double along = 0, down = 0;
        for (Line l : lines) {
            if (l.words.size() < 2) continue;
            ScanText.Item a = l.words.get(0), b = l.words.get(l.words.size() - 1);
            along += (b.left + b.right - a.left - a.right) / 2.0;
            down += (b.top + b.bottom - a.top - a.bottom) / 2.0;
        }
        if (Math.abs(down) > Math.abs(along) * .3) return Float.NaN;
        return along <= 0 ? 0 : (float) (down / along);
    }

    /** Where a line begins and ends at {@code x}: its word there, or the nearest one, moved on along the {@code slope}. */
    private static float[] band(Line l, float x, float slope) {
        ScanText.Item near = null;
        float far = Float.MAX_VALUE;
        for (ScanText.Item w : l.words) {
            float d = Math.max(0, Math.max(w.left - x, x - w.right));
            if (d < far) {
                far = d;
                near = w;
            }
        }
        if (near == null || Float.isNaN(slope)) return new float[]{l.top, l.bottom};
        float by = x < near.left ? (x - near.left) * slope : x > near.right ? (x - near.right) * slope : 0;
        return new float[]{near.top + by, near.bottom + by};
    }

    /** The line under a finger, or the nearest one within {@code reach}; null when there is none. */
    Line at(float x, float y, float reach) {
        Line best = null;
        float bestD = Float.MAX_VALUE, slope = slope();
        for (Line l : lines) {
            float[] b = band(l, x, slope);
            float dx = Math.max(0, Math.max(l.left - x, x - l.right)), dy = Math.max(0, Math.max(b[0] - y, y - b[1]));
            // the lines of a paragraph are near each other: the height counts more than the side
            float d = dx * dx / 4 + dy * dy;
            if (d < bestD) {
                bestD = d;
                best = l;
            }
        }
        return best != null && bestD <= reach * reach ? best : null;
    }

    /**
     * The whole lines a finger drawn from {@code (x1, y1)} (on the line {@code first}) to {@code (x2, y2)} chooses: those
     * it went over, and the short ones between them in the same column (a paragraph's last line). Straight down is
     * enough; a second column is chosen only when the finger goes there.
     */
    List<Line> chosen(Line first, float x1, float y1, float x2, float y2) {
        float l = Math.min(x1, x2), r = Math.max(x1, x2), slope = slope();
        int from = first.left, to = first.right;
        List<Line> met = new ArrayList<>(), out = new ArrayList<>();
        for (Line n : lines) {
            // not wholly below the line, nor wholly above it, as it runs under the finger's two ends
            float[] a = band(n, x1, slope), b = band(n, x2, slope);
            if (y1 < a[0] && y2 < b[0] || y1 > a[1] && y2 > b[1]) continue;
            met.add(n);
            if (n.right >= l && n.left <= r) {
                from = Math.min(from, n.left);
                to = Math.max(to, n.right);
            }
        }
        int k = 0;
        for (Line n : lines) {
            boolean in = k < met.size() && met.get(k) == n;
            if (in) k++;
            if (n == first || in && 2 * (Math.min(n.right, to) - Math.max(n.left, from)) >= n.right - n.left) out.add(n);
        }
        return out;
    }

    /**
     * How many pixels the page moves on, in the next moment, under a finger that draws over lines and is at {@code y}
     * (all in the photo's measure): when it is within {@code edge} of the end of what is seen of the photo ({@code top}
     * to {@code bottom}) and the photo goes on there. Only after the finger has gone that way ({@code moved}: since it was
     * held, downwards), the faster the farther: held still on a line near the edge, it chooses that line only.
     */
    static int creep(float y, float moved, int top, int bottom, int height, int edge, int slop, int most) {
        boolean down = moved > 0;
        if (down ? bottom >= height : top <= 0) return 0;
        float over = Math.min(down ? y - (bottom - edge) : top + edge - y, Math.abs(moved) - slop);
        if (over <= 0) return 0;
        return (down ? 1 : -1) * Math.max(1, Math.round(Math.min(1, over / edge) * most));
    }

    /**
     * What is coloured of a chosen line, as {left, top, right, bottom}: the line, or word by word when it is askew (its box
     * would lie on its neighbours too).
     */
    static List<int[]> marks(Line l) {
        int high = 0, n = l.words.size();
        for (ScanText.Item w : l.words) high = Math.max(high, w.bottom - w.top);
        List<int[]> out = new ArrayList<>();
        if (n < 2 || l.height() * 4 < high * 5) out.add(new int[]{l.left, l.top, l.right, l.bottom});
        else for (int i = 0; i < n; i++) {
            ScanText.Item w = l.words.get(i);
            out.add(new int[]{w.left, w.top, i + 1 < n ? Math.max(w.left, l.words.get(i + 1).left) : w.right, w.bottom});
        }
        return out;
    }

    /** The chosen lines and the one after them ({@code +1}), or without their last one ({@code -1}; one stays). */
    List<Line> change(List<Line> chosen, int by) {
        List<Line> out = new ArrayList<>(chosen);
        if (out.isEmpty()) return out;
        if (by < 0) {
            if (out.size() > 1) out.remove(out.size() - 1);
        } else {
            int next = lines.indexOf(out.get(out.size() - 1)) + 1;
            if (next > 0 && next < lines.size()) out.add(lines.get(next));
        }
        return out;
    }
}
