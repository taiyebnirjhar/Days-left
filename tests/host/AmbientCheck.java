package com.taiyeb.daysleft;

/** AmbientSynth: every layer is steady in loudness, clean, never a loop; level changes do not click; silent when off. */
public class AmbientCheck {
    static int bad = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) bad++; }
    static final int SR = 22050;

    static float[] render(AmbientSynth s, int frames) {
        float[] out = new float[frames * 2];
        for (int off = 0; off < frames; off += 441) s.render2(out, off, Math.min(441, frames - off));
        return out;
    }

    public static void main(String[] a) {
        int secs = 150, frames = secs * SR;
        for (int i = 0; i < AmbientSynth.N; i++) {
            AmbientSynth s = new AmbientSynth(SR, 99 + i);
            float[] lv = new float[AmbientSynth.N]; lv[i] = 1f; s.setLevels(lv);
            float[] o = render(s, frames);
            String nm = AmbientSynth.NAMES[i];
            double sum = 0, pk = 0, dc = 0; boolean nan = false;
            for (float v : o) { if (Float.isNaN(v) || Float.isInfinite(v)) nan = true; sum += v * v; pk = Math.max(pk, Math.abs(v)); dc += v; }
            double rms = Math.sqrt(sum / o.length);
            check(!nan, nm + ": no NaN or infinity in " + secs + " s");
            check(rms > 0.02 && rms < 0.065, nm + ": level " + String.format("%.1f", 20 * Math.log10(rms)) + " dBFS (wanted about -26..-31)");
            check(pk < 0.9, nm + ": peak " + String.format("%.2f", pk) + " leaves room for the master level");
            check(Math.abs(dc / o.length) < 0.002, nm + ": no DC offset");
            // loudness steady in 5 s windows (a rain that fades away or grows would be wrong)
            double lo = 1e9, hi = 0;
            for (int w = 10; w + 5 <= secs; w += 5) { double e = 0; for (int k = w * SR * 2; k < (w + 5) * SR * 2; k++) e += o[k] * o[k]; e = Math.sqrt(e / (5.0 * SR * 2)); lo = Math.min(lo, e); hi = Math.max(hi, e); }
            double lim = i == 4 || i == 3 ? 6.0 : i == 1 ? 3.5 : i == 5 || i == 7 ? 3.2 : 2.4;   // birds and crickets are sparse by nature, waves rise and fall, wind gusts
            check(hi / lo < lim, nm + ": 5-second loudness stays within " + String.format("%.2f", hi / lo) + "x (limit " + lim + ")");
            // never a loop: the loudness pattern over time must not repeat itself at any delay of 20..60 s
            int win = SR / 10, nw = frames / win;
            double[] env = new double[nw]; double mean = 0;
            for (int w = 0; w < nw; w++) { double e = 0; for (int k = w * win; k < (w + 1) * win; k++) { double m = (o[2 * k] + o[2 * k + 1]) * 0.5; e += m * m; } env[w] = Math.sqrt(e / win); mean += env[w]; }
            mean /= nw; double var = 0; for (int w = 0; w < nw; w++) { env[w] -= mean; var += env[w] * env[w]; }
            double worst = 0;
            for (int lag = 200; lag <= 600; lag += 5) { double c = 0; for (int w = 0; w + lag < nw; w++) c += env[w] * env[w + lag]; worst = Math.max(worst, c / var * nw / (nw - lag)); }
            check(worst < 0.75, nm + ": the loudness pattern does not repeat (strongest repeat at 20-60 s: " + String.format("%.2f", worst) + ", a loop would be near 1)");
            // two different seeds sound different (so every session is new)
            AmbientSynth s2 = new AmbientSynth(SR, 5000 + i); s2.setLevels(lv);
            float[] o2 = render(s2, SR * 8);
            double dot = 0, n1 = 0, n2 = 0; for (int k = 0; k < o2.length; k++) { dot += o[k] * o2[k]; n1 += o[k] * o[k]; n2 += o2[k] * o2[k]; }
            check(Math.abs(dot / Math.sqrt(n1 * n2)) < 0.2, nm + ": a new session is a different recording");
        }
        // silence when every level is 0
        AmbientSynth z = new AmbientSynth(SR, 1); float[] zo = render(z, SR * 2);
        double zs = 0; for (float v : zo) zs += Math.abs(v);
        check(zs == 0, "all levels at 0: complete silence");
        // a level change is smooth: no click when a layer is switched on or off
        AmbientSynth c = new AmbientSynth(SR, 3); float[] lv = new float[AmbientSynth.N];
        c.setLevels(lv); render(c, SR);
        lv[0] = 1f; c.setLevels(lv); float[] on = render(c, SR * 2);
        double first = 0; for (int k = 0; k < SR / 200 * 2; k++) first = Math.max(first, Math.abs(on[k]));
        check(first < 0.02, "switching Rain on: the first 5 ms are near silence, no click (largest sample " + String.format("%.4f", first) + ")");
        float[] early = java.util.Arrays.copyOf(on, SR / 5 * 2); double ee = 0; for (float v : early) ee += v * v;
        check(Math.sqrt(ee / early.length) < 0.025, "switching Rain on: it fades in, not a jump (first 0.2 s " + String.format("%.4f", Math.sqrt(ee / early.length)) + ")");
        // a mix of four layers stays inside the range at the default master level (0.4)
        AmbientSynth m = new AmbientSynth(SR, 8); float[] all = new float[AmbientSynth.N]; java.util.Arrays.fill(all, 1f); m.setLevels(all);
        float[] mo = render(m, SR * 30); double mp = 0; for (float v : mo) mp = Math.max(mp, Math.abs(v * 0.4f));
        check(mp < 0.95, "all eight layers together at the default master level never clip (peak " + String.format("%.2f", mp) + ")");
        System.out.println(bad == 0 ? "AMBIENT CHECKS PASSED" : "AMBIENT CHECKS FAILED");
        if (bad != 0) System.exit(1);
    }
}
