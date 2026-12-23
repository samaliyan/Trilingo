package io.github.samaliyan.trilingo;

/**
 * How a page of the app is shown when it is asked for from outside (a widget, the small window's "Open in
 * Trilingo", the reminder, the bubble's notification): so that no page the user left open is closed (a test, a
 * lesson, a typed text), Back leads to where they were, and repeated taps make no pile of equal pages. The
 * steps are taken by {@link DoorActivity}. Pure Java.
 */
final class WayIn {
    private WayIn() {
    }

    /** What is asked for: the app as it was left; Translate to type, to speak or with a word; a tab; a page. */
    static final int APP = 0, TYPE = 1, SPEAK = 2, WORD = 3, LEARN = 4, PRACTICE = 5, ME = 6, REVIEW = 7, SCAN = 8, READ = 9;
    static final int COUNT = 10;

    /**
     * The page in front in the app: none (the app is not open), Translate as the tab, Translate opened over another
     * page (no tab bar), another tab with its tab bar in view (nothing begun on it), the very page asked for, any other
     * page (a lesson, a test, a text, the settings), or the introduction with its questions not answered yet.
     */
    static final int NOTHING = 0, TRANSLATE_TAB = 1, TRANSLATE_PAGE = 2, TAB = 3, ASKED = 4, PAGE = 5, INTRO = 6;

    /**
     * STAY: the app comes to the front as it was left. FIRST: the page is made, the first one (as a tab when it is
     * one). AS_TAB: as a tap on the tab bar: the tab is brought to the front as it was left. ON_TOP: the open page of
     * that kind comes to the front (made when there is none) without a tab bar, Back goes to the page in front
     * before. NEW: a page more on top, Back the same.
     */
    static final int STAY = 0, FIRST = 1, AS_TAB = 2, ON_TOP = 3, NEW = 4;

    /**
     * What is opened for {@code asked} while the introduction's questions are not answered ({@code asking}): the app,
     * which asks them, or goes on where they are open ({@code open}: somewhere in the app, a level test above them) —
     * no tab or empty Translate over them. A word or a text is shown at once, as one shared from another app is.
     */
    static int asked(int asked, boolean asking, boolean running, boolean open) {
        return asking && (open || !running) && asked != WORD && asked != READ ? APP : asked;
    }

    /**
     * The app icon made a second Translate above the pages of the app's own task, as Android does when a widget or
     * the small window began that task: it closes at once, so the app is seen as it was left. Not for the first page
     * of a task, one made anew, nor one a launcher put into a task that is not the app's: closed, it would show nothing.
     */
    static boolean onlyForward(boolean madeAnew, boolean root, boolean icon, boolean ownTask) {
        return icon && ownTask && !madeAnew && !root;
    }

    /**
     * Whether a page opened is a tab (tab bar; Back leaves the app). {@code said}: what the app itself says, 1 for a tab,
     * -1 for a page above another one, 0 for nothing. The -1 counts more than {@code newTask}: Android adds that
     * itself when the door is gone already (two quick taps).
     */
    static boolean tab(boolean root, int said, boolean newTask) {
        return root || said > 0 || said == 0 && newTask;
    }

    /** The same for a page that was a tab or not ({@code was}) and is brought to the front. The app icon only brings the app forward. */
    static boolean tabNow(boolean was, boolean root, boolean icon, int said, boolean newTask) {
        if (icon) return was;
        return said < 0 ? was && root : was || said > 0 || newTask;
    }

    /** The same for a page made anew (dark mode, text size, the app ended by Android): as it was last, whatever it was first opened as. */
    static boolean tabAgain(boolean was, boolean root) {
        return was || root;
    }

    /** Intent.FLAG_ACTIVITY_NEW_TASK, NEW_DOCUMENT and MULTIPLE_TASK. */
    private static final int NEW_TASK = 0x10000000, NEW_DOCUMENT = 0x00080000, MULTIPLE_TASK = 0x08000000;

    /**
     * The flags the page for a text from another app is opened with, from those the text came with ({@code came}). Share
     * asks for a task of its own, but Android tells only the page that takes the text ({@link TextMenuActivity}).
     */
    static int textFlags(int came) {
        return (came & NEW_DOCUMENT) != 0 ? NEW_TASK | NEW_DOCUMENT | MULTIPLE_TASK : 0;
    }

    /** A page opened with {@code flags} is alone in a task of its own: other tabs are opened in the app's task. */
    static boolean guest(int flags) {
        return (flags & NEW_DOCUMENT) != 0;
    }

    /** Two taps on the same thing reach the door together when the app starts slowly: the second is the first one again. */
    static final long TWICE = 700;

    static boolean again(int asked, String text, long now, int lastAsked, String lastText, long last) {
        return asked == lastAsked && now >= last && now - last < TWICE && java.util.Objects.equals(text, lastText);
    }

    /**
     * Whether a text in Translate is put aside when what is asked for takes its place, so that Back brings it back:
     * one typed there ({@code typedHere}; not a word a widget brought), but not one Recent has, nor a word or short
     * phrase whose answer is shown ({@code answered}: Recent has it as it was read, hous as house, das Haus as Haus),
     * nor marks alone.
     */
    static boolean putAside(String typed, boolean typedHere, boolean answered, boolean inRecent) {
        String t = Text.clean(typed);
        if (!typedHere || inRecent || t.codePoints().noneMatch(Character::isLetterOrDigit)) return false;
        return !answered || t.split(" ").length > 3;
    }

    /** The page opened by {@code step} lies above one that is not a tab: what is opened from it does too, not as a tab. */
    static boolean over(int step, int front) {
        return (step == ON_TOP || step == NEW) && front != TAB && front != TRANSLATE_TAB;
    }

    /** {@code translatePage}: a Translate page without a tab bar is open somewhere in the app: it is used again. */
    static int step(int asked, int front, boolean translatePage) {
        if (front == NOTHING) return FIRST;
        // (the questions first, but a word or a text asked for is shown: Back leads to the questions)
        if (front == INTRO) return asked == WORD || asked == READ ? NEW : STAY;
        boolean tabs = front == TRANSLATE_TAB || front == TAB;
        switch (asked) {
            case TYPE:
            case SPEAK:
            case WORD:
                return tabs ? AS_TAB : front == TRANSLATE_PAGE || translatePage ? ON_TOP : NEW;
            case LEARN:
                return front == ASKED ? STAY : tabs ? AS_TAB : ON_TOP;
            case PRACTICE:
            case ME:
                // (a test or a text is open: that first; its Back leads to the tabs)
                return tabs ? AS_TAB : STAY;
            case REVIEW:
            case SCAN:
                return ON_TOP;                      // also when it is in front: it is told of the tap
            case READ:
                return front == ASKED ? STAY : NEW;
            default:
                return STAY;
        }
    }
}
