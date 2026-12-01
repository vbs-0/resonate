#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
: "${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to the Android SDK directory}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK directory}"
sdk="$(cd "$ANDROID_SDK_ROOT" && pwd)"
ndk="$(cd "$ANDROID_NDK_HOME" && pwd)"
tools="$sdk/build-tools/${ANDROID_BUILD_TOOLS:-35.0.0}"
api="$sdk/platforms/android-35/android.jar"
case "$(uname -s)" in
    Linux) host=linux-x86_64 ;;
    Darwin) host=darwin-x86_64 ;;
    *) echo "Run this script on Linux or macOS." >&2; exit 1 ;;
esac
llvm="$ndk/toolchains/llvm/prebuilt/$host/bin"

output="${1:-$root/Resonate.apk}"
mkdir -p "$(dirname "$output")"
output="$(cd "$(dirname "$output")" && pwd)/$(basename "$output")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{class,dex,package/lib}

"$tools/aapt2" compile --dir "$root/android/res" -o "$work/res.zip"
"$tools/aapt2" link -I "$api" --manifest "$root/android/AndroidManifest.xml" \
    "$work/res.zip" -o "$work/unsigned.apk"

sources=("$root"/android/src/com/resonate/speakercleaner/*.java)
if command -v javac >/dev/null 2>&1; then
    compiler=(javac)
else
    compiler=(java -m jdk.compiler/com.sun.tools.javac.Main)
fi
"${compiler[@]}" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath "$api" \
    -d "$work/class" "${sources[@]}"
(
    cd "$work/class"
    zip -q -r "$work/program.jar" .
)
java -cp "$tools/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 24 \
    --lib "$api" --pg-conf "$root/android/r8-rules.pro" --output "$work/dex" "$work/program.jar"
cp "$work/dex/classes.dex" "$work/package/"

build_abi() {
    local abi="$1" rust_target="$2" clang_target="$3"
    mkdir -p "$work/package/lib/$abi"
    rustc --edition=2021 --crate-name resonate_engine --crate-type=staticlib \
        --target "$rust_target" -C opt-level=z -C panic=abort -C lto=fat -C codegen-units=1 \
        "$root/android/native/engine.rs" -o "$work/engine.a"
    "$llvm/${clang_target}24-clang" -std=c11 -Os -fPIC -fvisibility=hidden -shared \
        -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,--no-undefined -Wl,-z,max-page-size=16384 \
        -Wl,-soname,libresonate.so -Wl,--strip-all \
        "$root/android/native/jni.c" "$work/engine.a" -lm -o "$work/package/lib/$abi/libresonate.so"
}

build_abi arm64-v8a aarch64-linux-android aarch64-linux-android
build_abi armeabi-v7a armv7-linux-androideabi armv7a-linux-androideabi
build_abi x86_64 x86_64-linux-android x86_64-linux-android

(
    cd "$work/package"
    zip -q -X -9 "$work/unsigned.apk" classes.dex lib/*/libresonate.so
)
"$tools/zipalign" -f -P 16 4 "$work/unsigned.apk" "$work/aligned.apk"

keystore="${ANDROID_DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}"
if [[ ! -f "$keystore" ]]; then
    mkdir -p "$(dirname "$keystore")"
    keytool -genkeypair -keystore "$keystore" -alias androiddebugkey -storepass android \
        -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US" >/dev/null
fi
"$tools/apksigner" sign --v1-signing-enabled false --v4-signing-enabled false --ks "$keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --out "$output" "$work/aligned.apk"
"$tools/apksigner" verify "$output"
printf 'APK: %s (%s bytes)\n' "$output" "$(wc -c < "$output" | tr -d ' ')"
