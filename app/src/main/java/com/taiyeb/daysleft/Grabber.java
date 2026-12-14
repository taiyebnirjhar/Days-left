package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/** A handle under the picture: drag it to give the picture more or less of the screen (the transcript takes the rest), tap to switch between the two. */
final class Grabber extends FrameLayout {
    interface Host {
        int height();             // the picture's height now
        void set(int px);         // live while dragging
        void done(int px, boolean tap);
    }

    Grabber(Context c, Host h) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(MainActivity.BG);
        View pill = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(MainActivity.SUB);
        g.setAlpha(150);
        g.setCornerRadius(3 * d);
        pill.setBackground(g);
        addView(pill, new LayoutParams(Math.round(44 * d), Math.round(5 * d), android.view.Gravity.CENTER));
        setContentDescription("Drag to resize the picture");
        final float[] st = new float[2];
        setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: st[0] = e.getRawY(); st[1] = h.height(); return true;
                case MotionEvent.ACTION_MOVE: h.set(Math.round(st[1] + e.getRawY() - st[0])); return true;
                case MotionEvent.ACTION_UP: h.done(h.height(), Math.abs(e.getRawY() - st[0]) < 8 * d); return true;
                default: return true;
            }
        });
    }
}
