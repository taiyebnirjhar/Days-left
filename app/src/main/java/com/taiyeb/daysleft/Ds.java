package com.taiyeb.daysleft;

/** Design tokens of the block-style look (page, cards, one orange accent, a floating pill). Light or dark: {@link #apply} before any view is built. */
public final class Ds {
    private Ds() {}
    public static final int ORANGE = 0xFFFF6A1F;
    public static final int INK = 0xFF16161A;      // text/icons on orange: always dark
    public static int BG, CARD, CARD2, LINE, TXT, SUB, OK, DANGER, KNOB_OFF, PILL, PILL_ON;
    public static boolean dark;

    static { apply(false); }

    public static void apply(boolean d) {
        dark = d;
        if (d) {
            BG = 0xFF0D0D10; CARD = 0xFF1A1A1F; CARD2 = 0xFF26262C; LINE = 0xFF35353C;
            TXT = 0xFFF3F3F6; SUB = 0xFF9C9CA7; OK = 0xFF3CCB8D; DANGER = 0xFFFF6B70; KNOB_OFF = 0xFF6C6C77;
            PILL = 0xFF2C2C33; PILL_ON = 0xFF484851;
        } else {
            BG = 0xFFEDEDF0; CARD = 0xFFFFFFFF; CARD2 = 0xFFF3F3F6; LINE = 0xFFE1E1E6;
            TXT = 0xFF111114; SUB = 0xFF8A8A93; OK = 0xFF2DB67C; DANGER = 0xFFE5484D; KNOB_OFF = 0xFFB9B9C2;
            PILL = 0xFF16161A; PILL_ON = 0xFF35353C;
        }
    }
}
