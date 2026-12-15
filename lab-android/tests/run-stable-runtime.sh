#!/usr/bin/env bash
set -euo pipefail
mkdir -p lab-android/runtime-logs
pkg=com.derashtudio.locallab.books
runner="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
cls=com.derashtudio.locallab.StablePilotRuntimeChecks
trap 'adb logcat -d > lab-android/runtime-logs/logcat.txt || true' EXIT
adb install "$RUNNER_TEMP/pilot-old.apk"
adb install "$RUNNER_TEMP/pilot-tests.apk"
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
adb shell dumpsys battery set level 100
adb push "$RUNNER_TEMP/model.gguf" /data/local/tmp/dera-ci-model.gguf
adb shell chmod 644 /data/local/tmp/dera-ci-model.gguf
adb shell "run-as $pkg sh -c 'mkdir -p files; cat /data/local/tmp/dera-ci-model.gguf > files/ci-model-fixture.gguf'"
adb shell rm /data/local/tmp/dera-ci-model.gguf
adb shell am instrument -w -e class "$cls#sharedModelBackgroundPauseAndResume" "$runner" | tee lab-android/runtime-logs/background.txt
grep -F 'OK (1 test)' lab-android/runtime-logs/background.txt
adb install -r "$RUNNER_TEMP/pilot-new.apk"
adb shell am instrument -w -e class "$cls#afterUpdateRetainsExternalModelAndProject" "$runner" | tee lab-android/runtime-logs/upgrade.txt
grep -F 'OK (1 test)' lab-android/runtime-logs/upgrade.txt

adb shell am instrument -w -e class "$cls#normalizedBookPreservesMarkedSource" "$runner" | tee lab-android/runtime-logs/normalized.txt
grep -F 'OK (1 test)' lab-android/runtime-logs/normalized.txt
