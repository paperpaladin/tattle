# Tattle

Tattle is an Android app that shows what your phone gives away to the apps installed on it, and what an app has to be allowed before it can read each thing.

[![Release](https://img.shields.io/github/v/release/paperpaladin/tattle)](https://github.com/paperpaladin/tattle/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Privacy tab showing the identifiers any app can read without asking">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="Identifiers page, with a serial number read blocked by Android">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="Live sensor readings with graphs">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="200" alt="Tools tab">

For every value it tells you whether an app needs nothing at all to read it, a permission Android grants silently at install, one you have to approve, special access, or Shizuku or root. If Android refuses, you see the error it gave.

The app has no internet permission, so it can't send anything anywhere. There are no Google libraries in it and no analytics.

It runs on Android 8 and later.

## What it shows

- Device and build details, CPU, GPU, memory, storage, battery and display
- Sensors, with live graphs
- Cameras, audio and media codecs
- Wi-Fi, mobile network, Bluetooth, NFC, GNSS and USB
- Android ID, the Widevine ID, the advertising and Google IDs, key attestation, and the hardware IDs Android blocks
- Every value again, sorted by what an app needs before it can read it
- A fingerprint lab, which builds a hash from values that need no permission and checks whether it survives a reinstall
- What a web page or WebView can work out about the phone, run offline on a page inside the app

I also added hardware tests, because once the app could read all of this they were easy to put in. There are 28. You can fill the screen with solid colours and gradients to look for dead pixels or burn-in, draw across a grid to find dead spots on the touchscreen, press each button, play sound through the speakers and earpiece, and record from each microphone. Others check the vibration motor, the torch, the cameras, the fingerprint reader, and sensors like proximity, light and the compass. The rest cover a GPS fix, charging, the headphone jack, USB OTG, NFC tags, Bluetooth and Wi-Fi scans and the infrared emitter. Each one ends as a pass, a fail or a skip. You can run them one at a time or all in order, then copy or share the results as plain text. Nothing is saved once you close the app.

There are also live monitors, a floating overlay and two home-screen widgets. Export writes JSON, Markdown or HTML, with identifiers taken out unless you ask for them.

Shizuku and root are off until you turn one on. [docs/PERMISSIONS.md](docs/PERMISSIONS.md) lists every permission the app declares and why.

## Download

The APK is on the [releases page](https://github.com/paperpaladin/tattle/releases/latest).

You can check a download with `apksigner verify --print-certs`, or with an app like AppVerifier. The package name and certificate fingerprint should be

```
com.paperpaladin.tattle
15:1B:DF:74:D0:76:B2:00:DE:AE:66:35:4C:F1:F8:15:DE:B7:A0:61:16:04:BC:8A:8E:10:65:AE:B3:91:67:AE
```

## Tested on

It has been run on emulators for Android 8, 10, 12, 13 and 16, a Samsung Galaxy Note9 on Android 10, and a Pixel 7a on GrapheneOS with Android 17. Phones differ a lot in what they report, so if something looks wrong on yours please [open an issue](https://github.com/paperpaladin/tattle/issues) with the model and Android version. The detailed emulator and Note9 checks are in `docs/STATUS.md`.

## Building

You need JDK 21 and the Android SDK with platform 37.

```
./gradlew assembleStandardDebug
./gradlew testStandardDebugUnitTest lint
```

Release builds are reproducible. `scripts/check-reproducible.sh` builds one twice and compares the files. Dependencies are pinned in `gradle/libs.versions.toml` and only come from Maven Central and Google's Maven.

## Licence

GPL-3.0 or later. See [LICENSE](LICENSE).
