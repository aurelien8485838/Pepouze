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
# Explicit bootstrap DNS for this disposable emulator only; application DoH unchanged.
getent ahostsv4 security.cloudflare-dns.com > evidence/host-bootstrap.txt
getent ahostsv4 doh.cleanbrowsing.org >> evidence/host-bootstrap.txt
"$ANDROID_HOME/emulator/emulator" -avd pepouz-recipe -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim -dns-server 1.1.1.1,8.8.8.8 -gpu swiftshader_indirect > evidence/emulator.log 2>&1 &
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
# Boot complete does not imply network ready. Wait for actual guest resolution.
# ICMP may be blocked; a parsed IPv4 address in ping output proves lookup only.
ready=0
for attempt in $(seq 1 30); do
  : > evidence/guest-bootstrap.txt
  for host in security.cloudflare-dns.com doh.cleanbrowsing.org; do
    timeout 6s adb shell ping -c 1 -W 1 "$host" >> evidence/guest-bootstrap.txt 2>&1 || true
  done
  # Match the same hostnames used for lookup; no separate stale regex.
  if awk '$1=="PING" && $2=="security.cloudflare-dns.com" && $3 ~ /^\([0-9.]+\)$/ {a=1}
          $1=="PING" && $2=="doh.cleanbrowsing.org" && $3 ~ /^\([0-9.]+\)$/ {b=1}
          END {exit !(a&&b)}' evidence/guest-bootstrap.txt; then
    ready=1
    break
  fi
  sleep 2
done
cat evidence/guest-bootstrap.txt
adb shell dumpsys connectivity > evidence/connectivity.txt
adb shell ip route > evidence/routes.txt
if [ "$ready" != 1 ]; then
  echo "::error::Guest DNS bootstrap unavailable; application qualification not executed"
  exit 1
fi
app=$(find recipe -name Pepouze-test.apk -type f)
testapk=$(find recipe -name app-debug-androidTest.apk -type f)
test -n "$app" && test -n "$testapk"
(cd "$(dirname "$app")" && sha256sum -c Pepouze-test.apk.sha256)
adb install "$app"
adb install "$testapk"
# A freshly booted guest can resolve from shell before ConnectivityService
# assigns a default network to ordinary application UIDs.
adb shell svc wifi enable
adb shell svc data enable
adb shell input keyevent 82
network_ready=0
for attempt in $(seq 1 45); do
  timeout 10s adb shell dumpsys connectivity > evidence/connectivity-after-install.txt
  if grep -Eq 'Active default network: [0-9]+' evidence/connectivity-after-install.txt; then
    network_ready=1
    break
  fi
  sleep 2
done
if [ "$network_ready" != 1 ]; then
  echo "::error::Android ConnectivityService has no active default network"
  exit 1
fi
# Allow network callbacks to propagate to the installed application.
sleep 5
# Run in a normal foreground application UID, not instrumentation.
pkg=fr.bloquepub.app.experimental
adb shell am force-stop "$pkg"
adb shell run-as "$pkg" rm -f files/doh-recipe.txt files/doh-recipe.tmp
adb shell am start -W -n "$pkg/fr.bloquepub.app.DohRecipeActivity"
for attempt in $(seq 1 90); do
  if adb shell run-as "$pkg" test -s files/doh-recipe.txt; then
    adb exec-out run-as "$pkg" cat files/doh-recipe.txt > evidence/doh.txt
    break
  fi
  sleep 2
done
test -s evidence/doh.txt
cat evidence/doh.txt
grep -Fx 'PEPOUZ_DOH_RECIPE_PASS' evidence/doh.txt
