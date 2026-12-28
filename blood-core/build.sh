#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP_DIR="$(cd "$ROOT/.." && pwd)"
export PATH="$HOME/.blood/bin:$PATH"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$(ls -d "$HOME"/Android/Sdk/ndk/* 2>/dev/null | sort -V | tail -n1)}"
NDK_CLANG="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android28-clang"

ARM_OUT="$APP_DIR/app/src/main/jniLibs/arm64-v8a"
HOST_OUT="$ROOT/build/host"
GEN_OUT="$ROOT/build/gen"
mkdir -p "$ARM_OUT" "$HOST_OUT" "$GEN_OUT"

cd "$ROOT"
echo "==> Checking, linting, and testing Blood mobile core..."
blood check
blood lint
blood test --engine native --release

echo "==> Building android-arm64 cdylib (libkinoko_blood.so, release opt-z)..."
blood build kinoko_mobile --release --opt z --lto thin --target android-arm64 --emit cdylib --emit-header "$GEN_OUT/kinoko_blood.h" -o "$ARM_OUT/libkinoko_blood.so"

echo "==> Building Android JNI shim (libkinoko_jni.so)..."
"$NDK_CLANG" -Os -shared -fPIC -Wl,--gc-sections -s \
    -I"$GEN_OUT" \
    "$ROOT/jni/kinoko_jni.c" \
    -L"$ARM_OUT" -lkinoko_blood \
    -Wl,-rpath,'$ORIGIN' \
    -Wl,-soname,libkinoko_jni.so \
    -o "$ARM_OUT/libkinoko_jni.so"

echo "==> Building Linux x64 host cdylib + JNI shim for JVM unit tests..."
blood build kinoko_mobile --emit cdylib --emit-header "$GEN_OUT/kinoko_blood_host.h" -o "$HOST_OUT/libkinoko_blood.so"

JAVA_INC="$(dirname "$(find /usr/lib/jvm "$HOME/.local/share/mise/installs/java" -name jni.h 2>/dev/null | head -n1)")"
if [ -n "$JAVA_INC" ] && [ -f "$JAVA_INC/jni.h" ]; then
    cc -O2 -shared -fPIC \
        -I"$GEN_OUT" -I"$JAVA_INC" -I"$JAVA_INC/linux" \
        "$ROOT/jni/kinoko_jni.c" \
        -L"$HOST_OUT" -lkinoko_blood \
        -Wl,-rpath,'$ORIGIN' \
        -o "$HOST_OUT/libkinoko_jni.so"
fi

ls -lh "$ARM_OUT" "$HOST_OUT"
