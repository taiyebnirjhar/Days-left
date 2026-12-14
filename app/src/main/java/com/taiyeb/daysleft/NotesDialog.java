package com.taiyeb.daysleft;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/** The notes and bookmarks of one item in a sheet: tap one to go to that moment, long-press to edit it. */
final class NotesDialog {
    private NotesDialog() {}

    interface Act { void run(Entry e); }

    static Dialog show(Context c, boolean dark, List<Entry> mine, Act jump, Act edit) {
        float d = c.getResources().getDisplayMetrics().density;
        Dialog dlg = new Dialog(c, dark ? android.R.style.Theme_Material_Dialog_NoActionBar : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(16 * d), Math.round(16 * d), Math.round(16 * d), Math.round(16 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(MainActivity.BG);
        bg.setCornerRadii(new float[]{28 * d, 28 * d, 28 * d, 28 * d, 0, 0, 0, 0});
        box.setBackground(bg);
        TextView t = new TextView(c);
        t.setText("Notes and bookmarks" + (mine.isEmpty() ? "" : " · " + mine.size()));
        t.setTextSize(17);
        t.setTextColor(MainActivity.TXT);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        box.addView(t);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        if (mine.isEmpty()) {
            TextView e = new TextView(c);
            e.setText("Nothing yet. Write a note below the transcript, or bookmark a moment.");
            e.setTextSize(14);
            e.setTextColor(MainActivity.SUB);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Math.round(10 * d);
            list.addView(e, lp);
        }
        for (Entry e : mine) {
            boolean bm = e.labels.contains("Bookmark");
            String first = !e.title.isEmpty() ? e.title : e.body.trim().split("\n")[0];
            if (first.isEmpty()) first = "Untitled note";
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Math.round(14 * d), Math.round(12 * d), Math.round(14 * d), Math.round(12 * d));
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(MainActivity.CARD);
            rb.setCornerRadius(16 * d);
            row.setBackground(rb);
            row.addView(Ic.view(c, bm ? "bookmark" : "pen_line", 18, bm ? Ds.ORANGE : MainActivity.SUB));
            TextView tm = new TextView(c);
            tm.setText(e.audioMs >= 0 ? JournalUi.fmtMs(e.audioMs) : "");
            tm.setTextSize(13);
            tm.setTextColor(Ds.ORANGE);
            tm.setTypeface(tm.getTypeface(), android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.leftMargin = Math.round(12 * d);
            row.addView(tm, tp);
            TextView tx = new TextView(c);
            tx.setText(first);
            tx.setTextSize(15);
            tx.setTextColor(MainActivity.TXT);
            tx.setMaxLines(2);
            tx.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(0, -2, 1f);
            xp.leftMargin = Math.round(12 * d);
            row.addView(tx, xp);
            row.setOnClickListener(v -> { dlg.dismiss(); jump.run(e); });
            row.setOnLongClickListener(v -> { dlg.dismiss(); edit.run(e); return true; });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = Math.round(8 * d);
            list.addView(row, rp);
        }
        if (!mine.isEmpty()) {
            TextView hint = new TextView(c);
            hint.setText("Tap to go there · hold to edit");
            hint.setTextSize(12);
            hint.setTextColor(MainActivity.SUB);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2);
            hp.topMargin = Math.round(10 * d);
            list.addView(hint, hp);
        }
        ScrollView sv = new ScrollView(c);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(box);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(Math.min(c.getResources().getDisplayMetrics().widthPixels, Math.round(560 * d)), Math.min(c.getResources().getDisplayMetrics().heightPixels - Math.round(80 * d), Math.round(520 * d)));
            w.setGravity(Gravity.BOTTOM);
        }
        dlg.show();
        return dlg;
    }
}
