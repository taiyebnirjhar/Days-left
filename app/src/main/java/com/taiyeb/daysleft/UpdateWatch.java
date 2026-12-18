package com.taiyeb.daysleft;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/** Looks for a new version about twice a day in the background and, when there is one, posts a notification whose tap downloads and installs it. */
public class UpdateWatch extends JobService {
    static final String EXTRA = "updateTo";
    static final int JOB = 7400, NOTE = 7401;

    /** Schedules the periodic check (idempotent: keeps an existing schedule). */
    static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js.getPendingJob(JOB) != null) return;
            js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, UpdateWatch.class))
                    .setPeriodic(12 * 3600 * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true).build());
        } catch (Throwable e) { Dbg.e("Update", "could not schedule the update watch", e); }
    }

    @Override public boolean onStartJob(JobParameters p) {
        Context app = getApplicationContext();
        Updater.check(app, (n, err) -> {
            if (n != null && err == null) notifyNew(app, n);
            jobFinished(p, false);
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return false; }

    /** The notification; once per version (a later version notifies again). */
    static void notifyNew(Context c, Updater.Info n) {
        try {
            if (n.version.equals(Store.sp(c).getString("updNotified", ""))) return;
            if (!Perms.notificationsOn(c)) return;   // not marked as told: it is tried again next time
            Store.sp(c).edit().putString("updNotified", n.version).apply();
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel("update", "App update", NotificationManager.IMPORTANCE_DEFAULT));
            Intent i = new Intent(c, MainActivity.class).putExtra(EXTRA, n.version).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            Notification no = new Notification.Builder(c, "update").setColor(Ds.ORANGE).setSmallIcon(R.drawable.ic_fg)
                    .setContentTitle("Lockin " + n.version + " is available").setContentText("Tap to download and install")
                    .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build();
            nm.notify(NOTE, no);
        } catch (Throwable e) { Dbg.e("Update", "notification failed", e); }
    }
}
