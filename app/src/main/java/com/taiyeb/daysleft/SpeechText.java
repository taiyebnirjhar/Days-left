package com.taiyeb.daysleft;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the voice is given: the printed sentence, cleaned of things espeak would SPELL OUT ("3:1" -> "three colon one", "key:value" ->
 * "key colon value", a web address letter by letter, "and/or" -> "and slash or", the (c) sign twice) or read badly (bullets, runs of
 * asterisks, a colon with a space in front of it, an ellipsis that glues two words together).
 */
final class SpeechText {
    private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?://|ftp://)?((?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)+)(?:[/?#][^\\s]*)?");
    private static final Pattern RATIO = Pattern.compile("(\\d+):(\\d+)");
    private static final Pattern SYMBOLS = Pattern.compile("[©®™•◦▪▫·►▶■□◆◇●○‣⁃]");
    private static final Pattern ARROW = Pattern.compile("\\s*(?:->|=>|→|⇒)\\s*");

    static String clean(String s) {
        if (s == null || s.isEmpty()) return "";
        s = s.replace(' ', ' ').replace("­", "");
        // web addresses: say the site, not the path and the punctuation (only things that look like a domain: 'e.g.' and '3.5' do not match)
        Matcher u = URL.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (u.find()) {
            String host = u.group(1);
            boolean real = host.matches("(?i).*\\.(com|org|net|io|co|ai|dev|app|edu|gov|info|me|uk|us|ly|so|tv|xyz|in|de|fr)$") || u.group(0).toLowerCase().startsWith("http") || host.toLowerCase().startsWith("www.");
            u.appendReplacement(sb, Matcher.quoteReplacement(real ? host : u.group(0)));
        }
        u.appendTail(sb);
        s = sb.toString();
        s = SYMBOLS.matcher(s).replaceAll(" ");
        s = s.replaceAll("\\*+", " ");
        s = ARROW.matcher(s).replaceAll(", ");
        // "10:30" is a time, "3:1" a ratio ("3 to 1"), "key:value" a pause
        Matcher r = RATIO.matcher(s);
        sb = new StringBuffer();
        while (r.find()) {
            int a = Integer.parseInt(r.group(1).length() > 4 ? "99" : r.group(1));
            boolean time = r.group(2).length() == 2 && Integer.parseInt(r.group(2)) <= 59 && a <= 24;
            r.appendReplacement(sb, time ? r.group(0) : r.group(1) + " to " + r.group(2));
        }
        r.appendTail(sb);
        s = sb.toString();
        s = s.replaceAll("(?<=[\\p{L}\\d]):(?=[\\p{L}])", ": ").replaceAll("(?<=\\p{L}):(?=\\d)", ": ");
        s = s.replaceAll("(?i)\\band/or\\b", "and or").replaceAll("(?<=\\p{L}\\p{L})/(?=\\p{L}\\p{L})", " or ");   // and/or, he/she
        s = s.replaceAll("\\s*[\u2014\u2015]+\\s*|\\s+[\u2013-]\\s+|(?<=\\p{L})\\u2013(?=\\p{L})", ", ");   // a dash is a breath: 'forever\u2014and' -> 'forever, and'
        s = s.replaceAll(",\\s*,+", ",").replaceAll("([.!?])\\s*,", "$1");
        s = s.replaceAll("\\s+([:;,.!?])", "$1");                                  // 'Note : text' -> 'Note: text'
        s = s.replaceAll("(?<=\\p{L})(?:\\.{3,}|…)$", ".").replaceAll("\\.{3,}|…", ", "); // a trailing ellipsis ends the sentence, an inner one is a pause
        s = s.replaceAll("[ \\t]{2,}", " ").trim();
        s = s.replaceAll("[,;:]+$", ".");                                          // never end on a comma/colon: it is the sentence end
        return s;
    }
}
