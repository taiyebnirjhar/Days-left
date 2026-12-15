package com.taiyeb.daysleft;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** The small note sheet over a picture: a time chip, the field, and two equal buttons. Used by both watch screens. */
final class NoteDialog {
    interface Done { void save(String text); }

    private NoteDialog() {}

    private static GradientDrawable round(int color, int radiusDp, float d) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusDp * d);
        return g;
    }

    private static TextView button(Activity a, String s, boolean primary, float d) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(15);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setTextColor(primary ? Ds.INK : MainActivity.TXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Math.round(13 * d), 0, Math.round(13 * d));
        t.setBackground(round(primary ? Ds.ORANGE : MainActivity.CARD2, 18, d));
        return t;
    }

    /** @param ms the moment the note is about (-1 = none); @param editor optional "Open editor" action (gets the text typed so far). */
    static Dialog show(Activity a, boolean dark, long ms, Done save, Done editor, Runnable onDismiss) {
        final float d = a.getResources().getDisplayMetrics().density;
        Dialog dlg = new Dialog(a, dark ? android.R.style.Theme_Material_Dialog_NoActionBar : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(Math.round(18 * d), Math.round(16 * d), Math.round(18 * d), Math.round(16 * d));
        b.setBackground(round(MainActivity.BG, 26, d));

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(a);
        title.setText("New note");
        title.setTextSize(17);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setTextColor(MainActivity.TXT);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (ms >= 0) {
            TextView chip = new TextView(a);
            chip.setText(JournalUi.fmtMs(ms));
            chip.setTextSize(13);
            chip.setTypeface(chip.getTypeface(), android.graphics.Typeface.BOLD);
            chip.setTextColor(Ds.INK);
            chip.setPadding(Math.round(12 * d), Math.round(5 * d), Math.round(12 * d), Math.round(5 * d));
            chip.setBackground(round(Ds.ORANGE, 14, d));
            head.addView(chip);
        }
        b.addView(head);

        EditText in = new EditText(a);
        in.setHint("What matters here?");
        in.setHintTextColor(MainActivity.SUB);
        in.setTextColor(MainActivity.TXT);
        in.setTextSize(16);
        in.setMinLines(3);
        in.setMaxLines(6);
        in.setGravity(Gravity.TOP);
        in.setBackground(round(MainActivity.CARD, 16, d));
        in.setPadding(Math.round(14 * d), Math.round(12 * d), Math.round(14 * d), Math.round(12 * d));
        in.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
        ip.topMargin = Math.round(12 * d);
        b.addView(in, ip);

        LinearLayout row = new LinearLayout(a);
        TextView cancel = button(a, "Cancel", false, d), ok = button(a, "Save note", true, d);
        cancel.setOnClickListener(v -> dlg.dismiss());
        ok.setOnClickListener(v -> {
            String t = in.getText().toString();
            if (t.trim().isEmpty()) { Toast.makeText(a, "Write something first", Toast.LENGTH_SHORT).show(); return; }
            dlg.dismiss();
            save.save(t);
        });
        int gap = Math.round(10 * d);
        if (editor != null) {
            TextView more = button(a, "Open editor", false, d);
            more.setOnClickListener(v -> { String t = in.getText().toString(); dlg.dismiss(); editor.save(t); });
            row.addView(more, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(new View(a), new LinearLayout.LayoutParams(gap, 1));
        }
        row.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(new View(a), new LinearLayout.LayoutParams(gap, 1));
        row.addView(ok, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = Math.round(12 * d);
        b.addView(row, rp);

        dlg.setContentView(b);
        dlg.setOnDismissListener(x -> { if (onDismiss != null) onDismiss.run(); });
        Window w = dlg.getWindow();
        if (w != null) {
            boolean land = a.getResources().getDisplayMetrics().widthPixels > a.getResources().getDisplayMetrics().heightPixels;
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels - Math.round(24 * d), Math.round(520 * d)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(land ? Gravity.TOP | Gravity.CENTER_HORIZONTAL : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);   // sideways the keyboard is tall: sit above it
            w.getAttributes().y = Math.round((land ? 10 : 12) * d);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            w.setDimAmount(0.35f);
        }
        dlg.show();
        return dlg;
    }
}
