# App tests (end to end on the JVM)

`app/src/test/java/com/taiyeb/daysleft/` drives the real app with Robolectric, no phone needed: every screen opens, every sheet, slider, switch and choice
does what it says (and writes the setting it should), a book is read aloud from start to pause to seek with a stand-in for the voice engine, the
ambient sound follows the player, every foreground service answers a start request with `startForeground()` first, the reader opens a book.

Run: `gradle testDebugUnitTest --no-daemon` (set `ANDROID_HOME`). Robolectric needs one Android jar, offline:

    mkdir -p $ROBOLECTRIC_DEPS      # default /tmp/claude-0/robolectric-deps
    curl -fsSL -o $ROBOLECTRIC_DEPS/android-all-instrumented-15-robolectric-12650502-i7.jar \
      https://maven-central.storage-download.googleapis.com/maven2/org/robolectric/android-all-instrumented/15-robolectric-12650502-i7/android-all-instrumented-15-robolectric-12650502-i7.jar

The release workflow runs these tests (and `tests/host/run.sh`) before it builds: a failing test means no release.
What it cannot cover: the native voice and whisper engines, real audio, MediaCodec decoding, PdfRenderer pages, the look of the screens, the phone's own
behaviour. Those are checked on the host (`tests/host`) or by hand on the phone.
