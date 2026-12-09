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

    @Test public void planScreenKeepsItsHeaderAtTheTop() {
        long today = java.time.LocalDate.now().toEpochDay();
        Plan ep = new Plan(); ep.id = 2; ep.name = "test"; ep.start = today; ep.deadline = today + 30;
        Learn.savePlans(a, java.util.Collections.singletonList(ep));
        a.learn.showPlan(2);
        View v = a.getWindow().getDecorView();
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1080, 2340);
        View title = Ui.text(v, "📚 test");
        int[] loc = new int[2];
        title.getLocationInWindow(loc);
        assertTrue("the plan header sits at the top, was at y=" + loc[1], loc[1] < 300);
    }

    @Test public void thePlusIsInTheBarAndOpensTheRightSheet() {
        View s = a.getWindow().getDecorView();
        Ui.tap(byDesc(s, "Add"));
        assertTrue("on Countdowns Add offers templates", Ui.has(a.getWindow().getDecorView(), "Exam") || org.robolectric.shadows.ShadowDialog.getLatestDialog() != null || a.screen == 1);
        Store.setNum(a, "tab", 1); a.renderList();
        Ui.tap(byDesc(a.getWindow().getDecorView(), "Add"));
        assertTrue(org.robolectric.shadows.ShadowDialog.getLatestDialog() != null);
    }

    @Test public void oneAddSheetPreselectsTheScreenAndSwitches() {
        a.showAdd(0, false);
        View v = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertTrue(Ui.has(v, "Exam"));
        assertTrue(!Ui.has(v, "Read a book"));
        Ui.tap(Ui.byDesc(v, "Library tab"));
        assertTrue(Ui.has(v, "Read a book") && Ui.has(v, "Paste a list"));
        assertTrue(!Ui.has(v, "Exam"));
        Ui.tap(Ui.byDesc(v, "Countdown tab"));
        assertTrue(Ui.has(v, "Exam"));
        a.showAdd(1, false);
        assertTrue(Ui.has(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Read a book"));
    }

    @Test public void darkModeFollowsTheSettingAndTheLightOneStaysDefault() throws Exception {
        assertTrue("light by default", !Ds.dark);
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setNum(app, "theme", 2);
        MainActivity d = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertTrue(Ds.dark);
        assertEquals(Ds.BG, MainActivity.BG);
        assertTrue("dark page is dark", (Ds.BG & 0xFF) < 0x40);
        d.showSettings();
        assertTrue(Ui.has(d.getWindow().getDecorView(), "Appearance"));
        long today = java.time.LocalDate.now().toEpochDay();
        Cd c = new Cd(); c.id = 1; c.label = "Final exam"; c.emoji = "📝"; c.target = today + 40; c.start = today - 20;
        Store.save(d, java.util.Collections.singletonList(c));
        d.showHome();
        for (int i = 0; i < 4; i++) { Store.setNum(d, "tab", i); d.renderList(); shot(d, "dark" + i); }
        d.showSettings(); shot(d, "dark_settings");
        d.showStudio();
        Store.setNum(app, "theme", 1);
        MainActivity l = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertTrue("light again", !Ds.dark);
    }

    @Test public void settingsIsInTheNavAndTheOrangePillOpensTheLibrary() {
        Ui.tap(Ui.byDesc(a.getWindow().getDecorView(), "Settings"));
        assertTrue(Ui.has(a.getWindow().getDecorView(), "Voice & sound"));
        a.showHome();
        Store.setNum(a, "tab", 0); a.renderList();
        for (View v : Ui.all(a.getWindow().getDecorView())) if (v instanceof android.widget.LinearLayout && v.hasOnClickListeners()
                && "Library".contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) {
            Ui.tap(v);
            assertEquals(1, Store.num(a, "tab", 0));
            return;
        }
        throw new AssertionError("no library pill");
    }

    @Test public void topCountsAreTheActiveCountdownsAndTheBooks() {
        long today = java.time.LocalDate.now().toEpochDay();
        Cd c = new Cd(); c.id = 1; c.label = "A"; c.emoji = "x"; c.target = today + 30; c.start = today - 5;
        Cd p = new Cd(); p.id = 2; p.label = "B"; p.emoji = "x"; p.target = today - 10; p.start = today - 40;
        Store.save(a, java.util.Arrays.asList(c, p));
        assertEquals(1, a.activeCountdowns());
        assertEquals(0, Learn.books(a));
    }

    static void dump(View v, int d) {
        if (d > 5) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d; i++) sb.append("  ");
        System.out.println("DUMP " + sb + v.getClass().getSimpleName() + " " + v.getLeft() + "," + v.getTop() + " " + v.getWidth() + "x" + v.getHeight());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) dump(((ViewGroup) v).getChildAt(i), d + 1);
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
        String[][] d = {{"AI engineer interview", "💼", "47", "120", "0"}, {"IELTS exam", "🎓", "63", "150", "1"}, {"Finish Deep Work", "📖", "21", "45", "2"}, {"First job offer", "🎯", "180", "365", "4"}};
        for (int i = 0; i < d.length; i++) {
            Cd c = new Cd(); c.id = i + 1; c.label = d[i][0]; c.emoji = d[i][1]; c.target = today + Long.parseLong(d[i][2]);
            c.start = today + Long.parseLong(d[i][2]) - Long.parseLong(d[i][3]); c.color = Integer.parseInt(d[i][4]); cds.add(c);
        }
        Store.save(a, cds);
        Plan p = new Plan(); p.id = 1; p.name = "Become an AI engineer"; p.emoji = "📚"; p.start = today - 20; p.deadline = today + 40; p.color = 0;
        Learn.savePlans(a, java.util.Collections.singletonList(p));
        java.util.List<Item> its = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) { Item it = new Item(); it.id = i + 1; it.planId = 1; it.title = new String[]{"Deep Work","Atomic Habits","AI Engineering","Mastery","Essentialism"}[i]; it.mins = 360; it.done = i < 3; it.doneAt = System.currentTimeMillis() - i * 26L * 3600 * 1000; its.add(it); }
        Learn.saveItems(a, its);
        for (int i = 0; i < 4; i++) {
            Store.setNum(a, "tab", i);
            a.renderList();
            shot(a, "tab" + i);
        }
        Plan ep = new Plan(); ep.id = 2; ep.name = "test"; ep.start = today; ep.deadline = today + 30; ep.color = 1;
        java.util.List<Plan> pl = new java.util.ArrayList<>(Learn.plans(a)); pl.add(ep); Learn.savePlans(a, pl);
        a.learn.showPlan(2); shot(a, "plan_empty");
        a.showSettings(); shot(a, "settings");
        a.showEditor(Store.load(a).get(0), false); shot(a, "editor");
        a.showTemplates(); shot(a, "templates"); a.showAdd(1, false); shot(a, "add_library");
        a.showStudio();
        View dv = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
        dv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.AT_MOST));
        dv.layout(0, 0, dv.getMeasuredWidth(), dv.getMeasuredHeight());
        if (System.getenv("SHOTS") != null) {
            Bitmap sb = Bitmap.createBitmap(dv.getMeasuredWidth(), dv.getMeasuredHeight(), Bitmap.Config.ARGB_8888);
            dv.draw(new Canvas(sb));
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(System.getenv("SHOTS") + "/studio.png")) { sb.compress(Bitmap.CompressFormat.PNG, 100, o); }
            Bitmap ib = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888);
            Canvas ic = new Canvas(ib);
            ic.drawColor(0xFFF55313);
            android.graphics.drawable.Drawable fg = a.getDrawable(R.drawable.ic_launcher_fg);
            fg.setBounds(0, 0, 432, 432); fg.draw(ic);
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(System.getenv("SHOTS") + "/icon.png")) { ib.compress(Bitmap.CompressFormat.PNG, 100, o); }
        }
    }
}
