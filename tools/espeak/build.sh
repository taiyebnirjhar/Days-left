#!/bin/sh
# Builds libdaysespeak.so for arm64 and copies it to app/src/main/jniLibs/arm64-v8a. Needs a clone of https://github.com/espeak-ng/espeak-ng
# in $ESPEAK_SRC (default ~/deps/espeak-ng) and the Android NDK.
set -e
cd "$(dirname "$0")"
ESPEAK_SRC=${ESPEAK_SRC:-$HOME/deps/espeak-ng}
NDK=${ANDROID_NDK:-/opt/android/ndk/27.2.12479018}
B=/tmp/espeak-android; rm -rf $B; mkdir -p $B
cmake -S . -B $B -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=Release -DESPEAK_SRC=$ESPEAK_SRC -DANDROID_STL=c++_static
cmake --build $B --target daysespeak -j4
$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip -o ../../app/src/main/jniLibs/arm64-v8a/libdaysespeak.so $B/libdaysespeak.so
ls -la ../../app/src/main/jniLibs/arm64-v8a/libdaysespeak.so
