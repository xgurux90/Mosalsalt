#!/usr/bin/env bash
# Runs the release-like build (shrunk and optimised by R8, like the published APK) on the
# emulator: start it, then let Android's "monkey" tap and press around inside the app for a
# while. The instrumented tests use the debug build, which R8 doesn't touch, so a class or
# constructor that R8 removed only shows up here.
#   usage: release_smoke.sh phone|tv
set -u
device=${1:-phone}
pkg=app.mosalsalat
apk=$(ls app/build/outputs/apk/benchmark/*.apk 2>/dev/null | head -n 1)
[ -n "$apk" ] || { echo "::error::no release-like APK was built"; exit 1; }

adb uninstall "$pkg" >/dev/null 2>&1 || true
adb install -r "$apk" || { echo "::error::the release-like APK does not install"; exit 1; }
adb logcat -c || true

fail=0
adb shell am start -W -n "$pkg/.MainActivity"
sleep 10
if [ -z "$(adb shell pidof "$pkg" | tr -d '\r')" ]; then
  echo "::error::the release-like build is not running 10 s after it was started"
  fail=1
fi

# Taps and swipes on the phone; remote-control keys (arrows, OK, Back) on the TV.
if [ "$device" = tv ]; then
  mix="--pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-nav 45 --pct-majornav 40 --pct-syskeys 0 --pct-appswitch 5"
else
  mix="--pct-touch 55 --pct-motion 25 --pct-nav 5 --pct-majornav 10 --pct-syskeys 0 --pct-appswitch 5"
fi
if [ "$fail" = 0 ]; then
  # shellcheck disable=SC2086
  adb shell monkey -p "$pkg" $mix --throttle 300 -s 20261209 -v 800 > monkey.txt 2>&1
  grep -E "^// (CRASH|NOT RESPONDING)|Monkey aborted|Events injected" monkey.txt || true
  if grep -qE "^// (CRASH|NOT RESPONDING)" monkey.txt; then
    echo "::error::the release-like build crashed or stopped responding while being used"
    fail=1
  fi
fi

# The app's own crashes, with their stack traces (R8's short names: see the mapping file).
adb logcat -d -b crash > crash.txt 2>/dev/null || true
if grep -q "Process: $pkg" crash.txt; then
  echo "::error::the release-like build crashed"
  fail=1
fi
grep -A40 "Process: $pkg" crash.txt | head -n 80 || true
exit $fail
