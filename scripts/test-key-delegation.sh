#!/usr/bin/env bash
# 21f77 — AR-1 (c) key delegation: Java verifier tests and Python/OpenSSL interoperability.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
src=app/src/main/java/fr/bloquepub/app
javac --release 17 -encoding UTF-8 -d "$out" "$src"/{Dns,Packet,RuleParser,Net,DnsCache,Resolver,FilterIndex,NetworkDiagnostics,AdvertisingCounter,PacketReason,SecurityFeedManifest,SecurityDomainFeed,SigningKeyDelegation,SecurityFeedStore,DelegatedTrust}.java tests/SigningKeyDelegationTest.java tests/DelegatedTrustTest.java
java -cp "$out" fr.bloquepub.app.SigningKeyDelegationTest
java -cp "$out" fr.bloquepub.app.DelegatedTrustTest
k="$out/keys"; mkdir "$k"
for n in root online; do openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$k/$n.pem" 2>/dev/null; openssl pkey -in "$k/$n.pem" -pubout -out "$k/$n.pub.pem"; done
openssl pkey -pubin -in "$k/root.pub.pem" -outform DER -out "$k/root.der"
nb=1700000000000
python3 scripts/delegate-signing-key.py --family security --root-key "$k/root.pem" --delegated-public "$k/online.pub.pem" --serial 3 --not-before-ms $nb --days 90 --output "$k/cert"
java -cp "$out" fr.bloquepub.app.SigningKeyDelegationTest "$k/root.der" "$k/cert" security $((nb+1000)) true
java -cp "$out" fr.bloquepub.app.SigningKeyDelegationTest "$k/root.der" "$k/cert" advertising $((nb+1000)) false
java -cp "$out" fr.bloquepub.app.SigningKeyDelegationTest "$k/root.der" "$k/cert" security $((nb+90*86400000)) false
# The tool refuses more than 90 days, a reused output and self-delegation.
if python3 scripts/delegate-signing-key.py --family security --root-key "$k/root.pem" --delegated-public "$k/online.pub.pem" --serial 4 --not-before-ms $nb --days 91 --output "$k/c91" 2>/dev/null; then echo "91 days accepted"; exit 1; fi
if python3 scripts/delegate-signing-key.py --family security --root-key "$k/root.pem" --delegated-public "$k/online.pub.pem" --serial 4 --not-before-ms $nb --days 30 --output "$k/cert" 2>/dev/null; then echo "overwrite accepted"; exit 1; fi
python3 scripts/delegate-signing-key.py --family security --root-key "$k/root.pem" --delegated-public "$k/root.pub.pem" --serial 5 --not-before-ms $nb --days 30 --output "$k/self"
java -cp "$out" fr.bloquepub.app.SigningKeyDelegationTest "$k/root.der" "$k/self" security $((nb+1000)) false
echo "Delegation interop: Python/OpenSSL certificate accepted by Java; family, expiry, 91 days, overwrite and self-delegation refused"
