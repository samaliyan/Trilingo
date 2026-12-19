package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The rules of the automatic backup (the writing itself is in {@link AutoBackupWriter}): when one is due, what the
 * file is called, and which of the app's own files in the chosen folder go when there are too many. The user
 * chooses a folder once; the app writes "trilingo-auto-YYYY-MM-DD.json" there daily or weekly, but only when the
 * data changed since the last one, and keeps the newest {@link #KEEP}. Other files in that folder are never
 * touched. Pure Java.
 */
final class AutoBackup {
    static final int OFF = 0, WEEKLY = 1, DAILY = 2;
    /** How many automatic backups stay in the folder. */
    static final int KEEP = 4;
    static final String PREFIX = "trilingo-auto-";
    /** Exactly the names {@link #name} makes: a file the user put there with a similar name is not ours. */
    private static final Pattern OWN = Pattern.compile("trilingo-auto-\\d{4}-\\d{2}-\\d{2}\\.json");

    private AutoBackup() { }

    /** Days between two backups for {@code mode}, or 0 when it is off (or unknown). */
    static int days(int mode) {
        return mode == WEEKLY ? 7 : mode == DAILY ? 1 : 0;
    }

    /**
     * True when the time for a backup has come: {@code mode} is on and {@link #days} calendar days (the phone's
     * own days, as in {@link Progress#day}) have passed since {@code last} (0: never). A clock set back
     * ({@code now < last}) counts as due: otherwise no backup would be made until the clock caught up again.
     */
    static boolean timeDue(long last, long now, int mode) {
        int d = days(mode);
        if (d == 0) return false;
        if (last <= 0 || now < last) return true;
        return Progress.day(now) - Progress.day(last) >= d;
    }

    /**
     * True when a backup should be written: the time has come ({@link #timeDue}) and the data changed since the
     * last one ({@code hash} differs from {@code lastHash}). Someone who does not open the app has no new data.
     */
    static boolean due(long last, long now, int mode, String lastHash, String hash) {
        if (!timeDue(last, now, mode)) return false;
        return lastHash == null || hash == null || !lastHash.equals(hash);
    }

    /** The file's name for a backup made at {@code now}, by the phone's date ("trilingo-auto-2026-12-19.json"). */
    static String name(long now) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT);
        f.setTimeZone(java.util.TimeZone.getDefault());
        return PREFIX + f.format(new java.util.Date(now)) + ".json";
    }

    /** True for a name this class makes. */
    static boolean own(String name) {
        return name != null && OWN.matcher(name).matches();
    }

    /**
     * The app's own backups in {@code names} beyond the newest {@code keep}, the newest first (the date in the
     * name sorts as text). Names of other files are never in the answer.
     */
    static List<String> toDelete(List<String> names, int keep) {
        return toDelete(names, keep, null);
    }

    /**
     * As above, but {@code current} (the file just written) always stays and counts as one of the {@code keep}:
     * written while the clock was set back, its date is older than the others', and it must not be deleted at
     * once.
     */
    static List<String> toDelete(List<String> names, int keep, String current) {
        return toDelete(names, keep, current, java.util.Collections.emptyList());
    }

    /**
     * As above; the names in {@code kept} also always stay, without counting as one of {@code keep}: the last
     * backups made before a data file was found damaged ({@link Store#autoBackupKept}). Backups made after the
     * damage hold the emptied data; without this, a few of them would push the good one out of the folder.
     */
    static List<String> toDelete(List<String> names, int keep, String current, java.util.Collection<String> kept) {
        java.util.TreeSet<String> ours = new java.util.TreeSet<>(java.util.Collections.reverseOrder());
        for (String n : names) if (own(n) && !n.equals(current) && !kept.contains(n)) ours.add(n);
        boolean has = current != null && names.contains(current);
        List<String> out = new ArrayList<>();
        int k = has ? 1 : 0;
        for (String n : ours) if (k++ >= keep) out.add(n);
        return out;
    }

    /** How many backups from before a damage are kept at most (the newest damages'). */
    static final int MAX_KEPT = 3;

    /** {@code kept} ("a,b") with {@code name} added, the oldest dropped beyond {@link #MAX_KEPT}. */
    static String keepAlso(String kept, String name) {
        List<String> out = new ArrayList<>(split(kept));
        if (!out.contains(name)) out.add(name);
        while (out.size() > MAX_KEPT) out.remove(0);
        return String.join(",", out);
    }

    static List<String> split(String kept) {
        List<String> out = new ArrayList<>();
        if (kept != null) for (String n : kept.split(",")) if (own(n)) out.add(n);
        return out;
    }

    /** The time of the backup in its text ({@link Backup#create}): left out of {@link #hash}. */
    private static final Pattern CREATED = Pattern.compile("\"created\":-?\\d+");

    /**
     * A checksum of a backup's text without its "created" time: the same data gives the same value, so an
     * unchanged phone writes no new file.
     */
    static String hash(String backupText) {
        String t = CREATED.matcher(backupText == null ? "" : backupText).replaceFirst("\"created\":0");
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(t.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 16; i++) b.append(String.format(java.util.Locale.ROOT, "%02x", d[i] & 0xff));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(t.hashCode()) + ":" + t.length();     // every Java has SHA-256; just in case
        }
    }
}
