package com.taiyeb.daysleft;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.time.*;
import java.time.format.TextStyle;
import java.util.*;

/** The Journal tab (search, labels, streak, calendar, on this day), the entry editor and the Add-sheet rows. */
final class JournalUi {
    final MainActivity a;

    // state of the tab (kept while the app runs)
    String q = "", label = "";
    boolean pinnedOnly;
    int mode;                  // 0 list, 1 calendar
    YearMonth month = YearMonth.now();
    LocalDate dayFilter;

    // state of the editor
    Entry cur;
    boolean editing;
    EditText titleF, bodyF;
    LinearLayout labelBox, quoteBox, remindBox;
    TextView countF;
    View pinBtn;
    Runnable backTo;   // where Back / Delete return to when the editor was opened from a plan
    LinearLayout imgBox;
    final Runnable saver = this::saveNow;

    JournalUi(MainActivity a) { this.a = a; }

    // ====================== lock ======================
    boolean unlocked, authing;
    long stoppedAt;
    static final long GRACE_MS = 120_000L;   // leaving the app for less than this does not lock it again

    boolean lockOn() { return Store.flag(a, "jLock", false); }

    boolean locked() { return lockOn() && !unlocked; }

    /** The phone has a PIN, pattern, password or fingerprint set. */
    boolean canLock() {
        android.app.KeyguardManager km = a.getSystemService(android.app.KeyguardManager.class);
        return km != null && km.isDeviceSecure();
    }

    /** Settings switch. Turning it on needs a screen lock on the phone (the phone's own unlock does the asking). */
    boolean setLock(boolean on) {
        if (on && !canLock()) {
            Toast.makeText(a, "Set a screen lock (PIN, pattern or fingerprint) in the phone's settings first", Toast.LENGTH_LONG).show();
            return false;
        }
        Store.setFlag(a, "jLock", on);
        unlocked = on;   // you are the one who just turned it on
        return true;
    }

    void unlock() {
        android.app.KeyguardManager km = a.getSystemService(android.app.KeyguardManager.class);
        Intent i = km == null || !km.isDeviceSecure() ? null : km.createConfirmDeviceCredentialIntent("Journal", "Unlock your journal");
        if (i == null) { Toast.makeText(a, "The phone has no screen lock any more. Turn the journal lock off in Settings.", Toast.LENGTH_LONG).show(); return; }
        authing = true;
        try { a.startActivityForResult(i, 78); } catch (Exception e) { authing = false; Toast.makeText(a, "Can't ask for the phone's unlock", Toast.LENGTH_SHORT).show(); }
    }

    void unlockResult(boolean ok) {
        authing = false;
        if (ok) unlocked = true;
        if (a.screen == 0) a.renderList();
    }

    void onStop() { if (!authing) stoppedAt = System.currentTimeMillis(); }

    /** Back in the app: after a long absence the lock is back, and an open entry is saved and closed. */
    void onStart() {
        if (authing || !lockOn()) return;
        if (stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > GRACE_MS) unlocked = false;
        if (locked() && a.screen == 6) { saveNow(); editing = false; cur = null; backTo = null; Store.setNum(a, "tab", 4); a.showHome(); }
        else if (locked() && a.screen == 0 && a.tab() == 4) a.renderList();
    }

    void lockScreen(LinearLayout box) {
        LinearLayout e = a.col();
        e.setTag("empty");
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.addView(a.emptyMark());
        TextView t = a.tv("Your journal is locked", 22, MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, a.dp(18), 0, a.dp(6));
        e.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = a.tv("Use your phone's fingerprint, face or PIN to open it.", 15, MainActivity.SUB, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(a.dp(16), 0, a.dp(16), a.dp(18));
        e.addView(s, new LinearLayout.LayoutParams(-1, -2));
        TextView u = a.button("Unlock", Ds.ORANGE, Ds.INK);
        u.setOnClickListener(v -> unlock());
        e.addView(u, new LinearLayout.LayoutParams(-2, -2));
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
    }

    // ====================== export ======================
    /** Settings: pick where to save the Markdown file (the phone's own file picker, nothing is uploaded). */
    void export() {
        if (locked()) { Toast.makeText(a, "Unlock the journal first", Toast.LENGTH_SHORT).show(); return; }
        if (Journal.all(a).isEmpty()) { Toast.makeText(a, "Nothing to export yet", Toast.LENGTH_SHORT).show(); return; }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE, "Lockin-journal.md");
        try { a.startActivityForResult(i, 79); } catch (Exception e) { Toast.makeText(a, "No file picker found", Toast.LENGTH_SHORT).show(); }
    }

    void exportTo(android.net.Uri u) {
        String md = Journal.toMarkdown(Journal.all(a), id -> { Item it = Learn.item(a, id); return it == null ? null : it.title; });
        try (java.io.OutputStream o = a.getContentResolver().openOutputStream(u)) {
            o.write(md.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Toast.makeText(a, "Journal saved (" + Journal.all(a).size() + " entries)", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(a, "Couldn't save the file", Toast.LENGTH_LONG).show();
        }
    }

    LocalDate today() { return LocalDate.now(); }

    // ====================== the tab ======================
    void tab(LinearLayout box) {
        if (locked()) { lockScreen(box); return; }
        List<Entry> all = Journal.all(a);
        if (all.isEmpty()) { empty(box); return; }
        LinearLayout srow = a.hrow();
        EditText search = new EditText(a);
        search.setHint("Search your journal");
        search.setSingleLine(true);
        search.setText(q);
        search.setTextColor(MainActivity.TXT);
        search.setHintTextColor(MainActivity.SUB);
        search.setTextSize(15);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(a.rr(MainActivity.CARD, 24));
        search.setPadding(a.dp(18), 0, a.dp(18), 0);
        srow.addView(search, new LinearLayout.LayoutParams(0, a.dp(48), 1f));
        LinearLayout viewBtn = new LinearLayout(a);
        viewBtn.setGravity(Gravity.CENTER);
        viewBtn.setBackground(a.rr(MainActivity.CARD, 24));
        srow.addView(viewBtn, a.lp(a.dp(48), a.dp(48), 8, 0, 0, 0));
        box.addView(srow, a.lp(-1, -2, 0, 0, 0, 10));

        LinearLayout results = a.col();
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> fillResults(results, Journal.all(a));

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = a.hrow();
        hs.addView(chips);
        Runnable[] chipsFill = new Runnable[1];
        chipsFill[0] = () -> {
            chips.removeAllViews();
            List<Entry> now = Journal.all(a);
            boolean none = label.isEmpty() && !pinnedOnly;
            chips.addView(chip("All", none, () -> { label = ""; pinnedOnly = false; chipsFill[0].run(); fill[0].run(); }), a.lp(-2, -2, 0, 0, 8, 0));
            chips.addView(chip("Pinned", pinnedOnly, () -> { pinnedOnly = !pinnedOnly; if (pinnedOnly) label = ""; chipsFill[0].run(); fill[0].run(); }), a.lp(-2, -2, 0, 0, 8, 0));
            for (String l : Journal.labelsOf(now))
                chips.addView(chip("#" + l, l.equalsIgnoreCase(label), () -> { label = l.equalsIgnoreCase(label) ? "" : l; pinnedOnly = false; chipsFill[0].run(); fill[0].run(); }), a.lp(-2, -2, 0, 0, 8, 0));
        };
        chipsFill[0].run();
        box.addView(hs, a.lp(-1, -2, 0, 0, 0, 12));

        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            viewBtn.removeAllViews(); viewBtn.addView(Ic.view(a, mode == 0 ? "calendar_days" : "layout_list", 20, MainActivity.TXT));
            viewBtn.setContentDescription(mode == 0 ? "Calendar view" : "List view");
        };
        viewBtn.setOnClickListener(v -> { mode = 1 - mode; if (mode == 0) dayFilter = null; paint[0].run(); fill[0].run(); });
        paint[0].run();
        box.addView(results);
        fill[0].run();

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { q = s.toString(); fill[0].run(); }
        });
    }

    TextView chip(String text, boolean on, Runnable go) {
        TextView t = a.tv(text, 13, on ? Color.WHITE : MainActivity.TXT, true);
        t.setBackground(a.rr(on ? Ds.PILL : MainActivity.CARD, 16));
        t.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
        t.setSingleLine(true);
        t.setOnClickListener(v -> go.run());
        return t;
    }

    void fillResults(LinearLayout out, List<Entry> all) {
        out.removeAllViews();
        if (all.isEmpty()) { empty(out); return; }
        LocalDate today = today();
        if (mode == 1) calendar(out, all);
        List<Entry> list;
        if (mode == 1 && dayFilter != null) list = Journal.ofDay(Journal.query(all, q, label, pinnedOnly), dayFilter);
        else if (mode == 1) list = new ArrayList<>();
        else list = Journal.query(all, q, label, pinnedOnly);
        if (mode == 1 && dayFilter == null) {
            if (!q.trim().isEmpty() || !label.isEmpty() || pinnedOnly) {
                list = Journal.query(all, q, label, pinnedOnly);   // searching in the calendar shows matches too
            } else {
                TextView hint = a.tv("Tap a day to see what you wrote.", 13, MainActivity.SUB, false);
                hint.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(4));
                out.addView(hint);
                return;
            }
        }
        boolean plain = q.trim().isEmpty() && label.isEmpty() && !pinnedOnly && dayFilter == null && mode == 0;
        if (plain) {
            List<Entry> otd = Journal.onThisDay(all, today);
            if (!otd.isEmpty()) {
                out.addView(a.label("On this day"));
                for (Entry e : otd) out.addView(card(e, true), a.lp(-1, -2, 0, 0, 0, 10));
                out.addView(a.label("Entries"));
            }
        }
        if (dayFilter != null) {
            TextView dl = a.label(dayName(dayFilter));
            out.addView(dl);
        }
        if (list.isEmpty()) {
            TextView t = a.tv(dayFilter != null ? "Nothing written this day." : "No entries match.", 14, MainActivity.SUB, false);
            t.setPadding(a.dp(4), a.dp(8), a.dp(4), a.dp(8));
            out.addView(t);
            return;
        }
        for (Entry e : list) out.addView(card(e, false), a.lp(-1, -2, 0, 0, 0, 10));
    }

    String dayName(LocalDate d) {
        return d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getDayOfMonth() + " " + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + (d.getYear() != today().getYear() ? " " + d.getYear() : "");
    }

    void empty(LinearLayout out) {
        LinearLayout e = a.col();
        e.setTag("empty");
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.addView(a.emptyMark());
        TextView t = a.tv("Your journal starts here", 22, MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, a.dp(18), 0, a.dp(6));
        e.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = a.tv("Write what you learned, what you did, what you want to remember. Add labels, pin, search, and save quotes from your books.", 15, MainActivity.SUB, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(a.dp(16), 0, a.dp(16), 0);
        e.addView(s, new LinearLayout.LayoutParams(-1, -2));
        e.addView(a.learn.actionRow("✍️", "Free write", "A blank page", () -> newEntry("", null), true), a.lp(-1, -2, 0, 14, 0, 10));
        e.addView(a.learn.actionRow("💡", "Today's prompt", Journal.prompt(today()), () -> newEntry(Journal.prompt(today()) + "\n\n", null), true), a.lp(-1, -2, 0, 0, 0, 10));
        e.addView(a.learn.actionRow("🙏", "Gratitude", "Three things you're thankful for", () -> newEntry("Three things I'm grateful for today:\n1. ", null), true), a.lp(-1, -2, 0, 0, 0, 10));
        e.addView(a.learn.actionRow("☑️", "Checklist", "A to-do list for the day", () -> newEntry("☐ ", null), true), a.lp(-1, -2, 0, 0, 0, 10));
        out.addView(e, new LinearLayout.LayoutParams(-1, -2));
    }

    /** One entry as a card. */
    View card(Entry e, boolean otd) {
        LinearLayout c = a.col();
        c.setBackground(a.rr(MainActivity.CARD, 22));
        c.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(14));
        LinearLayout top = a.hrow();
        String t = e.title.isEmpty() ? (e.body.isEmpty() ? (e.quote.isEmpty() ? "Untitled" : "Quote") : Journal.preview(e.body.split("\n")[0], 40)) : e.title;
        TextView tt = a.tv(t, 16, MainActivity.TXT, true);
        tt.setSingleLine(true);
        tt.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView st = a.tv(otd ? String.valueOf(e.day().getYear()) : Journal.stamp(e.created, today()), 12, MainActivity.SUB, false);
        st.setPadding(a.dp(8), 0, 0, 0);
        top.addView(st);
        c.addView(top);
        if (!e.quote.isEmpty()) {
            TextView qt = a.tv("“" + Journal.preview(e.quote, 120) + "”", 13, MainActivity.SUB, false);
            qt.setTypeface(qt.getTypeface(), android.graphics.Typeface.ITALIC);
            qt.setPadding(a.dp(10), a.dp(8), 0, 0);
            c.addView(qt);
        }
        String body = e.title.isEmpty() && !e.body.isEmpty() ? restAfterFirstLine(e.body) : e.body;
        if (!body.trim().isEmpty()) {
            TextView b = a.tv(Journal.preview(body, 150), 14, MainActivity.TXT, false);
            b.setMaxLines(3);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setPadding(0, a.dp(6), 0, 0);
            c.addView(b);
        }
        if (!e.images.isEmpty()) {
            LinearLayout tr = a.hrow();
            for (int i = 0; i < Math.min(3, e.images.size()); i++) {
                android.widget.ImageView iv = new android.widget.ImageView(a);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(a.rr(MainActivity.CARD2, 12));
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), a.dp(12)); }
                });
                android.graphics.Bitmap bm = JournalImages.thumb(a, e.images.get(i), 240);
                if (bm != null) iv.setImageBitmap(bm);
                tr.addView(iv, a.lp(a.dp(64), a.dp(64), 0, 0, 6, 0));
            }
            if (e.images.size() > 3) tr.addView(a.tv("+" + (e.images.size() - 3), 13, MainActivity.SUB, true));
            tr.setPadding(0, a.dp(8), 0, 0);
            c.addView(tr);
        }
        LinearLayout meta = a.hrow();
        int tot = Journal.checkTotal(e.body);
        if (tot > 0) meta.addView(Ic.label(a, "square_check", Journal.checkDone(e.body) + "/" + tot, 12, MainActivity.SUB, true), a.lp(-2, -2, 0, 0, 10, 0));
        if (e.book != 0) {
            Item it = Learn.item(a, e.book);
            if (it != null) meta.addView(Ic.label(a, "book_open", shortTitle(it.title) + (e.page >= 0 ? " · p." + (e.page + 1) : ""), 12, MainActivity.SUB, true), a.lp(-2, -2, 0, 0, 10, 0));
        }
        if (e.remindAt > 0) meta.addView(Ic.label(a, "alarm_clock", remindText(e.remindAt), 12, e.remindAt > System.currentTimeMillis() ? Ds.ORANGE : MainActivity.SUB, true), a.lp(-2, -2, 0, 0, 10, 0));
        if (e.plan != 0) {
            Plan pl = Learn.plan(a, e.plan);
            if (pl != null) meta.addView(a.tv(pl.emoji + " " + shortTitle(pl.name), 12, MainActivity.SUB, true), a.lp(-2, -2, 0, 0, 10, 0));
        }
        if (e.habit != 0) {
            Habit hb = Habits.get(a, e.habit);
            if (hb != null) meta.addView(a.tv(hb.emoji + " " + shortTitle(hb.name), 12, MainActivity.SUB, true), a.lp(-2, -2, 0, 0, 10, 0));
        }
        if (e.cd != 0) {
            for (Cd d : Store.load(a)) if (d.id == e.cd) { meta.addView(a.tv(d.emoji + " " + shortTitle(d.label), 12, MainActivity.SUB, true), a.lp(-2, -2, 0, 0, 10, 0)); break; }
        }
        for (String l : e.labels) {
            TextView lt = a.tv("#" + l, 12, Ds.ORANGE, true);
            meta.addView(lt, a.lp(-2, -2, 0, 0, 10, 0));
        }
        if (meta.getChildCount() > 0) {
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setEnabled(false);
            hs.addView(meta);
            c.addView(hs, a.lp(-1, -2, 0, 8, 0, 0));
        }
        c.setOnClickListener(v -> open(e));
        return c;
    }

    static String shortTitle(String s) { return s.length() > 22 ? s.substring(0, 21).trim() + "…" : s; }

    static String restAfterFirstLine(String s) {
        int i = s.indexOf('\n');
        return i < 0 ? "" : s.substring(i + 1);
    }

    // ====================== calendar ======================
    void calendar(LinearLayout out, List<Entry> all) {
        LinearLayout card = a.col();
        card.setBackground(a.rr(MainActivity.CARD, 24));
        card.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        LinearLayout nav = a.hrow();
        TextView prev = a.tv("‹", 24, MainActivity.TXT, true), next = a.tv("›", 24, MainActivity.TXT, true);
        prev.setGravity(Gravity.CENTER); next.setGravity(Gravity.CENTER);
        prev.setContentDescription("Previous month"); next.setContentDescription("Next month");
        TextView title = a.tv(month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + month.getYear(), 16, MainActivity.TXT, true);
        title.setGravity(Gravity.CENTER);
        nav.addView(prev, new LinearLayout.LayoutParams(a.dp(44), a.dp(40)));
        nav.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        nav.addView(next, new LinearLayout.LayoutParams(a.dp(44), a.dp(40)));
        card.addView(nav);
        prev.setOnClickListener(v -> { month = month.minusMonths(1); dayFilter = null; a.renderList(); });
        next.setOnClickListener(v -> { month = month.plusMonths(1); dayFilter = null; a.renderList(); });

        LinearLayout wk = a.hrow();
        String[] dn = {"M", "T", "W", "T", "F", "S", "S"};
        for (String d : dn) {
            TextView t = a.tv(d, 11, MainActivity.SUB, true);
            t.setGravity(Gravity.CENTER);
            wk.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        card.addView(wk, a.lp(-1, -2, 0, 4, 0, 4));

        Map<LocalDate, Integer> n = new HashMap<>();
        for (Entry e : all) n.merge(e.day(), 1, Integer::sum);
        LocalDate first = month.atDay(1), today = today();
        int lead = first.getDayOfWeek().getValue() - 1;
        int cells = ((lead + month.lengthOfMonth() + 6) / 7) * 7;
        LinearLayout row = null;
        for (int i = 0; i < cells; i++) {
            if (i % 7 == 0) { row = a.hrow(); card.addView(row, new LinearLayout.LayoutParams(-1, a.dp(42))); }
            int dom = i - lead + 1;
            FrameLayout cell = new FrameLayout(a);
            if (dom >= 1 && dom <= month.lengthOfMonth()) {
                LocalDate d = month.atDay(dom);
                int k = n.getOrDefault(d, 0);
                boolean sel = d.equals(dayFilter);
                TextView t = a.tv(String.valueOf(dom), 13, k > 0 || sel ? Color.WHITE : MainActivity.TXT, k > 0 || d.equals(today));
                t.setGravity(Gravity.CENTER);
                int bg = sel ? Ds.PILL : k > 0 ? a.alpha(Ds.ORANGE, k >= 3 ? 0xFF : k == 2 ? 0xCC : 0x99) : 0;
                t.setBackground(a.rr(bg, 12));
                if (k == 0 && d.equals(today) && !sel) {
                    android.graphics.drawable.GradientDrawable g = a.rr(0, 12);
                    g.setStroke(a.dp(1.5f), Ds.ORANGE);
                    t.setBackground(g);
                }
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(a.dp(34), a.dp(34), Gravity.CENTER);
                cell.addView(t, fl);
                cell.setContentDescription(dayName(d) + (k > 0 ? ", " + k + (k == 1 ? " entry" : " entries") : ""));
                cell.setOnClickListener(v -> { dayFilter = d.equals(dayFilter) ? null : d; a.renderList(); });
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        out.addView(card, a.lp(-1, -2, 0, 0, 0, 6));
    }

    // ====================== add sheet ======================
    void addRows(LinearLayout box, Dialog[] d) {
        LearnUi lu = a.learn;
        box.addView(lu.actionRow("✍️", "Write an entry", "A blank page", () -> { d[0].dismiss(); newEntry("", null); }, false));
        box.addView(lu.actionRow("💡", "Today's prompt", Journal.prompt(today()), () -> { d[0].dismiss(); newEntry(Journal.prompt(today()) + "\n\n", null); }, false));
        box.addView(lu.actionRow("☑️", "Checklist", "A to-do list for the day", () -> { d[0].dismiss(); newEntry("☐ ", null); }, false));
        box.addView(lu.actionRow("⏰", "Reminder", "A note that notifies you, on a date and time", () -> { d[0].dismiss(); newEntry("", null); a.h.post(() -> remindSheet()); }, false));
    }

    // ====================== the editor ======================
    void newEntry(String body, String quoteLabel) {
        Entry e = new Entry();
        e.body = body;
        if (quoteLabel != null) e.labels.add(quoteLabel);
        open(e);
    }

    void open(Entry e) {
        if (locked()) { Toast.makeText(a, "The journal is locked", Toast.LENGTH_SHORT).show(); return; }   // habit and plan note lists reach here too
        cur = e;
        editing = true;
        a.screen = 6;
        a.root.removeAllViews();
        LinearLayout page = a.col();
        LinearLayout bar = a.hrow();
        bar.setPadding(a.dp(14), a.dp(10), a.dp(20), a.dp(6));
        FrameLayout back = new FrameLayout(a);
        back.addView(a.ico(1, MainActivity.TXT, 30), new FrameLayout.LayoutParams(a.dp(30), a.dp(30), Gravity.CENTER));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> close());
        bar.addView(back, new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));   // a spacer: a wrap-content View would take the whole screen height
        bar.addView(roundBtn("image", "Add picture", this::pickImage), a.lp(a.dp(42), a.dp(42), 0, 0, 8, 0));
        bar.addView(roundBtn("square_check", "Checklist", this::addCheckbox), a.lp(a.dp(42), a.dp(42), 0, 0, 8, 0));
        bar.addView(roundBtn("tag", "Add label", this::labelSheet), a.lp(a.dp(42), a.dp(42), 0, 0, 8, 0));
        bar.addView(roundBtn("target", "Link countdown", this::pickCountdown), a.lp(a.dp(42), a.dp(42), 0, 0, 8, 0));
        pinBtn = roundBtn("pin", "Pin", () -> { cur.pinned = !cur.pinned; paintPin(); changed(); });
        bar.addView(pinBtn, new LinearLayout.LayoutParams(a.dp(42), a.dp(42)));
        page.addView(bar);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        LinearLayout c = a.col();
        c.setPadding(a.dp(20), a.dp(4), a.dp(20), a.dp(40));

        titleF = new EditText(a);
        titleF.setHint("Title");
        titleF.setText(e.title);
        titleF.setTextSize(22);
        titleF.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleF.setTextColor(MainActivity.TXT);
        titleF.setHintTextColor(MainActivity.SUB);
        titleF.setBackground(null);
        titleF.setPadding(0, a.dp(6), 0, a.dp(6));
        titleF.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        titleF.setSingleLine(false);
        c.addView(titleF, new LinearLayout.LayoutParams(-1, -2));

        quoteBox = a.col();
        c.addView(quoteBox, a.lp(-1, -2, 0, 4, 0, 8));
        paintQuote();

        bodyF = new EditText(a);
        bodyF.setHint("Note");
        bodyF.setText(e.body);
        bodyF.setTextSize(16);
        bodyF.setLineSpacing(a.dp(3), 1f);
        bodyF.setTextColor(MainActivity.TXT);
        bodyF.setHintTextColor(MainActivity.SUB);
        bodyF.setBackground(null);
        bodyF.setGravity(Gravity.TOP);
        bodyF.setMinLines(4);
        bodyF.setMinHeight(a.dp(130));   // the empty space under the text is part of the field: tap anywhere to write
        bodyF.setPadding(0, a.dp(6), 0, a.dp(6));
        bodyF.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        c.addView(bodyF, new LinearLayout.LayoutParams(-1, -2));
        bodyF.setSelection(bodyF.getText().length());

        imgBox = a.col();
        c.addView(imgBox, a.lp(-1, -2, 0, 10, 0, 0));
        paintImages();

        labelBox = a.col();
        c.addView(labelBox, a.lp(-1, -2, 0, 14, 0, 0));
        paintLabels();

        remindBox = a.col();
        c.addView(remindBox, a.lp(-1, -2, 0, 14, 0, 0));
        paintRemind();

        countF = a.tv("", 12, MainActivity.SUB, false);
        countF.setPadding(a.dp(4), a.dp(18), 0, 0);
        c.addView(countF);
        paintCount();

        sv.addView(c, new ViewGroup.LayoutParams(-1, -2));
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        // bottom bar like the countdown editor: Delete and Save share the width
        LinearLayout bottom = a.hrow();
        bottom.setBackgroundColor(MainActivity.BG);
        bottom.setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(14));
        {
            TextView del = a.button("Delete", a.alpha(Ds.DANGER, 0x22), Ds.DANGER);
            del.setOnClickListener(v -> delete());
            bottom.addView(del, new LinearLayout.LayoutParams(0, -2, 1f));
            bottom.addView(new View(a), new LinearLayout.LayoutParams(a.dp(10), 1));
        }
        TextView save = a.button("Save", Ds.ORANGE, Ds.INK);
        save.setOnClickListener(v -> close());
        bottom.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(bottom);
        a.root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        paintPin();

        TextWatcher tw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int cn, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int cn) {}
            @Override public void afterTextChanged(Editable s) { changed(); }
        };
        titleF.addTextChangedListener(tw);
        bodyF.addTextChangedListener(new TextWatcher() {
            boolean busy;
            @Override public void beforeTextChanged(CharSequence s, int st, int cn, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int cn) {}
            @Override public void afterTextChanged(Editable s) {
                if (!busy) { busy = true; continueList(s); busy = false; }
                changed();
            }
        });
        bodyF.setOnTouchListener(new View.OnTouchListener() {
            float dx, dy;
            @Override public boolean onTouch(View v, MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN) { dx = ev.getX(); dy = ev.getY(); }
                if (ev.getAction() == MotionEvent.ACTION_UP && Math.abs(ev.getX() - dx) < a.dp(8) && Math.abs(ev.getY() - dy) < a.dp(8)) {
                    int off = bodyF.getOffsetForPosition(ev.getX(), ev.getY());
                    Editable t = bodyF.getText();
                    int ls = off > 0 ? t.toString().lastIndexOf('\n', off - 1) + 1 : 0;
                    if (off <= ls + 1 && ls < t.length() && Journal.isCheckLine(t.subSequence(ls, Math.min(ls + 1, t.length())).toString())) {
                        char ch = t.charAt(ls);
                        t.replace(ls, ls + 1, String.valueOf(ch == Journal.OPEN ? Journal.DONE : Journal.OPEN));
                        return true;
                    }
                }
                return false;
            }
        });
        if (e.id == 0 && e.body.isEmpty()) titleF.requestFocus();
    }

    void paintPin() {
        pinBtn.setBackground(a.rr(cur.pinned ? a.alpha(Ds.ORANGE, 0x44) : MainActivity.CARD, 21));
        pinBtn.setContentDescription(cur.pinned ? "Unpin" : "Pin");
        if (pinBtn instanceof LinearLayout && ((LinearLayout) pinBtn).getChildCount() > 0)
            Ic.tint((android.widget.ImageView) ((LinearLayout) pinBtn).getChildAt(0), cur.pinned ? Ds.ORANGE : MainActivity.TXT);
    }

    /** A round tool button in the top bar (Keep-style): one glyph, no words. */
    View roundBtn(String icon, String desc, Runnable go) {
        LinearLayout t = new LinearLayout(a);
        t.setGravity(Gravity.CENTER);
        t.addView(Ic.view(a, icon, 20, MainActivity.TXT));
        t.setBackground(a.rr(MainActivity.CARD, 21));
        t.setContentDescription(desc);
        t.setOnClickListener(v -> go.run());
        return t;
    }

    void paintCount() {
        if (countF == null) return;
        int w = Journal.wordCount(titleF.getText().toString()) + Journal.wordCount(bodyF.getText().toString());
        countF.setText(w + (w == 1 ? " word" : " words"));
    }

    /** Pressing Enter after a checklist line starts the next box; Enter on an empty box ends the list. */
    void continueList(Editable s) {
        int p = bodyF.getSelectionStart();
        if (p < 1 || p > s.length() || s.charAt(p - 1) != '\n') return;
        int prevStart = p - 1 > 0 ? s.toString().lastIndexOf('\n', p - 2) + 1 : 0;
        String prev = s.subSequence(prevStart, p - 1).toString();
        if (!Journal.isCheckLine(prev)) return;
        if (prev.trim().length() <= 1) { s.delete(prevStart, p); return; }   // an empty box: end the list
        s.insert(p, String.valueOf(Journal.OPEN) + " ");
    }

    void addCheckbox() {
        Editable t = bodyF.getText();
        int p = Math.max(0, bodyF.getSelectionStart());
        int ls = p > 0 ? t.toString().lastIndexOf('\n', p - 1) + 1 : 0;
        if (ls < t.length() && Journal.isCheckLine(t.subSequence(ls, ls + 1).toString())) {
            int end = ls + 1;
            if (end < t.length() && t.charAt(end) == ' ') end++;
            t.delete(ls, end);   // a second tap takes the box away
        } else {
            t.insert(ls, String.valueOf(Journal.OPEN) + " ");
        }
        bodyF.requestFocus();
    }

    void paintQuote() {
        quoteBox.removeAllViews();
        Item mi = cur.quote.isEmpty() && cur.book != 0 ? Learn.item(a, cur.book) : null;
        if (mi != null && Learn.catOf(mi.type) != 0) {
            // a note on a podcast or tutorial: where it was taken, and a way back to the player
            String when = cur.audioMs >= 0 ? " · at " + fmtMs(cur.audioMs) : "";
            TextView src = a.tv(Learn.EMO[mi.type % 6] + " " + mi.title + when + "  ·  Open", 13, Ds.ORANGE, true);
            src.setPadding(a.dp(4), 0, 0, a.dp(4));
            src.setOnClickListener(v -> { saveNow(); a.startActivity(new Intent(a, MediaActivity.class).putExtra("id", mi.id).putExtra("goMs", cur.audioMs)); });
            quoteBox.addView(src);
            return;
        }
        if (cur.quote.isEmpty()) return;
        LinearLayout q = a.col();
        q.setBackground(a.rr(MainActivity.CARD, 18));
        q.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        TextView t = a.tv("“" + cur.quote + "”", 15, MainActivity.TXT, false);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.ITALIC);
        q.addView(t);
        Item it = cur.book != 0 ? Learn.item(a, cur.book) : null;
        if (it != null) {
            TextView src = a.tv(it.title + (cur.page >= 0 ? " · page " + (cur.page + 1) : "") + "  ·  Open in book", 13, Ds.ORANGE, true);
            src.setPadding(0, a.dp(8), 0, 0);
            src.setOnClickListener(v -> {
                saveNow();
                a.startActivity(new Intent(a, ReaderActivity.class).putExtra("id", it.id).putExtra("goPage", cur.page).putExtra("goMs", cur.audioMs));
            });
            q.addView(src);
        }
        quoteBox.addView(q);
    }

    /** Under the text, only what is set: the labels and the linked countdown (tap = remove / change). */
    void paintLabels() {
        labelBox.removeAllViews();
        String name = null;
        for (Cd d : Store.load(a)) if (d.id == cur.cd) name = d.emoji + " " + d.label;
        if (cur.labels.isEmpty() && name == null) return;
        LinearLayout wrap = new LinearLayout(a);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(wrap);
        for (String l : cur.labels) {
            TextView t = a.tv("#" + l + "  ×", 13, Color.WHITE, true);
            t.setBackground(a.rr(Ds.PILL, 16));
            t.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
            t.setContentDescription("Remove label " + l);
            t.setOnClickListener(v -> { cur.labels.remove(l); paintLabels(); changed(); });
            wrap.addView(t, a.lp(-2, -2, 0, 0, 8, 0));
        }
        if (name != null) wrap.addView(chip(name, true, this::pickCountdown), a.lp(-2, -2, 0, 0, 0, 0));
        labelBox.addView(hs, new LinearLayout.LayoutParams(-1, -2));
    }

    void pickImage() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { a.startActivityForResult(i, 80); } catch (Exception ex) { Toast.makeText(a, "No picture picker found", Toast.LENGTH_SHORT).show(); }
    }

    void imagePicked(Uri u) {
        if (cur == null) return;
        String f = JournalImages.save(a, u);
        if (f == null) { Toast.makeText(a, "Couldn't open that picture", Toast.LENGTH_SHORT).show(); return; }
        cur.images.add(f);
        paintImages();
        changed();
    }

    /** The entry's pictures as a row of thumbnails; tap one to see it large (and remove it). */
    void paintImages() {
        if (imgBox == null) return;
        imgBox.removeAllViews();
        if (cur.images.isEmpty()) return;
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        hs.addView(row);
        for (String name : new ArrayList<>(cur.images)) {
            android.widget.ImageView iv = new android.widget.ImageView(a);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(a.rr(MainActivity.CARD, 16));
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), a.dp(16)); }
            });
            iv.setContentDescription("Picture");
            android.graphics.Bitmap b = JournalImages.thumb(a, name, 400);
            if (b != null) iv.setImageBitmap(b);
            iv.setOnClickListener(v -> viewImage(name));
            row.addView(iv, a.lp(a.dp(120), a.dp(120), 0, 0, 8, 0));
        }
        imgBox.addView(hs, new LinearLayout.LayoutParams(-1, -2));
    }

    void viewImage(String name) {
        Dialog[] d = new Dialog[1];
        LinearLayout b = a.col();
        android.widget.ImageView iv = new android.widget.ImageView(a);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        android.graphics.Bitmap bm = JournalImages.thumb(a, name, 1400);
        if (bm != null) iv.setImageBitmap(bm);
        b.addView(iv, new LinearLayout.LayoutParams(-1, a.dp(380)));
        TextView rm = a.button("Remove picture", a.alpha(Ds.DANGER, 0x22), Ds.DANGER);
        rm.setOnClickListener(v -> {
            cur.images.remove(name);
            JournalImages.delete(a, name);
            paintImages();
            changed();
            d[0].dismiss();
        });
        b.addView(rm, a.lp(-1, -2, 0, 14, 0, 0));
        d[0] = a.sheet("Picture", b);
        d[0].show();
    }

    /** A small sheet: type a label, or tap one you used before. */
    void labelSheet() {
        Dialog[] d = new Dialog[1];
        LinearLayout b = a.col();
        EditText in = new EditText(a);
        in.setHint("New label");
        in.setSingleLine(true);
        in.setTextSize(16);
        in.setTextColor(MainActivity.TXT);
        in.setHintTextColor(MainActivity.SUB);
        in.setBackground(a.rr(MainActivity.CARD2, 16));
        in.setPadding(a.dp(16), 0, a.dp(16), 0);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setOnEditorActionListener((v, id, ev) -> { addLabels(in.getText().toString()); d[0].dismiss(); return true; });
        b.addView(in, new LinearLayout.LayoutParams(-1, a.dp(48)));
        List<String> sug = new ArrayList<>();
        for (String l : Journal.labelsOf(Journal.all(a))) if (!Journal.hasLabel(cur, l)) sug.add(l);
        if (!sug.isEmpty()) {
            b.addView(a.tv("USED BEFORE", 11, MainActivity.SUB, true), a.lp(-2, -2, 4, 16, 0, 8));
            HorizontalScrollView sh = new HorizontalScrollView(a);
            sh.setHorizontalScrollBarEnabled(false);
            LinearLayout sw = new LinearLayout(a);
            sh.addView(sw);
            for (String l : sug) sw.addView(chip("#" + l, false, () -> { cur.labels.add(l); paintLabels(); changed(); d[0].dismiss(); }), a.lp(-2, -2, 0, 0, 8, 0));
            b.addView(sh, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView add = a.button("Add", Ds.ORANGE, Ds.INK);
        add.setOnClickListener(v -> { addLabels(in.getText().toString()); d[0].dismiss(); });
        b.addView(add, a.lp(-1, -2, 0, 16, 0, 0));
        d[0] = a.sheet("Add a label", b);
        d[0].show();
        in.requestFocus();
    }

    void addLabels(String s) {
        for (String l : Journal.parseLabels(s)) if (!Journal.hasLabel(cur, l)) cur.labels.add(l);
        paintLabels();
        changed();
    }

    void pickCountdown() {
        List<Cd> cds = Store.load(a);
        if (cds.isEmpty()) { Toast.makeText(a, "No countdowns yet", Toast.LENGTH_SHORT).show(); return; }
        LinearLayout b = a.col();
        Dialog[] d = new Dialog[1];
        ScrollView sv = new ScrollView(a);
        LinearLayout rows = a.col();
        sv.addView(rows);
        if (cur.cd != 0) rows.addView(a.learn.actionRow("✖️", "No countdown", "Remove the link", () -> { d[0].dismiss(); cur.cd = 0; paintLabels(); changed(); }, false));
        for (Cd cd : cds) rows.addView(a.learn.actionRow(cd.emoji, cd.label, cd.id == cur.cd ? "Linked" : "", () -> { d[0].dismiss(); cur.cd = cd.id; paintLabels(); changed(); }, false));
        b.addView(sv, new LinearLayout.LayoutParams(-1, Math.min(a.dp(380), (int) (a.getResources().getDisplayMetrics().heightPixels * 0.5f))));
        d[0] = a.sheet("Link to a countdown", b);
        d[0].show();
    }

    void delete() {
        a.confirm("Delete this entry?", "It will be gone for good.", "Delete", () -> {
            a.h.removeCallbacks(saver);
            for (String im : cur.images) JournalImages.delete(a, im);
            if (cur.id != 0) { Reminders.cancel(a, cur.id); Journal.delete(a, cur.id); }
            editing = false;
            cur = null;
            leave();
        });
    }

    // ---------- saving ----------
    void changed() {
        paintCount();
        a.h.removeCallbacks(saver);
        a.h.postDelayed(saver, 600);
    }

    Entry snapshot() {
        cur.title = titleF.getText().toString().trim();
        cur.body = bodyF.getText().toString().replaceAll("\\s+$", "");
        return cur;
    }

    boolean blank(Entry e) { return e.title.isEmpty() && e.body.trim().isEmpty() && e.quote.isEmpty() && e.images.isEmpty() && e.remindAt == 0; }

    void saveNow() {
        a.h.removeCallbacks(saver);
        if (!editing || cur == null || titleF == null) return;
        snapshot();
        if (blank(cur)) { if (cur.id != 0) { Reminders.cancel(a, cur.id); Journal.delete(a, cur.id); cur.id = 0; } return; }
        Journal.put(a, cur);
        Reminders.sync(a, cur);
    }

    /** Back: save (an empty entry is dropped) and return to the Journal tab. */
    void close() {
        saveNow();
        editing = false;
        cur = null;
        leave();
    }

    void leave() {
        Runnable r = backTo;
        backTo = null;
        if (r != null) { r.run(); return; }
        Store.setNum(a, "tab", 4);
        a.showHome();
    }

    // ---------- notes on a learning plan ----------
    /** The plan screen's notes: this plan's entries plus a 'Write a note' row. Entries open in the normal journal editor and Back returns to the plan. */
    void planNotes(LinearLayout box, int planId) {
        box.removeAllViews();
        box.addView(a.label("Notes"), a.lp(-1, -2, 0, 18, 0, 0));
        List<Entry> mine = new ArrayList<>();
        for (Entry e : Journal.all(a)) if (e.plan == planId) mine.add(e);
        mine.sort((x, y) -> Long.compare(y.created, x.created));
        for (Entry e : mine) {
            View c = card(e, false);
            c.setOnClickListener(v -> { backTo = () -> a.learn.showPlan(planId); open(e); });
            box.addView(c, a.lp(-1, -2, 0, 0, 0, 8));
        }
        box.addView(a.learn.actionRow("✍️", "Write a note", mine.isEmpty() ? "Thoughts, what you learned, labels, pictures" : "Add another", () -> {
            Entry e = new Entry();
            e.plan = planId;
            backTo = () -> a.learn.showPlan(planId);
            open(e);
        }, false), a.lp(-1, -2, 0, 4, 0, 0));
    }

    // ---------- notes on a habit ----------
    /** The habit page's notes: this habit's entries and a 'Write a note' row. Back from the editor returns to the habit page. */
    void habitNotes(LinearLayout box, int habitId) {
        box.removeAllViews();
        box.addView(a.label("Notes"), a.lp(-1, -2, 0, 14, 0, 0));
        List<Entry> mine = new ArrayList<>();
        for (Entry e : Journal.all(a)) if (e.habit == habitId) mine.add(e);
        mine.sort((x, y) -> Long.compare(y.created, x.created));
        for (Entry e : mine) {
            View c = card(e, false);
            c.setOnClickListener(v -> { backTo = () -> a.habits.showPage(habitId); open(e); });
            box.addView(c, a.lp(-1, -2, 0, 0, 0, 8));
        }
        box.addView(a.learn.actionRow("✍️", "Write a note", mine.isEmpty() ? "How it went, what helped, a photo" : "Add another", () -> newHabitNote(habitId), false), a.lp(-1, -2, 0, 4, 0, 0));
    }

    void newHabitNote(int habitId) {
        Entry e = new Entry();
        e.habit = habitId;
        Habit h = Habits.get(a, habitId);
        if (h != null) { if (h.cd != 0) e.cd = h.cd; if (h.plan != 0) e.plan = h.plan; if (!h.priv) e.labels.add("Habit"); }
        backTo = () -> a.habits.showPage(habitId);
        open(e);
    }

    static String fmtMs(long ms) {
        int t = (int) (ms / 1000);
        return t >= 3600 ? String.format("%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60) : String.format("%d:%02d", t / 60, t % 60);
    }

    // ---------- notes on a podcast or tutorial ----------
    /** Entries written about this item (Entry.book = the item), newest first. */
    List<Entry> notesOf(int itemId) {
        List<Entry> mine = new ArrayList<>();
        for (Entry e : Journal.all(a)) if (e.book == itemId && e.quote.isEmpty()) mine.add(e);
        mine.sort((x, y) -> Long.compare(y.created, x.created));
        return mine;
    }

    /** Opens the journal editor for a note on this item (entryId 0 = a new one, stamped with the playback time) and comes back to the player on Back / Save / Delete. */
    void editItemNote(int itemId, int entryId, long ms) { editItemNote(itemId, entryId, ms, 0, ""); }

    void editItemNote(int itemId, int entryId, long ms, int media, String body) {
        Entry e = entryId != 0 ? Journal.get(a, entryId) : null;
        if (e == null) {
            e = new Entry();
            e.book = itemId;
            e.audioMs = ms;
            e.media = media;
            e.body = body == null ? "" : body;
            Item it = Learn.item(a, itemId);
            if (it != null && it.planId != 0) e.plan = it.planId;
            e.labels.add("Tutorial");
        }
        backTo = () -> { a.startActivity(new Intent(a, MediaActivity.class).putExtra("id", itemId)); a.showHome(); };
        open(e);
    }

    // ---------- reminders ----------
    static String remindText(long at) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault());
        LocalDate d = t.toLocalDate(), today = LocalDate.now();
        String day = d.equals(today) ? "Today" : d.equals(today.plusDays(1)) ? "Tomorrow" : d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + d.getDayOfMonth() + " " + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + (d.getYear() != today.getYear() ? " " + d.getYear() : "");
        return day + " at " + Habit.clock(t.getHour() * 60 + t.getMinute());
    }

    /** One quiet row under the text: 'Remind me' (tap to set) or the time it is set for (tap to change). */
    void paintRemind() {
        remindBox.removeAllViews();
        boolean set = cur.remindAt > 0;
        boolean past = set && cur.remindAt <= System.currentTimeMillis();
        TextView val = a.tv(set ? (past ? "Set again" : "Change") : "Set", 14, Ds.ORANGE, true);
        LinearLayout row = a.row(set ? remindText(cur.remindAt) : "Remind me", set ? (past ? "This reminder already went off" : "You will get a notification") : "Optional date and time, with a notification", val, v -> remindSheet());
        row.setBackground(a.rr(MainActivity.CARD, 18));
        remindBox.addView(row);
    }

    /** Date (optional) and time. No date = the next time the clock reaches that time (today if it is still ahead, else tomorrow). */
    void remindSheet() {
        if (cur == null) return;
        final LocalDate[] date = {null};
        final int[] hm = new int[2];
        if (cur.remindAt > 0) {
            LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(cur.remindAt), ZoneId.systemDefault());
            date[0] = t.toLocalDate();
            hm[0] = t.getHour(); hm[1] = t.getMinute();
        } else {
            LocalDateTime n = LocalDateTime.now().plusHours(1);
            hm[0] = n.getHour(); hm[1] = 0;
        }
        LinearLayout b = a.col();
        TextView dv = a.tv("", 14, Ds.ORANGE, true), tvv = a.tv("", 14, Ds.ORANGE, true);
        TextView preview = a.tv("", 13, MainActivity.SUB, false);
        TextView clear = a.tv("Clear the date", 13, Ds.DANGER, true);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            dv.setText(date[0] == null ? "Any day" : date[0].getDayOfMonth() + " " + date[0].getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + date[0].getYear());
            tvv.setText(Habit.clock(hm[0] * 60 + hm[1]));
            clear.setVisibility(date[0] == null ? View.GONE : View.VISIBLE);
            long at = fireAt(date[0], hm[0], hm[1]);
            preview.setText(at <= System.currentTimeMillis() ? "That time has passed. Pick a later date or time." : "Will notify you " + remindText(at).replace("Today at", "today at").replace("Tomorrow at", "tomorrow at"));
        };
        LinearLayout dRow = a.row("Date", "Optional", dv, v -> {
            LocalDate d0 = date[0] == null ? LocalDate.now() : date[0];
            new android.app.DatePickerDialog(a, (pk, y, m, day) -> { date[0] = LocalDate.of(y, m + 1, day); paint[0].run(); }, d0.getYear(), d0.getMonthValue() - 1, d0.getDayOfMonth()).show();
        });
        dRow.setBackground(a.rr(MainActivity.CARD2, 18));
        LinearLayout tRow = a.row("Time", "", tvv, v -> new android.app.TimePickerDialog(a, (pk, h, m) -> { hm[0] = h; hm[1] = m; paint[0].run(); }, hm[0], hm[1], false).show());
        tRow.setBackground(a.rr(MainActivity.CARD2, 18));
        b.addView(dRow);
        clear.setPadding(a.dp(4), a.dp(8), a.dp(4), a.dp(2));
        clear.setOnClickListener(v -> { date[0] = null; paint[0].run(); });
        b.addView(clear);
        b.addView(tRow, a.lp(-1, -2, 0, 8, 0, 0));
        b.addView(preview, a.lp(-1, -2, 4, 10, 0, 0));
        Dialog[] d = new Dialog[1];
        LinearLayout btns = a.hrow();
        if (cur.remindAt > 0) {
            TextView rm = a.button("Remove", a.alpha(Ds.DANGER, 0x22), Ds.DANGER);
            rm.setOnClickListener(v -> { cur.remindAt = 0; Reminders.cancel(a, cur.id); changed(); paintRemind(); d[0].dismiss(); });
            btns.addView(rm, a.wt(0, 0, 6, 0));
        }
        TextView ok = a.button("Set reminder", Ds.ORANGE, Ds.INK);
        ok.setOnClickListener(v -> {
            long at = fireAt(date[0], hm[0], hm[1]);
            if (at <= System.currentTimeMillis()) { Toast.makeText(a, "That time has passed", Toast.LENGTH_SHORT).show(); return; }
            cur.remindAt = at;
            saveNow();   // an entry needs an id for its alarm
            Perms.afterReminderSaved(a);
            paintRemind();
            d[0].dismiss();
            Toast.makeText(a, "Reminder set for " + remindText(at).toLowerCase(Locale.ROOT).replace("today", "today").trim(), Toast.LENGTH_SHORT).show();
        });
        btns.addView(ok, a.wt(cur.remindAt > 0 ? 6 : 0, 0, 0, 0));
        b.addView(btns, a.lp(-1, -2, 0, 16, 0, 0));
        paint[0].run();
        d[0] = a.sheet("Reminder", b);
        d[0].show();
    }

    static long fireAt(LocalDate date, int h, int m) {
        LocalDateTime t = date != null ? date.atTime(h, m) : LocalDate.now().atTime(h, m);
        if (date == null && !t.isAfter(LocalDateTime.now().plusSeconds(30))) t = t.plusDays(1);
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
