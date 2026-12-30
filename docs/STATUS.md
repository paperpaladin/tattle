# Status and handoff

Written 20 December 2026. This file says what is built, how each part was checked, what was never checked, and what is left. It is meant for whoever picks the work up next.

## Where things are

- Repository: `/home/x/tattle`. All work is on branch `worktree-m0`, checked out as a worktree at `.claude/worktrees/m0`. `main` holds only the first two commits. Nothing is pushed and there is no remote.
- The specification is `/home/x/android-device-info-prompt.md`. Its fourteen milestones (0 to 13) are all built.
- Android SDK: `/home/x/Android/Sdk` (platform 37.2, build-tools 37.0.0, NDK 29.0.14206865, CMake 3.31.6, emulator images for API 26, 29, 31, 33, 36, 37.0 and 37.2).

## How to check the build

```
export ANDROID_HOME=/home/x/Android/Sdk
./gradlew testDebugUnitTest lint processReleaseManifest   # unit tests, lint, merged manifest
sh scripts/check-manifest.sh                               # fails if INTERNET is declared
sh scripts/emulator-matrix.sh 26 29 31 33 36               # boots each emulator, about 20 minutes
sh scripts/check-reproducible.sh                           # two release builds, compared byte for byte
sh scripts/device-check.sh                                 # the smoke test on a phone attached over adb
```

The matrix script launches the app on each level and fails on a crash at start. It then runs the instrumented smoke test, which fails on a duplicate field id, a blank value, or a section that failed to load, and it requires the number of fields captured from the log to equal the number the test counted. It also compares four values with `adb shell getprop`.

Two things about the emulators on this machine:

- Use `-gpu swangle_indirect` (the script's default). `swiftshader_indirect` crashes the emulator here.
- The API 37.0 and 37.2 images do not boot here. 37.0's system server fails on an invalid feature flag. 37.2's display service aborts on a graphics assertion under every graphics setting tried. So nothing has been run on Android 17, the version the app targets.

## What was checked, and how

On emulators for Android 8, 10, 12, 13 and 16:

- Every section loads, with no crash at start, on all five.
- Fingerprint lab: on Android 16 all three hashes were identical after an uninstall and reinstall and after a reboot. Finding this out took several corrections to values that had been wrongly marked stable (boot count, MediaStore generation and version, the exact byte count of total RAM).
- Per-app identifiers: the same code was installed under a second application ID and under a second signing key, on Android 10 and 16. ANDROID_ID changed only with the signing key. The Widevine ID changed only with the application ID. The advertising ID and the hardware hash did not change.
- Driven on screen on Android 16: Grant to reveal, the live monitors and their service starting and stopping, the floating overlay over the launcher, export in all three formats with the files pulled and inspected, dark mode with the black option, the display colour hardware test, the vibration test opening, and the root route failing readably where `su` refuses apps.
- Shizuku: with Shizuku 13.6.0 installed on the Android 16 emulator and started over adb, the app was granted access and read the IMEI, IMSI, SIM serial, phone number, system-wide CPU load and the process list.
- The release build is reproducible from two different directories.

## What was checked on a physical phone

One phone, on 20 December 2026: a Samsung Galaxy Note9 (SM-N960W, Snapdragon 845, Android 10, security patch June 2022, locked bootloader, no SIM), over adb. Nothing on the phone was read except through the app.

- The smoke test passes: 15,341 fields, none blank, no duplicate id, no failed section, and the four sampled values match `getprop`. The Android 10 emulator gives 8,190 fields.
- Widevine reports L1. Key attestation parses a four-certificate chain: TEE, verified boot state Verified, device locked, and a root key that matches Google's RSA root. There is no StrongBox, which is right for this phone.
- 41 sensors, 17 with a live reading in the 400 ms window. Three cameras, the back one at LEVEL_3. Adreno 630 through OpenGL ES and Vulkan. Both CPU clusters with their frequency tables, governors and cache sizes. 68 thermal zones, readable by an ordinary app. The GPU clock and busy percentage under `/sys/class/kgsl`.
- Battery current: this phone reports milliamperes, not the documented microamperes. The guess picked milliamperes. The App settings screen was driven: setting the unit and the sign by hand changed the rows, and the choice survived a restart.
- Fingerprint lab: all three hashes were identical across several uninstalls and reinstalls, once the estimated battery capacity was taken out (see below). The phone was not rebooted.
- Driven on screen: the live monitors and their service starting and stopping, the floating overlay over the launcher and dragged, Grant to reveal with the CAMERA permission, and export in all three formats at the default redaction, with the files pulled from the app's cache and inspected.
- Hardware tests: 19 of 28 were opened and showed what they should. The accelerometer and gyroscope tests passed by themselves. The proximity, light, compass and charging tests showed live readings. Nobody judged pass or fail on the display, touch, button, vibration and torch tests. The speaker, earpiece, microphone, camera, GNSS, biometric, NFC, Bluetooth scan and Wi-Fi scan tests were not opened.
- Both widgets were placed on the phone's launcher (One UI, Android 10) by its owner, and on the Android 16 emulator's launcher from its widget picker, in light and dark. They were then redrawn to Material 3: one rounded container, the wallpaper colours from Android 12, the app's baseline palette before it, a 32 sp headline with a bar on the small widget, tonal tiles or a list on the configurable one, by the size the launcher gives.
- Placing them found two faults, both fixed. A tap did not refresh a widget drawn in the last 45 seconds or so, and a saved choice of values did not show until a later tap: Glance keeps the composition alive and only redraws what reads the widget's state. On the emulator the battery was set to 73 % and then 55 %, and each tap now shows it. The small widget's last bar was missing, because Glance keeps only the first ten children of a container.
- On the phone the bars' filled part reads about 6 % short, because that launcher reports a narrower widget than it gives. From Android 12 the reported size is the real one.

What the phone showed that the emulators could not, each fixed:

- No CPU feature had ever shown as detected, on any device. The library keeps each flag in a signed one-bit field, which reads as -1, and the app accepted only 1.
- The four Vulkan driver rows failed everywhere, because they were read under the wrong key.
- The wakelock row threw when no wakelock had been taken.
- One-shot sensors (four on this phone) refused a listener with no reason given. The row now says why.
- A hardware attestation root is named by serial number alone, and showed as a bare OID.
- CompanionDeviceManager refuses an app that does not declare the companion feature, on a phone that has it.
- This phone hides 74 camera keys until CAMERA is granted, where the emulator hides none, and it returns that list only before the grant. The app now keeps the list for the rest of the session. An app started with CAMERA already granted cannot tell which rows were gated.
- The estimated battery capacity drifts between readings on a real battery, so it changed the third lab hash. It is no longer a lab input.

Things seen and left alone:

- The first smoke test run was killed from outside. The Play Store updated the WebView package at that moment, and Android kills every process that has WebView loaded. `scripts/device-check.sh` prints the kill reason when this happens.
- The hottest thermal zone is always `lmh-dcvs-01` at 75.0 °C. It looks like a fixed limit, not a temperature.
- A value the system returns as null shows as "Unavailable: null", for example the SIM rows with no SIM.
- `MediaDrm.getMaxSecurityLevel()` shows as 6. It is a constant to pass to `openSession`, not the phone's level, as the code comment says. The label could say so.

## The home pages

The flat list of every tool and section was replaced by four pages behind a bottom bar: a dashboard, Device, Privacy and Tools. `model/Menu.kt` files each section under a subject area, and a section it does not know goes on the Tools page, so a new one is never lost. The dashboard (`ui/Dashboard.kt`) uses the monitor's `Sampler` directly, once a second while the page is on screen, with no service and no notification.

Checked on the Android 16 emulator in light and dark, and the dashboard and the pages on the Android 10 emulator: all four pages, a section opened from a card, the search, a tool, and Back through each. The phone was not attached. The emulator reports 1 and 2 kHz as its core clocks, which the dashboard takes as no reading, so the CPU graph and the per-core cells have not been seen with real values.

Inside a long section the groups are cards headed by names from `groupTitle` in `model/Menu.kt`, such as "Vulkan · dev0" for `gpu.vk.dev0`. A prefix it does not know is shown as it is, with underscores as spaces.

On 2026-12-22 the bottom bar gave way to six tabs under the title: Dashboard, Hardware, System, Network, Privacy and Tools. The choice came from mock-ups kept outside the repository in `/home/x/tattle-ui-mocks`. The phone's name card moved from the dashboard to the System tab. Without wallpaper colours (before Android 12) the app now uses a palette built on the icon's green.

The Hardware tab opens with a drawing of a phone whose six labels open their sections (`ui/Diagram.kt`). It cannot be a picture of each model: no phone tells an app where its parts are. So the outline takes the screen's proportions, the dot sits where the system reports the camera cut-out, the figures beside the labels are read from the phone, and the chip and battery are drawn where there is room, which a line under the drawing says. A tablet or an opened fold is drawn as an upright phone. Seen on the Android 16 emulator in portrait and landscape; not on a real phone, and not on a screen with no cut-out or with two.

On 2026-12-29 the drawing took the cut-out's real shape and size (a notch hangs from the top edge) and, from Android 12, the screen's real corner radius; seen with the emulator's hole, corner and tall cut-out overlays. Eleven section pages also open with a small drawing of what the phone reports, each drawn only when the data is there:

- CPU (`ui/CpuDiagram.kt`): a box per core cluster, a square per core, filled when online, and the cluster's top speed. A top speed under 10 MHz counts as not reported, so the emulator (2 kHz) shows nothing.
- Cameras (`ui/CameraDiagram.kt`): each physical lens's horizontal field of view as a fan, from focal length and sensor size.
- Display, Memory, Battery, Network, Media codecs and Sensors (`ui/SectionDiagrams.kt`): refresh rates and HDR types; RAM, swap and storage bars; design against estimated capacity, hidden when PowerProfile gives its 1000 mAh placeholder; Wi-Fi bands; hardware, software or no codec for H.264, HEVC, VP9 and AV1; and eleven common sensors.
- GPU, Audio and Bluetooth/NFC/GNSS/USB (also `ui/SectionDiagrams.kt`): OpenGL ES 2.0 to 3.2 and Vulkan 1.0 to 1.4; speaker, earpiece, microphone, low latency, pro audio, MIDI and spatial audio; and ten radios from the feature list. These say what the hardware declares, not what is switched on.

A diagram is the first list item, and an empty first item is never fully placed by the LazyColumn, so its read never starts. Each one is wrapped in a box at least 1 dp high for that reason. Seen on the Android 16 emulator; the CPU, camera and battery drawings only with sample data, because the emulator reports no real speeds, one lens and the placeholder capacity. None has been seen on a real phone.

## Random-input runs

`adb shell monkey` was run against the app on the Android 8 and Android 16 emulators: 20,000 events on the first and 16,000 on the second, with rotations, and no crash on either. The Android 16 run showed that every rotation read all the sections again, 35 times in the part of the log that was kept. The activity now handles rotation, theme and size changes itself, and a rotation or a switch between light and dark was then seen to leave the load count at one and the open section open.

Reading the new home code found five more faults, all fixed and each then seen working on the Android 16 emulator: a search inside a section searched every section; a card tapped with the search open and empty left Back needing two presses; the back arrow left a section's search text behind; the dashboard's charging state was read once and went stale; and the dashboard's reading loop had nothing to catch a failure.

A second pass on 2026-12-22 looked at a small screen with the font at 150 % and 200 %, at the app being killed in the background and opened again, and at a refresh pressed during the first load. It found and fixed four more faults: the first bar label ("Dashboard", now "Home") broke in the middle of the word; a thermal zone the system refuses was tried again every second, each try adding a denial to the system log; the export screen could be reached while the sections were still loading after a restore, and would then write a partial report; and a first load cancelled by a refresh could go on adding sections. After a background kill the app comes back to the section or tool that was open.

Two things looked like faults and were not. The count on "Device and build" changes between launches because Android's own running system properties come and go. A battery power of thousands of watts came from the random-input run changing the app's battery unit setting.

## Third bug-hunt pass

On 2026-12-27 the whole codebase was read again for bugs: the native code and elevated access, the 183 providers, and the interface, monitor, widget, export, overlay and hardware-test code. Fifteen faults were fixed, in thirteen commits:

- The Vulkan report and the CPU features read each wrote into one shared native buffer with no lock. A refresh during a slow GPU read could run two at once and free the same memory twice, which GrapheneOS's hardened allocator turns into a crash.
- Sharing or copying a large section crashed the app. Text passed to another app is refused past about 1 MB, and the Apps section on the Note9 is about 1.7 MB. Share now sends a large section as a file, Copy declines with a message, and a copied section is marked sensitive when any row in it is. Seen on the Android 16 emulator: Share offered a 483 KB file and Copy showed the message.
- One provider stuck in a system call held back every later section, so loading, and with it Export, never finished. Each section now has a minute.
- Every installed app whose package starts with com. shared one group of 2,196 rows; each app is now its own group.
- Attached USB devices, dynamic sensors and the battery cycle counts were tagged as permanent hardware, so plugging something in or charging changed the hardware fingerprint.
- The microphone test left the microphone open when Android refused the route.
- The Android 11 phone-state listener could stay registered after its thread ended, and the camera callback thread was not stopped when an unregister failed.
- Under root or Shizuku: the thermal list stopped at the first sensor with no reading; a command's own permission refusal was reported as su refusing; a timed-out command left its reader threads; and a late callback from a dropped Shizuku connection could replace the live one, while any error, not only a lost connection, restarted the service.

Looked at and left as they are: the yellow verified-boot line in "Root and modification signals" is deliberate neutral wording with a test of its own; a core taken offline under heat still changes the hardware hash, which would need the hash to treat a missing hardware value as empty. Not checked on a real phone, and the Android 11 listener path has no emulator here.

## Fourth bug-hunt pass: other makers and versions

Also on 2026-12-27, the providers the third pass only skimmed, the hardware tests and the live monitor were read for code that assumes one kind of phone. Fixed, each in its own commit:

- Android 8 reports an unsupported battery property as 0, not Int.MIN_VALUE, so the battery rows, live monitor, widget and charging test showed 0 mA. One shared check, BatteryLogic.intProperty, now covers them.
- Thermal zones in tenths of a degree (some MediaTek and Samsung battery zones) read ten times too hot; 150 to 999 is now read as tenths.
- Another maker's GPU files, and Qualcomm's /sys/devices/soc0 files, were shown as blocked and needing root on phones that do not have them, which includes every Pixel. A missing file is now "not present".
- Absent system services, such as TV inputs on every phone, were shown as blocked.
- With Bluetooth off, the controller answers no to every capability, which read as missing hardware and lowered the inferred Bluetooth version. The rows now say Bluetooth is off.
- Dual-SIM phones before Android 11 had only the first slot probed.
- With no SIM, carrier settings showed Android's generic defaults as the carrier's.
- The next clock change and time-zone offsets used Arabic-Indic or other local digits on such languages.
- The currency rows failed for regions with no country code, such as es-419.
- The Wi-Fi and Bluetooth scan tests now say when location is off, since Android then withholds results; common on GrapheneOS.
- Smaller: the fingerprint Cancel button showed nothing; one unreadable camera blanked the fingerprint camera list; two Dolby Vision profile numbers; emulators described as running the vendor driver.

Fifth pass, the same day: the audio, codec, camera, attestation, system and elevated code, and the interface checked on screen on Android 12 at 200 % font, in Arabic, and at 300 dp and tablet widths.

- On every Pixel and other phone that exposes a logical camera, the Camera tab crashed: two rows shared one id, and the list uses ids as keys. Fixed, and a section now renames any repeated id when it loads (logged under TattleSmokeProblem, so the emulator matrix still reports it).
- On Android 12 without a translation service (most phones that are not Pixels, GrapheneOS too), the translation capabilities call waited a minute, holding up the Settings section. The emulator matrix found it through the new section limit; it now gives up after 3 s.
- Under root or Shizuku the GPU read failed on every phone without a Mali GPU, because the unmatched shell loop set the exit status.
- A root identity read whose answer does not look like the identifier asked for (an OEM may renumber the service) is withheld instead of being shown under the wrong name.
- The app followed the phone's right-to-left setting although its text is English, so on Arabic, Hebrew and Persian phones paragraphs were mirrored and full stops moved. The direction now follows the strings' own language (text_language).
- The phone diagram cut off its bottom labels at large font sizes, broke words on narrow screens, and pointed its lines at the wrong labels when mirrored. It now grows with its labels and leaves the drawing out when there is no room.
- Smaller: DTS:X listed twice; codec "largest size" was not a size the codec supports; torch strength asked of flashes with no strength control; processes marked + missing from the root CPU list; a failed plain command's error text shown as its answer.

Checked and left: the reviewers' claims about the surround-sound and playback-device API levels were wrong (api-versions.xml agrees with the code); numbers formatted by getString follow the phone's digits, as Android does everywhere.

Sixth pass, 2026-12-27: network, Wi-Fi, Bluetooth, NFC, CPU, memory, display, sensors and the C code, read for phones other than the ones tested.

- A missing Wi-Fi Aware or RTT service (budget, Unisoc, Go and Huawei phones), Wi-Fi details asked of a mobile-data network, and NFC that cannot act as a card were shown as Blocked, as if refused. A read can now throw Absent, which shows as Unavailable.
- Wi-Fi IPv4 address, gateway, DNS and lease read 0.0.0.0 on IPv6-only networks and when disconnected; Android's stand-in MAC 02:00:00:00:00:00 was shown as the device's address; -127 dBm and a 0 kbit/s estimate were shown as readings.
- On 3.x kernels (older MediaTek and Snapdragon 4xx phones) cpu0 vanished: the "Processor : AArch64 ..." model line was taken for its number. A core taken offline showed as an extra cluster. Cores are now listed from "present", not "possible", which some kernels pad.
- Japan's 4.9 GHz channels came out negative; Android 8 gave the wrong reason for a hidden Wi-Fi name; UWB and ranging permissions read "denied" on versions without them; the saved-network wording was wrong on Android 8 and 9.
- No memory-safety fault was found in the C code.

Checked and left: Debug.getRss() really is API 35. Wi-Fi support flags with Wi-Fi off since boot may read false on Android 12 and earlier (unconfirmed, needs a phone). The Vulkan driver runs in the app's process, so a crashing vendor driver takes the app with it; a separate process would fix it.

Seventh pass, 2026-12-28: the interface, widgets, live monitor, hardware tests, app inventory and root rows, plus rotation, landscape with three-button navigation, dark mode and screen resizing on the Android 13 emulator.

- The microphone test played its partial recording out loud when the screen was left mid-recording.
- The live monitor kept sampling in the background with its notification hidden (Android 13+ without the notification permission, or notifications off). It now stops in the background unless the notification can be seen; the fallback sampler and task list run only while shown.
- Copy and Share inside a searched section sent every row of the section, not only those shown.
- Every built-in app counted as "sideloaded or unknown" (251 on a stock emulator).
- App ops a release does not know (use_full_screen_intent before 14, and others) read Blocked; a missing dumpsys service read as a 36-byte dump; root thermal zones in tenths read ten times too hot.
- The USB OTG test on devices without USB host, and the charging test without a current reading, could never pass; they now offer Skip only.
- Granting a permission from the exposure view threw the user back to the home tabs; unsaved widget choices were lost on recreation; the phone diagram kept the folded screen's shape after unfolding and read binder services on the main thread; the title bar ignored a side navigation bar or cut-out in landscape.
- Screen readers: the three switch rows had no name, and the widget's one description hid its values.
- Six view-configuration getters added in Android 16 QPR2 (36.1) were gated at 36, so plain 36.0, including GrapheneOS builds not yet on QPR2, showed a blocked NoSuchMethodError.

Checked and left: SpeechRecognizer.isOnDeviceRecognitionAvailable is API 31 as gated. A full export stays in the app's private cache until the next export (deleting it sooner could break a mail draft still pointing at it). Not checked, needing a phone: whether GrapheneOS's Sensors toggle leaves the sensor tests waiting with no hint.

Next to look at: the rows still Blocked on stock emulators (184 on Android 16). Most are SecurityException refusals, which are right; 42 FileNotFoundException and 21 UnsupportedSchemeException (DRM schemes the phone lacks) are probably absences that should read Unavailable.

Known and left: most cellular rows read only the default SIM. Showing the second SIM's operator, signal and registration is a feature, not a fix.

## What was never checked

- Android 17.
- A Pixel, and GrapheneOS. Many of the app's users are expected to run GrapheneOS, so this is the largest gap. See the next section.
- Hardware-backed values other than those of the one phone above: StrongBox, remotely provisioned attestation keys, a Mali GPU, telephony with a real SIM.
- The widgets on a Pixel or on GrapheneOS, on a tablet, and in a launcher other than One UI's and the emulator's. The picker has no preview image before Android 12.
- The root route with real root.
- The nine hardware tests listed above, and a pass or fail judgement on most of the others.
- The HTML export's search box in a real browser.
- The rows added from the documentation audit, beyond loading without error.

## Pixels and GrapheneOS

Nothing has been run on either. What was checked from the code:

- The three native libraries for arm64 are aligned for 16 KB pages.
- The attestation root check knows Google's RSA, ECDSA and ML-DSA roots.
- A yellow verified boot state, which GrapheneOS reports with the bootloader locked, was listed as a bare modification signal. It now says what it means.
- Google-tied identifiers show "not present" without Google services. Sandboxed Google Play is an ordinary app, so it should read as present.

To check on a Pixel with GrapheneOS, starting with `scripts/device-check.sh`:

- The Sensors permission switched off: what the sensor rows and the live readings say.
- Storage Scopes and Contact Scopes: what the counts of photos and contacts say.
- The root and modification rows, and the attestation rows, on an owner-signed system.
- StrongBox and the remotely provisioned attestation chain.
- The Mali GPU frequency rows on a Tensor chip.
- The Browser section with the per-app WebView JIT switch off.
- 16 KB page mode, and memory tagging switched on for the app.

## Known limits of the test harness

- Android exempts an instrumented process from the limit on hidden Settings keys. The smoke test therefore reads 16 keys that the installed app is refused. For the app's true view, export from the running app.
- `adb shell input text` is unreliable on the emulator because of autocorrect. The on-screen checks navigate by `uiautomator dump` and tapping the bounds of a text node. Compose switches and radio rows are found by `checkable="true"`.

## Decisions made that the owner should confirm

1. Root goes through a plain `su` call, not the libsu library the specification names. libsu is published only on JitPack, and the specification allows only Maven Central and Google's Maven.
2. The widgets use Jetpack Glance, as specified. It brings in WorkManager and Room, about 4 MB, and the `WAKE_LOCK` permission.
3. `HIGH_SAMPLING_RATE_SENSORS` is not declared, so the app shows the 200 Hz limit an ordinary app gets.
4. No marketing-name table, SoC table or tracker list is bundled, because no source had a licence that could be confirmed.
5. Two optional ranging permissions and the AdServices permissions are not declared. Their rows show the refusal.

## What is left

- Run everything on a Pixel with GrapheneOS, and on Android 17.
- Judge the hardware tests by eye and ear.
- A release signing key, which the owner makes and keeps (the command is in `scripts/sign-release.sh`, which then signs a release with it), its fingerprint in the README, then a signed release and the F-Droid metadata file. The repository has no public URL yet, which that file needs.
- Foldable posture needs `androidx.window` and an Activity context.
- A clipboard "read on tap" button. The provider deliberately reads only clipboard metadata.
- The visibility toggle in the Apps section, showing what an app without `QUERY_ALL_PACKAGES` would see. It needs a second build without the permission.
- Translation: labels and explanations are string resources. Many decoded value names and failure reasons are still English literals in Kotlin, kept there so the decoding stays unit-testable.
- Load time: on the Android 16 emulator the slowest sections are Apps and System, at about five seconds each. Sections load four at a time.
- Lint reports several hundred warnings, mostly unused-resource warnings for explanation strings that are looked up by name at run time.

## Where to read more

- `README.md`: what the app does, every permission and why.
- `docs/android-docs-audit.md` and `docs/audit-status.md`: what the Android documentation says against the original plan, and the status of each item.
- `docs/fingerprint-coverage.md`: the signals fingerprinting code collects, and where each is in the app.
- `docs/dependencies.md`: every dependency with its version and licence.
