package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A meaning page's text as JSON and back, to be kept on the phone ({@link AnswerDisk}). Pure Java. */
final class MeaningJson {
    private MeaningJson() { }

    static String write(Meaning m) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("lang", m.lang.code);
        o.put("word", m.word);
        o.put("senses", senses(m.senses));
        if (m.pictureSenses != null) o.put("pictureSenses", senses(m.pictureSenses));
        o.put("synonyms", new ArrayList<Object>(m.synonyms));
        o.put("antonyms", new ArrayList<Object>(m.antonyms));
        o.put("family", new ArrayList<Object>(m.family));
        o.put("related", lists(m.related));
        o.put("audio", new ArrayList<Object>(m.audio));
        o.put("collocations", new ArrayList<Object>(m.collocations));
        o.put("glosses", lists(m.glosses));
        String[] names = TEXTS, values = texts(m);
        for (int k = 0; k < names.length; k++) if (!values[k].isEmpty()) o.put(names[k], values[k]);
        o.put("byApp", (double) m.byApp);
        List<Object> ps = new ArrayList<>();
        for (Meaning.Picture p : m.pictures) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("file", p.file);
            x.put("caption", p.caption);
            List<Object> of = new ArrayList<>();
            for (int n : p.senses) of.add((double) n);
            x.put("senses", of);
            ps.add(x);
        }
        o.put("pictures", ps);
        Map<String, Object> en = new LinkedHashMap<>();
        for (Map.Entry<Integer, Set<String>> e : m.englishBySense.entrySet()) en.put(String.valueOf(e.getKey()), new ArrayList<Object>(e.getValue()));
        o.put("englishBySense", en);
        return Json.write(o);
    }

    private static final String[] TEXTS = {"ipa", "ipaUk", "ipaUs", "audioUk", "audioUs", "audioUkAlt", "audioUsAlt", "origin",
            "image", "imageCaption", "imageSource", "note", "noteWord"};

    private static String[] texts(Meaning m) {
        String[] v = {m.ipa, m.ipaUk, m.ipaUs, m.audioUk, m.audioUs, m.audioUkAlt, m.audioUsAlt, m.origin,
                m.image, m.imageCaption, m.imageSource, m.note, m.noteWord};
        for (int k = 0; k < v.length; k++) if (v[k] == null) v[k] = "";
        return v;
    }

    private static List<Object> senses(List<Meaning.Sense> l) {
        List<Object> out = new ArrayList<>();
        for (Meaning.Sense s : l) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("pos", s.pos);
            x.put("text", s.text);
            x.put("example", s.example);
            x.put("label", s.label);
            x.put("english", new ArrayList<Object>(s.english));
            out.add(x);
        }
        return out;
    }

    private static Map<String, Object> lists(Map<String, ? extends Collection<String>> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, ? extends Collection<String>> e : m.entrySet()) out.put(e.getKey(), new ArrayList<Object>(e.getValue()));
        return out;
    }

    /** Null when it is damaged. */
    static Meaning read(String json) {
        try {
            Map<String, Object> o = Json.obj(Json.parse(json));
            Lang lang = Lang.of(Json.str(o, "lang"));
            String word = Json.str(o, "word");
            if (lang == null || word == null) return null;
            Meaning m = new Meaning(lang, word);
            senses(Json.arr(o, "senses"), m.senses);
            if (Json.arr(o, "pictureSenses") != null) senses(Json.arr(o, "pictureSenses"), m.pictureSenses = new ArrayList<>());
            strings(Json.arr(o, "synonyms"), m.synonyms);
            strings(Json.arr(o, "antonyms"), m.antonyms);
            strings(Json.arr(o, "family"), m.family);
            strings(Json.arr(o, "audio"), m.audio);
            strings(Json.arr(o, "collocations"), m.collocations);
            for (Map.Entry<String, Object> e : map(o, "related").entrySet()) {
                List<String> l = new ArrayList<>();
                strings(Json.arr(e.getValue()), l);
                m.related.put(e.getKey(), l);
            }
            for (Map.Entry<String, Object> e : map(o, "glosses").entrySet()) m.glosses.put(e.getKey(), set(e.getValue()));
            for (Map.Entry<String, Object> e : map(o, "englishBySense").entrySet()) m.englishBySense.put(Integer.valueOf(e.getKey()), set(e.getValue()));
            m.ipa = text(o, "ipa");
            m.ipaUk = text(o, "ipaUk");
            m.ipaUs = text(o, "ipaUs");
            m.audioUk = text(o, "audioUk");
            m.audioUs = text(o, "audioUs");
            m.audioUkAlt = text(o, "audioUkAlt");
            m.audioUsAlt = text(o, "audioUsAlt");
            m.origin = text(o, "origin");
            m.image = text(o, "image");
            m.imageCaption = text(o, "imageCaption");
            m.imageSource = text(o, "imageSource");
            m.note = text(o, "note");
            m.noteWord = text(o, "noteWord");
            m.byApp = (int) Json.num(o, "byApp", 0);
            List<Object> ps = Json.arr(o, "pictures");
            if (ps != null) for (Object p : ps) {
                Map<String, Object> x = Json.obj(p);
                Set<Integer> of = new LinkedHashSet<>();
                for (Object n : Json.arr(x, "senses")) of.add(((Number) n).intValue());
                m.pictures.add(new Meaning.Picture(Json.str(x, "file"), Json.str(x, "caption"), of));
            }
            return m;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void senses(List<Object> l, List<Meaning.Sense> into) {
        for (Object s : l) {
            Map<String, Object> x = Json.obj(s);
            Meaning.Sense n = new Meaning.Sense(Json.str(x, "pos"), Json.str(x, "text"), Json.str(x, "example"), Json.str(x, "label"));
            strings(Json.arr(x, "english"), n.english);
            into.add(n);
        }
    }

    private static void strings(List<Object> l, Collection<String> into) {
        for (Object s : l) into.add((String) s);
    }

    private static Set<String> set(Object l) {
        Set<String> out = new LinkedHashSet<>();
        strings(Json.arr(l), out);
        return out;
    }

    private static Map<String, Object> map(Map<String, Object> o, String key) {
        Map<String, Object> m = Json.obj(o, key);
        return m == null ? new LinkedHashMap<>() : m;
    }

    private static String text(Map<String, Object> o, String key) {
        String s = Json.str(o, key);
        return s == null ? "" : s;
    }
}
