package io.github.samaliyan.trilingo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Live lookup audit: looks words up through the app's own pure-Java pipeline (Resolver, the built-in
 * dictionary, Engine with Google Translate, Polish, MeaningSource, the picture choice) the way MainActivity does,
 * and writes one JSON line per word with what the app would show and automatic flags ({@link AuditFlags}).
 *
 * Network: every request goes through {@link Web}: about one request a second per service, a "too many
 * requests" answer (429, Google's "Sorry" page) pauses that service 30 s and the request is tried once more,
 * and after 5 such blocks the run stops and keeps what it has. Pictures are never downloaded.
 *
 * Usage: java ... LookupAudit --words FILE --out DIR [--assets DIR] [--fake FIXTURES_DIR] [--interval-ms 1000]
 *        [--max-minutes 50] [--pictures dry|search] [--no-meaning] [--limit N] [--learning de|en|none]
 *        or: java ... LookupAudit --reflag RUN/lookups.jsonl --out DIR   (a run's flags again, as the checks are now)
 */
final class LookupAudit {
    // ================================================================== the app's data (as Lexicon.load)

    /** The built-in lists, read from the asset folder exactly as Lexicon.load reads them on the phone. */
    static final class Data {
        Words en, de, fa;
        Nouns nouns;
        Phrasal phrasal;
        Dict enDict, deDict;
        Resolver resolver;

        Words words(Lang l) {
            return l == Lang.EN ? en : l == Lang.DE ? de : fa;
        }

        Dict dict(Lang l) {
            return l == Lang.EN ? enDict : l == Lang.DE ? deDict : null;
        }

        /** The lists {@link WordCheck} asks, as the app's Lexicon holds them. */
        final WordCheck.Lists lists = new WordCheck.Lists() {
            @Override public Words words(Lang l) {
                return Data.this.words(l);
            }

            @Override public Nouns nouns() {
                return nouns;
            }

            @Override public Dict dict(Lang l) {
                return Data.this.dict(l);
            }

            @Override public Resolver resolver() {
                return resolver;
            }
        };
    }

    static Data load(Path assets) throws IOException {
        Data d = new Data();
        d.en = Words.read(Lang.EN, open(assets, "words_en.txt"));
        d.de = Words.read(Lang.DE, open(assets, "words_de.txt"));
        d.fa = Words.read(Lang.FA, open(assets, "words_fa.txt"));
        d.phrasal = Phrasal.read(open(assets, "phrasal_en.txt"));
        d.nouns = Nouns.read(open(assets, "de_nouns.txt"));
        Topics.set(Topics.read(open(assets, "topics.txt")));
        d.enDict = Dict.read(Lang.EN, open(assets, "dict_en.txt"));
        d.deDict = Dict.read(Lang.DE, open(assets, "dict_de.txt"));
        d.resolver = new Resolver(d.en, d.de, d.nouns, d.enDict, d.deDict);
        Polish.persianWords = d.fa;
        Engine.polish = new Polish(d.enDict, d.deDict, d.en, d.de, d.nouns);
        return d;
    }

    private static InputStream open(Path dir, String name) throws IOException {
        return Files.newInputStream(dir.resolve(name));
    }

    // ================================================================== network

    /** One HTTP answer, before it is judged. */
    static final class Reply {
        final int code;
        final String body, finalUrl;

        Reply(int code, String body, String finalUrl) {
            this.code = code;
            this.body = body == null ? "" : body;
            this.finalUrl = finalUrl == null ? "" : finalUrl;
        }
    }

    interface Transport {
        Reply fetch(String url, int timeoutMs, String userAgent) throws IOException;
    }

    /** The run was stopped (too many blocks): no request is made any more. */
    static final class Aborted extends IOException {
        private static final long serialVersionUID = 1L;

        Aborted() {
            super("audit stopped: the service blocked too often");
        }
    }

    /** Real HTTPS GET; at most 2 MB is read. Never used for picture files. */
    static final Transport HTTP = (url, timeoutMs, ua) -> {
        HttpURLConnection c = (HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
        try {
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("User-Agent", ua);
            c.setRequestProperty("Accept", "application/json, */*");
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = "";
            if (in != null) {
                try (InputStream i = in) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n, total = 0;
                    while ((n = i.read(buf)) > 0) {
                        total += n;
                        if (total > 2 * 1024 * 1024) throw new IOException("too big");
                        bo.write(buf, 0, n);
                    }
                    body = new String(bo.toByteArray(), StandardCharsets.UTF_8);
                }
            }
            return new Reply(code, body, c.getURL().toString());
        } finally {
            c.disconnect();
        }
    };

    /**
     * The audit's network: rate-limited per service, pauses and retries once on a block, stops for good after
     * {@code maxBlocks} blocks. Gives the app both of its network interfaces (Engine.Http and MeaningSource.Fetch).
     */
    static final class Web implements Engine.Http, MeaningSource.Fetch {
        final Transport transport;
        long intervalMs = 1000, pauseMs = 30_000;
        int maxBlocks = 5;
        private final Map<String, Long> next = new HashMap<>(), pausedUntil = new HashMap<>();
        private final Map<String, Integer> counts = new HashMap<>();
        private int blocks;
        private volatile boolean aborted;
        final List<String> blockLog = new ArrayList<>();
        /** Why Google's requests for a text failed (by the text asked): a backup answer says why it was needed. */
        private final Map<String, List<String>> googleErrors = new HashMap<>();
        PrintStream log = System.err;
        /** Each Google request and the start of its answer (google.log beside lookups.jsonl), to see why a word came out as it did. */
        PrintStream googleLog;

        synchronized List<String> googleErrors(String text) {
            return new ArrayList<>(googleErrors.getOrDefault(text, new ArrayList<>()));
        }

        private synchronized void noteGoogle(String url, String what) {
            String q = params(url).get("q");
            if (q != null) googleErrors.computeIfAbsent(q, k -> new ArrayList<>()).add(params(url).get("sl") + ">" + params(url).get("tl") + ": " + what);
        }

        Web(Transport transport) {
            this.transport = transport;
        }

        static final String UA_APP = "Mozilla/5.0 (Linux; Android 14) Trilingo";
        static final String UA_AUDIT = "Trilingo-audit/1.0 (https://github.com/samaliyan/Trilingo)";

        /** The service a URL belongs to (each has its own pace). */
        static String group(String url) {
            String h = host(url);
            if (h.endsWith("googleapis.com") || h.endsWith("google.com")) return "google";
            if (h.endsWith("mymemory.translated.net")) return "mymemory";
            if (h.endsWith("wiktionary.org") || h.endsWith("wikipedia.org")) return "wikimedia";
            if (h.endsWith("dictionaryapi.dev")) return "dictionaryapi";
            if (h.endsWith("arasaac.org")) return "arasaac";
            if (h.endsWith("pixabay.com")) return "pixabay";
            return h;
        }

        static String host(String url) {
            try {
                String h = java.net.URI.create(url).getHost();
                return h == null ? "" : h.toLowerCase(Locale.ROOT);
            } catch (IllegalArgumentException e) {
                return "";
            }
        }

        boolean aborted() {
            return aborted;
        }

        synchronized int blocks() {
            return blocks;
        }

        synchronized Map<String, Integer> counts() {
            return new HashMap<>(counts);
        }

        /** Engine's interface: errors as Engine.NET words them ("http 429"). */
        @Override public String get(String url, int timeoutMs) throws IOException {
            return request(url, timeoutMs, false);
        }

        /** MeaningSource's interface: "" for a missing page, errors as "HTTP 429" (see MeaningSource.temporary). */
        @Override public String get(String url) throws IOException {
            return request(url, 15_000, true);
        }

        String request(String url, int timeoutMs, boolean meaning) throws IOException {
            if (pictureFile(url)) throw new IOException("picture files are never downloaded by the audit");
            String g = group(url);
            String ua = g.equals("google") ? UA_APP : UA_AUDIT;
            for (int attempt = 0; ; attempt++) {
                if (aborted) throw new Aborted();
                waitTurn(g);
                if (aborted) throw new Aborted();
                Reply r;
                try {
                    r = transport.fetch(url, Math.max(timeoutMs, 3000), ua);
                } catch (IOException | RuntimeException e) {
                    if (g.equals("google")) noteGoogle(url, e.toString());
                    throw e;
                } finally {
                    synchronized (this) {
                        counts.merge(g, 1, Integer::sum);
                    }
                }
                if (blocked(r)) {
                    noteBlock(g, r);
                    if (aborted) throw new Aborted();
                    if (attempt == 0) continue;                      // once more, after the pause
                    throw new IOException(meaning ? "HTTP 429" : "http 429");
                }
                if (r.code == 404 && meaning) return "";
                if (r.code / 100 != 2) {
                    if (g.equals("google")) noteGoogle(url, "http " + r.code);
                    throw new IOException((meaning ? "HTTP " : "http ") + r.code);
                }
                if (g.equals("google")) {
                    try {
                        Services.parseGoogle(r.body, Lang.EN);
                    } catch (IOException | RuntimeException e) {
                        noteGoogle(url, "answer not read: " + e + " — " + (r.body.length() > 200 ? r.body.substring(0, 200) : r.body));
                    }
                    if (googleLog != null) synchronized (this) {
                        Map<String, String> pm = params(url);
                        googleLog.println(pm.get("sl") + ">" + pm.get("tl") + "\t" + String.valueOf(pm.get("q")).replace("\n", " / ") + "\t"
                                + (r.body.length() > 1500 ? r.body.substring(0, 1500) : r.body).replace('\n', ' '));
                    }
                }
                return r.body;
            }
        }

        /** Too many requests: 429, Google's 503, or the "Sorry" page Google sends to automated traffic. */
        static boolean blocked(Reply r) {
            if (r.code == 429) return true;
            if (r.finalUrl.contains("/sorry/")) return true;
            String b = r.body.length() > 4000 ? r.body.substring(0, 4000) : r.body;
            boolean html = b.trim().startsWith("<");
            if (html && (b.contains("<title>Sorry") || b.contains("/sorry/index") || b.contains("unusual traffic"))) return true;
            return r.code == 503 && group(r.finalUrl.isEmpty() ? "" : r.finalUrl).equals("google");
        }

        private static boolean pictureFile(String url) {
            String h = host(url);
            // a stock photo search (pixabay.com/api/, api.unsplash.com) is an answer in JSON, not a picture file
            boolean search = h.endsWith("pixabay.com") && url.contains("/api/") || h.equals("api.unsplash.com");
            return h.equals("static.arasaac.org") || h.equals("upload.wikimedia.org") || h.equals("commons.wikimedia.org")
                    || !search && (h.endsWith("pixabay.com") || h.endsWith("unsplash.com"));
        }

        /** Waits for this service's next free slot (one per interval), and past a pause after a block. */
        private void waitTurn(String g) throws IOException {
            while (true) {
                long now = System.currentTimeMillis(), at;
                synchronized (this) {
                    long p = pausedUntil.getOrDefault(g, 0L);
                    at = Math.max(Math.max(now, next.getOrDefault(g, 0L)), p);
                    if (at <= now) {
                        next.put(g, now + intervalMs);
                        return;
                    }
                }
                try {
                    Thread.sleep(Math.min(at - now, 1000));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("interrupted", e);
                }
                if (aborted) throw new Aborted();
            }
        }

        /** A block: counted once per pause (several requests under way are blocked together). */
        private synchronized void noteBlock(String g, Reply r) {
            long now = System.currentTimeMillis();
            if (now < pausedUntil.getOrDefault(g, 0L)) return;
            blocks++;
            pausedUntil.put(g, now + pauseMs);
            String what = g + " blocked (" + (r.code == 429 ? "429" : r.finalUrl.contains("/sorry/") ? "Sorry page" : "http " + r.code)
                    + "), block " + blocks + " of " + maxBlocks;
            blockLog.add(what);
            if (log != null) log.println("  !! " + what + (blocks >= maxBlocks ? ": stopping" : ": pausing " + pauseMs / 1000 + " s"));
            if (blocks >= maxBlocks) aborted = true;
        }
    }

    // ================================================================== fake network (local check, tests)

    /**
     * Answers from saved files (tests/fixtures) and made-up Google answers from the built-in dictionaries, so the
     * whole run can be checked without the internet. "BLOCKME" in a request gives 429.
     */
    static final class FakeTransport implements Transport {
        final Path dir;
        final Data d;
        int calls;

        FakeTransport(Path dir, Data d) {
            this.dir = dir;
            this.d = d;
        }

        @Override public synchronized Reply fetch(String url, int timeoutMs, String ua) throws IOException {
            calls++;
            if (url.contains("BLOCKME")) return new Reply(429, "<html><title>Sorry...</title></html>", url);
            String h = Web.host(url);
            Map<String, String> q = params(url);
            if (h.endsWith("googleapis.com")) return new Reply(200, google(q.get("q"), q.get("sl"), Lang.of(q.get("tl"))), url);
            if (h.endsWith("mymemory.translated.net")) return new Reply(500, "", url);
            if (h.endsWith("arasaac.org")) return new Reply(200, "[]", url);
            String file = null;
            if (h.endsWith("wiktionary.org")) file = h.substring(0, 2) + "wkt_" + q.get("page") + ".json";
            else if (h.endsWith("dictionaryapi.dev")) file = "dictapi_" + decode(url.substring(url.lastIndexOf('/') + 1)).replace(' ', '_') + ".json";
            else if (h.endsWith("wikipedia.org")) file = "wp_" + h.substring(0, 2) + "_" + decode(url.substring(url.lastIndexOf('/') + 1)) + ".json";
            try {
                if (file != null && Files.exists(dir.resolve(file)))
                    return new Reply(200, new String(Files.readAllBytes(dir.resolve(file)), StandardCharsets.UTF_8), url);
            } catch (java.nio.file.InvalidPathException e) {
                // a file name the system cannot write (no UTF-8 locale): no saved answer
            }
            return new Reply(404, "", url);
        }

        /** A Google-like answer: the dictionary's first word and its meanings by kind, or the text itself. */
        private String google(String text, String sl, Lang tl) {
            Lang src = Lang.of(sl);
            if (src == null) src = Text.hasPersian(text) ? Lang.FA : d.resolver.guess(text);
            if (src == null) src = d.deDict.has(text) ? Lang.DE : Lang.EN;
            Lookup l = Dict.choose(text, src, true, 0, d.enDict, d.deDict, d.en, d.de);
            Lookup.Result r = l == null ? null : l.result(tl);
            StringBuilder b = new StringBuilder("{\"sentences\":[{\"trans\":").append(Json.quote(r == null ? text : r.text))
                    .append(",\"orig\":").append(Json.quote(text)).append("}]");
            if (r != null && !r.senses.isEmpty()) {
                b.append(",\"dict\":[");
                for (int i = 0; i < r.senses.size(); i++) {
                    Lookup.Sense s = r.senses.get(i);
                    if (i > 0) b.append(',');
                    b.append("{\"pos\":").append(Json.quote(s.pos)).append(",\"terms\":[");
                    for (int k = 0; k < s.terms.size(); k++) b.append(k > 0 ? "," : "").append(Json.quote(s.terms.get(k)));
                    b.append("]}");
                }
                b.append(']');
            }
            String code = (l != null ? l.source : src).code;
            return b.append(",\"src\":\"").append(code).append("\",\"ld_result\":{\"srclangs\":[\"").append(code).append("\"]}}").toString();
        }
    }

    static Map<String, String> params(String url) {
        Map<String, String> out = new HashMap<>();
        int qm = url.indexOf('?');
        if (qm < 0) return out;
        for (String kv : url.substring(qm + 1).split("&")) {
            int eq = kv.indexOf('=');
            if (eq > 0) out.put(kv.substring(0, eq), decode(kv.substring(eq + 1)));
        }
        return out;
    }

    static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }

    // ================================================================== one word, as LookupFlow.lookup does it

    /** What happened for one word. */
    static final class Record {
        String line = "", typed = "";
        Lang forced;
        Resolver.Prepared prep;
        String query = "";
        Lang source;
        String sourceBy = "";
        Lookup instant, service, shown;
        boolean instantReplaced, correctedWord;
        /** Google explains the typed word in its dictionary. */
        boolean defined;
        /** A word nothing knows, not translated: the words offered instead (null: a word that is translated). */
        List<String> unknown;
        String failure = "";
        /** Why Google failed, when the backup service answered. */
        List<String> googleErrors = new ArrayList<>();
        List<String> bases = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        String shownKind = "";
        List<String> senseOptions = new ArrayList<>();
        Dict.Entry dict;
        Meaning meaning;
        String meaningError = "";
        Picture picture;
        final List<String> errors = new ArrayList<>();
        List<AuditFlags.Flag> flags = new ArrayList<>();
        long ms;
    }

    /** The picture the app would show (or the searches it would make): never downloaded. */
    static final class Picture {
        String mode = "", image = "", source = "", caption = "", keyword = "", keywordFrom = "";
        final List<String> queries = new ArrayList<>();
    }

    final Data d;
    final Engine engine;
    final Web web;
    boolean meanings = true;
    /** After this time (ms since 1970) no meaning card is loaded any more, so a late run still ends in time. */
    volatile long meaningsUntil = Long.MAX_VALUE;
    /** "dry": picture searches are listed, not made; "search": the searches (JSON only) are made. */
    String pictures = "dry";

    LookupAudit(Data d, Web web) {
        this.d = d;
        this.web = web;
        engine = new Engine(web);
        // the rate limit and a pause after a block take longer than a phone's 15 s per lookup
        engine.total = 240_000;
        engine.backupMin = 60_000;
    }

    /** One line of the word list: "word" (automatic) or "de:word" / "en:word" / "fa:word" (language chosen). */
    static Record parseLine(String line) {
        Record r = new Record();
        r.line = line;
        String t = line.trim();
        if (t.length() > 3 && t.charAt(2) == ':' && Lang.of(t.substring(0, 2)) != null) {
            r.forced = Lang.of(t.substring(0, 2));
            t = t.substring(3).trim();
        }
        r.typed = t;
        return r;
    }

    /** The translation part: what LookupFlow.lookup puts on screen (a fresh install: no history, no prefetch). */
    Record translate(String line) {
        long t0 = System.currentTimeMillis();
        Record rec = parseLine(line);
        Lang f = rec.forced;
        Resolver res = d.resolver;
        String q = Text.clean(rec.typed);
        try {
            Resolver.Prepared prep = res.prepare(q, f, null);
            rec.prep = prep;
            if (!Text.hasLetter(prep.text)) {
                rec.errors.add("no letters");
                return rec;
            }
            String query = prep.text;
            rec.query = query;
            long now0 = System.currentTimeMillis();
            Lookup offline = res.offline(prep, false, now0);
            rec.instant = offline;
            boolean refresh = offline == null || Dict.SERVICE.equals(offline.service) || Compounds.SERVICE.equals(offline.service);
            if (!refresh) {
                rec.shown = offline;
                rec.source = offline.source;
                rec.sourceBy = "resolver (" + offline.service + ")";
                return rec;
            }
            Lang source = f != null ? f : prep.source != null ? prep.source : res.guess(query);
            rec.sourceBy = f != null ? "forced" : prep.source != null ? "resolver" : source != null ? "word lists" : "service";
            String umlautHint = prep.hint;
            Lookup r = null;
            Engine.Failure fail = null;
            boolean corrected = false;
            try {
                r = engine.translate(query, source, Services.GOOGLE, System.currentTimeMillis());
                r = firstMeaning(r);
                final String serviceFix = r.suggestion;
                rec.defined = r.defined();
                boolean unknown = prep.split == null && WordCheck.notAWord(r, prep, d.lists);
                if (unknown) {
                    String word = WordCheck.asTyped(query, prep);
                    List<Spelling.Candidate> offered = WordCheck.near(word, f, serviceFix, d.lists);
                    if (umlautHint != null) offered.add(0, new Spelling.Candidate(umlautHint, 0));
                    String sure = WordCheck.sure(word, offered, serviceFix);
                    rec.unknown = new ArrayList<>();
                    for (Spelling.Candidate c : offered) rec.unknown.add(c.word);
                    if (sure != null) try {
                        r = engine.translate(sure, f != null ? f : res.guess(sure), Services.GOOGLE, System.currentTimeMillis());
                        corrected = true;
                        rec.unknown = null;
                    } catch (Engine.Failure ignored) {
                        // the word is offered instead
                    }
                }
                Spelling.Candidate fix = unknown || prep.split != null || query.contains(" ") ? null : likelyFix(query, f);
                if (fix != null && fix.cost >= 0.85) fix = null;
                boolean madeWord = (f == null || f == Lang.DE) && prefixVerb(query);
                if (madeWord) fix = null;
                if (!unknown && !r.hasSuggestion() && echoes(r) && !madeWord) {
                    String near = f == null && !query.contains(" ") ? closestAny(query) : closest(query, r.source);
                    if (near == null && r.source == Lang.DE && prep.split != null) near = prep.split.word;
                    if (near != null) r = r.withSuggestion(near);
                }
                if (!r.hasSuggestion() && !echoes(r) && fix != null) r = r.withSuggestion(fix.word);
                if (!r.hasSuggestion() && umlautHint != null && !corrected) r = r.withSuggestion(umlautHint);
                if (!unknown && !r.hasSuggestion() && fix == null && !madeWord && prep.split == null && !query.contains(" ")) {
                    String far = longFix(query, f);
                    if (far != null) r = r.withSuggestion(far);
                }
                Lang fixLang = fix == null ? null : res.guess(fix.word);
                boolean sureFix = fix != null && r.hasSuggestion() && fix.word.equalsIgnoreCase(r.suggestion)
                        && (untranslated(r) || fix.word.equalsIgnoreCase(serviceFix)
                        || f == null && fixLang != null && fixLang != r.source);
                if (!unknown && r.hasSuggestion() && (echoes(r) || sureFix)) {
                    try {
                        r = engine.translate(r.suggestion, f != null ? f : res.guess(r.suggestion), Services.GOOGLE, System.currentTimeMillis());
                        corrected = true;
                    } catch (Engine.Failure ignored) {
                        // keep the first answer with its "Did you mean"
                    }
                }
            } catch (Engine.Failure e) {
                fail = e;
            } catch (RuntimeException e) {
                r = null;
                fail = new Engine.Failure(false, e);
            }
            rec.service = r;
            rec.correctedWord = corrected;
            if (r != null && Services.NAMES[Services.MYMEMORY].equals(r.service)) rec.googleErrors = web.googleErrors(query);
            if (fail != null) {
                Throwable c = fail.getCause();
                rec.failure = fail.getMessage() + (c != null ? " (" + c + ")" : "");
                for (Throwable s : fail.getSuppressed()) rec.failure += "; backup: " + s;
                rec.errors.add("translation failed: " + rec.failure);
            }
            Lookup near = null;
            if (r == null && offline == null && prep.number < 0 && res.offline(prep, true, 0) == null) {
                List<Spelling.Candidate> c = spellings(query, f, 1);
                if (!c.isEmpty()) near = Dict.choose(c.get(0).word, f, true, System.currentTimeMillis(), d.enDict, d.deDict, d.en, d.de);
            }
            // the screen (runOnUiThread part of LookupFlow.lookup)
            if (rec.unknown != null) {
                rec.shown = null;               // the "not a word" card: nothing translated
            } else if (offline != null) {
                boolean keep = r == null || echoes(r) || r.hasSuggestion() || corrected
                        || Services.NAMES[Services.MYMEMORY].equals(r.service);
                rec.shown = keep ? offline : r;
                rec.instantReplaced = !keep;
            } else {
                Lookup shownNow = r;
                if (shownNow == null) shownNow = res.offline(prep, true, System.currentTimeMillis());
                if (shownNow == null && near != null) shownNow = near;
                rec.shown = shownNow;
            }
            if (rec.shown != null) {
                rec.source = rec.shown.source;
                if (source == null && f == null && prep.source == null) rec.sourceBy = "service";
            }
        } catch (RuntimeException e) {
            rec.errors.add("crash: " + e);
        } finally {
            rec.ms = System.currentTimeMillis() - t0;
        }
        return rec;
    }

    /** The rest of the screen: word kinds, meanings to choose, the meaning card, the picture; then the flags. */
    Record finish(Record rec) {
        long t0 = System.currentTimeMillis();
        Lookup l = rec.shown;
        try {
            if (l != null) {
                String q = Text.clean(l.query);
                rec.bases = d.resolver.bases(q, l.source);
                Dict dict = d.dict(l.source);
                Dict.Entry e = dict == null ? null : dict.own(q, d.words(Lang.DE));
                if (e != null) rec.dict = e;
                kindRow(rec, l);
                senseRow(rec, l);
                if (meanings && System.currentTimeMillis() > meaningsUntil) rec.errors.add("meaning skipped: time limit");
                else if (meanings && MeaningView_shows(l) && !web.aborted()) {
                    try {
                        rec.meaning = MeaningSource.loadText(l, web, d.resolver);
                    } catch (IOException ex) {
                        rec.meaningError = ex.toString();
                    }
                    if (rec.meaning != null) rec.picture = picture(rec.meaning, l);
                }
            }
        } catch (RuntimeException ex) {
            rec.errors.add("crash after translation: " + ex);
        }
        if (!rec.meaningError.isEmpty()) rec.errors.add("meaning failed: " + rec.meaningError);
        rec.flags = AuditFlags.check(facts(rec));
        rec.ms += System.currentTimeMillis() - t0;
        return rec;
    }

    /** MeaningView.shows: every lookup with a translation has a meaning section. */
    private static boolean MeaningView_shows(Lookup l) {
        return !Text.clean(l.query).isEmpty() && !l.results.isEmpty();
    }

    AuditFlags.Facts facts(Record rec) {
        AuditFlags.Facts f = new AuditFlags.Facts();
        f.typed = rec.typed;
        f.shown = rec.shown;
        f.dict = rec.dict;
        f.words = rec.shown == null ? null : d.words(rec.shown.source);
        if (rec.shown != null) for (Lang t : rec.shown.source.targets()) if (d.words(t) != null) f.targetWords.put(t, d.words(t));
        f.bases = rec.bases;
        f.errors.addAll(rec.errors);
        if (rec.meaning != null) {
            f.meaningLoaded = true;
            f.meaningEmpty = rec.meaning.isEmpty();
            f.meaningLemma = lemma(rec.meaning);
            f.meaningKind = rec.meaning.senses.isEmpty() ? "" : rec.meaning.senses.get(0).pos;
        }
        if (rec.picture != null && !rec.picture.image.isEmpty()) {
            f.pictureKeyword = rec.picture.keyword;
            f.pictureSource = rec.picture.source;
        }
        return f;
    }

    static String lemma(Meaning m) {
        return Meaning.NOTE_BASE.equals(m.note) && !m.noteWord.isEmpty() ? m.noteWord : m.word;
    }

    /** MainActivity.kindRow: the word kinds shown as chips, and the one shown now. */
    private void kindRow(Record rec, Lookup l) {
        if (MeaningSource.word(l) == null || l.results.isEmpty() || Resolver.NUMBER.equals(l.service)) return;
        String q = Text.clean(l.query);
        java.util.Set<String> dictKinds = new java.util.HashSet<>();
        List<String> dictOrder = new ArrayList<>();
        Dict dict = d.dict(l.source);
        Dict.Entry de = dict == null ? null : dict.own(q, d.words(Lang.DE));
        if (de != null) {
            List<Lookup.Sense> ss = de.targets.get(l.source == Lang.FA ? Lang.EN : Lang.FA);
            if (ss != null) for (Lookup.Sense x : ss) if (x.pos != null) {
                dictKinds.add(x.pos.toLowerCase(Locale.ROOT));
                dictOrder.add(x.pos);
            }
        }
        boolean noun = l.source == Lang.DE && !q.contains(" ") && d.nouns != null && d.nouns.lookup(q) != null
                && (Character.isUpperCase(q.charAt(0)) || dictKinds.isEmpty() || dictKinds.contains("noun"));
        rec.kinds = Senses.kinds(l, dictKinds, dictOrder, noun);
        rec.shownKind = Senses.shownKind(l);
    }

    /** MainActivity.senseRow: the "Which meaning?" chips. */
    private void senseRow(Record rec, Lookup l) {
        if (Resolver.NUMBER.equals(l.service)) return;
        String phrasal = d.phrasal == null || l.source != Lang.EN ? null : d.phrasal.meaning(Text.clean(l.query).toLowerCase(Locale.ROOT));
        java.util.Set<String> kinds = new java.util.HashSet<>();
        Dict dict = d.dict(l.source);
        Dict.Entry de = dict == null ? null : dict.own(l.query, d.words(Lang.DE));
        if (de != null) {
            List<Lookup.Sense> ss = de.targets.get(l.source == Lang.FA ? Lang.EN : Lang.FA);
            if (ss != null) for (Lookup.Sense x : ss) if (x.pos != null) kinds.add(x.pos.toLowerCase(Locale.ROOT));
        }
        for (Senses.Option o : Senses.of(l, phrasal, kinds)) rec.senseOptions.add(o.label);
    }

    // ------------------------------------------------------------------ picture (never downloaded)

    /** Records the picture searches MeaningSource.loadPicture makes; in "dry" mode none is made. */
    private final class Recorder implements MeaningSource.Fetch {
        final boolean live;
        final List<String> urls = new ArrayList<>();
        final Map<String, String> bodies = new HashMap<>();

        Recorder(boolean live) {
            this.live = live;
        }

        @Override public String get(String url) throws IOException {
            urls.add(url);
            String h = Web.host(url);
            boolean stock = h.endsWith("pixabay.com") || h.endsWith("unsplash.com");
            // stock photos only searched with a key of the run's own (--pictures search and PIXABAY_KEY set)
            if (!live || stock && !StockPhotos.enabled()) return h.endsWith("arasaac.org") ? "[]" : "";
            String b = web.get(url);
            bodies.put(url, b);
            return b;
        }
    }

    Picture picture(Meaning text, Lookup l) {
        Picture p = new Picture();
        p.mode = pictures;
        if (Resolver.NUMBER.equals(l.service)) {
            p.source = "app drawing (number)";
            p.keyword = Text.clean(l.query);
            return p;
        }
        Topics topics = Topics.get();
        if (topics != null && topics.drawn(l) != null) {
            p.source = "app drawing (" + topics.drawn(l).topic + ")";
            p.keyword = Text.clean(l.query);
            return p;
        }
        boolean live = "search".equals(pictures);
        Recorder rec = new Recorder(live);
        String key = StockPhotos.key;
        Meaning m;
        synchronized (LookupAudit.class) {
            // dry: a stand-in key, so the stock photo searches the app would make are listed (never sent)
            if (!live) StockPhotos.key = "dry-run";
            try {
                m = MeaningSource.loadPicture(text, l, rec, d.resolver, MeaningSource.PICTURE_TIME);
            } finally {
                StockPhotos.key = key;
            }
        }
        for (String u : rec.urls) p.queries.add(describe(u));
        p.image = m.image;
        p.source = m.imageSource;
        p.caption = m.imageCaption;
        if (!m.image.isEmpty()) {
            if (Pictograms.SOURCE.equals(m.imageSource)) {
                p.keyword = pictogramKeywords(m.image, rec.bodies);
                p.keywordFrom = "drawing keywords";
            } else if ("Wikipedia".equals(m.imageSource)) {
                p.keyword = wikipediaTitle(m.image, rec.bodies);
                if (p.keyword.isEmpty() && !text.image.isEmpty() && text.image.equals(m.image)) p.keyword = fileName(m.image);
                p.keywordFrom = "article title";
            } else if (StockPhotos.SOURCE.equals(m.imageSource)) {
                // a Pixabay file name says nothing: the photo's tags, from the search answer that listed it
                p.keyword = stockTags(m.image, rec.bodies);
                p.keywordFrom = "photo tags";
            } else {
                p.keyword = (fileName(m.image) + " " + m.imageCaption).trim();
                p.keywordFrom = "file name and caption";
            }
        } else if (!p.queries.isEmpty()) {
            String first = p.queries.get(0);
            p.keyword = first.substring(first.lastIndexOf(':') + 1);
            p.keywordFrom = live ? "nothing found; first search" : "planned first search (dry run)";
        }
        return p;
    }

    /** "arasaac:de:gleich", "wikipedia:en:Dog", "wiktionary:de:Haus", "pixabay:de:gleich". */
    static String describe(String url) {
        String h = Web.host(url);
        Map<String, String> q = params(url);
        if (h.endsWith("arasaac.org")) {
            String[] p = url.split("/");
            return "arasaac:" + p[p.length - 3] + ":" + decode(p[p.length - 1]);
        }
        if (h.endsWith("wikipedia.org")) return "wikipedia:" + h.substring(0, 2) + ":" + decode(url.substring(url.lastIndexOf('/') + 1));
        if (h.endsWith("wiktionary.org")) return "wiktionary:" + h.substring(0, 2) + ":" + q.getOrDefault("page", "");
        if (h.endsWith("pixabay.com")) return "pixabay:" + q.getOrDefault("lang", "") + ":" + q.getOrDefault("q", "");
        if (h.endsWith("unsplash.com")) return "unsplash:" + q.getOrDefault("lang", "") + ":" + q.getOrDefault("query", "");
        return h;
    }

    static String fileName(String image) {
        String f = image.substring(image.lastIndexOf('/') + 1);
        f = decode(f);
        int dot = f.lastIndexOf('.');
        return (dot > 0 ? f.substring(0, dot) : f).replace('_', ' ');
    }

    /** The tags of the Pixabay photo chosen (from the search answer that listed it). */
    static String stockTags(String image, Map<String, String> bodies) {
        for (String b : bodies.values()) {
            try {
                List<Object> hits = Json.arr(Json.obj(Json.parse(b)), "hits");
                if (hits == null) continue;
                for (Object o : hits) {
                    Map<String, Object> h = Json.obj(o);
                    if (h != null && image.equals(Json.str(h, "webformatURL"))) return String.valueOf(Json.str(h, "tags"));
                }
            } catch (RuntimeException e) {
                // not a Pixabay answer
            }
        }
        return "";
    }

    /** The keywords of the drawing chosen (from the search answer that listed it). */
    static String pictogramKeywords(String image, Map<String, String> bodies) {
        String[] p = image.split("/");
        int id;
        try {
            id = Integer.parseInt(p[p.length - 2]);
        } catch (RuntimeException e) {
            return "";
        }
        for (String b : bodies.values()) {
            List<Object> all;
            try {
                all = Json.arr(Json.parse(b));
            } catch (RuntimeException e) {
                continue;
            }
            if (all == null) continue;
            for (Object o : all) {
                Map<String, Object> m = Json.obj(o);
                if (m == null || (int) Json.num(m, "_id", -1) != id) continue;
                List<String> kws = new ArrayList<>();
                List<Object> ks = Json.arr(m, "keywords");
                if (ks != null) for (Object k : ks) {
                    String w = Json.str(Json.obj(k), "keyword");
                    if (w != null && kws.size() < 4 && !kws.contains(w)) kws.add(w);
                }
                return String.join(", ", kws);
            }
        }
        return "";
    }

    static String wikipediaTitle(String image, Map<String, String> bodies) {
        for (Map.Entry<String, String> e : bodies.entrySet()) {
            if (!Web.host(e.getKey()).endsWith("wikipedia.org")) continue;
            if (!image.equals(Meaning.wikipediaImage(e.getValue()))) continue;
            try {
                String t = Json.str(Json.obj(Json.parse(e.getValue())), "title");
                if (t != null) return t;
            } catch (RuntimeException ignored) {
                // no title
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ MainActivity's and Lexicon's helpers
    // (copied from the Android classes, which this pure-Java harness cannot compile)

    /** LookupFlow.firstMeaning: an English phrasal verb opens with its first listed meaning. */
    private Lookup firstMeaning(Lookup res) {
        if (res == null || res.source != Lang.EN || !res.sense.isEmpty()) return res;
        String m = d.phrasal == null ? null : d.phrasal.meaning(Text.clean(res.query).toLowerCase(Locale.ROOT));
        List<Senses.Option> options = m == null ? java.util.Collections.emptyList() : Senses.of(res, m);
        if (options.isEmpty() || !options.get(0).verb) return res;
        Senses.Option o = options.get(0);
        try {
            Lookup t = engine.translate(Senses.query(o), Lang.EN, Services.GOOGLE, System.currentTimeMillis());
            Map<Lang, String> by = new EnumMap<>(Lang.class);
            for (Lookup.Result r : t.results) by.put(r.lang, r.text);
            return Senses.choose(res, o, by, Senses.gloss(o));
        } catch (Engine.Failure e) {
            return res;
        }
    }

    static boolean echoes(Lookup l) {
        for (Lookup.Result r : l.results) if (!Text.key(r.text).equals(Text.key(l.query))) return false;
        return true;
    }

    static boolean untranslated(Lookup l) {
        for (Lookup.Result r : l.results)
            if (r.lang != Lang.FA && Text.key(r.text).equals(Text.key(l.query))) return true;
        return false;
    }

    private Spelling.Candidate likelyFix(String query, Lang f) {
        if (f == null) return bestAny(query);
        if (f == Lang.EN && Character.isUpperCase(query.charAt(0))) return null;
        List<Spelling.Candidate> all = spellings(query, f, 1);
        return all.isEmpty() ? null : all.get(0);
    }

    private String closest(String typed, Lang lang) {
        String t = Text.clean(typed);
        if (t.isEmpty() || (lang == Lang.EN && Character.isUpperCase(t.charAt(0)) && !t.contains(" "))) return null;
        return Spelling.phrase(d.words(lang), t);
    }

    private boolean prefixVerb(String typed) {
        Words w = d.de;
        String t = Text.clean(typed).toLowerCase(Locale.ROOT);
        if (w == null || t.contains(" ") || !t.endsWith("n") || w.known(t)) return false;
        for (String p : Phrasal.PREFIXES) {
            if (!t.startsWith(p)) continue;
            String base = t.substring(p.length());
            if (base.length() >= 4 && (base.endsWith("en") || base.endsWith("ern") || base.endsWith("eln")) && w.known(base))
                return true;
        }
        return false;
    }

    private String longFix(String typed, Lang lang) {
        String t = Text.clean(typed);
        if (t.length() < 9 || t.contains(" ") || Text.hasPersian(t)) return null;
        Spelling.Candidate best = null;
        for (Lang l : lang == null ? new Lang[]{Lang.DE, Lang.EN} : new Lang[]{lang}) {
            Words w = d.words(l);
            if (w == null || Spelling.known(w, t)) return null;
            List<Spelling.Candidate> cs = Spelling.candidates(w, t, 2);
            if (!cs.isEmpty() && cs.get(0).cost < 0.85 && (best == null || cs.get(0).cost < best.cost)) best = cs.get(0);
        }
        return best == null ? null : best.word;
    }

    private String closestAny(String typed) {
        Spelling.Candidate c = bestAny(typed);
        return c == null ? null : c.word;
    }

    private Spelling.Candidate bestAny(String typed) {
        String t = Text.clean(typed);
        if (t.isEmpty() || t.contains(" ")) return null;
        if (Character.isUpperCase(t.charAt(0)) && !Text.hasPersian(t)) {
            List<Spelling.Candidate> c = Spelling.candidates(d.de, t, 1);
            return c.isEmpty() || Spelling.known(d.en, t) ? null : c.get(0);
        }
        List<Spelling.Candidate> c = spellings(t, null, 1);
        return c.isEmpty() ? null : c.get(0);
    }

    private List<Spelling.Candidate> spellings(String typed, Lang lang, int max) {
        String t = Text.clean(typed);
        List<Spelling.Candidate> out = new ArrayList<>();
        if (t.isEmpty() || t.contains(" ")) return out;
        List<Lang> langs = new ArrayList<>();
        if (lang != null) langs.add(lang);
        else if (Text.hasPersian(t)) langs.add(Lang.FA);
        else {
            langs.add(Lang.EN);
            langs.add(Lang.DE);
        }
        for (Lang l : langs) {
            Words w = d.words(l);
            if (w != null && Spelling.known(w, t)) return new ArrayList<>();
        }
        for (Lang l : langs) out.addAll(Spelling.candidates(d.words(l), t, max));
        out.sort((a, b) -> Double.compare(a.cost, b.cost));
        List<Spelling.Candidate> best = new ArrayList<>();
        for (Spelling.Candidate c : out) {
            boolean dup = false;
            for (Spelling.Candidate b : best) dup |= b.word.equalsIgnoreCase(c.word);
            if (!dup && best.size() < max) best.add(c);
        }
        return best;
    }

    // ================================================================== JSON line

    static String json(Record r) {
        J j = new J();
        j.open();
        j.field("query", r.typed);
        j.field("forced", r.forced == null ? null : r.forced.code);
        j.field("prepared", r.prep == null ? null : r.prep.text);
        j.field("umlaut_or_typo_fixed", r.prep != null && r.prep.corrected);
        j.field("source", r.source == null ? null : r.source.code);
        j.field("source_by", r.sourceBy);
        Lookup l = r.shown;
        j.field("service", l == null ? null : l.service);
        j.field("base_form", l == null ? null : l.baseForm);
        j.field("suggestion", l == null ? null : l.suggestion);
        j.field("chosen_sense", l == null ? null : l.sense);
        j.field("corrected_word", r.correctedWord);
        j.field("defined", r.defined);
        if (r.unknown != null) j.strings("unknown_word_offers", r.unknown);
        j.key("results");
        lookupResults(j, l);
        j.key("instant");
        if (r.instant == null) j.nul();
        else {
            j.open();
            j.field("service", r.instant.service);
            j.field("replaced_by_service", r.instantReplaced);
            j.key("results");
            lookupResults(j, r.instant);
            j.close();
        }
        j.key("dict");
        if (r.dict == null) j.nul();
        else {
            j.open();
            j.field("word", r.dict.word);
            for (Map.Entry<Lang, List<Lookup.Sense>> e : r.dict.targets.entrySet()) {
                j.key(e.getKey().code);
                senses(j, e.getValue());
            }
            j.close();
        }
        j.strings("app_base_forms", r.bases);
        j.strings("kinds", r.kinds);
        j.field("shown_kind", r.shownKind);
        j.strings("sense_options", r.senseOptions);
        j.key("meaning");
        if (r.meaning == null) j.nul();
        else {
            Meaning m = r.meaning;
            j.open();
            j.field("word", m.word);
            j.field("lemma", lemma(m));
            j.field("note", m.note);
            j.field("kind", m.senses.isEmpty() ? "" : m.senses.get(0).pos);
            j.field("definition", m.senses.isEmpty() ? "" : m.senses.get(0).text);
            List<String> ks = new ArrayList<>();
            for (Meaning.Sense s : m.senses) if (!ks.contains(s.pos)) ks.add(s.pos);
            j.strings("kinds", ks);
            j.field("senses", m.senses.size());
            j.field("incomplete", m.incomplete);
            j.close();
        }
        j.key("picture");
        if (r.picture == null) j.nul();
        else {
            Picture p = r.picture;
            j.open();
            j.field("mode", p.mode);
            j.field("source", p.source);
            j.field("keyword", p.keyword);
            j.field("keyword_from", p.keywordFrom);
            j.field("image", p.image);
            j.field("caption", p.caption);
            j.strings("searches", p.queries.size() > 12 ? p.queries.subList(0, 12) : p.queries);
            j.close();
        }
        j.strings("errors", r.errors);
        j.strings("google_errors", r.googleErrors);
        j.key("flags");
        j.raw("[");
        for (int i = 0; i < r.flags.size(); i++) {
            if (i > 0) j.raw(",");
            j.raw("{\"code\":" + Json.quote(r.flags.get(i).code) + ",\"why\":" + Json.quote(r.flags.get(i).why) + "}");
        }
        j.raw("]");
        j.sep = true;
        j.field("ms", r.ms);
        j.close();
        return j.toString();
    }

    private static void lookupResults(J j, Lookup l) {
        if (l == null) {
            j.raw("null");
            j.sep = true;
            return;
        }
        j.open();
        for (Lookup.Result x : l.results) {
            j.key(x.lang.code);
            j.open();
            j.field("text", x.text);
            j.key("senses");
            senses(j, x.senses);
            j.close();
        }
        j.close();
    }

    private static void senses(J j, List<Lookup.Sense> ss) {
        j.raw("[");
        for (int i = 0; i < ss.size(); i++) {
            if (i > 0) j.raw(",");
            StringBuilder b = new StringBuilder("{\"kind\":").append(Json.quote(ss.get(i).pos)).append(",\"terms\":[");
            for (int k = 0; k < ss.get(i).terms.size(); k++) b.append(k > 0 ? "," : "").append(Json.quote(ss.get(i).terms.get(k)));
            j.raw(b.append("]}").toString());
        }
        j.raw("]");
        j.sep = true;
    }

    /** A small JSON writer (one object per line). */
    private static final class J {
        final StringBuilder b = new StringBuilder();
        boolean sep;

        void open() {
            b.append('{');
            sep = false;
        }

        void close() {
            b.append('}');
            sep = true;
        }

        void key(String k) {
            if (sep) b.append(',');
            b.append(Json.quote(k)).append(':');
            sep = false;
        }

        void raw(String s) {
            b.append(s);
        }

        void nul() {
            b.append("null");
            sep = true;
        }

        void field(String k, String v) {
            key(k);
            b.append(v == null ? "null" : Json.quote(v));
            sep = true;
        }

        void field(String k, boolean v) {
            key(k);
            b.append(v);
            sep = true;
        }

        void field(String k, long v) {
            key(k);
            b.append(v);
            sep = true;
        }

        void strings(String k, List<String> vs) {
            key(k);
            b.append('[');
            for (int i = 0; i < vs.size(); i++) b.append(i > 0 ? "," : "").append(Json.quote(vs.get(i)));
            b.append(']');
            sep = true;
        }

        @Override public String toString() {
            return b.toString();
        }
    }

    // ================================================================== the run

    static List<String> readWords(Path file) throws IOException {
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            out.add(t);
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> o = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) throw new IllegalArgumentException("unexpected " + a);
            if (a.equals("--no-meaning")) o.put("no-meaning", "1");
            else if (i + 1 < args.length) o.put(a.substring(2), args[++i]);
            else throw new IllegalArgumentException("missing value for " + a);
        }
        if (o.containsKey("reflag")) {
            reflag(Paths.get(o.get("reflag")), Paths.get(o.getOrDefault("out", "audit-out")),
                    load(Paths.get(o.getOrDefault("assets", "app/src/main/assets"))));
            return;
        }
        Path words = Paths.get(o.getOrDefault("words", "tools/audit/words.txt"));
        Path out = Paths.get(o.getOrDefault("out", "audit-out"));
        Path assets = Paths.get(o.getOrDefault("assets", "app/src/main/assets"));
        long maxMs = (long) (Double.parseDouble(o.getOrDefault("max-minutes", "50")) * 60_000);
        int limit = Integer.parseInt(o.getOrDefault("limit", "100000"));
        Files.createDirectories(out);

        Data d = load(assets);
        // the language being learned decides a word both languages have (war, Bank): German, as for most users
        String learning = o.getOrDefault("learning", "de");
        d.resolver.learning = learning.equals("none") ? null : Lang.of(learning);
        Transport t = o.containsKey("fake") ? new FakeTransport(Paths.get(o.get("fake")), d) : HTTP;
        Web web = new Web(t);
        web.intervalMs = Long.parseLong(o.getOrDefault("interval-ms", "1000"));
        web.pauseMs = Long.parseLong(o.getOrDefault("pause-ms", "30000"));
        web.googleLog = new PrintStream(Files.newOutputStream(out.resolve("google.log")), true, "UTF-8");
        LookupAudit audit = new LookupAudit(d, web);
        audit.meanings = !o.containsKey("no-meaning");
        audit.pictures = o.getOrDefault("pictures", "dry");
        if (!audit.pictures.equals("dry") && !audit.pictures.equals("search"))
            throw new IllegalArgumentException("--pictures dry|search");
        // the stock photo key of the run (a secret of the repository; never written anywhere)
        String pk = System.getenv("PIXABAY_KEY");
        if (audit.pictures.equals("search") && pk != null && !pk.trim().isEmpty()) StockPhotos.key = pk.trim();

        List<String> list = readWords(words);
        if (list.size() > limit) list = list.subList(0, limit);
        System.err.println("audit: " + list.size() + " words, " + (o.containsKey("fake") ? "FAKE network" : "live network")
                + ", " + web.intervalMs + " ms between requests per service, pictures " + audit.pictures);
        long start = System.currentTimeMillis();
        audit.meaningsUntil = start + maxMs + 3 * 60_000L;
        int done = 0;
        String stop = "";
        Map<String, Integer> flagCounts = new java.util.TreeMap<>();
        // the meaning card and picture of a word are loaded (other services) while the next word is translated
        ExecutorService second = Executors.newSingleThreadExecutor(r -> {
            Thread th = new Thread(r, "meaning");
            th.setDaemon(true);
            return th;
        });
        ArrayDeque<Future<Record>> pending = new ArrayDeque<>();
        try (Writer w = Files.newBufferedWriter(out.resolve("lookups.jsonl"), StandardCharsets.UTF_8)) {
            for (int i = 0; i < list.size(); i++) {
                if (web.aborted()) {
                    stop = "blocked " + web.blocks() + " times: stopped";
                    break;
                }
                if (System.currentTimeMillis() - start > maxMs) {
                    stop = "time limit (" + maxMs / 60_000 + " min) reached";
                    break;
                }
                Record rec = audit.translate(list.get(i));
                if (web.aborted() && rec.shown == null && rec.unknown == null) {
                    stop = "blocked " + web.blocks() + " times: stopped";
                    break;                                   // this word was not really looked up
                }
                pending.add(second.submit(() -> audit.finish(rec)));
                done += write(w, pending, false, flagCounts);
                System.err.printf(Locale.ROOT, "[%d/%d] %s -> %s%n", i + 1, list.size(), rec.line, brief(rec));
            }
            done += write(w, pending, true, flagCounts);
        } finally {
            second.shutdownNow();
            audit.engine.shutdown();
        }
        long took = System.currentTimeMillis() - start;
        J s = new J();
        s.open();
        s.field("words_total", list.size());
        s.field("words_done", done);
        s.field("stopped_early", !stop.isEmpty());
        s.field("stop_reason", stop);
        s.field("blocks", web.blocks());
        s.strings("block_log", web.blockLog);
        s.field("minutes", took / 60_000);
        s.field("network", o.containsKey("fake") ? "fake" : "live");
        s.field("pictures", audit.pictures);
        s.field("meanings", audit.meanings);
        s.key("requests");
        s.open();
        for (Map.Entry<String, Integer> e : new java.util.TreeMap<>(web.counts()).entrySet()) s.field(e.getKey(), e.getValue());
        s.close();
        s.key("flags");
        s.open();
        for (Map.Entry<String, Integer> e : flagCounts.entrySet()) s.field(e.getKey(), e.getValue());
        s.close();
        s.close();
        Files.write(out.resolve("status.json"), (s + "\n").getBytes(StandardCharsets.UTF_8));
        System.err.println("audit: " + done + " of " + list.size() + " words written" + (stop.isEmpty() ? "" : " (" + stop + ")")
                + ", requests " + web.counts());
    }

    // ================================================================== flags again, for a run already made

    /**
     * Reads a run's lookups.jsonl and writes it again to OUT/lookups.jsonl and OUT/status.json with the flags as
     * {@link AuditFlags} gives them now (the answers are not looked up again): to see what a change of the
     * checks does to a live run.
     */
    static void reflag(Path in, Path out, Data d) throws IOException {
        Files.createDirectories(out);
        Map<String, Integer> counts = new java.util.TreeMap<>();
        int n = 0;
        StringBuilder all = new StringBuilder();
        for (String line : Files.readAllLines(in, StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty()) continue;
            Map<String, Object> m = Json.obj(Json.parse(line));
            List<AuditFlags.Flag> flags = AuditFlags.check(facts(m, d));
            StringBuilder fl = new StringBuilder("[");
            for (int i = 0; i < flags.size(); i++) {
                counts.merge(flags.get(i).code, 1, Integer::sum);
                fl.append(i > 0 ? "," : "").append("{\"code\":").append(Json.quote(flags.get(i).code))
                        .append(",\"why\":").append(Json.quote(flags.get(i).why)).append('}');
            }
            fl.append(']');
            int at = line.lastIndexOf(",\"flags\":[");
            int end = line.lastIndexOf("],\"ms\":");
            all.append(at < 0 || end < at ? line : line.substring(0, at) + ",\"flags\":" + fl + line.substring(end + 1)).append('\n');
            n++;
        }
        Files.write(out.resolve("lookups.jsonl"), all.toString().getBytes(StandardCharsets.UTF_8));
        J s = new J();
        s.open();
        s.field("words_total", n);
        s.field("words_done", n);
        s.field("stopped_early", false);
        s.field("stop_reason", "");
        s.field("blocks", 0);
        s.strings("block_log", new ArrayList<>());
        s.field("minutes", 0);
        s.field("network", "reflagged");
        s.field("pictures", "dry");
        s.field("meanings", true);
        s.key("requests");
        s.open();
        s.close();
        s.key("flags");
        s.open();
        for (Map.Entry<String, Integer> e : counts.entrySet()) s.field(e.getKey(), e.getValue());
        s.close();
        s.close();
        Files.write(out.resolve("status.json"), (s + "\n").getBytes(StandardCharsets.UTF_8));
        System.err.println("reflagged " + n + " words: " + counts);
    }

    /** The facts of one written record (see {@link #json}). */
    static AuditFlags.Facts facts(Map<String, Object> m, Data d) {
        AuditFlags.Facts f = new AuditFlags.Facts();
        f.typed = str(m, "query");
        Lang src = Lang.of(str(m, "source"));
        Map<String, Object> res = Json.obj(m, "results");
        if (src != null && res != null) {
            List<Lookup.Result> rs = new ArrayList<>();
            for (Lang t : src.targets()) {
                Map<String, Object> r = Json.obj(res, t.code);
                if (r != null) rs.add(new Lookup.Result(t, str(r, "text"), senses(Json.arr(r, "senses"))));
            }
            String q = str(m, "prepared").isEmpty() ? f.typed : str(m, "prepared");
            f.shown = new Lookup(q, src, rs, str(m, "service"), 0, str(m, "suggestion"), str(m, "base_form"), str(m, "chosen_sense"));
            f.words = d.words(src);
            for (Lang t : src.targets()) if (d.words(t) != null) f.targetWords.put(t, d.words(t));
        }
        Map<String, Object> dict = Json.obj(m, "dict");
        if (dict != null) {
            StringBuilder line = new StringBuilder(str(dict, "word"));
            for (Lang t : Lang.values()) {
                List<Lookup.Sense> ss = senses(Json.arr(dict, t.code));
                if (ss.isEmpty()) continue;
                line.append('\t').append(t.code).append('=');
                for (int i = 0; i < ss.size(); i++)
                    line.append(i > 0 ? ";" : "").append(ss.get(i).pos).append(':').append(String.join(",", ss.get(i).terms));
            }
            f.dict = Dict.parse(line.toString(), 0);
        }
        List<Object> bases = Json.arr(m, "app_base_forms");
        if (bases != null) for (Object b : bases) if (Json.str(b) != null) f.bases.add((String) b);
        List<Object> errors = Json.arr(m, "errors");
        if (errors != null) for (Object e : errors) if (Json.str(e) != null) f.errors.add((String) e);
        Map<String, Object> mean = Json.obj(m, "meaning");
        if (mean != null) {
            f.meaningLoaded = true;
            f.meaningEmpty = Json.num(mean, "senses", 0) == 0 && str(mean, "definition").isEmpty();
            f.meaningLemma = str(mean, "lemma");
            f.meaningKind = str(mean, "kind");
        }
        Map<String, Object> pic = Json.obj(m, "picture");
        if (pic != null && !str(pic, "image").isEmpty()) {
            f.pictureKeyword = str(pic, "keyword");
            f.pictureSource = str(pic, "source");
        }
        return f;
    }

    private static String str(Map<String, Object> m, String k) {
        String v = m == null ? null : Json.str(m, k);
        return v == null ? "" : v;
    }

    private static List<Lookup.Sense> senses(List<Object> list) {
        List<Lookup.Sense> out = new ArrayList<>();
        if (list != null) for (Object o : list) {
            Map<String, Object> s = Json.obj(o);
            List<String> terms = new ArrayList<>();
            List<Object> ts = Json.arr(s, "terms");
            if (ts != null) for (Object t : ts) if (Json.str(t) != null) terms.add((String) t);
            if (!terms.isEmpty()) out.add(new Lookup.Sense(str(s, "kind"), terms));
        }
        return out;
    }

    private static int write(Writer w, ArrayDeque<Future<Record>> pending, boolean all, Map<String, Integer> flagCounts)
            throws IOException, InterruptedException {
        int n = 0;
        while (!pending.isEmpty() && (all || pending.peek().isDone())) {
            Record r;
            try {
                r = pending.poll().get();
            } catch (ExecutionException e) {
                continue;
            }
            for (AuditFlags.Flag f : r.flags) flagCounts.merge(f.code, 1, Integer::sum);
            w.write(json(r));
            w.write('\n');
            w.flush();
            n++;
        }
        return n;
    }

    private static String brief(Record r) {
        if (r.unknown != null) return "not a word, offered: " + String.join(", ", r.unknown);
        if (r.shown == null) return "(none) " + r.errors;
        StringBuilder b = new StringBuilder(r.shown.source.code).append(": ");
        for (Lookup.Result x : r.shown.results) b.append(x.lang.code).append('=').append(x.text).append(' ');
        return b.toString().trim();
    }
}
