# Tattle

Tattle is an Android app that reports what a phone reveals about itself: hardware, sensors, software, settings and identifiers. Each value is labelled with what an ordinary installed app needs in order to read it, so you can see what any app on your phone can learn about you.

It is free software under the GPL, version 3 or later.

## Status

In development. Everything below is built. How far each part has been checked is stated after the list.

- Device and build, system and software
- CPU and SoC, GPU, memory and storage, battery and power, display
- Sensors, cameras, audio, media codecs
- Networks and Wi-Fi, mobile network, Bluetooth, NFC, GPS and USB
- Identifiers: ANDROID_ID, MediaDrm, the Google-tied IDs, the hardware IDs Android refuses, key attestation
- Fingerprint: the signals device-fingerprinting code collects, with a combined hash at three stability levels
- Browser: what a web page or an embedded WebView can compute, run on a page bundled in the app with all network access blocked
- Settings, language and time; users, security and accessibility; input and haptics; installed apps
- Privacy exposure: every value regrouped by what an app needs to read it, and a fingerprint lab
- Tools: live monitors with a task panel, hardware tests, a floating overlay, export, and optional Shizuku or root access
- Two home-screen widgets

The app opens on a dashboard: live cards for the processor, battery, memory, storage and network, read once a second while the page is on screen. Tabs under the title lead to five more pages: Hardware, which opens with a labelled drawing of the phone; Privacy, with the exposure view; System; Network; and Tools.

What has been checked, all on emulators for Android 8, 10, 12, 13 and 16:

- Every section loads on all five versions, and a sample of values matches `adb shell getprop`.
- The fingerprint lab: on the Android 16 emulator its hashes were identical after uninstalling and reinstalling, and after a reboot.
- Grant to reveal, the live monitors, the floating overlay, the JSON export with redaction, and the Shizuku route, each driven on screen on the Android 16 emulator.
- The release build is reproducible.

A release is signed outside the Gradle build, so the key never enters the repository and the unsigned APK stays reproducible. `scripts/sign-release.sh` builds the unsigned APK, signs a copy with the keystore named in `TATTLE_KEYSTORE`, asks for its password on the terminal, and prints the certificate's SHA-256 fingerprint. It refuses a keystore that sits inside the repository. Releases on GitHub are signed with this certificate. An APK can be checked against it with `apksigner verify --print-certs`, or on the phone with an app such as AppVerifier:

```
com.paperpaladin.tattle
15:1B:DF:74:D0:76:B2:00:DE:AE:66:35:4C:F1:F8:15:DE:B7:A0:61:16:04:BC:8A:8E:10:65:AE:B3:91:67:AE
```

The F-Droid build (`com.paperpaladin.tattle.fdroid`) is signed by F-Droid with its own key, so its fingerprint differs.

What has been checked on one physical phone, a Samsung Galaxy Note9 with Android 10:

- Every section loads, with about twice as many values as the emulator gives, and a sample matches `adb shell getprop`.
- The hardware-backed values: Widevine L1, a key attestation chain that ends in Google's root, 41 sensors, three cameras, the GPU driver, per-core CPU frequencies and 68 thermal zones.
- The fingerprint lab hashes, identical after uninstalling and reinstalling.
- The live monitors, the floating overlay, Grant to reveal, the App settings for battery current, export in all three formats, and 19 of the 28 hardware tests opening.

What has not been checked:

- Android 17. Its emulator images do not start on the development machine.
- A Pixel, or GrapheneOS.
- The root route and nine of the hardware tests. They build and their logic is unit-tested. The widgets were placed on the Galaxy Note9 and on the Android 16 emulator, and on no Pixel.

Two documents record what was checked against the Android documentation and against published fingerprinting code: `docs/android-docs-audit.md` and `docs/fingerprint-coverage.md`.

## How values are shown

Every value is one record with the same parts:

- the value, or the reason there is none: unavailable, blocked (with the exact exception text), needs a permission, or needs a newer Android version
- the API, file or command it came from
- the access it needs: no permission, a normal permission granted at install, a runtime permission, special access, Shizuku, or root
- for identifiers, how long the value stays the same
- whether it is an identifier or personal data

Tap a row to see these details. Long-press a row to copy its value. Long sections are split into groups that open when tapped. A row that needs a permission shows a "Grant to reveal" button.

## Battery current

Android says the battery current is in microamperes and positive while charging. Phones differ on both, so the app guesses the unit and the sign, says how it guessed, and lets you set them yourself under Tools, App settings.

## Shizuku and root

Both are optional and off until you choose one under Tools, Elevated access. With either on, an Elevated section shows what an ordinary app cannot read: the full system-wide CPU load, thermal zones, the properties and settings that are hidden from apps, the hardware identifiers, and the list of running processes. Every such value is tagged "via Shizuku" or "via root". Nothing elevated runs while the choice is Off, and the rest of the app works the same without it.

Root commands go through a plain `su` call. The app does not bundle a root library, because the usual one is not published on Maven Central or Google's Maven.

The app declares `moe.shizuku.manager.permission.API_V23`, which comes with the Shizuku library and lets the app ask Shizuku for access when you tap Grant.

## Export

Export writes what the app shows to one JSON, Markdown or HTML file. Identifiers and personal values are replaced by a marker unless you choose the full export, and the list of installed apps is left out unless you ask for it. The file is saved where you choose through the system file picker, or handed to another app through the share sheet. The app itself cannot send it anywhere.

## Network access

The app does not declare the INTERNET permission, so it cannot send anything anywhere. The build checks this: `scripts/check-manifest.sh` fails if the merged release manifest asks for it.

One consequence: Android will not list network interfaces for an app without INTERNET. On emulators from Android 8 to 16 the list comes back empty, so the rows for local IP addresses and interface MAC addresses say so. An app that has INTERNET can read them. The permission is not added to get round this.

## Permissions

Granted at install, without a prompt:

| Permission | Why |
|---|---|
| `QUERY_ALL_PACKAGES` | The app inventory is a feature, and it is how the app tells whether Google Play services is installed. |
| `ACCESS_NETWORK_STATE` | The list of networks with their capabilities, addresses and DNS servers, the data saver state, and the mobile data switches. |
| `READ_BASIC_PHONE_STATE` | Network type, SIM card details and similar values. Android has granted this silently since version 13, so the app shows what it unlocks. |
| `ACCESS_WIFI_STATE` | Wi-Fi state. Without it the Wi-Fi MAC read fails outright and you cannot see the placeholder address an ordinary app is given. |
| `BLUETOOTH` (Android 11 and earlier only) | The Bluetooth adapter name on those versions. |
| `REQUEST_PASSWORD_COMPLEXITY` | How strong the screen lock is (none, low, medium or high), which any app that declares this can ask. |
| `QUERY_ADVANCED_PROTECTION_MODE` | Whether Advanced Protection is switched on (Android 16 and later). |
| `READ_NEARBY_STREAMING_POLICY` | The device policy on streaming apps and notifications to nearby devices. |
| `VIBRATE` | The vibration hardware test. |
| `BLUETOOTH_ADMIN` (Android 11 and earlier only), `CHANGE_WIFI_STATE`, `MODIFY_AUDIO_SETTINGS` | Hardware tests only: starting a Bluetooth scan on older Android, asking for one Wi-Fi scan, and sending the test tone to the earpiece. Nothing uses them outside those tests. |
| `NFC`, `NFC_PREFERRED_PAYMENT_INFO` | NFC state, and the description of the default payment app. |
| `TRANSMIT_IR` | The carrier frequencies of an infrared emitter, where there is one. The app never transmits. |
| `USE_BIOMETRIC`, `USE_FINGERPRINT` | Whether a fingerprint or face is enrolled, which any app that declares these can ask. The app never shows a biometric prompt for this. |
| `com.google.android.gms.permission.AD_ID` | Reading the advertising ID. Without it Android 13 and later return an ID of all zeros. The app declares it to show what any app that declares it can read. The ID is displayed on screen and goes nowhere. |
| `com.google.android.providers.gsf.permission.READ_GSERVICES` | Reading the Google Services Framework ID. |
| `READ_SYNC_SETTINGS`, `READ_SYNC_STATS` | Whether automatic sync is switched on, and which syncs are running now, which say which accounts and services the phone keeps in step. |

Asked for only when you tap "Grant to reveal" in the section that uses it, and never at start:

| Permission | Why |
|---|---|
| `BLUETOOTH_CONNECT` | The Bluetooth adapter name on Android 12 and later. |
| `BLUETOOTH_SCAN` | The Bluetooth scan mode and discovery state. Declared with `neverForLocation`. The app never starts a scan. |
| `RECORD_AUDIO` | The microphone hardware test, which records three seconds from each microphone, plays it back and discards it. Asked for only when you start that test. |
| `READ_PHONE_NUMBERS` | The phone number of each SIM. |
| `POST_NOTIFICATIONS` | Declared so the notification permission state can be granted and compared. The app posts no notifications at present. |
| `READ_PHONE_STATE` | SIM subscriptions, service state, voicemail number and other carrier details. |
| `ACCESS_FINE_LOCATION` | The Wi-Fi network name and access point, Wi-Fi scan results, nearby cell towers, and the satellites in view with the age and accuracy of the last fix. Android treats these as location data. The app never shows or stores your coordinates. |
| `ACCESS_COARSE_LOCATION` | Android 12 and later only show the precise location prompt when approximate location is requested with it. |
| `NEARBY_WIFI_DEVICES` | The list of usable Wi-Fi channels. Declared with `neverForLocation`. |
| `CAMERA` | The camera details Android hides until it is granted. The section reads camera descriptions only and never opens a camera. |
| `ACTIVITY_RECOGNITION` | The step counter and step detector readings. |
| `BODY_SENSORS` (Android 15 and earlier), `android.permission.health.READ_HEART_RATE` (Android 16 and later) | The heart rate sensor reading, on devices that have one. |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO` (`READ_EXTERNAL_STORAGE` on Android 12 and earlier) | How many photos, videos and audio files an app with this permission can see. The app counts them and reads no file. |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Lets you choose "selected photos only", so the app can show what partial access looks like. |
| `ACCESS_MEDIA_LOCATION` | Whether the location stored in your photos is readable. |
| `READ_CONTACTS`, `READ_CALENDAR`, `READ_CALL_LOG`, `READ_SMS` | How many contacts, calendars, call log entries and text messages there are. The app counts them and reads no entry. |

Special access, which you switch on yourself in system settings and which is off until you do:

| Access | Why |
|---|---|
| Display over other apps (`SYSTEM_ALERT_WINDOW`) | The floating overlay that shows CPU frequency, temperature, battery power and refresh rate on top of other apps. Off until you switch it on. |
| Usage access (`PACKAGE_USAGE_STATS`) | How long each app was in the foreground, per-app storage and data use, and unlock counts. The rows that need it have an "Open settings" button. |

Until you grant one, its rows show what is hidden. After you grant it the section reloads, so you can compare before and after. Revoke it again in the system settings for the app.

`FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE` are declared for the live monitors. The service samples load, battery and temperature once a second, runs only while a monitor is on screen, and stops when you leave it or tap Stop in its notification.

`WAKE_LOCK` comes with the home-screen widgets. They are built with Jetpack Glance, which updates through WorkManager, and WorkManager holds a wake lock while it runs. The widgets update when you tap them, when you open the app, and about every 30 minutes. `RECEIVE_BOOT_COMPLETED`, which the same library asks for, is removed in the manifest because the app does nothing at boot.

The app does not declare `HIGH_SAMPLING_RATE_SENSORS`, on purpose. Without it Android limits motion sensors to 200 Hz for apps built for Android 12 or later, and the sensor rows show that limit next to the rate that was asked for.

The Google-tied values are read with plain Binder and ContentResolver calls. The app contains no Google library. On a phone without Google services they show as not present.

## Building

You need JDK 21 and the Android SDK with platform 37.

```
./gradlew assembleDebug
./gradlew testStandardDebugUnitTest lint
./gradlew connectedStandardDebugAndroidTest   # needs a device or emulator
```

There are two builds. The standard one has the applicationId `com.paperpaladin.tattle` and is signed by the author. The F-Droid one has `com.paperpaladin.tattle.fdroid` and is signed by F-Droid; the different applicationId makes it a separate app, so the two never clash on one phone. The standard debug build has the applicationId `com.paperpaladin.tattle.debug` and is signed with the debug key, so it installs next to a release build. `-Ptattle.idSuffix=.alt` builds it under a further applicationId.

Installing the same code under a second applicationId and under a second signing key showed what each identifier is tied to. On the Android 10 and Android 16 emulators, ANDROID_ID changed only with the signing key, the Widevine ID changed only with the applicationId, and the advertising ID and the hardware fingerprint hash did not change at all. The Identifiers section shows these as findings.

The release build is reproducible. `scripts/check-reproducible.sh` builds the unsigned release APK twice, the second time from a copy of the source in another directory, and fails unless the two files are identical.

All dependency versions are pinned in `gradle/libs.versions.toml`, and the Gradle distribution is checked against a SHA-256 in `gradle/wrapper/gradle-wrapper.properties`. Dependencies come from Maven Central and Google's Maven only.

## Licence

GPL-3.0-or-later. See `LICENSE`.
