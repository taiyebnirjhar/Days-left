package com.taiyeb.daysleft;

import java.util.Random;

/** VoiceFx: each control does what its name says and nothing else. */
public class FxCheck {
    static int bad = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) bad++; }
    static final int SR = 22050;
    static double rms(short[] s, int a, int b) { double t = 0; for (int i = a; i < b; i++) t += s[i] * (double) s[i]; return Math.sqrt(t / Math.max(1, b - a)) / 32768.0; }
    static double db(double r) { return 20 * Math.log10(Math.max(1e-9, r)); }
    static short[] sine(double f, double secs, double amp) { short[] s = new short[(int) (SR * secs)]; for (int i = 0; i < s.length; i++) s[i] = (short) (amp * 32767 * Math.sin(2 * Math.PI * f * i / SR)); return s; }
    static double proj(short[] s, double f, int a, int b) { double re = 0, im = 0; for (int i = a; i < b; i++) { re += s[i] * Math.cos(2 * Math.PI * f * i / SR); im += s[i] * Math.sin(2 * Math.PI * f * i / SR); } return Math.hypot(re, im) * 2 / (b - a) / 32768.0; }
    static VoiceFx.P off() { VoiceFx.P p = new VoiceFx.P(); p.clean = 0; p.smooth = 0; p.room = 0; p.warmDb = 0; return p; }

    public static void main(String[] a) {
        short[] tone = sine(300, 2, 0.3);
        short[] same = VoiceFx.apply(tone, SR, off());
        check(same == tone || java.util.Arrays.equals(same, tone), "all controls at zero: the sound is untouched");

        // clean-up: speech-like bursts over hiss
        Random r = new Random(1);
        short[] sig = new short[SR * 4];
        for (int i = 0; i < sig.length; i++) {
            boolean burst = (i / (SR / 2)) % 2 == 0;
            double v = (burst ? 0.25 * Math.sin(2 * Math.PI * 180 * i / SR) * (1 + 0.5 * Math.sin(2 * Math.PI * 5 * i / SR)) : 0) + 0.003 * r.nextGaussian();
            sig[i] = (short) (v * 32767);
        }
        VoiceFx.P p = off(); p.clean = 100;
        short[] cl = VoiceFx.apply(sig, SR, p);
        double hissBefore = rms(sig, SR / 2 + 2000, SR - 2000), hissAfter = rms(cl, SR / 2 + 2000, SR - 2000);
        double voiceBefore = rms(sig, 2000, SR / 2 - 2000), voiceAfter = rms(cl, 2000, SR / 2 - 2000);
        check(db(hissBefore) - db(hissAfter) > 10, "clean-up: the hiss between words is " + String.format("%.1f", db(hissBefore) - db(hissAfter)) + " dB quieter");
        check(Math.abs(db(voiceBefore) - db(voiceAfter)) < 1.5, "clean-up: the voice itself changes by " + String.format("%.2f", db(voiceAfter) - db(voiceBefore)) + " dB");

        // smoothness: highs down, mids kept
        short[] hi = sine(9000, 1, 0.3), mid = sine(500, 1, 0.3);
        p = off(); p.smooth = 100;
        double dHi = db(rms(VoiceFx.apply(hi, SR, p), 4000, 18000)) - db(rms(hi, 4000, 18000));
        double dMid = db(rms(VoiceFx.apply(mid, SR, p), 4000, 18000)) - db(rms(mid, 4000, 18000));
        check(dHi < -6 && Math.abs(dMid) < 0.5, "smoothness 100: 9 kHz " + String.format("%.1f", dHi) + " dB, 500 Hz " + String.format("%.2f", dMid) + " dB");

        // warmth
        short[] lo = sine(100, 1, 0.2), hi5 = sine(5000, 1, 0.2);
        p = off(); p.warmDb = 6;
        double wLo = db(rms(VoiceFx.apply(lo, SR, p), 4000, 18000)) - db(rms(lo, 4000, 18000)), wHi = db(rms(VoiceFx.apply(hi5, SR, p), 4000, 18000)) - db(rms(hi5, 4000, 18000));
        check(wLo > 3 && wHi < -1.5, "warmth +6: 100 Hz " + String.format("%.1f", wLo) + " dB, 5 kHz " + String.format("%.1f", wHi) + " dB");
        p = off(); p.warmDb = -6;
        wLo = db(rms(VoiceFx.apply(lo, SR, p), 4000, 18000)) - db(rms(lo, 4000, 18000)); wHi = db(rms(VoiceFx.apply(hi5, SR, p), 4000, 18000)) - db(rms(hi5, 4000, 18000));
        check(wLo < -3 && wHi > 1.5, "warmth -6 (brighter): 100 Hz " + String.format("%.1f", wLo) + " dB, 5 kHz " + String.format("%.1f", wHi) + " dB");

        // room: an echo tail appears after a short burst, none at 0
        short[] burst = new short[SR * 2];
        for (int i = 0; i < SR / 10; i++) burst[i] = (short) (0.4 * 32767 * Math.sin(2 * Math.PI * 250 * i / SR));
        p = off(); p.room = 100;
        short[] rv = VoiceFx.apply(burst, SR, p);
        check(rms(rv, SR / 5, SR / 2) > 0.003, "room 100: an echo tail follows the burst (" + String.format("%.1f", db(rms(rv, SR / 5, SR / 2))) + " dB)");
        p.room = 0;
        check(rms(VoiceFx.apply(burst, SR, p), SR / 5, SR / 2) < 1e-6, "room 0: no tail");
        int peak = 0; for (short v : rv) peak = Math.max(peak, Math.abs(v));
        check(peak <= 0.96 * 32767, "the chain never clips (peak " + peak / 32767.0 + ")");

        // speed and pitch pass through
        p = off(); p.speed = 1.5f; p.pitch = 2f;
        short[] sp = VoiceFx.apply(tone, SR, p);
        check(Math.abs(sp.length / (double) tone.length * 1.5 - 1) < 0.03, "speed still follows the setting");
        System.out.println(bad == 0 ? "FX CHECKS PASSED" : "FX CHECKS FAILED");
        if (bad != 0) System.exit(1);
    }
}
