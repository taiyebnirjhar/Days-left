package com.taiyeb.daysleft;

import java.util.*;

/** Host check: YouTube link ids, caption track choice, caption files (json3, XML) -> lines, the tiny JSON reader. */
public class YoutubeCheck {
    static int fails;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }

    public static void main(String[] a) {
        String id = "sVcwVQRHIc8";
        ok(id.equals(YoutubeCaptions.idOf("https://www.youtube.com/watch?v=sVcwVQRHIc8")), "watch");
        ok(id.equals(YoutubeCaptions.idOf("https://www.youtube.com/watch?feature=share&v=sVcwVQRHIc8&t=30")), "watch with other params");
        ok(id.equals(YoutubeCaptions.idOf("https://youtu.be/sVcwVQRHIc8?si=abc")), "youtu.be");
        ok(id.equals(YoutubeCaptions.idOf("youtube.com/shorts/sVcwVQRHIc8")), "shorts without scheme");
        ok(id.equals(YoutubeCaptions.idOf("https://m.youtube.com/watch?v=sVcwVQRHIc8")), "mobile");
        ok(id.equals(YoutubeCaptions.idOf("https://www.youtube.com/embed/sVcwVQRHIc8")), "embed");
        ok(id.equals(YoutubeCaptions.idOf("https://www.youtube.com/live/sVcwVQRHIc8?feature=share")), "live");
        ok(YoutubeCaptions.idOf("https://example.com/watch?v=sVcwVQRHIc8") == null, "other site");
        ok(YoutubeCaptions.idOf("https://www.youtube.com/playlist?list=PL123") == null, "playlist");
        ok(YoutubeCaptions.idOf("https://www.youtube.com/watch?v=short") == null, "bad id");
        ok(YoutubeCaptions.idOf("") == null && YoutubeCaptions.idOf(null) == null, "empty");
        // JSON reader
        Object j = MiniJson.parse("{\"a\":[1,2.5,{\"b\":\"x\\\"y\\u0041\\n\"}],\"c\":true,\"d\":null}");
        ok(MiniJson.num(MiniJson.at(j, "a", 1)) == 2.5 && MiniJson.str(MiniJson.at(j, "a", 2, "b")).equals("x\"yA\n"), "json values");
        ok(MiniJson.parse("{broken") == null, "broken json is null");
        Object pg = MiniJson.after("var ytInitialPlayerResponse = {\"x\":\"}{\",\"y\":[1]};var z=1;", "ytInitialPlayerResponse = ");
        ok(MiniJson.at(pg, "y", 0) != null, "json inside a page, braces inside strings");
        // track choice
        String pr = "{\"captions\":{\"playerCaptionsTracklistRenderer\":{\"captionTracks\":["
                + "{\"baseUrl\":\"https://x/fr\",\"languageCode\":\"fr\"},"
                + "{\"baseUrl\":\"https://x/en-asr\",\"languageCode\":\"en\",\"kind\":\"asr\"},"
                + "{\"baseUrl\":\"https://x/en\",\"languageCode\":\"en\"}]}}}";
        ok("https://x/en".equals(YoutubeCaptions.pickTrack(MiniJson.parse(pr))), "a person-made English track wins");
        ok(YoutubeCaptions.pickTrack(MiniJson.parse("{\"captions\":{}}")) == null, "no tracks");
        ok(YoutubeCaptions.pickTrack(null) == null, "null response");
        ok(YoutubeCaptions.json3Url("https://x/api?v=1&fmt=srv3&lang=en").equals("https://x/api?v=1&lang=en&fmt=json3"), "json3 url: " + YoutubeCaptions.json3Url("https://x/api?v=1&fmt=srv3&lang=en"));
        // json3 with rolling automatic captions
        String j3 = "{\"events\":[{\"tStartMs\":0,\"dDurationMs\":4000,\"segs\":[{\"utf8\":\"in this course lance martin will\"}]},"
                + "{\"tStartMs\":2000,\"dDurationMs\":4000,\"segs\":[{\"utf8\":\"teach you how to\"},{\"utf8\":\" implement rag.\"}]},"
                + "{\"tStartMs\":6000,\"dDurationMs\":300,\"segs\":[{\"utf8\":\"\\n\"}]},"
                + "{\"tStartMs\":6500,\"dDurationMs\":3000,\"segs\":[{\"utf8\":\"[Music]\"}]},"
                + "{\"tStartMs\":9000,\"dDurationMs\":3000,\"segs\":[{\"utf8\":\"Lance is a software engineer &amp; teacher\"}]}]}";
        List<Transcript.Line> ls = YoutubeCaptions.parse(j3);
        ok(ls.size() == 2, "two sentences: " + ls.size());
        ok(ls.get(0).t.equals("in this course lance martin will teach you how to implement rag.") && ls.get(0).s == 0, "first sentence: " + ls.get(0).t);
        ok(ls.get(0).e <= 6.0 + 1e-9, "overlap trimmed: " + ls.get(0).e);
        ok(ls.get(1).t.equals("Lance is a software engineer & teacher") && ls.get(1).s == 9.0, "entities, music tag dropped: " + ls.get(1).t);
        // old XML and srv3 XML
        List<Transcript.Line> x1 = YoutubeCaptions.parse("<?xml version=\"1.0\"?><transcript><text start=\"1.5\" dur=\"2\">Hello &amp;amp; welcome.</text><text start=\"4\" dur=\"2\">Next line</text></transcript>");
        ok(x1.size() == 2 && x1.get(0).s == 1.5 && x1.get(0).t.startsWith("Hello"), "xml text: " + x1.size());
        List<Transcript.Line> x2 = YoutubeCaptions.parse("<timedtext format=\"3\"><body><p t=\"1000\" d=\"2000\">One <s>two</s> three.</p></body></timedtext>");
        ok(x2.size() == 1 && x2.get(0).t.equals("One two three.") && x2.get(0).s == 1.0, "srv3: " + (x2.isEmpty() ? "none" : x2.get(0).t));
        ok(YoutubeCaptions.parse("<html>blocked</html>").isEmpty() && YoutubeCaptions.parse("").isEmpty() && YoutubeCaptions.parse(null).isEmpty(), "not captions");
        // a long run with no full stop is still cut into readable pieces
        StringBuilder big = new StringBuilder("{\"events\":[");
        for (int i = 0; i < 60; i++) big.append(i > 0 ? "," : "").append("{\"tStartMs\":").append(i * 3000).append(",\"dDurationMs\":3000,\"segs\":[{\"utf8\":\"word word word\"}]}");
        big.append("]}");
        List<Transcript.Line> bl = YoutubeCaptions.parse(big.toString());
        ok(bl.size() >= 12 && bl.size() <= 20, "long run cut into pieces: " + bl.size());
        Transcript t = Transcript.ofCaptions(ls, 120);
        ok(t.indexAt(10) == 1 && t.next(10, 120, true) == -1, "captions make a complete transcript");
        System.out.println(fails == 0 ? "YoutubeCheck OK" : "YoutubeCheck FAILED " + fails);
        if (fails > 0) System.exit(1);
    }
}
