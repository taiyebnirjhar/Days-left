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
        assertEquals("the line being spoken at 7 s is underlined", "Today we build retrieval augmented generation.", ((TranscriptView.Marked) tv).marked());
        m.testPos = 14;
        m.tickTranscript();
        assertEquals("the underline moved on", "First, chunking.", ((TranscriptView.Marked) tv).marked());
        for (View v : Ui.all(m.getWindow().getDecorView())) if (v instanceof android.widget.EditText && "Find in the transcript".contentEquals(((android.widget.EditText) v).getHint())) ((android.widget.EditText) v).setText("welcome");
        m.findNext();
        assertEquals("found the first line", 0, m.lastFound);
        TranscribeService.live = null; TranscribeService.liveKey = "";
    }

    private Item youtubeItem() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        Item it = new Item(); it.id = 9; it.title = "Learn RAG"; it.type = 2; it.mins = 60;
        it.media.add(new Media("l", "https://youtu.be/sVcwVQRHIc8", ""));
        it.syncPrimary();
        Learn.upsert(app, it);
        Transcript t = Transcript.ofCaptions(YoutubeCaptions.parse("{\"events\":[{\"tStartMs\":0,\"dDurationMs\":5000,\"segs\":[{\"utf8\":\"Welcome to the course.\"}]},{\"tStartMs\":5000,\"dDurationMs\":6000,\"segs\":[{\"utf8\":\"Today we build retrieval augmented generation.\"}]}]}"), 60);
        TranscribeService.save(app, 9, "https://youtu.be/sVcwVQRHIc8", t);   // saved: no network is needed
        return it;
    }

    @Test public void aYoutubeOnlyTutorialOpensTheYoutubeScreenWithItsTranscript() {
        youtubeItem();
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        assertTrue(Learn.youtubeOnly(Learn.item(app, 9)) && Learn.hasMedia(Learn.item(app, 9)));
        // the media screen hands over to the YouTube screen
        Robolectric.buildActivity(MediaActivity.class, new Intent(app, MediaActivity.class).putExtra("id", 9)).setup();
        Intent next = org.robolectric.Shadows.shadowOf((android.app.Application) app).getNextStartedActivity();
        assertNotNull(next);
        assertEquals(YoutubeActivity.class.getName(), next.getComponent().getClassName());
        YoutubeActivity y = Robolectric.buildActivity(YoutubeActivity.class, new Intent(app, YoutubeActivity.class).putExtra("id", 9)).setup().get();
        y.testPos = 7;
        TextView tv = null;
        for (int i = 0; i < 3 && tv == null; i++) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
            for (View v : Ui.all(y.getWindow().getDecorView())) if (v instanceof TextView && ((TextView) v).getText().toString().startsWith("Welcome")) tv = (TextView) v;
        }
        assertNotNull("the transcript is on screen", tv);
        assertEquals("Today we build retrieval augmented generation.", ((TranscriptView.Marked) tv).marked());
        // a note and a bookmark know their moment and the link they belong to
        y.saveNote("Chunking is the key step", 62000, false);
        y.bookmark(7.5);
        java.util.List<Entry> all = Journal.all(app);
        assertEquals(2, all.size());
        for (Entry e : all) { assertEquals(9, e.book); assertEquals(1, e.media); }
        // the notes live in one slim bar (a count on its button) and a sheet, not in a long list under the transcript
        boolean bar = false;
        for (View v : Ui.all(y.getWindow().getDecorView())) if (v instanceof android.widget.EditText && "Write a note".contentEquals(((android.widget.EditText) v).getHint())) bar = true;
        assertTrue("the slim note bar is there", bar);
        assertTrue(Ui.has(y.getWindow().getDecorView(), "2"));
        assertFalse("no list of notes under the transcript", Ui.has(y.getWindow().getDecorView(), "Chunking is the key step"));
    }

    private static View byDesc(View root, String d) {
        for (View v : Ui.all(root)) if (v instanceof android.widget.ImageView && v.hasOnClickListeners() && d.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        return null;
    }

    @Test public void theLockIconShowsWhetherTheScreenIsLocked() {
        tutorial();
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        MediaActivity m = Robolectric.buildActivity(MediaActivity.class, new Intent(app, MediaActivity.class).putExtra("id", 4)).setup().get();
        View root = m.getWindow().getDecorView();
        View lock = byDesc(root, "Lock the screen");
        assertNotNull("an open padlock beside full screen", lock);
        assertNull(byDesc(root, "Unlock"));
        lock.performClick();
        assertNotNull("the same button now says it is locked", byDesc(root, "Unlock"));
        assertNull(byDesc(root, "Lock the screen"));
        byDesc(root, "Unlock").performClick();
        assertNotNull(byDesc(root, "Lock the screen"));
    }
}
