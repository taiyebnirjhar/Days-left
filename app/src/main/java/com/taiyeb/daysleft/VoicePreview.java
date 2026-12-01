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

/** Plays one sentence in a voice so it can be judged by ear (Settings > Natural voice). */
final class VoicePreview {
    static final String SAMPLE = "\"I never thought it would end like this,\" she said quietly. Wealth is not about having a lot of money; it is about having a lot of options.";
    private static volatile int token;
    private static volatile AudioTrack current;

    /** Stops a preview that is playing. */
    static void stop() {
        token++;
        AudioTrack t = current;
        try { if (t != null) { t.pause(); t.flush(); } } catch (Throwable ignored) {}
    }

    interface Done { void on(String problem); }

    static void play(Context c, NaturalVoice.Voice v, Done done) {
        final Context app = c.getApplicationContext();
        final int my = ++token;
        new Thread(() -> {
            OfflineTts tts = null;
            AudioTrack tr = null;
            String problem = null;
            try {
                if (!Espeak.init(app)) throw new IllegalStateException("espeak did not start");
                File d = NaturalVoice.dir(app, v);
                float[] nz = NaturalVoice.noise(NaturalVoice.lively(app));   // the liveliness picked in the voice list
                OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder().setModel(new File(d, v.onnxFile()).getPath()).setNoiseScale(nz[0]).setNoiseScaleW(nz[1]).setTokens(new File(d, "tokens.txt").getPath()).build();
                OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(3).setProvider("cpu").build();
                tts = new OfflineTts(OfflineTtsConfig.builder().setModel(mc).build());
                if (my != token) return;
                GenerationConfig cfg = new GenerationConfig();
                cfg.setSpeed(NeuralSpeaker.BASE_PACE_PUBLIC);
                cfg.setSilenceScale(1f);
                cfg.setPhonemeCodepoints(Espeak.phonemize(SAMPLE, v.espeak));
                GeneratedAudio a = tts.generateWithConfig("", cfg);
                float[] f = a.getSamples();
                short[] raw = new short[f.length];
                for (int i = 0; i < f.length; i++) raw[i] = (short) (Math.max(-1f, Math.min(1f, f[i])) * 32767f);
                short[] pcm = TimeStretch.process(raw, a.getSampleRate(), 1f, NaturalVoice.pitch(app, v));   // the pitch picked in the voice list
                int sr = a.getSampleRate();
                tr = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(pcm.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
                tr.write(pcm, 0, pcm.length);
                current = tr;
                if (my != token) return;
                tr.play();
                long end = System.currentTimeMillis() + (long) (pcm.length * 1000.0 / sr) + 400;
                while (my == token && System.currentTimeMillis() < end) Thread.sleep(80);
            } catch (Throwable e) {
                Dbg.e("Voice", "preview failed", e);
                problem = "Couldn't play the sample.";
            } finally {
                try { if (tr != null) { tr.stop(); tr.release(); } } catch (Throwable ignored) {}
                if (current == tr) current = null;
                final OfflineTts t = tts;
                if (t != null) try { t.release(); } catch (Throwable ignored) {}
            }
            if (done != null) done.on(problem);
        }, "voice-preview").start();
    }
}
