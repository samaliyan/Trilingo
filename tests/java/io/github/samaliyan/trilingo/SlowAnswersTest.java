package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Slow networks and services that refuse: what is right in the end, what is kept, who is asked and when. With the
 * made-up network and clock of {@link LookupNetTest}.
 */
public final class SlowAnswersTest {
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

    static LookupNetTest.Reply google(long ms, String text) {
        return new LookupNetTest.Reply(ms, LookupNetTest.json(text, "de", ""));
    }

    static LookupNetTest.Reply memory(long ms, String text) {
        return new LookupNetTest.Reply(ms, "{\"responseData\":{\"translatedText\":" + Json.quote(text) + "},\"responseStatus\":200}");
    }

    static final LookupNetTest.Server REFUSES = (q, from, to, nth) -> new LookupNetTest.Reply(200, new IOException("http 429")),
            SILENT = (q, from, to, nth) -> new LookupNetTest.Reply(LookupNetTest.NEVER, "");

    // ------------------------------------------------------------------ the wrong meaning is put right

    /** Google alone says حالت for Pulsader (state); asked for "die Pulsader" it says رگ. {@code again}: what that question brings. */
    static LookupNetTest.Server ader(long ms, LookupNetTest.Reply again) {
        return (q, from, to, nth) -> q.startsWith("die ") && again != null ? again : google(ms, to == Lang.EN ? "vein" : q.startsWith("die ") ? "رگ" : "حالت");
    }

    /** A saved word's meaning is looked up while nobody waits: it is the right one, or the word is asked for later. */
    static void cards() {
        for (long ms : new long[]{300, 800, 1600, 2500, 4500}) {
            Engine.How how = patient();
            Lookup l = translate(new LookupNetTest.Sim(ader(ms, null), REFUSES), "Pulsader", how);
            eq("رگ false", fa(l) + " " + how.open, "Pulsader, Google needs " + ms);
        }
        LookupNetTest.Reply[] fails = {new LookupNetTest.Reply(LookupNetTest.NEVER, ""), new LookupNetTest.Reply(100, new IOException("http 429")), new LookupNetTest.Reply(100, "<html>")};
        for (LookupNetTest.Reply r : fails) {
            Engine.How how = patient();
            Lookup l = translate(new LookupNetTest.Sim(ader(300, r), REFUSES), "Pulsader", how);
            eq("حالت true", fa(l) + " " + how.open, "the correction does not come: " + r.error);
        }
        // the correction has nothing to say: that is an answer
        Engine.How how = patient();
        translate(new LookupNetTest.Sim(ader(300, new LookupNetTest.Reply(100, "{\"sentences\":[],\"src\":\"de\"}")), REFUSES), "Pulsader", how);
        eq(false, how.open, "nothing found is settled");
        // Google's answer is waited for as long as it may come
        for (long ms : new long[]{4000, 5500, 7900}) {
            LookupNetTest.Sim sim = new LookupNetTest.Sim((q, from, to, nth) -> LookupNetTest.googles(ms, q, from, to), LookupNetTest.memory("answers"));
            Lookup l = translate(sim, "Geomatiker", patient());
            eq("Google Translate 0", l.service + " " + sim.memoryAsked, "a card, Google needs " + ms);
        }
        for (LookupNetTest.Server g : new LookupNetTest.Server[]{REFUSES, SILENT})
            eq("MyMemory", translate(new LookupNetTest.Sim(g, LookupNetTest.memory("answers")), "Geomatiker", patient()).service, "Google has no answer: the other one's");
    }

    static Engine.How patient() {
        Engine.How h = new Engine.How();
        h.patient = true;
        return h;
    }

    static String fa(Lookup l) {
        return l == null ? null : l.result(Lang.FA).text;
    }

    static Lookup translate(LookupNetTest.Sim sim, String q, Engine.How how) {
        try {
            return LookupNetTest.engine(sim, false).translate(q, Lang.DE, Services.GOOGLE, 1, how);
        } catch (Engine.Failure x) {
            ok(false, q + ": " + x.getCause());
            return null;
        }
    }

    /** On the page the correction may come late; what is kept follows it, and is asked for again when it did not come. */
    static void page() {
        for (long ms : new long[]{300, 1600, 2000, 2500, 3500, 5000}) {
            LookupNetTest.Sim sim = new LookupNetTest.Sim(ader(ms, null), REFUSES);
            LookupNetTest.Watch w = new LookupNetTest.Watch(sim, -1);
            ask(new LookupNetTest.Desk(sim), w, LookupNetTest.engine(sim, false), "Pulsader");
            eq("رگ رگ []", fa(w.shown) + " " + fa(w.saved.get(w.saved.size() - 1)) + " " + w.open, "Pulsader on the page, Google needs " + ms + ": " + w.steps);
        }
        LookupNetTest.Reply[] later = {new LookupNetTest.Reply(LookupNetTest.NEVER, "")};
        LookupNetTest.Sim sim = new LookupNetTest.Sim((q, from, to, nth) -> ader(300, later[0]).reply(q, from, to, nth), REFUSES);
        LookupNetTest.Desk desk = new LookupNetTest.Desk(sim);
        LookupNetTest.Watch w = new LookupNetTest.Watch(sim, -1);
        ask(desk, w, LookupNetTest.engine(sim, false), "Pulsader");
        eq("حالت [pulsader]", fa(w.shown) + " " + w.open, "the correction does not come: not for good");
        desk.history.add(w.saved.get(w.saved.size() - 1));
        desk.stale = w.open;
        later[0] = null;
        LookupNetTest.Watch next = new LookupNetTest.Watch(sim, -1);
        next.open = w.open;
        ask(desk, next, LookupNetTest.engine(sim, false), "Pulsader");
        eq("رگ []", fa(next.shown) + " " + next.open, "looked up again it is put right: " + next.steps);
        int asked = sim.asked.size();
        desk.history.add(next.saved.get(next.saved.size() - 1));
        ask(desk, new LookupNetTest.Watch(sim, -1), LookupNetTest.engine(sim, false), "Pulsader");
        eq(asked, sim.asked.size(), "and then it is kept: nothing is asked");
        // typed on while the correction is on its way
        later[0] = null;
        sim = new LookupNetTest.Sim(ader(1500, null), REFUSES);
        w = new LookupNetTest.Watch(sim, 2200);
        ask(new LookupNetTest.Desk(sim), w, LookupNetTest.engine(sim, false), "Pulsader");
        ok(w.saved.isEmpty() || w.open.contains("pulsader"), "typed on: what was kept meanwhile is not the last word " + w.steps);
    }

    static void ask(LookupNetTest.Desk desk, LookupNetTest.Watch w, Engine e, String typed) {
        LookupRun r = new LookupRun(desk, w, e, Services.GOOGLE, typed, Lang.DE);
        if (r.begin()) r.ask();
    }

    /** A word saved while the wrong meaning was on the page gets the right one; the learner's own stays. */
    static void savedMeanwhile() {
        java.io.File f = new java.io.File(System.getProperty("java.io.tmpdir"), "slow-answers-" + System.nanoTime() + ".json");
        f.deleteOnExit();
        Notebook nb = new Notebook(f);
        Lookup wrong = by("Google Translate", "Pulsader", "vein", "حالت"), right = by("Google Translate", "Pulsader", "vein", "رگ");
        nb.save(Lang.DE, "Pulsader", Notebook.summary(wrong), "Arzt", 1);
        ok(!Answers.follow(nb, by("Google Translate", "Adler", "eagle", "عقاب"), right), "another word was on the page");
        ok(Answers.follow(nb, wrong, right), "the card follows");
        eq(Notebook.summary(right) + " Arzt", nb.get(Lang.DE, "Pulsader").back + " " + nb.get(Lang.DE, "Pulsader").folder, "the right meaning, in its folder");
        nb.save(Lang.DE, "Husten", "mein Wort", "", 1);
        ok(!Answers.follow(nb, by("Google Translate", "Husten", "cough", "سرفه کردن"), by("Google Translate", "Husten", "cough", "سرفه")), "written by the learner");
        eq("mein Wort", nb.get(Lang.DE, "Husten").back, "it stays");
        ok(!Answers.follow(nb, wrong, right) && nb.get(Lang.DE, "Gleis") == null, "a word that is not saved");
    }

    // ------------------------------------------------------------------ guesses

    static Lookup by(String service, String q, String en, String fa) {
        return new Lookup(q, Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, en, new ArrayList<>()), new Lookup.Result(Lang.FA, fa, new ArrayList<>())), service, 1);
    }

    /** What MyMemory makes of a typo is no meaning of a word tapped or saved elsewhere than on the Translate page. */
    static void guesses() {
        String[][] typos = {{"kumm", "come on", "بیا"}, {"anzeihen", "indicate", "نشان دادن"}, {"Schrnak", "crank", "میل لنگ"}, {"nain", "dwarf", "کوتوله"}};
        for (String[] t : typos) for (String service : new String[]{"MyMemory", OnPhone.SERVICE, "Google Translate"}) {
            Lookup l = by(service, t[0], t[1], t[2]);
            ok(WordCheck.noMeaning(l, LookupNetTest.LISTS), t[0] + " by " + service + ": nothing to keep");
            eq(!service.startsWith("Google"), WordCheck.showsGuess(l, LookupNetTest.LISTS), t[0] + " by " + service + ": shown as a guess");
        }
        for (String[] t : new String[][]{{"Haus", "house", "خانه"}, {"googeln", "to google", "جستجو کردن"}, {"gingen", "went", "رفتند"}}) {
            Lookup l = by("MyMemory", t[0], t[1], t[2]);
            ok(!WordCheck.noMeaning(l, LookupNetTest.LISTS) && !WordCheck.showsGuess(l, LookupNetTest.LISTS), t[0] + " is a word");
        }
        ok(WordCheck.noMeaning(by("MyMemory", "blorfik", "blorfik", "blorfik"), LookupNetTest.LISTS), "the word given back");
        ok(!WordCheck.showsGuess(by("MyMemory", "blorfik", "blorfik", "blorfik"), LookupNetTest.LISTS), "is not shown");
    }

    // ------------------------------------------------------------------ MyMemory's lines

    static String list(int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(i > 0 ? "\n" : "").append("Zeile ").append(i).append(" hat vier Worte.");
        return b.toString();
    }

    /** The most requests to MyMemory under way at the same time before {@code until}, when each takes {@code ms}. */
    static int atOnce(LookupNetTest.Sim sim, long ms, long until) {
        List<Long> at = new ArrayList<>();
        for (String s : sim.asked) if (s.contains(" M ")) at.add(Long.parseLong(s.substring(0, s.indexOf(' '))));
        int most = 0;
        for (long t : at) {
            int n = 0;
            for (long x : at) if (x <= t && x + ms > t) n++;
            if (t < until) most = Math.max(most, n);
        }
        return most;
    }

    static void lines() {
        for (int k : new int[]{2, 4, 8, 12, 13, 30}) for (long ms : new long[]{300, 500, 800, 1200, 2000}) for (int mode = 0; mode < 3; mode++) {
            LookupNetTest.Sim sim = new LookupNetTest.Sim(mode == 0 ? REFUSES : SILENT, (q, from, to, nth) -> LongTextTest.marked(q, to, false).at(ms));
            Engine.forget();
            Engine e = LookupNetTest.engine(sim, false);
            String q = list(k), what = k + " lines, " + ms + " ms each, " + (mode == 0 ? "Google refuses" : mode == 1 ? "Google is silent" : "MyMemory chosen");
            long start = sim.now;
            try {
                Lookup l = e.translate(q, Lang.DE, mode == 2 ? Services.MYMEMORY : Services.GOOGLE, 1, new Engine.How());
                eq(q, l.result(Lang.EN).text.replaceAll("\\[en |\\]", ""), what + ": every line in its place");
                ok(sim.now - start <= 12_000, what + ": in time " + (sim.now - start));
            } catch (Engine.Failure x) {
                ok(false, what + ": " + x.getCause());
            }
            ok(sim.memoryAsked <= 2 * Math.min(k, 13), what + ": requests " + sim.memoryAsked);
            // (what is left goes in one request for each language when half of its time is over)
            long asked = Long.parseLong(first(sim, " M ").split(" ")[0]);
            ok(atOnce(sim, ms, asked + 3_900 - (mode == 1 ? 1_000 : 0)) <= 3, what + ": no more than three at once " + atOnce(sim, ms, asked + 2_900));
            ok(atOnce(sim, ms, Long.MAX_VALUE) <= 6, what + ": nor many at the end " + atOnce(sim, ms, Long.MAX_VALUE));
        }
        // the time is over: what is there is kept, "Try again" goes on
        Engine.forget();
        String q = list(12);
        List<String> asked = new ArrayList<>();
        LookupNetTest.Sim sim = new LookupNetTest.Sim(REFUSES, (t, from, to, nth) -> {
            asked.add(to + t);
            return t.contains("\n") ? new LookupNetTest.Reply(LookupNetTest.NEVER, "") : LongTextTest.marked(t, to, false).at(2500);
        });
        int tries = 0;
        for (Lookup l = null; l == null && tries < 8; tries++) try {
            l = LookupNetTest.engine(sim, false).translate(q, Lang.DE, Services.GOOGLE, 1, new Engine.How());
            eq(q, l.result(Lang.EN).text.replaceAll("\\[en |\\]", ""), "in the end every line is there");
        } catch (Engine.Failure x) {
            sim.now += 60_000;
        }
        ok(tries > 1 && tries < 8, "it goes on with each try: " + tries);
        int twice = 0;
        for (int i = 0; i < asked.size(); i++) if (asked.get(i).indexOf('\n') < 0 && asked.indexOf(asked.get(i)) < i) twice++;
        ok(twice <= 3 * tries, "a line that was answered is not asked for again: " + twice + " of " + asked.size());
        Engine.forget();
        // long lines, many lines, Persian ones: cut at the ends of lines, no request is longer than MyMemory takes
        StringBuilder poem = new StringBuilder();
        for (int i = 0; i < 20; i++) poem.append(i > 0 ? "\n" : "").append("این سطر شماره ").append(i).append(" از شعر است");
        for (String text : new String[]{list(20), poem.toString(), poem.substring(0, 440).trim(), "شیر\nنان\n" + poem.toString().replace("\n", " ").substring(0, 400).trim() + "\nپنیر"}) {
            sim = new LookupNetTest.Sim(REFUSES, (t, from, to, nth) -> {
                ok(t.getBytes(StandardCharsets.UTF_8).length <= 500, "no more than it takes");
                return LongTextTest.marked(t, to, false);
            });
            try {
                Lookup l = LookupNetTest.engine(sim, false).translate(text, Text.hasPersian(text) ? Lang.FA : Lang.DE, Services.GOOGLE, 1, new Engine.How());
                eq(text, l.result(Lang.EN).text.replaceAll("\\[en |\\]", ""), "no line is lost");
            } catch (Engine.Failure x) {
                ok(false, "lines: " + x.getCause());
            }
        }
    }

    static String first(LookupNetTest.Sim sim, String of) {
        for (String s : sim.asked) if (s.contains(of)) return s;
        return "0";
    }

    // ------------------------------------------------------------------ who gets the text

    /** MyMemory is sent a text only when Google has refused or been silent for some seconds, as the privacy page says. */
    static void second() {
        String[] silent = {"answers", "late (5 s)", "never", "half (hangs)"};
        for (String word : LookupNetTest.WORDS) for (String g : silent) for (String next : silent) for (boolean phone : new boolean[]{true, false}) {
            final String[] mode = {g};
            LookupNetTest.Sim sim = new LookupNetTest.Sim((q, from, to, nth) -> LookupNetTest.google(mode[0]).reply(q, from, to, nth), LookupNetTest.memory("answers"));
            Engine e = LookupNetTest.engine(sim, phone);
            for (int i = 0; i < 3; i++) {
                int before = sim.asked.size();
                LookupNetTest.Watch w = new LookupNetTest.Watch(sim, -1);
                OnPhone.restart(null);
                LookupRun r = new LookupRun(new LookupNetTest.Desk(sim), w, e, Services.GOOGLE, word, null);
                if (r.begin()) r.ask();
                for (String s : sim.asked.subList(before, sim.asked.size())) {
                    if (!s.contains(" M ")) continue;
                    // (Google has been asked about this very text, some seconds before)
                    String text = s.substring(s.indexOf(' ', s.indexOf('>')) + 1);
                    long at = Long.parseLong(s.split(" ")[0]), google = Long.MAX_VALUE;
                    for (String o : sim.asked.subList(before, sim.asked.size())) if (o.contains(" G ") && o.endsWith(" " + text)) google = Math.min(google, Long.parseLong(o.split(" ")[0]));
                    ok(at - google >= 3000, word + ", Google " + g + " then " + next + ", lookup " + i + ": MyMemory not before its time: " + sim.asked);
                }
                mode[0] = next;
                sim.now += 20_000;
            }
        }
        // after a late answer the phone at least starts at once
        final long[] ms = {LookupNetTest.NEVER};
        LookupNetTest.Sim sim = new LookupNetTest.Sim((q, from, to, nth) -> LookupNetTest.googles(ms[0], q, from, to), LookupNetTest.memory("refuses"));
        Engine e = LookupNetTest.engine(sim, true);
        LookupNetTest.step(sim, e, "Der Bus kommt heute nicht.", false);
        sim.now += 20_000;
        ok(LookupNetTest.step(sim, e, "The bus is late again.", false).get(0).compareTo("1.6") < 0, "the phone's soon");
    }

    // ------------------------------------------------------------------ Persian lines, a part that fails

    static void persianLines() throws IOException {
        int paragraphs = 0, whole = 0, parts = 0, cut = 0;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) for (Stories.Story s : Stories.read(new FileInputStream(LookupNetTest.A + "stories_" + l.code + ".txt")))
            for (int width : new int[]{22, 26, 30, 34, 38}) {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < s.lines.size() && i < 4; i++) b.append(i > 0 ? " " : "").append(s.lines.get(i).fa);
                paragraphs++;
                if (LongText.of(StaysOnPhoneTest.wrap(b.toString(), width), null, LookupNetTest.resolver).text.replaceAll("([.!?؟؛:…»])\n", "$1 ").equals(b.toString())) whole++;
                // a whole story, its paragraphs under each other (many end with a quotation)
                for (ScanFlow.Part p : LongText.of(StaysOnPhoneTest.text(s, true, 200, width).replace("\n\n", "\n"), null, LookupNetTest.resolver).parts) {
                    parts++;
                    if (".!?؟؛:…»”)".indexOf(p.text.charAt(p.text.length() - 1)) < 0) cut++;
                }
            }
        ok(whole >= paragraphs * 95 / 100, "narrow Persian lines go on in the next: " + whole + " of " + paragraphs);
        ok(cut * 100 <= parts, "translated in whole sentences: " + cut + " of " + parts + " parts are not");
        for (String keep : new String[]{"شیر\nنان\nتخم مرغ", "شیر کم چرب دو بطری\nنان تازه از نانوایی\nتخم مرغ یک شانه\nپنیر سفید و کره", "بنی آدم اعضای یکدیگرند\nکه در آفرینش ز یک گوهرند\nچو عضوی به درد آورد روزگار\nدگر عضوها را نماند قرار"})
            eq(keep, LongText.of(keep, null, LookupNetTest.resolver).text, "a list and a poem keep their lines");
    }

    /** One part of a long text that never comes keeps nothing else back; it comes to its place later. */
    static void gap() throws Engine.Failure {
        String text = LongTextTest.persian(30);
        LongText t = LongText.of(text, null, LookupNetTest.resolver);
        Engine e = LookupNetTest.engine(new LookupNetTest.Sim((q, from, to, nth) -> LongTextTest.marked(q, to, true), REFUSES), false);
        int n = t.parts.size();
        ok(n >= 4, "parts: " + n);
        while (t.part() != null) {
            if (t.next() == 1 || t.next() == n - 1) t.pass();
            else t.took(t.ask(t.part(), e, Services.GOOGLE, 1, () -> true, false));
        }
        eq("2 false null", t.missing() + " " + t.complete() + " " + t.whole(1), "two parts are missing: not whole, not kept");
        String de = t.in(Lang.DE);
        eq(2, de.split(java.util.regex.Pattern.quote(LongText.GAP), -1).length - 1, "both places are marked");
        ok(de.indexOf(LongText.GAP) > 0 && de.indexOf(LongText.GAP) < de.indexOf(t.parts.get(2).text.split("\n")[0]), "where they belong");
        t.back();
        eq(1, t.next(), "back to the first");
        t.took(t.ask(t.part(), e, Services.GOOGLE, 1, () -> true, false));
        eq(n - 1, t.next(), "then the other, not what is there");
        eq(false, t.complete(), "not whole yet");
        t.took(t.ask(t.part(), e, Services.GOOGLE, 1, () -> true, false));
        ok(t.complete() && t.whole(1) != null, "whole");
        eq(text, t.in(Lang.DE).replaceAll("\\[de |\\]", ""), "in order");
        eq(text.length(), t.done() + glue(t), "every letter counted once");
    }

    static int glue(LongText t) {
        int n = 0;
        for (int i = 1; i < t.parts.size(); i++) n += t.parts.get(i).glue.length();
        return n;
    }

    public static void main(String[] args) throws Exception {
        LookupNetTest.load();
        LongTextTest.r = LookupNetTest.resolver;
        cards();
        page();
        savedMeanwhile();
        guesses();
        lines();
        second();
        persianLines();
        gap();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
