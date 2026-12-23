package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The Me tab: the learning profile (the language being learned, the language of the explanations, the level
 * and the new words a day), the saved words, progress, the daily reminder and the settings.
 */
public final class MeActivity extends Activity {
    private Ui ui;
    private Page page;
    private Store store;
    private int themeAtStart, scaleAtStart;
    private ScrollPlace place;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        themeAtStart = store.look();             // the light/dark choice and the style
        scaleAtStart = store.textScale();
        page = new Page(this, ui, getString(R.string.tab_me));
        boolean over = TabBar.overAnother(getIntent());         // above a test: Back leads there, no tab bar
        place = new ScrollPlace(page, saved);
        page.showBack(over);
        if (!over) page.root.addView(new TabBar(this, ui, TabBar.ME));
        // (drawn in onResume, which follows)
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        place.save(out);
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.look() != themeAtStart || store.textScale() != scaleAtStart) {
            recreate();             // changed in Settings
            return;
        }
        build();                    // the level may have changed in Learn, the saved words elsewhere
        DataNotice.onResume(this, ui);
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        DataNotice.onActivityResult(this, request, result, data);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (TabBar.openedAsTab(this)) {
            TabBar.open(this, TabBar.TRANSLATE);       // this tab stays as it is; Translate comes to the front
            return;
        }
        super.onBackPressed();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        // the reminder needs notifications: refused, it could never be seen — say so, with the way to change it
        if (request == Profile.NOTIFICATIONS && results.length > 0 && results[0] != android.content.pm.PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, R.string.learn_reminder_no_notifications, Toast.LENGTH_LONG).show();
    }

    private void build() {
        place.keep();
        LinearLayout c = page.content;
        c.removeAllViews();
        Lang lang = store.learning();
        Course.Track t = Store.course(this).track(lang);

        // the learning profile
        c.addView(header(getString(R.string.profile_section)), Page.full(ui.dp(4), ui.dp(6)));
        LinearLayout profile = new LinearLayout(this);
        profile.setOrientation(LinearLayout.VERTICAL);
        profile.setBackground(ui.round(ui.surface, 18));
        profile.setClipToOutline(true);
        profile.addView(setting(getString(R.string.profile_learning), lang.label,
                v -> Profile.chooseLearning(this, ui, this::build)));
        profile.addView(setting(getString(R.string.profile_explain), GrammarViews.explainName(store.explainLang()),
                v -> Profile.chooseExplain(this, ui, this::build)));
        String level = Profile.level(this, lang);
        profile.addView(setting(getString(R.string.profile_level), getString(R.string.profile_level_value, level, Levels.name(level)),
                v -> Profile.chooseLevel(this, ui, this::build), getString(R.string.learn_change_level)));
        profile.addView(setting(getString(R.string.profile_daily), String.valueOf(t.most),
                v -> Profile.chooseDailyNew(this, ui, this::build)));
        c.addView(profile, Page.full(0, ui.dp(8)));

        // the learner's own things
        c.addView(header(getString(R.string.me_section_mine)), Page.full(ui.dp(14), ui.dp(6)));
        int saved = Store.notebook(this).count(null);
        LinearLayout words = row(Icons.Kind.STAR, getString(R.string.saved_words),
                getResources().getQuantityString(R.plurals.me_saved_n, saved, saved) + " · " + getString(R.string.me_saved_note));
        words.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, NotebookActivity.class))));
        add(c, words);
        LinearLayout progress = row(Icons.Kind.CHART, getString(R.string.progress), getString(R.string.learn_progress_note));
        progress.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ProgressActivity.class))));
        add(c, progress);
        LinearLayout reminder = row(Icons.Kind.BELL, getString(R.string.learn_reminder), Profile.reminderText(this));
        reminder.setOnClickListener(v -> Profile.reminder(this, ui, this::build));
        add(c, reminder);

        // the app
        c.addView(header(getString(R.string.me_section_app)), Page.full(ui.dp(14), ui.dp(6)));
        LinearLayout settings = row(Icons.Kind.SETTINGS, getString(R.string.settings), getString(R.string.me_settings_note));
        settings.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, SettingsActivity.class))));
        add(c, settings);
        TextView about = ui.text(13, ui.sub, Ui.REGULAR);
        about.setText(getString(R.string.me_version, versionName()));
        about.setGravity(Gravity.CENTER);
        c.addView(about, Page.full(ui.dp(10), 0));
    }

    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    private void add(LinearLayout c, View row) {
        c.addView(row, Page.full(0, ui.dp(8)));
    }

    private TextView header(String text) {
        TextView h = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        h.setText(text);
        Ui.heading(h);
        h.setPadding(ui.dp(4), 0, 0, 0);
        return h;
    }

    private View setting(String name, String value, View.OnClickListener click) {
        return setting(name, value, click, null);
    }

    /** One line of the profile: its name, its value under it, and a quiet "Change" (or {@code action}) at the end. */
    private View setting(String name, String value, View.OnClickListener click, String action) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 0), 0));
        r.setPadding(ui.dp(16), ui.dp(10), ui.dp(12), ui.dp(10));
        r.setMinimumHeight(ui.dp(60));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView n = ui.lines(2, 13, ui.sub, Ui.REGULAR);
        n.setText(name);
        texts.addView(n);
        TextView v = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        v.setText(value);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vp.topMargin = ui.dp(2);
        texts.addView(v, vp);
        r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (action != null) {
            TextView b = ui.pill(action, false);
            b.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            b.setClickable(false);            // the whole row is the button
            b.setFocusable(false);
            r.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            ImageView chev = new ImageView(this);
            chev.setImageDrawable(Icons.of(Icons.Kind.CHEVRON, ui.sub));
            chev.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(chev, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        }
        r.setContentDescription(getString(R.string.profile_row_desc, name, value));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(click);
        return r;
    }

    /** A row as in Learn: icon, title, a short note; at least 60 dp tall. */
    private LinearLayout row(Icons.Kind icon, String title, String note) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        ImageView i = new ImageView(this);
        i.setImageDrawable(Icons.of(icon, ui.accent));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        t.setText(title);
        texts.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(note);
        texts.addView(n);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        r.setContentDescription(title + ". " + note);
        r.setClickable(true);
        r.setFocusable(true);
        return r;
    }
}
