package io.github.samaliyan.trilingo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Tests of the lookup audit with made-up answers (no network). Run by tools/audit/run_audit_tests.sh. */
public final class AuditTest {
    private static int failures, checks;

    private AuditTest() { }

    public static void main(String[] args) throws Exception {
        flags();
        web();
        harness();
        System.out.println(checks + " checks, " + failures + " failed");
        if (failures > 0) System.exit(1);
    }

    static void ok(boolean c, String what) {
        checks++;
        if (!c) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    // ------------------------------------------------------------------ helpers

    static Lookup.Sense sense(String pos, String... terms) {
        return new Lookup.Sense(pos, Arrays.asList(terms));
    }

    static Lookup.Result result(Lang l, String text, Lookup.Sense... senses) {
        return new Lookup.Result(l, text, Arrays.asList(senses));
    }

    static Lookup lookup(String q, Lang src, String base, Lookup.Result... rs) {
        return new Lookup(q, src, Arrays.asList(rs), Services.NAMES[Services.GOOGLE], 1, "", base);
    }

    static boolean has(List<AuditFlags.Flag> fs, String code) {
        for (AuditFlags.Flag f : fs) if (f.code.equals(code)) return true;
        return false;
    }

    static final Dict.Entry GLEICH = Dict.parse("gleich\ten=adjective:like,similar,equal;adverb:soon,immediately,just;preposition:like"
            + "\tfa=adjective:یکسان,برابر;adverb:الان,فوراً", 0);
    static final Dict.Entry HAUS = Dict.parse("Haus\ten=noun:house,home\tfa=noun:خانه,منزل", 0);

    // ------------------------------------------------------------------ flags

    static void flags() {
        // gleich as reported: Persian حتی alone, English with adjective + adverb meanings
        AuditFlags.Facts f = new AuditFlags.Facts();
        f.typed = "gleich";
        f.dict = GLEICH;
        f.shown = lookup("gleich", Lang.DE, "", result(Lang.EN, "equal", sense("adjective", "equal", "same", "like"),
                sense("adverb", "immediately", "right away")), result(Lang.FA, "حتی"));
        List<AuditFlags.Flag> fs = AuditFlags.check(f);
        ok(has(fs, AuditFlags.FA_SINGLE), "gleich: one Persian word without kinds " + fs);
        ok(has(fs, AuditFlags.FA_NOT_IN_DICT), "gleich: حتی is none of the dictionary's Persian words " + fs);
        ok(!has(fs, AuditFlags.LATIN_IN_FA) && !has(fs, AuditFlags.UNTRANSLATED), "gleich: no other flags " + fs);

        // the same, Persian from the dictionary: no FA_NOT_IN_DICT
        f.shown = lookup("gleich", Lang.DE, "", result(Lang.EN, "equal", sense("adjective", "equal")),
                result(Lang.FA, "یكسان", sense("adjective", "یکسان", "برابر")));
        ok(!has(AuditFlags.check(f), AuditFlags.FA_NOT_IN_DICT), "dictionary's word (other ک form) is fine");
        // English that does not agree with the dictionary: not judged
        f.shown = lookup("gleich", Lang.DE, "", result(Lang.EN, "even", sense("adverb", "even")), result(Lang.FA, "حتی", sense("adverb", "حتی")));
        ok(!has(AuditFlags.check(f), AuditFlags.FA_NOT_IN_DICT), "English disagrees with the dictionary: no FA_NOT_IN_DICT");

        // gleiche as reported: meaning card for the verb gleichen, picture "different", translation adjective "same"
        f = new AuditFlags.Facts();
        f.typed = "gleiche";
        f.bases = new ArrayList<>(Arrays.asList("gleichen", "gleich"));
        f.shown = lookup("gleiche", Lang.DE, "gleich", result(Lang.EN, "same", sense("adjective", "same", "equal")),
                result(Lang.FA, "همان", sense("adjective", "همان", "یکسان")));
        f.meaningLoaded = true;
        f.meaningEmpty = false;
        f.meaningLemma = "gleichen";
        f.meaningKind = "Verb";
        f.pictureKeyword = "different";
        f.pictureSource = Pictograms.SOURCE;
        fs = AuditFlags.check(f);
        ok(has(fs, AuditFlags.KIND_MISMATCH), "gleiche: verb card for an adjective " + fs);
        ok(has(fs, AuditFlags.PICTURE_OFF), "gleiche: picture 'different' " + fs);
        ok(!has(fs, AuditFlags.BASE_FORM_ODD), "gleiche: gleich is one of the app's forms " + fs);

        // a clean answer: nothing
        f = new AuditFlags.Facts();
        f.typed = "Haus";
        f.dict = HAUS;
        f.shown = lookup("Haus", Lang.DE, "", result(Lang.EN, "house", sense("noun", "house", "home")),
                result(Lang.FA, "خانه", sense("noun", "خانه", "منزل")));
        f.meaningLoaded = true;
        f.meaningEmpty = false;
        f.meaningLemma = "Haus";
        f.meaningKind = "Noun";
        f.pictureKeyword = "Haus Einfamilienhaus";
        f.pictureSource = "Wiktionary";
        fs = AuditFlags.check(f);
        ok(fs.isEmpty(), "Haus: no flags " + fs);
        f.pictureKeyword = "Houses in Berlin.jpg";
        ok(!has(AuditFlags.check(f), AuditFlags.PICTURE_OFF), "houses ~ house");
        f.meaningEmpty = true;
        ok(has(AuditFlags.check(f), AuditFlags.NO_MEANING), "empty meaning card");

        // Latin letters in Persian, the word itself as the answer, no answer
        f = new AuditFlags.Facts();
        f.shown = lookup("Schadenfreude", Lang.DE, "", result(Lang.EN, "Schadenfreude"), result(Lang.FA, "Schadenfreude"));
        fs = AuditFlags.check(f);
        ok(has(fs, AuditFlags.LATIN_IN_FA), "Latin in Persian " + fs);
        ok(has(fs, AuditFlags.UNTRANSLATED), "untranslated " + fs);
        f.dict = Dict.parse("fair\ten=adjective:fair\tfa=adjective:منصفانه", 0);
        f.shown = lookup("fair", Lang.DE, "", result(Lang.EN, "fair"), result(Lang.FA, "منصفانه"));
        ok(!has(AuditFlags.check(f), AuditFlags.UNTRANSLATED), "fair → fair is the dictionary's word");
        f = new AuditFlags.Facts();
        f.errors.add("translation failed: offline");
        fs = AuditFlags.check(f);
        ok(has(fs, AuditFlags.EMPTY) && has(fs, AuditFlags.ERROR), "no answer " + fs);

        // Persian verb forms
        f = new AuditFlags.Facts();
        f.shown = lookup("gehen", Lang.DE, "", result(Lang.EN, "go", sense("verb", "go", "walk")),
                result(Lang.FA, "برو", sense("verb", "رفتن", "راه رفتن")));
        ok(has(AuditFlags.check(f), AuditFlags.PERSIAN_VERB_FORM), "برو for gehen");
        f.shown = lookup("gehen", Lang.DE, "", result(Lang.EN, "go", sense("verb", "go")), result(Lang.FA, "رفتن", sense("verb", "رفتن")));
        ok(!has(AuditFlags.check(f), AuditFlags.PERSIAN_VERB_FORM), "رفتن is fine");
        f.shown = lookup("einschalten", Lang.DE, "", result(Lang.EN, "turn on"), result(Lang.FA, "روشن کنید"));
        ok(has(AuditFlags.check(f), AuditFlags.PERSIAN_VERB_FORM), "روشن کنید is an order");
        f.shown = lookup("drive", Lang.EN, "", result(Lang.DE, "fahren", sense("verb", "fahren")),
                result(Lang.FA, "رانندگی کردن", sense("verb", "رانندگی کردن")));
        ok(!has(AuditFlags.check(f), AuditFlags.PERSIAN_VERB_FORM), "compound infinitive is fine");

        // base forms
        f = new AuditFlags.Facts();
        f.shown = lookup("ging", Lang.DE, "xyzq", result(Lang.EN, "went"), result(Lang.FA, "رفت"));
        ok(has(AuditFlags.check(f), AuditFlags.BASE_FORM_ODD), "unrelated base form");
        f.bases = new ArrayList<>(Arrays.asList("gehen"));
        f.shown = lookup("ging", Lang.DE, "gehen", result(Lang.EN, "went"), result(Lang.FA, "رفت"));
        ok(!has(AuditFlags.check(f), AuditFlags.BASE_FORM_ODD), "ging → gehen is fine");

        // the meaning card's kind vs the translation's kinds
        f = new AuditFlags.Facts();
        f.shown = lookup("schnell", Lang.DE, "", result(Lang.EN, "fast", sense("adjective", "fast"), sense("adverb", "quickly")),
                result(Lang.FA, "سریع", sense("adjective", "سریع")));
        f.meaningLoaded = true;
        f.meaningEmpty = false;
        f.meaningLemma = "schnell";
        f.meaningKind = "Adverb";
        ok(!has(AuditFlags.check(f), AuditFlags.KIND_MISMATCH), "adverb card for adjective+adverb: fine");
        f.meaningKind = "Noun";
        ok(has(AuditFlags.check(f), AuditFlags.KIND_MISMATCH), "noun card for adjective+adverb");

        // noise the live run had (2026 audit): none of these are flagged any more
        // a one-word Persian answer with no word kinds, for an inflected form or a word with no dictionary entry
        f = new AuditFlags.Facts();
        f.typed = "schrieb";
        f.shown = lookup("schrieb", Lang.DE, "schreiben", result(Lang.EN, "wrote", sense("verb", "write")), result(Lang.FA, "نوشت"));
        ok(!has(AuditFlags.check(f), AuditFlags.FA_SINGLE), "schrieb → نوشت: not FA_SINGLE");
        // a conjugated English form keeps a conjugated Persian (is → است)
        f = new AuditFlags.Facts();
        f.typed = "is";
        f.shown = lookup("is", Lang.EN, "", result(Lang.FA, "است", sense("verb", "است")), result(Lang.DE, "ist"));
        ok(!has(AuditFlags.check(f), AuditFlags.PERSIAN_VERB_FORM), "is → است: not PERSIAN_VERB_FORM");
        // "pronoun" is no noun: a pronoun card for a pronoun translation
        ok(AuditFlags.kind("pronoun").equals("pronoun") && AuditFlags.kind("Possessivpronomen").equals("pronoun"), "pronoun kinds");
        ok(AuditFlags.kind("Artikel").equals("article") && AuditFlags.kind("Pronominaladverb").equals("adverb"), "article, adverb kinds");
        f = new AuditFlags.Facts();
        f.shown = lookup("mein", Lang.DE, "", result(Lang.EN, "my", sense("pronoun", "my", "mine")), result(Lang.FA, "من", sense("pronoun", "من")));
        f.meaningLoaded = true;
        f.meaningEmpty = false;
        f.meaningLemma = "mein";
        f.meaningKind = "Possessivpronomen";
        ok(!has(AuditFlags.check(f), AuditFlags.KIND_MISMATCH), "a Possessivpronomen card for a pronoun");
        // Persian Wiktionary headings are word kinds too (ضمیر: pronoun)
        ok(AuditFlags.kind("ضمیر").equals("pronoun") && AuditFlags.kind("شبه جمله").equals("interjection")
                && AuditFlags.kind("phrase").isEmpty(), "Persian headings, phrase");
        // a participle whose card is its verb (verstanden → understood, an adjective): fine
        f = new AuditFlags.Facts();
        f.typed = "verstanden";
        f.bases = new ArrayList<>(Arrays.asList("verstehen"));
        f.shown = lookup("verstanden", Lang.DE, "verstehen", result(Lang.EN, "understood", sense("adjective", "understood")),
                result(Lang.FA, "فهمیده"));
        f.meaningLoaded = true;
        f.meaningEmpty = false;
        f.meaningLemma = "verstehen";
        f.meaningKind = "Verb";
        ok(!has(AuditFlags.check(f), AuditFlags.KIND_MISMATCH), "verstanden: verb card for its participle " + AuditFlags.check(f));
        // called (adjective) with the card of the verb: fine; a Persian word's card: not compared
        f = new AuditFlags.Facts();
        f.typed = "called";
        f.shown = lookup("called", Lang.EN, "called", result(Lang.DE, "genannt", sense("adjective", "genannt")), result(Lang.FA, "به نام"));
        f.meaningLoaded = true;
        f.meaningEmpty = false;
        f.meaningLemma = "called";
        f.meaningKind = "Verb";
        ok(!has(AuditFlags.check(f), AuditFlags.KIND_MISMATCH), "called: verb card for an adjective use");
        f = new AuditFlags.Facts();
        f.typed = "بود";
        f.shown = lookup("بود", Lang.FA, "", result(Lang.EN, "was", sense("verb", "was")), result(Lang.DE, "war"));
        f.meaningLoaded = true;
        f.meaningEmpty = false;
        f.meaningLemma = "بود";
        f.meaningKind = "اسم";
        ok(!has(AuditFlags.check(f), AuditFlags.KIND_MISMATCH), "بود: Persian card kinds are not compared");
        // base forms with "!" or "to": the same word
        f = new AuditFlags.Facts();
        f.typed = "danke";
        f.shown = lookup("danke", Lang.DE, "Danke!", result(Lang.EN, "thanks"), result(Lang.FA, "ممنون"));
        ok(!has(AuditFlags.check(f), AuditFlags.BASE_FORM_ODD), "danke → Danke!: not BASE_FORM_ODD");
        // Persian written with other vowel marks / spaces is the dictionary's word
        f = new AuditFlags.Facts();
        f.typed = "Haus";
        f.dict = HAUS;
        f.shown = lookup("Haus", Lang.DE, "", result(Lang.EN, "house", sense("noun", "house")), result(Lang.FA, "خانهٔ", sense("noun", "خانه")));
        ok(!has(AuditFlags.check(f), AuditFlags.FA_NOT_IN_DICT), "خانهٔ is خانه");
        ok(AuditFlags.related("hund", "schäferhund"), "a compound is related to its last part");

        ok(AuditFlags.kind("auxiliary verb").equals("verb") && AuditFlags.kind("Adjektiv").equals("adjective"), "kinds");
        ok(AuditFlags.related("gleich", "gleiche") && !AuditFlags.related("same", "different"), "related words");
    }

    // ------------------------------------------------------------------ network pacing

    /** Answers one by one from a script (the last one again when it runs out). */
    static final class Scripted implements LookupAudit.Transport {
        final List<LookupAudit.Reply> replies = new ArrayList<>();
        final List<Long> at = new ArrayList<>();
        int i;

        @Override public synchronized LookupAudit.Reply fetch(String url, int timeoutMs, String ua) {
            at.add(System.currentTimeMillis());
            LookupAudit.Reply r = replies.get(Math.min(i, replies.size() - 1));
            i++;
            return r;
        }
    }

    static final String G = "https://translate.googleapis.com/translate_a/single?q=x";

    static void web() throws IOException {
        Scripted s = new Scripted();
        s.replies.add(new LookupAudit.Reply(429, "", G));
        s.replies.add(new LookupAudit.Reply(200, "ok", G));
        LookupAudit.Web w = new LookupAudit.Web(s);
        w.log = null;
        w.intervalMs = 0;
        w.pauseMs = 60;
        ok("ok".equals(w.get(G, 1000)), "429, pause, then the answer");
        ok(w.blocks() == 1 && !w.aborted(), "one block counted");
        ok(s.at.get(1) - s.at.get(0) >= 50, "paused before trying again");

        // a "Sorry" page (200 after a redirect) is a block too
        ok(LookupAudit.Web.blocked(new LookupAudit.Reply(200, "<html><title>Sorry...</title>", "https://www.google.com/sorry/index?x")),
                "Sorry page");
        ok(!LookupAudit.Web.blocked(new LookupAudit.Reply(200, "{\"sentences\":[]}", G)), "normal answer");

        // blocked again and again: stops after 5 blocks, no request after that
        s = new Scripted();
        s.replies.add(new LookupAudit.Reply(429, "", G));
        w = new LookupAudit.Web(s);
        w.log = null;
        w.intervalMs = 0;
        w.pauseMs = 20;
        int failed = 0, stopped = 0;
        for (int k = 0; k < 6; k++) {
            try {
                w.get(G, 1000);
            } catch (LookupAudit.Aborted e) {
                stopped++;
            } catch (IOException e) {
                failed++;
            }
        }
        ok(w.aborted() && w.blocks() == 5, "aborted after 5 blocks: " + w.blocks());
        ok(failed == 2 && stopped == 4, "two failures (one retry each), then stopped: " + failed + "/" + stopped);
        ok(s.i == 5, "no request once stopped: " + s.i);

        // one request a second per service (here 80 ms); another service is not held up
        s = new Scripted();
        s.replies.add(new LookupAudit.Reply(200, "ok", G));
        w = new LookupAudit.Web(s);
        w.log = null;
        w.intervalMs = 80;
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < 3; k++) w.get(G, 1000);
        ok(System.currentTimeMillis() - t0 >= 150, "paced: " + (System.currentTimeMillis() - t0));
        t0 = System.currentTimeMillis();
        w.get("https://de.wiktionary.org/w/api.php?page=x");
        ok(System.currentTimeMillis() - t0 < 60, "other service not paced by Google's");

        // meaning requests: 404 is "no page"; picture files are never fetched
        s = new Scripted();
        s.replies.add(new LookupAudit.Reply(404, "", G));
        w = new LookupAudit.Web(s);
        w.intervalMs = 0;
        ok("".equals(w.get("https://de.wiktionary.org/w/api.php?page=x")), "404 → empty page");
        try {
            w.get("https://static.arasaac.org/pictograms/1/1_500.png");
            ok(false, "picture file fetched");
        } catch (IOException e) {
            ok(s.i == 1, "picture file refused without a request");
        }
    }

    // ------------------------------------------------------------------ the harness, end to end with the fake network

    static void harness() throws IOException {
        LookupAudit.Record p = LookupAudit.parseLine("de:Gift");
        ok(p.forced == Lang.DE && p.typed.equals("Gift"), "forced language prefix");
        p = LookupAudit.parseLine("Haus");
        ok(p.forced == null && p.typed.equals("Haus"), "automatic");

        Path assets = Paths.get("app/src/main/assets"), fixtures = Paths.get("tests/fixtures");
        if (!Files.isDirectory(assets)) {
            ok(false, "run from the repository root");
            return;
        }
        LookupAudit.Data d = LookupAudit.load(assets);
        LookupAudit.Web w = new LookupAudit.Web(new LookupAudit.FakeTransport(fixtures, d));
        w.intervalMs = 0;
        w.log = null;
        LookupAudit a = new LookupAudit(d, w);
        for (String word : new String[]{"Haus", "schön", "gehen", "house", "خانه", "gleiche", "17", "en:run"}) {
            LookupAudit.Record r = a.finish(a.translate(word));
            ok(r.shown != null, word + ": an answer");
            String line = LookupAudit.json(r);
            Map<String, Object> m = Json.obj(Json.parse(line));
            ok(m != null && Json.arr(m, "flags") != null && Json.obj(m, "results") != null, word + ": JSON line " + line);
        }
        LookupAudit.Record r = a.finish(a.translate("Haus"));
        ok(r.source == Lang.DE && r.meaning != null && !r.meaning.isEmpty(), "Haus: German with its meaning card");
        ok(r.picture != null && !r.picture.queries.isEmpty() || r.picture != null && !r.picture.image.isEmpty(), "Haus: a picture plan");
        r = a.finish(a.translate("17"));
        ok(Resolver.NUMBER.equals(r.shown.service) && r.picture != null && r.picture.source.contains("number"), "17: a number, no service");
        a.engine.shutdown();
    }
}
