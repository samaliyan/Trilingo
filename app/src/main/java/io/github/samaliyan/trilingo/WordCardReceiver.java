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
        // the saved words are read in the background, the answer saved in the background (see Store.afterLoad)
        WidgetUpdate.run(goAsync(), c, () -> WordWidget.onCardAction(c, it));
    }
}
