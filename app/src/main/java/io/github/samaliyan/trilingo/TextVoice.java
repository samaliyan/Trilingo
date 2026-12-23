package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.widget.ImageButton;

import java.util.List;

/** Reads a text aloud sentence by sentence; the speaker that was tapped turns into a stop button meanwhile. */
final class TextVoice {
    private final Activity activity;
    private final Ui ui;
    /** The speaker whose text is being read, or null. */
    ImageButton speaking;

    TextVoice(Activity activity, Ui ui) {
        this.activity = activity;
        this.ui = ui;
    }

    /** A second tap on the same speaker, or on another one, stops it. */
    void say(ImageButton b, String text, Lang l) {
        if (speaking == b) {
            Speech.stop();                       // onDone below turns the button back
            return;
        }
        List<String> lines = ScanFlow.sentences(text, l);
        if (lines.isEmpty()) return;
        Speech.stop();
        CharSequence name = b.getContentDescription();
        speaking = b;
        Drawable icon = b.getDrawable();
        look(b, Icons.of(Icons.Kind.PAUSE, ui.accent), activity.getString(R.string.stop));
        Speech.speakAll(activity, lines, l, 1f, new Speech.Progress() {
            @Override public void onLine(int index) { }

            @Override public void onDone(boolean finished) {
                if (speaking == b) speaking = null;
                look(b, icon, name);
            }
        });
    }

    private static void look(ImageButton b, Drawable icon, CharSequence description) {
        b.setImageDrawable(icon);
        b.setContentDescription(description);
        b.setTooltipText(description);
    }
}
