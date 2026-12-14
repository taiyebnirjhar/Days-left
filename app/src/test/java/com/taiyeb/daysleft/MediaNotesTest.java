package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.content.Intent;
import android.view.View;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Notes, bookmarks, pins and the Continue row of podcasts and tutorials. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MediaNotesTest {
    private Item tutorial() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        Item it = new Item(); it.id = 4; it.title = "RAG"; it.type = 3; it.mins = 20;
        it.media.add(new Media("v", "content://v/1", "one.mp4"));
        it.media.add(new Media("v", "content://v/2", "two.mp4"));
        it.syncPrimary();
        Learn.upsert(app, it);
        return it;
    }

    @Test public void aQuickNoteAndABookmarkBelongToTheFileTheyWereTakenIn() {
        tutorial();
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        MediaActivity m = Robolectric.buildActivity(MediaActivity.class, new Intent(app, MediaActivity.class).putExtra("id", 4)).setup().get();
        m.saveQuickNote("Chunk size matters", 90000, false);
        m.saveQuickNote("", 125000, true);
        java.util.List<Entry> all = Journal.all(app);
        assertEquals(2, all.size());
        for (Entry e : all) { assertEquals(4, e.book); assertEquals(1, e.media); }
        Entry bm = all.get(0).labels.contains("Bookmark") ? all.get(0) : all.get(1);
        assertEquals("Bookmark at 2:05", bm.title);
        assertEquals(125000, bm.audioMs);
        // the entry's file number survives saving
        assertEquals(1, Entry.from(bm.toJsonSafe()).media);
    }

    @Test public void aPinnedOrStartedItemAppearsInContinue() {
        Item it = tutorial();
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Store.setNum(a, "tab", 2);
        a.showHome();
        assertFalse("nothing started, nothing pinned", Ui.has(a.root, "Continue"));
        it.pinned = true;
        it.media.get(0).pos = 754;
        Learn.upsert(app, it);
        a.showHome();
        assertTrue(Ui.texts(a.root).toString(), Ui.has(a.root, "CONTINUE") || Ui.has(a.root, "Continue"));
        assertTrue(Ui.has(a.root, "Continue from 12:34"));
        Item back = Learn.item(app, 4);
        assertTrue(back.pinned);
        assertEquals(754, back.media.get(0).pos);
    }

    @Test public void theTranscriptFollowsThePlayheadWithAnUnderlineAndFindsWords() {
        tutorial();
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        MediaActivity m = Robolectric.buildActivity(MediaActivity.class, new Intent(app, MediaActivity.class).putExtra("id", 4)).setup().get();
        Transcript t = new Transcript();
        t.addWindow(0, "0\t5\tWelcome to the course.\n5\t11\tToday we build retrieval augmented generation.\n12\t20\tFirst, chunking.");
        TranscribeService.live = t;
        TranscribeService.liveKey = "content://v/1";
        m.testPos = 7;
        m.tickTranscript();
        TextView tv = null;
        for (View v : Ui.all(m.getWindow().getDecorView())) if (v instanceof TextView && ((TextView) v).getText().toString().startsWith("Welcome")) tv = (TextView) v;
        assertNotNull("the transcript text is on screen", tv);
        assertTrue(tv.getText().toString().contains("retrieval augmented generation"));
        android.text.Spanned sp = (android.text.Spanned) tv.getText();
        android.text.style.UnderlineSpan[] u = sp.getSpans(0, sp.length(), android.text.style.UnderlineSpan.class);
        assertEquals(1, u.length);
        assertEquals("the line being spoken at 7 s is underlined", "Today we build retrieval augmented generation.", sp.subSequence(sp.getSpanStart(u[0]), sp.getSpanEnd(u[0])).toString());
        m.testPos = 14;
        m.tickTranscript();
        sp = (android.text.Spanned) tv.getText();
        u = sp.getSpans(0, sp.length(), android.text.style.UnderlineSpan.class);
        assertEquals("the underline moved on", "First, chunking.", sp.subSequence(sp.getSpanStart(u[0]), sp.getSpanEnd(u[0])).toString());
        for (View v : Ui.all(m.getWindow().getDecorView())) if (v instanceof android.widget.EditText && "Find in the transcript".contentEquals(((android.widget.EditText) v).getHint())) ((android.widget.EditText) v).setText("welcome");
        m.findNext();
        assertEquals("found the first line", 0, m.lastFound);
        TranscribeService.live = null; TranscribeService.liveKey = "";
    }
}
