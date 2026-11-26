#!/usr/bin/env bash
# Build ffmpeg + ffprobe for Android arm64 (with libx264), packaged as libffmpeg.so / libffprobe.so
# so Android extracts them to the app's native library dir, where they may be executed.
# Usage: android/ffmpeg/build.sh OUT_DIR      (needs ANDROID_NDK_HOME or ANDROID_NDK_LATEST_HOME)
set -euo pipefail

FFMPEG_VERSION="7.1.1"
API=24
OUT="$(realpath -m "${1:?usage: build.sh OUT_DIR}")"
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME}}"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
WORK="$(mktemp -d)"
PREFIX="$WORK/prefix"
JOBS="$(nproc)"

export CC="$TC/bin/aarch64-linux-android${API}-clang"
export CXX="$TC/bin/aarch64-linux-android${API}-clang++"
export AR="$TC/bin/llvm-ar" NM="$TC/bin/llvm-nm" RANLIB="$TC/bin/llvm-ranlib" STRIP="$TC/bin/llvm-strip"
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"

echo "NDK: $NDK"
cd "$WORK"

# ---- x264 (H.264 encoder used for the report's shot clips) ----
git clone --depth 1 --branch stable https://code.videolan.org/videolan/x264.git x264 \
  || git clone --depth 1 https://github.com/mirror/x264.git x264
(
  cd x264
  ./configure --prefix="$PREFIX" --host=aarch64-linux-android --cross-prefix="$TC/bin/llvm-" \
    --sysroot="$TC/sysroot" --enable-static --enable-pic --disable-cli --disable-opencl
  make -j"$JOBS"
  make install
)

# ---- ffmpeg ----
curl -fsSL "https://ffmpeg.org/releases/ffmpeg-${FFMPEG_VERSION}.tar.xz" -o ffmpeg.tar.xz
tar xJf ffmpeg.tar.xz
(
  cd "ffmpeg-${FFMPEG_VERSION}"
  ./configure \
    --prefix="$PREFIX" --target-os=android --arch=aarch64 --cpu=armv8-a --enable-cross-compile \
    --cc="$CC" --cxx="$CXX" --ar="$AR" --nm="$NM" --ranlib="$RANLIB" --strip="$STRIP" \
    --sysroot="$TC/sysroot" --pkg-config=pkg-config --pkg-config-flags=--static \
    --extra-cflags="-I$PREFIX/include" --extra-ldflags="-L$PREFIX/lib" \
    --disable-autodetect --enable-zlib --enable-gpl --enable-libx264 \
    --enable-static --disable-shared --enable-pic \
    --disable-doc --disable-ffplay --disable-debug --disable-network --disable-avdevice \
    || { tail -n 80 ffbuild/config.log; exit 1; }
  make -j"$JOBS"
  make install
)

mkdir -p "$OUT"
cp "$PREFIX/bin/ffmpeg" "$OUT/libffmpeg.so"
cp "$PREFIX/bin/ffprobe" "$OUT/libffprobe.so"
"$STRIP" "$OUT/libffmpeg.so" "$OUT/libffprobe.so"
ls -la "$OUT"
file "$OUT"/*.so || true
