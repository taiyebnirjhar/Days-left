package com.taiyeb.daysleft;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** Pinch to zoom (1x-5x) and pan the picture inside its frame, so small text on a screen recording can be read. */
final class Zoomable {
    interface Change { void on(float zoom); }

    private final View frame, target;
    private final ScaleGestureDetector sd;
    private float z = 1f, tx, ty, lfx, lfy;
    private Change change;

    Zoomable(Context c, View frame, View target) {
        this.frame = frame;
        this.target = target;
        sd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector d) { lfx = d.getFocusX(); lfy = d.getFocusY(); return true; }
            @Override public boolean onScale(ScaleGestureDetector d) {
                z = Math.max(1f, Math.min(5f, z * d.getScaleFactor()));
                tx += d.getFocusX() - lfx;
                ty += d.getFocusY() - lfy;
                lfx = d.getFocusX(); lfy = d.getFocusY();
                apply();
                if (change != null) change.on(z);
                return true;
            }
        });
    }

    void onChange(Change c) { change = c; }

    /** True when this touch belongs to zooming (two fingers): the caller should not treat it as a tap or a drag. */
    boolean touch(MotionEvent e) {
        sd.onTouchEvent(e);
        return sd.isInProgress() || e.getPointerCount() > 1;
    }

    boolean zoomed() { return z > 1.02f; }
    float zoom() { return z; }

    /** One-finger drag while zoomed (dx, dy as in onScroll: previous minus current). */
    void pan(float dx, float dy) { tx -= dx; ty -= dy; apply(); }

    void reset() { z = 1f; tx = 0; ty = 0; apply(); if (change != null) change.on(1f); }

    private void apply() {
        float mx = Math.max(0f, (target.getWidth() * z - frame.getWidth()) / 2f), my = Math.max(0f, (target.getHeight() * z - frame.getHeight()) / 2f);
        tx = Math.max(-mx, Math.min(mx, tx));
        ty = Math.max(-my, Math.min(my, ty));
        if (z <= 1.001f) { tx = 0; ty = 0; }
        target.setScaleX(z);
        target.setScaleY(z);
        target.setTranslationX(tx);
        target.setTranslationY(ty);
    }
}
