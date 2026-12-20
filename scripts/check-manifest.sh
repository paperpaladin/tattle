#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Fails if the merged release manifest asks for INTERNET. Run after ./gradlew processReleaseManifest.
set -eu
manifest=$(find app/build/intermediates/merged_manifests/release -name AndroidManifest.xml | head -n 1)
[ -n "$manifest" ] || { echo "merged release manifest not found" >&2; exit 2; }
if grep -q 'android.permission.INTERNET' "$manifest"; then
    echo "INTERNET permission found in $manifest" >&2
    exit 1
fi
echo "No INTERNET permission in $manifest"
grep -o 'uses-permission[^>]*' "$manifest" || echo "No permissions declared."
