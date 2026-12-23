package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * The door into the app from outside: the widgets, the reminder, the small window and the bubble's notification
 * open the app through it. It comes on top of the pages open in the app's task, sees which one is in front, shows
 * the page asked for as {@link WayIn} says and closes. (An intent straight to the page, as before 2.09, either
 * closed a test or a typed text above Translate, or was not delivered at all when it equalled the one the task
 * was begun with.) Shows nothing itself.
 */
public final class DoorActivity extends Activity {
    private static final String ACTION = "io.github.samaliyan.trilingo.DOOR_";

    /** Opens {@code asked} (one of {@link WayIn}'s); for a page of its own in the app's task, from anywhere. */
    static Intent intent(Context c, int asked) {
        // CLEAR_TOP: the door is never open itself, so nothing is closed; without it Android would not open it when
        // the app's task was begun by an equal intent
        return new Intent(c, DoorActivity.class).setAction(ACTION + asked)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    /** Translate with a word or a text looked up, read as {@code lang} (null: found out from the text); without one, to type. */
    static Intent word(Context c, String text, Lang lang) {
        if (text == null || text.isEmpty()) return intent(c, WayIn.TYPE);
        Intent it = intent(c, WayIn.WORD).putExtra(MainActivity.EXTRA_TEXT, text);
        return lang == null ? it : it.putExtra(MainActivity.EXTRA_LANG, lang.code);
    }

    /** The Reader with a page's address or a text. */
    static Intent read(Context c, String text) {
        return intent(c, WayIn.READ).putExtra(Intent.EXTRA_TEXT, text);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        try {
            if (saved == null) open(getIntent());
        } catch (RuntimeException e) {
            // the page cannot be shown now: the app stays as it is
        }
        finish();
    }

    /** The last thing asked for, for a second tap that comes with it ({@link WayIn#again}). */
    private static int lastAsked = -1;
    private static String lastText;
    private static long last;

    private void open(Intent in) {
        // opened again from the recent apps: what was asked was done then
        int asked = (in.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0 ? WayIn.APP : asked(in.getAction());
        if (in.getBooleanExtra(Reminder.EXTRA_FROM_REMINDER, false)) Reminder.cancel(this);
        String text = in.getStringExtra(asked == WayIn.READ ? Intent.EXTRA_TEXT : MainActivity.EXTRA_TEXT);
        long now = android.os.SystemClock.uptimeMillis();
        boolean again = WayIn.again(asked, text, now, lastAsked, lastText, last);
        lastAsked = asked;
        lastText = text;
        last = now;
        if (again) return;                  // the page is on its way
        int task = getTaskId(), front;
        boolean translatePage, running = !isTaskRoot();
        Activity page = running ? Pages.front(task) : null;
        Store store = new Store(this);
        asked = WayIn.asked(asked, Intro.asks(store.onboarded(), store.introPending(), MainActivity.neverUpdated(this), false), running,
                running && Pages.asking(this, task));
        if (!running) {
            front = WayIn.NOTHING;
            translatePage = false;
        } else if (page != null) {
            front = Pages.kind(page, asked);
            // the same text once more (a second tap on "Read the page")
            if (asked == WayIn.READ && page instanceof ReaderActivity && sameText(page.getIntent(), in)) front = WayIn.ASKED;
            translatePage = Pages.translatePage(this, task);
        } else {
            front = Pages.remembered(this, task, asked)[0];
            translatePage = Pages.translatePage(this, task);
        }
        int step = WayIn.step(asked, front, translatePage);
        if (step == WayIn.STAY) return;
        Intent it = page(asked, in);
        // the page nearest to the front of that kind is used again, not a Learn opened for one drill that is done
        if ((step == WayIn.AS_TAB || step == WayIn.ON_TOP) && !(asked == WayIn.LEARN && Pages.learnIsDone(this, task)))
            it.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (asked < WayIn.REVIEW || WayIn.over(step, front)) it.putExtra(TabBar.EXTRA_TAB, step == WayIn.FIRST || step == WayIn.AS_TAB);
        startActivity(it);
        if (step != WayIn.FIRST) overridePendingTransition(0, 0);
    }

    private static int asked(String action) {
        for (int i = 0; i < WayIn.COUNT; i++) if ((ACTION + i).equals(action)) return i;
        return WayIn.APP;
    }

    private static boolean sameText(Intent a, Intent b) {
        String t = a == null ? null : a.getStringExtra(Intent.EXTRA_TEXT);
        return t != null && t.equals(b.getStringExtra(Intent.EXTRA_TEXT));
    }

    private Intent page(int asked, Intent in) {
        switch (asked) {
            case WayIn.LEARN:
                return new Intent(this, LearnActivity.class);
            case WayIn.PRACTICE:
                return new Intent(this, PracticeHubActivity.class);
            case WayIn.ME:
                return new Intent(this, MeActivity.class);
            case WayIn.REVIEW:
                return new Intent(this, ReviewActivity.class);
            case WayIn.SCAN:
                return new Intent(this, ScanActivity.class).putExtra(ScanActivity.EXTRA_CAMERA, true);
            case WayIn.READ:
                return new Intent(this, ReaderActivity.class).setAction(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, in.getStringExtra(Intent.EXTRA_TEXT));
            default:
        }
        Intent it = MainActivity.internal(this);
        if (asked == WayIn.SPEAK) it.setAction(MainActivity.ACTION_VOICE);
        else if (asked == WayIn.TYPE) it.setAction(MainActivity.ACTION_OPEN);
        else if (asked == WayIn.WORD) {
            it.setAction(MainActivity.ACTION_OPEN).putExtra(MainActivity.EXTRA_TEXT, in.getStringExtra(MainActivity.EXTRA_TEXT));
            for (String x : new String[]{MainActivity.EXTRA_LANG, MainActivity.EXTRA_MEANING})
                if (in.hasExtra(x)) it.putExtra(x, in.getStringExtra(x));
        }
        return it;
    }
}
