package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Settings: theme, translation service, history, widget, updates, about. Only what is needed. */
public final class SettingsActivity extends Activity {
    private Ui ui;
    private Store store;
    private LinearLayout content;
    private ScrollView sv;
    private Updater updater;
    private int themeAtStart, styleAtStart;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        ui = Ui.of(this);
        ui.applyWindow(this);
        themeAtStart = store.theme();
        styleAtStart = store.style();
        // sent to allow "display over other apps" and made anew meanwhile: the bubble is still wanted
        if (saved != null) {
            wantBubble = saved.getBoolean("wantBubble");
            wantAutoMode = saved.getInt("wantAutoMode", AutoBackup.OFF);
            place = saved.getIntArray("place");
        }
        live = new java.lang.ref.WeakReference<>(this);
        updater = new Updater(this, ui);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ui.bg);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(4), ui.dp(8), ui.dp(16), ui.dp(8));
        ImageButton back = ui.iconButton(Icons.Kind.BACK, ui.text, getString(R.string.back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        TextView title = ui.new Title(21, this);
        title.setText(R.string.settings);
        title.setPadding(ui.dp(4), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(bar);

        sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int side = ui.sidePadding(720, 0);              // on a tablet a column in the middle, as the other pages
        content.setPadding(side, 0, side, ui.dp(24));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        // sent from the notice of a damaged file: a backup is offered at once (the newest automatic one if any)
        if (saved == null && getIntent().getBooleanExtra(EXTRA_RESTORE, false)) restoreFromNotice();
        if (saved == null && getIntent().getBooleanExtra(EXTRA_BACKUP, false)) backup();
        toOffline = saved == null && getIntent().getBooleanExtra(EXTRA_OFFLINE, false);
    }

    /** Opened to restore a backup ({@link DataNotice}: a data file was damaged). */
    static final String EXTRA_RESTORE = "restore";
    /** Opened to save a backup before the app is taken off the phone ({@link Updater}). */
    static final String EXTRA_BACKUP = "backup";
    /** Opened to set up translation on the phone (a word could not be translated: {@link LookupFlow}). */
    static final String EXTRA_OFFLINE = "offline";
    /** {@link #EXTRA_OFFLINE} was asked for and its section is not shown yet. */
    private boolean toOffline;
    /** With it: the backup is made to change to a version Android cannot install over this one; the next steps are told after. */
    static final String EXTRA_THEN_NEW = "thenNew";

    private static final int BACKUP = 71, RESTORE = 72, NOTIFY = 73, AUTO_TREE = 74;
    /** The bubble was switched on and the user was sent to allow "display over other apps". */
    private boolean wantBubble;

    @Override protected void onResume() {
        super.onResume();
        if (updater != null) updater.resume();
        if (wantBubble) {
            wantBubble = false;
            if (BubbleService.canDraw(this)) enableBubble();
        }
        build();
        warnIfNotSaved();
        takePendingRestore();
        sayAutoBackupMoved();
        content.postDelayed(followDownload, 3000);
    }

    @Override protected void onPause() {
        content.removeCallbacks(followDownload);
        super.onPause();
    }

    // ------------------------------------------------------------------ the place on the page

    /**
     * The row at the top of the screen and how much of it is above ({@link #placeNow}), to go to once the rows made anew
     * are laid out: the same row after a change of theme, style or text size and a rotation, also at another height.
     */
    private int[] place;

    private int[] placeNow() {
        if (place != null) return place;                // not gone to yet
        int y = sv.getScrollY();
        for (int i = 0; y > 0 && i < content.getChildCount(); i++) {
            View row = content.getChildAt(i);
            if (row.getBottom() > y) return new int[]{i, y - row.getTop()};
        }
        return new int[]{0, 0};
    }

    /** Goes back to {@link #place} before the new rows are drawn. */
    private void backToPlace() {
        sv.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                sv.getViewTreeObserver().removeOnPreDrawListener(this);
                int[] to = place;
                place = null;
                View row = to == null ? null : content.getChildAt(to[0]);
                if (row != null) sv.scrollTo(0, row.getTop() + Math.min(to[1], row.getHeight()));
                return true;
            }
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("wantBubble", wantBubble);
        out.putInt("wantAutoMode", wantAutoMode);
        out.putIntArray("place", placeNow());
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        // the reminder of a restored backup needs notifications: refused, it could never be seen — said
        if (request == Profile.NOTIFICATIONS && results.length > 0 && results[0] != android.content.pm.PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, R.string.learn_reminder_no_notifications, Toast.LENGTH_LONG).show();
    }

    /** Saved words, history or the course could not be written (storage full): said once, not lost silently. */
    private void warnIfNotSaved() {
        if (FileStore.takeSaveFailure()) Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ Quick Settings tile

    /** Android 13+ asks whether to add the tile; older phones say where to add it by hand. */
    private void addTile() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.app.StatusBarManager sb = getSystemService(android.app.StatusBarManager.class);
            if (sb != null) {
                try {
                    sb.requestAddTileService(new android.content.ComponentName(this, TranslateTile.class),
                            getString(R.string.tile_label), android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_tile),
                            getMainExecutor(), result -> {
                                if (result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                                    Toast.makeText(this, R.string.tile_already, Toast.LENGTH_SHORT).show();
                                // not added ("Don't add", or refused without asking after it was declined a few
                                // times), or the system could not ask: how to add it by hand; added: nothing to say
                                else if (result != android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                        && result != android.app.StatusBarManager.TILE_ADD_REQUEST_ERROR_REQUEST_IN_PROGRESS)
                                    Toast.makeText(this, R.string.tile_add_manual, Toast.LENGTH_LONG).show();
                            });
                    return;
                } catch (RuntimeException ignored) {
                    // the phone's system offers no such request: said how below
                }
            }
        }
        Toast.makeText(this, R.string.tile_add_manual, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ quick-translate bubble

    private void bubbleSwitch(boolean on) {
        if (!on) {
            store.setBubble(false);
            BubbleService.stop(this);
            return;
        }
        if (BubbleService.canDraw(this)) {
            enableBubble();
            return;
        }
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.bubble)
                .setMessage(R.string.bubble_permission)
                .setPositiveButton(R.string.allow, (d, w) -> {
                    wantBubble = true;
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    } catch (RuntimeException e) {
                        wantBubble = false;
                        Toast.makeText(this, R.string.bubble_no_permission, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> build())
                .setOnCancelListener(d -> build())
                .show();
    }

    private void enableBubble() {
        store.setBubble(true);
        // Android 13+: the bubble's (quiet) notification needs this permission to be visible; it works without it
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
        BubbleService.start(this);
        Toast.makeText(this, R.string.bubble_started, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ backup

    @SuppressWarnings("deprecation")
    private void backup() {
        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date());
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "trilingo-backup-" + day + ".json");
        try {
            startActivityForResult(it, BACKUP);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.backup_failed, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    private void restore() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        String tree = store.autoBackupTree();            // the picker opens in the automatic backups' folder
        if (tree != null) try {
            Uri t = Uri.parse(tree);
            it.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                    android.provider.DocumentsContract.buildDocumentUriUsingTree(t, android.provider.DocumentsContract.getTreeDocumentId(t)));
        } catch (RuntimeException ignored) {
            // the picker opens where it likes
        }
        try {
            startActivityForResult(it, RESTORE);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.restore_failed, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == AUTO_TREE) {
            int mode = wantAutoMode;
            wantAutoMode = AutoBackup.OFF;
            if (result == RESULT_OK && data != null && data.getData() != null) folderChosen(data, mode);
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == BACKUP) {
            // the data in memory taken here; the reader's texts read and the file written in the background
            final AutoBackupWriter.Parts parts = AutoBackupWriter.parts(this);
            final android.content.ContentResolver cr = getContentResolver();
            final android.content.Context app = getApplicationContext();
            Net.run(AutoBackupWriter.POOL, null, () -> {
                FileStore.flush(8000);
                java.util.List<String> left = new java.util.ArrayList<>();
                // the picker makes the file before anything is written; one that has a content is an older file, to be replaced
                boolean old = !empty(cr, uri);
                try {
                    writeBackup(cr, uri, AutoBackupWriter.text(app, parts, System.currentTimeMillis(), left)
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
                    // half a backup is worse than none, as it would later be taken for the newest one. An older file is not
                    // deleted: a cloud folder may still have it whole
                    if (!old) AutoBackupWriter.delete(cr, uri);
                    throw new java.io.IOException(e);                      // said, not a crash
                }
                return left;
            }, (left, e) -> {
                int n = parts.savedWords;
                if (left == null) Toast.makeText(app, R.string.backup_failed, Toast.LENGTH_LONG).show();
                else if (left.isEmpty() || !sayLeft(R.string.backup_left_title, R.string.backup_left, left))
                    Toast.makeText(app, app.getResources().getQuantityString(R.plurals.backup_done, n, n), Toast.LENGTH_LONG).show();
                SettingsActivity a = live.get();
                if (left != null && a != null && !a.isFinishing() && !a.isDestroyed() && a.getIntent().getBooleanExtra(EXTRA_THEN_NEW, false))
                    new AlertDialog.Builder(a, a.ui.dialogTheme())
                            .setTitle(R.string.then_new_title)
                            .setMessage(R.string.then_new)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
            });
        } else if (request == RESTORE) {
            readAndAsk(uri, true);
        }
    }

    /** Writes a backup into the document the user chose a place for; throws when it did not arrive whole. Not on the main thread. */
    private static void writeBackup(android.content.ContentResolver cr, Uri uri, byte[] bytes) throws java.io.IOException {
        try (java.io.OutputStream o = NotebookActivity.openForWriting(cr, uri)) {
            if (o == null) throw new java.io.IOException("no stream");
            o.write(bytes);
        }
        // some cloud folders say 0 (or nothing), or the size of the file replaced, until they have synced: read back then
        long size = AutoBackupWriter.size(cr, uri);
        if (size <= 0 || size >= bytes.length) return;
        long there = 0;
        try (java.io.InputStream in = cr.openInputStream(uri)) {
            byte[] buf = new byte[65536];
            for (int n; in != null && (n = in.read(buf)) > 0; ) there += n;
        }
        if (there < bytes.length) throw new java.io.IOException("incomplete: " + there + " of " + bytes.length);
    }

    /** Whether nothing is in a document: by its size, or (a cloud folder may not know it) by its first byte. */
    private static boolean empty(android.content.ContentResolver cr, Uri uri) {
        if (AutoBackupWriter.size(cr, uri) > 0) return false;
        try (java.io.InputStream in = cr.openInputStream(uri)) {
            return in == null || in.read() < 0;
        } catch (java.io.IOException | RuntimeException e) {
            return true;                                    // just made, and not to be read yet
        }
    }

    /** Tells the titles of the reader's texts that did not come along, on the Settings screen; false when it is closed. */
    private static boolean sayLeft(int title, int message, java.util.List<String> left) {
        SettingsActivity a = live.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) return false;
        new AlertDialog.Builder(a, a.ui.dialogTheme())
                .setTitle(title)
                .setMessage(a.getString(message, "• " + String.join("\n• ", left)))
                .setPositiveButton(android.R.string.ok, null)
                .show();
        return true;
    }

    /**
     * Reads and checks a backup in the background (it can be large), then asks "Restore?". The answer is kept
     * outside this screen: made anew meanwhile (dark mode, rotation…), the new screen asks the question.
     */
    private void readAndAsk(Uri uri, boolean sayIfNot) {
        final android.content.ContentResolver cr = getContentResolver();
        final android.content.Context app = getApplicationContext();
        final int gen = ++restoreGen;
        // on the backup's own threads, not the lookups' pool: a cloud file that does not answer (offline) must
        // not hold up looking up words
        Net.run(AutoBackupWriter.POOL, null, () -> readBackup(cr, uri), (b, error) -> {
            if (gen != restoreGen) return;   // Settings was left meanwhile: no question later
            if (b == null) {
                if (sayIfNot) Toast.makeText(app, restoreProblem(error), Toast.LENGTH_LONG).show();
                else {
                    SettingsActivity a = live.get();     // the automatic one cannot be read: the user picks a file
                    if (a != null && !a.isFinishing() && !a.isDestroyed()) a.restore();
                }
                return;
            }
            pendingRestore = b;
            pendingRestoreAt = android.os.SystemClock.elapsedRealtime();
            SettingsActivity a = live.get();
            if (a != null && !a.isFinishing() && !a.isDestroyed()) a.takePendingRestore();
        });
    }

    /** "Restore a backup" from the notice of a damaged file: the newest automatic backup, else a file picked. */
    private void restoreFromNotice() {
        if (store.autoBackupTree() == null) {
            restore();
            return;
        }
        final android.content.Context app = getApplicationContext();
        final int gen = ++restoreGen;
        Net.run(AutoBackupWriter.POOL, null, () -> AutoBackupWriter.newest(app), (uri, e) -> {
            SettingsActivity a = live.get();    // the screen now (made anew meanwhile: a rotation)
            if (gen != restoreGen || a == null || a.isFinishing() || a.isDestroyed()) return;
            if (uri != null) a.readAndAsk(uri, false);
            else a.restore();
        });
    }

    /** A backup read and checked, waiting for the question "Restore?" (kept over a recreation of the screen). */
    private static Backup.Contents pendingRestore;
    /** When {@link #pendingRestore} was read (elapsed time): a question left unasked for long is dropped. */
    private static long pendingRestoreAt;
    /** Counts backup reads; one finishing after Settings was left (a newer count) is not asked about. */
    private static int restoreGen;
    /** The Settings screen now on the phone, to ask the question when the backup has been read. */
    private static java.lang.ref.WeakReference<SettingsActivity> live = new java.lang.ref.WeakReference<>(null);
    private AlertDialog restoreDialog;

    /** Asks about the backup read meanwhile, if any (once: not while the question is already up). */
    private void takePendingRestore() {
        if (pendingRestore == null || restoreDialog != null || isFinishing() || isDestroyed()) return;
        if (android.os.SystemClock.elapsedRealtime() - pendingRestoreAt > 2 * 60_000L) {
            pendingRestore = null;              // read long ago: not asked out of the blue now
            return;
        }
        confirmRestore(pendingRestore);
    }

    /**
     * Reads and checks a backup file (not on the main thread); throws when it is not one or too big. When the memory does not
     * suffice it is read again without the reader's texts: the words and the progress always come back.
     */
    private static Backup.Contents readBackup(android.content.ContentResolver cr, Uri uri) throws java.io.IOException {
        try {
            return readWhole(cr, uri);
        } catch (OutOfMemoryError e) {
            // what was read of it is free again
        }
        try (java.io.InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("no stream");
            Backup.Contents b = Backup.read(Backup.withoutTexts(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)));
            b.textsLeft = true;
            return b;
        } catch (OutOfMemoryError e) {
            throw new Backup.TooBig(true);
        }
    }

    private static Backup.Contents readWhole(android.content.ContentResolver cr, Uri uri) throws java.io.IOException {
        try (java.io.InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("no stream");
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > Backup.MAX_BYTES) throw new Backup.TooBig(false);
                bo.write(buf, 0, n);
            }
            return Backup.read(bo.toString("UTF-8"));
        }
    }

    /** The message for a backup that could not be read ({@link Backup#problem}). */
    private static int restoreProblem(Throwable e) {
        switch (Backup.problem(e)) {
            case Backup.NEWER: return R.string.restore_newer_version;
            case Backup.TOO_BIG: return R.string.restore_too_big;
            case Backup.NO_MEMORY: return R.string.restore_no_memory;
            case Backup.UNREADABLE: return R.string.restore_unreadable;
            case Backup.DAMAGED: return R.string.restore_damaged;
            default: return R.string.restore_not_backup;
        }
    }

    private void confirmRestore(Backup.Contents b) {
        String when = b.created > 0 ? java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(new java.util.Date(b.created)) : "?";
        int recent = b.history == null ? 0 : b.history.size();
        String message = getString(R.string.restore_confirm, when, b.savedWords, recent);
        if (recent > 0 && !store.saveHistory()) message += "\n\n" + getString(R.string.restore_no_recent);
        if (b.textsLeft) message += "\n\n" + getString(R.string.restore_no_texts);
        if (Backup.newer(b.app, updater.versionName())) message += "\n\n" + getString(R.string.restore_newer_app, b.app);
        restoreDialog = new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.restore)
                .setMessage(message)
                .setPositiveButton(R.string.restore_short, (d, w) -> {
                    pendingRestore = null;
                    restoreDialog = null;
                    int theme = store.look(), scale = store.textScale();   // a backup may bring another theme or style
                    store.importSettings(b.settings, b.courseJson);   // first: the history below follows the choice in effect
                    int added = Store.notebook(this).merge(b.notebookJson);
                    if (b.classJson != null) added += Store.classWords(this).merge(b.classJson);
                    if (store.saveHistory()) Store.history(this).merge(b.history);
                    if (b.courseJson != null) {
                        // the level in effect was decided with the settings: Learn does not go up and back again
                        java.util.Set<Lang> stays = java.util.EnumSet.noneOf(Lang.class);
                        for (Lang l : Profile.LEARNABLE) if (store.myLevel(l).equals(Store.course(this).track(l).level)) stays.add(l);
                        Store.course(this).merge(b.courseJson, stays);
                    }
                    Store.course(this).learning = store.learning();   // the language in effect after the restore
                    Store.splitClass(this);              // a backup of an earlier version has the book's words among the saved ones
                    if (b.grammarJson != null) Store.grammarProgress(this).merge(b.grammarJson);
                    else Store.grammarProgress(this).markRead(Backup.readLessons(b), System.currentTimeMillis());
                    if (b.writingJson != null) {
                        WritingLog drafts = Store.writing(this);
                        drafts.merge(b.writingJson);
                        drafts.save();
                    }
                    // a file found damaged was the reason to restore: answered now
                    for (String path : FileStore.peekDamaged()) FileStore.forgetDamaged(path);
                    // the reader's texts are files: written in the background, with the reader's own instance
                    // (the one the reader screen uses: a second one on the same folder would overwrite it)
                    final String reader = b.readerJson;
                    final android.content.Context app = getApplicationContext();
                    // the files are written in the background: asked once they are (storage full is said, not hidden)
                    new Thread(() -> {
                        boolean readerOk = true;
                        final java.util.List<String> left = new java.util.ArrayList<>();
                        if (reader != null) try {
                            ReaderActivity.library(app).merge(reader, left);
                        } catch (RuntimeException | OutOfMemoryError e) {
                            readerOk = false;           // a damaged part: the rest is restored all the same
                        }
                        FileStore.flush(8000);
                        final boolean ok = readerOk;
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                            if (!ok) Toast.makeText(app, R.string.restore_reader_failed, Toast.LENGTH_LONG).show();
                            else if (!left.isEmpty()) sayLeft(R.string.restore_left_title, R.string.restore_left, left);
                            SettingsActivity a = live.get();
                            if (a != null && !a.isDestroyed()) a.warnIfNotSaved();
                        });
                    }, "restore-flush").start();
                    Backfill.formerGerman(this);        // cards of an older version
                    Lexicon.load(app, () -> Net.MAIN.post(() -> Backfill.cardMeanings(app, true)));
                    Reminder.schedule(this);            // a reminder time from the backup is set at once
                    // Android 13+: the restored reminder needs notifications, asked as when it is set in Learn
                    if (store.reminder() >= 0 && android.os.Build.VERSION.SDK_INT >= 33
                            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, Profile.NOTIFICATIONS);
                    WidgetProvider.updateAll(this);
                    Toast.makeText(this, getResources().getQuantityString(R.plurals.restored_n, added, added), Toast.LENGTH_LONG).show();
                    if (store.look() != theme || store.textScale() != scale) recreate();
                    else {
                        build();
                        sayAutoBackupMoved();
                    }
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> {
                    pendingRestore = null;
                    restoreDialog = null;
                })
                .setOnCancelListener(d -> {
                    pendingRestore = null;
                    restoreDialog = null;
                })
                .show();
    }

    @Override protected void onDestroy() {
        updater.destroy();
        if (restoreDialog != null) {
            restoreDialog.dismiss();            // not answered: asked again by the new screen when made anew
            restoreDialog = null;
            if (!isChangingConfigurations()) pendingRestore = null;
        }
        if (isFinishing() && !isChangingConfigurations()) {
            pendingRestore = null;              // Settings left: a backup still being read is not asked about
            restoreGen++;
        }
        if (live.get() == this) live.clear();
        super.onDestroy();
    }

    /** The row used last, a screen reader or the keyboard may be on it: its number in the list, -1 for none. */
    private int used = -1;

    /** The rows are made anew: a screen reader and a keyboard go on where they were, not at the top. */
    private void keepFocus() {
        int read = -1, typed = -1;
        for (int i = 0; i < content.getChildCount(); i++) {
            if (read(content.getChildAt(i))) read = i;
            if (content.getChildAt(i).hasFocus()) typed = i;
        }
        int to = read >= 0 ? read : typed >= 0 ? typed : used;       // (a choice's window had it until now)
        used = -1;
        if (to < 0) return;
        boolean keys = !content.isInTouchMode();
        content.post(() -> {
            View row = content.getChildAt(to);
            if (row == null) return;
            // (does nothing without a screen reader)
            row.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            if (keys) row.requestFocus();
        });
    }

    /** A screen reader is on this view or on one in it. */
    private static boolean read(View v) {
        if (v.isAccessibilityFocused()) return true;
        if (v instanceof android.view.ViewGroup)
            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) if (read(((android.view.ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    private void build() {
        place = placeNow();
        keepFocus();
        content.removeAllViews();
        backToPlace();

        // what people look for first is in Me: the way there
        section(R.string.section_learning);
        item(getString(R.string.learning_in_me), getString(R.string.learning_in_me_hint), Ui.once(v -> {
            TabBar.open(this, TabBar.ME);
            finish();
        }));
        // without the words looked up there are none to review
        boolean kept = store.saveHistory();
        toggle(getString(R.string.review_recent), getString(kept ? R.string.review_recent_hint : R.string.review_recent_off),
                store.recentInReview(), kept ? store::setReviewRecent : null);

        section(R.string.section_translation);
        String[] services = {getString(R.string.service_google), getString(R.string.service_mymemory)};
        item(getString(R.string.service), services[store.service()] + "\n" + getString(R.string.service_hint),
                v -> choose(R.string.service, services, store.service(), i -> {
                    store.setService(i);
                    build();
                }));
        item(getString(R.string.shown_translations), shownLabel() + "\n" + getString(R.string.shown_translations_hint),
                v -> chooseShown());
        toggle(getString(R.string.meaning_first), getString(R.string.meaning_first_hint), store.meaningFirst(), store::setMeaningFirst);

        offlineSection();

        section(R.string.section_quick);
        toggle(getString(R.string.bubble), getString(R.string.bubble_hint), store.bubble() && BubbleService.canDraw(this), this::bubbleSwitch);
        // the Quick Settings tile: the same small window, without a button over every app
        item(getString(R.string.tile_add), getString(R.string.tile_add_hint), v -> addTile());

        section(R.string.section_display);
        String[] themes = {getString(R.string.phone_setting), getString(R.string.theme_light), getString(R.string.theme_dark)};
        item(getString(R.string.theme), themes[store.theme()], v -> choose(R.string.theme, themes, store.theme(), i -> {
            store.setTheme(i);
            if (i != themeAtStart) recreate();
        }));
        String[] styles = {getString(R.string.style_classic), getString(R.string.style_notebook), getString(R.string.style_colours)};
        item(getString(R.string.style), styles[store.style()], v -> choose(R.string.style, styles, store.style(), i -> {
            store.setStyle(i);
            if (i != styleAtStart) recreate();
        }));
        String[] sizes = {getString(R.string.size_small), getString(R.string.size_normal), getString(R.string.size_large), getString(R.string.size_xlarge)};
        item(getString(R.string.text_size), sizes[store.textScale()], v -> choose(R.string.text_size, sizes, store.textScale(), i -> {
            if (i == store.textScale()) return;
            store.setTextScale(i);
            recreate();
        }));

        toggle(getString(R.string.haptics), getString(R.string.haptics_hint), store.haptics(), store::setHaptics);
        toggle(getString(R.string.today_card_setting), getString(R.string.today_card_hint), store.todayCard(), store::setTodayCard);
        toggle(getString(R.string.word_pictures), getString(R.string.word_pictures_hint), store.wordPictures(), store::setWordPictures);
        toggle(getString(R.string.daily_pictures), getString(R.string.daily_pictures_hint), store.dailyPictures(), store::setDailyPictures);

        section(R.string.section_history);
        toggle(getString(R.string.save_history), getString(R.string.save_history_hint), store.saveHistory(), b -> {
            store.setSaveHistory(b);
            WidgetProvider.updateAll(this);
            content.post(this::build);              // "Review looked-up words" goes with it
        });
        toggle(getString(R.string.keep_answers), getString(R.string.keep_answers_hint), store.keepAnswers(), b -> {
            store.setKeepAnswers(b);
            content.post(this::build);
        });
        long[] answers = AnswerDisk.size(this);
        int words = (int) answers[0];
        if (words > 0) item(getString(R.string.clear_answers), getResources().getQuantityString(R.plurals.answers_kept, words, words,
                android.text.format.Formatter.formatShortFileSize(this, answers[1])), v ->
                new AlertDialog.Builder(this, ui.dialogTheme())
                    .setTitle(R.string.clear_answers_confirm)
                    .setMessage(R.string.clear_answers_body)
                    .setPositiveButton(R.string.clear_history_short, (d, w) -> {
                        MeaningView.forget();
                        store.forgetStaleBut(Store.history(this));
                        AnswerDisk.clear(this, () -> {
                            if (!isFinishing() && !isDestroyed()) build();
                        });
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show());
        int n = Store.history(this).items().size();
        // also with an empty list: with saving off there are still pictures, sounds and answers of words looked up
        item(getString(R.string.clear_history), getResources().getQuantityString(R.plurals.history_count, n, n), v ->
                new AlertDialog.Builder(this, ui.dialogTheme())
                    .setTitle(R.string.clear_history_confirm)
                    .setMessage(R.string.clear_history_body)
                    .setPositiveButton(R.string.clear_history_short, (d, w) -> {
                        Store.history(this).clear();
                        Net.clearCache();
                        MeaningView.forget();
                        Store.notebook(this).forgetAllRecent();
                        WidgetProvider.updateAll(this);
                        Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show();
                        build();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show());

        section(R.string.section_backup);
        item(getString(R.string.backup_now), getString(R.string.backup_hint), v -> backup());
        item(getString(R.string.restore), getString(R.string.restore_hint), v -> restore());
        autoBackupItems();

        section(R.string.section_widget);
        String[] wthemes = {getString(R.string.phone_setting), getString(R.string.theme_light), getString(R.string.theme_dark)};
        item(getString(R.string.widget_theme), wthemes[store.widgetTheme()], v -> choose(R.string.widget_theme, wthemes, store.widgetTheme(), i -> {
            store.setWidgetTheme(i);
            WidgetProvider.updateAll(this);
            build();
        }));
        String[] opens = {getString(R.string.widget_opens_quick), getString(R.string.widget_opens_app)};
        item(getString(R.string.widget_opens), opens[store.widgetOpens()], v -> choose(R.string.widget_opens, opens, store.widgetOpens(), i -> {
            store.setWidgetOpens(i);
            WidgetProvider.updateAll(this);
            build();
        }));
        item(getString(R.string.widget_add_home), getString(R.string.widget_add_hint), v -> {
            if (MainActivity.canPinWidget(this)) MainActivity.pinWidget(this);
            else Toast.makeText(this, R.string.widget_add_manual, Toast.LENGTH_LONG).show();
        });
        item(getString(R.string.widget_card_add), getString(R.string.widget_card_add_hint), v -> {
            if (MainActivity.canPinWidget(this)) MainActivity.pinWidget(this, WordWidget.class);
            else Toast.makeText(this, R.string.widget_add_manual, Toast.LENGTH_LONG).show();
        });

        section(R.string.section_updates);
        toggle(getString(R.string.auto_update), getString(R.string.auto_update_hint), store.autoUpdate(), store::setAutoUpdate);
        item(getString(R.string.check_now), getString(R.string.version_value, updater.versionName(), updater.versionCode()),
                v -> updater.check(false));

        section(R.string.section_about);
        item(getString(R.string.show_intro), getString(R.string.show_intro_hint), v -> startActivity(new Intent(this, OnboardingActivity.class)));
        item(getString(R.string.privacy), getString(R.string.privacy_hint), Ui.once(v -> About.privacy(this, ui)));
        item(getString(R.string.data_sources), getString(R.string.data_sources_value), Ui.once(v -> About.sources(this, ui)));
        item(getString(R.string.report_problem), getString(R.string.report_problem_hint),
                Ui.once(v -> About.report(this, updater.versionName(), updater.versionCode())));
        item(getString(R.string.source_code), Updater.REPO_URL.replace("https://", ""), v -> About.open(this, Updater.REPO_URL));
    }

    // ------------------------------------------------------------------ automatic backup

    /** The mode chosen while the folder picker is open (applied when a folder was chosen). */
    private int wantAutoMode;

    private void autoBackupItems() {
        String[] modes = {getString(R.string.auto_backup_off), getString(R.string.auto_backup_weekly), getString(R.string.auto_backup_daily)};
        int mode = store.autoBackup();
        String tree = store.autoBackupTree();
        long last = store.autoBackupLast();
        boolean moved = store.autoBackupWasOn();
        java.util.List<String> left = mode == AutoBackup.OFF ? new java.util.ArrayList<>() : store.autoBackupLeft();
        String state = moved ? getString(R.string.auto_backup_moved, modes[store.autoBackupWish()])
                : mode == AutoBackup.OFF ? null
                : store.autoBackupFailed() ? getString(R.string.auto_backup_failed)
                : last > 0 ? getString(R.string.auto_backup_last, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
                java.text.DateFormat.SHORT).format(new java.util.Date(last)))
                : getString(R.string.auto_backup_never);
        if (!left.isEmpty()) state += "\n" + getString(R.string.auto_backup_left, String.join(", ", left));
        item(getString(R.string.auto_backup), modes[mode] + (state == null ? "" : "\n" + state) + "\n" + getString(R.string.auto_backup_hint),
                v -> choose(R.string.auto_backup, modes, store.autoBackup(), i -> {
                    if (i != AutoBackup.OFF && store.autoBackupTree() == null) {
                        chooseFolder(i);                // on needs a folder first
                        return;
                    }
                    boolean on = i != AutoBackup.OFF && store.autoBackup() == AutoBackup.OFF;
                    store.setAutoBackup(i);
                    build();
                    if (on) firstAutoBackup();          // turned on again, the folder is known: one now, not some day
                }));
        String label = AutoBackupWriter.folderLabel(tree);
        item(getString(R.string.auto_backup_folder), label == null ? getString(R.string.auto_backup_no_folder) : label,
                v -> chooseFolder(store.autoBackup() == AutoBackup.OFF ? store.autoBackupWish() : store.autoBackup()));
    }

    /**
     * After a restore on a new phone (or a move with the phone's own transfer) automatic backup is off, as its folder
     * belongs to the old phone: said once here, with the way to turn it on; the row says it until then.
     */
    private void sayAutoBackupMoved() {
        if (restoreDialog != null || isFinishing() || isDestroyed() || !store.takeAutoBackupMove()) return;
        String mode = getString(store.autoBackupWish() == AutoBackup.DAILY ? R.string.auto_backup_daily : R.string.auto_backup_weekly);
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.auto_backup)
                .setMessage(getString(R.string.auto_backup_moved_message, mode))
                .setPositiveButton(R.string.auto_backup_choose, (d, w) -> chooseFolder(store.autoBackupWish()))
                .setNegativeButton(R.string.later, null)
                .show();
    }

    @SuppressWarnings("deprecation")
    private void chooseFolder(int mode) {
        wantAutoMode = mode;
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(it, AUTO_TREE);
        } catch (RuntimeException e) {
            wantAutoMode = AutoBackup.OFF;
            Toast.makeText(this, R.string.restore_failed, Toast.LENGTH_LONG).show();
        }
    }

    /** A folder was chosen: kept with a lasting permission, and a first backup written there at once. */
    private void folderChosen(Intent data, int mode) {
        Uri tree = data.getData();
        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        try {
            getContentResolver().takePersistableUriPermission(tree, flags);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.auto_backup_folder_failed, Toast.LENGTH_LONG).show();
            return;
        }
        String old = store.autoBackupTree();
        if (old != null && !old.equals(tree.toString())) try {
            getContentResolver().releasePersistableUriPermission(Uri.parse(old), flags);   // the old folder is not kept open
        } catch (RuntimeException ignored) {
            // already gone
        }
        store.setAutoBackupTree(tree.toString());
        store.setAutoBackup(mode == AutoBackup.OFF ? AutoBackup.WEEKLY : mode);
        build();
        firstAutoBackup();
    }

    /** Writes an automatic backup now, and says whether it worked; also when the folder takes long to answer. */
    private void firstAutoBackup() {
        final AutoBackupWriter.Parts parts = AutoBackupWriter.parts(this);
        final android.content.Context app = getApplicationContext();
        final Runnable slow = () -> Toast.makeText(app, R.string.auto_backup_slow, Toast.LENGTH_LONG).show();
        Net.MAIN.postDelayed(slow, 30_000);
        Net.run(AutoBackupWriter.POOL, null, () -> AutoBackupWriter.run(app, parts), (ok, e) -> {
            Net.MAIN.removeCallbacks(slow);
            Toast.makeText(app, Boolean.TRUE.equals(ok) ? R.string.auto_backup_written : R.string.auto_backup_not_written,
                    Toast.LENGTH_LONG).show();
            SettingsActivity a = live.get();    // the screen now (made anew meanwhile: a rotation)
            if (a != null && !a.isFinishing() && !a.isDestroyed()) a.build();
        });
    }

    // ------------------------------------------------------------------ offline translation

    /** Translation on the phone (see {@link OnDevice}): download on request, its size first, delete to free it. */
    private void offlineSection() {
        int row = content.getChildCount();
        section(R.string.section_offline);
        int mb = OnDevice.MB_EACH * OnDevice.MODELS.length;
        java.util.Set<Lang> have = OnDevice.known();
        boolean ready = have != null && have.containsAll(java.util.Arrays.asList(OnDevice.MODELS));
        downloadState = downloadState();
        String state = downloadState != 0 ? getString(downloadState)
                : have == null ? getString(R.string.loading)
                : ready ? getString(R.string.offline_ready, mb) : getString(R.string.offline_not_yet, mb);
        item(getString(R.string.offline_translation), state + "\n" + getString(R.string.offline_hint), v -> {
            if (OnDevice.downloading()) offlineRunning(mb);
            else if (have == null) return;
            else if (ready) confirmOfflineDelete(mb);
            else confirmOfflineDownload(mb);
        });
        toggle(getString(R.string.offline_wifi), getString(R.string.offline_wifi_hint), store.offlineWifiOnly(), b -> {
            store.setOfflineWifiOnly(b);
            // also for a download that waits or runs now; what is on its way already cannot be changed: said
            if (!OnDevice.changeNetwork(b)) Toast.makeText(this, R.string.offline_wifi_next, Toast.LENGTH_LONG).show();
            if (OnDevice.downloading()) build();
        });
        if (toOffline) {
            place = new int[]{row, 0};
            // (which models are here is not known at once: asked when it is)
            if (have != null) {
                toOffline = false;
                if (!ready && !OnDevice.downloading()) confirmOfflineDownload(mb);
            }
        }
        if (have == null) OnDevice.refresh(() -> {
            if (!isFinishing() && !isDestroyed() && OnDevice.known() != null) build();
        });
    }

    /** What the offline row says while a download waits or runs (a text), 0 when none does. */
    private int downloadState() {
        ModelDownload.State now = OnDevice.state();
        if (now == null) return 0;
        switch (now) {
            case STOPPING: return R.string.offline_stopping;
            case WAIT_WIFI: return R.string.offline_waiting;
            case WAIT_NET: return R.string.offline_no_net;
            case PAUSED: return R.string.offline_paused;
            default: return R.string.offline_downloading;
        }
    }

    private int downloadState;
    /** While this screen is open: the row says so when Wi-Fi comes or goes, and when the download is over. */
    private final Runnable followDownload = new Runnable() {
        @Override public void run() {
            if (downloadState() != downloadState) {
                used = -1;                                  // nothing was tapped just now
                build();
            }
            content.postDelayed(this, 3000);
        }
    };

    /**
     * The offline row tapped while its download waits or runs. Waiting here, nothing is asked for yet: Stop ends it, and it
     * can go on over mobile data. Once a model is on its way only the wait for it can be ended, and the text says so.
     */
    private void offlineRunning(int mb) {
        ModelDownload.State now = OnDevice.state();
        if (now == null || now == ModelDownload.State.STOPPING) return;
        boolean wifi = now == ModelDownload.State.WAIT_WIFI, waits = wifi || now == ModelDownload.State.WAIT_NET;
        AlertDialog.Builder b = new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(wifi ? R.string.offline_waiting_title : R.string.offline_translation)
                .setMessage(waits ? getString(wifi ? R.string.offline_waiting_message : R.string.offline_no_net_message, mb)
                        : getString(R.string.offline_running_message, mb) + "\n\n" + getString(R.string.offline_stop_note))
                .setNegativeButton(R.string.offline_stop, (d, w) -> {
                    OnDevice.stop();
                    build();
                });
        if (wifi) b.setPositiveButton(R.string.offline_use_mobile, (d, w) -> {
            OnDevice.changeNetwork(false);
            build();
        }).setNeutralButton(R.string.offline_keep_waiting, null);
        else b.setPositiveButton(waits ? R.string.offline_keep_waiting : R.string.offline_go_on, null);
        b.show();
    }

    private void confirmOfflineDownload(int mb) {
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.offline_translation)
                .setMessage(getString(R.string.offline_download_message, mb)
                        + (store.offlineWifiOnly() ? "\n\n" + getString(R.string.offline_wifi_note) : ""))
                .setPositiveButton(R.string.offline_download, (d, w) -> {
                    final android.content.Context app = getApplicationContext();
                    OnDevice.download(app, store.offlineWifiOnly(), (ok, e, onlyWifi) -> {
                        SettingsActivity a = live.get();        // the screen now (made anew meanwhile: a rotation)
                        boolean here = a != null && !a.isFinishing() && !a.isDestroyed();
                        if (!(e instanceof ModelDownload.Stopped)) {
                            if (ok || !here) Toast.makeText(app, ok ? R.string.offline_done : R.string.offline_failed, Toast.LENGTH_LONG).show();
                            else a.offlineFailed(e, onlyWifi);
                        }
                        if (here) a.build();
                    });
                    build();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Why the download failed, in plain words, with the technical error in small print (to send to the developer). */
    private void offlineFailed(Exception e, boolean wifiOnly) {
        int why = e == null ? OnDevice.WHY_OTHER : OnDevice.why(e, wifiOnly);
        int text = why == OnDevice.WHY_BLOCKED ? R.string.offline_failed_blocked
                : why == OnDevice.WHY_NETWORK ? R.string.offline_failed_network
                : why == OnDevice.WHY_WAITED ? R.string.offline_failed_wifi
                : why == OnDevice.WHY_SPACE ? R.string.offline_failed_space : R.string.offline_failed;
        String detail = e == null ? getString(R.string.offline_failed_incomplete) : OnDevice.detail(e);
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.offline_failed_title)
                .setMessage(getString(text) + "\n\n" + getString(R.string.offline_failed_detail, detail))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void confirmOfflineDelete(int mb) {
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.offline_translation)
                .setMessage(getString(R.string.offline_delete_message, mb))
                .setPositiveButton(R.string.offline_delete, (d, w) -> OnDevice.delete((ok, e) -> {
                    if (!ok) Toast.makeText(getApplicationContext(), R.string.offline_failed, Toast.LENGTH_SHORT).show();
                    if (!isFinishing() && !isDestroyed()) build();
                }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** "English · German" — the languages shown as translations. */
    private String shownLabel() {
        java.util.Set<Lang> s = store.shownTranslations();
        if (s.size() == Lang.values().length) return getString(R.string.shown_translations_all);
        StringBuilder b = new StringBuilder();
        for (Lang l : s) b.append(b.length() > 0 ? " · " : "").append(l.label);
        return b.toString();
    }

    /** Which languages are shown as translations: one, two or all three. */
    private void chooseShown() {
        Lang[] all = Lang.values();
        String[] names = new String[all.length];
        boolean[] on = new boolean[all.length];
        java.util.Set<Lang> now = store.shownTranslations();
        for (int i = 0; i < all.length; i++) {
            names[i] = all[i].label;
            on[i] = now.contains(all[i]);
        }
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.shown_translations)
                .setMultiChoiceItems(names, on, (d, which, checked) -> on[which] = checked)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    java.util.Set<Lang> chosen = java.util.EnumSet.noneOf(Lang.class);
                    for (int i = 0; i < all.length; i++) if (on[i]) chosen.add(all[i]);
                    if (chosen.isEmpty()) {
                        Toast.makeText(this, R.string.shown_translations_none, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    store.setShownTranslations(chosen);
                    WidgetProvider.profileChanged(this);    // its rows show a word's translation too, the word of the day as well
                    build();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ building blocks

    interface IntChoice { void on(int i); }
    interface BoolChoice { void on(boolean b); }

    private void choose(int titleRes, String[] items, int selected, IntChoice cb) {
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(titleRes)
                .setSingleChoiceItems(items, selected, (d, which) -> {
                    d.dismiss();
                    cb.on(which);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void section(int titleRes) {
        TextView t = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        t.setText(titleRes);
        Ui.heading(t);
        t.setPadding(ui.dp(24), ui.dp(20), ui.dp(24), ui.dp(8));
        content.addView(t);
    }

    private void item(String title, String value, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(12));
        row.setMinimumHeight(ui.dp(64));
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (click != null) {                    // a row without an action shows no touch feedback
            row.setBackground(ui.ripple(null, 0));
            row.setOnClickListener(v -> {
                used = content.indexOfChild(row);
                click.onClick(v);
            });
        }
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(title);
        TextView s = ui.text(13, ui.sub, Ui.REGULAR);
        s.setText(value);
        s.setLineSpacing(0, 1.15f);
        row.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(4);
        row.addView(s, lp);
        content.addView(row);
    }

    private void toggle(String title, String hint, boolean on, BoolChoice cb) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(24), ui.dp(12), ui.dp(20), ui.dp(12));
        row.setMinimumHeight(ui.dp(64));
        row.setBackground(ui.ripple(null, 0));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(title);
        TextView s = ui.text(13, ui.sub, Ui.REGULAR);
        s.setText(hint);
        texts.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(4);
        texts.addView(s, lp);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final Switch sw = new Switch(this);
        sw.setChecked(on);
        if (cb == null) {                       // cannot be switched now: its hint says why
            row.setEnabled(false);
            sw.setEnabled(false);
            sw.setAlpha(0.5f);
            t.setTextColor(ui.sub);             // not faded: the hint is to be read
        }
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{ui.accent, ui.dark ? 0xFFB8BEC8 : 0xFFFFFFFF}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{ui.accent & 0x80FFFFFF, ui.dark ? 0xFF3A414C : ui.fieldLine}));
        if (cb != null) sw.setOnCheckedChangeListener((b, c) -> {
            used = content.indexOfChild(row);
            cb.on(c);
        });
        sw.setContentDescription(title);
        row.addView(sw);
        // the row is read with its state, as the switch beside it
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                info.setCheckable(true);
                info.setChecked(sw.isChecked());
            }
        });
        row.setOnClickListener(v -> sw.toggle());
        content.addView(row);
    }
}
