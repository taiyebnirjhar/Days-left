package com.taiyeb.daysleft;

import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Habits. The Goals tab has a Countdowns | Habits switch; the Habits view is a week strip, the habits of the chosen day (one tap to tick), and tasks for today.
 * A habit opens on its own page (streaks, month calendar where any day can be corrected, heatmap, notes). The editor is in {@link HabitEditor}.
 */
final class HabitUi {
    final MainActivity a;
    final HabitEditor editor;
    long sel;               // the day shown on the Habits view (0 = today)
    int pageId;             // the habit on the page
    YearMonth month;
    int monthId;

    HabitUi(MainActivity a) { this.a = a; this.editor = new HabitEditor(a, this); }

    static final int[] SIZE = {44};

    // ====================== small views ======================
    /** A ring with a glyph: a tick box, a progress circle for a count, a number of the week strip. */
    static final class Ring extends View {
        float frac; int color = Ds.ORANGE, glyph; boolean filled; String text = ""; boolean dim;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        Ring(Context c) { super(c); }
        Ring set(float f, int col, boolean fill, int g, String t) { frac = f; color = col; filled = fill; glyph = g; text = t == null ? "" : t; invalidate(); return this; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), hh = getHeight(), s = Math.min(w, hh), cx = w / 2, cy = hh / 2, sw = s * 0.1f;
            p.setStrokeCap(Paint.Cap.ROUND);
            if (filled) { p.setStyle(Paint.Style.FILL); p.setColor(color); cv.drawCircle(cx, cy, s / 2f, p); }
            else {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(Ds.LINE);
                cv.drawCircle(cx, cy, s / 2f - sw / 2, p);
                if (frac > 0) { p.setColor(color); r.set(cx - s / 2f + sw / 2, cy - s / 2f + sw / 2, cx + s / 2f - sw / 2, cy + s / 2f - sw / 2); cv.drawArc(r, -90, Math.min(1f, frac) * 360f, false, p); }
            }
            int gc = filled ? Color.WHITE : dim ? Ds.SUB : color;
            p.setColor(gc); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * 0.09f);
            Path path = new Path();
            switch (glyph) {
                case 1: path.moveTo(cx - s * 0.2f, cy + s * 0.02f); path.lineTo(cx - s * 0.05f, cy + s * 0.17f); path.lineTo(cx + s * 0.22f, cy - s * 0.14f); cv.drawPath(path, p); break;
                case 2: cv.drawLine(cx - s * 0.17f, cy, cx + s * 0.17f, cy, p); cv.drawLine(cx, cy - s * 0.17f, cx, cy + s * 0.17f, p); break;
                case 3: cv.drawLine(cx - s * 0.15f, cy, cx + s * 0.15f, cy, p); break;
                case 4: cv.drawLine(cx - s * 0.15f, cy - s * 0.15f, cx + s * 0.15f, cy + s * 0.15f, p); cv.drawLine(cx + s * 0.15f, cy - s * 0.15f, cx - s * 0.15f, cy + s * 0.15f, p); break;
                case 5:
                    p.setStyle(Paint.Style.FILL); p.setStrokeWidth(0); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.DEFAULT_BOLD);
                    p.setColor(filled ? Color.WHITE : dim ? Ds.SUB : Ds.TXT);
                    p.setTextSize(s * (text.length() > 2 ? 0.28f : 0.38f));
                    cv.drawText(text, cx, cy + p.getTextSize() * 0.35f, p); break;
                default: break;
            }
        }
    }

    /** The last weeks of a habit as small squares (a column per week). */
    static final class Heat extends View {
        Habit h; long today; int ws, weeks = 15;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Heat(Context c) { super(c); }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            float gap = w / (float) weeks * 0.16f, cs = (w - gap * (weeks - 1)) / weeks;
            setMeasuredDimension(w, Math.round(cs * 7 + gap * 6));
        }
        @Override protected void onDraw(Canvas cv) {
            if (h == null) return;
            float w = getWidth(), gap = w / weeks * 0.16f, cs = (w - gap * (weeks - 1)) / weeks;
            long thisWeek = today - Math.floorMod(Habit.dow(today) - ws, 7);
            int col = MainActivity.ACC[h.color % MainActivity.ACC.length];
            for (int i = 0; i < weeks; i++) for (int r = 0; r < 7; r++) {
                long d = thisWeek - (long) (weeks - 1 - i) * 7 + r;
                if (d > today) continue;
                int s = h.state(d, today);
                int c;
                switch (s) {
                    case Habit.DONE: c = col; break;
                    case Habit.PART: c = (col & 0xFFFFFF) | 0x77000000; break;
                    case Habit.SLIP: c = Ds.DANGER; break;
                    case Habit.SKIP: c = Ds.LINE; break;
                    case Habit.MISS: c = Ds.CARD2; break;
                    default: c = h.inRange(d) ? Ds.CARD2 : 0x00000000;
                }
                if (c == 0) continue;
                p.setColor(c);
                float l = i * (cs + gap), t = r * (cs + gap);
                cv.drawRoundRect(l, t, l + cs, t + cs, cs * 0.28f, cs * 0.28f, p);
            }
        }
    }

    /** Done for the day: ticked, or (N per week) this week's target is already reached. */
    static boolean dayOk(Habit h, long day, long today) { return h.state(day, today) == Habit.DONE || h.weekMet(day, today); }

    int col(Habit h) { return MainActivity.ACC[h.color % MainActivity.ACC.length]; }

    static String num(int n) { return NumberFormat.getIntegerInstance(Locale.US).format(n); }

    void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_SHORT).show(); }

    long today() { return Habits.today(a); }

    String dayName(long day, long today) {
        if (day == today) return "Today";
        if (day == today - 1) return "Yesterday";
        if (day == today + 1) return "Tomorrow";
        LocalDate d = LocalDate.ofEpochDay(day);
        return d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + d.getDayOfMonth() + " " + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault());
    }

    // ====================== the Goals switch ======================
    int goalsView() { return Store.num(a, "goalsView", 0); }

    void setGoalsView(int v) { Store.setNum(a, "goalsView", v); a.renderList(); }

    /** Countdowns | Habits, at the top of the Goals tab. */
    View goalsSwitch() {
        LinearLayout seg = a.hrow();
        seg.setTag("goalsSwitch");
        seg.setBackground(a.rr(MainActivity.CARD, 18));
        seg.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
        String[] names = {"Countdowns", "Habits"};
        int cur = goalsView();
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            String label = names[i];
            if (i == 1) {
                long t = today();
                int open = 0, all = 0;
                for (Habit h : Habits.active(a)) if (h.inRange(t) && h.scheduled(t)) { all++; if (!dayOk(h, t, t) && h.state(t, t) != Habit.SKIP) open++; }
                if (all > 0) label = "Habits · " + (all - open) + "/" + all;
            }
            TextView tv = a.tv(label, 14, i == cur ? Color.WHITE : MainActivity.SUB, true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, a.dp(10), 0, a.dp(10));
            tv.setBackground(i == cur ? a.rr(Ds.PILL, 14) : null);
            tv.setContentDescription(i == 0 ? "Show countdowns" : "Show habits");
            tv.setOnClickListener(v -> { if (goalsView() != idx) setGoalsView(idx); });
            seg.addView(tv, a.wt(i == 0 ? 0 : 2, 0, i == 1 ? 0 : 2, 0));
        }
        return seg;
    }

    // ====================== the Habits view ======================
    void view(LinearLayout box) {
        long today = today();
        if (sel == 0 || sel > today + 7) sel = today;
        List<Habit> hs = Habits.active(a);
        Habits.pruneTasks(a);
        List<Habit> old = new ArrayList<>();
        for (Habit h : Habits.all(a)) if (h.archived || h.finished(today)) old.add(h);
        if (hs.isEmpty() && Habits.tasks(a).isEmpty() && old.isEmpty()) { empty(box); return; }
        if (!hs.isEmpty()) {
            box.addView(weekStrip(hs, today), a.lp(-1, -2, 0, 0, 0, 12));
            List<Habit> rows = new ArrayList<>(), later = new ArrayList<>();
            for (Habit h : hs) {
                if (h.upcoming(sel)) { later.add(h); continue; }
                boolean has = h.at(sel) != null;
                if (h.scheduled(sel) || has) rows.add(h);
            }
            int done = 0;
            for (Habit h : rows) if (dayOk(h, sel, today)) done++;
            LinearLayout head = a.hrow();
            head.addView(a.tv(dayName(sel, today), 20, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
            if (!rows.isEmpty()) head.addView(a.tv(done + " of " + rows.size() + " done", 13, MainActivity.SUB, true));
            box.addView(head, a.lp(-1, -2, 4, 0, 4, 8));
            if (rows.isEmpty()) {
                TextView none = a.tv(sel == today ? "Nothing planned for today." : "Nothing planned for this day.", 14, MainActivity.SUB, false);
                none.setPadding(a.dp(4), 0, 0, a.dp(8));
                box.addView(none);
            }
            for (Habit h : rows) box.addView(row(h, sel, today), a.lp(-1, -2, 0, 0, 0, 10));
            for (Habit h : later) {
                TextView t = a.tv(h.name + " starts " + dayName(h.start, today).toLowerCase(Locale.ENGLISH), 13, MainActivity.SUB, false);
                t.setPadding(a.dp(6), a.dp(4), 0, a.dp(4));
                t.setOnClickListener(v -> showPage(h.id));
                box.addView(t);
            }
        }
        tasks(box, today);
        if (!old.isEmpty()) finishedSection(box, old, today);
    }

    /** Habits that are over or archived stay reachable here: open one to restart it, bring it back or delete it. */
    void finishedSection(LinearLayout box, List<Habit> old, long today) {
        boolean open = Store.flag(a, "hOldOpen", false);
        LinearLayout head = a.hrow();
        head.setPadding(a.dp(4), a.dp(18), a.dp(4), a.dp(8));
        head.addView(a.tv("FINISHED AND ARCHIVED · " + old.size(), 12, MainActivity.SUB, true), new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(a.tv(open ? "Hide" : "Show", 13, Ds.ORANGE, true));
        head.setMinimumHeight(a.dp(44));
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setOnClickListener(v -> { Store.setFlag(a, "hOldOpen", !open); a.renderList(); });
        box.addView(head);
        if (!open) return;
        for (Habit h : old) {
            LinearLayout r = a.hrow();
            r.setBackground(a.rr(MainActivity.CARD, 18));
            r.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(a.learn.tile(h.emoji, 18, 36), new LinearLayout.LayoutParams(a.dp(36), a.dp(36)));
            LinearLayout n = a.col();
            n.addView(a.tv(h.name, 15, MainActivity.TXT, true));
            n.addView(a.tv(h.archived ? "Archived · best streak " + h.best(today) : "Finished · " + h.totalDone(today) + " days done", 12, MainActivity.SUB, false));
            r.addView(n, a.wt(12, 0, 0, 0));
            r.setOnClickListener(v -> showPage(h.id));
            box.addView(r, a.lp(-1, -2, 0, 0, 0, 8));
        }
    }

    void empty(LinearLayout box) {
        LinearLayout e = a.col();
        e.setTag("empty");
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.addView(a.emptyMark());
        TextView t = a.tv("No habits yet", 22, MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, a.dp(18), 0, a.dp(6));
        e.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = a.tv("Pick one to start. Tick it off each day, see your streak, get a reminder.", 15, MainActivity.SUB, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(a.dp(16), 0, a.dp(16), a.dp(18));
        e.addView(s, new LinearLayout.LayoutParams(-1, -2));
        for (String[] x : Habit.TEMPLATES) e.addView(a.learn.actionRow(x[0], x[1], x[2], () -> startTemplate(x[1]), true), a.lp(-1, -2, 0, 0, 0, 8));
        e.addView(a.learn.actionRow("☑", "Task for today", "One-off. Unfinished tasks carry over to tomorrow", () -> addTaskSheet(today()), true), a.lp(-1, -2, 0, 0, 0, 8));
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
    }

    void startTemplate(String name) {
        Store.setNum(a, "tab", 0);
        Store.setNum(a, "goalsView", 1);
        editor.show(Habit.template(name, today()), true);
    }

    /** The Add sheet rows: habit templates and a task. */
    void addRows(LinearLayout box, Dialog[] d) {
        for (String[] x : Habit.TEMPLATES) box.addView(a.learn.actionRow(x[0], x[1], x[2], () -> { d[0].dismiss(); startTemplate(x[1]); }, false));
        box.addView(a.learn.actionRow("☑", "Task for today", "One-off. Unfinished tasks carry over", () -> { d[0].dismiss(); Store.setNum(a, "tab", 0); Store.setNum(a, "goalsView", 1); a.showHome(); addTaskSheet(today()); }, false));
    }

    View weekStrip(List<Habit> hs, long today) {
        LinearLayout strip = a.hrow();
        long ws = Habits.weekOf(a, sel);
        for (int i = 0; i < 7; i++) {
            final long day = ws + i;
            float sum = 0; int n = 0;
            for (Habit h : hs) if (h.inRange(day) && h.scheduled(day) && h.state(day, today) != Habit.SKIP) { n++; sum += h.fraction(day, today); }
            boolean isSel = day == sel;
            LinearLayout cell = a.col();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            String dn = LocalDate.ofEpochDay(day).getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.getDefault());
            TextView dl = a.tv(dn, 12, isSel ? MainActivity.TXT : MainActivity.SUB, true);
            dl.setGravity(Gravity.CENTER);
            cell.addView(dl, new LinearLayout.LayoutParams(-1, -2));
            Ring r = new Ring(a);
            boolean full = n > 0 && sum >= n - 0.001f;
            r.dim = day > today;
            r.set(n == 0 ? 0 : sum / n, Ds.ORANGE, full, 5, String.valueOf(LocalDate.ofEpochDay(day).getDayOfMonth()));
            FrameLayout rf = new FrameLayout(a);
            if (isSel) {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setStroke(a.dp(2), MainActivity.TXT);
                rf.setBackground(g);
            }
            rf.setPadding(a.dp(3), a.dp(3), a.dp(3), a.dp(3));
            int ringDp = a.getResources().getConfiguration().screenWidthDp < 340 ? 30 : 36;
            rf.addView(r, new FrameLayout.LayoutParams(a.dp(ringDp), a.dp(ringDp)));
            cell.addView(rf, a.lp(-2, -2, 0, 4, 0, 0));
            cell.setContentDescription(dayName(day, today));
            cell.setOnClickListener(v -> { sel = day; a.renderList(); });
            strip.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        LinearLayout card = a.col();
        card.setBackground(a.rr(MainActivity.CARD, 22));
        card.setPadding(a.dp(8), a.dp(12), a.dp(8), a.dp(10));
        card.addView(strip);
        return card;
    }

    // ---------- one habit row ----------
    String sub(Habit h, long day, long today) {
        List<String> p = new ArrayList<>();
        int s = h.state(day, today);
        if (h.end > 0 && h.inRange(day)) p.add("Day " + h.dayN(day) + " of " + h.length());
        if (h.perWeek > 0 && h.kind != Habit.QUIT) p.add(h.weekCount(day, today) + " of " + h.perWeek + " this week");
        if (h.kind == Habit.QUIT) p.add(s == Habit.SLIP ? "Slipped, streak restarts" : h.streak(today) + (h.streak(today) == 1 ? " day clean" : " days clean"));
        else if (h.kind == Habit.NUMBER) p.add(num(h.value(day)) + " / " + num(h.targetOn(day)) + (h.unit.isEmpty() ? "" : " " + h.unit));
        else if (h.kind == Habit.PARTS) p.add(h.partsDone(day) + " of " + h.partCount(day));
        if (h.kind != Habit.QUIT && h.streak(today) >= 2) p.add((h.perWeek > 0 ? h.streak(today) + " weeks in a row" : "Streak " + h.streak(today)));
        if (s == Habit.SKIP) p.add("Skipped");
        if (p.isEmpty()) p.add(h.scheduleText());
        return TextUtils.join(" · ", p.subList(0, Math.min(2, p.size())));
    }

    View row(Habit h, long day, long today) {
        int c = col(h);
        int s = h.state(day, today);
        LinearLayout card = a.col();
        card.setBackground(a.rr(MainActivity.CARD, 22));
        card.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        LinearLayout top = a.hrow();
        top.addView(a.learn.tile(h.emoji, 20, 42), new LinearLayout.LayoutParams(a.dp(42), a.dp(42)));
        LinearLayout names = a.col();
        TextView nm = a.tv(h.priv ? h.name + "  (private)" : h.name, 16, MainActivity.TXT, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(nm);
        TextView sb = a.tv(sub(h, day, today), 12.5f, MainActivity.SUB, false);
        sb.setSingleLine(true);
        sb.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(sb);
        top.addView(names, a.wt(12, 0, 8, 0));
        Ring ring = new Ring(a);
        String desc;
        switch (h.kind) {
            case Habit.QUIT:
                ring.set(0, s == Habit.SLIP ? Ds.DANGER : c, s == Habit.SLIP || s == Habit.DONE, s == Habit.SLIP ? 4 : s == Habit.SKIP ? 3 : 1, null);
                desc = s == Habit.SLIP ? "Undo the slip" : "I slipped";
                break;
            case Habit.PARTS:
                ring.set(h.fraction(day, today), c, s == Habit.DONE, s == Habit.DONE ? 1 : 5, h.partsDone(day) + "/" + h.partCount(day));
                desc = s == Habit.DONE ? "Clear all parts" : "Tick all parts";
                break;
            case Habit.NUMBER:
                ring.set(h.fraction(day, today), c, s == Habit.DONE, s == Habit.DONE ? 1 : 2, null);
                desc = "Add " + h.step;
                break;
            default:
                ring.set(0, c, s == Habit.DONE, s == Habit.DONE ? 1 : s == Habit.SKIP ? 3 : 0, null);
                desc = s == Habit.DONE ? "Undo" : "Done";
        }
        ring.setContentDescription(desc);
        ring.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); tick(h, day, today); });
        ring.setOnLongClickListener(v -> { daySheet(h.id, day); return true; });
        if (h.kind == Habit.NUMBER && h.value(day) > 0 && day <= today) {
            TextView minus = a.tv("\u2212", 20, MainActivity.TXT, true);
            minus.setGravity(Gravity.CENTER);
            minus.setBackground(a.rr(MainActivity.CARD2, 30));
            minus.setContentDescription("Take off " + h.step);
            minus.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); Habit f = Habits.get(a, h.id); if (f == null) return; f.setValue(day, Math.max(0, f.value(day) - f.step)); Habits.saveLog(a, f); a.renderList(); });
            top.addView(minus, new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
            ((LinearLayout.LayoutParams) minus.getLayoutParams()).rightMargin = a.dp(8);
        }
        top.addView(ring, new LinearLayout.LayoutParams(a.dp(SIZE[0]), a.dp(SIZE[0])));
        card.addView(top);
        if (h.kind == Habit.PARTS && !h.parts.isEmpty()) {
            LinearLayout line = null;
            int shown = 0;
            for (int i = 0; i < h.parts.size(); i++) {
                if (h.parts.get(i).since > day) continue;   // this part did not exist yet on that day
                if (shown % 3 == 0) { line = a.hrow(); card.addView(line, a.lp(-1, -2, 0, shown == 0 ? 10 : 6, 0, 0)); }
                final int pi = i;
                boolean on = h.partDone(day, i);
                Habit.Part pt = h.parts.get(i);
                TextView chip = a.tv(pt.name.isEmpty() ? "Part " + (i + 1) : pt.name, 13, on ? Color.WHITE : MainActivity.TXT, true);
                chip.setGravity(Gravity.CENTER);
                chip.setMaxLines(1);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setPadding(a.dp(4), a.dp(9), a.dp(4), a.dp(9));
                chip.setBackground(a.rr(on ? c : MainActivity.CARD2, 12));
                chip.setContentDescription((on ? "Untick " : "Tick ") + pt.name);
                chip.setOnClickListener(v -> {
                    if (day > today) { toast("That day has not come yet"); return; }
                    Habit f = Habits.get(a, h.id);   // read again: a notification may have ticked something meanwhile
                    if (f == null) return;
                    f.setPart(day, pi, !f.partDone(day, pi));
                    Habits.saveLog(a, f);
                    a.renderList();
                });
                line.addView(chip, a.wt(shown % 3 == 0 ? 0 : 3, 0, shown % 3 == 2 ? 0 : 3, 0));
                shown++;
            }
            if (shown % 3 != 0) for (int k = shown % 3; k < 3; k++) { LinearLayout.LayoutParams fp = a.wt(3, 0, k == 2 ? 0 : 3, 0); fp.height = 1; line.addView(new View(a), fp); }
        }
        card.setOnClickListener(v -> showPage(h.id));
        return card;
    }

    /** The one-tap action of a row. */
    void tick(Habit h0, long day, long today) {
        Habit h = h0;
        { Habit f = Habits.get(a, h0.id); if (f != null) h = f; }
        if (day > today) { toast("That day has not come yet"); return; }
        if (!h.inRange(day)) { daySheet(h.id, day); return; }
        int s = h.state(day, today);
        switch (h.kind) {
            case Habit.QUIT:
                if (s == Habit.SLIP) { h.clear(day); Habits.saveLog(a, h); a.renderList(); }
                else slipSheet(h, day);
                return;
            case Habit.PARTS:
                if (s == Habit.DONE) h.clear(day); else for (int i = 0; i < h.parts.size(); i++) h.setPart(day, i, true);
                break;
            case Habit.NUMBER:
                h.setValue(day, h.value(day) + h.step);
                break;
            default:
                h.setCheck(day, s != Habit.DONE);
        }
        Habits.saveLog(a, h);
        a.renderList();
    }

    void slipSheet(Habit h, long day) {
        LinearLayout b = a.col();
        b.addView(a.tv("Your streak restarts, and your best (" + h.best(today()) + (h.best(today()) == 1 ? " day" : " days") + ") is kept. One slip is not the end: start again.", 15, MainActivity.SUB, false), a.lp(-1, -2, 0, 0, 0, 16));
        Dialog[] d = new Dialog[1];
        LinearLayout btns = a.hrow();
        TextView no = a.button("Cancel", MainActivity.CARD2, MainActivity.TXT), yes = a.button("I slipped", a.alpha(Ds.DANGER, 0x33), Ds.DANGER);
        no.setOnClickListener(v -> d[0].dismiss());
        yes.setOnClickListener(v -> { d[0].dismiss(); h.setSlip(day); Habits.saveLog(a, h); refreshHere(); });
        btns.addView(no, a.wt(0, 0, 6, 0));
        btns.addView(yes, a.wt(6, 0, 0, 0));
        b.addView(btns);
        d[0] = a.sheet(h.name, b);
        d[0].show();
    }

    /** Redraws whichever habit screen is up. */
    void refreshHere() {
        if (a.screen == 7) showPage(pageId); else if (a.screen == 0) a.renderList();
    }

    // ====================== a day: correct it ======================
    /** Saves a change to a past day. A day before the start moves the start back, but only now, when the change is really made. */
    /** Reads the habit again, applies one change to a day and saves it (a notification may have ticked something while the sheet was open). */
    void change(int id, long day, java.util.function.Consumer<Habit> c, boolean adds) {
        Habit f = Habits.get(a, id);
        if (f == null) return;
        c.accept(f);
        if (adds) commitDay(f, day); else Habits.saveLog(a, f);
    }

    void commitDay(Habit h, long day) {
        if (day < h.start) { h.start = day; Habits.put(a, h); toast("Start moved back to " + a.fmt(LocalDate.ofEpochDay(day))); }
        else Habits.saveLog(a, h);
    }

    void daySheet(int id, long day) {
        Habit h = Habits.get(a, id);
        if (h == null) return;
        long today = today();
        if (day > today) { toast("That day has not come yet"); return; }
        if (h.end > 0 && day > h.end) { toast("This habit ended on " + a.fmt(LocalDate.ofEpochDay(h.end))); return; }
        Dialog[] d = new Dialog[1];
        LinearLayout b = a.col();
        Runnable done = () -> { if (d[0] != null) d[0].dismiss(); refreshHere(); };
        int c = col(h);
        if (h.kind == Habit.PARTS) {
            for (int i = 0; i < h.parts.size(); i++) {
                final int pi = i;
                Habit.Part pt = h.parts.get(i);
                if (pt.since > day) continue;
                Switch sw = new Switch(a);
                a.tint(sw);
                sw.setChecked(h.partDone(day, i));
                sw.setOnCheckedChangeListener((x, on) -> change(id, day, f -> f.setPart(day, pi, on), on));
                b.addView(a.row(pt.name.isEmpty() ? "Part " + (i + 1) : pt.name, pt.min >= 0 ? Habit.clock(pt.min) : null, sw, v -> sw.toggle()), a.lp(-1, -2, 0, 0, 0, 8));
            }
        } else if (h.kind == Habit.NUMBER) {
            EditText f = new EditText(a);
            f.setInputType(InputType.TYPE_CLASS_NUMBER);
            f.setText(String.valueOf(h.value(day)));
            f.setSelectAllOnFocus(true);
            f.setTextSize(22);
            f.setGravity(Gravity.CENTER);
            f.setTextColor(MainActivity.TXT);
            f.setBackground(a.rr(MainActivity.CARD2, 16));
            f.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
            b.addView(a.tv("Total for the day" + (h.unit.isEmpty() ? "" : " (" + h.unit + ")") + ", target " + num(h.targetOn(day)), 13, MainActivity.SUB, false), a.lp(-1, -2, 0, 0, 0, 8));
            LinearLayout line = a.hrow();
            TextView minus = a.button("-" + num(h.step), MainActivity.CARD2, MainActivity.TXT), plus = a.button("+" + num(h.step), MainActivity.CARD2, MainActivity.TXT);
            minus.setOnClickListener(v -> f.setText(String.valueOf(Math.max(0, parse(f) - h.step))));
            plus.setOnClickListener(v -> f.setText(String.valueOf(parse(f) + h.step)));
            line.addView(minus, new LinearLayout.LayoutParams(a.dp(86), -2));
            line.addView(f, a.wt(8, 0, 8, 0));
            line.addView(plus, new LinearLayout.LayoutParams(a.dp(86), -2));
            b.addView(line, a.lp(-1, -2, 0, 0, 0, 10));
            TextView save = a.button("Save", Ds.ORANGE, MainActivity.DARK);
            save.setOnClickListener(v -> { int val = parse(f); change(id, day, g -> g.setValue(day, val), val > 0); done.run(); });
            b.addView(save, a.lp(-1, -2, 0, 0, 0, 10));
        } else if (h.kind == Habit.QUIT) {
            TextView clean = a.button("Clean day", c == 0 ? Ds.ORANGE : a.alpha(c, 0x33), c == 0 ? MainActivity.DARK : c);
            clean.setOnClickListener(v -> { change(id, day, g -> g.clear(day), false); done.run(); });
            TextView slip = a.button("I slipped", a.alpha(Ds.DANGER, 0x33), Ds.DANGER);
            slip.setOnClickListener(v -> { change(id, day, g -> g.setSlip(day), true); done.run(); });
            LinearLayout line = a.hrow();
            line.addView(clean, a.wt(0, 0, 6, 0));
            line.addView(slip, a.wt(6, 0, 0, 0));
            b.addView(line, a.lp(-1, -2, 0, 0, 0, 10));
        } else {
            TextView ok = a.button("Done", Ds.ORANGE, MainActivity.DARK);
            ok.setOnClickListener(v -> { change(id, day, g -> g.setCheck(day, true), true); done.run(); });
            b.addView(ok, a.lp(-1, -2, 0, 0, 0, 10));
        }
        LinearLayout more = a.hrow();
        TextView skip = a.button("Skip this day", MainActivity.CARD2, MainActivity.TXT), clear = a.button("Clear", MainActivity.CARD2, MainActivity.TXT);
        skip.setOnClickListener(v -> { change(id, day, g -> g.setSkip(day), true); done.run(); });
        clear.setOnClickListener(v -> { change(id, day, g -> g.clear(day), false); done.run(); });
        more.addView(skip, a.wt(0, 0, 6, 0));
        if (h.kind != Habit.QUIT) more.addView(clear, a.wt(6, 0, 0, 0));
        b.addView(more);
        TextView hint = a.tv("A skipped day (sick, travelling) does not break your streak.", 12, MainActivity.SUB, false);
        hint.setPadding(a.dp(4), a.dp(10), 0, 0);
        b.addView(hint);
        d[0] = a.sheet(h.name + " · " + dayName(day, today), b);
        d[0].setOnDismissListener(x -> refreshHere());
        d[0].show();
    }

    static int parse(EditText f) {
        try { return Math.max(0, Integer.parseInt(f.getText().toString().trim())); } catch (NumberFormatException e) { return 0; }
    }

    // ====================== a habit's page ======================
    void showPage(int id) {
        Habit h = Habits.get(a, id);
        if (h == null) { Store.setNum(a, "tab", 0); Store.setNum(a, "goalsView", 1); a.showHome(); return; }
        pageId = id;
        a.screen = 7;
        a.root.removeAllViews();
        long today = today();
        if (month == null || monthId != id) { month = YearMonth.from(LocalDate.ofEpochDay(today)); monthId = id; }
        int c = col(h);
        LinearLayout page = a.col();
        page.addView(bar("Habit", () -> { Store.setNum(a, "tab", 0); Store.setNum(a, "goalsView", 1); a.showHome(); }, "pencil", "Edit", () -> editor.show(Habits.get(a, id), false)));
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout box = a.col();
        box.setPadding(a.dp(20), a.dp(6), a.dp(20), a.dp(28));

        // header
        LinearLayout head = a.hrow();
        head.addView(a.learn.tile(h.emoji, 28, 60), new LinearLayout.LayoutParams(a.dp(60), a.dp(60)));
        LinearLayout hn = a.col();
        hn.addView(a.tv(h.name, 22, MainActivity.TXT, true));
        String status = h.finished(today) ? "Finished" : h.upcoming(today) ? "Starts " + a.fmt(LocalDate.ofEpochDay(h.start)) : h.end > 0 ? "Day " + h.dayN(today) + " of " + h.length() : h.scheduleText();
        TextView chip = a.tv(status, 12, c, true);
        chip.setBackground(a.rr(a.alpha(c, 0x22), 10));
        chip.setPadding(a.dp(9), a.dp(3), a.dp(9), a.dp(3));
        hn.addView(chip, a.lp(-2, -2, 0, 6, 0, 0));
        head.addView(hn, a.wt(14, 0, 0, 0));
        box.addView(head, a.lp(-1, -2, 0, 4, 0, 14));
        if (h.end > 0) {
            MainActivity.BlockBar bb = new MainActivity.BlockBar(a);
            bb.set(Math.min(1f, h.dayN(today) / (float) h.length()), c);
            box.addView(bb, a.lp(-1, a.dp(10), 0, 0, 0, 14));
        }

        // stats
        LinearLayout st = a.hrow();
        int pc = h.percent(today);
        String[][] stats = {{String.valueOf(h.streak(today)), h.kind == Habit.QUIT ? "Days clean" : h.perWeek > 0 ? "Weeks in a row" : "Current streak"},
                {String.valueOf(h.best(today)), "Best streak"}, {pc < 0 ? "–" : pc + "%", "Last 30 days"}};
        for (int i = 0; i < 3; i++) {
            LinearLayout cell = a.col();
            cell.setBackground(a.rr(MainActivity.CARD, 18));
            cell.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
            cell.addView(a.tv(stats[i][0], 24, i == 0 ? c : MainActivity.TXT, true));
            TextView l = a.tv(stats[i][1], 11.5f, MainActivity.SUB, false);
            l.setSingleLine(true);
            l.setEllipsize(TextUtils.TruncateAt.END);
            cell.addView(l);
            st.addView(cell, a.wt(i == 0 ? 0 : 4, 0, i == 2 ? 0 : 4, 0));
        }
        box.addView(st, a.lp(-1, -2, 0, 0, 0, 12));

        // today's action + note
        LinearLayout acts = a.hrow();
        TextView main = a.button(mainLabel(h, today), Ds.ORANGE, MainActivity.DARK);
        main.setOnClickListener(v -> {
            if (h.upcoming(today)) { toast("This habit has not started yet"); return; }
            if (h.kind == Habit.PARTS) daySheet(id, today); else { tick(h, today, today); showPage(id); }
        });
        TextView note = a.button("Add note", MainActivity.CARD, MainActivity.TXT);
        note.setOnClickListener(v -> a.journal.newHabitNote(id));
        acts.addView(main, a.wt(0, 0, 6, 0));
        acts.addView(note, a.wt(6, 0, 0, 0));
        box.addView(acts, a.lp(-1, -2, 0, 0, 0, 12));

        if (h.archived || h.finished(today)) {
            LinearLayout life = a.hrow();
            if (h.archived) {
                TextView un = a.button("Bring it back", MainActivity.CARD, MainActivity.TXT);
                un.setOnClickListener(v -> { Habit f = Habits.get(a, id); if (f == null) return; f.archived = false; Habits.put(a, f); showPage(id); });
                life.addView(un, a.wt(0, 0, 6, 0));
            } else {
                TextView again = a.button("Start again", MainActivity.CARD, MainActivity.TXT);
                again.setOnClickListener(v -> a.confirm("Start " + h.name + " again?", "A new run starts today" + (h.end > 0 ? " for " + h.length() + " days" : "") + " with the same settings. This one stays in Finished with all its days.", "Start again", () -> {
                    Habit f = Habits.get(a, id);
                    if (f == null) return;
                    try {
                        Habit n = Habit.from(f.toJson());
                        n.id = 0; n.log.clear(); n.gone.clear(); n.archived = false;
                        n.created = 0; n.prevTarget = 0; n.targetFrom = 0;
                        for (Habit.Part p : n.parts) p.since = 0;
                        int len = f.length();
                        n.start = today;
                        n.end = len > 0 ? today + len - 1 : 0;
                        Habits.put(a, n);
                        Store.setNum(a, "goalsView", 1);
                        showPage(n.id);
                    } catch (Exception e) { toast("Could not start it again"); }
                }));
                life.addView(again, a.wt(0, 0, 6, 0));
            }
            TextView rm = a.button("Delete", a.alpha(Ds.DANGER, 0x22), Ds.DANGER);
            rm.setOnClickListener(v -> a.confirm("Delete this habit?", "\"" + h.name + "\" and all its days will be removed for good. Notes you wrote stay in the journal.", "Delete", () -> {
                Habits.delete(a, id);
                Store.setNum(a, "tab", 0);
                Store.setNum(a, "goalsView", 1);
                a.showHome();
            }));
            life.addView(rm, a.wt(6, 0, 0, 0));
            box.addView(life, a.lp(-1, -2, 0, 0, 0, 12));
        }

        // calendar
        box.addView(calendar(h, today), a.lp(-1, -2, 0, 0, 0, 12));

        // heatmap
        LinearLayout hc = a.col();
        hc.setBackground(a.rr(MainActivity.CARD, 22));
        hc.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(14));
        hc.addView(a.tv("Last 15 weeks", 14, MainActivity.SUB, true));
        Heat ht = new Heat(a);
        ht.h = h; ht.today = today; ht.ws = Habits.weekStart(a);
        hc.addView(ht, a.lp(-1, -2, 0, 12, 0, 0));
        box.addView(hc, a.lp(-1, -2, 0, 0, 0, 4));

        LinearLayout notes = a.col();
        a.journal.habitNotes(notes, id);
        box.addView(notes);
        sv.addView(box);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        a.root.addView(page, new FrameLayout.LayoutParams(-1, -1));
    }

    String mainLabel(Habit h, long today) {
        int s = h.state(today, today);
        switch (h.kind) {
            case Habit.QUIT: return s == Habit.SLIP ? "Undo the slip" : "I slipped";
            case Habit.PARTS: return "Tick parts";
            case Habit.NUMBER: return "Add " + num(h.step) + (h.unit.isEmpty() ? "" : " " + h.unit);
            default: return s == Habit.DONE ? "Done today · undo" : "Done today";
        }
    }

    /** A top bar with Back, a title and one round action. */
    View bar(String title, Runnable back, String icon, String desc, Runnable act) {
        LinearLayout bar = a.hrow();
        bar.setPadding(a.dp(14), a.dp(10), a.dp(16), a.dp(6));
        FrameLayout b = new FrameLayout(a);
        b.addView(Ic.view(a, "chevron_left", 26, MainActivity.TXT), new FrameLayout.LayoutParams(a.dp(26), a.dp(26), Gravity.CENTER));
        b.setContentDescription("Back");
        b.setOnClickListener(v -> back.run());
        bar.addView(b, new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
        TextView t = a.tv(title, 20, MainActivity.TXT, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (icon != null) {
            FrameLayout r = new FrameLayout(a);
            r.setBackground(a.rr(MainActivity.CARD, 22));
            r.addView(Ic.view(a, icon, 20, MainActivity.TXT), new FrameLayout.LayoutParams(a.dp(20), a.dp(20), Gravity.CENTER));
            r.setContentDescription(desc);
            r.setOnClickListener(v -> act.run());
            bar.addView(r, new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
        }
        return bar;
    }

    View calendar(Habit h, long today) {
        LinearLayout card = a.col();
        card.setBackground(a.rr(MainActivity.CARD, 22));
        card.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        YearMonth ym = month == null ? YearMonth.from(LocalDate.ofEpochDay(today)) : month;
        LinearLayout nav = a.hrow();
        TextView prev = a.tv("‹", 26, MainActivity.TXT, true), next = a.tv("›", 26, MainActivity.TXT, true);
        for (TextView t : new TextView[]{prev, next}) { t.setGravity(Gravity.CENTER); t.setBackground(a.rr(MainActivity.CARD2, 12)); }
        prev.setContentDescription("Previous month");
        next.setContentDescription("Next month");
        prev.setOnClickListener(v -> { month = ym.minusMonths(1); showPage(h.id); });
        next.setOnClickListener(v -> { month = ym.plusMonths(1); showPage(h.id); });
        TextView title = a.tv(ym.getMonth().getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + ym.getYear(), 16, MainActivity.TXT, true);
        title.setGravity(Gravity.CENTER);
        nav.addView(prev, new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
        nav.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        nav.addView(next, new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
        card.addView(nav, a.lp(-1, -2, 0, 0, 0, 8));
        int ws = Habits.weekStart(a);
        LinearLayout wk = a.hrow();
        for (int i = 0; i < 7; i++) {
            TextView t = a.tv(Habit.DAYS[(ws + i) % 7].substring(0, 1), 12, MainActivity.SUB, true);
            t.setGravity(Gravity.CENTER);
            wk.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        card.addView(wk, a.lp(-1, -2, 0, 0, 0, 4));
        LocalDate first = ym.atDay(1);
        int off = Math.floorMod(first.getDayOfWeek().getValue() - 1 - ws, 7), len = ym.lengthOfMonth();
        int c = col(h);
        LinearLayout line = null;
        for (int i = 0; i < ((off + len + 6) / 7) * 7; i++) {
            if (i % 7 == 0) { line = a.hrow(); card.addView(line, a.lp(-1, -2, 0, 0, 0, 4)); }
            int dn = i - off + 1;
            FrameLayout cell = new FrameLayout(a);
            if (dn >= 1 && dn <= len) {
                final long day = first.plusDays(dn - 1).toEpochDay();
                int s = h.state(day, today);
                TextView t = a.tv(String.valueOf(dn), 13, MainActivity.TXT, s == Habit.DONE || day == today);
                t.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                int tc = MainActivity.TXT;
                switch (s) {
                    case Habit.DONE: g.setColor(c); tc = Color.WHITE; break;
                    case Habit.PART: g.setColor(a.alpha(c, 0x55)); break;
                    case Habit.SLIP: g.setColor(Ds.DANGER); tc = Color.WHITE; break;
                    case Habit.SKIP: g.setColor(Ds.LINE); break;
                    case Habit.MISS: g.setColor(MainActivity.CARD2); tc = MainActivity.SUB; break;
                    default: tc = day > today || !h.inRange(day) ? MainActivity.SUB : MainActivity.TXT;
                }
                if (day == today) g.setStroke(a.dp(2), Ds.ORANGE);
                t.setTextColor(tc);
                t.setBackground(g);
                t.setContentDescription(dayName(day, today) + (s == Habit.DONE ? ", done" : s == Habit.MISS ? ", missed" : s == Habit.SKIP ? ", skipped" : s == Habit.SLIP ? ", slipped" : ""));
                t.setOnClickListener(v -> daySheet(h.id, day));
                cell.addView(t, new FrameLayout.LayoutParams(a.dp(38), a.dp(38), Gravity.CENTER));
            }
            line.addView(cell, new LinearLayout.LayoutParams(0, a.dp(38), 1f));
        }
        return card;
    }

    // ====================== tasks ======================
    void tasks(LinearLayout box, long today) {
        List<Task> all = Habits.tasks(a);
        List<Task> open = new ArrayList<>(), done = new ArrayList<>();
        int tomorrow = 0;
        for (Task t : all) {
            if (t.done) { if (Habits.dayOf(t.doneAt, Habits.rollHour(a)) == today) done.add(t); }
            else if (t.day <= today) open.add(t);
            else tomorrow++;
        }
        open.sort((x, y) -> Long.compare(x.day, y.day));
        LinearLayout head = a.hrow();
        TextView lab = a.label("Tasks");
        head.addView(lab, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView add = a.tv("+ Add", 14, Ds.ORANGE, true);
        add.setPadding(a.dp(8), a.dp(18), a.dp(4), a.dp(6));
        add.setContentDescription("Add a task");
        add.setOnClickListener(v -> addTaskSheet(today));
        head.addView(add);
        box.addView(head, a.lp(-1, -2, 0, 6, 0, 0));
        if (open.isEmpty() && done.isEmpty()) {
            TextView none = a.tv(tomorrow > 0 ? "Nothing for today. " + tomorrow + (tomorrow == 1 ? " task is" : " tasks are") + " planned for later." : "Nothing for today. Add a task, and what you don't finish comes with you to tomorrow.", 14, MainActivity.SUB, false);
            none.setPadding(a.dp(4), 0, a.dp(4), a.dp(8));
            box.addView(none);
        }
        for (Task t : open) box.addView(taskRow(t, today), a.lp(-1, -2, 0, 0, 0, 8));
        for (Task t : done) box.addView(taskRow(t, today), a.lp(-1, -2, 0, 0, 0, 8));
        if (tomorrow > 0 && (!open.isEmpty() || !done.isEmpty())) {
            TextView later = a.tv(tomorrow + (tomorrow == 1 ? " task" : " tasks") + " planned for later", 12.5f, MainActivity.SUB, false);
            later.setPadding(a.dp(6), a.dp(2), 0, 0);
            box.addView(later);
        }
    }

    View taskRow(Task t, long today) {
        LinearLayout r = a.hrow();
        r.setBackground(a.rr(MainActivity.CARD, 18));
        r.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        Ring box = new Ring(a);
        box.set(0, Ds.ORANGE, t.done, t.done ? 1 : 0, null);
        box.setContentDescription(t.done ? "Mark not done" : "Mark done");
        box.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            t.done = !t.done;
            t.doneAt = t.done ? System.currentTimeMillis() : 0;
            Habits.putTask(a, t);
            a.renderList();
        });
        r.addView(box, new LinearLayout.LayoutParams(a.dp(36), a.dp(36)));
        LinearLayout n = a.col();
        TextView tx = a.tv(t.text, 15, t.done ? MainActivity.SUB : MainActivity.TXT, false);
        if (t.done) tx.setPaintFlags(tx.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        n.addView(tx);
        int cr = t.carried(today);
        if (cr > 0) n.addView(a.tv(Task.carriedText(cr), 12, Ds.ORANGE, true));
        r.addView(n, a.wt(12, 0, 4, 0));
        r.setOnClickListener(v -> taskSheet(t.id));
        return r;
    }

    void taskSheet(int id) {
        Task t = null;
        for (Task x : Habits.tasks(a)) if (x.id == id) t = x;
        if (t == null) return;
        final Task task = t;
        long today = today();
        Dialog[] d = new Dialog[1];
        LinearLayout b = a.col();
        EditText tf = new EditText(a);
        tf.setText(task.text);
        tf.setTextColor(MainActivity.TXT);
        tf.setTextSize(15);
        tf.setBackground(a.rr(MainActivity.CARD2, 14));
        tf.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
        tf.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        b.addView(tf, a.lp(-1, -2, 0, 0, 0, 14));
        TextView saveText = a.button("Save text", Ds.ORANGE, MainActivity.DARK);
        saveText.setOnClickListener(v -> { String nt = tf.getText().toString().trim(); if (nt.isEmpty()) { toast("A task needs some text"); return; } task.text = nt; Habits.putTask(a, task); d[0].dismiss(); a.renderList(); });
        b.addView(saveText, a.lp(-1, -2, 0, 0, 0, 8));
        if (task.day != today) b.addView(opt("Do it today", () -> { task.day = today; Habits.putTask(a, task); d[0].dismiss(); a.renderList(); }), a.lp(-1, -2, 0, 0, 0, 8));
        if (task.day != today + 1) b.addView(opt("Move to tomorrow", () -> { task.day = today + 1; Habits.putTask(a, task); d[0].dismiss(); a.renderList(); }), a.lp(-1, -2, 0, 0, 0, 8));
        TextView del = a.button("Delete", a.alpha(Ds.DANGER, 0x22), Ds.DANGER);
        del.setOnClickListener(v -> a.confirm("Delete this task?", "\"" + task.text + "\" will be removed.", "Delete", () -> { Habits.deleteTask(a, task.id); d[0].dismiss(); a.renderList(); }));
        b.addView(del);
        d[0] = a.sheet("Task", b);
        d[0].show();
    }

    View opt(String s, Runnable go) {
        TextView t = a.button(s, MainActivity.CARD2, MainActivity.TXT);
        t.setOnClickListener(v -> go.run());
        return t;
    }

    /** New tasks: one per line. */
    void addTaskSheet(long today) {
        Dialog[] d = new Dialog[1];
        int[] when = {0};
        LinearLayout b = a.col();
        EditText f = new EditText(a);
        f.setHint("What needs doing? One task per line");
        f.setMinLines(2);
        f.setMaxLines(6);
        f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        f.setTextColor(MainActivity.TXT);
        f.setHintTextColor(MainActivity.SUB);
        f.setTextSize(16);
        f.setGravity(Gravity.TOP);
        f.setBackground(a.rr(MainActivity.CARD2, 16));
        f.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        b.addView(f, a.lp(-1, -2, 0, 0, 0, 12));
        b.addView(a.chips(new String[]{"Today", "Tomorrow"}, 0, i -> when[0] = i), a.lp(-1, -2, 0, 0, 0, 14));
        TextView save = a.button("Add", Ds.ORANGE, MainActivity.DARK);
        save.setOnClickListener(v -> {
            int n = 0;
            for (String line : f.getText().toString().split("\n")) if (!line.trim().isEmpty()) { Habits.addTask(a, line, today + when[0]); n++; }
            if (n == 0) { toast("Write what needs doing"); return; }
            d[0].dismiss();
            Store.setNum(a, "tab", 0);
            Store.setNum(a, "goalsView", 1);
            a.renderList();
        });
        b.addView(save);
        d[0] = a.sheet("Add a task", b);
        d[0].show();
        f.requestFocus();
    }

    // ====================== insights ======================
    /** A tappable Habits card for the Insights tab. */
    void insightsCard(LinearLayout box) {
        List<Habit> hs = Habits.active(a);
        if (hs.isEmpty()) return;
        long today = today();
        int due = 0, done = 0, bestNow = 0;
        String bestName = "";
        for (Habit h : hs) {
            if (h.inRange(today) && h.scheduled(today)) { due++; if (h.state(today, today) == Habit.DONE) done++; }
            int s = h.streak(today);
            if (s > bestNow) { bestNow = s; bestName = h.name; }
        }
        LinearLayout card = a.col();
        card.setBackground(a.rr(MainActivity.CARD, 24));
        card.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(16));
        card.addView(a.tv("Habits, last 14 days", 14, MainActivity.SUB, true));
        LinearLayout big = a.hrow();
        big.setGravity(Gravity.BOTTOM);
        big.addView(new PixelText(a, done + "/" + due, a.dp(6), Ds.ORANGE));
        big.addView(a.tv("done today", 14, MainActivity.SUB, false), a.lp(-2, -2, 12, 0, 0, 2));
        card.addView(big, a.lp(-2, -2, 0, 12, 0, 12));
        int[] per = new int[14];
        for (int i = 0; i < 14; i++) { long d = today - 13 + i; for (Habit h : hs) if (h.state(d, today) == Habit.DONE) per[i]++; }
        MainActivity.BlockChart ch = new MainActivity.BlockChart(a);
        ch.set(per, Ds.ORANGE);
        card.addView(ch, new LinearLayout.LayoutParams(-1, a.dp(72)));
        if (bestNow > 1) {
            TextView t = a.tv("Longest running: " + bestName + ", " + bestNow + " days", 13, MainActivity.SUB, false);
            t.setPadding(0, a.dp(10), 0, 0);
            card.addView(t);
        }
        box.addView(a.learn.tappable(card, () -> { Store.setNum(a, "goalsView", 1); a.learn.goTab(0, null); }), a.lp(-1, -2, 0, 0, 0, 10));
    }
}
