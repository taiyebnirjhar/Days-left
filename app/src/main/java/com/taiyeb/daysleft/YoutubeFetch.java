package com.taiyeb.daysleft;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Gets the captions of a YouTube video. NOT an official API: it asks YouTube's own player endpoint the way the Android app does and, if that
 * fails, reads the watch page. YouTube changes these things now and then; everything that depends on them is in this file, and a failure shows
 * the reader a plain message (the video still plays). Blocking: call from a background thread.
 */
final class YoutubeFetch {
    private YoutubeFetch() {}

    static final class Result {
        List<Transcript.Line> lines;
        double length;
        String title = "";
        String error = "";
    }

    private static String http(String url, String post, String ua) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        if (post != null) {
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) { o.write(post.getBytes(StandardCharsets.UTF_8)); }
        }
        int code = c.getResponseCode();
        if (code >= 400) throw new Exception("HTTP " + code);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }

    private static final String ANDROID_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip";
    private static final String WEB_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36";

    static Result fetch(String id) {
        Result r = new Result();
        Object player = null;
        String why = "";
        try {
            String body = "{\"context\":{\"client\":{\"clientName\":\"ANDROID\",\"clientVersion\":\"20.10.38\",\"androidSdkVersion\":34,\"hl\":\"en\"}},\"videoId\":\"" + id + "\"}";
            player = MiniJson.parse(http("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", body, ANDROID_UA));
        } catch (Exception e) { why = "player: " + e.getMessage(); }
        String track = YoutubeCaptions.pickTrack(player);
        if (track == null) {
            try {
                String page = http("https://www.youtube.com/watch?v=" + id + "&hl=en", null, WEB_UA);
                Object p2 = MiniJson.after(page, "ytInitialPlayerResponse = ");
                if (p2 != null) { player = p2; track = YoutubeCaptions.pickTrack(p2); }
            } catch (Exception e) { why += " page: " + e.getMessage(); }
        }
        Object len = MiniJson.at(player, "videoDetails", "lengthSeconds");
        try { r.length = len instanceof String ? Double.parseDouble((String) len) : MiniJson.num(len); } catch (NumberFormatException e) { r.length = 0; }
        r.title = MiniJson.str(MiniJson.at(player, "videoDetails", "title"));
        if (track == null) {
            r.error = player == null ? "Couldn't reach YouTube. Check the internet." : "This video has no transcript to read (captions are off for it).";
            Dbg.w("Youtube", "no caption track for " + id + " " + why);
            return r;
        }
        try {
            List<Transcript.Line> ls = YoutubeCaptions.parse(http(YoutubeCaptions.json3Url(track), null, WEB_UA));
            if (ls.isEmpty()) ls = YoutubeCaptions.parse(http(track, null, WEB_UA));
            if (ls.isEmpty()) { r.error = "YouTube did not give the transcript of this video."; Dbg.w("Youtube", "empty caption file for " + id); }
            r.lines = ls;
        } catch (Exception e) {
            r.error = "Couldn't download the transcript. Check the internet and reopen.";
            Dbg.w("Youtube", "caption download failed: " + e);
        }
        return r;
    }
}
