package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Texts longer than one request takes, and texts of several lines: which ones they are, how they are cut, and their
 * translations put together again, also when a part fails. With the made-up network of {@link LookupNetTest}.
 */
public final class LongTextTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL: " + what + " — expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static Resolver r;

    static boolean needed(String t) {
        return LongText.needed(t, r);
    }

    /** The parts with what stands between them: the text again. */
    static String together(LongText t) {
        StringBuilder b = new StringBuilder();
        for (ScanFlow.Part p : t.parts) b.append(b.length() > 0 ? p.glue : "").append(p.text);
        return b.toString();
    }

    // ------------------------------------------------------------------ which texts, and their lines

    static void which() {
        for (String one : new String[]{"Haus", "  Haus \n", "Der Bus kommt heute nicht.", "Der Bus kommt\nheute nicht.", "Der Bus kommt heute\r\nnicht zur Halte-\r\nstelle.",
                "He was late because\nthe bus did not come.", "", "\n\n"})
            ok(!needed(one), "one lookup: " + one);
        for (String[] a : new String[][]{{"Milch\nBrot\nEier", "Milch\nBrot\nEier"}, {"Hausstraße 5\n10115 Berlin", "Hausstraße 5\n10115 Berlin"},
                {"شیر\nنان\nتخم مرغ", "شیر\nنان\nتخم مرغ"}, {"سلام علی\nخوبی؟", "سلام علی\nخوبی؟"},
                {"Sehr geehrte Frau Weber,\n\nich kann morgen leider\nnicht kommen.\n\n\n\nMit freundlichen Grüßen\nAli", "Sehr geehrte Frau Weber,\n\nich kann morgen leider nicht kommen.\n\nMit freundlichen Grüßen\nAli"},
                {"Hello Ali,\nhow are you?\nSee you tomorrow!", "Hello Ali,\nhow are you?\nSee you tomorrow!"}}) {
            ok(needed(a[0]), "lines of their own: " + a[0]);
            eq(a[1], LongText.of(a[0], null, r).text, "the lines are kept, broken sentences are joined");
        }
        // copied from a page with narrow lines
        String narrow = "من دیروز به دفتر شما آمدم ولی هیچ کس آنجا نبود و\nبه همین دلیل نتوانستم مدارکم را تحویل بدهم. لطفاً\nبه من خبر بدهید.\nبا احترام";
        eq("من دیروز به دفتر شما آمدم ولی هیچ کس آنجا نبود و به همین دلیل نتوانستم مدارکم را تحویل بدهم. لطفاً به من خبر بدهید.\nبا احترام",
                LongText.of(narrow, null, r).text, "a Persian sentence broken into lines is one again");
    }

    // ------------------------------------------------------------------ parts

    static String persian(int sentences) {
        StringBuilder b = new StringBuilder("سلام خانم وبر،\n\n");
        for (int i = 1; i <= sentences; i++) b.append(i == 1 ? "" : i % 9 == 0 ? "\n\n" : " ").append(i % 4 == 0 ? "آیا شماره " + i + " درست است؟" : "این جمله شماره " + i + " است و کمی بلندتر از بقیه نوشته شده است.");
        return b.append("\n\nبا احترام\nعلی").toString();
    }

    static void parts() {
        String text = persian(30);
        LongText t = LongText.of(text, null, r);
        eq(Lang.FA, t.lang, "a Persian letter");
        eq(text, t.text, "as it was written");
        eq(text, together(t), "nothing is lost between the parts");
        ok(t.parts.size() >= 3, "in parts: " + t.parts.size());
        for (ScanFlow.Part p : t.parts) {
            ok(p.text.length() <= Text.MAX_LEN, "no more than a service takes: " + p.text.length());
            ok(p.text.matches("(?s).*[.؟،]|(?s).*علی"), "cut where a sentence ends: …" + p.text.substring(Math.max(0, p.text.length() - 30)));
            eq(Lang.FA, p.lang, "its language");
        }
        // questions end a sentence too
        StringBuilder q = new StringBuilder();
        for (int i = 1; i <= 20; i++) q.append(i == 1 ? "" : " ").append("آیا فردا ساعت ").append(i).append(" می توانم به دفتر شما بیایم؟");
        t = LongText.of(q.toString(), null, r);
        ok(t.parts.size() >= 2, "a text of questions: " + t.parts.size());
        for (ScanFlow.Part p : t.parts) ok(p.text.endsWith("؟"), "cut after a question: …" + p.text.substring(p.text.length() - 20));
        // a German quotation in a Persian letter is translated from German
        t = LongText.of("سلام، این نامه را گرفتم و نمی فهمم چه می خواهد:\n\nBitte bringen Sie Ihren Ausweis und die Unterlagen mit.\n\nلطفاً کمکم کنید.", null, r);
        eq("[FA, DE, FA]", langs(t), "each paragraph in its language");
        t = LongText.of("Milk\nBread\nسلام", Lang.DE, r);
        eq(Lang.DE, t.lang, "the chosen language");
        t = LongText.of("Please bring your passport.\nThank you very much for your help.", null, r);
        eq(Lang.EN, t.lang, "English");
        // a long text goes on when asked for
        t = LongText.of(persian(200), null, r);
        int end = t.round(), n = 0;
        for (int i = 0; i < end; i++) n += t.parts.get(i).text.length();
        ok(end < t.parts.size() && n <= LongText.ROUND && n > LongText.ROUND - 500, "a round of about two pages: " + n);
    }

    static String langs(LongText t) {
        List<Lang> out = new ArrayList<>();
        for (ScanFlow.Part p : t.parts) out.add(p.lang);
        return out.toString();
    }

    // ------------------------------------------------------------------ translated

    /** Every line in brackets with the language it is translated into. */
    static LookupNetTest.Reply marked(String q, Lang to, boolean google) {
        StringBuilder b = new StringBuilder();
        for (String line : q.split("\n", -1)) b.append(b.length() > 0 ? "\n" : "").append(line.isEmpty() ? "" : "[" + to.code + " " + line + "]");
        return new LookupNetTest.Reply(100, google ? LookupNetTest.json(b.toString(), "fa", "") : "{\"responseData\":{\"translatedText\":" + Json.quote(b.toString()) + "},\"responseStatus\":200}");
    }

    /** What the page does: part after part, until one fails (its number is the result) or the end. */
    static int run(LongText t, Engine e, int end) {
        while (t.next() < end) {
            Lookup l = LongText.find(t.part(), false);
            if (l == null) try {
                l = e.translate(t.part().text, t.part().lang, Services.GOOGLE, 1, new Engine.How());
                LongText.keep(t.part(), l);
            } catch (Engine.Failure x) {
                return t.next();
            }
            t.took(l);
        }
        return -1;
    }

    static void translated() {
        String text = persian(30);
        final int[] failAt = {4};
        LookupNetTest.Sim sim = new LookupNetTest.Sim((q, from, to, nth) -> nth / 2 + 1 == failAt[0] - 1 ? new LookupNetTest.Reply(100, new IOException("http 500")) : marked(q, to, true),
                (q, from, to, nth) -> new LookupNetTest.Reply(100, new IOException("http 500")));
        Engine e = LookupNetTest.engine(sim, false);
        LongText t = LongText.of(text, null, r);
        LongText.forget();
        eq(2, run(t, e, t.parts.size()), "the third part fails");
        ok(!t.in(Lang.DE).isEmpty() && t.next() == 2 && !t.complete() && t.whole(1) == null, "what is there stays");
        failAt[0] = -1;
        int asked = sim.googleAsked;
        eq(-1, run(t, e, t.parts.size()), "asked for again it goes on");
        eq((t.parts.size() - 2) * 2, sim.googleAsked - asked, "without the parts that are there");
        for (Lang to : Lang.FA.targets()) eq(text, t.in(to).replaceAll("\\[" + to.code + " ", "").replace("]", ""), "whole, in order, with its lines: " + to);
        eq("Google Translate", t.service(), "by Google");
        // typed on at the end: only the last part is new
        asked = sim.googleAsked;
        LongText more = LongText.of(text + " و خداحافظ", null, r);
        eq(-1, run(more, e, more.parts.size()), "a longer one");
        eq(2, sim.googleAsked - asked, "only its last part is asked for");
        // the paragraph that is German already stays in the German translation
        LongText.forget();
        t = LongText.of("سلام، این نامه را گرفتم و نمی فهمم چه می خواهد:\n\nBitte bringen Sie Ihren Ausweis und die Unterlagen mit.\n\nلطفاً کمکم کنید.", null, r);
        run(t, e, 3);
        ok(t.in(Lang.DE).contains("\n\nBitte bringen Sie Ihren Ausweis und die Unterlagen mit.\n\n[de "), "in the German translation: " + t.in(Lang.DE));
        ok(t.in(Lang.EN).contains("\n\n[en Bitte bringen"), "and translated into English: " + t.in(Lang.EN));
        // a part without a letter is asked for nowhere
        t = LongText.of("-----", Lang.FA, r);
        asked = sim.googleAsked;
        eq(-1, run(t, e, 1), "nothing to translate");
        eq("-----", t.in(Lang.DE), "as it is");
        eq(asked, sim.googleAsked, "and nothing sent");
        // Google refuses: the backup gives line by line what it has
        LongText.forget();
        sim = new LookupNetTest.Sim((q, from, to, nth) -> new LookupNetTest.Reply(100, new IOException("http 429")), (q, from, to, nth) -> {
            ok(q.indexOf('\n') < 0, "one line at a time: " + q);
            return marked(q, to, false);
        });
        t = LongText.of("Milch\nBrot\nEier\n0176 1234", Lang.DE, r);
        eq(-1, run(t, LookupNetTest.engine(sim, false), t.parts.size()), "a list from the backup");
        eq("[en Milch]\n[en Brot]\n[en Eier]\n0176 1234", t.in(Lang.EN), "with its lines, a number as it is");
        eq("MyMemory", t.service(), "said so");
        ok(LongText.find(t.parts.get(0), false) != null && LongText.find(t.parts.get(0), true) == null, "asked on purpose: not the backup's again");
        LongText.forget();
    }

    // ------------------------------------------------------------------ Recent

    static void recent() {
        File f = new File(System.getProperty("java.io.tmpdir"), "long-text-" + System.nanoTime() + ".json");
        f.deleteOnExit();
        History h = new History(f);
        String a = persian(30), b = persian(29);
        h.add(whole("Milch Brot Eier"), true);
        for (String text : new String[]{b.replace("29", "28"), a, "Milch\nBrot\nEier"}) {
            LongText t = LongText.of(text, null, r);
            while (!t.complete()) {
                ScanFlow.Part p = t.part();
                List<Lookup.Result> rs = new ArrayList<>();
                for (Lang to : p.lang.targets()) rs.add(new Lookup.Result(to, p.text, new ArrayList<>()));
                t.took(new Lookup(p.text, p.lang, rs, "Google Translate", 1));
            }
            h.add(t.whole(5), true);
        }
        h = new History(f);
        Lookup l = h.findText(a);
        ok(l != null && l.result(Lang.DE).text.equals(a), "kept whole, with its lines");
        eq(null, h.findText(b), "another text with the same beginning is another one");
        eq(4, h.items().size(), "two letters that begin alike are two, a list is not its words in one line");
        eq("Milch Brot Eier", h.find("Milch Brot Eier", null).query, "the line is the line");
        eq(null, h.find(Text.clean(a), null), "and so is its beginning alone");
        ok(h.findText("Milch\nBrot\nEier") != null, "a list");
        LongText again = LongText.of(l.query, l.source, r);
        eq(a, again.text, "opened from Recent it is the same text");
        again.kept(l);
        ok(again.complete() && again.in(Lang.EN).equals(a), "and nothing is asked for");
        eq(null, LongText.of(persian(300), null, r).whole(1), "a very long text is not kept in part");
    }

    /** An ordinary lookup of one line. */
    static Lookup whole(String q) {
        return new Lookup(q, Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "x", new ArrayList<>()), new Lookup.Result(Lang.FA, "x", new ArrayList<>())), "Google Translate", 1);
    }

    public static void main(String[] args) throws Exception {
        LookupNetTest.load();
        r = LookupNetTest.resolver;
        which();
        parts();
        translated();
        recent();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
