package com.taiyeb.daysleft;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

/**
 * Player for podcasts and tutorials (items without a PDF): a video from the phone is watched here, an audio file plays through the
 * same {@link Player} as audiobooks (so it keeps playing in the background with a notification), and a saved link opens in the
 * browser or the app that handles it.
 */
public class MediaActivity extends Activity {
    private Item item;
    private final Handler h = new Handler(Looper.getMainLooper());
    private VideoView video;
    private boolean audioMode;
    private SeekBar bar;
    private TextView timeL, playBtn;
    private boolean dragging;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (audioMode && bar != null && !dragging) {
                int d = (int) Player.dur(), p = (int) Player.pos();
                bar.setMax(Math.max(1, d));
                bar.setProgress(p);
                timeL.setText(fmt(p) + " / " + fmt(d));
                playBtn.setText(Player.isPlaying() ? "Pause" : "Play");
            }
            h.postDelayed(this, 500);
        }
    };

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static String fmt(int s) {
        s = Math.max(0, s);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        item = Learn.item(this, getIntent().getIntExtra("id", -1));
        if (item == null) { finish(); return; }
        Player.readerOpen = true;
        audioMode = item.video.isEmpty();
        long goMs = getIntent().getLongExtra("goMs", -1);
        if (goMs >= 0) { item.apos = (int) (goMs / 1000); Learn.setAudio(this, item.id, item.apos, null); }
        build();
        h.post(tick);
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(24));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setBackgroundColor(MainActivity.BG);
        sv.setFillViewport(true);
        sv.setFitsSystemWindows(true);
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        setContentView(sv);

        TextView back = text("‹  Back", 15, MainActivity.SUB, true);
        back.setOnClickListener(v -> finish());
        root.addView(back);
        root.addView(text(item.title, 22, MainActivity.TXT, true), lp(-1, -2, 0, 14, 0, 4));
        root.addView(text(Learn.TYPES[item.type % 6] + (item.url.isEmpty() ? "" : " · " + Learn.hostOf(item.url)), 13, MainActivity.SUB, false));

        if (!audioMode) {
            video = new VideoView(this);
            FrameLayout box = new FrameLayout(this);
            box.setBackgroundColor(0xFF000000);
            box.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            root.addView(box, lp(-1, 230, 0, 16, 0, 0));
            MediaController mc = new MediaController(this);
            mc.setAnchorView(box);
            video.setMediaController(mc);
            Player.release(this);   // one thing at a time: the video's own sound
            video.setVideoURI(Uri.parse(item.video));
            video.setOnPreparedListener(m -> {
                if (item.apos > 0) video.seekTo(item.apos * 1000);
                video.start();
            });
            video.setOnErrorListener((m, w, e) -> { Toast.makeText(this, "Couldn't play this video", Toast.LENGTH_LONG).show(); return true; });
            if (!item.audio.isEmpty()) {
                TextView listen = pill("Listen instead (keeps playing in the background)", false);
                listen.setOnClickListener(v -> { saveVideo(); video.stopPlayback(); audioMode = true; build(); });
                root.addView(listen, lp(-1, -2, 0, 12, 0, 0));
            }
        } else if (!item.audio.isEmpty()) {
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setGravity(Gravity.CENTER);
            mid.setPadding(0, dp(28), 0, dp(20));
            root.addView(mid, lp(-1, -2, 0, 0, 0, 0));
            Player.open(this, item);
            bar = new SeekBar(this);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) timeL.setText(fmt(p) + " / " + fmt(s.getMax())); }
                @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
                @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; Player.seekMs(s.getProgress() * 1000); }
            });
            mid.addView(bar, lp(-1, -2, 0, 0, 0, 0));
            timeL = text("0:00 / 0:00", 13, MainActivity.SUB, false);
            mid.addView(timeL, lp(-2, -2, 0, 6, 0, 0));
            LinearLayout ctl = new LinearLayout(this);
            ctl.setGravity(Gravity.CENTER);
            TextView m15 = pill("-15 s", false), p15 = pill("+15 s", false);
            playBtn = pill("Play", true);
            m15.setOnClickListener(v -> Player.seekBy(this, -15));
            p15.setOnClickListener(v -> Player.seekBy(this, 15));
            playBtn.setOnClickListener(v -> { Player.toggle(this); playBtn.setText(Player.isPlaying() ? "Pause" : "Play"); });
            ctl.addView(m15, lp(-2, -2, 0, 0, 10, 0));
            ctl.addView(playBtn, lp(-2, -2, 0, 0, 10, 0));
            ctl.addView(p15, lp(-2, -2, 0, 0, 0, 0));
            mid.addView(ctl, lp(-2, -2, 0, 22, 0, 0));
            float[] speeds = {1f, 1.25f, 1.5f, 2f, 0.75f};
            TextView sp = pill(speedLabel(Player.speed), false);
            sp.setOnClickListener(v -> {
                int i = 0;
                for (int k = 0; k < speeds.length; k++) if (Math.abs(speeds[k] - Player.speed) < 0.01f) i = k;
                Player.speed = speeds[(i + 1) % speeds.length];
                Player.applySpeed();
                sp.setText(speedLabel(Player.speed));
            });
            mid.addView(sp, lp(-2, -2, 0, 16, 0, 0));
            if (!item.video.isEmpty()) {
                TextView watch = pill("Watch the video instead", false);
                watch.setOnClickListener(v -> { Player.pause(this); audioMode = false; build(); });
                mid.addView(watch, lp(-2, -2, 0, 16, 0, 0));
            }
        } else {
            root.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(12)));
        }

        if (!item.url.isEmpty()) {
            TextView link = pill("Open the link", false);
            link.setOnClickListener(v -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(item.url))); }
                catch (Exception e) { Toast.makeText(this, "Can't open that link", Toast.LENGTH_SHORT).show(); }
            });
            root.addView(link, lp(-1, -2, 0, 12, 0, 0));
        }

        notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        root.addView(notes, lp(-1, -2, 0, 22, 0, 0));
        paintNotes();
    }

    private LinearLayout notes;

    private long nowMs() {
        try {
            if (!audioMode && video != null) return video.getCurrentPosition();
        } catch (Exception ignored) {}
        return audioMode && !item.audio.isEmpty() ? (long) (Player.pos() * 1000) : -1;
    }

    private void note(int entryId) {
        long ms = nowMs();
        if (!audioMode) saveVideo();
        startActivity(new Intent(this, MainActivity.class).putExtra("noteItem", item.id).putExtra("noteEntry", entryId).putExtra("noteMs", ms)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    /** Journal-style notes about this item: the entries written from here (Entry.book = item), each stamped with the time it was taken. */
    private void paintNotes() {
        if (notes == null) return;
        notes.removeAllViews();
        TextView head = text("NOTES", 12, MainActivity.SUB, true);
        head.setLetterSpacing(0.08f);
        notes.addView(head, lp(-2, -2, 4, 0, 0, 8));
        java.util.List<Entry> mine = new java.util.ArrayList<>();
        for (Entry e : Journal.all(this)) if (e.book == item.id && e.quote.isEmpty()) mine.add(e);
        mine.sort((x, y) -> Long.compare(y.created, x.created));
        for (Entry e : mine) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(16), dp(12), dp(16), dp(12));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(18));
            g.setColor(MainActivity.CARD);
            c.setBackground(g);
            String first = !e.title.isEmpty() ? e.title : e.body.trim().split("\n")[0];
            if (first.isEmpty()) first = "Untitled note";
            TextView t = text(first, 15, MainActivity.TXT, true);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(t);
            String rest = e.title.isEmpty() ? "" : e.body.trim().replace('\n', ' ');
            if (!rest.isEmpty()) {
                TextView b2 = text(rest, 13, MainActivity.SUB, false);
                b2.setMaxLines(2);
                b2.setEllipsize(android.text.TextUtils.TruncateAt.END);
                c.addView(b2);
            }
            String meta = (e.audioMs >= 0 ? "at " + JournalUi.fmtMs(e.audioMs) : "") + (e.labels.isEmpty() ? "" : (e.audioMs >= 0 ? " · " : "") + "#" + String.join(" #", e.labels));
            if (!meta.isEmpty()) c.addView(text(meta, 12, Ds.ORANGE, true), lp(-2, -2, 0, 4, 0, 0));
            c.setOnClickListener(v -> note(e.id));
            notes.addView(c, lp(-1, -2, 0, 0, 0, 8));
        }
        long ms = nowMs();
        TextView add = pill(ms >= 0 ? "✍️  Write a note at " + JournalUi.fmtMs(ms) : "✍️  Write a note", true);
        add.setOnClickListener(v -> note(0));
        notes.addView(add, lp(-1, -2, 0, 4, 0, 0));
    }

    @Override protected void onResume() { super.onResume(); paintNotes(); }

    private static String speedLabel(float s) { return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "x"; }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    private TextView pill(String s, boolean primary) {
        TextView t = text(s, 15, primary ? Ds.INK : MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(18), dp(12), dp(18), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(primary ? Ds.ORANGE : MainActivity.CARD2);
        t.setBackground(g);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int hgt, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hgt);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private void saveVideo() {
        try { if (video != null && video.getCurrentPosition() > 1000) Learn.setAudio(this, item.id, video.getCurrentPosition() / 1000, null); } catch (Exception ignored) {}
    }

    @Override protected void onPause() { super.onPause(); if (!audioMode) { saveVideo(); if (video != null) video.pause(); } }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (!audioMode) saveVideo();
        Player.readerOpen = false;
        super.onDestroy();
    }
}
