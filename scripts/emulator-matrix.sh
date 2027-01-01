#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Boots a headless emulator per API level, runs the instrumented smoke test, takes a
# screenshot and compares a sample of the app's values with `adb shell getprop`.
# Usage: ANDROID_HOME=... scripts/emulator-matrix.sh [api ...]   (default: 26 29 31 33 37.2)
set -u
sdk=${ANDROID_HOME:?set ANDROID_HOME}
adb="$sdk/platform-tools/adb -s emulator-5580"
out=build/emulator-matrix
# avdmanager and the emulator disagree on the default AVD directory when XDG_CONFIG_HOME is set.
export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
mkdir -p "$ANDROID_AVD_HOME"
mkdir -p "$out"
[ $# -gt 0 ] || set -- 26 29 31 33 37.2
status=0
# The API 37 images abort in surfaceflinger under swangle_indirect; try EMULATOR_GPU=guest there.
gpu=${EMULATOR_GPU:-swangle_indirect}

for api in "$@"; do
    avd="tattle-$api"
    "$sdk/emulator/emulator" -list-avds | grep -qx "$avd" ||
        echo no | "$sdk/cmdline-tools/latest/bin/avdmanager" create avd -n "$avd" -d pixel_5 \
            -k "system-images;android-$api;google_apis;x86_64" >"$out/$api.avd.log" 2>&1 ||
        { echo "API $api: could not create AVD, see $out/$api.avd.log"; status=1; continue; }
    "$sdk/emulator/emulator" -avd "$avd" -port 5580 -no-window -no-audio -no-boot-anim -no-metrics \
        -no-snapshot -gpu "$gpu" >"$out/$api.emulator.log" 2>&1 &
    tries=0
    until [ "$($adb shell getprop sys.boot_completed </dev/null 2>/dev/null | tr -d '\r')" = 1 ]; do
        tries=$((tries + 1))
        if [ $tries -gt 450 ]; then
            echo "API $api: emulator did not boot in 15 minutes, see $out/$api.emulator.log"
            status=1
            break
        fi
        sleep 2
    done
    if [ $tries -gt 450 ]; then
        kill $! 2>/dev/null
        wait
        continue
    fi

    # boot_completed can be set before the package service answers.
    until $adb shell pm path android </dev/null >/dev/null 2>&1; do sleep 2; done

    ANDROID_SERIAL=emulator-5580 ./gradlew -q installStandardDebug
    $adb shell am start -W -n com.paperpaladin.tattle.debug/io.github.paperpaladin.tattle.MainActivity </dev/null >/dev/null
    sleep 20
    $adb exec-out screencap -p >"$out/$api.png"
    # The app must survive its own start on every level.
    crashes=$($adb logcat -d -b crash </dev/null | grep -c 'FATAL EXCEPTION')
    if [ "$crashes" -gt 0 ]; then
        echo "API $api: app CRASHED on start"
        $adb logcat -d -b crash </dev/null | grep -A4 'FATAL EXCEPTION' | head -6 | cut -c1-200 | sed "s/^/API $api: /"
        status=1
    fi
    # Android 8 refuses the test runner's install if the app is already there.
    $adb uninstall com.paperpaladin.tattle.debug </dev/null >/dev/null

    # The default buffer drops lines when thousands of fields are logged at once.
    $adb logcat -G 16M </dev/null
    $adb logcat -c </dev/null
    ANDROID_SERIAL=emulator-5580 ./gradlew -q connectedStandardDebugAndroidTest >"$out/$api.test.log" 2>&1
    gradle_exit=$?
    $adb logcat -d -v tag -s TattleSmoke:I </dev/null | sed -n 's/^I\/TattleSmoke: *//p' | tr -d '\r' >"$out/$api.fields.txt"
    # Gradle's exit code alone is not proof: the test must also have logged its fields.
    $adb logcat -d -v tag -s TattleSmokeProblem:E </dev/null | sed -n 's/^E\/TattleSmokeProblem: *//p' | tr -d '\r' >"$out/$api.problems.txt"
    [ -s "$out/$api.problems.txt" ] && sed "s/^/API $api: /" "$out/$api.problems.txt" | head -40
    $adb logcat -d -v tag -s TattleTiming:D </dev/null | sed -n 's/^D\/TattleTiming: *//p' | tr -d '\r' >"$out/$api.timing.txt"
    $adb logcat -d -v tag -s TattleLab:I </dev/null | sed -n 's/^I\/TattleLab: *//p' | tr -d '\r' >"$out/$api.lab.txt"
    grep '^hash\.' "$out/$api.lab.txt" | sed "s/^/API $api: lab /"
    # The test logs how many fields it saw. The capture must hold exactly that many.
    total=$(sed -n 's/^smoke\.total=//p' "$out/$api.fields.txt")
    sed -i '/^smoke\.total=/d' "$out/$api.fields.txt"
    logged=$(wc -l <"$out/$api.fields.txt")
    if [ $gradle_exit -eq 0 ] && [ -n "$total" ] && [ "$logged" -eq "$total" ]; then
        echo "API $api: smoke test passed, $logged fields"
    else
        echo "API $api: smoke test FAILED (gradle exit $gradle_exit, $logged of ${total:-?} fields captured), see $out/$api.test.log"
        status=1
    fi

    # Field id on the left, the system property it should equal on the right.
    while read -r id prop; do
        ours=$(sed -n "s/^$id=//p" "$out/$api.fields.txt")
        theirs=$($adb shell getprop "$prop" </dev/null | tr -d '\r')
        if [ "$ours" = "$theirs" ]; then
            echo "API $api: $id matches $prop"
        else
            echo "API $api: $id MISMATCH app='$ours' getprop='$theirs'"
            status=1
        fi
    done <<EOF
build.model ro.product.model
build.fingerprint ro.build.fingerprint
build.version.sdk ro.build.version.sdk
build.version.security_patch ro.build.version.security_patch
EOF
    grep -E '^build\.(serial|soc_model)=' "$out/$api.fields.txt" | sed "s/^/API $api: /"

    $adb emu kill >/dev/null
    wait
done
exit $status
