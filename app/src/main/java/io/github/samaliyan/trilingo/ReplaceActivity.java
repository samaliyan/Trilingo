package io.github.samaliyan.trilingo;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

/**
 * The small window for text selected in a field of another app (a message being written): each translation has
 * "Replace", which puts it where the selected text is. Unlike the other small window it is in that app's task, as
 * only then Android hands its answer to the app.
 */
public final class ReplaceActivity extends BubbleActivity {
    @Override View replace(Lookup.Result r) {
        if (r.text.isEmpty()) return null;
        Ui ui = Ui.of(this);
        TextView b = ui.line(14, ui.accent, Ui.MEDIUM);
        b.setText(R.string.bubble_replace);
        b.setContentDescription(getString(R.string.bubble_replace_desc, r.lang.label));
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setMinHeight(ui.dp(48));
        b.setPadding(0, 0, ui.dp(16), 0);
        b.setBackground(ui.ripple(null, 12));
        b.setOnClickListener(Ui.once(v -> {
            setResult(RESULT_OK, new Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, r.text));
            finish();
        }));
        return b;
    }
}
