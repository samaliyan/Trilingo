package io.github.samaliyan.trilingo;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The buttons of the Word card widget (Show, Again, Got it, Next). Not exported: only the app's own
 * PendingIntents reach it, so no other app can answer the user's cards.
 */
public final class WordCardReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent it) {
        WordWidget.onCardAction(c, it);
        // the answer is saved in the background (FileStore): the receiver stays alive until it is on the disk,
        // as Android may end the process as soon as onReceive returns
        final PendingResult done = goAsync();
        new Thread(() -> {
            try {
                FileStore.flush(8000);
            } finally {
                done.finish();
            }
        }, "card-save").start();
    }
}
