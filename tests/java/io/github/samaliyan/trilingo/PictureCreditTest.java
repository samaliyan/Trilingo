package io.github.samaliyan.trilingo;

import java.io.IOException;

/** Who a picture of Wikimedia Commons is by: its file, the question for author and licence, and the answer. */
public final class PictureCreditTest {
    private static int checks, failures;

    private static void eq(Object want, Object got, String what) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got))) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + want + "> but got <" + got + ">");
        }
    }

    public static void main(String[] args) throws IOException {
        files();
        answers();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void files() {
        eq("Alter_Tisch.jpg", PictureCredit.file("Alter Tisch.jpg"), "a file named on a Wiktionary page");
        eq("Käse_(Gouda).jpg", PictureCredit.file(Meaning.fileUrl("Käse (Gouda).jpg", 400)), "the address the app makes of it");
        eq("Haus_a+b.jpg", PictureCredit.file(Meaning.fileUrl("Haus a+b.jpg", 400)), "a plus stays a plus");
        eq("Table_%26_chair.jpg".replace("%26", "&"),
                PictureCredit.file("https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Table_%26_chair.jpg/320px-Table_%26_chair.jpg?utm=x"), "Wikipedia's small version");
        eq("Table.jpg", PictureCredit.file("https://upload.wikimedia.org/wikipedia/commons/a/ab/Table.jpg"), "the file itself");
        for (String other : new String[]{"", null, "https://upload.wikimedia.org/wikipedia/en/thumb/a/ab/Logo.png/320px-Logo.png",
                "https://static.arasaac.org/pictograms/6456/6456_500.png", "https://cdn.pixabay.com/photo/x.jpg", "https://images.unsplash.com/photo-1"}) {
            eq("", PictureCredit.file(other), "not from Commons: " + other);
            eq("", PictureCredit.page(other), "no page: " + other);
            eq("", PictureCredit.api(other), "nothing asked: " + other);
            eq("", PictureCredit.large(other), "no larger one: " + other);
        }
        eq("https://commons.wikimedia.org/wiki/File:Alter_Tisch.jpg", PictureCredit.page("Alter Tisch.jpg"), "its page");
        eq(true, PictureCredit.api("Alter Tisch.jpg").startsWith("https://commons.wikimedia.org/w/api.php?"), "asked at Commons");
        eq(true, PictureCredit.api("Alter Tisch.jpg").endsWith("&titles=File:Alter_Tisch.jpg"), "about this file");
        eq("https://commons.wikimedia.org/wiki/Special:FilePath/Alter_Tisch.jpg?width=1280", PictureCredit.large("Alter Tisch.jpg"), "a larger version");
    }

    private static String answer(String artist, String licence) {
        return "{\"batchcomplete\":true,\"query\":{\"pages\":[{\"pageid\":1,\"ns\":6,\"title\":\"File:X.jpg\",\"imageinfo\":[{\"extmetadata\":{"
                + (licence == null ? "" : "\"LicenseShortName\":{\"value\":" + Json.quote(licence) + ",\"source\":\"commons-desc-page\"}")
                + (licence == null || artist == null ? "" : ",")
                + (artist == null ? "" : "\"Artist\":{\"value\":" + Json.quote(artist) + ",\"source\":\"commons-desc-page\"}") + "}}]}]}}";
    }

    static void answers() throws IOException {
        eq("Jane Doe · CC BY-SA 4.0", PictureCredit.parse(answer("<a href=\"//commons.wikimedia.org/wiki/User:Jane\" title=\"User:Jane\">Jane Doe</a>", "CC BY-SA 4.0")), "a link to the author");
        eq("Müller & Söhne · CC BY 2.0", PictureCredit.parse(answer("M&uuml;ller &amp; S&#246;hne".replace("&uuml;", "ü"), "CC BY 2.0")), "signs written as codes");
        eq("Unknown author · Public domain", PictureCredit.parse(answer("<div class=\"fn\">Unknown author<span style=\"display: none;\">Unknown author</span></div>", "Public domain")), "a hidden copy is left out");
        eq("Public domain", PictureCredit.parse(answer(null, "Public domain")), "no author");
        eq("Jane Doe", PictureCredit.parse(answer("Jane Doe", null)), "no licence");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 30; i++) b.append("photo by J ");
        String cut = PictureCredit.parse(answer(b.toString(), "CC0"));
        eq(true, cut.length() < 75 && cut.endsWith("… · CC0"), "a paragraph is cut: " + cut);
        for (String bad : new String[]{"", "x", "{}", "[]", "{\"query\":{\"pages\":[]}}", "{\"query\":{\"pages\":[{\"missing\":true}]}}"})
            eq("", PictureCredit.parse(bad), "nothing in " + bad);
        String[] asked = {""};
        MeaningSource.Fetch net = u -> {
            asked[0] = u;
            return answer("Jane Doe", "CC BY 4.0");
        };
        eq("Jane Doe · CC BY 4.0", PictureCredit.of("Tisch.jpg", "Wiktionary", net), "the author in place of the source");
        eq("Wiktionary", PictureCredit.of("Tisch.jpg", "Wiktionary", u -> ""), "none found: the source");
        asked[0] = "";
        eq("Pixabay", PictureCredit.of("https://cdn.pixabay.com/photo/x.jpg", "Pixabay", net), "another source stays");
        eq("", asked[0], "and nothing is asked for it");
    }
}
