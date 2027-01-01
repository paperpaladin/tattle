#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Fails if a merged release manifest (standard or F-Droid) asks for INTERNET.
# Run after ./gradlew processStandardReleaseManifest processFdroidReleaseManifest.
set -eu
manifests=$(find app/build/intermediates/merged_manifests -path '*Release/*' -name AndroidManifest.xml)
[ -n "$manifests" ] || { echo "merged release manifest not found" >&2; exit 2; }
for manifest in $manifests; do
    if grep -q 'android.permission.INTERNET' "$manifest"; then
        echo "INTERNET permission found in $manifest" >&2
        exit 1
    fi
    echo "No INTERNET permission in $manifest"
    grep -o 'uses-permission[^>]*' "$manifest" || echo "No permissions declared."
done
