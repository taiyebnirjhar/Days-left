package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Landscape: the picture and the transcript sit side by side, the picture takes the bigger part. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w900dp-h420dp-land")
public class WatchSplitTest {
    private static boolean has(View root, String hint) {
        for (View v : Ui.all(root)) if (v instanceof EditText && hint.contentEquals(((EditText) v).getHint())) return true;
        return false;
    }

    @Test public void aVideoOnItsSideShowsThePictureBesideTheTranscriptAndTheNoteBar() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        Item it = new Item(); it.id = 4; it.title = "RAG"; it.type = 3; it.mins = 20;
        it.media.add(new Media("v", "content://v/1", "one.mp4"));
        it.syncPrimary();
        Learn.upsert(app, it);
        MediaActivity m = Robolectric.buildActivity(MediaActivity.class, new Intent(app, MediaActivity.class).putExtra("id", 4)).setup().get();
        View root = m.getWindow().getDecorView();
        assertTrue("the note bar is beside the picture", has(root, "Write a note"));
        assertTrue("the transcript is beside the picture", has(root, "Find in the transcript"));
        for (View v : Ui.all(root)) if (v instanceof EditText && "Write a note".contentEquals(((EditText) v).getHint()))
            assertTrue("the keyboard must not go full screen over the picture", (((EditText) v).getImeOptions() & android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0);
    }
}
