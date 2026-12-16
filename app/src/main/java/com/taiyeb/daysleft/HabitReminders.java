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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Habit reminders. Every reminder time of a habit (one per part for a checklist, else the habit's own times) is an exact alarm that repeats by
 * setting itself again for the next day. When one goes off it checks the day first: nothing is posted when that part / the day is already done,
 * skipped, not scheduled, or the habit is over. The notification has Done (or +N for a number, 'I slipped' for a quit habit) and Snooze.
 */
public class HabitReminders extends BroadcastReceiver {
    static final String A_FIRE = "com.taiyeb.daysleft.HABIT_FIRE", A_LATER = "com.taiyeb.daysleft.HABIT_LATER", A_DONE = "com.taiyeb.daysleft.HABIT_DONE",
            A_SNOOZE = "com.taiyeb.daysleft.HABIT_SNOOZE", A_SLIP = "com.taiyeb.daysleft.HABIT_SLIP", CH = "habits";
    static final int SLOTS = 30;

    static int code(int hid, int slot) { return hid * 32 + slot; }

    private static PendingIntent pi(Context c, int hid, int slot, String action) {
        return PendingIntent.getBroadcast(c, 60000 + code(hid, slot), new Intent(c, HabitReminders.class).setAction(action).putExtra("id", hid).putExtra("slot", slot),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void arm(Context c, long at, PendingIntent p) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } catch (Exception ignored) {}
    }

    static long nextAt(int minute, long now) { return Habit.nextAt(minute, now); }

    static void cancelAll(Context c, Habit h) {
        try {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            for (int s = 0; s < SLOTS; s++) { am.cancel(pi(c, h.id, s, A_FIRE)); am.cancel(pi(c, h.id, s, A_LATER)); }
        } catch (Exception ignored) {}
    }

    /** Puts the alarms of this habit right: the old ones go, one is set for every reminder it has now. */
    static void sync(Context c, Habit h) {
        if (h == null || h.id == 0) return;
        cancelAll(c, h);
        long now = System.currentTimeMillis();
        for (int[] r : h.reminders()) arm(c, nextAt(r[1], now), pi(c, h.id, r[0], A_FIRE));
    }

    /** App start and after a reboot (alarms do not survive one). */
    static void syncAll(Context c) {
        try { for (Habit h : Habits.all(c)) sync(c, h); } catch (Exception ignored) {}
    }

    static boolean due(Habit h, int slot, long today) { return h != null && h.due(slot, today); }

    @Override public void onReceive(Context c, Intent i) {
        int id = i.getIntExtra("id", 0), slot = i.getIntExtra("slot", 0);
        String act = i.getAction();
        Habit h = Habits.get(c, id);
        if (h == null || act == null) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        long today = Habits.today(c);
        if (A_FIRE.equals(act)) {
            for (int[] r : h.reminders()) if (r[0] == slot) arm(c, nextAt(r[1], System.currentTimeMillis() + 1000), pi(c, id, slot, A_FIRE));   // tomorrow's alarm first, so a crash below never ends the series
            if (due(h, slot, today)) post(c, h, slot, today);
        } else if (A_LATER.equals(act)) {
            if (due(h, slot, today)) post(c, h, slot, today);
        } else if (A_SNOOZE.equals(act)) {
            nm.cancel(62000 + code(id, slot));
            arm(c, System.currentTimeMillis() + 10 * 60000L, pi(c, id, slot, A_LATER));
        } else if (A_DONE.equals(act)) {
            nm.cancel(62000 + code(id, slot));
            apply(c, h, slot, today);
        } else if (A_SLIP.equals(act)) {
            nm.cancel(62000 + code(id, slot));
            h.setSlip(today);
            Habits.saveLog(c, h);
        }
    }

    /** What the Done button does: ticks the part, the day, or adds one step to a count. */
    static void apply(Context c, Habit h, int slot, long today) {
        if (h.kind == Habit.PARTS) { if (slot < 20) h.setPart(today, slot, true); }
        else if (h.kind == Habit.NUMBER) h.setValue(today, h.value(today) + h.step);
        else if (h.kind == Habit.CHECK) h.setCheck(today, true);
        else return;
        Habits.saveLog(c, h);
    }

    static void post(Context c, Habit h, int slot, long today) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Habit reminders", NotificationManager.IMPORTANCE_HIGH));
        String title, text = "";
        if (h.priv) title = "Reminder";
        else if (h.kind == Habit.PARTS && slot < h.parts.size()) { title = h.parts.get(slot).name; text = h.name; }
        else if (h.kind == Habit.QUIT) { title = "Still going strong?"; text = h.name + " · day " + h.streak(today); }
        else if (h.kind == Habit.NUMBER) { title = h.name; text = h.value(today) + " / " + h.target + (h.unit.isEmpty() ? "" : " " + h.unit); }
        else title = h.name;
        Intent open = new Intent(c, MainActivity.class).putExtra("openHabit", h.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(c, 63000 + code(h.id, slot), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, CH).setColor(Ds.ORANGE).setSmallIcon(R.drawable.ic_fg).setContentTitle(title)
                .setContentIntent(content).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER);
        if (!text.isEmpty()) b.setContentText(text);
        if (h.priv) b.setVisibility(Notification.VISIBILITY_SECRET);
        if (h.kind == Habit.QUIT) b.addAction(new Notification.Action.Builder(null, "I slipped", pi(c, h.id, slot, A_SLIP)).build());
        else b.addAction(new Notification.Action.Builder(null, h.kind == Habit.NUMBER ? "+" + h.step : "Done", pi(c, h.id, slot, A_DONE)).build());
        b.addAction(new Notification.Action.Builder(null, "Snooze 10 min", pi(c, h.id, slot, A_SNOOZE)).build());
        nm.notify(62000 + code(h.id, slot), b.build());
    }
}
