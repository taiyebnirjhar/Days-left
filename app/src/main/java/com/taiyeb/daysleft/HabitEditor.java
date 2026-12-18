package com.taiyeb.daysleft;

import android.app.Dialog;
import android.app.TimePickerDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;

/** The habit editor: one screen, a few things always visible (name, how it is tracked, the days), the rest under their own headings. */
final class HabitEditor {
    final MainActivity a;
    final HabitUi ui;
    Habit cur;
    boolean isNew;

    static final String[] EMOJI = {"✅", "🕌", "👟", "🚭", "📚", "💧", "🌅", "💪", "🧘", "🥗", "😴", "✍️", "💰", "🎸", "🧹", "💊"};
    static final String[] KINDS = {"Done", "Checklist", "Number", "Quit"};
    static final int[] LEN = {0, 7, 21, 30, 66, 100};

    HabitEditor(MainActivity a, HabitUi ui) { this.a = a; this.ui = ui; }

    /** Back from the editor: a new habit returns to the list, an existing one to its page. */
    java.util.function.BooleanSupplier dirty;

    static String json(Habit h) { try { return h.toJson().toString(); } catch (Exception e) { return ""; } }

    /** Back asks first when something was changed; the way out itself is leave(). */
    void back() {
        if (dirty != null && dirty.getAsBoolean()) a.confirm("Discard your changes?", "What you changed on this screen has not been saved.", "Discard", this::leave);
        else leave();
    }

    void leave() {
        dirty = null;
        if (isNew || cur == null || Habits.get(a, cur.id) == null) { Store.setNum(a, "tab", 0); Store.setNum(a, "goalsView", 1); a.showHome(); }
        else ui.showPage(cur.id);
    }

    void show(Habit h, boolean fresh) {
        cur = h;
        isNew = fresh;
        final String snap = json(h), name0 = h.name, emoji0 = h.emoji;
        final int target0 = h.target;
        final java.util.List<Habit.Part> parts0 = new java.util.ArrayList<>();
        for (Habit.Part p0 : h.parts) { Habit.Part q = new Habit.Part(p0.name, p0.min); q.id = p0.id; q.since = p0.since; parts0.add(q); }
        a.screen = 8;
        a.root.removeAllViews();
        LinearLayout page = a.col();
        page.addView(ui.bar(fresh ? "New habit" : "Edit habit", this::back, null, null, null));
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout c = a.col();
        c.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(24));

        // name + emoji
        LinearLayout nameRow = a.hrow();
        EditText em = new EditText(a);
        em.setText(h.emoji);
        em.setTextSize(26);
        em.setGravity(Gravity.CENTER);
        em.setTextColor(MainActivity.TXT);
        em.setBackground(a.rr(MainActivity.CARD, 18));
        em.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        em.setContentDescription("Emoji");
        nameRow.addView(em, a.lp(a.dp(64), a.dp(58), 0, 0, 10, 0));
        EditText name = new EditText(a);
        name.setHint("Name (e.g. Study)");
        name.setText(h.name);
        name.setTextColor(MainActivity.TXT);
        name.setHintTextColor(MainActivity.SUB);
        name.setTextSize(17);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setBackground(a.rr(MainActivity.CARD, 18));
        name.setPadding(a.dp(16), 0, a.dp(16), 0);
        name.setContentDescription("Habit name");
        nameRow.addView(name, new LinearLayout.LayoutParams(0, a.dp(58), 1f));
        c.addView(nameRow);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = a.hrow();
        for (String e : EMOJI) {
            TextView t = a.tv(e, 22, MainActivity.TXT, false);
            t.setGravity(Gravity.CENTER);
            t.setBackground(a.rr(MainActivity.CARD, 14));
            t.setOnClickListener(v -> em.setText(e));
            chipRow.addView(t, a.lp(a.dp(46), a.dp(46), 0, 0, 8, 0));
        }
        hs.addView(chipRow);
        c.addView(hs, a.lp(-1, -2, 0, 10, 0, 4));

        // how it is tracked
        c.addView(a.label("How do you track it?"));
        LinearLayout kindBox = a.col();
        if (fresh) {
            c.addView(a.chips(KINDS, h.kind, i -> { h.kind = i; if (i == Habit.PARTS && h.parts.isEmpty()) h.parts.add(new Habit.Part("Part 1", -1)); paintKind(kindBox); }));
        } else {
            TextView fixed = a.tv(KINDS[h.kind] + ". The way a habit is tracked is set when it is created.", 13, MainActivity.SUB, false);
            fixed.setPadding(a.dp(4), 0, 0, a.dp(2));
            c.addView(fixed);
        }
        c.addView(kindBox, a.lp(-1, -2, 0, 10, 0, 0));
        paintKind(kindBox);

        // schedule
        LinearLayout schedBox = a.col();
        c.addView(a.label("When"));
        c.addView(schedBox);
        paintSchedule(schedBox);

        // length
        LinearLayout lenBox = a.col();
        c.addView(lenBox, a.lp(-1, -2, 0, 10, 0, 0));
        paintLength(lenBox);

        // reminders
        c.addView(a.label("Reminders"));
        LinearLayout remBox = a.col();
        c.addView(remBox);
        paintReminders(remBox);

        // link
        c.addView(a.label("Connect"));
        TextView linkVal = a.tv(linkName(h), 15, Ds.ORANGE, true);
        c.addView(a.row("For a countdown", "Shows on that countdown's card", linkVal, v -> pickCountdown(linkVal)), a.lp(-1, -2, 0, 0, 0, 10));
        c.addView(a.switchRow("Keep it private", "Notifications say just \"Reminder\" and hide the name on the lock screen", h.priv, v -> h.priv = v), a.lp(-1, -2, 0, 0, 0, 10));

        // colour
        LinearLayout dots = a.hrow();
        dots.setBackground(a.rr(MainActivity.CARD, 18));
        dots.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(14));
        dots.addView(a.tv("Colour", 16, MainActivity.TXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        Runnable[] redraw = new Runnable[1];
        redraw[0] = () -> {
            while (dots.getChildCount() > 1) dots.removeViewAt(1);
            for (int i = 0; i < MainActivity.ACC.length; i++) {
                final int idx = i;
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(MainActivity.ACC[i]);
                if (h.color % MainActivity.ACC.length == i) g.setStroke(a.dp(3), Color.WHITE);
                View dv = new View(a);
                dv.setBackground(g);
                dv.setContentDescription("Colour " + (i + 1));
                dv.setOnClickListener(v -> { h.color = idx; redraw[0].run(); });
                dots.addView(dv, a.lp(a.dp(28), a.dp(28), 7, 0, 0, 0));
            }
        };
        redraw[0].run();
        c.addView(dots, a.lp(-1, -2, 0, 0, 0, 10));
        if (!fresh) c.addView(a.switchRow("Archived", "Hide it from the list and stop its reminders. Nothing is deleted", h.archived, v -> h.archived = v), a.lp(-1, -2, 0, 0, 0, 10));
        sv.addView(c);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bottom = a.hrow();
        bottom.setBackgroundColor(MainActivity.BG);
        bottom.setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(14));
        if (!fresh) {
            TextView del = a.button("Delete", a.alpha(Ds.DANGER, 0x22), Ds.DANGER);
            del.setOnClickListener(v -> a.confirm("Delete this habit?", "\"" + h.name + "\" and all its days will be removed for good. Notes you wrote stay in the journal.", "Delete", () -> {
                Habits.delete(a, h.id);
                Store.setNum(a, "tab", 0);
                Store.setNum(a, "goalsView", 1);
                a.showHome();
            }));
            bottom.addView(del, new LinearLayout.LayoutParams(0, -2, 1f));
            bottom.addView(new View(a), new LinearLayout.LayoutParams(a.dp(10), 1));
        }
        TextView save = a.button(fresh ? "Create habit" : "Save changes", Ds.ORANGE, MainActivity.DARK);
        save.setOnClickListener(v -> {
            h.name = name.getText().toString().trim();
            if (h.name.isEmpty()) h.name = "Habit";
            String e = em.getText().toString().trim();
            h.emoji = e.isEmpty() ? "✅" : e;
            if (h.kind == Habit.PARTS) {
                h.parts.removeIf(p -> p.name.trim().isEmpty() && p.min < 0);
                if (h.parts.isEmpty()) { Toast.makeText(a, "Add at least one part", Toast.LENGTH_SHORT).show(); return; }
                for (int i = 0; i < h.parts.size(); i++) if (h.parts.get(i).name.trim().isEmpty()) h.parts.get(i).name = "Part " + (i + 1);
            }
            if (h.perWeek > 0) h.days = 127;
            if (h.days == 0 && h.perWeek == 0 && h.kind != Habit.QUIT) { Toast.makeText(a, "Pick at least one day", Toast.LENGTH_SHORT).show(); return; }
            if (h.end > 0 && h.end < h.start) h.end = h.start;
            if (h.kind != Habit.PARTS) h.parts.clear();
            Collections.sort(h.remindMins);
            if (h.kind == Habit.PARTS) { if (!fresh) h.retire(parts0, Habits.today(a)); h.settleParts(Habits.today(a), fresh); }
            if (!fresh && h.kind == Habit.NUMBER && h.target != target0) { if (h.targetFrom != Habits.today(a)) h.prevTarget = target0; h.targetFrom = Habits.today(a); }   // earlier days keep the target they were judged by
            dirty = null;
            Habits.put(a, h);
            if (h.remind && !h.reminders().isEmpty()) { Perms.afterReminderSaved(a); a.sync(); }
            if (fresh) { Store.setNum(a, "tab", 0); Store.setNum(a, "goalsView", 1); a.showHome(); }
            else ui.showPage(h.id);
        });
        bottom.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
        dirty = () -> !json(h).equals(snap) || !name.getText().toString().trim().equals(name0.trim()) || !em.getText().toString().trim().equals(emoji0.trim());
        page.addView(bottom);
        a.root.addView(page, new FrameLayout.LayoutParams(-1, -1));
    }

    // ---------- kind specific ----------
    void paintKind(LinearLayout box) {
        box.removeAllViews();
        Habit h = cur;
        if (h.kind == Habit.PARTS) {
            box.addView(a.tv("The day is done when every part is ticked. Give a part a time to get a reminder for it.", 13, MainActivity.SUB, false), a.lp(-1, -2, 4, 0, 0, 8));
            LinearLayout list = a.col();
            box.addView(list);
            Runnable[] paint = new Runnable[1];
            paint[0] = () -> {
                list.removeAllViews();
                for (int i = 0; i < h.parts.size(); i++) {
                    final int idx = i;
                    Habit.Part p = h.parts.get(i);
                    LinearLayout r = a.hrow();
                    r.setBackground(a.rr(MainActivity.CARD, 18));
                    r.setPadding(a.dp(12), a.dp(6), a.dp(8), a.dp(6));
                    EditText f = new EditText(a);
                    f.setText(p.name);
                    f.setHint("Part " + (i + 1));
                    f.setSingleLine(true);
                    f.setTextSize(16);
                    f.setTextColor(MainActivity.TXT);
                    f.setHintTextColor(MainActivity.SUB);
                    f.setBackground(null);
                    f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                    f.addTextChangedListener(new android.text.TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
                        @Override public void onTextChanged(CharSequence s, int x, int y, int z) { p.name = s.toString(); }
                        @Override public void afterTextChanged(android.text.Editable s) {}
                    });
                    r.addView(f, new LinearLayout.LayoutParams(0, a.dp(44), 1f));
                    TextView tm = a.tv(p.min >= 0 ? Habit.clock(p.min) : "No time", 14, p.min >= 0 ? Ds.ORANGE : MainActivity.SUB, true);
                    tm.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
                    tm.setContentDescription("Time of " + (p.name.isEmpty() ? "part " + (i + 1) : p.name));
                    tm.setOnClickListener(v -> pickTime(p.min < 0 ? 12 * 60 : p.min, true, m -> { p.min = m; if (m >= 0) h.remind = true; paint[0].run(); }));
                    r.addView(tm);
                    TextView x = a.tv("✕", 16, MainActivity.SUB, true);
                    x.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
                    x.setContentDescription("Remove part");
                    x.setOnClickListener(v -> { if (h.parts.size() > 1) { h.parts.remove(idx); paint[0].run(); } else Toast.makeText(a, "A checklist needs at least one part", Toast.LENGTH_SHORT).show(); });
                    r.addView(x);
                    list.addView(r, a.lp(-1, -2, 0, 0, 0, 6));
                }
            };
            paint[0].run();
            TextView add = a.button("+ Add a part", MainActivity.CARD2, Ds.ORANGE);
            add.setOnClickListener(v -> { if (h.parts.size() >= 20) return; h.parts.add(new Habit.Part("", -1)); paint[0].run(); });
            box.addView(add, a.lp(-1, -2, 0, 4, 0, 0));
        } else if (h.kind == Habit.NUMBER) {
            box.addView(a.stepper("Target per day", "Done when you reach it", h.target, 1, 100000, 1, h.unit.isEmpty() ? "" : " " + h.unit, x -> h.target = x), a.lp(-1, -2, 0, 0, 0, 8));
            box.addView(a.stepper("One tap adds", "The + button on the list", h.step, 1, 10000, 1, "", x -> h.step = x), a.lp(-1, -2, 0, 0, 0, 8));
            EditText u = new EditText(a);
            u.setHint("Unit (steps, glasses, pages)");
            u.setText(h.unit);
            u.setSingleLine(true);
            u.setTextColor(MainActivity.TXT);
            u.setHintTextColor(MainActivity.SUB);
            u.setTextSize(16);
            u.setBackground(a.rr(MainActivity.CARD, 18));
            u.setPadding(a.dp(16), 0, a.dp(16), 0);
            u.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
                @Override public void onTextChanged(CharSequence s, int x, int y, int z) { h.unit = s.toString().trim(); }
                @Override public void afterTextChanged(android.text.Editable s) {}
            });
            box.addView(u, new LinearLayout.LayoutParams(-1, a.dp(52)));
        } else if (h.kind == Habit.QUIT) {
            box.addView(a.tv("Every day counts as clean. Tap \"I slipped\" on the day it happens: the streak restarts, your best is kept.", 13, MainActivity.SUB, false), a.lp(-1, -2, 4, 0, 0, 0));
        } else {
            box.addView(a.tv("One tick a day.", 13, MainActivity.SUB, false), a.lp(-1, -2, 4, 0, 0, 0));
        }
    }

    // ---------- schedule ----------
    void paintSchedule(LinearLayout box) {
        box.removeAllViews();
        Habit h = cur;
        if (h.kind == Habit.QUIT) {
            box.addView(a.row("Every day", "A quit habit counts every day", null, null), a.lp(-1, -2, 0, 0, 0, 10));
        } else {
            int mode = h.perWeek > 0 ? 2 : h.days == 127 ? 0 : 1;
            box.addView(a.chips(new String[]{"Every day", "Pick days", "Times a week"}, mode, i -> {
                if (i == 0) { h.days = 127; h.perWeek = 0; }
                else if (i == 1) { h.perWeek = 0; if (h.days == 127) h.days = 31; }   // Mon-Fri to start from
                else { h.perWeek = Math.max(1, h.perWeek == 0 ? 3 : h.perWeek); }
                paintSchedule(box);
            }), a.lp(-1, -2, 0, 0, 0, 10));
            if (mode == 1) {
                LinearLayout line = a.hrow();
                for (int i = 0; i < 7; i++) {
                    final int bit = i;
                    boolean on = (h.days >> i & 1) != 0;
                    TextView t = a.tv(Habit.DAYS[i].substring(0, 1), 14, on ? Color.WHITE : MainActivity.SUB, true);
                    t.setGravity(Gravity.CENTER);
                    GradientDrawable g = new GradientDrawable();
                    g.setShape(GradientDrawable.OVAL);
                    g.setColor(on ? Ds.ORANGE : MainActivity.CARD);
                    t.setBackground(g);
                    t.setContentDescription(Habit.DAYS[i]);
                    t.setOnClickListener(v -> { h.days ^= 1 << bit; paintSchedule(box); });
                    line.addView(t, a.lp(0, a.dp(40), i == 0 ? 0 : 3, 0, i == 6 ? 0 : 3, 0));
                    ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
                }
                box.addView(line, a.lp(-1, -2, 0, 0, 0, 10));
            } else if (mode == 2) {
                box.addView(a.stepper("Times a week", "Any days. A week counts when you reach it", h.perWeek, 1, 7, 1, "×", x -> h.perWeek = x), a.lp(-1, -2, 0, 0, 0, 10));
            }
        }
        TextView sv = a.tv(a.fmt(LocalDate.ofEpochDay(h.start)), 15, Ds.ORANGE, true);
        box.addView(a.row("Starts", "The first day it counts", sv, v -> a.pickDate(h.start, "Starts", x -> { h.start = x; if (h.end > 0 && h.end < x) h.end = x; paintSchedule(box); })), a.lp(-1, -2, 0, 0, 0, 0));
    }

    void paintLength(LinearLayout box) {
        box.removeAllViews();
        Habit h = cur;
        int len = h.end > 0 ? h.length() : 0, sel = 0;
        for (int i = 0; i < LEN.length; i++) if (LEN[i] == len) sel = i;
        boolean custom = len > 0 && sel == 0;
        String[] names = {"Ongoing", "7 days", "21 days", "30 days", "66 days", "100 days"};
        box.addView(a.tv("How long?", 16, MainActivity.TXT, false), a.lp(-1, -2, 4, 0, 0, 6));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = a.hrow();
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean on = !custom && i == sel;
            TextView t = a.tv(names[i], 14, on ? Ds.ORANGE : MainActivity.SUB, true);
            t.setGravity(Gravity.CENTER);
            t.setBackground(a.rr(on ? a.alpha(Ds.ORANGE, 0x33) : MainActivity.CARD2, 14));
            t.setPadding(a.dp(14), a.dp(11), a.dp(14), a.dp(11));
            t.setOnClickListener(v -> { h.end = LEN[idx] == 0 ? 0 : h.start + LEN[idx] - 1; paintLength(box); });
            row.addView(t, a.lp(-2, -2, 0, 0, 8, 0));
        }
        hs.addView(row);
        box.addView(hs);
        if (h.end > 0) {
            TextView ev = a.tv(a.fmt(LocalDate.ofEpochDay(h.end)), 15, Ds.ORANGE, true);
            box.addView(a.row("Ends", h.length() + (h.length() == 1 ? " day" : " days") + " in all", ev, v -> a.pickDate(h.end, "Ends", x -> { h.end = Math.max(h.start, x); paintLength(box); })), a.lp(-1, -2, 0, 10, 0, 0));
        }
    }

    // ---------- reminders ----------
    void paintReminders(LinearLayout box) {
        box.removeAllViews();
        Habit h = cur;
        LinearLayout[] times = {a.col()};
        box.addView(a.switchRow("Remind me", h.kind == Habit.PARTS ? "At the time of each part" : "At the times below, only if it is not done yet", h.remind, v -> {
            h.remind = v;
            if (v && h.kind != Habit.PARTS && h.remindMins.isEmpty()) h.remindMins.add(19 * 60);
            paintReminders(box);
        }), a.lp(-1, -2, 0, 0, 0, 8));
        if (!h.remind) return;
        if (h.kind == Habit.PARTS) {
            boolean any = false;
            for (Habit.Part p : h.parts) if (p.min >= 0) any = true;
            if (!any) box.addView(a.tv("Give a part a time above and it will remind you.", 13, MainActivity.SUB, false), a.lp(-1, -2, 4, 0, 0, 0));
            return;
        }
        for (int i = 0; i < h.remindMins.size(); i++) {
            final int idx = i;
            TextView tv = a.tv(Habit.clock(h.remindMins.get(i)), 16, Ds.ORANGE, true);
            LinearLayout r = a.row("Reminder " + (i + 1), null, tv, v -> pickTime(h.remindMins.get(idx), false, m -> { h.remindMins.set(idx, m); paintReminders(box); }));
            TextView x = a.tv("✕", 16, MainActivity.SUB, true);
            x.setPadding(a.dp(12), a.dp(4), 0, a.dp(4));
            x.setContentDescription("Remove reminder");
            x.setOnClickListener(v -> { h.remindMins.remove(idx); if (h.remindMins.isEmpty()) h.remind = false; paintReminders(box); });
            r.addView(x);
            box.addView(r, a.lp(-1, -2, 0, 0, 0, 6));
        }
        if (h.remindMins.size() < 10) {
            TextView add = a.button("+ Add a time", MainActivity.CARD2, Ds.ORANGE);
            add.setOnClickListener(v -> pickTime(h.remindMins.isEmpty() ? 19 * 60 : (h.remindMins.get(h.remindMins.size() - 1) + 60) % 1440, false, m -> { if (h.remindMins.contains(m % 1440)) { Toast.makeText(a, "You already have a reminder at that time", Toast.LENGTH_SHORT).show(); return; } h.remindMins.add(m % 1440); paintReminders(box); }));
            box.addView(add, a.lp(-1, -2, 0, 2, 0, 0));
        }
    }

    interface Mins { void got(int m); }

    void pickTime(int min, boolean allowNone, Mins cb) {
        TimePickerDialog d = new TimePickerDialog(a, (pk, hh, mm) -> cb.got(hh * 60 + mm), Math.max(0, min) / 60, Math.max(0, min) % 60, false);
        if (allowNone) d.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "No time", (x, w) -> cb.got(-1));
        d.show();
    }

    // ---------- link to a countdown ----------
    String linkName(Habit h) {
        if (h.cd == 0) return "None";
        for (Cd c : Store.load(a)) if (c.id == h.cd) return c.label;
        return "None";
    }

    void pickCountdown(TextView val) {
        List<Cd> l = Store.load(a);
        Dialog[] d = new Dialog[1];
        LinearLayout b = a.col();
        TextView none = a.button("None", cur.cd == 0 ? a.alpha(Ds.ORANGE, 0x33) : MainActivity.CARD2, cur.cd == 0 ? Ds.ORANGE : MainActivity.TXT);
        none.setOnClickListener(v -> { cur.cd = 0; val.setText("None"); d[0].dismiss(); });
        b.addView(none, a.lp(-1, -2, 0, 0, 0, 8));
        for (Cd c : l) {
            TextView t = a.button(c.emoji + "  " + c.label, cur.cd == c.id ? a.alpha(Ds.ORANGE, 0x33) : MainActivity.CARD2, cur.cd == c.id ? Ds.ORANGE : MainActivity.TXT);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setOnClickListener(v -> { cur.cd = c.id; val.setText(c.label); d[0].dismiss(); });
            b.addView(t, a.lp(-1, -2, 0, 0, 0, 8));
        }
        if (l.isEmpty()) b.addView(a.tv("No countdowns yet. Add one in the Countdowns view first.", 14, MainActivity.SUB, false));
        ScrollView sv = new ScrollView(a);
        sv.addView(b);
        d[0] = a.sheet("For which countdown?", sv);
        d[0].show();
    }
}
