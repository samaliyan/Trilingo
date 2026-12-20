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
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Self-update from GitHub Releases.
 * 1) reads the latest release (its notes end with "code=N", the build number of the APK);
 * 2) if N is newer, asks the user; 3) downloads the APK with a progress dialog and checks it;
 * 4) hands it to Android's installer, which always shows its own confirmation.
 * Only HTTPS addresses on github.com / githubusercontent.com are followed.
 */
final class Updater {
    static final String REPO = "samaliyan/Trilingo";
    static final String REPO_URL = "https://github.com/" + REPO;
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String APK_URL = REPO_URL + "/releases/latest/download/Trilingo.apk";
    /** Same information as the API answer, as a release file (no API rate limit). */
    private static final String INFO_URL = REPO_URL + "/releases/latest/download/update.txt";
    private static final Pattern VERSION = Pattern.compile("(?m)^version=(\\S+)\\s*$");
    private static final String ACTION = "io.github.samaliyan.trilingo.INSTALL_RESULT";
    private static final int MAX_APK = 80 * 1024 * 1024;
    /** The build number: its own line at the end of the release notes (not a "code=" in the text above it). */
    private static final Pattern CODE = Pattern.compile("(?m)^code=(\\d{1,9})\\s*$");
    /** An update downloaded while its screen was turned (and so made anew): installed by the new screen. */
    private static volatile File readyApk;

    private final Activity act;
    private final Ui ui;
    private volatile boolean checking;
    /**
     * One download for the whole app: it goes on when the screen that started it is turned (and so made
     * anew), and ends in the screen shown at that moment ({@link #current}).
     */
    private static volatile boolean downloading, cancelled;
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
        boolean takesOver = downloading && downloader == null;
        if (takesOver) downloader = this;
        // a download under way (this screen was turned): its progress and its Cancel button are shown again
        if (takesOver) a.getWindow().getDecorView().post(() -> {
            if (downloading && !ended && !cancelled && alive()) showProgress();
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
     * Deletes what an earlier update left in the cache: an unfinished download, and the downloaded APK once it
     * is installed (the version on the phone is the same or newer). Runs in the background.
     */
    private void cleanCache() {
        try {
            Context app = act.getApplicationContext();       // not the screen: it may close meanwhile
            File dir = new File(app.getCacheDir(), "update");
            if (downloading || readyApk != null || !dir.isDirectory()) return;
            File tmp = new File(dir, "download.tmp"), apk = new File(dir, "Trilingo.apk");
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            if (!apk.isFile()) return;
            PackageInfo pi = app.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            int code = pi == null ? 0 : Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : versionCodeOld(pi);
            if (code <= versionCode(app) && !downloading && readyApk == null) {
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
            }
        } catch (RuntimeException ignored) {
            // tried again at the next start
        }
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
        if (checking || downloading) return;
        checking = true;
        if (!silent) Toast.makeText(act, R.string.checking, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String body, version;
                try {
                    JSONObject j = new JSONObject(readText(API, silent ? 8000 : 15000));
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
                final String ver = version;
                ui(() -> {
                    // remembered only when the answer reached an open screen (one turned meanwhile asks again)
                    new Store(act).setLastUpdateCheck(System.currentTimeMillis());
                    if (code > versionCode()) offer(ver, code, notes);
                    else if (!silent) Toast.makeText(act, R.string.up_to_date, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                if (!silent) ui(() -> Toast.makeText(act, R.string.check_failed, Toast.LENGTH_LONG).show());
            } finally {
                checking = false;
            }
        }, "update-check").start();
    }

    private void offer(String version, int code, String notes) {
        StringBuilder msg = new StringBuilder(act.getString(R.string.update_message, version, code, versionName(), versionCode()));
        String n = shortNotes(notes, 420);
        if (!n.isEmpty()) msg.append("\n\n").append(n);
        new AlertDialog.Builder(act, ui.dialogTheme())
                .setTitle(R.string.update_title)
                .setMessage(msg)
                .setPositiveButton(R.string.update_now, (d, w) -> download())
                .setNegativeButton(R.string.later, null)
                .show();
    }

    /**
     * Release notes for the dialog, as plain text: markdown marks (#, **, `) removed, bullets shown as •
     * (sub-points as ◦), wrapped lines joined, cut at a whole line at most {@code max} characters.
     */
    static String shortNotes(String notes, int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String raw : notes.replace("\r", "").split("\n")) {
            String line = raw.replace("**", "").replace("__", "").replace("`", "");
            String t = line.trim();
            if (t.isEmpty()) {
                if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty()) out.add("");
                continue;
            }
            int indent = line.length() - line.replaceAll("^\\s+", "").length();
            if (t.startsWith("#")) {
                out.add(t.replaceAll("^#+\\s*", ""));
            } else if (t.startsWith("- ") || t.startsWith("* ")) {
                out.add((indent >= 2 ? "    \u25E6 " : "\u2022 ") + t.substring(2).trim());
            } else if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty()) {
                out.set(out.size() - 1, out.get(out.size() - 1) + " " + t);      // continuation of the line above
            } else {
                out.add(t);
            }
        }
        String n = String.join("\n", out).trim();
        if (n.length() <= max) return n;
        int cut = n.lastIndexOf('\n', max);
        return (cut > 0 ? n.substring(0, cut) : n.substring(0, max)).trim() + "\n\u2026";
    }

    // ------------------------------------------------------------------ download

    private void download() {
        if (downloading) return;
        downloading = true;
        cancelled = false;
        downloader = this;

        percent = -1;
        ended = false;
        showProgress();

        // the application context in the download thread: the screen may be turned or closed while it runs
        final Context app = act.getApplicationContext();
        new Thread(() -> {
            File dir = new File(app.getCacheDir(), "update");
            File tmp = new File(dir, "download.tmp"), apk = new File(dir, "Trilingo.apk");
            try {
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cache");
                HttpURLConnection c = open(APK_URL, 30000);
                long len = c.getContentLengthLong();
                if (len > MAX_APK) {
                    c.disconnect();
                    throw new IOException("too big");
                }
                int total = 0, last = -1;
                boolean zip = false;
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancelled) throw new IOException("cancelled");
                        if (total == 0 && n >= 2) zip = buf[0] == 'P' && buf[1] == 'K';
                        total += n;
                        if (total > MAX_APK) throw new IOException("too big");
                        out.write(buf, 0, n);
                        if (len > 0) {
                            final int p = (int) (total * 100L / len);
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
                } finally {
                    c.disconnect();
                }
                if (!zip || total < 10_000) throw new IOException("not an apk");
                PackageInfo pi = app.getPackageManager().getPackageArchiveInfo(tmp.getAbsolutePath(), 0);
                if (pi == null || !app.getPackageName().equals(pi.packageName)) throw new IOException("wrong package");
                int code = Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : versionCodeOld(pi);
                if (code <= versionCode(app)) throw new IOException("not newer");
                if (apk.exists() && !apk.delete()) throw new IOException("cache");
                if (!tmp.renameTo(apk)) throw new IOException("rename");
                // installed by the screen on view now (this one may have been turned meanwhile); with none,
                // by the next one opened
                readyApk = apk;
                ended = true;
                Net.MAIN.post(() -> {
                    closeProgress();
                    downloader = null;
                    Updater u = target();
                    if (u != null && readyApk == apk) {
                        readyApk = null;
                        u.install(apk);
                    }
                });
            } catch (Exception e) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                final boolean byUser = cancelled;
                ended = true;
                Net.MAIN.post(() -> {
                    closeProgress();
                    Updater u = target();
                    downloader = null;
                    if (!byUser && u != null)
                        Toast.makeText(u.act, R.string.download_failed, Toast.LENGTH_LONG).show();
                });
            } finally {
                downloading = false;
            }
        }, "update-download").start();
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
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelled = true)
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
                ui(() -> Toast.makeText(act, R.string.install_failed, Toast.LENGTH_LONG).show());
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
                if (st == PackageInstaller.STATUS_FAILURE_CONFLICT || st == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
                    Toast.makeText(app, R.string.install_conflict, Toast.LENGTH_LONG).show();
                } else if (st != PackageInstaller.STATUS_SUCCESS && st != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    Toast.makeText(app, R.string.install_failed, Toast.LENGTH_LONG).show();
                }
                // answered: not asked again (unless this is an older question given up for a newer one)
                if (readyApk != null && readyApk.equals(installing) && sessionId == latestSession) readyApk = null;
                unregister();
            }
        };
        // Not exported on Android 13+; on older versions the random token above rejects foreign broadcasts.
        app.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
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
            if (act.isFinishing()) cancelled = true;
            else downloader = null;                 // turned: the screen made anew takes the download over
        }
    }

    // ------------------------------------------------------------------ network helpers

    private static boolean hostOk(String h) {
        if (h == null) return false;
        h = h.toLowerCase(Locale.ROOT);
        return h.equals("github.com") || h.equals("api.github.com") || h.endsWith(".githubusercontent.com");
    }

    private static HttpURLConnection open(String url, int timeoutMs) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            URL u = new URL(url);
            if (!"https".equals(u.getProtocol()) || !hostOk(u.getHost())) throw new IOException("host");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);                  // always the latest release, never an answer from the HTTP cache
            c.setRequestProperty("User-Agent", "Trilingo-updater");
            c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream, */*");
            int st = c.getResponseCode();
            if (st >= 300 && st < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("redirect");
                url = new URL(u, loc).toString();
                continue;
            }
            if (st != 200) {
                c.disconnect();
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
