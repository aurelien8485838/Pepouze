#!/usr/bin/env bash
# 21f74 — durable crash-report consent window and Android exit-history adapter.
# Host JVM tests with real files and fault injection; the adapter is compiled against minimal
# host doubles (tests/host-crash), not the Android SDK. No capture, endpoint or registration.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
src=app/src/main/java/fr/bloquepub/app
javac --release 17 -encoding UTF-8 -d "$out" "$src"/{Dns,Packet,RuleParser,Net,DnsCache,Resolver,FilterIndex,NetworkDiagnostics,AdvertisingCounter,PacketReason}.java \
    "$src"/{CrashReports,CrashReportTransport,CrashExitWindow,CrashRecovery,CrashWindowFile,CrashReportService}.java \
    tests/CrashRecoveryTest.java tests/CrashWindowFileTest.java tests/CrashDurableConsentTest.java tests/CrashReportServiceTest.java
java -cp "$out" fr.bloquepub.app.CrashRecoveryTest
java -cp "$out" fr.bloquepub.app.CrashWindowFileTest
java -cp "$out" fr.bloquepub.app.CrashDurableConsentTest
java -cp "$out" fr.bloquepub.app.CrashReportServiceTest
mkdir "$out/android"
javac --release 17 -encoding UTF-8 -cp "$out" -d "$out/android" tests/host-crash/android/*/*.java "$src/AndroidCrashHistory.java" tests/AndroidCrashHistoryTest.java
java -cp "$out/android:$out" fr.bloquepub.app.AndroidCrashHistoryTest
