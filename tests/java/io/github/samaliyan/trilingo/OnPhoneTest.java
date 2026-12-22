package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/** Texts translated on the phone without internet: which of them stay there until the learner asks for more. */
public final class OnPhoneTest {
    private static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (!java.util.Objects.equals(exp, got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected " + exp + " but was " + got);
        }
    }

    static Lookup lookup(String text, Lang from) {
        List<Lookup.Result> r = new ArrayList<>();
        r.add(new Lookup.Result(Lang.FA, "\u0645\u062a\u0646", new ArrayList<>()));
        return new Lookup(text, from, r, "phone", 1);
    }

    public static void main(String[] args) {
        for (String s : new String[]{null, "", "  ", "Haus", "im Moment", "put up with", "  sich auf freuen  "}) eq(false, OnPhone.longer(s), "a word or phrase: " + s);
        for (String s : new String[]{"Ich habe einen Termin", "Sehr geehrte Frau Muster,\nIhr Befund", "\u0645\u0646 \u0628\u0647 \u062f\u06a9\u062a\u0631 \u0645\u06cc\u200c\u0631\u0648\u0645"})
            eq(true, OnPhone.longer(s), "a text: " + s);

        Lookup letter = lookup("Ihr Befund ist da.", Lang.DE);
        OnPhone.keep(letter);
        OnPhone.keep(lookup("Befund", Lang.DE));
        eq(letter, OnPhone.find(" ihr Befund  ist da. ", null), "found as typed again");
        eq(letter, OnPhone.find("Ihr Befund ist da.", Lang.DE), "in its language");
        eq(null, OnPhone.find("Ihr Befund ist da.", Lang.EN), "another language was chosen");
        eq(null, OnPhone.find("Befund", null), "a word is asked again");
        eq(null, OnPhone.find("Ihr Befund ist da. Kommen Sie", null), "typed on: another text");
        for (int i = 0; i < 25; i++) OnPhone.keep(lookup("Das ist Satz Nummer " + i, Lang.DE));
        eq(null, OnPhone.find("Ihr Befund ist da.", null), "only the last ones");
        eq(true, OnPhone.find("Das ist Satz Nummer 24", null) != null, "the last one");
        OnPhone.forget();
        eq(null, OnPhone.find("Das ist Satz Nummer 24", null), "Clear history");
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
