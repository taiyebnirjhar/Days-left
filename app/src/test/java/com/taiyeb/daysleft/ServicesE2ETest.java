package com.taiyeb.daysleft;

import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Service;
import android.content.Context;
import android.content.Intent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

/** Every background service answers every kind of start request with startForeground() first: Android kills the app otherwise (it did once, v3.34). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ServicesE2ETest {
    Context app;

    @Before public void setUp() { app = RuntimeEnvironment.getApplication(); Store.setFlag(app, "toured", true); }

    private <T extends Service> void start(Class<T> cls, String action) {
        Intent i = new Intent(app, cls);
        if (action != null) i.setAction(action);
        ServiceController<T> c = Robolectric.buildService(cls, i).create();
        c.startCommand(0, 1);
        org.robolectric.shadows.ShadowService sh = shadowOf(c.get());
        // a service with nothing to do stops itself right after; startForeground() must still have happened first
        org.junit.Assert.assertTrue(cls.getSimpleName() + " (" + action + ") must call startForeground()", sh.getLastForegroundNotification() != null || sh.getLastForegroundNotificationId() != 0);
    }

    /** Two services that run together (reading aloud while a voice downloads) must not share a notification id: one would replace or remove the other's. */
    @Test public void foregroundServicesUseDifferentNotificationIds() throws Exception {
        java.util.Map<Integer, String> seen = new java.util.HashMap<>();
        for (String cls : new String[]{"DownloadService", "PlaybackService", "SyncService"}) {
            String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/com/taiyeb/daysleft/" + cls + ".java")));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:startForeground|notify)\\((\\d{4})").matcher(src);
            while (m.find()) {
                int id = Integer.parseInt(m.group(1));
                String other = seen.put(id, cls);
                org.junit.Assert.assertTrue("notification id " + id + " is used by " + other + " and " + cls, other == null || other.equals(cls));
            }
        }
    }

    @Test public void downloadServiceWithNothingToDo() { start(DownloadService.class, null); }
    @Test public void downloadServiceStopRequest() { start(DownloadService.class, "stop"); }
    @Test public void syncServiceStopRequest() { start(SyncService.class, "stop"); }
    @Test public void countdownServiceStarts() { start(CountdownService.class, null); }
    @Test public void playbackServiceSyncWithNoPlayer() { start(PlaybackService.class, "sync"); }
}
