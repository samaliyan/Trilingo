package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.speech.RecognizerIntent;
import java.util.ArrayList;

/** What the phone's speech recognition gave back, or why it gave nothing, told in one line. */
final class Heard {
    private Heard() {
    }

    /** The guesses, the best first; null when there are none. Then the reason is shown, unless the learner closed it. */
    static ArrayList<String> of(Activity a, int result, Intent data) {
        if (result == Activity.RESULT_CANCELED) return null;
        ArrayList<String> got = new ArrayList<>(), all = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (all != null) for (String s : all) if (s != null && !s.trim().isEmpty()) got.add(s);
        if (result == Activity.RESULT_OK && !got.isEmpty()) return got;
        int why = result == RecognizerIntent.RESULT_NETWORK_ERROR ? R.string.heard_no_network
                : result == RecognizerIntent.RESULT_SERVER_ERROR || result == RecognizerIntent.RESULT_CLIENT_ERROR ? R.string.heard_no_server
                : result == RecognizerIntent.RESULT_AUDIO_ERROR ? R.string.heard_no_audio : R.string.shadow_nothing;
        android.widget.Toast.makeText(a, why, android.widget.Toast.LENGTH_LONG).show();
        return null;
    }
}
