package com.taiyeb.daysleft;

/**
 * Cleans what the voice engine returns before anybody hears it. The engine's samples can go past full scale (a hard clip = crackle), carry a
 * small DC offset, rumble below 60 Hz, differ in loudness from one sentence to the next and start or end abruptly (a click between sentences).
 * Fixes: high-pass at 60 Hz (also removes the DC offset), loudness towards one level, a soft limiter instead of clipping, 4 ms fades at both
 * ends. Pure Java, tested on the host.
 */
final class VoiceDsp {
    private VoiceDsp() {}

    static final double TARGET_RMS = 0.10;           // about -20 dBFS: comfortable, with headroom
    static final double MIN_GAIN = 0.4, MAX_GAIN = 6.0;   // a quiet voice (Miro is 12 dB under the target) must reach the target: otherwise the phone's volume goes up instead

    static short[] toPcm(float[] f, int sr) {
        int n = f.length;
        float[] x = new float[n];
        // high-pass, one pole at 60 Hz: y[n] = a * (y[n-1] + x[n] - x[n-1])
        double a = Math.exp(-2 * Math.PI * 60.0 / sr), y = 0, px = 0;
        for (int i = 0; i < n; i++) { y = a * (y + f[i] - px); px = f[i]; x[i] = (float) y; }
        // loudness: RMS of the frames that hold speech (20 ms frames above 1% of the loudest frame's energy)
        int fr = Math.max(1, sr / 50), nf = n / fr;
        double[] e = new double[Math.max(1, nf)];
        double maxE = 0;
        for (int k = 0; k < nf; k++) { double s = 0; for (int i = k * fr; i < (k + 1) * fr; i++) s += x[i] * (double) x[i]; e[k] = s / fr; maxE = Math.max(maxE, e[k]); }
        double sum = 0; int cnt = 0;
        for (int k = 0; k < nf; k++) if (e[k] > maxE * 0.01) { sum += e[k]; cnt++; }
        double rms = cnt > 0 ? Math.sqrt(sum / cnt) : 0;
        double gain = rms > 1e-5 ? Math.max(MIN_GAIN, Math.min(MAX_GAIN, TARGET_RMS / rms)) : 1.0;
        short[] out = new short[n];
        int fade = Math.min(n / 2, Math.max(1, (int) (sr * 0.004)));
        for (int i = 0; i < n; i++) {
            double v = x[i] * gain;
            double av = Math.abs(v);
            if (av > 0.8) v = Math.signum(v) * (0.8 + 0.15 * Math.tanh((av - 0.8) / 0.15));   // soft knee: never above 0.95, no hard clip
            if (i < fade) v *= i / (double) fade;
            else if (i >= n - fade) v *= (n - 1 - i) / (double) fade;
            out[i] = (short) Math.round(Math.max(-1.0, Math.min(1.0, v)) * 32767.0);
        }
        return out;
    }

    /** Two repeatable numbers in [0,1) from the sentence's text: the same sentence always gets the same small variation. */
    static double[] jitter(String text) {
        long h = 1125899906842597L;
        for (int i = 0; i < text.length(); i++) h = 31 * h + text.charAt(i);
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 29;
        double u1 = ((h >>> 11) & 0xFFFFF) / (double) 0x100000;
        h *= 0xc4ceb9fe1a85ec53L; h ^= h >>> 31;
        double u2 = ((h >>> 11) & 0xFFFFF) / (double) 0x100000;
        return new double[]{u1, u2};
    }
}
