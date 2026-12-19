package io.github.samaliyan.trilingo;

import android.content.Context;
import android.content.Intent;

/**
 * Small links between screens: what an intent asks another screen to do, and the language the learner is
 * learning (in one place, so the learning profile can take its place).
 */
final class Links {
    /**
     * Int extra for {@link LearnActivity}: start a drill right away instead of the plan. -1 ({@link #DRILL_WEAK}):
     * the weak words (words with mistakes) of the learning language, as "Weak words" does; a skill of
     * {@link Course} (ARTICLE, FORM, SPEAKING) drills that skill.
     */
    static final String EXTRA_DRILL = LearnActivity.EXTRA_DRILL;
    static final int DRILL_WEAK = -1;

    private Links() {
    }

    /** The language being learned (German or English). The learning profile. */
    static Lang learning(Context c) {
        return new Store(c).learning();
    }

    /**
     * Makes the intent of a screen open to other apps safe to read. Another app can put an object of a class
     * this app does not have in the extras: reading any extra then throws. Such an intent is taken as empty.
     */
    static Intent safe(Intent it) {
        if (it == null) return new Intent();
        try {
            android.os.Bundle b = it.getExtras();
            if (b != null) b.size();        // unpacks every extra now
            return it;
        } catch (RuntimeException e) {
            return new Intent();
        }
    }

    /** As {@link #safe(Intent)}, for the intent the screen was started with. */
    static void safe(android.app.Activity a) {
        Intent it = a.getIntent();
        Intent s = safe(it);
        if (s != it) a.setIntent(s);
    }

    /** Opens Learn on the drill of the weak words. */
    static Intent drillWeakWords(Context c) {
        return new Intent(c, LearnActivity.class).putExtra(EXTRA_DRILL, DRILL_WEAK);
    }
}
