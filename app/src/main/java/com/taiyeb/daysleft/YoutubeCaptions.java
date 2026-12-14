package com.taiyeb.daysleft;

import java.util.*;
import java.util.regex.*;

/** Pure parts of the YouTube transcript: the video id of a link, picking a caption track, reading caption files into lines. */
final class YoutubeCaptions {
    private YoutubeCaptions() {}

    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    /** The 11-character video id of a YouTube link (watch, youtu.be, shorts, embed, live, music.youtube), else null. */
    static String idOf(String url) {
        if (url == null) return null;
        String u = url.trim();
        if (u.isEmpty()) return null;
        if (!u.matches("(?i)^[a-z]+://.*")) u = "https://" + u;
        java.net.URI uri;
        try { uri = java.net.URI.create(u); } catch (Exception e) { return null; }
        String h = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "").replaceFirst("^m\\.", "");
        String path = uri.getPath() == null ? "" : uri.getPath();
        String id = null;
        if (h.equals("youtu.be")) id = path.length() > 1 ? path.substring(1).split("/")[0] : null;
        else if (h.equals("youtube.com") || h.equals("music.youtube.com") || h.equals("youtube-nocookie.com")) {
            if (path.equals("/watch")) { String q = uri.getRawQuery(); if (q != null) for (String kv : q.split("&")) if (kv.startsWith("v=")) id = kv.substring(2); }
            else { Matcher m = Pattern.compile("^/(shorts|embed|live|v)/([^/?]+)").matcher(path); if (m.find()) id = m.group(2); }
        }
        return id != null && ID.matcher(id).matches() ? id : null;
    }

    /** Which caption track to read from the player response: a person-made English one, else automatic English, else the first. Returns its baseUrl, or null. */
    static String pickTrack(Object playerResponse) {
        List<Object> tracks = MiniJson.arr(MiniJson.at(playerResponse, "captions", "playerCaptionsTracklistRenderer", "captionTracks"));
        if (tracks == null || tracks.isEmpty()) return null;
        String best = null; int bestScore = -1;
        for (Object t : tracks) {
            String url = MiniJson.str(MiniJson.at(t, "baseUrl"));
            if (url.isEmpty()) continue;
            String lang = MiniJson.str(MiniJson.at(t, "languageCode")).toLowerCase(Locale.ROOT);
            boolean asr = "asr".equals(MiniJson.str(MiniJson.at(t, "kind")));
            int score = (lang.startsWith("en") ? 2 : 0) * 2 + (asr ? 0 : 1);
            if (score > bestScore) { bestScore = score; best = url; }
        }
        return best;
    }

    /** Adds fmt=json3 to a caption url. */
    static String json3Url(String base) {
        String u = base.replaceAll("[&?]fmt=[^&]*", "");
        return u + (u.contains("?") ? "&" : "?") + "fmt=json3";
    }

    static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replaceAll("&#(\\d+);", "").replace("\u00a0", " ");
    }

    /** Caption file (json3 or one of the two XML forms) -> sentence-sized lines. Empty list if it is not a caption file. */
    static List<Transcript.Line> parse(String body) {
        List<double[]> rawT = new ArrayList<>();
        List<String> rawS = new ArrayList<>();
        if (body == null) return new ArrayList<>();
        String b = body.trim();
        if (b.startsWith("{")) {
            List<Object> ev = MiniJson.arr(MiniJson.at(MiniJson.parse(b), "events"));
            if (ev != null) for (Object e : ev) {
                List<Object> segs = MiniJson.arr(MiniJson.at(e, "segs"));
                if (segs == null) continue;
                StringBuilder t = new StringBuilder();
                for (Object sg : segs) t.append(MiniJson.str(MiniJson.at(sg, "utf8")));
                double s = MiniJson.num(MiniJson.at(e, "tStartMs")) / 1000.0, d = MiniJson.num(MiniJson.at(e, "dDurationMs")) / 1000.0;
                rawT.add(new double[]{s, s + Math.max(d, 0.5)});
                rawS.add(t.toString());
            }
        } else {
            Matcher m = Pattern.compile("<text[^>]*?start=\"([\\d.]+)\"(?:[^>]*?dur=\"([\\d.]+)\")?[^>]*>(.*?)</text>", Pattern.DOTALL).matcher(b);
            while (m.find()) {
                double s = Double.parseDouble(m.group(1)), d = m.group(2) == null ? 2 : Double.parseDouble(m.group(2));
                rawT.add(new double[]{s, s + d}); rawS.add(m.group(3));
            }
            if (rawT.isEmpty()) {
                Matcher p = Pattern.compile("<p[^>]*?t=\"(\\d+)\"(?:[^>]*?d=\"(\\d+)\")?[^>]*>(.*?)</p>", Pattern.DOTALL).matcher(b);
                while (p.find()) {
                    double s = Double.parseDouble(p.group(1)) / 1000.0, d = p.group(2) == null ? 2 : Double.parseDouble(p.group(2)) / 1000.0;
                    rawT.add(new double[]{s, s + d}); rawS.add(p.group(3).replaceAll("<[^>]+>", ""));
                }
            }
        }
        // clean, trim overlaps (automatic captions roll: each event overlaps the next)
        List<Transcript.Line> clean = new ArrayList<>();
        for (int i = 0; i < rawT.size(); i++) {
            String t = unescape(rawS.get(i).replaceAll("<[^>]+>", "")).replace('\n', ' ').replaceAll("\\s+", " ").trim();
            if (t.isEmpty() || Transcript.junk(t)) continue;
            clean.add(new Transcript.Line(rawT.get(i)[0], rawT.get(i)[1], t));
        }
        clean.sort((x, y) -> Double.compare(x.s, y.s));
        List<Transcript.Line> trimmed = new ArrayList<>();
        for (int i = 0; i < clean.size(); i++) {
            Transcript.Line l = clean.get(i);
            double e = l.e;
            if (i + 1 < clean.size()) e = Math.min(e, clean.get(i + 1).s);
            if (e <= l.s) e = l.s + 0.3;
            trimmed.add(new Transcript.Line(l.s, e, l.t));
        }
        // group small captions into readable sentences: a stop, or ~12 s, or ~200 characters
        List<Transcript.Line> out = new ArrayList<>();
        double gs = 0, ge = 0; StringBuilder g = new StringBuilder();
        for (Transcript.Line l : trimmed) {
            if (g.length() == 0) { gs = l.s; g.append(l.t); } else g.append(' ').append(l.t);
            ge = l.e;
            boolean stop = l.t.matches(".*[.?!][\"')]*$");
            if (stop || ge - gs >= 12 || g.length() >= 200) { out.add(new Transcript.Line(gs, ge, g.toString())); g.setLength(0); }
        }
        if (g.length() > 0) out.add(new Transcript.Line(gs, ge, g.toString()));
        return out;
    }
}
