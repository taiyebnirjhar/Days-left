package com.taiyeb.daysleft;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;

/**
 * Plays the ambient soundscape (rain, waves, fire, crickets, birds, wind, space, soft music) softly under whatever the reader is playing, the
 * natural voice or an audiobook. Real recordings (AmbientCatalog / AmbientLibrary), each played as a texture that never loops (AmbientTexture):
 * random stretches faded into each other. Runs while the player plays and fades in and out over ~1.5 s with it; the Settings sheet can also switch
 * it on by itself to try the mix (previewing). Levels are read from the settings about 6 times a second, so a slider is heard at once.
 */
final class Ambient {
    static final int N = 8;
    static final int SR = AmbientLibrary.SR;
    static volatile boolean previewing;
    private static final Object lock = new Object();
    private static Thread th;
    private static volatile boolean wanted;
    private static volatile float[] levels = new float[N];
    private static volatile float master = 0.4f;

    /** True while the sound is meant to be playing (tests and the Settings row use it). */
    static boolean running() { synchronized (lock) { return wanted && th != null; } }

    static String name(int i) { return AmbientCatalog.NAMES[i]; }
    static int level(Context c, int i) { return NaturalVoice.getInt(c, "amb_" + i, 0, 0, 100); }
    static void setLevel(Context c, int i, int pct) { NaturalVoice.setInt(c, "amb_" + i, pct); settingsChanged(c); }
    static int master(Context c) { return NaturalVoice.getInt(c, "ambMaster", 55, 0, 100); }
    static void setMaster(Context c, int pct) { NaturalVoice.setInt(c, "ambMaster", pct); settingsChanged(c); }

    /** One sound at a time (the default): sound i at full level, every other one off. i < 0 = none. */
    static void choose(Context c, int i) {
        android.content.SharedPreferences.Editor e = Store.sp(c).edit();
        for (int k = 0; k < N; k++) e.putInt("amb_" + k, k == i ? 100 : 0);
        e.apply();
        settingsChanged(c);
    }

    /** The sound that is on when only one is: its index, or -1 (none, or several mixed). */
    static int chosen(Context c) {
        int on = -1, n = 0;
        for (int i = 0; i < N; i++) if (level(c, i) > 0) { on = i; n++; }
        return n == 1 ? on : -1;
    }

    /** The loudest sound (for going from a mix back to one sound), -1 if all are off. */
    static int loudest(Context c) {
        int best = -1, bl = 0;
        for (int i = 0; i < N; i++) if (level(c, i) > bl) { bl = level(c, i); best = i; }
        return best;
    }

    /** Per book: the background sound plays with this book (audio file or the app's voice). On unless the reader switched it off. */
    static boolean bookOn(Context c, int itemId) { return Store.flag(c, "ambBook_" + itemId, true); }
    static void setBookOn(Context c, int itemId, boolean on) { Store.setFlag(c, "ambBook_" + itemId, on); }

    static boolean mixing(Context c) { return Store.sp(c).getBoolean("ambMix", false); }
    static void setMixing(Context c, boolean on) { Store.sp(c).edit().putBoolean("ambMix", on).apply(); }

    static boolean configured(Context c) {
        if (master(c) <= 0) return false;
        for (int i = 0; i < N; i++) if (level(c, i) > 0) return true;
        return false;
    }

    /** A short description of the mix for the Settings row. */
    static String summary(Context c) {
        if (!configured(c)) return "Off · rain, waves, campfire, crickets, birds, wind, space, soft music";
        int one = chosen(c);
        if (one >= 0) return name(one);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < N; i++) if (level(c, i) > 0) { if (sb.length() > 0) sb.append(", "); sb.append(name(i).toLowerCase()).append(' ').append(level(c, i)).append('%'); }
        return sb.toString();
    }

    /** The line under a sound's slider in Settings. */
    static String status(Context c, int i) { return AmbientLibrary.status(c, i, level(c, i) > 0); }

    /** Fetches (in the background, one at a time) the recordings of every sound that is switched on and not on the phone yet. */
    static void pump(Context c) {
        for (int i = 0; i < N; i++) if (level(c, i) > 0 && !AmbientLibrary.installed(c, i)) AmbientLibrary.ensure(c, i);
    }

    private static void load(Context c) {
        float[] l = new float[N];
        for (int i = 0; i < l.length; i++) l[i] = level(c, i) / 100f;
        levels = l;
        master = (float) Math.pow(master(c) / 100f, 1.5);   // a gentler curve than linear: the lower half of the slider is the useful, quiet range
    }

    static void settingsChanged(Context c) { load(c.getApplicationContext()); pump(c.getApplicationContext()); update(c); }

    /** Starts or stops the sound to match the player (called whenever the player's state changes) or the Settings preview. */
    static void update(Context c) {
        final Context app = c.getApplicationContext();
        boolean run = (previewing || (Player.isPlaying() && bookOn(app, Player.itemId))) && configured(app);
        synchronized (lock) {
            wanted = run;
            if (run && th == null) {
                load(app);
                th = new Thread(() -> loop(app), "ambient");
                th.setPriority(Thread.NORM_PRIORITY + 1);
                th.setDaemon(true);
                th.start();
            }
        }
    }

    private static void loop(Context app) {
        AudioTrack tr = null;
        final AmbientTexture[] tex = new AmbientTexture[N];
        final boolean[] here = new boolean[N];
        final float[] gain = new float[N];
        final long[] offSince = new long[N];
        try {
            final int frames = SR / 50;   // 20 ms
            final float[] bl = new float[frames], br = new float[frames], ml = new float[frames], mr = new float[frames];
            final short[] pcm = new short[frames * 2];
            int minBuf = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            tr = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(Math.max(minBuf, SR * 4 / 3))   // ~0.33 s: a slider is heard within that
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            float mg = 0f;
            boolean started = false;
            long idleSince = 0, lastLoad = 0;
            final float k = (float) (1 - Math.exp(-1.0 / (1.5 * SR)));         // master fade, per frame
            final float kg = (float) (1 - Math.exp(-1.0 / (0.5 * SR)));        // a sound's own level, per frame
            while (true) {
                boolean run = wanted;
                long now = SystemClock.elapsedRealtime();
                if (now - lastLoad > 160) {
                    load(app); lastLoad = now;
                    for (int i = 0; i < N; i++) here[i] = AmbientLibrary.installed(app, i);
                }
                float tgt = run ? master : 0f;
                if (!run && mg < 0.002f) {
                    if (started) { tr.pause(); tr.flush(); started = false; }
                    if (idleSince == 0) idleSince = now;
                    if (now - idleSince > 8000) { synchronized (lock) { if (!wanted) { th = null; return; } } }
                    Thread.sleep(120);
                    continue;
                }
                idleSince = 0;
                if (!started) { tr.play(); started = true; }
                java.util.Arrays.fill(ml, 0f); java.util.Arrays.fill(mr, 0f);
                float[] lv = levels;
                for (int i = 0; i < N; i++) {
                    if (lv[i] > 0 && here[i] && tex[i] == null) tex[i] = new AmbientTexture(AmbientLibrary.source(app, i, System.nanoTime() + i), SR, AmbientLibrary.XFADE_SECONDS);
                    if (tex[i] == null) continue;
                    java.util.Arrays.fill(bl, 0f); java.util.Arrays.fill(br, 0f);
                    tex[i].render(bl, br, frames);
                    float g = gain[i], t = tex[i].started() ? lv[i] : 0f;
                    for (int j = 0; j < frames; j++) { g += (t - g) * kg; ml[j] += bl[j] * g; mr[j] += br[j] * g; }
                    gain[i] = g;
                    // a sound that has been off for a while gives its memory back (two stretches of a recording are about 20 MB)
                    if (lv[i] == 0 && g < 1e-4f) { if (offSince[i] == 0) offSince[i] = now; else if (now - offSince[i] > 20000) { tex[i] = null; offSince[i] = 0; gain[i] = 0; } } else offSince[i] = 0;
                    AmbientTexture tx = tex[i];
                    if (tx != null && tx.lastError != null) { Dbg.e("Ambient", "a recording could not be read", tx.lastError); tx.lastError = null; }
                }
                for (int i = 0; i < frames; i++) {
                    mg += (tgt - mg) * k;
                    float l = (float) Math.tanh(ml[i] * mg), r = (float) Math.tanh(mr[i] * mg);   // soft limit: a loud mix never clips
                    pcm[2 * i] = (short) (l * 32000f); pcm[2 * i + 1] = (short) (r * 32000f);
                }
                int w = tr.write(pcm, 0, pcm.length);
                if (w < 0) throw new IllegalStateException("AudioTrack " + w);
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable e) {
            Dbg.e("Ambient", "ambient sound stopped", e);
        } finally {
            try { if (tr != null) { tr.stop(); tr.release(); } } catch (Throwable ignored) {}
            synchronized (lock) { th = null; }
        }
    }
}
