#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Builds the unsigned release APK and signs a copy of it with a key kept outside the repository.
# The Gradle build never sees the key, so the unsigned APK stays reproducible. The keystore
# password is asked for on the terminal; it is not taken from the command line or stored.
#
# Usage: ANDROID_HOME=... TATTLE_KEYSTORE=/path/to/tattle.jks scripts/sign-release.sh
# Further arguments go to apksigner, for example --ks-key-alias or --ks-pass file:/path.
#
# A key is made once, and its loss means no update can ever be published under this app id:
#   keytool -genkeypair -v -keystore tattle.jks -alias tattle -keyalg RSA -keysize 4096 -validity 10950
set -eu
: "${ANDROID_HOME:?set ANDROID_HOME}"
: "${TATTLE_KEYSTORE:?set TATTLE_KEYSTORE to the keystore file, kept outside the repository}"
[ -f "$TATTLE_KEYSTORE" ] || { echo "No keystore at $TATTLE_KEYSTORE" >&2; exit 1; }
case "$(cd "$(dirname "$TATTLE_KEYSTORE")" && pwd)/" in
    "$(pwd)/"*) echo "The keystore is inside the repository. Move it out first." >&2; exit 1 ;;
esac
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n 1)

./gradlew -q assembleStandardRelease
unsigned=$(find app/build/outputs/apk/standard/release -name '*-unsigned.apk' | head -n 1)
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
out="app/build/outputs/apk/standard/release/tattle-$version.apk"

"$tools/zipalign" -c -P 16 4 "$unsigned"
"$tools/apksigner" sign --ks "$TATTLE_KEYSTORE" --out "$out" "$@" "$unsigned"
"$tools/apksigner" verify --print-certs "$out" | grep -E 'certificate (DN|SHA-256)'
sha256sum "$unsigned" "$out"
echo "Signed: $out"
