#!/usr/bin/env bash
# Build a real, 16KB-page-aligned QEMU aarch64-softmmu binary for ArmVirt.
# Outputs: app/src/main/jniLibs/arm64-v8a/libqemu-system-aarch64.so
#
# Why named libqemu-system-aarch64.so?
# Android 10+ enforces W^X and only permits executing binaries located inside
# the APK's read-only nativeLibraryDir. Naming the PIE executable lib*.so and
# setting jniLibs.useLegacyPackaging = true in Gradle lets Android extract it
# with +x permissions at install time — fully compliant with Play DCL rules.
#
# Requirements (Linux / macOS / WSL2):
#   - Android NDK r26+ (set ANDROID_NDK_HOME)
#   - meson, ninja, pkg-config, python3, git, curl, tar, make
#   - ~10 GB free disk space for source trees and build cache

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
OUT_DIR="$REPO_ROOT/app/src/main/jniLibs/arm64-v8a"
WORK_DIR="${WORK_DIR:-$SCRIPT_DIR/.build}"
PREFIX="$WORK_DIR/prefix"
API="${ANDROID_API:-28}"
QEMU_VERSION="${QEMU_VERSION:-9.2.2}"
LIBFFI_VERSION="${LIBFFI_VERSION:-3.4.6}"
GLIB_VERSION="${GLIB_VERSION:-2.82.4}"
PIXMAN_VERSION="${PIXMAN_VERSION:-0.44.2}"
LIBSLIRP_VERSION="${LIBSLIRP_VERSION:-4.8.0}"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME is not set." >&2
  echo "Example: export ANDROID_NDK_HOME=\"\$HOME/Android/Sdk/ndk/27.2.12479018\"" >&2
  exit 1
fi

HOST_OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
case "$HOST_OS" in
  linux*) HOST_TAG="linux-x86_64" ;;
  darwin*)
    if [[ "$(uname -m)" == "arm64" ]]; then
      HOST_TAG="darwin-arm64"
    else
      HOST_TAG="darwin-x86_64"
    fi
    ;;
  *) echo "Unsupported host OS: $HOST_OS (use Linux, macOS, or WSL2)" >&2; exit 1 ;;
esac

NDK_BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin"
if [[ ! -x "$NDK_BIN/aarch64-linux-android${API}-clang" ]]; then
  echo "ERROR: Clang compiler not found at $NDK_BIN/aarch64-linux-android${API}-clang" >&2
  exit 1
fi

for tool in meson ninja pkg-config python3 curl tar make; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "ERROR: Missing required build tool: $tool" >&2
    exit 1
  fi
done

mkdir -p "$WORK_DIR/src" "$PREFIX" "$OUT_DIR"

CROSS_FILE="$WORK_DIR/android-arm64-cross.ini"
sed -e "s|@NDK_BIN@|$NDK_BIN|g" \
    -e "s|@API@|$API|g" \
    -e "s|@PREFIX@|$PREFIX|g" \
    "$SCRIPT_DIR/android-arm64-cross.ini" > "$CROSS_FILE"

export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"
export CC="$NDK_BIN/aarch64-linux-android${API}-clang"
export AR="$NDK_BIN/llvm-ar"
export RANLIB="$NDK_BIN/llvm-ranlib"
export STRIP="$NDK_BIN/llvm-strip"

echo "==> Step 1/5: Building libffi $LIBFFI_VERSION..."
if [[ ! -f "$PREFIX/lib/libffi.a" ]]; then
  cd "$WORK_DIR/src"
  [[ -f "libffi-$LIBFFI_VERSION.tar.gz" ]] || \
    curl -fsSLO "https://github.com/libffi/libffi/releases/download/v$LIBFFI_VERSION/libffi-$LIBFFI_VERSION.tar.gz"
  rm -rf "libffi-$LIBFFI_VERSION"
  tar -xf "libffi-$LIBFFI_VERSION.tar.gz"
  cd "libffi-$LIBFFI_VERSION"
  ./configure --host=aarch64-linux-android --prefix="$PREFIX" \
    --disable-shared --enable-static \
    CFLAGS="-O2 -fPIC -D__ANDROID_API__=$API"
  make -j"$(nproc 2>/dev/null || sysctl -n hw.ncpu)" install
fi

echo "==> Step 2/5: Building Pixman $PIXMAN_VERSION..."
if [[ ! -f "$PREFIX/lib/libpixman-1.a" ]]; then
  cd "$WORK_DIR/src"
  [[ -f "pixman-$PIXMAN_VERSION.tar.gz" ]] || \
    curl -fsSLO "https://www.cairographics.org/releases/pixman-$PIXMAN_VERSION.tar.gz"
  rm -rf "pixman-$PIXMAN_VERSION"
  tar -xf "pixman-$PIXMAN_VERSION.tar.gz"
  meson setup "$WORK_DIR/build-pixman" "pixman-$PIXMAN_VERSION" \
    --cross-file "$CROSS_FILE" \
    --prefix="$PREFIX" \
    --default-library=static \
    -Dtests=disabled -Dgtk=disabled -Dlibpng=disabled
  ninja -C "$WORK_DIR/build-pixman" install
fi

echo "==> Step 3/5: Building GLib $GLIB_VERSION..."
if [[ ! -f "$PREFIX/lib/libglib-2.0.a" ]]; then
  cd "$WORK_DIR/src"
  GLIB_MINOR="${GLIB_VERSION%.*}"
  [[ -f "glib-$GLIB_VERSION.tar.xz" ]] || \
    curl -fsSLO "https://download.gnome.org/sources/glib/$GLIB_MINOR/glib-$GLIB_VERSION.tar.xz"
  rm -rf "glib-$GLIB_VERSION"
  tar -xf "glib-$GLIB_VERSION.tar.xz"
  meson setup "$WORK_DIR/build-glib" "glib-$GLIB_VERSION" \
    --cross-file "$CROSS_FILE" \
    --prefix="$PREFIX" \
    --default-library=static \
    -Dtests=false -Dman-pages=disabled -Dselinux=disabled -Dxattr=false \
    -Dlibmount=disabled -Dintrospection=disabled -Dnls=disabled
  ninja -C "$WORK_DIR/build-glib" install
fi

echo "==> Step 4/5: Building libslirp $LIBSLIRP_VERSION (virtio-net user NAT)..."
if [[ ! -f "$PREFIX/lib/libslirp.a" ]]; then
  cd "$WORK_DIR/src"
  [[ -f "libslirp-v$LIBSLIRP_VERSION.tar.gz" ]] || \
    curl -fsSLO "https://gitlab.freedesktop.org/slirp/libslirp/-/archive/v$LIBSLIRP_VERSION/libslirp-v$LIBSLIRP_VERSION.tar.gz"
  rm -rf "libslirp-v$LIBSLIRP_VERSION"
  tar -xf "libslirp-v$LIBSLIRP_VERSION.tar.gz"
  meson setup "$WORK_DIR/build-slirp" "libslirp-v$LIBSLIRP_VERSION" \
    --cross-file "$CROSS_FILE" \
    --prefix="$PREFIX" \
    --default-library=static
  ninja -C "$WORK_DIR/build-slirp" install
fi

echo "==> Step 5/5: Building QEMU $QEMU_VERSION (aarch64-softmmu)..."
cd "$WORK_DIR/src"
[[ -f "qemu-$QEMU_VERSION.tar.xz" ]] || \
  curl -fsSLO "https://download.qemu.org/qemu-$QEMU_VERSION.tar.xz"
rm -rf "qemu-$QEMU_VERSION"
tar -xf "qemu-$QEMU_VERSION.tar.xz"

mkdir -p "$WORK_DIR/build-qemu"
cd "$WORK_DIR/build-qemu"
"$WORK_DIR/src/qemu-$QEMU_VERSION/configure" \
  --cross-prefix="$NDK_BIN/aarch64-linux-android-" \
  --cc="$CC" \
  --host-cc=cc \
  --target-list=aarch64-softmmu \
  --enable-tcg \
  --enable-slirp \
  --enable-pie \
  --disable-docs \
  --disable-tools \
  --disable-guest-agent \
  --disable-gtk \
  --disable-sdl \
  --disable-curses \
  --disable-vnc \
  --disable-spice \
  --disable-libusb \
  --disable-capstone \
  --extra-cflags="-O2 -fPIE -D__ANDROID_API__=$API -I$PREFIX/include" \
  --extra-ldflags="-pie -L$PREFIX/lib -Wl,-z,max-page-size=16384"

ninja qemu-system-aarch64
"$STRIP" -o "$OUT_DIR/libqemu-system-aarch64.so" qemu-system-aarch64
chmod 0755 "$OUT_DIR/libqemu-system-aarch64.so"

echo ""
echo "SUCCESS! Bundled binary written to:"
echo "  $OUT_DIR/libqemu-system-aarch64.so"
echo ""
echo "Rebuild the APK in Android Studio / Gradle — ArmVirt will automatically"
echo "detect nativeLibraryDir/libqemu-system-aarch64.so and launch VMs directly."
