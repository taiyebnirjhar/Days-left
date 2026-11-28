package com.taiyeb.daysleft;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Text -> phonemes for the Piper voice, with espeak-ng (libdaysespeak.so, see tools/espeak). The speech data (about 2 MB) ships in the APK's
 * assets and is copied to the app's files on first use.
 */
final class Espeak {
    private static boolean inited, failed;

    static native boolean nInit(String dataDir, String voice);

    static native int[][] nPhonemize(String text, String voice);

    static synchronized boolean init(Context c) {
        if (inited) return true;
        if (failed) return false;
        try {
            System.loadLibrary("daysespeak");
            File root = new File(c.getFilesDir(), "espeak");
            File data = new File(root, "espeak-ng-data");
            File stamp = new File(root, "stamp");
            int ver = BuildConfigVersion.DATA;
            if (!data.isDirectory() || !stamp.exists() || !readStamp(stamp).equals(String.valueOf(ver))) {
                deleteTree(data);
                copyAssets(c.getAssets(), "espeak-ng-data", new File(root, "espeak-ng-data"));
                try (FileOutputStream o = new FileOutputStream(stamp)) { o.write(String.valueOf(ver).getBytes()); }
            }
            inited = nInit(root.getPath(), "en-us");
            if (!inited) failed = true;
            Dbg.i("Voice", "espeak " + (inited ? "ready" : "could not start"));
        } catch (Throwable e) {
            failed = true;
            Dbg.e("Voice", "espeak failed", e);
        }
        return inited;
    }

    /** One int[] per sentence: the codepoints of its IPA phonemes. Empty on failure. */
    static int[][] phonemize(String text, String voice) {
        try { int[][] r = nPhonemize(text, voice); return r == null ? new int[0][] : r; } catch (Throwable e) { Dbg.e("Voice", "phonemize failed", e); return new int[0][]; }
    }

    private static String readStamp(File f) { try { return new String(java.nio.file.Files.readAllBytes(f.toPath())); } catch (Exception e) { return ""; } }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    private static void copyAssets(AssetManager am, String path, File dest) throws Exception {
        String[] kids = am.list(path);
        if (kids != null && kids.length > 0) {
            dest.mkdirs();
            for (String k : kids) copyAssets(am, path + "/" + k, new File(dest, k));
        } else {
            dest.getParentFile().mkdirs();
            try (InputStream in = am.open(path); FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            }
        }
    }

    /** Bump when the data in assets changes. */
    static final class BuildConfigVersion { static final int DATA = 1; }
}
