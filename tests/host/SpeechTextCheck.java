package com.taiyeb.daysleft;

public class SpeechTextCheck {
    static int bad = 0;
    static void eq(String in, String want) {
        String got = SpeechText.clean(in);
        boolean ok = got.equals(want);
        System.out.println((ok ? "ok   " : "FAIL ") + "'" + in + "' -> '" + got + "'" + (ok ? "" : "  (wanted '" + want + "')"));
        if (!ok) bad++;
    }
    public static void main(String[] a) {
        eq("The ratio is 3:1 today.", "The ratio is 3 to 1 today.");
        eq("At 10:30 we meet.", "At 10:30 we meet.");
        eq("John 3:16 says so.", "John 3:16 says so.");
        eq("Use key:value pairs.", "Use key: value pairs.");
        eq("Note : this is odd.", "Note: this is odd.");
        eq("Visit https://nodi.com/about for more.", "Visit nodi.com for more.");
        eq("Visit www.example.org/x?y=1 now.", "Visit www.example.org now.");
        eq("e.g. this, i.e. that, 3.5 times.", "for example, this, that is, that, 3.5 times.");
        eq("Use and/or here, he/she goes.", "Use and or here, he or she goes.");
        eq("• First point *here*.", "First point here.");
        eq("Copyright © 2024 Name™.", "Copyright 2024 Name.");
        eq("Well... maybe so.", "Well, maybe so.");
        eq("He left...", "He left.");
        eq("Go → next step.", "Go, next step.");
        eq("Chapter 2: The Start", "Chapter 2: The Start");
        eq("Steps:", "Steps.");
        eq("24/7 support and 50% off.", "24/7 support and 50% off.");
        eq("Forever\u2014and forever.", "Forever, and forever.");
        eq("It was late \u2014 very late.", "It was late, very late.");
        eq("Pages 3\u20135 and a well-known fact.", "Pages 3 to 5 and a well-known fact.");
        eq("He said\u2014 \"No.\"", "He said, \"No.\"");
        eq("It was trained on code (Rozi\u00e8re et al., 2024) and text.", "It was trained on code and text.");
        eq("Prior work (Smith, 2020; Lee and Kim, 2021) agrees.", "Prior work agrees.");
        eq("See the survey [12] and [3\u20135].", "See the survey and.");
        eq("Apple (founded in 1976) grew.", "Apple (founded in 1976) grew.");
        eq("Figure 2-7 shows it.", "Figure 2 7 shows it.");
        eq("About 2\u20133 billion pages.", "About 2 to 3 billion pages.");
        eq("Fruit, nuts, etc.", "Fruit, nuts, et cetera.");
        eq("NOTE This book uses terms.", "NOTE, This book uses terms.");
        java.util.Map<String, Integer> v = new java.util.HashMap<>();
        v.put("product", 5); v.put("description", 3); v.put("code", 4); v.put("based", 4); v.put("self", 3); v.put("control", 3); v.put("process", 4);
        boolean[] got = {SpeechText.brokenWord(v, "prod-", "uct"), SpeechText.brokenWord(v, "descrip-", "tion"), SpeechText.brokenWord(v, "code-", "based"), SpeechText.brokenWord(v, "self-", "control"), SpeechText.brokenWord(v, "pro-", "cess")};
        boolean[] want = {true, true, false, false, true};
        for (int i = 0; i < got.length; i++) { System.out.println((got[i] == want[i] ? "ok   " : "FAIL ") + "broken word #" + i); if (got[i] != want[i]) bad++; }
        System.out.println(bad == 0 ? "SPEECH TEXT CHECKS PASSED" : "SPEECH TEXT CHECKS FAILED");
        if (bad != 0) System.exit(1);
    }
}
