package com.taiyeb.daysleft;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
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
    private boolean dragging, boost, dark;
    private float speedBeforeBoost = 1f;
    private long hideAt;

    private Stage stage;
    private SurfaceView surf;
    private FrameLayout ctl;
    private TextView playBtn, timeL, durL, speedChip, flash;
    private View bgChip, pinChip, notesChip, lockBtn;
    private android.widget.ImageView playIcon, fsIcon;
    private boolean locked, fs, inPip;
    private MarkBar bar;
    private Runnable doneCb;
    private LinearLayout notes;
    private Runnable readyCb;
    private Zoomable zoom;
    private View grabV, titleV;
    private LinearLayout seekRow;        // upright: the seek bar lives under the picture, so nothing covers it
    private TranscriptView tv;           // the transcript of the video screen (fills the room under the picture)
    private NoteBar nb;                  // the slim note bar at the bottom
    private boolean pausedByNote;
    private boolean theater, split;     // landscape: false = picture and transcript side by side, true = the picture alone
    private final Transcript emptyTr = new Transcript();

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (bar != null && !dragging) {
                int d = (int) Player.dur(), p = (int) Player.pos();
                bar.setMax(Math.max(1, d));
                bar.setProgress(p);
                if (audioMode) timeL.setText(fmt(p) + " / " + fmt(d));
                else { timeL.setText(fmt(p)); durL.setText(fmt(d)); }
            }
            tickTranscript();
            if (playBtn != null) playBtn.setText(label(Player.isPlaying()));
            if (playIcon != null) playIcon.setImageDrawable(Ic.d(MediaActivity.this, Player.isPlaying() ? "pause" : "play", Ds.INK));
            if (!audioMode && ctl != null && ctl.getVisibility() == View.VISIBLE && Player.isPlaying() && !dragging && System.currentTimeMillis() > hideAt) ctl.setVisibility(View.GONE);
            h.postDelayed(this, 300);
        }
    };

    private String label(boolean playing) { return playing ? "Pause" : "Play"; }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static String fmt(int s) {
        s = Math.max(0, s);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    private boolean landscape() { return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }

    /** A seek bar that shows where notes (white) and bookmarks (amber) were taken in the file that is playing. */
    private static final class MarkBar extends SeekBar {
        int[] notes = new int[0], marks = new int[0];   // seconds
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float d;

        MarkBar(android.content.Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }

        @Override protected synchronized void onDraw(android.graphics.Canvas cv) {
            super.onDraw(cv);
            int max = getMax();
            if (max <= 1) return;
            float l = getPaddingLeft() + d * 2, w = getWidth() - getPaddingLeft() - getPaddingRight() - d * 4, cy = getHeight() / 2f;
            for (int pass = 0; pass < 2; pass++) {
                int[] a = pass == 0 ? notes : marks;
                p.setColor(pass == 0 ? 0xFFFFFFFF : 0xFFFFC107);
                for (int sec : a) {
                    float x = l + w * Math.min(1f, sec / (float) max);
                    cv.drawRoundRect(x - d * 1.5f, cy - d * 8, x + d * 1.5f, cy + d * 8, d, d, p);
                }
            }
        }
    }

    // ------------------------------------------------------------------ the picture area
    /** Black area for the video: full width at the video's own shape (capped), or the whole screen on its side. */
    private static final class Stage extends FrameLayout {
        int vw = 16, vh = 9, maxH = 1 << 20, fixedH;
        boolean full;
        View picture;

        Stage(android.content.Context c) { super(c); setBackgroundColor(0xFF000000); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), hh;
            if (full) hh = MeasureSpec.getSize(hs);
            else if (fixedH > 0) hh = fixedH;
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
        dark = dk;
        Ds.apply(dk);
        MainActivity.refreshTokens();
        setTheme(dk ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        item = Learn.item(this, getIntent().getIntExtra("id", -1));
        if (item == null) { finish(); return; }
        if (Learn.youtubeOnly(item)) {   // a YouTube link: its own screen (the video plays in YouTube's player, with the transcript under it)
            startActivity(new Intent(this, YoutubeActivity.class).putExtras(getIntent()));
            finish();
            return;
        }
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
        doneCb = this::autoNext;
        Player.onComplete = doneCb;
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

    @Override protected void onResume() { super.onResume(); paintNotes(); refreshMarks(); attach(); }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (readyCb != null && Player.onReady == readyCb) Player.onReady = null;
        if (doneCb != null && Player.onComplete == doneCb) Player.onComplete = null;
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
        trKey = "";
        if (!m.k.equals("l") && trOn()) TranscribeService.start(this, item.id, m.u, 0);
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
        for (Media m : f.media) if (m.u.equals(curUri) && m.k.equals(curKind)) { m.pos = pos; if (pos > 0) f.played = System.currentTimeMillis(); Learn.upsert(this, f); return; }
    }

    // ------------------------------------------------------------------ the screen
    private void build() {
        grabV = null; titleV = null; seekRow = null; zoom = null; tv = null; nb = null; subView = null; tbox = null; ttext = null; tscroll = null; tfind = null; tstat = null; tver = -1; tcur = -1; bar = null; playBtn = null; playIcon = null; fsIcon = null; lockBtn = null; timeL = null; durL = null; ctl = null; stage = null; surf = null; notes = null; flash = null;
        boolean video = !audioMode;
        boolean full = video && (landscape() || fs || inPip);
        split = video && landscape() && !theater && !fs && !inPip;
        getWindow().getDecorView().setSystemUiVisibility(full ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN : 0);
        if (video) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (video) {
            Player.open(this, item);
            buildStage(full);
        }
        if (split) { buildSplit(); return; }
        if (full) { setContentView(stage); wirePlayer(); return; }
        if (video) { buildWatch(); return; }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(MainActivity.BG);
        sv.setFillViewport(true);
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        // the picture stays at the top while the transcript and notes scroll under it (so you can write and watch at once)
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(MainActivity.BG);
        outer.setFitsSystemWindows(true);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (video) outer.addView(stage, new LinearLayout.LayoutParams(-1, -2));
        outer.addView(sv, new LinearLayout.LayoutParams(-1, video ? 0 : -1, video ? 1f : 0f));
        setContentView(outer);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), video ? dp(10) : dp(36), dp(16), dp(24));
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));

        if (!video) {
            TextView back = text("Back", 16, MainActivity.SUB, true);
            back.setPadding(0, dp(6), dp(24), dp(10));
            back.setOnClickListener(v -> finish());
            body.addView(back);
        }
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(text(item.title, video ? 18 : 22, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.ImageView pinB = Ic.view(this, "pin", 22, item.pinned ? Ds.ORANGE : MainActivity.SUB);
        pinB.setContentDescription("Pin to Continue");
        pinB.setPadding(dp(8), dp(8), dp(8), dp(8));
        pinB.setOnClickListener(v -> { togglePin(); pinB.setImageDrawable(Ic.d(this, "pin", item.pinned ? Ds.ORANGE : MainActivity.SUB)); });
        if (!video) titleRow.addView(pinB, new LinearLayout.LayoutParams(dp(40), dp(40)));
        body.addView(titleRow, lp(-1, -2, 0, video ? 6 : 14, 0, 4));
        if (!video) body.addView(text("Tutorial" + (item.url.isEmpty() ? "" : " · " + Learn.hostOf(item.url)), 13, MainActivity.SUB, false));
        if (video) {   // the actions that used to crowd the picture
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            hs.addView(row);
            addChips(row, false);
            body.addView(hs, lp(-1, -2, 0, 2, 0, 8));
        }

        if (curKind.equals("a")) audioPanel(body);
        else if (video) body.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(8)));
        else body.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(12)));

        if (!curKind.isEmpty() && !curKind.equals("l")) transcriptPanel(body);

        notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        body.addView(notes, lp(-1, -2, 0, 22, 0, 0));
        paintNotes();
        playlist(body);   // last: the transcript and the notes are what you came for
        if (video) wirePlayer();
    }

    // ------------------------------------------------------------------ the watch screen (a video, upright)
    /** The video leads; everything else is quiet: title with a "..." menu, the transcript takes the room that is left, one slim note bar. */
    private void buildWatch() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(MainActivity.BG);
        NoteBar.fitInsets(outer);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        outer.addView(stage, new LinearLayout.LayoutParams(-1, -2));
        if (seekRow != null) outer.addView(seekRow, new LinearLayout.LayoutParams(-1, dp(30)));
        grabV = new Grabber(this, false, new Grabber.Host() {
            @Override public int size() { return stage.getHeight(); }
            @Override public void set(int px) {
                int sh = getResources().getDisplayMetrics().heightPixels;
                stage.fixedH = Math.max(dp(160), Math.min((int) (sh * 0.66f), px));
                stage.requestLayout();
            }
            @Override public void done(int px, boolean tap) {
                int sh = getResources().getDisplayMetrics().heightPixels;
                if (tap) stage.fixedH = stage.fixedH > 0 ? 0 : (int) (sh * 0.4f);   // tap: natural size <-> big
                stage.requestLayout();
                Store.setNum(MediaActivity.this, "mdStagePct", stage.fixedH <= 0 ? -1 : Math.round(stage.fixedH * 100f / sh));
            }
        });
        outer.addView(grabV, new LinearLayout.LayoutParams(-1, dp(18)));
        pane(outer, true);
        setContentView(outer);
        refreshMarks();
        wirePlayer();
        tickTranscript();
    }

    /** Landscape: the picture takes the big left part (text, visuals, a whiteboard stay readable), the transcript and the note bar sit beside it. */
    private void buildSplit() {
        LinearLayout row = new LinearLayout(this);
        row.setBackgroundColor(MainActivity.BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        NoteBar.fitInsets(row);
        final int sw = getResources().getDisplayMetrics().widthPixels;
        final int maxW = Math.max((int) (sw * 0.35f), sw - dp(16) - dp(320));   // the side panel never gets narrower than 320 dp, so its buttons and note box keep their shape
        row.addView(stage, new LinearLayout.LayoutParams(Math.min(maxW, sw * Math.max(35, Math.min(80, Store.num(this, "mdSplitPct", 62))) / 100), -1));
        row.addView(new Grabber(this, true, new Grabber.Host() {
            @Override public int size() { return stage.getWidth(); }
            @Override public void set(int px) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) stage.getLayoutParams();
                lp.width = Math.max((int) (sw * 0.35f), Math.min(maxW, px));
                stage.setLayoutParams(lp);
            }
            @Override public void done(int px, boolean tap) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) stage.getLayoutParams();
                if (tap) { lp.width = Math.min(maxW, sw * (lp.width > sw * 0.7f ? 62 : 78) / 100); stage.setLayoutParams(lp); }
                Store.setNum(MediaActivity.this, "mdSplitPct", Math.round(lp.width * 100f / sw));
            }
        }), new LinearLayout.LayoutParams(dp(16), -1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(0, dp(8), 0, 0);
        pane(right, false);
        row.addView(right, new LinearLayout.LayoutParams(0, -1, 1f));
        setContentView(row);
        refreshMarks();
        wirePlayer();
        tickTranscript();
    }

    private void toggleTheater() { theater = !theater; build(); }

    /** Title row (upright only), transcript filling the room, one slim note bar. */
    private void pane(LinearLayout outer, boolean withTitle) {
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(dp(16), dp(4), dp(6), 0);
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(item.title, 16, MainActivity.TXT, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(t);
        if (item.media.size() > 1) {
            Media m = item.media.get(item.mcur);
            TextView sub = text((item.mcur + 1) + " of " + item.media.size() + " · " + (m.n.isEmpty() ? Learn.hostOf(m.u) : m.n), 12, MainActivity.SUB, false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            names.addView(sub);
        }
        titleRow.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        if (item.media.size() > 1) titleRow.addView(MoreSheet.pill(this, "list_video", (item.mcur + 1) + "/" + item.media.size(), this::filesSheet), lp(-2, dp(34), 0, 0, 4, 0));
        if (withTitle && !audioMode) {   // full screen sits beside the three dots, not on the picture
            android.widget.ImageView fsT = Ic.view(this, "maximize", 20, MainActivity.TXT);
            fsT.setPadding(dp(10), dp(10), dp(10), dp(10));
            fsT.setContentDescription("Full screen");
            fsT.setOnClickListener(v -> enterFs());
            android.widget.ImageView lkT = Ic.view(this, "lock", 20, MainActivity.TXT);
            lkT.setPadding(dp(10), dp(10), dp(10), dp(10));
            lkT.setContentDescription("Lock the screen");
            lkT.setOnClickListener(v -> lockScreen());
            titleRow.addView(lkT, new LinearLayout.LayoutParams(dp(40), dp(44)));
            titleRow.addView(fsT, new LinearLayout.LayoutParams(dp(40), dp(44)));
        }
        android.widget.ImageView more = Ic.view(this, "ellipsis_vertical", 22, MainActivity.TXT);
        more.setPadding(dp(10), dp(10), dp(10), dp(10));
        more.setContentDescription("More");
        more.setOnClickListener(v -> openMore());
        titleRow.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));
        if (withTitle) { titleV = titleRow; outer.addView(titleRow, new LinearLayout.LayoutParams(-1, -2)); }
        if (!curKind.isEmpty() && !curKind.equals("l")) {
            tv = new TranscriptView(this, new TranscriptView.Host() {
                @Override public double pos() { return testPos >= 0 ? testPos : Player.pos(); }
                @Override public void seek(double sec) { Player.seekMs((int) (sec * 1000)); if (!Player.isPlaying()) Player.play(MediaActivity.this); }
                @Override public void bookmark(double sec) { saveQuickNote("", (long) (sec * 1000), true); }
                @Override public void useInNote(double sec, String text) { if (nb != null) nb.write(0, (long) (sec * 1000), text); }
                @Override public boolean dark() { return dark; }
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, 0, 1f);
            tp.setMargins(dp(12), 0, dp(12), 0);
            outer.addView(tv, tp);
        } else outer.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1f));
        nb = new NoteBar(this, new NoteBar.Host() {
            @Override public double pos() { return testPos >= 0 ? testPos : Player.pos(); }
            @Override public void pauseForNote() {
                pausedByNote = Player.isPlaying() && Store.flag(MediaActivity.this, "mdNotePause", true);
                if (pausedByNote) Player.pause(MediaActivity.this);
            }
            @Override public void resumeAfterNote() { if (pausedByNote && !isFinishing()) Player.play(MediaActivity.this); pausedByNote = false; }
            @Override public void save(String text, long ms) { saveQuickNote(text, ms, false); }
            @Override public void bookmark() { saveQuickNote("", nowMs(), true); }
            @Override public void edit(int id, String text) { updateNote(id, text); }
            @Override public void list() { notesSheet(); }
            @Override public int count() { return noteCount(); }
            @Override public void mode(boolean writing) { writingMode(writing); }
        });
        outer.addView(nb, new LinearLayout.LayoutParams(-1, -2));
    }

    /** While you write: the picture stays (at its natural size), the title, handle and transcript step aside, so the note box and the picture are both visible above the keyboard. */
    private void writingMode(boolean w) {
        if (tv != null) tv.setVisibility(w && !split ? View.GONE : View.VISIBLE);   // upright the room is needed; beside the picture the transcript stays
        if (titleV != null) titleV.setVisibility(w ? View.GONE : View.VISIBLE);
        if (grabV != null) grabV.setVisibility(w ? View.GONE : View.VISIBLE);
        if (stage != null && !split && !stage.full) {
            int pct = Store.num(this, "mdStagePct", 40);
            stage.fixedH = w || pct <= 0 ? 0 : getResources().getDisplayMetrics().heightPixels * pct / 100;
            stage.requestLayout();
        }
    }

    private int noteCount() {
        int n = 0;
        for (Entry e : Journal.all(this)) if (e.book == item.id && e.quote.isEmpty()) n++;
        return n;
    }

    private void updateNote(int id, String t) {
        for (Entry e : Journal.all(this)) if (e.id == id) { if (e.title.isEmpty()) e.body = t; else e.title = t; Journal.put(this, e); break; }
        Toast.makeText(this, "Note updated", Toast.LENGTH_SHORT).show();
        refreshMarks();
    }

    private static String onOff(boolean b) { return b ? "On" : "Off"; }

    /** The "..." menu: everything that is not needed every second, in one tidy list. */
    private void openMore() {
        keepShown();
        boolean full = tv == null;
        boolean bg = Store.flag(this, "mdBg", true), sub = Store.flag(this, "mdSub", true), tr = trOn();
        java.util.List<MoreSheet.Row> r = MoreSheet.rows();
        r.add(new MoreSheet.Row("gauge", "Speed", speedLabel(Player.speed), false, this::speedSheet));
        if (zoom != null && zoom.zoomed()) r.add(new MoreSheet.Row("maximize", "Reset zoom", String.format(java.util.Locale.US, "%.1fx", zoom.zoom()), true, () -> zoom.reset()));
        if (!curKind.isEmpty() && !curKind.equals("l")) r.add(new MoreSheet.Row("layout_list", "Transcript", onOff(tr), tr, () -> {
            boolean on = !trOn();
            Store.setFlag(this, "trOn_" + item.id, on);
            if (on) TranscribeService.start(this, item.id, curUri, Player.dur()); else TranscribeService.stop(this);
            tickTranscript();
        }));
        if (!audioMode) r.add(new MoreSheet.Row("captions", "Subtitles in full screen", onOff(sub), sub, () -> Store.setFlag(this, "mdSub", !Store.flag(this, "mdSub", true))));
        r.add(new MoreSheet.Row("headphones", "Keep playing in the background", onOff(bg), bg, () -> Store.setFlag(this, "mdBg", !Store.flag(this, "mdBg", true))));
        r.add(new MoreSheet.Row("pin", "Pin to Continue", onOff(item.pinned), item.pinned, this::togglePin));
        if (item.media.size() > 1) r.add(new MoreSheet.Row("list_video", "Files in this item", String.valueOf(item.media.size()), false, this::filesSheet));
        r.add(new MoreSheet.Row("notebook_pen", "Notes and bookmarks", String.valueOf(noteCount()), false, this::notesSheet));
        if (full) r.add(new MoreSheet.Row("pen_line", "Write a note", "", false, this::noteDialog));
        if (!audioMode && Build.VERSION.SDK_INT >= 26 && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
            r.add(new MoreSheet.Row("picture_in_picture_2", "Picture in picture", "", false, this::enterPip));
        if (!audioMode) r.add(new MoreSheet.Row("lock", "Lock the screen", "", false, this::lockScreen));
        if (!audioMode && landscape()) r.add(new MoreSheet.Row(theater ? "minimize" : "maximize", theater ? "Show the transcript" : "Picture only", "", false, this::toggleTheater));
        if (!audioMode) r.add(landscape() ? new MoreSheet.Row("rotate_cw", "Rotate", "", false, this::toggleOrient) : new MoreSheet.Row("maximize", "Full screen", "", false, this::enterFs));
        MoreSheet.show(this, dark, "Options", r);
    }

    private void speedSheet() {
        java.util.List<MoreSheet.Row> r = MoreSheet.rows();
        for (float sp : SPEEDS) {
            boolean on = Math.abs(sp - Player.speed) < 0.01f;
            r.add(new MoreSheet.Row("gauge", speedLabel(sp), on ? "Now" : "", on, () -> {
                Player.speed = sp;
                Player.applySpeed();
                if (speedChip != null) speedChip.setText(speedLabel(sp));
                say(speedLabel(sp));
            }));
        }
        MoreSheet.show(this, dark, "Speed", r);
    }

    private void filesSheet() {
        java.util.List<MoreSheet.Row> r = MoreSheet.rows();
        for (int i = 0; i < item.media.size(); i++) {
            final int idx = i;
            Media m = item.media.get(i);
            boolean now = m.u.equals(curUri) && m.k.equals(curKind);
            String name = m.n.isEmpty() ? Learn.hostOf(m.u) : m.n;
            String val = m.k.equals("l") ? "Open" : now ? "Playing" : m.pos > 5 ? fmt(m.pos) : "";
            r.add(new MoreSheet.Row(m.k.equals("v") ? "monitor_play" : m.k.equals("a") ? "headphones" : "link", name, val, now, () -> openMedia(idx)));
        }
        MoreSheet.show(this, dark, "In this item", r);
    }

    /** Plays another file of the item, or opens a link. */
    private void openMedia(int idx) {
        Media m = item.media.get(idx);
        if (m.k.equals("l")) {
            if (YoutubeCaptions.idOf(m.u) != null) { saveMediaPos(); startActivity(new Intent(this, YoutubeActivity.class).putExtra("id", item.id).putExtra("mi", idx)); return; }
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(m.u))); }
            catch (Exception e) { Toast.makeText(this, "Can't open that link", Toast.LENGTH_SHORT).show(); }
            return;
        }
        if (m.u.equals(curUri) && m.k.equals(curKind)) return;
        select(idx, true);
        audioMode = !curKind.equals("v");
        Player.playWhenOpened();
        build();
    }

    private void notesSheet() {
        java.util.List<Entry> mine = new java.util.ArrayList<>();
        for (Entry e : Journal.all(this)) if (e.book == item.id && e.quote.isEmpty()) mine.add(e);
        mine.sort((x, y) -> Long.compare(x.audioMs, y.audioMs));
        NotesDialog.show(this, dark, mine, this::jumpTo, this::editNote);
    }

    private void editNote(Entry e) {
        String text = e.body.isEmpty() ? e.title : e.body;
        if (nb != null) nb.write(e.id, e.audioMs, text);
        else { editId = e.id; stampMs = e.audioMs; draft = text; paintNotes(); }
    }

    private void audioPanel(LinearLayout root) {
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        mid.setPadding(0, dp(28), 0, dp(20));
        root.addView(mid, lp(-1, -2, 0, 0, 0, 0));
        Player.open(this, item);
        bar = new MarkBar(this);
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
            String icon = m.k.equals("v") ? "monitor_play" : m.k.equals("a") ? "headphones" : "link";
            String name = m.n.isEmpty() ? Learn.hostOf(m.u) : m.n;
            r.addView(Ic.view(this, icon, 18, now ? Ds.ORANGE : MainActivity.SUB), lp(dp(18), dp(18), 0, 0, 12, 0));
            LinearLayout nm = new LinearLayout(this);
            nm.setOrientation(LinearLayout.VERTICAL);
            TextView t = text(name, 15, now ? Ds.ORANGE : MainActivity.TXT, true);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            nm.addView(t);
            if (!m.k.equals("l") && m.pos > 5 && !now) nm.addView(text("Continue from " + fmt(m.pos), 12, MainActivity.SUB, false));
            r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));
            r.addView(text(m.k.equals("l") ? "Open" : now ? "Playing" : "Play", 13, Ds.ORANGE, true));
            r.setOnClickListener(v -> openMedia(idx));
            root.addView(r, lp(-1, -2, 0, 0, 0, 8));
        }
    }

    // ------------------------------------------------------------------ the video stage and its controls
    private void buildStage(boolean full) {
        stage = new Stage(this);
        stage.full = full;
        stage.maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.42f);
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
        zoom = new Zoomable(this, stage, surf);
        zoom.onChange(z -> say(z <= 1.001f ? "Fit" : String.format(java.util.Locale.US, "%.1fx", z)));
        int pct = Store.num(this, "mdStagePct", 40);
        if (!full && pct > 0) stage.fixedH = getResources().getDisplayMetrics().heightPixels * pct / 100;
        buildControls(full);
        stage.addView(ctl, new FrameLayout.LayoutParams(-1, -1));
        subView = null;
        if (full && !split) {
            subView = text("", 17, 0xFFFFFFFF, true);
            subView.setGravity(Gravity.CENTER);
            subView.setPadding(dp(14), dp(7), dp(14), dp(7));
            subView.setBackground(round(0xB3000000, 10));
            subView.setVisibility(View.GONE);
            FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            sp.leftMargin = sp.rightMargin = dp(48);
            sp.bottomMargin = dp(30);
            stage.addView(subView, sp);
        }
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
        TextView t = text(s, 13, chipDark ? 0xFFFFFFFF : MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), 0, dp(14), 0);
        t.setBackground(round(chipDark ? 0x99333333 : MainActivity.CARD, 16));
        return t;
    }

    /** A small round-cornered icon button for the player's dark controls. */
    private LinearLayout ibtn(String icon, String desc) {
        LinearLayout t = new LinearLayout(this);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(chipDark ? 0x99333333 : MainActivity.CARD, 16));
        t.addView(Ic.view(this, icon, 18, chipDark ? 0xFFFFFFFF : MainActivity.TXT));
        t.setContentDescription(desc);
        return t;
    }

    private android.widget.ImageView ibtnIcon(String icon) {
        android.widget.ImageView v = Ic.view(this, icon, 26, 0xFFFFFFFF);
        v.setPadding(dp(8), dp(8), dp(8), dp(8));
        return v;
    }

    private TextView glyph(String s, int sp) {
        TextView t = text(s, sp, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void buildControls(boolean full) {
        ctl = new FrameLayout(this);
        ctl.setBackgroundColor(0x55000000);

        // top: back, title, then the buttons that belong to this size of screen
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), full ? dp(10) : dp(4), dp(10), 0);
        android.widget.ImageView back = ibtnIcon("chevron_left");
        back.setOnClickListener(v -> goBack());
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = text(item.title, 15, 0xFFFFFFFF, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        title.setVisibility(full ? View.VISIBLE : View.INVISIBLE);
        chipDark = true;
        // the few that matter stay on the picture: files, subtitles (picture only), lock, rotate, picture only / full screen, more
        if (full && item.media.size() > 1) top.addView(MoreSheet.pill(this, "list_video", (item.mcur + 1) + "/" + item.media.size(), this::filesSheet), lp(-2, dp(36), 0, 0, 6, 0));
        if (full && !split) {
            View cc = ibtn("captions", "Subtitles");
            paintCc(cc);
            cc.setOnClickListener(v -> { Store.setFlag(this, "mdSub", !Store.flag(this, "mdSub", true)); paintCc(cc); keepShown(); });
            top.addView(cc, lp(dp(40), dp(36), 0, 0, 6, 0));
        }
        View lockB = ibtn("lock", "Lock the screen");
        lockB.setOnClickListener(v -> lockScreen());
        top.addView(lockB, lp(dp(40), dp(36), 0, 0, 6, 0));
        if (full) {
            View rot = ibtn("rotate_cw", "Rotate");
            rot.setOnClickListener(v -> toggleOrient());
            rot.setOnLongClickListener(v -> { forcedLand = false; setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); Toast.makeText(this, "Turning follows the phone", Toast.LENGTH_SHORT).show(); return true; });
            top.addView(rot, lp(dp(40), dp(36), 0, 0, 6, 0));
        }
        boolean fsOut = landscape() ? theater : fs;
        View fsb = ibtn(fsOut ? "minimize" : "maximize", landscape() ? (theater ? "Show the transcript" : "Picture only") : fs ? "Exit full screen" : "Full screen");
        fsb.setOnClickListener(v -> { if (landscape()) toggleTheater(); else if (fs) exitFs(); else enterFs(); });
        if (full) top.addView(fsb, lp(dp(40), dp(36), 0, 0, 6, 0));
        if (full) {
            View mo = ibtn("ellipsis_vertical", "More");
            mo.setOnClickListener(v -> openMore());
            top.addView(mo, new LinearLayout.LayoutParams(dp(40), dp(36)));
        }
        ctl.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // centre: -10, play / pause, +10
        LinearLayout mid = new LinearLayout(this);
        mid.setGravity(Gravity.CENTER);
        TextView b10 = glyph("−10", 16), f10 = glyph("+10", 16);
        b10.setOnClickListener(v -> { skip(-10); keepShown(); });
        f10.setOnClickListener(v -> { skip(10); keepShown(); });
        playBtn = null;
        playIcon = Ic.view(this, Player.isPlaying() ? "pause" : "play", 30, Ds.INK);
        playIcon.setPadding(dp(19), dp(19), dp(19), dp(19));
        playIcon.setBackground(round(Ds.ORANGE, 40));
        playIcon.setContentDescription("Play or pause");
        playIcon.setOnClickListener(v -> { Player.toggle(this); keepShown(); });
        mid.addView(b10, new LinearLayout.LayoutParams(dp(72), dp(56)));
        mid.addView(playIcon, new LinearLayout.LayoutParams(dp(68), dp(68)));
        mid.addView(f10, new LinearLayout.LayoutParams(dp(72), dp(56)));
        ctl.addView(mid, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // bottom: speed and background chips, then time - seek bar - length
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.VERTICAL);
        bot.setPadding(dp(14), 0, dp(14), dp(6));
        if (full) {
            LinearLayout chips = new LinearLayout(this);
            chips.setGravity(Gravity.END);
            addChips(chips, true);
            bot.addView(chips);
        }
        LinearLayout seek = new LinearLayout(this);
        seek.setGravity(Gravity.CENTER_VERTICAL);
        timeL = text("0:00", 12, 0xFFFFFFFF, true);
        durL = text("0:00", 12, 0xFFFFFFFF, true);
        bar = new MarkBar(this);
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
        if (full) { bot.addView(seek); ctl.addView(bot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)); }
        else {   // like Reels and YouTube: time and bar sit under the picture and stay there
            seekRow = seek;
            seekRow.setPadding(dp(14), 0, dp(14), 0);
            seekRow.setBackgroundColor(MainActivity.BG);
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(Ds.LINE));
            timeL.setTextColor(MainActivity.SUB);
            durL.setTextColor(MainActivity.SUB);
        }
        if (locked || inPip) ctl.setVisibility(View.GONE);
        keepShown();
    }

    private boolean chipDark = true;

    private void paintCc(View cc) {
        boolean on = Store.flag(this, "mdSub", true);
        cc.setBackground(round(on ? 0x99F55313 : 0x99333333, 16));
    }

    /** On the picture in full screen: only speed and a bookmark. The rest is in the "..." menu. */
    private void addChips(LinearLayout row, boolean onPicture) {
        chipDark = onPicture;
        speedChip = chip(speedLabel(Player.speed));
        speedChip.setContentDescription("Speed");
        speedChip.setOnClickListener(v -> { speedSheet(); keepShown(); });
        View mark = ibtn("bookmark", "Bookmark this moment");
        mark.setOnClickListener(v -> { saveQuickNote("", nowMs(), true); keepShown(); });
        row.addView(speedChip, lp(-2, dp(36), 0, 0, 6, 0));
        row.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(36)));
    }

    private void keepShown() {
        if (ctl == null || locked || inPip) return;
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
            @Override public boolean onDoubleTap(MotionEvent e) { if (zoom != null && zoom.zoomed()) { zoom.reset(); return true; } skip(e.getX() < stage.getWidth() / 2f ? -10 : 10); return true; }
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
                if (zoom != null && zoom.zoomed()) { zoom.pan(dx, dy); return true; }   // zoomed in: a drag moves the picture
                if (e1 == null || Math.abs(e2.getY() - e1.getY()) < Math.abs(e2.getX() - e1.getX()) || stage.getHeight() == 0) return false;
                float delta = (e1.getY() - e2.getY()) / stage.getHeight();
                if (e1.getX() < stage.getWidth() / 2f) {
                    float b = Math.max(0.03f, Math.min(1f, start[0] + delta));
                    android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = b;
                    getWindow().setAttributes(lp);
                    say("Brightness " + Math.round(b * 100) + "%");
                } else {
                    AudioManager am = getSystemService(AudioManager.class);
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    float v = Math.max(0f, Math.min(1f, start[1] + delta));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * max), 0);
                    say("Volume " + Math.round(v * 100) + "%");
                }
                return true;
            }
        });
        stage.setOnTouchListener((v, ev) -> {
            if (inPip) return false;
            if (locked) { if (ev.getActionMasked() == MotionEvent.ACTION_UP) showLockBtn(); return true; }
            if (zoom != null && zoom.touch(ev)) { gd.onTouchEvent(android.view.MotionEvent.obtain(ev.getDownTime(), ev.getEventTime(), MotionEvent.ACTION_CANCEL, 0, 0, 0)); return true; }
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

    // ---- lock, full screen, picture in picture
    private void lockScreen() {
        locked = true;
        if (ctl != null) ctl.setVisibility(View.GONE);
        showLockBtn();
        Toast.makeText(this, "Screen locked. Tap the lock to unlock.", Toast.LENGTH_SHORT).show();
    }

    private final Runnable hideLockBtn = () -> { if (lockBtn != null) lockBtn.setVisibility(View.GONE); };

    /** While locked, a tap only shows this padlock for 3 seconds; tapping it unlocks. */
    private void showLockBtn() {
        if (stage == null) return;
        if (lockBtn == null) {
            LinearLayout b = new LinearLayout(this);
            b.setGravity(Gravity.CENTER);
            b.setBackground(round(0xAA000000, 28));
            b.addView(Ic.view(this, "lock", 22, 0xFFFFFFFF));
            b.setContentDescription("Unlock");
            b.setOnClickListener(v -> { locked = false; lockBtn.setVisibility(View.GONE); keepShown(); say("Unlocked"); });
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END | Gravity.CENTER_VERTICAL);
            p.rightMargin = dp(24);
            stage.addView(b, p);
            lockBtn = b;
        }
        lockBtn.setVisibility(View.VISIBLE);
        lockBtn.bringToFront();
        h.removeCallbacks(hideLockBtn);
        h.postDelayed(hideLockBtn, 3000);
    }

    private void enterFs() {
        if (stage != null && stage.vw >= stage.vh) { theater = false; forcedLand = true; setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); }   // a wide picture: turn the phone, the transcript sits beside it
        else { fs = true; build(); }
    }

    private void exitFs() {
        fs = false;
        if (landscape()) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); else build();
    }

    private void enterPip() {
        if (Build.VERSION.SDK_INT < 26 || audioMode) return;
        try {
            int w = stage != null ? stage.vw : 16, hh = stage != null ? stage.vh : 9;
            float r = Math.max(0.42f, Math.min(2.38f, w / (float) Math.max(1, hh)));
            android.app.PictureInPictureParams.Builder pb = new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(Math.round(r * 1000), 1000));
            enterPictureInPictureMode(pb.build());
        } catch (Exception e) { Toast.makeText(this, "Picture in picture is not available here", Toast.LENGTH_SHORT).show(); }
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (!audioMode && Player.isPlaying() && Store.flag(this, "mdPip", true)) enterPip();   // Home while a video plays = a small floating window
    }

    @Override public void onPictureInPictureModeChanged(boolean in, Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        inPip = in;
        if (in) { locked = false; if (ctl != null) ctl.setVisibility(View.GONE); }
        build();
    }

    private boolean forcedLand;   // we turned the screen sideways (the user did not just hold the phone that way)

    /** Back steps out of the last state: the lock, a note being written, picture-only, a turned screen, full screen; only then it leaves. */
    private void goBack() {
        if (locked) { showLockBtn(); return; }
        if (nb != null && nb.writing()) { nb.close(); return; }
        if (landscape() && theater) { toggleTheater(); return; }
        if (landscape() && forcedLand) { forcedLand = false; setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return; }
        if (fs && !landscape()) { exitFs(); return; }
        finish();
    }

    @Override public void onBackPressed() { goBack(); }

    private void toggleOrient() {
        boolean land = landscape();
        forcedLand = !land;
        setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        Toast.makeText(this, land ? "Upright. Long-press Rotate to follow the phone." : "On its side. Long-press Rotate to follow the phone.", Toast.LENGTH_SHORT).show();
    }

    private static String speedLabel(float s) { return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "x"; }

    // ------------------------------------------------------------------ notes (unchanged in this step)
    private long nowMs() {
        return curKind.isEmpty() || !Player.has(item) ? -1 : (long) (Player.pos() * 1000);
    }

    /** The full journal editor for a note (entryId 0 = new, stamped with ms, carrying the text typed so far). */
    private void note(int entryId, long ms, String body) {
        saveMediaPos();
        startActivity(new Intent(this, MainActivity.class).putExtra("noteItem", item.id).putExtra("noteEntry", entryId).putExtra("noteMs", ms)
                .putExtra("noteMedia", item.mcur + 1).putExtra("noteBody", body == null ? "" : body)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    /** Is this entry about the file that is loaded? (notes made before files were numbered belong to the first one) */
    private boolean forCurrent(Entry e) {
        if (e.audioMs < 0) return false;
        int first = -1;
        for (int i = 0; first < 0 && i < item.media.size(); i++) if (!item.media.get(i).k.equals("l")) first = i;
        return (e.media == 0 ? first : e.media - 1) == item.mcur;
    }

    /** Saves a note or a bookmark without leaving the player. */
    void saveQuickNote(String text, long ms, boolean bookmark) {
        Entry e = new Entry();
        e.book = item.id;
        e.media = item.mcur + 1;
        e.audioMs = ms;
        if (bookmark) { e.title = "Bookmark" + (ms >= 0 ? " at " + JournalUi.fmtMs(ms) : ""); e.labels.add("Bookmark"); }
        else { e.body = text.trim(); e.labels.add(Learn.catOf(item.type) == 1 ? "Tutorial" : "Tutorial"); }
        if (item.planId != 0) e.plan = item.planId;
        Journal.put(this, e);
        refreshMarks();
        paintNotes();
        Toast.makeText(this, bookmark ? "Bookmarked" + (ms >= 0 ? " at " + JournalUi.fmtMs(ms) : "") : "Note saved", Toast.LENGTH_SHORT).show();
    }

    private void refreshMarks() {
        if (nb != null) nb.refresh();
        if (bar == null) return;
        java.util.List<Integer> n = new java.util.ArrayList<>(), m = new java.util.ArrayList<>();
        for (Entry e : Journal.all(this)) if (e.book == item.id && e.quote.isEmpty() && forCurrent(e)) (e.labels.contains("Bookmark") ? m : n).add((int) (e.audioMs / 1000));
        bar.notes = new int[n.size()]; for (int i = 0; i < n.size(); i++) bar.notes[i] = n.get(i);
        bar.marks = new int[m.size()]; for (int i = 0; i < m.size(); i++) bar.marks[i] = m.get(i);
        bar.invalidate();
    }

    /** Goes to the moment (and the file) a note was taken at, and plays from there. */
    private void jumpTo(Entry e) {
        if (e.audioMs < 0) { editNote(e); return; }
        int idx = e.media > 0 ? e.media - 1 : -1;
        for (int i = 0; idx < 0 && i < item.media.size(); i++) if (!item.media.get(i).k.equals("l")) idx = i;
        if (idx < 0 || idx >= item.media.size() || item.media.get(idx).k.equals("l")) return;
        if (idx != item.mcur || !Player.has(item)) {
            select(idx, true);
            item.apos = (int) (e.audioMs / 1000);
            Learn.setAudio(this, item.id, item.apos, null);
            audioMode = !curKind.equals("v");
            Player.playWhenOpened();
            build();
        } else {
            Player.seekMs((int) e.audioMs);
            if (!Player.isPlaying()) Player.play(this);
        }
    }

    private void autoNext() {
        if (isFinishing()) return;
        for (int i = item.mcur + 1; i < item.media.size(); i++) {
            if (item.media.get(i).k.equals("l")) continue;
            saveMediaPosAt(0);
            select(i, true);
            audioMode = !curKind.equals("v");
            Player.playWhenOpened();
            build();
            return;
        }
        Toast.makeText(this, "Finished", Toast.LENGTH_SHORT).show();
        saveMediaPosAt(0);
    }

    private void saveMediaPosAt(int pos) {
        Item f = Learn.item(this, item.id);
        if (f == null) return;
        for (Media m : f.media) if (m.u.equals(curUri) && m.k.equals(curKind)) { m.pos = pos; Learn.upsert(this, f); return; }
    }

    private void togglePin() {
        Item f = Learn.item(this, item.id);
        if (f == null) return;
        f.pinned = !f.pinned;
        Learn.upsert(this, f);
        item.pinned = f.pinned;
        paintPin();
        Toast.makeText(this, f.pinned ? "Pinned. It stays in Continue on the Learn tab." : "Unpinned", Toast.LENGTH_SHORT).show();
    }

    private void paintPin() {
        if (pinChip == null) return;
        if (pinChip instanceof LinearLayout) Ic.tint((android.widget.ImageView) ((LinearLayout) pinChip).getChildAt(0), item.pinned ? 0xFFFFFFFF : chipDark ? 0xFFFFFFFF : MainActivity.TXT);
        pinChip.setBackground(round(item.pinned ? Ds.ORANGE : chipDark ? 0x99333333 : MainActivity.CARD, 16));
    }

    /** A small sheet over the picture (works on its side too): the note is stamped with the moment it was opened; the video pauses while you type. */
    private void noteDialog() {
        final long ms = nowMs();
        final boolean resume = Player.isPlaying() && Store.flag(this, "mdNotePause", true);
        if (resume) Player.pause(this);
        android.app.Dialog d = new android.app.Dialog(this, dark ? android.R.style.Theme_Material_Dialog_NoActionBar : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(18), dp(16), dp(18), dp(16));
        b.setBackground(round(MainActivity.BG, 24));
        b.addView(text(ms >= 0 ? "Note at " + JournalUi.fmtMs(ms) : "Note", 17, MainActivity.TXT, true));
        android.widget.EditText in = new android.widget.EditText(this);
        in.setHint("What matters here?");
        in.setHintTextColor(MainActivity.SUB);
        in.setTextColor(MainActivity.TXT);
        in.setTextSize(16);
        in.setMinLines(3);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
        in.setGravity(Gravity.TOP);
        in.setBackground(round(MainActivity.CARD, 16));
        in.setPadding(dp(14), dp(12), dp(14), dp(12));
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        b.addView(in, lp(-1, -2, 0, 12, 0, 0));
        LinearLayout row = new LinearLayout(this);
        TextView full = pill("Open editor", false), save = pill("Save", true);
        full.setOnClickListener(v -> { d.dismiss(); note(0, ms, in.getText().toString()); });
        save.setOnClickListener(v -> {
            if (in.getText().toString().trim().isEmpty()) { Toast.makeText(this, "Write something first", Toast.LENGTH_SHORT).show(); return; }
            saveQuickNote(in.getText().toString(), ms, false);
            d.dismiss();
        });
        row.addView(full, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        row.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
        b.addView(row, lp(-1, -2, 0, 12, 0, 0));
        d.setContentView(b);
        d.setOnDismissListener(x -> { if (resume && !isFinishing()) Player.play(this); });
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels, dp(520)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.show();
    }

    private int editId = 0; private long stampMs = -1;
    private String draft = "";
    private boolean pausedForNote = false;

    /** Writes a note right here under the player: no other screen. The moment is taken when you start typing; the video pauses meanwhile. */
    private View composer() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.setBackground(round(MainActivity.CARD, 18));
        TextView head = text(editId != 0 ? "Edit note" + (stampMs >= 0 ? " · " + JournalUi.fmtMs(stampMs) : "") : "New note at the current moment", 12, Ds.ORANGE, true);
        c.addView(head);
        android.widget.EditText in = new android.widget.EditText(this);
        in.setHint("What matters here?");
        in.setHintTextColor(MainActivity.SUB);
        in.setTextColor(MainActivity.TXT);
        in.setTextSize(16);
        in.setMinLines(2);
        in.setGravity(Gravity.TOP);
        in.setBackground(null);
        in.setPadding(0, dp(8), 0, dp(8));
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setText(draft);
        in.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c2, int d) {}
            public void onTextChanged(CharSequence a, int b, int c2, int d) { draft = a.toString(); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        in.setOnFocusChangeListener((v, has) -> {
            if (!has) return;
            if (editId == 0 && stampMs < 0) stampMs = nowMs();
            if (!pausedForNote && Player.isPlaying() && Store.flag(this, "mdNotePause", true)) { Player.pause(this); pausedForNote = true; }
            head.setText(editId != 0 ? "Edit note" + (stampMs >= 0 ? " · " + JournalUi.fmtMs(stampMs) : "") : "Note at " + (stampMs >= 0 ? JournalUi.fmtMs(stampMs) : "this moment"));
        });
        c.addView(in, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        if (editId != 0 || !draft.isEmpty()) {
            TextView cancel = pill("Cancel", false);
            cancel.setOnClickListener(v -> { resetComposer(); paintNotes(); });
            row.addView(cancel, lp(-2, -2, 0, 0, 10, 0));
        }
        TextView save = pill(editId != 0 ? "Save changes" : "Save note", true);
        save.setOnClickListener(v -> {
            String t = draft.trim();
            if (t.isEmpty()) { Toast.makeText(this, "Write something first", Toast.LENGTH_SHORT).show(); return; }
            if (editId != 0) {
                for (Entry e : Journal.all(this)) if (e.id == editId) { if (e.title.isEmpty()) e.body = t; else e.title = t; Journal.put(this, e); break; }
                Toast.makeText(this, "Note updated", Toast.LENGTH_SHORT).show();
            } else saveQuickNote(t, stampMs >= 0 ? stampMs : nowMs(), false);
            resetComposer();
            paintNotes();
        });
        row.addView(save);
        c.addView(row, lp(-1, -2, 0, 4, 0, 0));
        return c;
    }

    private void resetComposer() {
        editId = 0; stampMs = -1; draft = "";
        android.view.View f = getCurrentFocus();
        if (f != null) { android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE); if (m != null) m.hideSoftInputFromWindow(f.getWindowToken(), 0); f.clearFocus(); }
        if (pausedForNote && !isFinishing()) Player.play(this);
        pausedForNote = false;
    }


    // ------------------------------------------------------------------ the transcript under the player
    private TextView subView;
    double testPos = -1;   // tests only: a fake playhead
    private LinearLayout tbox;
    private TextView tstat, ttext, tonoff;
    private ScrollView tscroll;
    private android.widget.EditText tfind;
    private Transcript tr;
    private String trKey = "";
    private int tver = -1, tcur = -1;
    private long tmanual;
    private int[] tStart = new int[0], tEnd = new int[0];
    private Object tSpanColor, tSpanLine, tSpanBold;

    private boolean trOn() { return Store.flag(this, "trOn_" + item.id, true); }

    private Transcript trNow() {
        if (curUri.equals(TranscribeService.liveKey) && TranscribeService.live != null) return TranscribeService.live;
        if (tr == null || !curUri.equals(trKey)) { tr = TranscribeService.load(this, item.id, curUri); trKey = curUri; tver = -1; }
        return tr;
    }

    private void transcriptPanel(LinearLayout body) {
        tbox = new LinearLayout(this);
        tbox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = text("TRANSCRIPT", 12, MainActivity.SUB, true);
        h.setLetterSpacing(0.08f);
        head.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));
        tstat = text("", 12, Ds.ORANGE, true);
        head.addView(tstat, lp(-2, -2, 0, 0, 10, 0));
        tonoff = text(trOn() ? "On" : "Off", 13, trOn() ? Ds.ORANGE : MainActivity.SUB, true);
        tonoff.setPadding(dp(10), dp(4), dp(4), dp(4));
        tonoff.setContentDescription("Transcript on or off");
        tonoff.setOnClickListener(v -> {
            boolean on = !trOn();
            Store.setFlag(this, "trOn_" + item.id, on);
            if (on) TranscribeService.start(this, item.id, curUri, Player.dur()); else TranscribeService.stop(this);
            tonoff.setText(on ? "On" : "Off");
            tonoff.setTextColor(on ? Ds.ORANGE : MainActivity.SUB);
            tver = -1; tickTranscript();
        });
        head.addView(tonoff);
        tbox.addView(head, lp(-1, -2, 4, 6, 0, 8));
        tfind = new android.widget.EditText(this);
        tfind.setHint("Find in the transcript");
        tfind.setHintTextColor(MainActivity.SUB);
        tfind.setTextColor(MainActivity.TXT);
        tfind.setTextSize(15);
        tfind.setSingleLine(true);
        tfind.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        tfind.setBackground(round(MainActivity.CARD, 18));
        tfind.setPadding(dp(16), dp(10), dp(16), dp(10));
        tfind.setOnEditorActionListener((v, a, e) -> { findNext(); return true; });
        tbox.addView(tfind, lp(-1, -2, 0, 0, 0, 8));
        tscroll = new ScrollView(this);
        tscroll.setBackground(round(MainActivity.CARD, 18));
        ttext = text("", 16, MainActivity.TXT, false);
        ttext.setLineSpacing(dp(4), 1f);
        ttext.setPadding(dp(16), dp(14), dp(16), dp(14));
        ttext.setHint("The words appear here as they are written, around where you are.");
        ttext.setHintTextColor(MainActivity.SUB);
        tscroll.addView(ttext, new ViewGroup.LayoutParams(-1, -2));
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) { int i = lineAt(e); if (i >= 0) playFromLine(i); return true; }
            @Override public void onLongPress(MotionEvent e) { int i = lineAt(e); if (i >= 0) lineMenu(i); }
        });
        ttext.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) v.getParent().requestDisallowInterceptTouchEvent(true);
            if (ev.getActionMasked() == MotionEvent.ACTION_MOVE) tmanual = System.currentTimeMillis();
            if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) v.getParent().requestDisallowInterceptTouchEvent(false);
            return gd.onTouchEvent(ev);
        });
        tbox.addView(tscroll, new LinearLayout.LayoutParams(-1, Math.min(dp(380), (int) (getResources().getDisplayMetrics().heightPixels * 0.36f))));
        body.addView(tbox, lp(-1, -2, 0, 0, 0, 0));
        tver = -1; tcur = -1;
        tickTranscript();
    }

    private int lineAt(MotionEvent e) {
        if (ttext == null || ttext.getLayout() == null || tStart.length == 0) return -1;
        int off = ttext.getOffsetForPosition(e.getX(), e.getY());
        int lo = 0, hi = tStart.length - 1, r = -1;
        while (lo <= hi) { int m = (lo + hi) >>> 1; if (tStart[m] <= off) { r = m; lo = m + 1; } else hi = m - 1; }
        return r;
    }

    private void playFromLine(int i) {
        java.util.List<Transcript.Line> ls = trNow().snapshot();
        if (i < 0 || i >= ls.size()) return;
        tmanual = 0;
        Player.seekMs((int) (ls.get(i).s * 1000));
        if (!Player.isPlaying()) Player.play(this);
    }

    private void lineMenu(int i) {
        java.util.List<Transcript.Line> ls = trNow().snapshot();
        if (i < 0 || i >= ls.size()) return;
        Transcript.Line l = ls.get(i);
        String[] opts = {"Play from here", "Bookmark here", "Use in a note", "Copy"};
        new android.app.AlertDialog.Builder(this, dark ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle(JournalUi.fmtMs((long) (l.s * 1000))).setItems(opts, (d, w) -> {
                    if (w == 0) playFromLine(i);
                    else if (w == 1) saveQuickNote("", (long) (l.s * 1000), true);
                    else if (w == 2) { editId = 0; stampMs = (long) (l.s * 1000); draft = l.t; paintNotes(); Toast.makeText(this, "Added to the note box below", Toast.LENGTH_SHORT).show(); }
                    else { android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class); if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("transcript", l.t)); Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show(); }
                }).show();
    }

    int lastFound = -1;

    void findNext() {
        if (tv != null) { tv.findNext(); lastFound = tv.lastFound; return; }
        String q = tfind.getText().toString();
        int j = trNow().find(q, tcur);
        lastFound = j;
        if (j < 0) { Toast.makeText(this, q.trim().isEmpty() ? "Type a word to find" : "Not in what is transcribed so far", Toast.LENGTH_SHORT).show(); return; }
        playFromLine(j);
    }

    void renderTranscript(Transcript t) {
        java.util.List<Transcript.Line> ls = t.snapshot();
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        tStart = new int[ls.size()]; tEnd = new int[ls.size()];
        for (int i = 0; i < ls.size(); i++) {
            Transcript.Line l = ls.get(i);
            if (i > 0) {
                Transcript.Line p = ls.get(i - 1);
                sb.append(l.s - p.e > 3 || Transcript.windowOf(l.s) - Transcript.windowOf(p.e) > 1 ? "\n\n" : " ");
            }
            tStart[i] = sb.length();
            sb.append(l.t);
            tEnd[i] = sb.length();
        }
        ttext.setText(sb, TextView.BufferType.SPANNABLE);
        tcur = -1;
        tSpanColor = tSpanLine = tSpanBold = null;
    }

    private void markLine(int idx) {
        if (!(ttext.getText() instanceof android.text.Spannable)) return;
        android.text.Spannable sp = (android.text.Spannable) ttext.getText();
        if (tSpanColor != null) { sp.removeSpan(tSpanColor); sp.removeSpan(tSpanLine); sp.removeSpan(tSpanBold); tSpanColor = null; }
        tcur = idx;
        if (idx < 0 || idx >= tStart.length) return;
        tSpanColor = new android.text.style.ForegroundColorSpan(Ds.ORANGE);
        tSpanLine = new android.text.style.UnderlineSpan();
        tSpanBold = new android.text.style.StyleSpan(android.graphics.Typeface.BOLD);
        sp.setSpan(tSpanColor, tStart[idx], tEnd[idx], android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(tSpanLine, tStart[idx], tEnd[idx], android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(tSpanBold, tStart[idx], tEnd[idx], android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Every tick: tell the service where we are, redraw when it wrote something, underline the line being spoken, follow it. */
    void tickTranscript() {
        if (item == null || curUri.isEmpty() || curKind.equals("l") || (testPos < 0 && !Player.has(item))) return;
        double pos = testPos >= 0 ? testPos : Player.pos();
        if (trOn()) TranscribeService.poke(pos, Player.dur());
        if (subView != null) {
            String line = "";
            if (Store.flag(this, "mdSub", true) && !inPip && trOn()) { Transcript st = trNow(); int si = st.indexAt(pos); if (si >= 0) line = st.lineAt(si).t; }
            subView.setText(line);
            subView.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
            FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) subView.getLayoutParams();
            int mb = dp(ctl != null && ctl.getVisibility() == View.VISIBLE ? 74 : 26);
            if (sp.bottomMargin != mb) { sp.bottomMargin = mb; subView.setLayoutParams(sp); }
        }
        if (tv != null) {
            if (!trOn()) { tv.setStatus(""); tv.setTranscript(emptyTr); }
            else { tv.setTranscript(trNow()); tv.setStatus(TranscribeService.statusText(pos)); }
            tv.tick();
            return;
        }
        if (tbox == null || ttext == null) return;
        Transcript t = trNow();
        if (!trOn()) { tstat.setText(""); if (tver != -2) { ttext.setText(""); tver = -2; } return; }
        if (t.version != tver) { tver = t.version; renderTranscript(t); }
        tstat.setText(TranscribeService.statusText(pos));
        int idx = t.indexAt(pos);
        if (idx != tcur && idx < tStart.length) {
            markLine(idx);
            if (idx >= 0 && System.currentTimeMillis() - tmanual > 5000 && ttext.getLayout() != null) {
                int ln = ttext.getLayout().getLineForOffset(tStart[idx]);
                tscroll.smoothScrollTo(0, Math.max(0, ttext.getLayout().getLineTop(ln) - tscroll.getHeight() / 3));
            }
        }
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
        notes.addView(composer(), lp(-1, -2, 0, 0, 0, 10));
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
            c.setOnClickListener(v -> jumpTo(e));
            TextView edit = text("Edit", 13, Ds.ORANGE, true);
            edit.setPadding(dp(4), dp(6), dp(4), dp(2));
            edit.setOnClickListener(v -> { editId = e.id; stampMs = e.audioMs; draft = e.body.isEmpty() ? e.title : e.body; paintNotes(); });
            c.addView(edit);
            notes.addView(c, lp(-1, -2, 0, 0, 0, 8));
        }
        refreshMarks();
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
