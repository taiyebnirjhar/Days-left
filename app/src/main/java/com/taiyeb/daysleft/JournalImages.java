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
            int rot = 0;
            try (InputStream in = c.getContentResolver().openInputStream(u)) {
                int o2 = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                rot = o2 == 6 ? 90 : o2 == 3 ? 180 : o2 == 8 ? 270 : 0;
            } catch (Exception ignored) {}
            if (rot != 0) {
                android.graphics.Matrix m = new android.graphics.Matrix(); m.postRotate(rot);
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != b) { b.recycle(); b = r; }
            }
            String name = "img_" + System.currentTimeMillis() + ".jpg";
            try (FileOutputStream out = new FileOutputStream(file(c, name))) { b.compress(Bitmap.CompressFormat.JPEG, 85, out); }
            b.recycle();
            return name;
        } catch (Exception e) { return null; }
    }

    /** A small version for lists (longest side about px). */
    private static final android.util.LruCache<String, Bitmap> CACHE = new android.util.LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    static Bitmap thumb(Context c, String name, int px) {
        String key = name + "@" + px;
        Bitmap hit = CACHE.get(key);
        if (hit != null && !hit.isRecycled()) return hit;
        Bitmap b = thumbRaw(c, name, px);
        if (b != null) CACHE.put(key, b);
        return b;
    }

    private static Bitmap thumbRaw(Context c, String name, int px) {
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
