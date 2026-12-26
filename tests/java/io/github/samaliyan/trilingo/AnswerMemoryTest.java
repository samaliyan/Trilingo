package io.github.samaliyan.trilingo;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** 2.18: the answers and meanings kept on the phone apart from Recent. */
public final class AnswerMemoryTest {
    private static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (!java.util.Objects.equals(exp, got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected " + exp + " but was " + got);
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    public static void main(String[] args) throws Exception {
        worth();
        kept();
        versions();
        backup();
        meanings();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static final String GOOGLE = Services.NAMES[Services.GOOGLE], MEMORY = Services.NAMES[Services.MYMEMORY];
    static final UnaryOperator<String> CASE = w -> w.equals("haus") ? "Haus" : w;

    /** The shelf in memory; the last used at the end. */
    static final class Mem implements AnswerMemory.Shelf {
        final java.util.LinkedHashMap<String, Object[]> rows = new java.util.LinkedHashMap<>();

        @Override public List<AnswerMemory.Row> find(String letters) {
            List<AnswerMemory.Row> out = new ArrayList<>();
            for (Object[] r : rows.values()) if (r[0].equals(letters)) out.add(0, (AnswerMemory.Row) r[1]);
            return out;
        }

        @Override public void put(String key, String letters, AnswerMemory.Row row) {
            rows.remove(key);
            rows.put(key, new Object[]{letters, row});
        }

        @Override public void touch(String key) {
            Object[] r = rows.remove(key);
            if (r != null) rows.put(key, r);
        }

        @Override public void version(String letters, long version) {
            for (Object[] r : rows.values()) if (r[0].equals(letters)) r[1] = new AnswerMemory.Row(((AnswerMemory.Row) r[1]).json, version);
        }

        @Override public void remove(String key) {
            rows.remove(key);
        }
    }

    static Lookup de(String q, String en, String fa, String service) {
        return new Lookup(q, Lang.DE, Arrays.asList(new Lookup.Result(Lang.FA, fa, new ArrayList<>()),
                new Lookup.Result(Lang.EN, en, Arrays.asList(new Lookup.Sense("noun", Arrays.asList(en, "x"))))), service, 5);
    }

    static void worth() {
        Lookup l = de("Dachstuhl", "roof truss", "خرپا", GOOGLE);
        ok(AnswerMemory.worth(l), "a service's answer");
        ok(AnswerMemory.worth(de("Dachstuhl", "roof truss", "خرپا", MEMORY)), "the backup's");
        ok(!AnswerMemory.worth(de("Haus", "house", "خانه", Dict.SERVICE)), "the built-in dictionary's is there anyway");
        ok(!AnswerMemory.worth(de("Haus", "house", "خانه", OnPhone.SERVICE)), "the phone's own");
        ok(!AnswerMemory.worth(l.withSuggestion("Dachstuhle")), "a typo's");
        ok(!AnswerMemory.worth(de("Ich gehe heute nach Hause", "I go home", "به خانه", GOOGLE)), "a sentence");
        ok(!AnswerMemory.worth(de("xyz", "xyz", "xyz", GOOGLE)), "the text given back");
        ok(!AnswerMemory.worth(new Lookup("Haus", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "house", new ArrayList<>())), GOOGLE, 1)), "half an answer");
        ok(!AnswerMemory.worth(null), "none");
    }

    static void kept() {
        Mem shelf = new Mem();
        AnswerMemory m = new AnswerMemory(shelf, 7);
        Lookup l = de("Dachstuhl", "roof truss", "خرپا", GOOGLE);
        m.keep(l, false, false);
        AnswerMemory.Kept k = m.find("dachstuhl", "dachstuhl", null, w -> w.equals("dachstuhl") ? "Dachstuhl" : w);
        ok(k != null && !k.old, "found again");
        eq(l.toJson(), k == null ? null : k.lookup.toJson(), "with all of it");
        eq(null, m.find("Dachstuhl", "Dachstuhl", Lang.EN, CASE), "not for English");
        ok(m.find("Dachstuhl", "Dachstuhl", Lang.DE, CASE) != null, "for German");
        eq(null, m.find("Dach", "Dach", null, CASE), "not for another word");
        // the noun is not the verb with its letters
        m.keep(de("Essen", "food", "غذا", GOOGLE), false, false);
        eq(null, m.find("essen", "essen", Lang.DE, w -> w), "essen is not Essen");
        // the one looked at last is last to go
        m.keep(l, true, false);
        eq(l.key(), new ArrayList<>(shelf.rows.keySet()).get(1), "looked at again: last to go");
        m.forget(l);
        eq(null, m.find("Dachstuhl", "Dachstuhl", null, CASE), "forgotten");
        shelf.put("bad|de", "bad", new AnswerMemory.Row("{\"q\":", 7));
        eq(null, m.find("bad", "bad", null, CASE), "a damaged one is none");
    }

    static void versions() {
        Mem shelf = new Mem();
        Lookup l = de("Dachstuhl", "roof truss", "خرپا", GOOGLE);
        new AnswerMemory(shelf, 7).keep(l, false, false);
        AnswerMemory m = new AnswerMemory(shelf, 8);
        ok(m.find("Dachstuhl", "Dachstuhl", null, CASE).old, "of an older app: asked for again");
        m.keep(m.find("Dachstuhl", "Dachstuhl", null, CASE).lookup, true, false);
        ok(m.find("Dachstuhl", "Dachstuhl", null, CASE).old, "only looked at: still old");
        m.fresh("dachstuhl");
        ok(!m.find("Dachstuhl", "Dachstuhl", null, CASE).old, "asked for again: of this app now");
        m.open("Dachstuhl");
        ok(m.find("Dachstuhl", "Dachstuhl", null, CASE).old, "not the last word on it");
        m.keep(l, false, false);
        ok(!m.find("Dachstuhl", "Dachstuhl", null, CASE).old, "a new answer");
        m.keep(l, false, true);
        ok(m.find("Dachstuhl", "Dachstuhl", null, CASE).old, "a new one that is open");
    }

    static void backup() {
        AnswerMemory m = new AnswerMemory(new Mem(), 7);
        m.keep(de("Dachstuhl", "roof truss", "خرپا", GOOGLE), false, false);
        m.keep(de("Dachstuhl", "chair", "صندلی", MEMORY), false, false);
        eq(GOOGLE, m.find("Dachstuhl", "Dachstuhl", null, CASE).lookup.service, "the backup's word does not take the place of the meanings");
        m.keep(de("Kran", "crane", "جرثقیل", MEMORY), false, false);
        m.keep(de("Kran", "crane, tap", "جرثقیل", GOOGLE), false, false);
        eq(GOOGLE, m.find("Kran", "Kran", null, CASE).lookup.service, "the other way round it does");
    }

    // ------------------------------------------------------------------ the meaning's text

    /** Every field of a meaning is filled, written and read: a field added later and forgotten in MeaningJson fails here. */
    static void meanings() throws Exception {
        Meaning m = new Meaning(Lang.DE, "Bank \"1\"\n");
        fill(m);
        m.incomplete = false;                       // (such a one is not kept)
        Meaning r = MeaningJson.read(MeaningJson.write(m));
        ok(r != null, "read back");
        eq(show(m), show(r), "all of it");
        Meaning plain = new Meaning(Lang.EN, "go");
        eq(show(plain), show(MeaningJson.read(MeaningJson.write(plain))), "an empty one");
        eq(null, MeaningJson.read("{\"lang\":\"de\""), "damaged");
        eq(null, MeaningJson.read("[]"), "another thing");
    }

    @SuppressWarnings("unchecked")
    static void fill(Meaning m) throws Exception {
        int n = 0;
        for (Field f : Meaning.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            String name = f.getName();
            n++;
            Meaning.Sense s = new Meaning.Sense("noun", "text " + name, "example", "label");
            s.english.add("bench");
            if (name.equals("senses")) m.senses.add(s);
            else if (name.equals("pictureSenses")) m.pictureSenses = new ArrayList<>(Arrays.asList(s));
            else if (name.equals("pictures")) m.pictures.add(new Meaning.Picture("a.jpg", "cap", new LinkedHashSet<>(Arrays.asList(1, 3))));
            else if (name.equals("englishBySense")) m.englishBySense.put(2, new LinkedHashSet<>(Arrays.asList("bank", "bench")));
            else if (name.equals("related")) m.related.put("", new ArrayList<>(Arrays.asList("Bänke")));
            else if (name.equals("glosses")) m.glosses.put("sit", new LinkedHashSet<>(Arrays.asList("Bank")));
            else if (f.getType() == String.class && !Modifier.isFinal(f.getModifiers())) f.set(m, name + " é \u200c");
            else if (f.getType() == int.class) f.setInt(m, 3);
            else if (f.getType() == List.class) ((List<String>) f.get(m)).add("w " + name);
            else if (!name.equals("lang") && !name.equals("word") && !name.equals("incomplete")) ok(false, "a field this test does not know: " + name);
        }
        ok(n > 25, "the fields were found");
    }

    static String show(Object o) throws Exception {
        if (o == null) return "null";
        if (o instanceof List || o instanceof Set) {
            StringBuilder b = new StringBuilder("[");
            for (Object x : (Iterable<?>) o) b.append(show(x)).append(',');
            return b + "]";
        }
        if (o instanceof Map) {
            StringBuilder b = new StringBuilder("{");
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) b.append(e.getKey()).append('=').append(show(e.getValue())).append(',');
            return b + "}";
        }
        if (!(o instanceof Meaning || o instanceof Meaning.Sense || o instanceof Meaning.Picture)) return String.valueOf(o);
        StringBuilder b = new StringBuilder();
        for (Field f : o.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            b.append(f.getName()).append('=').append(show(f.get(o))).append(';');
        }
        return b.toString();
    }
}
