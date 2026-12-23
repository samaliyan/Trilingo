package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.TimeZone;

/**
 * What reaches the app from outside its own pages (2.09): the way in from a widget, the small window or the reminder
 * closes nothing left open; the reminder comes once a day at its time; the bubble keeps its side on a turned phone; a
 * selected text of several lines, a word with a mark; the languages shown on the Word card.
 */
public final class OutsideTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    public static void main(String[] args) throws IOException {
        waysIn();
        icon();
        quickTaps();
        madeAnew();
        shared();
        linksOver();
        introduction();
        reminder();
        bubble();
        lines();
        marks();
        card();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ the way in

    /** A page of the app's task as Android holds it. {@code begun}: something on it would be lost if it were closed. */
    static final class Page {
        final String kind;
        boolean tab;
        final boolean begun;
        /** Put above another page by the door (EXTRA_TAB false). */
        boolean over;

        Page(String kind, boolean tab, boolean begun) {
            this.kind = kind;
            this.tab = tab;
            this.begun = begun;
        }

        @Override public String toString() {
            return kind + (tab ? "*" : "") + (begun ? "!" : "");
        }
    }

    static final String[] ASKED = {"", "Translate", "Translate", "Translate", "Learn", "Practice", "Me", "Review", "Scan", "Reader"};

    /** The pages open: "Translate* Me* Test!" (*: with the tab bar, !: something begun on it). */
    static List<Page> pages(String s) {
        List<Page> out = new ArrayList<>();
        for (String p : s.split(" ")) if (!p.isEmpty()) out.add(new Page(p.replaceAll("[*!]", ""), p.contains("*"), p.contains("!")));
        return out;
    }

    static Page front(List<Page> pages) {
        return pages.isEmpty() ? null : pages.get(pages.size() - 1);
    }

    static int kind(Page p, int asked) {
        if (p == null) return WayIn.NOTHING;
        if (p.kind.equals("Translate")) return p.tab ? WayIn.TRANSLATE_TAB : WayIn.TRANSLATE_PAGE;
        if (p.kind.equals(ASKED[asked])) return WayIn.ASKED;
        return p.kind.equals("Introduction") ? WayIn.INTRO : p.tab && !p.begun ? WayIn.TAB : WayIn.PAGE;
    }

    /** What DoorActivity does with the step, as Android carries it out: a page brought to the front is the one nearest to it. */
    static void open(List<Page> pages, int asked, boolean asking) {
        open(pages, asked, asking, false);
    }

    /** {@code newTask}: Android adds NEW_TASK to the page's intent, the door being gone already. */
    static void open(List<Page> pages, int asked, boolean asking, boolean newTask) {
        boolean questions = false;
        for (Page p : pages) questions |= p.kind.equals("Introduction");
        asked = WayIn.asked(asked, asking, !pages.isEmpty(), questions);
        Page nearest = null, translate = null;
        for (Page p : pages) {
            if (p.kind.equals(ASKED[asked])) nearest = p;
            if (p.kind.equals("Translate")) translate = p;
        }
        int front = kind(front(pages), asked), step = WayIn.step(asked, front, translate != null && !translate.tab);
        if (step == WayIn.STAY) return;
        boolean first = pages.isEmpty(), over = WayIn.over(step, front);
        int said = asked >= WayIn.REVIEW ? over ? -1 : 0 : step == WayIn.FIRST || step == WayIn.AS_TAB ? 1 : -1;
        String kind = ASKED[asked].isEmpty() ? "Translate" : ASKED[asked];
        if (nearest != null && (step == WayIn.AS_TAB || step == WayIn.ON_TOP)) {
            pages.remove(nearest);
            pages.add(nearest);
            if (asked < WayIn.REVIEW) nearest.tab = WayIn.tabNow(nearest.tab, pages.size() == 1, false, said, newTask && nearest.kind.equals("Translate"));
        } else pages.add(nearest = new Page(kind, asked < WayIn.REVIEW && WayIn.tab(first, said, newTask), false));
        if (said != 0) nearest.over = said < 0;
    }

    /** The app icon: the app's task comes forward; begun by a widget, a Translate is added to it, or told when it is in front. */
    static void icon(List<Page> pages, boolean byWidget) {
        if (pages.isEmpty()) pages.add(new Page("Translate", true, false));
        else if (byWidget && front(pages).kind.equals("Translate"))
            front(pages).tab = WayIn.tabNow(front(pages).tab, pages.size() == 1, true, 0, true);
        else if (byWidget && !WayIn.onlyForward(false, false, true, true)) pages.add(new Page("Translate", WayIn.tab(false, 0, true), false));
    }

    static final String[] BEGUN = {"Translate*", "Translate* Learn*!", "Translate* Me* Test!", "Translate* Practice* Check!", "Translate* Practice* Review!",
            "Translate* Scan!", "Translate* Practice* Test! Translate", "Translate* Learn*! Translate", "Translate* Me* Settings", "Translate* Introduction!"};

    /** The app icon, the app begun by a widget: the pages as they were left, and Back as before. */
    static void icon() {
        for (String state : BEGUN) for (int taps = 1; taps <= 2; taps++) {
            List<Page> pages = pages(state);
            String before = pages.toString();
            for (int i = 0; i < taps; i++) icon(pages, true);
            eq(before, pages.toString(), "the app icon, begun by a widget [" + state + "], " + taps);
            for (int asked = 0; asked < WayIn.COUNT; asked++) {
                List<Page> more = pages(state);
                open(more, asked, state.contains("Introduction"));
                before = more.toString();
                icon(more, true);
                eq(before, more.toString(), "the app icon after " + asked + " [" + state + "]");
            }
        }
        // opened when it must be: nothing else is there to be seen
        eq(false, WayIn.onlyForward(false, true, true, true), "the very first page of the app");
        eq(false, WayIn.onlyForward(false, false, true, false), "put into the task of a launcher or the installer");
        eq(false, WayIn.onlyForward(true, false, true, true), "made anew after the app was ended");
        eq(false, WayIn.onlyForward(false, false, false, true), "a word or another action");
    }

    /** Two quick taps: the door of the first is gone when it opens the page. */
    static void quickTaps() {
        for (String state : BEGUN) for (int asked = 0; asked < WayIn.COUNT; asked++) {
            boolean asking = state.contains("Introduction");
            List<Page> pages = pages(state), once = pages(state);
            open(once, asked, asking);
            open(pages, asked, asking, true);
            eq(once.toString(), pages.toString(), "NEW_TASK added by Android [" + state + "] asked " + asked);
            Page before = front(pages(state));
            if (before.begun && !before.kind.equals(front(pages).kind)) {
                back(pages);
                eq(before.kind, front(pages) == null ? null : front(pages).kind, "Back after two taps [" + state + "] asked " + asked);
            }
        }
        eq(true, WayIn.again(WayIn.WORD, "Haus", 1300, WayIn.WORD, "Haus", 1000), "the same word twice at once");
        eq(true, WayIn.again(WayIn.TYPE, null, 1300, WayIn.TYPE, null, 1000), "the search bar twice at once");
        eq(false, WayIn.again(WayIn.WORD, "Tisch", 1300, WayIn.WORD, "Haus", 1000), "another word");
        eq(false, WayIn.again(WayIn.SPEAK, null, 1300, WayIn.TYPE, null, 1000), "another button");
        eq(false, WayIn.again(WayIn.TYPE, null, 3000, WayIn.TYPE, null, 1000), "later");
        eq(false, WayIn.again(WayIn.TYPE, null, 100, WayIn.TYPE, null, 1000), "after a restart of the phone's clock");
    }

    /** Dark mode, another text size, or the app ended by Android: a page over a test still leads back to it. */
    static void madeAnew() {
        for (String state : BEGUN) for (int asked = 0; asked < WayIn.COUNT; asked++) {
            List<Page> pages = pages(state), same = pages(state);
            open(pages, asked, state.contains("Introduction"));
            open(same, asked, state.contains("Introduction"));
            for (int i = 0; i < pages.size(); i++) pages.get(i).tab = WayIn.tabAgain(pages.get(i).tab, i == 0 && pages.size() == 1);
            eq(same.toString(), pages.toString(), "made anew [" + state + "] asked " + asked);
        }
        // Learn, once opened from the tab bar, brought over a test by the reminder
        List<Page> pages = pages("Translate* Learn* Me* Test!");
        open(pages, WayIn.LEARN, false);
        eq("[Translate*, Me*, Test!, Learn]", pages.toString(), "the reminder over a test");
        front(pages).tab = WayIn.tabAgain(front(pages).tab, false);
        back(pages);
        eq("[Translate*, Me*, Test!]", pages.toString(), "made anew, then Back");
        eq(true, WayIn.tabAgain(false, true), "alone in the app: a tab, with the way to the others");
    }

    /** A long text shared from another app: a task of its own; a tab tapped there is opened in the app. */
    static void shared() {
        int share = 0x10000000 | 0x00080000 | 0x08000000;
        eq(share, WayIn.textFlags(share), "a shared text: a task of its own");
        eq(true, WayIn.guest(WayIn.textFlags(share)), "and known as such on its page");
        eq(0, WayIn.textFlags(0), "the text menu: in the task of the app it was chosen in");
        eq(false, WayIn.guest(WayIn.textFlags(0x10000000)), "opened by a new task alone");
        for (int asked : new int[]{WayIn.LEARN, WayIn.PRACTICE, WayIn.ME}) for (String state : BEGUN) {
            List<Page> app = pages(state), text = pages("Translate*");
            List<Page> where = WayIn.guest(WayIn.textFlags(share)) ? app : text;
            open(where, asked, state.contains("Introduction"));
            eq("[Translate*]", text.toString(), "the text stays alone, asked " + asked);
            int learn = 0;
            for (Page p : app) if (p.kind.equals("Learn")) learn++;
            for (Page p : text) if (p.kind.equals("Learn")) learn++;
            eq(true, learn <= 1, "one Learn page, not two that ask the same words [" + state + "]");
            kept(state, app, "a tab from the shared text, asked " + asked);
        }
    }

    /** "Open Translate" in a page above a test (Review with nothing to review, then Saved words): Back leads to the test. */
    static void linksOver() {
        for (String state : new String[]{"Translate* Me* Test!", "Translate* Practice* Check!", "Translate* Learn*!"})
            for (int asked : new int[]{WayIn.REVIEW, WayIn.LEARN, WayIn.WORD}) {
                List<Page> pages = pages(state);
                Page before = front(pages);
                open(pages, asked, false);
                if (front(pages) == before) continue;
                Page from = front(pages);
                eq(true, from.over, "put above " + state + " by the door, asked " + asked);
                pages.add(new Page("Translate", !from.over, false));
                back(pages);
                back(pages);
                eq(before, front(pages), "Back twice from Translate [" + state + "] asked " + asked);
            }
        List<Page> pages = pages("Translate* Practice*");
        open(pages, WayIn.REVIEW, false);
        eq(false, front(pages).over, "above a tab: Translate opens as the tab");
    }

    /** Back, as each page takes it (a question "leave the lesson?" answered with yes). */
    static void back(List<Page> pages) {
        Page p = front(pages);
        if (p.kind.equals("Translate") && p.tab) {
            pages.clear();
        } else if (p.tab) {
            Page t = null;
            for (Page x : pages) if (x.kind.equals("Translate")) t = x;
            if (t != null) pages.remove(t);
            else t = new Page("Translate", true, false);
            t.tab = true;
            pages.add(t);
        } else pages.remove(p);
    }

    /** The introduction's questions open or not answered yet: only a word or a text comes before them. */
    static void introduction() {
        String[] states = {"", "Translate* Introduction!", "Translate* Introduction! Test!", "Translate* Introduction! Translate", "Translate* Introduction! Reader"};
        for (String state : states) for (int asked = 0; asked < WayIn.COUNT; asked++) for (int then = 0; then < WayIn.COUNT; then++) {
            List<Page> pages = pages(state);
            String what = "questions open [" + state + "] asked " + asked + ", " + then, before = pages.toString();
            boolean text = asked == WayIn.WORD || asked == WayIn.READ, more = then == WayIn.WORD || then == WayIn.READ;
            open(pages, asked, true);
            if (!text) eq(state.isEmpty() ? "[Translate*]" : before, pages.toString(), what + ": the app as it was, or Translate, which asks");
            else eq(ASKED[asked], front(pages).kind, what + ": shown at once");
            open(pages, then, true);
            kept(state, pages, what);
            int translate = 0;
            for (Page p : pages) if (p.kind.equals("Translate")) translate++;
            eq(true, translate <= 2, what + ": no pile " + pages);
            // (a Translate opened without a word would begin a second introduction)
            if (!state.isEmpty() && !text && !more) eq(before, pages.toString(), what + ": nothing over the questions");
        }
        for (int asked = 0; asked < WayIn.COUNT; asked++) eq(asked, WayIn.asked(asked, false, false, false), "answered: as asked");
        String text = "Ich habe morgen einen Termin beim Arzt";
        eq(true, WayIn.putAside(text, true, false, false), "a text without an answer yet: Back brings it back");
        eq(true, WayIn.putAside(text, true, true, false), "Recent switched off, or it has only the start");
        eq(false, WayIn.putAside(text, true, true, true), "Recent has it");
        eq(false, WayIn.putAside("hous", true, true, false), "Recent has house");
        eq(false, WayIn.putAside("das Haus", true, true, false), "Recent has Haus");
        eq(true, WayIn.putAside("Haus am See", true, false, false), "no answer: nowhere else");
        eq(false, WayIn.putAside("... !!", true, false, false), "marks alone");
        eq(false, WayIn.putAside("  ", true, false, false), "nothing");
        // a long text put aside for a widget's word, which has no answer yet when a second word comes
        eq(false, WayIn.putAside("Haus", false, false, false), "a word the widget brought does not take its place");
        eq(WayIn.TYPE, WayIn.asked(WayIn.TYPE, true, true, false), "a word looked up first, the questions not open yet: to type");
    }

    static void waysIn() {
        String[] states = {"", "Translate*", "Translate* Learn*", "Translate* Learn*!", "Translate* Practice*", "Translate* Me*",
                "Translate* Me* Test!", "Translate* Me* Settings", "Translate* Practice* Review!", "Translate* Practice* Check!",
                "Translate* Practice* Exercise!", "Translate* Scan!", "Translate* Reader", "Translate* Introduction!", "Translate* Introduction! Test!", "Review!", "Learn*!", "Learn*",
                "Translate* Learn*! Translate", "Translate* Practice* Review! Translate", "Translate* Scan! Translate", "Translate* Learn*! Me* Test!"};
        for (String state : states) {
            boolean asking = state.contains("Introduction");
            for (int asked = 0; asked < WayIn.COUNT; asked++) {
                List<Page> pages = pages(state);
                Page before = front(pages);
                int kind = kind(before, asked);
                String what = "[" + state + "] asked " + asked;
                open(pages, asked, asking);
                kept(state, pages, what);
                Page shown = front(pages);
                eq(true, shown != null, what + ": something is shown");
                // the page asked for is shown, but for a tab while something is begun, and before the introduction's questions
                boolean stays = asked == WayIn.APP || asking && asked != WayIn.WORD && asked != WayIn.READ
                        || (asked == WayIn.PRACTICE || asked == WayIn.ME) && (kind == WayIn.PAGE || kind == WayIn.TRANSLATE_PAGE);
                eq(true, stays ? before == null || shown == before : shown.kind.equals(ASKED[asked]), what + ": shows " + pages);
                // Back leads to the page that was in front, unless that was a tab: then to Translate, or out of the app
                if (before != null && shown != before && !before.tab || before != null && before.begun && shown != before) {
                    List<Page> left = new ArrayList<>(pages);
                    back(left);
                    eq(before, front(left), what + ": Back from " + pages);
                }
                // a second and a third tap make no pile
                int size = pages.size();
                if (asked != WayIn.READ) {
                    open(pages, asked, asking);
                    open(pages, asked, asking);
                    eq(size, pages.size(), what + ": three taps, " + pages);
                }
                // any other way in after it: still nothing closed, no two pages that ask the same words
                for (int then = 0; then < WayIn.COUNT; then++) for (int last = 0; last < WayIn.COUNT; last++) {
                    List<Page> more = pages(state);
                    open(more, asked, asking);
                    open(more, then, asking);
                    open(more, last, asking);
                    kept(state, more, what + ", " + then + ", " + last);
                    int learn = 0, review = 0, scan = 0, translate = 0;
                    for (Page p : more) {
                        if (p.kind.equals("Learn")) learn++;
                        if (p.kind.equals("Review")) review++;
                        if (p.kind.equals("Scan")) scan++;
                        if (p.kind.equals("Translate")) translate++;
                    }
                    if (learn > 1 || review > 1 || scan > 1 || translate > 2) eq("one of each", more.toString(), what + ", " + then + ", " + last);
                }
            }
        }
    }

    /** Every page with something begun on it is still there. */
    static void kept(String state, List<Page> pages, String what) {
        for (Page p : pages(state)) {
            if (!p.begun) continue;
            boolean there = false;
            for (Page x : pages) there |= x.begun && x.kind.equals(p.kind);
            eq(true, there, what + ": " + p.kind + " kept in " + pages);
        }
    }

    // ------------------------------------------------------------------ the daily reminder

    static long at(int year, int month, int day, int hour, int minute) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute);
        return c.getTimeInMillis();
    }

    static void reminder() {
        TimeZone was = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
            int eight = 20 * 60;
            long today = Progress.day(at(2026, 3, 10, 12, 0));
            eq(at(2026, 3, 10, 20, 0), ReminderTime.next(at(2026, 3, 10, 12, 0), eight, 0, 0), "today, later");
            eq(at(2026, 3, 11, 20, 0), ReminderTime.next(at(2026, 3, 10, 20, 4), eight, today, today), "come and shown: tomorrow");
            eq(at(2026, 3, 11, 20, 0), ReminderTime.next(at(2026, 3, 10, 20, 4), eight, today, today - 1), "come, nothing to remind of: tomorrow");
            eq(at(2026, 3, 11, 20, 0), ReminderTime.next(at(2026, 3, 10, 21, 0), eight, 0, 0), "set after its time: tomorrow");
            // the clock is set by the network at 20:04, before the alarm came: not put off to tomorrow
            eq(at(2026, 3, 10, 20, 4), ReminderTime.next(at(2026, 3, 10, 20, 4), eight, today - 1, today - 1), "still on its way: now");
            // shown at 20:00 in Berlin, then a flight to New York, where it is 14:30: not a second one that day
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
            eq(at(2026, 3, 11, 20, 0), ReminderTime.next(at(2026, 3, 10, 14, 30), eight, today, today), "once a day over a change of time zone");
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
            // the clock stood a year ahead for a while: what was written then does not silence the reminder
            eq(at(2026, 3, 10, 20, 0), ReminderTime.next(at(2026, 3, 10, 12, 0), eight, today + 365, today + 365), "after a wrong clock: today");
            // summer time begins in the night to 29 March 2026: at 20:00 by the clock, 23 hours later
            long next = ReminderTime.next(at(2026, 3, 28, 20, 0), eight, Progress.day(at(2026, 3, 28, 20, 0)), 0);
            eq(at(2026, 3, 29, 20, 0), next, "20:00 by the clock");
            eq(23 * 3600_000L, next - at(2026, 3, 28, 20, 0), "23 hours");
            eq(true, ReminderTime.stillDue(at(2026, 3, 10, 20, 0), at(2026, 3, 10, 23, 0)), "late, the same evening");
            eq(false, ReminderTime.stillDue(at(2026, 3, 10, 20, 0), at(2026, 3, 11, 3, 0)), "not in the night");
            eq(true, ReminderTime.stillDue(at(2026, 3, 10, 23, 55), at(2026, 3, 11, 0, 3)), "just after midnight");
            eq(false, ReminderTime.stillDue(at(2026, 3, 10, 20, 0), at(2026, 3, 8, 12, 0)), "the clock was put back");
        } finally {
            TimeZone.setDefault(was);
        }
    }

    // ------------------------------------------------------------------ the bubble

    static void bubble() {
        // a phone of 1080 x 2200, a bubble of 142 px, 16 px from the side, 63 and 126 px kept free above and below
        int w = 1080, h = 2200, size = 142;
        boolean right = BubblePlace.right(922, w, size);
        float part = BubblePlace.part(733, h, size, 63, 126);
        eq(true, right, "at the right side");
        eq(733, BubblePlace.y(part, h, size, 63, 126), "as high as it was left");
        eq(h - size - 16, BubblePlace.x(right, h, size, 16), "turned: at the right side of the wide screen");
        int y = BubblePlace.y(part, w, size, 63, 126);
        eq(true, y >= 63 && y <= w - size - 126, "turned: on the screen, " + y);
        eq(false, BubblePlace.right(16, w, size), "at the left side");
        eq(16, BubblePlace.x(false, h, size, 16), "turned: at the left side");
        // the place a version before 2.09 kept, in pixels of the screen upright, first read on a turned phone
        eq(true, BubblePlace.rightBefore(922, h, w, size), "kept at the right, the phone turned");
        eq(true, BubblePlace.rightBefore(922, w, h, size), "the same upright");
        eq(true, BubblePlace.rightBefore(2042, h, w, size), "kept at the right of the wide screen");
        eq(false, BubblePlace.rightBefore(16, h, w, size), "kept at the left");
        eq(63, BubblePlace.y(BubblePlace.part(-40, h, size, 63, 126), h, size, 63, 126), "dropped over the top");
        eq(h - size - 126, BubblePlace.y(BubblePlace.part(5000, h, size, 63, 126), h, size, 63, 126), "dropped under the bottom");
    }

    // ------------------------------------------------------------------ text from another app

    static void lines() {
        eq("die Wohnung", Text.joined("die Woh-\nnung"), "a word a PDF broke");
        eq("die Wohnung", Text.joined("die Woh-\r\nnung"), "the same, Windows line ends");
        eq("Ein- und Ausgang", Text.joined("Ein-\nund Ausgang"), "a hyphen of its own stays");
        eq("Ich gehe heute nach Hause.", Text.joined("Ich gehe heute\nnach Hause."), "a sentence over two lines");
        eq("Haus", Text.joined("Haus"), "one line");
        eq("", Text.joined(null), "nothing");
        // a message with a link: what it says is translated, the address is not sent
        String[][] messages = {{"Der Kurs fällt heute leider aus. Mehr Infos: https://vhs.de/kurs", "Der Kurs fällt heute leider aus. Mehr Infos:"},
                {"https://vhs.de/kurs Der Kurs fällt aus", "Der Kurs fällt aus"}, {"Schau mal (https://vhs.de/kurs)", "Schau mal"},
                {"https://vhs.de/kurs?id=7&t=geheim", ""}, {"„https://vhs.de/kurs“", ""}, {"Haus", "Haus"}, {null, ""}};
        for (String[] m : messages) {
            String rest = Text.withoutLinks(m[0]);
            eq(m[1], rest.replaceAll("[)“]+$", "").trim(), "beside the link <" + m[0] + ">");
            eq(!m[1].isEmpty(), Text.hasLetter(rest), "something to translate <" + m[0] + ">");
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 60; i++) b.append("Sehr geehrte Damen\n");
        eq(Text.MENU_LONG, Text.menuKind(b.toString()), "a page of text: the app");
        eq(Text.MENU_SHORT, Text.menuKind("Morgen fahren wir mit dem Zug zu meinen Groß-\neltern nach Hamburg."), "a sentence: the small window");
    }

    static final String ASSETS = "app/src/main/assets/";

    static void marks() throws IOException {
        Words en = Words.read(Lang.EN, new FileInputStream(ASSETS + "words_en.txt")), de = Words.read(Lang.DE, new FileInputStream(ASSETS + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(ASSETS + "de_nouns.txt"));
        Resolver r = new Resolver(en, de, nouns, Dict.read(Lang.EN, new FileInputStream(ASSETS + "dict_en.txt")),
                Dict.read(Lang.DE, new FileInputStream(ASSETS + "dict_de.txt")));
        r.learning = Lang.DE;
        String[][] words = {{"Haus,", "Haus"}, {"Haus.", "Haus"}, {"„Haus“", "Haus"}, {"(Haus)", "Haus"}, {"»Haus«", "Haus"}, {"schön!", "schön"},
                {"Woh\u00ADnung", "Wohnung"}, {"Woh\u200Bnung", "Wohnung"}, {"\uFEFFHaus", "Haus"}, {"Haus –", "Haus"}, {"• Haus", "Haus"}, {"Haus*", "Haus"},
                {"\"Haus\"", "Haus"}, {"'Haus'", "Haus"}, {"Haus:", "Haus"}, {"Haus/", "Haus"}, {"der Tisch,", "Tisch"}, {"Häuser,", "Häuser"}};
        for (String[] w : words) {
            Resolver.Prepared p = r.prepare(Text.clean(Text.joined(w[0])), null, null);
            eq(w[1], p.text, "looked up for <" + w[0] + ">");
            eq(r.prepare(w[1], null, null).source, p.source, "language of <" + w[0] + ">, as of the word alone");
        }
        for (String w : new String[]{"it's", "C#", "rock 'n' roll", "Haus-", "E-Mail", "–", "*"})
            eq(w, r.prepare(w, null, null).text, "left as it is: <" + w + ">");
    }

    // ------------------------------------------------------------------ the Word card

    static void card() throws IOException {
        File f = File.createTempFile("notebook", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        long now = 1_000_000_000_000L;
        List<Lookup> recent = new ArrayList<>();
        Lookup l = ResolveTest.lookup("Haus", Lang.DE, "house", "خانه");
        recent.add(l);
        eq("house\nخانه", WordCards.pick(nb, recent, new ArrayList<>(), now, null, false, null).card.back, "all languages");
        eq("house", WordCards.pick(nb, recent, new ArrayList<>(), now, null, false, EnumSet.of(Lang.EN, Lang.DE)).card.back, "Persian switched off");
        eq("house\nخانه", WordCards.pick(nb, recent, new ArrayList<>(), now, null, false, EnumSet.of(Lang.DE)).card.back, "never an empty card");
        nb.save(Lang.DE, "Haus", "house\nخانه", "", now);
        eq("house\nخانه", WordCards.pick(nb, recent, new ArrayList<>(), now, null, false, EnumSet.of(Lang.EN)).card.back, "a saved word keeps the meaning it was saved with");
        eq(Arrays.asList("house", "house\nخانه"), Arrays.asList(Notebook.summary(l.shownIn(EnumSet.of(Lang.EN))), Notebook.summary(l)), "the summary of some languages");
    }
}
