#!/usr/bin/env bash
set -euo pipefail
if [[ $# -ne 1 || "$1" != --consent-public-tests ]]; then echo 'Usage: probe-dns-providers.sh --consent-public-tests' >&2; exit 2; fi
root=$(cd "$(dirname "$0")/.." && pwd)
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
src="$root/app/src/main/java/fr/bloquepub/app"
javac --release 17 -encoding UTF-8 -d "$out" "$src/Dns.java" "$src/Net.java" "$root/tests/DnsProviderQualification.java"
java -cp "$out" fr.bloquepub.app.DnsProviderQualification "$1"
