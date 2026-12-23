package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

/**
 * What a restore does to the settings of a phone in use, on the texts of a backup ("b:true", "i:2", "s:text", "S:[…]";
 * {@link Store#exportSettings}). A restore only adds: what the learner chose on this phone stays (the dark theme set
 * this morning is not undone by last month's backup), a setting never made here is taken from the backup, and learning
 * records are joined, the better of each kept. Pure Java.
 */
final class RestoreRules {
    private RestoreRules() { }

    static final String LEVEL = "myLevel", START_LEVEL = "startLevel", JOINED = "levelJoined", LEARNING = "learning",
            GRAMMAR_LANG = "grammarLang", SAVE_HISTORY = "saveHistory", ONBOARDED = "onboarded", LEKTION = "classLektion";
    /** Kept outside the settings file: the plurals missed, and the unfinished "Find my level" of each language. */
    static final String PLURAL_MISSED = "pluralMissed", PLACEMENT = "placement.", PLACEMENT_ASKED = PLACEMENT + "asked.";
    /** The level of a learner who never chose one, before 2.03. */
    static final String NO_LEVEL = "A2";

    /**
     * The settings to write on a phone that has {@code mine} for a backup's {@code theirs}, in the same form; nothing
     * else changes. {@code kind}: the kind of each setting the app reads (0: not one of them; {@link Store#kind}), so a
     * damaged or edited value cannot make the app fail. {@code courseJson}: the backup's learning plan, or null.
     */
    static Map<String, String> changes(Map<String, String> mine, Map<String, String> theirs, String courseJson, ToIntFunction<String> kind) {
        Map<String, String> out = new TreeMap<>();
        // the language to learn is written by the app itself when it is first asked for; only a choice sets both
        boolean languageChosen = mine.containsKey(GRAMMAR_LANG);
        for (Map.Entry<String, String> e : theirs.entrySet()) {
            String key = e.getKey(), v = e.getValue(), here = mine.get(key);
            if (v == null || v.length() < 2 || v.charAt(1) != ':' || v.charAt(0) != kind.applyAsInt(key) || key.startsWith(LEVEL)) continue;
            try {
                String x = v.substring(2);
                switch (v.charAt(0)) {
                    case 'b':
                        // a backup never turns the saving of looked-up words on again, only off
                        if (key.equals(SAVE_HISTORY) && (here != null || Boolean.parseBoolean(x))) break;
                        if (here == null || key.equals(ONBOARDED) && Boolean.parseBoolean(x)) out.put(key, "b:" + Boolean.parseBoolean(x));
                        break;
                    case 'i': {
                        int n = Integer.parseInt(x);
                        // each number within what the app reads (a theme of 3 would break Settings)
                        if (here == null && Backup.settingOk(key, n)) out.put(key, "i:" + n);
                        // how far the class is: My class opened once on a new phone says 1, which nobody chose
                        else if (key.equals(LEKTION) && Backup.settingOk(key, n) && n > Integer.parseInt(here.substring(2))) out.put(key, "i:" + n);
                        break;
                    }
                    case 's': {
                        // a test begun there is not opened again here when one was finished on this phone
                        if (key.startsWith(PLACEMENT) && mine.containsKey(PLACEMENT_ASKED + key.substring(PLACEMENT.length()))) break;
                        String joined = joined(key, here == null ? "" : here.substring(2), x);
                        if (joined != null) out.put(key, "s:" + joined);
                        else if (here == null || key.equals(LEARNING) && !languageChosen) out.put(key, v);
                        break;
                    }
                    case 'S': {
                        Set<String> all = set(v);
                        if (here != null) all.addAll(set(here));
                        out.put(key, set(all));
                        break;
                    }
                    default: break;
                }
            } catch (RuntimeException ignored) {
                // a damaged value: skipped
            }
        }
        levels(mine, theirs, courseJson, out);
        return out;
    }

    /** The learning records both have, joined; null for a text that is a plain setting. */
    private static String joined(String key, String mine, String theirs) {
        switch (key) {
            case "storyProgress": return StoryProgress.read(mine).merge(StoryProgress.read(theirs)).write();
            // the best scores of conversations: the better of each kept
            case "dialogueBest": return DialogueBest.read(mine).merge(DialogueBest.read(theirs)).write();
            case "examResults": return ExamResults.read(mine).merge(ExamResults.read(theirs)).write();
            // the scores of the sound pairs: for each group, the record with more answers kept
            case "soundStats": return SoundPairs.Stats.read(mine).merge(SoundPairs.Stats.read(theirs)).write();
            // the nouns missed on this phone first, and not more than the drill keeps
            case PLURAL_MISSED: {
                List<String> all = PluralDrill.missedFirst(PluralDrill.missed(mine), PluralDrill.missed(theirs));
                return String.join("\n", all.subList(0, Math.min(all.size(), PluralDrill.MISSED_MAX)));
            }
            default: return null;
        }
    }

    // ------------------------------------------------------------------ the levels

    /**
     * The level of each language: one that was chosen beats one the app started with; of two chosen (or two not chosen)
     * the higher one stays. So a backup of a phone where only German was learned leaves this phone's English B2 alone,
     * and the A1 every new phone starts with gives way to the backup's B1.
     */
    private static void levels(Map<String, String> mine, Map<String, String> theirs, String courseJson, Map<String, String> out) {
        Map<String, String> plan = planLevels(courseJson);
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            String here = level(mine.get(LEVEL + l.code)), there = level(theirs.get(LEVEL + l.code));
            boolean hereChosen = here != null && !"b:true".equals(mine.get(START_LEVEL + l.code));
            boolean thereChosen = there != null && !"b:true".equals(theirs.get(START_LEVEL + l.code));
            // a backup from before the learner's and Learn's level were one: a plan begun showed its own level, and that
            // was the learner's (LearnPath.oneLevel)
            if (!"b:true".equals(theirs.get(JOINED + l.code)) && plan.containsKey(l.code)) {
                there = plan.get(l.code);
                thereChosen = true;
            }
            if (here == null) here = NO_LEVEL;
            if (there == null) there = NO_LEVEL;
            boolean take = hereChosen == thereChosen ? there.compareTo(here) > 0 : thereChosen;
            if (!take) continue;
            out.put(LEVEL + l.code, "s:" + there);
            out.put(START_LEVEL + l.code, "b:" + !thereChosen);
        }
    }

    /** A level in a setting's text, or null when there is none (or it is damaged). */
    private static String level(String v) {
        String x = v == null || !v.startsWith("s:") ? null : v.substring(2);
        return Arrays.asList(Grammar.LEVELS).contains(x) ? x : null;
    }

    /** The levels of the languages begun in a backup's learning plan: language code → level. */
    private static Map<String, String> planLevels(String courseJson) {
        Map<String, String> out = new TreeMap<>();
        if (courseJson == null) return out;
        try {
            Map<String, Object> tracks = Json.obj(Json.obj(Json.parse(courseJson)), "tracks");
            if (tracks != null) for (Map.Entry<String, Object> e : tracks.entrySet()) {
                Map<String, Object> t = Json.obj(e.getValue());
                String level = level("s:" + Json.str(t, "level"));
                if (level != null && Json.num(t, "day", -1) >= 0) out.put(e.getKey(), level);
            }
        } catch (RuntimeException ignored) {
            // a damaged plan: the settings' level counts
        }
        return out;
    }

    // ------------------------------------------------------------------ sets of texts

    /** The texts of "S:[…]". */
    static Set<String> set(String v) {
        Set<String> out = new TreeSet<>();
        List<Object> a = Json.arr(Json.parse(v.substring(2)));
        if (a != null) for (Object o : a) if (o instanceof String) out.add((String) o);
        return out;
    }

    /** As "S:[…]", sorted: the same set is always the same text. */
    static String set(Set<?> texts) {
        StringBuilder b = new StringBuilder("S:[");
        boolean first = true;
        for (Object o : new TreeSet<>(texts)) {
            if (!(o instanceof String)) continue;
            b.append(first ? "" : ",").append(Json.quote((String) o));
            first = false;
        }
        return b.append(']').toString();
    }
}
