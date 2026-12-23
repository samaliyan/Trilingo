package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * The download of the offline models ({@link ModelDownload}): while the network does not fit, the app itself waits and
 * asks for nothing; "Use mobile data", the switch and Stop act on that wait; what is on its way goes on as it was asked.
 */
public class OfflineModelsTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    /** A phone whose networks and whose downloads the test decides. */
    static final class Fake implements ModelDownload.Phone {
        volatile boolean online = true, wifi;
        /** What was asked for, and what was taken back. */
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());
        final List<Lang> back = Collections.synchronizedList(new ArrayList<>());
        final Semaphore began = new Semaphore(0), arrives = new Semaphore(0);
        volatile Exception fails;

        @Override public boolean online() {
            return online;
        }

        @Override public boolean wifi() {
            return online && wifi;
        }

        @Override public void load(Lang l, boolean onlyWifi) throws Exception {
            asked.add(l + (onlyWifi ? " on Wi-Fi" : ""));
            began.release();
            arrives.acquire();
            if (fails != null) throw fails;
        }

        @Override public void giveUp(Lang l) {
            back.add(l);
        }
    }

    static final Exception NOTHING = new Exception("not over");

    /** A download on a thread of its own. */
    static final class Run {
        final Fake phone;
        final ModelDownload d;
        volatile Exception end = NOTHING;
        final Thread t;

        Run(Fake phone, boolean onlyWifi) {
            this.phone = phone;
            d = new ModelDownload(phone, onlyWifi);
            t = new Thread(() -> end = d.run(Arrays.asList(Lang.DE, Lang.FA)));
            t.start();
        }

        /** It stands and waits (not a moment in between). */
        void settled() throws InterruptedException {
            for (int i = 0; i < 1000 && t.getState() != Thread.State.TIMED_WAITING && t.getState() != Thread.State.WAITING; i++) Thread.sleep(2);
        }

        void began(String what) throws InterruptedException {
            eq(true, phone.began.tryAcquire(20, TimeUnit.SECONDS), what);
        }

        Exception end() throws InterruptedException {
            t.join(20_000);
            return end;
        }
    }

    public static void main(String[] args) throws Exception {
        waitsItself();
        mobileData();
        stopWhileWaiting();
        stopOnTheWay();
        stopTooLate();
        switchOnTheWay();
        wifiLost();
        noInternet();
        fails();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void waitsItself() throws Exception {
        Run r = new Run(new Fake(), true);
        r.settled();
        eq(ModelDownload.State.WAIT_WIFI, r.d.state(), "on mobile data, Wi-Fi only");
        eq("[]", r.phone.asked.toString(), "nothing is asked for while it waits");
        eq(false, r.d.asked(), "so no model can arrive");
        r.phone.wifi = true;                               // seen by itself, without a tap
        r.began("begins when Wi-Fi is there");
        eq(ModelDownload.State.LOADING, r.d.state(), "on Wi-Fi");
        r.phone.arrives.release();
        r.began("then the second model");
        r.phone.arrives.release();
        eq(null, r.end(), "both are here");
        eq("[" + Lang.DE + " on Wi-Fi, " + Lang.FA + " on Wi-Fi]", r.phone.asked.toString(), "each asked for once, on Wi-Fi only");
    }

    static void mobileData() throws Exception {
        Run r = new Run(new Fake(), true);
        r.settled();
        eq(true, r.d.onWifiOnly(false), "Use mobile data while it waits: everything follows");
        r.began("begins at once over mobile data");
        eq(ModelDownload.State.LOADING, r.d.state(), "loading over mobile data");
        r.phone.arrives.release(2);
        eq(null, r.end(), "both are here");
        eq("[" + Lang.DE + ", " + Lang.FA + "]", r.phone.asked.toString(), "asked for over any network, and never before on Wi-Fi only");
    }

    static void stopWhileWaiting() throws Exception {
        Run r = new Run(new Fake(), true);
        r.settled();
        r.d.stop();
        eq(true, r.end() instanceof ModelDownload.Stopped, "stopped, not failed");
        eq("[][]", "" + r.phone.asked + r.phone.back, "nothing asked for, nothing to take back");
        eq(false, r.d.asked(), "nothing can arrive after it");
        // stopped before its thread began
        Fake p = new Fake();
        p.wifi = true;
        ModelDownload d = new ModelDownload(p, true);
        d.stop();
        eq(ModelDownload.State.STOPPING, d.state(), "stopped before it began");
        eq(true, d.run(Arrays.asList(Lang.DE)) instanceof ModelDownload.Stopped, "it does not begin");
        eq("[]", p.asked.toString(), "and asks for nothing");
    }

    static void stopOnTheWay() throws Exception {
        Run r = new Run(new Fake(), false);
        r.began("the first model");
        r.phone.arrives.release();
        r.began("the second model");
        r.settled();
        r.d.stop();
        eq(true, r.end() instanceof ModelDownload.Stopped, "stopped on the way");
        eq("[" + Lang.FA + "]", r.phone.back.toString(), "only the model on its way is taken back");
        eq(true, r.d.asked(), "one may be on the phone");
    }

    /** Stop tapped just as the last model arrived: it is finished, not stopped and not failed. */
    static void stopTooLate() throws Exception {
        Fake p = new Fake();
        ModelDownload[] d = new ModelDownload[1];
        d[0] = new ModelDownload(new ModelDownload.Phone() {
            @Override public boolean online() {
                return true;
            }

            @Override public boolean wifi() {
                return true;
            }

            @Override public void load(Lang l, boolean onlyWifi) {
                if (l == Lang.FA) d[0].stop();             // it has arrived, and the wait for it is ending
            }

            @Override public void giveUp(Lang l) {
                p.back.add(l);
            }
        }, true);
        eq(null, d[0].run(Arrays.asList(Lang.DE, Lang.FA)), "all models are here");
        eq("[]", p.back.toString(), "none is thrown away");
        eq(false, Thread.interrupted(), "the check of the models after it is not disturbed");
        d[0].stop();
        eq(false, Thread.interrupted(), "Stop after the end does nothing");
    }

    static void switchOnTheWay() throws Exception {
        Run r = new Run(new Fake(), false);
        r.began("over mobile data");
        eq(false, r.d.onWifiOnly(true), "Wi-Fi only switched on: the model on its way cannot follow");
        r.phone.arrives.release();
        for (int i = 0; i < 1000 && r.d.state() != ModelDownload.State.WAIT_WIFI; i++) Thread.sleep(2);
        eq(ModelDownload.State.WAIT_WIFI, r.d.state(), "the next one waits for Wi-Fi");
        eq(1, r.phone.asked.size(), "and is not asked for");
        r.phone.wifi = true;
        r.d.onWifiOnly(true);                              // looked at once
        r.began("on Wi-Fi it is");
        eq(false, r.d.onWifiOnly(false), "switched off again: this one was asked for on Wi-Fi only");
        eq(true, r.d.onlyWifi(), "which the message about a failure goes by");
        r.phone.arrives.release();
        eq(null, r.end(), "both are here");
        eq("[" + Lang.DE + ", " + Lang.FA + " on Wi-Fi]", r.phone.asked.toString(), "each as the switch stood");
    }

    static void wifiLost() throws Exception {
        Fake p = new Fake();
        p.wifi = true;
        Run r = new Run(p, true);
        r.began("on Wi-Fi");
        p.wifi = false;
        eq(ModelDownload.State.PAUSED, r.d.state(), "Wi-Fi is gone on the way: not said to be downloading");
        p.arrives.release();
        for (int i = 0; i < 1000 && r.d.state() != ModelDownload.State.WAIT_WIFI; i++) Thread.sleep(2);
        eq(ModelDownload.State.WAIT_WIFI, r.d.state(), "the next one waits here, where mobile data can be chosen");
        r.d.stop();
        eq(true, r.end() instanceof ModelDownload.Stopped, "stopped between two models");
        eq("[]", p.back.toString(), "the one that is here stays");
    }

    static void noInternet() throws Exception {
        for (boolean only : new boolean[]{false, true}) {
            Fake p = new Fake();
            p.online = false;
            Run r = new Run(p, only);
            r.settled();
            eq(ModelDownload.State.WAIT_NET, r.d.state(), "no internet at all is not called waiting for Wi-Fi");
            eq("[]", p.asked.toString(), "nothing is asked for without internet");
            p.online = true;
            if (only) eq(ModelDownload.State.WAIT_WIFI, r.d.state(), "back on mobile data");
            else r.began("begins when the internet is back");
            r.d.stop();
            eq(true, r.end() instanceof ModelDownload.Stopped, "stopped");
        }
    }

    static void fails() throws Exception {
        Fake p = new Fake();
        p.fails = new java.io.IOException("403");
        Run r = new Run(p, false);
        r.began("asked for");
        p.arrives.release();
        eq(p.fails, r.end(), "the error is told, not taken for a stop");
        eq("[]", p.back.toString(), "nothing taken back: it can be asked for again");
        eq(1, p.asked.size(), "the second model is not asked for after a failure");
    }
}
