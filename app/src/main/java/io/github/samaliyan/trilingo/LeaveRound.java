package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;

/**
 * The one rule for Back in a running round (a lesson, a quiz, a drill): it asks once something would be lost or cut
 * short, that is after the first answer; before that, and after the last one, Back simply leaves.
 */
final class LeaveRound {
    private LeaveRound() { }

    /**
     * @param begun    at least one answer was given and the round is not over
     * @param question what happens to the answers ({@code R.string.round_quit_kept} or {@code R.string.round_quit_lost})
     */
    static void ask(Activity a, Ui ui, boolean begun, int question, Runnable leave) {
        if (!begun) {
            leave.run();
            return;
        }
        new AlertDialog.Builder(a, ui.dialogTheme()).setMessage(question)
                .setPositiveButton(R.string.learn_quit, (d, w) -> leave.run())
                .setNegativeButton(R.string.learn_keep_going, null).show();
    }
}
