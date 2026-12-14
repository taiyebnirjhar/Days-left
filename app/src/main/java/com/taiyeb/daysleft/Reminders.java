package com.taiyeb.daysleft;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Journal reminders: an entry with `remindAt` posts a notification at that time. Tapping it opens the entry; 'Snooze' remembers it again in 10 minutes. */
public class Reminders extends BroadcastReceiver {
    static final String A_FIRE = "com.taiyeb.daysleft.REMIND", A_SNOOZE = "com.taiyeb.daysleft.REMIND_SNOOZE", CH = "remind";

    private static PendingIntent pi(Context c, int id, String action) {
        return PendingIntent.getBroadcast(c, 40000 + id, new Intent(c, Reminders.class).setAction(action).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void cancel(Context c, int id) {
        try { c.getSystemService(AlarmManager.class).cancel(pi(c, id, A_FIRE)); } catch (Exception ignored) {}
    }

    /** Sets (or clears) the alarm for this entry from its remindAt. A time in the past schedules nothing. */
    static void sync(Context c, Entry e) {
        if (e == null || e.id == 0) return;
        cancel(c, e.id);
        if (e.remindAt <= System.currentTimeMillis()) return;
        AlarmManager am = c.getSystemService(AlarmManager.class);
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.remindAt, pi(c, e.id, A_FIRE));
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.remindAt, pi(c, e.id, A_FIRE));
        } catch (Exception ignored) {}
    }

    /** After a restart or an app start: every future reminder gets its alarm again (alarms do not survive a reboot). */
    static void syncAll(Context c) {
        try { for (Entry e : Journal.all(c)) if (e.remindAt > System.currentTimeMillis()) sync(c, e); } catch (Exception ignored) {}
    }

    @Override public void onReceive(Context c, Intent i) {
        int id = i.getIntExtra("id", 0);
        Entry e = Journal.get(c, id);
        if (e == null) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (A_SNOOZE.equals(i.getAction())) {
            nm.cancel(41000 + id);
            e.remindAt = System.currentTimeMillis() + 10 * 60000L;
            Journal.put(c, e);
            sync(c, e);
            return;
        }
        if (!A_FIRE.equals(i.getAction())) return;
        post(c, e);
    }

    static void post(Context c, Entry e) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Journal reminders", NotificationManager.IMPORTANCE_HIGH));
        String body = e.body.trim().replace('\n', ' ');
        String title = !e.title.isEmpty() ? e.title : !body.isEmpty() ? body : "Reminder";
        Intent open = new Intent(c, MainActivity.class).putExtra("openEntry", e.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(c, 42000 + e.id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, CH).setColor(Ds.ORANGE).setSmallIcon(R.drawable.ic_fg)
                .setContentTitle("⏰ " + title)
                .setContentIntent(content)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, "Snooze 10 min", pi(c, e.id, A_SNOOZE)).build());
        if (!e.title.isEmpty() && !body.isEmpty()) b.setContentText(body);
        nm.notify(41000 + e.id, b.build());
    }
}
