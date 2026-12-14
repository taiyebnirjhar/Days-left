package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Pictures in journal entries: copied (and shrunk) into the app's own folder, so they stay even if the original is deleted. */
final class JournalImages {
    private JournalImages() {}

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "journal");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File file(Context c, String name) { return new File(dir(c), name); }

    /** Copies the picked picture (longest side <= 1600 px, JPEG) and returns its file name, or null. */
    static String save(Context c, Uri u) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= 1600) s *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, d); }
            if (b == null) return null;
            String name = "img_" + System.currentTimeMillis() + ".jpg";
            try (FileOutputStream out = new FileOutputStream(file(c, name))) { b.compress(Bitmap.CompressFormat.JPEG, 85, out); }
            b.recycle();
            return name;
        } catch (Exception e) { return null; }
    }

    /** A small version for lists (longest side about px). */
    static Bitmap thumb(Context c, String name, int px) {
        try {
            File f = file(c, name);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getPath(), d);
        } catch (Exception e) { return null; }
    }

    static void delete(Context c, String name) { try { file(c, name).delete(); } catch (Exception ignored) {} }
}
