#!/usr/bin/env python3
"""21f79 — automated production of one signed family for the `pepouz-listes` repository (AR-1 c,
AR-2, AR-3). Offline: inputs are files already downloaded by the CI. Signs with the DELEGATED
online key only (never the root). Automatic gates replace the manual review:
  * strict parsing of each declared source (unsupported syntax refuses the run);
  * public-suffix entries are removed and counted (AR-2), never converted to a suffix block;
  * allow-list exceptions applied as in the historical filter; partial overlaps refuse the run;
  * bounds: at least --min-domains, at most the family ceiling and 4 MiB;
  * churn: additions or removals above --max-churn of the previous published list refuse the run
    (protection against a corrupted or poisoned upstream; the previous signed pair stays online);
  * sequence = previous + 1, expiry = now + --validity-hours (<= 7 days, default 72 h).
Exit 0 with new files, 3 when nothing changed (no new sequence), 1 on any refusal."""
import argparse
import hashlib
import importlib.util
import json
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
def _load(name, file):
    spec = importlib.util.spec_from_file_location(name, HERE / file)
    mod = importlib.util.module_from_spec(spec); spec.loader.exec_module(mod); return mod
prep = _load('prep', 'prepare-advertising-candidate.py')
qualify = _load('qualify', 'qualify-security-feed.py')
suffixes = _load('suffixes', 'security-feed-suffixes.py')
review = _load('review', 'review-filter-candidate.py')
signer = _load('signer', 'sign-security-feed.py')


def build(family, sources, psl, psl_sha256, previous_body, min_domains, max_churn):
    rules = suffixes.load(psl, psl_sha256)
    deny, allow, report = set(), set(), {'family': family, 'sources': []}
    for name, path, fmt in sources:
        digest, d, a, unsupported, local_rows = prep.parse(path, fmt)
        if unsupported:
            raise ValueError(f'{name}: {unsupported} unsupported rows')
        report['sources'].append({'name': name, 'sha256': digest, 'deny': len(d), 'allow': len(a), 'local_rows_ignored': local_rows})
        deny |= d; allow |= a
    public = {x for x in deny if suffixes.blocked(x.decode('ascii'), rules)}
    deny -= public
    retained = {x for x in deny if not review.covered(x, allow)}
    if any(review.covered(x, retained) for x in allow):
        raise ValueError('partial exception overlap cannot be expressed deny-only')
    minimal = {x for x in retained if not review.covered(x.split(b'.', 1)[1], retained)}
    body = b''.join(x + b'\n' for x in sorted(minimal))
    limit = qualify.limit_for_family(family)
    report.update({'public_suffix_entries_removed': len(public), 'exempted': len(deny) - len(retained),
                   'domains': len(minimal), 'bytes': len(body), 'limit': limit})
    if len(minimal) < min_domains or len(minimal) > limit or len(body) > qualify.MAX_BYTES:
        raise ValueError(f'size gate: {len(minimal)} domains')
    if previous_body is not None:
        old = set(previous_body.split(b'\n')) - {b''}
        added, removed = len(minimal - old), len(old - minimal)
        report.update({'added': added, 'removed': removed})
        if old and (added > max_churn * len(old) or removed > max_churn * len(old)):
            raise ValueError(f'churn gate: +{added} -{removed} of {len(old)}')
    report['sha256'] = hashlib.sha256(body).hexdigest()
    return body, report


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--family', choices=('security', 'advertising'), required=True)
    p.add_argument('--source-id', required=True, help='manifest source name, e.g. pepouz-security')
    p.add_argument('--input', action='append', required=True, help='name=path=format (dns|hosts)')
    p.add_argument('--psl', required=True, type=Path)
    p.add_argument('--psl-sha256', required=True)
    p.add_argument('--delegated-key', required=True, type=Path, help='online signing key (CI secret)')
    p.add_argument('--site', required=True, type=Path, help='published directory (gh-pages)')
    p.add_argument('--state', required=True, type=Path, help='JSON state: last sequence per family')
    p.add_argument('--min-domains', type=int, default=1000)
    p.add_argument('--max-churn', type=float, default=0.25)
    p.add_argument('--validity-hours', type=int, default=72)
    p.add_argument('--now-ms', type=int)
    a = p.parse_args()
    try:
        if not 1 <= a.validity_hours <= 168 or not 0 < a.max_churn <= 1:
            raise ValueError('invalid policy')
        sources = []
        for item in a.input:
            name, path, fmt = item.split('=', 2)
            sources.append((name, Path(path), fmt))
        state = json.loads(a.state.read_text()) if a.state.exists() else {}
        body_path = a.site / f'{a.family}-domains.txt'
        manifest_path = a.site / f'{a.family}-manifest.txt'
        previous = body_path.read_bytes() if body_path.exists() else None
        body, report = build(a.family, sources, a.psl, a.psl_sha256, previous, a.min_domains, a.max_churn)
        now = a.now_ms if a.now_ms is not None else time.time_ns() // 1_000_000
        last = state.get(a.family, {})
        if previous == body and last.get('expires', 0) - now > 24 * 3600 * 1000:
            print(json.dumps({**report, 'result': 'unchanged'})); return 3
        sequence = int(last.get('sequence', 0)) + 1
        expires = now + a.validity_hours * 3600 * 1000
        a.site.mkdir(parents=True, exist_ok=True)
        candidate = a.site / f'.{a.family}-candidate.txt'
        candidate.write_bytes(body)
        envelope = signer.sign(candidate, a.delegated_key, a.source_id, sequence, expires, now, report['sha256'],
                               a.psl, a.psl_sha256, a.family)
        # Body first, then manifest: a client never sees a manifest without its body.
        candidate.replace(body_path)
        tmp = a.site / f'.{a.family}-manifest.tmp'
        tmp.write_bytes(envelope); tmp.replace(manifest_path)
        state[a.family] = {'sequence': sequence, 'expires': expires, 'sha256': report['sha256']}
        a.state.write_text(json.dumps(state, indent=1, sort_keys=True))
        print(json.dumps({**report, 'result': 'published', 'sequence': sequence, 'expires': expires}))
        return 0
    except (ValueError, OSError, signer.subprocess.SubprocessError) as e:
        print(json.dumps({'result': 'refused', 'reason': str(e)}))
        return 1


if __name__ == '__main__':
    raise SystemExit(main())
