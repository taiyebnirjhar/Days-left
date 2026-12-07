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
 * Everything big the app fetches or measures runs here (voices, ambient recordings, app updates, the speed test), in a foreground service: the natural voices (63 MB each), the Kokoro files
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
    private static volatile String current = "";
    private static volatile boolean pausing;
    /** Jobs the user paused: the partial files stay, 'Resume' (notification or screen) queues them again and the download continues from there. */
    static final java.util.LinkedHashSet<String> paused = new java.util.LinkedHashSet<>();

    static boolean canPause(String job) { return job.startsWith("voice:") || job.startsWith("ambient:") || job.startsWith("update:"); }

    /** Pause the current download (keeps what was fetched). */
    static void pause(Context c) { if (working && canPause(current)) { pausing = true; cancel[0] = true; } else cancel[0] = true; }

    /** Put every paused job back in the queue. */
    static void resume(Context c) {
        java.util.List<String> l;
        synchronized (paused) { l = new java.util.ArrayList<>(paused); paused.clear(); }
        for (String j : l) { markQueued(j); enqueue(c, j); }
        try { c.getSystemService(NotificationManager.class).cancel(7303); } catch (Exception ignored) {}
    }

    /** Forget the paused jobs (the user cancelled them). */
    static void dropPaused(Context c) {
        synchronized (paused) { paused.clear(); }
        try { c.getSystemService(NotificationManager.class).cancel(7303); } catch (Exception ignored) {}
    }

    private static void markQueued(String job) {
        if (job.startsWith("ambient:")) { AmbientLibrary.dlScene = Integer.parseInt(job.substring(8)); AmbientLibrary.dlPct = 0; AmbientLibrary.error = ""; }
        if (job.startsWith("voice:")) { NaturalVoice.downloading = true; NaturalVoice.downloadingId = job.substring(6); NaturalVoice.error = ""; }
        if (job.startsWith("update:")) { Updater.dlRunning = true; Updater.dlError = ""; }
    }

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
            if (job.startsWith("update:")) { Updater.dlRunning = false; Updater.dlPct = -1; Updater.dlError = "Android didn't allow the download to start. Open the app and try again."; }
            if (job.startsWith("ambient:")) { AmbientLibrary.dlScene = -1; AmbientLibrary.dlPct = -1; AmbientLibrary.error = "Android didn't allow the download to start. Open the app and try again."; AmbientLibrary.errorScene = Integer.parseInt(job.substring(8)); }
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent in, int flags, int startId) {
        // startForeground() must come first for EVERY start request (see tests/host/check_services.py)
        nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("downloads", "Downloads and tests", NotificationManager.IMPORTANCE_LOW));
        final String act = in == null ? null : in.getAction();
        final boolean stopping = "stop".equals(act) || "cancel".equals(act) || "pause".equals(act) || "resume".equals(act) || "cancelpaused".equals(act);
        try {
            Notification first = note();
            if (Build.VERSION.SDK_INT >= 29) startForeground(7300, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(7300, first);
        } catch (Exception e) {
            Dbg.e("Download", "startForeground refused", e);
            if (!working) stopSelf();
            return START_NOT_STICKY;
        }
        if (stopping) {
            if ("resume".equals(act)) resume(this);
            else if ("cancelpaused".equals(act)) dropPaused(this);
            else if ("pause".equals(act)) pause(this);
            else { pausing = false; cancel[0] = true; VoiceBench.cancel = true; }
            if (!working) { stopForeground(true); stopSelf(); }
            return START_NOT_STICKY;
        }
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

    private Notification.Action pauseAction() {
        PendingIntent p = PendingIntent.getService(this, 3, new Intent(this, DownloadService.class).setAction("pause"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, canPause(current) ? "Pause" : "Stop", p).build();
    }

    private void pausedNote() {
        if (paused.isEmpty()) return;
        PendingIntent res = PendingIntent.getService(this, 4, new Intent(this, DownloadService.class).setAction("resume"), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent can = PendingIntent.getService(this, 5, new Intent(this, DownloadService.class).setAction("cancelpaused"), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "downloads").setColor(Ds.ORANGE).setSmallIcon(R.drawable.ic_fg).setContentTitle("Download paused")
                .setContentText("What was fetched is kept. Resume to carry on").setOngoing(false)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .addAction(new Notification.Action.Builder(null, "Resume", res).build())
                .addAction(new Notification.Action.Builder(null, "Cancel", can).build()).build();
        nm.notify(7303, n);
    }

    private Notification note() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 2, new Intent(this, DownloadService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "downloads").setColor(Ds.ORANGE)
                .setSmallIcon(R.drawable.ic_fg)
                .setContentTitle(title.isEmpty() ? "Getting ready…" : title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .setProgress(100, Math.max(0, pct), pct < 0)
                .addAction(pauseAction())
                .addAction(new Notification.Action.Builder(null, "Cancel", stop).build())
                .build();
    }

    private void finishNote(String t, String x) {
        Notification n = new Notification.Builder(this, "downloads").setColor(Ds.ORANGE).setSmallIcon(R.drawable.ic_fg).setContentTitle(t).setContentText(x)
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
                current = job;
                try { run(job); } catch (Throwable e) { Dbg.e("Download", "job " + job + " failed", e); }
                if (pausing && cancel[0] && canPause(job)) {   // the user paused: keep the partial files, offer Resume
                    synchronized (paused) { paused.add(job); }
                    if (job.startsWith("voice:")) NaturalVoice.error = "Paused. Tap the voice to continue.";
                    if (job.startsWith("update:")) Updater.dlError = "Paused";
                    if (job.startsWith("ambient:")) { AmbientLibrary.error = "Paused. Pick the sound again to continue."; AmbientLibrary.errorScene = Integer.parseInt(job.substring(8)); }
                    pausedNote();
                }
                pausing = false; current = "";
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
        } else if (job.startsWith("update:")) {
            final Updater.Info n = Updater.pending;
            if (n == null) return;
            title = "Downloading the update (" + n.version + ")"; text = "Days Left"; pct = 0;
            Updater.dlRunning = true; Updater.dlPct = 0; Updater.dlError = "";
            h.post(new Runnable() { @Override public void run() { if (!Updater.dlRunning) return; pct = Math.max(0, Updater.dlPct); text = pct + "%"; h.postDelayed(this, 500); } });
            try {
                Updater.fetch(app, n, cancel);
                Updater.dlError = "";
            } catch (Exception e) {
                if (!"cancelled".equals(e.getMessage())) {
                    boolean space = e.getMessage() != null && e.getMessage().contains("free space");
                    Updater.dlError = space ? "Not enough free space on the phone." : "Couldn't download the update. Check the internet and try again.";
                    Dbg.e("Update", "download failed", e);
                    finishNote("Couldn't download the update", space ? "Free some space on the phone, then try again" : "Check the internet, then try again in Settings");
                }
            } finally { Updater.dlRunning = false; Updater.dlPct = -1; }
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
