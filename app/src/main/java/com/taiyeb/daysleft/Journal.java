package com.taiyeb.daysleft;

import android.content.Context;
import org.json.*;
import java.time.*;
import java.util.*;

/** One journal entry. A quote taken from a book keeps where it came from (book item, page, audio time). */
final class Entry {
    int id, book, page = -1, cd, plan, habit;           // book = library item id (0 none), page = 0-based page of the book (-1 none), cd = countdown id (0 none)
    long created, updated, audioMs = -1;   // audioMs of the book's audio at the quote (-1 none)
    String title = "", body = "", quote = "";
    List<String> labels = new ArrayList<>();
    boolean pinned;
    int media;       // podcasts / tutorials: 1 + index of the file the note belongs to (0 = none / the first)
    long remindAt;   // when to notify (epoch ms, 0 = no reminder)
    List<String> images = new ArrayList<>();   // file names in filesDir/journal (see JournalImages)

    JSONObject toJsonSafe() { try { return toJson(); } catch (JSONException e) { return new JSONObject(); } }

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("id", id).put("created", created).put("updated", updated).put("title", title).put("body", body)
                .put("quote", quote).put("labels", new JSONArray(labels)).put("pinned", pinned).put("book", book).put("page", page)
                .put("audioMs", audioMs).put("cd", cd).put("plan", plan).put("habit", habit).put("remind", remindAt).put("media", media).put("images", new JSONArray(images));
    }

    static Entry from(JSONObject o) {
        Entry e = new Entry();
        e.id = o.optInt("id"); e.created = o.optLong("created"); e.updated = o.optLong("updated");
        e.title = o.optString("title"); e.body = o.optString("body"); e.quote = o.optString("quote");
        e.pinned = o.optBoolean("pinned"); e.book = o.optInt("book"); e.page = o.optInt("page", -1);
        e.audioMs = o.optLong("audioMs", -1); e.cd = o.optInt("cd"); e.plan = o.optInt("plan"); e.habit = o.optInt("habit"); e.remindAt = o.optLong("remind"); e.media = o.optInt("media");
        JSONArray a = o.optJSONArray("labels");
        if (a != null) for (int i = 0; i < a.length(); i++) { String s = a.optString(i); if (!s.isEmpty()) e.labels.add(s); }
        JSONArray im = o.optJSONArray("images");
        if (im != null) for (int i = 0; i < im.length(); i++) { String s = im.optString(i); if (!s.isEmpty()) e.images.add(s); }
        return e;
    }

    LocalDate day() { return Journal.dayOf(created); }
}

/** Journal storage (SharedPreferences, like the rest of the app) and the pure logic behind the Journal tab: search, labels, streak, on this day, Markdown. */
final class Journal {
    static final String[] PROMPTS = {
            "What did you read or learn today that you want to remember?",
            "One thing you did today that moved your goal forward.",
            "What are you grateful for right now?",
            "What is one thing you will do differently tomorrow?",
            "What was hard today, and what did it teach you?",
            "Write down one sentence from today you do not want to forget.",
            "What is the single most important thing for tomorrow?",
            "Which habit are you proudest of this week?",
            "What did you avoid today? Why?",
            "Describe today in three words, then say why.",
            "What would make tomorrow a good day?",
            "Who helped you today, and how?",
            "What did you learn about yourself this week?",
            "What are you looking forward to?",
            "What is one small win from today?",
            "What distracted you today, and how can you keep it away?",
            "If today repeated for a year, would you be happy? What would you change?",
            "What idea from your reading could you try this week?",
            "How is your energy right now, and what affects it?",
            "What is one thing you are letting go of?"};

    // ---------- storage ----------
    static List<Entry> all(Context c) {
        List<Entry> out = new ArrayList<>();
        String raw = Store.sp(c).getString("journal", "[]");
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                try { out.add(Entry.from(a.getJSONObject(i))); } catch (Exception bad) {   // one damaged entry must not hide the others, and a copy is kept
                    if (!Store.sp(c).contains("journal_damaged")) Store.sp(c).edit().putString("journal_damaged", raw).apply();
                }
            }
        } catch (JSONException broken) {
            // keep the damaged text once, so nothing is lost for good, and start from an empty list instead of crashing
            if (!Store.sp(c).contains("journal_damaged")) Store.sp(c).edit().putString("journal_damaged", raw).apply();
        }
        return out;
    }

    static void save(Context c, List<Entry> l) {
        JSONArray a = new JSONArray();
        try { for (Entry e : l) a.put(e.toJson()); } catch (JSONException ignored) {}
        Store.sp(c).edit().putString("journal", a.toString()).apply();
    }

    static Entry get(Context c, int id) {
        for (Entry e : all(c)) if (e.id == id) return e;
        return null;
    }

    /** Adds a new entry (id 0) or replaces the one with the same id. Returns the saved entry. */
    static Entry put(Context c, Entry e) {
        List<Entry> l = all(c);
        long now = System.currentTimeMillis();
        if (e.id == 0) {
            int max = Store.sp(c).getInt("journalNext", 0);   // ids are never handed out twice, even after the newest entry was deleted
            for (Entry x : l) max = Math.max(max, x.id);
            e.id = max + 1;
            Store.sp(c).edit().putInt("journalNext", e.id).apply();
            if (e.created == 0) e.created = now;
            l.add(e);
        } else {
            boolean found = false;
            for (int i = 0; i < l.size(); i++) if (l.get(i).id == e.id) { l.set(i, e); found = true; }
            if (!found) l.add(e);
        }
        e.updated = now;
        save(c, l);
        return e;
    }

    static void delete(Context c, int id) {
        List<Entry> l = all(c);
        for (Iterator<Entry> it = l.iterator(); it.hasNext(); ) if (it.next().id == id) it.remove();
        save(c, l);
    }

    // ---------- pure logic ----------
    static LocalDate dayOf(long millis) { return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate(); }

    /** Pinned first, then newest first. */
    static void sort(List<Entry> l) {
        l.sort((a, b) -> a.pinned != b.pinned ? (a.pinned ? -1 : 1) : Long.compare(b.created, a.created));
    }

    /** Entries matching the text (title, body, quote, labels; every word must appear) and the label (null or "" = any), pinned or not. */
    static List<Entry> query(List<Entry> all, String q, String label, boolean pinnedOnly) {
        String[] words = q == null ? new String[0] : q.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) {
            if (pinnedOnly && !e.pinned) continue;
            if (label != null && !label.isEmpty() && !hasLabel(e, label)) continue;
            String hay = (e.title + "\n" + e.body + "\n" + e.quote + "\n" + String.join(" ", e.labels)).toLowerCase(Locale.ROOT);
            boolean ok = true;
            for (String w : words) if (!w.isEmpty() && !hay.contains(w)) { ok = false; break; }
            if (ok) out.add(e);
        }
        sort(out);
        return out;
    }

    static boolean hasLabel(Entry e, String label) {
        for (String l : e.labels) if (l.equalsIgnoreCase(label)) return true;
        return false;
    }

    /** Every label in use, the most used first (then alphabetical). */
    static List<String> labelsOf(List<Entry> all) {
        Map<String, Integer> n = new LinkedHashMap<>();
        Map<String, String> shown = new HashMap<>();
        for (Entry e : all) for (String l : e.labels) {
            String k = l.toLowerCase(Locale.ROOT);
            n.merge(k, 1, Integer::sum);
            shown.putIfAbsent(k, l);
        }
        List<String> keys = new ArrayList<>(n.keySet());
        keys.sort((a, b) -> n.get(a).equals(n.get(b)) ? a.compareTo(b) : n.get(b) - n.get(a));
        List<String> out = new ArrayList<>();
        for (String k : keys) out.add(shown.get(k));
        return out;
    }

    /** Splits "a, #b  c" into clean labels (no #, no duplicates, at most 24 characters each). */
    static List<String> parseLabels(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String p : s.split("[,;\\n]")) {
            String t = p.trim();
            while (t.startsWith("#")) t = t.substring(1).trim();
            if (t.isEmpty()) continue;
            if (t.length() > 24) t = t.substring(0, 24).trim();
            boolean dup = false;
            for (String o : out) if (o.equalsIgnoreCase(t)) dup = true;
            if (!dup) out.add(t);
        }
        return out;
    }

    static Set<LocalDate> days(List<Entry> all) {
        Set<LocalDate> s = new HashSet<>();
        for (Entry e : all) s.add(e.day());
        return s;
    }

    /** Days in a row with at least one entry. Alive while today is still empty: it counts back from yesterday. */
    static int streak(List<Entry> all, LocalDate today) {
        Set<LocalDate> d = days(all);
        LocalDate x = d.contains(today) ? today : today.minusDays(1);
        int n = 0;
        while (d.contains(x)) { n++; x = x.minusDays(1); }
        return n;
    }

    static int bestStreak(List<Entry> all) {
        List<LocalDate> d = new ArrayList<>(days(all));
        Collections.sort(d);
        int best = 0, run = 0;
        LocalDate prev = null;
        for (LocalDate x : d) {
            run = prev != null && prev.plusDays(1).equals(x) ? run + 1 : 1;
            best = Math.max(best, run);
            prev = x;
        }
        return best;
    }

    /** Entries written on this day of the month in an earlier year (29 Feb matches 28 Feb in other years), newest year first. */
    static List<Entry> onThisDay(List<Entry> all, LocalDate today) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) {
            LocalDate d = e.day();
            if (d.getYear() >= today.getYear()) continue;
            boolean same = d.getMonthValue() == today.getMonthValue() && d.getDayOfMonth() == today.getDayOfMonth();
            if (!same && d.getMonthValue() == 2 && d.getDayOfMonth() == 29 && today.getMonthValue() == 2 && today.getDayOfMonth() == 28 && !today.isLeapYear()) same = true;
            if (same) out.add(e);
        }
        out.sort((a, b) -> Long.compare(b.created, a.created));
        return out;
    }

    /** Entries of one day, newest first. */
    static List<Entry> ofDay(List<Entry> all, LocalDate day) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) if (e.day().equals(day)) out.add(e);
        out.sort((a, b) -> Long.compare(b.created, a.created));
        return out;
    }

    static int countOnDay(List<Entry> all, LocalDate day) {
        int n = 0;
        for (Entry e : all) if (e.day().equals(day)) n++;
        return n;
    }

    static int wordCount(String s) {
        if (s == null) return 0;
        String t = s.trim();
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    static String prompt(LocalDate day) { return PROMPTS[(int) Math.floorMod(day.toEpochDay(), (long) PROMPTS.length)]; }

    /** The printed text of words from..to: the printed token where it is known (a token split in pieces sits whole on its first piece), else the normalised word. */
    static String quote(String[] w, String[] tok, int from, int to, int max) {
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, from); i <= to && i < w.length; i++) {
            String t = tok != null && i < tok.length ? tok[i] : w[i];
            if (t == null || t.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(t);
            if (b.length() > max) break;
        }
        String s = b.toString().replaceAll("(\\p{L})- (\\p{Ll})", "$1-$2").trim();   // a word broken at a printed line end
        if (s.length() > max) {
            int cut = s.lastIndexOf(' ', max);
            s = s.substring(0, cut > max / 2 ? cut : max).trim() + "…";
        }
        return s;
    }

    // ---------- checklists: lines starting with a box ----------
    static final char OPEN = '☐', DONE = '☑';

    static boolean isCheckLine(String line) { return line.length() > 0 && (line.charAt(0) == OPEN || line.charAt(0) == DONE); }

    static int checkTotal(String body) {
        int n = 0;
        for (String l : body.split("\n", -1)) if (isCheckLine(l)) n++;
        return n;
    }

    static int checkDone(String body) {
        int n = 0;
        for (String l : body.split("\n", -1)) if (l.length() > 0 && l.charAt(0) == DONE) n++;
        return n;
    }

    /** Turns the box at the start of the given line (0-based) from open to done and back. */
    static String toggleCheck(String body, int line) {
        String[] ls = body.split("\n", -1);
        if (line < 0 || line >= ls.length || !isCheckLine(ls[line])) return body;
        ls[line] = (ls[line].charAt(0) == OPEN ? DONE : OPEN) + ls[line].substring(1);
        return String.join("\n", ls);
    }

    /** First lines of the body for a card: boxes stay as they are, at most max characters. */
    static String preview(String body, int max) {
        String t = body.trim().replaceAll("\n{3,}", "\n\n");
        if (t.length() <= max) return t;
        int cut = t.lastIndexOf(' ', max);
        return t.substring(0, cut > max / 2 ? cut : max).trim() + "…";
    }

    // ---------- export ----------
    static String toMarkdown(Entry e, String bookTitle) {
        StringBuilder b = new StringBuilder();
        b.append("# ").append(e.title.isEmpty() ? dayOf(e.created).toString() : e.title).append("\n\n");
        b.append(dayOf(e.created)).append(e.pinned ? " · pinned" : "");
        if (!e.labels.isEmpty()) {
            b.append(" · ");
            for (int i = 0; i < e.labels.size(); i++) b.append(i > 0 ? " " : "").append('#').append(e.labels.get(i).replace(' ', '-'));
        }
        b.append("\n\n");
        if (!e.quote.isEmpty()) {
            for (String l : e.quote.split("\n")) b.append("> ").append(l).append("\n");
            if (bookTitle != null && !bookTitle.isEmpty()) {
                b.append("> — ").append(bookTitle);
                if (e.page >= 0) b.append(", page ").append(e.page + 1);
                b.append("\n");
            }
            b.append("\n");
        }
        for (String l : e.body.split("\n", -1)) {
            if (l.length() > 0 && l.charAt(0) == OPEN) b.append("- [ ] ").append(l.substring(1).trim());
            else if (l.length() > 0 && l.charAt(0) == DONE) b.append("- [x] ").append(l.substring(1).trim());
            else b.append(l);
            b.append("\n");
        }
        return b.toString().replaceAll("\n{3,}", "\n\n").trim() + "\n";
    }

    /** Every entry, oldest first, separated by lines. */
    static String toMarkdown(List<Entry> all, java.util.function.IntFunction<String> bookTitles) {
        List<Entry> l = new ArrayList<>(all);
        l.sort((a, b) -> Long.compare(a.created, b.created));
        StringBuilder b = new StringBuilder("# Journal\n\n");
        for (Entry e : l) b.append(toMarkdown(e, e.book != 0 && bookTitles != null ? bookTitles.apply(e.book) : null)).append("\n---\n\n");
        return b.toString();
    }

    /** "3 min ago", "Today 9:41", "Mon 8 Dec" style short stamp of an entry. */
    static String stamp(long millis, LocalDate today) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault());
        int h12 = t.getHour() % 12 == 0 ? 12 : t.getHour() % 12;
        String hm = h12 + ":" + String.format(Locale.US, "%02d", t.getMinute()) + (t.getHour() < 12 ? " AM" : " PM");
        LocalDate d = t.toLocalDate();
        if (d.equals(today)) return "Today " + hm;
        if (d.equals(today.minusDays(1))) return "Yesterday " + hm;
        String mon = d.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH);
        return d.getDayOfMonth() + " " + mon + (d.getYear() != today.getYear() ? " " + d.getYear() : "");
    }
}
