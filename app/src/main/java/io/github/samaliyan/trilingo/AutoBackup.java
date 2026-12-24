package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The rules of the automatic backup (the writing itself is in {@link AutoBackupWriter}): when one is due, what the
 * file is called, and which of this phone's own files in the chosen folder go when there are too many. The user
 * chooses a folder once; the app writes "trilingo-auto-k3x9ab-2026-12-19.json" there daily or weekly, but only when the
 * data changed since the last one, and keeps the newest {@link #KEEP}. The six letters are this install's own: two
 * phones may share a (synced) folder, and neither replaces or deletes the other's backups. Before 2.08 the name had only
 * the date. Other files in that folder are never touched. Pure Java.
 */
final class AutoBackup {
    static final int OFF = 0, WEEKLY = 1, DAILY = 2;
    /** How many automatic backups of this phone stay in the folder. */
    static final int KEEP = 4;
    static final String PREFIX = "trilingo-auto-";
    private static final String ID = "[0-9a-z]{6}";
    /**
     * Exactly the names {@link #name} makes (group 1: the install, null before 2.08; 2: the day; 3: the number of a
     * second file of that day): a file the user put there with a similar name is not ours.
     */
    private static final Pattern OWN = Pattern.compile("trilingo-auto-(?:(" + ID + ")-)?(\\d{4}-\\d{2}-\\d{2})(?:-(\\d{1,2}))?\\.json");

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

    /** After the data was found unchanged (or a try failed), the next check at a start waits this long. */
    static final long RECHECK_MS = 6 * 3_600_000L;
    /** A daily backup made when the app was left is made again on the same day only this long after it. */
    static final long SESSION_MS = 2 * 3_600_000L;

    /**
     * The cheap first look, before any data is read: whether it is worth making the backup's text now ({@link #due} then
     * compares it). At a start of the app: the time has come and it was not looked at in the last hours. When the app is
     * left ({@code leaving}): also after a look a moment ago, if something was saved since ({@code changed}); and with
     * "Daily" once more ({@link #again}). After a failure ({@code failed}) it is always some hours.
     */
    static boolean worth(int mode, long last, boolean atEnd, long checked, boolean failed, long now, boolean leaving, boolean changed) {
        if (days(mode) == 0) return false;
        boolean learned = leaving && changed;
        if (checked > 0 && now >= checked && now - checked < RECHECK_MS && (failed || !learned)) return false;
        return timeDue(last, now, mode) || learned && again(last, atEnd, now, mode);
    }

    /**
     * Whether the daily backup of today is made once more now that the app is left: the one made at the start holds
     * yesterday's words, not the ones just learned. One made at the end of a session ({@code atEnd}) is good for
     * {@link #SESSION_MS}: a day of many short looks does not write the file each time.
     */
    private static boolean again(long last, boolean atEnd, long now, int mode) {
        return mode == DAILY && (!atEnd || now < last || now - last >= SESSION_MS);
    }

    /** {@link #due} when the app is left: with "Daily" also once more the same day, if the data changed. */
    static boolean dueLeaving(long last, boolean atEnd, long now, int mode, String lastHash, String hash) {
        return due(last, now, mode, lastHash, hash)
                || again(last, atEnd, now, mode) && lastHash != null && hash != null && !lastHash.equals(hash);
    }

    /** A new install's letters for its files ({@link #name}). */
    static String newId(java.util.Random random) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) b.append(Character.forDigit(random.nextInt(36), 36));
        return b.toString();
    }

    /** True for letters {@link #newId} makes. */
    static boolean idOk(String id) {
        return id != null && id.matches(ID);
    }

    /** The file's name for a backup made at {@code now}, by the phone's date ("trilingo-auto-k3x9ab-2026-12-19.json"). */
    static String name(long now, String id) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT);
        f.setTimeZone(java.util.TimeZone.getDefault());
        return PREFIX + id + "-" + f.format(new java.util.Date(now)) + ".json";
    }

    /** The highest number of a file of one day. */
    static final int MAX_NUMBER = 99;

    /**
     * The name of the backup made at {@code now}, never one that is in the folder ({@code there}) or in {@code kept}: the
     * backup of the same day stays until the new one is whole under its own name ({@link #replaced}). Its number is
     * higher than those of the day's other files, so that it is the newest one if the app is stopped in between.
     */
    static String freshName(long now, String id, java.util.Collection<String> kept, java.util.Collection<String> there) {
        String first = name(now, id);
        int top = 0;
        List<String> all = new ArrayList<>(there);
        all.addAll(kept);
        for (String n : all) if (sameDay(n, first)) top = Math.max(top, number(n));
        if (top == 0) return first;
        for (int k = top + 1; k <= MAX_NUMBER; k++) return numbered(first, k);
        // all numbers used up (99 backups in a day): the lowest free one
        if (!all.contains(first)) return first;
        for (int k = 2; k <= MAX_NUMBER; k++) if (!all.contains(numbered(first, k))) return numbered(first, k);
        return first;
    }

    private static String numbered(String first, int k) {
        return first.replace(".json", "-" + k + ".json");
    }

    /** 1 for the first file of a day, else the number in its name. */
    private static int number(String name) {
        java.util.regex.Matcher m = OWN.matcher(name);
        return !m.matches() || m.group(3) == null ? 1 : Integer.parseInt(m.group(3));
    }

    /** The day in a name. */
    private static String day(String name) {
        java.util.regex.Matcher m = OWN.matcher(name);
        return m.matches() ? m.group(2) : name;
    }

    /** Whether both are files of one install and one day. */
    private static boolean sameDay(String a, String b) {
        java.util.regex.Matcher x = OWN.matcher(a), y = OWN.matcher(b);
        return x.matches() && y.matches() && java.util.Objects.equals(x.group(1), y.group(1)) && x.group(2).equals(y.group(2));
    }

    /**
     * The files of the same day that {@code current} (written, with its own name) takes the place of, the newest first. Never
     * one of {@code kept}. The caller leaves the first one when the new file could not be read back to be sure of it.
     */
    static List<String> replaced(java.util.Collection<String> names, String current, java.util.Collection<String> kept) {
        List<String> out = new ArrayList<>();
        for (String n : newestFirst(names))
            if (!n.equals(current) && !kept.contains(n) && !out.contains(n) && sameDay(n, current)) out.add(n);
        return out;
    }

    /** True for a name this class makes, on whichever phone (also one from before 2.08). */
    static boolean own(String name) {
        return name != null && OWN.matcher(name).matches();
    }

    /** True for a file of the install {@code id}; false for another phone's, and for one from before 2.08. */
    static boolean mine(String name, String id) {
        java.util.regex.Matcher m = name == null ? null : OWN.matcher(name);
        return m != null && m.matches() && id != null && id.equals(m.group(1));
    }

    /** The day in a name, with the number of a second file of the day: sorts by time whichever phone wrote it. */
    private static String when(String name) {
        java.util.regex.Matcher m = OWN.matcher(name);
        return !m.matches() ? "" : m.group(2) + (m.group(3) == null ? "" : m.group(3).length() == 1 ? "-0" + m.group(3) : "-" + m.group(3));
    }

    /** The app's names among {@code names}, the newest first by the day in the name. */
    static List<String> newestFirst(java.util.Collection<String> names) {
        List<String> out = new ArrayList<>();
        for (String n : names) if (own(n)) out.add(n);
        out.sort((a, b) -> {
            int c = when(b).compareTo(when(a));
            return c != 0 ? c : b.compareTo(a);
        });
        return out;
    }

    /**
     * This phone's own backups in {@code names} beyond the newest {@code keep}, the newest first: the files with its
     * {@code id}, and of those named before 2.08 the ones it is known to have written ({@code old}). Whose the other old
     * ones are cannot be told from their names (two phones may share the folder), so they stay, like all other files.
     * {@code current} (the file just written) always stays and counts as one of the {@code keep}: written while the
     * clock was set back, its date is older than the others', and it must not be deleted at once. The names in
     * {@code kept} also always stay, without counting: the last backups made before a data file was found damaged
     * ({@link Store#autoBackupKept}). Backups made after the damage hold the emptied data; without this, a few of them
     * would push the good one out of the folder.
     */
    static List<String> toDelete(List<String> names, int keep, String current, java.util.Collection<String> kept, String id,
                                 java.util.Collection<String> old) {
        List<String> ours = new ArrayList<>();
        for (String n : newestFirst(names))
            if ((mine(n, id) || old.contains(n)) && !n.equals(current) && !kept.contains(n) && !ours.contains(n)) ours.add(n);
        boolean has = current != null && names.contains(current);
        List<String> out = new ArrayList<>();
        int k = has ? 1 : 0;
        String day = has ? day(current) : "";
        for (String n : ours) {
            // (two of one day, where the folder did not let the new one be checked, count once)
            if (!day(n).equals(day)) k++;
            day = day(n);
            if (k > keep) out.add(n);
        }
        return out;
    }

    /**
     * The backup to offer after a damage: the newest of {@code kept} that is still there, else this phone's newest, else
     * the newest of any (a new install, the folder chosen again); null when there is none.
     */
    static String toOffer(java.util.Collection<String> names, List<String> kept, String id) {
        for (int k = kept.size() - 1; k >= 0; k--) if (names.contains(kept.get(k))) return kept.get(k);
        List<String> all = newestFirst(names);
        for (String n : all) if (mine(n, id)) return n;
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * Compares what {@code in} gives with {@code bytes}: their length when it is the same to its end, 0 when nothing came,
     * else less than 0 (the place of the first difference, or of an end too soon or too late).
     */
    static int same(java.io.InputStream in, byte[] bytes) throws java.io.IOException {
        byte[] b = new byte[16384];
        int at = 0;
        for (int n; (n = in.read(b)) >= 0; ) {
            for (int i = 0; i < n; i++, at++) if (at >= bytes.length || b[i] != bytes[at]) return -Math.max(1, at);
        }
        return at == 0 || at == bytes.length ? at : -at;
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
