package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

/**
 * What the app says when the user refuses a permission it asked for (today only the microphone, for
 * recording yourself). After "Don't ask again" — and from Android 11 after a second refusal — Android no
 * longer shows the question: asking answers "refused" at once, so the button that asked seems to do nothing
 * and a short toast is easily missed. In that case a dialog explains it and opens the app's own settings
 * page, the only place left where the permission can be allowed. Shared by every screen that asks.
 * <p>
 * Which permissions were refused before is kept in the preferences file {@code permissions.xml} (one
 * true per permission name, see {@link PermissionAsk}). It is this phone's state, so it is left out of
 * backups.
 */
final class Permissions {
    /** The preferences file of refused permissions (excluded in backup_rules and data_extraction_rules). */
    private static final String FILE = "permissions";

    private Permissions() {
    }

    /**
     * {@code permission} was refused in {@code a}'s question. While Android would still ask again, the short
     * {@code toast} is enough; once it would not, a dialog with {@code message} and an "Open settings" button.
     */
    static void refused(Activity a, String permission, int toast, int message) {
        android.content.SharedPreferences p = a.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
        boolean refusedBefore = p.getBoolean(permission, false);
        boolean willAskAgain;
        try {
            willAskAgain = a.shouldShowRequestPermissionRationale(permission);
        } catch (RuntimeException e) {
            willAskAgain = true;     // unknown: the old toast, never a wrong "go to settings"
        }
        if (PermissionAsk.remember(refusedBefore, willAskAgain) != refusedBefore)
            p.edit().putBoolean(permission, true).apply();
        if (a.isFinishing() || a.isDestroyed()) return;
        if (!PermissionAsk.blocked(refusedBefore, willAskAgain)) {
            Toast.makeText(a, toast, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            new AlertDialog.Builder(a, Ui.of(a).dialogTheme())
                    .setTitle(R.string.permission_off_title)
                    .setMessage(message)
                    .setPositiveButton(R.string.open_settings, (d, w) -> openAppSettings(a, toast))
                    .setNegativeButton(R.string.close, null)
                    .show();
        } catch (RuntimeException e) {
            // the screen's window went away meanwhile
            Toast.makeText(a.getApplicationContext(), toast, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * {@code permission} was allowed: what was remembered of earlier refusals no longer holds (after a later
     * revoke in Settings, or Android's reset of unused permissions, the first refusal is a first one again).
     */
    static void granted(Context c, String permission) {
        android.content.SharedPreferences p = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
        if (p.contains(permission)) p.edit().remove(permission).apply();
    }

    /** Opens this app's page in the phone's settings (permissions are one tap further); a toast if it cannot. */
    static void openAppSettings(Activity a, int otherwise) {
        try {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (RuntimeException e) {
            // a phone without that page (ActivityNotFoundException): at least say where to look
            Toast.makeText(a, otherwise, Toast.LENGTH_LONG).show();
        }
    }
}
