package com.taiyeb.daysleft;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;

/** Screens for the Learn feature: plan cards on home, a plan screen, plan editor, item sheet, paste sheet, share capture. */
final class LearnUi {
    final MainActivity a;
    static final int[] ACC = CountdownService.ACC;
    static final String[] PLAN_EMOJI = {"📚", "🎧", "🎙️", "▶️", "🧠", "💪", "💼", "🌱"};

    int curPlan;

    LearnUi(MainActivity a) { this.a = a; }

    // ====================== shared bits ======================
    EditText field(String hint, String text, boolean multi) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setText(text);
        e.setTextColor(MainActivity.TXT);
        e.setHintTextColor(MainActivity.SUB);
        e.setTextSize(16);
        e.setBackground(a.rr(MainActivity.CARD2, 16));
        e.setPadding(a.dp(16), a.dp(multi ? 14 : 0), a.dp(16), a.dp(multi ? 14 : 0));
        if (multi) {
            e.setMinLines(6);
            e.setGravity(Gravity.TOP);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setVerticalScrollBarEnabled(true);
            e.setScrollBarStyle(View.SCROLLBARS_INSIDE_INSET);
            e.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            // let the box scroll its own text instead of the page stealing the swipe
            e.setOnTouchListener((v, ev) -> {
                if (v.canScrollVertically(1) || v.canScrollVertically(-1)) v.getParent().requestDisallowInterceptTouchEvent(true);
                if (ev.getActionMasked() == MotionEvent.ACTION_UP) v.getParent().requestDisallowInterceptTouchEvent(false);
                return false;
            });
        } else {
            e.setSingleLine(true);
        }
        return e;
    }

    /** Horizontal row of pills; returns the scroller. labels[i] is shown, cb gets the index. */
    HorizontalScrollView pills(String[] labels, int cur, java.util.function.IntConsumer cb) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = a.hrow();
        int[] sel = {cur};
        TextView[] ts = new TextView[labels.length];
        Runnable paint = () -> {
            for (int i = 0; i < ts.length; i++) {
                boolean on = i == sel[0];
                ts[i].setBackground(a.rr(on ? a.alpha(Ds.ORANGE, 0x33) : MainActivity.CARD2, 14));
                ts[i].setTextColor(on ? Ds.ORANGE : MainActivity.SUB);
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            ts[i] = a.tv(labels[i], 14, MainActivity.SUB, true);
            ts[i].setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
            ts[i].setOnClickListener(v -> { sel[0] = idx; paint.run(); cb.accept(idx); });
            row.addView(ts[i], a.lp(-2, -2, 0, 0, 8, 0));
        }
        paint.run();
        hs.addView(row);
        return hs;
    }

    String[] typeLabels() {
        return Learn.CATS;
    }

    /** One attached file or link in the item sheet, with a remove button. */
    View mediaRow(Media m, java.util.List<Media> list, Runnable redraw) {
        LinearLayout r = a.hrow();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(a.rr(MainActivity.CARD2, 18));
        r.setPadding(a.dp(16), a.dp(12), a.dp(8), a.dp(12));
        String icon = m.k.equals("v") ? "monitor_play" : m.k.equals("a") ? "headphones" : "link";
        r.addView(Ic.view(a, icon, 18, MainActivity.SUB));
        TextView t = a.tv(m.n.isEmpty() ? host(m.u) : m.n, 15, MainActivity.TXT, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(t, a.wt(10, 0, 8, 0));
        android.widget.ImageView x = Ic.view(a, "x", 18, Ds.DANGER);
        x.setContentDescription("Remove");
        x.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        x.setOnClickListener(v -> { list.remove(m); redraw.run(); });
        r.addView(x, new LinearLayout.LayoutParams(a.dp(42), a.dp(42)));
        return r;
    }

    String host(String url) { return Learn.hostOf(url); }

    void open(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { Toast.makeText(a, "Can't open that link", Toast.LENGTH_SHORT).show(); }
    }

    String fixUrl(String u) {
        u = u.trim();
        return u.isEmpty() || u.matches("(?i)^[a-z][a-z0-9+.-]*://.*") ? u : "https://" + u;
    }

    // ====================== home ======================
    boolean hasAny() { return !Learn.plans(a).isEmpty() || !Learn.items(a).isEmpty(); }

    void homeCards(LinearLayout box, boolean withLabel) {
        List<Plan> ps = Learn.plans(a);
        List<Item> all = Learn.items(a);
        ps.sort((x, y) -> Long.compare(x.deadline, y.deadline));
        if (withLabel) box.addView(a.label("Learning"));
        for (Plan p : ps) box.addView(planCard(p, Learn.inPlan(all, p.id)), a.lp(-1, -2, 0, 0, 0, 14));
        List<Item> inbox = inbox(all);
        if (!inbox.isEmpty()) box.addView(inboxCard(inbox), a.lp(-1, -2, 0, 0, 0, 14));
    }

    List<Item> inbox(List<Item> all) {
        Set<Integer> ids = new HashSet<>();
        for (Plan p : Learn.plans(a)) ids.add(p.id);
        List<Item> out = new ArrayList<>();
        for (Item i : all) if (i.planId == 0 || !ids.contains(i.planId)) out.add(i);
        return out;
    }

    View inboxCard(List<Item> its) {
        int open = 0;
        Item next = null;
        for (Item i : its) if (!i.done) { open++; if (next == null || i.added < next.added) next = i; }
        LinearLayout card = a.hrow();
        card.setBackground(a.rr(MainActivity.CARD, 22));
        card.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(14));
        card.addView(tile("📥", 20, 44), new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
        LinearLayout n = a.col();
        n.addView(a.tv("Inbox", 16, MainActivity.TXT, true));
        TextView sub = a.tv(open == 0 ? "Everything saved is done" : open + " waiting · next: " + next.title, 13, MainActivity.SUB, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        n.addView(sub);
        card.addView(n, a.wt(12, 0, 0, 0));
        card.setOnClickListener(v -> showPlan(0));
        return card;
    }

    View planCard(Plan p, List<Item> its) {
        Learn.Pace k = Learn.pace(p, its, LocalDate.now());
        int acc = k.complete ? MainActivity.OK : ACC[p.color % ACC.length];
        LinearLayout card = a.col();
        card.setBackground(a.rr(MainActivity.CARD, 26));
        card.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(18));

        LinearLayout top = a.hrow();
        TextView em = a.tv(p.emoji, 22, MainActivity.TXT, false);
        em.setGravity(Gravity.CENTER);
        em.setBackground(a.rr(MainActivity.CARD2, 24));
        top.addView(em, new LinearLayout.LayoutParams(a.dp(48), a.dp(48)));
        LinearLayout names = a.col();
        TextView nm = a.tv(p.name, 17, MainActivity.TXT, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(nm);
        names.addView(a.tv("By " + a.fmt(LocalDate.ofEpochDay(p.deadline)), 13, MainActivity.SUB, false));
        top.addView(names, a.wt(12, 0, 8, 0));
        if (!k.complete) {
            TextView dl = a.tv(k.overdue ? "Overdue" : k.daysLeft + "d left", 13, k.overdue ? Ds.DANGER : acc, true);
            dl.setPadding(a.dp(10), a.dp(6), a.dp(10), a.dp(6));
            dl.setBackground(a.rr(a.alpha(k.overdue ? Ds.DANGER : acc, 0x22), 12));
            top.addView(dl);
        }
        card.addView(top);

        LinearLayout hero = a.hrow();
        hero.setGravity(Gravity.BOTTOM);
        hero.setPadding(0, a.dp(18), 0, a.dp(14));
        if (k.total == 0) hero.addView(a.tv("Empty", 26, acc, true));
        else {
            hero.addView(new PixelText(a, String.valueOf(k.done), a.dp(7), acc));
            hero.addView(a.tv("of " + k.total + " done", 16, MainActivity.TXT, true), a.lp(-2, -2, 14, 0, 0, 2));
        }
        card.addView(hero);

        MainActivity.BlockBar bar = new MainActivity.BlockBar(a);
        bar.set(k.frac, acc);
        card.addView(bar, new LinearLayout.LayoutParams(-1, a.dp(12)));
        String foot = k.sub.isEmpty() ? k.headline : k.headline + " · " + k.sub;
        TextView ft = a.tv(foot, 12, MainActivity.SUB, false);
        ft.setPadding(0, a.dp(9), 0, 0);
        card.addView(ft);
        card.setOnClickListener(v -> showPlan(p.id));
        return card;
    }

    // ====================== library tab ======================
    boolean showDone;

    /** A rounded tile with an icon (or, for a user's own emoji, the emoji as text). */
    View tile(String emoji, int sp, int sizeDp) {
        String ic = Ic.forEmoji(emoji);
        LinearLayout t = new LinearLayout(a);
        t.setGravity(Gravity.CENTER);
        t.setBackground(a.rr(MainActivity.CARD2, 16));
        if (ic != null) {
            android.widget.ImageView v = Ic.view(a, ic, Math.round(sizeDp * 0.46f), MainActivity.TXT);
            t.addView(v);
        } else {
            t.addView(a.tv(emoji, sp, MainActivity.TXT, false));
        }
        return t;
    }

    LinearLayout actionRow(String emoji, String title, String sub, Runnable go, boolean card) {
        LinearLayout r = a.hrow();
        r.setPadding(a.dp(card ? 14 : 6), a.dp(card ? 14 : 10), a.dp(card ? 14 : 6), a.dp(card ? 14 : 10));
        if (card) r.setBackground(a.rr(MainActivity.CARD, 18));
        r.addView(tile(emoji, 24, 50), new LinearLayout.LayoutParams(a.dp(50), a.dp(50)));
        LinearLayout n = a.col();
        n.addView(a.tv(title, 16, MainActivity.TXT, true));
        n.addView(a.tv(sub, 13, MainActivity.SUB, false));
        r.addView(n, a.wt(14, 0, 0, 0));
        r.setOnClickListener(v -> go.run());
        return r;
    }

    String lq = "", lf = "All";   // library search text and filter (kept while the app runs)

    void library(LinearLayout box) {
        List<Item> all = new ArrayList<>();
        for (Item i : Learn.items(a)) if (Learn.isBook(i)) all.add(i);
        if (all.isEmpty()) { emptyLibrary(box); return; }

        EditText search = new EditText(a);
        search.setHint("Search your library");
        search.setSingleLine(true);
        search.setText(lq);
        search.setTextColor(MainActivity.TXT);
        search.setHintTextColor(MainActivity.SUB);
        search.setTextSize(15);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(a.rr(MainActivity.CARD, 20));
        search.setPadding(a.dp(18), 0, a.dp(18), 0);
        box.addView(search, a.lp(-1, a.dp(48), 0, 0, 0, 10));

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = a.hrow();
        hs.addView(chips);
        box.addView(hs, a.lp(-1, -2, 0, 0, 0, 10));
        LinearLayout results = a.col();
        box.addView(results);

        Runnable[] fill = new Runnable[1];
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            chips.removeAllViews();
            for (String f : Learn.FILTERS) {
                boolean on = f.equals(lf);
                TextView t = a.tv(f, 13, on ? Color.WHITE : MainActivity.TXT, true);
                t.setBackground(a.rr(on ? Ds.PILL : MainActivity.CARD, 16));
                t.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
                t.setSingleLine(true);
                t.setOnClickListener(v -> { lf = f; paint[0].run(); fill[0].run(); });
                chips.addView(t, a.lp(-2, -2, 0, 0, 8, 0));
            }
        };
        fill[0] = () -> {
            results.removeAllViews();
            List<Item> now = new ArrayList<>();
            for (Item i : Learn.items(a)) if (Learn.isBook(i)) now.add(i);
            if (lq.trim().isEmpty() && lf.equals("All")) libraryBody(results, now);
            else searchResults(results, now);
        };
        paint[0].run();
        fill[0].run();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { lq = s.toString(); fill[0].run(); }
        });
    }

    /** Flat list of everything that matches, books first, whichever plan or the inbox it is in. */
    void searchResults(LinearLayout out, List<Item> all) {
        List<Plan> plans = Learn.plans(a);
        List<Item> hit = Learn.search(all, plans, lq, lf);
        if (hit.isEmpty()) {
            TextView t = a.tv("Nothing matches. Try other words or the All filter.", 14, MainActivity.SUB, false);
            t.setPadding(a.dp(4), a.dp(10), a.dp(4), a.dp(8));
            out.addView(t);
            return;
        }
        TextView n = a.tv(hit.size() + (hit.size() == 1 ? " result" : " results"), 12, MainActivity.SUB, true);
        n.setPadding(a.dp(4), a.dp(2), 0, a.dp(8));
        out.addView(n);
        for (Item i : hit) out.addView(itemRow(i, Learn.plan(a, i.planId), a::renderList), a.lp(-1, -2, 0, 0, 0, 8));
    }

    void libraryBody(LinearLayout box, List<Item> all) {

        View rc = readingCard();
        if (rc != null) box.addView(rc, a.lp(-1, -2, 0, 0, 0, 6));

        listItems(box, all, "Books", false, "");
    }

    /** A titled list of items (open ones first, finished behind a toggle). */
    void listItems(LinearLayout box, List<Item> saved, String title, boolean paste, String none) {
        LinearLayout hdr = a.hrow();
        hdr.addView(a.label(title), new LinearLayout.LayoutParams(0, -2, 1f));
        if (paste) {
            TextView pt = a.tv("Paste a list", 13, Ds.ORANGE, true);
            pt.setPadding(a.dp(10), a.dp(18), a.dp(4), a.dp(4));
            pt.setOnClickListener(v -> pasteSheet(0, a::renderList));
            hdr.addView(pt);
        }
        box.addView(hdr);

        int open = 0, done = 0;
        for (Item i : saved) { if (i.done) done++; else open++; }
        if (saved.isEmpty()) {
            TextView t = a.tv(none, 14, MainActivity.SUB, false);
            t.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
            box.addView(t);
            return;
        }
        for (Item i : saved) if (!i.done) box.addView(itemRow(i, null, a::renderList), a.lp(-1, -2, 0, 0, 0, 8));
        if (open == 0) {
            TextView t = a.tv("All caught up", 14, MainActivity.SUB, false);
            t.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(8));
            box.addView(t);
        }
        if (done > 0) {
            TextView tg = a.tv((showDone ? "Hide " : "Show ") + done + " finished", 13, Ds.ORANGE, true);
            tg.setPadding(a.dp(4), a.dp(10), a.dp(4), a.dp(8));
            tg.setOnClickListener(v -> { showDone = !showDone; a.renderList(); });
            box.addView(tg);
            if (showDone) for (Item i : saved) if (i.done) box.addView(itemRow(i, null, a::renderList), a.lp(-1, -2, 0, 0, 0, 8));
        }
    }

    /** The Learn tab: every plan with its deadline. */
    void plans(LinearLayout box) {
        List<Plan> ps = Learn.plans(a);
        List<Item> all = Learn.items(a);
        List<Item> saved = new ArrayList<>();
        for (Item i : inbox(all)) if (!Learn.isBook(i)) saved.add(i);
        if (ps.isEmpty() && saved.isEmpty()) {
            LinearLayout e = a.col();
            e.setTag("empty");
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            e.addView(a.emptyMark());
            TextView t = a.tv("No learning plans yet", 22, MainActivity.TXT, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, a.dp(18), 0, a.dp(6));
            e.addView(t, new LinearLayout.LayoutParams(-1, -2));
            TextView s = a.tv("Many items, one deadline. The app tells you how much to do each day.", 15, MainActivity.SUB, false);
            s.setGravity(Gravity.CENTER);
            s.setPadding(a.dp(16), 0, a.dp(16), 0);
            e.addView(s, new LinearLayout.LayoutParams(-1, -2));
            e.addView(actionRow("📚", "Learning plan", "Many items with one deadline", () -> showPlanEditor(newPlan(), true), true), a.lp(-1, -2, 0, 26, 0, 10));
            e.addView(actionRow("📥", "Save for later", "A link or title to get to soon", this::saveOne, true), a.lp(-1, -2, 0, 0, 0, 10));
            box.addView(e, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        continueRow(box, all);
        ps.sort((x, y) -> Long.compare(x.deadline, y.deadline));
        for (Plan p : ps) box.addView(planCard(p, Learn.inPlan(all, p.id)), a.lp(-1, -2, 0, 0, 0, 14));
        if (!saved.isEmpty()) listItems(box, saved, "Saved for later", true, "");
    }

    /** Podcasts and tutorials that are pinned or already started: one tap carries on where they stopped. */
    void continueRow(LinearLayout box, List<Item> all) {
        List<Item> c = new ArrayList<>();
        for (Item i : all) if (!i.done && Learn.hasMedia(i) && (i.pinned || Learn.started(i))) c.add(i);
        if (c.isEmpty()) return;
        c.sort((x, y) -> x.pinned != y.pinned ? (x.pinned ? -1 : 1) : Long.compare(y.played, x.played));
        box.addView(a.label("Continue"), a.lp(-1, -2, 0, 0, 0, 0));
        for (int k = 0; k < Math.min(3, c.size()); k++) {
            Item it = c.get(k);
            Media m = it.mcur >= 0 && it.mcur < it.media.size() ? it.media.get(it.mcur) : null;
            String where = m != null && !m.k.equals("l") && m.pos > 5 ? "Continue from " + (m.pos >= 3600 ? m.pos / 3600 + ":" + String.format("%02d:%02d", m.pos / 60 % 60, m.pos % 60) : m.pos / 60 + ":" + String.format("%02d", m.pos % 60)) : Learn.TYPES[it.type % 6];
            box.addView(actionRow(it.pinned ? "📌" : Learn.EMO[it.type % 6], it.title, where, () -> a.startActivity(new Intent(a, MediaActivity.class).putExtra("id", it.id)), true), a.lp(-1, -2, 0, 0, 0, 8));
        }
        box.addView(new View(a), new LinearLayout.LayoutParams(-1, a.dp(8)));
    }

    /** Makes a card tappable with a light press effect. */
    View tappable(View v, Runnable go) {
        v.setClickable(true);
        v.setOnClickListener(x -> go.run());
        v.setOnTouchListener((x, ev) -> {
            int ac = ev.getActionMasked();
            if (ac == android.view.MotionEvent.ACTION_DOWN) x.setAlpha(0.72f);
            else if (ac == android.view.MotionEvent.ACTION_UP || ac == android.view.MotionEvent.ACTION_CANCEL) x.setAlpha(1f);
            return false;
        });
        return v;
    }

    /** Opens a tab (and, for the Library, a filter) from an Insights card. */
    void goTab(int tab, String filter) {
        Store.setNum(a, "tab", tab);
        if (filter != null) { lq = ""; lf = filter; }
        a.renderList();
    }

    View statCard(String big, String label, int numColor) {
        LinearLayout c = a.col();
        c.setBackground(a.rr(MainActivity.CARD, 24));
        c.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(16));
        c.addView(new PixelText(a, big, a.dp(4), numColor));
        c.addView(a.tv(label, 13, MainActivity.SUB, false), a.lp(-2, -2, 0, 12, 0, 0));
        return c;
    }

    /** The Insights tab: where things stand, in big block numbers. */
    void insights(LinearLayout box) {
        List<Item> all = Learn.items(a);
        int done = 0, todo = 0;
        for (Item i : all) { if (i.done) done++; else todo++; }
        int cds = Store.load(a).size();
        int due = a.dueToday();
        int plans = Learn.plans(a).size();
        String[][] st = {{String.valueOf(due), "due today"}, {String.valueOf(cds), "countdowns running"},
                {String.valueOf(todo), "items to go"}, {String.valueOf(done), "items finished"}};
        for (int i = 0; i < st.length; i += 2) {
            LinearLayout r = a.hrow();
            final int k = i;
            r.addView(tappable(statCard(st[i][0], st[i][1], i == 0 ? Ds.ORANGE : MainActivity.TXT), () -> goTab(k == 0 ? 0 : 2, null)), a.wt(0, 0, 5, 0));
            r.addView(tappable(statCard(st[i + 1][0], st[i + 1][1], MainActivity.TXT), () -> goTab(k == 0 ? 0 : 1, k == 0 ? null : "Finished")), a.wt(5, 0, 0, 0));
            box.addView(r, a.lp(-1, -2, 0, 0, 0, 10));
        }
        // finished items per day, last 14 days
        int[] perDay = new int[14];
        long dayMs = 24L * 3600 * 1000, nowMs = System.currentTimeMillis();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0);
        long startToday = cal.getTimeInMillis();
        int week = 0;
        for (Item i : all) if (i.done && i.doneAt > 0) {
            long back = (startToday + dayMs - 1 - i.doneAt) / dayMs;
            if (back >= 0 && back < 14) { perDay[13 - (int) back]++; if (back < 7) week++; }
        }
        LinearLayout act = a.col();
        act.setBackground(a.rr(MainActivity.CARD, 24));
        act.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(16));
        act.addView(a.tv("Finished, last 14 days", 14, MainActivity.SUB, true));
        LinearLayout big = a.hrow();
        big.setGravity(Gravity.BOTTOM);
        big.addView(new PixelText(a, String.valueOf(week), a.dp(6), MainActivity.TXT));
        big.addView(a.tv(week == 1 ? "item this week" : "items this week", 14, MainActivity.SUB, false), a.lp(-2, -2, 12, 0, 0, 2));
        act.addView(big, a.lp(-2, -2, 0, 12, 0, 14));
        MainActivity.BlockChart ch = new MainActivity.BlockChart(a);
        ch.set(perDay, Ds.ORANGE);
        act.addView(ch, new LinearLayout.LayoutParams(-1, a.dp(72)));
        box.addView(tappable(act, () -> goTab(1, "Finished")), a.lp(-1, -2, 0, 0, 0, 10));

        a.habits.insightsCard(box);

        // journal: entries per day, last 14 days, streak
        List<Entry> je = Journal.all(a);
        if (!je.isEmpty()) {
            int[] jd = new int[14];
            LocalDate td = LocalDate.now();
            int jweek = 0;
            for (Entry e : je) {
                long back = java.time.temporal.ChronoUnit.DAYS.between(e.day(), td);
                if (back >= 0 && back < 14) { jd[13 - (int) back]++; if (back < 7) jweek++; }
            }
            LinearLayout jc = a.col();
            jc.setBackground(a.rr(MainActivity.CARD, 24));
            jc.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(16));
            jc.addView(a.tv("Journal, last 14 days", 14, MainActivity.SUB, true));
            LinearLayout jb = a.hrow();
            jb.setGravity(Gravity.BOTTOM);
            jb.addView(new PixelText(a, String.valueOf(Journal.streak(je, td)), a.dp(6), Ds.ORANGE));
            LinearLayout jt = a.col();
            jt.addView(a.tv("day streak · best " + Journal.bestStreak(je), 14, MainActivity.SUB, false));
            jt.addView(a.tv(jweek + (jweek == 1 ? " entry" : " entries") + " this week · " + je.size() + " in all", 13, MainActivity.SUB, false));
            jb.addView(jt, a.lp(-2, -2, 12, 0, 0, 2));
            jc.addView(jb, a.lp(-2, -2, 0, 12, 0, 14));
            MainActivity.BlockChart jch = new MainActivity.BlockChart(a);
            jch.set(jd, Ds.ORANGE);
            jc.addView(jch, new LinearLayout.LayoutParams(-1, a.dp(72)));
            box.addView(tappable(jc, () -> goTab(4, null)), a.lp(-1, -2, 0, 0, 0, 10));
        }

        // learning plans: one row per plan, nearest deadline first (progress, pace, days left, notes written, items finished this week)
        List<Plan> pls = Learn.plans(a);
        if (!pls.isEmpty()) {
            pls.sort((x, y) -> Long.compare(x.deadline, y.deadline));
            LinearLayout pc = a.col();
            pc.setBackground(a.rr(MainActivity.CARD, 24));
            pc.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(8));
            pc.addView(a.tv("Learning plans", 14, MainActivity.SUB, true));
            LocalDate today = LocalDate.now();
            for (int i = 0; i < Math.min(4, pls.size()); i++) {
                Plan pl = pls.get(i);
                List<Item> its = Learn.inPlan(all, pl.id);
                Learn.Pace k = Learn.pace(pl, its, today);
                int notes = 0;
                for (Entry e : Journal.all(a)) if (e.plan == pl.id) notes++;
                int wk = 0;
                for (Item it : its) if (it.done && it.doneAt > 0 && startToday + dayMs - 1 - it.doneAt < 7 * dayMs) wk++;
                int acc = k.complete ? MainActivity.OK : k.overdue ? Ds.DANGER : ACC[pl.color % ACC.length];
                LinearLayout row = a.col();
                row.setPadding(0, a.dp(14), 0, a.dp(6));
                LinearLayout top = a.hrow();
                top.addView(a.tv(pl.emoji + "  " + pl.name, 16, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
                top.addView(a.tv(k.done + "/" + k.total, 15, acc, true));
                row.addView(top);
                MainActivity.Bar pb = new MainActivity.Bar(a);
                pb.set(k.frac, acc);
                row.addView(pb, a.lp(-1, a.dp(8), 0, 10, 0, 8));
                String status = k.complete ? "Done" : k.overdue ? "Past the deadline" : k.total == 0 ? "No items yet" : (k.behind >= 1 ? "Behind by " + k.behind : "On track") + " · " + k.daysLeft + (k.daysLeft == 1 ? " day left" : " days left");
                String extra = (wk > 0 ? " · " + wk + " this week" : "") + (notes > 0 ? " · " + notes + (notes == 1 ? " note" : " notes") : "");
                row.addView(a.tv(status + extra, 12, k.behind >= 1 && !k.complete ? Ds.DANGER : MainActivity.SUB, false));
                final int pid = pl.id;
                tappable(row, () -> showPlan(pid));
                pc.addView(row);
            }
            if (pls.size() > 4) {
                TextView more = a.tv("All " + pls.size() + " plans", 13, Ds.ORANGE, true);
                more.setPadding(0, a.dp(10), 0, a.dp(6));
                tappable(more, () -> goTab(2, null));
                pc.addView(more);
            }
            box.addView(pc, a.lp(-1, -2, 0, 0, 0, 10));
        }

        // next up: the three nearest countdowns
        java.util.List<Cd> cds2 = new java.util.ArrayList<>(Store.load(a));
        java.time.LocalDateTime nowT = java.time.LocalDateTime.now();
        cds2.removeIf(x -> Calc.of(x, nowT).passed);
        cds2.sort((x, y) -> Long.compare(Calc.of(x, nowT).rest.toMinutes(), Calc.of(y, nowT).rest.toMinutes()));
        if (!cds2.isEmpty()) {
            LinearLayout nx = a.col();
            nx.setBackground(a.rr(MainActivity.CARD, 24));
            nx.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(10));
            nx.addView(a.tv("Next up", 14, MainActivity.SUB, true));
            for (int i = 0; i < Math.min(3, cds2.size()); i++) {
                Cd c = cds2.get(i);
                Calc k = Calc.of(c, nowT);
                LinearLayout row = a.hrow();
                tappable(row, () -> a.showEditor(c, false));
                row.setPadding(0, a.dp(12), 0, a.dp(4));
                row.addView(a.tv(c.emoji + "  " + c.label, 16, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(a.tv(k.today ? "Today" : k.days > 0 ? k.days + "d" : k.hours + "h", 16, ACC[c.color % ACC.length], true));
                nx.addView(row);
            }
            box.addView(nx, a.lp(-1, -2, 0, 0, 0, 10));
        }
        LinearLayout hero = a.col();
        hero.setBackground(a.rr(MainActivity.CARD, 24));
        hero.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(18));
        int total = done + todo;
        hero.addView(a.tv("Library progress", 14, MainActivity.SUB, true));
        hero.addView(new PixelText(a, total == 0 ? "0%" : (done * 100 / total) + "%", a.dp(6), MainActivity.TXT), a.lp(-2, -2, 0, 12, 0, 12));
        MainActivity.Bar bar = new MainActivity.Bar(a);
        bar.set(total == 0 ? 0 : done / (float) total, Ds.ORANGE);
        hero.addView(bar, new LinearLayout.LayoutParams(-1, a.dp(10)));
        tappable(hero, () -> goTab(1, null));
        hero.addView(a.tv(plans + (plans == 1 ? " learning plan" : " learning plans"), 13, MainActivity.SUB, false), a.lp(-2, -2, 0, 12, 0, 0));
        box.addView(hero, new LinearLayout.LayoutParams(-1, -2));
    }

    void emptyLibrary(LinearLayout box) {
        LinearLayout e = a.col();
        e.setTag("empty");
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.addView(a.emptyMark());
        TextView t = a.tv("Your library is empty", 22, MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, a.dp(18), 0, a.dp(6));
        e.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = a.tv("Open a PDF or EPUB, add its audiobook or let the app read it aloud.", 15, MainActivity.SUB, false);
        s.setGravity(Gravity.CENTER);
        s.setPadding(a.dp(16), 0, a.dp(16), 0);
        e.addView(s, new LinearLayout.LayoutParams(-1, -2));
        e.addView(actionRow("📖", "Read a book", "Open a PDF or EPUB, add its audiobook link", () -> newBook(0), true), a.lp(-1, -2, 0, 26, 0, 10));
        e.addView(actionRow("🎧", "Book with its audiobook", "Sync the audio to the pages", () -> newBook(1), true), a.lp(-1, -2, 0, 0, 0, 10));
        e.addView(actionRow("🔊", "Read it aloud for me", "No audiobook? The app reads it to you", () -> newBook(2), true), a.lp(-1, -2, 0, 0, 0, 10));
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
    }

    void saveOne() {
        Item it = new Item();
        it.type = 0;
        it.mins = Learn.MINS[0];
        itemSheet(it, true, a::renderList, false);
    }

    // ====================== add sheet ======================
    void addSheet() { a.showAdd(1, false); }

    void addRows(LinearLayout box, Dialog[] d, boolean planFirst) {
        View book = actionRow("📖", "Read a book", "Open a PDF or EPUB, add its audiobook link", () -> { d[0].dismiss(); newBook(0); }, false);
        View plan = actionRow("📚", "Learning plan", "Many items with one deadline", () -> { d[0].dismiss(); showPlanEditor(newPlan(), true); }, false);
        if (planFirst) { box.addView(plan); box.addView(book); } else { box.addView(book); box.addView(plan); }
        box.addView(actionRow("📥", "Save for later", "A link or title to get to soon", () -> { d[0].dismiss(); saveOne(); }, false));
        box.addView(actionRow("📋", "Paste a list", "Many titles at once, one per line", () -> { d[0].dismiss(); pasteSheet(0, a::renderList); }, false));
    }

    /** Pick a PDF first, then confirm the title and audio link, then open the reader. */
    int bookMode;   // 0 plain, 1 pick the audiobook next, 2 read aloud: consumed by the next itemSheet

    void newBook() { newBook(0); }

    void newBook(int mode) {
        a.pickPdf((uri, name) -> {
            Item it = new Item();
            it.type = 0;
            it.mins = Learn.MINS[0];
            it.pdf = uri;
            it.pdfName = name;
            it.title = name.replaceFirst("(?i)\\.pdf$", "").replace('_', ' ').trim();
            bookMode = mode;
            itemSheet(it, true, () -> {
                Store.setNum(a, "tab", 1);
                a.showHome();
                a.startActivity(new Intent(a, ReaderActivity.class).putExtra("id", it.id));
            }, false);
        });
    }

    /** The card at the top of home: the book you were last reading, with play/pause for its audio. */
    View readingCard() {
        Item pick = null;
        int last = Store.num(a, "lastBook", -1);
        for (Item i : Learn.items(a)) {
            if (i.pdf.isEmpty() || i.done) continue;
            if (i.id == last) { pick = i; break; }
            if (pick == null || (pick.page == 0 && i.page > 0)) pick = i;
        }
        if (pick == null) return null;
        final Item it = pick;
        int acc = ACC[3];
        LinearLayout card = a.col();
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a.alpha(acc, 0x44), MainActivity.CARD, MainActivity.CARD});
        bg.setCornerRadius(a.dp(26));
        card.setBackground(bg);
        card.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16));
        card.addView(a.tv("CONTINUE READING", 11, acc, true));
        TextView nm = a.tv(it.title, 18, MainActivity.TXT, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        nm.setPadding(0, a.dp(6), 0, 0);
        card.addView(nm);
        float frac = it.pages > 1 ? (float) it.page / (it.pages - 1) : 0;
        card.addView(a.tv(it.pages > 0 ? "Page " + (it.page + 1) + " of " + it.pages + " · " + Math.round(frac * 100) + "%" : "Not started", 13, MainActivity.SUB, false));
        MainActivity.Bar bar = new MainActivity.Bar(a);
        bar.set(frac, acc);
        card.addView(bar, a.lp(-1, a.dp(6), 0, 12, 0, 14));
        LinearLayout btns = a.hrow();
        TextView read = a.button(it.page > 0 ? "Continue reading" : "Start reading", acc, MainActivity.DARK);
        read.setOnClickListener(v -> a.startActivity(new Intent(a, ReaderActivity.class).putExtra("id", it.id)));
        btns.addView(read, a.wt(0, 0, 0, 0));
        card.addView(btns);
        return card;
    }

    Plan newPlan() {
        Plan p = new Plan();
        p.id = Learn.nextPlanId(Learn.plans(a));
        p.start = LocalDate.now().toEpochDay();
        p.deadline = LocalDate.now().plusDays(180).toEpochDay();
        p.color = p.id % ACC.length;
        return p;
    }

    // ====================== plan screen ======================
    void showPlan(int planId) {
        Plan p = planId == 0 ? null : Learn.plan(a, planId);
        if (planId != 0 && p == null) { a.showHome(); return; }
        a.screen = 3;
        curPlan = planId;
        a.root.removeAllViews();
        LinearLayout page = a.col();
        LinearLayout bar = (LinearLayout) a.topBar(p == null ? "Inbox" : p.emoji + " " + p.name);
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));   // a spacer: a wrap-content View would take the whole screen height
        if (p != null) {
            TextView edit = a.tv("Edit", 14, Ds.ORANGE, true);
            edit.setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9));
            edit.setBackground(a.rr(a.alpha(Ds.ORANGE, 0x22), 14));
            edit.setOnClickListener(v -> showPlanEditor(p, false));
            bar.addView(edit);
        }
        page.addView(bar);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout c = a.col();
        c.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(120));
        LinearLayout summary = a.col(), list = a.col(), notes = a.col();
        c.addView(summary);
        c.addView(list);
        c.addView(notes);
        sv.addView(c);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        a.root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            List<Plan> ps = Learn.plans(a);
            Plan pl = null;
            for (Plan x : ps) if (x.id == planId) pl = x;
            List<Item> its = planId == 0 ? inbox(Learn.items(a)) : Learn.inPlan(Learn.items(a), planId);
            fillSummary(summary, pl, its);
            fillList(list, its, pl, fill[0]);
            if (planId != 0) a.journal.planNotes(notes, planId);
        };
        fill[0].run();

        LinearLayout btns = a.hrow();
        TextView add = a.button("+ Add item", Ds.ORANGE, MainActivity.DARK), paste = a.button("Paste list", MainActivity.CARD2, MainActivity.TXT);
        add.setOnClickListener(v -> {
            Item it = new Item();
            it.planId = planId;
            it.type = 0;
            it.mins = Learn.MINS[0];
            itemSheet(it, true, fill[0], false);
        });
        paste.setOnClickListener(v -> pasteSheet(planId, fill[0]));
        btns.addView(add, a.wt(0, 0, 6, 0));
        btns.addView(paste, a.wt(6, 0, 0, 0));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        bp.setMargins(a.dp(20), 0, a.dp(20), a.dp(20));
        btns.setBackground(a.rr(MainActivity.BG, 18));
        a.root.addView(btns, bp);
    }

    void fillSummary(LinearLayout box, Plan p, List<Item> its) {
        box.removeAllViews();
        if (p == null) {
            int open = 0;
            for (Item i : its) if (!i.done) open++;
            TextView t = a.tv(its.isEmpty() ? "Nothing saved yet. In Spotify, YouTube or your browser, tap Share and choose Lockin."
                    : open + " waiting. Tap an item to move it into a plan.", 14, MainActivity.SUB, false);
            t.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(14));
            box.addView(t);
            return;
        }
        Learn.Pace k = Learn.pace(p, its, LocalDate.now());
        int acc = k.complete ? MainActivity.OK : ACC[p.color % ACC.length];
        LinearLayout card = a.col();
        card.setBackground(a.rr(MainActivity.CARD, 22));
        card.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16));
        SpannableStringBuilder b = new SpannableStringBuilder();
        a.part(b, String.valueOf(k.done), 2.6f, acc, "of " + k.total + " done");
        TextView big = a.tv("", 15, MainActivity.TXT, false);
        big.setText(b);
        card.addView(big);
        MainActivity.Bar bar = new MainActivity.Bar(a);
        bar.set(k.frac, acc);
        card.addView(bar, a.lp(-1, a.dp(8), 0, 12, 0, 0));
        TextView h = a.tv(k.headline, 17, k.overdue ? Ds.DANGER : MainActivity.TXT, true);
        h.setPadding(0, a.dp(12), 0, 0);
        card.addView(h);
        String line = (k.sub.isEmpty() ? "" : k.sub + "\n") + "Deadline " + a.fmt(LocalDate.ofEpochDay(p.deadline))
                + (k.complete ? "" : " · " + k.daysLeft + " days left");
        card.addView(a.tv(line, 13, MainActivity.SUB, false));
        box.addView(card, a.lp(-1, -2, 0, 0, 0, 6));
    }

    void fillList(LinearLayout box, List<Item> its, Plan p, Runnable refresh) {
        box.removeAllViews();
        if (its.isEmpty()) {
            final int pid = p == null ? 0 : p.id;
            box.addView(a.learn.actionRow("➕", "Add an item", "A book, video or task for this plan", () -> {
                Item it = new Item();
                it.planId = pid;
                it.type = 0;
                it.mins = Learn.MINS[0];
                itemSheet(it, true, refresh, false);
            }, false), a.lp(-1, -2, 0, 4, 0, 8));
            box.addView(a.learn.actionRow("📋", "Paste a list", "Many items at once, one per line",
                    () -> pasteSheet(pid, refresh), false), a.lp(-1, -2, 0, 0, 0, 8));
            return;
        }
        boolean any = false;
        for (Item i : its) if (!i.done) { box.addView(itemRow(i, p, refresh), a.lp(-1, -2, 0, 0, 0, 8)); any = true; }
        boolean doneHdr = false;
        for (Item i : its) if (i.done) {
            if (!doneHdr) { box.addView(a.label("Done")); doneHdr = true; }
            box.addView(itemRow(i, p, refresh), a.lp(-1, -2, 0, 0, 0, 8));
        }
        if (!any && p == null) { /* inbox all done */ }
    }

    View itemRow(Item it, Plan p, Runnable refresh) {
        int acc = p == null ? ACC[0] : ACC[p.color % ACC.length];
        LinearLayout r = a.hrow();
        r.setBackground(a.rr(MainActivity.CARD, 24));
        r.setPadding(a.dp(14), a.dp(14), a.dp(16), a.dp(14));

        FrameLayout chk = new FrameLayout(a);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(a.dp(10));
        if (it.done) g.setColor(Ds.ORANGE);
        else g.setStroke(a.dp(2), Ds.KNOB_OFF);
        chk.setBackground(g);
        if (it.done) chk.addView(a.ico(3, MainActivity.DARK, 22), new FrameLayout.LayoutParams(a.dp(22), a.dp(22), Gravity.CENTER));
        chk.setOnClickListener(v -> { Learn.setDone(a, it.id, !it.done); refresh.run(); });
        r.addView(chk, a.lp(a.dp(30), a.dp(30), 0, 0, 12, 0));

        LinearLayout n = a.col();
        TextView t = a.tv(it.title, 16, it.done ? MainActivity.SUB : MainActivity.TXT, false);
        if (it.done) t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        n.addView(t);
        String sub = Learn.TYPES[it.type % 6] + " · about " + Learn.fmtMins(it.mins);
        if (it.pages > 0) sub += " · page " + (it.page + 1) + " of " + it.pages;
        else if (!it.url.isEmpty()) sub += " · " + host(it.url);
        TextView s = a.tv(sub, 12, MainActivity.SUB, false);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        n.addView(s);
        r.addView(n, a.wt(0, 0, 8, 0));

        if (!it.pdf.isEmpty() && !it.done) {
            TextView o = a.tv(it.page > 0 ? "Continue" : "Read", 13, MainActivity.DARK, true);
            o.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
            o.setBackground(a.rr(acc, 12));
            o.setOnClickListener(v -> a.startActivity(new Intent(a, ReaderActivity.class).putExtra("id", it.id)));
            r.addView(o);
        } else if (Learn.hasMedia(it) && !it.done) {
            TextView o = a.tv(!it.video.isEmpty() ? "Watch" : "Play", 13, MainActivity.DARK, true);
            o.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
            o.setBackground(a.rr(acc, 12));
            o.setOnClickListener(v -> a.startActivity(new Intent(a, MediaActivity.class).putExtra("id", it.id)));
            r.addView(o);
        } else if (!it.url.isEmpty() && !it.done) {
            TextView o = a.tv("Open", 13, acc, true);
            o.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
            o.setBackground(a.rr(a.alpha(acc, 0x22), 12));
            o.setOnClickListener(v -> open(it.url));
            r.addView(o);
        }
        r.setOnClickListener(v -> itemSheet(it, false, refresh, false));
        return r;
    }

    // ====================== item sheet ======================
    void itemSheet(Item it, boolean isNew, Runnable after, boolean fromShare) {
        LinearLayout b = a.col();
        EditText title = field("Title (e.g. Grit)", it.title, false);
        EditText url = field("Link to save (optional)", it.url, false);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        b.addView(title, new LinearLayout.LayoutParams(-1, a.dp(52)));
        // Books and audiobooks use files, so an empty link field is hidden for them

        int[] type = {Learn.CAT_TYPE[Learn.catOf(it.type % 6)]}, mins = {it.mins > 0 ? it.mins : Learn.MINS[it.type % 6]}, pid = {it.planId};
        LinearLayout mbox = a.col();
        Runnable[] drawMins = new Runnable[1];
        drawMins[0] = () -> {
            mbox.removeAllViews();
            LinearLayout st = a.stepper("Time", "Rough estimate", mins[0], 5, 3000, 5, " min", x -> mins[0] = x);
            st.setBackground(a.rr(MainActivity.CARD2, 18));
            mbox.addView(st);
        };
        b.addView(a.tv("Type", 13, MainActivity.SUB, true), a.lp(-1, -2, 4, 14, 0, 6));
        Runnable[] applyCat = new Runnable[1];
        b.addView(pills(typeLabels(), Learn.catOf(type[0]), i -> {
            int t = Learn.CAT_TYPE[i];
            if (mins[0] == Learn.MINS[type[0]]) { mins[0] = Learn.MINS[t]; type[0] = t; drawMins[0].run(); }
            else type[0] = t;
            if (applyCat[0] != null) applyCat[0].run();
        }));
        b.addView(mbox, a.lp(-1, -2, 0, 12, 0, 0));
        drawMins[0].run();

        String[] pdf = {it.pdf}, pdfName = {it.pdfName};
        Runnable[] afterPdf = new Runnable[1];   // the audio section reacts when the PDF changes (read aloud needs it)
        LinearLayout pbox = a.col();
        Runnable[] drawPdf = new Runnable[1];
        drawPdf[0] = () -> {
            pbox.removeAllViews();
            boolean has = !pdf[0].isEmpty();
            TextView val = a.tv(has ? "Change" : "Attach", 14, Ds.ORANGE, true);
            LinearLayout row = a.row("Book to read here (PDF or EPUB)", has ? pdfName[0] : "Read it in the paper-style reader", val, v -> a.pickPdf((uri, name) -> {
                pdf[0] = uri;
                pdfName[0] = name;
                if (title.getText().toString().trim().isEmpty()) title.setText(name.replaceFirst("(?i)\\.pdf$", "").replace('_', ' '));
                drawPdf[0].run();
                if (afterPdf[0] != null) afterPdf[0].run();
            }));
            row.setBackground(a.rr(MainActivity.CARD2, 18));
            pbox.addView(row);
            if (has) {
                TextView rm = a.tv("Remove PDF", 13, Ds.DANGER, true);
                rm.setPadding(a.dp(4), a.dp(10), a.dp(4), a.dp(2));
                rm.setOnClickListener(v -> { pdf[0] = ""; pdfName[0] = ""; drawPdf[0].run(); if (afterPdf[0] != null) afterPdf[0].run(); });
                pbox.addView(rm);
            }
        };
        drawPdf[0].run();
        b.addView(pbox, a.lp(-1, -2, 0, 14, 0, 0));

        String[] aud = {it.audio}, audName = {it.audioName};
        // read aloud: preparing the book's text. A changed or new PDF is prepared under a temporary id and moved to the item's id on Save.
        boolean[] speak = {it.speak && it.audio.isEmpty()}, prepping = {false}, swGuard = {false};
        boolean[][] prepCancel = {null};
        String[] prepFor = {speak[0] && !it.pdf.isEmpty() ? it.pdf : ""};
        int[] prepId = {0};
        TextView[] speakSub = {null};
        android.widget.Switch[] speakSw = {null};
        TextView[] saveBtn = {null};
        Runnable[] drawAud = new Runnable[1];
        Runnable[] startPrepR = new Runnable[1];
        Runnable startPrep = () -> startPrepR[0].run();
        Runnable[] cancelPrepR = new Runnable[1];
        Runnable[] saveState = new Runnable[1];   // Save is greyed out and says 'Preparing N%' while the book is being read
        int[] prepPct = {0};
        cancelPrepR[0] = () -> {
            if (prepCancel[0] != null) prepCancel[0][0] = true;
            prepCancel[0] = null;
            if (prepping[0]) { prepping[0] = false; saveState[0].run(); }
        };
        Runnable bookPhase = () -> {
            final String uri = pdf[0];
            final boolean samePdf = !isNew && uri.equals(it.pdf);
            if (samePdf && BookText.ready(a, it.id)) { prepFor[0] = ""; prepId[0] = 0; if (speakSub[0] != null) speakSub[0].setText("Ready. Read aloud in a natural voice."); return; }
            if (prepFor[0].equals(uri) && prepId[0] > 0 && BookText.ready(a, prepId[0])) { if (speakSub[0] != null) speakSub[0].setText("Ready. Read aloud in a natural voice."); return; }
            if (prepId[0] == 0) prepId[0] = samePdf ? it.id : 900000 + (int) (System.currentTimeMillis() % 90000);
            final int fid = prepId[0];
            final boolean[] cancel = {false};
            prepCancel[0] = cancel;
            prepping[0] = true; prepPct[0] = 0;
            if (speakSub[0] != null) speakSub[0].setText("Getting the book ready… 0%");
            saveState[0].run();
            new Thread(() -> {
                try {
                    Item tmp = new Item();
                    tmp.id = fid; tmp.pdf = uri;
                    BookIndex bi = BookText.extract(a, tmp, pc -> a.runOnUiThread(() -> {
                        if (cancel[0]) return;
                        prepPct[0] = pc;
                        if (speakSub[0] != null) speakSub[0].setText("Getting the book ready… " + pc + "%");
                        saveState[0].run();
                    }), cancel);
                    final boolean scanned = BookText.looksScanned(bi);
                    a.runOnUiThread(() -> {
                        if (cancel[0]) return;
                        prepping[0] = false; prepCancel[0] = null;
                        if (scanned) {
                            Toast.makeText(a, "This PDF is made of page pictures, so there is no text to read aloud.", Toast.LENGTH_LONG).show();
                            speak[0] = false;
                            if (speakSw[0] != null) { swGuard[0] = true; speakSw[0].setChecked(false); swGuard[0] = false; }
                            if (speakSub[0] != null) speakSub[0].setText("Read aloud in a natural voice (no audio file needed)");
                        } else {
                            prepFor[0] = uri;
                            if (speakSub[0] != null) speakSub[0].setText("Ready. Read aloud in a natural voice.");
                        }
                        saveState[0].run();
                    });
                } catch (Exception e) {
                    a.runOnUiThread(() -> {
                        if (cancel[0]) return;
                        prepping[0] = false; prepCancel[0] = null; speak[0] = false;
                        Toast.makeText(a, "Couldn't read this PDF's text.", Toast.LENGTH_LONG).show();
                        if (speakSw[0] != null) { swGuard[0] = true; speakSw[0].setChecked(false); swGuard[0] = false; }
                        if (speakSub[0] != null) speakSub[0].setText("Read aloud in a natural voice (no audio file needed)");
                        saveState[0].run();
                    });
                }
            }, "prepare-book").start();
        };
        // Read aloud uses only the natural voice. It is fetched in the background (a service, with a notification): nothing here waits for it.
        // Save only waits for the book's own text.
        startPrepR[0] = () -> {
            if (!NaturalVoice.installed(a) && !NaturalVoice.downloading) {
                NaturalVoice.startDownload(a, NaturalVoice.current(a));
                Toast.makeText(a, "Downloading the natural voice in the background", Toast.LENGTH_SHORT).show();
            }
            bookPhase.run();
        };
        LinearLayout abox = a.col();
        drawAud[0] = () -> {
            abox.removeAllViews();
            boolean has = !aud[0].isEmpty();
            TextView val = a.tv(has ? "Change" : "Attach", 14, Ds.ORANGE, true);
            LinearLayout row = a.row("Audio file from your phone", has ? audName[0] : "Best: m4b or m4a. Also mp3, aac, ogg, opus, wav, flac", val, v -> a.pickAudio((uri, name) -> {
                aud[0] = uri;
                audName[0] = name;
                drawAud[0].run();
            }));
            row.setBackground(a.rr(MainActivity.CARD2, 18));
            abox.addView(row);
            if (has) {
                speak[0] = false;
                cancelPrepR[0].run();
                TextView rm = a.tv("Remove audio file", 13, Ds.DANGER, true);
                rm.setPadding(a.dp(4), a.dp(10), a.dp(4), a.dp(2));
                rm.setOnClickListener(v -> { aud[0] = ""; audName[0] = ""; drawAud[0].run(); });
                abox.addView(rm);
            } else if (Learn.catOf(type[0]) == 0) {
                // no audio file: the phone can read the book aloud instead. Turning it on prepares the book (its text), with a counter; Save waits for it.
                android.widget.Switch sw = new android.widget.Switch(a);
                a.tint(sw);
                sw.setChecked(speak[0]);
                LinearLayout srow = a.row("Read it aloud for me", speak[0] && !prepping[0] ? "Ready. Read aloud in a natural voice." : prepping[0] ? "Getting the book ready…" : "Read aloud in a natural voice (no audio file needed)", sw, v -> sw.toggle());
                srow.setBackground(a.rr(MainActivity.CARD2, 18));
                speakSub[0] = (TextView) ((LinearLayout) srow.getChildAt(0)).getChildAt(1);
                sw.setOnCheckedChangeListener((cb, on) -> {
                    if (swGuard[0]) return;
                    if (on) {
                        if (pdf[0].isEmpty()) { Toast.makeText(a, "Attach the PDF first", Toast.LENGTH_SHORT).show(); swGuard[0] = true; sw.setChecked(false); swGuard[0] = false; return; }
                        speak[0] = true;
                        startPrep.run();
                    } else {
                        speak[0] = false;
                        cancelPrepR[0].run();
                        speakSub[0].setText("Read aloud in a natural voice (no audio file needed)");
                    }
                });
                speakSw[0] = sw;
                abox.addView(srow, a.lp(-1, -2, 0, 8, 0, 0));
            }
        };
        afterPdf[0] = () -> {
            cancelPrepR[0].run();
            if (pdf[0].isEmpty()) speak[0] = false;
            else if (speak[0] && aud[0].isEmpty()) startPrep.run();
            drawAud[0].run();
        };
        drawAud[0].run();
        int mode = bookMode;
        bookMode = 0;
        if (mode == 2 && speakSw[0] != null) speakSw[0].setChecked(true);
        if (mode == 1) a.h.post(() -> a.pickAudio((uri, name) -> { aud[0] = uri; audName[0] = name; drawAud[0].run(); }));
        b.addView(abox, a.lp(-1, -2, 0, 10, 0, 0));

        // Podcast: any number of audio files, videos and links. Tutorial: any number of videos and links. (Book: the PDF/audio rows above.)
        java.util.List<Media> ml = new java.util.ArrayList<>(it.media);
        LinearLayout lbox = a.col();
        Runnable[] drawM = new Runnable[1];
        java.util.function.BiConsumer<String, String> addPicked = (kind, mime) -> a.pickFile(mime, (uri, name) -> {
            ml.add(new Media(kind, uri, name));
            if (title.getText().toString().trim().isEmpty()) title.setText(name.replaceFirst("(?i)\\.[a-z0-9]{2,4}$", "").replace('_', ' '));
            drawM[0].run();
        });
        drawM[0] = () -> {
            lbox.removeAllViews();
            int c = Learn.catOf(type[0]);
            if (c == 0) return;
            String[][] kinds = c == 1 ? new String[][]{{"a", "Audio files", "Add an audio file", "audio/*"}, {"v", "Videos", "Add a video", "video/*"}}
                    : new String[][]{{"v", "Videos", "Add a video", "video/*"}};
            for (String[] kd : kinds) {
                boolean any = false;
                for (Media m : ml) if (m.k.equals(kd[0])) any = true;
                if (any) lbox.addView(a.tv(kd[1], 13, MainActivity.SUB, true), a.lp(-1, -2, 4, 14, 0, 6));
                for (Media m : ml) if (m.k.equals(kd[0])) lbox.addView(mediaRow(m, ml, drawM[0]), a.lp(-1, -2, 0, 0, 0, 6));
                TextView plus = a.tv("+", 20, Ds.ORANGE, true);
                LinearLayout row = a.row(kd[2], kd[0].equals("v") ? "From your phone: mp4, mkv, webm. Add as many as you like" : "From your phone. Add as many as you like", plus, v -> addPicked.accept(kd[0], kd[3]));
                row.setBackground(a.rr(MainActivity.CARD2, 18));
                lbox.addView(row, a.lp(-1, -2, 0, any ? 0 : 10, 0, 0));
            }
            boolean anyL = false;
            for (Media m : ml) if (m.k.equals("l")) anyL = true;
            if (anyL) lbox.addView(a.tv("Links", 13, MainActivity.SUB, true), a.lp(-1, -2, 4, 14, 0, 6));
            for (Media m : ml) if (m.k.equals("l")) lbox.addView(mediaRow(m, ml, drawM[0]), a.lp(-1, -2, 0, 0, 0, 6));
        };
        b.addView(lbox, a.lp(-1, -2, 0, 0, 0, 0));
        TextView linkHead = a.tv("Link", 13, MainActivity.SUB, true);
        b.addView(linkHead, a.lp(-1, -2, 4, 14, 0, 6));
        b.addView(url, new LinearLayout.LayoutParams(-1, a.dp(52)));
        TextView addLink = a.button("+ Add link", MainActivity.CARD2, Ds.ORANGE);
        Runnable doAddLink = () -> {
            String u = fixUrl(url.getText().toString());
            if (u.isEmpty()) return;
            ml.add(new Media("l", u, ""));
            url.setText("");
            drawM[0].run();
        };
        addLink.setOnClickListener(v -> doAddLink.run());
        b.addView(addLink, a.lp(-1, -2, 0, 8, 0, 0));
        applyCat[0] = () -> {
            int c = Learn.catOf(type[0]);
            pbox.setVisibility(c == 0 ? View.VISIBLE : View.GONE);
            abox.setVisibility(c == 0 ? View.VISIBLE : View.GONE);   // the PDF's audiobook / read aloud; podcasts use the lists below
            if (c != 0) cancelPrepR[0].run();
            drawAud[0].run();
            drawM[0].run();
            boolean showUrl = !(c == 0 && url.getText().toString().trim().isEmpty());
            url.setVisibility(showUrl ? View.VISIBLE : View.GONE);
            linkHead.setVisibility(showUrl ? View.VISIBLE : View.GONE);
            addLink.setVisibility(c != 0 ? View.VISIBLE : View.GONE);
            url.setHint(c != 0 ? "Paste a YouTube link (it plays with its transcript) or any link" : "Link to save (optional)");
            linkHead.setText(c != 0 ? "Add a link" : "Link");
        };
        applyCat[0].run();

        List<Plan> ps = Learn.plans(a);
        ps.sort((x, y) -> Long.compare(x.deadline, y.deadline));
        if (!ps.isEmpty()) {
            String[] names = new String[ps.size() + 1];
            names[0] = "Inbox";
            int cur = 0;
            for (int i = 0; i < ps.size(); i++) { names[i + 1] = ps.get(i).emoji + " " + ps.get(i).name; if (ps.get(i).id == it.planId) cur = i + 1; }
            b.addView(a.tv("Where", 13, MainActivity.SUB, true), a.lp(-1, -2, 4, 14, 0, 6));
            b.addView(pills(names, cur, i -> pid[0] = i == 0 ? 0 : ps.get(i - 1).id));
        }

        Dialog[] d = new Dialog[1];
        boolean[] saved = {false};
        LinearLayout btns = a.hrow();
        TextView save = a.button(isNew ? "Save" : "Save changes", Ds.ORANGE, MainActivity.DARK);
        saveBtn[0] = save;
        saveState[0] = () -> {
            save.setEnabled(!prepping[0]);
            save.setAlpha(prepping[0] ? 0.55f : 1f);
            save.setText(prepping[0] ? "Preparing " + prepPct[0] + "%" : isNew ? "Save" : "Save changes");
        };
        save.setOnClickListener(v -> {
            if (prepping[0]) return;
            String ti = title.getText().toString().trim(), u = fixUrl(url.getText().toString());
            if (ti.isEmpty() && !u.isEmpty()) ti = host(u);
            if (ti.isEmpty() && Learn.catOf(type[0]) != 0) for (Media m : ml) if (!m.n.isEmpty()) { ti = m.n.replaceFirst("(?i)\\.[a-z0-9]{2,4}$", ""); break; }
            if (ti.isEmpty()) { Toast.makeText(a, "Add a title", Toast.LENGTH_SHORT).show(); return; }
            it.title = ti;
            it.url = u;
            it.type = type[0];
            int cat = Learn.catOf(type[0]);
            if (cat != 0) {
                pdf[0] = ""; pdfName[0] = ""; speak[0] = false;
                doAddLink.run();   // a link typed but not added yet is kept
                if (cat == 2) ml.removeIf(m -> m.k.equals("a"));
                it.media = new java.util.ArrayList<>(ml);
                it.syncPrimary();
                aud[0] = it.audio; audName[0] = it.audioName;
                u = it.url;
                if (ti.isEmpty() && !u.isEmpty()) { ti = host(u); it.title = ti; }
            } else {
                it.media = new java.util.ArrayList<>();
                it.video = ""; it.videoName = "";
            }
            it.mins = mins[0];
            it.planId = pid[0];
            boolean changedPdf = !pdf[0].equals(it.pdf);
            if (changedPdf) Store.sp(a).edit().remove("syncMismatch_" + it.id).apply();
            boolean prepared = speak[0] && aud[0].isEmpty() && prepFor[0].equals(pdf[0]) && prepId[0] > 0;
            if (changedPdf) { it.page = 0; it.pages = 0; it.sync = ""; if (!isNew) BookText.forget(a, it.id); }
            it.pdf = pdf[0];
            it.pdfName = pdfName[0];
            if (!aud[0].equals(it.audio)) { Store.sp(a).edit().remove("syncMismatch_" + it.id).apply(); it.apos = 0; it.sync = ""; BookText.clearAudioData(a, it.id); }
            it.audio = aud[0];
            it.audioName = audName[0];
            it.speak = speak[0] && aud[0].isEmpty() && !pdf[0].isEmpty();
            if (isNew) { it.id = Learn.nextItemId(Learn.items(a)); it.added = System.currentTimeMillis(); }
            if (prepared && prepId[0] != it.id) { BookText.adopt(a, prepId[0], it.id); prepId[0] = 0; }   // the prepared text now belongs to this item
            else if (it.speak && prepId[0] > 0 && prepId[0] == it.id) prepId[0] = 0;
            Learn.upsert(a, it);
            saved[0] = true;
            d[0].dismiss();
            if (fromShare) { Toast.makeText(a, "Saved to " + (pid[0] == 0 ? "Inbox" : "your plan"), Toast.LENGTH_SHORT).show(); a.finish(); }
            else if (after != null) after.run();
        });
        if (!isNew) {
            TextView del = a.button("Delete", a.alpha(Ds.DANGER, 0x33), Ds.DANGER);
            del.setOnClickListener(v -> a.confirm("Delete item?", "“" + it.title + "” will be removed.", "Delete", () -> {
                List<Item> all = Learn.items(a);
                all.removeIf(x -> x.id == it.id);
                Learn.saveItems(a, all);
                d[0].dismiss();
                if (after != null) after.run();
            }));
            btns.addView(del, a.wt(0, 0, 6, 0));
            btns.addView(save, a.wt(6, 0, 0, 0));
        } else btns.addView(save, a.wt(0, 0, 0, 0));
        b.addView(btns, a.lp(-1, -2, 0, 18, 0, 0));
        d[0] = a.sheet(!isNew ? "Edit item" : it.pdf.isEmpty() ? "Save for later" : "New book", b);
        d[0].setOnDismissListener(x -> {
            cancelPrepR[0].run();
            if (prepId[0] >= 900000 && prepId[0] != it.id) BookText.forget(a, prepId[0]);   // prepared under a temporary id and never saved
            if (fromShare && !saved[0]) a.finish();
        });
        d[0].show();
    }

    // ====================== paste sheet ======================
    int countLines(String s) {
        int n = 0;
        for (String l : s.split("\\r?\\n")) { String[] p = Learn.parseLine(l); if (!p[0].isEmpty() || !p[1].isEmpty()) n++; }
        return n;
    }

    void pasteSheet(int planId, Runnable after) {
        LinearLayout b = a.col();
        EditText box = field("One per line. Numbers, bullets and links are fine", "", true);
        b.addView(box, new LinearLayout.LayoutParams(-1, a.dp(170)));
        TextView count = a.tv("Nothing yet", 12, MainActivity.SUB, false);
        b.addView(count, a.lp(-1, -2, 4, 8, 0, 0));
        int[] type = {0};
        b.addView(a.tv("These are", 13, MainActivity.SUB, true), a.lp(-1, -2, 4, 12, 0, 6));
        b.addView(pills(typeLabels(), 0, i -> type[0] = Learn.CAT_TYPE[i]));
        Dialog[] d = new Dialog[1];
        TextView add = a.button("Add items", Ds.ORANGE, MainActivity.DARK);
        box.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
            public void onTextChanged(CharSequence s, int x, int y, int z) {}
            public void afterTextChanged(Editable e) {
                int n = countLines(e.toString());
                count.setText(n == 0 ? "Nothing yet" : n + (n == 1 ? " item found" : " items found"));
                add.setText(n == 0 ? "Add items" : "Add " + n + (n == 1 ? " item" : " items"));
            }
        });
        add.setOnClickListener(v -> {
            List<Item> news = Learn.parsePaste(a, box.getText().toString(), planId, type[0]);
            if (news.isEmpty()) { Toast.makeText(a, "Paste at least one line", Toast.LENGTH_SHORT).show(); return; }
            List<Item> all = Learn.items(a);
            all.addAll(news);
            Learn.saveItems(a, all);
            d[0].dismiss();
            if (after != null) after.run();
        });
        b.addView(add, a.lp(-1, -2, 0, 16, 0, 0));
        d[0] = a.sheet("Paste a list", b);
        d[0].show();
    }

    // ====================== plan editor ======================
    void showPlanEditor(Plan p, boolean isNew) {
        a.screen = 4;
        a.root.removeAllViews();
        LinearLayout page = a.col();
        page.addView(a.topBar(isNew ? "New learning plan" : "Edit plan"));
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout c = a.col();
        c.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(24));

        LinearLayout nameRow = a.hrow();
        EditText em = new EditText(a);
        em.setText(p.emoji);
        em.setTextSize(26);
        em.setGravity(Gravity.CENTER);
        em.setTextColor(MainActivity.TXT);
        em.setBackground(a.rr(MainActivity.CARD, 18));
        em.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        nameRow.addView(em, a.lp(a.dp(64), a.dp(58), 0, 0, 10, 0));
        EditText name = field("Name (e.g. Books from that video)", p.name, false);
        name.setBackground(a.rr(MainActivity.CARD, 18));
        nameRow.addView(name, new LinearLayout.LayoutParams(0, a.dp(58), 1f));
        c.addView(nameRow);

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = a.hrow();
        for (String e : PLAN_EMOJI) {
            TextView t = a.tv(e, 22, MainActivity.TXT, false);
            t.setGravity(Gravity.CENTER);
            t.setBackground(a.rr(MainActivity.CARD, 14));
            t.setOnClickListener(v -> em.setText(e));
            chipRow.addView(t, a.lp(a.dp(46), a.dp(46), 0, 0, 8, 0));
        }
        hs.addView(chipRow);
        c.addView(hs, a.lp(-1, -2, 0, 10, 0, 6));

        c.addView(a.label("Deadline"));
        TextView dv = a.tv(a.fmt(LocalDate.ofEpochDay(p.deadline)), 15, Ds.ORANGE, true);
        c.addView(a.row("Finish by", "The pace is worked out from this date", dv, v ->
                a.pickDate(p.deadline, "Finish by", x -> { p.deadline = x; dv.setText(a.fmt(LocalDate.ofEpochDay(x))); })), a.lp(-1, -2, 0, 0, 0, 10));

        LinearLayout dots = a.hrow();
        dots.setBackground(a.rr(MainActivity.CARD, 18));
        dots.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(14));
        dots.addView(a.tv("Colour", 16, MainActivity.TXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        Runnable[] redraw = new Runnable[1];
        redraw[0] = () -> {
            while (dots.getChildCount() > 1) dots.removeViewAt(1);
            for (int i = 0; i < ACC.length; i++) {
                final int idx = i;
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(ACC[i]);
                if (p.color % ACC.length == i) g.setStroke(a.dp(3), Color.WHITE);
                View dd = new View(a);
                dd.setBackground(g);
                dd.setOnClickListener(v -> { p.color = idx; redraw[0].run(); });
                dots.addView(dd, a.lp(a.dp(28), a.dp(28), 7, 0, 0, 0));
            }
        };
        redraw[0].run();
        c.addView(dots, a.lp(-1, -2, 0, 0, 0, 10));

        EditText paste = null;
        int[] type = {0};
        TextView count = a.tv("", 12, MainActivity.SUB, false);
        if (isNew) {
            c.addView(a.label("Your list"));
            paste = field("Paste titles, one per line. Numbers, bullets and links are fine", "", true);
            paste.setBackground(a.rr(MainActivity.CARD, 18));
            c.addView(paste, new LinearLayout.LayoutParams(-1, a.dp(200)));
            count.setText("You can also add items later");
            count.setPadding(a.dp(4), a.dp(8), 0, 0);
            c.addView(count);
            c.addView(a.tv("These are", 13, MainActivity.SUB, true), a.lp(-1, -2, 4, 14, 0, 6));
            c.addView(pills(typeLabels(), 0, i -> type[0] = Learn.CAT_TYPE[i]));
            final EditText pe = paste;
            paste.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
                public void onTextChanged(CharSequence s, int x, int y, int z) {}
                public void afterTextChanged(Editable e) {
                    int n = countLines(e.toString());
                    count.setText(n == 0 ? "You can also add items later" : n + (n == 1 ? " item found" : " items found"));
                }
            });
        }
        sv.addView(c);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bottom = a.hrow();
        bottom.setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(16));
        if (!isNew) {
            TextView del = a.button("Delete", a.alpha(Ds.DANGER, 0x33), Ds.DANGER);
            del.setOnClickListener(v -> a.confirm("Delete plan?", "“" + p.name + "” and its items will be removed.", "Delete", () -> {
                List<Plan> ps = Learn.plans(a);
                ps.removeIf(x -> x.id == p.id);
                Learn.savePlans(a, ps);
                List<Item> all = Learn.items(a);
                all.removeIf(x -> x.planId == p.id);
                Learn.saveItems(a, all);
                a.showHome();
            }));
            bottom.addView(del, a.wt(0, 0, 6, 0));
        }
        final EditText pasteF = paste;
        TextView save = a.button(isNew ? "Create plan" : "Save", Ds.ORANGE, MainActivity.DARK);
        save.setOnClickListener(v -> {
            String nm = name.getText().toString().trim();
            if (nm.isEmpty()) { Toast.makeText(a, "Give it a name", Toast.LENGTH_SHORT).show(); return; }
            p.name = nm;
            String e = em.getText().toString().trim();
            p.emoji = e.isEmpty() ? "📚" : e;
            if (p.deadline <= p.start) p.start = Math.min(p.start, p.deadline - 1);
            List<Plan> ps = Learn.plans(a);
            boolean found = false;
            for (int i = 0; i < ps.size(); i++) if (ps.get(i).id == p.id) { ps.set(i, p); found = true; }
            if (!found) ps.add(p);
            Learn.savePlans(a, ps);
            if (isNew && pasteF != null) {
                List<Item> news = Learn.parsePaste(a, pasteF.getText().toString(), p.id, type[0]);
                List<Item> all = Learn.items(a);
                all.addAll(news);
                Learn.saveItems(a, all);
            }
            NudgeReceiver.schedule(a);
            showPlan(p.id);
        });
        bottom.addView(save, a.wt(isNew ? 0 : 6, 0, 0, 0));
        page.addView(bottom);
        a.root.addView(page, new FrameLayout.LayoutParams(-1, -1));
    }

    // ====================== share-sheet capture ======================
    boolean handleShare(Intent in) {
        if (in == null || !Intent.ACTION_SEND.equals(in.getAction())) return false;
        String text = in.getStringExtra(Intent.EXTRA_TEXT), subj = in.getStringExtra(Intent.EXTRA_SUBJECT);
        if ((text == null || text.trim().isEmpty()) && (subj == null || subj.trim().isEmpty())) return false;
        String[] p = Learn.parseLine(text == null ? "" : text);
        Item it = new Item();
        it.url = p[1];
        it.title = subj != null && !subj.trim().isEmpty() ? subj.trim() : p[0];
        it.type = Learn.guessType(p[1]);
        it.mins = Learn.MINS[it.type];
        it.planId = 0;
        Store.setNum(a, "tab", 1);
        a.renderList();
        itemSheet(it, true, null, true);
        return true;
    }
}
