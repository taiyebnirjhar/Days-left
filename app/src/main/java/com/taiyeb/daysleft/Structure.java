package com.taiyeb.daysleft;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The layout of the book, as far as reading aloud needs it: where a title, a label, a list line, a quotation or a paragraph ends, and which
 * lines are running headers or page numbers. The PDF text has no such marks (no full stop after a title), but every word knows its box on the
 * page and how it was printed (size, bold), so lines, indents, gaps and display type can be read from that.
 *
 * Result: one byte per word. BREAK = a speech unit ends after this word (it becomes a sentence end, so the voice stops there and the marker
 * follows), HEAD = part of a title / display text, PARA = a paragraph ends here (a longer pause), LABEL = a short line on its own (byline,
 * contents line, list item), SKIP = a running header or a page number (not read).
 */
final class Structure {
    static final int BREAK = 1, HEAD = 2, PARA = 4, LABEL = 8, SKIP = 16, BULLET = 32;   // BULLET: the last word of a list item

    private static final class Line {
        int from, to, page;          // word range [from, to)
        float y, x0, x1, size, bold; // baseline, left, right (0..1 of the page), median size in points, share of bold words
        int words;
        boolean terminal, skip;
        String key = "";
    }

    static void apply(BookIndex bi, String[] tok, byte[] bits, short[] half) {
        if (bi.struct != null || tok == null || tok.length != bi.count()) return;
        byte[] st = analyse(bi, tok, bits, half);
        // English: nothing can end on 'of', 'the', 'and'... (a printed line that stops there, or a layout guess, is not a unit end)
        for (int j = 0; j < st.length; j++) {
            if ((st[j] & BREAK) == 0) continue;
            int jl = j;
            while (jl > 0 && tok[jl].isEmpty()) jl--;
            if (dangling(tok[jl])) st[j] &= ~(BREAK | PARA);
        }
        for (int j = 0; j < st.length; j++) if ((st[j] & BREAK) != 0) bi.flag[j] |= 1;
        for (int j = 0; j < st.length; j++) {
            if ((bi.flag[j] & 1) == 0 || (st[j] & BREAK) != 0) continue;
            int jl = j;
            while (jl > 0 && tok[jl].isEmpty()) jl--;
            if (dangling(tok[jl])) bi.flag[j] &= ~1;   // the printed text had a stop there ('... of Dr.'): same rule
        }
        // a full stop that is followed by a lower-case word is not a sentence end: '\"What is entropy?\" shrilled Jerrodette', 'p. cm.', 'et al. found'.
        // (a layout break stays: a title is followed by a capital anyway)
        for (int j = 0; j + 1 < st.length; j++) {
            if ((bi.flag[j] & 1) == 0) continue;   // nothing starts in lower case after a real end: that break was a wrong guess
            int jn = j + 1;
            while (jn + 1 < tok.length && tok[jn].isEmpty()) jn++;
            String nx = tok[jn];
            int q = 0;
            while (q < nx.length() && "\"'“‘(\u201C\u2018[".indexOf(nx.charAt(q)) >= 0) q++;
            if (q < nx.length() && Character.isLowerCase(nx.charAt(q))) bi.flag[j] &= ~1;
        }
        bi.struct = st;
        bi.rebuildSentences();
        skipNonProse(bi, tok, st);
        splitLong(bi, tok, st);
    }

    /**
     * What a person reading a book aloud leaves out: code, tables, formulas, index pages, a run of figures. Judged per spoken unit from its
     * words; titles, labels and figure/table captions are always read. Marks the words SKIP (the voice never sees them).
     */
    static void skipNonProse(BookIndex bi, String[] tok, byte[] st) {
        int n = bi.count(), from = 0;
        for (int j = 0; j < n; j++) {
            if (j != n - 1 && (bi.flag[j] & 1) == 0) continue;
            if (nonProse(tok, st, from, j)) for (int k = from; k <= j; k++) st[k] |= SKIP;
            from = j + 1;
        }
    }

    static final int LONG_UNIT = 60, CUT_MIN = 22, CUT_MAX = 50;

    /**
     * A spoken unit with no stop for 60+ words (a wall of text, a missing full stop) would be one very long call to the voice: seconds of
     * silence before it starts and a long wait to make. Such a unit is cut at a comma, semicolon or colon once it is 22+ words long (a person
     * takes a breath there), and at 50 words at the latest, never right after a word like 'of' or 'the'. Short and normal sentences are untouched.
     */
    static void splitLong(BookIndex bi, String[] tok, byte[] st) {
        int n = bi.count(), from = 0;
        for (int j = 0; j < n; j++) {
            if (j != n - 1 && (bi.flag[j] & 1) == 0) continue;
            int words = 0;
            for (int k = from; k <= j; k++) if (!tok[k].isEmpty() && (st[k] & SKIP) == 0) words++;
            if (words > LONG_UNIT) {
                int count = 0, lastCut = from;
                for (int k = from; k < j; k++) {
                    if (tok[k].isEmpty() || (st[k] & SKIP) != 0) continue;
                    count++;
                    String t = tok[k];
                    char c = t.charAt(t.length() - 1);
                    boolean soft = c == ',' || c == ';' || c == ':' || c == '\u2014';
                    boolean cut = count >= CUT_MIN && soft || count >= CUT_MAX;
                    if (cut && !dangling(t) && words - count >= 8) { bi.flag[k] |= 1; count = 0; lastCut = k + 1; }
                }
            }
            from = j + 1;
        }
        bi.rebuildSentences();
    }

    private static final java.util.regex.Pattern CAPTION = java.util.regex.Pattern.compile("^(Figure|Table|Example|Listing|Fig\\.)\\s*\\d.*");

    static String why = "";

    static boolean nonProse(String[] tok, byte[] st, int from, int to) {
        int words = 0, letters = 0, chars = 0, code = 0, digits = 0, odd = 0, commas = 0, plain = 0;
        StringBuilder text = new StringBuilder();
        String lastTok = "";
        for (int k = from; k <= to; k++) {
            if ((st[k] & (HEAD | LABEL)) != 0 && from == to) return false;
            String t = tok[k];
            if (t.isEmpty() || (st[k] & SKIP) != 0) continue;
            if (text.length() < 40) text.append(t).append(' ');
            lastTok = t;
            words++;
            boolean hasLetter = false, hasDigit = false, c = false, lowerThenUpper = false;
            for (int i = 0; i < t.length(); i++) {
                char ch = t.charAt(i);
                chars++;
                if (Character.isLetter(ch)) { letters++; hasLetter = true; if (i > 0 && Character.isUpperCase(ch) && Character.isLowerCase(t.charAt(i - 1))) lowerThenUpper = true; }
                else if (Character.isDigit(ch)) hasDigit = true;
                if ("_={}<>\\|^~`@#$".indexOf(ch) >= 0 && !(ch == '$' && i + 1 < t.length() && Character.isDigit(t.charAt(i + 1))) && !(ch == '#' && t.length() == 1)) c = true;
                if (ch == '(' && i > 0 && Character.isLetter(t.charAt(i - 1))) c = true;     // f(x), print(
                if (ch == ',' && i == t.length() - 1) commas++;
            }
            if (c || t.contains("()") || t.contains("[]") || (t.contains("/") && t.length() > 6 && !t.contains(" "))) code++;
            if (hasDigit && !hasLetter || (hasDigit && hasLetter && t.length() > 3 && !t.matches("(?i).*\\d(st|nd|rd|th|s|x|k|m|b|gb|mb|kb|tb|ms|hz)\\W*$"))) digits++;
            if (lowerThenUpper && t.length() > 4 && !t.matches("[A-Z][a-z]+[A-Z][a-z]+\\W*") && !t.matches("(?i).*(gpt|ai|ml|ocr|nlp|pdf|api)[A-Za-z]*")) odd++;
            if (t.matches("[\"“‘(]?[A-Za-z][A-Za-z’'-]*[,.;:!?”\")]*")) plain++;
        }
        if (words == 0) return false;
        if (CAPTION.matcher(text.toString().trim()).matches() && words <= 40) return false;
        if (words >= 3 && letters < 0.5 * chars) { why = "letters"; return true; } //
        if (words >= 2 && code >= Math.max(1, 0.25 * words)) { why = "code"; return true; } //
        if (words >= 20 && digits >= 0.3 * words && !terminal(lastTok)) { why = "digits"; return true; }
        if (words >= 60 && !terminal(lastTok)) { why = "list"; return true; }                  // a long run with no stop is a table or a list, not a sentence
        if (words >= 4 && digits >= 0.5 * words) { why = "digits"; return true; } //
        if (words >= 5 && odd >= 0.25 * words) { why = "odd"; return true; } //
        if (words >= 20 && commas >= 0.2 * words && !terminal(lastTok)) { why = "index"; return true; } //
        if (words >= 6 && plain < 0.35 * words) { why = "plain"; return true; } //
        return false;
    }

    private static final java.util.Set<String> DANGLING = new java.util.HashSet<>(java.util.Arrays.asList(
        "the", "a", "an", "of", "to", "in", "on", "at", "by", "for", "with", "from", "and", "or", "but", "nor", "as", "than", "that", "which", "who",
        "whose", "whom", "is", "are", "was", "were", "be", "been", "if", "because", "while", "into", "onto", "over", "under", "between", "about",
        "such", "its", "their", "his", "her", "our", "your", "my", "this", "these", "those", "per", "via", "like", "would", "could", "should", "will",
        "can", "may", "might", "must", "has", "have", "had", "do", "does", "did", "not", "so", "when", "where", "what", "how", "whether", "although", "though"));

    /** A word no phrase can end on, written without any punctuation after it. */
    static boolean dangling(String t) {
        if (t == null || t.isEmpty()) return false;
        char c = t.charAt(t.length() - 1);
        if (!Character.isLetter(c)) return false;
        return DANGLING.contains(t.toLowerCase());
    }

    static boolean terminal(String t) {
        int e = t.length();
        while (e > 0 && "\"'”’)]»*".indexOf(t.charAt(e - 1)) >= 0) e--;
        if (e == 0) return false;
        char c = t.charAt(e - 1);
        return c == '.' || c == '?' || c == '!' || c == '…';
    }

    static byte[] analyse(BookIndex bi, String[] tok, byte[] bits, short[] half) {
        int n = bi.count();
        byte[] st = new byte[n];
        List<Line> lines = new ArrayList<>();
        // ---- lines of every page
        for (int p = 0; p < bi.pages; p++) {
            int s = bi.pageStart[p], e = bi.pageStart[p + 1];
            int from = s;
            for (int j = s + 1; j <= e; j++) {
                boolean cut = j == e;
                if (!cut) {
                    float y = bi.box[j * 4 + 3], py = bi.box[(j - 1) * 4 + 3];
                    float h = Math.max(bi.box[j * 4 + 3] - bi.box[j * 4 + 1], bi.box[(j - 1) * 4 + 3] - bi.box[(j - 1) * 4 + 1]);
                    if (Math.abs(y - py) > 0.55f * h) cut = true;
                }
                if (cut) { if (j > from) lines.add(makeLine(bi, tok, bits, half, p, from, j)); from = j; }
            }
        }
        if (lines.isEmpty()) return st;
        // ---- body type size and how much of the book is bold
        Map<Integer, Integer> hist = new HashMap<>();
        long boldWords = 0, allWords = 0;
        for (Line l : lines) if (l.words >= 6) { hist.merge(Math.round(l.size), l.words, Integer::sum); boldWords += Math.round(l.bold * l.words); allWords += l.words; }
        int bodyKey = 12, best = -1;
        for (Map.Entry<Integer, Integer> en : hist.entrySet()) if (en.getValue() > best) { best = en.getValue(); bodyKey = en.getKey(); }
        float body = bodyKey;
        boolean boldBook = allWords > 0 && boldWords * 1.0 / allWords > 0.3;
        // ---- running headers/footers and page numbers: the first and last line of a page that come back on many pages
        Map<String, Integer> seen = new HashMap<>();
        List<Line> edge = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            boolean first = i == 0 || lines.get(i - 1).page != l.page, last = i == lines.size() - 1 || lines.get(i + 1).page != l.page;
            if ((first || last) && l.words <= 12) { edge.add(l); seen.merge(l.key, 1, Integer::sum); }
            if (l.key.isEmpty() || isPageNumber(l, tok)) l.skip = true;
        }
        // a promotional or legal line printed on many pages (not only at the edges): 'Install Bookey App to Unlock Full Text and Audio'
        Map<String, Integer> all = new HashMap<>();
        for (Line l : lines) if (l.words >= 5 && l.words <= 16 && !l.key.isEmpty()) all.merge(l.key, 1, Integer::sum);
        int repeat = 3;   // an identical 5+ word line without a stop, on 3 or more pages, is boilerplate (prose never wraps the same way twice)
        for (Line l : lines) if (l.words >= 5 && l.words <= 16 && all.getOrDefault(l.key, 0) >= repeat && !l.terminal) l.skip = true;
        int minPages = Math.max(3, bi.pages / 6);
        for (Line l : edge) if (!l.key.isEmpty() && seen.get(l.key) >= minPages) l.skip = true;
        // ---- classify page by page
        int i = 0;
        while (i < lines.size()) {
            int pEnd = i;
            while (pEnd < lines.size() && lines.get(pEnd).page == lines.get(i).page) pEnd++;
            classifyPage(bi, tok, st, lines.subList(i, pEnd), body, boldBook);
            i = pEnd;
        }
        for (Line l : lines) if (l.skip) for (int j = l.from; j < l.to; j++) st[j] |= SKIP;
        // a running header printed letter by letter ('T H E A L M A N A C K O F N A V A L') that landed inside a sentence, with its page number
        for (int j = 0; j < n; ) {
            int e = j;
            while (e < n && tok[e].length() == 1 && Character.isUpperCase(tok[e].charAt(0))) e++;
            if (e - j >= 6) {
                int a = j, b = e;
                while (a > 0 && tok[a - 1].matches("\\d{1,4}")) a--;
                while (b < n && tok[b].matches("\\d{1,4}")) b++;
                for (int k = a; k < b; k++) st[k] |= SKIP;
                j = b;
            } else j = Math.max(e, j + 1);
        }
        return st;
    }

    private static boolean isPageNumber(Line l, String[] tok) {
        if (l.words > 3) return false;
        int letters = 0;
        for (int j = l.from; j < l.to; j++) for (int k = 0; k < tok[j].length(); k++) if (Character.isLetter(tok[j].charAt(k))) letters++;
        return letters == 0 || (l.words == 1 && letters <= 4 && tok[l.from].toLowerCase().matches("[ivxlcdm]+\\.?"));
    }

    private static Line makeLine(BookIndex bi, String[] tok, byte[] bits, short[] half, int page, int from, int to) {
        Line l = new Line();
        l.page = page; l.from = from; l.to = to; l.words = to - from;
        l.y = bi.box[from * 4 + 3];
        l.x0 = 1e9f; l.x1 = -1e9f;
        float[] sz = new float[to - from];
        int bold = 0;
        StringBuilder key = new StringBuilder();
        String last = "";
        for (int j = from; j < to; j++) {
            l.x0 = Math.min(l.x0, bi.box[j * 4]); l.x1 = Math.max(l.x1, bi.box[j * 4 + 2]);
            sz[j - from] = half[j] / 2f;
            if ((bits[j] & 1) != 0) bold++;
            for (int k = 0; k < tok[j].length(); k++) { char c = tok[j].charAt(k); if (Character.isLetter(c)) key.append(Character.toLowerCase(c)); }
            if (!tok[j].isEmpty()) last = tok[j];
        }
        Arrays.sort(sz);
        l.size = sz[sz.length / 2];
        l.bold = bold / (float) (to - from);
        l.terminal = terminal(last);
        l.key = key.toString();
        return l;
    }

    private static void classifyPage(BookIndex bi, String[] tok, byte[] st, List<Line> pg, float body, boolean boldBook) {
        // the page's own measure: left margin, right edge and line pitch from its body lines
        List<Float> lefts = new ArrayList<>(), rights = new ArrayList<>(), pitches = new ArrayList<>();
        Line prevBody = null;
        for (Line l : pg) {
            if (l.skip || l.words < 6 || Math.abs(l.size - body) > body * 0.12f) { prevBody = null; continue; }
            lefts.add(l.x0); rights.add(l.x1);
            if (prevBody != null && l.y > prevBody.y) pitches.add(l.y - prevBody.y);
            prevBody = l;
        }
        float margin = percentile(lefts, 0.2f, 0.1f), right = percentile(rights, 0.9f, 0.9f), pitch = percentile(pitches, 0.5f, 0.02f);
        Line prev = null, item = null;   // item = the bullet line of the list item being read
        int displayEnd = -1;
        for (int k = 0; k < pg.size(); k++) {
            Line l = pg.get(k);
            if (l.skip) { if (item != null && prev != null) st[prev.to - 1] |= BREAK | BULLET | PARA; item = null; prev = null; continue; }
            boolean display = l.size >= body * 1.25f;
            boolean headBold = !display && !boldBook && l.bold >= 0.8f && l.words <= 14 && !l.terminal && l.size >= body * 0.95f;
            boolean alone = prev == null || prev.terminal || (pitch > 0 && l.y - prev.y > 1.45f * pitch);
            boolean nextBreaks = k + 1 >= pg.size() || pg.get(k + 1).skip || (pitch > 0 && pg.get(k + 1).y - l.y > 1.45f * pitch)
                    || pg.get(k + 1).x0 > margin + 0.015f || pg.get(k + 1).size >= body * 1.25f || (pg.get(k + 1).words <= 10 && pg.get(k + 1).x1 < right - 0.08f && Character.isUpperCase(firstLetter(bi, tok, pg.get(k + 1))));
            boolean short_ = alone && nextBreaks && !l.terminal && l.words <= 10 && l.x1 < right - 0.08f && !display && !headBold;
            if (isBullet(tok, l) && !display) {
                // a list item: it ends where the next bullet starts, or where a line comes back to the margin
                if (prev != null) st[prev.to - 1] |= BREAK | (item != null ? BULLET : 0);
                item = l; prev = l;
                continue;
            }
            if (item != null && prev != null) {
                boolean cont = l.x0 > item.x0 + 0.008f && !(pitch > 0 && l.y - prev.y > 1.45f * pitch) && !display && !headBold;
                if (cont) { prev = l; continue; }   // the item goes on (a wrapped line): no break here, whatever the indent looks like
                st[prev.to - 1] |= BREAK | BULLET | PARA;   // the list ends
                item = null;
            }
            if (display || headBold || short_) {
                if (prev != null) st[prev.to - 1] |= BREAK | (prev.terminal ? PARA : 0);   // whatever came before ends here
                Line cur = l;
                int hf = display || headBold ? HEAD : LABEL;
                for (int j = l.from; j < l.to; j++) st[j] |= hf;
                // a display block is one unit with the lines that follow in the same type
                if (display) {
                    while (k + 1 < pg.size() && !pg.get(k + 1).skip && pg.get(k + 1).size >= body * 1.25f && Math.abs(pg.get(k + 1).size - l.size) < 1.5f) {
                        k++; cur = pg.get(k);
                        for (int j = cur.from; j < cur.to; j++) st[j] |= HEAD;
                    }
                }
                st[cur.to - 1] |= BREAK | PARA;
                prev = null;
                continue;
            }
            if (prev != null) {
                boolean gap = pitch > 0 && l.y - prev.y > 1.45f * pitch;
                boolean indent = l.x0 > margin + 0.015f && l.x0 < margin + 0.15f && prev.x0 < l.x0 - 0.015f && (prev.terminal || prev.x1 < right - 0.05f);
                if ((gap || indent) && (prev.terminal || prev.x1 < right - 0.05f)) st[prev.to - 1] |= BREAK | PARA;
            }
            prev = l;
        }
        if (item != null && prev != null) st[prev.to - 1] |= BREAK | BULLET | PARA;   // the page ends inside a list
    }

    /** A line that starts with a list bullet (kept on its first printed word by the extraction). */
    private static boolean isBullet(String[] tok, Line l) {
        String t = tok[l.from];
        return !t.isEmpty() && "\u2022\u25E6\u25AA\u25AB\u25CF\u25CB\u2023\u2043\u25A0\u25A1\u25C6\u25C7\u25BA\u25B6\u2219\u00B7\uF0B7\uF0A7\uF0D8".indexOf(t.charAt(0)) >= 0;
    }

    private static char firstLetter(BookIndex bi, String[] tok, Line l) {
        for (int j = l.from; j < l.to; j++) for (int i = 0; i < tok[j].length(); i++) if (Character.isLetter(tok[j].charAt(i))) return tok[j].charAt(i);
        return 'x';
    }

    private static float percentile(List<Float> v, float q, float dflt) {
        if (v.isEmpty()) return dflt;
        List<Float> s = new ArrayList<>(v);
        java.util.Collections.sort(s);
        return s.get(Math.min(s.size() - 1, (int) (q * s.size())));
    }
}
