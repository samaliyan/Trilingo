package io.github.samaliyan.trilingo;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Translation on the phone, without internet (Google ML Kit), used only when neither service answers.
 *
 * Nothing is downloaded unless the user asks in Settings. ML Kit translates through English, so every lookup
 * (German, English or Persian, into the other two) needs both the German and the Persian model, about 30 MB
 * each; English needs none. The models come from Google's servers once and are then kept on the phone.
 *
 * Its translations are plainer than the services' (one translation, no meanings), so a lookup made here is
 * marked "translated on the phone" and asked again from the service when the phone is back online; a longer text only when
 * the learner asks for it ({@link OnPhone}).
 */
final class OnDevice {
    static final String SERVICE = OnPhone.SERVICE;
    /** The languages that have a model (English is built into every model). */
    static final Lang[] MODELS = {Lang.DE, Lang.FA};
    /** Rough size of one model, for the Settings text. */
    static final int MB_EACH = 30;

    private OnDevice() {}

    /** ML Kit started before any call to it (the app does not start it when the process starts). */
    private static void start() {
        android.content.Context c = TrilingoApp.context();
        if (c != null) MlKitStart.ensure(c);
    }

    /** Languages whose model is on the phone; null until first asked (see {@link #refresh}). */
    private static volatile Set<Lang> have;
    /** The download running or waiting now (Settings says how it stands), null when none does. */
    private static volatile ModelDownload running;

    static boolean downloading() {
        return running != null;
    }

    /** How the download stands, null when none runs. */
    static ModelDownload.State state() {
        ModelDownload d = running;
        return d == null ? null : d.state();
    }

    /** Stops the download running or waiting now. */
    static void stop() {
        ModelDownload d = running;
        if (d != null) d.stop();
    }

    /** The download goes on over any network, or on Wi-Fi only; false when what is on its way now keeps to what it was asked for with. */
    static boolean changeNetwork(boolean onlyWifi) {
        ModelDownload d = running;
        return d == null || d.onWifiOnly(onlyWifi);
    }

    private static android.net.ConnectivityManager net(android.content.Context c) {
        return (android.net.ConnectivityManager) c.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
    }

    private static boolean online(android.content.Context c) {
        android.net.ConnectivityManager cm = net(c);
        return cm == null || cm.getActiveNetwork() != null;
    }

    /** A Wi-Fi that does not count as mobile data is in use, also under a VPN (which may count as metered by itself). */
    @SuppressWarnings("deprecation")                        // getAllNetworks: what is under a VPN, asked once
    private static boolean wifi(android.content.Context c) {
        android.net.ConnectivityManager cm = net(c);
        if (cm == null) return true;
        android.net.Network used = cm.getActiveNetwork();
        android.net.NetworkCapabilities n = used == null ? null : cm.getNetworkCapabilities(used);
        if (n == null) return false;
        if (freeWifi(n)) return true;
        if (n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))
            for (android.net.Network x : cm.getAllNetworks()) if (freeWifi(cm.getNetworkCapabilities(x))) return true;
        return false;
    }

    private static boolean freeWifi(android.net.NetworkCapabilities n) {
        return n != null && n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                && n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }

    private static final Map<String, Translator> OPEN = new HashMap<>();

    /** Every model needed is on the phone: lookups can be translated offline. */
    static boolean ready() {
        Set<Lang> h = have;
        // asked again after a minute when ML Kit did not answer (Play services slow to start)
        if (h == null && android.os.SystemClock.elapsedRealtime() - failedAt > RETRY_MS) h = refreshNow();
        return h != null && h.containsAll(java.util.Arrays.asList(MODELS));
    }

    /**
     * Known state without asking ML Kit (for the Settings text); null when not asked yet. When ML Kit did not
     * answer, none (Settings then offers the download, which also tells which models are there).
     */
    static Set<Lang> known() {
        Set<Lang> h = have;
        return h == null && failedAt != -RETRY_MS ? EnumSet.noneOf(Lang.class) : h;
    }

    private static final long RETRY_MS = 60_000;
    /** When ML Kit last did not answer (elapsed time). */
    private static volatile long failedAt = -RETRY_MS;

    /** Asks ML Kit which models are on the phone; blocks (a background thread only). */
    static Set<Lang> refreshNow() {
        return refreshNow(false);
    }

    /**
     * As above. Not {@code force}d: when no model can be there (none downloaded, see {@link ModelState}), none,
     * without starting ML Kit, which sends usage figures to Google: the main screen asks at every start, also
     * for users who never use offline translation or Scan text. The download and the delete always ask.
     */
    private static Set<Lang> refreshNow(boolean force) {
        android.content.Context c = TrilingoApp.context();
        if (!force && c != null && !ModelState.mustAsk(stored(c))) {
            Set<Lang> none = EnumSet.noneOf(Lang.class);
            have = none;
            return none;
        }
        try {
            start();
            Set<TranslateRemoteModel> ms = Tasks.await(RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class), 5, TimeUnit.SECONDS);
            Set<Lang> out = EnumSet.noneOf(Lang.class);
            if (ms != null) for (TranslateRemoteModel m : ms) {
                Lang l = Lang.of(m.getLanguage());
                if (l != null && l != Lang.EN) out.add(l);
            }
            have = out;
            if (c != null) remember(c, ModelState.after(out.size()));
            return out;
        } catch (Exception | LinkageError e) {
            // ML Kit did not answer: not asked again for a minute (a lookup does not wait each time)
            failedAt = android.os.SystemClock.elapsedRealtime();
            return null;
        }
    }

    private static final String PREFS = "on_device", K_MODELS = "models";

    /** What is remembered of the models (see {@link ModelState}). */
    private static int stored(android.content.Context c) {
        return c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt(K_MODELS, ModelState.UNKNOWN);
    }

    private static void remember(android.content.Context c, int state) {
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putInt(K_MODELS, state).apply();
    }

    /** As above, then {@code done} on the main thread. */
    static void refresh(Runnable done) {
        Net.POOL.execute(() -> {
            refreshNow();
            if (done != null) Net.MAIN.post(done);
        });
    }

    interface Done {
        void on(boolean ok, Exception e);
    }

    /** Why a download failed, for the message (see {@link #why}). */
    static final int WHY_BLOCKED = 1, WHY_NETWORK = 2, WHY_WAITED = 3, WHY_SPACE = 4, WHY_OTHER = 5;

    /** Sorts a failed download's error: refused by Google's servers, no connection, waited too long, no space. */
    static int why(Throwable e, boolean wifiOnly) {
        StringBuilder all = new StringBuilder();
        for (Throwable t = e; t != null && all.length() < 4000; t = t.getCause() == t ? null : t.getCause())
            all.append(t.getClass().getName()).append(' ').append(t.getMessage()).append('\n');
        String m = all.toString().toLowerCase(java.util.Locale.ROOT);
        if (m.contains(" 403") || m.contains("forbidden") || m.contains("country") || m.contains("region")) return WHY_BLOCKED;
        if (m.contains("space") || m.contains("enospc")) return WHY_SPACE;
        if (e instanceof java.util.concurrent.TimeoutException) return wifiOnly ? WHY_WAITED : WHY_NETWORK;
        if (Engine.isUnreachable(e) || m.contains("network") || m.contains("unable to resolve") || m.contains("timeout")
                || m.contains("timed out") || m.contains("connect")) return WHY_NETWORK;
        return WHY_OTHER;
    }

    /** The error in one short technical line (shown small under the message, to tell the developer). */
    static String detail(Throwable e) {
        if (e == null) return "";
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String d = root.getClass().getSimpleName() + (root.getMessage() == null ? "" : ": " + root.getMessage());
        if (root != e && e.getMessage() != null) d = e.getClass().getSimpleName() + ": " + e.getMessage() + " / " + d;
        return d.length() > 300 ? d.substring(0, 300) + "…" : d;
    }

    interface Loaded {
        /** {@code onlyWifi}: it was asked for on Wi-Fi only. */
        void on(boolean ok, Exception e, boolean onlyWifi);
    }

    /** Downloads every model that is missing, once the network fits ({@link ModelDownload}); {@code done} on the main thread. */
    static void download(android.content.Context c, boolean onlyWifi, Loaded done) {
        if (running != null) return;
        final android.content.Context app = c.getApplicationContext();
        final ModelDownload d = new ModelDownload(new ModelDownload.Phone() {
            @Override public boolean online() {
                return OnDevice.online(app);
            }

            @Override public boolean wifi() {
                return OnDevice.wifi(app);
            }

            @Override public void load(Lang l, boolean wifi) throws Exception {
                // from now on the model may be on the phone: asked again at the next start, also when the
                // app is closed during the download
                remember(app, ModelState.SOME);
                OnDevice.load(l, wifi);
            }

            @Override public void giveUp(Lang l) {
                OnDevice.giveUp(l);
            }
        }, onlyWifi);
        running = d;
        // its own thread: up to half an hour for a model, not on the few shared ones (pictures, lookups)
        new Thread(() -> {
            Set<Lang> h = refreshNow(true);
            List<Lang> missing = new ArrayList<>();
            for (Lang l : MODELS) if (h == null || !h.contains(l)) missing.add(l);
            final Exception x = d.run(missing);
            refreshNow(true);
            // asked for and not finished (too slow, stopped): ML Kit may still bring it later
            if (x != null && d.asked()) remember(app, ModelState.SOME);
            Net.MAIN.post(() -> {
                running = null;
                done.on(x == null && ready(), x, d.onlyWifi());
            });
        }, "offline-models").start();
    }

    /** One request for a model, until it is here. */
    private static void load(Lang l, boolean onlyWifi) throws Exception {
        try {
            start();
            DownloadConditions.Builder b = new DownloadConditions.Builder();
            if (onlyWifi) b.requireWifi();
            // ~30 MB over a slow line: up to half an hour before it counts as failed
            Tasks.await(RemoteModelManager.getInstance().download(model(l), b.build()), 30, TimeUnit.MINUTES);
        } catch (LinkageError e) {
            throw new IOException(e);
        }
    }

    /** Takes back the request for a model that is not here; one that has arrived meanwhile stays. */
    private static void giveUp(Lang l) {
        Set<Lang> h = refreshNow(true);
        if (h != null && !h.contains(l)) try {
            Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model(l)), 20, TimeUnit.SECONDS);
        } catch (Exception | LinkageError e) {
            // it may still arrive (the page says so before Stop)
        }
    }

    /** Removes the models (frees the space); {@code done} on the main thread. */
    static void delete(Done done) {
        Net.POOL.execute(() -> {
            Exception err = null;
            synchronized (OPEN) {
                for (Translator t : OPEN.values()) t.close();
                OPEN.clear();
            }
            try {
                start();
                for (Lang l : MODELS) Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model(l)), 20, TimeUnit.SECONDS);
            } catch (Exception | LinkageError e) {
                err = e instanceof Exception ? (Exception) e : new IOException(e);
            }
            refreshNow(true);
            final Exception x = err;
            Net.MAIN.post(() -> done.on(x == null, x));
        });
    }

    private static TranslateRemoteModel model(Lang l) {
        return new TranslateRemoteModel.Builder(l.code).build();
    }

    private static Translator translator(Lang from, Lang to) {
        String k = from.code + ">" + to.code;
        synchronized (OPEN) {
            Translator t = OPEN.get(k);
            if (t == null) {
                start();
                t = Translation.getClient(new TranslatorOptions.Builder()
                        .setSourceLanguage(from.code).setTargetLanguage(to.code).build());
                OPEN.put(k, t);
            }
            return t;
        }
    }

    /**
     * The text translated into the other two languages on the phone. Blocks (a background thread only);
     * an IOException when the models are missing or ML Kit fails.
     */
    static Lookup translate(String q, Lang src, long now) throws IOException {
        if (!ready()) throw new IOException("no offline models");
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : src.targets()) {
            // (line by line: a list or an address keeps its lines)
            StringBuilder all = new StringBuilder();
            for (String line : q.split("\n", -1)) {
                if (all.length() > 0) all.append('\n');
                if (!Text.hasLetter(line)) {
                    all.append(line.trim());
                    continue;
                }
                String out;
                try {
                    out = Tasks.await(translator(src, t).translate(line.trim()), 8, TimeUnit.SECONDS);
                } catch (Exception | LinkageError e) {
                    throw new IOException("offline translation failed", e);
                }
                if (out == null || out.trim().isEmpty()) throw new IOException("empty answer");
                all.append(out.trim());
            }
            if (all.toString().trim().isEmpty()) throw new IOException("empty answer");
            rs.add(new Lookup.Result(t, all.toString(), new ArrayList<>()));
        }
        return new Lookup(Text.clean(q), src, rs, SERVICE, now);
    }

    /** A longer text translated here: not sent to a service unless the learner asks for it. */
    static boolean staysHere(Lookup l) {
        return OnPhone.staysHere(l);
    }
}
