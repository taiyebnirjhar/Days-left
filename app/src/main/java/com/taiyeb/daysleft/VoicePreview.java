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
 * Plays a short passage in a voice, over and over, so the tuning controls (Settings > Natural voice) can be judged by ear while they are moved:
 * the passage is made once and kept (on the phone, so the next time it starts at once), and every change of a control runs the saved sound
 * through the tuning chain again within a fraction of a second.
 */
final class VoicePreview {
    private static final String[] SENTENCES = {
        "\"I never thought it would end like this,\" she said quietly.",
        "\"But here we are, and the real question is: what do we do next?\"",
        "Wealth is not about having a lot of money; it is about having a lot of options.",
    };
    private static volatile int token;
    private static volatile boolean dirty;
    private static volatile AudioTrack current;
    private static String rawKey = "";
    private static short[] raw;
    private static int rawSr = 22050;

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

    /** A control changed: the next 40 ms of sound already use the new settings. */
    static void refresh() { dirty = true; }

    static void play(Context c, NaturalVoice.Voice v, Listener l) {
        final Context app = c.getApplicationContext();
        final int my = ++token;
        new Thread(() -> {
            AudioTrack tr = null;
            String problem = null;
            try {
                if (!loadRaw(app, v, my)) return;
                if (my != token) return;
                final int sr = rawSr;
                int minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                tr = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(minBuf, sr / 4 * 2))   // a quarter of a second: a change is heard that soon
                        .setTransferMode(AudioTrack.MODE_STREAM).build();
                current = tr;
                dirty = false;
                final short[] src = raw;
                short[] proc = VoiceFx.apply(src, sr, NaturalVoice.fx(app, v, 1f));
                int pos = 0;
                tr.play();
                if (l != null) l.onPlaying();
                while (my == token) {
                    if (dirty) {
                        dirty = false;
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
                Dbg.e("Voice", "preview failed", e);
                problem = "Couldn't play the sample.";
            } finally {
                try { if (tr != null) { tr.stop(); tr.release(); } } catch (Throwable ignored) {}
                if (current == tr) current = null;
            }
            if (l != null) l.onEnd(problem);
        }, "voice-preview").start();
    }

    /** The passage as the voice makes it (before the tuning chain): from memory, else from the phone's saved copy, else made now. */
    private static boolean loadRaw(Context app, NaturalVoice.Voice v, int my) throws Exception {
        final int lively = NaturalVoice.lively(app);
        final String key = v.id + "|" + lively;
        if (key.equals(rawKey) && raw != null) return true;
        VoiceCache vc = new VoiceCache(new File(app.getCacheDir(), "voicecache/preview"), 20L << 20);
        final String dk = VoiceCache.key("preview", v.id, String.valueOf(lively), String.valueOf(NeuralSpeaker.BASE_PACE_PUBLIC), "v2", SENTENCES[0], SENTENCES[1], SENTENCES[2]);
        short[] saved = vc.get(dk);
        if (saved != null && saved.length > 100) {
            rawSr = saved[0] * 10;
            raw = java.util.Arrays.copyOfRange(saved, 1, saved.length);
            rawKey = key;
            return true;
        }
        if (!Espeak.init(app)) throw new IllegalStateException("espeak did not start");
        File d = NaturalVoice.dir(app, v);
        float[] nz = NaturalVoice.noise(lively);
        OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder().setModel(new File(d, v.onnxFile()).getPath())
                .setNoiseScale(nz[0]).setNoiseScaleW(nz[1]).setTokens(new File(d, "tokens.txt").getPath()).build();
        String cfgStr = Store.sp(app).getString("voiceCfg", "free:3");
        int thr = 3;
        try { thr = Math.max(1, Math.min(8, Integer.parseInt(cfgStr.substring(cfgStr.indexOf(':') + 1)))); } catch (Exception ignored) {}
        if (cfgStr.startsWith("pin:")) CpuPin.pinBig();
        OfflineTts tts = null;
        try {
            OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(thr).setProvider("cpu").build();
            tts = new OfflineTts(OfflineTtsConfig.builder().setModel(mc).build());
            final int sr = tts.getSampleRate();
            java.util.ArrayList<short[]> parts = new java.util.ArrayList<>();
            int total = 1;
            for (String s : SENTENCES) {
                if (my != token) return false;
                GenerationConfig cfg = new GenerationConfig();
                cfg.setSid(0);
                cfg.setSpeed(NeuralSpeaker.BASE_PACE_PUBLIC);
                cfg.setSilenceScale(1f);
                cfg.setPhonemeCodepoints(Espeak.phonemize(s, v.espeak));
                GeneratedAudio a = tts.generateWithConfig("", cfg);
                short[] sp = VoiceDsp.toPcm(a.getSamples(), sr);
                short[] part = new short[sp.length + (int) (0.5 * sr)];   // a reader's pause after the sentence
                System.arraycopy(sp, 0, part, 0, sp.length);
                parts.add(part);
                total += part.length;
            }
            short[] all = new short[total];
            all[0] = (short) (sr / 10);
            int at = 1;
            for (short[] p : parts) { System.arraycopy(p, 0, all, at, p.length); at += p.length; }
            vc.put(dk, all);
            rawSr = sr;
            raw = java.util.Arrays.copyOfRange(all, 1, all.length);
            rawKey = key;
            return true;
        } finally {
            if (tts != null) try { tts.release(); } catch (Throwable ignored) {}
            CpuPin.unpin();
        }
    }
}
