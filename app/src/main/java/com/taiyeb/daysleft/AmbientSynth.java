package com.taiyeb.daysleft;

/**
 * Soundscapes made live, sample by sample, instead of played from a recording: rain, ocean waves, a campfire, night crickets, morning birds,
 * wind, deep space and a soft melodic pad. Nothing is a loop, so there is no start or end to hear: every raindrop, wave, crackle, chirp and
 * note is drawn at random from a model of the thing, and every slow swell (how hard it rains, how big the next wave is) is a random walk.
 * Eight layers can be mixed at any level; a level change is smoothed over ~0.4 s. Stereo, pure Java, tested on the host.
 */
final class AmbientSynth {
    static final String[] NAMES = {"Rain", "Ocean waves", "Campfire", "Night crickets", "Morning birds", "Wind", "Deep space", "Soft pad"};
    static final int N = NAMES.length;
    /** What the tests measured: each layer at level 1 is scaled to the same loudness (about -26 dBFS RMS; the sparse ones, crickets and birds, a little lower because they sound louder than their average), so levels mean the same everywhere. */
    private static final float[] CAL = {1.0f, 0.65f, 1.5f, 2.5f, 2.8f, 0.5f, 2.1f, 0.6f};

    private final int sr;
    private final Layer[] layers = new Layer[N];
    private final float[] gain = new float[N];
    private volatile float[] target = new float[N];
    private final float[] bl = new float[4096], br = new float[4096];

    AmbientSynth(int sr, long seed) {
        this.sr = sr;
        layers[0] = new Rain(sr, new Rng(seed + 1));
        layers[1] = new Waves(sr, new Rng(seed + 2));
        layers[2] = new Fire(sr, new Rng(seed + 3));
        layers[3] = new Crickets(sr, new Rng(seed + 4));
        layers[4] = new Birds(sr, new Rng(seed + 5));
        layers[5] = new Wind(sr, new Rng(seed + 6));
        layers[6] = new Space(sr, new Rng(seed + 7));
        layers[7] = new Pad(sr, new Rng(seed + 8));
    }

    /** levels 0..1 per layer */
    void setLevels(float[] lv) {
        float[] t = new float[N];
        for (int i = 0; i < N && i < lv.length; i++) t[i] = Math.max(0f, Math.min(1f, lv[i]));
        target = t;
    }

    /** Same as render, into out at a frame offset (for tests that fill a long buffer in blocks). */
    void render2(float[] out, int frameOffset, int frames) {
        float[] tmp = new float[frames * 2];
        render(tmp, frames);
        System.arraycopy(tmp, 0, out, frameOffset * 2, frames * 2);
    }

    /** Writes `frames` stereo frames (interleaved L R) at unit master level. Layers at level 0 cost nothing once their gain has faded. */
    void render(float[] out, int frames) {
        java.util.Arrays.fill(out, 0, frames * 2, 0f);
        float[] tg = target;
        double k = 1 - Math.exp(-1.0 / (0.4 * sr));   // 0.4 s smoothing of a level change
        for (int off = 0; off < frames; off += bl.length) {
            int n = Math.min(bl.length, frames - off);
            for (int i = 0; i < N; i++) {
                if (gain[i] < 1e-4f && tg[i] < 1e-4f) { gain[i] = 0; continue; }
                java.util.Arrays.fill(bl, 0, n, 0f);
                java.util.Arrays.fill(br, 0, n, 0f);
                layers[i].render(bl, br, n);
                float g = gain[i], t = tg[i], c = CAL[i];
                for (int j = 0; j < n; j++) {
                    g += (float) ((t - g) * k);
                    out[(off + j) * 2] += bl[j] * g * c;
                    out[(off + j) * 2 + 1] += br[j] * g * c;
                }
                gain[i] = g;
            }
        }
    }

    // ================= building blocks =================
    static final class Rng {
        long s;
        Rng(long seed) { s = seed * 0x9E3779B97F4A7C15L + 0xD1B54A32D192ED03L; if (s == 0) s = 1; for (int i = 0; i < 4; i++) bits(); }
        long bits() { s ^= s >>> 12; s ^= s << 25; s ^= s >>> 27; return s * 0x2545F4914F6CDD1DL; }
        float f() { return (bits() >>> 40) / (float) (1L << 24); }
        float range(float a, float b) { return a + (b - a) * f(); }
        float g() { return (f() + f() + f() + f() - 2f) * 1.7320508f; }   // about unit variance
    }

    static final class LP {
        float a, y;
        LP(float fc, int sr) { set(fc, sr); }
        void set(float fc, int sr) { a = (float) (1 - Math.exp(-2 * Math.PI * fc / sr)); }
        float p(float x) { y += a * (x - y); return y; }
    }

    static final class HP {
        final LP lp;
        HP(float fc, int sr) { lp = new LP(fc, sr); }
        float p(float x) { return x - lp.p(x); }
    }

    /** Band-pass biquad (constant 0 dB peak). */
    static final class BP {
        float b0, b2, a1, a2, x1, x2, y1, y2;
        BP(float fc, float q, int sr) { set(fc, q, sr); }
        void set(float fc, float q, int sr) {
            double w = 2 * Math.PI * Math.min(fc, sr * 0.45) / sr, al = Math.sin(w) / (2 * q), a0 = 1 + al;
            b0 = (float) (al / a0); b2 = (float) (-al / a0); a1 = (float) (-2 * Math.cos(w) / a0); a2 = (float) ((1 - al) / a0);
        }
        float p(float x) { float y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; return y; }
    }

    /** A slow random wander with unit variance: `next()` is called often, `tau` is how slowly it changes (seconds). */
    static final class Slow {
        final float a, norm; final Rng r; float y;
        Slow(float tau, int sr, int stepSamples, Rng r) { this.r = r; a = (float) (1 - Math.exp(-stepSamples / (tau * sr))); norm = (float) Math.sqrt((2 - a) / a); }
        float next() { y += a * (r.g() - y); return y * norm; }
    }

    /** Echoes that make a space (four damped combs and two all-passes per side). */
    static final class Reverb {
        final float[][] cb = new float[8][]; final int[] ci = new int[8]; final float[] lpS = new float[8];
        final float[][] ab = new float[4][]; final int[] ai = new int[4];
        final float fb, damp, wet;
        Reverb(int sr, float feedback, float wet) {
            int[] d = {1687, 1601, 2053, 2251, 1709, 1627, 2083, 2269};
            for (int i = 0; i < 8; i++) cb[i] = new float[Math.max(8, (int) (d[i] * sr / 44100.0))];
            int[] a = {556, 441, 579, 464};
            for (int i = 0; i < 4; i++) ab[i] = new float[Math.max(8, (int) (a[i] * sr / 44100.0))];
            this.fb = feedback; this.damp = 0.35f; this.wet = wet;
        }
        /** Adds the echoes of (l, r) into (l, r). */
        void process(float[] l, float[] r, int n) {
            for (int j = 0; j < n; j++) {
                float inL = l[j], inR = r[j], mono = (inL + inR) * 0.5f, sumL = 0, sumR = 0;
                for (int c = 0; c < 8; c++) {
                    float[] b = cb[c];
                    float d = b[ci[c]];
                    lpS[c] += (d - lpS[c]) * (1 - damp);
                    b[ci[c]] = mono * 0.3f + lpS[c] * fb;
                    if (++ci[c] >= b.length) ci[c] = 0;
                    if (c < 4) sumL += d; else sumR += d;
                }
                for (int c = 0; c < 4; c++) {
                    float[] b = ab[c];
                    float d = b[ai[c]];
                    float x = (c % 2 == 0 ? sumL : sumR);
                    float y = -0.6f * x + d;
                    b[ai[c]] = x + 0.6f * y;
                    if (++ai[c] >= b.length) ai[c] = 0;
                    if (c % 2 == 0) sumL = y; else sumR = y;
                }
                l[j] = inL + sumL * wet;
                r[j] = inR + sumR * wet;
            }
        }
    }

    abstract static class Layer { abstract void render(float[] l, float[] r, int n); }

    /** A short decaying blip (a raindrop, a crackle, a pop): a sine and some noise under an exponential envelope. */
    static final class Blip {
        boolean on; float env, decay, ph, inc, amp, noise, pl, pr;
        void start(float f, float tau, float amp, float noiseMix, float pan, int sr) {
            on = true; env = 1f; decay = (float) Math.exp(-1.0 / (tau * sr)); ph = 0; inc = (float) (2 * Math.PI * f / sr);
            this.amp = amp; noise = noiseMix; pl = (float) Math.sqrt(1 - pan); pr = (float) Math.sqrt(pan);
        }
        float next(Rng r) {
            if (!on) return 0;
            env *= decay;
            if (env < 0.003f) { on = false; return 0; }
            ph += inc;
            return amp * env * ((1 - noise) * (float) Math.sin(ph) + noise * r.g() * 0.6f);
        }
    }

    // ================= the layers =================
    /** Rain: a steady hiss that swells and thins, and thousands of drops of different pitch and size. */
    static final class Rain extends Layer {
        final int sr; final Rng r; final LP lpL, lpR; final HP hpL, hpR; final Slow heavy, wash; final Blip[] drops = new Blip[56];
        float heavyV = 0.5f, washV = 0f; int ctl;
        Rain(int sr, Rng r) {
            this.sr = sr; this.r = r;
            lpL = new LP(6200, sr); lpR = new LP(6200, sr); hpL = new HP(450, sr); hpR = new HP(450, sr);
            heavy = new Slow(22f, sr, 256, r); wash = new Slow(9f, sr, 256, r);
            for (int i = 0; i < drops.length; i++) drops[i] = new Blip();
        }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                if ((ctl++ & 255) == 0) { heavyV = Math.max(0.15f, Math.min(1f, 0.55f + 0.28f * heavy.next())); washV = wash.next(); }
                float bedLevel = 0.045f * (0.55f + 0.9f * heavyV);
                float a = hpL.p(lpL.p(r.g())) * bedLevel, b = hpR.p(lpR.p(r.g())) * bedLevel;
                float rate = 30f + 190f * heavyV;
                if (r.f() < rate / sr) {
                    for (Blip d : drops) if (!d.on) {
                        float u = r.f();
                        d.start(r.range(1500f, 6200f), r.range(0.0025f, 0.009f), 0.05f + 0.35f * u * u * u, 0.35f, r.f(), sr);
                        break;
                    }
                }
                for (Blip d : drops) if (d.on) { float s = d.next(r); a += s * d.pl; b += s * d.pr; }
                l[j] += a; rr[j] += b;
            }
        }
    }

    /** Ocean: waves of random length and size; each swells (low rumble), crashes (a wash of sound that opens up) and falls back (foam hiss). */
    static final class Waves extends Layer {
        final int sr; final Rng r;
        final boolean[] on = new boolean[2]; final float[] u = new float[2], inc = new float[2], str = new float[2];
        final LP rumL, rumR; final BP surfL, surfR; final HP foamL, foamR; final Slow bal;
        float balV; int ctl;
        float sinceStart = 99;
        Waves(int sr, Rng r) {
            this.sr = sr; this.r = r;
            rumL = new LP(170, sr); rumR = new LP(170, sr); surfL = new BP(500, 0.6f, sr); surfR = new BP(500, 0.6f, sr);
            foamL = new HP(2200, sr); foamR = new HP(2200, sr); bal = new Slow(12f, sr, 512, r);
            startWave(0);
        }
        void startWave(int i) { on[i] = true; u[i] = 0; inc[i] = 1f / (r.range(7f, 13f) * sr); str[i] = r.range(0.45f, 1f); sinceStart = 0; }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                if ((ctl++ & 511) == 0) balV = Math.max(-0.5f, Math.min(0.5f, 0.2f * bal.next()));
                sinceStart += 1f / sr;
                float rum = 0.03f, surf = 0.2f, foam = 0.02f;   // the sea is never quite silent between two waves
                boolean anyOld = false;
                for (int w = 0; w < 2; w++) {
                    if (!on[w]) continue;
                    u[w] += inc[w];
                    if (u[w] >= 1f) { on[w] = false; continue; }
                    double v = Math.pow(u[w], 0.72);
                    float e = (float) Math.pow(Math.sin(Math.PI * v), 2) * str[w];
                    rum += 0.10f * e; surf += e * (float) Math.sqrt(e) ; foam += e * e * e;
                    if (u[w] > 0.5f) anyOld = true;
                }
                // a new wave begins while the last one is falling away, at random
                if (sinceStart > 2.5f && (anyOld || (!on[0] && !on[1])) && r.f() < 0.6f / sr) { int slot = on[0] ? 1 : 0; if (!on[slot]) startWave(slot); }
                if ((ctl & 31) == 0) { float fc = 260 + 1100 * Math.min(1f, surf); surfL.set(fc, 0.6f, sr); surfR.set(fc, 0.6f, sr); }
                float nl = r.g(), nr = r.g();
                float a = rumL.p(nl) * rum * 3.0f + surfL.p(nl) * surf * 0.2f + foamL.p(nl) * foam * 0.035f;
                float b = rumR.p(nr) * rum * 3.0f + surfR.p(nr) * surf * 0.2f + foamR.p(nr) * foam * 0.035f;
                l[j] += a * (1 - balV); rr[j] += b * (1 + balV);
            }
        }
    }

    /** Campfire: a warm flickering roar with crackles of every size and the odd pop. */
    static final class Fire extends Layer {
        final int sr; final Rng r; final LP bedL, bedR, thump; final Slow flick, busy; final Blip[] cr = new Blip[24]; final Blip[] pops = new Blip[3];
        float flickV = 0.6f, busyV = 1f; int ctl;
        Fire(int sr, Rng r) {
            this.sr = sr; this.r = r;
            bedL = new LP(420, sr); bedR = new LP(420, sr); thump = new LP(900, sr);
            flick = new Slow(0.9f, sr, 128, r); busy = new Slow(6f, sr, 256, r);
            for (int i = 0; i < cr.length; i++) cr[i] = new Blip();
            for (int i = 0; i < pops.length; i++) pops[i] = new Blip();
        }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                if ((ctl++ & 127) == 0) { flickV = Math.max(0.25f, Math.min(1.1f, 0.62f + 0.22f * flick.next())); busyV = Math.max(0.3f, 1f + 0.55f * busy.next()); }
                float a = bedL.p(r.g()) * 0.12f * flickV, b = bedR.p(r.g()) * 0.12f * flickV;
                if (r.f() < 9f * busyV / sr) {
                    for (Blip d : cr) if (!d.on) { float u = r.f(); d.start(r.range(1200f, 5500f), r.range(0.0015f, 0.012f), 0.03f + 0.5f * u * u * u, 0.55f, r.f(), sr); break; }
                }
                if (r.f() < 0.35f * busyV / sr) {
                    for (Blip d : pops) if (!d.on) { d.start(r.range(80f, 170f), r.range(0.03f, 0.07f), r.range(0.25f, 0.5f), 0.1f, r.range(0.2f, 0.8f), sr); break; }
                }
                for (Blip d : cr) if (d.on) { float s = d.next(r); a += s * d.pl; b += s * d.pr; }
                for (Blip d : pops) if (d.on) { float s = d.next(r); a += s * d.pl; b += s * d.pr; }
                l[j] += a; rr[j] += b;
            }
        }
    }

    /** Night crickets: several of them, each with its own pitch and rhythm, chirping in short runs and falling quiet for a while. */
    static final class Crickets extends Layer {
        final int sr; final Rng r; final Cricket[] c = new Cricket[6]; final LP air; int ctl;
        final Slow[] mood = new Slow[6];
        Crickets(int sr, Rng r) {
            this.sr = sr; this.r = r; air = new LP(900, sr);
            for (int i = 0; i < c.length; i++) { c[i] = new Cricket(r, sr, i); mood[i] = new Slow(r.range(25f, 60f), sr, 1024, r); }
        }
        static final class Cricket {
            final float fc, pr, gain, pan; final float inc; float ph, pph, timer; int pulses, left; boolean chirping, awake = true;
            final Rng r; final int sr;
            Cricket(Rng r, int sr, int i) {
                this.r = r; this.sr = sr;
                fc = r.range(4000f, 5600f); pr = r.range(26f, 40f); gain = r.range(0.04f, 0.1f); pan = r.range(0.1f, 0.9f);
                inc = (float) (2 * Math.PI * fc / sr); timer = r.range(0f, 2f);
            }
            float next() {
                if (!awake) { timer = 0.5f; return 0; }
                if (!chirping) { timer -= 1f / sr; if (timer <= 0) { chirping = true; pulses = 3 + (int) (r.f() * 3); left = pulses; pph = 0; } return 0; }
                pph += pr / sr;
                if (pph >= 1f) { pph -= 1f; if (--left <= 0) { chirping = false; timer = r.range(0.45f, 1.0f); return 0; } }
                float env = pph < 0.6f ? (float) Math.pow(Math.sin(Math.PI * pph / 0.6f), 2) : 0f;
                ph += inc;
                return env * gain * (float) (Math.sin(ph) + 0.18 * Math.sin(2 * ph));
            }
        }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                if ((ctl++ & 1023) == 0) for (int i = 0; i < c.length; i++) c[i].awake = mood[i].next() > -0.7f;
                float a = air.p(r.g()) * 0.006f, b = air.p(r.g()) * 0.006f;
                for (Cricket k : c) { float s = k.next(); a += s * (1 - k.pan); b += s * k.pan; }
                l[j] += a; rr[j] += b;
            }
        }
    }

    /** Morning birds: song phrases of whistles, tweets and trills at random times, each from somewhere else in the trees. */
    static final class Birds extends Layer {
        final int sr; final Rng r; final Call[] calls = new Call[4]; final LP airL, airR; float next; int ctl; final Slow busy; float busyV = 1f;
        Birds(int sr, Rng r) {
            this.sr = sr; this.r = r; airL = new LP(1400, sr); airR = new LP(1400, sr); next = r.range(0.3f, 1.5f);
            busy = new Slow(25f, sr, 2048, r);
            for (int i = 0; i < calls.length; i++) calls[i] = new Call();
        }
        final class Call {
            boolean on; int type, idx, count; float t, dur, f0, f1, amp, gap, pan, base, ph, lp, lpA; boolean inGap;
            void start() {
                on = true; type = (int) (r.f() * 4); idx = 0; inGap = false; pan = r.f(); amp = r.range(0.35f, 1f); base = r.range(2400f, 5000f);
                count = type == 0 ? 3 + (int) (r.f() * 3) : type == 1 ? 2 + (int) (r.f() * 2) : type == 2 ? 10 + (int) (r.f() * 8) : 4 + (int) (r.f() * 5);
                lpA = (float) (1 - Math.exp(-2 * Math.PI * r.range(3500f, 9000f) / sr)); lp = 0; note();
            }
            void note() {
                t = 0;
                switch (type) {
                    case 0: dur = r.range(0.06f, 0.1f); f0 = base; f1 = base * r.range(1.25f, 1.7f); gap = r.range(0.05f, 0.11f); break;     // tweet tweet
                    case 1: dur = r.range(0.2f, 0.42f); f0 = base * r.range(0.85f, 1.1f); f1 = f0 * r.range(0.7f, 1.4f); gap = r.range(0.08f, 0.2f); break;   // whistle
                    case 2: dur = r.range(0.022f, 0.032f); f0 = base * (idx % 2 == 0 ? 1f : 1.12f); f1 = f0 * 1.05f; gap = r.range(0.012f, 0.02f); break;   // trill
                    default: dur = r.range(0.035f, 0.075f); f0 = r.range(2200f, 5600f); f1 = f0 * r.range(0.8f, 1.3f); gap = r.range(0.03f, 0.1f); break;   // chatter
                }
            }
            float next() {
                if (!on) return 0;
                t += 1f / sr;
                if (inGap) { if (t >= gap) { inGap = false; idx++; if (idx >= count) { on = false; return 0; } note(); } return 0; }
                if (t >= dur) { inGap = true; t = 0; return 0; }
                float x = t / dur, sm = x * x * (3 - 2 * x);
                float f = f0 + (f1 - f0) * sm + (type == 1 ? 60f * (float) Math.sin(2 * Math.PI * 28 * t) : 0f);
                ph += (float) (2 * Math.PI * f / sr);
                float env = (float) Math.pow(Math.sin(Math.PI * x), 2);
                float s = amp * 0.18f * env * (float) (Math.sin(ph) + 0.22 * Math.sin(2 * ph) + 0.05 * Math.sin(3 * ph));
                lp += lpA * (s - lp);
                return lp;
            }
        }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                if ((ctl++ & 2047) == 0) busyV = Math.max(0.75f, Math.min(1.4f, 1f + 0.2f * busy.next()));
                next -= 1f / sr;
                if (next <= 0) {
                    for (Call c : calls) if (!c.on) { c.start(); break; }
                    next = r.range(0.5f, 3.0f) / busyV;
                }
                float a = airL.p(r.g()) * 0.004f, b = airR.p(r.g()) * 0.004f;
                for (Call c : calls) if (c.on) { float s = c.next(); a += s * (1 - c.pan); b += s * c.pan; }
                l[j] += a; rr[j] += b;
            }
        }
    }

    /** Wind: gusts that build and die away, a rustle of leaves riding on them. */
    static final class Wind extends Layer {
        final int sr; final Rng r; final BP bl, br; final HP rl, rr2; final LP rumL, rumR; final Slow gust, slow; int ctl; float g = 0.3f, fcs = 400f;
        Wind(int sr, Rng r) {
            this.sr = sr; this.r = r; bl = new BP(400, 0.9f, sr); br = new BP(400, 0.9f, sr); rl = new HP(2600, sr); rr2 = new HP(2600, sr);
            rumL = new LP(140, sr); rumR = new LP(140, sr); gust = new Slow(7f, sr, 256, r); slow = new Slow(23f, sr, 256, r);
        }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                if ((ctl++ & 255) == 0) {
                    g = Math.max(0.7f, Math.min(1.15f, 0.88f + 0.2f * gust.next() + 0.1f * slow.next()));
                    fcs = 230f + 450f * g;
                    bl.set(fcs, 1.3f, sr); br.set(fcs * 1.07f, 1.3f, sr);
                }
                float a = r.g(), b = r.g();
                float amp = g * g;
                float x = bl.p(a) * amp * 0.34f + rl.p(a) * g * g * g * 0.012f + rumL.p(a) * amp * 0.25f;
                float y = br.p(b) * amp * 0.34f + rr2.p(b) * g * g * g * 0.012f + rumR.p(b) * amp * 0.25f;
                l[j] += x; rr[j] += y;
            }
        }
    }

    /** Deep space: a slowly shifting low chord that never settles, a faint breath of air and now and then a far, soft bell, all in a very large room. */
    static final class Space extends Layer {
        final int sr; final Rng r; final int P = 7;
        final double[] fr = new double[P], phL = new double[P], phR = new double[P], lfoPh = new double[P], lfoInc = new double[P]; final float[] pa = {0.5f, 0.5f, 0.6f, 0.5f, 0.4f, 0.3f, 0.2f};
        final BP air; final LP toneL, toneR; final Slow sweep; final Reverb rev; float bell, bellEnv, bellF, bellPh; double bellT; float nextBell; int ctl; float toneFc = 700f;
        Space(int sr, Rng r) {
            this.sr = sr; this.r = r;
            double[] ratio = {1, 1.5, 2, 3, 4, 5, 6};
            for (int i = 0; i < P; i++) { fr[i] = 82.4 * ratio[i]; lfoInc[i] = 2 * Math.PI * r.range(0.015f, 0.07f) / sr; lfoPh[i] = r.range(0f, 6.28f); phL[i] = r.range(0f, 6.28f); phR[i] = r.range(0f, 6.28f); }
            air = new BP(500, 0.5f, sr); toneL = new LP(700, sr); toneR = new LP(700, sr); sweep = new Slow(30f, sr, 512, r);
            rev = new Reverb(sr, 0.86f, 0.5f); nextBell = r.range(4f, 12f);
        }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                if ((ctl++ & 511) == 0) { toneFc = Math.max(500f, Math.min(2600f, 1300f + 500f * sweep.next())); toneL.set(toneFc, sr); toneR.set(toneFc, sr); }
                double a = 0, b = 0;
                for (int i = 0; i < P; i++) {
                    lfoPh[i] += lfoInc[i];
                    double m = 0.68 + 0.32 * Math.sin(lfoPh[i]);
                    double f = fr[i];
                    phL[i] += 2 * Math.PI * f * 0.9992 / sr; phR[i] += 2 * Math.PI * f * 1.0008 / sr;
                    a += Math.sin(phL[i]) * pa[i] * m; b += Math.sin(phR[i]) * pa[i] * m;
                }
                float x = toneL.p((float) a) * 0.05f, y = toneR.p((float) b) * 0.05f;
                float noise = air.p(r.g()) * 0.012f * (0.6f + 0.4f * (float) Math.sin(lfoPh[0] * 0.7));
                nextBell -= 1f / sr;
                if (nextBell <= 0) { bellF = new float[]{440f, 660f, 880f, 990f, 1320f, 1760f}[(int) (r.f() * 6)]; bellT = 0; bell = r.range(0.6f, 1f); nextBell = r.range(8f, 20f); }
                float bs = 0;
                if (bell > 0) {
                    bellT += 1.0 / sr;
                    double env = Math.min(1.0, bellT / 1.2) * Math.exp(-bellT / 5.0);
                    bellPh += 2 * Math.PI * bellF / sr;
                    bs = (float) (env * bell * 0.025 * (Math.sin(bellPh) + 0.3 * Math.sin(bellPh * 2.01)));
                    if (bellT > 22) bell = 0;
                }
                l[j] += x + noise + bs; rr[j] += y + noise * 0.9f + bs * 0.8f;
            }
            rev.process(l, rr, n);
        }
    }

    /** Soft pad: a gentle slow chord progression of long, glowing notes from a pentatonic scale, with an occasional bell, in a big room. */
    static final class Pad extends Layer {
        final int sr; final Rng r; final Note[] notes = new Note[6]; final Reverb rev; int deg = 4; float next, nextBell; double dronePh, droneLfo;
        static final int[] SCALE = {0, 3, 5, 7, 10};   // A minor pentatonic
        Pad(int sr, Rng r) {
            this.sr = sr; this.r = r; for (int i = 0; i < notes.length; i++) notes[i] = new Note(); dronePh = r.range(0f, 6.28f); droneLfo = r.range(0f, 6.28f);
            rev = new Reverb(sr, 0.88f, 0.55f); next = 0.2f; nextBell = r.range(5f, 12f);
        }
        float freq(int d) { int oct = d / 5, s = SCALE[d % 5]; return 220f * (float) Math.pow(2, (oct * 12 + s) / 12.0); }
        final class Note {
            boolean on; float f, t, dur, att, rel, amp, pan; double p1, p2; boolean bell;
            void start(float f, float dur, float amp, boolean bell) {
                on = true; this.f = f; this.dur = dur; this.amp = amp; this.bell = bell; t = 0; att = bell ? 0.005f : 2.2f; rel = bell ? 0f : 3.5f; pan = r.range(0.25f, 0.75f); p1 = r.range(0f, 6.28f); p2 = r.range(0f, 6.28f);
            }
            float next(int ch) {
                if (!on) return 0;
                if (ch == 0) t += 1f / sr;
                double env;
                if (bell) { env = Math.exp(-t / 2.4); if (t > 10) { on = false; return 0; } }
                else {
                    if (t > dur + rel) { on = false; return 0; }
                    env = t < att ? Math.pow(t / att, 2) : t < dur ? 1 : Math.pow(1 - (t - dur) / rel, 2);
                }
                double det = ch == 0 ? 0.9985 : 1.0015;
                if (ch == 0) p1 += 2 * Math.PI * f * det / sr; else p2 += 2 * Math.PI * f * det / sr;
                double p = ch == 0 ? p1 : p2;
                double s = bell ? Math.sin(p) + 0.25 * Math.sin(p * 2.756) : Math.sin(p) + 0.3 * Math.sin(2 * p) + 0.08 * Math.sin(3 * p);
                return (float) (s * env * amp);
            }
        }
        void render(float[] l, float[] rr, int n) {
            for (int j = 0; j < n; j++) {
                next -= 1f / sr;
                if (next <= 0) {
                    int step = (int) (r.f() * 5) - 2;
                    deg = Math.max(0, Math.min(9, deg + step));
                    for (Note nt : notes) if (!nt.on) { nt.start(freq(deg), r.range(6f, 12f), 0.055f, false); break; }
                    if (r.f() < 0.45f) for (Note nt : notes) if (!nt.on) { nt.start(freq(Math.max(0, deg - 5)), r.range(8f, 14f), 0.04f, false); break; }   // a low note under it
                    next = r.range(1.8f, 4.5f);
                }
                nextBell -= 1f / sr;
                if (nextBell <= 0) { for (Note nt : notes) if (!nt.on) { nt.start(freq(Math.min(9, 5 + (int) (r.f() * 5))) * 2f, 10f, 0.05f, true); break; } nextBell = r.range(7f, 16f); }
                droneLfo += 2 * Math.PI * 0.03 / sr;
                dronePh += 2 * Math.PI * 110.0 / sr;
                float drone = (float) (Math.sin(dronePh) * (0.65 + 0.35 * Math.sin(droneLfo)) * 0.045);
                float a = drone, b = drone;
                for (Note nt : notes) if (nt.on) { a += nt.next(0) * (1 - nt.pan) * 2f; b += nt.next(1) * nt.pan * 2f; }
                l[j] += a; rr[j] += b;
            }
            rev.process(l, rr, n);
        }
    }
}
