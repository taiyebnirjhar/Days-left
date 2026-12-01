package com.taiyeb.daysleft;

import java.io.File;
import java.nio.file.Files;

/** TimeStretch: right length, same pitch, same loudness. VoiceCache: round trip, keys, pruning. */
public class StretchCheck {
    static int bad = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) bad++; }

    static short[] tone(int sr, double secs, double f) {
        short[] s = new short[(int) (sr * secs)];
        for (int i = 0; i < s.length; i++) s[i] = (short) (8000 * Math.sin(2 * Math.PI * f * i / sr) * (0.6 + 0.4 * Math.sin(2 * Math.PI * 3 * i / sr)));
        return s;
    }
    static double freq(short[] s, int sr) {   // zero crossings upward
        int c = 0;
        for (int i = 1; i < s.length; i++) if (s[i - 1] < 0 && s[i] >= 0) c++;
        return c / (s.length / (double) sr);
    }
    static double rms(short[] s) { double t = 0; for (short v : s) t += v * (double) v; return Math.sqrt(t / s.length); }

    public static void main(String[] a) throws Exception {
        int sr = 22050;
        short[] in = tone(sr, 3, 180);
        // pitch by resampling: the pitch moves by the ratio, the length by the inverse (the engine speaks p times slower first to keep the length)
        for (float st : new float[]{-3f, -2f, 2f, 3f}) {
            double pr = Math.pow(2, st / 12.0);
            short[] o = TimeStretch.resample(in, pr);
            double f1 = freq(o, sr);
            check(Math.abs(f1 - 180 * pr) < 180 * pr * 0.04, "pitch " + st + " semitones: " + String.format("%.1f", f1) + " Hz (wanted " + String.format("%.1f", 180 * pr) + ")");
            check(Math.abs(o.length * pr / in.length - 1) < 0.01, "pitch " + st + ": the length is " + String.format("%.3f", o.length / (double) in.length) + " of the original (1/ratio)");
            double r = rms(o) / rms(in);
            check(r > 0.9 && r < 1.1, "pitch " + st + ": loudness kept " + String.format("%.2f", r));
        }
        check(TimeStretch.resample(new short[0], 1.2).length == 0, "an empty sentence resamples to nothing");

        // PcmDecoder.toStereo: mono is copied to both sides, other rates are resampled to the output rate with the right length
        short[] mono = new short[4410]; for (int i = 0; i < mono.length; i++) mono[i] = (short) (3000 * Math.sin(2 * Math.PI * 440 * i / 44100.0));
        short[] st = PcmDecoder.toStereo(mono, mono.length, 1, 44100, 44100);
        boolean same = st.length == mono.length * 2; for (int i = 0; same && i < mono.length; i++) if (st[2 * i] != mono[i] || st[2 * i + 1] != mono[i]) same = false;
        check(same, "mono recording -> stereo: both sides carry the sound");
        short[] up = PcmDecoder.toStereo(mono, mono.length, 1, 22050, 44100);
        check(Math.abs(up.length / 2 - mono.length * 2) <= 2, "22.05 kHz recording -> 44.1 kHz: twice as many frames (" + up.length / 2 + ")");
        short[] two = new short[mono.length * 2]; for (int i = 0; i < mono.length; i++) { two[2 * i] = mono[i]; two[2 * i + 1] = (short) -mono[i]; }
        short[] kept = PcmDecoder.toStereo(two, mono.length, 2, 44100, 44100);
        check(java.util.Arrays.equals(kept, two), "stereo recording at the output rate is left untouched");
        File d = Files.createTempDirectory("vc").toFile();
        VoiceCache c = new VoiceCache(d, 3000);
        String k1 = VoiceCache.key("miro", "1", "0.8", "v1", "Hello there.", "0.00");
        String k2 = VoiceCache.key("miro", "2", "0.8", "v1", "Hello there.", "0.00");
        check(!k1.equals(k2) && k1.length() == 40, "the key changes with the liveliness");
        short[] p = tone(8000, 0.1, 200);
        c.put(k1, p);
        short[] back = c.get(k1);
        check(back != null && java.util.Arrays.equals(back, p), "a saved sentence comes back exactly");
        check(c.get(k2) == null, "a sentence never made is not found");
        for (int i = 0; i < 5; i++) { File f = new File(d, "x" + i + ".pcm"); Files.write(f.toPath(), new byte[400]); f.setLastModified(1000L * (i + 1)); }
        c.prune();
        check(c.size() <= 3000, "pruning keeps the folder under the limit (" + c.size() + " bytes)");
        check(new File(d, "x4.pcm").exists() && !new File(d, "x0.pcm").exists(), "the oldest files go first");
        System.out.println(bad == 0 ? "STRETCH AND CACHE CHECKS PASSED" : "STRETCH AND CACHE CHECKS FAILED");
        if (bad != 0) System.exit(1);
    }
}
