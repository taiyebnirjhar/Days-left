#!/bin/sh
# Compiles the pure-Java classes (no Android runtime needed) and runs HostTests.
set -e
cd "$(dirname "$0")/../.."
SRC=app/src/main/java/com/taiyeb/daysleft
OUT=$(mktemp -d)
AJ=${ANDROID_HOME:-/opt/android}/platforms/android-36/android.jar
javac -cp "$AJ" -d "$OUT" $SRC/Calc.java $SRC/Store.java $SRC/PageMatcher.java $SRC/BookIndex.java $SRC/Aligner.java $SRC/Alignment.java $SRC/Version.java tests/host/HostTests.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.HostTests
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/Highlight.java $SRC/MarkerTrack.java tests/host/MarkerCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.MarkerCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/Timeline.java tests/host/TimelineCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.TimelineCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/SpeechText.java tests/host/SpeechTextCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.SpeechTextCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/Structure.java tests/host/StructureCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.StructureCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/TimeStretch.java $SRC/VoiceCache.java $SRC/PcmDecoder.java tests/host/StretchCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.StretchCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/VoiceDsp.java tests/host/DspCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.DspCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/VoiceFx.java tests/host/FxCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.FxCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/AmbientTexture.java tests/host/TextureCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.TextureCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/Journal.java $SRC/Learn.java $SRC/Store.java $SRC/YoutubeCaptions.java $SRC/MiniJson.java $SRC/Transcript.java tests/host/JournalCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.JournalCheck
javac -cp "$OUT:$AJ" -d "$OUT" $SRC/Habit.java tests/host/HabitCheck.java
java -cp "$OUT:$AJ" com.taiyeb.daysleft.HabitCheck
javac -d "$OUT" $SRC/Transcript.java tests/host/TranscriptCheck.java
java -cp "$OUT" com.taiyeb.daysleft.TranscriptCheck
javac -d "$OUT" $SRC/MiniJson.java $SRC/YoutubeCaptions.java $SRC/Transcript.java tests/host/YoutubeCheck.java
java -cp "$OUT" com.taiyeb.daysleft.YoutubeCheck
javac -d "$OUT" $SRC/EpubToPdf.java tests/host/EpubCheck.java
java -cp "$OUT" com.taiyeb.daysleft.EpubCheck
python3 tests/host/check_services.py
