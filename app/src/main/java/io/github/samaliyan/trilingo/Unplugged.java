package io.github.samaliyan.trilingo;

/**
 * Earphones pulled out, or their Bluetooth gone, while the app reads aloud: the voice stops instead of going on through the
 * loudspeaker (a story listened to on a bus with the screen off). Android tells it only to an app that listens for it;
 * this one listens as long as something is said, and not a moment longer. Screen thread only. Pure Java.
 */
final class Unplugged {
    /** The phone's side: asks to be told, or not any more. */
    interface Phone {
        /** False when the phone refuses: then nothing is told, and the voice goes on as before. */
        boolean listen();

        void leave();
    }

    private final Phone phone;
    private boolean on;

    Unplugged(Phone phone) {
        this.phone = phone;
    }

    /** Something is said from now on (again and again while it goes on: asked for once). */
    void begins() {
        if (!on) on = phone.listen();
    }

    /** Nothing is said any more. */
    void ends() {
        if (!on) return;
        on = false;
        phone.leave();
    }

    /** The phone tells it; {@code stop} ends the voice, unless it ended meanwhile. */
    void pulledOut(Runnable stop) {
        if (on) stop.run();
    }
}
