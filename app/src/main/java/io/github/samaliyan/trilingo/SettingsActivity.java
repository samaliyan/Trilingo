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
        TextView title = ui.line(22, ui.text, Ui.MEDIUM);
        title.setText(R.string.settings);
        title.setPadding(ui.dp(4), 0, 0, 0);
        bar.addView(title);
        root.addView(bar);

        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, ui.dp(24));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        // sent from the notice of a damaged file: a backup is offered at once (the newest automatic one if any)
        if (saved == null && getIntent().getBooleanExtra(EXTRA_RESTORE, false)) restoreFromNotice();
    }

    /** Opened to restore a backup ({@link DataNotice}: a data file was damaged). */
    static final String EXTRA_RESTORE = "restore";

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
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("wantBubble", wantBubble);
        out.putInt("wantAutoMode", wantAutoMode);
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
                try {
                    String text = AutoBackupWriter.text(app, parts, System.currentTimeMillis());
                    try (java.io.OutputStream o = NotebookActivity.openForWriting(cr, uri)) {
                        if (o == null) throw new java.io.IOException("no stream");
                        o.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                } catch (OutOfMemoryError e) {
                    throw new java.io.IOException("too big for memory");   // said, not a crash
                }
                return parts.savedWords;
            }, (n, e) -> {
                if (n == null) Toast.makeText(app, R.string.backup_failed, Toast.LENGTH_LONG).show();
                else Toast.makeText(app, app.getResources().getQuantityString(R.plurals.backup_done, n, n), Toast.LENGTH_LONG).show();
            });
        } else if (request == RESTORE) {
            readAndAsk(uri, true);
        }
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

    /** Reads and checks a backup file (not on the main thread); throws when it is not one or too big. */
    private static Backup.Contents readBackup(android.content.ContentResolver cr, Uri uri) throws java.io.IOException {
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
        } catch (OutOfMemoryError e) {
            throw new Backup.TooBig(true);
        }
    }

    /** The message for a backup that could not be read ({@link Backup#problem}). */
    private static int restoreProblem(Throwable e) {
        switch (Backup.problem(e)) {
            case Backup.NEWER: return R.string.restore_newer_version;
            case Backup.TOO_BIG: return R.string.restore_too_big;
            case Backup.NO_MEMORY: return R.string.restore_no_memory;
            case Backup.UNREADABLE: return R.string.restore_unreadable;
            default: return R.string.restore_not_backup;
        }
    }

    private void confirmRestore(Backup.Contents b) {
        String when = b.created > 0 ? java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(new java.util.Date(b.created)) : "?";
        int recent = b.history == null ? 0 : b.history.size();
        restoreDialog = new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.restore)
                .setMessage(getString(R.string.restore_confirm, when, b.savedWords, recent))
                .setPositiveButton(R.string.restore_short, (d, w) -> {
                    pendingRestore = null;
                    restoreDialog = null;
                    int theme = store.look(), scale = store.textScale();   // a backup may bring another theme or style
                    store.importSettings(b.settings);   // first: the history below follows the choice in effect
                    int added = Store.notebook(this).merge(b.notebookJson);
                    if (store.saveHistory()) Store.history(this).merge(b.history);
                    if (b.courseJson != null) Store.course(this).merge(b.courseJson);
                    if (b.grammarJson != null) Store.grammarProgress(this).merge(b.grammarJson);
                    else Store.grammarProgress(this).markRead(Backup.readLessons(b), System.currentTimeMillis());
                    if (b.writingJson != null) {
                        WritingLog drafts = Store.writing(this);
                        drafts.merge(b.writingJson);
                        drafts.save();
                    }
                    // the reader's texts are files: written in the background, with the reader's own instance
                    // (the one the reader screen uses: a second one on the same folder would overwrite it)
                    final String reader = b.readerJson;
                    final android.content.Context app = getApplicationContext();
                    // the files are written in the background: asked once they are (storage full is said, not hidden)
                    new Thread(() -> {
                        boolean readerOk = true;
                        if (reader != null) try {
                            ReaderActivity.library(app).merge(reader);
                        } catch (RuntimeException | OutOfMemoryError e) {
                            readerOk = false;           // a damaged part: the rest is restored all the same
                        }
                        FileStore.flush(8000);
                        final boolean ok = readerOk;
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                            if (!ok) Toast.makeText(app, R.string.restore_reader_failed, Toast.LENGTH_LONG).show();
                            SettingsActivity a = live.get();
                            if (a != null && !a.isDestroyed()) a.warnIfNotSaved();
                        });
                    }, "restore-flush").start();
                    Reminder.schedule(this);            // a reminder time from the backup is set at once
                    // Android 13+: the restored reminder needs notifications, asked as when it is set in Learn
                    if (store.reminder() >= 0 && android.os.Build.VERSION.SDK_INT >= 33
                            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, Profile.NOTIFICATIONS);
                    WidgetProvider.updateAll(this);
                    Toast.makeText(this, getResources().getQuantityString(R.plurals.restored_n, added, added), Toast.LENGTH_LONG).show();
                    if (store.look() != theme || store.textScale() != scale) recreate();
                    else build();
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

    private void build() {
        content.removeAllViews();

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
        toggle(getString(R.string.daily_pictures), getString(R.string.daily_pictures_hint), store.dailyPictures(), store::setDailyPictures);

        section(R.string.section_history);
        toggle(getString(R.string.save_history), getString(R.string.save_history_hint), store.saveHistory(), b -> {
            store.setSaveHistory(b);
            WidgetProvider.updateAll(this);
        });
        int n = Store.history(this).items().size();
        item(getString(R.string.clear_history), getResources().getQuantityString(R.plurals.history_count, n, n), v -> {
            if (Store.history(this).items().isEmpty()) {
                Toast.makeText(this, R.string.history_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(this, ui.dialogTheme())
                    .setTitle(R.string.clear_history_confirm)
                    .setMessage(R.string.clear_history_body)
                    .setPositiveButton(R.string.clear_history_short, (d, w) -> {
                        Store.history(this).clear();
                        Net.clearCache();
                        Store.notebook(this).forgetAllRecent();
                        WidgetProvider.updateAll(this);
                        build();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });

        toggle(getString(R.string.review_recent), getString(R.string.review_recent_hint), store.reviewRecent(), store::setReviewRecent);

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
        item(getString(R.string.data_sources), getString(R.string.data_sources_value), null);     // information only
        item(getString(R.string.source_code), Updater.REPO_URL.replace("https://", ""), v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.REPO_URL)));
            } catch (Exception e) {
                Toast.makeText(this, R.string.no_browser, Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ------------------------------------------------------------------ automatic backup

    /** The mode chosen while the folder picker is open (applied when a folder was chosen). */
    private int wantAutoMode;

    private void autoBackupItems() {
        String[] modes = {getString(R.string.auto_backup_off), getString(R.string.auto_backup_weekly), getString(R.string.auto_backup_daily)};
        int mode = store.autoBackup();
        String tree = store.autoBackupTree();
        long last = store.autoBackupLast();
        String state = mode == AutoBackup.OFF ? null
                : store.autoBackupFailed() ? getString(R.string.auto_backup_failed)
                : last > 0 ? getString(R.string.auto_backup_last, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
                java.text.DateFormat.SHORT).format(new java.util.Date(last)))
                : getString(R.string.auto_backup_never);
        item(getString(R.string.auto_backup), modes[mode] + (state == null ? "" : "\n" + state) + "\n" + getString(R.string.auto_backup_hint),
                v -> choose(R.string.auto_backup, modes, store.autoBackup(), i -> {
                    if (i != AutoBackup.OFF && store.autoBackupTree() == null) {
                        chooseFolder(i);                // on needs a folder first
                        return;
                    }
                    store.setAutoBackup(i);
                    build();
                }));
        String label = AutoBackupWriter.folderLabel(tree);
        item(getString(R.string.auto_backup_folder), label == null ? getString(R.string.auto_backup_no_folder) : label,
                v -> chooseFolder(store.autoBackup() == AutoBackup.OFF ? AutoBackup.WEEKLY : store.autoBackup()));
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
        final AutoBackupWriter.Parts parts = AutoBackupWriter.parts(this);
        final android.content.Context app = getApplicationContext();
        Net.run(AutoBackupWriter.POOL, null, () -> AutoBackupWriter.run(app, parts, true), (ok, e) -> {
            Toast.makeText(app, Boolean.TRUE.equals(ok) ? R.string.auto_backup_written : R.string.auto_backup_not_written,
                    Toast.LENGTH_LONG).show();
            SettingsActivity a = live.get();    // the screen now (made anew meanwhile: a rotation)
            if (a != null && !a.isFinishing() && !a.isDestroyed()) a.build();
        });
    }

    // ------------------------------------------------------------------ offline translation

    /** Translation on the phone (see {@link OnDevice}): download on request, its size first, delete to free it. */
    private void offlineSection() {
        section(R.string.section_offline);
        int mb = OnDevice.MB_EACH * OnDevice.MODELS.length;
        java.util.Set<Lang> have = OnDevice.known();
        boolean ready = have != null && have.containsAll(java.util.Arrays.asList(OnDevice.MODELS));
        String state = OnDevice.downloading ? getString(R.string.offline_downloading)
                : have == null ? getString(R.string.loading)
                : ready ? getString(R.string.offline_ready, mb) : getString(R.string.offline_not_yet, mb);
        item(getString(R.string.offline_translation), state + "\n" + getString(R.string.offline_hint), v -> {
            if (OnDevice.downloading || have == null) return;
            if (ready) confirmOfflineDelete(mb);
            else confirmOfflineDownload(mb);
        });
        toggle(getString(R.string.offline_wifi), getString(R.string.offline_wifi_hint), store.offlineWifiOnly(), store::setOfflineWifiOnly);
        if (have == null) OnDevice.refresh(() -> {
            if (!isFinishing() && !isDestroyed() && OnDevice.known() != null) build();
        });
    }

    private void confirmOfflineDownload(int mb) {
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.offline_translation)
                .setMessage(getString(R.string.offline_download_message, mb)
                        + (store.offlineWifiOnly() ? "\n\n" + getString(R.string.offline_wifi_note) : ""))
                .setPositiveButton(R.string.offline_download, (d, w) -> {
                    boolean wifiOnly = store.offlineWifiOnly();
                    OnDevice.download(wifiOnly, (ok, e) -> {
                        boolean here = !isFinishing() && !isDestroyed();
                        if (ok || !here) Toast.makeText(getApplicationContext(), ok ? R.string.offline_done : R.string.offline_failed, Toast.LENGTH_LONG).show();
                        else offlineFailed(e, wifiOnly);
                        if (here) build();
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
        TextView t = ui.line(13, ui.accent, Ui.MEDIUM);
        t.setText(titleRes);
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
            row.setOnClickListener(click);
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
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{ui.accent, ui.dark ? 0xFFB8BEC8 : 0xFFFFFFFF}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{ui.accent & 0x80FFFFFF, ui.dark ? 0xFF3A414C : 0xFFC5CBD3}));
        sw.setOnCheckedChangeListener((b, c) -> cb.on(c));
        sw.setContentDescription(title);
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        content.addView(row);
    }
}
