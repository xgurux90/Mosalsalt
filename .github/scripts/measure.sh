#!/bin/sh
# Runs the benchmarks of the checkout in $1 on the running emulator; results go to $2 (absolute).
cd "$1" || exit 0
mkdir -p "$2"
adb shell rm -rf /storage/emulated/0/Android/media/app.mosalsalat.baselineprofile/additional_test_output || true
./gradlew --no-daemon -PselfUpdate=false :baselineprofile:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=app.mosalsalat.baselineprofile.AppBenchmarks \
  || echo "::warning::some measurements failed"
# why a measurement failed: the test results' failure messages
find baselineprofile/build -name "TEST-*.xml" -exec grep -h -A12 "<failure" {} \; 2>/dev/null | head -80
adb logcat -d | grep -E "TestRunner|AndroidRuntime|Benchmark|Macro" | tail -60
adb logcat -c || true
adb pull /storage/emulated/0/Android/media/app.mosalsalat.baselineprofile/additional_test_output/. "$2/" || true
find baselineprofile/build -name "*benchmarkData.json" -exec cp {} "$2/" \;
# the next version may be older: start from a clean install
adb uninstall app.mosalsalat >/dev/null 2>&1
adb uninstall app.mosalsalat.baselineprofile >/dev/null 2>&1
ls -l "$2"
exit 0
