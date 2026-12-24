package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A text translated on the phone is not sent by itself, whatever way it comes back once there is internet; only the tap
 * "translate it online" sends it. Over the stories (German, English and their Persian), each as it is and broken into
 * lines of several widths, with the made-up network of {@link LookupNetTest}, which counts what it is asked.
 */
public final class StaysOnPhoneTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            if (failures <= 40) System.out.println("FAIL: " + what + " — expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    /** The phone's own translation of any text. */
    static Lookup phone(String q, Lang from, long now) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : from.targets()) rs.add(new Lookup.Result(t, "tel " + t.code + " " + q, new ArrayList<>()));
        return new Lookup(q, from, rs, OnPhone.SERVICE, now);
    }

    /** The app from the text that comes in to the translation on screen; what is Android's own is left out. */
    static final class App {
        final LookupNetTest.Sim sim = new LookupNetTest.Sim((q, from, to, nth) -> online(q, to, true), (q, from, to, nth) -> online(q, to, false));
        final Engine engine = LookupNetTest.engine(sim, false);
        final LookupNetTest.Desk desk;
        /** Where the marks are written down. */
        String marks = "";
        boolean online = true, saves = true;
        /** The translation shown last. */
        String shown = "", service = "";
        /** What is said when the tap brought nothing; and an answer of the services other than the usual ones. */
        String still = "";
        java.util.function.Supplier<LookupNetTest.Reply> instead;

        App() {
            desk = new LookupNetTest.Desk(sim);
            OnPhone.keptBy(() -> marks, m -> marks = m);
            OnPhone.restart(() -> marks);
            LongText.forget();
            Engine.forget();
            engine.fallback = StaysOnPhoneTest::phone;
        }

        LookupNetTest.Reply online(String q, Lang to, boolean google) {
            if (instead != null) return instead.get();
            return online ? LongTextTest.marked(q, to, google) : new LookupNetTest.Reply(5, new java.net.UnknownHostException("no internet"));
        }

        /** The Translate page with this text in the field (or the longer one behind it). */
        void page(String raw, Lang chosen, boolean tapped) {
            String text = LongText.shown(raw, desk.history, LookupNetTest.resolver);
            shown = service = "";
            if (text == null) {
                lookup(Text.clean(Text.collapse(Text.joined(raw))), chosen, tapped);
                return;
            }
            recent(text, LongText.before(text, chosen, desk.history), chosen, tapped);
        }

        void recent(String text, Lookup before, Lang chosen, boolean tapped) {
            LongText t = LongText.open(text, before, tapped, chosen, LookupNetTest.resolver);
            while (!t.complete()) {
                Lookup l = LongText.find(t.part(), tapped);
                if (l == null) try {
                    ScanFlow.Part p = t.part();
                    l = t.ask(p, engine, Services.GOOGLE, sim.now, () -> true, tapped && t.next() == 0);   // (as ScanTranslation)
                    LongText.keep(p, l);
                } catch (Engine.Failure x) {
                    service = "failed" + (x.stays ? ": stays" : "");
                    return;
                }
                t.took(l);
            }
            if (t.lost() != null) still = t.lost().offline ? "no internet" : t.lost().refused ? "wants a pause" : "no answer";
            Lookup whole = t.whole(sim.now);
            if (saves && whole != null) desk.history.add(whole);
            shown = t.in(t.lang.targets()[0]);
            service = t.service();
        }

        /** One line: also the small window, which has the start of a long text. */
        void lookup(String line, Lang chosen, boolean tapped) {
            desk.online = online;
            LookupNetTest.Watch w = new LookupNetTest.Watch(sim, -1);
            LookupRun run = new LookupRun(desk, w, engine, Services.GOOGLE, line, chosen);
            run.online = tapped;
            if (run.begin()) run.ask();
            still = w.still;
            shown = w.shown == null ? "" : w.shown.results.get(0).text;
            service = w.shown == null ? w.last : w.shown.service;
            if (saves) for (Lookup l : w.saved) desk.history.add(l);
        }

        /** The app was ended and is opened again: only files are left. */
        void restart() {
            OnPhone.restart(() -> marks);
            LongText.forget();
            Engine.forget();
            desk.history = new History(desk.file);
        }
    }

    static String wrap(String paragraph, int width) {
        StringBuilder b = new StringBuilder();
        int at = 0;
        for (String w : paragraph.split(" ")) {
            if (at > 0 && at + 1 + w.length() > width) {
                b.append('\n');
                at = 0;
            } else if (at > 0) {
                b.append(' ');
                at++;
            }
            b.append(w);
            at += w.length();
        }
        return b.toString();
    }

    /** The first {@code n} sentences as paragraphs of five. */
    static String text(Stories.Story s, boolean persian, int n, int width) {
        StringBuilder b = new StringBuilder(), p = new StringBuilder();
        for (int i = 0; i < s.lines.size() && i < n; i++) {
            p.append(p.length() > 0 ? " " : "").append(persian ? s.lines.get(i).fa : s.lines.get(i).text);
            if (i % 5 < 4 && i + 1 < s.lines.size() && i + 1 < n) continue;
            b.append(b.length() > 0 ? "\n\n" : "").append(width == 0 ? p : wrap(p.toString(), width));
            p.setLength(0);
        }
        return b.toString();
    }

    /** The tap "translate it online": the services are asked also in their pause (as with "Try again"), and when none answers it is said. */
    static void tapped() {
        String line = "Ich habe morgen einen Termin.", lines = "Ich habe morgen einen Termin.\n\nWir fahren heute mit dem Bus.";
        for (String raw : new String[]{line, lines}) {
            App a = new App();
            a.engine.rests = true;
            a.online = false;
            a.page(raw, null, false);
            eq("", a.still, "nobody asked for the online translation: nothing is said");
            a.page(raw, null, true);
            eq(OnPhone.SERVICE + " no internet", a.service + " " + a.still, "tapped without internet: the phone's, and why");
            a.online = true;
            a.instead = () -> new LookupNetTest.Reply(100, new IOException("http 429"));
            for (int i = 0; i < 3; i++) {
                a.still = "";
                a.sim.asked.clear();
                a.sim.now += Engine.Rest.AGAIN + 10_000;
                a.page(raw, null, true);
                ok(!a.sim.asked.isEmpty(), "tapped, time " + (i + 1) + ", in the services' pause: asked all the same");
                eq(OnPhone.SERVICE + " wants a pause", a.service + " " + a.still, "tapped in the pause: the phone's, and why");
            }
            ok(OnPhone.stays(raw), "it did not come: the text stays on the phone still");
            a.instead = null;
            a.still = "";
            a.sim.now += Engine.Rest.AGAIN + 10_000;
            a.page(raw, null, true);
            eq("Google Translate ", a.service + " " + a.still, "tapped again when the service is back: Google's, and nothing more is said");
        }
    }

    static void ways(String raw, Lang lang, String what) {
        App a = new App();
        a.online = false;
        a.page(raw, null, false);
        eq(OnPhone.SERVICE, a.service, what + ": without internet the phone translates");
        a.online = true;
        a.sim.asked.clear();
        stay(a, raw, lang, what);
        a.restart();
        stay(a, raw, lang, what + ", the app opened again");
        // "Save looked-up words" is off, or Recent has none of it any more
        a.desk.history.clear();
        a.saves = false;
        a.restart();
        stay(a, raw, lang, what + ", not in Recent");
        a.engine.fallback = null;
        a.restart();
        a.page(raw, null, false);
        ok(a.shown.isEmpty() && a.sim.asked.isEmpty(), what + ": the phone cannot any more: nothing is sent " + a.service);
        a.engine.fallback = StaysOnPhoneTest::phone;
        a.saves = true;
        a.page(raw, null, false);
        // the tap sends it, and from then on it is an online text
        a.page(raw, null, true);
        ok(!a.sim.asked.isEmpty(), what + ": tapped: asked");
        eq("Google Translate", a.service, what + ": tapped: Google's");
        ok(!OnPhone.stays(raw), what + ": may be sent now");
        // (one too long for Recent is asked for anew when it is opened again)
        if (LongText.of(raw, null, LookupNetTest.resolver).length > LongText.KEPT) return;
        int phones = 0;
        for (Lookup l : a.desk.history.items()) if (OnPhone.is(l)) phones++;
        eq("1 0", a.desk.history.items().size() + " " + phones, what + ": once in Recent, online");
        int asked = a.sim.asked.size();
        a.page(raw, null, false);
        a.restart();
        a.page(raw, null, false);
        a.page(a.desk.history.items().get(0).query, lang, false);
        eq(asked, a.sim.asked.size(), what + ": and not asked for again");
        eq(1, a.desk.history.items().size(), what + ": nor twice in Recent");
    }

    /** Every way the text comes back. */
    static void stay(App a, String raw, Lang lang, String what) {
        String line = Text.collapse(Text.joined(raw)), start = Text.clean(line);
        List<String[]> in = new ArrayList<>(Arrays.asList(new String[]{"shared again", raw}, new String[]{"with other line ends", raw.replace("\n", "\r\n")},
                new String[]{"one line in the field", line}));
        Lookup kept = a.desk.history.findText(raw);
        if (kept != null) in.add(new String[]{"from the widget", kept.query});
        for (String[] w : in) for (Lang chosen : new Lang[]{null, lang, lang == Lang.DE ? Lang.EN : Lang.DE}) {
            a.page(w[1], chosen, false);
            ok(a.shown.contains("tel "), what + ", " + w[0] + ", " + chosen + ": the phone's translation: " + a.service);
        }
        if (kept != null) {
            a.recent(kept.query, kept, null, false);
            ok(a.shown.contains("tel "), what + ", from Recent: the phone's translation");
        }
        for (Lang chosen : new Lang[]{null, lang}) {
            a.lookup(start, chosen, false);
            ok(a.shown.contains("tel "), what + ", small window, " + chosen + ": the phone's translation: " + a.service);
        }
        eq("[]", a.sim.asked.toString(), what + ": nothing is sent");
        a.sim.asked.clear();
    }

    /** What 2.08 kept of a letter: its start as one line; and no marks. */
    static void old(String raw, Lang lang, String what) {
        App a = new App();
        String start = Text.clean(Text.collapse(raw));
        a.desk.history.add(phone(start, lang, 1));
        a.marks = "";
        a.restart();
        ok(!a.marks.isEmpty(), what + ": an old entry is marked when Recent is read");
        for (int i = 0; i < 2; i++) {
            a.page(raw, null, false);
            a.page(Text.collapse(Text.joined(raw)), null, false);
            a.page(start, null, false);
            a.lookup(Text.clean(Text.joined(raw)), null, false);
            ok(a.shown.contains("tel "), what + ": old entry, the phone's translation");
            eq("[]", a.sim.asked.toString(), what + ": old entry, nothing is sent");
            a.sim.asked.clear();
            a.restart();
        }
    }

    static void flows(String raw, Lang lang, String what) {
        LongText t = LongText.of(raw, null, LookupNetTest.resolver);
        if (!LongText.kept(t.text)) return;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang to : t.lang.targets()) rs.add(new Lookup.Result(to, "x", new ArrayList<>()));
        LongText again = LongText.open(t.text, new Lookup(t.text, t.lang, rs, OnPhone.SERVICE, 1), false, null, LookupNetTest.resolver);
        eq(t.text, again.text, what + ": the kept lines stay");
        ok(again.complete(), what + ": and nothing is to be asked");
    }

    // ------------------------------------------------------------------ single cases

    static void rule() {
        App a = new App();
        String letter = "Sehr geehrte Frau Muster,\nIhr Befund ist da. Bitte rufen Sie uns an.";
        eq(false, OnPhone.stays(letter), "a new text");
        OnPhone.keep(phone(letter, Lang.DE, 1));
        for (String s : new String[]{letter, Text.clean(letter), letter.toUpperCase(java.util.Locale.ROOT), letter.replace("rufen", "ru-\nfen"), " " + letter + "\n\n", letter.replace(",", " ,")})
            eq(true, OnPhone.stays(s), "the same text: " + s);
        for (String s : new String[]{letter + " Danke.", "Ihr Befund ist da. Bitte rufen Sie uns an.", "Befund", "", null}) eq(false, OnPhone.stays(s), "another one: " + s);
        ok(a.marks.length() > 5 && !a.marks.contains("efund"), "no text is written down: " + a.marks);
        // the text of a page with its address, which the small window leaves out
        String link = "Ihr Termin ist am Montag um neun: https://www.example.org/t/17";
        OnPhone.keep(phone(Text.clean(Text.withoutLinks(link)), Lang.DE, 1));
        eq(true, OnPhone.stays(link), "with its link");
        // a form has few letters at its start
        StringBuilder form = new StringBuilder("Name und Vorname des Kindes\n");
        for (int i = 0; i < 30; i++) form.append("Punkt ").append(i).append(" ..............................\n");
        OnPhone.keep(phone(Text.clean(Text.joined(form.toString())), Lang.DE, 1));
        eq(true, OnPhone.stays(form.toString()), "a form of which the window had the start");
        OnPhone.allow(form.toString());
        eq(false, OnPhone.stays(Text.clean(Text.joined(form.toString()))), "asked for online");
        // "Clear history": nothing stays written down, but what may still be in the field is not sent
        OnPhone.forget();
        eq("", a.marks, "Clear history");
        eq(true, OnPhone.stays(letter), "still open on the screen");
        OnPhone.restart(() -> a.marks);
        eq(false, OnPhone.stays(letter), "the app ended");
        OnPhone.stayNow(letter);
        eq("true ", OnPhone.stays(letter) + " " + a.marks, "opened again with the text in its field, which had stayed");
        for (int i = 0; i < OnPhone.MARKS + 20; i++) OnPhone.keep(phone("Das ist der Satz Nummer " + i, Lang.DE, 1));
        eq(OnPhone.MARKS, a.marks.split(" ").length, "not without end");
        OnPhone.restart(() -> a.marks);
        eq("false true", OnPhone.stays("Das ist der Satz Nummer 3") + " " + OnPhone.stays("Das ist der Satz Nummer 510"), "the oldest are forgotten");
    }

    /** The internet comes back in the middle of a letter; a sentence tapped in a text; words and short phrases. */
    static void between() {
        App a = new App();
        String text = LongTextTest.persian(30);
        a.online = false;
        LongText t = LongText.open(text, null, false, null, LookupNetTest.resolver);
        try {
            t.took(t.ask(t.part(), a.engine, Services.GOOGLE, 1, () -> true, false));
            a.online = true;
            a.sim.asked.clear();
            while (!t.complete()) t.took(t.ask(t.part(), a.engine, Services.GOOGLE, 1, () -> true, false));
        } catch (Engine.Failure x) {
            ok(false, "the rest of a letter: " + x);
        }
        eq("[]", a.sim.asked.toString(), "the rest of a letter stays too");
        LongText on = LongText.open(text, null, true, null, LookupNetTest.resolver);
        final int[] n = {0};
        a.engine.fallback = null;
        try {
            while (!on.complete()) {
                on.took(on.ask(on.part(), a.engine, Services.GOOGLE, 1, () -> true, false));
                n[0]++;
            }
        } catch (Engine.Failure x) {
            ok(false, "tapped: " + x);
        }
        eq(2 * n[0], a.sim.asked.size(), "tapped: each part is asked for");
        // a scanned page
        a = new App();
        a.online = false;
        String page = "Bitte bringen Sie Ihren Ausweis und die Unterlagen mit.";
        t = LongText.page(page, Lang.DE, LookupNetTest.resolver);
        try {
            t.took(t.ask(t.part(), a.engine, Services.GOOGLE, 1, () -> true, false));
            a.online = true;
            a.sim.asked.clear();
            t = LongText.page(page, Lang.DE, LookupNetTest.resolver);
            ok(t.stays(), "a page translated before");
            t.took(t.ask(t.part(), a.engine, Services.GOOGLE, 1, () -> true, false));
            eq("[]", a.sim.asked.toString(), "a page scanned again");
            t = t.online(Lang.DE, LookupNetTest.resolver);
            t.took(t.ask(t.part(), a.engine, Services.GOOGLE, 1, () -> true, false));
            eq("Google Translate", t.service(), "a page, tapped");
        } catch (Engine.Failure x) {
            ok(false, "a page: " + x);
        }
        // a word or a short phrase is asked again: its online answer is richer
        a = new App();
        a.online = false;
        a.lookup("im Moment nicht", null, false);
        a.online = true;
        a.sim.asked.clear();
        a.lookup("im Moment nicht", null, false);
        ok(!a.sim.asked.isEmpty(), "a phrase is asked again");
        // an engine without the phone (a sheet's) sends nothing either
        OnPhone.keep(phone(page, Lang.DE, 1));
        a.sim.asked.clear();
        a.engine.fallback = null;
        try {
            a.engine.translate(page, Lang.DE, Services.GOOGLE, 1);
            ok(false, "no answer is expected");
        } catch (Engine.Failure x) {
            ok(x.stays && !x.offline && a.sim.asked.isEmpty(), "said why: " + x + " " + a.sim.asked);
        }
    }

    public static void main(String[] args) throws Exception {
        LookupNetTest.load();
        LongTextTest.r = LookupNetTest.resolver;
        rule();
        tapped();
        between();
        int texts = 0;
        long from = System.nanoTime();
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            List<Stories.Story> all = Stories.read(new FileInputStream(LookupNetTest.A + "stories_" + l.code + ".txt"));
            int step = Integer.getInteger("step", 12);
            for (int i = 0; i < all.size(); i += step) for (int persian = 0; persian < 2; persian++) for (int width : new int[]{0, 35, 45, 60, 75}) {
                Stories.Story s = all.get(i);
                Lang lang = persian == 1 ? Lang.FA : l;
                for (int n : new int[]{2, 200}) {
                    String raw = text(s, persian == 1, n, width), what = s.title + " " + lang + " " + n + " sentences, " + (width == 0 ? "as it is" : "lines of " + width);
                    ways(raw, lang, what);
                    old(raw, lang, what);
                    texts++;
                }
            }
            for (Stories.Story s : all) for (int persian = 0; persian < 2; persian++) for (int width : new int[]{0, 25, 35, 45, 60, 75})
                flows(text(s, persian == 1, 200, width), persian == 1 ? Lang.FA : l, s.title + ", lines of " + width);
        }
        System.out.println(texts + " texts, " + (System.nanoTime() - from) / 1_000_000_000L + " s");
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
