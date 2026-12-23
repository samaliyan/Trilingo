package io.github.samaliyan.trilingo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Translates one text into the two other languages. Pure Java (the network is behind {@link Http},
 * so the logic is unit-tested with recorded answers).
 *
 * Source language: forced by the user, or Persian script → Persian, or detected by Google.
 * For automatic Latin text the three requests (→fa, →en, →de) go out at the same time, so the answer
 * takes one round trip; as soon as the two that are needed are here the third is given up. If the chosen service
 * fails or is slow, the other is asked and the phone's own translation started: a lookup with a screen waiting
 * ({@link How#early}) shows what there is and goes on for the better answer ({@link Run}).
 */
final class Engine {
    interface Http {
        String get(String url, int timeoutMs) throws IOException;
    }

    /** Thrown when no service could translate; {@code offline} when the phone could not connect at all. */
    static final class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        final boolean offline;
        /**
         * No service could be reached: no connection, a secure connection that could not be made (a captive
         * portal - a hotel or train sign-in page - answers in place of the service), or no answer at all.
         * On a network the phone has not found working internet on, this means offline (see MainActivity).
         */
        final boolean unreachable;
        /** The lookup was no longer wanted (a newer one replaced it): not a failure to show. */
        final boolean cancelled;
        /** A service asked for a pause (too many requests, {@link Rest}): said so, asking again at once does not help. */
        boolean refused;
        /** No service was asked: the text {@link OnPhone#stays stays on the phone}, which could not translate it now. */
        boolean stays;

        Failure(boolean offline, Throwable cause) {
            this(offline, offline, false, cause);
        }

        Failure(boolean offline, boolean unreachable, boolean cancelled, Throwable cause) {
            super(cancelled ? "cancelled" : offline ? "offline" : "service", cause);
            this.offline = offline;
            this.unreachable = offline || unreachable;
            this.cancelled = cancelled;
        }

        /**
         * True when a failed request is best explained as "no internet": the phone could not connect, it has no
         * network ({@code online} false), or nothing answered on a network Android has not found working
         * internet on ({@code validated} false: a sign-in page). Else a service failed. {@code x} may be null.
         */
        static boolean noInternet(Failure x, boolean online, boolean validated) {
            return (x != null && x.offline) || !online || (x != null && x.unreachable && !validated);
        }

        /**
         * A service answered, with nothing for the text ("empty answer": a name, a typo): asking again gives
         * the same. Not a failure that may pass (no internet, too many requests, a timeout).
         */
        boolean emptyAnswer() {
            if (offline) return false;
            if (isEmptyAnswer(getCause())) return true;
            for (Throwable s : getSuppressed()) if (isEmptyAnswer(s)) return true;
            return false;
        }

        private static boolean isEmptyAnswer(Throwable e) {
            for (int guard = 0; e != null && guard < 8; guard++, e = e.getCause())
                if ("empty answer".equals(e.getMessage())) return true;
            return false;
        }
    }

    static final int TIMEOUT = 9000;
    /**
     * A whole lookup, both services and the phone together, ends within this time: a lookup that fails does not keep
     * the busy sign for up to a minute.
     */
    static final int TOTAL = 12000;
    /** Of the total, the time kept for the backup service when the first one does not answer. */
    static final int BACKUP_MIN = 2000;
    /** Without a full answer by now the phone's own translation is started, and what there is is shown. */
    static final int SLOW = 1500;
    /** So long a full answer whose Persian is asked about once more, or a poorer one, is held back before it is shown. */
    static final int HOLD = 600;

    private final Http http;
    /** The whole lookup's time and the backup's share (ms); changed only by tests. */
    int total = TOTAL, backupMin = BACKUP_MIN;
    /** False: a service that refused is asked again at once (tests, and the tool that asks slowly by itself). */
    boolean rests = true;
    private final Rest[] rest;
    // more threads than requests in one round: a request given up on (time is over) may still hold its
    // thread until its own timeout, and the next lookup does not wait for it
    private final ExecutorService pool = threads(6, "translate");
    /** The phone's own translation has its own thread: it never waits behind requests that hang. */
    private final ExecutorService phonePool = threads(1, "translate-phone");
    /** Where a lookup's calls run; the tests bring one with a clock of its own. */
    Supplier<Line> lines = Threads::new;

    private static ExecutorService threads(int n, String name) {
        java.util.concurrent.ThreadPoolExecutor p = new java.util.concurrent.ThreadPoolExecutor(n, n, 30, java.util.concurrent.TimeUnit.SECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);          // never keeps the app process (or a test) alive
            return t;
        });
        p.allowCoreThreadTimeOut(true);
        return p;
    }

    Engine(Http http) {
        this.http = http;
        // the app's screens share what they know of a service that refused
        rest = http == NET ? SHARED : new Rest[]{new Rest(), new Rest()};
    }

    /** Translates without the network (see {@link OnDevice}), when neither service answered. */
    interface Fallback {
        Lookup translate(String q, Lang src, long now) throws IOException;
    }

    /** Set on screens that show a lookup (not on background work that saves answers): null = none. */
    Fallback fallback;

    void shutdown() {
        pool.shutdownNow();
        phonePool.shutdownNow();
    }

    /** How a lookup is asked for; what is left alone is right for a caller that waits for one answer. */
    static final class How {
        /**
         * Says false when a newer lookup has replaced this one (typing on): its requests are given up at once - those
         * waiting for a thread never start, those under way are cut off. Asked often, from other threads: be quick.
         */
        BooleanSupplier wanted = () -> true;
        /** Is given what there is while the better answer is on its way (on the lookup's thread). */
        Consumer<Lookup> early;
        /** Set by {@link #early}: what it was given is enough (another word is meant and asked for next), the lookup ends. */
        volatile boolean enough;
        /** Run once when there is still no full answer after {@link #SLOW}. */
        Runnable slow;
        /** The whole lookup's time (ms) when it is less than {@link #total}, else 0. */
        int time;
        /** False: only the chosen service (the screen has something better than the others would give, or nobody waits). */
        boolean others = true;
        /** A translation into only one of the two languages is taken too, when the other one does not come. */
        boolean half;
        /** The learner tapped "Try again": the chosen service is asked although it wanted a pause a while ago. */
        boolean again;
        /** The phone has no network: its own translation does not wait for the requests to fail. */
        boolean lost;
        /** Set when the answer is the phone's: why no service gave one. */
        Failure failed;
        /**
         * Nobody waits (a saved word's meaning, a word fetched ahead): the chosen service has all its time, and so have the
         * questions about its answer; the other one is asked only when it fails.
         */
        boolean patient;
        /** Nothing is sent, only the phone translates: the text is one that {@link OnPhone#stays}, or a part of one. */
        boolean stays;
        /**
         * The answer may be a wrong meaning still: what is asked about it once more is on its way, or did not come (in
         * time). Such an answer is shown, but not kept for good.
         */
        volatile boolean open;
    }

    /**
     * @param q       cleaned text
     * @param forced  source language chosen by the user, or null for automatic
     * @param service preferred service ({@link Services#GOOGLE} or {@link Services#MYMEMORY})
     */
    Lookup translate(String q, Lang forced, int service, long now) throws Failure {
        return translate(q, forced, service, now, () -> true);
    }

    /**
     * As above, for a lookup that a newer one may replace (typing on): as soon as {@code wanted} says false,
     * its requests are given up - those still waiting for a thread never start, those under way are cut
     * off - so they do not hold the threads the newer lookup needs. It then ends with a Failure that is
     * {@link Failure#cancelled}. {@code wanted} is asked often, from other threads: it must be quick.
     */
    Lookup translate(String q, Lang forced, int service, long now, BooleanSupplier wanted) throws Failure {
        How how = new How();
        how.wanted = wanted;
        return translate(q, forced, service, now, how);
    }

    Lookup translate(String q, Lang forced, int service, long now, How how) throws Failure {
        return new Run(q, forced, service, now, how).go();
    }

    /** The chosen service wants a pause now: nothing is asked in advance. */
    boolean resting(int service) {
        return rests && rest[service].resting(lines.get().now());
    }

    /** A request given up on because its lookup is no longer wanted. */
    static final class Cancelled extends IOException {
        private static final long serialVersionUID = 1L;

        Cancelled() {
            super("no longer wanted");
        }
    }

    static boolean isOffline(Throwable e) {
        for (int guard = 0; e != null && guard < 8; guard++, e = e.getCause()) {
            if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException
                    || e instanceof java.net.NoRouteToHostException) return true;
        }
        return false;
    }

    /**
     * The service could not be reached: offline, a secure connection that failed (a captive portal answers
     * with its own certificate, cuts the handshake, or sends its page), or no answer in time. A service that answered
     * with an error (429, a broken answer) was reached.
     */
    static boolean isUnreachable(Throwable e) {
        for (int guard = 0; e != null && guard < 8; guard++, e = e.getCause()) {
            if (isOffline(e) || e instanceof javax.net.ssl.SSLException
                    || e instanceof java.net.SocketTimeoutException || Services.SIGN_IN.equals(e.getMessage())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ one lookup

    /** What one of the services has answered so far. */
    private final class Side {
        final int service;
        /** The language translated from; null while Google has not told it. */
        Lang src;
        /** Its requests, by the language asked for; what came of them. */
        final Map<Lang, Call> calls = new EnumMap<>(Lang.class);
        final Map<Lang, Services.Answer> got = new EnumMap<>(Lang.class);
        final Map<Lang, IOException> lost = new EnumMap<>(Lang.class);
        boolean started;
        /** It was not asked, or its answers are of no use. */
        IOException failed;

        Side(int service) {
            this.service = service;
        }

        /** Nothing more is to come from it. */
        boolean ended() {
            return failed != null || started && src != null && got.size() + lost.size() >= calls.size();
        }

        boolean full() {
            return src != null && got.containsKey(src.targets()[0]) && got.containsKey(src.targets()[1]);
        }

        /** Why (a part of) its answer is missing: rather a reason that may pass than "empty answer". */
        IOException why() {
            if (failed != null) return failed;
            IOException e = null;
            for (IOException x : lost.values()) if (e == null || Failure.isEmptyAnswer(e)) e = x;
            return e;
        }
    }

    /** The best there is: which services it is from (G, M, P for the phone, - for none, in the order shown). */
    private static final class Best {
        final Lookup lookup;
        final String from;

        Best(Lookup lookup, String from) {
            this.lookup = lookup;
            this.from = from;
        }

        boolean whole() {
            return from.indexOf('-') < 0;
        }
    }

    /**
     * One lookup from the first request to its answer, on the caller's thread. The chosen service is asked; the other
     * one when it fails or has not answered after {@link #backupAt}, for the languages that are missing; the phone's
     * own translation is made after {@link #SLOW}. Whoever answers, the chosen service's full answer ends it.
     */
    private final class Run {
        private final String q;
        private final Lang forced;
        private final int service;
        private final long now;
        private final How how;
        private final Line line = lines.get();
        private final int time;
        private final long start = line.now(), end;
        /** The first service has the time but what is kept for the second; the second has what is left. */
        private final long firstEnd;
        private final long backupAt, phoneAt;
        /** Only the phone may translate it. */
        private final boolean stays;
        /** From here on the other service's answer, or the phone's, is enough for a caller that waits for one answer. */
        private final long otherDoes, phoneDoes;
        private final Side google = new Side(Services.GOOGLE), memory = new Side(Services.MYMEMORY);
        private final List<Call> open = new ArrayList<>();
        private Call phoneCall;
        private Lookup phone;
        private IOException phoneFailed;
        /** An answer to show from {@link #showAt} on, when nothing better came meanwhile. */
        private Lookup waiting;
        private long showAt, seenAt = -1, halfAt, repairsEnd;
        private String shown, half;
        private Best best;

        Run(String q, Lang forced, int service, long now, How how) {
            this.q = q;
            this.forced = forced;
            this.service = service;
            this.now = now;
            this.how = how;
            time = how.time > 0 ? Math.min(how.time, total) : total;
            end = start + time;
            long first = time - (long) backupMin * time / total;
            firstEnd = start + first;
            // (MyMemory not sooner for a lookup that has less time: "a few seconds" is what the learner is told)
            backupAt = start + (service == Services.MYMEMORY ? first * 3 / 10 : Math.min(first, (total - (long) backupMin) * 3 / 10));
            phoneAt = start + Math.min(SLOW, first / 6);
            otherDoes = how.patient ? firstEnd : start + first / 2;
            phoneDoes = how.patient ? firstEnd : start + first * 6 / 10;
            // asked here, for no way a text comes back may go around it
            stays = how.stays || OnPhone.stays(q);
        }

        boolean wanted() {
            return how.wanted.getAsBoolean();
        }

        Lookup go() throws Failure {
            try {
                return look();
            } catch (IOException e) {
                if (e instanceof Failure) throw (Failure) e;
                throw new Failure(false, false, e instanceof Cancelled || !wanted(), e);
            } finally {
                for (Call c : open) c.abort();
            }
        }

        private Lookup look() throws IOException {
            Side first = service == Services.MYMEMORY ? memory : google, second = first == google ? memory : google;
            Rest r = rest[service];
            boolean slow = rests && r.slow(start), late = false;
            if (stays) {
                first.failed = second.failed = new IOException("stays on the phone");
                second.started = true;
                askPhone();
            } else ask(first, how.again);
            while (true) {
                long t = line.now();
                if (t >= firstEnd) giveUp(first);
                if (t >= phoneAt) detected(false);
                if (google.full()) return repaired(google);
                if (how.slow != null && t >= phoneAt) {
                    Runnable s = how.slow;
                    how.slow = null;
                    s.run();
                }
                if (t >= backupAt && !first.ended() && !late) {
                    late = true;
                    r.late(t);
                }
                Best b = best();
                // the other service's answer: when the chosen one has nothing more to say, or nobody sees what comes
                // meanwhile (then after a while the phone's too)
                boolean onPhone = b != null && b.from.indexOf('P') >= 0;
                if (how.enough && b != null) break;
                if (b != null && b.whole() && (first.ended() && !onPhone || how.early == null && t >= (onPhone ? phoneDoes : otherDoes))) break;
                if (how.others) {
                    // (MyMemory is sent nothing before its time, also when Google was late a moment ago: the privacy page)
                    if (!second.started && (first.ended() || (t >= backupAt || slow && second == google) && !how.patient)) ask(second, false);
                    if (phoneCall == null && phoneFailed == null && !nothing(first) && (first.ended() || slow || how.lost || t >= phoneAt)) askPhone();
                }
                boolean phoneRuns = phoneCall != null && phone == null && phoneFailed == null && !nothing(first);
                boolean asked = !first.ended() || second.started && !second.ended();
                if (t >= end || !asked && (!phoneRuns || b != null && b.whole())) break;
                if (pieces != null) pieces.next(t);
                long until = end;
                for (long x : new long[]{phoneAt, backupAt, otherDoes, phoneDoes, firstEnd, pieces == null ? 0 : pieces.oneByOne}) if (x > t) until = Math.min(until, x);
                show(b, t);
                took(next(until));
            }
            Best b = best();
            if (b == null || !b.whole() && !how.half) throw failure(first, second);
            if (b.from.equals("PP")) {
                OnPhone.keep(b.lookup);
                how.failed = failure(first, second);
            }
            return b.lookup;
        }

        /** The service read the word and had nothing for it (a name, a typo): the phone's guess is no help either. */
        private boolean nothing(Side s) {
            return s.ended() && nothing(s.why());
        }

        /** (Nothing for a whole sentence says nothing about the sentence: there the phone's translation helps.) */
        private boolean nothing(IOException e) {
            return !q.contains(" ") && Failure.isEmptyAnswer(e);
        }

        /** {@code b} is held back a moment for the better answer; after {@link #phoneAt} the learner has waited enough. */
        private void show(Best b, long t) {
            waiting = null;
            if (how.early == null || b == null || !b.whole() && !how.half || b.from.equals(shown)) return;
            if (seenAt < 0) seenAt = t;
            waiting = b.lookup;
            showAt = Math.min(seenAt + HOLD, Math.max(seenAt, phoneAt));
            if (b.from.charAt(0) == b.from.charAt(1)) return;
            // the other half (of the better answer) is mostly a blink behind
            if (!b.from.equals(half)) halfAt = t;
            half = b.from;
            showAt = Math.max(showAt, halfAt + HOLD / 2);
        }

        /**
         * The next call that ended, waited for until {@code until} (null: none did); meanwhile what is due is shown.
         * A lookup no longer wanted ends here.
         */
        private Call next(long until) throws IOException {
            while (true) {
                if (!wanted()) throw new Cancelled();
                long t = line.now();
                if (waiting != null && t >= showAt) {
                    Lookup l = waiting;
                    waiting = null;
                    shown = best == null ? "GG" : best.from;
                    how.early.accept(l);
                    if (how.enough) return null;
                    continue;
                }
                if (t >= until) return null;
                long stop = Math.min(until, t + POLL_MS);
                Call c;
                try {
                    c = line.next(waiting == null ? stop : Math.min(stop, showAt));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("interrupted", e);
                }
                if (c == null || !open.remove(c)) continue;
                if (c.error instanceof Cancelled) throw c.error;
                return c;
            }
        }

        /** Puts what a call brought where it belongs. */
        private void took(Call c) throws IOException {
            if (c == null) return;
            if (c == phoneCall) {
                if (c.error != null) phoneFailed = c.error;
                else phone = (Lookup) c.value;
                return;
            }
            if (pieces != null && pieces.took(c)) return;
            for (Side s : new Side[]{google, memory}) for (Map.Entry<Lang, Call> e : s.calls.entrySet()) {
                if (e.getValue() != c) continue;
                told(s.service, c);
                if (c.error != null) s.lost.put(e.getKey(), c.error);
                else s.got.put(e.getKey(), (Services.Answer) c.value);
            }
            detected(true);
        }

        /** Remembers whether the service answered or wants a pause. */
        private void told(int service, Call c) {
            long t = line.now();
            if (c.error == null) rest[service].answered(t, t < backupAt);
            else if (Services.refused(c.error)) rest[service].refused(t);
        }

        // -------------------------------------------------------------- asking

        private void ask(Side s, boolean again) throws IOException {
            s.started = true;
            if (rests && !(again ? rest[s.service].mayAsk(start) : !rest[s.service].resting(line.now()))) {
                s.failed = new IOException(Services.PAUSE);
                return;
            }
            Lang known = forced != null ? forced : Text.persian(q) ? Lang.FA : null;
            if (s == google) {
                s.src = known;
                if (known != null) for (Lang to : known.targets()) call(s, to, google(q, known.code, to, firstEnd(s)));
                // Automatic Latin text: ask for all three at once and keep what fits the detected language.
                else for (Lang to : new Lang[]{Lang.FA, Lang.EN, Lang.DE}) call(s, to, google(q, "auto", to, firstEnd(s)));
                return;
            }
            boolean told = google.src != null && !google.got.isEmpty();
            s.src = told ? google.src : known != null ? known : Text.guessLatin(q);
            List<Piece> parts = Piece.of(q);
            if (parts.size() > 1) pieces = new Pieces(firstEnd(s));
            for (Lang to : s.src.targets()) {
                if (told && google.got.containsKey(to)) continue;            // only what Google left out
                if (pieces != null) pieces.add(to, parts);
                else call(s, to, memory(q, s.src, to, firstEnd(s)));
            }
            if (pieces != null) pieces.next(line.now());
        }

        private Call memory(String text, Lang from, Lang to, long until) {
            return new Call(() -> Services.parseMyMemory(http.get(Services.myMemoryUrl(text, from, to), left(line, until)), to), how.wanted);
        }

        /** MyMemory's translation of a text it takes in pieces only; null for any other. */
        private Pieces pieces;

        /**
         * MyMemory translates the lines of a text, and a text longer than it takes, piece by piece: a few at once, so that a
         * list of ten lines is there in time, but not all ({@link #AT_ONCE}: a free service). What has not been asked for
         * when half the time is over goes in as few requests as it can. What is answered is kept for the next try.
         */
        private final class Pieces {
            private final long until, oneByOne;
            private final Map<Lang, List<Piece>> all = new EnumMap<>(Lang.class);
            private final Map<Call, Piece> asked = new java.util.IdentityHashMap<>();

            Pieces(long until) {
                this.until = until;
                oneByOne = line.now() + (until - line.now()) / 2;
            }

            void add(Lang to, List<Piece> parts) {
                List<Piece> mine = new ArrayList<>();
                for (Piece p : parts) mine.add(new Piece(p.text, p.glue));
                all.put(to, mine);
                memory.calls.put(to, new Call(() -> null, how.wanted));      // (stands for them all)
            }

            /** Asks for the next ones: the first line into both languages, then the second … */
            void next(long t) throws IOException {
                boolean rest = t >= oneByOne;
                for (Map.Entry<Lang, List<Piece>> e : all.entrySet()) {
                    if (done(e.getKey())) continue;
                    for (Piece p : e.getValue()) if (p.answer == null) p.answer = known(memory.src, e.getKey(), p.text);
                    if (rest) Piece.join(e.getValue());
                    whole(e.getKey(), e.getValue());
                }
                for (int i = 0; ; i++) {
                    boolean more = false;
                    for (Map.Entry<Lang, List<Piece>> e : all.entrySet()) {
                        if (done(e.getKey()) || i >= e.getValue().size()) continue;
                        more = true;
                        Piece p = e.getValue().get(i);
                        if (p.answer != null || p.asked) continue;
                        if (!rest && asked.size() >= AT_ONCE) return;
                        p.asked = true;
                        Call c = memory(p.text, memory.src, e.getKey(), until);
                        asked.put(c, p);
                        p.to = e.getKey();
                        Run.this.start(c, false);
                    }
                    if (!more) return;
                }
            }

            private boolean done(Lang to) {
                return memory.got.containsKey(to) || memory.lost.containsKey(to);
            }

            /** Puts an answer in its place; false when {@code c} is another request. */
            boolean took(Call c) {
                Piece p = asked.remove(c);
                if (p == null) return false;
                told(Services.MYMEMORY, c);
                if (done(p.to)) return true;
                if (c.error != null) {
                    memory.lost.put(p.to, c.error);
                    // the others of this language are of no use now, and a service that refuses is not asked on
                    boolean refused = Services.refused(c.error);
                    for (Map.Entry<Call, Piece> e : new ArrayList<>(asked.entrySet())) if (refused || e.getValue().to == p.to) stop(e.getKey());
                    if (refused) for (Lang to : all.keySet()) if (!done(to)) memory.lost.put(to, c.error);
                    return true;
                }
                p.answer = ((Services.Answer) c.value).result.text;
                know(memory.src, p.to, p.text, p.answer);
                whole(p.to, all.get(p.to));
                return true;
            }

            private void whole(Lang to, List<Piece> parts) {
                StringBuilder b = new StringBuilder();
                for (Piece p : parts) {
                    if (p.answer == null) return;
                    b.append(p.answer).append(p.glue);
                }
                memory.got.put(to, new Services.Answer(new Lookup.Result(to, b.toString().trim(), new ArrayList<>()), null, new ArrayList<>(), ""));
            }

            void stop() {
                for (Call c : new ArrayList<>(asked.keySet())) stop(c);
            }

            private void stop(Call c) {
                asked.remove(c);
                drop(c);
            }
        }

        private long firstEnd(Side s) {
            return s.service == service ? firstEnd : end;
        }

        private void call(Side s, Lang to, Call c) throws IOException {
            s.calls.put(to, c);
            start(c, false);
        }

        private void start(Call c, boolean phone) throws IOException {
            open.add(c);
            line.start(c, phone);
        }

        Call google(String text, String from, Lang to, long until) {
            return new Call(() -> Services.parseGoogle(http.get(Services.googleUrl(text, from, to), left(line, until)), to), how.wanted);
        }

        /** A request about Google's answer. */
        Call google(String text, String from, Lang to) {
            return google(text, from, to, repairsEnd);
        }

        private void askPhone() throws IOException {
            Fallback f = fallback;
            Lang from = google.src != null ? google.src : forced != null ? forced : Text.persian(q) ? Lang.FA : Text.guessLatin(q);
            if (f == null) {
                phoneFailed = new IOException("no offline translation");
                return;
            }
            phoneCall = new Call(() -> f.translate(q, from, now), how.wanted);
            start(phoneCall, true);
        }

        /** The service's time is over: what has not come does not come. */
        private void giveUp(Side s) throws IOException {
            boolean late = false;
            if (s == memory && pieces != null) pieces.stop();
            for (Map.Entry<Lang, Call> e : s.calls.entrySet()) {
                if (s.got.containsKey(e.getKey()) || s.lost.containsKey(e.getKey())) continue;
                drop(e.getValue());
                s.lost.put(e.getKey(), new java.net.SocketTimeoutException("no answer in time"));
                late = true;
            }
            if (late) detected(true);
        }

        private void drop(Call c) {
            if (open.remove(c)) c.abort();
        }

        /**
         * Google told the language of automatic text: of the English and German answers only the one that is not that
         * language is needed, the other is given up. The Persian answer tells it (always needed); another one only when
         * that has failed, or does not come ({@code wait} false).
         */
        private void detected(boolean wait) throws IOException {
            if (!google.started || google.src != null || google.failed != null) return;
            Services.Answer a = google.got.get(Lang.FA);
            if (a == null && (!wait || google.lost.containsKey(Lang.FA)))
                a = google.got.containsKey(Lang.EN) ? google.got.get(Lang.EN) : google.got.get(Lang.DE);
            if (a == null) {
                if (google.lost.size() == google.calls.size()) google.failed = google.why();
                return;
            }
            Lang det = Lang.of(a.detected);
            if (det != null && det != Lang.FA) {
                google.src = det;
                Call c = google.calls.remove(det);
                if (c != null) drop(c);
                // (the text itself, or why it did not come: of no interest)
                google.got.remove(det);
                google.lost.remove(det);
                return;
            }
            // Detected as another language (e.g. Dutch for a short German word): prefer English or German
            // from Google's candidate list, else guess, then translate again from that language.
            det = null;
            for (String c : a.detectedCandidates) {
                Lang l = Lang.of(c);
                if (l == Lang.EN || l == Lang.DE) {
                    det = l;
                    break;
                }
            }
            if (det == null) det = Text.guessLatin(q);
            for (Call c : google.calls.values()) drop(c);
            google.calls.clear();
            google.got.clear();
            google.lost.clear();
            google.src = det;
            for (Lang to : det.targets()) call(google, to, google(q, det.code, to, firstEnd(google)));
        }

        // -------------------------------------------------------------- the answer

        /**
         * The best there is: for each language Google's answer, else MyMemory's, else the phone's. It is called by the
         * poorest of them, so it is marked and asked for again as that. Null when there is nothing.
         */
        private Best best() {
            Best b = google.src == null || google.got.isEmpty() ? null : best(google.src);
            // (MyMemory was asked before Google told the language: its whole answer before Google's half of another one)
            if ((b == null || memory.src != google.src && !b.whole()) && memory.src != null && !memory.got.isEmpty()) {
                Best o = best(memory.src);
                if (b == null || o != null && o.whole()) b = o;
            }
            if (b == null && phone != null) b = best(phone.source);
            return b;
        }

        private Best best(Lang from) {
            boolean g = google.src == from, m = memory.src == from;
            List<Lookup.Result> rs = new ArrayList<>();
            StringBuilder of = new StringBuilder();
            for (Lang to : from.targets()) {
                Services.Answer a = g ? google.got.get(to) : null;
                char by = 'G';
                if (a == null && m) {
                    a = memory.got.get(to);
                    by = 'M';
                }
                Lookup.Result r = a == null ? null : a.result;
                // not the phone's where a service read the word and had nothing for it (a name, a typo)
                if (r == null && phone != null && phone.source == from && !nothing(google.lost.get(to))) {
                    r = phone.result(to);
                    by = 'P';
                }
                if (r != null) rs.add(r);
                of.append(r == null ? '-' : by);
            }
            String key = of.toString();
            if (rs.isEmpty()) return null;
            if (best != null && best.from.equals(key) && best.lookup.source == from) return best;
            if (key.equals("PP")) return best = new Best(phone, key);
            List<Services.Answer> said = said(google);
            String by = key.indexOf('P') >= 0 ? phone.service : Services.NAMES[key.indexOf('M') >= 0 ? Services.MYMEMORY : Services.GOOGLE];
            return best = new Best(defined(make(forced == null ? meant(q, from) : q, from, rs, by, now, spell(said), base(said)), said), key);
        }

        /** The service's answers, the Persian one first when it told the language. */
        private List<Services.Answer> said(Side s) {
            List<Services.Answer> out = new ArrayList<>();
            if (s.src == null) return out;
            for (Lang to : s.src.targets()) {
                Services.Answer a = s.got.get(to);
                if (a != null) out.add(to == Lang.FA && forced == null ? 0 : out.size(), a);
            }
            return out;
        }

        /** Google's full answer, and what is asked about it once more ({@link #verb}), shown meanwhile. */
        private Lookup repaired(Side g) throws IOException {
            for (Call c : new ArrayList<>(open)) drop(c);
            rest[Services.GOOGLE].again();                  // (the request not needed may have been refused)
            Lookup l = best().lookup;
            long t = line.now();
            // the answer is on the screen, or nobody waits: a better one may take its time
            repairsEnd = how.early != null || how.patient ? end : Math.min(end, t + time / 8);
            waiting = null;
            if (how.early != null) {
                waiting = l;
                showAt = shown != null || t >= phoneAt ? t : t + HOLD;
            }
            how.open = true;
            missed = false;
            try {
                l = verb(l, this);
                how.open = missed;
                return l;
            } catch (Cancelled e) {
                if (how.enough && wanted()) return l;
                throw e;
            }
        }

        private boolean missed;

        /** What was asked about the answer did not come: another time it may. (Nothing found is an answer.) */
        void missed(Exception e) {
            missed |= e instanceof IOException && !Failure.isEmptyAnswer(e);
        }

        /** The answer is better now: shown so, when it is still to be shown. */
        void better(Lookup l) {
            if (waiting != null) waiting = l;
        }

        /** Runs the requests at once and waits for all; one that fails fails them all. */
        List<Services.Answer> all(Call... calls) throws IOException {
            for (Call c : calls) start(c, false);
            int left = calls.length;
            while (left > 0) {
                Call c = next(repairsEnd);
                if (how.enough) throw new Cancelled();
                if (c == null || c.error != null) {
                    if (c != null) told(Services.GOOGLE, c);
                    for (Call x : calls) drop(x);
                    throw c == null ? new java.net.SocketTimeoutException("no answer in time") : c.error;
                }
                left--;
            }
            List<Services.Answer> out = new ArrayList<>();
            for (Call c : calls) out.add((Services.Answer) c.value);
            return out;
        }

        private Failure failure(Side first, Side second) {
            IOException a = first.why(), b = second.started ? second.why() : null;
            // a service left alone for now says nothing about the connection
            boolean pa = Services.paused(a), pb = b == null || Services.paused(b);
            boolean offline = !(pa && pb) && (pa || isOffline(a)) && (pb || isOffline(b));
            boolean unreachable = !(pa && pb) && (pa || isUnreachable(a)) && (pb || isUnreachable(b));
            Failure f = new Failure(offline, unreachable, false, a);
            if (b != null) f.addSuppressed(b);                 // the second service's reason too (see Failure.emptyAnswer)
            if (phoneFailed != null) f.addSuppressed(phoneFailed);
            f.refused = !f.unreachable && Services.refused(a) && !f.emptyAnswer();
            f.stays = stays;
            return f;
        }
    }

    /** How often a waiting lookup asks whether it is still wanted (ms). */
    private static final long POLL_MS = 50;

    /** The time left until {@code end} for one request (never more than {@link #TIMEOUT}); throws when none. */
    private static int left(Line line, long end) throws IOException {
        long l = end - line.now();
        if (l <= 0) throw new java.net.SocketTimeoutException("no answer in time");
        return (int) Math.min(TIMEOUT, Math.max(500, l));
    }

    // ------------------------------------------------------------------ MyMemory

    /** So many bytes MyMemory takes in one request (a Persian letter is two). */
    static final int MEMORY_BYTES = 500;

    /** So many lines of a text are asked for one by one. */
    private static final int LINES = 12;
    /** So many requests for the pieces of one text go to MyMemory at the same time. */
    private static final int AT_ONCE = 3;

    /** A piece of a text for MyMemory, what stands after it ("\n", " "), and its translation once it is here. */
    private static final class Piece {
        final String text, glue;
        String answer;
        boolean asked;
        Lang to;

        Piece(String text, String glue) {
            this.text = text;
            this.glue = glue;
            if (!Text.hasLetter(text)) answer = text.trim();       // (a telephone number stays as it is)
        }

        /** The lines of {@code q} (many: some together), each in pieces MyMemory takes; one for a word or a sentence. */
        static List<Piece> of(String q) {
            String[] lines = q.split("\n", -1);
            List<Piece> out = new ArrayList<>();
            for (int i = 0; i < lines.length; i++) {
                String l = lines[i], end = i < lines.length - 1 ? "\n" : "";
                int bytes = bytes(l);
                if (bytes <= MEMORY_BYTES) {
                    out.add(new Piece(l, end));
                    continue;
                }
                List<Integer> starts = TextChunks.starts(l, Math.max(1, l.length() * (MEMORY_BYTES - 40) / bytes));
                for (int k = 0; k < starts.size(); k++) {
                    String part = Text.clean(TextChunks.part(l, starts, k));
                    if (!part.isEmpty() || k == starts.size() - 1) out.add(new Piece(part, k < starts.size() - 1 ? " " : end));
                }
            }
            if (lines.length > LINES) join(out);
            return out;
        }

        /** Puts neighbours that are not asked for yet together, as many as one request takes. */
        static void join(List<Piece> parts) {
            for (int i = 0; i + 1 < parts.size(); ) {
                Piece a = parts.get(i), b = parts.get(i + 1);
                String both = a.text + a.glue + b.text;
                if (a.answer != null || b.answer != null || a.asked || b.asked || bytes(both) > MEMORY_BYTES) i++;
                else {
                    parts.set(i, new Piece(both, b.glue));
                    parts.remove(i + 1);
                }
            }
        }

        private static int bytes(String s) {
            return s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        }
    }

    /** MyMemory's last answers for pieces of texts: "Try again" goes on where the time was over. */
    private static final Map<String, String> PIECES = new java.util.LinkedHashMap<String, String>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 200;
        }
    };

    private static String known(Lang from, Lang to, String text) {
        synchronized (PIECES) {
            return PIECES.get(from.code + "|" + to.code + "|" + text);
        }
    }

    private static void know(Lang from, Lang to, String text, String answer) {
        synchronized (PIECES) {
            PIECES.put(from.code + "|" + to.code + "|" + text, answer);
        }
    }

    /** "Clear history": nothing of a text looked up stays. */
    static void forget() {
        synchronized (PIECES) {
            PIECES.clear();
        }
    }

    // ------------------------------------------------------------------ Google's answer, asked about once more

    /**
     * A verb the service answered in Persian with no verb (zischen → هیس): one more request, the English verb
     * with "to" into Persian, for the Persian verb (see {@link Polish#verbQuery}). Without an answer in time the
     * lookup stays as it was.
     */
    private Lookup verb(Lookup l, Run run) throws IOException {
        Polish p = polish;
        // (a pair of the word's own dictionary entry is not asked about again)
        if (p != null && p.settled(l)) return l;
        l = noun(l, run);
        run.better(l);
        String vq = p == null ? null : p.verbQuery(l);
        if (vq == null) return l;
        try {
            List<Services.Answer> a = run.all(run.google(vq, "en", Lang.FA));
            return p.withPersianVerb(l, a.get(0).result);
        } catch (Cancelled e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            if (!run.wanted()) throw new Cancelled();
            run.missed(e);
            return l;
        }
    }

    /**
     * A German noun the service answered in Persian with a verb (Husten → سرفه کردن): one more request, the
     * English noun into Persian (see {@link Polish#nounQuery}). Without an answer in time the lookup stays.
     */
    private Lookup noun(Lookup l, Run run) throws IOException {
        Polish p = polish;
        // an adjective taken for its umlaut twin (toten → töten · کشتن): the adjective (tot) into English and Persian
        String uq = p == null ? null : p.umlautAdjectiveQuery(l);
        if (uq != null) {
            try {
                List<Services.Answer> a = run.all(run.google(uq, "de", Lang.EN), run.google(uq, "de", Lang.FA));
                return p.withAdjectiveBase(l, uq, a.get(0).result, a.get(1).result);
            } catch (Cancelled e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                if (!run.wanted()) throw new Cancelled();
                run.missed(e);
                return l;
            }
        }
        String nq = p == null ? null : p.nounQuery(l);
        // a German singular shown in Persian in the plural (Arbeitnehmer → کارمندان): the English singular
        String sq = p == null || nq != null ? null : p.singularQuery(l);
        // a Persian in Latin letters (Lebenslauf → CV): the English written out (curriculum vitae)
        String lq = p == null || nq != null || sq != null ? null : p.latinQuery(l);
        // a German idiom shown in Persian word for word (Schwein haben → خوک داشته باشید): its meaning (to luck out)
        String iq = p == null || nq != null || sq != null || lq != null ? null : p.idiomQuery(l);
        // an English participle shown in Persian as the verb (relieved → تخفیف دادن): the German adjective (erleichtert)
        String aq = p == null || nq != null || sq != null || lq != null || iq != null ? null : p.adjectiveQuery(l);
        // a German noun answered through another meaning of its English word (Gleis → track · آهنگ): with its article
        String dq = p == null || nq != null || sq != null || lq != null || iq != null || aq != null ? null : p.articleQuery(l);
        // an English word the German gives as a noun shown in Persian as a verb (doings → Taten · انجام می دهد)
        String eq = p == null || nq != null || sq != null || lq != null || iq != null || aq != null || dq != null ? null : p.englishNounQuery(l);
        if (eq != null) {
            try {
                Lookup.Result ans = run.all(run.google(eq, "de", Lang.FA)).get(0).result;
                return p.withPersianNounOfGerman(l, ans);
            } catch (Cancelled e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                if (!run.wanted()) throw new Cancelled();
                run.missed(e);
                return l;
            }
        }
        if (nq == null && sq == null && lq == null && iq == null && aq == null && dq == null) return l;
        try {
            String ask = nq != null ? nq : sq != null ? sq : lq != null ? lq : iq != null ? iq : aq != null ? aq : dq;
            Call one = run.google(ask, aq != null || dq != null ? "de" : "en", Lang.FA);
            List<Services.Answer> a = dq == null ? run.all(one) : run.all(one, run.google(dq, "de", Lang.EN));
            Lookup.Result ans = a.get(0).result;
            if (dq != null) {
                // the same question into English: an answer through another English word (die Sehenswürdigkeit →
                // the sight → دید, where Sehenswürdigkeit went as attraction → جاذبه) tells nothing
                Lookup.Result en = l.result(Lang.EN);
                Lookup.Result ansEn = a.get(1).result;
                if (en == null || !p.sameEnglish(en.text, ansEn.text)) return l;
                Lookup r = p.withPersianArticle(l, ans);
                return r != l ? r : back(l, run);
            }
            return nq != null ? p.withPersianNoun(l, ans) : sq != null ? p.withPersianSingular(l, ans)
                    : lq != null ? p.withPersianWord(l, ans) : iq != null ? p.withPersianIdiom(l, ans)
                    : p.withPersianAdjective(l, ans);
        } catch (Cancelled e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            if (!run.wanted()) throw new Cancelled();
            run.missed(e);
            return l;
        }
    }

    /**
     * The article did not help (das Lineal → حاکم again): Google's dictionary of the English word into Persian and
     * into German, to tell which Persian noun is this German noun's (see {@link Polish#withPersianSense}). Two
     * requests; the lookup stays without answers in time.
     */
    private Lookup back(Lookup l, Run run) throws IOException {
        Lookup.Result en = l.result(Lang.EN);
        if (en == null) return l;
        String w = Text.clean(en.text);
        List<Services.Answer> a = run.all(run.google(w, "en", Lang.FA), run.google(w, "en", Lang.DE));
        return polish.withPersianSense(l, a.get(0), a.get(1));
    }

    // ------------------------------------------------------------------ helpers

    /** Tidies answers with the built-in dictionaries ({@link Polish}); set once they are loaded. */
    static volatile Polish polish;

    private static Lookup make(String q, Lang src, List<Lookup.Result> rs, String service, long now, String spell, String base) {
        Lookup l = new Lookup(q, src, rs, service, now, spell, base);
        Polish p = polish;
        return p == null ? l : p.apply(l);
    }

    /** A word the service found to be German: the noun that is meant when it was typed small (wand: Wand), else as it is. */
    private static String meant(String q, Lang found) {
        Polish p = polish;
        String noun = p == null || found != Lang.DE ? null : p.small.noun(q);
        return noun == null ? q : noun;
    }

    /** The first dictionary form any of the answers gives. */
    private static String base(List<Services.Answer> answers) {
        for (Services.Answer x : answers) if (x != null && !x.baseForm.isEmpty()) return x.baseForm;
        return "";
    }

    /** {@code l}, marked when the service explains its word in its dictionary. */
    private static Lookup defined(Lookup l, List<Services.Answer> answers) {
        for (Services.Answer x : answers) if (x != null && x.defined) l.define();
        return l;
    }

    /** The first correction any of the answers gives. */
    private static String spell(List<Services.Answer> answers) {
        for (Services.Answer x : answers) if (x != null && !x.suggestion.isEmpty()) return x.suggestion;
        return "";
    }

    /** Where a lookup's calls run and what time it is: threads and the clock ({@link Threads}); tests make up both. */
    interface Line {
        /** Milliseconds that only go on. */
        long now();

        /** Starts the call; {@code phone}: the phone's own translation, not a request. */
        void start(Call c, boolean phone) throws IOException;

        /** The next call that has ended, waited for until {@code until}; null when none has. */
        Call next(long until) throws InterruptedException;
    }

    /**
     * One request of a lookup (or the phone's translation) and, once it has ended, what came of it. It does not start
     * when its lookup is no longer wanted, and {@link #abort} cuts off its connection when it is under way (an
     * interrupt alone does not stop a connection that waits for an answer).
     */
    static final class Call {
        private final Callable<?> what;
        private final BooleanSupplier wanted;
        private Thread runner;                  // guarded by this
        private volatile boolean aborted;
        private volatile Future<?> future;
        private volatile Object value;
        private volatile IOException error;

        Call(Callable<?> what, BooleanSupplier wanted) {
            this.what = what;
            this.wanted = wanted;
        }

        /** Runs it on this thread. */
        void run() {
            try {
                synchronized (this) {
                    if (aborted || !wanted.getAsBoolean()) throw new Cancelled();
                    runner = Thread.currentThread();
                }
                value = what.call();
                if (value == null) error = new IOException("bad answer");
            } catch (IOException e) {
                error = aborted ? new Cancelled() : e;      // the connection was cut off on purpose
            } catch (Exception | LinkageError | StackOverflowError e) {
                error = aborted ? new Cancelled() : new IOException(e);
            } finally {
                synchronized (this) {
                    runner = null;
                }
            }
        }

        /** Gives the request up: it never starts, or its connection is closed. */
        void abort() {
            synchronized (this) {
                aborted = true;
                // still running this request (runner is cleared only after the request has ended): its connection
                Thread t = runner;
                HttpURLConnection c = t == null ? null : OPEN.get(t);
                if (c != null) {
                    try {
                        c.disconnect();
                    } catch (RuntimeException ignored) {
                        // already closed
                    }
                }
            }
            Future<?> f = future;
            if (f != null) f.cancel(true);
        }
    }

    /** The app's line: a pool of threads for the requests, one for the phone's translation, and the clock. */
    private final class Threads implements Line {
        private final java.util.concurrent.BlockingQueue<Call> ended = new java.util.concurrent.LinkedBlockingQueue<>();

        @Override public long now() {
            return System.nanoTime() / 1_000_000L;
        }

        @Override public void start(Call c, boolean phone) throws IOException {
            try {
                c.future = (phone ? phonePool : pool).submit(() -> {
                    c.run();
                    ended.add(c);
                });
            } catch (java.util.concurrent.RejectedExecutionException e) {
                // the screen was closed while a lookup was still on its way: no answer, no crash
                throw new IOException("closed", e);
            }
        }

        @Override public Call next(long until) throws InterruptedException {
            return ended.poll(Math.max(0, until - now()), java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    /**
     * What is known of a service that has had enough: after "too many requests" (429, MyMemory's daily limit, Google's
     * page about unusual traffic) it is left alone for a while, longer each time it refuses again, and the other
     * service is asked at once: asking on and on makes such a block longer. Also whether it has just been slow.
     */
    static final class Rest {
        private static final long MIN = 60_000L;
        static final long[] PAUSES = {MIN, 3 * MIN, 10 * MIN, 20 * MIN};
        /** So long after a refusal "Try again" asks once more. */
        static final long AGAIN = 30_000L;
        /** So long after a lookup without an answer in time the phone translates (and Google is asked, when it is the other one) at the same time. */
        static final long SLOW_FOR = 2 * MIN;

        private int times;
        private long refusedAt, until = Long.MIN_VALUE, slowUntil = Long.MIN_VALUE;

        synchronized boolean resting(long now) {
            return now < until;
        }

        /** Whether the last refusal is so long ago that the learner's own "Try again" may ask. */
        synchronized boolean mayAsk(long now) {
            return now >= until || now - refusedAt >= AGAIN;
        }

        /** Refused; several requests of one lookup are one refusal. */
        synchronized void refused(long now) {
            if (times > 0 && now - refusedAt < 5_000) return;
            refusedAt = now;
            until = now + PAUSES[Math.min(times, PAUSES.length - 1)];
            times++;
        }

        /** One request was answered: the pause is over, unless another one of the same lookup has just been refused. */
        synchronized void answered(long now, boolean soon) {
            if (soon) slowUntil = Long.MIN_VALUE;
            if (times == 0 || now - refusedAt >= 5_000) again();
        }

        /** All that was needed came. */
        synchronized void again() {
            times = 0;
            until = Long.MIN_VALUE;
        }

        synchronized void late(long now) {
            slowUntil = now + SLOW_FOR;
        }

        synchronized boolean slow(long now) {
            return now < slowUntil;
        }
    }

    private static final Rest[] SHARED = {new Rest(), new Rest()};

    // ------------------------------------------------------------------ real network

    /** The connection each pool thread has open now, so that a request given up on can be cut off. */
    private static final java.util.Map<Thread, HttpURLConnection> OPEN = new java.util.concurrent.ConcurrentHashMap<>();

    /** HTTPS GET with a browser-like user agent; at most 1 MB is read. */
    static final Http NET = (url, timeoutMs) -> {
        Thread me = Thread.currentThread();
        if (me.isInterrupted()) throw new Cancelled();
        HttpURLConnection c = (HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
        OPEN.put(me, c);
        try {
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Trilingo");
            c.setRequestProperty("Accept", "application/json, */*");
            int st = c.getResponseCode();
            if (st != 200) throw new IOException("http " + st);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    if (me.isInterrupted()) throw new Cancelled();
                    total += n;
                    if (total > 1024 * 1024) throw new IOException("too big");
                    bo.write(buf, 0, n);
                }
                return bo.toString("UTF-8");
            }
        } finally {
            OPEN.remove(me, c);
            c.disconnect();
        }
    };
}
