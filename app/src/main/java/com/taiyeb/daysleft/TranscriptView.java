package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Spannable;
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
    private final TextView stat, text;
    private final ScrollView scroll;
    private final EditText find;
    private Transcript tr = new Transcript();
    private int ver = -1, cur = -1;
    private long manual;
    private int[] st = new int[0], en = new int[0];
    private Object spColor, spLine, spBold;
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
        text = tv("", 16, MainActivity.TXT, false);
        text.setLineSpacing(dp(4), 1f);
        text.setPadding(dp(16), dp(14), dp(16), dp(14));
        text.setHint("The words appear here, with the one being said underlined.");
        text.setHintTextColor(MainActivity.SUB);
        scroll.addView(text, new ViewGroup.LayoutParams(-1, -2));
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
        addView(scroll, new LayoutParams(-1, 0, 1f));   // takes all the room that is left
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
        return r;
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

    private void render() {
        List<Transcript.Line> ls = tr.snapshot();
        SpannableStringBuilder sb = new SpannableStringBuilder();
        st = new int[ls.size()]; en = new int[ls.size()];
        for (int i = 0; i < ls.size(); i++) {
            Transcript.Line l = ls.get(i);
            if (i > 0) { Transcript.Line p = ls.get(i - 1); sb.append(l.s - p.e > 3 || Transcript.windowOf(l.s) - Transcript.windowOf(p.e) > 1 ? "\n\n" : " "); }
            st[i] = sb.length();
            sb.append(l.t);
            en[i] = sb.length();
        }
        text.setText(sb, TextView.BufferType.SPANNABLE);
        cur = -1; spColor = spLine = spBold = null;
    }

    private void mark(int idx) {
        if (!(text.getText() instanceof Spannable)) return;
        Spannable sp = (Spannable) text.getText();
        if (spColor != null) { sp.removeSpan(spColor); sp.removeSpan(spLine); sp.removeSpan(spBold); spColor = null; }
        cur = idx;
        if (idx < 0 || idx >= st.length) return;
        spColor = new ForegroundColorSpan(Ds.ORANGE); spLine = new UnderlineSpan(); spBold = new StyleSpan(Typeface.BOLD);
        sp.setSpan(spColor, st[idx], en[idx], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(spLine, st[idx], en[idx], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(spBold, st[idx], en[idx], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Redraw when the transcript changed, underline the line being said, follow it (not for 5 s after the reader scrolled). */
    void tick() {
        if (tr.version != ver) { ver = tr.version; render(); }
        int idx = tr.indexAt(host.pos());
        if (idx != cur && idx < st.length) {
            mark(idx);
            if (idx >= 0 && System.currentTimeMillis() - manual > 5000 && text.getLayout() != null) {
                int ln = text.getLayout().getLineForOffset(st[idx]);
                scroll.smoothScrollTo(0, Math.max(0, text.getLayout().getLineTop(ln) - scroll.getHeight() / 3));
            }
        }
    }
}
