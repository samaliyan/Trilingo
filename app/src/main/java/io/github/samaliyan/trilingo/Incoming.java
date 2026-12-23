package io.github.samaliyan.trilingo;

import android.content.Context;
import android.net.Uri;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.BooleanSupplier;

/**
 * A text on its way into the Reader: from a link or a file, whatever it holds (a web page, a PDF, an EPUB book, a text),
 * with what the Reader says about it: which pages or which part it is. All methods read or write files or the network:
 * not on the main thread.
 */
final class Incoming {
    String title = "", source = "", text = "";
    Lang lang;
    /** The part of a long text it is (0: whole), the rest of its text, the PDF with more pages, the part it goes on from. */
    int part;
    String rest = "";
    File pdf;
    Library.Item before;
    int pdfFrom, pdfTo, pdfPages, pdfLost;

    /** A text file or web page: what is longer is not read. */
    private static final int MAX_TEXT = 8 << 20;
    /** A PDF: scanned books are big. */
    private static final long MAX_PDF = 300L << 20;
    /** The copies of PDFs in the cache, by this start of the app: others are left from one that was stopped while it read. */
    private static final String COPY = "reader-" + Long.toString(System.currentTimeMillis(), 36) + "-";

    /** Why there is no text, in words for the learner. */
    static final class Unreadable extends IOException {
        private static final long serialVersionUID = 1;
        final int message;

        Unreadable(int message, Throwable cause) {
            super("no text", cause);
            this.message = message;
        }

        static int message(Exception e, int other) {
            return e instanceof Unreadable ? ((Unreadable) e).message : other;
        }
    }

    Incoming() {
    }

    Incoming(String title, String source, String text) {
        this.title = title == null ? "" : title;
        this.source = source == null ? "" : source;
        this.text = text == null ? "" : text;
    }

    /** An address as typed or shared, as the app opens it: always encrypted, only on the internet; null when it is none. */
    static String address(String typed) {
        String url = typed.trim();
        if (!url.matches("(?i)https?://\\S+")) url = "https://" + url.replaceFirst("^/+", "");
        if (url.regionMatches(true, 0, "http://", 0, 7)) url = "https://" + url.substring(7);
        if (!url.matches("(?i)https?://[^\\s/]+\\.[^\\s]+")) return null;
        String host = Uri.parse(url).getHost();
        return host == null || ReaderActivity.localHost(host) ? null : url;
    }

    /** What is behind a link ({@link #address}): a page mostly, but a PDF, a book or a text file too. */
    static Incoming link(Context c, String url, BooleanSupplier wanted, PdfText.Progress progress) throws IOException {
        Net.Body b;
        try {
            b = Net.page(url, Net.MAX_READ, ReaderActivity::publicHost);
        } catch (Net.TooBig e) {
            throw new Unreadable(R.string.reader_link_too_big, e);
        }
        String path = Uri.parse(url).getLastPathSegment();
        // the server's header may be the only place that names the page's charset (an older page in windows-1252)
        Incoming in = read(c, new ByteArrayInputStream(b.bytes), path == null ? "" : path, b.type == null ? "text/html" : b.type, wanted, progress);
        in.source = url;
        if (in.text.trim().isEmpty()) throw new Unreadable(R.string.reader_no_text, null);
        return in;
    }

    /** A file picked, or shared by another app. */
    static Incoming file(Context c, Uri uri, String name, BooleanSupplier wanted, PdfText.Progress progress) throws IOException {
        String type = c.getContentResolver().getType(uri);
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("cannot open");
            Incoming r = read(c, in, name, type == null ? "" : type, wanted, progress);
            r.source = name;
            if (r.text.trim().isEmpty()) throw new Unreadable(R.string.reader_file_failed, null);
            return r;
        } catch (RuntimeException e) {
            throw new IOException(e);              // no permission any more, a broken app behind it
        }
    }

    private static Incoming read(Context c, InputStream stream, String name, String type, BooleanSupplier wanted, PdfText.Progress progress)
            throws IOException {
        BufferedInputStream in = new BufferedInputStream(stream, 1 << 16);
        in.mark(2048);
        byte[] first = Reading.readUpTo(in, 2000);
        in.reset();
        String kind = Reading.kind(first, name, type), noEnd = name.replaceFirst("\\.[A-Za-z0-9]{1,5}$", "");
        if (kind.equals("pdf")) {
            Library.sweep(c.getCacheDir(), COPY);
            File f = new File(c.getCacheDir(), COPY + System.nanoTime() + ".pdf");
            boolean more = false;
            try {
                copy(in, f);
                Incoming r = pdf(c, f, 0, wanted, progress);
                r.title = noEnd;
                more = r.pdf != null;
                return r;
            } finally {
                //noinspection ResultOfMethodCallIgnored
                if (!more) f.delete();
            }
        }
        if (kind.equals("zip")) {
            String[] book = Reading.fromEpub(in);
            return new Incoming(book[0].isEmpty() ? noEnd : book[0], "", book[1]).cut();
        }
        byte[] b = Reading.readUpTo(in, MAX_TEXT);
        String text = Reading.decode(b, type);
        // a longer file is cut (its last letter may be cut in two: dropped)
        if (b.length == MAX_TEXT) while (text.endsWith("\uFFFD")) text = text.substring(0, text.length() - 1);
        if (kind.equals("rtf") || Reading.binary(text)) throw new Unreadable(R.string.reader_file_failed, null);
        if (!kind.equals("html")) return new Incoming(noEnd, "", Reading.plain(text)).cut();
        String[] page = Reading.fromHtml(text);
        return new Incoming(page[0].isEmpty() ? noEnd : page[0], "", page[1]).cut();
    }

    private static void copy(InputStream in, File to) throws IOException {
        byte[] b = new byte[1 << 16];
        long all = 0;
        try (OutputStream out = new FileOutputStream(to)) {
            for (int n; (n = in.read(b)) > 0; ) {
                all += n;
                if (all > MAX_PDF) throw new IOException("too big");
                out.write(b, 0, n);
            }
        }
    }

    private static Incoming pdf(Context c, File f, int from, BooleanSupplier wanted, PdfText.Progress progress) throws IOException {
        PdfText p;
        int lost = 0;
        try {
            p = PdfText.read(c, f, from, wanted, progress);
            // sixty pages of pictures in the middle of a book: on to the next ones
            for (; from > 0 && p.text.trim().isEmpty() && p.to < p.pages; p = PdfText.read(c, f, p.to, wanted, progress)) lost += p.lost;
        } catch (IOException e) {
            throw new Unreadable(R.string.reader_pdf_failed, e);
        }
        lost += p.lost;
        if (p.text.trim().isEmpty()) throw new Unreadable(from > 0 && lost == 0 ? R.string.reader_pdf_end : R.string.reader_pdf_failed, null);
        Incoming r = new Incoming("", "", p.text);
        r.pdfFrom = Math.min(from, p.from);
        r.pdfTo = p.to;
        r.pdfPages = p.pages;
        r.pdfLost = lost;
        if (p.to < p.pages) {
            r.pdf = f;
            r.part = 1;
        }
        return r;
    }

    /** More than one text of the Reader holds ({@link Reading#MAX_CHARS}): the first part, the rest for later. */
    Incoming cut() {
        int end = Reading.partEnd(text, Reading.MAX_CHARS);
        if (end < text.length()) {
            rest = text.substring(end).trim();
            text = text.substring(0, end).trim();
            part = Math.max(1, part);
        }
        return this;
    }

    /** The part after {@code before}, from what was put aside ({@code rest}). */
    static Incoming next(Context c, Library.Item before, File rest, BooleanSupplier wanted, PdfText.Progress progress) throws IOException {
        Incoming r;
        if (rest.getName().endsWith(".pdf")) r = pdf(c, rest, before.pdfTo, wanted, progress);
        else {
            String t = FileStore.read(rest);
            if (t == null || t.trim().isEmpty()) throw new IOException("nothing there");
            r = new Incoming("", "", t).cut();
        }
        r.before = before;
        r.part = Math.max(1, before.part) + 1;
        r.title = before.title.replaceFirst(" · \\d+$", "") + " · " + r.part;
        r.source = before.source;
        r.lang = before.lang;
        return r;
    }

    /** Kept in the library, its rest put aside; null when there is no room on the phone. */
    Library.Item keep(Library lib) {
        Library.Part p = new Library.Part();
        p.number = part;
        p.pdfFrom = pdfFrom;
        p.pdfTo = pdfTo;
        p.pdfPages = pdfPages;
        p.pdfLost = pdfLost;
        p.rest = rest;
        p.pdf = pdf;
        p.before = before;
        Library.Item i = lib.add(title, source, lang, text, System.currentTimeMillis(), p);
        if (i != null) drop();                 // the copy, when the pages after it are here already
        return i;
    }

    /** Not wanted after all: the copy of its PDF goes (one that belongs to a kept text stays). */
    void drop() {
        //noinspection ResultOfMethodCallIgnored
        if (pdf != null && before == null) pdf.delete();
    }
}
