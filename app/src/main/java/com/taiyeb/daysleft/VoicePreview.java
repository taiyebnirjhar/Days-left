package com.taiyeb.daysleft;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;

/**
 * Plays a short passage in a voice, over and over, so the tuning controls (Settings > Natural voice) can be judged by ear while they are moved.
 * The colour controls (warmth, clean-up, smoothness, room) re-run the saved sound through the chain within ~40 ms of audio. The pace and the pitch are made by
 * the voice engine and a resampling (no time-stretching, see NeuralSpeaker.Plan), so a change of those makes the passage again in the background (about
 * 3 s on the phone) and swaps it in, while the old one keeps playing.
 */
final class VoicePreview {
    private static final String[] SENTENCES = {
        "\"I never thought it would end like this,\" she said quietly.",
        "\"But here we are, and the real question is: what do we do next?\"",
        "Wealth is not about having a lot of money; it is about having a lot of options.",
    };
    private static volatile int token;
    private static volatile boolean dirty, needSynth;
    private static volatile long synthAt;
    private static volatile AudioTrack current;
    private static volatile short[] src;       // the passage at the chosen pace and pitch, before the colour chain
    private static volatile int srcSr = 22050, srcVer;

    interface Listener {
        /** The sound has started (until then the play button spins). */
        void onPlaying();
        /** It stopped; problem is null for a normal stop. */
        void onEnd(String problem);
    }

    /** Stops the preview. */
    static void stop() {
        token++;
        AudioTrack t = current;
        try { if (t != null) { t.pause(); t.flush(); } } catch (Throwable ignored) {}
    }

    /** A colour control changed: the next 40 ms of sound already use it. */
    static void refresh() { dirty = true; }

    /** The pace or the pitch changed: make the passage again (after the slider has settled) and swap it in. */
    static void resynth() { needSynth = true; synthAt = System.currentTimeMillis() + 450; }

    static void play(Context c, NaturalVoice.Voice v, Listener l) {
        final Context app = c.getApplicationContext();
        final int my = ++token;
        src = null; needSynth = false; dirty = false;
        new Thread(() -> make(app, v, my, l), "voice-preview-make").start();
    }

    /** One passage for the current pace and pitch: from the phone's saved copy, else made now with the engine (which is kept for the next change). */
    private static void make(Context app, NaturalVoice.Voice v, int my, Listener l) {
        OfflineTts tts = null;
        boolean playbackStarted = false;
        String problem = null;
        try {
            if (!Espeak.init(app)) throw new IllegalStateException("espeak did not start");
            VoiceCache vc = new VoiceCache(new File(app.getCacheDir(), "voicecache/preview"), 20L << 20);
            while (my == token) {
                final int pace = NaturalVoice.pace(app);
                final double pitch = Math.pow(2, NaturalVoice.pitch(app, v) / 12.0);
                final float engine = (float) (pace / 100.0 / pitch);
                final int lively = NaturalVoice.lively(app);
                final String dk = VoiceCache.key("preview", v.id, String.valueOf(lively), String.valueOf(NeuralSpeaker.BASE_PACE_PUBLIC), "v3", String.valueOf(Math.round(engine * 100)), SENTENCES[0], SENTENCES[1], SENTENCES[2]);
                short[] saved = vc.get(dk);
                short[] all;
                int sr;
                if (saved != null && saved.length > 100) {
                    sr = saved[0] * 10;
                    all = java.util.Arrays.copyOfRange(saved, 1, saved.length);
                } else {
                    if (tts == null) {
                        File d = NaturalVoice.dir(app, v);
                        float[] nz = NaturalVoice.noise(lively);
                        OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder().setModel(new File(d, v.onnxFile()).getPath())
                                .setNoiseScale(nz[0]).setNoiseScaleW(nz[1]).setTokens(new File(d, "tokens.txt").getPath()).build();
                        String cfgStr = Store.sp(app).getString("voiceCfg", "free:3");
                        int thr = 3;
                        try { thr = Math.max(1, Math.min(8, Integer.parseInt(cfgStr.substring(cfgStr.indexOf(':') + 1)))); } catch (Exception ignored) {}
                        if (cfgStr.startsWith("pin:")) CpuPin.pinBig();
                        OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(thr).setProvider("cpu").build();
                        tts = new OfflineTts(OfflineTtsConfig.builder().setModel(mc).build());
                    }
                    sr = tts.getSampleRate();
                    java.util.ArrayList<short[]> parts = new java.util.ArrayList<>();
                    int total = 1;
                    for (String s : SENTENCES) {
                        if (my != token) return;
                        GenerationConfig cfg = new GenerationConfig();
                        cfg.setSid(0);
                        cfg.setSpeed(Math.max(0.45f, Math.min(3.0f, NeuralSpeaker.BASE_PACE_PUBLIC * engine)));
                        cfg.setSilenceScale(1f);
                        cfg.setPhonemeCodepoints(Espeak.phonemize(s, v.espeak));
                        GeneratedAudio a = tts.generateWithConfig("", cfg);
                        short[] sp = VoiceDsp.toPcm(a.getSamples(), sr);
                        short[] part = new short[sp.length + (int) (0.5 * sr * pitch)];   // a reader's pause after the sentence (resampling below turns it into 0.5 s at the chosen pace)
                        System.arraycopy(sp, 0, part, 0, sp.length);
                        parts.add(part);
                        total += part.length;
                    }
                    all = new short[total - 1];
                    int at = 0;
                    for (short[] p : parts) { System.arraycopy(p, 0, all, at, p.length); at += p.length; }
                    short[] store = new short[all.length + 1];
                    store[0] = (short) (sr / 10);
                    System.arraycopy(all, 0, store, 1, all.length);
                    vc.put(dk, store);
                }
                if (my != token) return;
                src = pitch == 1.0 ? all : TimeStretch.resample(all, pitch);
                srcSr = sr; srcVer++;
                if (!playbackStarted) { playbackStarted = true; final int sr0 = sr; new Thread(() -> playLoop(app, v, my, sr0, l), "voice-preview").start(); }
                // wait for the next change of pace or pitch (debounced: a slider sends many)
                while (my == token && !needSynth) Thread.sleep(60);
                while (my == token && System.currentTimeMillis() < synthAt) Thread.sleep(40);
                needSynth = false;
            }
        } catch (Throwable e) {
            Dbg.e("Voice", "preview failed", e);
            problem = "Couldn't play the sample.";
            if (!playbackStarted && l != null && my == token) l.onEnd(problem);
        } finally {
            if (tts != null) try { tts.release(); } catch (Throwable ignored) {}
            CpuPin.unpin();
        }
    }

    private static void playLoop(Context app, NaturalVoice.Voice v, int my, int sr, Listener l) {
        AudioTrack tr = null;
        String problem = null;
        try {
            int minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            tr = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(Math.max(minBuf, sr / 4 * 2))   // a quarter of a second: a change is heard that soon
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            current = tr;
            dirty = false;
            int ver = srcVer;
            short[] proc = VoiceFx.apply(src, sr, NaturalVoice.fx(app, v, 1f));
            int pos = 0;
            tr.play();
            if (l != null) l.onPlaying();
            while (my == token) {
                if (dirty || ver != srcVer) {
                    dirty = false; ver = srcVer;
                    short[] np = VoiceFx.apply(src, sr, NaturalVoice.fx(app, v, 1f));
                    pos = (int) ((long) pos * np.length / Math.max(1, proc.length));   // carry on from the same place of the passage
                    proc = np;
                }
                int n = Math.min(sr / 25, proc.length - pos);   // 40 ms
                if (n <= 0) { short[] gap = new short[sr / 2]; tr.write(gap, 0, gap.length); pos = 0; continue; }
                int w = tr.write(proc, pos, n);
                if (w < 0) throw new IllegalStateException("AudioTrack " + w);
                pos += w;
            }
        } catch (Throwable e) {
            Dbg.e("Voice", "preview playback failed", e);
            problem = "Couldn't play the sample.";
        } finally {
            try { if (tr != null) { tr.stop(); tr.release(); } } catch (Throwable ignored) {}
            if (current == tr) current = null;
        }
        if (l != null) l.onEnd(problem);
    }
}
