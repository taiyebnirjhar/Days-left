package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Reminder plumbing: missed reminders, lock-screen privacy, the notification permission flag. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class RemindersTest {
    private Entry entry(Context c, long at) {
        Entry e = new Entry();
        e.title = "Call mum";
        e.remindAt = at;
        Journal.put(c, e);
        return Journal.get(c, e.id);
    }

    private int shown(Context c) { return c.getSystemService(NotificationManager.class).getActiveNotifications().length; }

    @Test public void aReminderThatCameDueWhileThePhoneWasOffShowsOnceAfterBoot() {
        Context c = RuntimeEnvironment.getApplication();
        Store.setFlag(c, "remInit", true);
        entry(c, System.currentTimeMillis() - 3600_000L);
        Reminders.syncAll(c, true);
        assertEquals(1, shown(c));
        c.getSystemService(NotificationManager.class).cancelAll();
        Reminders.syncAll(c, true);
        assertEquals("not shown twice", 0, shown(c));
    }

    @Test public void remindersThatWentOffBeforeThisVersionAreNotShownAgain() {
        Context c = RuntimeEnvironment.getApplication();
        entry(c, System.currentTimeMillis() - 3600_000L);
        Reminders.syncAll(c, true);
        assertEquals(0, shown(c));
    }

    @Test public void aClockChangeNeverShowsMissedReminders() {
        Context c = RuntimeEnvironment.getApplication();
        entry(c, System.currentTimeMillis() - 3600_000L);
        Store.setFlag(c, "remInit", true);
        Reminders.syncAll(c, false);
        assertEquals(0, shown(c));
    }

    @Test public void withTheJournalLockOnTheLockScreenShowsNothingOfTheEntry() {
        Context c = RuntimeEnvironment.getApplication();
        Store.setFlag(c, "jLock", true);
        Entry e = entry(c, System.currentTimeMillis() - 1000);
        Reminders.post(c, e);
        Notification n = c.getSystemService(NotificationManager.class).getActiveNotifications()[0].getNotification();
        assertEquals(Notification.VISIBILITY_SECRET, n.visibility);
        assertNotNull(n.publicVersion);
        assertFalse(String.valueOf(n.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)).contains("Call mum"));
    }

    @Test public void habitAndJournalTimesAreTwelveHour() {
        assertEquals("12:00 AM", Habit.clock(0));
        assertEquals("12:30 PM", Habit.clock(12 * 60 + 30));
        assertEquals("7:00 PM", Habit.clock(19 * 60));
    }
}
