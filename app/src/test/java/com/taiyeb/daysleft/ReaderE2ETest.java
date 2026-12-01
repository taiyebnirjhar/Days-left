package com.taiyeb.daysleft;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.io.File;

/** The reader: what can be checked without a PDF renderer. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ReaderE2ETest {
    // Opening a real PDF needs PdfRenderer, which Robolectric's stand-in cannot do on this Java version (NoSuchMethodError in FileDescriptor):
    // the reader's page, marker and controls are checked on the phone.

    @Test public void theReaderClosesCleanlyWithoutABook() {
        Context app = RuntimeEnvironment.getApplication();
        Intent i = new Intent(app, ReaderActivity.class).putExtra("id", 12345);
        ActivityController<ReaderActivity> c = Robolectric.buildActivity(ReaderActivity.class, i).create();
        assertTrue(c.get().isFinishing());
    }
}
