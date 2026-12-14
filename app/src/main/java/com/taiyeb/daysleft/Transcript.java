package com.taiyeb.daysleft;

import java.util.*;

/**
 * The words of one video / audio file with the time each phrase was spoken. Pure Java (host test tests/host/TranscriptCheck.java).
 * The file is cut into fixed windows of WIN seconds (window k = [k*WIN, (k+1)*WIN)); a window is transcribed once, ever, and
 * remembered, so the work is only what the viewer needed and nothing is repeated after a jump or a restart.
 */
final class Transcript {
    static final double WIN = 30;
    /** Seconds the transcript is kept ahead of / behind the playhead before it works on anything else. */
    static final double AHEAD = 180, BEHIND = 40;

    static final class Line {
        final double s, e;
        final String t;
        Line(double s, double e, String t) { this.s = s; this.e = e; this.t = t; }
    }

    final List<Line> lines = new ArrayList<>();
    final TreeSet<Integer> done = new TreeSet<>();
    /** Bumped on every change, so a screen knows when to redraw. */
    int version;

    static int windowOf(double sec) { return (int) Math.floor(Math.max(0, sec) / WIN); }

    synchronized boolean has(int k) { return done.contains(k); }
    synchronized boolean covered(double sec) { return done.contains(windowOf(sec)); }

    /**
     * The next window to transcribe: the one under the playhead, then up to AHEAD seconds after it, then up to BEHIND before it,
     * and only then (idle) the rest of the file forward, then backward. -1 = nothing left. total <= 0 = length unknown (no limit forward).
     */
    synchronized int next(double playhead, double total, boolean idleToo) {
        int last = total > 0 ? windowOf(Math.max(0, total - 0.001)) : Integer.MAX_VALUE;
        int k0 = Math.min(windowOf(playhead), last);
        int ahead = (int) Math.ceil(AHEAD / WIN), behind = (int) Math.ceil(BEHIND / WIN);
        for (int k = k0; k <= Math.min(last, k0 + ahead); k++) if (!has(k)) return k;
        for (int k = k0 - 1; k >= Math.max(0, k0 - behind); k--) if (!has(k)) return k;
        if (!idleToo) return -1;
        if (last == Integer.MAX_VALUE) last = k0 + 4000;
        for (int k = k0 + ahead + 1; k <= last; k++) if (!has(k)) return k;
        for (int k = k0 - behind - 1; k >= 0; k--) if (!has(k)) return k;
        return -1;
    }

    /** True when everything around the playhead (the zone next() works on first) is transcribed. */
    synchronized boolean zoneDone(double playhead, double total) { return next(playhead, total, false) < 0; }

    synchronized int size() { return lines.size(); }
    synchronized Line lineAt(int i) { return lines.get(i); }

    /** A copy of the lines, safe to read while the service adds windows. */
    synchronized List<Line> snapshot() { return new ArrayList<>(lines); }

    /** Whisper's own non-speech tags and the stock phrases it invents on silence. */
    static boolean junk(String t) {
        String x = t.trim().toLowerCase(Locale.ROOT);
        if (x.isEmpty()) return true;
        if (x.matches("^[\\[(*♪].*[\\])*♪]$") && x.length() < 40) return true;   // [BLANK_AUDIO], (music), *applause*, ♪
        return x.matches("^(thank you\\.?|thanks for watching\\.?|you|bye\\.?|\\.+)$");
    }

    /**
     * Adds the result of one window. raw = lines of "start<TAB>end<TAB>text" with times counted from the start of the window.
     * Replaces whatever was stored for that window, so running it twice gives the same transcript.
     */
    synchronized void addWindow(int k, String raw) {
        double a = k * WIN, b = a + WIN;
        lines.removeIf(l -> l.s >= a - 1e-6 && l.s < b - 1e-6);
        List<Line> add = new ArrayList<>();
        if (raw != null) for (String ln : raw.split("\n")) {
            String[] p = ln.split("\t", 3);
            if (p.length < 3) continue;
            String t = p[2].trim().replaceAll("\\s+", " ");
            if (junk(t)) continue;
            double s, e;
            try { s = a + Double.parseDouble(p[0].trim()); e = a + Double.parseDouble(p[1].trim()); } catch (NumberFormatException x) { continue; }
            s = Math.max(a, Math.min(b - 0.01, s));
            e = Math.max(s + 0.2, Math.min(b + 5, e));
            // the same phrase twice in a row (a repeated hallucination) is kept once
            if (!add.isEmpty() && add.get(add.size() - 1).t.equalsIgnoreCase(t)) continue;
            add.add(new Line(s, e, t));
        }
        lines.addAll(add);
        lines.sort((x, y) -> Double.compare(x.s, y.s));
        done.add(k);
        version++;
    }

    /** Index of the line being spoken at sec (the last one that started, if sec is not past its end by more than 4 s), else -1. */
    synchronized int indexAt(double sec) {
        int lo = 0, hi = lines.size() - 1, r = -1;
        while (lo <= hi) { int m = (lo + hi) >>> 1; if (lines.get(m).s <= sec + 0.05) { r = m; lo = m + 1; } else hi = m - 1; }
        if (r < 0) return -1;
        Line l = lines.get(r);
        return sec <= l.e + 4 ? r : -1;
    }

    /** First line after `from` (wrapping round) whose text contains q, ignoring case; -1 if none. */
    synchronized int find(String q, int from) {
        String x = q.trim().toLowerCase(Locale.ROOT);
        if (x.isEmpty() || lines.isEmpty()) return -1;
        int n = lines.size();
        for (int i = 1; i <= n; i++) {
            int j = ((from + i) % n + n) % n;
            if (lines.get(j).t.toLowerCase(Locale.ROOT).contains(x)) return j;
        }
        return -1;
    }

    // ---- storage: "W<TAB>k" per finished window, "L<TAB>start<TAB>end<TAB>text" per line
    synchronized String serialize() {
        StringBuilder b = new StringBuilder();
        for (int k : done) b.append("W\t").append(k).append('\n');
        for (Line l : lines) b.append("L\t").append(String.format(Locale.US, "%.2f", l.s)).append('\t').append(String.format(Locale.US, "%.2f", l.e)).append('\t').append(l.t.replace('\t', ' ').replace('\n', ' ')).append('\n');
        return b.toString();
    }

    static Transcript parse(String s) {
        Transcript t = new Transcript();
        if (s == null) return t;
        for (String ln : s.split("\n")) {
            String[] p = ln.split("\t", 4);
            try {
                if (p[0].equals("W") && p.length >= 2) t.done.add(Integer.parseInt(p[1]));
                else if (p[0].equals("L") && p.length == 4) t.lines.add(new Line(Double.parseDouble(p[1]), Double.parseDouble(p[2]), p[3]));
            } catch (NumberFormatException ignored) {}
        }
        t.lines.sort((x, y) -> Double.compare(x.s, y.s));
        return t;
    }

    /** Whole captions (YouTube): every line at once, no windows. */
    static Transcript ofCaptions(List<Line> ls, double total) {
        Transcript t = new Transcript();
        t.lines.addAll(ls);
        t.lines.sort((x, y) -> Double.compare(x.s, y.s));
        int last = total > 0 ? windowOf(total) : (t.lines.isEmpty() ? 0 : windowOf(t.lines.get(t.lines.size() - 1).e));
        for (int k = 0; k <= last; k++) t.done.add(k);
        return t;
    }
}
