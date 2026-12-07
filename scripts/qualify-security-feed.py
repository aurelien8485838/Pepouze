#!/usr/bin/env python3
"""Offline preflight, not a licence or authenticity decision. No domain output."""
import argparse
import hashlib
import json
import re
from pathlib import Path

MAX_BYTES = 4 * 1024 * 1024
MAX_DOMAINS = 100_000  # Advertising admission ceiling (unchanged).
SECURITY_MAX_DOMAINS = 150_000  # Offline admission; Android parser ceiling unchanged.

def limit_for_family(family):
    if family == "security":
        return SECURITY_MAX_DOMAINS
    if family == "advertising":
        return MAX_DOMAINS
    raise ValueError("invalid feed family")

LABEL = re.compile(rb'[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\Z')
TLD = re.compile(rb'[a-z][a-z0-9-]*\Z')


def normalized_domain(line):
    domain = line.lower()
    labels = domain.split(b'.')
    if domain == b'localhost.localdomain' or len(domain) > 253 or len(labels) < 2 or not all(LABEL.fullmatch(x) for x in labels) or not TLD.fullmatch(labels[-1]):
        raise ValueError('invalid domain')
    return domain


def read_domains(path, *, max_domains=MAX_DOMAINS):
    """Strict parser shared by admission and non-signing diagnostics."""
    if not 0 < max_domains <= 200_000:
        raise ValueError("invalid diagnostic limit")
    with Path(path).open('rb') as stream:
        data = stream.read(MAX_BYTES + 1)
    return parse_domains(data, max_domains=max_domains)


def parse_domains(data, *, max_domains):
    if not 0 < max_domains <= 200_000:
        raise ValueError("invalid diagnostic limit")
    if len(data) > MAX_BYTES:
        raise ValueError('byte limit exceeded')
    domains = set()
    count = 0
    lines = data.split(b'\n')
    for i, line in enumerate(lines):
        if line.endswith(b'\r') and i < len(lines) - 1:
            line = line[:-1]
        if len(line) > 254 or any(c < 32 or c > 126 for c in line):
            raise ValueError('invalid line')
        if not line or line.startswith(b'#'):
            continue
        domains.add(normalized_domain(line))
        count += 1
        if len(domains) > max_domains:
            raise ValueError('domain limit exceeded')
    if not domains:
        raise ValueError('empty feed')
    return ({'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest(),
             'unique_domains': len(domains), 'duplicate_rows': count-len(domains),
             'approval': 'not_assessed'}, domains)


def inspect(path, suffix_guard=None, *, family="security"):
    report, domains = read_domains(path, max_domains=limit_for_family(family))
    if suffix_guard is not None and any(suffix_guard(domain.decode('ascii')) for domain in domains):
        raise ValueError('potentially overbroad domain')
    return report


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('file', type=Path)
    parser.add_argument('--family', choices=('security', 'advertising'), default='security')
    args = parser.parse_args()
    try:
        print(json.dumps(inspect(args.file, family=args.family), sort_keys=True))
    except (ValueError, OSError):
        parser.exit(1, 'Feed rejected or unreadable; no approval granted.\n')
