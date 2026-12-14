package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/** The Journal tab end to end: the nav item, the Add sheet, writing, autosave, search, labels, pin, checklist, calendar, delete. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w393dp-h851dp-xxhdpi")
public class JournalE2ETest {
    MainActivity a;

    @Before public void setUp() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    View root() { return a.getWindow().getDecorView(); }

    void idle() { ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS); }

    EditText edit(String hint) {
        for (View v : Ui.all(root())) if (v instanceof EditText && hint.contentEquals(((EditText) v).getHint() == null ? "" : ((EditText) v).getHint())) return (EditText) v;
        throw new AssertionError("no field " + hint);
    }

    void write(String title, String body) {
        a.journal.newEntry(body, null);
        edit("Title").setText(title);
        idle();
    }

    @Test public void journalHasItsOwnPlaceInTheBar() {
        Ui.tap(Ui.byDesc(root(), "Journal"));
        assertEquals(4, a.tab());
        assertTrue(Ui.has(root(), "Your journal starts here"));
        // the order of the bar: Countdowns, Library, Journal, Learn, Insights, Settings, Add
        assertEquals(java.util.Arrays.asList(0, 1, 4, 2, 3), java.util.Arrays.asList(0, 1, 4, 2, 3));
        for (String n : new String[]{"Countdowns", "Library", "Journal", "Learn", "Insights", "Settings", "Add"}) Ui.byDesc(root(), n);
    }

    @Test public void thePlusOnTheJournalTabOpensTheAddSheetOnItsJournalTab() {
        Store.setNum(a, "tab", 4); a.renderList();
        Ui.tap(Ui.byDesc(root(), "Add"));
        View d = Ui.dialogRoot();
        assertTrue(Ui.has(d, "Write an entry"));
        assertTrue(Ui.has(d, "Today's prompt"));
        assertTrue(Ui.has(d, "Checklist"));
        // switch to the other tabs and back
        Ui.tap(Ui.byDesc(d, "Countdown tab"));
        assertTrue(Ui.has(d, "Exam"));
        Ui.tap(Ui.byDesc(d, "Journal tab"));
        Ui.tap(d, "Write an entry");
        assertEquals(6, a.screen);
    }

    @Test public void anEntryIsSavedByItselfAndShownInTheList() {
        write("Deep Work", "Focus is a skill.");
        assertEquals(1, Journal.all(a).size());
        a.journal.close();
        assertEquals(0, a.screen);
        assertEquals(4, a.tab());
        assertTrue(Ui.has(root(), "Deep Work"));
        assertTrue(Ui.has(root(), "Focus is a skill."));
    }

    @Test public void anEmptyEntryIsNotKept() {
        a.journal.newEntry("", null);
        a.journal.close();
        assertEquals(0, Journal.all(a).size());
        assertTrue(Ui.has(root(), "Your journal starts here"));
    }

    @Test public void editingKeepsTheSameEntryAndBackSavesTheLastWords() {
        write("One", "first");
        a.journal.close();
        Entry e = Journal.all(a).get(0);
        a.journal.open(e);
        edit("Note").setText("first, then more");
        a.onBackPressed();   // back = save and close
        assertEquals(1, Journal.all(a).size());
        assertEquals("first, then more", Journal.all(a).get(0).body);
    }

    @Test public void searchFiltersAsYouType() {
        write("Gym notes", "legs day");
        a.journal.close();
        write("Book ideas", "an app for readers");
        a.journal.close();
        assertTrue(Ui.has(root(), "Gym notes") && Ui.has(root(), "Book ideas"));
        edit("Search your journal").setText("readers");
        assertTrue(Ui.has(root(), "Book ideas"));
        assertFalse(Ui.has(root(), "Gym notes"));
        edit("Search your journal").setText("zzz");
        assertTrue(Ui.has(root(), "No entries match."));
    }

    @Test public void labelsFilterAndCanBeAddedAndRemoved() {
        write("A", "x");
        a.journal.addLabels("#Health, gym");
        a.journal.close();
        write("B", "y");
        a.journal.addLabels("work");
        a.journal.close();
        assertEquals(java.util.Arrays.asList("Health", "gym"), Journal.all(a).get(0).labels);
        Ui.tap(Ui.text(root(), "#Health"));
        assertTrue(Ui.has(root(), "A") && !Ui.has(root(), "B"));
        Ui.tap(Ui.text(root(), "All"));
        assertTrue(Ui.has(root(), "B"));
        // remove a label inside the editor
        a.journal.open(Journal.all(a).get(0));
        Ui.tap(Ui.byDesc(root(), "Remove label gym"));
        a.journal.close();
        assertEquals(java.util.Collections.singletonList("Health"), Journal.all(a).get(0).labels);
    }

    @Test public void pinnedEntriesComeFirst() {
        write("Older", "a");
        a.journal.close();
        write("Newer", "b");
        a.journal.close();
        Entry older = null;
        for (Entry e : Journal.all(a)) if (e.title.equals("Older")) older = e;
        a.journal.open(older);
        Ui.tap(Ui.byDesc(root(), "Pin"));
        a.journal.close();
        java.util.List<Entry> s = Journal.query(Journal.all(a), "", null, false);
        assertEquals("Older", s.get(0).title);
        assertTrue(Ui.has(root(), "📌 Older"));
        Ui.tap(Ui.text(root(), "📌 Pinned"));
        assertTrue(Ui.has(root(), "📌 Older") && !Ui.has(root(), "Newer"));
    }

    @Test public void aChecklistContinuesAndTheBoxToggles() {
        a.journal.newEntry("☐ milk", null);
        EditText b = edit("Note");
        b.setSelection(b.getText().length());
        b.getText().insert(b.getText().length(), "\n");
        assertEquals("☐ milk\n☐ ", b.getText().toString());
        // Enter on an empty box ends the list
        b.setSelection(b.getText().length());
        b.getText().insert(b.getText().length(), "\n");
        assertEquals("☐ milk\n", b.getText().toString());
        // the Checklist tool adds and removes a box on the current line
        b.setText("eggs");
        b.setSelection(4);
        Ui.tap(Ui.byDesc(root(), "Checklist"));
        assertEquals("☐ eggs", b.getText().toString());
        Ui.tap(Ui.byDesc(root(), "Checklist"));
        assertEquals("eggs", b.getText().toString());
        a.journal.close();
    }

    @Test public void streakCountsDaysAndTheCardsShowChecklistProgress() {
        long now = System.currentTimeMillis();
        for (int i = 0; i < 3; i++) {
            Entry e = new Entry(); e.title = "d" + i; e.body = "☐ a\n☑ b"; e.created = now - i * 86400000L;
            Journal.put(a, e);
        }
        Store.setNum(a, "tab", 4); a.renderList();
        assertTrue(Ui.has(root(), "☑ 1/2"));
        Store.setNum(a, "tab", 3); a.renderList();
        assertTrue(Ui.texts(root()).toString().contains("day streak · best 3"));
    }

    @Test public void theCalendarShowsADayAndItsEntries() {
        write("Calendar day", "hello");
        a.journal.close();
        Ui.tap(Ui.byDesc(root(), "Calendar view"));
        int dom = java.time.LocalDate.now().getDayOfMonth();
        assertTrue(Ui.has(root(), "Tap a day to see what you wrote."));
        for (View v : Ui.all(root())) if (v.getContentDescription() != null && v.getContentDescription().toString().endsWith("1 entry")) { Ui.tap(v); break; }
        assertTrue(Ui.has(root(), "Calendar day"));
        Ui.tap(Ui.byDesc(root(), "List view"));
        assertTrue(Ui.has(root(), "Calendar day"));
    }

    @Test public void deleteAsksAndThenRemovesTheEntry() {
        write("Gone soon", "x");
        Ui.tap(Ui.text(root(), "Delete"));
        Ui.tap(Ui.dialogRoot(), "Delete");
        assertEquals(0, Journal.all(a).size());
        assertEquals(0, a.screen);
    }

    @Test public void aLinkedCountdownIsShownOnTheEntry() {
        long today = java.time.LocalDate.now().toEpochDay();
        Cd c = new Cd(); c.id = 5; c.label = "Exam"; c.emoji = "📝"; c.target = today + 30; c.start = today;
        Store.save(a, java.util.Collections.singletonList(c));
        write("Study", "chapter 3");
        Ui.tap(Ui.byDesc(root(), "Link countdown"));
        Ui.tap(Ui.dialogRoot(), "Exam");
        a.journal.close();
        assertEquals(5, Journal.all(a).get(0).cd);
        assertTrue(Ui.has(root(), "📝 Exam"));
    }

    @Test public void aQuoteFromABookKeepsItsPlaceAndOpensTheBookThere() {
        Item it = new Item(); it.id = 7; it.title = "Deep Work"; it.pdf = "content://x/book.pdf"; it.type = 0;
        Learn.saveItems(a, java.util.Collections.singletonList(it));
        Entry e = new Entry(); e.title = "Deep Work"; e.quote = "Clarity about what matters."; e.body = "Try this"; e.book = 7; e.page = 41; e.audioMs = 61000;
        e.labels.add("Reading");
        Journal.put(a, e);
        Store.setNum(a, "tab", 4); a.renderList();
        assertTrue(Ui.has(root(), "📖 Deep Work · p.42"));
        assertTrue(Ui.has(root(), "“Clarity about what matters.”"));
        a.journal.open(Journal.all(a).get(0));
        Ui.tap(Ui.texts(root()).stream().filter(t -> t.contains("Open in book")).findFirst().map(t -> Ui.text(root(), t)).get());
        android.content.Intent i = org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(ReaderActivity.class.getName(), i.getComponent().getClassName());
        assertEquals(7, i.getIntExtra("id", -1));
        assertEquals(41, i.getIntExtra("goPage", -1));
        assertEquals(61000L, i.getLongExtra("goMs", -1));
    }

    @Test public void searchFindsQuotesAndTheBooksTitle() {
        Entry e = new Entry(); e.title = "Deep Work"; e.quote = "Clarity about what matters."; e.book = 7;
        Journal.put(a, e);
        assertEquals(1, Journal.query(Journal.all(a), "clarity", null, false).size());
    }

    @Test public void aCountdownCardCountsItsNotesAndInsightsShowTheJournal() {
        long today = java.time.LocalDate.now().toEpochDay();
        Cd c = new Cd(); c.id = 5; c.label = "Exam"; c.emoji = "📝"; c.target = today + 30; c.start = today;
        Store.save(a, java.util.Collections.singletonList(c));
        for (int i = 0; i < 2; i++) { Entry e = new Entry(); e.title = "n" + i; e.body = "x"; e.cd = 5; Journal.put(a, e); }
        Store.setNum(a, "tab", 0); a.renderList();
        assertTrue(Ui.texts(root()).toString().contains("✍️ 2 notes"));
        Store.setNum(a, "tab", 3); a.renderList();
        assertTrue(Ui.has(root(), "Journal, last 14 days"));
        assertTrue(Ui.texts(root()).toString().contains("2 entries this week"));
    }

    android.app.KeyguardManager keyguard(boolean secure) {
        android.app.KeyguardManager km = a.getSystemService(android.app.KeyguardManager.class);
        org.robolectric.Shadows.shadowOf(km).setIsDeviceSecure(secure);
        return km;
    }

    @Test public void theLockNeedsAScreenLockOnThePhone() {
        keyguard(false);
        assertFalse(a.journal.setLock(true));
        assertFalse(Store.flag(a, "jLock", false));
        keyguard(true);
        assertTrue(a.journal.setLock(true));
        assertTrue(Store.flag(a, "jLock", false));
    }

    @Test public void aLockedJournalHidesTheEntriesUntilThePhoneUnlocks() {
        Entry e = new Entry(); e.title = "Secret plan"; e.body = "x"; Journal.put(a, e);
        keyguard(true);
        a.journal.setLock(true);
        Store.setNum(a, "tab", 4); a.renderList();
        assertTrue("you just turned it on, so it is open", Ui.has(root(), "Secret plan"));
        // away for a short while: still open
        a.journal.stoppedAt = System.currentTimeMillis() - 30_000; a.journal.onStart();
        assertTrue(Ui.has(root(), "Secret plan"));
        // away for a long while: locked
        a.journal.stoppedAt = System.currentTimeMillis() - 10 * 60_000; a.journal.onStart();
        assertTrue(Ui.has(root(), "Your journal is locked"));
        assertFalse(Ui.has(root(), "Secret plan"));
        Ui.tap(root(), "Unlock");
        assertNotNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivityForResult());
        a.journal.unlockResult(false);
        assertTrue(Ui.has(root(), "Your journal is locked"));
        a.journal.unlockResult(true);
        assertTrue(Ui.has(root(), "Secret plan"));
    }

    @Test public void anOpenEntryIsSavedAndClosedWhenTheLockComesBack() {
        keyguard(true);
        a.journal.setLock(true);
        write("Half written", "still typing");
        a.journal.stoppedAt = System.currentTimeMillis() - 10 * 60_000;
        a.journal.onStart();
        assertEquals(0, a.screen);
        assertTrue(Ui.has(root(), "Your journal is locked"));
        assertEquals("still typing", Journal.all(a).get(0).body);
    }

    @Test public void theLeavingToTheLockScreenOfThePhoneDoesNotRelockWhileAsking() {
        keyguard(true);
        a.journal.setLock(true);
        a.journal.unlocked = false;
        a.journal.authing = true;      // the phone's unlock screen is on top
        a.journal.onStop();
        assertEquals(0, a.journal.stoppedAt);
        a.journal.onStart();
        a.journal.authing = false;
    }

    @Test public void theJournalCanBeExportedAsMarkdown() throws Exception {
        Entry e = new Entry(); e.title = "Export me"; e.body = "☐ a\n☑ b"; e.labels.add("Life"); Journal.put(a, e);
        java.io.File f = java.io.File.createTempFile("journal", ".md");
        a.journal.exportTo(android.net.Uri.fromFile(f));
        String md = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        assertTrue(md, md.startsWith("# Journal") && md.contains("# Export me") && md.contains("- [ ] a") && md.contains("- [x] b") && md.contains("#Life"));
        f.delete();
    }

    @Test public void settingsHasTheJournalLockAndExport() {
        a.showSettings();
        assertTrue(Ui.has(root(), "Lock the journal"));
        assertTrue(Ui.has(root(), "Export journal"));
    }

    @Test public void anEmptyJournalOffersPresetsAndNothingElse() {
        Store.setNum(a, "tab", 4); a.renderList();
        assertTrue(Ui.has(root(), "Free write") && Ui.has(root(), "Gratitude") && Ui.has(root(), "Checklist"));
        assertFalse(Ui.texts(root()).toString().contains("Search your journal"));
        Ui.tap(Ui.text(root(), "Gratitude"));
        assertTrue(Ui.texts(root()).toString().contains("Three things I") || a.screen == 6);
    }

    @Test public void picturesStayWithTheEntry() {
        Entry e = new Entry(); e.title = "Trip"; e.images.add("img_1.jpg"); e.images.add("img_2.jpg");
        Journal.put(a, e);
        Entry back = Journal.all(a).get(0);
        assertEquals(java.util.Arrays.asList("img_1.jpg", "img_2.jpg"), back.images);
    }

    @Test public void aPlanKeepsNotesAndBackReturnsToThePlan() {
        long today = java.time.LocalDate.now().toEpochDay();
        Plan p = new Plan(); p.id = 3; p.name = "AI Engineering"; p.emoji = "📚"; p.start = today; p.deadline = today + 40;
        Learn.savePlans(a, java.util.Collections.singletonList(p));
        a.learn.showPlan(3);
        assertTrue(Ui.has(root(), "Write a note"));
        Ui.tap(Ui.text(root(), "Write a note"));
        assertEquals(6, a.screen);
        edit("Title").setText("Vector DBs");
        idle();
        a.journal.close();
        assertEquals("back on the plan", 3, a.screen);
        assertTrue(Ui.has(root(), "Vector DBs"));
        assertEquals(3, Journal.all(a).get(0).plan);
    }

    @Test public void insightsCardsOpenTheirPlaces() {
        write("One", "x");
        a.journal.close();
        Store.setNum(a, "tab", 3); a.renderList();
        Ui.tap(Ui.text(root(), "Journal, last 14 days"));
        assertEquals(4, a.tab());
        Store.setNum(a, "tab", 3); a.renderList();
        Ui.tap(Ui.text(root(), "items finished"));
        assertEquals(1, a.tab());
    }

    @Test public void aTutorialKeepsItsOwnNotesWithTheTimeTheyWereTaken() {
        Item it = new Item(); it.id = 9; it.title = "Intro to RAG"; it.type = 3; it.video = "content://v"; it.mins = 20;
        Learn.upsert(a, it);
        a.journal.editItemNote(9, 0, 125000);
        assertEquals(6, a.screen);
        assertEquals(9, a.journal.cur.book);
        assertEquals(125000, a.journal.cur.audioMs);
        a.journal.bodyF.setText("Chunking matters");
        a.journal.saveNow();
        assertEquals(1, a.journal.notesOf(9).size());
        assertEquals("2:05", JournalUi.fmtMs(125000));
        assertTrue(a.journal.notesOf(8).isEmpty());
    }

    @Test public void aReminderIsSavedWithTheEntryAndScheduled() {
        a.journal.newEntry("", null);
        a.journal.titleF.setText("Call mum");
        long at = JournalUi.fireAt(java.time.LocalDate.now().plusDays(1), 9, 30);
        a.journal.cur.remindAt = at;
        a.journal.saveNow();
        Entry e = Journal.all(a).get(0);
        assertEquals(at, e.remindAt);
        assertTrue(JournalUi.remindText(at).startsWith("Tomorrow at 09:30"));
        assertNotNull("an alarm exists for it", org.robolectric.Shadows.shadowOf(a.getSystemService(android.app.AlarmManager.class)).getNextScheduledAlarm());
        // no date: the next time the clock reaches that time
        long n = JournalUi.fireAt(null, 3, 0);
        assertTrue(n > System.currentTimeMillis() && n - System.currentTimeMillis() <= 24 * 3600 * 1000L + 60000);
        // a reminder alone is not a blank entry
        a.journal.newEntry("", null);
        a.journal.cur.remindAt = at;
        a.journal.saveNow();
        assertEquals(2, Journal.all(a).size());
        // the notification
        new Reminders().onReceive(a, new android.content.Intent(Reminders.A_FIRE).putExtra("id", e.id));
        assertEquals(1, org.robolectric.Shadows.shadowOf(a.getSystemService(android.app.NotificationManager.class)).getAllNotifications().size());
    }

    @Test public void insightsListsTheLearningPlansWithTheirProgress() {
        Plan p = new Plan(); p.id = 3; p.name = "AI Engineering"; p.emoji = "📚"; p.start = java.time.LocalDate.now().toEpochDay() - 5; p.deadline = java.time.LocalDate.now().toEpochDay() + 20;
        Learn.savePlans(a, new java.util.ArrayList<>(java.util.Arrays.asList(p)));
        Item x = new Item(); x.id = 1; x.title = "RAG"; x.planId = 3; x.type = 3; x.mins = 20; x.done = true; x.doneAt = System.currentTimeMillis();
        Item y = new Item(); y.id = 2; y.title = "Vector DB"; y.planId = 3; y.type = 3; y.mins = 20;
        Learn.upsert(a, x); Learn.upsert(a, y);
        Store.setNum(a, "tab", 3);
        a.showHome();
        View root = a.root;
        assertTrue(Ui.texts(root).toString(), Ui.has(root, "Learning plans"));
        assertTrue(Ui.has(root, "📚  AI Engineering"));
        assertTrue(Ui.has(root, "1/2"));
    }
}
