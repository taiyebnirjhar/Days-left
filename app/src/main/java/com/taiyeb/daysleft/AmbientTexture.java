package com.taiyeb.daysleft;

/**
 * A soundscape that never repeats, made of real recordings: instead of looping a file (a loop has a start and an end that can be heard coming
 * round), the texture plays a stretch of a recording picked at random, and some seconds before it ends it fades the next stretch in, picked
 * somewhere else (another part of the file, or another recording of the same kind). The fade is equal-power, so the loudness does not dip or
 * bump. Which stretch comes next is never the same twice in a row, so there is no pattern to learn. Pure Java (the decoding is behind
 * `Source`), tested on the host.
 */
final class AmbientTexture {
    /** Hands over the next stretch as interleaved stereo 16-bit at the texture's sample rate; may take a while (it is called off the audio thread). */
    interface Source { short[] next() throws Exception; }

    private final Source src;
    private final int sr, xfade;
    private volatile short[] ready;
    private volatile boolean loading;
    private short[] cur, nxt;
    private int pos, npos, xpos;
    private final Object lock = new Object();
    volatile int underruns;
    volatile Throwable lastError;   // the last failure to load a stretch (the engine logs it)

    private final boolean sync;   // tests: load on the calling thread (they render faster than real time)

    AmbientTexture(Source src, int sr, double xfadeSeconds) { this(src, sr, xfadeSeconds, false); }

    AmbientTexture(Source src, int sr, double xfadeSeconds, boolean sync) { this.src = src; this.sr = sr; this.sync = sync; this.xfade = Math.max(64, (int) (xfadeSeconds * sr)); request(); }

    private void request() {
        synchronized (lock) { if (loading || ready != null) return; loading = true; }
        Runnable job = () -> {
            short[] s = null;
            try { s = src.next(); } catch (Throwable e) { lastError = e; }
            synchronized (lock) { ready = s != null && s.length >= 4 ? s : null; loading = false; }
        };
        if (sync) { job.run(); return; }
        Thread t = new Thread(job, "ambient-load");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** True once the first stretch is in memory. */
    boolean started() { return cur != null; }

    /** Adds `n` frames (stereo) of the texture into l and r. */
    void render(float[] l, float[] r, int n) {
        final float k = 1f / 32768f;
        for (int j = 0; j < n; j++) {
            if (cur == null) {
                short[] s = ready;
                if (s == null) { request(); continue; }
                synchronized (lock) { cur = ready; ready = null; }
                pos = 0; nxt = null;
                request();
            }
            int frames = cur.length / 2;
            if (nxt == null && frames - pos <= xfade) {
                short[] s = ready;
                if (s != null) { synchronized (lock) { nxt = ready; ready = null; } npos = 0; xpos = 0; request(); }
            }
            float a, b;
            if (nxt != null) {
                double t = Math.min(1.0, xpos / (double) xfade);
                float go = (float) Math.cos(t * Math.PI / 2), gi = (float) Math.sin(t * Math.PI / 2);
                int ni = Math.min(npos, nxt.length / 2 - 1) * 2;
                a = (cur[Math.min(pos, frames - 1) * 2] * go + nxt[ni] * gi) * k;
                b = (cur[Math.min(pos, frames - 1) * 2 + 1] * go + nxt[ni + 1] * gi) * k;
                pos++; npos++; xpos++;
                if (xpos >= xfade || pos >= frames) { cur = nxt; pos = npos; nxt = null; request(); }
            } else if (pos < frames) {
                a = cur[pos * 2] * k; b = cur[pos * 2 + 1] * k;
                pos++;
            } else {
                // the stretch ended and the next one is not ready (a very slow phone): hold the last sound quietly rather than click
                underruns++;
                cur = null; a = 0; b = 0;
                request();
            }
            l[j] += a; r[j] += b;
        }
    }
}
