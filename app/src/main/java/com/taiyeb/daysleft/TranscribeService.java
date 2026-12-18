package com.taiyeb.daysleft;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Writes the transcript of the video / audio you are watching, only around where you are (see Transcript): the 30 s under the
 * playhead first, then ~3 min ahead and ~40 s behind, following the playhead; when that is done it carries on a little further
 * while the screen is open. Foreground service so it keeps going with the screen off; it stops by itself when the player screen
 * has been gone for a minute. Every window is saved at once, so it resumes and never repeats work.
 */
public class TranscribeService extends Service {
    static volatile boolean running, cancel;
    static volatile int itemId = -1;
    static volatile String uri = "", error = "";
    /** Where the viewer is (seconds) and how long the file is (0 = unknown). The player screen keeps these fresh. */
    static volatile double playhead, total;
    static volatile long poked;
    static volatile int dlPct = -1;
    static volatile boolean modelOk;
    /** The transcript as the service knows it right now (shared in memory with the screen). */
    static volatile Transcript live;
    static volatile String liveKey = "";
    /** True while a window is being listened to. */
    static volatile boolean working;
    /** How far past the zone around the playhead the service goes while idle. */
    static final double EXTRA = 900;

    private PowerManager.WakeLock wl;
    private NotificationManager nm;

    static void start(Context c, int id, String u, double totalSec) {
        itemId = id; uri = u; total = totalSec; poked = System.currentTimeMillis();
        if (running && u.equals(liveKey)) return;   // the loop already works on this file
        try { c.startForegroundService(new Intent(c, TranscribeService.class).putExtra("id", id).putExtra("uri", u)); }
        catch (Exception e) { error = "Android did not allow the background work to start."; Dbg.e("Transcribe", "start refused", e); }
    }

    static void poke(double pos, double totalSec) { playhead = pos; if (totalSec > 0) total = totalSec; poked = System.currentTimeMillis(); }

    static void stop(Context c) { cancel = true; Whisper.abort(true); }

    static File file(Context c, int id, String u) {
        File d = new File(c.getFilesDir(), "transcripts");
        d.mkdirs();
        return new File(d, id + "_" + Integer.toHexString(u.hashCode()) + ".txt");
    }

    /** The saved transcript of this file (an empty one if none). */
    static Transcript load(Context c, int id, String u) {
        if (u.equals(liveKey) && live != null) return live;
        File f = file(c, id, u);
        try {
            if (f.exists()) { byte[] b = new byte[(int) f.length()]; try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int n = 0; while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; } } return Transcript.parse(new String(b, StandardCharsets.UTF_8)); }
        } catch (Exception e) { Dbg.w("Transcribe", "could not read the saved transcript: " + e); }
        return new Transcript();
    }

    static void save(Context c, int id, String u, Transcript t) {
        File f = file(c, id, u), tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(t.serialize().getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); tmp.renameTo(f); }
        catch (Exception e) { Dbg.w("Transcribe", "could not save the transcript: " + e); }
    }

    /** Words for the pill above the transcript. */
    static String statusText(double pos) {
        if (!error.isEmpty()) return error;
        if (dlPct >= 0) return "Getting the speech model, once · " + dlPct + "%";
        Transcript t = live;
        if (t != null && t.covered(pos)) return "";
        return running ? "Transcribing here…" : "Starting…";
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent in, int flags, int startId) {
        nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("transcribe", "Transcript", NotificationManager.IMPORTANCE_LOW));
        final boolean stopping = in != null && "stop".equals(in.getAction());
        try {
            Notification first = note("Getting ready…");
            if (Build.VERSION.SDK_INT >= 29) startForeground(7400, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(7400, first);
        } catch (Exception e) {
            Dbg.e("Transcribe", "startForeground refused", e);
            error = "Android did not allow the background work to start.";
            if (!running) stopSelf();
            return START_NOT_STICKY;
        }
        if (stopping) { cancel = true; Whisper.abort(true); if (!running) stopSelf(); return START_NOT_STICKY; }
        if (running) return START_NOT_STICKY;
        if (in == null || in.getStringExtra("uri") == null) { stopSelf(); return START_NOT_STICKY; }
        running = true; cancel = false; error = "";
        Whisper.abort(false);
        final int id = in.getIntExtra("id", -1);
        final String u = in.getStringExtra("uri");
        PowerManager pm = getSystemService(PowerManager.class);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "daysleft:transcribe");
        wl.acquire(4 * 60 * 60 * 1000L);
        Thread th = new Thread(() -> work(id, u), "transcribe");
        th.setPriority(Thread.NORM_PRIORITY);
        th.start();
        return START_NOT_STICKY;
    }

    @Override public void onTimeout(int startId, int fgsType) { cancel = true; Whisper.abort(true); }

    private Notification note(String text) {
        PendingIntent stop = PendingIntent.getService(this, 2, new Intent(this, TranscribeService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "transcribe").setColor(Ds.ORANGE).setSmallIcon(R.drawable.ic_fg)
                .setContentTitle("Writing the transcript").setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
    }

    private void work(int id, String u) {
        boolean restart = false;
        try {
            modelOk = Whisper.hasModel(this);
            if (!modelOk) {
                dlPct = 0;
                boolean[] stop = {false};
                try {
                    Whisper.download(this, pc -> { dlPct = pc; stop[0] = cancel; }, stop);
                } catch (Exception e) {
                    if (!cancel) error = "Couldn't download the speech model. Check the internet, then reopen this screen.";
                    Dbg.w("Transcribe", "model download failed: " + e);
                    return;
                } finally { dlPct = -1; }
                modelOk = Whisper.hasModel(this);
                if (!modelOk) { error = "The speech model did not download completely."; return; }
            }
            Transcript tr = load(this, id, u);
            live = tr; liveKey = u;
            int fails = 0;
            final long began = System.currentTimeMillis();
            Dbg.i("Transcribe", "start item " + id + ", " + tr.done.size() + " windows already done");
            while (!cancel) {
                if (!uri.equals(u)) { restart = true; break; }   // another file of the item was opened
                if (System.currentTimeMillis() - poked > 60000) { Dbg.i("Transcribe", "the player screen is gone: stopping"); break; }
                double pos = playhead, tot = total;
                if (tot <= 0 && System.currentTimeMillis() - began < 8000) { try { Thread.sleep(400); } catch (InterruptedException e) { break; } continue; }   // the player has not told the length yet
                int k = tr.next(pos, tot, false);
                if (k < 0) {   // the zone is done: a little further while the screen is open
                    int j = tr.next(pos, tot > 0 ? Math.min(tot, pos + EXTRA) : pos + EXTRA, true);
                    if (j >= 0 && j >= Transcript.windowOf(pos) - 1) k = j;
                }
                if (k < 0) { working = false; try { Thread.sleep(700); } catch (InterruptedException e) { break; } continue; }
                double start = k * Transcript.WIN, len = tot > 0 ? Math.min(Transcript.WIN, tot - start) : Transcript.WIN;
                if (len < 0.5) { tr.addWindow(k, ""); continue; }
                working = true;
                long t0 = Dbg.now();
                try {
                    float[] pcm = AudioClip.decode(this, u, start, len);
                    if (cancel) break;
                    String raw = Whisper.transcribeSegs(this, pcm);
                    if (cancel) break;
                    if (raw == null) throw new Exception("the speech engine returned nothing");
                    tr.addWindow(k, raw);
                    save(this, id, u, tr);
                    fails = 0;
                    Dbg.i("Transcribe", "window " + k + " (" + (int) start + " s): " + tr.lines.size() + " lines, " + Dbg.ms(t0) + " ms");
                } catch (Exception e) {
                    Dbg.w("Transcribe", "window " + k + " failed: " + e);
                    if (++fails >= 3) { error = "Couldn't read the sound of this file."; break; }
                    try { Thread.sleep(500); } catch (InterruptedException ie) { break; }
                }
            }
        } finally {
            working = false; running = false; dlPct = -1;
            Whisper.abort(false);
            if (wl != null && wl.isHeld()) wl.release();
            stopForeground(true);
            stopSelf();
            if (restart) start(getApplicationContext(), itemId, uri, total);
        }
    }
}
