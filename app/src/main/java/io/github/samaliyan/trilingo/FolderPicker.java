package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.List;

/**
 * The one "Save to" / "Move to folder" list of the app: no folder, each folder with its number of words, and
 * "+ New folder…" last, which asks for the new folder's name (so a folder is never made under a name nobody typed).
 */
final class FolderPicker {
    private FolderPicker() {}

    interface Chosen {
        /** The folder chosen ("" for none). */
        void folder(String name);
    }

    interface Answer {
        void text(String s);
    }

    /**
     * Shows the list titled {@code title}; {@code suggested} is the name offered for a new folder ("" for none).
     * Returns the list, so a screen that closes can close it too.
     */
    static AlertDialog choose(Activity a, Ui ui, Notebook nb, String title, String suggested, Chosen done) {
        List<String> folders = nb.folders();
        String[] items = new String[folders.size() + 2];
        items[0] = a.getString(R.string.no_folder);
        for (int i = 0; i < folders.size(); i++) {
            int n = nb.count(folders.get(i));
            items[i + 1] = folders.get(i) + "  ·  " + a.getResources().getQuantityString(R.plurals.words_n, n, n);
        }
        items[items.length - 1] = a.getString(R.string.new_folder_ask);
        AlertDialog list = new AlertDialog.Builder(a, ui.dialogTheme())
                .setTitle(title)
                .setItems(items, (d, i) -> {
                    if (i == 0) done.folder("");
                    else if (i <= folders.size()) done.folder(folders.get(i - 1));
                    else ask(a, ui, a.getString(R.string.new_folder_title), suggested, R.string.folder_name_hint,
                            name -> done.folder(make(nb, name)));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Runnable release = closesWith(a, list);
        list.setOnDismissListener(x -> release.run());
        return list;
    }

    /**
     * Closes {@code d} when the screen {@code a} goes (closed, or turned): a dialog left open there would be a
     * leaked window. The watch ends with the screen, or when the Runnable returned is run (the dialog closed).
     */
    static Runnable closesWith(Activity a, android.app.Dialog d) {
        android.app.Application app = a.getApplication();
        if (app == null) return () -> { };
        android.app.Application.ActivityLifecycleCallbacks watch = new android.app.Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityDestroyed(Activity x) {
                if (x != a) return;
                app.unregisterActivityLifecycleCallbacks(this);
                if (d.isShowing()) d.dismiss();
            }
            @Override public void onActivityCreated(Activity x, android.os.Bundle b) {}
            @Override public void onActivityStarted(Activity x) {}
            @Override public void onActivityResumed(Activity x) {}
            @Override public void onActivityPaused(Activity x) {}
            @Override public void onActivityStopped(Activity x) {}
            @Override public void onActivitySaveInstanceState(Activity x, android.os.Bundle b) {}
        };
        app.registerActivityLifecycleCallbacks(watch);
        // the dialog closed: the watch ends with it (a screen that stays opens many)
        return () -> app.unregisterActivityLifecycleCallbacks(watch);
    }

    /** Makes the folder {@code name}, or finds the one already of that name (in any case); its name. */
    static String make(Notebook nb, String name) {
        String n = Text.clean(name);
        for (String f : nb.folders()) if (f.equalsIgnoreCase(n)) return f;
        nb.addFolder(n);
        return n;
    }

    /** Asks for a line of text (a folder's name); {@code answer} gets it only when it is not empty. */
    static void ask(Activity a, Ui ui, String title, String value, int hint, Answer answer) {
        ask(a, ui, title, value, hint, false, answer);
    }

    /** As above; {@code lines}: a text that may have several lines (a word's meaning), all of them in sight. */
    static void ask(Activity a, Ui ui, String title, String value, int hint, boolean lines, Answer answer) {
        EditText e = new EditText(a);
        e.setText(value);
        if (hint != 0) e.setHint(hint);
        // the app's colours, not the system theme's (dark text on the app's dark dialog could not be read)
        e.setTextColor(ui.text);
        e.setHintTextColor(ui.sub);
        if (lines) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMaxLines(6);
            e.setSelection(e.length());                 // to add or put right something, not to write it all anew
            Ui.bidi(e);
        } else {
            e.setSingleLine(true);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setImeOptions(EditorInfo.IME_ACTION_DONE);
            e.setSelectAllOnFocus(!value.isEmpty());
        }
        LinearLayout box = new LinearLayout(a);
        box.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // the keyboard goes with the dialog (else it stays up over the list)
        Runnable hide = () -> {
            InputMethodManager im = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(e.getWindowToken(), 0);
        };
        Runnable[] release = {null};
        AlertDialog d = new AlertDialog.Builder(a, ui.dialogTheme())
                .setTitle(title)
                .setView(box)
                .setOnDismissListener(x -> {
                    hide.run();
                    if (release[0] != null) release[0].run();
                })
                .setPositiveButton(android.R.string.ok, (x, w) -> {
                    if (!Text.clean(e.getText().toString()).isEmpty()) answer.text(e.getText().toString());
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        e.setOnEditorActionListener((v, id, ev) -> {
            if (id != EditorInfo.IME_ACTION_DONE) return false;
            d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        // the keyboard comes up with the dialog: the name is typed at once
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        release[0] = closesWith(a, d);
        e.requestFocus();
        // OK only once there is a name
        Runnable okState = () -> d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!Text.clean(e.getText().toString()).isEmpty());
        okState.run();
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) { okState.run(); }
        });
    }
}
