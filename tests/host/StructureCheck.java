package com.taiyeb.daysleft;

import java.util.*;

/** Structure on a made-up page: a title, a byline, an indented paragraph, a paragraph after a gap, a running header and a page number. */
public class StructureCheck {
    static List<String> w = new ArrayList<>(); static List<float[]> bx = new ArrayList<>(); static List<Short> hf = new ArrayList<>(); static List<Byte> bt = new ArrayList<>();
    static void line(String text, float x0, float y, float size, boolean bold, int[] starts) {
        float x = x0, h = size / 800f;
        for (String t : text.split(" ")) {
            float wd = t.length() * size / 1500f;
            w.add(t); bx.add(new float[]{x, y - h, x + wd, y}); hf.add((short) (size * 2)); bt.add((byte) (bold ? 1 : 0)); x += wd + size / 3000f;
        }
    }
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) {
        int p0 = 0;
        for (int p = 0; p < 4; p++) {   // 4 pages, each with a running header and a page number
            line("Deep Work Notes", 0.3f, 0.05f, 9, false, null);
            if (p == 0) { line("The Last Question", 0.3f, 0.15f, 20, true, null); line("By Isaac Asimov", 0.4f, 0.20f, 12, false, null); }
            float y = 0.30f;
            String L = "this is a long line of body text that fills the width of the page and goes on and on for a while yes it does ok";
            line(L + " it ends here.", 0.12f, y, 12, false, null); y += 0.02f;
            line(L + " it ends here.", 0.12f, y, 12, false, null); y += 0.02f;
            line("a short last line.", 0.12f, y, 12, false, null); y += 0.02f;
            line("Indented start of a new paragraph " + L, 0.16f, y, 12, false, null); y += 0.02f;
            line(L + " it ends here.", 0.12f, y, 12, false, null); y += 0.02f;
            line("last one.", 0.12f, y, 12, false, null); y += 0.06f;   // a gap
            line("\u2022Keep the first item short" + (p == 0 ? "" : " " + "abcdefgh".substring(p, p + 1) + p), 0.14f, y, 12, false, null); y += 0.02f;
            line("and its second line" + (p == 0 ? "" : " " + "xyzwvu".substring(p, p + 1)), 0.16f, y, 12, false, null); y += 0.02f;
            line("\u2022Second item", 0.14f, y, 12, false, null); y += 0.02f;
            line("After the gap " + L, 0.12f, y, 12, false, null); y += 0.02f;
            line(L + " end.", 0.12f, y, 12, false, null);
            line(String.valueOf(p + 1), 0.5f, 0.95f, 9, false, null);
        }
        int n = w.size();
        // page starts: split by running header "Deep Work Notes" (first words of each page)
        List<Integer> ps = new ArrayList<>();
        for (int i = 0; i < n; i++) if (w.get(i).equals("Deep") && i + 2 < n && w.get(i + 1).equals("Work") && w.get(i + 2).equals("Notes")) ps.add(i);
        int[] pageStart = new int[ps.size() + 1];
        for (int i = 0; i < ps.size(); i++) pageStart[i] = ps.get(i);
        pageStart[ps.size()] = n;
        float[] box = new float[n * 4]; byte[] flag = new byte[n]; String[] tok = new String[n]; byte[] bits = new byte[n]; short[] half = new short[n]; String[] nw = new String[n];
        for (int i = 0; i < n; i++) { for (int k = 0; k < 4; k++) box[i * 4 + k] = bx.get(i)[k]; tok[i] = w.get(i); nw[i] = w.get(i).toLowerCase().replaceAll("[^a-z0-9]", ""); bits[i] = bt.get(i); half[i] = hf.get(i); if (tok[i].endsWith(".")) flag[i] = 1; }
        BookIndex bi = new BookIndex(nw, pageStart, box, flag);
        Structure.apply(bi, tok, bits, half);
        byte[] st = bi.struct;
        int title = w.indexOf("Question"), by = w.indexOf("Asimov");
        check((st[title] & Structure.BREAK) != 0 && (st[title] & Structure.HEAD) != 0, "title ends a unit (HEAD)");
        check((st[by] & Structure.BREAK) != 0, "byline ends a unit");
        check((st[0] & Structure.SKIP) != 0, "running header skipped");
        int cnt = 0; for (int i = 0; i < n; i++) if ((st[i] & Structure.SKIP) != 0) cnt++;
        check(cnt == 4 * 3 + 4, "skipped = 4 headers (3 words) + 4 page numbers, got " + cnt);
        int ind = w.indexOf("Indented");
        check((st[ind - 1] & Structure.PARA) != 0, "indent starts a new paragraph");
        int aft = w.indexOf("After");
        check((st[aft - 1] & Structure.PARA) != 0, "gap starts a new paragraph");
        // an unnumbered (bullet) list: every item is its own unit, a wrapped line does not break it, the list ends where the text returns to the margin
        int b1 = w.indexOf("short"), b1e = w.indexOf("second") + 1, b2x = w.indexOf("\u2022Second") + 1;
        check((st[b1] & Structure.BREAK) == 0, "no break inside a bullet item (before its wrapped line)");
        check((st[b1e] & Structure.BREAK) != 0 && (st[b1e] & Structure.BULLET) != 0, "a bullet item ends before the next bullet");
        check((st[b2x] & Structure.BREAK) != 0 && (st[b2x] & Structure.BULLET) != 0 && (st[b2x] & Structure.PARA) != 0, "the last bullet ends the list");
        // the long lines inside a paragraph must NOT break
        int mid = ind + 12; check((st[mid] & Structure.BREAK) == 0, "no break inside a paragraph");
        // a dialogue tag after a question is not a new sentence
        String[] t = {"\"Why?\"", "asked", "Bob.", "Next", "one."};
        String[] nw2 = {"why", "asked", "bob", "next", "one"};
        BookIndex b2 = new BookIndex(nw2, new int[]{0, 5}, new float[20], new byte[]{1, 0, 1, 0, 1});
        byte[] flags = b2.flag;
        flags[0] = 1;
        Structure.apply(b2, t, new byte[5], new short[]{24, 24, 24, 24, 24});
        check((b2.flag[0] & 1) == 0, "tag after a quoted question joins it");
        check((b2.flag[2] & 1) != 0, "capital after a full stop still ends the sentence");
        // what a narrator leaves out, and what must never be left out
        String[][] cases = {
            {"1", "\"THERE IS AS YET INSUFFICIENT DATA FOR A MEANINGFUL ANSWER.\""},
            {"1", "It said: THERE IS INSUFFICIENT DATA FOR A MEANINGFUL ANSWER."},
            {"1", "Thousands of public benchmarks have been introduced to evaluate seemingly endless capabilities, including code generation, code debugging, grade school math, and science."},
            {"1", "It\u2019s approximately between -2.5 and 1.0."},
            {"1", "Is it from 1 to 5 or 1 to 10?"},
            {"1", "In 2022 and 2023, this organization crawled approximately 2\u20133 billion web pages each month."},
            {"1", "For example, 1234.56789 is 1235.0 in FP16 (0.035% value change) but 1232.0 in BF16 (0.208% value change)."},
            {"1", "Other techniques include KV cache quantization (Hooper et al., 2024; Kang et al., 2024), adaptive KV cache compression (Ge et al., 2023), and pruning (Xu et al., 2024)."},
            {"0", "Guanaco 65B 41 GB 1022 1"},
            {"0", "GPT-3 (175B) 350 GB 18.87M 37.7 MB"},
            {"0", "@app.route('/model', methods=['POST']) def model_gateway(): data request.get_json()"},
            {"0", "<BOS>, I, love, street, food, <EOS>"},
            {"0", "PPL (P Q) 2H(P"},
            {"0", "English 1452 18.15% 45.88% 0.40"},
            {"0", "A achievement, 90\u201391 acquisition of things, 136\u201337 actions, and thoughts, 64 adults and music lessons, 125\u201326 and perception, 14 anger, 9"},
        };
        for (String[] c : cases) {
            String[] tk = c[1].split(" ");
            byte[] stt = new byte[tk.length];
            boolean np = Structure.nonProse(tk, stt, 0, tk.length - 1);
            check(np == c[0].equals("0"), (c[0].equals("1") ? "prose kept: " : "non-prose skipped: ") + c[1]);
        }
        // a wall of text with no stop is cut into breathable pieces; a normal sentence is not touched
        StringBuilder sbw = new StringBuilder();
        for (int i = 0; i < 130; i++) sbw.append(i % 17 == 16 ? "word," : "word").append(' ');
        sbw.append("end.");
        String[] tw = sbw.toString().trim().split(" ");
        String[] nww = new String[tw.length];
        for (int i = 0; i < tw.length; i++) nww[i] = tw[i].replaceAll("[^a-z]", "");
        byte[] f3 = new byte[tw.length]; f3[tw.length - 1] = 1;
        BookIndex b3 = new BookIndex(nww, new int[]{0, tw.length}, new float[tw.length * 4], f3);
        Structure.apply(b3, tw, new byte[tw.length], new short[tw.length]);
        int pieces = 0, longest = 0, run = 0;
        for (int i = 0; i < tw.length; i++) { run++; if ((b3.flag[i] & 1) != 0 || i == tw.length - 1) { pieces++; longest = Math.max(longest, run); run = 0; } }
        check(pieces >= 3 && longest <= 51, "a 130-word wall of text is cut into " + pieces + " pieces, longest " + longest + " words");
        String[] ts = "This is a perfectly normal sentence, with a comma, and a few more words in it, nothing unusual at all.".split(" ");
        String[] ns = new String[ts.length];
        for (int i = 0; i < ts.length; i++) ns[i] = ts[i].replaceAll("[^A-Za-z]", "").toLowerCase();
        byte[] fl = new byte[ts.length]; fl[ts.length - 1] = 1;
        BookIndex b4 = new BookIndex(ns, new int[]{0, ts.length}, new float[ts.length * 4], fl);
        Structure.apply(b4, ts, new byte[ts.length], new short[ts.length]);
        int p4 = 0; for (int i = 0; i < ts.length; i++) if ((b4.flag[i] & 1) != 0) p4++;
        check(p4 == 1, "a normal sentence stays one sentence");
        if (fails > 0) { System.out.println("StructureCheck: " + fails + " FAILED"); System.exit(1); }
        System.out.println("StructureCheck OK");
    }
}
