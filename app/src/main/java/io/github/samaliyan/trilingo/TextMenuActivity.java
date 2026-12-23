package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * "Trilingo" in another app's text menu and share sheet. A word, a sentence or a few open the small window over
 * that app (as Google Translate's tap-to-translate does), so the reader stays where they were; a shared link
 * opens in the Reader; a text longer than one lookup takes opens the app, which translates its start and offers
 * the whole text in the Reader. Shows nothing itself.
 */
public final class TextMenuActivity extends Activity {

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        try {
            route(getIntent());
        } catch (RuntimeException e) {
            // a malformed intent from another app: nothing to show
        }
        finish();
    }

    private void route(Intent in) {
        if (in == null) return;
        CharSequence cs = Intent.ACTION_PROCESS_TEXT.equals(in.getAction()) ? in.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
                : Intent.ACTION_SEND.equals(in.getAction()) ? in.getCharSequenceExtra(Intent.EXTRA_TEXT) : null;
        if (cs == null || Text.collapse(cs.toString()).isEmpty()) {
            // nothing to read (a file shared, an empty selection): the app opens, as it was left (as its own
            // task, with its tabs: the app itself, not a screen inside the other app)
            startActivity(DoorActivity.intent(this, WayIn.APP));
            return;
        }
        String text = cs.toString();
        // in the task of the app the text came from (no NEW_TASK): Back returns there, and a lesson or review
        // open in Trilingo is not touched
        switch (Text.menuKind(text)) {
            case Text.MENU_LINK:
                startActivity(new Intent(this, ReaderActivity.class).setAction(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, Text.menuLink(text)));
                return;
            case Text.MENU_SHORT:
                // selected in a field one can write in (a message): the window in that app's own task, so that it can
                // hand the translation back ("Replace")
                if (Intent.ACTION_PROCESS_TEXT.equals(in.getAction()) && getCallingActivity() != null
                        && !in.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)) {
                    startActivity(new Intent(this, ReplaceActivity.class).putExtra(BubbleActivity.EXTRA_WORD, text)
                            .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT));
                    return;
                }
                // the small window is a task of its own (singleTask): it opens over the app the text came from
                startActivity(new Intent(this, BubbleActivity.class).putExtra(BubbleActivity.EXTRA_WORD, text)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
                return;
            default:
                // as the text menu and Share opened the app before (the text as it came, its lines too)
                Intent it = new Intent(this, MainActivity.class).setAction(in.getAction()).setType("text/plain");
                if (Intent.ACTION_PROCESS_TEXT.equals(in.getAction())) it.putExtra(Intent.EXTRA_PROCESS_TEXT, text);
                else it.putExtra(Intent.EXTRA_TEXT, text);
                // shared: a task of its own, as Share makes one, and it stays told apart from the app's (the address): the
                // app icon does not find it in the app's place, its tabs open in the app (see TabBar.open)
                int flags = WayIn.textFlags(in.getFlags());
                if (flags != 0) it.setDataAndType(android.net.Uri.parse("trilingo:shared/" + System.currentTimeMillis()), "text/plain").addFlags(flags);
                startActivity(it);
        }
    }
}
