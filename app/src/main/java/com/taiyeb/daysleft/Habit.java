package com.taiyeb.daysleft;

import org.json.*;
import java.time.*;
import java.util.*;

/**
 * A habit: something you do (or avoid) on the days it applies to. Pure Java apart from org.json, so tests/host/HabitCheck.java runs it on the laptop.
 * Days are epoch days (java.time.LocalDate.toEpochDay), weekdays are Monday = 0.
 * Kinds: CHECK done/not done, PARTS several things in a day (the five prayers), NUMBER a count against a target (steps), QUIT clean unless you slip.
 */
final class Habit {
    static final int CHECK = 0, PARTS = 1, NUMBER = 2, QUIT = 3;
    /** What a day looks like. NONE = nothing to say yet (future, today still open, not scheduled). */
    static final int NONE = 0, DONE = 1, PART = 2, MISS = 3, SKIP = 4, SLIP = 5;
    /** Log values: SKIP_V / SLIP_V are flags, anything >= 0 is a count (CHECK uses 1 = done). */
    static final int SKIP_V = -1, SLIP_V = -2;

    static final class Part {
        String name = "";
        int min = -1;   // minute of the day for a reminder, -1 none
        int id = -1;     // stable: the bit this part owns in every day's mask, never reused for another part (-1 = not saved yet)
        long since;      // the first day this part counts (0 = from the start), so adding a part does not turn finished days into partial ones
        Part() {}
        Part(String n, int m) { name = n; min = m; }
    }

    int id, kind, color, days = 127, perWeek, target = 1, step = 1, cd, plan;
    int nextPart;      // the next part bit to hand out: a bit is never used twice, so old ticks of a removed part cannot land on a new one
    /** Parts that were removed: {bit, since, until}. They still count on the days before they were removed, so history is not rewritten. */
    final List<long[]> gone = new ArrayList<>();
    int prevTarget;   // the target before the last change, used for days before targetFrom (history is not re-scored)
    long targetFrom;
    /** First column of a week, 0 = Monday ... 6 = Sunday (set from the setting). */
    static int WEEK = 0;
    String name = "", emoji = "✅", unit = "";
    List<Part> parts = new ArrayList<>();
    List<Integer> remindMins = new ArrayList<>();   // reminder times of the kinds that have no parts
    boolean remind, priv, archived;
    long start, end, created, updated;               // start/end: epoch days (end 0 = ongoing)
    /** day -> {value, mask}. Never has an entry for a cleared day. */
    final TreeMap<Long, int[]> log = new TreeMap<>();

    // ---------- schedule ----------
    static int dow(long day) { return (int) Math.floorMod(day + 3, 7L); }   // 1970-01-01 was a Thursday

    boolean inRange(long day) { return day >= start && (end == 0 || day <= end); }

    /** A day this habit applies to. Quit and N-per-week habits apply every day. */
    boolean scheduled(long day) {
        if (!inRange(day)) return false;
        if (kind == QUIT || perWeek > 0) return true;
        return (days >> dow(day) & 1) != 0;
    }

    int[] at(long day) { return log.get(day); }

    // ---------- one day ----------
    int targetOn(long day) { return prevTarget > 0 && day < targetFrom ? prevTarget : target; }

    int state(long day, long today) {
        if (!inRange(day) || day > today) return NONE;
        int[] l = log.get(day);
        if (kind == QUIT) return l == null ? DONE : l[0] == SLIP_V ? SLIP : l[0] == SKIP_V ? SKIP : DONE;
        if (l != null && l[0] == SKIP_V) return SKIP;
        if (l != null) {
            if (kind == CHECK) { if (l[0] >= 1) return DONE; }
            else if (kind == PARTS) {
                int n = Integer.bitCount(l[1] & fullMask(day));
                if (!parts.isEmpty() && n == partCount(day) && n > 0) return DONE;
                if (n > 0) return PART;
            } else if (kind == NUMBER) {
                if (l[0] >= targetOn(day)) return DONE;
                if (l[0] > 0) return PART;
            }
        }
        if (day == today) return NONE;
        return scheduled(day) && perWeek == 0 ? MISS : NONE;
    }

    int bit(int idx) { int i = parts.get(idx).id; return i >= 0 ? i : idx; }

    /** The parts that count on this day, as a mask of their own bits. */
    int fullMask(long day) {
        int m = 0;
        for (int i = 0; i < parts.size(); i++) if (parts.get(i).since <= day) m |= 1 << (bit(i) & 31);
        for (long[] g : gone) if (g[1] <= day && day < g[2]) m |= 1 << ((int) g[0] & 31);
        return m;
    }

    int partCount(long day) { int n = 0; for (Part p : parts) if (p.since <= day) n++; for (long[] g : gone) if (g[1] <= day && day < g[2]) n++; return n; }

    int partsDone(long day) { int[] l = log.get(day); return l == null ? 0 : Integer.bitCount(l[1] & fullMask(day)); }

    /** The parts that were in the habit before and are not any more: they stay as history until today. */
    void retire(List<Part> before, long today) {
        for (Part o : before) {
            if (o.id < 0) continue;
            boolean still = false;
            for (Part p : parts) if (p.id == o.id) still = true;
            if (!still) { gone.add(new long[]{o.id, o.since, today}); nextPart = Math.max(nextPart, o.id + 1); }
        }
    }

    /** Gives every new part its own bit (and, in an existing habit, the day it starts counting). Call before saving. */
    void settleParts(long today, boolean isNew) {
        int next = nextPart;
        for (Part p : parts) next = Math.max(next, p.id + 1);
        for (long[] g : gone) next = Math.max(next, (int) g[0] + 1);
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            if (p.id >= 0) continue;
            p.id = Math.min(next, 31); next++;   // (an editor allows 20 parts, so 31 is never reached in practice)
            if (!isNew) p.since = today;
        }
        nextPart = next;
    }

    int value(long day) { int[] l = log.get(day); return l == null || l[0] < 0 ? 0 : l[0]; }

    boolean partDone(long day, int i) { int[] l = log.get(day); return l != null && i < parts.size() && parts.get(i).since <= day && (l[1] >> (bit(i) & 31) & 1) != 0; }

    /** 0..1 for rings: how much of the day is done. */
    float fraction(long day, long today) {
        int s = state(day, today);
        if (s == DONE) return 1f;
        if (kind == PARTS && partCount(day) > 0) return partsDone(day) / (float) partCount(day);
        if (kind == NUMBER && targetOn(day) > 0) return Math.min(1f, value(day) / (float) targetOn(day));
        return 0f;
    }

    // ---------- changing a day (the caller saves) ----------
    void clear(long day) { log.remove(day); }

    void setCheck(long day, boolean done) { if (done) log.put(day, new int[]{1, 0}); else log.remove(day); }

    void setSkip(long day) { log.put(day, new int[]{SKIP_V, 0}); }

    void setSlip(long day) { log.put(day, new int[]{SLIP_V, 0}); }

    void setPart(long day, int i, boolean on) {
        if (i < 0 || i >= parts.size() || parts.get(i).since > day) return;
        int[] l = log.get(day);
        int m = l == null || l[0] == SKIP_V ? 0 : l[1];
        m = on ? m | (1 << (bit(i) & 31)) : m & ~(1 << (bit(i) & 31));
        if (m == 0) log.remove(day); else log.put(day, new int[]{0, m});
    }

    void setValue(long day, int v) { if (v <= 0) log.remove(day); else log.put(day, new int[]{Math.min(v, 10_000_000), 0}); }

    // ---------- streaks ----------
    private static final int WALK_MAX = 4000;   // days looked back at most

    /** Days in a row. Quit: clean days since the last slip. N per week: weeks in a row that reached the target. Others: scheduled days in a row (skipped days neither count nor break; an open today never breaks). */
    int streak(long today) {
        if (today < start) return 0;
        if (kind == QUIT) {
            long last = start - 1;
            for (Map.Entry<Long, int[]> e : log.descendingMap().entrySet()) if (e.getKey() <= today && e.getValue()[0] == SLIP_V) { last = e.getKey(); break; }
            long from = Math.max(start, last + 1);
            return today >= from ? (int) Math.min(Integer.MAX_VALUE, today - from + 1) : 0;
        }
        if (perWeek > 0) return weekStreak(today, false);
        int n = 0;
        long lo = Math.max(start, today - WALK_MAX);
        for (long d = today; d >= lo; d--) {
            int s = state(d, today);
            if (d == today) { if (s == DONE) n++; continue; }
            if (s == DONE) n++;
            else if (s == SKIP || s == NONE) continue;
            else break;
        }
        return n;
    }

    int best(long today) {
        if (today < start) return 0;
        if (perWeek > 0) return weekStreak(today, true);
        int run = 0, best = 0;
        for (long d = Math.max(start, today - WALK_MAX); d <= today; d++) {
            int s = state(d, today);
            if (s == DONE) { run++; best = Math.max(best, run); }
            else if (s == MISS || s == PART || s == SLIP) { if (d < today || s == SLIP) run = 0; }
        }
        return best;
    }

    static long weekStartOf(long day) { return day - Math.floorMod(dow(day) - WEEK, 7); }

    /** Done days in the week that holds this day (N-per-week habits). */
    int weekCount(long day, long today) { return weekDone(weekStartOf(day), today); }

    boolean weekMet(long day, long today) { return perWeek > 0 && weekCount(day, today) >= perWeek; }

    private int weekDone(long weekStart, long today) {
        int n = 0;
        for (long d = weekStart; d < weekStart + 7; d++) if (d <= today && inRange(d) && state(d, today) == DONE) n++;
        return n;
    }

    private int weekStreak(long today, boolean best) {
        long thisWeek = weekStartOf(today);
        long first = weekStartOf(start);
        int run = 0, top = 0;
        if (best) {
            for (long w = first; w <= thisWeek; w += 7) {
                if (weekDone(w, today) >= perWeek) { run++; top = Math.max(top, run); }
                else if (w < thisWeek) run = 0;
            }
            return top;
        }
        for (long w = thisWeek; w >= first && w >= thisWeek - 7L * 600; w -= 7) {
            if (weekDone(w, today) >= perWeek) run++;
            else if (w < thisWeek) break;
        }
        return run;
    }

    /** Share of the last 30 days (since the start) that were done, in %, or -1 when there is nothing to count yet. Today counts only once it is done. */
    int percent(long today) {
        long from = Math.max(start, today - 29);
        if (today < from) return -1;
        if (perWeek > 0) {
            int done = 0;
            for (long d = from; d <= today; d++) if (state(d, today) == DONE) done++;
            double expected = perWeek * ((today - from + 1) / 7.0);
            return expected <= 0 ? -1 : (int) Math.min(100, Math.round(done * 100 / expected));
        }
        int counted = 0, done = 0;
        for (long d = from; d <= today; d++) {
            int s = state(d, today);
            if (s == SKIP) continue;
            if (s == DONE) { counted++; done++; }
            else if (d < today && (s == MISS || s == PART || s == SLIP)) counted++;
        }
        return counted == 0 ? -1 : Math.round(done * 100f / counted);
    }

    /** 1-based day of a time-boxed habit ("Day 12 of 30"), 0 before it starts. */
    int dayN(long today) { return today < start ? 0 : (int) Math.min(Integer.MAX_VALUE, today - start + 1); }

    int length() { return end > 0 ? (int) (end - start + 1) : 0; }

    boolean finished(long today) { return end > 0 && today > end; }

    boolean upcoming(long today) { return today < start; }

    /** Days done in total (clean days for a quit habit). */
    int totalDone(long today) {
        int n = 0;
        for (long d : log.keySet()) if (d <= today && state(d, today) == DONE) n++;
        if (kind == QUIT) { n = 0; for (long d = start; d <= Math.min(today, end == 0 ? today : end); d++) if (state(d, today) == DONE) n++; }
        return n;
    }

    // ---------- reminders ----------
    /** The next time the clock reaches this minute of the day (today if still ahead, else tomorrow). */
    static long nextAt(int minute, long now) {
        LocalDateTime n = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault());
        LocalDateTime t = n.toLocalDate().atTime(minute / 60, minute % 60);
        if (!t.isAfter(n)) t = t.plusDays(1);
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** The day it is: after midnight but before the 'day starts at' hour it is still yesterday. */
    static long dayOf(long millis, int roll) { return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).minusHours(roll).toLocalDate().toEpochDay(); }

    /** Is there something to remind about for this slot on this day? Not when it is done, skipped, slipped, not scheduled or the habit is archived or over. */
    boolean due(int slot, long today) {
        if (archived || !inRange(today) || !scheduled(today)) return false;
        if (weekMet(today, today)) return false;   // this week's target is reached: no more nagging
        int s = state(today, today);
        if (s == DONE || s == SKIP || s == SLIP) return false;
        return !(kind == PARTS && slot < 20 && partDone(today, slot));
    }

    /** Every reminder as {slot, minute}. Parts use their index as slot, plain reminders 20 + index. */
    List<int[]> reminders() {
        List<int[]> out = new ArrayList<>();
        if (!remind || archived) return out;
        if (kind == PARTS) { for (int i = 0; i < parts.size() && i < 20; i++) if (parts.get(i).min >= 0) out.add(new int[]{i, parts.get(i).min}); }
        else for (int i = 0; i < remindMins.size() && i < 10; i++) out.add(new int[]{20 + i, remindMins.get(i)});
        return out;
    }

    // ---------- text ----------
    static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    String scheduleText() {
        if (kind == QUIT) return "Every day";
        if (perWeek > 0) return perWeek + (perWeek == 1 ? " time a week" : " times a week");
        if (days == 127) return "Every day";
        if (days == 0) return "No days";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((days >> i & 1) != 0) { if (b.length() > 0) b.append(", "); b.append(DAYS[i]); }
        return b.toString();
    }

    static String clock(int min) { int h = min / 60 % 24, m = min % 60; return String.format(Locale.US, "%d:%02d %s", h % 12 == 0 ? 12 : h % 12, m, h < 12 ? "AM" : "PM"); }

    // ---------- json ----------
    JSONObject toJson() throws JSONException {
        JSONArray pa = new JSONArray();
        for (Part p : parts) pa.put(new JSONObject().put("n", p.name).put("m", p.min).put("i", p.id).put("s", p.since));
        return new JSONObject().put("id", id).put("name", name).put("emoji", emoji).put("kind", kind).put("color", color).put("days", days)
                .put("week", perWeek).put("target", target).put("step", step).put("unit", unit).put("parts", pa).put("rm", new JSONArray(remindMins))
                .put("remind", remind).put("priv", priv).put("arch", archived).put("start", start).put("end", end).put("cd", cd).put("plan", plan)
                .put("created", created).put("updated", updated).put("pt", prevTarget).put("tf", targetFrom).put("np", nextPart).put("gone", goneJson());
    }

    private JSONArray goneJson() throws JSONException {
        JSONArray a = new JSONArray();
        for (long[] g : gone) a.put(new JSONArray().put(g[0]).put(g[1]).put(g[2]));
        return a;
    }

    static Habit from(JSONObject o) {
        Habit h = new Habit();
        h.id = o.optInt("id"); h.name = o.optString("name"); h.emoji = o.optString("emoji", "✅"); h.kind = o.optInt("kind"); h.color = o.optInt("color");
        h.days = o.optInt("days", 127); h.perWeek = o.optInt("week"); h.target = Math.max(1, o.optInt("target", 1)); h.step = Math.max(1, o.optInt("step", 1));
        h.unit = o.optString("unit"); h.remind = o.optBoolean("remind"); h.priv = o.optBoolean("priv"); h.archived = o.optBoolean("arch");
        h.start = o.optLong("start"); h.end = o.optLong("end"); h.cd = o.optInt("cd"); h.plan = o.optInt("plan");
        h.created = o.optLong("created"); h.updated = o.optLong("updated"); h.prevTarget = o.optInt("pt"); h.targetFrom = o.optLong("tf"); h.nextPart = o.optInt("np");
        JSONArray ga = o.optJSONArray("gone");
        if (ga != null) for (int i = 0; i < ga.length(); i++) { JSONArray g = ga.optJSONArray(i); if (g != null && g.length() == 3) h.gone.add(new long[]{g.optLong(0), g.optLong(1), g.optLong(2)}); }
        JSONArray pa = o.optJSONArray("parts");
        if (pa != null) for (int i = 0; i < pa.length(); i++) { JSONObject p = pa.optJSONObject(i); if (p != null) { Part pp = new Part(p.optString("n"), p.optInt("m", -1)); pp.id = p.optInt("i", i); pp.since = p.optLong("s"); h.parts.add(pp); } }
        JSONArray ra = o.optJSONArray("rm");
        if (ra != null) for (int i = 0; i < ra.length(); i++) h.remindMins.add(ra.optInt(i));
        return h;
    }

    /** "day:value:mask,day:value:mask" (compact: a year of a habit is a few KB). */
    String logString() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<Long, int[]> e : log.entrySet()) { if (b.length() > 0) b.append(','); b.append(e.getKey()).append(':').append(e.getValue()[0]).append(':').append(e.getValue()[1]); }
        return b.toString();
    }

    void parseLog(String s) {
        log.clear();
        if (s == null || s.isEmpty()) return;
        for (String x : s.split(",")) {
            String[] p = x.split(":");
            if (p.length < 3) continue;
            try { log.put(Long.parseLong(p[0]), new int[]{Integer.parseInt(p[1]), Integer.parseInt(p[2])}); } catch (NumberFormatException ignored) {}
        }
    }

    // ---------- templates ----------
    static final String[][] TEMPLATES = {
            {"🕌", "Five daily prayers", "Five parts a day, a reminder for each"},
            {"👟", "10,000 steps", "A number to reach every day"},
            {"🚭", "Quit smoking", "30 days clean, one tap if you slip"},
            {"📚", "Study daily", "Done or not, every day"},
            {"💧", "Drink water", "8 glasses a day"},
            {"🌅", "Morning routine", "Wake up, stretch, plan the day"},
            {"✏️", "Custom", "Start from scratch"}};

    static Habit template(String name, long today) {
        Habit h = new Habit();
        h.start = today;
        h.created = h.updated = System.currentTimeMillis();
        h.remindMins.clear();
        switch (name) {
            case "Five daily prayers":
                h.name = "Five daily prayers"; h.emoji = "🕌"; h.kind = PARTS; h.color = 2;
                h.parts.add(new Part("Fajr", 5 * 60)); h.parts.add(new Part("Dhuhr", 13 * 60)); h.parts.add(new Part("Asr", 16 * 60 + 30));
                h.parts.add(new Part("Maghrib", 18 * 60 + 15)); h.parts.add(new Part("Isha", 20 * 60));
                h.remind = true;
                break;
            case "10,000 steps":
                h.name = "10,000 steps"; h.emoji = "👟"; h.kind = NUMBER; h.color = 4; h.target = 10000; h.step = 1000; h.unit = "steps";
                break;
            case "Quit smoking":
                h.name = "Quit smoking"; h.emoji = "🚭"; h.kind = QUIT; h.color = 1; h.end = today + 29;
                h.remindMins.add(21 * 60); h.remind = false;
                break;
            case "Study daily":
                h.name = "Study daily"; h.emoji = "📚"; h.kind = CHECK; h.color = 0;
                h.remindMins.add(19 * 60);
                break;
            case "Drink water":
                h.name = "Drink water"; h.emoji = "💧"; h.kind = NUMBER; h.color = 5; h.target = 8; h.step = 1; h.unit = "glasses";
                break;
            case "Morning routine":
                h.name = "Morning routine"; h.emoji = "🌅"; h.kind = PARTS; h.color = 3;
                h.parts.add(new Part("Wake up", -1)); h.parts.add(new Part("Stretch", -1)); h.parts.add(new Part("Plan the day", -1));
                break;
            default:
                h.name = ""; h.emoji = "✅"; h.kind = CHECK;
        }
        return h;
    }
}

/** A one-off thing to do. An unfinished task is not lost at midnight: it shows up the next day as 'from yesterday' until you do it, move it or drop it. */
final class Task {
    int id;
    String text = "";
    long day;           // the day it is planned for (epoch day)
    boolean done;
    long doneAt, created, updated;

    /** Days it is overdue (0 = planned for today or later). */
    int carried(long today) { return done ? 0 : (int) Math.max(0, today - day); }

    /** Shown today: planned for today or earlier and not done, or done today. */
    boolean showToday(long today, long doneDay) { return done ? doneDay == today : day <= today; }

    static String carriedText(int d) { return d <= 0 ? "" : d == 1 ? "from yesterday" : "from " + d + " days ago"; }

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("id", id).put("text", text).put("day", day).put("done", done).put("doneAt", doneAt).put("created", created).put("updated", updated);
    }

    static Task from(JSONObject o) {
        Task t = new Task();
        t.id = o.optInt("id"); t.text = o.optString("text"); t.day = o.optLong("day"); t.done = o.optBoolean("done");
        t.doneAt = o.optLong("doneAt"); t.created = o.optLong("created"); t.updated = o.optLong("updated");
        return t;
    }
}
