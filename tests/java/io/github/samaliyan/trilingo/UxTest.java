package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Translate screen's order and lines (1.94): which translation comes first, a German verb's main forms, long texts. */
public final class UxTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    public static void main(String[] args) {
        cardOrder();
        verbForms();
        longText();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The cards of a lookup, sorted as the screen sorts them. */
    static List<Lang> order(Lang source, Lang learning, Lang own) {
        List<Lang> out = new ArrayList<>();
        for (Lang l : Lang.values()) if (l != source) out.add(l);
        out.sort((a, b) -> Integer.compare(Lang.rank(a, source, learning, own), Lang.rank(b, source, learning, own)));
        return out;
    }

    static void cardOrder() {
        // a Persian speaker learning German: an English word shows German first, then Persian
        eq(Arrays.asList(Lang.DE, Lang.FA), order(Lang.EN, Lang.DE, Lang.FA), "EN word, learning DE, own FA");
        // a Persian word: German (learned) before English
        eq(Arrays.asList(Lang.DE, Lang.EN), order(Lang.FA, Lang.DE, Lang.FA), "FA word, learning DE");
        // learning English: English first
        eq(Arrays.asList(Lang.EN, Lang.DE), order(Lang.FA, Lang.EN, Lang.FA), "FA word, learning EN");
        // a German word: the learner's own language first when German itself is learned
        eq(Arrays.asList(Lang.FA, Lang.EN), order(Lang.DE, Lang.DE, Lang.FA), "DE word, learning DE, own FA");
        // explanations in English: English before Persian
        eq(Arrays.asList(Lang.EN, Lang.FA), order(Lang.DE, Lang.DE, Lang.EN), "DE word, own EN");
        // the source itself is never ranked before a translation
        ok(Lang.rank(Lang.DE, Lang.DE, Lang.DE, Lang.FA) > Lang.rank(Lang.EN, Lang.DE, Lang.DE, Lang.FA), "source last");
    }

    static void verbForms() {
        eq("sieht · sah · hat gesehen", GermanVerbs.principalParts("sehen"), "sehen");
        eq("sieht fern · sah fern · hat ferngesehen", GermanVerbs.principalParts("fernsehen"), "fernsehen (separable)");
        eq("geht · ging · ist gegangen", GermanVerbs.principalParts("gehen"), "gehen (sein)");
        eq("macht · machte · hat gemacht", GermanVerbs.principalParts("machen"), "machen (regular)");
        eq("ist · war · ist gewesen", GermanVerbs.principalParts("sein"), "sein");
        ok(GermanVerbs.principalParts("Haus") == null, "a noun has no verb forms");
        ok(GermanVerbs.principalParts("geht") == null, "only an infinitive");
        ok(GermanVerbs.principalParts(null) == null, "null");
        ok(GermanVerbs.principalParts("") == null, "empty");
        ok(GermanVerbs.principalParts("gehen sie") == null, "not a phrase");
    }

    static void longText() {
        StringBuilder b = new StringBuilder();
        while (Text.collapse(b.toString()).length() <= Text.MAX_LEN) b.append("Das ist ein Satz.\n\n ");
        String t = b.toString();
        ok(Text.tooLong(t), "a long text is cut by a lookup");
        eq(Text.MAX_LEN, Text.clean(t).length() <= Text.MAX_LEN ? Text.MAX_LEN : -1, "clean cuts it");
        ok(Text.collapse(t).length() > Text.MAX_LEN, "collapse keeps it whole");
        ok(!Text.collapse(t).contains("\n") && !Text.collapse(t).contains("  "), "collapse joins the spaces");
        eq(Text.clean(t), Text.clean(Text.collapse(t)), "clean of the whole text is the field's text");
        ok(!Text.tooLong("Haus"), "a word is not too long");
        // spaces alone do not make a text too long
        StringBuilder sp = new StringBuilder("Haus");
        for (int i = 0; i < 600; i++) sp.append(' ');
        ok(!Text.tooLong(sp.toString()), "trailing spaces are not counted");
    }
}
