package com.taiyeb.daysleft;

/**
 * The tuning chain between a saved sentence and the speaker (speed and pitch are NOT in it any more: the voice engine speaks at the chosen pace and the pitch
 * is a resampling, so nothing is ever time-stretched): clean-up (a gentle downward expander that lowers the hiss between
 * words), smoothness (a low-pass that takes the buzzy, metallic top off), warmth (a low/high shelf tilt) and room (a few short echoes, the
 * 'studio' feel). Everything is applied to the SAVED sentence, so a slider can change while the voice is playing and be heard at once, and the
 * saved sentences never need to be made again. Pure Java, tested on the host.
 */
final class VoiceFx {
    private VoiceFx() {}

    static final class P {
        float speed = 1f;      // 0.5 .. 2.5 (the speed meter times the voice's own pace)
        float pitch = 0f;      // semitones
        float warmDb = 0f;     // -6 .. +6: positive = warmer / darker, negative = brighter
        int clean = 25;        // 0..100 noise reduction
        int smooth = 20;       // 0..100 takes the buzz off the top
        int room = 8;          // 0..100 studio room
        /** The one place where the settings become a chain: pace in % (70-130), pitch in semitones, warmth in dB, the rest 0-100; playerSpeed = the speed meter. */
        static P from(int pacePct, int pitchSt, int warmDb, int clean, int smooth, int room, float playerSpeed) {
            P p = new P();
            p.speed = playerSpeed * pacePct / 100f; p.pitch = pitchSt; p.warmDb = warmDb; p.clean = clean; p.smooth = smooth; p.room = room;
            return p;
        }
        P copy() { P p = new P(); p.speed = speed; p.pitch = pitch; p.warmDb = warmDb; p.clean = clean; p.smooth = smooth; p.room = room; return p; }
    }

    static short[] apply(short[] in, int sr, P p) {
        if (in == null || in.length == 0) return in;
        short[] s = in;   // speed and pitch are done by the engine / by resampling before this (see NeuralSpeaker.Plan); this chain only colours the sound
        boolean fx = p.clean > 0 || p.smooth > 0 || Math.abs(p.warmDb) > 0.05f || p.room > 0;
        if (!fx) return s;
        double[] x = new double[s.length];
        for (int i = 0; i < x.length; i++) x[i] = s[i] / 32768.0;
        if (p.clean > 0) expand(x, sr, p.clean);
        if (p.smooth > 0) {
            double fc = 11000 - (11000 - 4500) * (p.smooth / 100.0);   // 11 kHz (nothing) down to 4.5 kHz
            fc = Math.min(fc, sr * 0.45);
            biquad(x, lowpass(fc, 0.707, sr));
        }
        if (Math.abs(p.warmDb) > 0.05f) {
            biquad(x, lowShelf(220, p.warmDb, sr));
            biquad(x, highShelf(4000, -p.warmDb * 0.7, sr));
        }
        if (p.room > 0) reverb(x, sr, p.room / 100.0);
        // keep the level sensible: no louder than before, never clipping
        double peak = 0;
        for (double v : x) peak = Math.max(peak, Math.abs(v));
        double g = peak > 0.95 ? 0.95 / peak : 1.0;
        short[] out = new short[x.length];
        for (int i = 0; i < out.length; i++) out[i] = (short) Math.round(Math.max(-1.0, Math.min(1.0, x[i] * g)) * 32767.0);
        return out;
    }

    // ---- clean-up: a downward expander. Below a threshold of -48 dB (clean-up 0) to -30 dB (100) of the speech level the signal is turned down (up to 24 dB at 100), slowly enough not to chop word ends.
    static void expand(double[] x, int sr, int strength) {
        int fr = Math.max(1, sr / 100), nf = x.length / fr;
        if (nf < 3) return;
        double[] e = new double[nf];
        double maxE = 0;
        for (int k = 0; k < nf; k++) { double s = 0; for (int i = k * fr; i < (k + 1) * fr; i++) s += x[i] * x[i]; e[k] = Math.sqrt(s / fr); maxE = Math.max(maxE, e[k]); }
        double sum = 0; int cnt = 0;
        for (int k = 0; k < nf; k++) if (e[k] > maxE * 0.1) { sum += e[k] * e[k]; cnt++; }
        double speech = cnt > 0 ? Math.sqrt(sum / cnt) : maxE;
        if (speech < 1e-6) return;
        double thr = speech * Math.pow(10, -(52.0 - 0.18 * strength) / 20);   // the level under which sound counts as noise: -48 dB of the speech at 0, -30 dB at 100 (more = cuts into soft consonants and breaths)
        double maxAtt = Math.pow(10, -(18.0 * strength / 100.0) / 20);
        double att = Math.exp(-1.0 / (0.010 * sr)), rel = Math.exp(-1.0 / (0.150 * sr));   // gain falls in 10 ms and recovers in 150 ms: slow enough not to chop the soft end of a word
        double g = 1;
        for (int k = 0; k < nf; k++) {
            double target = e[k] >= thr ? 1.0 : Math.max(maxAtt, Math.pow(e[k] / thr, 1.0 + strength / 100.0 * 1.5));
            for (int i = k * fr; i < (k + 1) * fr; i++) {
                double c = target < g ? att : rel;                    // going down quickly would chop; att is the speed of going DOWN to the target
                g = c * g + (1 - c) * target;
                x[i] *= g;
            }
        }
        for (int i = nf * fr; i < x.length; i++) x[i] *= g;
    }

    // ---- RBJ biquads: {b0,b1,b2,a1,a2} normalised by a0
    static double[] lowpass(double fc, double q, int sr) {
        double w = 2 * Math.PI * fc / sr, c = Math.cos(w), al = Math.sin(w) / (2 * q), a0 = 1 + al;
        return new double[]{(1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - al) / a0};
    }
    static double[] lowShelf(double f0, double gainDb, int sr) {
        double A = Math.pow(10, gainDb / 40), w = 2 * Math.PI * f0 / sr, c = Math.cos(w), s = Math.sin(w);
        double al = s / 2 * Math.sqrt(2), t = 2 * Math.sqrt(A) * al;
        double a0 = (A + 1) + (A - 1) * c + t;
        return new double[]{A * ((A + 1) - (A - 1) * c + t) / a0, 2 * A * ((A - 1) - (A + 1) * c) / a0, A * ((A + 1) - (A - 1) * c - t) / a0,
                -2 * ((A - 1) + (A + 1) * c) / a0, ((A + 1) + (A - 1) * c - t) / a0};
    }
    static double[] highShelf(double f0, double gainDb, int sr) {
        double A = Math.pow(10, gainDb / 40), w = 2 * Math.PI * f0 / sr, c = Math.cos(w), s = Math.sin(w);
        double al = s / 2 * Math.sqrt(2), t = 2 * Math.sqrt(A) * al;
        double a0 = (A + 1) - (A - 1) * c + t;
        return new double[]{A * ((A + 1) + (A - 1) * c + t) / a0, -2 * A * ((A - 1) + (A + 1) * c) / a0, A * ((A + 1) + (A - 1) * c - t) / a0,
                2 * ((A - 1) - (A + 1) * c) / a0, ((A + 1) - (A - 1) * c - t) / a0};
    }
    static void biquad(double[] x, double[] k) {
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < x.length; i++) {
            double y = k[0] * x[i] + k[1] * x1 + k[2] * x2 - k[3] * y1 - k[4] * y2;
            x2 = x1; x1 = x[i]; y2 = y1; y1 = y; x[i] = y;
        }
    }

    // ---- room: an 8-line feedback delay network (mutually prime delays 30-73 ms, a Householder matrix mixes the lines, every line is damped like a room's walls).
    // The Schroeder reverb of the first version (parallel combs) rings at fixed pitches: a metallic, 'tin can' colour on a voice.
    static void reverb(double[] x, int sr, double amount) {
        final int n = 8;
        final double[] ms = {29.7, 37.1, 41.1, 43.7, 53.3, 59.9, 67.7, 73.1};
        final double[][] buf = new double[n][];
        final int[] idx = new int[n];
        final double[] g = new double[n], lp = new double[n];
        final double t60 = 0.40;
        for (int i = 0; i < n; i++) {
            int len = Math.max(8, (int) Math.round(ms[i] * sr / 1000.0));
            buf[i] = new double[len];
            g[i] = Math.pow(10, -3.0 * len / (t60 * sr));
        }
        final double mix = 0.5 * amount;   // 100% is a clearly audible studio room; the defaults use 0
        final double[] out = new double[n];
        for (int k = 0; k < x.length; k++) {
            double in = x[k], sum = 0;
            for (int i = 0; i < n; i++) { out[i] = buf[i][idx[i]]; sum += out[i]; }
            double h = 2.0 / n * sum;
            for (int i = 0; i < n; i++) {
                double v = (out[i] - h) * g[i];
                lp[i] = v * 0.62 + lp[i] * 0.38;   // damping
                buf[i][idx[i]] = in * 0.3 + lp[i];
                if (++idx[i] >= buf[i].length) idx[i] = 0;
            }
            x[k] = in + sum * 0.3 * mix;
        }
    }
}
