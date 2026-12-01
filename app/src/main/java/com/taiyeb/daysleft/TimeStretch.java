package com.taiyeb.daysleft;

/**
 * Pitch by resampling. The app no longer time-stretches speech (every method that does, WSOLA and SoundTouch-style alike, smears or stutters it: that was the
 * 'radio glitch'); the voice engine itself speaks at the wanted pace, and a pitch change is a resampling of the finished sentence, with the engine
 * told to speak p times slower first so that the length comes out right. Pure Java, tested on the host.
 */
final class TimeStretch {
    private TimeStretch() {}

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
