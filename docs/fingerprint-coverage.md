# Fingerprint coverage

This document lists the identifiers and fingerprinting signals that code inside an ordinary Android app is known to collect, and says where Tattle shows each one. It was written in December 2026 against Tattle at targetSdk 37.

Each row names the signal, the API or file it comes from, the access an ordinary app needs, who collects it, and two statuses:

- **Before**: the status when the audit was made. "covered" means a field already existed. "planned N" means the specification assigns it to tab N, which was not built yet. "missing" means neither.
- **Now**: the Tattle field id after the fingerprint tab was added (ids starting `fp.`), or the reason there is none.

Field ids were checked against the provider sources, not guessed. An id ending in `.*` stands for a group of rows.

Nothing in the fingerprint tab has been run on a device yet. The table says what each field reads, not what a given phone returns.

## Sources

Only sources that were opened and read are cited. Signals are described in my own words. No code or text was copied from any of them.

| Key | Source | Licence | What was read |
|---|---|---|---|
| F | fingerprintjs-android, https://github.com/fingerprintjs/fingerprintjs-android | MIT (the repository's LICENSE file) | Main branch snapshot, December 2026: `README.md`, `fingerprinting_signals/FingerprintingSignals.kt` (every signal with its stability level and the library versions it belongs to), every file in `info_providers/` and `device_id_providers/`, `signal_providers/StabilityLevel.kt`, `docs/stability.md`, and the hashing paragraph of `docs/api_reference.md` |
| T | trustdevice-android, https://github.com/trustdecision/trustdevice-android | MIT (the repository's LICENSE file) | Main branch snapshot, December 2026: `beans/DeviceInfo.kt`, the Kotlin collectors in `core/collectors/`, `core/tools/NetworkUtils.kt`, and the native debugger and hook checks in `src/main/cpp/trustdevice_risk.cpp` (skimmed) |
| A | Android developer documentation: "Best practices for unique identifiers", https://developer.android.com/identity/user-data-ids ; "Privacy changes in Android 10", https://developer.android.com/about/versions/10/privacy/changes ; "Behavior changes: Apps targeting Android 12", https://developer.android.com/about/versions/12/behavior-changes-12 ; and the API reference pages of `RingtoneManager`, `WallpaperManager`, `AccessibilityManager`, `InputMethodManager`, `CameraManager`, `BiometricManager`, `DevicePolicyManager`, `TelephonyManager`, `AccountManager`, `PackageManager`, `KeyguardManager` and `StorageVolume` under https://developer.android.com/reference/ | The pages say their content is under "the licenses described in the Content License". That licence page was not opened. | The pages named |
| R | Reardon et al., "50 Ways to Leak Your Data: An Exploration of Apps' Circumvention of the Android Permissions System", USENIX Security 2019, https://www.usenix.org/conference/usenixsecurity19/presentation/reardon | Open access through USENIX. No reuse licence is stated on the page. | Abstract, and the sections of the paper PDF on MAC addresses, the SD card covert channel and EXIF data |
| Z | Zhang, Beresford and Sheret, "SensorID: Sensor Calibration Fingerprinting for Smartphones", IEEE S&P 2019, https://www.cl.cam.ac.uk/~arb33/papers/ZhangBeresfordSheret-SensorID-Oakland2019.pdf | Author's copy. No reuse licence is stated. | First three pages |
| B | Bojinov, Michalevsky, Nakibly and Boneh, "Mobile Device Identification via Sensor Fingerprinting", https://arxiv.org/abs/1408.1416 | arXiv non-exclusive distribution licence | Abstract |
| D | Das, Borisov and Caesar, "Fingerprinting Smart Devices Through Embedded Acoustic Components", https://arxiv.org/abs/1403.3366 | arXiv listing. The licence was not checked. | Abstract |
| P | Dey et al., "AccelPrint: Imperfections of Accelerometers Make Smartphones Trackable", NDSS 2014, https://www.ndss-symposium.org/ndss2014/programme/accelprint-imperfections-accelerometers-make-smartphones-trackable/ | No licence stated on the page | Abstract |
| K | Kurtz et al., "Fingerprinting Mobile Devices Using Personalized Configurations", PoPETs 2016(1), https://petsymposium.org/popets/2016/popets-2015-0027.php | CC BY-NC-ND 3.0 (stated on the page) | Abstract. The study is about iOS. It is cited for the idea that personal configuration alone identifies a device, not for any Android API. |
| O | Olejnik et al., "The leaking battery: A privacy analysis of the HTML5 Battery Status API", https://eprint.iacr.org/2015/616 | Not checked | Abstract. The study is about a browser API. It is cited for the idea that the capacity of an aged battery identifies a device. |
| S | The Tattle specification and the candidate list in the task for this change | n/a | Signals with no published source that was opened. They are standard platform APIs whose output differs between devices or users. |

### Sources that could not be reached

- https://sensorid.cl.cam.ac.uk/ (the SensorID project page): the connection failed. The paper itself was read from the author's page instead.
- https://doi.org/10.1109/SP.2019.00072 and https://ieeexplore.ieee.org/document/7742342 (IEEE Xplore): both returned an empty response to a plain HTTP client. The second is Wu et al., "Efficient Fingerprinting-Based Android Device Identification With Zero-Permission Identifiers" (IEEE Access, 2016). It is named here from memory only, and nothing in this document relies on it.

No closed-source SDK was examined. Commercial fingerprinting and fraud-scoring SDKs are known to collect more than the two open-source libraries above, but this audit cannot say what.

## How the libraries combine signals

fingerprintjs-android keeps two things apart: a device ID (its README says the GSF ID, the Widevine ID or ANDROID_ID, whichever is available) and a fingerprint, which is a hash over a chosen set of signals. Each signal carries one of three stability levels, STABLE, OPTIMAL and UNIQUE. A fingerprint at one level hashes the signals at that level and at every more stable level. Its default hash is MurmurHash3. trustdevice-android derives a device ID from the SHA-256 of ANDROID_ID, falling back to the GSF ID, the Widevine ID and the vbmeta digest.

Tattle's fingerprint tab does the same with SHA-256 at three levels (`fp.hash.hardware`, `fp.hash.reinstall`, `fp.hash.everything`). The inputs are Field ids, listed in `FingerprintHash.kt` and in the source text of each hash row. The identifiers themselves (ANDROID_ID, Widevine, GSF) are not inputs, because they have their own rows in the identifiers tab and each is already an identifier on its own.

The F column below gives the level fingerprintjs-android assigns: F:S for STABLE, F:O for OPTIMAL, F:U for UNIQUE, F:id for a device ID. "(old)" marks a signal that only earlier versions of that library's fingerprint used.

## Identifiers

| Signal | API or file | Access | Collected by | Before | Now |
|---|---|---|---|---|---|
| ANDROID_ID | `Settings.Secure.ANDROID_ID` | none | F:id, T, A | covered | `id.android_id` |
| GSF ID | `content://com.google.android.gsf.gservices` | normal permission `READ_GSERVICES` | F:id, T | covered | `id.gms.gsf_id` |
| Widevine device unique ID, hashed | `MediaDrm.getPropertyByteArray("deviceUniqueId")` | none | F:id, T, A | covered | `id.mediadrm.widevine.device_unique_id_sha256` |
| Advertising ID | Google Play services identifier service | normal permission `AD_ID` | T, A | covered | `id.gms.advertising_id` |
| vbmeta digest | property `ro.boot.vbmeta.digest` | none | T | covered | `device.prop.ro.boot.vbmeta.digest` |
| IMEI, IMSI, ICCID, serial number | `TelephonyManager`, `Build.getSerial()` | privileged since Android 10 | A, R | covered | `id.telephony.imei`, `id.telephony.imsi`, `id.telephony.iccid`, `id.build.serial` |
| MAC address, Java APIs | `WifiInfo.getMacAddress()`, `NetworkInterface.getHardwareAddress()` | privileged | A, R | covered | `id.mac.wifi_info`, `id.mac.network_interfaces` |
| MAC address, native ioctl | `ioctl(SIOCGIFHWADDR)` on a socket | none at the time of the study | R | missing | none: needs native code, and the project has no NDK build yet. Belongs with the CPU tab's NDK work. |
| MAC addresses of nearby devices from the ARP cache | `/proc/net/arp` | none before Android 10, closed since | R, A | covered | `file.proc.net.arp` |
| Wi-Fi router MAC through UPnP or SSDP | local network requests | `INTERNET` | R | missing | none: Tattle has no INTERNET permission by design |
| An ID left on shared storage for other apps or a later install | a file at the top of shared storage | storage permission, all-files access on Android 11+ | R, S | missing | `fp.instance.shared_storage_file` (the write is attempted and the result shown) |
| Self-generated GUID in private storage | `UUID.randomUUID()` in `Context.getFilesDir()` | none | A | missing | `fp.instance.private_file` |
| Self-generated GUID in the app's folder on shared storage | `Context.getExternalFilesDir()` | none | S | missing | `fp.instance.external_app_file` |
| Keystore key as an install ID | `KeyPairGenerator` with provider `AndroidKeyStore` | none | S | missing | `fp.instance.keystore_key` |
| An ID in a media file that outlives the app | `ContentResolver.insert()` on a `MediaStore` collection | none to write, media permission to read back after reinstall | S | missing | `fp.instance.media_store_file` (described, not attempted, because it would leave a file among the user's own) |
| Install time of the app itself | `PackageInfo.firstInstallTime` | none | S | missing | `fp.app.first_install_time`, `fp.app.last_update_time` |
| Private files path and package name | `Context.getFilesDir()`, `Context.getPackageName()` | none | T | missing | `fp.app.files_dir`, `fp.app.uid` |
| Installer of the app itself | `PackageManager.getInstallSourceInfo()` | none | S | planned 16 | `fp.app.installer` |
| Device name | `Settings.Global.DEVICE_NAME` | none | K (iOS equivalent), S | covered | `device.name` |
| Bluetooth name | `Settings.Secure "bluetooth_name"`, `BluetoothAdapter.getName()` | hidden key, or `BLUETOOTH_CONNECT` | S | covered | `device.bluetooth_name.settings`, `device.bluetooth_name.adapter` |
| User creation time, system install time, boot count | `UserManager.getUserCreationTime()`, `PackageInfo.firstInstallTime` of `android`, `Settings.Global.BOOT_COUNT` | none | S | covered | `id.other.user_creation_time`, `id.other.system_first_install_time`, `id.other.boot_count` |
| Boot time and boot ID | `System.currentTimeMillis() - SystemClock.elapsedRealtime()`, `/proc/sys/kernel/random/boot_id` | none | S | covered | `uptime.boot_time`, `uptime.boot_id` |
| DRM scheme list | `MediaDrm.getSupportedCryptoSchemes()` | none | S | covered | `id.mediadrm.supported_schemes` |
| File system ID of a memory card or USB drive | `StorageVolume.getUuid()` | none | S | planned 6 | `fp.storage.volumes` |

## Hardware

| Signal | API or file | Access | Collected by | Before | Now |
|---|---|---|---|---|---|
| Manufacturer | `Build.MANUFACTURER` | none | F:S, T | covered | `build.manufacturer` |
| Model | `Build.MODEL` | none | F:S, T | covered | `build.model` |
| Brand, hardware, product, display, host | `Build.BRAND`, `HARDWARE`, `PRODUCT`, `DISPLAY`, `HOST` | none | T | covered | `build.brand`, `build.hardware`, `build.product`, `build.display`, `build.host` |
| Total RAM | `ActivityManager.MemoryInfo.totalMem` | none | F:S, T | planned 6 | `fp.memory.total_ram`, `fp.memory.advertised_ram`, `fp.memory.class` |
| Total internal storage | `StatFs.getTotalBytes()` | none | F:S, T | covered | `id.other.total_storage_bytes` |
| Free RAM and free storage | `MemoryInfo.availMem`, `StatFs` | none | T | planned 6 | planned 6: they change by the minute and add nothing stable |
| `/proc/cpuinfo` | file | none | F:S, T | covered | `file.proc.cpuinfo` |
| Primary ABI, ABI list | `Build.SUPPORTED_ABIS` | none | F:S, T | covered | `build.abis` |
| Core count | `Runtime.availableProcessors()` | none | F:S, T | planned 4 | `fp.cpu.cores` |
| Maximum frequency of each core | `/sys/devices/system/cpu/cpu*/cpufreq/cpuinfo_max_freq` | none, where SELinux allows | S | planned 4 | `fp.cpu.max_freqs` |
| Sensor names and vendors | `SensorManager.getSensorList(TYPE_ALL)` | none | F:S, T | planned 11 | `fp.sensors` and one row per sensor |
| Sensor range, resolution and power | `Sensor.getMaximumRange()`, `getResolution()`, `getPower()` | none | S | planned 11 | `fp.sensors` |
| Input device names and vendor IDs | `InputDevice.getName()`, `getVendorId()` | none | F:S | covered in part: `id.other.input_device_descriptors` has the name and descriptor. Vendor ID planned 15. | `fp.input.devices` and one row per device |
| Camera count, facing and orientation | `Camera.getCameraInfo()` in the library, `CameraManager` here | none | F:S | planned 9 | `fp.cameras` and one row per camera |
| Camera sensor size, pixel array, focal lengths, hardware level | `CameraCharacteristics` | none for these keys | S | planned 9 | `fp.cameras` |
| OpenGL ES version | `ActivityManager.getDeviceConfigurationInfo()` in the library | none | F:S | covered: the same version number from `PackageManager.getSystemAvailableFeatures()` | `features.opengles` |
| GL vendor, renderer, version and extensions | `GLES20.glGetString()` in an off-screen EGL context | none | S | planned 5 | `fp.gl.vendor`, `fp.gl.renderer`, `fp.gl.version`, `fp.gl.extensions`, `fp.gl.egl` |
| Battery design capacity | hidden `com.android.internal.os.PowerProfile` by reflection | none | F:O (F:S in old versions), T | covered | `id.other.battery_design_capacity` |
| Battery health | sticky `ACTION_BATTERY_CHANGED`, `EXTRA_HEALTH` | none | F:O, T | planned 7 | `fp.battery.health`, `fp.battery.technology` |
| Battery level, status and temperature | sticky `ACTION_BATTERY_CHANGED` | none | T | planned 7 | planned 7: they change by the minute |
| Present full capacity of an aged battery | charge counter divided by level | none | O (browser study), S | planned 7 | `fp.battery.estimated_capacity`, `fp.battery.cycle_count` |
| Screen resolution | `Display.getRealMetrics()` | none | T | planned 8 | `fp.display.resolution` |
| Screen diagonal in inches | computed from pixels and `xdpi`, `ydpi` | none | T | planned 8 | `fp.display.diagonal`, `fp.display.xdpi_ydpi` |
| Density, refresh rate, display modes | `DisplayMetrics.densityDpi`, `Display.getRefreshRate()`, `getSupportedModes()` | none | S | planned 8 | `fp.display.density_dpi`, `fp.display.refresh_rate`, `fp.display.modes` |
| Codec names and types | `MediaCodecList.getCodecInfos()` | none | F:O | planned 10 | `fp.codecs` (count and hash; the per-codec rows stay with tab 10) |
| Audio output sample rate and buffer size | `AudioManager.getProperty()` | none | S | planned 10 | `fp.audio.output_sample_rate`, `fp.audio.frames_per_buffer` |
| Audio devices with product names, including a connected Bluetooth headset | `AudioManager.getDevices()` | none | S | planned 10 | `fp.audio.devices` and one row per device |
| Factory calibration of gyroscope and magnetometer | analysis of raw sensor output | none | Z | planned 11 | planned 11: needs a second of sampling and the paper's analysis. The specification asks for it as a cited note in the exposure tab. |
| Accelerometer imperfections | analysis of accelerometer output, with vibration as stimulus in P | none | P, B | missing | none: needs controlled sampling and signal analysis. Not implemented. |
| Speaker and microphone frequency response | play a sound and record it | runtime permission `RECORD_AUDIO` | B, D | missing | none: it would play and record audio. Not implemented. |

## OS and software

| Signal | API or file | Access | Collected by | Before | Now |
|---|---|---|---|---|---|
| Android version | `Build.VERSION.RELEASE` | none | F:O, T | covered | `build.version.release` |
| SDK level | `Build.VERSION.SDK_INT` | none | F:O, T | covered | `build.version.sdk` |
| Build fingerprint | `Build.FINGERPRINT` | none | F:O (old), T | covered | `build.fingerprint` |
| Kernel version | `System.getProperty("os.version")` | none | F:O, T | covered | `kernel.os_version` |
| Other kernel values that survive a reinstall | `Os.uname()`, `/proc/version` | none | S | covered | `kernel.uname.*`, `file.proc.version` |
| Storage encryption status | `DevicePolicyManager.getStorageEncryptionStatus()` | none | F:O | planned 6 | `fp.security.encryption_status` |
| Security providers | `Security.getProviders()` | none | F:O | covered | `security.providers`, `security.provider.*` |
| System app list | `PackageManager.getInstalledApplications()`, system flag or path | none, filtered without `QUERY_ALL_PACKAGES` for targetSdk 30+ | F:O, T | planned 16 | `fp.apps.system` (count and hash) |
| User app list | the same call | the same | F:U, T | covered as one hash over all packages (`id.other.installed_packages`). The split and the per-app rows are planned 16. | `fp.apps.user` (count and hash) |
| Locales built into the system image | `AssetManager.getLocales()` | none | F:O | missing | `fp.locale.available` (count and hash; several hundred entries, so no row each) |
| System font list | `SystemFonts.getAvailableFonts()` (API 29), `/system/fonts` | none | S | planned 13. The directory listing is covered: `file.system.fonts`. | `fp.fonts` and one row per font file |
| User agent | `WebSettings.getDefaultUserAgent()`, `System.getProperty("http.agent")` | none | S | covered | `webview.user_agent`, `runtime.property.http.agent` |
| Text-to-speech engines and the default | `queryIntentServices(TTS_SERVICE)`, `Settings.Secure.TTS_DEFAULT_SYNTH` | package visibility | S | planned 13 | `fp.tts.engines`, `fp.tts.default` |
| Account types offered by installed apps | `AccountManager.getAuthenticatorTypes()` | none, subject to package visibility for targetSdk 34+ | S | planned 13 | `fp.accounts.authenticator_types`, `fp.accounts.visible` |
| HarmonyOS check | `com.huawei.system.BuildEx.getOsBrand()` by reflection | none | T | missing | `fp.env.harmony_os` |

## Settings

Reading a public `Settings` constant needs no permission. Each row below is one key.

| Signal | API or file | Access | Collected by | Before | Now |
|---|---|---|---|---|---|
| ADB enabled | `Settings.Global.ADB_ENABLED` | none | F:O, T | planned 13 | `fp.settings.global.adb_enabled` |
| Developer options enabled | `Settings.Global.DEVELOPMENT_SETTINGS_ENABLED` | none | F:O, T | planned 13 | `fp.settings.global.development_settings_enabled` |
| HTTP proxy | `Settings.Global.HTTP_PROXY` | none | F:U, T | missing | `fp.settings.global.http_proxy` |
| Transition animation scale | `Settings.Global.TRANSITION_ANIMATION_SCALE` | none | F:O | planned 13 | `fp.settings.global.transition_animation_scale` |
| Window animation scale | `Settings.Global.WINDOW_ANIMATION_SCALE` | none | F:O | planned 13 | `fp.settings.global.window_animation_scale` |
| Animator duration scale | `Settings.Global.ANIMATOR_DURATION_SCALE` | none | S | planned 13 | `fp.settings.global.animator_duration_scale` |
| Data roaming | `Settings.Global.DATA_ROAMING` | none | F:U, T | planned 13 | `fp.settings.global.data_roaming` |
| Accessibility enabled | `Settings.Secure.ACCESSIBILITY_ENABLED` | none | F:O, T | planned 14 | `fp.settings.secure.accessibility_enabled` |
| Touch exploration enabled | `Settings.Secure.TOUCH_EXPLORATION_ENABLED` | none | F:O, T | planned 14 | `fp.settings.secure.touch_exploration_enabled` |
| Default input method | `Settings.Secure.DEFAULT_INPUT_METHOD` | none | F:O, T | planned 15 | `fp.ime.default` |
| RTT calling mode | `Settings.Secure.RTT_CALLING_MODE` (API 28) | none | F:O (old) | missing | `fp.settings.secure.rtt_calling_mode` |
| Mock locations allowed | `Settings.Secure.ALLOW_MOCK_LOCATION` (deprecated in API 23) | none | T | missing | `fp.settings.secure.mock_location` |
| Install from unknown sources | `Settings.Secure.INSTALL_NON_MARKET_APPS` (deprecated in API 26), `PackageManager.canRequestPackageInstalls()` | none for the setting. The method needs `REQUEST_INSTALL_PACKAGES` declared. | S | missing | `fp.settings.secure.install_non_market_apps`, `fp.settings.can_install_packages` |
| Alarm sound | `Settings.System.ALARM_ALERT` | none | F:O | planned 13 | `fp.ringtone.default.alarm.uri` (the same setting, read through `RingtoneManager`) |
| Date format | `Settings.System.DATE_FORMAT` (deprecated in API 31) | none | F:O | missing | `fp.settings.system.date_format` |
| End button behaviour | `Settings.System.END_BUTTON_BEHAVIOR` | none | F:O | missing | `fp.settings.system.end_button_behavior` |
| Font scale | `Settings.System.FONT_SCALE`, `Configuration.fontScale` | none | F:O | planned 13 | `fp.settings.system.font_scale`, `fp.settings.font_scale` |
| Screen-off timeout | `Settings.System.SCREEN_OFF_TIMEOUT` | none | F:O, T | planned 8 | `fp.settings.system.screen_off_timeout` |
| Screen brightness | `Settings.System.SCREEN_BRIGHTNESS`, `SCREEN_BRIGHTNESS_MODE` | none | T | planned 8 | `fp.settings.system.screen_brightness`, `fp.settings.system.screen_brightness_mode` |
| Auto replace and auto punctuate | `Settings.System.TEXT_AUTO_REPLACE`, `TEXT_AUTO_PUNCTUATE` | none | F:O (old) | missing | `fp.settings.system.auto_replace`, `fp.settings.system.auto_punctuate` |
| Auto capitalise, show password | `Settings.System.TEXT_AUTO_CAPS`, `TEXT_SHOW_PASSWORD` | none | S | planned 13 | `fp.settings.system.auto_caps`, `fp.settings.system.show_password` |
| 12 or 24 hour clock | `Settings.System.TIME_12_24`, `DateFormat.is24HourFormat()` | none | F:O | planned 13 | `fp.settings.system.time_12_24`, `fp.time.hour_format` |
| Airplane mode, automatic time and zone, stay awake, provisioned, Bluetooth and Wi-Fi on, USB storage, debug app, wait for debugger, finish activities | `Settings.Global.*` | none | S | planned 13 | `fp.settings.global.*` |
| Enabled accessibility services and input methods as stored, selected keyboard subtype, colour inversion, location mode, first-use hints | `Settings.Secure.*` | none | S | planned 13 and 14 | `fp.settings.secure.*` |
| Auto-rotate, haptic feedback, touch sounds, dial pad tones, vibrate settings | `Settings.System.*` | none | S | planned 13 | `fp.settings.system.*` |
| Wireless ADB, private DNS mode and host | hidden keys `adb_wifi_enabled`, `private_dns_mode`, `private_dns_specifier` | expected to be refused for targetSdk 31+ | S | planned 13 (attempt) | `fp.settings.global.adb_wifi_enabled`, `fp.settings.global.private_dns_mode`, `fp.settings.global.private_dns_specifier` |
| Dark theme, bold text | `UiModeManager.getNightMode()`, `Configuration.fontWeightAdjustment` (API 31) | none | S | planned 8 | `fp.settings.night_mode`, `fp.settings.font_weight_adjustment` |

## Personal configuration

| Signal | API or file | Access | Collected by | Before | Now |
|---|---|---|---|---|---|
| First ringtone in the system list | `RingtoneManager.getRingtoneUri(0)` | none | F:O | missing | the rows under `fp.ringtone.list` |
| Default ringtone, notification and alarm sound, with titles | `RingtoneManager.getActualDefaultRingtoneUri()`, `Ringtone.getTitle()` | none | S | planned 13 | `fp.ringtone.default.ringtone.uri` and `.title`, and the same for `notification` and `alarm` |
| Full list of sounds | `RingtoneManager.getCursor()` | none for built-in sounds | S | missing | `fp.ringtone.list` and one row per sound |
| Language and country | `Locale.getDefault()`, `Configuration.locale` | none | F:O, T | planned 13 | `fp.locale.default`, `fp.locale.currency` |
| Every language the user added | `LocaleList.getDefault()` | none | K (iOS equivalent), S | planned 13 | `fp.locale.list` |
| Time zone | `TimeZone.getDefault()` | none | F:O, T | planned 13 | `fp.time.zone`, `fp.time.zone_name` |
| Keyboards and the languages they are set up for | `InputMethodManager.getInputMethodList()`, `getEnabledInputMethodList()`, `getEnabledInputMethodSubtypeList()` | none, subject to package visibility | K (iOS equivalent), S | planned 15 | `fp.ime.enabled`, `fp.ime.subtype_locales`, `fp.ime.installed` and one row per keyboard |
| Enabled and installed accessibility services | `AccessibilityManager.getEnabledAccessibilityServiceList()`, `getInstalledAccessibilityServiceList()` | none | S | planned 14 | `fp.accessibility.enabled`, `fp.accessibility.enabled_services`, `fp.accessibility.installed_services` |
| Wallpaper colours | `WallpaperManager.getWallpaperColors()` (API 27) | none | S | planned 13 | `fp.wallpaper.colours.system`, `fp.wallpaper.colours.lock` |
| Wallpaper change counter, live wallpaper, Material You palette | `WallpaperManager.getWallpaperId()`, `getWallpaperInfo()`, `android.R.color.system_accent1_500` and related (API 31) | none. The live wallpaper needs package visibility. | S | missing | `fp.wallpaper.id.system`, `fp.wallpaper.id.lock`, `fp.wallpaper.live`, `fp.wallpaper.dynamic_colours` |
| Screen lock set | `KeyguardManager.isKeyguardSecure()`, `isDeviceSecure()` | none | F:O | planned 14 | `fp.security.device_secure` |
| Fingerprint sensor present and enrolled | `FingerprintManager` through the support library | normal permission `USE_FINGERPRINT` | F:O | missing: the specification only plans `BiometricManager` | `fp.security.fingerprint` (by reflection, because the class is gone from the API 37 SDK) |
| Biometric and credential enrolment | `BiometricManager.canAuthenticate(int)` (API 30) | normal permission `USE_BIOMETRIC` | S | planned 14 | `fp.security.biometric.strong`, `fp.security.biometric.weak`, `fp.security.biometric.credential` |
| SIM and network operator, country | `TelephonyManager.getSimOperator()` and related | none | S | planned 12 | `fp.telephony.*` |
| SIM country and network code from the configuration | `Configuration.mcc`, `Configuration.mnc` | none | S | planned 8 | `fp.locale.mcc_mnc` |
| Local IP addresses | `NetworkInterface.getInetAddresses()` | none | S | planned 12 | `fp.net.addresses` |
| VPN in use | `ConnectivityManager.getNetworkInfo()` | normal permission `ACCESS_NETWORK_STATE` | T | planned 12 | planned 12. Until then an interface named `tun` or `ppp` in `fp.net.addresses` is the hint. |
| Location from photo EXIF data | reading image files | media permission. `ACCESS_MEDIA_LOCATION` since Android 10. | R | planned 6 (as a note) | planned 6 |

## Environment checks

Fraud-scoring code also inspects the process and the device for signs of tampering. These are not identifiers, but they are collected alongside them.

| Signal | API or file | Access | Collected by | Before | Now |
|---|---|---|---|---|---|
| Root | `su` paths and related | none | T | covered | `root.summary`, `root.su` |
| Magisk | files, mounts, package | none | T | covered | `root.magisk_files`, `root.magisk_mounts`, `root.magisk_package` |
| Emulator, by Build values | `Build.*`, properties | none | T | covered | `device.emulator_signals` |
| Emulator, by files | `File.exists()` on emulator device nodes | none | T | missing | `fp.env.emulator_files` (a short list of stock emulator paths, not the library's list) |
| Debugger | `Debug.isDebuggerConnected()`, `TracerPid` in `/proc/self/status` | none | T | missing. The raw file is covered: `file.proc.self.status`. | `fp.env.debugger` |
| Xposed and other hooking frameworks | `Class.forName()`, `/proc/self/maps` | none | T | missing | `fp.env.hook_signals` |
| Build fingerprint that lacks the brand | compares `Build.FINGERPRINT` with `Build.BRAND` | none | T | covered: both inputs are shown | `build.fingerprint`, `build.brand` |

## Counts

The tables have 121 rows. When the audit was made 34 were covered (two of them only in part: the input devices and the user app list), 60 were planned for a later tab and 27 were missing.

After this change 112 rows have a field. Of the nine that do not:

- five stay planned for their own tab: free RAM and storage, battery level and temperature, sensor calibration fingerprinting, VPN state, EXIF location;
- four are not implemented, with the reason in the table: the native ioctl MAC read, the router MAC over the network, accelerometer imperfection analysis, and the speaker and microphone response.

## Notes on API levels and targetSdk

These were checked against the SDK's `api-versions.xml` for platform 37.2 and the reference pages listed under source A.

- `android.hardware.fingerprint.FingerprintManager` is marked removed in API 37.0 in `api-versions.xml` and is not in the 37.2 `android.jar`. Whether the class still exists at run time on an Android 37 device was not checked. The read is made by reflection and shows whatever happens.
- `BiometricManager.canAuthenticate(int)` is API 30 and needs `USE_BIOMETRIC`, a normal permission. The manifest now declares it, together with `USE_FINGERPRINT`.
- `SystemFonts` is API 29. `WallpaperManager.getWallpaperColors()` is API 27 and `getWallpaperId()` API 24. The reference states no permission for either.
- `WallpaperManager.getWallpaperInfo()` returns null on Android 14 and later unless the live wallpaper's package is visible to the caller. Tattle holds `QUERY_ALL_PACKAGES`, so it should be.
- `CameraManager.getCameraCharacteristics()`: from API 29 some keys need the `CAMERA` permission. The keys read here are not expected to be among them. `getKeysNeedingPermission()` on a device is the way to confirm.
- `InputMethodManager` lists and the text-to-speech service query follow package visibility for targetSdk 30 and later.
- `PackageManager.canRequestPackageInstalls()` is API 26. The reference says an app must declare `REQUEST_INSTALL_PACKAGES` to use it. Tattle does not, so the row is expected to show the refusal.
- `AccountManager.getAuthenticatorTypes()` needs no permission. For targetSdk 34 and later the reference says the result follows package visibility.
- The `TelephonyManager` getters used here list no permission in the reference, only telephony features.
- Hidden `Settings` keys: the expectation that the settings provider refuses them for targetSdk 31 and later is not stated in the reference. The existing `device.bluetooth_name.settings` row relies on the same behaviour.
- `ActivityManager.MemoryInfo.advertisedMem` and `BatteryManager.EXTRA_CYCLE_COUNT` are API 34.
- The battery manufacturing date, first-use date and state of health that the specification lists for API 34 are not public constants in `api-versions.xml`. They are left to the battery tab.
- Android 12 limits the sampling rate of motion sensors (source A, "Motion sensors are rate-limited"). That affects the sensor calibration attack and is left to the sensors tab.
