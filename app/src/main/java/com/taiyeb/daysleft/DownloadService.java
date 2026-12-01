package com.taiyeb.daysleft;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.ArrayDeque;

/**
 * Everything big the app fetches or measures for the voice runs here, in a foreground service: the natural voices (63 MB each), the Kokoro files
 * of the speed test and the speed test itself. Nothing depends on a screen: the user can leave the sheet, lock the phone or switch apps; the
 * progress is on the notification, and the screens only poll the statics they always did (NaturalVoice.dlPct, VoiceBench.status ...).
 * Jobs run one after the other on one worker thread.
 */
public class DownloadService extends Service {
    private static final ArrayDeque<String> queue = new ArrayDeque<>();
    private static volatile boolean working;
    static final boolean[] cancel = new boolean[1];   // the current job: set it to stop (the screens and the notification's Stop do)
    private static volatile String title = "", text = "";
    private static volatile int pct = -1;

    private NotificationManager nm;
    private PowerManager.WakeLock wl;
    private final Handler h = new Handler(Looper.getMainLooper());

    /** Queue a job: 'voice:<id>' (download a natural voice), 'bench:0' / 'bench:1' (speed test without / with Kokoro). */
    static void enqueue(Context c, String job) {
        synchronized (queue) { if (!queue.contains(job)) queue.add(job); }
        try { c.startForegroundService(new Intent(c, DownloadService.class)); }
        catch (Exception e) {
            // Android refused (for example the app is in the background): the job cannot run, and nothing may stay marked as 'downloading'
            Dbg.e("Download", "could not start the background service", e);
            synchronized (queue) { queue.remove(job); }
            if (job.startsWith("voice:")) { NaturalVoice.downloading = false; NaturalVoice.dlPct = -1; NaturalVoice.error = "Android didn't allow the download to start. Open the app and try again."; }
            if (job.startsWith("bench:")) { VoiceBench.running = false; VoiceBench.report = "Android didn't allow the test to start. Open the app and try again."; }
            if (job.startsWith("ambient:")) { AmbientLibrary.dlScene = -1; AmbientLibrary.dlPct = -1; AmbientLibrary.error = "Android didn't allow the download to start. Open the app and try again."; AmbientLibrary.errorScene = Integer.parseInt(job.substring(8)); }
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent in, int flags, int startId) {
        // startForeground() must come first for EVERY start request (see tests/host/check_services.py)
        nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("downloads", "Voice downloads and tests", NotificationManager.IMPORTANCE_LOW));
        final boolean stopping = in != null && "stop".equals(in.getAction());
        try {
            Notification first = note();
            if (Build.VERSION.SDK_INT >= 29) startForeground(7300, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(7300, first);
        } catch (Exception e) {
            Dbg.e("Download", "startForeground refused", e);
            if (!working) stopSelf();
            return START_NOT_STICKY;
        }
        if (stopping) { cancel[0] = true; VoiceBench.cancel = true; return START_NOT_STICKY; }
        if (!working) {
            working = true;
            PowerManager pm = getSystemService(PowerManager.class);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "daysleft:download");
            wl.acquire(3 * 60 * 60 * 1000L);
            new Thread(this::loop, "download-service").start();
            tick();
        }
        return START_NOT_STICKY;
    }

    /** Android 15 stops a data-sync service after a few hours and calls this: stop quickly or the app is killed. */
    public void onTimeout(int startId, int fgsType) {
        Dbg.i("Download", "the system's time limit for this background service was reached");
        cancel[0] = true; VoiceBench.cancel = true;
        stopForeground(true);
        stopSelf();
    }

    private void tick() {
        if (!working) return;
        try { nm.notify(7300, note()); } catch (Exception ignored) {}
        h.postDelayed(this::tick, 1000);
    }

    private Notification note() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 2, new Intent(this, DownloadService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "downloads")
                .setSmallIcon(R.drawable.ic_fg)
                .setContentTitle(title.isEmpty() ? "Getting ready…" : title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .setProgress(100, Math.max(0, pct), pct < 0)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .build();
    }

    private void finishNote(String t, String x) {
        Notification n = new Notification.Builder(this, "downloads").setSmallIcon(R.drawable.ic_fg).setContentTitle(t).setContentText(x)
                .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
        nm.notify(7301, n);
    }

    private void loop() {
        try {
            while (true) {
                String job;
                synchronized (queue) { job = queue.poll(); }
                if (job == null) break;
                cancel[0] = false;
                try { run(job); } catch (Throwable e) { Dbg.e("Download", "job " + job + " failed", e); }
            }
        } finally {
            working = false;
            h.post(() -> {
                try { if (wl != null && wl.isHeld()) wl.release(); } catch (Exception ignored) {}
                stopForeground(true);
                stopSelf();
            });
        }
    }

    private void run(String job) {
        final Context app = getApplicationContext();
        if (job.startsWith("voice:")) {
            NaturalVoice.Voice v = NaturalVoice.byId(job.substring(6));
            title = "Downloading the " + v.label + " voice"; text = "63 MB, once"; pct = 0;
            NaturalVoice.downloading = true; NaturalVoice.downloadingId = v.id; NaturalVoice.dlPct = 0; NaturalVoice.error = "";
            try {
                NaturalVoice.download(app, v, p -> { pct = p; text = p + "%"; }, cancel);
                NaturalVoice.reset(app);
                Dbg.i("Voice", "natural voice downloaded: " + v.id);
                finishNote("The " + v.label + " voice is ready", "Read aloud can use it now");
            } catch (Exception e) {
                if (!"cancelled".equals(e.getMessage())) {
                    boolean space = e.getMessage() != null && e.getMessage().contains("free space");
                    NaturalVoice.error = space ? "Not enough free space on the phone (about 150 MB needed)." : "Couldn't download the voice. Check the internet and try again.";
                    Dbg.e("Voice", "download failed", e);
                    finishNote("Couldn't download the voice", space ? "Free some space on the phone, then try again" : "Check the internet, then try again in Settings > Natural voice");
                }
            } finally { NaturalVoice.downloading = false; NaturalVoice.dlPct = -1; }
        } else if (job.startsWith("ambient:")) {
            final int sc = Integer.parseInt(job.substring(8));
            title = "Downloading the " + AmbientCatalog.NAMES[sc].toLowerCase() + " recordings"; text = "once"; pct = 0;
            h.post(new Runnable() {
                @Override public void run() { if (AmbientLibrary.dlScene != sc) return; pct = Math.max(0, AmbientLibrary.dlPct); text = pct + "%"; h.postDelayed(this, 500); }
            });
            try {
                AmbientLibrary.download(app, sc, cancel);
                Dbg.i("Ambient", "recordings downloaded: " + AmbientCatalog.NAMES[sc]);
            } catch (Exception e) {
                if (!"cancelled".equals(e.getMessage())) {
                    boolean space = e.getMessage() != null && e.getMessage().contains("free space");
                    AmbientLibrary.error = space ? "Not enough free space on the phone." : "Couldn't download. Check the internet and move the slider again.";
                    AmbientLibrary.errorScene = sc;
                    Dbg.e("Ambient", "download failed", e);
                }
            } finally { AmbientLibrary.dlScene = -1; AmbientLibrary.dlPct = -1; }
            Ambient.pump(app);   // the next sound that is switched on and missing
            Ambient.update(app);
        } else if (job.startsWith("bench:")) {
            title = "Voice speed test"; text = "Running…"; pct = 0;
            h.post(new Runnable() {
                @Override public void run() { if (!VoiceBench.running) return; title = "Voice speed test"; text = VoiceBench.status; pct = VoiceBench.pct; h.postDelayed(this, 500); }
            });
            VoiceBench.work(app, job.endsWith("1"));
            finishNote("Voice speed test finished", "Open Settings > Voice speed test to copy the result");
        }
        title = ""; text = ""; pct = -1;
    }
}
