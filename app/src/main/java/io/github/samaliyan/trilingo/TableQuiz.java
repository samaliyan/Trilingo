package io.github.samaliyan.trilingo;

import java.util.List;

/**
 * "Test me" on a cheat sheet's table: which cells are hidden (to be remembered, then tapped to see), and the
 * count of "knew it" / "didn't". The hidden cells are the table's key cells, those written with "*key part*"
 * marks; a table without marks hides every filled cell outside the header row and the first column. Pure Java.
 */
final class TableQuiz {
    private TableQuiz() { }

    /** For each cell of the table ({@code rows} plain, {@code marked} as written): hidden in a test. */
    static boolean[][] hidden(List<String[]> rows, List<String[]> marked) {
        int n = rows.size();
        boolean[][] out = new boolean[n][];
        boolean any = false;
        for (int r = 0; r < n; r++) {
            String[] row = rows.get(r);
            String[] m = marked != null && r < marked.size() ? marked.get(r) : row;
            out[r] = new boolean[row.length];
            if (r == 0) continue;                        // the header says what to remember
            for (int c = 0; c < row.length; c++) {
                if (c < m.length && filled(row[c]) && !Grammar.marks(m[c]).isEmpty()) {
                    out[r][c] = true;
                    any = true;
                }
            }
        }
        if (!any) {
            for (int r = 1; r < n; r++)
                for (int c = 1; c < out[r].length; c++) out[r][c] = filled(rows.get(r)[c]);
        }
        return out;
    }

    /** A cell with something to remember (not empty, not a dash). */
    static boolean filled(String cell) {
        String t = cell == null ? "" : cell.trim();
        return !t.isEmpty() && !t.equals("–") && !t.equals("-") && !t.equals("—");
    }

    /** How many cells {@link #hidden} hides. */
    static int count(boolean[][] hidden) {
        int n = 0;
        for (boolean[] row : hidden) for (boolean h : row) if (h) n++;
        return n;
    }

    /** The cells of a test: hidden, shown and known, or shown and not known (tapped a second time). */
    static final int HIDDEN = 0, KNEW = 1, MISSED = 2;

    /** The next state of a cell on a tap: hidden → knew it → didn't → knew it … */
    static int tap(int state) {
        return state == KNEW ? MISSED : KNEW;
    }
}
