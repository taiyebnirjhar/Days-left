package com.taiyeb.daysleft;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.List;

/** Helpers for the end-to-end UI tests: find what a person would see and do what a person would do. */
final class Ui {
    private Ui() {}

    static List<View> all(View root) {
        List<View> out = new ArrayList<>();
        walk(root, out);
        return out;
    }
    private static void walk(View v, List<View> out) {
        out.add(v);
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), out); }
    }

    static View dialogRoot() {
        Dialog d = ShadowDialog.getLatestDialog();
        if (d == null) throw new AssertionError("no dialog is open");
        return d.getWindow().getDecorView();
    }

    /** The first TextView whose text is exactly `t`. */
    static TextView text(View root, String t) {
        for (View v : all(root)) if (v instanceof TextView && !(v instanceof android.widget.Button) && t.contentEquals(((TextView) v).getText())) return (TextView) v;
        throw new AssertionError("no text '" + t + "' on screen; there is: " + texts(root));
    }
    /** A two-line card whose first line is `title` (the Voice & sound cards). */
    static TextView card(View root, String title) {
        for (View v : all(root)) if (v instanceof TextView && ((TextView) v).getText().toString().startsWith(title + "\n")) return (TextView) v;
        throw new AssertionError("no card '" + title + "' on screen; there is: " + texts(root));
    }
    static boolean hasCard(View root, String title) {
        for (View v : all(root)) if (v instanceof TextView && ((TextView) v).getText().toString().startsWith(title + "\n")) return true;
        return false;
    }
    static boolean has(View root, String t) {
        for (View v : all(root)) if (v instanceof TextView && t.contentEquals(((TextView) v).getText())) return true;
        return false;
    }
    static List<String> texts(View root) {
        List<String> l = new ArrayList<>();
        for (View v : all(root)) if (v instanceof TextView && ((TextView) v).getText().length() > 0) l.add(((TextView) v).getText().toString());
        return l;
    }
    static List<SeekBar> seekBars(View root) {
        List<SeekBar> l = new ArrayList<>();
        for (View v : all(root)) if (v instanceof SeekBar) l.add((SeekBar) v);
        return l;
    }

    /** Tap: the view or the nearest parent that handles clicks. */
    static void tap(View v) {
        View x = v;
        while (x != null && !x.isClickable()) x = x.getParent() instanceof View ? (View) x.getParent() : null;
        if (x == null) throw new AssertionError("nothing to tap at " + v);
        x.performClick();
    }
    /** A press and release on a view that reacts to touches (the - / + buttons). */
    static void press(View v) {
        long t = android.os.SystemClock.uptimeMillis();
        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, 1, 1, 0));
        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 50, android.view.MotionEvent.ACTION_UP, 1, 1, 0));
    }
    static View byDesc(View root, String d) {
        for (View v : all(root)) if (v.getContentDescription() != null && d.contentEquals(v.getContentDescription())) return v;
        throw new AssertionError("no view described " + d);
    }
    static void tap(View root, String text) { tap(text(root, text)); }

    /** The slider that sits in the same card as a title `title` (the cards are title row + slider; a title may also be a choice elsewhere on the sheet). */
    static SeekBar sliderOf(View root, String title) {
        for (View v : all(root)) {
            if (!(v instanceof TextView) || !title.contentEquals(((TextView) v).getText())) continue;
            View card = v;
            for (int i = 0; i < 4 && card != null; i++) {
                card = card.getParent() instanceof View ? (View) card.getParent() : null;
                if (card instanceof ViewGroup) { List<SeekBar> s = seekBars(card); if (s.size() == 1) return s.get(0); if (s.size() > 1) break; }
            }
        }
        throw new AssertionError("no slider for '" + title + "'");
    }

    /** What a finger does: drag the slider to `progress` and lift. */
    static void drag(SeekBar sb, int progress) {
        SeekBar.OnSeekBarChangeListener l;
        try {
            java.lang.reflect.Field f = SeekBar.class.getDeclaredField("mOnSeekBarChangeListener");
            f.setAccessible(true);
            l = (SeekBar.OnSeekBarChangeListener) f.get(sb);
        } catch (Exception e) { throw new AssertionError(e); }
        if (l == null) throw new AssertionError("this slider has no listener");
        l.onStartTrackingTouch(sb);
        sb.setProgress(progress);
        l.onProgressChanged(sb, progress, true);
        l.onStopTrackingTouch(sb);
    }
    static void drag(View root, String title, int progress) { drag(sliderOf(root, title), progress); }
}
