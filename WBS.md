# WBS: review fixes (from the three reviewer reports, v4.60)

Status key: [ ] open, [x] done, [~] partly, [-] deferred (reason). Updated as work lands.
Each phase: implement, run unit + host tests, reviewer agent on the diff, fix, commit. One release at the end (v4.61).

## P1 Reminders, notifications, clock
- [x] 1.1 Notification permission asked once (no loop on denial); result callback does not re-ask
- [x] 1.2 Ask notification permission when the first habit / journal reminder or nudge is saved; Settings banner when notifications are off
- [x] 1.3 Exact alarms: declare USE_EXACT_ALARM, open the grant screen when needed; Nudge uses an exact alarm too
- [x] 1.4 Re-arm all alarms on TIME_SET, TIMEZONE_CHANGED and exact-alarm permission change; BootReceiver not exported
- [x] 1.5 Journal reminder notifications are private on the lock screen (generic public text), respect the journal lock when tapped
- [x] 1.6 CountdownService stops cancelling every notification of the app
- [x] 1.7 12-hour clock: Nudge time stepper, Journal.stamp, any other 24-hour text
- [x] 1.8 Missed journal reminders (phone off at the time) are shown when the app/boot re-arms; 'Done' label on a past reminder reads clearly
- [x] 1.9 UpdateWatch.notifyNew does not mark a version as notified when notifications are blocked
- [x] 1.10 "I slipped" notification action asks nothing but gives an undo path (open app confirm)
- [~] 1.11 Habit reminder duplicates refused, 24:00 fixed; day-roll window is consistent by design (a 1:30 am reminder belongs to the previous habit day)

## P2 Habits correctness and UX
- 2.1 Finished / archived habits stay reachable: Finished + Archived section with Restart, Unarchive, Delete
- 2.2 Checklist parts get stable ids; removing/reordering a part does not corrupt past days; adding a part does not break old complete days
- 2.3 Opening a past calendar day does not move the habit's start until a change is committed
- 2.4 N-times-a-week habits: row shows 'N of M this week', counted as done for the day once the target is met, reminders stop after target, week start setting applies to weekly streaks
- 2.5 Habit editor asks before discarding edits
- 2.6 Touch targets >= 44 dp (ring, Number minus, part x, calendar cells); part chips ellipsize
- 2.7 Tasks: edit text, delete with undo
- 2.8 Notification actions refresh an open Goals screen; stale-write window closed (re-read before save)
- 2.9 Editing target/step of a Number habit keeps history (applies from today)

## P3 Journal
- 3.1 Periodic 30 s refresh never rebuilds the Journal/Library tab while a field has focus
- 3.2 Photos: EXIF rotation, thumbnails decoded off the UI thread and cached
- 3.3 Journal lock: opening an entry from a reminder, export, habit-note lists and recents (FLAG_SECURE) respect the lock
- 3.4 Corrupt JSON never drops data silently: bad record skipped, raw copy kept
- 3.5 Journal ids never reused (stale notification/alarm points to the wrong entry)
- 3.6 Journal export includes picture file names, reminders, habit/plan links

## P4 Sync, reader, services
- 4.1 Forward walker 'lost' only when < 3 anchors, cleared on later success
- 4.2 Early mismatch stop (speech probes >= 40, hit rate < 20%, never ready, coverage < 3%; and 15 probes with no anchor); friendly message
- 4.3 Mismatch remembered (`syncMismatch_<id>`); restarts from open/play/timer skip it; 'Try anyway' on long-press
- 4.4 onTimeout of SyncService and TranscribeService stops the service (abort whisper, stopForeground, stopSelf)
- 4.5 SyncService uses the player's position only when the player holds this book
- 4.6 DownloadService end-of-queue race; update job after process death; tick() posts only on change
- 4.7 SyncService end-of-run race (start request lost)
- 4.8 Whisper abort flag owner-aware; Whisper.release checks both services
- 4.9 Ambient sound does not play under tutorial videos / non-book audio
- 4.10 Finished audiobook reopens at 0, not the end
- 4.11 goPage/goMs/fromNote extras applied once only
- 4.12 Read-aloud keeps a partial wake lock while speaking/synthesising
- 4.13 AudioClip decoder pool closed when services end
- 4.14 Updater: truncation check, ignore user-cancelled install
- 4.15 Audio focus abandoned on pause; auto-rewind a few seconds after a pause/focus loss
- 4.16 ReaderActivity early finish() paths guarded in onDestroy
- 4.17 Media Back on a video pauses unless background play is chosen explicitly
- 4.18 Sleep timer for audiobooks and read-aloud (15/30/60 min, end of chapter not included), 20 s fade
- 4.19 Sync notification wording: paused by user vs stopped by system

## P5 Shell, security, release
- 5.1 Back from any tab goes to the home tab before exiting; no deprecated-only handling
- 5.2 Dark cold start: night theme + window background from tokens
- 5.3 State survives rotation/recreate (activity handles uiMode/orientation/screenSize)
- 5.4 allowBackup rules: dataExtractionRules keep only prefs + journal pictures
- 5.5 Full backup and restore of all data as one file via the document picker
- 5.6 Release APK is not debuggable, same signing key, workflow pinned/concurrency
- 5.7 Open-with / Share for PDF, EPUB and audio files into the new-book sheet
- 5.8 Nav icon contrast, selected state for screen readers; SUB text and orange text contrast
- 5.9 Settings regrouped: developer items under Advanced
- 5.10 Long-press-only actions get a visible hint (habit day sheet)
- 5.11 Deleting a book/plan removes its files, stops its sync, releases the URI grant; orphaned EPUB conversions cleaned
- 5.12 Manifest cleanup (duplicate permission, unused queries); add-sheet tab named Goals

## Deferred (need their own design, listed honestly)
- D1 Home-screen widgets
- D2 Global search across habits/goals
- D3 Journal import
- D4 Bookmarks / chapter list for audiobooks and PDFs
- D5 Retroactive habit kind change (Done to Number)
