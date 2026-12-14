package com.taiyeb.daysleft;

import java.time.*;
import java.util.*;

/** Pure logic of the Journal tab: search, labels, streak, on this day, checklists, Markdown. */
public class JournalCheck {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }

    static long at(LocalDate d, int h) { return d.atTime(h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); }

    static Entry e(int id, LocalDate d, String title, String body, String... labels) {
        Entry x = new Entry();
        x.id = id; x.created = at(d, 9); x.title = title; x.body = body;
        x.labels.addAll(Arrays.asList(labels));
        return x;
    }

    public static void main(String[] a) {
        LocalDate today = LocalDate.of(2026, 12, 14);
        List<Entry> l = new ArrayList<>();
        l.add(e(1, today, "Deep Work notes", "Focus is a skill.", "Books", "focus"));
        l.add(e(2, today.minusDays(1), "Gym", "Legs day\n☐ squat\n☑ lunge", "Health"));
        l.add(e(3, today.minusDays(2), "Idea", "An app for readers", "books"));
        l.add(e(4, today.minusDays(5), "Old", "x"));
        Entry old = e(5, LocalDate.of(2025, 12, 14), "A year ago", "Started Lockin", "Life");
        l.add(old);
        l.add(e(6, LocalDate.of(2024, 2, 29), "Leap", "29 Feb"));

        // search: every word, case-insensitive, title/body/labels
        ok(Journal.query(l, "focus", null, false).size() == 1, "search body+label dedups to one entry");
        ok(Journal.query(l, "DEEP skill", null, false).size() == 1, "all words");
        ok(Journal.query(l, "deep banana", null, false).isEmpty(), "missing word excludes");
        ok(Journal.query(l, "", "BOOKS", false).size() == 2, "label filter ignores case");
        ok(Journal.query(l, "", "", false).size() == l.size(), "no filter = all");
        l.get(1).pinned = true;
        List<Entry> s = Journal.query(l, "", null, false);
        ok(s.get(0).id == 2, "pinned first");
        ok(s.get(1).id == 1, "then newest");
        ok(Journal.query(l, "", null, true).size() == 1, "pinned only");
        l.get(1).pinned = false;

        // labels
        List<String> lab = Journal.labelsOf(l);
        ok(lab.get(0).equalsIgnoreCase("books") && lab.size() == 4, "labels merged by case, most used first: " + lab);
        ok(Journal.parseLabels(" #Read, deep work ;read\n, ").equals(Arrays.asList("Read", "deep work")), "parseLabels " + Journal.parseLabels(" #Read, deep work ;read\n, "));
        ok(Journal.parseLabels("abcdefghijklmnopqrstuvwxyz1234").get(0).length() == 24, "label length cap");

        // streak: today, yesterday, day before = 3; gap before
        ok(Journal.streak(l, today) == 3, "streak 3: " + Journal.streak(l, today));
        List<Entry> noToday = new ArrayList<>(l); noToday.remove(0);
        ok(Journal.streak(noToday, today) == 2, "streak alive without today");
        List<Entry> dead = new ArrayList<>(); dead.add(e(9, today.minusDays(3), "t", "t"));
        ok(Journal.streak(dead, today) == 0, "streak dead after a missed day");
        ok(Journal.streak(new ArrayList<>(), today) == 0, "empty streak");
        ok(Journal.bestStreak(l) == 3, "best streak");

        // on this day
        List<Entry> otd = Journal.onThisDay(l, today);
        ok(otd.size() == 1 && otd.get(0).id == 5, "on this day finds last year only");
        ok(Journal.onThisDay(l, LocalDate.of(2027, 2, 28)).size() == 1, "29 Feb shows on 28 Feb in a normal year");
        ok(Journal.onThisDay(l, LocalDate.of(2028, 2, 29)).size() == 1, "29 Feb matches itself");
        ok(Journal.ofDay(l, today).size() == 1 && Journal.countOnDay(l, today.minusDays(1)) == 1, "day lookups");

        // checklist
        String body = l.get(1).body;
        ok(Journal.checkTotal(body) == 2 && Journal.checkDone(body) == 1, "check counts");
        String t = Journal.toggleCheck(body, 1);
        ok(Journal.checkDone(t) == 2, "toggle open -> done");
        ok(Journal.toggleCheck(t, 2).charAt(t.indexOf("lunge") - 2) == Journal.OPEN, "toggle done -> open");
        ok(Journal.toggleCheck(body, 0).equals(body), "a plain line does not toggle");
        ok(Journal.toggleCheck(body, 99).equals(body), "out of range");

        // preview, words, prompt
        ok(Journal.preview("a b c", 10).equals("a b c"), "short preview");
        ok(Journal.preview("alpha beta gamma delta", 12).endsWith("…") && Journal.preview("alpha beta gamma delta", 12).length() <= 13, "cut preview");
        ok(Journal.wordCount("  one two\nthree ") == 3 && Journal.wordCount("") == 0, "words");
        ok(!Journal.prompt(today).equals(Journal.prompt(today.plusDays(1))), "prompt changes daily");
        ok(Journal.prompt(today).equals(Journal.prompt(today)), "prompt is stable");

        // markdown
        Entry q = e(7, today, "Quote", "☐ try it\n☑ done it\nplain", "Books", "deep work");
        q.quote = "Clarity about what matters.";
        q.book = 3; q.page = 41; q.pinned = true;
        String md = Journal.toMarkdown(q, "Deep Work");
        ok(md.startsWith("# Quote\n"), "md title");
        ok(md.contains("> Clarity about what matters.") && md.contains("> — Deep Work, page 42"), "md quote with 1-based page");
        ok(md.contains("- [ ] try it") && md.contains("- [x] done it") && md.contains("\nplain"), "md checklist");
        ok(md.contains("#Books #deep-work") && md.contains("pinned"), "md labels");
        String all = Journal.toMarkdown(l, id -> "Book" + id);
        ok(all.startsWith("# Journal") && all.indexOf("Leap") < all.indexOf("Deep Work notes"), "export is oldest first");

        // quote from the book's words
        String[] w = {"focus", "is", "a", "long", "term", "skill", "self", "control"};
        String[] tk = {"Focus", "is", "a", "long-term", "", "skill.", "self-", "control"};
        ok(Journal.quote(w, tk, 0, 5, 400).equals("Focus is a long-term skill."), "quote uses printed tokens and skips split pieces: " + Journal.quote(w, tk, 0, 5, 400));
        ok(Journal.quote(w, null, 0, 2, 400).equals("focus is a"), "quote falls back to the normalised words");
        ok(Journal.quote(w, tk, 6, 7, 400).equals("self-control"), "a line-end break is glued: " + Journal.quote(w, tk, 6, 7, 400));
        ok(Journal.quote(w, tk, 0, 99, 12).endsWith("…") && Journal.quote(w, tk, 0, 99, 12).length() <= 13, "long quote is cut");
        ok(Journal.quote(w, tk, 5, 2, 400).isEmpty(), "empty range");

        // stamp
        ok(Journal.stamp(at(today, 9), today).equals("Today 9:00"), "stamp today");
        ok(Journal.stamp(at(today.minusDays(1), 18), today).equals("Yesterday 18:00"), "stamp yesterday");
        ok(Journal.stamp(at(LocalDate.of(2025, 3, 2), 9), today).equals("2 Mar 2025"), "stamp other year");

        // library search
        List<Item> its = new ArrayList<>();
        Item b1 = new Item(); b1.id = 1; b1.title = "Deep Work"; b1.pdf = "content://x"; b1.added = 10; its.add(b1);
        Item b2 = new Item(); b2.id = 2; b2.title = "Atomic Habits"; b2.pdf = "content://y"; b2.audio = "content://a"; b2.done = true; b2.added = 20; its.add(b2);
        Item b3 = new Item(); b3.id = 3; b3.title = "Some podcast"; b3.type = 2; b3.url = "https://example.com/ep"; b3.added = 30; its.add(b3);
        Item b4 = new Item(); b4.id = 4; b4.title = "Essentialism"; b4.planId = 9; b4.pdf = "content://z"; b4.speak = true; b4.added = 5; its.add(b4);
        Plan pl = new Plan(); pl.id = 9; pl.name = "Summer reading";
        List<Plan> pls = Collections.singletonList(pl);
        ok(Learn.search(its, pls, "", "All").size() == 4, "no query = all");
        ok(Learn.search(its, pls, "deep", "All").size() == 1, "title word");
        ok(Learn.search(its, pls, "HABITS atomic", "All").size() == 1, "every word, any order, any case");
        ok(Learn.search(its, pls, "summer", "All").get(0).id == 4, "plan name matches");
        ok(Learn.search(its, pls, "podcast", "All").size() == 1 && Learn.search(its, pls, "example.com", "All").size() == 1, "type and link");
        ok(Learn.search(its, pls, "", "Reading").size() == 2, "reading = books not finished");
        ok(Learn.search(its, pls, "", "Finished").size() == 1 && Learn.search(its, pls, "", "Finished").get(0).id == 2, "finished");
        ok(Learn.search(its, pls, "", "With audio").size() == 2, "audio file or read aloud");
        ok(Learn.search(its, pls, "", "Saved").size() == 1 && Learn.search(its, pls, "", "Saved").get(0).id == 3, "saved = not a book, not done");
        ok(Learn.search(its, pls, "", "All").get(3).id == 2, "unfinished first, finished last");
        ok(Learn.search(its, pls, "zzz", "All").isEmpty() && Learn.search(its, pls, "deep", "Finished").isEmpty(), "no match");

        System.out.println(fails == 0 ? "JournalCheck OK" : "JournalCheck FAILED " + fails);
        if (fails != 0) System.exit(1);
    }
}
