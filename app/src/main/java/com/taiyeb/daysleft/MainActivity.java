package com.taiyeb.daysleft;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;

public class MainActivity extends Activity {
    static int BG = Ds.BG, CARD = Ds.CARD, CARD2 = Ds.CARD2, TXT = Ds.TXT, SUB = Ds.SUB, OK = Ds.OK;
    static final int DARK = Ds.INK;   // text on orange
    static void refreshTokens() { BG = Ds.BG; CARD = Ds.CARD; CARD2 = Ds.CARD2; TXT = Ds.TXT; SUB = Ds.SUB; OK = Ds.OK; }
    static final int[] ACC = CountdownService.ACC;
    static final String[] EMOJI = {"🎯", "📝", "🎂", "💞", "✈️", "💍", "⏳", "🏠", "💼", "🎓", "🏆", "🌙"};

    FrameLayout root;
    LinearLayout listBox;
    TextView countLabel;
    final Handler h = new Handler(Looper.getMainLooper());
    int screen = 0, tourPage = 0;
    View tour;

    final Runnable refresher = new Runnable() {
        @Override public void run() {
            boolean typing = screen == 6 || (getCurrentFocus() instanceof android.widget.EditText && android.os.Build.VERSION.SDK_INT >= 30 && getWindow().getDecorView().getRootWindowInsets() != null && getWindow().getDecorView().getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime()));   // never rebuild a screen under the keyboard
            if (screen == 0 && listBox != null && !typing) renderList();
            h.postDelayed(this, 30000);
        }
    };

    // ====================== tiny drawing views ======================
    static class Ico extends View {
        final int type, color;
        Ico(Context c, int type, int color) { super(c); this.type = type; this.color = color; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), hh = getHeight();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w * 0.085f);
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path();
            switch (type) {
                case 0: // tune / settings
                    Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
                    f.setColor(CARD);
                    float[] kx = {0.66f, 0.34f, 0.58f};
                    for (int i = 0; i < 3; i++) {
                        float y = hh * (0.27f + 0.23f * i);
                        cv.drawLine(w * 0.2f, y, w * 0.8f, y, p);
                        cv.drawCircle(w * kx[i], y, w * 0.1f, f);
                        cv.drawCircle(w * kx[i], y, w * 0.1f, p);
                    }
                    break;
                case 1: // back
                    path.moveTo(w * 0.62f, hh * 0.24f); path.lineTo(w * 0.36f, hh * 0.5f); path.lineTo(w * 0.62f, hh * 0.76f);
                    cv.drawPath(path, p);
                    break;
                case 2: // plus
                    cv.drawLine(w * 0.5f, hh * 0.25f, w * 0.5f, hh * 0.75f, p);
                    cv.drawLine(w * 0.25f, hh * 0.5f, w * 0.75f, hh * 0.5f, p);
                    break;
                case 6: // countdown: hourglass
                    path.moveTo(w * 0.28f, hh * 0.2f); path.lineTo(w * 0.72f, hh * 0.2f); path.lineTo(w * 0.5f, hh * 0.5f); path.close();
                    path.moveTo(w * 0.28f, hh * 0.8f); path.lineTo(w * 0.72f, hh * 0.8f); path.lineTo(w * 0.5f, hh * 0.5f); path.close();
                    cv.drawPath(path, p);
                    break;
                case 7: // library: book
                    path.moveTo(w * 0.5f, hh * 0.28f); path.lineTo(w * 0.5f, hh * 0.8f);
                    path.moveTo(w * 0.5f, hh * 0.28f); path.cubicTo(w * 0.36f, hh * 0.2f, w * 0.22f, hh * 0.22f, w * 0.16f, hh * 0.26f);
                    path.lineTo(w * 0.16f, hh * 0.74f); path.cubicTo(w * 0.22f, hh * 0.7f, w * 0.36f, hh * 0.68f, w * 0.5f, hh * 0.8f);
                    path.cubicTo(w * 0.64f, hh * 0.68f, w * 0.78f, hh * 0.7f, w * 0.84f, hh * 0.74f);
                    path.lineTo(w * 0.84f, hh * 0.26f); path.cubicTo(w * 0.78f, hh * 0.22f, w * 0.64f, hh * 0.2f, w * 0.5f, hh * 0.28f);
                    cv.drawPath(path, p);
                    break;
                case 8: // learn: target
                    cv.drawCircle(w * 0.5f, hh * 0.5f, w * 0.32f, p);
                    cv.drawCircle(w * 0.5f, hh * 0.5f, w * 0.14f, p);
                    break;
                case 9: // insights: bars
                    cv.drawLine(w * 0.26f, hh * 0.78f, w * 0.26f, hh * 0.5f, p);
                    cv.drawLine(w * 0.5f, hh * 0.78f, w * 0.5f, hh * 0.24f, p);
                    cv.drawLine(w * 0.74f, hh * 0.78f, w * 0.74f, hh * 0.38f, p);
                    break;
                case 11: // journal: notebook with lines
                    cv.drawRoundRect(w * 0.24f, hh * 0.16f, w * 0.78f, hh * 0.84f, w * 0.09f, w * 0.09f, p);
                    cv.drawLine(w * 0.38f, hh * 0.16f, w * 0.38f, hh * 0.84f, p);
                    cv.drawLine(w * 0.5f, hh * 0.38f, w * 0.66f, hh * 0.38f, p);
                    cv.drawLine(w * 0.5f, hh * 0.54f, w * 0.66f, hh * 0.54f, p);
                    cv.drawLine(w * 0.5f, hh * 0.7f, w * 0.6f, hh * 0.7f, p);
                    break;
                case 10: // person
                    p.setStyle(Paint.Style.FILL);
                    cv.drawCircle(w * 0.5f, hh * 0.36f, w * 0.17f, p);
                    path.moveTo(w * 0.2f, hh * 0.84f); path.cubicTo(w * 0.2f, hh * 0.56f, w * 0.8f, hh * 0.56f, w * 0.8f, hh * 0.84f); path.close();
                    cv.drawPath(path, p);
                    break;
                case 4: // play
                    p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(w * 0.05f);
                    path.moveTo(w * 0.38f, hh * 0.27f); path.lineTo(w * 0.38f, hh * 0.73f); path.lineTo(w * 0.74f, hh * 0.5f); path.close();
                    cv.drawPath(path, p);
                    break;
                case 5: // stop
                    p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(w * 0.05f);
                    cv.drawRoundRect(w * 0.32f, hh * 0.32f, w * 0.68f, hh * 0.68f, w * 0.05f, w * 0.05f, p);
                    break;
                default: // check
                    path.moveTo(w * 0.24f, hh * 0.52f); path.lineTo(w * 0.43f, hh * 0.70f); path.lineTo(w * 0.77f, hh * 0.32f);
                    cv.drawPath(path, p);
            }
        }
    }

    /** A dark tile with a block zero: the mark of every empty screen. */
    View emptyMark() {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(rr(Ds.PILL, 26));
        f.addView(new PixelText(this, "0", dp(5), Ds.ORANGE), new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(84), dp(84)));
        return f;
    }

    /** Columns of small blocks: one column per day, the height is the count. The last column is today. */
    static class BlockChart extends View {
        int[] v = new int[0]; int color = Ds.ORANGE;
        BlockChart(Context c) { super(c); }
        void set(int[] values, int col) { v = values; color = col; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            if (v.length == 0) return;
            int rows = 6, max = 1;
            for (int x : v) max = Math.max(max, x);
            rows = Math.min(rows, Math.max(max, 3));
            float w = getWidth(), hh = getHeight(), gap = w / v.length * 0.22f;
            float cw = (w - gap * (v.length - 1)) / v.length, ch = Math.min(cw, (hh - gap * (rows - 1)) / rows);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int i = 0; i < v.length; i++) for (int r = 0; r < rows; r++) {
                p.setColor(r < Math.min(v[i], rows) ? (i == v.length - 1 ? color : Ds.TXT) : Ds.LINE);
                float l = i * (cw + gap), t = hh - (r + 1) * ch - r * gap;
                cv.drawRoundRect(l, t, l + cw, t + ch, ch * 0.28f, ch * 0.28f, p);
            }
        }
    }

    /** Progress as a strip of small rounded blocks (filled = done). */
    static class BlockBar extends View {
        float frac; int color;
        BlockBar(Context c) { super(c); }
        void set(float f, int col) { frac = f; color = col; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), hh = getHeight();
            int n = 30;
            float gap = hh * 0.35f, cw = (w - gap * (n - 1)) / n;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            int on = Math.round(Math.max(0f, Math.min(1f, frac)) * n);
            if (frac > 0 && on == 0) on = 1;
            for (int i = 0; i < n; i++) {
                p.setColor(i < on ? color : Ds.LINE);
                float l = i * (cw + gap);
                cv.drawRoundRect(l, 0, l + cw, hh, cw * 0.3f, cw * 0.3f, p);
            }
        }
    }

    static class Bar extends View {
        float frac; int color;
        Bar(Context c) { super(c); }
        void set(float f, int col) { frac = f; color = col; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), hh = getHeight(), r = hh / 2f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Ds.LINE);
            cv.drawRoundRect(0, 0, w, hh, r, r, p);
            if (frac > 0) { p.setColor(color); cv.drawRoundRect(0, 0, Math.max(hh, w * frac), hh, r, r, p); }
        }
    }

    // ====================== helpers ======================
    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }

    GradientDrawable rr(int col, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(col);
        g.setCornerRadius(dp(r));
        return g;
    }

    int alpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }

    TextView tv(String s, float sp, int col, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(col);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout hrow() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams lp(int w, int hh, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hh);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    LinearLayout.LayoutParams wt(float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = lp(0, -2, l, t, r, b);
        p.weight = 1f;
        return p;
    }

    TextView button(String s, int bg, int fg) {
        TextView t = tv(s, 16, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(15), dp(16), dp(15));
        t.setBackground(rr(bg, 18));
        return t;
    }

    TextView label(String s) {
        TextView t = tv(s.toUpperCase(Locale.ENGLISH), 12, SUB, true);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(4), dp(22), 0, dp(8));
        return t;
    }

    View ico(int type, int color, int box) {
        Ico v = new Ico(this, type, color);
        v.setLayoutParams(new ViewGroup.LayoutParams(dp(box), dp(box)));
        return v;
    }

    FrameLayout iconButton(int type, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(rr(CARD, 23));
        f.addView(ico(type, TXT, 28), new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        f.setOnClickListener(l);
        return f;
    }

    void tint(Switch s) {
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{Ds.ORANGE, Ds.KNOB_OFF}));
        s.setTrackTintList(new ColorStateList(st, new int[]{alpha(Ds.ORANGE, 0x66), Ds.LINE}));
    }

    LinearLayout row(String title, String sub, View right, View.OnClickListener click) {
        LinearLayout r = hrow();
        r.setBackground(rr(CARD, 18));
        r.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout t = col();
        t.addView(tv(title, 16, TXT, false));
        if (sub != null) t.addView(tv(sub, 13, SUB, false));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (right != null) r.addView(right);
        if (click != null) r.setOnClickListener(click);
        return r;
    }

    LinearLayout switchRow(String title, String sub, boolean on, java.util.function.Consumer<Boolean> cb) {
        Switch sw = new Switch(this);
        tint(sw);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> cb.accept(v));
        return row(title, sub, sw, v -> sw.toggle());
    }

    /**
     * A number picked with a slider (like the reader's brightness): the title and the value on one line, the slider below. Used to be a - / + counter.
     * The value is applied when the finger lifts (some callers redraw the status bar). Long ranges (Time 5-3000 min) use a curve, so the small
     * values are easy to hit and the large ones still reachable.
     */
    /** A setting with - / + buttons: a tap is one step, holding keeps stepping (faster the longer), and every step is applied at once. */
    LinearLayout stepper(String title, String sub, int val, int min, int max, int step, String unit, IntConsumer cb) { return stepper(title, sub, val, min, max, step, v -> v + unit, cb); }

    LinearLayout stepper(String title, String sub, int val, int min, int max, int step, java.util.function.IntFunction<String> show, IntConsumer cb) {
        LinearLayout box = col();
        box.setBackground(rr(CARD, 18));
        box.setPadding(dp(16), dp(12), dp(12), dp(12));
        LinearLayout top = hrow();
        LinearLayout t = col();
        t.addView(tv(title, 16, TXT, false));
        if (sub != null) t.addView(tv(sub, 13, SUB, false));
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final int[] cur = {val};
        final int[] held = {0};
        TextView value = tv(show.apply(val), 16, Ds.ORANGE, true);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(dp(Math.max(58, show.apply(val).length() * 9)));
        int span = max - min;
        Runnable[] mk = new Runnable[1];
        for (int dir = -1; dir <= 1; dir += 2) {
            final int d = dir;
            FrameLayout btn = new FrameLayout(this);
            btn.setBackground(rr(CARD2, 20));
            btn.setContentDescription(d < 0 ? "Less " + title : "More " + title);
            TextView sign = tv(d < 0 ? "\u2212" : "+", 22, TXT, true);
            sign.setGravity(Gravity.CENTER);
            btn.addView(sign, new FrameLayout.LayoutParams(-1, -1));
            Runnable one = () -> {
                held[0]++;
                int mult = span / step > 150 ? (held[0] > 30 ? 20 : held[0] > 14 ? 6 : 1) : (held[0] > 40 ? 3 : 1);
                int v = Math.max(min, Math.min(max, cur[0] + d * step * mult));
                if (v == cur[0]) return;
                cur[0] = v;
                value.setText(show.apply(v));
                cb.accept(v);
            };
            holdRepeat(btn, one, () -> held[0] = 0);
            if (d < 0) { top.addView(btn, new LinearLayout.LayoutParams(dp(40), dp(40))); top.addView(value, new LinearLayout.LayoutParams(-2, -2)); }
            else top.addView(btn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        }
        box.addView(top);
        return box;
    }

    /** Tap = one step; press and hold = keeps stepping, faster the longer you hold. Applies the value on release. */
    void holdRepeat(View b, Runnable step, Runnable done) {
        Runnable[] r = new Runnable[1];
        int[] n = {0};
        r[0] = () -> {
            step.run();
            n[0]++;
            h.postDelayed(r[0], n[0] > 14 ? 35 : n[0] > 6 ? 70 : 130);
        };
        b.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    n[0] = 0;
                    v.setPressed(true);
                    step.run();
                    h.postDelayed(r[0], 380);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    h.removeCallbacks(r[0]);
                    done.run();
                    return true;
                default:
                    return true;
            }
        });
    }

    LinearLayout chips(String[] labels, int cur, IntConsumer cb) {
        LinearLayout l = hrow();
        int[] sel = {cur};
        TextView[] ts = new TextView[labels.length];
        Runnable paint = () -> {
            for (int i = 0; i < ts.length; i++) {
                boolean on = i == sel[0];
                ts[i].setBackground(rr(on ? alpha(Ds.ORANGE, 0x33) : CARD2, 14));
                ts[i].setTextColor(on ? Ds.ORANGE : SUB);
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            ts[i] = tv(labels[i], 14, SUB, true);
            ts[i].setGravity(Gravity.CENTER);
            ts[i].setPadding(dp(6), dp(11), dp(6), dp(11));
            ts[i].setOnClickListener(v -> { sel[0] = idx; paint.run(); cb.accept(idx); });
            l.addView(ts[i], wt(i == 0 ? 0 : 4, 0, i == labels.length - 1 ? 0 : 4, 0));
        }
        paint.run();
        return l;
    }

    String fmt(LocalDate d) { return CountdownService.fmt(d); }

    void sync() {
        Perms.askNotifications(this, false);   // once; the answer below never asks again
        try { CountdownService.sync(this); } catch (Exception ignored) {}
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { try { CountdownService.sync(this); } catch (Exception ignored) {} }

    // ====================== sheets ======================
    Dialog sheet(String title, View body) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout w = col();
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        float r = dp(28);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        w.setBackground(g);
        w.setPadding(dp(20), dp(10), dp(20), dp(24));
        View handle = new View(this);
        handle.setBackground(rr(Ds.LINE, 3));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(40), dp(5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        w.addView(handle, hp);
        if (title != null) w.addView(tv(title, 20, TXT, true), lp(-1, -2, 0, 16, 0, 12));
        w.addView(body);
        d.setContentView(w);
        Window win = d.getWindow();
        win.setBackgroundDrawable(new ColorDrawable(0));
        win.setLayout(-1, -2);
        win.setGravity(Gravity.BOTTOM);
        win.setDimAmount(0.65f);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        return d;
    }

    void confirm(String title, String msg, String yes, Runnable ok) {
        LinearLayout b = col();
        b.addView(tv(msg, 15, SUB, false), lp(-1, -2, 0, 0, 0, 18));
        Dialog[] d = new Dialog[1];
        LinearLayout btns = hrow();
        TextView no = button("Cancel", CARD2, TXT);
        TextView y = button(yes, alpha(Ds.DANGER, 0x33), Ds.DANGER);
        no.setOnClickListener(v -> d[0].dismiss());
        y.setOnClickListener(v -> { d[0].dismiss(); ok.run(); });
        btns.addView(no, wt(0, 0, 6, 0));
        btns.addView(y, wt(6, 0, 0, 0));
        b.addView(btns);
        d[0] = sheet(title, b);
        d[0].show();
    }

    void pickDate(long epoch, String title, LongConsumer cb) {
        LocalDate[] sel = {LocalDate.ofEpochDay(epoch)};
        YearMonth[] vm = {YearMonth.from(sel[0])};
        LinearLayout body = col();
        TextView big = tv("", 26, Ds.ORANGE, true);
        body.addView(big, lp(-1, -2, 0, 0, 0, 6));

        LinearLayout nav = hrow();
        TextView yp = tv("«", 22, TXT, true), mp = tv("‹", 26, TXT, true), mt = tv("", 17, TXT, true), mn = tv("›", 26, TXT, true), yn = tv("»", 22, TXT, true);
        for (TextView t : new TextView[]{yp, mp, mn, yn}) { t.setGravity(Gravity.CENTER); t.setBackground(rr(CARD2, 12)); }
        mt.setGravity(Gravity.CENTER);
        nav.addView(yp, new LinearLayout.LayoutParams(dp(42), dp(42)));
        nav.addView(mp, lp(dp(42), dp(42), 6, 0, 0, 0));
        nav.addView(mt, wt(0, 0, 0, 0));
        nav.addView(mn, lp(dp(42), dp(42), 0, 0, 6, 0));
        nav.addView(yn, new LinearLayout.LayoutParams(dp(42), dp(42)));
        body.addView(nav, lp(-1, -2, 0, 4, 0, 8));

        LinearLayout wk = hrow();
        for (String s : new String[]{"M", "T", "W", "T", "F", "S", "S"}) {
            TextView t = tv(s, 12, SUB, true);
            t.setGravity(Gravity.CENTER);
            wk.addView(t, wt(0, 0, 0, 0));
        }
        body.addView(wk, lp(-1, -2, 0, 0, 0, 4));
        LinearLayout grid = col();
        body.addView(grid);

        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            big.setText(fmt(sel[0]));
            mt.setText(vm[0].format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)));
            grid.removeAllViews();
            int off = vm[0].atDay(1).getDayOfWeek().getValue() - 1, len = vm[0].lengthOfMonth();
            for (int r = 0; r < 6; r++) {
                LinearLayout line = hrow();
                for (int c = 0; c < 7; c++) {
                    int day = r * 7 + c - off + 1;
                    TextView t = tv(day >= 1 && day <= len ? String.valueOf(day) : "", 15, TXT, false);
                    t.setGravity(Gravity.CENTER);
                    if (day >= 1 && day <= len) {
                        LocalDate dd = vm[0].atDay(day);
                        if (dd.equals(sel[0])) { t.setBackground(rr(Ds.ORANGE, 20)); t.setTextColor(DARK); t.setTypeface(Typeface.DEFAULT_BOLD); }
                        else if (dd.equals(LocalDate.now())) {
                            GradientDrawable g = rr(0, 20);
                            g.setStroke(dp(1.5f), Ds.ORANGE);
                            t.setBackground(g);
                        }
                        t.setOnClickListener(v -> { sel[0] = dd; draw[0].run(); });
                    }
                    line.addView(t, lp(0, dp(42), 0, 0, 0, 0));
                    ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
                }
                grid.addView(line);
            }
        };
        yp.setOnClickListener(v -> { vm[0] = vm[0].minusYears(1); draw[0].run(); });
        mp.setOnClickListener(v -> { vm[0] = vm[0].minusMonths(1); draw[0].run(); });
        mn.setOnClickListener(v -> { vm[0] = vm[0].plusMonths(1); draw[0].run(); });
        yn.setOnClickListener(v -> { vm[0] = vm[0].plusYears(1); draw[0].run(); });

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout qc = hrow();
        String[] ql = {"Today", "+1 week", "+1 month", "+100 days", "+1 year"};
        for (int i = 0; i < ql.length; i++) {
            final int idx = i;
            TextView t = tv(ql[i], 13, Ds.ORANGE, true);
            t.setPadding(dp(14), dp(9), dp(14), dp(9));
            t.setBackground(rr(alpha(Ds.ORANGE, 0x22), 14));
            t.setOnClickListener(v -> {
                LocalDate n = LocalDate.now();
                sel[0] = idx == 0 ? n : idx == 1 ? n.plusWeeks(1) : idx == 2 ? n.plusMonths(1) : idx == 3 ? n.plusDays(100) : n.plusYears(1);
                vm[0] = YearMonth.from(sel[0]);
                draw[0].run();
            });
            qc.addView(t, lp(-2, -2, 0, 0, 8, 0));
        }
        hs.addView(qc);
        body.addView(hs, lp(-1, -2, 0, 10, 0, 14));

        Dialog[] d = new Dialog[1];
        LinearLayout btns = hrow();
        TextView no = button("Cancel", CARD2, TXT), yes = button("Set date", Ds.ORANGE, DARK);
        no.setOnClickListener(v -> d[0].dismiss());
        yes.setOnClickListener(v -> { d[0].dismiss(); cb.accept(sel[0].toEpochDay()); });
        btns.addView(no, wt(0, 0, 6, 0));
        btns.addView(yes, wt(6, 0, 0, 0));
        body.addView(btns);
        draw[0].run();
        d[0] = sheet(title, body);
        d[0].show();
    }

    // ====================== lifecycle ======================
    /** Appearance: 0 follows the phone, 1 light, 2 dark. */
    boolean wantDark() {
        int th = Store.num(this, "theme", 0);
        return th == 2 || (th == 0 && (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES);
    }

    @Override protected void onCreate(Bundle s) {
        boolean dk = wantDark();
        Ds.apply(dk);
        refreshTokens();
        setTheme(dk ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(s);
        // Library is the home tab: a fresh start of the app opens on the books (a rotation or recreate keeps the tab you were on)
        if (s == null) Store.setNum(this, "tab", 1);
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            // only the real bars: the status bar on top, the navigation bar (or the keyboard while it is open) at the bottom.
            // A stale or odd inset (a keyboard that closed, a split screen) must never push the whole screen into the middle.
            int top, bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
                if (ins.isVisible(WindowInsets.Type.ime())) bottom = Math.max(bottom, ins.getInsets(WindowInsets.Type.ime()).bottom);
            } else { top = ins.getSystemWindowInsetTop(); bottom = ins.getSystemWindowInsetBottom(); }
            top = Math.min(top, dp(90));
            if (bottom > dp(120) && getResources().getDisplayMetrics().heightPixels > 0 && bottom > getResources().getDisplayMetrics().heightPixels * 0.6f) bottom = dp(48);
            v.setPadding(0, top, 0, bottom);
            return ins;
        });
        setContentView(root);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController wc = getWindow().getInsetsController();
            if (wc != null) wc.setSystemBarsAppearance(dk ? 0 : (android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS), android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
        NaturalVoice.migrateFx(this);   // once, at the first start of a new version: before the user can touch any voice control
        learn = new LearnUi(this);
        journal = new JournalUi(this);
        habits = new HabitUi(this);
        showHome();
        if (!Store.flag(this, "toured", false)) showTour();
        NudgeReceiver.schedule(this);
        Reminders.syncAll(this);
        HabitReminders.syncAll(this);
        UpdateWatch.schedule(this);
        showLastCrash();
        handleUpdateIntent(getIntent());
        if (s == null && learn.handleShare(getIntent())) setIntent(new Intent());
        handleNoteIntent(getIntent());
    }

    void showLastCrash() {
        String cr = Store.sp(this).getString("crash", null);
        if (cr == null) return;
        Store.sp(this).edit().remove("crash").apply();
        LinearLayout b = col();
        b.addView(tv("The app closed unexpectedly last time. Copy this and send it to me so I can fix it.", 14, SUB, false), lp(-1, -2, 0, 0, 0, 10));
        TextView t = tv(cr, 11, TXT, false);
        t.setTextIsSelectable(true);
        t.setTypeface(Typeface.MONOSPACE);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        b.addView(sv, new LinearLayout.LayoutParams(-1, dp(260)));
        Dialog[] d = new Dialog[1];
        LinearLayout btns = hrow();
        TextView close = button("Close", CARD2, TXT), copy = button("Copy", Ds.ORANGE, DARK);
        close.setOnClickListener(v -> d[0].dismiss());
        copy.setOnClickListener(v -> {
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("crash", cr));
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
        });
        btns.addView(close, wt(0, 0, 6, 0));
        btns.addView(copy, wt(6, 0, 0, 0));
        b.addView(btns, lp(-1, -2, 0, 14, 0, 0));
        d[0] = sheet("Crash report", b);
        d[0].show();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (learn.handleShare(i)) setIntent(new Intent());
        handleUpdateIntent(i);
        handleNoteIntent(i);
    }

    /** The player screen of a podcast / tutorial asked for a note (extras noteItem, noteEntry, noteMs): open the journal editor on it. */
    void handleNoteIntent(Intent i) {
        if (i != null && i.hasExtra("openEntry")) {   // a reminder notification was tapped
            int id = i.getIntExtra("openEntry", 0);
            i.removeExtra("openEntry");
            Entry e = Journal.get(this, id);
            if (e != null && !journal.locked()) { journal.backTo = null; journal.open(e); }
            else if (e != null) { Store.setNum(this, "tab", 4); showHome(); }
            return;
        }
        if (i != null && i.hasExtra("openHabit")) {   // a habit reminder was tapped
            int id = i.getIntExtra("openHabit", 0);
            i.removeExtra("openHabit");
            Habit hh = Habits.get(this, id);
            boolean slip = i.getBooleanExtra("slip", false) && (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
            if (slip) getSystemService(android.app.NotificationManager.class).cancel(i.getIntExtra("nid", 0));
            i.removeExtra("slip");
            i.removeExtra("nid");
            if (hh != null) { habits.showPage(id); if (slip) habits.slipSheet(hh, Habits.today(this)); }
            return;
        }
        if (i == null || !i.hasExtra("noteItem")) return;
        int item = i.getIntExtra("noteItem", 0), entry = i.getIntExtra("noteEntry", 0);
        long ms = i.getLongExtra("noteMs", -1);
        i.removeExtra("noteItem");
        journal.editItemNote(item, entry, ms, i.getIntExtra("noteMedia", 0), i.getStringExtra("noteBody"));
    }

    /** The update notification was tapped: download and install that version at once. */
    void handleUpdateIntent(Intent i) {
        if (i == null || i.getStringExtra(UpdateWatch.EXTRA) == null) return;
        i.removeExtra(UpdateWatch.EXTRA);
        Updater.check(this, (n, err) -> {
            if (n == null) { if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show(); return; }
            startUpdate(n, null, null);
        });
    }

    /** About every 6 hours while the app is open: look for a new version and say so once per version. */
    void autoUpdateCheck() {
        long now = System.currentTimeMillis();
        android.content.SharedPreferences sp = Store.sp(this);
        if (now - sp.getLong("updCheckAt", 0) < 6 * 3600 * 1000L || Updater.dlRunning) return;
        sp.edit().putLong("updCheckAt", now).apply();
        Updater.check(this, (n, err) -> {
            if (n == null || err != null || isFinishing() || n.version.equals(sp.getString("updAlerted", ""))) return;
            sp.edit().putString("updAlerted", n.version).apply();
            confirmUpdate(n, null, new boolean[]{false});
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (root != null) root.requestApplyInsets();
        autoUpdateCheck();
        h.postDelayed(refresher, 30000);
        for (Cd d : Store.load(this)) if (d.active) { sync(); break; }
        if (screen == 0 && listBox != null) renderList();
        if (screen == 2) showSettings();
        if (screen == 3) learn.showPlan(learn.curPlan);
    }

    @Override protected void onStop() {
        super.onStop();
        if (journal != null) journal.onStop();
    }

    @Override protected void onStart() {
        super.onStart();
        if (journal != null) journal.onStart();
    }

    @Override protected void onPause() {
        super.onPause();
        h.removeCallbacks(refresher);
        if (journal != null) journal.saveNow();
    }

    @Override public void onBackPressed() {
        if (tour != null) return;
        if (screen == 6) journal.close(); else if (screen == 5) showSettings(); else if (screen == 8) habits.editor.back(); else if (screen != 0) { if (screen == 7) { Store.setNum(this, "tab", 0); Store.setNum(this, "goalsView", 1); } showHome(); } else if (tab() != 1) { Store.setNum(this, "tab", 1); renderList(); } else super.onBackPressed();
    }

    View topBar(String title) {
        LinearLayout bar = hrow();
        bar.setPadding(dp(14), dp(10), dp(20), dp(6));
        FrameLayout back = new FrameLayout(this);
        back.addView(ico(1, TXT, 30), new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
        back.setOnClickListener(v -> showHome());
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        bar.addView(tv(title, 22, TXT, true), lp(-2, -2, 4, 0, 0, 0));
        return bar;
    }

    // ====================== home ======================
    TextView fabText;
    LinearLayout navBar;
    FrameLayout topHolder, navHolder;

    int tab() { return Store.num(this, "tab", 1); }
    java.util.function.BiConsumer<String, String> pickCb;

    /** A book: a PDF, or an EPUB (turned into a PDF with a real text layer when it is added, see EpubToPdf). */
    void pickPdf(java.util.function.BiConsumer<String, String> cb) { pickFile("book", cb); }

    void pickAudio(java.util.function.BiConsumer<String, String> cb) { pickFile("audio/*", cb); }

    void pickFile(String mime, java.util.function.BiConsumer<String, String> cb) {
        pickCb = cb;
        boolean book = mime.equals("book");
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(book ? "*/*" : mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (book) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "application/epub+zip"});
        try { startActivityForResult(i, 77); } catch (Exception e) { Toast.makeText(this, "No file picker found", Toast.LENGTH_SHORT).show(); }
    }

    void toast(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); }

    void backupTo(Uri u) {
        toast("Saving the backup…");
        new Thread(() -> {
            String msg;
            try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) {
                int[] n = Backup.write(this, o);
                msg = "Backup saved: " + n[0] + " settings, " + n[1] + " files";
            } catch (Throwable e) { msg = "Couldn't save the backup: " + e.getMessage(); }
            final String m = msg;
            h.post(() -> toast(m));
        }, "backup").start();
    }

    void restoreFrom(Uri u) {
        confirm("Restore this backup?", "Everything now on this phone (goals, habits, journal, plans, settings) is replaced by what is in the file. This can't be undone.", "Restore", () -> {
            toast("Restoring…");
            new Thread(() -> {
                int[] n = null; String err = null;
                try (java.io.InputStream in = getContentResolver().openInputStream(u)) { n = Backup.restore(this, in); }
                catch (Throwable e) { err = e.getMessage(); }
                final int[] res = n; final String bad = err;
                h.post(() -> {
                    if (res == null) { toast("Couldn't restore: " + bad); return; }
                    Reminders.syncAll(this, false);
                    HabitReminders.syncAll(this);
                    NudgeReceiver.schedule(this);
                    sync();
                    toast("Restored " + res[0] + " settings and " + res[1] + " files. Re-attach PDFs and audio where a book asks for them.");
                    recreate();
                });
            }, "restore").start();
        });
    }

    @Override protected void onActivityResult(int rc, int res, Intent d) {
        super.onActivityResult(rc, res, d);
        if (rc == 78) { journal.unlockResult(res == RESULT_OK); return; }
        if (rc == 80) { if (res == RESULT_OK && d != null && d.getData() != null) journal.imagePicked(d.getData()); return; }
        if (rc == 81) { if (res == RESULT_OK && d != null && d.getData() != null) backupTo(d.getData()); return; }
        if (rc == 82) { if (res == RESULT_OK && d != null && d.getData() != null) restoreFrom(d.getData()); return; }
        if (rc == 79) { if (res == RESULT_OK && d != null && d.getData() != null) journal.exportTo(d.getData()); return; }
        if (rc != 77 || res != RESULT_OK || d == null || d.getData() == null || pickCb == null) return;
        Uri u = d.getData();
        try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
        String name = "book.pdf";
        try (android.database.Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) { int ix = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if (ix >= 0) name = c.getString(ix); }
        } catch (Exception ignored) {}
        String type = null;
        try { type = getContentResolver().getType(u); } catch (Exception ignored) {}
        if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".epub") || "application/epub+zip".equals(type)) { importEpub(u, name, pickCb); return; }
        pickCb.accept(u.toString(), name);
    }

    /** EPUB -> PDF in the app's own folder (a few seconds, off the screen thread), then the book carries on as a normal PDF. */
    void importEpub(Uri u, String name, java.util.function.BiConsumer<String, String> cb) {
        Toast.makeText(this, "Preparing the EPUB…", Toast.LENGTH_SHORT).show();
        final String fallback = name.replaceFirst("(?i)\\.epub$", "");
        new Thread(() -> {
            try {
                java.io.File dir = new java.io.File(getFilesDir(), "epub");
                dir.mkdirs();
                java.io.File f = new java.io.File(dir, Integer.toHexString(u.toString().hashCode()) + "_" + System.currentTimeMillis() % 100000 + ".pdf");
                EpubToPdf.Result r;
                try (java.io.InputStream in = getContentResolver().openInputStream(u); java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                    r = EpubToPdf.convert(in, out);
                } catch (Exception e) { f.delete(); throw e; }
                String title = (r.title.isEmpty() ? fallback : r.title).replaceAll("[\\\\/:*?\"<>|]", " ").trim();
                runOnUiThread(() -> cb.accept(Uri.fromFile(f).toString(), title + ".pdf"));
            } catch (Exception e) {
                Dbg.e("epub", "import failed", e);
                runOnUiThread(() -> Toast.makeText(this, "Couldn't read this EPUB: " + (e.getMessage() == null ? "unknown error" : e.getMessage()), Toast.LENGTH_LONG).show());
            }
        }, "epub-import").start();
    }
    LearnUi learn;
    JournalUi journal;
    HabitUi habits;

    /** Countdowns that have not passed yet (what the hourglass pill counts). */
    int activeCountdowns() {
        int n = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Cd d : Store.load(this)) if (!Calc.of(d, now).passed) n++;
        return n;
    }

    int dueToday() {
        int n = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Cd d : Store.load(this)) { Calc k = Calc.of(d, now); if (k.today) n++; }
        return n;
    }

    FrameLayout pill(int bg) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(rr(bg, 22));
        f.setElevation(dp(1));
        return f;
    }

    /** Top bar: due-today pill, pixel wordmark, orange avatar pill (Settings). */
    View buildTopBar() {
        FrameLayout bar = new FrameLayout(this);
        int due = activeCountdowns();
        LinearLayout left = hrow();
        left.setBackground(rr(CARD, 22));
        left.setPadding(dp(12), 0, dp(14), 0);
        left.addView(ico(6, TXT, 20));
        left.addView(tv(String.valueOf(due), 15, TXT, true), lp(-2, -2, 6, 0, 0, 0));
        left.setOnClickListener(v -> { Store.setNum(this, "tab", 0); renderList(); });
        bar.addView(left, new FrameLayout.LayoutParams(-2, dp(44), Gravity.START | Gravity.CENTER_VERTICAL));

        PixelText wm = new PixelText(this, "LOCKIN", dp(3), TXT);
        bar.addView(wm, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        LinearLayout right = hrow();
        right.setBackground(rr(Ds.ORANGE, 22));
        right.setPadding(dp(5), 0, dp(14), 0);
        FrameLayout av = new FrameLayout(this);
        av.setBackground(rr(CARD, 17));
        av.addView(ico(7, Ds.ORANGE, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        right.addView(av, new LinearLayout.LayoutParams(dp(34), dp(34)));
        right.addView(tv(String.valueOf(Learn.books(this)), 15, DARK, true), lp(-2, -2, 8, 0, 0, 0));
        right.setContentDescription("Library");
        left.setContentDescription("Countdowns");
        right.setOnClickListener(v -> { Store.setNum(this, "tab", 1); renderList(); });
        bar.addView(right, new FrameLayout.LayoutParams(-2, dp(44), Gravity.END | Gravity.CENTER_VERTICAL));
        return bar;
    }

    /** Tabs in the order the bar shows them. Ids stay as they were (0 Countdowns, 1 Library, 2 Learn, 3 Insights), 4 = Journal. */
    static final int[] NAV_TABS = {0, 1, 4, 2, 3};
    static final int[] NAV_ICONS = {6, 7, 11, 8, 9};
    static final String[] NAV_NAMES = {"Goals", "Library", "Journal", "Learn", "Insights"};

    /** Size of one bar item in dp: the bar always fits the screen (7 items), never bigger than 46 dp, never smaller than 34. */
    int navItemDp() {
        float wdp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        float room = wdp - 24 /* screen margins */ - 14 /* bar padding */ - 6 * 2 /* gaps */;
        return (int) Math.max(34, Math.min(46, Math.floor(room / 7f)));
    }

    /** Floating dark pill with the places, settings and the add button. Item size follows the screen width. */
    View buildNav() {
        navBar = hrow();
        navBar.setBackground(rr(Ds.PILL, 34));
        navBar.setElevation(dp(10));
        navBar.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f); }
        });
        int sz = navItemDp(), ic = Math.round(sz * 0.52f);
        navBar.setPadding(dp(7), dp(7), dp(7), dp(7));
        for (int i = 0; i < NAV_TABS.length; i++) {
            final int idx = NAV_TABS[i];
            boolean on = tab() == idx;
            FrameLayout item = new FrameLayout(this);
            item.setBackground(rr(on ? Ds.PILL_ON : 0, sz / 2f));
            item.addView(ico(NAV_ICONS[i], on ? 0xFFFFFFFF : 0xFF8C8C96, ic), new FrameLayout.LayoutParams(dp(ic), dp(ic), Gravity.CENTER));
            if (!on && ((idx == 0 && dueToday() > 0) || (idx == 1 && Learn.pending(this) > 0))) {
                View dot = new View(this);
                dot.setBackground(rr(Ds.ORANGE, 4));
                FrameLayout.LayoutParams dp2 = new FrameLayout.LayoutParams(dp(8), dp(8), Gravity.TOP | Gravity.END);
                dp2.setMargins(0, dp(sz * 9 / 46), dp(sz * 9 / 46), 0);
                item.addView(dot, dp2);
            }
            item.setContentDescription(NAV_NAMES[i]);
            item.setOnClickListener(v -> { if (tab() != idx) { Store.setNum(this, "tab", idx); renderList(); listBox.setAlpha(0f); listBox.setTranslationY(dp(10)); listBox.animate().alpha(1f).translationY(0).setDuration(180).start(); } });
            navBar.addView(item, lp(dp(sz), dp(sz), i == 0 ? 0 : 2, 0, 0, 0));
        }
        FrameLayout gear = new FrameLayout(this);
        gear.addView(ico(0, 0xFF8C8C96, ic), new FrameLayout.LayoutParams(dp(ic), dp(ic), Gravity.CENTER));
        gear.setContentDescription("Settings");
        gear.setOnClickListener(v -> showSettings());
        navBar.addView(gear, lp(dp(sz), dp(sz), 2, 0, 0, 0));
        FrameLayout plus = new FrameLayout(this);
        plus.setBackground(rr(Ds.ORANGE, sz / 2f));
        plus.addView(ico(2, DARK, ic), new FrameLayout.LayoutParams(dp(ic), dp(ic), Gravity.CENTER));
        plus.setContentDescription("Add");
        plus.setOnClickListener(v -> {
            int t = tab();
            showAdd(t == 4 ? 2 : t == 1 || t == 2 ? 1 : 0, t == 2);
        });
        navBar.addView(plus, lp(dp(sz), dp(sz), 8, 0, 0, 0));
        return navBar;
    }

    void showHome() {
        screen = 0;
        root.removeAllViews();
        LinearLayout page = col();
        topHolder = new FrameLayout(this);
        topHolder.addView(buildTopBar());
        page.addView(topHolder, lp(-1, dp(44), 16, 10, 16, 6));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout c = col();
        c.setPadding(dp(16), dp(10), dp(16), dp(130));
        listBox = c;
        sv.addView(c, new ViewGroup.LayoutParams(-1, -2));
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        np.setMargins(0, 0, 0, dp(18));
        navHolder = new FrameLayout(this);
        navHolder.addView(buildNav());
        root.addView(navHolder, np);

        renderList();
        if (tour != null) { root.removeView(tour); root.addView(tour); }
    }

    void refreshChrome() {
        if (topHolder != null) { topHolder.removeAllViews(); topHolder.addView(buildTopBar()); }
        if (navHolder != null) { navHolder.removeAllViews(); navHolder.addView(buildNav()); }
    }

    /** A lone empty-state block is centred in the screen; lists start at the top. */
    void renderList() {
        renderList0();
        int skip = listBox.getChildCount() > 0 && "goalsSwitch".equals(listBox.getChildAt(0).getTag()) ? 1 : 0;
        boolean lone = listBox.getChildCount() == 1 + skip && "empty".equals(listBox.getChildAt(skip).getTag());
        listBox.setGravity(Gravity.TOP);
        if (lone) listBox.getChildAt(skip).setPadding(0, dp(skip == 1 ? 18 : 28), 0, 0);
    }

    void renderList0() {
        listBox.removeAllViews();
        refreshChrome();
        List<Cd> l = Store.load(this);
        LocalDateTime now = LocalDateTime.now();
        int tb = tab();
        if (tb == 1) { learn.library(listBox); return; }
        if (tb == 2) { learn.plans(listBox); return; }
        if (tb == 3) { learn.insights(listBox); return; }
        if (tb == 4) { journal.tab(listBox); return; }
        listBox.addView(habits.goalsSwitch(), lp(-1, -2, 0, 0, 0, 12));
        if (habits.goalsView() == 1) { habits.view(listBox); return; }
        if (l.isEmpty()) {
            LinearLayout e = col();
            e.setTag("empty");
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            e.addView(emptyMark());
            TextView t = tv("Nothing counting down yet", 22, TXT, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(18), 0, dp(6));
            e.addView(t, new LinearLayout.LayoutParams(-1, -2));
            TextView s = tv("Pick a template to start. You can change everything after.", 15, SUB, false);
            s.setGravity(Gravity.CENTER);
            s.setPadding(dp(16), 0, dp(16), 0);
            e.addView(s, new LinearLayout.LayoutParams(-1, -2));
            String[][] tp = {{"📝", "Exam"}, {"🎂", "Birthday"}, {"💞", "Until we meet"}, {"💍", "Anniversary"},
                    {"✈️", "Trip"}, {"🎯", "Goal"}, {"⏳", "Life clock"}, {"✏️", "Custom"}};
            LinearLayout grid = col();
            for (int i = 0; i < tp.length; i += 2) {
                LinearLayout gr = hrow();
                for (int j = i; j < i + 2; j++) {
                    String[] x = tp[j];
                    LinearLayout tile = hrow();
                    tile.setGravity(Gravity.CENTER_VERTICAL);
                    tile.setBackground(rr(CARD, 18));
                    tile.setPadding(dp(12), dp(12), dp(12), dp(12));
                    tile.addView(learn.tile(x[0], 22, 42), new LinearLayout.LayoutParams(dp(42), dp(42)));
                    TextView tn = tv(x[1], 15, TXT, true);
                    tn.setSingleLine(true);
                    tn.setEllipsize(TextUtils.TruncateAt.END);
                    tile.addView(tn, wt(10, 0, 0, 0));
                    tile.setOnClickListener(v -> startTemplate(x[1], x[0]));
                    gr.addView(tile, wt(j == i ? 0 : 5, 0, j == i ? 5 : 0, 0));
                }
                grid.addView(gr, lp(-1, -2, 0, 0, 0, 10));
            }
            e.addView(grid, lp(-1, -2, 0, 28, 0, 0));
            listBox.addView(e, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        l.sort((a, b) -> {
            Calc x = Calc.of(a, now), y = Calc.of(b, now);
            if (x.passed != y.passed) return x.passed ? 1 : -1;
            return Long.compare(x.rest.toMinutes(), y.rest.toMinutes());
        });
        boolean first = true;
        for (Cd d : l) { listBox.addView(card(d, false), lp(-1, -2, 0, 0, 0, 14)); first = false; }
    }

    void part(SpannableStringBuilder b, String num, float scale, int numCol, String unit) {
        int s = b.length();
        b.append(num);
        b.setSpan(new RelativeSizeSpan(scale), s, b.length(), 0);
        b.setSpan(new StyleSpan(Typeface.BOLD), s, b.length(), 0);
        b.setSpan(new ForegroundColorSpan(numCol), s, b.length(), 0);
        if (!unit.isEmpty()) {
            int u = b.length();
            b.append(" " + unit + "  ");
            b.setSpan(new ForegroundColorSpan(SUB), u, b.length(), 0);
        }
    }

    View card(Cd c) { return card(c, false); }

    View card(Cd c, boolean heroCard) {
        Calc k = Calc.of(c, LocalDateTime.now());
        int acc = k.done() ? OK : ACC[c.color % ACC.length];
        LinearLayout card = col();
        card.setBackground(rr(CARD, 26));
        card.setPadding(dp(18), dp(18), dp(18), dp(18));

        LinearLayout top = hrow();
        TextView em = tv(c.emoji, 22, TXT, false);
        em.setGravity(Gravity.CENTER);
        em.setBackground(rr(CARD2, 24));
        top.addView(em, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout names = col();
        TextView nm = tv(c.label, 17, TXT, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(nm);
        names.addView(tv((c.yearly ? "Every year · " : "") + fmt(k.target), 13, SUB, false));
        top.addView(names, wt(12, 0, 8, 0));
        LinearLayout sc = col();
        sc.setGravity(Gravity.CENTER_HORIZONTAL);
        Switch sw = new Switch(this);
        tint(sw);
        sw.setChecked(c.active);
        sw.setOnCheckedChangeListener((b, v) -> {
            List<Cd> all = Store.load(this);
            for (Cd d : all) if (d.id == c.id) d.active = v;
            Store.save(this, all);
            sync();
        });
        sc.addView(sw);
        sc.addView(tv("Status bar", 10, SUB, false));
        top.addView(sc);
        card.addView(top);

        LinearLayout hero = hrow();
        hero.setGravity(Gravity.BOTTOM);
        hero.setPadding(0, dp(18), 0, dp(14));
        String bigNum = null, unit = "", small1 = null, small2 = null;
        if (k.today) { TextView t = tv("Today!", 30, acc, true); hero.addView(t); }
        else if (k.done()) { TextView t = tv("Completed", 26, OK, true); hero.addView(t); }
        else if (k.countUp()) { bigNum = "+" + k.sinceDays; unit = k.sinceDays == 1 ? "day" : "days"; small1 = k.sinceHours + " hr"; small2 = "since"; }
        else if (k.days > 0) { bigNum = String.valueOf(k.days); unit = k.days == 1 ? "day" : "days"; small1 = k.hours + " hr"; small2 = k.mins + " min"; }
        else { bigNum = String.valueOf(k.hours); unit = "hr"; small1 = k.mins + " min"; }
        if (bigNum != null) {
            hero.addView(new PixelText(this, bigNum, dp(heroCard ? (bigNum.length() > 3 ? 7 : 10) : (bigNum.length() > 3 ? 5 : 7)), acc));
            LinearLayout side = col();
            side.addView(tv(unit, 16, TXT, true));
            LinearLayout chips = hrow();
            for (String sm : new String[]{small1, small2}) {
                if (sm == null) continue;
                TextView ch = tv(sm, 12, SUB, true);
                ch.setBackground(rr(CARD2, 10));
                ch.setPadding(dp(8), dp(3), dp(8), dp(3));
                chips.addView(ch, lp(-2, -2, 0, 0, 6, 0));
            }
            side.addView(chips, lp(-2, -2, 0, 6, 0, 0));
            hero.addView(side, lp(-2, -2, 14, 0, 0, 2));
        }
        card.addView(hero);

        BlockBar bar = new BlockBar(this);
        bar.set((float) k.frac, acc);
        card.addView(bar, new LinearLayout.LayoutParams(-1, dp(12)));
        String foot;
        if (k.today) foot = "It's here. Make it count!";
        else if (k.done()) foot = "Finished " + k.agoText();
        else if (k.countUp()) foot = "Counting up since " + fmt(k.target);
        else foot = k.pctText() + " done · since " + (c.yearly ? "last time" : fmt(k.startDate));
        int notes = 0;
        for (Entry en : Journal.all(this)) if (en.cd == c.id) notes++;
        if (notes > 0) foot += " · " + notes + (notes == 1 ? " note" : " notes");
        TextView ft = tv(foot, 12, SUB, false);
        ft.setPadding(0, dp(9), 0, 0);
        card.addView(ft);
        card.setOnClickListener(v -> showEditor(c, false));
        return card;
    }

    // ====================== templates ======================
    void showTemplates() { showAdd(0, false); }

    /** ONE add sheet for everything: a Countdown / Library switch, pre-selected from the screen you are on. */
    void showAdd(int startTab, boolean planFirst) {
        Dialog[] d = new Dialog[1];
        int[] cur = {startTab};
        LinearLayout body = col();
        LinearLayout seg = hrow();
        seg.setBackground(rr(CARD2, 18));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        TextView[] tabs = {tv("Goal", 15, TXT, true), tv("Library", 15, TXT, true), tv("Journal", 15, TXT, true)};
        FrameLayout holder = new FrameLayout(this);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        holder.addView(sv);
        Runnable[] show = new Runnable[1];
        show[0] = () -> {
            for (int i = 0; i < 3; i++) {
                boolean on = i == cur[0];
                tabs[i].setBackground(on ? rr(Ds.PILL, 14) : null);
                tabs[i].setTextColor(on ? Color.WHITE : SUB);
            }
            LinearLayout box = col();
            if (cur[0] == 0) countdownRows(box, d);
            else if (cur[0] == 1) learn.addRows(box, d, planFirst);
            else journal.addRows(box, d);
            sv.removeAllViews();
            sv.addView(box);
            sv.scrollTo(0, 0);
        };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setPadding(0, dp(11), 0, dp(11));
            tabs[i].setContentDescription(i == 0 ? "Goal tab" : i == 1 ? "Library tab" : "Journal tab");
            tabs[i].setOnClickListener(v -> { if (cur[0] != idx) { cur[0] = idx; show[0].run(); } });
            seg.addView(tabs[i], wt(i == 0 ? 0 : 2, 0, i == 2 ? 0 : 2, 0));
        }
        body.addView(seg, lp(-1, -2, 0, 14, 0, 8));
        body.addView(holder, new LinearLayout.LayoutParams(-1, Math.min(dp(440), (int) (getResources().getDisplayMetrics().heightPixels * 0.58f))));
        d[0] = sheet("Add", body);
        show[0].run();
        d[0].show();
    }

    void countdownRows(LinearLayout box, Dialog[] d) {
        boolean habitsFirst = habits.goalsView() == 1;
        if (habitsFirst) { box.addView(label("Habits"), lp(-1, -2, 0, -6, 0, 0)); habits.addRows(box, d); box.addView(label("Countdowns")); }
        countdownRows0(box, d);
        if (!habitsFirst) { box.addView(label("Habits")); habits.addRows(box, d); }
    }

    void countdownRows0(LinearLayout box, Dialog[] d) {
        String[][] t = {
                {"📝", "Exam", "Days until your exam"},
                {"🎂", "Birthday", "His / her birthday, repeats every year"},
                {"💞", "Until we meet", "Counting down to seeing someone"},
                {"💍", "Anniversary", "Repeats every year"},
                {"✈️", "Trip", "Days until you travel"},
                {"🎯", "Goal", "A target you're working toward"},
                {"⏳", "Life clock", "Approximate time left in a lifetime"},
                {"✏️", "Custom", "Start from scratch"}};
        for (String[] x : t) {
            LinearLayout r = hrow();
            r.setPadding(dp(6), dp(10), dp(6), dp(10));
            r.addView(learn.tile(x[0], 24, 50), new LinearLayout.LayoutParams(dp(50), dp(50)));
            LinearLayout n = col();
            n.addView(tv(x[1], 16, TXT, true));
            n.addView(tv(x[2], 13, SUB, false));
            r.addView(n, lp(0, -2, 14, 0, 0, 0));
            ((LinearLayout.LayoutParams) n.getLayoutParams()).weight = 1f;
            r.setOnClickListener(v -> { d[0].dismiss(); startTemplate(x[1], x[0]); });
            box.addView(r);
        }
    }

    Cd preset(String label, String emoji, boolean yearly, int daysAhead) {
        Cd c = new Cd();
        c.id = Store.nextId(Store.load(this));
        c.label = label;
        c.emoji = emoji;
        c.yearly = yearly;
        c.start = LocalDate.now().toEpochDay();
        c.target = LocalDate.now().plusDays(daysAhead).toEpochDay();
        c.color = c.id % ACC.length;
        c.years = 75;
        return c;
    }

    void startTemplate(String name, String emoji) {
        switch (name) {
            case "Exam": showEditor(preset("Exam", emoji, false, 30), true); break;
            case "Birthday": showEditor(preset("Birthday", emoji, true, 30), true); break;
            case "Until we meet": showEditor(preset("Until we meet", emoji, false, 30), true); break;
            case "Anniversary": showEditor(preset("Anniversary", emoji, true, 30), true); break;
            case "Trip": showEditor(preset("Trip", emoji, false, 30), true); break;
            case "Goal": showEditor(preset("Goal", emoji, false, 90), true); break;
            case "Life clock": {
                Cd c = preset("Life left (approx.)", "⏳", false, 0);
                c.kind = 1;
                c.start = LocalDate.now().minusYears(30).toEpochDay();
                c.target = LocalDate.ofEpochDay(c.start).plusYears(c.years).toEpochDay();
                showEditor(c, true);
                break;
            }
            default: showEditor(preset("", "⏳", false, 30), true);
        }
    }

    // ====================== editor ======================
    void showEditor(Cd cd, boolean isNew) {
        screen = 1;
        root.removeAllViews();
        LinearLayout page = col();
        page.addView(topBar(isNew ? "New countdown" : "Edit countdown"));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout c = col();
        c.setPadding(dp(20), dp(8), dp(20), dp(24));
        boolean life = cd.kind == 1;

        LinearLayout nameRow = hrow();
        EditText em = new EditText(this);
        em.setText(cd.emoji);
        em.setTextSize(26);
        em.setGravity(Gravity.CENTER);
        em.setTextColor(TXT);
        em.setBackground(rr(CARD, 18));
        em.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        nameRow.addView(em, lp(dp(64), dp(58), 0, 0, 10, 0));
        EditText name = new EditText(this);
        name.setHint("Label (e.g. Exam)");
        name.setText(cd.label);
        name.setTextColor(TXT);
        name.setHintTextColor(SUB);
        name.setTextSize(17);
        name.setSingleLine(true);
        name.setBackground(rr(CARD, 18));
        name.setPadding(dp(16), 0, dp(16), 0);
        nameRow.addView(name, new LinearLayout.LayoutParams(0, dp(58), 1f));
        c.addView(nameRow);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = hrow();
        for (String e : EMOJI) {
            TextView t = tv(e, 22, TXT, false);
            t.setGravity(Gravity.CENTER);
            t.setBackground(rr(CARD, 14));
            t.setOnClickListener(v -> em.setText(e));
            chipRow.addView(t, lp(dp(46), dp(46), 0, 0, 8, 0));
        }
        hs.addView(chipRow);
        c.addView(hs, lp(-1, -2, 0, 10, 0, 6));

        TextView prev = tv("", 20, ACC[cd.color % ACC.length], true);
        prev.setGravity(Gravity.CENTER);
        prev.setPadding(dp(12), dp(18), dp(12), dp(18));
        TextView prevSub = tv("", 13, SUB, false);
        prevSub.setGravity(Gravity.CENTER);
        TextView tVal = tv("", 15, Ds.ORANGE, true), sVal = tv("", 15, Ds.ORANGE, true);
        Runnable upd = () -> {
            if (life) cd.target = LocalDate.ofEpochDay(cd.start).plusYears(cd.years).toEpochDay();
            tVal.setText(fmt(LocalDate.ofEpochDay(cd.target)));
            sVal.setText(fmt(LocalDate.ofEpochDay(cd.start)));
            int a = ACC[cd.color % ACC.length];
            prev.setTextColor(a);
            prev.setBackground(rr(alpha(a, 0x22), 20));
            Calc k = Calc.of(cd, LocalDateTime.now());
            prev.setText(k.done() ? "Completed" : k.full());
            prevSub.setText(k.done() ? "That date was " + k.agoText() : k.pctText() + " done · ends " + fmt(k.target));
        };

        c.addView(label(life ? "Your life" : "When"));
        if (life) {
            c.addView(row("Date of birth", "Where the progress bar starts", sVal, v -> pickDate(cd.start, "Date of birth", x -> { cd.start = x; upd.run(); })), lp(-1, -2, 0, 0, 0, 10));
            c.addView(stepper("Expected lifespan", "A rough guess is fine", cd.years, 1, 120, 1, " yrs", x -> { cd.years = x; upd.run(); }), lp(-1, -2, 0, 0, 0, 10));
        } else {
            c.addView(row("Target date", "The day you're counting to", tVal, v -> pickDate(cd.target, "Target date", x -> { cd.target = x; upd.run(); })), lp(-1, -2, 0, 0, 0, 10));
            LinearLayout startRow = row("Progress starts", "Where the progress bar begins", sVal, v -> pickDate(cd.start, "Progress starts", x -> { cd.start = x; upd.run(); }));
            c.addView(startRow, lp(-1, -2, 0, 0, 0, 10));
            LinearLayout endBox = col();
            endBox.setBackground(rr(CARD, 18));
            endBox.setPadding(dp(16), dp(14), dp(16), dp(14));
            endBox.addView(tv("When it ends", 16, TXT, false));
            String[] ed = {"Shows “Completed” until you remove it", "Keeps going: “3 days since”", "Removes itself from the status bar"};
            TextView edesc = tv(ed[cd.end], 13, SUB, false);
            edesc.setPadding(0, dp(2), 0, dp(10));
            endBox.addView(edesc);
            endBox.addView(chips(new String[]{"Mark done", "Count up", "Remove"}, cd.end, i -> { cd.end = i; edesc.setText(ed[i]); upd.run(); }));
            c.addView(switchRow("Repeat every year", "Birthdays, anniversaries", cd.yearly, v -> {
                cd.yearly = v;
                startRow.setVisibility(v ? View.GONE : View.VISIBLE);
                endBox.setVisibility(v ? View.GONE : View.VISIBLE);
                upd.run();
            }), lp(-1, -2, 0, 0, 0, 10));
            startRow.setVisibility(cd.yearly ? View.GONE : View.VISIBLE);
            endBox.setVisibility(cd.yearly ? View.GONE : View.VISIBLE);
            c.addView(endBox, lp(-1, -2, 0, 0, 0, 10));
        }

        c.addView(label("Look & feel"));
        c.addView(switchRow("Show in status bar", "Pinned notification next to the clock", cd.active, v -> cd.active = v), lp(-1, -2, 0, 0, 0, 10));
        LinearLayout dots = hrow();
        dots.setBackground(rr(CARD, 18));
        dots.setPadding(dp(16), dp(14), dp(16), dp(14));
        dots.addView(tv("Colour", 16, TXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        Runnable[] redraw = new Runnable[1];
        redraw[0] = () -> {
            while (dots.getChildCount() > 1) dots.removeViewAt(1);
            for (int i = 0; i < ACC.length; i++) {
                final int idx = i;
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(ACC[i]);
                if (cd.color % ACC.length == i) g.setStroke(dp(3), Color.WHITE);
                View dv = new View(this);
                dv.setBackground(g);
                dv.setOnClickListener(v -> { cd.color = idx; redraw[0].run(); upd.run(); });
                dots.addView(dv, lp(dp(28), dp(28), 7, 0, 0, 0));
            }
        };
        redraw[0].run();
        c.addView(dots, lp(-1, -2, 0, 0, 0, 14));

        c.addView(label("Preview"));
        c.addView(prev);
        c.addView(prevSub, lp(-1, -2, 0, 8, 0, 0));
        upd.run();
        sv.addView(c);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bottom = hrow();
        bottom.setBackgroundColor(BG);
        bottom.setPadding(dp(20), dp(10), dp(20), dp(14));
        if (!isNew) {
            TextView del = button("Delete", alpha(Ds.DANGER, 0x22), Ds.DANGER);
            del.setOnClickListener(v -> confirm("Delete this countdown?", "“" + cd.label + "” will be removed for good.", "Delete", () -> {
                List<Cd> all = Store.load(this);
                all.removeIf(x -> x.id == cd.id);
                Store.save(this, all);
                sync();
                showHome();
            }));
            bottom.addView(del, new LinearLayout.LayoutParams(0, -2, 1f));
            bottom.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        }
        TextView save = button(isNew ? "Create countdown" : "Save changes", Ds.ORANGE, DARK);
        save.setOnClickListener(v -> {
            cd.label = name.getText().toString().trim();
            if (cd.label.isEmpty()) cd.label = "Countdown";
            String e = em.getText().toString().trim();
            cd.emoji = e.isEmpty() ? "⏳" : e;
            List<Cd> all = Store.load(this);
            boolean found = false;
            for (int i = 0; i < all.size(); i++) if (all.get(i).id == cd.id) { all.set(i, cd); found = true; }
            if (!found) all.add(cd);
            Store.save(this, all);
            sync();
            showHome();
        });
        bottom.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(bottom);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
    }

    // ====================== settings ======================
    static int indexOf(int[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return 0; }

    LinearLayout card() {
        LinearLayout l = col();
        l.setBackground(rr(CARD, 18));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        return l;
    }

    LinearLayout choice(String title, String sub, String[] labels, int cur, IntConsumer cb) {
        LinearLayout l = card();
        l.addView(tv(title, 16, TXT, false));
        if (sub != null) {
            TextView d = tv(sub, 13, SUB, false);
            d.setPadding(0, dp(2), 0, 0);
            l.addView(d);
        }
        l.addView(chips(labels, cur, cb), lp(-1, -2, 0, 12, 0, 0));
        return l;
    }

    void showSettings() {
        screen = 2;
        root.removeAllViews();
        LinearLayout page = col();
        page.addView(topBar("Settings"));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout c = col();
        c.setPadding(dp(20), dp(0), dp(20), dp(40));

        if (!Perms.notificationsOn(this) || !Perms.exactOk(this)) {   // reminders cannot reach you: say so, and fix it in one tap
            boolean notif = !Perms.notificationsOn(this);
            TextView warn = tv(notif ? "Notifications are off, so reminders cannot show. Tap to turn them on." : "Reminders may arrive late. Tap to allow exact alarms.", 14, Ds.DANGER, true);
            warn.setPadding(dp(16), dp(12), dp(16), dp(12));
            warn.setBackground(rr(alpha(Ds.DANGER, 0x22), 16));
            warn.setOnClickListener(v -> { if (notif) Perms.openNotificationSettings(this); else Perms.askExact(this); });
            c.addView(warn, lp(-1, -2, 0, 8, 0, 4));
        }
        c.addView(label("Look"));
        c.addView(choice("Appearance", "Light, dark, or whatever your phone uses. The reader keeps its own page themes",
                new String[]{"Phone", "Light", "Dark"}, Store.num(this, "theme", 0), i -> { Store.setNum(this, "theme", i); recreate(); }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(label("Status bar"));
        LinearLayout box = col();   // everything here depends on "Show as"; rebuilt in place
        c.addView(box);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            boolean text = Store.flag(this, "ov", false) && Settings.canDrawOverlays(this);
            boolean wantText = Store.flag(this, "ov", false);
            box.addView(choice("Show as", wantText ? "Text at clock size, beside your status icons" : "A small icon in the status bar",
                    new String[]{"Small icon", "Text"}, wantText ? 1 : 0, i -> {
                        Store.setFlag(this, "ov", i == 1);
                        if (i == 1 && !Settings.canDrawOverlays(this))
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                        sync();
                        fill[0].run();
                    }), lp(-1, -2, 0, 0, 0, 10));
            if (!wantText) {
                box.addView(choice("Icon content", "Shown in the status bar icon", new String[]{"Days only", "Days + hours"}, Store.icon(this),
                        i -> { Store.sp(this).edit().putInt("icon", i).apply(); sync(); }), lp(-1, -2, 0, 0, 0, 10));
                TextView t = tv("Samsung squeezes icons to a tiny size. Choose Text for something as large as the clock.", 12, SUB, false);
                t.setPadding(dp(4), 0, dp(4), dp(6));
                box.addView(t);
                return;
            }
            if (!text) {
                LinearLayout w = card();
                w.addView(tv("Permission needed", 16, TXT, true));
                TextView d = tv("Allow “Display over other apps” so the text can sit in the status bar.", 13, SUB, false);
                d.setPadding(0, dp(2), 0, dp(12));
                w.addView(d);
                TextView g = button("Allow", Ds.ORANGE, DARK);
                g.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
                w.addView(g);
                box.addView(w, lp(-1, -2, 0, 0, 0, 10));
                return;
            }
            box.addView(stepper("Text size", "Exactly this size. If space runs out, the furthest countdown is hidden", Store.num(this, "ovSize", 14), 8, 28, 1, " sp",
                    x -> { Store.setNum(this, "ovSize", x); sync(); }), lp(-1, -2, 0, 0, 0, 10));
            box.addView(choice("Side", "Right keeps clear of Wi-Fi, SIM, alarm and silent icons automatically",
                    new String[]{"Right, by icons", "Left, by clock"}, Store.num(this, "ovPos", 1) == 1 ? 0 : 1,
                    i -> { Store.setNum(this, "ovPos", i == 0 ? 1 : 0); sync(); }), lp(-1, -2, 0, 0, 0, 10));
            box.addView(stepper("Nudge sideways", "Use it if Bluetooth or hotspot icons get covered. Left to right",
                    Store.num(this, "ovNudge", 0), -120, 120, 2, " dp", x -> { Store.setNum(this, "ovNudge", x); sync(); }), lp(-1, -2, 0, 0, 0, 10));
            box.addView(stepper("Nudge vertically", "Up to down", Store.num(this, "ovY", 0), -20, 20, 1, " dp",
                    x -> { Store.setNum(this, "ovY", x); sync(); }), lp(-1, -2, 0, 0, 0, 10));
            box.addView(choice("Text colour", "System: black or white like your status icons. Card colour: each countdown in its own colour",
                    new String[]{"System", "Card colour"}, Store.num(this, "ovColor", 2) == 2 ? 1 : 0,
                    i -> { Store.setNum(this, "ovColor", i == 1 ? 2 : 3); sync(); }), lp(-1, -2, 0, 0, 0, 10));
            box.addView(row("Reset position and size", null, null, v -> {
                Store.setNum(this, "ovNudge", 0);
                Store.setNum(this, "ovY", 0);
                Store.setNum(this, "ovSize", 14);
                Store.setNum(this, "ovPos", 1);
                sync();
                showSettings();
            }), lp(-1, -2, 0, 0, 0, 10));
        };
        fill[0].run();

        c.addView(label("Notification"));
        c.addView(switchRow("Keep pinned", "Brings it back if you swipe it away", Store.flag(this, "pin", true), v -> { Store.setFlag(this, "pin", v); sync(); }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(switchRow("Progress bar", "Show progress inside the notification", Store.flag(this, "progress", true), v -> { Store.setFlag(this, "progress", v); sync(); }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(switchRow("Show on lock screen", "Off hides the details when the phone is locked", Store.flag(this, "lock", true), v -> { Store.setFlag(this, "lock", v); sync(); }), lp(-1, -2, 0, 0, 0, 10));

        c.addView(label("Habits"));
        c.addView(choice("Day starts at", "Before this hour it still counts as yesterday. For late nights", new String[]{"Midnight", "3 am", "4 am", "5 am"}, indexOf(new int[]{0, 3, 4, 5}, Store.num(this, "hRoll", 0)), i -> { Store.setNum(this, "hRoll", new int[]{0, 3, 4, 5}[i]); }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(choice("Week starts on", "Week strip, calendars and 'times a week'", new String[]{"Phone", "Monday", "Sunday"}, Store.num(this, "hWeek", 0), i -> Store.setNum(this, "hWeek", i)), lp(-1, -2, 0, 0, 0, 10));
        c.addView(label("Journal"));
        c.addView(switchRow("Lock the journal", "Ask for your fingerprint, face or PIN to open it", journal.lockOn(), v -> { if (!journal.setLock(v)) showSettings(); }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(row("Export journal", "Save every entry as one Markdown file", null, v -> journal.export()), lp(-1, -2, 0, 0, 0, 10));

        c.addView(label("Backup"));
        c.addView(row("Back up everything", "One file with your goals, habits, journal, plans and settings", null, v -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, "Lockin-backup-" + java.time.LocalDate.now() + ".zip");
            try { startActivityForResult(i, 81); } catch (Exception e) { toast("No file picker found"); }
        }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(row("Restore from a backup", "Replaces what is on this phone. Re-attach your PDFs and audio files afterwards", null, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { startActivityForResult(i, 82); } catch (Exception e) { toast("No file picker found"); }
        }), lp(-1, -2, 0, 0, 0, 10));

        c.addView(label("Learning"));
        c.addView(switchRow("Daily nudge", "One “Up next” reminder a day from your plans and inbox", Store.flag(this, "nudge", true), v -> { Store.setFlag(this, "nudge", v); NudgeReceiver.schedule(this); if (v) Perms.afterReminderSaved(this); sync(); }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(stepper("Nudge time", "Hour of the day", Store.num(this, "nudgeH", 19), 0, 23, 1, (java.util.function.IntFunction<String>) hh -> Habit.clock(hh * 60), x -> { Store.setNum(this, "nudgeH", x); NudgeReceiver.schedule(this); }), lp(-1, -2, 0, 0, 0, 10));
        c.addView(row("Send a test nudge", "See what it looks like now", null, v -> {
            sync();
            if (!NudgeReceiver.post(this)) Toast.makeText(this, "Add something to a plan or the inbox first", Toast.LENGTH_SHORT).show();
        }), lp(-1, -2, 0, 0, 0, 10));

        c.addView(studioRow(), lp(-1, -2, 0, 0, 0, 10));
        c.addView(row("Voice speed test", "How fast each voice runs on this phone. About 3 minutes", null, v -> showBench()), lp(-1, -2, 0, 0, 0, 10));
        c.addView(label("System"));
        c.addView(row("Notification settings", "Allow, sound, show in status bar", null, v ->
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))), lp(-1, -2, 0, 0, 0, 10));
        c.addView(row("Battery: don't restrict", "Keeps the countdown running in the background", null, v ->
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())))), lp(-1, -2, 0, 0, 0, 10));
        c.addView(updateRow(), lp(-1, -2, 0, 0, 0, 10));
        c.addView(row("Replay tour", null, null, v -> showTour()), lp(-1, -2, 0, 0, 0, 10));
        c.addView(row("Debug log", "Crashes, timings and what the app did. Copy it and send it to me", null, v -> showLog()), lp(-1, -2, 0, 0, 0, 10));

        c.addView(label("Experimental"));
        c.addView(switchRow("Android 16 status-bar chip", "Only some phones show it. Samsung usually doesn't", Store.flag(this, "chip", false), v -> { Store.setFlag(this, "chip", v); sync(); }), lp(-1, -2, 0, 0, 0, 10));

        TextView ver = tv("Lockin " + Updater.installedVersion(this), 12, SUB, false);
        ver.setGravity(Gravity.CENTER);
        c.addView(ver, lp(-1, -2, 0, 20, 0, 0));
        sv.addView(c);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
    }


    // ====================== Voice & sound: one place to pick a voice card and a sound card and hear both ======================
    LinearLayout studioRow() {
        NaturalVoice.pruneOld(this);
        String snd = Ambient.configured(this) ? Ambient.summary(this) : "no sound";
        return row("Voice & sound", VoicePresets.summary(this) + " · " + snd + ". Tap to hear and choose", null, v -> showStudio());
    }

    TextView studioCard(String title, String sub, boolean on, int w) {
        TextView t = new TextView(this);
        t.setText(title + "\n" + sub);
        t.setTextSize(13);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.setGravity(Gravity.CENTER_VERTICAL);
        paintCard(t, title, sub, on);
        return t;
    }

    void paintCard(TextView t, String title, String sub, boolean on) {
        android.text.SpannableString sp = new android.text.SpannableString(title + "\n" + sub);
        sp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length(), 0);
        sp.setSpan(new android.text.style.RelativeSizeSpan(1.15f), 0, title.length(), 0);
        sp.setSpan(new android.text.style.ForegroundColorSpan(on ? 0xFFFFFFFF : TXT), 0, title.length(), 0);
        sp.setSpan(new android.text.style.ForegroundColorSpan(on ? 0xFFC9C9D2 : SUB), title.length(), sp.length(), 0);
        t.setText(sp);
        t.setBackground(rr(on ? Ds.PILL : CARD2, 20));   // the chosen card is the dark one, like the selected place in the bottom bar
    }

    void showStudio() {
        NaturalVoice.pruneOld(this);
        final Dialog[] dlg = new Dialog[1];
        final String[] hearing = {""};        // what the preview bar says
        final boolean[] voiceOn = {false};    // the sample voice is being made or is playing
        final boolean[] cancel1 = {false};
        LinearLayout b = col();
        b.addView(tv("Pick a voice and a sound. Tap a card and you hear it at once, together, so you can judge the mix before you choose. Nothing to save: the last card you tap is the one used.", 13, SUB, false), lp(-1, -2, 4, 0, 0, 12));
        final java.util.List<Runnable> paints = new java.util.ArrayList<>();

        // ---- the preview bar (bottom of the sheet): what is playing, one button to stop / play
        final TextView barText = tv("", 13, TXT, true);
        final FrameLayout barBtn = new FrameLayout(this);
        barBtn.setBackground(rr(Ds.ORANGE, 22));
        final LinearLayout bar = hrow();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(8), dp(8), dp(8));
        bar.setBackground(rr(Ds.PILL, 30));
        barText.setTextColor(0xFFFFFFFF);
        bar.addView(barText, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(barBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        final VoicePreview.Listener listener = new VoicePreview.Listener() {
            @Override public void onPlaying() { runOnUiThread(() -> { hearing[0] = "playing"; for (Runnable r : paints) r.run(); }); }
            @Override public void onEnd(String problem) {
                runOnUiThread(() -> {
                    voiceOn[0] = false; hearing[0] = "";
                    if (problem != null) Toast.makeText(MainActivity.this, problem, Toast.LENGTH_SHORT).show();
                    for (Runnable r : paints) r.run();
                });
            }
        };
        // start the sample of the voice in use with the current settings
        final Runnable hear = () -> {
            NaturalVoice.Voice v = NaturalVoice.current(this);
            VoicePreview.stop();
            voiceOn[0] = true; hearing[0] = "loading";
            Ambient.previewing = true; Ambient.update(this); Ambient.pump(this);
            for (Runnable r : paints) r.run();
            VoicePreview.play(this, v, listener);
        };
        // download a voice in the background, then run `then`
        final java.util.function.BiConsumer<NaturalVoice.Voice, Runnable> fetch = (v, then) -> {
            cancel1[0] = false;
            NaturalVoice.startDownload(this, v);
            for (Runnable r : paints) r.run();
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (dlg[0] == null || !dlg[0].isShowing()) return;
                    for (Runnable r : paints) r.run();
                    if (NaturalVoice.downloading) h.postDelayed(this, 500);
                    else if (NaturalVoice.installed(MainActivity.this, v)) then.run();
                }
            }, 500);
        };

        // ---- voice cards (swipe sideways)
        b.addView(tv("Voice", 15, TXT, true), lp(-1, -2, 4, 0, 0, 8));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout vrow = hrow();
        hs.addView(vrow);
        final java.util.List<TextView> vcards = new java.util.ArrayList<>();
        final String[] cardIds = new String[VoicePresets.ALL.length + 1];
        for (int i = 0; i <= VoicePresets.ALL.length; i++) {
            final VoicePresets.P p = i < VoicePresets.ALL.length ? VoicePresets.ALL[i] : null;
            cardIds[i] = p == null ? VoicePresets.CUSTOM : p.id;
            final String title = p == null ? "Custom" : p.title;
            TextView t = studioCard(title, p == null ? "Pace, pitch, warmth… your own" : p.sub, false, 0);
            t.setMinWidth(dp(150)); t.setMinHeight(dp(84));
            final int idx = i;
            Runnable paint = () -> {
                NaturalVoice.Voice need = p == null ? null : NaturalVoice.byId(p.voice);
                boolean on = VoicePresets.chosen(this).equals(cardIds[idx]) || (p == null && VoicePresets.byId(VoicePresets.chosen(this)) == null);
                String sub = p == null ? "Pace, pitch, warmth… your own" : p.sub;
                if (need != null) {
                    boolean mine = NaturalVoice.downloading && NaturalVoice.downloadingId.equals(need.id);
                    if (mine) sub = "Getting the voice… " + Math.max(0, NaturalVoice.dlPct) + "%";
                    else if (!NaturalVoice.installed(this, need)) sub = p.sub + " · " + (need.total() / 1000000) + " MB";
                    else if (on && "loading".equals(hearing[0]) ) sub = "Preparing the sound…";
                    else if (on && "playing".equals(hearing[0])) sub = "Playing now";
                }
                paintCard(t, title, sub, on);
            };
            paints.add(paint);
            t.setOnClickListener(x -> {
                if (p == null) { VoicePreview.stop(); voiceOn[0] = false; hearing[0] = ""; VoicePresets.markCustom(this); showVoices(); return; }
                if (NaturalVoice.downloading) { Toast.makeText(this, "Wait for the download to finish", Toast.LENGTH_SHORT).show(); return; }
                VoicePresets.apply(this, p);
                for (Runnable r : paints) r.run();
                if (NaturalVoice.installed(this, NaturalVoice.byId(p.voice))) hear.run();
                else fetch.accept(NaturalVoice.byId(p.voice), hear);
            });
            vrow.addView(t, lp(-2, -2, 0, 0, 8, 0));
            vcards.add(t);
        }
        b.addView(hs, lp(-1, -2, 0, 0, 0, 14));

        // ---- sound cards (grid)
        b.addView(tv("Sound", 15, TXT, true), lp(-1, -2, 4, 2, 0, 8));
        final String[] soundSub = {"Steady rain on a roof", "Slow waves on a shore", "A crackling fire", "A warm night outside", "A forest at dawn", "Wind through the trees", "Quiet and wide", "Soft, slow piano"};
        final String[] ids8 = new String[Ambient.N + 2];
        LinearLayout grid = col();
        LinearLayout rowL = null;
        final int total = Ambient.N + 2;   // None + the sounds + Custom
        for (int i = 0; i < total; i++) {
            if (i % 2 == 0) { rowL = hrow(); grid.addView(rowL, lp(-1, -2, 0, i == 0 ? 0 : 8, 0, 0)); }
            final int idx = i;
            final String title = i == 0 ? "No sound" : i == total - 1 ? "Custom" : Ambient.name(i - 1);
            final String sub0 = i == 0 ? "Just the voice" : i == total - 1 ? "Mix several, set each" : soundSub[i - 1];
            TextView t = studioCard(title, sub0, false, 0);
            t.setMinHeight(dp(78));
            Runnable paint = () -> {
                boolean on;
                String sub = sub0;
                if (idx == 0) on = !Ambient.configured(this);
                else if (idx == total - 1) on = Ambient.configured(this) && Ambient.chosen(this) < 0;
                else {
                    on = Ambient.configured(this) && Ambient.chosen(this) == idx - 1;
                    String st = Ambient.status(this, idx - 1);
                    if (on && !st.isEmpty()) sub = st;
                }
                paintCard(t, title, sub, on);
            };
            paints.add(paint);
            t.setOnClickListener(x -> {
                if (idx == total - 1) { showAmbient(); return; }
                if (Ambient.mixing(this)) Ambient.setMixing(this, false);
                Ambient.choose(this, idx - 1);       // -1 = none
                if (Ambient.master(this) < 15) Ambient.setMaster(this, 55);
                Ambient.previewing = true; Ambient.update(this); Ambient.pump(this);
                for (Runnable r : paints) r.run();
            });
            rowL.addView(t, wt(i % 2 == 0 ? 0 : 4, 0, i % 2 == 0 ? 4 : 0, 0));
            if (i == total - 1 && i % 2 == 0) { LinearLayout.LayoutParams sp = wt(4, 0, 0, 0); sp.height = 1; rowL.addView(new View(this), sp); }
        }
        b.addView(grid, lp(-1, -2, 0, 0, 0, 12));
        b.addView(tuneRow("Sound volume", 0, 100, () -> Ambient.master(this), v -> v + "%", v -> { Ambient.setMaster(this, v); Ambient.previewing = true; Ambient.update(this); }, new java.util.ArrayList<>()), lp(-1, -2, 0, 0, 0, 12));
        b.addView(tv("Sounds are real CC0 recordings, downloaded once in the background the first time you pick one.", 12, SUB, false), lp(-1, -2, 4, 0, 0, 12));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(b);

        // preview bar: one button for the whole mix
        final Runnable paintBar = () -> {
            boolean going = voiceOn[0] || (Ambient.previewing && Ambient.configured(this));
            NaturalVoice.Voice v = NaturalVoice.current(this);
            VoicePresets.P cp = VoicePresets.byId(VoicePresets.chosen(this));
            String vs = cp == null ? "Custom voice" : cp.title;
            int one = Ambient.chosen(this);
            String ss = !Ambient.configured(this) ? "no sound" : one >= 0 ? Ambient.name(one) : "mixed sounds";
            barText.setText(("loading".equals(hearing[0]) ? "Preparing… " : going ? "Hearing: " : "Tap play to hear: ") + vs + " + " + ss);
            barBtn.removeAllViews();
            barBtn.addView(ico(going ? 5 : 4, DARK, 24), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            if ("loading".equals(hearing[0])) {
                android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
                pb.setIndeterminate(true);
                pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(DARK));
                barBtn.addView(pb, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER));
            }
        };
        paints.add(paintBar);
        barBtn.setOnClickListener(x -> {
            boolean going = voiceOn[0] || (Ambient.previewing && Ambient.configured(this));
            if (going) { VoicePreview.stop(); voiceOn[0] = false; hearing[0] = ""; Ambient.previewing = false; Ambient.update(this); }
            else if (NaturalVoice.installed(this, NaturalVoice.current(this))) hear.run();
            else if (!NaturalVoice.downloading) fetch.accept(NaturalVoice.current(this), hear);
            for (Runnable r : paints) r.run();
        });

        LinearLayout wrap = col();
        wrap.setLayoutParams(new LinearLayout.LayoutParams(-1, (int) (getResources().getDisplayMetrics().heightPixels * 0.78f)));
        wrap.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        wrap.addView(bar, lp(-1, -2, 0, 8, 0, 0));
        dlg[0] = sheet("Voice & sound", wrap);
        dlg[0].setOnDismissListener(x -> {
            VoicePreview.stop(); Ambient.previewing = false; Ambient.update(this);
            if (screen == 2) showSettings();
        });
        Ambient.previewing = Ambient.configured(this);
        Ambient.update(this); Ambient.pump(this);
        for (Runnable r : paints) r.run();
        dlg[0].show();
        // the download state under the sound cards follows while the sheet is open
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (dlg[0] == null || !dlg[0].isShowing()) return;
                for (Runnable r : paints) r.run();
                h.postDelayed(this, 700);
            }
        }, 700);
    }

    // ====================== in-app update ======================
    /** The natural reading voice: pick one of a few Piper voices (63 MB each, downloaded when picked) and hear a sample. Read aloud uses only this voice. */
    LinearLayout voiceRow() {
        NaturalVoice.pruneOld(this);
        LinearLayout r = row("Natural voice", " ", null, v -> showVoices());
        TextView sub = (TextView) ((LinearLayout) r.getChildAt(0)).getChildAt(1);
        NaturalVoice.Voice cur = NaturalVoice.current(this);
        sub.setText(NaturalVoice.installed(this) ? cur.label + " · " + cur.desc + ". Tap to change" : "Needed for Read aloud. Tap to choose a voice (63 MB each)");
        return r;
    }

    /** Voice speed test: Piper with several thread counts, optionally Kokoro (150 MB download). Shows progress, then the numbers, ready to copy. */
    void showBench() {
        VoiceBench.checkCrash(this);
        LinearLayout b = col();
        TextView info = tv("Measures how many seconds the phone needs for one second of speech (under 1.0 it keeps up with playback). Nothing is played. Keep the screen on and the phone plugged in if you can.", 13, SUB, false);
        b.addView(info, lp(-1, -2, 4, 0, 0, 10));
        final boolean[] withKokoro = {false};
        TextView opt = tv("", 14, TXT, false);
        Runnable drawOpt = () -> opt.setText((withKokoro[0] ? "[x]  " : "[  ]  ") + "Also test Kokoro" + (VoiceBench.kokoroInstalled(this) ? " (already downloaded)" : " (downloads 150 MB)"));
        drawOpt.run();
        opt.setOnClickListener(x -> { withKokoro[0] = !withKokoro[0]; drawOpt.run(); });
        opt.setPadding(dp(4), dp(10), dp(4), dp(10));
        b.addView(opt, lp(-1, -2, 0, 0, 0, 6));
        if (VoiceBench.kokoroInstalled(this)) {
            TextView free = tv("Free 150 MB: delete the Kokoro test files", 14, Ds.DANGER, true);
            free.setPadding(dp(4), dp(8), dp(4), dp(10));
            free.setOnClickListener(x -> { VoiceBench.deleteKokoro(this); free.setVisibility(View.GONE); drawOpt.run(); Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show(); });
            b.addView(free, lp(-1, -2, 0, 0, 0, 6));
        }
        final TextView stat = tv("", 14, Ds.ORANGE, true);
        final TextView rep = tv("", 12, TXT, false);
        rep.setTypeface(Typeface.MONOSPACE);
        rep.setTextIsSelectable(true);
        b.addView(stat, lp(-1, -2, 4, 0, 0, 6));
        b.addView(rep, lp(-1, -2, 4, 0, 0, 10));
        TextView go = button("Start", Ds.ORANGE, DARK), copy = button("Copy result", CARD2, TXT);
        LinearLayout bt = hrow();
        bt.addView(go, wt(0, 0, 6, 0));
        bt.addView(copy, wt(6, 0, 0, 0));
        b.addView(bt, lp(-1, -2, 0, 4, 0, 0));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(b);
        final Dialog dlg = sheet("Voice speed test", sv);
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!dlg.isShowing()) return;
            if (VoiceBench.running) {
                stat.setText(VoiceBench.status + (VoiceBench.pct > 0 ? "  " + VoiceBench.pct + "%" : ""));
                go.setText("Stop");
                h.postDelayed(tick[0], 500);
            } else {
                stat.setText(VoiceBench.report.isEmpty() ? "" : "Done");
                rep.setText(VoiceBench.report);
                go.setText(VoiceBench.report.isEmpty() ? "Start" : "Run again");
            }
        };
        go.setOnClickListener(x -> {
            if (VoiceBench.running) { VoiceBench.cancel = true; return; }
            rep.setText("");
            VoiceBench.start(this, withKokoro[0]);
            tick[0].run();
        });
        copy.setOnClickListener(x -> {
            String all = "=== Lockin voice speed test ===\n" + VoiceBench.report;
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Voice speed test", all));
            Toast.makeText(this, "Copied. Paste it into the chat", Toast.LENGTH_SHORT).show();
        });
        dlg.show();
        tick[0].run();
    }

    /** A labelled slider: title and value on one line, the slider below. `get` is read again whenever refreshers run (a preset changes everything at once). */
    LinearLayout tuneRow(String title, int min, int max, java.util.function.IntSupplier get, java.util.function.IntFunction<String> fmt, java.util.function.IntConsumer set, java.util.List<Runnable> refreshers) {
        return tuneRow(() -> title, min, max, get, fmt, set, refreshers);
    }

    LinearLayout tuneRow(java.util.function.Supplier<String> title, int min, int max, java.util.function.IntSupplier get, java.util.function.IntFunction<String> fmt, java.util.function.IntConsumer set, java.util.List<Runnable> refreshers) {
        LinearLayout box = col();
        box.setBackground(rr(CARD2, 18));
        box.setPadding(dp(16), dp(12), dp(16), dp(10));
        LinearLayout top = hrow();
        TextView t = tv(title.get(), 15, TXT, false);
        TextView val = tv("", 15, Ds.ORANGE, true);
        val.setGravity(Gravity.END);
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(val, new LinearLayout.LayoutParams(-2, -2));
        box.addView(top);
        android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(max - min);
        sb.setProgressTintList(android.content.res.ColorStateList.valueOf(Ds.ORANGE));
        sb.setThumbTintList(android.content.res.ColorStateList.valueOf(Ds.ORANGE));
        sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ds.LINE));
        final boolean[] quiet = {false};
        Runnable refresh = () -> { quiet[0] = true; t.setText(title.get()); sb.setProgress(get.getAsInt() - min); val.setText(fmt.apply(get.getAsInt())); quiet[0] = false; };
        refreshers.add(refresh);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar b, int p, boolean fromUser) {
                if (quiet[0] || !fromUser) return;
                set.accept(p + min);
                val.setText(fmt.apply(p + min));
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar b) {}
        });
        box.addView(sb, lp(-1, -2, 0, 4, 0, 0));
        refresh.run();
        return box;
    }

    /** A grid of choices where exactly one is selected (all rows share the selection). cur < 0 = none selected. */
    LinearLayout choiceGrid(String[] labels, int cols, int cur, IntConsumer cb) {
        LinearLayout col = col();
        final int[] sel = {cur};
        final TextView[] ts = new TextView[labels.length];
        Runnable paint = () -> {
            for (int i = 0; i < ts.length; i++) {
                boolean on = i == sel[0];
                ts[i].setBackground(rr(on ? alpha(Ds.ORANGE, 0x33) : CARD2, 14));
                ts[i].setTextColor(on ? Ds.ORANGE : SUB);
            }
        };
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % cols == 0) { row = hrow(); col.addView(row, lp(-1, -2, 0, i == 0 ? 0 : 8, 0, 0)); }
            final int idx = i;
            ts[i] = tv(labels[i], 14, SUB, true);
            ts[i].setGravity(Gravity.CENTER);
            ts[i].setPadding(dp(6), dp(12), dp(6), dp(12));
            ts[i].setOnClickListener(v -> { sel[0] = idx; paint.run(); cb.accept(idx); });
            row.addView(ts[i], wt(i % cols == 0 ? 0 : 4, 0, i % cols == cols - 1 ? 0 : 4, 0));
        }
        paint.run();
        return col;
    }

    /** Ambient sound: choose ONE recording (rain, waves, ...) and a volume; an optional switch opens a mixer for several at once. */
    void showAmbient() {
        LinearLayout b = col();
        b.addView(tv("A real recording of nature, played softly under the voice. It never loops: stretches are picked at random and faded into each other, so there is no start or end to hear. A sound is downloaded once, in the background, the first time you pick it.", 13, SUB, false), lp(-1, -2, 4, 0, 0, 10));
        final java.util.List<Runnable> sliders = new java.util.ArrayList<>();
        // ---- one sound
        final LinearLayout single = col();
        String[] labels = new String[Ambient.N + 1];
        labels[0] = "None";
        for (int i = 0; i < Ambient.N; i++) labels[i + 1] = Ambient.name(i);
        final TextView oneStatus = tv("", 12, SUB, false);
        oneStatus.setPadding(dp(4), dp(8), 0, 0);
        single.addView(choiceGrid(labels, 3, Ambient.chosen(this) + 1, i -> Ambient.choose(this, i - 1)));
        single.addView(oneStatus);
        // ---- several sounds (off by default)
        final LinearLayout mix = col();
        final TextView[] status = new TextView[Ambient.N];
        for (int i = 0; i < Ambient.N; i++) {
            final int idx = i;
            LinearLayout card = tuneRow(Ambient.name(i), 0, 100, () -> Ambient.level(this, idx), v -> v == 0 ? "off" : v + "%", v -> Ambient.setLevel(this, idx, v), sliders);
            status[i] = tv("", 12, SUB, false);
            status[i].setPadding(0, dp(2), 0, 0);
            card.addView(status[i]);
            mix.addView(card, lp(-1, -2, 0, 0, 0, 8));
        }
        b.addView(tv("Sound", 13, SUB, true), lp(-1, -2, 4, 0, 0, 6));
        b.addView(single, lp(-1, -2, 0, 0, 0, 12));
        b.addView(mix, lp(-1, -2, 0, 0, 0, 4));
        b.addView(tuneRow("Volume", 0, 100, () -> Ambient.master(this), v -> v + "%", v -> Ambient.setMaster(this, v), sliders), lp(-1, -2, 0, 0, 0, 8));
        final Runnable layout = () -> {
            boolean m = Ambient.mixing(this);
            single.setVisibility(m ? View.GONE : View.VISIBLE);
            mix.setVisibility(m ? View.VISIBLE : View.GONE);
        };
        b.addView(switchRow("Mix several sounds", "Off: one sound at a time. On: a slider for each sound", Ambient.mixing(this), on -> {
            Ambient.setMixing(this, on);
            if (!on) Ambient.choose(this, Ambient.loudest(this));   // back to one sound: the loudest of the mix
            layout.run();
        }), lp(-1, -2, 0, 0, 0, 8));
        layout.run();
        TextView credits = tv("Sound credits", 13, Ds.ORANGE, true);
        credits.setPadding(dp(4), dp(8), dp(4), dp(8));
        credits.setOnClickListener(x -> {
            StringBuilder sb = new StringBuilder("Free recordings (CC0, public domain) from freesound.org. Thank you to the recordists.\n");
            for (int i = 0; i < Ambient.N; i++) {
                sb.append("\n").append(Ambient.name(i)).append('\n');
                for (String[] f : AmbientCatalog.FILES[i]) sb.append("  ").append(f[3]).append(", by ").append(f[4]).append('\n');
            }
            new AlertDialog.Builder(this).setTitle("Sound credits").setMessage(sb.toString()).setPositiveButton("Close", null).show();
        });
        b.addView(credits, lp(-1, -2, 0, 0, 0, 8));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(b);
        Dialog dlg = sheet("Ambient sound", sv);
        // the download state under the pick (or under each slider in the mixer)
        final Runnable poll = new Runnable() {
            @Override public void run() {
                if (!dlg.isShowing()) return;
                int one = Ambient.chosen(MainActivity.this);
                String t = one >= 0 ? Ambient.status(MainActivity.this, one) : "";
                oneStatus.setText(t); oneStatus.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
                for (int i = 0; i < Ambient.N; i++) { String s2 = Ambient.status(MainActivity.this, i); status[i].setText(s2); status[i].setVisibility(s2.isEmpty() ? View.GONE : View.VISIBLE); }
                h.postDelayed(this, 500);
            }
        };
        dlg.setOnDismissListener(x -> { Ambient.previewing = false; Ambient.update(this); if (screen == 2) showSettings(); });
        Ambient.previewing = true;
        Ambient.update(this);
        Ambient.pump(this);
        dlg.show();
        poll.run();
    }

    void showVoices() {
        LinearLayout b = col();
        b.addView(tv("Tap the play button to hear a voice. Move any slider while it plays (or while a book is read aloud) and you hear it change.", 13, SUB, false), lp(-1, -2, 4, 0, 0, 10));
        final java.util.List<Runnable> redraw = new java.util.ArrayList<>();      // the voice rows
        final java.util.List<Runnable> sliders = new java.util.ArrayList<>();     // the sliders (a preset changes them all)
        final Dialog[] dlg = new Dialog[1];
        final boolean[][] cancel = {null};
        final String[] playing = {""};   // the voice whose sample is making sound
        final String[] loading = {""};   // the voice whose sample is being prepared (the button spins)
        // the pitch slider belongs to the voice you are hearing (its sample is playing), else to the voice in use: before, it always changed the voice in use,
        // so moving it while the OTHER voice played changed nothing you could hear
        final java.util.function.Supplier<NaturalVoice.Voice> pitchVoice = () -> NaturalVoice.pitchOwner(playing[0], loading[0], NaturalVoice.current(this));
        // every change of a control: the sample that is playing and a book that is being read aloud use it at once
        final Runnable tuned = () -> { VoicePreview.refresh(); Player.voiceSettingsChanged(); };
        // pace and pitch are made by the engine and a resampling: the passage is made again (a few seconds), the colour controls above are instant
        final Runnable tunedSynth = () -> { VoicePreview.resynth(); VoicePreview.refresh(); Player.voiceSettingsChanged(); };
        // ---- style presets: they set every slider below
        b.addView(tv("Style", 13, SUB, true), lp(-1, -2, 4, 0, 0, 6));
        b.addView(chips(new String[]{"Calm", "Natural", "Lively"}, Store.sp(this).getInt("nvPreset", 1), i -> {
            NaturalVoice.applyPreset(this, i);
            for (Runnable r : sliders) r.run();
            tunedSynth.run();
            if (!playing[0].isEmpty()) Toast.makeText(this, "The variation of the voice changes the next time it starts", Toast.LENGTH_SHORT).show();
        }), lp(-1, -2, 0, 0, 0, 12));
        // download a voice, then run `then` on the main thread once it is on the phone
        java.util.function.BiConsumer<NaturalVoice.Voice, Runnable> fetch = (v, then) -> {
            cancel[0] = NaturalVoice.startDownload(this, v);
            for (Runnable d : redraw) d.run();
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (dlg[0] == null || !dlg[0].isShowing()) return;
                    for (Runnable d : redraw) d.run();
                    if (NaturalVoice.downloading) h.postDelayed(this, 500);
                    else if (NaturalVoice.installed(MainActivity.this, v)) then.run();
                }
            }, 500);
        };
        for (NaturalVoice.Voice v : NaturalVoice.VOICES) {
            LinearLayout right = hrow();
            TextView mark = tv("", 14, Ds.ORANGE, true);
            mark.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            mark.setMinWidth(dp(58));
            FrameLayout playBtn = new FrameLayout(this);
            playBtn.setBackground(rr(CARD, 20));
            right.addView(mark, new LinearLayout.LayoutParams(-2, -2));
            right.addView(playBtn, lp(dp(40), dp(40), 6, 0, 0, 0));
            LinearLayout row = row(v.label, v.desc, right, null);
            row.setBackground(rr(CARD2, 18));
            TextView vsub = (TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(1);
            Runnable draw = () -> {
                boolean mine = NaturalVoice.downloading && NaturalVoice.downloadingId.equals(v.id);
                boolean inst = NaturalVoice.installed(this, v);
                boolean sel = NaturalVoice.current(this).id.equals(v.id) && inst;
                mark.setText(mine ? Math.max(0, NaturalVoice.dlPct) + "%" : sel ? "In use" : inst ? "Use" : "Get");
                vsub.setText(mine ? "Downloading… tap to stop" : v.desc);
                playBtn.removeAllViews();
                boolean spin = loading[0].equals(v.id) || mine;
                boolean on = playing[0].equals(v.id) || loading[0].equals(v.id);
                playBtn.addView(ico(on ? 5 : 4, Ds.ORANGE, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
                if (spin) {   // a ring turns around the button while the voice is being made (the first time takes a few seconds)
                    android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
                    pb.setIndeterminate(true);
                    pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ds.ORANGE));
                    playBtn.addView(pb, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
                }
                playBtn.setAlpha(inst || !mine ? 1f : 0.5f);
            };
            redraw.add(draw);
            Runnable preview = () -> {
                VoicePreview.stop();
                loading[0] = v.id; playing[0] = "";
                for (Runnable d : redraw) d.run();
                for (Runnable r : sliders) r.run();
                VoicePreview.play(this, v, new VoicePreview.Listener() {
                    @Override public void onPlaying() { runOnUiThread(() -> { if (loading[0].equals(v.id)) { loading[0] = ""; playing[0] = v.id; } for (Runnable d : redraw) d.run(); for (Runnable r : sliders) r.run(); }); }
                    @Override public void onEnd(String problem) {
                        runOnUiThread(() -> {
                            if (loading[0].equals(v.id)) loading[0] = "";
                            if (playing[0].equals(v.id)) playing[0] = "";
                            if (problem != null) Toast.makeText(MainActivity.this, problem, Toast.LENGTH_SHORT).show();
                            for (Runnable d : redraw) d.run();
                            for (Runnable r : sliders) r.run();
                        });
                    }
                });
            };
            // the play button: hear it (fetches the voice first when it is not on the phone); a second tap stops it
            playBtn.setOnClickListener(x -> {
                if (playing[0].equals(v.id) || loading[0].equals(v.id)) { VoicePreview.stop(); playing[0] = ""; loading[0] = ""; for (Runnable d : redraw) d.run(); for (Runnable r : sliders) r.run(); return; }
                if (NaturalVoice.downloading) { Toast.makeText(this, "Wait for the download to finish", Toast.LENGTH_SHORT).show(); return; }
                if (NaturalVoice.installed(this, v)) preview.run();
                else fetch.accept(v, preview);
            });
            // the row: use this voice (fetches it first when it is not on the phone)
            row.setOnClickListener(x -> {
                if (NaturalVoice.downloading) {
                    if (NaturalVoice.downloadingId.equals(v.id) && cancel[0] != null) cancel[0][0] = true;
                    return;
                }
                Runnable use = () -> {
                    NaturalVoice.setCurrent(this, v);
                    Toast.makeText(this, v.label + " will read your books", Toast.LENGTH_SHORT).show();
                    for (Runnable d : redraw) d.run();
                    for (Runnable r : sliders) r.run();   // the pitch slider belongs to the voice in use
                    if (screen == 2) showSettings();
                };
                if (NaturalVoice.installed(this, v)) use.run();
                else fetch.accept(v, use);
            });
            draw.run();
            b.addView(row, lp(-1, -2, 0, 0, 0, 8));
        }
        // ---- the controls: all of them act on the saved sound, so they can move while it plays
        b.addView(tv("Tune the sound", 13, SUB, true), lp(-1, -2, 4, 8, 0, 6));
        b.addView(tuneRow("Speed of speech", NaturalVoice.PACE_MIN, NaturalVoice.PACE_MAX, () -> NaturalVoice.pace(this), v -> v + "%", v -> { NaturalVoice.setInt(this, "nvPace", v); tunedSynth.run(); }, sliders), lp(-1, -2, 0, 0, 0, 8));
        b.addView(tuneRow(() -> "Pitch · " + pitchVoice.get().label, -3, 3, () -> NaturalVoice.pitch(this, pitchVoice.get()), v -> (v > 0 ? "+" : "") + v, v -> { NaturalVoice.setPitch(this, pitchVoice.get(), v); tunedSynth.run(); }, sliders), lp(-1, -2, 0, 0, 0, 8));
        b.addView(tuneRow("Warmth", -6, 6, () -> NaturalVoice.warm(this), v -> v == 0 ? "neutral" : v > 0 ? "warmer +" + v : "brighter " + (-v), v -> { NaturalVoice.setInt(this, "nvWarm", v); tuned.run(); }, sliders), lp(-1, -2, 0, 0, 0, 8));
        b.addView(tuneRow("Noise clean-up (hiss)", 0, 100, () -> NaturalVoice.clean(this), v -> v + "%", v -> { NaturalVoice.setInt(this, "nvClean", v); tuned.run(); }, sliders), lp(-1, -2, 0, 0, 0, 8));
        b.addView(tuneRow("Smoothness (less buzz, less metal)", 0, 100, () -> NaturalVoice.smooth(this), v -> v + "%", v -> { NaturalVoice.setInt(this, "nvSmooth", v); tuned.run(); }, sliders), lp(-1, -2, 0, 0, 0, 8));
        b.addView(tuneRow("Room (a studio feel)", 0, 100, () -> NaturalVoice.room(this), v -> v + "%", v -> { NaturalVoice.setInt(this, "nvRoom", v); tuned.run(); }, sliders), lp(-1, -2, 0, 0, 0, 8));
        TextView reset = button("Back to Natural", CARD2, TXT);
        reset.setOnClickListener(x -> {
            NaturalVoice.applyPreset(this, 1);
            for (NaturalVoice.Voice vv : NaturalVoice.VOICES) NaturalVoice.setPitch(this, vv, 0);
            for (Runnable r : sliders) r.run();
            tunedSynth.run();
            Toast.makeText(this, "Back to Natural", Toast.LENGTH_SHORT).show();
        });
        b.addView(reset, lp(-1, -2, 0, 6, 0, 8));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(b);
        dlg[0] = sheet("Natural voice", sv);
        dlg[0].setOnDismissListener(x -> VoicePreview.stop());
        dlg[0].show();
    }

    LinearLayout updateRow() {
        LinearLayout r = row("Check for update", "Installed: " + Updater.installedVersion(this), null, null);
        TextView sub = (TextView) ((LinearLayout) r.getChildAt(0)).getChildAt(1);
        boolean[] busy = {false};
        if (Updater.dlRunning || DownloadService.paused.toString().contains("update:")) watchUpdate(sub);
        r.setOnClickListener(v -> {
            if (Updater.dlRunning) { DownloadService.pause(this); return; }                  // tap while downloading = pause
            if (DownloadService.paused.toString().contains("update:")) { DownloadService.resume(this); watchUpdate(sub); return; }   // tap while paused = resume
            if (busy[0]) return;
            busy[0] = true;
            sub.setText("Checking…");
            Updater.check(this, (n, err) -> {
                busy[0] = false;
                if (err != null) { sub.setText(err); return; }
                if (n == null) { sub.setText("You're on the latest version (" + Updater.installedVersion(this) + ")"); return; }
                sub.setText("Version " + n.version + " is available");
                confirmUpdate(n, sub, busy);
            });
        });
        return r;
    }

    /** Keeps the update row's text current while the update downloads in the background (and picks it up again when Settings is reopened). */
    void watchUpdate(TextView sub) {
        h.post(new Runnable() {
            @Override public void run() {
                if (screen != 2 || !sub.isAttachedToWindow()) return;
                if (Updater.dlRunning) {
                    sub.setText("Downloading… " + Math.max(0, Updater.dlPct) + "% · tap to pause");
                    h.postDelayed(this, 500);
                } else if (DownloadService.paused.toString().contains("update:")) sub.setText("Paused · tap to resume");
                else if (!Updater.dlError.isEmpty()) sub.setText(Updater.dlError);
                else if (Updater.pending != null && Updater.dlPct < 0 && java.util.Objects.equals(sub.getTag(), "dl")) sub.setText("Downloaded. Confirm the install on the next screen");
                if (Updater.dlRunning) sub.setTag("dl");
            }
        });
    }

    void confirmUpdate(Updater.Info n, TextView sub, boolean[] busy) {
        String msg = "Version " + n.version + " (" + (n.size / 1048576 + 1) + " MB)" + (n.notes.isEmpty() ? "" : "\n\n" + n.notes);
        new android.app.AlertDialog.Builder(this).setTitle("Update available").setMessage(msg)
                .setNegativeButton("Later", null)
                .setPositiveButton("Update now", (d, w) -> startUpdate(n, sub, busy)).show();
    }

    /** Starts the background download (then the installer); asks for the install permission first if Android needs it. */
    void startUpdate(Updater.Info n, TextView sub, boolean[] busy) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow installs from Lockin, then tap Update again", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            return;
        }
        // the download runs in the background service (notification with Pause / Cancel): you can leave this screen and use the phone
        Updater.pending = n;
        Updater.dlRunning = true; Updater.dlPct = 0; Updater.dlError = "";
        if (busy != null) busy[0] = false;
        DownloadService.enqueue(this, "update:" + n.version);
        Toast.makeText(this, "Downloading in the background. Pause or cancel it in the notification.", Toast.LENGTH_SHORT).show();
        if (sub != null) watchUpdate(sub);
    }

    // ====================== debug log ======================
    int logFilter = 0;

    /** The log entries (a line starting with a date, plus any lines after it) that match the filter. */
    String logText(int filter, int maxChars) {
        String all = Dbg.read(Math.max(maxChars * 3, 60000));
        if (filter == 0) return all.length() > maxChars ? all.substring(all.length() - maxChars) : all;
        StringBuilder out = new StringBuilder(), cur = new StringBuilder();
        boolean keep = false;
        java.util.regex.Pattern start = java.util.regex.Pattern.compile("^\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3} ([IWEP])/(\\w+) ");
        for (String ln : all.split("\n")) {
            java.util.regex.Matcher m = start.matcher(ln);
            if (m.find()) {
                if (keep) out.append(cur);
                cur.setLength(0);
                String lv = m.group(1), tag = m.group(2);
                keep = filter == 1 ? (lv.equals("E") || lv.equals("W")) : filter == 2 ? lv.equals("P")
                        : (tag.equals("Sync") || tag.equals("Whisper") || tag.equals("Probe") || tag.equals("Book") || tag.equals("Exit") || tag.equals("CRASH"));
            }
            cur.append(ln).append('\n');
        }
        if (keep) out.append(cur);
        String r = out.toString();
        return r.length() > maxChars ? r.substring(r.length() - maxChars) : r;
    }

    void showLog() {
        screen = 5;
        root.removeAllViews();
        LinearLayout page = col();
        LinearLayout bar = hrow();
        bar.setPadding(dp(14), dp(10), dp(20), dp(6));
        FrameLayout back = new FrameLayout(this);
        back.addView(ico(1, TXT, 30), new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
        back.setOnClickListener(v -> showSettings());
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        bar.addView(tv("Debug log", 22, TXT, true), lp(-2, -2, 4, 0, 0, 0));
        page.addView(bar);

        LinearLayout top = col();
        top.setPadding(dp(20), dp(4), dp(20), dp(0));
        TextView info = tv(Dbg.header(this).trim(), 11, SUB, false);
        info.setTypeface(Typeface.MONOSPACE);
        LinearLayout ic = card();
        ic.addView(info);
        top.addView(ic, lp(-1, -2, 0, 0, 0, 10));
        TextView[] body = new TextView[1];
        ScrollView[] sv = new ScrollView[1];
        Runnable refresh = () -> {
            String t = logText(logFilter, 80000);
            body[0].setText(t.isEmpty() ? "Nothing logged for this filter yet." : t);
            info.setText(Dbg.header(this).trim());
            sv[0].post(() -> sv[0].fullScroll(View.FOCUS_DOWN));
        };
        top.addView(chips(new String[]{"All", "Problems", "Timings", "Sync"}, logFilter, i -> { logFilter = i; refresh.run(); }), lp(-1, -2, 0, 0, 0, 10));
        page.addView(top);

        sv[0] = new ScrollView(this);
        body[0] = tv("", 11, TXT, false);
        body[0].setTypeface(Typeface.MONOSPACE);
        body[0].setTextIsSelectable(true);
        body[0].setPadding(dp(20), dp(4), dp(20), dp(16));
        sv[0].addView(body[0]);
        page.addView(sv[0], new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout btns = hrow();
        btns.setPadding(dp(20), dp(8), dp(20), dp(16));
        TextView clear = button("Clear", CARD2, TXT), share = button("Share", CARD2, TXT), copy = button("Copy", Ds.ORANGE, DARK);
        copy.setOnClickListener(v -> {
            String all = "=== Lockin log ===\n" + Dbg.header(this) + "\n" + logText(logFilter, 200000);
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Lockin log", all));
            Toast.makeText(this, "Copied " + (all.length() / 1024 + 1) + " KB. Paste it into the chat", Toast.LENGTH_SHORT).show();
        });
        share.setOnClickListener(v -> {
            String all = "=== Lockin log ===\n" + Dbg.header(this) + "\n" + logText(logFilter, 100000);
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, all).putExtra(Intent.EXTRA_SUBJECT, "Lockin log"), "Share log"));
        });
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage("Clear the whole log?").setNegativeButton("Cancel", null)
                .setPositiveButton("Clear", (d, w) -> { Dbg.clear(); refresh.run(); }).show());
        btns.addView(clear, wt(0, 0, 6, 0));
        btns.addView(share, wt(6, 0, 6, 0));
        btns.addView(copy, wt(6, 0, 0, 0));
        page.addView(btns);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        refresh.run();
    }

    // ====================== tour ======================
    void showTour() {
        tourPage = 0;
        if (tour != null) root.removeView(tour);
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(BG);
        f.setClickable(true);
        f.setElevation(dp(40));
        tour = f;
        root.addView(f, new FrameLayout.LayoutParams(-1, -1));
        renderTour();
    }

    void renderTour() {
        String[][] pg = {
                {"📖", "Become who you always wanted to be", "Lockin helps you finish the books that change you: listen to the audiobook while the page follows along."},
                {"🎧", "Bring a book", "Add a PDF or EPUB, then its audiobook. No audio file? Turn on “Read it aloud for me” and the app reads it in a natural voice."},
                {"✨", "Never lose your place", "The sentence you hear is highlighted and the page turns by itself. Lost? Tap Find my page. Want the audio for a page? Tap Play this page."},
                {"⏳", "Set a goal, see it every time", "Add a countdown for your exam, first job or a skill. It sits in your status bar, so you see it every time you pick up your phone. Allow notifications and unrestricted battery so it never stops."},
                {"🚀", "Ready when you are", "Start with the book you keep putting off. Or set the first countdown and come back to it later."}};
        FrameLayout f = (FrameLayout) tour;
        f.removeAllViews();
        String[] p = pg[tourPage];
        int acc = ACC[tourPage % ACC.length];
        LinearLayout c = col();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(32), 0, dp(32), 0);
        LinearLayout e = new LinearLayout(this);
        e.setGravity(Gravity.CENTER);
        e.setBackground(rr(alpha(acc, 0x26), 80));
        String tic = Ic.forEmoji(p[0]);
        if (tic != null) e.addView(Ic.view(this, tic, 64, acc)); else e.addView(tv(p[0], 64, TXT, false));
        c.addView(e, new LinearLayout.LayoutParams(dp(160), dp(160)));
        TextView t = tv(p[1], 26, TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(32), 0, dp(12));
        c.addView(t);
        TextView b = tv(p[2], 16, SUB, false);
        b.setGravity(Gravity.CENTER);
        b.setLineSpacing(dp(3), 1f);
        c.addView(b);
        if (tourPage == 3) {
            TextView allow = button("Allow now", alpha(Ds.ORANGE, 0x33), Ds.ORANGE);
            allow.setOnClickListener(v -> {
                sync();
                try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
            });
            c.addView(allow, lp(-2, -2, 0, 24, 0, 0));
        }
        f.addView(c, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        LinearLayout dots = hrow();
        for (int i = 0; i < pg.length; i++) {
            View d = new View(this);
            d.setBackground(rr(i == tourPage ? Ds.ORANGE : Ds.LINE, 4));
            dots.addView(d, lp(dp(i == tourPage ? 22 : 8), dp(8), 4, 0, 4, 0));
        }
        FrameLayout.LayoutParams dp1 = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dp1.bottomMargin = dp(118);
        f.addView(dots, dp1);

        boolean last = tourPage == pg.length - 1;
        TextView next = button(last ? "Add my first book" : "Next", Ds.ORANGE, DARK);
        next.setOnClickListener(v -> { if (last) { endTour(); showAdd(1, false); } else { tourPage++; renderTour(); } });
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        np.setMargins(dp(24), 0, dp(24), dp(36));
        f.addView(next, np);
        if (!last) {
            TextView skip = tv("Skip", 15, SUB, true);
            skip.setPadding(dp(24), dp(22), dp(24), dp(22));
            skip.setOnClickListener(v -> endTour());
            f.addView(skip, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));
        } else {
            TextView other = tv("Add a countdown instead", 15, SUB, true);
            other.setPadding(dp(24), dp(22), dp(24), dp(22));
            other.setOnClickListener(v -> { endTour(); showAdd(0, false); });
            f.addView(other, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));
        }
    }

    void endTour() {
        Store.setFlag(this, "toured", true);
        root.removeView(tour);
        tour = null;
    }
}
