package com.taiyeb.daysleft;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;

/**
 * Plays the ambient soundscape (rain, waves, fire, crickets, birds, wind, space, pad: AmbientSynth) softly under whatever the reader is playing,
 * the natural voice or an audiobook. It runs while the player plays and fades in and out over ~1.5 s with it; the Settings sheet can also
 * switch it on by itself to try the mix (previewing). Levels are read from the settings about 6 times a second, so a slider is heard at once.
 */
final class Ambient {
    static final int SR = 22050;
    static volatile boolean previewing;
    private static final Object lock = new Object();
    private static Thread th;
    private static volatile boolean wanted;
    private static volatile float[] levels = new float[AmbientSynth.N];
    private static volatile float master = 0.4f;   // overwritten by load()

    // (rain, waves, fire, crickets, birds, wind, space, pad) in percent, and the name
    static final String[] PRESET_NAMES = {"Off", "Rainy night", "Seaside", "Campfire", "Forest dawn", "Deep space"};
    static final int[][] PRESETS = {
        {0, 0, 0, 0, 0, 0, 0, 0},
        {70, 0, 0, 22, 0, 10, 0, 0},
        {0, 70, 0, 0, 40, 14, 0, 0},
        {0, 0, 70, 45, 0, 8, 0, 0},
        {0, 0, 0, 0, 62, 32, 0, 14},
        {0, 0, 0, 0, 0, 0, 80, 32},
    };

    static int level(Context c, int i) { return NaturalVoice.getInt(c, "amb_" + i, 0, 0, 100); }
    static void setLevel(Context c, int i, int pct) { NaturalVoice.setInt(c, "amb_" + i, pct); settingsChanged(c); }
    static int master(Context c) { return NaturalVoice.getInt(c, "ambMaster", 55, 0, 100); }
    static void setMaster(Context c, int pct) { NaturalVoice.setInt(c, "ambMaster", pct); settingsChanged(c); }

    static void applyPreset(Context c, int idx) {
        android.content.SharedPreferences.Editor e = Store.sp(c).edit();
        for (int i = 0; i < AmbientSynth.N; i++) e.putInt("amb_" + i, PRESETS[idx][i]);
        e.putInt("ambPreset", idx).apply();
        settingsChanged(c);
    }

    static boolean configured(Context c) {
        if (master(c) <= 0) return false;
        for (int i = 0; i < AmbientSynth.N; i++) if (level(c, i) > 0) return true;
        return false;
    }

    /** A short description of the mix for the Settings row. */
    static String summary(Context c) {
        if (!configured(c)) return "Off · rain, waves, campfire, crickets, birds, wind, space, a soft pad";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < AmbientSynth.N; i++) if (level(c, i) > 0) { if (sb.length() > 0) sb.append(", "); sb.append(AmbientSynth.NAMES[i].toLowerCase()).append(' ').append(level(c, i)).append('%'); }
        return sb.toString();
    }

    private static void load(Context c) {
        float[] l = new float[AmbientSynth.N];
        for (int i = 0; i < l.length; i++) l[i] = level(c, i) / 100f;
        levels = l;
        float m = master(c) / 100f;
        master = (float) Math.pow(m, 1.5);   // a gentler curve than linear: the lower half of the slider is the useful, quiet range
    }

    static void settingsChanged(Context c) { load(c.getApplicationContext()); update(c); }

    /** Starts or stops the sound to match the player (called whenever the player's state changes) or the Settings preview. */
    static void update(Context c) {
        final Context app = c.getApplicationContext();
        boolean run = (Player.isPlaying() || previewing) && configured(app);
        synchronized (lock) {
            wanted = run;
            if (run && th == null) {
                load(app);
                th = new Thread(() -> loop(app), "ambient");
                th.setPriority(Thread.NORM_PRIORITY + 1);
                th.start();
            }
        }
    }

    private static void loop(Context app) {
        AudioTrack tr = null;
        try {
            AmbientSynth syn = new AmbientSynth(SR, System.nanoTime());
            final int frames = SR / 50;   // 20 ms
            final float[] buf = new float[frames * 2];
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
            final float k = (float) (1 - Math.exp(-1.0 / (1.5 * SR)));   // master fade, per frame
            while (true) {
                boolean run = wanted;
                long now = SystemClock.elapsedRealtime();
                if (now - lastLoad > 160) { load(app); syn.setLevels(levels); lastLoad = now; }
                float tgt = run ? master : 0f;
                if (!run && mg < 0.002f) {
                    if (started) { tr.pause(); tr.flush(); started = false; }
                    if (idleSince == 0) idleSince = now;
                    if (now - idleSince > 8000) {
                        synchronized (lock) { if (!wanted) { th = null; return; } }
                    }
                    Thread.sleep(120);
                    continue;
                }
                idleSince = 0;
                if (!started) { tr.play(); started = true; }
                syn.render(buf, frames);
                for (int i = 0; i < frames; i++) {
                    mg += (tgt - mg) * k;
                    float l = (float) Math.tanh(buf[2 * i] * mg), r = (float) Math.tanh(buf[2 * i + 1] * mg);   // soft limit: a loud mix never clips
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
