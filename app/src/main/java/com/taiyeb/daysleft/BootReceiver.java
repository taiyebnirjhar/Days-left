package com.taiyeb.daysleft;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        boolean clock = Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a) || "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(a);
        if (!clock) { try { CountdownService.sync(c); } catch (Exception ignored) {} }
        try { NudgeReceiver.schedule(c); } catch (Exception ignored) {}
        Reminders.syncAll(c, !clock);
        HabitReminders.syncAll(c);
    }
}
