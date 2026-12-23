package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;

/**
 * A star that is on, tapped, when the word's card has more than the meaning looked up (another one, or text of the
 * learner): what to take off, this meaning, the whole word, or nothing.
 */
final class StarQuestion {
    private StarQuestion() {}

    /**
     * Shows the question; closes with the screen. {@code meaning} null: the meaning cannot be taken off alone (it was not
     * the star that wrote it), so only the word is asked about.
     */
    static AlertDialog ask(Activity a, Ui ui, SaveAs as, Runnable meaning, Runnable word) {
        AlertDialog.Builder b = new AlertDialog.Builder(a, ui.dialogTheme()).setNegativeButton(android.R.string.cancel, null)
                .setTitle(a.getString(R.string.star_off_title, MainActivity.named(as)));
        if (meaning == null) {
            b.setMessage(R.string.star_off_more).setPositiveButton(R.string.star_off_word, (d, i) -> word.run());
        } else {
            String[] items = {a.getString(R.string.star_off_meaning, as.persian), a.getString(R.string.star_off_word)};
            b.setItems(items, (d, i) -> (i == 0 ? meaning : word).run());
        }
        AlertDialog ask = b.show();
        Runnable release = FolderPicker.closesWith(a, ask);
        ask.setOnDismissListener(x -> release.run());
        return ask;
    }
}
