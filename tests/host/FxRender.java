package com.taiyeb.daysleft;

import java.io.*;
import java.nio.file.*;

/** Runs the app's real tuning chain on a speech WAV: FxRender in.wav out.wav pace pitch warm clean smooth room speed */
public class FxRender {
    static short[] readWav(String p, int[] sr) throws IOException {
        byte[] b = Files.readAllBytes(Paths.get(p));
        sr[0] = (b[24] & 255) | (b[25] & 255) << 8 | (b[26] & 255) << 16;
        int n = (b.length - 44) / 2; short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) ((b[44 + 2 * i] & 255) | (b[45 + 2 * i] << 8));
        return s;
    }
    static void writeWav(String p, short[] s, int sr) throws IOException {
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(p)))) {
            int bytes = s.length * 2;
            o.writeBytes("RIFF"); o.writeInt(Integer.reverseBytes(36 + bytes)); o.writeBytes("WAVEfmt "); o.writeInt(Integer.reverseBytes(16));
            o.writeShort(Short.reverseBytes((short) 1)); o.writeShort(Short.reverseBytes((short) 1)); o.writeInt(Integer.reverseBytes(sr)); o.writeInt(Integer.reverseBytes(sr * 2));
            o.writeShort(Short.reverseBytes((short) 2)); o.writeShort(Short.reverseBytes((short) 16)); o.writeBytes("data"); o.writeInt(Integer.reverseBytes(bytes));
            for (short v : s) o.writeShort(Short.reverseBytes(v));
        }
    }
    public static void main(String[] a) throws Exception {
        int[] sr = new int[1];
        short[] raw = readWav(a[0], sr);
        float[] f = new float[raw.length]; for (int i = 0; i < f.length; i++) f[i] = raw[i] / 32768f;
        short[] pcm = VoiceDsp.toPcm(f, sr[0]);
        short[] padded = new short[pcm.length + sr[0] / 2]; System.arraycopy(pcm, 0, padded, 0, pcm.length);   // the pause after a sentence
        VoiceFx.P p = VoiceFx.P.from(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5]), Integer.parseInt(a[6]), Integer.parseInt(a[7]), Float.parseFloat(a[8]));
        short[] shifted = p.pitch == 0f ? padded : TimeStretch.resample(padded, Math.pow(2, p.pitch / 12.0));   // pitch = resampling (the engine already spoke p times slower)
        writeWav(a[1], VoiceFx.apply(shifted, sr[0], p), sr[0]);
    }
}
