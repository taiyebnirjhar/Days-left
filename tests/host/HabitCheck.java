package com.taiyeb.daysleft;

import java.time.*;
import java.util.*;

/** Habit logic on the laptop: schedules, streaks, skips, quit, N per week, day rollover, the log format. */
public class HabitCheck {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL: " + m); } }
    static void eq(long a, long b, String m) { if (a != b) { fails++; System.out.println("FAIL: " + m + " expected " + b + " got " + a); } }

    static Habit h(int kind, long start) { Habit h = new Habit(); h.kind = kind; h.start = start; h.name = "x"; return h; }

    public static void main(String[] x) {
        long T = LocalDate.of(2026, 12, 16).toEpochDay();   // a Wednesday
        eq(Habit.dow(T), 2, "2026-12-16 is a Wednesday (Mon=0)");
        eq(Habit.dow(LocalDate.of(2026, 12, 14).toEpochDay()), 0, "Monday is 0");
        eq(Habit.dow(LocalDate.of(2026, 12, 20).toEpochDay()), 6, "Sunday is 6");
        eq(Habit.dow(0), 3, "1970-01-01 was a Thursday");

        // ---- plain check habit ----
        Habit c = h(Habit.CHECK, T - 10);
        eq(c.streak(T), 0, "nothing ticked: streak 0");
        for (long d = T - 4; d <= T - 1; d++) c.setCheck(d, true);
        eq(c.streak(T), 4, "four days ticked, today still open: 4");
        ok(c.state(T, T) == Habit.NONE, "today open is NONE");
        c.setCheck(T, true);
        eq(c.streak(T), 5, "today ticked: 5");
        eq(c.state(T - 6, T), Habit.MISS, "an unticked past day is MISS");
        eq(c.best(T), 5, "best 5");
        c.setSkip(T - 2);
        eq(c.streak(T), 4, "a skipped day neither counts nor breaks");
        c.clear(T - 2);
        eq(c.streak(T), 2, "a cleared day in the middle breaks the streak: (T-1, T) then a miss -> 2");
        c.clear(T);
        eq(c.streak(T), 1, "after clearing today: T-1 counts, T-2 missed -> 1");
        ok(c.state(T + 1, T) == Habit.NONE, "the future is NONE");
        ok(c.state(T - 11, T) == Habit.NONE, "before the start is NONE");

        // ---- weekdays only ----
        Habit w = h(Habit.CHECK, T - 14);
        w.days = 0b0011111;   // Mon-Fri
        long fri = LocalDate.of(2026, 12, 11).toEpochDay(), sat = fri + 1, sun = fri + 2, mon = fri + 3;
        ok(w.scheduled(fri) && !w.scheduled(sat) && !w.scheduled(sun) && w.scheduled(mon), "Mon-Fri schedule");
        for (long d = T - 5; d <= T; d++) if (w.scheduled(d)) w.setCheck(d, true);
        eq(w.streak(T), 4, "weekend gap does not break a weekday habit (Fri, Mon, Tue, Wed ticked)");
        ok(w.state(sat, T) == Habit.NONE, "an unscheduled day is NONE, not MISS");

        // ---- parts ----
        Habit p = h(Habit.PARTS, T - 5);
        for (String n : new String[]{"a", "b", "c", "d", "e"}) p.parts.add(new Habit.Part(n, 6 * 60));
        p.setPart(T, 0, true); p.setPart(T, 1, true);
        eq(p.partsDone(T), 2, "two parts");
        ok(p.state(T, T) == Habit.PART, "partial today");
        eq(p.fraction(T, T) > 0.39f && p.fraction(T, T) < 0.41f ? 1 : 0, 1, "fraction 2/5");
        for (int i = 2; i < 5; i++) p.setPart(T, i, true);
        ok(p.state(T, T) == Habit.DONE, "all five = done");
        p.setPart(T - 1, 0, true);
        ok(p.state(T - 1, T) == Habit.PART, "yesterday partial");
        eq(p.streak(T), 1, "yesterday partial breaks the streak, today done = 1");
        p.setPart(T, 4, false);
        ok(p.state(T, T) == Habit.PART, "untick a part: partial again");
        p.setSkip(T);
        eq(p.partsDone(T), 0, "a skipped day has no parts");
        p.setPart(T, 3, true);
        ok(p.state(T, T) == Habit.PART && p.at(T)[0] == 0, "ticking a part clears the skip flag");
        eq(p.reminders().size(), 0, "no reminders until switched on");
        p.remind = true;
        eq(p.reminders().size(), 5, "five reminders, one per timed part");
        p.parts.get(2).min = -1;
        eq(p.reminders().size(), 4, "a part without a time has no reminder");
        eq(p.reminders().get(2)[0], 3, "slot = part index");

        // ---- number ----
        Habit n = h(Habit.NUMBER, T - 3);
        n.target = 10000; n.step = 1000;
        n.setValue(T, 4000);
        ok(n.state(T, T) == Habit.PART, "4000 of 10000 is partial");
        n.setValue(T, 10000);
        ok(n.state(T, T) == Habit.DONE, "10000 is done");
        n.setValue(T, 12000);
        ok(n.state(T, T) == Habit.DONE && n.value(T) == 12000, "more than the target stays done");
        n.setValue(T - 1, 9999);
        ok(n.state(T - 1, T) == Habit.PART, "9999 is not done");
        eq(n.streak(T), 1, "partial yesterday: streak 1");
        n.setValue(T, 0);
        ok(n.at(T) == null, "zero clears the day");

        // ---- quit ----
        Habit q = h(Habit.QUIT, T - 9);
        eq(q.streak(T), 10, "10 clean days from the start through today");
        q.setSlip(T - 4);
        eq(q.streak(T), 4, "a slip 4 days ago: 4 clean days since");
        eq(q.best(T), 5, "best run before the slip: 5 days (T-9 .. T-5)");
        ok(q.state(T - 4, T) == Habit.SLIP, "slip state");
        ok(q.state(T - 3, T) == Habit.DONE, "clean state");
        q.setSlip(T);
        eq(q.streak(T), 0, "slip today: 0");
        q.clear(T);
        eq(q.streak(T), 4, "undo the slip");
        q.end = T + 20;
        eq(q.dayN(T), 10, "day 10");
        eq(q.length(), 30, "30 day challenge");
        ok(!q.finished(T) && q.finished(T + 21), "finished after the end");
        eq(q.state(T + 21, T + 21), Habit.NONE, "after the end nothing counts");
        eq(q.percent(T), 90, "clean 9 of 10 counted days (one slip): 90%");

        // ---- N per week ----
        Habit pw = h(Habit.CHECK, LocalDate.of(2026, 11, 30).toEpochDay());   // a Monday
        pw.perWeek = 3;
        long m1 = LocalDate.of(2026, 11, 30).toEpochDay(), m2 = m1 + 7, m3 = m2 + 7;   // Dec 14 = week of T
        for (int i = 0; i < 3; i++) pw.setCheck(m1 + i, true);
        for (int i = 0; i < 4; i++) pw.setCheck(m2 + i * 2 % 7, true);
        eq(pw.streak(T), 2, "two full weeks in a row; this week still open does not break it");
        pw.setCheck(m3, true); pw.setCheck(m3 + 1, true);
        eq(pw.streak(T), 2, "this week has 2 of 3 so far: still 2");
        pw.setCheck(m3 + 2, false);
        pw.setCheck(T, true);
        eq(pw.streak(T), 3, "third tick this week: 3 weeks");
        ok(pw.state(m1 + 5, T) == Habit.NONE, "an unticked day of a weekly habit is never MISS");

        // ---- percent ----
        Habit pc = h(Habit.CHECK, T - 9);
        for (long d = T - 9; d <= T - 5; d++) pc.setCheck(d, true);
        // T-4..T-1 missed (4 days), today open
        eq(pc.percent(T), 56, "5 of 9 counted days (today open, not counted): 56%");
        pc.setCheck(T, true);
        eq(pc.percent(T), 60, "today done counts: 6 of 10");
        eq(h(Habit.CHECK, T + 3).percent(T), -1, "nothing to count before the start");

        // ---- upcoming ----
        Habit up = h(Habit.CHECK, T + 2);
        ok(up.upcoming(T) && up.streak(T) == 0 && up.state(T, T) == Habit.NONE, "a habit that has not started");

        // ---- log format round trip ----
        Habit lg = h(Habit.PARTS, T - 3);
        lg.setPart(T, 1, true); lg.setPart(T, 3, true); lg.setCheck(T - 1, true); lg.setSkip(T - 2); lg.setSlip(T - 3); lg.setValue(T - 4, 77);
        String s = lg.logString();
        Habit back = h(Habit.PARTS, T - 3);
        back.parseLog(s);
        eq(back.log.size(), lg.log.size(), "log size survives");
        for (Map.Entry<Long, int[]> e : lg.log.entrySet()) ok(Arrays.equals(e.getValue(), back.log.get(e.getKey())), "log entry " + e.getKey());
        back.parseLog("garbage,1:2,5:x:y");
        eq(back.log.size(), 0, "garbage in the log is ignored");
        back.parseLog(null);
        eq(back.log.size(), 0, "null log");

        // ---- texts ----
        Habit tx = h(Habit.CHECK, T);
        eq(tx.scheduleText().equals("Every day") ? 1 : 0, 1, "every day text");
        tx.days = 0b0010101;
        eq(tx.scheduleText().equals("Mon, Wed, Fri") ? 1 : 0, 1, "weekday text");
        tx.perWeek = 3;
        eq(tx.scheduleText().equals("3 times a week") ? 1 : 0, 1, "per week text");
        eq(Habit.clock(5 * 60 + 7).equals("5:07 AM") ? 1 : 0, 1, "clock");

        // ---- templates ----
        for (String[] t : Habit.TEMPLATES) {
            Habit th = Habit.template(t[1], T);
            ok(th.start == T, "template starts today: " + t[1]);
            if (th.kind == Habit.PARTS) ok(!th.parts.isEmpty(), "checklist template has parts: " + t[1]);
        }
        Habit pr = Habit.template("Five daily prayers", T);
        eq(pr.parts.size(), 5, "five prayers");
        ok(pr.remind && pr.reminders().size() == 5, "prayers come with reminders");
        Habit qs = Habit.template("Quit smoking", T);
        eq(qs.length(), 30, "quit smoking template is 30 days");
        eq(Habit.template("10,000 steps", T).target, 10000, "steps target");

        // ---- the day rolls over at the chosen hour ----
        ZoneId z = ZoneId.systemDefault();
        long at0230 = LocalDateTime.of(2026, 12, 17, 2, 30).atZone(z).toInstant().toEpochMilli();
        long at0430 = LocalDateTime.of(2026, 12, 17, 4, 30).atZone(z).toInstant().toEpochMilli();
        eq(Habit.dayOf(at0230, 0), LocalDate.of(2026, 12, 17).toEpochDay(), "02:30 after midnight is the new day when the day starts at midnight");
        eq(Habit.dayOf(at0230, 4), LocalDate.of(2026, 12, 16).toEpochDay(), "02:30 is still yesterday when the day starts at 4");
        eq(Habit.dayOf(at0430, 4), LocalDate.of(2026, 12, 17).toEpochDay(), "04:30 is the new day");

        // ---- reminder times ----
        long now = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(z).toInstant().toEpochMilli();
        long next = Habit.nextAt(11 * 60, now), tomorrow = Habit.nextAt(9 * 60, now);
        eq((next - now) / 60000, 60, "11:00 is an hour away");
        eq((tomorrow - now) / 60000, 23 * 60, "09:00 already passed: tomorrow");
        eq((Habit.nextAt(10 * 60, now) - now) / 60000, 24 * 60, "the same minute: tomorrow");
        ok(pr.due(0, T), "a prayer part not yet ticked is due");
        pr.setPart(T, 0, true);
        ok(!pr.due(0, T) && pr.due(1, T), "a ticked part is not reminded, the next one is");
        pr.archived = true;
        ok(!pr.due(1, T), "archived: no reminder");
        Habit sk = h(Habit.CHECK, T - 1);
        sk.setSkip(T);
        ok(!sk.due(20, T), "a skipped day is not reminded");
        Habit wk = h(Habit.CHECK, T - 1);
        wk.days = 0b1000000;   // Sunday only
        ok(!wk.due(20, T), "not scheduled today: no reminder");

        // ---- tasks ----
        Task t = new Task();
        t.day = T - 2;
        eq(t.carried(T), 2, "two days late");
        eq(t.carried(T - 2), 0, "planned for today");
        t.day = T + 1;
        eq(t.carried(T), 0, "planned for tomorrow is not late");
        ok(Task.carriedText(1).equals("from yesterday") && Task.carriedText(3).equals("from 3 days ago") && Task.carriedText(0).isEmpty(), "carried text");
        t.day = T - 1;
        ok(t.showToday(T, 0), "an unfinished task from yesterday shows today");
        t.day = T + 1;
        ok(!t.showToday(T, 0), "tomorrow's task does not");
        t.done = true;
        ok(t.showToday(T, T) && !t.showToday(T, T - 1), "a task done today shows, one done earlier does not");

        // ---- stable part ids: removing or adding a part never rewrites history ----
        Habit pp = Habit.template("Five daily prayers", T - 10);
        pp.settleParts(T - 10, true);
        for (long d = T - 5; d <= T - 3; d++) for (int i = 0; i < 5; i++) pp.setPart(d, i, true);
        pp.setPart(T - 2, 3, true); pp.setPart(T - 2, 4, true);   // Maghrib and Isha only
        eq(pp.state(T - 4, T), Habit.DONE, "all five ticked = done");
        pp.parts.remove(2);   // drop Asr
        eq(pp.state(T - 4, T), Habit.DONE, "removing a part keeps a finished day finished");
        ok(pp.partDone(T - 2, 2) && pp.partDone(T - 2, 3), "Maghrib and Isha are still Maghrib and Isha after Asr is removed");
        ok(!pp.partDone(T - 2, 0) && !pp.partDone(T - 2, 1), "Fajr and Dhuhr are still unticked");
        Habit.Part extra = new Habit.Part("Witr", -1);
        pp.parts.add(extra);
        pp.settleParts(T, false);
        ok(extra.id >= 0 && extra.since == T, "a new part gets its own id and counts from today");
        eq(pp.state(T - 4, T), Habit.DONE, "adding a part does not turn an old finished day into a partial one");
        eq(pp.partCount(T - 4), 4, "old days are measured by the parts they had");
        eq(pp.partCount(T), 5, "today by all of them");

        // removed parts are remembered, their bit is never handed out again
        Habit rp = Habit.template("Five daily prayers", T - 10);
        rp.settleParts(T - 10, true);
        java.util.List<Habit.Part> before = new java.util.ArrayList<>();
        for (Habit.Part q9 : rp.parts) { Habit.Part c9 = new Habit.Part(q9.name, q9.min); c9.id = q9.id; c9.since = q9.since; before.add(c9); }
        for (int i = 0; i < 5; i++) rp.setPart(T - 3, i, true);
        int goneId = rp.parts.get(4).id;
        rp.parts.remove(4);
        rp.retire(before, T);
        Habit.Part nw = new Habit.Part("Witr", -1); rp.parts.add(nw);
        rp.settleParts(T, false);
        ok(nw.id != goneId, "a new part never takes a removed part's bit");
        eq(rp.state(T - 3, T), Habit.DONE, "removing the last part keeps the old day finished");
        ok(!rp.partDone(T, rp.parts.size() - 1), "the new part starts unticked");

        // ---- N per week: first day of the week and the target ----
        Habit pwk = h(Habit.CHECK, T - 30);
        pwk.perWeek = 2;
        long monD = T - 2;   // Monday 14 Dec
        pwk.setCheck(monD, true); pwk.setCheck(monD + 1, true);
        Habit.WEEK = 0;
        ok(pwk.weekMet(T, T), "two done in the Monday week meets 2 a week");
        ok(!pwk.due(0, T), "no reminder once the weekly target is reached");
        Habit.WEEK = 6;   // weeks start on Sunday: Sunday 13 Dec starts the week that holds the 14th..19th
        eq(Habit.weekStartOf(T), monD - 1, "Sunday-first week starts the day before Monday");
        Habit.WEEK = 0;

        // ---- changing a Number target does not re-score history ----
        Habit nb = h(Habit.NUMBER, T - 10);
        nb.target = 5000;
        nb.setValue(T - 3, 6000);
        eq(nb.state(T - 3, T), Habit.DONE, "6000 reached 5000");
        nb.prevTarget = 5000; nb.targetFrom = T; nb.target = 10000;
        eq(nb.state(T - 3, T), Habit.DONE, "raising the target later leaves the old day done");
        nb.setValue(T, 6000);
        eq(nb.state(T, T), Habit.PART, "today is judged by the new target");

        System.out.println(fails == 0 ? "HabitCheck OK" : "HabitCheck FAILED: " + fails);
        if (fails > 0) System.exit(1);
    }
}
