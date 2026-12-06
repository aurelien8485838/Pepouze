#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
src=app/src/main/java/fr/bloquepub/app
javac --release 17 -d "$out" "$src"/{ExperimentalFeedBootstrap,RuleRuntime,SecurityFeedCoordinator,SecurityFeedStore,SecurityRulePublication,SecurityFeedManifest,SecurityManifestWire,SecurityDomainFeed,SecurityFeedTransport,SecurityFeedRefresh,FilterIndex,RuleParser,DnsPolicy,Dns,DnsCache,Resolver,Net,Packet,NetworkDiagnostics,PacketReason}.java tests/ExperimentalFeedBootstrapTest.java
java -cp "$out" fr.bloquepub.app.ExperimentalFeedBootstrapTest app/src/main/assets
