package com.taiyeb.daysleft;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Player for podcasts and tutorials (items without a PDF).
 * A video from the phone plays full width here (full screen when the phone is on its side) through the same {@link Player} as the
 * audiobooks, so it keeps playing with the screen off or in another app (notification controls) when 'background play' is on; leaving the
 * screen only lets go of the picture. An audio file uses the same player with a simple panel. Links open in the browser.
 */
public class MediaActivity extends Activity {
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    private Item item;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String curKind = "", curUri = "";
    private boolean audioMode;                 // an audio file (or nothing to play); false = a video
    private boolean dragging, boost;
    private float speedBeforeBoost = 1f;
    private long hideAt;

    private Stage stage;
    private SurfaceView surf;
    private FrameLayout ctl;
    private TextView playBtn, timeL, durL, speedChip, bgChip, flash;
    private SeekBar bar;
    private LinearLayout notes;
    private Runnable readyCb;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (bar != null && !dragging) {
                int d = (int) Player.dur(), p = (int) Player.pos();
                bar.setMax(Math.max(1, d));
                bar.setProgress(p);
                if (audioMode) timeL.setText(fmt(p) + " / " + fmt(d));
                else { timeL.setText(fmt(p)); durL.setText(fmt(d)); }
            }
            if (playBtn != null) playBtn.setText(label(Player.isPlaying()));
            if (!audioMode && ctl != null && ctl.getVisibility() == View.VISIBLE && Player.isPlaying() && !dragging && System.currentTimeMillis() > hideAt) ctl.setVisibility(View.GONE);
            h.postDelayed(this, 300);
        }
    };

    private String label(boolean playing) { return audioMode ? (playing ? "Pause" : "Play") : (playing ? "❚❚" : "▶"); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static String fmt(int s) {
        s = Math.max(0, s);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    private boolean landscape() { return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }

    // ------------------------------------------------------------------ the picture area
    /** Black area for the video: full width at the video's own shape (capped), or the whole screen on its side. */
    private static final class Stage extends FrameLayout {
        int vw = 16, vh = 9, maxH = 1 << 20;
        boolean full;
        View picture;

        Stage(android.content.Context c) { super(c); setBackgroundColor(0xFF000000); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), hh;
            if (full) hh = MeasureSpec.getSize(hs);
            else hh = Math.max(w * 9 / 16, Math.min(maxH, (int) ((long) w * vh / Math.max(1, vw))));
            setMeasuredDimension(w, hh);
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c == picture) {
                    float s = Math.min(w / (float) Math.max(1, vw), hh / (float) Math.max(1, vh));
                    c.measure(MeasureSpec.makeMeasureSpec(Math.max(1, (int) (vw * s)), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(1, (int) (vh * s)), MeasureSpec.EXACTLY));
                } else if (c.getLayoutParams().width == -1) {
                    c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hh, MeasureSpec.EXACTLY));
                } else measureChild(c, ws, hs);
            }
        }
    }

    // ------------------------------------------------------------------ lifecycle
    @Override protected void onCreate(Bundle b) {
        // the same look as the rest of the app, also when this screen is the first one opened (from the player notification)
        int th = Store.num(this, "theme", 0);
        boolean dk = th == 2 || (th == 0 && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        Ds.apply(dk);
        MainActivity.refreshTokens();
        setTheme(dk ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        item = Learn.item(this, getIntent().getIntExtra("id", -1));
        if (item == null) { finish(); return; }
        Player.readerOpen = true;
        int start = -1;
        if (item.mcur >= 0 && item.mcur < item.media.size() && !item.media.get(item.mcur).k.equals("l")) start = item.mcur;
        for (int i = 0; start < 0 && i < item.media.size(); i++) if (!item.media.get(i).k.equals("l")) start = i;
        if (start >= 0) select(start, false);
        audioMode = !curKind.equals("v");
        long goMs = getIntent().getLongExtra("goMs", -1);
        if (goMs >= 0) {
            if (Player.has(item)) Player.seekMs((int) goMs);
            else { item.apos = (int) (goMs / 1000); Learn.setAudio(this, item.id, item.apos, null); }
        }
        if (!audioMode && !Player.has(item)) Player.playWhenOpened();   // a video starts at once, an audio file waits for Play
        build();
        h.post(tick);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (item != null) build();
    }

    @Override protected void onStart() { super.onStart(); attach(); }

    @Override protected void onStop() {
        super.onStop();
        if (!audioMode && !Store.flag(this, "mdBg", true)) Player.pause(this);   // background play off: stops when you leave
        saveMediaPos();
        try { Player.saveNow(this); } catch (Exception ignored) {}
    }

    @Override protected void onResume() { super.onResume(); paintNotes(); attach(); }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (readyCb != null && Player.onReady == readyCb) Player.onReady = null;
        Player.readerOpen = false;
        super.onDestroy();
    }

    // ------------------------------------------------------------------ which file plays
    /** Loads entry i of the item (a video or an audio file); the Player is told through item.audio. fresh = the user switched files. */
    private void select(int i, boolean fresh) {
        if (fresh) { saveMediaPos(); Player.release(this); }
        Media m = item.media.get(i);
        curKind = m.k;
        curUri = m.u;
        item.mcur = i;
        item.audio = m.u;
        if (fresh) { item.apos = m.pos; Learn.setAudio(this, item.id, m.pos, null); }
        remember(i);
    }

    /** Which file was last played (so the item opens on it again) is part of the saved item. */
    private void remember(int i) {
        Item f = Learn.item(this, item.id);
        if (f != null && f.mcur != i) { f.mcur = i; Learn.upsert(this, f); }
    }

    /** Keeps where this file stopped, so every file of the item resumes by itself. */
    private void saveMediaPos() {
        if (curUri.isEmpty() || !Player.has(item)) return;
        int pos = (int) Player.pos();
        Item f = Learn.item(this, item.id);
        if (f == null) return;
        for (Media m : f.media) if (m.u.equals(curUri) && m.k.equals(curKind)) { m.pos = pos; Learn.upsert(this, f); return; }
    }

    // ------------------------------------------------------------------ the screen
    private void build() {
        bar = null; playBtn = null; timeL = null; durL = null; ctl = null; stage = null; surf = null; notes = null; flash = null;
        boolean video = !audioMode;
        boolean full = video && landscape();
        getWindow().getDecorView().setSystemUiVisibility(full ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN : 0);
        if (video) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (video) {
            Player.open(this, item);
            buildStage(full);
        }
        if (full) { setContentView(stage); wirePlayer(); return; }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(MainActivity.BG);
        sv.setFillViewport(true);
        sv.setFitsSystemWindows(true);
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        setContentView(sv);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), video ? dp(14) : dp(36), dp(20), dp(24));
        if (video) root.addView(stage, new LinearLayout.LayoutParams(-1, -2));
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));

        if (!video) {
            TextView back = text("‹  Back", 16, MainActivity.SUB, true);
            back.setPadding(0, dp(6), dp(24), dp(10));
            back.setOnClickListener(v -> finish());
            body.addView(back);
        }
        body.addView(text(item.title, 22, MainActivity.TXT, true), lp(-1, -2, 0, video ? 6 : 14, 0, 4));
        body.addView(text(Learn.TYPES[item.type % 6] + (item.url.isEmpty() ? "" : " · " + Learn.hostOf(item.url)), 13, MainActivity.SUB, false));

        if (curKind.equals("a")) audioPanel(body);
        else if (video) body.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(8)));
        else body.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(12)));

        playlist(body);

        notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        body.addView(notes, lp(-1, -2, 0, 22, 0, 0));
        paintNotes();
        if (video) wirePlayer();
    }

    private void audioPanel(LinearLayout root) {
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        mid.setPadding(0, dp(28), 0, dp(20));
        root.addView(mid, lp(-1, -2, 0, 0, 0, 0));
        Player.open(this, item);
        bar = new SeekBar(this);
        tint(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) timeL.setText(fmt(p) + " / " + fmt(s.getMax())); }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; Player.seekMs(s.getProgress() * 1000); }
        });
        mid.addView(bar, lp(-1, -2, 0, 0, 0, 0));
        timeL = text("0:00 / 0:00", 13, MainActivity.SUB, false);
        mid.addView(timeL, lp(-2, -2, 0, 6, 0, 0));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        TextView m15 = pill("-15 s", false), p15 = pill("+15 s", false);
        playBtn = pill("Play", true);
        m15.setOnClickListener(v -> Player.seekBy(this, -15));
        p15.setOnClickListener(v -> Player.seekBy(this, 15));
        playBtn.setOnClickListener(v -> Player.toggle(this));
        row.addView(m15, lp(-2, -2, 0, 0, 10, 0));
        row.addView(playBtn, lp(-2, -2, 0, 0, 10, 0));
        row.addView(p15, lp(-2, -2, 0, 0, 0, 0));
        mid.addView(row, lp(-2, -2, 0, 22, 0, 0));
        TextView sp = pill(speedLabel(Player.speed), false);
        sp.setOnClickListener(v -> { cycleSpeed(); sp.setText(speedLabel(Player.speed)); });
        mid.addView(sp, lp(-2, -2, 0, 16, 0, 0));
    }

    private void tint(SeekBar b) {
        b.setProgressTintList(ColorStateList.valueOf(Ds.ORANGE));
        b.setThumbTintList(ColorStateList.valueOf(Ds.ORANGE));
    }

    private void cycleSpeed() {
        int i = 2;
        for (int k = 0; k < SPEEDS.length; k++) if (Math.abs(SPEEDS[k] - Player.speed) < 0.01f) i = k;
        Player.speed = SPEEDS[(i + 1) % SPEEDS.length];
        Player.applySpeed();
    }

    private void playlist(LinearLayout root) {
        if (item.media.size() <= 1 && !curKind.isEmpty()) return;
        TextView ph = text("IN THIS ITEM", 12, MainActivity.SUB, true);
        ph.setLetterSpacing(0.08f);
        root.addView(ph, lp(-2, -2, 4, 20, 0, 8));
        for (int i = 0; i < item.media.size(); i++) {
            final int idx = i;
            Media m = item.media.get(i);
            boolean now = m.u.equals(curUri) && m.k.equals(curKind);
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(16), dp(12), dp(16), dp(12));
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(18));
            g.setColor(now ? 0x33F55313 : MainActivity.CARD);
            r.setBackground(g);
            String icon = m.k.equals("v") ? "▶️" : m.k.equals("a") ? "🎧" : "🔗";
            String name = m.n.isEmpty() ? Learn.hostOf(m.u) : m.n;
            LinearLayout nm = new LinearLayout(this);
            nm.setOrientation(LinearLayout.VERTICAL);
            TextView t = text(icon + "  " + name, 15, now ? Ds.ORANGE : MainActivity.TXT, true);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            nm.addView(t);
            if (!m.k.equals("l") && m.pos > 5 && !now) nm.addView(text("Continue from " + fmt(m.pos), 12, MainActivity.SUB, false));
            r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));
            r.addView(text(m.k.equals("l") ? "Open" : now ? "Playing" : "Play", 13, Ds.ORANGE, true));
            r.setOnClickListener(v -> {
                if (m.k.equals("l")) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(m.u))); }
                    catch (Exception e) { Toast.makeText(this, "Can't open that link", Toast.LENGTH_SHORT).show(); }
                    return;
                }
                if (now) return;
                select(idx, true);
                audioMode = !curKind.equals("v");
                Player.playWhenOpened();
                build();
            });
            root.addView(r, lp(-1, -2, 0, 0, 0, 8));
        }
    }

    // ------------------------------------------------------------------ the video stage and its controls
    private void buildStage(boolean full) {
        stage = new Stage(this);
        stage.full = full;
        stage.maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        surf = new SurfaceView(this);
        final SurfaceView mine = surf;
        surf.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder hd) { if (mine == surf) attach(); }
            @Override public void surfaceChanged(SurfaceHolder hd, int f, int w, int hh) { if (mine == surf) attach(); }
            @Override public void surfaceDestroyed(SurfaceHolder hd) {   // leaving the screen: only the picture goes, the sound can go on
                if (mine != surf) return;
                try { if (Player.mp != null) Player.mp.setDisplay(null); } catch (Exception ignored) {}
            }
        });
        stage.picture = surf;
        stage.addView(surf, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        buildControls(full);
        stage.addView(ctl, new FrameLayout.LayoutParams(-1, -1));
        flash = text("", 18, 0xFFFFFFFF, true);
        flash.setPadding(dp(18), dp(10), dp(18), dp(10));
        flash.setBackground(round(0x99000000, 22));
        flash.setVisibility(View.GONE);
        stage.addView(flash, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        gestures();
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(r));
        g.setColor(color);
        return g;
    }

    private TextView chip(String s) {
        TextView t = text(s, 12, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        t.setBackground(round(0x66000000, 16));
        return t;
    }

    private TextView glyph(String s, int sp) {
        TextView t = text(s, sp, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void buildControls(boolean full) {
        ctl = new FrameLayout(this);
        ctl.setBackgroundColor(0x55000000);

        // top: back, title, rotate
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), full ? dp(10) : dp(4), dp(12), 0);
        TextView back = glyph("‹", 30);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = text(item.title, 15, 0xFFFFFFFF, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView rot = chip("⟳  Rotate");
        rot.setContentDescription("Rotate");
        rot.setOnClickListener(v -> toggleOrient());
        rot.setOnLongClickListener(v -> { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); Toast.makeText(this, "Turning follows the phone", Toast.LENGTH_SHORT).show(); return true; });
        top.addView(rot);
        ctl.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // centre: -10, play / pause, +10
        LinearLayout mid = new LinearLayout(this);
        mid.setGravity(Gravity.CENTER);
        TextView b10 = glyph("↺ 10", 16), f10 = glyph("10 ↻", 16);
        b10.setOnClickListener(v -> { skip(-10); keepShown(); });
        f10.setOnClickListener(v -> { skip(10); keepShown(); });
        playBtn = glyph(label(Player.isPlaying()), 22);
        playBtn.setTextColor(Ds.INK);
        playBtn.setBackground(round(Ds.ORANGE, 40));
        playBtn.setOnClickListener(v -> { Player.toggle(this); keepShown(); });
        mid.addView(b10, new LinearLayout.LayoutParams(dp(72), dp(56)));
        mid.addView(playBtn, new LinearLayout.LayoutParams(dp(68), dp(68)));
        mid.addView(f10, new LinearLayout.LayoutParams(dp(72), dp(56)));
        ctl.addView(mid, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // bottom: speed and background chips, then time - seek bar - length
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.VERTICAL);
        bot.setPadding(dp(14), 0, dp(14), dp(6));
        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.END);
        speedChip = chip(speedLabel(Player.speed));
        speedChip.setContentDescription("Speed");
        speedChip.setOnClickListener(v -> { cycleSpeed(); speedChip.setText(speedLabel(Player.speed)); keepShown(); });
        bgChip = chip("");
        paintBg();
        bgChip.setOnClickListener(v -> {
            Store.setFlag(this, "mdBg", !Store.flag(this, "mdBg", true));
            paintBg();
            Toast.makeText(this, Store.flag(this, "mdBg", true) ? "Keeps playing when you leave this screen" : "Pauses when you leave this screen", Toast.LENGTH_SHORT).show();
            keepShown();
        });
        chips.addView(speedChip, lp(-2, -2, 0, 0, 8, 0));
        chips.addView(bgChip);
        bot.addView(chips);
        LinearLayout seek = new LinearLayout(this);
        seek.setGravity(Gravity.CENTER_VERTICAL);
        timeL = text("0:00", 12, 0xFFFFFFFF, true);
        durL = text("0:00", 12, 0xFFFFFFFF, true);
        bar = new SeekBar(this);
        tint(bar);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x88FFFFFF));   // a visible track on the black picture
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) timeL.setText(fmt(p)); }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; Player.seekMs(s.getProgress() * 1000); keepShown(); }
        });
        seek.addView(timeL, new LinearLayout.LayoutParams(dp(46), -2));
        seek.addView(bar, new LinearLayout.LayoutParams(0, -2, 1f));
        seek.addView(durL, new LinearLayout.LayoutParams(dp(46), -2));
        durL.setGravity(Gravity.END);
        bot.addView(seek);
        ctl.addView(bot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        keepShown();
    }

    private void paintBg() {
        bgChip.setText(Store.flag(this, "mdBg", true) ? "🎧 Plays in background" : "🎧 Stops in background");
    }

    private void keepShown() {
        if (ctl == null) return;
        ctl.setVisibility(View.VISIBLE);
        hideAt = System.currentTimeMillis() + 3500;
    }

    private void skip(int sec) {
        Player.seekBy(this, sec);
        say((sec > 0 ? "+" : "−") + Math.abs(sec) + " s");
    }

    private void say(String s) {
        if (flash == null) return;
        flash.setText(s);
        flash.setVisibility(View.VISIBLE);
        h.removeCallbacks(hideFlash);
        h.postDelayed(hideFlash, 700);
    }

    private final Runnable hideFlash = () -> { if (flash != null) flash.setVisibility(View.GONE); };

    /** Tap = controls, double tap left / right = -10 / +10 s, hold on the right half = 2x while held, drag up/down: left brightness, right volume. */
    private void gestures() {
        final float[] start = new float[2];
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) {
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                start[0] = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                AudioManager am = getSystemService(AudioManager.class);
                start[1] = am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (ctl.getVisibility() == View.VISIBLE && Player.isPlaying()) ctl.setVisibility(View.GONE); else keepShown();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) { skip(e.getX() < stage.getWidth() / 2f ? -10 : 10); return true; }
            @Override public void onLongPress(MotionEvent e) {
                if (e.getX() > stage.getWidth() / 2f && !boost && Player.isPlaying()) {
                    boost = true;
                    speedBeforeBoost = Player.speed;
                    Player.speed = 2f;
                    Player.applySpeed();
                    say("2x");
                }
            }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (e1 == null || Math.abs(e2.getY() - e1.getY()) < Math.abs(e2.getX() - e1.getX()) || stage.getHeight() == 0) return false;
                float delta = (e1.getY() - e2.getY()) / stage.getHeight();
                if (e1.getX() < stage.getWidth() / 2f) {
                    float b = Math.max(0.03f, Math.min(1f, start[0] + delta));
                    android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = b;
                    getWindow().setAttributes(lp);
                    say("☀ " + Math.round(b * 100) + "%");
                } else {
                    AudioManager am = getSystemService(AudioManager.class);
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    float v = Math.max(0f, Math.min(1f, start[1] + delta));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * max), 0);
                    say("🔊 " + Math.round(v * 100) + "%");
                }
                return true;
            }
        });
        stage.setOnTouchListener((v, ev) -> {
            boolean r = gd.onTouchEvent(ev);
            int a = ev.getActionMasked();
            if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && boost) {
                boost = false;
                Player.speed = speedBeforeBoost;
                Player.applySpeed();
                say(speedLabel(Player.speed));
            }
            return r;
        });
    }

    /** Hands the picture to the Player and learns the video's shape; called whenever something that matters changes. */
    private void wirePlayer() {
        if (readyCb == null) readyCb = () -> { attach(); shape(); };
        Player.onReady = readyCb;
        try {
            if (Player.mp != null) Player.mp.setOnVideoSizeChangedListener((m, w, hh) -> { if (w > 0 && hh > 0 && stage != null) { stage.vw = w; stage.vh = hh; stage.requestLayout(); } });
        } catch (Exception ignored) {}
        shape();
        attach();
    }

    private void shape() {
        try {
            if (Player.mp != null && Player.ready && stage != null) {
                int w = Player.mp.getVideoWidth(), hh = Player.mp.getVideoHeight();
                if (w > 0 && hh > 0) { stage.vw = w; stage.vh = hh; stage.requestLayout(); }
            }
        } catch (Exception ignored) {}
    }

    private void attach() {
        try {
            if (!audioMode && Player.mp != null && surf != null && surf.getHolder().getSurface().isValid()) Player.mp.setDisplay(surf.getHolder());
        } catch (Exception e) { Dbg.w("Media", "could not attach the picture: " + e); }
    }

    private void toggleOrient() {
        boolean land = landscape();
        setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        Toast.makeText(this, land ? "Upright. Long-press Rotate to follow the phone." : "On its side. Long-press Rotate to follow the phone.", Toast.LENGTH_SHORT).show();
    }

    private static String speedLabel(float s) { return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "x"; }

    // ------------------------------------------------------------------ notes (unchanged in this step)
    private long nowMs() {
        return curKind.isEmpty() || !Player.has(item) ? -1 : (long) (Player.pos() * 1000);
    }

    private void note(int entryId) {
        long ms = nowMs();
        saveMediaPos();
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
            c.setBackground(round(MainActivity.CARD, 18));
            String first = !e.title.isEmpty() ? e.title : e.body.trim().split("\n")[0];
            if (first.isEmpty()) first = "Untitled note";
            TextView t = text(first, 15, MainActivity.TXT, true);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(t);
            String rest = e.title.isEmpty() ? "" : e.body.trim().replace('\n', ' ');
            if (!rest.isEmpty()) {
                TextView b2 = text(rest, 13, MainActivity.SUB, false);
                b2.setMaxLines(2);
                b2.setEllipsize(TextUtils.TruncateAt.END);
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

    // ------------------------------------------------------------------ small helpers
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
        t.setBackground(round(primary ? Ds.ORANGE : MainActivity.CARD2, 18));
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int hgt, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hgt);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }
}
