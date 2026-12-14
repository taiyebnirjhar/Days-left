package com.taiyeb.daysleft;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

/** Lucide icons (ISC licence, tools/icons) as tinted vector drawables. Emojis stay only where the user picks them. */
final class Ic {
    private Ic() {}

    /** UI emoji -> icon name. Anything not listed (a user's own emoji) returns null and is drawn as text. */
    static String forEmoji(String e) {
        if (e == null) return null;
        switch (e.replace("️", "")) {
            case "📝": return "file_pen_line";
            case "🎂": return "cake";
            case "💞": return "heart";
            case "💍": return "gem";
            case "✈": return "plane";
            case "🎯": return "target";
            case "⏳": return "hourglass";
            case "✏": return "pencil";
            case "📖": return "book_open";
            case "🎧": return "headphones";
            case "✨": return "sparkles";
            case "🚀": return "rocket";
            case "✍": return "pen_line";
            case "💡": return "lightbulb";
            case "🙏": return "hand_heart";
            case "☑": return "list_checks";
            case "⏰": return "alarm_clock";
            case "📥": return "inbox";
            case "📚": return "library";
            case "🔊": return "volume_2";
            case "📋": return "clipboard_list";
            case "➕": return "plus";
            case "🎙": return "mic";
            case "▶": return "monitor_play";
            case "📰": return "newspaper";
            case "📌": return "pin";
            case "📍": return "map_pin";
            case "🔗": return "link";
            case "🖼": return "image";
            case "☐": return "square";
            case "✖": case "✕": return "x";
            case "🔖": return "bookmark";
            default: return null;
        }
    }

    static Drawable d(Context c, String name, int color) {
        int id = c.getResources().getIdentifier("ic_l_" + name, "drawable", c.getPackageName());
        if (id == 0) return null;
        Drawable d = c.getDrawable(id).mutate();
        d.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        return d;
    }

    /** An icon view, sized in dp. */
    static ImageView view(Context c, String name, int dp, int color) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(d(c, name, color));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = Math.round(dp * c.getResources().getDisplayMetrics().density);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(p, p));
        return v;
    }

    static void tint(ImageView v, int color) { if (v.getDrawable() != null) v.getDrawable().setColorFilter(color, PorterDuff.Mode.SRC_IN); }

    /** A small icon followed by text, on one line. */
    static android.widget.LinearLayout label(MainActivity a, String icon, String text, int sp, int color, boolean bold) {
        android.widget.LinearLayout r = a.hrow();
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int s = Math.round(sp * 1.15f);
        android.widget.ImageView v = view(a, icon, s, color);
        r.addView(v);
        r.addView(a.tv(text, sp, color, bold), a.wt(5, 0, 0, 0));
        return r;
    }
}
