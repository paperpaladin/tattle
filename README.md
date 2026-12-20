# Tattle

Tattle is an Android app that reports what a phone reveals about itself: hardware, sensors, software, settings and identifiers. Each value is labelled with what an ordinary installed app needs in order to read it, so you can see what any app on your phone can learn about you.

It is free software under the GPL, version 3 or later.

## Status

Early. The app has the field list, search across every field, copy and share, and one small section of build values. The remaining sections are being added one at a time.

## How values are shown

Every value is one record with the same parts:

- the value, or the reason there is none: unavailable, blocked (with the exact exception text), needs a permission, or needs a newer Android version
- the API, file or command it came from
- the access it needs: no permission, a normal permission granted at install, a runtime permission, special access, Shizuku, or root
- for identifiers, how long the value stays the same
- whether it is an identifier or personal data

Tap a row to see these details. Long-press a row to copy its value.

## Network access

The app does not declare the INTERNET permission, so it cannot send anything anywhere. The build checks this: `scripts/check-manifest.sh` fails if the merged release manifest asks for it.

## Permissions

The app declares no permissions at present. Each permission added later will be listed here with the reason for it.

## Building

You need JDK 21 and the Android SDK with platform 37.

```
./gradlew assembleDebug
./gradlew testDebugUnitTest lint
./gradlew connectedDebugAndroidTest   # needs a device or emulator
```

The debug build has the applicationId `io.github.paperpaladin.tattle.debug` and is signed with the debug key, so it installs next to a release build. Comparing the two shows which identifiers differ per app and per signing key.

All dependency versions are pinned in `gradle/libs.versions.toml`, and the Gradle distribution is checked against a SHA-256 in `gradle/wrapper/gradle-wrapper.properties`. Dependencies come from Maven Central and Google's Maven only.

## Licence

GPL-3.0-or-later. See `LICENSE`.
