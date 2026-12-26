package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * A lookup from the typed text to the screen, with a made-up network and a made-up clock: Google answers, answers late,
 * hangs, refuses (429), breaks (500), sends a sign-in page, has nothing, or gives half; MyMemory answers, refuses, is
 * late; the phone translates or not; the dictionary has the word, a near one, or nothing; the learner types on or not.
 * Whatever happens: no exception, nothing of an old text on screen, never something worse in place of something
 * better, an end in time, and few requests. {@code -Dtable=true} prints what the learner sees.
 */
public final class LookupNetTest {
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

    // ------------------------------------------------------------------ the word lists

    static final String A = "app/src/main/assets/";
    static Words en, de, fa;
    static Nouns nouns;
    static Dict enDict, deDict;
    static Resolver resolver;

    static final WordCheck.Lists LISTS = new WordCheck.Lists() {
        @Override public Words words(Lang l) {
            return l == Lang.EN ? en : l == Lang.DE ? de : fa;
        }

        @Override public Nouns nouns() {
            return nouns;
        }

        @Override public Dict dict(Lang l) {
            return l == Lang.EN ? enDict : l == Lang.DE ? deDict : null;
        }

        @Override public Resolver resolver() {
            return resolver;
        }
    };

    static void load() throws IOException {
        en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        fa = Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt"));
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        enDict = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        resolver = new Resolver(en, de, nouns, enDict, deDict);
        resolver.learning = Lang.DE;
        resolver.phrasal = Phrasal.read(new FileInputStream(A + "phrasal_en.txt"));
        Polish.persianWords = fa;
        Engine.polish = new Polish(enDict, deDict, en, de, nouns);
    }

    // ------------------------------------------------------------------ the made-up network and clock

    /** What a server does with a request: after {@code ms} the text, or the error. */
    static final class Reply {
        final long ms;
        final String body;
        final IOException error;

        Reply(long ms, String body) {
            this.ms = ms;
            this.body = body;
            error = null;
        }

        Reply(long ms, IOException error) {
            this.ms = ms;
            body = null;
            this.error = error;
        }

        /** The same after another time. */
        Reply at(long ms) {
            return error != null ? new Reply(ms, error) : new Reply(ms, body);
        }
    }

    static final long NEVER = 1_000_000;

    interface Server {
        /** @param from "auto" or a code; {@code nth}: how many requests came before (from 0) */
        Reply reply(String q, String from, Lang to, int nth);
    }

    /** Everything runs on the test's own thread; time passes only while somebody waits. */
    static final class Sim implements Engine.Http {
        static final class Event {
            final long at, nr;
            final Engine.Call call;

            Event(long at, long nr, Engine.Call call) {
                this.at = at;
                this.nr = nr;
                this.call = call;
            }
        }

        long now = 1000;
        private long nr, took;
        final Server google, memory;
        final List<String> asked = new ArrayList<>();
        int googleAsked, memoryAsked;
        /** The phone's own translation takes so long (ms). */
        long phoneMs = 400;

        Sim(Server google, Server memory) {
            this.google = google;
            this.memory = memory;
        }

        @Override public String get(String url, int timeoutMs) throws IOException {
            Map<String, String> p = new HashMap<>();
            for (String kv : url.substring(url.indexOf('?') + 1).split("&")) {
                int i = kv.indexOf('=');
                p.put(kv.substring(0, i), java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
            }
            boolean g = url.contains("googleapis");
            String[] pair = g ? new String[]{p.get("sl"), p.get("tl")} : p.get("langpair").split("\\|");
            asked.add(now + " " + (g ? "G " : "M ") + pair[0] + ">" + pair[1] + " " + p.get("q"));
            Reply r = g ? google.reply(p.get("q"), pair[0], Lang.of(pair[1]), googleAsked++)
                    : memory.reply(p.get("q"), pair[0], Lang.of(pair[1]), memoryAsked++);
            if (r.ms >= timeoutMs) {
                took += timeoutMs;
                throw new java.net.SocketTimeoutException("read timed out");
            }
            took += r.ms;
            if (r.error != null) throw r.error;
            return r.body;
        }

        Engine.Line line() {
            return new Engine.Line() {
                private final PriorityQueue<Event> events = new PriorityQueue<>((a, b) -> a.at != b.at ? Long.compare(a.at, b.at) : Long.compare(a.nr, b.nr));

                @Override public long now() {
                    return now;
                }

                @Override public void start(Engine.Call c, boolean phone) {
                    took = phone ? phoneMs : 0;
                    c.run();
                    events.add(new Event(now + took, nr++, c));
                }

                @Override public Engine.Call next(long until) {
                    Event e = events.peek();
                    if (e == null || e.at > until) {
                        now = Math.max(now, until);
                        return null;
                    }
                    now = Math.max(now, e.at);
                    return events.poll().call;
                }
            };
        }
    }

    // ------------------------------------------------------------------ what the servers know

    /** A word, its language and its translations; {@code kind} "" for a text. */
    static final class W {
        final String word, kind;
        final Lang lang;
        final Map<Lang, String> in = new LinkedHashMap<>();

        W(Lang lang, String word, String kind, String en, String de, String fa) {
            this.lang = lang;
            this.word = word;
            this.kind = kind;
            if (lang != Lang.EN) in.put(Lang.EN, en);
            if (lang != Lang.DE) in.put(Lang.DE, de);
            if (lang != Lang.FA) in.put(Lang.FA, fa);
        }
    }

    static final Map<String, W> KNOWN = new HashMap<>();

    static void word(Lang l, String w, String kind, String en, String de, String fa) {
        KNOWN.put(w, new W(l, w, kind, en, de, fa));
    }

    static {
        word(Lang.DE, "Haus", "noun", "house", "", "خانه");
        word(Lang.FA, "خانه", "noun", "house", "Haus", "");
        word(Lang.DE, "Gift", "noun", "poison", "", "سم");
        word(Lang.DE, "anziehen", "verb", "put on", "", "پوشیدن");
        word(Lang.DE, "Häusern", "noun", "houses", "", "خانه ها");
        word(Lang.DE, "Der Bus kommt heute nicht.", "", "The bus is not coming today.", "", "اتوبوس امروز نمی آید.");
        word(Lang.EN, "The bus is late again.", "", "", "Der Bus hat wieder Verspätung.", "اتوبوس دوباره دیر کرده است.");
        word(Lang.DE, "Geomatiker", "", "geomatics engineer", "", "ژئوماتیک");
        // (a word no list has, which the service does not know either: given back, and its sound in Persian letters)
        word(Lang.DE, "blorfik", "", "blorfik", "", "بلورفیک");
        word(Lang.DE, "anzeihen", "", "anzeihen", "", "آنزیهن");
    }

    static String json(String t, String from, String kind) {
        String dict = kind.isEmpty() ? "" : ",\"dict\":[{\"pos\":" + Json.quote(kind) + ",\"terms\":[" + Json.quote(t) + "]}]";
        return "{\"sentences\":[{\"trans\":" + Json.quote(t) + "}]" + dict + ",\"src\":" + Json.quote(from) + ",\"ld_result\":{\"srclangs\":["
                + Json.quote(from) + "]}}";
    }

    static Reply googles(long ms, String q, String from, Lang to) {
        W w = KNOWN.get(q);
        if (w == null) return new Reply(ms, json(q, "de", ""));
        return new Reply(ms, json(to == w.lang ? q : w.in.get(to), w.lang.code, to == w.lang ? "" : w.kind));
    }

    static Reply memorys(long ms, String q, String from, Lang to) {
        W w = KNOWN.get(q);
        String t = w == null || to == w.lang ? q : w.in.get(to);
        return new Reply(ms, "{\"responseData\":{\"translatedText\":" + Json.quote(t) + "},\"responseStatus\":200}");
    }

    static final String[] GOOGLE = {"answers", "late (5 s)", "never", "429", "500", "sign-in page", "empty", "half (429)", "half (hangs)"};
    static final String[] MEMORY = {"answers", "refuses", "late (6 s)"};
    static final String[] WORDS = {"Haus", "خانه", "Gift", "anzeihen", "Häusern", "blorfik", "Geomatiker", "Der Bus kommt heute nicht."};

    static Server google(String mode) {
        return (q, from, to, nth) -> {
            W w = KNOWN.get(q);
            switch (mode) {
                case "answers": return googles(300, q, from, to);
                case "late (5 s)": return googles(5000, q, from, to);
                case "never": return new Reply(NEVER, "");
                case "429": return new Reply(200, new IOException("http 429"));
                case "500": return new Reply(200, new IOException("http 500"));
                case "sign-in page": return new Reply(200, "<!DOCTYPE html><html><title>Hotel WiFi</title></html>");
                case "empty": return new Reply(200, "{\"sentences\":[],\"src\":\"de\"}");
                default:
                    // the Persian (or for Persian the German) translation is the one that does not come
                    if (to != (w != null && w.lang == Lang.FA ? Lang.DE : Lang.FA)) return googles(300, q, from, to);
                    return mode.equals("half (429)") ? new Reply(200, new IOException("http 429")) : new Reply(NEVER, "");
            }
        };
    }

    static Server memory(String mode) {
        return (q, from, to, nth) -> mode.equals("answers") ? memorys(500, q, from, to) : mode.equals("late (6 s)") ? memorys(6000, q, from, to)
                : new Reply(200, new IOException("http 429"));
    }

    static Lookup phone(String q, Lang from, long now) {
        W w = KNOWN.get(q);
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : from.targets()) rs.add(new Lookup.Result(t, w == null || w.lang != from ? q : w.in.get(t) + " (phone)", new ArrayList<>()));
        return new Lookup(q, from, rs, OnPhone.SERVICE, now);
    }

    // ------------------------------------------------------------------ the screen

    /** What is shown, step by step. */
    static final class Watch implements LookupRun.Screen {
        final Sim sim;
        final long start, typedOn;
        final List<String> steps = new ArrayList<>();
        final List<Lookup> saved = new ArrayList<>();
        Lookup shown;
        boolean busy, corrected;
        String last = "";
        long firstAt = -1, endAt;
        int worse, changes;
        private int level;

        Watch(Sim sim, long typedOn) {
            this.sim = sim;
            start = sim.now;
            this.typedOn = typedOn < 0 ? Long.MAX_VALUE : start + typedOn;
        }

        @Override public boolean wanted() {
            return sim.now < typedOn;
        }

        @Override public void post(Runnable r) {
            if (wanted()) r.run();
        }

        private void step(String s) {
            if (!wanted()) worse += 100;                 // something of the old text under the new one
            if (firstAt < 0) firstAt = sim.now - start;
            last = s;
            changes++;
            steps.add(String.format(java.util.Locale.ROOT, "%.1f %s", (sim.now - start) / 1000.0, s));
        }

        /** The service chosen in Settings. */
        int service;

        /** 1 the phone's or half, 2 the backup's, 3 the dictionary's, 4 the service's. */
        int level(Lookup l) {
            return l.results.size() < 2 || OnPhone.is(l) ? 1 : l.service.equals("MyMemory") && service == Services.GOOGLE ? 2 : l.service.equals("MyMemory") || l.service.equals("Google Translate") ? 4 : 3;
        }

        static String name(Lookup l) {
            StringBuilder b = new StringBuilder(OnPhone.is(l) ? "phone" : l.service.equals("Google Translate") ? "Google" : l.service.equals("MyMemory") ? l.service : "dictionary");
            if (l.results.size() < 2) b.append(" (only ").append(l.results.get(0).lang.label).append(')');
            return b.toString();
        }

        @Override public void busy(boolean on) {
            busy = on;
            if (!on) endAt = sim.now - start;
        }

        @Override public void show(Lookup l, boolean detected, boolean another, boolean update) {
            int v = level(l);
            if (v < level && another == corrected) worse++;
            level = v;
            shown = l;
            corrected = another;
            step(name(l) + (another ? " for " + l.query : "") + (l.hasSuggestion() ? " + did you mean " + l.suggestion : ""));
        }

        @Override public void guess(Lookup l, List<String> words, boolean detected, boolean update) {
            shown = l;
            step("only a guess: " + name(l) + (words.isEmpty() ? "" : " + did you mean " + words));
        }

        @Override public void near(Lookup l, boolean detected, int why, boolean base) {
            if (shown != null) worse++;
            shown = l;
            step("near word " + l.query + (base ? " (base form)" : "") + (why == LookupRun.GUESS_OFFLINE ? ", no internet" : why == LookupRun.GUESS_NOTHING ? ", nothing found" : ", no answer"));
        }

        @Override public void unknown(String word, List<String> words) {
            if (level > 2) worse++;
            shown = null;
            step("not a word we know " + words);
        }

        @Override public void failed(Engine.Failure x, Resolver.Prepared prep) {
            if (shown != null) worse++;
            step(x != null && Engine.Failure.noInternet(x, true, validated) ? "no internet" : x != null && x.refused ? "wants a pause" : "no answer");
        }

        /** What is said under the phone's translation when the online one was asked for and did not come. */
        String still = "";

        @Override public void stillOnPhone(Engine.Failure x) {
            if (!wanted()) worse += 100;
            still = x != null && Engine.Failure.noInternet(x, true, validated) ? "no internet" : x != null && x.refused ? "wants a pause" : "no answer";
        }

        @Override public void noWords(boolean digits) {
            step("no words");
        }

        @Override public void save(Lookup l) {
            if (!wanted()) worse += 100;
            if (l == null) saved.clear();
            else if (!l.hasSuggestion()) saved.add(l);
        }

        /** Texts whose kept answer is not the last word ({@link LookupRun.Screen#open}). */
        java.util.Set<String> open = new java.util.HashSet<>();

        @Override public void fresh(String query) {
            open.remove(Text.key(query));
        }

        @Override public void open(String query) {
            open.add(Text.key(query));
        }

        /** Android has found working internet on the network. */
        boolean validated = true;
    }

    static final class Desk implements LookupRun.Home {
        final Sim sim;
        static int made;
        final File file = new File(System.getProperty("java.io.tmpdir"), "lookup-net-" + System.nanoTime() + "-" + made++ + ".json");
        History history = new History(file);
        boolean online = true;

        Desk(Sim sim) {
            this.sim = sim;
        }

        @Override public WordCheck.Lists lists() {
            return LISTS;
        }

        @Override public void awaitLists() {
        }

        @Override public History history() {
            return history;
        }

        @Override public Lookup fetched(String query, Lang forced) {
            return null;
        }

        /** What the phone keeps apart from Recent, or null; whether it is of an older app; what was forgotten. */
        Lookup memory;
        boolean old;
        Lookup forgotten;

        @Override public Lookup remembered(String word, String typed, Lang known) {
            return memory != null && History.isFor(memory, word, known) ? memory : null;
        }

        @Override public boolean outdated(Lookup l) {
            return l == memory && old;
        }

        @Override public void forget(Lookup l) {
            history.remove(l);
            forgotten = l;
        }

        java.util.Set<String> stale = new java.util.HashSet<>();

        @Override public boolean stale(String query) {
            return stale.contains(Text.key(query));
        }

        @Override public boolean online() {
            return online;
        }

        @Override public boolean noInternet(Engine.Failure x) {
            return Engine.Failure.noInternet(x, online, true);
        }

        @Override public long time() {
            return sim.now;
        }
    }

    static Engine engine(Sim sim, boolean phone) {
        Engine e = new Engine(sim);
        e.lines = sim::line;
        if (phone) e.fallback = LookupNetTest::phone;
        return e;
    }

    static LookupRun run(Desk desk, Watch w, Engine e, int service, String typed) {
        OnPhone.restart(null);
        w.service = service;
        LookupRun r = new LookupRun(desk, w, e, service, typed, null);
        if (r.begin()) r.ask();
        return r;
    }

    // ------------------------------------------------------------------ every combination

    static void matrix(boolean print) {
        int runs = 0, most = 0;
        long longest = 0;
        for (int service : new int[]{Services.GOOGLE, Services.MYMEMORY}) for (String word : WORDS) {
            if (print) System.out.println("\n" + word + (service == Services.GOOGLE ? "" : " (MyMemory chosen)"));
            for (String g : GOOGLE) for (String m : MEMORY) for (boolean phone : new boolean[]{true, false}) for (long typedOn : new long[]{-1, 100, 1700, 3300}) {
                String what = word + " | google " + g + " | memory " + m + " | phone " + phone + " | typed on " + typedOn + (service == 0 ? "" : " | memory chosen");
                Sim sim = new Sim(google(g), memory(m));
                Desk desk = new Desk(sim);
                Watch w = new Watch(sim, typedOn);
                try {
                    run(desk, w, engine(sim, phone), service, word);
                } catch (RuntimeException e) {
                    ok(false, what + ": " + e + " " + Arrays.toString(Arrays.copyOf(e.getStackTrace(), 4)));
                    continue;
                }
                runs++;
                long took = sim.now - w.start;
                most = Math.max(most, sim.asked.size());
                longest = Math.max(longest, took);
                eq(0, w.worse, what + ": nothing worse, nothing old: " + w.steps);
                ok(took <= 15_100, what + ": ends in time: " + took);
                ok(sim.googleAsked <= 6 && sim.memoryAsked <= 4, what + ": few requests " + sim.asked);
                ok(w.changes <= 5, what + ": few changes " + w.steps);
                if (typedOn >= 0) {
                    ok(took <= Math.max(typedOn, w.endAt) + 60, what + ": the old lookup ends at once");
                    continue;
                }
                if (print && typedOn < 0) System.out.println("  G " + g + ", M " + m + (phone ? ", phone" : "") + ": " + String.join("; ", w.steps)
                        + "  [" + sim.googleAsked + "+" + sim.memoryAsked + " requests, done " + took / 1000.0 + "]");
                ok(!w.busy && !w.steps.isEmpty(), what + ": something is shown and nothing turns any more");
                right(what, word, g, m, phone, service, w);
            }
        }
        System.out.println(runs + " lookups, at most " + most + " requests and " + longest / 1000.0 + " s");
    }

    /** The right thing at the end, and in time. */
    static void right(String what, String word, String g, String m, boolean phone, int service, Watch w) {
        boolean text = word.contains(" "), dict = word.equals("Haus") || word.equals("خانه") || word.equals("Gift");
        boolean full = g.equals("answers") || g.startsWith("late");
        if (dict && !word.equals("Gift")) ok(w.firstAt == 0, what + ": the dictionary's answer is there at once");
        if (word.equals("Gift")) ok(w.firstAt <= 1500, what + ": the dictionary's answer waits no longer for the language");
        if (dict && service == Services.GOOGLE) eq(full ? "Google" : "dictionary", w.last, what + ": the service's answer or the dictionary's");
        if (text && service == Services.GOOGLE) {
            if (full) eq("Google", w.last, what);
            else if (m.equals("answers") || m.startsWith("late") && !g.equals("never")) eq("MyMemory", w.last, what);
            else if (phone && (!g.equals("empty") || word.contains(" "))) ok(w.last.equals("phone") || w.last.equals("MyMemory") && m.startsWith("late"), what);
            if (phone && (!g.equals("empty") || word.contains(" "))) ok(w.firstAt <= 2000, what + ": something after two seconds: " + w.steps);
            else if (m.equals("answers")) ok(w.firstAt <= 3600, what + ": something after four seconds: " + w.steps);
        }
        if (word.equals("Geomatiker") && (full || m.equals("answers"))) ok(w.last.startsWith("only a guess"), what + ": " + w.last);
        if (word.equals("Geomatiker") && service == Services.GOOGLE && !full && !g.startsWith("half") && m.equals("refuses"))
            eq(g.equals("429") ? "wants a pause" : "no answer", w.last, what + ": the phone's echo says nothing about the word");
        if (word.equals("anzeihen") && (full || m.equals("answers"))) ok(w.last.contains("for anziehen"), what + ": " + w.last);
        for (Lookup l : w.saved) ok(l.results.size() == 2, what + ": half an answer is not kept");
    }

    // ------------------------------------------------------------------ one thing at a time

    /** One lookup with these servers from a fresh start. */
    static Watch look(String typed, Server google, Server memory, boolean phone) {
        Sim sim = new Sim(google, memory);
        Watch w = new Watch(sim, -1);
        run(new Desk(sim), w, engine(sim, phone), Services.GOOGLE, typed);
        return w;
    }

    /** Automatic text asks for three languages; the one that is the text's own is not waited for. */
    static void thirdHangs() {
        Watch w = look("Der Bus kommt heute nicht.", (q, from, to, nth) -> to == Lang.DE ? new Reply(NEVER, "") : googles(300, q, from, to), memory("answers"), true);
        eq("[0.3 Google]", w.steps.toString(), "a request nobody needs hangs");
        eq(300L, w.sim.now - w.start, "and is given up");
        w = look("Der Bus kommt heute nicht.", (q, from, to, nth) -> to == Lang.DE ? new Reply(100, new IOException("http 429")) : googles(300, q, from, to), memory("answers"), true);
        eq("[0.3 Google]", w.steps.toString(), "a request nobody needs is refused");
    }

    /** Google's answer is shown although it is asked about once more; what that brings is put in its place. */
    static void repairs() {
        // an idiom the service translates word for word into Persian: one more request about it
        word(Lang.DE, "Schwein haben", "", "to luck out", "", "خوک داشته باشید");
        word(Lang.EN, "to luck out", "", "", "Glück haben", "شانس آوردن");
        for (long ms : new long[]{200, 2000, NEVER}) {
            Server g = (q, from, to, nth) -> googles(from.equals("en") ? ms : 300, q, from, to);
            Sim sim = new Sim(g, memory("answers"));
            Watch w = new Watch(sim, -1);
            Engine e = engine(sim, false);
            Lookup l = null;
            List<String> seen = new ArrayList<>();
            Engine.How how = new Engine.How();
            how.early = x -> seen.add(sim.now - w.start + " " + x.result(Lang.FA).text);
            try {
                l = e.translate("Schwein haben", Lang.DE, Services.GOOGLE, 1, how);
            } catch (Engine.Failure x) {
                ok(false, "Schwein haben: " + x);
            }
            String what = "a repair that takes " + ms + ": ";
            ok(l != null && sim.googleAsked == 3, what + "one request more " + sim.asked);
            eq(ms == NEVER ? "خوک داشته باشید" : "شانس آوردن", l == null ? "" : l.result(Lang.FA).text, what + "the last answer");
            eq(ms == 200 ? "[]" : "[900 خوک داشته باشید]", seen.toString(), what + "shown while it is on its way");
            // (the answer is on the screen meanwhile: the correction may take the time a lookup has)
            ok(sim.now - w.start <= 12_000, what + "ends " + (sim.now - w.start));
        }
    }

    /** A service that refuses is left alone, longer each time; "Try again" may ask it once more after half a minute. */
    static void pauses() {
        final String[] mode = {"429"};
        Sim sim = new Sim((q, from, to, nth) -> google(mode[0]).reply(q, from, to, nth), memory("answers"));
        Engine e = engine(sim, false);
        String text = "Der Bus kommt heute nicht.", other = "The bus is late again.";
        eq("[0.7 MyMemory]", step(sim, e, text, false).toString(), "refused: the backup's answer");
        int asked = sim.googleAsked;
        for (int i = 0; i < 5; i++) {
            sim.now += 8_000;
            eq("[0.5 MyMemory]", step(sim, e, i % 2 == 0 ? other : text, false).toString(), "the backup is asked at once");
        }
        eq(asked, sim.googleAsked, "typing on asks the service that refused nothing more");
        ok(e.resting(Services.GOOGLE), "nor is anything fetched ahead");
        step(sim, e, text, true);
        ok(sim.googleAsked > asked, "Try again asks it once more");
        asked = sim.googleAsked;
        sim.now += 5_000;
        step(sim, e, text, true);
        eq(asked, sim.googleAsked, "but not every few seconds");
        sim.now += 100_000;
        step(sim, e, text, false);
        eq(asked, sim.googleAsked, "refused again: the pause is longer");
        sim.now += 90_000;
        mode[0] = "answers";
        eq("[0.3 Google]", step(sim, e, text, false).toString(), "after the pause its answer again");
        ok(!e.resting(Services.GOOGLE), "all is well");
        mode[0] = "429";
        step(sim, e, text, false);
        sim.now += 61_000;
        mode[0] = "answers";
        eq("[0.3 Google]", step(sim, e, text, false).toString(), "the next pause is a short one again");
        // both have had enough: said so, and at once
        sim = new Sim(google("429"), memory("refuses"));
        e = engine(sim, false);
        eq("[0.4 wants a pause]", step(sim, e, text, false).toString(), "both refuse");
        asked = sim.asked.size();
        eq("[0.0 wants a pause]", step(sim, e, other, false).toString(), "no request during the pause");
        eq(asked, sim.asked.size(), "none at all");
        // one of the two answers refused: nothing is asked in advance, the next lookup goes to the backup
        sim = new Sim(google("half (429)"), memory("answers"));
        e = engine(sim, false);
        step(sim, e, text, false);
        ok(e.resting(Services.GOOGLE), "half refused is refused");
    }

    static List<String> step(Sim sim, Engine e, String typed, boolean again) {
        Watch w = new Watch(sim, -1);
        OnPhone.restart(null);
        w.service = Services.GOOGLE;
        LookupRun r = new LookupRun(new Desk(sim), w, e, Services.GOOGLE, typed, null);
        r.again = again;
        if (r.begin()) r.ask();
        return w.steps;
    }

    /** What stands in place of an answer: a hotel's sign-in page, Google's page about unusual traffic. */
    static void pages() {
        for (String page : new String[]{"<html><title>Hotel WiFi</title></html>", "  <!DOCTYPE html><html><body>Welcome</body></html>", "<?xml version=\"1.0\"?><html/>"}) {
            Reply p = new Reply(100, page);
            Sim sim = new Sim((q, from, to, nth) -> p, (q, from, to, nth) -> p);
            Watch w = new Watch(sim, -1);
            w.validated = false;
            Engine e = engine(sim, false);
            run(new Desk(sim), w, e, Services.GOOGLE, "Der Bus kommt heute nicht.");
            eq("no internet", w.last, "a sign-in page is no answer: " + w.steps);
            ok(!e.resting(Services.GOOGLE), "and says nothing about the service");
            w = look("Der Bus kommt heute nicht.", (q, from, to, nth) -> p, (q, from, to, nth) -> p, true);
            eq("phone", w.last, "the phone translates behind a sign-in page");
        }
        Reply sorry = new Reply(100, "<html><head><title>Sorry...</title></head><body>Our systems have detected unusual traffic from your computer network.</body></html>");
        Sim sim = new Sim((q, from, to, nth) -> sorry, memory("refuses"));
        Engine e = engine(sim, false);
        Watch w = new Watch(sim, -1);
        w.validated = false;
        run(new Desk(sim), w, e, Services.GOOGLE, "Der Bus kommt heute nicht.");
        eq("wants a pause", w.last, "Google's page about unusual traffic");
        ok(e.resting(Services.GOOGLE), "is a refusal");
        // half a JSON, nothing, null, brackets without end
        for (String broken : new String[]{"", "{", "null", "[]", "{}", "{\"sentences\":null}", "{\"sentences\":[{\"trans\":\"The bus", "{\"sentences\":[{\"trans\":5}],\"src\":7}",
                String.join("", java.util.Collections.nCopies(200_000, "["))}) {
            w = look("Der Bus kommt heute nicht.", (q, from, to, nth) -> new Reply(100, broken), memory("answers"), false);
            eq("MyMemory", w.last, "a broken answer: " + (broken.length() > 50 ? "[[[" : broken) + " " + w.steps);
            w = look("Der Bus kommt heute nicht.", google("429"), (q, from, to, nth) -> new Reply(100, broken), false);
            ok(w.last.equals("wants a pause"), "a broken answer of the backup: " + w.steps);
        }
    }

    /** No network: the phone's own translation at once, or "no internet"; a dictionary word is asked for nowhere. */
    static void noNetwork() {
        Server none = (q, from, to, nth) -> new Reply(5, new java.net.UnknownHostException("translate"));
        for (boolean phone : new boolean[]{true, false}) for (String word : WORDS) {
            Sim sim = new Sim(none, none);
            Desk desk = new Desk(sim);
            desk.online = false;
            Watch w = new Watch(sim, -1);
            run(desk, w, engine(sim, phone), Services.GOOGLE, word);
            String what = "no network, phone " + phone + ", " + word + ": " + w.steps;
            eq(0, w.worse, what);
            ok(!w.busy, what + " nothing turns any more");
            ok(sim.now - w.start <= 600, what + " at once");
            if (word.equals("Haus")) ok(w.last.equals("dictionary") && sim.asked.isEmpty(), what + " " + sim.asked);
            if (word.contains(" ")) eq(phone ? "phone" : "no internet", w.last, what);
            if (word.equals("anzeihen")) ok(w.last.contains("anziehen"), what);
        }
    }

    /** A kept answer of the backup, or of the phone, is asked for again once there is something better to have. */
    /** 2.18: a word gone from Recent is shown from the phone's memory. */
    static void remembered() {
        List<Lookup.Result> rs = Arrays.asList(new Lookup.Result(Lang.EN, "house, kept", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        Lookup kept = new Lookup("Haus", Lang.DE, rs, "Google Translate", 5);
        for (boolean online : new boolean[]{true, false}) for (boolean old : new boolean[]{false, true}) for (String recent : new String[]{"none", Dict.SERVICE, "Google Translate"}) {
            Sim sim = new Sim(google("answers"), memory("answers"));
            Desk desk = new Desk(sim);
            desk.file.deleteOnExit();
            desk.online = online;
            desk.memory = kept;
            desk.old = old;
            Lookup there = new Lookup("Haus", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "house, recent", new ArrayList<>()),
                    new Lookup.Result(Lang.FA, "خانه", new ArrayList<>())), recent, 5);
            if (!recent.equals("none")) desk.history.add(there);
            Watch w = new Watch(sim, -1);
            LookupRun r = new LookupRun(desk, w, engine(sim, false), Services.GOOGLE, "Haus", null);
            boolean ask = r.begin();
            String what = "online " + online + ", old " + old + ", in Recent " + recent;
            boolean own = recent.equals("Google Translate");
            eq(own ? "house, recent" : "house, kept", r.instant == null ? null : r.instant.result(Lang.EN).text, what + ": shown at once");
            eq(online && old && !own, ask, what + ": asked for again only when it is old");
            if (!ask) continue;
            r.ask();
            ok(!w.shown.result(Lang.EN).text.equals("house, kept"), what + ": the new answer takes its place");
            ok(w.worse == 0 && !w.busy, what);
        }
        // no service answers: the old one stays
        Sim sim = new Sim(google("429"), memory("refuses"));
        Desk desk = new Desk(sim);
        desk.file.deleteOnExit();
        desk.memory = kept;
        desk.old = true;
        Watch w = new Watch(sim, -1);
        run(desk, w, engine(sim, false), Services.GOOGLE, "Haus");
        eq(kept, w.shown, "no service answers: the old one stays");
        eq(null, desk.forgotten, "and is not forgotten");
    }

    static void keptAnswers() {
        String text = "Der Bus kommt heute nicht.";
        List<Lookup.Result> rs = Arrays.asList(new Lookup.Result(Lang.EN, "The bus does not come today.", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "امروز اتوبوس نمی آید.", new ArrayList<>()));
        for (String by : new String[]{"MyMemory", "Google Translate", OnPhone.SERVICE}) for (int service : new int[]{Services.GOOGLE, Services.MYMEMORY})
            for (String g : new String[]{"answers", "429", "never", "half (429)"}) {
                Sim sim = new Sim(google(g), memory("answers"));
                Desk desk = new Desk(sim);
                desk.history.add(new Lookup(text, Lang.DE, rs, by, 5));
                desk.file.deleteOnExit();
                Watch w = new Watch(sim, -1);
                run(desk, w, engine(sim, false), service, text);
                String what = "kept from " + by + ", service " + service + ", google " + g + ": " + w.steps;
                ok(w.steps.get(0).startsWith("0.0"), what + " shown at once");
                ok(!w.busy && w.worse == 0, what);
                // (the phone's translation of a longer text stays on the phone)
                boolean again = by.equals("MyMemory") && service == Services.GOOGLE;
                eq(again, sim.asked.size() > 0, what + " asked again " + sim.asked);
                if (by.equals("MyMemory") && service == Services.GOOGLE) {
                    eq(g.equals("answers") ? 2 : 1, w.steps.size(), what + " only Google's whole answer takes its place");
                    eq(0, sim.memoryAsked, what + " the backup has said what it has");
                }
            }
        Sim sim = new Sim(google("answers"), memory("answers"));
        Desk desk = new Desk(sim);
        desk.history.add(new Lookup("Häusern", Lang.DE, rs, OnPhone.SERVICE, 5));
        desk.file.deleteOnExit();
        Watch w = new Watch(sim, -1);
        run(desk, w, engine(sim, false), Services.GOOGLE, "Häusern");
        eq("[0.0 phone, 0.3 Google]", w.steps.toString(), "a word the phone translated is asked for");
        ok(LookupRun.needsRefresh(new Lookup(text, Lang.DE, rs, "MyMemory", 5), Services.GOOGLE, false), "the backup's answer opened from Recent");
        ok(!LookupRun.needsRefresh(new Lookup(text, Lang.DE, rs, "MyMemory", 5), Services.MYMEMORY, false), "not when it is the chosen service");
        ok(!LookupRun.needsRefresh(new Lookup(text, Lang.DE, rs, "Google Translate", 5), Services.GOOGLE, false), "Google's stays");
        // kept by an older version for the past of winden: die Wand is meant, so it is judged anew
        List<Lookup.Result> of = Arrays.asList(new Lookup.Result(Lang.EN, "wound", new ArrayList<>()), new Lookup.Result(Lang.FA, "پیچید", new ArrayList<>()));
        for (String[] c : new String[][]{{"wand", "wand", "", "Wand"}, {"Rücken", "rücken", "exact", "rücken"}, {"Rücken", "rücken", "", "Rücken"}}) {
            sim = new Sim(google("429"), memory("refuses"));
            desk = new Desk(sim);
            desk.history.add(new Lookup(c[0], Lang.DE, of, "Google Translate", 5));
            desk.file.deleteOnExit();
            w = new Watch(sim, -1);
            LookupRun r = new LookupRun(desk, w, engine(sim, false), Services.GOOGLE, c[1], Lang.DE);
            r.exact = !c[2].isEmpty();
            if (r.begin()) r.ask();
            eq(c[3], w.shown == null ? null : w.shown.query, "the word that is meant by " + c[1] + " " + c[2]);
            eq(c[0].equals(c[3]), w.shown != null && w.shown.result(Lang.EN).text.equals("wound"), "the kept answer only for its own word: " + c[1] + " " + c[2]);
        }
    }

    /** MyMemory never explains a word: its answer for a word outside the lists is shown, as the guess it may be. */
    static void backupsWords() {
        word(Lang.DE, "bräsig", "", "stodgy", "", "کسل");
        word(Lang.DE, "Wembley", "", "Wembley", "", "ومبلی");
        word(Lang.DE, "kumm", "", "kumm", "", "کوم");
        String[][] all = {{"bräsig", "only a guess"}, {"Geomatiker", "only a guess"}, {"kumm", "not a word"}, {"blorfik", "not a word"}};
        for (String[] a : all) {
            Watch w = look(a[0], google("429"), memory("answers"), false);
            ok(w.last.startsWith(a[1]), a[0] + " from the backup: " + w.steps);
        }
        Watch w = look("bräsig", google("429"), memory("answers"), false);
        ok(w.last.contains("did you mean ["), "with the words it may be: " + w.steps);
        // Google explains every word it knows: without that a small word is not translated, a name is shown as a guess
        w = look("bräsig", google("answers"), memory("answers"), false);
        ok(w.last.startsWith("not a word"), "Google without an explanation: " + w.steps);
        w = look("Geomatiker", google("answers"), memory("answers"), false);
        ok(w.last.startsWith("only a guess"), "typed with a capital, nothing near: " + w.steps);
    }

    /** MyMemory takes 500 bytes: a Persian text of 450 letters is asked in parts and comes back whole, in order. */
    static void longForMyMemory() {
        StringBuilder b = new StringBuilder();
        for (int i = 1; b.length() < 400; i++) b.append(i == 1 ? "" : " ").append("این جمله شماره ").append(i).append(" است.");
        Server echo = (q, from, to, nth) -> {
            ok(q.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 500, "no more than it takes: " + q.length());
            return new Reply(100, "{\"responseData\":{\"translatedText\":" + Json.quote("<" + q + ">") + "},\"responseStatus\":200}");
        };
        Watch w = look(b.toString(), google("429"), echo, false);
        eq("MyMemory", w.last, "a long Persian text: " + w.steps);
        String got = w.shown == null ? "" : w.shown.result(Lang.DE).text;
        eq(b.toString(), got.replaceAll("[<>]", ""), "whole and in order");
        ok(got.indexOf("> <") > 0 && !got.matches("(?s).*[^.]>.*"), "cut at the ends of sentences: " + got);
    }

    /**
     * Every request with an answer, an error or nothing of its own, at a time of its own: whatever the order, no
     * exception, an end in time, and Google's whole answer shown last whenever it came in time.
     */
    static void anyOrder() {
        java.util.Random rnd = new java.util.Random(210);
        String[] words = {"Der Bus kommt heute nicht.", "The bus is late again.", "Haus", "Häusern", "خانه", "Gift", "anzeihen"};
        int whole = 0;
        for (int i = 0; i < 6000; i++) {
            String word = words[rnd.nextInt(words.length)];
            final long seed = rnd.nextLong();
            final List<String> how = new ArrayList<>();
            final Map<String, Long> in = new HashMap<>();
            Server g = (q, from, to, nth) -> {
                java.util.Random r = new java.util.Random(seed + 31 * nth);
                long ms = (long) (Math.pow(r.nextDouble(), 3) * 12_000);
                int k = r.nextInt(10);
                how.add("G" + to.code + " " + ms + (k < 7 ? "" : " error " + k));
                if (k < 7) in.put(q + ">" + to.code, ms);
                return k < 7 ? googles(ms, q, from, to) : k == 7 ? new Reply(ms, new IOException("http 429")) : k == 8 ? new Reply(ms, "<html>") : new Reply(ms, "{");
            };
            Server m = (q, from, to, nth) -> {
                java.util.Random r = new java.util.Random(seed + 77 + 31 * nth);
                long ms = r.nextInt(4000);
                how.add("M" + to.code + " " + ms);
                return r.nextInt(4) > 0 ? memorys(ms, q, from, to) : new Reply(ms, new IOException("http 500"));
            };
            Sim sim = new Sim(g, m);
            sim.phoneMs = rnd.nextInt(3000);
            Watch w = new Watch(sim, -1);
            String what = word + " " + how;
            try {
                run(new Desk(sim), w, engine(sim, rnd.nextBoolean()), Services.GOOGLE, word);
            } catch (RuntimeException e) {
                ok(false, what + ": " + e + " " + Arrays.toString(Arrays.copyOf(e.getStackTrace(), 4)));
                continue;
            }
            what = word + " " + how + " " + w.steps;
            eq(0, w.worse, what + " nothing worse");
            ok(!w.busy && !w.steps.isEmpty() && sim.now - w.start <= 15_100, what + " ends in time");
            if (word.equals("anzeihen")) continue;
            boolean all = true;
            Lang src = KNOWN.get(word).lang;
            for (Lang to : src.targets()) all &= in.getOrDefault(word + ">" + to.code, NEVER) < 8_000;
            if (!all) continue;
            whole++;
            eq("Google", w.last, what + " Google's answer came in time");
        }
        ok(whole > 1000, "often enough: " + whole);
    }

    /** The distance of two spellings as it is defined, a cell for each pair of letters. */
    static double plainDistance(Lang l, String a, String b, double limit) {
        double[][] d = new double[a.length() + 1][b.length() + 1];
        for (int i = 1; i <= a.length(); i++) d[i][0] = d[i - 1][0] + Spelling.indel(l, a, i - 1);
        for (int j = 1; j <= b.length(); j++) d[0][j] = d[0][j - 1] + Spelling.indel(l, b, j - 1);
        for (int i = 1; i <= a.length(); i++) {
            double least = Double.MAX_VALUE;
            for (int j = 1; j <= b.length(); j++) {
                char x = a.charAt(i - 1), y = b.charAt(j - 1);
                double v = Math.min(d[i - 1][j] + Spelling.indel(l, a, i - 1), d[i][j - 1] + Spelling.indel(l, b, j - 1));
                v = Math.min(v, d[i - 1][j - 1] + Spelling.sub(l, x, y));
                if (i > 1 && j > 1 && x == b.charAt(j - 2) && a.charAt(i - 2) == y && x != y) v = Math.min(v, d[i - 2][j - 2] + 0.5);
                d[i][j] = v;
                least = Math.min(least, v);
            }
            if (least > limit) return limit + 1;
        }
        return d[a.length()][b.length()];
    }

    /**
     * What the app knows itself is worked out on the screen's thread, also the closest word of the whole list for an
     * unknown one (Habermas, spandau): the same distances as ever, and in less than half the time they once took.
     */
    static void closestWord() {
        java.util.Random rnd = new java.util.Random(8);
        for (Words w : new Words[]{en, de, fa}) {
            int n = Math.min(w.size(), 20_000);
            String[] a = new String[40_000], b = new String[a.length];
            for (int i = 0; i < a.length; i++) {
                a[i] = w.word(rnd.nextInt(n)).toLowerCase(java.util.Locale.ROOT);
                // (every other one a word with a letter lost, doubled or swapped)
                int k = rnd.nextInt(a[i].length());
                b[i] = i % 2 == 0 ? w.word(rnd.nextInt(n)).toLowerCase(java.util.Locale.ROOT) : i % 3 == 0 ? a[i].substring(0, k) + a[i].substring(k + 1)
                        : i % 3 == 1 ? a[i].substring(0, k) + a[i].charAt(k) + a[i].substring(k) : a[i].substring(k) + a[i].substring(0, k);
            }
            int other = 0;
            long plain = Long.MAX_VALUE, fast = Long.MAX_VALUE;
            for (int round = 0; round < 5; round++) {
                double[] x = new double[a.length], y = new double[a.length];
                long t0 = System.nanoTime();
                for (int i = 0; i < a.length; i++) x[i] = plainDistance(w.lang, a[i], b[i], 3);
                long t1 = System.nanoTime();
                for (int i = 0; i < a.length; i++) y[i] = Spelling.distance(w.lang, a[i], b[i], 3);
                plain = Math.min(plain, t1 - t0);
                fast = Math.min(fast, System.nanoTime() - t1);
                for (int i = 0; i < a.length; i++) if (Math.abs(x[i] - y[i]) > 1e-9) other++;
            }
            eq(0, other, w.lang + ": the same distances");
            System.out.println(w.lang + " distances: " + plain / 1_000_000 + " ms plain, " + fast / 1_000_000 + " ms");
            ok(fast < plain / 2, w.lang + ": in less than half the time");
        }
    }

    // ------------------------------------------------------------------ main

    public static void main(String[] args) throws Exception {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        load();
        thirdHangs();
        repairs();
        pauses();
        pages();
        noNetwork();
        keptAnswers();
        remembered();
        backupsWords();
        longForMyMemory();
        anyOrder();
        closestWord();
        matrix(Boolean.getBoolean("table"));
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
