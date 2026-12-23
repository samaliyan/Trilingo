package io.github.samaliyan.trilingo;

import java.util.Collection;

/**
 * The course of the download of the offline models ({@link OnDevice}), without ML Kit. While the network does not fit
 * (none, or no Wi-Fi with "Download on Wi-Fi only") the app itself waits and nothing has been asked for: "Use mobile
 * data" and Stop then act on this wait alone, whatever ML Kit does with a request that cannot begin. The models are
 * asked for one after the other, so a change of the switch counts from the next one on; one already asked for goes on
 * as it was asked. Pure Java (tested).
 */
final class ModelDownload {
    /** What the download needs of the phone. */
    interface Phone {
        boolean online();

        /** A Wi-Fi is there that does not count as mobile data. */
        boolean wifi();

        /** Asks for this model and waits until it is here; interrupted when the learner stops. */
        void load(Lang model, boolean onlyWifi) throws Exception;

        /** The learner stopped while this model was on its way: taken back as far as that is possible. */
        void giveUp(Lang model);
    }

    /** The learner stopped it: not a failure. */
    static final class Stopped extends Exception {
        private static final long serialVersionUID = 1L;
    }

    /**
     * What it does now: WAIT_NET and WAIT_WIFI wait here, nothing is asked for yet; PAUSED: a model asked for on Wi-Fi
     * only has lost its Wi-Fi, and goes on when there is one again.
     */
    enum State { WAIT_NET, WAIT_WIFI, LOADING, PAUSED, STOPPING }

    /** How often the network is looked at while waiting. */
    static final long LOOK_MS = 3000;

    private final Phone phone;
    private boolean onlyWifi, askedOnlyWifi, asked, stopped, over;
    /** The model asked for now, and the thread that waits for it. */
    private Lang now;
    private Thread loader;

    ModelDownload(Phone phone, boolean onlyWifi) {
        this.phone = phone;
        this.onlyWifi = onlyWifi;
    }

    /** Downloads these models, on the thread it is called on; null when all are here, else what went wrong. */
    Exception run(Collection<Lang> models) {
        Exception err = null;
        synchronized (this) {
            loader = Thread.currentThread();
        }
        try {
            for (Lang l : models) {
                boolean wifi;
                synchronized (this) {
                    while (!stopped && !fits()) wait(LOOK_MS);
                    if (stopped) throw new Stopped();
                    askedOnlyWifi = wifi = onlyWifi;
                    asked = true;
                    now = l;
                }
                phone.load(l, wifi);
                synchronized (this) {
                    now = null;
                }
            }
        } catch (Exception e) {
            err = e;
        }
        Lang left;
        synchronized (this) {
            over = true;                                    // from here on Stop comes too late: it has ended
            Thread.interrupted();
            left = err != null && stopped ? now : null;
            now = null;
            if (err != null && stopped) err = new Stopped();
        }
        if (left != null) phone.giveUp(left);
        return err;
    }

    private boolean fits() {
        return onlyWifi ? phone.wifi() : phone.online();
    }

    synchronized State state() {
        if (stopped && !over) return State.STOPPING;
        if (now != null) return askedOnlyWifi && !phone.wifi() ? State.PAUSED : State.LOADING;
        return over || fits() ? State.LOADING : phone.online() ? State.WAIT_WIFI : State.WAIT_NET;
    }

    /** Ends it: at once while it waits here, else as soon as the wait for the model has been given up. */
    synchronized void stop() {
        if (over || stopped) return;
        stopped = true;
        notifyAll();
        if (now != null) loader.interrupt();
    }

    /** On Wi-Fi only, or over any network. False: a model already asked for the other way goes on as it was asked. */
    synchronized boolean onWifiOnly(boolean only) {
        onlyWifi = only;
        notifyAll();
        return now == null || askedOnlyWifi == only;
    }

    /** What was asked for last was asked for on Wi-Fi only. */
    synchronized boolean onlyWifi() {
        return asked ? askedOnlyWifi : onlyWifi;
    }

    /** A model has been asked for: it may be on the phone now, or later. */
    synchronized boolean asked() {
        return asked;
    }
}
