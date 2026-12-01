package com.taiyeb.daysleft;

import java.io.*;

/** Renders each soundscape to a WAV (for listening and for the numbers): AmbientRender <outdir> <seconds> */
public class AmbientRender {
    static void wav(File f, float[] st, int frames, int sr, float gain) throws IOException {
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))) {
            int bytes = frames * 4;
            o.writeBytes("RIFF"); o.writeInt(Integer.reverseBytes(36 + bytes)); o.writeBytes("WAVEfmt ");
            o.writeInt(Integer.reverseBytes(16)); o.writeShort(Short.reverseBytes((short) 1)); o.writeShort(Short.reverseBytes((short) 2));
            o.writeInt(Integer.reverseBytes(sr)); o.writeInt(Integer.reverseBytes(sr * 4)); o.writeShort(Short.reverseBytes((short) 4)); o.writeShort(Short.reverseBytes((short) 16));
            o.writeBytes("data"); o.writeInt(Integer.reverseBytes(bytes));
            for (int i = 0; i < frames * 2; i++) o.writeShort(Short.reverseBytes((short) Math.max(-32767, Math.min(32767, Math.round(st[i] * gain * 32767)))));
        }
    }
    public static void main(String[] a) throws Exception {
        File dir = new File(a[0]); dir.mkdirs();
        int secs = Integer.parseInt(a[1]), sr = 22050, frames = secs * sr;
        for (int i = 0; i < AmbientSynth.N; i++) {
            AmbientSynth s = new AmbientSynth(sr, 1234 + i);
            float[] lv = new float[AmbientSynth.N]; lv[i] = 1f; s.setLevels(lv);
            float[] out = new float[frames * 2];
            for (int off = 0; off < frames; off += 441) s.render2(out, off, Math.min(441, frames - off));
            double sum = 0, pk = 0; for (int k = 0; k < out.length; k++) { sum += out[k] * out[k]; pk = Math.max(pk, Math.abs(out[k])); }
            System.out.printf("%-15s rms %.4f (%.1f dBFS) peak %.3f%n", AmbientSynth.NAMES[i], Math.sqrt(sum / out.length), 20 * Math.log10(Math.sqrt(sum / out.length)), pk);
            wav(new File(dir, AmbientSynth.NAMES[i].toLowerCase().replace(' ', '_') + ".wav"), out, frames, sr, 1f);
        }
    }
}
