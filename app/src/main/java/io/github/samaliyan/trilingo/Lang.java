package io.github.samaliyan.trilingo;

/** The three languages of the app. Pure Java (unit-tested without Android). */
enum Lang {
    EN("en", "English", false),
    DE("de", "German", false),
    FA("fa", "Persian", true);

    final String code, label;
    final boolean rtl;

    Lang(String code, String label, boolean rtl) {
        this.code = code;
        this.label = label;
        this.rtl = rtl;
    }

    /** Language for a code such as "en", "de-AT" or "fa"; null for any other language. */
    static Lang of(String code) {
        if (code == null) return null;
        String c = code.trim().toLowerCase(java.util.Locale.ROOT);
        int dash = c.indexOf('-');
        if (dash > 0) c = c.substring(0, dash);
        for (Lang l : values()) if (l.code.equals(c)) return l;
        return null;
    }

    /**
     * The two other languages, most useful first:
     * English word → Persian, German; German word → English, Persian; Persian word → English, German.
     */
    Lang[] targets() {
        switch (this) {
            case EN: return new Lang[]{FA, DE};
            case DE: return new Lang[]{EN, FA};
            default: return new Lang[]{EN, DE};
        }
    }

    /**
     * The language a sentence in {@code of} (the language being learned) is translated into for a learner whose
     * explanations are in {@code explain}: the same one, but Persian when that is the language of the sentence itself.
     * English explained in English has no translation of its own, and the third language, German, may not be known at all.
     */
    static Lang translation(Lang explain, Lang of) {
        return explain == null || explain == of ? FA : explain;
    }

    /**
     * The order a learner reads the translations of a word typed in {@code source}: the language being learned
     * first (unless it was typed), then the learner's own language (the explanations' language), then the rest in
     * {@link #targets()} order. A Persian speaker learning German: Haus → Persian, English; رفتن → German, English;
     * house → German, Persian.
     */
    static int rank(Lang l, Lang source, Lang learning, Lang own) {
        if (l == source) return 9;
        if (l == learning) return 0;
        if (l == own) return 1;
        Lang[] t = source.targets();
        return t.length > 0 && t[0] == l ? 2 : 3;
    }
}
