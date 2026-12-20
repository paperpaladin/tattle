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

## What was never checked

- Android 17.
- Any physical phone. This matters most for Widevine L1, hardware-backed key attestation and StrongBox, real sensors, real cameras (the emulator has one), the GPU driver, per-core CPU frequency, thermal zones, GPU frequency files, and telephony with a real SIM.
- The two home-screen widgets. They build and their logic is unit-tested. They have not been placed on a launcher.
- The root route with real root.
- The App settings screen for the battery current. It builds and the logic is unit-tested, but the scripted on-screen check did not reach the rows it should change.
- Most hardware tests. Of 28, the display colours test was seen working and the vibration test was seen opening. The rest cannot be judged on an emulator.
- The HTML export's search box in a real browser.
- The rows added from the documentation audit, beyond loading without error.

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

- Run everything on a physical phone, and on Android 17.
- A release signing key, then a signed release and the F-Droid metadata file. The repository has no public URL yet, which that file needs.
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
