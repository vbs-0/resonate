# Resonate Speaker Cleaner

**Rust-powered, open-source speaker cleaner for Android.** Resonate generates
cleaning tones on-device and plays them through the phone’s media speaker.
The Android app works offline and has no third-party runtime dependencies.

[Download Resonate 1.2.2](https://raw.githubusercontent.com/vbs-0/resonate/5ba5ef65c4537de60efeee323187baf784ac82e2/v1.2.2/Resonate.apk) ·
[Release notes](https://github.com/vbs-0/resonate/releases) ·
[Apache 2.0 license](LICENSE)

## Android app

| Requirement | Details |
| --- | --- |
| Android | 7.0 or later (API 24+) |
| Device architectures | ARM64, ARMv7, x86-64 |
| Package | `com.resonate.speakercleaner` |
| APK size | 29 KB |

- **Water eject** uses a pulsed 165 Hz tone. **Dust sweep** sweeps from 280 to 720 Hz.
- Choose a **15-, 30-, or 60-second** cycle. Tap **Stop cleaning** to stop early.
- The interface follows the system’s light or dark theme.
- Add **Speaker Cleaner** from **Quick Settings → Edit** for a shortcut to the app.

Open the APK on your device, follow Android’s install prompt, and launch
**Speaker Cleaner**. Disconnect headphones and Bluetooth audio, then select your
mode and tap **Start cleaning**. Playback begins at maximum media volume. The
phone’s volume buttons can turn it down. Resonate restores the previous volume
if the cycle ends while the volume is still at the level set by the app.

## Built with Rust and Java

- [Rust tone engine](android/native/engine.rs) generates a three-second PCM loop
  on demand. Playback caches the last generated tone.
- [C JNI bridge](android/native/jni.c) passes PCM samples to Android. Native
  Java views and Android’s `AudioTrack` handle the interface, routing, and playback.
- The [local browser edition](src/main.rs) shares the waveform generator.
- R8 shrinks the Java layer. The build uses size optimization and link-time
  optimization for Rust and strips the native library.

The [RealmeParts implementation](https://github.com/mizdrake7/device_realme_r5x/commit/63782a7a5db2d0af7ce27029a69241a1cb5ef710)
was a reference for the speaker-cleaning feature. Resonate runs independently
of ROM Settings using Android’s public media APIs.

## Build the APK

Install Android SDK Platform 35, Build-Tools 35.0.0, NDK r27c, a JDK, Rust, and
zip on Linux or macOS. Set `ANDROID_SDK_ROOT` and `ANDROID_NDK_HOME`, then run:

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
./android/build-apk.sh
```

The script creates a debug-signed `Resonate.apk` for sideloading. Set
`ANDROID_DEBUG_KEYSTORE` to the matching key when building an update for an
existing installation.

## Run the browser edition

```sh
cargo run --release
```

Open [127.0.0.1:3000](http://127.0.0.1:3000) on the computer running Resonate.
To use a phone on the same Wi-Fi network, set `RESONATE_ADDR=0.0.0.0:3000`
and open the computer’s local IP address at port 3000 on the phone.

## License

Resonate is open source under the [Apache License, Version 2.0](LICENSE).
