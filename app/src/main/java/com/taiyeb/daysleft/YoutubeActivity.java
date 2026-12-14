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
    private LinearLayout notes;
    private TextView status;
    private Transcript tr = new Transcript();
    private volatile double ytPos, ytDur;
    private volatile int ytState = -1, ytError;
    private volatile String fetchError = "";
    private volatile boolean fetching;
    private int editId;
    private long stampMs = -1;
    private String draft = "";
    private boolean pausedForNote;
    double testPos = -1;   // tests only

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (tv != null) {
                tv.setTranscript(tr);
                tv.tick();
                String s = fetching ? "Getting the transcript…" : !fetchError.isEmpty() ? fetchError : "";
                if (ytError == 101 || ytError == 150 || ytError == 153) s = "This video can't be played here. Open it in YouTube.";
                tv.setStatus(s);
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
    @Override public void useInNote(double sec, String text) { editId = 0; stampMs = (long) (sec * 1000); draft = text; paintNotes(); Toast.makeText(this, "Added to the note box below", Toast.LENGTH_SHORT).show(); }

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
        web.loadDataWithBaseURL("https://www.youtube.com", page(vid, (int) start), "text/html", "utf-8", null);
        tv = new TranscriptView(this, this);
        build();
        loadTranscript();
        h.post(tick);
    }

    private static String page(String id, int start) {
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{position:absolute;inset:0;width:100%;height:100%}</style></head><body><div id='p'></div>"
                + "<script src='https://www.youtube.com/iframe_api'></script><script>var pl;"
                + "function onYouTubeIframeAPIReady(){pl=new YT.Player('p',{videoId:'" + id + "',width:'100%',height:'100%',playerVars:{playsinline:1,rel:0,start:" + start + "},"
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

    private void build() {
        boolean full = landscape() || pip;
        getWindow().getDecorView().setSystemUiVisibility(full ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN : 0);
        detach(web); detach(tv);
        stage = new FrameLayout(this);
        stage.setBackgroundColor(0xFF000000);
        stage.addView(web, new FrameLayout.LayoutParams(-1, -1));
        if (full) { setContentView(stage); return; }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(MainActivity.BG);
        sv.setFillViewport(true);
        sv.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        int w = getResources().getDisplayMetrics().widthPixels;
        root.addView(stage, new LinearLayout.LayoutParams(-1, w * 9 / 16));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(8), dp(16), dp(40));
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = Ic.view(this, "chevron_left", 26, MainActivity.TXT);
        back.setPadding(dp(8), dp(8), dp(8), dp(8));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView title = text(item.title, 18, MainActivity.TXT, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(top, lp(-1, -2, 0, 4, 0, 6));

        HorizontalChips chips = new HorizontalChips();
        body.addView(chips.row, lp(-1, -2, 0, 4, 0, 4));

        body.addView(tv, lp(-1, -2, 0, 0, 0, 0));
        notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        body.addView(notes, lp(-1, -2, 0, 22, 0, 0));
        paintNotes();
        setContentView(sv);
    }

    /** The row of small buttons under the video. */
    private final class HorizontalChips {
        final android.widget.HorizontalScrollView row = new android.widget.HorizontalScrollView(YoutubeActivity.this);
        HorizontalChips() {
            row.setHorizontalScrollBarEnabled(false);
            LinearLayout in = new LinearLayout(YoutubeActivity.this);
            row.addView(in);
            TextView speed = chipText("1x");
            speed.setOnClickListener(v -> { float[] sp = {0.75f, 1f, 1.25f, 1.5f, 2f}; rate = sp[(java.util.Arrays.binarySearch(sp, rate) + 1 + sp.length) % sp.length]; speed.setText(label(rate)); js("pl.setPlaybackRate(" + rate + ");"); });
            in.addView(speed, lp(-2, dp(38), 0, 0, 8, 0));
            in.addView(chip("bookmark", "Bookmark this moment", () -> saveNote("", (long) (pos() * 1000), true)), lp(dp(44), dp(38), 0, 0, 8, 0));
            ImageView pinI = Ic.view(YoutubeActivity.this, item.pinned ? "pin" : "pin_off", 18, item.pinned ? Ds.ORANGE : MainActivity.TXT);
            LinearLayout pin = box(pinI, "Pin to Continue");
            pin.setOnClickListener(v -> { togglePin(); pinI.setImageDrawable(Ic.d(YoutubeActivity.this, item.pinned ? "pin" : "pin_off", item.pinned ? Ds.ORANGE : MainActivity.TXT)); });
            in.addView(pin, lp(dp(44), dp(38), 0, 0, 8, 0));
            in.addView(chip("rotate_cw", "Full screen", () -> setRequestedOrientation(landscape() ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)), lp(dp(44), dp(38), 0, 0, 8, 0));
            if (Build.VERSION.SDK_INT >= 26 && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
                in.addView(chip("picture_in_picture_2", "Picture in picture", YoutubeActivity.this::enterPip), lp(dp(44), dp(38), 0, 0, 8, 0));
            in.addView(chip("external_link", "Open in YouTube", () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))), lp(dp(44), dp(38), 0, 0, 0, 0));
        }
        float rate = 1f;
        String label(float r) { return (r == (int) r ? String.valueOf((int) r) : String.valueOf(r)) + "x"; }
        TextView chipText(String s) {
            TextView t = text(s, 13, MainActivity.TXT, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(14), 0, dp(14), 0);
            t.setBackground(round(MainActivity.CARD, 19));
            return t;
        }
        LinearLayout box(ImageView icon, String desc) {
            LinearLayout b = new LinearLayout(YoutubeActivity.this);
            b.setGravity(Gravity.CENTER);
            b.setBackground(round(MainActivity.CARD, 19));
            b.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
            b.setContentDescription(desc);
            return b;
        }
        LinearLayout chip(String icon, String desc, Runnable go) {
            LinearLayout b = box(Ic.view(YoutubeActivity.this, icon, 18, MainActivity.TXT), desc);
            b.setOnClickListener(v -> go.run());
            return b;
        }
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
        paintNotes();
        Toast.makeText(this, bookmark ? "Bookmarked at " + JournalUi.fmtMs(ms) : "Note saved", Toast.LENGTH_SHORT).show();
    }

    private void resetComposer() {
        editId = 0; stampMs = -1; draft = "";
        View f = getCurrentFocus();
        if (f != null) { android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE); if (m != null) m.hideSoftInputFromWindow(f.getWindowToken(), 0); f.clearFocus(); }
        if (pausedForNote) js("pl.playVideo();");
        pausedForNote = false;
    }

    void paintNotes() {
        if (notes == null) return;
        notes.removeAllViews();
        TextView head = text("NOTES", 12, MainActivity.SUB, true);
        head.setLetterSpacing(0.08f);
        notes.addView(head, lp(-2, -2, 4, 0, 0, 8));
        for (Entry e : mine()) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(16), dp(12), dp(16), dp(12));
            c.setBackground(round(MainActivity.CARD, 18));
            String first = !e.title.isEmpty() ? e.title : e.body.trim().split("\n")[0];
            if (first.isEmpty()) first = "Untitled note";
            TextView t = text(first, 15, MainActivity.TXT, true);
            t.setMaxLines(3);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(t);
            if (e.audioMs >= 0) c.addView(text("at " + JournalUi.fmtMs(e.audioMs), 12, Ds.ORANGE, true), lp(-2, -2, 0, 4, 0, 0));
            c.setOnClickListener(v -> { if (e.audioMs >= 0) seek(e.audioMs / 1000.0); });
            TextView edit = text("Edit", 13, Ds.ORANGE, true);
            edit.setPadding(dp(4), dp(6), dp(4), dp(2));
            edit.setOnClickListener(v -> { editId = e.id; stampMs = e.audioMs; draft = e.body.isEmpty() ? e.title : e.body; paintNotes(); });
            c.addView(edit);
            notes.addView(c, lp(-1, -2, 0, 0, 0, 8));
        }
        notes.addView(composer(), lp(-1, -2, 0, 4, 0, 0));
    }

    private View composer() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.setBackground(round(MainActivity.CARD, 18));
        TextView head = text(editId != 0 ? "Edit note" + (stampMs >= 0 ? " · " + JournalUi.fmtMs(stampMs) : "") : "New note at the current moment", 12, Ds.ORANGE, true);
        c.addView(head);
        EditText in = new EditText(this);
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
            if (editId == 0 && stampMs < 0) stampMs = (long) (pos() * 1000);
            if (!pausedForNote && ytState == 1 && Store.flag(this, "mdNotePause", true)) { js("pl.pauseVideo();"); pausedForNote = true; }
            head.setText(editId != 0 ? "Edit note" + (stampMs >= 0 ? " · " + JournalUi.fmtMs(stampMs) : "") : "Note at " + JournalUi.fmtMs(Math.max(0, stampMs)));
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
            } else saveNote(t, stampMs >= 0 ? stampMs : (long) (pos() * 1000), false);
            resetComposer();
            paintNotes();
        });
        row.addView(save);
        c.addView(row, lp(-1, -2, 0, 4, 0, 0));
        return c;
    }

    private TextView pill(String s, boolean primary) {
        TextView t = text(s, 15, primary ? Ds.INK : MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(18), dp(12), dp(18), dp(12));
        t.setBackground(round(primary ? Ds.ORANGE : MainActivity.CARD2, 18));
        return t;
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
