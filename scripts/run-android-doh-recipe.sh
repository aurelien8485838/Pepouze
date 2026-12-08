#!/usr/bin/env bash
set -euo pipefail
mkdir -p evidence
sdkmanager 'emulator' 'platform-tools' 'system-images;android-35;google_apis;x86_64'
test -e /dev/kvm
sudo chmod 666 /dev/kvm
# Force both SDK tools to use the same explicit AVD directory.
export ANDROID_USER_HOME="$RUNNER_TEMP/pepouz-android-user"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
printf 'no\n' | avdmanager create avd --force --name pepouz-recipe --package 'system-images;android-35;google_apis;x86_64' --path "$ANDROID_AVD_HOME/pepouz-recipe.avd"
test -s "$ANDROID_AVD_HOME/pepouz-recipe.avd/config.ini"
test -s "$ANDROID_AVD_HOME/pepouz-recipe.ini"
"$ANDROID_HOME/emulator/emulator" -list-avds | grep -Fx pepouz-recipe
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
"$ANDROID_HOME/emulator/emulator" -accel-check
adb start-server
"$ANDROID_HOME/emulator/emulator" -avd pepouz-recipe -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect > evidence/emulator.log 2>&1 &
emu_pid=$!
trap 'status=$?; tail -100 evidence/emulator.log || true; adb devices -l || true; adb -s emulator-5554 emu kill || true; kill "$emu_pid" 2>/dev/null || true; exit "$status"' EXIT
export ANDROID_SERIAL=emulator-5554
for attempt in $(seq 1 120); do
  if ! kill -0 "$emu_pid" 2>/dev/null; then
    echo "::error::Emulator process exited before boot"
    exit 1
  fi
  if [ "$(timeout 5s adb get-state 2>/dev/null || true)" = device ] &&
     [ "$(timeout 5s adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" = 1 ]; then
    break
  fi
  sleep 2
done
test "$(timeout 5s adb shell getprop sys.boot_completed | tr -d '\r')" = 1
app=$(find recipe -name Pepouze-test.apk -type f)
testapk=$(find recipe -name app-debug-androidTest.apk -type f)
test -n "$app" && test -n "$testapk"
(cd "$(dirname "$app")" && sha256sum -c Pepouze-test.apk.sha256)
adb install "$app"
adb install "$testapk"
timeout 180s adb shell am instrument -w -r fr.bloquepub.app.experimental.test/fr.bloquepub.app.DohDeviceRecipe | tee evidence/doh.txt
grep -F 'PEPOUZ_DOH_RECIPE_PASS' evidence/doh.txt
grep -F 'INSTRUMENTATION_CODE: -1' evidence/doh.txt
