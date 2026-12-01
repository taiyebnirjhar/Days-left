package com.taiyeb.daysleft;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Random;

/**
 * The recordings behind the ambient sounds (AmbientCatalog: free CC0 field recordings from freesound.org, cut, levelled and compressed, kept in
 * the app's GitHub repository under ambient/). A sound is fetched once, in the background (DownloadService), when it is first switched on;
 * `Source` then hands the texture random stretches of its recordings.
 */
final class AmbientLibrary {
    private AmbientLibrary() {}

    static final int SR = 44100;
    static final double SEG_SECONDS = 50, XFADE_SECONDS = 9;

    static volatile int dlScene = -1;       // the scene being downloaded, -1 = none
    static volatile int dlPct = -1;
    static volatile String error = "";
    static volatile int errorScene = -1;

    static File dir(Context c) { File d = new File(c.getFilesDir(), "ambient"); d.mkdirs(); return d; }
    static File file(Context c, int scene, int n) { return new File(dir(c), AmbientCatalog.FILES[scene][n][0].replace('/', '_')); }

    static boolean installed(Context c, int scene) {
        for (int n = 0; n < AmbientCatalog.FILES[scene].length; n++) {
            File f = file(c, scene, n);
            if (!f.exists() || f.length() != Long.parseLong(AmbientCatalog.FILES[scene][n][1])) return false;
        }
        return true;
    }

    static long bytes(int scene) { long t = 0; for (String[] f : AmbientCatalog.FILES[scene]) t += Long.parseLong(f[1]); return t; }

    /** Starts the download of a scene in the background unless it is here or already being fetched. */
    static void ensure(Context c, int scene) {
        if (installed(c, scene) || dlScene == scene) return;
        if (dlScene >= 0) return;   // one at a time; the next call (a moment later) starts the next
        dlScene = scene; dlPct = 0; error = ""; errorScene = -1;
        DownloadService.enqueue(c.getApplicationContext(), "ambient:" + scene);
    }

    /** A line for the Settings sheet under a sound's slider ("" = nothing to say). */
    static String status(Context c, int scene, boolean wanted) {
        if (installed(c, scene)) return "";
        if (dlScene == scene) return "Downloading the recordings… " + Math.max(0, dlPct) + "%";
        if (errorScene == scene && !error.isEmpty()) return error;
        return wanted ? "Needs a download of " + (bytes(scene) / 1000000 + 1) + " MB" : (bytes(scene) / 1000000 + 1) + " MB, downloaded when you switch it on";
    }

    /** Blocking; called by DownloadService. Resumable, sizes checked, 6 tries per file. */
    static void download(Context c, int scene, boolean[] cancel) throws Exception {
        String[][] fs = AmbientCatalog.FILES[scene];
        long total = 0, have0 = 0;
        for (int n = 0; n < fs.length; n++) { long sz = Long.parseLong(fs[n][1]); total += sz; File f = file(c, scene, n); if (f.exists()) have0 += Math.min(f.length(), sz); }
        if (c.getFilesDir().getUsableSpace() < total - have0 + 80L * 1024 * 1024) throw new java.io.IOException("not enough free space");
        long done = 0;
        for (int n = 0; n < fs.length; n++) {
            long size = Long.parseLong(fs[n][1]);
            File f = file(c, scene, n);
            if (f.exists() && f.length() == size) { done += size; continue; }
            File tmp = new File(f.getPath() + ".part");
            Exception last = null; boolean ok = false;
            for (int attempt = 1; attempt <= 6 && !ok; attempt++) {
                if (cancel[0]) throw new Exception("cancelled");
                try {
                    long have = tmp.exists() ? tmp.length() : 0;
                    if (have > size) { tmp.delete(); have = 0; }
                    HttpURLConnection con = (HttpURLConnection) new URL(AmbientCatalog.BASE + fs[n][0]).openConnection();
                    con.setConnectTimeout(15000); con.setReadTimeout(20000); con.setInstanceFollowRedirects(true);
                    if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
                    int code = con.getResponseCode();
                    boolean resumed = code == 206;
                    if (code == 416) { tmp.delete(); continue; }
                    if (code != 200 && code != 206) throw new java.io.IOException("server answered " + code);
                    if (!resumed) have = 0;
                    try (InputStream in = con.getInputStream(); FileOutputStream out = new FileOutputStream(tmp, resumed)) {
                        byte[] buf = new byte[64 * 1024];
                        long got = have; int r;
                        while ((r = in.read(buf)) > 0) {
                            if (cancel[0]) throw new Exception("cancelled");
                            out.write(buf, 0, r); got += r;
                            dlPct = (int) ((done + got) * 100 / total);
                        }
                    }
                    if (tmp.length() != size) { tmp.delete(); throw new java.io.IOException("download incomplete"); }
                    f.delete();
                    if (!tmp.renameTo(f)) throw new Exception("could not save the file");
                    ok = true;
                } catch (java.io.IOException e) {
                    last = e;
                    try { Thread.sleep(Math.min(8000, 1000L * attempt)); } catch (InterruptedException ie) { throw new Exception("cancelled"); }
                }
            }
            if (!ok) throw last != null ? last : new Exception("download failed");
            done += size;
        }
    }

    /** Random stretches of a scene's recordings, never overlapping the last few that were played. */
    static AmbientTexture.Source source(Context c, int scene, long seed) {
        final Random rnd = new Random(seed);
        final String[][] fs = AmbientCatalog.FILES[scene];
        final double seg = SEG_SECONDS + XFADE_SECONDS;
        final ArrayList<double[]> history = new ArrayList<>();   // {file, start}
        final int[] lastFile = {-1};
        return () -> {
            double totalDur = 0; for (String[] f : fs) totalDur += Double.parseDouble(f[2]);
            int fi = 0; double start = 0;
            for (int tries = 0; tries < 40; tries++) {
                double x = rnd.nextDouble() * totalDur; fi = 0;
                for (int i = 0; i < fs.length; i++) { double d = Double.parseDouble(fs[i][2]); if (x < d) { fi = i; break; } x -= d; fi = i; }
                double dur = Double.parseDouble(fs[fi][2]);
                double len = Math.min(seg, dur - 1);
                start = rnd.nextDouble() * Math.max(0.1, dur - len - 0.5);
                boolean clash = false;
                for (double[] h : history) if ((int) h[0] == fi && Math.abs(h[1] - start) < seg + 5) clash = true;
                if (!clash && (fs.length == 1 || fi != lastFile[0] || tries > 25)) break;
            }
            history.add(new double[]{fi, start}); if (history.size() > 5) history.remove(0);
            lastFile[0] = fi;
            double dur = Double.parseDouble(fs[fi][2]);
            long t0 = System.currentTimeMillis();
            short[] pcm = PcmDecoder.decode(file(c, scene, fi).getPath(), start, Math.min(seg, dur - 1), SR);
            Dbg.i("Ambient", AmbientCatalog.NAMES[scene] + ": a stretch of " + (pcm.length / 2 / SR) + " s from recording " + fi + " at " + (int) start + " s, decoded in " + (System.currentTimeMillis() - t0) + " ms");
            return pcm;
        };
    }
}
