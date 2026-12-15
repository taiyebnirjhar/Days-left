package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * One slim bar at the bottom of the watch screen: a single line "Write a note at 12:34" with a bookmark button and the notes list.
 * Touching the line opens it (a few lines, Save / Cancel), stamped with the moment you started and the video paused meanwhile.
 */
final class NoteBar extends LinearLayout {
    interface Host {
        double pos();
        void pauseForNote();
        void resumeAfterNote();
        void save(String text, long ms);
        void bookmark();
        void edit(int id, String text);
        void list();
        int count();
        void mode(boolean writing);   // the screen makes room: the picture stays, the rest steps aside
    }

    /** Keeps the screen above the keyboard and the system bars (Android 15 no longer resizes the window by itself). */
    static void fitInsets(View v) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            v.setOnApplyWindowInsetsListener((x, w) -> {
                android.graphics.Insets b = w.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets i = w.getInsets(android.view.WindowInsets.Type.ime());
                x.setPadding(b.left, b.top, b.right, Math.max(b.bottom, i.bottom));
                return android.view.WindowInsets.CONSUMED;
            });
        } else v.setFitsSystemWindows(true);
    }

    private final Host host;
    private final EditText in;
    private final LinearLayout actions;
    private final TextView stamp, badge;
    private int editId;
    private long stampMs = -1;
    private boolean paused;

    NoteBar(Context c, Host h) {
        super(c);
        host = h;
        setOrientation(VERTICAL);
        float d = c.getResources().getDisplayMetrics().density;
        setPadding(Math.round(12 * d), Math.round(8 * d), Math.round(12 * d), Math.round(8 * d));
        setBackgroundColor(MainActivity.BG);

        stamp = new TextView(c);
        stamp.setTextSize(12);
        stamp.setTextColor(Ds.ORANGE);
        stamp.setTypeface(stamp.getTypeface(), android.graphics.Typeface.BOLD);
        stamp.setPadding(Math.round(6 * d), 0, 0, Math.round(4 * d));
        stamp.setVisibility(GONE);
        addView(stamp);

        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        in = new EditText(c);
        in.setHint("Write a note");
        in.setHintTextColor(MainActivity.SUB);
        in.setTextColor(MainActivity.TXT);
        in.setTextSize(15);
        in.setSingleLine(false);
        in.setMaxLines(5);
        in.setGravity(Gravity.CENTER_VERTICAL);
        in.setBackground(pill(MainActivity.CARD, 22, d));
        in.setPadding(Math.round(16 * d), Math.round(10 * d), Math.round(16 * d), Math.round(10 * d));
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);   // sideways, the keyboard must not take the whole screen
        in.setOnTouchListener((v, ev) -> { if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && !writing()) open(); return false; });   // only a real touch opens the note, never an initial focus after a rotation
        line.addView(in, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Math.round(42 * d), Math.round(42 * d));
        bp.leftMargin = Math.round(8 * d);
        line.addView(btn("bookmark", "Bookmark this moment", () -> host.bookmark()), bp);
        FrameLayoutLike notesBtn = new FrameLayoutLike(c, d);
        line.addView(notesBtn.box, bp(d));
        badge = notesBtn.badge;
        addView(line);

        actions = new LinearLayout(c);
        actions.setGravity(Gravity.END);
        TextView cancel = text("Cancel", false, d), save = text("Save note", true, d);
        cancel.setOnClickListener(v -> close());
        save.setOnClickListener(v -> {
            String t = in.getText().toString().trim();
            if (t.isEmpty()) { Toast.makeText(c, "Write something first", Toast.LENGTH_SHORT).show(); return; }
            if (editId != 0) host.edit(editId, t); else host.save(t, stampMs >= 0 ? stampMs : (long) (host.pos() * 1000));
            close();
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.rightMargin = Math.round(10 * d);
        actions.addView(cancel, cp);                                   // Cancel and Save share the full width, like the editors
        actions.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
        actions.setVisibility(GONE);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = Math.round(8 * d);
        addView(actions, ap);
        refresh();
    }

    private LinearLayout.LayoutParams bp(float d) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Math.round(42 * d), Math.round(42 * d)); p.leftMargin = Math.round(6 * d); return p; }
    private LinearLayout.LayoutParams lp(float d, int l, int r) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.leftMargin = Math.round(l * d); p.rightMargin = Math.round(r * d); return p; }

    private GradientDrawable pill(int color, int r, float d) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(r * d); return g; }

    private View btn(String icon, String desc, Runnable go) {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout b = new LinearLayout(getContext());
        b.setGravity(Gravity.CENTER);
        b.setBackground(pill(MainActivity.CARD, 21, d));
        b.addView(Ic.view(getContext(), icon, 19, MainActivity.TXT));
        b.setContentDescription(desc);
        b.setOnClickListener(v -> go.run());
        return b;
    }

    private TextView text(String s, boolean primary, float d) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(14);
        t.setTextColor(primary ? Ds.INK : MainActivity.TXT);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Math.round(18 * d), Math.round(10 * d), Math.round(18 * d), Math.round(10 * d));
        t.setBackground(pill(primary ? Ds.ORANGE : MainActivity.CARD2, 16, d));
        return t;
    }

    /** The notes-list button with the number of notes on it. */
    private final class FrameLayoutLike {
        final android.widget.FrameLayout box;
        final TextView badge;
        FrameLayoutLike(Context c, float d) {
            box = new android.widget.FrameLayout(c);
            box.setBackground(pill(MainActivity.CARD, 21, d));
            ImageView ic = Ic.view(c, "notebook_pen", 19, MainActivity.TXT);
            box.addView(ic, new android.widget.FrameLayout.LayoutParams(Math.round(19 * d), Math.round(19 * d), Gravity.CENTER));
            badge = new TextView(c);
            badge.setTextSize(10);
            badge.setTextColor(Ds.INK);
            badge.setTypeface(badge.getTypeface(), android.graphics.Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(pill(Ds.ORANGE, 8, d));
            badge.setPadding(Math.round(5 * d), 0, Math.round(5 * d), 0);
            android.widget.FrameLayout.LayoutParams bpp = new android.widget.FrameLayout.LayoutParams(-2, Math.round(16 * d), Gravity.TOP | Gravity.END);
            bpp.topMargin = Math.round(1 * d); bpp.rightMargin = Math.round(1 * d);
            box.addView(badge, bpp);
            box.setContentDescription("Notes and bookmarks");
            box.setOnClickListener(v -> host.list());
        }
    }

    /** Count on the notes button. */
    void refresh() {
        int n = host.count();
        badge.setText(String.valueOf(n));
        badge.setVisibility(n > 0 ? VISIBLE : GONE);
    }

    private void open() {
        if (editId == 0 && stampMs < 0) stampMs = (long) (host.pos() * 1000);
        if (!paused) { host.pauseForNote(); paused = true; }
        stamp.setText((editId != 0 ? "Edit note" : "Note") + (stampMs >= 0 ? " · " + JournalUi.fmtMs(stampMs) : ""));
        stamp.setVisibility(VISIBLE);
        actions.setVisibility(VISIBLE);
        in.setMinLines(3);
        host.mode(true);
    }

    /** Put the bar in "writing" mode with text: from a transcript line, or to edit a note. */
    void write(int id, long ms, String text) {
        editId = id; stampMs = ms;
        in.setText(text);
        in.setSelection(in.getText().length());
        in.requestFocus();
        open();
        android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (m != null) m.showSoftInput(in, 0);
    }

    boolean writing() { return actions.getVisibility() == VISIBLE; }
    String draft() { return in.getText().toString(); }

    void close() {
        editId = 0; stampMs = -1;
        in.setText("");
        in.setMinLines(1);
        stamp.setVisibility(GONE);
        actions.setVisibility(GONE);
        android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (m != null) m.hideSoftInputFromWindow(in.getWindowToken(), 0);
        in.clearFocus();
        if (paused) { paused = false; host.resumeAfterNote(); }
        host.mode(false);
        refresh();
    }
}
