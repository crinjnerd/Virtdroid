# Bundled NDK QEMU Backend (`libqemu-system-aarch64.so`)

This directory contains a reproducible cross-compilation pipeline to build a real **QEMU `aarch64-softmmu`** (TCG + `libslirp` user-mode networking) executable for **ArmVirt**.

## Why It Isn't Pre-Built in the Cloud Container

The AI Studio cloud build environment ships only the Android SDK (no Android NDK, CMake, Meson, Ninja, or `pkg-config`). Rather than shipping a fake stub or downloading untrusted external binaries at runtime (which violates Google Play's Dynamic Code Loading policy and Android 10+ W^X restrictions), ArmVirt packages everything cleanly so you can compile and bundle the real binary from your local machine.

## Build Steps (Linux / macOS / WSL2)

1. Export this project as a ZIP or push it to GitHub and clone locally.
2. Install prerequisites:
   - Android NDK r26+ (set `ANDROID_NDK_HOME`)
   - `meson`, `ninja`, `pkg-config`, `python3`, `curl`, `tar`, `make`
3. Run the build script from the repository root:

```bash
export ANDROID_NDK_HOME="$HOME/Android/Sdk/ndk/27.2.12479018"
chmod +x native/qemu-android/build_qemu_android.sh
./native/qemu-android/build_qemu_android.sh
```

4. The script places the stripped, 16 KB page-aligned PIE executable at:

```text
app/src/main/jniLibs/arm64-v8a/libqemu-system-aarch64.so
```

5. Build & install the APK (`./gradlew :app:assembleDebug`). Because `app/build.gradle.kts` enables `packaging { jniLibs { useLegacyPackaging = true } }`, Android automatically extracts `libqemu-system-aarch64.so` into `applicationInfo.nativeLibraryDir` with execute permission.

## Runtime Integration in ArmVirt

Once `libqemu-system-aarch64.so` is bundled:
- **Host Probe** automatically detects the binary in `nativeLibraryDir` and flips the backend status to **Bundled NDK QEMU Ready**.
- **SAF Image Staging**: On launch, ArmVirt automatically copies any assigned `content://` kernel, initrd, or rootfs image into `filesDir/vm_staging/<vm_id>/` (reusing unchanged files by size) so native QEMU receives direct POSIX file paths.
- **Live Serial Console**: ArmVirt invokes `ProcessBuilder` with `LD_LIBRARY_PATH` pointing to `nativeLibraryDir`, streams live stdout/stderr output directly into the Launch tab console, lets you send interactive commands to guest stdin, and supports clean process termination (`Stop VM`).
