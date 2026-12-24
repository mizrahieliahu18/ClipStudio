#!/usr/bin/env bash
# Builds the faster ARMv8.2 version of the Whisper bridge (arm64 phones only).
set -euo pipefail
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
NDK="$SDK/ndk/28.2.13676358"
CMAKE="$SDK/cmake/3.22.1/bin/cmake"
DEST="$PWD/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$DEST"
COMMON=(-DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29
        -DCMAKE_BUILD_TYPE=Release -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON)
"$CMAKE" -S app/src/whisperFast -B app/build/whisper-fast "${COMMON[@]}" -DANDROID_STL=c++_shared
"$CMAKE" --build app/build/whisper-fast --target clipwhisper_fast --parallel 2
cp app/build/whisper-fast/libclipwhisper_fast.so "$DEST/"
