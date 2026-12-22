package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * What Settings → About opens: where the learner's texts go, the sources with their licences ({@link Sources}), and a
 * problem reported on GitHub.
 */
final class About {
    private About() { }

    /** What is sent to whom, and when: a heading and a text each. One entry per service in the code (README, "Privacy"). */
    private static final int[][] PRIVACY = {
            {R.string.privacy_translate, R.string.privacy_translate_text},
            {R.string.privacy_word, R.string.privacy_word_text},
            {R.string.privacy_check, R.string.privacy_check_text},
            {R.string.privacy_speak, R.string.privacy_speak_text},
            {R.string.privacy_scan, R.string.privacy_scan_text},
            {R.string.privacy_reader, R.string.privacy_reader_text},
            {R.string.privacy_update, R.string.privacy_update_text},
            {R.string.privacy_backup, R.string.privacy_backup_text}};

    /** "Where your texts go": one page in plain words. */
    static void privacy(Activity a, Ui ui) {
        Sheet s = new Sheet(a, ui, a.getString(R.string.privacy), null);
        paragraph(a, ui, s, a.getString(R.string.privacy_intro), 15, 0);
        for (int[] p : PRIVACY) {
            TextView h = ui.text(16, ui.text, Ui.MEDIUM);
            h.setText(p[0]);
            if (Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
            s.body.addView(h, margins(ui, 16));
            paragraph(a, ui, s, a.getString(p[1]), 14, 4);
        }
        paragraph(a, ui, s, a.getString(R.string.privacy_tip), 14, 16);
        TextView all = ui.pill(a.getString(R.string.privacy_all), false);
        all.setOnClickListener(Ui.once(v -> open(a, Updater.REPO_URL + "#privacy")));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(16);
        s.body.addView(all, lp);
        s.show();
    }

    private static void paragraph(Activity a, Ui ui, Sheet s, String text, int sp, int top) {
        TextView t = ui.text(sp, ui.sub, Ui.REGULAR);
        t.setText(text);
        t.setLineSpacing(0, 1.25f);
        s.body.addView(t, margins(ui, top));
    }

    private static LinearLayout.LayoutParams margins(Ui ui, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(top);
        return lp;
    }

    /** The sources and licences; a tap opens the source's page, or the licence text that comes with the app. */
    static void sources(Activity a, Ui ui) {
        Sheet s = new Sheet(a, ui, a.getString(R.string.data_sources), null);
        paragraph(a, ui, s, a.getString(R.string.sources_intro), 14, 0);
        for (Sources.Source x : Sources.ALL) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(10));
            row.setMinimumHeight(ui.dp(48));
            row.setBackground(ui.ripple(null, 0));
            TextView name = ui.text(16, ui.accent, Ui.MEDIUM);
            name.setText(x.name);
            TextView about = ui.text(13, ui.sub, Ui.REGULAR);
            about.setText(a.getString(R.string.source_line, x.what, x.licence));
            row.addView(name);
            row.addView(about, margins(ui, 2));
            row.setOnClickListener(Ui.once(v -> {
                if (x.link.startsWith(Sources.ASSET)) licence(a, ui, x);
                else open(a, x.link);
            }));
            s.body.addView(row, margins(ui, 4));
        }
        s.show();
    }

    /** A licence that is in the app itself (the fonts'), as it is. */
    private static void licence(Activity a, Ui ui, Sources.Source x) {
        String text;
        try (InputStream in = a.getAssets().open(x.link.substring(Sources.ASSET.length()))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            text = out.toString("UTF-8");
        } catch (IOException e) {
            return;                                                // part of the app: always there
        }
        Sheet s = new Sheet(a, ui, x.name, null);
        paragraph(a, ui, s, text, 13, 0);
        s.show();
    }

    /** "Report a problem": the browser with a new entry on GitHub, the two versions filled in and nothing else. */
    static void report(Activity a, String version, int code) {
        open(a, UpdateRules.problemUrl(Updater.REPO_URL, version, code, Build.VERSION.RELEASE, Build.VERSION.SDK_INT));
    }

    static void open(Activity a, String url) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException e) {
            Toast.makeText(a, R.string.no_browser, Toast.LENGTH_SHORT).show();
        }
    }
}
