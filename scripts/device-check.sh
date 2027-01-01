#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Runs the instrumented smoke test on a phone attached over adb and compares four values with
# `adb shell getprop`. It is the part of emulator-matrix.sh that does not need an emulator.
# Usage: ANDROID_HOME=... scripts/device-check.sh [serial]   (the serial may be left out with one device)
# The captured fields hold the phone's identifiers and its app list. They stay in build/, which is not committed.
set -u
sdk=${ANDROID_HOME:?set ANDROID_HOME}
serial=${1:-$("$sdk/platform-tools/adb" devices | awk 'NR>1 && $2=="device" && $1 !~ /^emulator-/ {print $1; exit}')}
[ -n "$serial" ] || { echo "no authorised phone attached"; exit 1; }
adb="$sdk/platform-tools/adb -s $serial"
out=build/device-check/$serial
mkdir -p "$out"
status=0

# The default buffer drops lines when thousands of fields are logged at once.
$adb logcat -G 16M </dev/null
$adb logcat -c </dev/null
ANDROID_SERIAL=$serial ./gradlew -q connectedStandardDebugAndroidTest >"$out/test.log" 2>&1
gradle_exit=$?
for pair in TattleSmoke:I:fields TattleSmokeProblem:E:problems TattleTiming:D:timing TattleLab:I:lab; do
    tag=${pair%%:*}; rest=${pair#*:}; level=${rest%%:*}; name=${rest#*:}
    $adb logcat -d -v tag -s "$tag:$level" </dev/null | sed -n "s/^$level\/$tag: *//p" | tr -d '\r' >"$out/$name.txt"
done
[ -s "$out/problems.txt" ] && head -40 "$out/problems.txt"
grep '^hash\.' "$out/lab.txt" | sed 's/^/lab /'
# The test logs how many fields it saw. The capture must hold exactly that many.
total=$(sed -n 's/^smoke\.total=//p' "$out/fields.txt")
sed -i '/^smoke\.total=/d' "$out/fields.txt"
logged=$(wc -l <"$out/fields.txt")
if [ $gradle_exit -eq 0 ] && [ -n "$total" ] && [ "$logged" -eq "$total" ]; then
    echo "smoke test passed, $logged fields"
else
    echo "smoke test FAILED (gradle exit $gradle_exit, $logged of ${total:-?} fields captured), see $out/test.log"
    # A process killed from outside leaves no stack trace. One cause seen: the Play Store updating WebView mid-run.
    $adb logcat -d -b events </dev/null | grep 'am_kill.*tattle' | tail -2
    status=1
fi

while read -r id prop; do
    ours=$(sed -n "s/^$id=//p" "$out/fields.txt")
    theirs=$($adb shell getprop "$prop" </dev/null | tr -d '\r')
    if [ "$ours" = "$theirs" ]; then
        echo "$id matches $prop"
    else
        echo "$id MISMATCH app='$ours' getprop='$theirs'"
        status=1
    fi
done <<EOF
build.model ro.product.model
build.fingerprint ro.build.fingerprint
build.version.sdk ro.build.version.sdk
build.version.security_patch ro.build.version.security_patch
EOF
exit $status
