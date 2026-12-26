package io.github.samaliyan.trilingo;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Self-update from GitHub Releases.
 * 1) reads the latest release (its notes end with "code=N", the build number of the APK);
 * 2) if N is newer, says so with a bar on the main screen, or asks when it was looked for in Settings; 3) downloads the
 * APK with a progress dialog and checks it (a download that broke off goes on where it stopped, a finished one is kept);
 * 4) hands it to Android's installer, which always shows its own confirmation.
 * Only HTTPS addresses on github.com / githubusercontent.com are followed. The rules are in {@link UpdateRules}.
 */
final class Updater {
    static final String REPO = "samaliyan/Trilingo";
    static final String REPO_URL = "https://github.com/" + REPO;
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String FILES_URL = REPO_URL + "/releases/latest/download/";
    /** The release's file for this phone; the one for every phone once the release turned out not to have it. */
    private static volatile String file = UpdateRules.file(android.os.Build.SUPPORTED_ABIS);
    /** Same information as the API answer, as a release file (no API rate limit). */
    private static final String INFO_URL = REPO_URL + "/releases/latest/download/update.txt";
    private static final Pattern VERSION = Pattern.compile("(?m)^version=(\\S+)\\s*$");
    private static final String ACTION = "io.github.samaliyan.trilingo.INSTALL_RESULT";
    private static final int MAX_APK = 80 * 1024 * 1024;
    /** The build number: its own line at the end of the release notes (not a "code=" in the text above it). */
    private static final Pattern CODE = Pattern.compile("(?m)^code=(\\d{1,9})\\s*$");
    /** The files in the cache's "update" folder: the download, what is known of it, and the finished one. */
    private static final String PART = "download.tmp", PART_INFO = "download.txt", APK = "Trilingo.apk";
    /** An update downloaded while its screen was turned (and so made anew): installed by the new screen. */
    private static volatile File readyApk;

    private final Activity act;
    private final Ui ui;
    private volatile boolean checking;
    /**
     * One download for the whole app: it goes on when the screen that started it is turned (and so made
     * anew), and ends in the screen shown at that moment ({@link #current}).
     */
    private static volatile Job job;
    /** The thread of the last download: a cancelled one may still be ending, and the next one waits for it. */
    private static volatile Thread worker;
    /** The build asked for last: one that does not run on this phone is not offered by itself again. */
    private static volatile int wanted;

    /** One download. Cancelled, it is no longer {@link #job}, and what it still does is not shown. */
    private static final class Job {
        volatile boolean cancelled;
        /** Closed on Cancel, so it does not wait for its time limit. */
        volatile HttpURLConnection connection;
        volatile Thread thread;
        /** How often the server sent the file from its start although a part of it was there. */
        int anew;

        void go() throws IOException {
            if (cancelled) throw new IOException("cancelled");
        }
    }

    /** The Updater of the screen on view (the last one made and not yet closed). */
    private static volatile Updater current;
    /**
     * The Updater whose screen started the running download (or took it over when that screen was turned). Its
     * screen may still be open under another one that was closed meanwhile (Settings over the main screen):
     * the download then still ends there, and only leaving this screen stops it.
     */
    private static volatile Updater downloader;
    /**
     * How far the running download is, in percent (-1: its size is not known yet). Kept for the whole app: a
     * screen made anew on a turn shows its own progress window from here (the old screen's went with it).
     */
    private static volatile int percent = -1;
    /** The download has ended and its end is on the way to the screen: no progress window is opened any more. */
    private static volatile boolean ended;
    /** This screen's progress window while a download runs (null: none shown here). Main thread only. */
    private AlertDialog progress;
    private ProgressBar progressBar;
    private TextView progressText;
    /** The old downloaded APK is looked at once per process (see {@link #cleanCache}). */
    private static volatile boolean cacheChecked;
    private BroadcastReceiver receiver;
    private volatile int sessionId = -1;
    private volatile String token;
    /** The APK handed to the installer (offered again by the next screen if its question could not be shown). */
    private volatile File installing;
    /**
     * The newest install session of the app: only its answer may take back {@link #readyApk} (an older one
     * given up for a new question answers "aborted" late, and must not cancel the new question).
     */
    private static volatile int latestSession = -1;

    Updater(Activity a, Ui ui) {
        act = a;
        this.ui = ui;
        current = this;
        // the turned screen goes on with the download; another screen of the app opened meanwhile (text shared
        // from another app) does not take it, and gets no progress window it could only close with Cancel
        boolean takesOver = job != null && downloader == null;
        if (takesOver) downloader = this;
        // a download under way (this screen was turned): its progress and its Cancel button are shown again
        if (takesOver) a.getWindow().getDecorView().post(() -> {
            if (job != null && !ended && alive()) showProgress();
        });
        if (!cacheChecked) {
            cacheChecked = true;
            new Thread(this::cleanCache, "update-clean").start();
        }
        offerReady(0);
    }

    /**
     * The screen is on view again (call from onResume): an update whose installer question could not be
     * opened while the app was in the background is asked again now. A short wait first lets the answer to a
     * question that was shown (Cancel in the installer, which brings this screen back) arrive and take it back,
     * so a cancelled question does not come straight back.
     */
    void resume() {
        current = this;                             // the screen on view (one closed over it cleared this)
        if (readyApk != null) offerReady(1000);
        bar();
    }

    /** Installs {@link #readyApk} on this screen after {@code delayMs}, if it is still waiting then. */
    private void offerReady(long delayMs) {
        if (readyApk == null) return;
        act.getWindow().getDecorView().postDelayed(() -> {
            File ready = readyApk;
            if (ready == null || !alive() || current != this) return;
            readyApk = null;
            if (ready.isFile()) install(ready);
        }, delayMs);
    }

    /** A screen of this Updater that is still open. */
    private boolean alive() {
        return !act.isFinishing() && !act.isDestroyed();
    }

    /** The open screen that should finish the download: the one on view, else the one that started it. */
    private static Updater target() {
        Updater u = current;
        if (u != null && u.alive()) return u;
        u = downloader;
        return u != null && u.alive() ? u : null;
    }

    /**
     * Deletes what an earlier update left in the cache: the downloaded APK once it is installed (the version on the phone
     * is the same or newer), and a part of a download that is of no use any more ({@link UpdateRules#keepPart}). Runs in the
     * background.
     */
    private void cleanCache() {
        try {
            Context app = act.getApplicationContext();       // not the screen: it may close meanwhile
            File dir = new File(app.getCacheDir(), "update");
            if (job != null || readyApk != null || !dir.isDirectory()) return;
            File tmp = new File(dir, PART), apk = new File(dir, APK);
            UpdateRules.Part part = part(dir);
            if (tmp.isFile() && job == null
                    && (part == null || !UpdateRules.keepPart(part.code, tmp.lastModified(), versionCode(app), System.currentTimeMillis()))) dropPart(dir);
            if (!apk.isFile()) return;
            if (apkCode(app, apk) <= versionCode(app) && job == null && readyApk == null) {
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
            }
        } catch (RuntimeException ignored) {
            // tried again at the next start
        }
    }

    /** What is known of the part of a download in {@code dir}, or null. */
    private static UpdateRules.Part part(File dir) {
        try {
            return UpdateRules.Part.read(FileStore.read(new File(dir, PART_INFO)));
        } catch (IOException e) {
            return null;
        }
    }

    private static void dropPart(File dir) {
        //noinspection ResultOfMethodCallIgnored
        new File(dir, PART).delete();
        //noinspection ResultOfMethodCallIgnored
        new File(dir, PART_INFO).delete();
    }

    /** The build number of an APK file of this app; 0 when it is none (damaged, or another app's). */
    private static int apkCode(Context app, File apk) {
        PackageInfo pi = app.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
        if (pi == null || !app.getPackageName().equals(pi.packageName)) return 0;
        return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : versionCodeOld(pi);
    }

    int versionCode() {
        return versionCode(act);
    }

    /** The build number of the installed app ({@code c}: the application context on a background thread). */
    static int versionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : versionCodeOld(pi);
        } catch (Exception e) {
            return 0;
        }
    }

    @SuppressWarnings("deprecation")
    private static int versionCodeOld(PackageInfo pi) {
        return pi.versionCode;
    }

    String versionName() {
        try {
            String n = act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
            return n != null ? n : "?";
        } catch (Exception e) {
            return "?";
        }
    }

    // ------------------------------------------------------------------ check

    /** @param silent true when called automatically: no message unless an update exists. */
    void check(final boolean silent) {
        if (job != null) {
            if (!silent) sayRunning();
            return;
        }
        if (checking) return;
        checking = true;
        if (!silent) Toast.makeText(act, R.string.checking, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String body, version;
                long bytes = -1;
                try {
                    JSONObject j = new JSONObject(readText(API, silent ? 8000 : 15000));
                    bytes = assetSize(j);
                    body = j.optString("body", "");
                    version = j.optString("tag_name", "").replaceFirst("^[vV]", "");
                } catch (Exception apiFailed) {
                    // GitHub's API allows 60 requests an hour per network; the release file has no limit.
                    body = readText(INFO_URL, silent ? 8000 : 15000);
                    Matcher vm = VERSION.matcher(body);
                    version = vm.find() ? vm.group(1) : "";
                    body = VERSION.matcher(body).replaceAll("");
                }
                Matcher m = CODE.matcher(body);
                if (!m.find()) {
                    // release notes written by hand, without the build line: the release file has it
                    body = readText(INFO_URL, silent ? 8000 : 15000);
                    Matcher vm = VERSION.matcher(body);
                    if (vm.find()) version = vm.group(1);
                    body = VERSION.matcher(body).replaceAll("");
                    m = CODE.matcher(body);
                    if (!m.find()) throw new java.io.IOException("no build number");
                }
                // the last such line (the build server writes it at the end; the notes above may quote one)
                String last = m.group(1);
                while (m.find()) last = m.group(1);
                int code = Integer.parseInt(last);
                final String notes = CODE.matcher(body).replaceAll("").trim();
                boolean newer = code > versionCode();
                final Offer offer = newer ? new Offer(version, code, notes, bytes > 0 ? bytes : apkSize()) : null;
                ui(() -> {
                    Store store = new Store(act);
                    boolean show = offer != null && UpdateRules.offer(code, store.updateSkipped(), store.updateLater(), store.updateLaterAt(),
                            System.currentTimeMillis());
                    // remembered only when the answer reached an open screen (one turned meanwhile asks again). While a new
                    // version waits for an answer the next look comes sooner: the bar is there again when the app was ended
                    store.setLastUpdateCheck(System.currentTimeMillis() - (silent && show ? 11 * 3_600_000L : 0));
                    if (silent) {
                        waiting = show ? offer : null;
                        bar();
                    } else if (offer != null) {
                        ask(offer);
                    } else {
                        Toast.makeText(act, R.string.up_to_date, Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                if (!silent) ui(() -> Toast.makeText(act, R.string.check_failed, Toast.LENGTH_LONG).show());
            } finally {
                checking = false;
            }
        }, "update-check").start();
    }

    /** A download is under way: said, and its window and its Cancel button are here when its own screen is closed. */
    private void sayRunning() {
        Toast.makeText(act, R.string.update_running, Toast.LENGTH_LONG).show();
        if (downloader == null || !downloader.alive()) downloader = this;
        if (downloader == this && !ended) showProgress();
    }

    /** The size of this phone's APK in GitHub's answer, or -1. */
    private static long assetSize(JSONObject release) {
        org.json.JSONArray a = release.optJSONArray("assets");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null && file.equals(x.optString("name"))) return x.optLong("size", -1);
        }
        return -1;
    }

    /** {@link #open} for this phone's APK; a release without the smaller file gives the one for every phone. */
    private static HttpURLConnection openApk(int timeoutMs, long from, long to, String etag, Job mine) throws IOException {
        try {
            return open(FILES_URL + file, timeoutMs, from, to, etag, mine);
        } catch (Failure e) {
            if (file.equals(UpdateRules.FILE) || !"http 404".equals(e.getMessage())) throw e;
            file = UpdateRules.FILE;
            return open(FILES_URL + file, timeoutMs, from, to, etag, mine);
        }
    }

    /** The size of the APK asked of the file itself (one byte of it), when the API did not answer; -1: not known. */
    private static long apkSize() {
        try {
            HttpURLConnection c = openApk(8000, 0, 0, "", null);
            try {
                long[] r = UpdateRules.range(c.getHeaderField("Content-Range"));
                return r != null ? r[2] : c.getResponseCode() == 200 ? c.getContentLengthLong() : -1;
            } finally {
                c.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    /** A newer version as GitHub tells of it. */
    private static final class Offer {
        final String version, notes;
        final int code;
        /** The size of the download in bytes, or -1. */
        final long bytes;

        Offer(String version, int code, String notes, long bytes) {
            this.version = version;
            this.code = code;
            this.notes = notes;
            this.bytes = bytes;
        }
    }

    // ------------------------------------------------------------------ asking

    /** A newer version found at the start and not answered yet: shown as a bar on the main screen. */
    private static volatile Offer waiting;
    private static final Object BAR = "update-bar";
    /** The version the bar on this screen names. */
    private Offer drawn;

    /**
     * The quiet bar at the top of the main screen while a new version waits: the learner came to look up a word, so no
     * question is put over the search field. A tap asks; the cross is "Later".
     */
    private void bar() {
        if (!(act instanceof MainActivity) || !alive()) return;
        ViewGroup content = act.findViewById(android.R.id.content);
        View first = content == null || content.getChildCount() == 0 ? null : content.getChildAt(0);
        if (!(first instanceof LinearLayout) || ((LinearLayout) first).getOrientation() != LinearLayout.VERTICAL) return;
        LinearLayout root = (LinearLayout) first;
        View have = root.findViewWithTag(BAR);
        Offer o = waiting;
        if (have != null) {
            if (o != null && o == drawn) return;
            root.removeView(have);                  // answered, or a newer version still
        }
        if (o == null) return;
        drawn = o;
        LinearLayout row = new LinearLayout(act);
        row.setTag(BAR);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(ui.accentSoft);
        TextView t = ui.text(14, ui.accent, Ui.MEDIUM);
        t.setText(act.getString(R.string.update_bar, o.version));
        t.setPadding(ui.dp(16), ui.dp(10), ui.dp(8), ui.dp(10));
        t.setMinHeight(ui.dp(48));
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setBackground(ui.ripple(null, 0));
        t.setOnClickListener(Ui.once(v -> {
            Offer now = waiting;
            if (now != null) ask(now);
        }));
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.ImageButton later = ui.iconButton(Icons.Kind.CLOSE, ui.accent, act.getString(R.string.later));
        later.setOnClickListener(v -> later(o));
        row.addView(later, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        root.addView(row, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Not now: not offered by itself for some days. */
    private void later(Offer o) {
        new Store(act).setUpdateLater(o.code, System.currentTimeMillis());
        answered();
    }

    /** The bar goes; the next look is after the usual time. */
    private void answered() {
        waiting = null;
        new Store(act).setLastUpdateCheck(System.currentTimeMillis());
        bar();
    }

    /** Asks about a new version; whether it is downloaded already is looked up off the screen's thread (a file of many MB). */
    private void ask(Offer o) {
        final Context app = act.getApplicationContext();
        new Thread(() -> {
            File dir = new File(app.getCacheDir(), "update"), apk = new File(dir, APK);
            boolean ready = apk.isFile() && apkCode(app, apk) == o.code;
            long have = UpdateRules.from(part(dir), o.code, new File(dir, PART).length());
            ui(() -> ask(o, ready, have));
        }, "update-ask").start();
    }

    /**
     * The question: what is new, how big the download is and whether it goes over mobile data. {@code ready}: it is
     * downloaded already; {@code have}: so many bytes of it are.
     */
    private void ask(Offer o, boolean ready, long have) {
        android.text.SpannableStringBuilder msg = new android.text.SpannableStringBuilder(
                act.getString(R.string.update_message, o.version, o.code, versionName(), versionCode()));
        if (ready) {
            msg.append("\n\n").append(act.getString(R.string.update_ready));
        } else {
            if (o.bytes > 0) msg.append("\n\n").append(have > 0
                    ? act.getString(R.string.update_size_rest, UpdateRules.megabytes(Math.max(0, o.bytes - have)), UpdateRules.megabytes(o.bytes))
                    : act.getString(R.string.update_size, UpdateRules.megabytes(o.bytes)));
            if (metered()) msg.append(o.bytes > 0 ? " " : "\n\n").append(act.getString(R.string.update_metered));
        }
        String changes = UpdateRules.changes(o.notes);
        if (!changes.isEmpty()) msg.append("\n\n").append(act.getString(R.string.update_new)).append('\n').append(changes);
        msg.append("\n\n");
        int link = msg.length();
        msg.append(act.getString(R.string.update_all_changes));
        msg.setSpan(new android.text.style.URLSpan(REPO_URL + "/releases/latest"), link, msg.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        AlertDialog d = new AlertDialog.Builder(act, ui.dialogTheme())
                .setTitle(R.string.update_title)
                .setMessage(msg)
                .setPositiveButton(ready ? R.string.update_install : R.string.update_now, (x, w) -> {
                    answered();
                    download(o.code);
                })
                .setNegativeButton(R.string.later, (x, w) -> later(o))
                .setNeutralButton(R.string.update_skip, (x, w) -> {
                    new Store(act).setUpdateSkipped(o.code);
                    answered();
                })
                .show();
        TextView text = d.findViewById(android.R.id.message);
        if (text != null) text.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    }

    /** The connection now is one that counts its data (mobile data, a phone shared as a hotspot). */
    private boolean metered() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
            return cm != null && cm.isActiveNetworkMetered();
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ download

    /** Why a download failed: each has its own text with what to do. */
    private static final int NETWORK = 0, SERVER = 1, SPACE = 2, BROKEN = 3, NOT_NEWER = 4, OTHER_PHONE = 5;

    /** A failure that another try at once does not help. */
    private static final class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        final int kind;

        Failure(int kind, String message) {
            super(message);
            this.kind = kind;
        }
    }

    /** Gets build {@code code} and installs it: what is there already (all of it, or a part) is used. */
    private void download(int code) {
        if (job != null) {
            sayRunning();
            return;
        }
        final Job mine = new Job();
        final Thread before = worker;
        job = mine;
        wanted = code;
        downloader = this;

        percent = -1;
        ended = false;
        showProgress();

        // the application context in the download thread: the screen may be turned or closed while it runs
        final Context app = act.getApplicationContext();
        Thread t = new Thread(() -> {
            File dir = new File(app.getCacheDir(), "update");
            File apk = new File(dir, APK);
            try {
                // one cancelled a moment ago still holds the file: a connection being made ends after its time limit
                for (boolean free = before == null; !free; ) try {
                    before.join();
                    free = true;
                } catch (InterruptedException e) {
                    // this one is cancelled too: waited for all the same, as the next one waits for this thread only
                }
                mine.go();
                if (!dir.isDirectory() && !dir.mkdirs()) throw new Failure(SPACE, "cache");
                // downloaded before (then cancelled in Android's question): not again
                if (!apk.isFile() || apkCode(app, apk) != code) {
                    fetchAll(dir, code, mine);
                    File tmp = new File(dir, PART);
                    int got = apkCode(app, tmp);
                    if (got <= versionCode(app)) {
                        // whole, but not for this phone: Android reads no app that is made for a newer Android only
                        boolean whole = got == 0 && UpdateRules.wholeApk(tmp);
                        dropPart(dir);
                        throw new Failure(whole ? OTHER_PHONE : got == 0 ? BROKEN : NOT_NEWER, "build " + got);
                    }
                    if (apk.exists() && !apk.delete()) throw new Failure(SPACE, "cache");
                    if (!tmp.renameTo(apk)) throw new Failure(SPACE, "rename");
                    dropPart(dir);
                }
                mine.go();
                // installed by the screen on view now (this one may have been turned meanwhile); with none,
                // by the next one opened
                readyApk = apk;
                ended = true;
                Net.MAIN.post(() -> {
                    if (mine.cancelled) {                    // on the last byte
                        if (readyApk == apk) readyApk = null;
                        return;
                    }
                    closeProgress();
                    downloader = null;
                    Updater u = target();
                    if (u != null && readyApk == apk) {
                        readyApk = null;
                        u.install(apk);
                    }
                });
            } catch (Exception e) {
                if (mine.cancelled) return;                  // its window is closed already
                // "http 503" after all tries: the server's trouble, not the learner's connection
                final int kind = e instanceof Failure ? ((Failure) e).kind
                        : String.valueOf(e.getMessage()).startsWith("http ") ? SERVER : NETWORK;
                ended = true;
                Net.MAIN.post(() -> {
                    if (mine.cancelled) return;
                    closeProgress();
                    Updater u = target();
                    downloader = null;
                    if (u != null) u.sayFailed(kind, code);
                });
            } finally {
                if (job == mine) job = null;
            }
        }, "update-download");
        mine.thread = t;
        worker = t;
        t.start();
    }

    /**
     * The whole file into {@link #PART}: a connection that breaks off is made again a few times by itself, and each goes on
     * where the last one stopped (on a slow line the file may need many).
     */
    private static void fetchAll(File dir, int code, Job mine) throws IOException {
        File tmp = new File(dir, PART);
        for (int broken = 0, all = 0; ; all++) {
            long before = tmp.length();
            try {
                fetch(dir, code, mine);
                return;
            } catch (Failure e) {
                throw e;
            } catch (IOException e) {
                mine.go();
                broken = tmp.length() > before ? 1 : broken + 1;
                if (broken >= UpdateRules.TRIES || all >= UpdateRules.TRIES_IN_ALL || mine.anew >= UpdateRules.ANEW) throw e;
            }
            try {
                Thread.sleep(UpdateRules.waitBefore(broken));
            } catch (InterruptedException e) {
                throw new IOException("stopped");
            }
            mine.go();
        }
    }

    /** One connection: the file, or the rest of it when a part of this very file is there. Returns when it is whole. */
    private static void fetch(File dir, int code, Job mine) throws IOException {
        File tmp = new File(dir, PART);
        boolean some = tmp.length() > 0;
        UpdateRules.Part part = part(dir);
        long from = UpdateRules.from(part, code, tmp.length());
        if (from == 0) dropPart(dir);
        else if (from == part.size) return;                          // all there: only the check was missing
        HttpURLConnection c = openApk(30000, from, -1, from > 0 ? part.etag : "", mine);
        try {
            int st = c.getResponseCode();
            String etag = c.getHeaderField("ETag");
            int what = from > 0 ? UpdateRules.answer(st, c.getHeaderField("Content-Range"), etag, from, part)
                    : st == 200 ? UpdateRules.WHOLE : UpdateRules.AGAIN;
            if (what == UpdateRules.AGAIN) {
                dropPart(dir);
                throw new IOException("http " + st);                 // asked again, from the start
            }
            if (what == UpdateRules.WHOLE) {
                // a server that begins anew after each break must not use up the data of a phone
                if (some && ++mine.anew >= UpdateRules.ANEW) throw new IOException("from the start again");
                from = 0;
                part = new UpdateRules.Part(code, etag, c.getContentLengthLong());
                if (part.size > MAX_APK) throw new Failure(BROKEN, "too big");
                dropPart(dir);
                if (!FileStore.write(new File(dir, PART_INFO), part.write())) throw new Failure(SPACE, "info");
            }
            if (part.size > 0 && dir.getUsableSpace() < part.size - from) throw new Failure(SPACE, "space");
            copy(c, tmp, from, part.size, mine);
        } finally {
            mine.connection = null;
            c.disconnect();
        }
    }

    /** The answer's bytes put behind the {@code from} that are there; {@code size}: of the whole file, or -1. */
    private static void copy(HttpURLConnection c, File tmp, long from, long size, Job mine) throws IOException {
        long total = from;
        int last = -1;
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp, from > 0)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                mine.go();
                if (total == 0 && n >= 2 && (buf[0] != 'P' || buf[1] != 'K')) throw new Failure(BROKEN, "not an apk");
                total += n;
                if (total > MAX_APK || size > 0 && total > size) throw new Failure(BROKEN, "too big");
                try {
                    out.write(buf, 0, n);
                } catch (IOException e) {
                    throw new Failure(SPACE, "write");
                }
                if (size > 0) {
                    final int p = (int) (total * 100L / size);
                    if (p != last) {
                        last = p;
                        percent = p;
                        // to the screens showing it now (the one that started may have been turned)
                        Net.MAIN.post(() -> {
                            Updater cu = current, du = downloader;
                            if (cu != null) cu.setProgress(p);
                            if (du != null && du != cu) du.setProgress(p);
                        });
                    }
                }
            }
        } catch (Failure e) {
            if (e.kind == BROKEN) dropPart(tmp.getParentFile());
            throw e;
        }
        if (size > 0 && total < size) throw new IOException("broken off at " + total + " of " + size);
    }

    /** What went wrong and what to do; "Try again" goes on with what is there. */
    private void sayFailed(int kind, int code) {
        String text;
        switch (kind) {
            case SERVER: text = act.getString(R.string.update_failed_server); break;
            case SPACE: text = act.getString(R.string.update_failed_space); break;
            case BROKEN: text = act.getString(R.string.update_failed_broken); break;
            case NOT_NEWER: text = act.getString(R.string.update_failed_not_newer); break;
            case OTHER_PHONE:
                text = act.getString(R.string.install_incompatible);
                new Store(act).setUpdateSkipped(code);              // not offered (and downloaded) again and again
                break;
            default: {
                File dir = new File(act.getCacheDir(), "update");
                long have = UpdateRules.from(part(dir), code, new File(dir, PART).length());
                text = act.getString(R.string.update_failed_network)
                        + (have > 0 ? " " + act.getString(R.string.update_failed_kept, UpdateRules.megabytes(have)) : "");
            }
        }
        AlertDialog.Builder b = new AlertDialog.Builder(act, ui.dialogTheme())
                .setTitle(R.string.update_failed_title)
                .setMessage(text)
                .setNegativeButton(R.string.close, null);
        if (kind != NOT_NEWER && kind != OTHER_PHONE) b.setPositiveButton(R.string.update_try_again, (d, w) -> download(code));
        b.show();
    }

    /** Stops the running download at once, whatever it waits for; what is there is kept for the next time. Main thread. */
    private static void stopDownload() {
        Job j = job;
        if (j == null) return;
        j.cancelled = true;
        job = null;                                 // another check or download can begin now
        closeProgress();
        downloader = null;
        Thread t = j.thread;
        if (t != null) t.interrupt();               // the wait between two tries
        HttpURLConnection c = j.connection;
        if (c != null) new Thread(c::disconnect, "update-stop").start();      // closing a connection is network work
    }

    /** The progress window with a Cancel button, on this screen (once). */
    private void showProgress() {
        if (progress != null) return;
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        progressBar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setIndeterminate(true);
        progressBar.setProgressTintList(ColorStateList.valueOf(ui.accent));
        progressBar.setIndeterminateTintList(ColorStateList.valueOf(ui.accent));
        progressText = ui.text(14, ui.sub, Ui.REGULAR);
        progressText.setText(R.string.downloading);
        box.addView(progressBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(8);
        box.addView(progressText, lp);
        progress = new AlertDialog.Builder(act, ui.dialogTheme())
                .setTitle(R.string.update_title)
                .setView(box)
                .setCancelable(false)
                .setNegativeButton(android.R.string.cancel, (d, w) -> stopDownload())
                .show();
        if (percent >= 0) setProgress(percent);
    }

    private void setProgress(int p) {
        if (progressBar == null) return;
        progressBar.setIndeterminate(false);
        progressBar.setProgress(p);
        progressText.setText(act.getString(R.string.downloading_pct, p));
    }

    /** The download ended: its progress window goes from every screen that shows one. */
    private static void closeProgress() {
        Updater c = current, d = downloader;
        if (c != null) c.hideProgress();
        if (d != null && d != c) d.hideProgress();
    }

    private void hideProgress() {
        if (progress != null) dismiss(progress);
        progress = null;
        progressBar = null;
        progressText = null;
    }

    // ------------------------------------------------------------------ install

    @SuppressLint("InlinedApi")
    private void install(final File apk) {
        installing = apk;
        final Context app = act.getApplicationContext();
        new Thread(() -> {
            try {
                registerReceiver();
                PackageInstaller pi = app.getPackageManager().getPackageInstaller();
                // a question asked again (its first one could not be opened in the background): the earlier
                // sessions are given up, not left open with a copy of the APK each
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(app.getPackageName());
                int id = pi.createSession(params);
                sessionId = id;
                latestSession = id;
                // only now: the "aborted" answers of the sessions given up no longer match the newest one
                abandonStale(pi, id);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (OutputStream o = s.openWrite("Trilingo.apk", 0, apk.length()); InputStream in = new FileInputStream(apk)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                        s.fsync(o);
                    } catch (IOException e) {
                        s.abandon();
                        throw e;
                    }
                    token = UUID.randomUUID().toString();
                    Intent it = new Intent(ACTION).setPackage(app.getPackageName()).putExtra("token", token);
                    // Mutable: the installer adds the result to this intent. (The flag is ignored before Android 12.)
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE;
                    s.commit(PendingIntent.getBroadcast(app, id, it, flags).getIntentSender());
                }
            } catch (Exception e) {
                // no result will come: the receiver goes, and a session made is given up
                unregister();
                try {
                    if (sessionId >= 0) app.getPackageManager().getPackageInstaller().abandonSession(sessionId);
                } catch (Exception ignored) {
                    // already gone
                }
                boolean full = apk.isFile() && apk.getParentFile().getUsableSpace() < apk.length();
                Net.MAIN.post(() -> sayNotInstalled(app, full ? PackageInstaller.STATUS_FAILURE_STORAGE : PackageInstaller.STATUS_FAILURE));
            }
        }, "update-install").start();
    }

    /** Gives up the app's earlier install sessions (only one update is ever installed at a time). */
    private static void abandonStale(PackageInstaller pi, int keep) {
        try {
            for (PackageInstaller.SessionInfo si : pi.getMySessions()) {
                if (si.getSessionId() == keep) continue;
                try {
                    pi.abandonSession(si.getSessionId());
                } catch (RuntimeException ignored) {
                    // already finished or not ours to give up
                }
            }
        } catch (RuntimeException ignored) {
            // the list could not be read: the new session is made all the same
        }
    }

    /**
     * The installer answers through a broadcast. It is registered on the application context so the answer
     * still arrives if the screen that started the update is closed meanwhile; it unregisters itself at the end.
     */
    @SuppressLint("InlinedApi")
    private synchronized void registerReceiver() {
        if (receiver != null) return;
        final Context app = act.getApplicationContext();
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent it) {
                // Accept only the answer for our own session (older Android lets any app send broadcasts).
                if (it.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -2) != sessionId || token == null
                        || !token.equals(it.getStringExtra("token"))) return;
                int st = it.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    // Android may not let a screen be opened while the app is in the background: then the next
                    // screen of the app made asks again (the question shown now ends with an answer below)
                    Updater u = current;
                    File apk = installing;
                    if (apk != null && (u == null || !u.alive() || !u.act.hasWindowFocus())) readyApk = apk;
                    Intent confirm = trustedConfirm(app, confirmIntent(it));
                    if (confirm != null) {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try {
                            app.startActivity(confirm);
                        } catch (Exception e) {
                            Toast.makeText(app, R.string.install_failed, Toast.LENGTH_LONG).show();
                        }
                    }
                    return;
                }
                if (st != PackageInstaller.STATUS_SUCCESS && st != PackageInstaller.STATUS_FAILURE_ABORTED) sayNotInstalled(app, st);
                // answered: not asked again (unless this is an older question given up for a newer one)
                if (readyApk != null && readyApk.equals(installing) && sessionId == latestSession) readyApk = null;
                unregister();
            }
        };
        // Not exported on Android 13+; on older versions the random token above rejects foreign broadcasts.
        app.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
    }

    /** Why Android did not install the update, and what to do. */
    private void sayNotInstalled(Context app, int status) {
        int text;
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_CONFLICT: text = R.string.install_conflict; break;
            // a version for a newer Android or another kind of phone: nothing to do, above all not to uninstall
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                text = R.string.install_incompatible;
                if (wanted > 0) new Store(app).setUpdateSkipped(wanted);
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE: text = R.string.install_no_space; break;
            case PackageInstaller.STATUS_FAILURE_BLOCKED: text = R.string.install_blocked; break;
            case PackageInstaller.STATUS_FAILURE_INVALID: {
                text = R.string.update_failed_broken;
                File apk = installing;
                //noinspection ResultOfMethodCallIgnored
                if (apk != null) apk.delete();                      // not offered as "downloaded" again
                break;
            }
            default: text = R.string.install_failed;
        }
        Updater u = target();
        if (u == null) {
            // no screen of the app is open: short, and never "uninstall" without the way to a backup
            Toast.makeText(app, status == PackageInstaller.STATUS_FAILURE_CONFLICT ? R.string.install_failed : text, Toast.LENGTH_LONG).show();
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(u.act, u.ui.dialogTheme())
                .setTitle(R.string.update_failed_title)
                .setMessage(text)
                .setNegativeButton(R.string.close, null);
        // removing the app deletes all that was learned: a backup first, one tap away
        if (status == PackageInstaller.STATUS_FAILURE_CONFLICT) b.setPositiveButton(R.string.backup_now, (d, w) ->
                u.act.startActivity(new Intent(u.act, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_BACKUP, true)
                        .putExtra(SettingsActivity.EXTRA_THEN_NEW, true)));
        b.show();
    }

    /**
     * The installer's question, never with access to files and never opening an app that is not a system app
     * (Android's package installer): an intent inside a broadcast is not started blindly (intent redirection).
     */
    @SuppressWarnings("deprecation")
    static Intent trustedConfirm(Context c, Intent confirm) {
        if (confirm == null) return null;
        confirm.removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            android.content.pm.ResolveInfo ri = pm.resolveActivity(confirm, 0);
            // not visible to this app (Android 11+ package visibility): the broadcast itself is already known
            // to come from this app's install session (its random token), so it is started without file access
            if (ri == null || ri.activityInfo == null) return confirm;
            android.content.pm.ApplicationInfo ai = ri.activityInfo.applicationInfo;
            if (ai == null || (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) return null;
            return confirm.setClassName(ri.activityInfo.packageName, ri.activityInfo.name);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static Intent confirmIntent(Intent it) {
        return Build.VERSION.SDK_INT >= 33 ? it.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                : (Intent) it.getParcelableExtra(Intent.EXTRA_INTENT);
    }

    private synchronized void unregister() {
        try {
            if (receiver != null) act.getApplicationContext().unregisterReceiver(receiver);
        } catch (Exception ignored) {
            // already unregistered
        }
        receiver = null;
    }

    /**
     * Called when the screen closes: leaving the screen that started a download stops it (another screen
     * closing, or this one being turned, does not). A started installation still finishes.
     */
    void destroy() {
        // turning the phone makes the screen anew: the download goes on and the new screen installs it;
        // leaving the screen stops it
        if (current == this) current = null;
        hideProgress();                             // not left as a leaked window (a turned screen shows its own)
        if (downloader == this) {
            if (act.isFinishing()) stopDownload();
            downloader = null;                      // turned: the screen made anew takes the download over
        }
    }

    // ------------------------------------------------------------------ network helpers

    private static HttpURLConnection open(String url, int timeoutMs) throws IOException {
        return open(url, timeoutMs, 0, -1, "", null);
    }

    /**
     * Opens {@code url}, following GitHub's redirects itself. The bytes from {@code from} to {@code to} (-1: the end) are
     * asked for when they are not the whole file; then the answer may also be 206 or 416, and with {@code etag} the server
     * sends the whole file instead when it is another one by now (If-Range). {@code mine}: the download it is for, or null.
     */
    private static HttpURLConnection open(String url, int timeoutMs, long from, long to, String etag, Job mine) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            URL u = new URL(url);
            if (!"https".equals(u.getProtocol()) || !UpdateRules.hostOk(u.getHost())) throw new IOException("host");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);                  // always the latest release, never an answer from the HTTP cache
            c.setRequestProperty("User-Agent", "Trilingo-updater");
            c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream, */*");
            boolean some = from > 0 || to >= 0;
            if (some) {
                c.setRequestProperty("Accept-Encoding", "identity");        // the bytes of the file, not of a packed one
                c.setRequestProperty("Range", "bytes=" + from + "-" + (to >= 0 ? to : ""));
                if (UpdateRules.strong(etag)) c.setRequestProperty("If-Range", etag);
            }
            if (mine != null) {
                mine.connection = c;                // before the answer: Cancel does not wait for a server that is silent
                mine.go();
            }
            int st = c.getResponseCode();
            if (st >= 300 && st < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("redirect");
                url = new URL(u, loc).toString();
                continue;
            }
            if (st != 200 && !(some && (st == 206 || st == 416))) {
                c.disconnect();
                // the server's own trouble (5xx) may pass by itself; a refusal does not
                if (st < 500) throw new Failure(SERVER, "http " + st);
                throw new IOException("http " + st);
            }
            return c;
        }
        throw new IOException("too many redirects");
    }

    private static String readText(String url, int timeoutMs) throws IOException {
        HttpURLConnection c = open(url, timeoutMs);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) > 0 && total < 512 * 1024) {
                bo.write(buf, 0, n);
                total += n;
            }
            return bo.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    private void ui(Runnable r) {
        act.runOnUiThread(() -> {
            if (!act.isFinishing() && !act.isDestroyed()) r.run();
        });
    }

    private static void dismiss(AlertDialog d) {
        try {
            if (d.isShowing()) d.dismiss();
        } catch (Exception ignored) {
            // window already gone
        }
    }
}
