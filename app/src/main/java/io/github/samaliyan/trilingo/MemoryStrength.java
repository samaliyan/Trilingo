package io.github.samaliyan.trilingo;

import java.util.Collection;

/**
 * How well the reviewed words are kept, for Progress: remembered well (the memory lasts three weeks or more,
 * FSRS stability ≥ 21 days), fragile (under a week, or just forgotten), and hard words rescued this week (words
 * forgotten at least {@link #RESCUE_LAPSES} times, answered right in the last seven days). Pure Java.
 */
final class MemoryStrength {
    /** Days of stability from which a word counts as remembered well (as "learned" on Progress). */
    static final double WELL = 21;
    /** Under this many days of stability a word is fragile. */
    static final double FRAGILE = 7;
    /** A word forgotten this often counts as hard. */
    static final int RESCUE_LAPSES = 2;

    final int well, fragile, rescued;

    private MemoryStrength(int well, int fragile, int rescued) {
        this.well = well;
        this.fragile = fragile;
        this.rescued = rescued;
    }

    /** The counts over {@code cards} (cards never reviewed are left out) at {@code now}. */
    static MemoryStrength of(Collection<Notebook.Card> cards, long now) {
        int well = 0, fragile = 0, rescued = 0;
        long weekAgo = now - 7 * Notebook.DAY;
        for (Notebook.Card c : cards) {
            if (c.reps == 0) continue;
            // a card of an older version has no stability yet: its interval stands for it (as Notebook.migrate)
            double s = c.stability > 0 ? c.stability : Math.max(0, c.interval);
            boolean forgotten = c.interval <= 0;          // last answered "Again"
            if (!forgotten && s >= WELL) well++;
            else if (forgotten || s < FRAGILE) fragile++;
            if (c.lapses >= RESCUE_LAPSES && !forgotten && c.last >= weekAgo && c.last <= now) rescued++;
        }
        return new MemoryStrength(well, fragile, rescued);
    }
}
