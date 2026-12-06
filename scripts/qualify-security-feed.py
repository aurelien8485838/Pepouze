#!/usr/bin/env python3
"""Offline preflight, not a licence or authenticity decision. No domain output."""
import argparse
import hashlib
import json
import re
from pathlib import Path

MAX_BYTES = 4 * 1024 * 1024
MAX_DOMAINS = 100_000
LABEL = re.compile(rb'[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\Z')
TLD = re.compile(rb'[a-z][a-z0-9-]*\Z')


def inspect(path, suffix_guard=None):
    with Path(path).open('rb') as stream:
        data = stream.read(MAX_BYTES + 1)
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
        domain = line.lower()
        labels = domain.split(b'.')
        if domain == b'localhost.localdomain' or len(domain) > 253 or len(labels) < 2 or not all(LABEL.fullmatch(x) for x in labels) or not TLD.fullmatch(labels[-1]):
            raise ValueError('invalid domain')
        if suffix_guard is not None and suffix_guard(domain.decode("ascii")):
            raise ValueError("potentially overbroad domain")
        domains.add(domain)
        count += 1
        if len(domains) > MAX_DOMAINS:
            raise ValueError('domain limit exceeded')
    if not domains:
        raise ValueError('empty feed')
    return {'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest(),
            'unique_domains': len(domains), 'duplicate_rows': count-len(domains),
            'approval': 'not_assessed'}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('file', type=Path)
    args = parser.parse_args()
    try:
        print(json.dumps(inspect(args.file), sort_keys=True))
    except (ValueError, OSError):
        parser.exit(1, 'Feed rejected or unreadable; no approval granted.\n')
