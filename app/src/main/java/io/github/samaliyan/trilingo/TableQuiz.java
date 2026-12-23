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

    /**
     * What stands over and before the cell {@code r}, {@code c} ("Präteritum, ich"), for a screen reader, which reads the
     * first column and the others apart; "" for the header row and the first column of a table that hides nothing. A row's
     * name still covered in a test ({@code hidden}, {@code states}; both may be null) is not given away.
     */
    static String where(List<String[]> rows, int r, int c, boolean[][] hidden, int[][] states) {
        if (r <= 0 || r >= rows.size()) return "";
        String[] head = rows.get(0), row = rows.get(r);
        String column = c < head.length && filled(head[c]) ? head[c].trim() : "";
        if (c == 0) return hidden != null && hidden[r].length > 0 && hidden[r][0] ? column : "";
        boolean covered = hidden != null && states != null && hidden[r].length > 0 && hidden[r][0] && states[r][0] == HIDDEN;
        String name = covered || row.length == 0 || !filled(row[0]) ? "" : row[0].trim();
        return column.isEmpty() ? name : name.isEmpty() ? column : column + ", " + name;
    }

    /** The cells of a test: hidden, shown and known, or shown and not known (tapped a second time). */
    static final int HIDDEN = 0, KNEW = 1, MISSED = 2;

    /** The next state of a cell on a tap: hidden → knew it → didn't → knew it … */
    static int tap(int state) {
        return state == KNEW ? MISSED : KNEW;
    }
}
