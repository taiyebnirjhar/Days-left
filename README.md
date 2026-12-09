<p align="center">
  <img src="docs/icon.svg" width="96" alt="Lockin">
</p>

<h1 align="center">Lockin</h1>

<p align="center">
  <b>Become who you always wanted to be.</b><br>
  A reader for people becoming readers: your book and its audiobook, kept in sync.
</p>

<p align="center">
  <a href="https://lockin.taiyebnirjhor.com"><b>lockin.taiyebnirjhor.com</b></a> ·
  <a href="https://github.com/taiyebnirjhar/Days-left/releases/latest">Download the APK</a> ·
  <a href="ARCHITECTURE.md">Design notes</a>
</p>

<p align="center">
  <img src="docs/img/s_home.webp" width="200" alt="Library">
  <img src="docs/img/r_mark.webp" width="200" alt="The reader follows the narrator">
  <img src="docs/img/r_pin.webp" width="200" alt="Find my page, Play page, Pins">
</p>

Free, for Android 8 and up. No account, no ads, no server: your books and everything the app works out stay on your phone.

## What it does

**Read and listen together.** Add a PDF or EPUB and an audiobook of the same book. The page follows the narrator, the spoken sentence is highlighted, and the app never loses your place.

- **Find my page** (where is the audio on the page?) and **Play this page** (start the audio here), instant once the book is linked.
- **Pins** to mark a page and a moment yourself.
- **Full-book sync** runs in the background: the app listens to short samples with an on-device speech model (whisper.cpp) and links the whole audiobook to the text. A highlight is shown only when it is right; no highlight beats a wrong one.

**No audiobook? It reads to you.** Switch on *Read it aloud* and an on-device natural voice (Piper, via sherpa-onnx) reads the book, with the same marker, pins and page-follow. Choose a voice and a preset, and add a background sound (rain, waves, fire, crickets, birds, wind, space, soft music) from CC0 recordings.

**A reader that stays out of the way.** Eye-friendly page themes, margin trim, swipe or continuous scroll, zoom and text size, rotation, a touch lock.

**Countdowns.** Put the days and hours left to an exam, a trip or a goal in your status bar, so the date follows you. Templates, yearly repeat, finish alerts, and a large text overlay.

**Insights and plans.** Group books into learning plans with a deadline and see what you finished.

## Install

1. Open <https://lockin.taiyebnirjhor.com> on your phone and tap **Download**, or take the APK from the [latest release](https://github.com/taiyebnirjhar/Days-left/releases/latest).
2. Allow installs from your browser when Android asks, and install.
3. Updates: Lockin tells you when a new version is out (**Settings → Check for update**). One tap downloads and installs it in the background.

If Android refuses with "verification failure", turn off *Scan apps* in Play Protect for the install, or allow it, and try again.

## Build

You need JDK 17, the Android SDK (platform 36, NDK 27.2.12479018, CMake 3.22.1) and `ANDROID_HOME` set. The app is plain Java, with no androidx; the UI is built in code. One native library (`dayswhisper`, the vendored whisper.cpp) plus the sherpa-onnx voice libraries, `arm64-v8a` only.

```bash
export ANDROID_HOME=/path/to/android-sdk
gradle assembleDebug --no-daemon -q      # app/build/outputs/apk/debug/app-debug.apk
```

## Test

No phone needed.

```bash
tests/host/run.sh                        # pure-Java checks: sync, voice, structure, EPUB, audio
tests/host/simrun.sh                     # simulation of the adaptive sync on a 9.7 h book
gradle testDebugUnitTest --no-daemon -q  # screens and flows on the JVM (Robolectric)
tests/e2e/run.sh                         # end-to-end sync accuracy with a real speech model
```

CI runs the first and third on every push to `main`; a failing test blocks the release.

## Release

Bump `versionCode` and `versionName` in `app/build.gradle` and push to `main`. The workflow runs the tests, builds, signs the APK with the key in `signing/` (it refuses to publish if the certificate differs) and publishes `v<versionName>` on GitHub Releases. The in-app updater reads that release. Never change the signing key: updates would stop installing.

## The site

`docs/` is the landing page, served by GitHub Pages at <https://lockin.taiyebnirjhor.com> (the `CNAME` file lives there). The Download button asks GitHub for the latest release, so it needs no edit per version.

## Map

```
app/src/main/java/com/taiyeb/daysleft/   the app (plain Java)
app/src/main/cpp/                        JNI and whisper.cpp
app/src/test/                            Robolectric screen tests
tests/host/                              pure-Java checks and the sync simulation
tests/e2e/                               end-to-end sync test with real speech
ambient/  tools/                         background sound recordings and how they were built
docs/                                    the website
ARCHITECTURE.md                          design notes (sync, matching, accuracy)
CLAUDE.md                                what changed in every release, and what is untested
```

## Status

A personal project, built in the open. Everything on this page runs in tests; much of it has not yet been confirmed on a phone or by ear, and `CLAUDE.md` says exactly which parts. Bugs found on the phone become tests first.

## Credits

Speech recognition: [whisper.cpp](https://github.com/ggml-org/whisper.cpp). Voices: [Piper](https://github.com/rhasspy/piper) models run by [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), with phonemes from [espeak-ng](https://github.com/espeak-ng/espeak-ng). PDF text: [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android). Background sounds: CC0 recordings from freesound.org, listed in [ambient/CREDITS.md](ambient/CREDITS.md).
