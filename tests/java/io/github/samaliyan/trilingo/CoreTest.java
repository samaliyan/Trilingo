package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Pure-Java tests of the app logic (no Android, no network). Run by tests/run_core.sh. */
public final class CoreTest {
    private static int checks, failures;

    static void ok(boolean cond, String what) {
        checks++;
        if (!cond) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    static void eq(Object exp, Object got, String what) {
        ok(exp == null ? got == null : exp.equals(got), what + " — expected <" + exp + "> got <" + got + ">");
    }

    // Persian test words, written with escapes so the file stays readable in any editor.
    static final String KHANE = "\u062E\u0627\u0646\u0647";            // خانه
    static final String MANZEL = "\u0645\u0646\u0632\u0644";           // منزل
    static final String SALAM = "\u0633\u0644\u0627\u0645";            // سلام

    public static void main(String[] args) throws Exception {
        json();
        text();
        google();
        myMemory();
        spelling();
        lookupJson();
        engine();
        engineCancel();
        engineReach();
        history();
        recentSearch();
        notebookUndo();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ Json

    static void json() {
        Object o = Json.parse("{\"a\":[1,2.5,-3e2,true,false,null,\"x\\\"y\\u0041\\n\"],\"b\":{}}");
        Map<String, Object> m = Json.obj(o);
        List<Object> a = Json.arr(m, "a");
        eq(7, a.size(), "array size");
        eq(1.0, a.get(0), "int");
        eq(2.5, a.get(1), "double");
        eq(-300.0, a.get(2), "exp");
        eq(Boolean.TRUE, a.get(3), "true");
        eq(null, a.get(5), "null");
        eq("x\"yA\n", a.get(6), "escapes");
        eq(0, Json.obj(m, "b").size(), "empty object");
        List<Object> holes = Json.arr(Json.parse("[1,,2,]"));
        eq(4, holes.size(), "array with empty slots");
        eq(null, holes.get(1), "empty slot is null");
        for (String bad : new String[]{"", "{", "[1 2]", "{\"a\" 1}", "\"abc", "tru", "{\"a\":1}x", "\"\\q\""}) {
            boolean threw = false;
            try {
                Json.parse(bad);
            } catch (IllegalArgumentException e) {
                threw = true;
            }
            ok(threw, "rejects bad json: " + bad);
        }
        StringBuilder deep = new StringBuilder();
        for (int k = 0; k < 200; k++) deep.append('[');
        boolean threw = false;
        try {
            Json.parse(deep.toString());
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        ok(threw, "rejects too deep nesting");
        String tricky = "a\"b\\c\nd\te\u0001" + KHANE;
        eq(tricky, Json.parse(Json.quote(tricky)), "quote round trip");
        eq(null, Json.str(Json.obj(Json.parse("[]")), "x"), "typed access never throws");
    }

    // ------------------------------------------------------------------ Text

    static void text() {
        eq("hello world", Text.clean("  hello \n\t world  "), "clean spaces");
        eq("", Text.clean(null), "clean null");
        eq(Text.MAX_LEN, Text.clean(repeat("a", 2000)).length(), "clean cuts long text");
        String zw = "\u0645\u06CC\u200C\u0631\u0648\u0645";             // می‌روم with half-space
        eq(zw, Text.clean(zw), "half-space kept");
        eq(Text.key("House"), Text.key(" house "), "key ignores case and spaces");
        eq(Text.key("\u0639\u0644\u064A"), Text.key("\u0639\u0644\u06CC"), "key unifies Arabic yeh");
        ok(Text.hasPersian(KHANE), "persian detected");
        ok(Text.hasPersian("hello " + SALAM), "mixed persian detected");
        ok(!Text.hasPersian("Mädchen"), "german is not persian");
        ok(Text.hasLetter("a1"), "has letter");
        ok(!Text.hasLetter("123 ?!"), "no letter");
        ok(Text.hasLetter(KHANE), "persian letters count");
        eq(Lang.DE, Text.guessLatin("Mädchen"), "umlaut → german");
        eq(Lang.DE, Text.guessLatin("Straße"), "ß → german");
        eq(Lang.DE, Text.guessLatin("ich habe keine Zeit"), "german sentence");
        eq(Lang.DE, Text.guessLatin("Entschuldigung"), "german -ung word");
        eq(Lang.EN, Text.guessLatin("the weather is nice"), "english sentence");
        eq(Lang.EN, Text.guessLatin("running"), "english -ing");
        eq(Lang.EN, Text.guessLatin("table"), "tie → english");
        eq("it's \"ok\" & <b> é", Text.unescapeHtml("it&#39;s &quot;ok&quot; &amp; &lt;b&gt; &#xE9;"), "unescape html");
        eq("a & b", Text.unescapeHtml("a & b"), "lone ampersand kept");
        eq("&bogus;", Text.unescapeHtml("&bogus;"), "unknown entity kept");
        eq("&#99999999;", Text.unescapeHtml("&#99999999;"), "invalid code point kept");
        eq(Lang.EN, Lang.of("EN"), "lang of upper");
        eq(Lang.DE, Lang.of("de-AT"), "lang of region");
        eq(null, Lang.of("nl"), "other language");
        eq(null, Lang.of(null), "lang of null");
        eq("FA,DE", Lang.EN.targets()[0] + "," + Lang.EN.targets()[1], "english targets");
        eq("EN,FA", Lang.DE.targets()[0] + "," + Lang.DE.targets()[1], "german targets");
        eq("EN,DE", Lang.FA.targets()[0] + "," + Lang.FA.targets()[1], "persian targets");
    }

    static String repeat(String s, int n) {
        return String.join("", Collections.nCopies(n, s));
    }

    // ------------------------------------------------------------------ recorded service answers

    /** Google answer in the dj=1 object form. */
    static String gObj(String trans, String src, String dict, String srclangs) {
        return "{\"sentences\":[{\"trans\":" + Json.quote(trans) + ",\"orig\":\"x\",\"backend\":10},{\"translit\":\"x\"}],"
                + (dict == null ? "" : "\"dict\":" + dict + ",")
                + "\"src\":\"" + src + "\",\"confidence\":0.9,\"spell\":{},"
                + "\"ld_result\":{\"srclangs\":[" + srclangs + "],\"srclangs_confidences\":[0.9],\"extended_srclangs\":[" + srclangs + "]}}";
    }

    static void google() throws IOException {
        String dict = "[{\"pos\":\"noun\",\"terms\":[\"" + KHANE + "\",\"" + MANZEL + "\",\"" + KHANE + "\"],"
                + "\"entry\":[{\"word\":\"" + KHANE + "\",\"reverse_translation\":[\"house\",\"home\"],\"score\":0.5}],\"base_form\":\"house\",\"pos_enum\":1},"
                + "{\"pos\":\"verb\",\"entry\":[{\"word\":\"x1\"},{\"word\":\"x2\"}]}]";
        Services.Answer a = Services.parseGoogle(gObj(KHANE, "en", dict, "\"en\""), Lang.FA);
        eq(KHANE, a.result.text, "google main text");
        eq(Lang.FA, a.result.lang, "google target");
        eq("en", a.detected, "google detected");
        eq(2, a.result.senses.size(), "google senses");
        eq("noun", a.result.senses.get(0).pos, "google pos");
        eq(2, a.result.senses.get(0).terms.size(), "google duplicate term removed");
        eq("x1,x2", String.join(",", a.result.senses.get(1).terms), "google terms from entry words");
        eq(KHANE + "\u060C " + MANZEL + "\u060C x1", a.result.summary(2), "summary uses Persian comma, no duplicate");

        // sentence split in several parts
        String multi = "{\"sentences\":[{\"trans\":\"Hello. \"},{\"trans\":\"How are you?\"}],\"src\":\"de\"}";
        eq("Hello. How are you?", Services.parseGoogle(multi, Lang.EN).result.text, "google joins sentences");

        // older array form
        String arr = "[[[\"Haus\",\"house\",null,null,10]],[[\"noun\",[\"Haus\",\"Heim\"],[[\"Haus\",[\"house\"]]],\"house\",1]],\"en\",null,null,null,0.9]";
        Services.Answer b = Services.parseGoogle(arr, Lang.DE);
        eq("Haus", b.result.text, "array form text");
        eq("Haus,Heim", String.join(",", b.result.senses.get(0).terms), "array form terms");
        eq("en", b.detected, "array form src");

        // many senses / terms are capped
        StringBuilder big = new StringBuilder("[");
        for (int k = 0; k < 9; k++) {
            if (k > 0) big.append(',');
            big.append("{\"pos\":\"p").append(k).append("\",\"terms\":[");
            for (int n = 0; n < 20; n++) big.append(n > 0 ? "," : "").append("\"t").append(n).append('"');
            big.append("]}");
        }
        big.append(']');
        Services.Answer c = Services.parseGoogle(gObj("x", "en", big.toString(), "\"en\""), Lang.DE);
        eq(Services.MAX_SENSES, c.result.senses.size(), "senses capped");
        eq(Services.MAX_TERMS, c.result.senses.get(0).terms.size(), "terms capped");

        for (String bad : new String[]{"<html>blocked</html>", "{}", "{\"sentences\":[]}", "\"x\"", ""}) {
            boolean threw = false;
            try {
                Services.parseGoogle(bad, Lang.EN);
            } catch (IOException e) {
                threw = true;
            }
            ok(threw, "google rejects: " + bad);
        }
        String url = Services.googleUrl("a b&c=" + KHANE, "auto", Lang.FA);
        ok(url.startsWith("https://translate.googleapis.com/"), "google https");
        ok(url.contains("&sl=auto&tl=fa&") && url.contains("dt=bd") && url.contains("dj=1"), "google url params");
        ok(url.endsWith("q=a+b%26c%3D%D8%AE%D8%A7%D9%86%D9%87"), "google url encodes query: " + url);
    }

    static String mm(String text, int status) {
        return "{\"responseData\":{\"translatedText\":" + Json.quote(text) + ",\"match\":0.9},\"quotaFinished\":false,"
                + "\"responseStatus\":" + status + ",\"matches\":[]}";
    }

    static void myMemory() throws IOException {
        Services.Answer a = Services.parseMyMemory(mm("it&#39;s a house", 200), Lang.EN);
        eq("it's a house", a.result.text, "mymemory text unescaped");
        eq(0, a.result.senses.size(), "mymemory has no senses");
        eq("house", Services.parseMyMemory(mm("house", 200).replace("200", "\"200\""), Lang.EN).result.text, "status as string");
        for (String bad : new String[]{mm("x", 403), mm("MYMEMORY WARNING: YOU USED ALL AVAILABLE FREE TRANSLATIONS", 200),
                mm("", 200), "not json", "[]"}) {
            boolean threw = false;
            try {
                Services.parseMyMemory(bad, Lang.EN);
            } catch (IOException e) {
                threw = true;
            }
            ok(threw, "mymemory rejects: " + bad);
        }
        eq("https://api.mymemory.translated.net/get?q=Haus&langpair=de%7Cen", Services.myMemoryUrl("Haus", Lang.DE, Lang.EN), "mymemory url");
    }

    // ------------------------------------------------------------------ "Did you mean"

    static void spelling() throws IOException {
        String withSpell = gObj("hous", "en", null, "\"en\"").replace("\"spell\":{}",
                "\"spell\":{\"spell_html_res\":\"<b><i>house</i></b>\",\"spell_res\":\"house\",\"correction_type\":[1]}");
        eq("house", Services.parseGoogle(withSpell, Lang.FA).suggestion, "spell_res read");
        eq("", Services.parseGoogle(gObj("x", "en", null, ""), Lang.FA).suggestion, "no correction → empty");
        String arr = "[[[\"Haus\",\"hous\"]],null,\"en\",null,null,null,null,[\"<b><i>house</i></b>\",\"house\",null,null,null,true]]";
        eq("house", Services.parseGoogle(arr, Lang.DE).suggestion, "array form correction");
        eq("it's here", Services.suggestion("<b>it&#39;s</b>  here"), "html removed from correction");
        eq("", Services.suggestion(null), "null correction");
        eq("", Services.parseMyMemory(mm("x", 200), Lang.EN).suggestion, "mymemory has no correction");
        ok(Services.googleUrl("x", "auto", Lang.FA).contains("dt=qc"), "google asks for corrections");
        ok(Services.googleUrl("x", "auto", Lang.FA).contains("dt=md") && !Services.googleUrl("a b", "auto", Lang.FA).contains("dt=md"),
                "definitions only for one word");

        Lookup a = new Lookup("hous", Lang.EN, sample("x", Lang.EN, 1).results, "Google Translate", 1, "house");
        ok(a.hasSuggestion(), "lookup keeps suggestion");
        eq("house", a.withTime(5).suggestion, "withTime keeps suggestion");
        Lookup b = new Lookup("House ", Lang.EN, sample("x", Lang.EN, 1).results, "Google Translate", 1, "house");
        ok(!b.hasSuggestion(), "case/space-only correction ignored");
        Lookup c = Lookup.fromJson(Json.parse(a.toJson()));
        eq("house", c == null ? null : c.suggestion, "suggestion saved and read back");
        Lookup old = Lookup.fromJson(Json.parse(sample("y", Lang.EN, 1).toJson().replace(",\"sg\":\"\"", "")));
        ok(old != null && !old.hasSuggestion(), "history from version without suggestions still reads");

        Fake f = new Fake();
        f.answers.put("sl=auto&tl=fa", withSpell);
        f.answers.put("sl=auto&tl=de", gObj("Haus", "en", null, "\"en\""));
        f.answers.put("sl=auto&tl=en", gObj("hous", "en", null, "\"en\""));
        eq("house", new Engine(f).translate("hous", null, Services.GOOGLE, 1).suggestion, "engine passes correction on");
        f = new Fake();
        f.answers.put("sl=de&tl=en", gObj("x", "de", null, ""));
        f.answers.put("sl=de&tl=fa", withSpell.replace("house", "Schmetterling"));
        eq("Schmetterling", new Engine(f).translate("Schmeterling", Lang.DE, Services.GOOGLE, 1).suggestion, "correction from second answer");
    }

    // ------------------------------------------------------------------ Lookup JSON

    static Lookup sample(String q, Lang src, long t) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang l : src.targets()) {
            List<Lookup.Sense> ss = new ArrayList<>();
            List<String> terms = new ArrayList<>();
            terms.add(l.code + "-1");
            terms.add(l.code + "-2 \"q\"");
            ss.add(new Lookup.Sense("noun", terms));
            rs.add(new Lookup.Result(l, l.code + ":" + q, ss));
        }
        return new Lookup(q, src, rs, "Google Translate", t);
    }

    static void lookupJson() {
        Lookup l = sample("Haus \"x\"\n" + KHANE, Lang.DE, 1234567890123L);
        Lookup r = Lookup.fromJson(Json.parse(l.toJson()));
        ok(r != null, "lookup round trip");
        if (r == null) return;
        eq(l.query, r.query, "rt query");
        eq(Lang.DE, r.source, "rt source");
        eq(1234567890123L, r.time, "rt time");
        eq("Google Translate", r.service, "rt service");
        eq(Lang.EN, r.results.get(0).lang, "rt order");
        eq(l.results.get(1).text, r.results.get(1).text, "rt text");
        eq("fa-2 \"q\"", r.results.get(1).senses.get(0).terms.get(1), "rt terms");
        ok(r.result(Lang.FA) != null && r.result(Lang.DE) == null, "result by language");
        eq(null, Lookup.fromJson(Json.parse("{\"q\":\"x\",\"src\":\"nl\",\"r\":[]}")), "unknown source rejected");
        eq(null, Lookup.fromJson(Json.parse("{\"q\":\"x\",\"src\":\"en\",\"r\":[{\"l\":\"fa\",\"x\":\"y\"}]}")), "one result rejected");
        eq(null, Lookup.fromJson(Json.parse("{\"q\":\"x\",\"src\":\"en\",\"r\":[{\"l\":\"en\",\"x\":\"y\"},{\"l\":\"fa\",\"x\":\"y\"}]}")), "result in source language rejected");
        eq(null, Lookup.fromJson("text"), "non-object rejected");
    }

    // ------------------------------------------------------------------ Engine with a fake network

    static class Fake implements Engine.Http {
        final Map<String, String> answers = new ConcurrentHashMap<>();
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        boolean googleDown, memoryDown, offline;

        @Override public String get(String url, int timeoutMs) throws IOException {
            calls.add(url);
            if (offline) throw new UnknownHostException("no network");
            if (googleDown && url.contains("googleapis")) throw new IOException("http 429");
            if (memoryDown && url.contains("mymemory")) throw new IOException("http 500");
            // the longest key that matches (q=toten before q=tot), so the answer does not depend on the map's order
            String best = null;
            for (String k : answers.keySet()) if (url.contains(k) && (best == null || k.length() > best.length())) best = k;
            if (best != null) return answers.get(best);
            throw new IOException("no fake answer for " + url);
        }
    }

    static void engine() throws IOException {
        // English word, automatic
        Fake f = new Fake();
        f.answers.put("sl=auto&tl=fa", gObj(KHANE, "en", "[{\"pos\":\"noun\",\"terms\":[\"" + KHANE + "\"]}]", "\"en\""));
        f.answers.put("sl=auto&tl=de", gObj("Haus", "en", null, "\"en\""));
        f.answers.put("sl=auto&tl=en", gObj("house", "en", null, "\"en\""));
        Engine e = new Engine(f);
        Lookup l = e.translate("house", null, Services.GOOGLE, 5);
        eq(Lang.EN, l.source, "auto english source");
        eq(Lang.FA, l.results.get(0).lang, "english → persian first");
        eq(KHANE, l.results.get(0).text, "english → persian text");
        eq("Haus", l.results.get(1).text, "english → german text");
        eq(1, l.results.get(0).senses.size(), "senses kept");
        // (the third is given up when the two needed are here: with answers this fast it may not have started)
        ok(f.calls.size() == 2 || f.calls.size() == 3, "auto latin = 3 parallel requests");
        eq("Google Translate", l.service, "service name");
        eq(5L, l.time, "time");

        // German word, automatic
        f = new Fake();
        f.answers.put("sl=auto&tl=fa", gObj(KHANE, "de", null, "\"de\""));
        f.answers.put("sl=auto&tl=de", gObj("Haus", "de", null, "\"de\""));
        f.answers.put("sl=auto&tl=en", gObj("house", "de", null, "\"de\""));
        e = new Engine(f);
        l = e.translate("Haus", null, Services.GOOGLE, 1);
        eq(Lang.DE, l.source, "auto german source");
        eq("house", l.results.get(0).text, "german → english first");
        eq(KHANE, l.results.get(1).text, "german → persian second");

        // the request not needed fails (English to English, rate-limited): still Google's full answer
        f = new Fake();
        f.answers.put("sl=auto&tl=fa", gObj(KHANE, "en", null, "\"en\""));
        f.answers.put("sl=auto&tl=de", gObj("Haus", "en", null, "\"en\""));
        l = new Engine(f).translate("house", null, Services.GOOGLE, 1);
        eq("Google Translate", l.service, "an unneeded failed request does not cost Google's answer");
        eq("Haus", l.results.get(1).text, "german kept");
        // the needed one fails: the backup service
        f = new Fake();
        f.answers.put("sl=auto&tl=fa", gObj(KHANE, "en", null, "\"en\""));
        f.answers.put("sl=auto&tl=en", gObj("house", "en", null, "\"en\""));
        f.answers.put("langpair=en%7Cfa", mm(KHANE, 200));
        f.answers.put("langpair=en%7Cde", mm("Haus", 200));
        eq("MyMemory", new Engine(f).translate("house", null, Services.GOOGLE, 1).service, "a needed failed request: backup");

        // Google does not answer at all: the backup is asked in time, the whole lookup ends within its limit
        Fake slow = new Fake() {
            @Override public String get(String url, int timeoutMs) throws IOException {
                if (url.contains("googleapis")) {
                    try {
                        Thread.sleep(Math.min(timeoutMs, 3000));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                    throw new java.net.SocketTimeoutException("read timed out");
                }
                return super.get(url, timeoutMs);
            }
        };
        slow.answers.put("langpair=en%7Cfa", mm(KHANE, 200));
        slow.answers.put("langpair=en%7Cde", mm("Haus", 200));
        Engine se = new Engine(slow);
        se.total = 1500;
        se.backupMin = 600;
        long t0 = System.nanoTime();
        l = se.translate("house", null, Services.GOOGLE, 1);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        eq("MyMemory", l.service, "no answer from Google: the backup");
        ok(ms < 1500, "within the time of a lookup (" + ms + " ms)");
        // nothing answers: the failure comes within the limit, not after a minute
        Fake dead = new Fake() {
            @Override public String get(String url, int timeoutMs) throws IOException {
                try {
                    Thread.sleep(timeoutMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
                throw new java.net.SocketTimeoutException("read timed out");
            }
        };
        Engine de = new Engine(dead);
        de.total = 1500;
        de.backupMin = 600;
        t0 = System.nanoTime();
        boolean failed = false;
        try {
            de.translate("Haus", null, Services.GOOGLE, 1);
        } catch (Engine.Failure x) {
            failed = true;
        }
        ms = (System.nanoTime() - t0) / 1_000_000L;
        ok(failed, "no service: a failure");
        ok(ms < 2200, "and it comes in time (" + ms + " ms)");

        // Detected as Dutch: candidate list contains German → translate again from German
        f = new Fake();
        f.answers.put("sl=auto&tl=", gObj("?", "nl", null, "\"nl\",\"de\""));
        f.answers.put("sl=de&tl=en", gObj("thanks", "de", null, "\"de\""));
        f.answers.put("sl=de&tl=fa", gObj(KHANE, "de", null, "\"de\""));
        e = new Engine(f);
        l = e.translate("Dank", null, Services.GOOGLE, 1);
        eq(Lang.DE, l.source, "dutch detection → german candidate");
        eq("thanks", l.results.get(0).text, "re-translated from german");
        long forced = f.calls.stream().filter(u -> u.contains("sl=de")).count();
        ok(forced == 2 && f.calls.size() <= 5, "3 auto (at most) + 2 forced requests: " + f.calls.size());

        // Detected as French, no candidates: guess (umlaut → German)
        f = new Fake();
        f.answers.put("sl=auto&tl=", gObj("?", "fr", null, ""));
        f.answers.put("sl=de&tl=en", gObj("girl", "de", null, ""));
        f.answers.put("sl=de&tl=fa", gObj("x", "de", null, ""));
        l = new Engine(f).translate("Mädchen", null, Services.GOOGLE, 1);
        eq(Lang.DE, l.source, "unknown detection → guess german");

        // Persian text: no detection needed, 2 requests
        f = new Fake();
        f.answers.put("sl=fa&tl=en", gObj("house", "fa", null, "\"fa\""));
        f.answers.put("sl=fa&tl=de", gObj("Haus", "fa", null, "\"fa\""));
        l = new Engine(f).translate(KHANE, null, Services.GOOGLE, 1);
        eq(Lang.FA, l.source, "persian source");
        eq("house", l.results.get(0).text, "persian → english first");
        eq("Haus", l.results.get(1).text, "persian → german second");
        eq(2, f.calls.size(), "persian = 2 requests");

        // Forced language (user tapped DE for an English-looking word)
        f = new Fake();
        f.answers.put("sl=de&tl=en", gObj("poison", "de", null, ""));
        f.answers.put("sl=de&tl=fa", gObj("x", "de", null, ""));
        l = new Engine(f).translate("Gift", Lang.DE, Services.GOOGLE, 1);
        eq(Lang.DE, l.source, "forced source");
        eq("poison", l.results.get(0).text, "forced german → english");
        ok(f.calls.stream().noneMatch(u -> u.contains("sl=auto")), "forced makes no auto request");

        // Google blocked → MyMemory backup
        f = new Fake();
        f.googleDown = true;
        f.answers.put("langpair=de%7Cen", mm("girl", 200));
        f.answers.put("langpair=de%7Cfa", mm(KHANE, 200));
        l = new Engine(f).translate("Mädchen", null, Services.GOOGLE, 1);
        eq("MyMemory", l.service, "fallback to mymemory");
        eq(Lang.DE, l.source, "mymemory guessed german");
        eq("girl", l.results.get(0).text, "mymemory text");

        // MyMemory chosen and working
        f = new Fake();
        f.answers.put("langpair=en%7Cfa", mm(KHANE, 200));
        f.answers.put("langpair=en%7Cde", mm("Haus", 200));
        l = new Engine(f).translate("house", null, Services.MYMEMORY, 1);
        eq("MyMemory", l.service, "mymemory preferred");
        ok(f.calls.stream().noneMatch(u -> u.contains("googleapis")), "google not asked when mymemory works");

        // MyMemory chosen but down → Google
        f = new Fake();
        f.memoryDown = true;
        f.answers.put("sl=en&tl=fa", gObj(KHANE, "en", null, ""));
        f.answers.put("sl=en&tl=de", gObj("Haus", "en", null, ""));
        l = new Engine(f).translate("house", Lang.EN, Services.MYMEMORY, 1);
        eq("Google Translate", l.service, "mymemory down → google");

        // Both fail: service failure vs offline
        f = new Fake();
        f.googleDown = true;
        f.memoryDown = true;
        try {
            new Engine(f).translate("house", null, Services.GOOGLE, 1);
            ok(false, "both down must fail");
        } catch (Engine.Failure x) {
            ok(!x.offline, "both down = service failure, not offline");
        }
        f = new Fake();
        f.offline = true;
        try {
            new Engine(f).translate("house", null, Services.GOOGLE, 1);
            ok(false, "offline must fail");
        } catch (Engine.Failure x) {
            ok(x.offline, "no network = offline");
        }
        // One of three parallel requests broken (bad answer) → falls back
        f = new Fake();
        f.answers.put("sl=auto&tl=fa", gObj(KHANE, "en", null, "\"en\""));
        f.answers.put("sl=auto&tl=de", "<html>error</html>");
        f.answers.put("sl=auto&tl=en", gObj("house", "en", null, "\"en\""));
        f.answers.put("langpair=en%7Cfa", mm(KHANE, 200));
        f.answers.put("langpair=en%7Cde", mm("Haus", 200));
        l = new Engine(f).translate("house", null, Services.GOOGLE, 1);
        eq("MyMemory", l.service, "broken google answer → backup");
        eq("Haus", l.results.get(1).text, "backup german");
    }

    // ------------------------------------------------------------------ Engine: superseded lookups

    /**
     * A slow service (every request takes 4 s, unless the lookup is cancelled): three older lookups whose
     * requests fill all six threads and more are given up when no longer wanted; the newest one is answered
     * at once instead of waiting behind them (and running into "no answer in time").
     */
    static void engineCancel() throws Exception {
        final java.util.concurrent.atomic.AtomicInteger interrupted = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger started = new java.util.concurrent.atomic.AtomicInteger();
        Fake slow = new Fake() {
            @Override public String get(String url, int timeoutMs) throws IOException {
                if (url.contains("q=old")) {
                    started.incrementAndGet();
                    try {
                        Thread.sleep(4000);
                    } catch (InterruptedException ie) {
                        interrupted.incrementAndGet();
                        throw new java.io.InterruptedIOException("cut off");
                    }
                    throw new java.net.SocketTimeoutException("read timed out");
                }
                return super.get(url, timeoutMs);
            }
        };
        slow.answers.put("sl=auto&tl=fa", gObj(KHANE, "en", null, "\"en\""));
        slow.answers.put("sl=auto&tl=de", gObj("Haus", "en", null, "\"en\""));
        slow.answers.put("sl=auto&tl=en", gObj("house", "en", null, "\"en\""));
        Engine e = new Engine(slow);
        // each old lookup is wanted until the newest one starts (then all at once are not)
        final java.util.concurrent.atomic.AtomicBoolean oldWanted = new java.util.concurrent.atomic.AtomicBoolean(true);
        List<Thread> olds = new ArrayList<>();
        final List<Engine.Failure> oldFailures = Collections.synchronizedList(new ArrayList<>());
        final List<Lookup> oldAnswers = Collections.synchronizedList(new ArrayList<>());
        for (int k = 0; k < 3; k++) {
            final int n = k;
            Thread t = new Thread(() -> {
                try {
                    oldAnswers.add(e.translate("old" + n, null, Services.GOOGLE, 1, oldWanted::get));
                } catch (Engine.Failure x) {
                    oldFailures.add(x);
                }
            });
            t.start();
            olds.add(t);
            Thread.sleep(60);
        }
        // the old requests hold the threads (9 requests, 6 threads)
        for (int k = 0; k < 60 && started.get() < 6; k++) Thread.sleep(50);
        Thread.sleep(100);
        eq(6, started.get(), "old lookups fill all threads (9 requests, 6 started)");
        oldWanted.set(false);
        long t0 = System.nanoTime();
        Lookup l = e.translate("house", null, Services.GOOGLE, 1, () -> true);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        eq("Haus", l.results.get(1).text, "the newest lookup is answered");
        ok(ms < 1500, "at once, not behind the old lookups (" + ms + " ms)");
        for (Thread t : olds) t.join(5000);
        eq(0, oldAnswers.size(), "old lookups give no answer");
        eq(3, oldFailures.size(), "old lookups end");
        boolean allCancelled = true;
        for (Engine.Failure x : oldFailures) allCancelled &= x.cancelled && !x.offline;
        ok(allCancelled, "old lookups end as cancelled (not shown as a failure), not offline");
        ok(interrupted.get() >= 1, "requests under way are cut off (" + interrupted.get() + ")");
        eq(6, started.get(), "queued old requests never start");
        // the default (always wanted) still works as before
        eq("Google Translate", e.translate("house", null, Services.GOOGLE, 1).service, "plain translate still works");
        e.shutdown();
    }

    // ------------------------------------------------------------------ Engine: offline or unreachable

    static void engineReach() {
        ok(Engine.isOffline(new UnknownHostException("x")), "unknown host = offline");
        ok(!Engine.isOffline(new javax.net.ssl.SSLHandshakeException("portal")), "ssl failure alone is not 'offline'");
        ok(Engine.isUnreachable(new javax.net.ssl.SSLHandshakeException("portal")), "ssl handshake failure = unreachable");
        ok(Engine.isUnreachable(new IOException("wrapped", new javax.net.ssl.SSLPeerUnverifiedException("cert"))), "ssl cause = unreachable");
        ok(Engine.isUnreachable(new java.net.SocketTimeoutException("read timed out")), "no answer = unreachable");
        ok(Engine.isUnreachable(new java.net.ConnectException("refused")), "offline = unreachable");
        ok(!Engine.isUnreachable(new IOException("http 429")), "an error answer was reached");
        ok(!Engine.isUnreachable(new IOException("empty answer")), "an empty answer was reached");

        // captive portal: every request fails in the TLS handshake → unreachable, not offline
        Fake portal = new Fake() {
            @Override public String get(String url, int timeoutMs) throws IOException {
                calls.add(url);
                throw new javax.net.ssl.SSLHandshakeException("Chain validation failed");
            }
        };
        try {
            new Engine(portal).translate("house", null, Services.GOOGLE, 1);
            ok(false, "portal must fail");
        } catch (Engine.Failure x) {
            ok(!x.offline && x.unreachable && !x.cancelled, "captive portal = unreachable (offline when the network is not validated)");
        }
        // one service blocked by the portal, the other answers with an error: reached, a service failure
        Fake mixed = new Fake() {
            @Override public String get(String url, int timeoutMs) throws IOException {
                if (url.contains("googleapis")) throw new javax.net.ssl.SSLHandshakeException("portal");
                throw new IOException("http 500");
            }
        };
        try {
            new Engine(mixed).translate("house", null, Services.GOOGLE, 1);
            ok(false, "mixed must fail");
        } catch (Engine.Failure x) {
            ok(!x.offline && !x.unreachable, "a service that answered: not unreachable");
        }
        Fake off = new Fake();
        off.offline = true;
        try {
            new Engine(off).translate("house", null, Services.GOOGLE, 1);
            ok(false, "offline must fail");
        } catch (Engine.Failure x) {
            ok(x.offline && x.unreachable, "offline is also unreachable");
        }
    }

    // ------------------------------------------------------------------ Notebook: undo of a removed recent word

    static void notebookUndo() throws IOException {
        File dir = Files.createTempDirectory("trilingo-nb").toFile();
        File file = new File(dir, "notebook.json");
        Notebook nb = new Notebook(file);
        List<Lookup> recent = new ArrayList<>();
        recent.add(sample("Hund", Lang.DE, 1_000));
        List<Notebook.Card> due = nb.due(null, recent, 10_000, 10);
        eq(1, due.size(), "a recent word to review");
        Notebook.Card c = due.get(0);
        nb.answer(c, Notebook.GOOD, 10_000);
        nb.answer(c, Notebook.GOOD, 10_000 + 2 * Notebook.DAY);
        Notebook.Card before = nb.get(Lang.DE, "Hund");
        ok(before != null && before.reps == 2, "reviewed twice");
        double interval = before.interval;
        long dueAt = before.due;
        Notebook.Card taken = nb.takeRecent(Lang.DE, "Hund");
        ok(taken != null && nb.get(Lang.DE, "Hund") == null, "removed from Recent: its card goes");
        eq(null, new Notebook(file).get(Lang.DE, "Hund"), "and is gone from the file");
        nb.putBack(taken);
        Notebook.Card back = new Notebook(file).get(Lang.DE, "Hund");
        ok(back != null && back.reps == 2 && back.interval == interval && back.due == dueAt,
                "undo brings the review progress back (and keeps it in the file)");
        // a saved word keeps its card: nothing taken, nothing to put back
        nb.save(Lang.EN, "dog", "Hund", "", 5);
        eq(null, nb.takeRecent(Lang.EN, "dog"), "a saved word's card is not taken");
        ok(nb.isSaved(Lang.EN, "dog"), "and stays saved");
        nb.putBack(null);                                     // nothing removed: no harm
    }

    // ------------------------------------------------------------------ History

    static void history() throws IOException {
        File dir = Files.createTempDirectory("trilingo").toFile();
        File file = new File(dir, "history.json");
        History h = new History(file);
        eq(0, h.items().size(), "empty history");
        h.add(sample("house", Lang.EN, 1_000_000));
        h.add(sample("Haus", Lang.DE, 2_000_000));
        eq("Haus", h.items().get(0).query, "newest first");
        h.add(sample("HOUSE ", Lang.EN, 3_000_000));
        eq(2, h.items().size(), "same word not repeated");
        eq("HOUSE ", h.items().get(0).query, "repeated word moves to top");
        ok(h.find("house", null) != null, "find ignores case");
        ok(h.find("house", Lang.DE) == null, "find with other forced language");
        ok(h.find("Haus", Lang.DE) != null, "find with forced language");
        ok(h.find("nothing", null) == null, "find missing");

        // A prefix in a different language can be a complete word, not unfinished input.
        History bilingual = new History(null);
        bilingual.add(sample("Art", Lang.DE, 4_000_000));
        bilingual.add(sample("artist", Lang.EN, 4_001_000));
        eq(2, bilingual.items().size(), "keep a prefix in another language");
        ok(bilingual.find("Art", Lang.DE) != null, "German word survives an English search");

        // typing "Wohn" then "Wohnung" quickly → one entry
        h.add(sample("Wohn", Lang.DE, 10_000_000));
        h.add(sample("Wohnung", Lang.DE, 10_003_000));
        eq("Wohnung", h.items().get(0).query, "longer word replaces unfinished one");
        eq(3, h.items().size(), "unfinished word removed");
        // the same later (not quick) → both kept
        h.add(sample("Kind", Lang.DE, 20_000_000));
        h.add(sample("Kinder", Lang.DE, 20_000_000 + History.MERGE_MS + 1));
        eq(5, h.items().size(), "slow lookups are separate entries");
        // a shorter word right after a longer one ("Hausaufgabe", then "Haus" tapped): both kept
        h.add(sample("Hausaufgabe", Lang.DE, 30_000_000));
        h.add(sample("Hausa", Lang.DE, 30_002_000));
        eq("Hausa", h.items().get(0).query, "shorter word on top");
        eq("Hausaufgabe", h.items().get(1).query, "the longer word is not dropped by a shorter one");
        h.remove(h.items().get(0));
        h.remove(h.items().get(0));
        eq(5, h.items().size(), "back to five");

        // persisted
        History h2 = new History(file);
        eq(5, h2.items().size(), "history reloaded");
        eq("Kinder", h2.items().get(0).query, "reloaded order");
        eq(h.items().get(2).results.get(1).text, h2.items().get(2).results.get(1).text, "reloaded content");
        h2.remove(h2.items().get(0));
        eq(4, new History(file).items().size(), "remove persisted");

        // max size
        for (int k = 0; k < History.MAX + 40; k++) h2.add(sample("w" + k, Lang.EN, 100_000_000L + k * 100_000L));
        eq(History.MAX, h2.items().size(), "history capped");
        eq("w" + (History.MAX + 39), h2.items().get(0).query, "cap keeps newest");

        h2.clear();
        eq(0, new History(file).items().size(), "clear persisted");

        // damaged file
        Files.write(file.toPath(), "[{\"q\":\"x\"".getBytes(StandardCharsets.UTF_8));
        eq(0, new History(file).items().size(), "damaged file → empty history, no crash");
        Files.write(file.toPath(), ("[" + sample("ok", Lang.EN, 1).toJson() + ",{\"bad\":1},42]").getBytes(StandardCharsets.UTF_8));
        eq(1, new History(file).items().size(), "bad entries skipped, good kept");
        ok(!new File(dir, "history.json.tmp").exists(), "no temp file left");
    }

    /** Search in Recent: the word or a translation shown, whatever the case, the dots or the article typed. */
    static void recentSearch() {
        History h = new History(null);
        h.add(new Lookup("müde", Lang.DE, java.util.Arrays.asList(new Lookup.Result(Lang.EN, "tired", new ArrayList<>()),
                new Lookup.Result(Lang.FA, "خسته", new ArrayList<>())), "t", 1));
        h.add(new Lookup("Haus", Lang.DE, java.util.Arrays.asList(new Lookup.Result(Lang.EN, "house",
                java.util.Arrays.asList(new Lookup.Sense("noun", java.util.Arrays.asList("house", "home", "building")))),
                new Lookup.Result(Lang.FA, "خانه", new ArrayList<>())), "t", 2));
        h.add(new Lookup("کتاب", Lang.FA, java.util.Arrays.asList(new Lookup.Result(Lang.DE, "Buch", new ArrayList<>()),
                new Lookup.Result(Lang.EN, "book", new ArrayList<>())), "t", 3));
        java.util.Set<Lang> all = java.util.EnumSet.allOf(Lang.class);
        eq("کتاب Haus müde", found(h.search("", all)), "nothing typed: every word, newest first");
        eq("müde", found(h.search("Mude", all)), "without the dots, in capitals");
        eq("Haus", found(h.search("das Haus", all)), "with its article");
        eq("Haus", found(h.search("building", all)), "by another meaning");
        eq("Haus", found(h.search("خانه", all)), "by its Persian meaning");
        eq("کتاب", found(h.search("كتاب", all)), "Arabic letters for the Persian ones");
        eq("", found(h.search("Hund", all)), "not there");
        eq("", found(h.search("خسته", java.util.EnumSet.of(Lang.DE, Lang.EN))), "a translation that is not shown is not found");
    }

    private static String found(List<Lookup> l) {
        StringBuilder b = new StringBuilder();
        for (Lookup x : l) b.append(b.length() == 0 ? "" : " ").append(x.query);
        return b.toString();
    }
}
