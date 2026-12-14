package com.taiyeb.daysleft;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** The "..." menu of the watch screen: everything that is not needed every second lives here, one tidy list. */
final class MoreSheet {
    private MoreSheet() {}

    static final class Row {
        final String icon, label, value;
        final boolean on;
        final Runnable go;
        Row(String icon, String label, String value, boolean on, Runnable go) { this.icon = icon; this.label = label; this.value = value; this.on = on; this.go = go; }
    }

    static List<Row> rows() { return new ArrayList<>(); }

    /** A small visible button (icon + short text) for things that must not hide in the menu, e.g. "1/3" files. */
    static View pill(Context c, String icon, String text, Runnable go) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout p = new LinearLayout(c);
        p.setGravity(Gravity.CENTER);
        p.setPadding(Math.round(10 * d), 0, Math.round(12 * d), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(MainActivity.CARD);
        g.setCornerRadius(16 * d);
        p.setBackground(g);
        p.addView(Ic.view(c, icon, 16, Ds.ORANGE));
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(MainActivity.TXT);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Math.round(6 * d);
        p.addView(t, lp);
        p.setContentDescription("Files in this item");
        p.setOnClickListener(v -> go.run());
        return p;
    }

    static Dialog show(Context c, boolean dark, String title, List<Row> rows) {
        float d = c.getResources().getDisplayMetrics().density;
        Dialog dlg = new Dialog(c, dark ? android.R.style.Theme_Material_Dialog_NoActionBar : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(8 * d), Math.round(14 * d), Math.round(8 * d), Math.round(10 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(MainActivity.BG);
        bg.setCornerRadii(new float[]{28 * d, 28 * d, 28 * d, 28 * d, 0, 0, 0, 0});
        box.setBackground(bg);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(15);
        t.setTextColor(MainActivity.SUB);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(Math.round(14 * d), 0, 0, Math.round(6 * d));
        box.addView(t);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Row r : rows) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Math.round(14 * d), Math.round(13 * d), Math.round(14 * d), Math.round(13 * d));
            android.widget.ImageView ic = Ic.view(c, r.icon, 20, r.on ? Ds.ORANGE : MainActivity.TXT);
            row.addView(ic);
            TextView lb = new TextView(c);
            lb.setText(r.label);
            lb.setTextSize(16);
            lb.setTextColor(MainActivity.TXT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = Math.round(14 * d);
            row.addView(lb, lp);
            if (r.value != null && !r.value.isEmpty()) {
                TextView v = new TextView(c);
                v.setText(r.value);
                v.setTextSize(14);
                v.setTextColor(r.on ? Ds.ORANGE : MainActivity.SUB);
                v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
                row.addView(v);
            }
            row.setOnClickListener(x -> { dlg.dismiss(); if (r.go != null) r.go.run(); });
            list.addView(row);
        }
        ScrollView sv = new ScrollView(c);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(box);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(Math.min(c.getResources().getDisplayMetrics().widthPixels, Math.round(560 * d)), Math.min(c.getResources().getDisplayMetrics().heightPixels - Math.round(60 * d), Math.round(640 * d)));
            w.setGravity(Gravity.BOTTOM);
        }
        dlg.show();
        return dlg;
    }
}
