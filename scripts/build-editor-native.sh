#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK" ]]; then echo "Configura ANDROID_HOME"; exit 1; fi
NDK="$SDK/ndk/28.2.13676358"
CMAKE="$SDK/cmake/3.22.1/bin/cmake"
BUILD="$PWD/app/build/editor-native-${EDITOR_ABI:-arm64-v8a}"
ABI="${EDITOR_ABI:-arm64-v8a}"
DEST="$PWD/app/src/main/jniLibs/$ABI"
"$CMAKE" -S app/src/editorNative -B "$BUILD" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI="$ABI" -DANDROID_PLATFORM=android-29 \
  -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release \
  -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
  $( [[ "$ABI" == x86_64 ]] && echo "-DGGML_AVX=ON -DGGML_AVX2=ON -DGGML_FMA=ON -DGGML_F16C=ON" )
"$CMAKE" --build "$BUILD" --target clipeditor --parallel 2
mkdir -p "$DEST"
cp "$BUILD/libclipeditor.so" "$DEST/libclipeditor.so"
