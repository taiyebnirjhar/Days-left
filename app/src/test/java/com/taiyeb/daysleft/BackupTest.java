package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;

@RunWith(RobolectricTestRunner.class)
public class BackupTest {
    @Test public void aBackupBringsBackSettingsAndPicturesAndLeavesThisInstallAlone() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Store.sp(c).edit().putString("journal", "[{\"id\":1}]").putInt("hRoll", 3).putBoolean("nudge", false)
                .putBoolean("syncFull_5", true).putBoolean("notifAsked", true).apply();
        File dir = new File(c.getFilesDir(), "journal"); dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, "img_1.jpg"))) { o.write(new byte[]{1, 2, 3}); }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Backup.write(c, out);

        // a different state on the "new phone"
        Store.sp(c).edit().clear().putString("journal", "[]").putInt("hRoll", 0).putBoolean("notifAsked", false).apply();
        new File(dir, "img_1.jpg").delete();

        int[] n = Backup.restore(c, new ByteArrayInputStream(out.toByteArray()));
        assertTrue(n[0] >= 3 && n[1] == 1);
        assertEquals("[{\"id\":1}]", Store.sp(c).getString("journal", ""));
        assertEquals(3, Store.sp(c).getInt("hRoll", -1));
        assertFalse(Store.sp(c).getBoolean("nudge", true));
        assertFalse("sync results are not carried over", Store.sp(c).contains("syncFull_5"));
        assertFalse("this install's own flags stay as they were", Store.sp(c).getBoolean("notifAsked", false));
        assertEquals(3, new File(dir, "img_1.jpg").length());
    }

    @Test public void aFileThatIsNotABackupChangesNothing() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Store.sp(c).edit().putInt("hRoll", 4).apply();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(out)) { z.putNextEntry(new java.util.zip.ZipEntry("x.txt")); z.write(1); z.closeEntry(); }
        try { Backup.restore(c, new ByteArrayInputStream(out.toByteArray())); fail("should refuse"); } catch (Exception expected) {}
        try { Backup.restore(c, new ByteArrayInputStream("not a zip".getBytes())); fail("should refuse"); } catch (Exception expected) {}
        assertEquals(4, Store.sp(c).getInt("hRoll", -1));
    }

    @Test public void aBackupCannotWriteOutsideOurFolders() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(out)) {
            z.putNextEntry(new java.util.zip.ZipEntry("backup.json")); z.write("{\"mark\":\"lockin-backup\"}".getBytes()); z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("prefs.json")); z.write("{}".getBytes()); z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("files/journal/../evil.txt")); z.write(9); z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("files/other/x.txt")); z.write(9); z.closeEntry();
        }
        int[] n = Backup.restore(c, new ByteArrayInputStream(out.toByteArray()));
        assertEquals(0, n[1]);
        assertFalse(new File(c.getFilesDir(), "evil.txt").exists());
        assertFalse(new File(c.getFilesDir(), "other/x.txt").exists());
    }
}
