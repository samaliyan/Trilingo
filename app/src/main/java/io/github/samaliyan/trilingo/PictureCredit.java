package io.github.samaliyan.trilingo;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;

/**
 * Who a picture of Wikimedia Commons is by and its licence, as most of them ask to be named with it (CC BY, CC
 * BY-SA), and its own page. The other sources (ARASAAC, Pixabay, Unsplash) are named as they are. Pure Java.
 */
final class PictureCredit {
    private PictureCredit() { }

    private static final String COMMONS = "https://commons.wikimedia.org/", FILE_PATH = "/wiki/Special:FilePath/", UPLOAD = "//upload.wikimedia.org/wikipedia/commons/";
    /** A longer name of the author is cut (some write a paragraph there). */
    private static final int AUTHOR_MAX = 60;

    /**
     * The Commons file of a picture ({@link Meaning#image}: a file's name, or an address of the file or of a small
     * version of it), or "" when it is not from there.
     */
    static String file(String image) {
        if (image == null || image.isEmpty()) return "";
        if (!image.startsWith("http")) return image.replace(' ', '_');
        String u = image.replaceFirst("[?#].*$", "");
        String name;
        if (u.startsWith(COMMONS.substring(0, COMMONS.length() - 1) + FILE_PATH)) name = u.substring(u.indexOf(FILE_PATH) + FILE_PATH.length());
        else if (u.startsWith(UPLOAD, u.indexOf(':') + 1)) {
            // …/commons/a/ab/Name.jpg, …/commons/thumb/a/ab/Name.jpg/320px-Name.jpg
            String[] p = u.substring(u.indexOf(UPLOAD) + UPLOAD.length()).split("/");
            name = p.length >= 4 && p[0].equals("thumb") ? p[3] : p.length == 3 ? p[2] : "";
        } else return "";
        try {
            return URLDecoder.decode(name.replace("+", "%2B"), "UTF-8").replace(' ', '_');
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return "";
        }
    }

    /** The file's own page (author, licence, the original), or "" when the picture is not from Commons. */
    static String page(String image) {
        String f = file(image);
        return f.isEmpty() ? "" : COMMONS + "wiki/File:" + enc(f);
    }

    /** The question for author and licence; the answer may be kept a month (it does not change). */
    static String api(String image) {
        String f = file(image);
        return f.isEmpty() ? "" : COMMONS + "w/api.php?action=query&prop=imageinfo&iiprop=extmetadata"
                + "&iiextmetadatafilter=Artist%7CLicenseShortName&iiextmetadatalanguage=en&redirects=1&maxage=2592000&smaxage=2592000"
                + "&format=json&formatversion=2&titles=File:" + enc(f);
    }

    /** A larger version, for the whole screen; "" when the picture is not from Commons (it is shown as it is). */
    static String large(String image) {
        String f = file(image);
        return f.isEmpty() ? "" : Meaning.fileUrl(f, 1280);
    }

    /** "Jane Doe · CC BY-SA 4.0" from the answer to {@link #api}; what is missing is left out, "" when both are. */
    static String parse(String body) {
        try {
            List<Object> pages = Json.arr(Json.obj(Json.obj(Json.parse(body)).get("query")), "pages");
            Map<String, Object> meta = Json.obj(Json.obj(Json.arr(Json.obj(pages.get(0)), "imageinfo").get(0)).get("extmetadata"));
            String by = text(meta, "Artist"), licence = text(meta, "LicenseShortName");
            if (by.length() > AUTHOR_MAX) by = by.substring(0, by.offsetByCodePoints(0, by.codePointCount(0, AUTHOR_MAX))).trim() + "…";
            return by.isEmpty() ? licence : licence.isEmpty() ? by : by + " · " + licence;
        } catch (RuntimeException e) {
            return "";                                             // an answer without them: the source alone is named
        }
    }

    /** A field of the answer as plain text: it is a piece of a web page (a link to the author's page). */
    private static String text(Map<String, Object> meta, String field) {
        String v = Json.str(Json.obj(meta.get(field)), "value");
        if (v == null) return "";
        // a hidden part says the same once more ("Unknown author" in a table, a machine-readable name)
        String t = v.replaceAll("(?is)<(style|script)\\b.*?</\\1>", " ").replaceAll("(?is)<span[^>]*display:\\s*none[^>]*>.*?</span>", " ")
                .replaceAll("(?s)<[^>]*>", " ");
        return Text.collapse(Text.unescapeHtml(t)).replaceAll(" ([,.;:)])", "$1").trim();
    }

    /**
     * {@code source} with the author and licence of a Commons picture, asked for with {@code net}; {@code source} as
     * it is when there are none. Off the main thread.
     */
    static String of(String image, String source, MeaningSource.Fetch net) throws IOException {
        String u = api(image);
        String by = u.isEmpty() ? "" : parse(net.get(u));
        return by.isEmpty() ? source : by;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
