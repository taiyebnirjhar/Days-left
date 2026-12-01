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

    // '(Rozière et al., 2024)', '(Smith, 2020; Lee and Kim, 2021)': a narrator does not read the references out
    private static final String AUTH = "[A-Z][\\p{L}'’\\-]+(?: et al\\.?| (?:and|&) [A-Z][\\p{L}'’\\-]+)?";
    private static final Pattern CITE = Pattern.compile("\\s*\\((?:" + AUTH + ",? (?:19|20)\\d\\d[a-z]?)(?:;\\s*" + AUTH + ",? (?:19|20)\\d\\d[a-z]?)*\\)");
    private static final Pattern REFNUM = Pattern.compile("\\s*\\[\\d+(?:\\s*[,\\u2013-]\\s*\\d+)*\\]");
    private static final Pattern FIG = Pattern.compile("(?i)\\b(Figures?|Tables?|Chapters?|Examples?|Sections?|Equations?|Listings?)\\s+(\\d+)\\s*[-\\u2013]\\s*(\\d+)");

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
        s = s.replaceAll("^(NOTE|TIP|WARNING|CAUTION|IMPORTANT)\\s+(?=[A-Z])", "$1, ");   // a printed call-out box: 'NOTE This book...' '
        s = CITE.matcher(s).replaceAll("");
        s = REFNUM.matcher(s).replaceAll("");
        s = FIG.matcher(s).replaceAll("$1 $2 $3");                                           // 'Figure 2-7' -> 'Figure 2 7' (two, seven)
        s = s.replaceAll("(?<=\\d)\\s*\\u2013\\s*(?=\\d)", " to ");                          // '2–3 billion' -> '2 to 3 billion'
        s = s.replaceAll("\\be\\.g\\.,?", "for example,").replaceAll("\\bi\\.e\\.,?", "that is,").replaceAll("\\betc\\.(?=\\s*$|\\s+[A-Z\"“])", "et cetera.").replaceAll("\\betc\\.", "et cetera").replaceAll("\\bvs\\.", "versus").replaceAll("\\bcf\\.", "compare").replaceAll("\\bFig\\.", "Figure").replaceAll("\\bw/o\\b", "without");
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

    private static final String[] FRAG = {"tion", "sion", "ment", "ness", "ible", "able", "ity", "ture", "ings", "ing", "ically", "ally", "ence", "ance", "uct", "ular", "ous", "ive", "ics", "ical", "ated", "ation"};

    /** True when 'first-' + 'second' (a printed line broke the word) is really one word without the hyphen. */
    static boolean brokenWord(java.util.Map<String, Integer> vocab, String first, String second) {
        String a = first.substring(0, first.length() - 1).toLowerCase().replaceAll("[^a-z]", "");
        String b = second.toLowerCase().replaceAll("[^a-z]", "");
        if (a.length() < 2 || b.length() < 2) return false;
        Integer c = vocab.get(a + b);
        if (c != null && c >= 2) return true;
        // the pieces are no words of their own while the joined word is: pro- cess
        Integer ca = vocab.get(a);
        if (c != null && (ca == null || ca < 2)) return true;
        for (String f : FRAG) if (b.equals(f) || (b.startsWith(f) && b.length() <= f.length() + 2)) return ca == null || ca < 3;
        return false;
    }

}
