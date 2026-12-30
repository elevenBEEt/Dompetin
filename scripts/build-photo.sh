#!/usr/bin/env bash
# Builds libdompetin_photo.so (native/photo + the core and imgproc parts of OpenCV, linked in) for the Android ABIs (ADR 0011).
# Usage: scripts/build-photo.sh [abi ...]      default: arm64-v8a armeabi-v7a x86_64; "host" builds the parity tool
# OpenCV's source is fetched once from PyPI (the official opencv-python source package), checked by hash and cached in
# $DOMPETIN_CV_DIR (default ~/.cache/dompetin-opencv). A first build takes a few minutes per ABI; after that, seconds.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/env.sh"
VERSION=4.14.0.94
SHA=4afa2ea1214453648be88259f035712454faa9039b686de7753569ba8eec1577
URL=https://files.pythonhosted.org/packages/67/8a/51ff1c6287be0b6cd3070cf095875da4ff7d6eda38507e6ada5608786a78/opencv_python_headless-$VERSION.tar.gz
DIR="${DOMPETIN_CV_DIR:-$HOME/.cache/dompetin-opencv}/$VERSION"
CV="$DIR/src/opencv"
OUT="$ROOT/android/app/src/main/jniLibs"
NDK="${ANDROID_NDK_HOME:-$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -1)}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
[ $# -gt 0 ] || set -- arm64-v8a armeabi-v7a x86_64

if [ ! -f "$CV/CMakeLists.txt" ]; then
  mkdir -p "$DIR/src"
  curl -fsSL --retry 3 -o "$DIR/opencv.tgz" "$URL"
  echo "$SHA  $DIR/opencv.tgz" | sha256sum -c --quiet
  tar xzf "$DIR/opencv.tgz" -C "$DIR/src" --strip-components=1
fi
OPTS=(-G Ninja -DCMAKE_BUILD_TYPE=MinSizeRel -DBUILD_LIST=core,imgproc -DBUILD_SHARED_LIBS=OFF -DBUILD_ANDROID_PROJECTS=OFF
  -DBUILD_ANDROID_EXAMPLES=OFF -DBUILD_JAVA=OFF -DBUILD_TESTS=OFF -DBUILD_PERF_TESTS=OFF -DBUILD_opencv_apps=OFF -DBUILD_DOCS=OFF
  -DWITH_OPENCL=OFF -DWITH_ITT=OFF -DWITH_IPP=OFF -DWITH_KLEIDICV=OFF -DWITH_PROTOBUF=OFF -DWITH_EIGEN=OFF -DWITH_LAPACK=OFF
  -DWITH_PTHREADS_PF=OFF -DCV_TRACE=OFF)
CXXFLAGS_CV="-ffunction-sections -fdata-sections -fvisibility=hidden"
FLAGS=(-std=c++17 -Os -fPIC -ffunction-sections -fdata-sections -fvisibility=hidden -Wall -Wextra -Werror
  -isystem "$CV/include" -isystem "$CV/modules/core/include" -isystem "$CV/modules/imgproc/include")
P="$ROOT/native/photo"
for abi in "$@"; do
  # Link-time optimisation and folding of identical functions halve the Android library; the cleaned pixels are the same.
  LTO=() LINK=() B="$DIR/build-$abi"
  if [ "$abi" != host ]; then LTO=(-flto=full) LINK=(-Wl,--icf=safe) B="$DIR/build-$abi-lto"; fi
  if [ ! -f "$B/done" ]; then
    CROSS=()
    [ "$abi" = host ] || CROSS=(-DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi"
      -DANDROID_PLATFORM=26 -DANDROID_STL=c++_static)
    cmake -S "$CV" -B "$B" "${OPTS[@]}" "${CROSS[@]}" "-DCMAKE_CXX_FLAGS=${LTO[*]} $CXXFLAGS_CV" > "$B.log" 2>&1 || { tail -20 "$B.log"; exit 1; }
    ninja -C "$B" >> "$B.log" 2>&1 || { tail -20 "$B.log"; exit 1; }
    touch "$B/done"
  fi
  mapfile -t THIRD < <(find "$B/3rdparty/lib" -name '*.a' 2>/dev/null)
  LIBS=("$(find "$B/lib" -name 'libopencv_imgproc.a')" "$(find "$B/lib" -name 'libopencv_core.a')" "${THIRD[@]}")
  if [ "$abi" = host ]; then
    c++ "${FLAGS[@]}" -isystem "$B" "$P/clean.cpp" "$P/host.cpp" "${LIBS[@]}" -lz -ldl -lpthread -o "$DIR/clean-host"
    echo "$DIR/clean-host"
    continue
  fi
  case $abi in arm64-v8a) T=aarch64-linux-android26;; armeabi-v7a) T=armv7a-linux-androideabi26;; x86_64) T=x86_64-linux-android26;; esac
  mkdir -p "$OUT/$abi"
  "$BIN/$T-clang++" "${FLAGS[@]}" "${LTO[@]}" "${LINK[@]}" -isystem "$B" "$P/clean.cpp" "$P/jni.cpp" -shared -static-libstdc++ -Wl,--gc-sections \
    -Wl,--exclude-libs,ALL -Wl,--no-undefined -Wl,-z,max-page-size=16384 -Wl,-s "${LIBS[@]}" -ljnigraphics -llog -lz -lm -ldl \
    -o "$OUT/$abi/libdompetin_photo.so"
  echo "$abi: $(stat -c %s "$OUT/$abi/libdompetin_photo.so") bytes"
done
