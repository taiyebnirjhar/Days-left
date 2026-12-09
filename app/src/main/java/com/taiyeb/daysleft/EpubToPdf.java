package com.taiyeb.daysleft;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * EPUB -> an ordinary PDF with a REAL text layer (pure Java, no Android, no PDFBox).
 * Why: the whole reader (page pictures, word boxes, audiobook sync, pins, Find/Play page, read aloud, the sentence marker)
 * is built on a PDF. An EPUB is turned into a book-shaped PDF once, when it is added, and then everything works the same.
 * Text only: images, tables' layout and fonts of the EPUB are dropped; chapters start on a new page, headings are bigger and bold,
 * paragraphs are separated by a gap (so Structure finds them), list items get a bullet. Fonts are the PDF standard Times (no embedding).
 */
public final class EpubToPdf {
    private EpubToPdf() {}

    public static final class Result {
        public String title = "";
        public int pages, words;
    }

    // page geometry (points): A5-like, a comfortable book page
    static final float W = 420, H = 595, ML = 46, MR = 46, MT = 54, MB = 58;
    static final float BODY = 11.5f, LEAD = 15.5f, PARA_GAP = 8f;

    // Times-Roman advance widths of ASCII 32..126 (1/1000 em)
    static final short[] TW = {
            250, 333, 408, 500, 500, 833, 778, 333, 333, 333, 500, 564, 250, 333, 250, 278,
            500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 278, 278, 564, 564, 564, 444,
            921, 722, 667, 667, 722, 611, 556, 722, 722, 333, 389, 722, 611, 889, 722, 722,
            556, 722, 667, 556, 611, 722, 722, 944, 722, 722, 611, 333, 278, 333, 469, 500,
            333, 444, 500, 444, 500, 444, 333, 500, 500, 278, 278, 500, 278, 778, 500, 500,
            500, 500, 333, 389, 278, 500, 500, 722, 500, 500, 444, 480, 200, 480, 541};

    static final class Block {
        final String text;
        final int kind;   // 0 body, 1 h1, 2 h2, 3 h3+, 4 list item
        Block(String t, int k) { text = t; kind = k; }
    }

    // ------------------------------------------------------------------ public entry

    public static Result convert(InputStream in, OutputStream out) throws IOException {
        Map<String, byte[]> files = readZip(in);
        byte[] cont = files.get("META-INF/container.xml");
        if (cont == null) throw new IOException("Not an EPUB (no container.xml)");
        String opfPath = attr(new String(cont, StandardCharsets.UTF_8), "rootfile", "full-path");
        if (opfPath == null || !files.containsKey(opfPath)) throw new IOException("Not an EPUB (no package file)");
        String opf = new String(files.get(opfPath), StandardCharsets.UTF_8);
        String dir = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/') + 1) : "";

        Result res = new Result();
        Matcher tm = Pattern.compile("<(?:dc:)?title[^>]*>(.*?)</(?:dc:)?title>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(opf);
        if (tm.find()) res.title = clean(decode(strip(tm.group(1))));

        // manifest: id -> href (+ properties), spine: ordered ids
        Map<String, String> href = new HashMap<>();
        Map<String, String> props = new HashMap<>();
        Matcher im = Pattern.compile("<item\\b([^>]*)>", Pattern.CASE_INSENSITIVE).matcher(opf);
        while (im.find()) {
            String a = im.group(1);
            String id = attrVal(a, "id"), h = attrVal(a, "href");
            if (id != null && h != null) { href.put(id, h); String p = attrVal(a, "properties"); if (p != null) props.put(id, p); }
        }
        List<String> order = new ArrayList<>();
        Matcher sm = Pattern.compile("<itemref\\b([^>]*)>", Pattern.CASE_INSENSITIVE).matcher(opf);
        while (sm.find()) {
            String a = sm.group(1), id = attrVal(a, "idref");
            if (id == null || !href.containsKey(id)) continue;
            if ("no".equalsIgnoreCase(attrVal(a, "linear"))) continue;
            String p = props.get(id);
            if (p != null && p.contains("nav")) continue;
            order.add(id);
        }

        Writer w = new Writer(res.title);
        for (String id : order) {
            String path = resolve(dir, urlDecode(href.get(id)));
            byte[] b = files.get(path);
            if (b == null) continue;
            List<Block> blocks = blocks(new String(b, StandardCharsets.UTF_8));
            if (blocks.isEmpty()) continue;
            w.chapter(blocks);
        }
        if (w.cs == null && w.pages.isEmpty() || w.words == 0) throw new IOException("No readable text in this EPUB");
        res.pages = w.pages.size() + (w.cs != null ? 1 : 0);   // the page being filled is not in the list yet
        res.words = w.words;
        w.write(out);
        return res;
    }

    // ------------------------------------------------------------------ zip + paths

    static Map<String, byte[]> readZip(InputStream in) throws IOException {
        Map<String, byte[]> m = new HashMap<>();
        long total = 0;
        try (ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName();
                String l = n.toLowerCase(Locale.ROOT);
                if (e.isDirectory() || !(l.endsWith(".xml") || l.endsWith(".opf") || l.endsWith(".xhtml") || l.endsWith(".html") || l.endsWith(".htm"))) continue;
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int r;
                while ((r = z.read(buf)) > 0) { bo.write(buf, 0, r); total += r; if (total > 120_000_000L) throw new IOException("EPUB too large"); }
                m.put(n, bo.toByteArray());
            }
        }
        return m;
    }

    static String resolve(String dir, String rel) {
        int h = rel.indexOf('#');
        if (h >= 0) rel = rel.substring(0, h);
        String[] parts = (rel.startsWith("/") ? rel.substring(1) : dir + rel).split("/");
        ArrayList<String> o = new ArrayList<>();
        for (String p : parts) {
            if (p.isEmpty() || p.equals(".")) continue;
            if (p.equals("..")) { if (!o.isEmpty()) o.remove(o.size() - 1); } else o.add(p);
        }
        return String.join("/", o);
    }

    static String urlDecode(String s) {
        try { return java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); } catch (Exception e) { return s; }
    }

    static String attrVal(String attrs, String name) {
        Matcher m = Pattern.compile("(?:^|\\s)" + name + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.CASE_INSENSITIVE).matcher(attrs);
        return m.find() ? (m.group(1) != null ? m.group(1) : m.group(2)) : null;
    }

    static String attr(String xml, String tag, String name) {
        Matcher m = Pattern.compile("<" + tag + "\\b([^>]*)>", Pattern.CASE_INSENSITIVE).matcher(xml);
        return m.find() ? attrVal(m.group(1), name) : null;
    }

    // ------------------------------------------------------------------ html -> blocks

    static final java.util.Set<String> BLOCK = new java.util.HashSet<>(java.util.Arrays.asList(
            "p", "div", "li", "ul", "ol", "tr", "table", "blockquote", "section", "article", "aside", "header", "footer", "pre", "dd", "dt",
            "h1", "h2", "h3", "h4", "h5", "h6", "figure", "figcaption", "caption", "hr", "body", "title"));

    static List<Block> blocks(String html) {
        List<Block> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int kind = 0, hOpen = 0;
        boolean inLi = false;
        int i = 0, n = html.length();
        // skip everything before <body
        Matcher bm = Pattern.compile("<body\\b[^>]*>", Pattern.CASE_INSENSITIVE).matcher(html);
        if (bm.find()) i = bm.end();
        while (i < n) {
            char c = html.charAt(i);
            if (c != '<') {
                int j = html.indexOf('<', i);
                if (j < 0) j = n;
                cur.append(html, i, j);
                i = j;
                continue;
            }
            if (html.startsWith("<!--", i)) { int e = html.indexOf("-->", i + 4); i = e < 0 ? n : e + 3; continue; }
            int e = html.indexOf('>', i);
            if (e < 0) break;
            String tag = html.substring(i + 1, e);
            i = e + 1;
            boolean close = tag.startsWith("/");
            String name = tag.replaceFirst("^/", "").split("[\\s/]", 2)[0].toLowerCase(Locale.ROOT);
            int colon = name.indexOf(':');
            if (colon >= 0) name = name.substring(colon + 1);
            if (!close && (name.equals("script") || name.equals("style") || name.equals("svg") || name.equals("nav") || name.equals("head"))) {
                int ce = indexOfIgnoreCase(html, "</" + name, i);
                if (ce < 0) { i = n; break; }
                int ge = html.indexOf('>', ce);
                i = ge < 0 ? n : ge + 1;
                continue;
            }
            if (name.equals("br")) { cur.append(' '); continue; }
            if (name.equals("img") || name.equals("image")) {
                String alt = attrVal(tag, "alt");   // a picture's caption is not read; only meaningful alt text of an inline word is dropped too
                continue;
            }
            if (BLOCK.contains(name)) {
                flush(out, cur, inLi ? 4 : kind);
                if (name.length() == 2 && name.charAt(0) == 'h' && Character.isDigit(name.charAt(1))) {
                    if (close) { kind = 0; hOpen = 0; }
                    else { int lv = name.charAt(1) - '0'; kind = lv <= 1 ? 1 : lv == 2 ? 2 : 3; hOpen = lv; }
                } else if (name.equals("li")) inLi = !close;
            }
        }
        flush(out, cur, inLi ? 4 : kind);
        return out;
    }

    static int indexOfIgnoreCase(String s, String what, int from) {
        return s.toLowerCase(Locale.ROOT).indexOf(what, from);
    }

    static void flush(List<Block> out, StringBuilder cur, int kind) {
        String t = clean(decode(cur.toString()));
        cur.setLength(0);
        if (t.isEmpty()) return;
        out.add(new Block(t, kind));
    }

    static String strip(String s) { return s.replaceAll("<[^>]*>", ""); }

    static String clean(String s) {
        return s.replace('\u00A0', ' ').replaceAll("[\\s\\u200B\\u200C\\u200D\\uFEFF]+", " ").trim();
    }

    static final Map<String, String> ENT = new HashMap<>();
    static {
        String[][] e = {{"amp", "&"}, {"lt", "<"}, {"gt", ">"}, {"quot", "\""}, {"apos", "'"}, {"nbsp", " "}, {"mdash", "\u2014"}, {"ndash", "\u2013"},
                {"hellip", "\u2026"}, {"rsquo", "\u2019"}, {"lsquo", "\u2018"}, {"rdquo", "\u201D"}, {"ldquo", "\u201C"}, {"bull", "\u2022"},
                {"copy", "\u00A9"}, {"eacute", "\u00E9"}, {"egrave", "\u00E8"}, {"agrave", "\u00E0"}, {"aacute", "\u00E1"}, {"uuml", "\u00FC"},
                {"ouml", "\u00F6"}, {"auml", "\u00E4"}, {"ccedil", "\u00E7"}, {"ntilde", "\u00F1"}, {"shy", ""}, {"times", "\u00D7"}, {"deg", "\u00B0"}};
        for (String[] x : e) ENT.put(x[0], x[1]);
    }

    static String decode(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String g = m.group(1), r = null;
            try {
                if (g.startsWith("#x") || g.startsWith("#X")) r = new String(Character.toChars(Integer.parseInt(g.substring(2), 16)));
                else if (g.startsWith("#")) r = new String(Character.toChars(Integer.parseInt(g.substring(1))));
                else r = ENT.get(g);
            } catch (Exception ignored) {}
            m.appendReplacement(b, Matcher.quoteReplacement(r == null ? m.group() : r));
        }
        m.appendTail(b);
        return b.toString();
    }

    // ------------------------------------------------------------------ characters: encoding and widths (WinAnsi + Times)

    /** The byte this character has in WinAnsiEncoding, or -1 when it cannot be shown (it is dropped). */
    static int win(char ch) {
        switch (ch) {
            case '\u2018': return 0x91;
            case '\u2019': return 0x92;
            case '\u201C': return 0x93;
            case '\u201D': return 0x94;
            case '\u2013': return 0x96;
            case '\u2014': return 0x97;
            case '\u2026': return 0x85;
            case '\u2022': return 0x95;
            case '\u00A0': return 32;
            case '\u2212': return '-';
            case '\u2010': case '\u2011': return '-';
            case '\u2032': return '\'';
            case '\u2033': return '"';
            default:
        }
        if (ch >= 32 && ch < 127) return ch;
        if (ch >= 0xA1 && ch <= 0xFF) return ch;
        String d = Normalizer.normalize(String.valueOf(ch), Normalizer.Form.NFD);
        char b = d.charAt(0);
        if (b >= 32 && b < 127) return b;
        return -1;
    }

    /** Advance width (1/1000 em) of the byte as drawn in Times-Roman. */
    static int width(int b) {
        if (b >= 32 && b < 127) return TW[b - 32];
        switch (b) {
            case 0x91: case 0x92: return 333;
            case 0x93: case 0x94: return 444;
            case 0x96: return 500;
            case 0x97: case 0x85: return 1000;
            case 0x95: return 350;
            default:
        }
        if (b >= 0xA1) {
            String d = Normalizer.normalize(String.valueOf((char) b), Normalizer.Form.NFD);
            char base = d.charAt(0);
            if (base >= 32 && base < 127) return TW[base - 32];
        }
        return 500;
    }

    /** Encodes a line as PDF string bytes (the part inside the parentheses). */
    static String encode(String s, int[] widthOut) {
        StringBuilder sb = new StringBuilder();
        int wsum = 0;
        for (int k = 0; k < s.length(); k++) {
            int b = win(s.charAt(k));
            if (b < 0) continue;
            wsum += width(b);
            if (b == '(' || b == ')' || b == '\\') sb.append('\\').append((char) b);
            else if (b < 32 || b > 126) sb.append('\\').append(String.format("%03o", b));
            else sb.append((char) b);
        }
        if (widthOut != null) widthOut[0] = wsum;
        return sb.toString();
    }

    static float measure(String s, float size, boolean bold) {
        int[] w = new int[1];
        encode(s, w);
        return w[0] * size / 1000f * (bold ? 1.08f : 1f);
    }

    /** Splits text into lines no wider than maxW (words are never cut unless one alone is wider than a line). */
    static List<String> wrap(String text, float size, boolean bold, float maxW) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) continue;
            while (measure(word, size, bold) > maxW) {   // a single word wider than the line: cut it
                int cut = word.length() - 1;
                while (cut > 1 && measure(word.substring(0, cut), size, bold) > maxW) cut--;
                if (line.length() > 0) { lines.add(line.toString()); line.setLength(0); }
                lines.add(word.substring(0, cut));
                word = word.substring(cut);
            }
            String tryLine = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && measure(tryLine, size, bold) > maxW) { lines.add(line.toString()); line.setLength(0); line.append(word); }
            else { line.setLength(0); line.append(tryLine); }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    // ------------------------------------------------------------------ layout + PDF writer

    static final class Writer {
        final String title;
        final List<byte[]> pages = new ArrayList<>();
        StringBuilder cs;      // the page being filled
        float y;               // baseline position of the next line, measured from the bottom
        int words;
        boolean pageHasText;

        Writer(String title) { this.title = title; }

        void newPage() {
            if (cs != null) pages.add(cs.toString().getBytes(StandardCharsets.ISO_8859_1));
            cs = new StringBuilder();
            y = H - MT;
            pageHasText = false;
        }

        void chapter(List<Block> blocks) {
            if (cs != null && pageHasText) newPage();
            if (cs == null) newPage();
            boolean first = true;
            for (Block b : blocks) {
                int k = b.kind;
                boolean head = k >= 1 && k <= 3;
                float size = k == 1 ? 21f : k == 2 ? 16f : k == 3 ? 13f : BODY;
                float lead = head ? size * 1.3f : LEAD;
                float maxW = W - ML - MR - (k == 4 ? 14 : 0);
                List<String> lines = wrap(b.text, size, head, maxW);
                if (lines.isEmpty()) continue;
                if (head && !first) y -= size * 0.9f;                 // air above a heading
                else if (head) y -= size * 0.4f;
                // a heading never ends a page alone; a paragraph does not leave one line at the page end
                float need = (head ? 3 : Math.min(lines.size(), 2)) * lead;
                if (pageHasText && y - need < MB) newPage();
                String font = head ? "/F2" : "/F1";
                for (int li = 0; li < lines.size(); li++) {
                    if (y - lead < MB && pageHasText) newPage();
                    y -= lead;
                    String txt = lines.get(li);
                    if (k == 4 && li == 0) txt = "\u2022 " + txt;
                    float x = ML + (k == 4 && li > 0 ? 14 : 0);
                    cs.append("BT ").append(font).append(' ').append(fmt(size)).append(" Tf 1 0 0 1 ").append(fmt(x)).append(' ').append(fmt(y)).append(" Tm (")
                            .append(encode(txt, null)).append(") Tj ET\n");
                    pageHasText = true;
                }
                y -= head ? size * 0.35f : PARA_GAP;
                words += b.text.split(" ").length;
                first = false;
            }
        }

        static String fmt(float f) { return String.format(Locale.ROOT, "%.2f", f); }

        void write(OutputStream os) throws IOException {
            if (cs != null) { pages.add(cs.toString().getBytes(StandardCharsets.ISO_8859_1)); cs = null; }
            int np = pages.size();
            // objects: 1 catalog, 2 pages, 3 F1, 4 F2, 5 info, then per page: page object, content stream
            List<Integer> offs = new ArrayList<>();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            Counter c = new Counter(o);
            c.put("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n");
            StringBuilder kids = new StringBuilder();
            for (int p = 0; p < np; p++) kids.append(6 + 2 * p).append(" 0 R ");
            offs.add(c.n); c.put("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
            offs.add(c.n); c.put("2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + np + " >>\nendobj\n");
            offs.add(c.n); c.put("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Times-Roman /Encoding /WinAnsiEncoding >>\nendobj\n");
            offs.add(c.n); c.put("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Times-Bold /Encoding /WinAnsiEncoding >>\nendobj\n");
            offs.add(c.n); c.put("5 0 obj\n<< /Title (" + encode(title.isEmpty() ? "Book" : title, null) + ") /Producer (Days Left) >>\nendobj\n");
            for (int p = 0; p < np; p++) {
                int po = 6 + 2 * p, co = po + 1;
                offs.add(c.n);
                c.put(po + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + (int) W + " " + (int) H + "] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents " + co + " 0 R >>\nendobj\n");
                offs.add(c.n);
                byte[] s = pages.get(p);
                c.put(co + " 0 obj\n<< /Length " + s.length + " >>\nstream\n");
                c.put(s);
                c.put("\nendstream\nendobj\n");
            }
            int xref = c.n;
            int total = offs.size() + 1;
            StringBuilder x = new StringBuilder("xref\n0 " + total + "\n0000000000 65535 f \n");
            for (int off : offs) x.append(String.format(Locale.ROOT, "%010d 00000 n \n", off));
            c.put(x.toString());
            c.put("trailer\n<< /Size " + total + " /Root 1 0 R /Info 5 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
            os.write(o.toByteArray());
            os.flush();
        }
    }

    static final class Counter {
        final ByteArrayOutputStream o;
        int n;
        Counter(ByteArrayOutputStream o) { this.o = o; }
        void put(String s) { put(s.getBytes(StandardCharsets.ISO_8859_1)); }
        void put(byte[] b) { o.write(b, 0, b.length); n += b.length; }
    }
}
