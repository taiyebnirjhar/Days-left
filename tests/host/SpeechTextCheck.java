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
        eq("e.g. this, i.e. that, 3.5 times.", "e.g. this, i.e. that, 3.5 times.");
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
        eq("Pages 3\u20135 and a well-known fact.", "Pages 3\u20135 and a well-known fact.");
        eq("He said\u2014 \"No.\"", "He said, \"No.\"");
        System.out.println(bad == 0 ? "SPEECH TEXT CHECKS PASSED" : "SPEECH TEXT CHECKS FAILED");
        if (bad != 0) System.exit(1);
    }
}
