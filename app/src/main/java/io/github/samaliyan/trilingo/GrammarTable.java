package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * A grammar table (lessons and cheat sheets): every row and column; the first column stays in place while the
 * others scroll sideways when the table is wider than the screen. A wide first column takes at most about 45% of
 * the width and its cells wrap ({@link LessonCards#tableWidths}), so the other columns always have room. Header row
 * tinted, rows separated by thin lines; "*key parts*" of the cells highlighted.
 */
final class GrammarTable {
    private GrammarTable() { }

    /**
     * @param rowsOf   the rows, the header first (plain text)
     * @param markedOf the same rows as written, with their "*key part*" marks
     * @param inCard   drawn on a card (a different background)
     * @param most     at most this many rows (the header counts)
     * @param sideways where to add the sideways-scrolling part (views a swipe must not turn), or null
     */
    static View build(Activity a, Ui ui, List<String[]> rowsOf, List<String[]> markedOf, boolean inCard, int most, List<View> sideways) {
        return build(a, ui, rowsOf, markedOf, inCard, most, sideways, null, null, null);
    }

    /**
     * {@link #build} as a test ("Test me" on a cheat sheet): the cells {@code hidden} ({@link TableQuiz#hidden})
     * are covered until tapped; a tap shows the cell as known, a second tap marks it as not known (and back).
     * {@code states} holds each cell's {@link TableQuiz} state (kept by the screen); {@code changed} runs after
     * every tap. All three null: an ordinary table.
     */
    static View build(Activity a, Ui ui, List<String[]> rowsOf, List<String[]> markedOf, boolean inCard, int most, List<View> sideways,
                      boolean[][] hidden, int[][] states, Runnable changed) {
        boolean test = hidden != null && states != null;
        int cols = rowsOf.get(0).length;
        int rows = Math.min(most, rowsOf.size());
        TextView[][] cells = new TextView[rows][cols];
        int[] natural = new int[cols], word = new int[cols];
        for (int r = 0; r < rows; r++) {
            String[] row = rowsOf.get(r);
            String[] marked = r < markedOf.size() ? markedOf.get(r) : row;
            for (int c = 0; c < cols; c++) {
                TextView cell = ui.text(15, ui.text, r == 0 || c == 0 ? Ui.MEDIUM : Ui.REGULAR);
                String text = c < row.length ? row[c] : "";
                List<int[]> spans = c < marked.length ? Grammar.marks(marked[c]) : new ArrayList<>();
                if (spans.isEmpty()) cell.setText(text);
                else cell.setText(GrammarViews.highlight(ui, text, spans, false));
                cell.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
                cell.setTextIsSelectable(r > 0);
                Ui.bidi(cell);
                cells[r][c] = cell;
                if (test) {
                    cell.setMinHeight(ui.dp(48));          // every cell can be tapped
                    if (r < hidden.length && c < hidden[r].length && hidden[r][c]) {
                        cell.setTextIsSelectable(false);
                        String shown = text;                  // plain: the key part's colour would show through
                        final int rr = r, cc = c;
                        style(ui, cell, shown, states[r][c]);
                        cell.setClickable(true);
                        cell.setFocusable(true);
                        cell.setOnClickListener(v -> {
                            states[rr][cc] = TableQuiz.tap(states[rr][cc]);
                            style(ui, cell, shown, states[rr][cc]);
                            describe(a, rowsOf, rr, cells[rr], hidden, states);
                            if (changed != null) changed.run();
                        });
                    }
                }
                // widths: the text on one line and its longest word, measured with the cell's own size and typeface
                int pad = cell.getPaddingLeft() + cell.getPaddingRight() + ui.dp(4);
                natural[c] = Math.max(natural[c], (int) Math.ceil(cell.getPaint().measureText(text)) + pad);
                for (String w : text.split("\\s+"))
                    word[c] = Math.max(word[c], (int) Math.ceil(cell.getPaint().measureText(w)) + pad);
            }
        }
        for (int r = 1; r < rows; r++) describe(a, rowsOf, r, cells[r], hidden, states);
        int room = a.getResources().getDisplayMetrics().widthPixels - 2 * ui.sidePadding(640, 16) - ui.dp(inCard ? 52 : 12);
        int[] width = LessonCards.tableWidths(natural, word, Math.max(ui.dp(120), room));
        // row heights: the tallest cell of the row at its column's width (a wrapped first-column cell), so the
        // fixed column and the scrolling ones stay in line
        int[] height = new int[rows];
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) {
                cells[r][c].measure(View.MeasureSpec.makeMeasureSpec(width[c], View.MeasureSpec.EXACTLY), unspecified);
                height[r] = Math.max(height[r], cells[r][c].getMeasuredHeight());
            }
        LinearLayout outer = new LinearLayout(a);
        outer.setBackground(ui.round(inCard ? ui.bg : ui.surface, 16));
        outer.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        LinearLayout first = new LinearLayout(a);
        first.setOrientation(LinearLayout.VERTICAL);
        LinearLayout rest = new LinearLayout(a);
        rest.setOrientation(LinearLayout.VERTICAL);
        int sepH = Math.max(1, ui.dp(1) / 2);
        for (int r = 0; r < rows; r++) {
            LinearLayout left = new LinearLayout(a);
            LinearLayout right = new LinearLayout(a);
            if (r == 0) {
                left.setBackgroundColor(ui.accentSoft);
                right.setBackgroundColor(ui.accentSoft);
            }
            left.addView(cells[r][0], new LinearLayout.LayoutParams(width[0], height[r]));
            for (int c = 1; c < cols; c++) right.addView(cells[r][c], new LinearLayout.LayoutParams(width[c], height[r]));
            first.addView(left);
            rest.addView(right);
            if (r > 0 && r < rows - 1) {
                View s1 = new View(a), s2 = new View(a);
                s1.setBackgroundColor(ui.line);
                s2.setBackgroundColor(ui.line);
                first.addView(s1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, sepH));
                rest.addView(s2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, sepH));
            }
        }
        outer.addView(first, new LinearLayout.LayoutParams(width[0], ViewGroup.LayoutParams.WRAP_CONTENT));
        if (cols > 1) {
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(true);
            hs.addView(rest);
            outer.addView(hs, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (sideways != null) sideways.add(hs);
        }
        outer.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return outer;
    }

    /**
     * The cells of row {@code r} for a screen reader: each with the title of its column and the name of its row, as the
     * first column and the others are read apart ({@link TableQuiz#where}); a test's cells also with their state.
     */
    private static void describe(Activity a, List<String[]> rowsOf, int r, TextView[] cells, boolean[][] hidden, int[][] states) {
        String[] row = rowsOf.get(r);
        for (int c = 0; c < cells.length && c < row.length; c++) {
            if (!TableQuiz.filled(row[c])) continue;
            boolean asked = hidden != null && states != null && r < hidden.length && c < hidden[r].length && hidden[r][c];
            String where = TableQuiz.where(rowsOf, r, c, hidden, states);
            if (!asked && where.isEmpty()) continue;              // a row's own name: read as it is written
            CharSequence said = !asked ? ScreenReader.own(row[c], null) : states[r][c] == TableQuiz.HIDDEN ? a.getString(R.string.cheat_test_hidden)
                    : ScreenReader.with(a, states[r][c] == TableQuiz.KNEW ? R.string.cheat_test_knew_desc : R.string.cheat_test_missed_desc, row[c], null);
            cells[c].setContentDescription(where.isEmpty() ? said : android.text.TextUtils.concat(ScreenReader.own(where, null), ": ", said));
        }
    }

    /** A test cell as it is now: covered (its text kept for the width, not shown), known, or not known. */
    private static void style(Ui ui, TextView cell, String text, int state) {
        if (state == TableQuiz.HIDDEN) {
            cell.setTextColor(android.graphics.Color.TRANSPARENT);
            cell.setBackground(ui.ripple(ui.round(ui.accentSoft, 8), 8));
        } else {
            boolean knew = state == TableQuiz.KNEW;
            cell.setTextColor(knew ? GrammarViews.green(ui) : ui.danger);
            cell.setBackground(ui.ripple(ui.round(knew ? GrammarViews.greenSoft(ui) : GrammarViews.redSoft(ui), 8), 8));
        }
        cell.setText(text);
    }
}
