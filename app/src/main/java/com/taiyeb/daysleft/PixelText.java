package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Text drawn as a grid of small rounded blocks (own 5x7 font, no font file). Used for the big numbers and the wordmark. */
public class PixelText extends View {
    private static final String CH = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ:-.%+ ";
    private static final String[] G = {
            "01110,10001,10011,10101,11001,10001,01110", "00100,01100,00100,00100,00100,00100,01110",
            "01110,10001,00001,00010,00100,01000,11111", "11110,00001,00001,01110,00001,00001,11110",
            "00010,00110,01010,10010,11111,00010,00010", "11111,10000,11110,00001,00001,10001,01110",
            "00110,01000,10000,11110,10001,10001,01110", "11111,00001,00010,00100,01000,01000,01000",
            "01110,10001,10001,01110,10001,10001,01110", "01110,10001,10001,01111,00001,00010,01100",
            "01110,10001,10001,11111,10001,10001,10001", "11110,10001,10001,11110,10001,10001,11110",
            "01110,10001,10000,10000,10000,10001,01110", "11110,10001,10001,10001,10001,10001,11110",
            "11111,10000,10000,11110,10000,10000,11111", "11111,10000,10000,11110,10000,10000,10000",
            "01110,10001,10000,10111,10001,10001,01111", "10001,10001,10001,11111,10001,10001,10001",
            "01110,00100,00100,00100,00100,00100,01110", "00111,00010,00010,00010,00010,10010,01100",
            "10001,10010,10100,11000,10100,10010,10001", "10000,10000,10000,10000,10000,10000,11111",
            "10001,11011,10101,10101,10001,10001,10001", "10001,11001,10101,10011,10001,10001,10001",
            "01110,10001,10001,10001,10001,10001,01110", "11110,10001,10001,11110,10000,10000,10000",
            "01110,10001,10001,10001,10101,10010,01101", "11110,10001,10001,11110,10100,10010,10001",
            "01111,10000,10000,01110,00001,00001,11110", "11111,00100,00100,00100,00100,00100,00100",
            "10001,10001,10001,10001,10001,10001,01110", "10001,10001,10001,10001,10001,01010,00100",
            "10001,10001,10001,10101,10101,11011,10001", "10001,10001,01010,00100,01010,10001,10001",
            "10001,10001,01010,00100,00100,00100,00100", "11111,00001,00010,00100,01000,10000,11111",
            "00000,00100,00100,00000,00100,00100,00000", "00000,00000,00000,11111,00000,00000,00000",
            "00000,00000,00000,00000,00000,01100,01100", "11001,11010,00010,00100,01000,01011,10011",
            "00000,00100,00100,11111,00100,00100,00000", "00000,00000,00000,00000,00000,00000,00000"};

    private String text = "";
    private int color = 0xFF111111;
    private int cell;               // pixels per grid cell
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public PixelText(Context c, String s, int cellPx, int col) {
        super(c);
        text = s == null ? "" : s.toUpperCase(java.util.Locale.ENGLISH);
        cell = Math.max(2, cellPx);
        color = col;
    }

    public void set(String s, int col) {
        text = s == null ? "" : s.toUpperCase(java.util.Locale.ENGLISH);
        color = col;
        requestLayout();
        invalidate();
    }

    /** Width in cells of a string (5 per glyph + 1 gap, last gap not counted). */
    static int cellsWide(String s) { return s.isEmpty() ? 0 : s.length() * 6 - 1; }

    static boolean[][] glyph(char ch) {
        int i = CH.indexOf(ch);
        if (i < 0) i = CH.length() - 1;
        String[] rows = G[i].split(",");
        boolean[][] g = new boolean[7][5];
        for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) g[y][x] = rows[y].charAt(x) == '1';
        return g;
    }

    @Override protected void onMeasure(int wm, int hm) {
        setMeasuredDimension(cellsWide(text) * cell, 7 * cell);
    }

    @Override protected void onDraw(Canvas cv) {
        p.setColor(color);
        float gap = Math.max(1f, cell * 0.14f), rad = cell * 0.22f;
        for (int k = 0; k < text.length(); k++) {
            boolean[][] g = glyph(text.charAt(k));
            for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) {
                if (!g[y][x]) continue;
                float l = (k * 6 + x) * cell, t = y * cell;
                r.set(l + gap / 2, t + gap / 2, l + cell - gap / 2, t + cell - gap / 2);
                cv.drawRoundRect(r, rad, rad, p);
            }
        }
    }
}
