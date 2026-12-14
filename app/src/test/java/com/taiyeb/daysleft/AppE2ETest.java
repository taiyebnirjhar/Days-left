package com.taiyeb.daysleft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.List;

/** The app driven the way a person drives it: every screen opens, every control does what it says. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class AppE2ETest {
    MainActivity a;
    SharedPreferences sp;

    @Before public void setUp() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        NaturalVoice.downloading = false; NaturalVoice.dlPct = -1; VoiceBench.running = false; AmbientLibrary.dlScene = -1; AmbientLibrary.error = "";
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        sp = Store.sp(a);
    }

    static View screen(MainActivity a) { return a.getWindow().getDecorView(); }

    // ---------------------------------------------------------------- the screens
    @Test public void everyScreenOpensWithoutCrashing() {
        a.showHome();
        a.showSettings();
        assertTrue("Settings lists voice and sound together", Ui.has(screen(a), "Voice & sound"));
        assertTrue("Settings lists the speed test", Ui.has(screen(a), "Voice speed test"));
        a.showLog();
        a.showTemplates();
        a.showEditor(new Cd(), true);
        a.showStudio();
        assertNotNull(ShadowDialog.getLatestDialog());
        a.showVoices();
        a.showAmbient();
        a.showBench();
        a.showTour();
    }

    @Test public void firstRunTourTellsTheReaderStoryAndEndsInTheAddSheet() {
        a.showTour();
        assertTrue(Ui.has(a.root, "Become who you always wanted to be"));
        for (String t : new String[]{"Bring a book", "Never lose your place", "Set a goal, see it every time", "Ready when you are"}) {
            Ui.tap(a.root, "Next");
            assertTrue(t, Ui.has(a.root, t));
        }
        assertTrue(Ui.has(a.root, "Add my first book"));
        assertTrue(Ui.has(a.root, "Add a countdown instead"));
        Ui.tap(a.root, "Add my first book");
        assertTrue(a.tour == null);
        assertNotNull(ShadowDialog.getLatestDialog());
    }

    @Test public void settingsRowsOpenTheirSheets() {
        a.showSettings();
        Ui.tap(screen(a), "Voice & sound");
        assertTrue(Ui.hasCard(Ui.dialogRoot(), "Documentary"));
        assertTrue(Ui.hasCard(Ui.dialogRoot(), "Rain"));
        assertTrue(Ui.hasCard(Ui.dialogRoot(), "Custom"));
        ShadowDialog.getLatestDialog().dismiss();
        Ui.tap(screen(a), "Voice speed test");
        assertTrue(Ui.has(Ui.dialogRoot(), "Voice speed test"));
    }

    // ---------------------------------------------------------------- the - / + buttons
    @Test public void plusAndMinusApplyAtOnceAndStayInRange() {
        final int[] got = {-1};
        android.widget.LinearLayout s = a.stepper("Nudge time", "Hour", 22, 0, 23, 1, ":00", v -> got[0] = v);
        a.setContentView(s);
        assertTrue(Ui.has(s, "22:00"));
        Ui.press(Ui.byDesc(s, "More Nudge time"));
        assertEquals(23, got[0]);
        assertTrue("the value text follows at once", Ui.has(s, "23:00"));
        got[0] = -1;
        Ui.press(Ui.byDesc(s, "More Nudge time"));
        assertEquals("the top of the range is not passed", -1, got[0]);
        Ui.press(Ui.byDesc(s, "Less Nudge time"));
        assertEquals(22, got[0]);
        assertTrue(Ui.has(s, "22:00"));
    }

    @Test public void aLongRangeStepsByItsStep() {
        final int[] got = {-1};
        android.widget.LinearLayout s = a.stepper("Time", "Rough estimate", 60, 5, 3000, 5, " min", v -> got[0] = v);
        Ui.press(Ui.byDesc(s, "More Time")); assertEquals(65, got[0]);
        Ui.press(Ui.byDesc(s, "Less Time")); Ui.press(Ui.byDesc(s, "Less Time")); assertEquals(55, got[0]);
        assertTrue(Ui.has(s, "55 min"));
    }

    // ---------------------------------------------------------------- Voice & sound cards
    @Test public void soundCardPicksExactlyOneSound() {
        a.showStudio();
        Ui.tap(Ui.card(Ui.dialogRoot(), "Rain"));
        assertEquals(0, Ambient.chosen(a));
        Ui.tap(Ui.card(Ui.dialogRoot(), "Campfire"));
        assertEquals(2, Ambient.chosen(a));
        Ui.tap(Ui.card(Ui.dialogRoot(), "No sound"));
        assertFalse(Ambient.configured(a));
    }

    @Test public void voiceCardSetsEveryControl() {
        for (VoicePresets.P p : VoicePresets.ALL) {
            VoicePresets.apply(a, p);
            assertEquals(p.voice, NaturalVoice.current(a).id);
            assertEquals(p.pace, NaturalVoice.pace(a));
            assertEquals(p.pitch, NaturalVoice.pitch(a, NaturalVoice.byId(p.voice)));
            assertEquals(p.id, VoicePresets.chosen(a));
        }
        VoicePresets.markCustom(a);
        assertTrue(VoicePresets.byId(VoicePresets.chosen(a)) == null);
    }

    // ---------------------------------------------------------------- Natural voice
    @Test public void voiceSheetPresetsMoveEverySlider() {
        a.showVoices();
        View v = Ui.dialogRoot();
        Ui.tap(v, "Calm");
        assertEquals(96, sp.getInt("nvPace", -1)); assertEquals(1, sp.getInt("nvWarm", -1)); assertEquals(10, sp.getInt("nvClean", -1));
        assertEquals(20, sp.getInt("nvSmooth", -1)); assertEquals(0, sp.getInt("nvRoom", -1));
        assertEquals("Speed of speech slider shows the preset", 96 - NaturalVoice.PACE_MIN, Ui.sliderOf(v, "Speed of speech").getProgress());
        assertTrue(Ui.has(v, "96%"));
        Ui.tap(v, "Lively");
        assertEquals(103, sp.getInt("nvPace", -1)); assertEquals(5, sp.getInt("nvSmooth", -1));
        assertEquals(103 - NaturalVoice.PACE_MIN, Ui.sliderOf(v, "Speed of speech").getProgress());
        Ui.tap(v, "Natural");
        assertEquals(100, sp.getInt("nvPace", -1)); assertEquals(0, sp.getInt("nvWarm", 99)); assertEquals(10, sp.getInt("nvClean", -1)); assertEquals(10, sp.getInt("nvSmooth", -1)); assertEquals(0, sp.getInt("nvRoom", -1));
    }

    @Test public void theDefaultsAreLightAndAnOldHeavyTuningIsResetOnce() {
        // v3.80-v3.84 had clean-up 25-45, room 8-10 and a pitch of up to +-4: it made the voice sound processed; the first run of the new version resets it
        sp.edit().putBoolean("nvFxV4", false).putInt("nvClean", 45).putInt("nvRoom", 10).putInt("nvSmooth", 35).putInt("nvPace", 92).putInt("nvPitch_lessac", 4).apply();
        VoiceFx.P p = NaturalVoice.fx(a, NaturalVoice.byId("lessac"), 1f);
        assertEquals(10, p.clean); assertEquals(0, p.room); assertEquals(10, p.smooth); assertEquals(1f, p.speed, 1e-4f);
        assertEquals("the stored pitch is kept but never beyond +-3", 3f, p.pitch, 0f);
        // and a later change by the user is not reset again
        sp.edit().putInt("nvClean", 50).apply();
        assertEquals(50, NaturalVoice.fx(a, NaturalVoice.byId("lessac"), 1f).clean);
    }

    @Test public void voiceSheetEverySliderSavesItsSetting() {
        a.showVoices();
        View v = Ui.dialogRoot();
        Ui.drag(v, "Speed of speech", 50 - 0);              // progress = value - min (70)
        assertEquals(NaturalVoice.PACE_MIN + 50, sp.getInt("nvPace", -1));
        Ui.drag(v, "Warmth", 12);                              // -6 .. +6 -> +6
        assertEquals(6, sp.getInt("nvWarm", -99));
        Ui.drag(v, "Noise clean-up (hiss)", 80);
        assertEquals(80, sp.getInt("nvClean", -1));
        Ui.drag(v, "Smoothness (less buzz, less metal)", 60);
        assertEquals(60, sp.getInt("nvSmooth", -1));
        Ui.drag(v, "Room (a studio feel)", 33);
        assertEquals(33, sp.getInt("nvRoom", -1));
        // the chain that the voice uses has them all
        VoiceFx.P p = NaturalVoice.fx(a, NaturalVoice.current(a), 1f);
        assertEquals(1.2f, p.speed, 1e-4f); assertEquals(6f, p.warmDb, 0f); assertEquals(80, p.clean); assertEquals(60, p.smooth); assertEquals(33, p.room);
    }

    @Test public void pitchSliderChangesThePitchOfTheVoiceYouHear() {
        a.showVoices();
        View v = Ui.dialogRoot();
        assertTrue("nothing playing: the pitch belongs to the voice in use", Ui.has(v, "Pitch · Lessac"));
        Ui.drag(v, "Pitch · Lessac", 6);                         // -3 .. +3 -> +3
        assertEquals(3, sp.getInt("nvPitch_lessac", 99));
        assertEquals(3f, NaturalVoice.fx(a, NaturalVoice.byId("lessac"), 1f).pitch, 0f);
        assertEquals("the other voice is not touched", 0f, NaturalVoice.fx(a, NaturalVoice.byId("ryan"), 1f).pitch, 0f);
        // the rule the slider follows: the voice whose sample is playing, then the one loading, then the one in use
        NaturalVoice.Voice ryan = NaturalVoice.byId("ryan");
        assertEquals("lessac", NaturalVoice.pitchOwner("lessac", "", ryan).id);
        assertEquals("lessac", NaturalVoice.pitchOwner("", "lessac", ryan).id);
        assertEquals("ryan", NaturalVoice.pitchOwner("", "", ryan).id);
        // back to Natural resets the pitch too
        Ui.tap(v, "Back to Natural");
        assertEquals(0, sp.getInt("nvPitch_lessac", 99));
        assertEquals(3, Ui.sliderOf(v, "Pitch · Lessac").getProgress());
    }

    @Test public void voiceListHasTwoMenAndOneWoman() {
        assertEquals(3, NaturalVoice.VOICES.length);
        a.showVoices();
        View v = Ui.dialogRoot();
        assertTrue(Ui.has(v, "Ryan")); assertTrue(Ui.has(v, "Lessac")); assertTrue(Ui.has(v, "Hudson"));
    }

    // ---------------------------------------------------------------- Ambient sound
    private static int highlighted(View root, String[] labels) {
        int n = 0;
        for (String l : labels) if (Ui.text(root, l).getCurrentTextColor() == Ds.ORANGE) n++;
        return n;
    }
    static String[] choices() { String[] l = new String[Ambient.N + 1]; l[0] = "None"; for (int i = 0; i < Ambient.N; i++) l[i + 1] = Ambient.name(i); return l; }

    @Test public void ambientPicksExactlyOneSoundAtATime() {
        a.showAmbient();
        View v = Ui.dialogRoot();
        assertEquals("one choice is marked at the start", 1, highlighted(v, choices()));
        Ui.tap(v, "Rain");
        assertEquals(100, sp.getInt("amb_0", -1));
        for (int i = 1; i < Ambient.N; i++) assertEquals("only Rain is on", 0, sp.getInt("amb_" + i, -1));
        assertEquals("only one choice is marked", 1, highlighted(v, choices()));
        assertEquals(Ds.ORANGE, Ui.text(v, "Rain").getCurrentTextColor());
        Ui.tap(v, "Campfire");
        assertEquals(0, sp.getInt("amb_0", -1)); assertEquals(100, sp.getInt("amb_2", -1));
        assertEquals(1, highlighted(v, choices()));
        assertEquals(Ds.ORANGE, Ui.text(v, "Campfire").getCurrentTextColor());
        assertEquals(2, Ambient.chosen(a));
        Ui.tap(v, "None");
        for (int i = 0; i < Ambient.N; i++) assertEquals(0, sp.getInt("amb_" + i, -1));
        assertEquals(1, highlighted(v, choices()));
        assertFalse(Ambient.configured(a));
    }

    @Test public void ambientNamesAreTheEightSounds() {
        String[] want = {"Rain", "Ocean waves", "Campfire", "Night crickets", "Morning birds", "Wind", "Deep space", "Soft music"};
        for (int i = 0; i < want.length; i++) assertEquals(want[i], Ambient.name(i));
        for (int i = 0; i < want.length; i++) assertTrue("recordings for " + want[i], AmbientCatalog.FILES[i].length >= 2);
    }

    @Test public void ambientVolumeAndMixer() {
        a.showAmbient();
        View v = Ui.dialogRoot();
        Ui.drag(v, "Volume", 30);
        assertEquals(30, sp.getInt("ambMaster", -1));
        Ui.tap(v, "Wind");
        assertEquals(5, Ambient.chosen(a));
        // the mixer is hidden until it is switched on
        assertFalse(Ambient.mixing(a));
        Ui.tap(v, "Mix several sounds");
        assertTrue(Ambient.mixing(a));
        assertEquals("the mixer starts from the sound that was playing", 100, sp.getInt("amb_5", -1));
        Ui.drag(v, "Wind", 0);
        Ui.drag(v, "Rain", 40); assertEquals(40, sp.getInt("amb_0", -1));
        Ui.drag(v, "Campfire", 70); assertEquals(70, sp.getInt("amb_2", -1));
        assertEquals("several are on: no single choice", -1, Ambient.chosen(a));
        assertEquals(2, Ambient.loudest(a));
        Ui.tap(v, "Mix several sounds");   // back to one: the loudest of the mix stays
        assertFalse(Ambient.mixing(a));
        assertEquals(2, Ambient.chosen(a));
        assertEquals(100, sp.getInt("amb_2", -1)); assertEquals(0, sp.getInt("amb_0", -1)); assertEquals(0, sp.getInt("amb_5", -1));
    }

    @Test public void ambientSummaryDescribesTheChoice() {
        assertTrue(Ambient.summary(a).startsWith("Off"));
        Ambient.choose(a, 1);
        assertEquals("Ocean waves", Ambient.summary(a));
        Ambient.choose(a, -1);
        assertTrue(Ambient.summary(a).startsWith("Off"));
    }

    @Test public void ambientTellsWhatItNeedsToDownload() {
        // nothing downloaded in a test: a picked sound says how big its recordings are, one that is not picked says when it is fetched
        assertTrue(AmbientLibrary.status(a, 0, true).startsWith("Needs a download of"));
        assertTrue(AmbientLibrary.status(a, 0, false).contains("downloaded when you switch it on"));
        assertFalse(AmbientLibrary.installed(a, 0));
    }

    @Test public void theAppOpensOnTheLibrary() {
        Store.setNum(a, "tab", 0);
        MainActivity f = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals(1, f.tab());
    }

    // ---------------------------------------------------------------- the countdown list
    @Test public void addingACountdownShowsItOnTheHomeScreen() {
        List<Cd> list = new ArrayList<>();
        Cd c = new Cd(); c.id = 1; c.label = "Holiday"; c.emoji = "🏖"; long today = java.time.LocalDate.now().toEpochDay(); c.target = today + 10; c.start = today - 5;   // days since 1970
        list.add(c);
        Store.save(a, list);
        Store.setNum(a, "tab", 0);
        a.showHome();
        assertTrue(Ui.has(screen(a), "Holiday"));
    }

    // ---------------------------------------------------------------- the library and Learn items
    @Test public void libraryScreensOpen() {
        a.learn.addSheet();
        a.learn.newBook();
        Item it = new Item(); it.id = 5; it.title = "Deep Work"; it.type = 2; it.mins = 300;
        Learn.upsert(a, it);
        a.learn.itemSheet(it, true, () -> {}, false);
        Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull(d);
        View v = d.getWindow().getDecorView();
        assertTrue("the time estimate has - / + buttons", Ui.has(v, "Time"));
        Ui.press(Ui.byDesc(v, "More Time"));
        assertTrue(Ui.texts(v).toString(), Ui.texts(v).stream().anyMatch(t -> t.endsWith(" min")));
        a.learn.pasteSheet(0, () -> {});
        a.learn.showPlanEditor(new Plan(), true);
    }

    private static boolean shows(View root, String t) {
        for (View v : Ui.all(root)) if (v instanceof TextView && t.contentEquals(((TextView) v).getText())) {
            for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x.getVisibility() != View.VISIBLE) return false;
            return true;
        }
        return false;
    }

    @Test public void theItemSheetOffersWhatTheTypeNeeds() {
        Item it = new Item(); it.id = 6; it.title = "x"; it.type = 0;
        a.learn.itemSheet(it, true, () -> {}, false);
        View v = Ui.dialogRoot();
        assertTrue(Ui.has(v, "📖 Book") && Ui.has(v, "🎙️ Podcast") && Ui.has(v, "▶️ Tutorial"));
        assertTrue(shows(v, "Book to read here (PDF or EPUB)") && shows(v, "Audio file from your phone") && shows(v, "Read it aloud for me"));
        assertFalse(shows(v, "Video from your phone"));
        Ui.tap(v, "🎙️ Podcast");
        // two links in a row, both kept
        android.widget.EditText link = null;
        for (View x : Ui.all(v)) if (x instanceof android.widget.EditText && "Paste a link (YouTube, Spotify, a course site…)".contentEquals(((android.widget.EditText) x).getHint())) link = (android.widget.EditText) x;
        assertNotNull(link);
        link.setText("https://youtu.be/one");
        Ui.tap(v, "+ Add link");
        link.setText("https://youtu.be/two");
        Ui.tap(v, "+ Add link");
        assertTrue(Ui.has(v, "🔗  youtu.be") );
        assertTrue(shows(v, "Add an audio file") && shows(v, "Add a video") && shows(v, "Add a link"));
        assertFalse(shows(v, "Book to read here (PDF or EPUB)"));
        assertFalse(shows(v, "Read it aloud for me"));
        Ui.tap(v, "▶️ Tutorial");
        assertTrue(shows(v, "Add a video") && shows(v, "Add a link"));
        assertFalse(shows(v, "Add an audio file"));
        assertFalse(shows(v, "Book to read here (PDF or EPUB)"));
        Ui.tap(v, "Save");
        Item saved = null;
        for (Item x : Learn.items(a)) if ("x".equals(x.title)) saved = x;
        assertNotNull(saved);
        assertEquals(2, saved.media.size());
        assertEquals("https://youtu.be/one", saved.url);
        assertEquals(2, Item.from(saved.toJsonSafe()).media.size());
    }

    // ---------------------------------------------------------------- everything that downloads runs in the background service
    private String nextServiceJob() {
        android.content.Intent i = org.robolectric.Shadows.shadowOf((android.app.Application) a.getApplicationContext()).getNextStartedService();
        return i == null ? null : i.getComponent().getClassName();
    }

    @Test public void aVoiceThatIsNotOnThePhoneDownloadsInTheBackground() {
        a.showVoices();
        View v = Ui.dialogRoot();
        Ui.tap(v, "Lessac");
        assertTrue("the screens see the download at once", NaturalVoice.downloading);
        assertEquals("lessac", NaturalVoice.downloadingId);
        assertEquals("a foreground service does the work", "com.taiyeb.daysleft.DownloadService", nextServiceJob());
    }

    @Test public void theSpeedTestRunsInTheBackground() {
        a.showBench();
        View v = Ui.dialogRoot();
        Ui.tap(v, "Start");
        assertTrue(VoiceBench.running);
        assertEquals("com.taiyeb.daysleft.DownloadService", nextServiceJob());
        VoiceBench.running = false;
    }

    @Test public void pickingASoundFetchesItsRecordingsInTheBackground() {
        a.showAmbient();
        View v = Ui.dialogRoot();
        Ui.tap(v, "Rain");
        assertEquals("the pick starts the download", 0, AmbientLibrary.dlScene);
        assertEquals("com.taiyeb.daysleft.DownloadService", nextServiceJob());
        assertTrue("the sheet says so", AmbientLibrary.status(a, 0, true).startsWith("Downloading"));
        // the engine is on (it plays nothing until the recordings are here)
        assertTrue(Ambient.configured(a));
    }
}
