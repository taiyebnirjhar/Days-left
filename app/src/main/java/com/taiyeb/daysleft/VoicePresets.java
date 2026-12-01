package com.taiyeb.daysleft;

import android.content.Context;

/** Ready-made voice cards: a voice plus the pace, pitch and colour that suit one way of listening. Picking one sets every control; 'Custom' leaves them to the sliders. */
final class VoicePresets {
    private VoicePresets() {}

    static final class P {
        final String id, title, sub, voice;
        final int pace, pitch, warm, clean, smooth, room, lively;
        P(String id, String title, String sub, String voice, int pace, int pitch, int warm, int clean, int smooth, int room, int lively) {
            this.id = id; this.title = title; this.sub = sub; this.voice = voice;
            this.pace = pace; this.pitch = pitch; this.warm = warm; this.clean = clean; this.smooth = smooth; this.room = room; this.lively = lively;
        }
    }

    static final String CUSTOM = "custom";

    static final P[] ALL = {
        new P("documentary", "Documentary", "Deep, steady, unhurried", "hfcmale", 96, -1, 2, 10, 5, 0, 1),
        new P("audiobook", "Audiobook", "Clear woman, natural pace", "lessac", 100, 0, 0, 10, 10, 0, 1),
        new P("bedtime", "Bedtime", "Slow, soft and low", "hfcmale", 88, -2, 3, 20, 10, 0, 0),
        new P("storyteller", "Storyteller", "Warm woman, a little slower", "lessac", 94, -1, 2, 15, 10, 0, 1),
        new P("focus", "Focus", "Brisk man for studying", "ryan", 108, 0, 0, 10, 5, 0, 2),
        new P("bright", "Bright", "Light, quick woman", "lessac", 106, 1, -1, 10, 5, 0, 2),
    };

    static P byId(String id) { for (P p : ALL) if (p.id.equals(id)) return p; return null; }

    /** The card in use: the saved one, or Custom when the sliders were moved after picking it. */
    static String chosen(Context c) { return Store.sp(c).getString("nvCard", "audiobook"); }

    /** Sets the voice and every control from a card. */
    static void apply(Context c, P p) {
        NaturalVoice.Voice v = NaturalVoice.byId(p.voice);
        NaturalVoice.setCurrent(c, v);
        NaturalVoice.setPitch(c, v, p.pitch);
        Store.sp(c).edit().putInt("nvPace", p.pace).putInt("nvWarm", p.warm).putInt("nvClean", p.clean).putInt("nvSmooth", p.smooth)
                .putInt("nvRoom", p.room).putInt("nvLively", p.lively).putString("nvCard", p.id).putBoolean("nvFxV4", true).apply();
    }

    static void markCustom(Context c) { Store.sp(c).edit().putString("nvCard", CUSTOM).apply(); }

    /** A line for the Settings row. */
    static String summary(Context c) {
        P p = byId(chosen(c));
        return p == null ? "Custom voice" : p.title;
    }
}
