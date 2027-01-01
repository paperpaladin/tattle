#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Builds the unsigned release APK here, then again from a copy of the tracked files in another
# directory, and compares the two byte for byte. A different path is what shows up absolute
# paths leaking into the build. Usage: ANDROID_HOME=... scripts/check-reproducible.sh
set -eu
: "${ANDROID_HOME:?set ANDROID_HOME}"
here=$(pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/copy"

./gradlew -q assembleStandardRelease
cp "$(find app/build/outputs/apk/standard/release -name '*.apk' | head -n 1)" "$work/a.apk"

git ls-files -z | xargs -0 cp --parents -t "$work/copy"
cd "$work/copy"
./gradlew -q assembleStandardRelease
cp "$(find app/build/outputs/apk/standard/release -name '*.apk' | head -n 1)" "$work/b.apk"
cd "$here"

sha256sum "$work/a.apk" "$work/b.apk"
if cmp -s "$work/a.apk" "$work/b.apk"; then
    echo "Reproducible: the two release APKs are identical."
else
    echo "NOT reproducible. Entries that differ:" >&2
    mkdir -p "$work/xa" "$work/xb"
    (cd "$work/xa" && unzip -q -o ../a.apk)
    (cd "$work/xb" && unzip -q -o ../b.apk)
    diff -rq "$work/xa" "$work/xb" >&2 || true
    exit 1
fi
