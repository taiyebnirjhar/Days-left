package com.taiyeb.daysleft;

import java.util.*;

/** Simulates the whole sync (fake narrator + noisy fake speech recogniser) and reports cost and accuracy. */
public class SyncSim {
    static Random rnd;
    static String[] book; static double[] tw; static int N;
    static double total;

    static double introSec = 30;
    static void build(long seed, double hours, double sttSpeed) {
        rnd = new Random(seed);
        N = (int) (hours * 3600 * 2.6);
        book = new String[N]; tw = new double[N];
        int V = 8000;
        double[] cum = new double[V]; double s = 0;
        for (int i = 0; i < V; i++) { s += 1.0 / (i + 8); cum[i] = s; }
        for (int i = 0; i < N; i++) { double x = rnd.nextDouble() * s; int lo = 0, hi = V - 1; while (lo < hi) { int m = (lo + hi) / 2; if (cum[m] < x) lo = m + 1; else hi = m; } book[i] = "w" + lo; }
        double t = introSec;                 // intro music / publisher text that is not in the book
        double pace = 2.6;
        for (int i = 0; i < N; i++) {
            if (i % 400 == 0) pace = Math.max(1.8, Math.min(3.4, pace + rnd.nextGaussian() * 0.25));
            t += 1.0 / pace * (0.7 + 0.6 * rnd.nextDouble());
            if (i % 14 == 13) t += 0.5 + rnd.nextDouble() * 0.6;      // sentence pause
            if (i % 2500 == 2499) t += 8;                              // chapter gap
            tw[i] = t;
        }
        total = t + 20;
    }

    /** Fake speech-to-text for audio [start, start+len]. */
    static void hear(double start, double len, List<String> w, List<Double> t) {
        int i = Arrays.binarySearch(tw, start);
        if (i < 0) i = -i - 1;
        for (; i < N && tw[i] < start + len; i++) {
            if (rnd.nextDouble() < 0.05) continue;
            String x = rnd.nextDouble() < 0.12 ? "w" + rnd.nextInt(8000) : book[i];
            w.add(x); t.add(tw[i] + rnd.nextGaussian() * 0.4);
        }
    }

    static boolean outro;   // audio after the last book word holds speech that is not in the book (a publisher outro)
    static void hearOutro(double start, double len, List<String> w, List<Double> t) {
        if (!outro) return;
        for (double x = Math.max(start, tw[N - 1] + 1); x < start + len; x += 0.4) { w.add("w" + rnd.nextInt(8000)); t.add(x); }
    }

    static int trueWordAt(double t) { int i = Arrays.binarySearch(tw, t); if (i < 0) i = -i - 1; return Math.min(i, N - 1); }

    static double[] accuracy(Alignment al) {
        Random r = new Random(5);
        int n = 3000, known = 0; double errSum = 0; List<Double> errs = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            double t = 30 + r.nextDouble() * (total - 50);
            int w = al.wordAtTime(t);
            if (w < 0) continue;
            known++;
            double est = al.timeOfWord(Math.max(0, Math.min(N - 1, trueWordAt(t))));
            // error in seconds: where the app thinks the word is spoken vs. where it truly is
            double e = est < 0 ? 99 : Math.abs(est - tw[trueWordAt(t)]);
            errs.add(e);
        }
        Collections.sort(errs);
        double med = errs.isEmpty() ? -1 : errs.get(errs.size() / 2), p95 = errs.isEmpty() ? -1 : errs.get((int) (errs.size() * 0.95));
        return new double[]{known * 100.0 / n, med, p95};
    }

    static Alignment snapshot(SyncPlanner p) {
        List<int[]> w = new ArrayList<>(); List<Double> t = new ArrayList<>();
        for (Map.Entry<Double, Integer> e : p.anchors.entrySet()) { w.add(new int[]{e.getValue()}); t.add(e.getKey()); }
        return Alignment.fromPoints(w, t);
    }

    static int calls;       // speech-model calls: the real cost unit (one call = one 30 s window, about 10 s on the phone with the tiny model)
    static double listened;
    static final Map<Long, Integer> startCount = new HashMap<>();   // how often each probe start was asked for
    static double lastCost;   // seconds the last call would take on the phone (speech 2.0 + 0.17/s of audio, decode 0.9 per piece)
    static boolean realCost;

    /** Runs one batch (up to 3 short pieces spliced into one model call). Returns false when there is nothing to do. */
    static boolean step(SyncPlanner p, Aligner al) {
        List<SyncPlanner.Req> b = p.nextBatch(3);
        if (b.isEmpty()) return false;
        calls++;
        double audio = 0; for (SyncPlanner.Req r0 : b) audio += r0.len;
        lastCost = 2.0 + 0.17 * audio + 0.9 * b.size();
        for (SyncPlanner.Req r : b) {
            startCount.merge(Math.round(r.start * 10), 1, Integer::sum);
            List<String> w = new ArrayList<>(); List<Double> t = new ArrayList<>();
            hear(r.start, r.len, w, t);
            hearOutro(r.start, r.len, w, t);
            double[] tt = new double[t.size()]; for (int i = 0; i < tt.length; i++) tt[i] = t.get(i);
            r.heard = w.size();
            p.feed(r, al.align(w.toArray(new String[0]), tt, r.lo, r.hi));
            listened += r.len;
        }
        return true;
    }

    public static void main(String[] a) {
        double hours = a.length > 0 ? Double.parseDouble(a[0]) : 9.7;
        double callSec = a.length > 1 ? Double.parseDouble(a[1]) : 10;   // seconds per model call on the phone: ~10 tiny, ~26 base
        int bad = 0;

        // ---- 1. window sync around the playhead, then play on and jump around ----
        for (long seed = 1; seed <= 3; seed++) {
            build(seed, hours, callSec);
            int[] ps = {0, N};
            Aligner al = new Aligner(new BookIndex(book, ps, new float[N * 4], new byte[N]));
            double pos = 0.37 * total;
            SyncPlanner p = new SyncPlanner(total, pos, N, new int[0], new double[0]);
            p.reach = Double.parseDouble(System.getProperty("reach", "600"));
            calls = 0; listened = 0;
            int firstCalls = -1;
            while (step(p, al)) { if (firstCalls < 0 && p.anchorCount() > 0) firstCalls = calls; if (calls > 3000) break; }
            double[] ac = accuracy(snapshot(p));
            double[] wa = windowAcc(snapshot(p), pos);
            System.out.printf("window sync seed %d: first anchors after %d call(s) (~%.0f s); whole +-10 min window after %d calls (~%.0f s); near playhead mapped %.0f%%, worst error %.1f s%n",
                    seed, firstCalls, firstCalls * callSec, calls, calls * callSec, wa[0], wa[1]);
            if (wa[0] < 95 || wa[1] > 10) bad++;
        }

        // ---- 1b. two rings, like the service: ring +-150 s first, then widen to +-600 s (this once silently did nothing) ----
        build(31, hours, callSec);
        {
            int[] ps1 = {0, N};
            Aligner al1 = new Aligner(new BookIndex(book, ps1, new float[N * 4], new byte[N]));
            double pos = 0.37 * total;
            SyncPlanner p = new SyncPlanner(total, pos, N, new int[0], new double[0]);
            p.reach = 150;
            calls = 0; listened = 0;
            while (step(p, al1)) if (calls > 3000) break;
            int ringCalls = calls;
            double[] ring = windowAcc(snapshot(p), pos);
            p.widen(600);
            while (step(p, al1)) if (calls > 3000) break;
            double[] wide = windowAcc(snapshot(p), pos);
            System.out.printf("two rings: ring +-150 s after %d calls; widened to +-600 s after %d more calls; mapped within +-600 s: %.0f%% (was %.0f%% after the ring)%n", ringCalls, calls - ringCalls, wide[0], ring[0]);
            if (wide[0] < 95) bad++;
        }

        // ---- 1b2. the progress number: the share of the WHOLE book that is linked. It must only grow (also across playhead jumps and the staged widening
        // 150 s -> 600 s -> whole book), reach 100% when the planner has nothing left to do, and the whole book must be done in a sensible number of calls ----
        {
            build(71, hours, callSec);
            int[] ps5 = {0, N};
            Aligner al5 = new Aligner(new BookIndex(book, ps5, new float[N * 4], new byte[N]));
            double playhead = 0.4 * total;
            SyncPlanner p = new SyncPlanner(total, playhead, N, new int[0], new double[0]);
            p.dense = true;
            double[] stages = {150, 600, Double.POSITIVE_INFINITY};
            int stage = 0; p.reach = stages[0];
            double last = 0, worstDrop = 0; int callsDone = 0, jumps = 0; boolean idle = false; java.util.Random jr = new java.util.Random(7);
            long cs0 = calls;
            for (int i = 0; i < 4000 && !idle; i++) {
                if (i % 40 == 39) { playhead = jr.nextDouble() * (total - 100); jumps++; }   // the user jumps somewhere else
                playhead += 3;
                p.recenter(playhead);
                boolean work = step(p, al5);
                if (!work) { if (stage < stages.length - 1) { stage++; p.widen(stages[stage]); p.dense = true; } else idle = true; }
                else callsDone++;
                double c = p.coverage();
                worstDrop = Math.max(worstDrop, last - c);
                last = c;
            }
            System.out.printf("whole book (%.1f h) with %d playhead jumps: linked in %d speech calls (~%.0f min on the phone at ~9 s a call), progress ended at %.1f%%, largest drop %.4f%%%n",
                    hours, jumps, callsDone, callsDone * 9 / 60.0, last * 100, worstDrop * 100);
            if (worstDrop > 1e-9) { System.out.println("  BAD: the progress number went down"); bad++; }
            if (!idle || last < 0.95) { System.out.println("  BAD: the whole book was not linked (idle " + idle + ", " + last * 100 + "%)"); bad++; }
        }

        // ---- 1c. press play on an unsynced book and listen: how soon is the highlight there, and is it right? ----
        SyncPlanner.DENSE_NEAR = Double.parseDouble(System.getProperty("dn", "20"));
        SyncPlanner.NEAR_AHEAD = Double.parseDouble(System.getProperty("na", "150"));
        SyncPlanner.PROBE = Double.parseDouble(System.getProperty("probe", "9"));
        double sumFirstSec = 0; double sumFirst = 0, sumAvail = 0; int runs = 0, wrongAll = 0, shownAll = 0; double worstAll = 0; List<Double> allErrs = new ArrayList<>();
        for (long seed = 41; seed <= 45; seed++) {
            build(seed, hours, callSec);
            int[] ps2 = {0, N};
            Aligner al2 = new Aligner(new BookIndex(book, ps2, new float[N * 4], new byte[N]));
            double playhead = 0.37 * total;
            SyncPlanner p = new SyncPlanner(total, playhead, N, new int[0], new double[0]);
            p.reach = 150; p.dense = true;
            int firstShow = -1, shown = 0, seen = 0; boolean widened = false; double elapsed = 0, firstShowSec = -1;
            for (int i = 0; i < 100; i++) {
                p.recenter(playhead);
                boolean work = step(p, al2);          // one speech call; the audio plays on meanwhile
                if (!work && !widened) { p.widen(600); widened = true; }
                playhead += work ? lastCost : 2;
                elapsed += work ? lastCost : 2;
                p.recenter(playhead);
                Alignment fa = snapshot(p);
                boolean show = fa.gapAt(playhead) <= 25;
                if (show && firstShow < 0) { firstShow = i + 1; firstShowSec = elapsed; }
                if (firstShow >= 0 && i >= firstShow + 4) {
                    seen++;
                    if (show) {
                        shown++;
                        int w = trueWordAt(playhead);
                        double est = fa.timeOfWord(w);
                        double e = est < 0 ? 99 : Math.abs(est - tw[w]);
                        allErrs.add(e); worstAll = Math.max(worstAll, e);
                        if (e > 2.5) wrongAll++;
                        shownAll++;
                    }
                }
            }
            sumFirstSec += firstShowSec < 0 ? 999 : firstShowSec; sumFirst += firstShow < 0 ? 999 : firstShow; sumAvail += seen == 0 ? 0 : shown * 100.0 / seen; runs++;
        }
        Collections.sort(allErrs);
        double med = allErrs.isEmpty() ? -1 : allErrs.get(allErrs.size() / 2), p95 = allErrs.isEmpty() ? -1 : allErrs.get((int) (allErrs.size() * 0.95));
        System.out.printf("press play on an unsynced book (probe %.0f s, dense %.0f s, ahead %.0f s): first highlight after %.1f calls (~%.0f s on the phone), then available %.0f%% of the time, wrong (>2.5 s) %d of %d, median error %.2f s, 95th pct %.2f s, worst %.1f s%n",
                SyncPlanner.PROBE, SyncPlanner.DENSE_NEAR, SyncPlanner.NEAR_AHEAD, sumFirst / runs, sumFirstSec / runs, sumAvail / runs, wrongAll, shownAll, med, p95, worstAll);
        if (sumFirst / runs > 6 || sumAvail / runs < 90 || wrongAll * 100 > Math.max(1, shownAll) * 3) bad++;
        SyncPlanner.DENSE_NEAR = 20; SyncPlanner.NEAR_AHEAD = 150; SyncPlanner.PROBE = 9;

        // ---- 1e. real-life log (v3.37): the audio opens with 7 minutes that are NOT in the book (other edition, publisher text); the playhead sits at 3 s.
        // The first seeds find nothing; one seed far ahead matches. v3.37 started over at the playhead after every call (a "jump"), re-listened to the same 3 probes
        // for ever and showed 47% progress for nothing. Now: no repeated probes, the island is mapped, no 'lost', and the highlight appears once the playhead reaches the book. ----
        for (int pausedRun = 0; pausedRun < 2; pausedRun++) {
            boolean paused = pausedRun == 1;   // the real log: the player stood still at 21 s while the sync listened
            introSec = 420;
            build(61, hours, callSec);
            int[] ps4 = {0, N};
            Aligner al4 = new Aligner(new BookIndex(book, ps4, new float[N * 4], new byte[N]));
            double playhead = 3;
            SyncPlanner p = new SyncPlanner(total, playhead, N, new int[0], new double[0]);
            p.reach = 150; p.dense = true;
            startCount.clear(); int nCalls = 0, firstShow = -1; boolean widened = false;
            for (int i = 0; i < 300; i++) {
                p.recenter(playhead);
                boolean work = step(p, al4);
                if (work) nCalls++;
                if (!work && !widened) { p.widen(600); widened = true; }
                if (p.lost) break;
                if (!paused) playhead += work ? lastCost : 2;
                p.recenter(playhead);
                if (snapshot(p).gapAt(playhead) <= 25 && firstShow < 0) firstShow = i + 1;
            }
            int maxRepeat = 0; for (int c : startCount.values()) maxRepeat = Math.max(maxRepeat, c);
            if (System.getProperty("dbg") != null) startCount.forEach((k, v) -> { if (v > 2) System.out.println("   repeated: " + k / 10.0 + " s x" + v); });
            System.out.printf((paused ? "[player paused] " : "") + "audio opens with 7 min that are not in the book (playhead at 3 s): %d calls, same probe asked at most %d time(s), lost %s, %d anchors, highlight %s%n",
                    nCalls, maxRepeat, p.lost, p.anchorCount(), firstShow < 0 ? "never (playhead " + (int) playhead + " s)" : "from call " + firstShow);
            if (maxRepeat > 2 || p.lost || (!paused && firstShow < 0)) bad++;
            introSec = 30;
        }

        // ---- 1d. the failing real-life case: listen, jump far away with Play page (a search maps a small island there), keep listening ----
        {
            build(51, hours, callSec);
            int[] ps3 = {0, N};
            Aligner al3 = new Aligner(new BookIndex(book, ps3, new float[N * 4], new byte[N]));
            double playhead = 0.1 * total;
            SyncPlanner p = new SyncPlanner(total, playhead, N, new int[0], new double[0]);
            p.reach = 150; p.dense = true;
            boolean widened = false;
            for (int i = 0; i < 12; i++) { p.recenter(playhead); boolean w = step(p, al3); if (!w && !widened) { p.widen(600); widened = true; } playhead += callSec; }
            // Play page far away: the search runs, then playback starts there
            int target = trueWordAt(0.7 * total);
            p.setGoal(target);
            int g0 = calls;
            while (p.goalTime == -1 && step(p, al3)) if (calls - g0 > 12) break;
            double jumpTo = p.goalTime >= 0 ? p.goalTime : tw[target];
            playhead = jumpTo;
            int firstShow = -1, shown = 0, seen = 0, wrong = 0;
            for (int i = 0; i < 30; i++) {
                p.recenter(playhead);
                step(p, al3);
                playhead += callSec;
                p.recenter(playhead);
                Alignment fa = snapshot(p);
                boolean show = fa.gapAt(playhead) <= 25;
                if (show && firstShow < 0) firstShow = i + 1;
                if (firstShow >= 0) {
                    seen++;
                    if (show) { shown++; int w = trueWordAt(playhead); double est = fa.timeOfWord(w); if (est < 0 || Math.abs(est - tw[w]) > 2.5) wrong++; }
                }
            }
            System.out.printf("after jumping far with Play page and listening on: first highlight after %s call(s), then available %d%% of the time, wrong %d%n",
                    firstShow < 0 ? "NEVER" : String.valueOf(firstShow), seen == 0 ? 0 : shown * 100 / seen, wrong);
            if (firstShow < 0 || firstShow > 4 || seen == 0 || shown * 100 / seen < 90 || wrong > 0) bad++;
        }

        // ---- 2. Play this page: find a far-away page from nothing (no sync data at all) ----
        Random r = new Random(11);
        int ok = 0, tests = 0, maxCalls = 0; double sumCalls = 0, worst = 0;
        for (long seed = 1; seed <= 3; seed++) {
            build(100 + seed, hours, callSec);
            int[] ps = {0, N};
            Aligner al = new Aligner(new BookIndex(book, ps, new float[N * 4], new byte[N]));
            for (int k = 0; k < 20; k++) {
                int target = (int) (r.nextDouble() * (N - 400)) + 200;
                SyncPlanner p = new SyncPlanner(total, 0, N, new int[0], new double[0]);
                p.setGoal(target);
                calls = 0; listened = 0;
                while (p.goalTime == -1 && step(p, al)) if (calls > 12) break;
                tests++;
                double got = p.goalTime;
                if (got >= 0) {
                    double err = Math.abs(got - tw[target]);
                    if (err <= 4) ok++;
                    worst = Math.max(worst, err);
                    sumCalls += calls; maxCalls = Math.max(maxCalls, calls);
                }
            }
        }
        System.out.printf("play page from nothing: %d/%d within 4 s of the truth, %.1f calls on average (~%.0f s), worst %d calls (~%.0f s), worst error %.1f s%n",
                ok, tests, sumCalls / Math.max(1, ok), sumCalls / Math.max(1, ok) * callSec, maxCalls, maxCalls * callSec, worst);
        if (ok * 100 / tests < 90) bad++;

        // ---- 3. Play this page when the area around the playhead is already mapped (the usual case while listening) ----
        build(77, hours, callSec);
        int[] ps = {0, N};
        Aligner al = new Aligner(new BookIndex(book, ps, new float[N * 4], new byte[N]));
        double here = 0.37 * total;
        SyncPlanner p = new SyncPlanner(total, here, N, new int[0], new double[0]);
        p.reach = 150;
        calls = 0;
        while (step(p, al)) if (calls > 3000) break;
        p.widen(600); p.dense = true;
        while (step(p, al)) if (calls > 3000) break;
        int nearW = trueWordAt(here + 100), farW = trueWordAt(here + 420);
        p.setGoal(nearW);
        // since v3.56 an answer is only given when the probes around the word are <= GOAL_GAP (10 s) apart: instant where they are, else one short listen
        int cNear = calls;
        while (p.goalTime == -1 && step(p, al)) if (calls - cNear > 8) break;
        boolean instant = p.goalTime >= 0 && calls - cNear <= 2;
        double nearErr = p.goalTime >= 0 ? Math.abs(p.goalTime - tw[nearW]) : 99;
        System.out.printf("play page 100 s ahead of the playhead: %s%n", p.goalTime >= 0 ? (calls == cNear ? "instant" : "after " + (calls - cNear) + " call(s)") + ", error " + String.format("%.2f s", nearErr) : "NO ANSWER");
        p.clearGoal();
        p.setGoal(farW);
        int c0 = calls;
        while (p.goalTime == -1 && step(p, al)) if (calls - c0 > 8) break;
        System.out.printf("play page 7 min ahead (outside the dense zone): %s after %d call(s)%n", p.goalTime >= 0 ? "answered, error " + String.format("%.2f s", Math.abs(p.goalTime - tw[farW])) : "NO ANSWER", calls - c0);
        if (!instant || nearErr > 1.5 || p.goalTime < 0 || Math.abs(p.goalTime - tw[farW]) > 2.5) bad++;

        // ---- 4. restarting the service on a book that is linked except for an outro that is not in the book: nothing is tried twice (v4.6; the phone log
        //         showed the same ten failed end probes at every start) ----
        build(91, hours, callSec); total += 360; outro = true;
        int[] ps4 = {0, N};
        Aligner al4 = new Aligner(new BookIndex(book, ps4, new float[N * 4], new byte[N]));
        SyncPlanner p4 = new SyncPlanner(total, 0.37 * total, N, new int[0], new double[0]); p4.dense = true;
        calls = 0;
        while (step(p4, al4)) if (calls > 6000) break;
        int firstRun = calls;
        List<int[]> pw = new ArrayList<>(); List<Double> pt = new ArrayList<>();
        int[] wArr = new int[p4.anchors.size()]; double[] tArr = new double[wArr.length]; int k4 = 0;
        for (Map.Entry<Double, Integer> e : p4.anchors.entrySet()) { wArr[k4] = e.getValue(); tArr[k4++] = e.getKey(); }
        String saved = p4.settledState();
        SyncPlanner without = new SyncPlanner(total, 0.37 * total, N, wArr, tArr); without.dense = true;
        calls = 0; while (step(without, al4)) if (calls > 400) break;
        int repeat = calls;
        SyncPlanner with = new SyncPlanner(total, 0.37 * total, N, wArr, tArr); with.dense = true;
        with.restoreSettled(saved);
        calls = 0; while (step(with, al4)) if (calls > 400) break;
        System.out.printf("restart after a full run (%d calls): %d calls repeated without the saved state, %d with it%n", firstRun, repeat, calls);
        if (calls > 3 || calls * 3 > repeat || with.lost) bad++;   // a few probes at the edges of the first stretch are still allowed
        outro = false;

        // ---- 5. a gap given up on (the phone log: 17305-17414 s, 'pace far from this narrator's') is remembered by the next planner ----
        try {
            SyncPlanner g1 = new SyncPlanner(total, 0.37 * total, N, new int[0], new double[0]);
            java.lang.reflect.Field f = SyncPlanner.class.getDeclaredField("badGaps"); f.setAccessible(true);
            java.lang.reflect.Field gt = SyncPlanner.class.getDeclaredField("gapTries"); gt.setAccessible(true);
            ((java.util.Set<Long>) f.get(g1)).add(Math.round(17305.0 * 10));
            SyncPlanner g2 = new SyncPlanner(total, 0.37 * total, N, new int[0], new double[0]);
            g2.restoreSettled(g1.settledState());
            boolean kept = ((java.util.Set<Long>) f.get(g2)).contains(Math.round(17305.0 * 10));
            System.out.println("given-up gap survives a restart: " + kept);
            if (!kept) bad++;
        } catch (Exception e) { System.out.println("gap check failed: " + e); bad++; }

        System.out.println(bad == 0 ? "ALL SIM RUNS OK" : bad + " SIM CHECKS BAD");
        System.exit(bad == 0 ? 0 : 1);
    }

    static double[] windowAcc(Alignment fa, double pos) {
        int ok = 0, n = 0; double worst = 0;
        for (int k = 0; k < 800; k++) {
            double t = pos - 600 + k * 1.5;
            if (t < 40 || t > total - 40) continue;
            n++;
            if (fa.wordAtTime(t) < 0) continue;
            double est = fa.timeOfWord(trueWordAt(t));
            if (est >= 0) { ok++; worst = Math.max(worst, Math.abs(est - tw[trueWordAt(t)])); }
        }
        return new double[]{n == 0 ? 0 : ok * 100.0 / n, worst};
    }
}
