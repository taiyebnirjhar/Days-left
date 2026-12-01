package com.taiyeb.daysleft;

/** VoiceDsp: what the voice engine returns becomes clean sound. */
public class DspCheck {
    static int bad = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) bad++; }
    static float[] sine(int sr, double secs, double f, double amp, double dc) {
        float[] x = new float[(int) (sr * secs)];
        for (int i = 0; i < x.length; i++) x[i] = (float) (dc + amp * Math.sin(2 * Math.PI * f * i / sr));
        return x;
    }
    static double rms(short[] s, int from, int to) { double t = 0; for (int i = from; i < to; i++) t += s[i] * (double) s[i]; return Math.sqrt(t / (to - from)) / 32767.0; }
    static int peak(short[] s) { int p = 0; for (short v : s) p = Math.max(p, Math.abs(v)); return p; }

    public static void main(String[] a) {
        int sr = 22050;
        // clipping: peaks of 1.6 must not be hard-clipped
        short[] c = VoiceDsp.toPcm(sine(sr, 1, 200, 1.6, 0), sr);
        check(peak(c) <= 0.96 * 32767, "peaks above full scale are limited softly (peak " + peak(c) / 32767.0 + ")");
        int maxStep = 0; for (int i = 1; i < c.length; i++) maxStep = Math.max(maxStep, Math.abs(c[i] - c[i - 1]));
        check(maxStep < 0.12 * 32767, "no hard-clip edges (largest step " + maxStep / 32767.0 + ")");
        // DC offset and rumble
        short[] d = VoiceDsp.toPcm(sine(sr, 1, 200, 0.2, 0.15), sr);
        double mean = 0; for (int i = sr / 4; i < d.length - sr / 4; i++) mean += d[i]; mean /= (d.length - sr / 2);
        check(Math.abs(mean) < 0.01 * 32767, "the DC offset is removed (mean " + mean / 32767.0 + ")");
        float[] mix = new float[sr * 2];
        for (int k = 0; k < mix.length; k++) mix[k] = (float) (0.2 * Math.sin(2 * Math.PI * 20.0 * k / sr) + 0.2 * Math.sin(2 * Math.PI * 200.0 * k / sr));
        short[] mo = VoiceDsp.toPcm(mix, sr);
        double p20 = 0, p200 = 0; int from = sr / 2, to = sr * 3 / 2;
        for (int k = from; k < to; k++) { p20 += mo[k] * Math.sin(2 * Math.PI * 20.0 * k / sr); p200 += mo[k] * Math.sin(2 * Math.PI * 200.0 * k / sr); }
        check(Math.abs(p20) < 0.45 * Math.abs(p200), "20 Hz rumble is much quieter than the 200 Hz voice band (ratio " + String.format("%.2f", Math.abs(p20 / p200)) + ", was 1.00)");
        // loudness: a quiet and a loud sentence end up at about the same level
        double q = rms(VoiceDsp.toPcm(sine(sr, 1, 200, 0.12, 0), sr), sr / 4, sr * 3 / 4), l = rms(VoiceDsp.toPcm(sine(sr, 1, 200, 0.25, 0), sr), sr / 4, sr * 3 / 4);
        double db = 20 * Math.log10(l / q);
        check(Math.abs(db) < 2, "quiet and loud sentences are within 2 dB of each other (" + String.format("%.1f", db) + " dB)");
        // the ends are faded: no click
        short[] e = VoiceDsp.toPcm(sine(sr, 1, 200, 0.3, 0), sr);
        check(Math.abs(e[0]) < 100 && Math.abs(e[e.length - 1]) < 100, "both ends start and stop at silence");
        // jitter: repeatable, differs between sentences, within [0,1)
        double[] j1 = VoiceDsp.jitter("Hello there."), j2 = VoiceDsp.jitter("Hello there."), j3 = VoiceDsp.jitter("Something else entirely.");
        check(j1[0] == j2[0] && j1[1] == j2[1], "the same sentence always gets the same variation");
        check(j1[0] != j3[0] && j1[0] >= 0 && j1[0] < 1 && j1[1] >= 0 && j1[1] < 1, "different sentences differ, values in range");
        System.out.println(bad == 0 ? "DSP CHECKS PASSED" : "DSP CHECKS FAILED");
        if (bad != 0) System.exit(1);
    }
}
