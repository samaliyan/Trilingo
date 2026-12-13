package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * False friends: words that look like a word of another of the app's languages but mean something else
 * (German Gift is poison; bekommen is to get, not to become). A note for each, in English and in Persian,
 * shown above a lookup of such a word. Read from assets/false_friends.txt; pure Java.
 */
final class FalseFriends {
    private final Map<String, String[]> notes = new HashMap<>();
    private static volatile FalseFriends loaded;

    static FalseFriends get() {
        return loaded;
    }

    static void set(FalseFriends f) {
        loaded = f;
    }

    static FalseFriends read(InputStream in) throws IOException {
        FalseFriends f = new FalseFriends();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\t");
                if (p.length < 4) continue;
                f.notes.put(key(p[0], p[1]), new String[]{p[2], p[3]});
            }
        }
        return f;
    }

    static FalseFriends of(List<String> lines) {
        FalseFriends f = new FalseFriends();
        for (String line : lines) {
            String[] p = line.split("\t");
            if (p.length >= 4 && !line.startsWith("#")) f.notes.put(key(p[0], p[1]), new String[]{p[2], p[3]});
        }
        return f;
    }

    private static String key(String lang, String word) {
        return lang + ":" + Text.clean(word).toLowerCase(Locale.ROOT);
    }

    int size() {
        return notes.size();
    }

    /**
     * The note for a lookup's word (its typed text, else its dictionary form: bekommt → bekommen), in English
     * or Persian; null when the word is no false friend.
     */
    String note(Lookup l, Lang explain) {
        if (l == null || l.source == null) return null;
        String[] n = notes.get(key(l.source.code, l.query));
        if (n == null && l.baseForm != null && !l.baseForm.isEmpty()) n = notes.get(key(l.source.code, l.baseForm));
        // a reflexive verb typed with sich (sich blamieren)
        if (n == null && l.source == Lang.DE) n = notes.get(key("de", Text.clean(l.query).replaceFirst("^sich ", "")));
        if (n == null) return null;
        return explain == Lang.FA ? n[1] : n[0];
    }
}
