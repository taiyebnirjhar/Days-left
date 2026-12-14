package com.taiyeb.daysleft;

import java.util.*;

/** Host check for Transcript: window planning around a moving playhead, cleaning, lookup, search, storage. */
public class TranscriptCheck {
    static int fails;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }

    public static void main(String[] a) {
        // 1. planning order: under the playhead, ahead, behind, then idle forward, backward
        Transcript t = new Transcript();
        ok(t.next(95, 600, false) == 3, "first window is the one under the playhead");
        t.addWindow(3, "0\t4\thello there");
        ok(t.next(95, 600, false) == 4, "then the next one ahead");
        for (int k = 4; k <= 9; k++) t.addWindow(k, "1\t3\tx" + k);
        ok(t.next(95, 600, false) == 2, "ahead (180 s = 6 windows) done, then behind");
        t.addWindow(2, "1\t3\ty"); t.addWindow(1, "1\t3\tz");
        ok(t.next(95, 600, false) == -1, "zone done, nothing without idle");
        ok(t.zoneDone(95, 600), "zoneDone");
        ok(t.next(95, 600, true) == 10, "idle continues forward");
        // 2. a jump re-centres and finished windows are never repeated
        ok(t.next(500, 600, false) == 16, "jump: the new place first (window 16)");
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 100; i++) { int k = t.next(500, 600, true); if (k < 0) break; ok(seen.add(k), "window " + k + " handed out twice"); t.addWindow(k, ""); }
        ok(t.next(500, 600, true) == -1 && t.done.size() == 20, "whole 600 s file done: " + t.done.size());
        // 3. the end of the file: no window past the last one
        Transcript e = new Transcript();
        ok(e.next(599, 600, false) == 19, "last window");
        ok(e.next(700, 600, false) == 19, "playhead past the end is clamped");
        // 4. staying ahead of a 1x playhead on the phone: 10 s per window, 30 s of video per window
        Transcript s = new Transcript();
        double clock = 0, play = 0; int waits = 0; double firstText = -1;
        while (play < 1800) {
            int k = s.next(play, 3600, false);
            if (k >= 0) { clock += 10; s.addWindow(k, "0\t5\ttext " + k); if (firstText < 0) firstText = clock; }
            else clock += 1;
            double np = clock;               // the viewer watches in real time from t=0
            play = np;
            if (!s.covered(play)) waits++;
        }
        ok(firstText <= 10.5, "first text after one window");
        ok(waits <= 1, "the viewer waited " + waits + " ticks for text while watching at 1x");
        // 5. cleaning
        Transcript c = new Transcript();
        c.addWindow(0, "0\t2\t[BLANK_AUDIO]\n2\t4\t Thank you.\n4\t8\tThe  cat sat.\n8\t9\t(music)\n9\t12\tThe cat sat.\n12\t15\tOn the mat.");
        ok(c.lines.size() == 2, "junk removed, repeat dropped: " + c.lines.size());
        ok(c.lines.get(0).t.equals("The cat sat."), "spaces collapsed: " + c.lines.get(0).t);
        // re-running a window replaces it
        c.addWindow(0, "0\t3\tOnly this.");
        ok(c.lines.size() == 1 && c.lines.get(0).t.equals("Only this."), "window replaced");
        // times are offset by the window
        c.addWindow(2, "1\t4\tSixty one.");
        ok(Math.abs(c.lines.get(1).s - 61) < 0.01, "offset " + c.lines.get(1).s);
        // 6. lookup
        Transcript l = new Transcript();
        l.addWindow(0, "0\t5\talpha beta\n5\t9\tgamma delta\n12\t20\tepsilon");
        ok(l.indexAt(2) == 0 && l.indexAt(6) == 1 && l.indexAt(10.5) == 1, "indexAt inside / just after a line");
        ok(l.indexAt(14) == 2, "inside the third");
        ok(l.indexAt(28) == -1, "long after the last line");
        ok(l.indexAt(-1) == -1, "before the first");
        // 7. search wraps
        ok(l.find("DELTA", 0) == 1 && l.find("alpha", 1) == 0 && l.find("zzz", 0) == -1, "search");
        // 8. storage round trip
        Transcript r = Transcript.parse(l.serialize());
        ok(r.lines.size() == 3 && r.done.contains(0) && r.lines.get(1).t.equals("gamma delta"), "round trip");
        ok(Transcript.parse(null).lines.isEmpty() && Transcript.parse("garbage\n\tL\tx").lines.isEmpty(), "bad input is harmless");
        // 9. captions
        List<Transcript.Line> cl = new ArrayList<>(); cl.add(new Transcript.Line(0, 3, "a")); cl.add(new Transcript.Line(65, 70, "b"));
        Transcript cc = Transcript.ofCaptions(cl, 100);
        ok(cc.next(10, 100, true) == -1 && cc.indexAt(66) == 1, "captions are complete");
        System.out.println(fails == 0 ? "TranscriptCheck OK" : "TranscriptCheck FAILED " + fails);
        if (fails > 0) System.exit(1);
    }
}
