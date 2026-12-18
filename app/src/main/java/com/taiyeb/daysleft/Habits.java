package com.taiyeb.daysleft;

import android.content.Context;
import org.json.*;
import java.time.*;
import java.time.temporal.WeekFields;
import java.util.*;

/** Habit and task storage (SharedPreferences like the rest of the app) and the clock rules: when a day ends, which weekday a week starts on. */
final class Habits {
    private Habits() {}

    // ---------- the clock ----------
    static int rollHour(Context c) { return Store.num(c, "hRoll", 0); }

    /** The day it is for the habits: after midnight but before the 'day starts at' hour it is still yesterday. */
    static long dayOf(long millis, int roll) { return Habit.dayOf(millis, roll); }

    static long today(Context c) { return dayOf(System.currentTimeMillis(), rollHour(c)); }

    /** 0 = Monday ... 6 = Sunday: the first column of weeks and calendars. */
    static int weekStart(Context c) {
        int s = Store.num(c, "hWeek", 0);
        int w = s == 1 ? 0 : s == 2 ? 6 : WeekFields.of(Locale.getDefault()).getFirstDayOfWeek().getValue() - 1;
        Habit.WEEK = w;   // the weekly streaks follow the same first day
        return w;
    }

    /** First day of the week that holds this day. */
    static long weekOf(Context c, long day) { return day - Math.floorMod(Habit.dow(day) - weekStart(c), 7); }

    // ---------- habits ----------
    static List<Habit> all(Context c) {
        List<Habit> out = new ArrayList<>();
        weekStart(c);
        try {
            JSONArray a = new JSONArray(Store.sp(c).getString("habits", "[]"));
            for (int i = 0; i < a.length(); i++) {
                Habit h = Habit.from(a.getJSONObject(i));
                h.parseLog(Store.sp(c).getString("hl_" + h.id, ""));
                out.add(h);
            }
        } catch (JSONException ignored) {}
        return out;
    }

    static List<Habit> active(Context c) {
        List<Habit> out = new ArrayList<>();
        for (Habit h : all(c)) if (!h.archived) out.add(h);
        return out;
    }

    static Habit get(Context c, int id) {
        for (Habit h : all(c)) if (h.id == id) return h;
        return null;
    }

    static int nextId(Context c) {
        int m = Store.num(c, "hLastId", 0);
        for (Habit h : all(c)) m = Math.max(m, h.id);
        Store.setNum(c, "hLastId", m + 1);
        return m + 1;
    }

    private static void saveDefs(Context c, List<Habit> l) {
        JSONArray a = new JSONArray();
        try { for (Habit h : l) a.put(h.toJson()); } catch (JSONException ignored) {}
        Store.sp(c).edit().putString("habits", a.toString()).apply();
    }

    /** Adds or replaces the habit (definition and log), keeps its reminders right. */
    static void put(Context c, Habit h) {
        List<Habit> l = all(c);
        h.updated = System.currentTimeMillis();
        if (h.created == 0) h.created = h.updated;
        if (h.id == 0) h.id = nextId(c);
        boolean found = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == h.id) { l.set(i, h); found = true; }
        if (!found) l.add(h);
        saveDefs(c, l);
        Store.sp(c).edit().putString("hl_" + h.id, h.logString()).apply();
        HabitReminders.sync(c, h);
    }

    /** Saves only the log of a habit (a day was ticked): cheap and does not touch the definition. */
    static void saveLog(Context c, Habit h) {
        h.updated = System.currentTimeMillis();
        Store.sp(c).edit().putString("hl_" + h.id, h.logString()).apply();
    }

    static void delete(Context c, int id) {
        List<Habit> l = all(c);
        Habit gone = null;
        for (Iterator<Habit> it = l.iterator(); it.hasNext(); ) { Habit h = it.next(); if (h.id == id) { gone = h; it.remove(); } }
        if (gone == null) return;
        HabitReminders.cancelAll(c, gone);
        saveDefs(c, l);
        Store.sp(c).edit().remove("hl_" + id).apply();
        // notes keep existing, they just lose the link
        List<Entry> es = Journal.all(c);
        boolean ch = false;
        for (Entry e : es) if (e.habit == id) { e.habit = 0; ch = true; }
        if (ch) Journal.save(c, es);
    }

    // ---------- tasks ----------
    static List<Task> tasks(Context c) {
        List<Task> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Store.sp(c).getString("tasks", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Task.from(a.getJSONObject(i)));
        } catch (JSONException ignored) {}
        return out;
    }

    static void saveTasks(Context c, List<Task> l) {
        JSONArray a = new JSONArray();
        try { for (Task t : l) a.put(t.toJson()); } catch (JSONException ignored) {}
        Store.sp(c).edit().putString("tasks", a.toString()).apply();
    }

    static Task addTask(Context c, String text, long day) {
        List<Task> l = tasks(c);
        int m = Store.num(c, "tLastId", 0);
        for (Task t : l) m = Math.max(m, t.id);
        Task t = new Task();
        t.id = m + 1;
        Store.setNum(c, "tLastId", t.id);
        t.text = text.trim();
        t.day = day;
        t.created = t.updated = System.currentTimeMillis();
        l.add(t);
        saveTasks(c, l);
        return t;
    }

    static void putTask(Context c, Task t) {
        List<Task> l = tasks(c);
        t.updated = System.currentTimeMillis();
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == t.id) l.set(i, t);
        saveTasks(c, l);
    }

    static void deleteTask(Context c, int id) {
        List<Task> l = tasks(c);
        l.removeIf(t -> t.id == id);
        saveTasks(c, l);
    }

    /** Done tasks older than a month are forgotten. */
    static void pruneTasks(Context c) {
        List<Task> l = tasks(c);
        long cut = System.currentTimeMillis() - 30L * 86400000L;
        if (l.removeIf(t -> t.done && t.doneAt < cut)) saveTasks(c, l);
    }
}
