package com.taiyeb.daysleft;

import android.content.Intent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The podcast/tutorial player screen and the item sheet (SHOTS=dir); also proves the player screen opens. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MediaShotsTest {
    private static void shot(android.app.Activity a, String name) throws Exception {
        String dir = System.getenv("SHOTS");
        if (dir == null) return;
        android.view.View v = a.getWindow().getDecorView();
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(2340, android.view.View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1080, 2340);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(1080, 2340, android.graphics.Bitmap.Config.ARGB_8888);
        v.draw(new android.graphics.Canvas(b));
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(dir + "/" + name + ".png")) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
    }

    @Test public void screens() throws Exception {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        Item it = new Item(); it.id = 4; it.title = "Retrieval augmented generation"; it.type = 3; it.mins = 20;
        it.media.add(new Media("v", "content://v/1", "RAG intro.mp4"));
        it.media.add(new Media("v", "content://v/2", "Chunking strategies.mp4"));
        it.media.add(new Media("l", "https://www.youtube.com/watch?v=abc", ""));
        it.syncPrimary();
        Learn.upsert(app, it);
        Entry e = new Entry(); e.book = 4; e.audioMs = 125000; e.title = "Chunk size"; e.body = "Smaller chunks, better recall"; e.labels.add("Tutorial");
        Journal.put(app, e);
        MediaActivity m = Robolectric.buildActivity(MediaActivity.class, new Intent(app, MediaActivity.class).putExtra("id", 4)).setup().get();
        shot(m, "m_video");
        Item p = new Item(); p.id = 5; p.title = "Lex episode"; p.type = 2; p.mins = 45;
        p.media.add(new Media("a", "content://a/1", "ep1.mp3"));
        p.media.add(new Media("l", "https://example.com/ep", ""));
        p.syncPrimary();
        Learn.upsert(app, p);
        MediaActivity m2 = Robolectric.buildActivity(MediaActivity.class, new Intent(app, MediaActivity.class).putExtra("id", 5)).setup().get();
        shot(m2, "m_audio");
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.learn.itemSheet(it, false, () -> {}, false);
        shot(a, "m_sheet");
    }
}
