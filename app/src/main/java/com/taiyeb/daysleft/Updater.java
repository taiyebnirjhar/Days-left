package com.taiyeb.daysleft;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * In-app update: asks GitHub Releases for the newest APK, downloads it and hands it to the system
 * installer (one confirm tap). The new APK must be signed with the same key as the installed one.
 */
public class Updater {
    static final String REPO = "taiyebnirjhar/Days-left";
    static final String ACTION = "com.taiyeb.daysleft.UPDATE_STATUS";

    /** What the latest release looks like. */
    static class Info {
        String version, url, notes;
        long size;
    }

    interface Cb<T> { void done(T value, String error); }
    interface Progress { void at(long done, long total); }

    /** The update that is downloading in the background (DownloadService job 'update:<version>'); the Settings row polls these. */
    static volatile Info pending;
    static volatile boolean dlRunning;
    static volatile int dlPct = -1;
    static volatile String dlError = "";

    /**
     * Blocking; DownloadService runs it. Downloads the APK into the app cache, resumable (Range) so a pause or a lost connection continues where it
     * stopped, then hands it to the system installer. Throws Exception("cancelled") when `cancel[0]` is set.
     */
    static void fetch(Context c, Info n, boolean[] cancel) throws Exception {
        Context app = c.getApplicationContext();
        File dir = new File(app.getCacheDir(), "update");
        dir.mkdirs();
        File f = new File(dir, "DaysLeft-" + n.version + ".apk");
        File tmp = new File(f.getPath() + ".part");
        if (app.getCacheDir().getUsableSpace() < n.size * 2 + 20L * 1024 * 1024) throw new java.io.IOException("not enough free space");
        Exception last = null;
        boolean ok = f.exists() && n.size > 0 && f.length() == n.size;
        for (int attempt = 1; attempt <= 6 && !ok; attempt++) {
            if (cancel[0]) throw new Exception("cancelled");
            try {
                long have = tmp.exists() ? tmp.length() : 0;
                HttpURLConnection h = open(n.url);
                if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
                int code = h.getResponseCode();
                if (code == 416) { tmp.delete(); continue; }
                if (code != 200 && code != 206) throw new java.io.IOException("Download answered " + code);
                boolean resumed = code == 206;
                if (!resumed) have = 0;
                long total = n.size > 0 ? n.size : have + Math.max(0, h.getContentLengthLong());
                try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp, resumed)) {
                    byte[] b = new byte[64 * 1024];
                    long got = have;
                    for (int k; (k = in.read(b)) > 0; ) {
                        if (cancel[0]) throw new Exception("cancelled");
                        out.write(b, 0, k);
                        got += k;
                        if (total > 0) dlPct = (int) Math.min(100, got * 100 / total);
                    }
                }
                if (n.size > 0 && tmp.length() != n.size) { tmp.delete(); throw new java.io.IOException("Download incomplete"); }
                f.delete();
                if (!tmp.renameTo(f)) throw new Exception("could not save the file");
                ok = true;
            } catch (java.io.IOException e) {
                last = e;
                try { Thread.sleep(Math.min(8000, 1000L * attempt)); } catch (InterruptedException ie) { throw new Exception("cancelled"); }
            }
        }
        if (!ok) throw last != null ? last : new Exception("Download failed");
        commit(app, f);
        Dbg.i("Update", "handed " + f.getName() + " to the installer");
    }

    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** Picks the newest release from the GitHub "latest release" JSON. Null if it has no APK. */
    static Info parse(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        JSONArray assets = o.optJSONArray("assets");
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (a.optString("name").toLowerCase().endsWith(".apk")) {
                Info n = new Info();
                n.version = o.optString("tag_name").replaceFirst("^[vV]", "");
                n.url = a.optString("browser_download_url");
                n.size = a.optLong("size");
                n.notes = o.optString("body", "");
                return n;
            }
        }
        return null;
    }

    static String installedVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    /**
     * Result: Info if a newer version exists, null value (and no error) if up to date.
     * Uses the public "latest release" web redirect (github.com/.../releases/latest -> .../tag/vX.Y): unlike the
     * api.github.com endpoint it has no 60-requests-per-hour limit per network address. The API is only a fallback.
     */
    private static final java.util.List<Cb<Info>> waiting = new java.util.ArrayList<>();
    private static long lastDone;
    private static Info lastInfo;
    private static String lastErr;

    /** One check at a time: taps while one runs share its answer, and an answer under 15 s old is reused (no request storm). */
    static void check(Context c, Cb<Info> cb) {
        synchronized (waiting) {
            if (lastDone != 0 && lastErr == null && System.currentTimeMillis() - lastDone < 15000) {
                Info r = lastInfo;
                UI.post(() -> cb.done(r, null));
                return;
            }
            waiting.add(cb);
            if (waiting.size() > 1) return;
        }
        new Thread(() -> {
            Info res = null;
            String err = null;
            try {
                String tag = latestTagFromRedirect();
                if (tag != null) {
                    if (Version.compare(tag, installedVersion(c)) > 0) {
                        Info n = new Info();
                        n.version = tag.replaceFirst("^[vV]", "");
                        n.url = "https://github.com/" + REPO + "/releases/download/" + tag + "/DaysLeft-" + tag + ".apk";
                        n.notes = "";
                        res = n;
                    }
                } else {
                    HttpURLConnection h = open("https://api.github.com/repos/" + REPO + "/releases/latest");
                    h.setRequestProperty("Accept", "application/vnd.github+json");
                    int code = h.getResponseCode();
                    if (code == 404) err = "No release published yet";
                    else if (code == 403 || code == 429) err = "GitHub is limiting requests right now. Try again in a few minutes";
                    else if (code != 200) err = "GitHub answered " + code;
                    else {
                        Info n = parse(read(h.getInputStream()));
                        if (n == null) err = "The latest release has no APK";
                        else if (Version.compare(n.version, installedVersion(c)) > 0) res = n;
                    }
                }
            } catch (Exception e) {
                err = "Couldn't reach GitHub: " + e.getMessage();
                Dbg.e("Update", "check failed", e);
            }
            Info r = res; String er = err;
            java.util.List<Cb<Info>> all;
            synchronized (waiting) {
                all = new java.util.ArrayList<>(waiting);
                waiting.clear();
                lastInfo = r; lastErr = er; lastDone = System.currentTimeMillis();
            }
            UI.post(() -> { for (Cb<Info> w : all) w.done(r, er); });
        }, "update-check").start();
    }

    /** The tag of the newest release, from the redirect of the "latest" page; null if that didn't work. */
    private static String latestTagFromRedirect() {
        try {
            HttpURLConnection h = open("https://github.com/" + REPO + "/releases/latest");
            h.setInstanceFollowRedirects(false);
            int code = h.getResponseCode();
            String loc = h.getHeaderField("Location");
            Dbg.i("Update", "latest page answered " + code + (loc == null ? "" : ", " + loc));
            if (code / 100 != 3 || loc == null) return null;
            int i = loc.lastIndexOf("/tag/");
            return i < 0 ? null : java.net.URLDecoder.decode(loc.substring(i + 5), "UTF-8");
        } catch (Exception e) {
            Dbg.w("Update", "redirect check failed: " + e);
            return null;
        }
    }

    /** Downloads the APK into the app cache, then asks the system installer to install it. */
    static void install(Context c, Info n, Progress p, Cb<Boolean> cb) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            String err = null;
            try {
                File dir = new File(app.getCacheDir(), "update");
                dir.mkdirs();
                File f = new File(dir, "DaysLeft-" + n.version + ".apk");
                HttpURLConnection h = open(n.url);
                if (h.getResponseCode() != 200) throw new Exception("Download answered " + h.getResponseCode());
                long total = h.getContentLengthLong() > 0 ? h.getContentLengthLong() : n.size, got = 0, last = 0;
                try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                    byte[] b = new byte[64 * 1024];
                    for (int k; (k = in.read(b)) > 0; ) {
                        out.write(b, 0, k);
                        got += k;
                        long now = System.currentTimeMillis();
                        if (p != null && now - last > 150) { last = now; long g = got; UI.post(() -> p.at(g, total)); }
                    }
                }
                if (total > 0 && got != total) throw new Exception("Download incomplete (" + got + " of " + total + ")");
                commit(app, f);
                Dbg.i("Update", "handed " + f.getName() + " (" + got + " B) to the installer");
            } catch (Exception e) {
                err = e.getMessage() == null ? e.toString() : e.getMessage();
                Dbg.e("Update", "install failed", e);
            }
            String er = err;
            UI.post(() -> cb.done(er == null, er));
        }, "update-install").start();
    }

    private static void commit(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("base.apk", 0, apk.length())) {
                byte[] b = new byte[64 * 1024];
                for (int k; (k = in.read(b)) > 0; ) out.write(b, 0, k);
                s.fsync(out);
            }
            Intent i = new Intent(c, Receiver.class).setAction(ACTION);   // explicit component: the manifest receiver has no intent filter
            PendingIntent pend = PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            s.commit(pend.getIntentSender());
        }
    }

    /** Receives the installer's status: shows the confirm screen, or logs why it failed. */
    public static class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                Dbg.i("Update", "installer asks the user to confirm" + (confirm == null ? " (no intent!)" : ""));
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { c.startActivity(confirm); } catch (Exception ignored) {}
                    try {   // from the background Android may not open the screen by itself: a tap on this notification does
                        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
                        nm.createNotificationChannel(new android.app.NotificationChannel("update", "App update", android.app.NotificationManager.IMPORTANCE_DEFAULT));
                        nm.notify(7302, new android.app.Notification.Builder(c, "update").setColor(Ds.ORANGE).setSmallIcon(R.drawable.ic_fg).setContentTitle("Days Left update is ready")
                                .setContentText("Tap to install").setAutoCancel(true)
                                .setContentIntent(PendingIntent.getActivity(c, 7, confirm, PendingIntent.FLAG_IMMUTABLE)).build());
                    } catch (Exception ignored) {}
                }
            } else if (st == PackageInstaller.STATUS_SUCCESS) {
                Dbg.i("Update", "installed");
            } else {
                Dbg.w("Update", "installer status " + st + ": " + msg);
                android.widget.Toast.makeText(c, "Update failed: " + msg, android.widget.Toast.LENGTH_LONG).show();
            }
        }
    }

    /** Deletes old downloaded APKs. */
    static void cleanup(Context c) {
        File[] fs = new File(c.getCacheDir(), "update").listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", "DaysLeft-updater");
        h.setRequestProperty("Cache-Control", "no-cache");
        return h;
    }

    private static String read(InputStream in) throws Exception {
        try (InputStream i = in) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int k; (k = i.read(b)) > 0; ) o.write(b, 0, k);
            return o.toString("UTF-8");
        }
    }
}
