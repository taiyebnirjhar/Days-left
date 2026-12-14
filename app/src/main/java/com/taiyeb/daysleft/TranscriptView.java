package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/** The transcript list used by the YouTube screen: the spoken line underlined and followed, tap to play from there, long-press menu, find. */
final class TranscriptView extends LinearLayout {
    interface Host {
        double pos();
        void seek(double sec);
        void bookmark(double sec);
        void useInNote(double sec, String text);
        boolean dark();
    }

    private final Host host;
    private final TextView stat;
    private final Marked text;
    private final TextView headMore, footMore;   // 'Loading earlier…' / 'Loading more…' rows at the ends while more lines wait
    private final LinearLayout col;
    private boolean loadingMore;
    private final ScrollView scroll;
    private final EditText find;
    private Transcript tr = new Transcript();
    private int ver = -1, cur = -1;
    private long manual;
    private int[] st = new int[0], en = new int[0];
    private int base = 0, shownN = 0;   // only the lines [base, base+shownN) are in the TextView: a 2 h talk is ~20k words, laying that out in one go made every rotate / resize / new window stutter
    private static final int BEFORE = 60, AFTER = 100, EDGE = 15;
    int lastFound = -1;

    TranscriptView(Context c, Host h) {
        super(c);
        host = h;
        setOrientation(VERTICAL);
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = tv("TRANSCRIPT", 12, MainActivity.SUB, true);
        t.setLetterSpacing(0.08f);
        head.addView(t, new LayoutParams(0, -2, 1f));
        stat = tv("", 12, Ds.ORANGE, true);
        head.addView(stat);
        android.widget.ImageView sIc = Ic.view(c, "search", 18, MainActivity.SUB);
        sIc.setPadding(dp(11), dp(7), dp(11), dp(7));
        sIc.setContentDescription("Find in the transcript");
        head.addView(sIc, new LayoutParams(dp(40), dp(34)));
        LayoutParams hp = new LayoutParams(-1, -2);
        hp.setMargins(dp(4), dp(4), 0, dp(6));
        addView(head, hp);
        find = new EditText(c);
        find.setHint("Find in the transcript");
        find.setHintTextColor(MainActivity.SUB);
        find.setTextColor(MainActivity.TXT);
        find.setTextSize(15);
        find.setSingleLine(true);
        find.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        find.setBackground(round(MainActivity.CARD, 18));
        find.setPadding(dp(16), dp(10), dp(16), dp(10));
        find.setOnEditorActionListener((v, a, e) -> { findNext(); return true; });
        LayoutParams fp = new LayoutParams(-1, -2);
        fp.bottomMargin = dp(8);
        find.setVisibility(GONE);   // behind the search icon: it takes room only when wanted
        sIc.setOnClickListener(v -> {
            boolean show = find.getVisibility() != VISIBLE;
            find.setVisibility(show ? VISIBLE : GONE);
            if (show) find.requestFocus();
        });
        addView(find, fp);
        scroll = new ScrollView(c);
        scroll.setBackground(round(MainActivity.CARD, 18));
        text = new Marked(c);
        text.setTextSize(16); text.setTextColor(MainActivity.TXT);
        text.setLineSpacing(dp(4), 1f);
        text.setPadding(dp(16), dp(14), dp(16), dp(14));
        text.setHint("The words appear here, with the one being said underlined.");
        text.setHintTextColor(MainActivity.SUB);
        col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        headMore = more("Loading earlier…");
        footMore = more("Loading more…");
        col.addView(headMore, new LayoutParams(-1, -2));
        col.addView(text, new LayoutParams(-1, -2));
        col.addView(footMore, new LayoutParams(-1, -2));
        scroll.addView(col, new ViewGroup.LayoutParams(-1, -2));
        GestureDetector gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) { int i = lineAt(e); if (i >= 0) playFrom(i); return true; }
            @Override public void onLongPress(MotionEvent e) { int i = lineAt(e); if (i >= 0) menu(i); }
        });
        text.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.getParent().requestDisallowInterceptTouchEvent(true);
            if (a == MotionEvent.ACTION_MOVE) manual = System.currentTimeMillis();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) v.getParent().requestDisallowInterceptTouchEvent(false);
            return gd.onTouchEvent(ev);
        });
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {   // the reader reached the end of what is shown: the loading row is already there, bring the next stretch in
            if (text.getLayout() == null || shownN == 0 || loadingMore || System.currentTimeMillis() - manual > 1500) return;
            boolean top = y < dp(40) && base > 0, bottom = y + scroll.getHeight() > col.getHeight() - dp(40) && base + shownN < tr.size();
            if (!top && !bottom) return;
            loadingMore = true;
            final int centre = top ? base : base + shownN;
            postDelayed(() -> { loadingMore = false; render(centre); }, 260);   // a beat, so the row is seen like an infinite list
        });
        addView(scroll, new LayoutParams(-1, 0, 1f));   // takes all the room that is left
    }

    private TextView more(String s) {
        TextView t = tv(s, 13, MainActivity.SUB, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setVisibility(GONE);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), Typeface.BOLD);
        return t;
    }

    private GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(r));
        return g;
    }

    void setTranscript(Transcript t) { if (t != tr) { tr = t; ver = -1; } }
    Transcript transcript() { return tr; }
    void setStatus(String s) { stat.setText(s); }
    CharSequence shownText() { return text.getText(); }

    private int lineAt(MotionEvent e) {
        if (text.getLayout() == null || st.length == 0) return -1;
        int off = text.getOffsetForPosition(e.getX(), e.getY());
        int lo = 0, hi = st.length - 1, r = -1;
        while (lo <= hi) { int m = (lo + hi) >>> 1; if (st[m] <= off) { r = m; lo = m + 1; } else hi = m - 1; }
        return r < 0 ? -1 : base + r;
    }

    void playFrom(int i) {
        List<Transcript.Line> ls = tr.snapshot();
        if (i < 0 || i >= ls.size()) return;
        manual = 0;
        host.seek(ls.get(i).s);
    }

    private void menu(int i) {
        List<Transcript.Line> ls = tr.snapshot();
        if (i < 0 || i >= ls.size()) return;
        Transcript.Line l = ls.get(i);
        String[] opts = {"Play from here", "Bookmark here", "Use in a note", "Copy"};
        new android.app.AlertDialog.Builder(getContext(), host.dark() ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle(JournalUi.fmtMs((long) (l.s * 1000))).setItems(opts, (d, w) -> {
                    if (w == 0) playFrom(i);
                    else if (w == 1) host.bookmark(l.s);
                    else if (w == 2) host.useInNote(l.s, l.t);
                    else {
                        android.content.ClipboardManager cm = getContext().getSystemService(android.content.ClipboardManager.class);
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("transcript", l.t));
                        Toast.makeText(getContext(), "Copied", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    void findNext() {
        String q = find.getText().toString();
        int j = tr.find(q, cur);
        lastFound = j;
        if (j < 0) { Toast.makeText(getContext(), q.trim().isEmpty() ? "Type a word to find" : "Not in the transcript", Toast.LENGTH_SHORT).show(); return; }
        playFrom(j);
    }

    /** Puts the lines around `centre` into the TextView; keeps the reader's place when the window only moves a little. */
    private void render(int centre) {
        List<Transcript.Line> ls = tr.snapshot();
        int n = ls.size();
        int lo = Math.max(0, Math.min(centre, n - 1) - BEFORE), hi = Math.min(n, lo + BEFORE + AFTER);
        lo = Math.max(0, hi - (BEFORE + AFTER));
        // anchor: the line at the top of the view and how far it is scrolled, so a new window does not make the text jump
        int anchor = -1, delta = 0;
        if (text.getLayout() != null && st.length > 0) {
            int ln = text.getLayout().getLineForVertical(Math.max(0, scroll.getScrollY() - text.getTop()));
            int off = text.getLayout().getLineStart(ln);
            int a = 0;
            while (a + 1 < st.length && st[a + 1] <= off) a++;
            anchor = base + a;
            delta = scroll.getScrollY() - text.getTop() - text.getLayout().getLineTop(text.getLayout().getLineForOffset(st[a]));
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int cnt = hi - lo;
        st = new int[cnt]; en = new int[cnt];
        for (int i = lo; i < hi; i++) {
            Transcript.Line l = ls.get(i);
            if (i > lo) { Transcript.Line p = ls.get(i - 1); sb.append(l.s - p.e > 3 || Transcript.windowOf(l.s) - Transcript.windowOf(p.e) > 1 ? "\n\n" : " "); }
            st[i - lo] = sb.length();
            sb.append(l.t);
            en[i - lo] = sb.length();
        }
        base = lo; shownN = cnt;
        headMore.setVisibility(lo > 0 ? VISIBLE : GONE);
        footMore.setVisibility(hi < n ? VISIBLE : GONE);
        text.setText(sb, TextView.BufferType.SPANNABLE);
        cur = -1; text.setMark(-1, -1);
        if (anchor >= lo && anchor < hi) {
            final int ai = anchor - lo, dl = delta;
            text.post(() -> { if (text.getLayout() != null && ai < st.length) scroll.scrollTo(0, Math.max(0, text.getTop() + text.getLayout().getLineTop(text.getLayout().getLineForOffset(st[ai])) + dl)); });
        }
    }

    private void mark(int idx) {
        cur = idx;
        int k = idx - base;
        if (idx < 0 || k < 0 || k >= st.length) { text.setMark(-1, -1); return; }
        text.setMark(st[k], en[k]);   // an orange underline drawn under the spoken line, like the marker in the books; the text keeps its colour
    }

    /** The reader's text with an orange underline under one range: drawn in onDraw, so moving it costs a repaint, not a new layout. */
    static final class Marked extends TextView {
        private int a = -1, b = -1;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Marked(Context c) { super(c); p.setColor(Ds.ORANGE); }
        /** The words under the underline (tests read this). */
        String marked() { return a < 0 || b > getText().length() ? "" : getText().subSequence(a, b).toString(); }
        void setMark(int from, int to) { if (from != a || to != b) { a = from; b = to; invalidate(); } }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            super.onDraw(cv);
            android.text.Layout l = getLayout();
            if (l == null || a < 0 || b <= a || b > getText().length()) return;
            float d = getResources().getDisplayMetrics().density;
            int la = l.getLineForOffset(a), lb = l.getLineForOffset(b - 1);
            cv.save();
            cv.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
            for (int ln = la; ln <= lb; ln++) {
                float x0 = ln == la ? l.getPrimaryHorizontal(a) : l.getLineLeft(ln);
                float x1 = ln == lb ? l.getPrimaryHorizontal(b) : l.getLineRight(ln);
                if (ln == lb && l.getLineEnd(ln) <= b) x1 = Math.min(x1 == 0 ? l.getLineRight(ln) : x1, l.getLineRight(ln));
                if (x1 < x0) { float t = x0; x0 = x1; x1 = t; }
                float y = l.getLineBaseline(ln) + d * 3f;
                cv.drawRoundRect(x0, y, x1, y + d * 2f, d, d, p);
            }
            cv.restore();
        }
    }

    /** Redraw when the transcript changed, underline the line being said, follow it (not for 5 s after the reader scrolled). */
    void tick() {
        int idx = tr.indexAt(host.pos());
        int total = tr.size();
        boolean reader = System.currentTimeMillis() - manual <= 5000;
        boolean outside = idx >= 0 && (idx < base || idx >= base + shownN);
        boolean nearEdge = idx >= 0 && !reader && ((idx < base + EDGE && base > 0) || (idx >= base + shownN - EDGE && base + shownN < total));
        boolean moved = false;
        if (tr.version != ver || outside || nearEdge) {
            ver = tr.version;
            render(idx >= 0 ? idx : (shownN > 0 ? base + shownN / 2 : 0));
            moved = true;
        }
        if ((idx != cur || moved) && (idx < 0 || idx < base + shownN)) {
            mark(idx);
            if (idx >= 0 && !reader && text.getLayout() != null) {
                int ln = text.getLayout().getLineForOffset(st[idx - base]);
                int y = Math.max(0, text.getTop() + text.getLayout().getLineTop(ln) - scroll.getHeight() / 3);
                if (moved) scroll.scrollTo(0, y); else scroll.smoothScrollTo(0, y);
            }
        }
    }
}
