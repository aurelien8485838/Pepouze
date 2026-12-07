#!/usr/bin/env bash
# 21f78 — H4 protective upstream with AR-5 explicit fallback and local security exceptions.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
src=app/src/main/java/fr/bloquepub/app
javac --release 17 -encoding UTF-8 -d "$out" "$src"/{Dns,Packet,RuleParser,Net,DnsCache,Resolver,FilterIndex,NetworkDiagnostics,AdvertisingCounter,PacketReason,DnsPolicy,SecurityExemptions}.java tests/NetworkTest.java tests/DnsPolicyTest.java tests/ProtectiveRoutingTest.java
java -cp "$out" fr.bloquepub.app.ProtectiveRoutingTest
