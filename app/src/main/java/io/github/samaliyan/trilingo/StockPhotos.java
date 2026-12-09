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

    static final String UNSPLASH = "Unsplash";

    /** Set by the app from its build (empty: no key, no Pixabay pictures). */
    static volatile String key = "";
    /** The Unsplash access key (empty: no Unsplash pictures). Few searches an hour: only after Pixabay. */
    static volatile String unsplashKey = "";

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
        return best(json, word, 0);
    }

    /** As above; {@code firstTags} &gt; 0: the word must be one of the picture's first tags (what it is of). */
    static String best(String json, String word, int firstTags) {
        return best(json, word, firstTags, null);
    }

    /**
     * As above; with {@code also} (the word's translation): the word may be one tag further back when the
     * picture is tagged with the translation too (demütig and humble: it is about that).
     */
    static String best(String json, String word, int firstTags, String also) {
        return best(json, word, firstTags, also, null);
    }

    /**
     * As above; a picture also tagged with one of {@code avoid} (the meaning's opposites: "different" for
     * gleich, "same") is not taken: it shows the contrast, or the opposite.
     */
    static String best(String json, String word, int firstTags, String also, java.util.Set<String> avoid) {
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
            boolean tagged = false, ai = false, translated = false, opposite = false;
            int i = 0, at = -1;
            String a = norm(also);
            for (String t : Json.str(h, "tags") == null ? new String[0] : Json.str(h, "tags").split(",")) {
                String n = norm(t);
                if (avoid != null && avoid.contains(n)) opposite = true;
                if (n.equals(w) && at < 0) at = i;
                if (!a.isEmpty() && n.equals(a)) translated = true;
                i++;
                if (n.startsWith("ai ") || n.startsWith("ki ") || n.equals("ai") || n.equals("ki")
                        || n.contains("generated") || n.contains("generiert")) ai = true;
            }
            tagged = at >= 0 && (firstTags <= 0 || at < firstTags || translated && at < firstTags + 1);
            if (tagged && !ai && !opposite) return url;
        }
        return "";
    }

    static boolean unsplashEnabled() {
        return unsplashKey != null && !unsplashKey.isEmpty();
    }

    static String unsplashUrl(Lang lang, String word) {
        try {
            return "https://api.unsplash.com/search/photos?client_id=" + unsplashKey + "&lang=" + lang.code
                    + "&content_filter=high&per_page=10&query=" + java.net.URLEncoder.encode(word, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * From an Unsplash search answer: {picture, photographer} of the first photo tagged with the word or
     * described with it ("a busy bee on a flower" for busy); null when none.
     */
    static String[] bestUnsplash(String json, String word) {
        return bestUnsplash(json, word, null);
    }

    /** As above; not a photo tagged or described with one of {@code avoid} (the meaning's opposites). */
    static String[] bestUnsplash(String json, String word, java.util.Set<String> avoid) {
        List<Object> results;
        try {
            results = Json.arr(Json.obj(Json.parse(json)), "results");
        } catch (RuntimeException e) {
            return null;
        }
        if (results == null) return null;
        String w = norm(word);
        if (w.isEmpty()) return null;
        java.util.regex.Pattern whole = java.util.regex.Pattern.compile("(^|[^\\p{L}])" + java.util.regex.Pattern.quote(w) + "($|[^\\p{L}])");
        for (Object o : results) {
            Map<String, Object> h = Json.obj(o);
            if (h == null) continue;
            Map<String, Object> urls = Json.obj(h, "urls");
            String url = urls == null ? null : Json.str(urls, "small");
            if (url == null || !url.startsWith("https://")) continue;
            boolean of = false, opposite = false;
            List<Object> tags = Json.arr(h, "tags");
            if (tags != null) for (Object t : tags) {
                Map<String, Object> tm = Json.obj(t);
                String title = tm == null ? "" : norm(Json.str(tm, "title"));
                if (title.equals(w)) of = true;
                if (avoid != null && avoid.contains(title)) opposite = true;
            }
            for (String f : new String[]{"alt_description", "description"}) {
                String d = norm(Json.str(h, f));
                if (whole.matcher(d).find()) of = true;
                if (avoid != null) for (String x : d.split("[^\\p{L}]+")) if (avoid.contains(x)) opposite = true;
            }
            if (!of || opposite) continue;
            Map<String, Object> user = Json.obj(h, "user");
            String name = user == null || Json.str(user, "name") == null ? "" : Json.str(user, "name").trim();
            return new String[]{url, name};
        }
        return null;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
