package com.taiyeb.daysleft;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The natural reading voice: Piper "lessac" (medium) run by sherpa-onnx, with espeak-ng for the phonemes. About 63 MB, downloaded once. This is
 * the only voice used when a book is read aloud (the phone's own robotic one is never used). This class knows where the files are, downloads
 * them (resumable) and says whether the voice may be used.
 */
final class NaturalVoice {
    /** One Piper voice: where it comes from, which espeak voice it was trained on, how big. */
    static final class Voice {
        final String id, label, desc, repo, name, espeak; final long onnxSize, tokSize;
        Voice(String id, String label, String desc, String repo, String name, String espeak, long onnxSize, long tokSize) {
            this.id = id; this.label = label; this.desc = desc; this.repo = repo; this.name = name; this.espeak = espeak; this.onnxSize = onnxSize; this.tokSize = tokSize;
        }
        String onnxFile() { return name + ".onnx"; }
        long total() { return onnxSize + tokSize; }
    }

    /** Lessac (woman, the audiobook-narrator corpus, the one the owner likes) and two men picked by measurement on the laptop (v3.87): Ryan (clear, lively) and HFC Male (deep, the liveliest low voice). Miro (v3.66-3.86) was flat and was dropped. */
    static final Voice[] VOICES = {
        new Voice("lessac", "Lessac", "Woman · clear, audiobook narrator", "vits-piper-en_US-lessac-medium", "en_US-lessac-medium", "en-us", 63201425, 921),
        new Voice("ryan", "Ryan", "Man · clear, expressive", "vits-piper-en_US-ryan-medium", "en_US-ryan-medium", "en-us", 63201425, 921),
        new Voice("hfcmale", "Hudson", "Man · deep, expressive", "vits-piper-en_US-hfc_male-medium", "en_US-hfc_male-medium", "en-us", 63201425, 954),
    };

    static volatile int dlPct = -1;          // -1 = not downloading
    static volatile boolean downloading;
    static volatile String downloadingId = "";
    static volatile String error = "";

    /** How lively the voice sounds: 0 calm, 1 natural (the model's own default), 2 lively. Maps to the voice's noise scales (variation of pitch and rhythm). */
    static int lively(Context c) { return Math.max(0, Math.min(2, Store.sp(c).getInt("nvLively", 1))); }
    static void setLively(Context c, int v) { Store.sp(c).edit().putInt("nvLively", v).apply(); }
    static float[] noise(int lively) { return lively == 0 ? new float[]{0.50f, 0.60f} : lively == 2 ? new float[]{0.82f, 0.95f} : new float[]{0.667f, 0.80f}; }

    /** Which voice the Pitch slider belongs to: the voice whose sample is playing, else the one loading, else the voice in use. */
    static Voice pitchOwner(String playingId, String loadingId, Voice inUse) {
        String id = playingId != null && !playingId.isEmpty() ? playingId : loadingId != null && !loadingId.isEmpty() ? loadingId : "";
        return id.isEmpty() ? inUse : byId(id);
    }

    /** Pitch of a voice in semitones (-4 deeper .. +4 brighter); applied to the sound after it is made, so saved sentences stay valid. */
    static int pitch(Context c, Voice v) { return Math.max(-3, Math.min(3, Store.sp(c).getInt("nvPitch_" + v.id, 0))); }
    static void setPitch(Context c, Voice v, int st) { Store.sp(c).edit().putInt("nvPitch_" + v.id, Math.max(-3, Math.min(3, st))).apply(); }

    // ---- the tuning controls (all applied to the saved sentences, so they can change while the voice plays; only `lively` needs the engine reloaded)
    static final int PACE_MIN = 70, PACE_MAX = 130;
    static int getInt(Context c, String k, int def, int min, int max) { return Math.max(min, Math.min(max, Store.sp(c).getInt(k, def))); }
    static void setInt(Context c, String k, int v) { Store.sp(c).edit().putInt(k, v).apply(); }
    static int pace(Context c) { return getInt(c, "nvPace", 100, PACE_MIN, PACE_MAX); }      // % of the voice's own pace
    static int warm(Context c) { return getInt(c, "nvWarm", 0, -6, 6); }                       // dB tilt, + = warmer
    static int clean(Context c) { return getInt(c, "nvClean", 10, 0, 100); }                   // noise reduction
    static int smooth(Context c) { return getInt(c, "nvSmooth", 10, 0, 100); }                 // takes the buzzy top off
    static int room(Context c) { return getInt(c, "nvRoom", 0, 0, 100); }                      // studio room

    /** The chain settings for one voice; playerSpeed = the speed meter of the player. */
    static VoiceFx.P fx(Context c, Voice v, float playerSpeed) {
        migrateFx(c);
        return VoiceFx.P.from(pace(c), pitch(c, v), warm(c), clean(c), smooth(c), room(c), playerSpeed);
    }

    /** Once (v3.84): the tuning of v3.80-v3.83 (clean-up 25-45, room 8-10, pitch up to +-4, noise variation changes) made the voice sound processed ('radio'); back to the light defaults. */
    static void migrateFx(Context c) {
        if (Store.sp(c).getBoolean("nvFxV4", false)) return;
        Store.sp(c).edit().putBoolean("nvFxV4", true).apply();
        applyPreset(c, 1);
        for (Voice v : VOICES) setPitch(c, v, pitch(c, v));   // clamp the stored pitch to +-3
    }

    /** Presets set every control (pitch stays as it is). 0 Calm, 1 Natural, 2 Lively. */
    static void applyPreset(Context c, int idx) {
        int[][] t = {
            {96, 1, 10, 20, 0, 1},     // calm: a touch slower and warmer
            {100, 0, 10, 10, 0, 1},    // natural: the model's own pace and variation, almost no processing
            {103, 0, 10, 5, 0, 1},     // lively: a touch quicker
        };
        int[] v = t[Math.max(0, Math.min(2, idx))];
        Store.sp(c).edit().putInt("nvPace", v[0]).putInt("nvWarm", v[1]).putInt("nvClean", v[2]).putInt("nvSmooth", v[3]).putInt("nvRoom", v[4]).putInt("nvLively", v[5]).putInt("nvPreset", idx).apply();
    }

    /** Once: the other voices of earlier versions (63 MB each) and their saved sentences are deleted; a saved choice of a removed voice is forgotten. */
    static void pruneOld(Context c) {
        if (!Store.flag(c, "nvMiroGone", false)) {   // v3.87: Miro was dropped; its 63 MB and its saved sentences go once
            Store.setFlag(c, "nvMiroGone", true);
            try {
                File[] fs = new File(c.getFilesDir(), "voice/miro").listFiles();
                if (fs != null) for (File f : fs) f.delete();
                new File(c.getFilesDir(), "voice/miro").delete();
                File[] cs = new File(c.getCacheDir(), "voicecache").listFiles();
                if (cs != null) for (File d : cs) if (d.getName().startsWith("miro_")) { File[] ff = d.listFiles(); if (ff != null) for (File f : ff) f.delete(); d.delete(); }
                if ("miro".equals(Store.sp(c).getString("nvVoice", ""))) Store.sp(c).edit().remove("nvVoice").apply();
            } catch (Throwable e) { Dbg.e("Voice", "could not remove Miro", e); }
        }
        if (Store.flag(c, "nvPruned2", false)) return;
        Store.setFlag(c, "nvPruned2", true);
        try {
            File root = new File(c.getFilesDir(), "voice");
            File[] ds = root.listFiles();
            if (ds != null) for (File d : ds) {
                String n = d.getName();
                if (n.equals("piper") || n.equals("ryan") || n.equals("hfcmale") || n.equals("kokoro-bench")) continue;
                File[] fs = d.listFiles();
                if (fs != null) for (File f : fs) f.delete();
                d.delete();
            }
            File vcRoot = new File(c.getCacheDir(), "voicecache");
            File[] cs = vcRoot.listFiles();
            if (cs != null) for (File d : cs) {
                if (d.getName().startsWith("ryan_") || d.getName().startsWith("hfcmale_") || d.getName().startsWith("lessac_")) continue;
                File[] fs = d.listFiles();
                if (fs != null) for (File f : fs) f.delete();
                d.delete();
            }
            String saved = Store.sp(c).getString("nvVoice", "");
            boolean known = false;
            for (Voice v : VOICES) if (v.id.equals(saved)) known = true;
            if (!saved.isEmpty() && !known) Store.sp(c).edit().remove("nvVoice").apply();
            Dbg.i("Voice", "old voices removed");
        } catch (Throwable e) { Dbg.e("Voice", "could not remove the old voices", e); }
    }

    static Voice byId(String id) { for (Voice v : VOICES) if (v.id.equals(id)) return v; return VOICES[0]; }

    /**
     * The picked voice. Never picked: the first installed voice in the list (Miro, the deep high-quality one, comes first; the first
     * versions only offered Lessac), else Miro (it is fetched the first time Read aloud is turned on).
     */
    static Voice current(Context c) {
        String saved = Store.sp(c).getString("nvVoice", "");
        if (!saved.isEmpty()) return byId(saved);
        for (Voice v : VOICES) if (installed(c, v)) return v;
        return VOICES[0];
    }

    static void setCurrent(Context c, Voice v) { Store.sp(c).edit().putString("nvVoice", v.id).apply(); }

    static File dir(Context c, Voice v) {
        File old = new File(c.getFilesDir(), "voice/supertonic");   // the slower voice of v3.60-3.61: not used any more
        if (old.isDirectory()) { File[] fs = old.listFiles(); if (fs != null) for (File f : fs) f.delete(); old.delete(); }
        File d = new File(c.getFilesDir(), v.id.equals("lessac") ? "voice/piper" : "voice/" + v.id); d.mkdirs(); return d;
    }

    static File dir(Context c) { return dir(c, current(c)); }

    static boolean installed(Context c, Voice v) {
        File d = dir(c, v);
        File a = new File(d, "tokens.txt"), b = new File(d, v.onnxFile());
        return a.exists() && a.length() == v.tokSize && b.exists() && b.length() == v.onnxSize;
    }

    static boolean installed(Context c) { return installed(c, current(c)); }

    /** Installed and no native crash recorded: the reader may use it. */
    static boolean usable(Context c) {
        return installed(c) && !Store.flag(c, "nvCrashed", false);
    }

    /** Called at the start of every run: a 'loading' mark that was never cleared means the last run died inside the native library. */
    private static boolean checked;

    static synchronized void checkCrash(Context c) {
        if (checked) return;   // once per run of the app
        checked = true;
        pruneOld(c);
        if (Store.flag(c, "nvLoading", false)) {
            Store.setFlag(c, "nvLoading", false);
            Store.setFlag(c, "nvCrashed", true);
            Dbg.e("Voice", "the app died while the natural voice was in use: it is switched off", null);
        }
    }

    static void reset(Context c) { Store.setFlag(c, "nvCrashed", false); Store.setFlag(c, "nvSlow", false); Store.setFlag(c, "nvLoading", false); }

    interface Progress { void on(int percent); }

    /** Blocking; call from a worker thread. Files already complete are kept; a dropped connection carries on where it stopped (6 tries per file). */
    static void download(Context c, Progress pr, boolean[] cancel) throws Exception { download(c, current(c), pr, cancel); }

    static void download(Context c, Voice v, Progress pr, boolean[] cancel) throws Exception {
        downloading = true; downloadingId = v.id; error = "";
        final String[] FILES = {"tokens.txt", v.onnxFile()};
        final long[] SIZES = {v.tokSize, v.onnxSize};
        final long TOTAL = v.total();
        try {
            long have0 = 0;
            for (int i = 0; i < FILES.length; i++) { File f0 = new File(dir(c, v), FILES[i]); if (f0.exists()) have0 += Math.min(f0.length(), SIZES[i]); }
            if (c.getFilesDir().getUsableSpace() < TOTAL - have0 + 80L * 1024 * 1024) throw new java.io.IOException("not enough free space");
            long done = 0;
            for (int i = 0; i < FILES.length; i++) {
                File f = new File(dir(c, v), FILES[i]);
                if (f.exists() && f.length() == SIZES[i]) { done += SIZES[i]; continue; }
                File tmp = new File(f.getPath() + ".part");
                Exception last = null;
                boolean ok = false;
                for (int attempt = 1; attempt <= 6 && !ok; attempt++) {
                    if (cancel[0]) throw new Exception("cancelled");
                    try {
                        long have = tmp.exists() ? tmp.length() : 0;
                        if (have > SIZES[i]) { tmp.delete(); have = 0; }
                        HttpURLConnection con = (HttpURLConnection) new URL("https://huggingface.co/csukuangfj/" + v.repo + "/resolve/main/" + FILES[i]).openConnection();
                        con.setConnectTimeout(15000); con.setReadTimeout(20000); con.setInstanceFollowRedirects(true);
                        if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
                        int code = con.getResponseCode();
                        boolean resumed = code == 206;
                        if (code == 416) { tmp.delete(); continue; }
                        if (code != 200 && code != 206) throw new java.io.IOException("server answered " + code);
                        if (!resumed) have = 0;
                        try (InputStream in = con.getInputStream(); FileOutputStream out = new FileOutputStream(tmp, resumed)) {
                            byte[] buf = new byte[64 * 1024];
                            long got = have; int r, last0 = -1;
                            while ((r = in.read(buf)) > 0) {
                                if (cancel[0]) throw new Exception("cancelled");
                                out.write(buf, 0, r); got += r;
                                int pc = (int) ((done + got) * 100 / TOTAL);
                                if (pc != last0) { last0 = pc; dlPct = pc; if (pr != null) pr.on(pc); }
                            }
                        }
                        if (tmp.length() != SIZES[i]) { tmp.delete(); throw new java.io.IOException("download incomplete"); }
                        f.delete();
                        if (!tmp.renameTo(f)) throw new Exception("could not save the file");
                        ok = true;
                    } catch (java.io.IOException e) {
                        last = e;
                        Dbg.i("Voice", "download interrupted (" + FILES[i] + ", try " + attempt + " of 6): " + e.getMessage());
                        try { Thread.sleep(Math.min(8000, 1000L * attempt)); } catch (InterruptedException ie) { throw new Exception("cancelled"); }
                    }
                }
                if (!ok) throw last != null ? last : new Exception("download failed");
                done += SIZES[i];
            }
        } finally { downloading = false; }
    }

    /** Starts the download on its own thread; the Settings row polls dlPct / downloading / error. */
    static boolean[] startDownload(Context c) { return startDownload(c, current(c)); }

    static boolean[] startDownload(Context c, final Voice v) {
        if (downloading) return DownloadService.cancel;
        dlPct = 0; error = ""; downloading = true; downloadingId = v.id;   // the screens see it at once; the foreground service does the work
        DownloadService.enqueue(c.getApplicationContext(), "voice:" + v.id);
        return DownloadService.cancel;
    }

    static void delete(Context c, Voice v) {
        File[] fs = dir(c, v).listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }
}
