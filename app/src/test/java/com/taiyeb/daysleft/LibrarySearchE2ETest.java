package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.view.View;
import android.widget.EditText;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Library search: type to filter, filter chips, books inside plans are found too, the normal layout comes back when cleared. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w393dp-h851dp-xxhdpi")
public class LibrarySearchE2ETest {
    MainActivity a;

    @Before public void setUp() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        long today = java.time.LocalDate.now().toEpochDay();
        Plan p = new Plan(); p.id = 1; p.name = "Summer reading"; p.start = today; p.deadline = today + 40;
        Learn.savePlans(a, java.util.Collections.singletonList(p));
        List<Item> l = new ArrayList<>();
        String[] t = {"Deep Work", "Atomic Habits", "Essentialism", "A podcast about sleep"};
        for (int i = 0; i < 4; i++) {
            Item it = new Item(); it.id = i + 1; it.title = t[i]; it.added = 100 + i;
            if (i < 3) { it.pdf = "content://x/" + i; it.pdfName = t[i] + ".pdf"; } else { it.type = 2; it.url = "https://example.com/sleep"; }
            if (i == 1) it.done = true;
            if (i == 2) it.planId = 1;
            l.add(it);
        }
        Learn.saveItems(a, l);
        Store.setNum(a, "tab", 1); a.renderList();
    }

    View root() { return a.getWindow().getDecorView(); }

    EditText search() {
        for (View v : Ui.all(root())) if (v instanceof EditText && "Search your library".contentEquals(((EditText) v).getHint())) return (EditText) v;
        throw new AssertionError("no search field");
    }

    @Test public void typingFiltersAcrossPlansAndTheInbox() {
        assertTrue(Ui.has(root(), "SAVED FOR LATER"));
        search().setText("work");
        assertTrue(Ui.has(root(), "Deep Work"));
        assertFalse(Ui.has(root(), "Essentialism"));
        assertTrue(Ui.has(root(), "1 result"));
        search().setText("summer");          // the plan's name finds the book that sits inside the plan
        assertTrue(Ui.has(root(), "Essentialism"));
        search().setText("zzz");
        assertTrue(Ui.texts(root()).toString().contains("Nothing matches"));
        search().setText("");
        assertTrue("the normal library is back", Ui.has(root(), "SAVED FOR LATER"));
    }

    @Test public void filterChipsNarrowTheList() {
        Ui.tap(Ui.text(root(), "Finished"));
        assertTrue(Ui.has(root(), "Atomic Habits"));
        assertFalse(Ui.has(root(), "Deep Work"));
        Ui.tap(Ui.text(root(), "Saved"));
        assertTrue(Ui.has(root(), "A podcast about sleep"));
        assertFalse(Ui.has(root(), "Deep Work"));
        Ui.tap(Ui.text(root(), "All"));
        assertTrue(Ui.has(root(), "SAVED FOR LATER"));
    }

    @Test public void aFilterAndTextWorkTogether() {
        Ui.tap(Ui.text(root(), "Reading"));
        search().setText("e");
        assertTrue(Ui.has(root(), "Deep Work") && Ui.has(root(), "Essentialism"));
        assertFalse("finished books are not 'reading'", Ui.has(root(), "Atomic Habits"));
    }

    @Test public void anEmptyLibraryHasNoSearchBox() {
        Learn.saveItems(a, new ArrayList<>());
        a.renderList();
        assertTrue(Ui.has(root(), "Your library is empty"));
        for (View v : Ui.all(root())) assertFalse(v instanceof EditText);
    }
}
