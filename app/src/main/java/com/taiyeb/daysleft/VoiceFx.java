package com.taiyeb.daysleft;

/**
 * The tuning chain between a saved sentence and the speaker: speed and pitch, clean-up (a gentle downward expander that lowers the hiss between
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
        short[] s = TimeStretch.process(in, sr, p.speed, p.pitch);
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
        double thr = speech * Math.pow(10, -(48.0 - 0.18 * strength) / 20);   // the level under which sound counts as noise: -48 dB of the speech at 0, -30 dB at 100 (more = cuts into soft consonants and breaths)
        double maxAtt = Math.pow(10, -(24.0 * strength / 100.0) / 20);
        double att = Math.exp(-1.0 / (0.004 * sr)), rel = Math.exp(-1.0 / (0.060 * sr));   // gain falls in 4 ms, recovers in 60 ms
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

    // ---- room: four damped combs and two all-passes (Schroeder), mixed in softly. The sentence's own silent tail holds the echo, so nothing is cut.
    static void reverb(double[] x, int sr, double amount) {
        int[] cd = {(int) (0.0297 * sr), (int) (0.0371 * sr), (int) (0.0411 * sr), (int) (0.0437 * sr)};
        double[] cg = {0.70, 0.68, 0.66, 0.64};
        double[] wet = new double[x.length];
        for (int c = 0; c < cd.length; c++) {
            double[] buf = new double[cd[c]];
            int idx = 0;
            double lp = 0;
            for (int i = 0; i < x.length; i++) {
                double d = buf[idx];
                lp = d * 0.7 + lp * 0.3;                              // damping: echoes get darker, like a real room
                buf[idx] = x[i] + lp * cg[c];
                idx = (idx + 1) % buf.length;
                wet[i] += d;
            }
        }
        int[] ad = {(int) (0.0050 * sr), (int) (0.0017 * sr)};
        for (int a : ad) {
            double[] buf = new double[Math.max(1, a)];
            int idx = 0;
            for (int i = 0; i < wet.length; i++) {
                double d = buf[idx], in = wet[i];
                double out = -0.7 * in + d;
                buf[idx] = in + 0.7 * out;
                idx = (idx + 1) % buf.length;
                wet[i] = out;
            }
        }
        double mix = 0.22 * amount;
        for (int i = 0; i < x.length; i++) x[i] += wet[i] * mix;
    }
}
