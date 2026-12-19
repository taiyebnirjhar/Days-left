package com.taiyeb.daysleft;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * One file with everything the user made: countdowns, habits, journal (with pictures), plans, settings.
 * NOT inside: the PDFs and audio files themselves (the phone's own files, re-attach them after a restore),
 * sync results, downloaded voices and models (they are fetched or made again).
 */
final class Backup {
    private Backup() {}

    static final String MARK = "lockin-backup";
    static final String[] FOLDERS = {"journal", "epub"};

    /** Settings that describe THIS install or are rebuilt, so they are not carried to another phone. */
    static boolean skip(String k) {
        return k.equals("crash") || k.equals("jLock") || k.equals("lastBook") || k.equals("notifAsked") || k.equals("exactAsked") || k.equals("remInit")
                || k.startsWith("remFired_") || k.startsWith("syncFull_") || k.startsWith("syncPct_") || k.startsWith("syncSettled_") || k.startsWith("syncPaused_") || k.startsWith("syncWant_") || k.startsWith("syncMismatch_")
                || k.equals("nvLoading") || k.equals("nvCrashed") || k.equals("nvSlow")
                || k.equals("benchStage") || k.startsWith("bench") || k.startsWith("upd") || k.startsWith("toldBg_") || k.equals("journal_damaged");
    }

    static JSONObject prefsJson(Context c) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : Store.sp(c).getAll().entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (skip(k) || v == null) continue;
            JSONObject j = new JSONObject();
            if (v instanceof Boolean) j.put("t", "b").put("v", v);
            else if (v instanceof Integer) j.put("t", "i").put("v", v);
            else if (v instanceof Long) j.put("t", "l").put("v", v);
            else if (v instanceof Float) j.put("t", "f").put("v", (double) (Float) v);
            else if (v instanceof String) j.put("t", "s").put("v", v);
            else if (v instanceof Set) { JSONArray a = new JSONArray(); for (Object x : (Set<?>) v) a.put(String.valueOf(x)); j.put("t", "set").put("v", a); }
            else continue;
            o.put(k, j);
        }
        return o;
    }

    /** Writes the backup; returns how many settings entries and files went in. */
    static int[] write(Context c, OutputStream out) throws Exception {
        ZipOutputStream z = new ZipOutputStream(out);
        JSONObject p = prefsJson(c);
        JSONObject head = new JSONObject().put("mark", MARK).put("version", 1).put("saved", System.currentTimeMillis());
        put(z, "backup.json", head.toString().getBytes("UTF-8"));
        put(z, "prefs.json", p.toString().getBytes("UTF-8"));
        int files = 0;
        for (String f : FOLDERS) {
            File[] l = new File(c.getFilesDir(), f).listFiles();
            if (l == null) continue;
            for (File x : l) {
                if (!x.isFile()) continue;
                z.putNextEntry(new ZipEntry("files/" + f + "/" + x.getName()));
                try (InputStream in = new FileInputStream(x)) { copy(in, z); }
                z.closeEntry();
                files++;
            }
        }
        z.finish();
        z.flush();
        return new int[]{p.length(), files};
    }

    /** Replaces the app's data with the backup. Throws (and changes nothing) when the file is not one of ours. */
    static int[] restore(Context c, InputStream in) throws Exception {
        JSONObject prefs = null;
        boolean marked = false;
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<File> temps = new java.util.ArrayList<>();
        File tmpDir = new File(c.getCacheDir(), "restore");
        deleteAll(tmpDir);
        tmpDir.mkdirs();
        try (ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            int k = 0;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName();
                if (n.equals("backup.json") || n.equals("prefs.json")) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    copy(z, b, 8 << 20);   // the two small entries are read whole, with a size cap
                    if (n.equals("backup.json")) { JSONObject h = new JSONObject(b.toString("UTF-8")); marked = h.optString("mark").equals(MARK) && h.optInt("version", 1) <= 1; }
                    else prefs = new JSONObject(b.toString("UTF-8"));
                } else if (n.startsWith("files/") && !e.isDirectory()) {
                    String[] parts = n.split("/");
                    if (parts.length != 3 || !isFolder(parts[1]) || parts[2].isEmpty() || parts[2].equals(".") || parts[2].contains("..") || parts[2].contains("\\") || parts[2].indexOf('\0') >= 0) continue;
                    File t = new File(tmpDir, (k++) + ".part");
                    try (FileOutputStream o = new FileOutputStream(t)) { copy(z, o, Long.MAX_VALUE); }   // one file at a time on disk, never the whole backup in memory
                    names.add(n); temps.add(t);
                }
            }
        }
        if (!marked || prefs == null) { deleteAll(tmpDir); throw new Exception("This is not a Lockin backup file, or it is from a newer version of the app"); }
        SharedPreferences.Editor ed = Store.sp(c).edit();
        // keep what belongs to this install; replace everything else
        for (String k : Store.sp(c).getAll().keySet()) if (!skip(k)) ed.remove(k);
        java.util.Iterator<String> it = prefs.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject j = prefs.getJSONObject(k);
            String t = j.getString("t");
            switch (t) {
                case "b": ed.putBoolean(k, j.getBoolean("v")); break;
                case "i": ed.putInt(k, j.getInt("v")); break;
                case "l": ed.putLong(k, j.getLong("v")); break;
                case "f": ed.putFloat(k, (float) j.getDouble("v")); break;
                case "s": ed.putString(k, j.getString("v")); break;
                case "set": { java.util.HashSet<String> s = new java.util.HashSet<>(); JSONArray a = j.getJSONArray("v"); for (int i = 0; i < a.length(); i++) s.add(a.getString(i)); ed.putStringSet(k, s); break; }
                default: break;
            }
        }
        if (!ed.commit()) { deleteAll(tmpDir); throw new Exception("could not save the settings"); }   // settings first; only then the files move into place
        int files = 0;
        for (int i = 0; i < names.size(); i++) {
            String[] parts = names.get(i).split("/");
            try {
                File dir = new File(c.getFilesDir(), parts[1]);
                dir.mkdirs();
                File dest = new File(dir, parts[2]);
                if (!dest.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) continue;
                if (dest.exists()) dest.delete();
                if (temps.get(i).renameTo(dest) || copyFile(temps.get(i), dest)) files++;
            } catch (Exception skipOne) { /* one bad file must not undo the rest */ }
        }
        deleteAll(tmpDir);
        return new int[]{prefs.length(), files};
    }

    private static boolean isFolder(String f) { for (String x : FOLDERS) if (x.equals(f)) return true; return false; }

    private static void put(ZipOutputStream z, String name, byte[] data) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(data);
        z.closeEntry();
    }

    private static void copy(InputStream in, OutputStream out) throws Exception { copy(in, out, Long.MAX_VALUE); }

    private static void copy(InputStream in, OutputStream out, long max) throws Exception {
        byte[] buf = new byte[16384];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) throw new Exception("the file is too large to be a backup");
            out.write(buf, 0, n);
        }
    }

    private static boolean copyFile(File from, File to) {
        try (InputStream in = new FileInputStream(from); FileOutputStream o = new FileOutputStream(to)) { copy(in, o); return true; } catch (Exception e) { return false; }
    }

    private static void deleteAll(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File x : l) deleteAll(x);
        f.delete();
    }
}
