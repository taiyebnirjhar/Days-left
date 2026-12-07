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
        long today = java.time.LocalDate.now().toEpochDay();
        java.util.List<Cd> cds = new java.util.ArrayList<>();
        String[][] d = {{"Final exam", "📝", "43", "90", "0"}, {"Trip to Cox's Bazar", "✈️", "9", "30", "1"}, {"Anniversary", "💍", "212", "365", "4"}, {"Launch day", "🎯", "0", "20", "2"}};
        for (int i = 0; i < d.length; i++) {
            Cd c = new Cd(); c.id = i + 1; c.label = d[i][0]; c.emoji = d[i][1]; c.target = today + Long.parseLong(d[i][2]);
            c.start = today + Long.parseLong(d[i][2]) - Long.parseLong(d[i][3]); c.color = Integer.parseInt(d[i][4]); cds.add(c);
        }
        Store.save(a, cds);
        Plan p = new Plan(); p.id = 1; p.name = "Summer reading"; p.emoji = "📚"; p.start = today - 20; p.deadline = today + 40; p.color = 0;
        Learn.savePlans(a, java.util.Collections.singletonList(p));
        java.util.List<Item> its = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) { Item it = new Item(); it.id = i + 1; it.planId = 1; it.title = "Book " + (i + 1); it.mins = 360; it.done = i < 2; its.add(it); }
        Learn.saveItems(a, its);
        for (int i = 0; i < 4; i++) {
            Store.setNum(a, "tab", i);
            a.renderList();
            shot(a, "tab" + i);
        }
        a.showSettings(); shot(a, "settings");
        a.showEditor(Store.load(a).get(0), false); shot(a, "editor");
        a.showTemplates(); shot(a, "templates");
        a.showStudio(); shot(a, "studio");
    }
}
