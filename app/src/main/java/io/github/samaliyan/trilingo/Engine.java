package io.github.samaliyan.trilingo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/**
 * Translates one text into the two other languages. Pure Java (the network is behind {@link Http},
 * so the logic is unit-tested with recorded answers).
 *
 * Source language: forced by the user, or Persian script → Persian, or detected by Google.
 * For automatic Latin text the three requests (→fa, →en, →de) go out at the same time, so the answer
 * takes one round trip; the two that are needed are kept. If the chosen service fails, the other is tried.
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
     * A whole lookup, both services together, ends within this time: a lookup that fails no longer keeps
     * the spinner for up to a minute (9 s per request, up to three rounds).
     */
    static final int TOTAL = 15000;
    /** Of the total, the time kept for the backup service when the first one does not answer. */
    static final int BACKUP_MIN = 5000;

    private final Http http;
    /** The whole lookup's time and the backup's share (ms); changed only by tests. */
    int total = TOTAL, backupMin = BACKUP_MIN;
    // more threads than requests in one round: a request given up on (time is over) may still hold its
    // thread until its own timeout, and the next lookup does not wait for it
    private final ExecutorService pool = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "translate");
        t.setDaemon(true);          // never keeps the app process (or a test) alive
        return t;
    });

    Engine(Http http) {
        this.http = http;
    }

    /** Translates without the network (see {@link OnDevice}), when neither service answered. */
    interface Fallback {
        Lookup translate(String q, Lang src, long now) throws IOException;
    }

    /** Set on screens that show a lookup (not on background work that saves answers): null = none. */
    Fallback fallback;

    void shutdown() {
        pool.shutdownNow();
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
        long start = clock();
        // the first service has the time but what is kept for the second; the second has what is left
        long firstEnd = start + total - backupMin, end = start + total;
        IOException first;
        try {
            return service == Services.MYMEMORY ? myMemory(q, forced, now, firstEnd, wanted) : google(q, forced, now, firstEnd, wanted);
        } catch (IOException e) {
            if (e instanceof Cancelled || !wanted.getAsBoolean()) throw new Failure(false, false, true, e);
            first = e;
        }
        try {
            return service == Services.MYMEMORY ? google(q, forced, now, end, wanted) : myMemory(q, forced, now, end, wanted);
        } catch (IOException e) {
            if (e instanceof Cancelled || !wanted.getAsBoolean()) throw new Failure(false, false, true, e);
            Failure f = new Failure(isOffline(first) && isOffline(e), isUnreachable(first) && isUnreachable(e), false, first);
            f.addSuppressed(e);                 // the second service's reason too (see Failure.emptyAnswer)
            // neither service could be reached (not one that answered "nothing"): translated on the phone
            Fallback fb = fallback;
            if (fb != null && !f.emptyAnswer() && wanted.getAsBoolean()) {
                Lang src = forced != null ? forced : Text.persian(q) ? Lang.FA : Text.guessLatin(q);
                try {
                    if (src != null) return fb.translate(q, src, now);
                } catch (IOException | RuntimeException x) {
                    f.addSuppressed(x);
                }
            }
            throw f;
        }
    }

    /** A request given up on because its lookup is no longer wanted. */
    static final class Cancelled extends IOException {
        private static final long serialVersionUID = 1L;

        Cancelled() {
            super("no longer wanted");
        }
    }

    /** How long to wait for an answer that is due by {@code end} (a moment more than the request's own limit). */
    private static long patience(long end) {
        return Math.max(1, end - clock() + 250);
    }

    private static long clock() {
        return System.nanoTime() / 1_000_000L;
    }

    /** The time left until {@code end} for one request (never more than {@link #TIMEOUT}); throws when none. */
    private static int left(long end) throws IOException {
        long l = end - clock();
        if (l <= 0) throw new java.net.SocketTimeoutException("no answer in time");
        return (int) Math.min(TIMEOUT, Math.max(500, l));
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
     * with its own certificate, or cuts the handshake), or no answer in time. A service that answered with
     * an error (429, a broken answer) was reached.
     */
    static boolean isUnreachable(Throwable e) {
        for (int guard = 0; e != null && guard < 8; guard++, e = e.getCause()) {
            if (isOffline(e) || e instanceof javax.net.ssl.SSLException
                    || e instanceof java.net.SocketTimeoutException) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ Google

    private Lookup google(String q, Lang forced, long now, long end, BooleanSupplier wanted) throws IOException {
        Lang src = forced != null ? forced : Text.persian(q) ? Lang.FA : null;
        if (src != null) {
            Lang[] t = src.targets();
            List<Services.Answer> a = all(end, wanted, gReq(q, src.code, t[0], end), gReq(q, src.code, t[1], end));
            return verb(defined(make(q, src, a.get(0).result, a.get(1).result, Services.GOOGLE, now, spell(a), base(a)), a),
                    end, wanted);
        }
        // Automatic Latin text: ask for all three at once and keep what fits the detected language.
        // The Persian answer is always needed (it says the language); of the English and German answers only
        // the one that is not the detected language is: a failure of the other one does not cost the answer.
        IOException[] failed = new IOException[3];
        List<Services.Answer> a = some(end, wanted, failed, gReq(q, "auto", Lang.FA, end), gReq(q, "auto", Lang.EN, end), gReq(q, "auto", Lang.DE, end));
        if (a.get(0) == null) throw failed[0];
        Lang det = Lang.of(a.get(0).detected);
        if (det == null || det == Lang.FA) {
            // Detected as another language (e.g. Dutch for a short German word): prefer English or German
            // from Google's candidate list, else guess, then translate again from that language.
            for (String c : a.get(0).detectedCandidates) {
                Lang l = Lang.of(c);
                if (l == Lang.EN || l == Lang.DE) {
                    det = l;
                    break;
                }
            }
            if (det == null || det == Lang.FA) det = Text.guessLatin(q);
            Lang[] t = det.targets();
            List<Services.Answer> b = all(end, wanted, gReq(q, det.code, t[0], end), gReq(q, det.code, t[1], end));
            return verb(defined(make(meant(q, det), det, b.get(0).result, b.get(1).result, Services.GOOGLE, now, spell(b), base(b)), b),
                    end, wanted);
        }
        Services.Answer fa = a.get(0), other = det == Lang.EN ? a.get(2) : a.get(1);
        if (other == null) throw failed[det == Lang.EN ? 2 : 1];
        Lang[] t = det.targets();
        Services.Answer r0 = t[0] == Lang.FA ? fa : other, r1 = t[1] == Lang.FA ? fa : other;
        return verb(defined(make(meant(q, det), det, r0.result, r1.result, Services.GOOGLE, now, spell(a), base(a)), a), end, wanted);
    }

    /**
     * A verb the service answered in Persian with no verb (zischen → هیس): one more request, the English verb
     * with "to" into Persian, for the Persian verb (see {@link Polish#verbQuery}). Without an answer in time the
     * lookup stays as it was.
     */
    private Lookup verb(Lookup l, long end, BooleanSupplier wanted) throws IOException {
        Polish p = polish;
        // (a pair of the word's own dictionary entry is not asked about again)
        if (p != null && p.settled(l)) return l;
        l = noun(l, end, wanted);
        String vq = p == null ? null : p.verbQuery(l);
        if (vq == null) return l;
        try {
            List<Services.Answer> a = all(end, wanted, gReq(vq, "en", Lang.FA, end));
            return p.withPersianVerb(l, a.get(0).result);
        } catch (Cancelled e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            if (!wanted.getAsBoolean()) throw new Cancelled();
            return l;
        }
    }

    /**
     * A German noun the service answered in Persian with a verb (Husten → سرفه کردن): one more request, the
     * English noun into Persian (see {@link Polish#nounQuery}). Without an answer in time the lookup stays.
     */
    private Lookup noun(Lookup l, long end, BooleanSupplier wanted) throws IOException {
        Polish p = polish;
        // an adjective taken for its umlaut twin (toten → töten · کشتن): the adjective (tot) into English and Persian
        String uq = p == null ? null : p.umlautAdjectiveQuery(l);
        if (uq != null) {
            try {
                List<Services.Answer> a = all(end, wanted, gReq(uq, "de", Lang.EN, end), gReq(uq, "de", Lang.FA, end));
                return p.withAdjectiveBase(l, uq, a.get(0).result, a.get(1).result);
            } catch (Cancelled e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                if (!wanted.getAsBoolean()) throw new Cancelled();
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
                Lookup.Result ans = all(end, wanted, gReq(eq, "de", Lang.FA, end)).get(0).result;
                return p.withPersianNounOfGerman(l, ans);
            } catch (Cancelled e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                if (!wanted.getAsBoolean()) throw new Cancelled();
                return l;
            }
        }
        if (nq == null && sq == null && lq == null && iq == null && aq == null && dq == null) return l;
        try {
            String ask = nq != null ? nq : sq != null ? sq : lq != null ? lq : iq != null ? iq : aq != null ? aq : dq;
            List<Services.Answer> a = all(end, wanted, gReq(ask, aq != null || dq != null ? "de" : "en", Lang.FA, end));
            Lookup.Result ans = a.get(0).result;
            if (dq != null) {
                // the same question into English: an answer through another English word (die Sehenswürdigkeit →
                // the sight → دید, where Sehenswürdigkeit went as attraction → جاذبه) tells nothing
                Lookup.Result en = l.result(Lang.EN);
                Lookup.Result ansEn = all(end, wanted, gReq(dq, "de", Lang.EN, end)).get(0).result;
                if (en == null || !p.sameEnglish(en.text, ansEn.text)) return l;
                Lookup r = p.withPersianArticle(l, ans);
                return r != l ? r : back(l, end, wanted);
            }
            return nq != null ? p.withPersianNoun(l, ans) : sq != null ? p.withPersianSingular(l, ans)
                    : lq != null ? p.withPersianWord(l, ans) : iq != null ? p.withPersianIdiom(l, ans)
                    : p.withPersianAdjective(l, ans);
        } catch (Cancelled e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            if (!wanted.getAsBoolean()) throw new Cancelled();
            return l;
        }
    }

    /**
     * The article did not help (das Lineal → حاکم again): Google's dictionary of the English word into Persian and
     * into German, to tell which Persian noun is this German noun's (see {@link Polish#withPersianSense}). Two
     * requests; the lookup stays without answers in time.
     */
    private Lookup back(Lookup l, long end, BooleanSupplier wanted) throws IOException {
        Lookup.Result en = l.result(Lang.EN);
        if (en == null) return l;
        String w = Text.clean(en.text);
        List<Services.Answer> a = all(end, wanted, gReq(w, "en", Lang.FA, end), gReq(w, "en", Lang.DE, end));
        return polish.withPersianSense(l, a.get(0), a.get(1));
    }

    private Callable<Services.Answer> gReq(String q, String sl, Lang tl, long end) {
        return () -> Services.parseGoogle(http.get(Services.googleUrl(q, sl, tl), left(end)), tl);
    }

    // ------------------------------------------------------------------ MyMemory

    private Lookup myMemory(String q, Lang forced, long now, long end, BooleanSupplier wanted) throws IOException {
        Lang src = forced != null ? forced : Text.persian(q) ? Lang.FA : Text.guessLatin(q);
        Lang[] t = src.targets();
        List<Services.Answer> a = all(end, wanted, mReq(q, src, t[0], end), mReq(q, src, t[1], end));
        return make(forced == null ? meant(q, src) : q, src, a.get(0).result, a.get(1).result, Services.MYMEMORY, now, "", "");
    }

    private Callable<Services.Answer> mReq(String q, Lang sl, Lang tl, long end) {
        return () -> Services.parseMyMemory(http.get(Services.myMemoryUrl(q, sl, tl), left(end)), tl);
    }

    // ------------------------------------------------------------------ helpers

    /** Tidies answers with the built-in dictionaries ({@link Polish}); set once they are loaded. */
    static volatile Polish polish;

    private static Lookup make(String q, Lang src, Lookup.Result a, Lookup.Result b, int service, long now, String spell, String base) {
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(a);
        rs.add(b);
        Lookup l = new Lookup(q, src, rs, Services.NAMES[service], now, spell, base);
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

    /**
     * One request of a lookup, run on the pool. It does not start when its lookup is no longer wanted, and
     * {@link #abort} cuts off its connection when it is under way (an interrupt alone does not stop a
     * connection that waits for an answer).
     */
    private static final class Task implements Callable<Services.Answer> {
        private final Callable<Services.Answer> call;
        private final BooleanSupplier wanted;
        private Thread runner;                  // guarded by this
        private volatile boolean aborted;

        Task(Callable<Services.Answer> call, BooleanSupplier wanted) {
            this.call = call;
            this.wanted = wanted;
        }

        @Override public Services.Answer call() throws Exception {
            synchronized (this) {
                if (aborted || !wanted.getAsBoolean()) throw new Cancelled();
                runner = Thread.currentThread();
            }
            try {
                return call.call();
            } catch (IOException e) {
                if (aborted) throw new Cancelled();         // the connection was cut off on purpose
                throw e;
            } finally {
                synchronized (this) {
                    runner = null;
                }
            }
        }

        /** Gives the request up: it never starts, or its connection is closed. */
        synchronized void abort() {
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
    }

    private List<Future<Services.Answer>> submit(List<Task> tasks, BooleanSupplier wanted, List<Callable<Services.Answer>> calls) throws IOException {
        List<Future<Services.Answer>> fs = new ArrayList<>();
        try {
            for (Callable<Services.Answer> c : calls) {
                Task t = new Task(c, wanted);
                tasks.add(t);
                fs.add(pool.submit(t));
            }
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // the screen was closed while a lookup was still on its way: no answer, no crash
            cancel(fs, tasks);
            throw new IOException("closed", e);
        }
        return fs;
    }

    private static void cancel(List<Future<Services.Answer>> fs, List<Task> tasks) {
        for (Task t : tasks) t.abort();
        for (Future<Services.Answer> f : fs) f.cancel(true);
    }

    /** How often a waiting lookup asks whether it is still wanted (ms). */
    private static final long POLL_MS = 50;

    /**
     * Waits for one answer until {@code end}, asking {@code wanted} in between; a lookup no longer wanted
     * gives up all its requests at once.
     */
    private static Services.Answer await(Future<Services.Answer> f, long end, BooleanSupplier wanted,
                                         List<Future<Services.Answer>> fs, List<Task> tasks)
            throws java.util.concurrent.TimeoutException, ExecutionException, InterruptedException, Cancelled {
        long until = clock() + patience(end);
        while (true) {
            if (!wanted.getAsBoolean()) {
                cancel(fs, tasks);
                throw new Cancelled();
            }
            long wait = until - clock();
            if (wait <= 0) throw new java.util.concurrent.TimeoutException();
            try {
                return f.get(Math.min(wait, POLL_MS), java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                // not yet: ask again whether the lookup is still wanted
            }
        }
    }

    /**
     * Runs the calls at once; a call that fails gives null in the list and its error in {@code failed} (same
     * place). Closing the screen, an interruption or a lookup no longer wanted still fails the whole lookup.
     */
    @SafeVarargs
    private final List<Services.Answer> some(long end, BooleanSupplier wanted, IOException[] failed, Callable<Services.Answer>... calls) throws IOException {
        List<Task> tasks = new ArrayList<>();
        List<Callable<Services.Answer>> list = new ArrayList<>();
        for (Callable<Services.Answer> c : calls) list.add(c);
        List<Future<Services.Answer>> fs = submit(tasks, wanted, list);
        List<Services.Answer> out = new ArrayList<>();
        for (int i = 0; i < fs.size(); i++) {
            try {
                out.add(await(fs.get(i), end, wanted, fs, tasks));
            } catch (java.util.concurrent.TimeoutException e) {
                tasks.get(i).abort();
                fs.get(i).cancel(true);
                failed[i] = new java.net.SocketTimeoutException("no answer in time");
                out.add(null);
            } catch (ExecutionException | java.util.concurrent.CancellationException e) {
                if (!wanted.getAsBoolean()) {
                    cancel(fs, tasks);
                    throw new Cancelled();
                }
                Throwable c = e instanceof ExecutionException ? e.getCause() : e;
                failed[i] = c instanceof IOException ? (IOException) c : new IOException(c);
                out.add(null);
            } catch (InterruptedException e) {
                cancel(fs, tasks);
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            }
        }
        return out;
    }

    @SafeVarargs
    private final List<Services.Answer> all(long end, BooleanSupplier wanted, Callable<Services.Answer>... calls) throws IOException {
        List<Task> tasks = new ArrayList<>();
        List<Callable<Services.Answer>> list = new ArrayList<>();
        for (Callable<Services.Answer> c : calls) list.add(c);
        List<Future<Services.Answer>> fs = submit(tasks, wanted, list);
        List<Services.Answer> out = new ArrayList<>();
        try {
            for (Future<Services.Answer> f : fs) out.add(await(f, end, wanted, fs, tasks));
        } catch (java.util.concurrent.TimeoutException e) {
            cancel(fs, tasks);
            throw new java.net.SocketTimeoutException("no answer in time");
        } catch (ExecutionException | java.util.concurrent.CancellationException e) {
            cancel(fs, tasks);
            if (!wanted.getAsBoolean()) throw new Cancelled();
            Throwable c = e instanceof ExecutionException ? e.getCause() : e;
            if (c instanceof IOException) throw (IOException) c;
            throw new IOException(c);
        } catch (InterruptedException e) {
            cancel(fs, tasks);
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
        return out;
    }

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
