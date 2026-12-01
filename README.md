# Resonate

Resonate is a speaker cleaning utility. It synthesizes a pulsed 165 Hz tone and
a 280–720 Hz sweep with Rust.

## Android

Open `Resonate.apk` on a device running Android 7.0 or later and follow the
Android installer prompt. Launch **Speaker Cleaner** from the app drawer.
The app works offline and uses the built-in media speaker. Select a mode and
duration, then tap **Start cleaning**. Each cycle starts at maximum media volume.
Use the phone’s volume buttons to turn it down. The app restores the previous
volume when the cycle ends if you left it at maximum. Tapping **Stop cleaning**
or leaving the app also ends playback.

To add the Quick Settings shortcut, open **Quick Settings → Edit** and drag
**Speaker Cleaner** from **Third-party app tiles** into your active tiles.
Tap the tile to open the app, then tap **Start cleaning** to play a tone.

The native Android activity handles audio routing and controls. The Rust
engine generates a three-second PCM loop on demand and caches the last tone.
There are no third-party runtime dependencies or recorded audio assets.

The [RealmeParts implementation](https://github.com/mizdrake7/device_realme_r5x/commit/63782a7a5db2d0af7ce27029a69241a1cb5ef710)
adds a settings activity, a bundled tone, and the vendor-specific
`status_earpiece_clean` audio toggle. Resonate uses Android’s public media
APIs and runs independently of the ROM’s Settings app.

### Build the APK

Install Android SDK Platform 35, Build-Tools 35.0.0, NDK r27c, a JDK, and Rust on
Linux or macOS. Point `ANDROID_SDK_ROOT` and `ANDROID_NDK_HOME` to those tools,
then run:

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
./android/build-apk.sh
```

The script signs `Resonate.apk` with the local Android debug key for sideloading.

## Browser edition

With a stable Rust toolchain installed, run:

```sh
cargo run --release
```

Open [http://127.0.0.1:3000](http://127.0.0.1:3000) in a modern browser.

## Use

Select **Water eject** for a pulsed 165 Hz tone or **Dust sweep** for a frequency
sweep from 280 to 720 Hz. Choose a 15-, 30-, or 60-second cycle and start at a
comfortable volume. Disconnect headphones or Bluetooth audio if you want
playback through the device's own speaker. A cycle ends automatically, and the
stop button ends it early.

Tones may help dislodge loose moisture or debris at the speaker grille. They
cannot repair damage.

Set `RESONATE_ADDR` to change the listen address or port. The default address
keeps the app local to your machine.

## Play through a phone speaker

On a computer connected to the same Wi-Fi as the phone, run:

```sh
# macOS or Linux
RESONATE_ADDR=0.0.0.0:3000 cargo run --release
```

```powershell
# Windows PowerShell
$env:RESONATE_ADDR = "0.0.0.0:3000"
cargo run --release
```

On the phone, open the computer’s Wi-Fi IP address on port 3000 in the browser.
The sound plays through the phone’s selected audio output.
