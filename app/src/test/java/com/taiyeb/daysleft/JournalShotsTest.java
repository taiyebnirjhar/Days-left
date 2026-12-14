package com.taiyeb.daysleft;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Pictures of the Journal screens (SHOTS=dir); without SHOTS it only checks that they draw. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class JournalShotsTest {
    @Test public void screenshots() throws Exception {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        Store.setFlag(app, "toured", true);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        long now = System.currentTimeMillis(), day = 86400000L;
        long today = java.time.LocalDate.now().toEpochDay();
        Cd c = new Cd(); c.id = 5; c.label = "IELTS exam"; c.emoji = "🎓"; c.target = today + 63; c.start = today - 80; c.color = 1;
        Store.save(a, java.util.Collections.singletonList(c));
        Item it = new Item(); it.id = 7; it.title = "Deep Work"; it.pdf = "content://x"; Learn.saveItems(a, java.util.Collections.singletonList(it));
        String[][] e = {
                {"Deep Work", "Clarity about what matters is the start of everything else.", "Try one 90-minute block tomorrow.\n☑ Phone in the other room\n☐ Plan the block tonight", "Reading", "focus"},
                {"Morning pages", "", "Slept badly, but I finished the listening section.\n☑ Vocabulary 20 words\n☐ Mock test", "Life", "IELTS"},
                {"Gratitude", "", "My sister helped me with the speaking practice. Small things add up.", "Gratitude", ""},
                {"Idea for the app", "", "A journal that knows what I am reading.", "Ideas", ""}};
        for (int i = 0; i < e.length; i++) {
            Entry en = new Entry(); en.title = e[i][0]; en.quote = e[i][1]; en.body = e[i][2]; en.created = now - i * day - i * 3600000L;
            en.labels.add(e[i][3]); if (!e[i][4].isEmpty()) en.labels.add(e[i][4]);
            if (i == 0) { en.book = 7; en.page = 41; en.pinned = true; }
            if (i == 1) en.cd = 5;
            Journal.put(a, en);
        }
        Entry old = new Entry(); old.title = "A year ago"; old.body = "Started reading again."; old.created = java.time.LocalDate.now().minusYears(1).atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(); Journal.put(a, old);
        Store.setNum(a, "tab", 4); a.renderList(); ShellE2ETest.shot(a, "j_tab");
        a.journal.mode = 1; a.renderList(); ShellE2ETest.shot(a, "j_cal");
        a.journal.mode = 0;
        a.journal.open(Journal.all(a).stream().filter(x -> x.title.equals("Deep Work")).findFirst().get()); ShellE2ETest.shot(a, "j_edit");
        a.journal.close();
        a.showAdd(2, false); ShellE2ETest.shot(a, "j_add");
        org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();
        Store.setNum(a, "tab", 3); a.renderList(); ShellE2ETest.shot(a, "j_insights");
        Store.setNum(a, "tab", 0); a.renderList(); ShellE2ETest.shot(a, "j_countdowns");
        Store.setNum(a, "tab", 1); a.renderList(); ShellE2ETest.shot(a, "j_library");
        Store.setFlag(a, "jLock", true); a.journal.unlocked = false;
        Store.setNum(a, "tab", 4); a.renderList(); ShellE2ETest.shot(a, "j_locked");
    }
}
