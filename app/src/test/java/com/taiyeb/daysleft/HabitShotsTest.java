package com.taiyeb.daysleft;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Pictures of the habit screens (SHOTS=dir); without SHOTS it only checks that they draw. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HabitShotsTest {
    @Test public void screenshots() throws Exception {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        long t = Habits.today(a);
        Cd c = new Cd(); c.id = 5; c.label = "IELTS exam"; c.emoji = "🎓"; c.target = t + 18; c.start = t - 60; c.color = 1;
        Store.save(a, java.util.Collections.singletonList(c));
        Store.setNum(a, "tab", 0); a.renderList(); ShellE2ETest.shot(a, "h_countdowns");
        Store.setNum(a, "goalsView", 1); a.renderList(); ShellE2ETest.shot(a, "h_empty");

        Habit pr = Habit.template("Five daily prayers", t - 40);
        Habit st = Habit.template("10,000 steps", t - 40);
        Habit q = Habit.template("Quit smoking", t - 11);
        Habit sd = Habit.template("Study daily", t - 40); sd.cd = 5;
        Habit wt = Habit.template("Drink water", t - 40);
        for (long d = t - 39; d <= t; d++) {
            if (d % 7 != 3) for (int i = 0; i < 5; i++) if ((d + i) % 11 != 0 || d == t) pr.setPart(d, i, d == t ? i < 3 : true);
            if (d % 5 != 0) st.setValue(d, 6000 + (int) (d % 6) * 1200);
            if (d % 4 != 1 && d < t) sd.setCheck(d, true);
            if (d % 3 != 0) wt.setValue(d, 8);
        }
        st.setValue(t, 7400); wt.setValue(t, 5);
        q.setSlip(t - 6);
        for (Habit h : new Habit[]{pr, st, q, sd, wt}) Habits.put(a, h);
        Habits.addTask(a, "Send the weekly report to the team", t - 1);
        Habits.addTask(a, "Book the dentist", t);
        Habits.addTask(a, "Plan next week", t + 1);
        Store.setNum(a, "goalsView", 1); a.renderList(); ShellE2ETest.shot(a, "h_list");
        a.habits.sel = t - 1; a.renderList(); ShellE2ETest.shot(a, "h_yesterday");
        a.habits.sel = t;
        a.habits.showPage(pr.id); ShellE2ETest.shot(a, "h_page_prayers");
        a.habits.showPage(q.id); ShellE2ETest.shot(a, "h_page_quit");
        a.habits.showPage(st.id); ShellE2ETest.shot(a, "h_page_steps");
        a.habits.editor.show(Habits.get(a, pr.id), false); ShellE2ETest.shot(a, "h_edit_prayers");
        a.habits.editor.show(Habit.template("10,000 steps", t), true); ShellE2ETest.shot(a, "h_edit_steps");
        a.habits.editor.show(Habit.template("Quit smoking", t), true); ShellE2ETest.shot(a, "h_edit_quit");
        Store.setNum(a, "tab", 3); a.showHome(); ShellE2ETest.shot(a, "h_insights");
    }
}
