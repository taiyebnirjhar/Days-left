package com.taiyeb.daysleft;

import java.io.File;

/**
 * Keeps the voice's work on the phone's fast cores. The SM-M145F (Snapdragon 680) has four fast cores (2.4 GHz, cpu4-7) and four slow ones
 * (1.9 GHz, cpu0-3); a thread the system puts on a slow core makes a whole parallel step wait. The mask is the cores with the highest max
 * frequency, read from sysfs, so it follows whatever phone this runs on. A thread created by a pinned thread inherits the pinning.
 */
final class CpuPin {
    static { try { System.loadLibrary("dayswhisper"); } catch (UnsatisfiedLinkError e) { /* pinning is optional */ } }
    private static native boolean nPin(long mask);

    private static long bigMask = -1;
    private static int bigCount;

    private static synchronized void find() {
        if (bigMask >= 0) return;
        int n = Runtime.getRuntime().availableProcessors();
        long[] f = new long[n];
        long max = 0;
        for (int i = 0; i < n; i++) {
            try { f[i] = Long.parseLong(new String(java.nio.file.Files.readAllBytes(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq").toPath())).trim()); } catch (Throwable e) { f[i] = 0; }
            max = Math.max(max, f[i]);
        }
        long m = 0; int c = 0;
        for (int i = 0; i < n; i++) if (max > 0 && f[i] == max) { m |= 1L << i; c++; }
        // all cores equal (or unreadable): there is nothing to choose, do not pin
        bigMask = c == n || c == 0 ? 0 : m;
        bigCount = bigMask == 0 ? 0 : c;
    }

    static int bigCores() { find(); return bigCount; }

    /** Pin the calling thread to the fast cores (false when this phone has no big/little split or the call failed). */
    static boolean pinBig() {
        find();
        if (bigMask == 0) return false;
        try { return nPin(bigMask); } catch (Throwable e) { return false; }
    }

    /** Let the calling thread run on every core again. */
    static void unpin() { try { nPin(0); } catch (Throwable ignored) {} }
}
