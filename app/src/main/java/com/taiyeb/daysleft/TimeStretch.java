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
}
