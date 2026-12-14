package com.taiyeb.daysleft;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Pictures of every empty screen (SHOTS=dir). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EmptyShotsTest {
    @Test public void screenshots() throws Exception {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        String[] n = {"e_cd", "e_lib", "e_learn", "e_ins", "e_jr"};
        int[] t = {0, 1, 2, 3, 4};
        for (int i = 0; i < 5; i++) { Store.setNum(a, "tab", t[i]); a.renderList(); ShellE2ETest.shot(a, n[i]); }
        long today = java.time.LocalDate.now().toEpochDay();
        Plan p = new Plan(); p.id = 1; p.name = "AI Engineering"; p.emoji = "📚"; p.start = today; p.deadline = today + 40;
        Learn.savePlans(a, java.util.Collections.singletonList(p));
        a.learn.showPlan(1); ShellE2ETest.shot(a, "e_plan");
        Store.setNum(a, "tab", 2); a.showHome(); ShellE2ETest.shot(a, "e_learn2");
    }
}
