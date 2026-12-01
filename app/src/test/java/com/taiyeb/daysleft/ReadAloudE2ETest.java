package com.taiyeb.daysleft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** A book read aloud, start to end, with a stand-in for the voice engine (the real one is native): the player, the clock, the notification service and the ambient sound together. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ReadAloudE2ETest {
    /** Speaks nothing; does what the real narrator does towards the player. */
    static final class Fake implements Narrator {
        final Narrator.Listener lis; boolean playing; int pos = -1; float rate = 1f; final List<String> log = new ArrayList<>();
        BookIndex book;
        Fake(Narrator.Listener l) { lis = l; }
        public boolean ready() { return true; }
        public boolean failed() { return false; }
        public boolean playing() { return playing; }
        public void setBook(BookIndex b, int id) { book = b; log.add("book " + b.count()); }
        public void setRate(float r) { rate = r; log.add("rate " + r); }
        public void playFrom(int w) { playing = true; pos = book.sentenceAround(w)[0]; log.add("play " + pos); lis.onSentence(pos, book.sentenceAround(w)[1]); lis.onState(); }
        public void pause() { playing = false; log.add("pause"); lis.onState(); }
        public void shutdown() { playing = false; log.add("shutdown"); }
        public int position() { return pos; }
    }

    Context app; Fake fake; Item it;

    static BookIndex book() {
        int n = 120;
        String[] w = new String[n]; byte[] f = new byte[n];
        for (int i = 0; i < n; i++) { w[i] = "word" + i; if (i % 10 == 9) f[i] = 1; }
        return new BookIndex(w, new int[]{0, 60, 120}, new float[n * 4], f);
    }

    @Before public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        Player.testNarrator = l -> fake = new Fake(l);
        it = new Item(); it.id = 77; it.title = "A book"; it.speak = true; it.pdf = "content://x/book.pdf"; it.pages = 2;
        Learn.upsert(app, it);
        book().save(BookText.file(app, 77));
    }

    @After public void tearDown() {
        Player.release(app);
        Player.testNarrator = null;
        Ambient.previewing = false;
    }

    private void waitReady() throws Exception {
        for (int i = 0; i < 200 && Player.dur() <= 0; i++) { ShadowLooper.idleMainLooper(); Thread.sleep(25); }
        ShadowLooper.idleMainLooper();
        assertTrue("the book opens as an audiobook with a length", Player.dur() > 0);
    }

    @Test public void aBookIsReadFromStartToPauseAndSeek() throws Exception {
        Player.open(app, it);
        waitReady();
        assertTrue(Player.active());
        assertFalse(Player.isPlaying());
        Player.play(app);
        ShadowLooper.idleMainLooper();
        assertTrue("playing", Player.isPlaying());
        assertTrue(fake.log.toString(), fake.log.contains("play 0"));
        double p0 = Player.pos();
        Player.pause(app);
        ShadowLooper.idleMainLooper();
        assertFalse("paused", Player.isPlaying());
        assertTrue(fake.log.contains("pause"));
        // jump forward 15 s: the narrator is asked for a later sentence when it plays
        Player.seekBy(app, 15);
        ShadowLooper.idleMainLooper();
        assertTrue("the clock moved on: " + p0 + " -> " + Player.pos(), Player.pos() > p0);
        Player.play(app);
        ShadowLooper.idleMainLooper();
        assertTrue("reading carries on from a later place: " + fake.log, fake.pos > 0);
    }

    @Test public void theSpeedMeterReachesTheNarrator() throws Exception {
        Player.open(app, it); waitReady();
        Player.speed = 1.5f; Player.applySpeed();
        assertEquals(1.5f, fake.rate, 0f);
        Player.speed = 1f;
    }

    @Test public void theAmbientSoundFollowsThePlayer() throws Exception {
        Ambient.choose(app, 0);                    // rain
        Player.open(app, it); waitReady();
        assertFalse("not playing: no ambient sound", Ambient.running());
        Player.play(app); ShadowLooper.idleMainLooper();
        assertTrue("playing: the ambient sound runs", Ambient.running());
        Player.pause(app); ShadowLooper.idleMainLooper();
        assertFalse("paused: it is asked to fade out", Ambient.running());
        Ambient.choose(app, -1);
    }

    @Test public void noAmbientSoundWhenNoneIsPicked() throws Exception {
        Ambient.choose(app, -1);
        Player.open(app, it); waitReady();
        Player.play(app); ShadowLooper.idleMainLooper();
        assertFalse(Ambient.running());
    }

    @Test public void bookLevelSwitchTurnsTheSoundOffForThatBookOnly() throws Exception {
        Ambient.choose(app, 0);
        assertTrue("on by default", Ambient.bookOn(app, it.id));
        Ambient.setBookOn(app, it.id, false);
        Player.open(app, it); waitReady();
        Player.play(app); ShadowLooper.idleMainLooper();
        assertFalse("switched off for this book: no sound while it plays", Ambient.running());
        Ambient.setBookOn(app, it.id, true);
        Ambient.update(app);
        assertTrue("switched on again: the sound comes", Ambient.running());
        assertTrue("another book is not affected", Ambient.bookOn(app, it.id + 1));
        Player.pause(app); ShadowLooper.idleMainLooper();
        Ambient.choose(app, -1);
    }
}
