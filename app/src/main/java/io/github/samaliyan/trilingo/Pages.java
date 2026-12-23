package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The app's open pages, the one last in front at the end (told by {@link TrilingoApp}): what {@link DoorActivity}
 * asks before it shows a page, and {@link BubbleService} to keep its bubble off the app's own screens. Used on the
 * main thread only.
 */
final class Pages {
    private Pages() {
    }

    private static final List<Activity> OPEN = new ArrayList<>(), STARTED = new ArrayList<>();
    private static final String PREFS = "pages", K_FRONT = "front";

    /** Not pages of the app: the small window (a task of its own) and the two that only hand on. */
    private static boolean page(Activity a) {
        return !(a instanceof BubbleActivity || a instanceof TextMenuActivity || a instanceof DoorActivity);
    }

    /** The kinds of page seen in this process: whether one is open is known then, not taken from what was written down. */
    private static final java.util.Set<Class<?>> SEEN = new java.util.HashSet<>();

    static void created(Activity a) {
        if (page(a)) OPEN.add(a);
    }

    static void started(Activity a) {
        if (a instanceof DoorActivity || a instanceof TextMenuActivity) return;
        STARTED.add(a);
        BubbleService.pagesChanged();
    }

    static void resumed(Activity a) {
        if (OPEN.remove(a)) OPEN.add(a);
        SEEN.add(a.getClass());
    }

    static void stopped(Activity a) {
        if (STARTED.remove(a)) BubbleService.pagesChanged();
    }

    static void destroyed(Activity a) {
        OPEN.remove(a);
    }

    /**
     * True while a screen of the app is in view and the bubble would only cover it: not the settings, where the bubble
     * is switched on (there one sees what was switched on), and not beside another app on a divided screen.
     */
    static boolean cover() {
        for (Activity a : STARTED)
            if (a instanceof BubbleActivity || !(a instanceof SettingsActivity) && !a.isInMultiWindowMode()) return true;
        return false;
    }

    /** The page in front in the task {@code task}, or null: none of it is in memory. */
    static Activity front(int task) {
        for (int i = OPEN.size() - 1; i >= 0; i--) if (of(OPEN.get(i), task)) return OPEN.get(i);
        return null;
    }

    /** The open page of class {@code kind} nearest to the front of the task, or null. */
    static <T extends Activity> T nearest(Class<T> kind, int task) {
        for (int i = OPEN.size() - 1; i >= 0; i--)
            if (kind.isInstance(OPEN.get(i)) && of(OPEN.get(i), task)) return kind.cast(OPEN.get(i));
        return null;
    }

    /** A page of the task was put above another one that is not a tab ({@link TabBar#overAnother}). */
    static boolean overAnother(int task) {
        for (Activity a : OPEN) if (of(a, task) && TabBar.overAnother(a.getIntent()) && !a.isTaskRoot()) return true;
        return false;
    }

    private static boolean of(Activity a, int task) {
        return !a.isFinishing() && !a.isDestroyed() && a.getTaskId() == task;
    }

    /** What the page is for {@link WayIn#step}, asked for {@code asked}. */
    static int kind(Activity a, int asked) {
        if (a instanceof MainActivity) return ((MainActivity) a).isTab() ? WayIn.TRANSLATE_TAB : WayIn.TRANSLATE_PAGE;
        if (asks(a.getClass().getSimpleName(), asked) && !(a instanceof LearnActivity && ((LearnActivity) a).oneIsDone())) return WayIn.ASKED;
        if (a instanceof OnboardingActivity && !new Store(a).onboarded()) return WayIn.INTRO;
        return TabBar.inView(a) ? WayIn.TAB : WayIn.PAGE;
    }

    private static boolean asks(String page, int asked) {
        return asked == WayIn.LEARN ? page.equals(LearnActivity.class.getSimpleName())
                : asked == WayIn.PRACTICE ? page.equals(PracticeHubActivity.class.getSimpleName())
                : asked == WayIn.ME ? page.equals(MeActivity.class.getSimpleName())
                : asked == WayIn.REVIEW ? page.equals(ReviewActivity.class.getSimpleName())
                : asked == WayIn.SCAN && page.equals(ScanActivity.class.getSimpleName());
    }

    /**
     * The app is left: the page in front is written down. Android often ends an app in the background and keeps
     * only the order of its pages, which it does not tell: a tap on a widget hours later finds none in memory.
     */
    static void remember(Context c) {
        if (OPEN.isEmpty()) return;
        Activity a = OPEN.get(OPEN.size() - 1);
        if (a.isFinishing()) return;
        int task = a.getTaskId();
        String rec = task + "\t" + a.getClass().getSimpleName() + "\t" + kind(a, WayIn.APP) + "\t" + translatePage(c, task) + "\t"
                + asking(c, task) + "\t" + learnIsDone(c, task);
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!rec.equals(p.getString(K_FRONT, ""))) p.edit().putString(K_FRONT, rec).apply();
    }

    /** {kind of the page in front, 1: a Translate page is open, 1: the introduction's questions are, 1: {@link #learnIsDone}} as {@link #remember} wrote it for the task; else any page. */
    static int[] remembered(Context c, int task, int asked) {
        String[] f = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_FRONT, "").split("\t", -1);
        if (f.length == 6 && f[0].equals(String.valueOf(task))) {
            try {
                boolean done = Boolean.parseBoolean(f[5]);
                return new int[]{asks(f[1], asked) && !(asked == WayIn.LEARN && done) ? WayIn.ASKED : Integer.parseInt(f[2]), Boolean.parseBoolean(f[3]) ? 1 : 0,
                        Boolean.parseBoolean(f[4]) ? 1 : 0, done ? 1 : 0};
            } catch (NumberFormatException e) {
                // not a record: as if there were none
            }
        }
        return new int[]{WayIn.PAGE, 0, 0, 0};
    }

    /** The introduction is open in the task, its questions not answered yet (a level test or a text may be above it). */
    static boolean asking(Context c, int task) {
        return !new Store(c).onboarded() && (nearest(OnboardingActivity.class, task) != null
                || !SEEN.contains(OnboardingActivity.class) && remembered(c, task, WayIn.APP)[2] == 1);
    }

    /** The Learn page nearest to the front was opened for one drill that is done ({@link LearnActivity#oneIsDone}): not used again. */
    static boolean learnIsDone(Context c, int task) {
        LearnActivity l = nearest(LearnActivity.class, task);
        return l != null ? l.oneIsDone() : !SEEN.contains(LearnActivity.class) && remembered(c, task, WayIn.APP)[3] == 1;
    }

    /**
     * A Translate page without a tab bar is the one nearest to the front of the task. After Android ended the app the
     * pages under the one in front are made again only when they are seen: until then as it was written down.
     */
    static boolean translatePage(Context c, int task) {
        MainActivity m = nearest(MainActivity.class, task);
        return m != null ? !m.isTab() : !SEEN.contains(MainActivity.class) && remembered(c, task, WayIn.APP)[1] == 1;
    }
}
