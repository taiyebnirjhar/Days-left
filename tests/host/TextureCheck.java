package com.taiyeb.daysleft;

import java.util.Random;

/** AmbientTexture: stretches follow each other without a click or a dip, in an order that never repeats. */
public class TextureCheck {
    static int bad = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) bad++; }
    static final int SR = 8000;

    public static void main(String[] a) throws Exception {
        // a fake recording: one second per 'tone id', so we can tell which part is playing; every stretch holds a constant-amplitude noise-like tone
        final Random rnd = new Random(5);
        final int[] order = new int[200]; final int[] n = {0};
        final int segFrames = SR * 12;
        AmbientTexture t = new AmbientTexture(() -> {
            short[] s = new short[segFrames * 2];
            int id = rnd.nextInt(1000);
            order[n[0]++ % order.length] = id;
            for (int i = 0; i < segFrames; i++) { short v = (short) (8000 * Math.sin(2 * Math.PI * (200 + id) * i / SR)); s[2 * i] = v; s[2 * i + 1] = v; }
            return s;
        }, SR, 3.0, true);
        int total = SR * 100;
        float[] l = new float[total], r = new float[total];
        for (int off = 0; off < total; off += 160) { float[] bl = new float[160], br = new float[160]; t.render(bl, br, 160); System.arraycopy(bl, 0, l, off, 160); System.arraycopy(br, 0, r, off, 160); }
        check(t.underruns == 0, "no gap while stretches follow each other (" + t.underruns + " underruns)");
        // level: RMS in 1 s windows stays near the tone's RMS (0.173) even through the fades (equal power for different tones)
        double lo = 1e9, hi = 0;
        for (int w = 0; w + SR <= total; w += SR / 2) { double e = 0; for (int i = w; i < w + SR; i++) e += l[i] * l[i]; e = Math.sqrt(e / SR); lo = Math.min(lo, e); hi = Math.max(hi, e); }
        check(lo > 0.155 && hi < 0.19, "loudness stays steady through the fades: " + String.format("%.3f", lo) + " .. " + String.format("%.3f", hi));
        // no click: the largest step between two samples never exceeds what a pure tone of that amplitude can do
        double maxStep = 0; for (int i = 1; i < total; i++) maxStep = Math.max(maxStep, Math.abs(l[i] - l[i - 1]));
        check(maxStep < 0.3 * 2 * Math.PI * 1200 / SR * 1.2 + 0.05, "no click anywhere (largest step " + String.format("%.3f", maxStep) + ")");
        // the stretches differ from each other (never the same one twice in a row)
        boolean same = false; for (int i = 1; i < Math.min(n[0], 20); i++) if (order[i] == order[i - 1]) same = true;
        check(n[0] >= 8 && !same, n[0] + " stretches loaded in 100 s, none twice in a row");
        System.out.println(bad == 0 ? "TEXTURE CHECKS PASSED" : "TEXTURE CHECKS FAILED");
        if (bad != 0) System.exit(1);
    }
}
