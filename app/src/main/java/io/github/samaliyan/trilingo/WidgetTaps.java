package io.github.samaliyan.trilingo;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * Which Word card a widget tap belongs to. Pure Java, so it is tested without a phone.
 *
 * Each tap target of a Word card gets its own address (widget, purpose and, for the buttons, the card's key):
 * Android tells PendingIntents apart by their intent's address, not by their extras, so two widgets (or two
 * cards one after the other) never share one and overwrite each other's word. A tap that arrives for a card
 * that is no longer on view (the second of a quick double tap on "Got it") is then recognised by its key and
 * does not answer the next card, which the user has not seen yet.
 */
final class WidgetTaps {
    private WidgetTaps() {
    }

    /** The address of a Word card's tap: unique per widget, purpose and card ({@code key} may be null). */
    static String address(int widgetId, String purpose, String key) {
        String a = "trilingo-card://" + widgetId + "/" + encode(purpose);
        return key == null ? a : a + "?k=" + encode(key);
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");       // (the Charset form needs Android 13)
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);         // UTF-8 is always there
        }
    }

    /**
     * True when a tap made on the card {@code tapped} may act on the card stored as on view now. A tap without
     * a key (drawn by the version before, until the widget is drawn anew) is taken as before.
     */
    static boolean forCardOnView(String tapped, String stored, boolean tapHasKey) {
        if (!tapHasKey) return true;
        return tapped == null ? stored == null : tapped.equals(stored);
    }
}
