#!/usr/bin/env bash
# 21f75 — closed protection-error vocabulary (Q60) and silent notification channels (Q74).
# Compiled against minimal host doubles (tests/host-ui), not the Android SDK.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
src=app/src/main/java/fr/bloquepub/app
mapfile -t doubles < <(find tests/host-ui -type f -name '*.java' | sort)
javac --release 17 -encoding UTF-8 -d "$out" "${doubles[@]}" "$src"/{ProtectionError,ProtectionErrorText,Notifications,BatteryHelp,AlertPolicy,AlwaysOnTip,PrivateDnsCheck}.java tests/ProtectionUiTest.java
java -cp "$out" fr.bloquepub.app.ProtectionUiTest
