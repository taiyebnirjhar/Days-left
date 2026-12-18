package com.taiyeb.daysleft;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

/** Notification permission and alarm helpers shared by every reminder (countdowns, habits, journal, nudge). */
final class Perms {
    private Perms() {}

    static boolean notificationsOn(Context c) {
        try { return c.getSystemService(NotificationManager.class).areNotificationsEnabled(); } catch (Exception e) { return true; }
    }

    static boolean granted(Context c) {
        return Build.VERSION.SDK_INT < 33 || c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Asks for the notification permission. force = the user just did something that needs it (saved a reminder);
     * otherwise it is asked only once. The result callback never asks again, so a refusal cannot loop.
     */
    static void askNotifications(Activity a, boolean force) {
        if (granted(a)) return;
        boolean asked = Store.flag(a, "notifAsked", false);
        if (asked && !force) return;
        Store.setFlag(a, "notifAsked", true);
        try { a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1); } catch (Exception ignored) {}
    }

    /** The phone's own notification page for this app (the way back after refusing twice). */
    static void openNotificationSettings(Context c) {
        try {
            c.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try { c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        }
    }

    static boolean exactOk(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        try { return c.getSystemService(AlarmManager.class).canScheduleExactAlarms(); } catch (Exception e) { return false; }
    }

    /** Android 12 and 12L need the user to grant exact alarms (13+ gets them through USE_EXACT_ALARM). */
    static void askExact(Activity a) {
        if (exactOk(a) || Build.VERSION.SDK_INT < 31) return;
        try { a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + a.getPackageName()))); } catch (Exception ignored) {}
    }

    /** What to call right after a reminder was saved. */
    static void afterReminderSaved(Activity a) {
        askNotifications(a, true);
        if (!Store.flag(a, "exactAsked", false)) { Store.setFlag(a, "exactAsked", true); askExact(a); }
    }

    /** One wake-up: exact when the phone allows it, otherwise as close as Android lets it be. */
    static void alarm(Context c, long at, PendingIntent p) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        try {
            if (exactOk(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } catch (Exception ignored) {
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p); } catch (Exception ignored2) {}
        }
    }
}
