package com.taiyeb.daysleft;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The natural voice (Piper, via sherpa-onnx; phonemes from espeak-ng). One sentence at a time is turned into sound, several sentences ahead of
 * what is playing, and streamed to an AudioTrack. Which sentence is audible is read from the track's playback position, so the marker follows
 * the real voice. Playback starts once there is a short lead, and if the voice ever falls behind it pauses softly ("Preparing the voice") and
 * carries on by itself: the phone's robotic voice is never used. While idle the first sentences after the playhead are made in advance, so Play
 * is usually instant.
 */
final class NeuralSpeaker implements Narrator {
    private static final int AHEAD = 64, CACHE = 48;
    private static final double LEAD_MAX_S = 90;   // how far ahead of the playhead the voice keeps making sentences (they are saved on the phone too)
    private static final String CACHE_VERSION = "v3";
    static final float BASE_PACE_PUBLIC = 0.80f;
    private static final float BASE_PACE = BASE_PACE_PUBLIC;   // length scale 1.25: about 2.6 words/s before the pauses, a calm audiobook pace
    private static final double START_LEAD_S = 6, RESUME_LEAD_S = 10;   // seconds of speech that must be ready before (re)starting

    private static final class Chunk {
        final int from, to; final short[] pcm;
        Chunk(int from, int to, short[] pcm) { this.from = from; this.to = to; this.pcm = pcm; }
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Narrator.Listener lis;
    private volatile boolean ready, failed, playing, dead;
    private OfflineTts tts;
    private final NaturalVoice.Voice voice;
    private int sr = 22050;
    private BookIndex bi;
    private String[] tok;
    private volatile float rate = 1f;
    private volatile int pos = -1;
    private volatile int gen;
    private final Object synthLock = new Object();
    private final Map<Long, short[]> cache = new LinkedHashMap<Long, short[]>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, short[]> e) { return size() > CACHE; }
    };

    /**
     * How a sentence is made right now. The pace (the voice's own x the Speed of speech slider x the speed meter) is the ENGINE's speed: the voice itself speaks
     * faster or slower, which sounds natural, nothing is time-stretched afterwards (that was the 'radio' glitch). The pitch is a resampling of the finished
     * sentence (like a tape played faster); to keep the length, the engine speaks p times slower first and the resampling takes that back, so no time
     * stretching is needed there either. Saved sentences are keyed by rate / pitch ratio.
     */
    private static final class Plan {
        final float rate; final double pitch; final VoiceFx.P fx;
        Plan(VoiceFx.P p) { fx = p; rate = p.speed; pitch = Math.pow(2, p.pitch / 12.0); }
        float engine() { return (float) (rate / pitch); }
        long tag() { return Math.round(engine() * 100); }
    }
    private Plan plan() { return new Plan(NaturalVoice.fx(app, voice, rate)); }
    private static long key(int from, Plan pl) { return from * 1000L + pl.tag(); }
    private VoiceCache vc;
    private int lively = 1;
    private AudioTrack track;
    private volatile boolean firstDone;
    private volatile boolean pinned;   // keep the synthesis threads on the fast cores (speed test result)
    private final ThreadLocal<Boolean> pinDone = new ThreadLocal<>();
    private volatile Thread prodThread;
    private volatile boolean buffering;

    NeuralSpeaker(Context c, Narrator.Listener l) {
        app = c.getApplicationContext();
        lis = l;
        voice = NaturalVoice.current(app);
        new Thread(() -> {
            try {
                if (!Espeak.init(app)) throw new IllegalStateException("espeak did not start");
                Store.sp(app).edit().putBoolean("nvLoading", true).commit();   // cleared after the first sentence worked: if the app dies inside the library it is still set next time
                File d = NaturalVoice.dir(app, voice);
                lively = NaturalVoice.lively(app);
                float[] nz = NaturalVoice.noise(lively);
                OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder()
                        .setModel(new File(d, voice.onnxFile()).getPath())
                        .setNoiseScale(nz[0]).setNoiseScaleW(nz[1])
                        .setTokens(new File(d, "tokens.txt").getPath()).build();
                vc = new VoiceCache(new File(app.getCacheDir(), "voicecache/" + voice.id + "_" + lively), 300L << 20);
                final VoiceCache pv = vc;
                new Thread(pv::prune, "voice-cache-prune").start();
                String cfgStr = Store.sp(app).getString("voiceCfg", "free:3");   // what the speed test found fastest on this phone
                int thr = 3;
                try { thr = Math.max(1, Math.min(8, Integer.parseInt(cfgStr.substring(cfgStr.indexOf(':') + 1)))); } catch (Exception ignored) {}
                pinned = cfgStr.startsWith("pin:") && CpuPin.pinBig();   // the engine's worker threads inherit the pinning when it is created
                OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(thr).setProvider("cpu").build();
                long t0 = System.currentTimeMillis();
                tts = new OfflineTts(OfflineTtsConfig.builder().setModel(mc).build());
                sr = tts.getSampleRate();
                Dbg.i("Voice", "natural voice " + voice.id + " loaded in " + (System.currentTimeMillis() - t0) + " ms, " + sr + " Hz");
                // one real sentence before anything else, never from the saved ones: it proves the engine really works on this phone (the crash guard
                // 'nvLoading' is cleared here, so a run that only plays saved sentences cannot leave it set) and it warms the engine up
                GenerationConfig wc = new GenerationConfig();
                wc.setSid(0); wc.setSpeed(BASE_PACE); wc.setSilenceScale(1f);
                wc.setPhonemeCodepoints(Espeak.phonemize("Ready.", voice.espeak));
                tts.generateWithConfig("", wc);
                firstDone = true;
                Store.sp(app).edit().putBoolean("nvLoading", false).commit();
                ready = true;
            } catch (Throwable e) {
                Store.sp(app).edit().putBoolean("nvLoading", false).commit();
                failed = true;
                Dbg.e("Voice", "the natural voice could not start", e);
            }
            main.post(this::notifyState);
        }, "voice-load").start();
    }

    @Override public boolean ready() { return ready; }
    @Override public boolean failed() { return failed; }
    @Override public boolean playing() { return playing; }
    @Override public int position() { return pos; }
    @Override public void setRate(float r) {
        if (Math.abs(r - rate) < 0.001f) return;
        rate = r;
        // the speed meter must be heard at once: start this sentence again at the new speed (its sound is saved, so this costs no synthesis)
        if (playing && pos >= 0 && !dead) { final int at = pos; main.post(() -> { if (playing && !dead) playFrom(at); }); }
    }
    boolean buffering() { return buffering; }

    private final Runnable fxRefresh = () -> { if (playing && pos >= 0 && !dead) playFrom(pos); };

    /** A tuning control changed while a book is playing: the current sentence starts again with the new settings (its sound is saved, so this is instant). */
    void refreshFx() {
        main.removeCallbacks(fxRefresh);
        main.postDelayed(fxRefresh, 350);   // a slider sends many changes: wait until it settles
    }

    @Override public void setBook(BookIndex b, int itemId) {
        bi = b;
        vocab = new java.util.HashMap<>();
        for (String x : b.w) if (x != null && x.length() > 2) vocab.merge(x, 1, Integer::sum);
        tok = new String[b.count()];
        BookText.Disp d = null;
        try { d = BookText.display(app, itemId, b.count()); } catch (Throwable ignored) {}
        // a printed token that was split in several words ('long-term' -> long, term) is stored whole on its first word and as "" on the others:
        // an empty one must stay empty, or the second word is read twice ('long-term term')
        for (int i = 0; i < tok.length; i++) tok[i] = d != null && d.tok[i] != null ? d.tok[i] : b.w[i];
    }

    private void notifyState() { Narrator.Listener l = lis; if (l != null) l.onState(); }

    private void setBuffering(boolean on) {
        if (buffering == on) return;
        buffering = on;
        main.post(this::notifyState);
    }

    /** Idle time: make the first sentences after this place ahead of Play, so pressing Play starts at once. */
    void prepareAhead(final int word) {
        if (!ready || bi == null || dead) return;
        final int g = gen;
        final Plan pl = plan();
        final int start = bi.sentenceAround(Math.max(0, Math.min(bi.count() - 1, word)))[0];
        Thread t = new Thread(() -> {
            try {
                int cursor = start;
                double have = 0;
                while (g == gen && !playing && !dead && have < 20 && cursor < bi.count()) {
                    int[] s = bi.sentenceAround(cursor);
                    int from = Math.max(s[0], cursor), to = s[1];
                    cursor = to + 1;
                    String text = textOf(from, to);
                    if (text == null) continue;
                    short[] pcm;
                    synchronized (cache) { pcm = cache.get(key(from, pl)); }
                    if (pcm == null) {
                        synchronized (synthLock) {
                            if (g != gen || playing || dead) return;
                            pcm = synth(text, pl);
                        }
                        if (pcm == null) return;
                        synchronized (cache) { cache.put(key(from, pl), pcm); }
                    }
                    have += pcm.length / (double) sr;
                }
            } catch (Throwable e) { Dbg.e("Voice", "preparing ahead failed", e); }
        }, "voice-ahead");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    @Override public void playFrom(int word) {
        if (!ready || bi == null || dead) return;
        stopWorkers();
        final int g = ++gen;
        final Plan pl = plan();   // pace, pitch, clean-up, smoothness, warmth, room: read at every Play / jump / change of a control (a change of speed starts a new run, setRate)
        final int start = bi.sentenceAround(Math.max(0, Math.min(bi.count() - 1, word)))[0];
        pos = start;
        playing = true;
        notifyState();
        final LinkedBlockingQueue<Chunk> q = new LinkedBlockingQueue<>(AHEAD);
        final Chunk END = new Chunk(-1, -1, new short[0]);
        // producer: synthesis, several sentences ahead
        Thread prod = new Thread(() -> {
            try {
                int cursor = start;
                while (g == gen && cursor < bi.count()) {
                    int[] s = bi.sentenceAround(cursor);
                    int from = Math.max(s[0], cursor), to = s[1];
                    cursor = to + 1;
                    String text = textOf(from, to);
                    if (text == null) continue;
                    // keep a long lead (made now, saved on the phone) but not more than LEAD_MAX_S of speech: the phone has time to spare, no need to hurry
                    while (g == gen && queuedSeconds(q) >= LEAD_MAX_S) Thread.sleep(250);
                    if (g != gen) return;
                    short[] pcm;
                    synchronized (cache) { pcm = cache.get(key(from, pl)); }
                    if (pcm == null) {
                        synchronized (synthLock) {
                            if (g != gen) return;
                            pcm = synth(text, pl);
                        }
                        if (pcm == null) { if (g == gen) { failed = true; main.post(this::notifyState); } return; }
                        synchronized (cache) { cache.put(key(from, pl), pcm); }
                    }
                    // pitch (resampling), the pause after the sentence, then the tuning chain: done here, ahead of time, not between two writes
                    short[] speech = pl.pitch == 1.0 ? pcm : TimeStretch.resample(pcm, pl.pitch);
                    final double[] jit = VoiceDsp.jitter(text);
                    double pauseSec = (pauseAfter(text) + extraPause(from, to)) * (0.88 + 0.24 * jit[1]) / Math.max(0.7, Math.min(1.6, pl.rate));
                    short[] withPause = new short[speech.length + (int) (pauseSec * sr)];
                    System.arraycopy(speech, 0, withPause, 0, speech.length);
                    final short[] sped = VoiceFx.apply(withPause, sr, pl.fx);
                    while (g == gen && !q.offer(new Chunk(from, to, sped), 200, TimeUnit.MILLISECONDS)) { /* wait for room */ }
                }
                if (g == gen) q.offer(END, 5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            } catch (Throwable e) { Dbg.e("Voice", "synthesis failed", e); if (g == gen) { failed = true; main.post(this::notifyState); } }
        }, "voice-synth");
        prod.setPriority(Thread.NORM_PRIORITY);
        prodThread = prod;
        // consumer: plays the sentences in order, remembers when each one starts
        Thread cons = new Thread(() -> {
            AudioTrack tr = null;
            final ArrayDeque<long[]> marks = new ArrayDeque<>();   // {startFrame, from, to}
            long written = 0;
            try {
                int minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                tr = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(minBuf, sr * 2))   // 1 s
                        .setTransferMode(AudioTrack.MODE_STREAM).build();
                synchronized (this) { track = tr; }
                final AudioTrack ft = tr;
                // marker clock: the sentence whose first frame has been played is the one being heard
                main.post(new Runnable() {
                    @Override public void run() {
                        if (g != gen || dead) return;
                        try {
                            long head = ft.getPlaybackHeadPosition() & 0xFFFFFFFFL;
                            synchronized (marks) {
                                while (!marks.isEmpty() && marks.peekFirst()[0] <= head) {
                                    long[] m = marks.pollFirst();
                                    pos = (int) m[1];
                                    Narrator.Listener l = lis;
                                    if (l != null) l.onSentence((int) m[1], (int) m[2]);
                                }
                            }
                        } catch (Throwable ignored) {}
                        main.postDelayed(this, 40);
                    }
                });
                boolean started = false;
                while (g == gen) {
                    // a lead before (re)starting: START_LEAD_S the first time, RESUME_LEAD_S after the voice fell behind
                    long head = ft.getPlaybackHeadPosition() & 0xFFFFFFFFL;
                    boolean dry = started && head >= written;
                    if (!started || dry) {
                        double need = started ? RESUME_LEAD_S : START_LEAD_S;
                        if (dry) ft.pause();
                        long w0 = System.currentTimeMillis();
                        setBuffering(true);
                        double lead = 0; boolean ended = false;
                        // wait until enough speech is queued (or the book ends)
                        while (g == gen) {
                            lead = 0;
                            for (Chunk k : q) lead += k.pcm.length / (double) sr;
                            if (lead >= need || q.contains(END) || System.currentTimeMillis() - w0 > 120000) break;
                            Thread.sleep(100);
                        }
                        setBuffering(false);
                        if (g != gen) break;
                        if (dry) Dbg.i("Voice", "waited " + (System.currentTimeMillis() - w0) + " ms for the voice to get ahead");
                        ft.play();
                        started = true;
                    }
                    Chunk ch = q.poll(300, TimeUnit.MILLISECONDS);
                    if (ch == null) continue;
                    if (ch == END) break;
                    final short[] pcmOut = ch.pcm;   // already at the chosen speed (the producer stretched it)
                    synchronized (marks) { marks.addLast(new long[]{written, ch.from, ch.to}); }
                    int off = 0;
                    while (off < pcmOut.length && g == gen) { int n = ft.write(pcmOut, off, pcmOut.length - off); if (n < 0) throw new IllegalStateException("AudioTrack " + n); off += n; }
                    written += pcmOut.length;
                }
                // the last sound has to finish before the book counts as read
                while (g == gen && (ft.getPlaybackHeadPosition() & 0xFFFFFFFFL) < written) Thread.sleep(50);
                if (g == gen) main.post(() -> { if (g == gen) { playing = false; Narrator.Listener l = lis; if (l != null) { l.onEnd(); l.onState(); } } });
            } catch (InterruptedException ignored) {
            } catch (Throwable e) {
                Dbg.e("Voice", "playback failed", e);
                if (g == gen) { failed = true; main.post(this::notifyState); }
            } finally {
                setBuffering(false);
                try { if (tr != null) { tr.stop(); tr.release(); } } catch (Throwable ignored) {}
                synchronized (NeuralSpeaker.this) { if (track == tr) track = null; }
            }
        }, "voice-play");
        cons.setPriority(Thread.MAX_PRIORITY - 2);
        prod.start();
        cons.start();
    }

    private double queuedSeconds(java.util.Collection<Chunk> q) {
        double t = 0;
        for (Chunk k : q) t += k.pcm.length / (double) sr;
        return t;
    }

    /** The sentence as the engine speaks it at this plan's pace, cleaned (no clipping, one loudness, no clicks), WITHOUT the pause after it. */
    private short[] synth(String text, Plan pl) {
        final String dkey = VoiceCache.key(voice.id, String.valueOf(lively), String.valueOf(BASE_PACE), CACHE_VERSION, text, String.valueOf(pl.tag()));
        VoiceCache cc = vc;
        if (cc != null) { short[] hit = cc.get(dkey); if (hit != null) return hit; }   // made before (this book, an earlier run): no synthesis
        if (pinned && pinDone.get() == null) { CpuPin.pinBig(); pinDone.set(true); }
        OfflineTts t = tts;
        if (t == null) return null;
        long t0 = System.currentTimeMillis();
        int[][] ph = Espeak.phonemize(text, voice.espeak);
        if (ph.length == 0) return new short[0];
        GenerationConfig cfg = new GenerationConfig();
        cfg.setSid(0);
        // a reader is never exactly regular: the pace of a sentence varies by +-3%, repeatably (from the text)
        final double[] jit = VoiceDsp.jitter(text);
        cfg.setSpeed(Math.max(0.45f, Math.min(3.0f, (float) (BASE_PACE * prosody(text) * (0.97 + 0.06 * jit[0]) * pl.engine()))));
        cfg.setSilenceScale(1f);                                          // sherpa shrinks silences to 20% by default: that removed the pauses at commas
        cfg.setPhonemeCodepoints(ph);
        GeneratedAudio a = t.generateWithConfig("", cfg);
        float[] f = a == null ? null : a.getSamples();
        if (f == null || f.length == 0) return new short[0];
        short[] speech = VoiceDsp.toPcm(f, sr);
        if (!firstDone) { firstDone = true; Store.sp(app).edit().putBoolean("nvLoading", false).commit(); }
        double secs = f.length / (double) sr, took = (System.currentTimeMillis() - t0) / 1000.0;
        Dbg.i("Voice", String.format(java.util.Locale.ENGLISH, "sentence %.1f s of speech in %.1f s (%.2f x real time, engine speed %.2f)", secs, took, took / Math.max(0.1, secs), pl.engine()));
        if (cc != null) cc.put(dkey, speech);
        return speech;
    }

    /** A little life: lively exclamations and dialogue, a slower, more deliberate heading. */
    private static float prosody(String text) {
        int e = text.length();
        while (e > 0 && "\"'”’)]»*".indexOf(text.charAt(e - 1)) >= 0) e--;
        char last = e > 0 ? text.charAt(e - 1) : '.';
        boolean quote = !text.isEmpty() && "\"“‘".indexOf(text.charAt(0)) >= 0;
        int words = text.split("\\s+").length;
        if (last == '!') return 1.06f;
        if (quote) return 1.03f;
        if (".?!…:;".indexOf(last) < 0 && words <= 8) return 0.92f;   // a heading
        return 1f;
    }

    /** Seconds of silence after a sentence, from how it ends. */
    private static double pauseAfter(String text) {
        int e = text.length();
        while (e > 0 && "\"'”’)]»*".indexOf(text.charAt(e - 1)) >= 0) e--;
        char c = e > 0 ? text.charAt(e - 1) : '.';
        int words = text.trim().split("\\s+").length;
        // inside a spoken quote (opened, not closed yet) the next sentence follows at once; a very short sentence needs little air
        int open = 0;
        for (int i = 0; i < text.length(); i++) { char q = text.charAt(i); if (q == '\u201C' || q == '"') open ^= 1; }
        boolean inQuote = open == 1 && (text.charAt(0) == '"' || text.charAt(0) == '\u201C' || text.charAt(0) == '\u2018');
        double k = inQuote ? 0.65 : words <= 3 ? 0.7 : words <= 6 ? 0.85 : 1.0;
        if (c == '?' || c == '!') return 0.60 * k;
        if (c == ':' || c == ';') return 0.55;
        if (c == '.' || c == '…') return 0.50 * k;
        return 0.80;   // a heading or a line without punctuation: a longer breath after it
    }

    private java.util.Map<String, Integer> vocab = new java.util.HashMap<>();

    private String textOf(int from, int to) {
        StringBuilder sb = new StringBuilder();
        int letters = 0;
        byte[] st = bi == null ? null : bi.struct;
        boolean glue = false, dropHyphen = false;
        for (int k = from; k <= to && k < tok.length; k++) {
            String t = tok[k];
            if (t.isEmpty() || (st != null && (st[k] & Structure.SKIP) != 0)) continue;   // running headers and page numbers are not read
            for (int i = 0; i < t.length(); i++) if (Character.isLetter(t.charAt(i))) letters++;
            if (sb.length() > 0 && !glue) sb.append(' ');
            glue = false;
            if (dropHyphen) { sb.setLength(sb.length() - 1); dropHyphen = false; }
            sb.append(t);
            // a word broken at the end of a printed line ('self- control', 'five- dollar') is one word
            if (t.length() > 1 && t.endsWith("-") && Character.isLetter(t.charAt(t.length() - 2)) && k + 1 <= to && k + 1 < tok.length
                    && !tok[k + 1].isEmpty() && Character.isLowerCase(tok[k + 1].charAt(0))) {
                glue = true;
                dropHyphen = SpeechText.brokenWord(vocab, t, tok[k + 1]);   // 'prod- uct' is one word 'product'; 'code- based' stays 'code-based'
            }
        }
        if (letters < 2) return null;   // page numbers and lone figures: nothing to read
        String clean = SpeechText.clean(sb.toString());
        if (clean.isEmpty()) return null;
        // a title or a label has no full stop in the book: give it one, so the voice drops and pauses like a person reading it out
        if (st != null && to < st.length && (st[to] & (Structure.HEAD | Structure.LABEL | Structure.BULLET)) != 0 && !Structure.terminal(clean) && !clean.endsWith(":") && !clean.endsWith(";") && !clean.endsWith(","))
            clean = clean + ".";
        return clean;
    }

    /** Extra silence after a sentence from the layout: a paragraph end, a title. */
    private double extraPause(int from, int to) {
        byte[] st = bi == null ? null : bi.struct;
        if (st == null || to >= st.length) return 0;
        int m = st[to];
        if ((m & Structure.HEAD) != 0) return 0.45;
        if ((m & Structure.PARA) != 0) return 0.35;
        if ((m & Structure.BULLET) != 0) return 0.25;   // between the items of a list
        if ((m & Structure.LABEL) != 0) return 0.15;
        return 0;
    }

    private void stopWorkers() {
        gen++;
        AudioTrack t;
        synchronized (this) { t = track; }
        try { if (t != null) { t.pause(); t.flush(); } } catch (Throwable ignored) {}
    }

    @Override public void pause() {
        if (!playing) return;
        playing = false;
        stopWorkers();   // pos stays on the sentence that was audible; resuming starts it again from the cache
        setBuffering(false);
        notifyState();
    }

    @Override public void shutdown() {
        dead = true;
        playing = false;
        lis = null;
        stopWorkers();
        final Thread p = prodThread;
        final OfflineTts t = tts;
        tts = null;
        if (t != null) new Thread(() -> {   // never free the native engine while a sentence is still being made
            try { if (p != null) p.join(20000); } catch (InterruptedException ignored) {}
            try { synchronized (synthLock) { t.release(); } } catch (Throwable ignored) {}
        }, "voice-free").start();
    }
}
