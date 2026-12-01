package com.taiyeb.daysleft;

import android.content.Context;
import android.os.Build;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Voice speed test: how fast does each voice run on THIS phone? One sentence set is made by the installed Piper voice with 1..8 threads, then
 * (optional, downloads about 150 MB) by Kokoro int8 with 2..6 threads. 'Real time factor' (RTF) = seconds of work per second of speech: below 1
 * the voice keeps up with playback, above 1 it falls behind. Nothing is played. The report goes to the Debug log and the screen.
 * A native crash in the engine would kill the app: the stage is saved first and named at the next start.
 */
final class VoiceBench {
    static volatile boolean running, cancel;
    static volatile int pct;
    static volatile String status = "", report = "";

    private static final String[] TEXTS = {
        "The last question was asked for the first time, half in jest, on a quiet evening in the year twenty sixty one.",
        "He had a trick of cocking his head sideways when he wanted to be contrary, and he wanted to be contrary now.",
        "Practice is not about the result you hope to reach at the end; it is about the quality of attention you bring to each small step along the way, today, and then again tomorrow.",
    };

    private static final String KB = "https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/main/";
    private static final String[] KFILES = {"tokens.txt", "lexicon-us-en.txt", "voices.bin", "model.int8.onnx"};
    private static final long[] KSIZES = {687, 5956885, 28200960, 114202993};

    static File kokoroDir(Context c) { File d = new File(c.getFilesDir(), "voice/kokoro-bench"); d.mkdirs(); return d; }
    static boolean kokoroInstalled(Context c) {
        for (int i = 0; i < KFILES.length; i++) { File f = new File(kokoroDir(c), KFILES[i]); if (!f.exists() || f.length() != KSIZES[i]) return false; }
        return true;
    }
    static void deleteKokoro(Context c) { File[] fs = kokoroDir(c).listFiles(); if (fs != null) for (File f : fs) f.delete(); }

    /** At the start of the app: if the last test died inside the engine, say where. */
    static void checkCrash(Context c) {
        String st = Store.sp(c).getString("benchStage", "");
        if (st.isEmpty()) return;
        Store.sp(c).edit().remove("benchStage").commit();
        report = "The speed test stopped when the app died during: " + st + "\n(that engine or setting crashes on this phone)";
        Dbg.e("Bench", "the app died during the speed test stage '" + st + "'", null);
    }

    private static void stage(Context c, String s) { Store.sp(c).edit().putString("benchStage", s).commit(); }
    private static void done(Context c) { Store.sp(c).edit().remove("benchStage").commit(); }

    /** Queues the test in the background service (screen-independent); the sheet polls status / pct / report. */
    static void start(Context c, boolean kokoro) {
        if (running) return;
        running = true; cancel = false; pct = 0; status = "Starting…"; report = "";
        DownloadService.enqueue(c.getApplicationContext(), "bench:" + (kokoro ? "1" : "0"));
    }

    /** The test itself; blocking, called by DownloadService on its worker thread. */
    static void work(Context app, boolean kokoro) {
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY); } catch (Throwable ignored) {}
        StringBuilder out = new StringBuilder();
        try {
            run(app, kokoro, out);
        } catch (Throwable e) {
            Dbg.e("Bench", "speed test failed", e);
            out.append("\nStopped: ").append(e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            done(app);
            report = out.toString().trim();
            Dbg.i("Bench", "RESULT\n" + report);
            status = "Done";
            pct = 100;
            running = false;
        }
    }

    private static String cpuInfo() {
        StringBuilder sb = new StringBuilder();
        int n = Runtime.getRuntime().availableProcessors();
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(", ").append(n).append(" cores");
        try { if (Build.VERSION.SDK_INT >= 31) sb.append(", SoC ").append(Build.SOC_MODEL); } catch (Throwable ignored) {}
        sb.append("\ncore max MHz:");
        for (int i = 0; i < n; i++) {
            try {
                String s = new String(java.nio.file.Files.readAllBytes(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq").toPath())).trim();
                sb.append(' ').append(Long.parseLong(s) / 1000);
            } catch (Throwable e) { sb.append(" ?"); }
        }
        return sb.toString();
    }

    private static void run(Context app, boolean kokoro, StringBuilder out) throws Exception {
        out.append(cpuInfo()).append("\n\n");
        out.append("RTF = seconds of work per second of speech. Under 1.0 = keeps up with playback.\n\n");
        Dbg.i("Bench", cpuInfo());

        // ---------- Piper, the installed voice
        NaturalVoice.Voice v = NaturalVoice.current(app);
        if (NaturalVoice.installed(app, v) && Espeak.init(app)) {
            int[] threads = {1, 2, 3, 4, 6, 8};
            double bestRtf = 1e9; int bestT = 0;
            out.append("PIPER ").append(v.label).append(" (the voice in use now)\n");
            int total = threads.length + (kokoro ? 4 : 0), step = 0;
            for (int t : threads) {
                if (cancel) break;
                status = "Piper, " + t + " thread" + (t > 1 ? "s" : "") + "…";
                stage(app, "piper " + t + " threads");
                OfflineTts tts = null;
                try {
                    OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder()
                            .setModel(new File(NaturalVoice.dir(app, v), v.onnxFile()).getPath())
                            .setTokens(new File(NaturalVoice.dir(app, v), "tokens.txt").getPath()).build();
                    OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(t).setProvider("cpu").build();
                    long l0 = System.currentTimeMillis();
                    tts = new OfflineTts(OfflineTtsConfig.builder().setModel(mc).build());
                    long load = System.currentTimeMillis() - l0;
                    int sr = tts.getSampleRate();
                    double[] r = time(tts, sr, v.espeak, true, 0.80f);
                    out.append(String.format(Locale.ENGLISH, "  %d thread%s: %.1f s of speech in %.1f s  =  RTF %.2f   (load %.1f s)\n", t, t > 1 ? "s" : " ", r[0], r[1], r[1] / r[0], load / 1000.0));
                    if (r[1] / r[0] < bestRtf) { bestRtf = r[1] / r[0]; bestT = t; }
                } catch (Throwable e) {
                    out.append("  ").append(t).append(" threads: failed (").append(e.getMessage()).append(")\n");
                } finally { if (tts != null) try { tts.release(); } catch (Throwable ignored) {} }
                pct = (++step) * 100 / total;
            }
            if (bestT > 0) out.append(String.format(Locale.ENGLISH, "  best: %d threads, RTF %.2f\n", bestT, bestRtf));
            Store.sp(app).edit().putInt("benchPiperThreads", bestT).putFloat("benchPiperRtf", (float) bestRtf).apply();
            out.append('\n');
            if (kokoro && !cancel) kokoroPart(app, out, total, step);
        } else {
            out.append("Piper: no voice is installed yet. Get one in Settings > Natural voice, then run this again.\n\n");
            if (kokoro && !cancel) kokoroPart(app, out, 4, 0);
        }
        if (cancel) out.append("\nCancelled.\n");
    }

    private static void kokoroPart(Context app, StringBuilder out, int total, int step) throws Exception {
        out.append("KOKORO (int8, the candidate)\n");
        if (!kokoroInstalled(app)) {
            status = "Downloading Kokoro…";
            fetchKokoro(app);
            if (cancel) return;
        }
        File d = kokoroDir(app);
        int[] threads = {2, 3, 4, 6};
        double bestRtf = 1e9; int bestT = 0;
        for (int t : threads) {
            if (cancel) break;
            status = "Kokoro, " + t + " threads…";
            stage(app, "kokoro " + t + " threads");
            OfflineTts tts = null;
            try {
                OfflineTtsKokoroModelConfig k = OfflineTtsKokoroModelConfig.builder()
                        .setModel(new File(d, "model.int8.onnx").getPath()).setVoices(new File(d, "voices.bin").getPath())
                        .setTokens(new File(d, "tokens.txt").getPath()).setLexicon(new File(d, "lexicon-us-en.txt").getPath()).setLang("en-us").build();
                OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder().setKokoro(k).setNumThreads(t).setProvider("cpu").build();
                long l0 = System.currentTimeMillis();
                tts = new OfflineTts(OfflineTtsConfig.builder().setModel(mc).build());
                long load = System.currentTimeMillis() - l0;
                double[] r = time(tts, tts.getSampleRate(), null, false, 1.0f);
                out.append(String.format(Locale.ENGLISH, "  %d threads: %.1f s of speech in %.1f s  =  RTF %.2f   (load %.1f s)\n", t, r[0], r[1], r[1] / r[0], load / 1000.0));
                if (r[1] / r[0] < bestRtf) { bestRtf = r[1] / r[0]; bestT = t; }
            } catch (Throwable e) {
                out.append("  ").append(t).append(" threads: failed (").append(e.getMessage() == null ? e.toString() : e.getMessage()).append(")\n");
            } finally { if (tts != null) try { tts.release(); } catch (Throwable ignored) {} }
            pct = Math.min(99, (++step + 6) * 100 / (total + 6));
        }
        if (bestT > 0) {
            out.append(String.format(Locale.ENGLISH, "  best: %d threads, RTF %.2f\n", bestT, bestRtf));
            float pr = Store.sp(app).getFloat("benchPiperRtf", 0);
            if (pr > 0) out.append(String.format(Locale.ENGLISH, "  Kokoro is %.1fx slower than Piper on this phone\n", bestRtf / pr));
            out.append(bestRtf <= 1.0 ? "  -> fast enough to read live\n" : bestRtf <= 3.0 ? "  -> too slow live; could be made ahead in the background\n" : "  -> too slow even for background rendering\n");
        }
        out.append('\n');
    }

    /** Runs the texts once to warm up, then times them. Returns {seconds of speech, seconds of work}. */
    private static double[] time(OfflineTts tts, int sr, String espeak, boolean piper, float speed) throws Exception {
        generate(tts, TEXTS[0], espeak, piper, speed);   // warm-up (first run allocates)
        long t0 = System.nanoTime();
        double speech = 0;
        for (String s : TEXTS) {
            if (cancel) break;
            speech += generate(tts, s, espeak, piper, speed) / (double) sr;
        }
        return new double[]{speech, (System.nanoTime() - t0) / 1e9};
    }

    private static int generate(OfflineTts tts, String text, String espeak, boolean piper, float speed) {
        GenerationConfig cfg = new GenerationConfig();
        cfg.setSid(0);
        cfg.setSpeed(speed);
        cfg.setSilenceScale(1f);
        GeneratedAudio a;
        if (piper) {
            cfg.setPhonemeCodepoints(Espeak.phonemize(text, espeak));
            a = tts.generateWithConfig("", cfg);
        } else {
            a = tts.generateWithConfig(text, cfg);
        }
        float[] f = a == null ? null : a.getSamples();
        return f == null ? 0 : f.length;
    }

    private static void fetchKokoro(Context c) throws Exception {
        long total = 0; for (long s : KSIZES) total += s;
        long done = 0;
        for (int i = 0; i < KFILES.length; i++) {
            File f = new File(kokoroDir(c), KFILES[i]);
            if (f.exists() && f.length() == KSIZES[i]) { done += KSIZES[i]; continue; }
            File tmp = new File(f.getPath() + ".part");
            boolean ok = false; Exception last = null;
            for (int attempt = 1; attempt <= 6 && !ok; attempt++) {
                if (cancel) return;
                try {
                    long have = tmp.exists() ? tmp.length() : 0;
                    if (have > KSIZES[i]) { tmp.delete(); have = 0; }
                    HttpURLConnection con = (HttpURLConnection) new URL(KB + KFILES[i]).openConnection();
                    con.setConnectTimeout(15000); con.setReadTimeout(20000); con.setInstanceFollowRedirects(true);
                    if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
                    int code = con.getResponseCode();
                    boolean resumed = code == 206;
                    if (code == 416) { tmp.delete(); continue; }
                    if (code != 200 && code != 206) throw new java.io.IOException("server answered " + code);
                    if (!resumed) have = 0;
                    try (InputStream in = con.getInputStream(); FileOutputStream o = new FileOutputStream(tmp, resumed)) {
                        byte[] buf = new byte[64 * 1024];
                        long got = have; int r;
                        while ((r = in.read(buf)) > 0) {
                            if (cancel) return;
                            o.write(buf, 0, r); got += r;
                            pct = (int) ((done + got) * 40 / total);   // the download is the first 40% of the bar
                            status = "Downloading Kokoro… " + (int) ((done + got) * 100 / total) + "%";
                        }
                    }
                    if (tmp.length() != KSIZES[i]) { tmp.delete(); throw new java.io.IOException("download incomplete"); }
                    f.delete();
                    if (!tmp.renameTo(f)) throw new Exception("could not save the file");
                    ok = true;
                } catch (java.io.IOException e) {
                    last = e;
                    try { Thread.sleep(Math.min(8000, 1000L * attempt)); } catch (InterruptedException ie) { return; }
                }
            }
            if (!ok) throw last != null ? last : new Exception("download failed");
            done += KSIZES[i];
        }
    }
}
