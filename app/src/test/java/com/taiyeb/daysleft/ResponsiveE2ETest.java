package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The whole app at small, normal, large and tablet widths, and with a big system font: nothing runs off the screen, the bar fits. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ResponsiveE2ETest {
    static final String[] SIZES = {"w320dp-h568dp-xhdpi", "w360dp-h740dp-xxhdpi", "w393dp-h851dp-xxhdpi", "w412dp-h915dp-xxhdpi", "w600dp-h960dp-xhdpi", "w840dp-h1200dp-xhdpi"};

    MainActivity open(String q, float fontScale) {
        RuntimeEnvironment.setQualifiers(q);
        RuntimeEnvironment.setFontScale(fontScale);
        Store.setFlag(RuntimeEnvironment.getApplication(), "toured", true);
        return Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    static void layout(View v, int w, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
    }

    /** Views whose right edge is past the screen, ignoring what sits inside a horizontal scroller (it scrolls on purpose). */
    static void overflow(View v, int w, String where, List<String> bad, boolean inH) {
        int[] loc = new int[2];
        v.getLocationInWindow(loc);
        if (!inH && v.getVisibility() == View.VISIBLE && v.getWidth() > 0 && (loc[0] + v.getWidth() > w + 2 || loc[0] < -2))
            bad.add(where + ": " + v.getClass().getSimpleName() + " " + v.getContentDescription() + " x=" + loc[0] + " w=" + v.getWidth() + " screen=" + w);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            boolean h = inH || v instanceof HorizontalScrollView;
            for (int i = 0; i < g.getChildCount(); i++) overflow(g.getChildAt(i), w, where, bad, h);
        }
    }

    void check(MainActivity a, String q, float fs, List<String> bad) {
        float d = a.getResources().getDisplayMetrics().density;
        int w = a.getResources().getDisplayMetrics().widthPixels, h = a.getResources().getDisplayMetrics().heightPixels;
        String tag = q + " font " + fs;
        View root = a.getWindow().getDecorView();
        Item it = new Item(); it.id = 1; it.title = "A very long book title that goes on and on, to see how a card copes with it"; it.pdf = "content://x";
        Learn.saveItems(a, java.util.Collections.singletonList(it));
        for (int i = 0; i < 3; i++) {
            Entry e = new Entry(); e.title = "An entry with a rather long title that has to be cut somewhere " + i; e.body = "☐ first thing to do today\n☑ second thing that is done already\nand some more text to fill the card";
            e.quote = "A quote from a book that is long enough to wrap onto several lines on a small phone screen."; e.labels.add("Reading"); e.labels.add("a-longer-label"); e.labels.add("third"); e.book = 1; e.page = 3;
            Journal.put(a, e);
        }
        a.journal.mode = 1;   // the calendar view
        for (int t = 0; t < 5; t++) {
            Store.setNum(a, "tab", t);
            a.renderList();
            layout(root, w, h);
            overflow(root, w, tag + " tab " + t, bad, false);
            // the bar: inside the screen with a margin, with all seven buttons
            View nav = a.navBar;
            if (nav.getWidth() > w - 2 * 8 * d) bad.add(tag + " tab " + t + ": the bar is " + nav.getWidth() + " of " + w);
            assertEquals(7, ((ViewGroup) nav).getChildCount());
            for (int i = 0; i < 7; i++) assertTrue(tag + ": button " + i + " is at least 30 dp", ((ViewGroup) nav).getChildAt(i).getWidth() >= 30 * d - 1);
        }
        // habits: the list with every kind, the page, the editor
        for (String n : new String[]{"Five daily prayers", "10,000 steps", "Quit smoking", "Morning routine"}) {
            a.habits.startTemplate(n);
            Ui.tap(root, "Create habit");
        }
        Store.setNum(a, "tab", 0); Store.setNum(a, "goalsView", 1); a.showHome();
        layout(root, w, h); overflow(root, w, tag + " habits", bad, false);
        a.habits.showPage(Habits.all(a).get(0).id);
        layout(root, w, h); overflow(root, w, tag + " habit page", bad, false);
        a.habits.startTemplate("Custom");
        layout(root, w, h); overflow(root, w, tag + " habit editor", bad, false);
        a.showHome();
        Store.setNum(a, "goalsView", 0);
        // sheets and screens
        a.showSettings(); layout(root, w, h); overflow(root, w, tag + " settings", bad, false);
        a.showHome();
        a.journal.newEntry("☐ a long line of text that has to wrap around instead of running over the edge of this small screen, with more words", null);
        layout(root, w, h); overflow(root, w, tag + " editor", bad, false);
        a.journal.close();
        Store.setNum(a, "tab", 4); a.renderList();
        a.showAdd(2, false);
        View dlg = Ui.dialogRoot();
        layout(dlg, w, h); overflow(dlg, w, tag + " add sheet", bad, false);
    }

    @Test public void everyScreenFitsEverySize() {
        List<String> bad = new ArrayList<>();
        for (String q : SIZES) {
            MainActivity a = open(q, 1f);
            check(a, q, 1f, bad);
        }
        assertTrue(bad.toString().replace(", ", "\n"), bad.isEmpty());
    }

    @Test public void aBigSystemFontStillFits() {
        List<String> bad = new ArrayList<>();
        for (String q : new String[]{SIZES[0], SIZES[1], SIZES[3]}) {
            MainActivity a = open(q, 1.3f);
            check(a, q, 1.3f, bad);
        }
        RuntimeEnvironment.setFontScale(1f);
        assertTrue(bad.toString().replace(", ", "\n"), bad.isEmpty());
    }

    @Test public void theBarShrinksOnSmallScreensAndStopsGrowingOnBigOnes() {
        int small = open(SIZES[0], 1f).navItemDp();
        int mid = open(SIZES[1], 1f).navItemDp();
        int big = open(SIZES[5], 1f).navItemDp();
        assertTrue("small " + small, small < 46 && small >= 34);
        assertTrue("mid " + mid, mid >= small && mid <= 46);
        assertEquals(46, big);
        assertEquals(46, open(SIZES[3], 1f).navItemDp());
    }
}
