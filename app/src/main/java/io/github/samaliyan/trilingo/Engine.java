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

        Failure(boolean offline, Throwable cause) {
            super(offline ? "offline" : "service", cause);
            this.offline = offline;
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

    void shutdown() {
        pool.shutdownNow();
    }

    /**
     * @param q       cleaned text
     * @param forced  source language chosen by the user, or null for automatic
     * @param service preferred service ({@link Services#GOOGLE} or {@link Services#MYMEMORY})
     */
    Lookup translate(String q, Lang forced, int service, long now) throws Failure {
        long start = clock();
        // the first service has the time but what is kept for the second; the second has what is left
        long firstEnd = start + total - backupMin, end = start + total;
        IOException first;
        try {
            return service == Services.MYMEMORY ? myMemory(q, forced, now, firstEnd) : google(q, forced, now, firstEnd);
        } catch (IOException e) {
            first = e;
        }
        try {
            return service == Services.MYMEMORY ? google(q, forced, now, end) : myMemory(q, forced, now, end);
        } catch (IOException e) {
            Failure f = new Failure(isOffline(first) && isOffline(e), first);
            f.addSuppressed(e);                 // the second service's reason too (see Failure.emptyAnswer)
            throw f;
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

    private static boolean isOffline(Throwable e) {
        while (e != null) {
            if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException
                    || e instanceof java.net.NoRouteToHostException) return true;
            e = e.getCause();
        }
        return false;
    }

    // ------------------------------------------------------------------ Google

    private Lookup google(String q, Lang forced, long now, long end) throws IOException {
        Lang src = forced != null ? forced : Text.hasPersian(q) ? Lang.FA : null;
        if (src != null) {
            Lang[] t = src.targets();
            List<Services.Answer> a = all(end, gReq(q, src.code, t[0], end), gReq(q, src.code, t[1], end));
            return make(q, src, a.get(0).result, a.get(1).result, Services.GOOGLE, now, spell(a), base(a));
        }
        // Automatic Latin text: ask for all three at once and keep what fits the detected language.
        // The Persian answer is always needed (it says the language); of the English and German answers only
        // the one that is not the detected language is: a failure of the other one does not cost the answer.
        IOException[] failed = new IOException[3];
        List<Services.Answer> a = some(end, failed, gReq(q, "auto", Lang.FA, end), gReq(q, "auto", Lang.EN, end), gReq(q, "auto", Lang.DE, end));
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
            List<Services.Answer> b = all(end, gReq(q, det.code, t[0], end), gReq(q, det.code, t[1], end));
            return make(q, det, b.get(0).result, b.get(1).result, Services.GOOGLE, now, spell(b), base(b));
        }
        Services.Answer fa = a.get(0), other = det == Lang.EN ? a.get(2) : a.get(1);
        if (other == null) throw failed[det == Lang.EN ? 2 : 1];
        Lang[] t = det.targets();
        Services.Answer r0 = t[0] == Lang.FA ? fa : other, r1 = t[1] == Lang.FA ? fa : other;
        return make(q, det, r0.result, r1.result, Services.GOOGLE, now, spell(a), base(a));
    }

    private Callable<Services.Answer> gReq(String q, String sl, Lang tl, long end) {
        return () -> Services.parseGoogle(http.get(Services.googleUrl(q, sl, tl), left(end)), tl);
    }

    // ------------------------------------------------------------------ MyMemory

    private Lookup myMemory(String q, Lang forced, long now, long end) throws IOException {
        Lang src = forced != null ? forced : Text.hasPersian(q) ? Lang.FA : Text.guessLatin(q);
        Lang[] t = src.targets();
        List<Services.Answer> a = all(end, mReq(q, src, t[0], end), mReq(q, src, t[1], end));
        return make(q, src, a.get(0).result, a.get(1).result, Services.MYMEMORY, now, "", "");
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

    /** The first dictionary form any of the answers gives. */
    private static String base(List<Services.Answer> answers) {
        for (Services.Answer x : answers) if (x != null && !x.baseForm.isEmpty()) return x.baseForm;
        return "";
    }

    /** The first correction any of the answers gives. */
    private static String spell(List<Services.Answer> answers) {
        for (Services.Answer x : answers) if (x != null && !x.suggestion.isEmpty()) return x.suggestion;
        return "";
    }

    /**
     * Runs the calls at once; a call that fails gives null in the list and its error in {@code failed} (same
     * place). Closing the screen or an interruption still fails the whole lookup.
     */
    @SafeVarargs
    private final List<Services.Answer> some(long end, IOException[] failed, Callable<Services.Answer>... calls) throws IOException {
        List<Future<Services.Answer>> fs = new ArrayList<>();
        try {
            for (Callable<Services.Answer> c : calls) fs.add(pool.submit(c));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            for (Future<Services.Answer> f : fs) f.cancel(true);
            throw new IOException("closed", e);
        }
        List<Services.Answer> out = new ArrayList<>();
        for (int i = 0; i < fs.size(); i++) {
            try {
                out.add(fs.get(i).get(patience(end), java.util.concurrent.TimeUnit.MILLISECONDS));
            } catch (java.util.concurrent.TimeoutException e) {
                fs.get(i).cancel(true);
                failed[i] = new java.net.SocketTimeoutException("no answer in time");
                out.add(null);
            } catch (ExecutionException e) {
                Throwable c = e.getCause();
                failed[i] = c instanceof IOException ? (IOException) c : new IOException(c);
                out.add(null);
            } catch (InterruptedException e) {
                for (Future<Services.Answer> f : fs) f.cancel(true);
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            } catch (java.util.concurrent.CancellationException e) {
                failed[i] = new IOException("cancelled", e);
                out.add(null);
            }
        }
        return out;
    }

    @SafeVarargs
    private final List<Services.Answer> all(long end, Callable<Services.Answer>... calls) throws IOException {
        List<Future<Services.Answer>> fs = new ArrayList<>();
        try {
            for (Callable<Services.Answer> c : calls) fs.add(pool.submit(c));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // the screen was closed while a lookup was still on its way: no answer, no crash
            for (Future<Services.Answer> f : fs) f.cancel(true);
            throw new IOException("closed", e);
        }
        List<Services.Answer> out = new ArrayList<>();
        try {
            for (Future<Services.Answer> f : fs) out.add(f.get(patience(end), java.util.concurrent.TimeUnit.MILLISECONDS));
        } catch (java.util.concurrent.TimeoutException e) {
            for (Future<Services.Answer> f : fs) f.cancel(true);
            throw new java.net.SocketTimeoutException("no answer in time");
        } catch (ExecutionException e) {
            for (Future<Services.Answer> f : fs) f.cancel(true);
            Throwable c = e.getCause();
            if (c instanceof IOException) throw (IOException) c;
            throw new IOException(c);
        } catch (InterruptedException e) {
            for (Future<Services.Answer> f : fs) f.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            throw new IOException("closed", e);
        }
        return out;
    }

    // ------------------------------------------------------------------ real network

    /** HTTPS GET with a browser-like user agent; at most 1 MB is read. */
    static final Http NET = (url, timeoutMs) -> {
        HttpURLConnection c = (HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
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
                    total += n;
                    if (total > 1024 * 1024) throw new IOException("too big");
                    bo.write(buf, 0, n);
                }
                return bo.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    };
}
