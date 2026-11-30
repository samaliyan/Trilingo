package io.github.samaliyan.trilingo;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Photos and drawings from Pixabay (pixabay.com), free to use: for a word that has no drawing of its own
 * (fleißig, müde, angry), a picture whose authors tagged it with exactly that word — the bees of "fleißig",
 * the yawning cat of "müde". A picture only found by a similar word is not taken: nothing is better than a
 * wrong picture. Needs the app's Pixabay key ({@link #key}); without it nothing is asked.
 */
final class StockPhotos {
    static final String SOURCE = "Pixabay";

    /** Set by the app from its build (empty: no key, no Pixabay pictures). */
    static volatile String key = "";

    private StockPhotos() { }

    static boolean enabled() {
        return key != null && !key.isEmpty();
    }

    /** Pixabay searches in these of the app's languages (not Persian: its English translation is used). */
    static boolean searchable(Lang lang) {
        return lang == Lang.DE || lang == Lang.EN;
    }

    static String searchUrl(Lang lang, String word) {
        try {
            return "https://pixabay.com/api/?key=" + key + "&lang=" + lang.code + "&safesearch=true&per_page=20&q="
                    + java.net.URLEncoder.encode(word, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The picture to show for {@code word} from a search answer: the first (most relevant) one tagged with
     * the word itself, not made by an AI; "" when none is.
     */
    static String best(String json, String word) {
        List<Object> hits;
        try {
            hits = Json.arr(Json.obj(Json.parse(json)), "hits");
        } catch (RuntimeException e) {
            return "";
        }
        if (hits == null) return "";
        String w = norm(word);
        if (w.isEmpty()) return "";
        for (Object o : hits) {
            Map<String, Object> h = Json.obj(o);
            if (h == null) continue;
            String url = Json.str(h, "webformatURL");
            if (url == null || !url.startsWith("https://")) continue;
            boolean tagged = false, ai = false;
            for (String t : Json.str(h, "tags") == null ? new String[0] : Json.str(h, "tags").split(",")) {
                String n = norm(t);
                if (n.equals(w)) tagged = true;
                if (n.startsWith("ai ") || n.startsWith("ki ") || n.equals("ai") || n.equals("ki")
                        || n.contains("generated") || n.contains("generiert")) ai = true;
            }
            if (tagged && !ai) return url;
        }
        return "";
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
