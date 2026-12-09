package com.taiyeb.daysleft;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** EpubToPdf: a small EPUB becomes a valid PDF with real text, chapters on new pages, headings, entities, accents and long words handled. */
public class EpubCheck {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "ok   " : "FAIL ") + n); if (!ok) fails++; }

    static byte[] epub() throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bo)) {
            put(z, "mimetype", "application/epub+zip");
            put(z, "META-INF/container.xml", "<?xml version=\"1.0\"?><container><rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");
            put(z, "OEBPS/content.opf", "<package><metadata><dc:title>The Test Book &amp; Co</dc:title></metadata><manifest>"
                    + "<item id=\"nav\" href=\"nav.xhtml\" properties=\"nav\" media-type=\"application/xhtml+xml\"/>"
                    + "<item id=\"c1\" href=\"text/ch%201.xhtml\" media-type=\"application/xhtml+xml\"/>"
                    + "<item id=\"c2\" href=\"text/ch2.xhtml\" media-type=\"application/xhtml+xml\"/>"
                    + "<item id=\"img\" href=\"cover.jpg\" media-type=\"image/jpeg\"/></manifest>"
                    + "<spine><itemref idref=\"nav\"/><itemref idref=\"c1\"/><itemref idref=\"c2\"/></spine></package>");
            put(z, "OEBPS/nav.xhtml", "<html><body><nav><ol><li>Never shown</li></ol></nav></body></html>");
            StringBuilder many = new StringBuilder();
            for (int i = 0; i < 40; i++) many.append("<p>Sentence number ").append(i).append(" has the quick brown fox jumping over the lazy dog, again and again until the line wraps nicely.</p>");
            put(z, "OEBPS/text/ch 1.xhtml", "<html><head><title>x</title><style>p{color:red}</style></head><body><h1>Chapter One</h1>"
                    + "<p>It’s a “quoted” line &amp; café &#233;t&#xE9; &mdash; done&hellip;</p><ul><li>First item</li><li>Second item</li></ul>"
                    + "<p>Supercalifragilisticexpialidocious" + "x".repeat(120) + " end.</p>" + many + "<!-- hidden --><script>alert(1)</script></body></html>");
            put(z, "OEBPS/text/ch2.xhtml", "<html><body><h2>Chapter Two</h2><p>Second chapter text (with parens) and a back\\slash.</p></body></html>");
        }
        return bo.toByteArray();
    }

    static void put(ZipOutputStream z, String n, String s) throws Exception {
        z.putNextEntry(new ZipEntry(n));
        z.write(s.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    public static void main(String[] a) throws Exception {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        EpubToPdf.Result r = EpubToPdf.convert(new ByteArrayInputStream(epub()), pdf);
        byte[] b = pdf.toByteArray();
        check("starts like a PDF", new String(b, 0, 8, StandardCharsets.ISO_8859_1).startsWith("%PDF-1.4"));
        check("title from the package", r.title.equals("The Test Book & Co"));
        check("several pages (a long chapter + a second chapter)", r.pages >= 3);
        check("words counted", r.words > 400);
        File f = File.createTempFile("epubcheck", ".pdf");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
        String txt = null;
        try {
            Process p = new ProcessBuilder("pdftotext", "-layout", f.getPath(), "-").redirectErrorStream(true).start();
            txt = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            p.waitFor();
        } catch (IOException e) { System.out.println("skip pdftotext checks (not installed)"); }
        if (txt != null) {
            check("heading text extracted", txt.contains("Chapter One") && txt.contains("Chapter Two"));
            check("quotes, ampersand and accents survive", txt.contains("It’s") && txt.contains("“quoted”") && txt.contains("café") && txt.contains("été"));
            check("dash and ellipsis", txt.contains("—") && txt.contains("…"));
            check("bullets", txt.contains("• First item") && txt.contains("• Second item"));
            check("parentheses and backslash", txt.contains("(with parens)") && txt.contains("back\\slash"));
            check("navigation page, style and script are not in the book", !txt.contains("Never shown") && !txt.contains("alert") && !txt.contains("color:red"));
            check("chapter two starts a new page", txt.indexOf("Chapter Two") > txt.indexOf('\f'));
            int lines = 0, maxLen = 0;
            for (String l : txt.split("\n")) { lines++; maxLen = Math.max(maxLen, l.trim().length()); }
            check("no line wider than the page (long word was cut)", maxLen < 110);
        }
        f.delete();
        ByteArrayOutputStream tiny = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(tiny)) {
            put(z, "META-INF/container.xml", "<rootfile full-path=\"c.opf\"/>");
            put(z, "c.opf", "<package><manifest><item id=\"a\" href=\"a.xhtml\"/></manifest><spine><itemref idref=\"a\"/></spine></package>");
            put(z, "a.xhtml", "<body><h1>Short</h1><p>One page only.</p></body>");
        }
        ByteArrayOutputStream tp = new ByteArrayOutputStream();
        EpubToPdf.Result tr = EpubToPdf.convert(new ByteArrayInputStream(tiny.toByteArray()), tp);
        check("a one-page EPUB works (page counted)", tr.pages == 1 && tp.size() > 200);
        boolean bad = false;
        try { EpubToPdf.convert(new ByteArrayInputStream("nope".getBytes()), new ByteArrayOutputStream()); } catch (IOException e) { bad = true; }
        check("a non-EPUB is refused with an error", bad);
        System.out.println(fails == 0 ? "EpubCheck: all passed" : "EpubCheck: " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
