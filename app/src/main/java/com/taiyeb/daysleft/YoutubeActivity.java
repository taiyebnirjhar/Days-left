package com.taiyeb.daysleft;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/**
 * A tutorial that is a YouTube link: the video plays on top (YouTube's embedded player), its transcript underneath with the spoken line
 * underlined and followed; tap a line to play from there, bookmark, find, notes stamped with the moment. The transcript comes from
 * YoutubeFetch (the video's own captions, with their times, so nothing has to be matched or guessed). Sound stops when you leave the
 * screen: YouTube does not allow background play in an embed.
 */
public class YoutubeActivity extends Activity implements TranscriptView.Host {
    private final Handler h = new Handler(Looper.getMainLooper());
    private Item item;
    private int mi;
    private String url = "", vid = "";
    private boolean dark, pip;
    private WebView web;
    private FrameLayout stage;
    private TranscriptView tv;
    private NoteBar nb;
    private View grabV, titleV;
    private Zoomable zoom;
    private int stageFixed;
    private boolean pausedByNote, theater;
    private TextView status, subView;
    private Transcript tr = new Transcript();
    private volatile double ytPos, ytDur;
    private android.widget.SeekBar seekBar;      // upright: time and bar under the picture, outside YouTube's own controls
    private TextView seekT, seekD;
    private boolean seekDrag;
    private volatile int ytState = -1, ytError;
    private volatile String fetchError = "";
    private volatile boolean fetching;
    double testPos = -1;   // tests only

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (subView != null) {
                String line = "";
                if (Store.flag(YoutubeActivity.this, "mdSub", true) && !pip) { int si = tr.indexAt(pos()); if (si >= 0) line = tr.lineAt(si).t; }
                subView.setText(line);
                subView.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (tv != null) {
                tv.setTranscript(tr);
                tv.tick();
                String s = fetching ? "Getting the transcript…" : !fetchError.isEmpty() ? fetchError : "";
                boolean embedErr = ytError == 101 || ytError == 150 || ytError == 152 || ytError == 153;
                if (embedErr && !retried) {   // once more through YouTube's privacy-enhanced embed address
                    retried = true; ytError = 0;
                    web.loadDataWithBaseURL(BASE, page(vid, (int) Math.max(startAt, ytPos), true), "text/html", "utf-8", null);
                } else if (embedErr) s = "This video can't be played here. Use Open in YouTube in the menu.";
                tv.setStatus(s);
            }
            if (seekBar != null && !seekDrag) {
                int d = (int) ytDur, p = (int) Math.min(ytPos, Math.max(d, 0));
                if (seekBar.getMax() != d) seekBar.setMax(Math.max(d, 1));
                seekBar.setProgress(p);
                seekT.setText(JournalUi.fmtMs(p * 1000L));
                seekD.setText(JournalUi.fmtMs(d * 1000L));
            }
            h.postDelayed(this, 300);
        }
    };

    class Bridge {
        @JavascriptInterface public void pos(double p, double d) { ytPos = p; ytDur = d; }
        @JavascriptInterface public void state(int s) { ytState = s; }
        @JavascriptInterface public void error(int e) { ytError = e; }
    }

    // ---- TranscriptView.Host
    @Override public double pos() { return testPos >= 0 ? testPos : ytPos; }
    @Override public boolean dark() { return dark; }
    @Override public void seek(double sec) { js("pl.seekTo(" + sec + ",true);pl.playVideo();"); }
    @Override public void bookmark(double sec) { saveNote("", (long) (sec * 1000), true); }
    @Override public void useInNote(double sec, String text) { nb.write(0, (long) (sec * 1000), text); }

    private void js(String code) {
        if (web != null) web.evaluateJavascript("try{" + code + "}catch(e){}", null);
    }

    @Override protected void onCreate(Bundle b) {
        int th = Store.num(this, "theme", 0);
        dark = th == 2 || (th == 0 && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        Ds.apply(dark);
        MainActivity.refreshTokens();
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        item = Learn.item(this, getIntent().getIntExtra("id", -1));
        mi = item == null ? -1 : Learn.ytIndex(item);
        int want = getIntent().getIntExtra("mi", -1);
        if (item != null && want >= 0 && want < item.media.size() && item.media.get(want).k.equals("l") && YoutubeCaptions.idOf(item.media.get(want).u) != null) mi = want;
        if (item == null || mi < 0) { finish(); return; }
        url = item.media.get(mi).u;
        vid = YoutubeCaptions.idOf(url);
        double start = Math.max(0, item.media.get(mi).pos);
        long goMs = getIntent().getLongExtra("goMs", -1);
        if (goMs >= 0) start = goMs / 1000.0;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        web.setBackgroundColor(0xFF000000);
        web.addJavascriptInterface(new Bridge(), "Android");
        startAt = (int) start;
        web.loadDataWithBaseURL(BASE, page(vid, startAt, false), "text/html", "utf-8", null);
        tv = new TranscriptView(this, this);
        nb = new NoteBar(this, new NoteBar.Host() {
            @Override public double pos() { return YoutubeActivity.this.pos(); }
            @Override public void pauseForNote() {
                pausedByNote = ytState == 1 && Store.flag(YoutubeActivity.this, "mdNotePause", true);
                if (pausedByNote) js("pl.pauseVideo();");
            }
            @Override public void resumeAfterNote() { if (pausedByNote && !isFinishing()) js("pl.playVideo();"); pausedByNote = false; }
            @Override public void save(String text, long ms) { saveNote(text, ms, false); }
            @Override public void bookmark() { saveNote("", (long) (pos() * 1000), true); }
            @Override public void edit(int id, String text) { updateNote(id, text); }
            @Override public void list() { notesSheet(); }
            @Override public int count() { return mine().size(); }
            @Override public void mode(boolean writing) { writingMode(writing); }
        });
        build();
        loadTranscript();
        h.post(tick);
    }

    // YouTube wants an embedding app to say who it is: the page's address is the app id (the documented way for an Android WebView)
    private static final String BASE = "https://com.taiyeb.daysleft";
    private int startAt;
    private boolean retried;

    private static String page(String id, int start, boolean nocookie) {
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{position:absolute;inset:0;width:100%;height:100%}</style></head><body><div id='p'></div>"
                + "<script src='https://www.youtube.com/iframe_api'></script><script>var pl;"
                + "function onYouTubeIframeAPIReady(){pl=new YT.Player('p',{videoId:'" + id + "',width:'100%',height:'100%'," + (nocookie ? "host:'https://www.youtube-nocookie.com'," : "") + "playerVars:{playsinline:1,fs:0,modestbranding:1,iv_load_policy:3,rel:0,enablejsapi:1,origin:'" + BASE + "',start:" + start + "},"
                + "events:{onStateChange:function(e){Android.state(e.data)},onError:function(e){Android.error(e.data)}}});}"
                + "setInterval(function(){if(pl&&pl.getCurrentTime){Android.pos(pl.getCurrentTime(),pl.getDuration());}},250);</script></body></html>";
    }

    private void loadTranscript() {
        tr = TranscribeService.load(this, item.id, url);
        if (!tr.lines.isEmpty()) return;
        fetching = true;
        final String u = url, id = vid;
        new Thread(() -> {
            YoutubeFetch.Result r = YoutubeFetch.fetch(id);
            if (r.lines != null && !r.lines.isEmpty()) {
                Transcript t = Transcript.ofCaptions(r.lines, r.length);
                TranscribeService.save(getApplicationContext(), item.id, u, t);
                tr = t;
                fetchError = "";
            } else fetchError = r.error.isEmpty() ? "No transcript for this video." : r.error;
            fetching = false;
        }, "yt-captions").start();
    }

    // ------------------------------------------------------------------ screen
    private boolean landscape() { return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(r));
        return g;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int hh, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hh);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private void detach(View v) { if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v); }

    // ---- touch lock (same as the file player): every touch on the picture is swallowed, a tap shows an unlock padlock for 3 s
    private boolean locked;
    private View lockBtn;
    private final Runnable hideLock = () -> { if (lockBtn != null) lockBtn.setVisibility(View.GONE); };

    private void unlockNow() {
        locked = false;
        if (lockOv != null && stage != null) stage.removeView(lockOv);
        lockOv = null;
        paintLocks();
    }

    // ---- lock icons show the state: an open padlock when free, a closed orange one while locked
    private final java.util.List<android.widget.ImageView> lockIcons = new java.util.ArrayList<>();

    private android.widget.ImageView trackLock(android.widget.ImageView v, int normal) {
        v.setTag(normal);
        lockIcons.add(v);
        paintLock(v);
        return v;
    }

    private void paintLock(android.widget.ImageView v) {
        int normal = v.getTag() instanceof Integer ? (Integer) v.getTag() : MainActivity.TXT;
        v.setImageDrawable(Ic.d(this, locked ? "lock" : "lock_open", locked ? Ds.ORANGE : normal));
        v.setContentDescription(locked ? "Unlock" : "Lock the screen");
    }

    private void paintLocks() { for (android.widget.ImageView v : lockIcons) paintLock(v); }

    private void toggleLock() { if (locked) unlockNow(); else lockScreen(); }

    private View lockOv;

    private void lockScreen() {
        locked = true;
        addLockOverlay();
        paintLocks();
        Toast.makeText(this, "Screen locked. Tap, then the padlock, to unlock.", Toast.LENGTH_SHORT).show();
    }

    private void addLockOverlay() {
        if (stage == null) return;
        FrameLayout ov = new FrameLayout(this);
        ov.setClickable(true);
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(0xAA000000, 28));
        b.addView(Ic.view(this, "lock", 22, Ds.ORANGE));
        b.setContentDescription("Unlock");
        b.setVisibility(View.GONE);
        b.setOnClickListener(v -> unlockNow());
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END | Gravity.CENTER_VERTICAL);
        p.rightMargin = dp(24);
        ov.addView(b, p);
        ov.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) { b.setVisibility(View.VISIBLE); h.removeCallbacks(hideLock); h.postDelayed(hideLock, 3000); }
            return true;
        });
        lockBtn = b;
        lockOv = ov;
        stage.addView(ov, new FrameLayout.LayoutParams(-1, -1));
    }

    private LinearLayout darkBtn(String icon, String desc, Runnable go) {
        LinearLayout t = new LinearLayout(this);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(0x99333333, 16));
        t.addView(Ic.view(this, icon, 18, 0xFFFFFFFF));
        t.setContentDescription(desc);
        t.setOnClickListener(v -> go.run());
        return t;
    }

    /** A small sheet for a note when only the picture is shown: stamped with the moment it was opened, the video pauses meanwhile. */
    private void noteDialog() {
        final long ms = (long) (pos() * 1000);
        final boolean resume = ytState == 1 && Store.flag(this, "mdNotePause", true);
        if (resume) js("pl.pauseVideo();");
        NoteDialog.show(this, dark, ms, t -> saveNote(t, ms, false), null, () -> { if (resume && !isFinishing()) js("pl.playVideo();"); });
    }

    private void build() {
        buildInner();
        if (nb != null && nb.writing()) writingMode(true);   // a rotation while writing keeps the writing layout
        if (locked) addLockOverlay();
    }

    private void buildInner() {
        lockIcons.clear();
        boolean split = landscape() && !theater && !pip;
        boolean full = (landscape() || pip) && !split;
        getWindow().getDecorView().setSystemUiVisibility(full ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN : 0);
        detach(web); detach(tv); detach(nb);
        stage = new FrameLayout(this);
        stage.setBackgroundColor(0xFF000000);
        stage.addView(web, new FrameLayout.LayoutParams(-1, -1));
        stage.setClipChildren(true);
        zoom = new Zoomable(this, stage, web);
        web.setOnTouchListener((v, ev) -> zoom.touch(ev));   // two fingers zoom the picture, one finger is YouTube's own
        subView = null;
        if (full) {
            subView = text("", 17, 0xFFFFFFFF, true);
            subView.setGravity(Gravity.CENTER);
            subView.setPadding(dp(14), dp(7), dp(14), dp(7));
            subView.setBackground(round(0xB3000000, 10));
            subView.setVisibility(View.GONE);
            FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            sp.leftMargin = sp.rightMargin = dp(48);
            sp.topMargin = dp(14);
            stage.addView(subView, sp);   // at the top: YouTube's own controls use the bottom
            if (!pip) {   // picture only: the few buttons that matter, in a column at the right edge (YouTube's own controls use the top and the bottom)
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(darkBtn("pen_line", "Write a note", this::noteDialog), lp(dp(42), dp(40), 0, 0, 0, 8));
                col.addView(darkBtn("bookmark", "Bookmark this moment", () -> saveNote("", (long) (pos() * 1000), true)), lp(dp(42), dp(40), 0, 0, 0, 8));
                LinearLayout lkc = darkBtn("lock_open", "Lock the screen", this::toggleLock);
                trackLock((ImageView) lkc.getChildAt(0), 0xFFFFFFFF);
                col.addView(lkc, lp(dp(42), dp(40), 0, 0, 0, 8));
                if (landscape()) col.addView(darkBtn("minimize", "Show the transcript", () -> { theater = false; build(); }), lp(dp(42), dp(40), 0, 0, 0, 8));
                col.addView(darkBtn("ellipsis_vertical", "More", this::openMore), new LinearLayout.LayoutParams(dp(42), dp(40)));
                FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL);
                cp.rightMargin = dp(10);
                stage.addView(col, cp);
            }
            setContentView(stage);
            return;
        }

        grabV = null; titleV = null; seekBar = null;
        if (split) {   // landscape: a big picture on the left, transcript and notes beside it
            LinearLayout row = new LinearLayout(this);
            row.setBackgroundColor(MainActivity.BG);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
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
                    Store.setNum(YoutubeActivity.this, "mdSplitPct", Math.round(lp.width * 100f / sw));
                }
            }), new LinearLayout.LayoutParams(dp(16), -1));
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            LinearLayout bar = new LinearLayout(this);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            ImageView bk = Ic.view(this, "chevron_left", 24, MainActivity.TXT);
            bk.setPadding(dp(8), dp(8), dp(8), dp(8));
            bk.setOnClickListener(v -> goBack());
            bar.addView(bk, new LinearLayout.LayoutParams(dp(40), dp(40)));
            TextView tt = text(item.title, 15, MainActivity.TXT, true);
            tt.setSingleLine(true);
            tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            bar.addView(tt, new LinearLayout.LayoutParams(0, -2, 1f));
            if (item.media.size() > 1) bar.addView(MoreSheet.pill(this, "list_video", (mi + 1) + "/" + item.media.size(), this::filesSheet), lp(-2, dp(32), 0, 0, 4, 0));
            ImageView lk = trackLock(Ic.view(this, "lock_open", 20, MainActivity.TXT), MainActivity.TXT);
            lk.setPadding(dp(9), dp(9), dp(9), dp(9));
            lk.setOnClickListener(v -> toggleLock());
            bar.addView(lk, new LinearLayout.LayoutParams(dp(40), dp(40)));
            ImageView rot = Ic.view(this, "rotate_cw", 20, MainActivity.TXT);
            rot.setPadding(dp(9), dp(9), dp(9), dp(9));
            rot.setContentDescription("Turn upright");
            rot.setOnClickListener(v -> { forcedLand = false; setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); });
            bar.addView(rot, new LinearLayout.LayoutParams(dp(40), dp(40)));
            ImageView po = Ic.view(this, "maximize", 20, MainActivity.TXT);
            po.setPadding(dp(9), dp(9), dp(9), dp(9));
            po.setContentDescription("Picture only");
            po.setOnClickListener(v -> { theater = true; build(); });
            bar.addView(po, new LinearLayout.LayoutParams(dp(40), dp(40)));
            ImageView mo = Ic.view(this, "ellipsis_vertical", 22, MainActivity.TXT);
            mo.setPadding(dp(9), dp(9), dp(9), dp(9));
            mo.setOnClickListener(v -> openMore());
            bar.addView(mo, new LinearLayout.LayoutParams(dp(40), dp(40)));
            right.addView(bar, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams tp2 = new LinearLayout.LayoutParams(-1, 0, 1f);
            tp2.setMargins(dp(8), 0, dp(12), 0);
            right.addView(tv, tp2);
            right.addView(nb, new LinearLayout.LayoutParams(-1, -2));
            row.addView(right, new LinearLayout.LayoutParams(0, -1, 1f));
            setContentView(row);
            return;
        }
        // the video leads: title with a "..." menu, the transcript takes the room that is left, one slim note bar
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(MainActivity.BG);
        NoteBar.fitInsets(outer);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        int w = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels, pct = Store.num(this, "mdStagePct", 40);
        stageFixed = pct > 0 ? sh * pct / 100 : 0;
        // the player keeps one tall size and is centred, the frame around it grows and shrinks: dragging never re-lays-out the web page
        web.setLayoutParams(new FrameLayout.LayoutParams(-1, (int) (sh * 0.66f), Gravity.CENTER));
        outer.addView(stage, new LinearLayout.LayoutParams(-1, stageFixed > 0 ? stageFixed : w * 9 / 16));
        LinearLayout sk = new LinearLayout(this);
        sk.setGravity(Gravity.CENTER_VERTICAL);
        sk.setPadding(dp(14), 0, dp(14), 0);
        sk.setBackgroundColor(MainActivity.BG);
        seekT = text("0:00", 12, MainActivity.SUB, true);
        seekD = text("0:00", 12, MainActivity.SUB, true);
        seekD.setGravity(Gravity.END);
        seekBar = new android.widget.SeekBar(this);
        seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ds.ORANGE));
        seekBar.setThumbTintList(android.content.res.ColorStateList.valueOf(Ds.ORANGE));
        seekBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ds.LINE));
        seekBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar b, int p, boolean user) { if (user) seekT.setText(JournalUi.fmtMs(p * 1000L)); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar b) { seekDrag = true; }
            @Override public void onStopTrackingTouch(android.widget.SeekBar b) { seekDrag = false; seek(b.getProgress()); }
        });
        sk.addView(seekT, new LinearLayout.LayoutParams(dp(46), -2));
        sk.addView(seekBar, new LinearLayout.LayoutParams(0, -2, 1f));
        sk.addView(seekD, new LinearLayout.LayoutParams(dp(46), -2));
        outer.addView(sk, new LinearLayout.LayoutParams(-1, dp(30)));
        grabV = new Grabber(this, false, new Grabber.Host() {
            @Override public int size() { return stage.getHeight(); }
            @Override public void set(int px) {
                stageFixed = Math.max(w * 9 / 16, Math.min((int) (sh * 0.66f), px));
                stage.getLayoutParams().height = stageFixed;
                stage.requestLayout();
            }
            @Override public void done(int px, boolean tap) {
                if (tap) { stageFixed = stageFixed > 0 ? 0 : (int) (sh * 0.4f); stage.getLayoutParams().height = stageFixed > 0 ? stageFixed : w * 9 / 16; stage.requestLayout(); }
                Store.setNum(YoutubeActivity.this, "mdStagePct", stageFixed <= 0 ? -1 : Math.round(stageFixed * 100f / sh));
            }
        });
        outer.addView(grabV, new LinearLayout.LayoutParams(-1, dp(18)));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(4), dp(2), dp(6), 0);
        titleV = top;
        ImageView back = Ic.view(this, "chevron_left", 26, MainActivity.TXT);
        back.setPadding(dp(8), dp(8), dp(8), dp(8));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> goBack());
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(44)));
        TextView title = text(item.title, 16, MainActivity.TXT, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (item.media.size() > 1) top.addView(MoreSheet.pill(this, "list_video", (mi + 1) + "/" + item.media.size(), this::filesSheet), lp(-2, dp(34), 0, 0, 4, 0));
        ImageView fsb = Ic.view(this, "maximize", 20, MainActivity.TXT);
        fsb.setPadding(dp(10), dp(10), dp(10), dp(10));
        fsb.setContentDescription("Full screen");
        fsb.setOnClickListener(v -> { forcedLand = true; setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); });
        ImageView lkU = trackLock(Ic.view(this, "lock_open", 20, MainActivity.TXT), MainActivity.TXT);
        lkU.setPadding(dp(10), dp(10), dp(10), dp(10));
        lkU.setOnClickListener(v -> toggleLock());
        top.addView(lkU, new LinearLayout.LayoutParams(dp(40), dp(44)));
        top.addView(fsb, new LinearLayout.LayoutParams(dp(40), dp(44)));
        ImageView more = Ic.view(this, "ellipsis_vertical", 22, MainActivity.TXT);
        more.setPadding(dp(10), dp(10), dp(10), dp(10));
        more.setContentDescription("More");
        more.setOnClickListener(v -> openMore());
        top.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));
        outer.addView(top, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, 0, 1f);
        tp.setMargins(dp(12), 0, dp(12), 0);
        outer.addView(tv, tp);
        outer.addView(nb, new LinearLayout.LayoutParams(-1, -2));
        setContentView(outer);
    }

    private boolean forcedLand;

    /** Back steps out of the last state: a note being written, picture-only, a turned screen; only then it leaves. */
    private void goBack() {
        if (locked) { if (lockBtn != null) { lockBtn.setVisibility(View.VISIBLE); h.removeCallbacks(hideLock); h.postDelayed(hideLock, 3000); } return; }
        if (nb != null && nb.writing()) { nb.close(); return; }
        if (landscape() && theater) { theater = false; build(); return; }
        if (landscape() && forcedLand) { forcedLand = false; setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return; }
        finish();
    }

    @Override public void onBackPressed() { goBack(); }

    /** While you write: the picture stays at its natural size, the rest steps aside, so the note box and the picture are both above the keyboard. */
    private void writingMode(boolean w) {
        if (tv != null) tv.setVisibility(w && grabV != null ? View.GONE : View.VISIBLE);   // upright the room is needed; beside the picture the transcript stays
        if (titleV != null) titleV.setVisibility(w ? View.GONE : View.VISIBLE);
        if (grabV != null) grabV.setVisibility(w ? View.GONE : View.VISIBLE);
        if (stage != null && stage.getLayoutParams() instanceof LinearLayout.LayoutParams && grabV != null) {
            int ww = getResources().getDisplayMetrics().widthPixels;
            stage.getLayoutParams().height = w || stageFixed <= 0 ? ww * 9 / 16 : stageFixed;
            stage.requestLayout();
        }
    }

    private static String onOff(boolean b) { return b ? "On" : "Off"; }

    /** The "..." menu: everything that is not needed every second. */
    private void openMore() {
        boolean sub = Store.flag(this, "mdSub", true);
        List<MoreSheet.Row> r = MoreSheet.rows();
        if (zoom != null && zoom.zoomed()) r.add(new MoreSheet.Row("maximize", "Reset zoom", String.format(java.util.Locale.US, "%.1fx", zoom.zoom()), true, () -> zoom.reset()));
        r.add(new MoreSheet.Row("gauge", "Speed", (rate == (int) rate ? String.valueOf((int) rate) : String.valueOf(rate)) + "x", false, this::speedSheet));
        r.add(new MoreSheet.Row("captions", "Subtitles in full screen", onOff(sub), sub, () -> Store.setFlag(this, "mdSub", !Store.flag(this, "mdSub", true))));
        r.add(new MoreSheet.Row("lock", "Lock the screen", "", false, this::lockScreen));
        r.add(new MoreSheet.Row("pin", "Pin to Continue", onOff(item.pinned), item.pinned, this::togglePin));
        if (item.media.size() > 1) r.add(new MoreSheet.Row("list_video", "Videos in this item", String.valueOf(item.media.size()), false, this::filesSheet));
        r.add(new MoreSheet.Row("notebook_pen", "Notes and bookmarks", String.valueOf(mine().size()), false, this::notesSheet));
        if (Build.VERSION.SDK_INT >= 26 && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
            r.add(new MoreSheet.Row("picture_in_picture_2", "Picture in picture", "", false, this::enterPip));
        if (landscape()) r.add(new MoreSheet.Row(theater ? "minimize" : "maximize", theater ? "Show the transcript" : "Picture only", "", false, () -> { theater = !theater; build(); }));
        r.add(new MoreSheet.Row(landscape() ? "rotate_cw" : "maximize", landscape() ? "Turn upright" : "Full screen (turn the phone)", "", false, () -> { forcedLand = !landscape(); setRequestedOrientation(landscape() ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); }));
        r.add(new MoreSheet.Row("external_link", "Open in YouTube", "", false, () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))));
        MoreSheet.show(this, dark, "Options", r);
    }

    private float rate = 1f;

    private void speedSheet() {
        List<MoreSheet.Row> r = MoreSheet.rows();
        for (float sp : new float[]{0.75f, 1f, 1.25f, 1.5f, 2f}) {
            boolean on = Math.abs(sp - rate) < 0.01f;
            r.add(new MoreSheet.Row("gauge", (sp == (int) sp ? String.valueOf((int) sp) : String.valueOf(sp)) + "x", on ? "Now" : "", on, () -> { rate = sp; js("pl.setPlaybackRate(" + sp + ");"); }));
        }
        MoreSheet.show(this, dark, "Speed", r);
    }

    /** Every video / link of the item: pick another one. */
    private void filesSheet() {
        List<MoreSheet.Row> r = MoreSheet.rows();
        for (int i = 0; i < item.media.size(); i++) {
            final int idx = i;
            Media m = item.media.get(i);
            boolean now = idx == mi;
            String name = m.n.isEmpty() ? Learn.hostOf(m.u) : m.n;
            r.add(new MoreSheet.Row(m.k.equals("a") ? "headphones" : !m.k.equals("l") || YoutubeCaptions.idOf(m.u) != null ? "monitor_play" : "link", name, now ? "Playing" : m.pos > 5 ? JournalUi.fmtMs(m.pos * 1000L) : "", now, () -> openMedia(idx)));
        }
        MoreSheet.show(this, dark, "In this item", r);
    }

    private void openMedia(int idx) {
        if (idx == mi) return;
        Media m = item.media.get(idx);
        if (YoutubeCaptions.idOf(m.u) != null) {
            startActivity(new Intent(this, YoutubeActivity.class).putExtra("id", item.id).putExtra("mi", idx));
            finish();
        } else if (!m.k.equals("l")) {   // a video or audio file of the item plays in our own player, not the phone's
            Item f = Learn.item(this, item.id);
            if (f != null) { f.mcur = idx; Learn.upsert(this, f); }
            startActivity(new Intent(this, MediaActivity.class).putExtra("id", item.id));
            finish();
        } else {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(m.u))); } catch (Exception e) { Toast.makeText(this, "Can't open that link", Toast.LENGTH_SHORT).show(); }
        }
    }

    private void notesSheet() {
        List<Entry> l = mine();
        l.sort((x, y) -> Long.compare(x.audioMs, y.audioMs));
        NotesDialog.show(this, dark, l, e -> { if (e.audioMs >= 0) seek(e.audioMs / 1000.0); else editNote(e); }, this::editNote);
    }

    private void editNote(Entry e) { nb.write(e.id, e.audioMs, e.body.isEmpty() ? e.title : e.body); }

    private void updateNote(int id, String t) {
        for (Entry e : Journal.all(this)) if (e.id == id) { if (e.title.isEmpty()) e.body = t; else e.title = t; Journal.put(this, e); break; }
        Toast.makeText(this, "Note updated", Toast.LENGTH_SHORT).show();
        nb.refresh();
    }

    private void togglePin() {
        Item f = Learn.item(this, item.id);
        if (f == null) return;
        f.pinned = !f.pinned;
        Learn.upsert(this, f);
        item.pinned = f.pinned;
        Toast.makeText(this, f.pinned ? "Pinned. It stays in Continue on the Learn tab." : "Unpinned", Toast.LENGTH_SHORT).show();
    }

    private void enterPip() {
        if (Build.VERSION.SDK_INT < 26) return;
        try { enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(16, 9)).build()); }
        catch (Exception e) { Toast.makeText(this, "Picture in picture is not available here", Toast.LENGTH_SHORT).show(); }
    }

    @Override public void onPictureInPictureModeChanged(boolean in, Configuration c) { super.onPictureInPictureModeChanged(in, c); pip = in; build(); }

    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); if (item != null) build(); }

    // ------------------------------------------------------------------ notes
    private List<Entry> mine() {
        List<Entry> l = new java.util.ArrayList<>();
        for (Entry e : Journal.all(this)) if (e.book == item.id && e.quote.isEmpty() && (e.media == 0 || e.media == mi + 1)) l.add(e);
        l.sort((x, y) -> Long.compare(y.created, x.created));
        return l;
    }

    void saveNote(String body, long ms, boolean bookmark) {
        Entry e = new Entry();
        e.book = item.id;
        e.media = mi + 1;
        e.audioMs = ms;
        if (bookmark) { e.title = "Bookmark at " + JournalUi.fmtMs(ms); e.labels.add("Bookmark"); }
        else { e.body = body.trim(); e.labels.add("Tutorial"); }
        if (item.planId != 0) e.plan = item.planId;
        Journal.put(this, e);
        nb.refresh();
        Toast.makeText(this, bookmark ? "Bookmarked at " + JournalUi.fmtMs(ms) : "Note saved", Toast.LENGTH_SHORT).show();
    }


    // ------------------------------------------------------------------ lifecycle
    private void savePos() {
        if (item == null || ytPos <= 0) return;
        Item f = Learn.item(this, item.id);
        if (f == null || mi >= f.media.size()) return;
        f.media.get(mi).pos = (int) ytPos;
        f.mcur = mi;
        f.played = System.currentTimeMillis();
        Learn.upsert(this, f);
    }

    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override protected void onStop() {
        super.onStop();
        savePos();
        if (web != null) web.onPause();   // YouTube does not allow sound in the background in an embed
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (ytState == 1 && Store.flag(this, "mdPip", true)) enterPip();
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (web != null) { detach(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
