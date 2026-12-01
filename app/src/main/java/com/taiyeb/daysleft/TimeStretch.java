package com.taiyeb.daysleft;

/**
 * Changes the speed of speech without changing its pitch (WSOLA: overlap-add of short windows, each placed where it best continues the
 * previous one). The voice makes every sentence once at its natural pace; the speed meter is applied here, when the sentence is played, so a
 * saved sentence works at every speed and changing the speed costs no new synthesis. Pure Java, tested on the host.
 */
final class TimeStretch {
    private TimeStretch() {}

    /** speed 1 = unchanged, 1.5 = one and a half times as fast (shorter), 0.75 = slower (longer). */
    static short[] stretch(short[] in, int sr, float speed) {
        if (in == null || in.length < 2048 || Math.abs(speed - 1f) < 0.02f) return in;
        speed = Math.max(0.4f, Math.min(3f, speed));
        final int n = Math.max(256, (int) (sr * 0.032) / 2 * 2);   // window ~32 ms
        final int hs = n / 2;                                      // output hop: 50% overlap, a periodic Hann window then sums to exactly 1
        final int search = Math.max(16, (int) (sr * 0.008));       // +-8 ms to find the best join
        final double ha = hs * (double) speed;                     // input hop
        final int outLen = (int) (in.length / speed);
        final float[] w = new float[n];
        for (int i = 0; i < n; i++) w[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / n));
        final float[] y = new float[outLen + 2 * n];
        int prev = 0;
        for (int k = 0; ; k++) {
            int outPos = k * hs;
            if (outPos >= outLen) break;
            int nominal = (int) Math.round(k * ha);
            int start;
            if (k == 0) start = 0;
            else {
                int ref = prev + hs;                // where the previous window would have gone on
                int best = nominal, bestScore = Integer.MIN_VALUE;
                double bestC = -1e30;
                for (int d = -search; d <= search; d += 1) {
                    int c = nominal + d;
                    if (c < 0 || c + hs >= in.length) continue;
                    double num = 0, den = 1e-9;
                    for (int i = 0; i < hs; i += 2) {
                        double a = in[c + i], b = ref + i < in.length ? in[ref + i] : 0;
                        num += a * b; den += a * a;
                    }
                    double score = num / Math.sqrt(den);
                    if (score > bestC) { bestC = score; best = c; }
                }
                start = best;
            }
            prev = start;
            for (int i = 0; i < n; i++) {
                int ip = start + i;
                if (ip >= in.length) break;
                y[outPos + i] += w[i] * in[ip];
            }
        }
        short[] out = new short[outLen];
        for (int i = 0; i < outLen; i++) out[i] = (short) Math.max(-32768, Math.min(32767, Math.round(y[i])));
        return out;
    }

    /** Speed and pitch together: semitones > 0 = higher voice, < 0 = deeper; the length follows `speed` only. */
    static short[] process(short[] in, int sr, float speed, float semitones) {
        if (in == null || in.length == 0) return in;
        if (Math.abs(semitones) < 0.05f) return stretch(in, sr, speed);
        double p = Math.pow(2, semitones / 12.0);               // pitch ratio
        short[] r = resample(in, p);                            // plays p times faster: pitch x p, length / p
        return stretch(r, sr, (float) (speed / p));             // give the length back (and apply the speed)
    }

    /** Reads the signal at `ratio` times the speed (cubic interpolation): ratio 1.2 = shorter and higher. */
    static short[] resample(short[] in, double ratio) {
        int n = (int) (in.length / ratio);
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            double t = i * ratio;
            int k = (int) t;
            double f = t - k;
            double p0 = in[Math.max(0, k - 1)], p1 = in[k], p2 = in[Math.min(in.length - 1, k + 1)], p3 = in[Math.min(in.length - 1, k + 2)];
            double v = p1 + 0.5 * f * (p2 - p0 + f * (2 * p0 - 5 * p1 + 4 * p2 - p3 + f * (3 * (p1 - p2) + p3 - p0)));
            out[i] = (short) Math.max(-32768, Math.min(32767, Math.round(v)));
        }
        return out;
    }
}
