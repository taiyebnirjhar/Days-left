package com.taiyeb.daysleft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The shell: top bar, floating four-place navigation, the four tabs; plus optional screenshots (SHOTS=dir). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w393dp-h851dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ShellE2ETest {
    MainActivity a;

    @Before public void setUp() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    static View byDesc(View root, String d) {
        for (View v : Ui.all(root)) if (d.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        throw new AssertionError("no view described " + d);
    }

    @Test public void fourPlacesAreReachableFromTheFloatingBar() {
        View s = a.getWindow().getDecorView();
        String[] names = {"Countdowns", "Library", "Learn", "Insights"};
        for (int i = 0; i < 4; i++) {
            Ui.tap(byDesc(s, names[i]));
            assertEquals(i, a.tab());
        }
        Ui.tap(byDesc(s, "Insights"));
        assertTrue(Ui.has(a.getWindow().getDecorView(), "items finished"));
        Ui.tap(byDesc(a.getWindow().getDecorView(), "Learn"));
        assertTrue(Ui.has(a.getWindow().getDecorView(), "No learning plans yet"));
    }

    @Test public void settingsOpensFromTheOrangePill() {
        View s = a.getWindow().getDecorView();
        for (View v : Ui.all(s)) if (v instanceof android.widget.LinearLayout && v.hasOnClickListeners()
                && v.getBackground() instanceof android.graphics.drawable.GradientDrawable
                && ((android.graphics.drawable.GradientDrawable) v.getBackground()).getColor() != null
                && ((android.graphics.drawable.GradientDrawable) v.getBackground()).getColor().getDefaultColor() == Ds.ORANGE) {
            Ui.tap(v);
            assertTrue(Ui.has(a.getWindow().getDecorView(), "Voice & sound"));
            return;
        }
        throw new AssertionError("no orange pill");
    }

    static void shot(MainActivity a, String name) throws Exception {
        String dir = System.getenv("SHOTS");
        if (dir == null) return;
        View v = a.getWindow().getDecorView();
        int w = 1080, h = 2340;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(dir + "/" + name + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    @Test public void screenshots() throws Exception {
        for (int i = 0; i < 4; i++) {
            Store.setNum(a, "tab", i);
            a.renderList();
            shot(a, "tab" + i);
        }
    }
}
