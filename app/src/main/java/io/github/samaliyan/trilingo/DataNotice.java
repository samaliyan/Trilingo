package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * Says on the four main screens (the tabs) what would otherwise happen without a word: data that cannot be saved
 * (a bar at the top that stays until saving works again; a short message is easily missed), a data file found
 * damaged when it was read (asked once, with a way to restore a backup or to keep the damaged copy), and an
 * automatic backup that failed. Nothing is restored by itself: only offered. Called from each tab's onResume and
 * onActivityResult.
 */
final class DataNotice {
    private DataNotice() { }

    /** The request of "Save a copy of the damaged file" (unlike the screens' own requests). */
    static final int SAVE_COPY = 0x5e1;
    private static final Object BAR = "data-notice-bar";

    /**
     * The damaged file being saved by "Save a copy" (its answer comes in onActivityResult). Null after the app
     * was stopped meanwhile: then the first of the notice, the one the button saves.
     */
    private static String saving;
    /** The question on the screen, and the screen it is on (a screen made anew asks again). */
    private static java.lang.ref.WeakReference<AlertDialog> showing = new java.lang.ref.WeakReference<>(null);
    private static java.lang.ref.WeakReference<Activity> showingOn = new java.lang.ref.WeakReference<>(null);

    /**
     * From a tab's onResume: the bar, then at most one question. The damaged files stay in the notice
     * ({@link FileStore#peekDamaged}) until answered, so a question lost with its screen (rotation, the app
     * stopped) is asked again.
     */
    static void onResume(Activity a, Ui ui) {
        bar(a, ui);
        AlertDialog d = showing.get();
        Activity on = showingOn.get();
        if (d != null && d.isShowing() && on != null && !on.isFinishing() && !on.isDestroyed()) return;
        List<String> damaged = FileStore.peekDamaged();
        if (!damaged.isEmpty()) askDamaged(a, ui, damaged);
        else if (new Store(a).autoBackupFailureToTell()) askAutoBackup(a, ui);
    }

    private static void shown(Activity a, AlertDialog d) {
        showing = new java.lang.ref.WeakReference<>(d);
        showingOn = new java.lang.ref.WeakReference<>(a);
    }

    private static void forgetAll(List<String> damaged) {
        for (String p : damaged) FileStore.forgetDamaged(p);
    }

    // ------------------------------------------------------------------ "not being saved"

    /** Shows the bar at the top of the screen while saving fails, and takes it away when saving works again. */
    private static void bar(Activity a, Ui ui) {
        ViewGroup content = a.findViewById(android.R.id.content);
        View first = content == null || content.getChildCount() == 0 ? null : content.getChildAt(0);
        if (!(first instanceof LinearLayout) || ((LinearLayout) first).getOrientation() != LinearLayout.VERTICAL) return;
        LinearLayout root = (LinearLayout) first;
        View have = root.findViewWithTag(BAR);
        boolean failing = FileStore.saveFailing();
        if (!failing) {
            if (have != null) root.removeView(have);
            return;
        }
        if (have != null) return;
        TextView t = ui.text(14, Ui.onColor(ui.danger), Ui.MEDIUM);
        t.setTag(BAR);
        t.setText(R.string.data_not_saved_bar);
        t.setBackgroundColor(ui.danger);
        t.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(t, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ------------------------------------------------------------------ a damaged file

    /** What the user calls the data in a file (not its name). */
    private static int label(String path) {
        switch (path) {
            case "notebook.json": return R.string.data_saved_words;
            case "class_words.json": return R.string.class_title;
            case "history.json": return R.string.data_recent_words;
            case "course.json": return R.string.data_course;
            case "grammar.json": return R.string.data_grammar;
            case "writing.json": return R.string.data_writing;
            case "reader/library.json": return R.string.data_reader_texts;
            case "reader/known.json": return R.string.data_reader_known;
            default: return R.string.data_other;
        }
    }

    private static void askDamaged(Activity a, Ui ui, List<String> damaged) {
        StringBuilder what = new StringBuilder();
        for (String p : damaged) what.append("• ").append(a.getString(label(p))).append('\n');
        final String first = damaged.get(0);
        final File copy = FileStore.damagedCopy(new File(a.getFilesDir(), first));
        AlertDialog.Builder b = new AlertDialog.Builder(a, ui.dialogTheme())
                .setTitle(R.string.data_damaged_title)
                .setMessage(a.getString(R.string.data_damaged_message, what.toString().trim()))
                // answered only once a backup is restored (SettingsActivity): gone back without one, it is asked again
                .setPositiveButton(R.string.data_restore_backup, (d, w) ->
                    a.startActivity(new Intent(a, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_RESTORE, true)))
                .setNegativeButton(R.string.close, (d, w) -> forgetAll(damaged))
                .setOnCancelListener(d -> forgetAll(damaged));
        if (copy != null) b.setNeutralButton(damaged.size() > 1 ? R.string.data_save_copy_first : R.string.data_save_copy,
                (d, w) -> saveCopy(a, first));
        shown(a, b.show());
    }

    @SuppressWarnings("deprecation")
    private static void saveCopy(Activity a, String path) {
        saving = path;
        String name = "trilingo-damaged-" + path.replace('/', '-');
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name);
        try {
            a.startActivityForResult(it, SAVE_COPY);
        } catch (RuntimeException e) {
            saving = null;
            FileStore.forgetDamaged(path);
            Toast.makeText(a, R.string.data_copy_failed, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * From a tab's onActivityResult: true when the answer was the place for a damaged copy (then copied there in
     * the background). The file is no longer asked about either way; the others are, at the next onResume.
     */
    static boolean onActivityResult(Activity a, int request, int result, Intent data) {
        if (request != SAVE_COPY) return false;
        String path = saving;
        saving = null;
        if (path == null) {                         // the app was stopped while the picker was open
            List<String> left = FileStore.peekDamaged();
            if (left.isEmpty()) return true;
            path = left.get(0);
        }
        FileStore.forgetDamaged(path);
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        final File copy = FileStore.damagedCopy(new File(a.getFilesDir(), path));
        final Uri to = data.getData();
        final android.content.ContentResolver cr = a.getContentResolver();
        final android.content.Context app = a.getApplicationContext();
        Net.run(() -> {
            if (copy == null) throw new java.io.IOException("no copy");
            try (InputStream in = new java.io.FileInputStream(copy); OutputStream o = NotebookActivity.openForWriting(cr, to)) {
                if (o == null) throw new java.io.IOException("no stream");
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            }
            return true;
        }, (ok, e) -> Toast.makeText(app, ok != null ? R.string.data_copy_saved : R.string.data_copy_failed, Toast.LENGTH_LONG).show());
        return true;
    }

    // ------------------------------------------------------------------ the automatic backup

    private static void askAutoBackup(Activity a, Ui ui) {
        Store store = new Store(a);
        // told once it is closed (a button or Back), not when only shown: lost with its screen, it comes again
        shown(a, new AlertDialog.Builder(a, ui.dialogTheme())
                .setTitle(R.string.auto_backup)
                .setMessage(R.string.auto_backup_failed_message)
                .setPositiveButton(R.string.settings, (d, w) -> {
                    store.takeAutoBackupFailure();
                    a.startActivity(new Intent(a, SettingsActivity.class));
                })
                .setNegativeButton(R.string.close, (d, w) -> store.takeAutoBackupFailure())
                .setOnCancelListener(d -> store.takeAutoBackupFailure())
                .show());
    }
}
