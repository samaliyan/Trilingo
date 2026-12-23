package io.github.samaliyan.trilingo;

/**
 * Whether a text being read aloud goes on when its screen is left. The screen stays on while a voice reads, but the
 * learner may switch it off and only listen: then the voice reads on to its end. It stops, as always, when the learner
 * goes to another screen or app, also when that happens after the dark (unlocked, and another app is in front). Pure Java.
 * <p>
 * This needs no service and no permission: the sentences wait in the phone's own voice engine, and an app that was in
 * front when the screen went dark is not put to sleep at once. Android does not promise it, though: a phone that saves
 * power very strictly may cut a long text short; it then goes on from that sentence with ▶.
 */
final class ReadOn {
    /** How long the phone is in use without this screen in front before the voice stops: it may just be coming back. */
    static final long BACK_MS = 1_000;

    private boolean dark;
    /** Since when the phone is in use again without this screen in front (-1: it is not). */
    private long since = -1;

    /** The screen is left (onPause): whether the voice stops now. {@code split}: beside another app, both in sight. */
    boolean stops(boolean finishing, boolean split, boolean screenOn) {
        dark = !finishing && !screenOn;
        since = -1;
        return !dark && (finishing || !split);
    }

    /**
     * A new sentence begins: whether the voice stops here, as the phone is in use again and this screen is not in front.
     * Just unlocked, this screen may be a moment from being in front: then the voice goes on, {@link #unsure}, and the
     * screen asks once more after {@link #BACK_MS}. {@code now}: in ms.
     */
    boolean stopsAt(boolean screenOn, boolean locked, long now) {
        if (!dark || !screenOn || locked) since = -1;
        else if (since < 0) since = now;
        return since >= 0 && now - since >= BACK_MS;
    }

    /** Asked again after {@link #BACK_MS}. */
    boolean unsure() {
        return since >= 0;
    }

    /** The screen is in front again. */
    void back() {
        dark = false;
        since = -1;
    }
}
