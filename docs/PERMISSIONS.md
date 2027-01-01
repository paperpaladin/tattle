# Permissions

This is every permission Tattle declares and what it's used for. The app has no internet permission, and `scripts/check-manifest.sh` fails the build if the release manifest ever asks for it.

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
