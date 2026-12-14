package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/**
 * A handle next to the picture: drag it to give the picture more or less room (the transcript takes the rest), tap to switch between two sizes.
 * Horizontal strip under the picture when upright, vertical strip beside it when the phone is on its side.
 * The size is applied at most once per frame, so dragging stays smooth.
 */
final class Grabber extends FrameLayout {
    interface Host {
        int size();               // the picture's height (upright) or width (sideways) now
        void set(int px);         // live while dragging, at most once per frame
        void done(int px, boolean tap);
    }

    private int pending;
    private boolean queued;

    Grabber(Context c, boolean vertical, Host h) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(MainActivity.BG);
        View pill = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(MainActivity.SUB);
        g.setAlpha(150);
        g.setCornerRadius(3 * d);
        pill.setBackground(g);
        addView(pill, vertical ? new LayoutParams(Math.round(5 * d), Math.round(44 * d), android.view.Gravity.CENTER) : new LayoutParams(Math.round(44 * d), Math.round(5 * d), android.view.Gravity.CENTER));
        setContentDescription("Drag to resize the picture");
        final float[] st = new float[2];
        final Runnable apply = () -> { queued = false; h.set(pending); };
        setOnTouchListener((v, e) -> {
            float pos = vertical ? e.getRawX() : e.getRawY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: st[0] = pos; st[1] = h.size(); getParent().requestDisallowInterceptTouchEvent(true); return true;
                case MotionEvent.ACTION_MOVE:
                    pending = Math.round(st[1] + pos - st[0]);
                    if (!queued) { queued = true; postOnAnimation(apply); }
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(apply); queued = false;
                    if (Math.abs(pos - st[0]) >= 8 * d) h.set(Math.round(st[1] + pos - st[0]));
                    h.done(h.size(), Math.abs(pos - st[0]) < 8 * d);
                    return true;
                case MotionEvent.ACTION_CANCEL: removeCallbacks(apply); queued = false; return true;
                default: return true;
            }
        });
    }
}
