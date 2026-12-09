package com.taiyeb.daysleft;

/** Design tokens of the block-style look (page, cards, one orange accent, a floating pill). Light or dark: {@link #apply} before any view is built. */
public final class Ds {
    private Ds() {}
    public static final int ORANGE = 0xFFF55313;
    public static final int INK = 0xFF16161A;      // text/icons on orange: always dark
    public static int BG, CARD, CARD2, LINE, TXT, SUB, OK, DANGER, KNOB_OFF, PILL, PILL_ON;
    public static boolean dark;

    static { apply(false); }

    public static void apply(boolean d) {
        dark = d;
        if (d) {
            BG = 0xFF1E1B1B; CARD = 0xFF2B2727; CARD2 = 0xFF363131; LINE = 0xFF454040;
            TXT = 0xFFF0F0F0; SUB = 0xFFA4A09F; OK = 0xFF3CCB8D; DANGER = 0xFFFF6B70; KNOB_OFF = 0xFF66615E;
            PILL = 0xFF3A3535; PILL_ON = 0xFF615C59;
        } else {
            BG = 0xFFE0E0E0; CARD = 0xFFFFFFFF; CARD2 = 0xFFF0F0F0; LINE = 0xFFCDCDCD;
            TXT = 0xFF4E4848; SUB = 0xFF8D7F7C; OK = 0xFF2DB67C; DANGER = 0xFFE5484D; KNOB_OFF = 0xFFA4A09F;
            PILL = 0xFF4E4848; PILL_ON = 0xFF615C59;
        }
    }
}
