package com.taiyeb.daysleft;

import static org.junit.Assert.*;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Habits end to end: the Goals switch, templates, one-tap ticking of every kind, the page and calendar, notes, reminders, tasks, insights, small screens. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w393dp-h851dp-xxhdpi")
public class HabitE2ETest {
    MainActivity a;
    Context app;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    View root() { return a.getWindow().getDecorView(); }

    void idle() { ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS); }

    long today() { return Habits.today(a); }

    void goHabits() { Store.setNum(a, "tab", 0); Store.setNum(a, "goalsView", 1); a.showHome(); }

    /** Creates a habit from a template the way a person does: the editor opens, Create habit is tapped. */
    Habit create(String template) {
        a.habits.startTemplate(template);
        assertEquals(8, a.screen);
        Ui.tap(root(), "Create habit");
        assertEquals(0, a.screen);
        for (Habit h : Habits.all(a)) if (h.name.equals(template)) return h;
        throw new AssertionError("habit not saved: " + template + " " + Habits.all(a).size());
    }

    Habit fresh(Habit h) { return Habits.get(a, h.id); }

    @Test public void theGoalsTabSwitchesBetweenCountdownsAndHabits() {
        Store.setNum(a, "tab", 0); a.renderList();
        Ui.byDesc(root(), "Show countdowns");
        Ui.tap(Ui.byDesc(root(), "Show habits"));
        assertEquals(1, a.habits.goalsView());
        assertTrue(Ui.has(root(), "No habits yet"));
        for (String[] t : Habit.TEMPLATES) assertTrue(t[1], Ui.has(root(), t[1]));
        assertTrue(Ui.has(root(), "Task for today"));
        Ui.tap(Ui.byDesc(root(), "Show countdowns"));
        assertEquals(0, a.habits.goalsView());
        assertTrue("the countdown empty state is back", Ui.has(root(), "Nothing counting down yet"));
    }

    @Test public void theAddSheetOffersHabitsAndATaskOnTheGoalsTab() {
        Store.setNum(a, "tab", 0); a.renderList();
        Ui.tap(Ui.byDesc(root(), "Add"));
        View d = Ui.dialogRoot();
        assertTrue(Ui.has(d, "Exam"));
        assertTrue(Ui.has(d, "Five daily prayers"));
        assertTrue(Ui.has(d, "Task for today"));
        Ui.tap(d, "Quit smoking");
        assertEquals(8, a.screen);
        assertEquals(1, a.habits.goalsView());
        assertEquals("Quit smoking", ((EditText) Ui.all(root()).stream().filter(v -> v instanceof EditText && "Habit name".contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())).findFirst().get()).getText().toString());
    }

    @Test public void fivePrayersAreFivePartsThatTickOneByOne() {
        Habit h = create("Five daily prayers");
        assertEquals(Habit.PARTS, h.kind);
        assertEquals(5, h.parts.size());
        assertTrue(h.remind);
        assertTrue(Ui.has(root(), "Five daily prayers"));
        for (String p : new String[]{"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"}) assertTrue(p, Ui.has(root(), p));
        assertTrue(Ui.has(root(), "0 of 5"));
        Ui.tap(Ui.byDesc(root(), "Tick Fajr"));
        assertEquals(1, fresh(h).partsDone(today()));
        assertTrue(Ui.has(root(), "1 of 5"));
        Ui.tap(Ui.byDesc(root(), "Untick Fajr"));
        assertEquals(0, fresh(h).partsDone(today()));
        Ui.tap(Ui.byDesc(root(), "Tick all parts"));
        assertEquals(Habit.DONE, fresh(h).state(today(), today()));
        assertEquals(1, fresh(h).streak(today()));
        Ui.tap(Ui.byDesc(root(), "Clear all parts"));
        assertNull(fresh(h).at(today()));
    }

    @Test public void stepsAreACountThatReachesItsTarget() {
        Habit h = create("10,000 steps");
        assertEquals(Habit.NUMBER, h.kind);
        assertTrue(Ui.has(root(), "0 / 10,000 steps"));
        Ui.tap(Ui.byDesc(root(), "Add 1000"));
        assertEquals(1000, fresh(h).value(today()));
        assertTrue(Ui.has(root(), "1,000 / 10,000 steps"));
        for (int i = 0; i < 9; i++) Ui.tap(Ui.byDesc(root(), "Add 1000"));
        assertEquals(Habit.DONE, fresh(h).state(today(), today()));
    }

    private boolean hasDesc(String d) { try { Ui.byDesc(root(), d); return true; } catch (AssertionError e) { return false; } }

    @Test public void aStepCountCanBeTakenBackFromTheCard() {
        Habit h = create("10,000 steps");
        assertFalse(hasDesc("Take off 1000"));
        for (int i = 0; i < 10; i++) Ui.tap(Ui.byDesc(root(), "Add 1000"));
        assertEquals(Habit.DONE, fresh(h).state(today(), today()));
        Ui.tap(Ui.byDesc(root(), "Take off 1000"));
        assertEquals(9000, fresh(h).value(today()));
        assertEquals(Habit.DONE != fresh(h).state(today(), today()), true);
        for (int i = 0; i < 9; i++) Ui.tap(Ui.byDesc(root(), "Take off 1000"));
        assertEquals(0, fresh(h).value(today()));
        assertFalse(hasDesc("Take off 1000"));
    }

    @Test public void aFinishedHabitStaysReachableAndCanStartAgain() {
        Habit h = create("Quit smoking");
        Habit f = fresh(h);
        f.start = today() - 40; f.end = today() - 11;
        Habits.put(a, f);
        goHabits();
        assertTrue(Ui.has(root(), "FINISHED AND ARCHIVED · 1"));
        Store.setFlag(a, "hOldOpen", true);
        a.renderList();
        assertTrue("the finished habit is listed", Ui.has(root(), "Quit smoking"));
        a.habits.showPage(h.id);
        Ui.tap(root(), "Start again");
        Ui.tap(Ui.dialogRoot(), "Start again");
        assertEquals("the old run keeps its days", today() - 40, fresh(h).start);
        Habit again = null;
        for (Habit x : Habits.all(a)) if (x.id != h.id && x.name.equals("Quit smoking")) again = x;
        assertNotNull("a new run exists", again);
        assertEquals(today(), again.start);
        assertEquals(30, again.length());
    }

    @Test public void anArchivedHabitCanComeBack() {
        Habit h = create("Study daily");
        Habit f = fresh(h);
        f.archived = true;
        Habits.put(a, f);
        goHabits();
        Store.setFlag(a, "hOldOpen", true);
        a.renderList();
        a.habits.showPage(h.id);
        Ui.tap(root(), "Bring it back");
        assertFalse(fresh(h).archived);
    }

    @Test public void lookingAtAPastDayBeforeTheStartDoesNotMoveTheStart() {
        Habit h = create("Study daily");
        long start = fresh(h).start;
        a.habits.daySheet(h.id, start - 3);
        assertEquals("the sheet alone changes nothing", start, fresh(h).start);
        Ui.tap(Ui.dialogRoot(), "Done");
        assertEquals("a real change moves it", start - 3, fresh(h).start);
    }

    @Test public void removingAPrayerKeepsTheOtherTicksOnTheirOwnPrayer() {
        Habit h = create("Five daily prayers");
        Habit f = fresh(h);
        f.setPart(today(), 3, true);   // Maghrib
        Habits.put(a, f);
        a.habits.editor.show(fresh(h), false);
        a.habits.editor.cur.parts.remove(2);   // Asr
        Ui.tap(root(), "Save changes");
        Habit g = fresh(h);
        assertEquals(4, g.parts.size());
        assertEquals("Maghrib", g.parts.get(2).name);
        assertTrue("Maghrib is still ticked", g.partDone(today(), 2));
        assertFalse(g.partDone(today(), 3));
    }

    @Test public void leavingTheEditorAfterAChangeAsksFirst() {
        Habit h = create("Study daily");
        a.habits.editor.show(fresh(h), false);
        a.habits.editor.cur.name = "Study hard";
        a.habits.editor.back();
        assertEquals("still in the editor, a question is open", 8, a.screen);
        a.habits.editor.dirty = null;
        a.habits.editor.back();
        assertEquals(7, a.screen);
    }

    @Test public void aWeeklyHabitReadsHowManyThisWeekAndIsDoneOnceTheTargetIsMet() {
        Habit h = create("Study daily");
        Habit f = fresh(h);
        f.perWeek = 1; f.days = 127;
        Habits.put(a, f);
        goHabits();
        assertTrue(Ui.has(root(), "0 of 1 this week"));
        f = fresh(h);
        long ws = Habit.weekStartOf(today());
        f.setCheck(ws, true);
        f.start = ws - 7;
        Habits.put(a, f);
        goHabits();
        assertTrue("target reached", fresh(h).weekMet(today(), today()));
        assertTrue(Ui.has(root(), "1 of 1 this week"));
        assertTrue("counts as done for the day", HabitUi.dayOk(fresh(h), today(), today()));
        assertFalse("no more reminders once met", fresh(h).due(0, today()));
    }

    @Test public void quittingIsCleanUntilYouSlipAndOneTapUndoesIt() {
        Habit h = create("Quit smoking");
        assertEquals(Habit.QUIT, h.kind);
        assertEquals(30, h.length());
        assertTrue(Ui.has(root(), "Day 1 of 30 · 1 day clean"));
        Ui.tap(Ui.byDesc(root(), "I slipped"));
        View d = Ui.dialogRoot();
        Ui.tap(d, "I slipped");
        assertEquals(Habit.SLIP, fresh(h).state(today(), today()));
        assertEquals(0, fresh(h).streak(today()));
        assertTrue(Ui.has(root(), "Day 1 of 30 · Slipped, streak restarts"));
        Ui.tap(Ui.byDesc(root(), "Undo the slip"));
        assertEquals(Habit.DONE, fresh(h).state(today(), today()));
    }

    @Test public void aPlainHabitIsTickedAndUntickedWithOneTap() {
        Habit h = create("Study daily");
        Ui.tap(Ui.byDesc(root(), "Done"));
        assertEquals(Habit.DONE, fresh(h).state(today(), today()));
        assertEquals(1, fresh(h).streak(today()));
        Ui.tap(Ui.byDesc(root(), "Undo"));
        assertNull(fresh(h).at(today()));
    }

    @Test public void theWeekStripPicksAnotherDayToCorrect() {
        Habit h = create("Study daily");
        h.start = today() - 10;
        Habits.put(a, h);
        goHabits();
        Ui.tap(Ui.byDesc(root(), "Yesterday"));
        assertEquals(today() - 1, a.habits.sel);
        assertTrue(Ui.has(root(), "Yesterday"));
        Ui.tap(Ui.byDesc(root(), "Done"));
        assertEquals(Habit.DONE, fresh(h).state(today() - 1, today()));
        assertNull("today untouched", fresh(h).at(today()));
    }

    @Test public void theHabitPageShowsStreaksACalendarAndCorrectsAnyDay() {
        Habit h = create("Study daily");
        h.start = today() - 20;
        for (long d = today() - 5; d < today(); d++) h.setCheck(d, true);
        Habits.put(a, h);
        a.habits.showPage(h.id);
        assertEquals(7, a.screen);
        assertTrue(Ui.has(root(), "Current streak"));
        assertTrue(Ui.has(root(), "Best streak"));
        assertTrue(Ui.has(root(), "Last 30 days"));
        assertTrue(Ui.has(root(), "5"));
        // a missed day in the calendar opens the day sheet and can be backdated
        View missed = null;
        for (View v : Ui.all(root())) if (v.getContentDescription() != null && v.getContentDescription().toString().endsWith(", missed") && v.hasOnClickListeners()) { missed = v; break; }
        assertNotNull("a missed day is marked", missed);
        Ui.tap(missed);
        View d = Ui.dialogRoot();
        Ui.tap(d, "Done");
        int done = 0;
        for (int[] l : fresh(h).log.values()) if (l[0] == 1) done++;
        assertEquals(6, done);
        // Back from the page returns to the Habits view
        a.onBackPressed();
        assertEquals(0, a.screen);
        assertEquals(1, a.habits.goalsView());
        assertTrue(Ui.has(root(), "Study daily"));
    }

    @Test public void aNoteOnAHabitKeepsItsLinkAndBackReturnsToThePage() {
        Habit h = create("Study daily");
        a.habits.showPage(h.id);
        Ui.tap(root(), "Add note");
        assertEquals(6, a.screen);
        for (View v : Ui.all(root())) if (v instanceof EditText && "Note".contentEquals(((EditText) v).getHint() == null ? "" : ((EditText) v).getHint())) ((EditText) v).setText("Read two chapters, felt focused.");
        idle();
        a.journal.close();
        assertEquals(7, a.screen);
        List<Entry> es = Journal.all(a);
        assertEquals(1, es.size());
        assertEquals(h.id, es.get(0).habit);
        assertTrue(Ui.has(root(), "NOTES"));
        // the journal tab shows it with the habit chip
        Store.setNum(a, "tab", 4); a.showHome();
        assertTrue(Ui.texts(root()).toString(), Ui.texts(root()).stream().anyMatch(s -> s.contains("Study daily")));
    }

    @Test public void theEditorBuildsAChecklistHabitWithTimesAndSavesIt() {
        a.habits.editor.show(Habit.template("Custom", today()), true);
        for (View v : Ui.all(root())) if (v instanceof EditText && "Habit name".contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) ((EditText) v).setText("Evening routine");
        Ui.tap(root(), "Checklist");
        assertEquals(Habit.PARTS, a.habits.editor.cur.kind);
        assertEquals(1, a.habits.editor.cur.parts.size());
        Ui.tap(root(), "+ Add a part");
        assertEquals(2, a.habits.editor.cur.parts.size());
        a.habits.editor.cur.parts.get(0).name = "Tidy up";
        a.habits.editor.cur.parts.get(1).name = "Read";
        a.habits.editor.cur.parts.get(1).min = 21 * 60;
        a.habits.editor.cur.remind = true;
        Ui.tap(root(), "Create habit");
        Habit h = Habits.all(a).get(0);
        assertEquals("Evening routine", h.name);
        assertEquals(2, h.parts.size());
        assertEquals(1, h.reminders().size());
        assertEquals(1, h.reminders().get(0)[0]);
    }

    @Test public void aChecklistNeedsAtLeastOnePartAndAWeekdayHabitAtLeastOneDay() {
        a.habits.editor.show(Habit.template("Custom", today()), true);
        a.habits.editor.cur.kind = Habit.CHECK;
        a.habits.editor.cur.days = 0;
        Ui.tap(root(), "Create habit");
        assertEquals("stays in the editor", 8, a.screen);
        assertTrue(Habits.all(a).isEmpty());
    }

    @Test public void reminderAlarmsFollowTheHabitAndTheNotificationHasDoneAndSnooze() {
        AlarmManager am = app.getSystemService(AlarmManager.class);
        int before = Shadows.shadowOf(am).getScheduledAlarms().size();
        Habit h = create("Five daily prayers");
        assertEquals("one alarm per prayer", before + 5, Shadows.shadowOf(am).getScheduledAlarms().size());
        // an alarm goes off: Fajr is not done, so a notification with Done + Snooze appears
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        new HabitReminders().onReceive(app, new Intent(app, HabitReminders.class).setAction(HabitReminders.A_FIRE).putExtra("id", h.id).putExtra("slot", 0));
        assertEquals(1, Shadows.shadowOf(nm).size());
        android.app.Notification n = Shadows.shadowOf(nm).getAllNotifications().get(0);
        assertEquals("Fajr", n.extras.getString(android.app.Notification.EXTRA_TITLE));
        assertEquals(2, n.actions.length);
        assertEquals("Done", n.actions[0].title.toString());
        assertEquals("the alarm set itself for tomorrow", before + 5, Shadows.shadowOf(am).getScheduledAlarms().size());
        // Done ticks the part and clears the notification
        new HabitReminders().onReceive(app, new Intent(app, HabitReminders.class).setAction(HabitReminders.A_DONE).putExtra("id", h.id).putExtra("slot", 0));
        assertTrue(fresh(h).partDone(today(), 0));
        assertEquals(0, Shadows.shadowOf(nm).size());
        // a done part is not reminded again
        new HabitReminders().onReceive(app, new Intent(app, HabitReminders.class).setAction(HabitReminders.A_FIRE).putExtra("id", h.id).putExtra("slot", 0));
        assertEquals(0, Shadows.shadowOf(nm).size());
        // deleting the habit takes the alarms away
        Habits.delete(app, h.id);
        assertEquals(before, Shadows.shadowOf(am).getScheduledAlarms().size());
    }

    @Test public void aPrivateHabitNeverNamesItselfInANotification() {
        Habit h = Habit.template("Study daily", today());
        h.name = "Secret thing";
        h.priv = true;
        h.remind = true;
        h.remindMins.clear(); h.remindMins.add(20 * 60);
        Habits.put(app, h);
        new HabitReminders().onReceive(app, new Intent(app, HabitReminders.class).setAction(HabitReminders.A_FIRE).putExtra("id", h.id).putExtra("slot", 20));
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        android.app.Notification n = Shadows.shadowOf(nm).getAllNotifications().get(0);
        assertEquals("Reminder", n.extras.getString(android.app.Notification.EXTRA_TITLE));
        assertNull(n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
    }

    @Test public void tasksCarryOverUntilYouDecide() {
        Habits.addTask(app, "Send the report", today() - 1);
        Habits.addTask(app, "Call the bank", today());
        Habits.addTask(app, "Plan next week", today() + 1);
        goHabits();
        assertTrue(Ui.has(root(), "Send the report"));
        assertTrue(Ui.has(root(), "from yesterday"));
        assertTrue(Ui.has(root(), "Call the bank"));
        assertFalse("tomorrow's task is not shown yet", Ui.has(root(), "Plan next week"));
        assertTrue(Ui.has(root(), "1 task planned for later"));
        // tick one
        Ui.tap(Ui.byDesc(root(), "Mark done"));
        int done = 0;
        for (Task t : Habits.tasks(app)) if (t.done) done++;
        assertEquals(1, done);
        // the open one can move to tomorrow
        Ui.tap(root(), "Call the bank");
        Ui.tap(Ui.dialogRoot(), "Move to tomorrow");
        for (Task t : Habits.tasks(app)) if (t.text.equals("Call the bank")) assertEquals(today() + 1, t.day);
        assertFalse(Ui.has(root(), "Call the bank"));
        // and one can be dropped
        Ui.tap(root(), "Send the report");
        Ui.tap(Ui.dialogRoot(), "Delete");
        Ui.tap(Ui.dialogRoot(), "Delete");   // asks first
        assertEquals(2, Habits.tasks(app).size());
    }

    @Test public void tasksAreAddedOnePerLine() {
        goHabits();
        a.habits.addTaskSheet(today());
        View d = Ui.dialogRoot();
        for (View v : Ui.all(d)) if (v instanceof EditText) ((EditText) v).setText("Buy milk\n\nEmail Sam\n");
        Ui.tap(d, "Add");
        assertEquals(2, Habits.tasks(app).size());
        assertTrue(Ui.has(root(), "Buy milk"));
        assertTrue(Ui.has(root(), "Email Sam"));
    }

    @Test public void insightsShowTheHabitsCardAndOpenTheHabitsView() {
        create("Study daily");
        Ui.tap(Ui.byDesc(root(), "Study daily done".equals("") ? "Done" : "Done"));
        Store.setNum(a, "tab", 3); a.renderList();
        assertTrue(Ui.has(root(), "Habits, last 14 days"));
        assertTrue(Ui.has(root(), "done today"));
        Ui.tap(root(), "Habits, last 14 days");
        assertEquals(0, a.tab());
        assertEquals(1, a.habits.goalsView());
    }

    @Test public void theCountdownLinkShowsOnTheHabitPage() {
        Cd c = a.preset("Exam", "📝", false, 18);
        List<Cd> l = new ArrayList<>(); l.add(c); Store.save(app, l);
        Habit h = Habit.template("Study daily", today());
        h.cd = c.id;
        Habits.put(app, h);
        assertEquals(c.id, Habits.get(app, h.id).cd);
        assertEquals("Exam", a.habits.editor.linkName(h));
    }

    @Test public void habitsSurviveTheStorageRoundTripWithTheirDays() {
        Habit h = Habit.template("Five daily prayers", today());
        h.start = today() - 5;
        h.setPart(today(), 1, true); h.setSkip(today() - 1);
        h.days = 0b0101010; h.priv = true; h.unit = "x"; h.cd = 3; h.plan = 4;
        Habits.put(app, h);
        Habit b = Habits.get(app, h.id);
        assertEquals(h.parts.size(), b.parts.size());
        assertEquals("Maghrib", b.parts.get(3).name);
        assertEquals(h.parts.get(3).min, b.parts.get(3).min);
        assertEquals(0b0101010, b.days);
        assertTrue(b.priv && b.remind);
        assertEquals(3, b.cd);
        assertEquals(h.logString(), b.logString());
        assertEquals(1, b.partsDone(today()));
        assertEquals(Habit.SKIP, b.state(today() - 1, today()));
    }

    @Test public void deletingAHabitKeepsItsNotesButDropsTheLink() {
        Habit h = create("Study daily");
        Entry e = new Entry(); e.id = 0; e.body = "x"; e.habit = h.id; e.created = e.updated = System.currentTimeMillis();
        Journal.put(app, e);
        Habits.delete(app, h.id);
        assertEquals(1, Journal.all(app).size());
        assertEquals(0, Journal.all(app).get(0).habit);
        assertNull(Habits.get(app, h.id));
    }

    @Test public void settingsHaveTheHabitChoices() {
        a.showSettings();
        assertTrue(Ui.has(root(), "Day starts at"));
        assertTrue(Ui.has(root(), "Week starts on"));
        Ui.tap(root(), "4 am");
        assertEquals(4, Habits.rollHour(app));
        Ui.tap(root(), "Sunday");
        assertEquals(6, Habits.weekStart(app));
        Ui.tap(root(), "Monday");
        assertEquals(0, Habits.weekStart(app));
    }

    @Test public void thePrivateFlagHidesNothingInTheListButMarksIt() {
        Habit h = Habit.template("Quit smoking", today());
        h.priv = true;
        Habits.put(app, h);
        goHabits();
        assertTrue(Ui.texts(root()).stream().anyMatch(s -> s.contains("(private)")));
    }
}
